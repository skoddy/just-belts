package com.skottie.justbelts.registry;

import com.skottie.justbelts.conveyor.CargoJunctionMenu;
import com.skottie.justbelts.platform.Platform;
import com.skottie.justbelts.port.CargoPortMenu;
import com.skottie.justbelts.warehouse.WarehouseMenu;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;

public final class ModMenuTypes {
    public static final Registrar<MenuType<?>> MENU_TYPES = Registrar.of(Registries.MENU);

    public static final RegistryEntry<MenuType<?>, MenuType<CargoJunctionMenu>> CARGO_JUNCTION = MENU_TYPES.register("cargo_junction",
            id -> Platform.INSTANCE.menuType(CargoJunctionMenu::new, CargoJunctionMenu.OPENING));
    public static final RegistryEntry<MenuType<?>, MenuType<CargoPortMenu>> CARGO_PORT = MENU_TYPES.register("cargo_port",
            id -> Platform.INSTANCE.menuType(CargoPortMenu::new, CargoPortMenu.OPENING));

    public static final RegistryEntry<MenuType<?>, MenuType<WarehouseMenu>> CARGO_WAREHOUSE = MENU_TYPES.register("cargo_warehouse",
            id -> Platform.INSTANCE.menuType(WarehouseMenu::new, WarehouseMenu.OPENING));

    private ModMenuTypes() {
    }
}
