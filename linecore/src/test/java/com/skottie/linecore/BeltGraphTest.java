package com.skottie.linecore;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

class BeltGraphTest {
    private static final int SPEED = 20;
    private static final int BLOCK = TransportLine.UNITS_PER_BLOCK;
    private static final int TICKS_PER_BLOCK = BLOCK / SPEED;
    private static final int TICKS_PER_CARGO = TransportLine.ITEM_SPACING / SPEED;

    private final List<int[]> lost = new ArrayList<>();
    private final BeltGraph graph = new BeltGraph((pos, distance, cargo) -> lost.add(new int[] {(int) pos, cargo}));

    /** Belts from {@code first} to {@code last}, the last one leads nowhere. */
    private void straight(BeltGraph target, long first, long last) {
        for (long pos = first; pos <= last; pos++) {
            target.setBelt(pos, pos == last ? BeltGraph.NOWHERE : pos + 1, pos - 1, SPEED);
        }
    }

    private void straight(long first, long last) {
        straight(graph, first, last);
    }

    private void ticks(int count) {
        for (int tick = 0; tick < count; tick++) {
            graph.tick();
        }
    }

    /** As "pos:distance:cargo", unordered. */
    private List<String> cargo(BeltGraph target) {
        List<String> seen = new ArrayList<>();
        target.forEachCargo((pos, distance, item) -> seen.add(pos + ":" + distance + ":" + item));
        seen.sort(null);
        return seen;
    }

    private List<String> cargo() {
        return cargo(graph);
    }

    @Test
    void aRunOfBeltsIsOneLine() {
        straight(0, 99);
        assertEquals(1, graph.lineCount());
        assertEquals(100, graph.belts());
    }

    @Test
    void aPlayerTakesTheCargoOffOneBlock() {
        straight(0, 3);
        graph.putAt(1, 120, 7);
        graph.putAt(2, 120, 8);
        assertEquals(BeltGraph.NO_CARGO, graph.take(0));
        assertEquals(7, graph.take(1));
        assertEquals(List.of("2:120:8"), cargo());
        assertEquals(BeltGraph.NO_CARGO, graph.take(1));
        assertEquals(BeltGraph.NO_CARGO, graph.take(9));
    }

    /** The last belt has another speed, so it is a line of its own. */
    @Test
    void theLineBehindMovesUpWhenAPlayerEmptiesTheLastOne() {
        straight(0, 3);
        graph.setBelt(3, BeltGraph.NOWHERE, 2, 2 * SPEED);
        graph.addFeedPoint(0);
        for (int tick = 0; tick < 200; tick++) {
            graph.feed(0, 7);
            graph.tick();
        }
        int waiting = cargo().size();
        assertEquals(0, graph.awakeLines());
        int taken = 0;
        while (graph.take(3) != BeltGraph.NO_CARGO) {
            taken++;
        }
        assertTrue(taken > 0);
        ticks(200);
        assertEquals(taken, graph.cargoOn(3).length);
        assertEquals(waiting - taken, cargo().size());
    }

    @Test
    void cargoOnABlockIsReadWithoutTakingIt() {
        straight(0, 3);
        graph.putAt(1, 40, 7);
        graph.putAt(1, 200, 9);
        graph.putAt(2, 120, 8);
        assertArrayEquals(new int[0], graph.cargoOn(0));
        assertArrayEquals(new int[] {7, 9}, graph.cargoOn(1));
        assertArrayEquals(new int[] {8}, graph.cargoOn(2));
        assertArrayEquals(new int[0], graph.cargoOn(9));
        assertEquals(3, cargo().size());
    }

    @Test
    void cargoTravelsToTheEndOfTheBeltAndStops() {
        straight(0, 2);
        graph.addFeedPoint(0);
        assertTrue(graph.feed(0, 7));
        // center of belt 0 to center of belt 1, then it stops before the end
        ticks(TICKS_PER_BLOCK);
        assertEquals(List.of("1:120:7"), cargo());
        ticks(2 * TICKS_PER_BLOCK);
        assertEquals(List.of("2:120:7"), cargo());
        ticks(100);
        assertEquals(List.of("2:120:7"), cargo());
    }

    /**
     * If the next belt is removed while cargo is in the second half of the block, the cargo moves back to the center.
     */
    @Test
    void cargoPastTheNewEndGoesBackToTheMiddle() {
        straight(0, 3);
        graph.addFeedPoint(0);
        assertTrue(graph.feed(0, 7));
        // to 100 units before the end of belt 2
        ticks((BLOCK / 2 + BLOCK + BLOCK - 100) / SPEED);
        assertEquals(List.of("2:100:7"), cargo());
        graph.removeBelt(3);
        ticks(100);
        assertEquals(List.of("2:120:7"), cargo());
    }

    /** Cargo queued behind it moves back as well. */
    @Test
    void theQueueBehindACargoPastTheNewEndGoesBackWithIt() {
        straight(0, 4);
        graph.addFeedPoint(0);
        assertTrue(graph.feed(0, 7));
        ticks(TICKS_PER_CARGO);
        assertTrue(graph.feed(0, 8));
        // 100 units before the end of belt 3, the second one spacing behind
        ticks((BLOCK / 2 + 2 * BLOCK - 100) / SPEED);
        assertEquals(List.of("2:100:8", "3:100:7"), cargo());
        graph.removeBelt(4);
        ticks(100);
        assertEquals(List.of("2:120:8", "3:120:7"), cargo());
    }

    /** A line that is woken and stepped by another line in the same tick must only be scheduled once. */
    @Test
    void aLineWokenAndSteppedInOneTickIsListedOnce() {
        straight(0, 5);
        graph.addFeedPoint(2);
        graph.addFeedPoint(4);
        boolean[] ready = new boolean[1];
        graph.addTaker(5, cargo -> ready[0]);
        // fill the two front lines so they fall asleep, the last one stays empty
        for (int cargo = 0; cargo < 20; cargo++) {
            graph.feed(2, cargo);
            ticks(TICKS_PER_CARGO);
        }
        ticks(10 * TICKS_PER_BLOCK);
        assertEquals(0, graph.awakeLines());
        assertEquals(3, graph.lineCount());
        ready[0] = true;
        graph.wake(5);
        assertTrue(graph.feed(0, 99));
        for (int tick = 0; tick < 20 * TICKS_PER_BLOCK; tick++) {
            ticks(1);
        }
        assertTrue(cargo().isEmpty());
    }

    /** Cargo ports put cargo half a block before the belt and take it half a block after it. */
    @Test
    void edgeFeedPointsAndTakersWorkInThePortsMiddle() {
        straight(0, 2);
        graph.addEdgeFeedPoint(0);
        assertTrue(graph.feed(0, 7));
        assertEquals(List.of("0:" + (BLOCK + BeltGraph.HALF_BLOCK) + ":7"), cargo());
        List<Integer> seen = new ArrayList<>();
        graph.addEdgeTaker(2, cargo -> {
            seen.add(cargo);
            return false;
        });
        ticks(4 * TICKS_PER_BLOCK);
        assertEquals(List.of("2:" + -BeltGraph.HALF_BLOCK + ":7"), cargo());
        assertTrue(!seen.isEmpty());
    }

    @Test
    void edgesReachAsFarAsTheirOwnerSays() {
        int reach = BLOCK * 20 / 16;
        straight(0, 2);
        graph.addEdgeFeedPoint(0, reach);
        assertTrue(graph.feed(0, 7));
        assertEquals(List.of("0:" + (BLOCK + reach) + ":7"), cargo());
        List<Integer> seen = new ArrayList<>();
        graph.addEdgeTaker(2, cargo -> {
            seen.add(cargo);
            return false;
        }, reach);
        ticks(6 * TICKS_PER_BLOCK);
        assertEquals(List.of("2:" + -reach + ":7"), cargo());
        assertTrue(!seen.isEmpty());
    }

    @Test
    void anEdgeTakerTakesFromTheEnd() {
        straight(0, 1);
        graph.addEdgeFeedPoint(0);
        boolean[] ready = new boolean[1];
        int[] taken = new int[1];
        graph.addEdgeTaker(1, cargo -> ready[0] && ++taken[0] > 0);
        graph.feed(0, 1);
        ticks(TICKS_PER_CARGO);
        graph.feed(0, 2);
        ticks(4 * TICKS_PER_BLOCK);
        assertEquals(List.of("1:" + -BeltGraph.HALF_BLOCK + ":1", "1:" + (TransportLine.ITEM_SPACING - BeltGraph.HALF_BLOCK) + ":2"), cargo());
        ready[0] = true;
        graph.wake(1);
        ticks(2 * TICKS_PER_BLOCK);
        assertEquals(2, taken[0]);
        assertTrue(cargo().isEmpty());
    }

    /** Cargo waits at the cell center until the taker is ready. */
    @Test
    void anEdgeTakerThatIsNotReadyLetsTheCargoWaitInTheMiddle() {
        straight(0, 1);
        graph.addFeedPoint(0);
        boolean[] ready = new boolean[1];
        int[] taken = new int[1];
        graph.addEdgeTaker(1, new BeltGraph.Taker() {
            @Override
            public boolean take(int cargo) {
                return ready[0] && ++taken[0] > 0;
            }

            @Override
            public boolean ready(int cargo) {
                return ready[0];
            }
        });
        graph.feed(0, 5);
        ticks(4 * TICKS_PER_BLOCK);
        assertEquals(List.of("1:" + BeltGraph.HALF_BLOCK + ":5"), cargo());
        ready[0] = true;
        graph.wake(1);
        ticks(TICKS_PER_BLOCK);
        assertEquals(1, taken[0]);
        assertTrue(cargo().isEmpty());
    }

    /** The rest of a partially taken cargo stays at the end and is offered again. */
    /** From one store right into the next. */
    @Test
    void aBeltOfOneBlockKeepsTheEdgeStillInUse() {
        straight(0, 0);
        BeltGraph.Taker taker = cargo -> false;
        graph.addEdgeFeedPoint(0, 0);
        graph.addEdgeTaker(0, taker, 0);
        graph.removeTaker(0, taker);
        assertTrue(graph.feed(0, 7));
        assertEquals(List.of("0:" + BLOCK + ":7"), cargo(), "starts at the edge");

        graph.addEdgeTaker(0, taker, 0);
        graph.removeFeedPoint(0);
        ticks(2 * TICKS_PER_BLOCK);
        assertEquals(List.of("0:0:7"), cargo(), "ends at the edge");
    }

    @Test
    void anEdgeTakerTakesPartAndTheRestWaitsAtTheEnd() {
        straight(0, 1);
        graph.addFeedPoint(0);
        int[] room = {3};
        int[] taken = new int[1];
        graph.addEdgeTaker(1, new BeltGraph.Taker() {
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
        graph.feed(0, 10);
        ticks(4 * TICKS_PER_BLOCK);
        assertEquals(3, taken[0]);
        assertEquals(List.of("1:" + -BeltGraph.HALF_BLOCK + ":7"), cargo());
        room[0] = 20;
        graph.wake(1);
        ticks(2);
        assertEquals(10, taken[0]);
        assertTrue(cargo().isEmpty());
    }

    @Test
    void aFeedWithoutAFeedPointFails() {
        straight(0, 2);
        assertFalse(graph.feed(1, 7));
    }

    @Test
    void aFeedPointTakesOneCargoPerSpacing() {
        straight(0, 2);
        graph.addFeedPoint(0);
        assertTrue(graph.feed(0, 1));
        assertFalse(graph.feed(0, 2));
        ticks(TICKS_PER_CARGO);
        assertTrue(graph.feed(0, 2));
    }

    @Test
    void aFeedPointInTheMiddleCutsTheBeltWithoutMovingAnything() {
        straight(0, 3);
        graph.addFeedPoint(0);
        graph.feed(0, 7);
        ticks(TICKS_PER_BLOCK / 2);
        List<String> before = cargo();
        graph.addFeedPoint(2);
        assertEquals(2, graph.lineCount());
        assertEquals(before, cargo());
        ticks(4 * TICKS_PER_BLOCK);
        assertEquals(List.of("3:120:7"), cargo());
    }

    @Test
    void placingABeltBetweenTwoJoinsThemWithTheirCargo() {
        straight(0, 1);
        straight(3, 4);
        graph.addFeedPoint(3);
        graph.feed(3, 7);
        graph.removeFeedPoint(3);
        assertEquals(2, graph.lineCount());
        graph.setBelt(1, 2, 0, SPEED);
        graph.setBelt(2, 3, 1, SPEED);
        assertEquals(1, graph.lineCount());
        assertEquals(List.of("3:120:7"), cargo());
    }

    /** A taker that was busy while the belt filled up gets cargo again after waking the belt. */
    @Test
    void aTakerInTheMiddleTakesAgainFromAStandingBelt() {
        straight(0, 5);
        graph.addFeedPoint(0);
        boolean[] ready = new boolean[1];
        int[] taken = new int[1];
        graph.addTaker(2, new BeltGraph.Taker() {
            @Override
            public boolean take(int cargo) {
                if (ready[0]) {
                    taken[0]++;
                }
                return ready[0];
            }

            @Override
            public boolean ready(int cargo) {
                return ready[0];
            }
        });
        for (int cargo = 0; cargo < 40; cargo++) {
            graph.feed(0, cargo);
            ticks(TICKS_PER_CARGO);
        }
        ticks(20 * TICKS_PER_BLOCK);
        assertEquals(0, graph.awakeLines());
        assertEquals(0, taken[0]);
        ready[0] = true;
        graph.wake(2);
        ticks(4 * TICKS_PER_CARGO);
        assertTrue(taken[0] > 0, "the taker got the cargo standing before it");
    }

    @Test
    void cargoLosesAtMostATickPerCut() {
        straight(0, 5);
        graph.addFeedPoint(0);
        graph.addTaker(1, cargo -> false);
        graph.addTaker(3, cargo -> false);
        assertEquals(3, graph.lineCount());
        graph.feed(0, 7);
        ticks(6 * TICKS_PER_BLOCK + 2);
        assertEquals(List.of("5:120:7"), cargo());
    }

    @Test
    void aBeltAtFullFlowKeepsItsRateThroughACut() {
        straight(0, 3);
        graph.addFeedPoint(0);
        graph.addTaker(1, cargo -> false);
        int[] arrived = new int[1];
        graph.addTaker(3, cargo -> ++arrived[0] > 0);
        for (int tick = 0; tick < 2_000; tick++) {
            graph.feed(0, 1);
            graph.tick();
        }
        // center of belt 0 to center of belt 3
        assertEquals((2_000 - 3 * TICKS_PER_BLOCK) / TICKS_PER_CARGO, arrived[0], 2);
    }

    /** As when a claim takes back a junction that was set onto a belt. */
    @Test
    void aBeltPutBackAtOnceKeepsItsCargo() {
        straight(0, 4);
        graph.addFeedPoint(0);
        graph.feed(0, 1);
        ticks(2 * TICKS_PER_BLOCK);
        List<String> before = cargo();
        graph.removeBelt(2);
        graph.addJunction(2);
        graph.removeJunction(2);
        graph.setBelt(2, 3, 1, SPEED);
        assertEquals(before, cargo());
        assertTrue(lost.isEmpty());
    }

    @Test
    void removingABeltLosesWhatStoodOnItAndKeepsTheRest() {
        straight(0, 4);
        graph.addFeedPoint(0);
        graph.feed(0, 1);
        ticks(2 * TICKS_PER_BLOCK);
        graph.feed(0, 2);
        ticks(1);
        graph.removeBelt(2);
        assertEquals(2, graph.lineCount());
        assertEquals(1, lost.size());
        assertEquals(2, lost.getFirst()[0]);
        assertEquals(1, lost.getFirst()[1]);
        assertEquals(1, cargo().size());
        assertTrue(cargo().getFirst().startsWith("0:"));
    }

    @Test
    void twoBeltsPointingAtEachOtherMeetAndStop() {
        graph.setBelt(0, 1, -1, SPEED);
        graph.setBelt(1, 0, 2, SPEED);
        graph.addFeedPoint(0);
        graph.feed(0, 7);
        ticks(10 * TICKS_PER_BLOCK);
        assertEquals(List.of("0:120:7"), cargo());
    }

    @Test
    void aTakerTakesWhatItWantsAndTheRestGoesOn() {
        straight(0, 3);
        graph.addFeedPoint(0);
        List<Integer> taken = new ArrayList<>();
        graph.addTaker(1, cargo -> cargo == 2 && taken.add(cargo));
        graph.feed(0, 1);
        ticks(TICKS_PER_CARGO);
        graph.feed(0, 2);
        ticks(TICKS_PER_CARGO);
        graph.feed(0, 3);
        ticks(6 * TICKS_PER_BLOCK);
        assertEquals(List.of(2), taken);
        assertEquals(List.of("2:120:3", "3:120:1"), cargo());
    }

    /** A taker that is only ready from time to time still gets one cargo per trip. */
    @Test
    void aTakerKeepsTakingFromTheMiddleOfAFullBelt() {
        straight(0, 7);
        graph.addFeedPoint(0);
        for (int cargo = 1; cargo <= 8; cargo++) {
            graph.feed(0, cargo);
            ticks(TICKS_PER_CARGO);
        }
        ticks(10 * TICKS_PER_BLOCK);
        assertEquals(0, graph.awakeLines());
        List<Integer> taken = new ArrayList<>();
        boolean[] ready = {true};
        graph.addTaker(5, cargo -> {
            if (ready[0]) {
                ready[0] = false;
                taken.add(cargo);
                return true;
            }
            return false;
        });
        for (int trip = 0; trip < 5; trip++) {
            ticks(3 * TICKS_PER_BLOCK);
            ready[0] = true;
            graph.wake(5);
        }
        ticks(3 * TICKS_PER_BLOCK);
        // everything up to its cell, cargo beyond it stays
        assertEquals(List.of(3, 4, 5, 6, 7, 8), taken.stream().sorted().toList());
    }

    /**
     * Cargo that already moved past the taker but stopped in its cell is offered first. Cargo behind it keeps its
     * spacing.
     */
    @Test
    void aTakerTakesTheCargoThatStoppedInItsCellBeyondTheCut() {
        straight(0, 5);
        graph.addFeedPoint(0);
        boolean[] ready = new boolean[1];
        List<Integer> taken = new ArrayList<>();
        // only ready while it is home
        graph.addTaker(2, new BeltGraph.Taker() {
            @Override
            public boolean take(int cargo) {
                if (ready[0]) {
                    ready[0] = false;
                    taken.add(cargo);
                    return true;
                }
                return false;
            }

            @Override
            public boolean ready(int cargo) {
                return ready[0];
            }
        });
        for (int cargo = 1; cargo <= 5; cargo++) {
            graph.feed(0, cargo);
            ticks(TICKS_PER_CARGO);
        }
        ticks(10 * TICKS_PER_BLOCK);
        // the fourth one moved on and stopped in the center of the taker's cell
        assertEquals(List.of("1:120:5", "3:120:3", "3:360:4", "4:120:2", "5:120:1"), cargo());
        ready[0] = true;
        graph.wake(2);
        ticks(2 * TICKS_PER_BLOCK);
        assertEquals(List.of(4), taken);
        assertEquals(List.of("2:120:5", "3:120:3", "4:120:2", "5:120:1"), cargo());
    }

    @Test
    void aTakerAtTheEndHoldsTheBeltUpUntilItIsReady() {
        straight(0, 1);
        graph.addFeedPoint(0);
        boolean[] ready = new boolean[1];
        graph.addTaker(1, cargo -> ready[0]);
        graph.feed(0, 1);
        ticks(5 * TICKS_PER_BLOCK);
        assertEquals(0, graph.awakeLines());
        ready[0] = true;
        graph.wake(1);
        ticks(2);
        assertTrue(cargo().isEmpty());
    }

    @Test
    void aGateLetsCargoThroughOnTheBeatOnly() {
        straight(0, 3);
        graph.addFeedPoint(0);
        graph.addGate(1, true);
        List<Long> arrivals = new ArrayList<>();
        graph.addTaker(3, cargo -> arrivals.add(graph.tickCount()));
        for (int wait = 0; wait < TICKS_PER_CARGO; wait++) {
            graph.feed(0, wait);
            ticks(5 * TICKS_PER_CARGO + wait + 1);
        }
        assertEquals(TICKS_PER_CARGO, arrivals.size());
        assertEquals(1, arrivals.stream().map(tick -> tick % TICKS_PER_CARGO).distinct().count());
    }

    /** Four feeders with 20 per minute each fill a belt with 80 per minute, so no unusable gaps are left. */
    @Test
    void fourMinersFillATierOneBelt() {
        int speed = 16;
        BeltGraph target = new BeltGraph((pos, distance, cargo) -> {
        });
        for (long pos = 0; pos <= 20; pos++) {
            target.setBelt(pos, pos == 20 ? BeltGraph.NOWHERE : pos + 1, pos - 1, speed);
        }
        long[] feeds = {1, 3, 5, 7};
        for (long feed : feeds) {
            target.addFeedPoint(feed);
        }
        int[] arrived = new int[1];
        target.addTaker(20, cargo -> {
            arrived[0]++;
            return true;
        });
        int minute = 20 * 60;
        int[] waiting = new int[feeds.length];
        int most = 0;
        int before = 0;
        for (int tick = 0; tick < 10 * minute; tick++) {
            if (tick == minute) {
                before = arrived[0];
            }
            for (int miner = 0; miner < feeds.length; miner++) {
                // one every 3 s, with different offsets
                if ((tick + miner * 13) % 60 == 0) {
                    waiting[miner]++;
                }
                if (waiting[miner] > 0 && target.feed(feeds[miner], miner)) {
                    waiting[miner]--;
                }
                most = Math.max(most, waiting[miner]);
            }
            target.tick();
        }
        assertEquals(80 * 9, arrived[0] - before, 2);
        assertTrue(most <= 2, "a miner held " + most);
    }

    /**
     * A feeder on an empty line waiting for alignment with the line ahead has to be asked again, although its own line
     * never moves.
     */
    @Test
    void aFeederOffTheBeatOfALineAheadGetsOnAtTheNextBeat() {
        straight(0, 9);
        graph.addFeedPoint(0);
        graph.addFeedPoint(4);
        assertTrue(graph.feed(4, 1));
        ticks(5);
        // out of alignment after 5 ticks
        assertFalse(graph.feed(0, 2));
        boolean[] fed = new boolean[1];
        graph.whenRoom(0, () -> fed[0] = graph.feed(0, 2));
        for (int tick = 0; tick < TICKS_PER_CARGO && !fed[0]; tick++) {
            graph.tick();
        }
        assertTrue(fed[0]);
    }

    /** If the cargo on a loop is never aligned, the feeder still gets its turn after one spacing. */
    @Test
    void aFeederInARingWithCargoOffTheBeatStillGetsOn() {
        int speed = 80;
        int cells = 72;
        BeltGraph target = new BeltGraph((pos, distance, cargo) -> {
        });
        for (long pos = 0; pos < cells; pos++) {
            target.setBelt(pos, (pos + 1) % cells, (pos + cells - 1) % cells, speed);
        }
        target.addFeedPoint(12);
        // split the loop, so the cargo behind matters as well
        target.addFeedPoint(40);
        target.tick();
        target.putAt(30, 40, 1);
        target.putAt(60, 80, 1);
        for (int tick = 0; tick < 50; tick++) {
            target.tick();
        }
        boolean[] fed = new boolean[1];
        if (!(fed[0] = target.feed(12, 2))) {
            target.whenRoom(12, () -> fed[0] = target.feed(12, 2));
        }
        int waited = 0;
        while (!fed[0] && waited < 200) {
            target.tick();
            waited++;
        }
        assertTrue(fed[0], "the feeder got on");
        assertTrue(waited <= TransportLine.ITEM_SPACING / speed + 1, "waited " + waited + " ticks");
    }

    @Test
    void aBeltLosesNothingAtAGate() {
        for (int every : new int[] {TICKS_PER_CARGO, TICKS_PER_CARGO + 1}) {
            BeltGraph target = new BeltGraph((pos, distance, cargo) -> {
            });
            straight(target, 0, 5);
            target.addFeedPoint(0);
            target.addGate(3, true);
            List<Long> arrivals = new ArrayList<>();
            target.addTaker(5, cargo -> arrivals.add(target.tickCount()));
            for (int tick = 0; tick < 5; tick++) {
                target.tick();
            }
            // ready every few ticks, feeds as soon as the belt allows it
            int ready = 0;
            int fed = 0;
            for (int tick = 0; fed < 40; tick++) {
                assertTrue(tick < 40 * every + 2 * TICKS_PER_CARGO, "every " + every + " fell behind");
                if (tick % every == 0) {
                    ready++;
                }
                if (ready > fed && target.feed(0, fed)) {
                    fed++;
                }
                target.tick();
            }
            for (int tick = 0; tick < 8 * TICKS_PER_BLOCK; tick++) {
                target.tick();
            }
            assertEquals(40, arrivals.size());
            long time = arrivals.get(arrivals.size() - 1) - arrivals.get(0);
            assertTrue(Math.abs(time - 39 * every) <= TICKS_PER_CARGO, "every " + every + " took " + time);
        }
        straight(0, 3);
        graph.addFeedPoint(0);
        graph.addGate(2, true);
        List<Integer> taken = new ArrayList<>();
        graph.addTaker(3, taken::add);
        graph.removeGate(2);
        graph.feed(0, 1);
        ticks(4 * TICKS_PER_BLOCK);
        assertEquals(List.of(1), taken);
    }

    @Test
    void aGateKeepsItsCargo() {
        straight(0, 3);
        graph.addFeedPoint(0);
        graph.addGate(1, true);
        graph.feed(0, 7);
        for (int tick = 0; tick < 2 * TICKS_PER_CARGO && graph.save().heldCargo().length == 0; tick++) {
            ticks(1);
        }
        assertEquals(1, graph.save().heldCargo().length);
        BeltGraph loaded = new BeltGraph((pos, distance, cargo) -> lost.add(new int[] {(int) pos, cargo}));
        loaded.addGate(1, true);
        loaded.load(graph.save(), position -> SPEED);
        assertTrue(loaded.holds(1));
        loaded.removeBelt(1);
        loaded.removeGate(1);
        assertEquals(7, lost.get(0)[1]);
    }

    /** Saves at every tick of a beat. */
    @Test
    void cargoThroughGatesSurvivesASave() {
        for (int offset = 0; offset < TICKS_PER_CARGO; offset++) {
            BeltGraph source = new BeltGraph((pos, distance, cargo) -> {
            });
            straight(source, 0, 9);
            source.addFeedPoint(0);
            source.addGate(3, true);
            source.addGate(6, false);
            for (int cargo = 0; cargo < 6; cargo++) {
                source.feed(0, cargo);
                for (int tick = 0; tick < TICKS_PER_CARGO; tick++) {
                    source.tick();
                }
            }
            for (int tick = 0; tick < offset; tick++) {
                source.tick();
            }
            BeltGraph.Saved saved = source.save();
            List<Integer> on = new ArrayList<>();
            source.forEachCargo((pos, distance, cargo) -> on.add(cargo));
            BeltGraph loaded = new BeltGraph((pos, distance, cargo) -> {
            });
            loaded.addGate(3, true);
            loaded.addGate(6, false);
            loaded.load(saved, position -> SPEED);
            assertEquals(cargo(source).stream().sorted().toList(), cargo(loaded).stream().sorted().toList(), "offset " + offset);
            assertEquals(source.holds(3), loaded.holds(3));
            assertEquals(source.holds(6), loaded.holds(6));
            assertEquals(saved.heldCargo().length + on.size(), saved.heldCargo().length + cargo(loaded).size(), "offset " + offset);
            assertEquals(source.tickCount(), loaded.tickCount(), "the beat goes on where it was");
            assertEquals(source.chainPhase(3), loaded.chainPhase(3), "the chain stands where it stood, offset " + offset);
            for (int tick = 0; tick < 12 * TICKS_PER_BLOCK; tick++) {
                source.tick();
                loaded.tick();
                assertEquals(cargo(source).stream().sorted().toList(), cargo(loaded).stream().sorted().toList(), "offset " + offset + " after " + tick);
            }
        }
    }

    /**
     * Cargo behind a gate with a beat moves as a rigid chain: if the front stops, everything stops, and the gate only
     * releases cargo onto a free tray. Rebuilding the lines must not change that.
     */
    @Test
    void theChainBehindABeatGateStandsAsOne() {
        straight(0, 6);
        graph.addFeedPoint(0);
        graph.addGate(3, true);
        boolean[] open = new boolean[1];
        List<Integer> taken = new ArrayList<>();
        graph.addTaker(6, cargo -> open[0] && taken.add(cargo));
        graph.feed(0, 1);
        ticks(2 * TICKS_PER_CARGO);
        graph.feed(0, 2);
        ticks(2 * TICKS_PER_CARGO);
        graph.feed(0, 3);
        ticks(12 * TICKS_PER_BLOCK);
        // 1 is held by the taker, 2 is two blocks behind, 3 is at the gate
        assertEquals(List.of("4:120:2", "4:360:3", "6:120:1"), cargo());
        assertFalse(graph.holds(3));
        assertEquals(0, graph.chainPhase(3));
        // forces a rebuild
        graph.setBelt(20, BeltGraph.NOWHERE, BeltGraph.NOWHERE, SPEED);
        ticks(TICKS_PER_BLOCK);
        assertEquals(List.of("4:120:2", "4:360:3", "6:120:1"), cargo());
        // ready again
        open[0] = true;
        graph.wake(6);
        ticks(1);
        assertEquals(List.of(1), taken);
        // everything moved by one step
        assertEquals(List.of("4:" + (120 - SPEED) + ":2", "4:" + (360 - SPEED) + ":3"), cargo());
        assertEquals(SPEED, graph.chainPhase(3));
        ticks(TICKS_PER_CARGO - 1);
        assertEquals(0, graph.chainPhase(3));
        assertEquals(List.of("4:120:3", "5:120:2"), cargo());
    }

    @Test
    void aGateThatGoesLeavesItsCargoOnTheBelt() {
        straight(0, 3);
        graph.addFeedPoint(0);
        graph.addGate(1, true);
        graph.feed(0, 7);
        for (int tick = 0; tick < 2 * TICKS_PER_CARGO && !graph.holds(1); tick++) {
            ticks(1);
        }
        assertTrue(graph.holds(1));
        graph.removeGate(1);
        assertEquals(1, cargo().size());
        assertTrue(lost.isEmpty());
    }

    @Test
    void aGateWithoutABeatKeepsTheLineBeforeItGoing() {
        straight(0, 5);
        graph.addFeedPoint(0);
        graph.addGate(2, false);
        boolean[] ready = new boolean[1];
        List<Long> arrivals = new ArrayList<>();
        graph.addTaker(5, cargo -> ready[0] && arrivals.add(graph.tickCount()));
        graph.feed(0, 1);
        ready[0] = true;
        ticks(5 * TICKS_PER_BLOCK);
        assertEquals(1, arrivals.size());
    }

    @Test
    void aBackedUpBeltSleepsAndWakesWithRoom() {
        straight(0, 1);
        straight(10, 11);
        graph.setBelt(1, 10, 0, SPEED);
        graph.addFeedPoint(0);
        graph.addFeedPoint(10);
        boolean[] ready = new boolean[1];
        List<Integer> taken = new ArrayList<>();
        graph.addTaker(11, cargo -> ready[0] && taken.add(cargo));
        for (int cargo = 0; cargo < 200; cargo++) {
            if (!graph.feed(0, cargo)) {
                ticks(1);
            }
            ticks(TICKS_PER_CARGO);
        }
        assertEquals(0, graph.awakeLines());
        int standing = cargo().size();
        assertTrue(standing > 2);
        ready[0] = true;
        graph.wake(11);
        ticks(10 * standing * TICKS_PER_CARGO);
        assertEquals(standing, taken.size());
        assertEquals(0, graph.awakeLines());
    }

    /** Cargo already on the belt goes first, the feeder has to wait for a gap. */
    @Test
    void aFeederYieldsToTheBeltBehindIt() {
        straight(0, 3);
        graph.addFeedPoint(0);
        graph.addFeedPoint(2);
        boolean[] ready = new boolean[1];
        graph.addTaker(3, cargo -> {
            boolean take = ready[0];
            ready[0] = false;
            return take;
        });
        for (int tick = 0; tick < 200; tick++) {
            graph.feed(0, 1);
            graph.feed(2, 2);
            ticks(1);
        }
        assertEquals(0, graph.awakeLines());
        // two on the front line, the queue behind keeps its distance
        assertEquals(2, countOn(0, 1));
        assertEquals(2, countOn(2, 3));
        assertSpaced();
        // the gap goes to the queue, not to the feeder
        int[] fed = new int[1];
        graph.whenRoom(2, () -> fed[0]++);
        ready[0] = true;
        graph.wake(3);
        for (int tick = 0; tick < 3 * TICKS_PER_CARGO; tick++) {
            assertFalse(graph.feed(2, 2));
            ticks(1);
            assertSpaced();
        }
        assertEquals(1, countOn(0, 1));
        assertEquals(2, countOn(2, 3));
        assertEquals(0, fed[0]);
    }

    @Test
    void cargoPassingALineEndGoesOverInTheSameTick() {
        straight(0, 3);
        graph.addFeedPoint(0);
        // splits the belt at the center of belt 1
        graph.addTaker(1, cargo -> false);
        // both lines have moved before, otherwise a wrong flag would go unnoticed
        graph.feed(0, 1);
        ticks(5 * TICKS_PER_BLOCK);
        graph.addTaker(3, cargo -> true);
        ticks(2 * TICKS_PER_BLOCK);
        assertTrue(cargo().isEmpty());
        graph.feed(0, 7);
        // one tick before the taker gets it
        for (int tick = 1; tick < 3 * TICKS_PER_BLOCK; tick++) {
            ticks(1);
            int expected = BeltGraph.HALF_BLOCK + 3 * BLOCK - tick * SPEED;
            int[] seen = new int[1];
            graph.forEachCargo((pos, distance, cargo) -> seen[0] = (int) (3 - pos) * BLOCK + distance);
            assertEquals(expected, seen[0], "at tick " + tick);
        }
    }

    /** A taker added in the middle of a queue must not push cargo together. */
    @Test
    void aTakerPlacedOnQueuedCargoPushesNothingTogether() {
        straight(0, 3);
        graph.addFeedPoint(0);
        for (int cargo = 1; cargo <= 4; cargo++) {
            graph.feed(0, cargo);
            ticks(TICKS_PER_CARGO);
        }
        ticks(6 * TICKS_PER_BLOCK);
        // one per belt
        assertEquals(4, countOn(0, 3));
        assertSpaced();
        graph.addTaker(2, cargo -> false);
        assertEquals(2, graph.lineCount());
        assertSpaced();
        assertEquals(4, countOn(0, 3));
        ticks(TICKS_PER_BLOCK);
        assertSpaced();
    }

    @Test
    void cargoCloserThanTheSpacingFallsBackToIt() {
        BeltGraph graph = new BeltGraph((pos, distance, cargo) -> {
        });
        long[] cells = {0, 1, 2, 3, 4};
        long[] next = {1, 2, 3, 4, BeltGraph.NOWHERE};
        long[] from = {BeltGraph.NOWHERE, 0, 1, 2, 3};
        graph.load(new BeltGraph.Saved(cells, next, from, new int[] {0, 0}, new int[] {100, 110}, new int[] {1, 2},
                new long[0], new long[0], new long[0], new int[0], new long[0], new int[0], new long[0], new int[0], new long[0], new int[0], 0,
                new long[0]), position -> SPEED);
        for (int tick = 0; tick < 2 * TICKS_PER_BLOCK; tick++) {
            graph.tick();
        }
        // 1 went the full distance, 2 follows one spacing behind
        assertEquals(List.of("1:100:2", "2:100:1"), cargo(graph));
        for (int tick = 0; tick < 2 * TICKS_PER_BLOCK; tick++) {
            graph.tick();
        }
        assertEquals(List.of("3:120:2", "4:120:1"), cargo(graph));
    }

    @Test
    void cargoOnALoopGoesTheTicksWayOnceAtEverySeam() {
        for (long pos = 0; pos < 4; pos++) {
            graph.setBelt(pos, (pos + 1) % 4, (pos + 3) % 4, SPEED);
        }
        graph.addFeedPoint(0);
        graph.feed(0, 7);
        // one line feeding itself
        assertEquals(1, graph.lineCount());
        int last = place();
        for (int tick = 1; tick <= 3 * 4 * TICKS_PER_BLOCK; tick++) {
            ticks(1);
            int now = place();
            assertEquals(SPEED, (now - last + 4 * BLOCK) % (4 * BLOCK), "at tick " + tick);
            last = now;
        }
    }

    /** Belts from {@code first} to {@code last}, the one at {@code end} leads nowhere. */
    private void belts(long first, long last, long end, int speed) {
        for (long pos = first; pos <= last; pos++) {
            graph.setBelt(pos, pos == end ? BeltGraph.NOWHERE : pos + 1, pos - 1, speed);
        }
    }

    /** Position of all cargo in units, one block per belt position. */
    private List<Integer> places() {
        List<Integer> places = new ArrayList<>();
        graph.forEachCargo((pos, distance, cargo) -> places.add((int) pos * BLOCK + BLOCK - distance));
        places.sort(null);
        return places;
    }

    @Test
    void aChangeOfSpeedCutsTheLine() {
        belts(0, 2, 5, 20);
        belts(3, 5, 5, 60);
        assertEquals(2, graph.lineCount());
    }

    @Test
    void aBeltThatChangesSpeedGoesOnAtTheNewOne() {
        belts(0, 9, 9, 20);
        graph.addFeedPoint(0);
        graph.feed(0, 7);
        ticks(1);
        int before = places().getFirst();
        belts(0, 9, 9, 60);
        ticks(1);
        assertEquals(before + 60, places().getFirst());
    }

    @Test
    void cargoMovesAtTheSpeedOfItsLine() {
        belts(0, 39, 39, 20);
        belts(100, 139, 139, 60);
        graph.addFeedPoint(0);
        graph.addFeedPoint(100);
        graph.feed(0, 1);
        graph.feed(100, 2);
        List<Integer> before = places();
        ticks(30);
        List<Integer> after = places();
        assertEquals(30 * 20, after.get(0) - before.get(0));
        assertEquals(30 * 60, after.get(1) - before.get(1));
    }

    /**
     * Runs cargo over two belts with different speeds. Nothing may get lost or overtake, the spacing has to hold, and
     * the slower belt limits the throughput.
     */
    private void runsAtTheRateOfTheSlowerBelt(int first, int second) {
        belts(0, 7, 15, first);
        belts(8, 15, 15, second);
        graph.addFeedPoint(0);
        List<Integer> taken = new ArrayList<>();
        graph.addTaker(15, taken::add);
        int fed = 0;
        int warmUp = 400;
        int window = 1200;
        int takenBefore = 0;
        for (int tick = 0; tick < warmUp + window; tick++) {
            if (tick == warmUp) {
                takenBefore = taken.size();
            }
            if (graph.feed(0, fed)) {
                fed++;
            }
            graph.tick();
            List<Integer> places = places();
            for (int i = 1; i < places.size(); i++) {
                assertTrue(places.get(i) - places.get(i - 1) >= TransportLine.ITEM_SPACING, "spacing at tick " + tick + ": " + places);
            }
        }
        assertEquals(fed, taken.size() + places().size());
        for (int i = 0; i < taken.size(); i++) {
            assertEquals(i, taken.get(i));
        }
        int ticksPerCargo = TransportLine.ITEM_SPACING / Math.min(first, second);
        assertEquals(window / ticksPerCargo, taken.size() - takenBefore, 1);
    }

    @Test
    void aFastBeltBacksUpAtASlowOne() {
        runsAtTheRateOfTheSlowerBelt(120, 20);
    }

    @Test
    void aSlowBeltFeedsAFastOneAtItsOwnRate() {
        runsAtTheRateOfTheSlowerBelt(20, 120);
    }

    @Test
    void neighboringTiersHandOverAtTheRateOfTheSlowerOne() {
        runsAtTheRateOfTheSlowerBelt(60, 30);
    }

    @Test
    void aRingOfTwoSpeedsKeepsGoing() {
        for (long pos = 0; pos < 8; pos++) {
            graph.setBelt(pos, (pos + 1) % 8, (pos + 7) % 8, pos < 4 ? 20 : 60);
        }
        graph.addFeedPoint(0);
        for (int cargo = 0; cargo < 4; cargo++) {
            assertTrue(graph.feed(0, cargo), "cargo " + cargo);
            ticks(2 * TICKS_PER_BLOCK);
        }
        Map<Integer, Integer> rounds = new HashMap<>();
        int[] lastCell = new int[4];
        for (int tick = 0; tick < 2000; tick++) {
            ticks(1);
            graph.forEachCargo((pos, distance, cargo) -> {
                if (pos == 0 && lastCell[cargo] != 0) {
                    rounds.merge(cargo, 1, Integer::sum);
                }
                lastCell[cargo] = (int) pos;
            });
        }
        assertEquals(4, places().size());
        // 4 blocks at speed 20 and 4 at 60 take 96 + 32 ticks, plus some waiting
        rounds.values().forEach(count -> assertTrue(count >= 10, "rounds " + rounds));
    }

    @Test
    void aJunctionHandsOverBetweenSpeeds() {
        belts(0, 3, -1, 120);
        graph.addJunction(4);
        graph.setBelt(5, 6, 4, 20);
        belts(6, 9, 9, 20);
        graph.addFeedPoint(0);
        List<Integer> taken = new ArrayList<>();
        graph.addTaker(9, taken::add);
        int fed = 0;
        for (int tick = 0; tick < 1200; tick++) {
            if (graph.feed(0, fed)) {
                fed++;
            }
            ticks(1);
        }
        assertEquals(fed, taken.size() + places().size() + graph.buffered(4));
        assertEquals(1200 / 12, taken.size(), 10);
    }

    /** Position on the loop 0..3 in units. */
    private int place() {
        int[] found = new int[1];
        graph.forEachCargo((pos, distance, cargo) -> found[0] = (int) pos * BLOCK + BLOCK - distance);
        return found[0];
    }

    /** Checks the spacing across all lines. */
    private void assertSpaced() {
        List<Integer> places = new ArrayList<>();
        graph.forEachCargo((pos, distance, cargo) -> places.add((int) (3 - pos) * BLOCK + distance));
        places.sort(null);
        for (int i = 1; i < places.size(); i++) {
            assertTrue(places.get(i) - places.get(i - 1) >= TransportLine.ITEM_SPACING, "spacing at " + places);
        }
    }

    private int countOn(long first, long last) {
        int[] count = new int[1];
        graph.forEachCargo((pos, distance, cargo) -> {
            if (pos >= first && pos <= last) {
                count[0]++;
            }
        });
        return count[0];
    }

    @Test
    void aFeederWaitingForRoomHearsOfIt() {
        straight(0, 1);
        graph.addFeedPoint(0);
        graph.feed(0, 1);
        int[] called = new int[1];
        graph.whenRoom(0, () -> called[0]++);
        ticks(TICKS_PER_CARGO - 1);
        assertEquals(0, called[0]);
        ticks(1);
        assertEquals(1, called[0]);
        ticks(10);
        assertEquals(1, called[0]);
    }

    /**
     * A feeder that waits again from within its callback, like a port on a full belt, may only feed once per spacing.
     */
    @Test
    void aFeederThatWaitsAgainFeedsOncePerSpacing() {
        straight(0, 9);
        graph.addFeedPoint(0);
        assertTrue(graph.feed(0, 1));
        int[] fed = new int[1];
        int[] asked = new int[1];
        Runnable[] feeder = new Runnable[1];
        feeder[0] = () -> {
            asked[0]++;
            if (graph.feed(0, 2)) {
                fed[0]++;
            }
            graph.whenRoom(0, feeder[0]);
        };
        graph.whenRoom(0, feeder[0]);
        int spacings = 4;
        ticks(spacings * TICKS_PER_CARGO);
        assertEquals(spacings, fed[0]);
        assertEquals(fed[0], asked[0], "asked only when there was room");
        assertSpaced();
    }

    @Test
    void aFeederWaitingForRoomHearsOfAChangeToTheBelts() {
        straight(0, 1);
        graph.addFeedPoint(0);
        graph.feed(0, 1);
        int[] called = new int[1];
        graph.whenRoom(0, () -> called[0]++);
        graph.removeBelt(0);
        graph.lineCount();
        assertEquals(1, called[0]);
    }

    /** Like two ports at one chest. */
    @Test
    void askingForRoomLetsWaitingFeedersGoFirst() {
        graph.setBelt(0, BeltGraph.NOWHERE, BeltGraph.NOWHERE, SPEED);
        graph.addFeedPoint(0);
        while (graph.feed(0, 1)) {
            ticks(TICKS_PER_CARGO);
        }
        assertFalse(graph.hasRoom(0));
        List<Integer> order = new ArrayList<>();
        graph.whenRoom(0, () -> order.add(0));
        while (graph.take(0) != BeltGraph.NO_CARGO) {
            assertEquals(List.of(), order);
        }
        graph.setBelt(10, BeltGraph.NOWHERE, BeltGraph.NOWHERE, SPEED);
        graph.addFeedPoint(10);
        assertTrue(graph.hasRoom(10));
        order.add(10);
        assertTrue(graph.feed(10, 1));
        assertEquals(List.of(0, 10), order);
        assertFalse(graph.hasRoom(20), "no belt");
    }

    @Test
    void aLoopGoesRoundForever() {
        for (long pos = 0; pos < 4; pos++) {
            graph.setBelt(pos, (pos + 1) % 4, (pos + 3) % 4, SPEED);
        }
        assertEquals(1, graph.lineCount());
        graph.addFeedPoint(0);
        graph.feed(0, 7);
        for (int round = 0; round < 3; round++) {
            ticks(4 * TICKS_PER_BLOCK);
            assertEquals(1, cargo().size());
            assertEquals(1, graph.awakeLines());
        }
    }

    @Test
    void aFullLoopRefusesTheLastGapAndKeepsMoving() {
        for (long pos = 0; pos < 4; pos++) {
            graph.setBelt(pos, (pos + 1) % 4, (pos + 3) % 4, SPEED);
        }
        graph.addFeedPoint(0);
        int fed = 0;
        for (int tick = 0; tick < 1_000; tick++) {
            if (graph.feed(0, fed)) {
                fed++;
            }
            graph.tick();
        }
        // four would leave no gap and block the loop
        assertEquals(3, fed);
        assertEquals(1, graph.awakeLines());
    }

    private static final long JUNCTION = 100;

    /** Input belt 0, junction, output belts 10, 11 and so on. */
    private void junction(int outputs) {
        graph.addJunction(JUNCTION);
        graph.setBelt(0, JUNCTION, BeltGraph.NOWHERE, SPEED);
        graph.addFeedPoint(0);
        for (long output = 10; output < 10 + outputs; output++) {
            graph.setBelt(output, BeltGraph.NOWHERE, JUNCTION, SPEED);
        }
    }

    /** Feeds one cargo and waits until it has passed the center of the junction. */
    private void feedOneAndPass(long input, int cargo) {
        assertTrue(graph.feed(input, cargo));
        ticks((BLOCK + BeltGraph.HALF_BLOCK) / SPEED + 1);
    }

    @Test
    void cargoCrossesTheJunctionBlock() {
        junction(1);
        assertTrue(graph.feed(0, 7));
        // one block from the center of the input belt to the center of the junction
        int toMiddle = BLOCK;
        ticks((toMiddle - BeltGraph.HALF_BLOCK / 2) / SPEED);
        assertEquals(List.of("0:-60:7"), cargo());
        // on the output side, but not on the output belt yet
        ticks(TICKS_PER_BLOCK / 2);
        int travelled = (toMiddle - BeltGraph.HALF_BLOCK / 2) + BLOCK / 2;
        int outputLength = BLOCK + BeltGraph.HALF_BLOCK;
        assertEquals(List.of("10:" + (outputLength - (travelled - toMiddle)) + ":7"), cargo());
        ticks(TICKS_PER_BLOCK / 4);
        assertEquals(List.of("10:" + (outputLength - (travelled - toMiddle) - BLOCK / 4) + ":7"), cargo());
    }

    @Test
    void aJunctionSharesEvenly() {
        junction(2);
        feedOneAndPass(0, 1);
        feedOneAndPass(0, 2);
        ticks(2);
        List<String> seen = cargo();
        assertEquals(2, seen.size());
        assertTrue(seen.get(0).startsWith("10:"));
        assertTrue(seen.get(1).startsWith("11:"));
    }

    @Test
    void aRebuildKeepsTheJunctionsTurns() {
        junction(3);
        feedOneAndPass(0, 1);
        graph.setBelt(500, BeltGraph.NOWHERE, BeltGraph.NOWHERE, SPEED);
        feedOneAndPass(0, 2);
        graph.removeBelt(500);
        feedOneAndPass(0, 3);
        ticks(2);
        assertEquals(1, countOn(10, 10));
        assertEquals(1, countOn(11, 11));
        assertEquals(1, countOn(12, 12));
    }

    /** A belt and a ramp falling away below it leave at the same side. */
    @Test
    void outputsAtTheSameSideTakeTurnsToo() {
        for (int outputs = 2; outputs <= 3; outputs++) {
            BeltGraph graph = new BeltGraph((pos, distance, cargo) -> {
            });
            graph.setSideKey((junction, cell) -> cell == 11 ? 10 : cell);
            graph.addJunction(JUNCTION);
            graph.setBelt(0, JUNCTION, BeltGraph.NOWHERE, SPEED);
            graph.addFeedPoint(0);
            int[] taken = new int[outputs];
            for (int output = 0; output < outputs; output++) {
                int index = output;
                graph.setBelt(10 + output, BeltGraph.NOWHERE, JUNCTION, SPEED);
                graph.addTaker(10 + output, cargo -> ++taken[index] > 0);
            }
            for (int tick = 0; tick < 300 * TICKS_PER_CARGO; tick++) {
                graph.feed(0, 1);
                graph.tick();
                if (tick % 1000 == 0) {
                    // a rebuild keeps the turns
                    graph.setBelt(500, BeltGraph.NOWHERE, BeltGraph.NOWHERE, SPEED);
                }
            }
            for (int output = 0; output < outputs; output++) {
                assertTrue(Math.abs(taken[output] - 300 / outputs) <= 3, "each gets its share: " + Arrays.toString(taken));
            }
        }
    }

    @Test
    void aJunctionSkipsABlockedOutput() {
        junction(2);
        int[] taken = new int[1];
        graph.addTaker(10, cargo -> ++taken[0] > 0);
        for (int cargo = 0; cargo < 10; cargo++) {
            feedOneAndPass(0, cargo);
            ticks(TICKS_PER_BLOCK);
        }
        ticks(2 * TICKS_PER_BLOCK);
        // output 11 is a dead end and holds two, the rest used output 10
        assertEquals(2, cargo().size());
        assertTrue(cargo().stream().allMatch(entry -> entry.startsWith("11:")));
        assertEquals(8, taken[0]);
    }

    @Test
    void aFilterSendsItsCargoThroughItsOutputOnly() {
        junction(2);
        graph.setFilter(JUNCTION, 11, 5);
        feedOneAndPass(0, 5);
        feedOneAndPass(0, 6);
        feedOneAndPass(0, 5);
        feedOneAndPass(0, 6);
        ticks(5);
        for (String entry : cargo()) {
            assertEquals(entry.endsWith(":5") ? "11" : "10", entry.split(":")[0]);
        }
        assertEquals(4, cargo().size());
    }

    @Test
    void cargoNoFilterNamesWaits() {
        junction(2);
        graph.setFilter(JUNCTION, 10, 5);
        graph.setFilter(JUNCTION, 11, 6);
        assertTrue(graph.feed(0, 7));
        ticks(5 * TICKS_PER_BLOCK);
        assertEquals(0, countOn(10, 10));
        assertEquals(0, countOn(11, 11));
        assertArrayEquals(new int[] {7}, graph.save().bufferCargo());
    }

    @Test
    void aFilterLooksAtTheKindOnly() {
        junction(2);
        graph.setKindMask(0xFF);
        graph.setFilter(JUNCTION, 11, 5);
        feedOneAndPass(0, 5 | 0x300);
        feedOneAndPass(0, 6 | 0x300);
        feedOneAndPass(0, 5);
        feedOneAndPass(0, 6 | 0x100);
        ticks(5);
        for (String entry : cargo()) {
            int cargo = Integer.parseInt(entry.substring(entry.lastIndexOf(':') + 1));
            assertEquals((cargo & 0xFF) == 5 ? "11" : "10", entry.split(":")[0]);
        }
        assertEquals(4, cargo().size());
    }

    @Test
    void aMatcherDecidesWhatAFilterLetsThrough() {
        junction(2);
        graph.setCargoMatcher((filter, cargo) -> filter == 100 && cargo % 2 == 0);
        graph.setFilter(JUNCTION, 11, 100);
        feedOneAndPass(0, 4);
        feedOneAndPass(0, 5);
        feedOneAndPass(0, 6);
        feedOneAndPass(0, 7);
        ticks(5);
        for (String entry : cargo()) {
            int cargo = Integer.parseInt(entry.substring(entry.lastIndexOf(':') + 1));
            assertEquals(cargo % 2 == 0 ? "11" : "10", entry.split(":")[0]);
        }
        assertEquals(4, cargo().size());
    }

    /** Cargo that matches a filter must not affect the turn order of the other outputs. */
    @Test
    void theOutputsWithoutAFilterTakeTurnsWhateverPassesBetween() {
        junction(3);
        graph.setFilter(JUNCTION, 11, 5);
        for (int round = 0; round < 2; round++) {
            feedOneAndPass(0, 5);
            feedOneAndPass(0, 6);
        }
        ticks(5);
        assertEquals(1, countOn(10, 10));
        assertEquals(2, countOn(11, 11));
        assertEquals(1, countOn(12, 12));
    }

    @Test
    void matchingOutputsShareInTurn() {
        junction(3);
        graph.setFilter(JUNCTION, 10, 5);
        graph.setFilter(JUNCTION, 11, 5);
        for (int round = 0; round < 4; round++) {
            feedOneAndPass(0, 5);
        }
        ticks(5);
        assertEquals(2, countOn(10, 10));
        assertEquals(2, countOn(11, 11));
        assertEquals(0, countOn(12, 12));
    }

    @Test
    void theRestTakesTurnsBesideAFilteredOutput() {
        junction(3);
        graph.setFilter(JUNCTION, 10, 5);
        int[] order = {6, 5, 6, 5, 6, 6};
        for (int cargo : order) {
            feedOneAndPass(0, cargo);
        }
        ticks(5);
        assertEquals(2, countOn(10, 10));
        assertEquals(2, countOn(11, 11));
        assertEquals(2, countOn(12, 12));
    }

    /** Feeds until the input stops. */
    private void fillUp(int cargo) {
        for (int tick = 0; tick < 100 * TICKS_PER_CARGO; tick++) {
            graph.feed(0, cargo);
            ticks(1);
        }
    }

    @Test
    void aFullJunctionBuffersNineBeforeTheInputStops() {
        junction(1);
        fillUp(5);
        // two on the output, the input is queued up to the center of the junction
        assertEquals(BeltGraph.JUNCTION_BUFFER, graph.buffered(JUNCTION));
        assertEquals(2, countOn(10, 10));
        assertEquals(2, countOn(0, 0));
        assertEquals(0, graph.awakeLines());
    }

    @Test
    void aJunctionWithoutOutputsFillsItsBufferToo() {
        graph.addJunction(JUNCTION);
        graph.setBelt(0, JUNCTION, BeltGraph.NOWHERE, SPEED);
        graph.addFeedPoint(0);
        fillUp(5);
        assertEquals(BeltGraph.JUNCTION_BUFFER, graph.buffered(JUNCTION));
    }

    @Test
    void theBufferEmptiesOldestFirstOnceAnOutputHasRoom() {
        junction(1);
        boolean[] open = new boolean[1];
        List<Integer> passed = new ArrayList<>();
        graph.addTaker(10, cargo -> open[0] && passed.add(cargo));
        for (int cargo = 0; cargo < 11; cargo++) {
            feedOneAndPass(0, cargo);
            ticks(TICKS_PER_CARGO);
        }
        assertEquals(10, graph.buffered(JUNCTION) + 1);
        open[0] = true;
        graph.wake(10);
        ticks(30 * TICKS_PER_CARGO);
        assertEquals(0, graph.buffered(JUNCTION));
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10), passed);
    }

    @Test
    void aFullBeltGoesThroughAJunctionAtItsFullRate() {
        junction(1);
        int[] passed = new int[1];
        graph.addTaker(10, cargo -> ++passed[0] > 0);
        for (int tick = 0; tick < 300 * TICKS_PER_CARGO; tick++) {
            graph.feed(0, 1);
            ticks(1);
        }
        assertTrue(passed[0] >= 295, "passed " + passed[0]);
        assertEquals(0, graph.buffered(JUNCTION));
    }

    @Test
    void aRemovedJunctionLosesItsBuffer() {
        junction(1);
        fillUp(5);
        assertTrue(lost.isEmpty());
        graph.removeJunction(JUNCTION);
        assertEquals(BeltGraph.JUNCTION_BUFFER, lost.size());
    }

    @Test
    void aJunctionBuiltOntoABeltTakesItsCargoIn() {
        straight(0, 2);
        graph.putAt(1, BeltGraph.HALF_BLOCK, 7);
        graph.addJunction(1);
        graph.removeBelt(1);
        graph.setBelt(0, 1, BeltGraph.NOWHERE, SPEED);
        graph.setBelt(2, BeltGraph.NOWHERE, 1, SPEED);
        graph.lineCount();
        assertTrue(lost.isEmpty());
        assertEquals(1, graph.buffered(1));
        ticks(1);
        assertEquals(0, graph.buffered(1));
        assertEquals(1, countOn(2, 2));
    }

    @Test
    void aBlockedFilteredOutputHoldsTheInputUp() {
        junction(2);
        graph.setFilter(JUNCTION, 11, 5);
        fillUp(5);
        assertEquals(BeltGraph.JUNCTION_BUFFER, graph.buffered(JUNCTION));
        assertTrue(cargo().stream().noneMatch(entry -> entry.startsWith("10:")));
        assertTrue(cargo().stream().anyMatch(entry -> entry.startsWith("0:")));
        graph.clearFilter(JUNCTION, 11);
        ticks(2 * TICKS_PER_BLOCK);
        assertTrue(cargo().stream().anyMatch(entry -> entry.startsWith("10:")));
    }

    @Test
    void aLoadedGraphIsTheSame() {
        straight(0, 5);
        graph.addFeedPoint(0);
        graph.addJunction(JUNCTION);
        graph.setFilter(JUNCTION, 11, 5);
        graph.setBelt(5, JUNCTION, 4, SPEED);
        graph.setBelt(10, BeltGraph.NOWHERE, JUNCTION, SPEED);
        graph.setBelt(11, BeltGraph.NOWHERE, JUNCTION, SPEED);
        for (int cargo = 0; cargo < 12; cargo++) {
            graph.feed(0, cargo % 6);
            ticks(TICKS_PER_CARGO + 3);
        }
        ticks(200);
        // the unfiltered output is full, the rest is in the buffer
        assertTrue(graph.buffered(JUNCTION) > 0);
        assertTrue(cargo().stream().anyMatch(entry -> entry.startsWith("1") && Integer.parseInt(entry.split(":")[1]) > BLOCK));
        BeltGraph loaded = new BeltGraph((pos, distance, cargo) -> {
        });
        loaded.load(graph.save(), position -> SPEED);
        assertEquals(cargo(), cargo(loaded));
        assertEquals(graph.belts(), loaded.belts());
        assertEquals(graph.buffered(JUNCTION), loaded.buffered(JUNCTION));
        for (int tick = 0; tick < 100; tick++) {
            graph.tick();
            loaded.tick();
        }
        assertEquals(cargo(), cargo(loaded));
    }

    @Test
    void aRemovedJunctionLeavesCargoOnItsOutputHalfOnTheOutput() {
        junction(1);
        graph.feed(0, 1);
        ticks(TICKS_PER_CARGO + 2);
        // one block to the center of the junction, then 40 into the output half
        assertEquals(List.of("10:320:1"), cargo());
        graph.removeJunction(JUNCTION);
        assertEquals(List.of("10:" + BLOCK + ":1"), cargo());
        assertTrue(lost.isEmpty());
    }

    @Test
    void aRemovedJunctionLeavesCargoOnItsInputHalfOnTheInput() {
        junction(1);
        graph.feed(0, 1);
        ticks(8);
        // 40 into the input half
        assertEquals(List.of("0:-40:1"), cargo());
        graph.removeJunction(JUNCTION);
        // the input belt is a dead end now, so the cargo stops at its center
        assertEquals(List.of("0:" + BeltGraph.END_MARGIN + ":1"), cargo());
        assertTrue(lost.isEmpty());
    }

    @Test
    void aLineEndsWhereItLeavesARegion() {
        BeltGraph graph = new BeltGraph((pos, distance, cargo) -> {
        }, pos -> pos / 8);
        straight(graph, 0, 23);
        assertEquals(3, graph.lineCount());
        graph.addFeedPoint(0);
        graph.feed(0, 7);
        for (int tick = 0; tick < 24 * TICKS_PER_BLOCK; tick++) {
            graph.tick();
        }
        assertEquals(List.of("23:120:7"), cargo(graph));
    }

    /** A loop across two regions consists of two lines, but still needs a gap. */
    @Test
    void aRingOfTwoLinesKeepsItsGap() {
        BeltGraph graph = new BeltGraph((pos, distance, cargo) -> {
        }, pos -> pos / 2);
        for (long pos = 0; pos < 4; pos++) {
            graph.setBelt(pos, (pos + 1) % 4, (pos + 3) % 4, SPEED);
        }
        graph.addFeedPoint(0);
        assertEquals(2, graph.lineCount());
        int fed = 0;
        for (int tick = 0; tick < 1_000; tick++) {
            if (graph.feed(0, fed)) {
                fed++;
            }
            graph.tick();
        }
        assertEquals(3, fed);
        assertTrue(graph.awakeLines() > 0);
    }

    @Test
    void aSegmentKeepsItsIdAcrossAChangeThatDoesNotTouchIt() {
        straight(0, 3);
        straight(10, 13);
        int[] ids = new int[2];
        graph.forEachSegment((segment, cells) -> ids[cells[0] == 0 ? 0 : 1] = segment);
        graph.takeTick();
        graph.setBelt(13, 14, 12, SPEED);
        graph.setBelt(14, BeltGraph.NOWHERE, 13, SPEED);
        BeltTick tick = graph.takeTick();
        assertEquals(1, tick.changed().length);
        assertEquals(ids[1], tick.changed()[0]);
        assertEquals(0, tick.gone().length);
        assertEquals(1, graph.version(ids[1]));
        assertEquals(0, graph.version(ids[0]));
    }

    @Test
    void aSegmentThatEndsIsGone() {
        straight(0, 7);
        graph.addFeedPoint(0);
        int[] ids = new int[1];
        graph.forEachSegment((segment, cells) -> ids[0] = segment);
        graph.takeTick();
        // a taker at the end does not split the line, a feed point does
        graph.addFeedPoint(4);
        BeltTick tick = graph.takeTick();
        assertEquals(ids[0], tick.changed()[0]);
        assertTrue(tick.reshaped());
        assertEquals(0, tick.gone().length);
        graph.removeBelt(0);
        tick = graph.takeTick();
        assertEquals(ids[0], tick.gone()[0]);
    }

    private static final long MERGING = 200;

    /**
     * Junction with up to three input belts at the given speeds (0 for none). A taker at the end counts the cargo by
     * kind.
     */
    private void merging(Map<Integer, Integer> taken, int... speeds) {
        graph.addJunction(MERGING);
        for (int input = 0; input < speeds.length; input++) {
            if (speeds[input] > 0) {
                graph.setBelt(input, MERGING, BeltGraph.NOWHERE, speeds[input]);
                graph.addFeedPoint(input);
            }
        }
        graph.setBelt(20, 21, MERGING, SPEED);
        graph.setBelt(21, BeltGraph.NOWHERE, 20, SPEED);
        graph.addTaker(21, cargo -> {
            taken.merge(cargo, 1, Integer::sum);
            return true;
        });
    }

    /** Feeds each input with its own kind as fast as possible. */
    private void feedAll(int ticks, int inputs) {
        for (int tick = 0; tick < ticks; tick++) {
            for (int input = 0; input < inputs; input++) {
                graph.feed(input, input);
            }
            graph.tick();
        }
    }

    @Test
    void aMergingJunctionTakesFromItsInputsByTurns() {
        Map<Integer, Integer> taken = new HashMap<>();
        merging(taken, SPEED, SPEED, SPEED);
        feedAll(300 * TICKS_PER_CARGO, 3);
        int total = taken.values().stream().mapToInt(Integer::intValue).sum();
        for (int input = 0; input < 3; input++) {
            assertTrue(Math.abs(taken.getOrDefault(input, 0) * 3 - total) <= 3, "input " + input + " got its third: " + taken);
        }
        // the output runs at full capacity
        assertTrue(total >= 290, "the output ran full: " + total);
    }

    @Test
    void aSlowInputGetsAsManyTurnsAsAFastOne() {
        Map<Integer, Integer> taken = new HashMap<>();
        merging(taken, SPEED, SPEED / 2);
        feedAll(300 * TICKS_PER_CARGO, 2);
        int fast = taken.getOrDefault(0, 0);
        int slow = taken.getOrDefault(1, 0);
        assertTrue(slow > 100, "the slow belt delivered at its full rate: " + taken);
        assertTrue(Math.abs(fast - slow) <= 2, "both had their turns: " + taken);
    }

    /** One slow belt is enough to slow the whole line down to it, however fast the ones around it are. */
    @Test
    void aLineCarriesWhatItsSlowestBeltCarries() {
        int[] speeds = {15, 30, 60, 120};
        for (int slow : speeds) {
            for (int fast : speeds) {
                for (int length = 1; length <= 3 && slow < fast; length++) {
                    for (int second = 0; second <= 1; second++) {
                        BeltGraph line = new BeltGraph((pos, distance, cargo) -> {
                        });
                        for (int at = 0; at < 14; at++) {
                            boolean isSlow = at >= 4 && at < 4 + length || second > 0 && at == 9;
                            line.setBelt(at, at + 1, at - 1, isSlow ? slow : fast);
                        }
                        line.addFeedPoint(0);
                        List<Integer> arrived = new ArrayList<>();
                        line.addEdgeTaker(13, arrived::add);
                        int fed = 0;
                        for (int tick = 0; tick < 1000; tick++) {
                            fed += line.feed(0, fed) ? 1 : 0;
                            line.tick();
                        }
                        int before = arrived.size();
                        for (int tick = 0; tick < 4800; tick++) {
                            fed += line.feed(0, fed) ? 1 : 0;
                            line.tick();
                        }
                        String what = length + " of " + slow + " between " + fast + (second > 0 ? ", and one more" : "");
                        int carries = 4800 * slow / TransportLine.ITEM_SPACING;
                        assertTrue(Math.abs(arrived.size() - before - carries) <= 1, what + ": " + (arrived.size() - before) + " instead of " + carries);
                        assertEquals(IntStream.range(0, arrived.size()).boxed().toList(), arrived, what + ", in order");
                    }
                }
            }
        }
    }

    @Test
    void anInputWithNothingOnItIsPassedOver() {
        Map<Integer, Integer> taken = new HashMap<>();
        merging(taken, SPEED, SPEED, SPEED);
        for (int tick = 0; tick < 300 * TICKS_PER_CARGO; tick++) {
            graph.feed(1, 1);
            graph.tick();
        }
        assertEquals(Map.of(1, taken.get(1)), taken);
        assertTrue(taken.get(1) >= 290, "the one input kept the output full: " + taken);
    }

    @Test
    void aMergingJunctionHoldsTwoFromAnInputWhileItsOutputIsFull() {
        graph.addJunction(MERGING);
        graph.setBelt(0, MERGING, BeltGraph.NOWHERE, SPEED);
        graph.addFeedPoint(0);
        graph.setBelt(1, MERGING, BeltGraph.NOWHERE, SPEED);
        graph.addFeedPoint(1);
        graph.setBelt(20, BeltGraph.NOWHERE, MERGING, SPEED);
        fillUp(5);
        assertEquals(2, graph.buffered(MERGING));
        assertEquals(0, graph.awakeLines());
        // the buffer is saved
        BeltGraph loaded = new BeltGraph((pos, distance, cargo) -> {
        });
        loaded.load(graph.save(), position -> SPEED);
        assertEquals(2, loaded.buffered(MERGING));
    }

    private static final long SECOND = 101;

    /** A junction feeding another one directly. The second one has outputs 30 and 31 with takers. */
    private void twoJunctions(Map<Integer, Integer> taken) {
        graph.addJunction(JUNCTION);
        graph.setBelt(0, JUNCTION, BeltGraph.NOWHERE, SPEED);
        graph.addFeedPoint(0);
        graph.addJunction(SECOND);
        graph.setLinks(JUNCTION, SECOND);
        for (long output = 30; output <= 31; output++) {
            long belt = output;
            graph.setBelt(belt, BeltGraph.NOWHERE, SECOND, SPEED);
            graph.addTaker(belt, cargo -> {
                taken.merge((int) belt, 1, Integer::sum);
                return true;
            });
        }
    }

    @Test
    void aJunctionHandsStraightIntoTheJunctionBesideIt() {
        Map<Integer, Integer> taken = new HashMap<>();
        twoJunctions(taken);
        for (int tick = 0; tick < 200 * TICKS_PER_CARGO; tick++) {
            graph.feed(0, 1);
            graph.tick();
        }
        int total = taken.values().stream().mapToInt(Integer::intValue).sum();
        assertTrue(total >= 190, "a full belt went through both at its full rate: " + taken);
        assertTrue(Math.abs(taken.getOrDefault(30, 0) - taken.getOrDefault(31, 0)) <= 1, "the second shared evenly: " + taken);
    }

    @Test
    void aFullJunctionBesideItFillsTheFirstOnesBufferToo() {
        graph.addJunction(JUNCTION);
        graph.setBelt(0, JUNCTION, BeltGraph.NOWHERE, SPEED);
        graph.addFeedPoint(0);
        graph.addJunction(SECOND);
        graph.setLinks(JUNCTION, SECOND);
        fillUp(5);
        assertEquals(BeltGraph.JUNCTION_BUFFER, graph.buffered(SECOND));
        assertEquals(BeltGraph.JUNCTION_BUFFER, graph.buffered(JUNCTION));
        assertEquals(0, graph.awakeLines());
    }

    @Test
    void aFilterNamesTheJunctionBesideIt() {
        Map<Integer, Integer> taken = new HashMap<>();
        twoJunctions(taken);
        graph.setBelt(10, BeltGraph.NOWHERE, JUNCTION, SPEED);
        List<Integer> onBelt = new ArrayList<>();
        graph.addTaker(10, onBelt::add);
        graph.setFilter(JUNCTION, SECOND, 5);
        for (int cargo = 0; cargo < 8; cargo++) {
            feedOneAndPass(0, cargo % 2 == 0 ? 5 : 6);
            ticks(TICKS_PER_CARGO);
        }
        ticks(4 * TICKS_PER_BLOCK);
        // all 5s went through the second junction, all 6s to belt 10
        assertEquals(4, taken.values().stream().mapToInt(Integer::intValue).sum());
        assertEquals(List.of(6, 6, 6, 6), onBelt);
    }

    @Test
    void aJunctionBesideAMergingOneTakesItsTurnsThere() {
        Map<Integer, Integer> taken = new HashMap<>();
        // inputs: belt 1 and junction 100
        merging(taken, 0, SPEED);
        graph.addJunction(JUNCTION);
        graph.setBelt(0, JUNCTION, BeltGraph.NOWHERE, SPEED);
        graph.addFeedPoint(0);
        graph.setLinks(JUNCTION, MERGING);
        feedAll(300 * TICKS_PER_CARGO, 2);
        int fromJunction = taken.getOrDefault(0, 0);
        int fromBelt = taken.getOrDefault(1, 0);
        assertTrue(fromJunction + fromBelt >= 280, "the output ran full: " + taken);
        assertTrue(Math.abs(fromJunction - fromBelt) <= 3, "both had their turns: " + taken);
    }

    @Test
    void aTakerAtAJunctionsSideTakesItsShare() {
        junction(1);
        graph.addTaker(10, cargo -> true);
        List<Integer> beside = new ArrayList<>();
        graph.addJunctionTaker(JUNCTION, 50, cargo -> beside.add(cargo));
        for (int cargo = 0; cargo < 6; cargo++) {
            feedOneAndPass(0, cargo);
            ticks(TICKS_PER_CARGO);
        }
        ticks(4 * TICKS_PER_BLOCK);
        assertEquals(List.of(1, 3, 5), beside);
    }

    @Test
    void aTakerThatWillNotTakeLeavesTheCargoToTheOtherOutputs() {
        junction(1);
        List<Integer> onBelt = new ArrayList<>();
        graph.addTaker(10, onBelt::add);
        graph.addJunctionTaker(JUNCTION, 50, new BeltGraph.Taker() {
            @Override
            public boolean take(int cargo) {
                return true;
            }

            @Override
            public boolean ready(int cargo) {
                return false;
            }
        });
        for (int cargo = 0; cargo < 4; cargo++) {
            feedOneAndPass(0, cargo);
            ticks(TICKS_PER_CARGO);
        }
        ticks(4 * TICKS_PER_BLOCK);
        assertEquals(0, graph.buffered(JUNCTION));
        assertEquals(List.of(0, 1, 2, 3), onBelt);
    }

    @Test
    void aFeederAtTheSideOfAMergingJunctionTakesItsTurns() {
        Map<Integer, Integer> taken = new HashMap<>();
        merging(taken, SPEED);
        graph.addJunctionFeeder(MERGING, 50);
        Runnable[] pump = new Runnable[1];
        pump[0] = () -> {
            while (graph.feedJunction(MERGING, 50, 9)) {
                // try the next one
            }
            graph.whenJunctionRoom(MERGING, 50, pump[0]);
        };
        pump[0].run();
        feedAll(300 * TICKS_PER_CARGO, 1);
        int fed = taken.getOrDefault(9, 0);
        int fromBelt = taken.getOrDefault(0, 0);
        assertTrue(fed + fromBelt >= 280, "the output ran full: " + taken);
        assertTrue(Math.abs(fed - fromBelt) <= 3, "both had their turns: " + taken);
    }

    @Test
    void aFeederAloneFillsAnOutput() {
        graph.addJunction(JUNCTION);
        graph.addJunctionFeeder(JUNCTION, 50);
        graph.setBelt(10, BeltGraph.NOWHERE, JUNCTION, SPEED);
        int fed = 0;
        for (int tick = 0; tick < 100 * TICKS_PER_CARGO; tick++) {
            if (graph.feedJunction(JUNCTION, 50, 3)) {
                fed++;
            }
            graph.tick();
        }
        // output belt, output half of the junction, and the buffer
        assertEquals(2 + BeltGraph.JUNCTION_BUFFER, fed);
        assertFalse(graph.feedJunction(JUNCTION, 51, 3), "no feeder at that side");
    }

    @Test
    void aRemovedJunctionCallsItsWaitingFeedersBack() {
        graph.addJunction(JUNCTION);
        graph.addJunctionFeeder(JUNCTION, 50);
        while (graph.feedJunction(JUNCTION, 50, 3)) {
            graph.tick();
        }
        boolean[] called = new boolean[1];
        graph.whenJunctionRoom(JUNCTION, 50, () -> called[0] = true);
        ticks(5);
        assertFalse(called[0]);
        graph.removeJunction(JUNCTION);
        assertTrue(called[0]);
    }
}
