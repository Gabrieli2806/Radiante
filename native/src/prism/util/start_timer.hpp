#pragma once

#include "prism/util/logging.hpp"

#include <chrono>
#include <cstdlib>

namespace prism {

// How long a step of the game's start took, in the log with RADIANTE_START_TIMES set.
class StartTimer {
  public:
    explicit StartTimer(const char *what) : what_(what) {}
    ~StartTimer() {
        static const bool asked = std::getenv("RADIANTE_START_TIMES") != nullptr;
        if (!asked) return;
        const double ms = std::chrono::duration<double, std::milli>(Clock::now() - start_).count();
        radiante::err() << "[Start] " << what_ << ": " << ms << " ms" << std::endl;
    }
    StartTimer(const StartTimer &) = delete;
    StartTimer &operator=(const StartTimer &) = delete;

  private:
    using Clock = std::chrono::steady_clock;
    const char *what_;
    Clock::time_point start_ = Clock::now();
};

} // namespace prism
