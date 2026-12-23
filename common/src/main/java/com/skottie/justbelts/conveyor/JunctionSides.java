package com.skottie.justbelts.conveyor;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/** A block with an opening at each of its four sides. */
public interface JunctionSides {
    /** Whether packages can pass through this side. */
    boolean inUse(BlockState state, Direction side);

    /** Whether the packages come in at this side. Only for sides in use. */
    boolean takesFrom(BlockState state, Direction side);
}
