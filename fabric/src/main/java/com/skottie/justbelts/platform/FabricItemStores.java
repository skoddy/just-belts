package com.skottie.justbelts.platform;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;

import org.jspecify.annotations.Nullable;

import net.fabricmc.fabric.api.lookup.v1.block.BlockApiCache;
import net.fabricmc.fabric.api.lookup.v1.block.BlockApiLookup;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.TransferVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * Inventory and tank access through Fabric's transfer API ({@link ItemStorage#SIDED}, {@link FluidStorage#SIDED}).
 * Storages without slots are presented as one slot per type.
 */
public final class FabricItemStores implements ItemStores {
    private static final Kind<ItemVariant> ITEMS = new Kind<>(ItemStorage.SIDED, 1,
            item -> ItemKey.of(item.getItem(), item.getComponentsPatch()),
            key -> key.tank() != null ? null : ItemVariant.of(key.item(), key.patch()));
    private static final Kind<FluidVariant> FLUIDS = new Kind<>(FluidStorage.SIDED, FluidConstants.BUCKET,
            fluid -> ItemKey.of(TankContent.of(fluid.getFluid(), fluid.getComponentsPatch())),
            key -> {
                TankContent content = key.tank();
                FluidVariant fluid = content == null ? FluidVariant.blank() : FluidVariant.of(content.fluid(), content.components());
                return fluid.isBlank() ? null : fluid;
            });

    @Override
    public Cache cache(ServerLevel level, BlockPos pos, Direction side) {
        return new JoinedStores(ITEMS.cache(level, pos, side), FLUIDS.cache(level, pos, side));
    }

    /** A null side means the whole storage, as in NeoForge. */
    @Override
    public boolean present(Level level, BlockPos pos, @Nullable Direction side) {
        return ITEMS.lookup().find(level, pos, side) != null || FLUIDS.lookup().find(level, pos, side) != null;
    }

    @Override
    public boolean busy() {
        return Transaction.getLifecycle() != Transaction.Lifecycle.NONE;
    }

    public static ItemStore of(Storage<ItemVariant> storage) {
        return ITEMS.store(storage);
    }

    public static ItemStore ofFluids(Storage<FluidVariant> storage) {
        return FLUIDS.store(storage);
    }

    /**
     * @param unit    amount that counts as one item
     * @param variant null for keys of another kind
     */
    private record Kind<V extends TransferVariant<?>>(BlockApiLookup<Storage<V>, @Nullable Direction> lookup, long unit, Function<V, ItemKey> key,
            Function<ItemKey, @Nullable V> variant) {
        ItemStore store(Storage<V> storage) {
            return storage instanceof SlottedStorage<V> slotted ? new Slotted<>(this, slotted) : new ByKind<>(this, storage);
        }

        Cache cache(ServerLevel level, BlockPos pos, Direction side) {
            BlockApiCache<Storage<V>, @Nullable Direction> found = BlockApiCache.create(lookup, level, pos.immutable());
            return new Cache() {
                private @Nullable Storage<V> storage;
                private @Nullable ItemStore store;

                /**
                 * Reuses the wrapper while the storage stays the same. Storages without slots are read again each time.
                 * Checks that the store is loaded first, because the lookup would load it.
                 */
                @Override
                public @Nullable ItemStore get() {
                    Storage<V> now = ItemStores.loaded(level, found.getPos()) ? found.find(side) : null;
                    if (now == null) {
                        storage = null;
                        store = null;
                    } else if (now != storage || !(now instanceof SlottedStorage)) {
                        storage = now;
                        store = store(now);
                    }
                    return store;
                }
            };
        }
    }

    /** Runs each call in its own transaction. */
    private abstract static class Store<V extends TransferVariant<?>> implements ItemStore {
        final Kind<V> kind;
        private final Storage<V> storage;

        Store(Kind<V> kind, Storage<V> storage) {
            this.kind = kind;
            this.storage = storage;
        }

        @Override
        public int insert(ItemKey key, int most, boolean whole, boolean commit) {
            V variant = kind.variant().apply(key);
            return variant == null ? 0 : move(most, whole, commit, (amount, transaction) -> storage.insert(variant, amount, transaction));
        }

        @Override
        public int insertInto(int slot, ItemKey key, int most, boolean commit) {
            V variant = kind.variant().apply(key);
            return variant == null ? 0 : move(most, false, commit, (amount, transaction) -> slot(slot).insert(variant, amount, transaction));
        }

        /** The transfer API can only tell whether there is room now, so what is inside counts too. */
        @Override
        public boolean accepts(ItemKey key) {
            return insert(key, 1, false, false) > 0 || IntStream.range(0, slots()).anyMatch(slot -> key.equals(at(slot)));
        }

        @Override
        public int extract(int slot, ItemKey key, int most, boolean commit) {
            V variant = kind.variant().apply(key);
            Storage<V> from = slot == ANY_SLOT ? storage : slot(slot);
            return variant == null ? 0 : move(most, false, commit, (amount, transaction) -> from.extract(variant, amount, transaction));
        }

        /** Tries again with less if a part of a unit would be moved. */
        private int move(int most, boolean whole, boolean commit, Move move) {
            int count = most;
            while (count > 0) {
                try (Transaction transaction = Transaction.openOuter()) {
                    long moved = move.run(count * kind.unit(), transaction);
                    count = (int) (moved / kind.unit());
                    if (whole && count < most) {
                        return 0;
                    }
                    if (moved % kind.unit() == 0) {
                        if (moved > 0 && commit) {
                            transaction.commit();
                        }
                        return count;
                    }
                }
            }
            return 0;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Store<?> store && storage.equals(store.storage);
        }

        @Override
        public int hashCode() {
            return storage.hashCode();
        }

        /** Storage that {@link #extract} uses for a slot. */
        abstract Storage<V> slot(int slot);
    }

    @FunctionalInterface
    private interface Move {
        long run(long amount, Transaction transaction);
    }

    private static final class Slotted<V extends TransferVariant<?>> extends Store<V> {
        private final SlottedStorage<V> storage;

        Slotted(Kind<V> kind, SlottedStorage<V> storage) {
            super(kind, storage);
            this.storage = storage;
        }

        @Override
        public int slots() {
            return storage.getSlotCount();
        }

        @Override
        public ItemKey at(int slot) {
            StorageView<V> view = storage.getSlot(slot);
            return view.getAmount() == 0 || view.isResourceBlank() ? ItemKey.EMPTY : kind.key().apply(view.getResource());
        }

        @Override
        public int count(int slot) {
            return (int) Math.min(Integer.MAX_VALUE, storage.getSlot(slot).getAmount() / kind.unit());
        }

        @Override
        public boolean hasSlots() {
            return true;
        }

        @Override
        Storage<V> slot(int slot) {
            return storage.getSlot(slot);
        }
    }

    /**
     * Lists each type once, in the order of the storage. Extracting from a "slot" takes from everything of that type.
     */
    private static final class ByKind<V extends TransferVariant<?>> extends Store<V> {
        private final Storage<V> storage;
        private @Nullable List<V> kinds;

        ByKind(Kind<V> kind, Storage<V> storage) {
            super(kind, storage);
            this.storage = storage;
        }

        private List<V> kinds() {
            if (kinds == null) {
                List<V> found = new ArrayList<>();
                for (StorageView<V> view : storage.nonEmptyViews()) {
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
            return kind.key().apply(kinds().get(slot));
        }

        @Override
        public int count(int slot) {
            V wanted = kinds().get(slot);
            long all = 0;
            for (StorageView<V> view : storage.nonEmptyViews()) {
                all += view.getResource().equals(wanted) ? view.getAmount() : 0;
            }
            return (int) Math.min(Integer.MAX_VALUE, all / kind.unit());
        }

        @Override
        public boolean hasSlots() {
            return false;
        }

        @Override
        Storage<V> slot(int slot) {
            return storage;
        }
    }
}
