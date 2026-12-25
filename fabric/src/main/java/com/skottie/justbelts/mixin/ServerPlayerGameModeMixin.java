package com.skottie.justbelts.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.skottie.justbelts.conveyor.ConveyorInteraction;
import com.skottie.justbelts.platform.BreakAware;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Server side of the hooks for breaking and using blocks. */
@Mixin(ServerPlayerGameMode.class)
public abstract class ServerPlayerGameModeMixin {
    @Shadow
    @Final
    protected ServerPlayer player;

    /**
     * Lets {@link BreakAware} blocks remove themselves. Runs after {@code playerWillDestroy} and before tool damage.
     */
    @WrapOperation(method = "destroyBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;removeBlock(Lnet/minecraft/core/BlockPos;Z)Z"))
    private boolean justbelts$destroyedByPlayer(ServerLevel level, BlockPos pos, boolean movedByPiston, Operation<Boolean> original) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof BreakAware block)) {
            return original.call(level, pos, movedByPiston);
        }
        boolean willHarvest = !player.preventsBlockDrops() && player.hasCorrectToolForDrops(state);
        return block.onDestroyedByPlayer(state, level, pos, player, player.getMainHandItem().copy(), willHarvest, level.getFluidState(pos));
    }

    /** Skips the block's interaction but still uses the item ({@link ConveyorInteraction}). */
    @WrapOperation(method = "useItemOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;useItemOn(Lnet/minecraft/world/item/ItemStack;"
                    + "Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;"
                    + "Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;"))
    private InteractionResult justbelts$useOnBlock(BlockState state, ItemStack stack, Level level, Player user, InteractionHand hand,
            BlockHitResult hit, Operation<InteractionResult> original) {
        return ConveyorInteraction.skipsBlockUse(stack, state, hit) ? InteractionResult.PASS : original.call(state, stack, level, user, hand, hit);
    }
}
