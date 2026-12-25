package com.skottie.justbelts.dev.creative;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Destroys all items and fluids inserted through the transfer API. The handler is registered in {@link CreativeBlocks}. */
public class CreativeItemVoidBlock extends Block {
    public CreativeItemVoidBlock(Properties properties) {
        super(properties);
    }

    @Override
    public MutableComponent getName() {
        return Component.literal("Creative Item Void");
    }

    /**
     * Blocks without a block entity have to invalidate capabilities themselves, otherwise neighbors keep an outdated
     * cache.
     */
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        level.invalidateCapabilities(pos);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        level.invalidateCapabilities(pos);
    }
}
