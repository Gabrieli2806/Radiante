#include "prism/render/modules/world/dlss/ngx_answers.hpp"

#include "prism/render/renderer.hpp"

#include <volk.h>

#include <algorithm>
#include <filesystem>
#include <fstream>
#include <map>
#include <mutex>
#include <sstream>

namespace ngx_answers {
namespace {

std::mutex g_mutex;
std::string g_key;
std::map<std::string, std::string, std::less<>> g_answers;
bool g_libraries = false;

std::filesystem::path file() {
    return Renderer::folderPath / "cache" / "ngx.txt";
}

std::string keyFor(VkPhysicalDevice physicalDevice) {
    VkPhysicalDeviceProperties properties{};
    vkGetPhysicalDeviceProperties(physicalDevice, &properties);
    std::ostringstream key;
    key << "1 " << std::hex << properties.vendorID << ' ' << properties.deviceID << ' ' << properties.driverVersion;
    // The renderer itself: another build may ask for other features.
    key << ' ' << __DATE__ << ' ' << __TIME__;
    std::error_code error;
    std::vector<std::string> libraries;
    const std::filesystem::directory_iterator end;
    for (std::filesystem::directory_iterator at(customFolder(), error); !error && at != end; at.increment(error)) {
        const std::filesystem::directory_entry &entry = *at;
        // As UTF-8: string() throws on Windows for a name the system's code page does not have.
        const std::u8string utf8 = entry.path().filename().u8string();
        const std::string name(utf8.begin(), utf8.end());
        if (!name.starts_with("nvngx") && !name.starts_with("libnvidia-ngx")) continue;
        std::error_code ignored;
        const auto written = entry.last_write_time(ignored).time_since_epoch().count();
        libraries.push_back(name + ":" + std::to_string(entry.file_size(ignored)) + ":" + std::to_string(static_cast<long long>(written)));
    }
    g_libraries = !libraries.empty();
    std::ranges::sort(libraries);
    for (const std::string &library : libraries) key << ' ' << library;
    return key.str();
}

// Written whole and moved over the old one, as every settings file is.
void save() {
    std::error_code error;
    std::filesystem::create_directories(file().parent_path(), error);
    std::filesystem::path fresh = file();
    fresh += ".tmp";
    {
        std::ofstream stream(fresh, std::ios::trunc);
        stream << g_key << '\n';
        for (const auto &[question, answer] : g_answers) stream << question << '=' << answer << '\n';
        if (!stream) return;
    }
    std::filesystem::rename(fresh, file(), error);
}

} // namespace

std::filesystem::path customFolder() {
    return Renderer::folderPath / "dlss-custom";
}

void open(VkPhysicalDevice physicalDevice) {
    std::scoped_lock lock(g_mutex);
    g_key = keyFor(physicalDevice);
    g_answers.clear();
    std::ifstream stream(file());
    std::string line;
    if (!std::getline(stream, line) || line != g_key) return;
    while (std::getline(stream, line)) {
        const size_t equals = line.find('=');
        if (equals != std::string::npos) g_answers[line.substr(0, equals)] = line.substr(equals + 1);
    }
}

std::optional<std::string> get(std::string_view question) {
    std::scoped_lock lock(g_mutex);
    const auto found = g_answers.find(question);
    return found == g_answers.end() ? std::nullopt : std::optional(found->second);
}

void put(std::string_view question, std::string_view answer) {
    std::scoped_lock lock(g_mutex);
    if (g_key.empty()) return;
    std::string &kept = g_answers[std::string(question)];
    if (kept == answer) return;
    kept = answer;
    save();
}

bool librariesPresent() {
    std::scoped_lock lock(g_mutex);
    return g_libraries;
}

void forget() {
    std::scoped_lock lock(g_mutex);
    g_answers.clear();
    std::error_code error;
    std::filesystem::remove(file(), error);
}

std::string join(const std::vector<std::string> &names) {
    std::string text;
    for (const std::string &name : names) text += (text.empty() ? "" : " ") + name;
    return text;
}

std::vector<std::string> split(std::string_view text) {
    std::vector<std::string> names;
    std::istringstream stream{std::string(text)};
    for (std::string name; stream >> name;) names.push_back(name);
    return names;
}

} // namespace ngx_answers
