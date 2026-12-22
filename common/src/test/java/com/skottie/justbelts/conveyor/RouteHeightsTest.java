package com.skottie.justbelts.conveyor;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.skottie.justbelts.conveyor.RouteHeights.Kind;

class RouteHeightsTest {
    private static final Kind L = Kind.LEVEL;
    private static final Kind U = Kind.UP;
    private static final Kind D = Kind.DOWN;

    private static boolean[] straight(int steps) {
        boolean[] straight = new boolean[steps];
        Arrays.fill(straight, true);
        return straight;
    }

    /** Blocked positions, encoded as step * 100 + y. */
    private static RouteHeights.Ground solid(Integer... blocks) {
        Set<Integer> at = Set.of(blocks);
        return (step, y, kind) -> at.contains(step * 100 + y);
    }

    private static final RouteHeights.Ground OPEN = (step, y, kind) -> false;

    @Test
    void flatStaysFlat() {
        RouteHeights.Profile profile = RouteHeights.plan(straight(4), 0, 0, OPEN);
        assertTrue(profile.reaches());
        assertArrayEquals(new Kind[] {L, L, L, L}, profile.kinds());
        assertArrayEquals(new int[] {0, 0, 0, 0}, profile.heights());
    }

    @Test
    void flatBelowZeroStaysFlat() {
        // negative heights
        RouteHeights.Profile profile = RouteHeights.plan(straight(4), -60, -60, OPEN);
        assertTrue(profile.reaches());
        assertArrayEquals(new int[] {-60, -60, -60, -60}, profile.heights());
        RouteHeights.Profile down = RouteHeights.plan(straight(4), -59, -61, OPEN);
        assertTrue(down.reaches());
        assertArrayEquals(new int[] {-59, -59, -60, -61}, down.heights());
    }

    @Test
    void climbsEarly() {
        RouteHeights.Profile profile = RouteHeights.plan(straight(5), 0, 2, OPEN);
        assertTrue(profile.reaches());
        assertArrayEquals(new Kind[] {U, U, L, L, L}, profile.kinds());
        assertArrayEquals(new int[] {0, 1, 2, 2, 2}, profile.heights());
    }

    @Test
    void descendsLate() {
        RouteHeights.Profile profile = RouteHeights.plan(straight(5), 2, 0, OPEN);
        assertTrue(profile.reaches());
        assertArrayEquals(new Kind[] {L, L, L, D, D}, profile.kinds());
        assertArrayEquals(new int[] {2, 2, 2, 1, 0}, profile.heights());
    }

    @Test
    void climbMovesPastAnOverhang() {
        // blocked at the first step, so the ramp starts one step later
        RouteHeights.Profile profile = RouteHeights.plan(straight(5), 0, 1, solid(101));
        assertTrue(profile.reaches());
        assertArrayEquals(new Kind[] {L, U, L, L, L}, profile.kinds());
        assertArrayEquals(new int[] {0, 0, 1, 1, 1}, profile.heights());
    }

    @Test
    void hopsOverABlockInTheWay() {
        RouteHeights.Profile profile = RouteHeights.plan(straight(5), 0, 0, solid(200));
        assertTrue(profile.reaches());
        assertArrayEquals(new Kind[] {L, U, L, D, L}, profile.kinds());
        assertArrayEquals(new int[] {0, 0, 1, 0, 0}, profile.heights());
    }

    @Test
    void hopsOverAWallTwoHigh() {
        RouteHeights.Profile profile = RouteHeights.plan(straight(7), 0, 0, solid(300, 301));
        assertTrue(profile.reaches());
        assertArrayEquals(new int[] {0, 0, 1, 2, 1, 0, 0}, profile.heights());
    }

    @Test
    void noHopWithoutRoomForTheRamps() {
        // two blocks high and too close to climb, so stay level
        RouteHeights.Profile profile = RouteHeights.plan(straight(3), 0, 0, solid(100, 101));
        assertTrue(profile.reaches());
        assertArrayEquals(new Kind[] {L, L, L}, profile.kinds());
    }

    @Test
    void tooSteepMissesByAsLittleAsItCan() {
        RouteHeights.Profile profile = RouteHeights.plan(straight(3), 0, 3, OPEN);
        assertFalse(profile.reaches());
        assertArrayEquals(new Kind[] {U, U, L}, profile.kinds());
        assertArrayEquals(new int[] {0, 1, 2}, profile.heights());
    }

    @Test
    void neverRampsAtACurve() {
        boolean[] steps = {true, true, false, true, true};
        RouteHeights.Profile profile = RouteHeights.plan(steps, 0, 3, OPEN);
        assertTrue(profile.reaches());
        assertArrayEquals(new Kind[] {U, U, L, U, L}, profile.kinds());
        assertArrayEquals(new int[] {0, 1, 2, 2, 3}, profile.heights());
    }

    @Test
    void neitherEndRampsOffTheRoute() {
        // the first step can only go up, the last one only down
        assertArrayEquals(new Kind[] {U, L}, RouteHeights.plan(straight(2), 0, 1, OPEN).kinds());
        assertArrayEquals(new Kind[] {L, D}, RouteHeights.plan(straight(2), 1, 0, OPEN).kinds());
        assertFalse(RouteHeights.plan(straight(1), 0, 1, OPEN).reaches());
    }

    @Test
    void descentWaitsForTheGroundToFall() {
        // solid ground at y 1 below steps 0 to 2
        RouteHeights.Profile profile = RouteHeights.plan(straight(6), 2, 1, solid(101, 201));
        assertTrue(profile.reaches());
        assertArrayEquals(new int[] {2, 2, 2, 2, 2, 1}, profile.heights());
    }
}
