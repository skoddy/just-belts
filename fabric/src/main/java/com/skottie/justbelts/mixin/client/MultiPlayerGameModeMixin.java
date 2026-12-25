package com.skottie.justbelts.mixin.client;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.skottie.justbelts.conveyor.ConveyorInteraction;
import com.skottie.justbelts.platform.BreakAware;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Client side of the hooks for breaking and using blocks, see {@code ServerPlayerGameModeMixin}. */
@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @WrapOperation(method = "destroyBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean justbelts$destroyedByPlayer(Level level, BlockPos pos, BlockState fluid, int flags, Operation<Boolean> original) {
        BlockState state = level.getBlockState(pos);
        LocalPlayer player = minecraft.player;
        if (!(state.getBlock() instanceof BreakAware block) || player == null) {
            return original.call(level, pos, fluid, flags);
        }
        return block.onDestroyedByPlayer(state, level, pos, player, player.getMainHandItem().copy(), false, level.getFluidState(pos));
    }

    /** Skips the block's interaction but still uses the item ({@link ConveyorInteraction}). */
    @WrapOperation(method = "performUseItemOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;useItemOn(Lnet/minecraft/world/item/ItemStack;"
                    + "Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;"
                    + "Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;"))
    private InteractionResult justbelts$useOnBlock(BlockState state, ItemStack stack, Level level, Player user, InteractionHand hand,
            BlockHitResult hit, Operation<InteractionResult> original) {
        return ConveyorInteraction.skipsBlockUse(stack, state, hit) ? InteractionResult.PASS : original.call(state, stack, level, user, hand, hit);
    }
}
