package com.skottie.justbelts.conveyor;

import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.manager.ItemPalette;
import com.skottie.linecore.BeltGraph;

import net.minecraft.world.level.redstone.Redstone;

/** What the light beam of a sensor sees. It never takes a package, but holds it while the belt is stopped. */
final class CargoSensor implements BeltGraph.Taker {
    /** A comparator needs 2 ticks to notice a change. */
    private static final int SHORTEST = 4;
    private boolean stopped;
    private int reading;
    /** Ticks before the reading may fall to 0. */
    private int left;
    private int seen = BeltGraph.NO_CARGO;

    CargoSensor(boolean stopped) {
        this.stopped = stopped;
    }

    static CargoSensor unpack(int saved) {
        CargoSensor sensor = new CargoSensor((saved & 1) != 0);
        sensor.reading = saved >> 1 & 15;
        sensor.left = saved >> 5;
        return sensor;
    }

    int pack() {
        return (stopped ? 1 : 0) | reading << 1 | left << 5;
    }

    boolean stopped() {
        return stopped;
    }

    void stop(boolean stopped) {
        this.stopped = stopped;
    }

    /** Comparator signal. */
    int reading() {
        return reading;
    }

    /** Called once per tick with the package in the beam. Returns whether the reading changed. */
    boolean see(int cargo, ItemPalette items) {
        int before = reading;
        if (left > 0) {
            left--;
        }
        if (cargo == BeltGraph.NO_CARGO) {
            reading = left > 0 ? reading : Redstone.SIGNAL_NONE;
        } else if (cargo != seen) {
            left = SHORTEST;
            reading = Math.min(Redstone.SIGNAL_MAX, 1 + 14 * Parcel.count(cargo) / items.stack(cargo).getMaxStackSize());
        }
        seen = cargo;
        return reading != before;
    }

    @Override
    public boolean take(int cargo) {
        return false;
    }

    @Override
    public boolean ready(int cargo) {
        return false;
    }

    @Override
    public boolean holds() {
        return stopped;
    }
}
