[← Back to index](README.md)

# Radiante Flux and Radiante PT

Radiante has two ray tracers: two ways of working out the same light. You choose one in **Ray Tracer**, in the
[Quality](settings/quality-and-upscaling.md) section of the settings.

- **Radiante Flux** is the current one. It draws many more frames a second with nearly the same look, and new features are made
  for it.
- **Radiante PT (deprecated)** is the first one, the path tracer Radiante was born with. It still works and you can keep using
  it, but it gets no new features.

> [!NOTE]
> In version 1.4.0 the game still starts with Radiante PT and calls Flux experimental. From the next version a new install
> starts with Flux, and the menu says that PT is deprecated. An install that already has PT keeps it until you change it.

## The same place with each one

A cave with light from outside:

<!-- compare -->
| Radiante PT (deprecated) | Radiante Flux |
|---|---|
| ![A lush cave at sunrise, drawn by Radiante PT](../images/compare/tracer-lush-pt.webp) | ![The same cave, drawn by Radiante Flux](../images/compare/tracer-lush-flux.webp) |

Water and trees in the open:

<!-- compare -->
| Radiante PT (deprecated) | Radiante Flux |
|---|---|
| ![A lake in a taiga, drawn by Radiante PT](../images/compare/tracer-lake-pt.webp) | ![The same lake, drawn by Radiante Flux](../images/compare/tracer-lake-flux.webp) |

Metal and reflections:

<!-- compare -->
| Radiante PT (deprecated) | Radiante Flux |
|---|---|
| ![Blocks of metal, drawn by Radiante PT](../images/compare/tracer-metals-pt.webp) | ![The same blocks, drawn by Radiante Flux](../images/compare/tracer-metals-flux.webp) |

They are screenshots of a game being played, not photos: with DLSS Ultra Performance and Ray Reconstruction, at 1920x1080 on an
RTX 5070. In the lake, a frame took the graphics card **8.3 ms with Radiante PT and 3.1 ms with Flux**. How much you gain depends on
the place, the settings and the card.

## Which one to use

| | Radiante Flux | Radiante PT (deprecated) |
|---|---|---|
| Light | Very close to PT's, with less work per pixel | The most accurate |
| Speed | Much faster | The slowest |
| Noise is cleaned by | Flux itself, or DLSS Ray Reconstruction | DLSS Ray Reconstruction, or NRD |
| Runs on | Any GPU with ray queries, Android phones too | GPUs with ray tracing pipelines |
| New features | Yes | No |

**Use Flux** to play. **Use PT** if a shader pack asks for it, or to compare the light with the most accurate one.

## How to change it

1. Open the settings with `F6` and stay in **Quality**.
2. Change **Ray Tracer** and press **Apply**. The shaders compile for a few seconds while you keep playing.

The upscalers, frame generation, HDR and resource packs work the same with both. If the row is not there, your graphics card
only runs one of them, and that one is in use.

## How they work

Both follow rays of light through the real world of the game, not through what is on screen, so what is behind you shows in a
mirror and lights the room.

- **Radiante PT** sends a ray from each pixel and follows it from surface to surface, a few bounces each frame. The result is
  exact and very grainy, and a denoiser (DLSS Ray Reconstruction or NRD) turns it into a clean picture.
- **Radiante Flux** splits the work into small steps: what the camera sees, the sun, the lamps, the soft light, reflections. It
  keeps the light it has worked out on the faces of the blocks around you and uses it again the next frame, so it traces fewer
  rays and the picture comes out clean.

## What Flux does its own way

- **Light Bounces, ReSTIR, the radiance cache and Water Checkerboard** are Radiante PT's. With Flux those settings do nothing: they
  are hidden, or grey with **Advanced** on.
- Flux has [settings of its own](settings/quality-and-upscaling.md): Full-Resolution Light, Soft Light Rays, Light Updates and
  Sharp Shadows in Reflections. The Quality Level sets them for you.
- **Shader packs** built on Radiante work with both. One that brings its own path tracer is drawn by PT, even with Flux chosen, and
  the Shader Packs screen says so.
- **Photo Mode** with its Denoiser off takes PT's reference picture whichever you play with.

The design of Flux, step by step, is in the [developer documentation](../dev/flux.md).
