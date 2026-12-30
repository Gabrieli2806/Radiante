"""Which of Radiante PT's settings do nothing in Radiante Flux, read out of its shaders.

Used by check_shaders.py --ray-query, which fails when the list the settings screen goes by (FluxSettings.java) is
another. Flux runs passes of its own (docs/dev/flux.md); a setting none of them reads would be a row that does
nothing.
"""

import hashlib
import json
import re
import shutil
import subprocess
from pathlib import Path

TOOLS = Path(__file__).resolve().parent
PACK = TOOLS.parent / "shader" / "world" / "ray_tracing" / "internal" / "radiante-pt"
JAVA = TOOLS.parents[2] / "common/src/main/java/com/g2806/radiante/client/pipeline/FluxSettings.java"
# What the pack is staged with, beside its own files (check_shaders.stage).
SHARED = (TOOLS.parent / "shader" / "util", TOOLS.parent / "common")
SHADERS = (".glsl", ".hpp", ".rgen", ".rchit", ".rahit", ".rmiss", ".comp", ".frag", ".vert")
# The mod itself goes by these, whatever the shaders do: which clouds there are is up to what it sends to be traced. How many
# passes run, and over how much, is up to the script, and no build is made of a number to see it.
READ_BY_THE_MOD = {"cloud_mode", "flux_gather_rays", "flux_cache_updates"}


def available():
    return bool(shutil.which("spirv-opt") and shutil.which("spirv-dis"))


def short(attribute):
    return attribute["name"].rsplit(".", 1)[-1]


def defines_of(attribute):
    define = attribute.get("define")
    return [define] if isinstance(define, str) else [name for name in define or {} if name.isidentifier()]


def optimized(spv, strip):
    """The shader without what it declares and never uses."""
    out = Path(str(spv) + (".settled" if strip else ".named"))
    subprocess.run(["spirv-opt", "--target-env=vulkan1.3", "-O", "--remove-unused-interface-variables",
                    "--eliminate-dead-variables", "--eliminate-dead-code-aggressive",
                    *(["--strip-debug", "--compact-ids"] if strip else []), str(spv), "-o", str(out)], check=True)
    return out


def print_of(spv):
    return hashlib.sha256(optimized(spv, True).read_bytes()).hexdigest()


def slots_read(spv):
    """The slots of WorldUBO.packParams a shader reads: the settings that change without a build. -1: worked out."""
    text = subprocess.run(["spirv-dis", "--raw-id", "--no-color", str(optimized(spv, False))], capture_output=True,
                          text=True).stdout
    numbers = {m[1]: int(m[2]) for m in re.finditer(r"(%\d+) = OpConstant %\d+ (\d+)\b", text)}
    found = set()
    for type_, member in re.findall(r'OpMemberName (%\d+) (\d+) "packParams"', text):
        # The structure on its own, or inside the block that declares it.
        inside = {m[1]: m[2].split().index(type_)
                  for m in re.finditer(r"(%\d+) = OpTypeStruct((?: %\d+)+)", text) if type_ in m[2].split()}
        inside[type_] = None
        pointers = {m[1]: m[2] for m in re.finditer(r"(%\d+) = OpTypePointer \w+ (%\d+)", text) if m[2] in inside}
        variables = {m[1]: inside[pointers[m[2]]]
                     for m in re.finditer(r"(%\d+) = OpVariable (%\d+)", text) if m[2] in pointers}
        for m in re.finditer(r"OpAccessChain %\d+ (%\d+)((?: %\d+)+)", text):
            if m[1] not in variables:
                continue
            path = [numbers.get(index, -1) for index in m[2].split()]
            if variables[m[1]] is not None:
                if path[0] != variables[m[1]]:
                    continue
                path = path[1:]
            if len(path) > 1 and path[0] == int(member):
                found.add(path[1])
    return found


def unread(config, built, run):
    """built: a build's name to the folder with its SPIR-V. run: maps a function over a list, side by side."""
    sources = "\n".join(path.read_text(encoding="utf-8", errors="replace") for root in (PACK, *SHARED)
                        for path in root.rglob("*") if path.suffix in SHADERS)
    # What nothing reads at all is the mod's own (wind, foam) and works on a phone too.
    known = {short(a) for a in config["attributes"]
             if any(re.search(rf"\b{re.escape(define)}\b", sources) for define in defines_of(a))}
    shaders = [(name, spv) for name, folder in built.items() for spv in sorted(folder.glob("*.spv"))]
    prints = dict(zip(((name, spv.name) for name, spv in shaders), run(lambda s: print_of(s[1]), shaders)))
    read = set().union(*run(lambda s: slots_read(s[1]), shaders))
    names = {spv.name for spv in built["defaults"].glob("*.spv")}
    found = set()
    slot = 0
    for attribute in config["attributes"]:
        name = short(attribute)
        if attribute.get("runtime"):
            if slot not in read:
                found.add(name)
            slot += 1
        elif all(prints.get((build, file)) == prints[("defaults", file)] for build in built
                 if build.startswith(name + "=") for file in names):
            found.add(name)
    return sorted((found & known) - READ_BY_THE_MOD)


def listed():
    """The names FluxSettings.java goes by."""
    text = JAVA.read_text(encoding="utf-8")
    body = text[text.index("NOT_THERE = Set.of("):]
    return sorted(re.findall(r'"(\w+)"', body[:body.index(");")]))


def problem(config, built, run):
    """None when the settings screen's list is the one the shaders give."""
    here, there = unread(config, built, run), listed()
    if here == there:
        return None
    return "\n".join([f"{JAVA.name}: NOT_THERE is not what Flux's shaders leave out."]
                     + [f"  add {name}: no pass reads it" for name in here if name not in there]
                     + [f"  take out {name}: a pass reads it" for name in there if name not in here])


if __name__ == "__main__":
    print(json.dumps(listed()))
