# Changelog

All notable changes to this project are documented in this file.

## [1.6.0] - 2026-12-31

- Radiante Flux is now the only ray tracer. Radiante PT, the old one, is gone, and with it the Ray Tracer row, the NRD denoiser and the settings that only did something there. If you had chosen it, Radiante opens with Flux and keeps the rest of your settings. The renderer's file is 40 % smaller.
- Shader packs keep working where they use hooks, settings, textures and passes of their own. A pack that changed files of Radiante PT is drawn without those changes, and Shader Packs says so. A pack with a ray tracing pipeline of its own, or that needs `denoiser_signals`, cannot be used any more ([what to change](docs/en/shader-packs.md)).
- See-through Parallax Edges is gone from Performance: only Radiante PT drew it, and with Radiante Flux it did nothing.
- Photo Mode no longer has Denoiser, whose Off took a picture of Radiante PT's paths with nothing cleaned.
- Mirrors reflect each other: in a room of iron or gold, or between two mirrors, a reflection goes on through three more of them, and up to eight with Mirror Reflections, in Quality. They were painted in one flat colour (#106).
- The light of a lamp walled in with solid blocks no longer shows as a faint glow at the foot of the wall beside it (#105).
- Lamp Glow, in Lighting: how bright glowing blocks look in the dark, up to four times as now, with their halo. The light they cast, and the look by day, stay (#96).
- With a LabPBR resource pack, armour trims reflect like what they are made of: gold, iron, copper and netherite as metal, diamond, emerald, amethyst and quartz as polished gems. A pack can bring its own maps, `_s` and `_n` next to the pattern (`textures/trims/entity/humanoid/silence_s.png`) (#100).
- HDR Output also works where the system offers HDR10 and not scRGB, as GNOME on Linux does. The F3 screen says which of the two is in use (#102).
- Radiante downloads nothing. DLSS is always the one that comes with your NVIDIA driver, so the DLSS Version row and the downloads are gone. If you had downloaded DLSS and it no longer shows, update your graphics driver.
- Black sky and entities, flickering, and a world in bright green and blue rubbish on NVIDIA cards whose driver is older than DLSS asks for are gone (#94). DLSS was refused by the driver and Radiante showed a picture nobody had drawn. The game now goes on with another upscaler, says that the driver has to be updated, and does not try again until it is; DLSS is back with your settings after the update. The same goes for DLSS that stops drawing while you play, and when nothing can be built the world is drawn by Minecraft.
- To use a newer DLSS than your driver's, put NVIDIA's files in `radiante/dlss-custom` ([how](docs/en/upscalers.md)). Without them, DLSS needs a driver that brings Ray Reconstruction.
- Automatic Resolution, in Quality: pick a frame rate, and the render resolution goes down where the GPU does not reach it and back up where it does, without the pause a change of mode has. Off by default (#22).
- Snow settles on animals, monsters and players that stand in the snowfall, on their heads and backs, and is shaken off by a run or a blow. Snow on Creatures, in Extras (#73).
- Snow lies on chests and the other blocks Minecraft draws as entities, as on any block (#73).
- Dust in Sunlight, in Extras: fine dust drifts in the shafts of sun in caves and dark rooms. Off by default (#110).
- For shader pack authors: a hook for the shape of the volumetric clouds (`hooks/cloud_shape.glsl`), one for how the wind moves each kind of plant (`hooks/wind.glsl`), and `radiante/v1/material.glsl`, LabPBR and Bedrock RTX materials in one struct (#107).
- Find Packs, in Shader Packs, opens the list of packs for Radiante (#107).
- Heat Haze, in Extras: the air over lava, fire and campfires shimmers and bends what is behind it. Off by default (#109).
- Fireflies, in Extras: at night, small groups over the grass and water of forests and swamps, and round firefly bushes, each lighting what is near it. Off by default (#108).
- Frame generation works with HDR Output, in scRGB and in HDR10. Turning one on turned the other off (#27).
- The DLSS frame generation in NVIDIA's driver (310.2.1 in 621.47) is too old to be used, so FSR's takes its place, at the same 2x. For DLSS's, put NVIDIA's files in `radiante/dlss-custom`. A frame generation that fails several times in a row gives way to the other by itself.
- XeSS shows once you put Intel's `libxess.dll` in the `radiante` folder yourself ([how](docs/en/upscalers.md)).
- The `/radiante` chat commands are gone. What they did is in Radiante's settings, in Debug, which shows while Advanced is on: the debug views, checking and reloading the shader pack in use, the showcase, the gallery of every block and the biome tour.
- The showcase, the block gallery and the biome tour open from the title screen, each in a creative world of its own that Radiante makes the first time. They no longer build in, or move you through, a world of yours. Inside, Debug takes you to a room or a biome, and Build It Again puts the gallery back as it was.
- The showcase no longer drops items or leaves pieces out: every block has what it holds on to, all rooms are built however short the render distance, and the waterfall stays in its pool. In the gallery of every block each one stands on what it needs (flowers on grass, wall torches on a wall, doors with both halves), so leaves no longer wither and ice no longer melts over its neighbours. Light Blocks has nine more lights.
- The jar no longer has the tools Radiante is tested with by scripts.
- On Android, saving a picture in Photo Mode no longer makes the phone run out of memory and close the game: it is traced at the screen's full resolution only where there is room for it.
- On Android, where a phone's graphics driver closes the game while it prepares ray tracing, Radiante no longer closes it at every start: after two it leaves ray tracing off, says so, and offers to try again.
- On Android, Radiante's shaders work out addresses in memory in a way the driver of the Galaxy S23 Ultra (Adreno 740) draws right.

## [1.5.0] - 2026-12-30

- A quality level looks the same on a phone as on a computer: fog, clouds, reflections, textures and light are set alike. Medium kept the Volumetric Fog on Android and turned it off on a computer. Only the render distance and the size the picture is drawn at stay lower on a phone. To get it, choose your level again.
- The picture is the same on Windows, Linux and Android. Radiante read the sky, the sunlight and the ripples of water from Minecraft Bedrock where it was installed, which only happens on Windows; everyone else had a greener dusk and flat water. It has its own now, in the mod, and reads nothing of Bedrock's. The Bedrock Water Caustics setting, which needed those files, is gone: Radiante's own caustics are drawn everywhere.
- The upscaler's mode, the clouds and the volumetric fog no longer show a second time under Advanced, where they could be set to something else. FSR Sharpness is not offered with GSR 2, which has no use for it.
- You can paint your own sky: put a picture named `sky.png` in `radiante/atmosphere/`. A shader pack can bring one too ([how](docs/en/atmosphere.md)).
- With Atmosphere on Java, the night of a new moon is dark blue and no longer black.
- The Ultra quality level keeps Minecraft's clouds. Volumetric clouds and realistic waves are an extra of their own now, Realistic Clouds and Water in Extras, off by default, and no quality level turns it on or off. If you had Ultra, its volumetric clouds stay until you choose a level again.
- The glow of water fades smoothly where less of the sky reaches it: at the bottom of a pit, under the edge of a roof. It went down in steps, a block each.
- With Radiante Flux, volumetric clouds no longer flicker, the small ones near the horizon above all, and they are smoother and cost a little less. What they looked like in the frame before was thrown away every time. The bright line they drew along the horizon is gone, and the pale band there in rain.
- On Android the renderer loads in launchers that keep the game in shared storage (Zalith Launcher, FoldCraft Launcher), where it said `renderer not loaded`: Android only loads code from a launcher's own folder, and Radiante now puts its library there.
- On Android the picture holds together while you turn and walk. Leaves, earth and stone turned into a grid of dots as the view moved, and what you walked past went soft.
- On Android, turning and walking look even at 30 frames a second: each frame stands on the screen for as long as the last. Three of ten stood for half as long, or half as long again.
- On Android the game no longer stays at ten frames a second after you left it and came back, where the launcher does not say that it is back, and a short want of memory while a world loads no longer leaves the picture small for the rest of the game. When memory does run out, the picture gives up less of its sharpness at first.
- On Android the ray tracing shaders compile on phones whose driver lacks an instruction for addresses in memory (seen on an Adreno 740, Galaxy S23 Ultra), where it said `the pipeline could not be built`: Radiante writes it in another way there.
- Loading resource packs again, changing dimension or going from world to world no longer leaves memory behind: some 15 to 35 MB each time.
- With ray tracing off, or in the menus, memory no longer grows for as long as the game is open. With a resource pack or a server of large animated textures it could reach tens of gigabytes. Animated textures are no longer copied for the ray tracer while it is off either.
- The GPU times on the F3 screen say which ray tracer draws, once, and then what each step does: `Radiante GPU: 2.54 ms · Flux (camera 0.18, sun 0.11, ...)`. Radiante Flux's shaders moved from `world/phone/` to `world/flux/`: a shader pack that brought files of that folder (not hooks) has to rename them.
- The sky a server's or any other resource pack draws with its shaders shows with ray tracing on: overhead, in water, metal and glass, and in the light and the fog of the place. Nothing has to be set up. A pack can say in a small file where its light comes from ([docs/dev/pack-sky.md](docs/dev/pack-sky.md)), and Resource Pack Skies, in Sky & Water, turns it off.
- Radiante Flux is the ray tracer of a new install, with DLSS Ray Reconstruction on NVIDIA cards that have it. Radiante PT is deprecated: it can still be chosen in Ray Tracer, where its name says so, and new features are made for Flux. Settings you have saved stay as they are, and an install from before Flux keeps Radiante PT.
- With Radiante Flux and no Ray Reconstruction, rooms and caves have their shade in the corners again, and light from a window is as bright as it should be: cleaning the noise threw part of it away.
- With Radiante Flux and no Ray Reconstruction, edges inside houses no longer show dotted white lines, and corners no longer glow with daylight from behind the wall.
- The arrows beside a setting stay in place while you click through its values, in the settings and in Photo Mode. They moved with the length of the text.
- On Linux with an NVIDIA card the game no longer closes at start-up, right after `Enabling optional FeatureSet`. NVIDIA's DLSS library needs more stack than Java gives the game on Linux; it is now called with enough. Until you update, the Java argument `-Xss4M` does the same.
- Items a server's resource pack animates in the player's hands with its shader (guns that are aimed, fired and reloaded) move with ray tracing on; they were still. The pack says how in a small file ([docs/dev/baked-items.md](docs/dev/baked-items.md)).
- A server can tilt the camera to a side, for a kart on a wall: with a plugin message, or with the angle its pack's shader reads from the fog, as far as upside down ([docs/dev/camera-roll.md](docs/dev/camera-roll.md)).
- With Radiante Flux and Distant Horizons, the far terrain no longer shows through the chunks round you, nor flickers in whole sections as you move: strips and squares over the sea, above all.
- Rain can be seen at night, and snowflakes are no longer black specks there (#97).
- Armour with both a trim and an enchantment, and an enchanted shield with a banner on it, no longer stand in a dark box: the armour glints, as with ray tracing off (#99).
- Radiante no longer runs together with Sodium, nor with Iris, which needs it: a notice says so when the game opens, ray tracing stays off and the game goes on with Sodium. With ray tracing on, Sodium gave no more FPS standing still and a fifth fewer while flying, and blocks placed or broken did not show (#93). Remove Sodium to use Radiante.
- With HDR on, the sun, lava and lamps are up to 1.8 times as bright, and raising HDR Peak Brightness adds more to them. At the defaults the sun stayed at a third of the peak; it is at half of it now, and lamps come near it (#104).
- HDR Calibration has new pictures, with the light the game really shows and not highlights made up from a screenshot. The sun on the last page stands at the peak you set, so that a peak higher than your display goes is seen, and each page says what to look for (#72).
- With HDR on, an open inventory or menu no longer shows rings round the sun behind it, nor patches on snow.
- HDR Output works from Apply on, without a restart, and follows Windows: with HDR turned off there, or the window moved to a display without it, the game goes back to its ordinary colours by itself (#71).
- With Radiante Flux, lava buried in the rock no longer lights the edges of dark rooms and caves (#98), nor your hand when it reaches into a wall (#7).
- With Radiante Flux, the drops of a splash of water are clear. They were solid and dark blue (#101).
- With Radiante Flux and a Bedrock pack, ice and stained glass are as deep in colour as the pack paints them. They came out pale.
- With Distant Horizons on a server that does not have it, the far terrain is drawn in full detail. It stayed in its coarsest blocks, or did not show (#87).
- With Radiante Flux, a half-clear part of what you hold (the glass of a dial, a flask) shows the rest of the item behind it. It showed the world, as if the item were hollow.
- With Radiante Flux, the sides of falling and running water no longer shine white or yellow in the shade: they took the sun's light from behind with whatever stood in its way.
- With Radiante Flux, water under a roof, in the mouth of a cave or between walls is clear again. It glowed turquoise, in a step a block, under a pale veil.
- With Radiante Flux, water near you no longer fills with light and dark blotches while you hold a torch or a lantern.
- With Radiante Flux, the light of what you hold casts soft shadows, as with Radiante PT. Grass and fences round you had shadows with cut-out edges.

## [1.4.0] - 2026-12-27

- A second ray tracer to choose from, experimental: Radiante Flux. It draws many more frames a second than Radiante PT with nearly the same look, cleans its own light and works with DLSS, FSR, XeSS or no upscaler; DLSS Ray Reconstruction is an option with it. Ray Tracer, in Quality, switches between the two where the graphics card runs both, and Radiante PT stays the default. The quality levels set it too, and with Advanced on it has four settings of its own. What it does not have yet is said on each setting ([what each one is for](docs/en/settings/quality-and-upscaling.md#the-ray-tracers)).
- A shader pack that changes files only Radiante PT has is drawn by Radiante PT, even with Radiante Flux chosen, and the Shader Packs screen says so. Shader packs can also decide which lights the player's own body stops in first person, with either ray tracer ([guide](docs/en/shader-packs.md#hooks)).
- Under water you see further and in colour. Water Murkiness is 15% where it was 100%, and lowering it now also lets daylight reach the bottom and takes away the water's own glow, which used to grow as the water cleared. Settings you have saved stay as they are.
- With Radiante Flux, the texture on top of water takes its light smoothly: a shadow across it showed as squares, a block each.
- Where no chunks are loaded, or nothing is built, the sky is drawn. The last picture used to stay on screen.
- The game waits up to half a minute for a graphics card another program keeps busy. Minecraft closed after six seconds.
- Presets and shared settings codes carry the ray tracer they were made with; those from before mean Radiante PT.
- DLSS works without downloading anything on NVIDIA drivers that bring it: Ray Reconstruction is there from the first start, and the download is only offered where the driver has none. DLSS Version, under the Upscaler, goes over to NVIDIA's newest, which is downloaded and adds more frame generation and DLSS without Ray Reconstruction; whoever had downloaded DLSS stays on that one.
- On NVIDIA cards the game's window opens seconds sooner: Radiante remembers what NVIDIA's DLSS library answered at the last start instead of holding the game while it is asked again.
- DLSS without Ray Reconstruction is only offered where it can run. With the driver's DLSS alone it could be chosen, although the driver does not bring it.
- Water Checkerboard (it was Glass/Water Checkerboard) no longer covers the water in dark dots: the half of the picture each pixel leaves out is taken from the pixels beside it. Its description now says that glass does not change with it.
- With NRD (FSR, XeSS and Native), turning the camera no longer brings walls in shadow into view full of blotches, and dim rooms are calmer standing still. Thin shadows stay as sharp as they were.
- With NRD, mirrors and polished metal show a clean picture with sharp edges: what they reflect is cleaned as the surface it is, as was done for water and windows.
- A shader pack used for the first time keeps what you had changed (Light Bounces, Carved Surfaces and the like) instead of putting it back to the defaults. Settings the pack gives a look of its own stay the pack's.
- Photo Mode no longer fills with noise as you move its controls. The view stays clean while the camera, the zoom or the tilt move, with the blur coming in once you stand still, and changing the lens or the time of day fades over from the picture there was.
- Photo Mode has a new screen: one panel with tabs (Camera, Scene, Frame, Quality) instead of two full ones, looks, scenes and frames picked with one click, only the controls that do something, and a bar with Save, how long is left and Cancel. While you drag a slider the rest hides, and clicking the picture shows where it focused.
- Photos are saved at the screen's full resolution by default, traced at every pixel, while framing stays at the game's speed (Resolution, in the Quality tab). Without enough video memory they are saved as before.
- Photo Mode freezes the whole world, on a server too, where mobs, players and particles used to move on and smear the picture; water, lava and fire stand still as well. Press F to let the world go on while you frame and again to stop it at the right moment. On a server only you see it stop: your character stays there, Photo Mode says so as it opens, and taking damage closes it.
- Experimental: Radiante runs on Android phones that trace rays in hardware, through a launcher that plays this Minecraft on the phone's own Vulkan driver. They get a frame made for them that keeps to the look of a computer's, upscaled with Snapdragon GSR 2, and start with light settings that aim at 30 FPS or more; the heavier ones can all be turned on by hand. Tried on one phone, a Galaxy Z Fold 7 ([what it needs and what is left out](docs/en/getting-started.md#android-experimental)).
- Radiante's menus work with a finger, on a phone and on a computer with a touch screen: drag to scroll, and a setting changes when you let go of it, not when you touch it. Touch-Friendly Menu, in Other, makes rows and arrows larger; it is on by default on phones.
- Applying a setting in a world keeps the picture's brightness, where the exposure used to start over each time.
- One grass block in sixteen no longer shows a bright, speckled green on its south and east sides: there its two layers fell into one plane, and the untinted one came through.

## [1.3.0] - 2026-12-25

- The settings are simpler. Without Advanced only what does something is shown: a setting that needs another one appears once that one is on. What most players look for is at the top, and the fine tuning (Exposure, Local Tone Mapping, Chunk Building) moved to Advanced.
- Changing a setting is easier. Values picked from a list have an arrow on each side; a setting away from its default shows an arrow that puts it back (or press Delete) and says what the default is; what is not applied yet is marked, and Apply counts it. A click on a slider's name no longer sends it to its lowest value.
- The settings search finds advanced settings without turning Advanced on, looks through the descriptions too, and ignores accents.
- A new section, Extras, has what Radiante adds to the world beyond ray tracing: wet ground, puddles, snow and frost, wind, lightning's flash, biome ambiance, water foam and ripples, seamless glass and the light of what you hold. Water is with the sky.
- Shader Packs and Presets are laid out anew: a list with pictures, and everything about the picked one beside it with its buttons. A shader pack's `.zip` can be dropped on the screen, and the pack in use has a button to its settings.
- A shader pack can have a card and a page of its own: authors with what each did, credits, licence, buttons for its website, Discord, source or any other link, which Radiante it is made for, and an `about.md` in Markdown with pictures, in each language ([guide](docs/en/shader-packs.md#your-packs-card-and-page)). All of it is optional, and a link asks before it opens.
- A preset names the settings it would change before you apply it, says which shader pack it was made with, can be overwritten with the look you have now, and is named as you save it. One saved in an older version is known as the look in use again.
- DLSS and XeSS are used as soon as they are downloaded, without starting the game again, and can be installed and deleted in a world. Where a graphics driver only starts XeSS together with the game, Radiante says so and asks when to close it.
- The download window can be read over any background, shows the speed and the time left, and has a Cancel button that leaves nothing behind. A download that stops halfway installs nothing.
- Clearer names: Pipeline is Upscaler (DLSS, XeSS, FSR, Native), Quality is Quality Level, and Optimize GPU is Automatic Setup, now a row in Quality. Installing an upscaler is offered right under the selector.
- With a large GUI scale nothing in the settings overlaps any more: the last sections ran out of the sidebar under Optimize GPU, and Delete DLSS lay over Undo. A setting's description opens under it instead of over its value, and the panel with descriptions shows on 1080p screens at GUI scale 3.
- What is seen through in part is no longer full of noise: the plate behind names and holograms, the half-clear textures servers give their objects (rings, signs, menus, effects), smoke and other soft particles, and the cracks of a block being broken. Each pixel of them showed the surface in one frame and what is behind it in the next; they are now laid over what is behind by their opacity, the same in every frame, and so are their shadows. Objects show the faces turned to you, as in Minecraft: a sign's back no longer thickens its front.
- With volumetric clouds, smoke and anything else half clear that moves across the sky no longer draws a faint trail behind it, and the clouds show through windows, signs and smoke, where they were missing.
- The sky seen through glass, ice or a window is the sky, with its clouds and its colour. Near the ground, where the air is thickest, it turned into a white sheet: it was taken for land thousands of blocks away and buried in that much fog. The glass held in the hand did the same.
- Reflections and what is seen through water leave nothing of the sky out: the clouds (Vanilla and Volumetric), the glow round the sun, the stars and a shader pack's night sky show in water, in windows, in mirrors and behind a waterfall, however many surfaces the view goes through on the way. The land there is seen as far as everywhere else, where it could end 384 blocks away.
- A shader pack that moves where reflections start without asking for the image that takes (`material_state` with a depth of 4) no longer makes Radiante write outside of it.
- The glowing parts of an object's model light what is around them: the headlights of a vehicle a server builds, a crystal on a hat. What counts is what the model or its texture says (an element's `light_emission`, or the emission of a pack's `_s` map); it was seen and lit next to nothing. A flat, bright one, like a headlight, throws a beam ahead of it.
- With DLSS Ray Reconstruction, the edges of torches, lamps and glowing parts of objects no longer jump from frame to frame. They were taken for fire, whose last pictures are thrown away.
- The lights of mobs and objects flicker less, most of all with ReSTIR on: what was gathered of them was lost for all whenever one came or went.
- Texts servers place with full brightness, and objects placed with it in the inventory's pose (`gui`), are shown in their own colours, by day and in the dark, and light nothing. Menus and holograms were dim in dark places.
- Clear days are clearer: the pale veil the light shafts lay over what is near is two fifths thinner again, and the beams through windows and leaves are fainter with it. Light Shafts at about 170% is what it was; a value changed by hand stays.
- Without DLSS Ray Reconstruction (AMD and Intel cards, and the FSR, XeSS and plain DLSS pipelines), water is clear: what it reflects and what lies under it are cleaned of noise apart, each as the surface it shows. The floor of a pool had lost its texture, and floor and reflections smeared together as you moved.
- There too, what windows and glass reflect is clean: it stood on them as sparks of light.
- There too, the light of a lamp that was taken away or went out leaves with it, as it already did with Ray Reconstruction. It faded from the ground and walls over a second.
- With FSR and XeSS, the edges of blocks, mobs and hands stay smooth as you move. Neither was ever given the distance of what it shows, so what lies in front of what was a guess, and the edges came out in steps.
- There too, light stays where it falls: the glow round lava, the shade under a ledge and the light of one wall on the next are close to what Ray Reconstruction shows. The denoiser blurred over a distance meant for a full screen, while the light is traced at a part of it.
- Choosing a shader pack there no longer leaves the picture blurred until the next change of settings or restart: the pack was not told which denoiser it was drawn with.
- For authors of shader packs: the variables of a pack's script reach each pass with the value they have at that run. Every pass read what the last one of the frame before had, so a pass repeated by `while` did the same thing each time.
- For authors of shader packs: a pack can bring a denoiser of its own; a new example, own-denoiser, does ([guide](docs/en/shader-packs.md#a-denoiser-of-your-own)). With Ray Reconstruction on, DLSS denoises in its place and the rest of the pack works the same; the Shader Packs screen says so.
- Volumetric Light costs the GPU about 0.1 ms less a frame.

## [1.2.3] - 2026-12-23

- Characters a server draws with its resource pack alone show with ray tracing: emotes, or a player sitting in a kart. They are built out of stretched player heads that the pack's shader puts in place, which the ray tracer does not run, so they were invisible. A pack says how it builds them in a small file ([docs/dev/raised-parts.md](docs/dev/raised-parts.md)); packs based on stable_player_display need none.
- Objects and blocks servers place as display entities (karts, crystals, statues) are lit by the world like everything else. With the full brightness most servers give them they always glowed a little, flat in the sun and like lamps in the shade. Texts still glow a little in the dark, to be read.
- What a model marks to glow (`light_emission` on an element: headlights, crystals on a hat) glows on objects, held or placed as displays; it was ignored.
- The End's flash no longer makes the picture shimmer and fill with noise while it lasts. It was taken for the time being set on every frame, which threw away what DLSS, FSR, XeSS and the denoiser keep from one frame to the next, so edges and reflections trembled until it ended.
- With DLSS Ray Reconstruction, the light of a lamp that was taken away or went out no longer stays on the ground and walls round it for a second or more after the lamp is gone.
- With DLSS Ray Reconstruction, particles no longer draw a smear behind them, and a block that was just broken no longer leaves its outline where it stood for a moment.
- Fabric, Minecraft 26.4: connected textures from Continuity (and resource packs made for them, such as Patrix) show with ray tracing on. Radiante could not find the block atlas and drew every such block plain.
- With ReSTIR Bounced Light on, spots of glare no longer flare up on walls and grass and darken the whole picture with them. It showed most in dim light and with resource packs that have normal maps.
- Sunlit days are a little softer: bright sand, snow and grass no longer sit just under white, and rooms, caves and nights are as bright as they were. The pale veil the light shafts lay over what is near is a third thinner; Light Shafts at 150% is what it was.
- Going from the dark into the light, or back, the picture adapts gently, as an eye does, a little quicker towards the light than towards the dark. Part of it followed the frame rate, and at a high one the picture jumped.
- Mobs and players on fire are no longer burnt to a pale glow. Their flames look like the fire of a block, and light the ground and what is near.
- Fire is sharp with DLSS Ray Reconstruction: its last pictures no longer show through as a pale pink mesh.
- The red of a mob that is hurt is as strong as in Minecraft. It turned the whole mob orange, with glowing eyes.
- Motion Blur, Depth of Field and shader packs that grade the finished picture no longer blur all of it. With an upscaler on, the picture went through them at the lower resolution it is traced at: a third of the screen's width and height in Ultra Performance.
- End crystals look like crystals: only the core with its runes glows, and it casts a violet light through the frames turning round it. The whole crystal shone, its bedrock foot too, burnt to white in the dark of the End.
- Light Style is Balanced by default, an even picture; it was Cinematic. Settings still at the old default move to it once; a look changed by hand stays.
- FSR, XeSS and frame generation are given the right distance of what they show. It had the wrong sign, so to them the whole world was as near as it gets; the frame generators were also told the camera looked backwards.

## [1.2.2] - 2026-12-22

- Compiling the shaders on a first start takes a fraction of the memory and time: on one PC (RTX 5070) the game peaked at 6.9 GB instead of 78 GB, about what it takes in a world, and was done in 56 seconds instead of 5 minutes. The graphics driver was handed the largest shader ten times over and compiled every copy, and that shader held several copies of its own of the same steps. With 16 GB of RAM, Windows could run out of memory and close the game ("There is insufficient memory for the Java Runtime Environment to continue").
- Ray tracing costs the GPU less, and looks the same: the world pass took 6 to 27% less time in nine test scenes at 1080p, most on walls with paintings and on carved stone.
- Changing a setting while the first start's shaders still compile no longer freezes the game until they are done, minutes later. What was changed meanwhile takes effect once the compile ends, and the game goes on until then.
- For Minecraft 26.3 and 26.2 this is the first release since 1.2.0, so it also brings the water, lava, light block, cave, HDR and performance work listed under 1.2.1.

## [1.2.1] - 2026-12-20

- Built for Minecraft 26.4.1 (Fabric API 0.170.0, NeoForge 26.4.1.3-beta, Forge 68.0.1). The Fabric build loads on 26.4 and 26.4.1; the NeoForge and Forge builds need 26.4.1 and those loaders.

- Distant Horizons 3.4.1, the newest, works with Radiante: its far terrain is traced, lit and reflected as with 3.3.2. Every class, method and field of Distant Horizons that Radiante uses is there alike in 3.3.2, 3.4.0 and 3.4.1, so any of them works.

- HDR Output looks like the game in SDR, with brighter highlights on top: shadows were up to ten times darker and colours stronger, as the picture was read back with a 2.2 gamma where Windows and the tone mapper use the sRGB curve. At a lower output resolution the shadows are no longer crushed and grainy, and a bright colour pales towards white as it nears the display's peak, as it does in SDR, instead of keeping its full colour. The HDR page says how to match Paper White to Windows' SDR content brightness.

- Caves feel lit by what grows and shines in them. Glow lichen gives a soft aqua light of its own, a dim half-light in a cave of it that is enough to make out the way, and shows a little brighter; it lit almost nothing before, and a cave of it stayed black. Redstone ore at rest gives the stone round it a faint red and its glow shows, where it was a few red specks; touched, it still flares up. And glow lichen and glow berry vines no longer glow brighter far off: from a distance every texel of them glowed like their brightest specks, so a patch of lichen across a cave shone a flat pale grey, and lit the cave as brightly.

- Light blocks look lit from inside and cast their own colour: glowstone shows gold specks on amber, shroomlight and a lit redstone lamp keep their pattern, and froglights and the sea lantern their tint, where at night they went a flat pale salmon or near white, like lit plastic, and by day glowstone was a brown block. The glow the camera sees is held under a ceiling as lava's is, is a little more coloured, and takes far less of the sun and sky on top of it; by day it shows brighter. The light they cast is a little more coloured too, where vanilla's pale textures lit a room a washed-out olive or tan: glowstone lights it amber and shroomlight orange.

- Swimming costs less: under water, the light that crosses the water on its way to a surface takes the sky over the water round the camera instead of tracing a ray to the sky of its own. Looking down at a lake's floor the world pass is about 1.4 ms (9%) shorter, and the picture is the same.

- Lava looks molten up close: its crust is a full orange red and its hot swirls yellow, as in Bedrock RTX, where it showed a dark crimson with pale orange specks, darker than the ground it lit. It is shown brighter, with its hottest texels yellower, and in the Nether a little less so, where its tone mapping already took it nearer white. The light lava casts is unchanged.

- Lava lights the ground round it: the edge of a pool and the floor beside a lava lake glow orange, as in vanilla and Bedrock RTX, instead of a glowing pool in a dark field. Lava lies a ninth of a block below the blocks round it and lit only from its own surface, which looks straight up; each block of it now casts its light from just over its surface. Rooms and caves lit by lava keep their brightness, and lava's own surface is no longer lit by the light over it, which had flattened its hot spots into one red. It costs no more: a lava lake in a cave went from 5.9 to 5.5 ms for the world pass (one light a block, where its surface was up to 32).

- Water costs far less to look at: the world pass of a 1080p frame with DLSS Performance (RTX 5070) went from 13.9 to 7.3 ms looking down at the sea, from 8.6 to 4.8 ms looking out over it, from 8.8 to 5.8 ms over the sea in rain, from 10.7 to 7.9 ms for a pool in a room at night and from 15.4 to 11.6 ms for a pool before a wall with a waterfall (54 to 87 fps and 78 to 113 fps for the two sea views). The camera's own view of water is split into a reflection and a refraction, and the surface was also lit as a third path whose light was then thrown away; only the water texture's layer is kept from it now, with its shadow rays traced once the hit shader is done. And water seen in the reflection of a glossy wall, which carries a few hundredths of the pixel, is no longer shaded as if the camera looked at it. The pictures are the same.

- Water takes the vanilla colour of its own biome: a swamp's pool is grey-green and a warm ocean turquoise wherever the camera stands, and a pool across two biomes shows both. It used to take the colour of the biome the camera was in. Under water the colour is still the camera's biome's.

- DLSS Ray Reconstruction runs its second model (preset F, DLSS 4.5) in every mode: in motion it keeps textures sharper than the model it used (E), for about 0.25 ms more a frame at 1080p Performance on an RTX 5070 (1.87 against 1.62 ms for the DLSS pass). DLAA already ran it, as NGX's default.

- The NRD pipelines' denoiser, NRD, is 4.18.0 (it was 4.17.3).

- The DLSS SDK is 310.9.16 (it was 310.9.1); the game offers the DLSS update once, as the frame generation library changed. The radiance cache, SHaRC, is 1.8.3 (it was 1.6.5), which fixes a read past the end of its table and makes its update pass about 0.25 ms shorter. SHaRC 1.7 removed the filter that held back bright samples: the light bounced from the sun is no longer clipped, and open views come out a little brighter (about 8% in the average brightness of the test field, 2% in a torch-lit room).

- Faster: at 1920x1080 without an upscaler on an RTX 5070, the GPU time of a frame in a torch-lit room went from 43.6 to 27.9 ms (23 to 36 fps), over land from 34.4 to 29.4 ms and in a field from 29.9 to 24.7 ms. Shadow rays that meet only opaque surfaces are traced inline as ray queries, without the call of a ray trace from the hit shader, which cost more than the rays themselves; one that meets glass, water or a cloud is traced as before. And with Cache Deep Bounces, a surface the light reaches past its first bounce takes the radiance cache's light before it is shaded instead of after: its direct light, shadow rays and next bounce were worked out and then mostly answered by the cache anyway, so the third surface of a path cost as much as the first two. The shadow rays give the same picture as before; reading the cache first changes the light that comes from the third bounce on a little (a few tenths of a level in the average brightness, below what the eye picks out in the test views).
- Faster again with Cache Deep Bounces: a surface that takes its light from the radiance cache is answered before any of its textures is read, unless it is water, glass, rain, a see-through sheet or a polished metal. About 1.5 to 2.5 ms less per frame in the torch-lit room and over the sea with Vanilla RTX (1920x1080, RTX 5070), with the same picture. The cache now files every surface under the face's own direction rather than the bumps of a pack's normal map, so with such a pack the cached light is shared across a face instead of split among its bumps, and fewer of its lookups come back empty; in the test view with a 128x pack the picture came out about 1% darker.

- NVIDIA Reflex is now Off, On or On + Boost, as NVIDIA asks games to offer it. On used to boost the GPU's clocks too, at more power and heat for little gain while the GPU is the one holding the frame back, as it is with ray tracing; settings saved with Reflex on keep On + Boost. Turning Reflex off in a world also turns it off on the swapchain now: before, the swapchain was left in low latency mode with Boost on until the next start. Optimize for my GPU picks On.

- Reflex marks each frame's phases in their real order now: the simulation used to be marked ended after the present and the render submission before the final submit, which threw off the driver's estimate of when to start the next frame. The markers go out with Reflex off too, as NVIDIA asks, and the F3 screen shows the driver's own PC latency (from the frame's start to the GPU's end of it). Measured that way in a torch-lit room at 1080p DLAA on an RTX 5070 (about 36 fps, GPU-bound): Off 52.6 and 56.0 ms, On 32.6 and 30.1 ms, On + Boost 32.5 and 33.1 ms, at the same frame rate. In a light view at about 280 fps: Off 6.8 and 7.0 ms, On 5.3 and 5.3 ms, On + Boost 5.1 and 5.0 ms, with Reflex costing about 3% of the frame rate there.

- With frame generation on, the F3 screen's first line shows the frames on screen next to Minecraft's count of the rendered ones (`35 fps (71 on screen, frame generation 2x)`), instead of a separate line further down. Reflex's line shows the time to the rendered frame's present there, timed by the renderer: the rendered frame goes out on frame generation's own thread, where the driver's PC latency cannot follow it and read hundreds of milliseconds. Measured with Reflex Off / On / On + Boost in the torch room: 46 / 37 / 41 ms at 2x (about 68 fps on screen from 34 rendered), 57 / 52 / 54 ms at 4x (about 125 from 32).

- One Bounce + Cache is removed. It traced a single bounce and took the rest of the light from the radiance cache, as Bedrock RTX does, but with Cache Deep Bounces on (the default) it no longer saved anything outdoors: the extra bounce it gave water and glass made it slower than Light Bounces at 2 (the world pass of a 1080p frame 26 ms against 18 over land), and it left uncached spots dark for a moment. Light Bounces is the setting for that trade now. Its tooltip and page no longer say more than 4 bounces costs a lot: with Cache Deep Bounces on, 8 and 16 cost the same as 4 (47.0, 47.1 and 47.3 ms a frame in a torch-lit room at 1080p without an upscaler).

- Carved Surfaces no longer breaks the light of torches, lanterns and the held light into bright specks and lines along block edges with the rest of the face dark: their shadow rays started below the face the surface was carved into and hit its back (#78).

- Carved Surfaces works on every face of stairs and top slabs: the side faces of a stair's upper step and the sides and back of a top slab were taken for a layer drawn over another face (as the grass block's side overlay) and stayed flat (#79).

- Lava looks molten: its bright texels glow hot yellow and orange over a darker red crust. Every texel glowed as brightly as the next, so a sheet of it was one flat red at night, in caves and in the Nether, and by day its bright texels showed as pale, whitish patches.

- Rain costs far less to look at: over the sea in rain a frame took 16.8 ms looking out over the water and 19.1 ms looking down at it, and now takes 11.2 ms and 11.6 ms (RTX 5070); in a forest 10.9 ms became 10.3 ms. Every pixel with a streak of rain or a snowflake in it traced the whole world twice more, once to reach the streak and again past it; the camera's view now looks for the weather with a ray that only sees the weather, over the same stretch. The rain and the snow look as they did.

- Horse armor shows on the horse's body: the armor's body is exactly the size of the horse's (Minecraft inflates both by the same amount), and level with it the horse showed through, so only the armor's legs and head were there. Every model drawn over an entity's earlier ones is now lifted a hair off them, as only a second pass of the same model was before.

- A placed light block lights its surroundings with Bedrock materials off too: its light was only added with them on, and with them off the block lit nothing, though the same block held in the hand did.

- Carved Depth (Performance, advanced): how deep Carved Surfaces carves textures with height maps, from flat to twice the usual depth, for packs whose height maps look too deep or too shallow (#83).

- The first start no longer leaves the game "Not Responding" for minutes. With no shader cache yet, the GPU driver takes about four minutes (on an RTX 5070) to compile the ray tracing pipelines, and the game stood still for all of it: many players closed it by force. The compile now runs on a thread of its own, below the game's priority: within a few seconds the world opens drawn by Minecraft, with a popup counting the time, and ray tracing comes on by itself when the compile is done. The same goes for a new GPU or driver, and for any setting that compiles shaders. A cache file cut short or damaged (a crash while it was written) is compiled again instead of read.

- Entering a world while the pipeline was being built kept the loading screen up for its whole 30 second timeout: the chunks loaded in the frame that waited for the build were never passed to Minecraft's own view of the world.

- Java PBR (LabPBR) packs keep the roughness they author: their smoothness was squared twice on its way to the reflection, so metals and polished stone came out as mirrors (a smoothness of 0.84 gave a GGX alpha of 0.001 where LabPBR means 0.025). Bedrock packs look as before; a pack converted by an earlier version is converted again (#76).

- RTX 20 and 30 series cards no longer ask NVIDIA's NGX for DLSS frame generation when the device is made: they cannot run it, and on Linux with an RTX 3090 the question itself crashed the game at start (#75). `RADIANTE_NO_DLSS_FG` skips it on any card.

- HDR settings follow what is running: with HDR Output on and the display in SDR, frame generation runs and its rows are offered again (they hid on the option alone); HDR Debug View shows only while HDR runs; while HDR runs frame generation no longer holds on to the world frame's images; and peak brightness and paper white load in the sliders' own ranges (200 to 4000, 80 to 400 nits). Those two sliders apply on Apply, as the HDR page now says (#71).

- Putting a torch (or any held light) away no longer flickers in first person. The light went off the moment the slot changed, while Minecraft still drew the torch for a few frames as it lowered out of view: its stick turned black, its flame floated as a speckled square and a speck of orange stayed where the flame had been. The light now follows the item drawn in the hand, and goes down with it as the hand lowers (a swap, the dip after a swing).

- Glow lichen no longer turns into a flat, bright square a short way off. Vanilla RTX gives it a strong glow under the holes of its texture (37 of 255, against 9 on the lichen); never seen up close, it showed in the smaller copies of the texture used at a distance, which now leave the holes dark. Those copies also take the mean glow of every four texels instead of the brightest, so blocks that glow in a few specks keep the same glow from afar.

- Fire, soul fire and campfire flames glow hotter at the base and fade towards the tips, instead of glowing alike all over like a box of light. They light what is around them as before. By day, flames (fire, torches, lanterns, candles, campfires) are shown by their own glow rather than lit by the sun like paper: they keep their colour instead of washing out white.

- Iris 1.12.4 runs its shader packs on Vulkan, on the same device as the tracer, and with an Iris pack on the two drew over each other: a washed-out sky without terrain, at under half the frame rate. While Iris has a pack in use, ray tracing now waits and Iris draws its pack, with a notice; ray tracing returns when the Iris pack is turned off. Iris with no pack on, and Sodium, change nothing.

- After the GPU crashes (a lost device) in two sessions in a row, the next starts in safe mode: a fresh install's pipeline and built-in pack, without frame generation, with a notice. Left alone it saves nothing and the player's settings return at the next start; settings applied in that session end it and are saved, which is how a setting that crashes gets changed. A session that closes normally or plays about ten minutes clears the count. Before, a setting that crashed the GPU at once crashed every start, before the settings could be reached.

- Mods that change how an entity is drawn from Minecraft's entity submission now work under the tracer: the entities are collected inside that submission, and what mods add at its start or end is traced as well. Skin Deep's player turned into a block or a swarm of blocks showed as the ordinary player, both the model and, in first person, its shadow. Blocks other mods draw this way no longer come out half as bright as the same block in the terrain: the shading Minecraft multiplies into their colour is left out, as the tracer shades them itself.

- Changing the shader pack (or a setting that compiles shaders) outside a world no longer leaves the compile to the first frame of the next world, where the game stood still for it, minutes the first time a pack is used, with nothing on screen to say why. It goes through the same wait screen as in a world, with its progress in the window title, and the world opens with the pipeline built. The wait screen's text says the first time can take several minutes.

- Downloading or updating DLSS or XeSS no longer offers Continue in the background: the window stays until the download ends and the game then asks for the restart it needs. Escape does nothing meanwhile; a failed download shows its error and a Back button.

- Rain gathers on the ground as the snow does, in Minecraft's pixels: drops of a pixel or a few come down evenly over all the open ground at once, as the snow's first flakes, then puddles a few blocks across with ragged pixel edges grow among them and join into one sheet of water in a minute and a half or so of rain (it took about two and a half); after the rain the sheet breaks up into puddles that shrink to their last pixels, all of it gone within half a minute: Drying Time is 30 s by default (it was 180 s) and goes down to 10 s. The snow thaws on its own four minutes, as before, whatever the Drying Time. The puddles were ten blocks across and came late: the look of a wet street in a photograph. Grass and earth hold only the largest puddles. Aether, with Pixel Weather off, keeps the smooth patches.

- Minecraft 26.2 is Fabric only: its Forge and NeoForge jars never started (the loading screen of both keeps the game window for OpenGL, where Vulkan cannot start), so they are no longer built. On 26.3 and 26.4 all three loaders work. Each version's Forge jar now also asks for its own Forge, not 26.3's.

- Minecraft 26.4: built for the release (it was built for the snapshots), on Fabric, NeoForge and Forge (67.0.0). 26.4 is the version Radiante is developed on from here.

- Snow on the riser of a stair, between its two steps: the band along its top edge from the snow on the upper step, and a drift against its foot from the snow on the lower step, both with their ragged pixel edge, under a roof as in the open. Under a roof or an overhang the riser had none, though the snow blown in lay on both steps.

- Rain and snow over the picture flicker less: each streak and flake is read over the pixel's footprint instead of at one texel (far off, a streak thinner than a pixel came and went from frame to frame), and laid where it was traced, the camera's jitter undone.

- The top rail of fences and the top of fence gates take the snow too: at the height of a dirt path's top (15/16 of a block) they were taken for one and kept bare.

- Settings that compile shaders when changed carry a small blue hourglass after their name, and their description says so: those compiled into the shaders rather than applied live, read from the shader pack (so a pack's own settings on its page are marked the same way). Most settings apply at once and carry none.

- The first start no longer compiles shaders, nor the first start after an update: Radiante PT comes with its shaders already compiled for its default settings (on NVIDIA with and without opacity micromaps, and for the NRD pipelines of AMD and Intel), about 3 MB in the jar. On an RTX 5070 the step went from 14 seconds to under a tenth of one. A setting that is compiled in, changed from its default, still compiles the shaders it touches, as does another shader pack. The shader cache names its files the same on every computer now; the files of earlier versions no longer match and are trimmed away in time.

- Snow on fences, walls and panes: the top of every one open to the sky takes the snow, however high it stands (a post on a post, the beam of a frame, a wall on a wall, the rails of a fence), with the band of snow along the top edge of its sides and its ragged pixel edge; the lower rail of a fence, under the upper one, stays bare. Only a fence or a wall standing right on the ground took any, and none on its sides. A torch or a lantern no longer melts the snow off the fence it hangs from or stands by, as its light still does off the ground round it; fire, lava and a lit campfire or furnace still melt it.

- Radiante PT's water stays as Minecraft's: Interactive Water Ripples (the rings and wakes of players, mobs, boats and items, and the rings under feet in puddles) start at 0%, and Water Foam & Mist (the splashes carried by the current, the spray where a waterfall lands) starts off. Aether turns both on, for its realistic water. Water Foam & Mist is now a setting of the shader pack, so a pack can turn it on; both are still in Sky & Water for whoever wants them with Radiante PT. Rain rings, the surface's own waves and everything else about water are as they were.

- Rain and snow no longer leave trails, smear, stand still in the air or fade out under the denoiser and the upscaler (DLSS Ray Reconstruction, NRD, FSR, XeSS), in the open or through a window: what the camera sees of them is laid over the picture after those, in the tone mapping, as games draw their particles, so each frame shows the weather as it is in that frame and the denoiser has only the still world to settle. Particles and lava seen through glass and water are taken from each frame by DLSS Ray Reconstruction too.

- Shader packs, for the effects that had none:
  - `hooks/glass_frost.glsl` (`hookGlassFrost`): how far the frost on windows has grown, so a pack can grow it at other times or not at all; `radianteIsGlassFrost(surfaceFlags)` tells a frost pixel in `hookSurface`, for its colour.
  - `hooks/footprints.glsl` (`hookFootprints`): the footprints in sand, mud and snow as Radiante PT is about to lay them, to deepen, soften or replace them.
  - `hooks/falling_weather.glsl` (`hookFallingWeather`): the light a falling streak of rain or a snowflake adds and what it lets through.
  - `hookChangesEveryFrame()`, for `hookSurface`: a pack's surface that changes from frame to frame (a flicker, a shimmer) is taken from each frame by DLSS Ray Reconstruction instead of blended away.
  - Each is a feature (`glass_frost`, `footprints`, `falling_weather`, `changes_every_frame`), and every pack's shaders now get `RADIANTE_FEATURE_<NAME>` for each feature the Radiante they run on has: code behind `#ifdef` uses a feature where it is there and the pack still runs where it is not. A feature listed with a `?` in `requires.features` no longer refuses the pack.
  - `radiantePaneTopOpen` and `radiantePaneBottomOpen` are false for anything that is not a pane.
  - Radiante PT without a pack compiles to the same shaders as before the three hooks (checked byte for byte).
- Neon Dusk: Neon Weather (`Atmosphere`, live), rain that glows pink and cyan as it falls, snowflakes in both, and a faint cyan to the frost on windows.
- Aether: Night Frost, the frost on windows also grows on clear nights where it is cold enough to snow and goes with the morning; Footprint Depth, deeper prints in sand, mud and snow, that hold water a while after rain.

- Rain and snow are seen through glass and glass panes as through an open window: the view looks for the weather on its first two stretches only (so a pixel shows two streaks at most), and the two faces of a window used both up, so behind glass it looked as if it had stopped raining or snowing. The faces of glass no longer count, and a view through glass shaded as its own branch meets the weather too.

- The firefly bush's fireflies glow: a firefly gives itself block light and no sky light, and a particle had to have both at full to glow, so they were dark specks in the night.

- Lava seen through glass keeps its steady glow: past the first surface of the view it was shown by another rule, a different brightness along the edge of whatever stood in front.

- Frost on windows: where it snows, glass and glass panes grow a ragged rim of frost in from their edges, whole pixels up to three deep. Each block of glass has its own rim; with Seamless Glass only the outer edges of the joined sheet take it (the ones against a wall, a frame or the open air), so a big window is frosted round its border and clear in the middle. The frost creeps in a pixel at a time while it snows and goes back the way it came once it stops, and stays thinner near a light (a torch, a furnace, a campfire), none forming in its full glow. Part of Snow & Frost in Cold Biomes.

- Photo Mode's logo is the lantern on nothing (no box behind it) with the name in the game's own font, bold, as the settings' side panel writes it.

- Footprints in sand and mud: every foot that comes down on sand, red sand, mud, clay, soul sand or soul soil (the player's and the mobs') leaves the square of its leg pressed into the ground, a shade darker, its rim less so. The ground settles back a pixel at a time over a few minutes, sooner where rain falls on it. They are left whether or not Snow & Frost is on.

- Photo Mode: Logo, Radiante's logo and name in a corner of the photo (top or bottom, left or right), off unless chosen: shown on screen where it will be and drawn into the saved PNG; the EXR keeps the bare picture.

- Water costs far less to draw, most of all waterfalls, wet floors and views from under water: the world pass of a 4K frame went from 41 to 23 ms in front of falling water, 33 to 15 ms over a floor under a sheet of water, 19 to 12 ms along a waterfall, 15 to 10 ms under water and 20 to 17 ms over a pool; scenes without water gained too (14 to 11.5 ms in the showcase), with the picture unchanged. A glossy bounce off a rough surface was taken for part of what the camera sees whatever the roughness, so the light gathered off every wet floor and wall was shaded as a view, every light sampled in full, bounce after bounce; only a mirror-like bounce (roughness under 0.3) carries the view on now. Behind water and in its reflection, what is seen gets one ray of gathered light; light on its way to a surface goes through water's faces without stopping at them (keeping the colour it takes in the water); and shadow rays skip the sides of water before reading its texture.

- Photo Mode: the scene (Scene, Time of Day, Weather) is the photo's own and works on servers: only this client sees it, nothing is sent or changed in the world (it was set with /time and /weather, in singleplayer only, and stayed after the photo), and it ends with Photo Mode; World's Own goes back. Holding a mouse button to look round holds the cursor in place, as the game does while playing, where it ran to the window's edge and the turn stopped. The panels are in named groups (Framing, Scene, Render and Save on the left with the progress; Look, Lens and Focus on the right), and a button that steps through choices steps back with the right button.

- Before / After: while a shader pack's picture is taken the message names the pack and then the one coming back, where it said ray tracing was off.

- Before / After: each side's label opens a menu to choose what it shows, the left Radiante off or a shader pack to take the picture with (put on, pictured and taken off again), the right the live picture's pack; the hands are no longer in either picture; the divider is a thin line with a small grip, without the arrows and knob that hid the middle of the view; its buttons, and the one that opens it in the settings, are small icons named in their tooltips.

- High resolution packs: leaves (and other cut-out textures) no longer turn dark and mirror-like, black from afar. Minecraft puts a texture with a single partly transparent texel in the translucent layer, and a pack of 128 or 512 pixels a block smooths its leaves' edges that way; the tracer shaded them as clear glass. A texture solid or clear but for its edges is traced as the cut-out it is; stained glass, ice and the like stay translucent.

- Fixed the game crashing (VK_ERROR_DEVICE_LOST) when ray tracing was turned back on, which Before / After does each time it opens to take its Radiante Off picture, more often in a world with many lights. The table of each section's lights was made anew whenever the sections were (turning ray tracing on or off, rejoining, changing the render distance) and first written only when the next frame after it began, so the frame in between read memory the old table had just freed, with the addresses of light buffers that were gone. Every copy is now written before any frame reads it.

- Settings, Image: Light Style, Exposure, Saturation, Local Tone Mapping, Brightness, Contrast and Shadow Depth show on the picture behind the screen as they move, before Apply; Undo puts them back.

- Block Emission rows read **Pack colour** while untouched, with no swatch: the light keeps its pack's colour, and the white "1.00 / 1.00 / 1.00" read as a white light. A tinted one reads its multipliers (×1.00 ×0.50 ×0.50), a black one No light; the description is in plain words.

- Rain and snow stay off upward faces inside a block with more of it above (a chair's seat, a shelf under a table top, from mods too): the map of the ground knows only a block's height, and every upward face of the top block took the weather as its top. A short ray up tells.

- Photo Mode: Scene, ten ready-made times and weathers (Sunrise to Stormy Night), and Look, seven ready-made camera settings (Natural, Landscape, Portrait, Macro, Cinematic, Night, Dramatic) setting the lens, depth of field and exposure together.

- The lang test checks every language file in the folder (a language added later included), and that every key the code names in full is in English.

- Block Emission settings: one row per light block, its textures under one colour, where each texture had a row of its own (a crafter took eleven, a command block four, a lit furnace front one more), named by its face. Each row shows the block as the inventory and the creative menu draw it (no icon before a world is loaded, when there are no items to draw yet), and the editor shows it too with a preview of the pool of light it casts, its colour and brightness following the sliders. Textures no block owns are named by their item (the glow item frame) or in plain words instead of their texture path.

- New default look, Cinematic: a little darker, crisper and deeper in its shadows, with little lifting of the dark parts, so caves and rooms stay dark round their lights and a bright patch is not evened out with the rest. Light Style now sets five sliders: Exposure, Local Tone Mapping and three new ones in Tone & Exposure, Brightness (after the tone curve, where it shows; Exposure goes in before it, and the curve took most of it back), Contrast and Shadow Depth. Balanced keeps the look of before. Settings saved by an earlier version keep their values: pick Cinematic to have the new look.

- The Nether is darker and more dramatic: the eye held lower (0.28 of the meter, from 0.35) and the dark parts lifted far less there, so the lava stands out of a deep red cavern instead of the whole Nether being one bright red; lava shows its texture (its brightest texels no longer pinned at white, in every dimension), and looking away from it the eye opens to the rock.

- Light Style, in Image: Bright, Balanced (the default) or Cinematic, setting Exposure and Local Tone Mapping at once. Bright is for play, with caves and rooms easy to read; Cinematic is a stop darker with little lifting of the dark parts, so caves stay dark round their lights and looking at lava darkens the picture until you look away.

- Weather skies: rain, a thunderstorm and snow each have a sky and a light of their own, where all three shared one flat grey that the land took too. Rain: a slate blue, lighter towards the horizon, a cool light and a picture a little darker than a clear day's. A thunderstorm: near indigo overhead over a pale horizon, and a picture about half as bright as the rain's (the eye, which brings any light to the same picture, is held under it in each weather). Snow: a bright, pale blue-white, a little brighter than a clear day. All of them carry a brighter patch where the sun or the moon stands behind the cloud (a soft side to the light, without hard shadows), a muted warm band along the horizon at dawn and dusk, and a blue cast by night. The sky the camera sees is darker than the light it gives, as a sheet of cloud is, so it reads as a sky instead of a white card.

- Rain and snow under cover stop at walls: the damp blown in, the specks of water, the drifted snow and the rime came in from any open column within two blocks, through an outside wall as through a doorway, so the floor along the inside of a house's walls and in its corners was damp or frosted. A short ray over the floor now tells a wall from an opening.

- Snow on plants: grass, tall grass and ferns catch a dusting of snow on their tips, whole texels of their own texture, as the ground round them whitens; flowers, crops, saplings and berry bushes keep their colours. A snowy field kept its grass a summer green.

- Settings menu, reordered: each section opens with the few settings most players want, then groups under headings that fold (Upscaling, Clouds, Fog, Rain, Snow...). Without Advanced a group shows only its everyday settings and every section fits on one screen; Advanced adds the tuning ones under the same heading. Sky & Water became Sky & Fog and Water & Weather; the water, rain and portal settings left Performance for the sections they belong to, and glass has a group in Other. No setting was removed, and the search still finds them all.

- Snow under a roof: a block put down or taken away under a roof built a moment ago starts bare too (the roof's own recent change no longer comes first).

- Lights set down light the world again. Since the settings file holds only what differs from the defaults, a setting never changed was never handed to the renderer, whose own copy starts unset: the block lights were not collected at all, so no torch, lantern, lamp or glowing block lit anything (only its own glow showed), houses were dark inside by day and by night, and the eye sat at its widest. The light held in the hand needs no list and went on working, which is why it lit so much more than the same light set down. Settings the file leaves out are now loaded at their defaults.

- Snow under roofs and fences: the snow falls past fences, walls, fence gates and panes onto the block they stand on, which takes it on its top and the band along its sides (the rim of a well with its posts, a wall topped with a fence); before, the fence was taken for the top of its column and the block under it stayed bare. A block under a roof or an overhang with open air over it carries the band on the side facing the open, where the snow blown in under the roof lies along its top, and one swapped for another there starts bare and gathers that snow again instead of keeping the old block's.

- Snow: a block broken and put back at once (a stair swapped for another) comes out bare, as any block put down does. The map of the ground read only how high each column was, so a top replaced between two of its reads kept the old block's snow; it now hears of every block that changes on a column's top.

- Snow and rain at the edge of a biome: one line that follows the biome's own edge, wandering a little and frayed a pixel or two either way as the melt round a campfire is, instead of a strip several blocks wide of scattered specks in block-sized steps.

- Snow: a block put down comes out bare at once. For the moment before the snow's map of the ground read it, it was taken for the open top of the ground under it and showed that ground's snow, gone again a second later. The band along the sides of a block that is gathering its snow comes in pixel by pixel with the flakes on its top, where it stayed away until the top was nearly white, so a stair put down lately had a speckled top over bare sides.

- Rain and snow at night: the overcast sky gives a faint light of its own, about half what a clear night gives the ground (scaled by Night Brightness). It went to nothing before, so on a rainy or snowy night only the lamps lit anything and the eye, open as far as it goes, still showed the ground a few blocks from a lantern black; a lantern held lit all round and made the night look a different place from one with nothing in the hand.

- Snow at the edge of a rainy biome: each pixel takes the snow or the rain, never both or neither, and the change runs over about four blocks instead of eight, so the strip where the two met (wet ground under specks of snow, rain running down walls under their snow) is gone.

- Snow keeps to whole pixels at the rim of the melt round a lantern, a torch or a fire, of the rime round it and of the edges under roofs: they were measured at the point rather than at its pixel, so a pixel on the rim was cut in two along the curve, like a little triangle.

- Snow on stairs: the riser between the two steps carries the band along its top as the other sides do, and no longer flickers or goes missing (it lay on the edge between its own column and the next, and was read as either from one frame to the next).

- Lights: a torch, lantern or other light set down lights the room as the same light held does. In first person the player's own model, which is there for the sun's shadow, stopped the shadow rays of the lights round the player, so a torch at the feet lit a room about a thirtieth of the held one; block lights now leave that model out in first person, as the held light always did.

- Local Tone Mapping brings down only what would go past white once exposed, instead of everything brighter than the picture's mean: at night or in a storm a room lit by torches stood stops above the mean and was darkened as if it were the sky through a window.

- Snow: dirt paths and farmland keep none under a roof either (told by their height, not only where they are the top of their column), and the band of snow along the sides of a stair runs along its step half a block up as well as along its top, as on a slab, without crossing the side where the upper step goes on up.

- Snow settles evenly everywhere at once, in flakes of one, two and three pixels that fill the blanket in within about a minute, instead of growing in patches a few blocks across that spread and joined up the way puddles gather in the rain; it thins the same way after the storm. The floor of a pool or river holds no snow: it showed the snow that lay there before the water came. Where water or lava drains away the ground starts bare and the snow settles on it again the same even way; a block put down or taken away keeps its own way.

- Snow ends in a ragged pixel edge everywhere, as round a campfire: slabs, stairs and trapdoors take the whole blanket (they took less, and the snow stopped at their edge), and bright lights (glowstone, froglights, sea lanterns, any block light over 11, as Minecraft melts snow by) melt a ring round them like a torch, where the snow stopped dead at the light's edge. The sides of a block the snow lies on carry a band of it a few pixels deep along their top edge with a ragged lower edge, like the snowy grass block, instead of a pale film of rime over the whole wall.

- A torch, lantern, campfire, lava bucket or bright light held while standing still for two seconds melts a round of snow out from your feet, growing to what the block would melt set down; walk on and the round stays, filling back in from its rim as the snow falls, like a footprint. A trapdoor swung open shakes its snow off in falling clumps, and whichever face it turns up starts bare. A block put down starts bare and gathers its snow as the ground did when it began to snow, instead of coming out under as much snow as the ground round it.

- Dirt paths and farmland keep no snow, as in Minecraft, unless Snow on Paths & Farmland is on. Mobs, players, chests and everything else drawn as an entity keep none either: the snow of the column under them sat on their heads and backs (a proper version is on the roadmap, #73). The band of snow on block sides is measured from the face's own top edge, so a slab's sides carry it half a block up, and its lower edge goes straight where a screen pixel covers more than a pixel of the texture, which made its steps flicker in the distance; each pixel of it stays snow or no snow. Rain stands in puddles on slabs and stair steps too, and wets the ground in drops of one, two and three pixels, as the snow settles.

- Shader packs: `hooks/weather_surface.glsl` (`hookWeatherSurface`) gets how wet, how much standing water, rime and snow Radiante PT is about to lay on every surface, in any weather, to change them, put them in other places and conditions, or replace them with the pack's own.

- Local Tone Mapping (`Image`, 40% by default): the bright and the dark parts of one picture are brought closer together, so the sky or the sunlit ground seen from a cave or through a window is no longer white and the sun keeps its shape at dusk, while every block keeps its pixels. The brightness around each pixel comes from an edge-aware filter at an eighth of the picture's size, so a bright opening casts no halo on the wall around it. Highlights are brought down further than shadows are lifted (`local_tone_mapping_shadows`, 0.5), which keeps caves and the night dark.

- Cloud Thickness (`Sky & Water`, 25% – 400%): how tall the Vanilla clouds are against Minecraft's 4 blocks, from thin sheets to towering blocks of cloud, still in Minecraft's cells.

- A resource pack's animated LabPBR maps (`_s`, `_n` stacked in frames, as lava, fire, magma or the portal have them) follow the texture's animation frame by frame, instead of keeping their first frame while the colour moved on.

- Water Foam & Mist (`Sky & Water`, on by default): splashes ride the current of flowing water, and spray and mist rise where a waterfall lands in water, with Minecraft's own particles. Still water stays calm.

- A resource pack's LabPBR maps for particles (`_s`, `_n` next to a particle texture) are read, as they are for items and block entities.

- Mobs out of view near you (within 20 blocks, up to 48 a frame) stay in the scene: the one behind you casts its shadow into view and shows in water, glass and mirrors, instead of appearing only once you turn round.

- Fabric: blocks whose models draw themselves through Fabric's rendering API (connected textures from Continuity, models other mods make at run time) are built through it, tinted and lit as Minecraft builds them, instead of coming out plain or missing. Vanilla's models keep the quicker vanilla way.

- `options.properties` keeps only the settings you changed, so a default improved in a later release reaches you unless you set that one yourself.

- The Java runtime's native crash file (`hs_err_pid*.log`) carries the launcher's command line, sign-in token included; Radiante blanks the token in those files on the next start, before one is attached to a bug report.

- The invisible light block of map makers lights the world: a white light at its middle, as strong as a torch's at its level. It lit nothing before, having no faces to glow.

- Candles light from each wick without a Bedrock pack, warm and as strong as their light level, instead of only through the few glowing texels of their flames.

- A torch, candle or campfire held in the hand goes out while your head is under water; a lantern, glowstone or a redstone torch keeps shining.

- Toggle Held Item Light: a new key binding, unbound by default, switches the light of what you hold on and off.

- Background Frame Rate (`Other`, 15 by default): while Minecraft is on screen but another window has the focus, the game draws at most that many frames a second, so the graphics card rests instead of path tracing at full load. Off removes the cap.

- Footprints in snow: players and mobs leave prints where their feet come down in the walk animation, the square of the leg itself (four pixels across for a player's or a cow's, two for a chicken's or a wolf's): one foot at a time on two legs, the diagonal pair on four. Landing from a jump or a fall brings every foot down at once, side by side, and a slime prints the square of its whole body; things that fly, swim or have no legs leave none. The prints clear the snow that settles on the ground down to what is under it, and pack a snow block's own snow a little greyer. Falling snow fills them back in a pixel at a time, from the rim in, over about 45 seconds of snowfall; out of it they stay, settling away over 20 minutes. Feet still wet from the water tread the snow into grey slush for the first steps, and feet coming off the snow carry clumps of it onto the next floor, a house's, for a few steps, which melt into small wet spots that dry within half a minute; wet feet leave water on a floor the same way. Off with Snow & Frost in Cold Biomes.

- Puddles ring under each foot that comes down, from the same steps as the snow's prints: two rings for a jump landing on both feet, four for a four-legged animal, instead of one ring every block or so under the middle of the body.

- Radiante PT draws the weather's marks in Minecraft's pixels only: puddles, rain rings, ripples and wakes, wet surfaces, snow, frost and footprints are always in sixteenths of a block, and the Pixel Rain setting is gone. The smooth, round, more realistic shapes moved to Aether, as its Pixel Weather setting (off there by default).

- Water ripples and wakes are drawn in pixels: they are looked up per sixteenth of a block and lean in steps, rings of a few pixels like the rain's, instead of smooth realistic waves, and they no longer make a pack's rougher water glassy where they run.

- Snow: rime frost settles as a soft film in broad patches instead of white and dark specks texel by texel, and the grass overlay on a grass block's sides whitens into the snowy grass fringe as the snow builds instead of taking the frost.

- Photo Mode has a Cinematic panel: Frame cuts the photo to 16:9, 2.39:1, 1.85:1, 4:3, 1:1 or 9:16 (bars on screen, the saved PNG and EXR cut the same), composition Guides (thirds, golden ratio, centre, diagonals), Lens steps through 14 to 135 mm full-frame lenses and the Field of View shows its focal length, and in singleplayer Time of Day and Weather change the scene, the world running on for a moment so the sky and the rain follow.

- Before / After: clicks work on 26.3 and 26.4, whose left mouse button is numbered 1 (the divider could only be moved with the wheel, and no button answered). Before is now always the game without Radiante, taken as the comparison opens (Radiante Off / On and Set Before are gone), and the right side is named by its shader pack; a Pack button changes that pack, to see any pack against vanilla. While the picture is taken the screen stays covered, where the halves showed swapped for two seconds. A Before / After key binding (Controls, unbound by default) opens the comparison from the game.

- Turning ray tracing back on with frame generation on lost the device and closed the game (the toggle key, Before / After's Radiante Off / On). Frame generation now pauses while ray tracing is off, since the game's own picture has none of the motion it works from, and comes back with it.

- Photo Mode has a Denoiser switch, on by default: the game's denoiser cleans each frame and Photo Mode averages them, clean in a few dozen samples, where averaging the raw paths (Off, the reference picture) still showed the noise at 256. Photo Mode now opens from its own key binding in Controls, unbound by default, instead of from the settings screen.

- Before / After: a larger divider with a drawn knob that slides to 50%, the arrow keys and the mouse wheel, Home / End for the edges, Space held to see Before on the whole screen, and Radiante Off / On, which takes Before with ray tracing off to compare the game without Radiante and with it.

- Entity Model Features (EMF), Entity Texture Features (ETF), custom `ModelPart` animation mods (Fresh Animations, Fresh Animations Player Extension, Punchy) and OptiFine/CEM `_e.png` (`emissive.properties`) emissive textures: entity, block-entity and first-person hand models now defer vertex evaluation until all `RenderLayer` submissions finish and replay through a genuine `ModelFeatureRenderer` pipeline with a zero-overhead runtime `ETFVertexConsumer` bridge so custom JEM parts, `EMFBipedPose` player armor synchronization, per-part texture overrides and ETF blinking/random/emissive overlays trace properly without breaking shared-BLAS rigid instancing on vanilla models; resource packs shipping `_e.png` entity, equipment or item emissive maps also light the scene directly when ETF is not installed.

- Before / After split-screen preview (`Before / After` in the settings screen's top bar while in a ray-traced world): captures the un-blurred world frame on demand when entering `Before / After` or pressing `Set Before` (never during ordinary settings visits) and compares that "Before" reference on the left of a draggable vertical divider (mouse drag or Left/Right arrow keys, `50%` reset and `Set Before` re-baseline; `Ctrl` + `Before / After` re-baselines directly from the settings list) against the live traced "After" world on the right without losing the baseline if the camera moves, with the HUD hidden and `Esc` returning to the settings screen.

- Interactive Water Ripples (`Sky & Water`, 100% by default): players, boats, mobs, items and projectiles entering, bobbing on or moving across water surfaces and rain puddles within 48 blocks emit radial dispersive wave packets that superpose into concentric splash rings and V-shaped wakes across all water surface modes and standing rain puddles, applying live without rebuilding the pipeline.

- Adaptive Light Grid (`Lighting`, on by default): learns per two-block world cell which nearby block and entity lights actually deliver unoccluded light there (NEE-AT) and samples them from an unbiased defensive mixture with uniform exploration, cutting wasted occluded shadow rays and crawling grain in rooms and caves with dozens of lights while keeping sharp shadows and zero extra frame cost.

- Articulated mobs and players reuse shared per-`ModelPart` bottom-level acceleration structures across every entity of the same kind and pose each limb with a 3×4 top-level instance transform instead of rewriting, uploading and rebuilding all entity vertices every frame (cutting CPU entity preparation from 2.74 ms to 0.60 ms and GPU acceleration-structure preparation from 0.55 ms to 0.33 ms in a 100-mob pen).

- Snow & Frost in Cold Biomes (`Sky & Water`): open surfaces in snowy biomes progressively gather rime frost and fresh snow patches (in 1/16th-block pixels with Pixel Rain on, or smooth drifts with it off), fray under roof eaves and across biome borders, melt in ragged rings around torches, lanterns, candles, campfires, furnaces and lava, and sublimate slowly after snowfall stops.

- Changing render distance, rejoining a world, adjusting chunk build batch settings or toggling block-light collection no longer stalls the Vulkan queues on the render thread: in-flight chunk batches retire asynchronously once their own fences signal, each scheduler owns its command pool, and Distant Horizons LOD builder threads and split margin scale with CPU core count and horizontal flight speed.

- Optimize GPU button in the settings sidebar: runs a short hardware GPU timestamp probe in the world (or estimates from GPU model, resolution and VRAM budget in the menus), normalizes for the active settings' load so repeated runs do not oscillate, and stages the optimal upscaler pipeline, quality tier, render distance, texture detail, NVIDIA Reflex and automatic chunk building.

- Photo Mode (`F9` or the Photo Mode button in the settings screen): pauses the scene on an unupscaled, denoiser-bypassed Monte Carlo reference pipeline with progressive 32-bit float accumulation, a camera-traced physical thin-lens model (aperture radius, click-to-focus focal plane, circular or polygonal iris blades and blade rotation), free-fly camera, field of view, camera roll, live exposure adjustment without discarding converged samples, and atomic PNG and 16-bit float linear HDR OpenEXR (`.exr`) export.

- Depth of Field Auto-Focus, Seamless Glass Scope, Water Light Depth, Albedo Gamma, Indirect Cloud Reflection Max Roughness, the six physical atmosphere parameters (with the transmittance lookup table re-baked automatically) and the ray tracing module's jitter and SHaRC debug settings now apply live without rebuilding the pipeline.

- Dynamic entities, their acceleration structures and their lights reuse a ring of persistent GPU buffers instead of allocating and retiring new ones every frame, and glowing entities light the frame they appear or are enabled in instead of a frame later.

- HDR Output now keeps the chosen tone mapping curve, grade, bloom and the Nether's lava hue shoulder instead of replacing them with PBR Neutral, and keeps HDR highlights through Stars, Motion Blur, Depth of Field and a shader pack's post grade instead of falling back to SDR on the pixels they touch.

- High resolution resource packs: a new Texture Detail setting (Performance) sets how much of a pack's detail the ray tracer keeps, Automatic by default. Its copies of the textures took over a gigabyte of video memory with a 128 px pack, and once the card ran out every frame slowed down: 31 ms of GPU time against 4.4 with vanilla textures on a 12 GB card shared with other programs. Automatic keeps up to 128 px a block and halves the detail only when the copies would take more than a fifth of the video memory left to the game, which the renderer now asks the driver for; a 128 px pack halved costs what vanilla textures do. Menus and held items keep full detail. Leaves and grass of 128 px packs keep their opacity micromaps (they went to the slow any-hit shader past 64 px).

- Bedrock RTX packs: the bevels of a height map no longer reflect into the block itself; every plate of an iron block and the frame of a gold block were ringed in black lines seen straight on. Steep normal maps (Vanilla RTX Opus) the same.

- PBR packs: the coarser levels of the normal and specular maps the ray tracer reads away from the camera are averaged (normals by direction, roughness, the brightest glow) instead of taking one texel of four, so fine normal maps no longer glitter at a distance.

- Bedrock RTX packs now give their materials to piston heads, bells and the block-breaking cracks.

- A block put down in the rain comes out as wet as the ground round it, where its top showed dry and soaked in as a hole dug does. Only ground a block taken away lays bare starts dry.

- Wet walls: the runs of water spread over the wall's height and, as the rain goes on, the longest reach the ground. A block put against a wall in the rain leaves the wall above it as wet as it was (the whole strip over it went dry), and the wall it covers dries over a minute. A wall coming into view, turning a corner, shows wet at once: the wetness counted as light for the denoiser, which built it up over several frames.

- Wet walls run with water from the top of the wall down across its blocks, instead of each block showing the same short runs from its own top. A block taken away in the rain leaves a dry patch whose edges the wet ground round it creeps into raggedly until it is gone, not a clean dry square; ground covered by a block put down in the rain dries over a minute instead of at once.

- Redstone ore glows faintly at rest and flares up when touched: lit, it looks brighter and casts a red light on the ground round it, as vanilla's light level 9 does. Both states glowed and cast alike before, and the light came out nearly white from the white hearts of its glowing texels.

- Rain's edges fray like a drying patch instead of stopping at a straight line: under the edge of a roof or a canopy the blown-in rain wets the ground in a ragged fringe of wet pixels and the standing water creeps in a little the same way, and across a biome's edge the wet ground frays out into the dry.

- Water in the rain keeps the storm's grey. Its glow was lit by the clear blue sky above the clouds while everything else took the overcast, and with the eye opened for the dark it shone an electric blue.

- DLSS Ray Reconstruction takes each frame's rain as it is: the streaks fall past a still background, whose motion the pixel carried, so with the camera still the rain was drawn as long straight lines.

- Rain: the dry ground round a campfire, furnace or other hot block has a ragged edge that frays into the wet, in pixels with Pixel Rain, instead of a rounded square, and a campfire lit in the rain dries it a step at a time over about 45 seconds instead of at once. Grass and earth take the rain into the soil: a little darker, never the slick grey of wet stone.

## [1.2.0] - 2026-11-13

- The denoiser settings shown with FSR and XeSS (Settings > Performance > Denoiser) work. They were twenty-four of REBLUR's, a denoiser that has not run since RELAX replaced it, so none of them changed anything. They are now three of RELAX's, applied without a rebuild: History Frames (how long the light is averaged over, 30), Spatial Passes (how far the spatial filter reaches, 5; fewer is sharper and noisier) and Anti Firefly (on). Their defaults are RELAX's own, which a comparison at 2 to 6 passes and 8 to 60 frames did not beat.

- DLSS Ray Reconstruction is told where to trust the current frame over its history (its bias mask): translucent particles such as campfire smoke, and lava's flowing surface. Their motion vectors do not follow how they move or change. Seen in a pan past a campfire, the smoke stays more solid and in place; its edges show a little more grain.

- Sharper with every upscaler, and steadier. The camera's sub-pixel jitter, which DLSS, FSR and XeSS build the picture's detail out of, took only 16 horizontal positions in a pixel where it should take 72 (a slip in the sequence cut its horizontal half short). It now covers the pixel evenly over a cycle of 128 frames. Measured on a textured floor, RTX 5070 at 1080p: DLSS Quality's edges 58 % stronger, and at Ultra Performance the picture moves a quarter less from frame to frame with the camera still.

- DLSS starts over after a teleport, a respawn or a change of dimension (a jump of more than 8 blocks in a frame), instead of smearing the last place over the new one for a moment.

- Light From Glowing Pixels does what it says with the default settings. It changed the cells a light block casts from only on the path used without Bedrock's glow; with it (the default) every block kept four cells a side whatever the option said, which is why nobody could see a difference. Finer cells, each shrunk to the texels that glow in it, on both paths now; the light a block casts in all is the same. The difference is small by design: where the light starts on the block, seen within a block or two of it.

- Shader packs, more for those who write them:
  - Textures by name. A texture that leaves its binding out of `configs.json` gets one of the pack's own, and the shader names it by a define (`RADIANTE_TEXTURE_<NAME>`, with `RADIANTE_PACK_SET_RAY_TRACING` or `RADIANTE_PACK_SET_POST` for the set), so a pack holds no number a later Radiante could take. Numbers written by hand work as before.
  - The player's state: `radianteHealth()`, `radianteHurt()` (the flash of a hit), `radianteFood()`, `radianteAir()`, `radianteSpeed()`, `radianteSprinting()` and `radianteOnGround()` in `common/pack_world.glsl`.
  - A `vec3` setting shows in the pack's settings as three sliders, one a channel; it had no row at all.
  - `radianteIsSplash()` in `radiante/v1/surface.glsl`: a drop of a splash of water. `radianteIsRain()` stays true for rain and snow sheets only.
  - `"requires": {"features": [...]}` is checked: a pack names what it uses that came after the first release with shader packs (`noise`, `clock`, `player_state`, `named_resources`, `shadow_softness`, `colour_settings`), and a Radiante that lacks one shows the pack in the list as needing it, by name, instead of failing to compile it when chosen. The same names hold on every Minecraft version's build.

- Aether: Vitals, on those values (a red pulse from the edges when hit; with under a third of the health left the colour drains and the corners close in; running out of air the edges close in dark blue, pulsing), Rush (at a sprint the edges of the picture streak outwards a little), the film grade's Shadow Tone and Highlight Tone as colours to set, and its noise image declared by name.

- Shader packs, for those who write them:
  - `radiante/v1/noise.glsl`, a public header of noise and colour helpers (hashes, value and fractal noise, Worley cells in two and three dimensions, a per-pixel, per-frame hash for dither and grain, luminance, saturation, sRGB to linear and back), so a pack need not carry its own.
  - `radianteTime()` and `radianteFrame()` in `common/pack_world.glsl`: a clock in seconds that runs on through the days (the day's fraction starts over every twenty minutes, and every pack that animated by it had to hide that) and the frame count.
  - `api_version: 1` is accepted: the `radiante/v1` headers ship, and a pack that said it used them was refused as made for a newer Radiante.
  - A script that runs a pass its stage does not have is refused when the pack is loaded, with the names it does have, instead of failing while the first frame is drawn. Two resources on one binding number say where a pack's own go (64 to 119).
  - `hookShadowSoftness()` is optional: `hooks/ray_origins.glsl` gained it after its two offsets, which made it a function every pack's file had to have. A file that has it says so with `#define RADIANTE_HOOK_SHADOW_SOFTNESS 1`; one without keeps Radiante PT's soft shadows. A pack that already had the function needs that line added for it to count. From now on a function added to an existing hook file is announced this way.
  - `check_example_packs.py` finds bindings that clash with Radiante PT's or lie outside a pack's range, which compiling alone never showed.

- The Aether example pack is 1.1: an aurora over snowy biomes at night (upright sheets of green fading to violet, with rays, that light the snow a little), film grain, and a wide-screen frame up to 2.39:1. It uses the new noise header and clock and declares `api_version: 1`.

- The Nether no longer burns the rock around a sea of lava. The lift that gives lamps a little light by day (above) also took hold wherever the eye was closed for another reason: beside lava, in the Nether or in a cave, it multiplied lava's own light up to five times. It now works only by day and as far as the camera stands open to the sky. And the Nether's eye may close three stops further than before, where beside a wide sea it stopped at its limit and the rock all around went one red.

- Pixel Rain (Sky, Fog & Water, on by default): the rain's marks in Minecraft's own look. Puddles have hard edges in pixels a sixteenth of a block across, the rings rain makes on them and on water step from pixel to pixel, wet surfaces get wet pixel by pixel (on walls and mobs in runs down from the top of each column of texels, longer the longer it rains), and the splashes of rain bend the world behind them pixel by pixel. Off gives the smooth, round shapes of before.

- Mobs and the player get wet in the rain as walls do: their skins took the share of leaves before and looked dry in a storm. Wet walls show: a wall faced the bright sky of the storm and mirrored it, which undid its darkening, so Vanilla RTX's bricks came out 8 % darker, too little to see. Walls now soak like stone (darker, less shiny), the water running down them in streaks. Wet Walls starts at 80% (was 50%). Values already saved are kept.

- Rain on the ground:
  - No dry band along walls and steps. The top of a block dried off towards a wall or a higher block beside it, which left a dry strip along every wall and step and a dry round patch in every inner corner while water stood all around; the rain falls straight down there too.
  - A block broken in the rain leaves the block under it dry, and it soaks and gathers water over the Wet-Up Time as the rest did; broken after the rain, it stays dry. The sides of the hole soak the same way. It used to be wet at once, or dry for a few seconds and then wet all at once.
  - Chunks that load a moment after the ground round them is read no longer show dry for seconds and then turn wet all at once, which in a walk looked like the wet ground changing at every chunk crossed. Blocks broken or put down near the camera show within a fraction of a second.

- The redstone torch's halo is a smooth, see-through red glow round its head, the same in every frame. It was met by rays at random (three in ten), which showed as a speckle of red dots the denoiser smeared about. The redstone wall torch has its halo too: vanilla's wall torch model paints it with a corner texel of the torch texture that Bedrock textures (Vanilla RTX) leave clear, so it had none; it is drawn with an edge texel of the ring now. The halo casts no shadow.

- Heat keeps the rain off: the ground round fire, lava, magma, a lit campfire, furnace, blast furnace or smoker stays drier in the rain and dries first after it, over about a block and a half; round a torch, a lantern or a lit candle standing on it, over about a block.

- Aether 1.2: rainbows. A rainbow opposite the sun as the rain starts and for about a minute after it stops, in front of the clouds and seen in puddles and water; at night a pale moonbow opposite the moon; about one rain in five gives a double bow, its second arc's colours the other way round. Rainbows setting, 0 to 2.

- The splashes rain throws up where it lands (and every other splash of water: a fish, a boat's wake) are drops of water: seen through, the ground behind each bent a little as through a small lens, with a faint glint of the sky, as the old raster packs refracted the screen behind them. They were opaque pale specks, which on dark ground showed as grey dots, and cast shadows of their own; they cast none now.

- Quality and Performance in the manual lists Minecraft's own video settings that do nothing with ray tracing on (Smooth Lighting, Entity Shadows, Mipmap Levels, Texture Filtering, Improved Transparency, Chunk Fade-In, Chunk Update priority, Cutout Leaves): measured on and off, neither the picture nor the GPU time per pass moved.

- More of the Advanced exposure and tone curve settings grey out and say why when they do nothing as the others stand. Bedrock RTX's light meter (the default) keeps limits and a speed of its own, so Max Exposure, the exposure speeds and Exposure Adaptation do nothing under it, as Min Exposure already showed; with automatic exposure off none of them does. The Bedrock curve's Dynamic Range and Shadow Min Slope only change the picture with Max Brightening above 0 (its default, as in Bedrock, is 0: the curve then never lifts the shadows, whatever their shape), and the curve's settings do nothing under another tone mapping method. Found by the settings sweep.

- Bloom is off by default, and gentler when turned on: Bloom Intensity starts at 0.08 (was 0.15). Values already saved are kept.

- Depth of Field for play. Auto focus no longer runs out to the sky (stored as a distance of 65504, not the zero the shader looked for: with the crosshair on the sky the whole world blurred) and no longer takes the hand, food being eaten, a raised shield or a map for what to focus on; with nothing to focus on it stays where it was. The hand and what it holds are never blurred. The focus glides (a quarter of the way a frame at most, was half). Blur Strength is the same share of the picture at any resolution (at 4K it was half as strong as at 1080p) and goes on working to the end of its range (it stopped at about 170%). Reset to Defaults turns Auto Focus back on.

- Motion Blur for play. 100% is now half a frame's motion, a film camera's shutter (it was one and a half frames: any turn of the mouse smeared the whole picture), so a saved strength gives about a third of the smear it gave. The longest streak is a share of the picture's height, the same at any resolution (was 20 pixels). The hand and what it holds are not blurred, so a swing of the sword stays sharp, and a pixel whose motion is no number (the frame after a teleport) is left alone.

- Shader packs: the Mellow port example loads again. It had its textures on binding numbers 48 to 50, which Radiante PT has since taken for its own, and two resources on one number stop a pack from loading. A pack's own textures and buffers go on 64 to 119, now written down in the developer guide; the Aether and Aquarela examples moved there too. The guides also name the third function `hooks/ray_origins.glsl` must have, `hookShadowSoftness()`: a pack written from them did not compile.

- HDR calibration: the first page says to lower the value until the marks show and then raise it until they disappear (from a peak set too high they were never seen), and to turn on HGIG if they never do. HDR Peak Brightness goes down to 200 nits (was 400), for displays that reach less.

- A light block lights the same in the hand as set down. Only torches did: measured in a sealed room, the same patch of wall read with the block set down and then held at the same spot, a lantern in the hand lit 2.3 times what it lit set down, a campfire 1.9, glowstone and a sea lantern over 4, shroomlight nearly 6. Glowstone, lamps, froglights, shroomlight, magma and a bucket of lava now cast in the hand by the very glow their faces cast set down, falling off the same way; a campfire held casts its flame's light; and a lantern set down no longer shadows its own light with its frame (it lit less than a torch). All of them are now within a tenth or so of each other, held and set down.

- Lights by day. With the eye closed for the sun a torch, a campfire or a lantern lit nothing around it, not even the shaded ground at its foot, and looked switched off. Their light now counts for more the further the eye is closed (by the square root of it, five times at most): in the shade there is a warm pool of light around them, under the sun a faint one, and by night nothing changes. What glows also shows at least a flame's brightness by day, on the ground and in the hand.

- The Nether and lava. Lava shows its texture: its bright swirls were over white and the whole sheet came out one pale, flat peach in a haze of bloom; it is now a deep orange with its pattern, by day in the Overworld too. The eye is opened a little further in the Nether (0.35 of the metered exposure, was 0.25), so the rock beside a sea of lava is no longer a few dark reds against one bright sheet, and lava's light is a little yellower than its texture, so quartz, gold or basalt lit by it keep a colour of their own.

- After the time is set (`/time set night` by day) sand and other pale blocks no longer stay lit for a moment and fade: the light kept from frame to frame, in the radiance cache and in the denoiser, belonged to the hour before. It is dropped on the frame the sun jumps, and the cache catches up within half a second.

- In first person, standing in water and looking down no longer shows the player's own body under the surface (nor through a cloud from inside it). The body, there for its shadow and its reflection, was hidden only while the view ran dead straight; water bends it. It now shows only in a view a mirror-like surface turned back: the reflection on the water is as it was.

- Campfire smoke no longer glows as it leaves the fire. Inside a block of light level 15 every particle is at full light, which is how glowing particles are told; a particle now glows only where the light around it is less than that.

- Particles that Minecraft draws at full light (a torch's flame, sparks, drops of lava, an end rod's glitter) glow: they are bright in the dark and the light bouncing around picks a little of it up. The other particles (campfire smoke, dust, falling leaves) cast a shadow; before, no particle did.

- Grass, tall grass, ferns and flowers seen from below are no longer black. They are lit as if they leaned half way up, and looking up at them from under that lean they were shaded as a surface seen from behind.

- The redstone torch shows its own head. It was a flat, pale red cube half again the head's size with none of its texture: Minecraft's model has a halo around the head, six one sided faces that the tracer saw from both sides and made glow. They are now a see-through, faintly glowing shell: the head shows through it with its texture, on the floor and on a wall.

- Torches, lanterns and the other small lights look like the light comes from them. Their light is strongest beside the flame and fades with distance, a pool of light on the wall around a torch, where it used to light a whole wall almost evenly. And what glows has a halo: Bloom Intensity starts at 0.15 (was 0.01, too little to see), Bloom Threshold at 1.0 (was 0) so only what is brighter than white blooms and the daylight picture is as it was, Bloom Scatter at 0.7 (was 0.5). Values already saved are kept; Reset to Defaults gives the new ones. A shader pack that draws Radiante's bloom itself gets the new threshold and scatter too.

- Water, seen from under it: no more bright circle of sky overhead with a dark mirror around it (the circle appeared the moment the camera went under and followed the player). The surface is looked straight through from below, as Bedrock RTX shows it, and a view up at it traces one path where it traced two: under water the frame costs far less (the path tracer went from 20.7 ms to 5.8 ms a frame looking up from a pool, RTX 5070 at DLSS Quality).

- Waterfalls, tanks and every other side of water are looked straight through. They bent the view going in and again coming out, so what was behind a waterfall slid and shrank as the camera moved, and a ray that met the far side at a slant never came out of the water.

- Water glows less from outside (the light it scatters counts half as much seen through the surface as from inside it), and not at all in a room with no sky over it: a pool in a sealed room used to keep a third of the open sky's blue.

- Less fog by default: Volumetric Fog Strength starts at 60% (was 100%), where the morning air no longer stands as a pale veil over everything. A value already saved is kept; Reset to Defaults gives the new one.

- Aerial Perspective is off by default (0%, was 100%). It is a second haze over the distance, on top of the fog's; it is still there for those who want far terrain (Distant Horizons' too) to fade into the sky. Aerial Perspective Start is grey while it is off. A value already saved is kept.

- More Advanced settings say when they have no effect instead of doing nothing: Indirect Light Strength while Bedrock Pack Materials is on, and the exposure and curve settings that belong to another light meter or tone mapping curve than the one chosen (the histogram's range and percentiles, the centre's size, the least and the manual exposure, middle grey, the white point, clamping).

- Shader Execution Reordering is removed. It broke water (a flat pale sheet, nothing seen through or mirrored) and, kept away from water, stopped the game on the card it was tried on; it was experimental and off by default.

- Water Waves is grey unless the Water Surface (Advanced) is Realistic, the only one with waves of its own: with Bedrock's surface, the default, the slider did nothing.

- The eye adapts over the same time at any frame rate. With Bedrock RTX's light meter (the default) the exposure moved a share of the way each frame, so at 30 frames a second a room took four times longer to come up than at 120.

- The pictures of the documentation and the README are retaken with the look as it is now: the settings screens, the comparisons and the scenes.

- Radiante PT has one look: the Bedrock RTX (Enhanced) look is simply its default settings. The hidden switches behind it (`bedrock_original`, shown as "Bedrock RTX (Experimental)", and `bedrock_enhanced`) are gone, and so is the other branch of the shaders, the remains of the old Realistic profile. Settings of the old Realistic and Custom profiles are no longer reset on the first start.

- Sky Light, Bounced Light, Daytime Exposure, Night-time Exposure and Glass Reflections are removed, with the advanced attributes `basic_radiance` and `water_density_from_above`: nothing read them in that one look.

- Picture Style (Image) sets only the tone mapping curve and Saturation: Natural is PBR Neutral at 100%, Bedrock the Bedrock RTX curve at 100%, Vivid ACES at 130%. It no longer changes bounced or sky light.

- The Realistic example shader pack (`examples/shaderpacks/realistic`) and its page of values are removed.

- New Entity Light Reach row (Lighting, 8 to 256 blocks, 64 by default): how far from the player glowing dropped items, item frames and end crystals still light their surroundings. The option was saved before but had no row.

- Rows that did nothing without saying so are grey and say why: Eye Adaptation, Eye Adaptation Speed and Low-Light Boost while the Exposure Metering Mode (Advanced) is Bedrock RTX's, the default, which has its own limits and speed; Daytime Low-Light Limit unless the metering mode is the incident light meter; Texture Contrast while Exact sRGB Textures (Advanced) is on, the default; Cache Deep Bounces and One Bounce + Cache when the radiance cache (Use SHaRC, Advanced) is off.

- Reset to Defaults also resets Light From Glowing Pixels, Light From Unlit Blocks, Other Mods' Overlays, Text Display Backgrounds, Entity Light Reach, the frame generation backend, HDR Peak Brightness and HDR Paper White, and the Seamless Glass Scope.

- `options.properties` no longer writes the old `vanillaSunPath` key; it is still read from old files and old share codes.

- Eight more settings apply at once instead of rebuilding the shaders: Carved Surfaces, Cloud Shadows, Water Surface, PBR Sampling Mode, Transparent Split Mode, Clouds in Reflections, Clouds in Clear Weather and the Bedrock fresnel of glass and water. 78 of radiante-pt's 108 settings now change live.

- For contributors: `python dev/smoke/settings.py`, the settings sweep, changes each setting in a view where it should show and reports the ones that leave the picture as it was (`docs/dev/testing.md`). A scripted run reads its script from a file with `RADIANTE_DEV_SCRIPT="@<file>"`, and `opt=field=value` goes through the option's own setter when it has one. `BedrockRtxValuesTest` and `SettingsCodeTest` replace `OptionsMigrationTest`.

- A settings file is no longer lost to a crash or a full disk in the middle of a save: it is written whole beside the old one and then takes its place. A `pipeline.yaml` or `options.properties` that cannot be read is kept as `pipeline.yaml.bak` or `options.properties.bak` before the defaults replace it.

- `/radiante showcase` and `/radiante biome` need a world with commands (cheats) allowed: they build with `fill` and move the player, which a survival world without commands should not allow.

- `/radiante showcase` and `/radiante biome` work again: since `/radiante pack` and `/radiante debug` were added they answered "Incorrect argument".

- A stored pipeline that cannot be applied no longer stops the game from starting: the default pipeline is used.

- Options changed while the game runs are read safely by the render and chunk building threads, in the mod and in the renderer.

- A graphics driver failure while the renderer queues work is reported in the log and stops that step, where the game could wait for ever before.

- For contributors: native method signatures, the vertex layout and the modules' image counts are checked when building; the example shader packs are compiled and the native tests run in the CI; a test looks up every mixin's targets in the Minecraft the build compiles against. `native/extern` holds only what the build reads (about 4200 files fewer).

- ReSTIR Block Lights and ReSTIR Bounced Light now reuse light across frames and neighbouring pixels: neither ever found last frame's samples, so each ran on its new samples alone. With the reuse, block lights are far less noisy before denoising but their shadows are softer where several lights meet.

- ReSTIR Block Lights is off by default: the plain sampler is quicker (about an eighth off the ray tracing pass in a lit room), gives sharp shadows, and was less noisy than ReSTIR had been without its reuse. A setting saved as on stays on.

- Turning ReSTIR Block Lights off no longer leaves the world undrawn: its shaders did not compile, as the wind's motion vectors read last frame's uniforms, which were only declared with ReSTIR on.

- Cache Deep Bounces, One Bounce + Cache and Glass/Water Checkerboard apply at once, without rebuilding the shaders.

- Shader packs: the first public header, `radiante/v1/surface.glsl`, says what a ray hit, one function per surface flag (`radianteIsWater(surfaceFlags)`, `radianteIsLeaves`, `radianteIsThin`...). A pack includes it with `#include <radiante/v1/surface.glsl>` and gets the one of the Radiante it runs on, not a copy it carries; Radiante PT and the example packs use it. The old tests in `util/vertex.glsl` (`isLeavesSurface`...) stay, so packs need no change.

- Shader packs: `radiante/v1/uniforms.glsl` gives a pack with passes of its own the per-frame uniforms under names of their own: `RadianteWorld` (the camera, the fog, the hands' lights, the wind, the pack's live settings) and `RadianteSky` (the sun and the moon, the weather, the biome, the water). The native build checks they lay out as the renderer's `WorldUBO` and `SkyUBO` do.

- Shader packs: a pack that uses Radiante only through `radiante/v1` and the `radiante-pt@1` hooks can keep its own licence, through an additional permission in LICENSE-EXCEPTION.md like the one for DLSS and XeSS.

- With Wind on, leaves and plants no longer shake while the weather changes between clear, rain and thunder.

- With Wind on, a plant sways in one piece: the front and back faces of its planes no longer cut through each other in patches.

- Shader packs: opacity micromaps keep the solid parts of cut-out terrain (leaves, plants) as "unknown opaque", so a ray traced without the forced two-state reading asks the any-hit shader there and nowhere else, for light let through foliage. Radiante PT reads them in two states as before.

- Shader packs: vines, hanging roots and moss, lily pads, sugar cane, kelp, bamboo, cobwebs and particles carry a thin surface flag (bit 27, isThinSurface), so a pack can let light through them as through leaves and plants.

- Items lowering during a hand swap keep their dedicated-light ownership, preventing a bright mesh-light flash.

- Changing either held light clears obsolete denoiser and upscaler history instead of leaving a discoloured flash.

- Dropped torches, lanterns and other small point-light items use the placed block's calibrated light, once per stack.

- Held light brightness now controls the local held item's diffuse lighting without extra emitters from its hand and shadow models.

- New Calibrate HDR screen sets HDR Peak Brightness and Paper White with a test pattern and pictures; the sliders stay.

- Setting the time no longer leaves the sky white with fog lit by the previous hour for seconds.

- Unlit redstone ore casts a quarter of its light and the full light once touched; its texture's glow stays.

- New Light From Unlit Blocks option (Lighting, on by default): blocks with no light level, such as crimson and warped stems, cast light from their emissive textures.

- Per-texture HDR pickers now control cast light only; visible emission keeps the resource pack's colour and strength, including in mirrors and glass.

- Advanced block emission controls now use HDR RGB pickers with exposure and exact numeric input; existing percentage settings migrate automatically.
- Emissive LabPBR/MER textures are discovered from resource packs and supply sampled light even on blocks without vanilla light levels. Packs can author material emission tints without changing diffuse textures.

- Advanced Lighting now offers searchable 0–1000% emission sliders for each built-in light texture, including material glow, light cast, and held lights.

- A/B Capture in the Debug section: a screenshot with the settings and GPU timings saved beside it.
- F3 now also shows TLAS instances, entity BLAS per frame, sections pending and the renderer's VRAM use.
- Debug views `fog_inscatter` and `fog_transmittance`: the fog on its own.
- Debug views `raw_diffuse` and `raw_specular`: the noisy signals before the denoiser.
- Debug views `direct`, `indirect` and `sharc`: the light on each pixel split by where it came from.
- Debug view `rain`: per pixel wetness (red), open sky (green) and standing water (blue).
- New Debug section in the Radiante settings, shown while Advanced is on: a debug view picker (with a pack's own
  views), SHaRC Debug Mode, HDR Debug View and Debug Logging moved there, GPU Timings in F3, a Bug Report Summary that
  copies versions, GPU and settings, and buttons for the logs and shader packs folders. New heat map debug views:
  `anyhit` (any-hit shader runs per pixel on the camera ray, blue 1 to red 16+, for finding hidden faces and stacked
  surfaces) and `bounces` (rays per pixel past the camera ray).
- Fog Veil Dimming (Sky & Water, 25%): the light shafts' hazy air now also dims what is behind it, by a share of
  the light it scatters, so distant lava, lights and land fade into the fog instead of keeping their full glow under a
  pale veil. In full rain the air still dims the distance though the sun is gone.
- Bedrock's volumetric fog (default profile) carries the biome's fog on past its 50-block volume: distant lava,
  lights and hills now fade into the fog with distance instead of keeping their full glow behind a fogged foreground.
- Pixelated Lighting: puddles and rain rings come out in the texture's pixels, with hard edges. Shader packs can
  move where rain's marks are worked out with the new `hooks/rain_surface.glsl`.
- In first person, the player now shows in mirror-like reflections (wet ground, puddles, water, windows) while First
  Person Shadow is on, as in third person. Before, only their shadow showed.
- Rain is cleaner and cheaper. Rain streaks are no longer shaded as surfaces: the camera sees through them with a
  faint glint of the overcast sky (Rain Streaks slider), so the
  denoiser and upscaler stop taking the flickering streaks for the ground behind them, which smeared and sparkled
  through every storm. Bounced rays and the radiance cache no longer meet rain at all.
- Clouds in rain are heavy grey masses lit only by the overcast, darker underneath and in a storm; they took part of
  the full sun before and glowed against the dim sky.
- Rain soaks the ground over a couple of minutes: it darkens within seconds, then water gathers in patches that
  grow and merge into one film; sheltered ground near the open (beside walls, at the rim of a tree) gets damp with
  rain blown in, fading over two blocks instead of stopping at a hard line.
- Rain wets walls, tree trunks and leaves open to it too (less than the ground), fades out over a few blocks at the
  edge of a biome where it does not rain, and the ground under leaves stays damp. New settings in Sky, Fog & Water:
  Wetness, Wet Walls, Wet-Up Time and Drying Time.
- Puddles (Sky, Fog & Water): in steady rain, standing water with rain rings covers the flat tops of open full
  blocks and mirrors the sky and the lamps (less of it, and less of a mirror, on grass and earth); once the rain stops it dries up in patches over about three
  minutes. Slabs, stairs, roofs and leaves only darken a little.
- Lightning Flash (Sky, Fog & Water): a thunderstorm's lightning now lights the world from the bolt's direction, with
  shadows, and lights up the clouds while the sky flashes; the bolt's own glow no longer lights a storm by night white. The overcast sky is heavier overhead and darker in a storm.
- With Distant Horizons, its terrain under the chunks that are built is left out of the rays instead of being skipped
  by each one: rays near the ground crossed it under the real terrain and paid for every face they passed. In a forest
  at an 8 chunk render distance radiante-pt's trace took 2.4 ms less (17.6 to 15.2 ms).
- First-person hand primary rays use conservative bounds from the current animated geometry, with padded projection
  and full-screen fallback when bounds cannot be trusted.
- Hand Lighting Samples (Performance → Advanced → Renderer, 1–8, default 3) controls the indirect-lighting
  samples for first-person hands and held items. Lower values are faster with more noise; higher values are smoother.

- Volumetric fog (Froxel style, and Bedrock's fog volume) holds still while you look around: its light now lives in
  two grids fixed to the world around the camera (half-block cells to 32 blocks, two-block cells to 128) instead of a
  grid cut along the view, and each pixel marches its ray through them. Turning the camera used to re-cut the air into
  other cells, so light shafts and the fog's shape shifted with the view; now the same view gives the same fog however
  you got there.
- ReSTIR Bounced Light (Lighting, off): experimental ReSTIR GI for the first bounce of light off what the camera sees.
  Each pixel keeps its bounce's sample in a reservoir and merges it with last frame's and its neighbours' (a
  visibility ray checks a neighbour's sample), for less noise in rooms and caves lit by bounced light. Off by default:
  behind DLSS Ray Reconstruction the gain is small and the light reads a few percent darker.
- Bounced light no longer reads the full-size texture far away: the ray cone that picks a texture's level of detail
  now widens with the lobe a bounce is drawn from (diffuse or rough), so light bounced off distant foliage and
  textured ground stops sparkling.
- On a device Radiante does not support yet (macOS, Windows on ARM such as Snapdragon laptops, 32-bit Java, Android
  launchers), or when its renderer's library fails to load, the game no longer crashes: it starts with Minecraft's own
  renderer, a one-time screen names the device and says why, and Radiante's settings show that message instead.
- Aerial Perspective Start (Sky & Water, 128 blocks): no distance haze nearer than this; it fades in over the next
  half of that distance and is counted from there, not from the camera, so nearby land and buildings stay clear.
- Translucency (Lighting, 100%): leaves and small plants let the sun and moon through from behind, tinted by their
  colour and brightest looking towards the light, so a tree glows against a low sun instead of standing dark; ice and
  snow take the light a little past their shadowed edge, with a blue tint. No extra rays. Shader packs can set how much
  per surface with `surface.mat.subSurface` in `hookSurface`, and test ice and snow with `isFrostSurface`.
- Volumetric fog's light shafts (Bedrock's fog volume) no longer break up into drifting cloudy blotches while the
  camera moves: the froxel light is filtered over its neighbours before it is integrated, so a window's shaft stays a
  smooth beam.
- Glow lichen glows and lights much less (level 2 instead of its light level 7): spread over a cave wall it lit the
  cave like a room of torches.
- Powered redstone dust glows by its power level, as in Bedrock RTX: none at power 0, then up to power 15 in vanilla's
  colour for that power, and it casts a faint red light next to it (a straight line far under a redstone
  torch). Before, dust looked the same powered or not. A Bedrock pack's emission for the dust textures no longer makes
  unpowered dust glow.
- Lit redstone torches glow again, and powered repeaters and comparators glow on their torches (and the lit line of
  the repeater's top) like a redstone torch: repeaters and comparators draw the torch's lit texture without giving any
  light, and that had taken the texture off the glowing ones.
- Water under the camera now depends on the body of water, not only on the biome: with the head in a pool or a small
  pond the view reaches further and the water is lighter, while lakes and the sea keep the biome's look. Radiante
  measures the water column and how far the water runs around the camera (eased as you swim). Looking up out of the
  water, only the water itself fogs the view now: the sky and the shore past the surface no longer vanish into sea
  blue. Shader packs can read the size with `radianteWaterDepth()` and `radianteWaterWidth()`.
- Under water by day the view is no longer as bright as the land above: the daylight that lights what you see has
  come down through the water over you, so it dims and turns blue-green the deeper you swim (red goes first). The
  night look under water is unchanged.
- Fog you can see. With the defaults the air had no haze at all: Bedrock's fog volume only carries the biome's fog,
  which is zero with Biome Ambiance off (the default), and turning Volumetric Fog on or off changed only the last few
  blocks before the render distance. Now:
  - **Aerial Perspective** (Sky & Water, 100%): far terrain, Distant Horizons' included, fades towards the sky behind
    it, about an eighth of the way at 16 chunks and two fifths at 64 at sea level, thicker in rain, thunder and humid
    biomes, thinner over deserts and from mountain tops, none in caves. Worked out per pixel from the distance, so it
    is free and has no noise, and near chunks and LODs fade alike. It makes up the floor under Biome Ambiance's haze
    instead of stacking on it.
  - Bedrock's fog volume (the default fog) now shows light shafts through leaves, windows and skylights, so
    Volumetric Fog on looks different from off; Light Shafts and Volumetric Fog Strength work with it again.
  - Less noise in the volumetric fog: each fog cell is lit at points spread evenly through it over time instead of at
    random, keeps a longer history, reads it back smoothly as the camera moves, and lets a rare bright sample in
    gently; torch glow in the fog looks at four lights instead of two. The Radiante fog style's march starts its
    steps on a fine, even pattern instead of white noise.
- A second built-in shader pack, **Pixelated Lighting**, listed next to Radiante PT under Shader Packs: pixelated
  shadows and reflections, after BetterRTX's preset of that name. Shadow edges from the sun, torches and held lights
  follow the texture's pixels, and reflections, water's included, are solid squares, one per texel, near objects too;
  the light itself (its angle, a torch's falloff, bounce light, glow) stays smooth, and what is seen through water and
  glass stays sharp. Natural colours by default; the old example's retro palette is an option (Retro Palette, off).
  Settings: Texels per Block, Pixelated Shadows, Shadow Softness (hard sun and moon shadows, so their edges step in
  texel squares), Pixelated Reflections (water read as one flat facet per texel) and the palette. It replaces the Pixel Light
  example: a pipeline that used `shaderpacks/pixel-light.zip` switches to the built-in pack, at its new defaults.
- Shader packs: a new hook, `hooks/ray_origins.glsl` (`hookShadowOffset`, `hookReflectionOffset`), to start a hit's
  shadow rays and reflection rays somewhere else than where it is lit; the camera's reflections off water, glass and
  mirrors follow. Radiante PT compiles to the same shaders as before.
- Renderer profiles are gone: radiante-pt's defaults are now the Bedrock RTX (Enhanced) look, all in one, so the
  Renderer Profile selector, the Realistic and Custom profiles and the "set by the profile" notes are removed. Every
  setting the profile used to hold (exposure, Bedrock's tone curve, glass, water, fog, low-light boost...) is a plain
  setting with that value as its default, and the built-in Bedrock fog, water and light block glow are used whenever no
  Bedrock pack provides them. Tone Mapping offers Bedrock RTX's curve, and the Bedrock picture style matches the
  defaults. Low-Light Boost, Glass Reflections and Water Murkiness read 100% at the Bedrock value. A player who had
  Realistic or Custom gets the settings those profiles set put back to the defaults once, on the first start; other
  settings are kept. Realistic's look comes back as an example shader pack (below).
- Without a Bedrock pack, Radiante now has built-in defaults for the fog and water of every biome and for the glow and
  cast light of each light block, laid over the pixels Radiante finds glowing in vanilla's texture. Textures, normal
  maps and other materials still need a pack, and an enabled Bedrock pack replaces all of it. See
  [docs/dev/bedrock-defaults.md](docs/dev/bedrock-defaults.md).
- Shader packs can tell how wet the air is after rain: `radianteWetness()` (Iris's `wetness`, with its default
  half-lives) and `radianteRainStoppedFor()`, seconds since the rain stopped, in `common/pack_world.glsl`. Radiante PT
  reads neither. Mellow port 0.8.0: the rainbow now comes after rain and stays for a minute or two while the air is
  still wet, strongest just after, instead of only the few seconds the rain takes to stop.
- Shader packs: a new hook, `hooks/sky_emission.glsl` (`hookSkyEmission(direction, seen)`), for light glowing in the
  sky that every ray reaching it sees, so it lights the world too; `seen` lets a pack give bounced rays a cheap,
  smooth version. Radiante PT compiles to the same shaders as before. Mellow port 0.7.0 uses it: the aurora now
  faintly lights snow, water and the ground in its colour and shows in rough reflections (Aurora Light), and a
  rainbow, primary and secondary, opposite a low sun in light rain, mostly as it stops (Rainbow).
- Mellow port 0.6.0: a realistic aurora, now the default (Aurora Style; Mellow's own is still there): folded,
  rippling curtains with a sharp lower edge and rays, green below and red above, drifting and shimmering slowly,
  fading at the horizon and under the moon and hidden by clouds. Still only in snowy biomes unless Aurora Everywhere.
- Shader packs get more hook points, each in a file of its own so older packs keep compiling: the sun's and moon's
  discs (`hooks/celestial.glsl`), radiante-pt's water waves and caustics (`water_waves`, strength, speed and size),
  any water's surface for a pack's own normals or foam (`water_surface`), the view from under water (`underwater_fog`
  in the path tracer, `underwater` on the finished picture), the Nether's and the End's sky and fog
  (`dimension_sky`) and the colour of block light, cast, held and seen (`block_light`). `common/pack_world.glsl` adds
  the time of day read off the sun (`radianteSunAngle()`, `radianteDayWeights()`, the moon's phase). With its own
  hooks Radiante PT compiles to the same shaders as before; packs need no change. Wind stays the renderer's: a pack
  can only turn it on or set its strength by default. The Mellow port (0.5.0) uses them: Mellow's round sun (off, as
  in Mellow), its water normals and their settings, its warm torch light, its underwater colour and End sky, and
  Radiante's wind on for its waving plants; the example pack adds a ripple under water and a thicker Nether haze.
- Shader packs get a settings page of their own: with a pack other than Radiante PT in use, Radiante's settings have
  a section named after the pack, with its icon, holding the settings the pack adds (Radiante PT's stay where they
  are, and the pack's no longer land among Radiante's advanced settings). Packs can group and order them, put some
  behind Advanced, describe them, mark their performance impact, set a slider's step and hide a setting while another
  has a given value (`group`, `order`, `advanced`, `description`, `performance_impact`, `step`, `visible_when` on an
  attribute), and offer presets of their settings as a row at the top of the page (`presets`). Packs' setting names
  from their `lang` files now show everywhere. A pack built on Radiante PT starts Radiante PT's settings at Radiante
  PT's defaults, or at its own where it gives one a new default. The example packs (Mellow port, Pixel Light, Inkwell,
  the example pack) use all of it, in English, Spanish and Chinese.
- Shader pack development: a pack kept as a folder in `radiante/shaderpacks/` reloads by itself when one of its files
  is saved. It is checked first (loaded and compiled in the background while the game runs); an edit that does not
  compile is not used, the picture stays as it was, and the error shows in a popup and on the Shader Packs screen.
  New client commands: `/radiante pack validate [name]` checks a pack without switching to it and prints the report in
  the chat, `/radiante pack reload` reloads the active folder pack, and `/radiante debug view <view>` shows the
  albedo, normals, roughness, metallic, emission, depth, motion vectors or kind of surface instead of the picture
  (`off` goes back; not saved). Packs can declare their own debug views (`debug_views` in `configs.json`).
- Shader packs get far more live settings: 256 `"runtime": true` slots instead of 64 (Radiante PT used 62 of them), and
  they now work in post passes and the post grade hook too (`common/pack_post.glsl`). A pack can ask for Radiante's
  bloom pyramid (`RADIANTE_POST_BLOOM`) and read it there, for bloom, glow and lens flares; it is drawn only for a pack
  that asks. Radiante PT renders as before. Example packs: Pixel Light's palette and dither and the Mellow port's grade
  change live; the example pack gains bloom, a lens flare with colour fringes, a live grade strength and a debug view
  of its own.
- Shader packs can react to the weather and the biome: `common/pack_world.glsl` in Radiante PT gives hooks the thunder
  strength, and the temperature, downfall, snowy, dry and rainy weights and id of the biome at the camera, faded over
  a couple of seconds across a border (`radianteThunder()`, `radianteBiomeSnowy()`, `radianteBiomeIs(...)`), also in
  the post grade hook. Radiante PT itself is unchanged. The Mellow port uses them: its aurora shows in snowy biomes
  and is on by default again, as in Mellow, thunder darkens its sky, sun and clouds, and a pale garden fogs up at night.
- Shader Packs screen (button beside Presets in Radiante's settings): lists the built-in Radiante PT and the packs in
  `radiante/shaderpacks/` (zip or folder, with icon, name, version, author and licence from the pack's manifest),
  opens the folder, and switches packs with the usual background rebuild. A pack that does not load or compile is
  replaced by Radiante PT again, and the renderer's messages (the compiler's, or why `configs.json` was rejected) are
  shown under the list with a button to copy them; the renderer now logs why a pack's `configs.json` was rejected
  instead of quietly loading the built-in pack. Zips that wrap the pack in a folder are flagged in the list. Iris and OptiFine packs put in that folder
  are listed as such, with a note that they belong to Iris. A pack
  that takes the game down while it is being tried is replaced by Radiante PT
  at the next start. A setting value a pack does not offer (radiante-pt's Bedrock water carried into another pack
  with the same setting) goes back to that pack's default instead of breaking its shaders.
- A new example shader pack, Realistic (`examples/shaderpacks/realistic`): the old Realistic profile as a pack built
  on Radiante PT. It gives Radiante PT's settings the profile's values as defaults (less bounce and sky light lift,
  softer shafts and sun glow, finer teal water) and adds the profile's contrast (1.08) and saturation (0.92) as two
  live settings over the finished picture, with Realistic and Neutral presets. The profile's bloom intensity and
  exposure speeds belong to tone mapping, which a pack cannot set, and are not carried; see
  [docs/dev/realistic-profile-values.md](docs/dev/realistic-profile-values.md).
- Shader pack authors: a guide (`docs/en/shader-packs.md`, `docs/es/paquetes-de-shaders.md`), an example pack in
  `examples/shaderpacks/` that holds only the files it changes and is built on top of Radiante PT with
  `./gradlew shaderPackExamples`, and the design and roadmap for pack support in `docs/dev/shader-packs/`.
- Shader packs can build on Radiante PT instead of copying it: `"extends": "radiante-pt@1"` in the manifest, and the
  pack holds only its own files; Radiante PT's files go under it and `configs.json` and the lang files are merged
  (attributes, textures, buffers and passes by name, new passes placed with `before`/`after`). Radiante PT gains six
  hook points a pack replaces (`hooks/surface.glsl`, `direct_light`, `water`, `sky`, `fog`, `post_grade`); with its
  own empty hooks it compiles to the same shaders as before, so nothing changes in the built-in pack. Three more
  hooks let a pack bring its own clouds and night sky: a cloud layer drawn after the rain and over the sun and moon
  (`hooks/clouds.glsl`), the shadow of those clouds on the world (`cloud_shadow`) and stars (`stars`), also empty in
  Radiante PT. The example
  pack is rewritten on them, and a second example, Inkwell, gives a comic-book look (banded light, poster colours,
  ink outlines, flat sky). Packs made for another base, a newer `api_version` or another Radiante version
  (`requires.radiante`) are listed with the reason. Every pack zip is now extracted entry by entry, refusing paths
  that leave the pack, symbolic links and more than 20000 files or 512 MB actually written. Packs that copied
  Radiante PT's files keep working as before.
- Bedrock `.mcaddon` files (and `.mcpack` files holding several packs) in the resource pack folder are listed and
  converted like a `.mcpack`: the resource packs inside are found (pack folders at any depth, nested `.mcpack`
  files), a pack's first subpack is laid over it, and behavior/script packs are skipped with a line in the log, since
  they only run in Bedrock. A pack's Vibrant Visuals light colours (`local_lighting.json`) colour the point lights of
  torches, lanterns, fire and the like while it is enabled, and add point lights to the other blocks it lists as one
  (candles, amethyst), in the Bedrock RTX profiles. A pack's shield attachable (the torch shield of Vazah's Dynamic
  Lights) is drawn on Java's shield with its glowing texels, and the shield then gives a light in the hand. Nested
  archives are unpacked only within size, count and compression-ratio limits.
- Leaves are marked for the shader pack (`LEAVES_SURFACE_BIT`, `isLeavesSurface` in `util/vertex.glsl`), as small
  plants already are, so a pack can treat the leaves of trees apart: let light through them, say. Nothing changes in
  the built-in pack.
- Addon settings API (`com.g2806.radiante.api.RadianteAddons`): a mod built on Radiante can add toggles, value lists
  and sliders to Radiante's settings screen, under an Addons section with a heading per addon (the mod's icon from its
  metadata, its name and version); Radiante stores their values in `radiante/addons/<id>.properties`. The section
  only shows when an addon is installed. Each addon's options fold away under its heading (open when it is the only
  addon, folded when there are more, remembered per addon; a search opens the ones it finds something in). See
  [docs/en/api.md](docs/en/api.md#radianteaddons).
- When a newer DLSS or XeSS is available, the settings button for it reads "Update DLSS" instead of "Delete DLSS" and
  opens the update offer, so skipping the start-up prompt for a version no longer leaves no way to update.
- Faster in forests, fields and villages where the GPU driver offers opacity micromaps (`VK_EXT_opacity_micromap`):
  the leaves, grass, flowers and other cut-out blocks of each section are baked into micromaps, so sun and block
  light shadow rays and camera rays no longer run the any-hit shader on them. The path tracing pass took 5-23% less
  GPU time than before in most test views, for about 3 MB of micromaps and 10 MB of their inputs at 12 chunks.
  Animated sprites (fire, kelp...), glass and odd faces are still decided by the shader, and GPUs without the
  extension keep the shader path.
- Far leaves, grass and flowers are cut out texel by texel at any distance, as shadows already were, instead of by
  the texture's mip levels: distant trees keep their gaps and look less flat.
- Less noise for the same rays: the path's BSDF and sun-disc samples are Owen-scrambled Sobol points across frames
  (Burley 2020) instead of independent random numbers, so the frames the denoiser averages cover each pixel more
  evenly. The noise left in the denoised picture at a still view dropped 7-24% in the test views, for 1-5% more
  path tracing time.
- The settings screen works with a controller (#31). Controller mods that move through menus with Minecraft's own
  focus navigation (Controlify and the like) or press keys for the buttons now step through the options: D-pad or
  stick to move and change values, A to flip or press, B to leave. With Controlify the bumpers change section, X
  applies, Y undoes, the right stick scrolls (or moves a slider ten steps), and its button pictures show beside the
  buttons. The keys reach the buttons along the bottom and the advanced groups' headings too, the description
  follows the focused row (under it when there is no side panel), and the focus stays put when a change lays the
  screen out again.
- The settings screen's arrow keys, Enter, Space and Tab work again on 26.3, where Minecraft's key codes changed;
  a left click on a list steps it forward again, a right click back.
- The built-in shader pack is renamed from `vanilla-pt` to `radiante-pt` (shown as Radiante PT). Its stored
  settings and the pipeline's pointer to it move over by themselves on the first start; the old zip is removed.
- ROADMAP.md is gone: where the project is heading is tracked in GitHub issues labelled roadmap, next to
  the bugs and ideas.
- Rain Refraction is removed: its pass never drew anything (rain is traced in the world). Saved settings that still
  hold it are ignored.
- Clean-up of code that was never reached: about 2,600 lines of Java, native and shader code, among them the
  post-rendered entity path, unused native setters (max fps, vsync) and unused lang keys. No change in the picture.
- Entities that give off light (glow item frames, end crystals, glow squids, blazes...) keep lighting the scene when
  the camera turns away from them, as far as the Entity Light Reach; they used to be dropped with the view frustum
  and the room's light changed with the camera (#40).
- The PrismRT GPU line on the F3 screen wraps onto more lines instead of running into the right-hand column (#13).
- The shader cache (`radiante/cache/shaders`) is trimmed at startup to 100 MB, least recently used first, and the
  pipeline cache is deleted past 256 MB and rebuilt by the warm-up on the next start (#23).
- Wind (Sky & Water, off by default): leaves, grass, flowers, crops, vines, sugar cane and lily pads sway near the
  player, harder in rain and thunder, and seagrass and kelp sway with the current. The geometry itself moves (the
  sections nearby are refit every frame), so shadows and reflections follow, and the motion vectors carry the sway so
  DLSS and the denoisers do not smear it. Wind Strength (0-200%) applies live. Off, it costs nothing (#32).
- A texture Minecraft makes again at the same size, format and mip count keeps its image, and its descriptor is not
  rewritten under the frames in flight: the hazard left from the resource reload crash (#25).
- New Light From Glowing Pixels option (Lighting, off by default): light blocks cast their light from the glowing
  parts of their texture, a lit redstone lamp from its filaments, as Bedrock RTX does, instead of from the whole
  block. The same amount of light, from more and smaller sources (#18).
- The grass block's side overlay (and any layer lifted over a face of its block) is no longer carved by Carved
  Surfaces, which along its edges could let the view through to the side under it, so that face showed no overlay
  (#10).
- The sun and the moon are hidden behind vanilla clouds: through a cloud's haze they stayed almost fully visible.
  Their halos and the stars go with them (#12).
- Moonlight comes from the lit part of the moon's disc, not from a point at its centre: with a crescent moon the
  light visibly came from beside it (#11).

## [1.1.0] - 2026-10-24

### Settings

- Applying a settings change (preset, profile, shader switches) no longer shows a blocking "Applying settings..."
  screen on the title screen. A popup in the top right corner (a vanilla toast with the Radiante icon) shows the
  progress, then "settings applied" or the error, in a world and out of it, and the menus stay usable. The wait screen
  is now only used in a world when the change cannot be compiled in the background.
- The settings can be used from the keyboard: Up and Down move through the options, Left and Right move a slider by
  one step (ten with Shift) or step a list, Enter or Space flips a switch, Tab moves to the next section.
- Holding Ctrl turns Reset to Defaults into Rebuild Shaders: it applies the changes and builds the shaders again, for
  when the picture looks wrong after changing settings.
- The Install / Delete button of DLSS and XeSS shows only on the Quality section.
- New Cloud Height slider (Sky & Water): raises or lowers the Vanilla clouds.
- Glowing Item Light Distance is removed: Minecraft stops drawing dropped items long before it mattered.
- Atmosphere shows Java (Bedrock not available), greyed with the reason, when no Bedrock install or files are found,
  instead of a Bedrock choice that did nothing. Bedrock Caustics is greyed the same way, and off by default.
- Biome Ambiance is off by default; Water Texture defaults to 10 %.
- Seamless Glass on glass blocks shows the glass's colour and clarity evenly, without the streaks drawn inside the
  texture, so a wall of glass reads as one clear sheet.

### Startup

- After an update changes the mod, its shaders or the graphics driver, the shaders and ray tracing pipelines are
  compiled in the background a few seconds after the title screen shows, with the top right popup showing the
  progress, so the first world no longer stands still for many seconds while they compile. Radiante remembers the
  build it compiled for (`radiante/warmup.properties`) and does this only when it changes, or when the pipeline cache
  is missing. A world opened before it finishes waits for the rest instead of compiling twice.

### Renderer profiles

- New Realistic profile (Settings > Image > Renderer Profile), next to Bedrock RTX (Enhanced) and Custom. It is
  Bedrock RTX (Enhanced) with the settings that make a picture look like plastic set the other way: bounce light 0.8
  and sky light 1.0 (less ambient fill), daylight exposure 0.42, contrast 1.08, saturation 92 %, bloom 0.004, light
  shafts and sun glow halved, water waves 0.5 with the realistic surface, mirror roughness
  limit 0.02, slower eye adaptation. Enhanced is unchanged.

### Water

- New Clear Teal Water slider (Settings > Performance, default 0 %): moves the water of every biome towards clear teal
  water, where red is absorbed within a few blocks and green and blue carry on for dozens. The bottom, the light shafts
  and the circle of sky overhead show far off instead of closing into a deep blue murk, and a lake seen from above
  turns teal. The Realistic profile sets 70 %; Bedrock RTX (Enhanced) is unchanged.

## [1.0.0] - 2026-10-20

First stable release of Radiante with its own renderer, PrismRT. Radiante began as a fork of Radiance and its MCVR renderer (GPL-3.0);
much of it has been rebuilt since, and some of their code remains.

### Renderer

- PrismRT: GPU resources, acceleration structures and the ray tracing pipeline rewritten. The pipeline compiles on
  all cores (about 4x faster first load) and shaders are prewarmed in the background, so changing a setting that needs
  new shaders no longer stalls the game.
- About 2.5x faster path tracing than the first PrismRT builds, and shadow rays traced at the end of the hit shader:
  20-46 % less GPU time at 4K with DLSS Quality on an RTX 5070, and 1.5-8 ms less under water.
- F3 shows the GPU time per frame and its main stages ("PrismRT GPU").
- Shader pack settings, tone mapping, the denoiser and stars apply live, without rebuilding the pipeline.

### Bedrock RTX (Enhanced), the only profile

- The Radiante, Bedrock RTX and Experimental profiles are replaced by one: Bedrock RTX (Enhanced), plus Custom. It is the
  default for new installs and for Reset to Defaults.
- Close to Bedrock RTX with the Vanilla RTX pack: water (medium, colour, the pack's water texture, one bounce for what
  is seen through it), torches and lanterns, lava, grass, the sun and moon setting properly at the horizon, and the
  moon as Bedrock shows it. Enhanced keeps a few extras on purpose: the End portal's surface glows, and light blocks the
  pack gives little glow look lit by their own light.
- Water seen through glass or from inside it stays transparent; the pack's water texture shows only on water seen from
  open air. A Water Texture slider turns it down to clear water.

- The Nether portal is see-through under Bedrock packs (Vanilla RTX gave it a metal material that shaded it as an
  opaque slab). A Portal Transparency slider sets how much of the pack's transparency it keeps (default 50%).

- Rain is falling water: thin, nearly clear streaks that tint what is behind them a little and catch the sun, sky
  and lamps, instead of the grey, opaque streaks of vanilla's rain texture. A Rain Opacity slider sets how much of
  each streak shows (default 0%, clear water that only catches the light).

### Upscaling and denoising

- DLSS Ray Reconstruction can be turned off while using DLSS (NRD then denoises, DLSS only upscales). It is on by
  default and recommended on NVIDIA RTX GPUs.
- Pipelines are named by their upscaler: RT-DLSS, RT-FSR, RT-XeSS and RT-Native. NRD is the denoiser of all of them
  except DLSS with Ray Reconstruction, and the best pipeline is chosen for the GPU (Ray Reconstruction where there is
  one, then NRD + DLSS, NRD + XeSS, NRD + FSR).
- NRD is cleaner: no sparks, glows stay sharp, real hit distances.
- Output Resolution: render and upscale to a size below the window's (Native, 1440p, 1080p, 900p, 720p or a custom
  percentage) and let FSR 1 bring it to the window size. The HUD stays at full resolution.
- The DLSS / XeSS Install and Delete button is always shown.

### Sky

- Sun Path: Vanilla, Tilted or Custom. With Advanced on, the sun's path tilt and rotation and its sprite's rotation can
  be set, and the moon can follow its own path (tilt, rotation, sprite rotation) instead of the sun's.

### Fixes

- Linux on AMD (Mesa RADV): mobs, armor stands and dropped items no longer show black parts; texture lookups now carry
  the non-uniform mark that driver needs.
- Black lines down the grooves of a quartz pillar seen along its face.
- Enchanted dark armor (netherite) is no longer coated in violet: the glint is a faint sheen again.
- The player's own name tag no longer floats round the camera in first person when a mod such as Essential forces it on.

### Known limits

- Under water still costs much more than on land (about 19 ms against 3.6 ms at 1080p on an RTX 5070).
- With a lower output resolution, HDR output and FSR frame generation are untested, the setting is ignored in VR, and
  FSR 1's sharpness is fixed.
- Daylight shadows read darker than Bedrock RTX's, and caustics are sharper.
- On AMD the first compile of a new ray tracing pipeline takes about 48 s (the driver allows one thread); it is cached.

## [1.0.0-beta.1] - 2026-10-16

First build of the standalone renderer, PrismRT. Not yet tested in game; report anything that looks or runs wrong.

### Highlights

- New native renderer: GPU resources, acceleration structures and the ray tracing pipeline rewritten. The pipeline
  compiles on all cores (about 4x faster first load) and shaders are prewarmed in the background.
- About 2.5x faster path tracing than the first PrismRT builds (5 ms instead of 13 ms per frame on an RTX 5070 at
  1280x720 with DLSS): shading stays in the hit shaders, with shader execution reordering for scattered bounces.
- F3 shows the GPU time per frame and its main stages.
- The DLSS / XeSS Install and Delete button is always shown under the settings.
- Shader pack settings, tone mapping, denoiser and stars apply live, without rebuilding the pipeline.
