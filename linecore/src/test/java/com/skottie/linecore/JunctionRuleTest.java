package com.skottie.linecore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** One junction at 0 with belts of ten blocks at its sides. */
class JunctionRuleTest {
    private static final long JUNCTION = 0;
    private static final int EAST = 1;
    private static final int SOUTH = 2;
    private static final int WEST = 3;
    private static final int NORTH = 4;
    private static final int LENGTH = 10;
    private static final int[] SPEEDS = {15, 30, 60, 120};
    private static final int RUN = 8000;

    /** Cargo is a running number times 10 plus the kind. */
    private static final int KINDS = 10;

    static final class World {
        final List<Integer> lost = new ArrayList<>();
        BeltGraph graph = new BeltGraph((pos, distance, cargo) -> lost.add(cargo));
        final int[] speeds = new int[5];
        final boolean[] in = new boolean[5];
        final List<List<Integer>> sent = lists();
        final List<List<Integer>> arrived = lists();
        final boolean[] shut = new boolean[5];
        final boolean[] stopped = new boolean[5];
        final int[] counted = new int[5];
        private final List<Long> beside = new ArrayList<>();
        int number;
        JunctionRule rule = JunctionRule.BALANCE;
        long firstIn;
        long firstOut;

        World() {
            hooks(graph);
        }

        static void hooks(BeltGraph graph) {
            graph.setCargoMatcher((filter, cargo) -> filter == cargo % KINDS);
            graph.setSideKey((junction, cell) -> cell >= 100 ? cell / 100 : cell);
            graph.setLanes((junction, side) -> side % 2);
        }

        static List<List<Integer>> lists() {
            List<List<Integer>> lists = new ArrayList<>();
            for (int side = 0; side < 5; side++) {
                lists.add(new ArrayList<>());
            }
            return lists;
        }

        World in(int side, int speed) {
            in[side] = true;
            speeds[side] = speed;
            for (int i = 0; i < LENGTH; i++) {
                graph.setBelt(side * 100 + i, i == 0 ? JUNCTION : side * 100 + i - 1, side * 100 + i + 1, speed);
            }
            graph.addFeedPoint(side * 100 + LENGTH - 1);
            return this;
        }

        /** An input that comes through a junction touching this one. */
        World inBeside(int side, int speed) {
            in(side, speed);
            graph.setBelt(side * 100, 50 + side, side * 100 + 1, speed);
            graph.addJunction(50 + side);
            graph.setLinks(50 + side, JUNCTION);
            return this;
        }

        /** An output that leads through a junction touching this one. */
        World outBeside(int side, int speed) {
            out(side, speed);
            graph.setBelt(side * 100, side * 100 + 1, 60 + side, speed);
            graph.addJunction(60 + side);
            beside.add(60L + side);
            graph.setLinks(JUNCTION, beside.stream().mapToLong(Long::longValue).toArray());
            return this;
        }

        World out(int side, int speed) {
            speeds[side] = speed;
            for (int i = 0; i < LENGTH; i++) {
                graph.setBelt(side * 100 + i, side * 100 + i + 1, i == 0 ? JUNCTION : side * 100 + i - 1, speed);
            }
            taker(side);
            return this;
        }

        void taker(int side) {
            graph.addEdgeTaker(side * 100 + LENGTH - 1, new BeltGraph.Taker() {
                @Override
                public boolean take(int cargo) {
                    return !shut[side] && arrived.get(side).add(cargo);
                }

                @Override
                public boolean ready(int cargo) {
                    return !shut[side];
                }
            });
        }

        /** Sets a sensor onto the belt right before the junction. */
        void sensor(int side) {
            graph.addTaker(side * 100, new BeltGraph.Taker() {
                @Override
                public boolean take(int cargo) {
                    return false;
                }

                @Override
                public boolean ready(int cargo) {
                    return false;
                }

                @Override
                public boolean holds() {
                    return stopped[side];
                }
            });
        }

        void stop(int side, boolean stop) {
            stopped[side] = stop;
            graph.wake(side * 100);
        }

        /** {@code first} is the input or output that goes first. */
        World rule(JunctionRule rule, int first) {
            graph.addJunction(JUNCTION);
            setRule(rule, first, first);
            return this;
        }

        void setRule(JunctionRule rule, long firstIn, long firstOut) {
            this.rule = rule;
            this.firstIn = firstIn;
            this.firstOut = firstOut;
            graph.setRule(JUNCTION, rule, firstIn, firstOut);
        }

        void shut(int side, boolean shut) {
            this.shut[side] = shut;
            if (!shut) {
                graph.wake(side * 100 + LENGTH - 1);
            }
        }

        boolean feed(int side, int kind) {
            return feedAt(side * 100 + LENGTH - 1, side, kind);
        }

        boolean feedAt(long position, int side, int kind) {
            int cargo = number * KINDS + kind;
            if (graph.feed(position, cargo)) {
                sent.get(side).add(cargo);
                number++;
                return true;
            }
            return false;
        }

        /** Keeps every input full. */
        World run(int ticks) {
            for (int tick = 0; tick < ticks; tick++) {
                for (int side = EAST; side <= NORTH; side++) {
                    if (in[side]) {
                        feed(side, side);
                    }
                }
                graph.tick();
            }
            return this;
        }

        int at(int side) {
            return arrived.get(side).size();
        }

        int count(int side, int kind) {
            return (int) arrived.get(side).stream().filter(cargo -> cargo % KINDS == kind).count();
        }

        /** From now on {@link #since} counts. */
        void settled() {
            for (int side = 0; side < counted.length; side++) {
                counted[side] = at(side);
            }
        }

        int since(int side, int kind) {
            List<Integer> all = arrived.get(side);
            return (int) all.subList(counted[side], all.size()).stream().filter(cargo -> cargo % KINDS == kind).count();
        }

        /** Every package is exactly once at an end, on a belt or in a junction. */
        void complete() {
            List<Integer> all = new ArrayList<>();
            arrived.forEach(all::addAll);
            graph.forEachCargo((pos, distance, cargo) -> all.add(cargo));
            int inside = graph.buffered(JUNCTION);
            for (int side = EAST; side <= NORTH; side++) {
                inside += graph.buffered(50 + side) + graph.buffered(60 + side);
            }
            List<Integer> before = new ArrayList<>();
            sent.forEach(before::addAll);
            assertEquals(before.size(), all.size() + inside + lost.size(), "packages in total");
            assertEquals(all.size(), (int) all.stream().distinct().count(), "none is there twice");
            assertTrue(before.containsAll(all), "no unknown ones");
        }
    }

    /** What a belt of this speed carries in {@link #RUN} ticks. */
    private static int full(int speed) {
        return RUN * speed / TransportLine.ITEM_SPACING;
    }

    /** Up to one package per block is still on its way. */
    private static void near(int expected, int actual, String what) {
        assertTrue(Math.abs(expected - actual) <= 2 * LENGTH + 5 + expected / 100, what + ": expected about " + expected + " but was " + actual);
    }

    @Test
    void theFirstOutputFillsBeforeTheOthersGetAny() {
        for (int in : SPEEDS) {
            for (int first : SPEEDS) {
                for (int side : SPEEDS) {
                    World world = new World().rule(JunctionRule.PRIORITY, EAST).in(WEST, in).out(EAST, first).out(SOUTH, side).out(NORTH, side).run(RUN);
                    String name = in + " to " + first + " and twice " + side;
                    near(full(Math.min(in, first)), world.at(EAST), name + ", straight on");
                    int rest = Math.max(0, in - first);
                    near(full(Math.min(rest, 2 * side)), world.at(SOUTH) + world.at(NORTH), name + ", to the sides");
                    assertTrue(Math.abs(world.at(SOUTH) - world.at(NORTH)) <= 1, name + ", the sides share it");
                    world.complete();
                }
            }
        }
    }

    @Test
    void nothingGoesAsideWhileTheFirstOutputKeepsUp() {
        for (int speed : SPEEDS) {
            World world = new World().rule(JunctionRule.PRIORITY, EAST).in(WEST, speed).out(EAST, speed).out(SOUTH, 120).run(RUN);
            assertEquals(0, world.at(SOUTH), "at speed " + speed);
        }
    }

    /** Two inputs that together fit on the first output, and a fast belt that brings its few packages in bunches. */
    @Test
    void nothingGoesAsideBecausePackagesMeet() {
        for (int speed : SPEEDS) {
            int beat = TransportLine.ITEM_SPACING / speed;
            for (int[] share : new int[][] {{2, 2}, {2, 4}, {4, 4}, {3, 3}, {3, 5}}) {
                World world = new World().rule(JunctionRule.PRIORITY, EAST).in(WEST, speed).in(NORTH, speed).out(EAST, speed).out(SOUTH, 120);
                for (int tick = 0; tick < RUN; tick++) {
                    if (tick % (share[0] * beat) == 0) {
                        world.feed(WEST, WEST);
                    }
                    if (tick % (share[1] * beat) == 0) {
                        world.feed(NORTH, NORTH);
                    }
                    world.graph.tick();
                }
                assertEquals(0, world.at(SOUTH), "speed " + speed + ", every " + Arrays.toString(share));
                world.complete();
            }
            for (int bunch : new int[] {2, 3, 5, 9}) {
                World world = new World().rule(JunctionRule.PRIORITY, EAST).in(WEST, 120).out(EAST, speed).out(SOUTH, 120);
                int waiting = 0;
                for (int tick = 0; tick < RUN; tick++) {
                    waiting += tick % (2 * bunch * beat) == 0 ? bunch : 0;
                    waiting -= waiting > 0 && world.feed(WEST, WEST) ? 1 : 0;
                    world.graph.tick();
                }
                assertEquals(0, world.at(SOUTH), bunch + " at once onto speed " + speed);
                world.complete();
            }
        }
    }

    @Test
    void whatWaitsForTheFirstOutputGoesAsideOnceItIsFull() {
        World world = new World().rule(JunctionRule.PRIORITY, EAST).in(WEST, 60).out(EAST, 60).out(SOUTH, 60);
        world.shut(EAST, true);
        world.run(RUN);
        near(full(60) - 20, world.at(SOUTH), "the rest");
        assertEquals(BeltGraph.JUNCTION_BUFFER, world.graph.buffered(JUNCTION), "full inside");
        world.shut(EAST, false);
        int before = world.at(SOUTH);
        world.run(RUN);
        assertTrue(world.at(SOUTH) - before <= 12, "no more once the first one runs, but was " + (world.at(SOUTH) - before));
        world.complete();
    }

    /** A few packages for a full output, then the others. Nobody sends more, so only time can move them on. */
    @Test
    void theOldestDoesNotWaitForTheBestOutputForEver() {
        World world = new World().rule(JunctionRule.PRIORITY, EAST).in(WEST, 60).out(EAST, 60).out(SOUTH, 60).out(NORTH, 60);
        world.graph.setFilter(JUNCTION, SOUTH, 7);
        world.shut(SOUTH, true);
        // fills the belt to the south, then a few of everything
        for (int number = 0; number < LENGTH + 8; number++) {
            while (!world.feed(WEST, number < LENGTH + 3 ? 7 : number % 3)) {
                world.graph.tick();
            }
        }
        for (int tick = 0; tick < 600; tick++) {
            world.graph.tick();
        }
        assertEquals(0, world.graph.buffered(JUNCTION), "nothing stays inside");
        assertTrue(world.count(EAST, 7) > 0 && world.at(EAST) == world.count(EAST, 7) + 5, "all of it went straight on: " + world.arrived);
        world.complete();
    }

    /** Two seconds: long enough for the slowest belt to make room. */
    @Test
    void thePackageWaitsTwoSecondsForTheBestOutput() {
        World world = new World().rule(JunctionRule.PRIORITY, EAST).in(WEST, 60).out(EAST, 60).out(SOUTH, 60);
        world.shut(EAST, true);
        // until the belt to the east is full
        while (world.at(SOUTH) == 0) {
            world.feed(WEST, 0);
            for (int tick = 0; tick < 200; tick++) {
                world.graph.tick();
            }
        }
        int before = world.at(SOUTH);
        assertEquals(0, world.graph.buffered(JUNCTION), "the best one is just full");
        world.feed(WEST, 0);
        int waited = 0;
        for (int tick = 0; tick < 600; tick++) {
            world.graph.tick();
            waited += world.graph.buffered(JUNCTION);
        }
        assertEquals(before + 1, world.at(SOUTH), "then it takes the other one");
        assertTrue(waited >= 39 && waited <= 42, "inside for " + waited + " ticks");
    }

    @Test
    void theFirstOutputAlsoGoesFirstAmongThoseThatNameIt() {
        for (int first : new int[] {EAST, SOUTH}) {
            World world = new World().rule(JunctionRule.PRIORITY, first).in(WEST, 30).out(EAST, 60).out(SOUTH, 60).out(NORTH, 60);
            world.graph.setFilter(JUNCTION, EAST, WEST);
            world.graph.setFilter(JUNCTION, SOUTH, WEST);
            world.run(RUN);
            near(full(30), world.at(first), "to the first one");
            assertEquals(world.at(first), world.at(EAST) + world.at(SOUTH) + world.at(NORTH), "nothing to the others");
        }
    }

    /** For a cargo void: it only gets what no other output takes, also when all others are equal. */
    @Test
    void aLastOutputOnlyGetsTheRest() {
        for (JunctionRule rule : new JunctionRule[] {JunctionRule.BALANCE, JunctionRule.PRIORITY}) {
            for (int speed : SPEEDS) {
                World world = new World().rule(rule, NORTH).in(WEST, speed).in(NORTH, speed).out(EAST, 120).out(SOUTH, 120);
                world.graph.setLast(JUNCTION, Set.of(EAST * 100L));
                int beat = TransportLine.ITEM_SPACING / speed;
                for (int tick = 0; tick < RUN; tick++) {
                    if (tick % (2 * beat) == 0) {
                        world.feed(WEST, WEST);
                        world.feed(NORTH, NORTH);
                    }
                    world.graph.tick();
                }
                assertEquals(0, world.at(EAST), rule + " at speed " + speed);
                world.shut(SOUTH, true);
                int before = world.at(EAST);
                world.run(RUN);
                assertTrue(world.at(EAST) > before + full(speed) - 30, rule + " at speed " + speed + ", all of it once the other one is full");
                world.complete();
            }
        }
    }

    @Test
    void nothingCountsAsStuckWhileSomethingLeaves() {
        World world = new World().rule(JunctionRule.PRIORITY, EAST).in(WEST, 60).out(EAST, 15).out(SOUTH, 15);
        for (int tick = 0; tick < RUN; tick++) {
            world.feed(WEST, WEST);
            world.graph.tick();
            assertEquals(BeltGraph.NO_CARGO, world.graph.waiting(JUNCTION, 0, 40), "at tick " + tick);
        }
        assertEquals(BeltGraph.JUNCTION_BUFFER, world.graph.buffered(JUNCTION), "although it is full");
        world.shut(EAST, true);
        world.shut(SOUTH, true);
        world.run(1000);
        assertTrue(world.graph.waiting(JUNCTION, 0, 40) != BeltGraph.NO_CARGO, "until both stand");
    }

    /** A junction set onto a running belt, right as a crossing. */
    @Test
    void whatLayOnTheReplacedBeltGoesStraightOn() {
        for (int ticks = 100; ticks < 140; ticks++) {
            World world = new World();
            for (int i = 0; i < LENGTH; i++) {
                world.graph.setBelt(WEST * 100 + i, i == 0 ? JUNCTION : WEST * 100 + i - 1, WEST * 100 + i + 1, 30);
            }
            world.graph.addFeedPoint(WEST * 100 + LENGTH - 1);
            world.graph.setBelt(JUNCTION, EAST * 100, WEST * 100, 30);
            world.out(EAST, 30).out(SOUTH, 30);
            for (int tick = 0; tick < ticks; tick++) {
                world.feed(WEST, WEST);
                world.graph.tick();
            }
            world.graph.removeBelt(JUNCTION);
            world.graph.addJunction(JUNCTION);
            world.setRule(JunctionRule.CROSSING, 0, 0);
            for (int tick = 0; tick < 300; tick++) {
                world.graph.tick();
            }
            assertEquals(0, world.at(SOUTH), "set after " + ticks + " ticks");
            world.complete();
        }
    }

    @Test
    void theFirstInputIsNeverSlowedByTheOthers() {
        for (int first : SPEEDS) {
            for (int side : SPEEDS) {
                for (int out : SPEEDS) {
                    World alone = new World().rule(JunctionRule.PRIORITY, WEST).in(WEST, first).out(EAST, out).run(RUN);
                    World world = new World().rule(JunctionRule.PRIORITY, WEST).in(WEST, first).in(SOUTH, side).in(NORTH, side).out(EAST, out).run(RUN);
                    String name = first + " with twice " + side + " into " + out;
                    near(alone.at(EAST), world.count(EAST, WEST), name + ", the first one");
                    near(full(Math.min(Math.max(0, out - first), 2 * side)), world.count(EAST, SOUTH) + world.count(EAST, NORTH), name + ", the gaps");
                    assertTrue(Math.abs(world.count(EAST, SOUTH) - world.count(EAST, NORTH)) <= 1, name + ", the sides take turns");
                    world.complete();
                }
            }
        }
    }

    @Test
    void theOthersMoveWhileTheFirstInputIsEmpty() {
        World world = new World().rule(JunctionRule.PRIORITY, WEST).in(WEST, 30).in(SOUTH, 30).out(EAST, 30);
        world.in[WEST] = false;
        world.run(RUN);
        near(full(30), world.count(EAST, SOUTH), "alone");
        world.in[WEST] = true;
        world.run(RUN);
        int before = world.count(EAST, SOUTH);
        world.run(RUN);
        assertEquals(before, world.count(EAST, SOUTH), "none while the first one is full");
    }

    @Test
    void aFilterGoesBeforeTheFirstSideAndOverflowsToTheRest() {
        World world = new World().rule(JunctionRule.PRIORITY, EAST).in(WEST, 60).out(EAST, 60).out(SOUTH, 60).out(NORTH, 60);
        world.graph.setFilter(JUNCTION, SOUTH, 7);
        for (int tick = 0; tick < RUN; tick++) {
            world.feed(WEST, tick % 2 == 0 ? 7 : 8);
            world.graph.tick();
        }
        assertEquals(0, world.count(EAST, 7) + world.count(NORTH, 7), "named packages use their output");
        assertEquals(0, world.count(SOUTH, 8), "and nothing else does");
        int before = world.at(EAST) + world.at(NORTH);
        world.shut(SOUTH, true);
        for (int tick = 0; tick < RUN; tick++) {
            world.feed(WEST, 7);
            world.graph.tick();
        }
        near(full(60) - 20, world.at(EAST) + world.at(NORTH) - before, "a full output passes them on");
        world.complete();
    }

    @Test
    void withBalanceANamedPackageWaitsForItsOutput() {
        World world = new World().rule(JunctionRule.BALANCE, 0).in(WEST, 60).out(EAST, 60).out(SOUTH, 60);
        world.graph.setFilter(JUNCTION, SOUTH, WEST);
        world.shut(SOUTH, true);
        world.run(RUN);
        assertEquals(0, world.at(EAST));
        world.complete();
    }

    @ParameterizedTest
    @ValueSource(ints = {15, 30, 60, 120})
    void theLanesOfACrossingNeverMixOrWait(int across) {
        for (int speed : SPEEDS) {
            for (int out : SPEEDS) {
                World world = new World().rule(JunctionRule.CROSSING, 0).in(WEST, speed).out(EAST, out).in(NORTH, across).out(SOUTH, across).run(RUN);
                String name = speed + " to " + out + " across " + across;
                near(full(Math.min(speed, out)), world.at(EAST), name);
                near(full(across), world.at(SOUTH), name + ", the other lane");
                assertEquals(world.sent.get(WEST).subList(0, world.at(EAST)), world.arrived.get(EAST), name + ", all in order");
                assertEquals(world.sent.get(NORTH).subList(0, world.at(SOUTH)), world.arrived.get(SOUTH), name + ", the other lane in order");
                world.complete();
            }
        }
    }

    @Test
    void aBlockedLaneDoesNotHoldUpTheOther() {
        World world = new World().rule(JunctionRule.CROSSING, 0).in(WEST, 120).out(EAST, 120).in(NORTH, 120).out(SOUTH, 120);
        world.shut(EAST, true);
        world.run(RUN);
        assertEquals(0, world.at(EAST));
        near(full(120), world.at(SOUTH), "the open lane");
        world.shut(EAST, false);
        world.run(RUN);
        near(full(120), world.at(EAST), "opened again");
        assertEquals(world.sent.get(WEST).subList(0, world.at(EAST)), world.arrived.get(EAST), "in order");
        world.complete();
    }

    @Test
    void aLaneWithoutAnOutputKeepsItsCargoOutOfTheOther() {
        World world = new World().rule(JunctionRule.CROSSING, 0).in(WEST, 60).in(EAST, 60).in(NORTH, 60).out(SOUTH, 60).run(RUN);
        assertEquals(world.at(SOUTH), world.count(SOUTH, NORTH), "only from across");
        near(full(60), world.at(SOUTH), "at full speed");
        world.complete();
    }

    @Test
    void filtersDoNothingInACrossing() {
        World world = new World().rule(JunctionRule.CROSSING, 0).in(WEST, 60).out(EAST, 60).in(NORTH, 60).out(SOUTH, 60);
        world.graph.setFilter(JUNCTION, SOUTH, WEST);
        world.graph.setFilter(JUNCTION, EAST, NORTH);
        world.run(RUN);
        assertEquals(world.at(EAST), world.count(EAST, WEST));
        near(full(60), world.at(EAST), "at full speed");
    }

    @Test
    void whatIsInsideLeavesUnderTheNewRule() {
        for (JunctionRule before : JunctionRule.values()) {
            for (JunctionRule after : JunctionRule.values()) {
                World world = new World().rule(before, EAST).in(WEST, 60).in(NORTH, 60).out(EAST, 60).out(SOUTH, 60);
                world.shut(EAST, true);
                world.shut(SOUTH, true);
                world.run(1000);
                world.setRule(after, WEST, EAST);
                world.complete();
                world.in[WEST] = false;
                world.in[NORTH] = false;
                world.shut(EAST, false);
                world.shut(SOUTH, false);
                world.run(2000);
                assertEquals(world.number, world.at(EAST) + world.at(SOUTH), before + " to " + after + ", all arrived");
                assertEquals(0, world.graph.buffered(JUNCTION));
            }
        }
    }

    @Test
    void aBlockedFilterDoesNotStarveTheJunctionBesideIt() {
        BeltGraph graph = new BeltGraph((pos, distance, cargo) -> {
        });
        World.hooks(graph);
        int[] got = new int[KINDS];
        graph.addJunction(0);
        graph.addJunction(EAST);
        graph.setLinks(0, EAST);
        graph.setSideKey((junction, cell) -> cell >= 100 ? cell / 100 : cell);
        for (int i = 0; i < LENGTH; i++) {
            graph.setBelt(300 + i, i == 0 ? 0 : 299 + i, 301 + i, 30);
            graph.setBelt(200 + i, 201 + i, i == 0 ? 0 : 199 + i, 0);
            graph.setBelt(500 + i, i == 0 ? EAST : 499 + i, 501 + i, 30);
            graph.setBelt(600 + i, 601 + i, i == 0 ? EAST : 599 + i, 30);
        }
        graph.setFilter(0, SOUTH, 1);
        graph.addFeedPoint(309);
        graph.addFeedPoint(509);
        graph.addEdgeTaker(609, cargo -> ++got[cargo % KINDS] > 0);
        for (int tick = 0; tick < RUN; tick++) {
            graph.feed(309, tick % 3 == 0 ? 1 : 2);
            graph.feed(509, 3);
            graph.tick();
        }
        near(full(30), got[3], "the neighbour's own belt");
    }

    /** Why a package that waited for the neighbour no longer goes there. */
    private enum Way {
        ANOTHER_OUTPUT, MADE_ROOM, OTHER_FILTER, NO_FILTER, OTHER_RULE
    }

    /**
     * Three junctions in a row, all full. The first one may give its next package to the second one or to an output of its own,
     * and has nothing for them after that. The second one's own belt must not go on waiting for it, whenever that happens.
     */
    @ParameterizedTest
    @EnumSource(Way.class)
    void aBeltDoesNotWaitForWhatGoesElsewhere(Way way) {
        for (int moment = 200; moment < 240; moment++) {
            BeltGraph graph = new BeltGraph((pos, distance, cargo) -> {
            });
            World.hooks(graph);
            long third = 6;
            long feeder = 8;
            boolean[] open = new boolean[1];
            // the end takes one package every 8 ticks
            int[] room = new int[1];
            int[] got = new int[KINDS];
            graph.addJunction(0);
            graph.addJunction(EAST);
            graph.addJunction(third);
            graph.setLinks(0, EAST);
            graph.setLinks(EAST, third);
            graph.addJunctionFeeder(0, feeder);
            graph.addJunctionTaker(0, NORTH, cargo -> open[0]);
            graph.addJunctionTaker(0, SOUTH, cargo -> false);
            graph.addJunctionTaker(third, 7, cargo -> room[0]-- > 0 && ++got[cargo] > 0);
            graph.setFilter(0, EAST, 2);
            graph.setFilter(0, NORTH, 2);
            graph.setRule(0, way == Way.MADE_ROOM ? JunctionRule.PRIORITY : JunctionRule.BALANCE, BeltGraph.NOWHERE, BeltGraph.NOWHERE);
            for (int i = 0; i < LENGTH; i++) {
                graph.setBelt(500 + i, i == 0 ? EAST : 499 + i, 501 + i, 60);
            }
            graph.addFeedPoint(500 + LENGTH - 1);
            int before = 0;
            for (int tick = 0; tick < moment + 2000; tick++) {
                graph.feed(500 + LENGTH - 1, 3);
                if (tick < moment && graph.buffered(0) == 0) {
                    graph.feedJunction(0, feeder, 2);
                } else if (tick == moment) {
                    while (graph.buffered(0) < BeltGraph.JUNCTION_BUFFER) {
                        graph.feedJunction(0, feeder, 1);
                    }
                    before = got[3];
                    switch (way) {
                        case ANOTHER_OUTPUT -> open[0] = true;
                        case MADE_ROOM -> {
                            open[0] = true;
                            graph.feedJunction(0, feeder, 1);
                        }
                        case OTHER_FILTER -> graph.setFilter(0, EAST, 5);
                        case NO_FILTER -> graph.clearFilter(0, EAST);
                        case OTHER_RULE -> graph.setRule(0, JunctionRule.CROSSING, BeltGraph.NOWHERE, BeltGraph.NOWHERE);
                    }
                }
                room[0] = tick % 8 == 0 ? 1 : 0;
                graph.tick();
            }
            assertTrue(got[3] - before > 230, "at tick " + moment + " only " + (got[3] - before) + " came from the belt");
        }
    }

    /**
     * Stalls, new rules, new directions and reloads at random, with sensors at both inputs for every second seed. Nothing may
     * get lost, doubled or stuck.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20})
    void nothingGetsLostWhateverChanges(int seed) {
        Random random = new Random(seed);
        World world = new World().rule(JunctionRule.BALANCE, 0).in(WEST, SPEEDS[random.nextInt(4)]).in(NORTH, SPEEDS[random.nextInt(4)])
                .out(EAST, SPEEDS[random.nextInt(4)]).out(SOUTH, SPEEDS[random.nextInt(4)]);
        boolean sensors = seed % 2 == 0;
        if (sensors) {
            world.sensor(WEST);
            world.sensor(NORTH);
        }
        for (int round = 0; round < 400; round++) {
            if (sensors) {
                world.stop(random.nextBoolean() ? WEST : NORTH, random.nextBoolean());
            }
            switch (random.nextInt(6)) {
                case 0 -> world.shut(EAST, random.nextBoolean());
                case 1 -> world.shut(SOUTH, random.nextBoolean());
                case 2 -> world.setRule(JunctionRule.values()[random.nextInt(3)], 1 + random.nextInt(4), 1 + random.nextInt(4));
                case 3 -> {
                    world.in[WEST] = random.nextBoolean();
                    world.in[NORTH] = random.nextBoolean();
                }
                case 4 -> {
                    reload(world);
                    if (sensors) {
                        world.sensor(WEST);
                        world.sensor(NORTH);
                    }
                }
                default -> {
                    if (random.nextBoolean()) {
                        world.graph.setFilter(JUNCTION, 1 + random.nextInt(2), random.nextInt(5));
                    } else {
                        world.graph.clearFilter(JUNCTION, 1 + random.nextInt(2));
                    }
                }
            }
            world.run(1 + random.nextInt(60));
            world.complete();
        }
        world.graph.clearFilter(JUNCTION, EAST);
        world.graph.clearFilter(JUNCTION, SOUTH);
        world.shut(EAST, false);
        world.shut(SOUTH, false);
        world.in[WEST] = false;
        world.in[NORTH] = false;
        world.stop(WEST, false);
        world.stop(NORTH, false);
        world.run(3000);
        assertEquals(world.number, world.at(EAST) + world.at(SOUTH), "all arrived");
        assertEquals(List.of(), world.lost);
    }

    private static void reload(World world) {
        BeltGraph.Saved saved = world.graph.save();
        BeltGraph loaded = new BeltGraph((pos, distance, cargo) -> world.lost.add(cargo));
        World.hooks(loaded);
        loaded.load(saved, pos -> world.speeds[(int) (pos / 100)]);
        loaded.addJunction(JUNCTION);
        world.graph = loaded;
        world.setRule(world.rule, world.firstIn, world.firstOut);
        for (int side = EAST; side <= NORTH; side++) {
            if (side == EAST || side == SOUTH) {
                world.taker(side);
            } else {
                loaded.addFeedPoint(side * 100 + LENGTH - 1);
            }
        }
    }

    @Test
    void aReloadChangesNothing() {
        for (JunctionRule rule : JunctionRule.values()) {
            World kept = new World().rule(rule, EAST).in(WEST, 60).in(NORTH, 30).out(EAST, 30).out(SOUTH, 60);
            World saved = new World().rule(rule, EAST).in(WEST, 60).in(NORTH, 30).out(EAST, 30).out(SOUTH, 60);
            kept.run(777);
            saved.run(777);
            reload(saved);
            kept.run(4000);
            saved.run(4000);
            int[] before = kept.arrived.stream().mapToInt(List::size).toArray();
            int[] after = saved.arrived.stream().mapToInt(List::size).toArray();
            for (int side = 0; side < before.length; side++) {
                assertTrue(Math.abs(before[side] - after[side]) <= 2, rule + ": " + Arrays.toString(before) + " but was " + Arrays.toString(after));
            }
        }
    }

    @Test
    void aBalancerSharesBothInputsEvenly() {
        for (int one : SPEEDS) {
            for (int two : SPEEDS) {
                World world = new World().rule(JunctionRule.BALANCE, 0).in(WEST, one).in(NORTH, two).out(EAST, 120).out(SOUTH, 120).run(RUN);
                near(full(one) + full(two), world.at(EAST) + world.at(SOUTH), one + " and " + two);
                assertTrue(Math.abs(world.at(EAST) - world.at(SOUTH)) <= 2, one + " and " + two + ": " + world.at(EAST) + " and " + world.at(SOUTH));
            }
        }
    }

    /** Two lines with one kind each and in step: as long as the outputs keep up, each of them gets both. */
    @Test
    void aBalancerMixesItsInputs() {
        for (int speed : SPEEDS) {
            for (int out : SPEEDS) {
                if (out < speed) {
                    continue;
                }
                World world = new World().rule(JunctionRule.BALANCE, 0).in(WEST, speed).in(NORTH, speed).out(EAST, out).out(SOUTH, out).run(RUN);
                String name = "speed " + speed + " to " + out;
                near(world.count(EAST, WEST), world.count(EAST, NORTH), name + ", at the first output");
                near(world.count(SOUTH, WEST), world.count(SOUTH, NORTH), name + ", at the second output");
            }
        }
    }

    @Test
    void filtersCanBeSwitchedOff() {
        World world = new World().rule(JunctionRule.BALANCE, 0).in(WEST, 60).out(EAST, 60);
        world.graph.setFilter(JUNCTION, EAST, NORTH);
        world.run(1000);
        assertEquals(0, world.at(EAST), "the only output does not take it");
        world.graph.setFiltering(JUNCTION, false);
        world.run(1000);
        near(1000 / 4, world.at(EAST), "as if there was no filter");
        world.graph.setFiltering(JUNCTION, true);
        int before = world.at(EAST);
        world.run(1000);
        assertTrue(world.at(EAST) - before <= LENGTH + 1, "only what was on the belt still arrives");
        world.complete();
    }

    @Test
    void aFilterSwitchedOnAgainSortsAsBefore() {
        World world = new World().rule(JunctionRule.BALANCE, 0).in(WEST, 60).in(NORTH, 60).out(EAST, 120).out(SOUTH, 120);
        world.graph.setFilter(JUNCTION, EAST, NORTH);
        world.run(1000);
        assertEquals(0, world.count(EAST, WEST) + world.count(SOUTH, NORTH), "each kind has its output");
        world.graph.setFiltering(JUNCTION, false);
        world.run(1000);
        assertTrue(world.count(EAST, WEST) > 50 && world.count(SOUTH, NORTH) > 50, "mixed without filters: " + world.arrived);
        world.graph.setFiltering(JUNCTION, true);
        // what is still on the belts
        world.run(100);
        int mixed = world.count(EAST, WEST) + world.count(SOUTH, NORTH);
        int sorted = world.count(EAST, NORTH) + world.count(SOUTH, WEST);
        world.run(RUN);
        assertEquals(mixed, world.count(EAST, WEST) + world.count(SOUTH, NORTH), "sorted again");
        near(2 * full(60), world.count(EAST, NORTH) + world.count(SOUTH, WEST) - sorted, "at full speed");
        world.complete();
    }

    @Test
    void aFilterOnAFreeSideHoldsNothingBack() {
        for (JunctionRule rule : new JunctionRule[] {JunctionRule.BALANCE, JunctionRule.PRIORITY}) {
            World world = new World().rule(rule, EAST).in(WEST, 60).out(EAST, 60).out(SOUTH, 60);
            world.graph.setFilter(JUNCTION, NORTH, WEST);
            world.run(RUN);
            near(full(60), world.at(EAST) + world.at(SOUTH), rule + ", all of it leaves");
            near(rule == JunctionRule.BALANCE ? full(60) / 2 : 0, world.at(SOUTH), rule + ", shared as without the filter");
            world.out(NORTH, 60);
            world.run(100);
            int others = world.at(EAST) + world.at(SOUTH);
            int named = world.at(NORTH);
            world.run(RUN);
            assertEquals(others, world.at(EAST) + world.at(SOUTH), rule + ", none to the others once the output is there");
            near(full(60), world.at(NORTH) - named, rule + ", all of it to the output that names it");
            world.complete();
        }
    }

    @Test
    void whatWaitsTheLongestIsKnown() {
        for (JunctionRule rule : JunctionRule.values()) {
            World world = new World().rule(rule, 0).in(WEST, 60).in(NORTH, 60).out(EAST, 60).out(SOUTH, 60);
            world.shut(EAST, true);
            world.shut(SOUTH, true);
            world.run(300);
            int first = world.graph.waiting(JUNCTION, 1, 0);
            assertTrue(first != BeltGraph.NO_CARGO, rule + ", one is inside");
            world.run(40);
            assertEquals(first, world.graph.waiting(JUNCTION, 1, 40), rule + ", and still waits");
            assertEquals(BeltGraph.NO_CARGO, world.graph.waiting(JUNCTION, 1, 1000), rule + ", but not that long");
            if (rule == JunctionRule.CROSSING) {
                assertEquals(WEST, world.graph.waiting(JUNCTION, 1, 40) % KINDS, "the lane from west to east");
                assertEquals(NORTH, world.graph.waiting(JUNCTION, 0, 40) % KINDS, "the lane from north to south");
            }
        }
    }

    /** What waits inside, oldest first. */
    private static List<Integer> inside(World world) {
        return Arrays.stream(world.graph.save().bufferCargo()).boxed().toList();
    }

    private static int onBelts(World world, int side) {
        int[] count = new int[1];
        world.graph.forEachCargo((pos, distance, cargo) -> count[0] += pos / 100 == side ? 1 : 0);
        return count[0];
    }

    @Test
    void aJunctionHoldsNineTwoPerInputOrOnePerLane() {
        for (JunctionRule rule : new JunctionRule[] {JunctionRule.BALANCE, JunctionRule.PRIORITY}) {
            for (int inputs = 1; inputs <= 3; inputs++) {
                World world = new World().rule(rule, WEST).in(WEST, 60).out(EAST, 60);
                if (inputs > 1) {
                    world.in(NORTH, 60);
                }
                if (inputs > 2) {
                    world.in(SOUTH, 60);
                }
                String name = rule + " with " + inputs + " inputs";
                world.shut(EAST, true);
                world.run(1000);
                assertEquals(inputs == 1 ? 9 : 2 * inputs, world.graph.buffered(JUNCTION), name);
                leavesInOrder(world, EAST, inside(world), name);
            }
        }
        World crossing = new World().rule(JunctionRule.CROSSING, 0).in(WEST, 60).out(EAST, 60).in(NORTH, 60).out(SOUTH, 60);
        crossing.shut(EAST, true);
        crossing.shut(SOUTH, true);
        crossing.run(1000);
        assertEquals(2, crossing.graph.buffered(JUNCTION), "one per lane");
        List<Integer> inside = inside(crossing);
        leavesInOrder(crossing, EAST, inside.stream().filter(cargo -> cargo % KINDS == WEST).toList(), "from west to east");
        leavesInOrder(crossing, SOUTH, inside.stream().filter(cargo -> cargo % KINDS == NORTH).toList(), "from north to south");
    }

    /** Opens the output. What was inside follows after what was on the belt, for each input in the order it came in. */
    private static void leavesInOrder(World world, int output, List<Integer> inside, String name) {
        assertTrue(!inside.isEmpty(), name + ", something is inside");
        int ahead = world.at(output) + onBelts(world, output);
        world.shut(output, false);
        world.run(1000);
        List<Integer> after = world.arrived.get(output).subList(ahead, world.at(output));
        for (int kind = EAST; kind <= NORTH; kind++) {
            int input = kind;
            if (world.rule == JunctionRule.PRIORITY && input != WEST) {
                // the first input is full, so the others wait on
                continue;
            }
            List<Integer> waited = inside.stream().filter(cargo -> cargo % KINDS == input).toList();
            assertEquals(waited, after.stream().filter(cargo -> cargo % KINDS == input).limit(waited.size()).toList(), name + ", from " + input);
        }
        world.complete();
    }

    private static List<Integer> fromWest(List<Integer> cargo) {
        return cargo.stream().filter(one -> one % KINDS == WEST).toList();
    }

    /** Nine packages from one input, then a change that leaves less room for it. Another input has its own. */
    @Test
    void whatIsTooMuchLeavesFirst() {
        for (JunctionRule rule : JunctionRule.values()) {
            World world = new World().rule(rule == JunctionRule.CROSSING ? JunctionRule.BALANCE : rule, WEST).in(WEST, 60).out(EAST, 60);
            world.shut(EAST, true);
            world.run(1000);
            List<Integer> before = inside(world);
            assertEquals(9, before.size(), rule + ", full");
            if (rule == JunctionRule.CROSSING) {
                world.setRule(rule, 0, 0);
            } else {
                world.in(NORTH, 60);
            }
            world.run(1000);
            assertEquals(before, fromWest(inside(world)), rule + ", nothing new while the output is shut");
            assertEquals(rule == JunctionRule.CROSSING ? 9 : 11, world.graph.buffered(JUNCTION), rule + ", the new input has its places");
            int ahead = world.at(EAST) + onBelts(world, EAST);
            world.shut(EAST, false);
            for (int tick = 0; tick < 1000; tick++) {
                world.run(1);
                List<Integer> now = fromWest(inside(world));
                assertTrue(now.size() <= (rule == JunctionRule.CROSSING ? 1 : 2) || before.containsAll(now), rule + ", a new one came in too early: " + now + " at tick " + tick);
            }
            assertEquals(before, fromWest(world.arrived.get(EAST).subList(ahead, world.at(EAST))).subList(0, before.size()), rule + ", the old ones first and in order");
            assertTrue(world.at(EAST) > ahead + before.size() + 50, rule + ", then the new ones");
            world.complete();
        }
    }

    /** What came from the north can't leave, and then its input goes. */
    @ParameterizedTest
    @EnumSource(value = JunctionRule.class, names = "CROSSING", mode = EnumSource.Mode.EXCLUDE)
    void whatIsLeftOfABrokenInputHoldsUpNobody(JunctionRule rule) {
        World world = new World().rule(rule, 0).in(WEST, 60).in(NORTH, 60).out(EAST, 60).out(SOUTH, 60);
        world.graph.setFilter(JUNCTION, SOUTH, NORTH);
        world.graph.setFilter(JUNCTION, EAST, WEST);
        world.shut(SOUTH, true);
        world.run(1000);
        world.graph.removeBelt(NORTH * 100);
        world.in[NORTH] = false;
        List<Integer> left = inside(world).stream().filter(one -> one % KINDS == NORTH).toList();
        assertEquals(2, left.size(), "still inside");
        world.settled();
        world.run(RUN);
        near(full(60), world.since(EAST, WEST), "the other input goes on");
        assertTrue(inside(world).containsAll(left), "still inside later");
        world.shut(SOUTH, false);
        world.run(1000);
        assertTrue(world.arrived.get(SOUTH).containsAll(left), "it leaves once it can");
        world.complete();
    }

    /** Both use the same output, and the input that is still there never pauses. */
    @ParameterizedTest
    @EnumSource(value = JunctionRule.class, names = "CROSSING", mode = EnumSource.Mode.EXCLUDE)
    void whatIsLeftOfABrokenInputGoesFirst(JunctionRule rule) {
        World world = new World().rule(rule, WEST).in(WEST, 60).in(NORTH, 60).out(EAST, 60);
        world.shut(EAST, true);
        world.run(1000);
        world.graph.removeBelt(NORTH * 100);
        world.in[NORTH] = false;
        List<Integer> left = inside(world).stream().filter(one -> one % KINDS == NORTH).toList();
        assertEquals(2, left.size(), "still inside");
        int ahead = world.at(EAST) + onBelts(world, EAST);
        world.shut(EAST, false);
        world.run(1000);
        assertEquals(left, world.arrived.get(EAST).subList(ahead, ahead + left.size()), "the next ones to leave");
        world.complete();
    }

    @Test
    void aReloadKeepsTheSideOfWhatIsInside() {
        for (int first : new int[] {WEST, NORTH}) {
            World world = new World().rule(JunctionRule.CROSSING, 0).in(WEST, 60).in(NORTH, 60).out(EAST, 60).out(SOUTH, 60);
            world.shut(EAST, true);
            world.shut(SOUTH, true);
            // one lane fills before the other
            world.in[first == WEST ? NORTH : WEST] = false;
            world.run(500);
            world.in[WEST] = true;
            world.in[NORTH] = true;
            world.run(500);
            assertEquals(first, inside(world).getFirst() % KINDS, "the older one");
            assertEquals(2, inside(world).size(), "one in each lane");
            reload(world);
            world.in[WEST] = false;
            world.in[NORTH] = false;
            world.shut(EAST, false);
            world.shut(SOUTH, false);
            world.run(1000);
            assertEquals(world.sent.get(WEST), world.arrived.get(EAST), "straight across from the west");
            assertEquals(world.sent.get(NORTH), world.arrived.get(SOUTH), "straight across from the north");
        }
    }

    @Test
    void aSmallerRoomHoldsLess() {
        World world = new World().rule(JunctionRule.BALANCE, 0).in(WEST, 60).out(EAST, 60);
        world.graph.setRoom(JUNCTION, 1);
        world.shut(EAST, true);
        world.run(1000);
        assertEquals(1, world.graph.buffered(JUNCTION));
        world.complete();
    }

    /** The junction at 0 waits for its first output. The one beside it, its second output, must not wait for it. */
    @Test
    void whatWaitsForTheFirstOutputDoesNotStarveTheJunctionBesideIt() {
        for (JunctionRule second : new JunctionRule[] {JunctionRule.BALANCE, JunctionRule.PRIORITY}) {
            BeltGraph graph = new BeltGraph((pos, distance, cargo) -> {
            });
            World.hooks(graph);
            int[] got = new int[KINDS];
            graph.addJunction(0);
            graph.addJunction(EAST);
            graph.setLinks(0, EAST);
            graph.setRule(0, JunctionRule.PRIORITY, WEST, SOUTH);
            graph.setRule(EAST, second, 0, 6);
            for (int i = 0; i < LENGTH; i++) {
                graph.setBelt(300 + i, i == 0 ? 0 : 299 + i, 301 + i, 30);
                graph.setBelt(200 + i, 201 + i, i == 0 ? 0 : 199 + i, 0);
                graph.setBelt(500 + i, i == 0 ? EAST : 499 + i, 501 + i, 30);
                graph.setBelt(600 + i, 601 + i, i == 0 ? EAST : 599 + i, 30);
            }
            graph.addFeedPoint(309);
            graph.addFeedPoint(509);
            graph.addEdgeTaker(609, cargo -> ++got[cargo % KINDS] > 0);
            for (int fed = 0, tick = 0; tick < RUN; tick++) {
                fed += fed < 6 && graph.feed(309, 1) ? 1 : 0;
                graph.feed(509, 3);
                graph.tick();
            }
            near(full(30), got[3], second + ", the neighbour's own belt");
        }
    }

    /** With two inputs one package fills it. The rest has to take turns at the junction beside it, which is slower than all of them. */
    @Test
    void aFullOneTakesItsTurnsBesideAnother() {
        BeltGraph graph = new BeltGraph((pos, distance, cargo) -> {
        });
        World.hooks(graph);
        int[] got = new int[KINDS];
        int[] room = new int[1];
        graph.addJunction(0);
        graph.addJunction(EAST);
        graph.setLinks(0, EAST);
        graph.setRule(0, JunctionRule.PRIORITY, BeltGraph.NOWHERE, SOUTH);
        graph.addJunctionTaker(0, SOUTH, cargo -> false);
        graph.addJunctionTaker(EAST, 6, cargo -> room[0]-- > 0 && ++got[cargo] > 0);
        for (int line : new int[] {WEST, NORTH, 5}) {
            for (int i = 0; i < LENGTH; i++) {
                int first = line * 100;
                graph.setBelt(first + i, i == 0 ? line == 5 ? EAST : 0 : first + i - 1, first + i + 1, line == 5 ? 15 : 120);
            }
            graph.addFeedPoint(line * 100 + LENGTH - 1);
        }
        for (int tick = 0; tick < RUN; tick++) {
            graph.feed(WEST * 100 + LENGTH - 1, 1);
            graph.feed(NORTH * 100 + LENGTH - 1, 1);
            graph.feed(500 + LENGTH - 1, 3);
            room[0] = tick % 16 == 0 ? 1 : 0;
            graph.tick();
        }
        assertTrue(Math.abs(got[1] - got[3]) <= 10, "in turn: " + got[1] + " and " + got[3]);
    }

    /**
     * The junction at 0 gives to a ring, which gives it something else in the same moment. A belt that let its package go first
     * must not wait for that one.
     */
    @Test
    void aBeltDoesNotWaitWhenTheRingBringsSomethingElse() {
        long ring = EAST;
        long beside = 6;
        long back = 8;
        for (int moment = 0; moment < 40; moment++) {
            for (int gap = 0; gap < 60; gap++) {
                BeltGraph graph = new BeltGraph((pos, distance, cargo) -> {
                });
                World.hooks(graph);
                boolean[] open = new boolean[1];
                int[] got = new int[KINDS];
                for (long junction : new long[] {0, ring, beside, back}) {
                    graph.addJunction(junction);
                }
                graph.setLinks(0, ring, beside);
                graph.setLinks(ring, back);
                graph.setLinks(back, 0);
                graph.setFilter(0, NORTH, 2);
                graph.addJunctionTaker(0, NORTH, cargo -> false);
                graph.addJunctionTaker(beside, 7, cargo -> open[0] && ++got[cargo] > 0);
                graph.setRule(ring, JunctionRule.PRIORITY, BeltGraph.NOWHERE, 9);
                graph.addJunctionTaker(ring, 9, cargo -> false);
                graph.addJunctionFeeder(ring, 10);
                graph.setRule(back, JunctionRule.PRIORITY, BeltGraph.NOWHERE, 11);
                graph.addJunctionTaker(back, 11, cargo -> false);
                graph.addJunctionFeeder(back, 12);
                for (int i = 0; i < LENGTH; i++) {
                    graph.setBelt(500 + i, i == 0 ? beside : 499 + i, 501 + i, 60);
                    graph.setBelt(1300 + i, i == 0 ? back : 1299 + i, 1301 + i, 60);
                }
                graph.addFeedPoint(500 + LENGTH - 1);
                graph.addFeedPoint(1300 + LENGTH - 1);
                for (int tick = 0; tick < 400; tick++) {
                    graph.feed(500 + LENGTH - 1, 3);
                    if (tick == 200) {
                        graph.feedJunction(ring, 10, 4);
                        graph.feedJunction(back, 12, 1);
                    } else if (tick == 160 + gap) {
                        graph.feed(1300 + LENGTH - 1, 2);
                    }
                    open[0] |= tick == 200 + moment;
                    graph.tick();
                }
                int before = got[3];
                for (int tick = 0; tick < 200; tick++) {
                    graph.feed(500 + LENGTH - 1, 3);
                    graph.tick();
                }
                assertTrue(got[3] - before > 20, moment + " and " + gap + ": only " + (got[3] - before) + " came from the belt");
            }
        }
    }

    @Test
    void aLaneThatTurnsRoundSendsNothingBack() {
        BeltGraph graph = new BeltGraph((pos, distance, cargo) -> {
        });
        World.hooks(graph);
        boolean[] open = {true};
        int[] east = new int[KINDS];
        int[] west = new int[KINDS];
        graph.addJunction(0);
        graph.setRule(0, JunctionRule.CROSSING, BeltGraph.NOWHERE, BeltGraph.NOWHERE);
        graph.addJunctionFeeder(0, WEST);
        graph.addJunctionTaker(0, EAST, cargo -> open[0] && ++east[cargo] > 0);
        graph.tick();
        assertTrue(graph.feedJunction(0, WEST, 1));
        open[0] = false;
        assertTrue(graph.feedJunction(0, WEST, 2));
        graph.removeJunctionFeeder(0, WEST);
        graph.addJunctionTaker(0, WEST, cargo -> ++west[cargo] > 0);
        for (int tick = 0; tick < 100; tick++) {
            graph.tick();
        }
        assertEquals(0, west[2], "back where it came from");
        open[0] = true;
        graph.tick();
        assertEquals(1, east[2], "straight across");

        open[0] = false;
        graph.removeJunctionTaker(0, WEST);
        graph.addJunctionFeeder(0, WEST);
        graph.tick();
        assertTrue(graph.feedJunction(0, WEST, 3));
        graph.removeJunctionFeeder(0, WEST);
        graph.removeJunctionTaker(0, EAST);
        graph.addJunctionTaker(0, WEST, cargo -> ++west[cargo] > 0);
        graph.tick();
        graph.tick();
        assertEquals(1, west[3], "the only way out");
    }

    /** Each of four junctions gives to the next one and to a belt of its own, one of the two goes first. */
    @Test
    void aFullRingWaitsUntilSomethingCanLeave() {
        for (JunctionRule rule : new JunctionRule[] {JunctionRule.BALANCE, JunctionRule.PRIORITY}) {
            for (int first = 0; first < 4; first++) {
                boolean[] open = new boolean[1];
                List<Integer> arrived = new ArrayList<>();
                BeltGraph graph = new BeltGraph((pos, distance, cargo) -> {
                });
                for (int i = 0; i < 4; i++) {
                    graph.addJunction(i);
                    graph.setLinks(i, (i + 1) % 4);
                    graph.setRule(i, rule, BeltGraph.NOWHERE, first < 2 ? (i + 1) % 4 : 100 * (i + 1));
                    graph.setBelt(100 * (i + 1), BeltGraph.NOWHERE, i, 60);
                    graph.addEdgeTaker(100 * (i + 1), cargo -> open[0] && arrived.add(cargo));
                }
                graph.setBelt(1000, first % 2, 1001, 60);
                graph.addFeedPoint(1000);
                int fed = 0;
                for (int tick = 0; tick < 2000; tick++) {
                    fed += graph.feed(1000, fed) ? 1 : 0;
                    graph.tick();
                }
                String what = rule + " " + first;
                for (int i = 0; i < 4; i++) {
                    assertEquals(i == first % 2 ? 2 * BeltGraph.JUNCTION_PLACES : BeltGraph.JUNCTION_BUFFER, graph.buffered(i), what + ", full");
                }
                open[0] = true;
                for (int i = 0; i < 4; i++) {
                    graph.wake(100 * (i + 1));
                }
                for (int tick = 0; tick < 2000; tick++) {
                    graph.tick();
                }
                int inside = graph.buffered(0) + graph.buffered(1) + graph.buffered(2) + graph.buffered(3);
                // with the ring first, packages go round again as soon as it has room
                boolean round = rule == JunctionRule.PRIORITY && first < 2;
                assertTrue(round ? inside > 0 : inside == 0, what + ", inside " + inside);
                assertEquals(fed, arrived.size() + inside, what + ", nothing lost or doubled");
                assertEquals(arrived.size(), arrived.stream().distinct().count(), what + ", each once");
            }
        }
    }

    @Test
    void aRowMayHaveAnyLength() {
        int length = 10_000;
        int[] got = new int[1];
        BeltGraph graph = new BeltGraph((pos, distance, cargo) -> {
        });
        for (int i = 0; i < length; i++) {
            graph.addJunction(i);
            graph.addJunctionFeeder(i, BeltGraph.NOWHERE);
        }
        for (int i = 0; i < length; i++) {
            while (graph.feedJunction(i, BeltGraph.NOWHERE, i)) {
                // until it is full
            }
        }
        for (int i = 0; i < length; i++) {
            graph.removeJunctionFeeder(i, BeltGraph.NOWHERE);
            graph.setRule(i, JunctionRule.PRIORITY, BeltGraph.NOWHERE, BeltGraph.NOWHERE);
            graph.setLinks(i, i + 1);
        }
        graph.tick();
        graph.addJunctionTaker(length - 1, length, cargo -> ++got[0] > 0);
        for (int tick = 0; tick < 10; tick++) {
            graph.tick();
        }
        assertTrue(got[0] >= 10, "leaves at the end: " + got[0]);
    }

    @Test
    void portsFollowTheRulesToo() {
        for (JunctionRule rule : JunctionRule.values()) {
            List<Integer> east = new ArrayList<>();
            List<Integer> south = new ArrayList<>();
            BeltGraph graph = new BeltGraph((pos, distance, cargo) -> {
            });
            World.hooks(graph);
            graph.addJunction(JUNCTION);
            graph.setRule(JUNCTION, rule, WEST, EAST);
            graph.addJunctionFeeder(JUNCTION, WEST);
            graph.addJunctionFeeder(JUNCTION, NORTH);
            graph.addJunctionTaker(JUNCTION, EAST, east::add);
            graph.addJunctionTaker(JUNCTION, SOUTH, south::add);
            for (int tick = 0; tick < 100; tick++) {
                graph.feedJunction(JUNCTION, WEST, WEST);
                graph.feedJunction(JUNCTION, NORTH, NORTH);
                graph.tick();
            }
            int[] shared = {east.size(), south.size()};
            if (rule == JunctionRule.PRIORITY) {
                assertArrayEquals(new int[] {200, 0}, shared);
            } else {
                assertArrayEquals(new int[] {100, 100}, shared);
            }
            if (rule == JunctionRule.CROSSING) {
                assertTrue(east.stream().allMatch(cargo -> cargo == WEST) && south.stream().allMatch(cargo -> cargo == NORTH), "each in its lane");
            }
        }
    }
}
