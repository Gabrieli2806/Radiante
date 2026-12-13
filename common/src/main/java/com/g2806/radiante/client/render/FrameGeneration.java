package com.g2806.radiante.client.render;

import com.g2806.radiante.client.RadianteClient;
import com.g2806.radiante.client.hdr.HdrDisplay;
import com.g2806.radiante.client.option.Options;
import com.g2806.radiante.client.proxy.vulkan.FrameGenerationProxy;
import com.g2806.radiante.client.proxy.vulkan.RendererProxy;

/**
 * Frame generation runs in the renderer itself (DLSS through NGX on NVIDIA, FSR elsewhere), so it needs no
 * Streamline and no restart. NVIDIA Reflex (VK_NV_low_latency2, called on the driver) paces frames from the markers
 * below.
 */
public final class FrameGeneration {

    public static final int SIMULATION_START = 0;
    public static final int SIMULATION_END = 1;
    public static final int RENDER_SUBMIT_START = 2;
    public static final int RENDER_SUBMIT_END = 3;
    public static final int PRESENT_START = 4;
    public static final int PRESENT_END = 5;

    private static boolean active;
    /** Whether this frame's simulation and render submission were marked as begun and not yet as ended. */
    private static boolean simulationOpen;
    private static boolean renderSubmitOpen;
    /** Whether the swapchain was last configured with frame generation on; a change asks for a new one. */
    private static boolean configuredActive;
    private static boolean configuredOnce;

    private FrameGeneration() {
    }

    /**
     * True while frames are being generated. Off with HDR output, which presents its own way, and while ray tracing
     * is off: the game's own picture has none of the motion and depth frame generation works from, and turning ray
     * tracing back on with frame generation still running lost the device (Before / After's Radiante Off / On, the
     * toggle key).
     */
    public static boolean isActive() {
        return active && !HdrDisplay.isActive() && !com.g2806.radiante.client.photo.PhotoMode.isActive()
            && RadianteRenderer.isRayTracingEnabled();
    }

    /** How many frames this GPU can generate per rendered one; 0 when it cannot. */
    public static int maxGeneratedFrames() {
        try {
            return RendererProxy.maxGeneratedFrames();
        } catch (UnsatisfiedLinkError e) {
            return 0;
        }
    }

    /** "DLSS", "FSR" or null, for the settings and the debug screen. */
    public static String backendName() {
        try {
            return switch (FrameGenerationProxy.backend()) {
                case FrameGenerationProxy.BACKEND_DLSS -> "DLSS";
                case FrameGenerationProxy.BACKEND_FSR -> "FSR";
                default -> null;
            };
        } catch (UnsatisfiedLinkError e) {
            return null;
        }
    }

    /** Hands the player's choice of backend over; the frame count is clamped to what that backend allows. */
    public static void applyBackend() {
        try {
            FrameGenerationProxy.setPreference(Options.frameGenerationBackend);
        } catch (UnsatisfiedLinkError ignored) {
            // No renderer.
        }
    }

    /** Waits for the present thread to show the frames it still holds; nothing to wait for without a renderer. */
    public static void waitPresentIdle() {
        if (!com.g2806.radiante.client.RadianteClient.isNativeLoaded()) {
            return;
        }
        try {
            FrameGenerationProxy.waitPresentIdle();
        } catch (UnsatisfiedLinkError ignored) {
            // No renderer.
        }
    }

    /** DLSS frame generation's limit on this GPU (it may not be the backend in use); 0 without it. */
    public static int dlssMaxGeneratedFrames() {
        try {
            return FrameGenerationProxy.maxGeneratedFramesFor(FrameGenerationProxy.BACKEND_DLSS);
        } catch (UnsatisfiedLinkError e) {
            return 0;
        }
    }

    /** Whether both DLSS and FSR frame generation run here, so there is a choice to offer. */
    public static boolean hasBackendChoice() {
        try {
            return FrameGenerationProxy.isAvailable(FrameGenerationProxy.BACKEND_DLSS)
                && FrameGenerationProxy.isAvailable(FrameGenerationProxy.BACKEND_FSR);
        } catch (UnsatisfiedLinkError e) {
            return false;
        }
    }

    public static void setGeneratedFrames(int generatedFrames) {
        applyBackend();
        int frames = Options.frameGeneration ? Math.max(0, Math.min(generatedFrames, maxGeneratedFrames())) : 0;
        requestedFrames = frames;
        pushGeneratedFrames();
        active = frames > 0;
    }

    /**
     * Hands the renderer the frames to generate: none while HDR output runs, which presents its own way, so it does
     * not keep the world frame's images for a generation that never comes. Called again when HDR starts or stops.
     */
    public static void pushGeneratedFrames() {
        try {
            RendererProxy.setGeneratedFrames(HdrDisplay.isActive() ? 0 : requestedFrames);
        } catch (UnsatisfiedLinkError e) {
            // No renderer: nothing to tell.
        }
    }

    private static volatile int requestedFrames;

    /** Called when the swapchain is (re)built. */
    public static void noteSwapchainConfigured() {
        configuredActive = isActive();
        configuredOnce = true;
        if (configuredActive) {
            RadianteClient.LOGGER.info("Frame generation on: a present thread spreads the generated frames over one rendered frame");
        }
    }

    /** True once after frame generation was switched on or off, until the swapchain follows. */
    public static boolean needsReconfigure() {
        return configuredOnce && configuredActive != isActive();
    }

    /** Frames reaching the display each second, real plus generated; 0 while frame generation is off. */
    public static int presentedFrameRate() {
        return isActive() ? RendererProxy.presentedFrameRate() : 0;
    }

    /** How many frames are shown per rendered one, so 4 while generating three. */
    public static int multiplier() {
        return isActive() ? Math.min(Options.generatedFrames, Math.max(1, maxGeneratedFrames())) + 1 : 1;
    }

    // A client frame (Minecraft.runTick) is ticks and the level's update, then the render, the submission and the
    // present, then the frame limiter. Reflex wants each phase marked in that order: the simulation ends where the
    // render begins, and the render submission where the present begins, past the final submit. The markers go out
    // with Reflex off too, as NVIDIA asks (and its latency timings need them); only the sleep follows the setting,
    // and the renderer applies the setting there, off included.

    /** The client frame begins: Reflex's sleep, then its simulation. */
    public static void beginClientFrame() {
        if (!isReflexSupported()) {
            return;
        }
        RendererProxy.beginFrameGenerationFrame();
        simulationOpen = true;
        renderSubmitOpen = false;
        RendererProxy.frameGenerationMarker(SIMULATION_START);
    }

    /** GameRenderer.render begins. */
    public static void beginRender() {
        if (!isReflexSupported()) {
            return;
        }
        endSimulation();
        renderSubmitOpen = true;
        RendererProxy.frameGenerationMarker(RENDER_SUBMIT_START);
    }

    /** The window surface is about to present. */
    public static void beginPresent() {
        if (!isReflexSupported()) {
            return;
        }
        endRenderSubmit();
        RendererProxy.frameGenerationMarker(PRESENT_START);
    }

    public static void endPresent() {
        if (isReflexSupported()) {
            RendererProxy.frameGenerationMarker(PRESENT_END);
        }
    }

    /** The client frame ends; closes what a frame without a render or a present left open. */
    public static void endClientFrame() {
        if (isReflexSupported()) {
            endSimulation();
            endRenderSubmit();
        }
    }

    private static void endSimulation() {
        if (simulationOpen) {
            simulationOpen = false;
            RendererProxy.frameGenerationMarker(SIMULATION_END);
        }
    }

    private static void endRenderSubmit() {
        if (renderSubmitOpen) {
            renderSubmitOpen = false;
            RendererProxy.frameGenerationMarker(RENDER_SUBMIT_END);
        }
    }

    /**
     * The driver's latency of the last frames in milliseconds, -1 without Reflex or before any was timed: part 0 from
     * the simulation's start to the GPU's end of the frame, 1 the simulation, 2 the render submission, 3 the GPU;
     * 4, timed by the renderer rather than the driver, from the simulation's start to the present of the frame it
     * rendered (with frame generation, after the generated frames before it).
     */
    public static float reflexLatencyMs(int part) {
        return isReflexSupported() ? RendererProxy.reflexLatencyMs(part) : -1.0f;
    }

    /** Whether this GPU has NVIDIA Reflex; false before the renderer is up. */
    public static boolean isReflexSupported() {
        return RadianteRenderer.isActive() && RendererProxy.isReflexSupported();
    }

    /** Hands the player's Reflex choice to the renderer; it takes effect on the next frame. */
    public static void applyReflex() {
        if (RadianteRenderer.isActive()) {
            RendererProxy.setReflexMode(Options.reflexMode);
        }
    }
}
