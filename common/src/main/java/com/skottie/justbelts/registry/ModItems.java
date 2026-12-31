package com.skottie.justbelts.registry;

import java.util.List;
import java.util.function.Function;

import com.skottie.justbelts.conveyor.BeltItem;
import com.skottie.justbelts.conveyor.CargoJunctionItem;
import com.skottie.justbelts.conveyor.CargoLiftItem;
import com.skottie.justbelts.conveyor.CargoSensorItem;
import com.skottie.justbelts.platform.TankPackageItem;
import com.skottie.justbelts.port.CargoPortItem;
import com.skottie.justbelts.warehouse.CargoWarehouseItem;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;

public final class ModItems {
    public static final Registrar<Item> ITEMS = Registrar.of(Registries.ITEM);

    public static final RegistryEntry<Item, BeltItem> SIMPLE_BELT = registerItem("simple_belt",
            properties -> new BeltItem(ModBlocks.SIMPLE_BELT.get(), properties.useBlockDescriptionPrefix()));
    public static final RegistryEntry<Item, BeltItem> SWIFT_BELT = registerItem("swift_belt",
            properties -> new BeltItem(ModBlocks.SWIFT_BELT.get(), properties.useBlockDescriptionPrefix()));
    public static final RegistryEntry<Item, BeltItem> RAPID_BELT = registerItem("rapid_belt",
            properties -> new BeltItem(ModBlocks.RAPID_BELT.get(), properties.useBlockDescriptionPrefix()));
    public static final RegistryEntry<Item, BeltItem> LIGHTSPEED_BELT = registerItem("lightspeed_belt",
            properties -> new BeltItem(ModBlocks.LIGHTSPEED_BELT.get(), properties.useBlockDescriptionPrefix()));
    public static final RegistryEntry<Item, CargoLiftItem> CARGO_LIFT = registerItem("cargo_lift",
            properties -> new CargoLiftItem(ModBlocks.CARGO_LIFT.get(), properties.useBlockDescriptionPrefix()));
    public static final RegistryEntry<Item, CargoJunctionItem> CARGO_JUNCTION = registerItem("cargo_junction",
            properties -> new CargoJunctionItem(ModBlocks.CARGO_JUNCTION.get(), properties.useBlockDescriptionPrefix()));
    public static final RegistryEntry<Item, BlockItem> CARGO_VOID = registerItem("cargo_void",
            properties -> new BlockItem(ModBlocks.CARGO_VOID.get(), properties.useBlockDescriptionPrefix()));
    public static final RegistryEntry<Item, CargoSensorItem> CARGO_SENSOR = registerItem("cargo_sensor", CargoSensorItem::new);

    public static final RegistryEntry<Item, CargoPortItem> CARGO_PORT = registerItem("cargo_port",
            properties -> new CargoPortItem(ModBlocks.CARGO_PORT.get(), properties.useBlockDescriptionPrefix()));

    public static final RegistryEntry<Item, CargoWarehouseItem> CARGO_WAREHOUSE = registerItem("cargo_warehouse",
            properties -> new CargoWarehouseItem(ModBlocks.CARGO_WAREHOUSE.get(), properties.useBlockDescriptionPrefix()));

    public static final RegistryEntry<Item, TankPackageItem> TANK_PACKAGE = registerItem("tank_package", TankPackageItem::new);

    /** No recipe and not in the creative tab, only commands give them. The tank package only exists on belts, the sensor in worlds from before. */
    public static final List<RegistryEntry<Item, ? extends Item>> HIDDEN = List.of(TANK_PACKAGE, CARGO_SENSOR);

    static {
        ModBlocks.OLD_JUNCTIONS.forEach(name -> ITEMS.alias(name, CARGO_JUNCTION));
        ITEMS.alias(ModBlocks.OLD_VOID, CARGO_VOID);
    }

    private ModItems() {
    }

    public static boolean hidden(Item item) {
        return HIDDEN.stream().anyMatch(entry -> entry.get() == item);
    }

    /** The id has to be in the properties before the item is created, it defines the description key and model. */
    private static <I extends Item> RegistryEntry<Item, I> registerItem(String name, Function<Item.Properties, ? extends I> factory) {
        return ITEMS.register(name, id -> factory.apply(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id))));
    }
}
