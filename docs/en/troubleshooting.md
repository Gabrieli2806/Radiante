[← Back to index](README.md)

# Troubleshooting

Find your problem below. If none fits, see [Still stuck](#still-stuck).

**Contents:** [The log](#first-the-log) · [Start-up](#start-up) · [Upscalers](#upscalers) ·
[Frame generation, Reflex and HDR](#frame-generation-reflex-and-hdr) · [Picture and speed](#picture-and-speed) ·
[Linux](#linux) · [Still stuck](#still-stuck)

## First: the log

Everything Radiante and its renderer say goes to `logs/latest.log`, as lines with `Radiante` and `[native]`. Search
for those first. That one file is enough to report a problem.

## Start-up

### The game is on OpenGL

Radiante needs Vulkan. The "Radiante: Vulkan needed" screen offers **Switch to Vulkan**; restart afterwards. You can
also set the Graphics API to "Default" or "Prefer Vulkan" in Video Settings.

If Minecraft switched to OpenGL on its own after a failed start (or because two instances opened at once),
"Radiante: restart the game" says so. It only lasts that session: restart, one instance at a time.

### "Radiante: could not start"

The renderer did not start this time, usually because several Minecraft instances opened at once or video memory
ran short. Close the other instances and restart. If it repeats, the log says why.

### My GPU does not support ray tracing

"Radiante: ray tracing unavailable" means the GPU or driver does not report `VK_KHR_ray_query`. Check the
[requirements](getting-started.md#gpu) and update the driver. On Linux it also happens when the game runs on software
Vulkan (`llvmpipe`): see [Linux](#linux). You can keep playing on Minecraft's renderer.

A phone needs the same: see [Android](getting-started.md#android-experimental).

### "Radiante: safe mode"

When the GPU crashes (the driver resets, the game closes with a lost device) in two sessions in a row, the next one
starts in safe mode: a fresh install's settings (pipeline, built-in shader pack at its defaults) without frame
generation. Left alone, nothing of it is saved and your own settings come back at the next start. To change the
setting that crashes, change it in that session and press **Apply** (or choose a shader pack): safe mode ends and
what you applied is saved. A session that closes the game normally, or plays about ten minutes without a crash,
clears the count. If the crashes come back, turn off what you changed last (an upscaler, frame generation, a shader
pack) and update the driver. The count is in `radiante/gpu_crashes.properties`.

### Black world

Search the log for `[native]`: the renderer says what failed. An error repeated every frame shows once, with its
count. On Linux, see [Linux](#linux).

## Upscalers

| Problem | Cause and fix |
|---|---|
| DLSS is missing from the Upscaler list | DLSS is NVIDIA RTX only and comes with the graphics driver: update it. If there is a `radiante/dlss-custom` folder, delete it to use the driver's DLSS again. |
| XeSS is missing | Radiante does not come with it: [add its file](upscalers.md#adding-xess). It is Windows only, and on non-Intel GPUs the driver must pass XeSS's own check. |
| Ray Reconstruction cannot be turned off, or DLSS frame generation stops at 2x | That is all the driver's DLSS has. [Use a newer DLSS](upscalers.md#advanced-a-newer-dlss). |
| "Your graphics driver is too old for this DLSS", or on 1.5.0 and older a black sky, flickering or a world in bright green and blue | The NVIDIA driver is older than DLSS asks for. Update it; until then the game goes on with another upscaler. On 1.5.0 and older, choose FSR in Upscaler. |
| I had DLSS downloaded and now play with FSR | Your driver has no DLSS. Update it, or rename the folder `radiante/dlss` to `dlss-custom`. |

More in [Upscalers](upscalers.md).

## Frame generation, Reflex and HDR

- **Frame Generation says FSR on an RTX card:** the DLSS frame generation in NVIDIA's driver is too old to be used (310.2.1 in driver
  621.47). FSR makes the same 2x. For DLSS, [add NVIDIA's files](upscalers.md#advanced-a-newer-dlss).
- **Reflex does not show:** it needs an NVIDIA GPU and a recent driver (`VK_NV_low_latency2`).
- **HDR changes nothing:**
  1. Press **Apply**: HDR Output starts then, without a restart.
  2. Turn HDR on in Windows for that monitor (Settings → System → Display → HDR). Supporting HDR is not enough.
  3. If the setting says "On, but not running yet" after a restart, step 2 is the problem.

## Picture and speed

- **It runs slowly:** see [Quality and performance](quality-and-performance.md). Start with the Quality level, then
  the upscaler mode and the render distance.
- **The picture looks wrong after changing settings:** hold **Ctrl** and press **Rebuild Shaders** (bottom left of
  the settings) to apply and build the shaders again.
- **I want a fresh install's settings back:** **Reset to Defaults**, bottom left of the settings.
- **Distant Horizons terrain looks odd:** lower Distant Horizons' own distance and check again. See
  [Distant Horizons](distant-horizons.md).

## Linux

Radiante runs on Linux x86-64 with the same jar as Windows. It needs:

- **glibc 2.35 or newer** (Ubuntu 22.04, Debian 12, Fedora 36, Arch...).
- **Your GPU's real Vulkan driver:** NVIDIA's, or Mesa (RADV, ANV) with ray tracing. `vulkaninfo --summary` must
  show your GPU, not `llvmpipe`.
- **Java 25.**

DLSS works on Linux; XeSS does not (there is no Linux runtime).

### Flatpak launchers

Launchers installed as Flatpak (Prism, Modrinth...) run in a sandbox that must see your driver. On NVIDIA it needs
the GL extension that **exactly** matches the system driver:

```sh
cat /sys/module/nvidia/version                                       # e.g. 595.91.07
flatpak install flathub org.freedesktop.Platform.GL.nvidia-595-91-07 # dots become dashes
flatpak run --command=vulkaninfo <launcher-id> --summary             # check inside the sandbox
```

Repeat after every driver update. Non-Flatpak launchers need nothing extra.

### What the log says

| Log line | Meaning and fix |
|---|---|
| `Using graphics device: llvmpipe` | Not on the GPU driver. See Flatpak above. |
| `GLIBC_2.xx not found` | The distribution is too old. |
| `UnsatisfiedLinkError` | The renderer could not be loaded. Delete `libprismrt.so` from the game's `radiante/` folder and start again. |
| `FSR3 CreateContext failed` | A renderer built without the Linux fixes. Use a release build. |
| Closes right after `Enabling optional FeatureSet`, with no crash report | NVIDIA's DLSS library ran out of stack on Java's threads. Fixed in 1.5.0; on 1.4.0 and older add `-Xss4M` to the launcher's Java arguments. |

Wayland and X11 both work. If you see a black screen or flicker when switching windows, try the launcher on
X11/XWayland. Also check that the launcher runs the instance you think: Flatpak and non-Flatpak Modrinth keep
separate folders, and the log's `gameDir` shows which one is running.

## Still stuck

Ask on [Discord](https://discord.gg/DhBbAzugZ9) or open an
[issue](https://github.com/Gabrieli2806/Radiante/issues/new/choose) with your `latest.log`, GPU, system and loader.
Check the [open issues](https://github.com/Gabrieli2806/Radiante/issues) first.
