package com.skottie.justbelts.platform;

import org.jspecify.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;

public final class NeoForgeTanks implements Tanks {
    @Override
    public Component name(TankContent content) {
        return FluidResource.of(content.fluid(), content.components()).getHoverName();
    }

    @Override
    public @Nullable TankContent inside(ItemStack container) {
        FluidStack fluid = FluidUtil.getFirstStackContained(container);
        return fluid.isEmpty() ? null : TankContent.of(fluid.getFluid(), fluid.getComponentsPatch());
    }
}
