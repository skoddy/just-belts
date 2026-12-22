package com.skottie.justbelts.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.skottie.justbelts.platform.StateChangeAware;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Calls {@link StateChangeAware} at the same point as NeoForge. The server overrides the wrapped call without calling
 * super, so it is wrapped here and not injected into the method itself.
 */
@Mixin(Level.class)
public abstract class LevelMixin {
    @WrapOperation(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;updatePOIOnBlockStateChange(Lnet/minecraft/core/BlockPos;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)V"))
    private void justbelts$stateChanged(Level level, BlockPos pos, BlockState oldState, BlockState newState, Operation<Void> original) {
        original.call(level, pos, oldState, newState);
        if (newState.getBlock() instanceof StateChangeAware block) {
            block.onBlockStateChange(level, pos, oldState, newState);
        }
    }
}
