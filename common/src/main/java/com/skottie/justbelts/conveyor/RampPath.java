package com.skottie.justbelts.conveyor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Surface profile of ramps, and of level belts next to a ramp. Coordinates are in blocks. The meshes use the same
 * profile, so packages and outlines match them.
 * <p>Ramps run at 45 degrees with rounded transitions of {@link #RADIUS}. An arc extends {@link #REACH} into the
 * neighboring belt. See {@link BeltEnd} for the possible ends. {@link BeltEnd#ROUND} has to level out inside the block,
 * which makes the middle part steeper.
 */
public final class RampPath {
    public static final double RADIUS = 4 / 16.0;
    private static final double SLOPE = Math.PI / 4;
    /** How far the arc extends into the level belt. */
    public static final double REACH = RADIUS * Math.tan(SLOPE / 2);
    /** Angle of the arc at the block border. */
    private static final double SEAM = Math.asin(REACH / RADIUS);
    /** Max angle per segment, same as in the meshes. */
    private static final double ARC_STEP = Math.toRadians(9);
    private static final Map<Integer, RampPath> RAMPS = new ConcurrentHashMap<>();
    private static final Map<Integer, RampPath> LEVELS = new ConcurrentHashMap<>();

    /** Points of the profile: distance, height, angle in radians, and length of the path so far. */
    private final double[] along;
    private final double[] up;
    private final double[] heading;
    private final double[] way;

    private RampPath(List<double[]> points) {
        List<double[]> kept = new ArrayList<>();
        for (double[] point : points) {
            if (kept.isEmpty() || point[0] - kept.getLast()[0] > 1e-9) {
                kept.add(point);
            } else {
                // two sections meet, keep the angle of the second one
                kept.set(kept.size() - 1, new double[] {kept.getLast()[0], kept.getLast()[1], point[2]});
            }
        }
        int count = kept.size();
        along = new double[count];
        up = new double[count];
        heading = new double[count];
        way = new double[count];
        for (int i = 0; i < count; i++) {
            along[i] = kept.get(i)[0];
            up[i] = kept.get(i)[1];
            heading[i] = kept.get(i)[2];
            way[i] = i == 0 ? 0 : way[i - 1] + Math.hypot(along[i] - along[i - 1], up[i] - up[i - 1]);
        }
    }

    public static RampPath of(BeltEnd foot, BeltEnd head) {
        return RAMPS.computeIfAbsent(foot.ordinal() * BeltEnd.values().length + head.ordinal(), key -> ramp(foot, head));
    }

    /** The foot is the input end of a rising ramp and the output end of a falling one. */
    public static RampPath of(BeltShape shape, BeltEnd back, BeltEnd front) {
        return shape == BeltShape.RAMP_UP ? of(back, front) : of(front, back);
    }

    /**
     * Profile of a level belt from back to front, or null if it is flat. {@code length} is 1, or the arc length for
     * curves.
     */
    public static RampPath level(BeltEnd back, BeltEnd front, double length) {
        if (lift(back) == 0 && lift(front) == 0) {
            return null;
        }
        int key = (int) Math.round(length * 1000) * 100 + back.ordinal() * 10 + front.ordinal();
        return LEVELS.computeIfAbsent(key, found -> {
            List<double[]> points = new ArrayList<>();
            int steps = steps(SEAM);
            int rises = lift(back);
            if (rises == 0) {
                points.add(new double[] {0, 0, 0});
            }
            for (int step = 0; rises != 0 && step <= steps; step++) {
                double turned = SEAM * (steps - step) / steps;
                points.add(new double[] {(REACH - RADIUS * Math.sin(turned)) / length, rises * RADIUS * (1 - Math.cos(turned)), -rises * turned});
            }
            rises = lift(front);
            for (int step = 0; rises != 0 && step <= steps; step++) {
                double turned = SEAM * step / steps;
                points.add(new double[] {1 - (REACH - RADIUS * Math.sin(turned)) / length, rises * RADIUS * (1 - Math.cos(turned)), rises * turned});
            }
            if (rises == 0) {
                points.add(new double[] {1, 0, 0});
            }
            return new RampPath(points);
        });
    }

    /** 1 up, -1 down, 0 flat. */
    private static int lift(BeltEnd end) {
        return end == BeltEnd.UP ? 1 : end == BeltEnd.DOWN ? -1 : 0;
    }

    private static RampPath ramp(BeltEnd foot, BeltEnd head) {
        double footStart = start(foot);
        double headStart = start(head);
        double footOff = off(foot);
        double headOff = off(head);
        double middle = SLOPE;
        if (!onSlope(foot) || !onSlope(head)) {
            // the slope depends on the arcs and vice versa, solved by bisection
            double low = SLOPE;
            double high = Math.toRadians(80);
            for (int step = 0; step < 60; step++) {
                double tried = (low + high) / 2;
                double run = 1 - RADIUS * (Math.sin(tried) - Math.sin(footStart)) - RADIUS * (Math.sin(tried) - Math.sin(headStart));
                double rise = 1 - footOff - headOff - RADIUS * (Math.cos(footStart) - Math.cos(tried)) - RADIUS * (Math.cos(headStart) - Math.cos(tried));
                if (Math.atan2(rise, run) > tried) {
                    low = tried;
                } else {
                    high = tried;
                }
            }
            middle = low;
        }
        List<double[]> points = new ArrayList<>();
        int footSteps = steps(middle - footStart);
        for (int step = 0; step <= footSteps; step++) {
            double turned = footStart + (middle - footStart) * step / footSteps;
            points.add(new double[] {RADIUS * (Math.sin(turned) - Math.sin(footStart)), footOff + RADIUS * (Math.cos(footStart) - Math.cos(turned)), turned});
        }
        int headSteps = steps(middle - headStart);
        for (int step = headSteps; step >= 0; step--) {
            double turned = headStart + (middle - headStart) * step / headSteps;
            points.add(new double[] {1 - RADIUS * (Math.sin(turned) - Math.sin(headStart)), 1 - headOff - RADIUS * (Math.cos(headStart) - Math.cos(turned)), turned});
        }
        return new RampPath(points);
    }

    private static boolean onSlope(BeltEnd end) {
        return end == BeltEnd.PLAIN || end == BeltEnd.LEVEL || end == BeltEnd.TURN;
    }

    /** Angle at the block border. */
    private static double start(BeltEnd end) {
        return end == BeltEnd.PLAIN ? SLOPE : end == BeltEnd.LEVEL ? SEAM : 0;
    }

    /** Height offset from the block corner at the border. */
    private static double off(BeltEnd end) {
        return end == BeltEnd.LEVEL ? RADIUS * (1 - Math.cos(SEAM)) : end == BeltEnd.TURN ? RADIUS * (Math.sqrt(2) - 1) : 0;
    }

    private static int steps(double turn) {
        return Math.max(1, (int) Math.ceil(Math.abs(turn) / ARC_STEP - 1e-9));
    }

    /** Index of the segment containing {@code value}. */
    private static int part(double[] column, double value) {
        int part = 0;
        while (part < column.length - 2 && column[part + 1] < value) {
            part++;
        }
        return part;
    }

    private static double between(double[] by, double[] to, double value) {
        int part = part(by, value);
        double span = by[part + 1] - by[part];
        return span <= 0 ? to[part] : to[part] + (value - by[part]) / span * (to[part + 1] - to[part]);
    }

    /** Surface height. Clamped outside of the block. */
    public double up(double along) {
        return between(this.along, up, Math.clamp(along, 0, 1));
    }

    /** Surface length in blocks. */
    public double length() {
        return way[way.length - 1];
    }

    /** Horizontal position after {@code part} of the surface length. */
    public double along(double part) {
        return between(way, along, Math.clamp(part, 0, 1) * length());
    }

    /** Angle in radians at one of the {@link #steps}. */
    public double heading(int step) {
        return heading[step];
    }

    /** Points needed to draw the profile, from 0 to 1. */
    public double[] steps() {
        return along.clone();
    }
}
