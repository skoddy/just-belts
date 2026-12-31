package com.skottie.linecore;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.skottie.linecore.SupplyWorld.COAL;
import static com.skottie.linecore.SupplyWorld.COBBLE;
import static com.skottie.linecore.SupplyWorld.COPPER;
import static com.skottie.linecore.SupplyWorld.INGOT;
import static com.skottie.linecore.SupplyWorld.IRON;
import static com.skottie.linecore.SupplyWorld.PEARL;
import static com.skottie.linecore.SupplyWorld.REDSTONE;
import static com.skottie.linecore.SupplyWorld.SIMPLE;
import static com.skottie.linecore.SupplyWorld.SWIFT;
import static com.skottie.linecore.SupplyWorld.SWORD;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Warehouses, on-demand ports and outputs on real belts: machines never wait, nothing jams, nothing is lost. */
class SupplyTest {
    private static final int MINUTE = 1200;
    private static final long PLENTY = 60_000;
    private final SupplyWorld world = new SupplyWorld();

    private static int starved(List<SupplyWorld.Machine> machines) {
        return machines.stream().mapToInt(machine -> machine.starved).sum();
    }

    @Test
    void everyKindOfMachineIsSupplied() {
        long block = world.warehouse();
        world.put(block, IRON, 30_000);
        world.put(block, COPPER, 3000);
        world.put(block, REDSTONE, 3000);
        world.put(block, SWORD, 200);
        world.put(block, PEARL, 1000);
        world.put(block, COAL, 5000);
        List<long[]> branches = world.new Trunk(block, 12, 6, 4, 8, SIMPLE).branches;
        world.new Machine(world.new Port(branches.get(0), 64, IRON), 6);
        world.new Machine(world.new Port(branches.get(1), 64, IRON), 120);
        world.new Machine(world.new Port(branches.get(2), 64, IRON), 1, 40);
        world.new Machine(world.new Port(branches.get(3), 64, IRON), 1, 64);
        world.new Machine(world.new Port(branches.get(4), 64, IRON, COPPER, REDSTONE), 10, 4, 2, 1);
        world.new Machine(world.new Port(branches.get(5), 1, SWORD), 6);
        world.new Machine(world.new Port(branches.get(6), 16, PEARL), 30);
        world.new Machine(world.new Port(branches.get(7), 64, COAL), 90);
        Map<Integer, Long> before = world.total();
        world.run(5 * MINUTE);
        world.forget();
        world.run(20 * MINUTE);
        for (SupplyWorld.Machine machine : world.machines) {
            // a sword is used up every ten seconds and the next one takes longer than a sword lasts
            if (machine.port.demands.getFirst().item != SWORD) {
                assertEquals(0, machine.starved, machine.port.demands.toString());
            }
        }
        world.assertNothingLost(before);
    }

    @Test
    void aMachineThatChangesItsSpeedIsShortForOneTripOnly() {
        for (int[] change : new int[][] {{30, 120}, {30, 240}, {120, 0}, {0, 120}}) {
            SupplyWorld world = new SupplyWorld();
            long block = world.warehouse();
            world.put(block, IRON, PLENTY);
            SupplyWorld.Port port = world.new Port(world.new Trunk(block, 30, 6, 10, 1, SIMPLE).branches.getFirst(), 64, IRON);
            SupplyWorld.Machine machine = world.new Machine(port, Math.max(1, change[0]));
            machine.on = change[0] > 0;
            world.run(10 * MINUTE);
            world.forget();
            machine.on = change[1] > 0;
            machine.period = (double) MINUTE / Math.max(1, change[1]);
            machine.next = world.time;
            world.run(10 * MINUTE);
            Demand demand = port.demands.getFirst();
            assertTrue(machine.starved <= demand.travel() + 20, change[0] + " to " + change[1] + ": " + machine.starved);
            if (change[1] == 0) {
                assertEquals(0, demand.way(), "It stopped, so nothing comes any more");
                assertTrue(demand.stock() + demand.inside() >= 64 && demand.inside() <= 192);
            }
        }
    }

    @Test
    void whatIsShortIsSharedAndHoldsUpNobodyElse() {
        long block = world.warehouse();
        world.put(block, COPPER, PLENTY);
        List<long[]> branches = world.new Trunk(block, 10, 6, 4, 4, SIMPLE).branches;
        for (int i = 0; i < 3; i++) {
            world.new Machine(world.new Port(branches.get(i), 64, IRON), i == 2 ? 30 : 60);
        }
        SupplyWorld.Machine copper = world.new Machine(world.new Port(branches.get(3), 64, COPPER), 120);
        world.new Output(world.belt(BeltGraph.NOWHERE, 5, block), IRON, 90, false);
        world.run(10 * MINUTE);
        world.forget();
        world.run(30 * MINUTE);
        assertEquals(0, copper.starved);
        for (int i = 0; i < 3; i++) {
            assertTrue(world.machines.get(i).runs / 30.0 > 15, "Machine " + i + " ran " + world.machines.get(i).runs);
        }
    }

    @Test
    void anotherWarehouseTakesOverWhenTheNearOneIsEmpty() {
        long near = world.warehouse();
        long far = world.warehouse();
        world.put(near, IRON, 200);
        world.put(far, IRON, 50_000);
        long junction = world.junction();
        world.exit(near, 8, junction);
        world.exit(far, 60, junction);
        SupplyWorld.Machine machine = world.new Machine(world.new Port(world.belt(junction, 5, BeltGraph.NOWHERE), 64, IRON), 60);
        Map<Integer, Long> before = world.total();
        world.run(200);
        world.run(20 * MINUTE);
        assertTrue(world.stock.at(near).has(IRON) < 64);
        assertTrue(machine.runs > 1100, "Ran " + machine.runs);
        world.assertNothingLost(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"stopped", "belt gone", "port gone"})
    void aBlockedBranchHoldsUpNobodyElse(String what) {
        long block = world.warehouse();
        world.put(block, IRON, PLENTY);
        List<long[]> branches = world.new Trunk(block, 10, 6, 2, 4, SIMPLE).branches;
        for (int i = 0; i < 4; i++) {
            world.new Machine(world.new Port(branches.get(i), 64, IRON), i == 0 ? 200 : 60);
        }
        long first = branches.getFirst()[0];
        SupplyWorld.Stop stop = world.stop(first);
        world.run(5 * MINUTE);
        Map<Integer, Long> before = world.total();
        world.forget();
        switch (what) {
            case "stopped" -> stop.on = true;
            case "belt gone" -> {
                world.graph.removeTaker(first, stop);
                world.graph.removeBelt(first);
            }
            default -> {
                SupplyWorld.Port port = world.ports.getFirst();
                world.machines.getFirst().on = false;
                port.remove();
            }
        }
        world.run(20 * MINUTE);
        assertEquals(0, starved(world.machines.subList(1, 4)));
        world.assertNothingLost(before);
    }

    /** Whenever the jam ends between two counts, what stood counts again before anything else is loaded. */
    @Test
    void whatStoodInAJamIsNotSentTwice() {
        for (int more = 0; more < Demand.POLL; more++) {
            SupplyWorld here = new SupplyWorld();
            long block = here.warehouse();
            here.put(block, IRON, 1000);
            SupplyWorld.Trunk trunk = here.new Trunk(block, 4, 6, 6, 1, SWIFT);
            // it leaves this line at once when it may go on
            SupplyWorld.Stop stop = here.stop(trunk.parts.getFirst()[3]);
            stop.on = true;
            SupplyWorld.Port port = here.new Port(trunk.branches.getFirst(), 16, IRON);
            here.run(MINUTE + more);
            stop.on = false;
            here.graph.wake(trunk.parts.getFirst()[3]);
            here.run(MINUTE);
            assertEquals(1, port.arrived, "Packages");
            assertEquals(1000 - 16, here.stock.at(block).has(IRON), "Released " + more + " ticks later");
        }
    }

    /**
     * One line for everything: warehouse, usual cobble comes in, on-demand iron, a usual consumer of cobble, on-demand copper, ingots for
     * the warehouse come in, on-demand coal, and back into the warehouse.
     */
    private final class Mixed {
        final long block = world.warehouse();
        final SupplyWorld.Stop stop;
        final long stopAt;
        final List<SupplyWorld.Machine> onDemand = new ArrayList<>();
        final SupplyWorld.Machine cobble;

        Mixed(boolean cobbleToWarehouse) {
            world.put(block, IRON, 10_000);
            world.put(block, COPPER, 10_000);
            world.put(block, COAL, 10_000);
            List<Long> junctions = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                junctions.add(world.junction());
            }
            world.exit(block, 8, junctions.getFirst());
            long[] part = null;
            for (int i = 0; i < 5; i++) {
                long[] belt = world.belt(junctions.get(i), 6, junctions.get(i + 1));
                part = i == 0 ? belt : part;
            }
            stopAt = part[2];
            stop = world.stop(stopAt);
            world.belt(junctions.get(5), 10, block);
            onDemand.add(world.new Machine(world.new Port(world.belt(junctions.get(1), 3, BeltGraph.NOWHERE), 64, IRON), 60));
            onDemand.add(world.new Machine(world.new Port(world.belt(junctions.get(3), 3, BeltGraph.NOWHERE), 64, COPPER), 60));
            onDemand.add(world.new Machine(world.new Port(world.belt(junctions.get(5), 3, BeltGraph.NOWHERE), 64, COAL), 60));
            SupplyWorld.Port usual = world.new Port(world.belt(junctions.get(2), 3, BeltGraph.NOWHERE), 64, COBBLE);
            usual.order(false);
            cobble = world.new Machine(usual, 40);
            world.new Output(world.belt(BeltGraph.NOWHERE, 8, junctions.get(0)), COBBLE, 80, cobbleToWarehouse).most = 8;
            world.new Output(world.belt(BeltGraph.NOWHERE, 8, junctions.get(4)), INGOT, 60, true);
        }
    }

    @Test
    void allKindsOfPackagesShareALine() {
        Mixed net = new Mixed(false);
        Map<Integer, Long> before = world.total();
        world.run(5 * MINUTE);
        world.forget();
        world.run(20 * MINUTE);
        assertEquals(0, starved(net.onDemand));
        assertTrue(world.stock.at(net.block).has(INGOT) > 1000);
        assertTrue(world.stock.at(net.block).has(COBBLE) > 500);
        // the usual consumer stops, and its packages go on to the warehouse
        net.cobble.on = false;
        world.run(20 * MINUTE);
        assertEquals(0, starved(net.onDemand));
        world.assertNothingLost(before);
    }

    @Test
    void aProducerForTheWarehouseWaitsAtHomeWhenTheWarehouseIsFull() {
        Mixed net = new Mixed(true);
        world.put(net.block, COBBLE, 64 * 540);
        world.run(5 * MINUTE);
        world.forget();
        world.run(20 * MINUTE);
        assertEquals(0, starved(net.onDemand));
        assertTrue(world.stock.at(net.block).used() <= Stock.STACKS);
    }

    @Test
    void aLineThatStoodForMinutesGoesOnWithoutTooMuch() {
        Mixed net = new Mixed(false);
        Map<Integer, Long> before = world.total();
        world.run(10 * MINUTE);
        net.stop.on = true;
        world.run(400);
        long left = world.stock.at(net.block).has(IRON);
        world.run(4 * MINUTE);
        assertEquals(left, world.stock.at(net.block).has(IRON), "Nothing is loaded onto a line that stands");
        net.stop.on = false;
        world.graph.wake(net.stopAt);
        Demand iron = net.onDemand.getFirst().port.demands.getFirst();
        int most = 0;
        for (int i = 0; i < 5 * MINUTE; i++) {
            world.tick();
            most = Math.max(most, iron.stock() + iron.inside());
        }
        assertTrue(most <= 256, "At once at the machine: " + most);
        world.forget();
        world.run(20 * MINUTE);
        assertEquals(0, starved(net.onDemand));
        world.assertNothingLost(before);
    }

    @Test
    void aSlowPieceInAFastLineIsPartOfTheTime() {
        long block = world.warehouse();
        world.put(block, IRON, PLENTY);
        long first = world.junction();
        long before = world.junction();
        world.exit(block, 10, first, SWIFT);
        world.belt(first, 10, before, SIMPLE);
        for (int i = 0; i < 5; i++) {
            long next = world.junction();
            world.belt(before, 5, next, SWIFT);
            world.new Machine(world.new Port(world.belt(next, 3, BeltGraph.NOWHERE, SWIFT), 64, IRON), 120);
            before = next;
        }
        world.run(5 * MINUTE);
        world.forget();
        world.run(20 * MINUTE);
        assertEquals(0, starved(world.machines));
    }

    @Test
    void whenTheBeltCarriesTooLittleAllGetTheSame() {
        long block = world.warehouse();
        world.put(block, IRON, 65_000);
        List<long[]> branches = world.new Trunk(block, 10, 6, 3, 8, SIMPLE).branches;
        branches.forEach(branch -> world.new Machine(world.new Port(branch, 64, IRON), 800));
        world.run(4 * MINUTE);
        world.forget();
        world.run(8 * MINUTE);
        int least = world.machines.stream().mapToInt(machine -> machine.runs).min().orElseThrow();
        int most = world.machines.stream().mapToInt(machine -> machine.runs).max().orElseThrow();
        assertTrue(least > most * 0.9, least + " to " + most);
        assertTrue(world.machines.stream().mapToInt(machine -> machine.runs).sum() / 8 > 4600);
    }

    @Test
    void aNewItemFindsRoomInAFullWarehouse() {
        long block = world.warehouse();
        for (int kind = 100; kind < 112; kind++) {
            world.put(block, kind, 64 * 64);
        }
        long[] in = world.belt(BeltGraph.NOWHERE, 5, block);
        long end = world.junction();
        world.exit(block, 6, end);
        SupplyWorld.Machine machine = world.new Machine(world.new Port(world.belt(end, 4, BeltGraph.NOWHERE), 64, IRON), 60);
        assertEquals(BeltGraph.NOWHERE, world.supply.warehouseFor(in[0], 100, 64));
        world.new Output(in, IRON, 70, true);
        world.run(20 * MINUTE);
        assertTrue(machine.runs > 1100, "Ran " + machine.runs);
    }

    @Test
    void orderedPackagesGoBeforeAFloodOfOthers() {
        long block = world.warehouse();
        world.put(block, IRON, 30_000);
        long before = world.junction();
        world.exit(block, 5, before);
        for (int i = 0; i < 7; i++) {
            if (i < 3) {
                world.new Output(world.belt(BeltGraph.NOWHERE, 5, before), COBBLE, 5000, false).most = 16;
            } else {
                world.new Machine(world.new Port(world.belt(before, 3, BeltGraph.NOWHERE), 64, IRON), 60);
            }
            long next = i == 6 ? block : world.junction();
            world.belt(before, 5, next);
            before = next;
        }
        // cobble drains, so the line never stands
        world.new Machine(world.new Port(world.exit(block, 5, BeltGraph.NOWHERE), 1024, COBBLE), 4000).port.demands.getFirst().setFirst(true);
        world.run(10 * MINUTE);
        world.forget();
        world.run(20 * MINUTE);
        for (SupplyWorld.Machine machine : world.machines.subList(0, 4)) {
            assertTrue(machine.starved < 40, "Starved " + machine.starved);
        }
    }

    @Test
    void theProducerSendsToTheWarehouseThatNeedsIt() {
        long one = world.warehouse();
        long two = world.warehouse();
        List<Long> junctions = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            junctions.add(world.junction());
        }
        world.exit(one, 8, junctions.getFirst());
        for (int i = 0; i < 4; i++) {
            world.belt(junctions.get(i), 8, junctions.get(i + 1));
        }
        world.belt(junctions.get(4), 8, one);
        world.belt(junctions.get(2), 3, two);
        world.exit(two, 3, junctions.get(3));
        world.new Machine(world.new Port(world.belt(junctions.get(0), 3, BeltGraph.NOWHERE), 64, IRON), 45);
        world.new Machine(world.new Port(world.belt(junctions.get(4), 3, BeltGraph.NOWHERE), 64, IRON), 45);
        world.new Output(world.belt(BeltGraph.NOWHERE, 3, junctions.get(1)), IRON, 100, true);
        world.run(10 * MINUTE);
        world.forget();
        world.run(60 * MINUTE);
        assertEquals(0, starved(world.machines));
    }

    @Test
    void afterAShortageItOrdersNoMoreThanUsual() {
        long block = world.warehouse();
        List<long[]> branches = world.new Trunk(block, 20, 6, 10, 2, SIMPLE).branches;
        world.new Machine(world.new Port(branches.get(0), 64, IRON), 1, 64);
        world.new Machine(world.new Port(branches.get(1), 64, COPPER), 6);
        for (int i = 0; i < 60 * MINUTE; i++) {
            if (i % 60 == 0) {
                world.put(block, IRON, 1);
            }
            if (i % 600 == 0) {
                world.put(block, COPPER, 1);
            }
            world.tick();
        }
        world.put(block, IRON, 20_000);
        world.put(block, COPPER, 20_000);
        int[] most = new int[2];
        for (int i = 0; i < 20 * MINUTE; i++) {
            world.tick();
            for (int which = 0; which < 2; which++) {
                Demand demand = world.ports.get(which).demands.getFirst();
                most[which] = Math.max(most[which], demand.way() + demand.inside() + demand.stock());
            }
        }
        assertTrue(most[0] < 400 && most[1] < 200, most[0] + " and " + most[1]);
    }

    @Test
    void whatWasOnTheWayToABrokenWarehouseFindsTheOther() {
        long one = world.warehouse();
        long two = world.warehouse();
        world.put(one, IRON, 1000);
        world.put(two, IRON, 5000);
        List<Long> junctions = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            junctions.add(world.junction());
        }
        world.exit(one, 8, junctions.getFirst());
        for (int i = 0; i < 3; i++) {
            world.belt(junctions.get(i), 8, junctions.get(i + 1));
        }
        world.belt(junctions.get(3), 8, two);
        long[] intoOne = world.belt(junctions.get(1), 12, one);
        world.exit(two, 6, junctions.get(1));
        world.new Machine(world.new Port(world.belt(junctions.get(2), 6, BeltGraph.NOWHERE), 64, IRON), 45);
        world.new Machine(world.new Port(world.belt(junctions.get(3), 6, BeltGraph.NOWHERE), 64, IRON), 45);
        world.new Output(world.belt(BeltGraph.NOWHERE, 6, junctions.getFirst()), IRON, 90, true);
        world.run(5 * MINUTE);
        while (world.comingTo(one) == 0 || world.graph.cargoOn(intoOne[11]).length > 0) {
            world.tick();
        }
        Map<Integer, Long> before = world.total();
        world.forget();
        world.breakBlock(one);
        world.run(20 * MINUTE);
        assertEquals(0, starved(world.machines));
        world.assertNothingLost(before);
    }

    @Test
    void oneBlockOfBeltIsEnough() {
        long block = world.warehouse();
        world.put(block, IRON, 1000);
        world.new Output(world.belt(BeltGraph.NOWHERE, 1, block), IRON, 240, true);
        long[] out = world.exit(block, 1, BeltGraph.NOWHERE);
        SupplyWorld.Port old = world.new Port(out, 64, IRON);
        world.run(400);
        assertEquals(Supply.Link.CONNECTED, world.supply.link(old.cell, IRON));
        old.remove();
        world.run(40);
        SupplyWorld.Machine machine = world.new Machine(world.new Port(out, 64, IRON), 240);
        Map<Integer, Long> before = world.total();
        world.run(400);
        world.forget();
        world.run(20 * MINUTE);
        assertEquals(0, machine.starved);
        world.assertNothingLost(before);
    }

    @ParameterizedTest
    @ValueSource(ints = {60, 120, 240, 480})
    void afterTheWarehouseWasEmptyItTakesOneTrip(int perMinute) {
        long block = world.warehouse();
        world.put(block, IRON, 10_000);
        SupplyWorld.Port port = world.new Port(world.new Trunk(block, 30, 6, 10, 1, SIMPLE).branches.getFirst(), 64, IRON);
        SupplyWorld.Machine machine = world.new Machine(port, perMinute);
        world.run(10 * MINUTE);
        world.forget();
        world.run(5 * MINUTE);
        assertEquals(0, machine.starved);
        world.stock.at(block).take(IRON, PLENTY);
        world.run(10 * MINUTE);
        world.put(block, IRON, 10_000);
        world.forget();
        world.run(10 * MINUTE);
        assertTrue(machine.starved <= port.demands.getFirst().travel() + 20, "Starved " + machine.starved);
    }

    @Test
    void whatStandsBeforeAPortThatIsSwitchedOnIsTakenIn() {
        long block = world.warehouse();
        world.put(block, IRON, 1000);
        long junction = world.junction();
        world.exit(block, 5, junction);
        world.new Output(world.belt(BeltGraph.NOWHERE, 5, junction), COBBLE, 600, false);
        SupplyWorld.Port port = world.new Port(world.belt(junction, 6, BeltGraph.NOWHERE), 64, IRON);
        port.order(false);
        world.run(2 * MINUTE);
        assertEquals(0, port.arrived);
        port.order(true);
        world.run(2 * MINUTE);
        assertTrue(port.arrived > 0);
        assertTrue(port.leftovers > 0 && port.leftovers < SupplyWorld.Port.LEFTOVERS);
    }

    @Test
    void aPortThatGoesFirstIsServedFirst() {
        long block = world.warehouse();
        List<long[]> branches = world.new Trunk(block, 10, 6, 4, 2, SIMPLE).branches;
        SupplyWorld.Machine usual = world.new Machine(world.new Port(branches.get(0), 64, IRON), 60);
        SupplyWorld.Machine first = world.new Machine(world.new Port(branches.get(1), 64, IRON), 60);
        first.port.demands.getFirst().setFirst(true);
        world.new Output(world.belt(BeltGraph.NOWHERE, 5, block), IRON, 70, false);
        world.run(20 * MINUTE);
        world.forget();
        world.run(20 * MINUTE);
        assertTrue(first.runs > 1100 && usual.runs < 300, first.runs + " and " + usual.runs);
    }

    /** Whichever package of a jam it is, also the one that waits in the lift does not count as coming. */
    @Test
    void anotherWarehouseTakesOverWhenALiftIsJammed() {
        for (int later = 10; later <= 160; later += 10) {
            SupplyWorld here = new SupplyWorld();
            long near = here.warehouse();
            here.put(near, IRON, 1000);
            here.put(near, COBBLE, 1000);
            long junction = here.junction();
            long[] line = here.exit(near, 8, junction);
            here.graph.addGate(line[4], false);
            here.stop(line[7]).on = true;
            here.new Port(here.belt(junction, 4, BeltGraph.NOWHERE), 1024, COBBLE);
            here.run(later);
            SupplyWorld.Port port = here.new Port(here.belt(junction, 4, BeltGraph.NOWHERE), 64, IRON);
            port.demands.getFirst().setFirst(true);
            here.run(40);
            long far = here.warehouse();
            here.put(far, IRON, 1000);
            here.exit(far, 30, junction);
            here.run(2 * MINUTE);
            assertEquals(1, port.arrived, "Ordered after " + later + " ticks");
        }
    }

    @Test
    void anItemOrderedAnewCountsWhatIsAlreadyComing() {
        long block = world.warehouse();
        world.put(block, IRON, 1000);
        world.run(3);
        SupplyWorld.Port port = world.new Port(world.exit(block, 40, BeltGraph.NOWHERE), 64, IRON);
        world.run(MINUTE / 60);
        // at some of these moments the exit has room
        for (int i = 0; i < 40; i++) {
            world.run(1);
            Demand anew = new Demand(port.cell, IRON, 64);
            anew.start(0);
            anew.setOpen(true);
            port.demands.set(0, anew);
            world.supply.setDemands(port.cell, port.demands);
        }
        world.run(2 * MINUTE);
        assertEquals(1, port.arrived);
    }

    /** One package stands aside for ever, and the only other exit is always busy. */
    @Test
    void aPortWithAStrandedPackageStillGetsItsShare() {
        for (int more = 0; more < Demand.POLL; more++) {
            SupplyWorld here = new SupplyWorld();
            long block = here.warehouse();
            here.put(block, IRON, 100_000);
            here.put(block, COBBLE, 100_000);
            long end = here.junction();
            long aside = here.junction();
            here.exit(block, 3, aside);
            long[] gone = here.belt(aside, 8, end);
            SupplyWorld.Port port = here.new Port(here.belt(end, 4, BeltGraph.NOWHERE), 16, IRON);
            here.run(30);
            here.graph.removeBelt(gone[0]);
            here.run(300);
            here.exit(block, 20, end);
            here.run(more);
            here.new Machine(here.new Port(here.belt(end, 4, BeltGraph.NOWHERE), 1024, COBBLE), 20_000);
            here.run(MINUTE);
            here.new Machine(port, 60);
            here.forget();
            int before = port.arrived;
            here.run(5 * MINUTE);
            assertTrue(port.arrived > before + 10, "Shifted by " + more + ": " + (port.arrived - before));
        }
    }

    @Test
    void roomIsNotPromisedTwiceAfterAChange() {
        long block = world.warehouse();
        world.put(block, COBBLE, 1023 * 64);
        long[] in = world.belt(BeltGraph.NOWHERE, 20, block);
        world.graph.addEdgeFeedPoint(in[0], 0);
        world.new Port(world.exit(block, 5, BeltGraph.NOWHERE), 64, IRON);
        assertEquals(block, world.supply.warehouseFor(in[0], IRON, 64));
        assertTrue(world.supply.send(in[0], world.sendTo(world.withCount(IRON, 64), block)));
        assertEquals(BeltGraph.NOWHERE, world.supply.warehouseFor(in[0], IRON, 64));
        world.exit(block, 5, BeltGraph.NOWHERE);
        assertEquals(BeltGraph.NOWHERE, world.supply.warehouseFor(in[0], IRON, 64));
    }
}
