[← Back to index](README.md)

# Commands and keys

## Keys

They are in Minecraft's **Controls**, under Radiante. Only the first has a key from the start.

| Key | Default | What it does |
|---|---|---|
| Open Radiante Settings | `F6` | Opens the [settings](settings.md), also at Options → Video Settings → Radiante. |
| Photo Mode | Unbound | Opens [Photo Mode](photo-mode.md) while in a world. |
| Before / After | Unbound | Splits the screen between the game without Radiante and the traced world ([how it works](settings.md#how-the-screen-works)). |
| Toggle Ray Tracing | Unbound | Turns ray tracing on or off at once. |
| Toggle Held Item Light | Unbound | Turns the light of a torch or lantern in your hand on or off. |

## Commands

They run on your side, so they work on any server, except the showcase and the biome tour.

| Command | What it does |
|---|---|
| `/radiante pack validate [name]` | Checks a shader pack of `radiante/shaderpacks/` without switching to it, and says what is wrong. Without a name, the pack in use. |
| `/radiante pack reload` | Builds the pack in use again after editing its files. For packs that are a folder, not a zip. |
| `/radiante debug view` | Lists the [debug views](settings/other-and-debug.md#debug-views) and says which one is on. |
| `/radiante debug view <view>` | Shows one of them instead of the picture. `off` goes back. |
| `/radiante showcase` | Builds a gallery of fourteen rooms to the east of you, each with one thing to look at: glass, lights, water, plants, entities, text... |
| `/radiante showcase <1-14>` | Takes you to a room of the gallery. `next` and `back` go to the one after and before. |
| `/radiante showcase blocks` | Lays out every block of the game to the east, by category. |
| `/radiante showcase clear` | Takes the nearest gallery away, of rooms or of blocks, and puts back the ground it was built on. |
| `/radiante biome` | Takes you to the next biome of this dimension. `back` goes to the one before. |
| `/radiante biome <name>` | Takes you to that biome. `list` names them all. |

> [!WARNING]
> `showcase` and `biome` change the world and move you: the gallery takes the place of the ground it is built on until you clear it, and
> pictures and item frames hung there are lost. They only work in a
> singleplayer world with commands allowed. Use a world made for testing.
