package com.skottie.justbelts.client.conveyor;

import java.util.List;

import com.skottie.justbelts.port.CargoPortBlock;

/**
 * The edges of the entrance blocks, cargo ports and lift shafts for {@link EntranceOutline}, each line as two points in blocks. They follow the models by
 * hand. Without Minecraft, so that a test can compare them with the models.
 */
final class EntranceEdges {
    /** In pixels. */
    private static final double CHAMFER = 1;
    /** Where the cut corners of a lid begin, from the block's edge. */
    private static final double CUT = Math.sqrt(2);
    private static final double MOUTH_LOW = 2;
    private static final double MOUTH_HIGH = 14;
    /** A lift's hatch has no slopes. */
    private static final double HATCH_LOW = 2.9;
    private static final double HATCH_HIGH = 13.1;
    private static final double PORT_DEPTH = CargoPortBlock.DEPTH;
    /** A shaft's post at the north west, seen from above. */
    private static final double[][] POST = {{1.3, 2.1}, {2.1, 1.3}, {2.9, 1.3}, {2.9, 2.9}, {1.3, 2.9}};
    /** The ring round the posts: its outer edge and where its corners are cut off, its outer side's height and its flat sides'. */
    private static final double RING_EDGE = 0.7;
    private static final double RING_CUT = 2.3;
    private static final double[] RING_SIDE = {7.1, 8.9};
    private static final double[] RING_FLAT = {6.8, 9.2};
    /** The panels of a closed shaft. */
    private static final double PANEL = 2;

    private EntranceEdges() {
    }

    static void shaft(List<Float> lines, boolean closed) {
        double[][] ring = octagon(RING_EDGE, RING_CUT);
        for (int side = 0; side < 4; side++) {
            for (int k = 0; k < POST.length; k++) {
                double[] at = POST[k];
                double[] next = POST[(k + 1) % POST.length];
                for (double y : new double[] {0, 16}) {
                    add(lines, side, new double[] {at[0], y, at[1]}, new double[] {next[0], y, next[1]});
                    add(lines, side, new double[] {at[0], y, at[1]}, new double[] {at[0], y == 0 ? RING_FLAT[0] : RING_FLAT[1], at[1]});
                }
            }
            if (closed) {
                for (double y : new double[] {0, 16}) {
                    add(lines, side, new double[] {HATCH_LOW, y, PANEL}, new double[] {HATCH_HIGH, y, PANEL});
                }
            } else {
                for (double y : RING_FLAT) {
                    add(lines, side, new double[] {HATCH_LOW, y, HATCH_LOW}, new double[] {HATCH_HIGH, y, HATCH_LOW});
                }
            }
        }
        for (int k = 0; k < ring.length; k++) {
            double[] at = ring[k];
            double[] next = ring[(k + 1) % ring.length];
            for (double y : RING_SIDE) {
                add(lines, 0, new double[] {at[0], y, at[1]}, new double[] {next[0], y, next[1]});
            }
            add(lines, 0, new double[] {at[0], RING_SIDE[0], at[1]}, new double[] {at[0], RING_SIDE[1], at[1]});
        }
    }

    /**
     * Only the front has chamfers. Its corners are cut off like those of a {@link #housing}.
     *
     * @param turn quarter turns clockwise, a store to the north is 0
     */
    static void port(List<Float> lines, int turn) {
        double c = CHAMFER;
        double shoulder = PORT_DEPTH - c;
        double[][] back = octagon(0, c);
        for (int k = 0; k < back.length; k++) {
            double[] at = back[k];
            double[] next = back[(k + 1) % back.length];
            add(lines, turn, new double[] {at[0], at[1], 0}, new double[] {next[0], next[1], 0});
        }
        for (double edge : new double[] {0, 16}) {
            double front = edge == 0 ? c : 16 - c;
            // where the front's chamfers begin, and the front itself
            add(lines, turn, new double[] {edge, c, shoulder}, new double[] {edge, 16 - c, shoulder});
            add(lines, turn, new double[] {CUT, edge, shoulder}, new double[] {16 - CUT, edge, shoulder});
            add(lines, turn, new double[] {front, c, PORT_DEPTH}, new double[] {front, 16 - c, PORT_DEPTH});
            add(lines, turn, new double[] {c, front, PORT_DEPTH}, new double[] {16 - c, front, PORT_DEPTH});
            for (double y : new double[] {0, 16}) {
                double frontY = y == 0 ? c : 16 - c;
                // the cut corner, and the two edges that run from it to the store
                double[][] corner = {{edge, frontY, shoulder}, {front, y, PORT_DEPTH - CUT}, {edge == 0 ? CUT : 16 - CUT, y, shoulder}, {front, frontY, PORT_DEPTH}};
                for (int k = 0; k < corner.length; k++) {
                    add(lines, turn, corner[k], corner[(k + 1) % corner.length]);
                }
                add(lines, turn, new double[] {edge, frontY, 0}, corner[0]);
                add(lines, turn, new double[] {front, y, 0}, corner[1]);
            }
        }
        mouth(lines, PORT_DEPTH, turn);
    }

    /** Square from {@code edge} to 16 - {@code edge} with its corners cut off, each cut starting at {@code cut}. */
    private static double[][] octagon(double edge, double cut) {
        double far = 16 - edge;
        double end = 16 - cut;
        return new double[][] {{cut, edge}, {end, edge}, {far, cut}, {far, end}, {end, far}, {cut, far}, {edge, end}, {edge, cut}};
    }

    /** A full block with chamfered edges, its lid and floor cut off at the corners. The same from all four sides. */
    static void housing(List<Float> lines) {
        double c = CHAMFER;
        double[][] lid = octagon(c, CUT);
        for (double y : new double[] {0, 16}) {
            double edge = y == 0 ? c : 16 - c;
            for (int k = 0; k < lid.length; k++) {
                double[] at = lid[k];
                double[] next = lid[(k + 1) % lid.length];
                add(lines, 0, new double[] {at[0], y, at[1]}, new double[] {next[0], y, next[1]});
            }
            for (int side = 0; side < 4; side++) {
                // the side's edge, the end of the upright chamfer beside it, and the corner's edges up to the lid
                add(lines, side, new double[] {c, edge, 0}, new double[] {16 - c, edge, 0});
                add(lines, side, new double[] {16 - c, edge, 0}, new double[] {16, edge, c});
                add(lines, side, new double[] {c, edge, 0}, new double[] {CUT, y, c});
                add(lines, side, new double[] {16 - c, edge, 0}, new double[] {16 - CUT, y, c});
            }
        }
        for (int side = 0; side < 4; side++) {
            add(lines, side, new double[] {c, c, 0}, new double[] {c, 16 - c, 0});
            add(lines, side, new double[] {16 - c, c, 0}, new double[] {16 - c, 16 - c, 0});
        }
    }

    static void mouth(List<Float> lines, double z, int turn) {
        double[][] corners = {{MOUTH_LOW, MOUTH_LOW}, {MOUTH_HIGH, MOUTH_LOW}, {MOUTH_HIGH, MOUTH_HIGH}, {MOUTH_LOW, MOUTH_HIGH}};
        for (int k = 0; k < 4; k++) {
            double[] from = corners[k];
            double[] to = corners[(k + 1) % 4];
            add(lines, turn, new double[] {from[0], from[1], z}, new double[] {to[0], to[1], z});
        }
    }

    static void hatch(List<Float> lines, double y, int turn) {
        double[][] corners = {{HATCH_LOW, HATCH_LOW}, {HATCH_HIGH, HATCH_LOW}, {HATCH_HIGH, HATCH_HIGH}, {HATCH_LOW, HATCH_HIGH}};
        for (int k = 0; k < 4; k++) {
            double[] from = corners[k];
            double[] to = corners[(k + 1) % 4];
            add(lines, turn, new double[] {from[0], y, from[1]}, new double[] {to[0], y, to[1]});
        }
    }

    /** Coordinates in pixels, rotated by {@code turn} quarter turns around the block center. */
    private static void add(List<Float> lines, int turn, double[] from, double[] to) {
        for (double[] point : new double[][] {from, to}) {
            double x = point[0];
            double z = point[2];
            for (int k = 0; k < turn; k++) {
                double was = x;
                x = 16 - z;
                z = was;
            }
            lines.add((float) (x / 16));
            lines.add((float) (point[1] / 16));
            lines.add((float) (z / 16));
        }
    }
}
