#pragma once

#include "prism/all_extern.hpp"
#include "prism/gpu/spirv_pointers.hpp"

#include <cstdint>
#include <filesystem>
#include <functional>
#include <memory>
#include <optional>
#include <shaderc/shaderc.hpp>
#include <span>
#include <string>
#include <string_view>
#include <unordered_map>
#include <unordered_set>
#include <vector>

namespace gpu {
class Device;

// The shaderc kind of a Vulkan shader stage. Throws std::invalid_argument for a stage the renderer does not compile.
shaderc_shader_kind shaderKindFromStage(VkShaderStageFlagBits stage);

// The on-disk cache of compiled shaders. A file is named after a hash of everything its compile reads (the source
// and every file it includes, the stage, the definitions, the include directories and the injected source), so a
// change to any of them misses the cache. Past 1500 files, the ones used longest ago are removed.
class ShaderSpirvCache {
  public:
    // The SPIR-V of a cache file; empty when the file is missing or does not hold SPIR-V.
    static std::vector<uint32_t> readCachedSpirv(const std::filesystem::path &path);

    // Stores a cache file, then trims the cache.
    static void writeCachedSpirv(const std::filesystem::path &path, const std::vector<uint32_t> &spirv);
};

// Resolves the #include directives of a compile for shaderc: #include "file" next to the including file first, then
// both forms in the include directories, in order.
class ShaderIncluder : public shaderc::CompileOptions::IncluderInterface {
  public:
    explicit ShaderIncluder(std::vector<std::filesystem::path> includeDirectories);

    shaderc_include_result *GetInclude(const char *requestedSource,
                                       shaderc_include_type type,
                                       const char *requestingSource,
                                       size_t includeDepth) override;
    void ReleaseInclude(shaderc_include_result *data) override;

  private:
    struct IncludeData;

    std::vector<std::filesystem::path> includeDirectories_;
};

// A VkShaderModule, made from a SPIR-V file or compiled from GLSL.
class Shader : public SharedObject<Shader> {
  public:
    struct CompileResult {
        std::string sourcePath;
        VkShaderStageFlagBits stage{};
        std::vector<uint32_t> spirv;
        // Served from the cache.
        bool cacheHit = false;
        // Of those, served from the SPIR-V that came with Radiante (setBundle) and now in the cache too.
        bool bundleHit = false;
        // A cache file was there but held no usable SPIR-V, so the shader was compiled again.
        bool cacheReadFailed = false;
        // Empty when the compile could not be cached.
        std::string cacheFilePath;
        // Compiles it again without optimizing it, on Android only (Shader::unoptimized).
        std::function<std::vector<uint32_t>()> compileUnoptimized;

        CompileResult clone() const { return *this; }
    };

    // From a SPIR-V file.
    Shader(std::shared_ptr<Device> device, std::string path);
    Shader(std::shared_ptr<Device> device, const std::filesystem::path &path);
    // Compiled from GLSL, without the cache (see compileGlslToSpv).
    Shader(std::shared_ptr<Device> device,
           std::string sourcePath,
           VkShaderStageFlagBits stage,
           std::unordered_map<std::string, std::string> definitions = {},
           std::vector<std::string> includeDirectories = {},
           std::string injectedSource = "");
    Shader(std::shared_ptr<Device> device, CompileResult compileResult);
    ~Shader();

    Shader(const Shader &) = delete;
    Shader &operator=(const Shader &) = delete;

    // Compiles GLSL to SPIR-V for Vulkan 1.4, optimised for performance. `definitions` become macros, includes are
    // resolved by a ShaderIncluder searching the source's folder and then `includeDirectories`, and `injectedSource` is
    // placed after the #version line and the #extension lines that follow it. With a cacheDir, the result comes from
    // the cache when it is there and is stored there when it is not. Throws when the source cannot be read or does not
    // compile.
    static CompileResult compileGlslToSpv(std::string sourcePath,
                                          VkShaderStageFlagBits stage,
                                          std::unordered_map<std::string, std::string> definitions = {},
                                          std::vector<std::string> includeDirectories = {},
                                          std::string injectedSource = "",
                                          const std::filesystem::path &cacheDir = {});

    // The zip of SPIR-V compiled when Radiante was built (radiante-pt's shaders at its default settings, named as the
    // cache names them: compiledHash), read when a compile is not in the cache: what it has is used, and stored in the
    // cache, instead of being compiled. A missing zip, or one from another build, only means compiling as without it.
    // The first call sets it; later ones with the same path do nothing.
    static void setBundle(const std::filesystem::path &zip);

    // While one lives, compiles on this thread do not write their errors to the renderer's error log (the message is
    // in the exception compileGlslToSpv throws either way). For a shader pack check, whose failures Java must not take
    // for the running pack's (ShaderPackTrial reads that log).
    class QuietErrors {
      public:
        QuietErrors();
        ~QuietErrors();
        QuietErrors(const QuietErrors &) = delete;
        QuietErrors &operator=(const QuietErrors &) = delete;

      private:
        bool previous_;
    };

    VkShaderModule &vkShaderModule();
    // Its file and the size of its SPIR-V, for the log.
    const std::string &label() const { return label_; }
    size_t bytes() const { return bytes_; }

    // The form every module made from now on has its pointers in. Set once a driver has refused OpConvertUToPtr and taken
    // another (ComputePipelineBuilder::build); RADIANTE_POINTER_FORM=1 or 2 sets it from the start, to try one on a PC,
    // and RADIANTE_POINTER_FORM=refuse plays a driver that has no OpConvertUToPtr.
    static PointerForm pointerForm();
    static void setPointerForm(PointerForm form);
    // This shader with its pointers in another form; null when it makes none, or off Android, where no SPIR-V is kept.
    std::shared_ptr<Shader> withPointers(PointerForm form) const;
    // This shader compiled again as it was written, not optimized; null off Android or when that fails. The Adreno 740's
    // driver says nothing but "Failed to link shaders" to a few of the optimized ones, and takes these.
    std::shared_ptr<Shader> unoptimized() const;
    // Whether the driver being played (above) would refuse this shader.
    bool playedRefusal() const;

  private:
    void createModule(std::span<const uint32_t> spirv, const std::string &name);

    std::shared_ptr<Device> device_;
    VkShaderModule module_ = VK_NULL_HANDLE;
    std::string label_;
    size_t bytes_ = 0;
    // The SPIR-V and its name, kept on Android where the module has pointers a driver may refuse (withPointers).
    std::vector<uint32_t> pointerSpirv_;
    std::function<std::vector<uint32_t>()> compileUnoptimized_;
    std::string name_;
};
} // namespace gpu
