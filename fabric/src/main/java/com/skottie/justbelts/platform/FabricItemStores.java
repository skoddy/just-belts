package com.skottie.justbelts.platform;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import net.fabricmc.fabric.api.lookup.v1.block.BlockApiCache;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * Inventory access through Fabric's transfer API ({@link ItemStorage#SIDED}). Storages without slots are presented as
 * one slot per item type.
 */
public final class FabricItemStores implements ItemStores {
    @Override
    public Cache cache(ServerLevel level, BlockPos pos, Direction side) {
        BlockApiCache<Storage<ItemVariant>, @Nullable Direction> lookup = BlockApiCache.create(ItemStorage.SIDED, level, pos.immutable());
        return new Cache() {
            private @Nullable Storage<ItemVariant> storage;
            private @Nullable ItemStore store;

            /**
             * Reuses the wrapper while the storage stays the same. Storages without slots are read again each time.
             * Checks that the chunk is loaded first, because the lookup would load it.
             */
            @Override
            public @Nullable ItemStore get() {
                Storage<ItemVariant> now = level.isLoaded(lookup.getPos()) ? lookup.find(side) : null;
                if (now == null) {
                    storage = null;
                    store = null;
                } else if (now != storage || !(now instanceof SlottedStorage)) {
                    storage = now;
                    store = of(now);
                }
                return store;
            }
        };
    }

    /** A null side means the whole storage, as in NeoForge. */
    @Override
    public boolean present(Level level, BlockPos pos, @Nullable Direction side) {
        return ItemStorage.SIDED.find(level, pos, side) != null;
    }

    public static ItemStore of(Storage<ItemVariant> storage) {
        return storage instanceof SlottedStorage<ItemVariant> slotted ? new Slotted(slotted) : new ByKind(storage);
    }

    private static ItemVariant variant(ItemKey key) {
        return ItemVariant.of(key.item(), key.patch());
    }

    private static ItemKey key(ItemVariant variant) {
        return variant.isBlank() ? ItemKey.EMPTY : ItemKey.of(variant.getItem(), variant.getComponentsPatch());
    }

    /** Runs each call in its own transaction. */
    private abstract static class Store implements ItemStore {
        private final Storage<ItemVariant> storage;

        Store(Storage<ItemVariant> storage) {
            this.storage = storage;
        }

        @Override
        public int insert(ItemKey key, int most, boolean whole, boolean commit) {
            try (Transaction transaction = Transaction.openOuter()) {
                int taken = (int) storage.insert(variant(key), most, transaction);
                if (whole && taken < most) {
                    return 0;
                }
                if (commit) {
                    transaction.commit();
                }
                return taken;
            }
        }

        @Override
        public int extract(int slot, ItemKey key, int most, boolean commit) {
            Storage<ItemVariant> from = slot == ANY_SLOT ? storage : slot(slot);
            try (Transaction transaction = Transaction.openOuter()) {
                int taken = (int) from.extract(variant(key), most, transaction);
                if (taken > 0 && commit) {
                    transaction.commit();
                }
                return taken;
            }
        }

        /** Storage that {@link #extract} uses for a slot. */
        abstract Storage<ItemVariant> slot(int slot);
    }

    private static final class Slotted extends Store {
        private final SlottedStorage<ItemVariant> storage;

        Slotted(SlottedStorage<ItemVariant> storage) {
            super(storage);
            this.storage = storage;
        }

        @Override
        public int slots() {
            return storage.getSlotCount();
        }

        @Override
        public ItemKey at(int slot) {
            StorageView<ItemVariant> view = storage.getSlot(slot);
            return view.getAmount() == 0 ? ItemKey.EMPTY : key(view.getResource());
        }

        @Override
        Storage<ItemVariant> slot(int slot) {
            return storage.getSlot(slot);
        }
    }

    /**
     * Lists each item type once, in the order of the storage. Extracting from a "slot" takes from all items of that
     * type.
     */
    private static final class ByKind extends Store {
        private final Storage<ItemVariant> storage;
        private @Nullable List<ItemVariant> kinds;

        ByKind(Storage<ItemVariant> storage) {
            super(storage);
            this.storage = storage;
        }

        private List<ItemVariant> kinds() {
            if (kinds == null) {
                List<ItemVariant> found = new ArrayList<>();
                for (StorageView<ItemVariant> view : storage.nonEmptyViews()) {
                    if (!found.contains(view.getResource())) {
                        found.add(view.getResource());
                    }
                }
                kinds = found;
            }
            return kinds;
        }

        @Override
        public int slots() {
            return kinds().size();
        }

        @Override
        public ItemKey at(int slot) {
            return key(kinds().get(slot));
        }

        @Override
        Storage<ItemVariant> slot(int slot) {
            return storage;
        }
    }
}
