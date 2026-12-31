package com.skottie.linecore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** The client's clock: what it shows while the server's bundles come late, early or all at once. */
class BeltPlaybackTest {
    private static final int SPEED = 20;
    private static final int CELLS = 12;

    private final BeltGraph server = new BeltGraph((pos, distance, cargo) -> {
    }, position -> 0);
    private final BeltPlayback client = new BeltPlayback();
    private final Set<Integer> watched = new HashSet<>();
    /** Where the cargo was after each tick of the server. */
    private final Map<Long, List<String>> places = new HashMap<>();
    private boolean fresh = true;

    /** Three packages go round a ring. */
    BeltPlaybackTest() {
        for (long at = 0; at < CELLS; at++) {
            server.setBelt(at, (at + 1) % CELLS, (at + CELLS - 1) % CELLS, SPEED);
        }
        for (int cargo = 0; cargo < 3; cargo++) {
            while (!server.feed(0, cargo)) {
                server.tick();
            }
        }
        server.takeTick();
    }

    private void serverTicks(int count) {
        for (int tick = 0; tick < count; tick++) {
            server.tick();
            client.receive(bundle(false));
        }
    }

    private BeltBundle bundle(boolean last) {
        BeltTick tick = server.takeTick();
        BeltBundle.Builder bundle = new BeltBundle.Builder();
        tick.events().stream().filter(events -> watched.contains(events.segment())).forEach(bundle::add);
        for (int segment : tick.gone()) {
            if (watched.remove(segment)) {
                bundle.gone(segment);
            }
        }
        for (int segment : tick.changed()) {
            if (watched.contains(segment)) {
                bundle.add(server.segment(segment));
            }
        }
        server.forEachSegment((segment, cells) -> {
            if (watched.add(segment)) {
                server.watch(segment, true);
                bundle.add(server.segment(segment));
            }
        });
        watched.forEach(segment -> bundle.check(segment, server.version(segment), server.hash(segment)));
        List<String> now = new ArrayList<>();
        server.forEachCargo((pos, distance, cargo) -> now.add(pos + ":" + distance + ":" + cargo));
        now.sort(null);
        places.put(server.tickCount(), now);
        BeltBundle built = bundle.build(server.tickCount(), fresh, last);
        fresh = false;
        return built;
    }

    /** The client shows what the server had at its clock, and no package slides over more than one tick's way. */
    private void assertShown(int mostSteps) {
        List<String> shown = new ArrayList<>();
        client.replica().forEachCargo((pos, distance, cargo, way) -> {
            shown.add(pos + ":" + distance + ":" + cargo);
            assertTrue(way <= mostSteps * SPEED, "a package slides over " + way);
        });
        shown.sort(null);
        assertEquals(places.get(client.clock()), shown, "at tick " + client.clock());
        assertEquals(List.of(), client.replica().takeDesynced());
    }

    private void inStep(int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            serverTicks(1);
            client.tick();
        }
    }

    @Test
    void staysAFewTicksBehind() {
        inStep(100);
        assertTrue(client.queued() >= BeltPlayback.FEWEST_QUEUED && client.queued() <= BeltPlayback.MOST_QUEUED, "behind: " + client.queued());
        assertEquals(0, client.hurried());
        assertShown(1);
    }

    /** A short stall of the network is made up for at double speed, which hardly shows. */
    @Test
    void aShortBacklogRunsAtDoubleSpeed() {
        inStep(20);
        serverTicks(20);
        long before = client.clock();
        client.tick();
        assertEquals(before + 2, client.clock());
        assertShown(2);
        inStep(40);
        assertTrue(client.queued() <= BeltPlayback.MOST_QUEUED, "behind: " + client.queued());
        assertShown(2);
    }

    /** After {@code /tick sprint} thousands of ticks wait. */
    @Test
    void aLongBacklogIsCaughtUpAtOnce() {
        inStep(20);
        serverTicks(6000);
        client.tick();
        assertTrue(client.queued() <= BeltPlayback.MOST_QUEUED, "behind: " + client.queued());
        assertShown(1);
        inStep(20);
        assertShown(1);
    }

    @Test
    void aPauseInALongBacklogStopsTheClock() {
        inStep(20);
        serverTicks(200);
        server.tick();
        client.receive(bundle(true));
        for (int tick = 0; tick < 5; tick++) {
            client.tick();
        }
        assertFalse(client.running());
        assertEquals(0, client.replica().segments());
    }
}
