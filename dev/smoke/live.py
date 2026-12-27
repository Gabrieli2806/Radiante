#!/usr/bin/env python3
"""One test client that stays open, for work on the shaders: change a file, load it into the running game and see in numbers
what it did, in seconds and not in a new start of the game each time.

    python dev/smoke/live.py start                      opens the client (NeoForge's game folder, a copy of the test world)
    python dev/smoke/live.py ref room cave              keeps what the path tracer makes of these views, averaged, to compare with
    python dev/smoke/live.py load                       takes over the tree's shaders; says what does not compile
    python dev/smoke/live.py see room cave              the views, against the reference: light, colour, brightness
    python dev/smoke/live.py still room                 how much a still view moves
    python dev/smoke/live.py turn room                  what is left of the view before, right after a turn
    python dev/smoke/live.py settle room                how long the light takes in a place just come to
    python dev/smoke/live.py change room                what a block placed and a lamp put out do to the picture
    python dev/smoke/live.py do "pipe=..." "cmd=/..."   any order of DevAutomation
    python dev/smoke/live.py stop

--set module.attribute=value (rt, dlss, tone) before any of them that shows a view, --tracer pt, --exposure 4 for one held
still (with the eye adapting a floor half as bright looks right). The views are in live.json; sheets and pictures in
build/live/. It waits at ten frames a second between orders, and never touches a picture or a world that is not its own."""
import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import time
import zipfile
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
GAME = ROOT / "run-neoforge"
OUT = ROOT / "build/live"
ORDERS = OUT / "orders.txt"
LOG = OUT / "client.log"
SHOTS = ROOT / "screenshots"
PACK = GAME / "radiante/live_pack"
SHADERS = ROOT / "native/src/shader"
SOURCE = SHADERS / "world/ray_tracing/internal/radiante-pt"
BUILT = ROOT / "common/src/main/resources/radiante-native/shaders/world/ray_tracing/radiante-pt.zip"
WORLD = "RadianteLiveTest"
MODULES = {"rt": "ray_tracing", "dlss": "dlss", "tone": "tone_mapping"}
# LIVE_PRESET=rt_nrd_fsr: without DLSS, as on AMD and Intel.
PRESET = "pipe=preset:render_pipeline.preset." + os.environ.get("LIVE_PRESET", "rt_dlss")
VIEWS = json.loads((Path(__file__).parent / "live.json").read_text(encoding="utf-8"))


def log_from(place):
    with open(LOG, "rb") as f:
        f.seek(place)
        return f.read().decode("utf-8", "replace")


def wait_for(pattern, place, limit):
    end = time.time() + limit
    while time.time() < end:
        found = re.search(pattern, log_from(place))
        if found:
            return found
        if "BUILD" in log_from(max(LOG.stat().st_size - 400, 0)):
            sys.exit("the client has closed: " + str(LOG))
        time.sleep(0.05)
    sys.exit(f"no answer in {limit} s: {pattern}")


def order(*lines, limit=60):
    """Gives orders and waits until the game has carried them out."""
    if not ORDERS.exists():
        sys.exit("no client: live.py start")
    given = len(ORDERS.read_text(encoding="utf-8").splitlines())
    place = LOG.stat().st_size
    with open(ORDERS, "a", encoding="utf-8", newline="\n") as f:
        f.write("".join(line + "\n" for line in lines))
    wait_for(rf"\[dev\] live {given + len(lines)} (done|failed)", place, limit)
    return log_from(place)


def attribute(text):
    name, value = text.split("=", 1)
    module, key = name.split(".", 1)
    path = "render_pipeline.module." + MODULES[module]
    if value in ("true", "false"):
        value = "render_pipeline." + value
    elif value.startswith("@"):
        value = f"{path}.attribute.{key}.{value[1:]}"
    return f"pipe=mattr:{path}.name:{path}.attribute.{key}:{value}"


def stage():
    """The tree's shaders where the client takes them from (RADIANTE_PACK_FOLDER). Only what changed is written."""
    if not PACK.exists():
        PACK.mkdir(parents=True)
        with zipfile.ZipFile(BUILT) as z:
            z.extractall(PACK)
    written = 0
    for source, target in ((SOURCE, PACK), (SHADERS / "util", PACK / "util")):
        if target != PACK and not target.exists():
            continue
        for f in source.rglob("*"):
            to = target / f.relative_to(source)
            if f.is_file() and (not to.exists() or to.read_bytes() != f.read_bytes()):
                to.parent.mkdir(parents=True, exist_ok=True)
                to.write_bytes(f.read_bytes())
                written += 1
    return written


def load(settings=()):
    began = time.time()
    written = stage()
    place = LOG.stat().st_size
    order("vopt=framerateLimit=260", *map(attribute, settings), PRESET, limit=300)
    # The game goes on with the old shaders while the new ones are compiled.
    wait_for(r"\[compile\] (built|failed)", place, 300)
    answer = log_from(place)
    bad = [l for l in answer.splitlines() if re.search(r"could not|does not compile|ERROR:|failed", l, re.I)]
    print(f"{written} files changed, loaded in {time.time() - began:.1f} s")
    if bad:
        print("\n".join(dict.fromkeys(l[:240] for l in bad[:20])))
        sys.exit(1)


def start(size):
    if ORDERS.exists():
        sys.exit("a client is open already, or was not stopped: live.py stop")
    OUT.mkdir(parents=True, exist_ok=True)
    saves = ROOT / "run-shared/saves"
    if not (saves / WORLD).exists():
        import gzip
        shutil.copytree(saves / "RadianteProbeTerrain", saves / WORLD, ignore=shutil.ignore_patterns("session.lock"))
        level = saves / WORLD / "level.dat"
        level.write_bytes(gzip.compress(gzip.decompress(level.read_bytes()).replace(b"RadianteProbeTerrain", b"RadianteLiveTest2026")))
    # Its own copies of the settings, fresh from the shared ones, which are put back when it closes.
    for name in ("options.txt", "radiante/options.properties", "radiante/pipeline.yaml", "radiante/gpu_crashes.properties"):
        (GAME / name).unlink(missing_ok=True)
        shared = ROOT / "run-shared" / name
        if shared.exists():
            kept = OUT / "shared" / name
            kept.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(shared, kept)
    shutil.rmtree(PACK, ignore_errors=True)
    stage()
    ORDERS.write_text("", encoding="utf-8")
    env = dict(os.environ, RADIANTE_GPU_PROFILE="1", RADIANTE_PACK_FOLDER=PACK.name, RADIANTE_DEV_LIVE=str(ORDERS),
               RADIANTE_DEV_PRESCRIPT=f"100:testworld={WORLD}", RADIANTE_DEV_SCRIPT="1:title=Radiante: test client, leave it open")
    began = time.time()
    with open(LOG, "wb") as out:
        subprocess.Popen([str(ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew")), ":neoforge:runClient", "--console=plain"],
                         cwd=ROOT, env=env, stdout=out, stderr=subprocess.STDOUT,
                         creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0) | getattr(subprocess, "CREATE_NEW_PROCESS_GROUP", 0))
    order(f"window={size}", "fov=70", "vopt=fovEffectScale=0.0", "vsync=false", "hud=false", "key=esc", limit=240)
    order("cmd=/gamemode spectator", "cmd=/gamerule random_tick_speed 0", "cmd=/gamerule advance_time false",
          "cmd=/gamerule advance_weather false", "cmd=/weather clear", "cmd=/kill @e[type=!player]")
    rest()
    print(f"open in {time.time() - began:.0f} s")


def rest():
    order("vopt=framerateLimit=10")


def built():
    """The view whose blocks stand; another one's on the same ground takes their place."""
    kept = OUT / "built.txt"
    names = kept.read_text().split("\n") if kept.exists() else []
    return names[-1:]


def go(name, wait=None):
    view = VIEWS[name]
    packs = view.get("packs", "vanilla")
    kept = OUT / "packs.txt"
    if not kept.exists() or kept.read_text() != packs:
        order("packs=" + packs)
        kept.write_text(packs)
        time.sleep(6)
    order("vopt=framerateLimit=260", f"cmd=/time set {view['time']}", f"cmd=/tp @s {view['at']}")
    if view.get("build") and name not in built():
        # Nothing can be built where no chunks are yet.
        time.sleep(4)
        order(*(f"cmd={c}" for c in view["build"]))
        (OUT / "built.txt").write_text(name)
    time.sleep(view.get("wait", 4) if wait is None else wait)


def shot(name):
    file = SHOTS / f"zz_live_{name}.png"
    file.unlink(missing_ok=True)
    order(f"shot=zz_live_{name}")
    return taken(file)


def taken(file):
    end, size = time.time() + 20, -1
    while time.time() < end:
        if file.exists() and file.stat().st_size == size and size > 0:
            to = OUT / file.name.replace("zz_live_", "")
            shutil.move(file, to)
            return to
        size = file.stat().st_size if file.exists() else -1
        time.sleep(0.05)
    sys.exit(f"no picture {file.name}")


def linear(path, like=None):
    """A picture in linear light, at the size of another where the window has changed since that one was taken."""
    picture = Image.open(path).convert("RGB")
    if like is not None and picture.size != (like.shape[1], like.shape[0]):
        picture = picture.resize((like.shape[1], like.shape[0]), Image.BOX)
    return (np.asarray(picture, np.float64) / 255) ** 2.2


def coarse(x, n=24):
    h, w = x.shape[0] // n * n, x.shape[1] // n * n
    return x[:h, :w].reshape(h // n, n, w // n, n, 3).mean((1, 3))


def error(x, r, scaled=True):
    """Of 255, by the eye's scale: of the light over large areas, and pixel by pixel."""
    root = lambda z: np.sqrt(np.clip(z, 0, 1))
    s = r.mean() / max(x.mean(), 1e-9) if scaled else 1.0
    return np.abs(root(coarse(x * s)) - root(coarse(r))).mean() * 255, np.abs(root(x * s) - root(r)).mean() * 255


def exposure_settings(value):
    return ["tone.enable_auto_exposure=" + ("false" if value else "true")] + ([f"tone.manual_exposure={value}"] if value else [])


def reference_name(view, exposure):
    return f"ref_{view}" + (f"_{exposure}" if exposure else "")


def ref(views, exposure, samples):
    load(["rt.tracer=pt", "dlss.mode=@performance", *exposure_settings(exposure)])
    for v in views:
        go(v, wait=6)
        name = reference_name(v, exposure)
        shutil.move(shot("pt_" + name), OUT / f"pt_{name}.png")
        order("photo=open", "photo=hideui", "photo=denoise:false", f"photo=samples:{samples}", "photo=lens:0,10")
        place = LOG.stat().st_size
        end = time.time() + 120
        while time.time() < end and f"samples={samples}/{samples}" not in log_from(place):
            order("photo=status")
            time.sleep(0.5)
        shutil.move(shot(name), OUT / f"{name}.png")
        order("photo=close", "photo=denoise:true")
        x = error(linear(OUT / f"pt_{name}.png"), linear(OUT / f"{name}.png"))
        print(f"{v:10s} kept; the path tracer in play: light {x[0]:.1f}, detail {x[1]:.1f}")
    load(["rt.tracer=flux", "rt.flux_full_light=true"])


def see(views, exposure, settings):
    sheet = []
    for v in views:
        go(v)
        fps = re.search(r"\[dev\] fps \S+ (\d+) .*?gpu ([\d.]+) ms", order("fps=" + v))
        now = shot("now_" + v)
        name = reference_name(v, exposure)
        line = f"{v:10s} {fps[1]:>4s} fps, GPU {fps[2]} ms"
        if (OUT / f"{name}.png").exists():
            r = linear(OUT / f"{name}.png")
            x = linear(now, r)
            light, detail = error(x, r, not exposure)
            old = error(linear(OUT / f"pt_{name}.png"), r, not exposure)[0]
            m, q = x.mean((0, 1)), r.mean((0, 1))
            line += (f"  light {light:.1f} (path tracer {old:.1f})  detail {detail:.1f}  brightness {x.mean() / r.mean():.2f}"
                     f"  red/blue {m[0] / max(m[2], 1e-9):.2f} of {q[0] / max(q[2], 1e-9):.2f}")
            sheet.append((v, OUT / f"{name}.png", OUT / f"pt_{name}.png", now, x * (1 if exposure else r.mean() / x.mean()), r))
        print(line)
    if sheet:
        w, h = 640, 360
        picture = Image.new("RGB", (4 * w, h * len(sheet)))
        for i, (v, a, b, c, x, r) in enumerate(sheet):
            apart = np.clip(128 + 8 * 255 * (np.sqrt(np.clip(coarse(x, 12), 0, 1)) - np.sqrt(np.clip(coarse(r, 12), 0, 1))), 0, 255)
            for j, im in enumerate((Image.open(a), Image.open(b), Image.open(c), Image.fromarray(apart.astype(np.uint8)))):
                picture.paste(im.convert("RGB").resize((w, h)), (j * w, i * h))
            ImageDraw.Draw(picture).text((6, i * h + 4), v + ": reference, path tracer, now, how far off (x8)", fill="white")
        picture.save(OUT / "sheet.jpg", quality=92)
        print(OUT / "sheet.jpg")


def burst(name, frames=20):
    for f in SHOTS.glob(f"zz_live_{name}_*.png"):
        f.unlink()
    order(f"burst=zz_live_{name},{frames},-1,-1")
    return [linear(taken(SHOTS / f"zz_live_{name}_{i:02d}.png")) for i in range(frames)]


def still(views):
    for v in views:
        go(v)
        grey = np.stack([(x ** (1 / 2.2) * 255).mean(2) for x in burst("still_" + v)])
        slow = np.stack([coarse(np.repeat(g[..., None], 3, 2), 32)[..., 0] for g in grey])
        print(f"{v:10s} deviation {grey.std(0).mean():.2f}, 99 in 100 under {np.percentile(grey.std(0), 99):.1f};"
              f" pixels that jump over 12: {100 * (np.abs(np.diff(grey, axis=0)) > 12).mean():.4f} %; light that breathes {slow.std(0).mean():.3f}")


def turn(views):
    """Turns through 24 degrees in twelve frames; the picture then against the same view once it has come to rest."""
    for v in views:
        go(v)
        order("vopt=framerateLimit=60")
        time.sleep(0.5)
        file = SHOTS / "zz_live_turned.png"
        file.unlink(missing_ok=True)
        order("glide=12,2,0,0,0,0,zz_live_turned")
        at_once = linear(taken(file))
        order("vopt=framerateLimit=260")
        time.sleep(3)
        light, detail = error(at_once, linear(shot("rested")))
        print(f"{v:10s} right after the turn: light {light:.1f}, detail {detail:.1f}")


def settle(views):
    for v in views:
        go("away", wait=4)
        view = VIEWS[v]
        order(f"cmd=/time set {view['time']}", f"cmd=/tp @s {view['at']}")
        began, taken_ = time.time(), []
        for at in (0.5, 1, 2, 4, 8, 15):
            time.sleep(max(0, at - (time.time() - began)))
            taken_.append((time.time() - began, linear(shot("settle"))))
        last = taken_[-1][1]
        print(v, "  ".join(f"{t:.1f} s: {error(x, last, False)[0]:.1f} off, x{x.mean() / last.mean():.2f}" for t, x in taken_[:-1]))


def change(views):
    """Changes a block nobody sees, and then puts out a lamp: how much noise the first brings, how long the light of the second stays."""
    grey = lambda x: (x ** (1 / 2.2) * 255).mean(2)
    for v in views:
        go(v)
        order("vopt=framerateLimit=60", "cmd=/execute at @s run setblock ~ ~-9 ~ minecraft:stone")
        time.sleep(4)
        rested = np.mean([grey(x) for x in burst("rest_" + v, 8)], 0)
        still_ = np.abs(grey(burst("rest_" + v, 1)[0]) - rested).mean()
        order("cmd=/execute at @s run setblock ~ ~-9 ~ minecraft:dirt")
        after = [np.abs(grey(x) - rested) for x in burst("change_" + v, 70)]
        off = [x.mean() for x in after]
        print(f"{v:10s} a buried block: noise {still_:.2f} before, {max(off):.2f} at its worst, {off[-1]:.2f} in the last of 70;"
              + "  " + " ".join(f"{x:.1f}" for x in off[::4]) +
              f"  pixels off by 12: {max((x > 12).mean() for x in after) * 100:.2f} %")
        lamp = "cmd=/execute at @s run setblock ^1 ^1 ^3 minecraft:"
        order(lamp + "shroomlight")
        time.sleep(4)
        order(lamp + "air")
        first = burst("lamp_" + v, 90)
        time.sleep(5)
        dark = coarse(linear(shot("dark")))
        lit = np.abs(coarse(first[0]) - dark).mean()
        left = [np.abs(coarse(x) - dark).mean() / max(lit, 1e-9) for x in first]
        print(f"{'':10s} a lamp put out: " + "  ".join(f"frame {i}: {100 * left[i]:.1f} %" for i in range(0, 90, 8)))
        order("cmd=/execute at @s run setblock ~ ~-9 ~ minecraft:air")


def stop():
    if ORDERS.exists():
        try:
            order("quit", limit=5)
        except SystemExit:
            pass
        end = time.time() + 60
        while time.time() < end and "BUILD" not in log_from(max(LOG.stat().st_size - 400, 0)):
            time.sleep(0.5)
    for f in (OUT / "shared").rglob("*"):
        if f.is_file():
            shutil.copy2(f, ROOT / "run-shared" / f.relative_to(OUT / "shared"))
    for name in ("options.txt", "radiante/options.properties", "radiante/pipeline.yaml"):
        (GAME / name).unlink(missing_ok=True)
    shutil.rmtree(PACK, ignore_errors=True)
    shutil.rmtree(ROOT / "run-shared/saves" / WORLD, ignore_errors=True)
    for f in (ORDERS, OUT / "packs.txt", OUT / "built.txt"):
        f.unlink(missing_ok=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("what", choices=["start", "load", "ref", "see", "still", "turn", "settle", "change", "do", "stop"])
    parser.add_argument("names", nargs="*")
    parser.add_argument("--set", action="append", default=[])
    parser.add_argument("--exposure", type=float, default=0)
    parser.add_argument("--samples", type=int, default=600)
    parser.add_argument("--size", default="1920x1080")
    a = parser.parse_args()
    if a.what in ("start", "stop"):
        return start(a.size) if a.what == "start" else stop()
    names = a.names or ([] if a.what in ("load", "do") else [v for v in VIEWS if v != "away"])
    try:
        if a.what == "do":
            print("\n".join(l for l in order(*names).splitlines() if "[dev]" in l and " live " not in l))
        elif a.what == "ref":
            ref(names, a.exposure, a.samples)
        else:
            if a.what == "load" or a.set or a.exposure:
                load([*a.set, *(exposure_settings(a.exposure) if a.exposure or a.what == "load" else [])])
            {"see": lambda n: see(n, a.exposure, a.set), "still": still, "turn": turn, "settle": settle, "change": change}.get(a.what, lambda n: None)(names)
    finally:
        if a.what != "do":
            rest()


if __name__ == "__main__":
    main()
