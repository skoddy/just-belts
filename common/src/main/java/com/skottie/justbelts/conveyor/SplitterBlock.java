package com.skottie.justbelts.conveyor;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Splits one belt into up to three, taking turns. Keeps a small buffer, the input only stops when it is full. */
public class SplitterBlock extends JunctionBlock {
    public static final MapCodec<SplitterBlock> CODEC = simpleCodec(SplitterBlock::new);

    public SplitterBlock(Properties properties) {
        super(properties);
    }

    @Override
    public MapCodec<? extends SplitterBlock> codec() {
        return CODEC;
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
