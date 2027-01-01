# Images

Screenshots used by the docs (`docs/en`, `docs/es`), the READMEs and the Radiante page on the website.

## Structure

| Folder | Content | Format |
|---|---|---|
| `ui/` | Settings screens | PNG |
| `scenes/` | `hero` (README and site header) and `distant-horizons` | WebP, quality 90 |
| `android/` | The phone page's: taken on a Galaxy Z Fold 7 at its 2520x1080, in Photo Mode but for `playing` | WebP, quality 92 |
| `compare/` | Comparisons, one file per variant: `<id>-<variant>.webp` | WebP, quality 90 |

The gallery (`docs/en/gallery.md`, `docs/es/galeria.md`) is eighteen `off` / `on` pairs in `compare/`; the `on` half is
also listed as a scene, with no second copy. They were taken in Photo Mode at 2560x1440 with DLAA, the Vanilla RTX pack
and Ultra quality, and made smaller. For the `off` half set **FOV Effects** to 0: flying widens Minecraft's view and not
Photo Mode's, and the two would not line up. `raytracing-off` / `raytracing-on` are the river again, under the name the
website's first comparison asks for.

The comparisons of the settings pages are in the same scenes: `quality` in the cherry valley, `styles` on the taiga lake,
`upscalers` in front of the metals and `volumetric-fog` in the lush cave. `quality` and `upscalers` are plain screenshots,
since Photo Mode's averaging would hide what they compare. After a change that rebuilds the pipeline, wait for
`[compile] built` in the log: until then the world is drawn without ray tracing.

`manifest.json` is the source of truth: it lists every image with its alt text in English and
Spanish (`ui[]`, `scenes[]`) and every comparison with its title, caption and variants
(`compare[]`). Paths are relative to this folder. The website reads the images straight from
GitHub (`raw.githubusercontent.com/.../docs/images/<file>`), so it never bundles copies.

Comparisons with two variants are shown on the site as a draggable split; with three or more, the
reader picks which two to compare. Markdown cannot slide, so the docs show them side by side or one
after another.

## Replacing an image

1. Take it at **1920x1080**. Everything is shot with DLAA unless its label says otherwise; the `quality` pair uses
   the DLSS mode of each level.
2. Save it with the **same name** in the same folder: PNG for `ui/`, WebP quality 90 for
   `scenes/` and `compare/`.
3. Commit. The docs and the site pick it up; nothing else to change.

For a new image or comparison, add it to `manifest.json` (id, file, alt or title/caption/variants,
in `en` and `es`) and reference it from the docs.

## Still missing

- Bedrock `.mcpack`: the same scene with the pack on and off, and the resource pack list showing it.
- Atmosphere: Java vs. Bedrock sky at the same time of day.
- Frame generation: the F3 counter showing real vs. generated frames.
- The "Radiante: ray tracing unavailable" screen.
- HDR: a bright scene with HDR on vs. off (a photo of the screen works better than a screenshot), and the three
  pages of Calibrate HDR.
- The Presets screen, the Shader Packs screen and a pack's settings page.

The docs mark each of these with a `Screenshot pending` / `Captura pendiente` comment.

## Other pictures

Calibrate HDR shows two pictures of its own, `dark.png` and `bright.png` in
`common/src/main/resources/assets/radiante/textures/gui/hdr_calibration/` (960x540). Replace them with the same names.
