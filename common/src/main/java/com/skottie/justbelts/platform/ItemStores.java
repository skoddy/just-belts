package com.skottie.justbelts.platform;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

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

    /** Whether the store can be used: what changes in an unloaded chunk is not saved, and a large chest can stand in two. */
    static boolean loaded(Level level, BlockPos store) {
        if (!level.isLoaded(store)) {
            return false;
        }
        BlockPos other = otherHalf(level, store);
        return other == null || level.isLoaded(other);
    }

    /** Of a large chest, null for every other block. Only for a loaded chunk. */
    static @Nullable BlockPos otherHalf(Level level, BlockPos store) {
        BlockState state = level.getBlockState(store);
        return state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE ? ChestBlock.getConnectedBlockPos(store, state) : null;
    }

    @FunctionalInterface
    interface Cache {
        /** Null if the store is not {@link #loaded} or there is neither an inventory nor a tank. */
        @Nullable ItemStore get();
    }
}
