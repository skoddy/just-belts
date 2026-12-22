package com.skottie.justbelts.conveyor;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Splitter with a filter per output ({@link FilterSplitterMenu}). */
public class FilterSplitterBlock extends SplitterBlock {
    public static final MapCodec<FilterSplitterBlock> CODEC = simpleCodec(FilterSplitterBlock::new);

    public FilterSplitterBlock(Properties properties) {
        super(properties);
    }

    @Override
    public MapCodec<FilterSplitterBlock> codec() {
        return CODEC;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer) {
            FilterSplitterMenu.open(serverPlayer, pos, getName());
        }
        return InteractionResult.SUCCESS;
    }
}
