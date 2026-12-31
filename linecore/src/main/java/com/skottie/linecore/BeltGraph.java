package com.skottie.linecore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongBinaryOperator;
import java.util.function.LongToIntFunction;
import java.util.function.LongUnaryOperator;

import com.skottie.linecore.Junction.Feeder;

/**
 * The belts of a level as a graph of {@link Line}s. Every belt block is a cell. Consecutive cells without anything in
 * between form one line, so long belts cost no more than short ones. Lines are split at junctions, speed changes,
 * takers, feed points and region borders.
 * <p>Changes only mark the graph as dirty. The lines are rebuilt on the next access, at most once per tick, and cargo
 * keeps its position. Lines that cannot move are asleep until {@link #wake} or a neighboring line wakes them.
 * <p>Takers and feeders act at the center of a cell, or at its edge for cargo ports ({@link #addEdgeTaker}, {@link
 * #addEdgeFeedPoint}). At the end of a belt cargo stops {@link #END_MARGIN} before the edge, so queued packages sit in
 * the center of their cells.
 * <p>Lines double as the segments sent to clients ({@link #segment}, {@link #takeTick}). A {@link Gate} with a beat
 * turns the next line into a rigid chain, used for lifts. Cargo and positions are plain numbers.
 */
public final class BeltGraph {
    /** Returned by {@link #take} if there is nothing. Cargo ids are never negative. */
    public static final int NO_CARGO = -1;
    /** No position. */
    public static final long NOWHERE = Long.MIN_VALUE;
    /** Half the length of a normal cell. Also used for junctions and ports. */
    public static final int HALF_BLOCK = TransportLine.UNITS_PER_BLOCK / 2;
    /** Distance from the end of a belt where cargo stops. */
    public static final int END_MARGIN = TransportLine.ITEM_SPACING / 2;
    /** Max number of lines to search when aligning new cargo with the traffic. */
    static final int BEAT_REACH = 6;
    /**
     * Packages a junction holds from each of several inputs, a crossing holds one per lane. With one place a full input could
     * not be told from one that just keeps up.
     */
    public static final int JUNCTION_PLACES = 2;
    /** Packages a junction with one input can hold. */
    public static final int JUNCTION_BUFFER = 9;

    /** Takes cargo off the belt at the end of a cell. */
    @FunctionalInterface
    public interface Taker {
        /** Returns false to let the cargo continue. */
        boolean take(int cargo);

        /**
         * Whether {@link #take} would currently succeed. If not, cargo in front of an edge taker waits at the cell
         * center. For other takers this is only checked while the belt behind them is full.
         */
        default boolean ready(int cargo) {
            return true;
        }

        /**
         * Called if {@code cargo} was not taken as a whole. Returns the remaining cargo, or {@code cargo} if nothing
         * was taken. The rest is offered again on the next tick.
         */
        default int part(int cargo) {
            return cargo;
        }

        /** Whether the cargo it was just asked about has to stay where it is. Call {@link BeltGraph#wake} when it may go on. */
        default boolean holds() {
            return false;
        }

        /** Position that packages can be sent to ({@link Ways}), {@link #NOWHERE} for something they only pass. */
        default long place() {
            return NOWHERE;
        }

        /** Whether usual packages should stay away. Call {@link BeltGraph#takersChanged} when it changes. */
        default boolean onlyOrdered() {
            return false;
        }
    }

    /** Knows the packages that have a destination. Asked by every junction except a crossing. */
    interface Router {
        boolean addressed(int cargo);

        /** Whether a port waits for it. It goes before everything else, whatever the rule. */
        boolean ordered(int cargo);

        /** Ticks to the destination through this output, -1 if it does not lead closer. */
        int way(Junction junction, Junction.Outlet output, int cargo);

        /** Whether usual packages may use this output. */
        boolean open(Junction junction, Junction.Outlet output);

        /** Gives cargo that comes in or waits another destination, or returns it unchanged. */
        int adopt(Junction junction, int cargo);

        /** Before the lines move, when they are up to date. */
        default void update() {
        }
    }

    /** Placeholder, so that lines are split at a gate. */
    private static final Taker GATE = cargo -> false;

    @FunctionalInterface
    public interface CargoVisitor {
        /** @param distance distance to the end of the cell */
        void visit(long pos, int distance, int cargo);
    }

    @FunctionalInterface
    public interface SegmentVisitor {
        /** @param cells in travel direction */
        void visit(int segment, long[] cells);
    }

    @FunctionalInterface
    interface CellVisitor {
        void visit(int cell, int distance, int cargo);
    }

    /** Save format. Cells are referenced by row, cargo of the same line is stored together. */
    public record Saved(long[] pos, long[] next, long[] from, int[] cargoCells, int[] cargoDistances, int[] cargo,
                        long[] junctions, long[] filterJunctions, long[] filterOutputs, int[] filterCargo,
                        long[] bufferJunctions, int[] bufferCargo, long[] heldGates, int[] heldCargo,
                        long[] phaseGates, int[] gatePhases, long ticks, long[] bufferSides) {
    }

    final IdPool ids = new IdPool();
    long[] pos = new long[16];
    long[] next = new long[16];
    long[] from = new long[16];
    /** Units per tick. */
    int[] speed = new int[16];
    /** {@link TransportLine#UNITS_PER_BLOCK} by default, see {@link #setBelt}. */
    int[] cellLength = new int[16];
    /** Removed cells that still have cargo on a line. */
    boolean[] dead = new boolean[16];
    Line[] lineOf = new Line[16];
    final Map<Long, Integer> cellAt = new HashMap<>();
    final Map<Long, Junction> junctions = new HashMap<>();
    /** Where a junction went away since the last rebuild. A belt there again keeps its cargo, as after a refused placement. */
    final Set<Long> takenBack = new HashSet<>();
    /** Junctions directly fed by a junction, sorted ({@link #setLinks}). */
    final Map<Long, long[]> links = new HashMap<>();
    /** By junction position and side. */
    final Map<Long, Map<Long, Taker>> junctionTakers = new HashMap<>();
    /** By junction position and side. */
    final Map<Long, Map<Long, Feeder>> junctionFeeders = new HashMap<>();
    /** Junction feeders with a waiting callback. */
    private final List<Feeder> waitingFeeders = new ArrayList<>();
    /** Junctions with a non-empty buffer. */
    final List<Junction> holding = new ArrayList<>();
    final Map<Long, List<Taker>> takers = new HashMap<>();
    final Map<Long, Integer> feedPoints = new HashMap<>();
    /** Cells connected to a cargo port at their edge, with the distance the line extends beyond it. */
    final Map<Long, Integer> edges = new HashMap<>();
    final Map<Long, Gate> gates = new HashMap<>();
    final CargoVisitor lost;
    /** See {@link #setKindMask}. */
    private int kindMask = -1;
    /** See {@link #setCargoMatcher}. */
    CargoMatcher matcher = (filter, cargo) -> filter == (cargo & kindMask);
    /** See {@link #setSideKey}. */
    LongBinaryOperator sideKey = (junction, cell) -> cell;
    /** See {@link #setLanes}. */
    private LongBinaryOperator lanes = (junction, side) -> 0;
    /** Null if no package has a destination. Not saved. */
    Router router;
    /** Counts everything that can change the ways of packages. */
    long changes;
    final LongUnaryOperator region;
    final List<Line> lines = new ArrayList<>();
    final Map<Integer, Line> lineById = new HashMap<>();
    int nextSegment;
    /** Watched lines with new events since the last {@link #takeTick}. */
    List<Line> touched = new ArrayList<>();
    final BeltBundle.Ints changed = new BeltBundle.Ints();
    final BeltBundle.Ints gone = new BeltBundle.Ints();
    boolean reshaped;
    Line[] awake = new Line[0];
    Line[] spare = new Line[0];
    int awakeCount;
    /** Current tick. Makes sure a line only moves once per tick. */
    long ticks;
    /**
     * Lines with feeders waiting for space, in order of arrival. Checked at the end of each tick ({@link
     * #askWaitingFeeders}). {@link Line#waitingForRoom} is set for lines in this list.
     */
    private final List<Line> waitingForRoom = new ArrayList<>();
    /** True while the lines are moving in {@link #tick}. */
    boolean stepping;
    boolean dirty;

    /** @param lost receives cargo from removed cells */
    public BeltGraph(CargoVisitor lost) {
        this(lost, position -> 0);
    }

    /**
     * @param lost   receives cargo from removed cells
     * @param region maps a position to a region, lines are split at region borders
     */
    public BeltGraph(CargoVisitor lost, LongUnaryOperator region) {
        this.lost = lost;
        this.region = region;
    }

    /**
     * Adds or updates a belt. Existing cargo is kept.
     * @param nextPos cell this belt feeds
     * @param fromPos cell behind it, used if that is a junction
     * @param speed   units per tick, has to divide the item spacing, 0 for a stopped belt
     */
    public void setBelt(long pos, long nextPos, long fromPos, int speed) {
        setBelt(pos, nextPos, fromPos, speed, TransportLine.UNITS_PER_BLOCK);
    }

    /**
     * Same, with a custom cell length for ramps and curves. If the length changes, cargo keeps its relative position.
     * @param length in units, has to be even so the center is a whole number
     */
    public void setBelt(long pos, long nextPos, long fromPos, int speed, int length) {
        if (length <= 0 || length % 2 != 0) {
            throw new IllegalArgumentException("A cell's length must be even and above 0: " + length);
        }
        Integer known = cellAt.get(pos);
        int cell = known != null ? known : addCell(pos);
        next[cell] = nextPos;
        from[cell] = fromPos;
        this.speed[cell] = speed;
        cellLength[cell] = length;
        dirty = true;
    }

    private int addCell(long position) {
        int cell = ids.allocate();
        if (cell >= pos.length) {
            int capacity = pos.length * 2;
            pos = Arrays.copyOf(pos, capacity);
            next = Arrays.copyOf(next, capacity);
            from = Arrays.copyOf(from, capacity);
            speed = Arrays.copyOf(speed, capacity);
            cellLength = Arrays.copyOf(cellLength, capacity);
            dead = Arrays.copyOf(dead, capacity);
            lineOf = Arrays.copyOf(lineOf, capacity);
        }
        pos[cell] = position;
        cellAt.put(position, cell);
        return cell;
    }

    public void removeBelt(long position) {
        Integer cell = cellAt.remove(position);
        if (cell != null) {
            dead[cell] = true;
            dirty = true;
        }
    }

    public int belts() {
        return cellAt.size();
    }

    /** Adds a junction. It takes from its inputs in turn, regardless of their speed. */
    public void addJunction(long position) {
        junctions.computeIfAbsent(position, key -> new Junction(this, key));
        dirty = true;
    }

    /**
     * Not saved, has to be set again after {@link #load}.
     * @param firstIn, firstOut sides that go first with {@link JunctionRule#PRIORITY}, otherwise ignored
     */
    public void setRule(long position, JunctionRule rule, long firstIn, long firstOut) {
        Junction junction = junctions.get(position);
        if (junction != null && (junction.rule != rule || junction.firstIn != firstIn || junction.firstOut != firstOut)) {
            junction.setRule(rule, firstIn, firstOut);
            changes++;
            wakeInputs(junction);
        }
    }

    /**
     * Outputs of a junction that only get what no other one takes, whatever the rule. Named by their first position, not by
     * their side: a ramp below one of them is not meant. Not saved.
     */
    public void setLast(long position, Set<Long> outputs) {
        Junction junction = junctions.get(position);
        if (junction != null && !junction.last.equals(outputs)) {
            junction.last = Set.copyOf(outputs);
            wakeInputs(junction);
        }
    }

    /** Whether the filters of a junction count at the moment. Not saved. */
    public void setFiltering(long position, boolean filtering) {
        Junction junction = junctions.get(position);
        if (junction != null && junction.filtering != filtering) {
            junction.filtering = filtering;
            changes++;
            wakeInputs(junction);
        }
    }

    /** Packages a junction holds with one input, {@link #JUNCTION_BUFFER} by default. Not saved. */
    public void setRoom(long position, int room) {
        Junction junction = junctions.get(position);
        if (junction != null) {
            junction.room = room;
        }
    }

    private void wakeInputs(Junction junction) {
        // a rebuild wakes every line anyway
        if (!dirty) {
            junction.wakeInputs();
        }
    }

    public JunctionRule rule(long position) {
        Junction junction = junctions.get(position);
        return junction == null ? JunctionRule.BALANCE : junction.rule;
    }

    /** Removes a junction. Its buffer goes to the {@code lost} visitor. */
    public void removeJunction(long position) {
        Junction junction = junctions.remove(position);
        if (junction != null) {
            junction.held.forEach(held -> lost.visit(position, 0, held.cargo()));
            holding.remove(junction);
            takenBack.add(position);
        }
        links.remove(position);
        // let its feeders notice that it is gone
        Map<Long, Feeder> fed = junctionFeeders.get(position);
        if (fed != null) {
            fed.values().forEach(this::callBack);
        }
        dirty = true;
    }

    /**
     * Sets the junctions directly fed by the one at {@code from}. Replaces previous links. Links stay valid if a target
     * is removed and added again.
     */
    public void setLinks(long from, long... to) {
        long[] known = links.get(from);
        long[] sorted = to.clone();
        Arrays.sort(sorted);
        if (known == null ? sorted.length == 0 : Arrays.equals(known, sorted)) {
            return;
        }
        if (sorted.length == 0) {
            links.remove(from);
        } else {
            links.put(from, sorted);
        }
        dirty = true;
    }

    /**
     * Adds a taker (cargo port) as an output of a junction. It has to take cargo completely and is asked every tick
     * while the junction holds something.
     */
    public void addJunctionTaker(long junction, long side, Taker taker) {
        junctionTakers.computeIfAbsent(junction, key -> new HashMap<>()).put(side, taker);
        dirty = true;
    }

    public void removeJunctionTaker(long junction, long side) {
        Map<Long, Taker> here = junctionTakers.get(junction);
        if (here != null && here.remove(side) != null) {
            if (here.isEmpty()) {
                junctionTakers.remove(junction);
            }
            dirty = true;
        }
    }

    /** Adds a feeder (cargo port) as an input of a junction, used with {@link #feedJunction}. */
    public void addJunctionFeeder(long junction, long side) {
        junctionFeeders.computeIfAbsent(junction, key -> new HashMap<>()).computeIfAbsent(side, key -> new Junction.Feeder(junction, side));
        dirty = true;
    }

    public void removeJunctionFeeder(long junction, long side) {
        Map<Long, Feeder> here = junctionFeeders.get(junction);
        Feeder feeder = here == null ? null : here.remove(side);
        if (feeder != null) {
            if (here.isEmpty()) {
                junctionFeeders.remove(junction);
            }
            feeder.waiters.clear();
            dirty = true;
        }
    }

    /** Passes cargo to an output or the buffer. Returns false if there is no space or another input has its turn. */
    public boolean feedJunction(long junction, long side, int cargo) {
        flush();
        Feeder feeder = feeder(junction, side);
        Junction into = junctions.get(junction);
        return feeder != null && into != null && into.inlets.contains(feeder) && into.feed(feeder, cargo);
    }

    /**
     * Runs {@code callback} once when the feeder can try again, or when the junction was removed. While it waits, the
     * feeder keeps its turn.
     */
    public void whenJunctionRoom(long junction, long side, Runnable callback) {
        Feeder feeder = feeder(junction, side);
        if (feeder == null) {
            callback.run();
            return;
        }
        if (feeder.waiters.isEmpty()) {
            waitingFeeders.add(feeder);
        }
        feeder.waiters.add(callback);
    }

    private Feeder feeder(long junction, long side) {
        Map<Long, Feeder> here = junctionFeeders.get(junction);
        return here == null ? null : here.get(side);
    }

    private void callBack(Feeder feeder) {
        List<Runnable> callbacks = List.copyOf(feeder.waiters);
        feeder.waiters.clear();
        callbacks.forEach(Runnable::run);
    }

    /**
     * Bits of a cargo that identify its kind. Other bits, like an amount, are ignored by filters. Default: all bits.
     */
    public void setKindMask(int mask) {
        kindMask = mask;
    }

    int kind(int cargo) {
        return cargo & kindMask;
    }

    /**
     * Replaces the default filter check, which compares the kind ({@link #setKindMask}). Not saved, has to be set again
     * after {@link #load}.
     */
    public void setCargoMatcher(CargoMatcher matcher) {
        this.matcher = matcher;
    }

    /**
     * Maps a junction and the cell of a line next to it to the side used in {@link #setFilter} and {@link #setRule}.
     * Needed for ramps, whose cell is one block below the side. Not saved, has to be set again after {@link #load}.
     */
    public void setSideKey(LongBinaryOperator sideKey) {
        this.sideKey = sideKey;
    }

    /**
     * Maps a junction and one of its sides to the lane (0 or 1) that side belongs to with {@link JunctionRule#CROSSING}.
     * Not saved, has to be set again after {@link #load}.
     */
    public void setLanes(LongBinaryOperator lanes) {
        this.lanes = lanes;
    }

    int laneOf(long junction, long side) {
        return (int) lanes.applyAsLong(junction, side);
    }

    /** Limits an output of a junction to matching cargo. That cargo no longer uses the other outputs. */
    public void setFilter(long position, long output, int filter) {
        Junction junction = junctions.get(position);
        if (junction != null) {
            Integer before = junction.filters.put(output, filter);
            if (before == null || before != filter) {
                changes++;
            }
        }
    }

    public void clearFilter(long position, long output) {
        Junction junction = junctions.get(position);
        if (junction != null && junction.filters.remove(output) != null) {
            changes++;
        }
    }

    /** Filters by output position. */
    public Map<Long, Integer> filters(long position) {
        Junction junction = junctions.get(position);
        return junction == null ? Map.of() : Collections.unmodifiableMap(junction.filters);
    }

    /** Number of packages in a junction's buffer. */
    public int buffered(long position) {
        Junction junction = junctions.get(position);
        return junction == null ? 0 : junction.held.size();
    }

    /**
     * What a junction waits with if nothing has left it for at least {@code ticks}, otherwise {@link #NO_CARGO}.
     * @param lane 0 or 1 with {@link JunctionRule#CROSSING}, otherwise ignored
     */
    public int waiting(long position, int lane, int ticks) {
        Junction junction = junctions.get(position);
        Junction.Held stuck = junction == null ? null : junction.stuck(lane, ticks);
        return stuck == null ? NO_CARGO : stuck.cargo();
    }

    /**
     * Cargo that reached the taker in the center of this belt and has not moved on by half a block, {@link #NO_CARGO} without
     * any. The taker itself is only asked when it arrives, but a queue ahead can keep it there.
     */
    public int atTaker(long position) {
        flush();
        Integer cell = cellAt.get(position);
        Line line = cell == null ? null : lineOf[cell];
        if (line == null || line.takers.length == 0 || edges.containsKey(position)) {
            return NO_CARGO;
        }
        if (line.belt.count() > 0 && line.belt.distance(0) == 0) {
            return line.belt.item(0);
        }
        return line.next != null && line.next.holdsAtStart() ? line.next.belt.item(line.next.belt.count() - 1) : NO_CARGO;
    }

    /** Adds a taker at the center of the belt. */
    public void addTaker(long position, Taker taker) {
        takers.computeIfAbsent(position, key -> new ArrayList<>(1)).add(taker);
        dirty = true;
    }

    public void removeTaker(long position, Taker taker) {
        List<Taker> here = takers.get(position);
        if (here != null && here.remove(taker) && here.isEmpty()) {
            takers.remove(position);
            forgetEdge(position);
        }
        dirty = true;
    }

    /** A belt of one block can have a feed point at one edge and a taker at the other. */
    private void forgetEdge(long position) {
        if (!takers.containsKey(position) && !feedPoints.containsKey(position)) {
            edges.remove(position);
        }
    }

    /** Call this when {@link Taker#onlyOrdered} of a taker changed. */
    public void takersChanged() {
        changes++;
    }

    /** Adds a taker at the far end of the belt. */
    public void addEdgeTaker(long position, Taker taker) {
        addEdgeTaker(position, taker, HALF_BLOCK);
    }

    /** Same, with the line extended by {@code reach} units beyond the cell. */
    public void addEdgeTaker(long position, Taker taker, int reach) {
        addTaker(position, taker);
        edges.put(position, reach);
    }

    /** Lets {@link #feed} add cargo at the start of the belt. */
    public void addEdgeFeedPoint(long position) {
        addEdgeFeedPoint(position, HALF_BLOCK);
    }

    /** Same, with the line starting {@code reach} units before the cell. */
    public void addEdgeFeedPoint(long position, int reach) {
        addFeedPoint(position);
        edges.put(position, reach);
    }

    /** Lets {@link #feed} add cargo at the center of the belt. */
    public void addFeedPoint(long position) {
        feedPoints.merge(position, 1, Integer::sum);
        dirty = true;
    }

    public void removeFeedPoint(long position) {
        feedPoints.computeIfPresent(position, (key, feeders) -> feeders > 1 ? feeders - 1 : null);
        forgetEdge(position);
        dirty = true;
    }

    /**
     * Adds a gate that lets packages through one at a time.
     * @param onBeat release packages in step with the chain after the gate, otherwise as soon as there is space
     */
    public void addGate(long position, boolean onBeat) {
        if (gates.putIfAbsent(position, new Gate(onBeat)) == null) {
            addTaker(position, GATE);
        }
    }

    /** Position of the chain behind a gate within one spacing. 0 if there is no gate. */
    public int chainPhase(long position) {
        flush();
        Gate gate = gates.get(position);
        return gate == null ? 0 : gate.phase();
    }

    /** Whether the gate holds a package. Clients do not know about it. */
    public boolean holds(long position) {
        Gate gate = gates.get(position);
        return gate != null && gate.holding;
    }

    /** Removes a gate. A held package is put back on the belt, or goes to the {@code lost} visitor. */
    public void removeGate(long position) {
        Gate gate = gates.remove(position);
        if (gate != null) {
            removeTaker(position, GATE);
            if (gate.holding) {
                if (cellAt.containsKey(position)) {
                    putAt(position, cellLength[cellAt.get(position)] / 2, gate.cargo);
                } else {
                    lost.visit(position, 0, gate.cargo);
                }
            }
        }
    }

    /** For tests. */
    public void putAt(long position, int cellDistance, int cargo) {
        List<Line> lines = linesOn(position);
        if (!lines.isEmpty()) {
            int cell = cellAt.get(position);
            Line line = lines.size() > 1 && cellDistance < cellLength[cell] / 2 ? lines.getFirst() : lines.getLast();
            line.belt.insertAt(cargo, line.distanceOf(cell, cellDistance));
            line.version++;
            changed.add(line.id);
            wake(line);
        }
    }

    /** Removes the cargo nearest to the end of the block, or returns {@link #NO_CARGO}. */
    public int take(long position) {
        Line beyond = beyondTaker(position);
        if (beyond != null) {
            int last = beyond.belt.count() - 1;
            int cargo = beyond.belt.item(last);
            beyond.belt.removeAt(last);
            beyond.version++;
            changed.add(beyond.id);
            wake(beyond);
            wake(lineOf[cellAt.get(position)]);
            return cargo;
        }
        for (Line line : linesOn(position)) {
            int item = nextOn(line, cellAt.get(position), 0);
            if (item >= 0) {
                int cargo = line.belt.item(item);
                line.belt.removeAt(item);
                line.version++;
                changed.add(line.id);
                wake(line);
                // an emptied line has nothing left to move and would not wake them
                line.upstream.forEach(this::wake);
                return cargo;
            }
        }
        return NO_CARGO;
    }

    /** Cargo on this block, nearest to the end first. */
    public int[] cargoOn(long position) {
        Line beyond = beyondTaker(position);
        int[] found = beyond == null ? new int[0] : new int[] {beyond.belt.item(beyond.belt.count() - 1)};
        for (Line line : linesOn(position)) {
            int cell = cellAt.get(position);
            for (int item = nextOn(line, cell, 0); item >= 0; item = nextOn(line, cell, item + 1)) {
                found = Arrays.copyOf(found, found.length + 1);
                found[found.length - 1] = line.belt.item(item);
            }
        }
        return found;
    }

    /** The line that starts in the center of this cell, behind a taker, if its last cargo has not left the cell yet. Otherwise null. */
    private Line beyondTaker(long position) {
        flush();
        Integer cell = cellAt.get(position);
        Line line = cell == null ? null : lineOf[cell];
        boolean ends = line != null && line.takers.length > 0 && line.cells[line.cells.length - 1] == cell && !edges.containsKey(position);
        return ends && line.next != null && !line.next.secondHalf && line.next.holdsAtStart() ? line.next : null;
    }

    private boolean startsBehindTaker(Line line) {
        for (Line up : line.upstream) {
            if (beyondTaker(pos[up.cells[up.cells.length - 1]]) == line) {
                return true;
            }
        }
        return false;
    }

    /** The lines this cell belongs to, the one ahead first. Two if a taker in its center comes right before a junction. */
    private List<Line> linesOn(long position) {
        flush();
        Integer cell = cellAt.get(position);
        Line line = cell == null ? null : lineOf[cell];
        if (line == null) {
            return List.of();
        }
        return line.next != null && line.next.secondHalf && line.next.cells[0] == cell ? List.of(line.next, line) : List.of(line);
    }

    /** Index of the first item on {@code cell}, starting at {@code from}, or -1. */
    private int nextOn(Line line, int cell, int from) {
        TransportLine belt = line.belt;
        for (int item = from; item < belt.count(); item++) {
            int onCells = belt.distance(item) - line.lead;
            // the last one can still be in the cell of a taker behind this line, see beyondTaker
            boolean before = item == belt.count() - 1 && !line.secondHalf && line.holdsAtStart() && startsBehindTaker(line);
            if (onCells >= 0 && !before && line.cells[line.cells.length - 1 - cellsBack(onCells, line.cells.length, line.offsets)] == cell) {
                return item;
            }
        }
        return -1;
    }

    /**
     * Whether {@link #feed} has space. After a change to the belts, the first question lets feeders waiting elsewhere go
     * first, so ask before taking cargo out of a store that several feeders share.
     */
    public boolean hasRoom(long position) {
        Line line = startingAt(position);
        return line != null && line.hasFeedRoom();
    }

    /** Adds cargo at a feed point. Returns false if there is no space. */
    public boolean feed(long position, int cargo) {
        Line line = startingAt(position);
        if (line == null || !line.hasFeedRoom()) {
            return false;
        }
        line.belt.insert(cargo);
        line.log(BeltEvents.FED, cargo, 0, 0);
        wake(line);
        return true;
    }

    /** Runs {@code callback} once when there is space again or the belts changed. */
    public void whenRoom(long position, Runnable callback) {
        Line line = startingAt(position);
        if (line == null) {
            callback.run();
        } else {
            line.waiters.add(callback);
            if (!line.waitingForRoom) {
                line.waitingForRoom = true;
                waitingForRoom.add(line);
            }
        }
    }

    /**
     * Moving lines call their feeders themselves. This covers feeders that wait for the right gap on an empty line,
     * which would never move.
     */
    private void askWaitingFeeders() {
        askWaitingJunctionFeeders();
        if (waitingForRoom.isEmpty()) {
            return;
        }
        // A list compacted in place instead of a hash set, which made up most of the time in the logistics benchmark.
        // Lines added by callbacks are handled in the next tick and stay behind the current ones.
        int count = waitingForRoom.size();
        int kept = 0;
        for (int i = 0; i < count; i++) {
            Line line = waitingForRoom.get(i);
            boolean stays = !line.waiters.isEmpty() && lineOf[line.cells[0]] == line;
            if (stays && line.hasFeedRoom()) {
                List<Runnable> callbacks = List.copyOf(line.waiters);
                line.waiters.clear();
                callbacks.forEach(Runnable::run);
                stays = !line.waiters.isEmpty();
            }
            if (stays) {
                waitingForRoom.set(kept++, line);
            } else {
                line.waitingForRoom = false;
            }
        }
        int added = waitingForRoom.size() - count;
        for (int i = 0; i < added; i++) {
            waitingForRoom.set(kept + i, waitingForRoom.get(count + i));
        }
        waitingForRoom.subList(kept + added, waitingForRoom.size()).clear();
    }

    private void askWaitingJunctionFeeders() {
        int count = waitingFeeders.size();
        for (int i = 0; i < count; i++) {
            Feeder feeder = waitingFeeders.get(i);
            Junction junction = junctions.get(feeder.junction);
            if (!feeder.waiters.isEmpty() && (junction == null || !junction.inlets.contains(feeder) || junction.hasRoomFor(feeder))) {
                callBack(feeder);
            }
        }
        // callbacks can append new entries
        List<Feeder> kept = new ArrayList<>(waitingFeeders.size());
        Set<Feeder> seen = new HashSet<>();
        for (Feeder feeder : waitingFeeders) {
            if (!feeder.waiters.isEmpty() && seen.add(feeder)) {
                kept.add(feeder);
            }
        }
        waitingFeeders.clear();
        waitingFeeders.addAll(kept);
    }

    Line startingAt(long position) {
        flush();
        Integer cell = cellAt.get(position);
        return cell != null && lineOf[cell] != null && lineOf[cell].cells[0] == cell ? lineOf[cell] : null;
    }

    /**
     * Call this when the taker at {@code position} can accept cargo again. Cargo that already moved past it but is
     * still in its cell is offered first.
     */
    public void wake(long position) {
        flush();
        Integer cell = cellAt.get(position);
        if (cell != null && lineOf[cell] != null) {
            Line line = lineOf[cell];
            if (line.takers.length > 0 && line.next != null && line.next.holdsAtStart()) {
                line.offerFromBeyond();
            }
            wake(line);
        }
    }

    /**
     * Runs one tick. Junction buffers are emptied first. Lines move in order from front to back, so the spacing is kept
     * between them.
     */
    public void tick() {
        flush();
        if (router != null) {
            router.update();
        }
        // junctions added during the loop are handled in the next tick
        for (int i = 0, count = holding.size(); i < count; i++) {
            holding.get(i).drain();
        }
        holding.removeIf(junction -> {
            junction.listed = !junction.held.isEmpty();
            return !junction.listed;
        });
        gates.values().forEach(Gate::release);
        ticks++;
        stepping = true;
        Line[] running = awake;
        int count = awakeCount;
        awake = spare;
        spare = running;
        awakeCount = 0;
        for (int i = 0; i < count; i++) {
            step(running[i]);
        }
        stepping = false;
        askWaitingFeeders();
    }

    private void step(Line line) {
        if (line.stepped == ticks) {
            return;
        }
        line.stepped = ticks;
        if (line.next != null && line.next.awake) {
            step(line.next);
        } else if (line.junction != null) {
            for (Line output : line.junction.outputs) {
                if (output.awake) {
                    step(output);
                }
            }
        }
        line.awake = false;
        line.logBefore = line.logged;
        line.advancing = true;
        boolean moved = line.belt.advance(line.speed, line);
        line.advancing = false;
        line.advanced = ticks;
        line.touch();
        // chains have to keep running even if empty, clients count along
        if (moved || line.belt.lastStep() > 0) {
            wake(line);
        }
        if (moved) {
            line.lastMoved = ticks;
            line.moved();
        }
    }

    public void forEachCargo(CargoVisitor visitor) {
        flush();
        for (Line line : lines) {
            line.visit((cell, distance, cargo) -> visitor.visit(pos[cell], distance, cargo));
        }
    }

    public int lineCount() {
        flush();
        return lines.size();
    }

    /** Lines that are not asleep. */
    public int awakeLines() {
        flush();
        return awakeCount;
    }

    void wake(Line line) {
        if (!line.awake) {
            line.awake = true;
            // avoid adding a line twice per tick
            if (line.listed != ticks) {
                line.listed = ticks;
                awake[awakeCount++] = line;
            }
        }
    }

    public long tickCount() {
        return ticks;
    }

    /** Returns and clears the changes since the last call. */
    public BeltTick takeTick() {
        flush();
        List<BeltTick.Events> events = new ArrayList<>(touched.size());
        for (Line line : touched) {
            BeltTick.Events told = line.drain();
            if (told != null) {
                events.add(told);
            }
        }
        touched.clear();
        BeltTick tick = new BeltTick(events, changed.toArray(), gone.toArray(), reshaped);
        changed.clear();
        gone.clear();
        reshaped = false;
        return tick;
    }

    /** Turns event logging for a segment on or off. */
    public void watch(int segment, boolean watched) {
        flush();
        Line line = lineById.get(segment);
        if (line != null) {
            line.watch(watched);
        }
    }

    public void forEachSegment(SegmentVisitor visitor) {
        flush();
        lines.forEach(line -> visitor.visit(line.id, line.positions));
    }

    /** Null if it does not exist. */
    public BeltSegment segment(int id) {
        flush();
        Line line = lineById.get(id);
        return line == null ? null : new BeltSegment(id, line.version, line.positions, line.lead, line.speed, line.belt.length(),
                line.belt.itemsInOrder(), line.belt.gapsInOrder(), line.belt.limit(), line.belt.rigid(), line.belt.travelled(),
                line.offsets == null ? BeltSegment.USUAL : line.lengths);
    }

    /** 0 if it does not exist. */
    public int version(int id) {
        flush();
        Line line = lineById.get(id);
        return line == null ? 0 : line.version;
    }

    /** 0 if it does not exist. */
    public int hash(int id) {
        flush();
        Line line = lineById.get(id);
        return line == null ? 0 : line.belt.hash();
    }

    /** Index of the cell from the end of the line at a given distance. */
    static int cellsBack(int onCells, int cells) {
        // cargo exactly between two cells belongs to the one it is entering
        return Math.min(cells - 1, Math.max(0, onCells - 1) / TransportLine.UNITS_PER_BLOCK);
    }

    /** Same for cells with different lengths ({@link #offsets}). */
    static int cellsBack(int onCells, int cells, int[] offsets) {
        if (offsets == null) {
            return cellsBack(onCells, cells);
        }
        int at = Math.max(0, onCells - 1);
        int back = 0;
        while (back < cells - 1 && offsets[back + 1] <= at) {
            back++;
        }
        return back;
    }

    /**
     * Distance from the end of the line to the end of each cell, counted from the last cell. Null if all cells have the
     * normal length, which is the common case.
     * @param lengths in travel direction
     */
    static int[] offsets(int[] lengths) {
        boolean usual = true;
        for (int length : lengths) {
            usual &= length == TransportLine.UNITS_PER_BLOCK;
        }
        if (usual) {
            return null;
        }
        int[] offsets = new int[lengths.length + 1];
        for (int back = 0; back < lengths.length; back++) {
            offsets[back + 1] = offsets[back] + lengths[lengths.length - 1 - back];
        }
        return offsets;
    }

    static int offset(int back, int[] offsets) {
        return offsets == null ? back * TransportLine.UNITS_PER_BLOCK : offsets[back];
    }

    void flush() {
        if (dirty) {
            changes++;
            new LineBuilder(this).rebuild();
            takenBack.clear();
        }
    }

    public Saved save() {
        return GraphSave.save(this);
    }

    /**
     * Loads into an empty graph. Gates have to be added before, takers and feed points afterwards.
     * @param speeds speed by position
     */
    public void load(Saved saved, LongToIntFunction speeds) {
        load(saved, speeds, position -> TransportLine.UNITS_PER_BLOCK);
    }

    /**
     * Same, for belts with custom lengths. Lengths and speeds are not part of the save.
     * @param lengths length by position
     */
    public void load(Saved saved, LongToIntFunction speeds, LongToIntFunction lengths) {
        GraphSave.load(this, saved, speeds, lengths);
    }
}
