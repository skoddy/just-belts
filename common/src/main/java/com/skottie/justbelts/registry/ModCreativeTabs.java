package com.skottie.justbelts.registry;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.platform.Platform;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;

public final class ModCreativeTabs {
    public static final Registrar<CreativeModeTab> CREATIVE_MODE_TABS = Registrar.of(Registries.CREATIVE_MODE_TAB);

    public static final String MAIN_TITLE_KEY = "itemGroup." + JustBelts.MODID;

    public static final RegistryEntry<CreativeModeTab, CreativeModeTab> MAIN = CREATIVE_MODE_TABS.register("main", id -> Platform.INSTANCE
            .creativeTabBuilder(() -> ModItems.ITEMS.entries().stream().filter(item -> !ModItems.HIDDEN.contains(item)).map(RegistryEntry::get).toList())
            .title(Component.translatable(MAIN_TITLE_KEY))
            .icon(() -> ModItems.CARGO_JUNCTION.get().getDefaultInstance())
            .build());

    private ModCreativeTabs() {
    }
}
