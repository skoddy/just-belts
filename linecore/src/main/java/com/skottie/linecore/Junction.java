package com.skottie.linecore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.skottie.linecore.BeltGraph.Taker;

/**
 * Up to four inputs and outputs that share packages by a {@link JunctionRule}. Inputs and outputs can be lines, adjacent
 * junctions or cargo ports. Cargo passes straight through if possible and is held otherwise.
 * <p>Every input has its own places inside, so what waits from one never holds up another. Inputs take turns, with
 * {@link JunctionRule#PRIORITY} after the first one.
 */
final class Junction {
    private static final int NEVER = Integer.MAX_VALUE;
    /** Both lanes of a crossing. */
    private static final int BOTH = 3;
    /** Ticks after which the oldest package no longer waits for its best output. */
    private static final int PATIENCE = 40;
    /** Ticks after which a package with a destination steps aside if it cannot leave. */
    static final int ASIDE = 200;

    /** One side, kept across rebuilds. */
    static final class Side {
        final long key;
        private final int index;
        /** When cargo from here last used each output, by index. */
        private long[] served = new long[4];
        /** Tick in which the last package left that was ahead of those from here. */
        private long left;
        /** Something from here found no room since then. It may be asleep now. */
        private boolean asked;
        /** Number of the last package from here that left. The input with the lowest one is next. */
        private long turn;
        /** The input at this side that something came through last. */
        private Inlet latest;

        private Side(long key, int index) {
            this.key = key;
            this.index = index;
        }

        private long served(Side output) {
            return output.index < served.length ? served[output.index] : 0;
        }

        private void used(Side output, long when) {
            if (output.index >= served.length) {
                served = Arrays.copyOf(served, output.index + 1);
            }
            served[output.index] = when;
        }
    }

    /** Cargo inside, the side it came from and the tick it came in. */
    record Held(int cargo, Side from, long since) {
    }

    private final BeltGraph graph;
    final long pos;
    JunctionRule rule = JunctionRule.BALANCE;
    /** Input and output that go first with {@link JunctionRule#PRIORITY}. */
    long firstIn = BeltGraph.NOWHERE;
    long firstOut = BeltGraph.NOWHERE;
    /** First positions of the outputs that only get what no other one takes. */
    Set<Long> last = Set.of();
    /** How many packages a single input can fill it with. */
    int room = BeltGraph.JUNCTION_BUFFER;
    final Map<Long, Integer> filters = new HashMap<>();
    /** Whether {@link #filters} count at the moment. */
    boolean filtering = true;
    final List<Line> inputs = new ArrayList<>(1);
    /** These move before the inputs. */
    final List<Line> outputs = new ArrayList<>(3);
    final List<Inlet> inlets = new ArrayList<>(3);
    final List<Outlet> outlets = new ArrayList<>(4);
    /** Oldest first. */
    final List<Held> held = new ArrayList<>(1);
    /** Kinds that stepped aside: they wait without taking a place, so everything else can pass. Not saved. */
    private final Set<Integer> aside = new HashSet<>();
    /** Whether it is in {@link BeltGraph#holding}. */
    boolean listed;
    private long serving;
    /** Tick in which something left last. */
    private long left;
    private final List<Side> sides = new ArrayList<>(4);

    Junction(BeltGraph graph, long pos) {
        this.graph = graph;
        this.pos = pos;
    }

    Side side(long key) {
        for (Side side : sides) {
            if (side.key == key) {
                return side;
            }
        }
        Side side = new Side(key, sides.size());
        sides.add(side);
        return side;
    }

    /** How many packages can wait from one input. */
    private int capacity() {
        return rule == JunctionRule.CROSSING ? 1 : inlets.size() > 1 ? BeltGraph.JUNCTION_PLACES : room;
    }

    void setRule(JunctionRule rule, long firstIn, long firstOut) {
        this.rule = rule;
        this.firstIn = firstIn;
        this.firstOut = firstOut;
    }

    /** Prepares for a rebuild. */
    void clear() {
        inputs.clear();
        outputs.clear();
        inlets.clear();
        outlets.clear();
    }

    boolean accept(Line from, int cargo, int overshoot) {
        Side side = from.inlet.side;
        if (!isTurnOf(from) || !accept(side, cargo, from, overshoot)) {
            return false;
        }
        side.latest = from.inlet;
        return true;
    }

    /** Two belts at one side, a ramp below a level one, share its places and take turns. */
    private boolean isTurnOf(Line from) {
        if (from.inlet.side.latest == from.inlet) {
            for (Line other : inputs) {
                if (other != from && other.inlet.side == from.inlet.side && other.belt.count() > 0 && other.belt.distance(0) <= other.speed) {
                    graph.wake(other);
                    return false;
                }
            }
        }
        return true;
    }

    /** Returns false if there is no space. */
    boolean feed(Feeder feeder, int cargo) {
        return accept(feeder.side, cargo, null, 0);
    }

    private boolean accept(Side side, int cargo, Line from, int overshoot) {
        if (isRouting() && (isAside(cargo) || waiting(side) < capacity())) {
            // only now, because it comes in for sure
            cargo = graph.router.adopt(this, cargo);
        }
        // with several inputs, or cargo left from a former one, the next tick decides whose turn it is
        boolean straight = rule == JunctionRule.CROSSING ? waiting(side) == 0 : inlets.size() < 2 && !isAside(cargo) && isFree();
        return straight && pass(cargo, side, from, overshoot, true) || hold(cargo, side);
    }

    /** Whether nothing inside goes before what comes in. */
    private boolean isFree() {
        for (Held next : held) {
            if (!isAside(next.cargo)) {
                return false;
            }
        }
        return true;
    }

    /** What enters a crossing just goes straight on. */
    private boolean isRouting() {
        return graph.router != null && rule != JunctionRule.CROSSING;
    }

    private boolean isAddressed(int cargo) {
        return isRouting() && graph.router.addressed(cargo);
    }

    private boolean isAside(int cargo) {
        return !aside.isEmpty() && isRouting() && aside.contains(graph.kind(cargo));
    }

    /** Once nothing of this kind waits aside any more, the next one is like any other. */
    private void forgetAside(int cargo) {
        if (!aside.isEmpty() && held.stream().noneMatch(other -> graph.kind(other.cargo) == graph.kind(cargo))) {
            aside.remove(graph.kind(cargo));
        }
    }

    /** Takes cargo from an adjacent junction. It moves on in the next tick. */
    boolean handOver(Inlet inlet, int cargo) {
        return hold(cargo, inlet.side);
    }

    boolean hasRoomFor(Feeder feeder) {
        return waiting(feeder.side) < capacity();
    }

    /** Lanes of a crossing that cargo at this side uses, as bits. */
    private int lanes(Side side) {
        return side.key == BeltGraph.NOWHERE ? BOTH : 1 << graph.laneOf(pos, side.key);
    }

    /** Whether older cargo from {@code first} has to leave before cargo from {@code then}. */
    private boolean isAhead(Side first, Side then) {
        if (rule == JunctionRule.CROSSING) {
            return (lanes(first) & lanes(then)) != 0;
        }
        return first == then;
    }

    private boolean isInput(Side side) {
        for (Inlet inlet : inlets) {
            if (inlet.side == side) {
                return true;
            }
        }
        return false;
    }

    /** How many packages are ahead of the next one from this side. */
    private int waiting(Side from) {
        int count = 0;
        for (Held next : held) {
            if (!isAside(next.cargo) && isAhead(next.from, from)) {
                count++;
            }
        }
        return count;
    }

    /** What has to leave before anything else from this side can, null if there is nothing. */
    private Held oldest(Side from) {
        for (Held next : held) {
            if (!isAside(next.cargo) && isAhead(next.from, from)) {
                return next;
            }
        }
        return null;
    }

    /** Returns false if there is no room. */
    private boolean hold(int cargo, Side from) {
        if (isAside(cargo) || waiting(from) < capacity()) {
            stow(cargo, from);
            return true;
        }
        oldest(from).from.asked = true;
        return false;
    }

    /** Adds cargo that has to go somewhere, even beyond the usual limit. */
    void stow(int cargo, Side from) {
        held.add(new Held(cargo, from, graph.ticks));
        if (!listed) {
            listed = true;
            graph.holding.add(this);
        }
    }

    /** Lets out as much as possible. */
    void drain() {
        // what comes back through a ring meanwhile waits for the next tick
        List<Held> inside = new ArrayList<>(held);
        List<Side> sent = new ArrayList<>(1);
        for (Held next = next(inside); next != null; next = next(inside)) {
            inside.remove(next);
            next = adopted(next);
            if (pass(next.cargo, next.from, null, 0, waitsForTheBest(next))) {
                held.remove(next);
                sent.add(next.from);
                hasLeft(next.from);
                forgetAside(next.cargo);
            } else if (isAddressed(next.cargo) && !isAside(next.cargo) && graph.ticks - Math.max(next.since, next.from.left) >= ASIDE) {
                aside.add(graph.kind(next.cargo));
                wakeInputs();
            }
        }
        if (!sent.isEmpty()) {
            // only now, so an input that found no room can use every output that got free in this tick
            sent.forEach(side -> side.asked = false);
            wakeInputs();
        }
    }

    private Held adopted(Held next) {
        int cargo = isRouting() ? graph.router.adopt(this, next.cargo) : next.cargo;
        if (cargo == next.cargo) {
            return next;
        }
        Held adopted = new Held(cargo, next.from, next.since);
        held.set(held.indexOf(next), adopted);
        forgetAside(next.cargo);
        return adopted;
    }

    private void hasLeft(Side from) {
        left = graph.ticks;
        for (Side side : sides) {
            if (isAhead(from, side)) {
                side.left = graph.ticks;
            }
        }
    }

    /** Which of these leaves next, null if all have to wait for something else. */
    private Held next(List<Held> of) {
        Held best = null;
        for (Held next : of) {
            if ((isAside(next.cargo) || oldest(next.from) == next) && (best == null || goesBefore(next, best))) {
                best = next;
            }
        }
        return best;
    }

    private boolean goesBefore(Held next, Held other) {
        boolean ordered = isOrdered(next.cargo);
        return ordered == isOrdered(other.cargo) ? goesBefore(next.from, other.from) : ordered;
    }

    private boolean isOrdered(int cargo) {
        return isRouting() && graph.router.ordered(cargo);
    }

    /** What came from a side that is no input any more has the first choice, but holds up nobody. */
    private boolean goesBefore(Side input, Side other) {
        if (isInput(input) != isInput(other)) {
            return !isInput(input);
        }
        return goesFirst(input) == goesFirst(other) ? input.turn < other.turn : goesFirst(input);
    }

    private boolean goesFirst(Side input) {
        return rule == JunctionRule.PRIORITY && input.key == firstIn;
    }

    /** Until nothing more fits in here, it has waited long enough or stepped aside. */
    private boolean waitsForTheBest(Held oldest) {
        return !isAside(oldest.cargo) && !oldest.from.asked && waiting(oldest.from) < Math.max(2, capacity())
                && graph.ticks - Math.max(oldest.since, oldest.from.left) < PATIENCE;
    }

    /** What stepped aside, or the oldest package if nothing has left for this many ticks, in a crossing on this lane. Otherwise null. */
    Held stuck(int lane, int ticks) {
        boolean crossing = rule == JunctionRule.CROSSING;
        for (Held next : held) {
            if (isAside(next.cargo)) {
                return next;
            }
        }
        for (Held next : held) {
            if (!crossing || (lanes(next.from) & 1 << lane) != 0) {
                return graph.ticks - Math.max(next.since, crossing ? next.from.left : left) < ticks ? null : next;
            }
        }
        return null;
    }

    void wakeInputs() {
        for (Line input : inputs) {
            if (input.belt.count() > 0) {
                graph.wake(input);
            }
        }
    }

    /**
     * Sends cargo to the best output with room. Among equal ones the least recently used goes first, separately for each
     * input, so two inputs in step do not each get an output of their own.
     * @param bestOnly not to one that comes after another, even if that one is full
     */
    private boolean pass(int cargo, Side input, Line from, int overshoot, boolean bestOnly) {
        int count = outlets.size();
        boolean named = rule == JunctionRule.BALANCE && named(cargo);
        int limit = NEVER;
        // at most four outputs, so just pick the best untried one each time
        int tried = 0;
        for (int round = 0; round < count; round++) {
            Outlet pick = null;
            int picked = 0;
            int best = NEVER;
            for (int index = 0; index < count; index++) {
                Outlet output = outlets.get(index);
                int rank = (tried & 1 << index) != 0 ? NEVER : rank(output, cargo, input, named);
                if (rank != NEVER && (rank < best || rank == best && input.served(output.turn) < input.served(pick.turn))) {
                    pick = output;
                    picked = index;
                    best = rank;
                }
            }
            if (pick == null || best > limit) {
                return false;
            }
            if (bestOnly) {
                limit = best;
            }
            tried |= 1 << picked;
            if (pick.send(cargo, from, overshoot)) {
                input.used(pick.turn, ++serving);
                input.turn = serving;
                return true;
            }
        }
        return false;
    }

    private boolean names(Outlet output, int cargo) {
        Integer filter = filtering ? filters.get(output.side.key) : null;
        return filter != null && graph.matcher.matches(filter, cargo);
    }

    /** Whether the filter of any output names it. */
    private boolean named(int cargo) {
        for (Outlet output : outlets) {
            if (names(output, cargo) && isOpen(output)) {
                return true;
            }
        }
        return false;
    }

    /** Whether usual packages may use it. */
    private boolean isOpen(Outlet output) {
        return graph.router == null || graph.router.open(this, output);
    }

    /**
     * Order in which an output is tried, {@link #NEVER} if it may not take the cargo.
     * @param named whether cargo may only use outputs whose filter names it
     */
    private int rank(Outlet output, int cargo, Side input, boolean named) {
        if (rule == JunctionRule.CROSSING) {
            return (lanes(output.side) & lanes(input)) != 0 && (output.side != input || !leadsAcross(input)) ? 0 : NEVER;
        }
        boolean names = names(output, cargo);
        if (!names && filtering && filters.containsKey(output.side.key)) {
            return NEVER;
        }
        if (isAddressed(cargo)) {
            // the shortest way first
            int way = graph.router.way(this, output, cargo);
            return way < 0 ? NEVER : way;
        }
        if (!isOpen(output)) {
            return NEVER;
        }
        int late = last.contains(output.turn.key) ? 2 : 1;
        if (rule == JunctionRule.BALANCE) {
            return names == named ? late : NEVER;
        }
        return (names ? 0 : 3) + (output.side.key == firstOut ? 0 : late);
    }

    /** Whether the other side of this lane is an output. If not, the lane was turned round and its cargo goes back. */
    private boolean leadsAcross(Side input) {
        for (Outlet output : outlets) {
            if (output.side != input && (lanes(output.side) & lanes(input)) != 0) {
                return true;
            }
        }
        return false;
    }

    static class Inlet {
        Side side;

        Inlet(Side side) {
            this.side = side;
        }
    }

    /** A cargo port ({@link BeltGraph#addJunctionFeeder}). Waits while it has a callback. */
    static final class Feeder extends Inlet {
        final long junction;
        final long key;
        final List<Runnable> waiters = new ArrayList<>(1);

        /** Gets its side with the next rebuild. */
        Feeder(long junction, long key) {
            super(null);
            this.junction = junction;
            this.key = key;
        }
    }

    abstract static class Outlet {
        final Side side;
        /** Keeps its turns apart from those of another output at the same side, a ramp below a belt. */
        final Side turn;

        Outlet(Side side, Side turn) {
            this.side = side;
            this.turn = turn;
        }

        /**
         * Returns false if there is no space.
         * @param from      line the cargo comes from, null if it comes from the buffer or a feeder
         * @param overshoot distance already moved beyond the junction's center in this tick
         */
        abstract boolean send(int cargo, Line from, int overshoot);
    }

    static final class LineOutlet extends Outlet {
        final Line line;

        LineOutlet(Side side, Side turn, Line line) {
            super(side, turn);
            this.line = line;
        }

        @Override
        boolean send(int cargo, Line from, int overshoot) {
            if (!line.belt.canInsert()) {
                return false;
            }
            if (from == null) {
                line.receiveStanding(cargo);
            } else {
                line.receiveFrom(from, cargo, overshoot);
            }
            return true;
        }
    }

    /** An adjacent junction. */
    static final class JunctionOutlet extends Outlet {
        final Junction target;
        final Inlet inlet;

        JunctionOutlet(Side side, Junction target, Inlet inlet) {
            super(side, side);
            this.target = target;
            this.inlet = inlet;
        }

        @Override
        boolean send(int cargo, Line from, int overshoot) {
            return target.handOver(inlet, cargo);
        }
    }

    /** A cargo port ({@link BeltGraph#addJunctionTaker}). */
    static final class TakerOutlet extends Outlet {
        final Taker taker;

        TakerOutlet(Side side, Taker taker) {
            super(side, side);
            this.taker = taker;
        }

        @Override
        boolean send(int cargo, Line from, int overshoot) {
            return taker.ready(cargo) && taker.take(cargo);
        }
    }
}
