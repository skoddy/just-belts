package com.skottie.justbelts.client.conveyor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.joml.Matrix4f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.client.platform.RenderKey;
import com.skottie.justbelts.client.render.CameraView;
import com.skottie.justbelts.conveyor.BeltInput;
import com.skottie.justbelts.conveyor.BeltLinks;
import com.skottie.justbelts.conveyor.BeltRoute;
import com.skottie.justbelts.conveyor.CargoJunctionBlock;
import com.skottie.linecore.BeltReplica;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Yellow lamps on jammed inputs, drawn over the lamps of the block model. Purely client side, based on {@link
 * ClientBelts}.
 */
public final class JamLamps {
    /**
     * Ticks without movement until an input counts as jammed. Waiting in turn does not count ({@link
     * BeltReplica#forEachJam}).
     */
    private static final int JAMMED_AFTER = 40;
    /** Same as for packages. */
    private static final double DRAW_DISTANCE = 48;
    /** Drawn this much closer to the camera, or what lies under it would show through from afar or under shaders. */
    static final float CLOSER = 1 - 1 / 2048F;
    private static final Identifier ENTRANCE = JustBelts.id("block/entrance_lamp_jam");
    private static final Identifier PORT = JustBelts.id("block/cargo_port_lamp_jam");
    /** Standalone models, facing north. Registered by the client entry point. */
    public static final List<Identifier> MODELS = List.of(ENTRANCE, PORT);
    private static final RenderKey<List<Lamp>> LAMPS = ClientPlatform.INSTANCE.renderKey(JustBelts.id("jam_lamps"));

    /** Updated once per belt tick. */
    private static final Set<BeltInput> JAMMED = new HashSet<>();
    private static long workedOut = Long.MIN_VALUE;

    private JamLamps() {
    }

    /** A standalone model in place of a block, relative to the camera. */
    private record Lamp(float x, float y, float z, float yaw, Identifier model) {
        /** @param north where the model's north side points */
        static Lamp at(BlockPos pos, Vec3 camera, Direction north, Identifier model) {
            return new Lamp((float) (pos.getX() - camera.x), (float) (pos.getY() - camera.y), (float) (pos.getZ() - camera.z),
                    -north.toYRot() + 180, model);
        }
    }

    public static void onExtract(LevelRenderState levelState) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        Vec3 camera = levelState.cameraRenderState.pos;
        if (ClientBelts.playback().clock() != workedOut) {
            workedOut = ClientBelts.playback().clock();
            findJammed(level, camera);
        }
        if (!JAMMED.isEmpty()) {
            List<Lamp> lamps = new ArrayList<>(JAMMED.size());
            for (BeltInput input : JAMMED) {
                BlockPos pos = input.pos();
                // port models are built for a store to the north
                Direction north = input.port() ? input.side().getOpposite() : input.side();
                lamps.add(Lamp.at(pos, camera, north, input.port() ? PORT : ENTRANCE));
            }
            ClientPlatform.INSTANCE.putRenderData(levelState, LAMPS, lamps);
        }
    }

    /** The red lamps of a side that is connected the wrong way stay red. */
    private static boolean blinks(ClientLevel level, BeltInput input) {
        BlockState state = level.getBlockState(input.pos());
        return state.getBlock() instanceof CargoJunctionBlock && CargoJunctionBlock.wrong(state, input.side());
    }

    private static void findJammed(ClientLevel level, Vec3 camera) {
        JAMMED.clear();
        BeltLinks.Lookup belts = BeltRoute.lookup(level);
        ClientBelts.replica().forEachJam(JAMMED_AFTER, last -> BeltLinks.after(belts, last), last -> {
            BlockPos end = BlockPos.of(last);
            BeltInput input = end.distToCenterSqr(camera) > DRAW_DISTANCE * DRAW_DISTANCE ? null : BeltInput.after(level, end);
            if (input != null && !blinks(level, input)) {
                JAMMED.add(input);
            }
        });
    }

    public static void onSubmit(LevelRenderState levelState, PoseStack poses, SubmitNodeCollector collector) {
        List<Lamp> lamps = ClientPlatform.INSTANCE.renderData(levelState, LAMPS);
        if (lamps != null) {
            submit(lamps, CameraView.of(levelState), poses, collector);
        }
    }

    private static void submit(List<Lamp> lamps, CameraView view, PoseStack poses, SubmitNodeCollector collector) {
        Matrix4f rotation = new Matrix4f();
        for (Lamp lamp : lamps) {
            BlockStateModelPart model = ClientPlatform.INSTANCE.standaloneModel(lamp.model());
            if (model == null || !view.seesBlock(lamp.x(), lamp.y(), lamp.z())) {
                continue;
            }
            // not culled by any side
            List<BakedQuad> quads = model.getQuads(null);
            poses.pushPose();
            poses.scale(CLOSER, CLOSER, CLOSER);
            poses.translate(lamp.x() + 0.5F, lamp.y(), lamp.z() + 0.5F);
            poses.mulPose(rotation.rotationY((float) Math.toRadians(lamp.yaw())));
            poses.translate(-0.5F, 0, -0.5F);
            // same render type as the lamps in the chunk, full bright
            collector.submitCustomGeometry(poses, RenderTypes.translucentMovingBlock(), (pose, buffer) -> {
                QuadInstance instance = new QuadInstance();
                instance.setLightCoords(LightCoordsUtil.FULL_BRIGHT);
                instance.setOverlayCoords(OverlayTexture.NO_OVERLAY);
                for (BakedQuad quad : quads) {
                    buffer.putBakedQuad(pose, quad, instance);
                }
            });
            poses.popPose();
        }
    }
}
