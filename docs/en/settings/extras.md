[← Settings](../settings.md) · [Index](../README.md)

# Extras

What Radiante adds to the world beyond ray tracing: rain that wets the ground, snow that settles, wind in the leaves,
the air of each biome, the light of the torch in your hand. Each can be turned off by itself.

![Radiante settings: Extras](../../images/ui/settings-extras.png)

## Weather

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Wet Ground in Rain** | On / Off | On | Surfaces under open sky darken and shine while it rains, and dry slowly after. |
| **Puddles** | 0% – 100% | 50% | How much standing water rain leaves on the flat tops of open full blocks, slabs and stair steps, with Wet Ground in Rain on: drops of a pixel or a few come down evenly over the ground first, as the snow's first flakes, then puddles with pixel edges grow among them and join into one sheet with rain rings in a minute and a half or so of rain (on grass and earth only the largest puddles), then it breaks up into puddles again and dries within half a minute of the rain (Drying Time). Aether, with Pixel Weather off, gathers it in patches that merge. Full from 50%; 0% leaves only wet ground. |
| **Snow & Frost in Cold Biomes** | On / Off | On | Surfaces under open sky in snowy biomes gather rime frost and a blanket of snow that settles evenly everywhere at once as snowfall continues, in flakes of a few pixels, with a band of snow along the top edge of the sides of the blocks it lies on, as the snowy grass block has. It melts in ragged rings around torches, lanterns, campfires, furnaces, lava and bright lights such as glowstone and froglights, and round your feet when you stand still for a couple of seconds holding one of them (or a lava bucket), the round filling back in from its rim after you walk on; it clears slowly after the storm. A block put down starts bare and gathers its snow like the ground did. Fences, walls and panes carry snow on every top open to the sky and a band along the top edge of their sides; a torch or a lantern does not melt it off them, only fire, lava and lit campfires and furnaces do. Grass, tall grass and ferns catch a dusting of snow on their tips; flowers, crops, saplings and berry bushes keep their colours. Dirt paths and farmland keep none (Snow on Paths & Farmland). Chests and the other blocks Minecraft draws as entities carry it as any block does, and animals, monsters and players with Snow on Creatures. Snow does not lie under water, settles again evenly where water or lava drained away, and slides off a trapdoor that is opened. Players and mobs walking on snow leave footprints where their feet land, which falling snow fills back in; wet feet out of the water tread it into slush, and feet coming in off the snow leave clumps of it on the floor that melt and dry within half a minute. Like puddles and ripples, all of it is drawn in pixels a sixteenth of a block across, as Minecraft draws its textures (Aether offers smooth shapes instead). Glass and glass panes where it snows grow a ragged rim of frost in from their edges, whole pixels up to three deep: each block's own rim, or with Seamless Glass only the outer edges of the joined sheet, so a big window is frosted round its border and clear in the middle. The frost creeps in a pixel at a time while it snows and goes back the way it came once it stops, and stays thinner near a light (a torch, a furnace, a campfire), none forming in its full glow. |
| **Snow on Creatures** | On / Off | On | Needs Snow & Frost in Cold Biomes. Snow settles on the heads and backs of animals, monsters and players that stand in the snowfall, over about a minute and a half. Under a roof it melts, sooner by a fire, and in water it is gone at once; a run or a blow shakes it off. Snow golems, strays, polar bears and what lives in fire stay as they are. |
| **Snow & Frost Cover** | 0% – 200% | 100% | How strongly rime frost and fresh snow coat open surfaces during snowfall in cold biomes, with Snow & Frost in Cold Biomes on. 0% leaves surfaces clear. |
| **Wind** | On / Off | Off | Leaves, grass, flowers, crops, saplings, sugar cane, vines and lily pads sway in the wind within about 48 blocks of you, harder in rain and thunder; seagrass and kelp sway slowly with the current. The geometry itself moves, so shadows, reflections and light through the leaves move with it. Switching it reloads the world's geometry. In a dense forest it costs about 0.6 ms a frame on an RTX 5070; off, nothing. |
| **Wind Strength** | 0% – 200% | 100% | How far the wind moves leaves and plants while Wind is on. 0% holds them still. |
| **Lightning Flash** | 0% – 200% | 100% | How brightly a lightning flash lights the world in a thunderstorm, from the bolt's direction and with shadows. 0% leaves only the bolt's own glow. Off with the game's *Hide Lightning Flashes* accessibility option. |
| **Wetness** | 0% – 200% | 100% | How strongly wet surfaces darken and shine in rain. 0% leaves them looking dry. |
| **Wet Walls** | 0% – 100% | 80% | How wet walls, tree trunks, mobs and other upright faces open to the rain get, against the ground. Undersides stay dry. |
| **Wet-Up Time** | 10 – 600 s | 150 s | How long steady rain takes to soak the open ground through: it darkens within seconds, then standing water gathers in patches that merge into one film by the end. |
| **Drying Time** | 10 – 600 s | 30 s | How long the ground takes to dry after the rain; the puddles shrink and the last is gone by then. The snow thaws on its own, over about four minutes. |
| **Rain Opacity** | 0% – 100% | 0% | How much of each rain streak shows. Low is thin, nearly clear falling water that catches the light; 100% is the pack's rain texture as an opaque sheet. |
| **Rain Streaks** | 0% – 200% | 100% | How much rain streaks catch the light of the overcast sky over them. 0% leaves the rain invisible. |
| **Snow on Paths & Farmland** | On / Off | Off | Snow settles on dirt paths and farmland as on the ground beside them. Off, they keep none, as in Minecraft. |

## World

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Biome Ambiance** | On / Off | Off | Each biome's own air and water, kept subtle: warm dust over deserts, a green murk over swamps, a cold bright mist over snow, red, teal and ash in the Nether, violet in the End; under water, clear and bright by a beach, dark and close in the deep ocean. Fades from one biome to the next, stays out of overworld caves, and works with or without Volumetric Fog. More under [Biome Ambiance](#biome-ambiance) below. |
| **Realistic Clouds and Water** | On / Off | Off | Volumetric 3D clouds, and fine moving waves on the water, in place of Minecraft's look. The same as Clouds: Volumetric and, under Advanced, Water Surface: Realistic (both in [Sky & Water](sky-fog-water.md)). The quality levels leave it as it is; off, the clouds are those of the level again. |
| **Water Foam & Mist** | On / Off | Off (on in Aether) | Splashes ride the current of flowing water, and spray and mist rise where a waterfall lands in water, with Minecraft's own particles. Still water stays calm. |
| **Heat Haze** | On / Off | Off | The air over lava, fire and lit campfires shimmers and bends what is behind it, up to 48 blocks away. What stands in front stays still. Changing it rebuilds the shaders. |
| **Dust in Sunlight** | On / Off | Off | Needs Volumetric Fog. Fine dust drifts in the sun that falls into caves and dark rooms. Strongest looking towards the light, and only where you stand out of the open sky. About 0.1 ms of the GPU. |
| **Fireflies** | On / Off | Off | On clear nights, small groups of fireflies over the grass and water of forests and swamps, and round firefly bushes anywhere. Each lights what is near it. None with Minecraft's **Particles** at Minimal. |
| **Interactive Water Ripples** | 0% – 200% | 0% (100% in Aether) | Expanding ring trains and wakes from players, boats, mobs, items and projectiles entering or moving through water, plus footsteps and landings in rain puddles within 48 blocks. 0% turns them off. |
| **Seamless Glass** | On / Off | Off | Removes the frame around each glass block and pane: a glass wall reads as one sheet. Off by default, as Bedrock shows each block in its frame. |
| **Biome Ambiance Strength** | 0% – 400% | 100% | How thick each biome's haze is. 100% is the tuned, subtle look; no effect on performance. Needs Biome Ambiance. |
| **Seamless Glass Scope** | Glass blocks and panes · Glass blocks only · Panes only | Glass blocks and panes | Which glass Seamless Glass joins. Needs Seamless Glass. |
| **Portal Transparency** | 0% – 100% | 50% | How much of the pack's see-through share a Nether portal keeps. 100% is as the resource pack draws it, 0% is opaque. |

## Player

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Held Item Light** | On / Off | On | A torch or lantern in either hand lights its surroundings. |
| **Held Light Brightness** | 0% – 400% | 12% | What you hold: its own glow and the light it casts. Needs Held Item Light. |
| **First Person Shadow** | On / Off | On | Draws the player for shadows and reflections in first person. |

## Biome Ambiance

Every biome has an air of its own and every kind of water a look of its own. It is meant to be
felt more than seen: a plain loses under a tenth of the view at ten chunks, and the thickest air
(a pale garden) about a third. The haze belongs to the distance and the horizon; the sky above it
is left alone.

- **Air.** A tint, a thickness and how it takes each colour: desert and badlands dust turns the
  distance warm, snow and ice give a cold bright mist, forests a soft green-grey, swamps and
  mangroves a low murk that stays near the water, peaks nearly clear air. It thickens in rain,
  thins out with height and stays out of caves.
- **Water.** Seen from under it: clear and bright by a beach and in warm oceans, plain in the
  ocean, dark and close in the deep oceans (darker still in the cold ones), murky in swamps. The
  deeper the camera, the darker the water around it, and water under a roof or deep in a cave is
  lit less than water under the open sky.
- **Crossing a border.** The biomes within twenty blocks of the camera are averaged and the result
  eased in over a couple of seconds, so one biome fades into the next and never switches.
- **Bedrock RTX packs.** A converted `.mcpack` brings its own fog and water for each biome. Their
  colours, and which biomes are thick or clear, are taken from the pack; how strong they are is
  brought into the same subtle range.
- **Biomes from mods and data packs.** Nothing to set up: the look is worked out from the biome's
  tags (swamp, desert, snowy, spooky, magical and so on, including the loaders' shared `c:` tags),
  its climate, and its own fog and water colours.

## Nether and End

Biome Ambiance also applies in the Nether and the End, where there is no sky to light a haze:
there it has a colour of its own (red in the wastes, crimson, teal, ash-blue in the soul sand
valley, grey in the basalt deltas, violet in the End) and is kept thin, so it never takes more
than half of what is behind it. Volumetric Fog, on the other
hand, only applies in the Overworld; the Nether and End always use the plain haze, whether it is
turned on or not.
