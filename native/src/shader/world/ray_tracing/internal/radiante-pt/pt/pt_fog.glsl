#ifndef VPT_PT_FOG_GLSL
#define VPT_PT_FOG_GLSL

// Fog settings, the state of the glass the camera looked through (which tints the fog behind it), and the small
// helpers the fog and the outputs share (finite checks, the half float clamp). Moved verbatim out of world.rgen.

// Under water: the distance (blocks) over which the view fades to about a third, and how bright the water fog is
// against the sky's light.
#ifndef UNDERWATER_VISIBILITY
#    define UNDERWATER_VISIBILITY 22.0
#endif
#ifndef UNDERWATER_FOG_TINT
#    define UNDERWATER_FOG_TINT vec3(0.03, 0.2, 0.42)
#endif
#ifndef UNDERWATER_FOG_LIGHT
#    define UNDERWATER_FOG_LIGHT 0.35
#endif
// How fast the water's own glow darkens with the camera's depth, in visibilities: at 0.5, twenty blocks down in
// water one sees 22 blocks in, about two thirds of it is left.
// In the smallest bodies of water (waterBodyShallowness 1, a pool): how many times further the view under water
// reaches, how much lighter the colour it fades into is, and how thin a Bedrock pack's water is to look through.
#ifndef UNDERWATER_SMALL_BODY_VISIBILITY
#    define UNDERWATER_SMALL_BODY_VISIBILITY 4.0
#endif
#ifndef UNDERWATER_SMALL_BODY_BRIGHTNESS
#    define UNDERWATER_SMALL_BODY_BRIGHTNESS 1.6
#endif
#ifndef UNDERWATER_SMALL_BODY_DENSITY
#    define UNDERWATER_SMALL_BODY_DENSITY 0.35
#endif
#ifndef UNDERWATER_DEPTH_DIMMING
#    define UNDERWATER_DEPTH_DIMMING 0.5
#endif
// By day, the daylight that lights what the camera sees under water has come down through the water above it first
// (Beer-Lambert, at the water's own absorption per block): this many blocks of it at the very surface, for the way
// down to what is seen and back, plus the camera's depth below the surface; and how strongly that water absorbs
// against the water's coefficients. The eye holds the exposure it had above water (exposure.comp), so without it the
// view under a noon sky stayed as bright as the land above, a pale wash instead of a dim blue-green that darkens on
// the way down. At night it is left out: the night look under water was already right, and the little light there is
// is mostly the blocks' own near the camera.
#ifndef UNDERWATER_DAY_COLUMN
#    define UNDERWATER_DAY_COLUMN 2.0
#endif
#ifndef UNDERWATER_DAY_ABSORPTION
#    define UNDERWATER_DAY_ABSORPTION 1.5
#endif
// The least of the daylight left, per channel, however deep: the floor of a deep ocean still shows by day.
#ifndef UNDERWATER_DAY_MIN_LIGHT
#    define UNDERWATER_DAY_MIN_LIGHT 0.03
#endif

// Lava and powder snow are as thick as vanilla's fog in them says: what gets through at the distance where vanilla's
// fog ends (worldUBO.fogEnd), which vanilla sets for the camera's entity: a block in lava, five with Fire Resistance,
// two in powder snow, half the render distance for a spectator in either. Vanilla's fog is linear and is whole there;
// the medium thins exponentially and never is, so it is taken as whole where this much is left.
#ifndef MEDIUM_FOG_END_TRANSMITTANCE
#    define MEDIUM_FOG_END_TRANSMITTANCE 0.01
#endif

// In lava: the glow it shows where it is too thick to see through. The glow is matched by eye, through the tone
// mapping, to vanilla's lava fog colour on screen (0x991A00): the tone curve's contrast crushes a dim green to black,
// so the linear colour itself (0.318, 0.0103, 0.0) showed a flat dark red.
#ifndef LAVA_GLOW
#    define LAVA_GLOW vec3(0.5, 0.064, 0.0)
#endif
// How far the eye is held below what the lava's glow meters (world.rgen meters the glow itself while the camera is in
// lava), so it shows vanilla's dark red instead of a mid tone.
#ifndef LAVA_EXPOSURE_SCALE
#    define LAVA_EXPOSURE_SCALE 0.3
#endif

// In powder snow: unlike lava it gives off no light of its own: it shows the light around it, lit by the sky over the
// camera and at POWDER_SNOW_SHADE of it under a roof. Its colour is matched by eye, through the tone mapping, to vanilla's powder
// snow fog on screen under an open noon sky (183, 195, 200): the hue is vanilla's, and it stands well above white
// because the tone curve's shoulder holds a bright mist down (it reaches about 166 of vanilla's 183).
#ifndef POWDER_SNOW_COLOR
#    define POWDER_SNOW_COLOR vec3(3.0, 3.45, 3.65)
#endif
#ifndef POWDER_SNOW_SHADE
#    define POWDER_SNOW_SHADE 0.2
#endif
// The least light powder snow shows: vanilla draws its fog in the same colour by night and in a cave, and with only the
// sky's light it went near black at night and the effect was barely there. A dim snow-grey mist instead.
#ifndef POWDER_SNOW_MIN_LIGHT
#    define POWDER_SNOW_MIN_LIGHT 0.12
#endif
// How far the eye is held below what the snow's light meters where no sky reaches it: the eye adapted to a roofed
// snow all the way and showed it as bright as under the open sky, where vanilla's goes a darker grey. Eased from 1
// under the open sky to this under a roof.
#ifndef POWDER_SNOW_SHADE_EXPOSURE
#    define POWDER_SNOW_SHADE_EXPOSURE 0.05
#endif

// The Nether's distance fog and the sky it leaves behind, at this share of vanilla's fog colour. The fog is light here,
// and a cavern lit by lava alone is metered up to the brightest exposure (64 times): vanilla's dark red (0.2) came out
// as a flat pink sky.
#ifndef NETHER_FOG_SCALE
#    define NETHER_FOG_SCALE 0.012
#endif

// The Nether's counterpart: how far the eye is held below what the meter would bring it to, so a cavern lit by lava
// stays a dim cavern with a dark red haze. Lava is kept orange by holding down what it shows (NETHER_GLOW_SCALE,
// pt_material.glsl), not by the eye: held as low as lava asked (0.15), torchlit rock was near black. At 0.25 the
// rock beside a sea of lava was still a few dark reds against one bright sheet; lava shows by its own rule
// whatever the eye does (ptShapeLava), so the eye was opened to 0.35 for the rock alone. With Local Tone Mapping
// lifting the dark rock on its own, 0.35 left the Nether one flat, bright red from the lava to the far walls: at 0.28,
// with the lifting kept low in the Nether (tone_mapping.frag), the lava stands out of a dark, red cavern.
#ifndef NETHER_EXPOSURE_SCALE
#    define NETHER_EXPOSURE_SCALE 0.28
#endif

// Radiante PT's picture by day, against what the meter would bring it to.
#ifndef BEDROCK_DAY_EXPOSURE_SCALE
#    define BEDROCK_DAY_EXPOSURE_SCALE 0.85
#endif
// How the picture is held against the meter's in each weather (main_light_meter.glsl): rain, a thunderstorm (on top
// of the rain's), snow. The eye adapts to whatever light there is, so a darker sky alone came out as bright as a clear
// day after a moment: the weather's mood has to be held here. At 0.9 and 0.72 (and at 0.7) rain still looked about as
// bright as a clear day once the eye had settled.
#ifndef WEATHER_RAIN_EXPOSURE
#    define WEATHER_RAIN_EXPOSURE 0.55
#endif
#ifndef WEATHER_STORM_EXPOSURE
#    define WEATHER_STORM_EXPOSURE 0.5
#endif
#ifndef WEATHER_SNOW_EXPOSURE
#    define WEATHER_SNOW_EXPOSURE 1.05
#endif

#ifndef END_EXPOSURE_SCALE
#    define END_EXPOSURE_SCALE 0.4
#endif

// The colour of the glass (and sheets of water) the camera's ray passed straight through before what it shows; the
// fog laid over the pixel afterwards lies mostly beyond that glass, so it is tinted by it as well.
vec3 g_passThroughTint = vec3(1.0);
// What that glass added on the way (its faint reflection of the sky, the streaks of a sheet of water).
vec3 g_passThroughRadiance = vec3(0.0);
// The veils the camera's ray went through (util/alpha_mode.glsl): their colour by how much of each is seen, how much
// they leave of what is behind, and where the one that hides most of the pixel was last frame (w 1 where there is
// one). The denoiser's albedo and motion are of the pixel as it is seen, not of what lies behind.
vec3 g_veilColour = vec3(0.0);
float g_veilThrough = 1.0;
vec4 g_veilPrevious = vec4(0.0);
// How deep in the view the nearest one is, 0 without any: the depth DLSS Ray Reconstruction is handed. Given what lies
// behind a board, its letters stood alone before the sky, thin as they are, and with every jitter one seemed to have
// gone and had its history dropped (bias_mask.comp): they flickered and lost strokes.
float g_veilDepth = 0.0;
// The light they added to the pixel, for NRD (main_primary.glsl).
vec3 g_veilRadiance = vec3(0.0);
// The light other surfaces send the veils is gathered by one ray, from the one seen the most (main_primary.glsl): the
// colour of all that take light, and that one's share of the pixel, place and side.
vec3 g_veilLit = vec3(0.0);
float g_veilLitShare = 0.0;
vec3 g_veilOrigin = vec3(0.0);
vec3 g_veilNormal = vec3(0.0);

void clearVeils() {
    g_veilColour = vec3(0.0);
    g_veilThrough = 1.0;
    g_veilLit = vec3(0.0);
    g_veilLitShare = 0.0;
    g_veilPrevious = vec4(0.0);
    g_veilRadiance = vec3(0.0);
    g_veilDepth = 0.0;
}
// How far along the camera's ray that glass is. Only the fog beyond it is seen through it: the fog between the camera
// and a far window is not, and tinting all of it left distant stained and clear glass standing out of the haze,
// dark and coloured, instead of fading into it like the blocks around.
float g_passThroughDistance = 0.0;

// The tint of the glass the camera looked through, for fog that reaches fogDistance along the ray: the share of the
// fog in front of the glass is left untinted.
vec3 fogGlassTint(float fogDistance) {
    vec3 tint = clamp(g_passThroughTint, vec3(0.0), vec3(1.0));
    if (g_passThroughDistance <= 0.0 || fogDistance >= INF_DISTANCE * 0.5) { return tint; }
    float inFront = clamp(g_passThroughDistance / max(fogDistance, 1e-3), 0.0, 1.0);
    return mix(tint, vec3(1.0), inFront);
}
// The first glass the camera's ray passed through asks for its reflection of the world (Bedrock Fresnel): where it
// starts, which way it goes, and how much of it is seen. Traced after the view behind (glassReflection).
bool g_glassReflection = false;
vec3 g_glassReflectionOrigin = vec3(0.0);
vec3 g_glassReflectionDirection = vec3(0.0);
vec3 g_glassReflectionWeight = vec3(0.0);
uint g_glassReflectionMedium = 0u;

void applyFog(vec3 radiance,
              float t,
              float fogStart,
              float dBase,
              float dFog,
              vec3 fogRadiance,
              out vec3 foggedRadiance,
              out float transmittance,
              out vec3 additiveRadiance) {
    float opticalDepth = 0.0;

    if (t <= fogStart) {
        opticalDepth = t * dBase;
    } else {
        float distOutside = fogStart;
        float distInside = t - fogStart;
        opticalDepth = (distOutside * dBase) + (distInside * dFog);
    }

    transmittance = exp(-opticalDepth);
    additiveRadiance = fogRadiance * (1.0 - transmittance) * fogGlassTint(t);
    foggedRadiance = radiance * transmittance + additiveRadiance;
}

// How much of the day it is for the light under water: 1 with the sun up in the overworld, 0 at night and elsewhere.
float underwaterDaylight() {
    return worldUBO.skyType == 1 ? smoothstep(-0.05, 0.15, celestialSunDirection().y) : 0.0;
}

// The share of the daylight left in the water the camera looks through (UNDERWATER_DAY_COLUMN), per channel: red goes
// first, so the view turns blue-green as well as darker the deeper the camera is. 1 at night and out of water.
vec3 underwaterDaylightColumn() {
    if (skyUBO.cameraSubmersionType != 1) { return vec3(1.0); }
    float column = UNDERWATER_DAY_COLUMN + waterCameraDepth();
    vec3 left = exp(-waterMediumExtinction(1.0) * column * max(UNDERWATER_DAY_ABSORPTION, 0.0));
    left = max(left, vec3(UNDERWATER_DAY_MIN_LIGHT));
    return mix(vec3(1.0), left, underwaterDaylight());
}

#include "util/numeric.glsl"

// Radiance as it may be written to the half float images the denoiser and the tone mapper read: nothing that is not a
// number, and nothing past what a half float holds. A sun glint off smooth ice or the core of a beacon went over
// that, was stored as infinity, and came out of the tone mapper (infinity divided by infinity) as a black dot in
// the brightest spot of the picture.
const float STORED_RADIANCE_LIMIT = 60000.0;

vec3 storedRadiance(vec3 value) {
    return vec3(isnan(value.r) ? 0.0 : clamp(value.r, 0.0, STORED_RADIANCE_LIMIT),
                isnan(value.g) ? 0.0 : clamp(value.g, 0.0, STORED_RADIANCE_LIMIT),
                isnan(value.b) ? 0.0 : clamp(value.b, 0.0, STORED_RADIANCE_LIMIT));
}

#endif // VPT_PT_FOG_GLSL
