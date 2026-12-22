package com.skottie.justbelts.conveyor;

import org.jspecify.annotations.Nullable;

import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.TransportLine;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Works out how belts connect. The server uses its store (which also knows unloaded chunks), the client uses loaded
 * blocks. A belt is packed into an int: facing, shape and tier.
 */
public final class BeltLinks {
    /** No belt. */
    public static final int NONE = -1;

    /** Access to belts and other blocks by packed position. */
    @FunctionalInterface
    public interface Lookup {
        int beltAt(long pos);

        /** Facing of the splitter, or null. Input at the back, outputs on the other three sides. */
        default @Nullable Direction splitterAt(long pos) {
            return null;
        }

        /** Facing of the merger, or null. Output at the front, inputs on the other three sides. */
        default @Nullable Direction mergerAt(long pos) {
            return null;
        }

        /** Packed by {@link LiftLinks}. {@link #NONE} if there is no working lift. */
        default int liftAt(long pos) {
            return NONE;
        }

        default boolean portAt(long pos, Direction store) {
            return false;
        }
    }

    private BeltLinks() {
    }

    /** Without a tier. */
    public static int pack(Direction facing, BeltShape shape) {
        return pack(facing, shape, BeltTier.SIMPLE);
    }

    public static int pack(Direction facing, BeltShape shape, BeltTier tier) {
        return facing.get2DDataValue() | shape.ordinal() << 2 | tier.ordinal() << 5;
    }

    public static Direction facing(int belt) {
        return Direction.from2DDataValue(belt & 3);
    }

    public static BeltShape shape(int belt) {
        return BeltShape.values()[belt >> 2 & 7];
    }

    /**
     * Length of a ramp in units: 1.5 blocks. The real surface is 22.6 to 23.4 px depending on the ends. 24 px is used
     * for all of them, so the length does not depend on neighbors and the texture (one mark every 4 px) lines up at
     * every seam.
     */
    public static final int RAMP_LENGTH = TransportLine.UNITS_PER_BLOCK * 3 / 2;

    /**
     * Length of a curve in units: 3/4 block. The center line is 12.6 px, rounded to 12 so the texture lines up at the
     * seams. Using a full block would make packages visibly slower than the belt surface.
     */
    public static final int CURVE_LENGTH = TransportLine.UNITS_PER_BLOCK * 3 / 4;

    /** See BeltGraph#setBelt. */
    public static int length(int belt) {
        if (belt == NONE) {
            return TransportLine.UNITS_PER_BLOCK;
        }
        BeltShape shape = shape(belt);
        return shape.isRamp() ? RAMP_LENGTH : shape.isCurve() ? CURVE_LENGTH : TransportLine.UNITS_PER_BLOCK;
    }

    public static BeltTier tier(int belt) {
        return BeltTier.values()[belt >> 5];
    }

    /**
     * Block this belt feeds, or {@link BeltGraph#NOWHERE}. Belts only accept from behind or from the side of their
     * curve ({@link #from}). Pointing at another side of a belt does not connect.
     */
    public static long next(Lookup belts, long pos, int belt) {
        return next(belts, pos, belt, false);
    }

    /** With {@code anySide}, connects to any side of the next belt. Needed to work out its shape ({@link #feeds}). */
    private static long next(Lookup belts, long pos, int belt, boolean anySide) {
        Direction facing = facing(belt);
        long ahead = BlockPos.offset(pos, facing);
        if (shape(belt) == BeltShape.RAMP_UP) {
            long above = BlockPos.offset(ahead, Direction.UP);
            int aboveBelt = belts.beltAt(above);
            if (aboveBelt != NONE && accepts(aboveBelt, facing, shape(aboveBelt) != BeltShape.RAMP_DOWN) && (anySide || takesFrom(above, aboveBelt, pos))
                    || entersLift(belts, above, facing) || aboveBelt == NONE && entersJunction(belts, above, facing)) {
                return above;
            }
            // crest of a hill
            int aheadBelt = belts.beltAt(ahead);
            return aheadBelt != NONE && shape(aheadBelt) == BeltShape.RAMP_DOWN && facing(aheadBelt) == facing ? ahead : BeltGraph.NOWHERE;
        }
        int aheadBelt = belts.beltAt(ahead);
        if (aheadBelt != NONE && shape(aheadBelt) != BeltShape.RAMP_DOWN) {
            return accepts(aheadBelt, facing, true) && (anySide || takesFrom(ahead, aheadBelt, pos)) ? ahead : BeltGraph.NOWHERE;
        }
        // a falling ramp starts one block higher and does not accept level belts, so keep looking below it
        if (aheadBelt == NONE && entersLift(belts, ahead, facing)) {
            return ahead;
        }
        if (aheadBelt == NONE && junctionAt(belts, ahead)) {
            return entersJunction(belts, ahead, facing) ? ahead : BeltGraph.NOWHERE;
        }
        long below = BlockPos.offset(ahead, Direction.DOWN);
        int belowBelt = belts.beltAt(below);
        return belowBelt != NONE && shape(belowBelt) == BeltShape.RAMP_DOWN && facing(belowBelt) == facing ? below : BeltGraph.NOWHERE;
    }

    /**
     * Whether placing a belt at {@code pos} would redirect a neighboring belt that already leads somewhere else. Routes
     * must not do that.
     */
    public static boolean takesOver(Lookup before, Lookup after, long pos) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    long beside = BlockPos.offset(pos, dx, dy, dz);
                    int belt = before.beltAt(beside);
                    if (beside == pos || belt == NONE) {
                        continue;
                    }
                    long was = next(before, beside, belt);
                    // pointing at it is enough, the belt there may become a curve
                    if (was != BeltGraph.NOWHERE && was != pos && next(after, beside, belt, true) == pos) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Ramps only accept from behind. */
    private static boolean accepts(int belt, Direction direction, boolean levelEntry) {
        return levelEntry && (!shape(belt).isRamp() || facing(belt) == direction);
    }

    private static boolean takesFrom(long pos, int belt, long giver) {
        long from = from(pos, belt);
        return from == giver || from == BlockPos.offset(giver, Direction.UP);
    }

    private static boolean entersJunction(Lookup belts, long pos, Direction facing) {
        return junctionTakesFrom(belts, pos, facing.getOpposite());
    }

    private static boolean entersLift(Lookup belts, long pos, Direction facing) {
        int lift = belts.liftAt(pos);
        return lift != NONE && LiftLinks.part(lift) == LiftPart.INLET && LiftLinks.way(lift) == facing;
    }

    /** Block this belt takes from, whether or not it delivers. */
    public static long from(long pos, int belt) {
        Direction facing = facing(belt);
        return switch (shape(belt)) {
            case STRAIGHT, RAMP_UP -> BlockPos.offset(pos, facing.getOpposite());
            case CURVE_LEFT -> BlockPos.offset(pos, facing.getCounterClockWise());
            case CURVE_RIGHT -> BlockPos.offset(pos, facing.getClockWise());
            case RAMP_DOWN -> BlockPos.offset(BlockPos.offset(pos, facing.getOpposite()), Direction.UP);
        };
    }

    /** Same, but only if a junction there has an output on this side. */
    public static long from(Lookup belts, long pos, int belt) {
        long from = from(pos, belt);
        Direction merger = belts.mergerAt(from);
        if (merger != null) {
            long output = BlockPos.offset(from, merger);
            return pos == output || pos == BlockPos.offset(output, Direction.DOWN) ? from : BeltGraph.NOWHERE;
        }
        Direction splitter = belts.splitterAt(from);
        if (splitter == null) {
            return from;
        }
        long input = BlockPos.offset(from, splitter.getOpposite());
        return pos == input || pos == BlockPos.offset(input, Direction.DOWN) ? BeltGraph.NOWHERE : from;
    }

    public static boolean junctionGivesTo(Lookup belts, long pos, Direction side) {
        Direction splitter = belts.splitterAt(pos);
        if (splitter != null) {
            return side != splitter.getOpposite();
        }
        return belts.mergerAt(pos) == side;
    }

    public static boolean junctionTakesFrom(Lookup belts, long pos, Direction side) {
        Direction splitter = belts.splitterAt(pos);
        if (splitter != null) {
            return side == splitter.getOpposite();
        }
        Direction merger = belts.mergerAt(pos);
        return merger != null && merger != side;
    }

    /** Whether an output of one junction directly touches an input of the other. */
    public static boolean junctionFeedsJunction(Lookup belts, long pos, Direction side) {
        return junctionGivesTo(belts, pos, side) && junctionTakesFrom(belts, BlockPos.offset(pos, side), side.getOpposite());
    }

    public static boolean junctionAt(Lookup belts, long pos) {
        return belts.splitterAt(pos) != null || belts.mergerAt(pos) != null;
    }

    /**
     * Shape of a level belt based on what feeds it. A curve stays a curve while its side is still fed, so placing
     * another belt never breaks a running line. Otherwise it only curves if nothing comes from behind and exactly one
     * side feeds it. Ports and junction outputs keep an existing curve but never create one.
     */
    public static BeltShape levelShape(Lookup belts, long pos, Direction facing, BeltShape now) {
        boolean left = feeds(belts, pos, facing.getCounterClockWise());
        boolean right = feeds(belts, pos, facing.getClockWise());
        if (now == BeltShape.CURVE_LEFT && gives(belts, pos, facing.getCounterClockWise())
                || now == BeltShape.CURVE_RIGHT && gives(belts, pos, facing.getClockWise())) {
            return now;
        }
        long behind = BlockPos.offset(pos, facing.getOpposite());
        Direction splitter = belts.splitterAt(behind);
        if (gives(belts, pos, facing.getOpposite()) || splitter != null && splitter != facing.getOpposite() || belts.mergerAt(behind) == facing) {
            return BeltShape.STRAIGHT;
        }
        if (left == right) {
            return BeltShape.STRAIGHT;
        }
        return left ? BeltShape.CURVE_LEFT : BeltShape.CURVE_RIGHT;
    }

    /**
     * Whether a new belt at {@code side} pointing at this one would connect. Only if nothing feeds it yet, because then
     * it turns into a curve.
     */
    public static boolean takesNewFrom(Lookup belts, long pos, Direction side) {
        int belt = belts.beltAt(pos);
        if (belt == NONE || shape(belt) != BeltShape.STRAIGHT || side.getAxis() == facing(belt).getAxis()) {
            return false;
        }
        Direction facing = facing(belt);
        long behind = BlockPos.offset(pos, facing.getOpposite());
        return !feeds(belts, pos, facing.getOpposite()) && !feeds(belts, pos, facing.getCounterClockWise()) && !feeds(belts, pos, facing.getClockWise())
                && belts.splitterAt(behind) == null && belts.mergerAt(behind) == null;
    }

    /** Shape of the input end. Ports always count as connected. */
    public static BeltEnd back(Lookup belts, long pos, int belt) {
        BeltShape shape = shape(belt);
        Direction facing = facing(belt);
        long behind = shape.isRamp() ? BlockPos.offset(pos, facing.getOpposite()) : BlockPos.offset(from(pos, belt), Direction.DOWN);
        // the feeding belt can be one block higher or lower
        for (int up = shape.isRamp() ? -1 : 0; up <= 1; up++) {
            long from = BlockPos.offset(behind, 0, up, 0);
            int other = belts.beltAt(from);
            if (other == NONE || next(belts, from, other) != pos) {
                continue;
            }
            if (shape.isRamp()) {
                return facing(other) != facing ? BeltEnd.ROUND : shape(other) == shape ? BeltEnd.PLAIN
                        : shape(other).isRamp() ? BeltEnd.TURN : BeltEnd.LEVEL;
            }
            if (shape(other).isRamp()) {
                return shape(other) == BeltShape.RAMP_UP ? BeltEnd.DOWN : BeltEnd.UP;
            }
        }
        if (entranceGives(belts, pos, belt)) {
            return BeltEnd.GATE;
        }
        if (shape.isRamp()) {
            // the upper end of a falling ramp is one block higher
            long end = shape == BeltShape.RAMP_DOWN ? BlockPos.offset(behind, Direction.UP) : behind;
            boolean given = runsInto(belts, end, pos) || junctionAt(belts, end);
            return given ? BeltEnd.ROUND : BeltEnd.CAP;
        }
        if (shape != BeltShape.STRAIGHT) {
            return BeltEnd.PLAIN;
        }
        long level = BlockPos.offset(pos, facing.getOpposite());
        boolean given = junctionAt(belts, level) ? from(belts, pos, belt) != BeltGraph.NOWHERE
                : feeds(belts, pos, facing.getOpposite()) || belts.portAt(pos, facing.getOpposite());
        return given ? BeltEnd.PLAIN : BeltEnd.CAP;
    }

    /** Shape of the output end. */
    public static BeltEnd front(Lookup belts, long pos, int belt) {
        BeltShape shape = shape(belt);
        Direction facing = facing(belt);
        long next = next(belts, pos, belt);
        int other = next == BeltGraph.NOWHERE ? NONE : belts.beltAt(next);
        if (next != BeltGraph.NOWHERE && (junctionAt(belts, next) || belts.liftAt(next) != NONE)) {
            return BeltEnd.GATE;
        }
        if (shape.isRamp()) {
            if (next == BeltGraph.NOWHERE) {
                return BeltEnd.CAP;
            }
            if (other == NONE) {
                return BeltEnd.ROUND;
            }
            if (shape(other).isRamp()) {
                return facing(other) != facing ? BeltEnd.ROUND : shape(other) == shape ? BeltEnd.PLAIN : BeltEnd.TURN;
            }
            return sharesArc(next, other, pos) ? BeltEnd.LEVEL : BeltEnd.ROUND;
        }
        if (other != NONE && shape(other).isRamp()) {
            return shape(other) == BeltShape.RAMP_UP ? BeltEnd.UP : BeltEnd.DOWN;
        }
        // feeds a port
        return next == BeltGraph.NOWHERE && !belts.portAt(pos, facing) ? BeltEnd.CAP : BeltEnd.PLAIN;
    }

    /** Whether a junction output or lift outlet is directly behind this belt. */
    private static boolean entranceGives(Lookup belts, long pos, int belt) {
        long from = from(pos, belt);
        if (junctionAt(belts, from)) {
            return from(belts, pos, belt) != BeltGraph.NOWHERE;
        }
        int lift = belts.liftAt(from);
        return lift != NONE && LiftLinks.part(lift) == LiftPart.OUTLET && next(belts, from, LiftLinks.asBelt(lift), true) == pos;
    }

    /** Only if {@code ramp} is at the back of the level belt. Belts fed from the side have no arc. */
    private static boolean sharesArc(long pos, int level, long ramp) {
        long from = from(pos, level);
        return BlockPos.getX(from) == BlockPos.getX(ramp) && BlockPos.getZ(from) == BlockPos.getZ(ramp);
    }

    /** Whether a belt, port or junction output feeds this belt from {@code side}. */
    private static boolean gives(Lookup belts, long pos, Direction side) {
        return feeds(belts, pos, side) || belts.portAt(pos, side) || junctionGivesTo(belts, BlockPos.offset(pos, side), side.getOpposite());
    }

    /**
     * Next blocks after a line that ends at {@code last}, looking through directly connected junctions. Empty if the
     * line ends there or feeds a store.
     */
    public static long[] after(Lookup belts, long last) {
        int lift = belts.liftAt(last);
        if (lift != NONE && LiftLinks.part(lift) != LiftPart.OUTLET) {
            return new long[] {LiftLinks.ahead(last, lift)};
        }
        int belt = lift != NONE ? LiftLinks.asBelt(lift) : belts.beltAt(last);
        long next = belt == NONE ? BeltGraph.NOWHERE : next(belts, last, belt);
        if (next == BeltGraph.NOWHERE) {
            return new long[0];
        }
        if (!junctionAt(belts, next)) {
            return new long[] {next};
        }
        LongArrayList found = new LongArrayList(3);
        LongArrayList junctions = new LongArrayList(1);
        junctions.add(next);
        for (int i = 0; i < junctions.size(); i++) {
            long junction = junctions.getLong(i);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                long beside = BlockPos.offset(junction, side);
                if (!junctionGivesTo(belts, junction, side)) {
                    continue;
                }
                if (junctionAt(belts, beside)) {
                    if (junctionFeedsJunction(belts, junction, side) && !junctions.contains(beside)) {
                        junctions.add(beside);
                    }
                } else if (entersLift(belts, beside, side) || takesOut(belts, beside, junction)) {
                    found.add(beside);
                } else if (takesOut(belts, BlockPos.offset(beside, Direction.DOWN), junction)) {
                    found.add(BlockPos.offset(beside, Direction.DOWN));
                }
            }
        }
        return found.toLongArray();
    }

    private static boolean takesOut(Lookup belts, long pos, long junction) {
        int belt = belts.beltAt(pos);
        return belt != NONE && from(belts, pos, belt) == junction;
    }

    /** Also true for a ramp coming from below. */
    private static boolean feeds(Lookup belts, long pos, Direction side) {
        long beside = BlockPos.offset(pos, side);
        return runsInto(belts, beside, pos) || runsInto(belts, BlockPos.offset(beside, Direction.DOWN), pos);
    }

    private static boolean runsInto(Lookup belts, long from, long pos) {
        int belt = belts.beltAt(from);
        if (belt != NONE) {
            return next(belts, from, belt, true) == pos;
        }
        int lift = belts.liftAt(from);
        return lift != NONE && LiftLinks.part(lift) == LiftPart.OUTLET && next(belts, from, LiftLinks.asBelt(lift), true) == pos;
    }
}
