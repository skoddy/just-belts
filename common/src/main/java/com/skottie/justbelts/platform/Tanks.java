package com.skottie.justbelts.platform;

import org.jspecify.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** What the loader knows about the contents of tanks. */
public interface Tanks {
    Tanks INSTANCE = Services.load(Tanks.class);

    Component name(TankContent content);

    /** What a bucket or another container holds. Null if it is empty or not a container. */
    @Nullable TankContent inside(ItemStack container);
}
