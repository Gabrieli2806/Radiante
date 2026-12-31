[← Back to index](README.md)

# Settings

Open them with `F6` in a world, or from Options → Video Settings → Radiante (title screen included).

![Radiante settings: Quality](../images/ui/settings-quality.png)

## How the screen works

- **Sections** are on the left. Rest the mouse on a setting to read what it does: in the panel on the right, or
  under the setting when the window has no room for the panel.
- **Changing a setting:** click a switch; click either arrow beside a value to go back or forward in its list (a
  right click goes back too); drag or click a slider's track.
- **Going back to a default:** a setting that is not at its default shows a small arrow beside its value under the
  mouse; click it, or press **Delete**. The description says what the default is.
- **Apply** applies your changes and keeps the screen open; it counts what is not applied yet, and those settings
  have an amber mark at their left. **Done** applies and closes; **Undo** drops what changed since the last Apply.
  Changes compile in the background with a progress popup at the top right.
- **Before / After** (the split-frame icon in the top bar, while in a traced world, or its own key in Controls,
  unbound by default) applies your changes, hides the panels and the hands and splits the screen: on the left the game
  without Radiante (**RADIANTE OFF**, taken as the comparison opens: ray tracing goes off for two seconds while it is
  taken), on the right the live traced world, named by its shader pack. Click either label to choose what it shows:
  the left one Radiante off or a shader pack to take the picture with (the pack is put on, pictured and taken off
  again), the right one the live picture's shader pack, which stays chosen. Drag the divider, move it with the mouse
  wheel or Left / Right (Home / End for the edges), the split-frame icon at the top centres it, and holding **Space**
  shows the left side on the whole screen. **Esc** or the arrow icon returns.

  ![Before / After: the left half is Minecraft without Radiante, the right half is ray traced](../images/ui/before-after.png)

- **Search** finds a setting in any section, the advanced ones too: by name, or by its description when no name
  has the words. Capitals and accents do not matter.
- **Advanced** (bottom) shows the fine-tuning controls of each section in folding groups, and adds the Debug section.
  With it off, a setting that does nothing as things are set (Cloud Shadows without volumetric clouds) is not shown.
- **Reset to Defaults** (bottom left) returns everything to a fresh install. Hold **Ctrl** to turn it into **Rebuild
  Shaders**, for when the picture looks wrong after a change.
- **HDR Output** applies after a restart. Leaving the screen lists what is pending.

The panel also shows each setting's **performance impact** (None, Low, Medium, High or Varies), why a grey row does
nothing right now, and which other settings it replaces.

## Sections

Each section starts with the few settings most players want, then groups under headings that fold (Clouds, Fog, Rain...). With **Advanced** off a group shows only its everyday settings; turning it on adds the tuning ones, a step in under the same heading, and the Debug section. The search finds every setting either way.

| Section | What is in it |
|---|---|
| [Quality](settings/quality-and-upscaling.md) | Ray tracing on/off, quality level, automatic setup, upscaler, resolution, frame generation, Reflex |
| [Image](settings/image.md) | Picture style, tone mapping, exposure, sharpness, HDR, motion blur, depth of field |
| [Lighting](settings/lighting.md) | Brightness, translucency, block light sampling, held light, entity light reach |
| [Sky & Water](settings/sky-fog-water.md) | Atmosphere, sun path, stars, clouds, fog, water |
| [Extras](settings/extras.md) | What Radiante adds beyond ray tracing: wet ground, puddles, snow, wind, biome ambiance, water foam and ripples, seamless glass, held light |
| [Performance](settings/performance.md) | Mirrors, parallax, texture detail, chunk building |
| [Other and Debug](settings/other-and-debug.md) | Block outline, other mods' overlays; debug views and logs (Advanced) |
| [Advanced reference](settings/advanced-reference.md) | The fine-tuning settings that only show with **Advanced** on, with ranges and defaults |
| *A shader pack's name* | That pack's own settings, when one other than Radiante Flux is in use |
| Addons | Options of mods built on Radiante ([API](api.md#radianteaddons)) |

A setting only shows when the pipeline, GPU or shader pack supports it: DLSS Mode only with DLSS, Reflex only on
NVIDIA, frame generation not with HDR. If something here is missing from your screen, that is why.

## Presets

**Presets**, next to the search box, keeps your looks. **Save Current Look** adds the one the game has now and lets you
type its name; **Import Code** adds one whose code you copied. Pick a preset to see which settings it would change,
then:

- **Apply** (or a second click) switches to it.
- **Copy Code** copies it as text, to send to someone.
- **Overwrite** replaces it with the look the game has now, under the same name, after a second click.

A preset holds light, sky, water, extras, tone and camera effects; the upscaler, frame generation and HDR stay as they
are. It says which shader pack it was made with when that is not the one in use.

![The Presets screen](../images/ui/presets.png)

## Shader packs

![The Shader Packs screen](../images/ui/shader-packs.png)

**Shader Packs**, beside Presets, chooses how the world is drawn:

- **Radiante Flux** (default): the Bedrock RTX look.
- **Pixelated Lighting** (built in): shadows and reflections in the texture's pixels.
- Packs you add: drop the `.zip` on this screen, or put it in `radiante/shaderpacks/` (**Open Folder**), as a `.zip` or a folder. This is Radiante's own
  folder, not the `shaderpacks/` folder Iris and OptiFine use.

Radiante stays off while Sodium is installed, and so with Iris, which needs it: see the [questions](faq.md#can-i-use-it-with-sodium-iris-or-optifine).

Select a pack and press **Use**. If it fails to load or compile, Radiante goes back to Radiante Flux and shows the
error (**Copy Error** for the pack's author). Each pack keeps its own settings, and a pack other than Radiante Flux
adds a section named after it, with its presets and settings. **Settings**, on the pack in use, opens
it.

A pack made for Radiante PT, the ray tracer Radiante had up to 1.5.0, says so on this screen: if only part of it was, the rest is
still drawn; if all of it was, it cannot be used.

![A shader pack's own section in the settings: Aether's](../images/ui/pack-settings.png)

Making your own: [Making a shader pack](shader-packs.md).

## Keyboard and controller

| Keyboard | Controller (Controlify) | Does |
|---|---|---|
| Up / Down | D-pad, left stick | Move through settings and buttons |
| Left / Right (Shift: ×10) | Right stick left / right (×10) | Move a slider, step a list |
| Enter / Space | A | Toggle, press, fold a group |
| Delete | | Put the setting back to its default |
| Tab / Shift+Tab | RB / LB | Next / previous section |
| | B | Leave, like **Done** |
| | X / Y | Apply / Undo |
