package com.g2806.radiante.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.textures.GpuTexture;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.g2806.radiante.mixin.render.ModelPartAccessor;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.gizmos.DrawableGizmoPrimitives;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.client.model.geom.builders.UVPair;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/**
 * Turns Minecraft's deferred entity submissions into ray tracing geometry. Minecraft collects them into
 * {@code SubmitNodeStorage} and replays them into vertex buffers later; the renderer instead needs the
 * geometry per entity, so every submission is expanded here as it arrives.
 */
public class EntityCollector implements SubmitNodeCollector {

    private static final Direction[] DIRECTIONS = Direction.values();


    /** How far world text is lifted off the surface it is written on, in blocks. */
    private static final float TEXT_SURFACE_OFFSET = 0.003f;

    private final Map<RenderType, PBRVertexWriter> writers = new LinkedHashMap<>();
    /**
     * 26.2 port: where each model's first submission for this entity went (its base layer). 26.2 has no render types
     * that carry the glint alongside the base texture; it draws the glint as a second pass over the same model
     * (armor, trident, shield - with banner patterns submitted in between), so that pass switches the glint on for
     * those vertices, as main's combined glint render types write them.
     */
    private record BaseLayer(PBRVertexWriter writer, int start, int end) {
    }

    private final java.util.Map<Object, BaseLayer> baseLayers = new java.util.IdentityHashMap<>();
    private final java.util.Set<Object> glintedModelsThisFrame =
        java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private final java.util.Set<Object> glintedModelsLastFrame =
        java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    /** Extra glow the current entity gives off whatever layer it is drawn with, such as a glow item frame. */
    private float entityEmission;
    private int colorOverride;
    private int colorTint = 0xFFFFFF;
    private boolean held;
    private boolean heldGlass;
    private boolean leftHeldLight;
    private boolean rightHeldLight;
    private boolean groundPointLight;
    private final org.joml.Vector3f lightMinimum = new org.joml.Vector3f();
    private final org.joml.Vector3f lightMaximum = new org.joml.Vector3f();
    private final List<QuadParticleRenderState> particleGroups = new ArrayList<>();
    /** Debug gizmo groups (F3+B hitboxes, F3+G chunk borders, ...) since the last drain; see drainGizmoGroups. */
    private final List<DrawableGizmoPrimitives.Group> gizmoGroups = new ArrayList<>();
    private final List<PBRVertexWriter> pool = new ArrayList<>();
    private final QuadInstance quadInstance = new QuadInstance();
    private @Nullable ModelBlockRenderer movingBlockRenderer;
    /** Layers written by name tags; traced as overlay geometry that casts no shadow. */
    private final java.util.Set<RenderType> nameTagLayers = new java.util.HashSet<>();
    private boolean collectingNameTag;
    /** Name tags are dropped: the player's own model in first person carries one when a mod forces it on. */
    private boolean skipNameTags;
    private boolean rigidInstancing;
    private final List<RigidPartInstance> rigidPool = new ArrayList<>();
    private int rigidCount;
    private int used;
    /** How many times each model has been submitted for the current entity; see submitModel. */
    private final java.util.Map<Object, Integer> modelLayers = new java.util.IdentityHashMap<>();
    /** Each model of the entity by the order it was first submitted in: the body 0, its equipment after it. */
    private final java.util.Map<Object, Integer> modelOrder = new java.util.IdentityHashMap<>();
    private record DeferredModel<S>(ModelFeatureRenderer.Submit<S> submit, int layer, boolean hasUvMapping,
                                    boolean waterMask, boolean nameTag,
                                    ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay,
                                    net.minecraft.resources.@Nullable Identifier glintTexture) {
    }
    private final List<DeferredModel<?>> deferredModels = new ArrayList<>();
    private final PoseStack deferredPoseStack = new PoseStack();
    private boolean flushingDeferred;
    /** Blocks per layer: enough for the tracer to tell the surfaces apart, too little to see. */
    private static final float LAYER_OFFSET = 0.002f;
    /** How far a boat's water patch is raised above the water line, in blocks. */
    private static final float WATER_MASK_LIFT = 0.06f;

    static final class RigidPartInstance {
        int partSalt;
        final float[] transform = new float[12];
        final List<EntityManager.PendingLayer> layers = new ArrayList<>(2);

        void reset(int partSalt, float m00, float m10, float m20, float m30, float m01, float m11, float m21, float m31,
                   float m02, float m12, float m22, float m32) {
            this.partSalt = partSalt;
            this.transform[0] = m00;
            this.transform[1] = m10;
            this.transform[2] = m20;
            this.transform[3] = m30;
            this.transform[4] = m01;
            this.transform[5] = m11;
            this.transform[6] = m21;
            this.transform[7] = m31;
            this.transform[8] = m02;
            this.transform[9] = m12;
            this.transform[10] = m22;
            this.transform[11] = m32;
            this.layers.clear();
        }

        boolean sameTransform(float m00, float m10, float m20, float m30, float m01, float m11, float m21, float m31,
                              float m02, float m12, float m22, float m32) {
            final float eps = 1.0e-6f;
            return Math.abs(this.transform[0] - m00) <= eps
                && Math.abs(this.transform[1] - m10) <= eps
                && Math.abs(this.transform[2] - m20) <= eps
                && Math.abs(this.transform[3] - m30) <= eps
                && Math.abs(this.transform[4] - m01) <= eps
                && Math.abs(this.transform[5] - m11) <= eps
                && Math.abs(this.transform[6] - m21) <= eps
                && Math.abs(this.transform[7] - m31) <= eps
                && Math.abs(this.transform[8] - m02) <= eps
                && Math.abs(this.transform[9] - m12) <= eps
                && Math.abs(this.transform[10] - m22) <= eps
                && Math.abs(this.transform[11] - m32) <= eps;
        }
    }

    /** Drops the geometry of the previous entity, keeping the buffers for reuse. */
    public void reset() {
        this.modelLayers.clear();
        this.modelOrder.clear();
        this.deferredModels.clear();
        this.flushingDeferred = false;
        this.writers.clear();
        this.baseLayers.clear();
        this.nameTagLayers.clear();
        this.used = 0;
        this.rigidCount = 0;
        this.rigidInstancing = false;
        this.entityEmission = 0.0f;
        this.colorOverride = 0;
        this.colorTint = 0xFFFFFF;
        this.held = false;
        this.heldGlass = false;
        this.leftHeldLight = false;
        this.rightHeldLight = false;
        this.groundPointLight = false;
        this.skipNameTags = false;
    }

    public void nextFrame() {
        this.glintedModelsLastFrame.clear();
        this.glintedModelsLastFrame.addAll(this.glintedModelsThisFrame);
        this.glintedModelsThisFrame.clear();
    }

    /** Enables per-ModelPart cached BLAS instancing for articulated entities. */
    public void rigidInstancing(boolean enabled) {
        this.rigidInstancing = enabled;
    }

    int rigidPartCount() {
        flushDeferredModels();
        return this.rigidCount;
    }

    RigidPartInstance rigidPart(int index) {
        return this.rigidPool.get(index);
    }

    /**
     * Leaves out the name tags of what is collected from here on, until the next reset. Minecraft never shows your own
     * name tag (it draws no model of you in first person at all), but a mod can force it on, and it then floated
     * round the camera on the model Radiante adds for your shadow and reflections.
     */
    public void skipNameTags() {
        this.skipNameTags = true;
    }

    /** Marks everything collected from here on as held by the player; see PBRVertexWriter.held. */
    public void held(boolean held) {
        this.held = held;
    }

    /** Identifies only the local player's items already represented by the dedicated held lights. */
    public void heldLights(boolean left, boolean right) {
        this.leftHeldLight = left;
        this.rightHeldLight = right;
    }

    /** Dropped point-light items use one calibrated source rather than one emitter per rendered model copy. */
    public void groundPointLight(boolean enabled) {
        this.groundPointLight = enabled;
    }

    /** Uses the submitted model's centre, so the source follows its bobbing and rotation. */
    public void appendPointItemLight(net.minecraft.world.level.block.Block block) {
        flushDeferredModels();
        PBRVertexWriter target = null;
        this.lightMinimum.set(Float.POSITIVE_INFINITY);
        this.lightMaximum.set(Float.NEGATIVE_INFINITY);
        for (PBRVertexWriter writer : this.writers.values()) {
            if (writer.extendManagedLightBounds(this.lightMinimum, this.lightMaximum)) target = writer;
        }
        if (target != null && this.lightMinimum.isFinite() && this.lightMaximum.isFinite()) {
            BedrockPointLights.emitItem(block, (this.lightMinimum.x + this.lightMaximum.x) * 0.5f,
                (this.lightMinimum.y + this.lightMaximum.y) * 0.5f,
                (this.lightMinimum.z + this.lightMaximum.z) * 0.5f, target);
        }
    }

    /**
     * The player holds glass or a pane: its see-through layer is drawn as glass (seen through and tinted, as placed
     * glass is) instead of hit or missed at random by its alpha, which left a held pane full of noise.
     */
    public void heldGlass(boolean heldGlass) {
        this.heldGlass = heldGlass;
    }

    /** Multiplies the colour of everything collected from here on, and so the light it gives off. */
    public void colorTint(int colorTint) {
        this.colorTint = colorTint;
    }

    /** Paints everything collected from here on in one colour; the glowing effect's outline copy uses it. */
    public void colorOverride(int colorOverride) {
        this.colorOverride = colorOverride;
    }

    public Map<RenderType, PBRVertexWriter> layers() {
        flushDeferredModels();
        return this.writers;
    }

    public boolean isNameTagLayer(RenderType renderType) {
        return this.nameTagLayers.contains(renderType);
    }

    public boolean isEmpty() {
        flushDeferredModels();
        if (this.rigidCount > 0) {
            return false;
        }
        for (PBRVertexWriter writer : this.writers.values()) {
            if (writer.vertexCount() > 0) {
                return false;
            }
        }
        return true;
    }

    public void close() {
        for (PBRVertexWriter writer : this.pool) {
            writer.close();
        }
        this.pool.clear();
        this.writers.clear();
        this.used = 0;
    }

    /** 26.2's glint-only render types: drawn by vanilla as a second pass over the same geometry. */
    private static net.minecraft.resources.@Nullable Identifier glintPassTexture(RenderType renderType) {
        String name = ((com.g2806.radiante.mixin.render.RenderTypeAccessors.RenderTypeAccessor) (Object) renderType)
            .radiante$name();
        if (name == null) {
            return null;
        }
        return switch (name) {
            case "armor_entity_glint" -> net.minecraft.client.renderer.feature.ItemFeatureRenderer.ENCHANTED_GLINT_ARMOR;
            case "glint", "glint_translucent", "entity_glint" ->
                net.minecraft.client.renderer.feature.ItemFeatureRenderer.ENCHANTED_GLINT_ITEM;
            default -> null;
        };
    }

    protected PBRVertexWriter writer(RenderType renderType) {
        PBRVertexWriter writer = this.writers.get(renderType);
        if (writer != null) {
            return writer;
        }

        if (this.used == this.pool.size()) {
            this.pool.add(new PBRVertexWriter(1024));
        }
        writer = this.pool.get(this.used++);
        writer.reset();

        RenderTypeInfo info = RenderTypeInfo.of(renderType);
        writer.textureId(info.textureId())
            .glintTextureId(info.glintTextureId())
            .glintEnabled(info.isGlint())
            .alphaMode(info.alphaMode())
            .coordinate(NativeGeometry.COORDINATE_CAMERA)
            .albedoEmission((info.emission() + this.entityEmission) * emissionScale())
            .overlayEnabled(info.useOverlay())
            .computeQuadNormals(info.needsComputedNormals())
            .colorOverride(this.colorOverride)
            .colorTint(this.colorTint)
            .held(this.held)
            // Only the held block itself: the arm in the other hand is see-through too (its skin layer), and was
            // drawn as glass with it.
            .glass(this.held && this.heldGlass && info.isBlockAtlas()
                && (info.alphaMode() == PBRVertexWriter.ALPHA_MODE_TRANSPARENT
                    || info.alphaMode() == PBRVertexWriter.ALPHA_MODE_STOCHASTIC))
            .uvOffset(info.uOffset(), info.vOffset());
        this.writers.put(renderType, writer);
        return writer;
    }

    /**
     * Glowing entities (eyes, glow frames, end crystals, flames) follow the Block Emission slider like blocks do,
     * their constants being tuned at its default of 12.
     */
    private static float emissionScale() {
        return com.g2806.radiante.client.option.Options.emissionBrightness / 12.0f;
    }

    /**
     * Where what cannot be traced goes while this collector stands in for Minecraft's own (EntityManager's mod
     * submit capture): lines, outlines and gizmos are drawn over the world as before. Null otherwise.
     */
    private @Nullable SubmitNodeCollector forward;

    public void forward(@Nullable SubmitNodeCollector forward) {
        this.forward = forward;
    }

    /** Set before an entity is submitted; cleared with the collector. */
    public void entityEmission(float entityEmission) {
        this.entityEmission = entityEmission;
    }

    @Override
    public OrderedSubmitNodeCollector order(int order) {
        return this;
    }

    @Override
    public <S> void submitModel(Model<? super S> model, S state, PoseStack poseStack, RenderType renderType,
        int lightCoords, int overlayCoords, int tintedColor, @Nullable TextureAtlasSprite uvMapping, int outlineColor,
        ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay) {
        net.minecraft.resources.Identifier glintTexture = glintPassTexture(renderType);
        if (glintTexture != null) {
            // 26.2 port: the glint pass over a model already drawn glints that model's base vertices instead.
            this.glintedModelsThisFrame.add(model);
            ModelFeatureRenderer.Submit<S> glintSubmit = new ModelFeatureRenderer.Submit<>(renderType,
                poseStack.last().copy(), model, state, lightCoords, overlayCoords, tintedColor, uvMapping, null);
            this.deferredModels.add(new DeferredModel<>(glintSubmit, 0, false, false, this.collectingNameTag, null,
                glintTexture));
            return;
        }
        // An outline colour means the glowing effect. Vanilla still draws the model, and draws the silhouette on
        // top from a post effect this renderer does not run; dropping the submission made a glowing mob or player
        // disappear instead. The outline comes from a separate copy of the entity; see EntityManager.collect.
        // Every further submission of the same model (or same ModelPart via submitModelPart -> Model.Simple) for this
        // entity is a layer on top of the first (armor trims, sleeves, leather dye overlays, ETF emissive passes):
        // lift it a hair per layer so it is traced in front of the one below, as drawing order puts it in front.
        // A model submitted after another is on top of it as well: horse armor is a model of its own whose body is
        // the horse's body exactly (AbstractEquineModel.createBodyMesh inflates the body by its own 0.05 whatever
        // the armor asks for), and level with it the horse's body showed instead of the armor (#80).
        Object layerKey = model instanceof Model.Simple ? model.root() : model;
        Integer order = this.modelOrder.get(layerKey);
        if (order == null) {
            order = this.modelOrder.size();
            this.modelOrder.put(layerKey, order);
        }
        int layer = order + this.modelLayers.merge(layerKey, 1, Integer::sum) - 1;
        boolean waterMask = RenderTypeInfo.of(renderType).isWaterMask();
        ModelFeatureRenderer.Submit<S> submit = new ModelFeatureRenderer.Submit<>(renderType, poseStack.last().copy(),
            model, state, lightCoords, overlayCoords, tintedColor, uvMapping, null);
        this.deferredModels.add(new DeferredModel<>(submit, layer, uvMapping != null, waterMask,
            this.collectingNameTag, crumblingOverlay, null));
    }

    /**
     * Evaluates every model submitted during the entity's {@code submit} pass, matching vanilla's deferred
     * {@link ModelFeatureRenderer} order so animations applied on {@code LivingEntityRenderer.submit} (EMF, Punchy,
     * armor pose copy, held-item arm transforms) are complete before vertex emission runs.
     */
    public void flushDeferredModels() {
        if (this.flushingDeferred || this.deferredModels.isEmpty()) {
            return;
        }
        this.flushingDeferred = true;
        try {
            for (int i = 0; i < this.deferredModels.size(); i++) {
                flushOneDeferred(this.deferredModels.get(i));
            }
        } finally {
            this.deferredModels.clear();
            this.flushingDeferred = false;
        }
    }

    private <S> void flushOneDeferred(DeferredModel<S> entry) {
        ModelFeatureRenderer.Submit<S> submit = entry.submit();
        if (entry.glintTexture() != null) {
            BaseLayer base = this.baseLayers.get(submit.model());
            if (base != null) {
                base.writer().glintRange(base.start(), base.end(), TextureTracker.idOf(entry.glintTexture()));
            }
            return;
        }
        boolean prevNameTag = this.collectingNameTag;
        this.collectingNameTag = entry.nameTag();
        try {
            if (!entry.hasUvMapping() && entry.crumblingOverlay() == null
                && !this.glintedModelsLastFrame.contains(submit.model())
                && !this.glintedModelsThisFrame.contains(submit.model())
                && !com.g2806.radiante.client.compat.emfetf.EmfEtfCompat.shouldUseFeaturePipeline(submit.model())) {
                this.deferredPoseStack.setIdentity();
                this.deferredPoseStack.last().set(submit.pose());
                if (trySubmitRigidModel(submit.model(), submit.state(), this.deferredPoseStack, submit.renderType(),
                    entry.layer(), submit.lightCoords(), submit.overlayCoords(), submit.tintedColor())) {
                    return;
                }
            }
            PBRVertexWriter baseWriter = this.writer(submit.renderType());
            baseWriter.finish();
            int start = baseWriter.vertexCount();
            com.g2806.radiante.client.compat.emfetf.RadianteModelFeatureRenderer.INSTANCE.replay(
                this, submit, entry.layer(), entry.waterMask());
            baseWriter.finish();
            this.baseLayers.putIfAbsent(submit.model(), new BaseLayer(baseWriter, start, baseWriter.vertexCount()));
            if (entry.crumblingOverlay() != null) {
                this.deferredPoseStack.setIdentity();
                this.deferredPoseStack.last().set(submit.pose());
                this.submitCrumblingOverlay(submit.model(), submit.state(), this.deferredPoseStack, submit.renderType(),
                    submit.lightCoords(), submit.overlayCoords(), submit.tintedColor(), entry.crumblingOverlay());
            }
        } finally {
            for (PBRVertexWriter w : this.writers.values()) {
                w.layerOffset(0.0f);
            }
            this.collectingNameTag = prevNameTag;
        }
    }

    /** Supplies the {@link VertexConsumer} for {@link com.g2806.radiante.client.compat.emfetf.RadianteModelFeatureRenderer}. */
    public VertexConsumer featureVertexConsumer(RenderType renderType, int layer, boolean waterMask) {
        if (this.collectingNameTag) {
            this.nameTagLayers.add(renderType);
        }
        PBRVertexWriter writer = this.writer(renderType);
        writer.layerOffset(layer * LAYER_OFFSET);
        if (waterMask) {
            // A boat's water patch sits at the water line, level with the water surface around it. Rays have to
            // meet the patch before the water to know they are inside the boat (see world/water_mask.rchit), so
            // it is lifted a little; nothing of it is ever drawn.
            return new VertexConsumerWrapper(writer) {
                @Override
                public VertexConsumer addVertex(float x, float y, float z) {
                    return super.addVertex(x, y + WATER_MASK_LIFT, z);
                }
            };
        }
        return writer;
    }

    private <S> boolean trySubmitRigidModel(Model<? super S> model, S state, PoseStack poseStack,
        RenderType renderType, int layer, int lightCoords, int overlayCoords, int tintedColor) {
        if (!this.rigidInstancing || this.held || this.groundPointLight || this.collectingNameTag) {
            return false;
        }
        RenderTypeInfo info = RenderTypeInfo.of(renderType);
        if (info.isWaterMask() || info.isGlint() || info.uOffset() != 0.0f || info.vOffset() != 0.0f
            || info.groupName().startsWith("text")) {
            return false;
        }
        model.setupAnim(state);
        float layerOffset = layer * LAYER_OFFSET;
        float effectiveEmission = (info.emission() + this.entityEmission) * emissionScale();
        walkRigidPart(model.root(), poseStack, renderType, info, layer, layerOffset, effectiveEmission,
            lightCoords, overlayCoords, tintedColor);
        return true;
    }

    private void walkRigidPart(ModelPart part, PoseStack poseStack, RenderType renderType, RenderTypeInfo info,
        int layer, float layerOffset, float effectiveEmission, int lightCoords, int overlayCoords, int tintedColor) {
        if (!part.visible) {
            return;
        }
        ModelPartAccessor access = (ModelPartAccessor) (Object) part;
        List<ModelPart.Cube> cubes = access.radiante$cubes();
        Map<String, ModelPart> children = access.radiante$children();
        if (cubes.isEmpty() && children.isEmpty()) {
            return;
        }
        poseStack.pushPose();
        part.translateAndRotate(poseStack);
        if (!part.skipDraw && !cubes.isEmpty()) {
            emitRigidCubes(part, cubes, poseStack.last(), renderType, info, layer, layerOffset, effectiveEmission,
                lightCoords, overlayCoords, tintedColor);
        }
        for (ModelPart child : children.values()) {
            walkRigidPart(child, poseStack, renderType, info, layer, layerOffset, effectiveEmission, lightCoords,
                overlayCoords, tintedColor);
        }
        poseStack.popPose();
    }

    private void emitRigidCubes(ModelPart part, List<ModelPart.Cube> cubes, PoseStack.Pose pose,
        RenderType renderType, RenderTypeInfo info, int layer, float layerOffset, float effectiveEmission,
        int lightCoords, int overlayCoords, int tintedColor) {
        Matrix4fc m = pose.pose();
        float m00 = m.m00(), m10 = m.m10(), m20 = m.m20(), m30 = m.m30();
        float m01 = m.m01(), m11 = m.m11(), m21 = m.m21(), m31 = m.m31();
        float m02 = m.m02(), m12 = m.m12(), m22 = m.m22(), m32 = m.m32();
        if (!Float.isFinite(m30) || !Float.isFinite(m31) || !Float.isFinite(m32)) {
            return;
        }
        float det = m00 * (m11 * m22 - m21 * m12)
            - m10 * (m01 * m22 - m21 * m02)
            + m20 * (m01 * m12 - m11 * m02);
        if (!Float.isFinite(det) || Math.abs(det) <= 1.0e-8f) {
            return;
        }
        if (det < 0.0f) {
            // Negative-determinant (mirrored) scale would invert gl_WorldToObject3x4EXT's normal transpose; expand on CPU.
            PBRVertexWriter fallback = this.writer(renderType);
            fallback.layerOffset(layerOffset);
            for (int i = 0, n = cubes.size(); i < n; i++) {
                cubes.get(i).compile(pose, fallback, lightCoords, overlayCoords, tintedColor);
            }
            fallback.layerOffset(0.0f);
            return;
        }

        EntityManager.PendingLayer baked = RigidPartCache.getOrBake(part, cubes, info, layer, layerOffset,
            effectiveEmission, overlayCoords, tintedColor, this.colorOverride, this.colorTint);
        if (baked == null) {
            return;
        }

        for (int i = 0; i < this.rigidCount; i++) {
            RigidPartInstance existing = this.rigidPool.get(i);
            if (existing.sameTransform(m00, m10, m20, m30, m01, m11, m21, m31, m02, m12, m22, m32)) {
                existing.layers.add(baked);
                return;
            }
        }

        if (this.rigidCount == this.rigidPool.size()) {
            this.rigidPool.add(new RigidPartInstance());
        }
        int salt = uniquePartSalt(part);
        RigidPartInstance created = this.rigidPool.get(this.rigidCount++);
        created.reset(salt, m00, m10, m20, m30, m01, m11, m21, m31, m02, m12, m22, m32);
        created.layers.add(baked);
    }

    private int uniquePartSalt(ModelPart part) {
        int salt = System.identityHashCode(part) * 0x9E3779B1 ^ 0x517CC1B7;
        while (salt == 0 || salt == EntityManager.NAME_TAG_ID_SALT || salt == EntityManager.GLOW_OUTLINE_ID_SALT
            || isSaltUsed(salt)) {
            salt += 0x9E3779B9;
        }
        return salt;
    }

    private boolean isSaltUsed(int salt) {
        for (int i = 0; i < this.rigidCount; i++) {
            if (this.rigidPool.get(i).partSalt == salt) {
                return true;
            }
        }
        return false;
    }

    private <S> void submitCrumblingOverlay(Model<? super S> model, S state, PoseStack poseStack,
        RenderType renderType, int lightCoords, int overlayCoords, int tintedColor,
        ModelFeatureRenderer.CrumblingOverlay crumblingOverlay) {
        // A block entity being mined: its model again, with the destroy-stage texture projected onto it.
        if (crumblingOverlay == null) {
            return;
        }
        PBRVertexWriter writer = this.crumblingWriter(crumblingOverlay.progress());
        model.setupAnim(state);
        model.renderToBuffer(poseStack,
            new com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator(writer, crumblingOverlay.cameraPose(), 1.0f),
            lightCoords, overlayCoords, -1);
    }

    /**
     * The destroy-stage layer. Vanilla multiplies it onto the block at twice its value, so its mid-grey texels leave
     * the block alone and only the dark ones darken it. A tracer has no destination colour to multiply; the decal
     * alpha mode keeps a crack texel in proportion to how much it would darken, which reads the same.
     */
    private PBRVertexWriter crumblingWriter(int progress) {
        RenderType renderType = ModelBakery.DESTROY_TYPES.get(Math.clamp(progress, 0, ModelBakery.DESTROY_TYPES.size() - 1));
        return this.writer(renderType).alphaMode(PBRVertexWriter.ALPHA_MODE_DECAL);
    }

    @Override
    public void submitBlockModel(PoseStack poseStack, RenderType renderType, List<BlockStateModelPart> parts,
        int[] tintLayers, int lightCoords, int overlayCoords, int outlineColor) {


        PBRVertexWriter buffer = this.writer(renderType);
        this.quadInstance.setLightCoords(lightCoords);
        this.quadInstance.setOverlayCoords(overlayCoords);
        for (BlockStateModelPart part : parts) {
            for (Direction direction : DIRECTIONS) {
                putQuads(part.getQuads(direction), poseStack, tintLayers, buffer, this.quadInstance);
            }
            putQuads(part.getQuads(null), poseStack, tintLayers, buffer, this.quadInstance);
        }

    }

    /**
     * Paintings reach the renderer through submitCustomGeometry and come out right; item frames go through the
     * baked quad helper and come out invisible. The two differ only in who writes the vertices, so block model
     * quads are expanded here the same way the custom geometry path writes them, by hand.
     */
    private static void putQuads(List<BakedQuad> quads, PoseStack poseStack, int[] tintLayers,
        VertexConsumer buffer, QuadInstance quadInstance) {
        PoseStack.Pose pose = poseStack.last();
        Vector3f position = new Vector3f();
        for (BakedQuad quad : quads) {
            int tintIndex = quad.materialInfo().tintIndex();
            int color = tintIndex >= 0 && tintIndex < tintLayers.length
                ? ARGB.opaque(tintLayers[tintIndex])
                : -1;
            Vector3fc unitNormal = quad.direction().getUnitVec3f();
            Vector3f normal = pose.transformNormal(unitNormal, new Vector3f());
            int lightEmission = quad.materialInfo().lightEmission();

            for (int vertex = 0; vertex < 4; vertex++) {
                long packedUv = quad.packedUV(vertex);
                pose.pose().transformPosition(quad.position(vertex), position);
                buffer.addVertex(position.x(), position.y(), position.z())
                    .setColor(color)
                    .setUv(UVPair.unpackU(packedUv), UVPair.unpackV(packedUv))
                    .setOverlay(quadInstance.overlayCoords())
                    .setLight(quadInstance.getLightCoordsWithEmission(vertex, lightEmission))
                    .setNormal(normal.x(), normal.y(), normal.z());
            }
        }
    }

    @Override
    public void submitItem(PoseStack poseStack, ItemDisplayContext displayContext, int lightCoords,
        int overlayCoords, int outlineColor, int[] tintLayers, List<BakedQuad> quads,
        ItemStackRenderState.FoilType foilType) {
        this.quadInstance.setLightCoords(lightCoords);
        this.quadInstance.setOverlayCoords(overlayCoords);
        boolean heldLight = switch (displayContext) {
            case FIRST_PERSON_LEFT_HAND, THIRD_PERSON_LEFT_HAND -> this.leftHeldLight;
            case FIRST_PERSON_RIGHT_HAND, THIRD_PERSON_RIGHT_HAND -> this.rightHeldLight;
            case GROUND -> this.groundPointLight;
            default -> false;
        };
        for (BakedQuad quad : quads) {
            BakedQuad.MaterialInfo material = quad.materialInfo();
            int tintIndex = material.tintIndex();
            this.quadInstance.setColor(tintIndex >= 0 && tintIndex < tintLayers.length
                ? ARGB.opaque(tintLayers[tintIndex])
                : -1);
            // An enchanted item picks one of the material's own glint render types instead of its plain one;
            // RenderTypeInfo reads the "GlintSampler" texture those carry and every writer built from one of them
            // glints. Vanilla's "special" foil (a screen-locked decal, a handful of models) draws with the same
            // glint render type here too - it still glints, just riding the item's own UV rather than the screen.
            RenderType renderType = material.itemRenderType();
            if (com.g2806.radiante.client.option.Options.debugLogging) {
                TextureTracker.reportUse("item " + displayContext + " layer "
                    + ((com.g2806.radiante.mixin.render.RenderTypeAccessors.RenderTypeAccessor) (Object) renderType)
                        .radiante$name() + " sprite " + material.sprite().contents().name() + " "
                    + material.sprite().contents().width() + "x" + material.sprite().contents().height());
            }
            PBRVertexWriter writer = this.writer(renderType);
            writer.finish();
            int start = writer.vertexCount();
            writer.heldLight(heldLight);
            try {
                writer.putBakedQuad(poseStack.last(), quad, this.quadInstance);
            } finally {
                writer.heldLight(false);
            }
            if (foilType != ItemStackRenderState.FoilType.NONE) {
                // 26.2 port: no glint item render types; the quad glints as main's would.
                writer.glintSince(start, TextureTracker.idOf(
                    net.minecraft.client.renderer.feature.ItemFeatureRenderer.ENCHANTED_GLINT_ITEM));
            }
        }
    }

    @Override
    public void submitCustomGeometry(PoseStack poseStack, RenderType renderType,
        SubmitNodeCollector.CustomGeometryRenderer customGeometryRenderer) {
        if (this.forward != null && RenderTypeInfo.of(renderType).isOverlayOnly()) {
            this.forward.submitCustomGeometry(poseStack, renderType, customGeometryRenderer);
            return;
        }
        VertexConsumer writer = this.writer(renderType);
        if (renderType == RenderTypes.solidMovingBlock() || renderType == RenderTypes.cutoutMovingBlock()
            || renderType == RenderTypes.translucentMovingBlock()) {
            writer = new UnshadedBlockColors(writer);
        }
        customGeometryRenderer.render(poseStack.last(), writer);
    }

    /**
     * Blocks other mods draw as custom geometry (Skin Deep's player turned into a block) come tesselated as Minecraft
     * draws them, with the face's shade and the ambient occlusion multiplied into the vertex colour: grey where the
     * block has no tint. The path tracer shades them itself, and with that grey taken as their colour they came out
     * half as bright as the same block in the terrain, close to black on a face in shadow. A grey colour is taken
     * for white, as Radiante's own moving blocks are tesselated without either; a tint (grass, leaves) is kept.
     */
    private static final class UnshadedBlockColors extends VertexConsumerWrapper {

        UnshadedBlockColors(VertexConsumer delegate) {
            super(delegate);
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            return red == green && green == blue ? super.setColor(255, 255, 255, alpha)
                : super.setColor(red, green, blue, alpha);
        }

        @Override
        public VertexConsumer setColor(int color) {
            int red = color >>> 16 & 0xFF;
            return red == (color >>> 8 & 0xFF) && red == (color & 0xFF) ? super.setColor(color | 0x00FFFFFF)
                : super.setColor(color);
        }
    }

    @Override
    public void submitMovingBlock(PoseStack poseStack, MovingBlockRenderState movingBlockRenderState,
        int outlineColor) {
        // Falling blocks and the blocks a piston is pushing are not in the terrain: the section holds a moving
        // piston block entity (or nothing) until they land, so they have to be traced here like any entity.
        Minecraft minecraft = Minecraft.getInstance();
        BlockState blockState = movingBlockRenderState.blockState;
        BlockStateModel model = minecraft.getModelManager().getBlockStateModelSet().get(blockState);
        boolean translucent = model.hasMaterialFlag(1);
        boolean forceSolid = ModelBlockRenderer.forceOpaque(minecraft.options.cutoutLeaves().get(), blockState);
        PoseStack.Pose pose = poseStack.last();

        if (this.movingBlockRenderer == null) {
            // Ambient occlusion off, as for terrain: the path tracer computes its own.
            this.movingBlockRenderer = new ModelBlockRenderer(false, false, minecraft.getBlockColors());
        }

        BlockQuadOutput output = (x, y, z, quad, instance) -> {
            ChunkSectionLayer layer = translucent ? ChunkSectionLayer.TRANSLUCENT
                : forceSolid ? ChunkSectionLayer.SOLID
                : quad.materialInfo().layer();
            RenderType renderType = switch (layer) {
                case SOLID -> RenderTypes.solidMovingBlock();
                case CUTOUT -> RenderTypes.cutoutMovingBlock();
                case TRANSLUCENT -> RenderTypes.translucentMovingBlock();
            };
            putMovingBlockQuad(pose, x, y, z, quad, instance, this.writer(renderType));
        };

        this.movingBlockRenderer.tesselateBlock(output, 0.0f, 0.0f, 0.0f, movingBlockRenderState,
            movingBlockRenderState.blockPos, blockState, model, blockState.getSeed(movingBlockRenderState.randomSeedPos));
    }

    /** One tesselated block quad, written by hand for the same reason as {@link #putQuads}. */
    private static void putMovingBlockQuad(PoseStack.Pose pose, float x, float y, float z, BakedQuad quad,
        QuadInstance instance, VertexConsumer buffer) {
        Vector3f normal = pose.transformNormal(quad.direction().getUnitVec3f(), new Vector3f());
        Vector3f position = new Vector3f();
        int lightEmission = quad.materialInfo().lightEmission();

        for (int vertex = 0; vertex < 4; vertex++) {
            long packedUv = quad.packedUV(vertex);
            Vector3fc local = quad.position(vertex);
            pose.pose().transformPosition(local.x() + x, local.y() + y, local.z() + z, position);
            buffer.addVertex(position.x(), position.y(), position.z())
                .setColor(com.g2806.radiante.compat.VersionCompat.quadColor(instance, vertex))
                .setUv(UVPair.unpackU(packedUv), UVPair.unpackV(packedUv))
                .setOverlay(instance.overlayCoords())
                .setLight(instance.getLightCoordsWithEmission(vertex, lightEmission))
                .setNormal(normal.x(), normal.y(), normal.z());
        }
    }

    @Override
    public void submitBreakingBlockModel(PoseStack poseStack, List<BlockStateModelPart> parts, int progress) {
        PBRVertexWriter writer = this.crumblingWriter(progress);
        PoseStack.Pose pose = poseStack.last();
        org.joml.Matrix4f inverse = new org.joml.Matrix4f(pose.pose()).invert();
        Vector3f position = new Vector3f();
        Vector3f local = new Vector3f();
        Vector3f decal = new Vector3f();
        for (BlockStateModelPart part : parts) {
            for (Direction direction : DIRECTIONS) {
                putBreakingQuads(part.getQuads(direction), pose, inverse, writer, position, local, decal);
            }
            putBreakingQuads(part.getQuads(null), pose, inverse, writer, position, local, decal);
        }
    }

    /** How far the cracks sit in front of the block face, in blocks, so they are hit before the face itself. */
    private static final float CRUMBLING_OFFSET = 0.002f;

    /** Decal UVs exactly as vanilla's SheetedDecalTextureGenerator derives them from position and face. */
    private static void putBreakingQuads(List<BakedQuad> quads, PoseStack.Pose pose, org.joml.Matrix4f inverse,
        PBRVertexWriter writer, Vector3f position, Vector3f local, Vector3f decal) {
        for (BakedQuad quad : quads) {
            Direction face = quad.direction();
            Vector3fc unit = face.getUnitVec3f();
            Vector3f normal = pose.transformNormal(unit, new Vector3f());
            for (int vertex = 0; vertex < 4; vertex++) {
                Vector3fc corner = quad.position(vertex);
                pose.pose().transformPosition(corner.x() + unit.x() * CRUMBLING_OFFSET,
                    corner.y() + unit.y() * CRUMBLING_OFFSET, corner.z() + unit.z() * CRUMBLING_OFFSET, position);
                inverse.transformPosition(position, local);
                decal.set(local).rotateY((float) Math.PI).rotateX((float) (-Math.PI / 2)).rotate(face.getRotation());
                writer.addVertex(position.x(), position.y(), position.z())
                    .setColor(-1)
                    .setUv(-decal.x(), -decal.y())
                    .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                    .setLight(LightCoordsUtil.FULL_BRIGHT)
                    .setNormal(normal.x(), normal.y(), normal.z());
            }
        }
    }

    @Override
    public void submitShapeOutline(PoseStack poseStack, VoxelShape shape, RenderType renderType, int color,
        float width, boolean afterTerrain) {
        if (this.forward != null) {
            this.forward.submitShapeOutline(poseStack, shape, renderType, color, width, afterTerrain);
        }
    }

    @Override
    public void submitShadow(PoseStack poseStack, float radius, List<EntityRenderState.ShadowPiece> pieces) {
        // Path tracing casts real shadows.
    }

    @Override
    public void submitNameTag(PoseStack poseStack, @Nullable Vec3 nameTagAttachment, int offset, Component name,
        boolean seeThrough, int lightCoords, CameraRenderState camera) {
        if (nameTagAttachment == null || this.skipNameTags) {
            return;
        }

        // Placed and turned to face the camera exactly as vanilla does it, then written as ordinary world text.
        // The polygon offset layer is the one the shader packs give the text any-hit shader, which is what cuts
        // each letter out of its cell. Vanilla's see-through copy has no meaning to a ray tracer and is skipped.
        poseStack.pushPose();
        poseStack.translate(nameTagAttachment.x, nameTagAttachment.y + 0.5, nameTagAttachment.z);
        poseStack.mulPose(camera.orientation);
        poseStack.scale(0.025f, -0.025f, 0.025f);
        float x = -Minecraft.getInstance().font.width(name) / 2.0f;

        // The backing plate is vanilla's translucent black; the text any-hit shader hits it only that share of the
        // time, and name tag layers are kept out of shadow rays, so it darkens what is behind it without becoming a
        // board that throws a shadow. The letters glow so the name still reads at night and in caves.
        float backgroundAlpha = Minecraft.getInstance().gameRenderer.gameRenderState().optionsRenderState
            .getBackgroundOpacity(0.25f);
        int backgroundColor = ARGB.color(backgroundAlpha, 0xFF000000);
        float previousEmission = this.entityEmission;
        this.entityEmission = Glow.NAME_TAG;
        this.collectingNameTag = true;
        try {
            this.submitText(poseStack, x, offset, name.getVisualOrderText(), false, Font.DisplayMode.POLYGON_OFFSET,
                LightCoordsUtil.FULL_BRIGHT, -1, backgroundColor, 0);
        } finally {
            this.collectingNameTag = false;
            this.entityEmission = previousEmission;
            poseStack.popPose();
        }
    }

    /**
     * Text drawn in the world: the lines on a sign, mostly. Minecraft lays the glyphs out for us and hands back
     * renderables that know how to emit their own quads, so each one is asked to write straight into the layer of
     * its own render type.
     */
    @Override
    public void submitText(PoseStack poseStack, float x, float y, FormattedCharSequence string, boolean dropShadow,
        Font.DisplayMode displayMode, int lightCoords, int color, int backgroundColor, int outlineColor) {
        Font font = Minecraft.getInstance().font;
        if (font == null) {
            return;
        }
        // 26.2 port: text displays hand their plate over with the text (26.3 has submitTextBackground for it).
        if (!this.collectingNameTag && !com.g2806.radiante.client.option.Options.textBackgrounds) {
            backgroundColor = 0;
        }

        // Minecraft keeps sign text inside the board it is written on and relies on a depth bias to draw it in
        // front anyway. A ray tracer has no such bias: the board's own surface is hit first and the letters are
        // never seen. Pushing the glyphs a hair out along the way they face puts them where they appear to be.
        // The pose already carries the scale that turns glyph units into blocks, so the step has to be divided by
        // it to come out as a fixed distance in the world rather than a hundredth of one.
        poseStack.pushPose();
        float glyphScale = poseStack.last().pose().transformDirection(new Vector3f(0.0f, 0.0f, 1.0f)).length();
        poseStack.translate(0.0f, 0.0f, TEXT_SURFACE_OFFSET / Math.max(glyphScale, 1.0E-6f));
        Matrix4fc pose = poseStack.last().pose();
        Font.PreparedText prepared = font.prepareText(string, x, y, color, dropShadow, false, backgroundColor);
        if (com.g2806.radiante.client.option.Options.debugLogging) {
            TextureTracker.reportUse("text mode=" + displayMode + " color=" + Integer.toHexString(color)
                + " background=" + Integer.toHexString(backgroundColor) + " light=" + Integer.toHexString(lightCoords)
                + " scale=" + glyphScale);
        }
        prepared.visit(new Font.GlyphVisitor() {
            @Override
            public void acceptRenderable(TextRenderable renderable) {
                EntityCollector.this.writeTextRenderable(renderable, pose, displayMode, lightCoords);
            }
        });
        poseStack.popPose();
    }

    private void writeTextRenderable(TextRenderable renderable, Matrix4fc pose, Font.DisplayMode displayMode,
        int lightCoords) {
        RenderType renderType = renderable.renderType(displayMode);
        if (renderType == null) {
            return;
        }
        PBRVertexWriter writer = this.writer(renderType);
        if (this.collectingNameTag) {
            this.nameTagLayers.add(renderType);
        }
        // Font pages are built at runtime and are not registered under the identifier the render layer
        // names, so asking the texture manager for the layer's texture answers about some other sheet.
        // Everything about a glyph - which page to sample and how many channels that page has - has to
        // come from the renderable, which knows the page its glyph was baked into.
        if (renderable.textureView() == null || renderable.textureView().texture() == null) {
            TextureTracker.reportMissing("text glyph of " + renderable.getClass().getName()
                + " without a texture view", null);
            return;
        }
        GpuTexture page = renderable.textureView().texture();
        if (com.g2806.radiante.client.option.Options.debugLogging) {
            TextureTracker.reportUse("glyph " + renderable.getClass().getSimpleName() + " page "
                + TextureTracker.describe(page) + " mode=" + displayMode);
        }
        int fontTextureId = TextureTracker.idOf(page);
        if (fontTextureId == 0) {
            TextureTracker.reportMissing("font page " + page.getLabel(), page);
            return;
        }
        writer.textureId(fontTextureId);
        writer.alphaMode(RenderTypeInfo.of(renderType)
            .alphaModeForPage(page.getFormat() == GpuFormat.R8_UNORM));
        renderable.render(pose, writer, lightCoords, false);
    }

    /**
     * The flames wrapped around a burning entity: a stack of shrinking billboards alternating between the two fire
     * sprites, the same shape vanilla draws, but emissive so the fire lights up what it is burning.
     */
    @Override
    public void submitFlame(PoseStack poseStack, EntityRenderState renderState, Quaternionf rotation) {
        Minecraft minecraft = Minecraft.getInstance();
        TextureAtlasSprite first = minecraft.getAtlasManager().get(ModelBakery.FIRE_0);
        TextureAtlasSprite second = minecraft.getAtlasManager().get(ModelBakery.FIRE_1);
        if (first == null || second == null) {
            return;
        }

        RenderType renderType = RenderTypes.entityCutoutCull(TextureAtlas.LOCATION_BLOCKS);
        PBRVertexWriter writer = this.writer(renderType);
        PoseStack.Pose pose = poseStack.last();

        float scale = renderState.boundingBoxWidth * 1.4f;
        pose.scale(scale, scale, scale);
        float halfWidth = 0.5f;
        float remaining = renderState.boundingBoxHeight / scale;
        float verticalOffset = 0.0f;
        pose.rotate(rotation);
        pose.translate(0.0f, 0.0f, 0.3f - (int) remaining * 0.02f);
        float depth = 0.0f;
        int slice = 0;
        int lightCoords = LightCoordsUtil.withBlock(renderState.lightCoords, 15);

        writer.albedoEmission(Glow.ENTITY_FLAME);
        try {
            while (remaining > 0.0f) {
                TextureAtlasSprite sprite = slice % 2 == 0 ? first : second;
                float u0 = sprite.getU0();
                float v0 = sprite.getV0();
                float u1 = sprite.getU1();
                float v1 = sprite.getV1();
                if (slice / 2 % 2 == 0) {
                    float swap = u1;
                    u1 = u0;
                    u0 = swap;
                }

                flameVertex(pose, writer, -halfWidth, -verticalOffset, depth, u1, v1, lightCoords);
                flameVertex(pose, writer, halfWidth, -verticalOffset, depth, u0, v1, lightCoords);
                flameVertex(pose, writer, halfWidth, 1.4f - verticalOffset, depth, u0, v0, lightCoords);
                flameVertex(pose, writer, -halfWidth, 1.4f - verticalOffset, depth, u1, v0, lightCoords);

                remaining -= 0.45f;
                verticalOffset -= 0.45f;
                halfWidth *= 0.9f;
                depth -= 0.03f;
                slice++;
            }
        } finally {
            writer.albedoEmission(RenderTypeInfo.of(renderType).emission());
        }
    }

    private static void flameVertex(PoseStack.Pose pose, PBRVertexWriter writer, float x, float y, float z, float u,
        float v, int lightCoords) {
        writer.addVertex(pose, x, y, z).setColor(-1).setUv(u, v).setUv1(0, 10).setLight(lightCoords)
            .setNormal(pose, 0.0f, 1.0f, 0.0f);
    }

    @Override
    public void submitLeash(PoseStack poseStack, EntityRenderState.LeashState leashState) {
    }

    @Override
    public void submitQuadParticleGroup(QuadParticleRenderState particles) {
        this.particleGroups.add(particles);
    }

    /** Particle groups submitted since the last call, which are built separately per texture atlas layer. */
    public List<QuadParticleRenderState> drainParticleGroups() {
        List<QuadParticleRenderState> groups = new ArrayList<>(this.particleGroups);
        this.particleGroups.clear();
        return groups;
    }

    @Override
    public void submitGizmoPrimitives(DrawableGizmoPrimitives.Group group, CameraRenderState camera,
        boolean onTop) {
        if (this.forward != null) {
            this.forward.submitGizmoPrimitives(group, camera, onTop);
            return;
        }
        if (!group.lines().isEmpty()) {
            this.gizmoGroups.add(group);
        }
    }

    /** Gizmo groups submitted since the last call; see EntityManager.collectDebugGizmos. */
    public List<DrawableGizmoPrimitives.Group> drainGizmoGroups() {
        List<DrawableGizmoPrimitives.Group> groups = new ArrayList<>(this.gizmoGroups);
        this.gizmoGroups.clear();
        return groups;
    }
}
