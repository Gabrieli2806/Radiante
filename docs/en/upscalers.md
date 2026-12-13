[← Back to index](README.md)

# Upscalers, frame generation and Reflex

Radiante traces the world below screen resolution and an upscaler brings it to full size. FSR is built in; DLSS and
XeSS are downloaded in game only if you want them, so the jar stays small.

| | FSR | DLSS | XeSS |
|---|---|---|---|
| Included | Built in | Downloaded, ~115 MB | Downloaded, ~73 MB |
| GPU | Any | NVIDIA | Intel Arc recommended; others if the driver passes XeSS's check |
| System | Windows, Linux | Windows, Linux | Windows |
| Pipeline | RT-FSR | RT-DLSS | RT-XeSS |
| Frame generation | 2x | Up to 4x on RTX 50 | — |

The pipelines themselves (and RT-Native, without an upscaler) are described in the
[Quality section](settings/quality-and-upscaling.md#the-pipelines).

## Installing DLSS or XeSS

**On first start**, NVIDIA GPUs are offered DLSS and Intel GPUs XeSS: **Download**, **Not now** or **Don't ask
again**. The window stays while it downloads, and the game then asks you to restart, as the upscalers load when it
starts. The same goes for an update of an installed one.

| Offer | Download |
|---|---|
| ![First-start offer to download DLSS](../images/ui/download-offer.png) | ![DLSS download with a progress bar](../images/ui/download-progress.png) |

**Later, from the settings:** the **Pipeline** list shows what your GPU can use even when it is not installed, as
`RT-DLSS (Install)` or `RT-DLSS (Restart required)`. Picking one puts **Install**, **Update**, **Restart** or
**Delete** in the bottom bar.

![Pipeline selector showing (Install) and the Install DLSS button](../images/ui/pipeline-install.png)

> [!NOTE]
> Upscalers load when the game starts, so installing or deleting one is done outside a world and always ends in a
> restart.

After the restart, the first menu asks whether to switch to the new pipeline. If you keep the current one, pick
**RT-DLSS** or **RT-XeSS** in the Pipeline list later. When a Radiante update brings a newer DLSS or XeSS, the same
window offers the update; the installed one keeps working meanwhile.

Files live in the game's `radiante/` folder and are checked against their SHA-256 before use. If a download fails
(usually a firewall, proxy or no connection), FSR keeps working: retry from the settings.

## Comparison

The same view with each upscaler. FSR and no upscaler also draw a clearer sky, so judge the textures.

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
| **DLSS** | NVIDIA, with DLSS installed | 4x on RTX 50, less on older cards |
| **FSR** | Any, with any upscaler | 2x |
| **Auto** (default) | DLSS when the GPU supports it, FSR otherwise | |

It does not force V-Sync. It is not available while **HDR Output** is on.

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
