#!/usr/bin/env python3
"""The pictures of the HDR calibration screen (textures/gui/hdr_calibration), from the light the game showed.

    python dev/hdr_calibration.py stats a.hdr b.hdr     what each holds: shadows, white, highlights
    python dev/hdr_calibration.py write a.hdr dark.png  a picture of 960 by 540 as hdr_compose.comp reads it
    python dev/hdr_calibration.py write a.hdr bright.png --to-peak
                                                        the same, its brightest at the display's peak, for the last page

An .hdr comes from a development client in HDR at a peak of twenty paper whites: opt=hdrPeakNits=4000,
opt=hdrPaperWhiteNits=200, hdrmode=true and hdrshot=<name>.hdr. A screenshot will not do: it ends at white, and the page that
asks whether bright areas keep their detail had highlights made up from the few codes under it."""
import sys

import numpy as np
from PIL import Image

# As PICTURE_WHITE and PICTURE_STOPS in native/src/shader/display/hdr_compose.comp.
WHITE = 0.7
STOPS = 4.321928
SIZE = (960, 540)


def read(path):
    """Radiance's RGBE with its run lengths, as stb_image_write writes it: linear light, in paper whites."""
    data = open(path, "rb").read()
    at = data.index(b"\n\n") + 2
    end = data.index(b"\n", at)
    words = data[at:end].split()
    height, width = int(words[1]), int(words[3])
    at = end + 1
    rows = np.zeros((height, 4, width), np.uint8)
    for row in rows:
        at += 4
        for channel in row:
            x = 0
            while x < width:
                count = data[at]
                if count > 128:
                    channel[x:x + count - 128] = data[at + 1]
                    x += count - 128
                    at += 2
                else:
                    channel[x:x + count] = np.frombuffer(data, np.uint8, count, at + 1)
                    x += count
                    at += 1 + count
    scale = np.where(rows[:, 3] > 0, np.exp2(rows[:, 3].astype(np.float64) - 136), 0)
    return rows[:, :3].transpose(0, 2, 1) * scale[..., None]


def shrink(light):
    """To the size of the picture, by the mean light of the pixels under each of its own."""
    step = light.shape[1] // SIZE[0]
    if light.shape[:2] != (SIZE[1] * step, SIZE[0] * step):
        sys.exit(f"the window has to be a multiple of {SIZE[0]} by {SIZE[1]}, not {light.shape[1]} by {light.shape[0]}")
    return light.reshape(SIZE[1], step, SIZE[0], step, 3).mean((1, 3))


def to_peak(light):
    """Draws the highlights apart until the brightest ends at the peak, the more the brighter they are. The sun stands at about
    half of it in the game, where a peak set too high for the display would not show; at the peak, the clouds before it go."""
    top = np.maximum(light.max(2, keepdims=True), 1)
    stops = np.log2(top)
    most = np.percentile(stops, 99.9)
    return light * np.exp2(np.minimum(stops * (1 + (STOPS / most - 1) * stops / most), STOPS)) / top


def encode(light):
    under = np.clip(light, 0, 1)
    srgb = np.where(under <= 0.0031308, under * 12.92, 1.055 * under ** (1 / 2.4) - 0.055) * WHITE
    over = WHITE + (1 - WHITE) * np.log2(np.maximum(light, 1)) / STOPS
    code = np.clip(np.where(light > 1, over, srgb), 0, 1) * 255
    # A step of the codes over white is four parts in a hundred: broken up, it is not seen as an edge.
    noise = np.random.default_rng(1)
    return np.clip(np.floor(code + noise.random(code.shape)), 0, 255).astype(np.uint8)


def stats(path):
    light = shrink(read(path))
    nits = light @ (0.2126, 0.7152, 0.0722) * 200
    top = light.max(2) * 200
    share = lambda mask: 100 * mask.mean()
    # How much there is to see in the highlights: what sets them apart from the pixels beside them.
    stops = np.log2(np.maximum(top, 1))
    detail = (np.abs(np.diff(stops, axis=1))[:-1] + np.abs(np.diff(stops, axis=0))[:, :-1])[top[:-1, :-1] > 250]
    print(f"{path.split('/')[-1]:26s} mean {nits.mean():6.1f}  under 2 nits {share(nits < 2):5.1f} %  2-20 {share((nits >= 2) & (nits < 20)):5.1f}"
          f"  near white 120-200 {share((nits >= 120) & (nits <= 200)):5.1f}  over 200 {share(top > 210):5.2f}  over 400 {share(top > 400):5.2f}"
          f"  over 1000 {share(top > 1000):5.2f}  peak {top.max():5.0f}  detail {detail.mean() if detail.size else 0:.3f}")


if __name__ == "__main__":
    if len(sys.argv) > 2 and sys.argv[1] == "stats":
        for name in sys.argv[2:]:
            stats(name)
    elif len(sys.argv) > 3 and sys.argv[1] == "write":
        picture = shrink(read(sys.argv[2]))
        Image.fromarray(encode(to_peak(picture) if "--to-peak" in sys.argv else picture)).save(sys.argv[3], optimize=True)
    else:
        sys.exit(__doc__)
