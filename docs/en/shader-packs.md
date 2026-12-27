# Making a shader pack

Languages: [ES](../es/paquetes-de-shaders.md) · **EN**

A shader pack is the path tracer Radiante runs: a zip of GLSL shaders and a `configs.json`. Radiante ships
Radiante PT and one pack built on it, Pixelated Lighting; players add others in `radiante/shaderpacks/` and pick them under **Shader Packs** in Radiante's settings
([settings](settings.md#shader-packs)).

This page is for pack authors, as things are today. Pack support is young: the interface packs build on is not
frozen yet, so a pack may need updating after a Radiante release. What is planned, and how packs will stay working
across releases, is in the [shader packs design](../dev/shader-packs.md).

## Start from an example

A pack builds on Radiante PT and holds only what it changes. Two examples are in the source repository,
[`examples/shaderpacks/`](../../examples/shaderpacks/): `radiante-example` (a colour grade, light through leaves,
water and sky tints) and `inkwell` (a comic-book look: banded light, poster colours, ink outlines). A pack can also do no more
than give Radiante PT's settings other defaults and grade the picture, the smallest way to make a look of your own.
`pixelated-lighting`, which comes with Radiante as a built-in pack, moves where shadow and reflection rays start (below).

1. Clone the repository and copy one of them to a new folder next to it.
2. In `configs.json`, under `"radiante"`, set `display_name`, `version`, `author`, `license`, `description` and
   `icon` ([more](#your-packs-card-and-page)). Keep `"extends": "radiante-pt@1"`.
3. Change the hook files, add settings, passes or shaders; keep only the files you change.
4. `./gradlew shaderPackExamples` zips it into `build/shaderpacks/<folder>.zip`.
5. Copy the zip to `radiante/shaderpacks/` and choose it in **Shader Packs**.

## Your pack's card and page

What players see of your pack in **Shader Packs**: its name and picture, buttons for your links, the description, a
small table, and under it a page of your own. All of it is optional.

```json
"radiante": {
    "display_name": "My Pack",
    "version": "1.0.0",
    "authors": ["Ana", {"name": "Luis", "role": "Clouds"}],
    "credits": "Based on Mellow by TheCMK",
    "license": "MIT",
    "description": "A soft look for long evenings.",
    "icon": "pack.png",
    "links": {
        "homepage": "https://modrinth.com/shader/my-pack",
        "discord": "https://discord.gg/example",
        "source": "https://github.com/me/my-pack",
        "issues": "https://github.com/me/my-pack/issues"
    },
    "extends": "radiante-pt@1",
    "api_version": 1,
    "requires": {"radiante": ">=1.2"}
}
```

| Field | Shows as |
| --- | --- |
| `authors` | Names, each a text or `{"name", "role"}`. `author`, one text, does for one |
| `credits` | What the pack is based on, and whom to thank |
| `license` | The licence, as an SPDX name (`MIT`, `GPL-3.0`) |
| `links` | A button each: `homepage`, `discord`, `source`, `issues`, `wiki` and `donate` have a name in every language; any other key is the button's own name (`"Modrinth"`). Up to 8 |
| `requires.radiante`, `api_version` | "Made for", and whether it works with the player's Radiante |

Links have to be plain `https` addresses, and Minecraft asks before it opens one, with the whole address. A field that
is written wrong is left out and the pack loads all the same: `/radiante pack validate` says which.

### The page: `about.md`

A file beside `configs.json`, written in Markdown, as a README is. Radiante shows it under the card.

| Write | Get |
| --- | --- |
| `# Title`, `## Section`, `### Part` | Headings: large, underlined, bold |
| `**bold**`, `*italics*`, `` `code` `` | **bold**, *italics*, `code` |
| `- item`, `1. item` | Lists; two spaces before one put it inside the last |
| `> note` | A quote, with a bar at its side |
| `\| a \| b \|` | A table; the row over `\| --- \| --- \|` is its heading |
| `[text](https://...)` | A link, which asks before it opens |
| `![What it shows](about/sky.png)` | A picture, on a line of its own |
| `---` | A line across |
| Three backticks before and after | A block of code |

HTML is not read, and shows as it is written.

**Pictures**

- Few of them: one at the top and one or two more say enough. They travel inside the pack, so each one makes it heavier
  to download for everyone.
- **1920x1080 at most.** The panel is a few hundred pixels wide on most screens, so a smaller one, 960x540, already
  looks sharp there and takes a quarter of the space.
- PNG files inside the pack, 4 MB each at most (and 2048 pixels a side). A tool such as
  [Squoosh](https://squoosh.app) or `oxipng` often makes one half as large. Pictures from the internet are not loaded.
- Wide ones (16:9, or a strip as Aether's, 640x240) leave more room for the text than square ones.

**Languages.** `about.es_es.md` is shown instead to those who play in Spanish, `about.zh_cn.md` in Chinese, and so on
with the code of any language of the game. Without one, `about.md` is shown. The pictures are shared.

**A good description and page**

1. `description`: one or two sentences on the look, not a list of everything. It is the first thing read.
2. The page starts with a picture, then what the pack changes, in a short list.
3. What a player has to know: what it costs in FPS, which settings it needs, what to turn off if they do not like it.
4. Where to ask for help, last.

A page to start from:

```markdown
![A morning in the valley](about/morning.png)

One or two sentences: what it looks like, and for whom.

## What it changes

- **Sky**: ...
- **Water**: ...

## Good to know

> Needs **Volumetric Fog**, which is on by default.

| If you want | Change |
| --- | --- |
| More FPS | Turn *Clouds* off |

Something looks wrong? Tell us on [Discord](https://discord.gg/example).
```

`radiante-example` has a page with one of everything to copy from; Aether has a finished one, in two languages. An edit
to the page of a folder pack shows after **Refresh**.

## Building on Radiante PT: `extends`

With `"extends": "radiante-pt"` (or `"radiante-pt@1"`, the version of Radiante PT's hooks it is written for) in the
manifest, Radiante puts Radiante PT under the pack when it loads it:

- **Files**: Radiante PT's, then yours over them. A file at the same path replaces Radiante PT's.
- **`configs.json`**: merged. Attributes, textures, buffers and passes are matched by `name`: yours are added, and an
  entry with the name of one of Radiante PT's changes only the fields you give (`{"name": "...", "default_value":
  "..."}` changes a default). A new pass runs at the end of its stage unless it says `"before"` or `"after"` another
  pass. Script variables (`global_variables`) are matched by name; `commands` you give replace Radiante PT's, and a
  `{"base": true}` command among them runs Radiante PT's there.
- **`lang/*.lang`**: Radiante PT's names, then yours.

The exact rules are in the [design, section 5](../dev/shader-packs.md#5-inheritance-and-hook-points).

With [Radiante Flux](settings/quality-and-upscaling.md#the-ray-tracers) (experimental), which is all an Android phone has, the
world is drawn with other, smaller passes, the `"ray_query"` section of its
`configs.json`. A pack that extends it gets those too, and its hooks count there as they do in Radiante PT. What a pack
does to the signals Radiante PT hands NRD (a denoiser of its own) has nothing to act on there. A pack that replaces files only
Radiante PT reads (under `pt/`, or under `world/` outside `world/phone/`) is drawn by Radiante PT even with Flux chosen, so it
looks as you made it; the Shader Packs screen says so. If yours works in both, say it with `"flux?"` in
`"requires": {"features": [...]}`. A pack that does not extend Radiante PT needs a `"ray_query"` section
of its own for it: without one Radiante PT draws the pack, and a phone turns it down.

## Hooks

Radiante PT calls a small function at the places a pack most often wants to change. Each is a file under `hooks/`
that does nothing in Radiante PT; put your own file at the same path:

| File | Function | What you can do there |
| --- | --- | --- |
| `hooks/surface.glsl` | `hookSurface(inout SampledSurface surface, uint surfaceFlags, uint bounce)` | Change a surface's colour, roughness, normal or glow after its textures are read. `radianteIsLeaves(surfaceFlags)` and the other tests in `radiante/v1/surface.glsl` say what was hit. `hookTexelCentre(surface.uv, surface.worldPos)` gives the centre of the texel hit; moving `surface.worldPos` there and setting `g_hookViewDir` lights and reflects per texel (see the Pixelated Lighting pack). Something that changes by itself every frame (a flicker, a shimmer) calls `hookChangesEveryFrame()`, so DLSS Ray Reconstruction does not blend it away while the camera stands still |
| `hooks/ray_origins.glsl` | `vec3 hookShadowOffset()`, `vec3 hookReflectionOffset()`, and optionally `float hookShadowSoftness()` (1 keeps radiante-pt's soft sun and moon shadows, 0 makes them hard; a file that has it says so with `#define RADIANTE_HOOK_SHADOW_SOFTNESS 1`). Optional too, each with its define: `bool hookPlayerShadow(uint light)` (`RADIANTE_HOOK_PLAYER_SHADOWS`) says whether the player's own body stops `RADIANTE_PLAYER_BLOCK_LIGHT`, `RADIANTE_PLAYER_HELD_LIGHT` or `RADIANTE_PLAYER_BOUNCE` in first person, where otherwise only the sun gives it a shadow, and `vec3 hookHeldLightPosition(vec3 position)` (`RADIANTE_HOOK_HELD_LIGHT_POSITION`) where the light of what the player holds comes from | Move where a hit's shadow rays and reflection rays start, apart from where it is lit: the sun's, block lights' and held lights' shadow rays (still aimed at the same light), the reflection lobe, water's and glass's reflection and mirrors (turned to the view of the moved point; give `material_state` `"depth": 4` in your `textures`). Return offsets from the hit, set in `hookSurface`; zero keeps Radiante PT's. See Pixelated Lighting |
| `hooks/rain_surface.glsl` | `vec3 hookRainPosition(vec3 worldPos)`, `float hookPuddleEdge(float puddle)` | Where rain's puddles and drop rings are looked up (camera-relative; return it unchanged to keep Radiante PT's) and how hard a puddle's rim is. See Pixelated Lighting |
| `hooks/footprints.glsl` | `hookFootprints(inout float soft, inout float packed, inout float slush, inout float snow, inout float wet, inout float rim, vec3 position, uint surfaceFlags)` | The footprints of players and mobs, each 0..1: steps in sand and mud (`soft`), snow packed down, slush, snow and water carried onto floors, and the print's rim. Scale them to make prints deeper or fainter, or set them to 0 and draw your own in `hookSurface`. See Aether |
| `hooks/glass_frost.glsl` | `hookGlassFrost(inout float growth, vec3 position)` | How far the frost on windows has grown, 0..1: Radiante PT grows it while it snows; grow it at other times (Aether: on clear cold nights) or not at all. Its colour is `hookSurface`'s, where `radianteIsGlassFrost(surfaceFlags)` tells a frost pixel |
| `hooks/falling_weather.glsl` | `hookFallingWeather(inout vec3 light, inout vec3 tint, float coverage, vec3 position, bool snow)` | The look of falling rain and snow: the light a streak or a flake adds and what it lets through of the view behind it (`snow` tells which). Radiante lays what the camera sees of them over the finished picture, after the denoiser, so they never smear. See Neon Dusk, whose rain and snow glow |
| `hooks/weather_surface.glsl` | `hookWeatherSurface(inout float wetness, inout float puddle, inout float frost, inout float snow, vec3 position, vec3 normal, uint surfaceFlags, vec2 exposure)` | Your own rain and snow on every surface, in any weather: change how wet, how much standing water, rime and snow Radiante PT lays (each 0..1), put them where and when it does not (wet caves, frost at night, snow in any biome), or set them to 0 and draw your own in `hookSurface`; `exposure` is how open the face is to the rain (x) and the snow (y) |
| `hooks/direct_light.glsl` | `hookDirectLight(SampledSurface surface, vec3 viewDir, vec3 lightDir, float NoL, inout vec3 lightBRDF)` | Change how the sun and moon light a surface (cel bands, light through leaves when `NoL < 0`) |
| `hooks/water.glsl` | `hookWaterAbsorption(inout vec3 extinction)` | Water colour: how fast each colour is absorbed |
| `hooks/sky.glsl` | `hookSky(inout vec3 radiance, vec3 direction)` | Sky colour; it also colours the light the sky casts |
| `hooks/clouds.glsl` | `hookCloudLayer(vec3 direction)` | A cloud layer over the sky: returns its light (rgb) and how much sky shows through (a). Drawn after rain and over the sun and moon |
| `hooks/cloud_shadow.glsl` | `hookCloudShadow(vec3 worldPos, vec3 lightDir)` | How much sun or moon light your clouds let through to a surface (0 to 1) |
| `hooks/stars.glsl` | `hookStars(inout vec3 radiance, vec3 direction)` | Stars or aurora in the sky the camera sees; return 0 to hide Radiante's own stars, 1 to keep them |
| `hooks/sky_emission.glsl` | `vec3 hookSkyEmission(vec3 direction, bool seen)` | Light glowing in the sky (aurora, rainbow), for every ray that reaches it, so it also lights the world; `seen` is false for rays bounced off the world: give those a cheap, smooth version |
| `hooks/celestial.glsl` | `hookSunDisc(inout vec3 radiance, vec3 direction, vec3 sunDirection, vec3 sunLight)`, `hookMoonDisc(...)` | The sun's and moon's discs: shape, size, colour. `sunLight * coverage` is as bright as Radiante's own disc; the sunlight on the world does not change |
| `hooks/water_waves.glsl` | `hookWaterWaves(inout float strength, inout float speed, inout float size)` | How steep, fast and long Radiante's waves are (Realistic and Bedrock water), caustics included |
| `hooks/water_surface.glsl` | `hookWaterSurface(inout SampledSurface surface, vec3 position, float waveHeight)` | Your own water normals, tint or foam on any water (`waveHeight` is high on the crests); `mat.transmission = 0` makes a point opaque |
| `hooks/underwater_fog.glsl` | `hookUnderwaterFog(inout vec3 colour, inout float visibility)` | The colour the view fades into under water, and how far you see |
| `hooks/underwater.glsl` | `hookUnderwater(inout vec3 color, vec2 uv)` | The picture under water: ripples, a tint. Runs with the post grade pass (`RADIANTE_HOOK_POST_GRADE`) |
| `hooks/dimension_sky.glsl` | `hookNetherSky`, `hookEndSky(inout vec3 radiance, vec3 direction, bool seen)`, `hookNetherFog`, `hookEndFog(inout vec3 colour, inout float density)` | The Nether's and the End's sky and fog (the overworld's sky is `hooks/sky.glsl`) |
| `hooks/block_light.glsl` | `hookBlockLight(inout vec3 radiance, uint kind)` | The colour and strength of block light: what torches, lava or soul fire cast, what you hold, and the glow you see. No block id: tell lights apart by colour |
| `hooks/fog.glsl` | `hookFog(float cosTheta, inout vec3 scattering, inout vec3 extinction)` | Haze and fog with Volumetric Light on |
| `hooks/post_grade.glsl` | `hookPostGrade(inout vec3 color, vec2 uv)` | Colour grade of the finished picture. Turn it on with `{"RADIANTE_HOOK_POST_GRADE": true}` in `execution_post.global_variables` |

Keep the `#ifndef`/`#define` guard of the file, and leave out the `RADIANTE_HOOK_..._DEFAULT` define the default
file has. Settings of your pack are GLSL defines, usable in any hook. Keep them compile-time unless they must change
live: Radiante PT leaves a pack only two `"runtime": true` settings. A hook file follows Radiante PT's updates by
itself, which a copied shading file does not.

Leaves and plants swaying in the wind are moved outside the pack, so there is no hook for it; a pack can turn
Radiante PT's Wind on by default (`{"name": "render_pipeline.module.ray_tracing.attribute.wind", "default_value":
"render_pipeline.true"}` in its attributes) and set `wind_strength` the same way.

### Weather, biome and time of day

`#include "common/pack_world.glsl"` in a hook gives you the weather, the biome at the camera and the time of day, in
every hook including `post_grade.glsl`:

| Function | Value |
| --- | --- |
| `radianteTime()` | Seconds of game time, running on through the days and standing still while paused: the clock for anything that moves on its own (clouds, a flicker, scan lines). `worldUBO.gameTime` starts over every twenty minutes; this one only after six hours of play |
| `radianteFrame()` | The frames drawn so far, for a pattern that changes every frame (a dither, a grain) |
| `radianteHealth()`, `radianteHurt()` | The player's health, 0 to 1, and the flash of a hit: 1 as it lands, gone in about half a second |
| `radianteFood()`, `radianteAir()` | Food and the air left under water, 0 to 1 |
| `radianteSpeed()`, `radianteSprinting()`, `radianteOnGround()` | How fast the player moves in blocks a second (about 4.3 walking), and how much they sprint and stand on the ground, 0 to 1, eased |
| `radianteRain()`, `radianteThunder()` | Rain and thunder, 0 to 1 (Iris's `rainStrength`, `thunderStrength`) |
| `radianteWaterDepth()`, `radianteWaterWidth()` | The body of water the camera is in: the water column's height and how far the water runs across, in blocks; 0 out of water |
| `radianteWetness()`, `radianteRainStoppedFor()` | The air's wetness, the rain smoothed so it lingers after rain (Iris's `wetness`), and seconds since the rain stopped (0 while it rains), for what follows rain for minutes |
| `radianteBiomeTemperature()`, `radianteBiomeDownfall()` | The biome's temperature and downfall |
| `radianteBiomeSnowy()`, `radianteBiomeDry()`, `radianteBiomeRainy()` | 0 to 1: snow falls here, nothing falls here, rain falls here |
| `radianteBiomePrecipitation()` | 0 nothing, 1 rain, 2 snow (Iris's `biome_precipitation`) |
| `radianteBiomeIs(RADIANTE_BIOME_PALE_GARDEN)` | 0 to 1: how much the camera is in that biome |
| `radianteSunDirection()`, `radianteMoonDirection()`, `radianteSunHeight()` | Where the sun and moon are; the sun's height, -1 to 1 |
| `radianteSunAngle()` | 0 sunrise, 0.25 noon, 0.5 sunset, 0.75 midnight (Iris's `sunAngle`) |
| `radianteDayWeights()`, `radianteSunrise()`, `radianteDay()`, `radianteSunset()`, `radianteNight()` | How much it is sunrise, day, sunset and night, adding up to 1 |
| `radianteMoonPhase()`, `radianteMoonLit()` | The moon's phase, 0 full to 7, and how much of it is lit |

The biome values fade over about two seconds when the camera crosses into another biome, so an effect tied to them
fades too. `RADIANTE_BIOME_<NAME>` exists for every vanilla biome; for a modded one, the header explains how to work
out its value from its id. For example, an aurora only where it snows:
`strength *= radianteBiomeSnowy();` (the Mellow port does this).

### Live settings, bloom and lens effects in the grade

An attribute with `"runtime": true` changes without a rebuild, in the ray tracing shaders and in the post passes
alike: its define reads the world uniform (`worldUBO.packParams`, 256 slots, Radiante PT uses about 60). Because the
value is read while the shader runs, test it with `if`, not `#if`: `if (int(MY_PALETTE) > 1) { ... }`. Pixelated Lighting's
palette and dither and the Mellow port's grade work this way.

`hooks/post_grade.glsl` sees `common/pack_post.glsl`, which a pack's own post passes can include too. It declares
`worldUBO` and `skyUBO` (define `RADIANTE_POST_UNIFORMS_DECLARED` first if your pass declares them itself) and the
bloom:

| Function | Value |
| --- | --- |
| `radianteBloom(uv)` | The picture before tone mapping, blurred: Radiante's bloom pyramid, half the screen's size, on the exposed scale (1 is about white) |
| `radianteBloomDisplay(uv, strength)` | The same tone mapped and encoded for the screen, to add to the grade's colour |
| `radianteAddBloom(color, uv, strength)` | `color` with the bloom added as light; 0.05 to 0.3 is a usual glow |

The pyramid is only drawn for a pack that asks: `{"RADIANTE_POST_BLOOM": true}` in
`execution_post.global_variables`, next to `RADIANTE_HOOK_POST_GRADE` (otherwise `radianteBloom` is black, and with
Radiante's own Bloom setting on, the picture already has it). Its threshold and spread are Radiante's bloom settings.
Sample it at other places for lens effects: mirrored through the centre for flares, stretched for streaks. For
chromatic aberration, read `hookPostGradeInput` (the picture) at a slightly different `uv` per channel. The example
pack does all three, each strength a live setting.

## Your settings page

The settings your pack adds (the attributes Radiante PT does not have) get a page of their own in Radiante's
settings, named after the pack and with its icon; Radiante PT's settings stay on Radiante's pages. Every key below is
optional, the renderer ignores them, and a key with the wrong kind of value is skipped with a line in the log:

```json
{
    "name": "render_pipeline.module.ray_tracing.attribute.mellow_cloud_opacity",
    "type": "float_range:0.0-0.38",
    "default_value": "0.24",
    "define": "MELLOW_CLOUD_OPACITY",
    "group": "mellow.group.clouds",
    "order": 22,
    "step": 0.02,
    "description": "mellow.desc.cloud_opacity",
    "performance_impact": "low",
    "advanced": false,
    "visible_when": {"attribute": "mellow_cloud_style", "not_equals": 0}
}
```

| Key | What it does |
| --- | --- |
| `group` | The heading the setting goes under: a key of your lang files (`mellow.group.clouds=Clouds`). Without it the setting sits at the top of the page |
| `order` | Settings are sorted by it (default 0), then by their place in the file; headings come in the order of their first setting |
| `advanced` | `true`: shown only with Advanced on, under the group's other settings |
| `description` | A lang key for the text in the description panel (or plain text, shown as written) |
| `performance_impact` | `low`, `medium` or `high`: shown under the description as for Radiante's own settings |
| `step` | The slider's step for `int_range` and `float_range` (`0.05`, `2`...), counted from the minimum |
| `visible_when` | `{"attribute": "...", "equals": value}`, or `"not_equals"`; the value can be a list. The setting shows only while that one matches. `true`, `"true"` and `"render_pipeline.true"` are the same value, `2` and `"2.0"` too, and an enum value can be its last part (`"off"`) |

Names in these keys (`visible_when`, `presets`) may leave out
`render_pipeline.module.ray_tracing.attribute.`. Settings of type `vec3` have no row yet.

**Presets** go at the top of `configs.json`, next to `attributes`: named sets of your settings, shown as a **Pack
Preset** row at the top of the page. Picking one sets its values (live or with a rebuild, as each setting does); the
row shows the preset the values match, or Custom. A preset sets only your own settings. Give every preset the same
settings, so the one in use is never ambiguous:

```json
"presets": [
    {"name": "mellow.preset.clear", "description": "mellow.preset.clear.desc",
     "values": {"mellow_cloud_amount": 14, "mellow_cloud_opacity": 0.16, "mellow_fog": 0.1}}
]
```

**Radiante PT's settings** start at Radiante PT's defaults, the Bedrock RTX look, in a pack built on it. To start one
somewhere else, list it in your `configs.json` with the same name and a new default; the rest of its entry comes from
Radiante PT (`{"name": "render_pipeline.module.ray_tracing.attribute.sun_glow", "default_value": "0.5"}`). The player
can still change it. The `mellow-port` example turns Wind on this way. Tone mapping (exposure, contrast,
saturation, bloom) is not a pack's: change the picture in `hooks/post_grade.glsl` instead.

The names of groups, descriptions and presets go in the same `lang/*.lang` files as the settings' names, in every
language you ship. The example packs use all of these keys.

## Working on a pack in game

Put the pack in `radiante/shaderpacks/` as a folder, not a zip, and choose it.

- **Hot reload**: save a file of the pack and the game picks it up within about two seconds. The pack is checked
  first (loaded and compiled in the background, while you keep playing); if it compiles, the pipeline is built again
  with it, the same way a settings change is applied. If it does not, the picture you had stays, a popup shows the
  first error, and the whole report is on the Shader Packs screen (**Copy Error**) and in the game log.
- `/radiante pack reload` does the same now; `/radiante pack validate [name]` checks any pack in the folder (the
  active one without a name) without switching to it, and prints the report in the chat.
- **Debug views**: `/radiante debug view <view>` shows one of the frame's images instead of the picture: `albedo`,
  `normal`, `roughness`, `metallic`, `emission`, `depth`, `motion` (motion vectors) or `flags` (the kind of surface:
  water, lava, glass, leaves, plants...). The heat maps `anyhit` and `bounces` show any-hit runs per pixel on the
  camera ray and rays past it, blue at 1 to red at 16 or more. `/radiante debug view off` goes back; without a view it
  lists them. Radiante Flux has all but the heat maps, `rain`, `sharc` and `raw_specular`. The view
  is not saved.
- Your own debug views: list them in `configs.json`, `"debug_views": [{"name": "wetness", "define": "MY_DEBUG_WET"}]`.
  The define is 0, and 1 (or `"value"`) while that view is chosen, so `#if MY_DEBUG_WET` in any shader shows what you
  want, for example in `hookPostGrade`. A pack that extends Radiante PT keeps its views and adds its own.

## Check a pack without the game

`examples/shaderpacks/README.md` shows how to put a pack together and compile all its shaders offline with the tools
in `native/src/tools/`: errors show with file and line, as they do under the list in game. `compile_pack.py
--debug-view <view>` compiles a debug view too.

## What a pack has

| Part | Where | Notes |
| --- | --- | --- |
| Manifest | `configs.json`, `"radiante"` | Name, version, authors, links, licence, description, icon ([its card](#your-packs-card-and-page)) |
| Page | `about.md`, `about.<language>.md` | What players read about the pack, in Markdown |
| Settings | `configs.json`, `"attributes"` | Each attribute is a setting and a GLSL define; `"runtime": true` changes it live without rebuilding |
| Setting names | `lang/en_us.lang`, `es_es`, `zh_cn` | Keyed by the attribute name; also the names of groups, descriptions and presets |
| Settings page | `configs.json`, attribute keys, `"presets"` | Groups, order, descriptions, cost, presets ([above](#your-settings-page)) |
| Passes | `configs.json`, `"passes"` | Ray tracing, compute and full-screen passes, e.g. a colour grade after tone mapping |
| Shaders | the pack's folders, `hooks/` | GLSL, compiled when the pack is chosen |
| Base | `configs.json`, `"radiante"`, `"extends"` | `radiante-pt@1`: Radiante PT under the pack |

Useful helpers: what a ray hit, from `#include <radiante/v1/surface.glsl>` (`radianteIsLeaves`, `radianteIsPlant`,
`radianteIsWater`, `radianteIsGlass` and one for every other kind of surface), always the one of the Radiante your
pack runs on; noise and colour from `#include <radiante/v1/noise.glsl>`, so a pack need not carry its own
(`radianteHash`, `radianteNoise`, `radianteFbm`, `radianteWorley` in two and three dimensions, a per-pixel,
per-frame hash for dither and grain, `radianteLuminance`, `radianteSaturate`, sRGB to linear and back); the sun, moon
and weather in `worldUBO` and `skyUBO`.

**Textures by name.** Leave `sampled_binding` out of a texture in `configs.json` and Radiante gives it a number of
the pack's own; the shader names it, and the set it is in, by defines Radiante passes to every compile:

```glsl
layout(set = RADIANTE_PACK_SET_RAY_TRACING, binding = RADIANTE_TEXTURE_MY_NOISE) uniform sampler2D myNoise;
```

`RADIANTE_TEXTURE_<NAME>` is the texture's name in capitals (anything but letters and digits becomes `_`);
`RADIANTE_IMAGE_<NAME>` is its storage binding and `RADIANTE_BUFFER_<NAME>` a buffer's. The set is
`RADIANTE_PACK_SET_RAY_TRACING` in a hook of the world's shaders and `RADIANTE_PACK_SET_POST` in a post pass or
`hooks/post_grade.glsl`. Written this way a pack holds no number a later Radiante could take.

Numbers written by hand still work, on 64 to 119: a pack that extends Radiante PT shares the numbers with it,
Radiante PT keeps the lower ones and 120 up, and two resources on one number stop the pack from loading.

A `vec3` setting shows in the pack's settings as three sliders, one a channel, 0 to 4. A pack with passes of its own declares those
uniforms with `#include <radiante/v1/uniforms.glsl>`: `RadianteWorld` (the camera, the fog, the hands' lights, the
wind, its live settings) and `RadianteSky` (the sun and the moon, the weather, the biome, the water).

### A denoiser of your own

In the pipelines without DLSS Ray Reconstruction, Radiante cleans the noise with NRD. A pack can do it itself: compute
passes that run after the world is traced, keep what they need from frame to frame in textures of their own, and write
the finished picture. The `own-denoiser` example is a whole one (SVGF, with a history that is given up as fast as the
light changes), in four short shaders.

- **Run only there.** `VPT_NRD_SIGNALS` is 1 while the pipeline has NRD. Use it as the condition in the script, and
  to make your textures one texel wide otherwise: `"width": "if(VPT_NRD_SIGNALS, RENDER_WIDTH, 1)"`.
- **After everything else.** In `"execution"`, `"commands": [{"base": true}, ...]` runs Radiante PT's own script first
  and your passes after it. `"while"` repeats a pass; a variable of the script is a define in every shader, with the
  value it has at that run.
- **Say so.** Write the picture to `out:first_hit_clear` with an alpha of 1. NRD leaves such a pixel as it is.
- **Keep history** in textures marked `"shared": true`, with a layer for this frame and one for the last, and a
  variable that swaps them.

What a compute pass finds in set 3, at the resolution the world is traced at:

| Binding | Image | Holds |
| --- | --- | --- |
| 1 | `out:diffuse_albedo_metallic` | rgb the diffuse colour |
| 2 | `out:specular_albedo` | rgb the specular colour; a over 0.9: a light just went out here, drop the history |
| 3 | `out:normal_roughness` | xyz the normal in the world, w the roughness |
| 4 | `out:motion_vector` | where the pixel was last frame, less where it is, in pixels |
| 5 | `out:linear_depth` | the depth along the camera's axis in blocks; over 60000 is the sky |
| 6 | `out:specular_hit_depth` | how far the reflected ray went |
| 8 | `out:first_hit_diffuse_direct_light` | rgb the light of the sun and the lamps |
| 9 | `out:first_hit_diffuse_indirect_light` | rgb the bounced light, a how far it came from (0: this frame's ray took the reflection) |
| 10 | `out:first_hit_specular` | rgb the reflected light |
| 11 | `out:first_hit_clear` | a colour that is finished already, where its alpha is over 0 |
| 12 | `out:first_hit_base_emission` | rgb times a: light without noise, added at the end |
| 13 | `out:fog_image` | rgb the fog's light, a what it lets through; -1 no fog, -2 a coloured one Radiante adds itself |
| 14 | `out:first_hit_refraction` | rgb light seen through the surface; a from 2 up marks water, under -2 glass |

Divide the light by the colour of its surface before you blur it and multiply it back after, or the textures blur too.

**Water** is two pictures in one pixel, what it reflects and what lies under it, each to be cleaned by itself. Where
the alpha of `first_hit_refraction` is 2 or more, less 2 it says which of them show a surface (1 the reflection, 2 what
is under the water; a view of the sky has no noise), and the images hold them instead:

| | The reflection | Under the water |
| --- | --- | --- |
| Light | `first_hit_specular` rgb | `first_hit_refraction` rgb |
| Colour of the surface | `first_hit_clear` rgb | `diffuse_albedo_metallic` rgb |
| Its normal (octahedral) | `specular_albedo` rg, from 0..1 | `first_hit_diffuse_direct_light` xy |
| Depth it appears at | `first_hit_diffuse_direct_light` w | `first_hit_diffuse_direct_light` z |
| Motion | `first_hit_diffuse_indirect_light` zw | `first_hit_diffuse_indirect_light` xy |

**Glass** in front of a surface: where the alpha of `first_hit_refraction` is under -2, its rgb is what the glass
reflects, to be added to the picture, and the images' free channels tell of the surface reflected: its colour in
`first_hit_clear` rgb, the depth it appears at as -2 less that alpha, its motion in the alphas of
`first_hit_diffuse_direct_light` (x) and `first_hit_specular` (y), and its normal in the alpha of
`diffuse_albedo_metallic`: that times 255 is x + 15 y, each 0 to 14 for -1 to 1 of the octahedral normal.

List `denoiser_signals` in `"requires"`: older versions of Radiante have no such split, and it is how Radiante knows
to tell players, in the Shader Packs screen and on the setting itself, that with Ray Reconstruction on DLSS denoises in
its place. The rest of your pack runs the same there. These images are Radiante PT's
own and not part of `radiante/v1` yet, so a later Radiante may change them.

## When something goes wrong

- A pack that does not load or compile is replaced by Radiante PT, and the compiler's messages (file and line) show
  under the list. **Copy Error** copies them. An edit to a folder pack that does not compile is not built at all: the
  running pack stays.
- If the game closes while trying a pack, the next start goes back to Radiante PT and names the pack.
- Settings are kept per pack. The first time a player uses yours, what they changed in the pack before it comes along
  (bounces, for example), but not over a setting your pack gives a default of its own.
- A pack made for another Radiante (`extends` of another base or hook version, a newer `api_version`, or
  `"requires": {"radiante": ">=..."}` this version does not meet) is listed with the reason and cannot be chosen.
- Better than a version number: name what your pack uses in `"requires": {"features": [...]}`, from `noise`
  (`radiante/v1/noise.glsl`), `clock` (`radianteTime`, `radianteFrame`), `player_state` (`radianteHealth`...),
  `named_resources` (textures without a binding), `shadow_softness`, `player_shadows`, `colour_settings` (`vec3` sliders),
  `glass_frost` (`hookGlassFrost`, `radianteIsGlassFrost`), `footprints` (`hookFootprints`), `falling_weather`
  (`hookFallingWeather`), `changes_every_frame` (`hookChangesEveryFrame`) and `denoiser_signals`
  ([a denoiser of your own](#a-denoiser-of-your-own)). A Radiante without one of them lists the pack with the missing name
  instead of failing to compile it, on every Minecraft version alike.
- A feature your pack can do without: leave it out of the list and test `#ifdef RADIANTE_FEATURE_GLASS_FROST`
  round the code that uses it. Every Radiante that has the feature defines it for your shaders; an older one leaves
  it out and still runs your pack, without that part. Neon Dusk does this for its glowing snow and frost. (Listed
  with a `?`, `"glass_frost?"`, it is skipped by Radiante after 1.2.0, but 1.2.0 refuses the pack over it.)

## Licence

Radiante and Radiante PT are GPL-3.0, but a pack that uses them only through the pack interface can have any licence
([LICENSE-EXCEPTION.md](../../LICENSE-EXCEPTION.md)): the `radiante/v1` headers and the `radiante-pt@1` hooks (your
own hook files, `common/pack_*.glsl`). A pack that copies Radiante PT's files or reads other parts of the renderer,
such as `common/shared.hpp` and `util/`, is GPL-3.0. The interface grows with each header `radiante/v1` publishes.
