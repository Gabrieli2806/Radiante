[← Developer docs](README.md)

# Shader packs: design

For Radiante contributors and pack authors: how shader packs work, the contract a pack builds on, and where the work
stands. Pack authors starting out: [Making a shader pack](../en/shader-packs.md). The roadmap is
[issue #55](https://github.com/Gabrieli2806/Radiante/issues/55). The code wins where this page disagrees.

## The idea

Radiante traces Minecraft on its own Vulkan renderer, PrismRT. The path tracer itself is a **shader pack**: a zip of
GLSL shaders and a `configs.json` that PrismRT compiles and runs. Radiante ships one, **Radiante PT** (`radiante-pt`),
and can load others from `radiante/shaderpacks/`.

The goal is for Radiante to be to path-traced packs what Iris is to OpenGL shaders: a stable platform people build
looks on, with the renderer's features (hardware ray tracing, opacity micromaps, SHaRC, ReSTIR, DLSS Ray
Reconstruction, Distant Horizons, Bedrock RTX materials) open to every pack, not only the built-in one: a stable
interface, versioning, error reporting and a settings layout around the pack format.

## Principles

1. **A pack keeps working while Radiante changes.** Packs build on a versioned public interface, never on the
   renderer's internals. Breaking that interface needs a new major API version.
2. **Small packs.** A pack holds what it changes, not a copy of Radiante PT. Copies drift and break.
3. **Radiante PT is a pack like any other.** It uses the public interface too, so the interface is always enough for a
   complete path tracer.
4. **Failing packs never cost the player their game.** A pack that does not load, does not compile or crashes the
   GPU is replaced by Radiante PT, and the reason is shown.
5. **Every feature is opt-in and documented.** Nothing a pack can use is reachable only by reading the renderer's
   source.

## Where it stands

| Area | State |
| --- | --- |
| Shader Packs screen (list, metadata, switch, open folder), laid out like the settings | Done |
| Fallback to Radiante PT with the compiler's errors shown; crash recovery | Done |
| Per-pack settings (`<pack>.zip.txt`), values checked against the pack's types | Done |
| Example pack built as an overlay on Radiante PT (`examples/shaderpacks/`) | Done, replaced by `extends` |
| Pack inheritance (`extends`) and hook points in Radiante PT | Done, roadmap phase 1 |
| Example packs on `extends` and hooks (radiante-example, Inkwell, Pixelated Lighting) | Done; Inkwell's outlines shimmer |
| A pack with a denoiser of its own in place of NRD (own-denoiser) | Done with today's passes and textures; NRD still runs, on empty pixels |
| A pack built on radiante-pt that comes with Radiante (Pixelated Lighting) | Done: zipped by the native build (`PRISM_BUILT_IN_EXTENDING_PACKS`), listed as built in (`ShaderPackLibrary.BUILT_IN_EXTRAS`) |
| Versioned public headers (`radiante/v1`) | In progress, phase 2: `surface.glsl`, used by Radiante PT and the example packs |
| `api_version` and `requires.radiante` checked in the list | Done (groundwork for phase 2) |

## 1. Moving parts

| Side | Where | Role |
| --- | --- | --- |
| Java | `client/pipeline/ShaderPackLibrary.java` | Finds packs in `radiante/shaderpacks/` (zips and folders), reads their manifest, checks the layout, crash marker (`.trying`) |
| Java | `client/pipeline/ShaderPackManifest.java` | Manifest checks without loading: `extends`, `api_version`, `requires.radiante` |
| Java | `client/pipeline/ShaderPackSettings.java` | The settings page keys of a pack's own `configs.json` (section 7), unit tested |
| Java | `client/gui/PackSettingsPage.java` | The pack's page in Radiante's settings |
| Java | `client/gui/ShaderPacksScreen.java` | The screen: list, Use, Open Folder, Refresh, Copy Error |
| Java | `client/gui/ShaderPackTrial.java` | Watches a switch: rejected config, compile errors, failed rebuild, ten seconds of frames before a pack counts as good |
| Java | `client/gui/ShaderPackHotReload.java`, `client/pipeline/ShaderPackValidation.java` | Hot reload of folder packs; a pack checked (loaded and compiled) without being used (section 10) |
| Java | `client/command/RadianteCommands.java` | `/radiante pack validate`, `/radiante pack reload`, `/radiante debug view`; registered by each loader |
| Java | `client/pipeline/Pipeline.java` | The selected pack (`shader_pack_path` attribute), per-pack values, `getModuleAttributes` in `ModuleAttributes.java` (values checked against the pack's types), runtime attributes |
| Native | `prism/render/modules/world/shader_pack/shader_pack_loader.cpp` | Reads `configs.json` into `ShaderPack`, rejects bad configs (with the reason in the log) |
| Native | `shader_pack/shader_pack_extends.cpp` | `extends`: stages the base and the pack, merges `configs.json` and `lang` (section 5); path checks for zips |
| Native | `shader_pack/shader_compile.cpp` | Compiles the pack's GLSL with shaderc; include paths, attribute defines |
| Native | `shader_pack/shader_pack.cpp`, `execution_script.cpp`, `runtime_resources.cpp` | Passes, execution scripts, textures and buffers, runtime attributes (`packParams`) |
| Native | `shader_pack/shader_pack_check.cpp` | Loads and compiles a pack apart from the running pipeline (section 10) |
| Build | `native/src/shader/CMakeLists.txt` | Zips Radiante PT with `shader/util/`, `src/common/` and the SHaRC headers into `radiante-pt.zip`, and the built-in packs that extend it (`PRISM_BUILT_IN_EXTENDING_PACKS`, from `examples/shaderpacks/`) as they are, next to it |
| Build | `build.gradle`, `shaderPackExamples` | Zips the example packs (packs without `extends` are staged on Radiante PT) |
| Tools | `native/src/tools/` | `shader_pack_stage` (stage a pack offline, `--self-test`), `compile_pack.py` (compile a staged pack's shaders) |

A switch: the screen calls `Pipeline.selectShaderPack`, the background rebuild (`BackgroundRebuild`) builds the
pipeline, `ShaderPackTrial` reads the renderer's log; on failure the built-in pack is put back and the lines are shown.

## 2. Anatomy of a pack (today)

A zip or folder with `configs.json` at its top. A pack that extends Radiante PT holds only `configs.json`, `pack.png`,
`lang/` and the files it adds or replaces (usually `hooks/*.glsl`), section 5. A whole pack:

```
my-pack/
  configs.json          manifest, attributes, textures, passes, execution scripts
  pack.png              icon (optional)
  lang/en_us.lang ...   names of the attributes
  world/ pt/ common/    the pack's shaders (GLSL)
  hooks/                Radiante PT's hook points (section 5)
  util/ common/ extern/ renderer headers the pack must carry today (vertex fetch, uniforms, SHaRC)
```

Shaders are compiled with Radiante's public headers (`radiante/v1`, section 6) and then the pack's root as the include
path. For what those headers do not cover yet, a pack carries its own copy of the renderer's headers
(`common/shared.hpp`, `util/vertex.glsl`, SHaRC): this is the coupling phase 2 of the [roadmap](https://github.com/Gabrieli2806/Radiante/issues/55) removes.

## 3. Manifest

In `configs.json`, under `"radiante"`:

| Field | Today | Meaning |
| --- | --- | --- |
| `display_name` | yes | Name in the list |
| `version` | yes | The pack's own version |
| `author`, `authors` | yes | Shown in the list; `authors` is a list of names or `{"name", "role"}` |
| `credits` | yes | What the pack is based on, on its card |
| `license` | yes | SPDX id, shown in the list |
| `description` | yes | One line |
| `icon` | yes | Image in the pack, shown in the list |
| `api_version` | checked | The `radiante/vN` interface the pack is written for; 0 = built on Radiante PT's internals, 1 = uses the `radiante/v1` headers. Radiante offers up to 1; a pack asking for more is refused in the list |
| `extends` | yes | The pack this one builds on: `"radiante-pt"` or `"radiante-pt@1"` (section 5) |
| `requires` | `radiante` checked | `{"radiante": ">=1.4", "features": ["omm?"]}`. `radiante`: `>=`, `>`, `=`, `<=`, `<` or a bare version (meaning `>=`) against the mod version. `features`: the parts of the interface the pack needs, by name (`ShaderPackManifest.FEATURES`: `noise`, `clock`, `player_state`, `named_resources`, `shadow_softness`, `colour_settings`, `glass_frost`, `footprints`, `falling_weather`, `changes_every_frame`, `denoiser_signals`); a name this Radiante does not know refuses the pack in the list, with the name. Every pack compile has `RADIANTE_FEATURE_<NAME>` defined to 1 for each feature this Radiante has (`shader_pack_features.hpp`, the native list, which `ShaderPackManifestTest` checks against the Java one), whatever the manifest lists, so a pack that can do without a feature leaves it out of the list and tests it with `#ifdef` (Neon Dusk does so for falling snow and frost): it then runs on any Radiante. A name ending in `?` marks such a feature for readers and never refuses the pack, from the release after 1.2.0 on (1.2.0 refuses it as an unknown name) |
| `id` | planned | Stable id (lowercase), for settings files and future pack lists |
| `links` | yes | Buttons on the card, `https` only: `homepage`, `discord`, `source`, `issues`, `wiki`, `donate`, or a name of the pack's own (`ShaderPackInfo`) |
| `about.md` | yes | A file, not a field: the pack's page in Markdown, by language too (`PackMarkdown` reads it, `PanelBody` lays it out) |

A pack that extends an unknown base or another major of radiante-pt, asks for an `api_version` newer than Radiante
offers, or needs another Radiante version, is listed with that reason and cannot be chosen (`ShaderPackManifest`,
unit tested). The native loader refuses the same `extends` cases on its own, so a pack set by hand in `pipeline.yaml`
fails like any other bad pack. A required feature the GPU lacks: planned.

## 4. Versioning and compatibility

- **Public interface**: the `radiante/vN/` include headers, the manifest, the `configs.json` schema, the surface flags,
  the uniforms exposed through the headers, the named bindings. Everything else (`src/common/shared.hpp`,
  `shader/util/*`, pass internals of Radiante PT) is private and may change in any release.
- **Within a major version, append-only**: new accessors, flags, uniforms or `configs.json` keys may be added; nothing
  is removed, renamed or re-laid-out. Old fields are read through accessors, so the renderer can change their storage.
- **A breaking change is a new major version** (`radiante/v2`). Radiante keeps compiling `v1` packs for at least one
  minor release after `v2` ships, and the changelog says what packs must change.
- **`api_version: 0`** (today's packs, built on copies of the internals) is best effort: it works until the internals
  change. The Shader Packs screen says so.

## 5. Inheritance and hook points

Implemented in phase 1. The first example pack showed the problem: of its 113 files, 103 were verbatim copies of
Radiante PT and the renderer headers, and the four shading files it overrode each changed one to a few lines of a file
of hundreds. A copy breaks at the next change to Radiante PT.

### `extends`

A pack names its base in the manifest, `"radiante": {"extends": "radiante-pt@1"}` (`@1` optional), and holds only its
own files. Only radiante-pt can be a base today. `@N` is the major version of radiante-pt's pack interface (its hook
points; `BUILT_IN_BASE_MAJOR` in `shader_pack_extends.hpp`, `ShaderPackManifest.BASE_MAJOR` in Java), raised when a
hook's signature or meaning changes.

The loader (`shader_pack_loader.cpp`, `stageIfExtending`) extracts the pack and radiante-pt as usual, builds a staged
pack in `temp/shaders/world/ray_tracing/<pack>_<hash>_extended` (`shader_pack_extends.cpp`, `stageExtendedPack`) and
parses that like any pack. The folder name is stable, so the SPIR-V cache keeps its shaders.

| Part | Rule |
| --- | --- |
| Files | radiante-pt's, then the pack's over them; the same relative path is the pack's file. Symbolic links are skipped |
| `attributes`, `textures`, `buffers`, `passes`, `debug_views` | Merged by `name`. A pack entry with a base entry's name is merged into it field by field, the pack's fields winning (`{"name": "...wind", "default_value": "render_pipeline.false"}` changes only the default); a new name is appended. A name listed twice in the pack is an error |
| New passes | `"before": "<pass>"` or `"after": "<pass>"` (one of them, only on new passes, same stage as the anchor): placed there in `passes` and next to every run of the anchor in the stage's script, inside `if_else` and `while` too; an anchor the script never runs is an error. Without either: appended to `passes` and run at the end of the stage's script, unless the pack's own script already runs it. The two keys are removed before parsing |
| `execution`, `execution_post` | `global_variables` merged by variable name (the pack's start value wins). The pack's `commands`, when it gives any, replace the base's; a `{"base": true}` command in them, at any depth, stands for the base's commands. Scripts are merged before new passes are placed |
| `sharc` | Merged field by field |
| Manifest (`radiante`, `radiance`) | The pack's own; the base's is dropped |
| Any other key (`requires_emission`...) | The pack's value replaces the base's |
| `lang/*.lang` | The base's lines, then the pack's, per file name (case, `-` and `_` do not matter); the last line for a key wins, so the pack's names win |

Errors (unknown base, newer major, a bad anchor, an entry without a name, a pack over the limits) are thrown as
`extends: <where>: <what>` and reported like any other load error: the built-in pack is used and the Shader Packs
screen shows the line. Limits: 20000 files and 512 MB per pack, zipped or in a folder. Every pack's zip, not only
one that extends another, is extracted entry by entry (`extractPackZip`): an entry that leaves the pack's folder
(`..`, absolute, a drive letter, or a resolved path outside it), a symbolic link, an unreadable header, more bytes
actually written than the limit or than the entry's header says, or a bad CRC, and the zip is refused and what was
written removed.

### Hook points

Radiante PT calls a function from a small file under `hooks/` at each point; its own files are empty. A pack replaces
the file, keeping the include guard (`RADIANTE_HOOK_<NAME>_GLSL`). The signatures are part of `radiante-pt@1`.

| File | Function | Called | Notes |
| --- | --- | --- | --- |
| `hooks/surface.glsl` | `void hookSurface(inout SampledSurface surface, uint surfaceFlags, uint bounce)` | Default closest-hit shader, once per hit, after the material is sampled, before the denoiser guides, the mirror test and the lights read it | A surface that changes by itself from frame to frame calls `hookChangesEveryFrame()` (feature `changes_every_frame`): where the camera sees it, straight or through glass and water, DLSS Ray Reconstruction's bias mask takes that frame's colour, as for rain, falling snow, particles and lava (`rayFavourCurrent`, written again after the glass and water branches in `world/main/main_paths.glsl`). `surfaceFlags` is the packed vertex data: `radianteIsLeaves(surfaceFlags)`, `radianteIsPlant`, `radianteIsWater`... (`radiante/v1/surface.glsl`). Globals declared here are visible to `direct_light.glsl`, included right after it. Change `albedoValue` and `mat.albedo` together: `albedoValue` is the denoiser's albedo guide `hookTexelCentre(surface.uv, surface.worldPos)` gives the centre of the texture texel hit, on the face; moving `surface.worldPos` moves where shadow, light, bounce and reflection rays start; `g_hookViewDir` is the view the surface is shaded with (Pixelated Lighting tilts the normal instead, so every pixel of a texel reflects the same way) |
| `hooks/ray_origins.glsl` | `vec3 hookShadowOffset()`, `vec3 hookReflectionOffset()`, and optionally `float hookShadowSoftness()` (1 keeps radiante-pt's soft sun and moon shadows, 0 makes them hard; a file that has it says so with `#define RADIANTE_HOOK_SHADOW_SOFTNESS 1`) | Default closest-hit shader: `ptDeferShadowRay` (`pt/pt_deferred_shadow.glsl`, every shadow ray of the sun or moon, the block light and the held lights; not the water's open-sky test), the reflection lobe and the mirror path (`ptHookMoveReflection`, `pt/pt_shade_default.glsl`); for the surface the camera sees, layer 3 of `material_state` | Offsets from the shaded point, which `hookSurface` can set. radiante-pt's file only defines `RADIANTE_HOOK_RAY_ORIGINS_DEFAULT`. Without it: shadow rays start that far away, aimed at the same point of a block or held light (the sun's and moon's keep their direction); a reflection starts there, turned by `reflect(view of the moved point) - reflect(view of the hit)`; the closest hit writes the reflection origin's offset into layer 3 of `material_state` (the pack sets its `depth` to 4), `tracePrimary` reads it back (`FirstHitPayload.reflectionPos`, `reflectionIncoming`) and the ray generation's reflection branch of water and glass (`initTransparent`) starts there, seen from there. Shading, diffuse bounces and refraction keep the shaded point. Included by `pt_deferred_shadow.glsl` and `pt_primary.glsl` |
| `hooks/rain_surface.glsl` | `vec3 hookRainPosition(vec3 worldPos)`, `float hookPuddleEdge(float puddle)` | `pt/pt_material.glsl` through `vptRainSurfacePosition` / `vptRainPuddleEdge` (`common/rain_wetness.glsl`): the puddle and the rain rings on puddles and water | radiante-pt's file only defines `RADIANTE_HOOK_RAIN_SURFACE_DEFAULT`, which compiles both out. Included by `common/rain_wetness.glsl` |
| `hooks/weather_surface.glsl` | `void hookWeatherSurface(inout float wetness, inout float puddle, inout float frost, inout float snow, vec3 position, vec3 normal, uint surfaceFlags, vec2 exposure)` | `pt/pt_material.glsl`, every surface that is not water, glass or a rain streak, in any weather: after radiante-pt works out how much rain and snow lie there, before it lays them on the material | Each amount is 0..1 as radiante-pt would lay it (wet ground, standing water, a film of rime, the snow blanket and the band along a side's top edge); `position` is camera-relative, `exposure` how open the face is to the rain (x) and the snow (y), 0 where it neither rains nor snows. Change them to make the effects a pack's own or to put them where and when radiante-pt does not (wet caves, frost at night, snow in any biome), or set them to 0 and draw them in `hookSurface`. `common/rain_wetness.glsl` is visible from it: the column data (`vptRainColumn`), `vptRainFray` for a ragged pixel edge, `vptSnowSpread` and `vptSnowCover`, `vptSnowHeatMelt`; `common/pack_world.glsl` gives the weather, the biome at the camera and the time of day. radiante-pt's file only defines `RADIANTE_HOOK_WEATHER_SURFACE_DEFAULT`, which compiles the call out. Included by `pt/pt_shade_default.glsl` just before `pt/pt_material.glsl` |
| `hooks/footprints.glsl` | `void hookFootprints(inout float soft, inout float packed, inout float slush, inout float snow, inout float wet, inout float rim, vec3 position, uint surfaceFlags)` | `pt/pt_material.glsl`, upward faces, after `hookWeatherSurface` and the snow are laid, before the prints are (`vptApplySnowPrints`) | The prints of players and mobs, each 0..1 (clamped after): `soft` a step in sand, mud, clay or soul sand; `packed` snow packed down; `slush` snow and water trodden together; `snow` and `wet` snow and water carried onto a floor; `rim` the print's outer pixels. Scale them, or keep them in globals of this file and set them to 0 to draw prints in `hookSurface` (included after it). The snow cleared from a print is laid before the hook. Aether deepens them and lets them hold water after rain. Feature `footprints` |
| `hooks/glass_frost.glsl` | `void hookGlassFrost(inout float growth, vec3 position)` | The any-hit shaders (`world/default.rahit`, `world/shadow.rahit`, through `common/glass_frost.glsl`), every pixel of frost on glass a ray meets | How far the frost on windows has grown, 0..1 (clamped after): radiante-pt's grows with the snow's wetness. A pixel shows, and casts its shadow, once `growth` passes its rank. The frost is only meshed on glass where it snows and with Snow & Frost on; its look is `hookSurface`'s, told by `radianteIsGlassFrost`. `position` is camera-relative. Aether grows it on clear cold nights. Feature `glass_frost` |
| `hooks/falling_weather.glsl` | `void hookFallingWeather(inout vec3 light, inout vec3 tint, float coverage, vec3 position, bool snow)` | `vptFallingWeatherLook` (`common/falling_weather.glsl`), every rain streak and snowflake the view passes through (through glass and water too): from the ray generation shader for the camera's own view (`pt/pt_weather_view.glsl`, a ray that only sees the weather), from the hit shader for a view seen on through water or glass (`ptRainPassThrough`); so it reads only its arguments, `worldUBO` and `skyUBO`. Light and shadows skip the weather | `light` the light it adds (radiante-pt's: for rain the sky above, greyed by the storm, times the coverage and Rain Streak Brightness; for snow the flake lit by that sky), `tint` what it lets through per colour (Rain Opacity's blue-grey; most of the view behind a flake); `coverage` the texture's cover of the pixel; `snow` a flake. What the camera sees of the weather is not in the radiance the denoiser takes: it goes into the weather layer (`common/weather_layer.glsl`, the pack texture `radiante_weather_layer`: rgb the light, a how much it hides) and the tone mapping module lays it over the denoised, upscaled picture (`tone_mapping.frag`), so it neither smears nor leaves trails. Neon Dusk makes both glow. Feature `falling_weather` |
| `hooks/direct_light.glsl` | `void hookDirectLight(SampledSurface surface, vec3 viewDir, vec3 lightDir, float NoL, inout vec3 lightBRDF)` | Every sun or moon sample at a surface, before its shadow ray | `lightBRDF` is the BRDF times the cosine. Behind an opaque surface it arrives as zero; left zero, no shadow ray is traced, as before; made non-zero, the surface is lit from behind (light through leaves, keeps opacity micromaps) |
| `hooks/water.glsl` | `void hookWaterAbsorption(inout vec3 extinction)` | `waterMediumExtinction`, for the water a ray crosses | Extinction per colour channel per block, before the density settings |
| `hooks/sky.glsl` | `void hookSky(inout vec3 radiance, vec3 direction)` | Overworld miss shader: the clear sky, before rain greys it and before the sun, moon, clouds and stars | Rays that bounce to the sky see it too, so it also colours sky light |
| `hooks/stars.glsl` | `float hookStars(inout vec3 radiance, vec3 direction)` | Overworld miss shader, sky the camera sees only (also through glass), not under water: after the rain grey, the sun and moon and their halos, before the cloud layer | Add the pack's night sky to `radiance`; return how much of Radiante PT's own stars (drawn after the frame) to keep, 0 to hide them where the pack draws its own |
| `hooks/sky_emission.glsl` | `vec3 hookSkyEmission(vec3 direction, bool seen)` | Overworld miss shader, every ray that reaches the sky (under water too): after `hookStars`, before `hookCloudLayer` | Returns light added to the sky, so it lights the world as well as being seen: an aurora on the snow, a glow in rough reflections. `seen`: the sky the camera sees (bounce 0, or through glass or water), as for `hookStars`; otherwise the ray bounced off the world, and many of them reach the sky per pixel, so give those a cheap, smooth average (no fine detail, no per-frame dither) the denoiser and SHaRC can use. Dimmed by a vanilla cloud the ray crossed, like the discs; covered by the pack's clouds and Radiante PT's volumetric ones after it |
| `hooks/clouds.glsl` | `vec4 hookCloudLayer(vec3 direction)` | Overworld miss shader, every ray that reaches the sky: after the rain grey, the sun and moon discs, halos and `hookStars` | Returns in-scattered light (rgb) and transmittance (a): the sky becomes `sky * a + rgb`, so the clouds cover the sun and moon and stay in rain; Radiante PT's stars are dimmed by `a` too |
| `hooks/cloud_shadow.glsl` | `float hookCloudShadow(vec3 worldPos, vec3 lightDir)` | Every sun or moon sample at a surface, after `hookDirectLight`, before its shadow ray | The light is multiplied by the result (0 to 1); `worldPos` is camera-relative (`worldUBO.cameraPos` makes it absolute). A sample left at zero traces no shadow ray |
| `hooks/celestial.glsl` | `void hookSunDisc(inout vec3 radiance, vec3 direction, vec3 sunDirection, vec3 sunLight)`, `void hookMoonDisc(inout vec3 radiance, vec3 direction, vec3 moonDirection, vec3 moonLight)` | Overworld miss shader, every ray that reaches the sky: after `hookSky`, before the rain hides the discs, the halos, `hookStars` and `hookCloudLayer` | `radiance` is radiante-pt's sprite (zero off it); `sunLight`/`moonLight` the disc's full radiance for this ray (brightness, the air's reddening, the horizon cut; zero behind the ground), so `light * coverage` draws a disc of any shape as bright as radiante-pt's. The light the world is lit by is sampled apart and does not change |
| `hooks/dimension_sky.glsl` | `void hookNetherSky(inout vec3 radiance, vec3 direction)`, `void hookEndSky(inout vec3 radiance, vec3 direction, bool seen)`, `void hookNetherFog(inout vec3 colour, inout float density)`, `void hookEndFog(inout vec3 colour, inout float density)` | Sky: miss shader, `worldUBO.skyType` 0 (the Nether's, none: `radiance` arrives as zero) and 2 (the End's, after its void, stars and flash). Fog: `world/world.rgen`, per pixel, the dimension's fog with the camera outside water, lava and powder snow | `seen`: the sky the camera sees, which radiante-pt keeps darker than the light it casts. `density` is per block past the fog's start. `hookSky` keeps its signature; these are the other dimensions' |
| `hooks/water_waves.glsl` | `void hookWaterWaves(inout float strength, inout float speed, inout float size)` | Where radiante-pt's waves are sampled: the Realistic surface's normal and its caustics (`world/shadow.rahit`), the Bedrock surface's normal | Each arrives as 1. `size` stretches the pattern without flattening it. Vanilla water has no waves; `hookWaterSurface` draws a pack's own. `shadow.rahit` names its world uniform `ubo`; the hook is included with `worldUBO` defined to it, so runtime settings work there too |
| `hooks/water_surface.glsl` | `void hookWaterSurface(inout SampledSurface surface, vec3 position, float waveHeight)` | Default closest-hit shader, every face of water, after its material and waves, before `hookSurface` | `position` is absolute; `waveHeight` radiante-pt's wave height there (0 without its waves), for foam on the crests. `mat.transmission = 0` makes the point opaque (foam, ice) |
| `hooks/underwater_fog.glsl` | `void hookUnderwaterFog(inout vec3 colour, inout float visibility)` | `world/main/main_fog.glsl` (part of `world/world.rgen`'s `main()`), per pixel, with the camera in water | The colour the view fades into (before the water's light) and the distance in blocks to about a third. The water a ray crosses elsewhere is `hookWaterAbsorption`'s |
| `hooks/underwater.glsl` | `void hookUnderwater(inout vec3 color, vec2 uv)` | Pass `post_hook_grade`, before `hookPostGrade`, only with the camera in water (`skyUBO.cameraSubmersionType == 1`) | Needs the post hook pass (`RADIANTE_HOOK_POST_GRADE`). `hookPostGradeInput` gives the picture, for a distortion |
| `hooks/block_light.glsl` | `void hookBlockLight(inout vec3 radiance, uint kind)` | The light a block light casts on surfaces (`vptCastLight`) and on the froxel fog, the held light, and the glow of a glowing surface where a ray sees it (closest hit, and the ray generation's first-hit glow) | `kind`: `RADIANTE_BLOCK_LIGHT_LEVEL`, `_EXACT`, `_POINT` (the light list's `radiance.w`), `_HELD`, `_GLOW`, in `common/block_light_hook.glsl`, which the callers include so the constants stay radiante-pt's. There is no block id: lights are cut out of glowing textures, so a pack tells them apart by colour |
| `hooks/fog.glsl` | `void hookFog(float cosTheta, inout vec3 scattering, inout vec3 extinction)` | `volumetricAirMedium`, the air the volumetric light marches through | Only with Volumetric Light on |
| `hooks/post_grade.glsl` | `void hookPostGrade(inout vec3 color, vec2 uv)` | Pass `post_hook_grade` (`post_render/post_hook_grade.frag`), after tone mapping, motion blur and depth of field, before the HUD | Runs only when the pack sets the `execution_post` global `RADIANTE_HOOK_POST_GRADE` to true; `post_hook_copy` then puts the picture in `post_motion` first. The picture is the sampler `hookPostGradeInput`. `common/pack_post.glsl` is included before it: live settings (`worldUBO`), weather (`skyUBO`) and the bloom (`radianteBloom`, below) |

**Radiante PT unchanged.** With its default hooks Radiante PT compiles to the same SPIR-V as before the hooks
existed (checked offline at its default settings with glslangValidator and `spirv-opt -O`, IDs canonicalized: every
ray tracing, compute, sky and froxel shader identical). The default `direct_light.glsl` defines
`RADIANTE_HOOK_DIRECT_LIGHT_DEFAULT`, which keeps `pt_direct.glsl`'s original early exit for light behind a surface;
a pack's file must not define it. In the same way the default `stars.glsl`, `clouds.glsl` and `cloud_shadow.glsl`
define `RADIANTE_HOOK_STARS_DEFAULT`, `RADIANTE_HOOK_CLOUDS_DEFAULT` and `RADIANTE_HOOK_CLOUD_SHADOW_DEFAULT`, and
their calls are compiled out; checked the same way when they were added (every shader's optimized SPIR-V identical
with and without them). So do `celestial.glsl`, `sky_emission.glsl`, `dimension_sky.glsl`, `water_waves.glsl`, `water_surface.glsl`, `weather_surface.glsl`,
`footprints.glsl`, `glass_frost.glsl`, `falling_weather.glsl` (these three checked byte for byte at the default settings:
every shader's SPIR-V identical with them; `common/glass_frost.glsl` keeps radiante-pt's own expression behind a
macro, since a function of its own reordered the any-hit's declarations), `underwater_fog.glsl`, `underwater.glsl`,
`block_light.glsl` and `ray_origins.glsl` (`RADIANTE_HOOK_<NAME>_DEFAULT`; for
`ray_origins.glsl` every shader's optimized SPIR-V checked byte for byte against the build before it). The code only a
pack's hook needs (`common/fft_water_shaped.glsl`, the shaped Bedrock water normal, the hooked `vptCastLight`) is
compiled only without the default: even a function nothing calls changes the order glslang declares types and
variables in. Checked at the default settings and again with Bedrock water, Volumetric Light and froxel fog on:
every shader's optimized SPIR-V identical once IDs are canonicalized (`spirv-opt --canonicalize-ids`), and all but
the SHaRC-query ray generation shader byte for byte. The post shaders differ only by the new execution variable in their buffer, which
they do not read. The debug views (section 10) were checked the same way: with no view chosen every shader of
Radiante PT compiles to the same optimized SPIR-V as before them (the surface flags write in `pt_shade_default.glsl`
is compiled out); only `post_hook_grade.frag`, which runs for packs alone, gained the bloom sampler's declaration.

The set grows with requests; within `radiante-pt@1` hooks are only added (section 4), each in a file of its own, so
a pack written before a hook existed keeps compiling. With `extends` and hooks the example pack is a manifest with
seven attributes, seven hook files, three lang files and an icon.

**Wind is not a hook.** Leaves, grass and water plants are moved by a compute pass of the renderer
(`shader/world/wind/wind_displace.comp`, run by `Chunks::recordWind` before the acceleration structures are refit),
compiled with the mod, outside every pack, and fed by `WorldUBO.windTime`, `windStrength` and `windWeather` from
Java. A GLSL hook could change only the path tracer's copy of the field (`util/wind.glsl`, used for the motion
vectors), and the two would disagree. What a pack can set is radiante-pt's attributes: `wind` (on or off; Java meshes
the wind codes only while it is on) and `wind_strength` (0 to 2, live), by default value through `extends`
(`{"name": "render_pipeline.module.ray_tracing.attribute.wind", "default_value": "render_pipeline.true"}`, as the
Mellow port does). Strength per kind (leaves, plants, water plants), direction and frequency would need the wind
pass compiled from the pack, or more values in `WorldUBO` and the pass's push constants: not done.

**Runtime settings.** `WorldUBO.packParams` has 256 slots (64 before, when radiante-pt's own 62 left a pack extending
it two, and a third failed to compile with `packParams` index out of range); radiante-pt takes about 60, so a pack has
close to 200 for its own live settings (section 7).

### World data for packs

`common/pack_world.glsl` gives hooks the weather, the biome at the camera and the time of day. A hook includes it
(`#include "common/pack_world.glsl"`); radiante-pt never does, so it renders the same. It reads `skyUBO`, which every
hook point sees: the miss shader's sky, stars and clouds, the closest hit's surface, direct light and cloud shadow,
the fog and the water. `post_render/post_hook_grade.frag` declares the world and sky uniforms (set 1, bindings 0 and 1,
which the post stage always binds), so `hooks/post_grade.glsl` can use it too. Within `radiante-pt@1` functions are
only added.

| Function | Value | Iris equivalent | Java source |
| --- | --- | --- | --- |
| `float radianteTime()` | Seconds of game time, continuous over the days, still while paused; starts over after six hours of play | `frameTimeCounter` (which is real time and wraps hourly) | `RadianteRenderer.windTime` (`worldUBO.windTime`) |
| `uint radianteFrame()` | Frames drawn so far | `frameCounter` | `worldUBO.frameCounter`, counted natively |
| `float radianteHealth()`, `radianteHurt()`, `radianteFood()`, `radianteAir()` | The player: health, the flash of a hit, food, air, each 0 to 1 | `currentPlayerHealth`, `currentPlayerHunger`, `currentPlayerAir` | `PackPlayer.state()` (`skyUBO.playerState`) |
| `float radianteSpeed()`, `radianteSprinting()`, `radianteOnGround()` | Speed in blocks a second; sprinting and on the ground, 0 to 1, eased | `is_sprinting`, `is_on_ground` | `PackPlayer.motion()` (`skyUBO.playerMotion`) |
| `float radianteRain()` | Rain, 0 to 1 | `rainStrength` | `1 - SkyRenderState.rainBrightness` (`skyUBO.rainGradient`) |
| `float radianteThunder()` | Thunder, 0 to 1 | `thunderStrength` | `ClientLevel.getThunderLevel(partialTick)` (`skyUBO.thunderGradient`) |
| `float radianteWaterDepth()`, `float radianteWaterWidth()` | The water column at the eye, floor to surface, and the water's reach across at eye level, in blocks, eased; 0 out of water | none | `WaterBody` (`skyUBO.waterBodyDepth`, `waterBodyWidth`) |
| `float radianteWetness()` | The air's wetness, 0 to 1: the rain smoothed, rising with a half-life of 60 s and drying with one of 20 s | `wetness` (default `wetnessHalflife` 600, `drynessHalflife` 200, which Iris reads as deciseconds) | `PackWeather`, `getRainLevel` smoothed per frame, paused with the game (`skyUBO.wetness`) |
| `float radianteRainStoppedFor()` | Seconds since the rain fell below 0.2 after wetting the air (wetness 0.25); 0 while it rains, 1e6 before any such rain | none | `PackWeather` (`skyUBO.rainStoppedFor`) |
| `float radianteBiomeTemperature()` | The biome's base temperature, eased | `temperature` | `Biome.getBaseTemperature()` (`biomeClimate.x`) |
| `float radianteBiomeDownfall()` | The biome's downfall, eased | `rainfall` | the biome's climate `downfall`, read from `Biome.NETWORK_CODEC` once per biome (`biomeClimate.y`) |
| `float radianteBiomeSnowy()` | 0 to 1, 1 where snow falls at the camera's height | `biome_precipitation == 2` | `Biome.getPrecipitationAt(pos, seaLevel) == SNOW` (`biomeClimate.z`) |
| `float radianteBiomeDry()` | 0 to 1, 1 where nothing falls | `biome_precipitation == 0` | `getPrecipitationAt == NONE` (`biomeClimate.w`) |
| `float radianteBiomeRainy()` | `1 - snowy - dry` | `biome_precipitation == 1` | |
| `float radianteBiomePrecipitation()` | 0 nothing, 1 rain, 2 snow, eased | `smooth(biome_precipitation, ...)` | |
| `uint radianteBiomeId()` | Hash of the biome's id, 0 without a world | `biome` | `skyUBO.biomeId` |
| `vec3 radianteSunDirection()`, `vec3 radianteMoonDirection()` | Towards the sun and the moon, unit length | `sunPosition`, `moonPosition` (in world space) | `skyUBO.sunDirection`, `moonDirection` |
| `float radianteSunHeight()` | The sun's height, the sine of its elevation, -1 to 1 | | |
| `float radianteSunAngle()` | 0 sunrise, 0.25 noon, 0.5 sunset, 0.75 midnight, along the sun's own path | `sunAngle` | the angle round `skyUBO.celestialAxis` |
| `vec4 radianteDayWeights()`, `radianteSunrise()`, `radianteDay()`, `radianteSunset()`, `radianteNight()` | Sunrise, day, sunset and night, adding up to 1; day and night full 30 degrees from the horizon | Mellow's `sunriseStrength`, `dayStrength`... | |
| `int radianteMoonPhase()`, `float radianteMoonLit()` | Phase 0 (full) to 7; how much of the face is lit, 1 to 0 | `moonPhase` | `skyUBO.moonPhase` |
| `float radianteBiomeIs(uint biome)` | How much the camera is in that biome, 0 to 1, crossfading on a change | `biome == BIOME_...` | `biomeId`, `previousBiomeId`, `biomeIdBlend` |

The weather and the biome are those at the camera's position, not at the point shaded. The time of day is read off
where the sun is: it follows the Sun Path settings rather than the clock, and means nothing in the End, where the
sun's direction is the End flash's. `BiomeClimate` (Java) samples the biome at the camera
each frame and eases the climate towards it with the biome haze's time constant (most of the way in 2.5 seconds), so
an effect tied to it fades across a border. A biome's id is the FNV-1a hash (offset basis `0x811C9DC5`, prime
`0x01000193`) of the UTF-8 bytes of its id, `minecraft:snowy_plains`; `pack_world.glsl` defines
`RADIANTE_BIOME_<NAME>` for the vanilla biomes, and `radianteBiomeHash` with `RADIANTE_BIOME_HASH_START` works one
out in GLSL for a modded biome (or by hand: `h = 0x811C9DC5; for b in id.encode(): h = ((h ^ b) * 0x01000193) &
0xFFFFFFFF`). For example `radianteBiomeIs(RADIANTE_BIOME_PALE_GARDEN)` fades from 0 to 1 as the camera walks into a
pale garden.

The values sit at the end of `SkyUBO` (`common/shared.hpp`, bytes 304 to 335): `biomeClimate` (vec4), then
`thunderGradient`, `biomeId`, `previousBiomeId`, `biomeIdBlend`. Radiante PT reads none of them; its optimized SPIR-V
differs from before only in the uniform block's declaration.

**Post render bindings**, for a pack's own post passes: set 1 holds the world (0) and sky (1) uniforms; set 3 holds
the frame's images at fixed bindings whatever a pass lists as inputs: 0 `out:ldr`, 1 `out:first_hit_depth`, 2 the HDR
image, 3 `out:motion_vector`, 4 `out:normal_roughness`, 5 the bloom. A pack's textures are in set 4 at their
`sampled_binding` (`post_motion`: 4). A pass that writes `out:ldr` must not sample set 3 binding 0: copy the picture to
`post_motion` first (`post_render/post_copy.frag` reads set 3 binding 0), as `post_hook_copy` and Inkwell's
`inkwell_copy` do. A texture's `scale` is a share of the render resolution, except where a post pass draws into it:
that one holds the finished picture, after the upscaler, and its `scale` is a share of the display. Bindings 120 to 122 of the runtime resources' set are Radiante PT's debug view images: a pack that
extends it must not use them.

**Which binding numbers a pack may take.** A pack that extends Radiante PT shares the runtime resources' set with
it, and two resources on one number stop the pack from loading ("duplicate runtime binding"). Radiante PT keeps 0
to 63 and 120 up for itself and adds textures there as it grows (48 to 50 were free once, and the Mellow port, which
had taken them, stopped loading when Radiante PT did); a pack's own textures and buffers go on 64 to 119.

**Resources by name.** A texture that gives neither `sampled_binding` nor `storage_binding` is put on the first
free number of 64 to 119, in the order the pack lists them (`shader_pack_loader.cpp`), and every compile gets the
numbers as defines (`ShaderPackLoader::addResourceDefinitions`; `resource_defines` in `compile_pack.py` for the
offline check): `RADIANTE_TEXTURE_<NAME>`, `RADIANTE_IMAGE_<NAME>`, `RADIANTE_BUFFER_<NAME>`, and the sets
`RADIANTE_PACK_SET_RAY_TRACING` (5) and `RADIANTE_PACK_SET_POST` (4). Aether declares its noise image this way.
A pack written so holds no set or binding number at all, which is what lets Radiante PT grow without breaking it.

### Post passes: live settings and bloom

`common/pack_post.glsl` is for a pack's post passes and `hooks/post_grade.glsl` (which `post_hook_grade.frag`
includes it for). It declares the world and sky uniforms, unless the pass defined `RADIANTE_POST_UNIFORMS_DECLARED`
after declaring them itself, so a runtime attribute's define (a read of `worldUBO.packParams`) works in a post pass as
in the ray tracing shaders. A runtime value is only known when the shader runs: it is tested with `if`, never `#if`.

It also gives the bloom, set 3 binding 5: the tone mapping module's own bloom pyramid (`bloom_down.frag`,
`bloom_up.frag`: the exposed HDR picture, five levels down to 1/32 and four back up), the finest combined level at
half the picture's size. The pyramid runs with Radiante's Bloom setting, or for a pack that sets the `execution_post`
global `RADIANTE_POST_BLOOM` to true (`ToneMappingModule::runsBloom`, read at each build); only the setting adds it
to the picture itself. Without either, binding 5 holds one black texel and nothing more is drawn, so Radiante PT costs
nothing extra. Its threshold, scatter and level weights are Radiante's bloom settings.

| Function | Value |
| --- | --- |
| `vec3 radianteBloom(vec2 uv)` | The bloom, linear, on the exposed scale before tone mapping, never negative |
| `vec3 radianteBloomDisplay(vec2 uv, float strength)` | `strength` of it tone mapped (`x / (1 + x)`) and encoded for the screen |
| `vec3 radianteAddBloom(vec3 color, vec2 uv, float strength)` | A display colour with that bloom added as light |

Lens flares read it at mirrored or stretched positions; chromatic aberration reads the picture
(`hookPostGradeInput`) per channel. The example pack does both, with live strengths.

### Checking a pack offline

`native/src/tools/shader_pack_stage` (a CMake target outside the default build) stages a pack as the loader does;
`--self-test` runs the merge rules' checks and `--extract` the zip extraction (`zip_safety_test.py` feeds it crafted
zips). `native/src/tools/compile_pack.py` compiles a staged pack's shaders with
glslangValidator and the defines the loader gives at default settings (attributes, runtime attributes as
`worldUBO.packParams` reads, debug view defines, pass defines, execution variables, SHaRC variants; `--debug-view`
compiles with a view chosen). In game, `/radiante pack validate` does the same with the real settings. See
[examples](../../examples/shaderpacks/README.md#check-a-pack-without-the-game).

## 6. Public headers (phase 2)

`#include <radiante/v1/...>`, from an include root the loader puts before the pack's own folder in every pack compile
(`shader_pack_loader.cpp`), so a pack gets the headers of the Radiante it runs on, not a copy it carries. They live in
`native/src/shader/include/`, and the native build installs them with the renderer's other shaders. The shader cache
hashes them like the pack's own includes: a changed header recompiles the shaders that include it.

| Header | Contents |
| --- | --- |
| `bindings.glsl` | Every built-in set/binding as named declarations |
| `scene.glsl` | TLAS, instance and geometry lookup |
| `vertex.glsl` | `radianteFetchTriangle(...)`: positions, normal, UVs, colour, light, surface flags, over both the full and the compact chunk layouts |
| `surface.glsl` | What a ray hit, one function per surface flag: `radianteIsWater(surfaceFlags)`, lava, glass, pane and its open ends, leaves, plants, thin, frost, blend, layer, rain, a splash of water, falling snow (`radianteIsSnowfall`, which reaches `hookFallingWeather`, not `hookSurface`), frost on glass (`radianteIsGlassFrost`), held item and held light, unlit, glow light |
| `uniforms.glsl` | `RadianteWorld` and `RadianteSky`: `WorldUBO` and `SkyUBO` under names of their own, for a pack that declares the uniform blocks itself; accessors (sun, moon and its phase, weather, wind, brightness, night vision) planned |
| `noise.glsl` | Published. Pure functions, no uniform or texture: `radianteHash` (float, vec2, vec3, and pixel plus frame), `radianteHash2`, `radianteHash3`, `radianteNoise` and `radianteFbm` (2D, 3D), `radianteWorley` (2D, 3D), `radianteLuminance`, `radianteSaturate`, `radianteSrgbToLinear`, `radianteLinearToSrgb`. What a function returns for an input never changes within v1 |
| `material.glsl` | `radianteSampleMaterial(...)`: albedo, normal, roughness, metal, emission, subsurface from LabPBR and converted Bedrock RTX packs |
| `payload.glsl`, `sharc.glsl`, `restir.glsl`, `omm.glsl`, `lod.glsl`, `debug.glsl` | Shared payloads, radiance cache, reservoirs, micromap state, Distant Horizons coverage, debug output |

Radiante PT moves onto these headers first; a header is only published once Radiante PT uses it. Published so far:
`surface.glsl`, and `uniforms.glsl`, the one exception: Radiante PT keeps the old names, since its `radiante-pt@1`
hooks hand packs `worldUBO` by them. The native build checks it against `common/shared.hpp` instead, member by member
(type, offset, matrix and array strides; `native/src/tools/check_v1_layout.py`, run whenever Python 3 and `spirv-dis`
are found), so the two cannot drift apart. Its structs may stop short of the engine's (`handPrimaryBounds`, the
renderer's own, is left out), and members are only ever added at their end. The rest are planned. The surface tests
`surface.glsl` replaces (`isLeavesSurface`... in `util/vertex.glsl`) stay for the `radiante-pt@1` packs that call
them.

A pack that uses Radiante only through these headers and the `radiante-pt@1` hooks can have any licence
([LICENSE-EXCEPTION.md](../../LICENSE-EXCEPTION.md)), so they are written from scratch, with nothing copied from
Radiance, MCVR or Vanilla-PT.

## 7. Settings

Every attribute of a pack is a setting, named through its `lang` files; `"runtime": true` attributes change live
through `worldUBO.packParams` (256 slots, `PRISM_PACK_PARAM_COUNT` in `common/shared.hpp`; Radiante PT takes about 60,
in the order it lists them, then a pack's own), the rest rebuild. They work in every stage: ray tracing, compute and
full-screen passes, the post passes included (section 5, post passes). Values are checked against the pack's types
in `Pipeline.getModuleAttributes`.

**The pack's page** (phase 4, built). With a pack other than Radiante PT in use, its own attributes (the names it
declares that Radiante PT's `configs.json` does not have) are on a section of Radiante's settings named after the
pack, with its icon (`RadianteOptionsScreen.Category.PACK`, built by `PackSettingsPage`); Radiante PT's attributes
keep their rows on Radiante's pages, and the pack's own ones leave the Advanced groups (`AdvancedOptions`). The keys
are read in Java from the pack's own `configs.json`, not the merged one (`ShaderPackLibrary.settings`, cached by file
time; parsed by `ShaderPackSettings`, unit tested in `ShaderPackSettingsTest`). The native loader ignores them, as it
ignores any key it does not know, and the `extends` merge carries them like any other field, so no native change was
needed. All optional; a value of the wrong kind is dropped with a warning in the log, never the pack:

| Key | Where | Meaning |
| --- | --- | --- |
| `group` | attribute | Heading (lang key) the row goes under; a folding block per group, open until folded. None: top of the page |
| `order` | attribute | Sort key (default 0), then the place in the file; groups in the order of their first row |
| `advanced` | attribute | Shown only with Advanced on, under the group's rows, a step in and dimmer; ungrouped ones in a folding group |
| `description` | attribute | Lang key (or literal text) for the description panel, above the attribute's name and range |
| `performance_impact` | attribute | `low`/`medium`/`high`, shown as `OptionImpact` (through `SettingsLayout.Availability.impact`) |
| `step` | attribute | Slider step from the minimum for `int_range`/`float_range` (`AdvancedOptions.row`) |
| `visible_when` | attribute | `{"attribute", "equals" or "not_equals"}`, a value or a list; the row is left out while it does not hold. A change to the watched attribute lays the screen out again. Values compare by type (`ShaderPackSettings.sameValue`) |
| `presets` | top level | `[{"name", "description", "values": {...}}]`: a Pack Preset row first on the page; picking one stages its values (normalized to each type by `ShaderPackSettings.normalize`) with the other pending changes, so Apply builds or pushes them live as usual. The row shows the first preset all of whose values match, or Custom. Only the pack's own attributes |

Names in `visible_when` and `presets` may leave out `render_pipeline.module.ray_tracing.attribute.`.
Group, description and preset names come from the pack's `lang/*.lang` files, which the renderer already returns
with the attributes (`Module.dynamicTranslations`); captions fall back to them when Radiante's lang files lack a key
(`AdvancedOptions.known`), so a pack's setting names now show on every page.

**Radiante PT's settings under a pack.** Radiante PT's defaults are the Bedrock RTX look (`BedrockRtxValues`), and
nothing writes other values over a pack's. A pack built on Radiante PT starts its settings at those defaults, and
gives one of them another default with an entry of the same name in its `configs.json`
(`{"name": "...", "default_value": "..."}`, merged by name, section 5); the `mellow-port` example turns Wind on with such
an entry. Settings of the other modules (tone mapping) are not the pack's: they stay as the player set them, so a pack
grades the picture in `hooks/post_grade.glsl` instead; tone mapping's bloom intensity and exposure speeds are out of a
pack's reach (a pack-level default for module settings would be needed).

Not done: `requires_feature`; rows for `vec3` attributes. (Live settings in post passes: built, section 5.)

## 8. Materials and opacity micromaps

- Per-material ids (planned, phase 5): a `materials` block maps block/entity tags or ids to the pack's own material
  ids (`"#minecraft:leaves": "foliage"`), carried per geometry so shaders can branch on them; the surface flags cover
  the common cases today (`radianteIsLeaves`, `radianteIsPlant`).
- **Foliage translucency and micromaps**: with opacity micromaps the GPU answers cut-out hits without the any-hit
  shader, so light cannot be tinted while passing through leaves. Two ways for a pack:
  1. **Light at the leaf** (works today, keeps micromaps): add the light arriving from behind when shading the leaf;
     the example pack does this in `pt/pt_direct.glsl`. Loses only coloured shadows on the ground.
  2. **Micromap opt-out per material** (planned): `"omm": "off"` for a material moves those quads to geometry without
     micromaps (as `bakeSection` already does for glass and animated sprites), so the pack's any-hit shader runs.
     Costs frame rate in forests; the setting says so.

## 9. Resources, passes and renderer features

- Today: `textures`, `buffers`, `passes` (`ray_tracing`, `compute`, `full_screen`, `render`) and `execution`
  scripts; SHaRC through `sharc.update_pass`/`resolve_comp`.
- A denoiser of the pack's own: compute passes after the base's script, on the first hit's light as NRD's pipelines
  get it (`VPT_NRD_SIGNALS`, set by `PipelineBuild.syncDenoiserSignals`), writing the finished pixel to
  `out:first_hit_clear` with an alpha of 1, which `nrd/prepare.comp` and `nrd/compose.comp` leave alone. The images and
  what they hold: [the guide](../en/shader-packs.md#a-denoiser-of-your-own), `own-denoiser` the example. NRD's passes
  still run, over empty pixels (about 0.45 ms); a way to turn them off for such a pack is not built.
- Planned (phase 6): built-in resources by name; custom resources with generated declarations
  (`radiante/pack_resources.glsl`); declared outputs for the denoiser (the pack states which guide images it writes,
  Radiante picks NRD or DLSS-RR); ReSTIR reservoir helpers; optional extra outputs (segmentation, separate
  direct/indirect) created only when a pack asks; Distant Horizons LOD and entity/particle data.

## 10. Development loop

The Shader Packs screen shows a failed pack's errors with file and line under the list (Copy Error). Besides:

**Checking a pack** (`shader_pack_check.cpp`, `Pipeline.validateShaderPackNative`, `ShaderPackValidation`): the pack
is loaded and every shader a build of it would compile is compiled, for both stages, with the ray tracing module's
current attributes and this device's features (micromaps, SHaRC), on a Java thread of its own while frames are
drawn. It never touches the running pipeline: no fallback to Radiante PT, zips extracted and packs staged under
`temp/shaders/world/ray_tracing/check/` (a build's folders are never rewritten under it), no shader modules, and
compile errors are not written to the error log (`gpu::Shader::QuietErrors`), where `ShaderPackTrial` would take them
for the running pack's. The SPIR-V goes to the shared cache: a folder pack that does not extend another reads its
files in place, so the build that follows finds them all; one that extends Radiante PT is staged elsewhere for the
check, so the build compiles again what changed. The report: the loader's reason, or each failing shader's path and
compiler lines.

**Hot reload** (`ShaderPackHotReload`): the active pack, when it is a folder in `radiante/shaderpacks/`, is looked at
once a second (names, sizes and modification times; folders starting with a dot skipped; at most 20000 files). A
change that has settled for a second is checked; a pack that passes is built through the background rebuild
(`Pipeline.requestRebuild`, `BackgroundRebuild.apply`: prewarm while drawing, then a short build), so the picture
changes without a wait screen. A pack that fails is not built: the running pipeline stays, a popup gives the first
error, and the report goes to the Shader Packs screen (`ShaderPackTrial.reportCheckFailure`) and the game log.

**Commands** (`RadianteCommands`, registered as client commands by each loader): `/radiante pack validate [name]`
checks a pack in the folder (the active one without a name) without switching and prints the report in the chat;
`/radiante pack reload` checks and reloads the active folder pack now; `/radiante debug view [view|off]`.

**Debug views**: a pack lists them in `configs.json`:

```json
"debug_views": [{"name": "wetness", "define": "MY_DEBUG_WET", "value": 1}]
```

Every view's define is in the shaders' defines as 0, and the chosen view's as its `value` (1 when left out), and in
the numbers the execution scripts and texture sizes read, so a pack can run passes or size images only while a view
is chosen. The view is an attribute of the ray tracing module that Java adds to the build only
(`render_pipeline.module.ray_tracing.attribute.debug_view`), never saved. `debug_views` merge by name under
`extends`, so a pack keeps Radiante PT's views and adds its own.

Radiante PT's views share `RADIANTE_DEBUG_VIEW` (`common/debug_view.glsl`): `albedo` 1, `normal` 2, `roughness` 3,
`metallic` 4, `emission` 5, `depth` 6, `motion` 7, `flags` 8, and the heat maps `anyhit` 9 and `bounces` 10
(`common/debug_count.glsl`: the any-hit shaders and the bounce loop add to the atomic image `radiante_debug_count`,
binding 122, which `debug_view_capture` turns into colour and clears). While one is chosen, the compute pass
`debug_view_capture` (after the world pass) turns the guide images the ray generation shader wrote into display
colours in `radiante_debug_view` (render resolution; one texel while no view is chosen, sized by
`if(RADIANTE_DEBUG_VIEW, RENDER_WIDTH, 1)`), the closest-hit shader writes the surface flags there itself, and
`post_debug_view` draws it last in the post stage, after any grade. Planned: SHaRC heat map (SHaRC's own
`sharc_debug_mode` meanwhile) and micromap coverage.

## 11. Safety

Packs are code that runs on the GPU. Radiante does not sandbox shaders; it limits the damage:

- A pack that fails to load or compile is replaced by Radiante PT before the player sees a broken frame.
- A pack that hangs or crashes the GPU (`VK_ERROR_DEVICE_LOST`) ends the game, so a marker file
  (`radiante/shaderpacks/.trying`) makes the next start go back to Radiante PT and say which pack it was.
- Packs are read from `radiante/shaderpacks/` only. Zips are extracted entry by entry with their own checks (section
  5); a folder pack that extends another has the same limits and its symbolic links are
  skipped. Shaders get no file or network access (GLSL has none).
- Players should get packs from places they trust, as with any mod; the screen shows author and licence.

## 12. Keeping this up to date

- A change to anything a pack reads (vertex layout, surface flags, uniforms, bindings, `configs.json` keys, include
  files) updates this page in the same commit, and says in `changelog.md` whether packs need changes.
- What `radiante/v1` publishes changes only through it: append-only within a version, or a new version
  ([versioning](#4-versioning-and-compatibility)).
- The roadmap lives in [issue #55](https://github.com/Gabrieli2806/Radiante/issues/55); tick a phase there when it ships.
- The example packs are rebuilt and tried after every change to Radiante PT they touch (`./gradlew shaderPackExamples`,
  then select them in game); a change to a hook's call site is checked offline first (`native/src/tools/`,
  [§5](#checking-a-pack-offline)).
