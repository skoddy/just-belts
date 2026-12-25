package com.skottie.justbelts.platform;

/**
 * Loader independent view of a block's inventory and tanks. Every call is its own transaction.
 * <p>Tanks count in units of {@link #UNIT} mB, a rest below that stays where it is.
 */
public interface ItemStore {
    /** For {@link #extract}. */
    int ANY_SLOT = -1;
    int UNIT = 1000;

    int slots();

    ItemKey at(int slot);

    /**
     * @param whole  insert all {@code most} items or nothing
     * @param commit false to simulate
     * @return number of items inserted
     */
    int insert(ItemKey key, int most, boolean whole, boolean commit);

    /**
     * @param slot   slot index or {@link #ANY_SLOT}
     * @param commit false to simulate
     * @return number of items extracted
     */
    int extract(int slot, ItemKey key, int most, boolean commit);
}
