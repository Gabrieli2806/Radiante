# A camera a server tilts to a side

Minecraft's camera turns and looks up and down, but does not lean to a side. Some servers want it to: a kart that
drives on a wall, a ship in a storm. Radiante takes the angle in two ways. With neither, nothing changes.

## The channel

The plugin message `radiante:camera_roll`, from the server to the client, needs no resource pack.

| Bytes | What |
|---|---|
| 4 | A big-endian float: the roll in radians, from -π to π. Positive turns the picture anticlockwise. 0 is level |
| 4 | Optional, another float: the lean, how far the view is turned up before the roll, in radians. 0 if left out |

What comes after them is ignored, so the message can grow. An angle that is no number or out of range is ignored too.

- **Who can take it.** Radiante registers the channel when it joins, on Fabric, NeoForge and Forge. On Paper the player
  is asked with `player.getListeningPluginChannels().contains("radiante:camera_roll")`, true from
  `PlayerRegisterChannelEvent` on, which may come a moment after the join. The client has the channel whether ray
  tracing is on or not, and the tilt shows only with it on.
- **How often.** Once a tick while the angle moves, and nothing while it does not: the last one stays. Between two ticks
  the client goes over from one to the other, the short way round.
- **Until when.** Until 0 is sent, or the player changes world or server.
- **Over the pack's.** Once a message has come, the fog below is not read until the world changes.

```java
getServer().getMessenger().registerOutgoingPluginChannel(plugin, "radiante:camera_roll");
player.sendPluginMessage(plugin, "radiante:camera_roll", ByteBuffer.allocate(4).putFloat(roll).array());
```

## The pack's fog

A pack can tilt the vanilla picture in its `projection.glsl`, with the angle hidden in a fog distance that a
timeline or a dimension sets. Radiante runs no core shaders, so the pack says where the angle is:
`assets/<namespace>/radiante/camera_roll/<name>.json`. The log says `Camera tilt read from a resource pack's fog: ...`.

```json
{ "format": 1, "fog": "clouds_end", "centre": 2, "limit": 1.7, "lean": 0.28 }
```

| Key | What it says |
|---|---|
| `format` | `1` |
| `fog` | `clouds_end` (`FogCloudsEnd`, `minecraft:visual/cloud_fog_end_distance`) or `sky_end` (`FogSkyEnd`) |
| `centre` | The distance of a level camera. The roll, in radians, is the distance less this |
| `limit` | The largest roll to either side, `1.7` if left out. A distance further from the centre is fog and not an angle |
| `min`, `max` | In place of `limit`, the largest roll to each side, for a track that goes over the ceiling: `"min": -1.7, "max": 3.9`. From `-6.28` to `0` and from `0` to `6.28` |
| `lean` | How far up the view is turned with the world on its side, in radians: `lean * abs(sin(roll))`. `0` if left out |

Water, lava, powder snow and blindness write the same distance for the sky and the clouds: when the two are equal, the
camera is level.

## What the lean is for

Minecraft leaves out the entities and sections outside its own, untilted view, and Radiante is given the entities that
are left. A server can look a little further down than it means to, so that the ground in the tilted view's corners is
drawn, and undo it with the lean.

## The code

`CameraRoll` has the angle and the matrix (`CameraRollTest`), `CameraRollPayload` the message, and each loader's entry
point registers it. The turn goes in front of the camera's shake in the effected view
(`RadianteRenderer.updateUniforms`), which rays, motion vectors and upscalers are taken from. Photo Mode has a roll of
its own and leaves this one out.
