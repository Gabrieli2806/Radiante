#pragma once

#include "common/singleton.hpp"
#include "prism/all_extern.hpp"
#include "prism/gpu/gpu.hpp"

#include <atomic>
#include <filesystem>
#include <memory>

class Textures;
class Framework;
struct SharedDeviceHandles;
class Buffers;
class PackSky;
class World;

// Settings the game pushes down through the Options JNI calls. Java sets them from whichever thread the player
// changed the setting on, while the render thread and the section builders read them: each is atomic, a value
// of its own that nothing reads together with another.
struct Options {
    // Set when a setting needs the world pipeline rebuilt; the next frame (or recreatePending) rebuilds it.
    std::atomic<bool> needRecreate{false};

    std::atomic<uint32_t> chunkBuildingBatchSize{2};
    std::atomic<uint32_t> chunkBuildingTotalBatches{4};
    std::atomic<bool> collectChunkEmission{false};
    // How far from the camera glowing entities (dropped items, item frames) still light their surroundings, in
    // blocks.
    std::atomic<double> entityLightReach{64.0};
};

// The renderer as the game sees it: the frame framework and the textures, buffers and world it draws. One per
// process, made when Minecraft's device exists (initRenderer) and closed with the game.
class Renderer : public Singleton<Renderer> {
    friend class Singleton<Renderer>;

  public:
    // Where the mod unpacked its native files (shaders, DLSS libraries) and keeps its caches.
    static std::filesystem::path folderPath;
    static Options options;

    ~Renderer();

    std::shared_ptr<Framework> framework();
    std::shared_ptr<Textures> textures();
    std::shared_ptr<Buffers> buffers();
    std::shared_ptr<World> world();
    std::shared_ptr<PackSky> packSky();

    // Waits for the GPU and releases everything; the accessors return null afterwards.
    void close();

  private:
    explicit Renderer(const SharedDeviceHandles &handles);

    std::shared_ptr<Framework> framework_;
    std::shared_ptr<Textures> textures_;
    std::shared_ptr<Buffers> buffers_;
    std::shared_ptr<World> world_;
    std::shared_ptr<PackSky> packSky_;
};
