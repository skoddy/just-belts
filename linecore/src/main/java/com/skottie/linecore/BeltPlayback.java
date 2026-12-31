package com.skottie.linecore;

import java.util.ArrayDeque;

/**
 * Plays the server's {@link BeltBundle}s on a {@link BeltReplica}, a few ticks late, so network jitter is not visible. If the queue
 * gets too long the clock runs two steps per tick, if it is empty the clock waits. It only jumps when it is far behind.
 * <p>When there is nothing to send, the server marks its last bundle as a pause and the clock stops until the next one.
 */
public final class BeltPlayback {
    /** Playback delay in ticks. */
    private static final int DELAY = 3;
    /** Below this the clock waits, above {@link #MOST_QUEUED} it speeds up. */
    public static final int FEWEST_QUEUED = 2;
    public static final int MOST_QUEUED = 4;
    /** From here on, 2 seconds, the clock catches up at once. A tick sprint sends thousands. */
    private static final int FAR_BEHIND = 40;
    /** Nothing received yet. */
    public static final long NO_CLOCK = Long.MIN_VALUE;

    private final ArrayDeque<BeltBundle> queue = new ArrayDeque<>();
    private final BeltReplica replica = new BeltReplica();
    private long clock = NO_CLOCK;
    private long latest;
    private boolean starting = true;
    /** The last queued bundle is a pause, so running empty is fine. */
    private boolean pausing;
    private int held;
    private int hurried;

    public BeltReplica replica() {
        return replica;
    }

    /** Server tick currently shown, {@link #NO_CLOCK} before the first bundle and during a pause. */
    public long clock() {
        return clock;
    }

    /** False before the first bundle and during a pause. */
    public boolean running() {
        return clock != NO_CLOCK;
    }

    /** Ticks behind the last bundle. */
    public int queued() {
        return running() ? (int) (latest - clock) : 0;
    }

    /** Ticks spent waiting for late bundles. */
    public int held() {
        return held;
    }

    /** Ticks with more than one step. */
    public int hurried() {
        return hurried;
    }

    /** Forgets everything but the counters. */
    public void clear() {
        queue.clear();
        replica.clear();
        clock = NO_CLOCK;
        latest = 0;
        starting = true;
        pausing = false;
    }

    public void receive(BeltBundle bundle) {
        if (bundle.reset()) {
            clear();
            clock = bundle.tick() - 1;
        }
        // leftovers from the previous level
        if (running()) {
            queue.add(bundle);
            latest = bundle.tick();
            pausing |= bundle.last();
        }
    }

    /** One tick of the client. */
    public void tick() {
        if (!running()) {
            return;
        }
        replica.remember();
        int queued = queued();
        if (starting) {
            starting = queued < DELAY && !pausing;
            if (!starting) {
                step();
            }
        } else if (queued < FEWEST_QUEUED && !pausing) {
            held++;
        } else if (queued >= FAR_BEHIND) {
            hurried++;
            while (queued() > DELAY && running()) {
                // packages slide over the last step only
                replica.remember();
                step();
            }
        } else {
            step();
            if (queued > MOST_QUEUED && running()) {
                hurried++;
                step();
            }
        }
    }

    private void step() {
        clock++;
        BeltBundle next = queue.peek();
        if (next != null && next.tick() == clock) {
            queue.poll();
            replica.apply(next);
            if (next.last()) {
                // watched segments end with the pause, the next bundle is a reset
                clear();
            }
        } else {
            replica.step();
        }
    }
}
