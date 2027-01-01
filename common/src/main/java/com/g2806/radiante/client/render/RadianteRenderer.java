package com.g2806.radiante.client.render;

import com.g2806.radiante.client.RadianteClient;
import com.g2806.radiante.client.option.Options;
import com.g2806.radiante.client.pipeline.Pipeline;
import com.g2806.radiante.client.pipeline.PipelineBuild;
import com.g2806.radiante.client.proxy.vulkan.BufferProxy;
import com.g2806.radiante.client.proxy.vulkan.RendererProxy;
import com.g2806.radiante.client.proxy.vulkan.TextureProxy;
import com.g2806.radiante.client.proxy.world.PlayerProxy;
import com.g2806.radiante.compat.VersionCompat;
import com.g2806.radiante.mixin.backend.VulkanCommandEncoderAccessor;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.AbstractEndPortalRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.state.level.CameraEntityRenderState;
import net.minecraft.client.renderer.state.level.ChunkLoadingRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.MoonPhase;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDevice;
import org.slf4j.Logger;

/** Drives the native renderer: device setup, per-frame world rendering and the blit into Minecraft's target. */
public final class RadianteRenderer {

    public static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_FRAME_COMMAND_BUFFERS = 8;

    private static volatile boolean active;
    private static VkDevice vkDevice;
    private static final long[] commandBufferHandles = new long[MAX_FRAME_COMMAND_BUFFERS];
    private static final Matrix4f glintMatrix = new Matrix4f();

    private RadianteRenderer() {
    }

    /** PCI vendor of the GPU in use: 0x10DE NVIDIA, 0x1002 AMD, 0x8086 Intel; 0 before the device exists. */
    private static int gpuVendorId;
    private static String gpuName = "";
    private static int gpuDriverVersion;

    /** The GPU's name and driver version: a new driver invalidates the compiled pipelines kept on disk. */
    public static String gpuIdentity() {
        return gpuName + " / " + gpuDriverVersion;
    }

    public static boolean isNvidiaGpu() {
        return gpuVendorId == 0x10DE;
    }

    public static boolean isIntelGpu() {
        return gpuVendorId == 0x8086;
    }

    public static boolean isActive() {
        return active;
    }

    /** Why the ray tracer is not running, so the warning names the real cause rather than always the graphics card. */
    public enum Failure {
        /** No Vulkan device was ever made: the game is on OpenGL. */
        NOT_VULKAN,
        /** The Vulkan device cannot ray trace (an old card, or a software driver). */
        NO_RAY_TRACING,
        /** The card can ray trace but the renderer did not start (out of video memory, another instance, ...). */
        INIT_FAILED,
        /** No build of the native renderer exists for this operating system or CPU (macOS, Windows on ARM...). */
        UNSUPPORTED_PLATFORM,
        /** The native renderer exists for this platform but its library did not load (a missing runtime...). */
        NATIVE_LOAD_FAILED,
        /** Sodium is installed, and the native renderer was left out for it (RadianteClient.ensureNativeLoaded). */
        SODIUM,
        /** A phone's graphics driver ended the game twice while it compiled one of the shaders (CompileCrashes). */
        COMPILER_CRASHED
    }

    private static com.g2806.radiante.client.CompileCrashes compileCrashes;

    /** The shader the driver ends the game over, for the screen that says so. */
    public static String crashedShader() {
        return compileCrashes == null ? "" : compileCrashes.shader();
    }

    /** Ray tracing is tried again at the next start. */
    public static void tryCompilingAgain() {
        try {
            if (compileCrashes != null) {
                compileCrashes.forget();
            }
        } catch (java.io.IOException e) {
            LOGGER.warn("Ray tracing could not be set to be tried again", e);
        }
    }

    /** Whether the driver ended the game over the shaders at the last starts, on a phone. */
    private static boolean driverEndsTheGame() {
        compileCrashes = new com.g2806.radiante.client.CompileCrashes(RadianteClient.radianceDir,
            gpuName + " " + gpuDriverVersion + " " + RadianteClient.nativeBuild());
        try {
            return compileCrashes.leaveOff();
        } catch (java.io.IOException e) {
            LOGGER.warn("What the last start ended over could not be read", e);
            return false;
        }
    }

    private static Failure failure = Failure.NOT_VULKAN;
    private static boolean phone;

    /**
     * Whether this is a phone, or a PC made to pass for one (RADIANTE_AS_PHONE): about heat, memory, the upscaler and
     * where the settings start.
     */
    public static boolean isPhone() {
        return phone;
    }

    public static Failure failure() {
        Failure nativeFailure = RadianteClient.nativeFailure();
        return nativeFailure != null ? nativeFailure : failure;
    }

    /**
     * A Vulkan device was turned away for having no hardware ray tracing (VulkanBackendMixin). Called on the
     * Minecraft versions that fall back to no other device then: without this the game would end up on OpenGL told
     * it was never on Vulkan.
     */
    public static void noteDeviceWithoutRayTracing() {
        if (!active) {
            failure = Failure.NO_RAY_TRACING;
        }
    }

    private static boolean tracingLevel;

    /**
     * Set while vanilla's level render runs only for other mods' hooks on it; what it would draw is skipped (see
     * GameRendererMixin and LevelRendererSkipMixin).
     */
    public static boolean isTracingLevel() {
        return tracingLevel;
    }

    public static void setTracingLevel(boolean tracing) {
        tracingLevel = tracing;
        if (tracing) {
            frameTraced = false;
            overlayFrame = false;
        } else {
            overlayFrame = false;
        }
    }

    /** The frame was traced from inside Minecraft's level render (prepareFrame); see GameRendererMixin. */
    private static boolean frameTraced;
    /** Minecraft's level render is going on over the traced picture, for other mods' overlays. */
    private static boolean overlayFrame;
    /** Command buffers recorded by prepareFrame, waiting for submitFrame. */
    private static int pendingCommandBuffers;

    /**
     * Whether Minecraft's level render runs over the traced world so that what other mods draw into the world shows
     * (LevelRendererSkipMixin).
     */
    public static boolean usesOverlayPass() {
        return Options.modOverlays && isRayTracingEnabled();
    }

    /** True from prepareFrame to the end of Minecraft's level render, while that render is an overlay pass. */
    public static boolean isOverlayFrame() {
        return overlayFrame;
    }

    /** True while Minecraft's sky renderer runs over the traced world, and not to have its picture taken (SkyCapture). */
    public static boolean isSkyOverTrace() {
        return overlayFrame && !SkyCapture.isDrawing();
    }

    /** Whether this frame was already traced; asked once, after Minecraft's level render. */
    public static boolean wasFrameTraced() {
        return frameTraced;
    }

    /**
     * True when the ray tracer both works here and the player has it switched on, no Iris shader pack is in use
     * (IrisCompat: the two drew over each other) and its pipeline is not being built at length on a worker thread
     * (PipelineCompile: Minecraft draws the world meanwhile).
     */
    public static boolean isRayTracingEnabled() {
        return active && Options.rayTracingEnabled
            && !com.g2806.radiante.client.compat.iris.IrisCompat.packInUse()
            && !com.g2806.radiante.client.gui.PipelineCompile.handsWorldToVanilla();
    }

    public static void lockQueue() {
        if (active) {
            RendererProxy.lockQueue();
        }
    }

    public static void unlockQueue() {
        if (active) {
            RendererProxy.unlockQueue();
        }
    }

    private static long startNs;

    /** Logs how long the start took since the last step, with RADIANTE_START_TIMES set (as the native StartTimer). */
    private static void startStep(String what) {
        long now = System.nanoTime();
        if (System.getenv("RADIANTE_START_TIMES") != null) {
            LOGGER.info("[Start] {}: {} ms", what, (now - startNs) / 1_000_000L);
        }
        startNs = now;
    }

    public static void onDeviceCreated(VulkanDevice device) {
        // Without the native renderer the device stays Minecraft's alone; the failure is RadianteClient's.
        if (!RadianteClient.isNativeAvailable()) {
            return;
        }
        startNs = System.nanoTime();
        vkDevice = device.vkDevice();
        try (org.lwjgl.system.MemoryStack stack = org.lwjgl.system.MemoryStack.stackPush()) {
            org.lwjgl.vulkan.VkPhysicalDeviceProperties properties = org.lwjgl.vulkan.VkPhysicalDeviceProperties.calloc(stack);
            org.lwjgl.vulkan.VK10.vkGetPhysicalDeviceProperties(vkDevice.getPhysicalDevice(), properties);
            gpuVendorId = properties.vendorID();
            gpuName = properties.deviceNameString();
            gpuDriverVersion = properties.driverVersion();
        }

        long instance = device.instance().vkInstance().address();
        long physicalDevice = vkDevice.getPhysicalDevice().address();
        long mainQueue = device.graphicsQueue().vkQueue().address();
        int mainQueueFamily = device.graphicsQueue().queueFamilyIndex();
        long secondaryQueue = device.computeQueue().vkQueue().address();
        int secondaryQueueFamily = device.computeQueue().queueFamilyIndex();

        // Minecraft falls back to any device when none passes the ray tracing check (a software driver such as
        // llvmpipe, when the GPU driver is not reachable, e.g. a Flatpak launcher without the NVIDIA runtime). The
        // renderer would draw nothing there; Minecraft's own rendering stays on instead.
        boolean rayQueries = com.g2806.radiante.client.AndroidSupport.allowsDevice(physicalDevice)
            && RendererProxy.tracingSupport(physicalDevice) == 1
            && RendererProxy.deviceServesRenderer(vkDevice.address());
        if (rayQueries) {
            LOGGER.warn("Radiante: {} traces with ray queries only, which is experimental", gpuName);
            if (driverEndsTheGame()) {
                LOGGER.error("Radiante: the graphics driver of this device closed the game at the last starts while it compiled "
                    + "{}; Minecraft draws the world until the driver or Radiante is updated, or ray tracing is asked for again",
                    crashedShader());
                failure = Failure.COMPILER_CRASHED;
                return;
            }
            if (!crashedShader().isEmpty()) {
                LOGGER.warn("Radiante: the last start ended while the graphics driver compiled {}; trying once more",
                    crashedShader());
            }
        } else if (com.g2806.radiante.client.AndroidSupport.isAndroid()) {
            LOGGER.error("Radiante: {} cannot trace (support {}, device with the renderer's additions: {}); Minecraft "
                + "draws the world", gpuName, RendererProxy.tracingSupport(physicalDevice),
                RendererProxy.deviceServesRenderer(vkDevice.address()));
            failure = Failure.NO_RAY_TRACING;
            return;
        }
        if (!rayQueries && !RendererProxy.isRayTracingCapable(physicalDevice)) {
            LOGGER.error("Radiante: the Vulkan device has no hardware ray tracing; ray tracing stays off. On "
                + "Linux this usually means the GPU driver is not visible to the game (Flatpak launchers need the "
                + "matching org.freedesktop.Platform.GL.nvidia runtime).");
            failure = Failure.NO_RAY_TRACING;
            return;
        }

        // The native renderer compiles shaders recursively, so give the initialisation a large stack.
        boolean[] ok = new boolean[1];
        Thread initThread = new Thread(null, () -> {
            ok[0] = RendererProxy.initRenderer(instance, physicalDevice, vkDevice.address(), mainQueue,
                mainQueueFamily, secondaryQueue, secondaryQueueFamily, 854, 480);
            if (ok[0]) {
                Pipeline.collectNativeModules();
            }
        }, "Radiante Init", 512L * 1024L * 1024L);
        initThread.start();
        try {
            initThread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }

        if (!ok[0]) {
            LOGGER.error("Radiante native renderer failed to initialise; ray tracing stays off");
            failure = Failure.INIT_FAILED;
            return;
        }

        startStep("native renderer and its modules");
        active = true;
        phone = rayQueries;
        GpuCrashGuard.start(com.g2806.radiante.client.RadianteClient.radianceDir);
        // Safe mode generates no frames either; the option itself is left as saved.
        FrameGeneration.setGeneratedFrames(Options.frameGeneration && !GpuCrashGuard.safeMode()
            ? Options.generatedFrames : 0);
        FrameGeneration.applyReflex();
        reserveFallbackTexture();
        // This runs inside the constructor of Minecraft's Vulkan device: anything thrown here ends the game before
        // its first frame. A stored pipeline that cannot be applied is a settings problem, not a reason for that, so
        // the default pipeline takes its place (build() below deals with its own failures the same way).
        startStep("frame generation, fallback texture");
        try {
            Pipeline.migrateStoredDefaults();
            Pipeline.loadPipeline();
        } catch (RuntimeException e) {
            LOGGER.error("Radiante: the stored pipeline settings could not be applied; using the default pipeline", e);
            try {
                Pipeline.assembleDefault();
            } catch (RuntimeException second) {
                LOGGER.error("Radiante: the default pipeline could not be assembled either", second);
            }
        }
        startStep("stored pipeline");
        PipelineBuild.build();
        startStep("pipeline handed to the renderer");
        LOGGER.info("Radiante renderer initialised on {} with the {} pipeline", gpuName,
            Pipeline.INSTANCE.getActivePresetName());
    }

    /**
     * Texture id 0 is what geometry without a texture points at, so it gets a 1x1 white pixel.
     */
    private static void reserveFallbackTexture() {
        int id = TextureProxy.generateTextureId();
        TextureProxy.prepareImage(id, 1, 1, 1, VersionCompat.vkFormatRgba8());
        ByteBuffer white = MemoryUtil.memAlloc(4);
        white.put(0, (byte) 0xFF).put(1, (byte) 0xFF).put(2, (byte) 0xFF).put(3, (byte) 0xFF);
        TextureProxy.queueUpload(MemoryUtil.memAddress(white), 4, 1, id, 0, 0, 0, 0, 1, 1, 0);
        RendererProxy.flushTextureUploads();
        MemoryUtil.memFree(white);
    }

    /**
     * Closes the renderer with the game's device. False when a pipeline build is still running on its worker thread
     * (PipelineCompile) a few seconds on: it cannot be stopped inside the driver, so neither the renderer nor the device
     * may be destroyed under it, and both are left to the end of the process.
     */
    public static boolean close() {
        if (active && !com.g2806.radiante.client.gui.PipelineCompile.awaitEnd(CLOSE_WAIT_MS)) {
            active = false;
            // Not a crash: the next start must not take it for one (GPU safe mode).
            GpuCrashGuard.onCleanClose();
            LOGGER.warn("Radiante: closing while the pipeline is still being compiled; the device is left to the end "
                + "of the process");
            return false;
        }
        if (active) {
            active = false;
            GpuCrashGuard.onCleanClose();
            com.g2806.radiante.client.compat.distanthorizons.DistantHorizonsCompat.shutdown();
            ChunkManager.shutdown();
            RendererProxy.close();
        }
        return true;
    }

    /** How long closing waits for a running pipeline build. */
    private static final long CLOSE_WAIT_MS = 3000L;

    /** Frames of the world this renderer has drawn since the level was opened. See {@link #levelFrames()}. */
    private static final java.util.concurrent.atomic.AtomicInteger LEVEL_FRAMES =
        new java.util.concurrent.atomic.AtomicInteger();

    /** How many frames of the world have been traced since the level loaded; zero while none has. */
    public static int levelFrames() {
        return LEVEL_FRAMES.get();
    }

    /** Called when a level is opened or left, so the count means "of this level". */
    public static void resetLevelFrames() {
        LEVEL_FRAMES.set(0);
    }

    /** Traces the frame and puts it in Minecraft's target, in one go: the path without an overlay pass. */
    public static void renderLevel(GameRenderer gameRenderer, LevelRenderState levelRenderState) {
        if (record(gameRenderer, levelRenderState, false)) {
            submitFrame();
        }
    }

    /**
     * The first half of a frame with an overlay pass: everything up to the recorded command buffers, the traced
     * depth for Minecraft's depth texture among them. Called at the head of Minecraft's level render, which then
     * goes on as the overlay pass; submitFrame runs from inside it. False when there was nothing to trace.
     */
    public static boolean prepareFrame(GameRenderer gameRenderer, LevelRenderState levelRenderState) {
        frameTraced = true;
        overlayFrame = record(gameRenderer, levelRenderState, true);
        return overlayFrame;
    }

    /** The second half: hands the recorded command buffers to Minecraft's encoder. */
    public static void submitFrame() {
        int count = pendingCommandBuffers;
        pendingCommandBuffers = 0;
        if (count <= 0) {
            return;
        }
        VulkanCommandEncoder encoder = (VulkanCommandEncoder) ((FrontendCommandEncoder) RenderSystem.getDevice()
            .createCommandEncoder()).backend();
        for (int i = 0; i < count; i++) {
            encoder.execute(new VkCommandBuffer(commandBufferHandles[i], vkDevice));
        }

        VulkanCommandEncoderAccessor accessor = (VulkanCommandEncoderAccessor) encoder;
        RendererProxy.markSubmitted(accessor.radiante$getSubmitSemaphore(), accessor.radiante$getCurrentSubmitIndex());
        DevProfiler.mark(6);
        DevProfiler.endFrame();
    }

    private static Vector4f heldLightPosition(Minecraft minecraft, CameraRenderState cameraState,
        net.minecraft.world.InteractionHand hand) {
        return Options.heldItemLight ? HeldLight.position(minecraft, cameraState.pos,
            minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false), hand) : new Vector4f(0.0f);
    }

    private static Vector4f heldLightColor(Minecraft minecraft, net.minecraft.world.InteractionHand hand) {
        return Options.heldItemLight ? HeldLight.color(minecraft, hand) : new Vector4f(0.0f);
    }

    private static net.minecraft.world.phys.Vec3 lastCameraPos = net.minecraft.world.phys.Vec3.ZERO;

    /** Where the camera of the view traced last stood. */
    public static net.minecraft.world.phys.Vec3 lastCameraPos() {
        return lastCameraPos;
    }

    /** The size the eyes were last traced at in VR; see record. */
    private static int eyeTraceWidth;
    private static int eyeTraceHeight;
    // The size the world pipeline rendered to last, and the window's: they differ with a lower output resolution.
    private static volatile int outputWidth;
    private static volatile int outputHeight;
    private static volatile int windowWidth;
    private static volatile int windowHeight;

    /**
     * The world pipeline's output size and the window's of the last traced frame, as {output width, output height,
     * window width, window height}; all zero before the first.
     */
    public static int[] lastOutputSize() {
        return new int[] {outputWidth, outputHeight, windowWidth, windowHeight};
    }

    private static boolean record(GameRenderer gameRenderer, LevelRenderState levelRenderState, boolean withDepth) {
        Minecraft minecraft = Minecraft.getInstance();
        // First, whatever this frame does: a frame left untraced (the pipeline still building, see below) lost the
        // chunks loaded in it, and handed to Minecraft the world's loading screen waited out its whole timeout for
        // the section under the player, which Minecraft's graph never learnt was there.
        keepOcclusionGraphFed(minecraft, levelRenderState);
        CameraRenderState cameraState = levelRenderState.cameraRenderState;
        RenderTarget mainTarget = gameRenderer.mainRenderTarget();
        GpuTexture colorTexture = mainTarget.getColorTexture();
        if (colorTexture == null) {
            return false;
        }

        boolean photo = com.g2806.radiante.client.photo.PhotoMode.isActive();
        // A frame that would build the pipeline builds it on a worker instead; nothing of the frame reaches the native
        // side before, as all of it waits for the renderer's lock that build holds. VR and Photo Mode build in the
        // frame, as they cannot go without tracing.
        if (!com.g2806.radiante.client.gui.PipelineCompile.beforeTrace(minecraft,
            !photo && !com.g2806.radiante.client.compat.vivecraft.VivecraftCompat.isVrActive())) {
            return false;
        }
        GpuCrashGuard.onWorldFrame(LEVEL_FRAMES.incrementAndGet());
        AutomaticResolution.beforeFrame();
        DevProfiler.begin();
        Vec3 savedPos = cameraState.pos;
        net.minecraft.core.BlockPos savedBlockPos = cameraState.blockPos;
        Matrix4f savedViewRot = photo ? new Matrix4f(cameraState.viewRotationMatrix) : null;
        Matrix4f savedProj = photo ? new Matrix4f(cameraState.projectionMatrix) : null;
        if (photo) {
            boolean allowKeys = minecraft.gui.screen() instanceof com.g2806.radiante.client.gui.PhotoModeScreen ps
                && ps.allowsKeyboardMove();
            com.g2806.radiante.client.photo.PhotoMode.stepFrame(minecraft, cameraState, allowKeys);
            cameraState.pos = com.g2806.radiante.client.photo.PhotoMode.cameraPos();
            cameraState.blockPos = net.minecraft.core.BlockPos.containing(cameraState.pos);
            cameraState.viewRotationMatrix.set(com.g2806.radiante.client.photo.PhotoMode.viewRotationMatrix());
            cameraState.projectionMatrix.set(com.g2806.radiante.client.photo.PhotoMode.projectionMatrix(
                savedProj, mainTarget.width, mainTarget.height));
        }
        try {
            PlayerProxy.setCameraPos(cameraState.pos.x(), cameraState.pos.y(), cameraState.pos.z());
            lastCameraPos = cameraState.pos;
            RendererProxy.shouldRenderWorld(true);

            updateUniforms(minecraft, gameRenderer, levelRenderState);
            DevProfiler.mark(0);
            EntityPbr.update(minecraft);
            BufferProxy.updateMapping();
            DevProfiler.mark(1);

            if (minecraft.level != null && minecraft.levelExtractor != null) {
                SectionTrackerHolder.update(minecraft, cameraState.pos);
            }
            com.g2806.radiante.client.compat.distanthorizons.DistantHorizonsCompat.update(minecraft, cameraState.pos);
            DevProfiler.mark(2);

            DevProfiler.mark(3);

            BedrockPointLights.reloadPackLightsIfNeeded(minecraft);
            TracedTextureDetail.reloadIfChanged(minecraft);
            EmissionTiles.registerIfNeeded(minecraft);
            BiomeAmbiance.reloadPackFogIfNeeded(minecraft);
            ChunkManager.applyImportantUploads();
            EntityManager.render(minecraft, levelRenderState);
            DevProfiler.mark(4);

            // Vanilla's "loading terrain" screen waits for the section under the player to be compiled.
            Runnable compiledCallback = levelRenderState.playerCompiledSectionCallback;
            if (compiledCallback != null && ChunkManager.isSectionReady(cameraState.blockPos)) {
                compiledCallback.run();
            }

            GpuTexture depthTexture = withDepth ? mainTarget.getDepthTexture() : null;
            if (depthTexture instanceof VulkanGpuTexture vulkanDepth) {
                // How Minecraft's projection turns a view space z into clip z and w; the native side makes the depth
                // Minecraft's passes compare against from the traced distance with it.
                Matrix4f projection = cameraState.projectionMatrix;
                RendererProxy.setOverlayDepthTarget(vulkanDepth.vkImage(), VulkanConst.toVk(depthTexture.getFormat()),
                    projection.m22(), projection.m32(), projection.m23(), projection.m33());
            }

            long image = ((VulkanGpuTexture) colorTexture).vkImage();
            int format = VulkanConst.toVk(colorTexture.getFormat());
            // Vivecraft's extra views (handheld camera, telescopes, mirror) come between the eyes at sizes of their own;
            // they are traced at the eyes' size and scaled, so the pipeline is not rebuilt each time they alternate.
            int traceWidth = mainTarget.width;
            int traceHeight = mainTarget.height;
            boolean vr = com.g2806.radiante.client.compat.vivecraft.VivecraftCompat.isVrActive();
            if (!vr && !photo) {
                // A lower output resolution: the whole world pipeline runs at that size, and the native side upscales
                // its picture into the window's target (FSR 1). Not in VR, where the eyes' targets are sized by the
                // headset and the extra views already take the trace size from them, and not in Photo Mode.
                int[] output = OutputResolution.now(traceWidth, traceHeight);
                traceWidth = output[0];
                traceHeight = output[1];
            }
            outputWidth = traceWidth;
            outputHeight = traceHeight;
            windowWidth = mainTarget.width;
            windowHeight = mainTarget.height;
            if (vr) {
                if (com.g2806.radiante.client.compat.vivecraft.VivecraftCompat.isEyePass() || eyeTraceWidth <= 0) {
                    eyeTraceWidth = traceWidth;
                    eyeTraceHeight = traceHeight;
                } else {
                    traceWidth = eyeTraceWidth;
                    traceHeight = eyeTraceHeight;
                }
            }
            com.g2806.radiante.client.hdr.HdrDisplay.syncTarget();
            int count = RendererProxy.renderFrame(image, mainTarget.width, mainTarget.height, traceWidth, traceHeight,
                format, commandBufferHandles);
            DevProfiler.mark(5);
            if (count <= 0) {
                DevProfiler.endFrame();
                return false;
            }
            pendingCommandBuffers = count;
            return true;
        } finally {
            if (photo) {
                cameraState.pos = savedPos;
                cameraState.blockPos = savedBlockPos;
                cameraState.viewRotationMatrix.set(savedViewRot);
                cameraState.projectionMatrix.set(savedProj);
            }
        }
    }

    private static void updateUniforms(Minecraft minecraft, GameRenderer gameRenderer,
        LevelRenderState levelRenderState) {
        CameraRenderState cameraState = levelRenderState.cameraRenderState;
        FogData fog = cameraState.fogData;

        boolean photo = com.g2806.radiante.client.photo.PhotoMode.isActive();
        Matrix4f view = toRendererView(cameraState.viewRotationMatrix);
        // Primary rays are generated from the effected view, which is the matrix meant to carry camera effects.
        Matrix4f effectedView = photo ? new Matrix4f(view)
            : toRendererView(cameraShake(minecraft, cameraState).mul(cameraState.viewRotationMatrix));
        Matrix4f tilt = photo ? null : CameraRoll.turn(fog, levelRenderState.worldPartialTicks);
        if (tilt != null) {
            // In front of the shake, as the packs that do it in their shaders have it: projection, tilt, shake, view.
            effectedView = toRendererView(tilt.mul(cameraShake(minecraft, cameraState)).mul(cameraState.viewRotationMatrix));
        }
        Matrix4f projection = new Matrix4f(cameraState.projectionMatrix);
        if (!photo) {
            applyScreenWarp(minecraft, levelRenderState, projection);
        }

        int dimensionSky = skyTypeOf(levelRenderState.skyRenderState.skybox);
        // Far terrain from Distant Horizons lies past the render distance; haze meant to end there would hide it.
        float farReach = com.g2806.radiante.client.compat.distanthorizons.DistantHorizonsCompat.reach();
        PackSky.Frame packSky = PackSky.frame(minecraft, levelRenderState,
            Math.max(farReach, fog.renderDistanceEnd), dayFraction(levelRenderState) * 1200.0f);
        int skyType = packSky != null ? PackSky.SKY_TYPE : dimensionSky;
        // Environmental fog only applies inside water, lava or powder snow; elsewhere it is the
        // render distance haze that matters.
        // Blindness and Darkness close in through the same fog, pulsing with the effect.
        boolean environmental = cameraState.fogType == FogType.WATER || cameraState.fogType == FogType.LAVA
            || cameraState.fogType == FogType.POWDER_SNOW || cameraState.entityRenderState.doesMobEffectBlockSky;
        float fogStart = environmental ? fog.environmentalStart : fog.renderDistanceStart;
        float fogEnd = environmental ? fog.environmentalEnd : fog.renderDistanceEnd;
        if (!environmental && fogEnd > 0.0f && farReach > fogEnd) {
            fogStart *= farReach / fogEnd;
            fogEnd = farReach;
        }
        if (packSky != null && !environmental) {
            // Under a sky a pack draws, the fog is the one the environment attributes ask for;
            // the world's edge has one of its own (packSkyFog).
            fogStart = fog.environmentalStart;
            fogEnd = fog.environmentalEnd;
        }

        float currentDayFraction = dayFraction(levelRenderState);
        float currentWindTime = windTime(levelRenderState);
        if (photo) {
            currentDayFraction = com.g2806.radiante.client.photo.PhotoMode.frozenDayFraction(currentDayFraction);
            currentWindTime = com.g2806.radiante.client.photo.PhotoMode.frozenWindTime(currentWindTime);
        }

        BufferProxy.updateWorldUniform(new BufferProxy.WorldUniform(view, effectedView, projection,
            glintTextureMatrix(minecraft), currentDayFraction,
            TextureTracker.idOf(gameRenderer.overlayTexture().getTextureView().texture()),
            cameraState.isFirstPerson, EntityHands.handsDrawn(minecraft, levelRenderState),
            fogStart, fogEnd, new Vector4f(fog.color), skyType,
            TextureTracker.idOf(AbstractEndPortalRenderer.END_SKY_LOCATION),
            TextureTracker.idOf(AbstractEndPortalRenderer.END_PORTAL_LOCATION),
            TextureTracker.idOf(gameRenderer.levelLightmap().texture()), handFovScale(cameraState, projection),
            levelRenderState.entityRenderStates.stream().anyMatch(net.minecraft.client.renderer.entity.state.EntityRenderState::appearsGlowing),
            Options.blockLightSampling && Options.collectChunkEmission,
            heldLightPosition(minecraft, cameraState, net.minecraft.world.InteractionHand.MAIN_HAND),
            heldLightColor(minecraft, net.minecraft.world.InteractionHand.MAIN_HAND),
            heldLightPosition(minecraft, cameraState, net.minecraft.world.InteractionHand.OFF_HAND),
            heldLightColor(minecraft, net.minecraft.world.InteractionHand.OFF_HAND),
            Options.dayBrightness / 100.0f, Options.nightBrightness / 100.0f,
            Options.emissionBrightness / 100.0f,
            photo ? 0.0f : EntityWeather.rainFallPerFrame(levelRenderState), farReach, Options.heldLightBrightness / 100.0f,
            currentWindTime, com.g2806.radiante.client.pipeline.PipelineSettings.windStrength(),
            windWeather(minecraft, levelRenderState.worldPartialTicks)));

        SkyRenderState sky = levelRenderState.skyRenderState;
        Vector4f mobEffect = fogControls(minecraft,
            gameRenderer.gameRenderState().lightmapRenderState.darknessEffectScale);
        Vector3f skyColor = sky.skyColor == null ? new Vector3f(0.5f, 0.6f, 1.0f) : new Vector3f(sky.skyColor);
        Vector4f horizonColor = sky.sunriseAndSunsetColor == null
            ? new Vector4f(0.0f)
            : new Vector4f(sky.sunriseAndSunsetColor);
        float sunAngle = photo
            ? com.g2806.radiante.client.photo.PhotoMode.frozenSunAngle(sky.sunAngle)
            : sky.sunAngle;
        Matrix4f celestial = com.g2806.radiante.api.RadianteApi.celestialTransform(sunAngle);
        Vector3f sunDirection = celestial.transformDirection(new Vector3f(0.0f, 1.0f, 0.0f)).normalize();
        // The moon on a path of its own when the player gave it one, at the hour opposite the sun's. Following the
        // sun it is exactly the sun's direction turned round, as the shaders took it before it had a path.
        Matrix4f moonPath = com.g2806.radiante.api.RadianteApi.moonTransform(sunAngle);
        Vector3f moonDirection = moonPath.transformDirection(new Vector3f(0.0f, -1.0f, 0.0f)).normalize();
        Vector3f moonAxis = moonPath.transformDirection(new Vector3f(1.0f, 0.0f, 0.0f)).normalize();
        if (skyType == 2) {
            // The End has no sun: its flash takes the sun's place, its direction as vanilla draws it (SkyRenderer:
            // turned about y by 180 - yAngle, then about x by -90 - xAngle), scaled by its intensity, zero between
            // flashes. Off with the "Hide Lightning Flashes" accessibility option, as vanilla's lighting of it is.
            float flash = minecraft.options.hideLightningFlash().get() ? 0.0f : sky.endFlashIntensity;
            sunDirection = new Matrix4f()
                .rotateY((float) Math.toRadians(180.0f - sky.endFlashYAngle))
                .rotateX((float) Math.toRadians(-90.0f - sky.endFlashXAngle))
                .transformDirection(new Vector3f(0.0f, 1.0f, 0.0f)).normalize().mul(Math.max(flash, 0.0f));
            // No moon either: what stands for it is the side of the sky opposite the flash, as it always was.
            moonDirection = new Vector3f(sunDirection).negate();
        }
        if (packSky != null) {
            // Neither the sun nor the moon: whatever asks for the one or the other finds the light the pack named.
            sunDirection = packSky.direction();
            moonDirection = new Vector3f(sunDirection);
        }
        // Vanilla's sun and moon quads lie along the transform's local x and z, so their edges stay lined up with
        // the path; x is the axis the sky turns around.
        Vector3f celestialAxis = celestial.transformDirection(new Vector3f(1.0f, 0.0f, 0.0f)).normalize();
        double sunSprite = Math.toRadians(Options.sunSpriteRotation);
        double moonSprite = Math.toRadians(Options.moonSpriteRotation);
        Vector4f spriteRotation = new Vector4f((float) Math.cos(sunSprite), (float) Math.sin(sunSprite),
            (float) Math.cos(moonSprite), (float) Math.sin(moonSprite));


        BiomeClimate.update(minecraft, cameraState.pos);
        WaterBody.update(minecraft, cameraState.pos);
        PackPlayer.update(minecraft);

        TextureAtlas celestials = minecraft.getAtlasManager().getAtlasOrThrow(AtlasIds.CELESTIALS);
        int celestialsId = TextureTracker.idOf(VersionCompat.gpuTexture(celestials));
        Vector4f rainWetness = LightningFlash.apply(
            RainExposure.update(minecraft, cameraState.pos.x(), cameraState.pos.z()), minecraft, cameraState.pos);
        // The steps of the players and mobs this frame, which the puddles and the snow both answer (Footsteps).
        Footsteps.update(minecraft, cameraState.pos, levelRenderState.gameTime, levelRenderState.worldPartialTicks);
        float[] waterRipples = WaterRipples.update(minecraft, cameraState.pos, rainWetness.x(),
            levelRenderState.gameTime, levelRenderState.worldPartialTicks);
        // The footprints in snow follow the ripples in the sky uniform (SnowPrints).
        float[] snowPrints = SnowPrints.update(minecraft, cameraState.pos, levelRenderState.gameTime,
            levelRenderState.worldPartialTicks);
        float[] ripplesAndPrints = java.util.Arrays.copyOf(waterRipples, waterRipples.length + snowPrints.length);
        System.arraycopy(snowPrints, 0, ripplesAndPrints, waterRipples.length, snowPrints.length);
        waterRipples = ripplesAndPrints;
        // The sky a pack draws and the hot air end the sky uniform.
        int ripples = waterRipples.length;
        waterRipples = java.util.Arrays.copyOf(waterRipples, ripples + PackSky.VALUES + 4);
        if (packSky != null) {
            System.arraycopy(packSky.values(), 0, waterRipples, ripples, PackSky.VALUES);
        }
        Vector4f hotAir = HotAir.update(minecraft, cameraState.pos);
        for (int i = 0; i < 4; i++) {
            waterRipples[ripples + PackSky.VALUES + i] = hotAir.get(i);
        }
        // The ripples' control vec4 carries the camera's vanilla water colour in yzw (water_medium.glsl).
        Vector3f waterTint = BiomeAmbiance.waterTint();
        waterRipples[1] = waterTint.x;
        waterRipples[2] = waterTint.y;
        waterRipples[3] = waterTint.z;

        BufferProxy.updateSkyUniform(new BufferProxy.SkyUniform(skyColor, horizonColor, sunDirection, skyType,
            Mth.sin(sunAngle) >= 0.0f && horizonColor.w() > 0.0f, VersionCompat.drawsDarkDisc(sky),
            mobEffect.x() > 0.0f, submersionTypeOf(cameraState.fogType),
            sky.moonPhase.ordinal(), packSky != null ? 0.0f : 1.0f - sky.rainBrightness, celestialsId, celestialsId,
            spriteRect(celestials, SUN_SPRITE),
            spriteRect(celestials, moonSprite(sky.moonPhase)),
            packSky != null ? withoutHaze(BiomeAmbiance.update(minecraft, cameraState.pos, dimensionSky,
                1.0f - sky.rainBrightness, fog.color))
                : BiomeAmbiance.update(minecraft, cameraState.pos, skyType, 1.0f - sky.rainBrightness, fog.color),
            gameRenderer.gameRenderState().lightmapRenderState.nightVisionEffectIntensity,
            new Vector4f(celestialAxis, Options.vanillaCelestialOrientation ? 1.0f : 0.0f),
            BiomeAmbiance.chroma(), BiomeAmbiance.heights(), BiomeAmbiance.waterExtinction(),
            BiomeAmbiance.waterAlbedo(), mobEffect,
            rainWetness,
            BiomeAmbiance.waterFog(), new Vector4f(moonDirection, 0.0f), new Vector4f(moonAxis, 0.0f),
            spriteRotation, BiomeClimate.climate(),
            BiomeClimate.thunder(minecraft, levelRenderState.worldPartialTicks), BiomeClimate.biomeId(),
            BiomeClimate.previousBiomeId(), BiomeClimate.idBlend(),
            PackWeather.update(minecraft, levelRenderState.worldPartialTicks)
                .setComponent(2, WaterBody.depth()).setComponent(3, WaterBody.width()),
            PackPlayer.state(), PackPlayer.motion(), waterRipples));
    }

    /**
     * Blindness and Darkness the way vanilla fades them (BlindnessFogEnvironment, DarknessFogEnvironment): Darkness
     * by its blend factor, which eases in and out; Blindness over its last second. x is the stronger of the two,
     * y Darkness's lightmap pulse, which peaks at 0.45 in vanilla and is scaled here to 0 to 1.
     */
    private static Vector4f fogControls(Minecraft minecraft, float darknessEffectScale) {
        net.minecraft.client.player.LocalPlayer player = minecraft.player;
        if (player == null) {
            return new Vector4f(0.0f, 0.0f, com.g2806.radiante.client.option.Options.volumetricFogStrength / 100.0f,
                0.0f);
        }
        float darkness = player.getEffectBlendFactor(net.minecraft.world.effect.MobEffects.DARKNESS,
            minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));
        float blindness = 0.0f;
        net.minecraft.world.effect.MobEffectInstance blind =
            player.getEffect(net.minecraft.world.effect.MobEffects.BLINDNESS);
        if (blind != null) {
            blindness = blind.isInfiniteDuration() ? 1.0f : Math.min(1.0f, blind.getDuration() / 20.0f);
        }
        return new Vector4f(Math.max(darkness, blindness), Math.clamp(darknessEffectScale / 0.45f, 0.0f, 1.0f),
            com.g2806.radiante.client.option.Options.volumetricFogStrength / 100.0f,
            BiomeAmbiance.starClarity((float) player.getEyeY()));
    }

    /** How far the custom sun path leans south of vanilla's overhead arc. */
    private static final Identifier SUN_SPRITE =Identifier.withDefaultNamespace("sun");

    /** The eight phases are separate sprites named after the phase, not tiles of a fixed grid. */
    private static Identifier moonSprite(MoonPhase phase) {
        return Identifier.withDefaultNamespace("moon/" + phase.getSerializedName());
    }

    /**
     * Where a sprite sits in its atlas, as (u0, v0, u1, v1). A missing sprite collapses to a zero rectangle, which
     * samples one texel rather than stretching some unrelated neighbour across the whole sky.
     */
    private static Vector4f spriteRect(TextureAtlas atlas, Identifier sprite) {
        TextureAtlasSprite found = atlas.getSprite(sprite);
        if (found == null) {
            return new Vector4f(0.0f);
        }
        return new Vector4f(found.getU0(), found.getV0(), found.getU1(), found.getV1());
    }

    /**
     * How much wider or narrower the hand's field of view is than the world's. Minecraft draws the first person
     * hand in a pass of its own with a fixed 70 degrees ({@code Camera.calculateHudFov}), so changing the FOV
     * setting opens up the world without touching the hand; a ray tracer that shoots one ray per pixel has to
     * widen the hand's ray instead. {@code projection.m11()} is {@code 1 / tan(fov / 2)}, so this is the ratio of
     * the two half angle tangents and comes out at 1 when the setting is left at 70.
     */
    private static float handFovScale(CameraRenderState cameraState, Matrix4f projection) {
        float worldTanTerm = projection.m11();
        if (!Float.isFinite(worldTanTerm) || worldTanTerm <= 0.0f || cameraState.hudFov <= 0.0f) {
            return 1.0f;
        }
        return (float) Math.tan(Math.toRadians(cameraState.hudFov) * 0.5) * worldTanTerm;
    }

    /**
     * The shaders reconstruct view rays looking down the opposite Z axis to the render pearl camera, so the traced
     * view faced backwards. Turning the view half a revolution around its up axis faces it forward again.
     */
    private static Matrix4f toRendererView(Matrix4f viewRotation) {
        return new Matrix4f().scaling(-1.0f, 1.0f, -1.0f).mul(viewRotation);
    }

    /**
     * Nausea and the nether portal's wobble, as GameRenderer bends the level projection for them: a squash along
     * a diagonal axis that turns with spinningEffectAngle. The camera state holds the projection from before it.
     */
    private static void applyScreenWarp(Minecraft minecraft, LevelRenderState levelRenderState, Matrix4f projection) {
        var player = levelRenderState.playerRenderState;
        if (player == null) {
            return;
        }
        float scale = minecraft.gameRenderer.gameRenderState().optionsRenderState.screenEffectScale;
        float intensity = Math.max(player.portalEffectIntensity, player.nauseaEffectIntensity) * scale * scale;
        if (intensity <= 0.0f) {
            return;
        }
        float squash = 5.0f / (intensity * intensity + 5.0f) - intensity * 0.04f;
        squash *= squash;
        Vector3f axis = new Vector3f(0.0f, Mth.SQRT_OF_TWO / 2.0f, Mth.SQRT_OF_TWO / 2.0f);
        float angle = player.spinningEffectAngle * Mth.DEG_TO_RAD;
        projection.rotate(angle, axis).scale(1.0f / squash, 1.0f, 1.0f).rotate(-angle, axis);
    }

    /**
     * The tilt when the player takes a hit and the sway while walking, exactly as vanilla computes them. Vanilla
     * multiplies this onto the camera transform; folding it into the projection instead skews the frustum and the
     * shake comes out far stronger than it should.
     */
    private static Matrix4f cameraShake(Minecraft minecraft, CameraRenderState cameraState) {
        CameraEntityRenderState entity = cameraState.entityRenderState;
        OptionsRenderState options = minecraft.gameRenderer.gameRenderState().optionsRenderState;
        Matrix4f shake = new Matrix4f();

        if (entity.isLiving) {
            if (entity.isDeadOrDying) {
                float duration = Math.min(entity.deathTime, 20.0f);
                shake.rotate((float) Math.toRadians(40.0f - 8000.0f / (duration + 200.0f)), 0.0f, 0.0f, 1.0f);
            }

            if (entity.hurtTime >= 0.0f && entity.hurtDuration > 0) {
                float hurt = entity.hurtTime / entity.hurtDuration;
                hurt = Mth.sin(hurt * hurt * hurt * hurt * (float) Math.PI);
                float direction = entity.hurtDir;
                float tilt = (float) (-hurt * 14.0 * options.damageTiltStrength);
                shake.rotate((float) Math.toRadians(-direction), 0.0f, 1.0f, 0.0f);
                shake.rotate((float) Math.toRadians(tilt), 0.0f, 0.0f, 1.0f);
                shake.rotate((float) Math.toRadians(direction), 0.0f, 1.0f, 0.0f);
            }
        }

        if (options.bobView && entity.isPlayer) {
            float walk = entity.backwardsInterpolatedWalkDistance;
            float bob = entity.bob;
            shake.translate(Mth.sin(walk * (float) Math.PI) * bob * 0.5f,
                -Math.abs(Mth.cos(walk * (float) Math.PI) * bob), 0.0f);
            shake.rotate((float) Math.toRadians(Mth.sin(walk * (float) Math.PI) * bob * 3.0f), 0.0f, 0.0f, 1.0f);
            shake.rotate((float) Math.toRadians(Math.abs(Mth.cos(walk * (float) Math.PI - 0.2f) * bob) * 5.0f),
                1.0f, 0.0f, 0.0f);
        }
        return shake;
    }

    /** The biome's haze left out: it is lit by the world's own sky, and a pack's comes with a fog. */
    private static Vector4f withoutHaze(Vector4f haze) {
        return new Vector4f(0.0f);
    }

    /** The shaders use the same order as vanilla: none, overworld, end; then a pack's (PackSky). */
    private static int skyTypeOf(DimensionType.Skybox skybox) {
        return skybox.ordinal();
    }

    /** The shaders use the legacy camera submersion order: lava, water, powder snow, none. */
    private static int submersionTypeOf(FogType fogType) {
        return switch (fogType) {
            case LAVA -> 0;
            case WATER -> 1;
            case POWDER_SNOW -> 2;
            default -> 3;
        };
    }

    /**
     * What the shaders mean by game time, and it is not a tick count: vanilla's GameTime uniform is how far the
     * Minecraft day has gone, from 0 to 1, wrapping every 24000 ticks. Handing over raw ticks instead runs every
     * animation that reads it - the end portal layers, the clouds, the water - some twenty four thousand times too
     * fast, and the number grows until single precision can no longer hold the fraction, which is what made the
     * portal jump about instead of drifting.
     */
    private static float dayFraction(LevelRenderState levelRenderState) {
        return ((float) (levelRenderState.gameTime % 24000L) + levelRenderState.worldPartialTicks) / 24000.0f;
    }

    /** Game ticks after which the wind's clock starts over: six hours of play, so its one jump is seldom seen. */
    private static final long WIND_TIME_WRAP_TICKS = 20L * 60L * 60L * 6L;

    /**
     * The wind's clock in seconds (WorldUBO.windTime): game time, so foliage stops with the game and a test sees the
     * same sway at the same tick. Wrapped, since a float of raw seconds loses the precision a smooth sway needs.
     */
    private static float windTime(LevelRenderState levelRenderState) {
        return ((float) (levelRenderState.gameTime % WIND_TIME_WRAP_TICKS) + levelRenderState.worldPartialTicks)
            / 20.0f;
    }

    /** How much harder the wind blows in this weather (WorldUBO.windWeather): 1 when clear, up to 2 in a storm. */
    private static float windWeather(Minecraft minecraft, float partialTicks) {
        if (minecraft.level == null) {
            return 1.0f;
        }
        return 1.0f + 0.5f * minecraft.level.getRainLevel(partialTicks)
            + 0.5f * minecraft.level.getThunderLevel(partialTicks);
    }

    /** Mirrors vanilla's armor glint texture animation, which the shaders sample the glint layer with. */
    private static Matrix4f glintTextureMatrix(Minecraft minecraft) {
        long baseMillis = com.g2806.radiante.client.photo.PhotoMode.isActive()
            ? com.g2806.radiante.client.photo.PhotoMode.frozenMillis() : net.minecraft.util.Util.getMillis();
        long millis = (long) (baseMillis * minecraft.options.glintSpeed().get() * 8.0);
        float u = (millis % 110000L) / 110000.0f;
        float v = (millis % 30000L) / 30000.0f;
        return glintMatrix.translation(-u, v, 0.0f).rotateZ((float) (Math.PI / 18)).scale(0.16f);
    }

    /**
     * Minecraft publishes which chunks were loaded and which sections turned empty as a per-frame difference, and
     * clears it again on the next extraction. Only {@code LevelRenderer.renderLevel} reads it, and that is the
     * method this renderer stands in for, so every one of those differences would be lost while ray tracing is on.
     * The occlusion graph would then believe none of those chunks ever arrived, and the moment the player switches
     * ray tracing off it would find nothing to draw - an empty world that only a rejoin repaired.
     */
    private static void keepOcclusionGraphFed(Minecraft minecraft, LevelRenderState levelRenderState) {
        LevelRenderer levelRenderer = minecraft.levelRenderer;
        if (levelRenderer == null) {
            return;
        }

        ChunkLoadingRenderState chunkLoading = levelRenderState.chunkLoadingRenderState;
        SectionOcclusionGraph graph = levelRenderer.sectionOcclusionGraph();
        if (chunkLoading.addedLoadedChunks != null && chunkLoading.removedLoadedChunks != null) {
            graph.updateLoadedChunks(chunkLoading.addedLoadedChunks, chunkLoading.removedLoadedChunks);
        }
        if (chunkLoading.addedEmptySections != null && chunkLoading.removedEmptySections != null) {
            graph.updateEmptySections(chunkLoading.addedEmptySections, chunkLoading.removedEmptySections);
        }
    }

    /** Pulls the section tracker out of the extractor and hands it to the chunk manager. */
    private static final class SectionTrackerHolder {

        static void update(Minecraft minecraft, Vec3 cameraPos) {
            net.minecraft.client.SectionUpdateTracker tracker =
                ((com.g2806.radiante.client.render.LevelExtractorAccess) minecraft.levelExtractor)
                    .radiante$sectionUpdateTracker();
            if (tracker != null) {
                ChunkManager.update(minecraft.level, tracker, SectionPos.of(cameraPos));
            }
        }
    }
    static {
        // Keep a reference so the constant folding of VK12 does not drop the LWJGL class from the module graph.
        assert VK12.VK_SUCCESS == 0;
    }
}
