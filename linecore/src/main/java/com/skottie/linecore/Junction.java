package com.skottie.linecore;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.skottie.linecore.BeltGraph.Taker;

/**
 * A splitter (one input, up to three outputs) or merger (up to three inputs, one output). Inputs and outputs can be
 * lines, adjacent junctions or cargo ports. Cargo passes straight through if possible and is buffered otherwise.
 * <p>Inputs take turns: one is only accepted if no input before it is waiting. This way a fast belt cannot block a slow
 * one.
 */
final class Junction {
    private final BeltGraph graph;
    final long pos;
    final int capacity;
    final Map<Long, Integer> filters = new HashMap<>();
    final List<Line> inputs = new ArrayList<>(1);
    /** These move before the inputs. */
    final List<Line> outputs = new ArrayList<>(3);
    final List<Inlet> inlets = new ArrayList<>(3);
    final List<Outlet> outlets = new ArrayList<>(3);
    final ArrayDeque<Integer> buffer;
    /** Whether it is in {@link BeltGraph#holding}. */
    boolean listed;
    int nextInput;
    /** When each output was last used, same order as {@link #outlets}. */
    long[] served = new long[3];
    long serving;
    /** Keeps {@link #served} across rebuilds, by output key. */
    private final Map<Long, Long> servedByKey = new HashMap<>(4);

    Junction(BeltGraph graph, long pos, int capacity) {
        this.graph = graph;
        this.pos = pos;
        this.capacity = capacity;
        buffer = new ArrayDeque<>(capacity);
    }

    boolean merges() {
        return capacity == BeltGraph.MERGER_BUFFER;
    }

    /** Prepares for a rebuild. The turn order is kept for {@link #restoreTurns}. */
    void clear() {
        for (int index = 0; index < outlets.size() && index < served.length; index++) {
            servedByKey.put(outlets.get(index).key(), served[index]);
        }
        inputs.clear();
        outputs.clear();
        inlets.clear();
        outlets.clear();
        Arrays.fill(served, 0);
    }

    /** Restores the turn order after a rebuild. New outputs go first. */
    void restoreTurns() {
        if (served.length < outlets.size()) {
            served = Arrays.copyOf(served, outlets.size());
        }
        for (int index = 0; index < outlets.size(); index++) {
            served[index] = servedByKey.getOrDefault(outlets.get(index).key(), 0L);
        }
        servedByKey.clear();
    }

    boolean accept(Line from, int cargo, int overshoot) {
        if (!turnOf(from.inlet)) {
            return false;
        }
        if (buffer.isEmpty() && pass(cargo, from, overshoot) || hold(cargo)) {
            took(from.inlet);
            return true;
        }
        return false;
    }

    /** Returns false if there is no space or it is not this feeder's turn. */
    boolean feed(Feeder feeder, int cargo) {
        if (!turnOf(feeder)) {
            return false;
        }
        if (buffer.isEmpty() && pass(cargo, null, 0) || hold(cargo)) {
            took(feeder);
            return true;
        }
        return false;
    }

    boolean hasRoomFor(Feeder feeder) {
        return buffer.size() < capacity && turnOf(feeder);
    }

    /** Whether no other input with waiting cargo comes first. That input is woken up. */
    boolean turnOf(Inlet from) {
        int count = inlets.size();
        for (int i = 0; i < count; i++) {
            Inlet input = inlets.get((nextInput + i) % count);
            if (input == from) {
                return true;
            }
            if (input.waits()) {
                input.nudge();
                return false;
            }
        }
        return true;
    }

    /** Moves the turn to the next input. */
    void took(Inlet from) {
        int index = inlets.indexOf(from);
        if (index >= 0) {
            nextInput = (index + 1) % inlets.size();
        }
        for (Inlet input : inlets) {
            if (input != from) {
                input.nudge();
            }
        }
    }

    /** Returns false if the buffer is full. */
    boolean hold(int cargo) {
        if (buffer.size() == capacity) {
            return false;
        }
        if (!listed) {
            listed = true;
            graph.holding.add(this);
        }
        buffer.add(cargo);
        return true;
    }

    /** Empties the buffer as far as possible, oldest first. */
    void drain() {
        while (!buffer.isEmpty() && pass(buffer.peek(), null, 0)) {
            buffer.poll();
            for (Line input : inputs) {
                if (input.belt.count() > 0) {
                    graph.wake(input);
                }
            }
        }
    }

    /**
     * Sends cargo to an output with a matching filter, or if there is none, to one without a filter. The least recently
     * used output goes first, full ones are skipped.
     */
    boolean pass(int cargo, Line from, int overshoot) {
        int count = outlets.size();
        if (served.length < count) {
            served = Arrays.copyOf(served, count);
        }
        boolean matched = false;
        for (Outlet output : outlets) {
            Integer filter = filters.get(output.key());
            if (filter != null && graph.matcher.matches(filter, cargo)) {
                matched = true;
                break;
            }
        }
        return send(cargo, from, overshoot, matched);
    }

    /** @param matched true to use only outputs with a matching filter, false for those without one */
    private boolean send(int cargo, Line from, int overshoot, boolean matched) {
        int count = outlets.size();
        // at most three outputs, so just pick the oldest untried one each time
        int tried = 0;
        for (int round = 0; round < count; round++) {
            int pick = -1;
            for (int index = 0; index < count; index++) {
                if ((tried & 1 << index) != 0 || !may(outlets.get(index), cargo, matched)) {
                    continue;
                }
                if (pick < 0 || served[index] < served[pick]) {
                    pick = index;
                }
            }
            if (pick < 0) {
                return false;
            }
            tried |= 1 << pick;
            if (outlets.get(pick).send(cargo, from, overshoot)) {
                served[pick] = ++serving;
                return true;
            }
        }
        return false;
    }

    private boolean may(Outlet output, int cargo, boolean matched) {
        Integer filter = filters.get(output.key());
        return matched ? filter != null && graph.matcher.matches(filter, cargo) : filter == null;
    }

    abstract static class Inlet {
        /** Whether it has cargo ready. */
        abstract boolean waits();

        /** Another input was served, try again. */
        void nudge() {
        }
    }

    static final class LineInlet extends Inlet {
        final Line line;

        LineInlet(Line line) {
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

        JunctionInlet(Junction source) {
            this.source = source;
        }

        @Override
        boolean waits() {
            return !source.buffer.isEmpty();
        }
    }

    /** A cargo port ({@link BeltGraph#addJunctionFeeder}). Waits while it has a callback. */
    static final class Feeder extends Inlet {
        final long junction;
        final long side;
        final List<Runnable> waiters = new ArrayList<>(1);

        Feeder(long junction, long side) {
            this.junction = junction;
            this.side = side;
        }

        @Override
        boolean waits() {
            return !waiters.isEmpty();
        }
    }

    abstract static class Outlet {
        /** Position used in filters. */
        abstract long key();

        /**
         * Returns false if there is no space.
         * @param from      line the cargo comes from, null if it comes from the buffer or a feeder
         * @param overshoot distance already moved beyond the junction's center in this tick
         */
        abstract boolean send(int cargo, Line from, int overshoot);
    }

    static final class LineOutlet extends Outlet {
        final Line line;
        private final long key;

        LineOutlet(Line line, long key) {
            this.line = line;
            this.key = key;
        }

        @Override
        long key() {
            return key;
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

        JunctionOutlet(Junction target, JunctionInlet inlet) {
            this.target = target;
            this.inlet = inlet;
        }

        @Override
        long key() {
            return target.pos;
        }

        @Override
        boolean send(int cargo, Line from, int overshoot) {
            if (target.buffer.size() == target.capacity || !target.turnOf(inlet) || !target.hold(cargo)) {
                return false;
            }
            target.took(inlet);
            return true;
        }
    }

    /** A cargo port ({@link BeltGraph#addJunctionTaker}). */
    static final class TakerOutlet extends Outlet {
        final long side;
        final Taker taker;

        TakerOutlet(long side, Taker taker) {
            this.side = side;
            this.taker = taker;
        }

        @Override
        long key() {
            return side;
        }

        @Override
        boolean send(int cargo, Line from, int overshoot) {
            return taker.ready(cargo) && taker.take(cargo);
        }
    }
}
