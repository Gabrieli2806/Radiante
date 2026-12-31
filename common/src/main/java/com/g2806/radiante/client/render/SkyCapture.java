package com.g2806.radiante.client.render;

import com.g2806.radiante.client.option.Options;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Util;
import net.minecraft.world.level.dimension.DimensionType;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.lwjgl.system.MemoryStack;

/**
 * The sky as Minecraft draws it with the resource packs' shaders, for the tracer to use as its own (PackSky).
 *
 * <p>Radiante runs no core shaders, and a pack's sky is often nothing else. Reading what such a shader means is hopeless, so
 * it is not read: Minecraft's own SkyRenderer is run with it, once for each face of a cube, and the picture is what is taken.
 * Whatever the shader does, with whatever textures, comes out as in the game.
 *
 * <p>Packs change these shaders for other reasons too - half the interface is drawn with one of them - and a player with such
 * a pack is to keep Radiante's sky. So the sky is drawn twice, very small, with the packs' shaders and with the game's, and
 * only where the two differ is it the packs' sky. That also follows a server that shows its sky in one place and not in
 * another. With no pack that touches the shaders none of this runs.
 *
 * <p>26.3 port: SkyRenderer opens its own render pass on the screen and a pass covers the whole of what it draws to, so each
 * face is drawn to an image of its own, put in the screen's place (SkyRendererMixin), and copied to where it belongs.
 */
public final class SkyCapture {

    private static final int FACES_ACROSS = 3;
    private static final int FACES_DOWN = 2;
    /** Between two looks, in nanoseconds; one is on its way back from the GPU for two or three frames of it. */
    private static final long LOOK_EVERY = 80_000_000L;
    /** A look not back by then, in nanoseconds, never will be: Minecraft drops what waits for its thread at times. */
    private static final long LOST_AFTER = 2_000_000_000L;
    private static final int MOST_LOST = 10;
    /** This much of the sky has to differ for it to be another, and this little for it to be the game's again. */
    private static final float ANOTHER = 0.01f;
    private static final float THE_SAME = 0.003f;
    /** A picture this far from the last is another sky and not a moment later in the same. */
    private static final float JUMP = 0.05f;
    /**
     * The sky moves slowly: a third of it at a time is enough, all of it at once only when it is new, and at a high frame rate
     * not in every frame. Drawn and then read, it is what suffers most from another program on the graphics card.
     */
    private static final int FACES_A_FRAME = 2;
    private static final long BETWEEN_DRAWS = 12_000_000L;
    /** Tilting the camera in the projection's include is the tracer's to do (CameraRoll), and would turn the cube. */
    private static final Identifier PROJECTION = Identifier.withDefaultNamespace("projection.glsl");
    private static final float[][] FACES = {
        {1, 0, 0, 0, 1, 0}, {-1, 0, 0, 0, 1, 0}, {0, 1, 0, 0, 0, -1}, {0, -1, 0, 0, 0, 1}, {0, 0, 1, 0, 1, 0}, {0, 0, -1, 0, 1, 0},
    };

    /** All SkyRenderer draws with. */
    private static final List<RenderPipeline> PIPELINES = List.of(RenderPipelines.SKY, RenderPipelines.SUNRISE_SUNSET,
        RenderPipelines.CELESTIAL, RenderPipelines.STARS, RenderPipelines.END_SKY);

    /** The sky's pipelines, compiled with one set of shaders on other threads and finished on the render thread. */
    private static final class Shaders {
        private final PipelineCache cache;
        private final List<CompletableFuture<CompiledRenderPipeline.Pending>> compiling = new ArrayList<>();
        private int finished;
        private boolean failed;

        Shaders(ShaderSource source) {
            this.cache = new PipelineCache(RenderSystem.getDevice(), source);
            for (RenderPipeline pipeline : PIPELINES) {
                this.compiling.add(RenderSystem.getDevice().compilePipeline(pipeline, source, Util.backgroundExecutor()));
            }
        }

        /** One of them a frame, as the driver's part of it is done here. True once all are there. */
        boolean ready() {
            if (this.finished < PIPELINES.size() && !this.failed && this.compiling.get(this.finished).isDone()) {
                try {
                    CompiledRenderPipeline pipeline = this.compiling.get(this.finished).join().finishCompile();
                    if (pipeline == null) {
                        this.failed = true;
                    } else {
                        this.cache.insert(PIPELINES.get(this.finished++), pipeline);
                    }
                } catch (RuntimeException e) {
                    this.failed = true;
                }
            }
            return this.finished == PIPELINES.size();
        }

        /** The sources are read by the compiles still running, so they go only after those. */
        void close() {
            CompletableFuture.allOf(this.compiling.toArray(CompletableFuture[]::new)).handleAsync((nothing, error) -> {
                for (int i = this.finished; i < this.compiling.size(); i++) {
                    try {
                        CompiledRenderPipeline left = this.compiling.get(i).join().finishCompile();
                        if (left != null) {
                            left.close();
                        }
                    } catch (RuntimeException e) {
                        // It did not compile: there is nothing to free.
                    }
                }
                this.cache.close();
                return null;
            }, Minecraft.getInstance());
        }
    }

    /** Shaders as they are in the packs, or in the game alone, all read before the first of them is asked for. */
    private static final class Sources implements ShaderSource {
        private final Map<Identifier, String> shaders = new HashMap<>();
        private final Map<Identifier, ShaderSource.CachedIncludeSource> includes = new HashMap<>();

        @Override
        public String getShader(Identifier id, ShaderType type) {
            return this.shaders.get(file(id, type));
        }

        @Override
        public ShaderSource.CachedIncludeSource getInclude(Identifier id) {
            return this.includes.get(id);
        }

        @Override
        public void close() {
            this.includes.values().forEach(ShaderSource.CachedIncludeSource::close);
            this.includes.clear();
        }
    }

    private interface Files {
        String read(Identifier file) throws IOException;
    }

    private static boolean altered;
    private static boolean ownProjection;
    private static Shaders packs;
    private static Shaders game;

    private static GpuTexture picture;
    private static int pictureSize;
    /** The face to draw next, and how many are still to be drawn before the picture is whole. */
    private static int nextFace;
    private static int missing;
    private static long drawn;
    private static boolean fresh;
    private static float lastSkyEnd;
    private static float lastCloudEnd;
    private static DimensionType.Skybox lastSkybox;
    private static GpuTexture looks;
    /** What SkyRenderer draws to instead of the screen, for a look and for the picture, and the colour under it. */
    private static Face lookFace;
    private static Face pictureFace;
    private static Face target;
    private static Optional<Vector4fc> clear = Optional.empty();
    private static GpuBuffer looksBack;
    private static ProjectionMatrixBuffer projection;
    private static GpuBuffer fogUniform;
    private static boolean lookPending;
    private static long lookAsked;
    private static int looksLost;
    private static boolean toldOfLost;
    /** Goes up when what is on its way back was asked for under other packs, or in another world. */
    private static int generation;

    private static boolean differs;
    private static int same;
    private static int skies;
    private static int[] last;
    private static final SkyPicture.Follower LIGHT = new SkyPicture.Follower();
    private static long lastStep;
    private static boolean drawing;

    /** An image of one face. */
    private record Face(GpuTexture texture, GpuTextureView view, int size) {

        static Face create(int size) {
            GpuTexture texture = RenderSystem.getDevice().createTexture(() -> "Radiante sky face",
                GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_SRC, GpuFormat.RGBA8_UNORM, size, size, 1, 1);
            return new Face(texture, RenderSystem.getDevice().createTextureView(texture), size);
        }

        void close() {
            this.view.close();
            this.texture.close();
        }
    }

    private SkyCapture() {
    }

    /** Minecraft's sky is being drawn for its picture, and not over the traced world (SkyRendererMixin). */
    public static boolean isDrawing() {
        return drawing;
    }

    /** The pass SkyRenderer gets instead of one on the screen while it is drawing for the picture (SkyRendererMixin). */
    public static RenderPass pass(CommandEncoder encoder, Supplier<String> label) {
        RenderPass pass = encoder.createRenderPass(label, target.view, clear);
        clear = Optional.empty();
        return pass;
    }

    /** After a resource reload: whether any pack has shaders of its own for the sky. */
    static void reload(Minecraft minecraft, ResourceManager resources) {
        if (packs != null) {
            packs.close();
            game.close();
            packs = null;
            game = null;
        }
        forget();
        ownProjection = false;
        altered = false;
        looksLost = 0;
        Files ofPacks = file -> read(resources, file);
        Files ofGame = file -> read(minecraft.getVanillaPackResources().asResourceManager(), file);
        try {
            for (RenderPipeline pipeline : PIPELINES) {
                for (Map.Entry<ShaderType, Identifier> shader : shaders(pipeline).entrySet()) {
                    Identifier file = file(shader.getValue(), shader.getKey());
                    if (!whole(ofPacks, ofGame, file).equals(whole(ofGame, ofGame, file))) {
                        altered = true;
                        return;
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            RadianteRenderer.LOGGER.warn("The packs' sky shaders cannot be read, and Radiante's own sky stays: {}",
                e.toString());
        }
    }

    private static Identifier file(Identifier shader, ShaderType type) {
        return type.idConverter().idToFile(shader);
    }

    private static Map<ShaderType, Identifier> shaders(RenderPipeline pipeline) {
        return pipeline.getShaders();
    }

    /** A shader with its includes in place, the projection's always the game's. */
    private static String whole(Files files, Files game, Identifier file) throws IOException {
        StringBuilder out = new StringBuilder();
        String[] shader = {files.read(file)};
        PackSky.include(name -> {
            if (shader[0] != null) {
                String text = shader[0];
                shader[0] = null;
                return text;
            }
            Identifier id = Identifier.parse(name);
            return (id.equals(PROJECTION) ? game : files).read(id.withPrefix("shaders/include/"));
        }, file.toString(), out, new HashSet<>());
        return out.toString();
    }

    private static String read(ResourceManager resources, Identifier file) throws IOException {
        Resource resource = resources.getResource(file).orElse(null);
        if (resource == null) {
            throw new IOException("there is no " + file);
        }
        return resource.readAllAsString();
    }

    private static Sources sources(Minecraft minecraft, boolean ofGame) throws IOException {
        ResourceManager resources = minecraft.getResourceManager();
        ResourceManager vanilla = minecraft.getVanillaPackResources().asResourceManager();
        Files files = file -> read(ofGame ? vanilla : resources, file);
        Sources sources = new Sources();
        try {
            for (RenderPipeline pipeline : PIPELINES) {
                for (Map.Entry<ShaderType, Identifier> shader : shaders(pipeline).entrySet()) {
                    Identifier file = file(shader.getValue(), shader.getKey());
                    sources.shaders.put(file, files.read(file));
                }
            }
            for (Identifier file
                : resources.listResources("shaders/include", id -> id.getPath().endsWith(".glsl")).keySet()) {
                Identifier id = file.withPath(path -> path.substring("shaders/include/".length()));
                boolean fromGame = ofGame || id.equals(PROJECTION) && !ownProjection;
                if (fromGame && vanilla.getResource(file).isEmpty()) {
                    continue; // one of the packs' own, which the game's shaders know nothing of
                }
                sources.includes.put(id, ShaderSource.CachedIncludeSource.create(id,
                    read(fromGame ? vanilla : resources, file)));
            }
        } catch (IOException | RuntimeException e) {
            sources.close();
            throw e;
        }
        return sources;
    }

    /** Nothing of what was seen so far holds: other packs, another world, or no sky to see. */
    static void forget() {
        generation++;
        lookPending = false;
        differs = false;
        same = 0;
        last = null;
        missing = FACES.length;
    }

    /** Whether the packs draw another sky than the game does, as of the last look. */
    static boolean differs() {
        return differs;
    }

    /** Goes up with every other sky. */
    static int skies() {
        return skies;
    }

    /** Whether there is a whole picture of the sky. */
    static boolean hasPicture() {
        return missing == 0;
    }

    /** Whether this frame drew any of it. */
    static boolean isFresh() {
        return fresh;
    }

    static long image() {
        return ((VulkanGpuTexture) picture).vkImage();
    }

    /** The light in the packs' sky as the picture has it. */
    static SkyPicture.Light light() {
        long now = System.nanoTime();
        float seconds = lastStep == 0L ? 0.0f : (now - lastStep) * 1.0e-9f;
        lastStep = now;
        return LIGHT.step(Math.min(seconds, 1.0f));
    }

    /**
     * Looks whether the packs' sky shows, and draws it if it does, or if {@code wanted}: the pack says so itself. Before
     * anything of the frame is traced, outside any render pass.
     */
    static void update(Minecraft minecraft, LevelRenderState level, int size, boolean wanted) {
        SkyRenderer sky = minecraft.levelRenderer.skyRenderer();
        SkyRenderState state = level.skyRenderState;
        if (!altered || sky == null || state.skybox == DimensionType.Skybox.NONE || !compiled(minecraft)) {
            if (differs || missing == 0) {
                forget();
            }
            return;
        }
        if (lookPending && System.nanoTime() - lookAsked > LOST_AFTER) {
            lost("never came back", null);
        }
        fresh = false;
        FogData fog = level.cameraRenderState.fogData;
        if (jumped(fog.skyEnd, lastSkyEnd) || jumped(fog.cloudEnd, lastCloudEnd) || state.skybox != lastSkybox) {
            // A server's sign for another sky, most likely: no waiting for a look to find out, and no face of the old one.
            missing = FACES.length;
            lookAsked = Math.min(lookAsked, System.nanoTime() - LOOK_EVERY);
        }
        lastSkyEnd = fog.skyEnd;
        lastCloudEnd = fog.cloudEnd;
        lastSkybox = state.skybox;
        boolean look = !lookPending && System.nanoTime() - lookAsked >= LOOK_EVERY;
        boolean draw = differs || wanted;
        if (!draw) {
            missing = FACES.length;
        }
        draw &= missing > 0 || pictureSize != size || System.nanoTime() - drawn >= BETWEEN_DRAWS;
        if (!look && !draw) {
            return;
        }
        GpuBufferSlice fogBefore = RenderSystem.getShaderFog();
        Matrix4fStack views = RenderSystem.getModelViewStack();
        // Not RenderSystem's own backup, which holds one and may be in use.
        GpuBufferSlice projectionBefore = RenderSystem.getProjectionMatrixBuffer();
        ProjectionType typeBefore = RenderSystem.getProjectionType();
        views.pushMatrix();
        PipelineCache cache = RenderSystem.setCurrentPipelineCache(packs.cache);
        drawing = true;
        try {
            prepare(fog);
            if (look) {
                look(minecraft, sky, state, fog.color, views);
            }
            if (draw) {
                draw(sky, state, fog.color, views, size);
            }
        } catch (RuntimeException e) {
            // Another mod in the sky renderer may not expect it here. The game's own sky is always there to go back to.
            altered = false;
            forget();
            RadianteRenderer.LOGGER.warn("The packs' sky cannot be drawn, and Radiante's own stays", e);
        } finally {
            drawing = false;
            RenderSystem.setCurrentPipelineCache(cache);
            views.popMatrix();
            RenderSystem.setProjectionMatrix(projectionBefore, typeBefore);
            RenderSystem.setShaderFog(fogBefore);
        }
    }

    /** Not what a sky that goes from one hour to the next does in a frame. */
    private static boolean jumped(float now, float before) {
        return Math.abs(now - before) > 0.015f * Math.abs(before);
    }

    private static boolean compiled(Minecraft minecraft) {
        try {
            if (packs == null) {
                packs = new Shaders(sources(minecraft, false));
                game = new Shaders(sources(minecraft, true));
            }
            boolean ready = packs.ready() & game.ready();
            if (packs.failed && !ownProjection) {
                // Theirs may need what the pack has in its own projection include.
                ownProjection = true;
                packs.close();
                packs = new Shaders(sources(minecraft, false));
                return false;
            }
            if (!packs.failed && !game.failed) {
                return ready;
            }
            RadianteRenderer.LOGGER.warn("The packs' sky shaders do not compile, and Radiante's own sky stays");
        } catch (IOException | RuntimeException e) {
            RadianteRenderer.LOGGER.warn("The packs' sky shaders cannot be read, and Radiante's own sky stays: {}",
                e.toString());
        }
        altered = false;
        return false;
    }

    private static void prepare(FogData fog) {
        if (projection == null) {
            projection = new ProjectionMatrixBuffer("Radiante sky");
            fogUniform = RenderSystem.getDevice().createBuffer(() -> "Radiante sky fog",
                GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, FogRenderer.FOG_UBO_SIZE);
        }
        Projection square = new Projection();
        square.setupPerspective(0.05f, 2048.0f, 90.0f, 1.0f, 1.0f);
        RenderSystem.setProjectionMatrix(projection.getBuffer(square.getMatrix(new Matrix4f())),
            ProjectionType.PERSPECTIVE);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(fogUniform.slice(),
                Std140Builder.onStack(stack, FogRenderer.FOG_UBO_SIZE).putVec4(fog.color).putFloat(fog.environmentalStart)
                    .putFloat(fog.environmentalEnd).putFloat(fog.renderDistanceStart).putFloat(fog.renderDistanceEnd)
                    .putFloat(fog.skyEnd).putFloat(fog.cloudEnd).get());
        }
        RenderSystem.setShaderFog(fogUniform.slice());
    }

    /** Both skies, small, one over the other in one image, and on their way back to be compared. */
    private static void look(Minecraft minecraft, SkyRenderer sky, SkyRenderState state, Vector4f fogColor,
        Matrix4fStack views) {
        int width = FACES_ACROSS * SkyPicture.SIZE;
        int height = FACES_DOWN * SkyPicture.SIZE;
        if (looks == null) {
            looks = RenderSystem.getDevice().createTexture(() -> "Radiante sky looks",
                GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC, GpuFormat.RGBA8_UNORM, width, 2 * height, 1, 1);
            lookFace = Face.create(SkyPicture.SIZE);
            looksBack = RenderSystem.getDevice().createBuffer(() -> "Radiante sky looks back",
                GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, 4L * width * 2 * height);
        }
        for (int i = 0; i < 2 * FACES.length; i++) {
            RenderSystem.setCurrentPipelineCache(i < FACES.length ? packs.cache : game.cache);
            int face = i % FACES.length;
            face(sky, state, fogColor, views, lookFace, face, looks, face % FACES_ACROSS * SkyPicture.SIZE,
                i / FACES_ACROSS * SkyPicture.SIZE);
        }
        RenderSystem.setCurrentPipelineCache(packs.cache);
        lookPending = true;
        lookAsked = System.nanoTime();
        int asked = generation;
        Vector3f sun = body(state.sunAngle);
        Vector3f moon = body(state.moonAngle);
        boolean bodies = state.skybox == DimensionType.Skybox.OVERWORLD;
        RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(looks, looksBack, 0L, () -> {
            if (asked != generation) {
                return;
            }
            int[] ofPacks;
            int[] ofGame;
            try (GpuBufferSlice.MappedView back = looksBack.map(true, false)) {
                ofPacks = SkyPicture.read(back.data(), width, 0);
                ofGame = SkyPicture.read(back.data(), width, height);
            }
            // Finding the light takes milliseconds, which are not the render thread's to spend.
            CompletableFuture.supplyAsync(() -> {
                float apart = SkyPicture.difference(ofPacks, ofGame);
                return new Seen(ofPacks, apart, apart <= THE_SAME ? SkyPicture.Light.WHOLE_SKY
                    : SkyPicture.light(ofPacks, bodies ? new Vector3f[] {sun, moon} : new Vector3f[0]));
            }, Util.backgroundExecutor()).whenCompleteAsync((seen, error) -> {
                if (asked != generation) {
                    return;
                }
                lookPending = false;
                if (error == null) {
                    seen(seen);
                } else {
                    lost("failed", error);
                }
            }, minecraft);
        }, 0);
    }

    /** One look came to nothing. The next one is asked for as ever, unless many in a row go that way. */
    private static void lost(String how, Throwable error) {
        generation++;
        lookPending = false;
        looksLost++;
        if (!toldOfLost) {
            toldOfLost = true;
            RadianteRenderer.LOGGER.warn("A look at the packs' sky {}", how, error);
        }
        if (looksLost > MOST_LOST) {
            altered = false;
            forget();
            RadianteRenderer.LOGGER.warn("The packs' sky cannot be looked at, and Radiante's own stays");
        }
    }

    /** Where SkyRenderer has the sun or the moon at an angle. */
    private static Vector3f body(float angle) {
        return new Matrix4f().rotateY((float) Math.toRadians(-90.0)).rotateX(angle)
            .transformDirection(new Vector3f(0.0f, 1.0f, 0.0f)).normalize();
    }

    /** What came of one look: the packs' sky, how much of it is not the game's, and where its light comes from. */
    private record Seen(int[] ofPacks, float apart, SkyPicture.Light light) {
    }

    private static void seen(Seen look) {
        looksLost = 0;
        int[] ofPacks = look.ofPacks;
        float apart = look.apart;
        SkyPicture.Light light = look.light;
        if (!differs && apart >= ANOTHER) {
            differs = true;
            last = null;
        } else if (differs && apart <= THE_SAME) {
            // Two in a row: one look may fall on the frame the server changes something.
            if (++same >= 2) {
                differs = false;
            }
        }
        if (apart > THE_SAME) {
            same = 0;
        }
        if (last == null || SkyPicture.change(last, ofPacks) > JUMP) {
            skies++;
            missing = FACES.length;
            LIGHT.restart(light);
            if (Options.debugLogging && differs) {
                RadianteRenderer.LOGGER.info("The packs' sky {}: {} % of it is not the game's; {} % of its light from {}", skies,
                    Math.round(100.0f * apart), Math.round(100.0f * light.share()), light.direction());
            }
        } else {
            LIGHT.look(light);
        }
        last = ofPacks;
    }

    private static void draw(SkyRenderer sky, SkyRenderState state, Vector4f fogColor, Matrix4fStack views, int size) {
        if (picture == null || pictureSize != size) {
            if (picture != null) {
                pictureFace.close();
                picture.close();
            }
            pictureSize = size;
            picture = RenderSystem.getDevice().createTexture(() -> "Radiante sky picture",
                GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC, GpuFormat.RGBA8_UNORM, FACES_ACROSS * size,
                FACES_DOWN * size, 1, 1);
            pictureFace = Face.create(size);
            missing = FACES.length;
        }
        for (int i = missing > 0 ? FACES.length : FACES_A_FRAME; i > 0; i--) {
            int face = nextFace;
            nextFace = (nextFace + 1) % FACES.length;
            face(sky, state, fogColor, views, pictureFace, face, picture, face % FACES_ACROSS * size, face / FACES_ACROSS * size);
        }
        missing = 0;
        fresh = true;
        drawn = System.nanoTime();
    }

    private static void face(SkyRenderer sky, SkyRenderState state, Vector4f fogColor, Matrix4fStack views, Face on, int face,
        GpuTexture into, int x, int y) {
        float[] way = FACES[face];
        target = on;
        clear = Optional.of(fogColor);
        views.identity().lookAlong(way[0], way[1], way[2], way[3], way[4], way[5]);
        sky.render(fogUniform.slice(), state);
        RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(on.texture, into, 0, x, y, 0, 0, on.size, on.size);
    }
}
