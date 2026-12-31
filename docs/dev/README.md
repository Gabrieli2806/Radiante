# Developer docs

For people changing Radiante itself. Start with [CONTRIBUTING.md](../../CONTRIBUTING.md); these pages go deeper.
They are in English only.

| Page | What it covers |
|---|---|
| [Building and releasing](building.md) | Requirements, Windows and Linux builds, the Linux fixes to keep, CI, publishing a version |
| [Testing](testing.md) | Development clients, test worlds, scripted runs, the smoke test, the settings sweep, the shader check under every setting, visual comparisons, unit tests |
| [Performance audit](performance-audit.md) | Where a frame's time goes, measured, and what could save the most |
| [Architecture](architecture.md) | How PrismRT works: JNI, frames, acceleration structures, pipelines, the path tracer |
| [The settings menu](settings-menu.md) | Where a setting goes: sections, groups, what is basic and what is advanced; the rules for adding one |
| [Shader packs: design](shader-packs.md) | The pack contract: manifest, `extends`, hooks, settings, versioning, safety |
| [Player models drawn by a pack's shader](raised-parts.md) | How a server's resource pack tells Radiante about characters built out of player heads (emotes, drivers) |
| [Items animated by a pack's shader](baked-items.md) | How a pack whose shader animates the held item, from data in its texture, tells Radiante |
| [A sky a resource pack draws](pack-sky.md) | How the sky a resource pack's shaders draw is shown with ray tracing on, and the optional file that says where its light comes from |
| [A camera a server tilts](camera-roll.md) | The `radiante:camera_roll` channel, and a pack that hides the angle in its fog |
| [Android](android.md) | Radiante Flux's frame with ray queries only: its passes, why so many, building it, trying it on a PC |
| [Radiante Flux: design](flux.md) | The default ray tracer: one frame on every platform, its tiers, and what decided each step |
| [Bedrock RTX defaults](bedrock-defaults.md) | How radiante-pt's defaults were matched to Bedrock RTX, and what still differs |

Also: the [example shader packs](../../examples/shaderpacks/README.md), and [`docs/images/`](../images/README.md) for
the screenshots the docs use.
