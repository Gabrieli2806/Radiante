#ifndef VPT_WATER_LIGHT_GLSL
#define VPT_WATER_LIGHT_GLSL

// What water takes of the light on its way through it, a block. Needs skyUBO.
//
// Water Murkiness (VPT_WATER_DENSITY) is the water's own as seen from inside it: clearer water also lets the daylight through to
// the bottom, colours and all, and scatters less of it. For the view alone it left everything the same blue, only visible from
// further off, behind a glow that grew as the water cleared. Seen from above the water stays as its pack or biome has it, and so
// does the light under water thicker than that.
#ifndef VPT_WATER_DENSITY
#    define VPT_WATER_DENSITY 1.0
#endif

float waterLightDensity() {
    return skyUBO.cameraSubmersionType == 1 ? clamp(float(VPT_WATER_DENSITY), 0.0, 1.0) : 1.0;
}
vec3 waterLightExtinction() { return max(skyUBO.waterExtinction.rgb, vec3(0.0)) * waterLightDensity(); }

#endif // VPT_WATER_LIGHT_GLSL
