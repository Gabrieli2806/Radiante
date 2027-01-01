[← Developer docs](README.md)

# Radiante Flux: design

**Status: built, and Radiante's only ray tracer.** It took the place of Radiante PT, a path tracer on ray tracing pipelines that was
the default before 1.5.0 and was removed after it. "PT" below is that one: this page is the design Flux was built to and the
measurements that decided it, so parts of it still read as a plan. Open: an Ultra tier of its own, and everything under
[Platforms](#platforms) but Windows on NVIDIA.

## The goal

One tracer that runs from a phone to the fastest PC. A slow GPU gets the same light with fewer rays and pixels. A fast one
spends what is left on things a path tracer could not afford in play.

| | Radiante PT (removed) | Radiante Flux |
|---|---|---|
| Traces with | Ray tracing pipelines | Ray queries in compute passes |
| Runs on | PCs with ray tracing pipelines | Any GPU with ray queries, those PCs included |
| Light after the first bounce | Paths, ended early by a hash grid of radiance (SHaRC) | One ray, then a cache in the world |
| Cleaned by | Ray Reconstruction or NRD | Its own passes, or Ray Reconstruction |

It runs on PrismRT: acceleration structures, materials, textures, light grid, upscalers, frame generation, HDR. Flux is a
frame, not an engine.

### Rules

1. **Light converges to one answer.** What a place looks like once settled depends on the world, not on where the camera
   has been. At first it did ([Known faults](#known-faults-of-the-first-frame)).
2. **Tiers change how much, never what.** Every tier runs the same passes on the same data. A tier has fewer rays, a coarser
   grid or a pass left out, so a fix for one is a fix for all.
3. **What a GPU can do is asked, never guessed** from its name or its system.
4. **Nothing is allocated that no pass reads.**
5. **A number decides.** Each phase ends at a gate below. A step that misses it is changed or dropped, not shipped.

## What was measured

RTX 5070, output 1080p, GPU milliseconds a frame, 2026-12-26:

| Traced size | Radiante PT with Ray Reconstruction | Radiante Flux with GSR 2 |
|---|---|---|
| 640x360 | 5 to 9 | 1.0 to 1.2 |
| 1280x720 | 11 to 17 | 1.7 to 2.4 |
| 1920x1080 | 19 to 31 | 3.1 to 4.3 |

At 4K with DLSS Quality (2560x1403 traced) Flux's frame took 8 to 11 ms in two simple views, some 3.3 of it DLSS at
Performance. Error of the large-area light against an unfiltered Photo Mode reference, of 255: PT at 360p 1.1, PT at 1080p
3.0, Flux's frame at 1080p 4.9.

Only this GPU and one phone (Adreno 830) were measured. **AMD, Intel and older RTX cards are unknown.**

### Known faults of the first frame

| Fault | What is known |
|---|---|
| A room with a window comes out wrong | The settled light depends on what the camera saw before. In one run, the wall facing a window had a red to blue ratio of 0.81 when the camera came straight there and 1.81 after it had looked at the window, and stayed there. `flux_memory.glsl` learns only from what was in the picture, as a share of Minecraft's own light |
| How far that explains the error of 4.9 | **Open.** The pictures were tone mapped, with exposure of their own, and runs on different days differed threefold in brightness. Lifting the firefly clamp of `settle.comp` changed next to nothing, but in a run where the room was not dark, so it is not ruled out |
| A wall at night lit yellow with no lamp near | Seen once, not reproduced |
| 4K without an upscaler falls to 1 fps | It asks for 8.3 GB. See [Memory](#memory) |
| After a change in the settings the old pipeline's images stay | `ShaderPrewarm` keeps its finished job, whose closure holds the old shader pack. After DLAA at 4K, some 4.5 GB. On every branch, and with PT too. Read in the code, not yet confirmed by a fix |
| Missing | Caustics, light shafts under water, parallax, volumetric clouds, frost on glass, footprints; weaker contact shadows; grain in motion at 360p |

## Architecture

```mermaid
flowchart TD
    S[Scene: acceleration structures, materials, light grid] --> V
    V[1 Visibility: camera ray, what it passes through, the surface] --> D
    V --> G
    C[(Face cache: light on the world's faces)]
    D[2 Direct light: sun, lamps] --> R
    G[3 Gather: one bounce, mirrors] --> R
    G -- reads, asks for faces --> C
    U[4 Cache update: rays from the faces themselves] --> C
    C --> U
    R{5 Reconstruct} -->|own passes| F
    R -->|Ray Reconstruction| F
    A[Air, water, clouds] --> F
    F[6 Compose] --> P[Upscaler, tone mapping, post]
```

Each box is a group of small passes that leave their result in named images. A group can be replaced alone, and its result
looked at alone with a debug view.

### What decides what a GPU gets

| Question | Answered by |
|---|---|
| Can this GPU run it? | `tracingSupport` (`gpu/physical_device.cpp`): acceleration structures, ray queries, buffer device addresses, seven descriptor sets |
| How much does it do? | The settings, which quality levels and `AutoTune` choose ([tiers](#tiers)) |
| Is this a device that heats up or has little memory? | `TracingSupport::Phone`: heat, held size, order of rebuild |

It runs with DLSS, FSR, XeSS or GSR 2, whichever the GPU has.

### The face cache

The centre of the design, and the answer to rule 1. Two published systems have the same shape, a detailed gather on the
screen over a coarser cache in the world: AMD's [GI-1.0](https://takahiroharada.github.io/gi-1.0) and
[Lumen's surface cache](https://dev.epicgames.com/documentation/unreal-engine/lumen-technical-details-in-unreal-engine).
Minecraft makes it simpler: the world is made of faces on a grid, so a face's place *is* its key, with no hash and no
atlas. This is written from scratch; no code is taken from either.

- **An entry** is one side of one block: the light arriving there (not multiplied by the surface's colour), how much was
  gathered, and one point on the face with its normal to trace from. Entries sit in grids around the camera that go round as
  it moves, as `flux_memory` has today: every block near, 4x4x4 blocks further out, 16x16x16 on high tiers.
- **Asking.** A gather ray, a mirror ray or a cache ray that ends on a face reads its entry and marks it wanted, leaving
  where it hit.
- **Updating.** Each frame a fixed number of wanted entries, the least known first, get one ray to the sun, one to a lamp
  picked through the light grid, and one into the open that reads the cache where it ends. **This does not go through the
  picture**, so a face behind the camera gets its light like any other.
- **Why it settles on one answer.** Every update is one step of the light bouncing on, and each bounce keeps less than it
  got (no surface sends back everything). Such a sequence has one end, whatever it starts from. Minecraft's own light is
  only the first guess for a face never asked for, and its share fades as rays come in.
- **Change.** A placed or broken block, a lamp or a door marks the faces around it as barely known, so they follow within a
  few updates. An entry whose new rays keep disagreeing with it does the same by itself.
- **Not cached:** entities and anything that moves. They take the light of the entry nearest to where they stand.

At 64x32x64 blocks and six sides a level has 786,432 entries, 19 MB at 24 bytes. The cost is set by the budget of updates,
not by the scene: 65,536 entries a frame are under 200,000 rays, against some 500,000 for `flux_bounce` at 1080p, which took
0.15 ms on the RTX 5070. Shading and the update's own bookkeeping come on top and are not measured.

Risks: light through walls thinner than a block, stairs and other shapes that share a cell's side, and blotches where one
entry is a whole block of a lit edge. The gather ray at the visible surface hides most of the last; the first two need test
scenes before the gate.

### The gather and direct light

- One ray per *cell*, which is 2x2 pixels at low tiers and one pixel at high ones, ending in the cache. More rays per cell on
  Ultra. Contact shadows come from this ray, so its resolution is what sharpens them.
- Sun: one ray a pixel, with the wide edges smoothed as today.
- Lamps: one ray a cell through the adaptive light grid. High tiers pick from more candidates and shade more than one.
- Mirrors: what the mirror ray hits is lit from the cache, so reflections have full indirect light at no further ray. High
  tiers add a second mirror bounce and rough reflections.

### Cleaning up

**Ray Reconstruction** is the default where DLSS has it; Flux's own passes clean everywhere else, and where it is turned off. It wants unfiltered light and guides Flux does not fill (diffuse and specular albedo,
the mirror ray's length), so it is a variant of the passes `settle` and `smooth` and of `surface`'s outputs.

What smooths must not lose light. `smooth.comp` measures how far apart two cells are by the brighter of them: by its own
light a dim cell turned away one that had found the window, and a room lit by a window lost half its light. A pixel that is
turned from the sun is kept as `FLUX_NO_SUN` and not as lit, or the pixels beside it on another face take after it. And a
face's point (`fluxPackPoint`) stays on its own side of the sixteenths blocks are made of: rounded across one it lies in the
block beside it, and the corner glows with the daylight behind the wall.

### Memory

Images at the traced size take 787 bytes a pixel by the formats in `configs.json` and `ray_tracing.yaml`; growing the traced
size showed about 760. Flux itself needs 134.

| What | Bytes a pixel | Flux uses it |
|---|---|---|
| Outputs of the ray tracing module, 98 in each of 3 frame slots | 294 | 24 of the 98 |
| PT's own shared images (both ReSTIR reservoirs, clouds, fog record) | 192 | No |
| PT's images per slot (material state, post motion, blur, weather, clouds) | 168 | Weather; motion and blur when on |
| Flux's state, light, soft light, shade | 134 | Yes |

So:

1. **Only what is read is made.** The passes already declare what they read and write. An image no enabled pass or connected
   module reads is not created. At 4K without an upscaler this is worth up to 3.7 GB; Ray Reconstruction takes back the
   guides it needs. It helps PT as well, whose ReSTIR images exist with ReSTIR off.
2. **Images that do not outlive the frame share memory** where their passes do not overlap (VMA aliasing), after step 1.
3. **A finished prewarm lets go** of the pipeline it was made from.
4. **The settings know the size.** Before Apply, the memory a choice needs is compared with what `VK_EXT_memory_budget`
   reports free. A choice that does not fit is named as such, with the nearest that does.

## Tiers

A tier is a row of values for the same passes, chosen by `AutoTune` from a short measurement and changed by the player. The
milliseconds are targets for the whole frame on the GPU named, at its output size.

| | Mobile | Low | Medium | High | Ultra |
|---|---|---|---|---|---|
| Aimed at | Phones, 30 to 60 fps | Integrated GPUs with ray queries | RTX 2060 class, 1080p | RTX 5070 class, 1440p to 4K | The fastest, 4K |
| Target, GPU ms | 16 at full clock | 16 | 12 | 10 | 14 |
| Traced size | Held, up to 700,000 pixels | 540p to 720p | 720p to 1080p | DLSS or FSR Quality | Quality to native |
| Gather cell | 2x2 | 2x2 | 2x2 | 1 pixel | 1 pixel, 2 rays |
| Cache updates a frame | 4,096 | 8,192 | 32,768 | 65,536 | 131,072 |
| Cache grids | 2 | 2 | 2 | 3 | 3 |
| Mirror | 1 ray, sharp | 1 ray, sharp | 1 ray | 2 bounces | 2 bounces, rough |
| Water | Waves, absorption | The same | Caustics | Caustics, shafts | Caustics, shafts |
| Clouds | Flat | Flat | Volumetric, quarter size | Volumetric, half size | Volumetric, half size, on light |
| Parallax | No | No | Yes | Yes | Yes |
| Cleaned by | Own | Own | Own | Own or Ray Reconstruction | Own or Ray Reconstruction |

Values that fit in a uniform change live. A pass left out, or a define that changes its size, is a rebuild. The Mobile and Low
variants must stay within what Adreno's compiler takes ([Why so many passes](android.md#why-so-many-passes)): one ray query a
shader, nothing kept across it, under `FLUX_MAX_EXPANDED`. What does not fit, such as volumetric clouds at 45,000
instructions, is only compiled for the tiers that have it. `check_shaders.py` compiles every tier.

GPUs without ray queries stay unsupported.

## What it does of what PT did

All of it but three things, which went with PT when the owner chose to keep one tracer (2026-12-31): the settings that shared
out its rays (bounces, ReSTIR, checkerboard, hand samples), Photo Mode's reference picture (many paths a pixel with no
denoiser), and packs that replaced its own files or brought a ray tracing pipeline.

### Shader packs

Flux calls every hook of `radiante-pt@1`. Ten of them had to find a place in it:

| Hook | Where in Flux |
|---|---|
| `surface.glsl`, `weather_surface.glsl`, `footprints.glsl` | `surface.comp`, and the short form of what a gather or mirror ray hits |
| `direct_light.glsl` | `sun` and `lamps`, before the light is kept |
| `cloud_shadow.glsl` | `sun`, and the sun ray of a cache update |
| `water_waves.glsl`, `water_surface.glsl`, `underwater_fog.glsl` | `through.comp` |
| `glass_frost.glsl` | `through.comp` |
| `cloud_shape.glsl` | `clouds.comp`, `cloud_shade.comp` |
| `wind.glsl` | The wind pass, before anything is traced, and `motion.comp` |
| `ray_origins.glsl` | Every pass that starts a ray from a surface |

The signatures stay as they are, so packs keep working. A hook that changes light must also change what the
cache keeps, or a pack's look would end at the first bounce. A pack that replaces files only PT read is drawn without them and
the player is told so (`ShaderPackLibrary`), unless it names the feature `flux`.

## Platforms

| Platform | Needs | State |
|---|---|---|
| Windows x64 | Nothing more | Runs on NVIDIA. AMD and Intel untried |
| Linux x64 | Nothing more | Builds. Never seen in game with this frame |
| Android arm64 | Mobile tier | Runs on one phone |
| Windows arm64 | An arm64 build of PrismRT and a check of the driver | Later. The Adreno X1 is [reported to expose ray queries through Vulkan](https://www.anandtech.com/show/21445/qualcomm-snapdragon-x-architecture-deep-dive/3); not verified. DLSS and XeSS would be left out, as on Android |
| macOS | Vulkan ray queries, which Minecraft's way to Vulkan there must provide | Not possible unless that layer has them. We found [reports that MoltenVK lacks them](https://forum.derivative.ca/t/ray-pop-glsl-ray-query-compatibility-on-macos/909593) and nothing newer; check its extension list before planning. A Metal renderer of our own is out of scope |

A platform counts as supported when the gallery and a 30 minute session have run on it, not when it builds.

## Stability

- **Small shaders.** A mistake by a driver's compiler is contained in one pass, a cold compile takes seconds instead of
  minutes, and a lost device names the pass (`RADIANTE_GPU_CHECKPOINTS`).
- **A chain to fall back on:** the chosen settings, then the defaults, then Minecraft's own
  picture, each with its reason in the log and on screen.
- **Bounds in the shader**, not in the driver: every loop has a fixed end, every index is clamped, and light that is not
  finite is dropped before it reaches a history or the cache, where it would stay.
- **The renderer stays in C++.** The shaders, the SDKs and the driver are where the time and the faults are; a rewrite in
  another language would touch none of them.

## What a still picture needs

Faults that showed as trembling or boiling with the camera still. Each was a wrong word to the upscaler, or chance where order
was needed, and none shows in a single screenshot: film a still view (`burst=`) and map the jumps.

- **History marks** (the alpha of the specular albedo guide, read by `world/upscaler/bias_mask.comp`): 0.8 favours this frame,
  1 drops the history. Only a flame may drop it. Flux wrote 1 for whatever is thin, animated or behind smoke, and all of that
  trembled in a frame's bare noise.
- **Wind:** foliage has no last positions, its motion is worked out (`common/wind_motion.glsl`). Without it
  swaying leaves were said to stand still.
- **Light kept in cells** (the fog's grid, the face cache) cannot be cleaned by an upscaler, which sees a patch and not grain.
  Their rays go by a sequence that covers the cell evenly from look to look, never by `rand`, even with Ray Reconstruction,
  which wants white noise for what is a pixel wide.
- **A shadow's soft edge** is each pixel's own rays over sixteen frames (`sun_settle.comp`). Choosing how to smooth it by how far off
  what throws it is does not work: that distance is known in patches, and where one ended the edge was ragged.
- **A block that changes** (`WorldUBO.lightChanges`, `fluxChangedAgo`) throws nothing away: water that runs, a crop or a block
  placed rebuilds its section, and all the light within 14 blocks started over, with noise and a second of too much light from
  what stands in for an unknown face. Only a lamp that changes does that, and its faces still count as known. `live.py change`
  measures both.
- **What the player holds** goes with the player, so faces near it forget fast (`face_gather.comp`), but only as far as it is of
  the light they have. Forgetting for a torch that adds nothing by day left the water round the player in blotches.
- **Ground new to the picture** has one sun ray a pixel. While it has few, its share is the mean of the four by four pixels
  around, which have the sun shared out evenly among them, where the shadow's edge is wider than that.
- **Photo Mode's lens** is `camera.comp`'s: it writes the ray down (`FLUX_RAY`) and `fluxViewRay` reads it.

## Light that agrees with PT's

Found with small scenes of one lamp at a fixed exposure (`enable_auto_exposure` off), which showed in minutes what the large
views had hidden for days: with the eye adapting, a floor half as bright looks right.

- Lamps are looked for in the 27 sections around a surface where light is worked out for every pixel (`FLUX_GATHER_LAMPS`). In
  eight, their light ended in a straight line, and caves were dark.
- A Bedrock pack's metal is a share, not a yes or no: its gold is metal by half. `fluxMetal` is for what is all metal.
- Bedrock's height maps are shaded by `common/bedrock_height_normal.glsl`, never by the smooth map made of them.
- A ray that gathers light takes the tint of the glass it crosses (`fluxNotePane`). PT drops a lamp it finds behind glass, so
  there Flux is the brighter of the two, and right.

## What not to try again

Measured here on PT, on an RTX 5070:

| Technique | Result |
|---|---|
| ReSTIR for lamps, bounces and paths | Slower, and blotches or soft shadows behind Ray Reconstruction. The light grid with a few candidates did better |
| Shader execution reordering | Slower, and only for ray tracing pipelines |
| Two bounces on PT with today's cache | 20 to 25 % faster, rooms nearly black |
| A learned radiance cache (NRC) | HLSL only, under a licence that does not allow changing it |

Any of them may come back with a reason to expect another result in Flux, behind the same gates.

The corners lit for themselves (rays to the sun, a lamp and the open from whatever a gathering ray met within three blocks): half a
millisecond, and the error of a furnished room went from 4.0 to 3.9. More gathering rays change nothing either. What is left there
is colour, not detail.

## Judging it

The scenes and `err.py` of the comparison move from the scratch folder to `dev/smoke/` first. Light is compared **before tone
mapping** (`RADIANTE_IMAGE_PROBE`), one change at a time, with nothing else using the GPU.

| Test | Passes when |
|---|---|
| Same light whatever came before | Reached straight, after the window, after the pool and after far land, a view's large-area light differs by under 5 % |
| Close to the reference | Error in every scene no higher than PT's at the same GPU time, rooms and caves counted alone |
| Light goes out | A broken lamp's light under 10 % within half a second at 60 fps |
| Still and in motion | Flicker with the camera still, and error in the first 10 frames after a turn, no worse than PT with Ray Reconstruction |
| Memory | 4K without an upscaler under 3 GB for the renderer; back to the start within 5 % after ten changes of settings |
| Cold start | First compile under 15 seconds, window answering |
| Endurance | 30 minutes, a hundred trips through portals, no growth in memory, no lost device |

## Order of work

| Phase | What | Gate |
|---|---|---|
| 0 | The prewarm's memory, on every branch | Memory test |
| 1 | The tracer as a choice: capabilities, `Tracer`, tier, device class. Images made only when read. Comparison tools in the repository | PT's picture unchanged to the bit where the SPIR-V is; both tracers switchable in game |
| 2 | **The face cache** | Same light whatever came before; the room no worse than PT; the 1080p frame under 5 ms on the RTX 5070 |
| 3 | Water, haze, parallax, contact shadows | The gallery, scene by scene |
| 4 | Tiers and `AutoTune`; volumetric clouds | Each tier's target; the phone no slower than today |
| 5 | The ten hooks | Every example pack looked at in both tracers |
| 6 | Ray Reconstruction, Ultra | Better at equal GPU time, or left out |
| 7 | AMD, Intel, older RTX, Linux in game, NeoForge and Forge, the other version branches | The table under Platforms |
| 8 | A release with Flux as a choice, then the default | Every test above, and players' reports |

**Phase 2 decides.** If the room cannot be right under 5 ms, Flux stays the tracer of phones and slow GPUs, and phases 3 to 8
are not worth their work.
