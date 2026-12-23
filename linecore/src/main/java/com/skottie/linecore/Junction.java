package com.skottie.linecore;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.skottie.linecore.BeltGraph.Taker;

/**
 * Up to four inputs and outputs that share packages by a {@link JunctionRule}. Inputs and outputs can be lines, adjacent
 * junctions or cargo ports. Cargo passes straight through if possible and is held otherwise.
 * <p>Inputs take turns: one is only accepted if no input before it is waiting. This way a fast belt cannot block a slow
 * one.
 */
final class Junction {
    private static final int NEVER = Integer.MAX_VALUE;
    /** Both lanes of a crossing. Without one, everything uses both. */
    private static final int BOTH = 3;
    /** Ticks after which the oldest package no longer waits for its best output. */
    private static final int PATIENCE = 40;
    /** How many junctions in a row make room for each other in one tick. */
    private static final int CHAIN = 64;

    /** One side, kept across rebuilds. */
    static final class Side {
        final long key;
        private final int index;
        /** When cargo from here last used each output, by index. */
        private long[] served = new long[4];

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
    /** How many packages one input can fill it with. */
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
    final ArrayDeque<Held> held = new ArrayDeque<>();
    /** Whether it is in {@link BeltGraph#holding}. */
    boolean listed;
    private int nextInput;
    private long serving;
    /** While something is on its way out. In a ring of junctions the way can lead back here. */
    private boolean sending;
    /** Something asked for the place of the oldest since the last one left, in vain. It may be asleep now. */
    private boolean asked;
    /** Tick in which something left last, by lane. */
    private final long[] left = new long[2];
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

    /** With several inputs only one, so what waits in here never outweighs their turns. */
    private int capacity() {
        return inlets.size() > 1 ? 1 : room;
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
        return accept(from.inlet, cargo, from, overshoot);
    }

    /** Returns false if there is no space or it is not this feeder's turn. */
    boolean feed(Feeder feeder, int cargo) {
        return accept(feeder, cargo, null, 0);
    }

    private boolean accept(Inlet inlet, int cargo, Line from, int overshoot) {
        if (!turnOf(inlet)) {
            return false;
        }
        if (nothingAhead(inlet.side) && pass(cargo, inlet.side, from, overshoot, true) || hold(cargo, inlet.side)) {
            took(inlet);
            return true;
        }
        return false;
    }

    /** Takes cargo from an adjacent junction. It moves on in the next tick. */
    boolean handOver(Inlet inlet, int cargo) {
        if (!hasRoom(inlet.side) && !ranked() || !turnOf(inlet) || !hold(cargo, inlet.side)) {
            return false;
        }
        took(inlet);
        return true;
    }

    boolean hasRoomFor(Feeder feeder) {
        return hasRoom(feeder.side) && turnOf(feeder);
    }

    /** Lanes that cargo at this side uses, as bits. */
    private int lanes(Side side) {
        return rule != JunctionRule.CROSSING || side.key == BeltGraph.NOWHERE ? BOTH : 1 << graph.laneOf(pos, side.key);
    }

    private boolean nothingAhead(Side from) {
        return oldest(lanes(from)) == null;
    }

    private boolean hasRoom(Side from) {
        return rule == JunctionRule.CROSSING ? nothingAhead(from) : held.size() < capacity();
    }

    /** Whether no other input with waiting cargo comes first. That input is woken up. */
    boolean turnOf(Inlet from) {
        int rank = rank(from);
        int count = inlets.size();
        for (Inlet input : inlets) {
            if (rank(input) < rank && input.waits()) {
                input.goesFirst();
                return false;
            }
        }
        for (int i = 0; i < count; i++) {
            Inlet input = inlets.get((nextInput + i) % count);
            if (input == from) {
                return true;
            }
            if (rank(input) == rank && (lanes(input.side) & lanes(from.side)) != 0 && input.waits()) {
                input.goesFirst();
                return false;
            }
        }
        return true;
    }

    private int rank(Inlet input) {
        return rule == JunctionRule.PRIORITY && input.side.key != firstIn ? 1 : 0;
    }

    /** Moves the turn to the next input. One that goes first anyway leaves the others' turns alone. */
    void took(Inlet from) {
        int index = inlets.indexOf(from);
        if (index >= 0 && (rule != JunctionRule.PRIORITY || rank(from) > 0)) {
            nextInput = (index + 1) % inlets.size();
        }
        for (Inlet input : inlets) {
            if (input != from) {
                input.nudge();
            }
        }
    }

    /** Returns false if there is no room. */
    private boolean hold(int cargo, Side from) {
        if (hasRoom(from)) {
            stow(cargo, from);
            return true;
        }
        if (!makeRoom()) {
            return false;
        }
        stow(cargo, from);
        wakeBeside();
        return true;
    }

    /** Whether some outputs come after others. */
    private boolean ranked() {
        return rule == JunctionRule.PRIORITY || !last.isEmpty();
    }

    /** The oldest goes on to a later output when nothing more fits in here. */
    private boolean makeRoom() {
        if (sending || graph.sending == CHAIN || !ranked() || held.size() != capacity()) {
            return false;
        }
        if (!letOut(held.peek(), false)) {
            asked = true;
            return false;
        }
        held.poll();
        return true;
    }

    private boolean letOut(Held next, boolean bestOnly) {
        sending = true;
        graph.sending++;
        boolean sent = pass(next.cargo, next.from, null, 0, bestOnly);
        graph.sending--;
        sending = false;
        if (!sent) {
            return false;
        }
        asked = false;
        for (int lane = 0; lane < left.length; lane++) {
            if ((lanes(next.from) & 1 << lane) != 0) {
                left[lane] = graph.ticks;
            }
        }
        return true;
    }

    /** Adds cargo that has to go somewhere, even beyond the usual limit. */
    void stow(int cargo, Side from) {
        held.add(new Held(cargo, from, graph.ticks));
        if (!listed) {
            listed = true;
            graph.holding.add(this);
        }
    }

    /** Lets out as much as possible, oldest first. */
    void drain() {
        boolean sent = false;
        int blocked = 0;
        for (Iterator<Held> waiting = held.iterator(); waiting.hasNext() && blocked != BOTH;) {
            Held next = waiting.next();
            int lanes = lanes(next.from);
            if ((blocked & lanes) == 0 && letOut(next, waitsForTheBest())) {
                waiting.remove();
                wakeInputs();
                sent = true;
            } else {
                blocked |= lanes;
            }
        }
        // something else may have come in through a ring meanwhile, so the number inside says nothing
        if (sent) {
            wakeBeside();
        }
    }

    /**
     * Until nothing more fits in here or the oldest has waited long enough. With several inputs there is only one place, so
     * being full is not enough, one of them has to ask for it ({@link #makeRoom}).
     */
    private boolean waitsForTheBest() {
        return !asked && held.size() < Math.max(2, capacity()) && waited(0) < PATIENCE;
    }

    /** How long the oldest package on this lane has been the oldest, 0 if there is none. */
    long waited(int lane) {
        Held oldest = oldest(1 << lane);
        return oldest == null ? 0 : graph.ticks - Math.max(oldest.since, left[lane]);
    }

    /** What waits in here the longest and uses one of these lanes, null if there is nothing. */
    Held oldest(int lanes) {
        for (Held cargo : held) {
            if ((lanes(cargo.from) & lanes) != 0) {
                return cargo;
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

    /** Wakes belts into adjacent junctions that let cargo from here go first, if it no longer goes there. */
    void wakeBeside() {
        for (Outlet output : outlets) {
            if (output instanceof JunctionOutlet beside && beside.inlet.wentFirst && !offers(beside)) {
                beside.inlet.wentFirst = false;
                beside.target.wakeInputs();
            }
        }
    }

    /**
     * Sends cargo to the best output with room. Among equal ones the least recently used goes first, separately for each
     * input, so two inputs in step do not each get an output of their own.
     * @param bestOnly not to one that comes after another, even if that one is full
     */
    boolean pass(int cargo, Side input, Line from, int overshoot, boolean bestOnly) {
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
            if (names(output, cargo)) {
                return true;
            }
        }
        return false;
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

    /** Whether the next package to leave is meant for {@code output}. */
    boolean offers(Outlet output) {
        Held next = oldest(lanes(output.side));
        if (next == null) {
            return false;
        }
        int rank = rank(output, next.cargo, next.from, rule == JunctionRule.BALANCE && named(next.cargo));
        return rank != NEVER && !(waitsForTheBest() && outlets.stream().anyMatch(other -> rank(other, next.cargo, next.from, false) < rank));
    }

    abstract static class Inlet {
        Side side;

        /** Whether it has cargo ready. */
        abstract boolean waits();

        /** Another input was served, try again. */
        void nudge() {
        }

        /** Another input was turned away because of this one. */
        void goesFirst() {
            nudge();
        }
    }

    static final class LineInlet extends Inlet {
        final Line line;

        LineInlet(Side side, Line line) {
            this.side = side;
            this.line = line;
        }

        @Override
        boolean waits() {
            return line.speed > 0 && line.belt.count() > 0 && line.belt.distance(0) <= line.speed;
        }

        @Override
        void nudge() {
            if (line.belt.count() > 0) {
                line.graph.wake(line);
            }
        }
    }

    /** An adjacent junction ({@link BeltGraph#setLinks}). */
    static final class JunctionInlet extends Inlet {
        final Junction source;
        JunctionOutlet outlet;
        /** Whether another input was turned away because of this one. That one may be asleep now. */
        boolean wentFirst;

        JunctionInlet(Side side, Junction source) {
            this.side = side;
            this.source = source;
        }

        @Override
        boolean waits() {
            return source.offers(outlet);
        }

        @Override
        void goesFirst() {
            wentFirst = true;
        }
    }

    /** A cargo port ({@link BeltGraph#addJunctionFeeder}). Waits while it has a callback. */
    static final class Feeder extends Inlet {
        final long junction;
        final long key;
        final List<Runnable> waiters = new ArrayList<>(1);

        Feeder(long junction, long key) {
            this.junction = junction;
            this.key = key;
        }

        @Override
        boolean waits() {
            return !waiters.isEmpty();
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
                line.receive(cargo, overshoot - from.stillToMove(line), from.speed);
            }
            return true;
        }
    }

    /** An adjacent junction. */
    static final class JunctionOutlet extends Outlet {
        final Junction target;
        final JunctionInlet inlet;

        JunctionOutlet(Side side, Junction target, JunctionInlet inlet) {
            super(side, side);
            this.target = target;
            this.inlet = inlet;
            inlet.outlet = this;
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
