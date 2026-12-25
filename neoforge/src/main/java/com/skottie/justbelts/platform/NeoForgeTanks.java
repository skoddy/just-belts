package com.skottie.justbelts.platform;

import org.jspecify.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;

public final class NeoForgeTanks implements Tanks {
    public static final boolean MEKANISM = ModList.get().isLoaded("mekanism");

    @Override
    public Component name(TankContent content) {
        if (MEKANISM && MekanismChemicals.is(content)) {
            return MekanismChemicals.name(content);
        }
        return FluidResource.of(content.fluid(), content.components()).getHoverName();
    }

    @Override
    public @Nullable TankContent inside(ItemStack container) {
        FluidStack fluid = FluidUtil.getFirstStackContained(container);
        if (fluid.isEmpty()) {
            return MEKANISM ? MekanismChemicals.inside(container) : null;
        }
        return TankContent.of(fluid.getFluid(), fluid.getComponentsPatch());
    }
}
