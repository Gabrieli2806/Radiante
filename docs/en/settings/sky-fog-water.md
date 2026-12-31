[← Settings](../settings.md) · [Index](../README.md)

# Sky & Water

The menu's **Sky & Water** section (groups Sky, Clouds, Fog, Water). What the weather does to the ground, and the air
of each biome, are in [Extras](extras.md).

**Weather skies.** Rain, thunderstorms and snow each have their own sky and light: rain a slate blue with a cool light, a thunderstorm near indigo with a much darker picture, snow a bright pale blue-white. Dawn and dusk leave a muted warm band on the horizon, and an overcast night is a deep blue. Under a roof the rain and the snow come in through doorways and under eaves, not through walls.

![Radiante settings: Sky & Fog](../../images/ui/settings-sky.png)

**Volumetric fog.** Fog off and on at sunrise.

<!-- compare -->
| Off | On |
|---|---|
| ![Off](../../images/compare/volumetric-fog-off.webp) | ![On](../../images/compare/volumetric-fog-on.webp) |

Defaults are radiante-pt's, the Bedrock RTX look ([bedrock-rtx.md](../bedrock-rtx.md)).

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Atmosphere** | Java · Bedrock | Bedrock | Bedrock: a sky painted for every hour, in the style of Bedrock RTX; you can [put your own](../atmosphere.md). Java: a sky worked out from the air, whose colours follow the atmosphere settings under Advanced. |
| **Clouds** | Off · Vanilla · Volumetric | Vanilla | How clouds are drawn. Volumetric are real 3D clouds that can cast shadows and cost the most GPU time; Vanilla is cheaper (the usual flat cloud mesh, but traced and lit); Off is fastest. |
| **Cloud Height** | -96 – +320 blocks | 0 | Raises or lowers the Vanilla clouds above their usual height. Vanilla clouds only. |
| **Cloud Thickness** | 25% – 400% | 100% | How tall the Vanilla clouds are, against Minecraft's 4 blocks: thinner sheets or towering blocks of cloud, still in Minecraft's cells. |
| **Cloud Shadows** | On / Off | Off | Volumetric clouds cast soft shadows on the ground. Volumetric clouds only, like the three below. |
| **Cloud Coverage** | 0% – 100% | 50% | How much of the sky volumetric clouds cover. |
| **Cloud Density** | 0% – 400% | 100% | How thick volumetric clouds are. |
| **Cloud Quality** | 8 – 256 | 64 | Steps taken through volumetric clouds per ray. Higher is smoother and costs frame rate. |
| **Stars** | 100 – 20000 | 3000 | How many stars the night sky has. |
| **Stars at Altitude** | 0% – 400% | 100% | How much clearer the stars get the higher you are: at 100% they are twice as bright from a mountain top (around Y 190) as from sea level. 0% keeps them the same everywhere. With Biome Ambiance on, the biome's air counts too: sharper over deserts, peaks and the open sea, dimmer in a swamp's or a jungle's haze. |
| **Sun Glow** | 0% – 300% | 100% | The halo around the sun. |
| **Light Shafts** | 0% – 1000% | 100% | Beams of light through windows, skylights and leaves, within about 48 blocks of you. Needs Volumetric Fog. |
| **Fog Veil Dimming** | 0% – 100% | 25% | How much the hazy air near you dims what is behind it, as a share of the light it scatters. Distant lava, lights and land fade into the fog instead of keeping their full glow behind a pale veil; 0% only adds the veil. Needs Volumetric Fog. |
| **Aerial Perspective** | 0% – 400% | 0% (off) | The air's own haze over the distance: far terrain, Distant Horizons' included, fades towards the sky behind it, about an eighth of the way at 16 chunks and two fifths at 64 at sea level on a clear day. Thicker in rain, thunder and humid biomes (jungle, swamp), thinner over deserts and from a mountain top, none in caves. Works with Volumetric Fog on or off and with Biome Ambiance (whose haze it does not stack on). 0% turns it off; no effect on performance. |
| **Aerial Perspective Start** | 0 – 1024 blocks | 128 | How far from you the distance haze begins. Nothing nearer is hazed; past it the haze comes in over half that distance again (at least 32 blocks). Raise it to keep more of the land around you crisp. |
| **Sun Path** | Vanilla · Tilted · Custom | Vanilla | Vanilla: sun and moon cross straight overhead from east to west. Tilted: the path leans ten degrees south, so noon shadows are not straight down. Custom shows when the [Sun & Moon Path](#sun--moon-path-advanced) settings hold anything else. |
| **Vanilla Sun/Moon Rotation** | On / Off | On | Keeps the sun and moon squares lined up with their path as in vanilla, instead of turning as they cross the sky. |
| **Resource Pack Skies** | On / Off | On | Shows the sky a resource pack draws, usually a server's, wherever it differs from Minecraft's own: overhead, in reflections and in the light. Off keeps Radiante's sky everywhere. |
| **Volumetric Fog** | On / Off | On | Ray marches the air: sunlight and moonlight scatter in it, and trees and terrain cast light shafts through it. Costs noticeably more GPU time than the plain haze. By default it is Bedrock's own fog volume. |
| **Fog Style** | Froxel · Radiante | Froxel | Froxel: a 3D grid of light fixed to the world around the camera, lit cell by cell and kept across frames, so the fog holds still while you look around; sharper shafts, block lights glow in the fog, and it costs less. Radiante: each pixel marches the air itself; follows every surface exactly but costs more. Hidden while Bedrock Volumetric Fog (Advanced, on by default) fogs the air with its own volume. |
| **Volumetric Fog Strength** | 0% – 400% | 60% | How thick the air that shows sunbeams and light shafts is. No effect on performance — only the sample count (in [Performance](performance.md)) does. |
| **Fog Distance** | 48 – 192 blocks | 128 | How far volumetric fog and light shafts reach. |
| **Water Waves** | 0% – 400% | 100% | How rough the water surface is. 0% is a flat, mirror-like surface. |
| **Water Murkiness** | 0% – 400% | 15% | How quickly the view fades out underwater. Lower is clearer, and lets more light and colour reach the bottom. 100% is Bedrock's full extinction. |
| **Underwater Light Rays** | 0% – 400% | 100% | Shafts of sunlight through the water surface while underwater. |

With Bedrock Volumetric Fog on (under Advanced, the default) the air is fogged
by Bedrock's own volume, 50 blocks deep: it shows the biome's fog (with Biome Ambiance on) and the light shafts
(Light Shafts and Volumetric Fog Strength set how strong). It has no use for Fog Distance or Volumetric Fog
Quality: those rows are grey and say so. The haze over the distance beyond it is Aerial Perspective.

## Sun & Moon Path (advanced)

With **Advanced** on, the Sun & Moon Path group sets the sky's path by hand. Everything that uses the sun or the moon
follows it at once, without a rebuild: the sky and its glow, shadows, clouds, fog and light shafts, water and the
Bedrock RTX lighting.

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Sun Path Tilt** | -45° – 45° | 0° | How far the sun's path leans from straight overhead: positive south, negative north. The sun still rises and sets at the same times. Tilted is 10°. |
| **Sun Path Rotation** | -180° – 180° | 0° | Turns the path around the sky; positive turns it clockwise seen from above, moving sunrise from the east towards the south. |
| **Sun Rotation** | -180° – 180° | 0° | Turns the sun's square around its own centre. Only how it looks. |
| **Moon Follows Sun** | On/Off | On | The moon crosses on the sun's path, opposite the sun, as in vanilla. Off, it takes the two settings below; it still rises as the sun sets. |
| **Moon Path Tilt** | -45° – 45° | 0° | The moon's own lean, as Sun Path Tilt. Only with Moon Follows Sun off. |
| **Moon Path Rotation** | -180° – 180° | 0° | The moon's own turn, as Sun Path Rotation. Only with Moon Follows Sun off. |
| **Moon Rotation** | -180° – 180° | 0° | Turns the moon's square around its own centre. Only how it looks. |

With ray tracing off, Minecraft draws its own sky, which keeps vanilla's path.
