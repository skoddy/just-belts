package com.skottie.linecore;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The ways of packages that have a destination. For this the belts are a network of junctions with pieces of belt in between. It
 * is built and searched again only after a change, and only if somebody asks.
 * <p>A destination is a place, the position of a {@link BeltGraph.Taker}. What a package is and where it goes is told by
 * {@link Places}. Filters are walls: a way for one item can be closed for another.
 */
public final class Ways implements BeltGraph.Router {
    /** Ticks without movement after which something counts as jammed. */
    public static final int STANDS = Junction.ASIDE;
    public static final int NO_WAY = -1;

    /** Tells what packages and places are. All methods take whole packages, their amount does not matter. */
    public interface Places {
        /** Place this package is meant for, {@link BeltGraph#NOWHERE} for a usual one. */
        long placeOf(int cargo);

        /** The same package without a destination. */
        int itemOf(int cargo);

        /** The place itself, or {@link BeltGraph#NOWHERE} if there is nothing any more. Changes only together with the takers. */
        long ifThere(long place);

        /** Whether a port ordered what is sent there. */
        boolean isPort(long place);

        /** See {@link BeltGraph.Router#adopt}. */
        default int adopt(long junction, int cargo) {
            return cargo;
        }
    }

    @FunctionalInterface
    public interface MovingVisitor {
        /** @param stands whether it has not moved for {@link #STANDS} ticks */
        void visit(int cargo, boolean stands);
    }

    /** An output of a junction, by the junction's position and its side. */
    public record Output(long junction, long side) {
    }

    /** A junction, or one lane of a crossing: what comes in there only goes straight on. */
    private static final class Node {
        final Junction junction;
        final int index;
        final List<Edge> out = new ArrayList<>(3);
        final List<Edge> in = new ArrayList<>(3);

        Node(Junction junction, int index) {
            this.junction = junction;
            this.index = index;
        }
    }

    /** From an output or a start over belts to the next junction or to a taker. */
    private static final class Edge {
        /** Null for a start. */
        final Node from;
        final Junction.Outlet outlet;
        final List<Line> lines = new ArrayList<>(1);
        int ticks;
        /** Index of the filter at the output, or -1. */
        int filter = -1;
        /** Null if it ends at a taker, or nowhere. */
        Node to;
        long place = BeltGraph.NOWHERE;
        /** Whether it ends at something that takes usual packages, or at a taker that only wants ordered ones. */
        boolean usual;
        boolean onlyOrdered;

        Edge(Node from, Junction.Outlet outlet) {
            this.from = from;
            this.outlet = outlet;
        }

        void endsAt(BeltGraph.Taker taker) {
            place = taker.place();
            onlyOrdered = taker.onlyOrdered();
            usual = !onlyOrdered;
        }
    }

    /** Filters that let an item through do so for others as well, so they share the ways. */
    private record Goal(long target, BitSet passes) {
    }

    private final BeltGraph graph;
    private final Places places;
    /** {@link BeltGraph#changes} at the last look. */
    private long seen = -1;
    /** Whether the network below is up to date. */
    private boolean built;
    private int version;
    private final List<Node> nodes = new ArrayList<>();
    /** Two for a crossing. */
    private final Map<Junction, Node[]> nodesOf = new IdentityHashMap<>();
    private final Map<Junction.Outlet, Edge> edgeOf = new IdentityHashMap<>();
    /** By the place where they end. */
    private final Map<Long, List<Edge>> endsAt = new HashMap<>();
    private final Map<Long, Edge> starts = new HashMap<>();
    /** All filters that count. */
    private final List<Integer> filters = new ArrayList<>();
    private final Map<Integer, BitSet> passes = new HashMap<>();
    /** Ticks from each node. */
    private final Map<Goal, int[]> searched = new HashMap<>();
    private Set<Junction.Outlet> closed = Set.of();
    /** Outputs that led to nothing but on-demand ports. They stay closed until something usual hangs there. */
    private final Set<Output> remembered = new HashSet<>();
    private long lookedAt = -1;
    private boolean anythingStands;

    public Ways(BeltGraph graph, Places places) {
        this.graph = graph;
        this.places = places;
        graph.router = this;
    }

    // ---- network ---------------------------------------------------------------------------------------------------

    @Override
    public void update() {
        if (seen == graph.changes) {
            return;
        }
        seen = graph.changes;
        built = false;
        remembered.removeIf(output -> !graph.junctions.containsKey(output.junction()));
        closed = Set.of();
        if (!remembered.isEmpty() || anyOnlyOrdered()) {
            build();
            findClosed();
        }
    }

    private boolean anyOnlyOrdered() {
        for (List<BeltGraph.Taker> here : graph.takers.values()) {
            for (BeltGraph.Taker taker : here) {
                if (taker.onlyOrdered()) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The network as of now. While the lines move they are not rebuilt, so it stays as it was. */
    private void prepare() {
        if (!graph.stepping) {
            graph.flush();
            update();
        }
        if (!built) {
            build();
        }
    }

    /** Another number whenever a way may have changed. */
    int version() {
        prepare();
        return version;
    }

    private void build() {
        built = true;
        version++;
        nodes.clear();
        nodesOf.clear();
        edgeOf.clear();
        endsAt.clear();
        starts.clear();
        filters.clear();
        passes.clear();
        searched.clear();
        for (Junction junction : graph.junctions.values()) {
            Node[] here = new Node[junction.rule == JunctionRule.CROSSING ? 2 : 1];
            for (int lane = 0; lane < here.length; lane++) {
                here[lane] = new Node(junction, nodes.size());
                nodes.add(here[lane]);
            }
            nodesOf.put(junction, here);
        }
        for (Junction junction : graph.junctions.values()) {
            for (Junction.Outlet outlet : junction.outlets) {
                Node from = node(junction, outlet.side);
                Edge edge = new Edge(from, outlet);
                switch (outlet) {
                    case Junction.LineOutlet line -> follow(edge, line.line);
                    case Junction.JunctionOutlet next -> {
                        edge.to = node(next.target, next.inlet.side);
                        // it moves on in the next tick
                        edge.ticks = 1;
                    }
                    case Junction.TakerOutlet taker -> edge.endsAt(taker.taker);
                    default -> throw new IllegalStateException("Unknown output " + outlet);
                }
                edge.filter = filterAt(junction, outlet);
                from.out.add(edge);
                edgeOf.put(outlet, edge);
                if (edge.to != null) {
                    edge.to.in.add(edge);
                } else if (edge.place != BeltGraph.NOWHERE) {
                    endsAt.computeIfAbsent(places.ifThere(edge.place), key -> new ArrayList<>(1)).add(edge);
                }
            }
        }
    }

    private Node node(Junction junction, Junction.Side side) {
        Node[] here = nodesOf.get(junction);
        return here[here.length == 1 ? 0 : graph.laneOf(junction.pos, side.key)];
    }

    /** A crossing has no filters. */
    private int filterAt(Junction junction, Junction.Outlet outlet) {
        Integer filter = junction.filtering && junction.rule != JunctionRule.CROSSING ? junction.filters.get(outlet.side.key) : null;
        if (filter == null) {
            return -1;
        }
        int index = filters.indexOf(filter);
        if (index < 0) {
            index = filters.size();
            filters.add(filter);
        }
        return index;
    }

    /** A line that stands still leads nowhere. */
    private void follow(Edge edge, Line first) {
        Set<Line> passed = new HashSet<>();
        double ticks = 0;
        for (Line line = first; line != null && line.speed > 0 && passed.add(line); line = line.next) {
            edge.lines.add(line);
            ticks += line.belt.length() / (double) line.speed;
            edge.ticks = (int) Math.ceil(ticks);
            for (BeltGraph.Taker taker : line.takers) {
                if (taker.place() != BeltGraph.NOWHERE) {
                    edge.endsAt(taker);
                    return;
                }
            }
            if (line.junction != null) {
                edge.to = node(line.junction, line.inlet.side);
                return;
            }
        }
    }

    /** The belts behind a feed point, null if no line starts there. */
    private Edge startAt(long position) {
        prepare();
        return starts.computeIfAbsent(position, key -> {
            Line line = graph.startingAt(key);
            if (line == null) {
                return null;
            }
            Edge edge = new Edge(null, null);
            follow(edge, line);
            return edge;
        });
    }

    // ---- outputs for ordered packages only -------------------------------------------------------------------------

    private void findClosed() {
        boolean[] toUsual = leadTo(edge -> edge.usual);
        boolean[] toOrdered = leadTo(edge -> edge.onlyOrdered);
        closed = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Node node : nodes) {
            if (node.junction.rule == JunctionRule.CROSSING) {
                continue;
            }
            for (Edge edge : node.out) {
                Output output = new Output(node.junction.pos, edge.outlet.side.key);
                if (edge.usual || edge.to != null && toUsual[edge.to.index]) {
                    remembered.remove(output);
                } else if (edge.onlyOrdered || edge.to != null && toOrdered[edge.to.index]) {
                    remembered.add(output);
                }
                if (remembered.contains(output)) {
                    closed.add(edge.outlet);
                }
            }
        }
    }

    /** By node, whether any way from there ends like this. */
    private boolean[] leadTo(Predicate<Edge> end) {
        boolean[] leads = new boolean[nodes.size()];
        Deque<Node> open = new ArrayDeque<>();
        for (Node node : nodes) {
            if (node.out.stream().anyMatch(end)) {
                leads[node.index] = true;
                open.add(node);
            }
        }
        while (!open.isEmpty()) {
            for (Edge edge : open.poll().in) {
                if (!leads[edge.from.index]) {
                    leads[edge.from.index] = true;
                    open.add(edge.from);
                }
            }
        }
        return leads;
    }

    /** Has to be saved, otherwise usual packages get in while something is missing behind such an output. */
    public Set<Output> remembered() {
        return Set.copyOf(remembered);
    }

    public void remember(Output output) {
        remembered.add(output);
        graph.changes++;
    }

    // ---- searching -------------------------------------------------------------------------------------------------

    private BitSet passes(int item) {
        return passes.computeIfAbsent(item, key -> {
            BitSet passing = new BitSet(filters.size());
            for (int index = 0; index < filters.size(); index++) {
                passing.set(index, graph.matcher.matches(filters.get(index), key));
            }
            return passing;
        });
    }

    private BitSet allFilters() {
        BitSet all = new BitSet(filters.size());
        all.set(0, filters.size());
        return all;
    }

    private int[] ticksTo(long target, BitSet passing) {
        return searched.computeIfAbsent(new Goal(target, passing), this::search);
    }

    /** Backwards from the destination, the nearest junction first. */
    private int[] search(Goal goal) {
        int[] ticks = new int[nodes.size()];
        Arrays.fill(ticks, NO_WAY);
        if (goal.target() == BeltGraph.NOWHERE) {
            return ticks;
        }
        // time in the upper half, node in the lower one
        PriorityQueue<Long> open = new PriorityQueue<>();
        for (Edge edge : endsAt.getOrDefault(goal.target(), List.of())) {
            if (lets(edge, goal.passes())) {
                open.add((long) edge.ticks << 32 | edge.from.index);
            }
        }
        while (!open.isEmpty()) {
            long next = open.poll();
            Node node = nodes.get((int) next);
            int time = (int) (next >> 32);
            if (ticks[node.index] != NO_WAY) {
                continue;
            }
            ticks[node.index] = time;
            for (Edge edge : node.in) {
                if (ticks[edge.from.index] == NO_WAY && lets(edge, goal.passes())) {
                    open.add((long) (time + edge.ticks) << 32 | edge.from.index);
                }
            }
        }
        return ticks;
    }

    private static boolean lets(Edge edge, BitSet passing) {
        return edge.filter < 0 || passing.get(edge.filter);
    }

    private int ticks(Edge edge, long target, BitSet passing) {
        if (edge == null || !lets(edge, passing)) {
            return NO_WAY;
        }
        if (edge.to == null) {
            return edge.place != BeltGraph.NOWHERE && places.ifThere(edge.place) == target ? edge.ticks : NO_WAY;
        }
        int rest = ticksTo(target, passing)[edge.to.index];
        return rest == NO_WAY ? NO_WAY : edge.ticks + rest;
    }

    /** Ticks an item needs from a feed point to a place, or {@link #NO_WAY}. */
    public int ticks(long start, int item, long place) {
        long target = places.ifThere(place);
        Edge edge = target == BeltGraph.NOWHERE ? null : startAt(start);
        return edge == null ? NO_WAY : ticks(edge, target, passes(item));
    }

    /** Whether there would be a way without any filter. */
    public boolean leads(long start, long place) {
        long target = places.ifThere(place);
        Edge edge = target == BeltGraph.NOWHERE ? null : startAt(start);
        return edge != null && ticks(edge, target, allFilters()) != NO_WAY;
    }

    /** Ticks an item needs from a junction to a place, or {@link #NO_WAY}. Not for crossings. */
    public int ticksFrom(long junction, int item, long place) {
        prepare();
        long target = places.ifThere(place);
        Node[] here = nodesOf.get(graph.junctions.get(junction));
        return target == BeltGraph.NOWHERE || here == null || here.length > 1 ? NO_WAY : ticksTo(target, passes(item))[here[0].index];
    }

    // ---- jams ------------------------------------------------------------------------------------------------------

    /** Call this every few ticks. {@link #blocked} and {@link #forEachMoving} know what stood at that time. */
    public void look() {
        prepare();
        anythingStands = false;
        for (Line line : graph.lines) {
            line.look(lookedAt);
            anythingStands |= line.stands(STANDS);
        }
        for (Junction junction : graph.junctions.values()) {
            for (Junction.Held held : junction.held) {
                anythingStands |= stands(held);
            }
        }
        for (Gate gate : graph.gates.values()) {
            anythingStands |= stands(gate);
        }
        lookedAt = graph.ticks;
    }

    private boolean stands(Gate gate) {
        return gate.holding && graph.ticks - gate.since >= STANDS;
    }

    private boolean stands(Junction.Held held) {
        return graph.ticks - held.since() >= STANDS;
    }

    /** Whether something stands on the shortest way of an item from a feed point to a place. */
    public boolean blocked(long start, int item, long place) {
        if (!anythingStands) {
            return false;
        }
        long target = places.ifThere(place);
        Edge edge = startAt(start);
        BitSet passing = passes(item);
        for (int hops = 0; edge != null && hops <= nodes.size(); hops++) {
            for (Line line : edge.lines) {
                if (line.stands(STANDS) || line.gate != null && stands(line.gate)) {
                    return true;
                }
            }
            if (edge.to == null) {
                return false;
            }
            for (Junction.Held held : edge.to.junction.held) {
                if (stands(held) && places.itemOf(held.cargo()) == item && places.ifThere(places.placeOf(held.cargo())) == target) {
                    return true;
                }
            }
            edge = shortest(edge.to, target, passing);
        }
        return false;
    }

    private Edge shortest(Node node, long target, BitSet passing) {
        Edge best = null;
        int time = NO_WAY;
        for (Edge edge : node.out) {
            int ticks = ticks(edge, target, passing);
            if (ticks != NO_WAY && (best == null || ticks < time)) {
                best = edge;
                time = ticks;
            }
        }
        return best;
    }

    /** All packages with a destination on belts, in junctions and in lifts. */
    public void forEachMoving(MovingVisitor visitor) {
        prepare();
        for (Line line : graph.lines) {
            boolean stands = line.stands(STANDS);
            for (int item = 0; item < line.belt.count(); item++) {
                visit(line.belt.item(item), stands, visitor);
            }
        }
        for (Junction junction : graph.junctions.values()) {
            for (Junction.Held held : junction.held) {
                visit(held.cargo(), stands(held), visitor);
            }
        }
        for (Gate gate : graph.gates.values()) {
            if (gate.holding) {
                visit(gate.cargo, stands(gate), visitor);
            }
        }
    }

    private void visit(int cargo, boolean stands, MovingVisitor visitor) {
        if (addressed(cargo)) {
            visitor.visit(cargo, stands);
        }
    }

    // ---- hooks of the junctions ------------------------------------------------------------------------------------

    @Override
    public boolean addressed(int cargo) {
        return places.placeOf(cargo) != BeltGraph.NOWHERE;
    }

    @Override
    public boolean ordered(int cargo) {
        long place = places.placeOf(cargo);
        return place != BeltGraph.NOWHERE && places.isPort(place);
    }

    @Override
    public int way(Junction junction, Junction.Outlet output, int cargo) {
        prepare();
        long target = places.ifThere(places.placeOf(cargo));
        Edge edge = edgeOf.get(output);
        if (edge == null || target == BeltGraph.NOWHERE) {
            return NO_WAY;
        }
        BitSet passing = passes(places.itemOf(cargo));
        int way = ticks(edge, target, passing);
        // never round in circles: the next junction has to be nearer
        boolean closer = edge.to == null || way != NO_WAY && way - edge.ticks < ticksTo(target, passing)[edge.from.index];
        return closer ? way : NO_WAY;
    }

    @Override
    public boolean open(Junction junction, Junction.Outlet output) {
        return !closed.contains(output);
    }

    @Override
    public int adopt(Junction junction, int cargo) {
        return places.adopt(junction.pos, cargo);
    }
}
