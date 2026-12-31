[← Back to index](README.md)

# Upscalers, frame generation and Reflex

Radiante traces the world below screen resolution and an upscaler brings it to full size. FSR is built in, and DLSS comes
with the NVIDIA graphics driver. Radiante downloads nothing.

| | FSR | DLSS | XeSS |
|---|---|---|---|
| Where it comes from | Built in | Your NVIDIA driver | A file you add ([how](#adding-xess)) |
| GPU | Any | NVIDIA RTX | Intel Arc recommended; others if the driver passes XeSS's check |
| System | Windows, Linux | Windows; on Linux if the driver brings it, or [with NVIDIA's files](#advanced-a-newer-dlss) | Windows |
| Upscaler setting | FSR | DLSS | XeSS |
| Frame generation | 2x | With [NVIDIA's files](#advanced-a-newer-dlss): 2x on RTX 40, more on RTX 50 | — |

The **Upscaler** list only shows what works on your computer. The choices themselves (and Native, without an upscaler)
are described in the [Quality section](settings/quality-and-upscaling.md#the-upscalers).

## DLSS from the driver

There is nothing to install or choose: with a recent NVIDIA driver, DLSS with Ray Reconstruction works from the first start.
If DLSS is not in the list on an RTX card, update the driver first.

| What the driver brings | |
|---|---|
| Ray Reconstruction | Yes |
| Frame generation | Not yet: what driver 621.47 brings is too old to be used. FSR's takes its place |
| DLSS without Ray Reconstruction | No: **Ray Reconstruction** is not in the settings then |

## Advanced: a newer DLSS

You can have Radiante use DLSS files of your own in place of the driver's: a newer version, more frame generation on RTX 50,
or DLSS without Ray Reconstruction.

1. Get the files from [NVIDIA's DLSS repository](https://github.com/NVIDIA/DLSS), folder `lib/Windows_x86_64/rel` (Linux:
   `lib/Linux_x86_64/rel`).
2. Close the game and make the folder `radiante/dlss-custom` inside the game's folder.
3. Copy the files there:

   | File (Windows) | File (Linux) | What it is |
   |---|---|---|
   | `nvngx_dlssd.dll` | `libnvidia-ngx-dlssd.so.*` | Ray Reconstruction |
   | `nvngx_dlss.dll` | `libnvidia-ngx-dlss.so.*` | DLSS without Ray Reconstruction |
   | `nvngx_dlssg.dll` | `libnvidia-ngx-dlssg.so.*` | Frame generation |

4. Start the game. The log (`logs/latest.log`) says which DLSS is in use and its version.

Put all three there: while the folder has NVIDIA's files, the driver's are not used. To go back to the driver's, delete the
folder. These files are NVIDIA's and under its licence; Radiante does not check or update them, so if DLSS stops working after
a change, delete the folder first.

> [!NOTE]
> Radiante 1.5.0 and older could download DLSS into `radiante/dlss`. That folder is not used any more: delete it, or rename
> it to `dlss-custom` to go on using those files.

## Adding XeSS

XeSS is Intel's, for Windows, and Radiante does not come with it. To use it, take `libxess.dll` from
[Intel's XeSS SDK](https://github.com/intel/xess/releases) (folder `bin`), put it in the game's `radiante` folder and start the
game again. **XeSS** is then in the Upscaler list, if your graphics driver can run it. A `libxess.dll` that an older Radiante
downloaded goes on working.

## Comparison

The same view with each upscaler: look at the leaves, the lines of the iron block and its reflections.

<!-- compare -->
| DLSS Quality | DLSS Ultra Performance |
|---|---|
| ![DLSS Quality](../images/compare/upscalers-dlss-quality.webp) | ![DLSS Ultra Performance](../images/compare/upscalers-dlss-ultra-performance.webp) |
| **FSR 3** | **No upscaler** |
| ![FSR 3](../images/compare/upscalers-fsr.webp) | ![No upscaler](../images/compare/upscalers-none.webp) |

## Frame generation

Generates extra frames between the rendered ones: smoother motion on a high refresh rate monitor, at the cost of some
latency. It is in the Quality section and applies without a restart.

| Type | GPU | Up to |
|---|---|---|
| **DLSS** | NVIDIA RTX 40 or newer, with [NVIDIA's files](#advanced-a-newer-dlss) | 2x; 4x and more on RTX 50 |
| **FSR** | Any, with any upscaler | 2x |
| **Auto** (default) | DLSS when the GPU supports it, FSR otherwise | |

It does not force V-Sync, and works with **HDR Output** too.

The F3 screen shows both frame rates on its first line: Minecraft's count is the rendered frames, followed by the
frames on screen and the multiplier (`35 fps (71 on screen, frame generation 2x)`). Each step up costs a little of the
rendered frame rate, about 5% at 2x and 10% at 4x in a GPU-bound view.

![F3 screen with frame generation at 2x](../images/ui/frame-generation-f3.png)

## NVIDIA Reflex

Keeps the CPU from queuing frames ahead of the GPU, so your input reaches the screen sooner. Leave it on with frame
generation too, which adds latency of its own: there it takes off less, since frame generation already keeps the CPU
from running ahead. Needs an NVIDIA GPU with a recent driver
(`VK_NV_low_latency2`); elsewhere the setting does not show. Works on Windows and Linux, with any pipeline, without a
restart.

**On + Boost** also keeps the GPU's clocks up while it waits on the CPU. That shaves a little more lag where the CPU
holds the game back (a light scene, low settings); with ray tracing the GPU is usually the one that waits for nothing,
so **On** gives almost the same latency for less power and heat. Measured on an RTX 5070 in a torch-lit room at 1080p
(about 36 fps): Off about 54 ms, On about 31 ms, On + Boost about 33 ms; in a light view at about 280 fps: Off 7 ms,
On 5.3 ms, On + Boost 5.0 ms. The F3 screen shows the latency the driver measures (**PC latency**: from the start of a
frame to the GPU finishing it, without the display's own delay). With frame generation on it shows instead the time
to the present of the rendered frame, which goes out after the generated ones; in the same room, Reflex Off / On /
On + Boost measured 46 / 37 / 41 ms at 2x and 57 / 52 / 54 ms at 4x, against 28 / 6 / 5 ms by that measure without
frame generation. Settings from before this choice existed, with Reflex
on, become On + Boost, which is what on did then.
