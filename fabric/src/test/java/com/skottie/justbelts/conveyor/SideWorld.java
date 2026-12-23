package com.skottie.justbelts.conveyor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.JunctionRule;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** The parts of BeltStore that link belts, lifts and junctions, on plain maps. */
final class SideWorld {
    final Map<Long, Integer> belts = new TreeMap<>();
    /** See JunctionLinks. */
    final Map<Long, Integer> junctions = new TreeMap<>();
    final Map<Long, Direction> shredders = new TreeMap<>();
    /** See LiftLinks. */
    final Map<Long, Integer> lifts = new TreeMap<>();
    /** Bottom blocks of lifts that may have to start, stop or turn. */
    final Set<Long> changing = new LinkedHashSet<>();
    final List<Integer> lost = new ArrayList<>();
    final List<Integer> shredded = new ArrayList<>();
    final Set<Long> stopped = new HashSet<>();
    final BeltGraph graph = new BeltGraph((pos, distance, cargo) -> lost.add(cargo));
    int updates;
    /** Belts that keep their shape during the current change. */
    private final Set<Long> keeps = new HashSet<>();

    final BeltLinks.Lookup lookup = new BeltLinks.Lookup() {
        @Override
        public int beltAt(long pos) {
            return belts.getOrDefault(pos, BeltLinks.NONE);
        }

        @Override
        public int junctionAt(long pos) {
            return junctions.getOrDefault(pos, BeltLinks.NONE);
        }

        @Override
        public int liftAt(long pos) {
            return lifts.getOrDefault(pos, BeltLinks.NONE);
        }

        @Override
        public Direction shredderAt(long pos) {
            return shredders.get(pos);
        }

        @Override
        public long otherLiftEnd(long pos) {
            long bottom = bottomOf(pos);
            return bottom == pos ? topOf(pos) : bottom;
        }
    };

    SideWorld() {
        graph.setSideKey((junction, cell) -> BlockPos.getY(cell) < BlockPos.getY(junction) ? BlockPos.offset(cell, Direction.UP) : cell);
        graph.setLanes((junction, side) -> BlockPos.getX(junction) == BlockPos.getX(side) ? 1 : 0);
    }

    boolean empty(long pos) {
        return !belts.containsKey(pos) && !junctions.containsKey(pos) && !shredders.containsKey(pos) && !lifts.containsKey(pos);
    }

    // ---- building

    void belt(long pos, Direction facing, BeltShape shape, BeltTier tier) {
        belts.put(pos, BeltLinks.pack(facing, shape, tier));
        around(pos);
    }

    /** After a player has laid a whole route or set a block: joins may turn. */
    void built(long... at) {
        Set<Long> start = new TreeSet<>();
        for (long pos : at) {
            start.addAll(junctionsNear(near(pos)));
        }
        Set<Long> what = new HashSet<>();
        for (long pos : at) {
            what.add(pos);
        }
        show(JunctionLinks.built(lookup, start, what));
    }

    void removeBelt(long pos) {
        belts.remove(pos);
        graph.removeBelt(pos);
        around(pos);
    }

    /**
     * A junction as a player places it. It takes from the junction behind it and gives to the one ahead. At the other two sides
     * it stays apart, unless the way of the junction there leads to it.
     */
    void place(long pos, Direction behind, Direction ahead) {
        boolean onBelt = belts.remove(pos) != null;
        graph.removeBelt(pos);
        int junction = JunctionLinks.pack(JunctionRule.BALANCE);
        boolean besideCrossing = false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            Integer other = junctions.get(BlockPos.offset(pos, side));
            int join = side == behind ? JunctionLinks.IN : side == ahead ? JunctionLinks.OUT : JunctionLinks.fitting(lookup, pos, side);
            junction = JunctionLinks.withSet(junction, side, join);
            besideCrossing |= other != null && side != behind && side != ahead && JunctionLinks.rule(other) == JunctionRule.CROSSING;
        }
        put(pos, junction);
        built(pos);
        if (behind == ahead.getOpposite() && (linesMeet(junctions.get(pos)) || onBelt && besideCrossing)) {
            rule(pos, JunctionRule.CROSSING);
        }
    }

    /** On both axes one side in and one side out. */
    private static boolean linesMeet(int junction) {
        for (Direction side : new Direction[] {Direction.NORTH, Direction.EAST}) {
            int here = JunctionLinks.side(junction, side);
            if (here == JunctionLinks.FREE || JunctionLinks.side(junction, side.getOpposite()) != opposite(here)) {
                return false;
            }
        }
        return true;
    }

    static int opposite(int way) {
        return way == JunctionLinks.IN ? JunctionLinks.OUT : way == JunctionLinks.OUT ? JunctionLinks.IN : JunctionLinks.FREE;
    }

    /** Whoever sets it, a player, a structure or a command: what the new one says about a join counts for both. */
    void put(long pos, int junction) {
        junctions.put(pos, junction);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            JunctionLinks.setJoin(lookup, pos, side, JunctionLinks.set(junction, side), junctions::put);
        }
        graph.addJunction(pos);
        around(pos);
    }

    void removeJunction(long pos) {
        junctions.remove(pos);
        graph.removeJunction(pos);
        // belts beside it keep their shape, so the junction can be set again
        for (Direction side : Direction.Plane.HORIZONTAL) {
            Integer belt = belts.get(BlockPos.offset(pos, side));
            if (belt != null && BeltLinks.from(BlockPos.offset(pos, side), belt) == pos) {
                keeps.add(BlockPos.offset(pos, side));
            }
        }
        around(pos);
        keeps.clear();
    }

    void rule(long pos, JunctionRule rule) {
        junctions.put(pos, JunctionLinks.withRule(junctions.get(pos), rule));
        around(pos);
    }

    void first(long pos, boolean input, Direction side) {
        junctions.put(pos, JunctionLinks.withFirst(junctions.get(pos), input, side));
        around(pos);
    }

    /** The button between two junctions: gives, takes, apart. Through a lift only the first two. Not between two crossings. */
    boolean click(long pos, Direction side) {
        long other = JunctionLinks.joinedTo(lookup, pos, side);
        if (other == BeltGraph.NOWHERE || JunctionLinks.rule(junctions.get(pos)) == JunctionRule.CROSSING && JunctionLinks.rule(junctions.get(other)) == JunctionRule.CROSSING) {
            return false;
        }
        boolean touching = other == BlockPos.offset(pos, side);
        int now = JunctionLinks.side(junctions.get(pos), side);
        int next = now == JunctionLinks.OUT ? JunctionLinks.IN : now == JunctionLinks.IN && touching ? JunctionLinks.FREE : JunctionLinks.OUT;
        JunctionLinks.setJoin(lookup, pos, side, next, junctions::put);
        around(pos);
        return JunctionLinks.side(junctions.get(pos), side) == next;
    }

    /** With Shift: every join of the straight row gets the way that this one gets. */
    boolean clickRow(long pos, Direction side) {
        if (!click(pos, side)) {
            return false;
        }
        int way = JunctionLinks.side(junctions.get(pos), side);
        for (Direction along : new Direction[] {side, side.getOpposite()}) {
            for (long at = pos; junctions.containsKey(BlockPos.offset(at, along)); at = BlockPos.offset(at, along)) {
                JunctionLinks.setJoin(lookup, at, along, along == side ? way : opposite(way), junctions::put);
                around(at);
            }
        }
        return true;
    }

    void shredder(long pos, Direction mouth) {
        shredders.put(pos, mouth);
        graph.addJunction(pos);
        graph.setRoom(pos, 1);
        graph.addJunctionTaker(pos, pos, cargo -> !stopped.contains(pos) && shredded.add(cargo));
        around(pos);
    }

    void removeShredder(long pos) {
        shredders.remove(pos);
        graph.removeJunctionTaker(pos, pos);
        graph.removeJunction(pos);
        around(pos);
    }

    void lift(long bottom, int height, Direction bottomPort, Direction topPort) {
        for (int i = 0; i < height; i++) {
            LiftPart part = i == 0 ? LiftPart.INLET : i == height - 1 ? LiftPart.OUTLET : LiftPart.SHAFT;
            long at = BlockPos.offset(bottom, 0, i, 0);
            lifts.put(at, LiftLinks.pack(part, false, i == height - 1 ? topPort : bottomPort, bottomPort, BeltTier.SIMPLE));
            gate(at, part);
        }
        around(bottom);
        around(BlockPos.offset(bottom, 0, height - 1, 0));
    }

    void removeLift(long at) {
        long bottom = bottomOf(at);
        long top = topOf(at);
        for (long pos = bottom;; pos = BlockPos.offset(pos, Direction.UP)) {
            lifts.remove(pos);
            graph.removeGate(pos);
            graph.removeBelt(pos);
            if (pos == top) {
                break;
            }
        }
        changing.remove(bottom);
        around(bottom);
        around(top);
    }

    // ---- junctions

    /** Everything next to a change, one level up and down included. Belts and lifts first, they do not depend on junctions they lead to. */
    void around(long pos) {
        List<Long> near = near(pos);
        near.forEach(this::refresh);
        show(JunctionLinks.settle(lookup, junctionsNear(near)));
    }

    private static List<Long> near(long pos) {
        List<Long> near = new ArrayList<>();
        for (int up = -1; up <= 1; up++) {
            long level = BlockPos.offset(pos, 0, up, 0);
            near.add(level);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                near.add(BlockPos.offset(level, side));
            }
        }
        return near;
    }

    /** Those at the given positions, and those at the other end of lifts there. */
    private Set<Long> junctionsNear(List<Long> near) {
        Set<Long> found = new TreeSet<>();
        for (long at : near) {
            if (junctions.containsKey(at)) {
                found.add(at);
            }
            if (lifts.containsKey(at)) {
                for (long end : new long[] {bottomOf(at), topOf(at)}) {
                    long junction = JunctionLinks.junctionBeyond(lookup, end);
                    if (junction != BeltGraph.NOWHERE) {
                        found.add(junction);
                    }
                }
            }
        }
        return found;
    }

    private void show(Map<Long, Integer> changed) {
        junctions.putAll(changed);
        changed.forEach(this::show);
    }

    /** Applies the sides of a junction to the simulation and to lifts beside it. */
    private void show(long pos, int junction) {
        updates++;
        List<Long> targets = new ArrayList<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            long beside = BlockPos.offset(pos, side);
            boolean takes = junctions.containsKey(beside) && JunctionLinks.side(junctions.get(beside), side.getOpposite()) == JunctionLinks.IN
                    || shredders.get(beside) == side.getOpposite();
            if (JunctionLinks.side(junction, side) == JunctionLinks.OUT && takes) {
                targets.add(beside);
            }
            if (lifts.containsKey(beside)) {
                changing.add(bottomOf(beside));
            }
        }
        graph.setLinks(pos, targets.stream().mapToLong(Long::longValue).toArray());
        Set<Long> last = new HashSet<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (JunctionLinks.last(lookup, pos, side)) {
                last.add(BlockPos.offset(pos, side));
            }
        }
        graph.setLast(pos, last);
        graph.setRule(pos, JunctionLinks.rule(junction), key(pos, JunctionLinks.first(lookup, pos, true)), key(pos, JunctionLinks.first(lookup, pos, false)));
        graph.setFiltering(pos, JunctionLinks.filtering(junction));
    }

    private static long key(long pos, Direction side) {
        return side == null ? BeltGraph.NOWHERE : BlockPos.offset(pos, side);
    }

    // ---- belts

    private void refresh(long pos) {
        Integer lift = lifts.get(pos);
        if (lift != null) {
            changing.add(bottomOf(pos));
            linkLift(pos, lift);
            return;
        }
        Integer belt = belts.get(pos);
        if (belt == null) {
            return;
        }
        boolean reshaped = false;
        if (!BeltLinks.shape(belt).isRamp() && !keeps.contains(pos)) {
            BeltShape shape = BeltLinks.levelShape(lookup, pos, BeltLinks.facing(belt), BeltLinks.shape(belt));
            if (shape != BeltLinks.shape(belt)) {
                belt = BeltLinks.pack(BeltLinks.facing(belt), shape, BeltLinks.tier(belt));
                belts.put(pos, belt);
                reshaped = true;
            }
        }
        link(pos, belt);
        if (reshaped) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                for (int down = 0; down < 2; down++) {
                    long beside = BlockPos.offset(BlockPos.offset(pos, side), 0, -down, 0);
                    if (belts.containsKey(beside)) {
                        link(beside, belts.get(beside));
                    } else if (lifts.containsKey(beside)) {
                        linkLift(beside, lifts.get(beside));
                    }
                }
            }
        }
    }

    private void link(long pos, int belt) {
        graph.setBelt(pos, unlessStanding(BeltLinks.next(lookup, pos, belt)), BeltLinks.from(lookup, pos, belt), BeltLinks.tier(belt).speed(), BeltLinks.length(belt));
    }

    // ---- lifts, as in BeltStore

    private void gate(long position, LiftPart part) {
        if (part != LiftPart.SHAFT) {
            graph.addGate(position, part == LiftPart.INLET);
        }
    }

    long bottomOf(long at) {
        while (part(at) != 0 && lifts.containsKey(BlockPos.offset(at, Direction.DOWN)) && part(BlockPos.offset(at, Direction.DOWN)) != 2) {
            at = BlockPos.offset(at, Direction.DOWN);
        }
        return at;
    }

    long topOf(long at) {
        while (part(at) != 2 && lifts.containsKey(BlockPos.offset(at, Direction.UP)) && part(BlockPos.offset(at, Direction.UP)) != 0) {
            at = BlockPos.offset(at, Direction.UP);
        }
        return at;
    }

    /** 0 for the bottom end, 2 for the top end. */
    private int part(long at) {
        int lift = lifts.get(at);
        LiftPart part = LiftLinks.part(lift);
        return part == LiftPart.SHAFT ? 1 : (part == LiftPart.INLET) != LiftLinks.down(lift) ? 0 : 2;
    }

    private void linkLift(long position, int lift) {
        LiftPart part = LiftLinks.part(lift);
        long next = part == LiftPart.OUTLET ? unlessStanding(BeltLinks.next(lookup, position, LiftLinks.asBelt(lift))) : LiftLinks.ahead(position, lift);
        long from = part == LiftPart.INLET ? given(input(position, lift), LiftLinks.port(lift)) : LiftLinks.behind(position, lift);
        graph.setBelt(position, next, from, LiftLinks.speed(lift));
    }

    /** A junction only counts if it has an output there, otherwise it would push a package into a lift that stands. A shredder never does. */
    private long given(long from, Direction port) {
        boolean nothing = shredders.containsKey(from) || junctions.containsKey(from) && !BeltLinks.junctionGivesTo(lookup, from, port.getOpposite());
        return nothing ? BeltGraph.NOWHERE : from;
    }

    private long unlessStanding(long next) {
        int lift = next == BeltGraph.NOWHERE ? BeltLinks.NONE : lookup.liftAt(next);
        return lift != BeltLinks.NONE && !LiftLinks.running(lift) ? BeltGraph.NOWHERE : next;
    }

    private boolean takesAway(long position, int lift) {
        return BeltLinks.next(lookup, position, BeltLinks.pack(LiftLinks.port(lift), BeltShape.STRAIGHT, LiftLinks.tier(lift))) != BeltGraph.NOWHERE;
    }

    private long input(long position, int lift) {
        Direction side = LiftLinks.port(lift);
        long port = BlockPos.offset(position, side);
        long below = BlockPos.offset(port, Direction.DOWN);
        int belt = lookup.beltAt(below);
        return belt != BeltLinks.NONE && BeltLinks.shape(belt) == BeltShape.RAMP_UP && BeltLinks.facing(belt) == side.getOpposite() ? below : port;
    }

    private boolean feeds(long position, int lift) {
        Direction side = LiftLinks.port(lift);
        long from = input(position, lift);
        int belt = lookup.beltAt(from);
        if (belt != BeltLinks.NONE) {
            return from != BlockPos.offset(position, side) || BeltLinks.facing(belt) == side.getOpposite() && BeltLinks.shape(belt) != BeltShape.RAMP_UP;
        }
        int outlet = lookup.liftAt(from);
        if (outlet != BeltLinks.NONE) {
            return LiftLinks.part(outlet) == LiftPart.OUTLET && LiftLinks.port(outlet) == side.getOpposite();
        }
        return BeltLinks.junctionGivesTo(lookup, from, side.getOpposite());
    }

    private BeltTier feederTier(long position, int lift) {
        int belt = lookup.beltAt(input(position, lift));
        return belt != BeltLinks.NONE ? BeltLinks.tier(belt) : LiftLinks.tier(lift);
    }

    private record Motion(boolean running, boolean down, BeltTier tier) {
    }

    private Motion wanted(long bottom, long top) {
        int first = lifts.get(bottom);
        int last = lifts.get(top);
        boolean fromBottom = feeds(bottom, first);
        boolean fromTop = feeds(top, last);
        boolean up = fromBottom && !fromTop && takesAway(top, last);
        boolean down = fromTop && !fromBottom && takesAway(bottom, first);
        if (!up && !down) {
            boolean bottomFree = !lifts.containsKey(BlockPos.offset(bottom, LiftLinks.port(first)));
            boolean topFree = !lifts.containsKey(BlockPos.offset(top, LiftLinks.port(last)));
            boolean saysUp = bottomFree && fromBottom || topFree && takesAway(top, last);
            boolean saysDown = topFree && fromTop || bottomFree && takesAway(bottom, first);
            return new Motion(false, saysUp != saysDown ? saysDown : LiftLinks.down(first), BeltTier.SIMPLE);
        }
        long inlet = down ? top : bottom;
        return new Motion(true, down, feederTier(inlet, lifts.get(inlet)));
    }

    /** As settle in BeltStore. Returns whether the lift is as wanted. */
    private boolean settle(long bottom) {
        if (!lifts.containsKey(bottom)) {
            return true;
        }
        long top = topOf(bottom);
        int first = lifts.get(bottom);
        Motion wanted = wanted(bottom, top);
        if (wanted.running() == LiftLinks.running(first) && wanted.down() == LiftLinks.down(first)) {
            if (!wanted.running() || wanted.tier() == LiftLinks.tier(first)) {
                return true;
            }
            if (graph.chainPhase(LiftLinks.down(first) ? top : bottom) % wanted.tier().speed() != 0) {
                return false;
            }
            apply(bottom, top, true, wanted.down(), wanted.tier());
            return true;
        }
        if (!LiftLinks.running(first) && !wanted.running()) {
            apply(bottom, top, false, wanted.down(), BeltTier.SIMPLE);
            return true;
        }
        if (graph.chainPhase(LiftLinks.down(first) ? top : bottom) != 0) {
            return false;
        }
        if (LiftLinks.running(first)) {
            apply(bottom, top, false, wanted.down(), BeltTier.SIMPLE);
            return !wanted.running();
        }
        apply(bottom, top, true, wanted.down(), wanted.tier());
        return true;
    }

    private void apply(long bottom, long top, boolean running, boolean down, BeltTier tier) {
        for (long at = bottom;; at = BlockPos.offset(at, Direction.UP)) {
            int here = lifts.get(at);
            LiftPart part = at == bottom ? LiftPart.bottom(down) : at == top ? LiftPart.top(down) : LiftPart.SHAFT;
            if (!running) {
                graph.removeGate(at);
                graph.removeBelt(at);
            } else if (part != LiftLinks.part(here)) {
                graph.removeGate(at);
            }
            here = LiftLinks.withMotion(LiftLinks.withPlace(here, part, down), tier, running);
            lifts.put(at, here);
            linkLift(at, here);
            gate(at, part);
            if (at == top) {
                break;
            }
        }
        around(bottom);
        around(top);
    }

    void tick() {
        for (long bottom : new ArrayList<>(changing)) {
            if (settle(bottom)) {
                changing.remove(bottom);
            }
        }
        graph.tick();
    }
}
