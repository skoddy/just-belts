package com.skottie.linecore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class IdPoolTest {
    @Test
    void idsCountUp() {
        IdPool pool = new IdPool();
        assertEquals(0, pool.allocate());
        assertEquals(1, pool.allocate());
        assertEquals(2, pool.high());
        assertEquals(2, pool.count());
    }

    @Test
    void aReleasedIdComesBackBeforeTheArraysGrow() {
        IdPool pool = new IdPool();
        pool.allocate();
        int second = pool.allocate();
        pool.release(second);
        assertFalse(pool.isLive(second));
        assertEquals(1, pool.count());
        assertEquals(second, pool.allocate());
        assertEquals(2, pool.high());
    }

    @Test
    void releasingTwiceIsAnError() {
        IdPool pool = new IdPool();
        int id = pool.allocate();
        pool.release(id);
        assertThrows(IllegalArgumentException.class, () -> pool.release(id));
    }

    @Test
    void growsPastItsFirstCapacity() {
        IdPool pool = new IdPool();
        for (int i = 0; i < 1_000; i++) {
            assertEquals(i, pool.allocate());
        }
        for (int i = 0; i < 1_000; i += 2) {
            pool.release(i);
        }
        assertEquals(500, pool.count());
        assertTrue(pool.isLive(1));
        assertFalse(pool.isLive(0));
        assertFalse(pool.isLive(1_000));
    }
}
