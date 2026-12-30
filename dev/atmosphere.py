#!/usr/bin/env python3
"""Makes the pictures of Radiante PT's own atmosphere and water: sky.png, sky_light.png and water_ripples.png, in the shader
pack's textures/ folder.

    python dev/atmosphere.py            writes them
    python dev/atmosphere.py --check    says whether the ones in the tree are what this script makes
    python dev/atmosphere.py --sheet sky.png    a large picture of the hours, to look at the colours

Everything in them comes from the numbers below: nothing is read from another game. The format is the one a player or a
shader pack paints a sky of their own in (docs/en/atmosphere.md), and common/sky_table.glsl reads it."""
import argparse
import sys
from pathlib import Path

import numpy as np
from PIL import Image

TEXTURES = Path(__file__).resolve().parents[1] / "native/src/shader/world/ray_tracing/internal/radiante-pt/textures"

# One strip for every hour and a half from noon to midnight; the morning is the same the other way round.
HOURS = ["12:00 PM", "1:30 PM", "3:00 PM", "4:30 PM", "6:00 PM", "7:30 PM", "9:00 PM", "10:30 PM", "12:00 AM"]
WIDTH, HEIGHT = 64, 64
# How high over the horizon, in degrees, each of the four colours of a column stands.
HEIGHTS = [90.0, 32.0, 9.0, 0.0]

# The colours of each strip from the zenith down to the horizon: on the side of the sun, and on the other.
SKY = [
    ([(82, 128, 198), (100, 150, 214), (150, 194, 234), (196, 224, 246)], None),
    ([(80, 126, 196), (102, 151, 214), (160, 200, 235), (206, 228, 244)],
     [(80, 126, 196), (96, 146, 211), (146, 191, 233), (190, 220, 244)]),
    ([(76, 118, 186), (106, 150, 208), (184, 206, 224), (232, 232, 218)],
     [(76, 118, 186), (94, 140, 204), (148, 188, 226), (196, 216, 234)]),
    ([(74, 104, 162), (120, 144, 186), (228, 204, 176), (255, 224, 178)],
     [(74, 104, 162), (100, 128, 180), (166, 176, 202), (206, 192, 200)]),
    ([(74, 80, 114), (122, 112, 132), (226, 156, 126), (255, 176, 118)],
     [(74, 80, 114), (108, 104, 130), (190, 138, 138), (214, 152, 136)]),
    ([(36, 48, 84), (48, 60, 98), (104, 82, 100), (150, 98, 92)],
     [(36, 48, 84), (42, 58, 98), (52, 70, 112), (62, 80, 122)]),
    ([(32, 46, 84), (38, 56, 100), (50, 74, 124), (66, 92, 142)],
     [(32, 46, 84), (38, 56, 100), (48, 73, 124), (62, 90, 142)]),
    ([(34, 50, 90), (40, 61, 108), (52, 80, 132), (66, 98, 152)], None),
    ([(34, 51, 92), (41, 63, 111), (53, 82, 135), (67, 100, 155)], None),
]
# What each strip comes to over the whole sky, so that it lights the world as the hour should whatever its colours are.
LEVELS = [0.285, 0.285, 0.240, 0.150, 0.078, 0.032, 0.029, 0.031, 0.032]

# The colour of the sun's light, then of the moon's, by the hour. How strong they are is in the shader.
LIGHT = [(12.0, (255, 252, 244)), (14.0, (255, 248, 232)), (15.5, (255, 238, 210)), (16.6, (255, 220, 172)),
         (17.3, (255, 190, 124)), (17.7, (255, 152, 90)), (18.0, (255, 122, 72)), (18.01, (150, 172, 226)),
         (24.0, (158, 182, 232))]
LIGHT_WIDTH = 256

RIPPLES = 256
# The slope a full channel stands for: water_ripples.png holds them this many times as steep (common/bedrock_water.glsl).
RIPPLE_GAIN = 6.0
RIPPLE_SLOPE = 0.042


def linear(c):
    c = np.asarray(c, dtype=np.float64) / 255.0
    return np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)


def encoded(c):
    c = np.clip(c, 0.0, 1.0)
    return 255.0 * np.where(c <= 0.0031308, c * 12.92, 1.055 * c ** (1 / 2.4) - 0.055)


def rounded(values, seed):
    """To whole codes with a grain of less than one, so that a dark sky does not stand in steps."""
    grain = np.random.Generator(np.random.PCG64(seed)).random(values.shape) - 0.5
    return np.clip(np.floor(values + 0.5 + 0.9 * grain), 0, 255).astype(np.uint8)


def column(colours, elevations):
    """The colours of one side over the height, eased from one to the next so that none leaves an edge."""
    at = np.array(HEIGHTS[::-1]) ** 0.6
    codes = np.array(colours[::-1], dtype=np.float64)
    x = elevations ** 0.6
    slopes = np.gradient(codes, at, axis=0)
    i = np.clip(np.searchsorted(at, x, side="right") - 1, 0, len(at) - 2)
    span = at[i + 1] - at[i]
    t = ((x - at[i]) / span)[:, None]
    span = span[:, None]
    return ((2 * t**3 - 3 * t**2 + 1) * codes[i] + (t**3 - 2 * t**2 + t) * span * slopes[i]
            + (3 * t**2 - 2 * t**3) * codes[i + 1] + (t**3 - t**2) * span * slopes[i + 1])


def sky():
    elevations = 90.0 * (1.0 - np.arange(HEIGHT) / (HEIGHT - 1))
    # Left the side of the sun, right the one opposite.
    side = (0.5 + 0.5 * np.cos(np.pi * np.arange(WIDTH) / (WIDTH - 1)))[None, :, None]
    weight = np.sin(np.radians(elevations))
    strips = []
    for (near, far), level in zip(SKY, LEVELS):
        a, b = linear(column(near, elevations)), linear(column(far or near, elevations))
        strip = a[:, None, :] * side + b[:, None, :] * (1.0 - side)
        light = strip.mean(axis=1) @ np.array([0.2126, 0.7152, 0.0722])
        strips.append(strip * level / ((light * weight).sum() / weight.sum()))
    return rounded(encoded(np.concatenate(strips)), 1)


def sky_light():
    hours = 12.0 + 12.0 * np.arange(LIGHT_WIDTH) / (LIGHT_WIDTH - 1)
    at = [hour for hour, _ in LIGHT]
    row = np.stack([np.interp(hours, at, [colour[i] for _, colour in LIGHT]) for i in range(3)], axis=1)
    return np.round(np.repeat(row[None], 4, axis=0)).astype(np.uint8)


def water_ripples():
    """The slopes of small waves that repeat without a seam: many waves of whole periods, longest where the wind blows."""
    random = np.random.Generator(np.random.PCG64(7))
    y, x = np.mgrid[0:RIPPLES, 0:RIPPLES] * (2 * np.pi / RIPPLES)
    slope = np.zeros((RIPPLES, RIPPLES, 2))
    for _ in range(150):
        cycles = random.normal(15.0, 5.5)
        angle = random.normal(0.6, 0.95)
        k = np.round(abs(cycles) * np.array([np.cos(angle), np.sin(angle)]))
        if not k.any():
            continue
        wave = np.cos(k[0] * x + k[1] * y + random.uniform(0, 2 * np.pi)) * random.uniform(0.4, 1.0)
        slope += wave[..., None] * k / np.hypot(*k)
    slope *= RIPPLE_SLOPE / np.sqrt((slope**2).mean())
    codes = np.full((RIPPLES, RIPPLES, 3), 255, dtype=np.uint8)
    codes[..., :2] = np.clip(np.round(127.5 + 127.5 * RIPPLE_GAIN * slope), 0, 255)
    return codes


MADE = {"sky.png": sky, "sky_light.png": sky_light, "water_ripples.png": water_ripples}


def sheet(path, picture=None):
    from PIL import ImageDraw, ImageFont
    table = sky() if picture is None else picture
    try:
        font = ImageFont.truetype("segoeui.ttf", 19)
    except OSError:
        font = ImageFont.load_default()
    w, h = 420, 170
    out = Image.new("RGB", (3 * w + 80, 3 * (h + 42) + 20), (24, 24, 28))
    draw = ImageDraw.Draw(out)
    for i, hour in enumerate(HOURS):
        x, y = 20 + (i % 3) * (w + 20), 12 + (i // 3) * (h + 42)
        draw.text((x, y), hour, font=font, fill=(225, 225, 225))
        out.paste(Image.fromarray(table[i * HEIGHT:(i + 1) * HEIGHT]).resize((w, h), Image.BICUBIC), (x, y + 28))
    out.save(path)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--sheet")
    args = parser.parse_args()
    if args.sheet:
        sheet(args.sheet)
        return 0
    wrong = []
    for name, make in MADE.items():
        made, path = make(), TEXTURES / name
        if not args.check:
            Image.fromarray(made).save(path, optimize=True)
            print(name, made.shape[1], "x", made.shape[0], path.stat().st_size, "bytes")
        elif not path.exists() or not np.array_equal(np.asarray(Image.open(path).convert("RGB")), made):
            wrong.append(name)
    if wrong:
        print("not what dev/atmosphere.py makes:", ", ".join(wrong))
    return 1 if wrong else 0


if __name__ == "__main__":
    sys.exit(main())
