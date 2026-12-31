package com.skottie.justbelts.platform;

import java.util.function.Function;
import java.util.stream.IntStream;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.resource.Resource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** NeoForge implementation of {@link ItemStores}, based on the item and fluid capabilities and Mekanism's for chemicals. */
public final class NeoForgeItemStores implements ItemStores {
    private static final Kind<ItemResource> ITEMS = new Kind<>(Capabilities.Item.BLOCK, 1,
            item -> ItemKey.of(item.getItem(), item.getComponentsPatch()),
            key -> key.tank() != null ? null : key.patch().isEmpty() ? ItemResource.of(key.item()) : ItemResource.of(key.toStack(1)));
    private static final Kind<FluidResource> FLUIDS = new Kind<>(Capabilities.Fluid.BLOCK, ItemStore.UNIT,
            fluid -> ItemKey.of(TankContent.of(fluid.getFluid(), fluid.getComponentsPatch())),
            key -> {
                TankContent content = key.tank();
                FluidResource fluid = content == null ? FluidResource.EMPTY : FluidResource.of(content.fluid(), content.components());
                return fluid.isEmpty() ? null : fluid;
            });

    @Override
    public Cache cache(ServerLevel level, BlockPos pos, Direction side) {
        Cache store = new JoinedStores(ITEMS.cache(level, pos, side), FLUIDS.cache(level, pos, side));
        return NeoForgeTanks.MEKANISM ? new JoinedStores(store, MekanismChemicals.kind(level.registryAccess()).cache(level, pos, side)) : store;
    }

    @Override
    public boolean present(Level level, BlockPos pos, @Nullable Direction side) {
        return ITEMS.present(level, pos, side) || FLUIDS.present(level, pos, side)
                || NeoForgeTanks.MEKANISM && MekanismChemicals.kind(level.registryAccess()).present(level, pos, side);
    }

    @Override
    public boolean busy() {
        return Transaction.getLifecycle() != Transaction.Lifecycle.NONE;
    }

    public static ItemStore ofFluids(ResourceHandler<FluidResource> tanks) {
        return new Store<>(FLUIDS, tanks);
    }

    /**
     * @param unit     amount that counts as one item
     * @param resource null for keys of another kind
     */
    record Kind<R extends Resource>(BlockCapability<ResourceHandler<R>, @Nullable Direction> capability, int unit,
            Function<R, ItemKey> key, Function<ItemKey, @Nullable R> resource) {
        boolean present(Level level, BlockPos pos, @Nullable Direction side) {
            return level.getCapability(capability, pos, side) != null;
        }

        Cache cache(ServerLevel level, BlockPos pos, Direction side) {
            return new Cache() {
                private BlockCapabilityCache<ResourceHandler<R>, @Nullable Direction> found = BlockCapabilityCache.create(capability, level, pos, side);
                /** The other half of a large chest, as the lookup knows it. */
                private @Nullable BlockEntity half;
                private @Nullable ResourceHandler<R> handler;
                private @Nullable ItemStore store;

                /**
                 * Reuses the wrapper while the handler stays the same. Checks that the store is loaded first, because the
                 * lookup keeps its answer until the chunk leaves the memory, and changes in between are not saved. It hears
                 * nothing of the other half of a large chest, so it starts over when another one stands there.
                 */
                @Override
                public @Nullable ItemStore get() {
                    ResourceHandler<R> now = null;
                    if (ItemStores.loaded(level, pos)) {
                        BlockPos other = ItemStores.otherHalf(level, pos);
                        BlockEntity there = other == null ? null : level.getBlockEntity(other);
                        if (there != half) {
                            half = there;
                            found = BlockCapabilityCache.create(capability, level, pos, side);
                        }
                        now = found.getCapability();
                    }
                    if (now != handler) {
                        handler = now;
                        store = now == null ? null : new Store<>(Kind.this, now);
                    }
                    return store;
                }
            };
        }
    }

    /** Runs each call in its own transaction. */
    private record Store<R extends Resource>(Kind<R> kind, ResourceHandler<R> handler) implements ItemStore {
        @Override
        public int slots() {
            return handler.size();
        }

        @Override
        public ItemKey at(int slot) {
            R resource = handler.getResource(slot);
            return resource.isEmpty() ? ItemKey.EMPTY : kind.key().apply(resource);
        }

        @Override
        public int count(int slot) {
            return handler.getAmountAsInt(slot) / kind.unit();
        }

        @Override
        public boolean hasSlots() {
            return true;
        }

        @Override
        public boolean accepts(ItemKey key) {
            R resource = kind.resource().apply(key);
            return resource != null && IntStream.range(0, handler.size()).anyMatch(slot -> handler.isValid(slot, resource));
        }

        @Override
        public int insertInto(int slot, ItemKey key, int most, boolean commit) {
            R resource = kind.resource().apply(key);
            return resource == null ? 0 : move(most, false, commit, (amount, transaction) -> handler.insert(slot, resource, amount, transaction));
        }

        @Override
        public int insert(ItemKey key, int most, boolean whole, boolean commit) {
            R resource = kind.resource().apply(key);
            return resource == null ? 0 : move(most, whole, commit, (amount, transaction) -> handler.insert(resource, amount, transaction));
        }

        @Override
        public int extract(int slot, ItemKey key, int most, boolean commit) {
            R resource = kind.resource().apply(key);
            return resource == null ? 0 : move(most, false, commit, (amount, transaction) -> slot == ANY_SLOT
                    ? handler.extract(resource, amount, transaction) : handler.extract(slot, resource, amount, transaction));
        }

        /** Tries again with less if a part of a unit would be moved. */
        private int move(int most, boolean whole, boolean commit, Move move) {
            int count = most;
            while (count > 0) {
                try (Transaction transaction = Transaction.openRoot()) {
                    int moved = move.run(count * kind.unit(), transaction);
                    count = moved / kind.unit();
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
    }

    @FunctionalInterface
    private interface Move {
        int run(int amount, Transaction transaction);
    }
}
