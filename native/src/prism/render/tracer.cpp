#include "prism/render/tracer.hpp"

#include "prism/gpu/device.hpp"

#include <atomic>

namespace tracer {
namespace {

std::atomic<bool> g_flux{false};

} // namespace

bool fluxAvailable() {
    return gpu::Device::fluxCapable();
}

bool flux() {
    return gpu::Device::mobile() || (g_flux.load(std::memory_order_relaxed) && fluxAvailable());
}

void choose(bool flux) {
    g_flux.store(flux, std::memory_order_relaxed);
}

} // namespace tracer
