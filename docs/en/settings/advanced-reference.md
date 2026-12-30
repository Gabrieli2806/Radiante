[← Settings](../settings.md) · [Index](../README.md)

# Advanced settings reference

<!-- Written by dev/docs.py from the mod's texts and defaults: change those, not this page. -->

Every fine-tuning setting that shows with **Advanced** on and has no place on the page of its section, with its range and default. The defaults are the look of Bedrock RTX; you do not need any of these to play. A setting only shows when what it belongs to is in use: Upscaler with that upscaler, Denoiser with NRD.

## Quality

### Upscaler

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Pre Exposure** | 0.0 – 16.0 | 1.0 | Brightness hint passed to XeSS. Leave it at 1 unless XeSS ghosts or flickers in very bright or dark scenes. |

## Image

### Exposure & Tone

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Middle Grey** | 0.0 – 1.0 | 0.18 | Brightness auto exposure aims the average scene at. Higher is brighter overall. |
| **Luminance Min (Log2)** | -24.0 – 0.0 | -12.0 | Darkest light level, in stops, auto exposure measures. Anything darker is ignored. |
| **Luminance Max (Log2)** | 0.0 – 24.0 | 4.0 | Brightest light level, in stops, auto exposure measures. Anything brighter is ignored. |
| **Low Percent** | 0.0 – 1.0 | 0.005 | Share of the darkest pixels auto exposure leaves out, so a few black spots do not brighten the picture. |
| **High Percent** | 0.0 – 1.0 | 0.99 | Pixels above this share are left out of auto exposure as highlights, so the sun and lamps do not darken the picture. |
| **Min exposure** | 0.0 – 8.0 | 0.01 | Lowest exposure auto exposure may use. Raise it to keep very bright scenes from going too dark. |
| **Enable Auto Exposure** | On / Off | On | Adjusts brightness to the scene, like an eye. Off uses Manual Exposure. |
| **Center Metering Percent** | 1.0 – 100.0 | 20.0 | Size of the screen area Center metering looks at, in %. |
| **Manual Exposure** | 0.0 – 8.0 | 1.0 | Fixed exposure used when auto exposure is off. Higher is brighter. |
| **White Point** | 0.0 – 64.0 | 32.0 | Light level the White Point tone curves show as pure white. Higher keeps more highlight detail but looks darker. |
| **Should Clamp Output** | On / Off | On | Clips the final colours to the screen's range. Leave it on. |
| **Bloom** | On / Off | Off | Bright light bleeds into a soft glow around it. |
| **Bloom Intensity** | 0.0 – 4.0 | 0.08 | How strong bloom is. Higher gives a stronger glow around bright light. |
| **Bloom Scatter** | 0.0 – 1.0 | 0.7 | How far bloom spreads. Higher gives a wider, softer glow. |
| **Bloom Threshold** | 0.0 – 64.0 | 1.0 | Brightness below which nothing blooms. 0 lets everything glow a little. |
| **Bloom Level 1 Weight (finest)** | 0.0 – 4.0 | 1.0 | Strength of the tightest bloom, right around bright spots. |
| **Bloom Level 2 Weight** | 0.0 – 4.0 | 1.0 | Strength of the second, slightly wider bloom level. |
| **Bloom Level 3 Weight** | 0.0 – 4.0 | 1.0 | Strength of the third, wider bloom level. |
| **Bloom Level 4 Weight (widest)** | 0.0 – 4.0 | 1.0 | Strength of the widest bloom, the haze far around bright light. |
| **Shadow Contrast End** | -8.0 – 4.0 | -4.0 | Brightness below which Shadow Contrast acts. Higher reaches into brighter tones. |
| **Gamma** | 0.5 – 3.0 | 1.0 | Gamma applied at the end. Changes how bright the mid-tones look. |
| **Bedrock Curve Dynamic Range (stops)** | 2.6 – 20.0 | 15.0 | Range of brightness, in stops, the Bedrock-style curve fits on screen. Higher keeps more shadow detail with less contrast. |
| **Bedrock Curve Max Brightening (stops)** | 0.0 – 16.0 | 0.0 | Most the Bedrock-style curve may brighten dark parts, in stops. 0 never lifts them. |
| **Bedrock Curve Shadow Min Slope** | 0.0 – 1.0 | 0.38 | Least contrast the Bedrock-style curve keeps in shadows. Higher keeps dark areas from going flat. |
| **Filmic Saturation Correction** | 0.0 – 2.0 | 1.0 | Bedrock's filmic saturation correction, which adjusts colour in bright parts like film. 0 turns it off. |
| **Color Balance Red** | 0.0 – 4.0 | 1.0 | Multiplies the red in the image. Above 1 is warmer. |
| **Color Balance Green** | 0.0 – 4.0 | 1.0 | Multiplies the green in the image. |
| **Color Balance Blue** | 0.0 – 4.0 | 1.0 | Multiplies the blue in the image. Above 1 is cooler. |
| **Local Tone Mapping Shadow Lift** | 0.0 – 1.0 | 0.5 | The share of Local Tone Mapping by which the parts much darker than the rest are lifted. Lower keeps caves and night dark; 1 lifts them as far as the highlights are brought down. |

### Camera Effects

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Motion Blur Samples** | 4 – 16 | 10 | Samples along each Motion Blur smear. Higher is smoother and slower. |

## Lighting

### Light

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Direct Light Strength** | 0.0 – 32.0 | 1.0 | How bright light-emitting blocks look when you see them directly. Does not change the light they cast. |
| **Indirect Light Strength** | 0.0 – 64.0 | 16.0 | How much light glowing blocks and held lights cast on their surroundings. Higher lights up rooms and caves more. |

## Sky & Water

### Clouds

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Clouds in Reflections** | On / Off | On | Volumetric clouds also show in reflections and through glass and water. Off is a little faster. |
| **Reflected Cloud View Steps** | 16 – 24 | 20 | Steps through clouds seen in reflections and through glass. Higher is smoother and slower. |
| **Reflected Cloud Light Steps** | 4 – 6 | 5 | Steps towards the sun that shade clouds seen in reflections. Higher is more accurate and slower. |
| **Reflected Cloud Ambient Steps** | 2 – 4 | 3 | Steps for sky light on clouds seen in reflections. Higher is more accurate and slower. |
| **Cloud Reflection Max Roughness** | 0.0 – 1.0 | 0.12 | Surfaces rougher than this stop reflecting volumetric clouds. Higher shows clouds on more surfaces, at a cost. |
| **Clouds in Clear Weather** | Few · Medium · Many | Medium | How cloudy the sky is in clear weather. |

### Atmosphere

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Planet Radius** | 1000.0 – 10000.0 | 6360.0 | Radius of the planet in the sky model, in km. Changes how the horizon and sunsets are coloured. |
| **Atmosphere Top Radius** | 1000.0 – 10000.0 | 6460.0 | Radius of the outer edge of the atmosphere, in km. Further above the planet gives a thicker, hazier atmosphere. |
| **Rayleigh Scale Height** | 0.0 – 100.0 | 8.0 | How high the air that turns the sky blue reaches, in km. Higher gives a deeper blue sky and redder sunsets. |
| **Mie Scale Height** | 0.0 – 20.0 | 1.2 | How high the haze near the ground reaches, in km. Higher gives a whiter, hazier sky. |
| **Mie Anisotropy** | -0.99 – 0.99 | 0.8 | How much the haze glows around the sun. Higher gives a tighter, brighter glow. |
| **Celestial Size** | -1.0 – 1.0 | 0.02 | Lowest view angle the sky is worked out for. Below it the sky keeps the horizon's colour; higher raises that line. |

### Water

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Water Surface** | Vanilla · Realistic · Bedrock | Bedrock | The shape of the water surface. Vanilla: the resource pack's own surface. Realistic: fine, moving waves. Bedrock: ripples that drift over each other, as in Bedrock RTX. |

### Fog

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Bedrock Volumetric Fog** | On / Off | On | Uses Bedrock RTX's own fog, a 50-block volume from the pack's fog settings, in place of biome haze and Radiante's fog. |
| **Biome Fog Sun Glow** | 0.0 – 0.95 | 0.75 | How much the biome haze glows when you look towards the sun. Higher gives a brighter glow there and less elsewhere. |
| **Fog Brightness Limit** | 0.25 – 16.0 | 4.0 | Caps how bright one spot of volumetric fog can get. Lower removes sparkles; higher allows brighter light shafts. |

### Stars

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Star Min Size** | 0.01 – 4.0 | 0.5 | Size of the smallest stars. Each star gets a size between this and Star Max Size. |
| **Star Max Size** | 0.01 – 4.0 | 0.7 | Size of the largest stars. Each star gets a size between Star Min Size and this. |
| **Star Radius** | 1.0 – 4000.0 | 400.0 | How far away the star dome is drawn. Farther makes every star look smaller. |

## Performance

### Denoiser

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **History Frames** | 8 – 60 | 30 | How many frames the light is averaged over. Higher is calmer when still and smears longer when the light changes. Changes without a rebuild. |
| **Spatial Passes** | 2 – 6 | 5 | How many passes of the spatial filter, each reaching twice as far. Fewer is sharper and noisier. Changes without a rebuild. |
| **Anti Firefly** | On / Off | On | Removes single very bright dots, such as a bounce that found a flame by chance. |

### Renderer

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **PBR Sampling Mode** | Nearest · Bilinear | Nearest | How resource pack normal and height maps are read. Nearest keeps the crisp pixel look; Bilinear smooths between pixels. |
| **Transparent Split Mode** | Deterministic · Stochastic | Deterministic | How water and glass share out reflection and refraction. Deterministic: both traced every frame, sharper. Stochastic: one picked at random per frame, cheaper but noisier. Radiante PT only. |
| **Use Jitter** | On / Off | On | Shifts the view by a fraction of a pixel each frame, so the upscaler and denoiser recover fine detail. Off is more jagged. |
| **Use SHaRC** | On / Off | On | Caches bounced light in the world, so extra bounces are cheap and less noisy. Off is slower, and bounced light looks darker. Radiante PT only. |

## Other

### Other settings

| Control | Range / Values | Default | What it does |
|---|---|---|---|
| **Bedrock Water Distance Limit** | On / Off | On | Water dims light over at most 50 blocks, as in Bedrock RTX, so long views through water do not go black. |
