package com.skottie.justbelts.platform;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/** Looks up the inventories and tanks of blocks through the loader's transfer API. */
public interface ItemStores {
    ItemStores INSTANCE = Services.load(ItemStores.class);

    /** Cached lookup. Doing it every time would dominate the cost of a cargo port. */
    Cache cache(ServerLevel level, BlockPos pos, Direction side);

    /** Whether there is an inventory or a tank at {@code side}. Null checks for access without a side. */
    boolean present(Level level, BlockPos pos, @Nullable Direction side);

    /**
     * Whether something is being moved right now, for example by another mod that tells the blocks around in the middle of it.
     * No store can be used until it is done.
     */
    boolean busy();

    @FunctionalInterface
    interface Cache {
        /** Null if the chunk is not loaded or there is neither an inventory nor a tank. */
        @Nullable ItemStore get();
    }
}
