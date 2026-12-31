package com.skottie.justbelts.client.dev;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.conveyor.BeltProbe;
import com.skottie.justbelts.client.conveyor.BeltRenderer;
import com.skottie.justbelts.client.conveyor.ClientBelts;
import com.skottie.justbelts.conveyor.BeltLinks;
import com.skottie.justbelts.conveyor.BeltRoute;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.CargoLiftBlock;
import com.skottie.justbelts.conveyor.JunctionSides;
import com.skottie.justbelts.conveyor.LiftPart;
import com.skottie.justbelts.dev.DevEnvironment;
import com.skottie.justbelts.port.CargoPortBlock;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Records the position of every package per frame to find stutter. Dev only.
 * <p>Run with {@code ./gradlew runTest -PbeltTrace=<seconds>}, writes {@code run/belt_trace.csv}. Options: {@code
 * -PbeltTraceOf=<structure>} (default {@code belt_loop}, {@code none} to record the existing world), {@code
 * -PbeltTraceAfter=<ticks>}, {@code -PbeltTraceRide=true} to put the player on a belt, {@code -PbeltTraceRejoin=true}
 * to leave and rejoin the world first.
 * <p>Rows: {@code F} frame, {@code P} package, {@code Y} lift tray, {@code T} client tick, {@code W} riding player,
 * {@code O} block that hides packages inside it.
 */
public final class BeltTrace {
    private static final int SECONDS = Integer.getInteger("justbelts.dev.beltTrace", 0);
    static final boolean ACTIVE = SECONDS > 0 && DevEnvironment.isActive();
    private static final String STRUCTURE = System.getProperty("justbelts.dev.beltTraceOf", "belt_loop");
    /** Gives chunks and player time to load. */
    private static final int PLACE_AT = 60;
    /** By default after the belt is filled. 0 records the first package. */
    private static final int RECORD_AT = PLACE_AT + Integer.getInteger("justbelts.dev.beltTraceAfter", 400);

    private static final boolean RIDE = Boolean.getBoolean("justbelts.dev.beltTraceRide");
    private static final boolean REJOIN = Boolean.getBoolean("justbelts.dev.beltTraceRejoin");
    private static final String WORLD = "devtest";
    /** Min length of a straight belt for riding. */
    private static final int RIDE_LENGTH = 7;

    private static final StringBuilder LINES = new StringBuilder(1 << 24);
    private static int ticks;
    private static int frame;
    private static boolean recording;
    private static boolean leaving;
    private static boolean rejoined;
    /** Already written, each block is only listed once. */
    private static final LongOpenHashSet HIDING = new LongOpenHashSet();

    /** Set on the renderer while {@link #ACTIVE}. */
    static final BeltProbe PROBE = new BeltProbe() {
        @Override
        public void mark(String kind, long value) {
            BeltTrace.mark(kind, value);
        }

        @Override
        public void frame(float partial, Vec3 camera, List<BeltRenderer.Parcel> parcels, List<BeltRenderer.Tray> trays) {
            BeltTrace.frame(partial, camera, parcels, trays);
        }
    };

    private BeltTrace() {
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (ACTIVE && leaving && minecraft.level == null) {
            leaving = false;
            minecraft.createWorldOpenFlows().openWorld(WORLD, () -> {
            });
            return;
        }
        if (!ACTIVE || minecraft.level == null || minecraft.player == null) {
            return;
        }
        ticks++;
        if (REJOIN && !rejoined && ticks == RECORD_AT) {
            rejoined = true;
            leaving = true;
            ticks = 0;
            minecraft.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
            return;
        }
        if (ticks == PLACE_AT && !rejoined) {
            // keep running without focus
            minecraft.options.pauseOnLostFocus = false;
            if (!STRUCTURE.equals("none")) {
                minecraft.player.connection.sendCommand("justbelts-test place " + STRUCTURE);
            }
        }
        recording = REJOIN ? rejoined : ticks >= RECORD_AT;
        if (STRUCTURE.equals("none") && (ticks == RECORD_AT || ticks == RECORD_AT + SECONDS * 20 - 1)) {
            // log the server state for comparison
            minecraft.player.connection.sendCommand("justbelts-dev belts 64");
        }
        if (RIDE && ticks == RECORD_AT) {
            putOnBelt(minecraft);
        }
        if (recording) {
            mark("T", ClientBelts.playback().clock());
            if (RIDE) {
                LINES.append(String.format(Locale.ROOT, "W,%d,%.5f,%.5f,%.5f%n", System.nanoTime(), minecraft.player.getX(), minecraft.player.getY(),
                        minecraft.player.getZ()));
            }
        }
        if (REJOIN ? rejoined && ticks == SECONDS * 20 : ticks == RECORD_AT + SECONDS * 20) {
            write();
            minecraft.stop();
        }
    }

    static void mark(String kind, long value) {
        if (recording) {
            LINES.append(kind).append(',').append(System.nanoTime()).append(',').append(value).append('\n');
        }
    }

    static void frame(float partial, Vec3 camera, List<BeltRenderer.Parcel> parcels, List<BeltRenderer.Tray> trays) {
        if (!recording) {
            return;
        }
        frame++;
        LINES.append("F,").append(System.nanoTime()).append(',').append(frame).append(',').append(partial).append('\n');
        ClientLevel level = Minecraft.getInstance().level;
        for (BeltRenderer.Parcel parcel : parcels) {
            LINES.append(String.format(Locale.ROOT, "P,%d,%.5f,%.5f,%.5f,%.1f,%.1f%n", frame, parcel.x() + camera.x, parcel.y() + camera.y,
                    parcel.z() + camera.z, parcel.yaw(), parcel.pitch()));
            BlockPos at = BlockPos.containing(parcel.x() + camera.x, parcel.y() + camera.y, parcel.z() + camera.z);
            if (level != null && !HIDING.contains(at.asLong()) && hides(level.getBlockState(at))) {
                HIDING.add(at.asLong());
                LINES.append(String.format(Locale.ROOT, "O,%d,%d,%d%n", at.getX(), at.getY(), at.getZ()));
            }
        }
        for (BeltRenderer.Tray tray : trays) {
            LINES.append(String.format(Locale.ROOT, "Y,%d,%.5f,%.5f,%.5f%n", frame, tray.x() + camera.x, tray.y() + camera.y, tray.z() + camera.z));
        }
    }

    /** Whether packages inside this block are not visible. */
    private static boolean hides(BlockState state) {
        if (state.getBlock() instanceof CargoLiftBlock) {
            LiftPart part = state.getValue(CargoLiftBlock.PART);
            return part == LiftPart.INLET || part == LiftPart.OUTLET;
        }
        return state.isSolidRender() || state.getBlock() instanceof CargoPortBlock || state.getBlock() instanceof JunctionSides;
    }

    /** Moves the player to a straight, level belt nearby. */
    private static void putOnBelt(Minecraft minecraft) {
        BeltLinks.Lookup belts = BeltRoute.lookup(minecraft.level);
        BlockPos center = minecraft.player.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-24, -3, -24), center.offset(24, 3, 24))) {
            int belt = belts.beltAt(pos.asLong());
            if (belt != BeltLinks.NONE && BeltLinks.shape(belt) == BeltShape.STRAIGHT && straightFrom(belts, pos.asLong(), belt)) {
                Direction facing = BeltLinks.facing(belt);
                minecraft.player.setYRot(facing.toYRot());
                minecraft.player.connection.sendCommand(String.format(Locale.ROOT, "tp @s %.2f %.2f %.2f", pos.getX() + 0.5,
                        pos.getY() + BeltBlock.SURFACE + 0.02, pos.getZ() + 0.5));
                JustBelts.LOGGER.info("Belt trace: riding from {} {}", pos, facing);
                return;
            }
        }
        JustBelts.LOGGER.error("Belt trace: no straight stretch to ride on");
    }

    private static boolean straightFrom(BeltLinks.Lookup belts, long start, int belt) {
        long pos = start;
        for (int step = 0; step < RIDE_LENGTH; step++) {
            pos = BlockPos.offset(pos, BeltLinks.facing(belt));
            if (belts.beltAt(pos) != belt) {
                return false;
            }
        }
        return true;
    }

    private static void write() {
        Path file = Minecraft.getInstance().gameDirectory.toPath().resolve("belt_trace.csv");
        try {
            Files.writeString(file, LINES);
            JustBelts.LOGGER.info("Belt trace: {} frames in {}; {}", frame, file, BeltStats.summary());
        } catch (IOException e) {
            JustBelts.LOGGER.error("Belt trace not written", e);
        }
    }
}
