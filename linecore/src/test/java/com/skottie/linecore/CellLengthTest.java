package com.skottie.linecore;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Cells with a custom length, like ramps and curves. */
class CellLengthTest {
    private static final int SPEED = 20;
    private static final int BLOCK = TransportLine.UNITS_PER_BLOCK;
    private static final int LONG = BLOCK * 3 / 2;

    private static BeltGraph graph() {
        return new BeltGraph((pos, distance, cargo) -> {
        });
    }

    /** Belts from 0 to {@code last}, with a custom length at {@code longCell}. */
    private static BeltGraph straight(int last, int longCell, int length, int speed) {
        BeltGraph graph = graph();
        for (long pos = 0; pos <= last; pos++) {
            graph.setBelt(pos, pos == last ? BeltGraph.NOWHERE : pos + 1, pos - 1, speed, pos == longCell ? length : BLOCK);
        }
        return graph;
    }

    private static List<String> cargo(BeltGraph graph) {
        List<String> seen = new ArrayList<>();
        graph.forEachCargo((pos, distance, item) -> seen.add(pos + ":" + distance + ":" + item));
        seen.sort(null);
        return seen;
    }

    /** Ticks from the start of cell 0 to the end of the third cell. */
    private static int trip(int middleLength) {
        BeltGraph graph = straight(2, 1, middleLength, SPEED);
        boolean[] arrived = new boolean[1];
        graph.addEdgeTaker(2, cargo -> arrived[0] = true);
        graph.putAt(0, BLOCK, 1);
        int ticks = 0;
        while (!arrived[0]) {
            graph.tick();
            assertTrue(++ticks < 500);
        }
        return ticks;
    }

    @Test
    void aLongerCellTakesLonger() {
        assertEquals(trip(BLOCK) + (LONG - BLOCK) / SPEED, trip(LONG));
    }

    @Test
    void cargoKeepsItsSpacingThroughALongerCell() {
        BeltGraph graph = straight(4, 2, LONG, SPEED);
        graph.addEdgeTaker(4, cargo -> true);
        int[] ends = {BLOCK, 2 * BLOCK, 2 * BLOCK + LONG, 3 * BLOCK + LONG, 4 * BLOCK + LONG};
        graph.putAt(0, BLOCK, 1);
        for (int tick = 0; tick < BLOCK / SPEED; tick++) {
            graph.tick();
        }
        graph.putAt(0, BLOCK, 2);
        int both = 0;
        for (int tick = 0; tick < 200; tick++) {
            graph.tick();
            int[] place = {-1, -1, -1};
            graph.forEachCargo((pos, distance, item) -> place[item] = ends[(int) pos] - distance);
            if (place[1] >= 0 && place[2] >= 0) {
                assertEquals(TransportLine.ITEM_SPACING, place[1] - place[2], "at tick " + tick);
                both++;
            }
        }
        // the first one continues to the center of the taker, the second one follows
        assertEquals((3 * BLOCK + LONG + BLOCK / 2) / SPEED, both, 2);
    }

    @Test
    void cargoIsReportedOnTheLongerCellFromEdgeToEdge() {
        BeltGraph graph = straight(2, 1, LONG, SPEED);
        graph.putAt(1, LONG - 10, 7);
        graph.putAt(1, 10, 8);
        assertEquals(List.of("1:10:8", "1:350:7"), cargo(graph));
        assertArrayEquals(new int[] {8, 7}, graph.cargoOn(1));
        assertEquals(BeltGraph.NO_CARGO, graph.take(0));
        assertEquals(BeltGraph.NO_CARGO, graph.take(2));
        assertEquals(8, graph.take(1));
        assertEquals(7, graph.take(1));
    }

    /** Ticks from the start of cell 1 to a taker at its center. */
    private static int toTheMiddle(int length) {
        BeltGraph graph = straight(2, 1, length, SPEED);
        boolean[] taken = new boolean[1];
        graph.addTaker(1, cargo -> taken[0] = true);
        assertEquals(2, graph.lineCount());
        graph.putAt(1, length, 1);
        int ticks = 0;
        while (!taken[0]) {
            graph.tick();
            assertTrue(++ticks < 500);
        }
        return ticks;
    }

    @Test
    void aTakerSitsInTheMiddleOfALongerCell() {
        assertEquals(toTheMiddle(BLOCK) + (LONG - BLOCK) / 2 / SPEED, toTheMiddle(LONG));
    }

    @Test
    void aFeedPointSitsInTheMiddleOfALongerCell() {
        BeltGraph graph = straight(2, 1, LONG, SPEED);
        graph.addFeedPoint(1);
        assertTrue(graph.feed(1, 5));
        assertEquals(List.of("1:" + LONG / 2 + ":5"), cargo(graph));
    }

    @Test
    void aLoadedGraphWithALongerCellIsTheSame() {
        BeltGraph graph = straight(4, 2, LONG, SPEED);
        graph.addFeedPoint(0);
        for (int cargo = 0; cargo < 4; cargo++) {
            for (int waited = 0; !graph.feed(0, cargo); waited++) {
                graph.tick();
                assertTrue(waited < 100);
            }
            graph.tick();
        }
        BeltGraph loaded = graph();
        loaded.load(graph.save(), position -> SPEED, position -> position == 2 ? LONG : BLOCK);
        loaded.addFeedPoint(0);
        assertEquals(cargo(graph), cargo(loaded));
        for (int tick = 0; tick < 100; tick++) {
            graph.tick();
            loaded.tick();
            assertEquals(cargo(graph), cargo(loaded), "at tick " + tick);
        }
    }

    @Test
    void cargoKeepsItsPartOfTheWayWhenItsCellChangesLength() {
        BeltGraph graph = straight(2, 1, BLOCK, SPEED);
        graph.putAt(1, BLOCK / 2, 7);
        graph.putAt(0, BLOCK / 2, 8);
        graph.setBelt(1, 2, 0, SPEED, LONG);
        assertEquals(List.of("0:" + BLOCK / 2 + ":8", "1:" + LONG / 2 + ":7"), cargo(graph));
        graph.setBelt(1, 2, 0, SPEED, BLOCK);
        assertEquals(List.of("0:" + BLOCK / 2 + ":8", "1:" + BLOCK / 2 + ":7"), cargo(graph));
    }

    @Test
    void anOddLengthIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> graph().setBelt(0, 1, -1, SPEED, 241));
        assertThrows(IllegalArgumentException.class, () -> graph().setBelt(0, 1, -1, SPEED, 0));
    }

    /** Throughput of five cells in 600 ticks. */
    private static int through(int middleLength, int speed) {
        BeltGraph graph = straight(4, 2, middleLength, speed);
        graph.addEdgeFeedPoint(0);
        int[] out = new int[1];
        graph.addEdgeTaker(4, cargo -> ++out[0] > 0);
        for (int tick = 0; tick < 600; tick++) {
            graph.feed(0, tick);
            graph.tick();
        }
        return out[0];
    }

    @Test
    void aFullBeltKeepsItsRateThroughALongerCell() {
        for (int speed : new int[] {15, 16, 30, 60, 120}) {
            int usual = through(BLOCK, speed);
            assertTrue(usual > 30, "speed " + speed);
            // one more can still be on the longer belt
            assertEquals(usual, through(LONG, speed), 1, "speed " + speed);
        }
    }

    @Test
    void aRingWithALongerCellFillsUpAndKeepsMoving() {
        BeltGraph graph = graph();
        for (long pos = 0; pos < 4; pos++) {
            graph.setBelt(pos, (pos + 1) % 4, (pos + 3) % 4, SPEED, pos == 1 ? LONG : BLOCK);
        }
        // 1080 units, enough for four
        graph.putAt(0, BLOCK / 2, 0);
        graph.putAt(1, LONG / 2, 1);
        graph.putAt(2, BLOCK / 2, 2);
        graph.putAt(3, BLOCK / 2, 3);
        for (int tick = 0; tick < 300; tick++) {
            List<String> before = cargo(graph);
            graph.tick();
            assertEquals(4, cargo(graph).size());
            assertNotEquals(before, cargo(graph), "at tick " + tick);
        }
    }
}
