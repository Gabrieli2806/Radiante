# A sky a resource pack draws

A server can give a place a sky of its own: its resource pack draws it in the game's core shaders, over the overworld's
(`core/sky_occluder.fsh`), the End's (`core/position_tex_color.fsh`) or any other part of the sky. Radiante runs no core shaders in
its picture, and shows that sky all the same: overhead, in reflections, and in the light and the fog of the place.

**Nothing has to be done for it.** The game's own sky renderer is run with the pack's shaders, once for each face of a cube, and
Radiante takes the picture. So any shader works, with any texture, and it changes when the pack changes it.

A small file in the pack is there for those who want more: the exact place and strength of the light, or no sky from the pack at
all.

## When it shows

Packs change these shaders for the interface too, and must not take Radiante's sky away with that. So the sky is also drawn very
small, some ten times a second, with the pack's shaders and with the game's. Where more than one hundredth of it differs, it is
the pack's sky; a pack that replaces only textures (sun, moon, End sky) differs in nothing, and Radiante uses those textures itself.
Without a pack that changes any of these shaders nothing of this runs.

- What the game leaves out stays out: no pack sky in lava, powder snow, blindness or a boss's fog, nor in the Nether.
- A camera tilted in `include/projection.glsl` does not tilt the sky's picture ([camera-roll.md](camera-roll.md) is for that).
- A shader that goes by the pixel on the screen (`gl_FragCoord`, `ScreenSize`) and not by the direction is drawn for each face, and
  shows its edges.
- Players turn it off with **Resource Pack Skies** in Sky & Water.

## Where its light comes from

How much light there is and in what colour is up to the environment attributes (below). Its direction is read out of the picture: one
bright disc that stands out on every side, with nothing else like it in the sky, is taken for the sun, once it has been there for
two seconds. The game's own sun or moon is taken by its path where the pack leaves it in sight. With no such disc the light comes
from the whole sky, and there are no hard shadows. Clouds, fireworks and lanterns are not taken for it; a sun in a sky almost as
bright as itself is not found either. The file settles it.

## The file

`assets/<namespace>/radiante/sky/<name>.json`; the pack on top decides. Only `format` is needed. A file that is wrong is named in
the log with the reason, and left out.

Only the light, for a sky that is always the same:

```json
{
  "format": 1,
  "lights": [ { "from": 0, "to": 0, "keys": [ { "direction": [0.8, 0.4, 0.5], "share": 0.7 } ] } ]
}
```

No sky from this pack:

```json
{ "format": 1, "automatic": false }
```

Several skies, told apart by a fog distance, drawn with a function of the pack's:

```json
{
  "format": 1,
  "signal": { "fog": "sky_end", "min": 1.0, "max": 4.0, "apart": 0.01 },
  "shader": "my_pack:skies.glsl",
  "function": "my_sky",
  "pixels": 320,
  "lights": [
    { "from": 1.0, "to": 1.9, "keys": [
      { "at": 0.0, "direction": [-0.8, 0.5, 0.3], "share": 0.75 },
      { "at": 1.0, "direction": [0.6, 0.4, -0.7], "share": 0.4, "color": "#a8b8f0" } ] }
  ]
}
```

A longer one is in [pack-sky-example.json](pack-sky-example.json).

| Key | What it says |
|---|---|
| `format` | `1` |
| `automatic` | `false`: the pack's sky shows only where `signal` or `skybox` say so. `true` if left out: also wherever it differs from the game's |
| `signal.fog` | Which fog distance has the signal: `sky_end` (`FogSkyEnd`, `minecraft:visual/sky_fog_end_distance`) or `clouds_end` (`FogCloudsEnd`, `minecraft:visual/cloud_fog_end_distance`) |
| `signal.min`, `signal.max` | Between these two, neither of them included, the distance is a signal and the pack's sky shows |
| `signal.apart` | How far it has to be from the other of the two distances, `0.01` if left out. Water, lava, powder snow and blindness write both alike, and are no signal |
| `skybox` | What stands in for the signal where the fog has none, by the dimension type's `skybox`: `{ "end": 0.0 }`. `none`, `overworld` and `end` |
| `shader`, `function` | A GLSL function that draws the sky, in place of the game's picture of it, and the shader include it is in: `my_pack:skies.glsl` is `assets/my_pack/shaders/include/skies.glsl`. What it includes comes along. They go together, and need a `signal` or a `skybox`. It takes up to some twenty seconds to compile the first time, and until then, or if it does not compile, which the log says, the picture is used |
| `pixels` | How many pixels a face of the sky's cube has along a side, 16 to 1024; `768` if left out, `384` on phones, `512` with a function. A sky drawn in cells should say how many there are to a face: it is then exact |
| `smooth` | `true` blends between those pixels, `false` keeps them sharp. `true` if left out, `false` with a function |
| `lights` | Where the light in each sky comes from (below). Without it, as said above; with a function, from the whole sky |

A function is worth it for a sky drawn in cells, which stays sharp. For everything else the picture does.

## The function

```glsl
vec3 my_sky(float signal, vec3 direction, float seconds, vec3 fog)
```

- `signal`: the fog distance as it is.
- `direction`: where the view goes, of length 1, y up. Below the horizon too: a sky that ends there returns `fog`.
- `seconds`: `GameTime * 1200.0`, from 0 to 1200 and over again.
- `fog`: the fog's colour, as a core shader has it.
- It returns the colour as it is meant to be seen, 0 to 1.

It may use nothing else: no textures, no uniforms, no `gl_FragCoord`, no `discard`, no `dFdx`, `dFdy` or `fwidth`. It is compiled as
GLSL 4.60, without the `#version` and `#extension` lines of the files it is in.

## The light

The world is lit by the environment attributes, not by the picture: `sky_light_color` and `sky_light_factor` say how much light there
is and in what colour, `ambient_light_color` what there is of it even in the shade. A place that leaves them alone stays as dark as the game has
it. The picture only decides from which side more of the light comes.

A sun or a moon casts shadows, and only the pack knows where it is. `lights` has a stretch of the signal for each sky:

| Key | What it says |
|---|---|
| `from`, `to` | The signal at the beginning and at the end of that sky. A little past the end it is still the same one, for lightning |
| `keys` | One or more points on the way, in order. Between two of them the light goes over from one to the other |
| `at` | Where on the way, `0` to `1`, `0` if left out |
| `direction` | Towards the light, x, y, z. Under about seven degrees over the horizon its shadows only graze the ground |
| `share` | How much of the light comes from there, `0` to `1`, `0.7` if left out. The rest comes from the whole sky |
| `color` | Its colour, in place of `sky_light_color`'s |

The game's sun, moon, stars, clouds and weather are left out while a pack's sky shows. The fog is the one the attributes ask for
(`fog_color`, `fog_start_distance`, `fog_end_distance`), and over the last tenth of the world loaded the one that hides its edge, as in the game.

## The code

`SkyCapture` runs Minecraft's `SkyRenderer` into its own image with pipeline caches of its own, one with the packs' shaders and one
with the game's, and compares the small pictures; `SkyPicture` is the comparison and the search for the light, with nothing of
Minecraft in it (`SkyPictureTest`). `PackSky` reads the file, decides each frame what the sky is drawn from and reads the attributes
(`PackSkyTest`). `native/src/prism/render/pack_sky.cpp` puts the picture, or the function, on the six faces, with a compute shader
compiled on a thread of its own, so that a pack's mistake never reaches the tracer. `common/pack_sky.glsl` and
`common/pack_sky_drawn.glsl` in radiante-pt show it, for both tracers; the sky's type is then 3 (`worldUBO.skyType`). Another sky, or
lightning, counts as the time being set (`time_set.hpp`), which drops the light kept from before.

To try a pack's skies without its server: `packsky=<sky fog end>[,<cloud fog end>]` in a dev script (`DevAutomation`). With debug
logging on, each new sky is named in the log with how much of it differs and where its light was found.
