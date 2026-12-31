package com.skottie.justbelts.conveyor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.manager.EntryStore;
import com.skottie.justbelts.manager.StoreKey;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.JunctionRule;
import com.skottie.linecore.Supply;
import com.skottie.linecore.Ways;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongCollection;
import it.unimi.dsi.fastutil.longs.LongSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * All belts, junctions, cargo voids and warehouses, sensors and lifts of a level, with the {@link BeltGraph} that moves the cargo. Neighbors are looked up
 * here and not in the world, so belts work across unloaded chunks. Cargo ids come from the {@link
 * com.skottie.justbelts.manager.ItemPalette}.
 */
public final class BeltStore extends EntryStore {
    /** Ends not computed yet. */
    private static final byte UNKNOWN = -1;
    /** See {@link BeltLinks#pack}. */
    private int[] belts = new int[firstCapacity()];
    /** See {@link BeltEnds#pack}. Not in the block state, but changes still trigger neighbor updates. */
    private byte[] ends = new byte[firstCapacity()];
    private final BeltGraph graph = new BeltGraph(this::lost, BeltStore::region);
    private final BeltSync sync;
    /** Cargo junctions, see {@link JunctionLinks}. Filters and buffers are in the graph. */
    private final Long2IntOpenHashMap junctions = new Long2IntOpenHashMap();
    /** Splitters and mergers of an old save until the level is known, with the sides that were connected the wrong way. */
    private final Map<Long, Set<Direction>> takenOver = new TreeMap<>();
    /** From the save until the first tick, see {@link Ways#remember}. */
    private final List<Ways.Output> closed = new ArrayList<>();
    /** Belts that keep their shape during the current change. */
    private final LongOpenHashSet keeps = new LongOpenHashSet();
    /** What players built since the last tick. */
    private final List<Built> built = new ArrayList<>();
    /** Junctions whose sides or rule changed since the last tick. */
    private final LongOpenHashSet changedJunctions = new LongOpenHashSet();
    /** See {@link LiftLinks#pack}. */
    private final Long2IntOpenHashMap lifts = new Long2IntOpenHashMap();
    private final LongOpenHashSet voids = new LongOpenHashSet();
    /** Those that a signal stops. */
    private final LongOpenHashSet stoppedVoids = new LongOpenHashSet();
    private final LongOpenHashSet warehouses = new LongOpenHashSet();
    /** Belts that lead away from a cargo warehouse, with its position. */
    private final Long2LongOpenHashMap exits = new Long2LongOpenHashMap();
    /** Belts with a sensor. */
    private final Long2ObjectOpenHashMap<CargoSensor> sensors = new Long2ObjectOpenHashMap<>();
    /** Entries from {@link #adopt} that are not linked yet. */
    private final LongArrayList adopted = new LongArrayList();
    /** Bottom blocks of lifts waiting to start, stop or turn. They switch when a tray is at the gate. */
    private final LongOpenHashSet changing = new LongOpenHashSet();
    private final BeltLinks.Lookup lookup = new BeltLinks.Lookup() {
        @Override
        public int beltAt(long position) {
            int id = idAt(position);
            return id < 0 ? BeltLinks.NONE : belts[id];
        }

        @Override
        public int junctionAt(long position) {
            return junctions.get(position);
        }

        @Override
        public boolean voidAt(long position) {
            return voids.contains(position);
        }

        @Override
        public boolean warehouseAt(long position) {
            return warehouses.contains(position);
        }

        @Override
        public int liftAt(long position) {
            return lifts.get(position);
        }

        @Override
        public long otherLiftEnd(long position) {
            long bottom = bottomOf(position);
            return bottom == position ? topOf(position) : bottom;
        }

        @Override
        public boolean portAt(long position, Direction store) {
            int id = PortStore.of(manager).idAt(position);
            return id >= 0 && PortStore.of(manager).gate(id) == store.getOpposite();
        }
    };
    public static final StoreKey<BeltStore> KEY = new StoreKey<>("belts", BeltStore::new);

    public static BeltStore of(BeltManager manager) {
        return manager.store(KEY);
    }

    public static BeltStore in(ServerLevel level) {
        return of(BeltManager.get(level));
    }

    public BeltStore(BeltManager manager) {
        super(manager);
        sync = new BeltSync(manager);
        lifts.defaultReturnValue(BeltLinks.NONE);
        junctions.defaultReturnValue(BeltLinks.NONE);
        exits.defaultReturnValue(BeltGraph.NOWHERE);
        // filters ignore the stack size
        graph.setKindMask(Parcel.KIND_MASK);
        // resolved per package, the filters are not loaded yet at this point
        graph.setCargoMatcher((filter, cargo) -> manager.filters().passes(filter, cargo));
        graph.setSideKey(BeltStore::sideKey);
        graph.setLanes((junction, side) -> BlockPos.getX(junction) == BlockPos.getX(side) ? 1 : 0);
    }

    /**
     * Sides of a junction are identified by the block beside it. Ramps climbing into it or falling away from it are one
     * block lower.
     */
    private static long sideKey(long junction, long cell) {
        // NOWHERE is no position, its y reads as 0
        boolean lower = cell != BeltGraph.NOWHERE && BlockPos.getY(cell) < BlockPos.getY(junction);
        return lower ? BlockPos.offset(cell, Direction.UP) : cell;
    }

    public BeltGraph graph() {
        return graph;
    }

    BeltSync sync() {
        return sync;
    }

    /** Lines are split at 64x64 regions to keep the segments sent to players small. */
    private static long region(long position) {
        return (long) (BlockPos.getX(position) >> 6) << 32 | BlockPos.getZ(position) >> 6 & 0xFFFFFFFFL;
    }

    /** {@link BeltLinks#NONE} if there is no belt. */
    public int beltAt(long pos) {
        return lookup.beltAt(pos);
    }

    @Override
    protected void grow(int size) {
        belts = Arrays.copyOf(belts, size);
        ends = Arrays.copyOf(ends, size);
    }

    /** Called when a belt block was placed or changed. */
    void placed(BlockPos pos, int belt) {
        boolean known = idAt(pos) >= 0;
        if (!known) {
            removedVoid(pos);
            WarehouseStore.of(manager).removeAt(pos);
        }
        int id = addEntry(pos);
        if (!known) {
            ends[id] = (byte) BeltEnds.PLAIN.pack();
        }
        if (!known || belts[id] != belt) {
            belts[id] = belt;
            junctionChanged(pos.asLong());
        } else {
            // placing the same belt again (structures, /setblock) resets the block state, so show it again
            show(id);
        }
    }

    @Override
    public void remove(int id) {
        long position = pos[id];
        removedSensor(BlockPos.of(position));
        graph.removeBelt(position);
        super.remove(id);
        junctionChanged(position);
    }

    /** Relinks everything next to {@code position}. */
    private void junctionChanged(long position) {
        refreshAround(position);
        PortStore.of(manager).beltChanged(position);
    }

    /** A state that is not the one shown was set by a player, a structure or a command. Its joins count for both blocks. */
    void placedCargoJunction(BlockPos pos, BlockState state) {
        long position = pos.asLong();
        if (junctions.containsKey(position) && CargoJunctionBlock.shown(state, lookup, position) == state) {
            return;
        }
        takeBelt(position);
        // a command or structure sets the new block before the old one goes, or never says that it is gone
        removedVoid(pos);
        WarehouseStore.of(manager).removeAt(pos);
        int junction = CargoJunctionBlock.packed(state);
        // the sides are worked out below, until then nothing may link to them
        int free = junction;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            free = JunctionLinks.withSide(free, side, JunctionLinks.FREE);
        }
        junctions.put(position, free);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            JunctionLinks.setJoin(lookup, position, side, JunctionLinks.set(junction, side), this::joined);
        }
        graph.addJunction(position);
        manager.setDirty();
        changedKeepingShapes(position);
        // also if all sides stay free
        linkGraph(position);
        showSides(position);
    }

    /** Takes out the belt a new block stands on, its packages go into that block. */
    private void takeBelt(long position) {
        int belt = idAt(position);
        if (belt >= 0) {
            removedSensor(BlockPos.of(position));
            graph.removeBelt(position);
            super.remove(belt);
        }
    }

    /** @param stopped whether there is a redstone signal */
    void placedSensor(BlockPos pos, boolean stopped) {
        long position = pos.asLong();
        if (sensors.containsKey(position)) {
            stopSensor(pos, stopped);
            return;
        }
        CargoSensor sensor = new CargoSensor(stopped);
        sensors.put(position, sensor);
        graph.addTaker(position, sensor);
        manager.setDirty();
    }

    void stopSensor(BlockPos pos, boolean stopped) {
        long position = pos.asLong();
        CargoSensor sensor = sensors.get(position);
        if (sensor == null || sensor.stopped() == stopped) {
            return;
        }
        sensor.stop(stopped);
        if (!stopped) {
            graph.wake(position);
        }
        showAt(position);
        manager.setDirty();
    }

    void removedSensor(BlockPos pos) {
        long position = pos.asLong();
        CargoSensor sensor = sensors.remove(position);
        if (sensor != null) {
            graph.removeTaker(position, sensor);
            manager.setDirty();
            tellComparators(position);
        }
    }

    /** What a comparator reads, 0 without a sensor. */
    public int sensorReading(BlockPos pos) {
        CargoSensor sensor = sensors.get(pos.asLong());
        return sensor == null ? 0 : sensor.reading();
    }

    /** Not if that would load a chunk: the belt's own, or the one of a comparator behind a solid block. */
    private void tellComparators(long position) {
        ServerLevel level = manager.level();
        BlockPos pos = BlockPos.of(position);
        if (!level.isLoaded(pos)) {
            return;
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos beside = pos.relative(side);
            if (!level.isLoaded(beside.relative(side)) && level.isLoaded(beside) && level.getBlockState(beside).isRedstoneConductor(level, beside)) {
                return;
            }
        }
        level.updateNeighbourForOutputSignal(pos, level.getBlockState(pos).getBlock());
    }

    private void readSensors() {
        LongArrayList changed = new LongArrayList(0);
        for (Long2ObjectMap.Entry<CargoSensor> sensor : sensors.long2ObjectEntrySet()) {
            if (sensor.getValue().see(graph.atTaker(sensor.getLongKey()), manager.items())) {
                changed.add(sensor.getLongKey());
            }
        }
        if (!changed.isEmpty()) {
            manager.setDirty();
            changed.forEach(this::tellComparators);
        }
    }

    void removedCargoJunction(BlockPos pos) {
        long position = pos.asLong();
        if (junctions.remove(position) == BeltLinks.NONE) {
            return;
        }
        graph.removeJunction(position);
        manager.setDirty();
        changedKeepingShapes(position);
    }

    void placedVoid(BlockPos pos, boolean stopped) {
        long position = pos.asLong();
        takeBelt(position);
        removedCargoJunction(pos);
        WarehouseStore.of(manager).removeAt(pos);
        if (stopped ? stoppedVoids.add(position) : stoppedVoids.remove(position)) {
            manager.setDirty();
        }
        if (voids.add(position)) {
            addVoid(position);
            manager.setDirty();
            junctionChanged(position);
        } else {
            showTaker(position);
        }
    }

    /** A junction without outputs. While it is stopped, packages stay inside and the others wait. */
    private void addVoid(long position) {
        graph.addJunction(position);
        graph.setRoom(position, 1);
        graph.addJunctionTaker(position, position, cargo -> {
            if (stoppedVoids.contains(position)) {
                return false;
            }
            manager.setDirty();
            return true;
        });
    }

    void removedVoid(BlockPos pos) {
        long position = pos.asLong();
        if (voids.remove(position)) {
            stoppedVoids.remove(position);
            graph.removeJunctionTaker(position, position);
            graph.removeJunction(position);
            manager.setDirty();
            refreshAround(position);
        }
    }

    /** Call this for a block that the {@link WarehouseStore} knows already. */
    void placedWarehouse(BlockPos pos) {
        long position = pos.asLong();
        takeBelt(position);
        removedCargoJunction(pos);
        removedVoid(pos);
        if (warehouses.add(position)) {
            addWarehouse(position);
            junctionChanged(position);
        }
    }

    /** One that is not in the save. It is linked when its chunk is back. */
    void adoptWarehouse(BlockPos pos) {
        if (warehouses.add(pos.asLong())) {
            addWarehouse(pos.asLong());
            adopted.add(pos.asLong());
        }
    }

    /** A junction without outputs, like the cargo void. What it gives comes from the {@link #exits}. */
    private void addWarehouse(long position) {
        graph.addJunction(position);
        graph.setRoom(position, 1);
        graph.addJunctionTaker(position, position, WarehouseStore.of(manager).taker(position));
    }

    void removedWarehouse(BlockPos pos) {
        long position = pos.asLong();
        if (warehouses.remove(position)) {
            graph.removeJunctionTaker(position, position);
            graph.removeJunction(position);
            refreshAround(position);
        }
    }

    /** Whether the belt here starts at a cargo warehouse. Only what is ordered leaves there. */
    private void refreshExit(long position) {
        int belt = beltAt(position);
        long from = belt == BeltLinks.NONE ? BeltGraph.NOWHERE : BeltLinks.from(position, belt);
        long now = warehouses.contains(from) ? from : BeltGraph.NOWHERE;
        long before = exits.get(position);
        if (now == before) {
            return;
        }
        if (now == BeltGraph.NOWHERE) {
            exits.remove(position);
            graph.removeFeedPoint(position);
        } else {
            exits.put(position, now);
            if (before == BeltGraph.NOWHERE) {
                graph.addEdgeFeedPoint(position, 0);
            }
        }
        for (long warehouse : new long[] {before, now}) {
            if (warehouse != BeltGraph.NOWHERE) {
                WarehouseStore.of(manager).exitsChanged(warehouse, exits.long2LongEntrySet().stream()
                        .filter(exit -> exit.getLongValue() == warehouse).mapToLong(Long2LongMap.Entry::getLongKey).toArray());
            }
        }
    }

    /** A cargo junction never bends the belts beside it, so all of them fit again when it is set again. */
    private void changedKeepingShapes(long position) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            keeps.add(BlockPos.offset(position, side));
        }
        junctionChanged(position);
        keeps.clear();
    }

    private void joined(long position, int junction) {
        junctions.put(position, junction);
    }

    /** See {@link JunctionLinks#fitting}. */
    int fitting(BlockPos pos, Direction side) {
        return JunctionLinks.fitting(lookup, pos.asLong(), side);
    }

    /**
     * Something a player built. The blocks may only reach this store after the item is done, so it waits for the next tick.
     * @param at       all blocks of it, one is enough for a lift
     * @param junction null if it is no junction
     */
    private record Built(long[] at, @Nullable NewJunction junction) {
    }

    private record NewJunction(Direction behind, Direction ahead, boolean onBelt) {
    }

    /** Call this after a player built belts, a lift, a cargo void or a cargo warehouse, not for a change of tier. */
    public void built(BlockPos... at) {
        built.add(new Built(Arrays.stream(at).mapToLong(BlockPos::asLong).toArray(), null));
    }

    void builtJunction(BlockPos at, Direction behind, Direction ahead, boolean onBelt) {
        built.add(new Built(new long[] {at.asLong()}, new NewJunction(behind, ahead, onBelt)));
    }

    /** Joins may turn to open a way through what was built. */
    private void joinBuilt(Built what) {
        Set<Long> at = new HashSet<>();
        Set<Long> near = new TreeSet<>();
        for (long position : what.at()) {
            if (lifts.containsKey(position)) {
                at.add(bottomOf(position));
                at.add(topOf(position));
            } else if (idAt(position) >= 0 || junctions.containsKey(position) || BeltLinks.takesAll(lookup, position)) {
                at.add(position);
            }
        }
        at.forEach(position -> near.addAll(junctionsNear(position)));
        apply(JunctionLinks.built(lookup, near, at));
        long position = what.at()[0];
        if (what.junction() != null && junctions.containsKey(position) && startsAsCrossing(position, what.junction())) {
            junctions.put(position, JunctionLinks.withRule(junctions.get(position), JunctionRule.CROSSING));
            refreshAround(position);
        }
    }

    /** Where two lines meet straight on, or on a belt in a row of parallel ones that are already crossed beside it. */
    private boolean startsAsCrossing(long position, NewJunction placed) {
        if (placed.behind() != placed.ahead().getOpposite()) {
            return false;
        }
        int junction = junctions.get(position);
        boolean meet = true;
        for (Direction side : new Direction[] {Direction.NORTH, Direction.EAST}) {
            int one = JunctionLinks.side(junction, side);
            int other = JunctionLinks.side(junction, side.getOpposite());
            meet &= one != JunctionLinks.FREE && other != JunctionLinks.FREE && one != other;
        }
        return meet || placed.onBelt() && (crossingAt(BlockPos.offset(position, placed.ahead().getClockWise()))
                || crossingAt(BlockPos.offset(position, placed.ahead().getCounterClockWise())));
    }

    private boolean crossingAt(long position) {
        int junction = junctions.get(position);
        return junction != BeltLinks.NONE && JunctionLinks.rule(junction) == JunctionRule.CROSSING;
    }

    /** False if there is no cargo junction. */
    public boolean setRule(BlockPos pos, JunctionRule rule) {
        long junction = pos.asLong();
        if (!junctions.containsKey(junction)) {
            return false;
        }
        changeSetting(junction, JunctionLinks.withRule(junctions.get(junction), rule));
        return true;
    }

    /** This side goes first among the inputs or among the outputs with {@link JunctionRule#PRIORITY}. False if it is not in use. */
    public boolean setFirst(BlockPos pos, Direction side) {
        long junction = pos.asLong();
        if (!junctions.containsKey(junction) || JunctionLinks.side(junctions.get(junction), side) == JunctionLinks.FREE) {
            return false;
        }
        boolean input = JunctionLinks.side(junctions.get(junction), side) == JunctionLinks.IN;
        changeSetting(junction, JunctionLinks.withFirst(junctions.get(junction), input, side));
        return true;
    }

    private void changeSetting(long position, int junction) {
        junctions.put(position, junction);
        manager.setDirty();
        refreshAround(position);
        // also if all sides stay as they are
        linkGraph(position);
        showSides(position);
    }

    /**
     * Sets what this side does with the junction there, directly or through a lift.
     * @param way as in {@link JunctionLinks}
     * @return false if no junction is there, between two crossings, and for two junctions at a lift that should be apart
     */
    public boolean setJoin(BlockPos pos, Direction side, int way) {
        long junction = pos.asLong();
        long other = junctions.containsKey(junction) ? JunctionLinks.joinedTo(lookup, junction, side) : BeltGraph.NOWHERE;
        if (other == BeltGraph.NOWHERE || crossingAt(junction) && crossingAt(other)
                || way == JunctionLinks.FREE && other != BlockPos.offset(junction, side)) {
            return false;
        }
        JunctionLinks.setJoin(lookup, junction, side, way, this::joined);
        manager.setDirty();
        refreshAround(junction);
        return true;
    }

    /** Same for the whole straight row of touching junctions along this side, so packages run through all of it. */
    public boolean setJoinRow(BlockPos pos, Direction side, int way) {
        if (!setJoin(pos, side, way)) {
            return false;
        }
        int back = way == JunctionLinks.FREE ? way : way == JunctionLinks.IN ? JunctionLinks.OUT : JunctionLinks.IN;
        for (Direction along : new Direction[] {side, side.getOpposite()}) {
            for (BlockPos at = pos; junctions.containsKey(at.relative(along).asLong()); at = at.relative(along)) {
                setJoin(at, along, along == side ? way : back);
            }
        }
        return true;
    }

    /** Filter of one side of a cargo junction, {@link ItemFilter#NONE} without one. */
    public ItemFilter filter(BlockPos junction, Direction side) {
        Integer id = graph.filters(junction.asLong()).get(junction.relative(side).asLong());
        return id == null ? ItemFilter.NONE : manager.filters().filter(id);
    }

    /** Whether a filter at an output of the cargo junction counts, see {@link JunctionLinks#filtering}. */
    public boolean filtersCount(BlockPos pos) {
        int junction = CargoJunctionBlock.packed(manager.level().getBlockState(pos));
        return Direction.Plane.HORIZONTAL.stream().anyMatch(side -> JunctionLinks.hasFilter(junction, side) && !filter(pos, side).isNone());
    }

    /** An empty one takes the filter away. So does the next tick if the side has none, see {@link #resetFilters}. */
    public void setFilter(BlockPos junction, Direction side, ItemFilter filter) {
        int id = manager.filters().idOf(filter);
        long output = junction.relative(side).asLong();
        if (manager.filters().works(id)) {
            graph.setFilter(junction.asLong(), output, id);
        } else {
            graph.clearFilter(junction.asLong(), output);
        }
        manager.setDirty();
    }

    /**
     * Takes the filters from sides that no longer have one. Not at once, so a belt that is replaced within a tick keeps the
     * filter.
     */
    private void resetFilters() {
        for (long position : changedJunctions) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if (!JunctionLinks.hasFilter(junctions.get(position), side)) {
                    graph.clearFilter(position, BlockPos.offset(position, side));
                }
            }
        }
        changedJunctions.clear();
    }

    /** Those next to {@code position}, one level up and down included, and those at the other end of lifts there. */
    private Set<Long> junctionsNear(long position) {
        Set<Long> found = new TreeSet<>();
        for (long at : near(position)) {
            if (junctions.containsKey(at)) {
                found.add(at);
            }
            if (lifts.containsKey(at)) {
                for (long end : new long[] {bottomOf(at), topOf(at)}) {
                    long junction = JunctionLinks.junctionBeyond(lookup, end);
                    if (junction != BeltGraph.NOWHERE) {
                        found.add(junction);
                    }
                }
            }
        }
        return found;
    }

    /** Applies new sides to the simulation, the blocks and the lifts and cargo voids beside them. */
    private void apply(Map<Long, Integer> changed) {
        // all at once: showing a block can already ask for the others
        junctions.putAll(changed);
        manager.setDirty();
        for (long position : changed.keySet()) {
            linkGraph(position);
            showSides(position);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                long beside = BlockPos.offset(position, side);
                if (lifts.containsKey(beside)) {
                    check(beside);
                    linkLift(beside, lifts.get(beside));
                    showLift(beside, lifts.get(beside));
                } else if (BeltLinks.takesAll(lookup, beside)) {
                    showTaker(beside);
                }
            }
        }
    }

    private void linkGraph(long position) {
        int junction = junctions.get(position);
        LongArrayList targets = new LongArrayList(4);
        Set<Long> last = new HashSet<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            long beside = BlockPos.offset(position, side);
            boolean takes = junctions.containsKey(beside) && JunctionLinks.side(junctions.get(beside), side.getOpposite()) == JunctionLinks.IN
                    || BeltLinks.takesAll(lookup, beside);
            if (JunctionLinks.side(junction, side) == JunctionLinks.OUT && takes) {
                targets.add(beside);
            }
            if (JunctionLinks.last(lookup, position, side)) {
                last.add(beside);
            }
        }
        graph.setLinks(position, targets.toLongArray());
        graph.setLast(position, last);
        graph.setRule(position, JunctionLinks.rule(junction), key(position, JunctionLinks.first(lookup, position, true)),
                key(position, JunctionLinks.first(lookup, position, false)));
        graph.setFiltering(position, JunctionLinks.filtering(junction));
        changedJunctions.add(position);
    }

    private static long key(long position, @Nullable Direction side) {
        return side == null ? BeltGraph.NOWHERE : BlockPos.offset(position, side);
    }

    private void showSides(long position) {
        ServerLevel level = manager.level();
        BlockPos pos = BlockPos.of(position);
        if (level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof CargoJunctionBlock) {
                BlockState shown = CargoJunctionBlock.shown(state, lookup, position);
                if (shown != state) {
                    level.setBlock(pos, shown, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    /** {@link BeltLinks#NONE} if the block is not a working lift yet. */
    void placedLift(BlockPos pos, int lift) {
        long position = pos.asLong();
        if (lift == BeltLinks.NONE) {
            removedLift(pos);
            return;
        }
        int known = lifts.get(position);
        if (known != BeltLinks.NONE && LiftLinks.part(known) != LiftLinks.part(lift)) {
            graph.removeGate(position);
        }
        gate(position, LiftLinks.part(lift));
        // a block added to a running lift is out of step and restarts it (see inStep)
        int motion = known != BeltLinks.NONE ? known : lift;
        lifts.put(position, LiftLinks.withMotion(lift, LiftLinks.tier(motion), LiftLinks.running(motion)));
        refreshAround(position);
    }

    /**
     * The inlet releases packages in step with the trays. The outlet keeps the shaft moving while the belt after it is
     * briefly blocked.
     */
    private void gate(long position, LiftPart part) {
        if (part != LiftPart.SHAFT) {
            graph.addGate(position, part == LiftPart.INLET);
        }
    }

    void removedLift(BlockPos pos) {
        long position = pos.asLong();
        if (lifts.remove(position) != BeltLinks.NONE) {
            graph.removeGate(position);
            graph.removeBelt(position);
            // changing a lift drops its cargo and restarts it
            halt(BlockPos.offset(position, Direction.DOWN));
            halt(BlockPos.offset(position, Direction.UP));
            refreshAround(position);
        }
    }

    /** Stops the lift and drops its cargo. It restarts on the next tick if something feeds it. */
    private void halt(long position) {
        int lift = lifts.get(position);
        if (lift == BeltLinks.NONE) {
            return;
        }
        long bottom = bottomOf(position);
        long top = topOf(position);
        if (bottom != top) {
            apply(bottom, top, false, LiftLinks.down(lift), BeltTier.SIMPLE);
        }
    }

    private long bottomOf(long position) {
        long at = position;
        while (lifts.containsKey(BlockPos.offset(at, Direction.DOWN))) {
            at = BlockPos.offset(at, Direction.DOWN);
        }
        return at;
    }

    private long topOf(long position) {
        long at = position;
        while (lifts.containsKey(BlockPos.offset(at, Direction.UP))) {
            at = BlockPos.offset(at, Direction.UP);
        }
        return at;
    }

    private void linkLift(long position, int lift) {
        LiftPart part = LiftLinks.part(lift);
        long next = part == LiftPart.OUTLET ? unlessStanding(BeltLinks.next(lookup, position, LiftLinks.asBelt(lift))) : LiftLinks.ahead(position, lift);
        long from = part == LiftPart.INLET ? given(input(position, lift), LiftLinks.port(lift)) : LiftLinks.behind(position, lift);
        graph.setBelt(position, next, from, LiftLinks.speed(lift));
    }

    /** A junction only feeds the port if it has an output there, a cargo void never does. */
    private long given(long from, Direction port) {
        return BeltLinks.entranceAt(lookup, from) && !BeltLinks.junctionGivesTo(lookup, from, port.getOpposite()) ? BeltGraph.NOWHERE : from;
    }

    /** Stopped lifts accept nothing, so lines end in front of them. */
    private long unlessStanding(long next) {
        int lift = next == BeltGraph.NOWHERE ? BeltLinks.NONE : lifts.get(next);
        return lift != BeltLinks.NONE && !LiftLinks.running(lift) ? BeltGraph.NOWHERE : next;
    }

    private boolean takesAway(long position, int lift) {
        return BeltLinks.next(lookup, position, BeltLinks.pack(LiftLinks.port(lift), BeltShape.STRAIGHT, LiftLinks.tier(lift))) != BeltGraph.NOWHERE;
    }

    /** Block that feeds this port, which can be a ramp one block below. */
    private long input(long position, int lift) {
        Direction side = LiftLinks.port(lift);
        long port = BlockPos.offset(position, side);
        long below = BlockPos.offset(port, Direction.DOWN);
        int belt = lookup.beltAt(below);
        return belt != BeltLinks.NONE && BeltLinks.shape(belt) == BeltShape.RAMP_UP && BeltLinks.facing(belt) == side.getOpposite() ? below : port;
    }

    private boolean feeds(long position, int lift) {
        Direction side = LiftLinks.port(lift);
        long from = input(position, lift);
        int belt = lookup.beltAt(from);
        if (belt != BeltLinks.NONE) {
            // ramps from below always feed the port, belts on the same level only if they point at it
            return from != BlockPos.offset(position, side) || BeltLinks.facing(belt) == side.getOpposite() && BeltLinks.shape(belt) != BeltShape.RAMP_UP;
        }
        int outlet = lifts.get(from);
        if (outlet != BeltLinks.NONE) {
            return LiftLinks.part(outlet) == LiftPart.OUTLET && LiftLinks.port(outlet) == side.getOpposite();
        }
        return BeltLinks.junctionGivesTo(lookup, from, side.getOpposite());
    }

    /** Tier of the belt feeding this port. Junctions have none, so the lift keeps its own. */
    private BeltTier feederTier(long position, int lift) {
        long from = input(position, lift);
        int belt = lookup.beltAt(from);
        if (belt != BeltLinks.NONE) {
            return BeltLinks.tier(belt);
        }
        int outlet = lifts.get(from);
        return outlet != BeltLinks.NONE ? LiftLinks.tier(outlet) : LiftLinks.tier(lift);
    }

    /**
     * Target state of a lift. It runs if exactly one end is fed and the other one has an exit, at the speed of the
     * feeding belt. A stopped lift takes its direction from what is connected, or keeps the old one if that is
     * ambiguous.
     */
    private record Motion(boolean running, boolean down, BeltTier tier) {
    }

    private Motion wanted(long bottom, long top) {
        int first = lifts.get(bottom);
        int last = lifts.get(top);
        boolean fromBottom = feeds(bottom, first);
        boolean fromTop = feeds(top, last);
        boolean up = fromBottom && !fromTop && takesAway(top, last);
        boolean down = fromTop && !fromBottom && takesAway(bottom, first);
        if (!up && !down) {
            // ignore lifts at the port, two stopped lifts would keep flipping each other
            boolean bottomFree = !liftAtPort(bottom, first);
            boolean topFree = !liftAtPort(top, last);
            boolean saysUp = bottomFree && fromBottom || topFree && takesAway(top, last);
            boolean saysDown = topFree && fromTop || bottomFree && takesAway(bottom, first);
            return new Motion(false, saysUp != saysDown ? saysDown : LiftLinks.down(first), BeltTier.SIMPLE);
        }
        long inlet = down ? top : bottom;
        return new Motion(true, down, feederTier(inlet, lifts.get(inlet)));
    }

    private boolean liftAtPort(long position, int lift) {
        return lifts.containsKey(BlockPos.offset(position, LiftLinks.port(lift)));
    }

    /**
     * Link state for the lamps of a lift end. {@link GateLink} is wrong if the connected block runs in the other
     * direction.
     */
    private GateLink liftLink(long position, int lift) {
        LiftPart part = LiftLinks.part(lift);
        if (part != LiftPart.INLET && part != LiftPart.OUTLET) {
            return GateLink.NONE;
        }
        boolean in = feeds(position, lift);
        boolean away = takesAway(position, lift);
        boolean inlet = part == LiftPart.INLET;
        if (inlet ? in : away) {
            long port = BlockPos.offset(position, LiftLinks.port(lift));
            boolean belt = lookup.beltAt(port) != BeltLinks.NONE || lookup.beltAt(BlockPos.offset(port, Direction.DOWN)) != BeltLinks.NONE;
            return belt ? GateLink.LINKED : GateLink.JOINED;
        }
        return (inlet ? away : in) ? GateLink.WRONG : GateLink.NONE;
    }

    /** Same for a side of a cargo void. */
    private GateLink voidLink(long position, Direction side) {
        int leads = BeltLinks.leads(lookup, position, side);
        if (leads != JunctionLinks.FREE) {
            return leads == JunctionLinks.IN ? GateLink.LINKED : GateLink.WRONG;
        }
        long beside = BlockPos.offset(position, side);
        int lift = lifts.get(beside);
        if (lift != BeltLinks.NONE && LiftLinks.port(lift) == side.getOpposite()) {
            return switch (LiftLinks.part(lift)) {
                case OUTLET -> GateLink.LINKED;
                case INLET -> GateLink.WRONG;
                default -> GateLink.NONE;
            };
        }
        return BeltLinks.junctionGivesTo(lookup, beside, side.getOpposite()) ? GateLink.LINKED : GateLink.NONE;
    }

    /** What the lamps of a cargo warehouse show at a side. Belts may lead both ways there, a lift only gives. */
    private CargoJunctionBlock.Side warehouseSide(long position, Direction side) {
        if (BeltLinks.leads(lookup, position, side) == JunctionLinks.OUT) {
            return CargoJunctionBlock.Side.OUT;
        }
        return voidLink(position, side) == GateLink.LINKED ? CargoJunctionBlock.Side.IN : CargoJunctionBlock.Side.NONE;
    }

    /** For a cargo void or a cargo warehouse. */
    private void showTaker(long position) {
        ServerLevel level = manager.level();
        BlockPos pos = BlockPos.of(position);
        if (level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
            BlockState state = level.getBlockState(pos);
            BlockState shown = state;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if (state.getBlock() instanceof CargoVoidBlock) {
                    shown = shown.setValue(CargoVoidBlock.SIDES.get(side), voidLink(position, side));
                } else if (state.is(ModBlocks.CARGO_WAREHOUSE.get())) {
                    shown = shown.setValue(WarehouseStore.SIDES.get(side), warehouseSide(position, side));
                }
            }
            if (shown != state) {
                level.setBlock(pos, shown, Block.UPDATE_CLIENTS);
            }
        }
    }

    /** Compares the lift with what its ends need and schedules the change ({@link #settle}). */
    private void check(long position) {
        long bottom = bottomOf(position);
        long top = topOf(position);
        if (bottom == top) {
            return;
        }
        int first = lifts.get(bottom);
        Motion wanted = wanted(bottom, top);
        if (!asWanted(first, wanted) || !inTier(first, wanted) || !inStep(bottom, top, first)) {
            changing.add(bottom);
        }
    }

    private static boolean inTier(int first, Motion wanted) {
        return !wanted.running() || wanted.tier() == LiftLinks.tier(first);
    }

    /** Compares running state and direction, not the tier. */
    private static boolean asWanted(int first, Motion wanted) {
        return wanted.running() == LiftLinks.running(first) && wanted.down() == LiftLinks.down(first);
    }

    /**
     * Whether all blocks of the lift match the bottom block. After joining two lifts or adding a block they do not, and
     * the lift has to restart.
     */
    private boolean inStep(long bottom, long top, int first) {
        boolean down = LiftLinks.down(first);
        for (long at = bottom;; at = BlockPos.offset(at, Direction.UP)) {
            int here = lifts.get(at);
            LiftPart part = at == bottom ? LiftPart.bottom(down) : at == top ? LiftPart.top(down) : LiftPart.SHAFT;
            if (LiftLinks.part(here) != part || LiftLinks.down(here) != down || LiftLinks.running(here) != LiftLinks.running(first)) {
                return false;
            }
            if (at == top) {
                return true;
            }
        }
    }

    /** Applies a pending change once a tray is at the gate. Returns true when done. */
    private boolean settle(long bottom) {
        int first = lifts.get(bottom);
        if (first == BeltLinks.NONE || lifts.containsKey(BlockPos.offset(bottom, Direction.DOWN))) {
            return true;
        }
        long top = topOf(bottom);
        if (bottom == top) {
            return true;
        }
        Motion wanted = wanted(bottom, top);
        if (!inStep(bottom, top, first)) {
            // out of step: restart right away, the trays may never line up again
            apply(bottom, top, false, wanted.down(), BeltTier.SIMPLE);
            return !wanted.running();
        }
        if (asWanted(first, wanted)) {
            if (inTier(first, wanted)) {
                return true;
            }
            // the tray position has to be a multiple of the new speed, otherwise the lift could never stop in step
            if (graph.chainPhase(LiftLinks.down(first) ? top : bottom) % wanted.tier().speed() != 0) {
                return false;
            }
            apply(bottom, top, true, wanted.down(), wanted.tier());
            return true;
        }
        if (!LiftLinks.running(first) && !wanted.running()) {
            // empty and stopped, no need to wait
            apply(bottom, top, false, wanted.down(), BeltTier.SIMPLE);
            return true;
        }
        // a jammed chain always stops with a tray at the gate
        if (graph.chainPhase(LiftLinks.down(first) ? top : bottom) != 0) {
            return false;
        }
        if (LiftLinks.running(first)) {
            // turning means stopping first, the next belt then sets direction and tier
            apply(bottom, top, false, wanted.down(), BeltTier.SIMPLE);
            return !wanted.running();
        }
        apply(bottom, top, true, wanted.down(), wanted.tier());
        return true;
    }

    /** Sets the state of the whole lift, relinks it and updates the blocks. Cargo is dropped when it stops. */
    private void apply(long bottom, long top, boolean running, boolean down, BeltTier tier) {
        for (long at = bottom;; at = BlockPos.offset(at, Direction.UP)) {
            int here = lifts.get(at);
            LiftPart part = at == bottom ? LiftPart.bottom(down) : at == top ? LiftPart.top(down) : LiftPart.SHAFT;
            if (!running) {
                dropCargo(at);
            } else if (part != LiftLinks.part(here)) {
                graph.removeGate(at);
            }
            here = LiftLinks.withMotion(LiftLinks.withPlace(here, part, down), tier, running);
            lifts.put(at, here);
            linkLift(at, here);
            gate(at, part);
            if (at == top) {
                break;
            }
        }
        for (long at = bottom;; at = BlockPos.offset(at, Direction.UP)) {
            showLift(at, lifts.get(at));
            if (at == top) {
                break;
            }
        }
        // belts end at a stopped lift but connect to a running one
        refreshAround(bottom);
        refreshAround(top);
    }

    /** Removes and re-adds the cell, which drops everything on it. */
    private void dropCargo(long position) {
        graph.removeGate(position);
        graph.removeBelt(position);
    }

    /** Writes the lift's state to the block for rendering. */
    private void showLift(long position, int lift) {
        ServerLevel level = manager.level();
        BlockPos pos = BlockPos.of(position);
        if (level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof CargoLiftBlock && state.getValue(CargoLiftBlock.PART) != LiftPart.SINGLE) {
                LiftPart part = LiftLinks.part(lift);
                BlockState shown = state.setValue(CargoLiftBlock.PART, part).setValue(CargoLiftBlock.DOWN, LiftLinks.down(lift))
                        .setValue(CargoLiftBlock.LINK, part == LiftPart.SHAFT ? GateLink.speed(lift) : liftLink(position, lift));
                if (shown != state) {
                    level.setBlock(pos, shown, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    /** {@code chunk} is a packed chunk position. */
    private static long[] inChunk(LongSet positions, long chunk) {
        LongArrayList found = new LongArrayList();
        for (long position : positions) {
            if (ChunkPos.pack(BlockPos.of(position)) == chunk) {
                found.add(position);
            }
        }
        return found.toLongArray();
    }

    /** Updates what is next to {@code position}. Belts go first, the sides of cargo junctions follow from them. */
    private void refreshAround(long position) {
        for (long at : near(position)) {
            refresh(at);
        }
        if (!junctions.isEmpty()) {
            apply(JunctionLinks.settle(lookup, junctionsNear(position)));
        }
    }

    /** The position and its four sides, also one block above and below. */
    private static long[] near(long position) {
        long[] near = new long[15];
        int count = 0;
        for (int up = -1; up <= 1; up++) {
            long level = BlockPos.offset(position, 0, up, 0);
            near[count++] = level;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                near[count++] = BlockPos.offset(level, side);
            }
        }
        return near;
    }

    private void refresh(long position) {
        int lift = lifts.get(position);
        if (lift != BeltLinks.NONE) {
            check(position);
            linkLift(position, lifts.get(position));
            showLift(position, lifts.get(position));
            return;
        }
        if (BeltLinks.takesAll(lookup, position)) {
            showTaker(position);
            return;
        }
        int id = idAt(position);
        if (id < 0) {
            refreshExit(position);
            return;
        }
        int belt = belts[id];
        boolean reshaped = false;
        if (!BeltLinks.shape(belt).isRamp() && !keeps.contains(position)) {
            BeltShape shape = BeltLinks.levelShape(lookup, position, BeltLinks.facing(belt), BeltLinks.shape(belt));
            if (shape != BeltLinks.shape(belt)) {
                belt = BeltLinks.pack(BeltLinks.facing(belt), shape, BeltLinks.tier(belt));
                belts[id] = belt;
                reshaped = true;
            }
        }
        show(id);
        if (reshaped) {
            // the back moved to another side, which affects adjacent ramps
            for (Direction side : Direction.Plane.HORIZONTAL) {
                long beside = BlockPos.offset(position, side);
                showAt(beside);
                showAt(BlockPos.offset(beside, Direction.DOWN));
            }
        }
        graph.setBelt(position, unlessStanding(BeltLinks.next(lookup, position, belt)), BeltLinks.from(lookup, position, belt), BeltLinks.tier(belt).speed(),
                BeltLinks.length(belt));
        refreshExit(position);
        if (reshaped) {
            // the input side changed, so everything pointing at this belt has to relink
            for (Direction side : Direction.Plane.HORIZONTAL) {
                long beside = BlockPos.offset(position, side);
                relink(beside);
                relink(BlockPos.offset(beside, Direction.DOWN));
            }
        }
    }

    /** Relinks without changing the shape. */
    private void relink(long position) {
        int lift = lifts.get(position);
        if (lift != BeltLinks.NONE) {
            linkLift(position, lift);
            return;
        }
        int id = idAt(position);
        if (id >= 0) {
            int belt = belts[id];
            show(id);
            graph.setBelt(position, unlessStanding(BeltLinks.next(lookup, position, belt)), BeltLinks.from(lookup, position, belt),
                    BeltLinks.tier(belt).speed(), BeltLinks.length(belt));
        }
    }

    /** Updates the look after a port nearby changed. */
    public void showAt(long position) {
        int id = idAt(position);
        if (id >= 0) {
            show(id);
        }
    }

    /**
     * Updates the visible state of a belt. The ends are not part of the block state, so neighbors are notified manually
     * to keep observers working.
     */
    private void show(int id) {
        ServerLevel level = manager.level();
        BlockPos position = BlockPos.of(pos[id]);
        if (level.hasChunk(position.getX() >> 4, position.getZ() >> 4)) {
            BlockState state = level.getBlockState(position);
            if (state.getBlock() instanceof BeltBlock) {
                int belt = belts[id];
                if (!BeltBlock.hasSensor(state)) {
                    removedSensor(position);
                }
                BlockState shown = state.setValue(BeltBlock.SHAPE, BeltLinks.shape(belt));
                shown = BeltBlock.hasSensor(state) ? showSensor(position, shown) : shown.setValue(BeltBlock.UNLINKED,
                        state.getValue(BeltBlock.PORT).store() != null && PortStore.of(manager).unlinked(position.asLong()));
                byte looks = (byte) BeltEnds.of(lookup, position.asLong(), belt).pack();
                boolean endsChanged = ends[id] != UNKNOWN && ends[id] != looks;
                ends[id] = looks;
                if (shown != state) {
                    level.setBlock(position, shown, Block.UPDATE_CLIENTS);
                } else if (endsChanged) {
                    // same as Level#markAndNotifyBlock
                    shown.updateNeighbourShapes(level, position, Block.UPDATE_CLIENTS, Block.UPDATE_LIMIT - 1);
                }
            }
        }
    }

    /** Drops the sensor if the belt is no longer straight. */
    private BlockState showSensor(BlockPos pos, BlockState belt) {
        if (belt.getValue(BeltBlock.SHAPE) != BeltShape.STRAIGHT) {
            Block.popResource(manager.level(), pos, new ItemStack(BeltBlock.SENSOR_ITEM));
            return belt.setValue(BeltBlock.PORT, CargoPortSide.NONE).setValue(BeltBlock.UNLINKED, false);
        }
        if (!sensors.containsKey(pos.asLong())) {
            placedSensor(pos, belt.getValue(BeltBlock.UNLINKED));
        }
        return belt.setValue(BeltBlock.UNLINKED, sensors.get(pos.asLong()).stopped());
    }

    /** Null if there is no belt or its ends are not computed yet. */
    public @Nullable BeltEnds endsAt(BlockPos position) {
        int id = idAt(position);
        return id < 0 || ends[id] == UNKNOWN ? null : BeltEnds.unpack(ends[id]);
    }

    /** Neighbors may have changed while this chunk was unloaded. */
    private void showChunk(long chunk) {
        for (int id : chunks.in(chunk)) {
            show(id);
        }
        for (long lift : inChunk(lifts.keySet(), chunk)) {
            showLift(lift, lifts.get(lift));
        }
        for (long junction : inChunk(junctions.keySet(), chunk)) {
            showSides(junction);
        }
        for (LongSet takers : List.of(voids, warehouses)) {
            for (long position : inChunk(takers, chunk)) {
                showTaker(position);
            }
        }
    }

    /**
     * Drops the item where the belt was, the content of a tank is gone. {@link Block#popResource} drops nothing while NeoForge takes back a refused
     * block, and the package would be gone.
     */
    public void lost(long position, int distance, int cargo) {
        ServerLevel level = manager.level();
        BlockPos at = BlockPos.of(position);
        ItemStack stack = manager.items().stack(cargo);
        if (!stack.isEmpty() && manager.items().key(cargo).tank() == null && level.hasChunk(at.getX() >> 4, at.getZ() >> 4) && level.getGameRules().get(GameRules.BLOCK_DROPS)) {
            ItemEntity item = new ItemEntity(level, at.getX() + 0.5, at.getY() + 0.375, at.getZ() + 0.5, stack);
            item.setDefaultPickUpDelay();
            level.addFreshEntity(item);
        }
        manager.setDirty();
    }

    @Override
    protected void tick(ServerLevel level) {
        List<Built> building = List.copyOf(built);
        built.clear();
        building.forEach(this::joinBuilt);
        resetFilters();
        // a lift that starts can make others change
        for (long bottom : changing.toLongArray()) {
            // settling can bend a belt at the lift, and then the lift needs something else
            changing.remove(bottom);
            if (!settle(bottom)) {
                changing.add(bottom);
            }
        }
        graph.tick();
        readSensors();
        if (graph.awakeLines() > 0) {
            manager.setDirty();
        }
        sync.tick(level);
    }

    @Override
    protected boolean standsAt(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getBlock() instanceof BeltBlock;
    }

    @Override
    protected boolean owns(BlockState state) {
        Block block = state.getBlock();
        return block instanceof BeltBlock || block instanceof CargoJunctionBlock || block instanceof CargoLiftBlock || block instanceof CargoVoidBlock;
    }

    @Override
    protected void reconcile(ServerLevel level, long chunk) {
        super.reconcile(level, chunk);
        reconcile(level, chunk, junctions.keySet(), CargoJunctionBlock.class, this::removedCargoJunction);
        reconcile(level, chunk, lifts.keySet(), CargoLiftBlock.class, this::removedLift);
        reconcile(level, chunk, voids, CargoVoidBlock.class, this::removedVoid);
        for (long position : inChunk(warehouses, chunk)) {
            // the others are removed by their own store
            if (WarehouseStore.of(manager).idAt(position) < 0) {
                removedWarehouse(BlockPos.of(position));
            }
        }
    }

    @Override
    protected void adopt(Map<BlockPos, BlockState> blocks) {
        blocks.forEach((pos, state) -> {
            if (state.getBlock() instanceof CargoLiftBlock && !sameLift(lifts.get(pos.asLong()), CargoLiftBlock.packed(state))) {
                removedLift(pos);
            }
        });
        blocks.forEach((pos, state) -> {
            if (adopt(pos, state)) {
                adopted.add(pos.asLong());
                manager.setDirty();
            }
        });
    }

    /** Returns false if the entry fits. The curves of belts and the sides of junctions depend on the neighbors, so they may differ. */
    private boolean adopt(BlockPos pos, BlockState state) {
        long position = pos.asLong();
        Block block = state.getBlock();
        if (block instanceof BeltBlock) {
            int belt = BeltBlock.packed(state);
            int known = beltAt(position);
            if (BeltBlock.hasSensor(state)) {
                placedSensor(pos, state.getValue(BeltBlock.UNLINKED));
            }
            if (known != BeltLinks.NONE && withoutCurve(known) == withoutCurve(belt)) {
                return false;
            }
            int id = addEntry(pos);
            belts[id] = belt;
            ends[id] = UNKNOWN;
            return true;
        }
        if (block instanceof CargoJunctionBlock && !junctions.containsKey(position)) {
            junctions.put(position, CargoJunctionBlock.packed(state));
            graph.addJunction(position);
            return true;
        }
        if (block instanceof CargoLiftBlock && !lifts.containsKey(position) && CargoLiftBlock.packed(state) != BeltLinks.NONE) {
            int lift = CargoLiftBlock.packed(state);
            lifts.put(position, lift);
            gate(position, LiftLinks.part(lift));
            return true;
        }
        if (block instanceof CargoVoidBlock) {
            if (state.getValue(CargoVoidBlock.POWERED) ? stoppedVoids.add(position) : stoppedVoids.remove(position)) {
                manager.setDirty();
            }
            if (voids.add(position)) {
                addVoid(position);
                return true;
            }
        }
        return false;
    }

    /** The direction may differ, because a lift can turn while its chunk is not loaded. */
    private static boolean sameLift(int known, int lift) {
        if (known == BeltLinks.NONE || lift == BeltLinks.NONE) {
            return known == lift;
        }
        return LiftLinks.port(known) == LiftLinks.port(lift) && LiftLinks.front(known) == LiftLinks.front(lift)
                && LiftLinks.part(known) == LiftPart.SHAFT == (LiftLinks.part(lift) == LiftPart.SHAFT);
    }

    private static int withoutCurve(int belt) {
        return BeltLinks.shape(belt).isCurve() ? BeltLinks.pack(BeltLinks.facing(belt), BeltShape.STRAIGHT, BeltLinks.tier(belt)) : belt;
    }

    private void linkAdopted() {
        for (long position : adopted) {
            if (junctions.containsKey(position)) {
                int junction = junctions.get(position);
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    JunctionLinks.setJoin(lookup, position, side, JunctionLinks.set(junction, side), this::joined);
                }
            }
        }
        for (long position : adopted) {
            junctionChanged(position);
            if (junctions.containsKey(position)) {
                // also if all sides stay as they are
                linkGraph(position);
                showSides(position);
            }
        }
        adopted.clear();
    }

    @Override
    protected void chunkBack(ServerLevel level, long chunk) {
        linkAdopted();
        showChunk(chunk);
        for (long sensor : sensors.keySet().toLongArray()) {
            // a comparator can be two blocks away, behind a solid block
            if (ChunkPos.unpack(chunk).getChessboardDistance(new ChunkPos(BlockPos.getX(sensor) >> 4, BlockPos.getZ(sensor) >> 4)) <= 1) {
                tellComparators(sensor);
            }
        }
    }

    /** Removes entries whose block is gone. */
    private static void reconcile(ServerLevel level, long chunk, LongSet positions, Class<? extends Block> block,
            Consumer<BlockPos> removed) {
        for (long position : inChunk(positions, chunk)) {
            BlockPos pos = BlockPos.of(position);
            if (!block.isInstance(level.getBlockState(pos).getBlock())) {
                removed.accept(pos);
            }
        }
    }

    @Override
    protected void saveColumns(CompoundTag tag, int[] rows) {
        tag.putIntArray("belts", saved(belts, rows));
        tag.putByteArray("ends", saved(ends, rows));
        BeltGraph.Saved saved = graph.save();
        tag.putLongArray("cells", saved.pos());
        tag.putLongArray("next", saved.next());
        tag.putLongArray("from", saved.from());
        tag.putIntArray("cargo_cells", saved.cargoCells());
        tag.putIntArray("cargo_distances", saved.cargoDistances());
        tag.putIntArray("cargo", saved.cargo());
        long[] junctionCells = junctions.keySet().toLongArray();
        tag.putLongArray("junction_cells", junctionCells);
        tag.putIntArray("junctions", Arrays.stream(junctionCells).mapToInt(junctions::get).toArray());
        tag.putLongArray("filter_splitters", saved.filterJunctions());
        tag.putLongArray("filter_outputs", saved.filterOutputs());
        tag.putIntArray("filter_cargo", saved.filterCargo());
        tag.putLongArray("buffer_splitters", saved.bufferJunctions());
        tag.putIntArray("buffer_cargo", saved.bufferCargo());
        tag.putLongArray("buffer_sides", saved.bufferSides());
        tag.putLongArray("held_gates", saved.heldGates());
        tag.putIntArray("held_cargo", saved.heldCargo());
        tag.putLongArray("phase_gates", saved.phaseGates());
        tag.putIntArray("gate_phases", saved.gatePhases());
        tag.putLong("tick", saved.ticks());
        long[] liftCells = lifts.keySet().toLongArray();
        tag.putLongArray("lift_cells", liftCells);
        tag.putIntArray("lifts", Arrays.stream(liftCells).mapToInt(lifts::get).toArray());
        tag.putLongArray("voids", voids.toLongArray());
        tag.putLongArray("stopped_voids", stoppedVoids.toLongArray());
        tag.putLongArray("warehouses", warehouses.toLongArray());
        List<Ways.Output> closed = Stream.concat(this.closed.stream(), supply().ways().remembered().stream()).toList();
        tag.putLongArray("closed_junctions", closed.stream().mapToLong(Ways.Output::junction).toArray());
        tag.putLongArray("closed_sides", closed.stream().mapToLong(Ways.Output::side).toArray());
        long[] sensorCells = sensors.keySet().toLongArray();
        tag.putLongArray("sensor_cells", sensorCells);
        tag.putIntArray("sensors", Arrays.stream(sensorCells).mapToInt(cell -> sensors.get(cell).pack()).toArray());
    }

    @Override
    protected void loadColumns(CompoundTag tag) {
        loaded(tag, "belts", belts);
        // old saves have no ends, they are computed without notifying neighbors
        Arrays.fill(ends, UNKNOWN);
        loaded(tag, "ends", ends);
        long[] junctionCells = longs(tag, "junction_cells");
        int[] savedJunctions = ints(tag, "junctions");
        for (int row = 0; row < junctionCells.length; row++) {
            junctions.put(junctionCells[row], savedJunctions[row]);
        }
        long[] liftCells = longs(tag, "lift_cells");
        int[] savedLifts = ints(tag, "lifts");
        for (int row = 0; row < liftCells.length; row++) {
            lifts.put(liftCells[row], savedLifts[row]);
            gate(liftCells[row], LiftLinks.part(savedLifts[row]));
            changing.add(liftCells[row]);
        }
        voids.addAll(LongArrayList.wrap(longs(tag, "voids")));
        stoppedVoids.addAll(LongArrayList.wrap(longs(tag, "stopped_voids")));
        loadShredders(tag);
        takeOver(oldOutputs(tag));
        for (String column : List.of("cargo", "buffer_cargo", "held_cargo")) {
            manager.items().use(ints(tag, column));
        }
        warehouses.addAll(LongArrayList.wrap(longs(tag, "warehouses")));
        long[] graphJunctions = Stream.of(junctions.keySet(), voids, warehouses).flatMapToLong(LongCollection::longStream).toArray();
        graph.load(new BeltGraph.Saved(longs(tag, "cells"), longs(tag, "next"), longs(tag, "from"), ints(tag, "cargo_cells"),
                ints(tag, "cargo_distances"), ints(tag, "cargo"), graphJunctions, longs(tag, "filter_splitters"),
                longs(tag, "filter_outputs"), ints(tag, "filter_cargo"), longs(tag, "buffer_splitters"), ints(tag, "buffer_cargo"),
                longs(tag, "held_gates"), ints(tag, "held_cargo"), longs(tag, "phase_gates"), ints(tag, "gate_phases"), tag.getLongOr("tick", 0),
                // missing in old saves
                longs(tag, "buffer_sides")),
                position -> lifts.containsKey(position) ? LiftLinks.speed(lifts.get(position)) : BeltLinks.tier(lookup.beltAt(position)).speed(),
                position -> BeltLinks.length(lookup.beltAt(position)));
        for (long junction : junctions.keySet().toLongArray()) {
            linkGraph(junction);
        }
        voids.forEach(this::addVoid);
        long[] closedJunctions = longs(tag, "closed_junctions");
        long[] closedSides = longs(tag, "closed_sides");
        for (int row = 0; row < closedJunctions.length; row++) {
            closed.add(new Ways.Output(closedJunctions[row], closedSides[row]));
        }
        long[] sensorCells = longs(tag, "sensor_cells");
        int[] savedSensors = ints(tag, "sensors");
        for (int row = 0; row < sensorCells.length; row++) {
            CargoSensor sensor = CargoSensor.unpack(savedSensors[row]);
            sensors.put(sensorCells[row], sensor);
            graph.addTaker(sensorCells[row], sensor);
        }
    }

    /** The cargo void was the cargo shredder before, with one opening. */
    private void loadShredders(CompoundTag tag) {
        long[] cells = longs(tag, "shredder_cells");
        int[] shredders = ints(tag, "shredders");
        for (int row = 0; row < cells.length; row++) {
            voids.add(cells[row]);
            // the other bits are its direction
            if ((shredders[row] & 4) != 0) {
                stoppedVoids.add(cells[row]);
            }
        }
    }

    /** Where the splitters and mergers of an old save gave packages out. They had a direction. */
    private static Map<Long, Set<Direction>> oldOutputs(CompoundTag tag) {
        Map<Long, Set<Direction>> outputs = new HashMap<>();
        long[] splitters = longs(tag, "splitters");
        int[] facings = ints(tag, "splitter_facings");
        for (int row = 0; row < splitters.length; row++) {
            outputs.put(splitters[row], EnumSet.complementOf(EnumSet.of(oldFacing(facings, row).getOpposite(), Direction.UP, Direction.DOWN)));
        }
        long[] mergers = longs(tag, "mergers");
        facings = ints(tag, "merger_facings");
        for (int row = 0; row < mergers.length; row++) {
            outputs.put(mergers[row], EnumSet.of(oldFacing(facings, row)));
        }
        return outputs;
    }

    /** North if it is missing. */
    private static Direction oldFacing(int[] facings, int row) {
        return row < facings.length ? Direction.from2DDataValue(facings[row]) : Direction.NORTH;
    }

    /** Turns old splitters and mergers into junctions that pass packages on as before. The level is not known yet. */
    private void takeOver(Map<Long, Set<Direction>> oldOutputs) {
        oldOutputs.keySet().forEach(position -> junctions.put((long) position, JunctionLinks.pack(JunctionRule.BALANCE)));
        JunctionLinks.joinOutputs(lookup, oldOutputs, this::joined);
        junctions.putAll(JunctionLinks.settle(lookup, oldOutputs.keySet()));
        oldOutputs.forEach((position, outputs) -> {
            Set<Direction> turned = EnumSet.noneOf(Direction.class);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                int way = JunctionLinks.side(junctions.get((long) position), side);
                if (way != JunctionLinks.FREE && (way == JunctionLinks.OUT) != outputs.contains(side)) {
                    turned.add(side);
                }
            }
            takenOver.put(position, turned);
        });
    }

    /** A belt that led the wrong way was saved without a link, although the junction takes it now. */
    @Override
    protected void afterLoad() {
        takenOver.forEach((position, turned) -> {
            for (long at : near(position)) {
                relink(at);
            }
            for (Direction side : turned) {
                JustBelts.LOGGER.info("What stands {} of the cargo junction at {} in {} led the wrong way before and is connected now", side,
                        BlockPos.of(position).toShortString(), manager.level().dimension().identifier());
            }
            manager.setDirty();
        });
        takenOver.clear();
        warehouses.forEach(this::addWarehouse);
        for (long warehouse : warehouses.toLongArray()) {
            for (long at : near(warehouse)) {
                refreshExit(at);
            }
        }
        closed.forEach(supply().ways()::remember);
        closed.clear();
    }

    private Supply supply() {
        return WarehouseStore.of(manager).supply();
    }

    private static long[] longs(CompoundTag tag, String name) {
        return tag.getLongArray(name).orElse(new long[0]);
    }

    private static int[] ints(CompoundTag tag, String name) {
        return tag.getIntArray(name).orElse(new int[0]);
    }
}
