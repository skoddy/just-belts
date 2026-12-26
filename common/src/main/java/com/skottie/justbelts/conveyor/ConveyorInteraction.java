package com.skottie.justbelts.conveyor;

import com.skottie.justbelts.registry.ModDataComponents;

import net.minecraft.world.item.ItemStack;

/** Which clicks with a belt in hand go to the belt and not to the block. */
public final class ConveyorInteraction {
    private ConveyorInteraction() {
    }

    /**
     * Called by the loader on right click. True skips the block's own interaction, the item is still used: a click that ends a
     * route opens no screen.
     */
    public static boolean skipsBlockUse(ItemStack stack) {
        return stack.getItem() instanceof BeltItem && stack.has(ModDataComponents.BELT_START.get());
    }
}
