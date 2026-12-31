package com.skottie.linecore;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.IntUnaryOperator;

/**
 * What is in the warehouses. Every block is one of its own, also beside another one. Room is counted in parts of a stack: 16 of an item
 * that stacks to 64 are a quarter.
 */
public final class Stock {
    /** Room of a warehouse. */
    public static final int STACKS = 1024;
    /** Against rounding when parts of a stack add up. */
    private static final double TINY = 1e-6;

    public final class Warehouse {
        private final long place;
        private final Map<Integer, Long> content = new TreeMap<>();
        private double used;

        private Warehouse(long place) {
            this.place = place;
        }

        public long place() {
            return place;
        }

        public long has(int item) {
            return content.getOrDefault(item, 0L);
        }

        public Map<Integer, Long> content() {
            return Collections.unmodifiableMap(content);
        }

        /** In stacks. */
        public double used() {
            return used;
        }

        /** In whole stacks for the player: a part counts as one, but {@link #STACKS} only when not one more item of 64 to a stack fits. */
        public long shown() {
            long up = (long) Math.ceil(used - TINY);
            return up == STACKS && (STACKS - used) * 64 + TINY >= 1 ? STACKS - 1 : up;
        }

        /** Whether there is room for it, whatever is kept for others. */
        public boolean holds(int item, long count) {
            return (long) Math.floor((STACKS - used) * stackSize.applyAsInt(item) + TINY) >= count;
        }

        /** Whether there is room or not, so ask {@link #holds} before if it was not promised. */
        public void store(int item, long count) {
            change(item, count);
        }

        /** @return what was there, at most {@code count} */
        public long take(int item, long count) {
            long taken = Math.min(has(item), count);
            if (taken > 0) {
                change(item, -taken);
            }
            return taken;
        }

        private void change(int item, long count) {
            if (content.merge(item, count, Long::sum) <= 0) {
                content.remove(item);
            }
            used = content.isEmpty() ? 0 : used + count / (double) stackSize.applyAsInt(item);
        }
    }

    private final IntUnaryOperator stackSize;
    /** In the order of their places, so everyone goes through them alike. */
    private final Map<Long, Warehouse> warehouses = new TreeMap<>();
    private int version;

    /** @param stackSize of an item */
    public Stock(IntUnaryOperator stackSize) {
        this.stackSize = stackSize;
    }

    /** Does nothing if there is one. */
    public void add(long place) {
        if (!warehouses.containsKey(place)) {
            warehouses.put(place, new Warehouse(place));
            version++;
        }
    }

    /** Returns what was in it. */
    public Map<Integer, Long> remove(long place) {
        Warehouse warehouse = warehouses.remove(place);
        if (warehouse == null) {
            return Map.of();
        }
        version++;
        return warehouse.content;
    }

    public boolean has(long place) {
        return warehouses.containsKey(place);
    }

    /** Empty if there is no warehouse. */
    public Map<Integer, Long> content(long place) {
        Warehouse warehouse = warehouses.get(place);
        return warehouse == null ? Map.of() : warehouse.content();
    }

    /** Null if there is none. */
    public Warehouse at(long place) {
        return warehouses.get(place);
    }

    public Collection<Warehouse> warehouses() {
        return Collections.unmodifiableCollection(warehouses.values());
    }

    /** Another number whenever {@link #warehouses} returns others than before. */
    int version() {
        return version;
    }
}
