package com.skottie.justbelts.conveyor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.JunctionRule;
import com.skottie.linecore.Peek;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Builds and changes random worlds around a few junctions and checks the side rules after every step. */
final class SideLab {
    static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    static final Map<String, Integer> fails = new TreeMap<>();
    static final Map<String, String> first = new TreeMap<>();
    static int seed;

    static void fail(String what, String where) {
        fails.merge(what, 1, Integer::sum);
        first.putIfAbsent(what, "seed " + seed + ": " + where);
    }

    static String name(long pos) {
        return BlockPos.getX(pos) + " " + BlockPos.getY(pos) + " " + BlockPos.getZ(pos);
    }

    /** Returns what went wrong, with the first seed for each. */
    static Map<String, String> play(int worlds) {
        fails.clear();
        first.clear();
        for (seed = 1; seed <= worlds; seed++) {
            Random random = new Random(seed);
            SideWorld world = new SideWorld();
            // three by three, two levels, room around it
            for (int step = 0; step < 14; step++) {
                String did = change(world, random);
                check(world, did);
                if (step % 5 == 4) {
                    run(world, 60, false);
                }
            }
            run(world, 300, true);
        }
        Map<String, String> failed = new TreeMap<>();
        fails.forEach((what, count) -> failed.put(what, count + " times, first " + first.get(what)));
        return failed;
    }

    static long any(Random random) {
        return BlockPos.asLong(random.nextInt(4), 64 + (random.nextInt(4) == 0 ? 1 : 0), random.nextInt(4));
    }

    static Direction side(Random random) {
        return SIDES[random.nextInt(4)];
    }

    static String change(SideWorld world, Random random) {
        long pos = any(random);
        switch (random.nextInt(14)) {
            case 0, 1, 2, 3 -> {
                if (world.empty(pos)) {
                    BeltShape shape = random.nextInt(4) > 0 ? BeltShape.STRAIGHT : BeltShape.values()[random.nextInt(5)];
                    Direction facing = side(random);
                    world.belt(pos, facing, shape, BeltTier.values()[random.nextInt(BeltTier.values().length)]);
                    world.built(pos);
                    // as laid by a route: a curve is fed or starts at a junction, but any may be left over
                    return "belt " + name(pos) + " " + facing + " " + shape;
                }
            }
            case 4, 5, 6, 7 -> {
                if (world.empty(pos)) {
                    Direction look = side(random);
                    world.place(pos, look.getOpposite(), look);
                    return "junction " + name(pos) + " looking " + look;
                }
                Integer belt = world.belts.get(pos);
                if (belt != null && !BeltLinks.shape(belt).isRamp()) {
                    long from = BeltLinks.from(pos, belt);
                    Direction behind = Arrays.stream(SIDES).filter(side -> BlockPos.offset(pos, side) == from).findFirst().orElseThrow();
                    Set<Long> before = new TreeSet<>(world.junctions.keySet());
                    world.place(pos, behind, BeltLinks.facing(belt));
                    if (before.contains(from) && JunctionLinks.side(world.junctions.get(pos), behind) == JunctionLinks.FREE
                            && JunctionLinks.rule(world.junctions.get(from)) != JunctionRule.CROSSING) {
                        fail("a junction set onto a belt lost its way", "junction " + name(pos));
                    }
                    return "junction onto belt " + name(pos);
                }
            }
            case 8 -> {
                if (!world.junctions.isEmpty()) {
                    long at = pick(world.junctions.keySet(), random);
                    JunctionRule was = JunctionLinks.rule(world.junctions.get(at));
                    Map<Long, Integer> before = new TreeMap<>(world.junctions);
                    JunctionRule rule = JunctionRule.values()[random.nextInt(3)];
                    world.rule(at, rule);
                    if (random.nextInt(3) == 0) {
                        world.rule(at, was);
                        if (!before.equals(world.junctions)) {
                            fail("a rule and back changes something", "junction " + name(at) + " " + was + " " + rule);
                        }
                    }
                    return "rule " + name(at) + " " + rule;
                }
            }
            case 9 -> {
                if (!world.junctions.isEmpty()) {
                    long at = pick(world.junctions.keySet(), random);
                    Direction side = side(random);
                    long other = JunctionLinks.joinedTo(world.lookup, at, side);
                    boolean both = other != BeltGraph.NOWHERE;
                    boolean lanes = both && JunctionLinks.rule(world.junctions.get(at)) == JunctionRule.CROSSING
                            && JunctionLinks.rule(world.junctions.get(other)) == JunctionRule.CROSSING;
                    if (both && !lanes && !world.click(at, side)) {
                        fail("a button that does nothing", "junction " + name(at) + " " + side);
                    }
                    return "click " + name(at) + " " + side;
                }
            }
            case 10 -> {
                int height = 2 + random.nextInt(2);
                boolean free = true;
                for (int i = 0; i < height; i++) {
                    free &= world.empty(BlockPos.offset(pos, 0, i, 0));
                }
                // no lift directly on another one
                free &= !world.lifts.containsKey(BlockPos.offset(pos, Direction.DOWN)) && !world.lifts.containsKey(BlockPos.offset(pos, 0, height, 0));
                if (free) {
                    world.lift(pos, height, side(random), side(random));
                    world.built(pos, BlockPos.offset(pos, 0, height - 1, 0));
                    return "lift " + name(pos) + " height " + height;
                }
            }
            case 11 -> {
                if (world.empty(pos)) {
                    Direction mouth = side(random);
                    world.shredder(pos, mouth);
                    world.built(pos);
                    return "shredder " + name(pos) + " " + mouth;
                }
            }
            default -> {
                if (world.belts.containsKey(pos)) {
                    world.removeBelt(pos);
                } else if (world.junctions.containsKey(pos)) {
                    world.removeJunction(pos);
                } else if (world.lifts.containsKey(pos)) {
                    world.removeLift(pos);
                } else if (world.shredders.containsKey(pos)) {
                    world.removeShredder(pos);
                }
                return "removed " + name(pos);
            }
        }
        return "nothing";
    }

    static long pick(Set<Long> from, Random random) {
        return new ArrayList<>(from).get(random.nextInt(from.size()));
    }

    static void check(SideWorld world, String did) {
        // the same as if everything was worked out anew
        Map<Long, Integer> anew = JunctionLinks.settle(world.lookup, world.junctions.keySet());
        if (!anew.equals(world.junctions)) {
            fail("a change did not reach every junction", did);
        }
        for (long pos : world.junctions.keySet()) {
            int junction = world.junctions.get(pos);
            Set<Long> ins = new TreeSet<>();
            Set<Long> outs = new TreeSet<>();
            boolean lift = false;
            for (Direction side : SIDES) {
                long beside = BlockPos.offset(pos, side);
                int now = JunctionLinks.side(junction, side);
                int leads = BeltLinks.leads(world.lookup, pos, side);
                if (leads != JunctionLinks.FREE && leads != now) {
                    fail("a belt does not decide about its side", did + ", junction " + name(pos) + " " + side);
                }
                // a ramp one block lower decides about their side, then this one follows only if the join goes the same way
                int theirs = BeltLinks.leads(world.lookup, beside, side.getOpposite());
                boolean other = theirs != JunctionLinks.FREE && world.junctions.containsKey(beside)
                        && (JunctionLinks.join(junction, side) != SideWorld.opposite(theirs) || JunctionLinks.join(world.junctions.get(beside), side.getOpposite()) != theirs);
                if (leads == JunctionLinks.FREE && world.junctions.containsKey(beside)
                        && now != (other ? JunctionLinks.FREE : SideWorld.opposite(JunctionLinks.side(world.junctions.get(beside), side.getOpposite())))) {
                    fail("two touching sides do not fit", did + ", junction " + name(pos) + " " + side);
                }
                if (leads == JunctionLinks.FREE && world.empty(beside) && now != JunctionLinks.FREE) {
                    fail("a side without anything is not free", did + ", junction " + name(pos) + " " + side);
                }
                lift |= world.lifts.containsKey(beside) && leads == JunctionLinks.FREE;
                if (now == JunctionLinks.IN) {
                    ins.add(beside);
                } else if (now == JunctionLinks.OUT) {
                    outs.add(beside);
                }
            }
            if (!lift && (!Peek.inputs(world.graph, pos).equals(ins) || !Peek.outputs(world.graph, pos).equals(outs))) {
                fail("the simulation uses other sides", did + ", junction " + name(pos) + " in " + ins.size() + " but " + Peek.inputs(world.graph, pos).size() + ", out " + outs.size()
                        + " but " + Peek.outputs(world.graph, pos).size());
            }
        }
    }

    static int number;

    /** Fills every belt that nothing leads into, empties every belt that leads nowhere, and counts. */
    static long run(SideWorld world, int ticks, boolean last) {
        Set<Long> starts = new TreeSet<>();
        Map<Long, BeltGraph.Taker> ends = new TreeMap<>();
        long[] got = {0};
        for (Map.Entry<Long, Integer> belt : world.belts.entrySet()) {
            if (BeltLinks.next(world.lookup, belt.getKey(), belt.getValue()) == BeltGraph.NOWHERE) {
                ends.put(belt.getKey(), cargo -> ++got[0] > 0);
            } else {
                starts.add(belt.getKey());
            }
        }
        int inside = count(world);
        int gone = world.lost.size() + world.shredded.size();
        starts.forEach(world.graph::addEdgeFeedPoint);
        ends.forEach(world.graph::addEdgeTaker);
        int fed = 0;
        for (int tick = 0; tick < ticks; tick++) {
            for (long start : starts) {
                fed += world.graph.feed(start, number) ? 1 : 0;
                number = (number + 1) % 1_000_000;
            }
            world.tick();
        }
        if (last) {
            // no more goods: whatever still has a way out has to leave
            for (int tick = 0; tick < 3000; tick++) {
                world.tick();
            }
            new WayOut(world).check();
        }
        int now = count(world);
        if (inside + fed != now + got[0] + world.lost.size() + world.shredded.size() - gone) {
            fail("packages went missing or came from nowhere", inside + " and " + fed + " fed, " + now + " inside, " + got[0] + " arrived");
        }
        starts.forEach(world.graph::removeFeedPoint);
        ends.forEach(world.graph::removeTaker);
        return got[0];
    }

    /** What becomes of a package once no more goods come. */
    private enum Fate { LEAVES, CIRCLES, STANDS }

    /** Follows every belt, junction and running lift to see whether packages there can still leave. */
    private static final class WayOut {
        private final SideWorld world;
        private final Map<String, Fate> known = new HashMap<>();

        WayOut(SideWorld world) {
            this.world = world;
        }

        void check() {
            Set<Long> waiting = new TreeSet<>();
            world.graph.forEachCargo((pos, distance, cargo) -> waiting.add(pos));
            for (long pos : waiting) {
                if (world.belts.containsKey(pos) && fate(pos, null) == Fate.LEAVES) {
                    fail("a package stays although there is a way out", "belt " + name(pos));
                }
            }
            for (long pos : world.junctions.keySet()) {
                if (world.graph.buffered(pos) > 0 && fate(pos, null) == Fate.LEAVES) {
                    fail("a package stays inside although there is a way out", "junction " + name(pos));
                }
            }
        }

        private Fate fate(long pos, Direction cameIn) {
            String key = pos + " " + cameIn;
            Fate before = known.get(key);
            if (before != null) {
                return before;
            }
            known.put(key, Fate.CIRCLES);
            Fate fate = step(pos, cameIn);
            known.put(key, fate);
            return fate;
        }

        private Fate step(long pos, Direction cameIn) {
            if (world.shredders.containsKey(pos)) {
                return Fate.LEAVES;
            }
            Integer belt = world.belts.get(pos);
            if (belt != null) {
                long next = BeltLinks.next(world.lookup, pos, belt);
                return next == BeltGraph.NOWHERE ? Fate.LEAVES : fate(next, BeltLinks.facing(belt).getOpposite());
            }
            Integer lift = world.lifts.get(pos);
            if (lift != null) {
                if (!LiftLinks.running(lift)) {
                    return Fate.STANDS;
                }
                long end = LiftLinks.part(lift) == LiftPart.OUTLET ? pos : world.lookup.otherLiftEnd(pos);
                long next = BeltLinks.next(world.lookup, end, LiftLinks.asBelt(world.lifts.get(end)));
                return next == BeltGraph.NOWHERE ? Fate.STANDS : fate(next, LiftLinks.port(world.lifts.get(end)).getOpposite());
            }
            // the second outputs only get packages while the first ones stand
            Fate first = outputs(pos, cameIn, 1);
            return first != Fate.STANDS ? first : outputs(pos, cameIn, 2);
        }

        private Fate outputs(long pos, Direction cameIn, int number) {
            int junction = world.junctions.get(pos);
            Fate best = Fate.STANDS;
            for (Direction side : SIDES) {
                boolean allowed = JunctionLinks.rule(junction) != JunctionRule.CROSSING || cameIn == side.getOpposite();
                if (!allowed || JunctionLinks.side(junction, side) != JunctionLinks.OUT || JunctionLinks.number(world.lookup, pos, side) != number) {
                    continue;
                }
                long beside = BlockPos.offset(pos, side);
                long below = BlockPos.offset(beside, Direction.DOWN);
                Fate fate = Fate.STANDS;
                if (world.belts.containsKey(beside) && BeltLinks.from(world.lookup, beside, world.belts.get(beside)) == pos) {
                    fate = fate(beside, side.getOpposite());
                } else if (world.belts.containsKey(below) && BeltLinks.from(world.lookup, below, world.belts.get(below)) == pos) {
                    fate = fate(below, side.getOpposite());
                } else if (!world.empty(beside)) {
                    fate = fate(beside, side.getOpposite());
                }
                if (fate.ordinal() < best.ordinal()) {
                    best = fate;
                }
            }
            return best;
        }
    }

    static int count(SideWorld world) {
        int[] count = {Peek.gates(world.graph)};
        world.graph.forEachCargo((pos, distance, cargo) -> count[0]++);
        for (long pos : world.junctions.keySet()) {
            count[0] += world.graph.buffered(pos);
        }
        for (long pos : world.shredders.keySet()) {
            count[0] += world.graph.buffered(pos);
        }
        return count[0];
    }
}
