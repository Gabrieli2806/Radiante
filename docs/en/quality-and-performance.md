[← Back to index](README.md)

# Quality and performance

How to get more FPS, and what each quality level sets. For every control of the Performance section one by one, see
[settings/performance.md](settings/performance.md).

## Start with Optimize for my GPU or the Quality level

Press **Optimize for my GPU** in the left sidebar of Radiante's settings (`F6`) while in a world: Radiante hides the menu for half a second to measure your GPU's real pass timestamps and `VK_EXT_memory_budget` video memory headroom at your current window resolution, then stages the best upscaler pipeline (DLSS Ray Reconstruction on supported NVIDIA cards, XeSS on Intel Arc, FSR elsewhere), quality tier, render distance, texture detail, NVIDIA Reflex and automatic chunk building. Press **Apply** (or **Done**) to keep the result, or **Undo** to revert. Running it from the title screen before joining a world estimates from your GPU model, resolution and VRAM budget instead.

The **Quality** selector, at the top of the [Quality section](settings/quality-and-upscaling.md), sets the controls
that cost the most at once, in combinations already tested:

| Level | Upscaler mode | Volumetric Fog | Clouds | Render Distance | Carved Surfaces |
|---|---|---|---|---|---|
| **Low** | Ultra Performance | Off | Off | 8 chunks | Off |
| **Medium** | Performance | Off | Vanilla | 12 chunks | Off |
| **High** | Balanced | On | Vanilla | 16 chunks | On |
| **Ultra** | Quality | On | Vanilla | 24 chunks | On |

And how much light is worked out each frame:

| Level | Full-Resolution Light | Soft Light Rays | Light Updates | Sharp Shadows in Reflections |
|---|---|---|---|---|
| **Low** | Off | 1 | 8 | Off |
| **Medium** | Off | 1 | 32 | On |
| **High** | On | 1 | 64 | On |
| **Ultra** | On | 2 | 128 | On |

A level looks the same on every system. A phone sets two things lower, for its memory and its heat: the render distance
(4, 6, 8 and 10 chunks) and the upscaler mode (Ultra Performance, and Performance at Ultra).

A level sets how well the picture is drawn, never its style: even Ultra keeps Minecraft's own clouds and water. Volumetric
clouds and realistic waves are an extra, [Realistic Clouds and Water](settings/extras.md#world), which no level turns on
or off.

Block Light Sampling stays on at every level. The mode applies to whichever upscaler you use (DLSS Mode, or
Upscaling Mode with FSR and XeSS). Changing one of these controls by hand shows **Custom**; a fresh install may show
Custom too, because the defaults match no level exactly.

<!-- compare -->
| Low | Ultra |
|---|---|
| ![Low](../images/compare/quality-low.webp) | ![Ultra](../images/compare/quality-ultra.webp) |

## What costs the most

GPU time of a frame with Radiante Flux, measured on an RTX 5070 at 1920x1080 in three rooms of the test gallery
(2026-12-31), from DLSS Ultra Performance: 3 ms.

| Control | Cost | Notes |
|---|---|---|
| **Upscaler mode** | Performance +45%, Quality +115%, DLAA four times | The biggest lever. Touch it first. |
| **Block Light Sampling** | ~20% | Off is much noisier at night and in caves. Usually worth keeping. |
| **Volumetric Fog** | ~5% | |
| **Carved Surfaces** | ~5% | |
| **Volumetric clouds** | Up to 10%, with the sky in view | |
| **Render distance** | Not measured here | More chunks take more memory and more time to load. |

Held Item Light and First Person Shadow cost nothing measurable.

### Minecraft's own video settings

With ray tracing on, these change neither the picture nor the frame time (measured 2026-11-12, both on and off, GPU
time per pass the same within noise). Leave them as you like for when ray tracing is off:

- **Smooth Lighting**: the traced light replaces it.
- **Entity Shadows**: the round shadow under mobs is not drawn; they cast their own shadows.
- **Mipmap Levels**, **Texture Filtering** and its anisotropy: the tracer picks each texture's detail by its own
  measure of the pixel's size on the surface.
- **Improved Transparency**: see-through blocks are traced in order anyway.
- **Chunk Fade-In** and **Chunk Update priority**: the traced world builds its chunks with its own threads (see
  Chunk Threads).
- **Cutout Leaves**: leaves stay see-through either way.

**Biome Blend** still applies: the grass, foliage and water colours come from Minecraft's own.

## Specific problems

**Out of video memory:** lower **Chunk Batches** (Performance section) and the render distance. Distant Horizons'
own distance uses VRAM too.

**Stutter when flying or teleporting:** raise **Chunk Threads** if the CPU has room, but not past half your logical
cores ([why](settings/performance.md#why-the-chunk-threads-maximum-is-half-your-cores)). If the stutter comes when
chunks are built, lower **Chunk Batch Size**.

**The first world after an update is slow to open:** shaders compile again after an update or a new driver, from a
few seconds to a minute. Radiante starts this on the title screen with a progress popup, and remembers it in
`radiante/warmup.properties`. Deleting `radiante/cache` makes it run again.

## Frame generation

With 60+ real FPS on a 144 Hz or faster monitor, [frame generation](upscalers.md#frame-generation) adds smoothness
without lowering quality, at some latency that Reflex offsets. FSR works on any GPU (2x); DLSS on NVIDIA (up to 4x on
RTX 50).

## Reference numbers

A documented preset for mid-range GPUs (an RTX 3060 or RX 6700 at 60 fps, 12 chunks) is tracked in
[issue #21](https://github.com/Gabrieli2806/Radiante/issues/21). Share your own numbers on
[Discord](https://discord.gg/DhBbAzugZ9).
