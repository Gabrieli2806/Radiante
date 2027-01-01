#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>

// How large the world is traced so that the GPU manages the frames asked for: a share of the width and of the height, in
// steps of a twentieth. It goes by what the GPU takes for a frame and not by the frames a second there are, which a limit,
// the screen or a busy CPU hold down as well. Kept apart from everything else for its test (traced_size_control_test.cpp).
class TracedSizeControl {
  public:
    static constexpr double STEP = 0.05;

    // One frame's end: what the GPU took for one a few frames ago, how large that was, and the time since the last frame.
    // The share for the next one, between least and 1.
    double next(double gpuMs, double wasShare, double sinceLastMs, double wantedMs, double least) {
        least = std::clamp(std::ceil(least / STEP - 1e-6) * STEP, STEP, 1.0);
        if (wantedMs <= 0.0) {
            *this = {};
            return share_;
        }
        share_ = std::max(share_, least);
        clockMs_ += std::clamp(sinceLastMs, 0.0, 250.0);
        // Frames of the size before are still coming out of the GPU, and one that took a second was not drawing.
        if (std::abs(wasShare - share_) > STEP * 0.1 || gpuMs <= 0.0 || gpuMs > 500.0) return share_;
        sum_ += gpuMs;
        sumSince_ += sinceLastMs;
        frames_++;

        const double mean = sum_ / frames_;
        if (frames_ >= FEW && mean > wantedMs * TOO_MUCH) {
            // Down at once, as far as it takes. Where the step up before was what did not fit, the next one waits longer.
            const double fits = shareFor(mean, wantedMs * ROOM);
            double lower = std::floor(fits / STEP + 1e-6) * STEP;
            lower = std::clamp(std::min(lower, share_ - STEP), share_ - MOST_AT_ONCE, 1.0);
            waitMs_ = clockMs_ - lastUpMs_ < waitMs_ + 2000.0 ? std::min(waitMs_ * 2.0, LONGEST_WAIT_MS) : FIRST_WAIT_MS;
            go(std::max(lower, least));
        } else if (frames_ >= MANY) {
            const double larger = std::min(share_ + STEP, 1.0);
            const bool fits = cost(larger) / cost(share_) * mean < wantedMs * ROOM;
            // With frames to spare a GPU goes down to a lower clock and takes longer for each: what it takes then says
            // little, and only trying does.
            const bool idle = sumSince_ / frames_ > wantedMs * 0.97 && mean < wantedMs * ROOM;
            if (share_ < 1.0 && (fits || idle) && clockMs_ - changedMs_ >= waitMs_) {
                lastUpMs_ = clockMs_;
                go(larger);
            } else {
                forget();
            }
        }
        return share_;
    }

    double share() const {
        return share_;
    }

  private:
    // Frames looked at before going down, and before going up.
    static constexpr int FEW = 12;
    static constexpr int MANY = 45;
    // A frame may take so much of its time before it is too large, and is to take no more than so much at a new size: what
    // Minecraft draws besides needs some, and frames are not alike.
    static constexpr double TOO_MUCH = 0.97;
    static constexpr double ROOM = 0.88;
    static constexpr double MOST_AT_ONCE = 0.15;
    static constexpr double FIRST_WAIT_MS = 1500.0;
    static constexpr double LONGEST_WAIT_MS = 60000.0;
    // What of a frame does not depend on the size: the upscaler, the scene, the picture's last passes.
    static constexpr double FIXED = 0.4;

    static double cost(double share) {
        return FIXED + (1.0 - FIXED) * share * share;
    }

    double shareFor(double ms, double wanted) const {
        const double area = (cost(share_) * wanted / ms - FIXED) / (1.0 - FIXED);
        return std::sqrt(std::max(area, 0.0));
    }

    void forget() {
        sum_ = 0.0;
        sumSince_ = 0.0;
        frames_ = 0;
    }

    void go(double share) {
        // To the nearest twentieth, or the steps' rounding would add up.
        share = std::round(share / STEP) * STEP;
        if (share != share_) changedMs_ = clockMs_;
        share_ = share;
        forget();
    }

    double share_ = 1.0;
    double sum_ = 0.0;
    double sumSince_ = 0.0;
    int frames_ = 0;
    double clockMs_ = 0.0;
    double changedMs_ = 0.0;
    double lastUpMs_ = -1e9;
    double waitMs_ = FIRST_WAIT_MS;
};
