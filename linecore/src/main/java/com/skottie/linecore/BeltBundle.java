package com.skottie.linecore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Belt updates of one server tick for one client. Also sent when empty, so the client knows it can advance to this
 * tick.
 * @param reset    first bundle of a level or after a pause, discards everything before it
 * @param last     a pause follows: no more bundles until the next reset, so the client stops its clock
 * @param before   events applied before the lines move ({@link BeltEvents})
 * @param after    events applied after the lines moved
 * @param segments full data of new or replaced segments, as of the end of the tick
 * @param gone     segments to remove at the end of the tick
 * @param checks   id, version and {@link #check checksum} of the segments to compare
 */
public record BeltBundle(long tick, boolean reset, boolean last, int[] before, int[] after, List<BeltSegment> segments, int[] gone, int[] checks) {
    private static final int CHECK_MASK = 0xFFFF;

    /** Checksum reduced to two bytes. Missed errors are caught by the next check. */
    public static int check(int hash) {
        return (hash ^ hash >>> 16) & CHECK_MASK;
    }

    public static final class Builder {
        private final Ints before = new Ints();
        private final Ints after = new Ints();
        private final List<BeltSegment> segments = new ArrayList<>();
        private final Ints gone = new Ints();
        private final Ints checks = new Ints();

        public void add(BeltTick.Events events) {
            before.addAll(events.before());
            after.addAll(events.after());
        }

        public void add(BeltSegment segment) {
            segments.add(segment);
        }

        public void gone(int segment) {
            gone.add(segment);
        }

        public void check(int segment, int version, int hash) {
            checks.add(segment);
            checks.add(version);
            checks.add(BeltBundle.check(hash));
        }

        public BeltBundle build(long tick, boolean reset, boolean last) {
            return new BeltBundle(tick, reset, last, before.toArray(), after.toArray(), segments, gone.toArray(), checks.toArray());
        }
    }

    /** Growable int array. */
    static final class Ints {
        private int[] values = new int[8];
        private int size;

        void add(int value) {
            if (size == values.length) {
                values = Arrays.copyOf(values, size * 2);
            }
            values[size++] = value;
        }

        void addAll(int[] more) {
            for (int value : more) {
                add(value);
            }
        }

        boolean isEmpty() {
            return size == 0;
        }

        int[] toArray() {
            return Arrays.copyOf(values, size);
        }

        void clear() {
            size = 0;
        }
    }
}
