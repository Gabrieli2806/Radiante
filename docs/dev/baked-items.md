# Items animated by a resource pack's shader

A server can animate what the player holds with nothing but a resource pack: the item's texture carries its poses, its
moves and where each corner of its model is, the item's tint says which move it is making and since when, and the
pack's `item` core shader puts the corners in place. The arms can be a second model on a texture of the same kind, in
another pack.

Radiante collects items before any core shader runs, so without help they are still. The pack says what its codes mean
in a small file, and Radiante does the same sums. Nothing changes for packs without the file, and the file changes
nothing for players without Radiante. Only the first person hands are animated this way.

## The file

`assets/<namespace>/radiante/baked_items/<name>.json`, any namespace and name; several can be active. The log says
`Items animated by a resource pack's shader: ...` when it was read, or why it was left out.
[baked-items-example.json](baked-items-example.json) is a complete one, of a set of guns.

| Key | What it says |
|---|---|
| `format` | `1`: the texture and the sums below |
| `marker` | Six bytes, the colours of the first two pixels of the data. They tell these textures from any other |
| `cycle` | How many ticks the clock in the tint counts before it starts again, `240` if left out: a divisor of 24000 from 41 to 256 |
| `codes` | What each code of the tint means. Code 0, at rest, has to be there, and is used for codes left out |

A code:

| Key | What it says |
|---|---|
| `code`, `count` | The first code and how many in a row, `1` if left out |
| `action` | The move, 0 to 12; 0 (or left out) is none |
| `from`, `to` | The pose it starts in and goes over to, 0 to 3; `to` is `from` if left out |
| `shift` | Ticks from the start of the move to the start of the change of pose. Each code after the first of a `count` adds one |
| `leaving` | The way out of a move cut short; see below |

The poses are 0 at rest, 1 aiming, 2 running and 3 lowered. The sums treat 1 and 2 apart (sway, breath, stride), and a
change to or from 3 takes 6 ticks.

## The tint

The item model is tinted with a colour whose bits are `111rrrrr 111ggggg 111bbbbb`. The fifteen low bits, red first,
are 32767 less `(tick % cycle) * 128 + code`; `tick` is the world's game time when the move began. Red's bit 32 cleared
plays it at a quarter of the speed. A start less than 40 ticks ahead of the client's clock counts as now.

## The texture

512 by 512 pixels, opaque where it has data. In the art's rows, 0 to 127, each corner of each face of the model is on a
pixel of its own, `(u, v)`:

| Pixel | Red, green, blue |
|---|---|
| `(u, v + 128)` | `v * 512 + u` in two bytes, then `0xC5` |
| `(u, v + 256)` | The corner's number in two bytes, then `(u*3 + v*5 + red*7 + green*11 + 29) & 255` |

The data starts at row 384 and is read along the rows, pixel `n` being `(n % 512, 384 + n / 512)`. A number is red and
green, `red * 256 + green - 32768`; blue holds something else where it says so.

| Pixels | What | Divided by |
|---|---|---|
| 0, 1 | The marker | |
| 2 to 4 | Where the game puts the model's middle, in the view | 8192 |
| 5 | The model's scale; a sixteenth of it is a pixel of the model | 8192 |
| 6 to 8 | The point the sway is measured at for corners with flag 4 or 8 | 512 |
| 9 to 11 | The pivot of the poses | 512 |
| 12, 13 | Ticks to change pose: to or from aiming, and the rest | 256 |
| 14 | Breath | 1024 |
| 16 + 6 × pose | A pose: three of place, three of turn | 8192, 32767 |
| 40 to 42 | The muzzle, which piece 9 turns round | 512 |
| 64 + 20 × action | A move: `+1` keys a tick, `+2` how many keys, `+4 + piece` where its keys are | 128, 1 |
| 324 + 3 × corner | A corner: its place, with the piece, the flags and the normal in the three blues | 512 |

- **A piece in a move:** blue is 0 for none, 1 for a single key and 2 for one after another; red and green are the pixel
  of the first. Pieces 0 and 1 move the whole model, at rest and aiming.
- **A key:** six pixels, three of place (over 512; the first blue is the size, over 64) and three of turn (x, y, z of
  the quaternion over 32767; w is what is left, negative when the first blue is 1).
- **Flags:** 1 ripples, as a liquid; 2 glows; 4 is only there during a move; 8 is away from the model.
- **The normal:** octahedral, four bits a side, 7 being zero.

What is worked out from them (the change of pose, the sway, the breath, the ripple, the turn of the flash) is
`BakedItem.place`, step by step. A shader for the same textures has to do the same sums.

**`leaving`:** the clock does not say when it started. In every eight ticks the first is a point of the move,
`(eighths + shift / 3) * 2.5` ticks into it, and the three after it bring the pieces back from there.

## Light

The world lights the item, unlike the pack's fixed light: corners with flag 2 glow as a model's `light_emission` 15
does. The tint is a message and is not multiplied in. A shot does not light the item itself.

## The code

`BakedItem` reads a definition and does the sums (`BakedItemTest`), `BakedItems` keeps those of the active packs and
writes the faces, and `EntityCollector.submitItem` asks it first for what the first person hands hold. With `Debug
logging` on, the log says of each texture whether its faces were placed or left out.
