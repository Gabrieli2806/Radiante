// withPointerForm writes OpConvertUToPtr in the two forms a driver without it takes. With arguments,
// spirv_pointers_test <1|2> <in.spv> <out.spv>, it rewrites a file, for spirv-val to check a real shader.
#include "prism/gpu/spirv_pointers.hpp"

#include <algorithm>
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <iterator>
#include <string>

namespace {

int failures = 0;

void expect(bool condition, const char *what) {
    if (condition) return;
    std::fprintf(stderr, "FAILED: %s\n", what);
    ++failures;
}

using Words = std::vector<uint32_t>;

constexpr uint32_t op(uint32_t words, uint32_t opcode) {
    return (words << 16) | opcode;
}

// Ids: 1 uint, 2 uint64, 3 a pointer type, 4 an address, 5 the pointer made of it, 6 a uvec2 where there is one.
Words module(bool uvec2) {
    Words words = {0x07230203u, 0x00010500u, 0, 7, 0, op(4, 21), 1, 32, 0};
    if (uvec2) words.insert(words.end(), {op(4, 23), 6, 1, 2});
    words.insert(words.end(), {op(4, 21), 2, 64, 0, op(4, 120), 3, 5, 4});
    return words;
}

int rewrite(char **arguments) {
    std::ifstream in(arguments[2], std::ios::binary);
    const std::string bytes{std::istreambuf_iterator<char>(in), std::istreambuf_iterator<char>()};
    Words words(bytes.size() / 4);
    std::copy_n(bytes.data(), words.size() * 4, reinterpret_cast<char *>(words.data()));
    const Words changed = gpu::withPointerForm(words, static_cast<gpu::PointerForm>(std::atoi(arguments[1])));
    const Words &out = changed.empty() ? words : changed;
    std::ofstream(arguments[3], std::ios::binary)
        .write(reinterpret_cast<const char *>(out.data()), static_cast<std::streamsize>(out.size() * 4));
    return 0;
}

} // namespace

int main(int count, char **arguments) {
    if (count == 4) return rewrite(arguments);
    using gpu::PointerForm;

    expect(gpu::withPointerForm(module(true), PointerForm::Convert).empty(), "the form it has changes nothing");
    const Words none = {0x07230203u, 0x00010500u, 0, 2, 0, op(4, 21), 1, 32, 0};
    expect(gpu::withPointerForm(none, PointerForm::Halves).empty(), "a module without pointers changes nothing");
    Words cut = module(true);
    cut.pop_back();
    expect(gpu::withPointerForm(cut, PointerForm::Halves).empty(), "a cut module is left alone");

    expect(gpu::withPointerForm(module(true), PointerForm::Whole) ==
               Words{0x07230203u, 0x00010500u, 0, 7, 0, op(4, 21), 1, 32, 0, op(4, 23), 6, 1, 2, op(4, 21), 2, 64, 0,
                     op(4, 124), 3, 5, 4},
           "whole: one bitcast");
    expect(gpu::withPointerForm(module(true), PointerForm::Halves) ==
               Words{0x07230203u, 0x00010500u, 0, 8, 0, op(4, 21), 1, 32, 0, op(4, 23), 6, 1, 2, op(4, 21), 2, 64, 0,
                     op(4, 124), 6, 7, 4, op(4, 124), 3, 5, 7},
           "halves: by the module's own uvec2");
    expect(gpu::withPointerForm(module(false), PointerForm::Halves) ==
               Words{0x07230203u, 0x00010500u, 0, 9, 0, op(4, 21), 1, 32, 0, op(4, 23), 7, 1, 2, op(4, 21), 2, 64, 0,
                     op(4, 124), 7, 8, 4, op(4, 124), 3, 5, 8},
           "halves: with a uvec2 of its own");
    if (failures == 0) std::puts("ok");
    return failures == 0 ? 0 : 1;
}
