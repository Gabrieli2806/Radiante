#ifndef RAY_CONE_GLSL
#define RAY_CONE_GLSL

// Ray cones for texture level-of-detail. Each camera ray is treated as a thin cone one pixel wide; how wide it has
// grown where it hits a surface, compared with how much surface one texel covers, gives the mip level to read.

// How far a triangle's surface moves per unit of u and per unit of v, from its three corners. Solves the 2x2 system
// that maps the corners' UV differences onto their position differences. A triangle whose UVs are degenerate (no
// area in texture space) falls back to its two edge directions.
void computedposduDv(vec3 pos0, vec3 pos1, vec3 pos2, vec2 uv0, vec2 uv1, vec2 uv2, out vec3 dposdu, out vec3 dposdv) {
    vec3 edgeA = pos1 - pos0;
    vec3 edgeB = pos2 - pos0;
    vec2 uvEdgeA = uv1 - uv0;
    vec2 uvEdgeB = uv2 - uv0;

    float uvArea = uvEdgeA.x * uvEdgeB.y - uvEdgeA.y * uvEdgeB.x;
    if (abs(uvArea) < 1e-12) {
        dposdu = normalize(edgeA);
        dposdv = normalize(edgeB);
        return;
    }

    float invArea = 1.0 / uvArea;
    dposdu = (edgeA * uvEdgeB.y - edgeB * uvEdgeA.y) * invArea;
    dposdv = (-edgeA * uvEdgeB.x + edgeB * uvEdgeA.x) * invArea;
}

// Mip level for a cone of the given world-space radius: the radius measured in texels along u and v (whichever is
// larger), then log2 of that. Never below level 0.
float lodWithCone(sampler2D tex, vec2 uv, float coneRadiusWorld, vec3 dposdu, vec3 dposdv) {
    float worldPerU = max(length(dposdu), 1e-6);
    float worldPerV = max(length(dposdv), 1e-6);

    float spanU = coneRadiusWorld / worldPerU;
    float spanV = coneRadiusWorld / worldPerV;

    ivec2 baseSize = textureSize(tex, 0);
    float texelsCovered = max(spanU * float(baseSize.x), spanV * float(baseSize.y));

    float level = max(log2(max(texelsCovered, 1e-6)), 0.0);

    return level;
}

// The cone's spread after it scatters off a surface (Akenine-Moller et al. 2021, "Improved Shader and Texture Level
// of Detail Using Ray Cones", section 4). Blocks are flat, so the curvature term is zero; what widens the cone is the
// lobe the bounce was drawn from. A rough lobe sends the next ray anywhere within its width, so the footprint it has
// to cover where it lands is that width, not a pixel's: without this a diffuse bounce read the full-size texture far
// away and the light it brought back sparkled from frame to frame. A GGX lobe's half-width is about its alpha
// (roughness squared); a diffuse lobe is given RAY_CONE_DIFFUSE_SPREAD, a cone narrower than the hemisphere so the
// textures it lands on stay recognisable in the light they bounce. Lobe 0 is diffuse, 1 reflection, 2 refraction.
#ifndef RAY_CONE_DIFFUSE_SPREAD
#    define RAY_CONE_DIFFUSE_SPREAD 0.25
#endif
#endif
