#pragma once

#include <cstddef>
#include <cstdint>
#include <unordered_map>
#include <vector>

/**
 * The place of each light in a list made anew every frame, kept while the light is there. What the shaders remember of
 * a light (ReSTIR's reservoirs, the light grid) is its place in the list and its id, and they drop it when another
 * light stands there: with the lights listed as they came, one entity more or less moved every light after it, and the
 * whole picture lost what it had gathered of them. The list has no holes: a light that goes leaves its place to a new
 * one, or to the last of the list.
 */
class LightSlots {
  public:
    /**
     * Gives the lights with these ids their places: order[place] is the index into ids of the light that stands there.
     * An id listed twice keeps one place; the others are told apart by their count, in the order they come.
     */
    void assign(const std::vector<uint64_t> &ids, std::vector<uint32_t> &order) {
        present_.clear();
        for (uint32_t i = 0; i < ids.size(); i++) {
            uint64_t id = ids[i];
            while (!present_.try_emplace(id, i).second) id = id * 0x9E3779B97F4A7C15ull + 1u;
        }
        // Those still here stay; the places of the rest are free.
        free_.clear();
        for (size_t place = 0; place < places_.size(); place++) {
            auto light = present_.find(places_[place]);
            if (light == present_.end()) {
                free_.push_back(place);
            } else {
                light->second |= kPlaced;
            }
        }
        // New ones, in the order they came, take the free places and then the end.
        size_t nextFree = 0;
        for (uint32_t i = 0; i < ids.size(); i++) {
            uint64_t id = ids[i];
            auto light = present_.find(id);
            while ((light->second & ~kPlaced) != i) {
                id = id * 0x9E3779B97F4A7C15ull + 1u;
                light = present_.find(id);
            }
            if ((light->second & kPlaced) != 0u) continue;
            if (nextFree < free_.size()) {
                places_[free_[nextFree++]] = id;
            } else {
                places_.push_back(id);
            }
        }
        // The holes left are filled from the end of the list, the last of them first.
        for (size_t hole = free_.size(); hole > nextFree; hole--) {
            places_[free_[hole - 1]] = places_.back();
            places_.pop_back();
        }
        order.clear();
        for (uint64_t id : places_) order.push_back(present_.find(id)->second & ~kPlaced);
    }

  private:
    static constexpr uint32_t kPlaced = 1u << 31;
    std::vector<uint64_t> places_;
    std::vector<size_t> free_;
    std::unordered_map<uint64_t, uint32_t> present_;
};
