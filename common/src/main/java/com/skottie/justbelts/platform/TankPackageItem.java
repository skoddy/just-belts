package com.skottie.justbelts.platform;

import com.skottie.justbelts.registry.ModDataComponents;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Stands for the content of a tank wherever packages are items: in the palette, in saves and in packets. One item is
 * {@link ItemStore#UNIT} mB. Players never get it.
 */
public class TankPackageItem extends Item {
    public TankPackageItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        TankContent content = stack.get(ModDataComponents.TANK_CONTENT.get());
        return content == null ? super.getName(stack) : Tanks.INSTANCE.name(content);
    }
}
