package com.skottie.linecore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;

import static com.skottie.linecore.SupplyWorld.COAL;
import static com.skottie.linecore.SupplyWorld.COBBLE;
import static com.skottie.linecore.SupplyWorld.IRON;
import static com.skottie.linecore.SupplyWorld.LIGHTSPEED;
import static com.skottie.linecore.SupplyWorld.RAPID;
import static com.skottie.linecore.SupplyWorld.SIMPLE;
import static com.skottie.linecore.SupplyWorld.SWIFT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The ways are what the packages then do. */
class WaysTest {
    @Test
    void theTimeOfAWayIsRight() {
        for (int speed : new int[] {SIMPLE, SWIFT, RAPID, LIGHTSPEED}) {
            SupplyWorld world = new SupplyWorld();
            long block = world.warehouse();
            world.put(block, IRON, 1000);
            SupplyWorld.Trunk trunk = world.new Trunk(block, 20, 10, 7, 2, speed);
            SupplyWorld.Port port = world.new Port(trunk.branches.get(1), 64, IRON);
            int expected = world.supply.ways().ticks(trunk.parts.getFirst()[0], IRON, port.cell);
            int start = -1;
            while (port.arrived == 0 && world.time < 5000) {
                world.tick();
                if (start < 0 && world.stock.at(block).has(IRON) < 1000) {
                    start = world.time;
                }
            }
            assertEquals(expected, world.time - start, 4, "Speed " + speed);
        }
    }

    @Test
    void twoJunctionsSideBySideAreAWay() {
        SupplyWorld world = new SupplyWorld();
        long block = world.warehouse();
        world.put(block, IRON, 1000);
        long first = world.junction();
        long second = world.junction();
        world.exit(block, 3, first);
        world.graph.setLinks(first, second);
        SupplyWorld.Port port = world.new Port(world.belt(second, 3, BeltGraph.NOWHERE), 64, IRON);
        assertEquals(Supply.Link.CONNECTED, world.supply.link(port.cell, IRON));
        world.run(300);
        assertEquals(1, port.arrived);
    }

    @Test
    void parallelBeltsAreBothUsed() {
        SupplyWorld world = new SupplyWorld();
        long block = world.warehouse();
        world.put(block, IRON, 60_000);
        long first = world.junction();
        long second = world.junction();
        world.exit(block, 4, first, SWIFT);
        world.belt(first, 10, second);
        world.belt(first, 14, second);
        long before = second;
        for (int i = 0; i < 8; i++) {
            long next = world.junction();
            world.belt(before, 4, next, SWIFT);
            before = next;
            world.new Machine(world.new Port(world.belt(next, 3, BeltGraph.NOWHERE, SWIFT), 64, IRON), 1000);
        }
        world.run(2400);
        world.ports.forEach(port -> port.arrived = 0);
        world.run(4800);
        double packages = world.ports.stream().mapToInt(port -> port.arrived).sum() / 4.0;
        assertTrue(packages > 118, "One Simple Belt carries 75 a minute, two of them " + packages);
    }

    @Test
    void aWayLeadsOverACrossingAndThroughALiftButNeverTurnsInTheCrossing() {
        SupplyWorld world = new SupplyWorld();
        long block = world.warehouse();
        world.put(block, IRON, 10_000);
        long crossing = world.junction();
        world.graph.setRule(crossing, JunctionRule.CROSSING, BeltGraph.NOWHERE, BeltGraph.NOWHERE);
        long[] straight = world.through(crossing, 0, 6);
        long[] across = world.through(crossing, 1, 6);
        world.graph.addEdgeFeedPoint(straight[0], 0);
        world.supply.setExits(block, straight[0]);
        long end = world.junction();
        world.graph.setBelt(straight[11], end, straight[10], SIMPLE);
        long[] up = world.belt(end, 8, BeltGraph.NOWHERE);
        world.graph.addGate(up[2], true);
        world.graph.addGate(up[5], false);
        SupplyWorld.Machine machine = world.new Machine(world.new Port(up, 64, IRON), 60);
        SupplyWorld.Port turned = world.new Port(across, 64, IRON);
        SupplyWorld.Output other = world.new Output(across, COBBLE, 600, false);
        Map<Integer, Long> before = world.total();
        assertEquals(Supply.Link.CONNECTED, world.supply.link(machine.port.cell, IRON));
        assertEquals(Supply.Link.NO_WAREHOUSE, world.supply.link(turned.cell, IRON));
        world.run(1200);
        world.forget();
        world.run(12_000);
        assertEquals(0, machine.starved);
        assertEquals(0, turned.arrived);
        assertTrue(other.made > 0);
        world.assertNothingLost(before);
    }

    @Test
    void aVoidAtTheWarehouseTakesOnlyWhatFindsNoRoom() {
        SupplyWorld world = new SupplyWorld();
        long block = world.warehouse();
        world.put(block, COBBLE, 64 * 768);
        long end = world.junction();
        world.belt(world.junction(), 3, end);
        SupplyWorld.Output cobble = world.new Output(world.belt(BeltGraph.NOWHERE, 5, end), COBBLE, 600, false);
        world.graph.setLinks(end, block);
        int[] destroyed = new int[1];
        world.graph.addJunctionTaker(end, end + 2, cargo -> {
            destroyed[0] += world.count(cargo);
            return true;
        });
        world.setLast(end, end + 2);
        world.run(2400);
        assertTrue(destroyed[0] > 500, "Cobble goes on: " + destroyed[0]);
        assertTrue(cobble.inside < 640);
        assertEquals(64 * 768, world.stock.at(block).has(COBBLE));
    }

    @Test
    void whatAPortShowsFollowsEveryChange() {
        SupplyWorld world = new SupplyWorld();
        long block = world.warehouse();
        long[] last = world.belt(BeltGraph.NOWHERE, 1, BeltGraph.NOWHERE);
        SupplyWorld.Port port = world.new Port(last, 64, IRON);
        long junction = world.junction();
        world.exit(block, 10, junction);
        assertEquals(Supply.Link.NO_WAREHOUSE, world.supply.link(port.cell, IRON));
        long[] branch = world.belt(junction, 6, last[0]);
        world.graph.setBelt(last[0], BeltGraph.NOWHERE, branch[5], SIMPLE);
        assertEquals(Supply.Link.NOT_IN_STOCK, world.supply.link(port.cell, IRON));
        world.graph.setFilter(junction, branch[0], COAL);
        assertEquals(Supply.Link.FILTER, world.supply.link(port.cell, IRON));
        world.put(block, IRON, 1000);
        world.run(200);
        assertEquals(1000, world.stock.at(block).has(IRON), "Nothing leaves without a way");
        world.graph.clearFilter(junction, branch[0]);
        assertEquals(Supply.Link.CONNECTED, world.supply.link(port.cell, IRON));
        world.run(600);
        assertTrue(port.arrived > 0);
        world.graph.removeBelt(branch[3]);
        assertEquals(Supply.Link.NO_WAREHOUSE, world.supply.link(port.cell, IRON));
    }

    /** Lines of junctions with filters, gaps, rings and empty warehouses. */
    @Test
    void whatAPortShowsIsWhatTheWarehouseDoes() {
        Map<Supply.Link, Integer> shown = new EnumMap<>(Supply.Link.class);
        for (int seed = 0; seed < 400; seed++) {
            Random random = new Random(seed * 7919L);
            SupplyWorld world = new SupplyWorld();
            int size = 3 + random.nextInt(8);
            List<Long> junctions = new ArrayList<>();
            List<long[]> belts = new ArrayList<>();
            for (int i = 0; i < size; i++) {
                junctions.add(world.junction());
            }
            int[] free = new int[size];
            Arrays.fill(free, 2);
            for (int i = 0; i + 1 < size; i++) {
                belts.add(world.belt(junctions.get(i), 2 + random.nextInt(8), junctions.get(i + 1)));
            }
            belts.add(random.nextBoolean() ? world.belt(junctions.getLast(), 2 + random.nextInt(8), junctions.getFirst())
                    : world.belt(junctions.getLast(), 3, BeltGraph.NOWHERE));
            long had = 0;
            int item = 1 + random.nextInt(4);
            for (int warehouses = 1 + random.nextInt(2); warehouses > 0; warehouses--) {
                long block = world.warehouse();
                if (random.nextInt(4) > 0) {
                    world.put(block, item, 10_000);
                    had += 10_000;
                }
                int at = random.nextInt(size);
                at = free[at] == 0 ? 0 : at;
                free[at]--;
                belts.add(world.exit(block, 2 + random.nextInt(8), junctions.get(at)));
            }
            List<long[]> ends = new ArrayList<>();
            for (int i = 0; i < size; i++) {
                for (; free[i] > 0; free[i]--) {
                    ends.add(world.belt(junctions.get(i), 2 + random.nextInt(8), BeltGraph.NOWHERE));
                }
            }
            belts.addAll(ends);
            SupplyWorld.Port port = world.new Port(ends.get(random.nextInt(ends.size())), 64, item);
            world.graph.flush();
            for (long junction : junctions) {
                for (Junction.Outlet outlet : world.graph.junctions.get(junction).outlets) {
                    if (random.nextInt(5) == 0) {
                        world.graph.setFilter(junction, outlet.side.key, 1 + random.nextInt(4));
                    }
                }
            }
            for (int cuts = random.nextInt(3); cuts > 0; cuts--) {
                long[] belt = belts.get(random.nextInt(belts.size()));
                long cell = belt[random.nextInt(belt.length)];
                if (!world.graph.takers.containsKey(cell) && !world.graph.feedPoints.containsKey(cell)) {
                    world.graph.removeBelt(cell);
                }
            }
            Supply.Link link = world.supply.link(port.cell, item);
            assertEquals(link != Supply.Link.NO_WAREHOUSE, world.supply.connected(port.cell), "Seed " + seed + " says the same for the whole port");
            shown.merge(link, 1, Integer::sum);
            world.run(2000);
            boolean connected = link == Supply.Link.CONNECTED;
            long left = world.stock.warehouses().stream().mapToLong(warehouse -> warehouse.has(item)).sum();
            assertEquals(connected, left < had, "Seed " + seed + " shows " + link);
            assertEquals(connected, port.arrived > 0, "Seed " + seed + " shows " + link);
            assertEquals(link, world.supply.link(port.cell, item), "Seed " + seed + " shows something else later");
            if (link == Supply.Link.FILTER) {
                junctions.forEach(junction -> world.graph.setFiltering(junction, false));
                Supply.Link without = world.supply.link(port.cell, item);
                assertTrue(without == Supply.Link.CONNECTED || without == Supply.Link.NOT_IN_STOCK, "Seed " + seed + " without filters " + without);
            }
        }
        assertEquals(Supply.Link.values().length, shown.size(), "All of them came up: " + shown);
    }

    @Test
    void usualPackagesStayOutOfABranchForOrderedOnes() {
        SupplyWorld world = new SupplyWorld();
        long junction = world.junction();
        SupplyWorld.Output cobble = world.new Output(world.belt(BeltGraph.NOWHERE, 4, junction), COBBLE, 600, false);
        long[] branch = world.belt(junction, 4, BeltGraph.NOWHERE);
        SupplyWorld.Port port = world.new Port(branch, 64, IRON);
        world.run(400);
        assertEquals(0, world.graph.cargoOn(branch[0]).length + world.graph.cargoOn(branch[3]).length);
        // it stays closed while the branch is rebuilt, and after a save
        port.remove();
        world.graph.removeBelt(branch[2]);
        world.run(100);
        assertEquals(1, world.supply.ways().remembered().size());
        assertEquals(0, world.graph.cargoOn(branch[0]).length);
        world.graph.setBelt(branch[2], branch[3], branch[1], SIMPLE);
        int[] taken = new int[1];
        world.graph.addEdgeTaker(branch[3], new BeltGraph.Taker() {
            @Override
            public boolean take(int cargo) {
                taken[0]++;
                return true;
            }

            @Override
            public long place() {
                return branch[3];
            }
        });
        world.run(400);
        assertTrue(taken[0] > 0, "Open again for a usual port");
        assertTrue(world.supply.ways().remembered().isEmpty());
        assertTrue(cobble.made > 0);
    }

    @Test
    void onlyWhatHasNotMovedForTenSecondsIsJammed() {
        SupplyWorld world = new SupplyWorld();
        long block = world.warehouse();
        world.put(block, IRON, 60_000);
        SupplyWorld.Trunk trunk = world.new Trunk(block, 6, 6, 6, 1, LIGHTSPEED);
        SupplyWorld.Port port = world.new Port(trunk.branches.getFirst(), 64, IRON);
        SupplyWorld.Stop stop = world.stop(trunk.branches.getFirst()[2]);
        // the belt carries as much as it can, always the same package, so it looks alike at every look
        world.new Machine(port, 36_000, 64);
        world.run(2000);
        assertFalse(world.supply.ways().blocked(trunk.parts.getFirst()[0], IRON, port.cell));
        stop.on = true;
        world.run(150);
        assertFalse(world.supply.ways().blocked(trunk.parts.getFirst()[0], IRON, port.cell));
        world.run(100);
        assertTrue(world.supply.ways().blocked(trunk.parts.getFirst()[0], IRON, port.cell));
        stop.on = false;
        world.graph.wake(trunk.branches.getFirst()[2]);
        world.run(20);
        assertFalse(world.supply.ways().blocked(trunk.parts.getFirst()[0], IRON, port.cell));
    }
}
