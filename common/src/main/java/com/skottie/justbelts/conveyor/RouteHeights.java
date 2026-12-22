package com.skottie.justbelts.conveyor;

/**
 * Finds the best height and ramp positions for a route whose horizontal path is fixed. In order of priority:
 * <ol>
 * <li>reach the end's height, or get as close as possible</li>
 * <li>fewest blocked steps</li>
 * <li>fewest ramps</li>
 * <li>least height above both ends</li>
 * <li>stay high for as long as possible, to keep clear of the ground</li>
 * </ol>
 * No Minecraft types, so it can be unit tested.
 */
final class RouteHeights {
    static final int HOP = 2;

    /** A ramp up is placed at the height of its lower end, a ramp down one block below its upper end. */
    enum Kind {
        LEVEL, UP, DOWN
    }

    /** True if a step of this kind is blocked at height {@code y}. */
    @FunctionalInterface
    interface Ground {
        boolean blocked(int step, int y, Kind kind);
    }

    /** Block height and kind per step. {@code reaches} is true if the end's height was reached. */
    record Profile(int[] heights, Kind[] kinds, boolean reaches) {
    }

    private record Cost(int blocked, int ramps, int above, int below) implements Comparable<Cost> {
        static final Cost ZERO = new Cost(0, 0, 0, 0);

        Cost plus(Cost other) {
            return new Cost(blocked + other.blocked, ramps + other.ramps, above + other.above, below + other.below);
        }

        @Override
        public int compareTo(Cost other) {
            int by = Integer.compare(blocked, other.blocked);
            by = by != 0 ? by : Integer.compare(ramps, other.ramps);
            by = by != 0 ? by : Integer.compare(above, other.above);
            return by != 0 ? by : Integer.compare(below, other.below);
        }
    }

    private RouteHeights() {
    }

    /**
     * @param straight whether a step continues in the same direction, only those can be ramps. The first step cannot go
     *     down and the last one cannot go up.
     */
    static Profile plan(boolean[] straight, int startY, int endY, Ground ground) {
        int steps = straight.length;
        int top = Math.max(startY, endY);
        int low = Math.min(startY, endY);
        int heights = top + HOP - low + 1;
        // best[i][x - low] is the lowest cost to leave step i at height x
        Cost[][] best = new Cost[steps][heights];
        Kind[][] kindAt = new Kind[steps][heights];
        int[][] cameFrom = new int[steps][heights];
        for (int i = 0; i < steps; i++) {
            for (int entry = low; entry < low + heights; entry++) {
                Cost before = i == 0 ? entry == startY ? Cost.ZERO : null : best[i - 1][entry - low];
                if (before == null) {
                    continue;
                }
                for (Kind kind : Kind.values()) {
                    if (kind == Kind.UP && !(straight[i] && i < steps - 1) || kind == Kind.DOWN && !(straight[i] && i > 0)) {
                        continue;
                    }
                    int block = kind == Kind.DOWN ? entry - 1 : entry;
                    int exit = kind == Kind.UP ? entry + 1 : block;
                    if (block < low || exit < low || exit >= low + heights) {
                        continue;
                    }
                    Cost cost = before.plus(new Cost(ground.blocked(i, block, kind) ? 1 : 0, kind == Kind.LEVEL ? 0 : 1,
                            Math.max(0, block - top), top - Math.min(block, top)));
                    Cost held = best[i][exit - low];
                    if (held == null || cost.compareTo(held) < 0) {
                        best[i][exit - low] = cost;
                        kindAt[i][exit - low] = kind;
                        cameFrom[i][exit - low] = entry;
                    }
                }
            }
        }
        int last = steps - 1;
        // heights can be negative, so use null instead of -1
        Integer chosen = null;
        for (int x = low; x < low + heights; x++) {
            Cost cost = best[last][x - low];
            if (cost == null) {
                continue;
            }
            int miss = Math.abs(x - endY);
            int heldMiss = chosen == null ? Integer.MAX_VALUE : Math.abs(chosen - endY);
            if (miss < heldMiss || miss == heldMiss && cost.compareTo(best[last][chosen - low]) < 0) {
                chosen = x;
            }
        }
        int exit = chosen;
        int[] blocks = new int[steps];
        Kind[] kinds = new Kind[steps];
        boolean reaches = exit == endY;
        for (int i = last; i >= 0; i--) {
            Kind kind = kindAt[i][exit - low];
            int entry = cameFrom[i][exit - low];
            kinds[i] = kind;
            blocks[i] = kind == Kind.DOWN ? entry - 1 : entry;
            exit = entry;
        }
        return new Profile(blocks, kinds, reaches);
    }
}
