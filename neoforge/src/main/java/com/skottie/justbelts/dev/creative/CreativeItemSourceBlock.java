package com.skottie.justbelts.dev.creative;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import net.neoforged.neoforge.transfer.item.ItemResource;

/**
 * Provides an infinite amount of one item or fluid through the transfer API. Right click with an item or a filled bucket
 * sets it, an empty hand shows it, sneaking with an empty hand clears it.
 */
public class CreativeItemSourceBlock extends Block implements EntityBlock {
    public CreativeItemSourceBlock(Properties properties) {
        super(properties);
    }

    @Override
    public MutableComponent getName() {
        return Component.literal("Creative Item Source");
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CreativeItemSourceBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
            BlockHitResult hit) {
        // allow placing blocks against it
        if (player.isSecondaryUseActive() && stack.getItem() instanceof BlockItem) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof CreativeItemSourceBlockEntity source) {
            FluidResource fluid = FluidResource.of(FluidUtil.getFirstStackContained(stack));
            if (fluid.isEmpty()) {
                source.setItem(ItemResource.of(stack));
            } else {
                source.setFluid(fluid);
            }
            tell(player, source);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof CreativeItemSourceBlockEntity source) {
            if (player.isSecondaryUseActive()) {
                source.setItem(null);
            }
            tell(player, source);
        }
        return InteractionResult.SUCCESS;
    }

    private static void tell(Player player, CreativeItemSourceBlockEntity source) {
        Component given = source.item() != null ? source.item().getHoverName() : source.fluid() != null ? source.fluid().getHoverName() : null;
        player.sendOverlayMessage(given == null ? Component.literal("Gives nothing: right-click with an item or a filled bucket")
                : Component.literal("Gives ").append(given));
    }
}
