#include "prism/render/time_set.hpp"

#include <cmath>
#include <iostream>
#include <stdexcept>

void require(bool condition, const char *message) {
    if (!condition) throw std::runtime_error(message);
}

gpu::Data::SkyUBO sky(uint32_t type, const glm::vec3 &sun) {
    gpu::Data::SkyUBO ubo{};
    ubo.skyType = type;
    ubo.sunDirection = sun;
    return ubo;
}

glm::vec3 sunAt(float degrees) {
    const float angle = glm::radians(degrees);
    return {std::cos(angle), std::sin(angle), 0.0f};
}

int main() {
    constexpr uint32_t overworld = 1;
    constexpr uint32_t end = time_set::kEndSky;
    require(!time_set::changed(sky(overworld, sunAt(40.0f)), sunAt(40.0f), overworld), "a still sun reset");
    require(!time_set::changed(sky(overworld, sunAt(40.02f)), sunAt(40.0f), overworld), "the passing day reset");
    require(time_set::changed(sky(overworld, sunAt(220.0f)), sunAt(40.0f), overworld), "setting the time kept history");

    // A whole End flash, on its sine envelope, then the next one from another direction.
    glm::vec3 last(0.0f);
    for (const float bearing : {30.0f, 140.0f}) {
        for (int frame = 0; frame <= 600; ++frame) {
            const glm::vec3 flash = sunAt(bearing) * std::sin(glm::radians(180.0f * static_cast<float>(frame) / 600.0f));
            require(!time_set::changed(sky(end, flash), last, end), "the End flash reset");
            last = flash;
        }
    }

    require(time_set::changed(sky(end, glm::vec3(0.0f)), sunAt(40.0f), overworld), "entering the End kept history");
    require(time_set::changed(sky(overworld, sunAt(40.0f)), glm::vec3(0.0f), end), "leaving the End kept history");
    std::cout << "Time set: still sun, passing day, time set, End flash and dimension changes passed\n";
}
