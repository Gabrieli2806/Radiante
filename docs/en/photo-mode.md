[← Back to index](README.md)

# Photo Mode

Photo Mode freezes the world, frees the camera and averages frame after frame of the traced picture through a camera-traced physical thin-lens model. With **Denoiser** on (the default) it averages the denoised picture and comes out clean in a few dozen samples; off, it averages the raw path tracing for a reference picture with no denoiser in it, which needs thousands of samples before the noise is gone.

## Opening Photo Mode

Photo Mode has no key until you give it one: in Minecraft's **Options → Controls → Key Binds**, under **Radiante**, bind **Photo Mode**, then press that key while in a world.

> [!TIP]
> Enter Photo Mode from first person for a clean camera without your character in the shot, or switch to third person (`F5`) first if you want your character posed in the world while you fly the camera around them.

## The world stands still

Everything stops as you open Photo Mode: mobs, players, items, particles, water, fire and the sky. Nothing moves while the picture gathers its samples, so nothing in it is smeared.

To wait for the right moment instead, press `F` or click **World**: the world goes on while you frame, and the view is live. Press `F` again at the moment you want. Saving freezes it too.

> [!IMPORTANT]
> On a server, and in a world open to LAN, only you see the world stop. Everyone else plays on and **your character is still there**: it can be attacked while you take the photo. Photo Mode says so as it opens, and taking damage closes it. In a singleplayer world the game is paused and nothing can happen to you.

What happens on the server meanwhile reaches you when you leave Photo Mode or let the world go: mobs and players are then where they really are. A character frozen in mid-air comes down on the server, though the photo keeps it in the air. A world held still for very long on a busy server is let go by itself.

## Controls

| Input | Action |
|---|---|
| `WASD` / `Space` / `Shift` | Fly the Photo Mode camera (hold `Ctrl` to move faster) |
| Mouse wheel (on viewport) | Adjust camera fly speed (`Shift` + wheel adjusts Field of View) |
| Hold a mouse button (on viewport) | Aim the camera; the cursor is held in place while it turns, as while playing |
| Left-click (on viewport) | Focus the lens on the block or entity under the cursor |
| `H` or `F1` | Hide or show the Photo Mode UI |
| `F2` | Queue saving a PNG once target samples are reached |
| `F` | Freeze the world, or let it go on |
| `R` | Reset camera pose, lens and exposure |
| `Esc` | Leave Photo Mode and return to normal play |

## Camera and physical thin-lens settings

- **Denoiser (On / Off)**: On, the game's denoiser (DLSS Ray Reconstruction, or the one your upscaler uses) cleans each frame and Photo Mode averages them: clean in a few dozen samples. Off, the raw path tracing is averaged, a reference with no denoiser, which needs thousands of samples. Switching rebuilds the pipeline for a moment.
- **Target Samples (`64` / `256` / `1024` / `4096`)**: How many path-traced samples per pixel accumulate before ray tracing pauses (and before a queued capture writes to disk).
- **Aperture**: Physical radius of the camera lens in blocks (`0` = pinhole with infinite depth of field). Higher values produce shallower depth of field and true ray-traced bokeh through glass, water and reflections.
- **Focus Distance**: Distance in blocks to the sharp focal plane. Click any block or entity directly in the viewport to pull focus onto it.
- **Blades (`Round` / `5` / `6` / `7` / `8`)** and **Blade Angle**: Switches between a circular iris and a polygonal aperture iris with rotatable bokeh highlights.
- **Field of View (`15°`–`120°`)** and **Camera Roll (`-45°`–`+45°`)**: Telephoto or wide-angle framing and Dutch-angle camera tilt.
- **Exposure (`-4` to `+4 EV`)**: Adjusts tone-mapped brightness live **without resetting** your accumulated samples.
- **Hands**: Hides or shows first-person hands and held items.

## The photo and camera panels

The panel on the left:

- **Frame**: the shape the photo is cut to: the screen, `16:9`, the cinema ratios `2.39:1` and `1.85:1`, `4:3`, `1:1` or `9:16` upright. Bars show what is left out, and the saved PNG and EXR are cut the same way.
- **Guides**: composition lines over the frame (rule of thirds, golden ratio, centre with a safe area, diagonals). They are never in the saved photo.
- **Lens**: steps through full-frame lenses (14, 24, 35, 50, 85, 135 mm) by setting the Field of View, which also shows its focal length.
- **Logo**: Radiante's logo and name in a corner of the photo (top or bottom, left or right), off unless chosen. The screen shows it where it will be, and it is drawn into the saved PNG; the EXR keeps the bare picture.
- **World**: Frozen or Moving, as `F` does (see [above](#the-world-stands-still)).
- **Scene**: ready-made times and weathers in turn: Sunrise, Morning, Noon, Golden Hour, Sunset, Blue Hour, Moonlight, Rainy Day, Storm and Stormy Night. Right-click steps back, as on Look, Lens, Frame, Guides and Weather.
- **Look**: ready-made camera settings in turn, the lens, the depth of field and the exposure together: Natural, Landscape, Portrait, Macro, Cinematic, Night and Dramatic. The sliders fine-tune whichever is set.
- **Time of Day** and **Weather**: the photo's own time and weather, for golden hour, blue hour, night, rain or a storm. Only you see them, on a server as well as in your own world, and they end with Photo Mode: the world's time and weather are never changed. **World's Own** goes back to the world's. The sky and the wet ground take a moment to follow; everything else stays as it was.

## Saving PNG and HDR OpenEXR

Captures are written to your game folder's `screenshots/` directory (`radiante_photo_<date>_<time>.png` / `.exr`):

- **Save PNG**: Saves the tone-mapped, colour-graded 8-bit PNG image.
- **Save EXR**: Saves the raw linear 16-bit float (`HALF`) RGB scene radiance accumulated before tone mapping as an OpenEXR 2.0 (`.exr`) file, ready for external grading in Darktable, Blender, DaVinci Resolve or Photoshop.
- **Save PNG + EXR**: Saves both files from the same converged accumulation buffer.
