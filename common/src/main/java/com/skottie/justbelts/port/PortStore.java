package com.skottie.justbelts.port;

import java.util.Arrays;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.conveyor.BeltLinks;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.manager.EntryStore;
import com.skottie.justbelts.manager.FilterPalette;
import com.skottie.justbelts.manager.ItemPalette;
import com.skottie.justbelts.manager.StoreKey;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.ItemStore;
import com.skottie.justbelts.platform.ItemStores;
import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.TimerWheel;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * All cargo ports of a level. A port connects a belt to an inventory or tank through {@link ItemStores}.
 * <p>The belt decides the direction: running into the store makes it an input, coming from the store an output. The
 * port uses one face of the store ({@link #accessAt}), by default the one it is attached to. Each face can only be used
 * by one port. Without a free face it stays idle until the player selects one.
 * <p>Outputs create packages of up to {@link #takeAt} items, or exactly that many ({@link #exactAt}), and can have a
 * filter. Inputs accept everything. The output settings are kept while a port is an input.
 * <p>There is no event for changed inventories, so waiting ports poll every {@link #POLL} ticks, or every {@link
 * #POLL_UNLOADED} if the store is in an unloaded chunk.
 */
public final class PortStore extends EntryStore {
    static final int POLL = 8;
    static final int POLL_UNLOADED = 40;
    public static final int NO_FILTER = FilterPalette.NONE;
    /** No face selected, the port is idle. */
    public static final int NO_ACCESS = -1;
    /** Distance the belt extends beyond its block. Packages are handed over right at the store's face. */
    static final int REACH = 0;

    /** Direction away from the store, 2D data value. */
    private int[] gate = new int[firstCapacity()];
    private int[] role = new int[firstCapacity()];
    private int[] timer = new int[firstCapacity()];
    /** Id in the {@link FilterPalette}. */
    private int[] filter = new int[firstCapacity()];
    /** Items per package. */
    private int[] take = new int[firstCapacity()];
    /** 1 to wait for exactly {@link #take} items, 0 to take up to that many. */
    private int[] exact = new int[firstCapacity()];
    /** 3D data value or {@link #NO_ACCESS}. */
    private int[] access = new int[firstCapacity()];
    /** Not saved. */
    private BeltGraph.@Nullable Taker[] taker = new BeltGraph.Taker[firstCapacity()];
    /** Whether an output is connected to its belt. Not saved. */
    private boolean[] feeding = new boolean[firstCapacity()];
    /** Whether an output already waits for space on its belt. Not saved. */
    private boolean[] waitingForRoom = new boolean[firstCapacity()];
    /** Cached lookup, not saved. Without it, inputs would search for the inventory each time the belt moves. */
    private ItemStores.@Nullable Cache[] stores = new ItemStores.Cache[firstCapacity()];

    public static final StoreKey<PortStore> KEY = new StoreKey<>("ports", PortStore::new);

    public static PortStore of(BeltManager manager) {
        return manager.store(KEY);
    }

    public static PortStore in(ServerLevel level) {
        return of(BeltManager.get(level));
    }

    public PortStore(BeltManager manager) {
        super(manager);
    }

    @Override
    protected void grow(int size) {
        gate = Arrays.copyOf(gate, size);
        role = Arrays.copyOf(role, size);
        timer = Arrays.copyOf(timer, size);
        filter = Arrays.copyOf(filter, size);
        take = Arrays.copyOf(take, size);
        exact = Arrays.copyOf(exact, size);
        access = Arrays.copyOf(access, size);
        taker = Arrays.copyOf(taker, size);
        feeding = Arrays.copyOf(feeding, size);
        waitingForRoom = Arrays.copyOf(waitingForRoom, size);
        stores = Arrays.copyOf(stores, size);
    }

    /** Does nothing if the port already exists. */
    public int add(BlockPos position, Direction facing) {
        int known = idAt(position);
        if (known >= 0) {
            return known;
        }
        int id = addEntry(position);
        gate[id] = facing.get2DDataValue();
        role[id] = PortRole.NEUTRAL.ordinal();
        timer[id] = TimerWheel.NONE;
        filter[id] = NO_FILTER;
        take[id] = 1;
        exact[id] = 0;
        access[id] = free(id, facing.get3DDataValue()) ? facing.get3DDataValue() : NO_ACCESS;
        taker[id] = null;
        feeding[id] = false;
        waitingForRoom[id] = false;
        stores[id] = null;
        relink(id);
        // the belt's end changes when it has a port
        BeltStore.of(manager).showAt(position.asLong());
        return id;
    }

    /**
     * The block was placed again, for example because a belt was added or removed, or it was rotated by another mod.
     * Keeps the settings.
     */
    public void setAgain(BlockPos position, Direction facing) {
        int id = idAt(position);
        if (id < 0) {
            add(position, facing);
            return;
        }
        if (gate[id] != facing.get2DDataValue()) {
            unlinkBelt(id);
            role[id] = PortRole.NEUTRAL.ordinal();
            stores[id] = null;
            gate[id] = facing.get2DDataValue();
            // different store: use the face the port is attached to, if it is free
            access[id] = free(id, facing.get3DDataValue()) ? facing.get3DDataValue() : NO_ACCESS;
            manager.setDirty();
        }
        relink(id);
        BeltStore.of(manager).showAt(position.asLong());
    }

    public void removeAt(BlockPos position) {
        int id = idAt(position);
        if (id >= 0) {
            remove(id);
        }
    }

    @Override
    public void remove(int id) {
        unlinkBelt(id);
        long belt = beltPos(id);
        role[id] = PortRole.NEUTRAL.ordinal();
        stores[id] = null;
        super.remove(id);
        BeltStore.of(manager).showAt(belt);
    }

    public Direction gate(int id) {
        return Direction.from2DDataValue(gate[id]);
    }

    public PortRole role(int id) {
        return PortRole.values()[role[id]];
    }

    /** {@link PortRole#NEUTRAL} if there is no port. */
    public PortRole roleAt(BlockPos position) {
        int id = idAt(position);
        return id < 0 ? PortRole.NEUTRAL : role(id);
    }

    /** {@link #NO_FILTER} if there is no filter or no port. */
    public int filterAt(BlockPos position) {
        int id = idAt(position);
        return id < 0 ? NO_FILTER : filter[id];
    }

    public void setFilter(BlockPos position, int cargo) {
        int id = idAt(position);
        if (id < 0 || filter[id] == cargo) {
            return;
        }
        filter[id] = cargo;
        manager.setDirty();
        nudge(id);
    }

    /**
     * Item id if the filter allows {@code key}, otherwise {@link ItemPalette#EMPTY}. Rejected items do not get an id,
     * because ids are permanent.
     */
    private int wanted(int id, ItemKey key) {
        return filter[id] == NO_FILTER || manager.filters().passes(filter[id], key) ? manager.items().idOf(key) : ItemPalette.EMPTY;
    }

    /** 1 if there is no port. */
    public int takeAt(BlockPos position) {
        int id = idAt(position);
        return id < 0 ? 1 : take[id];
    }

    /** Returns false for invalid counts, so callers can pass on client input directly. */
    public boolean setTake(BlockPos position, int count) {
        int id = idAt(position);
        if (id < 0 || count < 1 || count > Parcel.MAX_COUNT) {
            return false;
        }
        if (take[id] != count) {
            take[id] = count;
            manager.setDirty();
        }
        return true;
    }

    /** False if there is no port. */
    public boolean exactAt(BlockPos position) {
        int id = idAt(position);
        return id >= 0 && exact[id] == 1;
    }

    /** Returns false if there is no port. */
    public boolean setExact(BlockPos position, boolean exactly) {
        int id = idAt(position);
        if (id < 0) {
            return false;
        }
        int wanted = exactly ? 1 : 0;
        if (exact[id] != wanted) {
            exact[id] = wanted;
            manager.setDirty();
            nudge(id);
        }
        return true;
    }

    /** 3D data value, or {@link #NO_ACCESS}. */
    public int accessAt(BlockPos position) {
        int id = idAt(position);
        return id < 0 ? NO_ACCESS : access[id];
    }

    /**
     * Selects a face (3D data value) or {@link #NO_ACCESS}. Returns false if the face is invalid, has no inventory
     * access or is used by another port, so callers can pass on client input directly.
     */
    public boolean setAccess(BlockPos position, int face) {
        int id = idAt(position);
        if (id < 0 || face < NO_ACCESS || face >= Direction.values().length) {
            return false;
        }
        if (face != NO_ACCESS && (!opens(id, Direction.from3DDataValue(face)) || !free(id, face))) {
            return false;
        }
        if (access[id] != face) {
            access[id] = face;
            stores[id] = null;
            manager.setDirty();
            relink(id);
        }
        return true;
    }

    /** Whether the block has an inventory or a tank on any side. Required for placing a port. */
    public static boolean hasInventory(Level level, BlockPos store) {
        if (ItemStores.INSTANCE.present(level, store, null)) {
            return true;
        }
        for (Direction face : Direction.values()) {
            if (ItemStores.INSTANCE.present(level, store, face)) {
                return true;
            }
        }
        return false;
    }

    /** False if the chunk is not loaded. */
    private boolean opens(int id, Direction face) {
        ServerLevel level = manager.level();
        BlockPos store = storePos(id);
        return level.isLoaded(store) && ItemStores.INSTANCE.present(level, store, face);
    }

    /** Bit set of 3D data values. */
    public int openFaces(BlockPos position) {
        int id = idAt(position);
        int open = 0;
        for (Direction face : id < 0 ? new Direction[0] : Direction.values()) {
            if (opens(id, face)) {
                open |= 1 << face.get3DDataValue();
            }
        }
        return open;
    }

    /** Port at another side of the same store, encoded by {@link PortSides}. */
    public int besideStore(BlockPos position, Direction side) {
        int id = idAt(position);
        int other = id < 0 ? -1 : portOf(storePos(id), side);
        return other < 0 ? PortSides.NONE : PortSides.encode(role(other), access[other]);
    }

    /** -1 if there is none. */
    private int portOf(BlockPos store, Direction side) {
        int other = side.getAxis().isHorizontal() ? idAt(store.relative(side)) : -1;
        return other >= 0 && gate(other) == side ? other : -1;
    }

    /** Whether no other port uses this face. */
    private boolean free(int id, int face) {
        BlockPos store = storePos(id);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            int beside = portOf(store, side);
            if (beside >= 0 && beside != id && access[beside] == face) {
                return false;
            }
        }
        return true;
    }

    /** Whether an output is waiting for space on its belt. */
    public boolean backedUp(BlockPos position) {
        int id = idAt(position);
        return id >= 0 && waitingForRoom[id];
    }

    private long beltPos(int id) {
        return pos[id];
    }

    private BlockPos storePos(int id) {
        return pos(id).relative(gate(id).getOpposite());
    }

    /** The block behind the port may have changed. */
    public void relinkAt(BlockPos position) {
        beltChanged(position.asLong());
    }

    /** The belt in the port's block changed. */
    public void beltChanged(long position) {
        int id = idAt(position);
        if (id >= 0) {
            relink(id);
        }
    }

    /** Stores in unloaded chunks count as present. */
    private boolean coupled(int id) {
        ServerLevel level = manager.level();
        BlockPos store = storePos(id);
        if (!level.isLoaded(store)) {
            return role(id) != PortRole.NEUTRAL;
        }
        return store(id) != null;
    }

    private PortRole byBelt(int id) {
        return byBelt(BeltStore.of(manager).beltAt(beltPos(id)), gate(id));
    }

    /** Role for a belt in the port's block. Ramps are always neutral, they never end at the port. */
    public static PortRole byBelt(int belt, Direction gate) {
        if (belt == BeltLinks.NONE || BeltLinks.shape(belt).isRamp()) {
            return PortRole.NEUTRAL;
        }
        if (BeltLinks.facing(belt) == gate.getOpposite()) {
            return PortRole.INPUT;
        }
        // look up the source relative to the origin
        return BeltLinks.from(0, belt) == BlockPos.offset(0, gate.getOpposite()) ? PortRole.OUTPUT : PortRole.NEUTRAL;
    }

    /** Updates role and connections. */
    private void relink(int id) {
        PortRole wanted = coupled(id) ? byBelt(id) : PortRole.NEUTRAL;
        if (wanted == role(id)) {
            nudge(id);
        } else {
            unlinkBelt(id);
            role[id] = wanted.ordinal();
            linkBelt(id);
            manager.setDirty();
        }
        // the lamps on the belt's block depend on it
        BeltStore.of(manager).showAt(beltPos(id));
    }

    /** No face of the store selected. */
    public boolean unlinked(long position) {
        int id = idAt(position);
        return id >= 0 && access[id] == NO_ACCESS;
    }

    private BeltGraph graph() {
        return BeltStore.of(manager).graph();
    }

    private void linkBelt(int id) {
        if (role(id) == PortRole.INPUT) {
            BeltGraph.Taker own = new BeltGraph.Taker() {
                @Override
                public boolean take(int cargo) {
                    return PortStore.this.take(id, cargo);
                }

                @Override
                public boolean ready(int cargo) {
                    return PortStore.this.ready(id, cargo);
                }

                @Override
                public int part(int cargo) {
                    return PortStore.this.part(id, cargo);
                }
            };
            taker[id] = own;
            // packages wait at the end of the belt until the store accepts them
            graph().addEdgeTaker(beltPos(id), own, REACH);
            graph().wake(beltPos(id));
        } else if (role(id) == PortRole.OUTPUT) {
            feeding[id] = true;
            graph().addEdgeFeedPoint(beltPos(id), REACH);
            pump(id);
        }
    }

    private void unlinkBelt(int id) {
        if (taker[id] != null) {
            graph().removeTaker(beltPos(id), taker[id]);
            taker[id] = null;
        }
        if (feeding[id]) {
            feeding[id] = false;
            graph().removeFeedPoint(beltPos(id));
        }
        waitingForRoom[id] = false;
        cancelTimer(id);
    }

    /** Retries a waiting port. */
    private void nudge(int id) {
        if (role(id) == PortRole.INPUT) {
            graph().wake(beltPos(id));
        } else if (role(id) == PortRole.OUTPUT && !waitingForRoom[id]) {
            pump(id);
        }
    }

    /** Null if the chunk is not loaded, no face is selected or there is no inventory. */
    private @Nullable ItemStore store(int id) {
        if (access[id] == NO_ACCESS) {
            return null;
        }
        ItemStores.Cache cache = stores[id];
        if (cache == null) {
            cache = ItemStores.INSTANCE.cache(manager.level(), storePos(id), Direction.from3DDataValue(access[id]));
            stores[id] = cache;
        }
        return cache.get();
    }

    private int pollDelay(int id) {
        return manager.level().isLoaded(storePos(id)) ? POLL : POLL_UNLOADED;
    }

    /**
     * @param whole  insert all {@code most} items or nothing
     * @param commit false to simulate
     * @return number of items inserted
     */
    private int insert(int id, int cargo, int most, boolean whole, boolean commit) {
        if (!isLive(id) || role(id) != PortRole.INPUT) {
            return 0;
        }
        ItemKey key = manager.items().key(cargo);
        ItemStore into = store(id);
        if (key.isEmpty() || into == null) {
            return 0;
        }
        return into.insert(key, most, whole, commit);
    }

    /** Whether the store accepts at least one item. If not, the port checks again later. */
    private boolean ready(int id, int cargo) {
        if (insert(id, cargo, 1, false, false) > 0) {
            return true;
        }
        if (timer[id] == TimerWheel.NONE) {
            later(id, pollDelay(id));
        }
        return false;
    }

    /** Accepts a package if it fits completely. */
    private boolean take(int id, int cargo) {
        return insert(id, cargo, Parcel.count(cargo), true, true) > 0;
    }

    /** Inserts as much as fits. The rest stays on the belt as a smaller package. */
    private int part(int id, int cargo) {
        int taken = insert(id, cargo, Parcel.count(cargo), false, true);
        later(id, pollDelay(id));
        return taken == 0 ? cargo : Parcel.of(Parcel.kind(cargo), Parcel.count(cargo) - taken);
    }

    /**
     * Moves items from the store to the belt until it is full. A package comes from one slot, unless an exact count is
     * set, in which case it is collected from all slots.
     */
    private void pump(int id) {
        waitingForRoom[id] = false;
        if (!isLive(id) || role(id) != PortRole.OUTPUT || !feeding[id]) {
            return;
        }
        if (ItemStores.INSTANCE.busy()) {
            later(id, 1);
            return;
        }
        ItemStore from = store(id);
        if (from != null) {
            long belt = beltPos(id);
            // exact mode looks at all slots at once, so check each item only once
            IntOpenHashSet tried = exact[id] == 1 ? new IntOpenHashSet() : null;
            for (int index = 0; index < from.slots(); index++) {
                ItemKey key = from.at(index);
                if (key.isEmpty()) {
                    continue;
                }
                int kind = wanted(id, key);
                if (kind == ItemPalette.EMPTY) {
                    continue;
                }
                int most = Math.min(take[id], key.maxStackSize());
                if (tried != null) {
                    if (!tried.add(kind)) {
                        continue;
                    }
                    for (int count = from.extract(ItemStore.ANY_SLOT, key, most, false); count == most;
                            count = from.extract(ItemStore.ANY_SLOT, key, most, false)) {
                        if (!feed(id, belt, Parcel.of(kind, count))) {
                            return;
                        }
                        from.extract(ItemStore.ANY_SLOT, key, count, true);
                    }
                    continue;
                }
                // Simulate first. Feeding can rebuild lines and trigger callbacks into this method, so no transaction
                // may be open.
                for (int count = from.extract(index, key, most, false); count > 0; count = from.extract(index, key, most, false)) {
                    if (!feed(id, belt, Parcel.of(kind, count))) {
                        return;
                    }
                    from.extract(index, key, count, true);
                }
            }
        }
        later(id, pollDelay(id));
    }

    /** Returns false and waits for space if the belt is full. */
    private boolean feed(int id, long belt, int cargo) {
        if (graph().feed(belt, cargo)) {
            return true;
        }
        waitingForRoom[id] = true;
        cancelTimer(id);
        graph().whenRoom(belt, () -> pump(id));
        return false;
    }

    @Override
    protected void timer(int id) {
        timer[id] = TimerWheel.NONE;
        nudge(id);
    }

    private void later(int id, int delay) {
        cancelTimer(id);
        timer[id] = manager.schedule(delay, this, id);
    }

    private void cancelTimer(int id) {
        if (timer[id] != TimerWheel.NONE) {
            manager.cancelTimer(timer[id]);
            timer[id] = TimerWheel.NONE;
        }
    }

    @Override
    protected boolean standsAt(ServerLevel level, BlockPos position) {
        return CargoPortBlock.portAt(level.getBlockState(position)) != null;
    }

    @Override
    protected void afterLoad() {
        for (int id = 0; id < ids.high(); id++) {
            if (isLive(id)) {
                linkBelt(id);
            }
        }
    }

    @Override
    protected void saveColumns(CompoundTag tag, int[] rows) {
        tag.putIntArray("gate", saved(gate, rows));
        tag.putIntArray("role", saved(role, rows));
        tag.putIntArray("filter", saved(filter, rows));
        tag.putIntArray("take", saved(take, rows));
        tag.putIntArray("exact", saved(exact, rows));
        tag.putIntArray("access", saved(access, rows));
    }

    @Override
    protected void loadColumns(CompoundTag tag) {
        loaded(tag, "gate", gate);
        loaded(tag, "role", role);
        loaded(tag, "filter", filter);
        loaded(tag, "take", take);
        loaded(tag, "exact", exact);
        loaded(tag, "access", access);
        // sanitize values from edited saves
        for (int row = 0; row < count(); row++) {
            access[row] = Math.clamp(access[row], NO_ACCESS, Direction.values().length - 1);
            timer[row] = TimerWheel.NONE;
            if (!manager.filters().works(filter[row])) {
                filter[row] = NO_FILTER;
            }
            take[row] = Math.clamp(take[row], 1, Parcel.MAX_COUNT);
            exact[row] = exact[row] == 1 ? 1 : 0;
        }
    }
}
