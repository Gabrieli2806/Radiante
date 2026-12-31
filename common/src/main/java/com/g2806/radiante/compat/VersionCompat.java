package com.g2806.radiante.compat;

import com.g2806.radiante.client.gui.RadianteDebugEntries;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vulkan.VulkanConst;
import java.nio.file.Path;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.joml.Vector3f;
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
 * This is the one for Minecraft 26.2.
 */
public final class VersionCompat {

    /** The resource pack format of this Minecraft version: 88 on 26.2, 97 on 26.3, 100 on 26.4. */
    public static final int RESOURCE_PACK_FORMAT = 88;

    private VersionCompat() {
    }

    // ---- window and input ----

    /** Lets the window answer the system while the render thread is busy: GLFW's poll on 26.2, SDL's pump since. */
    public static void pumpWindowEvents() {
        org.lwjgl.glfw.GLFW.glfwPollEvents();
    }

    /**
     * Puts the cursor at a point of the window, in its pixels, and tells the game it is there, so the next movement
     * is counted from that point (GLFW's cursor position on 26.2, SDL's warp since).
     */
    public static void warpCursor(net.minecraft.client.Minecraft minecraft, double x, double y) {
        org.lwjgl.glfw.GLFW.glfwSetCursorPos(minecraft.getWindow().handle(), x, y);
        var mouse = (com.g2806.radiante.mixin.gui.MouseHandlerAccessor) minecraft.mouseHandler;
        mouse.radiante$setX(x);
        mouse.radiante$setY(y);
    }

    /** Shows or hides the cursor over the window, leaving it where it is. */
    public static void showCursor(boolean shown) {
        org.lwjgl.glfw.GLFW.glfwSetInputMode(net.minecraft.client.Minecraft.getInstance().getWindow().handle(),
            org.lwjgl.glfw.GLFW.GLFW_CURSOR,
            shown ? org.lwjgl.glfw.GLFW.GLFW_CURSOR_NORMAL : org.lwjgl.glfw.GLFW.GLFW_CURSOR_HIDDEN);
    }

    /** Whether a key is held: 26.2 asks it of the window, later versions of the keyboard as a whole. */
    public static boolean isKeyDown(int key) {
        return InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), key);
    }

    /**
     * A key press as a screen receives it: 26.2 carries GLFW's scancode for the key, asked of GLFW; later versions
     * carry {@code sdlCode}, and 26.4 also whether the press is a repeat.
     */
    public static KeyEvent keyEvent(int key, int sdlCode, int modifiers) {
        return new KeyEvent(key, org.lwjgl.glfw.GLFW.glfwGetKeyScancode(key), modifiers);
    }

    /** Opens a folder in the system's file manager: Util's platform on 26.2, Blaze3D since. */
    public static void openFolder(Path folder) {
        Util.getPlatform().openPath(folder);
    }

    // ---- screens ----

    /** A textured quad of the GUI, through RenderPipelines.GUI_TEXTURED up to 26.3 and GuiPipeline.TEXTURED on 26.4. */
    public static void blit(GuiGraphicsExtractor graphics, Identifier texture, int x, int y, float u, float v,
        int width, int height, int textureWidth, int textureHeight) {
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, u, v, width, height, textureWidth, textureHeight);
    }

    /** As the shorter blit, of a region of the texture scaled to the quad; the same pipeline difference. */
    public static void blit(GuiGraphicsExtractor graphics, Identifier texture, int x, int y, float u, float v,
        int width, int height, int regionWidth, int regionHeight, int textureWidth, int textureHeight) {
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, u, v, width, height, regionWidth, regionHeight,
            textureWidth, textureHeight);
    }

    /** A sprite of any atlas (a block's texture), tinted by argb; the same pipeline difference as blit. */
    public static void blitAtlasSprite(GuiGraphicsExtractor graphics,
        net.minecraft.client.renderer.texture.TextureAtlasSprite sprite, int x, int y, int width, int height, int argb) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, width, height, argb);
    }

    /** A sprite of the GUI atlas; the same pipeline difference as blit. */
    public static void blitSprite(GuiGraphicsExtractor graphics, Identifier sprite, int x, int y, int width,
        int height) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, width, height);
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
        public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            super.extractRenderState(graphics, mouseX, mouseY, partialTick);
            extractContents(graphics, mouseX, mouseY);
        }

        @Override
        public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            if (!extractOwnBackground(graphics)) {
                super.extractBackground(graphics, mouseX, mouseY, partialTick);
            }
            extractBehindWidgets(graphics);
        }
    }

    /**
     * Radiante's lines of the debug screen: registered by the mod up to 26.3; on 26.4 they are a registry Minecraft
     * fills at bootstrap (DebugScreenEntriesMixin) and there is nothing left to do here.
     */
    public static void registerDebugEntries() {
        RadianteDebugEntries.register();
    }

    /**
     * A narratable element whose priority does not depend on what asked for it. 26.4 says what set the narration off
     * (the mouse, the keyboard, the game); before, nothing was passed.
     */
    public abstract static class Narratable implements NarratableEntry {

        protected abstract NarratableEntry.NarrationPriority priority();

        @Override
        public NarratableEntry.NarrationPriority narrationPriority() {
            return priority();
        }
    }

    // ---- textures ----

    /**
     * Registers a texture made of an image. True when the texture owns the image from here on and closes it with
     * itself (a DynamicTexture, up to 26.3); false when the pixels were copied and the image is still the caller's to
     * close (26.4's TextureResources).
     */
    public static boolean registerImageTexture(Identifier id, Supplier<String> label, NativeImage image) {
        DynamicTexture texture = new DynamicTexture(label, image);
        Minecraft.getInstance().getTextureManager().register(id, texture);
        return true;
    }

    /** Releases a texture of registerImageTexture: taken off the texture manager, which closes it up to 26.3. */
    public static void releaseImageTexture(@Nullable Identifier id) {
        if (id != null) {
            Minecraft.getInstance().getTextureManager().release(id);
        }
    }

    /** An atlas's GPU image, which has to exist: the atlas hands it out itself up to 26.3, through a view on 26.4. */
    public static GpuTexture gpuTexture(TextureAtlas atlas) {
        return atlas.getTexture();
    }

    /** An atlas's GPU image, or null before it has one; asking throws then, on every version. */
    public static @Nullable GpuTexture gpuTextureOrNull(TextureAtlas atlas) {
        return gpuTextureOrNull((AbstractTexture) atlas);
    }

    /**
     * The GPU image of the texture registered under a name, or null without one: the texture manager holds
     * AbstractTextures up to 26.3 and TextureHandles, with a view in between, on 26.4.
     */
    public static @Nullable GpuTexture gpuTextureOrNull(Identifier location) {
        AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(location);
        return texture == null ? null : gpuTextureOrNull(texture);
    }

    private static @Nullable GpuTexture gpuTextureOrNull(AbstractTexture texture) {
        try {
            return texture.getTexture();
        } catch (IllegalStateException notCreatedYet) {
            return null;
        }
    }

    /** Whether the texture registered under a name has one channel, as a font page without colour; as above. */
    public static boolean isSingleChannelTexture(Identifier location) {
        AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(location);
        return texture != null && texture.getTexture() != null
            && texture.getTexture().getFormat() == GpuFormat.R8_UNORM;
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
        return sky.shouldRenderDarkDisc;
    }

    /** A sign's writing on its front: picked by a boolean on 26.2, by a SignTextSlot since. */
    public static SignText signFrontText(SignBlockEntity sign) {
        return sign.getText(true);
    }

    /** A sign's writing on its back; as signFrontText. */
    public static SignText signBackText(SignBlockEntity sign) {
        return sign.getText(false);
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
        return instance.getColor(vertex);
    }

    /** Scales a block quad's shading: its brightness on 26.4, its vertex colours before. */
    public static void scaleQuadShade(QuadInstance instance, float scale) {
        instance.scaleColor(scale);
    }

    /**
     * What the fluid renderer writes a fluid's faces to. 26.4 hands each face over as a quad with its tint, brightness
     * and light; before, it asked for a vertex consumer per layer and wrote the vertices itself: the one writers gives.
     */
    public static FluidRenderer.Output fluidOutput(Function<ChunkSectionLayer, ? extends VertexConsumer> writers) {
        return writers::apply;
    }

    public static float faceShade(CardinalLighting cardinal, BakedQuad quad) {
        return quad.materialInfo().shade() ? cardinal.byFace(quad.direction()) : cardinal.up();
    }

    /** The power of redstone dust: the block's class is RedStoneWireBlock on 26.2, RedstoneWireBlock since. */
    public static int redstoneWirePower(BlockState dust) {
        return dust.getValue(RedStoneWireBlock.POWER);
    }

    /** The dappled forest, for a table of biomes: Minecraft has it since 26.3, and 26.2 gets an empty list. */
    @SuppressWarnings("unchecked")
    public static ResourceKey<Biome>[] dappledForest() {
        return new ResourceKey[0];
    }

    /**
     * A biome's fog colour, or {@code unchanged} (the overworld's) where the biome leaves it alone: a packed RGB
     * on 26.2, a vector since.
     */
    public static Vector3fc biomeFogColor(Biome biome, Vector3fc unchanged) {
        int fogRgb = biome.getAttributes().applyModifier(EnvironmentAttributes.FOG_COLOR, 0xC0D8FF);
        return new Vector3f(ARGB.redFloat(fogRgb), ARGB.greenFloat(fogRgb), ARGB.blueFloat(fogRgb));
    }

    /** The biome the generator puts at a block, no chunk loaded: asked by block on 26.4, by 4-block cell before. */
    public static Holder<Biome> biomeAt(ServerLevel level, int x, int y, int z) {
        return level.getUncachedNoiseBiome(x >> 2, y >> 2, z >> 2);
    }

    /** The height of the generator's terrain in a column: getBaseHeight up to 26.3, getFirstFreeHeight on 26.4. */
    public static int surfaceHeight(ChunkGenerator generator, int x, int z, Heightmap.Types heightmap,
        ServerLevel level, RandomState random) {
        return generator.getBaseHeight(x, z, heightmap, level, random);
    }

    /** Whether flowing water or lava is falling: the FALLING property up to 26.3, FluidState.isFalling on 26.4. */
    public static boolean isFalling(FluidState fluid) {
        return fluid.getValue(FlowingFluid.FALLING);
    }

    /** Whether the first-person hands are drawn this frame: the hands render state from 26.3, the player before. */
    public static boolean firstPersonHandsShown(Minecraft minecraft) {
        return minecraft.player != null;
    }

    /**
     * The stack a first-person hand is drawn with, null when there is none: kept in the hands render state from 26.3,
     * in ItemInHandRenderer on 26.2. After a slot change it is the previous stack while that lowers out of view.
     */
    public static @Nullable ItemStack firstPersonHandItem(Minecraft minecraft, boolean mainHand) {
        var hands = (com.g2806.radiante.mixin.render.ItemInHandRendererAccessor) minecraft.gameRenderer.itemInHandRenderer;
        return mainHand ? hands.radiante$mainHandItem() : hands.radiante$offHandItem();
    }

    /**
     * How far vanilla has lowered the first-person item in a hand, 0 in place to 1 out of view. From 26.3 the hands
     * render state also scales the lowering of a swap; 26.2 lowers by the hand's height alone.
     */
    public static float firstPersonHandDrop(Minecraft minecraft, boolean mainHand, float partialTicks) {
        var hands = (com.g2806.radiante.mixin.render.ItemInHandRendererAccessor) minecraft.gameRenderer.itemInHandRenderer;
        return mainHand
            ? 1.0f - Mth.lerp(partialTicks, hands.radiante$oMainHandHeight(), hands.radiante$mainHandHeight())
            : 1.0f - Mth.lerp(partialTicks, hands.radiante$oOffHandHeight(), hands.radiante$offHandHeight());
    }

    /** Whether a packet pushes this player: a push is a packet of its own since 26.4, before it came with others. */
    public static boolean pushes(net.minecraft.network.protocol.Packet<?> packet,
        net.minecraft.client.player.LocalPlayer player) {
        return packet instanceof net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket motion
                && motion.id() == player.getId()
            || packet instanceof net.minecraft.network.protocol.game.ClientboundExplodePacket blast
                && blast.playerKnockback().isPresent();
    }

    /** Whether a packet is only a gesture (a swung arm, the sparks of a hit); a swing has its own since 26.3. */
    public static boolean isSwing(net.minecraft.network.protocol.Packet<?> packet) {
        // Waking up changes how the player stands.
        return packet instanceof net.minecraft.network.protocol.game.ClientboundAnimatePacket gesture
            && gesture.getAction() != net.minecraft.network.protocol.game.ClientboundAnimatePacket.WAKE_UP;
    }

    /** Tells the server where the player is, as after its tick; before 26.3 the tick itself does. */
    public static void sendChanges(net.minecraft.client.player.LocalPlayer player) {
        if (!player.isPassenger()) {
            ((com.g2806.radiante.mixin.world.LocalPlayerInvoker) player).radiante$sendPosition();
        }
    }

    /** A resource's text; Resource has a method for it since 26.3. */
    public static String text(net.minecraft.server.packs.resources.Resource resource) throws java.io.IOException {
        try (java.io.BufferedReader reader = resource.openAsReader()) {
            return org.apache.commons.io.IOUtils.toString(reader);
        }
    }

    /** How far this frame is from one tick to the next in the world, which the render state holds since 26.3. */
    public static float worldPartialTicks(net.minecraft.client.renderer.state.level.LevelRenderState level) {
        return com.g2806.radiante.client.render.PlayerFrame.worldPartialTicks();
    }

    /** The colour of the sky's light at the camera; a vector since 26.3, and one number before. */
    public static Vector3fc skyLightColor(net.minecraft.client.Minecraft minecraft, float partialTicks) {
        int rgb = minecraft.gameRenderer.mainCamera().attributeProbe().getValue(EnvironmentAttributes.SKY_LIGHT_COLOR, partialTicks);
        return new Vector3f((rgb >> 16 & 255) / 255.0f, (rgb >> 8 & 255) / 255.0f, (rgb & 255) / 255.0f);
    }

    /** The colour of the light there is without any, at the camera; as skyLightColor. */
    public static Vector3fc ambientLightColor(net.minecraft.client.Minecraft minecraft, float partialTicks) {
        int rgb = minecraft.gameRenderer.mainCamera().attributeProbe().getValue(EnvironmentAttributes.AMBIENT_LIGHT_COLOR, partialTicks);
        return new Vector3f((rgb >> 16 & 255) / 255.0f, (rgb >> 8 & 255) / 255.0f, (rgb & 255) / 255.0f);
    }

    /** Has the sky below the horizon drawn dark, as over the void; before 26.4 it is a disc and has no angles. */
    public static void darkBelow(net.minecraft.client.renderer.state.level.LevelRenderState level) {
        level.skyRenderState.shouldRenderDarkDisc = true;
    }
}
