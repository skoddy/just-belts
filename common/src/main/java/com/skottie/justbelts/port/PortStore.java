package com.skottie.justbelts.port;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.conveyor.BeltLinks;
import com.skottie.justbelts.conveyor.WarehouseStore;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.manager.EntryStore;
import com.skottie.justbelts.manager.FilterPalette;
import com.skottie.justbelts.manager.ItemPalette;
import com.skottie.justbelts.manager.StoreKey;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.ItemStore;
import com.skottie.justbelts.platform.ItemStores;
import com.skottie.justbelts.platform.WarehouseContent;
import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.Demand;
import com.skottie.linecore.Supply;
import com.skottie.linecore.TimerWheel;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntLinkedOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntList;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * All cargo ports of a level. A port connects a belt to an inventory or tank through {@link ItemStores}.
 * <p>The belt decides the direction: running into the store makes it an input, coming from the store an output. The
 * port uses one face of the store ({@link #accessAt}), by default the one it is attached to. Each face can only be used
 * by one port. Without a free face it stays idle until the player selects one.
 * <p>Outputs create packages of up to {@link #takeAt} items, or exactly that many ({@link #exactAt}), can wrap
 * them ({@link #wrapsAt}) and can have a filter. Inputs accept everything. The output settings are kept while a port is an input.
 * <p>With {@link OnDemand} an input only takes what warehouses send it, holds it and fills the machine up to an amount.
 * <p>There is no event for changed inventories, so waiting ports poll every {@link #POLL} ticks, or every {@link
 * #POLL_UNLOADED} if the store is in an unloaded chunk.
 */
public final class PortStore extends EntryStore {
    static final int POLL = 8;
    static final int POLL_UNLOADED = 40;
    /** Ticks an item waits at most to become a whole stack before it goes to a warehouse. */
    private static final long COLLECT = 200;
    public static final int NO_FILTER = FilterPalette.NONE;
    /** No face selected, the port is idle. */
    public static final int NO_ACCESS = -1;
    /** Special items that slots may bring into the item list until the level is loaded again, so a client cannot fill it up. */
    private static final int MOST_NAMED = 1000;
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
    /** 1 to send packages as parcels. */
    private int[] wrap = new int[firstCapacity()];
    /** 1 to send items only to warehouses, in whole stacks. */
    private int[] toWarehouse = new int[firstCapacity()];
    /** Since when an output with {@link #toWarehouse} sees less than a stack of an item. Not saved. */
    private @Nullable Map<ItemKey, Long>[] collecting = newMaps(firstCapacity());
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
    /** Null for ports that never had anything to do with it. */
    private @Nullable OnDemand[] onDemand = new OnDemand[firstCapacity()];
    /** Cached lookups for the sides that {@link #onDemand} uses, by 3D data value. Not saved. */
    private ItemStores.@Nullable Cache[][] sides = new ItemStores.Cache[firstCapacity()][];
    /** Ports with {@link #onDemand}. */
    private final IntLinkedOpenHashSet demanding = new IntLinkedOpenHashSet();

    private int named;

    public static final StoreKey<PortStore> KEY = new StoreKey<>("ports", PortStore::new);

    @SuppressWarnings("unchecked")
    private static @Nullable Map<ItemKey, Long>[] newMaps(int size) {
        return new Map[size];
    }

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
        wrap = Arrays.copyOf(wrap, size);
        toWarehouse = Arrays.copyOf(toWarehouse, size);
        collecting = Arrays.copyOf(collecting, size);
        access = Arrays.copyOf(access, size);
        taker = Arrays.copyOf(taker, size);
        feeding = Arrays.copyOf(feeding, size);
        waitingForRoom = Arrays.copyOf(waitingForRoom, size);
        stores = Arrays.copyOf(stores, size);
        onDemand = Arrays.copyOf(onDemand, size);
        sides = Arrays.copyOf(sides, size);
    }

    /** Does nothing if the port already exists. */
    public int add(BlockPos position, Direction facing) {
        int known = idAt(position);
        if (known >= 0) {
            return known;
        }
        int id = put(position, facing);
        relink(id);
        // the belt's end changes when it has a port
        BeltStore.of(manager).showAt(position.asLong());
        return id;
    }

    /** A new entry, not linked yet. */
    private int put(BlockPos position, Direction facing) {
        int id = addEntry(position);
        gate[id] = facing.get2DDataValue();
        role[id] = PortRole.NEUTRAL.ordinal();
        timer[id] = TimerWheel.NONE;
        filter[id] = NO_FILTER;
        take[id] = 1;
        exact[id] = 0;
        wrap[id] = 0;
        toWarehouse[id] = 0;
        collecting[id] = null;
        access[id] = free(id, facing.get3DDataValue()) ? facing.get3DDataValue() : NO_ACCESS;
        taker[id] = null;
        feeding[id] = false;
        waitingForRoom[id] = false;
        stores[id] = null;
        onDemand[id] = null;
        sides[id] = null;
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
        if (gate(id) != facing) {
            turn(id, facing);
        }
        relink(id);
        BeltStore.of(manager).showAt(position.asLong());
    }

    /** To a different store: uses the face the port is attached to, if it is free. Not linked yet. */
    private void turn(int id, Direction facing) {
        unlinkBelt(id);
        role[id] = PortRole.NEUTRAL.ordinal();
        stores[id] = null;
        sides[id] = null;
        gate[id] = facing.get2DDataValue();
        access[id] = free(id, facing.get3DDataValue()) ? facing.get3DDataValue() : NO_ACCESS;
        renew(id);
        manager.setDirty();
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
        supply().setDemands(belt, List.of());
        OnDemand gone = onDemand[id];
        onDemand[id] = null;
        demanding.remove(id);
        super.remove(id);
        if (gone != null) {
            gone.inside.forEach((item, count) -> {
                int most = Math.min(Parcel.MAX_COUNT, manager.items().key(item).maxStackSize());
                for (int left = count; left > 0; left -= most) {
                    BeltStore.of(manager).lost(belt, 0, Parcel.of(item, Math.min(left, most)));
                }
            });
        }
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

    private boolean wants(int id, ItemKey key) {
        return !key.isEmpty() && !WarehouseContent.isIn(key) && (filter[id] == NO_FILTER || manager.filters().passes(filter[id], key));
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

    /** Whether packages leave as parcels. False if there is no port. */
    public boolean wrapsAt(BlockPos position) {
        int id = idAt(position);
        return id >= 0 && wrap[id] == 1;
    }

    /** Only for packages from now on. Returns false if there is no port. */
    public boolean setWrap(BlockPos position, boolean wraps) {
        int id = idAt(position);
        if (id < 0) {
            return false;
        }
        int wanted = wraps ? 1 : 0;
        if (wrap[id] != wanted) {
            wrap[id] = wanted;
            manager.setDirty();
        }
        return true;
    }

    /** Whether items only leave for warehouses. False if there is no port. */
    public boolean sendsToWarehouse(BlockPos position) {
        int id = idAt(position);
        return id >= 0 && toWarehouse[id] == 1;
    }

    /** Returns false if there is no port. */
    public boolean setToWarehouse(BlockPos position, boolean only) {
        int id = idAt(position);
        if (id < 0) {
            return false;
        }
        int wanted = only ? 1 : 0;
        if (toWarehouse[id] != wanted) {
            toWarehouse[id] = wanted;
            collecting[id] = null;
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
        return ItemStores.loaded(level, store) && ItemStores.INSTANCE.present(level, store, face);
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
            if (beside >= 0 && beside != id && (access[beside] == face || role(beside) == PortRole.INPUT && onDemand[beside] != null && onDemand[beside].uses(face))) {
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
        if (!ItemStores.loaded(level, store)) {
            return role(id) != PortRole.NEUTRAL;
        }
        if (store(id) != null) {
            return true;
        }
        // also while it is switched off, because packages for it may still be on the way
        OnDemand orders = onDemand[id];
        return orders != null && byBelt(id) == PortRole.INPUT && Arrays.stream(orders.sides).anyMatch(side -> orders.names(side) && store(id, side) != null);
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
            clearSides(id);
            linkBelt(id);
            renew(id);
            manager.setDirty();
        }
        // the lamps on the belt's block depend on it
        BeltStore.of(manager).showAt(beltPos(id));
    }

    /** No face of the store selected. */
    public boolean unlinked(long position) {
        int id = idAt(position);
        return id >= 0 && access[id] == NO_ACCESS && (onDemand[id] == null || !onDemand[id].active());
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

                @Override
                public long place() {
                    return beltPos(id);
                }

                @Override
                public boolean onlyOrdered() {
                    return onDemand[id] != null && onDemand[id].active();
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

    /** The store at any side, for {@link OnDemand}. */
    private @Nullable ItemStore store(int id, int side) {
        if (sides[id] == null) {
            sides[id] = new ItemStores.Cache[Direction.values().length];
        }
        if (sides[id][side] == null) {
            sides[id][side] = ItemStores.INSTANCE.cache(manager.level(), storePos(id), Direction.from3DDataValue(side));
        }
        return sides[id][side].get();
    }

    private int pollDelay(int id) {
        return ItemStores.loaded(manager.level(), storePos(id)) ? POLL : POLL_UNLOADED;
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
        int moved = into.insert(key, most, whole, commit);
        if (commit && moved > 0) {
            // the belt may not move, but its package is gone or smaller
            manager.setDirty();
        }
        return moved;
    }

    /** Whether the store accepts at least one item. If not, the port checks again later. */
    private boolean ready(int id, int cargo) {
        if (goesInside(id, cargo)) {
            return true;
        }
        if (waitsFirst(id, cargo)) {
            return false;
        }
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
        if (goesInside(id, cargo)) {
            takeInside(id, cargo);
            return true;
        }
        if (waitsFirst(id, cargo)) {
            return false;
        }
        return insert(id, cargo, Parcel.count(cargo), true, true) > 0;
    }

    /** Inserts as much as fits. The rest stays on the belt as a smaller package. */
    private int part(int id, int cargo) {
        if (goesInside(id, cargo) || waitsFirst(id, cargo)) {
            return cargo;
        }
        int taken = insert(id, cargo, Parcel.count(cargo), false, true);
        later(id, pollDelay(id));
        return taken == 0 ? cargo : Parcel.withCount(cargo, Parcel.count(cargo) - taken);
    }

    // ---- on demand ---------------------------------------------------------------------------------------------------

    private OnDemand demanding(int id) {
        if (onDemand[id] == null) {
            onDemand[id] = new OnDemand();
            demanding.add(id);
        }
        return onDemand[id];
    }

    private Supply supply() {
        return WarehouseStore.of(manager).supply();
    }

    /** What was meant for this port always, and at first what stands in the way of it. */
    private boolean goesInside(int id, int cargo) {
        if (!isLive(id) || manager.items().key(cargo).isEmpty()) {
            return false;
        }
        OnDemand orders = onDemand[id];
        return manager.items().place(cargo) == beltPos(id)
                || orders != null && orders.active() && orders.takesLeftover() && manager.items().key(cargo).tank() == null;
    }

    private void takeInside(int id, int cargo) {
        OnDemand orders = demanding(id);
        if (manager.items().place(cargo) == beltPos(id)) {
            supply().arrived(cargo);
        } else {
            orders.leftover();
        }
        orders.put(manager.items().plain(cargo), Parcel.count(cargo));
        manager.setDirty();
    }

    /** Whether the same item already waits inside, or this port only takes what it ordered. */
    private boolean waitsFirst(int id, int cargo) {
        OnDemand orders = isLive(id) ? onDemand[id] : null;
        return orders != null && manager.items().key(cargo).tank() == null
                && (orders.active() || orders.inside.containsKey(manager.items().plain(cargo)));
    }

    /** Call this after every change of what is ordered. */
    private void renew(int id) {
        OnDemand orders = onDemand[id];
        if (orders != null) {
            orders.renew(beltPos(id), role(id) == PortRole.INPUT);
            supply().setDemands(beltPos(id), List.copyOf(orders.demands()));
        }
    }

    /** Fills the machines, and every {@link Demand#POLL} ticks looks into them, after the warehouses counted what is on the way. */
    @Override
    protected void tick(ServerLevel level) {
        long now = graph().tickCount();
        boolean look = Math.floorMod(now, Demand.POLL) == 1;
        for (int id : demanding.toIntArray()) {
            OnDemand orders = onDemand[id];
            if (orders == null || !look && !orders.fresh) {
                continue;
            }
            if (!ItemStores.loaded(level, storePos(id))) {
                orders.away();
            } else if (!ItemStores.INSTANCE.busy()) {
                orders.fresh = false;
                if (orders.active()) {
                    orders.work(side -> store(id, side), (side, other) -> sameSlots(id, side, other), manager.items()::key, look, now);
                } else if (!orders.inside.isEmpty()) {
                    orders.empty(side -> store(id, side), manager.items()::key, access[id]);
                    // usual packages of an item wait until the last of it is gone
                    nudge(id);
                }
            }
        }
    }

    public boolean orders(BlockPos position) {
        int id = idAt(position);
        return id >= 0 && onDemand[id] != null && onDemand[id].on;
    }

    /** The orders of a port for its screen, null if there are none. */
    @Nullable OnDemand ordersAt(BlockPos position) {
        int id = idAt(position);
        return id < 0 ? null : onDemand[id];
    }

    /** Returns false if there is no port. */
    public boolean setOnDemand(BlockPos position, boolean on) {
        int id = idAt(position);
        if (id >= 0 && orders(position) != on) {
            change(id, orders -> {
                orders.on = on;
                clearSides(id);
            });
        }
        return id >= 0;
    }

    /** Whether the orders of this port go before those of others. Returns false if there is no port. */
    public boolean setOrdersFirst(BlockPos position, boolean first) {
        int id = idAt(position);
        if (id >= 0 && demanding(id).first != first) {
            change(id, orders -> orders.first = first);
        }
        return id >= 0;
    }

    /** Moves slots away from sides that another port took while this one did not use them. */
    private void clearSides(int id) {
        OnDemand orders = onDemand[id];
        for (int slot = 0; orders != null && orders.on && role(id) == PortRole.INPUT && slot < OnDemand.SLOTS; slot++) {
            if (orders.items[slot] != ItemPalette.EMPTY && !free(id, orders.sides[slot])) {
                orders.sides[slot] = suggestedSide(id, manager.items().key(orders.items[slot]));
                orders.forgetUse(orders.items[slot]);
                manager.setDirty();
            }
        }
    }

    private void change(int id, Consumer<OnDemand> change) {
        OnDemand orders = demanding(id);
        boolean before = orders.active();
        change.accept(orders);
        if (orders.active() != before) {
            orders.restart();
            graph().takersChanged();
        }
        renew(id);
        // the sides it uses may connect it
        relink(id);
        manager.setDirty();
    }

    /**
     * Sets what a slot orders, at the side that takes it. The amount becomes a stack. {@link ItemKey#EMPTY} clears the slot. Returns false for
     * what no warehouse can hold and for invalid slots, so callers can pass on client input directly.
     */
    public boolean setOrder(BlockPos position, int slot, ItemKey key) {
        int id = idAt(position);
        if (id < 0 || slot < 0 || slot >= OnDemand.SLOTS || key.tank() != null || WarehouseContent.isIn(key)) {
            return false;
        }
        if (!key.patch().isEmpty() && manager.items().known(key) == ItemPalette.EMPTY && ++named > MOST_NAMED) {
            return false;
        }
        int item = key.isEmpty() ? ItemPalette.EMPTY : manager.items().idOf(key);
        if (demanding(id).items[slot] != item) {
            int side = key.isEmpty() ? 0 : suggestedSide(id, key);
            change(id, orders -> {
                orders.items[slot] = item;
                orders.amounts[slot] = key.isEmpty() ? 0 : key.maxStackSize();
                orders.sides[slot] = side;
            });
        }
        return true;
    }

    /** The first of these sides that takes the item: the port's own, the top, the others, the bottom. Otherwise the first that is free. */
    private int suggestedSide(int id, ItemKey key) {
        int own = access[id] == NO_ACCESS ? gate(id).get3DDataValue() : access[id];
        List<Integer> tried = new ArrayList<>(List.of(own, Direction.UP.get3DDataValue()));
        Direction.Plane.HORIZONTAL.forEach(side -> tried.add(side.get3DDataValue()));
        tried.add(Direction.DOWN.get3DDataValue());
        tried.removeIf(side -> !free(id, side));
        if (!ItemStores.INSTANCE.busy() && ItemStores.loaded(manager.level(), storePos(id))) {
            for (int side : tried) {
                ItemStore store = store(id, side);
                if (store != null && (store.accepts(key) || Containers.takes(manager.level(), storePos(id), side, key))) {
                    return side;
                }
            }
        }
        return tried.isEmpty() ? own : tried.getFirst();
    }

    /** Whether both sides of the store lead to the same slots. */
    private boolean sameSlots(int id, int side, int other) {
        ItemStore store = store(id, side);
        return side == other || store != null && store.equals(store(id, other)) || Containers.sameSlots(manager.level(), storePos(id), side, other);
    }

    /** Returns false for an invalid amount or an empty slot, so callers can pass on client input directly. */
    public boolean setOrderAmount(BlockPos position, int slot, int amount) {
        int id = idAt(position);
        OnDemand orders = id < 0 ? null : onDemand[id];
        if (orders == null || slot < 0 || slot >= OnDemand.SLOTS || orders.items[slot] == ItemPalette.EMPTY || amount < 1
                || amount > OnDemand.MOST * manager.items().key(orders.items[slot]).maxStackSize()) {
            return false;
        }
        if (orders.amounts[slot] != amount) {
            change(id, changed -> changed.amounts[slot] = amount);
        }
        return true;
    }

    /** Returns false if the side has no inventory or another port uses it, so callers can pass on client input directly. */
    public boolean setOrderSide(BlockPos position, int slot, int side) {
        int id = idAt(position);
        OnDemand orders = id < 0 ? null : onDemand[id];
        if (orders == null || slot < 0 || slot >= OnDemand.SLOTS || orders.items[slot] == ItemPalette.EMPTY || side < 0
                || side >= Direction.values().length || !opens(id, Direction.from3DDataValue(side)) || !free(id, side)) {
            return false;
        }
        if (orders.sides[slot] != side) {
            change(id, changed -> {
                changed.sides[slot] = side;
                changed.forgetUse(changed.items[slot]);
            });
        }
        return true;
    }

    /** Sides of the store that other ports use, as a bit set of 3D data values. */
    public int takenFaces(BlockPos position) {
        int id = idAt(position);
        int taken = 0;
        for (int side = 0; id >= 0 && side < Direction.values().length; side++) {
            taken |= free(id, side) ? 0 : 1 << side;
        }
        return taken;
    }

    /**
     * Moves items from the store to the belt until it is full. A package comes from one slot, unless an exact count is
     * set or it goes to a warehouse, in which case it is collected from all slots.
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
            // these two look at all slots at once, so check each item only once
            Set<ItemKey> tried = new HashSet<>();
            for (int index = 0; index < from.slots(); index++) {
                ItemKey key = from.at(index);
                boolean stored = toWarehouse[id] == 1 && key.tank() == null;
                if (!wants(id, key) || (stored || exact[id] == 1) && !tried.add(key)) {
                    continue;
                }
                if (stored ? !sendToWarehouse(id, from, key) : !send(id, from, exact[id] == 1 ? ItemStore.ANY_SLOT : index, key)) {
                    return;
                }
            }
            if (collecting[id] != null) {
                collecting[id].keySet().retainAll(tried);
            }
        }
        later(id, pollDelay(id));
    }

    /** Sends packages until the slot is empty. Returns false if the port has to wait for its belt. */
    private boolean send(int id, ItemStore from, int slot, ItemKey key) {
        long belt = beltPos(id);
        int most = Math.min(take[id], key.maxStackSize());
        int least = exact[id] == 1 ? most : 1;
        while (from.extract(slot, key, most, false) >= least) {
            if (!graph().hasRoom(belt)) {
                waitForRoom(id);
                return false;
            }
            // another port at this store may just have gone first
            if (from.extract(slot, key, most, false) < least) {
                return true;
            }
            int count = from.extract(slot, key, most, true);
            if (count == 0) {
                return true;
            }
            // only now, because the item list keeps every id until the level loads again
            int cargo = Parcel.of(manager.items().idOf(key), count);
            if (!graph().feed(belt, wrap[id] == 1 ? Parcel.wrapped(cargo) : cargo)) {
                // the store has changed the belts
                BeltStore.of(manager).lost(belt, 0, cargo);
            }
            if (!feeding[id]) {
                return false;
            }
        }
        return true;
    }

    private void waitForRoom(int id) {
        waitingForRoom[id] = true;
        cancelTimer(id);
        graph().whenRoom(beltPos(id), () -> pump(id));
    }

    /**
     * Sends whole stacks of an item to warehouses that have room for them, and less once it waited for {@link #COLLECT} ticks. Returns false
     * if the port has to wait for its belt.
     */
    private boolean sendToWarehouse(int id, ItemStore from, ItemKey key) {
        long belt = beltPos(id);
        int most = Math.min(Parcel.MAX_COUNT, key.maxStackSize());
        if (collecting[id] == null) {
            collecting[id] = new HashMap<>();
        }
        Map<ItemKey, Long> since = collecting[id];
        long now = graph().tickCount();
        for (int there = from.extract(ItemStore.ANY_SLOT, key, most, false); there > 0; there = from.extract(ItemStore.ANY_SLOT, key, most, false)) {
            if (now - since.computeIfAbsent(key, first -> now) < COLLECT && there < most) {
                return true;
            }
            if (!graph().hasRoom(belt)) {
                waitForRoom(id);
                return false;
            }
            int item = manager.items().idOf(key);
            long place = supply().warehouseFor(belt, item, there);
            if (place == BeltGraph.NOWHERE) {
                return true;
            }
            int count = from.extract(ItemStore.ANY_SLOT, key, there, true);
            since.remove(key);
            if (count == 0) {
                return true;
            }
            int cargo = Parcel.of(manager.items().sendTo(item, place), count);
            if (!supply().send(belt, wrap[id] == 1 ? Parcel.wrapped(cargo) : cargo)) {
                // the store has changed the belts
                BeltStore.of(manager).lost(belt, 0, Parcel.withKind(cargo, item));
            }
            manager.setDirty();
            if (!feeding[id]) {
                return false;
            }
        }
        return true;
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
    protected boolean owns(BlockState state) {
        return CargoPortBlock.portAt(state) != null;
    }

    @Override
    protected void adopt(Map<BlockPos, BlockState> blocks) {
        blocks.forEach((position, state) -> {
            Direction facing = CargoPortBlock.portAt(state);
            if (facing != null) {
                int id = idAt(position);
                if (id < 0) {
                    put(position, facing);
                } else if (gate(id) != facing) {
                    turn(id, facing);
                }
            }
        });
    }

    /** Links ports that were just added, and those whose store was not there when they were. */
    @Override
    protected void chunkBack(ServerLevel level, long chunk) {
        for (int id = 0; id < ids.high(); id++) {
            if (isLive(id) && role(id) == PortRole.NEUTRAL && (ChunkPos.pack(pos(id)) == chunk || ChunkPos.pack(storePos(id)) == chunk)) {
                relink(id);
            }
        }
    }

    @Override
    protected void afterLoad() {
        for (int id = 0; id < ids.high(); id++) {
            if (isLive(id)) {
                renew(id);
            }
        }
        // the outputs send at once, so all orders have to be known before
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
        tag.putIntArray("wrap", saved(wrap, rows));
        tag.putIntArray("to_warehouse", saved(toWarehouse, rows));
        tag.putIntArray("access", saved(access, rows));
        saveOrders(tag, rows);
    }

    @Override
    protected void loadColumns(CompoundTag tag) {
        loaded(tag, "gate", gate);
        loaded(tag, "role", role);
        loaded(tag, "filter", filter);
        loaded(tag, "take", take);
        loaded(tag, "exact", exact);
        loaded(tag, "wrap", wrap);
        loaded(tag, "to_warehouse", toWarehouse);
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
            wrap[row] = wrap[row] == 1 ? 1 : 0;
            toWarehouse[row] = toWarehouse[row] == 1 ? 1 : 0;
        }
        loadOrders(tag);
    }

    /** Rows of the ports with {@link #onDemand}, four slots for each, and how many kinds wait inside. Then what waits, of all ports. */
    private void saveOrders(CompoundTag tag, int[] rows) {
        IntList ports = new IntArrayList();
        IntList switches = new IntArrayList();
        IntList items = new IntArrayList();
        IntList amounts = new IntArrayList();
        IntList sides = new IntArrayList();
        IntList kinds = new IntArrayList();
        IntList inside = new IntArrayList();
        IntList counts = new IntArrayList();
        for (int row = 0; row < rows.length; row++) {
            OnDemand orders = onDemand[rows[row]];
            if (orders == null || orders.blank()) {
                continue;
            }
            ports.add(row);
            switches.add((orders.on ? 1 : 0) | (orders.first ? 2 : 0) | orders.leftovers << 2);
            items.addElements(items.size(), orders.items);
            amounts.addElements(amounts.size(), orders.amounts);
            sides.addElements(sides.size(), orders.sides);
            kinds.add(orders.inside.size());
            orders.inside.forEach((item, count) -> {
                inside.add((int) item);
                counts.add((int) count);
            });
        }
        tag.putIntArray("orders", ports.toIntArray());
        tag.putIntArray("order_switches", switches.toIntArray());
        tag.putIntArray("order_items", items.toIntArray());
        tag.putIntArray("order_amounts", amounts.toIntArray());
        tag.putIntArray("order_sides", sides.toIntArray());
        tag.putIntArray("order_kinds", kinds.toIntArray());
        tag.putIntArray("inside_items", inside.toIntArray());
        tag.putIntArray("inside_counts", counts.toIntArray());
    }

    private void loadOrders(CompoundTag tag) {
        int[] ports = column(tag, "orders");
        int[] switches = column(tag, "order_switches");
        int[] items = column(tag, "order_items");
        int[] amounts = column(tag, "order_amounts");
        int[] sides = column(tag, "order_sides");
        int[] kinds = column(tag, "order_kinds");
        int[] inside = column(tag, "inside_items");
        int[] counts = column(tag, "inside_counts");
        manager.items().use(items);
        manager.items().use(inside);
        int next = 0;
        for (int row = 0; row < ports.length; row++) {
            OnDemand orders = demanding(ports[row]);
            orders.on = (switches[row] & 1) != 0;
            orders.first = (switches[row] & 2) != 0;
            orders.leftovers = switches[row] >> 2;
            for (int slot = 0; slot < OnDemand.SLOTS; slot++) {
                int from = row * OnDemand.SLOTS + slot;
                ItemKey key = manager.items().key(items[from]);
                // an item that no longer exists is empty
                orders.items[slot] = key.isEmpty() ? ItemPalette.EMPTY : manager.items().plain(items[from]);
                orders.amounts[slot] = key.isEmpty() ? 0 : Math.clamp(amounts[from], 1, OnDemand.MOST * key.maxStackSize());
                orders.sides[slot] = Math.clamp(sides[from], 0, Direction.values().length - 1);
            }
            for (int left = kinds[row]; left > 0; left--, next++) {
                if (!manager.items().key(inside[next]).isEmpty() && counts[next] > 0) {
                    orders.inside.merge(manager.items().plain(inside[next]), counts[next], Integer::sum);
                }
            }
        }
    }

    private static int[] column(CompoundTag tag, String name) {
        return tag.getIntArray(name).orElse(new int[0]);
    }
}
