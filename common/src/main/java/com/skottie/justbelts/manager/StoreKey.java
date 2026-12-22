package com.skottie.justbelts.manager;

import java.util.function.Function;

/** Identifies a store of the {@link BeltManager}, see {@link BeltManager#stores} and {@link BeltManager#store}. */
public final class StoreKey<S extends EntryStore> {
    private final String name;
    private final Function<BeltManager, S> create;
    private int index = -1;

    /** @param name key in the save file */
    public StoreKey(String name, Function<BeltManager, S> create) {
        this.name = name;
        this.create = create;
    }

    String name() {
        return name;
    }

    S create(BeltManager manager) {
        return create.apply(manager);
    }

    int index() {
        if (index < 0) {
            throw new IllegalStateException("The store '" + name + "' is not among BeltManager.stores");
        }
        return index;
    }

    void listedAt(int index) {
        this.index = index;
    }
}
