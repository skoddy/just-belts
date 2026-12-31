package com.skottie.linecore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Packages with a destination at one junction at 0 with belts of four blocks at its sides. */
class AddressedPackagesTest {
    private static final long JUNCTION = 0;
    private static final long EAST = 1;
    private static final long SOUTH = 2;
    private static final long WEST = 3;
    private static final long NORTH = 4;
    private static final int LENGTH = 4;
    private static final int SPEED = 60;
    /** The bits above are a running number. */
    private static final int KIND = 0xFF;
    private static final int USUAL = 1;
    private static final int COAL = 2;
    /** From here on a package has a destination. */
    private static final int FOR_A_PORT = 100;
    private static final int FOR_ANOTHER_PORT = 101;
    private static final int FOR_THE_WAREHOUSE = 200;

    private static final class World implements BeltGraph.Router {
        final BeltGraph graph = new BeltGraph((pos, distance, cargo) -> {
        });
        final Map<Long, List<Integer>> arrived = new HashMap<>();
        final Set<Long> shut = new HashSet<>();
        /** By kind and side. */
        final Map<Integer, Map<Long, Integer>> ways = new HashMap<>();
        final Set<Long> closed = new HashSet<>();
        /** What the next packages of a kind become. */
        final Map<Integer, List<Integer>> wanted = new HashMap<>();
        int number;

        World() {
            graph.router = this;
            graph.setKindMask(KIND);
            graph.setSideKey((junction, cell) -> cell / 100);
            graph.setLanes((junction, side) -> side % 2);
            graph.addJunction(JUNCTION);
        }

        World in(long side) {
            for (int i = 0; i < LENGTH; i++) {
                graph.setBelt(side * 100 + i, i == 0 ? JUNCTION : side * 100 + i - 1, side * 100 + i + 1, SPEED);
            }
            graph.addEdgeFeedPoint(side * 100 + LENGTH - 1);
            return this;
        }

        World out(long side) {
            return out(side, SPEED);
        }

        World out(long side, int speed) {
            for (int i = 0; i < LENGTH; i++) {
                graph.setBelt(side * 100 + i, side * 100 + i + 1, i == 0 ? JUNCTION : side * 100 + i - 1, speed);
            }
            arrived.put(side, new ArrayList<>());
            graph.addEdgeTaker(side * 100 + LENGTH - 1, new BeltGraph.Taker() {
                @Override
                public boolean take(int cargo) {
                    return ready(cargo) && arrived.get(side).add(cargo);
                }

                @Override
                public boolean ready(int cargo) {
                    return !shut.contains(side);
                }
            });
            return this;
        }

        void shut(long side, boolean shut) {
            if (shut) {
                this.shut.add(side);
            } else {
                this.shut.remove(side);
                graph.wake(side * 100 + LENGTH - 1);
            }
        }

        World way(int kind, long side, int ticks) {
            ways.computeIfAbsent(kind, key -> new HashMap<>()).put(side, ticks);
            return this;
        }

        void run(int ticks) {
            for (int tick = 0; tick < ticks; tick++) {
                graph.tick();
            }
        }

        /** Sends these one after another, as soon as there is room. */
        void send(long side, int... kinds) {
            for (int kind : kinds) {
                int cargo = kind | ++number << 8;
                int waited = 0;
                while (!graph.feed(side * 100 + LENGTH - 1, cargo)) {
                    assertTrue(waited++ < 400, "No room at " + side);
                    graph.tick();
                }
            }
        }

        List<Integer> kindsAt(long side) {
            return arrived.get(side).stream().map(cargo -> cargo & KIND).toList();
        }

        @Override
        public boolean addressed(int cargo) {
            return (cargo & KIND) >= FOR_A_PORT;
        }

        @Override
        public boolean ordered(int cargo) {
            return addressed(cargo) && (cargo & KIND) < FOR_THE_WAREHOUSE;
        }

        @Override
        public int way(Junction junction, Junction.Outlet output, int cargo) {
            return ways.getOrDefault(cargo & KIND, Map.of()).getOrDefault(output.side.key, -1);
        }

        @Override
        public boolean open(Junction junction, Junction.Outlet output) {
            return !closed.contains(output.side.key);
        }

        @Override
        public int adopt(Junction junction, int cargo) {
            List<Integer> next = wanted.getOrDefault(cargo & KIND, List.of());
            return next.isEmpty() ? cargo : cargo & ~KIND | next.removeFirst();
        }
    }

    @Test
    void takesTheShortestWay() {
        World world = new World().in(WEST).out(EAST).out(SOUTH).out(NORTH).way(FOR_A_PORT, EAST, 90).way(FOR_A_PORT, SOUTH, 40);
        world.send(WEST, FOR_A_PORT, FOR_A_PORT, FOR_A_PORT);
        world.run(100);
        assertEquals(List.of(FOR_A_PORT, FOR_A_PORT, FOR_A_PORT), world.kindsAt(SOUTH));
    }

    @Test
    void takesTheNextWayWhileTheShortestIsFull() {
        World world = new World().in(WEST).out(EAST).out(SOUTH).way(FOR_A_PORT, EAST, 90).way(FOR_A_PORT, SOUTH, 40);
        world.shut(SOUTH, true);
        int[] many = new int[LENGTH + 4];
        Arrays.fill(many, FOR_A_PORT);
        world.send(WEST, many);
        world.run(200);
        // one per block and one at the junction fit behind the port that is shut
        assertEquals(3, world.kindsAt(EAST).size());
    }

    @Test
    void aFilterHoldsForItToo() {
        World world = new World().in(WEST).out(EAST).out(SOUTH).way(FOR_A_PORT, EAST, 90).way(FOR_A_PORT, SOUTH, 40);
        world.graph.setCargoMatcher((filter, cargo) -> filter == (cargo & KIND));
        world.graph.setFilter(JUNCTION, SOUTH, COAL);
        world.send(WEST, FOR_A_PORT, FOR_A_PORT);
        world.run(100);
        assertEquals(List.of(FOR_A_PORT, FOR_A_PORT), world.kindsAt(EAST));
    }

    @Test
    void stepsAsideAfterTenSecondsAndLetsTheOthersPass() {
        World world = new World().in(WEST).out(EAST);
        // no way leads there
        world.send(WEST, FOR_A_PORT, USUAL, USUAL);
        world.run(Junction.ASIDE - 20);
        assertEquals(List.of(), world.kindsAt(EAST));
        world.run(100);
        assertEquals(List.of(USUAL, USUAL), world.kindsAt(EAST));
        assertEquals(1, world.graph.buffered(JUNCTION));
        assertEquals(FOR_A_PORT, world.graph.waiting(JUNCTION, 0, 40) & KIND, "The junction still says what it is stuck with");
    }

    @Test
    void anyNumberWaitsAsideAndLeavesInOrder() {
        World world = new World().in(WEST).out(EAST);
        int[] many = new int[20];
        Arrays.fill(many, FOR_A_PORT);
        world.send(WEST, many);
        world.run(100);
        assertEquals(many.length, world.graph.buffered(JUNCTION), "All of them come in, although a junction holds nine");
        world.send(WEST, USUAL);
        world.run(100);
        assertEquals(List.of(USUAL), world.kindsAt(EAST));
        world.way(FOR_A_PORT, EAST, 40).run(400);
        List<Integer> left = new ArrayList<>(world.arrived.get(EAST));
        assertEquals(many.length + 1, left.size());
        left.removeFirst();
        List<Integer> sorted = new ArrayList<>(left);
        Collections.sort(sorted);
        assertEquals(sorted, left);
    }

    @Test
    void whatAPortWaitsForGoesFirstWhateverTheRule() {
        for (JunctionRule rule : new JunctionRule[] {JunctionRule.BALANCE, JunctionRule.PRIORITY}) {
            World world = new World().in(WEST).in(SOUTH).out(EAST).way(FOR_A_PORT, EAST, 40).way(FOR_THE_WAREHOUSE, EAST, 40);
            world.graph.setRule(JUNCTION, rule, SOUTH, EAST);
            int cargo = 0;
            for (int tick = 0; tick < 2000; tick++) {
                world.graph.feed(WEST * 100 + LENGTH - 1, FOR_A_PORT | ++cargo << 8);
                world.graph.feed(SOUTH * 100 + LENGTH - 1, (cargo % 2 == 0 ? USUAL : FOR_THE_WAREHOUSE) | ++cargo << 8);
                world.graph.tick();
            }
            long others = world.kindsAt(EAST).stream().filter(kind -> kind != FOR_A_PORT).count();
            assertTrue(others <= 2, rule + ": " + others + " others went before what a port waits for");
        }
    }

    @Test
    void aClosedOutputIsForPackagesWithADestinationOnly() {
        World world = new World().in(WEST).out(EAST).out(SOUTH).way(FOR_A_PORT, SOUTH, 40);
        world.closed.add(SOUTH);
        world.send(WEST, USUAL, FOR_A_PORT, USUAL, USUAL, FOR_A_PORT);
        world.run(200);
        assertEquals(List.of(USUAL, USUAL, USUAL), world.kindsAt(EAST));
        assertEquals(List.of(FOR_A_PORT, FOR_A_PORT), world.kindsAt(SOUTH));
    }

    /** The junction is always full, so most of the time it says no to the package in front of it. */
    @Test
    void aUsualPackageGetsADestinationOnlyWhenItComesIn() {
        World world = new World().in(WEST).out(EAST, SPEED / 4).out(SOUTH).way(FOR_A_PORT, SOUTH, 40);
        world.closed.add(SOUTH);
        int[] many = new int[40];
        Arrays.fill(many, USUAL);
        world.send(WEST, many);
        world.wanted.put(USUAL, new ArrayList<>(Collections.nCopies(5, FOR_A_PORT)));
        world.send(WEST, many);
        world.run(2000);
        assertEquals(Collections.nCopies(5, FOR_A_PORT), world.kindsAt(SOUTH));
        assertEquals(2 * many.length - 5, world.kindsAt(EAST).size());
    }

    @Test
    void aCrossingKnowsNoDestinations() {
        World world = new World().in(WEST).in(NORTH).out(EAST).out(SOUTH).way(FOR_A_PORT, SOUTH, 40);
        world.graph.setRule(JUNCTION, JunctionRule.CROSSING, BeltGraph.NOWHERE, BeltGraph.NOWHERE);
        world.wanted.put(USUAL, new ArrayList<>(List.of(FOR_A_PORT)));
        world.send(WEST, FOR_A_PORT, USUAL);
        world.run(100);
        assertEquals(List.of(FOR_A_PORT, USUAL), world.kindsAt(EAST));
        assertEquals(List.of(), world.kindsAt(SOUTH));
    }

    @Test
    void nothingChangesWithoutARouter() {
        World world = new World().in(WEST).out(EAST);
        world.graph.router = null;
        world.send(WEST, FOR_A_PORT, USUAL, FOR_THE_WAREHOUSE);
        world.run(100);
        assertEquals(List.of(FOR_A_PORT, USUAL, FOR_THE_WAREHOUSE), world.kindsAt(EAST));
    }

    @Test
    void whatSteppedAsideTakesTheNextWayAlthoughOthersPass() {
        World world = new World().in(WEST).in(SOUTH).out(EAST).out(NORTH).out(5)
                .way(FOR_A_PORT, EAST, 40).way(FOR_A_PORT, NORTH, 90).way(FOR_ANOTHER_PORT, 5, 40);
        world.shut(EAST, true);
        world.shut(NORTH, true);
        int[] many = new int[2 * LENGTH + 4];
        Arrays.fill(many, FOR_A_PORT);
        world.send(WEST, many);
        world.run(2 * Junction.ASIDE);
        int aside = world.graph.buffered(JUNCTION);
        assertTrue(aside > 0);
        world.shut(NORTH, false);
        for (int i = 0; i < 20; i++) {
            world.send(WEST, FOR_ANOTHER_PORT);
            world.run(15);
        }
        assertEquals(0, world.graph.buffered(JUNCTION));
        world.run(100);
        assertEquals(20, world.kindsAt(5L).size());
    }
}
