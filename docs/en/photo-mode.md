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
| `F2` | Save the photo, in the format chosen in Quality |
| `F` | Freeze the world, or let it go on |
| `Tab` | Go to the panel's next tab |
| `R` | Reset camera pose, lens and exposure |
| `Esc` | Leave Photo Mode and return to normal play |

## The panel

One panel on the right, with a tab for each step (`Tab` goes to the next). It shows only the controls that do something at that moment, and while you drag one the rest hides so you can see the picture. A double-click or a right-click on a slider puts it back, and the wheel moves it a little at a time.

### Camera

![Photo Mode's Camera tab: looks, lens, blur and focus over a lake](../images/ui/photo-camera.png)

- **Looks**: Natural, Landscape, Portrait, Macro, Cinematic, Night and Dramatic. Each sets the zoom, the blur and the exposure together and focuses on what is in the middle. **Reset** (`R`) goes back to the camera you started from.
- **Lens** and **Field of View**: the zoom, by camera lenses (14 to 135 mm) or in degrees.
- **Camera Roll** and **Exposure**.
- **Background Blur**: how far the lens opens. At `Off` everything is sharp. It is a lens really traced, through glass, water and reflections too.
- **Focus Distance**: how far what is sharp is. The easy way is to click what you want in focus in the picture.
- **Bokeh Shape**: that of the lights out of focus, round or with 5 to 8 sides, and its angle.

> [!TIP]
> While the camera moves the view has no blur, so it stays clean; the blur comes in as soon as you stand still. Other changes fade over from the picture there was instead of starting from nothing.

### Scene

![Photo Mode's Scene tab: ready-made scenes, time and weather](../images/ui/photo-scene.png)

Ready-made scenes (Sunrise, Morning, Noon, Golden Hour, Sunset, Blue Hour, Moonlight, Rainy Day, Storm and Stormy Night), and the **Time of Day** and the **Weather** on their own. Only you see them, on a server as in your own world, and they end with Photo Mode. **World's Own** goes back to the world's.

### Frame

![Photo Mode's Frame tab: shapes, guides, logo and hands](../images/ui/photo-frame.png)

What the photo is cut to (the screen, `16:9`, `2.39:1`, `1.85:1`, `4:3`, `1:1` or `9:16`), the **Guides** to compose by, which are never in the photo, Radiante's **Logo** in a corner of the PNG, and the **Hands**.

### Quality

![Photo Mode's Quality tab: how long it gathers, the denoiser and the file](../images/ui/photo-save.png)

- **Draft / Good / High / Best**: how many frames are averaged (64, 256, 1024 or 4096). Good is clean in almost every scene.
- **Resolution**: **Full to save** (the default) frames at the game's resolution and traces the photo at every pixel of the screen, for finer detail; a quarter of the frames is enough for it. **As in game** is quicker, and **Full** does it all the time. Without enough video memory the photo is saved as in game.
- **Denoiser**: on, each frame is cleaned and then averaged. Off, the raw rays are averaged: a reference picture that needs the Best quality and minutes.
- **Format**: PNG, EXR (linear HDR light in 16-bit float, for Blender, Darktable, DaVinci Resolve or Photoshop) or both.

## Saving

**Save photo** (`F2`), in the bar at the bottom, writes the photo to the `screenshots/` folder once it is developed; the bar says how long is left, and the same button **cancels** it. The camera and the controls hold still meanwhile. The files are called `radiante_photo_<date>_<time>.png` / `.exr`.
