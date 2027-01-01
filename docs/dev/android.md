# Android (experimental)

Minecraft Java runs on Android through launchers. Phones that trace rays in hardware do it with **ray queries**, which is what
Radiante's ray tracer is made of, so a phone runs the same passes as a PC with fewer pixels and rays. What a GPU can do
decides, never its name (`tracingSupport` in `gpu/physical_device.cpp`): it needs acceleration structures, ray queries, buffer
device addresses, synchronization2 and seven descriptor sets bound at once (Vulkan promises four; most drivers of phones with
ray queries give seven or more). Without them it gets Minecraft's own rendering. On Android, or where there are no ray tracing
pipelines, it is taken for a phone (`TracingSupport::Phone`): the traced size is held down, settings start lower
(`PhoneDefaults`) and heat is watched (`PhoneHeat`).

Seen working on two phones, a Galaxy Z Fold 7 (Snapdragon 8 Elite, Adreno 830) and a player's Galaxy S23 Ultra (Snapdragon 8 Gen 2,
Adreno 740), both at about 30 frames a second. Any other is untried.

## The frame

It lives in `native/src/shader/world/ray_tracing/internal/radiante-pt/world/flux/`, and its passes, images and order in
`configs.json`. A pixel each at the traced size, unless it says otherwise:

| Pass | What it does |
|---|---|
| `frame` | The sun or moon and the open sky's light, once for the picture |
| `camera` | The camera's ray: the first face it meets |
| `fall` | Rain and snow in the air, one ray that stops at nothing else, in a layer of its own that tone mapping lays over the picture |
| `through`, `trace` (three times) | A face the view goes on through (glass, water, smoke, a beam, clouds), and the ray on from it. The last ray passes whatever else could be seen through |
| `wet` | The water on the view's last stretch, where it ends in it |
| `carve` (twice) | Where the view meets what a height map cuts into the surface, and whether that stands in the sun there. One of the two does something, texel by texel or smoothly; neither with Carved Surfaces off |
| `weather` (twice) | How much snow, then rain, lies there. Nothing in dry weather |
| `surface` | The surface the view ends on, with that weather and the footprints laid on it: its glow and what the light needs of it |
| `motion` | What the upscaler is told of the pixel |
| `mirror`, `mirrored` | One ray to what water, glass, metal, a puddle or anything smooth shows, and what it met |
| `cloud_shade`, `clouds` (twice) | Only with volumetric clouds: their shadow on a map of the ground, the sky all round for reflections, and the camera's sky at half its width and height, a quarter of it a frame |
| `over` | What lies before the sky: those clouds and a pack's own; End portals |
| `sky` | The sky, where the view or the mirror ray ends in it |
| `sun` | One ray to the sun |
| `sun_settle` | How much of the sun gets to each pixel, over sixteen frames where a shadow's edge is and a few where there is none |
| `lamps`, `bounce`, `gather` | One block light, one bounce and what that met, for one pixel of every four in turn |
| `settle`, `smooth` (three times) | That light over time, then over the surface |
| `ask_begin`, `face_sun`, `face_lamp`, `face_bounce`, `face_gather` | The light on the faces of the world, kept where they are and worked out by rays of their own (`flux_faces.glsl`, [flux.md](flux.md#the-face-cache)) |
| `mirror_sun` | The sun on what a mirror shows, with a ray of its own |
| `guides` | What DLSS Ray Reconstruction is told of a pixel, where that does the cleaning |
| `outline` | The shapes of glowing entities, when there are any |
| `meter` | The light meter: the middle of each of 16 by 16 cells, one path a frame as the PC's |
| `air`, `air_sum` | The sun in the air, in a grid of cells 12 pixels wide and 16 deep: one ray each, kept over time, then added up along each column. Light shafts come out of it, under water too |
| `finish` | All of it put together, the soft edges of shadows, fog, the outlines |

What a pass finds the next one reads from images (`flux_state.glsl`). A bounce that meets something that is in the picture
takes the light already known there (`flux_known.glsl`), so light goes on from surface to surface over the frames with no
more rays. What is not in the picture gets what it had when it was, kept for every face of every block near and for rooms of
four blocks (`flux_memory.glsl`), as a share of what Minecraft's own light says there. By that light alone the corners of a
room with a window came out eight times too bright. The look comes from the PC's own functions: the sun, the block lights
and their grid, glow, lava, water, rain and snow, sky and fog are the same files. Ray Reconstruction is not
there. Tone mapping and the post pass are the PC's.

Snapdragon GSR 2 upscales, in the FSR module (`snapdragon_gsr.cpp`, `world/upscaler/sgsr2_*.comp`). The light is one ray a
pixel, and an upscaler that forgets it too soon shows grain, one that forgets too late shows trails. So it differs from
Qualcomm's:

- What was hidden a frame ago is found by comparing with that frame's depth, which is kept for it.
- The history's alpha counts how much was gathered at a place. New ground starts from nothing and is clean in some ten
  frames; what changes by itself (smoke, flames, moving water, told by the alpha of the traced picture) never gathers much.
- Where nothing moves and enough was gathered, the picture so far counts for 95 %.
- Where the picture moves, what was gathered counts for at least 0.4 of what it did. Qualcomm's lets it count for no more than
  the frame's own samples, and with nine pixels of the screen to one traced most have next to none: turning, leaves and stone
  became a grid of dots. The history is read by a cubic instead of straight, or a wall one walks along goes soft. Against
  the same place at rest, a turn is off by 2.1 of 255 where it was 3.2 (DLSS on a PC: 1.7), for the same time on the phone.
- The nine samples are worked out in 16 bit numbers, of which an Adreno does two at a time.

The hook points of shader packs that see a surface or the light on it are called from `flux_hooks.glsl`, which says how what a
pack keeps from one hook to the next gets from pass to pass. `check_example_packs.py` compiles every example pack in
these passes, under the same limit. A pack must not write 64 bit numbers as `1.0LF`: `double(1.0)` is a 32 bit one here.

Not there: seeing past the carved corner of a block, and the rays that tell a wall from the room behind it where rain and snow
come in under a roof (there Minecraft's columns alone decide).

## Why so many passes

A phone's compiler and its registers decide what is possible, more than the number of rays:

- **One shader with a whole path tracer** (Radiante PT, up to 1.5.0) came to 180 000 instructions, and Adreno's compiler got it wrong: a loop of
  eight steps counted to thousands. Somewhere past 30 000 instructions in a loop's body it can no longer be trusted.
- **One path tracer written for it**, 30 000 instructions, came out right and took 320 ms a frame. It used all 48 registers
  and spilled 2752 units a pixel to memory. The same work in passes takes a third of the registers, spills nothing but the
  ray query itself, and takes a twentieth of the time.
- So: one `rayQueryEXT` a shader and one place that calls `rayQueryProceedEXT`, nothing kept across it that the next pass
  can load, and nothing assumed of what the driver made: `RADIANTE_PIPELINE_STATS` reads it.

`check_shaders.py` compiles the passes under every setting, for Vulkan 1.3, and keeps each under
`FLUX_MAX_EXPANDED` instructions with its calls written out in place. It also reads from the compiled shaders which
settings no pass uses, and fails when there is one.

## What else a phone needs different

- **No 64 bit floats.** Declaring one is enough for a shader to ask for them: `WorldUBO.cameraPos` is a `dvec4`. A shader
  for phones defines `RADIANTE_NO_FLOAT64` before including `common/shared.hpp`.
- **SPIR-V 1.3 rules.** The NDK's glslang writes `LocalSizeId` for some targets, which the driver takes for a group of
  nothing: a black picture (`gpu/shader.cpp`).
- **`OpConvertUToPtr`** is an instruction Qualcomm's driver for the Adreno 740 does not have, and every shader that reads a
  vertex or a light by its address had it. Where a compute pipeline fails, the shader is tried again with its pointers made
  by `OpBitcast` (`gpu/spirv_pointers.hpp`); a `[Build]` line says which form the driver took. On a PC,
  `RADIANTE_POINTER_FORM=refuse` plays such a driver, `1` or `2` picks a form.
- **Arrays of constants looked up by a number known as it runs** stop the Adreno 830's compiler in some long passes ("relative
  address offset overflow"): two of eight entries, in LabPBR's metals, closed the game at every start of a Fold 7.
  Compare one by one instead. `compile_pack.py` refuses a pass with more of them than a phone has compiled (`TABLES_TRIED`).
- **A shader the driver refuses is tried once more as it is written**, not optimized (`light_grid/resolve.comp` and `motion.comp`
  need it on the Adreno 740 and 830). Never one of more than 64 KB: the Adreno 830's driver ends the game over those.
- **A driver may end the game over a shader**, with no error to catch. The renderer leaves the shader's name in
  `radiante/compiling.txt` while it compiles; after two starts in a row that ended there, `CompileCrashes` leaves ray tracing off and
  the game says so, until the driver or Radiante changes or the player asks for another try. `RADIANTE_AS_PHONE=1` with
  `RADIANTE_COMPILE_CRASH=surface.comp` plays it on a PC.
- **Barriers** take their tracing stages from `gpu::Device::tracingStages()`, never the ray tracing stage by name.
- **Full screen passes at 2520x1080 cost as much as rays.** The tone curve's histogram and the local tone read one pixel of
  several there (`sampleStep` in `tone_mapping_module.cpp`), and the guides nobody reads are not upscaled.
- **Building acceleration structures costs as much as tracing them.** The top level one is updated from the last frame's,
  1.2 ms instead of 4.0 at 222 MHz, and built anew every 120 frames or when more than one in 32 of its instances moved apart
  from the rest (`TlasBuilder::fitsLastFrame` in `gpu/as.cpp`). Those of entities are made for a quick build rather than a
  quick trace, as each lives for one frame (`render/entities.cpp`).
- **The device is always made.** Radiante makes Minecraft's own Vulkan device; where it cannot add what it needs, the
  device is made as Minecraft asked and the log says why (`[Support]` lines).

## Heat

What decides the speed of a phone after the first minutes is the clock it allows its GPU. A frame takes about 13 million
cycles on the Fold 7 at the screen's own size (840x360 to 2520x1080), 11 ms at its 1200 MHz; 9 million at three quarters of
its width and height, 6 at half. Warm, it allows 832 or 525 MHz; on its charger it went down to 222, and the same frame took
60 ms. An Adreno tells both, to the game as well: `/sys/class/kgsl/kgsl-3d0/max_clock_mhz` (allowed now) and `clock_mhz`
(running).

- **A number of pixels, not a share of the screen**, is what a phone draws the world with unless the player says otherwise
  (`OutputResolution.AUTO`): 1890x810, three quarters of the Fold's outer screen, which looks the same on so small a one.
  Opened, its inner screen (2184x1968) has 58 % more pixels, and three quarters of those were too much. Snapdragon GSR 1
  stretches it (`display/sgsr1.comp`,
  `output_upscaler.cpp`), in one pass: FSR 1's two took a tenth of the frame.
- `PhoneHeat.java` asks for 60 or 30 frames a second, the most that fits in four fifths of the allowed clock. Where not
  even 30 have fitted for ten seconds the picture gets smaller, down to 45 % of those pixels. It asks for less at once, and for
  more only after a minute, longer each time that proved too much. While something else holds the frames back it learns
  nothing: a rested GPU's clock made a frame look twice as dear. A phone that does not tell its clock starts at 30, and is
  judged by the frames it makes with its GPU busy. Keep the Phone Cool turns all of it off.
- `PhoneStart.java` brings Minecraft's own settings down once, at the first start: 6 chunks, 5 simulated, 60 frames a
  second. Its graphics preset gives a phone 16 chunks. A level of `QualityPreset` sets the same look on a phone as on a computer; only its chunks and
  the upscaler's step are a phone's own, as a computer's Low meant more chunks than that. A phone starts at Medium
  (`PhoneDefaults`). Try a change with these, not with settings of your own, and on both screens.
- **Memory** (`PhoneMemory.java`, told by the launcher): the picture is made smaller only where it has been short for six
  seconds, as a world that loads takes the last of it for a moment: to 70 % of its pixels, and to 45 % with less than 1000 MB
  left. It grows back once there has been some to spare for a minute.
- **The window's state** is not to be relied on. A launcher may say that the game was put aside and never that it is back,
  and Minecraft then holds itself to ten frames a second; what is touched counts as in sight (`BackgroundFramerateMixin`).
- **When a frame is shown** (`FramePace.java`, `gpu/display_timing.hpp`): held at 30 on a screen of 60, each frame has to stand
  for two refreshes. Shown as soon as it was done, 71 % did on a Galaxy Z Fold 7 and the others stood for one or three, and a
  turn looked uneven at a steady 30. With the moment told to Android (`VK_GOOGLE_display_timing`) 94 to 97 % do, for some
  17 ms from the frame to the screen. Frame times do not show this, as they are the same either way: look at
  `present2present` in `dumpsys SurfaceFlinger --timestats -dump`. `RADIANTE_NO_FRAME_PACE=1` leaves it off, to compare.
- **Another size is a rebuild of the pipeline**, so a rebuild has to be short and not be seen. It takes a quarter of a second
  on the Fold. Of the two and more it took, most went into the `[Build]` lines, which counted the process's memory regions
  before and after each of seventy pipelines (`memoryNow` in `gpu/diagnostics.cpp`; now once a second at the most). What the
  eye has got used to outlasts the pipeline (`Pipeline::keptBuffer`): starting over, the exposure flashed.
- `holdToPhone` in `fsr_upscaler_module.cpp` traces no more than half of the picture's width and height, nor more than 700 000
  pixels, whatever level is stored: at the screen's own size the Fold made five frames a second and was too hot to go on
  within a minute.
- Compare two versions by milliseconds times clock, never by milliseconds alone: with the clock read every few seconds beside
  the log, three runs at 525, 342 and 222 MHz came out at the same 11.1 ms.

## Building

`native/build-android.sh` builds `libprismrt.so` and installs it in the jar's resources; `./gradlew :fabric:build` then
packs it. It needs the Android SDK with NDK 28 and CMake, the Vulkan SDK, and shaderc for Android, which the NDK ships as
source:

1. Copy `<ndk>/sources/third_party/shaderc` somewhere writable and run there
   `ndk-build NDK_PROJECT_PATH=. APP_BUILD_SCRIPT=Android.mk APP_STL:=c++_static APP_ABI=arm64-v8a APP_PLATFORM=android-29 libshaderc_combined`.
   On Windows its last step, joining the libraries, fails: join `obj/local/arm64-v8a/*.a` with `llvm-ar -M`.
2. Set `SHADERC_ANDROID` to a folder with the result as `lib/libshaderc_combined.a` and, in `include/`, shaderc's
   `shaderc`, spirv-tools' `spirv-tools`, and the Vulkan SDK's `vulkan` and `vk_video` (the NDK's are older).

DLSS, FidelityFX and XeSS are left out. `PRISM_ENABLE_DLSS=OFF` puts `ngx_absent.cpp` in NGX's place.

## Trying it on a PC

`RADIANTE_AS_PHONE=1` makes a PC take what a phone gets, `RADIANTE_NO_OMM=1` leaves out opacity micromaps, which phones
do not have, and `RADIANTE_SGSR2=1` upscales with GSR 2. `RADIANTE_PACK_FOLDER=<name>` runs a pack in `radiante/` instead of
the jar's own, so a shader can be tried without a build. For the picture, that is nearly the phone; for the time it says
nothing.

What the log says, on a phone and on a PC:

| Setting | What it gives |
|---|---|
| (always, with ray queries) | `[Ray Query]` once a minute: the traced size, the frame rate, the GPU time of each module |
| `RADIANTE_GPU_PROFILE=1` | The same every five seconds, with the time of each pass |
| `RADIANTE_GPU_EXACT=1` | Waits between passes, so that a time is one pass's. On Adreno a mark still holds the time of the pass **before** it |
| `RADIANTE_PIPELINE_STATS=1` | `[Stats]`: the registers, the scratch memory and the instructions the driver gave each shader |
| `RADIANTE_IMAGE_PROBE=1` | `[Probe]`: the mean and the highest value of every shared image, what the light meter reads, and the images themselves in `radiante/probe/` |
| `RADIANTE_IMAGE_PROBE=series:1` | That image and the meter's cells of every report, numbered, to compare the light of two paths view by view (`series:17` on the desktop's) |
| `RADIANTE_PHONE_HEAT=1` | Holds the frame rate and the picture's size to the heat in scripted runs too, which otherwise have no limit. `[Phone]` lines say what it asks for and why |
| `RADIANTE_PHONE_GPU=<folder>` | Reads the clock from `max_clock_mhz` and `clock_mhz` in this folder: a PC, or a cool phone, that plays a hot one |

`[Build]` lines come before and after everything the driver compiles, with the memory left, and `[Frame]` lines name each
pass of the first two frames, so the last line says what ended the game.

Read the picture before the frame rate: a frame that is wrong is often fast. And read GPU times, not frames a second: a
client left alone for a minute is held at 30.
