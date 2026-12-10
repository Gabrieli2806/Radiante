"""A first start as a new player has it, with the window watched for "Not Responding".

    python dev/smoke/cold_start.py <loader> <out dir> [--keep-driver-cache] [--keep-radiante-cache]
                                   [--prescript S] [--script S] [--world NAME] [--timeout SECONDS]

Radiante's caches, warm-up record, settings and pack settings are moved aside (in the loader's folder and in
run-shared, which shareRun copies from), the NVIDIA driver's shader cache is pointed at an empty folder (the player's
own is not touched), the test world is deleted so it is created fresh, and that world is joined as soon as the title
screen shows, while the start-up warm-up compiles. While the client runs, its window is checked every half second
with IsHungAppWindow (what makes Windows say "Not Responding"); the seconds it was hung go to hung.txt, the log to
client.log. Everything moved aside is put back afterwards.

With --keep-driver-cache and --keep-radiante-cache, and RADIANTE_DEV_SLOW_BUILD=<ms> set, the same sequence takes a
minute instead of five (docs/dev/testing.md).
"""
import argparse
import ctypes
import ctypes.wintypes as wt
import os
import re
import shutil
import subprocess
import sys
import threading
import time
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(REPO / 'dev' / 'smoke'))
import smoke  # noqa: E402

ap = argparse.ArgumentParser()
ap.add_argument('loader')
ap.add_argument('out')
ap.add_argument('--keep-driver-cache', action='store_true')
ap.add_argument('--keep-radiante-cache', action='store_true')
ap.add_argument('--world', default='RadianteColdJoin')
ap.add_argument('--prescript', default=None)
ap.add_argument('--script', default='400:shot=cold_join\n600:fps\n620:quit\n')
ap.add_argument('--timeout', type=int, default=1500)
a = ap.parse_args()
assert a.world.startswith('Radiante'), 'test worlds only'
repo = REPO
out = Path(a.out).resolve()
out.mkdir(parents=True, exist_ok=True)
folders = [repo / 'run-shared', repo / f'run-{a.loader}']
smoke.backup_settings(folders, out / 'settings-backup')

# What a new player does not have, relative to each game folder.
aside = out / 'aside'
aside.mkdir(exist_ok=True)
candidates = []
for folder in folders:
    rad = folder / 'radiante'
    for name in ['warmup.properties', 'options.properties', 'pipeline.yaml', 'presets.json']:
        candidates.append(rad / name)
    if not a.keep_radiante_cache:
        candidates.append(rad / 'cache')
    for sub in ['shaderpacks', 'shaders/world/ray_tracing']:
        d = rad / sub
        if d.is_dir():
            candidates += sorted(d.glob('*.txt'))
moved = []
seen = set()
for src in candidates:
    real = src.resolve()
    if not src.exists() or real in seen:
        continue
    seen.add(real)
    key = str(src.relative_to(repo)).replace('\\', '/').replace('/', '__')
    dst = aside / key
    if dst.exists():
        shutil.rmtree(dst) if dst.is_dir() else dst.unlink()
    shutil.move(str(src), str(dst))
    moved.append((src, dst))

# The test world, created afresh: opening one that exists can stop on a prompt.
world = repo / 'run-shared' / 'saves' / a.world
if world.is_dir():
    shutil.rmtree(world)

script_file = out / 'script.txt'
script_file.write_text(a.script.replace('\\n', '\n'))
env = dict(os.environ)
# The script runs on while the world is drawn without ray tracing: that wait is what this run looks at.
env['RADIANTE_DEV_PRESCRIPT'] = '1:holdforrt=false;' + (a.prescript or f'20:testworld={a.world}')
env['RADIANTE_DEV_SCRIPT'] = '@' + str(script_file)
if not a.keep_driver_cache:
    dc = out / 'driver-cache'
    if dc.exists():
        shutil.rmtree(dc)
    dc.mkdir()
    env['__GL_SHADER_DISK_CACHE_PATH'] = str(dc)
    env['__GL_SHADER_DISK_CACHE'] = '1'

user32 = ctypes.windll.user32
for _f in ('IsWindowVisible', 'IsWindow', 'IsHungAppWindow'):
    getattr(user32, _f).argtypes = [wt.HWND]
user32.GetWindowTextW.argtypes = [wt.HWND, wt.LPWSTR, ctypes.c_int]
user32.GetClassNameW.argtypes = [wt.HWND, wt.LPWSTR, ctypes.c_int]
EnumWindows = user32.EnumWindows
WNDENUMPROC = ctypes.WINFUNCTYPE(wt.BOOL, wt.HWND, wt.LPARAM)
hung_log = []
stop = threading.Event()
window_class = []


def find_window():
    found = []

    def cb(hwnd, _):
        if not user32.IsWindowVisible(hwnd):
            return True
        buf = ctypes.create_unicode_buffer(256)
        user32.GetWindowTextW(hwnd, buf, 256)
        cls = ctypes.create_unicode_buffer(256)
        user32.GetClassNameW(hwnd, cls, 256)
        # GLFW on 26.2, SDL from 26.3 on.
        if cls.value in ('GLFW30', 'SDL_app') and ('Minecraft' in buf.value or 'Radiante' in buf.value):
            found.append((hwnd, cls.value))
        return True
    EnumWindows(WNDENUMPROC(cb), 0)
    if found and not window_class:
        window_class.append(found[0][1])
    return found[0][0] if found else None


def watch():
    start = time.time()
    hwnd = None
    while not stop.is_set():
        if hwnd is None or not user32.IsWindow(hwnd):
            hwnd = find_window()
        if hwnd:
            hung = bool(user32.IsHungAppWindow(hwnd))
            buf = ctypes.create_unicode_buffer(256)
            user32.GetWindowTextW(hwnd, buf, 256)
            hung_log.append((round(time.time() - start, 1), hung, buf.value))
        time.sleep(0.5)


t = threading.Thread(target=watch, daemon=True)
t.start()
began = time.time()
try:
    with open(out / 'client.log', 'w', encoding='utf-8', errors='replace') as log:
        subprocess.run([str(repo / 'gradlew.bat'), f':{a.loader}:runClient'], cwd=repo, env=env, stdout=log,
                       stderr=subprocess.STDOUT, timeout=a.timeout)
finally:
    stop.set()
    t.join(2)
    smoke.restore_settings(folders, out / 'settings-backup')
    # What this run wrote in place of the moved files is kept beside the log; the player's own come back.
    for src, dst in moved:
        if src.exists():
            keep = out / ('run_' + dst.name)
            if keep.exists():
                shutil.rmtree(keep) if keep.is_dir() else keep.unlink()
            shutil.move(str(src), str(keep))
        shutil.move(str(dst), str(src))
    hung_secs = sum(0.5 for _, h, _ in hung_log if h)
    with open(out / 'hung.txt', 'w', encoding='utf-8') as f:
        f.write(f'hung seconds: {hung_secs}; window class {window_class}; {len(hung_log)} samples\n')
        prev = None
        for ts, h, title in hung_log:
            state = (h, title)
            if state != prev:
                f.write(f'{ts:7.1f}s hung={h} title={title}\n')
                prev = state
    print(f'done in {time.time() - began:.0f} s; hung {hung_secs} s; restored {len(moved)} files')

    # What matters of the log: the build, the hand-over, the loading screen.
    pattern = re.compile(r'\[compile\]|\[warmup\]|Timed out while waiting|\[Rebuild\] total|joined the game')
    with open(out / 'client.log', encoding='utf-8', errors='replace') as log:
        for line in log:
            if pattern.search(line):
                print(re.sub(r'\x1b\[[0-9;]*m', '', line.rstrip())[:200])
