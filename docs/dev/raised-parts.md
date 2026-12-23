# Player models drawn by a resource pack's shader

Some servers show a character with nothing but a resource pack: emotes, a driver sitting in a vehicle. The server
summons one `item_display` for each limb, all of them holding a player's head, stretched to the limb's shape and moved
a multiple of a large distance (1024 blocks) up or down. The pack replaces Minecraft's `entity` core shader: the
multiple is the number of the limb, and the shader moves the head back and gives its corners the texture coordinates
they have on that limb.

Radiante collects the entities before any core shader runs, so without help the limbs are a thousand blocks away and
the character is invisible. The pack says how it numbers and unfolds them in a small file, and Radiante does the same
on its side. Nothing changes for packs without the file, and the file changes nothing for players without Radiante.

## The file

`assets/<namespace>/radiante/raised_parts/<name>.json`, any namespace and name. The log says
`Player models drawn by a resource pack's shader: ...` when it was read, or why it was left out.
[raised-parts-example.json](raised-parts-example.json) is a complete one, with every limb, slim arms and a cape.

| Key | What it says |
|---|---|
| `format` | `1` |
| `spacing` | Blocks between one number and the next, negative when the pieces are moved down |
| `texture` | Size of the skins the limbs are drawn with, `[64, 64]` if left out. A limb with a texture of another size is not drawn |
| `parts` | The pieces by their number, from `1`; see below |
| `own_copy` | Optional: the copy of the character only its own player is sent. `offset`: what is added to the number of each piece of that copy. What is less than `hide_radius` blocks to the side of the camera, less than `hide_below` under it and less than `hide_above` over it is not seen in first person, but still casts its shadow and is reflected |
| `slim_texels` | Optional: a skin has slim arms when the first of these pixels is transparent, or all of them are black |
| `detect` | Optional: `shader`, a file of the packs, and `contains`, texts that all have to be in it for the definition to be used. For definitions that ship with Radiante |

A piece:

| Key | What it says |
|---|---|
| `inner`, `outer` | Where the head's two layers (the head and the hat) take their texture from. Without them the piece is moved back and keeps the head's own texture |
| `slim` | Optional: `inner` and `outer` for slim skins, with `slim_texels` |
| `hide_if_transparent` | Optional: a pixel of the texture; the piece is not drawn while it is transparent. For a cape that is still the default skin until it has been downloaded |

A layer has a `box`, `[u, v, width, height, depth]` in pixels, unfolded as Minecraft unfolds the boxes of its models.
A piece that is only a part of a box sets some of the lines apart:

| Key | Lines |
|---|---|
| `sides_x` | The 5 columns of the four sides |
| `sides_y` | The top and bottom row of the sides |
| `top_x`, `bottom_x` | The left and right column of the top and of the bottom |
| `caps_y` | The first and last row of the top and of the bottom |

## What has to hold

- The piece is a player's head (`minecraft:player_head`, or an item model of the `minecraft:player_head` special
  type). Any other model is moved back but keeps its texture coordinates.
- The displays have no pitch, so that the distance is straight up or down.
- The displays' `brightness` changes nothing: the limbs are lit by the world, like a player.
- A piece is less than half the spacing from its entity.

## Packs known without a file

Radiante ships definitions for [stable_player_display](https://github.com/bradleyq/stable_player_display), whole and
split, used when the active packs' `entity.vsh` carries its marks. They are in
`common/src/main/resources/assets/radiante/radiante/raised_parts/`.

## The code

`RaisedParts` reads a definition and has the arithmetic (`RaisedPartsTest`); `RaisedPartModels` keeps those of the
active packs and the limbs made from the head's model; `EntityCollector.submitRaisedPart` puts them in place. A limb is
a `ModelPart` of its own, so its geometry is shared by everyone with the same skin like any other part
(`RigidPartCache`). The own copy's limbs by the camera are cut into squares, each traced either as part of the world or
under the player's mask, which camera rays skip in first person.
