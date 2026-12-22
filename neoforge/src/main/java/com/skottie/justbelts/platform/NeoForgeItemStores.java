package com.skottie.justbelts.platform;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** NeoForge implementation of {@link ItemStores}, based on the item capability. */
public final class NeoForgeItemStores implements ItemStores {
    @Override
    public Cache cache(ServerLevel level, BlockPos pos, Direction side) {
        BlockCapabilityCache<ResourceHandler<ItemResource>, @Nullable Direction> capability =
                BlockCapabilityCache.create(Capabilities.Item.BLOCK, level, pos, side);
        return new Cache() {
            private @Nullable ResourceHandler<ItemResource> handler;
            private @Nullable Store store;

            /** Reuses the wrapper while the handler stays the same. */
            @Override
            public @Nullable ItemStore get() {
                ResourceHandler<ItemResource> now = capability.getCapability();
                if (now != handler) {
                    handler = now;
                    store = now == null ? null : new Store(now);
                }
                return store;
            }
        };
    }

    @Override
    public boolean present(Level level, BlockPos pos, @Nullable Direction side) {
        return level.getCapability(Capabilities.Item.BLOCK, pos, side) != null;
    }

    /** Runs each call in its own transaction. */
    private record Store(ResourceHandler<ItemResource> handler) implements ItemStore {
        @Override
        public int slots() {
            return handler.size();
        }

        @Override
        public ItemKey at(int slot) {
            ItemResource resource = handler.getResource(slot);
            return resource.isEmpty() ? ItemKey.EMPTY : ItemKey.of(resource.getItem(), resource.getComponentsPatch());
        }

        @Override
        public int insert(ItemKey key, int most, boolean whole, boolean commit) {
            try (Transaction transaction = Transaction.openRoot()) {
                int taken = handler.insert(resource(key), most, transaction);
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
            ItemResource resource = resource(key);
            try (Transaction transaction = Transaction.openRoot()) {
                int taken = slot == ANY_SLOT ? handler.extract(resource, most, transaction)
                        : handler.extract(slot, resource, most, transaction);
                if (taken > 0 && commit) {
                    transaction.commit();
                }
                return taken;
            }
        }

        private static ItemResource resource(ItemKey key) {
            return key.patch().isEmpty() ? ItemResource.of(key.item()) : ItemResource.of(key.toStack(1));
        }
    }
}
