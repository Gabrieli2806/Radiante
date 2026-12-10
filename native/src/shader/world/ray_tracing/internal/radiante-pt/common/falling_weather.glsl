#ifndef VPT_COMMON_FALLING_WEATHER_GLSL
#define VPT_COMMON_FALLING_WEATHER_GLSL

// How a rain streak or a snowflake looks where the view passes through it: the light it adds and what it lets
// through of the view behind. Shared by the hit shader (pt/pt_glass.glsl, a view seen straight through water or
// glass) and the ray generation shader (pt/pt_weather_view.glsl, the camera's own view). Needs skyUBO, skyFull,
// common/celestial.glsl and hooks/falling_weather.glsl.

// How bright a raindrop streak is: the share of the light around it that it sends to the eye at full coverage.
#ifndef VPT_RAIN_STREAK_BRIGHTNESS
#    define VPT_RAIN_STREAK_BRIGHTNESS 1.0
#endif
#ifndef VPT_RAIN_OPACITY
#    define VPT_RAIN_OPACITY 0.0
#endif
// The streak's light at Rain Streaks 100 %: the share of the overcast sky over it that a falling drop gives back.
// There is no floor: a fixed light, however faint, is what the eye opened up for a dark night shows as bright white
// streaks; at night rain shows where it dims the lit ground behind it (Rain Opacity) and by the night sky's glint.
const float RAIN_STREAK_SKY = 0.35;
// A snowflake's light against the overcast sky's (a white surface lit by it), and how much of the view it hides.
const float SNOWFLAKE_SKY = 1.0;
const float SNOWFLAKE_OPACITY = 0.9;

// coverage: how much of the pixel the streak or flake covers, 0..1. snowColour: the flake's texel times its vertex
// colour (unused for rain). position: the point, camera-relative, for a pack's hook.
void vptFallingWeatherLook(float coverage, vec3 snowColour, vec3 position, bool snow, out vec3 light, out vec3 tint) {
    // Only the sky: the weather's vertices carry full light levels everywhere, so they cannot say where a lamp is.
    vec3 skyUp = texture(skyFull, vec3(0.0, 1.0, 0.0)).rgb;
    vec3 overcast = vec3(0.1) * smoothstep(-0.3, 0.3, celestialSunDirection().y);
    vec3 sky = mix(skyUp, overcast, skyUBO.rainGradient);
    if (snow) {
        // A flake is lit as a white surface under the overcast it falls from, and hides what is behind it.
        light = snowColour * sky * SNOWFLAKE_SKY * coverage;
        tint = vec3(1.0 - coverage * SNOWFLAKE_OPACITY);
    } else {
        float opacity = clamp(VPT_RAIN_OPACITY, 0.0, 1.0);
        // By the square of the coverage: a streak was kept at random by its coverage and then lit by it, so the faint
        // edges of the texture showed little; met wherever it is there at all, the rain came out twice as dense.
        float glint = coverage * coverage * max(VPT_RAIN_STREAK_BRIGHTNESS, 0.0) * (1.0 + 2.0 * opacity);
        light = sky * RAIN_STREAK_SKY * glint;
        // Rain Opacity: how much of the view a streak takes away, a little blue-grey.
        tint = mix(vec3(1.0), vec3(0.82, 0.90, 1.0), coverage * coverage * opacity);
    }
#ifndef RADIANTE_HOOK_FALLING_WEATHER_DEFAULT
    // A pack's rain and snow (hooks/falling_weather.glsl).
    hookFallingWeather(light, tint, coverage, position, snow);
    light = max(light, vec3(0.0));
    tint = clamp(tint, vec3(0.0), vec3(1.0));
#endif
}

#endif
