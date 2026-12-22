package com.skottie.justbelts.platform;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/** Looks up block inventories through the loader's transfer API. */
public interface ItemStores {
    ItemStores INSTANCE = Services.load(ItemStores.class);

    /** Cached lookup. Doing it every time would dominate the cost of a cargo port. */
    Cache cache(ServerLevel level, BlockPos pos, Direction side);

    /** Whether there is an inventory at {@code side}. Null checks for access without a side. */
    boolean present(Level level, BlockPos pos, @Nullable Direction side);

    @FunctionalInterface
    interface Cache {
        /** Null if the chunk is not loaded or there is no inventory. */
        @Nullable ItemStore get();
    }
}
