package com.skottie.linecore;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Client copy of the watched segments. It runs the same {@link TransportLine} code as the server and only needs events
 * for things that depend on other lines: what enters, what leaves and how far the front may go. Everything is
 * deterministic, so both sides stay identical.
 * <p>If a segment differs anyway, it is reported by {@link #takeDesynced} and can be requested again.
 */
public final class BeltReplica {
    @FunctionalInterface
    public interface CargoVisitor {
        /**
         * @param distance distance to the end of the cell
         * @param way      distance moved since {@link #remember}, for interpolation
         */
        void visit(long pos, int distance, int cargo, int way);
    }

    /** Receives cargo that left its segment in the last step ({@link #forEachLeft}). */
    @FunctionalInterface
    public interface LeftVisitor {
        /**
         * @param distance position of the segment's end relative to the end of the cell, 0 or negative
         * @param way      distance moved to reach the end
         * @param speed    speed of the segment in units per tick
         */
        void visit(long pos, int distance, int cargo, int way, int speed);
    }

    /** See {@link #forEachJam}. */
    @FunctionalInterface
    public interface JamVisitor {
        /** @param pos last cell of the segment */
        void visit(long pos);
    }

    /** Connections between segments, which the copy itself does not know. */
    @FunctionalInterface
    public interface Ways {
        /** Cells fed by a segment ending at {@code last}, looking through junctions. */
        long[] after(long last);
    }

    @FunctionalInterface
    public interface CellVisitor {
        /** @param speed units per tick */
        void visit(long pos, int speed);
    }

    /** Position of a rigid chain within one spacing, and the distance moved in the last step. */
    public record Chain(int travelled, int step) {
    }

    /** {@link Copy#front} of an empty segment. */
    private static final int NO_FRONT = -1;
    /**
     * Number of steps with free space after which a segment no longer counts as blocking the one before it. Junctions
     * need one or two.
     */
    private static final int ROOM_UNTAKEN = 8;

    private final Map<Integer, Copy> copies = new HashMap<>();
    /** By first cell. If a second segment starts in the middle of it, only the one from its start. */
    private final Map<Long, Copy> starts = new HashMap<>();
    private final Set<Integer> desynced = new LinkedHashSet<>();
    private int changes;

    private record Spot(long pos, int distance, int cargo) {
    }

    @FunctionalInterface
    private interface SpotVisitor {
        void visit(List<Spot> spots, int index, int way);
    }

    /** A segment and its pending actions for the next step. */
    private final class Copy implements TransportLine.Sink {
        final int id;
        final int version;
        final long[] cells;
        final int lead;
        /** See {@link BeltGraph#offsets}. */
        final int[] offsets;
        final TransportLine belt;
        int reserve;
        /** Packages that leave in the current step. */
        int exits;
        /** Cargo and overshoot pairs for a line that feeds itself. */
        final ArrayDeque<int[]> toItself = new ArrayDeque<>(0);
        final int speed;
        /** Cargo that left in the last step, with the distance moved ({@link #forEachLeft}). */
        int[] left = new int[0];
        int leftCount;
        /** Distance of the front cargo from the end, or {@link #NO_FRONT}. */
        int front;
        /** Steps the front cargo has not moved. */
        int standing;
        boolean jammed;
        /** Steps without any movement or new cargo. */
        int still;
        /** Steps with free space at the start. */
        int room;

        Copy(BeltSegment segment) {
            id = segment.id();
            version = segment.version();
            cells = segment.cells();
            lead = segment.lead();
            offsets = segment.lengths().length == 0 ? null : BeltGraph.offsets(segment.lengths());
            speed = segment.speed();
            belt = TransportLine.restored(segment.length(), segment.items(), segment.gaps(), segment.rigid(), segment.travelled());
            reserve = segment.reserve();
            front = front();
        }

        private int front() {
            return belt.count() == 0 ? NO_FRONT : belt.distance(0);
        }

        /** How far it starts before its first cell. Negative if it starts inside. */
        int tail() {
            return belt.length() - lead - BeltGraph.offset(cells.length, offsets);
        }

        /** Continues the counters of a previous segment ending at the same cell, if its front stands at the same place. */
        void standOn(Copy old) {
            if (front != NO_FRONT && old.front != NO_FRONT && front - lead == old.front - old.lead && belt.item(0) == old.belt.item(0)
                    && last() == old.last()) {
                standing = old.standing;
                still = old.still;
                jammed = old.jammed;
                room = old.room;
            }
        }

        long last() {
            return cells[cells.length - 1];
        }

        /** Whether this segment can make the one before it wait. Chains only accept cargo at certain positions. */
        boolean full() {
            return belt.count() > 0 && (belt.rigid() || room < ROOM_UNTAKEN);
        }

        @Override
        public boolean accept(int cargo, int overshoot) {
            if (exits == 0) {
                return false;
            }
            exits--;
            int[] handed = toItself.poll();
            if (handed != null && !belt.insert(handed[0], handed[1], speed)) {
                desynced.add(id);
            }
            if (handed == null) {
                if (leftCount == left.length) {
                    left = Arrays.copyOf(left, Math.max(4, 2 * left.length));
                }
                left[leftCount++] = cargo;
                left[leftCount++] = speed - overshoot;
            }
            return true;
        }

        // the reserve does not apply to cargo that leaves in this step
        @Override
        public int reserve() {
            return exits > 0 ? 0 : reserve;
        }

        void step() {
            leftCount = 0;
            boolean gives = exits > 0;
            still = belt.advance(speed, this) ? 0 : still + 1;
            room = belt.canInsert() ? room + 1 : 0;
            int now = front();
            standing = !gives && now != NO_FRONT && now == front ? standing + 1 : 0;
            front = now;
            jammed &= standing > 0;
            if (exits > 0 || !toItself.isEmpty()) {
                desynced.add(id);
                exits = 0;
                toItself.clear();
            }
        }

        /** Lets cargo go on that was drawn moving on another segment in this step. */
        void keepMoving(Map<Spot, Integer> ways) {
            int[] known = new int[belt.count()];
            visitSpots((spots, index, way) -> known[index] = spots.stream().map(ways::get).filter(Objects::nonNull).findFirst().orElse(0));
            belt.setWays(known);
        }

        /** Where each package is, front first. Between two cells that has two names, and which one is used depends on where a segment ends. */
        void visitSpots(SpotVisitor visitor) {
            int[] index = new int[1];
            belt.forEachItem((item, distance, way) -> {
                int onCells = distance - lead;
                int back = BeltGraph.cellsBack(onCells, cells.length, offsets);
                int onCell = onCells - BeltGraph.offset(back, offsets);
                List<Spot> spots = new ArrayList<>(2);
                spots.add(new Spot(cells[cells.length - 1 - back], onCell, item));
                if (back + 1 < cells.length && onCells == BeltGraph.offset(back + 1, offsets)) {
                    spots.add(new Spot(cells[cells.length - 2 - back], 0, item));
                }
                visitor.visit(spots, index[0]++, way);
            });
        }

        void visit(CargoVisitor visitor) {
            belt.forEachItem((item, distance, way) -> {
                int onCells = distance - lead;
                int back = BeltGraph.cellsBack(onCells, cells.length, offsets);
                int onCell = onCells - BeltGraph.offset(back, offsets);
                visitor.visit(cells[cells.length - 1 - back], onCell, item, way);
            });
        }
    }

    /** Goes up whenever segments come or go. */
    public int changes() {
        return changes;
    }

    public void clear() {
        changes++;
        copies.clear();
        starts.clear();
        desynced.clear();
    }

    /** Applies the events of a tick, moves all segments, then adds and removes segments. */
    public void apply(BeltBundle bundle) {
        run(bundle.before(), false);
        copies.values().forEach(Copy::step);
        run(bundle.after(), true);
        if (bundle.gone().length > 0 || !bundle.segments().isEmpty()) {
            changes++;
        }
        // match by last cell, a segment with a new first cell still has the same front
        Map<Long, List<Copy>> before = new HashMap<>();
        // a changed line can be split or joined, so its cargo is matched by place
        Map<Spot, Integer> ways = new HashMap<>();
        for (int segment : bundle.gone()) {
            remove(segment, before, ways);
        }
        for (BeltSegment segment : bundle.segments()) {
            remove(segment.id(), before, ways);
        }
        for (BeltSegment segment : bundle.segments()) {
            Copy copy = new Copy(segment);
            before.getOrDefault(copy.last(), List.of()).forEach(copy::standOn);
            if (!ways.isEmpty()) {
                copy.keepMoving(ways);
            }
            copies.put(copy.id, copy);
            starts.merge(copy.cells[0], copy, (there, added) -> added.tail() < there.tail() ? there : added);
        }
        int[] checks = bundle.checks();
        for (int i = 0; i < checks.length; i += 3) {
            Copy copy = copies.get(checks[i]);
            if (copy != null && (copy.version != checks[i + 1] || BeltBundle.check(copy.belt.hash()) != checks[i + 2])) {
                desynced.add(copy.id);
            }
        }
    }

    private void remove(int segment, Map<Long, List<Copy>> removed, Map<Spot, Integer> ways) {
        desynced.remove(segment);
        Copy copy = copies.remove(segment);
        if (copy != null) {
            starts.remove(copy.cells[0], copy);
            removed.computeIfAbsent(copy.last(), key -> new ArrayList<>(1)).add(copy);
            copy.visitSpots((spots, index, way) -> spots.forEach(spot -> ways.put(spot, way)));
        }
    }

    /** A tick without events. */
    public void step() {
        copies.values().forEach(Copy::step);
    }

    private void run(int[] events, boolean stepped) {
        int at = 0;
        while (at < events.length) {
            int head = events[at++];
            int type = BeltEvents.type(head);
            // ignore events for segments that are only added at the end of this tick
            Copy copy = copies.get(BeltEvents.segment(head));
            switch (type) {
                case BeltEvents.FED -> {
                    int cargo = events[at++];
                    if (copy != null) {
                        copy.still = 0;
                        if (!copy.belt.insert(cargo)) {
                            desynced.add(copy.id);
                        }
                    }
                }
                case BeltEvents.HANDED -> {
                    int cargo = events[at++];
                    int overshoot = BeltEvents.unzigzag(events[at++]);
                    int way = events[at++];
                    if (copy != null) {
                        copy.still = 0;
                        // the line will still move in this tick, so subtract its speed
                        if (!copy.belt.insert(cargo, overshoot, stepped ? way : way - copy.speed)) {
                            desynced.add(copy.id);
                        }
                    }
                }
                case BeltEvents.HANDED_TO_ITSELF -> {
                    int cargo = events[at++];
                    int overshoot = BeltEvents.unzigzag(events[at++]);
                    if (copy != null) {
                        copy.toItself.add(new int[] {cargo, overshoot});
                    }
                }
                case BeltEvents.TAKEN_AT_START -> {
                    int cargo = events[at++];
                    if (copy != null) {
                        if (copy.belt.count() == 0 || copy.belt.item(copy.belt.count() - 1) != cargo) {
                            desynced.add(copy.id);
                        } else {
                            copy.belt.leaveTail();
                        }
                    }
                }
                case BeltEvents.FRONT_PARTED -> {
                    int cargo = events[at++];
                    if (copy != null) {
                        if (copy.belt.count() == 0) {
                            desynced.add(copy.id);
                        } else {
                            copy.belt.replaceFront(cargo);
                        }
                    }
                }
                case BeltEvents.EXITS -> {
                    int exits = events[at++];
                    if (copy != null) {
                        copy.exits = exits;
                    }
                }
                case BeltEvents.RESERVE -> {
                    int reserve = events[at++];
                    if (copy != null) {
                        copy.reserve = reserve;
                    }
                }
                default -> throw new IllegalArgumentException("Belt event type " + type);
            }
        }
    }

    /** Stores the current positions as the start for {@link #forEachCargo}. */
    public void remember() {
        copies.values().forEach(copy -> copy.belt.remember());
    }

    public void forEachCargo(CargoVisitor visitor) {
        copies.values().forEach(copy -> copy.visit(visitor));
    }

    /**
     * Visits cargo that left its segment in the last step, unless it entered the same segment again. Needed to draw the
     * last bit of its way.
     */
    public void forEachLeft(LeftVisitor visitor) {
        for (Copy copy : copies.values()) {
            for (int i = 0; i < copy.leftCount; i += 2) {
                visitor.visit(copy.cells[copy.cells.length - 1], -copy.lead, copy.left[i], copy.left[i + 1], copy.speed);
            }
        }
    }

    /**
     * Visits segments whose front cargo has not moved for at least {@code ticks} steps. Cargo waiting for its turn at a
     * junction does not count: the next segment is full then, but still moving. A segment stays jammed until its front
     * moves on, partial pickups do not reset it.
     */
    public void forEachJam(int ticks, Ways ways, JamVisitor visitor) {
        for (Copy copy : copies.values()) {
            copy.jammed = copy.jammed || jammed(copy, ticks, ways, new HashSet<>());
            if (copy.jammed) {
                visitor.visit(copy.last());
            }
        }
    }

    /** @param seen visited segments. A closed loop of full, stopped segments is a jam. */
    private boolean jammed(Copy copy, int ticks, Ways ways, Set<Copy> seen) {
        if (copy.standing < ticks) {
            return false;
        }
        seen.add(copy);
        for (long start : ways.after(copy.last())) {
            Copy beyond = starts.get(start);
            if (beyond != null && beyond.full() && !seen.contains(beyond) && (beyond.still < ticks || !jammed(beyond, ticks, ways, seen))) {
                return false;
            }
        }
        return true;
    }

    public void forEachCell(CellVisitor visitor) {
        for (Copy copy : copies.values()) {
            for (long cell : copy.cells) {
                visitor.visit(cell, copy.speed);
            }
        }
    }

    /** Null if no rigid segment starts at {@code cell}. */
    public Chain chainAt(long cell) {
        for (Copy copy : copies.values()) {
            if (copy.cells[0] == cell && copy.belt.rigid()) {
                return new Chain(copy.belt.travelled(), copy.belt.lastStep());
            }
        }
        return null;
    }

    /** 0 if it does not exist. */
    public int hash(int segment) {
        Copy copy = copies.get(segment);
        return copy == null ? 0 : copy.belt.hash();
    }

    public int segments() {
        return copies.size();
    }

    public int cargo() {
        return copies.values().stream().mapToInt(copy -> copy.belt.count()).sum();
    }

    /** Returns and clears the segments that did not match the server. */
    public List<Integer> takeDesynced() {
        List<Integer> found = new ArrayList<>(desynced);
        desynced.clear();
        return found;
    }
}
