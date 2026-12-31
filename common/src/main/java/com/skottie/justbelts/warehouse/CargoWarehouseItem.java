package com.skottie.justbelts.warehouse;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;

public class CargoWarehouseItem extends BlockItem {
    public CargoWarehouseItem(Block block, Properties properties) {
        super(block, properties);
    }

    /** Like shulker boxes. Boxes of boxes would never end. */
    @Override
    public boolean canFitInsideContainerItems() {
        return false;
    }
}
