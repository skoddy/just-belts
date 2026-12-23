package com.skottie.justbelts.client;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.skottie.justbelts.client.conveyor.BeltBendControl;
import com.skottie.justbelts.client.conveyor.BeltOutline;
import com.skottie.justbelts.client.conveyor.BeltRenderer;
import com.skottie.justbelts.client.conveyor.BeltRouteOverlay;
import com.skottie.justbelts.client.conveyor.BeltSurface;
import com.skottie.justbelts.client.conveyor.ClientBelts;
import com.skottie.justbelts.client.conveyor.JamLamps;
import com.skottie.justbelts.client.conveyor.SensorEyes;
import com.skottie.justbelts.client.conveyor.ShredderRollers;
import com.skottie.justbelts.client.conveyor.EntranceOutline;
import com.skottie.justbelts.client.render.OutlineDrawer;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/** Client hooks, called from the events of each loader. */
public final class ClientHooks {
    private ClientHooks() {
    }

    public static void onClientTick() {
        BeltBendControl.onClientTick();
        ClientBelts.onClientTick();
        BeltSurface.onClientTick();
        ShredderRollers.onClientTick();
    }

    public static void onExtract(LevelRenderState levelState, DeltaTracker deltaTracker) {
        BeltRenderer.onExtract(levelState, deltaTracker);
        JamLamps.onExtract(levelState);
        SensorEyes.onExtract(levelState);
        BeltSurface.onExtract(deltaTracker);
        ShredderRollers.onExtract(levelState, deltaTracker);
        BeltRouteOverlay.onExtract(levelState);
    }

    /** Draws what {@link #onExtract} collected. */
    public static void onSubmit(LevelRenderState levelState, PoseStack poses, SubmitNodeCollector collector) {
        BeltRenderer.onSubmit(levelState, poses, collector);
        JamLamps.onSubmit(levelState, poses, collector);
        SensorEyes.onSubmit(levelState, poses, collector);
        ShredderRollers.onSubmit(levelState, poses, collector);
        BeltRouteOverlay.onSubmit(levelState, poses, collector);
    }

    /** Outlines that replace the vanilla one. Empty keeps vanilla. */
    public static List<OutlineDrawer> outlines(BlockGetter level, BlockPos pos, BlockState state) {
        List<OutlineDrawer> drawers = new ArrayList<>(2);
        OutlineDrawer belt = BeltOutline.extract(level, pos, state);
        if (belt != null) {
            drawers.add(belt);
        }
        OutlineDrawer entrance = EntranceOutline.extract(level, pos, state);
        if (entrance != null) {
            drawers.add(entrance);
        }
        return drawers;
    }

    public static void onModelsBaked() {
        BeltRenderer.onModelsBaked();
    }
}
