#pragma once

#include <vulkan/vulkan.h>

#include <optional>
#include <string>
#include <string_view>
#include <vector>

// What NGX answered in an earlier start of the game, kept in radiante/cache/ngx.txt: NGX takes about six seconds to answer
// for the first time in a process (it loads the driver's part and checks the libraries' signatures), and Minecraft stood
// still for them before its window. An answer holds for the same GPU, driver, Radiante and DLSS libraries.
namespace ngx_answers {

// Ties the answers to this GPU and driver and to the libraries in the DLSS folder. Before anything else; what is on disk
// for another key is forgotten.
void open(VkPhysicalDevice physicalDevice);

std::optional<std::string> get(std::string_view question);
void put(std::string_view question, std::string_view answer);
// Whether the DLSS folder has any library, as of open.
bool librariesPresent();
// NGX did not live up to an answer: all of them go.
void forget();

std::string join(const std::vector<std::string> &names);
std::vector<std::string> split(std::string_view text);

} // namespace ngx_answers
