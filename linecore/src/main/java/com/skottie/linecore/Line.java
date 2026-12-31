package com.skottie.linecore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.skottie.linecore.BeltGraph.CellVisitor;
import com.skottie.linecore.BeltGraph.Taker;
import com.skottie.linecore.Junction.Inlet;

import static com.skottie.linecore.BeltGraph.BEAT_REACH;
import static com.skottie.linecore.BeltGraph.END_MARGIN;
import static com.skottie.linecore.BeltGraph.HALF_BLOCK;
import static com.skottie.linecore.BeltGraph.cellsBack;
import static com.skottie.linecore.BeltGraph.offset;

/** Cells that move as one line. */
final class Line implements TransportLine.Sink {
    final BeltGraph graph;
    final TransportLine belt;
    /** In travel direction. */
    final int[] cells;
    /** How far the line extends beyond its last cell, can be negative ({@link BeltGraph#lead}). */
    final int lead;
    /** Units per tick. */
    final int speed;
    final long[] positions;
    /** At the time the line was built. */
    final int[] lengths;
    /** See {@link BeltGraph#offsets}. */
    final int[] offsets;
    final List<Line> upstream = new ArrayList<>(1);
    /** Callbacks waiting for space at the start. */
    final List<Runnable> waiters = new ArrayList<>(0);
    /** Whether it is in {@link BeltGraph#waitingForRoom}. */
    boolean waitingForRoom;
    /** First tick with free space but bad alignment, or -1 ({@link #hasFeedRoom}). */
    long offBeatSince = -1;
    /** Last tick a feeder asked for space. */
    long askedAt = -1;
    Taker[] takers = new Taker[0];
    Line next;
    Junction junction;
    /** This line as an input of {@link #junction}. */
    Inlet inlet;
    /** Gate at the end. */
    Gate gate;
    /** Whether it only leads from a taker in the center of its cell to the junction that follows. */
    boolean secondHalf;
    /** Lines forming a loop with this one, or null. */
    Line[] ring;
    boolean awake;
    /** Tick in which it was last processed. In a loop this can be before the lines ahead have moved. */
    long stepped;
    /** Tick in which its cargo last moved. */
    long advanced;
    /** Tick in which it was last scheduled, or -1. */
    long listed = -1;
    /** Last tick with movement, or -1. */
    long lastMoved = -1;
    /** Tick in which a package last left at the end. */
    long left = -1;
    /** Since when the first package is at {@link #frontDistance}, see {@link #look}. */
    private long frontSince;
    private int frontDistance = -1;
    /** Segment id, -1 before the first rebuild. */
    int id = -1;
    int version;
    boolean watched;
    /** Reserve last sent to clients. */
    int reserveSent;
    boolean touched;
    boolean advancing;
    /** Events since the last {@link #takeTick}: type, cargo, overshoot, way. */
    int[] log = new int[0];
    int logged;
    /** Entries before this index happened before the line moved. */
    int logBefore;
    /** Packages that left since the last {@link #takeTick}. */
    int exits;

    Line(BeltGraph graph, TransportLine belt, int[] cells, int lead, int speed) {
        this.graph = graph;
        this.belt = belt;
        this.cells = cells;
        this.lead = lead;
        this.speed = speed;
        positions = new long[cells.length];
        lengths = new int[cells.length];
        for (int i = 0; i < cells.length; i++) {
            positions[i] = graph.pos[cells[i]];
            lengths[i] = graph.cellLength[cells[i]];
        }
        offsets = BeltGraph.offsets(lengths);
    }

    int lengthOf(int cell) {
        if (offsets == null) {
            return TransportLine.UNITS_PER_BLOCK;
        }
        int at = 0;
        while (cells[at] != cell) {
            at++;
        }
        return lengths[at];
    }

    boolean sameAs(Line other) {
        return lead == other.lead && speed == other.speed && belt.length() == other.belt.length() && Arrays.equals(positions, other.positions)
                && belt.rigid() == other.belt.rigid() && belt.sameCargo(other.belt);
    }

    void takeOver(Line old) {
        id = old.id;
        version = old.version;
        watched = old.watched;
        reserveSent = old.reserveSent;
        log = old.log;
        logged = old.logged;
        logBefore = old.logBefore;
        exits = old.exits;
    }

    /** Goes on from the line that started here before a rebuild. */
    void keepFront(Line old) {
        left = old.left;
        frontSince = old.frontSince;
        frontDistance = old.frontDistance;
    }

    /** Notes whether the first package has moved. The next one can be in the same place, so what left counts too. */
    void look(long before) {
        if (belt.count() == 0 || belt.distance(0) != frontDistance || left > before) {
            frontDistance = belt.count() == 0 ? -1 : belt.distance(0);
            frontSince = graph.ticks;
        }
    }

    /** Whether the first package had not moved for this long at the last {@link #look}. */
    boolean stands(int ticks) {
        return belt.count() > 0 && graph.ticks - frontSince >= ticks;
    }

    void watch(boolean on) {
        watched = on;
        reserveSent = belt.limit();
        logged = 0;
        logBefore = 0;
        exits = 0;
    }

    void touch() {
        if (watched && !touched) {
            touched = true;
            graph.touched.add(this);
        }
    }

    void log(int type, int cargo, int overshoot, int way) {
        if (watched) {
            if (logged == log.length) {
                log = Arrays.copyOf(log, Math.max(8, logged * 2));
            }
            log[logged++] = type;
            log[logged++] = cargo;
            log[logged++] = overshoot;
            log[logged++] = way;
            touch();
        }
    }

    /** Returns and clears the logged events, null if there are none. */
    BeltTick.Events drain() {
        touched = false;
        if (belt.limit() == reserveSent && exits == 0 && logged == 0) {
            return null;
        }
        BeltBundle.Ints before = new BeltBundle.Ints();
        BeltBundle.Ints after = new BeltBundle.Ints();
        if (belt.limit() != reserveSent) {
            reserveSent = belt.limit();
            before.add(BeltEvents.head(id, BeltEvents.RESERVE));
            before.add(reserveSent);
        }
        if (exits > 0) {
            before.add(BeltEvents.head(id, BeltEvents.EXITS));
            before.add(exits);
        }
        for (int i = 0; i < logged; i += 4) {
            int type = log[i];
            // the order does not matter for a line that did not move in this tick
            BeltBundle.Ints list = i < logBefore || type == BeltEvents.HANDED_TO_ITSELF ? before : after;
            list.add(BeltEvents.head(id, type));
            list.add(log[i + 1]);
            if (type != BeltEvents.FED && type != BeltEvents.TAKEN_AT_START
                    && type != BeltEvents.FRONT_PARTED) {
                list.add(BeltEvents.zigzag(log[i + 2]));
            }
            if (type == BeltEvents.HANDED) {
                list.add(log[i + 3]);
            }
        }
        logged = 0;
        logBefore = 0;
        exits = 0;
        return new BeltTick.Events(id, before.toArray(), after.toArray());
    }

    /**
     * Takes cargo from the end of another line. It moves the rest of the tick at this line's speed, otherwise a short slow belt
     * after a fast one would carry more than its share.
     */
    void receiveFrom(Line before, int cargo, int overshoot) {
        int beyond = before.speed == speed ? overshoot : overshoot * speed / Math.max(1, before.speed);
        receive(cargo, beyond - before.stillToMove(this), before.speed - overshoot + beyond);
    }

    /** @param way distance the cargo moved in this tick */
    private void receive(int cargo, int overshoot, int way) {
        belt.insert(cargo, overshoot, way);
        log(advancing ? BeltEvents.HANDED_TO_ITSELF : BeltEvents.HANDED, cargo, overshoot, way);
        graph.wake(this);
    }

    /**
     * Adds cargo from a buffer, feeder or gate at the start. It has not moved yet in this tick, so it is sent as {@link
     * BeltEvents#FED}. Otherwise the client would draw it one step too far ahead.
     */
    void receiveStanding(int cargo) {
        belt.insert(cargo, 0, 0);
        log(advancing ? BeltEvents.HANDED_TO_ITSELF : BeltEvents.FED, cargo, 0, 0);
        graph.wake(this);
    }

    @Override
    public boolean accept(int cargo, int overshoot) {
        if (!offer(cargo, overshoot)) {
            return false;
        }
        left = graph.ticks;
        if (watched) {
            exits++;
        }
        return true;
    }

    private boolean offer(int cargo, int overshoot) {
        for (Taker taker : takers) {
            if (taker.take(cargo)) {
                return true;
            }
        }
        if (heldBack() || part(cargo)) {
            return false;
        }
        if (junction != null) {
            return junction.accept(this, cargo, overshoot);
        }
        if (gate != null) {
            return gate.hold(cargo, graph.ticks);
        }
        if (next != null && next.belt.canInsert() && !(takers.length > 0 && next.standsFull())) {
            next.receiveFrom(this, cargo, overshoot);
            return true;
        }
        return false;
    }

    /**
     * Whether a feeder may add cargo. Queued cargo from the belt behind goes first, and a loop always keeps one gap,
     * otherwise it would lock up. The feeder also waits for the right alignment ({@link #onTheBeat}), but no longer
     * than one spacing, since that may never occur.
     */
    boolean hasFeedRoom() {
        boolean asked = askedAt == graph.ticks - 1 || askedAt == graph.ticks;
        askedAt = graph.ticks;
        if (!(belt.canInsert() && !queueBehind() && (ring == null || ringHasGap()))) {
            offBeatSince = -1;
            return false;
        }
        if (onTheBeat()) {
            offBeatSince = -1;
            return true;
        }
        if (offBeatSince < 0 || !asked) {
            offBeatSince = graph.ticks;
        }
        return graph.ticks - offBeatSince >= TransportLine.ITEM_SPACING / speed;
    }

    /**
     * Whether new cargo would keep a multiple of the item spacing to the moving cargo before and after it, across
     * several lines if needed. Without this, feeders leave gaps too small to fill, which costs throughput. Lines move
     * one after another, so remaining movement in this tick is included.
     */
    private boolean onTheBeat() {
        int own = stepsYet(this);
        int ahead = 0;
        Line line = this;
        for (int hop = 0; hop < BEAT_REACH && line != null; hop++) {
            if (line.belt.count() > 0) {
                int gap = ahead + line.belt.length() - line.belt.tailDistance() + stepsYet(line) - own;
                if (line.awake && gap % TransportLine.ITEM_SPACING != 0) {
                    return false;
                }
                break;
            }
            ahead += line.belt.length();
            line = line.junction == null && line.gate == null ? line.next : null;
        }
        return beatBehind(this, 0, own, 0);
    }

    /** Distance {@code line} will still move in this tick. */
    private int stepsYet(Line line) {
        return graph.stepping && line.awake && line.stepped != graph.ticks && line.listed == graph.ticks - 1 ? line.speed : 0;
    }

    /** Same check for the nearest moving cargo behind. */
    private boolean beatBehind(Line line, int behind, int own, int hops) {
        if (hops >= BEAT_REACH) {
            return true;
        }
        for (Line up : line.upstream) {
            if (up == this || up == line) {
                continue;
            }
            if (up.belt.count() > 0) {
                int gap = behind + up.belt.distance(0) + own - stepsYet(up);
                if (up.awake && gap % TransportLine.ITEM_SPACING != 0) {
                    return false;
                }
            } else if (!beatBehind(up, behind + up.belt.length(), own, hops + 1)) {
                return false;
            }
        }
        return true;
    }

    private boolean ringHasGap() {
        int cargo = 0;
        int length = 0;
        for (Line line : ring) {
            cargo += line.belt.count();
            length += line.belt.length();
        }
        return (cargo + 1) * TransportLine.ITEM_SPACING < length;
    }

    /**
     * Whether the line is stopped and full up to its start. Cargo must not be handed over then, because it would stop
     * next to the taker without being offered to it.
     */
    boolean standsFull() {
        boolean stands = lastMoved != graph.ticks && (stepped == graph.ticks || !awake);
        return stands && belt.count() > 0 && belt.length() - belt.tailDistance() < 2 * TransportLine.ITEM_SPACING;
    }

    /**
     * Distance a line will still move in this tick. Subtracted from cargo handed over to it, which would otherwise move
     * twice.
     */
    int stillToMove(Line line) {
        return line.awake && line.advanced != graph.ticks ? line.speed : 0;
    }

    boolean queuedAtTheEnd() {
        // a gap in moving traffic can be used by a feeder, only a stopped queue goes first
        return belt.count() > 0 && (belt.distance(0) < TransportLine.ITEM_SPACING || belt.distance(0) == TransportLine.ITEM_SPACING && !awake);
    }

    private boolean queueBehind() {
        for (Line line : upstream) {
            if (line != this && line.queuedAtTheEnd()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Space to keep free at the end. Cargo runs up to the end for junctions, gates and takers that are ready, otherwise
     * it stops at the margin.
     */
    @Override
    public int reserve() {
        if (gate != null) {
            return 0;
        }
        // a ready taker gets the cargo even if the belt ahead is full, unless older cargo is still in its cell
        if (takers.length > 0 && belt.count() > 0 && wanted(belt.item(0)) && (next == null || !next.holdsAtStart())) {
            return 0;
        }
        if (next != null) {
            return reserveBefore(next);
        }
        if (junction != null || lead < 0) {
            return 0;
        }
        return END_MARGIN + lead;
    }

    /** Whether the last cargo is still in the cell of the taker behind this line. */
    boolean holdsAtStart() {
        return belt.count() > 0 && belt.length() - belt.tailDistance() < HALF_BLOCK;
    }

    /**
     * Offers a partial pickup of the front cargo. The rest stays at the end for this step, so clients see the same
     * front.
     */
    private boolean part(int cargo) {
        int left = cargo;
        for (Taker taker : takers) {
            left = taker.part(left);
        }
        if (left == cargo) {
            return false;
        }
        belt.replaceFront(left);
        log(BeltEvents.FRONT_PARTED, left, 0, 0);
        return true;
    }

    /** Offers cargo that already moved to the next line but is still in this taker's cell. */
    void offerFromBeyond() {
        int cargo = next.belt.item(next.belt.count() - 1);
        for (Taker taker : takers) {
            if (taker.ready(cargo) && taker.take(cargo)) {
                next.belt.leaveTail();
                next.log(BeltEvents.TAKEN_AT_START, cargo, 0, 0);
                graph.wake(next);
                return;
            }
        }
    }

    private boolean heldBack() {
        for (Taker taker : takers) {
            if (taker.holds()) {
                return true;
            }
        }
        return false;
    }

    private boolean wanted(int cargo) {
        for (Taker taker : takers) {
            if (taker.ready(cargo)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Space to keep to the last cargo of {@code line}. Includes movement still to come in this tick, otherwise loops
     * would stop at every line border.
     */
    private int reserveBefore(Line line) {
        int moving = line == this ? speed : stillToMove(line);
        return line.belt.count() == 0 ? 0 : Math.max(0, TransportLine.ITEM_SPACING - moving - (line.belt.length() - line.belt.tailDistance()));
    }

    /** Wakes the lines behind it and its feeders. */
    void moved() {
        for (Line line : upstream) {
            if (line.belt.count() > 0) {
                graph.wake(line);
            }
        }
        if (!waiters.isEmpty() && belt.canInsert() && !queueBehind()) {
            List<Runnable> waiting = List.copyOf(waiters);
            waiters.clear();
            waiting.forEach(Runnable::run);
        }
    }

    /** Converts a distance within a cell to a distance within the line. */
    int distanceOf(int cell, int cellDistance) {
        int back = 0;
        while (cells[cells.length - 1 - back] != cell) {
            back++;
        }
        return lead + offset(back, offsets) + cellDistance;
    }

    void visit(CellVisitor visitor) {
        belt.forEachItem((item, distance, way) -> {
            int onCells = distance - lead;
            int back = cellsBack(onCells, cells.length, offsets);
            visitor.visit(cells[cells.length - 1 - back], onCells - offset(back, offsets), item);
        });
    }
}
