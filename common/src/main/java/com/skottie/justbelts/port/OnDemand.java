package com.skottie.justbelts.port;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.manager.ItemPalette;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.ItemStore;
import com.skottie.linecore.Demand;

/**
 * What an input port orders from warehouses, and the items that wait in the port until the machine takes them.
 * <p>Items are ids of the {@link ItemPalette} without a destination. The same item in two slots is one {@link Demand}.
 */
final class OnDemand {
    static final int SLOTS = 4;
    /** Stacks a slot can ask for. */
    static final int MOST = 16;
    /** Packages without this destination that are taken after the start, because they stand in the way. */
    private static final int LEFTOVERS = 64;

    boolean on;
    /** The orders of this port go before those of others. */
    boolean first;
    /** {@link ItemPalette#EMPTY} for an empty slot. */
    final int[] items = new int[SLOTS];
    final int[] amounts = new int[SLOTS];
    /** Sides of the machine, 3D data values. */
    final int[] sides = new int[SLOTS];
    final Map<Integer, Integer> inside = new LinkedHashMap<>();
    /** By item. Empty while nothing is ordered. */
    private final Map<Integer, Demand> demands = new LinkedHashMap<>();
    int leftovers;
    /** Whether something came in or changed since the last look. */
    boolean fresh = true;
    /** Items whose stock in the machine was read since they are ordered. */
    private final Set<Integer> looked = new HashSet<>();

    /** While all slots are empty the port works as without it. */
    boolean active() {
        return on && Arrays.stream(items).anyMatch(item -> item != ItemPalette.EMPTY);
    }

    /** Whether there is nothing to keep. */
    boolean blank() {
        return !on && !first && inside.isEmpty() && Arrays.stream(items).allMatch(item -> item == ItemPalette.EMPTY);
    }

    boolean uses(int side) {
        return on && names(side);
    }

    /** Whether a slot has this side, also while it is switched off. */
    boolean names(int side) {
        for (int slot = 0; slot < SLOTS; slot++) {
            if (items[slot] != ItemPalette.EMPTY && sides[slot] == side) {
                return true;
            }
        }
        return false;
    }

    Collection<Demand> demands() {
        return demands.values();
    }

    /** Call this after every change of slots or the switch. {@code linked}: the port is an input. */
    void renew(long port, boolean linked) {
        fresh = true;
        if (!active() || !linked) {
            demands.clear();
            looked.clear();
            return;
        }
        Map<Integer, Integer> wanted = new LinkedHashMap<>();
        for (int slot = 0; slot < SLOTS; slot++) {
            if (items[slot] != ItemPalette.EMPTY) {
                wanted.merge(items[slot], amounts[slot], Integer::sum);
            }
        }
        demands.keySet().retainAll(wanted.keySet());
        looked.retainAll(wanted.keySet());
        wanted.forEach((item, amount) -> {
            Demand demand = demands.get(item);
            if (demand == null) {
                demand = new Demand(port, item, amount);
                demands.put(item, demand);
            }
            demand.setAmount(amount);
            demand.setFirst(first);
            demand.setInside(inside.getOrDefault(item, 0));
        });
    }

    /** The use of an item counts from now on, because it is looked for at another side. */
    void forgetUse(int item) {
        looked.remove(item);
        fresh = true;
    }

    void restart() {
        leftovers = 0;
    }

    boolean takesLeftover() {
        return leftovers < LEFTOVERS;
    }

    void leftover() {
        leftovers++;
    }

    void put(int item, int count) {
        inside.merge(item, count, Integer::sum);
        Demand demand = demands.get(item);
        if (demand != null) {
            demand.arrived(count);
        }
        fresh = true;
    }

    // ---- the machine -------------------------------------------------------------------------------------------------

    /** The machine is away, so nothing is ordered. */
    void away() {
        demands.values().forEach(demand -> demand.setOpen(false));
    }

    /**
     * Reads what is in the machine and fills it.
     * @param stores the machine at a side, null if it has nothing there
     * @param same   whether two sides lead to the same slots
     * @param keys   the item of an id
     * @param look   whether the time for a look has come, otherwise it is only filled
     */
    void work(IntFunction<@Nullable ItemStore> stores, SameSlots same, IntFunction<ItemKey> keys, boolean look, long now) {
        for (Demand demand : List.copyOf(demands.values())) {
            Map<Integer, Integer> spots = spots(demand.item, same);
            int stock = stock(stores, keys.apply(demand.item), spots);
            if (looked.add(demand.item)) {
                demand.start(stock);
            } else if (look) {
                demand.look(stock, now);
            }
            demand.setOpen(true);
            if (inside.getOrDefault(demand.item, 0) > 0) {
                fill(stores, same, keys, demand, spots);
            }
        }
    }

    @FunctionalInterface
    interface SameSlots {
        boolean test(int side, int other);
    }

    /** Amounts by side. Sides that lead to the same slots count as the first of them. */
    private Map<Integer, Integer> spots(int item, SameSlots same) {
        Map<Integer, Integer> spots = new LinkedHashMap<>();
        for (int slot = 0; slot < SLOTS; slot++) {
            if (items[slot] == item) {
                int side = sides[slot];
                int first = spots.keySet().stream().filter(other -> same.test(other, side)).findFirst().orElse(side);
                spots.merge(first, amounts[slot], Integer::sum);
            }
        }
        return spots;
    }

    private static int stock(IntFunction<@Nullable ItemStore> stores, ItemKey key, Map<Integer, Integer> spots) {
        int stock = 0;
        for (int side : spots.keySet()) {
            ItemStore store = stores.apply(side);
            stock += store == null ? 0 : stock(store, key);
        }
        return stock;
    }

    private static int stock(ItemStore store, ItemKey key) {
        int stock = 0;
        for (int slot = 0; slot < store.slots(); slot++) {
            if (key.equals(store.at(slot))) {
                stock += store.count(slot);
            }
        }
        return stock;
    }

    /** Up to the amount of each side, the emptier one first. */
    private void fill(IntFunction<@Nullable ItemStore> stores, SameSlots same, IntFunction<ItemKey> keys, Demand demand, Map<Integer, Integer> spots) {
        ItemKey key = keys.apply(demand.item);
        Map<Integer, Integer> there = new HashMap<>();
        for (int side : spots.keySet()) {
            ItemStore store = stores.apply(side);
            there.put(side, store == null ? 0 : stock(store, key));
        }
        List<Integer> order = new ArrayList<>(spots.keySet());
        order.sort((one, other) -> Double.compare(there.get(one) / (double) spots.get(one), there.get(other) / (double) spots.get(other)));
        for (int side : order) {
            ItemStore store = stores.apply(side);
            int most = Math.min(inside.getOrDefault(demand.item, 0), spots.get(side) - there.get(side));
            if (store == null || most <= 0) {
                continue;
            }
            int moved = store.hasSlots() ? insertBeside(store, key, most, there.get(side) > 0, missing(store, same, keys, demand.item, side))
                    : store.insert(key, most, false, true);
            if (moved > 0) {
                removeInside(demand.item, moved);
                demand.inserted(moved);
            }
        }
    }

    private void removeInside(int item, int count) {
        inside.computeIfPresent(item, (key, waiting) -> waiting > count ? waiting - count : null);
    }

    /** Other items ordered for this side of which the machine has nothing there. */
    private List<ItemKey> missing(ItemStore store, SameSlots same, IntFunction<ItemKey> keys, int item, int side) {
        List<ItemKey> missing = new ArrayList<>();
        for (int slot = 0; slot < SLOTS; slot++) {
            if (items[slot] != ItemPalette.EMPTY && items[slot] != item && same.test(sides[slot], side)) {
                ItemKey key = keys.apply(items[slot]);
                if (!missing.contains(key) && stock(store, key) == 0) {
                    missing.add(key);
                }
            }
        }
        return missing;
    }

    /**
     * Fills started stacks first. An empty slot is only taken if all missing items still find one, or if this item is missing itself.
     */
    private static int insertBeside(ItemStore store, ItemKey key, int most, boolean has, List<ItemKey> missing) {
        int moved = 0;
        List<Integer> empty = new ArrayList<>();
        for (int slot = 0; slot < store.slots() && moved < most; slot++) {
            ItemKey there = store.at(slot);
            if (there.isEmpty()) {
                empty.add(slot);
            } else if (there.equals(key)) {
                moved += store.insertInto(slot, key, most - moved, true);
            }
        }
        if (moved >= most || empty.isEmpty()) {
            return moved;
        }
        if (missing.isEmpty()) {
            for (int slot : empty) {
                moved += moved < most ? store.insertInto(slot, key, most - moved, true) : 0;
            }
            return moved;
        }
        List<List<Integer>> homes = new ArrayList<>();
        for (ItemKey other : missing) {
            List<Integer> takes = new ArrayList<>();
            for (int slot : empty) {
                // one more than there are items is always enough
                if (takes.size() <= missing.size() && store.insertInto(slot, other, 1, false) > 0) {
                    takes.add(slot);
                }
            }
            homes.add(takes);
        }
        int needed = housed(homes, 0, new ArrayList<>());
        List<Integer> taken = new ArrayList<>();
        for (int slot : empty) {
            taken.add(slot);
            int part = moved < most && housed(homes, 0, taken) >= needed ? store.insertInto(slot, key, most - moved, true) : 0;
            moved += part;
            if (part == 0) {
                taken.removeLast();
            }
        }
        for (int slot : empty) {
            if (moved == 0 && !has) {
                moved = store.insertInto(slot, key, most, true);
            }
        }
        return moved;
    }

    /** How many of the items from {@code index} on find a slot of their own. */
    private static int housed(List<List<Integer>> homes, int index, List<Integer> taken) {
        if (index == homes.size()) {
            return 0;
        }
        int best = housed(homes, index + 1, taken);
        for (int slot : homes.get(index)) {
            if (!taken.contains(slot)) {
                taken.add(slot);
                best = Math.max(best, 1 + housed(homes, index + 1, taken));
                taken.remove((Integer) slot);
            }
        }
        return best;
    }

    /** Nothing is ordered any more, so all that waits goes in, at the side of its slot or else at the port's own. */
    void empty(IntFunction<@Nullable ItemStore> stores, IntFunction<ItemKey> keys, int access) {
        for (int item : List.copyOf(inside.keySet())) {
            int side = access;
            for (int slot = 0; slot < SLOTS; slot++) {
                side = items[slot] == item ? sides[slot] : side;
            }
            ItemStore store = side == PortStore.NO_ACCESS ? null : stores.apply(side);
            if (store != null) {
                removeInside(item, store.insert(keys.apply(item), inside.get(item), false, true));
            }
        }
    }
}
