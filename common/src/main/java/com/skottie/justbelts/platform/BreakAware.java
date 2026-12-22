package com.skottie.justbelts.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/**
 * For blocks that handle being broken by a player themselves. Same signature as NeoForge's {@code
 * IBlockExtension#onDestroyedByPlayer}, so NeoForge calls it directly. Fabric uses a mixin.
 */
public interface BreakAware {
    /**
     * Called on both sides after {@code playerWillDestroy}.
     * @param toolStack   held item before it took damage
     * @param willHarvest whether the block drops loot, always false on the client
     * @param fluid       fluid that remains at {@code pos}
     * @return true if the block was removed. Loot only drops in that case.
     */
    boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, ItemStack toolStack, boolean willHarvest,
            FluidState fluid);

    /** Vanilla behavior. */
    static boolean removeAsGame(Level level, BlockPos pos, FluidState fluid) {
        if (level.isClientSide()) {
            return level.setBlock(pos, fluid.createLegacyBlock(), Block.UPDATE_ALL_IMMEDIATE);
        }
        return level.removeBlock(pos, false);
    }
}
