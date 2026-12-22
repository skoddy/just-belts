package com.skottie.justbelts.registry;

import com.skottie.justbelts.conveyor.BeltRoute;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;

public final class ModDataComponents {
    public static final Registrar<DataComponentType<?>> DATA_COMPONENTS = Registrar.of(Registries.DATA_COMPONENT_TYPE);

    /** Start of the route, set by the first click. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<BeltRoute.Anchor>> BELT_START =
            DATA_COMPONENTS.register("belt_start", id -> DataComponentType.<BeltRoute.Anchor>builder()
                    .persistent(BeltRoute.Anchor.CODEC).networkSynchronized(BeltRoute.Anchor.STREAM_CODEC).build());

    private ModDataComponents() {
    }
}
