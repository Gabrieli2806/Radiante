#pragma once

#include "common/shared.hpp"

namespace time_set {

// WorldUBO and SkyUBO's sky type of the End.
constexpr uint32_t kEndSky = 2;

// Whether the sun jumped since the last frame: the day moves it a third of a degree a second, so a degree in one
// frame is the time being set, or another dimension. From one frame of the End to the next it never is: there
// sunDirection is the End flash's direction scaled by its strength, not a unit vector, so its dot product falls short
// of one through the whole flash and dropped every history on every frame. A flash comes from a new direction each
// time, but fades in from nothing, so no light of the last one is left to drop.
inline bool changed(const gpu::Data::SkyUBO &now, const glm::vec3 &lastSunDirection, uint32_t lastSkyType) {
    if (now.skyType == kEndSky && lastSkyType == kEndSky) return false;
    return glm::dot(glm::vec3(now.sunDirection), lastSunDirection) < 0.99985f;
}

// SkyUBO's sky type of a sky a resource pack draws.
constexpr uint32_t kPackSky = 3;

// Whether the light of a pack's sky jumped: another of its skies, or lightning, which comes and goes from one frame to the
// next. Light kept from before would stand in the picture as a trail of it.
inline bool packSkyChanged(const gpu::Data::SkyUBO &now, const gpu::Data::SkyUBO &last) {
    if (now.skyType != last.skyType) return now.skyType == kPackSky || last.skyType == kPackSky;
    if (now.skyType != kPackSky) return false;
    const auto level = [](const glm::vec4 &light) { return 0.2126f * light.r + 0.7152f * light.g + 0.0722f * light.b; };
    const float before = level(last.packSkyLight) + 0.01f;
    const float after = level(now.packSkyLight) + 0.01f;
    return now.packSky.z != last.packSky.z || after > before * 1.3f || before > after * 1.3f;
}

} // namespace time_set
