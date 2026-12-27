#!/usr/bin/env python3
"""Compiles every shader of a staged shader pack offline, the way the renderer would, without the game.

    python compile_pack.py <pack folder> [--out <folder for .spv>] [--glslang <glslangValidator>] [--opt]
                           [--debug-view <name>] [--set <attribute>=<value> ...]

<pack folder> is a whole pack: radiante-pt as the native build stages it (<build>/src/shader/ray_tracing_internal_zip/
radiante-pt), or a pack that extends it, staged with shader_pack_stage (src/tools/shader_pack_stage.cpp). The defines
are the ones the loader gives a pack at its default settings (shader_pack/attribute_values.cpp): attributes, a
runtime attribute as its worldUBO.packParams read, the debug views' defines (0, or the view's value with
--debug-view), the passes' own defines, the execution variables, and the renderer's (no micromaps, no SER; SHaRC variants of the ray generation shader as the ray tracing module asks for
them). glslangValidator stands in for shaderc: same front end, so a shader that compiles here compiles in game, short
of driver limits. With --opt the SPIR-V also goes through spirv-opt -O --strip-debug (about shaderc's performance
level), so two builds can be compared byte for byte.

--set gives an attribute another value than its default, by the last part of its name (--set restir=false,
--set cloud_mode=volumetric); check_shaders.py uses it to compile the pack under every setting.

Exit status 0 when every shader compiles.
"""

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

HIT_EXTENSIONS = (".rchit", ".rahit", ".rint", ".rmiss")
# Radiante's public headers (radiante/v1/...), searched before the pack's folder as the loader does
# (shader_pack_loader.cpp).
PUBLIC_INCLUDE = Path(__file__).resolve().parents[1] / "shader" / "include"


def is_true(value):
    return str(value).strip().lower() in ("render_pipeline.true", "true", "1", "yes", "on")


def enum_index(type_, value):
    choices = type_[len("enum:"):].split("-")
    if choices and choices[-1] == "":
        choices.pop()
    value = str(value)
    for candidate in (value, value.rsplit(".", 1)[-1]):
        if candidate in choices:
            return choices.index(candidate)
    return 0


def define_value(type_, value):
    if type_ == "bool":
        return "1" if is_true(value) else "0"
    if type_.startswith("enum:"):
        return str(enum_index(type_, value))
    return str(value)


def substitute(template, value):
    return re.sub(r"(?<![A-Za-z0-9_])X(?![A-Za-z0-9_])", lambda _: value, template)


def runtime_kind(type_):
    if type_ == "vec3":
        return "vec3"
    if type_ == "bool" or type_.startswith("int") or type_.startswith("enum:"):
        return "int"
    return "float"


def debug_view_defines(config, view):
    """As ShaderPackLoader::addDebugViewDefinitions: every view's define 0, the chosen one's its value."""
    defines = {}
    views = [v for v in config.get("debug_views", []) if isinstance(v, dict) and isinstance(v.get("define"), str)]
    for entry in views:
        defines.setdefault(entry["define"], "0")
    found = view is None
    for entry in views:
        if entry.get("name") == view:
            value = entry.get("value", 1)
            defines[entry["define"]] = str(int(value)) if isinstance(value, bool) else str(value)
            found = True
    if not found:
        raise SystemExit(f"no debug view named {view}")
    return defines


PACK_BINDINGS = range(64, 120)


def shader_pack_features():
    """The feature names of shader_pack_features.hpp, the list the loader defines RADIANTE_FEATURE_<NAME> from."""
    header = (Path(__file__).resolve().parents[1] / "prism" / "render" / "modules" / "world" / "shader_pack" /
              "shader_pack_features.hpp").read_text(encoding="utf-8")
    body = header[header.index("kShaderPackFeatures"):]
    body = body[body.index("{") + 1:body.index("};")]
    return re.findall(r'"([a-z_]+)"', body)


def resource_defines(config):
    """As ShaderPackLoader::addResourceDefinitions, with the loader's bindings for textures that name none."""
    def macro(prefix, name):
        return prefix + "".join(c.upper() if c.isalnum() else "_" for c in name)

    defines = {"RADIANTE_PACK_SET_RAY_TRACING": "5", "RADIANTE_PACK_SET_POST": "4"}
    for feature in shader_pack_features():
        defines[macro("RADIANTE_FEATURE_", feature)] = "1"
    textures = [t for t in config.get("textures", []) if isinstance(t, dict)]
    buffers = [b for b in config.get("buffers", []) if isinstance(b, dict)]
    taken = set()
    owner = {}

    def take(number, what):
        # Two resources on one number: the loader refuses the pack ("duplicate runtime binding"), so the check does.
        if number in owner and owner[number] != what.split(":")[1]:
            raise SystemExit(f"duplicate runtime binding {number}: {owner[number]} and {what}")
        owner.setdefault(number, what.split(":")[1])
        taken.add(number)

    for texture in textures:
        for key in ("sampled_binding", "storage_binding"):
            if key in texture:
                take(int(texture[key]), "texture:" + str(texture.get("name", "")))
    for buffer in buffers:
        if "binding" in buffer:
            take(int(buffer["binding"]), "buffer:" + str(buffer.get("name", "")))
    free = iter(number for number in PACK_BINDINGS if number not in taken)
    for texture in textures:
        name = str(texture.get("name", ""))
        sampled = texture.get("sampled_binding")
        if sampled is None and "storage_binding" not in texture:
            sampled = next(free, None)
            if sampled is None:
                raise SystemExit(f"texture {name} has no binding left")
        if sampled is not None:
            defines.setdefault(macro("RADIANTE_TEXTURE_", name), str(int(sampled)))
        if "storage_binding" in texture:
            defines.setdefault(macro("RADIANTE_IMAGE_", name), str(int(texture["storage_binding"])))
    for buffer in buffers:
        if "binding" in buffer:
            defines.setdefault(macro("RADIANTE_BUFFER_", str(buffer.get("name", ""))), str(int(buffer["binding"])))
    return defines


def attribute_defines(config):
    defines = {}
    slot = 0
    for attribute in config.get("attributes", []):
        type_ = attribute.get("type", "")
        value = attribute.get("default_value", "")
        define = attribute.get("define")
        if attribute.get("runtime"):
            read = f"worldUBO.packParams[{slot}]"
            slot += 1
            kind = runtime_kind(type_)
            direct = {"vec3": f"vec3({read}.xyz)", "int": f"int({read}.x)"}.get(kind, f"({read}.x)")
            template_value = {"vec3": f"{read}.xyz", "int": f"int({read}.x)"}.get(kind, f"{read}.x")
            if isinstance(define, str):
                defines[define] = direct
            elif isinstance(define, dict):
                for name, text in define.items():
                    if isinstance(text, str):
                        defines[name] = substitute(text, template_value)
            continue
        text_value = define_value(type_, value)
        if isinstance(define, str):
            defines[define] = text_value
        elif isinstance(define, dict):
            for name, text in define.items():
                if isinstance(text, str):
                    defines[name] = substitute(text, text_value)
            variant = define.get(value)
            if isinstance(variant, dict):
                for name, text in variant.items():
                    defines[name] = substitute(text, text_value)
    return defines


def script_of(config, post):
    script = config.get("execution_post" if post else "execution")
    if not isinstance(script, dict):
        return {}
    if not post and isinstance(script.get("ray_tracing"), dict):
        return script["ray_tracing"]
    return script


def execution_source(config, post, execution_set):
    """The execution variables as buildExecutionSource writes them (shader_pack_loader.cpp)."""
    script = script_of(config, post)
    variables = {}

    def type_of(value):
        if isinstance(value, bool):
            return "bool"
        if isinstance(value, int):
            return "int"
        return "float"

    for entry in script.get("global_variables", []):
        for name, value in entry.items():
            variables.setdefault(name, type_of(value))

    def walk(commands):
        for command in commands or []:
            if not isinstance(command, dict):
                continue
            for name, value in command.get("assign", {}).items():
                if isinstance(value, dict):
                    variables.setdefault(name, value.get("type", "float"))
                elif isinstance(value, (bool, int, float)):
                    variables.setdefault(name, type_of(value))
                else:
                    variables.setdefault(name, "float")
            for block in ("if_else", "while"):
                if isinstance(command.get(block), dict):
                    walk(command[block].get("then"))
                    walk(command[block].get("else"))

    walk(script.get("commands"))
    if not variables:
        return ""
    lines = [f"layout(set = {execution_set}, binding = 0, std430) readonly buffer RtExecutionVariables {{"]
    lines += [f"    float {name}_;" for name in variables]
    lines.append("} rtExecutionVariables;")
    for name, type_ in variables.items():
        stored = f"rtExecutionVariables.{name}_"
        if type_ == "bool":
            read = f"({stored} != 0.0)"
        elif type_.startswith("int") or type_.startswith("enum:"):
            read = f"int({stored})"
        else:
            read = stored
        lines.append(f"#define {name} {read}")
    return "\n".join(lines)


def passes_run(commands):
    """The names of the passes a script runs, whatever it asks before it does."""
    if isinstance(commands, list):
        return set().union(*(passes_run(command) for command in commands)) if commands else set()
    if not isinstance(commands, dict):
        return set()
    names = set()
    for key, value in commands.items():
        names |= {value} if key == "pass" and isinstance(value, str) else passes_run(value)
    return names


def frame_of(config, ray_query):
    """The pack as a device loads it: with the frame under "ray_query" where it traces with ray queries only (a phone),
    without it anywhere else (takeRayQueryFrame in shader_pack_loader.cpp)."""
    config = dict(config)
    frame = config.pop("ray_query", None)
    if not ray_query:
        return config
    if frame is None:
        raise SystemExit("the pack has no ray_query passes")
    run = passes_run(frame["execution"])
    config["passes"] = [p for p in config.get("passes", []) if p.get("stage") == "post_render" or p.get("name") in run]
    config["passes"] += frame["passes"]
    config["execution"] = frame["execution"]
    config.pop("sharc", None)
    replaced = {texture["name"] for texture in frame.get("textures", [])}
    config["buffers"] = config.get("buffers", []) + frame.get("buffers", [])
    config["textures"] = [t for t in config.get("textures", []) if t["name"] not in replaced] + frame.get("textures", [])
    return config


def collect(root, config):
    """(shader path, defines, post render?) for every shader the renderer would compile."""
    requests = []
    sharc = config.get("sharc") or {}
    for pass_ in config.get("passes", []):
        type_ = pass_.get("type")
        own = {}
        for key in ("definitions", "defines"):
            if isinstance(pass_.get(key), dict):
                own.update(pass_[key])
        post = str(pass_.get("stage", "ray_tracing")).lower() == "post_render"
        if type_ == "ray_tracing":
            # The renderer turns ray queries on where the device has them (VPT_RAY_QUERY_SUPPORTED); the hit
            # shaders are checked both ways.
            base = dict(own, VPT_OMM_SUPPORTED="0", VPT_RAY_QUERY_SUPPORTED="1")
            for miss in pass_.get("miss", []):
                requests.append((root / miss["shader"], base, False))
            hit_files = set()
            groups = pass_.get("hit_groups") if isinstance(pass_.get("hit_groups"), dict) else {}
            for group in groups.values():
                for shader in (group.get("shaders") or {}).values():
                    if isinstance(shader, str):
                        hit_files.add(root / shader)
            for path in sorted(root.rglob("*")):
                if path.suffix.lower() in (".rchit", ".rahit", ".rint") and "extern" not in path.parts:
                    hit_files.add(path)
            for path in sorted(hit_files):
                requests.append((path, base, False))
                requests.append((path, dict(base, VPT_RAY_QUERY_SUPPORTED="0"), False))
            rgen = dict(base)
            query = dict(rgen)
            if pass_.get("query_sharc"):
                query.update(USE_SHARC="1", SHARC_QUERY="1")
            requests.append((root / pass_["rgen"], query, False))
            if sharc.get("update_pass") == pass_.get("name"):
                update = dict(rgen, USE_SHARC="1", SHARC_UPDATE="1")
                requests.append((root / pass_["rgen"], update, False))
                requests.append((root / sharc["resolve_comp"], update, False))
        elif type_ == "compute":
            requests.append((root / pass_["compute"], own, post))
        elif type_ == "full_screen":
            # A pass that draws a cube map is compiled once per face, with FACE set (ray_tracing_module.cpp).
            cubes = {t.get("name") for t in config.get("textures", []) if t.get("dimension") == "cube"}
            if pass_.get("target") in cubes:
                own = dict(own, FACE="0")
            requests.append((root / pass_["fragment"], own, post))
        elif type_ == "render":
            for key in ("vertex", "fragment"):
                if isinstance(pass_.get(key), str):
                    requests.append((root / pass_[key], own, post))
    unique, seen = [], set()
    for path, defines, post in requests:
        key = (str(path), tuple(sorted(defines.items())), post)
        if key not in seen:
            seen.add(key)
            unique.append((path, defines, post))
    return unique


# What the phones Radiante is tried on do not have (Adreno 830).
PHONE_LACKS = {"Float64", "RayTracingKHR", "RayTracingOpacityMicromapEXT", "StoragePushConstant16",
               "StoragePushConstant8", "StorageInputOutput16", "ShaderInvocationReorderNV"}


# How large a phone's shader may be once every call in it is written out in place, as drivers do. Size is not the harm in
# itself: a large shader keeps more at hand than the GPU has registers for and spills the rest to memory, which is what a
# phone is slow at (world/phone/phone_pass.glsl). The largest of radiante-pt's is 8000; what the driver makes of one is read
# on the phone (RADIANTE_PIPELINE_STATS, docs/dev/android.md).
PHONE_MAX_EXPANDED = 12_000


def expanded_size(text):
    """Instructions a disassembled module comes to with every call in place."""
    own, calls, current, entry = {}, {}, None, None
    for line in text.splitlines():
        line = line.strip()
        if line.startswith("OpEntryPoint"):
            entry = line.split()[2]
        elif " = OpFunction " in line:
            current = line.split()[0]
            own[current], calls[current] = 0, []
        elif line.startswith("OpFunctionEnd"):
            current = None
        elif current is not None:
            own[current] += 1
            call = re.search(r"OpFunctionCall %\S+ (%\S+)", line)
            if call:
                calls[current].append(call.group(1))
    sizes = {}

    def size(function):
        if function not in sizes:
            sizes[function] = own.get(function, 0) + sum(size(callee) for callee in calls.get(function, ()))
        return sizes[function]

    return size(entry)


def phone_problem(spv):
    """What keeps a compiled shader from a phone: not valid for Vulkan 1.3, or asking for something it lacks."""
    validate, disassemble = shutil.which("spirv-val"), shutil.which("spirv-dis")
    if validate:
        check = subprocess.run([validate, "--target-env", "vulkan1.3", "--scalar-block-layout", str(spv)],
                               capture_output=True, text=True)
        if check.returncode != 0:
            return (check.stdout + check.stderr).strip()
    if disassemble:
        text = subprocess.run([disassemble, "--no-color", str(spv)], capture_output=True, text=True).stdout
        lacks = PHONE_LACKS & set(re.findall(r"OpCapability (\w+)", text))
        if lacks:
            return "asks the GPU for " + ", ".join(sorted(lacks))
    optimizer = shutil.which("spirv-opt")
    if optimizer and disassemble:
        # Without what never runs.
        trimmed = Path(str(spv) + ".trimmed")
        subprocess.run([optimizer, "--eliminate-dead-branches", "--eliminate-dead-functions",
                        "--eliminate-dead-code-aggressive", "--target-env=vulkan1.3", str(spv), "-o", str(trimmed)],
                       check=True)
        size = expanded_size(subprocess.run([disassemble, "--no-color", str(trimmed)], capture_output=True,
                                            text=True).stdout)
        trimmed.unlink()
        if size > PHONE_MAX_EXPANDED:
            return f"{size} instructions with its calls in place, {PHONE_MAX_EXPANDED} at most"
    return None


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("pack")
    parser.add_argument("--out")
    parser.add_argument("--glslang", default=shutil.which("glslangValidator") or "glslangValidator")
    parser.add_argument("--opt", action="store_true")
    parser.add_argument("--debug-view")
    parser.add_argument("--set", action="append", default=[], metavar="ATTRIBUTE=VALUE")
    parser.add_argument("--ray-query", action="store_true",
                        help="compile what a device with ray queries only runs (a phone), and check what it asks of the GPU")
    parser.add_argument("--quiet", action="store_true", help="print only what fails and the count")
    args = parser.parse_args()

    root = Path(args.pack).resolve()
    config = frame_of(json.loads((root / "configs.json").read_text(encoding="utf-8")), args.ray_query)
    for override in args.set:
        name, _, value = override.partition("=")
        matches = [a for a in config.get("attributes", []) if a.get("name", "").rsplit(".", 1)[-1] == name]
        if not matches:
            raise SystemExit(f"no attribute named {name}")
        for attribute in matches:
            attribute["default_value"] = value
    attributes = attribute_defines(config)
    for name, value in resource_defines(config).items():
        attributes.setdefault(name, value)
    for name, value in debug_view_defines(config, args.debug_view).items():
        attributes.setdefault(name, value)
        if args.debug_view is not None:
            attributes[name] = value
    sources = {False: execution_source(config, False, 6), True: execution_source(config, True, 5)}
    out = Path(args.out).resolve() if args.out else None
    if out:
        out.mkdir(parents=True, exist_ok=True)
    spirv_opt = shutil.which("spirv-opt")

    failures = 0
    requests = collect(root, config)
    vulkan = "vulkan1.3" if args.ray_query else "vulkan1.4"
    if args.ray_query:
        attributes["RADIANTE_NO_FLOAT64"] = "1"
    for path, own, post in requests:
        if not path.exists():
            print(f"MISSING {path.relative_to(root)}")
            failures += 1
            continue
        defines = dict(attributes)
        defines.update(own)
        text = path.read_text(encoding="utf-8")
        lines = text.split("\n")
        version = next((i for i, line in enumerate(lines) if line.strip().startswith("#version")), None)
        injected = ["#extension GL_GOOGLE_include_directive : enable", sources[post]]
        if version is not None:
            lines = lines[: version + 1] + injected + [f"#line {version + 2}"] + lines[version + 1:]
        # Next to the original, so its relative includes resolve the same way.
        fd, temp = tempfile.mkstemp(prefix=path.stem + ".offline.", suffix=path.suffix, dir=path.parent)
        os.close(fd)
        Path(temp).write_text("\n".join(lines), encoding="utf-8")
        tag = "_".join(f"{k}" for k in ("USE_SHARC", "SHARC_QUERY", "SHARC_UPDATE") if own.get(k) == "1")
        if own.get("VPT_RAY_QUERY_SUPPORTED") == "0":
            tag = "_".join(t for t in (tag, "NO_RAY_QUERY") if t)
        # A phone's pass can be one shader compiled twice (world/phone/weather.comp for rain and for snow).
        tag = "_".join([t for t in (tag,) if t] + sorted(k for k in own if k.startswith("PHONE_")))
        name = str(path.relative_to(root)).replace(os.sep, "_").replace("/", "_") + (f".{tag}" if tag else "") + ".spv"
        spv = (out / name) if out else Path(temp + ".spv")
        command = [args.glslang, "-V", "--target-env", vulkan, f"-I{PUBLIC_INCLUDE}", f"-I{root}", "-o", str(spv),
                   temp]
        command[1:1] = [f"-D{key}={value}" for key, value in sorted(defines.items())]
        result = subprocess.run(command, capture_output=True, text=True)
        os.remove(temp)
        label = f"{path.relative_to(root)}" + (f" [{tag}]" if tag else "")
        if result.returncode != 0:
            failures += 1
            print(f"FAIL {label}")
            print((result.stdout + result.stderr).replace(temp, str(path)).strip())
        elif args.ray_query and (problem := phone_problem(spv)):
            failures += 1
            print(f"FAIL {label}\n{problem}")
        else:
            if args.opt and spirv_opt:
                opt = subprocess.run([spirv_opt, "-O", "--strip-debug", f"--target-env={vulkan}", str(spv), "-o",
                                      str(spv)], capture_output=True, text=True)
                if opt.returncode != 0:
                    print(f"spirv-opt failed on {label}: {opt.stderr.strip()}")
            if not args.quiet:
                print(f"ok   {label}")
        if not out and spv.exists():
            spv.unlink()
    print(f"{len(requests) - failures}/{len(requests)} shaders compile")
    return 0 if failures == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
