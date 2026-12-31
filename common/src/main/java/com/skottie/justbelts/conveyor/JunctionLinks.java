package com.skottie.justbelts.conveyor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;

import com.skottie.justbelts.conveyor.BeltLinks.Lookup;
import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.JunctionRule;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/**
 * Packs a cargo junction into an int and works out its sides. A side is free, an input or an output. The belt at a side
 * decides about it, a lift counts as what stands at its other end. Where two junctions touch, their joins decide.
 */
public final class JunctionLinks {
    /** Value of a side, and of a join: packages come in here, or go out. */
    public static final int FREE = 0;
    public static final int IN = 1;
    public static final int OUT = 2;

    private static final int JOINS = 8;
    private static final int RULE = 16;
    private static final int FIRST_IN = 18;
    private static final int FIRST_OUT = 21;
    private static final int SET = 24;
    /** See {@link Group#ends}. */
    private static final int NEW = 2;

    private JunctionLinks() {
    }

    /** A new junction with nothing at its sides. */
    public static int pack(JunctionRule rule) {
        return rule.ordinal() << RULE;
    }

    public static int side(int junction, Direction side) {
        return junction >> 2 * side.get2DDataValue() & 3;
    }

    static int withSide(int junction, Direction side, int value) {
        return with(junction, 2 * side.get2DDataValue(), 3, value);
    }

    /** What this side does if another junction is there. */
    public static int join(int junction, Direction side) {
        return side(junction >> JOINS, side);
    }

    private static int withJoin(int junction, Direction side, int value) {
        return with(junction, JOINS + 2 * side.get2DDataValue(), 3, value);
    }

    /** The join as the player set it, by placing the junction or with the button. Belts can turn it later. */
    public static int set(int junction, Direction side) {
        return side(junction >>> SET, side);
    }

    public static int withSet(int junction, Direction side, int value) {
        return withJoin(with(junction, SET + 2 * side.get2DDataValue(), 3, value), side, value);
    }

    public static JunctionRule rule(int junction) {
        return JunctionRule.values()[junction >> RULE & 3];
    }

    public static int withRule(int junction, JunctionRule rule) {
        return with(junction, RULE, 3, rule.ordinal());
    }

    public static int withFirst(int junction, boolean input, Direction side) {
        return with(junction, input ? FIRST_IN : FIRST_OUT, 7, side.get2DDataValue() + 1);
    }

    private static int with(int junction, int shift, int mask, int value) {
        return junction & ~(mask << shift) | value << shift;
    }

    private static @Nullable Direction chosen(int junction, boolean input) {
        int chosen = junction >> (input ? FIRST_IN : FIRST_OUT) & 7;
        return chosen > 0 && side(junction, Direction.from2DDataValue(chosen - 1)) == (input ? IN : OUT) ? Direction.from2DDataValue(chosen - 1) : null;
    }

    /** Whether this output only gets what no other one takes: a cargo void, unless priority was given to it. */
    public static boolean last(Lookup belts, long pos, Direction side) {
        int junction = belts.junctionAt(pos);
        return belts.voidAt(BlockPos.offset(pos, side))
                && (rule(junction) != JunctionRule.PRIORITY || chosen(junction, false) != side);
    }

    /**
     * The input or output that goes first with {@link JunctionRule#PRIORITY}, null if they take turns. The one that was
     * chosen, otherwise the only one straight across from the other kind.
     */
    public static @Nullable Direction first(Lookup belts, long pos, boolean input) {
        int junction = belts.junctionAt(pos);
        int kind = input ? IN : OUT;
        Direction chosen = chosen(junction, input);
        if (chosen != null) {
            return chosen;
        }
        Direction straight = null;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (side(junction, side) == kind && side(junction, side.getOpposite()) == (input ? OUT : IN) && (input || !last(belts, pos, side))) {
                if (straight != null) {
                    return null;
                }
                straight = side;
            }
        }
        return straight;
    }

    /** The number at a side in use: 2 if another side of its kind goes before it. */
    public static int number(Lookup belts, long pos, Direction side) {
        int junction = belts.junctionAt(pos);
        boolean input = side(junction, side) == IN;
        Direction first = first(belts, pos, input);
        if (first != null) {
            return first == side ? 1 : 2;
        }
        if (input || !last(belts, pos, side)) {
            return 1;
        }
        for (Direction other : Direction.Plane.HORIZONTAL) {
            if (side(junction, other) == OUT && !last(belts, pos, other)) {
                return 2;
            }
        }
        return 1;
    }

    /** Whether all four sides lead in, or all lead away: nothing can pass, and there is no side left to change that. */
    static boolean oneWay(int junction) {
        int way = side(junction, Direction.NORTH);
        return way != FREE && Direction.Plane.HORIZONTAL.stream().allMatch(side -> side(junction, side) == way);
    }

    /** Filters only count where a package has a choice: with at least two sides that are not inputs, and not in a crossing. */
    public static boolean filtering(int junction) {
        int inputs = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            inputs += side(junction, side) == IN ? 1 : 0;
        }
        return rule(junction) != JunctionRule.CROSSING && inputs <= 2;
    }

    /** Whether this side has a filter: only outputs, and only where filters count. */
    public static boolean hasFilter(int junction, Direction side) {
        return side(junction, side) == OUT && filtering(junction);
    }

    /**
     * What stands at a side: {@code way} for a belt, cargo void or warehouse, otherwise another junction and its side.
     * @param at    its position
     * @param lifts the near end of each lift it was found through
     */
    private record Found(int way, long at, Direction side, List<Long> lifts) {
        static final Found NOTHING = new Found(FREE, BeltGraph.NOWHERE, null, List.of());

        boolean isJunction() {
            return side != null;
        }

        boolean through(Set<Long> built) {
            return lifts.stream().anyMatch(built::contains);
        }
    }

    private static Found look(Lookup belts, long start, Direction side) {
        long pos = start;
        List<Long> passed = List.of();
        // more than a few lifts in a row do not happen, and they could lead round
        for (int lifts = 0; lifts < 8; lifts++) {
            int leads = BeltLinks.leads(belts, pos, side);
            long beside = BlockPos.offset(pos, side);
            if (leads != FREE) {
                return new Found(leads, BeltLinks.leadsBelow(belts, pos, side) ? BlockPos.offset(beside, Direction.DOWN) : beside, null, passed);
            }
            if (belts.junctionAt(beside) != BeltLinks.NONE) {
                return beside == start ? Found.NOTHING : new Found(FREE, beside, side.getOpposite(), passed);
            }
            if (BeltLinks.takesAll(belts, beside)) {
                return new Found(OUT, beside, null, passed);
            }
            int other = belts.liftAt(beside);
            if (other == BeltLinks.NONE || LiftLinks.part(other) == LiftPart.SHAFT || LiftLinks.port(other) != side.getOpposite()) {
                return Found.NOTHING;
            }
            passed = passed.isEmpty() ? new ArrayList<>() : passed;
            passed.add(beside);
            pos = belts.otherLiftEnd(beside);
            side = LiftLinks.port(belts.liftAt(pos));
        }
        return Found.NOTHING;
    }

    /** The junction at this side, directly or through a lift, {@link BeltGraph#NOWHERE} without one. */
    public static long joinedTo(Lookup belts, long junction, Direction side) {
        Found found = look(belts, junction, side);
        return found.isJunction() ? found.at : BeltGraph.NOWHERE;
    }

    /** The join that a new junction needs at this side to fit the one there, directly or through a lift. */
    public static int fitting(Lookup belts, long pos, Direction side) {
        Found found = look(belts, pos, side);
        if (!found.isJunction()) {
            return FREE;
        }
        // a lane goes on into the next crossing without a join, but one that leads away needs packages from the other side
        int lane = lane(belts, found);
        return lane == IN || lane == OUT && comesIn(belts, look(belts, pos, side.getOpposite())) ? lane
                : opposite(set(belts.junctionAt(found.at), found.side));
    }

    /** The way a crossing's lane has at its far side: what a junction in front of the lane has to do to fit. */
    private static int lane(Lookup belts, Found found) {
        int there = belts.junctionAt(found.at);
        return rule(there) == JunctionRule.CROSSING ? side(there, found.side.getOpposite()) : FREE;
    }

    private static boolean comesIn(Lookup belts, Found found) {
        return found.isJunction() ? lane(belts, found) == IN || set(belts.junctionAt(found.at), found.side) == OUT : found.way == IN;
    }

    private static int opposite(int way) {
        return way == IN ? OUT : way == OUT ? IN : FREE;
    }

    /** Sets a join on both junctions, see {@link #join}. */
    public static void setJoin(Lookup belts, long junction, Direction side, int value, BiConsumer<Long, Integer> set) {
        Found found = look(belts, junction, side);
        if (found.isJunction()) {
            set.accept(junction, withSet(belts.junctionAt(junction), side, value));
            set.accept(found.at, withSet(belts.junctionAt(found.at), found.side, opposite(value)));
        }
    }

    /**
     * Joins these junctions where an output of one meets an input of the other, directly or through a lift. Looks from both,
     * because a ramp one block lower can hide the other one.
     * @param outputs the sides of each junction that give, all others take
     */
    static void joinOutputs(Lookup belts, Map<Long, Set<Direction>> outputs, BiConsumer<Long, Integer> set) {
        outputs.forEach((junction, sides) -> {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                Found found = look(belts, junction, side);
                boolean gives = sides.contains(side);
                if (found.isJunction() && outputs.containsKey(found.at) && outputs.get(found.at).contains(found.side) != gives) {
                    setJoin(belts, junction, side, gives ? OUT : IN, set);
                }
            }
        });
    }

    /** The junction that a lift end leads to, {@link BeltGraph#NOWHERE} without one. */
    public static long junctionBeyond(Lookup belts, long end) {
        Found found = look(belts, end, LiftLinks.port(belts.liftAt(end)));
        return found.isJunction() ? found.at : BeltGraph.NOWHERE;
    }

    /**
     * New values for the junctions at {@code start} and all others joined to them. The result depends only on what is built
     * and on the joins, never on the order in which it was built.
     */
    public static Map<Long, Integer> settle(Lookup belts, Collection<Long> start) {
        return new Group(belts, start).values(false);
    }

    /**
     * Same after a player built something. A join turns round if that opens a way from a belt that leads in to one that leads
     * away, and there was none before. If there was one, the line straight through the row decides, otherwise the way the join
     * was set. Never called when something is taken away: a missing belt must not send packages elsewhere.
     * @param built positions of what was built: belts, both ends of a lift, a cargo void or a junction
     */
    public static Map<Long, Integer> built(Lookup belts, Collection<Long> start, Set<Long> built) {
        Group group = new Group(belts, start);
        group.turnJoins(built);
        return group.values(true);
    }

    private static final class Node {
        final long pos;
        final int junction;
        final boolean crossing;
        final Found[] found = new Found[4];
        final int[] join = new int[4];

        Node(long pos, int junction) {
            this.pos = pos;
            this.junction = junction;
            crossing = rule(junction) == JunctionRule.CROSSING;
        }

        Found at(Direction side) {
            return found[side.get2DDataValue()];
        }

        int join(Direction side) {
            return join[side.get2DDataValue()];
        }
    }

    /** A junction, or one lane of a crossing. */
    private record Part(long pos, Direction.Axis lane) {
        static Part of(Node node, Direction side) {
            return new Part(node.pos, node.crossing ? side.getAxis() : null);
        }
    }

    private static final class Group {
        private final TreeMap<Long, Node> nodes = new TreeMap<>();

        Group(Lookup belts, Collection<Long> start) {
            ArrayDeque<Long> open = new ArrayDeque<>(start);
            while (!open.isEmpty()) {
                long pos = open.poll();
                if (nodes.containsKey(pos)) {
                    continue;
                }
                Node node = new Node(pos, belts.junctionAt(pos));
                nodes.put(pos, node);
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    Found found = look(belts, pos, side);
                    node.found[side.get2DDataValue()] = found;
                    if (found.isJunction()) {
                        open.add(found.at);
                    }
                }
            }
            for (Node node : nodes.values()) {
                for (int side = 0; side < 4; side++) {
                    Found found = node.found[side];
                    if (found.isJunction() && nodes.get(found.at).at(found.side).at != node.pos) {
                        node.found[side] = besideRamp(node, Direction.from2DDataValue(side), found);
                    }
                }
            }
            for (Node node : nodes.values()) {
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    node.join[side.get2DDataValue()] = joined(node, side);
                }
            }
        }

        /** A ramp one block lower decides about the other side. The join only counts if it goes the same way. */
        private Found besideRamp(Node node, Direction side, Found found) {
            Node other = nodes.get(found.at);
            int way = other.at(found.side).way;
            boolean fits = !found.lifts.isEmpty()
                    || JunctionLinks.join(other.junction, found.side) == way && JunctionLinks.join(node.junction, side) == opposite(way);
            return fits ? new Found(opposite(way), found.at, null, found.lifts) : Found.NOTHING;
        }

        /** The join if both sides agree. Through a lift they always connect, upwards if they do not agree on a way. */
        private int joined(Node node, Direction side) {
            Found found = node.at(side);
            if (!found.isJunction()) {
                return FREE;
            }
            int here = JunctionLinks.join(node.junction, side);
            int there = JunctionLinks.join(nodes.get(found.at).junction, found.side);
            if (here != FREE && there != FREE && here != there) {
                return here;
            }
            if (found.lifts.isEmpty()) {
                return FREE;
            }
            int height = BlockPos.getY(found.at) - BlockPos.getY(node.pos);
            return height > 0 || height == 0 && node.pos < found.at ? OUT : IN;
        }

        private void turnJoins(Set<Long> built) {
            record Join(Node giver, Direction side) {
            }
            List<Join> turning = new ArrayList<>();
            for (Node node : nodes.values()) {
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    if (node.join(side) != OUT) {
                        continue;
                    }
                    Found found = node.at(side);
                    Node other = nodes.get(found.at);
                    int here = ends(node, side, built);
                    int there = ends(other, found.side, built);
                    boolean asItIs = (here & IN) != 0 && (there & OUT) != 0;
                    boolean turned = (there & IN) != 0 && (here & OUT) != 0;
                    boolean opened = (there & IN << NEW) != 0 || (here & OUT << NEW) != 0;
                    if (turned && opened && (!asItIs || !goesOn(node, side))) {
                        turning.add(new Join(node, side));
                    }
                }
            }
            for (Join join : turning) {
                Found found = join.giver.at(join.side);
                join.giver.join[join.side.get2DDataValue()] = IN;
                nodes.get(found.at).join[found.side.get2DDataValue()] = OUT;
            }
        }

        /** Whether packages should go on at this side although both ways are possible. */
        private boolean goesOn(Node node, Direction side) {
            Found found = node.at(side);
            int behind = straightOn(node, side.getOpposite());
            int beyond = straightOn(nodes.get(found.at), found.side.getOpposite());
            if (behind == IN && beyond == OUT) {
                return true;
            }
            return !(behind == OUT && beyond == IN) && JunctionLinks.set(node.junction, side) != IN;
        }

        /** The belt at the end of the straight row of joined junctions on this side. */
        private int straightOn(Node node, Direction side) {
            for (int steps = 0; steps <= nodes.size(); steps++) {
                Found found = node.at(side);
                if (!found.isJunction()) {
                    return found.way;
                }
                Node other = nodes.get(found.at);
                if (node.join(side) == FREE && !(node.crossing && other.crossing)) {
                    return FREE;
                }
                node = other;
                side = found.side.getOpposite();
            }
            return FREE;
        }

        /**
         * Whether belts lead in and away on this side of a join, as {@link #IN} and {@link #OUT} together. Shifted by {@link #NEW}
         * for what was just built, or is connected by it.
         */
        private int ends(Node start, Direction join, Set<Long> built) {
            int ends = 0;
            boolean rebuilt = connects(built);
            Set<Part> seen = new HashSet<>();
            ArrayDeque<Part> open = new ArrayDeque<>();
            seen.add(Part.of(start, join));
            open.add(Part.of(start, join));
            while (!open.isEmpty()) {
                Part part = open.poll();
                Node node = nodes.get(part.pos);
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    if (node.crossing && side.getAxis() != part.lane || node == start && side == join) {
                        continue;
                    }
                    Found found = node.at(side);
                    ends |= found.way;
                    if (rebuilt || built.contains(found.at) || found.through(built)) {
                        ends |= found.way << NEW;
                    }
                    if (!found.isJunction()) {
                        continue;
                    }
                    Node other = nodes.get(found.at);
                    boolean joined = node.crossing && other.crossing || node.join(side) != FREE;
                    if (joined && !(other == start && found.side == join) && seen.add(Part.of(other, found.side))) {
                        open.add(Part.of(other, found.side));
                    }
                }
            }
            return ends;
        }

        /** Whether a junction was built, or a lift between two. Then every way through it is new. */
        private boolean connects(Set<Long> built) {
            for (Node node : nodes.values()) {
                if (built.contains(node.pos)) {
                    return true;
                }
                for (Found found : node.found) {
                    if (found.isJunction() && found.through(built)) {
                        return true;
                    }
                }
            }
            return false;
        }

        Map<Long, Integer> values(boolean joins) {
            Map<Long, Integer> result = new TreeMap<>();
            for (Node node : nodes.values()) {
                int junction = node.junction;
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    junction = withSide(junction, side, side(node, side));
                    if (joins && node.join(side) != FREE) {
                        junction = withJoin(junction, side, node.join(side));
                    }
                }
                result.put(node.pos, junction);
            }
            return result;
        }

        private int side(Node node, Direction side) {
            Found found = node.at(side);
            if (!found.isJunction()) {
                return found.way;
            }
            Node other = nodes.get(found.at);
            if (!node.crossing || !other.crossing) {
                return node.join(side);
            }
            // a lane goes on into the next crossing, in the direction that its two ends give
            int here = end(node, side.getOpposite());
            int there = end(other, found.side.getOpposite());
            if (here == there) {
                return FREE;
            }
            return there != FREE ? there : here == IN ? OUT : IN;
        }

        /** What a lane's end on this side does, however many crossings it goes through. */
        private int end(Node node, Direction side) {
            for (int crossings = 0; crossings <= nodes.size(); crossings++) {
                Found found = node.at(side);
                if (!found.isJunction()) {
                    return found.way;
                }
                Node other = nodes.get(found.at);
                if (!other.crossing) {
                    return node.join(side);
                }
                node = other;
                side = found.side.getOpposite();
            }
            // leads round in a circle
            return FREE;
        }
    }
}
