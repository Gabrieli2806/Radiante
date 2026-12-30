#pragma once

#include <cstddef>
#include <cstdint>
#include <span>
#include <unordered_map>
#include <vector>

namespace gpu {

// How a shader makes a pointer (a buffer_reference) out of an address it read as a uint64_t.
enum class PointerForm : int {
    Convert = 0, // OpConvertUToPtr, as glslang writes it
    Halves = 1,  // OpBitcast to a uvec2, then to the pointer: what glslang writes for GL_EXT_buffer_reference_uvec2
    Whole = 2,   // OpBitcast of the 64 bits to the pointer: what DXC writes for vk::RawBufferLoad
};

// The module with every OpConvertUToPtr written in another form, for drivers that have no such instruction: Qualcomm's
// for the Adreno 740 fails the pipeline ("Instruction OpConvertUToPtr not supported"). All three mean the same address.
// Empty when there is nothing to change: no such instruction, the form is Convert, or it is not whole SPIR-V.
inline std::vector<uint32_t> withPointerForm(std::span<const uint32_t> spirv, PointerForm form) {
    constexpr size_t kHeaderWords = 5;
    constexpr size_t kIdBound = 3;
    constexpr uint32_t OpTypeInt = 21;
    constexpr uint32_t OpTypeVector = 23;
    constexpr uint32_t OpConvertUToPtr = 120;
    constexpr uint32_t OpBitcast = 124;
    if (form == PointerForm::Convert || spirv.size() <= kHeaderWords || spirv[0] != 0x07230203u) return {};

    uint32_t uintType = 0;
    uint32_t uvec2Type = 0;
    size_t conversions = 0;
    for (size_t at = kHeaderWords; at < spirv.size();) {
        const uint32_t count = spirv[at] >> 16;
        if (count == 0 || at + count > spirv.size()) return {};
        const uint32_t *w = spirv.data() + at;
        switch (spirv[at] & 0xFFFFu) {
            case OpTypeInt:
                if (count == 4 && w[2] == 32 && w[3] == 0) uintType = w[1];
                break;
            case OpTypeVector:
                if (count == 4 && uintType != 0 && w[2] == uintType && w[3] == 2) uvec2Type = w[1];
                break;
            case OpConvertUToPtr:
                if (count != 4) return {};
                conversions++;
                break;
            default: break;
        }
        at += count;
    }
    if (conversions == 0) return {};

    uint32_t bound = spirv[kIdBound];
    std::vector<uint32_t> out;
    out.reserve(spirv.size() + conversions * 4 + 8);
    out.insert(out.end(), spirv.begin(), spirv.begin() + kHeaderWords);
    // A type may be declared once only: the uvec2 is added where the module has none, right after the uint it is made of.
    const bool halves = form == PointerForm::Halves;
    const bool addUvec2 = halves && uvec2Type == 0;
    if (addUvec2) {
        if (uintType == 0) return {};
        uvec2Type = bound++;
    }
    for (size_t at = kHeaderWords; at < spirv.size();) {
        const uint32_t count = spirv[at] >> 16;
        const uint32_t opcode = spirv[at] & 0xFFFFu;
        const uint32_t *w = spirv.data() + at;
        if (opcode == OpConvertUToPtr) {
            uint32_t address = w[3];
            if (halves) {
                out.insert(out.end(), {(4u << 16) | OpBitcast, uvec2Type, bound, address});
                address = bound++;
            }
            out.insert(out.end(), {(4u << 16) | OpBitcast, w[1], w[2], address});
        } else {
            out.insert(out.end(), w, w + count);
            if (addUvec2 && opcode == OpTypeInt && w[1] == uintType) {
                out.insert(out.end(), {(4u << 16) | OpTypeVector, uvec2Type, uintType, 2u});
            }
        }
        at += count;
    }
    out[kIdBound] = bound;
    return out;
}

} // namespace gpu
