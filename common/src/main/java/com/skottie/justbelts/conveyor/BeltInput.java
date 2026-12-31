package com.skottie.justbelts.conveyor;

import org.jspecify.annotations.Nullable;

import com.skottie.linecore.BeltGraph;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Input of a junction, lift or cargo port, used for the jam lamps. A cargo void has none: only a signal stops it, and its lamps show
 * that.
 * @param pos  block with the lamps
 * @param side side the packages come from
 * @param port true for cargo ports, whose lamps are inside the belt's block
 */
public record BeltInput(BlockPos pos, Direction side, boolean port) {
    /**
     * Input at the end of the line whose last block is {@code last}. Null if there is none, or if the port is not
     * linked.
     */
    public static @Nullable BeltInput after(BlockGetter level, BlockPos last) {
        BeltLinks.Lookup belts = BeltRoute.lookup(level);
        long at = last.asLong();
        int lift = belts.liftAt(at);
        if (lift != BeltLinks.NONE && LiftLinks.part(lift) == LiftPart.INLET) {
            // the line ends at this lift's gate
            return new BeltInput(last, LiftLinks.port(lift), false);
        }
        // a lift outlet can feed these like a belt does
        boolean outlet = lift != BeltLinks.NONE && LiftLinks.part(lift) == LiftPart.OUTLET;
        int belt = outlet ? LiftLinks.asBelt(lift) : belts.beltAt(at);
        if (belt == BeltLinks.NONE) {
            return null;
        }
        Direction facing = BeltLinks.facing(belt);
        BlockState state = level.getBlockState(last);
        if (BeltBlock.feedsStore(state)) {
            return state.getValue(BeltBlock.UNLINKED) ? null : new BeltInput(last, facing.getOpposite(), true);
        }
        long next = BeltLinks.next(belts, at, belt);
        // or it ends at a lift that is stopped or runs at a different speed
        return next != BeltGraph.NOWHERE && (BeltLinks.junctionAt(belts, next) || belts.warehouseAt(next) || belts.liftAt(next) != BeltLinks.NONE)
                ? new BeltInput(BlockPos.of(next), facing.getOpposite(), false) : null;
    }
}
