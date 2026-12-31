package com.skottie.justbelts.client.conveyor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.conveyor.BeltBundlePayload;
import com.skottie.justbelts.conveyor.BeltNamesPayload;
import com.skottie.justbelts.conveyor.BeltResyncPayload;
import com.skottie.linecore.BeltBundle;
import com.skottie.linecore.BeltPlayback;
import com.skottie.linecore.BeltReplica;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.item.ItemStack;

/** Client copy of the belts near the player, driven by the server's {@link BeltBundle}s ({@link BeltPlayback}). */
public final class ClientBelts {
    private static final BeltPlayback PLAYBACK = new BeltPlayback();
    private static final Map<Integer, ItemStack> NAMES = new HashMap<>();
    private static int desyncs;
    private static @Nullable ClientLevel seenLevel;

    private ClientBelts() {
    }

    public static void handle(BeltBundlePayload payload) {
        if (payload.bundle().reset()) {
            // can arrive before the first tick in the new level, which would clear it again
            seenLevel = Minecraft.getInstance().level;
        }
        PLAYBACK.receive(payload.bundle());
    }

    public static void handleNames(BeltNamesPayload payload) {
        if (payload.all()) {
            NAMES.clear();
            // cargo ids are per level
            BeltItems.forget();
        }
        NAMES.putAll(payload.pictures());
    }

    /** Null if the server has not sent the name yet. */
    public static @Nullable ItemStack item(int cargo) {
        return NAMES.get(Parcel.kind(cargo));
    }

    public static BeltReplica replica() {
        return PLAYBACK.replica();
    }

    /** With the counters since game start. */
    public static BeltPlayback playback() {
        return PLAYBACK;
    }

    /** Segments that did not match the server since game start. Should be 0. */
    public static int desyncs() {
        return desyncs;
    }

    public static void onClientTick() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level != seenLevel) {
            seenLevel = level;
            PLAYBACK.clear();
        }
        if (level == null || minecraft.isPaused()) {
            return;
        }
        PLAYBACK.tick();
        List<Integer> desynced = replica().takeDesynced();
        if (!desynced.isEmpty()) {
            desyncs += desynced.size();
            // the server limits the size, so split large requests
            for (int from = 0; from < desynced.size(); from += BeltResyncPayload.MAX_SEGMENTS) {
                List<Integer> part = desynced.subList(from, Math.min(desynced.size(), from + BeltResyncPayload.MAX_SEGMENTS));
                ClientPlatform.INSTANCE.sendToServer(new BeltResyncPayload(part.stream().mapToInt(Integer::intValue).toArray()));
            }
        }
    }
}
