package com.skottie.justbelts.conveyor;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Packs a block of a working lift into an int: part, direction, port side, side of the bottom port, tier and running state. */
public final class LiftLinks {
    private LiftLinks() {
    }

    public static int pack(LiftPart part, boolean down, Direction port, Direction front, BeltTier tier) {
        return part.ordinal() | (down ? 1 : 0) << 2 | port.get2DDataValue() << 3 | front.get2DDataValue() << 5 | tier.ordinal() << 7;
    }

    public static LiftPart part(int lift) {
        return LiftPart.values()[lift & 3];
    }

    public static boolean down(int lift) {
        return (lift >> 2 & 1) != 0;
    }

    public static Direction port(int lift) {
        return Direction.from2DDataValue(lift >> 3 & 3);
    }

    /** Travel direction through the port. */
    public static Direction way(int lift) {
        return part(lift) == LiftPart.OUTLET ? port(lift) : port(lift).getOpposite();
    }

    /** Side of the lift's bottom port. Packages in the shaft are turned to it. */
    public static Direction front(int lift) {
        return Direction.from2DDataValue(lift >> 5 & 3);
    }

    public static BeltTier tier(int lift) {
        return BeltTier.values()[lift >> 7 & 3];
    }

    public static boolean running(int lift) {
        return (lift >> 9 & 1) != 0;
    }

    /** 0 while stopped. */
    public static int speed(int lift) {
        return running(lift) ? tier(lift).speed() : 0;
    }

    public static int withMotion(int lift, BeltTier tier, boolean running) {
        return lift & 0x7F | tier.ordinal() << 7 | (running ? 1 : 0) << 9;
    }

    public static int withPlace(int lift, LiftPart part, boolean down) {
        return lift & ~7 | part.ordinal() | (down ? 1 : 0) << 2;
    }

    /** The port as seen by neighboring belts. */
    public static int asBelt(int lift) {
        return BeltLinks.pack(way(lift), BeltShape.STRAIGHT, tier(lift));
    }

    /** Within the lift only. */
    public static long ahead(long pos, int lift) {
        return BlockPos.offset(pos, down(lift) ? Direction.DOWN : Direction.UP);
    }

    /** Within the lift only. */
    public static long behind(long pos, int lift) {
        return BlockPos.offset(pos, down(lift) ? Direction.UP : Direction.DOWN);
    }
}
