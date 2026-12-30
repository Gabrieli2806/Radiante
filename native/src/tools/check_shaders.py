#!/usr/bin/env python3
"""Compiles Radiante PT under every setting that changes its shaders, without the game.

    python native/src/tools/check_shaders.py [--glslang <glslangValidator>] [--jobs <n>] [--only <text>]
                                             [--out <folder>]

The path tracer is compiled in game, with the player's settings as defines, so a shader that only breaks with one
setting off the default is not caught by building the mod. This stages the pack as the native build does (the pack,
util/, common/ and SHaRC's headers), then compiles all of it (compile_pack.py) once at the defaults and once for each
compiled-in setting moved to each of its other values, and once for each debug view. A setting marked "runtime" is a
uniform read and needs no build of its own.

It needs Python 3 and glslangValidator, which the Vulkan SDK brings. Exit status 0 when every build compiles; the CI
runs it, and so should anyone who changes a shader:

    python native/src/tools/check_shaders.py

--ray-query checks Radiante Flux instead, which every phone runs: the passes under "ray_query" in configs.json, which must also be valid for
Vulkan 1.3, ask for nothing phones lack and stay small. It also works out which settings none of them reads, which must
be the ones the settings screen leaves out on a phone (flux_settings.py; it needs spirv-opt and spirv-dis).

--only keeps the builds whose name contains the text (--only restir). --out keeps the SPIR-V of every build, one
folder a build: after a change that should not alter what the shaders do (moving code between files), two such folders
must hold the same bytes.
"""

import argparse
import concurrent.futures
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

import flux_settings

TOOLS = Path(__file__).resolve().parent
SOURCE = TOOLS.parent  # native/src
PACK = SOURCE / "shader" / "world" / "ray_tracing" / "internal" / "radiante-pt"


def stage(folder):
    """The pack as the install step of native/src/shader/CMakeLists.txt lays it out."""
    shutil.copytree(PACK, folder)
    shutil.copytree(SOURCE / "shader" / "util", folder / "util")
    shutil.copytree(SOURCE / "common", folder / "common", dirs_exist_ok=True)
    shutil.copytree(SOURCE.parent / "extern" / "sharc" / "include", folder / "extern" / "sharc" / "include")
    quote_public_includes(folder)


def quote_public_includes(folder):
    """Names the public headers in quotes in every shader under a staged pack."""
    # The public headers are included in angle brackets, which the renderer's own includer resolves but
    # glslangValidator only does in its newer versions (the Vulkan SDK the CI builds with does not). In the staged copy
    # they are named in quotes instead, which every version looks up in the same include folder.
    public = SOURCE / "shader" / "include"

    def quoted(match):
        return f'#include "{match.group(1)}"' if (public / match.group(1)).is_file() else match.group(0)

    for path in folder.rglob("*"):
        if path.is_file() and path.suffix in (".glsl", ".rgen", ".rchit", ".rahit", ".rmiss", ".rint", ".comp", ".frag",
                                              ".vert", ".hpp"):
            text = path.read_text(encoding="utf-8")
            changed = re.sub(r"#include\s*<([^>]+)>", quoted, text)
            if changed != text:
                path.write_text(changed, encoding="utf-8")


def builds(config):
    """(name, arguments for compile_pack.py) for the defaults and for each setting on each other value."""
    found = [("defaults", [])]
    for attribute in config.get("attributes", []):
        if attribute.get("runtime") or attribute.get("define") is None:
            continue
        name = attribute.get("name", "").rsplit(".", 1)[-1]
        kind = attribute.get("type", "")
        default = str(attribute.get("default_value", ""))
        if kind == "bool":
            other = "false" if default.rsplit(".", 1)[-1] == "true" else "true"
            found.append((f"{name}={other}", ["--set", f"{name}={other}"]))
        elif kind.startswith("enum:"):
            for choice in kind[len("enum:"):].split("-"):
                if choice and choice != default:
                    short = choice.rsplit(".", 1)[-1]
                    found.append((f"{name}={short}", ["--set", f"{name}={choice}"]))
    for view in config.get("debug_views", []):
        if isinstance(view, dict) and view.get("name"):
            found.append((f"debug view {view['name']}", ["--debug-view", view["name"]]))
    return found


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--glslang", default=shutil.which("glslangValidator") or "glslangValidator")
    parser.add_argument("--jobs", type=int, default=os.cpu_count() or 4)
    parser.add_argument("--only")
    parser.add_argument("--out")
    parser.add_argument("--ray-query", action="store_true",
                        help="Radiante Flux's shaders, as a device with ray queries only runs them")
    args = parser.parse_args()
    if not shutil.which(args.glslang) and not Path(args.glslang).exists():
        sys.exit("glslangValidator was not found: install the Vulkan SDK, or pass --glslang <path>")
    if not (SOURCE.parent / "extern" / "sharc" / "include").is_dir():
        sys.exit("native/extern/sharc/include is missing from this checkout")

    config = json.loads((PACK / "configs.json").read_text(encoding="utf-8"))
    todo = [build for build in builds(config) if not args.only or args.only in build[0]]
    failed = []
    problem = None
    settings = args.ray_query and not args.only and flux_settings.available()
    with tempfile.TemporaryDirectory() as temp:
        spirv = {build[0]: Path(args.out or temp) / build[0].replace(" ", "_").replace("=", "-") for build in todo}

        def run(build):
            # A copy of its own: compile_pack.py writes its temporary sources next to the shaders.
            folder = Path(temp) / f"pack{todo.index(build)}"
            stage(folder)
            phone = ["--ray-query"] if args.ray_query else []
            keep = ["--out", str(spirv[build[0]])] if args.out or settings else []
            result = subprocess.run([sys.executable, str(TOOLS / "compile_pack.py"), str(folder), "--quiet",
                                     "--glslang", args.glslang, *build[1], *phone, *keep], capture_output=True, text=True)
            shutil.rmtree(folder, ignore_errors=True)
            return build[0], result.returncode, (result.stdout + result.stderr).strip()

        with concurrent.futures.ThreadPoolExecutor(max_workers=max(1, args.jobs)) as pool:
            for name, status, output in pool.map(run, todo):
                last = output.splitlines()[-1] if output else ""
                print(f"{'ok  ' if status == 0 else 'FAIL'} {name}: {last}", flush=True)
                if status != 0:
                    failed.append(name)
                    print("\n".join("     " + line for line in output.splitlines()[:-1][:40]), flush=True)
            if settings and not failed:
                built = {name: folder for name, folder in spirv.items() if not name.startswith("debug view")}
                problem = flux_settings.problem(config, built, lambda f, things: list(pool.map(f, things)))
                print(problem or "ok   the settings a phone leaves out are the ones its shaders do not read")
    print(f"{len(todo) - len(failed)} of {len(todo)} builds compile")
    if failed:
        print("failed: " + ", ".join(failed))
    return 1 if failed or problem else 0


if __name__ == "__main__":
    sys.exit(main())
