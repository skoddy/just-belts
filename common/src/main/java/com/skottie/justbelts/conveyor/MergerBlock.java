package com.skottie.justbelts.conveyor;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Merges up to three belts into one, taking from the inputs in turn. Holds one package while the output is blocked. */
public class MergerBlock extends JunctionBlock {
    public MergerBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void placed(BeltStore store, BlockPos pos, Direction facing) {
        store.placedMerger(pos, facing);
    }

    @Override
    protected void removed(BeltStore store, BlockPos pos) {
        store.removedMerger(pos);
    }
}
