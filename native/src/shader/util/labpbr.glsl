#ifndef LABPBR_GLSL
#define LABPBR_GLSL

// Decoding of LabPBR 1.3 resource-pack textures (colour, specular "_s" and normal "_n" maps) into the material the
// BSDF in disney.glsl works with, plus the colour rules for see-through blocks.

#define EPS 1e-6

#include <radiante/v1/material.glsl>

struct LabPBRMat {
    vec3 albedo;
    vec3 f0;
    float roughness;
    float metallic;
    float subSurface;
    float transmission;
    float ior;
    float emission;
    vec3 normal;
    float ao;
    float height;
};

// How much a glass colour reads as dull, dark glass (tinted glass) rather than coloured glass, from 0 to 1: low
// saturation and low brightness both count.
float glassDarkness(vec3 colour) {
    float brightest = max(colour.r, max(colour.g, colour.b));
    float darkest = min(colour.r, min(colour.g, colour.b));
    float saturation = brightest > 1e-3 ? (brightest - darkest) / brightest : 0.0;
    return (1.0 - smoothstep(0.4, 0.65, saturation)) * (1.0 - smoothstep(0.35, 0.6, brightest));
}

// The colour light picks up crossing a see-through block, after Bedrock RTX: the texture's hue at full brightness,
// applied as strongly as its alpha says the block is coloured. A stained pane's texture is a dark colour, and
// filtering by it as stored let hardly any light through, where Bedrock's stained glass throws bright clear colour.
vec3 glassTint(vec3 colour, float alpha) {
    float brightest = max(colour.r, max(colour.g, colour.b));
    vec3 hue = brightest > 1e-3 ? colour / brightest : vec3(1.0);
    // Tinted glass is meant to be dark, so it keeps part of its darkness and shows the world dimly instead of as
    // clearly as stained glass; coloured glass filters by its hue alone. Light crosses two faces of a block and each
    // applies this, so only a few percent make it through tinted glass.
    hue *= mix(1.0, pow(max(brightest, 0.0), 0.45), glassDarkness(colour));
    return mix(vec3(1.0), hue, smoothstep(0.0, 0.3, alpha));
}

#ifndef VPT_GLASS_TINT_MODEL
#    define VPT_GLASS_TINT_MODEL 0
#endif

// The colour a view ray picks up through one see-through surface, Bedrock style (VPT_GLASS_TINT_MODEL). This is the
// rule Bedrock's sun shadow applies to the same surfaces (observed; that camera rays get the same filter is
// INFERRED): the texture colour as stored, scaled by how clear the surface is, where the lower half of the alpha
// range counts as fully clear: colour * (1 - saturate(2 alpha - 1)).
vec3 viewGlassTintBedrock(vec3 colour, float alpha) {
    // A texel with no coverage has no colour of its own (Java textures leave such texels black or arbitrary, unlike
    // Bedrock's authored ones), so it is clear.
    if (alpha <= 1.0 / 255.0) { return vec3(1.0); }
    return colour * (1.0 - clamp(alpha * 2.0 - 1.0, 0.0, 1.0));
}

vec3 viewGlassTint(vec3 colour, float alpha) {
#if VPT_GLASS_TINT_MODEL != 0
    return viewGlassTintBedrock(colour, alpha);
#else
    return glassTint(colour, alpha);
#endif
}

// Builds the material from the three texels. LabPBR channels:
//   specular R  perceptual smoothness        specular G  F0 (below 230) or a metal id (230 and up)
//   specular B  porosity / subsurface (65+)  specular A  emission (255 means none)
//   normal RG   tangent-space normal XY      normal B    ambient occlusion slot (read from R here)  normal A  height
LabPBRMat convertLabPBRMaterial(vec4 texAlbedo, vec4 texSpecular, vec4 texNormal) {
    LabPBRMat mat;

    // Smoothness to roughness, then kept above a small floor (255 is meant to be very smooth, e.g. polished
    // granite, not a perfect mirror). LabPBR's linear roughness, (1 - smoothness)^2, is already GGX's alpha, and
    // Radiante squares its roughness into alpha (vptReflectionAlpha) as Bedrock does: the roughness kept here is
    // the perceptual one, 1 - smoothness. Squared twice, a pack's metals and polished stone (smoothness 0.8 to 0.9)
    // came out at alpha 0.001 to 0.002, mirrors, where LabPBR means 0.01 to 0.04 (#76).
    mat.roughness = radianteLabPbrRoughness(texSpecular.r);

    // Blue values below 65 are porosity, which is not used; 65-255 map to subsurface 0-1.
    mat.subSurface = radianteLabPbrSubsurface(texSpecular.b);

    int greenByte = int(round(texSpecular.g * 255.0));

    mat.metallic = 0.0;
    mat.transmission = 0.0;
    mat.ior = 1.5;
    mat.f0 = vec3(0.04);

    int emissionByte = int(round(texSpecular.a * 255.0));
    if (emissionByte == 255) {
        mat.emission = 0;
    } else {
        mat.emission = emissionByte / 254.0;
#if defined(VPT_EMISSION_MODEL) && VPT_EMISSION_MODEL != 0
        // Bedrock compatibility (observed: emission = MER green squared). Converted Bedrock packs store 4 x green,
        // capped at the top of LabPBR's range, so squaring the stored value brings back Bedrock's square law exactly
        // up to green 0.25 and keeps brighter sources at full strength (the multiplier above that is a run-time
        // value that is not known).
        mat.emission *= mat.emission;
#endif
        // Lamps, torches and glowstone slightly softer than the texture says: they lit rooms too strongly at night.
        mat.emission *= 0.55;
    }

    if (greenByte < 230) {
        // A dielectric whose F0 is stored directly.
        mat.metallic = 0.0;
        mat.albedo = texAlbedo.rgb;

        float specularValue = texSpecular.g;
        float F0 = max(specularValue, 0.02); // LabPBR's lower bound
        mat.f0 = vec3(F0);

        // The index of refraction that gives this F0 at normal incidence.
        float rootF0 = sqrt(F0);
        mat.ior = (1.0 + rootF0) / max(1.0 - rootF0, EPS);

        if (texAlbedo.a < 1.0 - EPS) {
            mat.transmission = 1.0;
            // Vanilla blends see-through blocks by alpha, so a half-opaque red pane still lets half of the scene
            // through untinted. Filtering by the full saturated colour made stained and tinted glass look almost
            // opaque; the alpha decides how strongly the colour filters instead.
            mat.albedo = glassTint(texAlbedo.rgb, texAlbedo.a);
            // A see-through block with subsurface authored (Radiante's own ice maps) is a translucent solid rather
            // than glass, and its alpha says how much of it is solid. The surface is always hit and shaded and only
            // the remainder of the light passes through - vanilla's blend without per-pixel hit-or-miss noise.
            if (mat.subSurface > 0.0) {
                mat.transmission = 1.0 - texAlbedo.a;
                mat.albedo = texAlbedo.rgb;
            }
            // Vanilla glass, stained glass and panes come without a specular map, and a missing map decodes as fully
            // rough, which scatters the light going through them so they look frosted. With nothing authored, a
            // see-through block is taken to be smooth glass.
            if (texSpecular.r <= 0.0 && texSpecular.g <= 0.0 && texSpecular.b <= 0.0 && texSpecular.a <= 0.0) {
                mat.roughness = 0.02;
                mat.f0 = vec3(0.04);
                mat.ior = 1.5;
            }
        }
    } else if (greenByte <= 237) {
        // One of LabPBR's predefined metals: reflectance from measured optical constants, no diffuse.
        mat.metallic = 1.0;
        mat.f0 = radianteMetalF0(greenByte);
        mat.albedo = mat.f0;
    } else if (greenByte < 255) {
        // 238-254, left unassigned by LabPBR: partly metallic, (value - 237) / 18. Bedrock RTX packs blend
        // metalness smoothly (gems sit near one half), and converted as strictly metal or not their surfaces broke
        // up into mirror and plain texels. Only Radiante's Bedrock conversion writes these values.
        mat.metallic = float(greenByte - 237) / 18.0;
        mat.albedo = texAlbedo.rgb;
        mat.f0 = mix(vec3(0.04), texAlbedo.rgb, mat.metallic);
    } else {
        // 255: a metal coloured by its albedo texture.
        mat.metallic = 1.0;
        mat.albedo = texAlbedo.rgb;
        mat.f0 = texAlbedo.rgb;
    }

    // Much longer than one, an RG pair is not a normal at all: a texture with no normal map, or an empty texel of one, reads
    // (0, 0) and decodes to (-1, -1). Used as a normal it lay flat along the texture's diagonal and faced away from
    // any view down that diagonal, so smooth floors went dark in rings, in a disc ahead of the camera looking that
    // way. The face's own normal is used instead.
    mat.normal = radianteLabPbrNormal(texNormal.xy);

    mat.ao = texNormal.x;
    mat.height = texNormal.w;

    return mat;
}

#endif
