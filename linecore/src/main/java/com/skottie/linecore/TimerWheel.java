package com.skottie.linecore;

import java.util.Arrays;
import java.util.function.IntConsumer;

/**
 * Hashed timer wheel. A timer for tick {@code t} is stored in slot {@code t % slots}, so scheduling and firing are
 * cheap regardless of the number of timers. Timers for the same tick fire in insertion order.
 * <p>Timers are linked lists in parallel arrays. Cancelled ones stay in their slot until the wheel passes it.
 */
public final class TimerWheel {
    /** Not a timer. */
    public static final int NONE = -1;
    private static final int CANCELLED = -1;

    private final int mask;
    private final int[] head;
    private final int[] tail;
    private long[] due = new long[64];
    private int[] payload = new int[64];
    private int[] next = new int[64];
    private int[] freeEntries = new int[64];
    private int freeCount;
    private int used;
    private int size;
    private long now;

    /** @param slots rounded up to a power of two, should cover the usual delays */
    public TimerWheel(int slots) {
        int rounded = Integer.highestOneBit(Math.max(2, slots) - 1) << 1;
        mask = rounded - 1;
        head = new int[rounded];
        tail = new int[rounded];
        Arrays.fill(head, NONE);
        Arrays.fill(tail, NONE);
    }

    public long now() {
        return now;
    }

    /** Sets the current tick of an empty wheel after loading. */
    public void reset(long tick) {
        if (size != 0) {
            throw new IllegalStateException("The wheel is not empty");
        }
        now = tick;
    }

    public int size() {
        return size;
    }

    /**
     * A tick in the past fires on the next one.
     * @return handle for {@link #cancel}
     */
    public int schedule(long tick, int value) {
        if (value < 0) {
            throw new IllegalArgumentException("Negative value " + value);
        }
        long at = Math.max(tick, now + 1);
        int entry = allocate();
        due[entry] = at;
        payload[entry] = value;
        append(entry);
        size++;
        return entry;
    }

    /** Has to be called before the timer fires, because handles are reused. */
    public void cancel(int handle) {
        if (handle != NONE && payload[handle] != CANCELLED) {
            payload[handle] = CANCELLED;
            size--;
        }
    }

    public long due(int handle) {
        return due[handle];
    }

    /** Fires all timers up to {@code tick} in order. */
    public void advanceTo(long tick, IntConsumer fire) {
        while (now < tick) {
            now++;
            int slot = (int) now & mask;
            int entry = head[slot];
            head[slot] = NONE;
            tail[slot] = NONE;
            // new timers go into another slot or to the end of this one
            while (entry != NONE) {
                int following = next[entry];
                if (payload[entry] == CANCELLED) {
                    release(entry);
                } else if (due[entry] > now) {
                    append(entry);
                } else {
                    int value = payload[entry];
                    release(entry);
                    size--;
                    fire.accept(value);
                }
                entry = following;
            }
        }
    }

    private void append(int entry) {
        int slot = (int) due[entry] & mask;
        next[entry] = NONE;
        if (tail[slot] == NONE) {
            head[slot] = entry;
        } else {
            next[tail[slot]] = entry;
        }
        tail[slot] = entry;
    }

    private int allocate() {
        if (freeCount > 0) {
            return freeEntries[--freeCount];
        }
        if (used == due.length) {
            int capacity = used * 2;
            due = Arrays.copyOf(due, capacity);
            payload = Arrays.copyOf(payload, capacity);
            next = Arrays.copyOf(next, capacity);
            freeEntries = Arrays.copyOf(freeEntries, capacity);
        }
        return used++;
    }

    private void release(int entry) {
        freeEntries[freeCount++] = entry;
    }
}
