package com.skottie.linecore;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StockTest {
    private static final int[] STACKS = {64, 64, 16, 1};
    private final Stock stock = new Stock(item -> STACKS[item % 4]);

    @Test
    void everyBlockIsAWarehouseOfItsOwn() {
        for (long pos = 1; pos <= 3; pos++) {
            stock.add(pos);
            stock.at(pos).store((int) pos, 10 * pos);
        }
        assertEquals(3, stock.warehouses().size());
        assertEquals(0, stock.at(1).has(2));
        assertEquals(20, stock.at(1).take(1, 5) + stock.at(2).take(2, 15));
        assertEquals(Map.of(2, 5L), stock.remove(2));
        assertEquals(Map.of(1, 5L), stock.content(1));
        assertEquals(Map.of(3, 30L), stock.content(3));
    }

    @Test
    void roomIsCountedInPartsOfAStack() {
        stock.add(1);
        Stock.Warehouse one = stock.at(1);
        one.store(0, 16);
        one.store(2, 16);
        one.store(3, 1);
        assertEquals(2.25, one.used(), 1e-9);
        assertTrue(one.holds(0, 64 * Stock.STACKS - 144));
        assertFalse(one.holds(0, 64 * Stock.STACKS - 143));
    }

    @Test
    void theRoomShowsAsFullOnlyWhenNothingMoreFits() {
        stock.add(1);
        Stock.Warehouse one = stock.at(1);
        assertEquals(0, one.shown());
        one.store(0, 1);
        assertEquals(1, one.shown());
        one.store(0, 64 * Stock.STACKS - 65);
        assertEquals(1023, one.shown());
        one.store(0, 1);
        assertEquals(1023, one.shown(), "a stack short");
        one.store(0, 61);
        assertEquals(1023, one.shown(), "two items short");
        one.store(0, 1);
        assertEquals(1023, one.shown(), "one item short");
        one.store(0, 1);
        assertEquals(1024, one.shown());
        one.take(0, 1);
        assertEquals(1023, one.shown());
    }

    @Test
    void whatWasPromisedGoesInAboveTheRoom() {
        stock.add(1);
        stock.at(1).store(3, 1024);
        assertFalse(stock.at(1).holds(0, 1));
        stock.at(1).store(0, 64);
        assertEquals(1025, stock.at(1).used(), 1e-9);
    }

    @Test
    void nothingIsLostWhateverHappens() {
        for (int seed = 0; seed < 200; seed++) {
            Stock random = new Stock(item -> STACKS[item % 4]);
            Random dice = new Random(seed);
            Set<Long> blocks = new TreeSet<>();
            Map<Integer, Long> expected = new TreeMap<>();
            for (int step = 0; step < 300; step++) {
                long pos = 1000 + dice.nextInt(4) + 100 * dice.nextInt(4);
                int item = dice.nextInt(12);
                int what = dice.nextInt(10);
                if (what < 2 && blocks.add(pos)) {
                    random.add(pos);
                } else if (what == 2 && blocks.remove(pos)) {
                    random.remove(pos).forEach((kind, count) -> expected.merge(kind, -count, Long::sum));
                } else if (what > 2 && blocks.contains(pos)) {
                    long count = 1 + dice.nextInt(5000);
                    if (what < 7) {
                        if (random.at(pos).holds(item, count)) {
                            random.at(pos).store(item, count);
                            expected.merge(item, count, Long::sum);
                        }
                    } else {
                        expected.merge(item, -random.at(pos).take(item, count), Long::sum);
                    }
                }
                expected.values().removeIf(count -> count == 0);
                Map<Integer, Long> inBlocks = new TreeMap<>();
                double used = 0;
                for (long block : blocks) {
                    double stacks = 0;
                    for (Map.Entry<Integer, Long> entry : random.content(block).entrySet()) {
                        inBlocks.merge(entry.getKey(), entry.getValue(), Long::sum);
                        assertTrue(entry.getValue() > 0);
                        stacks += entry.getValue() / (double) STACKS[entry.getKey() % 4];
                    }
                    assertTrue(stacks <= Stock.STACKS + 1e-3);
                    used += stacks;
                }
                Map<Integer, Long> inWarehouses = new HashMap<>();
                double counted = 0;
                for (Stock.Warehouse warehouse : random.warehouses()) {
                    warehouse.content().forEach((kind, count) -> inWarehouses.merge(kind, count, Long::sum));
                    counted += warehouse.used();
                }
                assertEquals(expected, inBlocks);
                assertEquals(expected, inWarehouses);
                assertEquals(used, counted, 1e-6);
            }
        }
    }
}
