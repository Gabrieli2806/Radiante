#!/usr/bin/env python3
"""The player documentation (docs/en, docs/es), which g2806.net shows straight from the default branch.

    python dev/docs.py             writes the advanced settings pages from the mod's own texts, ranges and defaults
    python dev/docs.py --check     fails when those are out of date, a link, anchor or picture is broken, the two languages
                                   do not have the same pages, or a page has what the website cannot show (docs/README.md)
"""
import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DOCS = ROOT / "docs"
RESOURCES = ROOT / "common/src/main/resources"
JAVA = ROOT / "common/src/main/java/com/g2806/radiante/client"
RT = "render_pipeline.module.ray_tracing.attribute."

# As AdvancedOptions.place: the section and group of an attribute without a row of its own.
MODULES = [("tone_mapping", "exposure"), ("post_render", "stars"), ("nrd", "denoiser"), ("fsr_upscaler", "upscaler"),
           ("xess_sr", "upscaler")]
GROUPS = [("quality", ["upscaler"]), ("image", ["exposure", "camera"]), ("lighting", ["light"]),
          ("sky", ["clouds", "atmosphere", "water", "fog", "stars"]), ("performance", ["denoiser", "renderer"]),
          ("other", ["unsorted"])]

TEXTS = {
    "en": {
        "file": "settings/advanced-reference.md", "lang": "en_us",
        "back": "[← Settings](../settings.md) · [Index](../README.md)",
        "title": "Advanced settings reference",
        "intro": "Every fine-tuning setting that shows with **Advanced** on and has no place on the page of its section, with "
                 "its range and default. The defaults are the look of Bedrock RTX; you do not need any of these to play. A "
                 "setting only shows when what it belongs to is in use: Upscaler with that upscaler, Denoiser with NRD.",
        "head": "| Control | Range / Values | Default | What it does |", "on": "On", "off": "Off",
        "pt": "Radiante PT only.",
        "sections": {"quality": "Quality", "image": "Image", "lighting": "Lighting", "sky": "Sky & Water",
                     "performance": "Performance", "other": "Other"},
    },
    "es": {
        "file": "opciones/referencia-avanzada.md", "lang": "es_es",
        "back": "[← Ajustes](../opciones.md) · [Índice](../README.md)",
        "title": "Referencia de ajustes avanzados",
        "intro": "Todos los ajustes finos que aparecen con **Avanzado** activado y no tienen sitio en la página de su sección, "
                 "con su rango y su valor por defecto. Los valores por defecto son el aspecto de Bedrock RTX; no necesitas "
                 "ninguno para jugar. Un ajuste solo aparece cuando se usa aquello a lo que pertenece: los del escalador con ese "
                 "escalador, los del denoiser con NRD.",
        "head": "| Control | Rango / Valores | Por defecto | Qué hace |", "on": "Activado", "off": "Desactivado",
        "pt": "Solo con Radiante PT.",
        "sections": {"quality": "Calidad", "image": "Imagen", "lighting": "Iluminación", "sky": "Cielo y Agua",
                     "performance": "Rendimiento", "other": "Otros"},
    },
}


def attributes():
    """(name, type, default) of every attribute of the pipeline, in the order the screen reads them."""
    pack = json.loads((ROOT / "native/src/shader/world/ray_tracing/internal/radiante-pt/configs.json").read_text("utf-8"))
    found = [(a["name"], a["type"], str(a["default_value"])) for a in pack["attributes"]]
    for module in ["ray_tracing"] + list(dict.fromkeys(name for name, _ in MODULES)):
        text = (RESOURCES / f"modules/{module}.yaml").read_text("utf-8")
        found += re.findall(r'- name: "([^"]+\.attribute\.[^"]+)"\s+type: "([^"]+)"\s+value: "([^"]*)"', text)
    return list({name: (name, kind, value) for name, kind, value in reversed(found)}.values())[::-1]


def rows_elsewhere():
    """What AdvancedOptions.covered finds: the attributes the screen has a row of its own for."""
    text = "".join((JAVA / name).read_text("utf-8") for name in
                   ("gui/Tunable.java", "pipeline/Pipeline.java", "pipeline/RtAttributes.java"))
    names = set(re.findall(r'"([a-z_]+)"', text)) | set(re.findall(r"attribute\.([a-z0-9_]+)", text))
    return names | {"method", "quality_mode"}  # the upscaler's mode has a row in SettingsUpscalerRows


def group(module, name):
    if name == "enable" or name == "render_scale" or "path" in name or "debug" in name:
        return None
    for known, where in MODULES:
        if module == known:
            return where
    for where, words in (("clouds", ["cloud"]), ("water", ["water"]), ("fog", ["fog", "volumetric"]),
                         ("atmosphere", ["atmosphere", "rayleigh", "mie_", "sky", "view_cosine"])):
        if any(word in name for word in words):
            return where
    if name.startswith(("sun_", "moon_")):
        return "atmosphere"
    if name.startswith("post_"):
        return "camera"
    if any(word in name for word in ("light", "radiance", "emission")):
        return "light"
    if any(word in name for word in ("sharc", "jitter", "pbr", "transparent", "bounce", "sample")):
        return "renderer"
    return "unsorted"


def reference(language):
    texts = TEXTS[language]
    lang = json.loads((RESOURCES / f"assets/radiante/lang/{texts['lang']}.json").read_text("utf-8"))
    written = " ".join(p.read_text("utf-8") for p in (DOCS / language).rglob("*.md") if not str(p).replace("\\", "/")
                       .endswith(texts["file"])).lower()
    flux = (JAVA / "pipeline/FluxSettings.java").read_text("utf-8")
    only_pt = {name for inside in re.findall(r"(?:NOT_THERE|OF_THE_MODULE) = Set\.of\((.*?)\);", flux, re.S)
               for name in re.findall(r'"([a-z_]+)"', inside)}
    covered, groups = rows_elsewhere(), {}

    def value(raw):
        if raw in ("render_pipeline.true", "render_pipeline.false"):
            return texts["on"] if raw.endswith("true") else texts["off"]
        return lang.get(raw, raw.rsplit(".", 1)[-1].replace("_", " ").capitalize() if raw.startswith("render_") else raw)

    for name, kind, default in attributes():
        module, short = re.match(r"render_pipeline\.module\.(.+?)\.attribute\.(.+)", name).groups()
        where = group(module, short)
        if where is None or short in covered or name not in lang or f"**{lang[name].lower()}**" in written:
            continue
        if kind == "bool":
            span = f"{texts['on']} / {texts['off']}"
        elif kind.startswith("enum:"):
            span = " · ".join(value(v) for v in kind[5:].split("-"))
        elif match := re.fullmatch(r"(?:int|float)_range:(-?[0-9.]+)-(-?[0-9.]+)", kind):
            span = f"{match[1]} – {match[2]}"
        else:
            continue
        does = lang.get(name + ".tooltip", "").replace("\n", " ").replace("|", "\\|").strip()
        if module == "ray_tracing" and short in only_pt:
            does = f"{does} {texts['pt']}".strip()
        groups.setdefault(where, []).append(f"| **{lang[name]}** | {span} | {value(default)} | {does} |")

    out = [texts["back"], "", f"# {texts['title']}", "",
           "<!-- Written by dev/docs.py from the mod's texts and defaults: change those, not this page. -->", "",
           texts["intro"], ""]
    for section, inside in GROUPS:
        inside = [name for name in inside if name in groups]
        if inside:
            out += [f"## {texts['sections'][section]}", ""]
        for name in inside:
            title = re.sub(r"\s*\((advanced|avanzado)\)$", "", lang[f"options.radiante.advanced.group.{name}"])
            out += [f"### {title}", "", texts["head"], "|---|---|---|---|", *groups[name], ""]
    return DOCS / language / texts["file"], "\n".join(out)


def slug(heading):
    heading = re.sub(r"\[([^\]]*)\]\([^)]*\)", r"\1", heading).replace("`", "").replace("*", "").strip().lower()
    return re.sub(r"[^\w\- ]", "", heading).replace(" ", "-")


def prose(path):
    return re.sub(r"```.*?```", lambda m: "\n" * m[0].count("\n"), path.read_text("utf-8"), flags=re.S)


def headings(path):
    seen, out = {}, []
    for level, heading in re.findall(r"^(#+)\s+(.*)$", prose(path), re.M):
        name = slug(heading)
        again = seen.get(name, 0)
        seen[name] = again + 1
        out.append((len(level), f"{name}-{again}" if again else name))
    return out


def problems():
    found = []
    navigation = json.loads((DOCS / "nav.json").read_text("utf-8"))
    pages = [page for part in navigation["groups"] for page in part["pages"]]
    ids = [page["id"] for page in pages]
    found += [f"nav.json: id {i} twice" for i in {i for i in ids if ids.count(i) > 1}]
    for language in TEXTS:
        listed = {page[language] for page in pages} | {"README.md"}
        there = {p.relative_to(DOCS / language).as_posix() for p in (DOCS / language).rglob("*.md")}
        found += [f"nav.json: {language}/{name} does not exist" for name in sorted(listed - there)]
        found += [f"nav.json: {language}/{name} is not listed" for name in sorted(there - listed)]
        columns = TEXTS[language]["head"]
        for name in sorted(there):
            path = DOCS / language / name
            text, say = prose(path), lambda what: found.append(f"{language}/{name}: {what}")
            bare = re.sub(r"`[^`]*`", "", text)
            if sum(level == 1 for level, _ in headings(path)) != 1:
                say("not exactly one H1")
            for alt, target in re.findall(r"!\[([^\]]*)\]\(([^)\s]+)", bare):
                if not alt:
                    say(f"no alt text on {target}")
                if DOCS / "images" not in (path.parent / target).resolve().parents or not (path.parent / target).exists():
                    say(f"picture {target}")
            for target in re.findall(r"(?<!!)\[[^\]]*\]\(([^)\s]+)\)", bare):
                if target.startswith(("http", "mailto")):
                    continue
                file, _, anchor = target.partition("#")
                to = (path.parent / file).resolve() if file else path
                if not to.exists():
                    say(f"link {target}")
                elif anchor and anchor not in [heading for _, heading in headings(to)]:
                    say(f"anchor {target}")
            for tag in set(re.findall(r"</?[a-z][a-z0-9]*(?:\s[^>]*)?>", bare)):
                say(f"HTML {tag}")
            for head in re.findall(r"^\| Control \|.*$", text, re.M):
                if head != columns and "/" in name:
                    say(f"settings table with other columns: {head}")
            for line in re.finditer(r"^\|[^|\n]*\|[^|\n]*\|\n\|[-:| ]+\|\n\| !\[", text, re.M):
                if not text[:line.start()].rstrip().endswith("-->") or "<!-- compare" not in text[:line.start()][-40:]:
                    if "/compare/" in text[line.start():line.end() + 200]:
                        say("a comparison without <!-- compare --> before it")
    return found


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--check", action="store_true")
    check = parser.parse_args().check
    found = []
    for language in TEXTS:
        path, text = reference(language)
        if not check:
            path.write_text(text, "utf-8", newline="\n")
            print(f"{path.relative_to(ROOT)}: {text.count(chr(10) + '| **')} settings")
        elif not path.exists() or path.read_text("utf-8") != text:
            found.append(f"{path.relative_to(ROOT)} is out of date: run python dev/docs.py")
    if check:
        found += problems()
        print("\n".join(found) or "the documentation is in order")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
