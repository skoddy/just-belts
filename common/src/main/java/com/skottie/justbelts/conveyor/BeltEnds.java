package com.skottie.justbelts.conveyor;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Both end shapes of a belt. Not part of the block state: the server derives them from its belts, the client from
 * neighboring block states. Both look at the same blocks, so they match.
 */
public record BeltEnds(BeltEnd back, BeltEnd front) {
    /** Default for a belt that has not checked its neighbors yet. */
    public static final BeltEnds PLAIN = new BeltEnds(BeltEnd.PLAIN, BeltEnd.PLAIN);
    /** Number of {@link #pack packed} values. */
    public static final int COUNT = BeltEnd.values().length * BeltEnd.values().length;
    private static final BeltEnd[] VALUES = BeltEnd.values();

    public static BeltEnds of(BeltLinks.Lookup belts, long pos, int belt) {
        return new BeltEnds(BeltLinks.back(belts, pos, belt), BeltLinks.front(belts, pos, belt));
    }

    public static BeltEnds of(BlockGetter level, BlockPos pos, BlockState state) {
        return of(BeltRoute.lookup(level), pos.asLong(), BeltBlock.packed(state));
    }

    /** Value from 0 to {@link #COUNT} - 1. */
    public int pack() {
        return back.ordinal() * VALUES.length + front.ordinal();
    }

    public static BeltEnds unpack(int packed) {
        return new BeltEnds(VALUES[packed / VALUES.length], VALUES[packed % VALUES.length]);
    }
}
