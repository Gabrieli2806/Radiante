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
| [A camera a server tilts](camera-roll.md) | The `radiante:camera_roll` channel, and a pack that hides the angle in its fog |
| [Android](android.md) | The frame phones trace with ray queries only: its passes, why so many, building it, trying it on a PC |
| [Radiante Flux: design](flux.md) | A plan, not built: the phone's frame as a second tracer for every platform, its tiers, and what decides each step |
| [Bedrock RTX defaults](bedrock-defaults.md) | How radiante-pt's defaults were matched to Bedrock RTX, and what still differs |

Also: the [example shader packs](../../examples/shaderpacks/README.md), and [`docs/images/`](../images/README.md) for
the screenshots the docs use.
