package com.skottie.justbelts.manager;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;

import com.skottie.justbelts.common.Parcel;

import com.skottie.justbelts.platform.ItemKey;
import com.skottie.linecore.BeltGraph;

import net.minecraft.world.item.ItemStack;

/**
 * Maps items (with components) to small ids, so they can be stored in int arrays. The ids are saved with the level. An item
 * keeps its id at least until the level is loaded again, and beyond that while a package holds it ({@link #forgetUnused}).
 * <p>A package with a destination has an id of its own for the same item ({@link #sendTo}). {@link #plain} is the one without.
 */
public final class ItemPalette {
    public static final int EMPTY = 0;

    private final List<ItemKey> keys = new ArrayList<>(List.of(ItemKey.EMPTY));
    /** Only those without a destination. */
    private final Object2IntOpenHashMap<ItemKey> ids = new Object2IntOpenHashMap<>();
    private final Int2ObjectOpenHashMap<Destination> destinations = new Int2ObjectOpenHashMap<>();
    private final Object2IntOpenHashMap<Destination> sent = new Object2IntOpenHashMap<>();
    /** Ids without an item, for the next ones that come. */
    private final IntArrayList free = new IntArrayList();
    /** Given out since the last {@link #takeNew}. */
    private final IntArrayList fresh = new IntArrayList();
    /** Ids in use since loading. Null if nothing was loaded, or once the others are forgotten. */
    private @Nullable IntOpenHashSet used;

    /** An item that goes to a place, {@code plain} is its id without the place. */
    private record Destination(int plain, long place) {
    }

    public ItemPalette() {
        ids.put(ItemKey.EMPTY, EMPTY);
    }

    /**
     * The first entry has to be the empty item. Items that no longer exist are empty as well, and lose their destination.
     * @param places as in {@link #places}
     */
    ItemPalette(List<ItemKey> saved, List<Long> places) {
        this();
        Int2LongOpenHashMap placeOf = new Int2LongOpenHashMap();
        for (int index = 0; index + 1 < places.size(); index += 2) {
            placeOf.put(Math.toIntExact(places.get(index)), (long) places.get(index + 1));
        }
        for (int id = 1; id < saved.size(); id++) {
            keys.add(saved.get(id));
            if (!saved.get(id).isEmpty() && !placeOf.containsKey(id)) {
                ids.put(saved.get(id), id);
            }
        }
        placeOf.int2LongEntrySet().forEach(entry -> {
            int id = entry.getIntKey();
            if (id > EMPTY && id < saved.size() && !saved.get(id).isEmpty()) {
                add(id, new Destination(ids.computeIfAbsent(saved.get(id), unknown -> add(saved.get(id))), entry.getLongValue()));
            }
        });
        used = new IntOpenHashSet();
    }

    public int idOf(ItemKey key) {
        int id = ids.computeIfAbsent(key, unknown -> add(key));
        use(id);
        return id;
    }

    private int add(ItemKey key) {
        int id;
        if (free.isEmpty()) {
            id = keys.size();
            keys.add(key);
        } else {
            id = free.popInt();
            keys.set(id, key);
        }
        fresh.add(id);
        return id;
    }

    private void add(int id, Destination destination) {
        destinations.put(id, destination);
        sent.put(destination, id);
    }

    /** The id of the same item on its way to {@code place}, {@link BeltGraph#NOWHERE} for none. */
    public int sendTo(int id, long place) {
        int plain = plain(id);
        if (place == BeltGraph.NOWHERE) {
            return plain;
        }
        Destination destination = new Destination(plain, place);
        if (!sent.containsKey(destination)) {
            add(add(key(plain)), destination);
        }
        int there = sent.getInt(destination);
        use(there);
        return there;
    }

    /** Where a package goes, or {@link BeltGraph#NOWHERE}. Accepts item ids and packages. */
    public long place(int id) {
        Destination destination = destinations.get(Parcel.kind(id));
        return destination == null ? BeltGraph.NOWHERE : destination.place();
    }

    /** The id of the item without a destination. Accepts item ids and packages. */
    public int plain(int id) {
        Destination destination = destinations.get(Parcel.kind(id));
        return destination == null ? Parcel.kind(id) : destination.plain();
    }

    /** Has to be called for every package that is loaded, see {@link #forgetUnused}. */
    public void use(int... cargo) {
        if (used != null) {
            for (int one : cargo) {
                used.add(Parcel.kind(one));
                used.add(plain(one));
            }
        }
    }

    /** Drops the items that no package had when the level was saved. Otherwise the list would only ever grow. */
    public void forgetUnused() {
        if (used == null) {
            return;
        }
        for (int id = keys.size() - 1; id > EMPTY; id--) {
            if (used.contains(id)) {
                continue;
            }
            Destination destination = destinations.remove(id);
            if (destination == null) {
                ids.remove(keys.get(id), id);
            } else {
                sent.removeInt(destination);
            }
            if (id == keys.size() - 1) {
                keys.removeLast();
            } else {
                keys.set(id, ItemKey.EMPTY);
                free.add(id);
            }
        }
        used = null;
    }

    /** Ids given out since the last call. */
    public int[] takeNew() {
        int[] taken = fresh.toIntArray();
        fresh.clear();
        return taken;
    }

    /**
     * Id of {@code key} or {@link #EMPTY}, without creating one. Use this for checks, because every id stays until the
     * level is loaded again. {@link #idOf} creates one.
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

    /** Id and place in turns, for all that have a destination. */
    List<Long> places() {
        List<Long> places = new ArrayList<>();
        for (int id = 1; id < keys.size(); id++) {
            if (destinations.containsKey(id)) {
                places.add((long) id);
                places.add(destinations.get(id).place());
            }
        }
        return places;
    }
}
