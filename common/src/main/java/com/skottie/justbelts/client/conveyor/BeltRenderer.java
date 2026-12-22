package com.skottie.justbelts.client.conveyor;

import java.util.ArrayList;
import java.util.List;

import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.client.platform.RenderKey;
import com.skottie.justbelts.client.render.Quads;
import com.skottie.justbelts.conveyor.BeltEnd;
import com.skottie.justbelts.conveyor.BeltEnds;
import com.skottie.justbelts.conveyor.BeltLinks;
import com.skottie.justbelts.conveyor.BeltRoute;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.JunctionBlock;
import com.skottie.justbelts.conveyor.LiftEndChanges;
import com.skottie.justbelts.conveyor.LiftLinks;
import com.skottie.justbelts.conveyor.LiftPart;
import com.skottie.justbelts.conveyor.MergerBlock;
import com.skottie.justbelts.conveyor.RampPath;
import com.skottie.justbelts.port.PortRole;
import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.BeltReplica;
import com.skottie.linecore.TransportLine;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Renders packages, lift trays and curtains. Belts have no block entities, so everything in range is drawn in one pass
 * over {@link ClientBelts}.
 */
public final class BeltRenderer {
    private static final RenderKey<List<Parcel>> PARCELS = ClientPlatform.INSTANCE.renderKey(JustBelts.id("belt_parcels"));
    private static final RenderKey<List<Tray>> TRAYS = ClientPlatform.INSTANCE.renderKey(JustBelts.id("lift_trays"));
    private static final RenderKey<LiftCurtains.Ports> PORTS = ClientPlatform.INSTANCE.renderKey(JustBelts.id("lift_ports"));
    private static final RenderType TRAY = RenderTypes.entitySolid(JustBelts.id("textures/block/lift_tray.png"));
    private static final RenderType TRAY_BRACE = RenderTypes.entitySolid(JustBelts.id("textures/block/lift_rail.png"));
    /** Lighter texture that compensates for the darker shading of downward faces. */
    private static final RenderType TRAY_UNDER = RenderTypes.entitySolid(JustBelts.id("textures/block/lift_tray_under.png"));
    /** Tray size: deck, back brace and front lip. */
    private static final float TRAY_DECK = 1 / 16F;
    /** Small offset against z-fighting. */
    private static final float TRAY_TOP = 0.02F / 16F;
    /** Keeps the lighter underside from showing at the tray edges. */
    private static final float TRAY_EDGE = 0.05F / 16F;
    private static final float TRAY_BRACE_HEIGHT = 1.5F / 16F;
    private static final float TRAY_BRACE_DEPTH = 1 / 16F;
    private static final float TRAY_LIP_HEIGHT = 0.5F / 16F;
    private static final float TRAY_LIP_DEPTH = 0.75F / 16F;
    /** Packages in a shaft sit 1 px towards the posts, so they clear the hatch rim. */
    private static final float SHAFT_OFFSET = -1 / 16F;
    /** Where a package turns inside the lift housing. Hidden between the curtain and the flaps. */
    private static final float HOUSING_TURN_START = 0.47F;
    private static final float HOUSING_TURN = 0.18F;
    /** How far a package may reach into a port before it touches the back plate. */
    private static final float PORT_COVER = 0.75F / 16F;
    static final float HALF_WIDTH = 5 / 16F;
    static final float HEIGHT = 3 / 16F;
    private static final double DRAW_DISTANCE = 48;
    /** Belt ends per position, cached for one frame. */
    private static final Long2IntOpenHashMap ENDS = new Long2IntOpenHashMap();

    private BeltRenderer() {
    }

    public record Parcel(float x, float y, float z, float yaw, float pitch, int cargo, int light) {
    }

    public record Tray(float x, float y, float z, float yaw, int light) {
    }

    private static @Nullable BeltProbe probe;

    public static void watch(@Nullable BeltProbe watcher) {
        probe = watcher;
    }

    static @Nullable BeltProbe probe() {
        return probe;
    }

    public static void onExtract(LevelRenderState levelState, DeltaTracker deltaTracker) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        Vec3 camera = levelState.cameraRenderState.pos;
        float partial = deltaTracker.getGameTimeDeltaPartialTick(false);
        BeltLinks.Lookup belts = BeltRoute.lookup(level);
        ENDS.clear();
        List<Parcel> parcels = new ArrayList<>();
        List<Tray> trays = new ArrayList<>();
        List<LiftCurtains.Port> ports = new ArrayList<>();
        List<LiftCurtains.Hood> hoods = new ArrayList<>();
        LongOpenHashSet junctions = new LongOpenHashSet();
        ClientBelts.replica().forEachCell((pos, speed) -> {
            BlockPos block = BlockPos.of(pos);
            if (block.distToCenterSqr(camera) <= DRAW_DISTANCE * DRAW_DISTANCE) {
                BlockState state = level.getBlockState(block);
                if (state.getBlock() instanceof BeltBlock && state.getValue(BeltBlock.PORT).store() != null) {
                    LiftEndChanges.ports().add(pos);
                }
                junctions(belts, pos, junctions);
            }
            int lift = block.distToCenterSqr(camera) > DRAW_DISTANCE * DRAW_DISTANCE ? BeltLinks.NONE : belts.liftAt(pos);
            if (lift != BeltLinks.NONE && LiftLinks.part(lift) == LiftPart.INLET) {
                trays(block, lift, partial, camera, level, belts, trays);
            }
            if (lift != BeltLinks.NONE && LiftCurtains.hasCurtain(lift)) {
                ports.add(new LiftCurtains.Port(block, lift));
                LiftEndChanges.ends().remove(pos);
            }
        });
        // The client belts lag a few ticks behind the block states. Checking both keeps the curtains of new or removed
        // gates.
        LiftEndChanges.junctions().addAll(junctions);
        for (LongIterator linked = LiftEndChanges.junctions().iterator(); linked.hasNext(); ) {
            long pos = linked.nextLong();
            BlockState state = level.getBlockState(BlockPos.of(pos));
            boolean junction = state.getBlock() instanceof JunctionBlock;
            if (!junction || JunctionBlock.SIDES.values().stream().noneMatch(side -> state.getValue(side).linked())) {
                linked.remove();
                junctions.remove(pos);
            } else if (BlockPos.of(pos).distToCenterSqr(camera) <= DRAW_DISTANCE * DRAW_DISTANCE) {
                junctions.add(pos);
            }
        }
        for (long junction : junctions) {
            junctionHoods(level, BlockPos.of(junction), hoods);
        }
        // lift ends the client belts do not know yet
        for (LongIterator ends = LiftEndChanges.ends().iterator(); ends.hasNext(); ) {
            long pos = ends.nextLong();
            int lift = belts.liftAt(pos);
            if (lift == BeltLinks.NONE || !LiftCurtains.hasCurtain(lift)) {
                ends.remove();
            } else if (BlockPos.of(pos).distToCenterSqr(camera) <= DRAW_DISTANCE * DRAW_DISTANCE) {
                ports.add(new LiftCurtains.Port(BlockPos.of(pos), lift));
            }
        }
        BeltReplica.CargoVisitor draw = (pos, distance, cargo, way) -> {
            BlockPos block = BlockPos.of(pos);
            if (block.distToCenterSqr(camera) > DRAW_DISTANCE * DRAW_DISTANCE) {
                return;
            }
            // interpolate between the last tick and this one
            int shown = distance + Math.round(way * (1 - partial));
            long at = pos;
            int lift = belts.liftAt(at);
            if (lift != BeltLinks.NONE && LiftLinks.part(lift) != LiftPart.INLET && shown > TransportLine.UNITS_PER_BLOCK) {
                // the line starts at the inlet gate, so new packages can still be in the block behind
                long behind = LiftLinks.behind(at, lift);
                int before = belts.liftAt(behind);
                if (before != BeltLinks.NONE) {
                    at = behind;
                    lift = before;
                    shown -= TransportLine.UNITS_PER_BLOCK;
                }
            }
            if (lift != BeltLinks.NONE && insideLift(LiftLinks.part(lift), shown)) {
                lifted(BlockPos.of(at), lift, shown / (float) TransportLine.UNITS_PER_BLOCK, cargo, camera, level, parcels);
                return;
            }
            int belt = beltOrPort(belts, at);
            if (belt == BeltLinks.NONE) {
                return;
            }
            // ramps are longer than one block
            int length = BeltLinks.length(belt);
            if (shown < 0) {
                // already partly in the next block
                long next = BeltLinks.next(belts, at, belt);
                if (next == BeltGraph.NOWHERE) {
                    shown = 0;
                } else if (BeltLinks.junctionAt(belts, next)) {
                    // inside the junction after the belt, hidden by its block
                    float along = Math.min(0.5F, -shown / (float) TransportLine.UNITS_PER_BLOCK);
                    parcels.add(parcel(BlockPos.of(next), BeltLinks.pack(BeltLinks.facing(belt), BeltShape.STRAIGHT), 1 - along, cargo,
                            camera, level, belts));
                    return;
                } else {
                    int into = beltOrPort(belts, next);
                    shown += BeltLinks.length(into);
                    at = next;
                    belt = into;
                    length = BeltLinks.length(belt);
                }
            } else if (shown > length) {
                // before the belt's start: on the previous belt or inside the junction behind it
                long from = BeltLinks.from(at, belt);
                long below = BlockPos.offset(from, Direction.DOWN);
                if (!runsInto(belts, from, at) && runsInto(belts, below, at)) {
                    // the belt below the top of a rising ramp
                    from = below;
                }
                int fromBelt = beltOrPort(belts, from);
                Direction out = Direction.getNearest(block.getX() - BlockPos.getX(from), 0, block.getZ() - BlockPos.getZ(from), null);
                if (fromBelt != BeltLinks.NONE) {
                    at = from;
                    belt = fromBelt;
                    shown -= length;
                    length = BeltLinks.length(belt);
                } else if (out != null && BeltLinks.junctionAt(belts, from)) {
                    float along = 1 - Math.min(0.5F, (shown - length) / (float) TransportLine.UNITS_PER_BLOCK);
                    parcels.add(parcel(BlockPos.of(from), BeltLinks.pack(out, BeltShape.STRAIGHT), 1 - along, cargo, camera, level,
                            belts));
                    return;
                } else {
                    shown = length;
                }
            }
            parcels.add(parcel(BlockPos.of(at), belt, Math.clamp(shown, 0, length) / (float) length, cargo, camera, level, belts));
        };
        ClientBelts.replica().forEachCargo(draw);
        // Packages that left their line in the last tick. Nothing else draws the last bit of their way into a port or
        // junction, so they would disappear early.
        ClientBelts.replica().forEachLeft((pos, distance, cargo, way, speed) -> {
            int belt = belts.beltAt(pos);
            if (belt == BeltLinks.NONE) {
                return;
            }
            long next = BeltLinks.next(belts, pos, belt);
            boolean intoJunction = distance < 0 && next != BeltGraph.NOWHERE && BeltLinks.junctionAt(belts, next);
            if (!intoJunction && !(distance == 0 && intoPort(level, BlockPos.of(pos), belt))) {
                return;
            }
            int toGo = way - Math.round(speed * partial);
            if (toGo > 0) {
                draw.visit(pos, distance + toGo, cargo, 0);
            }
        });
        if (probe != null) {
            probe.frame(partial, camera, parcels, trays);
        }
        if (!parcels.isEmpty()) {
            ClientPlatform.INSTANCE.putRenderData(levelState, PARCELS, parcels);
        }
        if (!trays.isEmpty()) {
            ClientPlatform.INSTANCE.putRenderData(levelState, TRAYS, trays);
        }
        // same lag as above, for belts with a port
        for (LongIterator portBelts = LiftEndChanges.ports().iterator(); portBelts.hasNext(); ) {
            long pos = portBelts.nextLong();
            LiftCurtains.Hood hood = portHood(level.getBlockState(BlockPos.of(pos)), BlockPos.of(pos));
            if (hood == null) {
                portBelts.remove();
            } else if (BlockPos.of(pos).distToCenterSqr(camera) <= DRAW_DISTANCE * DRAW_DISTANCE) {
                hoods.add(hood);
            }
        }
        if (!ports.isEmpty() || !hoods.isEmpty()) {
            ClientPlatform.INSTANCE.putRenderData(levelState, PORTS, LiftCurtains.ports(ports, hoods, parcels, camera, level));
        }
    }

    /** Curtain of the port on this belt, or null. Does not move if the port is neither input nor output. */
    private static LiftCurtains.@Nullable Hood portHood(BlockState state, BlockPos pos) {
        Direction store = state.getBlock() instanceof BeltBlock ? state.getValue(BeltBlock.PORT).store() : null;
        if (store == null) {
            return null;
        }
        return new LiftCurtains.Hood(pos, store, BeltBlock.portRole(state) == PortRole.OUTPUT, pos, LiftCurtains.PORT_WALL);
    }

    /** Adds the junctions connected to the belt at {@code pos}. */
    private static void junctions(BeltLinks.Lookup belts, long pos, LongOpenHashSet found) {
        int belt = belts.beltAt(pos);
        if (belt == BeltLinks.NONE) {
            return;
        }
        long next = BeltLinks.next(belts, pos, belt);
        if (next != BeltGraph.NOWHERE && BeltLinks.junctionAt(belts, next)) {
            found.add(next);
        }
        long from = BeltLinks.from(belts, pos, belt);
        if (from != BeltGraph.NOWHERE && BeltLinks.junctionAt(belts, from)) {
            found.add(from);
        }
    }

    /** Curtains of the linked sides. Unlinked sides have theirs in the block model. */
    private static void junctionHoods(ClientLevel level, BlockPos pos, List<LiftCurtains.Hood> hoods) {
        BlockState state = level.getBlockState(pos);
        boolean merges = state.getBlock() instanceof MergerBlock;
        if (!(state.getBlock() instanceof JunctionBlock)) {
            return;
        }
        Direction facing = state.getValue(HorizontalDirectionalBlock.FACING);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (state.getValue(JunctionBlock.SIDES.get(side)).linked()) {
                hoods.add(new LiftCurtains.Hood(pos, side, merges ? side != facing : side == facing.getOpposite(), pos.relative(side),
                        LiftCurtains.ENTRANCE_WALL));
            }
        }
    }

    private static boolean insideLift(LiftPart part, int shown) {
        return switch (part) {
            case INLET -> shown <= TransportLine.UNITS_PER_BLOCK;
            case OUTLET -> shown >= 0;
            default -> true;
        };
    }

    private static int beltOrPort(BeltLinks.Lookup belts, long pos) {
        int belt = belts.beltAt(pos);
        if (belt != BeltLinks.NONE) {
            return belt;
        }
        int lift = belts.liftAt(pos);
        return lift == BeltLinks.NONE ? BeltLinks.NONE : LiftLinks.asBelt(lift);
    }

    /**
     * Position of a package inside a lift block. Every lift block counts as one block of travel: half level and half
     * vertical at the ends, all vertical in the shaft.
     */
    private static void lifted(BlockPos pos, int lift, float left, int cargo, Vec3 camera, ClientLevel level, List<Parcel> parcels) {
        float along = Math.clamp(1 - left, 0, 1);
        LiftPart part = LiftLinks.part(lift);
        Direction front = LiftLinks.front(lift);
        // relative to the block center
        float past = along - 0.5F;
        float rise = switch (part) {
            case INLET -> Math.max(0, past);
            case OUTLET -> Math.min(0, past);
            default -> past;
        };
        float toPort = part == LiftPart.INLET ? Math.max(0, -past) * 2 : part == LiftPart.OUTLET ? Math.max(0, past) * 2 : 0;
        Direction port = LiftLinks.port(lift);
        float x = 0.5F + front.getStepX() * SHAFT_OFFSET * (1 - toPort) + port.getStepX() * 0.5F * toPort;
        float z = 0.5F + front.getStepZ() * SHAFT_OFFSET * (1 - toPort) + port.getStepZ() * 0.5F * toPort;
        float y = BeltBlock.SURFACE + (LiftLinks.down(lift) ? -rise : rise);
        parcels.add(new Parcel((float) (pos.getX() + x - camera.x), (float) (pos.getY() + y - camera.y), (float) (pos.getZ() + z - camera.z),
                liftedYaw(lift, along), 0, cargo, LevelRenderer.getLightCoords(level, pos)));
    }

    /**
     * Yaw of a package inside a lift. It follows the belt at the ports and the tray in the shaft. The turn happens
     * inside the housing, out of sight.
     */
    private static float liftedYaw(int lift, float along) {
        Direction front = LiftLinks.front(lift);
        float onTray = -(LiftLinks.down(lift) ? front : front.getOpposite()).toYRot() + 180;
        float throughPort = -LiftLinks.way(lift).toYRot() + 180;
        float turned = switch (LiftLinks.part(lift)) {
            case INLET -> 1 - Math.clamp((along - HOUSING_TURN_START) / HOUSING_TURN, 0, 1);
            case OUTLET -> Math.clamp((along - (1 - HOUSING_TURN_START - HOUSING_TURN)) / HOUSING_TURN, 0, 1);
            default -> 0;
        };
        return onTray + Mth.wrapDegrees(throughPort - onTray) * turned;
    }

    /**
     * Trays of one lift, evenly spaced along the shaft. The inlet only releases a package when a tray is at the gate,
     * so packages and trays line up without being linked.
     */
    private static void trays(BlockPos pos, int inlet, float partial, Vec3 camera, ClientLevel level, BeltLinks.Lookup belts, List<Tray> trays) {
        int blocks = 1;
        long at = pos.asLong();
        int lift = inlet;
        while (lift != BeltLinks.NONE && LiftLinks.part(lift) != LiftPart.OUTLET) {
            at = LiftLinks.ahead(at, lift);
            lift = belts.liftAt(at);
            blocks++;
        }
        Direction front = LiftLinks.front(inlet);
        Direction along = LiftLinks.down(inlet) ? Direction.DOWN : Direction.UP;
        float x = (float) (pos.getX() + 0.5 + front.getStepX() * SHAFT_OFFSET - camera.x);
        float z = (float) (pos.getZ() + 0.5 + front.getStepZ() * SHAFT_OFFSET - camera.z);
        BeltReplica.Chain chain = ClientBelts.replica().chainAt(LiftLinks.ahead(pos.asLong(), inlet));
        float drawn = chain == null ? 0 : chain.travelled() - chain.step() * (1 - partial);
        float past = (drawn % TransportLine.ITEM_SPACING + TransportLine.ITEM_SPACING) % TransportLine.ITEM_SPACING / TransportLine.ITEM_SPACING;
        for (int tray = 0; tray + past < blocks - 1; tray++) {
            float y = (float) (pos.getY() + BeltBlock.SURFACE + along.getStepY() * (tray + past) - camera.y);
            trays.add(new Tray(x, y, z, -front.toYRot() + 180, LevelRenderer.getLightCoords(level, pos.relative(along, Math.round(tray + past)))));
        }
    }

    /** {@code left} is the remaining way through the block, from 0 to 1. Ramps use the length of the slope. */
    private static Parcel parcel(BlockPos pos, int belt, float left, int cargo, Vec3 camera, ClientLevel level, BeltLinks.Lookup belts) {
        Direction facing = BeltLinks.facing(belt);
        BeltShape shape = BeltLinks.shape(belt);
        Slope here = Slope.at(level, pos, shape);
        // horizontal progress through the block
        float along = here == null ? 1 - left : here.along(1 - left);
        // belt space: running north, origin at the block center
        float x = 0;
        float z = 0.5F - along;
        float y = BeltBlock.SURFACE;
        float turn = 0;
        switch (shape) {
            case CURVE_LEFT, CURVE_RIGHT -> {
                float side = shape == BeltShape.CURVE_LEFT ? 1 : -1;
                double angle = (1 - along) * Math.PI / 2;
                x = side * ((float) Math.cos(angle) / 2 - 0.5F);
                z = (float) Math.sin(angle) / 2 - 0.5F;
                turn = -side * (1 - along) * 90;
            }
            default -> {
            }
        }
        // The package is rigid: front and back rest on the surface, so it bridges hollows and tips over crests. On
        // rising ground its center rests on the surface.
        float pitch = 0;
        if (here != null || along < HALF_WIDTH || along > 1 - HALF_WIDTH) {
            long at = pos.asLong();
            float back = height(level, belts, at, belt, here, along - HALF_WIDTH);
            float front = height(level, belts, at, belt, here, along + HALF_WIDTH);
            y += Math.max(height(level, belts, at, belt, here, along), (back + front) / 2);
            pitch = (float) Math.toDegrees(Math.atan2(front - back, 2 * HALF_WIDTH));
        }
        float shift = portShift(level, pos, belt, along, cargo);
        if (shift != 0) {
            double heading = shape == BeltShape.STRAIGHT ? 0 : (1 - Math.clamp(along, 0, 1)) * Math.PI / 2;
            x += shift * (shape == BeltShape.CURVE_LEFT ? 1 : -1) * (float) Math.sin(heading);
            z -= shift * (float) Math.cos(heading);
        }
        float worldX = x;
        float worldZ = z;
        switch (facing) {
            case EAST -> {
                worldX = -z;
                worldZ = x;
            }
            case SOUTH -> {
                worldX = -x;
                worldZ = -z;
            }
            case WEST -> {
                worldX = z;
                worldZ = -x;
            }
            default -> {
            }
        }
        return new Parcel((float) (pos.getX() + 0.5 + worldX - camera.x), (float) (pos.getY() + y - camera.y),
                (float) (pos.getZ() + 0.5 + worldZ - camera.z), -facing.toYRot() + 180 + turn, pitch, cargo, LevelRenderer.getLightCoords(level, pos));
    }

    /**
     * Shifts packages near a port so they slide out from behind the back plate and disappear behind it, instead of
     * popping in and out at the store's face.
     */
    private static float portShift(ClientLevel level, BlockPos pos, int belt, float along, int cargo) {
        BlockState state = level.getBlockState(pos);
        if (BeltLinks.shape(belt).isRamp() || !(state.getBlock() instanceof BeltBlock)) {
            return 0;
        }
        Direction store = state.getValue(BeltBlock.PORT).store();
        if (store == null) {
            return 0;
        }
        float hidden = BeltItems.reach(cargo) - PORT_COVER;
        if (hidden <= 0) {
            return 0;
        }
        if (BeltLinks.from(pos.asLong(), belt) == pos.relative(store).asLong()) {
            return -hidden * Math.max(0, 1 - 2 * along);
        }
        return BeltLinks.facing(belt) == store ? hidden * Math.max(0, 2 * along - 1) : 0;
    }

    private static boolean intoPort(ClientLevel level, BlockPos pos, int belt) {
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof BeltBlock && state.getValue(BeltBlock.PORT).store() == BeltLinks.facing(belt);
    }

    /** Path of a belt that is not flat, and whether packages travel it upwards. */
    private record Slope(RampPath path, boolean rising) {
        /** Length of a curve along its center line, in blocks. */
        private static final double CURVE = Math.PI / 4;

        /** Null for flat belts. */
        static @Nullable Slope at(ClientLevel level, BlockPos pos, BeltShape shape) {
            BlockState state = level.getBlockState(pos);
            BeltEnds ends = state.getBlock() instanceof BeltBlock ? ends(level, pos, state) : null;
            if (!shape.isRamp()) {
                RampPath path = ends != null ? RampPath.level(ends.back(), ends.front(), shape == BeltShape.STRAIGHT ? 1 : CURVE) : null;
                return path == null ? null : new Slope(path, true);
            }
            BeltEnd back = ends != null ? ends.back() : BeltEnd.ROUND;
            BeltEnd front = ends != null ? ends.front() : BeltEnd.ROUND;
            return new Slope(RampPath.of(shape, back, front), shape == BeltShape.RAMP_UP);
        }

        private static BeltEnds ends(ClientLevel level, BlockPos pos, BlockState state) {
            long at = pos.asLong();
            if (!ENDS.containsKey(at)) {
                ENDS.put(at, BeltEnds.of(level, pos, state).pack());
            }
            return BeltEnds.unpack(ENDS.get(at));
        }

        float along(float part) {
            return (float) (rising ? path.along(part) : 1 - path.along(1 - part));
        }

        /** Height above the surface of a level belt. */
        float height(float along) {
            return (float) path.up(rising ? along : 1 - along);
        }
    }

    /**
     * Surface height at any point, also slightly before and after the block, where it continues on the neighboring
     * belt.
     */
    private static float height(ClientLevel level, BeltLinks.Lookup belts, long at, int belt, @Nullable Slope here, float along) {
        if (along >= 0 && along <= 1) {
            return here == null ? 0 : here.height(along);
        }
        boolean ahead = along > 1;
        float edge = here == null ? 0 : here.height(ahead ? 1 : 0);
        long beside;
        if (ahead) {
            beside = BeltLinks.next(belts, at, belt);
        } else {
            // a rising ramp is fed from the same level or from a ramp one block below
            long behind = BeltLinks.from(at, belt);
            long below = BlockPos.offset(behind, Direction.DOWN);
            beside = runsInto(belts, behind, at) ? behind : runsInto(belts, below, at) ? below : BeltGraph.NOWHERE;
        }
        int other = beside == BeltGraph.NOWHERE ? BeltLinks.NONE : belts.beltAt(beside);
        Slope slope = other == BeltLinks.NONE ? null : Slope.at(level, BlockPos.of(beside), BeltLinks.shape(other));
        if (slope == null) {
            return edge;
        }
        return ahead ? edge + slope.height(along - 1) - slope.height(0) : edge + slope.height(along + 1) - slope.height(1);
    }

    private static boolean runsInto(BeltLinks.Lookup belts, long from, long at) {
        int belt = belts.beltAt(from);
        return belt != BeltLinks.NONE && BeltLinks.next(belts, from, belt) == at;
    }

    public static void onSubmit(LevelRenderState levelState, PoseStack poses, SubmitNodeCollector collector) {
        List<Parcel> parcels = ClientPlatform.INSTANCE.renderData(levelState, PARCELS);
        List<Tray> trays = ClientPlatform.INSTANCE.renderData(levelState, TRAYS);
        LiftCurtains.Ports ports = ClientPlatform.INSTANCE.renderData(levelState, PORTS);
        Matrix4f rotation = new Matrix4f();
        for (Tray tray : trays == null ? List.<Tray>of() : trays) {
            poses.pushPose();
            poses.translate(tray.x(), tray.y(), tray.z());
            poses.mulPose(rotation.rotationY((float) Math.toRadians(tray.yaw())));
            poses.translate(-0.5F, -1, -0.5F);
            float left = 0.5F - HALF_WIDTH;
            float right = 0.5F + HALF_WIDTH;
            float front = left - TRAY_LIP_DEPTH;
            float braceFront = right - TRAY_BRACE_DEPTH;
            float deck = 1 - TRAY_DECK;
            float braceFoot = deck - TRAY_BRACE_HEIGHT;
            float lipTop = 1 + TRAY_LIP_HEIGHT;
            collector.submitCustomGeometry(poses, TRAY, (pose, buffer) -> {
                Quads.texturedBox(pose, buffer, tray.light(), left, deck, left, right, 1, right);
                Quads.texturedBox(pose, buffer, tray.light(), left, braceFoot, braceFront, right, deck, right);
                Quads.texturedBox(pose, buffer, tray.light(), left, deck, front, right, lipTop, left);
            });
            collector.submitCustomGeometry(poses, TRAY_BRACE, (pose, buffer) -> {
                for (float x : new float[] {left - TRAY_TOP, right + TRAY_TOP}) {
                    Quads.texturedBox(pose, buffer, tray.light(), x, deck, left, x, 1, right);
                    Quads.texturedBox(pose, buffer, tray.light(), x, braceFoot, braceFront, x, deck, right);
                    Quads.texturedBox(pose, buffer, tray.light(), x, deck, front, x, lipTop, left);
                }
            });
            // downward faces use the lighter texture
            collector.submitCustomGeometry(poses, TRAY_UNDER, (pose, buffer) -> {
                Quads.texturedBox(pose, buffer, tray.light(), left + TRAY_EDGE, deck - TRAY_TOP, front + TRAY_EDGE,
                        right - TRAY_EDGE, deck - TRAY_TOP, right - TRAY_EDGE);
                Quads.texturedBox(pose, buffer, tray.light(), left + TRAY_EDGE, braceFoot - TRAY_TOP, braceFront + TRAY_EDGE,
                        right - TRAY_EDGE, braceFoot - TRAY_TOP, right - TRAY_EDGE);
            });
            poses.popPose();
        }
        if (ports != null) {
            LiftCurtains.submit(ports, poses, collector);
        }
        for (Parcel parcel : parcels == null ? List.<Parcel>of() : parcels) {
            poses.pushPose();
            poses.translate(parcel.x(), parcel.y(), parcel.z());
            float yaw = (float) Math.toRadians(parcel.yaw());
            poses.mulPose(rotation.rotationY(yaw).rotateX((float) Math.toRadians(parcel.pitch())));
            BeltItems.submit(poses, collector, parcel.cargo(), parcel.light());
            poses.popPose();
        }
    }

    /** The cached looks hold baked quads, which become invalid on a resource reload. */
    public static void onModelsBaked() {
        BeltItems.forget();
    }
}
