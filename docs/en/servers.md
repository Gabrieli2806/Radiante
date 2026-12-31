# For servers and resource packs

Radiante is client-only, and a server needs nothing for it. What a server draws with display entities and its resource
pack is read from what Minecraft and the LabPBR format already have:

![A forest at night with two signs, a lantern and a patch of ground lit by a light with no lamp](../images/api/server-displays.webp)

*Two `text_display`: the upper one with `brightness` 15, always readable, and the lower one lit by the world. The ground on the
right is lit by a `minecraft:light` block, which has no lamp to be seen.*

| What you want | How |
|---|---|
| An object that casts light (headlights, a lamp on a hat) | `light_emission` on the glowing element of its model, or emission in its texture's `_s` map. The light leaves from the front of the glowing faces. A level 15 face of four by four pixels of a block lights like a torch; smaller or dimmer ones less. A model casts four lights at most |
| Headlights that light the way ahead | A flat glowing element (its front larger than its sides) with `light_emission` 13 to 15, or as much emission in the `_s` map. It throws a beam the way its front looks, about 25 blocks far; tilt it down a little to light the road. A cube, or a lower level, shines all round: keep tail lights at 12 or less |
| An object lit by the world | Nothing: a display's `brightness` does not make an object glow |
| Text that is always readable | A `text_display` with `brightness` block 15: it is shown in its own colours and lights nothing. Without it the world lights the text |
| An object in a menu, always readable | An `item_display` with `brightness` block 15 and `item_display` set to `gui` |
| Something half clear (a ring on the ground, a panel, an effect) | Give its texture the alpha you want: it is laid over what is behind it, as in vanilla. From 90% on it is drawn solid. Many of them one behind the other cost GPU time |
| Light with no lamp to be seen | The `minecraft:light` block, a white light of its level |
| Characters built out of player heads by the pack's shader | A small file, see [raised-parts.md](../dev/raised-parts.md) |
| A held item animated by the pack's shader | A small file, see [baked-items.md](../dev/baked-items.md) |
| A camera tilted to a side (driving on a wall) | A plugin message, or a small file in the pack, see [camera-roll.md](../dev/camera-roll.md) |
| A sky of your own | Nothing: the sky your pack's shaders draw is shown, also in reflections and in the light. A small file can give the exact place of its sun, see [pack-sky.md](../dev/pack-sky.md) |
