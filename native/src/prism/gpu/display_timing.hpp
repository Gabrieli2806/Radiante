#pragma once

#include "prism/all_extern.hpp"

#include <cstdint>

namespace gpu {
// When a frame is to be shown (VK_GOOGLE_display_timing), which Android's own loader offers on nearly every phone. When that
// is, is worked out in Java (FramePace).
class DisplayTiming {
  public:
    static void setEnabled(bool enabled) { enabled_ = enabled; }

    // The structures stay valid until the next call: a frame's present is over by then, as one thread presents.
    static void showAt(VkPresentInfoKHR *presentInfo, uint64_t nanoseconds) {
        if (!enabled_ || presentInfo == nullptr || presentInfo->swapchainCount != 1) return;
        time_ = {.presentID = ++id_, .desiredPresentTime = nanoseconds};
        times_ = {.sType = VK_STRUCTURE_TYPE_PRESENT_TIMES_INFO_GOOGLE,
                  .pNext = presentInfo->pNext,
                  .swapchainCount = 1,
                  .pTimes = &time_};
        presentInfo->pNext = &times_;
    }

  private:
    static inline bool enabled_ = false;
    static inline uint32_t id_ = 0;
    static inline VkPresentTimeGOOGLE time_{};
    static inline VkPresentTimesInfoGOOGLE times_{};
};
} // namespace gpu
