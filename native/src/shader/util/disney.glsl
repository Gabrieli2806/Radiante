// Surface scattering for LabPBR materials: a principled (Burley-style) BSDF with four lobes - diffuse, dielectric
// specular, metal specular, and rough glass (reflection plus transmission) - each a GGX microfacet lobe apart from
// the diffuse one.
//
// Background reading for the models used here:
//   Burley, "Physically Based Shading at Disney" (SIGGRAPH 2012 course notes)
//   Burley, "Extending the Disney BRDF to a BSDF with Integrated Subsurface Scattering" (SIGGRAPH 2015)
//   Walter et al., "Microfacet Models for Refraction through Rough Surfaces" (EGSR 2007)
//   Heitz, "Sampling the GGX Distribution of Visible Normals" (JCGT 2018)
//
// Everything is evaluated in a local frame where the shading normal is +Z. The lobe sampling order and the number
// of random draws per call are part of the renderer's contract (what gathers the light over frames sees the same
// sequence every time), so they must stay as they are.

#include "common/shared.hpp"
#include "labpbr.glsl"
#include "random.glsl"

#ifndef DISNEY_GLSL
#    define DISNEY_GLSL

// Local frame (X, Y, Z axes given in world space) -> world.
vec3 ToWorld(vec3 X, vec3 Y, vec3 Z, vec3 V) {
    return V.x * X + V.y * Y + V.z * Z;
}

// World -> local frame.
vec3 ToLocal(vec3 X, vec3 Y, vec3 Z, vec3 V) {
    return vec3(dot(V, X), dot(V, Y), dot(V, Z));
}

// Builds a tangent and bitangent around N. World up is the helper axis unless N is (almost) exactly along it.
void Onb(in vec3 N, inout vec3 T, inout vec3 B) {
    vec3 helper = abs(N.z) < 0.9999999 ? vec3(0, 0, 1) : vec3(1, 0, 0);
    T = normalize(cross(helper, N));
    B = cross(N, T);
}

// (1 - u)^5, the Schlick Fresnel falloff.
float SchlickWeight(float u) {
    float oneMinus = clamp(1.0 - u, 0.0, 1.0);
    float sq = oneMinus * oneMinus;
    return sq * sq * oneMinus;
}

// Draws a microfacet normal from the GGX distribution of normals visible from V (local frame, alpha ax / ay).
// Stretch the view to the unit-roughness configuration, pick a point on the projected hemisphere (a disc whose far
// half is squashed by the view's tilt), lift it onto the hemisphere, then unstretch.
vec3 SampleGGXVNDF(vec3 V, float ax, float ay, float r1, float r2) {
    vec3 viewStretched = normalize(vec3(ax * V.x, ay * V.y, V.z));

    float xyLenSq = viewStretched.x * viewStretched.x + viewStretched.y * viewStretched.y;
    vec3 axisA = xyLenSq > 0 ? vec3(-viewStretched.y, viewStretched.x, 0) * inversesqrt(xyLenSq) : vec3(1, 0, 0);
    vec3 axisB = cross(viewStretched, axisA);

    // A uniform point on the unit disc.
    float radius = sqrt(r1);
    float angle = 2.0 * PI * r2;
    float discA = radius * cos(angle);
    float discB = radius * sin(angle);
    // Squash the half of the disc that the tilted view does not see.
    float blend = 0.5 * (1.0 + viewStretched.z);
    discB = (1.0 - blend) * sqrt(1.0 - discA * discA) + blend * discB;

    vec3 normalStretched =
        discA * axisA + discB * axisB + sqrt(max(0.0, 1.0 - discA * discA - discB * discB)) * viewStretched;

    return normalize(vec3(ax * normalStretched.x, ay * normalStretched.y, max(0.0, normalStretched.z)));
}

// A direction from the von Mises-Fisher distribution around mu with concentration kappa (used to jitter towards the
// sun disc), from two uniform numbers: xi.x picks the cosine to mu (inverted CDF), xi.y the angle around it.
vec3 SampleVMFXi(vec2 xi, vec3 mu, float kappa) {
    kappa = max(kappa, 0.1);

    float xiCos = xi.x;
    float tail = exp(-2.0 * kappa);
    float cosToMu = 1.0 + (1.0 / kappa) * log(xiCos + (1.0 - xiCos) * tail);

    cosToMu = clamp(cosToMu, -1.0, 1.0);

    float xiAngle = xi.y;
    float around = 2.0 * PI * xiAngle;
    float alongA = cos(around);
    float alongB = sin(around);

    vec3 helper = abs(mu.z) < 0.999 ? vec3(0, 0, 1) : vec3(1, 0, 0);
    vec3 perpA = normalize(cross(helper, mu));
    vec3 perpB = cross(mu, perpA);

    float sinToMu = sqrt(max(0.0, 1.0 - cosToMu * cosToMu));
    return normalize(cosToMu * mu + sinToMu * (alongA * perpA + alongB * perpB));
}

// How bright a glowing texel of a Bedrock pack appears, on top of the Emission Brightness setting.
// Bedrock RTX shows it at 5 x (MER green)^2 x its emissive multiplier x the texel's colour, with the multiplier
// at 1, as Bedrock RTX has it. The setting defaults to 12, which reaches the shaders as 0.12; 100 / 12 cancels
// that out.
const float VPT_BEDROCK_EMISSIVE_MULTIPLIER = 1.0;
const float VPT_BEDROCK_SEEN_EMISSION = 5.0 * VPT_BEDROCK_EMISSIVE_MULTIPLIER * (100.0 / 12.0);

// GGX alpha for a roughness. Bedrock RTX floors it for any positive roughness (its exact-zero mirror is a separate
// path in that shader). The see-through lobes (glass, translucent blocks) use the same width, since a pack's zero
// roughness otherwise gave them no width at all.
float vptReflectionAlpha(float roughness) {
    return max(0.001, roughness * roughness);
}

// Combines the view and light masking terms: a plain product normally, the height-correlated-style combination
// Bedrock RTX was observed to use itself.
float vptReflectionMasking(float viewMask, float lightMask) {
    return viewMask * lightMask / max(viewMask + lightMask - viewMask * lightMask, 1e-8);
}

// Exact unpolarised Fresnel reflectance of a dielectric interface. eta is n_incident / n_transmitted.
float DielectricFresnel(float cosThetaI, float eta) {
    float sinTransSq = eta * eta * (1.0f - cosThetaI * cosThetaI);

    // Past the critical angle everything reflects.
    if (sinTransSq > 1.0) return 1.0;

    float cosTrans = sqrt(max(1.0 - sinTransSq, 0.0));

    float perpendicular = (eta * cosTrans - cosThetaI) / (eta * cosTrans + cosThetaI);
    float parallel = (eta * cosThetaI - cosTrans) / (eta * cosThetaI + cosTrans);

    return 0.5f * (perpendicular * perpendicular + parallel * parallel);
}

// Reflectance of a glass or water interface, for the camera-visible glass/water transport (not the microfacet
// lobes).
//
// Bedrock compatibility: approximates Bedrock RTX's observed behaviour for the shape; the critical-angle cosine
// derived from the two indices is INFERRED (Bedrock reads it from a table whose values are not known). It is
// Schlick's approximation with the incidence cosine remapped to reach 1 exactly at the critical angle, which keeps
// total internal reflection continuous. With eta = n_incident / n_transmitted:
//   F0 = ((1 - eta) / (1 + eta))^2,   cc = sqrt(1 - 1/eta^2) when eta > 1 (else 0)
//   t  = clamp(1 + (cos - 1) / (1 - cc), 0, 1),   F = F0 + (1 - F0) * (1 - t)^5
// Model 0 is the exact dielectric Fresnel Radiante has always used.
#ifndef VPT_FRESNEL_MODEL
#    define VPT_FRESNEL_MODEL 0
#endif
#include "util/bedrock_transport.glsl"

float vptInterfaceFresnel(float cosThetaI, float eta) {
    return bedrockInterfaceFresnel(cosThetaI, eta);
}

#endif
