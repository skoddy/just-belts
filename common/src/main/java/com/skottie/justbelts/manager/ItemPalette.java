package com.skottie.justbelts.manager;

import java.util.ArrayList;
import java.util.List;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;

import com.skottie.justbelts.common.Parcel;

import com.skottie.justbelts.platform.ItemKey;

import net.minecraft.world.item.ItemStack;

/**
 * Maps items (with components) to small ids, so they can be stored in int arrays. Ids never change and are saved with
 * the level.
 */
public final class ItemPalette {
    public static final int EMPTY = 0;

    private final List<ItemKey> keys = new ArrayList<>(List.of(ItemKey.EMPTY));
    private final Object2IntOpenHashMap<ItemKey> ids = new Object2IntOpenHashMap<>();

    public ItemPalette() {
        ids.put(ItemKey.EMPTY, EMPTY);
    }

    /** The first entry has to be the empty item. Items that no longer exist are empty as well. */
    ItemPalette(List<ItemKey> saved) {
        this();
        for (int id = 1; id < saved.size(); id++) {
            keys.add(saved.get(id));
            if (!saved.get(id).isEmpty()) {
                ids.put(saved.get(id), id);
            }
        }
    }

    public int idOf(ItemKey key) {
        return ids.computeIfAbsent(key, unknown -> {
            keys.add(key);
            return keys.size() - 1;
        });
    }

    /**
     * Id of {@code key} or {@link #EMPTY}, without creating one. Use this for checks, because ids are permanent. {@link
     * #idOf} creates one.
     */
    public int known(ItemKey key) {
        return ids.getInt(key);
    }

    /** Accepts item ids and packages ({@link Parcel}). */
    public ItemKey key(int id) {
        return keys.get(Parcel.kind(id));
    }

    public ItemStack stack(int cargo) {
        return key(cargo).toStack(Parcel.count(cargo));
    }

    /** Includes the empty item. */
    public int size() {
        return keys.size();
    }

    List<ItemKey> keys() {
        return keys;
    }
}
