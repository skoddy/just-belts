package com.skottie.linecore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

class TimerWheelTest {
    private final List<Integer> fired = new ArrayList<>();

    @Test
    void firesAtItsTickAndNotBefore() {
        TimerWheel wheel = new TimerWheel(16);
        wheel.schedule(5, 1);
        wheel.advanceTo(4, fired::add);
        assertEquals(List.of(), fired);
        wheel.advanceTo(5, fired::add);
        assertEquals(List.of(1), fired);
        assertEquals(0, wheel.size());
    }

    @Test
    void aTickThatPassedCountsAsTheNextOne() {
        TimerWheel wheel = new TimerWheel(16);
        wheel.advanceTo(10, fired::add);
        wheel.schedule(3, 1);
        wheel.advanceTo(10, fired::add);
        assertEquals(List.of(), fired);
        wheel.advanceTo(11, fired::add);
        assertEquals(List.of(1), fired);
    }

    @Test
    void timersBeyondOneTurnWaitForTheirTurn() {
        TimerWheel wheel = new TimerWheel(8);
        wheel.schedule(3, 1);
        wheel.schedule(11, 2);
        wheel.schedule(19, 3);
        wheel.advanceTo(3, fired::add);
        assertEquals(List.of(1), fired);
        wheel.advanceTo(11, fired::add);
        assertEquals(List.of(1, 2), fired);
        wheel.advanceTo(19, fired::add);
        assertEquals(List.of(1, 2, 3), fired);
    }

    @Test
    void timersOfOneTickFireInTheOrderTheyWereAdded() {
        TimerWheel wheel = new TimerWheel(8);
        for (int value = 0; value < 5; value++) {
            wheel.schedule(4, value);
        }
        wheel.advanceTo(4, fired::add);
        assertEquals(List.of(0, 1, 2, 3, 4), fired);
    }

    @Test
    void aCancelledTimerDoesNotFire() {
        TimerWheel wheel = new TimerWheel(8);
        int handle = wheel.schedule(4, 1);
        wheel.schedule(4, 2);
        wheel.cancel(handle);
        wheel.cancel(handle);
        assertEquals(1, wheel.size());
        wheel.advanceTo(4, fired::add);
        assertEquals(List.of(2), fired);
        assertEquals(0, wheel.size());
    }

    @Test
    void cancellingNothingIsFine() {
        TimerWheel wheel = new TimerWheel(8);
        wheel.cancel(TimerWheel.NONE);
        assertEquals(0, wheel.size());
    }

    @Test
    void aFiringTimerCanScheduleTheNext() {
        TimerWheel wheel = new TimerWheel(8);
        wheel.schedule(1, 0);
        wheel.advanceTo(30, value -> {
            fired.add(value);
            if (value < 3) {
                wheel.schedule(wheel.now() + 8, value + 1);
            }
        });
        assertEquals(List.of(0, 1, 2, 3), fired);
        assertEquals(0, wheel.size());
    }

    @Test
    void aTimerScheduledInTheSlotBeingFiredWaitsForTheNextTurn() {
        TimerWheel wheel = new TimerWheel(8);
        wheel.schedule(8, 1);
        wheel.schedule(8, 2);
        wheel.advanceTo(8, value -> {
            fired.add(value);
            if (value == 1) {
                wheel.schedule(16, 3);
            }
        });
        assertEquals(List.of(1, 2), fired);
        wheel.advanceTo(16, fired::add);
        assertEquals(List.of(1, 2, 3), fired);
    }

    @Test
    void entriesAreReused() {
        TimerWheel wheel = new TimerWheel(8);
        for (int tick = 1; tick < 10_000; tick++) {
            wheel.schedule(tick, tick);
            wheel.advanceTo(tick, fired::add);
        }
        assertEquals(9_999, fired.size());
        assertEquals(0, wheel.size());
    }

    @Test
    void matchesASortedListOverRandomTimers() {
        Random random = new Random(42);
        TimerWheel wheel = new TimerWheel(32);
        List<long[]> expected = new ArrayList<>();
        for (int value = 0; value < 5_000; value++) {
            long due = 1 + random.nextInt(2_000);
            wheel.schedule(due, value);
            expected.add(new long[] {due, value});
        }
        expected.sort((a, b) -> Long.compare(a[0], b[0]));
        wheel.advanceTo(2_000, fired::add);
        assertEquals(expected.stream().map(entry -> (int) entry[1]).toList(), fired);
    }

    @Test
    void resetNeedsAnEmptyWheel() {
        TimerWheel wheel = new TimerWheel(8);
        wheel.reset(100);
        assertEquals(100, wheel.now());
        wheel.schedule(105, 1);
        assertThrows(IllegalStateException.class, () -> wheel.reset(0));
    }

    @Test
    void negativeValuesAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> new TimerWheel(8).schedule(1, -1));
    }
}
