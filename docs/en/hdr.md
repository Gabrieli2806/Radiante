[← Back to index](README.md)

# HDR

On an HDR display, sunlight, lava, lamps and reflections go brighter than white instead of clipping to flat white.

## Turn it on

1. Turn HDR on in Windows: Settings → System → Display → HDR, for your monitor. A monitor that supports HDR is not
   enough: Windows has to be using it. On Linux, turn it on in the display settings of a desktop that has HDR, as GNOME;
   this has not been tried there yet.
2. In Radiante, turn on **HDR Output** (Image section).
3. Press **Apply**: the window goes over to HDR at once. If the setting says it is on but not running, HDR is off in
   Windows for the display the game is on.

| Control | Range | Default | Applies |
|---|---|---|---|
| HDR Output | On / Off | Off | On Apply |
| HDR Peak Brightness | 200 – 4000 nits | 1000 | On Apply |
| HDR Paper White | 80 – 400 nits | 200 | On Apply |

- **Peak Brightness:** the brightest your display can show. Use your monitor's specification or Windows' HDR
  Calibration. The sun and lava up close are fitted under it.
- **Paper White:** how bright menus, text and ordinary surfaces look. In practice, the overall brightness: raise it
  in a bright room, lower it in a dark one. To see the game as bright as with HDR Output off, match Windows' **SDR
  content brightness** (Settings → System → Display → HDR): its slider at N is 80 + 4 × N nits, so 40 is 240.

> [!NOTE]
> Frame generation is not available while HDR Output is on.

The window takes scRGB, or HDR10 where the system offers only that. The F3 screen says which.

## Calibrate HDR

**Calibrate HDR**, under HDR Output once HDR is running, sets the same two values with pictures instead of numbers:

1. Lower the peak until the marks in the square show, then raise it until they just disappear.
2. Choose paper white on two pictures of the game: in the dark one the trees behind the camp should just show, and in the
   bright one the ice should not look washed out.
3. Check the result: the sun stands at the peak you set. If its paler middle and the thin clouds before it are lost in one
   flat white, the peak is higher than your display goes: go back and lower it. Then **Done** and **Apply**.

![HDR Calibration: choosing paper white and checking the result](../images/ui/hdr-calibration.png)

## Check that HDR is really on

**HDR Debug View** (Debug section, with Advanced on) tints blue everything shown in SDR range. Whatever keeps its
colour is being shown in real HDR. It is not saved and turns off at the next start.

<!-- Screenshot pending: the same scene with an intense light source, HDR on vs. off. A photo of the screen captures the difference better than a PNG, which displays in SDR. -->
