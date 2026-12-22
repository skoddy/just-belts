package com.skottie.justbelts.conveyor;

import net.minecraft.world.item.ItemStack;

/** Lets belts be placed against chests and machines without opening their screens. */
public final class ConveyorInteraction {
    private ConveyorInteraction() {
    }

    /** Called by the loader on right click. True skips the block's own interaction, the item is still used. */
    public static boolean skipsBlockUse(ItemStack stack) {
        return stack.getItem() instanceof BeltItem;
    }
}
