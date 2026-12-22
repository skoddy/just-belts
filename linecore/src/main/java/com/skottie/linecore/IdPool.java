package com.skottie.linecore;

import java.util.Arrays;

/** Hands out array indices and reuses freed ones, so the arrays stay small. */
public final class IdPool {
    private int[] free = new int[16];
    private int freeCount;
    private boolean[] live = new boolean[16];
    private int high;
    private int count;

    public int allocate() {
        int id = freeCount > 0 ? free[--freeCount] : high++;
        if (id >= live.length) {
            live = Arrays.copyOf(live, live.length * 2);
        }
        live[id] = true;
        count++;
        return id;
    }

    public void release(int id) {
        if (!isLive(id)) {
            throw new IllegalArgumentException("Id " + id + " is not in use");
        }
        live[id] = false;
        count--;
        if (freeCount == free.length) {
            free = Arrays.copyOf(free, free.length * 2);
        }
        free[freeCount++] = id;
    }

    public boolean isLive(int id) {
        return id >= 0 && id < high && live[id];
    }

    /** Number of ids in use. */
    public int count() {
        return count;
    }

    /** Highest id ever used plus one, i.e. the required array size. */
    public int high() {
        return high;
    }
}
