[← Back to index](README.md)

# Frequently asked questions

## Which graphics card do I need?

One with hardware ray tracing: NVIDIA RTX 20 or newer, AMD RX 6000 or newer, or Intel Arc. AMD and Intel work, but are
tested less. The details are in [Requirements](getting-started.md#requirements).

## Does it work on servers?

Yes. Radiante only changes how your game draws, so the server needs nothing and nobody else sees a difference. A server that
wants to look better with Radiante has a [page of its own](servers.md).

## Can I use it with Iris, OptiFine or Sodium shaders?

Shader packs for Iris or OptiFine do not work in Radiante: it has [shader packs of its own](shader-packs.md). While an Iris
shader pack is on, Radiante steps aside and does not trace.

## Do I need a resource pack?

No. Radiante brings its own maps for 159 vanilla textures. LabPBR packs and Bedrock RTX packs (`.mcpack`) add more detail:
see [Bedrock RTX](bedrock-rtx.md).

## Radiante PT or Radiante Flux?

They are the two ray tracers. Flux draws many more frames a second with nearly the same look and runs on any GPU with ray
queries. The [comparison](settings/quality-and-upscaling.md#the-ray-tracers) says what each one has.

## How do I get more FPS?

Lower the **Quality Level**, then use an upscaler at a faster mode. [Quality and performance](quality-and-performance.md) says
what costs the most, and **Automatic Setup** measures your GPU and chooses for you.

## Why is the picture grainy?

Each pixel traces few rays, and what cleans the noise needs some frames. It shows most in the dark and in motion. DLSS Ray
Reconstruction cleans best; with other upscalers, a slower mode or **Block Light Sampling** helps.

## The first start takes long. Is that normal?

Yes. The shaders are compiled for your graphics card once, in the background, and again after an update of Radiante or of the
driver. You can use the menus meanwhile.

## Does it work on Android?

Experimentally, on phones with hardware ray tracing: see [Android](getting-started.md#android-experimental).

## Does it work on a Mac?

No. macOS has no Vulkan driver with the ray tracing Radiante needs.

## Is it free?

Yes. The code is open, under GPL-3.0, on [GitHub](https://github.com/Gabrieli2806/Radiante). If you want to support it, there
is [Ko-fi](https://ko-fi.com/gabrieli2806).

## Something is wrong. Where do I ask?

Look in [Troubleshooting](troubleshooting.md) first. Then ask on [Discord](https://discord.gg/DhBbAzugZ9) or open an
[issue](https://github.com/Gabrieli2806/Radiante/issues), with your `logs/latest.log`.
