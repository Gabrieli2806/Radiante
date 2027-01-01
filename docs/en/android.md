[← Back to index](README.md)

# Radiante on Android (experimental)

![Minecraft on a phone, ray traced: a river between birches at sunset, with the sky mirrored in the water](../images/android/river-sunset.webp)

Radiante also runs on Android phones that trace rays in hardware. It is the same Minecraft Java and the same mod as on a
computer, with real ray traced light, shadows and reflections. **Every picture on this page was taken on a phone**, a Galaxy Z
Fold 7.

> [!WARNING]
> It is experimental. It has only been played on two phones, it makes the phone hot, and it may not start on yours.

## What you need

| | |
|---|---|
| A phone with hardware ray tracing | A Samsung Galaxy S23 or newer, or one with an equivalent chip: a Snapdragon 8 Gen 2, Dimensity 9200 or Exynos 2200, or newer. Its Vulkan driver needs ray queries (`VK_KHR_ray_query`) |
| A launcher for Minecraft Java | One that runs this Minecraft version with Java 25 on the phone's **own Vulkan driver**. One that goes through OpenGL does not work |
| The Fabric jar | The same as for a computer. The renderer for phones is inside |

### Phones tested

These two. The others with such a chip should work, and nobody has tried them yet.

| Phone | Chip | Result |
|---|---|---|
| Galaxy Z Fold 7 | Snapdragon 8 Elite (Adreno 830) | Works, folded and open. Where the pictures come from |
| Galaxy S23 Ultra | Snapdragon 8 Gen 2 (Adreno 740) | Works from the version after 1.5.0 on, at about 30 FPS, as a player tells. Its driver refuses the shaders of 1.4.0 |

Did you try another one? Tell us on [Discord](https://discord.gg/DhBbAzugZ9), with your `latest.log`.

> [!NOTE]
> With 1.4.0 and older, launchers that keep the game in the phone's shared storage, such as Zalith Launcher, say
> `renderer not loaded`: Android only lets an app load code from its own folder. 1.5.0 takes care of it.

## Install

1. In your launcher, create an instance with Fabric for a Minecraft version Radiante has.
2. Put Fabric API and Radiante's jar for that version in its `mods` folder.
3. In the launcher's settings, choose the phone's own Vulkan driver.
4. Start the game. The first start takes longer: the shaders compile for your phone, and a popup shows the progress.
5. Enter a world. Radiante is on.

## What it looks like

The light is the same as on a computer: the sun and its shadows, lamps, reflections in the water, rain, lava and fog.

This is the game while you play, with the settings a phone starts with:

![The river at sunset while playing, with a phone's first settings](../images/android/playing.webp)

The rest were taken in [Photo Mode](photo-mode.md) at the light and reflections of Ultra. All but the mangrove and the rain have every
pixel of the screen traced, which takes the phone about a minute a picture. Playing, it traces a smaller picture and enlarges it, with
softer detail and some noise.

![A lake in a taiga in the morning, with the bottom seen through the water](../images/android/forest-lake.webp)

![Cherry trees over a ravine, with a snowy mountain behind](../images/android/cherry-valley.webp)

![Icebergs at sunset, with the sun mirrored in the sea](../images/android/icebergs.webp)

![Badlands at sunset, with long shadows on the sand](../images/android/badlands.webp)

![A frog on a lily pad in a mangrove swamp, with the sun through the haze](../images/android/mangrove-frog.webp)

![A campfire lighting a clearing at night](../images/android/campfire.webp)

![Lanterns in the rain, mirrored in the wet ground](../images/android/rain.webp)

![The Nether, lit by lava](../images/android/nether.webp)

On a phone that opens, it adapts to the screen and draws the same number of pixels, so it runs about as fast:

![The coast at sunset on the phone's open, nearly square screen](../images/android/unfolded-sunset.webp)

## The menu, with a finger

The settings are the computer's, with larger rows, arrows and sliders. Drag to scroll, and **press and hold** a setting to read
what it does without changing it. If you use a mouse or a controller, turn off **Touch-Friendly Menu** in
[Other](settings/other-and-debug.md).

![Radiante's settings on a phone: the Quality section, with GSR 2 as the upscaler](../images/android/menu-quality.webp)

![Radiante's settings on a phone: the Extras section, with the weather's settings](../images/android/menu-extras.webp)

## Speed and heat

A phone can run at full speed only while it is cool. On the Fold 7, with the settings it starts with and on battery:

| The phone is | Frames a second |
|---|---|
| Cool or warm | 30 or more, up to 60 |
| Hot to the touch, after long play | 14 to 29 |

**[Keep the Phone Cool](settings/performance.md)** is on from the start. It aims at 60 frames a second, goes down to 30 when the
phone slows its GPU, and then draws a smaller picture, so that you can go on playing.

For more frames:

- Do not play while it charges: it heats up much sooner.
- Take off a thick case.
- Keep the render distance low. It starts at 6 chunks.
- Lower the **Quality Level**, or **Output Resolution**.

## How it differs from a computer

- The ray tracer is the same, Radiante Flux, with fewer rays to start with.
- The picture is enlarged with **Snapdragon GSR 2**, whatever your phone's brand. DLSS, FSR 3, XeSS, frame generation and HDR are not
  there.
- It starts light. Every setting can be chosen, and the ones that are heavy for a phone say so.
- There is more noise than on a computer, most of all indoors and while you move.
- Shader packs built on Radiante work. One with a pipeline of its own does not, unless its author made it for phones.

## If it does not work

| What you see | What it means |
|---|---|
| `renderer not loaded` | The launcher keeps the game in shared storage (see above). Update to 1.5.0, or use a launcher that keeps it in its own folder |
| `the pipeline could not be built` | The phone's driver refused the shaders. Send your `latest.log`: it says which one and why |
| Minecraft's normal graphics | The phone or the launcher's driver has no ray queries. The lines with `[Support]` in the log say what is missing |
| `ray tracing is off on this device` | The phone's driver closed the game twice while it prepared the shaders, so Radiante leaves ray tracing off. Send us the text on that screen |
| The game closes by itself | Usually memory: close other apps and lower the render distance |

The log is `logs/latest.log`, in the instance's folder. How the phone's renderer is made is in the [developer
documentation](../dev/android.md).
