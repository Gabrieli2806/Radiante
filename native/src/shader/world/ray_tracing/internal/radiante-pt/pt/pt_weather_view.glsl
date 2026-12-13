#ifndef VPT_PT_WEATHER_VIEW_GLSL
#define VPT_PT_WEATHER_VIEW_GLSL

// The rain and snow the camera sees, looked for along each stretch of its view with a ray of their own.
//
// They used to be met by the view's own ray: a streak was a hit, its hit shader added it to the weather layer, and the
// view was traced again from there. Every pixel with a streak in it paid for the whole world twice more (the streak's
// hit shader and a second walk of the acceleration structure), and the sheets the any-hit shader turned down on the
// way were walked again too: over the sea in rain the frame took 17 to 19 ms against 11 to 12 ms this way (RTX 5070).
// Here the world is traced without them, and a ray that only sees the weather (its mask) runs over the same stretch,
// stopping at what the view hit. Its any-hit shader (shadow.rahit, WEATHER_VIEW_QUERY) keeps the two nearest streaks or flakes
// and turns every one down, so no hit shader runs; the look is the same function the hit shader used.
//
// Needs pt/pt_bindings.glsl, common/weather_layer.glsl and common/falling_weather.glsl.

const float WEATHER_VIEW_NONE = 1e30;

// The view's weather between origin and tMax: at most budget streaks or flakes (two a pixel over the whole view,
// as before), nearest first, laid over the picture through the view's throughput so far.
void traceWeatherView(vec3 origin, vec3 direction, float tMax, float coneWidth, float coneSpread, vec3 throughput,
                      inout int budget) {
    if (budget <= 0 || !(tMax > 0.0)) { return; }
    // The shadow rays of the view share this payload and leave what they ask (pad0) as it is between them: a plain
    // shadow ray after this one was taken for a weather query, and the sun lit nothing.
    ShadowRay kept = shadowRay;
    shadowRay.radiance = vec3(WEATHER_VIEW_NONE, 0.0, 0.0);
    shadowRay.throughput = vec3(WEATHER_VIEW_NONE, 0.0, 0.0);
    shadowRay.insideBoat = 0u;
    shadowRay.pad0 = WEATHER_VIEW_QUERY;
    shadowRay.waterTransmission = vec3(coneWidth, coneSpread, 0.0);
    shadowRay.nearestWaterT = 0.0;
    traceRayEXT(topLevelAS, gl_RayFlagsNoOpaqueEXT | gl_RayFlagsSkipClosestHitShaderEXT, WEATHER_MASK, 0, 0, 0, origin,
                0.0001, direction, tMax, 1);
    vec3 streaks[2] = vec3[2](shadowRay.radiance, shadowRay.throughput);
    shadowRay = kept;
    for (int i = 0; i < 2; ++i) {
        vec3 streak = streaks[i];
        if (budget <= 0 || !(streak.x < tMax)) { return; }
        bool snow = streak.z > 0.0;
        vec3 light;
        vec3 tint;
        vptFallingWeatherLook(streak.y, vec3(streak.z), origin + direction * streak.x, snow, light, tint);
        // What the weather hides of the view is the same for every colour over the picture: its mean.
        vptWeatherLayerAdd(throughput * light, 1.0 - (tint.r + tint.g + tint.b) / 3.0);
        budget--;
    }
}

#endif
