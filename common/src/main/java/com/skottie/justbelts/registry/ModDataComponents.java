package com.skottie.justbelts.registry;

import com.skottie.justbelts.conveyor.BeltRoute;
import com.skottie.justbelts.platform.TankContent;
import com.skottie.justbelts.platform.WarehouseContent;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;

public final class ModDataComponents {
    public static final Registrar<DataComponentType<?>> DATA_COMPONENTS = Registrar.of(Registries.DATA_COMPONENT_TYPE);

    /** Start of the route, set by the first click. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<BeltRoute.Anchor>> BELT_START =
            DATA_COMPONENTS.register("belt_start", id -> DataComponentType.<BeltRoute.Anchor>builder()
                    .persistent(BeltRoute.Anchor.CODEC).networkSynchronized(BeltRoute.Anchor.STREAM_CODEC).build());

    public static final RegistryEntry<DataComponentType<?>, DataComponentType<TankContent>> TANK_CONTENT =
            DATA_COMPONENTS.register("tank_content", id -> DataComponentType.<TankContent>builder()
                    .persistent(TankContent.CODEC).networkSynchronized(TankContent.STREAM_CODEC).build());

    public static final RegistryEntry<DataComponentType<?>, DataComponentType<WarehouseContent>> WAREHOUSE_CONTENT =
            DATA_COMPONENTS.register("warehouse_content", id -> DataComponentType.<WarehouseContent>builder()
                    .persistent(WarehouseContent.CODEC).networkSynchronized(WarehouseContent.STREAM_CODEC).cacheEncoding().build());

    private ModDataComponents() {
    }
}
