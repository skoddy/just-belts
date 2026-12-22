package com.skottie.justbelts.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;

/**
 * For blocks that need to know about every state change, on both sides. Same signature as NeoForge's {@code
 * IBlockExtension#onBlockStateChange}, so NeoForge calls it directly. Fabric uses a mixin.
 */
public interface StateChangeAware {
    /** {@code oldState} can belong to a different block. Must not modify the level. */
    void onBlockStateChange(LevelReader level, BlockPos pos, BlockState oldState, BlockState newState);
}
