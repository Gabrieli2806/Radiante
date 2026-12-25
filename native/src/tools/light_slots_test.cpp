// LightSlots: a light keeps its place while it is there, and the list has no holes.
#include "prism/render/light_slots.hpp"

#include <algorithm>
#include <cstdio>

namespace {
int failures = 0;

void check(bool holds, const char *what) {
    if (holds) return;
    std::printf("FAILED: %s\n", what);
    failures++;
}

std::vector<uint64_t> placed(LightSlots &slots, const std::vector<uint64_t> &ids) {
    std::vector<uint32_t> order;
    slots.assign(ids, order);
    std::vector<uint64_t> out;
    for (uint32_t index : order) out.push_back(ids[index]);
    std::vector<uint32_t> once = order;
    std::sort(once.begin(), once.end());
    bool each = once.size() == ids.size();
    for (uint32_t i = 0; each && i < once.size(); i++) each = once[i] == i;
    check(each, "every light has one place");
    return out;
}
} // namespace

int main() {
    using List = std::vector<uint64_t>;
    LightSlots slots;
    check(placed(slots, {1, 2, 3, 4}) == List{1, 2, 3, 4}, "in the order they came");
    check(placed(slots, {4, 3, 2, 1}) == List{1, 2, 3, 4}, "another order moves nothing");
    check(placed(slots, {9, 1, 2, 3, 4}) == List{1, 2, 3, 4, 9}, "a new one goes last");
    check(placed(slots, {9, 1, 3, 4}) == List{1, 9, 3, 4}, "the last fills a hole, the rest stay");
    check(placed(slots, {7, 8, 1, 4}) == List{1, 7, 8, 4}, "new ones take the places of those gone");
    check(placed(slots, {4}) == List{4}, "down to one");
    check(placed(slots, {}).empty(), "down to none");
    check(placed(slots, {5, 5, 5}).size() == 3, "the same id three times");
    check(placed(slots, {6, 5, 5, 5}) == List{5, 5, 5, 6}, "and they stay");
    if (failures == 0) std::printf("light slots: ok\n");
    return failures == 0 ? 0 : 1;
}
