package com.skottie.justbelts.conveyor;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Splits one belt into up to three, taking turns. Keeps a small buffer, the input only stops when it is full. */
public class SplitterBlock extends JunctionBlock {
    public SplitterBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void placed(BeltStore store, BlockPos pos, Direction facing) {
        store.placedSplitter(pos, facing);
    }

    @Override
    protected void removed(BeltStore store, BlockPos pos) {
        store.removedSplitter(pos);
    }
}
