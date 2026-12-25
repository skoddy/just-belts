package com.skottie.justbelts.conveyor;

import com.skottie.justbelts.port.CargoPortBlock;
import com.skottie.justbelts.registry.ModDataComponents;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Which clicks with a belt in hand go to the belt and not to the block. */
public final class ConveyorInteraction {
    private ConveyorInteraction() {
    }

    /**
     * Called by the loader on right click. True skips the block's own interaction, the item is still used.
     * <p>Belts can be laid against chests and machines without opening them. Junctions and ports open their screen, unless
     * the click is the end of a route.
     */
    public static boolean skipsBlockUse(ItemStack stack, BlockState state, BlockHitResult hit) {
        return stack.getItem() instanceof BeltItem && (stack.has(ModDataComponents.BELT_START.get()) || !opensScreen(state, hit));
    }

    private static boolean opensScreen(BlockState state, BlockHitResult hit) {
        return state.getBlock() instanceof CargoJunctionBlock || state.getBlock() instanceof CargoPortBlock || BeltBlock.hitsPort(state, hit.getBlockPos(), hit);
    }
}
