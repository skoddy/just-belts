package com.skottie.justbelts.manager;

import java.util.ArrayList;
import java.util.List;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;

import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.platform.ItemKey;

/**
 * Maps {@link ItemFilter}s to small ids, like {@link ItemPalette} does for items. Ids never change and are saved with
 * the level.
 */
public final class FilterPalette {
    public static final int NONE = 0;

    private final ItemPalette items;
    /** {@link ItemFilter#NONE} for {@link #NONE} and for filters that lost every item, which let nothing through. */
    private final List<ItemFilter> filters = new ArrayList<>();
    private final Object2IntOpenHashMap<ItemFilter> ids = new Object2IntOpenHashMap<>();

    public FilterPalette(ItemPalette items) {
        this.items = items;
        filters.add(ItemFilter.NONE);
    }

    FilterPalette(ItemPalette items, List<ItemFilter> saved) {
        this(items);
        for (int id = 1; id < saved.size(); id++) {
            add(saved.get(id));
        }
    }

    /** If a filter exists twice, {@link #idOf} returns the first id. */
    private void add(ItemFilter filter) {
        filters.add(filter);
        if (!filter.isNone()) {
            ids.putIfAbsent(filter, filters.size() - 1);
        }
    }

    /** {@link #NONE} for empty filters. */
    public int idOf(ItemFilter filter) {
        if (filter.isNone()) {
            return NONE;
        }
        return ids.computeIfAbsent(filter, key -> {
            filters.add(filter);
            return filters.size() - 1;
        });
    }

    /** {@link ItemFilter#NONE} for unknown ids. */
    public ItemFilter filter(int id) {
        return works(id) ? filters.get(id) : ItemFilter.NONE;
    }

    /** False for {@link #NONE} and unknown ids. A filter that lost every item still works: it lets nothing through. */
    public boolean works(int id) {
        return id > 0 && id < filters.size();
    }

    /** Ignores the stack size. */
    public boolean passes(int id, int cargo) {
        int kind = Parcel.kind(cargo);
        return kind > 0 && passes(id, items.key(kind));
    }

    public boolean passes(int id, ItemKey key) {
        return filter(id).matches(key);
    }

    List<ItemFilter> saved() {
        return List.copyOf(filters);
    }
}
