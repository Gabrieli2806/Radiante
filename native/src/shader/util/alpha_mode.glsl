#ifndef ALPHA_MODE_GLSL
#define ALPHA_MODE_GLSL

// How a surface's texture alpha is interpreted. The value lives in the same per-geometry field as the text modes
// (text_mode.glsl, 1-8), which is why the modes added later start at 9.

const uint ALPHA_MODE_OPAQUE = 0u;
const uint ALPHA_MODE_CUTOUT = 1u;
const uint ALPHA_MODE_TRANSPARENT = 2u;
// Thin see-through geometry that has to stay visible, such as smoke or a server's half-clear item textures. What the
// camera sees of it is laid over what is behind by its alpha (a veil, below). For other rays the any-hit shader keeps a
// hit with a probability equal to alpha, and a kept hit is then shaded like an opaque surface; treated as ordinary
// transparency it would be shaded as clear glass and disappear.
const uint ALPHA_MODE_STOCHASTIC = 9u;
// Multiplicative decals (the block-breaking cracks). Vanilla blends them as dst * src * 2: mid grey leaves the block
// alone and only darker texels darken it. A veil as well, of alpha * (1 - 2 * luma) (decalAlpha), in the texel's own
// dark colour.
const uint ALPHA_MODE_DECAL = 10u;

// Additive layers (vanilla's glowing eyes on endermen, spiders and phantoms). Added on top of what is behind, so
// black texels have no effect. The any-hit shader keeps only texels that carry some colour; a kept hit is shaded
// opaque and casts no shadow.
const uint ALPHA_MODE_ADDITIVE = 11u;

// Frost on glass (GlassFrost on the Java side): a pixel of it is there once the snow has grown the frost as far as its
// rank, which the vertex's glow holds (the frost does not glow). The any-hit shaders decide; it is shaded as cut-out.
const uint ALPHA_MODE_GLASS_FROST = 12u;

// How much of the frost on glass has grown, 0 to 1, from the snow's wetness (RainExposure): it follows the snow in as
// it falls and out once it stops, as the snow on the ground does.
float glassFrostGrowth(float snowWetness) {
    return smoothstep(0.02, 0.8, clamp(snowWetness, 0.0, 1.0));
}

// A veil: a surface seen through in part that has a look of its own (a server's item textures, the plate behind a name
// or a hologram, smoke, the cracks of a block being broken). Kept at random by its alpha, each pixel showed the veil in
// one frame and what lies behind it in the next, and the denoiser left a speckle of the two. The camera's view meets
// every one instead and goes on through it, the veil laid over what is behind by its alpha (ptBedrockGlassHit). From
// VEIL_SOLID up there is next to nothing to see through it, and it is taken for solid.
const float VEIL_CLEAR = 0.05;
const float VEIL_SOLID = 0.9;
// Each veil costs the view a ray more, of the few it has (VPT_PRIMARY_TRACE_STEP_LIMIT): after this many steps the ones
// further on are kept at random. Of particles (thin) only the nearest: a cloud of smoke is many of them deep, each with
// its lights' shadow rays, and little is left to see behind the first.
uint veilMaxSteps(bool thin) { return thin ? 1u : 5u; }
// What a surface without a material of its own reflects seen straight on.
const float VEIL_F0 = 0.04;

bool alphaModeIsVeil(uint alphaMode) {
    return alphaMode == ALPHA_MODE_STOCHASTIC || alphaMode == ALPHA_MODE_DECAL;
}

// The share of a crack's texel that shows: vanilla's dst * src * 2 leaves the block as it is at mid grey.
float decalAlpha(float alpha, vec3 texel) {
    return alpha * clamp(1.0 - 2.0 * dot(texel, vec3(0.2126, 0.7152, 0.0722)), 0.0, 1.0);
}

// Cutout surfaces (leaves, grass) are solid where alpha reaches this and absent elsewhere.
const float CUTOUT_ALPHA_THRESHOLD = 0.5;

// The coverage a surface is shaded with. Opaque is always fully covered; the hit-or-miss modes (stochastic, decal,
// additive) were already decided in the any-hit shader, so anything barely visible that got through is treated as
// a full hit; cutout snaps at the threshold; plain transparency keeps its alpha.
float resolveSurfaceAlpha(float alpha, uint alphaMode) {
    alpha = clamp(alpha, 0.0, 1.0);

    if (alphaMode == ALPHA_MODE_OPAQUE) { return 1.0; }

    if (alphaMode == ALPHA_MODE_STOCHASTIC || alphaMode == ALPHA_MODE_DECAL || alphaMode == ALPHA_MODE_ADDITIVE) {
        return alpha >= 0.05 ? 1.0 : 0.0;
    }

    if (alphaMode == ALPHA_MODE_CUTOUT) {
        return alpha >= CUTOUT_ALPHA_THRESHOLD ? 1.0 : 0.0;
    }

    return alpha;
}

#endif
