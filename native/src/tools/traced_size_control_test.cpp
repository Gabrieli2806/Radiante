// Offline check of TracedSizeControl (prism/render/traced_size_control.hpp): a GPU made up here, in frames.
#include "prism/render/traced_size_control.hpp"

#include <cstdio>
#include <deque>
#include <functional>

namespace {

int failures = 0;

void check(bool holds, const char *what) {
    if (holds) return;
    std::printf("FAILED: %s\n", what);
    failures++;
}

struct Run {
    double share = 1.0;
    double smallest = 1.0;
    int changes = 0;
    int lateChanges = 0; // in the second half
    double lateMs = 0.0; // what the GPU takes on average in the last tenth
};

// ms: what the GPU takes for a frame of all the pixels, by the frame's number. fixed: the part that does not shrink.
Run run(int frames, double wantedMs, double least, const std::function<double(int)> &ms, double fixed = 0.4,
        double limitMs = 0.0, bool clocksDown = false) {
    TracedSizeControl control;
    Run result;
    std::deque<std::pair<double, double>> inFlight;
    double share = 1.0;
    int counted = 0;
    for (int i = 0; i < frames; i++) {
        double took = ms(i) * (fixed + (1.0 - fixed) * share * share);
        double interval = std::max(took, limitMs);
        // Held down by a limit, a GPU lowers its clock until the frame fills most of its time.
        if (clocksDown && took < limitMs * 0.85) took = limitMs * 0.85;
        inFlight.emplace_back(took, share);
        if (inFlight.size() <= 3) continue;
        const auto [gpuMs, was] = inFlight.front();
        inFlight.pop_front();
        const double next = control.next(gpuMs, was, interval, wantedMs, least);
        if (next != share) {
            result.changes++;
            if (i > frames / 2) result.lateChanges++;
        }
        share = next;
        result.smallest = std::min(result.smallest, share);
        if (i >= frames * 9 / 10) {
            result.lateMs += took;
            counted++;
        }
    }
    result.share = share;
    result.lateMs /= std::max(counted, 1);
    return result;
}

} // namespace

int main() {
    const double wanted = 1000.0 / 60.0;
    const auto steady = [](double ms) { return [ms](int) { return ms; }; };

    Run r = run(6000, wanted, 0.5, steady(8.0));
    check(r.changes == 0 && r.share == 1.0, "a GPU with time to spare keeps the whole size");

    r = run(6000, wanted, 0.5, steady(22.0));
    check(r.lateMs <= wanted * 0.98, "a frame a third too long is made to fit");
    check(r.share > 0.6 && r.share < 0.9, "and no smaller than it takes");
    check(r.lateChanges <= 3, "and the size then stays");

    r = run(6000, wanted, 0.7, steady(60.0));
    check(r.share == 0.7 || std::abs(r.share - 0.7) < 1e-9, "never below the least");

    r = run(12000, wanted, 0.5, [](int i) { return i < 3000 ? 24.0 : 9.0; });
    check(r.smallest < 0.9 && r.share == 1.0, "the size is back once the view is an easy one");

    r = run(9000, wanted, 0.5, steady(24.0), 0.1);
    check(r.lateMs <= wanted * 0.98 && r.lateChanges <= 3, "a frame that shrinks more than thought settles too");
    r = run(9000, wanted, 0.5, steady(20.0), 0.7);
    check(r.lateMs <= wanted * 0.98 && r.lateChanges <= 3, "and one that shrinks less");

    r = run(9000, wanted, 0.5, [](int i) { return 17.0 + 2.0 * ((i * 7919) % 13 - 6) / 6.0; });
    check(r.lateChanges <= 3, "frames that are not alike do not move it back and forth");

    r = run(20000, wanted, 0.5, [](int i) { return i < 2000 ? 26.0 : 8.0; }, 0.4, wanted, true);
    check(r.share == 1.0, "a limit that holds the clock down does not keep it small");

    TracedSizeControl control;
    for (int i = 0; i < 100; i++) control.next(40.0, control.share(), 40.0, wanted, 0.5);
    check(control.share() < 1.0, "too long a frame makes it smaller");
    check(control.next(40.0, control.share(), 40.0, 0.0, 0.5) == 1.0, "switched off it is whole at once");

    if (failures == 0) std::printf("traced size control: all checks passed\n");
    return failures == 0 ? 0 : 1;
}
