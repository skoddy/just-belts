package com.skottie.justbelts.platform;

import org.jspecify.annotations.Nullable;

import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public final class FabricTanks implements Tanks {
    @Override
    public Component name(TankContent content) {
        return FluidVariantAttributes.getName(FluidVariant.of(content.fluid(), content.components()));
    }

    @Override
    public @Nullable TankContent inside(ItemStack container) {
        Storage<FluidVariant> storage = container.isEmpty() ? null : ContainerItemContext.withConstant(container).find(FluidStorage.ITEM);
        if (storage != null) {
            for (StorageView<FluidVariant> view : storage.nonEmptyViews()) {
                return TankContent.of(view.getResource().getFluid(), view.getResource().getComponentsPatch());
            }
        }
        return null;
    }
}
