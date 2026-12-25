package com.skottie.justbelts.client.filter;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.platform.ClientPlatform;

import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Picture-in-picture renderer for {@link StoreView} and {@link JunctionView}. Draws blocks with their real models and block
 * entities, the ports around a store and colored quads on its faces. Stores that cannot be rendered are shown as a
 * plain cube.
 */
public final class StoreBlockRenderer extends PictureInPictureRenderer<StoreBlockState> {
    /**
     * Opaque colored quads with depth write. Vanilla has no pipeline for that, its debug quads are blended and skip
     * depth.
     */
    public static final RenderPipeline SOLID_PIPELINE = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withLocation(Identifier.fromNamespaceAndPath(JustBelts.MODID, "pipeline/store_view_solid"))
            .withVertexShader("core/position_color")
            .withFragmentShader("core/position_color")
            .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withDepthStencilState(DepthStencilState.DEFAULT)
            // the corners of up, north and west faces run the other way round
            .withCull(false)
            .build();
    private static final RenderType SOLID = ClientPlatform.INSTANCE.renderType("justbelts_store_view_solid",
            RenderSetup.nonOitBuilder(SOLID_PIPELINE).createRenderSetup());
    private static final RandomSource MODEL_PICK = RandomSource.create();
    private static final int PORT_DIM = 0xFFA6A6A6;
    /** Blocks whose block entity renderer threw an exception. They use the plain cube from then on. */
    private static final Set<Block> FAILED = new HashSet<>();

    /** Whether the store has a model or a working block entity renderer. */
    static boolean drawable(ClientLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || FAILED.contains(state.getBlock())) {
            return false;
        }
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (blockEntity != null && Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(blockEntity) != null) {
            return true;
        }
        return !parts(Minecraft.getInstance(), level, pos, state).isEmpty();
    }

    /**
     * Center and half size of the block's outline. Face colors are placed on it, so they fit chests too. Full cube if
     * the block has no outline.
     */
    static Vector3f[] outline(ClientLevel level, BlockPos pos) {
        VoxelShape shape = level.getBlockState(pos).getShape(level, pos);
        if (shape.isEmpty()) {
            return new Vector3f[] {new Vector3f(), new Vector3f(0.5F)};
        }
        AABB box = shape.bounds();
        Vector3f center = new Vector3f((float) (box.minX + box.maxX) / 2 - 0.5F, (float) (box.minY + box.maxY) / 2 - 0.5F,
                (float) (box.minZ + box.maxZ) / 2 - 0.5F);
        Vector3f half = new Vector3f((float) (box.maxX - box.minX) / 2, (float) (box.maxY - box.minY) / 2, (float) (box.maxZ - box.minZ) / 2);
        return new Vector3f[] {center, half};
    }

    /** Direction of the other half of a double chest, or null. */
    static @Nullable Direction partner(ClientLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) {
            return null;
        }
        Direction side = ChestBlock.getConnectedDirection(state);
        BlockState other = level.getBlockState(pos.relative(side));
        boolean joined = other.getBlock() instanceof ChestBlock && other.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                && ChestBlock.getConnectedDirection(other) == side.getOpposite();
        return joined ? side : null;
    }

    @Override
    public Class<StoreBlockState> getRenderStateClass() {
        return StoreBlockState.class;
    }

    @Override
    protected String getTextureLabel() {
        return "justbelts store";
    }

    /** Centers the view vertically. */
    @Override
    protected float getTranslateY(int height, int guiScale) {
        return height / 2.0F;
    }

    @Override
    protected void renderToTexture(StoreBlockState view, PoseStack poseStack, SubmitNodeCollector collector) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) {
            return;
        }
        StoreBlockState.Drawing drawing = view.drawing();
        minecraft.gameRenderer.lighting().setupFor(drawing.front() ? Lighting.Entry.ITEMS_FLAT : Lighting.Entry.ITEMS_3D);
        // flip y, viewer at +z, same as in StoreView
        poseStack.scale(1.0F, -1.0F, -1.0F);
        poseStack.rotate(new Quaternionf().rotateX(view.pitch()).rotateY(view.yaw()));
        Vector3f focus = drawing.focus();
        poseStack.translate(-focus.x, -focus.y, -focus.z);
        submitQuads(poseStack, collector, SOLID, drawing.solid());
        submitQuads(poseStack, collector, RenderTypes.debugQuads(), drawing.translucent());
        for (StoreBlockState.Port port : drawing.ports()) {
            submitPort(poseStack, collector, port);
        }
        for (Vec3i block : drawing.blocks()) {
            poseStack.pushPose();
            poseStack.translate(block.getX() - 0.5F, block.getY() - 0.5F, block.getZ() - 0.5F);
            submitBlock(minecraft, level, view.store().offset(block), poseStack, collector);
            poseStack.popPose();
        }
    }

    private static void submitQuads(PoseStack poseStack, SubmitNodeCollector collector, RenderType type, List<StoreBlockState.Quad> quads) {
        if (quads.isEmpty()) {
            return;
        }
        collector.submitCustomGeometry(poseStack, type, (pose, buffer) -> {
            for (StoreBlockState.Quad quad : quads) {
                for (Vector3f corner : new Vector3f[] {quad.a(), quad.b(), quad.c(), quad.d()}) {
                    buffer.addVertex(pose, corner.x, corner.y, corner.z).setColor(quad.color());
                }
            }
        });
    }

    private static void submitPort(PoseStack poseStack, SubmitNodeCollector collector, StoreBlockState.Port port) {
        List<BakedQuad> quads = CargoPortModels.quads(port.lamp());
        if (quads.isEmpty()) {
            return;
        }
        poseStack.pushPose();
        poseStack.mulPose(CargoPortModels.turn(port.side(), port.gap()));
        int color = port.dim() ? PORT_DIM : 0xFFFFFFFF;
        collector.submitCustomGeometry(poseStack, Sheets.cutoutBlockItemSheet(), (pose, buffer) -> {
            QuadInstance instance = new QuadInstance();
            instance.setLightCoords(LightCoordsUtil.FULL_BRIGHT);
            instance.setOverlayCoords(OverlayTexture.NO_OVERLAY);
            instance.setColor(color);
            for (BakedQuad quad : quads) {
                buffer.putBakedQuad(pose, quad, instance);
            }
        });
        poseStack.popPose();
    }

    private static void submitBlock(Minecraft minecraft, ClientLevel level, BlockPos pos, PoseStack poseStack, SubmitNodeCollector collector) {
        BlockState state = level.getBlockState(pos);
        submitModel(minecraft, level, pos, state, poseStack, collector);
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (blockEntity != null) {
            submitBlockEntity(minecraft, blockEntity, poseStack, collector);
        }
    }

    private static List<BlockStateModelPart> parts(Minecraft minecraft, ClientLevel level, BlockPos pos, BlockState state) {
        List<BlockStateModelPart> parts = new ArrayList<>();
        MODEL_PICK.setSeed(state.getSeed(pos));
        ClientPlatform.INSTANCE.collectParts(minecraft.getModelManager().getBlockStateModelSet().get(state), level, pos, state, MODEL_PICK, parts);
        return parts;
    }

    /** Uses the item render types to get GUI lighting. */
    private static void submitModel(Minecraft minecraft, ClientLevel level, BlockPos pos, BlockState state, PoseStack poseStack,
            SubmitNodeCollector collector) {
        List<BlockStateModelPart> parts = parts(minecraft, level, pos, state);
        if (parts.isEmpty()) {
            return;
        }
        List<BlockTintSource> sources = minecraft.getBlockColors().getTintSources(state);
        int[] tints = new int[sources.size()];
        for (int layer = 0; layer < tints.length; layer++) {
            tints[layer] = sources.get(layer).colorInWorld(state, level, pos);
        }
        BlockStateModel model = minecraft.getModelManager().getBlockStateModelSet().get(state);
        boolean translucent = ClientPlatform.INSTANCE.hasMaterialFlag(model, level, pos, state, 1);
        collector.submitBlockModel(poseStack, translucent ? Sheets.translucentBlockItemSheet() : Sheets.cutoutBlockItemSheet(), parts, tints,
                LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
    }

    /**
     * Calls the renderer directly, the dispatcher would apply frustum and distance checks. If it throws, the block
     * falls back to the plain cube.
     */
    private static void submitBlockEntity(Minecraft minecraft, BlockEntity blockEntity, PoseStack poseStack, SubmitNodeCollector collector) {
        BlockEntityRenderDispatcher dispatcher = minecraft.getBlockEntityRenderDispatcher();
        BlockEntityRenderer<BlockEntity, BlockEntityRenderState> renderer = dispatcher.getRenderer(blockEntity);
        if (renderer == null) {
            return;
        }
        try {
            BlockEntityRenderState state = renderer.createRenderState();
            float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
            renderer.extractRenderState(blockEntity, state, partialTick, Vec3.atCenterOf(blockEntity.getBlockPos()), null);
            state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
            dispatcher.submit(state, poseStack, collector, new CameraRenderState());
        } catch (RuntimeException e) {
            if (FAILED.add(blockEntity.getBlockState().getBlock())) {
                JustBelts.LOGGER.warn("The block entity renderer of {} failed in the port's screen; it shows as the abstract block",
                        blockEntity.getBlockState().getBlock(), e);
            }
        }
    }
}
