[← Back to index](README.md)

# Making mods for Radiante

Radiante has a small public API for other mods. With it your mod can put its own shapes in the ray traced world, know where
Radiante's sun is, and show its options in Radiante's settings.

![Two skeletons in the morning: the one in the sun burns, and the one in the shadow of a wall does not](../images/api/deathlight-burn.webp)

*A mod made with it, **Radiante Death Light**: undead burn only where the sun's light really reaches them. In Minecraft both
skeletons would burn, as both have the sky over their heads.*

## What do you want to do?

| I want to... | Use |
|---|---|
| Know whether the world is ray traced right now | [`RadianteApi.isRayTracingEnabled()`](#radianteapi) |
| Know where the sun or the moon is, as the player sees it | [`RadianteApi.sunDirection`, `moonDirection`](#radianteapi) |
| Draw my own shapes in the world | [`RadianteGeometry.register`](#radiantegeometry) |
| Have what I already submit to Minecraft's renderer show up | [`RadianteGeometry.registerSubmitter`](#radiantegeometry) |
| Put my options in Radiante's settings | [`RadianteAddons`](#radianteaddons) |
| Change how the light, the sky or the water look | Not a mod: a [shader pack](shader-packs.md) |
| Make a server or a resource pack look good | Nothing to program: [For servers and resource packs](servers.md) |

Entities, block entities, particles, items and blocks of your mod need nothing: Radiante traces them by itself.

Everything is in the package `com.g2806.radiante.api`. The rest of Radiante is internal and can change in any version; build
only on this package.

| Class | What it is for |
|---|---|
| `RadianteApi` | Whether the world is being ray traced right now, and where the sun and moon Radiante draws are |
| `RadianteGeometry` | Putting your own geometry (debris, effects, markers) into the ray traced world |
| `RadianteAddons` | Putting your mod's options in Radiante's settings screen, under **Addons** ([below](#radianteaddons)) |

The API is plain Java, without loader-specific entrypoints, so the same calls work on Fabric,
NeoForge and Forge.

## Radiante is client-only

Radiante only loads on the client. A mod that depends on it is a client mod too (on Fabric:
`"environment": "client"`). In single player the integrated server runs inside the client, so
server-side code in your mod (mob AI, game rules) can still read Radiante there; on a dedicated
server Radiante is not loaded. If your mod should also run on servers, keep every call to the API in
a class you only load when Radiante is present (for example after
`FabricLoader.getInstance().isModLoaded("radiante")`), and make Radiante optional.

## Setting up the project

Download the Radiante jar for your Minecraft version and loader from the
[GitHub releases](https://github.com/Gabrieli2806/Radiante/releases) (for example
`radiante-fabric-1.5.0+26.4.1.jar`), put it in a `libs/` folder of your project and add it in
`build.gradle`:

```gradle
dependencies {
    // Compile against Radiante and run it in the dev client; players install Radiante themselves.
    implementation files("libs/radiante-fabric-1.5.0+26.4.1.jar")
}
```

Use `compileOnly` instead if Radiante is optional for your mod and you do not want it in your dev
client. Do not bundle Radiante inside your jar.

Then declare the dependency, so a player without Radiante gets a clear message instead of a crash:

```json
// fabric.mod.json
"depends": {
  "radiante": ">=1.4.0"
}
```

On NeoForge and Forge, add a `[[dependencies.yourmod]]` entry with `modId="radiante"` to your
`neoforge.mods.toml` or `mods.toml`.

## A complete example

[`examples/addon`](../../examples/addon) is a whole Fabric mod to copy and start from. It draws a ring of crystals around the
player, some hundred lines in all, with three options in Radiante's settings:

![A player in a forest with a ring of amethyst crystals around them, lit by the sun and casting shadows](../images/api/addon-crystals.webp)

To try it:

1. Copy the folder and put Radiante's jar in its `libs/`.
2. With Java 25, run `gradle build` in it, or `./gradlew -p examples/addon build` from a copy of the repository. The mod comes
   out in `build/libs/`.
3. Put it in your `mods` folder with Radiante, enter a world and press `F5` to see yourself.

Everything is in one class,
[`Crystals.java`](../../examples/addon/src/main/java/com/example/crystals/Crystals.java), with a comment on each step. It is
the shortest way to start: change its name and its shapes.

## A real mod: Radiante Death Light

Minecraft burns a zombie or a skeleton when there is open sky right above it, wherever the sun is. With ray tracing the shadows are
real, and that looks wrong: a mob in the shade of a wall burns, and one under a small roof with the sun in its face does not.

Death Light asks Radiante where the sun is and traces rays towards it from the mob's head, waist and feet. If one gets through,
it burns. The mod can draw those rays: yellow for the ones that reach the sun, red for the ones something stops.

![The same skeletons with their rays drawn: three yellow ones up to the sun, and red ones that end at the wall](../images/api/deathlight-rays.webp)

The part that uses Radiante is this short:

```java
// The sun that lights the world, with the lean and turn the player gave it.
float radians = level.environmentAttributes().getDimensionValue(EnvironmentAttributes.SUN_ANGLE)
    * (float) (Math.PI / 180.0);
Vec3 toSun = RadianteApi.sunDirection(radians);

// From the head, the waist and the feet.
for (double height : new double[] {0.9, 0.5, 0.1}) {
    Vec3 from = mob.position().add(0.0, mob.getBbHeight() * height, 0.0);
    if (blocker(level, from, toSun) == null) {
        return true; // The sun reaches it: burn.
    }
}
return false; // In the shade.
```

`blocker` is the mod's own: Minecraft's ray cast against the blocks, letting glass and ice through. It uses two of the three parts
of the API: [`RadianteApi`](#radianteapi) for the sun and [`RadianteAddons`](#radianteaddons) for its four options. The whole code is on [GitHub](https://github.com/Gabrieli2806/RadianteDeathLight-26.3-Fabric), under the MIT
licence.

> [!TIP]
> Do not work out the sun from the time of day yourself. The player can lean and turn its path in Radiante's settings, and the
> shadows on screen would not match your mod.

## RadianteApi

```java
import com.g2806.radiante.api.RadianteApi;

if (RadianteApi.isRayTracingEnabled()) {
    // Radiante is drawing the world; Minecraft's own level passes are not running.
}

// The sun as Radiante draws it, following the player's sun path settings (lean and turn).
float sunAngle = level.environmentAttributes().getDimensionValue(EnvironmentAttributes.SUN_ANGLE);
Vec3 toSun = RadianteApi.sunDirection(sunAngle * (float) (Math.PI / 180.0));
Vec3 toMoon = RadianteApi.moonDirection(sunAngle * (float) (Math.PI / 180.0));
```

- `isRayTracingEnabled()`: true while Radiante traces the world. Code that draws with Minecraft's
  level render will not show up then; use `RadianteGeometry` for that.
- `sunDirection(angle)` and `moonDirection(angle)`: unit vectors from the world towards the sun and
  the moon, in world space. The angle is Minecraft's `SUN_ANGLE` in radians. The sun can lean and
  turn in Radiante's settings, so do not compute it yourself: this is the sun that lights the world
  and casts the shadows the player sees.
- `celestialTransform(angle)` and `moonTransform(angle)`: the same as a rotation matrix, for drawing
  things that move with the sky.

| Call | Gives back |
|---|---|
| `isRayTracingEnabled()` | `boolean` |
| `sunDirection(float sunAngleRadians)`, `moonDirection(...)` | `Vec3` of length 1, from the world to the sun or the moon |
| `celestialTransform(float sunAngleRadians)` | `Matrix4f`: the sun is on its +y, and the sky turns around its x |
| `moonTransform(float sunAngleRadians)` | `Matrix4f`: the moon is on its -y |

> [!WARNING]
> The angle is in **radians** and Minecraft's `SUN_ANGLE` is in degrees: multiply it as in the example.

[Radiante Death Light](#a-real-mod-radiante-death-light) uses `sunDirection`.

## RadianteGeometry

While Radiante traces the world, Minecraft's level passes do not run, so anything a mod draws there
by itself never reaches the screen. Entities, block entities and particles are already traced. For
the rest there are two ways in, both called every frame on the render thread while the world is
traced.

**A provider** writes quads with a texture:

```java
RadianteGeometry.register("mymod:debris", sink -> {
    Vec3 camera = sink.camera();
    VertexConsumer quads = sink.quads(Identifier.parse("minecraft:textures/atlas/blocks.png"),
        RadianteGeometry.Alpha.CUTOUT);
    for (Debris piece : MyMod.debris()) {
        // Four vertices make a quad; positions are relative to the camera.
        piece.emit(quads, camera, sink.partialTick());
    }
});
```

**A submitter** is for a mod that already submits models, items or text to Minecraft's
`SubmitNodeCollector`: the same calls, made on the collector it is given, are traced.

```java
RadianteGeometry.registerSubmitter("mymod:holograms", collector -> MyMod.submitHolograms(collector),
    false); // false: it does not cast shadows (light, markers, labels)
```

- `Alpha`: `OPAQUE` (cheapest), `CUTOUT` (texels there or not), `TRANSLUCENT` (glass-like), or
  `DITHERED` (a faded ghost, for previews and guides).
- `register(name, provider, castsShadows)`: pass `false` for previews, guides and markers.
- A second registration with the same name replaces the first; `unregister(name)` removes it.

What the provider is given each frame, the `sink`:

| Call | What it is |
|---|---|
| `camera()` | Where the camera is, a `Vec3`. **Give your positions relative to it:** take it away from the world position |
| `partialTick()` | From 0 to 1, how far the frame is between two ticks. Use it so that movement is smooth |
| `quads(texture, alpha)` | A `VertexConsumer` for one texture, by its `Identifier` or its `GpuTexture`. Good for this frame only |

For each corner call `addVertex(x, y, z)`, `setColor(r, g, b, a)` and `setUv(u, v)`; four corners make a face, and a triangle
repeats the last one. Normals are worked out by themselves.

| `Alpha` | For | Cost |
|---|---|---|
| `OPAQUE` | Solid things; the texture's alpha is ignored | The lowest |
| `CUTOUT` | Leaves, grates: each texel is there or not | Low |
| `TRANSLUCENT` | Glass, ice: you see through it | Higher |
| `DITHERED` | Ghosts, previews. The colour's alpha says how solid it looks | Low |

If something does not show:

| What happens | Why |
|---|---|
| It is far away or shakes as you walk | The camera's position was not taken away from the vertices |
| Nothing at all | The texture has to be one the game has loaded, and ray tracing has to be on |
| It is there with ray tracing off and not with it on | It is drawn in Minecraft's level render: draw it with a provider while `isRayTracingEnabled()` |
| It moves in jumps | `partialTick()` is not used |

## RadianteAddons

![Radiante's settings with the Addons section open: Death Light, with its icon and four checkboxes](../images/api/deathlight-settings.webp)

*Death Light's options, with its icon and version. The mod has no screen or file of its own for them.*

A mod built on Radiante (an *addon*) can put its options in Radiante's own settings screen instead of
writing a config screen and config file of its own. When at least one addon registers, the settings
get an **Addons** section at the end of the sidebar, with a heading per addon (its icon, name and
version) and its options under it. Without addons nothing changes. Clicking a heading (or Enter, Space
or a controller's A on it) folds that addon's options away or opens them again: with one addon they
start open, with two or more folded, and Radiante remembers each one's choice.

Addon options behave like Radiante's own: they are held until **Apply** or **Done**, **Undo** drops
them, **Reset to Defaults** puts them back to the addon's defaults, the search finds them (or all of
an addon's options by its name), the description panel shows their tooltip, and the keys and a
controller move through them.

Everything is in `com.g2806.radiante.api.RadianteAddons`; the rest of Radiante is internal. It is
plain Java with no loader-specific entrypoint, so the same call works on Fabric, NeoForge and Forge.
Call it once from your mod's **client** initialiser (Radiante is client-only):

```java
import com.g2806.radiante.api.RadianteAddons;
import java.util.List;
import net.minecraft.network.chat.Component;

public final class MyAddonClient {
    public static RadianteAddons.Setting<Boolean> debugRays;
    public static RadianteAddons.Setting<String> aiMode;
    public static RadianteAddons.Setting<Integer> range;

    public static void init() {
        RadianteAddons.Addon addon = RadianteAddons.register("mymod", Component.translatable("mymod.name"));

        debugRays = addon.toggle("debug_rays", Component.translatable("mymod.debug_rays"),
            Component.translatable("mymod.debug_rays.tooltip"), false);

        aiMode = addon.cycle("ai_mode", Component.translatable("mymod.ai_mode"),
            Component.translatable("mymod.ai_mode.tooltip"), List.of("off", "avoid_sun", "seek_shade"), "avoid_sun",
            value -> Component.translatable("mymod.ai_mode." + value));

        range = addon.slider("range", Component.translatable("mymod.range"),
            Component.translatable("mymod.range.tooltip"), 8, 64, 4, 16)
            .onChange(value -> MyAddon.LOGGER.info("Range is now {}", value));
    }
}
```

Then read a value wherever it is needed, from any thread (the server thread in single player
included): `if (MyAddonClient.debugRays.get()) { ... }`.

| Call | Shown as |
|---|---|
| `toggle(key, title, tooltip, default)` | a checkbox |
| `cycle(key, title, tooltip, values, default)` (optionally a `label` function) | a value that steps through `values` on click |
| `slider(key, title, tooltip, min, max, step, default)` | a slider of whole numbers |

Each of them gives back a `Setting`:

| Call | What it does |
|---|---|
| `get()` | The value in use. From any thread, as often as you like |
| `defaultValue()` | The default you gave |
| `key()` | The key you gave |
| `onChange(listener)` | Calls you with the new value when the player applies a change. Gives back the setting, to chain it |

- `id` is your mod id: Radiante shows the mod's version beside the title and keeps the values in
  `radiante/addons/<id>.properties`. Ids and keys use lowercase letters, digits, `_`, `-` and `.`.
- The icon left of the title is your mod's own, found by that id: the `icon` in `fabric.mod.json`,
  or the `logoFile` in `neoforge.mods.toml` / `mods.toml`. A square PNG of 32 x 32 or less is shown
  as it is (pixel art stays sharp); a larger one is scaled down. To show another texture, call
  `addon.icon(Identifier.fromNamespaceAndPath("mymod", "textures/gui/addon.png"))` after `register`.
  A missing or unreadable icon is logged once and the heading goes without one.
- Titles and tooltips are your own `Component`s; put their texts in your mod's lang files. The
  tooltip may be `null`. Keep it short: what the option does, and what changing it does.
- `onChange` listeners run on the client thread when the player applies a change.
- Mistakes do not break the settings screen: an invalid or repeated id or key, a default that is
  not one of the values, or a listener that throws is logged (`Radiante/addons`) and skipped. A
  setting that could not be listed still returns its default from `get()`.
- If your addon also runs on a dedicated server, do not call the API there: Radiante is not loaded
  on servers.

To make Radiante optional for your mod, keep the calls in a class you only load when Radiante is
present (for example after `FabricLoader.getInstance().isModLoaded("radiante")`).

## Stability

- Only `com.g2806.radiante.api` is public. Mixins into Radiante's other classes, or calls to them, can
  break in any version.
- The API keeps working across versions; new calls are added, and changes are listed in the
  changelog.
- Ideas for the API, or something your mod needs that is missing:
  [GitHub Issues](https://github.com/Gabrieli2806/Radiante/issues).
