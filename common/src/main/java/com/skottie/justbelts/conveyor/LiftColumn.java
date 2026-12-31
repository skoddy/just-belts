package com.skottie.justbelts.conveyor;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.config.ServerConfig;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Keeps the blocks of a lift consistent. All lift blocks stacked on each other form one lift: ends, shafts between
 * them, and an open side that matches the port of the bottom block. The direction is set by {@link BeltStore}.
 */
final class LiftColumn {
    private LiftColumn() {
    }

    private static boolean isLift(BlockState state) {
        return state.getBlock() instanceof CargoLiftBlock;
    }

    /** State for a newly placed block, joined with the lift above or below. Null if it would exceed the max height. */
    static @Nullable BlockState forPlacing(BlockGetter level, BlockPos pos, Direction look, BlockState block) {
        BlockState below = level.getBlockState(pos.below());
        BlockState above = level.getBlockState(pos.above());
        int under = isLift(below) ? length(level, pos.below(), Direction.DOWN) : 0;
        int over = isLift(above) ? length(level, pos.above(), Direction.UP) : 0;
        if (under + 1 + over > ServerConfig.LIFT_MAX_HEIGHT.get()) {
            return null;
        }
        Direction port = look.getOpposite();
        boolean down = under > 0 ? below.getValue(CargoLiftBlock.DOWN) : over > 0 && above.getValue(CargoLiftBlock.DOWN);
        LiftPart part = under > 0 && over > 0 ? LiftPart.SHAFT : under > 0 ? LiftPart.top(down) : over > 0 ? LiftPart.bottom(down) : LiftPart.SINGLE;
        Direction front = under > 0 ? below.getValue(CargoLiftBlock.FACING) : port;
        return block.setValue(CargoLiftBlock.PORT, port).setValue(CargoLiftBlock.FACING, front).setValue(CargoLiftBlock.PART, part)
                .setValue(CargoLiftBlock.DOWN, part != LiftPart.SINGLE && down);
    }

    /** Number of lift blocks from {@code start} in one direction. */
    private static int length(BlockGetter level, BlockPos start, Direction along) {
        int length = 0;
        BlockPos pos = start;
        while (isLift(level.getBlockState(pos))) {
            length++;
            pos = pos.relative(along);
        }
        return length;
    }

    /** Updates the whole lift after a block was added. */
    static void connect(Level level, BlockPos pos, BlockState state) {
        if (state.getValue(CargoLiftBlock.PART) != LiftPart.SINGLE) {
            restate(level, pos, state.getValue(CargoLiftBlock.DOWN));
        }
    }

    /** Rewrites the states of all blocks in the lift. */
    private static void restate(Level level, BlockPos pos, boolean down) {
        BlockPos bottom = pos;
        while (isLift(level.getBlockState(bottom.below()))) {
            bottom = bottom.below();
        }
        BlockPos top = pos;
        while (isLift(level.getBlockState(top.above()))) {
            top = top.above();
        }
        Direction front = level.getBlockState(bottom).getValue(CargoLiftBlock.PORT);
        for (BlockPos at = bottom; at.getY() <= top.getY(); at = at.above()) {
            BlockState state = level.getBlockState(at);
            LiftPart part = bottom.equals(top) ? LiftPart.SINGLE : at.equals(bottom) ? LiftPart.bottom(down) : at.equals(top) ? LiftPart.top(down) : LiftPart.SHAFT;
            BlockState set = state.setValue(CargoLiftBlock.PART, part).setValue(CargoLiftBlock.DOWN, part != LiftPart.SINGLE && down)
                    .setValue(CargoLiftBlock.FACING, front);
            if (part != state.getValue(CargoLiftBlock.PART)) {
                // an end's link means nothing in the shaft and the other way round, the store sets the new one
                set = set.setValue(CargoLiftBlock.LINK, GateLink.NONE);
            }
            if (set != state) {
                level.setBlock(at, set, Block.UPDATE_ALL);
            }
        }
    }

    /**
     * Splits the lift after a block was removed. Remaining single blocks keep their port. A new bottom end puts its
     * port on the side of the old one.
     */
    static void split(Level level, BlockPos pos, BlockState state) {
        if (state.getValue(CargoLiftBlock.PART) == LiftPart.SINGLE) {
            return;
        }
        BlockState below = level.getBlockState(pos.below());
        if (isLift(below)) {
            restate(level, pos.below(), below.getValue(CargoLiftBlock.DOWN));
        }
        BlockState above = level.getBlockState(pos.above());
        if (isLift(above)) {
            if (isLift(level.getBlockState(pos.above(2)))) {
                level.setBlock(pos.above(), above.setValue(CargoLiftBlock.PORT, above.getValue(CargoLiftBlock.FACING)), Block.UPDATE_ALL);
            }
            restate(level, pos.above(), above.getValue(CargoLiftBlock.DOWN));
        }
    }
}
