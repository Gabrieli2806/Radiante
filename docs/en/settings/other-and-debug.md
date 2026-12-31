[← Settings](../settings.md) · [Index](../README.md)

# Other and Debug

![Radiante settings: Other](../../images/ui/settings-other.png)

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Block Outline** | On/Off | Off | The outline around the block under the crosshair. |
| **Other Mods' Overlays** | On / Off | On | Lets other mods draw into the traced world: Litematica schematics and selection boxes, MiniHUD shapes, waypoint beams, guides and markers. They are drawn Minecraft's way on top of the traced picture, hidden behind the world where they should be. Turn it off if a mod draws something wrong over the world. |
| **Text Display Backgrounds** | On / Off | On | Draws the translucent plate behind text displays (leaderboards, holograms, server signs) as Minecraft does, so the text is easier to read. Off shows only the letters. |
| **See-through Parallax Edges** | On/Off | Off | With resource packs that carve their textures (parallax), the carved part at the outer edges of a block becomes see-through, as if it were really cut away. Off, those edges show the border's colour instead of transparency. |
| **Touch-Friendly Menu** | On / Off | Off; On on a phone | Larger rows, arrows and sliders in Radiante's menus, for a finger. Drag to scroll; press and hold a setting to read about it without changing it. |

None of these costs performance. The top left of the screen shows the Radiante version and the Bedrock pack
converter's, for bug reports.

## Debug

Tools for finding out what the renderer is doing and for reporting problems. The section is only
there while **Advanced** is on.

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Debug View** | Off, and the views of the pack in use | Off (not saved) | Shows one of the renderer's inner images instead of the picture. Changing it rebuilds the shaders. |
| **HDR Debug View** | On/Off, only while HDR Output is on | Off (not saved) | Tints the SDR parts of the picture blue. See [HDR](../hdr.md#check-that-hdr-is-really-on). |
| **GPU Timings in F3** | On / Off | On | Lists on the F3 screen the time of each render pass, and the scene: TLAS instances, entity BLAS built per frame, sections waiting to build, and the device memory of the renderer's own allocator (Minecraft's is not counted). Both can also be hidden on their own in the debug options screen (`F3` + `F6`). |
| **Debug Logging** | On / Off | On | Writes Radiante's and the native renderer's detail to `latest.log` (`[native] ...` lines). On by default so one log is enough to report a problem. Renderer errors reach the log even with it off. |
| **Bug Report Summary** | Copy | | Copies the versions, the GPU, the running pipeline and every pipeline setting to the clipboard, and writes them to the game log. Paste it into your report. |
| **A/B Capture** | Capture | | Closes the screen (applying what you changed), and a second later saves `screenshots/radiante_ab_<time>.png` with a `.txt` of the same name: the Bug Report Summary, GPU timings included. If the change rebuilds the shaders, wait for the rebuild with a second capture. |
| **Game Logs** | Open Folder | | Opens the folder with `latest.log`. |

### Shader Pack

For whoever makes a [shader pack](../shader-packs.md).

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Check the Pack in Use** | Check | | Checks that the pack in use loads and compiles. A popup says how it went; what is wrong is in the game log and on the Shader Packs screen. |
| **Reload the Pack in Use** | Reload | | Builds the pack in use again after its files were edited. Only for a pack that is a folder, not a zip. |
| **Shader Packs** | Open Folder | | Opens the folder shader packs are loaded from. |

### Test worlds

Worlds made for looking at what Radiante draws. They are opened from the title screen, and each is a creative world of its
own that is made the first time and stays in your list of worlds: delete it there when you no longer want it. Nothing is
ever built in a world of yours, so inside one these rows are grey.

| Row | World | What is in it |
|---|---|---|
| **Showcase** | `Radiante Showcase` | Fourteen rooms, each with one thing to look at: glass, lights, water, plants, entities, text... A sign at each says what. |
| **Every Block** | `Radiante Block Gallery` | Every block of the game, by category. |
| **Biome Tour** | `Radiante Biome Tour` | Normal terrain, for going from biome to biome. |

Inside one of them, the section has what there is to do there:

| Row | Where | What it does |
|---|---|---|
| **Room**, **Go to the Room** | Showcase | Takes you to the room you choose. |
| **Biome**, **Go to the Biome** | Biome Tour | Takes you to the nearest place of the biome you choose, in the dimension you are in. |
| **Build It Again** | Showcase, Every Block | Lays the gallery out as it was at first. What you changed in it is lost. |

### Debug views

<!-- compare -->
| Albedo | Normals |
|---|---|
| ![The Albedo view: the colour of each surface with no light](../../images/compare/debug-albedo.webp) | ![The Normals view: which way each surface faces, in colours](../../images/compare/debug-normals.webp) |

| View | Shows |
|---|---|
| Albedo, Normals, Roughness, Metallic, Emission, Depth | The frame's image of that name. |
| Motion Vectors | Where each pixel moved since the last frame: grey is still, more red is rightwards, less red leftwards, more green downwards, less green upwards; 32 pixels reach full colour. |
| Surface Kinds | One colour per kind of surface the camera sees: water, lava, glass, leaves, plants... |
| Direct Light, Indirect Light | The noisy light on surfaces before it is cleaned, compressed to the screen's range. Direct is the sun's and the moon's, so it goes dark in rain; indirect is the soft light, with the lamps in it. |
| Raw Diffuse | All of that light together, before it is cleaned. |
| Fog Light, Fog Transmittance | What the fog does on its own: the light it adds (compressed to the screen's range), and how much of what is behind it gets through, white for all, black for none. |

A shader pack's own views are listed after these, under their own names. The view is not saved, so
it is off again the next time you open the game.
