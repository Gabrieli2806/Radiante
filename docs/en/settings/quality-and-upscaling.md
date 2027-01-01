[← Settings](../settings.md) · [Index](../README.md)

# Quality

![Radiante settings: Quality](../../images/ui/settings-quality.png)

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Ray Tracing** | On / Off | On | Switches between Radiante's ray traced renderer and Minecraft's own, at once, like the Toggle Ray Tracing key (unbound by default; set it in Controls). The world is rebuilt for the renderer that takes over. Shown in a world. |
| **Quality Level** | Low · Medium · High · Ultra · Custom | — | Sets the costliest settings at once. See [Quality and performance](../quality-and-performance.md). |
| **Automatic Setup** | Start | | Measures your graphics card (in the menus it goes by the model) and chooses the upscaler, quality level, render distance and texture detail for it. Nothing changes until you press Apply. |
| **Full-Resolution Light** | On / Off | Off | Advanced. Soft light worked out for every pixel instead of one in four: finer shade in corners and under leaves, fewer FPS. Always on with Ray Reconstruction, and grey then. |
| **Soft Light Rays** | 1 – 2 | 1 | Advanced. Rays that look for soft light at each point. 2 is cleaner while you move, and slower. |
| **Light Updates** | 4 – 128 | 32 | Advanced. How many thousand block faces have their light worked out again each frame. Higher follows a door, a lamp or the sun sooner. |
| **Mirror Reflections** | 0 – 8 | 3; 0 on a phone | Advanced. How many more mirrors a reflection goes on through where one faces another, as in a room of iron or gold. With 0 a mirror in a mirror is painted in its own colour. It only costs where mirrors face each other. |
| **Sharp Shadows in Reflections** | On / Off | On | Advanced. The sun's shadows traced in mirrors and water. Off is faster, and those shadows turn blocky. |
| **Upscaler** | DLSS · Native · FSR · XeSS. Only those that work on your computer | DLSS where the NVIDIA driver brings it, else FSR (XeSS on Intel, if you added it) | What enlarges the picture. See below and [Upscalers](../upscalers.md). |
| **DLSS Mode** | Ultra Performance · Performance · Balanced · Quality · DLAA · Custom | Ultra Performance | DLSS only. The resolution DLSS renders at before upscaling. Custom shows Render Resolution. |
| **Ray Reconstruction** | On / Off | On | Advanced. DLSS only. DLSS's own denoiser; off, Radiante cleans the light itself and DLSS only upscales, which can help against ghosting. Shown only where both can run: the driver's own DLSS has Ray Reconstruction alone ([a newer DLSS](../upscalers.md#advanced-a-newer-dlss)). |
| **Upscaling Mode** | FSR: Ultra Performance · Performance · Balanced · Quality · Native AA. XeSS adds Ultra Quality and Ultra Quality Plus. Both end with Custom | Ultra Performance | The same as DLSS Mode, for FSR and XeSS. The Quality level sets it too. |
| **Render Resolution** | 20% – 100% with DLSS, 33% – 100% with FSR and XeSS | 50% | Only in the **Custom** mode: the share of the screen resolution the world is traced at before the upscaler scales it up. Lower is faster and softer. Picking a Quality level or another mode leaves it. |
| **Automatic Resolution** | Off · 30 – 240 FPS | Off | Lowers the render resolution while the GPU does not reach these frames a second and raises it again when it does, from one frame to the next, without stopping the game. Never above the resolution of your mode, so it needs one with room below: with DLSS, Quality, Balanced or Custom; with FSR and XeSS, any but Ultra Performance. It goes by the GPU, so a slow processor or a frame limit does not lower it. With Frame Generation it counts the frames before it. Off in Photo Mode, in VR, and with shader packs that are not ready for it. |
| **Lowest Automatic Resolution** (advanced) | 50% – 95% | 65% | How far it may go down, as a share of the resolution of your mode. DLSS stops at half of the screen. |
| **Output Resolution** | Native · 1440p · 1080p · 900p · 720p · Custom (only the sizes below the window's are listed) | Native; Automatic on a phone, which draws the same number of pixels folded or open | The size the world is rendered and upscaled to before a final upscale (FSR 1, on a phone Snapdragon GSR 1) fills the window. The HUD and text stay sharp. On a 4K screen this saves the most. |
| **Output Scale** | 25% – 99% | 75% | Only with Output Resolution set to Custom: the share of the window's size the world is rendered at. Shows the size that comes out. |
| **Frame Generation Type** | Auto · DLSS · FSR | Auto | Shown where the GPU runs both. Auto picks DLSS when the GPU supports it, FSR otherwise. FSR works with any upscaler but only doubles. |
| **Frame Generation** | Off · 2x … 4x | Off | Extra frames between the rendered ones. 2x with FSR; DLSS's own, and more than 2x on RTX 50, with [NVIDIA's files](../upscalers.md#advanced-a-newer-dlss). See [Frame generation](../upscalers.md#frame-generation). |
| **NVIDIA Reflex** | Off / On / On + Boost | Off | Low latency; On + Boost also keeps the GPU's clocks up (more power). NVIDIA with `VK_NV_low_latency2` only; hidden on other GPUs. No restart. |

## The upscalers

Radiante cleans its own light, so an upscaler only has to enlarge the picture. DLSS can take over the cleaning too.

- **DLSS**: with Ray Reconstruction on, DLSS cleans and enlarges at once, the least noisy and the finest reflections; with it
  off it only enlarges. NVIDIA RTX, with the DLSS of the graphics driver.
- **FSR**: FSR 3. Any GPU, built in. The default where there is no DLSS.
- **XeSS**: Windows, recommended on Intel Arc. You add its file yourself: [Adding XeSS](../upscalers.md#adding-xess).
- **Native**: no upscaler, at native resolution. Any GPU; the most expensive.
