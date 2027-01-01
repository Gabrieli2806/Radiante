# Radiante

**Ray-traced rendering for Minecraft Java**, on Minecraft's own Vulkan backend. For Minecraft 26.4.1 and 26.3 (Fabric,
NeoForge and Forge) and 26.2 (Fabric).

[Modrinth](https://modrinth.com/project/radiante) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/radiante) ·
[Discord](https://discord.gg/DhBbAzugZ9) · [Documentation](docs/en/README.md) ·
[Issues](https://github.com/Gabrieli2806/Radiante/issues) · Languages: **EN** · [ES](README.es.md)

![Radiante with DLAA: a lush cave open to the sunrise, with sun shafts in the fog over a small pond](docs/images/scenes/hero.webp)

| Radiante off (vanilla) | Radiante on (DLAA) |
|---|---|
| ![A river at dusk, vanilla](docs/images/compare/river-sunset-off.webp) | ![A river at dusk with pink clouds and birches mirrored in the water](docs/images/compare/river-sunset-on.webp) |
| ![A frog on a lily pad, vanilla](docs/images/compare/frog-off.webp) | ![Close-up of an orange frog on a lily pad, reflected in the water](docs/images/compare/frog-on.webp) |

| | |
|---|---|
| ![A mangrove swamp in golden haze](docs/images/compare/mangrove-on.webp) | ![A turquoise lake in an old growth taiga](docs/images/compare/taiga-lake-on.webp) |
| ![Cherry trees over a ravine, with a snowy mountain behind them](docs/images/compare/cherry-valley-on.webp) | ![Tulips and a bee with the sun low behind them](docs/images/compare/tulips-on.webp) |

Eighteen scenes, each with Radiante off and on: **[Gallery](docs/en/gallery.md)**. Taken in Photo Mode with the Vanilla RTX
resource pack.

## Features

- **Ray tracing** of the whole world: sunlight, shadows, bounced light, reflections and block lights, on
  Windows and Linux.
- **The Bedrock RTX look** by default, and Bedrock RTX `.mcpack` resource packs read directly. LabPBR packs too.
- **Sky and weather:** physical sky, volumetric fog and clouds, rain with wet ground and puddles, a look of its own
  for every biome.
- **Upscalers:** FSR built in, and DLSS with Ray Reconstruction from your NVIDIA driver. Frame generation and NVIDIA
  Reflex. Nothing is downloaded.
- **HDR output**, motion blur and depth of field.
- **Shader packs** to make your own look, and **presets** to save and share yours.
- **Distant Horizons** far terrain, traced too (experimental).
- **Android phones** that trace rays in hardware ([experimental](#android-experimental)).
- **Light:** about 20 MB per loader. It runs on the Vulkan device Minecraft already creates.

## Requirements

- A GPU with Vulkan ray tracing: NVIDIA RTX 20+, AMD RX 6000+ or Intel Arc.
- Windows 10/11 x64, or Linux x86-64 with glibc 2.35+.
- Java 25, and Fabric (with Fabric API), NeoForge or Forge.

Exact versions: [Getting started](docs/en/getting-started.md).

## Android (experimental)

![Minecraft on a phone, ray traced: a river at sunset](docs/images/android/river-sunset.webp)

The same jar runs on phones whose GPU traces rays, through a launcher that plays this Minecraft on the phone's own Vulkan
driver. **It is for a Samsung Galaxy S23 or newer, or a phone with an equivalent chip**: a Snapdragon 8 Gen 2, Dimensity 9200 or
Exynos 2200, or newer. It has been tested on two, a Galaxy Z Fold 7 (Snapdragon 8 Elite) and a Galaxy S23 Ultra (Snapdragon 8
Gen 2, from the version after 1.5.0 on); on the others it should work, and nobody has tried yet.

- The ray tracer is the computer's, Radiante Flux, with fewer rays to start with.
- It aims at 30 FPS or more and the look of the computer's, with fewer rays: expect more noise and a softer picture.
- It starts light, and every setting of the ray tracer can be chosen. DLSS, FSR 3, XeSS, frame generation and HDR are not there.

What it needs, and what to expect: [Android](docs/en/getting-started.md#android-experimental).

## Install

1. Install Fabric (with Fabric API), NeoForge or Forge for your Minecraft version.
2. Put the Radiante jar for that loader in `mods`.
3. Start the game and enter a world. Press `F6` for Radiante's settings.

Something not working? See [Troubleshooting](docs/en/troubleshooting.md).

## Documentation

| For | Start here |
|---|---|
| Players | [Documentation](docs/en/README.md): settings, upscalers, HDR, Bedrock packs, troubleshooting |
| Mod authors | [Making mods for Radiante](docs/en/api.md) |
| Shader pack authors | [Making a shader pack](docs/en/shader-packs.md) |
| Contributors | [CONTRIBUTING.md](CONTRIBUTING.md) and the [developer docs](docs/dev/README.md) |

## Licence

[GPL-3.0](LICENSE), with [additional permissions](LICENSE-EXCEPTION.md) for the NVIDIA and Intel runtime libraries and for shader
packs, which keep their own licence when they use only Radiante's pack interface.

Radiante is not affiliated with, endorsed by or sponsored by Mojang, Microsoft or NVIDIA. Minecraft, Minecraft Bedrock,
Bedrock RTX and NVIDIA are trademarks of their owners; their names are used only to describe compatibility with
their resource packs and the look radiante-pt's defaults aim for.

<sub>Note: Radiante began as a modified version of [Radiance](https://github.com/Minecraft-Radiance/Radiance) (GPL-3.0) and has been developed on its own since 2026.</sub>
