package com.skottie.justbelts.client.conveyor;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.client.platform.RenderKey;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.linecore.TransportLine;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;

/** Bright eyes of sensors with a package in the beam, drawn over the ones in the block model. */
public final class SensorEyes {
    private static final Identifier BRIGHT = JustBelts.id("block/cargo_sensor_eyes_bright");
    /** Standalone model for a belt facing north. Registered by the client entry point. */
    public static final List<Identifier> MODELS = List.of(BRIGHT);
    private static final RenderKey<List<JamLamps.Lamp>> EYES = ClientPlatform.INSTANCE.renderKey(JustBelts.id("sensor_eyes"));
    /** Belts with a package in the second half, collected for one frame. */
    private static final LongOpenHashSet PASSING = new LongOpenHashSet();

    private SensorEyes() {
    }

    /** @param distance units to the end of the belt */
    static void passing(long belt, int distance) {
        if (distance > 0 && distance <= TransportLine.UNITS_PER_BLOCK / 2) {
            PASSING.add(belt);
        }
    }

    /** After {@link BeltRenderer#onExtract}, which reports the packages. */
    public static void onExtract(LevelRenderState levelState) {
        ClientLevel level = Minecraft.getInstance().level;
        List<JamLamps.Lamp> eyes = new ArrayList<>();
        for (LongIterator belts = PASSING.iterator(); level != null && belts.hasNext(); ) {
            BlockPos pos = BlockPos.of(belts.nextLong());
            BlockState state = level.getBlockState(pos);
            // a stopped sensor stays yellow
            if (BeltBlock.hasSensor(state) && !state.getValue(BeltBlock.UNLINKED)) {
                eyes.add(JamLamps.Lamp.at(pos, levelState.cameraRenderState.pos, state.getValue(BeltBlock.FACING), BRIGHT));
            }
        }
        PASSING.clear();
        if (!eyes.isEmpty()) {
            ClientPlatform.INSTANCE.putRenderData(levelState, EYES, eyes);
        }
    }

    public static void onSubmit(LevelRenderState levelState, PoseStack poses, SubmitNodeCollector collector) {
        List<JamLamps.Lamp> eyes = ClientPlatform.INSTANCE.renderData(levelState, EYES);
        if (eyes != null) {
            JamLamps.submit(eyes, poses, collector);
        }
    }
}
