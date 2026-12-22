package com.skottie.linecore;

/**
 * Full state of a line, as sent to clients.
 * @param id      stays the same while the line starts at the same cell
 * @param version incremented when the line changes in a way not covered by events
 * @param cells   in travel direction
 * @param lead    how far the line extends beyond its last cell, can be negative
 * @param speed   units per tick
 * @param length  in units
 * @param items   cargo, front first
 * @param gaps    gap in front of each item, see {@link TransportLine}
 * @param reserve space currently kept free at the end
 * @param rigid   see {@link TransportLine#setRigid}
 * @param travelled see {@link TransportLine#travelled}
 * @param lengths cell lengths, or {@link #USUAL} if all cells are one block long
 */
public record BeltSegment(int id, int version, long[] cells, int lead, int speed, int length, int[] items, int[] gaps, int reserve,
                          boolean rigid, int travelled, int[] lengths) {
    /** All cells are one block long. */
    public static final int[] USUAL = new int[0];

    public BeltSegment(int id, int version, long[] cells, int lead, int speed, int length, int[] items, int[] gaps, int reserve,
                       boolean rigid, int travelled) {
        this(id, version, cells, lead, speed, length, items, gaps, reserve, rigid, travelled, USUAL);
    }
}
