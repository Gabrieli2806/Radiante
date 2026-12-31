[← Settings](../settings.md) · [Index](../README.md)

# Performance

For tips on which of these to change first, see [Quality and performance](../quality-and-performance.md).

![Radiante settings: Performance](../../images/ui/settings-performance.png)

Defaults are radiante-pt's, the Bedrock RTX look ([bedrock-rtx.md](../bedrock-rtx.md)).

How much light is worked out each frame is set in [Quality](quality-and-upscaling.md).

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Mirror Smoothness Limit** | 0% – 200% | 30% | Metals at least this smooth are drawn as clean, sharp mirrors. 0% turns this off. |
| **Water Texture** | 0% – 100% | 10% | How much of the resource pack's water texture shows over the surface, as Bedrock RTX draws it. 0% is clear, see-through water without the pattern. |
| **Clear Teal Water** | 0% – 100% | 0% | How far the water of every biome is moved towards clear teal water: red is absorbed within a few blocks while green and blue carry on for dozens, so you see the bottom and the light shafts far off. 0% is the pack's own water. |
| **Carved Surfaces** (parallax) | On / Off | On | Depth on resource pack textures that have height maps — bricks and stones stand out. Off: flat textures and somewhat faster. Without a pack that has height maps, this control changes nothing visually. |
| **Carved Depth** (advanced) | 0% – 200% | 100% | How deep Carved Surfaces carves the textures: packs make their height maps for different depths, so one that looks too deep or too flat can be set here. 0% is flat (the normal map still shows). Greyed out when Carved Surfaces is off. Costs nothing. |
| **Bedrock Pack Materials** | On / Off | On | Bedrock RTX packs (`.mcpack`): metal, roughness and what glows are read straight from the pack's MER maps at full detail, as Bedrock does, instead of from the converted copy (ore specks and metal edges keep their reflections). No effect on Java packs. |
| **Texture Detail** | Automatic · Full · Half · Quarter | Automatic | How much of a high resolution resource pack's detail the ray tracer keeps. It keeps its own copies of the textures (colour, specular and normal maps), and with packs of 128 pixels a block or more they take a gigabyte and more of video memory; once that runs out, every frame slows down. Automatic keeps up to 128 pixels a block, and less only if the copies would take more than a fifth of the video memory left to the game. Half and Quarter trace a 128 px pack as 64 or 32 px; never under 16 px. Menus, the hand and the inventory keep full detail either way. Changing it reloads the resource packs. |
| **Background Frame Rate** | Off – 60 | 15 | The most frames a second while Minecraft is on screen but another window has the focus, so the graphics card rests instead of tracing at full load. Off removes the cap. |
| **Keep the Phone Cool** (phones only) | On / Off | On | The frames a second follow the heat: 60 while the phone is cool, 30 once it holds its GPU back. Where not even 30 fit, the world is drawn smaller and stretched to the screen. Off, the game runs as fast as it can until the phone is hot, and the phone then slows it down much more than this does. Minecraft's own Max Framerate still counts when it is lower. |
| **Chunk Building** | Automatic · Manual | Automatic | Automatic sizes chunk building to your CPU (1 to 6 threads, 4 to 12 sections per batch and batches) so it does not starve the game while chunks load. Manual shows the three sliders below. |
| **Chunk Threads** | 1 – half your logical cores | What Automatic picks for your CPU | CPU threads that turn loaded chunks into ray tracing geometry. More loads new areas faster when you fly or teleport, but competes with the game (and, in singleplayer, with the integrated server generating those same chunks) for CPU. Lower it if the game stutters while loading terrain; raise it if chunks visibly take a while to pop in. |
| **Chunk Batch Size** | 1 – 64 | What Automatic picks for your CPU | How many chunk sections are sent to the GPU in one acceleration structure build. Higher fills the world in faster but can cause frame time spikes while loading; lower is smoother but slower to catch up. |
| **Chunk Batches** | 1 – 64 | What Automatic picks for your CPU | How many of those builds may be in flight on the GPU at once. Higher loads faster on strong GPUs and uses more video memory; lower it if you see hitches or run out of VRAM. |
| **Block Emission** | On / Off | On | Blocks that give off light (torches, lava, glowstone...) light up the world around them. Off saves some performance, but light sources then only glow themselves — Block Light Sampling (in [Lighting](lighting.md)) needs it. |

## Why the Chunk Threads maximum is half your cores

It is not an arbitrary number: on a 24-thread CPU, measuring with 20 building threads dropped the
frame rate from 120 to about 65 for several seconds after every teleport, while 4 threads held the
game above 110 FPS and loaded the area just as fast. More threads than your CPU can spare without
taking them from rendering just makes the game run worse, not load sooner.
