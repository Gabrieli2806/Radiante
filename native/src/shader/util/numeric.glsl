#ifndef UTIL_NUMERIC_GLSL
#define UTIL_NUMERIC_GLSL

// Small numeric helpers every kind of shader can use: no bindings, no stage-specific built-ins. They were written out
// in each file that needed them, and one copy changed without the others is how two shaders come to disagree.

bool finiteFloat(float value) {
    return !isnan(value) && !isinf(value);
}

bool finiteVec3(vec3 value) {
    return !any(isnan(value)) && !any(isinf(value));
}

// Relative luminance of a linear Rec. 709 colour.
float luminance709(vec3 color) {
    return dot(color, vec3(0.2126, 0.7152, 0.0722));
}

// A direction in two numbers, -1 to 1 (octahedral), and back.
vec2 octEncode(vec3 direction) {
    direction /= max(abs(direction.x) + abs(direction.y) + abs(direction.z), 1e-8);
    vec2 folded = (1.0 - abs(direction.yx)) * vec2(direction.x >= 0.0 ? 1.0 : -1.0, direction.y >= 0.0 ? 1.0 : -1.0);
    return direction.z >= 0.0 ? direction.xy : folded;
}

vec3 octDecode(vec2 encoded) {
    vec3 direction = vec3(encoded, 1.0 - abs(encoded.x) - abs(encoded.y));
    float fold = max(-direction.z, 0.0);
    direction.x += direction.x >= 0.0 ? -fold : fold;
    direction.y += direction.y >= 0.0 ? -fold : fold;
    return normalize(direction);
}

#endif
