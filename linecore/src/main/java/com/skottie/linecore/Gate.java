package com.skottie.linecore;

/**
 * Lets packages onto the next line one at a time. With a beat, only when the chain after it is at the start of a
 * spacing. A package waiting here is not on any line.
 */
final class Gate {
    final boolean onBeat;
    Line line;
    boolean holding;
    int cargo;
    /** Tick in which the package came in. */
    long since;
    /** Saved chain position, used when the lines are rebuilt or loaded. */
    int phase;

    Gate(boolean onBeat) {
        this.onBeat = onBeat;
    }

    /** Current chain position within one spacing. */
    int phase() {
        return line != null && line.next != null ? line.next.belt.travelled() : phase;
    }

    void remember() {
        phase = phase();
    }

    boolean hold(int held, long now) {
        if (holding) {
            return false;
        }
        holding = true;
        cargo = held;
        since = now;
        return true;
    }

    /** Called before the lines move, so the package starts together with the chain. */
    void release() {
        if (holding && line != null && line.next.speed > 0 && (!onBeat || line.next.belt.travelled() == 0) && line.next.belt.canInsert()) {
            line.next.receiveStanding(cargo);
            holding = false;
            if (line.belt.count() > 0) {
                line.graph.wake(line);
            }
        }
    }
}
