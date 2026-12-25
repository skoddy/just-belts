package com.skottie.justbelts.platform;

import org.jspecify.annotations.Nullable;

/** Two stores of one block as one, for example its inventory and its tanks. The slots of the second follow the first's. */
public final class JoinedStores implements ItemStores.Cache {
    private final ItemStores.Cache first;
    private final ItemStores.Cache second;
    private @Nullable Joined joined;

    public JoinedStores(ItemStores.Cache first, ItemStores.Cache second) {
        this.first = first;
        this.second = second;
    }

    @Override
    public @Nullable ItemStore get() {
        ItemStore one = first.get();
        ItemStore other = second.get();
        if (one == null || other == null) {
            return one == null ? other : one;
        }
        if (joined == null || joined.first != one || joined.second != other) {
            joined = new Joined(one, other);
        }
        return joined;
    }

    /** Each store refuses what belongs into the other. */
    private record Joined(ItemStore first, ItemStore second) implements ItemStore {
        @Override
        public int slots() {
            return first.slots() + second.slots();
        }

        @Override
        public ItemKey at(int slot) {
            int behind = slot - first.slots();
            return behind < 0 ? first.at(slot) : second.at(behind);
        }

        @Override
        public int insert(ItemKey key, int most, boolean whole, boolean commit) {
            int taken = first.insert(key, most, whole, commit);
            return taken > 0 ? taken : second.insert(key, most, whole, commit);
        }

        @Override
        public int extract(int slot, ItemKey key, int most, boolean commit) {
            if (slot == ANY_SLOT) {
                int taken = first.extract(ANY_SLOT, key, most, commit);
                return taken > 0 ? taken : second.extract(ANY_SLOT, key, most, commit);
            }
            int behind = slot - first.slots();
            return behind < 0 ? first.extract(slot, key, most, commit) : second.extract(behind, key, most, commit);
        }
    }
}
