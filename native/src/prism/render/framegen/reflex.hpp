#pragma once

#include "prism/all_extern.hpp"

namespace framegen {

// NVIDIA Reflex through VK_NV_low_latency2, called on the driver directly: no Streamline, and the same code on Windows
// and Linux. Minecraft owns the swapchain, so its creation and its presents are extended from Java (ReflexSurfaceMixin)
// with the structures made here. Where the extension is missing (other vendors, old drivers) every call does nothing.
class Reflex {
  public:
    // Whether the GPU has the device extensions Reflex needs, asked while the device is made
    // (gpu::Device::createMerged), then the device and whether they were enabled on it.
    static bool deviceSupports(VkPhysicalDevice physicalDevice);
    static void setDevice(VkDevice device, bool enabled);
    static bool isSupported();

    // The player's choice, 0 off, 1 low latency, 2 low latency with Boost (the GPU's clocks kept up even while it
    // waits on the CPU); it applies from the next frame.
    static void setMode(int mode);

    // Chains VkSwapchainLatencyCreateInfoNV into Minecraft's VkSwapchainCreateInfoKHR (given by address).
    static void chainSwapchainCreate(void *createInfo);
    // The swapchain Minecraft presents to; VK_NULL_HANDLE while it is rebuilt.
    static void setSwapchain(VkSwapchainKHR swapchain);
    // Chains VkPresentIdKHR with the open frame's id into Minecraft's VkPresentInfoKHR (given by address).
    static void chainPresent(void *presentInfo);

    // Once per client frame, before input is read: sleeps just long enough that frames never queue up ahead of the GPU.
    static void beginFrame();
    // A VkLatencyMarkerNV for the open frame (simulation, render submit and present, each start and end). Sent with
    // Reflex off too, as NVIDIA asks: the driver's latency timings need them either way.
    static void marker(int marker);

    // The driver's timings of the last frames (vkGetLatencyTimingsNV), averaged, in milliseconds: part 0 from the
    // simulation's start to the GPU's end of the frame (the PC latency NVIDIA's overlay shows, but for the display),
    // 1 the simulation, 2 the render submission, 3 the GPU's render. -1 while there are none.
    // Part 4 is measured here instead, on the CPU's clock: from the simulation's start to the present of the frame
    // it rendered, which with frame generation is on the present thread after the generated frames before it.
    static float latencyMs(int part);

    // Frame generation takes the open frame's present (its real frame goes out on the present thread): returns the
    // frame's id, which presentedOnThread is called with once that present is made.
    static uint64_t takePresent();
    static void presentedOnThread(uint64_t frameId);
};

} // namespace framegen
