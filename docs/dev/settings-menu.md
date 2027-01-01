# The settings menu: where a setting goes

The menu is built in `SettingsRows` (rows), `AdvancedOptions` (the pipeline's own attributes) and laid out by
`SettingsLayout`. This page is the rule book for adding a setting, so the menu stays short for players who never
open Advanced and predictable for those who do.

## The shape of a section

Each section (`RadianteOptionsScreen.Category`) has three layers, in this order:

1. **Top rows**, with no heading: the two to four things most players come to the section for
   (Ray Tracing and Quality; the four brightness sliders). Added with `addRows(...)` before any `group(...)`.
2. **Groups**, each under a heading that folds (`group("name")`):
   - `addRows(...)`: rows anyone may want. Plain words, an effect you can see, safe at any value.
   - `addAdvanced(...)`: rows for tuning, shown a step in and only while Advanced is on.
   - A group with only advanced rows does not exist without Advanced. A search still counts what it holds
     ("N more in Advanced").
3. **Pipeline attribute groups** (`AdvancedOptions.place`): every module attribute with no row of its own, advanced only.

Nothing is ever removed from the menu to simplify it: it moves to `addAdvanced`.

Without Advanced, a row that does nothing as things are set is not shown: `blockedReason` in
`RadianteOptionsScreen` says which (Cloud Shadows without volumetric clouds, Wind Strength without wind). With
Advanced on, or with ray tracing off, it is there in grey and its description says why. A setting that hangs on
another one therefore needs its case there, and its line in `AFFECTS`.

## What a row does by itself

- **Its default.** The arrow that puts a row back and "Default: ..." in its description are read off a screen that is
  never shown, put back as Reset to Defaults does (`RadianteOptionsScreen.readDefaults`). A new option only needs its
  default in `resetToDefaults`; a pipeline attribute's comes from the pack or the module.
- **Changed, not applied.** The amber mark and the number on Apply compare each row with what it held when the screen
  was opened or last applied. A row that acts at once and holds no value goes in `instantRows` (`actionRow` does it).
- **Its value.** A `Boolean` with the usual On and Off is a switch, an `Enum` gets an arrow on each side, an
  `IntRange` a track.
- **The search** looks at every row, advanced or not, by name, and by description when no name matches.

## The sections

| Section | What belongs there | Groups |
|---|---|---|
| Quality | What decides how the frame is produced: ray tracing, the quality level, upscaling, frame generation | Ray Tracing (the tracer and Flux's own settings), Upscaling, Frame Generation |
| Image | How the finished picture looks: style, exposure, tone, HDR, camera effects | Tone & Exposure, HDR, Camera Effects |
| Lighting | How bright things are and what casts light | Light Sources |
| Sky & Water | Everything above the ground and in the air, and how the water looks | Sky, Clouds, Fog, Water |
| Extras | What Radiante adds to the world that Minecraft does not have and ray tracing does not need: a switch each | Weather, World, Player |
| Performance | Settings whose point is speed, not look | Materials, Ray Tracing, World Building (advanced) |
| Other | Interface and compatibility, and what fits nowhere else | none |
| Debug | Developer tools; only with Advanced on. There are no chat commands: a tool is a row here | Shader Pack, Test Worlds |

## Adding a setting

0. **Is it a look?** The quality levels (`QualityPreset`) set only how well Minecraft's look is drawn. Another look, however
   costly, is never part of a level: it is an extra, off by default, as Realistic Clouds and Water is.
   **Is it an extra?** An effect of its own, that the picture is complete without (footprints, frost, wind), goes in
   Extras with its switch, wherever its shader is. A setting of the light, the sky or the picture does not.
1. **Pick the section by what the player sees change**, not by which module implements it. A look setting never
   goes in Performance because it happens to cost frames: the tooltip's performance impact says that.
2. **Pick the group**, or add one when three or more rows share a subject none of the groups covers. A new group
   needs `options.radiante.group.<name>` in all three lang files.
3. **Basic or advanced?** Basic only if all of these hold:
   - a player with no rendering knowledge understands the name;
   - the change is visible in the world within seconds;
   - no value of it breaks the picture or needs another setting changed first.
   Otherwise it is advanced. An on/off switch is basic, its fine tuning (strength curves, times, sample counts,
   scopes) is advanced. When in doubt, advanced.
4. **Keep a basic group to about five rows.** If a sixth basic row is needed, one of the six is probably advanced.
5. **Order inside a group**: the on/off switch first, then its main strength, then the rest from most to least used.
6. **Never put a row at the top of a section** unless it replaces one there; the top is not a place for new things.
7. Lang keys in `en_us`, `es_es` and `zh_cn`; a tooltip for every row; the row in `docs/en/settings` and
   `docs/es/opciones`; an entry in `OptionImpact` if it costs frames.

## Checking it

`section=<CATEGORY>` in a dev script opens the menu on a section; `opt=advancedSettings=false|true` switches the
mode. Take a capture of the section in both modes and read it as a player would: without Advanced a section should
fit on one screen without scrolling.
