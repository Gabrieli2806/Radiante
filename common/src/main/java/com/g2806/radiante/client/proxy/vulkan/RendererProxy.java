package com.g2806.radiante.client.proxy.vulkan;

public class RendererProxy {

    public static native void initFolderPath(String folderPath);

    /** Creates the shared VkInstance with the renderer's extra extensions. Returns a VkResult. */
    public static native int createInstance(long createInfo, long allocator, long outInstance);

    /** Creates the shared VkDevice with ray tracing features enabled. Returns a VkResult. */
    public static native int createDevice(long physicalDevice, long createInfo, long allocator, long outDevice);

    public static native boolean isRayTracingCapable(long physicalDevice);

    /** How a GPU can trace: 0 not at all, 1 with ray queries only (phones), 2 with ray tracing pipelines. */
    public static native int tracingSupport(long physicalDevice);

    /** Whether createDevice made this device with the renderer's additions; without them it may not be used. */
    public static native boolean deviceServesRenderer(long device);

    public static native boolean initRenderer(long instance, long physicalDevice, long device, long mainQueue,
        int mainQueueFamily, long secondaryQueue, int secondaryQueueFamily, int width, int height);


    /**
     * Records this frame's world rendering into {@code targetImage} and writes the resulting command buffer
     * handles, in execution order, into {@code outCommandBuffers}. Returns how many were written.
     */
    public static native int renderFrame(long targetImage, int width, int height, int traceWidth, int traceHeight,
        int vkFormat, long[] outCommandBuffers);

    /** Records the Minecraft submit these command buffers belong to, then opens the next frame slot. */
    public static native void markSubmitted(long timelineSemaphore, long timelineValue);

    public static native void flushTextureUploads();

    /**
     * About once a second, whatever is on screen: without traced frames (ray tracing off, a menu) the renderer frees what
     * texture calls replaced only here. Does nothing when frames were traced since the last call.
     */
    public static native void idle();

    public static native void lockQueue();

    public static native void unlockQueue();

    public static native void close();

    /** Turns the renderer's own diagnostic output on or off; it is off unless the player asks for it. */
    public static native void setLoggingEnabled(boolean enabled);

    public static native void shouldRenderWorld(boolean renderWorld);

    /** Frames DLSS can generate per rendered frame, 0 when frame generation is unavailable. */
    public static native int maxGeneratedFrames();

    public static native void setGeneratedFrames(int frames);

    /** Frames put on screen per second, real plus generated; 0 while frame generation is off. */
    public static native int presentedFrameRate();

    /**
     * Minecraft's depth texture for the next {@link #renderFrame} to fill with the traced world's depth, so that what
     * Minecraft draws afterwards is hidden behind the traced world. The four numbers are how its projection turns a
     * view space z into clip z and w: z * zScale + zOffset and z * wScale + wOffset. Asked for anew every frame.
     */
    public static native void setOverlayDepthTarget(long depthImage, int vkFormat, float zScale, float zOffset,
        float wScale, float wOffset);

    /** Pipeline image slots holding the depth and motion vectors frame generation reads. */
    public static native void setFrameGenerationImages(int depthSlot, int motionVectorSlot);

    /** Opens the Streamline frame; called once per client frame. */
    public static native void beginFrameGenerationFrame();

    /** Latency marker for Reflex (see FrameGeneration.Marker). */
    public static native void frameGenerationMarker(int marker);

    /** NVIDIA Reflex: 0 off, 1 low latency, 2 low latency with Boost; nothing where the GPU lacks it. */
    public static native void setReflexMode(int mode);

    /**
     * Runs the pipeline rebuild a settings change asked for, now and on the calling thread, instead of inside the
     * next frame. Meant for a worker thread while the render thread keeps the window responsive.
     */
    public static native void rebuildPendingPipeline();

    /**
     * Builds the world pipeline now, on the calling thread, at the given trace size, when it is not built or a change
     * is pending: the start-up warm-up compiles the shaders and ray tracing pipelines this way before the first
     * world. Waits for a frame or rebuild already running, and does nothing when the pipeline is up to date. False
     * when the build failed.
     */
    public static native boolean warmUpPipeline(int traceWidth, int traceHeight);

    /**
     * Whether a frame traced at this size would build the pipeline first (a change pending, another size, nothing
     * built yet), or a build is running on another thread. Never waits: asked before every frame (PipelineCompile).
     */
    public static native boolean rebuildPendingFor(int traceWidth, int traceHeight);

    /** Rebuild progress: 0-100 while shaders compile, 1000-1100 while the passes' pipelines are created. */
    public static native int rebuildProgress();

    /** Error lines the renderer wrote since the last call (null when none), for the game log. */
    public static native String drainNativeErrors();

    /** Diagnostic lines the renderer wrote since the last call (null when none), while Debug logging is on. */
    public static native String drainNativeInfo();

    /** NVIDIA Reflex's latency timings of the last frames in ms (FrameGeneration.reflexLatencyMs); -1 without. */
    public static native float reflexLatencyMs(int part);

    /** True once the device has NVIDIA Reflex (VK_NV_low_latency2). */
    public static native boolean isReflexSupported();

    /** Chains the Reflex swapchain structure into a VkSwapchainCreateInfoKHR, by address. */
    public static native void reflexChainSwapchainCreate(long createInfo);

    /** The swapchain Minecraft presents to; 0 while it is rebuilt. */
    public static native void reflexSetSwapchain(long swapchain);

    /** Chains this frame's present id into a VkPresentInfoKHR, by address. */
    public static native void reflexChainPresent(long presentInfo);

    /** Asks for the frame of a VkPresentInfoKHR, by address, to be shown at that System.nanoTime(), where Android can. */
    public static native void showAt(long presentInfo, long nanoseconds);

    /** Resets the short-window GPU timestamp probe for Auto-Tune ("Optimize for my GPU"). */
    public static native void resetGpuProbe();

    /** Completed frames timed since {@link #resetGpuProbe()}. */
    public static native int gpuProbeFrames();

    /** Outlier-trimmed mean GPU world pass time in milliseconds since {@link #resetGpuProbe()}, or 0. */
    public static native float gpuProbeMeanMs();

    /** Total physical device-local video memory on the GPU in MB, or 0 before initialization. */
    public static native long totalDeviceMemoryMb();

}
