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

    int count(int slot);

    /** False if it only knows its items as a whole. Then {@link #insertInto} works like {@link #insert}. */
    boolean hasSlots();

    /**
     * Whether some slot takes this item at all, whatever is in it now. A loader that cannot tell asks whether one takes it now.
     */
    boolean accepts(ItemKey key);

    /**
     * @param commit false to simulate
     * @return number of items inserted into this slot
     */
    int insertInto(int slot, ItemKey key, int most, boolean commit);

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
