#pragma once

#include "prism/all_extern.hpp"

namespace gpu {
class PhysicalDevice;
class Device;
class Instance;

// The renderer's memory allocator. Allocations the renderer makes are freed through gpu::retire, which keeps the
// allocator alive until the last of them is.
class VMA : public SharedObject<VMA> {
  public:
    VMA(std::shared_ptr<Instance> instance,
        std::shared_ptr<PhysicalDevice> physicalDevice,
        std::shared_ptr<Device> device);
    ~VMA();

    VMA(const VMA &) = delete;
    VMA &operator=(const VMA &) = delete;

    VmaAllocator &allocator();

    // How much of the GPU's own memory is taken, by every program, of what the driver would let this one have: 0 to 1 and
    // over. 0 where it does not say.
    float useOfBudget() const;

    // A line in the log: what the renderer uses, and what is reserved from the driver for it.
    void logUse(const char *when) const;

  private:
    VmaAllocator allocator_ = VK_NULL_HANDLE;
};
} // namespace gpu
