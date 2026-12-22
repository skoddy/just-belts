package com.skottie.justbelts.conveyor;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Merges up to three belts into one, taking from the inputs in turn. Holds one package while the output is blocked. */
public class MergerBlock extends JunctionBlock {
    public static final MapCodec<MergerBlock> CODEC = simpleCodec(MergerBlock::new);

    public MergerBlock(Properties properties) {
        super(properties);
    }

    @Override
    public MapCodec<MergerBlock> codec() {
        return CODEC;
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
