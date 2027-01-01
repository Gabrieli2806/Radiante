[← Developer docs](README.md)

# How PrismRT works

For contributors who want to change the renderer. Playing needs none of this.

PrismRT is Radiante's native renderer: a C++ library (`prismrt.dll` on Windows, `libprismrt.so` on Linux) that
traces the Minecraft world with Vulkan ray tracing and hands the finished picture back to the game. It does not
create a Vulkan device of its own: it works on Minecraft's instance, device and queues, and its command buffers run
inside Minecraft's own submits.

Everything here is taken from the code. When this page and the code disagree, the code wins; the comments at the
top of each file are the most precise description of what it does.

## The big picture

```mermaid
flowchart LR
    subgraph Java["Java (common/src/main/java/com/g2806/radiante)"]
        M[Mixins: Vulkan instance and device creation]
        G[ChunkProxy, EntityProxy, PlayerProxy]
        T[TextureProxy, BufferProxy]
        P[Pipeline: pipeline.yaml, presets]
        R[RadianteRenderer]
    end
    subgraph Native["PrismRT (native/src/prism)"]
        D[gpu/instance, gpu/device]
        W[render/chunks, entities, world]
        U[render/textures, buffers]
        WP[render/pipeline: WorldPipeline]
        F[render/render_framework: Framework]
    end
    MC[(Minecraft's Vulkan device and queue)]
    M -- createMerged --> D
    G -- geometry --> W
    T -- uploads --> U
    P -- buildNative, live values --> WP
    R -- renderFrame --> F
    F -- "command buffers: upload, world, fuse" --> MC
    MC -- markSubmitted --> F
```

The Java side decides *what* to draw: it meshes sections into the renderer's PBR vertex format, collects entities,
stores the settings and describes the world pipeline (which modules, connected by which images). The native side
decides *how*: it owns the acceleration structures, the shaders, the modules and the frame slots.

### The JNI boundary

The entry points live in `native/src/prism/middleware/`, one file per Java class, named after it
(`com_g2806_radiante_client_pipeline_Pipeline.cpp` implements `Pipeline`'s `native` methods, and so on). Shared
rules are in `middleware/jni_support.hpp`:

- **Pointers and handles travel as `long`.** `jni::as<T*>(jlong)` and `jni::toLong(ptr)` convert both ways. A
  `VkImage`, a native struct Java laid out in off-heap memory (`Pipeline.buildNative(long params)`), a section
  slot index: all are longs.
- **No C++ exception may reach the JVM.** Every entry point runs its body through `jni::guard(subject, fallback,
  work)`, which logs the failure under `subject` and returns `fallback` instead.
- **Errors come back as text.** `RendererProxy.drainNativeErrors` / `drainNativeInfo` let Java pull what the native
  log collected and show it in game.

The library is loaded by `RadianteClient` with `System.load`, after the optional XeSS runtime.

### Living inside Minecraft's device

Instance and device creation are redirected into the native `createMerged` entry points, which add the ray
tracing, descriptor indexing and upscaler extensions to what Minecraft asked for and merge the feature chains.
Access to the graphics queue is serialised between Minecraft and the renderer (`gpu/queue_lock.*`, exposed to Java
as `RendererProxy.lockQueue` / `unlockQueue`).

## Frame lifecycle

The renderer's frame loop runs *inside* Minecraft's. `Framework` (`render/render_framework.*`) owns a ring of
**frame slots** (`FrameworkContext`). Each slot holds three command buffers, executed in this order:

| Command buffer | What it records |
| --- | --- |
| `uploadCommandBuffer` | texture and buffer uploads, BLAS builds and compactions |
| `worldCommandBuffer` | the world pipeline: TLAS build, ray tracing, denoise, upscale, tone map, post |
| `fuseCommandBuffer` | the blit of the traced picture into Minecraft's target, frame generation capture, the traced depth written into Minecraft's depth texture |

One frame, step by step:

```
 acquireContext()
   ├─ pick next slot, waitForPreviousSubmit()        (Minecraft's timeline semaphore)
   ├─ gpu::retire::openSlot(slot)                     destroy what this slot retired last time round
   ├─ begin command buffers
   └─ resetFrame() on buffers, textures, world, chunks, entities
 renderFrame(target, w, h, traceW, traceH, format)
   ├─ size or settings changed?  → swapchain reconstruct + recreate()
   ├─ performQueuedUpload() for textures and buffers
   ├─ WorldPipelineContext::render()                  every module records its work
   ├─ recordAfterWorld(): frame generation capture, fuseInto(target), McDepth write, HDR note
   └─ end command buffers → return [upload, world, fuse]
 Minecraft executes them in its own submit
 markSubmitted(timeline, value)                       the slot remembers which submit holds it
```

`renderFrame` takes two sizes: the target's (`width x height`) and the trace size (`traceWidth x traceHeight`).
They differ for the extra views some mods draw between the main ones (Vivecraft's handheld camera, telescopes);
keeping them apart avoids rebuilding the pipeline every time the views alternate.

The same split carries the **output resolution** setting (`OutputResolution`, `Options.outputResolution`): Java hands
over a trace size below the window's (1080p in a 4K window, say), so the whole world pipeline (tracing, denoising,
upscaling, post) works at that size, and a size change rebuilds it as a window resize does. In `recordAfterWorld`, a
picture smaller than the target is brought to the target's size by `OutputUpscaler` (`render/output_upscaler.*`): FSR 1
EASU then RCAS, compiled from the FidelityFX SDK's own headers (`shader/display/fsr1_easu.comp`, `fsr1_rcas.comp`),
then copied into Minecraft's target, which draws its HUD over it at full resolution. Frame generation and HDR output
take that upscaled picture as the world fused into Minecraft's image; the traced depth for Minecraft's overlays is
point sampled to the target's size by `mc_depth.comp` as before. At the native size none of this runs. F3 shows the
pass as `output_upscale` and the upscaler line names both sizes.

Every frame and every rebuild holds `Framework::recreateMtx()`. Anything that changes what a frame reads (a live
setting, a rebuild) takes the same lock, so changes always fall between two frames.

### Rebuilds

`Framework::recreate()` rebuilds the frame slots' work and the world pipeline for the current size and blueprint.
Before it starts it:

1. cancels and joins any background shader prewarm (it holds the old pipeline's objects);
2. submits what the current frame already recorded (uploads, structure builds) on its own, so no chunk is left
   with an acceleration structure that was never built;
3. waits for the queue, then rebuilds; the driver's pipeline cache is saved when the rebuild ends.

A failed rebuild sets `lastRebuildFailed()`; the renderer then has no world to draw until a later rebuild succeeds, and
Minecraft draws it meanwhile (`PipelineCompile.handsWorldToVanilla`). When the upscaler turned out not to be there, the best
pipeline without it takes its place (`PipelineBuild.leaveMissingUpscaler`), for this session.

A rebuild never runs inside a frame on the render thread. Cold, compiling every
pass can take from seconds to a minute or more, and the render thread would answer no window messages meanwhile, so
Windows would mark the game "not responding". `PipelineCompile` (Java) does
instead:

- before every world frame (`RadianteRenderer.record`) it asks `RendererProxy.rebuildPendingFor(w, h)` whether
  the frame would rebuild. If so, it starts `warmUpPipeline(w, h)` on a worker thread of its own, below normal
  priority (`prism::enterYieldingThread`, inherited by the threads the compile starts);
- the frame waits for that build up to 3 s while pumping window events. Warm caches build within that time, and the
  frame is traced as before. A longer build hands the world to Minecraft (`isRayTracingEnabled()` is false while
  `handsWorldToVanilla()`) and shows a progress toast. Ray tracing comes back by itself once the build is done;
- the texture calls the renderer would make meanwhile (`TextureProxy`) wait for the build's lock, so they are kept
  in Java, coalesced by place, and replayed in order when it ends;
- at shutdown the device is not destroyed under a running build: `RadianteRenderer.close()` waits for it a few
  seconds, then leaves the device alone.

The start-up warm-up (`PipelineWarmUp`) and `ApplyingSettingsScreen` start their builds the same way. The SPIR-V
cache files and the driver's pipeline cache end with a checksum: a file cut short or damaged is compiled again
rather than handed to the driver.

## The GPU layer (`native/src/prism/gpu`)

A thin layer over Vulkan: buffers and images allocated through VMA, command buffers, descriptor tables, pipelines,
shader binding tables and acceleration structures. Most classes derive from `SharedObject<T>` and are held by
`std::shared_ptr`.

### Resource lifetime: `gpu::retire`

Frames are recorded while earlier ones still run, so an object dropped while recording frame N may still be in use
by the frames before it. Instead of each owner keeping old objects alive by hand, destruction goes through
`gpu/retire.*`:

- `retire::later(fn)` queues `fn` in the list of the slot that is open now;
- `retire::openSlot(slot)` runs that slot's list when the slot comes round again, after `acquireContext` has waited
  for the GPU work it held;
- `retire::drain()` runs everything, only once the device is idle (rebuilds that wait for it, shutdown);
- `retire::configure(n)` is called when the number of slots changes; what was queued becomes orphans run at the
  next drain.

It is thread safe, and the closures run outside its lock, because a destructor may retire more objects.
`FrameResourceRetainer::retain(ptr)` is the shorthand for "keep this `shared_ptr` alive until no frame can use it".

### Tracked image state and `CommandBuffer::sync`

Each `gpu::Image` carries an `ImageState`: the layout, pipeline stages and accesses of its last use. A pass does not
write barriers by hand; it declares how it is about to use its images:

```cpp
commandBuffer->sync({
    {radiance, gpu::ImageUsage::StorageWrite, 0, /*discard=*/true},
    {normalRoughness, gpu::ImageUsage::Sampled},
});
```

`sync` emits one barrier for all of them, each waiting only on what that image was last used for. Reads after reads
in the same layout get no barrier at all. `discard` lets the transition drop contents about to be overwritten.
`ImageUsage::General` is for images handed to code that is not ours (DLSS, FSR, XeSS). Code that transitions
an image itself writes the new layout through `Image::imageLayout()`, which also marks the state as "all earlier
work", so the next tracked use waits on everything. Buffers and acceleration structures use
`CommandBuffer::memoryBarrier`.

### Descriptors

`DescriptorTableBuilder` (`gpu/descriptor.*`) declares sets and bindings and builds a `DescriptorTable` (sets,
layouts, pipeline layout and push constant ranges). Every set without a dynamic buffer is created with
`UPDATE_AFTER_BIND`, `UPDATE_UNUSED_WHILE_PENDING` and `PARTIALLY_BOUND`: it can be rewritten while a frame that
uses it is in flight, and bindings a pipeline never reads may stay unwritten. That is what lets textures and
per-frame resources be rebound without stalling.

## Acceleration structures

All structure code is in `gpu/as.*`, used by `render/chunks.*`, `render/entities.*` and the ray tracing module's
`submodules/world_prepare.*`.

### BLAS per section

Every loaded section of the world is a slot in the section grid (`Chunks`). Java hands over a section's geometry
with `ChunkProxy.rebuildSingle`; the calling thread copies it, builds its lights and packs indices, positions and
materials into **one buffer per section**, so rebuilding a section frees exactly its own memory.

- **Near-player rebuilds** (`important`) are built straight away with `PREFER_FAST_BUILD` and swapped in by the next
  frame.
- **The rest** wait in a queue and are built in batches alongside the frames. A batch's uploads, structure builds
  and compacted-size queries go to the GPU in one submission with its own fence (on the secondary queue when it
  shares the main queue's family); its sections are swapped in once that fence signals. Batch size follows a small
  per-frame time budget measured on the render thread.
- Batched sections are built with `PREFER_FAST_BUILD | ALLOW_COMPACTION`. Once the compacted size is known,
  `Chunks::compactFinishedBlases` copies each one into its own, smaller structure, ahead of the TLAS build. A compaction is skipped
  if the slot was rebuilt or dropped meanwhile.
- Builds are versioned: a slot only swaps in a build newer than the one it shows, so a slow build never replaces a
  later one.

### BLAS per entity

Dynamic entities (`render/entities.*`) are packed per frame into a persistent ring (`swapchain + 1` slots, so both
frames in flight and last frame's motion-vector history stay untouched) of shared index, position, material, entity
light, BLAS storage and BLAS scratch buffers that only grow (`BlasBatch::placePersistent`), paying no VMA buffer or
staging allocation on steady frames. Entity lights are written straight into the current frame's `WorldUBO` when built,
without a one-frame delay. Stationary block entities and vanilla clouds keep dedicated buffers and structures in the
static cache.

### TLAS

`gpu::TlasBuilder` is one per frame slot. Each frame it is cleared, receives one instance per section and entity
(`add(transform, customIndex, mask, sbtOffset, flags, blas)`), writes the instances straight into mapped memory and
records a build with `PREFER_FAST_TRACE`. Its instance, storage and scratch buffers only grow, so a normal frame
allocates nothing; the returned structure is the same object until it has to grow.

**Update vs rebuild:** the TLAS is rebuilt every frame (no refit). A changed section or entity gets a new BLAS; the
one exception is wind (below). What is cached is the work around the TLAS: `WorldPrepare` keeps the section
instance list (`chunkCache_`) and only rebuilds it when the grid's content version changes.

### Wind: refit foliage

With the pack's Wind setting on, Java gives every vertex of leaves, grass, flowers, vines and water plants a wind
code (`BlockKinds.setWind`, `PBRVertexWriter.wind`, carried in `PBRVertex::postBase.x`): its kind and how far it is
from where the plant is held. A geometry with such vertices is packed with float positions (the code in their fourth
component, read by the shaders as `PositionVertex::pad0`) and a copy of them at rest, and its section's BLAS is built
with `ALLOW_UPDATE` and left uncompacted. Every frame `Chunks::recordWind`, ahead of the TLAS build, takes the
sections within 48 blocks of the camera, moves their foliage from rest with `world/wind/wind_displace.comp` and refits
their structures in place (`gpu::recordBlasUpdates`); sections that leave that reach go back to rest once. The field
itself is `shader/util/wind.glsl`, which the ray tracing passes also evaluate, at this frame's and the last frame's wind
time (`WorldUBO.windTime`, `windStrength`, `windWeather`), for the motion vectors of what it moved. With Wind off no
section carries a code, and nothing is moved or refit. F3 shows the pass as `wind`.

## Pipelines

Everything is a compute or graphics pipeline: rays are traced with ray queries inside compute shaders, so there are no ray
tracing pipelines and no shader binding tables. All of them go through the device's `VkPipelineCache`
(`Device::pipelineCache`), saved to a file at the end of a rebuild and when the device goes.

What a ray hits is told by tables instead of hit shaders: `WorldPrepare` uploads, per geometry, its hit group's number
(`RayQueryGroups`), and the passes shade by it (`FLUX_GROUP_` in `world/flux/`).

### Shader compilation and prewarm

Pack shaders are GLSL compiled at runtime (`shader_pack/shader_compile.cpp`). Every compile is keyed by everything
it gets (sources and defines) and stored in a SPIR-V cache under `cache/shaders` in the mod's folder.

`ShaderPrewarm` (`render/shader_prewarm.*`) compiles, on a background thread while the game keeps drawing with its
current pipeline, the shaders that a pipeline with new settings will need. Nothing it
makes is used: it only fills the SPIR-V cache, so the rebuild that follows takes a fraction of a second.
One job runs at a time; starting another cancels the running one. Java drives it with `Pipeline.prewarmNative` and
polls `Pipeline.prewarmStatus` (state, shaders done/total).

## The ray tracer: Radiante Flux

The built-in pack is `radiante-pt`, in
`native/src/shader/world/ray_tracing/internal/radiante-pt/`. It is installed as a zip next to the library and
loaded as a shader pack, like any external one. Its id is from Radiante PT, the path tracer it held up to 1.5.0; packs
extend it by that name, so it stays.

The frame is a chain of small compute passes in `world/flux/`, each with one ray query at most, that leave what they
found in images for the next ones. `configs.json` lists them (`"passes"`) and the order they run in (`"execution"`). The
design and why there are so many are in [Radiante Flux](flux.md); the table of passes is in [Android](android.md#the-frame).

| Folder | What is in it |
| --- | --- |
| `world/flux/` | the passes, and what they share (`flux_*.glsl`) |
| `common/` | how things look: atmosphere, water, block light, clouds, rain, glow, LOD coverage |
| `pt/` | pieces from the path tracer the passes still use: descriptors, fog and exposure, what a pack's hooks see of a surface |
| `hooks/` | the hook points shader packs replace |
| `light_grid/`, `sky_cube/`, `trans_lut/`, `post_render/` | the lamps' light grid, the sky, and the passes after the upscaler |

Generic helpers (LabPBR, sampling, ray cones) are in `native/src/shader/util/`.

### Measuring

F3 shows the GPU time of the world pipeline, averaged over 60 frames, with its larger stages
(`Radiante GPU: 3.98 ms · Flux (prepare 0.26, lamps 0.51, DLSS 1.74, ...)`), from timestamp queries (`render/gpu_profiler.*`).
With the environment variable `RADIANTE_GPU_PROFILE` set, every stage is also logged every 300 frames
(`[gpu profile]`).

## Upscaling and post

The world pipeline is a chain of **modules** (`render/modules/world/`), each a `WorldModule` with a per-slot
context. Java assembles one of a few presets (`PresetAssembly.assemble`):

```
 DLSS:    ray_tracing ─▶ dlss          ─▶ tone_mapping ─▶ post_render
 FSR:     ray_tracing ─▶ fsr_upscaler  ─▶ tone_mapping ─▶ post_render
 XeSS:    ray_tracing ─▶ xess_sr       ─▶ tone_mapping ─▶ post_render
 Native:  ray_tracing                  ─▶ tone_mapping ─▶ post_render
```

The ray tracing module writes the guide buffers the later stages need (`modules/ray_tracing.yaml`): radiance,
diffuse and specular albedo, normal/roughness, motion vectors, linear and first-hit depth, specular hit depth. One nobody reads is made one texel
large. The preset names in the code still say NRD, the denoiser of the old tracer: players' files and settings codes hold
them.

- **DLSS** (`dlss/`): DLSS Super Resolution and Ray Reconstruction through NGX. With Ray Reconstruction Flux hands its light
  over as traced (`flux_raw_light`, set by `PipelineBuild.valueForBuild`), and DLSS cleans it; without, Flux cleans its own.
  The libraries are the NVIDIA driver's, or the player's in `radiante/dlss-custom` (`ngx_answers::customFolder`). A driver
  brings Ray Reconstruction alone, so `Pipeline.isDlssSuperResolutionAvailable` is asked apart. What NGX answered is kept
  in `cache/ngx.txt` for the next start.
- **FSR** (`fsr_upscaler/`): FidelityFX upscaler (`PRISM_ENABLE_FFX_UPSCALER`).
- **XeSS** (`xess_upscaler/`): Intel XeSS SR (`PRISM_ENABLE_XESS`, needs `extern/xess`). `prismrt.dll` is linked to
  `libxess.dll` delay-loaded: the player adds that file to the `radiante` folder, and without it the module is not there.
- The `shader/world/upscaler/*.comp` passes bring motion vectors, depth and normals to the output size for the
  upscalers.
- **Tone mapping** (`tone_mapping/`): histogram exposure (`hist.comp`, `exposure.comp`), bloom down/up, the tone
  curve, a Bedrock-style curve (`bedrock_hist.comp`, `bedrock_curve.comp`), and local tone mapping
  (`local_tone.comp`: a guided filter of the log luminance at an eighth of the size, which the tone mapping pass uses
  to bring each part's surroundings towards the picture's mean before the curve). Writes a 16-bit float output matching
  SDR up to the highlight knee and extending highlights to the display's peak while HDR output (`render/hdr_output.*`)
  is active.
- **Post render** (`post_render/`): turns first-hit distances into depth, copies the tone-mapped 16-bit float image out
  and runs the pack's `post_render` stage: stars, depth of field, motion blur and the pack's post grade, keeping HDR
  headroom through to `HdrOutput::compose`. Text, name tags, particles and rain are traced
  in the world, not drawn afterwards.

Nothing is downloaded, by the stores' rules: a file Radiante needs is in the jar, is the driver's, or is added by the player.

Frame generation (DLSS or FSR) and Reflex live in `render/framegen/`, after the world pipeline.

**The size of a frame** may change from one to the next (Automatic Resolution, `render/traced_size.hpp`). The images at the
render size are made once, as large as the upscaler's mode asks for, and a frame is traced in the part of them that starts at
their first corner: `WorldUBO.tracedSize`, which the ray tracing module writes as it starts a frame (`traced_size::begin`).

- A pass of Flux takes the size from `fluxSize()`, never from `imageSize(outputImage)`, and dispatches by `RENDER_WIDTH` and
  `RENDER_HEIGHT`, which are the traced size in a dispatch and the whole one where a texture is made.
- What is looked up in last frame's images is looked up at last frame's size: `fluxInLast` for a place, `fluxSizeBefore` for
  the edges.
- After the ray tracer, `traced_size::now()` says how much of its inputs an upscaler reads. What is sampled at the render size
  later (the weather layer, the stars' clouds) is scaled by `tracedSize.zw` and held half a pixel inside.
- An upscaler says how small it goes (`traced_size::allow`); without that the size never moves. Photo Mode's pipeline and packs
  whose own compute shaders or hooks ask an image for its size are always given whole ones.
- Ray Reconstruction draws the first frame at another size wrong (darker, unsteady), so that frame goes through it twice.
- `TracedSizeControl` picks the size from the GPU's own time for a frame, which a frame limit or a busy CPU do not change. Its
  rules are checked offline (`traced_size_control_test`). `traced=<percent>` in a dev script holds a size by hand.

## Settings: what applies live and what rebuilds

### `pipeline.yaml` and module configs

Each module's images and attributes are declared in `common/src/main/resources/modules/*.yaml`
(`outputImageConfigs`, `inputImageConfigs`, `attributeConfigs` with name, type and default). The player's pipeline
is stored in `pipeline.yaml` in the mod's folder (`Pipeline.PipelineConfigStorage`): the mode (`PRESET` or custom),
and per module the attribute values. `Pipeline.buildNative(long)` lays that out in native memory as
`WorldPipelineBuildParams`; the native side keeps it as the **blueprint**, so a resize or vsync change can rebuild
without asking Java again.

A shader pack declares its own attributes in `configs.json`, each with a type, a default and a `define` (a macro,
a template such as `"uint(X)"`, or per-value variants).

### Live values: `Pipeline.setRuntimeAttribute`

When the player changes a setting, Java (`Pipeline.pushRuntimeChanges`) first tries to apply it live:

```
 setRuntimeAttribute(name, value)            under recreateMtx
   ├─ module other than ray_tracing?  → WorldModule::setRuntimeAttribute
   │      (tone_mapping, post_render implement it)
   ├─ else shader pack attribute marked "runtime": true?
   │      → ShaderPack::setRuntimeAttribute → slot + packed vec4
   │      → Buffers::setPackParam(slot, value)   (outside the lock)
   └─ anything else → false → Java marks a structural change → full rebuild
```

A value applied live is also written into the blueprint, so the next rebuild keeps it.

**`WorldUBO.packParams`** is an array of `PRISM_PACK_PARAM_COUNT` (256) `vec4`s near the end of the world uniform, after everything Java writes
(`native/src/common/shared.hpp`). For a `"runtime": true` attribute, the shader pack loader does not compile the
value in: the define becomes a read such as `int(worldUBO.packParams[N].x)` or `vec3(worldUBO.packParams[N].xyz)`.
The shader text is then the same for every value, nothing recompiles, and the SPIR-V cache stays valid. Bools,
ints, floats and vec3 fit; anything else must be compiled in.

What needs a rebuild:

- any pack attribute without `"runtime": true` (it changes a define, so shaders recompile);
- `tone_mapping`'s `bloom_enable` (it decides which images and pipelines exist);
- the preset, upscaler, shader pack or any module change;
- a pipeline whose last rebuild failed.

Rebuilds that change shaders are usually preceded by a prewarm, so the wait is short.

## Building

The native build is CMake (`native/CMakeLists.txt`). The scripts are the usual entry point:

- **Windows:** `native/build-windows.bat` (Visual Studio 2026 or its Build Tools, x64). Builds into `%RADIANTE_BUILD_DIR%`
  (default `C:\rtb\radiante`) and installs `prismrt.dll` and the shaders into the mod's resources.
- **Linux:** `native/build-linux.sh` (cmake, ninja or make, g++ 13+, Vulkan SDK with `VULKAN_SDK` set). Builds into
  `native/build/linux-release` by default and installs `linux-x64/libprismrt.so`. Extra arguments go to CMake.

Both pass `-DUSE_AMD=ON`. Options:

| Option | Default | Effect |
| --- | --- | --- |
| `PRISM_ENABLE_FFX_UPSCALER` | ON | FidelityFX upscaler |
| `PRISM_ENABLE_XESS` | ON | XeSS; turned off with a warning when `extern/xess` is missing |
| `USE_AMD` | ON | AMD specific optimisations and features |

Fixed shaders (`native/src/shader/**` outside `world/ray_tracing/internal`) are compiled to SPIR-V at build time
with `glslangValidator`; built-in packs are zipped and installed under `shaders/world/ray_tracing`. Pack shaders are
compiled at runtime.

**Any change under `native/` needs a native build**, including pack shaders, since the pack is installed by the
build. The build output is not in git, so build again after switching branches too. Full instructions, the DLSS SDK
step and CI are in [Building and releasing](building.md).

## Source map

| Path | Responsibility |
| --- | --- |
| `native/src/prism/middleware/` | JNI entry points, one file per Java class; `jni_support` |
| `native/src/prism/gpu/` | Vulkan layer: device, VMA, buffers, images, command buffers and `sync`, descriptors, pipelines, acceleration structures, `retire`, queue lock, diagnostics |
| `native/src/prism/render/render_framework.*` | frame slots, `renderFrame`, `markSubmitted`, `recreate` |
| `native/src/prism/render/renderer.*` | the `Renderer` singleton that holds the subsystems |
| `native/src/prism/render/pipeline.*` | blueprint, `WorldPipeline`, module registry, prewarm entry |
| `native/src/prism/render/chunks.*`, `entities.*`, `world.*` | section grid and its BLAS, entities, the world as a whole |
| `native/src/prism/render/textures.*`, `buffers.*`, `emission.*` | atlases and materials, uploads and the world uniform, emissive light lists |
| `native/src/prism/render/shader_prewarm.*` | background compile into the caches |
| `native/src/prism/render/hdr_output.*`, `mc_depth.*`, `gpu_profiler.*` | HDR output, traced depth for Minecraft's overlays, GPU timings |
| `native/src/prism/render/output_upscaler.*` | FSR 1 upscale of a lower output resolution to the window |
| `native/src/prism/render/framegen/` | frame generation (DLSS, FSR), present thread, Reflex |
| `native/src/prism/render/modules/world/` | the world pipeline modules |
| `…/ray_tracing/` | the ray tracing module, `submodules/world_prepare` (TLAS and its tables) |
| `…/shader_pack/` | pack loading, attributes and defines, runtime values, execution scripts, shader compile |
| `…/dlss/`, `fsr_upscaler/`, `xess_upscaler/` | the upscalers |
| `…/tone_mapping/`, `post_render/` | exposure, bloom, tone curve; post passes |
| `native/src/prism/util/` | logging, background threads, parallel helpers |
| `native/src/common/` | structs shared by C++ and GLSL (`shared.hpp`: `WorldUBO`, `packParams`), singletons |
| `native/src/shader/` | fixed shaders: display, tone mapping, upscaler helpers, `util/` |
| `native/src/shader/world/ray_tracing/internal/radiante-pt/` | the built-in pack: `configs.json`, `world/flux/`, `common/`, `pt/`, `hooks/`, post passes |
| `common/src/main/java/com/g2806/radiante/client/proxy/` | Java side of the JNI calls |
| `common/src/main/java/com/g2806/radiante/client/pipeline/` | presets, `pipeline.yaml`, live values, prewarm |
| `common/src/main/resources/modules/` | module image and attribute declarations |

## Debugging tips

- **Environment variables** (read once by the native side):
  - `RADIANTE_DEV_PROFILE`: CPU timings of `renderFrame` per phase, printed for frames slower than 25 ms and as
    averages every 300 frames; also profiles world preparation.
  - `RADIANTE_GPU_PROFILE`: GPU timings per pass (`render/gpu_profiler.*`).
  - `RADIANTE_GPU_CHECKPOINTS`: GPU checkpoints, to see how far the GPU got when a frame never completes.
  - `RADIANTE_AFTERMATH`: the path of the Nsight Aftermath SDK's `GFSDK_Aftermath_Lib.x64.dll` (it ships in Nsight
    Graphics under `SDKs/NsightAftermathSDK`, and is not part of Radiante). A lost device then leaves a crash dump and the
    driver's shader debug information in `RADIANTE_AFTERMATH_DIR`, or `aftermath/` in the game folder: page fault or hang,
    the faulting address and access, and the shaders that were running. Decode it with the SDK's
    `GFSDK_Aftermath_GpuCrashDump_GenerateJSON` or open it in Nsight Graphics. The driver tracks more while it is on, so
    frame times measured with it are not comparable.
  - `RADIANTE_AS_PHONE`: a PC takes what a phone gets ([Android](android.md#trying-it-on-a-pc)).
  - `RADIANTE_DLSS_FAILS`: DLSS is offered and does not work, to see the game go on with another upscaler: `create`
    (cannot be made), `old` (the driver is too old for it), `old_rr` (too old for Ray Reconstruction alone) or `frames`
    (made, and every frame refused). Delete `radiante/cache/ngx.txt` afterwards: `old` is remembered there.
  - `RADIANTE_NO_DLSS_FG`: do not ask NGX for DLSS frame generation's device extensions (it is only asked of NVIDIA
    GPUs from Ada on anyway).
  - `RADIANTE_FRAME_GENERATION`, `RADIANTE_FG_DUMP`, `RADIANTE_FG_SHOW_GENERATED`: frame generation debugging.
- **Hangs:** a watchdog in `render_framework.cpp` reports, when Minecraft stops handing frames over, how far the GPU
  got through the last submit and what the queue is doing, on stderr as well as the log.
- **Validation:** build the mod with `-PvulkanValidation` for the validation layers and debug labels.
- **Settings that should be live but rebuild:** turn on debug logging in the options; Java logs
  `[settings] <name> not applied live; rebuilding` for each one.
- **Stale native build:** if a shader or C++ change seems to do nothing, check the time of `prismrt.dll` and build
  again (clean first if the clock moved backwards).
- **Image barriers:** if a pass reads garbage, check that every image it touches goes through
  `CommandBuffer::sync` with the right `ImageUsage`, and that code passing images to third-party SDKs marks them with
  `imageLayout()` afterwards.
