#ifndef VPT_PHONE_KNOWN_GLSL
#define VPT_PHONE_KNOWN_GLSL

// What the picture already knows of a surface a ray met. One bounce and one lamp are traced for a pixel; the light those
// surfaces get themselves, from lamps, from the sun with its shadows and from each other, is taken from where they are in
// the picture, or from what the picture showed of them before. Light goes on so from frame to frame as far as it would.
// Needs phone_light.glsl, phone_soft.glsl and phone_memory.glsl.

// The light a surface sends back to a ray that came `from` another.
vec3 phoneSentBackKnown(PhoneSurface s, vec3 from) {
    ivec2 size = imageSize(outputImage);
    vec4 clip = worldUBO.cameraProjMat * (worldUBO.cameraEffectedViewMat * vec4(s.position, 1.0));
    vec2 at = (clip.xy / max(clip.w, 1e-3) * 0.5 + 0.5) * vec2(size);
    if (clip.w <= 0.05 || any(lessThan(at, vec2(0.0))) || any(greaterThanEqual(at, vec2(size)))) {
        return s.mat.albedo * phoneRememberedLight(s, from);
    }
    ivec2 pixel = ivec2(at);
    uvec4 place = imageLoad(phoneStateImage, ivec3(pixel, PHONE_SURFACE));
    vec4 sun = imageLoad(phoneLightImage, ivec3(pixel, PHONE_SUN));
    float off = 0.02 * length(s.position) + 0.06;
    if (sun.a == PHONE_NO_SUN || distance(uintBitsToFloat(place.xyz), s.position) > off ||
        dot(phoneUnpackNormal(place.w), s.face) < 0.9) {
        return s.mat.albedo * phoneRememberedLight(s, from);
    }
    // The soft light is last frame's: this frame's is under way.
    ivec2 cell = pixel / 2;
    vec4 before = imageLoad(phoneSoftImage, ivec3(cell, PHONE_SOFT_BEFORE_AT));
    before.xyz += vec3(lastWorldUBO.cameraPos.xyz - worldUBO.cameraPos.xyz);
    vec3 soft = phoneSameSurface(s.position, s.face, 2.0 * phoneReachOff(s.position), before) > 0.2 ?
                    imageLoad(phoneSoftImage, ivec3(cell, PHONE_SOFT_BEFORE)).rgb :
                    phoneAmbient(s);
    return sun.rgb * phoneSunShare(sun.a) + s.mat.albedo * (1.0 - s.mat.metallic) * soft;
}

#endif // VPT_PHONE_KNOWN_GLSL
