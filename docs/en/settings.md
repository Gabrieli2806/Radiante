[← Back to index](README.md)

# Settings

Open them with `F6` in a world, or from Options → Video Settings → Radiante (title screen included).

![Radiante settings: Quality](../images/ui/settings-quality.png)

## How the screen works

- **Sections** are on the left; the panel on the right describes the setting under the mouse.
- **Apply** applies your changes and keeps the screen open; **Done** applies and closes; **Undo** drops what changed
  since the last Apply. Changes compile in the background with a progress popup at the top right.
- **Before / After** (the split-frame icon in the top bar, while in a traced world, or its own key in Controls,
  unbound by default) applies your changes, hides the panels and the hands and splits the screen: on the left the game
  without Radiante (**RADIANTE OFF**, taken as the comparison opens: ray tracing goes off for two seconds while it is
  taken), on the right the live traced world, named by its shader pack. Click either label to choose what it shows:
  the left one Radiante off or a shader pack to take the picture with (the pack is put on, pictured and taken off
  again), the right one the live picture's shader pack, which stays chosen. Drag the divider, move it with the mouse
  wheel or Left / Right (Home / End for the edges), the split-frame icon at the top centres it, and holding **Space**
  shows the left side on the whole screen. **Esc** or the arrow icon returns.
- **Search** finds a setting in any section by name.
- **Advanced** (bottom) shows the fine-tuning controls of each section in folding groups, and adds the Debug section.
- **Reset to Defaults** (bottom left) returns everything to a fresh install. Hold **Ctrl** to turn it into **Rebuild
  Shaders**, for when the picture looks wrong after a change.
- **HDR Output** and installing an upscaler apply after a restart. Leaving the screen lists what is pending.

The panel also shows each setting's **performance impact** (None, Low, Medium, High or Varies), why a grey row does
nothing right now, and which other settings it replaces.

## Sections

Each section starts with the few settings most players want, then groups under headings that fold (Clouds, Fog, Rain...). With **Advanced** off a group shows only its everyday settings; turning it on adds the tuning ones, a step in under the same heading, and the Debug section. The search finds every setting either way, and says how many it found that need Advanced.

| Section | What is in it |
|---|---|
| [Quality](settings/quality-and-upscaling.md) | Ray tracing on/off, quality level, pipeline and upscaler, resolution, frame generation, Reflex |
| [Image](settings/image.md) | Picture style, tone mapping, exposure, sharpness, HDR, motion blur, depth of field |
| [Lighting](settings/lighting.md) | Brightness, translucency, block light sampling, ReSTIR, held light, entity light reach |
| [Sky & Fog](settings/sky-fog-water.md) | Atmosphere, sun path, stars, clouds, fog, biome ambiance |
| [Water & Weather](settings/sky-fog-water.md) | Rain, puddles, snow, water, wind |
| [Performance](settings/performance.md) | Light bounces, reflections, cache, parallax, chunk building |
| [Other and Debug](settings/other-and-debug.md) | Block outline, other mods' overlays; debug views and logs (Advanced) |
| *A shader pack's name* | That pack's own settings, when one other than Radiante PT is in use |
| Addons | Options of mods built on Radiante ([API](api.md#radianteaddons)) |

A setting only shows when the pipeline, GPU or shader pack supports it: DLSS Mode only with RT-DLSS, Reflex only on
NVIDIA, frame generation not with HDR. If something here is missing from your screen, that is why.

## Presets

**Presets**, next to the search box, keeps your looks: save the current one, switch with a click, copy one as a code
to share, or import a code. A preset holds lighting, sky, fog, water, tone and camera effects; the upscaler, frame
generation and HDR stay as they are.

<!-- Screenshot pending: the Presets screen -->

## Shader packs

**Shader Packs**, beside Presets, chooses the path tracer:

- **Radiante PT** (default): the Bedrock RTX look.
- **Pixelated Lighting** (built in): shadows and reflections in the texture's pixels.
- Packs you add to `radiante/shaderpacks/` (**Open Folder**), as a `.zip` or a folder. This is Radiante's own
  folder, not the `shaderpacks/` folder Iris and OptiFine use.

Iris can be installed alongside. While Iris has one of its own shader packs on, ray tracing waits and Iris draws
that pack, as the two drew over each other; a notice says so, and ray tracing returns when the Iris pack is turned
off. Iris with no pack on changes nothing.

Select a pack and press **Use**. If it fails to load or compile, Radiante goes back to Radiante PT and shows the
error (**Copy Error** for the pack's author). Each pack keeps its own settings, and a pack other than Radiante PT
adds a section named after it, with its presets and settings.

<!-- Screenshot pending: the Shader Packs screen and a pack's settings page -->

Making your own: [Making a shader pack](shader-packs.md).

## Keyboard and controller

| Keyboard | Controller (Controlify) | Does |
|---|---|---|
| Up / Down | D-pad, left stick | Move through settings and buttons |
| Left / Right (Shift: ×10) | Right stick left / right (×10) | Move a slider, step a list |
| Enter / Space | A | Toggle, press, fold a group |
| Tab / Shift+Tab | RB / LB | Next / previous section |
| | B | Leave, like **Done** |
| | X / Y | Apply / Undo |
