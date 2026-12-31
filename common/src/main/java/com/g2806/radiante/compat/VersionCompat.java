package com.g2806.radiante.compat;

import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationTrigger;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.material.FluidState;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * Where Minecraft's API differs between the versions Radiante is built for, in one place. Each version's branch
 * (mc/26.2, mc/26.3, mc/26.4) has this class with the same members and bodies of its own, so the classes that call
 * it are the same file on every branch and a change to them merges across without a conflict.
 * <p>
 * A call that differs between versions in an ordinary class goes here, as a small static method named for what it
 * does, added to every branch with the same signature. Mixins and accessors stay where they are: their targets are
 * a version's own. This is not {@code client.compat}, which is for other mods.
 * <p>
 * This is the one for Minecraft 26.4.
 */
public final class VersionCompat {

    /** The resource pack format of this Minecraft version: 88 on 26.2, 97 on 26.3, 100 on 26.4. */
    public static final int RESOURCE_PACK_FORMAT = 100;

    private VersionCompat() {
    }

    // ---- window and input ----

    /** Lets the window answer the system while the render thread is busy: GLFW's poll on 26.2, SDL's pump since. */
    public static void pumpWindowEvents() {
        org.lwjgl.sdl.SDLEvents.SDL_PumpEvents();
    }

    /**
     * Puts the cursor at a point of the window, in its pixels, and tells the game it is there, so the next movement
     * is counted from that point (GLFW's cursor position on 26.2, SDL's warp since).
     */
    public static void warpCursor(net.minecraft.client.Minecraft minecraft, double x, double y) {
        org.lwjgl.sdl.SDLMouse.SDL_WarpMouseInWindow(minecraft.getWindow().handle(), (float) x, (float) y);
        var mouse = (com.g2806.radiante.mixin.gui.MouseHandlerAccessor) minecraft.mouseHandler;
        mouse.radiante$setX(x);
        mouse.radiante$setY(y);
    }

    /** Shows or hides the cursor over the window, leaving it where it is. */
    public static void showCursor(boolean shown) {
        if (shown) {
            org.lwjgl.sdl.SDLMouse.SDL_ShowCursor();
        } else {
            org.lwjgl.sdl.SDLMouse.SDL_HideCursor();
        }
    }

    /** Whether a key is held: 26.2 asks it of the window, later versions of the keyboard as a whole. */
    public static boolean isKeyDown(int key) {
        return InputConstants.isKeyDown(key);
    }

    /**
     * A key press as a screen receives it: 26.2 carries GLFW's scancode for the key, asked of GLFW; later versions
     * carry {@code sdlCode}, and 26.4 also whether the press is a repeat.
     */
    public static KeyEvent keyEvent(int key, int sdlCode, int modifiers) {
        return new KeyEvent(key, sdlCode, modifiers, false);
    }

    /** Opens a folder in the system's file manager: Util's platform on 26.2, Blaze3D since. */
    public static void openFolder(Path folder) {
        Blaze3D.openPath(folder);
    }

    // ---- screens ----

    /** A textured quad of the GUI, through RenderPipelines.GUI_TEXTURED up to 26.3 and GuiPipeline.TEXTURED on 26.4. */
    public static void blit(GuiGraphicsExtractor graphics, Identifier texture, int x, int y, float u, float v,
        int width, int height, int textureWidth, int textureHeight) {
        graphics.blit(GuiPipeline.TEXTURED, texture, x, y, u, v, width, height, textureWidth, textureHeight);
    }

    /** As the shorter blit, of a region of the texture scaled to the quad; the same pipeline difference. */
    public static void blit(GuiGraphicsExtractor graphics, Identifier texture, int x, int y, float u, float v,
        int width, int height, int regionWidth, int regionHeight, int textureWidth, int textureHeight) {
        graphics.blit(GuiPipeline.TEXTURED, texture, x, y, u, v, width, height, regionWidth, regionHeight,
            textureWidth, textureHeight);
    }

    /** A sprite of any atlas (a block's texture), tinted by argb; the same pipeline difference as blit. */
    public static void blitAtlasSprite(GuiGraphicsExtractor graphics,
        net.minecraft.client.renderer.texture.TextureAtlasSprite sprite, int x, int y, int width, int height, int argb) {
        graphics.blitSprite(GuiPipeline.TEXTURED, sprite, x, y, width, height, argb);
    }

    /** A sprite of the GUI atlas; the same pipeline difference as blit. */
    public static void blitSprite(GuiGraphicsExtractor graphics, Identifier sprite, int x, int y, int width,
        int height) {
        graphics.blitSprite(GuiPipeline.TEXTURED, sprite, x, y, width, height);
    }

    /**
     * A screen whose drawing has one shape on every version: up to 26.3 Minecraft hands a screen the mouse and the
     * partial tick, on 26.4 only the graphics, which know where the mouse is.
     */
    public abstract static class DrawnScreen extends Screen {

        protected DrawnScreen(Component title) {
            super(title);
        }

        /** What the screen draws over its widgets, each frame. */
        protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        }

        /** The screen's own backdrop, returning true; false leaves Minecraft's. */
        protected boolean extractOwnBackground(GuiGraphicsExtractor graphics) {
            return false;
        }

        /** What goes over the backdrop and under the screen's widgets: the panel a dialog's buttons are on. */
        protected void extractBehindWidgets(GuiGraphicsExtractor graphics) {
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor graphics) {
            int mouseX = graphics.mouseX();
            int mouseY = graphics.mouseY();
            super.extractRenderState(graphics);
            extractContents(graphics, mouseX, mouseY);
        }

        @Override
        public void extractBackground(GuiGraphicsExtractor graphics) {
            if (!extractOwnBackground(graphics)) {
                super.extractBackground(graphics);
            }
            extractBehindWidgets(graphics);
        }
    }

    /**
     * Radiante's lines of the debug screen: registered by the mod up to 26.3; on 26.4 they are a registry Minecraft
     * fills at bootstrap (DebugScreenEntriesMixin) and there is nothing left to do here.
     */
    public static void registerDebugEntries() {
    }

    /**
     * A narratable element whose priority does not depend on what asked for it. 26.4 says what set the narration off
     * (the mouse, the keyboard, the game); before, nothing was passed. The mouse narrates only what it is over, which
     * such an element never is.
     */
    public abstract static class Narratable implements NarratableEntry {

        protected abstract NarratableEntry.NarrationPriority priority();

        @Override
        public NarratableEntry.NarrationPriority narrationPriority(NarrationTrigger trigger) {
            return trigger == NarrationTrigger.MOUSE ? NarratableEntry.NarrationPriority.NONE : priority();
        }
    }

    // ---- textures ----

    /**
     * Registers a texture made of an image. True when the texture owns the image from here on and closes it with
     * itself (a DynamicTexture, up to 26.3); false when the pixels were copied and the image is still the caller's to
     * close (26.4's TextureResources).
     */
    public static boolean registerImageTexture(Identifier id, Supplier<String> label, NativeImage image) {
        TextureResources texture = TextureResources.from2dImage(label, image);
        TextureResources replaced = IMAGE_TEXTURES.put(id, texture);
        Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(texture));
        if (replaced != null) {
            replaced.close();
        }
        return false;
    }

    /**
     * The textures of registerImageTexture, which are Radiante's to close on 26.4: the texture manager only holds a
     * texture handed to it from outside (an ExternalTextureProvider), and keeps the same one across a resource reload.
     * Up to 26.3 the manager owned and closed them. Render thread only.
     */
    private static final Map<Identifier, TextureResources> IMAGE_TEXTURES = new HashMap<>();

    /** Releases a texture of registerImageTexture: taken off the texture manager and, on 26.4, closed here. */
    public static void releaseImageTexture(@Nullable Identifier id) {
        if (id == null) {
            return;
        }
        Minecraft.getInstance().getTextureManager().release(id);
        TextureResources texture = IMAGE_TEXTURES.remove(id);
        if (texture != null) {
            texture.close();
        }
    }

    /** An atlas's GPU image, which has to exist: the atlas hands it out itself up to 26.3, through a view on 26.4. */
    public static GpuTexture gpuTexture(TextureAtlas atlas) {
        return atlas.getTexture().texture();
    }

    /** An atlas's GPU image, or null before it has one; asking throws then, on every version. */
    public static @Nullable GpuTexture gpuTextureOrNull(TextureAtlas atlas) {
        try {
            return atlas.getTexture().texture();
        } catch (IllegalStateException notCreatedYet) {
            return null;
        }
    }

    /**
     * The GPU image of the texture registered under a name, or null without one: the texture manager holds
     * AbstractTextures up to 26.3 and TextureHandles, with a view in between, on 26.4.
     */
    public static @Nullable GpuTexture gpuTextureOrNull(Identifier location) {
        TextureHandle texture = Minecraft.getInstance().getTextureManager().getTexture(location);
        return texture == null ? null : gpuTextureOrNull(texture);
    }

    private static @Nullable GpuTexture gpuTextureOrNull(TextureHandle texture) {
        try {
            GpuTextureView view = texture.textureView();
            return view == null ? null : view.texture();
        } catch (IllegalStateException notCreatedYet) {
            return null;
        }
    }

    /** Whether the texture registered under a name has one channel, as a font page without colour; as above. */
    public static boolean isSingleChannelTexture(Identifier location) {
        GpuTexture gpu = gpuTextureOrNull(location);
        return gpu != null && gpu.getFormat() == GpuFormat.R8_UNORM;
    }

    /**
     * The texture behind a texture view another mod handed over as an Object, or null for null: the view's class is
     * blaze3d's on 26.2 and renderpearl's since.
     */
    public static @Nullable GpuTexture textureOfView(@Nullable Object textureView) {
        return textureView == null ? null : ((GpuTextureView) textureView).texture();
    }

    /** Vulkan's number for the RGBA8 format: GpuFormat and VulkanConst are blaze3d's on 26.2, renderpearl's since. */
    public static int vkFormatRgba8() {
        return VulkanConst.toVk(GpuFormat.RGBA8_UNORM);
    }

    // ---- world ----

    /** Whether the sky has its dark disc under the horizon: shouldRenderDarkDisc up to 26.3, hasSkyOccluder on 26.4. */
    public static boolean drawsDarkDisc(SkyRenderState sky) {
        return sky.hasSkyOccluder;
    }

    /** A sign's writing on its front: picked by a boolean on 26.2, by a SignTextSlot since. */
    public static SignText signFrontText(SignBlockEntity sign) {
        return sign.getText(SignTextSlot.FRONT);
    }

    /** A sign's writing on its back; as signFrontText. */
    public static SignText signBackText(SignBlockEntity sign) {
        return sign.getText(SignTextSlot.BACK);
    }

    /**
     * Vanilla's fixed shade of a quad's face: 26.2 shades a quad by its own face or, unshaded, as one facing up;
     * later versions let the quad name another face to be shaded as.
     */
    /**
     * A block quad's colour at one of its vertices. 26.4 keeps the tint once for the quad and a brightness (the fixed
     * face shading and ambient occlusion, 0 to 255) per vertex; before, each vertex had its colour, the two multiplied.
     */
    public static int quadColor(QuadInstance instance, int vertex) {
        return ARGB.scaleRGB(instance.getColor(), (int) instance.getBrightness(vertex));
    }

    /**
     * Scales a block quad's shading: its vertex colours up to 26.3. On 26.4 its brightness, which cannot go past
     * full: what is left over once the brightest vertex is full goes on the tint (a quad that came with its shading
     * in its colour, as a Fabric model's does).
     */
    public static void scaleQuadShade(QuadInstance instance, float scale) {
        int brightest = Math.max(Math.max(instance.getBrightness(0), instance.getBrightness(1)),
            Math.max(instance.getBrightness(2), instance.getBrightness(3)));
        float onBrightness = scale <= 1.0f || brightest <= 0 ? scale : Math.min(scale, 255.0f / brightest);
        instance.scaleBrightness(onBrightness);
        if (scale > onBrightness * 1.001f) {
            instance.setColor(ARGB.scaleRGB(instance.getColor(), scale / onBrightness));
        }
    }

    /**
     * What the fluid renderer writes a fluid's faces to. 26.4 hands each face over as a quad with its tint, brightness
     * and light; before, it asked for a vertex consumer per layer and wrote the vertices itself. Either way the faces
     * end up in the consumer writers gives for their layer, vertex by vertex as before 26.4 (the normal is the up
     * vector the fluid renderer always wrote: the writer works the real one out).
     */
    public static FluidRenderer.Output fluidOutput(Function<ChunkSectionLayer, ? extends VertexConsumer> writers) {
        return (layer, x, y, z, quad, tint, brightness, light) -> {
            VertexConsumer writer = writers.apply(layer);
            int color = ARGB.scaleRGB(tint, brightness);
            for (int vertex = 0; vertex < 4; vertex++) {
                Vector3fc position = quad.position(vertex);
                long uv = quad.packedUV(vertex);
                writer.addVertex(position.x() + x, position.y() + y, position.z() + z, color, UVPair.unpackU(uv),
                    UVPair.unpackV(uv), OverlayTexture.NO_OVERLAY, light, 0.0f, 1.0f, 0.0f);
            }
        };
    }

    public static float faceShade(CardinalLighting cardinal, BakedQuad quad) {
        Direction shadeFace = quad.materialInfo().shadeDirectionOverride();
        return cardinal.byFace(shadeFace != null ? shadeFace : quad.direction());
    }

    /** The power of redstone dust: the block's class is RedStoneWireBlock on 26.2, RedstoneWireBlock since. */
    public static int redstoneWirePower(BlockState dust) {
        return dust.getValue(RedstoneWireBlock.POWER);
    }

    /** The dappled forest, for a table of biomes: Minecraft has it since 26.3, and 26.2 gets an empty list. */
    @SuppressWarnings("unchecked")
    public static ResourceKey<Biome>[] dappledForest() {
        return new ResourceKey[] {Biomes.DAPPLED_FOREST};
    }

    /**
     * A biome's fog colour, or {@code unchanged} (the overworld's) where the biome leaves it alone: a packed RGB
     * on 26.2, a vector since.
     */
    public static Vector3fc biomeFogColor(Biome biome, Vector3fc unchanged) {
        return biome.getAttributes().applyModifier(EnvironmentAttributes.FOG_COLOR, unchanged);
    }

    /** The biome the generator puts at a block, no chunk loaded: asked by block on 26.4, by 4-block cell before. */
    public static Holder<Biome> biomeAt(ServerLevel level, int x, int y, int z) {
        return level.getUncachedBiome(x, y, z);
    }

    /** The height of the generator's terrain in a column: getBaseHeight up to 26.3, getFirstFreeHeight on 26.4. */
    public static int surfaceHeight(ChunkGenerator generator, int x, int z, Heightmap.Types heightmap,
        ServerLevel level, RandomState random) {
        return generator.getFirstFreeHeight(x, z, heightmap, level, random);
    }

    /** Whether flowing water or lava is falling: the FALLING property up to 26.3, FluidState.isFalling on 26.4. */
    public static boolean isFalling(FluidState fluid) {
        return fluid.isFalling();
    }

    /** Whether the first-person hands are drawn this frame: the hands render state from 26.3, the player before. */
    public static boolean firstPersonHandsShown(Minecraft minecraft) {
        return minecraft.gameRenderer.gameRenderState().levelRenderState.playerRenderState.hasPlayer;
    }

    /**
     * The stack a first-person hand is drawn with, null when there is none: kept in the hands render state from 26.3,
     * in ItemInHandRenderer on 26.2. After a slot change it is the previous stack while that lowers out of view.
     */
    public static @Nullable ItemStack firstPersonHandItem(Minecraft minecraft, boolean mainHand) {
        var hands = minecraft.gameRenderer.gameRenderState().levelRenderState.playerRenderState.firstPersonHandsAndItems;
        return mainHand ? hands.mainHandItem : hands.offHandItem;
    }

    /**
     * How far vanilla has lowered the first-person item in a hand, 0 in place to 1 out of view. From 26.3 the hands
     * render state also scales the lowering of a swap; 26.2 lowers by the hand's height alone.
     */
    public static float firstPersonHandDrop(Minecraft minecraft, boolean mainHand, float partialTicks) {
        var hands = minecraft.gameRenderer.gameRenderState().levelRenderState.playerRenderState.firstPersonHandsAndItems;
        return mainHand
            ? hands.mainHandSwapScale * (1.0f - Mth.lerp(partialTicks, hands.oldMainHandHeight, hands.mainHandHeight))
            : hands.offHandSwapScale * (1.0f - Mth.lerp(partialTicks, hands.oldOffHandHeight, hands.offHandHeight));
    }

    /** Whether a packet pushes this player: a push is a packet of its own since 26.4, before it came with others. */
    public static boolean pushes(net.minecraft.network.protocol.Packet<?> packet,
        net.minecraft.client.player.LocalPlayer player) {
        return packet instanceof net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket motion
                && motion.id() == player.getId()
            || packet instanceof net.minecraft.network.protocol.game.ClientboundAddEntityMotionPacket push
                && push.id() == player.getId();
    }

    /** Whether a packet is only a gesture (a swung arm, the sparks of a hit); a swing has its own since 26.3. */
    public static boolean isSwing(net.minecraft.network.protocol.Packet<?> packet) {
        // Waking up changes how the player stands.
        return packet instanceof net.minecraft.network.protocol.game.ClientboundSwingAnimationPacket
            || packet instanceof net.minecraft.network.protocol.game.ClientboundAnimatePacket gesture
                && gesture.getAction() != net.minecraft.network.protocol.game.ClientboundAnimatePacket.WAKE_UP;
    }

    /** Tells the server where the player is, as after its tick; before 26.3 the tick itself does. */
    public static void sendChanges(net.minecraft.client.player.LocalPlayer player) {
        player.sendChanges();
    }

    /** A resource's text; Resource has a method for it since 26.3. */
    public static String text(net.minecraft.server.packs.resources.Resource resource) throws java.io.IOException {
        return resource.readAllAsString();
    }

    /** How far this frame is from one tick to the next in the world, which the render state holds since 26.3. */
    public static float worldPartialTicks(net.minecraft.client.renderer.state.level.LevelRenderState level) {
        return level.worldPartialTicks;
    }

    /** The colour of the sky's light at the camera; a vector since 26.3, and one number before. */
    public static Vector3fc skyLightColor(net.minecraft.client.Minecraft minecraft, float partialTicks) {
        return minecraft.gameRenderer.mainCamera().attributeProbe().getValue(EnvironmentAttributes.SKY_LIGHT_COLOR, partialTicks);
    }

    /** The colour of the light there is without any, at the camera; as skyLightColor. */
    public static Vector3fc ambientLightColor(net.minecraft.client.Minecraft minecraft, float partialTicks) {
        return minecraft.gameRenderer.mainCamera().attributeProbe().getValue(EnvironmentAttributes.AMBIENT_LIGHT_COLOR, partialTicks);
    }

    /** Has the sky below the horizon drawn dark, as over the void; before 26.4 it is a disc and has no angles. */
    public static void darkBelow(net.minecraft.client.renderer.state.level.LevelRenderState level) {
        level.skyRenderState.hasSkyOccluder = true;
        level.skyRenderState.occluderStartAngle = -1.0f;
        level.skyRenderState.occluderEndAngle = -8.0f;
    }
}
