package com.skottie.linecore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

class TransportLineTest {
    private static final int SPEED = 16;
    private static final int BLOCK = TransportLine.UNITS_PER_BLOCK;
    private static final int SPACING = TransportLine.ITEM_SPACING;

    private final List<Integer> received = new ArrayList<>();

    private boolean take(int item, int overshoot) {
        return received.add(item);
    }

    @Test
    void anItemTravelsTheLengthOfTheLine() {
        TransportLine line = new TransportLine(2 * BLOCK);
        line.insert(7);
        int ticks = 2 * TransportLine.UNITS_PER_BLOCK / SPEED;
        for (int tick = 0; tick < ticks - 1; tick++) {
            line.advance(SPEED, this::take);
        }
        assertEquals(SPEED, line.distance(0));
        assertTrue(received.isEmpty());
        // reaches the end exactly and leaves in the same tick
        line.advance(SPEED, this::take);
        assertEquals(List.of(7), received);
        assertEquals(0, line.count());
    }

    @Test
    void anItemTakenFromTheMiddleLeavesTheOthersWhereTheyStand() {
        TransportLine line = new TransportLine(4 * BLOCK);
        line.insertAt(1, BLOCK / 2);
        line.insertAt(2, BLOCK + BLOCK / 2);
        line.insertAt(3, 2 * BLOCK + BLOCK / 2);
        line.removeAt(1);
        assertEquals(2, line.count());
        assertEquals(1, line.item(0));
        assertEquals(3, line.item(1));
        assertEquals(BLOCK / 2, line.distance(0));
        assertEquals(2 * BLOCK + BLOCK / 2, line.distance(1));
        assertEquals(2 * BLOCK + BLOCK / 2, line.tailDistance());
        line.removeAt(1);
        assertEquals(BLOCK / 2, line.tailDistance());
        line.removeAt(0);
        assertEquals(0, line.count());
    }

    @Test
    void itemsKeepTheirDistanceWhileTheyMove() {
        TransportLine line = new TransportLine(4 * BLOCK);
        line.insert(1);
        for (int tick = 0; tick < 10; tick++) {
            line.advance(SPEED, this::take);
        }
        line.insert(2);
        int between = line.distance(1) - line.distance(0);
        for (int tick = 0; tick < 20; tick++) {
            line.advance(SPEED, this::take);
        }
        assertEquals(between, line.distance(1) - line.distance(0));
    }

    private List<Integer> ways(TransportLine line) {
        List<Integer> seen = new ArrayList<>();
        line.forEachItem((item, distance, way) -> seen.add(way));
        return seen;
    }

    @Test
    void aRememberingLineTellsTheWayItsItemsCame() {
        TransportLine line = new TransportLine(4 * BLOCK, new int[] {1, 2}, new int[] {BLOCK, 2 * BLOCK});
        line.remember();
        line.advance(SPEED, this::take);
        assertEquals(List.of(SPEED, SPEED), ways(line));
    }

    @Test
    void anItemClosingUpCameOnlyPartOfATick() {
        TransportLine line = new TransportLine(BLOCK, new int[] {1}, new int[] {5});
        TransportLine.Sink full = (item, overshoot) -> false;
        line.remember();
        line.advance(SPEED, full);
        assertEquals(List.of(5), ways(line));
        line.remember();
        line.advance(SPEED, full);
        assertEquals(List.of(0), ways(line));
    }

    @Test
    void anItemHandedOverBringsItsWayAlong() {
        TransportLine line = new TransportLine(BLOCK);
        assertTrue(line.insert(1, 8, SPEED));
        assertEquals(BLOCK - 8, line.distance(0));
        assertEquals(List.of(SPEED), ways(line));
    }

    @Test
    void aLineThatDoesNotRememberTellsNoWay() {
        TransportLine line = new TransportLine(BLOCK, new int[] {1}, new int[] {BLOCK});
        line.advance(SPEED, this::take);
        assertEquals(List.of(0), ways(line));
    }

    @Test
    void theStartTakesOneItemPerSpacing() {
        TransportLine line = new TransportLine(BLOCK);
        assertTrue(line.insert(1));
        assertFalse(line.canInsert());
        assertFalse(line.insert(2));
        for (int tick = 0; tick < SPACING / SPEED; tick++) {
            line.advance(SPEED, this::take);
        }
        assertTrue(line.insert(2));
    }

    @Test
    void aFullSinkBacksTheLineUpNoseToTail() {
        TransportLine line = new TransportLine(4 * BLOCK);
        for (int item = 0; item < 4; item++) {
            line.insert(item);
            for (int tick = 0; tick < SPACING / SPEED; tick++) {
                line.advance(SPEED, (value, overshoot) -> false);
            }
        }
        for (int tick = 0; tick < 100; tick++) {
            line.advance(SPEED, (value, overshoot) -> false);
        }
        for (int position = 0; position < 4; position++) {
            assertEquals(position * SPACING, line.distance(position));
        }
    }

    @Test
    void aBackedUpLineDoesNotMoveAndGoesOnWhenTheSinkHasRoom() {
        TransportLine line = new TransportLine(BLOCK);
        line.insert(1);
        boolean moved = true;
        for (int tick = 0; tick < 100 && moved; tick++) {
            moved = line.advance(SPEED, (value, overshoot) -> false);
        }
        assertFalse(moved);
        assertTrue(line.advance(SPEED, this::take));
        assertEquals(List.of(1), received);
    }

    @Test
    void itemsLeaveInTheOrderTheyCame() {
        TransportLine line = new TransportLine(BLOCK);
        for (int tick = 0, item = 0; tick < 2_000; tick++) {
            if (item < 20 && line.insert(item)) {
                item++;
            }
            line.advance(SPEED, this::take);
        }
        assertEquals(IntStream.range(0, 20).boxed().toList(), received);
    }

    @Test
    void theRingGrowsPastItsFirstSize() {
        TransportLine line = new TransportLine(16 * BLOCK);
        int inserted = 0;
        for (int tick = 0; tick < 5_000; tick++) {
            if (line.insert(inserted)) {
                inserted++;
            }
            line.advance(SPEED, (value, overshoot) -> false);
        }
        // full from start to end
        assertEquals(16 + 1, line.count());
        assertEquals(0, line.item(0));
        assertEquals(16, line.item(16));
        assertEquals(16 * SPACING, line.distance(16));
    }

    @Test
    void aLineBuiltWithItemsGoesOnFromThere() {
        TransportLine line = new TransportLine(2 * BLOCK, new int[] {1, 2, 3}, new int[] {0, SPACING, 3 * SPACING});
        assertEquals(3, line.count());
        assertEquals(3 * SPACING, line.distance(2));
        line.advance(SPEED, this::take);
        assertEquals(List.of(1), received);
        assertEquals(2, line.item(0));
        assertEquals(SPACING - SPEED, line.distance(0));
    }

    @Test
    void aLineBuiltEmptyAcceptsItems() {
        TransportLine line = new TransportLine(BLOCK, new int[0], new int[0]);
        assertTrue(line.insert(1));
        assertEquals(TransportLine.UNITS_PER_BLOCK, line.distance(0));
    }

    @Test
    void itemsBuiltCloserThanTheSpacingAreSetApart() {
        TransportLine line = new TransportLine(BLOCK, new int[] {1, 2}, new int[] {SPEED, SPEED + 4});
        assertEquals(SPEED + SPACING, line.distance(1));
        // the first one leaves, the second one follows one spacing behind
        line.advance(SPEED, this::take);
        assertEquals(List.of(1), received);
        assertEquals(SPACING, line.distance(0));
    }

    @Test
    void theWalkGivesTheItemsFrontFirst() {
        TransportLine line = new TransportLine(BLOCK, new int[] {5, 6}, new int[] {SPACING, 2 * SPACING});
        List<int[]> seen = new ArrayList<>();
        line.forEachItem((item, distance, way) -> seen.add(new int[] {item, distance}));
        assertEquals(5, seen.get(0)[0]);
        assertEquals(SPACING, seen.get(0)[1]);
        assertEquals(6, seen.get(1)[0]);
        assertEquals(2 * SPACING, seen.get(1)[1]);
    }

    /** Compares the line with a simple simulation that moves every item individually. */
    @Test
    void matchesAPlainSimulation() {
        Random random = new Random(7);
        TransportLine line = new TransportLine(8 * BLOCK);
        List<int[]> plain = new ArrayList<>();
        int length = 8 * TransportLine.UNITS_PER_BLOCK;
        int next = 0;
        for (int tick = 0; tick < 20_000; tick++) {
            int speed = 1 + random.nextInt(32);
            boolean open = random.nextInt(3) != 0;
            if (random.nextBoolean() && line.canInsert()) {
                line.insert(next);
                plain.add(new int[] {next, length});
                next++;
            }
            line.advance(speed, (value, overshoot) -> open);
            // items at the end leave first, then those that reach it in this tick
            while (open && !plain.isEmpty() && plain.getFirst()[1] == 0) {
                plain.removeFirst();
            }
            int index = 0;
            while (index < plain.size()) {
                int floor = index == 0 ? 0 : plain.get(index - 1)[1] + SPACING;
                int target = plain.get(index)[1] - speed;
                if (index == 0 && open && target <= 0) {
                    plain.removeFirst();
                    continue;
                }
                plain.get(index)[1] = Math.max(target, floor);
                index++;
            }
            assertEquals(plain.size(), line.count());
            for (int i = 0; i < plain.size(); i++) {
                assertEquals(plain.get(i)[0], line.item(i));
                assertEquals(plain.get(i)[1], line.distance(i));
            }
        }
    }

    private static final class Reserving implements TransportLine.Sink {
        int reserve;

        @Override
        public boolean accept(int item, int overshoot) {
            return false;
        }

        @Override
        public int reserve() {
            return reserve;
        }
    }

    @Test
    void theLimitIsTheReserveThatHeldTheFrontBack() {
        TransportLine line = new TransportLine(BLOCK, new int[] {1}, new int[] {100});
        Reserving sink = new Reserving();
        sink.reserve = 40;
        line.advance(SPEED, sink);
        assertEquals(84, line.distance(0));
        assertEquals(0, line.limit());
        sink.reserve = 80;
        line.advance(SPEED, sink);
        assertEquals(80, line.distance(0));
        assertEquals(80, line.limit());
        line.advance(SPEED, sink);
        assertEquals(80, line.limit());
        sink.reserve = 0;
        line.advance(SPEED, sink);
        assertEquals(0, line.limit());
        assertEquals(64, line.distance(0));
    }

    @Test
    void aRestoredLineIsTheSameToTheUnit() {
        TransportLine line = new TransportLine(4 * BLOCK);
        line.insert(1);
        for (int tick = 0; tick < 20; tick++) {
            line.advance(SPEED, this::take);
        }
        line.insert(2);
        TransportLine copy = TransportLine.restored(line.length(), line.itemsInOrder(), line.gapsInOrder());
        assertTrue(copy.sameCargo(line));
        assertEquals(line.hash(), copy.hash());
        assertEquals(line.tailDistance(), copy.tailDistance());
        for (int tick = 0; tick < 200; tick++) {
            line.advance(SPEED, this::take);
            copy.advance(SPEED, this::take);
            assertEquals(line.hash(), copy.hash());
        }
    }

    @Test
    void aRigidLineMovesAsOneChain() {
        TransportLine chain = new TransportLine(4 * BLOCK);
        chain.setRigid(true);
        TransportLine belt = new TransportLine(4 * BLOCK);
        for (TransportLine line : List.of(chain, belt)) {
            line.insert(1);
            for (int tick = 0; tick < 2 * SPACING / SPEED; tick++) {
                line.advance(SPEED, (item, overshoot) -> false);
            }
            line.insert(2);
            for (int tick = 0; tick < 6 * BLOCK / SPEED; tick++) {
                line.advance(SPEED, (item, overshoot) -> false);
            }
        }
        assertEquals(0, belt.distance(0));
        assertEquals(SPACING, belt.distance(1));
        assertEquals(0, chain.distance(0));
        assertEquals(2 * SPACING, chain.distance(1));
        assertEquals(0, chain.travelled());
        assertEquals(0, chain.lastStep());
        // the front leaves and the chain moves the full distance
        chain.advance(SPEED, this::take);
        assertEquals(List.of(1), received);
        assertEquals(2 * SPACING - SPEED, chain.distance(0));
        assertEquals(SPEED, chain.travelled());
        assertEquals(SPEED, chain.lastStep());
        // an empty chain keeps moving
        TransportLine empty = new TransportLine(BLOCK);
        empty.setRigid(true);
        empty.advance(SPEED, this::take);
        assertEquals(SPEED, empty.travelled());
        TransportLine copy = TransportLine.restored(chain.length(), chain.itemsInOrder(), chain.gapsInOrder(), true, chain.travelled());
        assertEquals(chain.hash(), copy.hash());
        assertTrue(copy.rigid());
    }

    @Test
    void aRestoredLineTellsNoWay() {
        TransportLine line = TransportLine.restored(BLOCK, new int[] {1, 2}, new int[] {10, SPACING});
        assertEquals(List.of(0, 0), ways(line));
    }
}
