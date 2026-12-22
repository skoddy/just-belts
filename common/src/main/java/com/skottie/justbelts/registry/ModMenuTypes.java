package com.skottie.justbelts.registry;

import com.skottie.justbelts.conveyor.FilterSplitterMenu;
import com.skottie.justbelts.platform.Platform;
import com.skottie.justbelts.port.CargoPortMenu;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;

public final class ModMenuTypes {
    public static final Registrar<MenuType<?>> MENU_TYPES = Registrar.of(Registries.MENU);

    public static final RegistryEntry<MenuType<?>, MenuType<FilterSplitterMenu>> FILTER_SPLITTER = MENU_TYPES.register("filter_splitter",
            id -> Platform.INSTANCE.menuType(FilterSplitterMenu::new, FilterSplitterMenu.OPENING));
    public static final RegistryEntry<MenuType<?>, MenuType<CargoPortMenu>> CARGO_PORT = MENU_TYPES.register("cargo_port",
            id -> Platform.INSTANCE.menuType(CargoPortMenu::new, CargoPortMenu.OPENING));

    private ModMenuTypes() {
    }
}
