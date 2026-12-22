package com.skottie.justbelts.platform;

import java.util.function.Supplier;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.ItemLike;

/** Loader features that do not have their own service. */
public interface Platform {
    Platform INSTANCE = Services.load(Platform.class);

    boolean isModLoaded(String modId);

    /** Vanilla keeps {@code CreativeModeTab.Output} protected, so the loader has to fill the tab. */
    CreativeModeTab.Builder creativeTabBuilder(Supplier<? extends Iterable<? extends ItemLike>> items);

    /** Menu type whose client side is created from data in the open packet ({@link #openMenu}). */
    <T extends AbstractContainerMenu, D> MenuType<T> menuType(MenuFactory<T, D> factory, StreamCodec<? super RegistryFriendlyByteBuf, D> codec);

    /** {@code codec} has to be the one passed to {@link #menuType}. */
    <D> void openMenu(ServerPlayer player, MenuProvider provider, StreamCodec<? super RegistryFriendlyByteBuf, D> codec, D data);

    @FunctionalInterface
    interface MenuFactory<T extends AbstractContainerMenu, D> {
        T create(int containerId, Inventory inventory, D data);
    }
}
