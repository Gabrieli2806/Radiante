#ifndef RADIANTE_V1_MATERIAL_GLSL
#define RADIANTE_V1_MATERIAL_GLSL

// What a resource pack's maps say a surface is made of, from either of the two kinds there are: LabPBR 1.3, the one of Java
// Edition's packs (a _s and a _n texture beside the colour), and Bedrock RTX's (MER: metalness, emission, roughness). One
// struct for both, so that what follows need not know which it was. Pure functions, no uniform and no texture. Part of
// radiante/v1, where functions are only ever added and what one returns for an input never changes.

struct RadianteMaterial {
    vec3 albedo;      // the colour, linear
    vec3 f0;          // what it reflects of light from straight ahead, a colour
    float roughness;  // as the eye has it, 0 a mirror to 1 chalk; square it for the alpha of GGX
    float metallic;   // 0 stone, wood, cloth to 1 bare metal
    float emission;   // how much it glows, 0 to 1
    float subsurface; // how much light goes in and comes out elsewhere, 0 to 1
    float porosity;   // how much water it soaks up, 0 to 1
    float occlusion;  // how open its dents are to the light, 0 to 1
    float height;     // how high the texel stands, 0 the lowest to 1 the face itself
    vec3 normal;      // in the texture's own space, z out of the face
};

// ---- LabPBR 1.3, one value at a time. Textures as sampled, 0 to 1.

// _s red, how smooth it is. Never quite a mirror: the smoothest a map can say is polished stone.
float radianteLabPbrRoughness(float red) {
    return mix(0.01, 1.0, 1.0 - red);
}

// _s green at 230 to 237 of 255: one of the metals the format names, by what they reflect at red, green and blue. In order
// iron, gold, aluminium, chrome, copper, lead, platinum and silver. Anything else: black.
vec3 radianteMetalF0(int id) {
    if (id < 230 || id > 237) { return vec3(0.0); }
    // Compared one by one and not looked up in a table: the driver of an Adreno 830 cannot compile a long shader that
    // indexes an array of constants ("relative address offset overflow").
    vec3 n = vec3(1.0);
    vec3 k = vec3(0.0);
    if (id == 230) { // iron
        n = vec3(2.9114, 2.9497, 2.5845);
        k = vec3(3.0893, 2.9318, 2.7670);
    }
    if (id == 231) { // gold
        n = vec3(0.18299, 0.42108, 1.3734);
        k = vec3(3.4242, 2.3459, 1.7704);
    }
    if (id == 232) { // aluminium
        n = vec3(1.3456, 0.96521, 0.61722);
        k = vec3(7.4746, 6.3995, 5.3031);
    }
    if (id == 233) { // chrome
        n = vec3(3.1071, 3.1812, 2.3230);
        k = vec3(3.3314, 3.3291, 3.1350);
    }
    if (id == 234) { // copper
        n = vec3(0.27105, 0.67693, 1.3164);
        k = vec3(3.6092, 2.6248, 2.2921);
    }
    if (id == 235) { // lead
        n = vec3(1.9100, 1.8300, 1.4400);
        k = vec3(3.5100, 3.4000, 3.1800);
    }
    if (id == 236) { // platinum
        n = vec3(2.3757, 2.0847, 1.8453);
        k = vec3(4.2655, 3.7153, 3.1365);
    }
    if (id == 237) { // silver
        n = vec3(0.15943, 0.14512, 0.13547);
        k = vec3(3.9291, 3.1900, 2.3808);
    }
    // Fresnel's equations for a conductor, met head on.
    vec3 lost = 4.0 * n;
    vec3 whole = (n + 1.0) * (n + 1.0) + k * k;
    return 1.0 - lost / whole;
}

// _s blue: up to 64 of 255 how porous it is, from 65 on how much light shines into it.
float radianteLabPbrPorosity(float blue) {
    return blue * 255.0 < 64.5 ? blue * 255.0 / 64.0 : 0.0;
}
float radianteLabPbrSubsurface(float blue) {
    const float from = 65.0 / 255.0;
    return max((blue - from) / (1.0 - from), 0.0);
}

// _s alpha: how much it glows, where 255 stands for not at all.
float radianteLabPbrEmission(float alpha) {
    int level = int(round(alpha * 255.0));
    return level == 255 ? 0.0 : float(level) / 254.0;
}

// _n red and green, the normal; its third part follows from the two. What is no normal (an empty texel, a texture without
// the map) leaves the face as it is.
vec3 radianteLabPbrNormal(vec2 redGreen) {
    vec2 across = redGreen * 2.0 - 1.0;
    float length2 = dot(across, across);
    if (length2 > 1.21) { return vec3(0.0, 0.0, 1.0); }
    return vec3(across, max(sqrt(max(1.0 - length2, 0.0)), 0.01));
}

// ---- The whole material

// From LabPBR's two maps and the surface's colour, linear. A pack without them samples as 0 in _s and as a flat normal.
RadianteMaterial radianteLabPbrMaterial(vec3 albedo, vec4 specular, vec4 normalMap) {
    int green = int(round(specular.g * 255.0));
    RadianteMaterial material;
    material.albedo = albedo;
    material.roughness = radianteLabPbrRoughness(specular.r);
    material.metallic = green >= 230 ? 1.0 : 0.0;
    material.f0 = vec3(max(specular.g, 0.02));
    if (green >= 230) { material.f0 = albedo; }
    if (green >= 230 && green <= 237) { material.f0 = material.albedo = radianteMetalF0(green); }
    // 238 to 254 mean nothing in the format. Radiante writes them where it converts a Bedrock pack, for metal in part.
    if (green >= 238 && green <= 254) {
        material.metallic = float(green - 237) / 18.0;
        material.f0 = mix(vec3(0.04), albedo, material.metallic);
    }
    material.porosity = radianteLabPbrPorosity(specular.b);
    material.subsurface = radianteLabPbrSubsurface(specular.b);
    material.emission = radianteLabPbrEmission(specular.a);
    material.normal = radianteLabPbrNormal(normalMap.rg);
    material.occlusion = normalMap.b;
    material.height = normalMap.a;
    return material;
}

// From Bedrock RTX's map (mer: metalness, emission, roughness as sampled) and the surface's colour, linear. The normal is
// the face's: Bedrock packs bring a height or a normal map of their own beside it.
RadianteMaterial radianteBedrockMaterial(vec3 albedo, vec3 mer) {
    RadianteMaterial material;
    material.albedo = albedo;
    material.roughness = mer.b;
    material.metallic = mer.r;
    material.f0 = mix(vec3(0.04), albedo, mer.r);
    // Its glow goes by the square, as Bedrock has it.
    material.emission = mer.g * mer.g;
    material.subsurface = 0.0;
    material.porosity = 0.0;
    material.occlusion = 1.0;
    material.height = 1.0;
    material.normal = vec3(0.0, 0.0, 1.0);
    return material;
}

#endif
