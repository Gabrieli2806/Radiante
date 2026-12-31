#include "prism/gpu/shader.hpp"

#include "prism/gpu/device.hpp"
#include "prism/gpu/shader_source.hpp"
#include "prism/util/logging.hpp"

#include <spirv-tools/optimizer.hpp>
#include <cstdlib>

#include "mz.h"
#include "mz_strm.h"
#include "mz_zip.h"
#include "mz_zip_rw.h"

#include <algorithm>
#include <atomic>
#include <cctype>
#include <charconv>
#include <chrono>
#include <cstring>
#include <fstream>
#include <iterator>
#include <mutex>
#include <stdexcept>
#include <string_view>
#include <thread>
#include <type_traits>
#include <unordered_set>

namespace gpu {
namespace {

namespace fs = std::filesystem;

constexpr uint32_t kSpirvMagic = 0x07230203u;
constexpr size_t kMaxCachedShaders = 1500;
// A cache file (and a bundle entry, which is one) ends with this word and a hash of the SPIR-V before it. The rename
// into place keeps a crash from leaving half a file, but not a disk, an antivirus or a copy that cuts or alters one, and
// the driver is handed whatever is read: damaged SPIR-V crashed it or failed the whole pipeline. A file without them
// (written before they were added) is compiled again once.
constexpr uint32_t kCacheFooterMark = 0x544E4452u; // "RDNT"

uint32_t hashWords(std::span<const uint32_t> words) {
    uint32_t hash = 2166136261u;
    for (uint32_t word : words) {
        for (int shift = 0; shift < 32; shift += 8) {
            hash ^= (word >> shift) & 0xFFu;
            hash *= 16777619u;
        }
    }
    return hash;
}

// Checks and drops the footer of a cache file's words; false (the words left as they were) when it is missing or
// does not match.
bool takeCacheFooter(std::vector<uint32_t> &words) {
    if (words.size() < 3 || words[words.size() - 2] != kCacheFooterMark) { return false; }
    const uint32_t stored = words.back();
    if (hashWords(std::span<const uint32_t>(words.data(), words.size() - 2)) != stored) { return false; }
    words.resize(words.size() - 2);
    return words.front() == kSpirvMagic;
}

std::ostream &shaderOut() {
    return radiante::out() << "[Shader] ";
}

// Set by Shader::QuietErrors: compile errors on this thread stay out of the error log.
thread_local bool quietErrors = false;

std::ostream &shaderErr() {
    return radiante::err() << "[Shader] ";
}

// ---- Files

// Everything left in a file opened in binary mode.
std::string readAll(std::ifstream &file) {
    file.seekg(0, std::ios::end);
    const std::streamoff size = file.tellg();
    file.seekg(0, std::ios::beg);
    if (size <= 0) { return std::string(std::istreambuf_iterator<char>(file), std::istreambuf_iterator<char>()); }
    std::string text(static_cast<size_t>(size), '\0');
    file.read(text.data(), size);
    text.resize(static_cast<size_t>(file.gcount()));
    return text;
}

// The 32-bit words of a file opened in binary mode at its end; empty when its size is not a whole number of words.
std::vector<uint32_t> readWords(std::ifstream &file) {
    const std::streamoff size = file.tellg();
    if (size <= 0 || size % static_cast<std::streamoff>(sizeof(uint32_t)) != 0) { return {}; }
    std::vector<uint32_t> words(static_cast<size_t>(size) / sizeof(uint32_t));
    file.seekg(0, std::ios::beg);
    if (!file.read(reinterpret_cast<char *>(words.data()), size)) { return {}; }
    return words;
}

fs::path makeCanonical(const fs::path &path) {
    std::error_code error;
    fs::path canonical = fs::weakly_canonical(path, error);
    return error ? path.lexically_normal() : canonical;
}

// ---- Hashes. Cache files carry these hashes in their names: computing them any other way orphans every cached shader.

// 64-bit FNV-1a.
class Fnv1a {
  public:
    Fnv1a() = default;
    explicit Fnv1a(uint64_t state) : state_(state) {}

    void bytes(const void *data, size_t size) {
        const auto *byte = static_cast<const unsigned char *>(data);
        for (size_t i = 0; i < size; i++) { state_ = (state_ ^ byte[i]) * 1099511628211ull; }
    }

    // Followed by a zero, so that "ab" then "c" and "a" then "bc" hash differently.
    void string(std::string_view text) {
        bytes(text.data(), text.size());
        const char terminator = '\0';
        bytes(&terminator, 1);
    }

    template <typename T>
        requires std::is_trivially_copyable_v<T>
    void value(const T &item) {
        bytes(&item, sizeof(item));
    }

    uint64_t state() const {
        return state_;
    }

  private:
    uint64_t state_ = 14695981039346656037ull;
};

std::string toHex(uint64_t value) {
    char text[16];
    const auto converted = std::to_chars(std::begin(text), std::end(text), value, 16);
    return std::string(text, converted.ptr);
}

// Bumped whenever decorateNonUniformResources (below) changes what it writes, or the cache file's layout changes: it is
// part of every cache file's name. "-footer" since the files end with kCacheFooterMark and a hash; under the old names
// a Radiante from before read them, handed the footer to the driver as SPIR-V and failed every pipeline.
#ifdef __ANDROID__
// "-spirv15" since they are compiled for SPIR-V 1.5 there (compileSource).
constexpr std::string_view kSpirvPostProcessVersion = "nonuniform-1-footer-spirv15";
#else
constexpr std::string_view kSpirvPostProcessVersion = "nonuniform-1-footer";
#endif

// The name, without its .spv extension, of the cache file of one compile of a source, by its portable key
// (SourceFile::hashKey). Nothing in it depends on where the game is installed: the same compile of the same files has
// the same name on every computer, so SPIR-V compiled when Radiante is built can stand in for the game's own
// (Shader::setBundle).
std::string compiledHash(std::string_view canonicalSource,
                         VkShaderStageFlagBits stage,
                         const std::unordered_map<std::string, std::string> &definitions,
                         const std::vector<std::string> &includeDirectories,
                         std::string_view injectedSource,
                         uint64_t dependencyHash) {
    Fnv1a hash;
    // What compileSource does to the SPIR-V after the compiler; changed when that changes, so cached results go.
    hash.string(kSpirvPostProcessVersion);
    hash.string(canonicalSource);
    hash.value(stage);
    hash.value(dependencyHash);
    // By name, as the map's own order is not stable.
    std::vector<const std::pair<const std::string, std::string> *> sorted;
    sorted.reserve(definitions.size());
    for (const auto &definition : definitions) { sorted.push_back(&definition); }
    std::ranges::sort(sorted, {}, [](const auto *definition) -> const std::string & { return definition->first; });
    for (const auto *definition : sorted) {
        hash.string(definition->first);
        hash.string(definition->second);
    }
    // The include directories count by how many there are: which file each include found is in the dependency hash,
    // by its key relative to them, and their own paths are the installation's.
    hash.value(includeDirectories.size());
    hash.string(injectedSource);
    return toHex(hash.state());
}

// ---- The includes of a source, as the dependency hash sees them

// Reading the lines is shared with the shader pack's scan (gpu/shader_source.hpp).
using shader_source::IncludeLine;
using shader_source::includeLine;
using shader_source::stripComments;

// One source file of a SourceIndex. Read on first use, then never changed.
struct SourceFile {
    std::string key; // the canonical path
    std::string hashKey; // the path as hashed: relative to the include directory it lies in (portableKey)
    fs::path path;
    std::once_flag loaded;
    bool readable = false;
    uint64_t ownHash = 0; // of the key and the file's bytes
    uint64_t size = 0;
    std::vector<SourceFile *> includes; // each #include, in order; null where a name in quotes is not found
};

// The source files read for the dependency hashes of a set of shaders that share their include directories. Each
// file is read, hashed and searched for includes once, however many of the shaders include it. Thread-safe.
class SourceIndex {
  public:
    explicit SourceIndex(const std::vector<std::string> &includeDirectories)
        : includeDirectories_(includeDirectories) {
        for (const std::string &directory : includeDirectories) {
            std::string root = makeCanonical(directory).generic_string();
            if (!root.empty() && root.back() != '/') { root += '/'; }
            roots_.push_back(std::move(root));
        }
    }

    // A file's path as the hashes see it: "<i>/" and the path under the i-th include directory, the first that holds
    // it (the renderer's public headers, then the pack's root, where every file of a pack lies), so a compile hashes
    // the same wherever the game is installed and wherever the pack was unpacked. A file outside them all (none in a
    // pack that loads) keeps its full path.
    std::string portableKey(const fs::path &canonicalPath) const {
        const std::string path = canonicalPath.generic_string();
        for (size_t i = 0; i < roots_.size(); i++) {
            if (path.size() > roots_[i].size() && path.compare(0, roots_[i].size(), roots_[i]) == 0) {
                return "<" + std::to_string(i) + ">/" + path.substr(roots_[i].size());
            }
        }
        return path;
    }

    SourceFile &file(const fs::path &canonicalPath) {
        return loaded(entry(canonicalPath));
    }

    SourceFile &loaded(SourceFile &file) {
        std::call_once(file.loaded, [&] { load(file); });
        return file;
    }

  private:
    // The file at a canonical path, not read yet when it is new.
    SourceFile &entry(const fs::path &canonicalPath) {
        std::string key = canonicalPath.string();
        std::scoped_lock lock(mutex_);
        auto [it, inserted] = files_.try_emplace(std::move(key));
        if (inserted) {
            it->second = std::make_unique<SourceFile>();
            it->second->key = it->first;
            it->second->hashKey = portableKey(canonicalPath);
            it->second->path = canonicalPath;
        }
        return *it->second;
    }

    void load(SourceFile &file) {
        std::ifstream stream(file.path, std::ios::binary);
        if (!stream) { return; }
        const std::string content = readAll(stream);
        Fnv1a hash;
        hash.string(file.hashKey);
        hash.string(content);
        file.ownHash = hash.state();
        file.size = content.size();
        file.readable = true;

        const fs::path directory = file.path.parent_path();
        const std::string_view text(content);
        std::string code;
        bool inBlockComment = false;
        for (size_t start = 0; start < text.size();) {
            const size_t end = std::min(text.find('\n', start), text.size());
            stripComments(text.substr(start, end - start), inBlockComment, code);
            if (const auto include = includeLine(code)) {
                // A name in angle brackets that no include directory has is a C++ header in a file C++ shares
                // (common/mapping.hpp includes <cstdint> under __cplusplus); the shader compile never reads it.
                SourceFile *included = resolve(directory, *include);
                if (included != nullptr || !include->angled) { file.includes.push_back(included); }
            }
            start = end + 1;
        }
    }

    // The file the compiler includes (ShaderIncluder::GetInclude).
    SourceFile *resolve(const fs::path &directory, const IncludeLine &include) {
        std::error_code error;
        if (!include.angled) {
            const fs::path beside = directory / fs::path(include.name);
            if (fs::is_regular_file(beside, error)) { return &entry(makeCanonical(beside)); }
        }
        for (const std::string &includeDirectory : includeDirectories_) {
            const fs::path candidate = fs::path(includeDirectory) / fs::path(include.name);
            if (fs::is_regular_file(candidate, error)) { return &entry(makeCanonical(candidate)); }
        }
        return nullptr;
    }

    const std::vector<std::string> includeDirectories_;
    std::vector<std::string> roots_;
    std::mutex mutex_;
    std::unordered_map<std::string, std::unique_ptr<SourceFile>> files_;
};

// The dependency hash of one shader: a file's hash covers its own bytes, then the hash of each file it includes, in
// order. A file met again while its own includes are still being hashed (an include cycle) counts as 0 there, which
// makes the hashes in a cycle depend on where the walk began. That is why each shader walks with its own memo and
// only what is read from the files is shared.
class DependencyWalk {
  public:
    explicit DependencyWalk(SourceIndex &index) : index_(index) {}

    std::optional<uint64_t> hash(SourceFile &file) {
        if (const auto done = done_.find(&file); done != done_.end()) { return done->second; }
        if (!open_.insert(&file).second) { return 0; }
        const std::optional<uint64_t> result = combine(index_.loaded(file));
        open_.erase(&file);
        done_.emplace(&file, result);
        return result;
    }

    // The size of every file read so far, each counted once.
    uint64_t bytes() const {
        return bytes_;
    }

  private:
    std::optional<uint64_t> combine(SourceFile &file) {
        if (!file.readable) { return std::nullopt; }
        bytes_ += file.size;
        Fnv1a combined(file.ownHash);
        for (SourceFile *include : file.includes) {
            if (include == nullptr) { return std::nullopt; }
            const std::optional<uint64_t> includeHash = hash(*include);
            if (!includeHash) { return std::nullopt; }
            combined.value(*includeHash);
        }
        return combined.state();
    }

    SourceIndex &index_;
    std::unordered_map<const SourceFile *, std::optional<uint64_t>> done_;
    std::unordered_set<const SourceFile *> open_;
    uint64_t bytes_ = 0;
};

// ---- SPIR-V that came with Radiante (Shader::setBundle)

// The bundle's files by name, read whole the first time a compile misses the cache: a few megabytes, read once.
struct SpirvBundle {
    std::mutex mutex;
    fs::path path;
    bool read = false;
    std::unordered_map<std::string, std::vector<uint32_t>> files;
};

SpirvBundle &spirvBundle() {
    static SpirvBundle bundle;
    return bundle;
}

void readBundle(SpirvBundle &bundle) {
    std::error_code error;
    if (bundle.path.empty() || !fs::is_regular_file(bundle.path, error)) { return; }
    void *reader = mz_zip_reader_create();
    if (reader == nullptr) { return; }
    if (mz_zip_reader_open_file(reader, bundle.path.string().c_str()) == MZ_OK) {
        for (int32_t status = mz_zip_reader_goto_first_entry(reader); status == MZ_OK;
             status = mz_zip_reader_goto_next_entry(reader)) {
            mz_zip_file *info = nullptr;
            if (mz_zip_reader_entry_get_info(reader, &info) != MZ_OK || info == nullptr || info->filename == nullptr) {
                continue;
            }
            const std::string name = info->filename;
            const int32_t length = mz_zip_reader_entry_save_buffer_length(reader);
            // SPIR-V is whole 32-bit words; a shader of radiante-pt is well under 16 MB.
            if (length <= 0 || length % 4 != 0 || length > (16 << 20) || name.find('/') != std::string::npos) {
                continue;
            }
            std::vector<uint32_t> words(static_cast<size_t>(length) / 4);
            if (mz_zip_reader_entry_save_buffer(reader, words.data(), length) != MZ_OK) { continue; }
            if (!takeCacheFooter(words)) { continue; }
            bundle.files.emplace(name, std::move(words));
        }
        mz_zip_reader_close(reader);
    }
    mz_zip_reader_delete(&reader);
    shaderOut() << "SPIR-V bundle " << bundle.path.filename().string() << ": " << bundle.files.size() << " shaders"
                << std::endl;
}

// The bundle's SPIR-V of a cache file name, or empty.
std::vector<uint32_t> bundledSpirv(const std::string &name) {
    SpirvBundle &bundle = spirvBundle();
    std::scoped_lock lock(bundle.mutex);
    if (!bundle.read) {
        bundle.read = true;
        readBundle(bundle);
    }
    const auto found = bundle.files.find(name);
    return found == bundle.files.end() ? std::vector<uint32_t>{} : found->second;
}

// ---- The cache folder

// Unique among the temporary files of every game that may share the cache folder.
std::string temporaryTag() {
    static const uint64_t process =
        static_cast<uint64_t>(std::chrono::steady_clock::now().time_since_epoch().count()) ^
        (static_cast<uint64_t>(std::hash<std::thread::id>{}(std::this_thread::get_id())) << 1);
    static std::atomic<uint64_t> counter{0};
    return toHex(process) + "-" + toHex(counter.fetch_add(1, std::memory_order_relaxed));
}

// Writes a cache file under a temporary name and renames it into place, so that no reader (another thread, another
// game sharing the folder, the next start after a crash) can find half a file. The temporary name ends in .spv as
// well, so one a crash leaves behind is trimmed with the rest. False when the file could not be stored.
bool storeSpirv(const fs::path &path, std::span<const uint32_t> spirv) {
    std::error_code error;
    fs::create_directories(path.parent_path(), error);
    if (error) { return false; }
    fs::path temporary = path;
    temporary.replace_extension("." + temporaryTag() + ".spv");
    {
        std::ofstream file(temporary, std::ios::binary | std::ios::trunc);
        if (!file) { return false; }
        file.write(reinterpret_cast<const char *>(spirv.data()), static_cast<std::streamsize>(spirv.size_bytes()));
        const uint32_t footer[2] = {kCacheFooterMark, hashWords(spirv)};
        file.write(reinterpret_cast<const char *>(footer), sizeof(footer));
        file.close();
        if (!file) {
            fs::remove(temporary, error);
            return false;
        }
    }
    fs::rename(temporary, path, error);
    if (error) {
        fs::remove(temporary, error);
        return false;
    }
    return true;
}

// Removes the files used longest ago (a cache hit renews a file's write time) beyond kMaxCachedShaders.
void trimCacheDirectory(const fs::path &directory) {
    std::vector<std::pair<fs::file_time_type, fs::path>> files;
    std::error_code error;
    for (fs::directory_iterator it(directory, error), end; !error && it != end; it.increment(error)) {
        std::error_code entryError;
        if (it->path().extension() == ".spv" && it->is_regular_file(entryError)) {
            files.emplace_back(it->last_write_time(entryError), it->path());
        }
    }
    if (files.size() <= kMaxCachedShaders) { return; }
    const auto excess = static_cast<std::ptrdiff_t>(files.size() - kMaxCachedShaders);
    std::nth_element(files.begin(), files.begin() + excess, files.end());
    for (auto it = files.begin(); it != files.begin() + excess; ++it) { fs::remove(it->second, error); }
}

// ---- Compiling

// The source with `injected` on its own line after the #version line and the blank and #extension lines that follow
// it; at the very start when the source does not begin with #version.
std::string injectAfterVersion(std::string source, std::string_view injected) {
    if (injected.empty()) { return source; }
    const auto nextLine = [&](size_t from) {
        const size_t end = source.find('\n', from);
        return end == std::string::npos ? source.size() : end + 1;
    };
    size_t position = 0;
    if (source.starts_with("#version")) {
        position = nextLine(0);
        while (position < source.size()) {
            const size_t next = nextLine(position);
            std::string_view line = std::string_view(source).substr(position, next - position);
            if (line.ends_with('\n')) { line.remove_suffix(1); }
            const size_t content = line.find_first_not_of(" \t\r");
            if (content != std::string_view::npos && !line.substr(content).starts_with("#extension")) { break; }
            position = next;
        }
    }
    source.insert(position, std::string(injected) + "\n");
    return source;
}

// Marks every load of an element of a descriptor array (textures[], the image and sampler tables) NonUniform, and the
// access chain it loads through.
//
// The shaders index those arrays with nonuniformEXT, but almost always hand the element to a helper function
// (sampleTexture(textures[nonuniformEXT(id)], ...)). glslang then passes a pointer to the element, and the load inside
// the helper carries no NonUniform decoration: only the index does. Vulkan wants the decoration on what the image
// instruction reads, and RADV goes by it. Without it, lanes of one wave that hit different textures all sampled the
// first lane's: in an any-hit shader the alpha test read the wrong texture, kept see-through texels of entity skins,
// and the pig's, cow's and villager's sides came out black. NVIDIA's drivers do not need the decoration.
// A load of a uniform index costs RADV nothing more than a check.
void decorateNonUniformResources(std::vector<uint32_t> &spirv) {
    constexpr uint32_t kHeaderWords = 5;
    if (spirv.size() <= kHeaderWords || spirv[0] != 0x07230203u) return;
    enum : uint32_t {
        OpCapability = 17,
        OpTypeVoid = 19,
        OpTypeImage = 25,
        OpTypeSampler = 26,
        OpTypeSampledImage = 27,
        OpTypeArray = 28,
        OpTypeRuntimeArray = 29,
        OpTypePointer = 32,
        OpTypeForwardPointer = 39,
        OpVariable = 59,
        OpLoad = 61,
        OpAccessChain = 65,
        OpInBoundsAccessChain = 66,
        OpDecorate = 71,
        OpCopyObject = 83,
        DecorationNonUniform = 5300,
        CapabilityShaderNonUniform = 5301,
    };

    std::unordered_set<uint32_t> resourceTypes;  // images, samplers, sampled images
    std::unordered_set<uint32_t> resourceArrays; // arrays of them
    std::unordered_set<uint32_t> arrayPointers;  // pointers to those arrays
    std::unordered_set<uint32_t> arrayVariables; // descriptor arrays
    std::unordered_set<uint32_t> elementPointers; // access chains into them
    std::unordered_set<uint32_t> alreadyNonUniform;
    std::vector<uint32_t> toDecorate;
    bool hasCapability = false;
    size_t firstType = 0;

    for (size_t at = kHeaderWords; at < spirv.size();) {
        const uint32_t count = spirv[at] >> 16;
        const uint32_t opcode = spirv[at] & 0xFFFFu;
        if (count == 0 || at + count > spirv.size()) return; // malformed: leave it alone
        const uint32_t *w = spirv.data() + at;
        switch (opcode) {
            case OpCapability:
                if (count >= 2 && w[1] == CapabilityShaderNonUniform) hasCapability = true;
                break;
            case OpDecorate:
                if (count >= 3 && w[2] == DecorationNonUniform) alreadyNonUniform.insert(w[1]);
                break;
            case OpTypeImage:
            case OpTypeSampler:
            case OpTypeSampledImage:
                if (count >= 2) resourceTypes.insert(w[1]);
                break;
            case OpTypeArray:
            case OpTypeRuntimeArray:
                if (count >= 3 && resourceTypes.contains(w[2])) resourceArrays.insert(w[1]);
                break;
            case OpTypePointer:
                if (count >= 4 && resourceArrays.contains(w[3])) arrayPointers.insert(w[1]);
                break;
            case OpVariable:
                if (count >= 3 && arrayPointers.contains(w[1])) arrayVariables.insert(w[2]);
                break;
            case OpAccessChain:
            case OpInBoundsAccessChain:
                if (count >= 4 && (arrayVariables.contains(w[3]) || elementPointers.contains(w[3]))) {
                    elementPointers.insert(w[2]);
                    toDecorate.push_back(w[2]);
                }
                break;
            case OpCopyObject:
                if (count >= 4 && elementPointers.contains(w[3])) {
                    elementPointers.insert(w[2]);
                    toDecorate.push_back(w[2]);
                }
                break;
            case OpLoad:
                if (count >= 4 && elementPointers.contains(w[3])) toDecorate.push_back(w[2]);
                break;
            default: break;
        }
        // Decorations go before the first type declaration (the annotations section ends there).
        if (firstType == 0 && opcode >= OpTypeVoid && opcode <= OpTypeForwardPointer) {
            firstType = at;
        }
        at += count;
    }

    std::vector<uint32_t> decorations;
    std::unordered_set<uint32_t> added;
    for (uint32_t id : toDecorate) {
        if (alreadyNonUniform.contains(id) || !added.insert(id).second) continue;
        decorations.insert(decorations.end(), {(3u << 16) | OpDecorate, id, DecorationNonUniform});
    }
    if (decorations.empty() || firstType == 0) return;
    spirv.insert(spirv.begin() + static_cast<ptrdiff_t>(firstType), decorations.begin(), decorations.end());
    if (!hasCapability) {
        // Capabilities come first, right after the header.
        const uint32_t capability[] = {(2u << 16) | OpCapability, CapabilityShaderNonUniform};
        spirv.insert(spirv.begin() + kHeaderWords, std::begin(capability), std::end(capability));
    }
}

// Whether a module has ray queries. One that has must declare micromaps where the scene has them (below), whatever flags
// its rays carry: without that the first of them that met one hung the GPU.
bool tracesWithRayQueries(const std::vector<uint32_t> &spirv) {
    constexpr uint32_t OpCapability = 17;
    constexpr uint32_t CapabilityRayQueryKHR = 4472;
    for (size_t at = 5; at + 1 < spirv.size();) {
        const uint32_t words = spirv[at] >> 16;
        if (words == 0 || (spirv[at] & 0xFFFFu) != OpCapability) break;
        if (spirv[at + 1] == CapabilityRayQueryKHR) return true;
        at += words;
    }
    return false;
}

// Declares the RayTracingOpacityMicromapEXT capability (and SPV_EXT_opacity_micromap) in a module whose shadow rays
// trace with the ForceOpacityMicromap2StateEXT flag (util/ray.glsl, VPT_OMM_SUPPORTED).
//
// The shaders give the flag by its value instead of enabling GL_EXT_opacity_micromap: with that extension in the module,
// the SPIR-V optimizer skips the passes that only run on modules whose extensions it knows (it does not know this one
// yet), and the rest of its passes then took minutes and gigabytes on the closest-hit shader, which came out more than
// twice its size. The capability is added after optimization instead, where it changes nothing else.
void declareOpacityMicromaps(std::vector<uint32_t> &spirv) {
    constexpr uint32_t kHeaderWords = 5;
    constexpr uint32_t OpExtension = 10;
    constexpr uint32_t OpCapability = 17;
    constexpr uint32_t CapabilityRayTracingOpacityMicromapEXT = 5381;
    if (spirv.size() <= kHeaderWords || spirv[0] != kSpirvMagic) return;

    // Capabilities open the module, extensions follow them: both go in right after the last capability.
    size_t afterCapabilities = kHeaderWords;
    for (size_t at = kHeaderWords; at < spirv.size();) {
        const uint32_t words = spirv[at] >> 16;
        const uint32_t opcode = spirv[at] & 0xFFFFu;
        if (words == 0 || opcode != OpCapability) break;
        if (spirv[at + 1] == CapabilityRayTracingOpacityMicromapEXT) return;
        at += words;
        afterCapabilities = at;
    }
    constexpr char kName[] = "SPV_EXT_opacity_micromap";
    std::vector<uint32_t> added = {(2u << 16) | OpCapability, CapabilityRayTracingOpacityMicromapEXT};
    const size_t nameWords = (sizeof(kName) + 3) / 4; // the terminating zero included, padded to whole words
    std::vector<uint32_t> name(nameWords, 0);
    std::memcpy(name.data(), kName, sizeof(kName));
    added.push_back((static_cast<uint32_t>(1 + nameWords) << 16) | OpExtension);
    added.insert(added.end(), name.begin(), name.end());
    spirv.insert(spirv.begin() + static_cast<ptrdiff_t>(afterCapabilities), added.begin(), added.end());
}

// The Vulkan version shaders are compiled for. Phones are at 1.3, and the NDK's shaderc knows no newer one.
#ifdef __ANDROID__
constexpr shaderc_env_version kShadercVulkan = shaderc_env_version_vulkan_1_3;
constexpr spv_target_env kSpirvVulkan = SPV_ENV_VULKAN_1_3;
#else
constexpr shaderc_env_version kShadercVulkan = shaderc_env_version_vulkan_1_4;
constexpr spv_target_env kSpirvVulkan = SPV_ENV_VULKAN_1_4;
#endif

// shaderc's performance passes, run without the validation the optimizer does first. A module with the micromap flag
// but not yet its capability (declareOpacityMicromaps) is invalid until that capability goes in, and newer SPIRV-Tools
// check the ray flags against the capabilities (Vulkan SDK 1.4.363: "The ForceOpacityMicromap2StateKHR flag requires
// the RayTracingOpacityMicromapKHR ... capabilities"), so shaderc's own optimization failed and no ray tracing shader
// compiled. Should the optimizer fail anyway, the unoptimized module is kept: slower, but it runs.
std::vector<uint32_t> optimizeUnvalidated(std::vector<uint32_t> spirv, const std::string &sourcePath) {
    spvtools::Optimizer optimizer(kSpirvVulkan);
    optimizer.RegisterPerformancePasses();
    spvtools::OptimizerOptions optimizerOptions;
    optimizerOptions.set_run_validator(false);
    std::vector<uint32_t> optimized;
    if (!optimizer.Run(spirv.data(), spirv.size(), &optimized, optimizerOptions)) {
        shaderErr() << "could not optimize " << sourcePath << "; using it unoptimized" << std::endl;
        return spirv;
    }
    return optimized;
}

std::vector<uint32_t> compileSource(const std::string &sourcePath,
                                    VkShaderStageFlagBits stage,
                                    const std::unordered_map<std::string, std::string> &definitions,
                                    const std::vector<std::string> &includeDirectories,
                                    std::string_view injectedSource,
                                    bool optimized = true) {
    std::ifstream file(sourcePath, std::ios::binary);
    if (!file) {
        if (!quietErrors) shaderErr() << "Cannot open source file: " << sourcePath << std::endl;
        throw std::runtime_error("cannot open shader source " + sourcePath);
    }
    const std::string source = injectAfterVersion(readAll(file), injectedSource);

    std::vector<fs::path> searchPath;
    searchPath.reserve(includeDirectories.size() + 1);
    searchPath.push_back(fs::path(sourcePath).parent_path());
    for (const std::string &directory : includeDirectories) { searchPath.emplace_back(directory); }

    const auto ommDefinition = definitions.find("VPT_OMM_SUPPORTED");
    const bool micromaps = ommDefinition != definitions.end() && ommDefinition->second == "1" &&
                           (stage & (VK_SHADER_STAGE_RAYGEN_BIT_KHR | VK_SHADER_STAGE_CLOSEST_HIT_BIT_KHR |
                                     VK_SHADER_STAGE_MISS_BIT_KHR | VK_SHADER_STAGE_COMPUTE_BIT)) != 0;

    shaderc::CompileOptions options;
    for (const auto &[name, value] : definitions) { options.AddMacroDefinition(name, value); }
    options.SetTargetEnvironment(shaderc_target_env_vulkan, kShadercVulkan);
#ifdef __ANDROID__
    // For SPIR-V 1.6 the NDK's glslang gives a compute shader's group size by ids (LocalSizeId) instead of by value
    // (LocalSize). Vulkan allows it, but Adreno's driver ran such shaders without a single write of theirs arriving:
    // the world was black, while the shaders compiled on the PC, whose newer glslang writes LocalSize, all worked.
    options.SetTargetSpirv(shaderc_spirv_version_1_5);
#endif
    options.SetSourceLanguage(shaderc_source_language_glsl);
    // Modules with the micromap flag are optimized below instead (optimizeUnvalidated), as shaderc validates first.
    options.SetOptimizationLevel(micromaps || !optimized ? shaderc_optimization_level_zero :
                                                            shaderc_optimization_level_performance);
    options.SetIncluder(std::make_unique<ShaderIncluder>(std::move(searchPath)));

    const shaderc::Compiler compiler;
    const shaderc::SpvCompilationResult result = compiler.CompileGlslToSpv(
        source, shaderKindFromStage(stage), sourcePath.c_str(), options);
    if (result.GetCompilationStatus() != shaderc_compilation_status_success) {
        if (!quietErrors) {
            shaderErr() << "failed to compile shader source " << sourcePath << "\n"
                        << result.GetErrorMessage() << std::endl;
            throw std::runtime_error("shader " + sourcePath + " does not compile");
        }
        // A check reports the compiler's own lines, which name the file and line.
        throw std::runtime_error(result.GetErrorMessage().empty() ? "shader " + sourcePath + " does not compile"
                                                                  : result.GetErrorMessage());
    }
    std::vector<uint32_t> spirv(result.cbegin(), result.cend());
    if (micromaps) { spirv = optimizeUnvalidated(std::move(spirv), sourcePath); }
    decorateNonUniformResources(spirv);
    // Of the compute shaders only those that trace.
    if (micromaps && (stage != VK_SHADER_STAGE_COMPUTE_BIT || tracesWithRayQueries(spirv))) {
        declareOpacityMicromaps(spirv);
    }
    return spirv;
}

} // namespace

shaderc_shader_kind shaderKindFromStage(VkShaderStageFlagBits stage) {
    switch (stage) {
        case VK_SHADER_STAGE_VERTEX_BIT: return shaderc_glsl_vertex_shader;
        case VK_SHADER_STAGE_FRAGMENT_BIT: return shaderc_glsl_fragment_shader;
        case VK_SHADER_STAGE_COMPUTE_BIT: return shaderc_glsl_compute_shader;
        case VK_SHADER_STAGE_RAYGEN_BIT_KHR: return shaderc_glsl_raygen_shader;
        case VK_SHADER_STAGE_MISS_BIT_KHR: return shaderc_glsl_miss_shader;
        case VK_SHADER_STAGE_CLOSEST_HIT_BIT_KHR: return shaderc_glsl_closesthit_shader;
        case VK_SHADER_STAGE_ANY_HIT_BIT_KHR: return shaderc_glsl_anyhit_shader;
        case VK_SHADER_STAGE_INTERSECTION_BIT_KHR: return shaderc_glsl_intersection_shader;
        case VK_SHADER_STAGE_CALLABLE_BIT_KHR: return shaderc_glsl_callable_shader;
        default: break;
    }
    shaderErr() << "unsupported shader stage " << stage << std::endl;
    throw std::invalid_argument("unsupported shader stage " + std::to_string(stage));
}

// ---- ShaderSpirvCache

std::vector<uint32_t> ShaderSpirvCache::readCachedSpirv(const std::filesystem::path &path) {
    std::ifstream file(path, std::ios::binary | std::ios::ate);
    if (!file) { return {}; }
    std::vector<uint32_t> spirv = readWords(file);
    if (!takeCacheFooter(spirv)) { return {}; }
    return spirv;
}

void ShaderSpirvCache::writeCachedSpirv(const std::filesystem::path &path, const std::vector<uint32_t> &spirv) {
    if (storeSpirv(path, spirv)) { trimCacheDirectory(path.parent_path()); }
}

// ---- ShaderIncluder

struct ShaderIncluder::IncludeData {
    shaderc_include_result result{};
    std::string sourceName;
    std::string content;
};

ShaderIncluder::ShaderIncluder(std::vector<std::filesystem::path> includeDirectories)
    : includeDirectories_(std::move(includeDirectories)) {}

shaderc_include_result *ShaderIncluder::GetInclude(const char *requestedSource,
                                                   shaderc_include_type type,
                                                   const char *requestingSource,
                                                   size_t) {
    // Nothing may be thrown back through shaderc's C interface.
    try {
        const fs::path requested(requestedSource);
        fs::path resolved;
        std::error_code error;
        if (type == shaderc_include_type_relative && requestingSource != nullptr && requestingSource[0] != '\0') {
            const fs::path beside = fs::path(requestingSource).parent_path() / requested;
            if (fs::is_regular_file(beside, error)) { resolved = makeCanonical(beside); }
        }
        for (size_t i = 0; resolved.empty() && i < includeDirectories_.size(); i++) {
            const fs::path candidate = includeDirectories_[i] / requested;
            if (fs::is_regular_file(candidate, error)) { resolved = makeCanonical(candidate); }
        }

        // An empty source name tells shaderc the include failed, and the content says why.
        auto data = std::make_unique<IncludeData>();
        if (resolved.empty()) {
            data->content = "Failed to resolve include: " + std::string(requestedSource);
        } else if (std::ifstream file(resolved, std::ios::binary); file) {
            data->sourceName = resolved.string();
            data->content = readAll(file);
        } else {
            data->content = "Failed to open include: " + resolved.string();
        }
        data->result = {data->sourceName.c_str(), data->sourceName.size(), data->content.c_str(),
                        data->content.size(), data.get()};
        return &data.release()->result;
    } catch (...) {
        // Never written, so it can be handed to every thread; no user data, so ReleaseInclude leaves it alone.
        static constexpr std::string_view reason = "Failed to include a file: out of memory or an unusable path";
        static shaderc_include_result failed{"", 0, reason.data(), reason.size(), nullptr};
        return &failed;
    }
}

void ShaderIncluder::ReleaseInclude(shaderc_include_result *data) {
    if (data != nullptr) { delete static_cast<IncludeData *>(data->user_data); }
}

// ---- Shader

Shader::Shader(std::shared_ptr<Device> device, std::string path) : device_(std::move(device)) {
    std::ifstream file(path, std::ios::binary | std::ios::ate);
    if (!file) {
        shaderErr() << "Cannot open file: " << path << std::endl;
        throw std::runtime_error("cannot open shader " + path);
    }
    createModule(readWords(file), path);
#ifdef DEBUG
    shaderOut() << "created shader module for " << path << std::endl;
#endif
}

Shader::Shader(std::shared_ptr<Device> device, const std::filesystem::path &path) : device_(std::move(device)) {
    const std::u8string u8 = path.u8string();
    const std::string display(reinterpret_cast<const char *>(u8.data()), u8.size());
    std::ifstream file(path, std::ios::binary | std::ios::ate);
    if (!file) {
        shaderErr() << "Cannot open file: " << display << std::endl;
        throw std::runtime_error("cannot open shader " + display);
    }
    createModule(readWords(file), display);
#ifdef DEBUG
    shaderOut() << "created shader module for " << display << std::endl;
#endif
}

Shader::Shader(std::shared_ptr<Device> device,
               std::string sourcePath,
               VkShaderStageFlagBits stage,
               std::unordered_map<std::string, std::string> definitions,
               std::vector<std::string> includeDirectories,
               std::string injectedSource)
    : Shader(std::move(device),
             compileGlslToSpv(std::move(sourcePath), stage, std::move(definitions), std::move(includeDirectories),
                              std::move(injectedSource))) {}

Shader::Shader(std::shared_ptr<Device> device, CompileResult compileResult)
    : device_(std::move(device)), compileUnoptimized_(std::move(compileResult.compileUnoptimized)) {
    createModule(compileResult.spirv, compileResult.sourcePath);
#ifdef DEBUG
    shaderOut() << "created runtime shader module for " << compileResult.sourcePath << std::endl;
#endif
}

Shader::~Shader() {
    vkDestroyShaderModule(device_->vkDevice(), module_, nullptr);
}

Shader::QuietErrors::QuietErrors() : previous_(quietErrors) {
    quietErrors = true;
}

Shader::QuietErrors::~QuietErrors() {
    quietErrors = previous_;
}

void Shader::setBundle(const std::filesystem::path &zip) {
    SpirvBundle &bundle = spirvBundle();
    std::scoped_lock lock(bundle.mutex);
    if (bundle.path == zip) { return; }
    bundle.path = zip;
    bundle.read = false;
    bundle.files.clear();
}

Shader::CompileResult Shader::compileGlslToSpv(std::string sourcePath,
                                               VkShaderStageFlagBits stage,
                                               std::unordered_map<std::string, std::string> definitions,
                                               std::vector<std::string> includeDirectories,
                                               std::string injectedSource,
                                               const std::filesystem::path &cacheDir) {
    CompileResult result;
    result.stage = stage;
#ifdef __ANDROID__
    result.compileUnoptimized = [=] {
        return compileSource(sourcePath, stage, definitions, includeDirectories, injectedSource, false);
    };
#endif

    // The cache file is named after everything the compile reads; without a cache there is nothing to name.
    fs::path cacheFile;
    if (!cacheDir.empty()) {
        SourceIndex index(includeDirectories);
        SourceFile &source = index.file(makeCanonical(sourcePath));
        if (const std::optional<uint64_t> dependencyHash = DependencyWalk(index).hash(source)) {
            cacheFile = cacheDir / (compiledHash(source.hashKey, stage, definitions, includeDirectories, injectedSource,
                                                 *dependencyHash) +
                                    ".spv");
            result.cacheFilePath = cacheFile.string();
            std::error_code error;
            if (fs::is_regular_file(cacheFile, error)) {
                std::vector<uint32_t> spirv = ShaderSpirvCache::readCachedSpirv(cacheFile);
                if (!spirv.empty()) {
                    // Used now: the trim removes what has gone longest unused, not what was written longest ago.
                    fs::last_write_time(cacheFile, fs::file_time_type::clock::now(), error);
                    result.sourcePath = std::move(sourcePath);
                    result.spirv = std::move(spirv);
                    result.cacheHit = true;
                    return result;
                }
                result.cacheReadFailed = true;
            }
            // Not compiled on this computer yet, but compiled when Radiante was built: the same files and settings
            // give the same name, so it is the same SPIR-V.
            std::vector<uint32_t> bundled = bundledSpirv(cacheFile.filename().string());
            if (!bundled.empty()) {
                ShaderSpirvCache::writeCachedSpirv(cacheFile, bundled);
                result.sourcePath = std::move(sourcePath);
                result.spirv = std::move(bundled);
                result.cacheHit = true;
                result.bundleHit = true;
                return result;
            }
        }
    }

    result.spirv = compileSource(sourcePath, stage, definitions, includeDirectories, injectedSource);
    if (!cacheFile.empty()) { ShaderSpirvCache::writeCachedSpirv(cacheFile, result.spirv); }
    result.sourcePath = std::move(sourcePath);
    return result;
}

VkShaderModule &Shader::vkShaderModule() {
    return module_;
}

namespace {
std::atomic<int> &chosenPointerForm() {
    static std::atomic<int> form = [] {
        const char *asked = std::getenv("RADIANTE_POINTER_FORM");
        const int value = asked != nullptr ? std::atoi(asked) : 0;
        return value == 1 || value == 2 ? value : 0;
    }();
    return form;
}

bool playsRefusal() {
    static const bool plays = [] {
        const char *asked = std::getenv("RADIANTE_POINTER_FORM");
        return asked != nullptr && std::string_view(asked) == "refuse";
    }();
    return plays;
}

// Whether a module's SPIR-V is kept, for the driver that may refuse it.
bool keepsPointerSpirv() {
#ifdef __ANDROID__
    return true;
#else
    return playsRefusal();
#endif
}
} // namespace

bool Shader::playedRefusal() const {
    return playsRefusal() && !pointerSpirv_.empty();
}

PointerForm Shader::pointerForm() {
    return static_cast<PointerForm>(chosenPointerForm().load(std::memory_order_relaxed));
}

void Shader::setPointerForm(PointerForm form) {
    chosenPointerForm().store(static_cast<int>(form), std::memory_order_relaxed);
}

std::shared_ptr<Shader> Shader::withPointers(PointerForm form) const {
    CompileResult changed;
    changed.sourcePath = name_;
    changed.spirv = withPointerForm(pointerSpirv_, form);
    return changed.spirv.empty() ? nullptr : Shader::create(device_, std::move(changed));
}

std::shared_ptr<Shader> Shader::unoptimized() const {
    if (!compileUnoptimized_) { return nullptr; }
    try {
        CompileResult plain;
        plain.sourcePath = label_.substr(0, label_.find(" ("));
        plain.spirv = compileUnoptimized_();
        return Shader::create(device_, std::move(plain));
    } catch (const std::exception &error) {
        shaderErr() << label_ << " could not be compiled again unoptimized: " << error.what() << std::endl;
        return nullptr;
    }
}

void Shader::createModule(std::span<const uint32_t> spirv, const std::string &name) {
    if (spirv.empty() || spirv.front() != kSpirvMagic) {
        shaderErr() << name << " is not SPIR-V" << std::endl;
        throw std::runtime_error("shader " + name + " is not SPIR-V");
    }
    const std::vector<uint32_t> changed = withPointerForm(spirv, pointerForm());
    if (!changed.empty()) { spirv = changed; }
    if (changed.empty() && keepsPointerSpirv() && !withPointerForm(spirv, PointerForm::Whole).empty()) {
        pointerSpirv_.assign(spirv.begin(), spirv.end());
        name_ = name;
    }
    label_ = name.substr(name.find_last_of("/\\") + 1) + " (" + std::to_string(spirv.size_bytes() / 1024) + " KB)";
    VkShaderModuleCreateInfo createInfo{VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO};
    createInfo.codeSize = spirv.size_bytes();
    createInfo.pCode = spirv.data();
    if (vkCreateShaderModule(device_->vkDevice(), &createInfo, nullptr, &module_) != VK_SUCCESS) {
        shaderErr() << "failed to create shader module for " << name << std::endl;
        throw std::runtime_error("could not create the shader module of " + name);
    }
}

} // namespace gpu
