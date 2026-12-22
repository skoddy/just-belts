package com.skottie.linecore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.LongPredicate;
import java.util.function.LongUnaryOperator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Plays the events of a {@link BeltGraph} to a {@link BeltReplica} and compares both after every tick. Covers past bugs
 * and random layouts.
 */
class BeltReplayTest {
    private static final int SPEED = 20;
    private static final int BLOCK = TransportLine.UNITS_PER_BLOCK;
    private static final int TICKS_PER_BLOCK = BLOCK / SPEED;
    private static final int TICKS_PER_CARGO = TransportLine.ITEM_SPACING / SPEED;

    /** Server and client. The client watches segments with at least one of the {@code wanted} cells. */
    private static final class Replay {
        final BeltGraph server;
        final BeltReplica client = new BeltReplica();
        final Set<Integer> watched = new HashSet<>();
        LongPredicate wanted = cell -> true;
        /** Runs before each tick, like the server's timers. */
        Runnable beforeTick = () -> {
        };

        Replay() {
            this(position -> 0);
        }

        Replay(LongUnaryOperator region) {
            server = new BeltGraph((pos, distance, cargo) -> {
            }, region);
        }

        void ticks(int count) {
            for (int tick = 0; tick < count; tick++) {
                tick();
            }
        }

        void tick() {
            beforeTick.run();
            server.tick();
            client.remember();
            client.apply(bundleOfTheTick());
            assertSame();
        }

        private BeltBundle bundleOfTheTick() {
            BeltTick tick = server.takeTick();
            BeltBundle.Builder bundle = new BeltBundle.Builder();
            tick.events().forEach(events -> {
                if (watched.contains(events.segment())) {
                    bundle.add(events);
                }
            });
            for (int segment : tick.gone()) {
                if (watched.remove(segment)) {
                    bundle.gone(segment);
                }
            }
            for (int segment : tick.changed()) {
                if (watched.contains(segment)) {
                    bundle.add(server.segment(segment));
                }
            }
            server.forEachSegment((segment, cells) -> {
                boolean wants = Arrays.stream(cells).anyMatch(wanted);
                if (wants && watched.add(segment)) {
                    server.watch(segment, true);
                    bundle.add(server.segment(segment));
                } else if (!wants && watched.remove(segment)) {
                    server.watch(segment, false);
                    bundle.gone(segment);
                }
            });
            watched.forEach(segment -> bundle.check(segment, server.version(segment), server.hash(segment)));
            return bundle.build(server.tickCount(), false, false);
        }

        void assertSame() {
            for (int segment : watched) {
                assertEquals(server.hash(segment), client.hash(segment), "segment " + segment + " at tick " + server.tickCount());
            }
            assertEquals(watched.size(), client.segments());
            assertEquals(List.of(), client.takeDesynced(), "at tick " + server.tickCount());
            List<String> on = new ArrayList<>();
            server.forEachSegment((segment, cells) -> {
                if (watched.contains(segment)) {
                    on.addAll(Arrays.stream(cells).boxed().map(String::valueOf).toList());
                }
            });
            assertEquals(cargo(on), clientCargo(), "at tick " + server.tickCount());
        }

        /** Cargo on the given cells, including the junctions next to them. */
        private List<String> cargo(List<String> cells) {
            Set<String> known = new HashSet<>(cells);
            List<String> seen = new ArrayList<>();
            server.forEachCargo((pos, distance, cargo) -> {
                if (known.contains(String.valueOf(pos))) {
                    seen.add(pos + ":" + distance + ":" + cargo);
                }
            });
            seen.sort(null);
            return seen;
        }

        private List<String> clientCargo() {
            List<String> seen = new ArrayList<>();
            client.forEachCargo((pos, distance, cargo, way) -> seen.add(pos + ":" + distance + ":" + cargo));
            seen.sort(null);
            return seen;
        }

        void straight(long first, long last) {
            for (long pos = first; pos <= last; pos++) {
                server.setBelt(pos, pos == last ? BeltGraph.NOWHERE : pos + 1, pos - 1, SPEED);
            }
        }

        void ring(long first, int cells) {
            for (long at = 0; at < cells; at++) {
                server.setBelt(first + at, first + (at + 1) % cells, first + (at + cells - 1) % cells, SPEED);
            }
        }

        /** Feeds {@code count} cargo as soon as there is space. */
        void fill(long cell, int count) {
            for (int cargo = 0; cargo < count; cargo++) {
                int waited = 0;
                while (!server.feed(cell, cargo)) {
                    tick();
                    assertTrue(++waited < 500, "cargo " + cargo + " waits");
                }
            }
        }

        /** Position of the only cargo. */
        int place() {
            int[] place = new int[1];
            client.forEachCargo((pos, distance, cargo, way) -> place[0] = (int) pos * BLOCK + BLOCK - distance);
            return place[0];
        }

        /** Distance the only cargo moved in the last tick. */
        int way() {
            int[] came = new int[1];
            client.forEachCargo((pos, distance, cargo, way) -> came[0] = way);
            return came[0];
        }

        /** Distances all cargo moved in the last tick. */
        Set<Integer> ways() {
            Set<Integer> ways = new HashSet<>();
            client.forEachCargo((pos, distance, cargo, way) -> ways.add(way));
            return ways;
        }
    }

    /** Takes cargo from {@code source}, carries it for a while and puts it down at {@code target}. */
    private static final class Shuttle {
        final Replay replay;
        final long source;
        final long target;
        final int trip;
        int cargo = -1;
        int left;
        boolean delivering;
        int taken;

        Shuttle(Replay replay, long source, long target, int trip) {
            this.replay = replay;
            this.source = source;
            this.target = target;
            this.trip = trip;
            replay.server.addTaker(source, this::take);
            replay.server.addFeedPoint(target);
        }

        private boolean take(int item) {
            if (cargo >= 0 || left > 0) {
                return false;
            }
            cargo = item;
            left = trip;
            taken++;
            return true;
        }

        void tick() {
            if (left > 0 && --left == 0) {
                if (cargo >= 0) {
                    delivering = true;
                    deliver();
                } else {
                    replay.server.wake(source);
                }
            }
        }

        private void deliver() {
            if (replay.server.feed(target, cargo)) {
                cargo = -1;
                delivering = false;
                left = trip;
            } else {
                // called in the middle of a tick
                replay.server.whenRoom(target, this::deliver);
            }
        }
    }

    @Test
    void cargoRunsToTheEndAndStops() {
        Replay replay = new Replay();
        replay.straight(0, 9);
        replay.server.addFeedPoint(0);
        replay.ticks(1);
        replay.fill(0, 4);
        replay.ticks(20 * TICKS_PER_BLOCK);
        assertEquals(4, replay.client.cargo());
        assertEquals(Set.of(0), replay.ways());
    }

    /** A single line that feeds itself while it moves. */
    @Test
    void aRingOfOneLineNeverStops() {
        ringNeverStops(new Replay(), 1);
    }

    /** Cargo reaches lines that have not moved yet. */
    @Test
    void aRingOfTwoLinesNeverStops() {
        Replay replay = new Replay();
        replay.server.addFeedPoint(20);
        ringNeverStops(replay, 2);
    }

    @Test
    void aRingOverRegionsNeverStops() {
        ringNeverStops(new Replay(position -> position / 8), 5);
    }

    private void ringNeverStops(Replay replay, int lines) {
        int cells = 40;
        replay.ring(0, cells);
        replay.server.addFeedPoint(0);
        assertEquals(lines, replay.server.lineCount());
        replay.ticks(1);
        for (int cargo = 0; cargo < 24; cargo++) {
            assertTrue(replay.server.feed(0, cargo), "cargo " + cargo);
            replay.ticks(TICKS_PER_CARGO);
        }
        for (int tick = 0; tick < 3 * cells * TICKS_PER_BLOCK; tick++) {
            replay.tick();
            assertEquals(Set.of(SPEED), replay.ways(), "tick " + tick);
        }
        assertEquals(24, replay.client.cargo());
    }

    /** Belts from {@code first} to {@code last}, the one at {@code end} leads nowhere. */
    private static void belts(Replay replay, long first, long last, long end, int speed) {
        for (long pos = first; pos <= last; pos++) {
            replay.server.setBelt(pos, pos == end ? BeltGraph.NOWHERE : pos + 1, pos - 1, speed);
        }
    }

    @Test
    void lineOfAllSpeedsStaysInStep() {
        Replay replay = new Replay();
        belts(replay, 0, 7, 39, 16);
        belts(replay, 8, 15, 39, 30);
        belts(replay, 16, 23, 39, 60);
        belts(replay, 24, 31, 39, 120);
        belts(replay, 32, 39, 39, 16);
        replay.server.addFeedPoint(0);
        replay.server.addTaker(39, cargo -> true);
        replay.ticks(1);
        replay.fill(0, 60);
        replay.ticks(40 * 15);
        assertEquals(0, replay.client.cargo());
        assertEquals(List.of(), replay.client.takeDesynced());
    }

    /** Cargo that is taken when it reaches the end has to be reported once, so its last movement can be drawn. */
    @Test
    void cargoATakerTookIsToldWithItsLastWay() {
        Replay replay = new Replay();
        belts(replay, 0, 1, 1, 50);
        replay.server.addFeedPoint(0);
        // at the edge, like a cargo port
        replay.server.addEdgeTaker(1, cargo -> true, 0);
        replay.ticks(1);
        assertTrue(replay.server.feed(0, 7));
        int toEnd = -1;
        List<String> left = new ArrayList<>();
        for (int tick = 0; tick < 20 && left.isEmpty(); tick++) {
            int[] before = {-1};
            replay.client.forEachCargo((pos, distance, cargo, way) -> before[0] = (int) (1 - pos) * BLOCK + distance);
            replay.tick();
            replay.client.forEachLeft((pos, distance, cargo, way, speed) -> left.add(pos + ":" + distance + ":" + cargo + ":" + way + ":" + speed));
            if (left.isEmpty()) {
                assertEquals(1, replay.client.cargo(), "tick " + tick);
            } else {
                toEnd = before[0];
            }
        }
        assertTrue(toEnd > 0 && toEnd < 50, "its last way is less than a step: " + toEnd);
        assertEquals(List.of("1:0:7:" + toEnd + ":50"), left);
        assertEquals(0, replay.client.cargo());
        replay.tick();
        replay.client.forEachLeft((pos, distance, cargo, way, speed) -> left.add("still told"));
        assertEquals(1, left.size());
    }

    /** The line ends at the center of the splitter, half a block after its last cell. */
    @Test
    void cargoThatWentIntoASplitterIsToldAtItsMiddle() {
        Replay replay = new Replay();
        splitter(replay, 1);
        replay.ticks(1);
        assertTrue(replay.server.feed(0, 7));
        List<String> left = new ArrayList<>();
        for (int tick = 0; tick < 40 && left.isEmpty(); tick++) {
            replay.tick();
            replay.client.forEachLeft((pos, distance, cargo, way, speed) -> left.add(pos + ":" + distance + ":" + cargo + ":" + speed));
        }
        assertEquals(List.of("0:" + -BeltGraph.HALF_BLOCK + ":7:" + SPEED), left);
    }

    /** Cargo moves by the speed of the line it comes from, so there is no visible jump. */
    @Test
    void aPackageGoesTheWayOfItsLineOverASeam() {
        for (int[] speeds : new int[][] {{16, 120}, {120, 16}, {30, 60}}) {
            Replay replay = new Replay();
            belts(replay, 0, 7, 15, speeds[0]);
            belts(replay, 8, 15, 15, speeds[1]);
            replay.server.addFeedPoint(0);
            replay.ticks(1);
            replay.server.feed(0, 7);
            replay.ticks(1);
            int place = replay.place();
            while (replay.place() < 15 * BLOCK) {
                replay.tick();
                int now = replay.place();
                assertEquals(now - place, replay.way(), "speeds " + speeds[0] + " to " + speeds[1] + " at " + now);
                assertTrue(now - place <= Math.max(speeds[0], speeds[1]), "at " + now);
                place = now;
            }
        }
    }

    @Test
    void aRingOfTwoSpeedsStaysInStep() {
        Replay replay = new Replay();
        for (long pos = 0; pos < 16; pos++) {
            replay.server.setBelt(pos, (pos + 1) % 16, (pos + 15) % 16, pos < 8 ? 30 : 120);
        }
        replay.server.addFeedPoint(0);
        replay.ticks(1);
        replay.fill(0, 6);
        replay.ticks(2000);
        assertEquals(6, replay.client.cargo());
        assertEquals(List.of(), replay.client.takeDesynced());
    }

    /** Used to stutter during the first lap. */
    @Test
    void theFirstPackageOnAFreshBeltRunsSmoothly() {
        Replay replay = new Replay(position -> position / 8);
        replay.straight(0, 39);
        replay.server.addFeedPoint(0);
        replay.ticks(1);
        replay.server.feed(0, 7);
        replay.ticks(1);
        for (int tick = 0; tick < 38 * TICKS_PER_BLOCK; tick++) {
            replay.tick();
            assertEquals(Set.of(SPEED), replay.ways(), "tick " + tick);
        }
    }

    /** A queue behind a slow taker moves in steps. It used to freeze and then jump. */
    @Test
    void aQueueBehindASlowShuttleRunsInSteps() {
        Replay replay = new Replay();
        replay.straight(0, 19);
        replay.straight(30, 39);
        replay.server.addFeedPoint(0);
        Shuttle shuttle = new Shuttle(replay, 19, 30, 12);
        replay.beforeTick = shuttle::tick;
        replay.ticks(1);
        replay.fill(0, 30);
        replay.ticks(600);
        assertTrue(shuttle.taken > 10);
    }

    @Test
    void aClientFollowsCargoThroughALongerCell() {
        Replay replay = new Replay();
        replay.straight(0, 6);
        replay.server.setBelt(2, 3, 1, SPEED, BLOCK * 3 / 2);
        replay.server.setBelt(4, 5, 3, SPEED, BLOCK * 3 / 2);
        replay.server.addEdgeTaker(6, cargo -> true);
        replay.server.addFeedPoint(0);
        replay.ticks(1);
        replay.fill(0, 12);
        replay.ticks(300);
    }

    @Test
    void aShuttleTakesFromTheMiddleOfALongerCell() {
        Replay replay = new Replay();
        replay.straight(0, 9);
        replay.server.setBelt(5, 6, 4, SPEED, BLOCK * 3 / 2);
        replay.straight(30, 35);
        replay.server.setBelt(30, 31, 29, SPEED, BLOCK * 3 / 2);
        replay.server.addEdgeTaker(9, cargo -> true);
        replay.server.addEdgeTaker(35, cargo -> true);
        replay.server.addFeedPoint(0);
        Shuttle shuttle = new Shuttle(replay, 5, 30, 12);
        replay.beforeTick = shuttle::tick;
        replay.ticks(1);
        replay.fill(0, 20);
        replay.ticks(600);
        // the rest passes by while the shuttle is away
        assertTrue(shuttle.taken > 3, "taken " + shuttle.taken);
    }

    @Test
    void aShuttleInTheMiddleOfAFullBelt() {
        Replay replay = new Replay();
        replay.straight(0, 15);
        replay.straight(30, 45);
        replay.server.addFeedPoint(0);
        replay.ticks(1);
        replay.fill(0, 16);
        replay.ticks(20 * TICKS_PER_BLOCK);
        Shuttle shuttle = new Shuttle(replay, 9, 30, 8);
        replay.beforeTick = shuttle::tick;
        replay.server.wake(9);
        replay.ticks(1000);
        assertTrue(shuttle.taken > 3);
    }

    /** Cargo that stopped in the shuttle's cell on the next line is taken from there. */
    @Test
    void aShuttleTakesWhatStoppedInItsCellBeyondTheCut() {
        Replay replay = new Replay();
        replay.straight(0, 5);
        replay.server.addFeedPoint(0);
        boolean[] ready = new boolean[1];
        int[] taken = new int[1];
        replay.server.addTaker(2, new BeltGraph.Taker() {
            @Override
            public boolean take(int cargo) {
                if (!ready[0]) {
                    return false;
                }
                ready[0] = false;
                taken[0]++;
                return true;
            }

            @Override
            public boolean ready(int cargo) {
                return ready[0];
            }
        });
        replay.ticks(1);
        replay.fill(0, 5);
        replay.ticks(10 * TICKS_PER_BLOCK);
        for (int trip = 0; trip < 3; trip++) {
            ready[0] = true;
            replay.server.wake(2);
            replay.ticks(3 * TICKS_PER_BLOCK);
        }
        assertEquals(2, taken[0]);
    }

    @Test
    void anEdgeTakerPartsTheFrontInStep() {
        Replay replay = new Replay();
        replay.straight(0, 5);
        replay.server.addFeedPoint(0);
        int[] room = new int[1];
        int[] taken = new int[1];
        replay.server.addEdgeTaker(5, new BeltGraph.Taker() {
            @Override
            public boolean take(int cargo) {
                if (cargo > room[0]) {
                    return false;
                }
                room[0] -= cargo;
                taken[0] += cargo;
                return true;
            }

            @Override
            public boolean ready(int cargo) {
                return room[0] > 0;
            }

            @Override
            public int part(int cargo) {
                int some = Math.min(room[0], cargo);
                room[0] -= some;
                taken[0] += some;
                return cargo - some;
            }
        });
        replay.ticks(1);
        for (int cargo = 0; cargo < 4; cargo++) {
            replay.server.feed(0, 10);
            replay.ticks(TICKS_PER_CARGO);
        }
        replay.ticks(10 * TICKS_PER_BLOCK);
        for (int trip = 0; trip < 8; trip++) {
            room[0] = 4;
            replay.server.wake(5);
            replay.ticks(2 * TICKS_PER_BLOCK);
        }
        assertEquals(32, taken[0]);
    }

    private static final int JAM = 40;

    /** For segments without a connection to others. */
    private static Set<Long> jams(Replay replay) {
        return jams(replay, Map.of());
    }

    /** {@code ways} maps the last cell of a segment to the next one. */
    private static Set<Long> jams(Replay replay, Map<Long, Long> ways) {
        Set<Long> found = new HashSet<>();
        replay.client.forEachJam(JAM, last -> ways.containsKey(last) ? new long[] {ways.get(last)} : new long[0], found::add);
        return found;
    }

    /** Merger with three input belts, starting at {@code first} and ten positions apart, that are kept full. */
    private static void fullMerger(Replay replay, long merger, long first, int speed) {
        replay.server.addMerger(merger);
        for (long input = first; input < first + 30; input += 10) {
            replay.server.setBelt(input, input + 1, BeltGraph.NOWHERE, speed);
            replay.server.setBelt(input + 1, merger, input, speed);
            replay.server.addFeedPoint(input);
        }
    }

    @Test
    void aFrontThatStandsIsToldUntilItGoes() {
        Replay replay = new Replay();
        replay.straight(0, 5);
        boolean[] open = {false};
        replay.server.addEdgeTaker(5, cargo -> open[0], 0);
        replay.server.putAt(5, SPEED, 1);
        replay.server.putAt(3, SPEED, 2);
        replay.server.putAt(1, SPEED, 3);
        // reaches the end in the first tick and stands from the second one on
        replay.ticks(1 + JAM - 1);
        assertEquals(Set.of(), jams(replay));
        replay.tick();
        assertEquals(Set.of(5L), jams(replay));
        assertEquals(3, replay.server.take(4), "a package of the queue behind it is taken by hand");
        replay.tick();
        assertEquals(Set.of(5L), jams(replay), "the front stands as before");
        replay.server.setBelt(0, 1, -1, SPEED);
        replay.server.setBelt(-1, 0, BeltGraph.NOWHERE, SPEED);
        replay.tick();
        assertEquals(Set.of(5L), jams(replay), "a belt laid behind the line makes it another segment");
        replay.server.setBelt(3, 4, 2, 2 * SPEED);
        replay.tick();
        assertTrue(jams(replay).contains(5L), "a faster belt in the middle cuts it");
        open[0] = true;
        replay.server.wake(5);
        replay.tick();
        assertEquals(Set.of(), jams(replay));
        replay.ticks(20 * TICKS_PER_BLOCK);
        assertEquals(0, replay.client.cargo());
        assertEquals(Set.of(), jams(replay), "an empty line has no jam");
    }

    /** Waiting for a turn is not a jam, a blocked output is. */
    @ParameterizedTest
    @ValueSource(ints = {15, 30, 60, 120})
    void inputsThatTakeTurnsAreNoJam(int speed) {
        Replay replay = new Replay();
        int slowest = 15;
        fullMerger(replay, 100, 0, speed);
        replay.server.setBelt(40, 41, 100, slowest);
        replay.server.setBelt(41, BeltGraph.NOWHERE, 40, slowest);
        assertJamOnceShut(replay, 41, new long[] {0, 10, 20}, Map.of(1L, 40L, 11L, 40L, 21L, 40L), Set.of(1L, 11L, 21L, 41L));
    }

    /** The inputs of the first merger wait up to 128 ticks, which is still not a jam. */
    @Test
    void mergersInARowAreNoJam() {
        Replay replay = new Replay();
        int slowest = 15;
        fullMerger(replay, 100, 0, slowest);
        // feeds the third input of the second merger, split by a faster belt
        fullMerger(replay, 200, 30, slowest);
        replay.server.setBelt(50, 51, 100, 2 * slowest);
        replay.server.setBelt(51, 200, 50, slowest);
        replay.server.setBelt(60, 61, 200, slowest);
        replay.server.setBelt(61, BeltGraph.NOWHERE, 60, slowest);
        assertJamOnceShut(replay, 61, new long[] {0, 10, 20, 30, 40},
                Map.of(1L, 50L, 11L, 50L, 21L, 50L, 50L, 51L, 31L, 60L, 41L, 60L, 51L, 60L), Set.of(1L, 11L, 21L, 31L, 41L, 50L, 51L, 61L));
    }

    /** Checks that nothing is jammed until the taker at {@code end} stops accepting. */
    private static void assertJamOnceShut(Replay replay, long end, long[] feeds, Map<Long, Long> ways, Set<Long> jammed) {
        int shut = 2000;
        boolean[] open = {true};
        replay.server.addEdgeTaker(end, cargo -> open[0], 0);
        for (int tick = 0; tick < shut + 600; tick++) {
            open[0] = tick < shut;
            for (long feed : feeds) {
                replay.server.feed(feed, 1);
            }
            replay.tick();
            if (tick < shut) {
                assertEquals(Set.of(), jams(replay, ways), "tick " + tick);
            }
        }
        assertEquals(jammed, jams(replay, ways));
    }

    @Test
    void aJamThatCreepsStaysAJam() {
        Replay replay = new Replay();
        fullMerger(replay, 100, 0, SPEED);
        replay.server.setBelt(40, 41, 100, SPEED);
        replay.server.setBelt(41, BeltGraph.NOWHERE, 40, SPEED);
        boolean[] open = {false};
        replay.server.addEdgeTaker(41, cargo -> {
            boolean takes = open[0];
            open[0] = false;
            return takes;
        }, 0);
        Map<Long, Long> ways = Map.of(1L, 40L, 11L, 40L, 21L, 40L);
        for (int tick = 0; tick < 2000; tick++) {
            if (tick >= 1000 && tick % 200 == 0) {
                open[0] = true;
                replay.server.wake(41);
            }
            for (long input = 0; input < 30; input += 10) {
                replay.server.feed(input, 1);
            }
            replay.tick();
            Set<Long> jams = jams(replay, ways);
            if (tick >= 999) {
                jams.remove(41L);
                assertTrue(jams.size() >= 2, "only the input whose turn it was moves, tick " + tick);
            }
        }
    }

    /** If a filter only allows a jammed output, the input is jammed as well, even if the other output is free. */
    @Test
    void aFrontNoOutputTakesIsAJam() {
        Replay replay = new Replay();
        long splitter = 100;
        int ways = 60;
        replay.server.addSplitter(splitter);
        replay.server.setBelt(0, 1, BeltGraph.NOWHERE, SPEED);
        replay.server.setBelt(1, splitter, 0, SPEED);
        replay.server.addFeedPoint(0);
        for (long out = 200; out <= 300; out += 100) {
            for (long at = out; at < out + ways; at++) {
                replay.server.setBelt(at, at == out + ways - 1 ? BeltGraph.NOWHERE : at + 1, at == out ? splitter : at - 1, SPEED);
            }
        }
        replay.server.addEdgeTaker(300 + ways - 1, cargo -> true, 0);
        for (int tick = 0; tick < 4000; tick++) {
            replay.server.feed(0, 1);
            replay.tick();
        }
        // one output is full, the other one is free
        replay.client.forEachJam(JAM, last -> last == 1 ? new long[] {200, 300} : new long[0], last -> assertEquals(200L + ways - 1, last));
        replay.server.setFilter(splitter, 200, 1);
        // the buffer fills up first
        for (int tick = 0; tick < 200; tick++) {
            replay.server.feed(0, 1);
            replay.tick();
        }
        boolean[] runs = {false};
        replay.client.forEachCargo((pos, distance, cargo, way) -> runs[0] |= pos >= 300 && way > 0);
        assertTrue(runs[0]);
        Set<Long> found = new HashSet<>();
        replay.client.forEachJam(JAM, last -> last == 1 ? new long[] {200, 300} : new long[0], found::add);
        assertEquals(Set.of(1L, 200L + ways - 1), found);
    }

    @Test
    void aFullCircleIsAJam() {
        Replay replay = new Replay();
        replay.server.setBelt(0, 1, 1, SPEED);
        replay.server.setBelt(1, BeltGraph.NOWHERE, 0, SPEED);
        for (int round = 0; round < 8; round++) {
            replay.server.putAt(1, 0, 1);
            replay.server.putAt(0, 0, 1);
            replay.ticks(TICKS_PER_CARGO);
        }
        replay.ticks(JAM);
        assertEquals(Set.of(1L), jams(replay, Map.of(1L, 0L)));
    }

    @Test
    void cargoWaitsAtAGateInStep() {
        Replay replay = new Replay();
        replay.straight(0, 9);
        replay.server.addFeedPoint(0);
        replay.server.addGate(4, true);
        replay.ticks(5);
        for (int cargo = 0; cargo < 8; cargo++) {
            replay.server.feed(0, cargo);
            replay.ticks(TICKS_PER_CARGO + cargo % 3);
        }
        replay.ticks(20 * TICKS_PER_BLOCK);
    }

    @Test
    void cargoPassesAGateWithoutABeatInStep() {
        Replay replay = new Replay();
        replay.straight(0, 9);
        replay.server.addFeedPoint(0);
        replay.server.addGate(4, false);
        replay.ticks(5);
        for (int cargo = 0; cargo < 8; cargo++) {
            replay.server.feed(0, cargo);
            replay.ticks(TICKS_PER_CARGO);
        }
        replay.ticks(20 * TICKS_PER_BLOCK);
    }

    @Test
    void cargoPassesARefusingTaker() {
        Replay replay = new Replay();
        replay.straight(0, 9);
        replay.server.addFeedPoint(0);
        replay.server.addTaker(4, cargo -> false);
        replay.ticks(1);
        for (int cargo = 0; cargo < 8; cargo++) {
            replay.server.feed(0, cargo);
            replay.ticks(TICKS_PER_CARGO);
        }
        replay.ticks(20 * TICKS_PER_BLOCK);
    }

    @Test
    void aMiddleFeedPointGivesWayToTheQueue() {
        Replay replay = new Replay();
        replay.straight(0, 7);
        replay.server.addFeedPoint(0);
        replay.server.addFeedPoint(4);
        boolean[] ready = {false};
        replay.server.addTaker(7, cargo -> {
            boolean take = ready[0];
            ready[0] = false;
            return take;
        });
        for (int tick = 0; tick < 800; tick++) {
            replay.server.feed(0, 1);
            replay.server.feed(4, 2);
            if (tick % 30 == 29) {
                ready[0] = true;
                replay.server.wake(7);
            }
            replay.tick();
        }
    }

    private static final long SPLITTER = 100;

    private void splitter(Replay replay, int outputs) {
        replay.server.addSplitter(SPLITTER);
        replay.server.setBelt(0, SPLITTER, BeltGraph.NOWHERE, SPEED);
        replay.server.addFeedPoint(0);
        for (long output = 0; output < outputs; output++) {
            long first = 10 + 10 * output;
            replay.server.setBelt(first, first + 1, SPLITTER, SPEED);
            replay.straight(first + 1, first + 2);
        }
    }

    @Test
    void aSplitterChoosesAndTheClientFollows() {
        Replay replay = new Replay();
        splitter(replay, 2);
        replay.ticks(1);
        for (int cargo = 0; cargo < 12; cargo++) {
            replay.server.feed(0, cargo);
            replay.ticks(TICKS_PER_CARGO + 3);
        }
        replay.ticks(100);
    }

    @Test
    void aSplitterWithAFilter() {
        Replay replay = new Replay();
        splitter(replay, 2);
        replay.server.setFilter(SPLITTER, 20, 5);
        replay.ticks(1);
        for (int round = 0; round < 12; round++) {
            replay.server.feed(0, 5 + round % 2);
            replay.ticks(TICKS_PER_CARGO + 3);
        }
        replay.server.clearFilter(SPLITTER, 20);
        replay.ticks(100);
    }

    @Test
    void aFullOutputBacksUpIntoTheSplitter() {
        Replay replay = new Replay();
        splitter(replay, 1);
        replay.ticks(1);
        for (int tick = 0; tick < 1000; tick++) {
            replay.server.feed(0, 1);
            replay.tick();
        }
    }

    @Test
    void aSplitterBuffersAndTheClientFollows() {
        Replay replay = new Replay();
        splitter(replay, 2);
        boolean[] open = new boolean[1];
        replay.server.addTaker(12, cargo -> open[0]);
        replay.server.addTaker(22, cargo -> open[0]);
        replay.ticks(1);
        for (int tick = 0; tick < 1500; tick++) {
            replay.server.feed(0, tick % 3);
            if (tick % 500 == 400) {
                open[0] = !open[0];
                replay.server.wake(12);
                replay.server.wake(22);
            }
            replay.tick();
        }
    }

    /**
     * Cargo leaving a splitter's buffer has to start at the center of the splitter. It used to appear half a block
     * further on fast belts.
     */
    @Test
    void cargoOutOfASplittersBufferIsDrawnFromItsMiddle() {
        for (int speed : new int[] {15, 30, 60, 120}) {
            Replay replay = new Replay();
            replay.server.addSplitter(SPLITTER);
            replay.server.setBelt(0, SPLITTER, BeltGraph.NOWHERE, speed);
            replay.server.addFeedPoint(0);
            replay.server.setBelt(10, 11, SPLITTER, speed);
            replay.server.setBelt(11, 12, 10, speed);
            replay.server.setBelt(12, BeltGraph.NOWHERE, 11, speed);
            boolean[] open = {true};
            replay.server.addEdgeTaker(12, cargo -> open[0], 0);
            replay.ticks(1);
            Set<Integer> stood = new HashSet<>();
            for (int tick = 0; tick < 600; tick++) {
                replay.server.feed(0, 1);
                if (tick % 100 == 60) {
                    open[0] = !open[0];
                    replay.server.wake(12);
                }
                replay.tick();
                Set<Integer> stands = new HashSet<>();
                List<String> jumped = new ArrayList<>();
                replay.client.forEachCargo((pos, distance, cargo, way) -> {
                    if (pos < 10 || pos > 12) {
                        return;
                    }
                    // position relative to the start of the output, the center of the splitter is half a block before
                    // it
                    int place = (int) (pos - 10) * BLOCK + BLOCK - distance;
                    stands.add(place);
                    int from = place - way;
                    if (!stood.contains(from) && from > -BeltGraph.HALF_BLOCK) {
                        jumped.add("to " + place + " from " + from);
                    }
                });
                assertEquals(List.of(), jumped, "speed " + speed + ", tick " + tick);
                stood.clear();
                stood.addAll(stands);
            }
        }
    }

    /** Two lines that hand over in the tick they wake up. This used to crash. */
    @Test
    void aJamStartsMovingWhileCargoArrivesBehindIt() {
        Replay replay = new Replay();
        replay.straight(0, 5);
        replay.server.addFeedPoint(2);
        replay.server.addFeedPoint(4);
        boolean[] ready = new boolean[1];
        replay.server.addTaker(5, cargo -> ready[0]);
        replay.ticks(1);
        for (int cargo = 0; cargo < 20; cargo++) {
            replay.server.feed(2, cargo);
            replay.ticks(TICKS_PER_CARGO);
        }
        replay.ticks(10 * TICKS_PER_BLOCK);
        ready[0] = true;
        replay.server.wake(5);
        replay.server.feed(0, 99);
        replay.ticks(20 * TICKS_PER_BLOCK);
        assertEquals(0, replay.client.cargo());
    }

    @Test
    void theBeltsChangeUnderRunningCargo() {
        Replay replay = new Replay();
        replay.straight(0, 29);
        replay.server.addFeedPoint(0);
        replay.ticks(1);
        for (int tick = 0; tick < 1500; tick++) {
            replay.server.feed(0, tick % 3);
            if (tick == 100) {
                replay.server.addTaker(10, cargo -> false);
            } else if (tick == 200) {
                replay.server.addFeedPoint(20);
            } else if (tick == 300) {
                replay.server.removeBelt(15);
            } else if (tick == 500) {
                replay.server.setBelt(15, 16, 14, SPEED);
            } else if (tick == 700) {
                replay.server.removeFeedPoint(20);
            } else if (tick == 900) {
                replay.server.setBelt(14, 15, 13, SPEED);
                replay.server.setBelt(29, 30, 28, SPEED);
                replay.server.setBelt(30, BeltGraph.NOWHERE, 29, SPEED);
            }
            replay.tick();
        }
    }

    @Test
    void aSplitterGoesWhileCargoIsOnItsHalves() {
        Replay replay = new Replay();
        splitter(replay, 2);
        replay.ticks(1);
        for (int tick = 0; tick < 200; tick++) {
            replay.server.feed(0, 1);
            if (tick == 77) {
                replay.server.removeSplitter(SPLITTER);
            }
            replay.tick();
        }
    }

    /** Cargo added without events makes the segment go out in full. */
    @Test
    void cargoPutOnABeltByHand() {
        Replay replay = new Replay();
        replay.straight(0, 9);
        replay.ticks(5);
        replay.server.putAt(3, BeltGraph.HALF_BLOCK, 7);
        replay.ticks(10);
        assertEquals(1, replay.client.cargo());
    }

    /**
     * Cargo closer than the spacing reaches a line border in the same tick. The reserve only applies to the second one.
     */
    @Test
    void cargoCloserThanTheSpacingGoesThroughACut() {
        Replay replay = new Replay(position -> position / 8);
        replay.straight(0, 15);
        replay.ticks(1);
        replay.server.putAt(7, 30, 1);
        replay.server.putAt(7, 70, 2);
        replay.ticks(30 * TICKS_PER_BLOCK);
        assertEquals(2, replay.client.cargo());
    }

    /** Cargo that is not aligned to the speed enters a line feeding itself in the middle of a step. */
    @Test
    void cargoOffTheGridGoesRoundARingOfOneLine() {
        Replay replay = new Replay();
        replay.ring(0, 16);
        replay.server.addFeedPoint(0);
        replay.ticks(1);
        replay.server.putAt(5, 13, 1);
        replay.server.putAt(9, 7, 2);
        replay.ticks(100 * TICKS_PER_BLOCK);
        assertEquals(2, replay.client.cargo());
    }

    @Test
    void aClientWatchesOnlyWhatIsNear() {
        Replay replay = new Replay(position -> position / 8);
        replay.straight(0, 79);
        replay.server.addFeedPoint(0);
        Shuttle shuttle = new Shuttle(replay, 40, 90, 10);
        replay.straight(90, 99);
        replay.beforeTick = shuttle::tick;
        for (int tick = 0; tick < 3000; tick++) {
            long middle = tick / 10 % 100;
            replay.wanted = cell -> Math.abs(cell - middle) < 12;
            replay.server.feed(0, 1);
            replay.tick();
        }
        assertTrue(replay.client.segments() < replay.server.lineCount());
    }

    @Test
    void aClientNoticesWhatWentMissingAndComesRight() {
        Replay replay = new Replay();
        replay.straight(0, 9);
        replay.server.addFeedPoint(0);
        replay.ticks(1);
        replay.server.feed(0, 7);
        List<Integer> desynced = new ArrayList<>();
        BeltBundle.Builder repair = new BeltBundle.Builder();
        replay.server.tick();
        // drop a bundle
        replay.server.takeTick();
        BeltBundle.Builder empty = new BeltBundle.Builder();
        replay.server.forEachSegment((segment, cells) -> empty.check(segment, replay.server.version(segment), replay.server.hash(segment)));
        replay.client.apply(empty.build(replay.server.tickCount(), false, false));
        desynced.addAll(replay.client.takeDesynced());
        assertEquals(1, desynced.size());
        repair.add(replay.server.segment(desynced.getFirst()));
        replay.client.apply(repair.build(replay.server.tickCount(), false, false));
        assertEquals(replay.server.hash(desynced.getFirst()), replay.client.hash(desynced.getFirst()));
        replay.ticks(5);
        assertFalse(replay.client.takeDesynced().iterator().hasNext());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32})
    void aRandomFactory(int seed) {
        Random random = new Random(seed);
        Replay replay = new Replay(position -> position / 8);
        BeltGraph server = replay.server;
        int chains = 6 + random.nextInt(6);
        long[] first = new long[chains];
        long[] last = new long[chains];
        long cell = 0;
        for (int chain = 0; chain < chains; chain++) {
            first[chain] = cell;
            last[chain] = cell + 3 + random.nextInt(30);
            cell = last[chain] + 2;
        }
        // direction and source of each chain
        long[] ahead = new long[chains];
        long[] behind = new long[chains];
        Arrays.fill(ahead, BeltGraph.NOWHERE);
        for (int chain = 0; chain < chains; chain++) {
            behind[chain] = first[chain] - 1;
        }
        long nextSplitter = 1_000_000;
        for (int chain = 0; chain < chains; chain++) {
            switch (random.nextInt(5)) {
                case 0 -> ahead[chain] = first[chain];
                case 1 -> ahead[chain] = first[random.nextInt(chains)];
                case 2 -> {
                    int other = random.nextInt(chains);
                    ahead[chain] = first[other] + random.nextInt((int) (last[other] - first[other]));
                }
                case 3 -> {
                    server.addSplitter(nextSplitter);
                    ahead[chain] = nextSplitter;
                    behind[random.nextInt(chains)] = nextSplitter;
                    behind[random.nextInt(chains)] = nextSplitter;
                    nextSplitter++;
                }
                default -> {
                }
            }
        }
        for (int chain = 0; chain < chains; chain++) {
            for (long pos = first[chain]; pos <= last[chain]; pos++) {
                server.setBelt(pos, pos == last[chain] ? ahead[chain] : pos + 1, pos == first[chain] ? behind[chain] : pos - 1, SPEED);
            }
        }
        // not touched by the random changes below
        Set<Long> fixed = new HashSet<>();
        List<Shuttle> shuttles = new ArrayList<>();
        int count = 2 + random.nextInt(5);
        for (int i = 0; i < count; i++) {
            int from = random.nextInt(chains);
            int to = random.nextInt(chains);
            long source = first[from] + random.nextInt((int) (last[from] - first[from] + 1));
            long target = first[to] + random.nextInt((int) (last[to] - first[to] + 1));
            fixed.add(source);
            fixed.add(target);
            shuttles.add(new Shuttle(replay, source, target, 2 + random.nextInt(30)));
        }
        replay.beforeTick = () -> shuttles.forEach(Shuttle::tick);
        long[] feeders = new long[1 + random.nextInt(3)];
        for (int i = 0; i < feeders.length; i++) {
            feeders[i] = first[random.nextInt(chains)];
            fixed.add(feeders[i]);
            server.addFeedPoint(feeders[i]);
        }
        List<long[]> removed = new ArrayList<>();
        for (int tick = 0; tick < 2500; tick++) {
            if (random.nextInt(3) == 0) {
                server.feed(feeders[random.nextInt(feeders.length)], random.nextInt(4));
            }
            if (random.nextInt(60) == 0) {
                if (!removed.isEmpty() && random.nextBoolean()) {
                    long[] back = removed.removeLast();
                    server.setBelt(back[0], back[1], back[2], SPEED);
                } else {
                    int chain = random.nextInt(chains);
                    long pos = first[chain] + 1 + random.nextInt((int) (last[chain] - first[chain]));
                    if (!fixed.contains(pos) && pos < last[chain]) {
                        fixed.add(pos);
                        removed.add(new long[] {pos, pos + 1, pos - 1});
                        server.removeBelt(pos);
                    }
                }
            }
            if (random.nextInt(200) == 0) {
                long pos = first[random.nextInt(chains)];
                server.addFeedPoint(pos);
            }
            replay.tick();
        }
    }
}
