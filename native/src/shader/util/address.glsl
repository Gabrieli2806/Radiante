#ifndef RADIANTE_ADDRESS_GLSL
#define RADIANTE_ADDRESS_GLSL

// The address of a buffer in the GPU's memory, as the tables of addresses hold it: its low 32 bits, then its high ones.
// Not a uint64_t, as a GPU may trace rays and have no 64 bit integers (the Adreno 740 of a Galaxy S23, whose driver
// refuses every shader that asks for them). A buffer_reference is made of it as of a uint64_t.
#extension GL_EXT_buffer_reference_uvec2 : require

#define GpuAddress uvec2

bool isNoAddress(GpuAddress address) {
    return (address.x | address.y) == 0u;
}

#endif // RADIANTE_ADDRESS_GLSL
