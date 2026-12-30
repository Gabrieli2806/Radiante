[← Settings](../settings.md) · [Index](../README.md)

# Quality

![Radiante settings: Quality](../../images/ui/settings-quality.png)

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Ray Tracing** | On / Off | On | Switches between Radiante's ray traced renderer and Minecraft's own, at once, like the Toggle Ray Tracing key (unbound by default; set it in Controls). The world is rebuilt for the renderer that takes over. Shown in a world. |
| **Quality Level** | Low · Medium · High · Ultra · Custom | — | Sets the costliest settings at once. See [Quality and performance](../quality-and-performance.md). |
| **Automatic Setup** | Start | | Measures your graphics card (in the menus it goes by the model) and chooses the upscaler, quality level, render distance and texture detail for it. Nothing changes until you press Apply. |
| **Ray Tracer** | Radiante Flux · Radiante PT (deprecated) | Radiante Flux on a new install | How the light is traced. See [below](#the-ray-tracers). Shown where the graphics card runs both. |
| **Full-Resolution Light** | On / Off | Off | Advanced, with Radiante Flux. Soft light worked out for every pixel instead of one in four: finer shade in corners and under leaves, fewer FPS. Always on with Ray Reconstruction, and grey then. |
| **Soft Light Rays** | 1 – 2 | 1 | Advanced, with Radiante Flux. Rays that look for soft light at each point. 2 is cleaner while you move, and slower. |
| **Light Updates** | 4 – 128 | 32; 8 on a phone | Advanced, with Radiante Flux. How many thousand block faces have their light worked out again each frame. Higher follows a door, a lamp or the sun sooner. |
| **Sharp Shadows in Reflections** | On / Off | On; Off on a phone | Advanced, with Radiante Flux. The sun's shadows traced in mirrors and water. Off is faster, and those shadows turn blocky. |
| **Upscaler** | DLSS · Native · FSR · XeSS. Those not installed show as `(Install)` or `(Restart required)` | DLSS when it is installed and the GPU runs it; otherwise XeSS if installed, else FSR | What enlarges the picture, and the denoiser that goes with it. See below and [Upscalers](../upscalers.md). |
| **DLSS Version** | Driver · Newest | Driver; Newest if DLSS was downloaded | DLSS only, and only where the graphics driver has its own. Newest is downloaded from NVIDIA. Used from the next start. See [Installing DLSS](../upscalers.md#installing-dlss-or-xess). |
| **DLSS Mode** | Ultra Performance · Performance · Balanced · Quality · DLAA · Custom | Ultra Performance | DLSS only. The resolution DLSS renders at before upscaling. Custom shows Render Resolution. |
| **Ray Reconstruction** | On / Off | On | Advanced. DLSS only. DLSS's own denoiser; off, NRD denoises (or Radiante Flux itself) and DLSS only upscales, which can help against ghosting. Shown only where the GPU can run both. |
| **Upscaling Mode** | FSR: Ultra Performance · Performance · Balanced · Quality · Native AA. XeSS adds Ultra Quality and Ultra Quality Plus. Both end with Custom | Ultra Performance | The same as DLSS Mode, for FSR and XeSS. The Quality level sets it too. |
| **Render Resolution** | 20% – 100% with DLSS, 33% – 100% with FSR and XeSS | 50% | Only in the **Custom** mode: the share of the screen resolution the world is traced at before the upscaler scales it up. Lower is faster and softer. Picking a Quality level or another mode leaves it. |
| **Output Resolution** | Native · 1440p · 1080p · 900p · 720p · Custom (only the sizes below the window's are listed) | Native; Automatic on a phone, which draws the same number of pixels folded or open | The size the world is rendered and upscaled to before a final upscale (FSR 1, on a phone Snapdragon GSR 1) fills the window. The HUD and text stay sharp. On a 4K screen this saves the most. |
| **Output Scale** | 25% – 99% | 75% | Only with Output Resolution set to Custom: the share of the window's size the world is rendered at. Shows the size that comes out. |
| **Frame Generation Type** | Auto · DLSS · FSR | Auto | Shown where the GPU runs both. Auto picks DLSS when the GPU supports it, FSR otherwise. FSR works with any upscaler but only doubles. |
| **Frame Generation** | Off · 2x … 4x | Off | Extra frames between the rendered ones. Hidden with HDR Output. See [Frame generation](../upscalers.md#frame-generation). |
| **NVIDIA Reflex** | Off / On / On + Boost | Off | Low latency; On + Boost also keeps the GPU's clocks up (more power). NVIDIA with `VK_NV_low_latency2` only; hidden on other GPUs. No restart. |

## The ray tracers

**Radiante Flux** is the current one and the one to play with. **Radiante PT is deprecated:** it still works, but new features are
made for Flux. [Radiante Flux and Radiante PT](../ray-tracers.md) shows the same places with each.

| | Radiante PT (deprecated) | Radiante Flux |
|---|---|---|
| Light | The most accurate | Close to it, with less work per pixel |
| Speed | The slowest | Much faster |
| Cleaned of noise by | DLSS Ray Reconstruction, or NRD | DLSS Ray Reconstruction, or itself |
| Runs on | Graphics cards with ray tracing pipelines | Any that has ray queries, phones too |

Radiante Flux is what a new install starts with. **Radiante PT is deprecated:** it still works and can be chosen, but new
features are made for Flux. An install from before Flux stays with Radiante PT until you change it.

Everything else stays as it is when you change it: the upscalers, frame generation, HDR, resource packs, and the shader
packs built on Radiante PT. A shader pack with a pipeline of its own that has nothing for Flux is still drawn by Radiante PT.
What Flux does not have yet shows in grey under Advanced and says so (without Advanced it is not shown), and comes back with
Radiante PT. Photo Mode's reference picture, with its Denoiser off, is always Radiante PT's.

The Quality Level sets Flux's own settings in place of Light Bounces
([levels](../quality-and-performance.md)). A phone always draws with Flux and is offered all of it; what is heavy
there starts off or low.

## The upscalers

With Radiante Flux none of them uses NRD: the light comes clean already.

- **DLSS**: with Ray Reconstruction on, DLSS denoises and upscales at once, the least noisy;
  with it off, NRD denoises and DLSS upscales. NVIDIA only, from the graphics driver or downloaded in game.
- **FSR**: NRD (RELAX) denoiser and FSR 3. Any GPU, built in. The default when DLSS is not
  installed.
- **XeSS**: NRD and XeSS. Windows, downloaded in game. Recommended on Intel Arc.
- **Native**: NRD with no upscaler, at native resolution. Any GPU; the most expensive.

## Picking an upscaler installs nothing by itself

Picking `DLSS (Install)` shows **Install DLSS (115 MB)** under the selector. **Delete DLSS** is there too, with
Advanced on. Once downloaded it can be used at once. See [Upscalers](../upscalers.md).
