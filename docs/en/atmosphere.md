[← Back to the index](README.md)

# A sky of your own

![The sky Radiante draws, from noon to midnight](../images/sky-hours.webp)

With **Atmosphere: Bedrock** (Sky & Fog), the default, Radiante takes the sky from a picture with a strip for every hour. The
picture comes with the mod and is the same on Windows, Linux and Android. Put another in its place and the sky is yours: no
shader pack, no code.

## Paint it

1. Make the folder `radiante/atmosphere/` in the game's folder.
2. Put your picture there as `sky.png`. To start from Radiante's, take
   [`sky.png`](https://github.com/Gabrieli2806/Radiante/tree/mc/26.4/native/src/shader/world/ray_tracing/internal/radiante-pt/textures).
3. Restart the game.

To go back, take the file away. A file that is no picture is left out, and the log says so.

### `sky.png`

Nine strips of the same height, one under the other. Any size works: Radiante's is 64 × 576, so each strip is 64 × 64.

| Strip, from the top | Evening | Morning |
|---|---|---|
| 1 | 12:00 PM | 12:00 PM |
| 2 | 1:30 PM | 10:30 AM |
| 3 | 3:00 PM | 9:00 AM |
| 4 | 4:30 PM | 7:30 AM |
| 5 | 6:00 PM, sunset | 6:00 AM, sunrise |
| 6 | 7:30 PM | 4:30 AM |
| 7 | 9:00 PM | 3:00 AM |
| 8 | 10:30 PM | 1:30 AM |
| 9 | 12:00 AM | 12:00 AM |

- In a strip, the top is the sky straight up and the bottom is the horizon.
- The left is the side of the sun, the right the opposite side.
- Paint the night as bright as a picture needs to be seen. Radiante darkens the evening and the night itself.
- The sky lights the world: a green sky gives green shade.

### `sky_light.png`

Optional: the colour of the light. One row, the sun's from noon to sunset in the left half, and the moon's from nightfall to
midnight in the right.

## In a shader pack

A pack that extends Radiante PT brings its sky as `textures/sky.png` and `textures/sky_light.png`: they take the place of
Radiante's, with no code. A player's own in `radiante/atmosphere/` still comes first; for a pack that must have its sky, add this
to the textures of its `configs.json`:

```json
{"name": "sky_table", "external_paths": []}
```

For a sky worked out in code, use the hook `hooks/sky.glsl` ([shader packs](shader-packs.md)).
