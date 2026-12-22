package com.skottie.justbelts.client.conveyor;

import java.util.ArrayDeque;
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
import com.skottie.linecore.BeltReplica;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.item.ItemStack;

/**
 * Client copy of the belts near the player, driven by the server's {@link BeltBundle}s.
 * <p>Bundles are queued and played back a few ticks late, so network jitter is not visible. If the queue gets too long
 * the clock runs two steps per tick, if it is empty the clock waits. It never jumps.
 * <p>When there is nothing to send, the server marks its last bundle as a pause and the clock stops until the next one.
 */
public final class ClientBelts {
    /** Playback delay in ticks. */
    private static final int DELAY = 3;
    /** Below this the clock waits, above {@link #MOST_QUEUED} it speeds up. */
    public static final int FEWEST_QUEUED = 2;
    public static final int MOST_QUEUED = 4;
    private static int held;
    private static int hurried;
    private static int desyncs;
    /** Nothing received for this level yet. */
    private static final long NO_CLOCK = Long.MIN_VALUE;

    private static final ArrayDeque<BeltBundle> QUEUE = new ArrayDeque<>();
    private static final BeltReplica REPLICA = new BeltReplica();
    private static final Map<Integer, ItemStack> NAMES = new HashMap<>();
    /** Server tick currently shown. */
    private static long clock = NO_CLOCK;
    private static long latest;
    private static boolean starting = true;
    /** The last queued bundle is a pause, so running empty is fine. */
    private static boolean pausing;
    private static @Nullable ClientLevel seenLevel;

    private ClientBelts() {
    }

    public static void handle(BeltBundlePayload payload) {
        BeltBundle bundle = payload.bundle();
        if (bundle.reset()) {
            reset();
            // can arrive before the first tick in the new level, which would clear it again
            seenLevel = Minecraft.getInstance().level;
            clock = bundle.tick() - 1;
        }
        // leftovers from the previous level
        if (clock != NO_CLOCK) {
            QUEUE.add(bundle);
            latest = bundle.tick();
            pausing |= bundle.last();
        }
    }

    public static void handleNames(BeltNamesPayload payload) {
        if (payload.all()) {
            NAMES.clear();
            // cargo ids are per level
            BeltItems.forget();
        }
        for (int i = 0; i < payload.pictures().size(); i++) {
            NAMES.put(payload.first() + i, payload.pictures().get(i));
        }
    }

    /** Null if the server has not sent the name yet. */
    public static @Nullable ItemStack item(int cargo) {
        return NAMES.get(Parcel.kind(cargo));
    }

    public static BeltReplica replica() {
        return REPLICA;
    }

    /** Server tick currently shown, {@link Long#MIN_VALUE} before the first bundle. */
    public static long clock() {
        return clock;
    }

    /** False before the first bundle and during a pause. */
    public static boolean running() {
        return clock != NO_CLOCK;
    }

    public static int queued() {
        return clock == NO_CLOCK ? 0 : (int) (latest - clock);
    }

    /** Ticks spent waiting for late bundles since game start. */
    public static int held() {
        return held;
    }

    /** Ticks with a double step since game start. */
    public static int hurried() {
        return hurried;
    }

    /** Segments that did not match the server since game start. Should be 0. */
    public static int desyncs() {
        return desyncs;
    }

    private static void reset() {
        QUEUE.clear();
        REPLICA.clear();
        clock = NO_CLOCK;
        latest = 0;
        starting = true;
        pausing = false;
    }

    public static void onClientTick() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level != seenLevel) {
            seenLevel = level;
            reset();
        }
        if (level == null || minecraft.isPaused() || clock == NO_CLOCK) {
            return;
        }
        REPLICA.remember();
        int queued = queued();
        if (starting) {
            starting = queued < DELAY && !pausing;
            if (!starting) {
                step();
            }
        } else if (queued < FEWEST_QUEUED && !pausing) {
            held++;
        } else {
            step();
            if (queued > MOST_QUEUED && running()) {
                hurried++;
                step();
            }
        }
        List<Integer> desynced = REPLICA.takeDesynced();
        if (!desynced.isEmpty()) {
            desyncs += desynced.size();
            // the server limits the size, so split large requests
            for (int from = 0; from < desynced.size(); from += BeltResyncPayload.MAX_SEGMENTS) {
                List<Integer> part = desynced.subList(from, Math.min(desynced.size(), from + BeltResyncPayload.MAX_SEGMENTS));
                ClientPlatform.INSTANCE.sendToServer(new BeltResyncPayload(part.stream().mapToInt(Integer::intValue).toArray()));
            }
        }
    }

    private static void step() {
        clock++;
        BeltBundle next = QUEUE.peek();
        if (next != null && next.tick() == clock) {
            QUEUE.poll();
            REPLICA.apply(next);
            if (next.last()) {
                // watched segments end with the pause, the next bundle is a reset
                reset();
            }
        } else {
            REPLICA.step();
        }
    }
}
