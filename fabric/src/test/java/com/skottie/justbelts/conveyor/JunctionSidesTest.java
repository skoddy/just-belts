package com.skottie.justbelts.conveyor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.JunctionRule;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import org.junit.jupiter.api.Test;

import static net.minecraft.core.Direction.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What players build, step by step, and what has to arrive where. */
class JunctionSidesTest {
    static final Direction[] SIDES = {NORTH, EAST, SOUTH, WEST};

    static final class Scene {
        final SideWorld w = new SideWorld();
        final Map<Long, String> feeds = new TreeMap<>();
        final Map<Integer, String> kinds = new HashMap<>();
        final Map<String, Map<String, Integer>> got = new TreeMap<>();
        int number;

        static long at(int x, int z) {
            return at(x, 64, z);
        }

        static long at(int x, int y, int z) {
            return BlockPos.asLong(x, y, z);
        }

        /** Belts one after the other, as a player lays them. */
        Scene line(long from, Direction way, int length) {
            long at = from;
            long[] laid = new long[length];
            for (int i = 0; i < length; i++) {
                laid[i] = at;
                w.belt(at, way, BeltShape.STRAIGHT, BeltTier.RAPID);
                at = BlockPos.offset(at, way);
            }
            w.built(laid);
            return this;
        }

        Scene line(int x, int z, Direction way, int length) {
            return line(at(x, z), way, length);
        }

        /** Onto a belt along that belt, otherwise in the direction the player looks. */
        Scene junction(int x, int z, Direction look) {
            return junction(at(x, z), look);
        }

        Scene junction(long pos, Direction look) {
            Integer belt = w.belts.get(pos);
            if (belt == null) {
                w.place(pos, look.getOpposite(), look);
            } else {
                long from = BeltLinks.from(pos, belt);
                w.place(pos, Arrays.stream(SIDES).filter(side -> BlockPos.offset(pos, side) == from).findFirst().orElseThrow(), BeltLinks.facing(belt));
            }
            return this;
        }

        Scene rule(int x, int z, JunctionRule rule) {
            w.rule(at(x, z), rule);
            return this;
        }

        /** Shows that a side is reached: "in", "out" or "free". */
        String side(int x, int z, Direction side) {
            return new String[] {"free", "in", "out"}[JunctionLinks.side(w.junctions.get(at(x, z)), side)];
        }

        JunctionRule rule(int x, int z) {
            return JunctionLinks.rule(w.junctions.get(at(x, z)));
        }

        Scene feed(long pos, String kind) {
            w.graph.addEdgeFeedPoint(pos);
            feeds.put(pos, kind);
            return this;
        }

        Scene feed(int x, int z, String kind) {
            return feed(at(x, z), kind);
        }

        Scene end(long pos, String name) {
            got.put(name, new TreeMap<>());
            w.graph.addEdgeTaker(pos, cargo -> got.get(name).merge(kinds.get(cargo), 1, Integer::sum) > 0);
            return this;
        }

        Scene end(int x, int z, String name) {
            return end(at(x, z), name);
        }

        Scene run(int ticks, int every) {
            for (int tick = 0; tick < ticks; tick++) {
                if (tick % every == 0) {
                    feeds.forEach((pos, kind) -> {
                        if (w.graph.feed(pos, number)) {
                            kinds.put(number++, kind);
                        }
                    });
                }
                w.tick();
            }
            return this;
        }

        int got(String name, String kind) {
            return got.get(name).getOrDefault(kind, 0);
        }

        boolean only(String name, String kind) {
            return got.get(name).keySet().equals(Set.of(kind)) && got(name, kind) > 50;
        }
    }

    private static void check(String what, boolean ok, Object seen) {
        assertTrue(ok, () -> what + ": " + seen);
    }

    /** Builds and changes small worlds at random and checks the rules after every step. */
    @Test
    void anyWorldKeepsTheRules() {
        assertEquals(Map.of(), SideLab.play(5000));
    }

    /** The basics need no setting: splitter, merger, balancer. */
    @Test
    void basics() {
        Scene s = new Scene().line(-4, 0, EAST, 9).junction(0, 0, EAST).line(0, 1, SOUTH, 4).line(0, -1, NORTH, 4)
                .feed(-4, 0, "x").end(4, 0, "e").end(0, 4, "s").end(0, -4, "n").run(2000, 1);
        check("splitter", Math.abs(s.got("e", "x") - s.got("s", "x")) < 3 && Math.abs(s.got("e", "x") - s.got("n", "x")) < 3 && s.got("e", "x") > 50, s.got);
        Scene m = new Scene().line(-4, 0, EAST, 9).junction(0, 0, EAST).line(0, 4, NORTH, 4).line(0, -4, SOUTH, 4)
                .feed(-4, 0, "w").feed(0, 4, "s").feed(0, -4, "n").end(4, 0, "e").run(3000, 1);
        check("merger", Math.abs(m.got("e", "w") - m.got("e", "s")) < 3 && Math.abs(m.got("e", "w") - m.got("e", "n")) < 3 && m.got("e", "w") > 50, m.got);
        Scene b = new Scene().line(-4, 0, EAST, 9).junction(0, 0, EAST).line(0, 4, NORTH, 4).line(0, -1, NORTH, 4)
                .feed(-4, 0, "w").feed(0, 4, "s").end(4, 0, "e").end(0, -4, "n");
        b.rule(0, 0, JunctionRule.BALANCE);
        b.run(3000, 1);
        check("balancer", Math.abs(b.got("e", "w") - b.got("e", "s")) < 5 && Math.abs(b.got("n", "w") - b.got("n", "s")) < 5 && b.got("e", "w") > 50, b.got);
    }

    /** Junctions on lines side by side never mix them. */
    @Test
    void sideBySide() {
        for (boolean belts : new boolean[] {true, false}) {
            Scene s = new Scene();
            for (int z = 0; z < 3; z++) {
                if (belts) {
                    s.line(-4, z, EAST, 9).junction(0, z, NORTH);
                } else {
                    s.junction(0, z, EAST).line(-4, z, EAST, 4).line(1, z, EAST, 4);
                }
                s.feed(-4, z, "kind" + z).end(4, z, "end" + z);
            }
            s.run(3000, 8);
            for (int z = 0; z < 3; z++) {
                check("line " + z + (belts ? ", junctions onto belts" : ", junctions first"), s.only("end" + z, "kind" + z), s.got);
            }
        }
    }

    /** A button joins two of them, and takes them apart again. */
    @Test
    void button() {
        Scene s = new Scene().line(-4, 0, EAST, 9).junction(0, 0, EAST).line(-4, 1, EAST, 9).junction(0, 1, EAST)
                .feed(-4, 0, "a").feed(-4, 1, "b").end(4, 0, "A").end(4, 1, "B");
        check("apart", s.side(0, 0, SOUTH).equals("free") && s.side(0, 1, NORTH).equals("free"), s.side(0, 0, SOUTH));
        s.w.click(Scene.at(0, 0), SOUTH);
        check("gives", s.side(0, 0, SOUTH).equals("out") && s.side(0, 1, NORTH).equals("in"), s.side(0, 0, SOUTH));
        s.run(2000, 8);
        check("mixed now", s.got("B", "a") > 50 && s.got("A", "b") == 0, s.got);
        s.w.click(Scene.at(0, 0), SOUTH);
        check("takes", s.side(0, 0, SOUTH).equals("in") && s.side(0, 1, NORTH).equals("out"), s.side(0, 0, SOUTH));
        s.w.click(Scene.at(0, 0), SOUTH);
        check("apart again", s.side(0, 0, SOUTH).equals("free") && s.side(0, 1, NORTH).equals("free"), s.side(0, 0, SOUTH));
    }

    /** A row of junctions set before the belts runs in both directions. */
    @Test
    void rowFirst() {
        for (Direction way : SIDES) {
            for (Direction look : new Direction[] {way, way.getOpposite()}) {
                for (JunctionRule rule : JunctionRule.values()) {
                    for (boolean endFirst : new boolean[] {true, false}) {
                        Scene s = new Scene();
                        long first = Scene.at(0, 0);
                        long[] row = {first, BlockPos.offset(first, way), BlockPos.offset(BlockPos.offset(first, way), way)};
                        for (int i = 0; i < 3; i++) {
                            // the player walks along in the direction of the look
                            long at = row[look == way ? i : 2 - i];
                            s.junction(at, look);
                            s.w.rule(at, rule);
                        }
                        long start = BlockPos.offset(first, way.getOpposite().getStepX() * 4, 0, way.getOpposite().getStepZ() * 4);
                        long after = BlockPos.offset(row[2], way);
                        if (endFirst) {
                            s.line(after, way, 4).line(start, way, 4);
                        } else {
                            s.line(start, way, 4).line(after, way, 4);
                        }
                        s.feed(start, "x").end(BlockPos.offset(after, way.getStepX() * 3, 0, way.getStepZ() * 3), "end").run(600, 1);
                        check("to " + way + " set looking " + look + " as " + rule, s.got("end", "x") > 50, s.got);
                    }
                }
            }
        }
    }

    static final int[][] ORDERS = {{0, 1, 2, 3}, {3, 2, 1, 0}, {1, 3, 0, 2}, {2, 0, 3, 1}, {1, 0, 2, 3}, {2, 3, 1, 0}};

    /** One belt in at the start of a row of three, one out at each. */
    @Test
    void handsOut() {
        for (Direction look : new Direction[] {EAST, WEST}) {
            for (int[] order : ORDERS) {
                Scene s = new Scene();
                for (int i = 0; i < 3; i++) {
                    s.junction(look == EAST ? i : 2 - i, 0, look);
                }
                for (int step : order) {
                    if (step == 3) {
                        s.line(-4, 0, EAST, 4);
                    } else {
                        s.line(step, 1, SOUTH, 4).end(step, 4, "s" + step);
                    }
                }
                s.feed(-4, 0, "x").run(2000, 1);
                check("set looking " + look + " belts " + Arrays.toString(order), s.got.values().stream().allMatch(kinds -> kinds.getOrDefault("x", 0) > 30), s.got);
            }
        }
    }

    /** One belt in at each of three, one out at the end of the row. */
    @Test
    void collects() {
        for (Direction look : new Direction[] {EAST, WEST}) {
            for (int[] order : ORDERS) {
                Scene s = new Scene();
                for (int i = 0; i < 3; i++) {
                    s.junction(look == EAST ? i : 2 - i, 0, look);
                }
                for (int step : order) {
                    if (step == 3) {
                        s.line(3, 0, EAST, 4).end(6, 0, "e");
                    } else {
                        s.line(step, -4, SOUTH, 4).feed(step, -4, "from" + step);
                    }
                }
                s.run(3000, 1);
                check("set looking " + look + " belts " + Arrays.toString(order), s.got.get("e").size() == 3 && s.got.get("e").values().stream().allMatch(n -> n > 30), s.got);
            }
        }
    }

    /** Two junctions that touch, each with its own belts. The first one loses its belt for a while. */
    @Test
    void missingBelt() {
        Scene s = new Scene().line(-4, 0, EAST, 4).junction(0, 0, EAST).junction(1, 0, EAST).line(0, 1, SOUTH, 4).line(1, 1, SOUTH, 4).line(1, -4, SOUTH, 4)
                .feed(-4, 0, "iron").feed(1, -4, "gold").end(0, 4, "s0").end(1, 4, "s1").run(1000, 1);
        check("before", s.got("s0", "gold") == 0 && s.got("s0", "iron") > 50 && s.got("s1", "gold") > 50, s.got);
        s.w.removeBelt(Scene.at(-1, 0));
        s.run(1000, 1);
        check("while it is missing", s.got("s0", "gold") == 0, s.got);
        s.line(2, 1, NORTH, 3).run(300, 1);
        check("while a belt is laid past it", s.got("s0", "gold") == 0, s.got);
        s.w.removeBelt(Scene.at(2, 0));
        s.line(2, 0, EAST, 1).run(300, 1);
        check("while it gets another exit", s.got("s0", "gold") == 0, s.got);
        s.w.removeBelt(Scene.at(2, 0));
        int iron = s.got("s0", "iron");
        s.line(-1, 0, EAST, 1).run(1000, 1);
        check("and after", s.got("s0", "gold") == 0 && s.got("s0", "iron") > iron + 50, s.got);
        // a row that got its way from the belts keeps it when a side belt joins later
        Scene row = new Scene().junction(0, 0, EAST).junction(1, 0, EAST).junction(2, 0, EAST).line(6, 0, WEST, 4).line(-1, 0, WEST, 4)
                .feed(6, 0, "main").end(-4, 0, "w").run(500, 1).line(0, -4, SOUTH, 4).feed(0, -4, "side").run(2000, 1).line(2, 1, SOUTH, 4).end(2, 4, "s").run(2000, 1);
        check("side belts later", row.got("w", "main") > 200 && row.got("w", "side") > 100 && row.got("s", "main") > 50 && row.got("s", "side") == 0, row.got);
    }

    /** Two junctions set side by side in a row, with every set of up to five belts in every order. */
    @Test
    void anyOrder() {
        record Belt(int x, Direction side, boolean in) {
        }
        List<Belt> spots = new ArrayList<>();
        for (int x = 0; x < 2; x++) {
            for (Direction side : new Direction[] {x == 0 ? WEST : EAST, NORTH, SOUTH}) {
                spots.add(new Belt(x, side, true));
            }
        }
        int sets = 0;
        for (int code = 0; code < 729; code++) {
            List<Belt> belts = new ArrayList<>();
            for (int spot = 0, rest = code; spot < 6; spot++, rest /= 3) {
                if (rest % 3 > 0) {
                    belts.add(new Belt(spots.get(spot).x, spots.get(spot).side, rest % 3 == 1));
                }
            }
            if (belts.size() > 5 || belts.stream().allMatch(Belt::in) || belts.stream().noneMatch(Belt::in)) {
                continue;
            }
            sets++;
            for (Direction look : new Direction[] {EAST, WEST}) {
                Set<String> results = new TreeSet<>();
                for (List<Belt> order : orders(belts)) {
                    Scene s = new Scene().junction(look == EAST ? 0 : 1, 0, look).junction(look == EAST ? 1 : 0, 0, look);
                    for (Belt belt : order) {
                        long at = BlockPos.offset(Scene.at(belt.x, 0), belt.side);
                        s.line(at, belt.in ? belt.side.getOpposite() : belt.side, 1);
                    }
                    results.add(s.side(0, 0, EAST));
                }
                boolean main = belts.contains(new Belt(0, WEST, true)) && belts.contains(new Belt(1, EAST, false));
                boolean back = belts.contains(new Belt(0, WEST, false)) && belts.contains(new Belt(1, EAST, true));
                check("belts " + belts + " set looking " + look, results.size() == 1 && (!main || results.contains("out")) && (!back || results.contains("in")), results);
            }
        }
        check("sets", sets > 500, sets);
    }

    private static <T> List<List<T>> orders(List<T> of) {
        if (of.isEmpty()) {
            return List.of(List.of());
        }
        List<List<T>> all = new ArrayList<>();
        for (T first : of) {
            List<T> rest = new ArrayList<>(of);
            rest.remove(first);
            for (List<T> order : orders(rest)) {
                List<T> one = new ArrayList<>(List.of(first));
                one.addAll(order);
                all.add(one);
            }
        }
        return all;
    }

    /** Lines through lifts and junctions meet as well, a curve never becomes a crossing. */
    @Test
    void meetsBeyondBelts() {
        // the line across comes down in a lift, or goes on into a junction set along it
        Scene lift = new Scene().line(-4, 0, EAST, 9);
        lift.w.lift(Scene.at(0, 64, -1), 3, SOUTH, NORTH);
        lift.w.built(Scene.at(0, 64, -1));
        lift.line(Scene.at(0, 66, -5), SOUTH, 4).line(0, 1, SOUTH, 4).junction(0, 0, EAST);
        check("a lift", lift.rule(0, 0) == JunctionRule.CROSSING, lift.rule(0, 0));
        Scene beyond = new Scene().line(-4, 0, EAST, 9).line(0, -4, SOUTH, 4).junction(0, 1, SOUTH).line(0, 2, SOUTH, 4).junction(0, 0, EAST);
        beyond.feed(-4, 0, "bus").feed(0, -4, "across").end(4, 0, "bus").end(0, 5, "across").run(1500, 1);
        check("a junction", beyond.rule(0, 0) == JunctionRule.CROSSING && beyond.only("bus", "bus") && beyond.only("across", "across"), beyond.got);
        Scene curve = new Scene().line(-4, 0, EAST, 9).junction(0, 0, EAST).rule(0, 0, JunctionRule.CROSSING).line(-4, 1, EAST, 4);
        curve.w.belt(Scene.at(0, 1), SOUTH, BeltShape.CURVE_RIGHT, BeltTier.RAPID);
        curve.line(0, 2, SOUTH, 3).feed(-4, 1, "x").end(0, 4, "end").junction(0, 1, EAST).run(1000, 1);
        check("a curve", curve.rule(0, 1) == JunctionRule.BALANCE && curve.only("end", "x"), curve.rule(0, 1) + " " + curve.got);
    }

    /** A wall of chests: the player looks at it and sets the junctions from left to right. */
    @Test
    void wholeRow() {
        Scene s = new Scene();
        for (int x = 0; x < 6; x++) {
            s.junction(x, 0, NORTH).line(x, -1, NORTH, 3).end(x, -3, "chest" + x);
        }
        s.line(-4, 0, EAST, 4).feed(-4, 0, "x");
        check("apart at first", s.side(0, 0, EAST).equals("free"), s.side(0, 0, EAST));
        s.w.clickRow(Scene.at(0, 0), EAST);
        s.run(4000, 1);
        check("all chests get some", s.got.values().stream().allMatch(kinds -> kinds.getOrDefault("x", 0) > 5), s.got);
        s.w.removeJunction(Scene.at(3, 0));
        s.junction(3, 0, NORTH);
        int before = s.got("chest5", "x");
        s.run(4000, 1);
        check("also after one was set again", s.got("chest5", "x") > before + 5, s.got);
    }

    /** A curve is still an output after the junction was broken and set again. */
    @Test
    void setAgain() {
        Scene s = new Scene().line(-4, 0, EAST, 9).junction(0, 0, EAST).feed(-4, 0, "x").end(4, 0, "e");
        s.w.belt(Scene.at(0, 1), EAST, BeltShape.CURVE_LEFT, BeltTier.RAPID);
        s.line(1, 1, EAST, 3).end(3, 1, "side").run(500, 1);
        s.w.removeJunction(Scene.at(0, 0));
        s.junction(0, 0, EAST);
        int before = s.got("side", "x");
        s.run(500, 1);
        check("still gets its share", before > 20 && s.got("side", "x") > before + 20, s.got);
    }

    /** A belt that would cut off a ramp at a junction is noticed. */
    @Test
    void rampBelow() {
        for (BeltShape ramp : new BeltShape[] {BeltShape.RAMP_UP, BeltShape.RAMP_DOWN}) {
            for (Direction level : new Direction[] {EAST, WEST}) {
                Scene s = new Scene().junction(Scene.at(0, 65, 0), EAST);
                s.w.belt(Scene.at(1, 64, 0), ramp == BeltShape.RAMP_UP ? WEST : EAST, ramp, BeltTier.RAPID);
                Map<Long, Integer> planned = new HashMap<>(s.w.belts);
                long at = Scene.at(1, 65, 0);
                planned.put(at, BeltLinks.pack(level, BeltShape.STRAIGHT));
                BeltLinks.Lookup after = new BeltLinks.Lookup() {
                    @Override
                    public int beltAt(long pos) {
                        return planned.getOrDefault(pos, BeltLinks.NONE);
                    }

                    @Override
                    public int junctionAt(long pos) {
                        return s.w.lookup.junctionAt(pos);
                    }
                };
                boolean cuts = (ramp == BeltShape.RAMP_UP) == (level == EAST);
                check(ramp + " under a belt to " + level, BeltLinks.takesOver(s.w.lookup, after, at) == cuts, !cuts);
            }
        }
    }

    /** A falling ramp under the neighbour starts at the same side. Joined, both get packages; apart, only the ramp. */
    @Test
    void rampUnderNeighbour() {
        for (boolean joined : new boolean[] {true, false}) {
            Scene s = new Scene().line(Scene.at(-4, 65, 0), EAST, 4).junction(Scene.at(0, 65, 0), EAST).junction(Scene.at(1, 65, 0), EAST);
            s.line(Scene.at(2, 65, 0), EAST, 3).feed(Scene.at(-4, 65, 0), "x").end(Scene.at(4, 65, 0), "neighbour");
            if (!joined) {
                JunctionLinks.setJoin(s.w.lookup, Scene.at(0, 65, 0), EAST, JunctionLinks.FREE, s.w.junctions::put);
            }
            s.w.belt(Scene.at(1, 64, 0), EAST, BeltShape.RAMP_DOWN, BeltTier.RAPID);
            s.line(Scene.at(2, 64, 0), EAST, 3).end(Scene.at(4, 64, 0), "ramp").run(600, 1);
            check("the ramp", s.got("ramp", "x") > 20, s.got);
            check("the neighbour, joined " + joined, joined ? s.got("neighbour", "x") > 20 : s.got("neighbour", "x") == 0, s.got);
        }
    }

    /** A splitter upstairs and a merger downstairs, as they come out of an old save: joins from their facing, nobody builds. */
    @Test
    void oldLift() {
        Scene s = new Scene();
        s.w.lift(Scene.at(0, 64, 0), 4, WEST, EAST);
        s.line(Scene.at(5, 67, 0), WEST, 4).line(Scene.at(-2, 64, 0), WEST, 3).feed(Scene.at(5, 67, 0), "x").end(Scene.at(-4, 64, 0), "end");
        s.w.put(Scene.at(1, 67, 0), old(WEST, true));
        s.w.put(Scene.at(-1, 64, 0), old(WEST, false));
        s.run(1000, 1);
        check("runs down", s.got("end", "x") > 40, s.got);
    }

    private static int old(Direction facing, boolean splitter) {
        int junction = JunctionLinks.pack(JunctionRule.BALANCE);
        for (Direction side : SIDES) {
            boolean out = splitter ? side != facing.getOpposite() : side == facing;
            junction = JunctionLinks.withSet(junction, side, out ? JunctionLinks.OUT : JunctionLinks.IN);
        }
        return junction;
    }

    /** A shredder only gets the rest, wherever it stands and whatever the rule. */
    @Test
    void shredderLast() {
        for (JunctionRule rule : new JunctionRule[] {JunctionRule.BALANCE, JunctionRule.PRIORITY}) {
            for (Direction shredder : new Direction[] {EAST, NORTH, SOUTH}) {
                for (Direction chest : new Direction[] {EAST, NORTH, SOUTH}) {
                    if (shredder == chest) {
                        continue;
                    }
                    Scene s = new Scene().line(-4, 0, EAST, 4).junction(0, 0, EAST);
                    s.w.shredder(BlockPos.offset(Scene.at(0, 0), shredder), shredder.getOpposite());
                    s.w.built(BlockPos.offset(Scene.at(0, 0), shredder));
                    long end = BlockPos.offset(Scene.at(0, 0), 4 * chest.getStepX(), 0, 4 * chest.getStepZ());
                    s.line(BlockPos.offset(Scene.at(0, 0), chest), chest, 4).end(end, "chest").rule(0, 0, rule).feed(-4, 0, "x").run(1500, 1);
                    String where = rule + ", shredder " + shredder + ", chest " + chest;
                    check(where, s.w.shredded.isEmpty() && s.got("chest", "x") > 100, s.w.shredded.size() + " shredded " + s.got);
                    check(where + ", numbers", JunctionLinks.number(s.w.lookup, Scene.at(0, 0), chest) == 1 && JunctionLinks.number(s.w.lookup, Scene.at(0, 0), shredder) == 2, "");
                    s.w.graph.setBelt(end, BeltGraph.NOWHERE, BlockPos.offset(end, chest.getOpposite()), 0);
                    s.run(1500, 1);
                    check(where + ", chest full", s.w.shredded.size() > 100, s.w.shredded.size());
                }
            }
        }
        Scene chosen = new Scene().line(-4, 0, EAST, 9).junction(0, 0, EAST).rule(0, 0, JunctionRule.PRIORITY).feed(-4, 0, "x").end(4, 0, "chest");
        chosen.w.shredder(Scene.at(0, 1), NORTH);
        chosen.w.built(Scene.at(0, 1));
        chosen.w.first(Scene.at(0, 0), false, SOUTH);
        chosen.run(1000, 1);
        check("a click puts it first", chosen.got("chest", "x") == 0 && chosen.w.shredded.size() > 100, chosen.got);
        chosen.rule(0, 0, JunctionRule.BALANCE);
        int before = chosen.w.shredded.size();
        chosen.run(1000, 1);
        check("which only counts under priority", chosen.w.shredded.size() <= before + 1 && chosen.got("chest", "x") > 100, chosen.w.shredded.size() - before);
        Scene only = new Scene().line(-4, 0, EAST, 4).junction(0, 0, EAST).feed(-4, 0, "x");
        only.w.shredder(Scene.at(1, 0), WEST);
        only.w.built(Scene.at(1, 0));
        only.run(1000, 1);
        check("alone it gets everything", only.w.shredded.size() > 100, only.w.shredded.size());
    }

    /** A chain of junctions reaches every output. */
    @Test
    void chain() {
        Scene s = new Scene();
        for (int x = 0; x < 4; x++) {
            s.junction(x, 0, EAST).line(x, 1, SOUTH, 3).line(x, -1, NORTH, 3).end(x, 3, "s" + x).end(x, -3, "n" + x);
        }
        s.line(-4, 0, EAST, 4).line(4, 0, EAST, 3).feed(-4, 0, "x").end(6, 0, "e").run(6000, 1);
        check("nine outputs", s.got.values().stream().allMatch(kinds -> kinds.getOrDefault("x", 0) > 5), s.got);
    }

    /** A line crosses three lines side by side, whatever is built first. */
    @Test
    void bus() {
        int works = 0;
        int all = 0;
        for (Direction way : new Direction[] {NORTH, SOUTH}) {
            for (int order = 0; order < 6; order++) {
                Scene s = new Scene();
                for (int z = 0; z < 3; z++) {
                    s.line(-4, z, EAST, 9).feed(-4, z, "bus" + z).end(4, z, "end" + z);
                }
                int from = way == SOUTH ? -4 : 6;
                int after = way == SOUTH ? 3 : -1;
                Runnable junctions = () -> {
                    // only the first one is set by hand
                    s.junction(0, 0, EAST).rule(0, 0, JunctionRule.CROSSING).junction(0, 1, EAST).junction(0, 2, EAST);
                };
                Runnable start = () -> s.line(0, from, way, 4);
                Runnable end = () -> s.line(0, after, way, 4);
                Runnable[][] orders = {{junctions, start, end}, {junctions, end, start}, {start, junctions, end}, {start, end, junctions}, {end, junctions, start}, {end, start, junctions}};
                for (Runnable step : orders[order]) {
                    step.run();
                }
                s.feed(0, from, "across").end(0, after + 3 * way.getStepZ(), "across").run(2000, 1);
                boolean ok = s.only("across", "across") && s.only("end0", "bus0") && s.only("end1", "bus1") && s.only("end2", "bus2");
                check("to " + way + " order " + order, ok, s.got);
            }
        }
    }

    /** A grid of nine crossings lets six lines through. */
    @Test
    void grid() {
        for (boolean junctionsFirst : new boolean[] {true, false}) {
            Scene s = new Scene();
            Runnable junctions = () -> {
                for (int x = 0; x < 3; x++) {
                    for (int z = 0; z < 3; z++) {
                        s.junction(x, z, EAST).rule(x, z, JunctionRule.CROSSING);
                    }
                }
            };
            Runnable belts = () -> {
                for (int i = 0; i < 3; i++) {
                    // every second line runs the other way
                    if (i == 1) {
                        s.line(6, i, WEST, 4).line(-1, i, WEST, 4).line(i, 6, NORTH, 4).line(i, -1, NORTH, 4);
                    } else {
                        s.line(-4, i, EAST, 4).line(3, i, EAST, 4).line(i, -4, SOUTH, 4).line(i, 3, SOUTH, 4);
                    }
                }
            };
            if (junctionsFirst) {
                junctions.run();
                belts.run();
            } else {
                belts.run();
                junctions.run();
            }
            for (int i = 0; i < 3; i++) {
                s.feed(i == 1 ? 6 : -4, i, "row" + i).end(i == 1 ? -4 : 6, i, "row" + i).feed(i, i == 1 ? 6 : -4, "column" + i).end(i, i == 1 ? -4 : 6, "column" + i);
            }
            s.run(1500, 1);
            s.got.forEach((name, kinds) -> check(name + (junctionsFirst ? ", junctions first" : ", belts first"), s.only(name, name), s.got));
        }
    }

    /** Two lines that meet start as a crossing, a T does not. */
    @Test
    void startsAsCrossing() {
        Scene s = new Scene().line(-4, 0, EAST, 9).line(0, -4, SOUTH, 4).line(0, 1, SOUTH, 4).junction(0, 0, EAST);
        check("four belts", s.rule(0, 0) == JunctionRule.CROSSING, s.rule(0, 0));
        Scene t = new Scene().line(-4, 0, EAST, 9).line(0, -4, SOUTH, 4).junction(0, 0, EAST);
        check("a T", t.rule(0, 0) == JunctionRule.BALANCE, t.rule(0, 0));
        Scene both = new Scene().line(-4, 0, EAST, 9).line(0, -4, SOUTH, 4).line(0, 4, NORTH, 4).junction(0, 0, EAST);
        check("both lead in", both.rule(0, 0) == JunctionRule.BALANCE, both.rule(0, 0));
    }

    /** A lift runs into and out of a junction, whatever is built first. */
    @Test
    void lifts() {
        for (boolean up : new boolean[] {true, false}) {
            for (boolean out : new boolean[] {true, false}) {
                for (Direction look : SIDES) {
                    for (int order = 0; order < 3; order++) {
                        Scene s = new Scene();
                        // belt, lift, junction, belt or belt, junction, lift, belt
                        int low = up ? 64 : 67;
                        int high = up ? 67 : 64;
                        long junction = out ? Scene.at(-1, low, 0) : Scene.at(1, high, 0);
                        Runnable lift = () -> {
                            s.w.lift(Scene.at(0, 64, 0), 4, up ? WEST : EAST, up ? EAST : WEST);
                            s.w.built(Scene.at(0, 64, 0), Scene.at(0, 67, 0));
                        };
                        Runnable set = () -> s.junction(junction, look);
                        Runnable belts = () -> s.line(Scene.at(out ? -5 : -4, low, 0), EAST, 4).line(Scene.at(out ? 1 : 2, high, 0), EAST, 4);
                        Runnable[][] orders = {{lift, set, belts}, {set, belts, lift}, {belts, lift, set}};
                        for (Runnable step : orders[order]) {
                            step.run();
                        }
                        s.feed(Scene.at(out ? -5 : -4, low, 0), "x").end(Scene.at(out ? 4 : 5, high, 0), "end").run(900, 1);
                        check((up ? "up" : "down") + (out ? " from" : " into") + " a junction set looking " + look + " order " + order, s.got("end", "x") > 40, s.got);
                    }
                }
            }
        }
    }

    /** Two lifts in a row behind two junctions that were set the other way round, whatever is built last. */
    @Test
    void liftsInARow() {
        for (int last = 0; last < 4; last++) {
            Scene s = new Scene().junction(0, 0, EAST).junction(1, 0, EAST);
            List<Runnable> steps = new ArrayList<>(List.of(() -> {
                s.w.lift(Scene.at(-1, 64, 0), 4, EAST, WEST);
                s.w.built(Scene.at(-1, 64, 0), Scene.at(-1, 67, 0));
            }, () -> {
                s.w.lift(Scene.at(-2, 67, 0), 4, EAST, WEST);
                s.w.built(Scene.at(-2, 67, 0), Scene.at(-2, 70, 0));
            }, () -> s.line(5, 0, WEST, 4), () -> s.line(Scene.at(-3, 70, 0), WEST, 4)));
            steps.add(steps.remove(last));
            steps.forEach(Runnable::run);
            s.feed(5, 0, "x").end(Scene.at(-6, 70, 0), "end").run(1200, 1);
            check("built last: " + last, s.got("end", "x") > 40, s.got);
        }
    }

    /** A lift between two junctions runs from the one with goods. */
    @Test
    void liftBetween() {
        for (boolean up : new boolean[] {true, false}) {
            for (int order = 0; order < 3; order++) {
                Scene s = new Scene();
                Runnable lift = () -> {
                    s.w.lift(Scene.at(0, 64, 0), 4, WEST, EAST);
                    s.w.built(Scene.at(0, 64, 0), Scene.at(0, 67, 0));
                };
                Runnable junctions = () -> s.junction(Scene.at(-1, 64, 0), EAST).junction(Scene.at(1, 67, 0), EAST);
                Runnable belts = () -> s.line(up ? Scene.at(-5, 64, 0) : Scene.at(5, 67, 0), up ? EAST : WEST, 4).line(up ? Scene.at(2, 67, 0) : Scene.at(-2, 64, 0), up ? EAST : WEST, 4);
                Runnable[][] orders = {{lift, junctions, belts}, {junctions, belts, lift}, {belts, lift, junctions}};
                for (Runnable step : orders[order]) {
                    step.run();
                }
                s.feed(up ? Scene.at(-5, 64, 0) : Scene.at(5, 67, 0), "x").end(up ? Scene.at(5, 67, 0) : Scene.at(-5, 64, 0), "end").run(900, 1);
                check((up ? "up" : "down") + " order " + order, s.got("end", "x") > 40, s.got);
            }
        }
    }

    /** Two lines on two levels, a lift between them, its way chosen with the button. */
    @Test
    void setAgainAtALift() {
        long lower = Scene.at(-1, 64, 0);
        long upper = Scene.at(1, 67, 0);
        for (boolean up : new boolean[] {true, false}) {
            for (long again : new long[] {lower, upper}) {
                Scene s = new Scene().line(Scene.at(-1, 64, -4), SOUTH, 9).line(Scene.at(1, 67, -4), SOUTH, 9).junction(lower, SOUTH).junction(upper, SOUTH);
                s.w.lift(Scene.at(0, 64, 0), 4, WEST, EAST);
                s.w.built(Scene.at(0, 64, 0), Scene.at(0, 67, 0));
                int wanted = up ? JunctionLinks.OUT : JunctionLinks.IN;
                if (JunctionLinks.side(s.w.junctions.get(lower), EAST) != wanted) {
                    s.w.click(lower, EAST);
                }
                s.w.removeJunction(again);
                s.junction(again, SOUTH);
                s.feed(Scene.at(-1, 64, -4), "low").feed(Scene.at(1, 67, -4), "high").end(Scene.at(-1, 64, 4), "low end").end(Scene.at(1, 67, 4), "high end").run(900, 1);
                String what = (up ? "up" : "down") + ", the " + (again == lower ? "lower" : "upper") + " one again";
                check(what, JunctionLinks.side(s.w.junctions.get(lower), EAST) == wanted, s.w.junctions);
                check(what + ", goods", s.got(up ? "high end" : "low end", up ? "low" : "high") > 40 && s.got(up ? "low end" : "high end", up ? "high" : "low") == 0, s.got);
            }
        }
    }

    /** Trying a rule and going back leaves everything running. */
    @Test
    void ruleAndBack() {
        for (Direction side : new Direction[] {NORTH, SOUTH}) {
            // a line with a second junction at its side, and one with a lift
            for (boolean lift : new boolean[] {false, true}) {
                Scene s = new Scene().line(-4, 0, EAST, 9).junction(0, 0, EAST);
                if (lift) {
                    s.w.lift(BlockPos.offset(Scene.at(0, 0), side), 3, side.getOpposite(), side);
                    s.line(BlockPos.offset(Scene.at(0, 66, 0), 0, 0, 2 * side.getStepZ()), side, 4).end(BlockPos.offset(Scene.at(0, 66, 0), 0, 0, 5 * side.getStepZ()), "side");
                } else {
                    s.junction(BlockPos.offset(Scene.at(0, 0), side), side);
                    s.line(BlockPos.offset(Scene.at(0, 0), 0, 0, 2 * side.getStepZ()), side, 4).end(BlockPos.offset(Scene.at(0, 0), 0, 0, 5 * side.getStepZ()), "side");
                }
                s.feed(-4, 0, "x").end(4, 0, "e").run(1000, 1);
                Map<Long, Integer> before = new TreeMap<>(s.w.junctions);
                for (JunctionRule rule : new JunctionRule[] {JunctionRule.CROSSING, JunctionRule.PRIORITY, JunctionRule.BALANCE}) {
                    s.rule(0, 0, rule).run(100, 1);
                }
                check("same sides " + side + (lift ? " lift" : " junction"), before.equals(s.w.junctions), before + " " + s.w.junctions);
                int side0 = s.got("side", "x");
                s.run(1000, 1);
                check("still runs " + side + (lift ? " lift" : " junction"), s.got("side", "x") > side0 + 50 && s.w.lost.isEmpty(), s.got + " lost " + s.w.lost.size());
            }
        }
    }

    /** A belt that turns right at the junction is an output. */
    @Test
    void curve() {
        for (Direction side : SIDES) {
            for (Direction turn : new Direction[] {side.getClockWise(), side.getCounterClockWise()}) {
                for (Direction look : SIDES) {
                    if (side == WEST) {
                        continue;
                    }
                    Scene s = new Scene().junction(0, 0, look).line(-4, 0, EAST, 4).feed(-4, 0, "x");
                    long corner = BlockPos.offset(Scene.at(0, 0), side);
                    s.w.belt(corner, turn, turn == side.getClockWise() ? BeltShape.CURVE_RIGHT : BeltShape.CURVE_LEFT, BeltTier.RAPID);
                    s.line(BlockPos.offset(corner, turn), turn, 3).end(BlockPos.offset(corner, 3 * turn.getStepX(), 0, 3 * turn.getStepZ()), "end").run(600, 1);
                    check(side + " then " + turn, s.got("end", "x") > 50, s.got);
                }
            }
        }
    }

    /** A curve that passes by never becomes an output. */
    @Test
    void passingCurve() {
        // a line turns away right beside the junction
        Scene s = new Scene().line(-4, 0, EAST, 9).junction(0, 0, EAST).feed(-4, 0, "x").end(4, 0, "e");
        s.line(-3, 1, EAST, 3);
        s.w.belt(Scene.at(0, 1), SOUTH, BeltShape.CURVE_RIGHT, BeltTier.RAPID);
        s.line(0, 2, SOUTH, 3).feed(-3, 1, "y").end(0, 4, "s");
        check("passes by", s.side(0, 0, SOUTH).equals("free"), s.side(0, 0, SOUTH));
        s.w.removeBelt(Scene.at(-1, 1));
        check("still passes by", s.side(0, 0, SOUTH).equals("free"), s.side(0, 0, SOUTH));
        s.line(-1, 1, EAST, 1).run(1000, 1);
        check("own goods only", s.only("s", "y") && s.only("e", "x"), s.got);
    }

    /** Where both junctions get goods the join stays as it was. */
    @Test
    void bothFed() {
        Scene s = new Scene().line(-4, 0, EAST, 4).junction(0, 0, EAST).junction(1, 0, EAST).line(5, 0, WEST, 4).line(1, 1, SOUTH, 4)
                .feed(-4, 0, "iron").feed(5, 0, "gold").end(1, 4, "s").run(2000, 1);
        check("both arrive", s.got("s", "iron") > 50 && Math.abs(s.got("s", "iron") - s.got("s", "gold")) < 5, s.got);
    }

    /** A copied build runs like the original. */
    @Test
    void copy() {
        // a small balancer of four junctions, belts missing in the copy until the end
        Scene s = new Scene();
        s.line(-4, 0, EAST, 4).line(-4, 1, EAST, 4).junction(0, 0, EAST).junction(0, 1, EAST).junction(1, 0, EAST).junction(1, 1, EAST).line(2, 0, EAST, 3).line(2, 1, EAST, 3);
        s.w.click(Scene.at(0, 0), SOUTH);
        s.w.click(Scene.at(1, 0), SOUTH);
        for (int turns = 0; turns < 4; turns++) {
            Scene copy = new Scene();
            for (Map.Entry<Long, Integer> junction : s.w.junctions.entrySet()) {
                int copied = JunctionLinks.pack(JunctionLinks.rule(junction.getValue()));
                for (Direction side : SIDES) {
                    // only what the block shows is copied
                    copied = JunctionLinks.withSet(copied, turned(side, turns), JunctionLinks.side(junction.getValue(), side));
                }
                copy.w.put(turned(junction.getKey(), turns), copied);
            }
            for (Map.Entry<Long, Integer> belt : s.w.belts.entrySet()) {
                copy.w.belt(turned(belt.getKey(), turns), turned(BeltLinks.facing(belt.getValue()), turns), BeltLinks.shape(belt.getValue()), BeltTier.RAPID);
            }
            for (Map.Entry<Long, Integer> junction : s.w.junctions.entrySet()) {
                for (Direction side : SIDES) {
                    int was = JunctionLinks.side(junction.getValue(), side);
                    int now = JunctionLinks.side(copy.w.junctions.get(turned(junction.getKey(), turns)), turned(side, turns));
                    check("turned " + turns + " times, side " + side, was == now, was + " but " + now);
                }
            }
        }
    }

    private static Direction turned(Direction side, int turns) {
        for (int i = 0; i < turns; i++) {
            side = side.getClockWise();
        }
        return side;
    }

    private static long turned(long pos, int turns) {
        for (int i = 0; i < turns; i++) {
            pos = BlockPos.asLong(-BlockPos.getZ(pos), BlockPos.getY(pos), BlockPos.getX(pos));
        }
        return pos;
    }

    /** A shredder takes only what the first output leaves. */
    @Test
    void shredder() {
        Scene s = new Scene().line(-4, 0, EAST, 9).junction(0, 0, EAST).rule(0, 0, JunctionRule.PRIORITY);
        s.w.shredder(Scene.at(0, 1), NORTH);
        s.feed(-4, 0, "x").end(4, 0, "e").run(2000, 1);
        check("nothing shredded while the line runs", s.w.shredded.isEmpty() && s.got("e", "x") > 50, s.w.shredded.size());
        s.w.graph.setBelt(Scene.at(4, 0), BeltGraph.NOWHERE, Scene.at(3, 0), 0);
        s.run(2000, 1);
        check("the rest is shredded once it stands", s.w.shredded.size() > 100, s.w.shredded.size());
        int before = s.w.shredded.size();
        s.w.stopped.add(Scene.at(0, 1));
        s.run(500, 1);
        check("a stopped shredder takes one more at most", s.w.shredded.size() == before && s.w.graph.buffered(Scene.at(0, 1)) == 1, s.w.graph.buffered(Scene.at(0, 1)));
    }

    /** A shredder gives nothing back, whatever stands at its other sides. */
    @Test
    void shredderBack() {
        Scene s = new Scene().line(-4, 0, EAST, 4).feed(-4, 0, "x");
        s.w.shredder(Scene.at(0, 0), WEST);
        s.line(1, 0, EAST, 3).end(3, 0, "behind").line(0, 1, SOUTH, 3).end(0, 3, "beside");
        s.w.lift(Scene.at(0, 64, -1), 3, SOUTH, NORTH);
        s.junction(0, 5, SOUTH).run(2000, 1);
        check("all shredded", s.w.shredded.size() > 100 && s.got("behind", "x") + s.got("beside", "x") == 0, s.w.shredded.size() + " " + s.got);
    }

    /** A ring with a shredder at it never jams and only loses what does not fit. */
    @Test
    void ring() {
        for (JunctionRule rule : new JunctionRule[] {JunctionRule.BALANCE, JunctionRule.PRIORITY}) {
            Scene s = new Scene().line(-4, 0, EAST, 4).junction(0, 0, EAST).line(1, 0, EAST, 2);
            s.w.belt(Scene.at(3, 0), SOUTH, BeltShape.CURVE_RIGHT, BeltTier.RAPID);
            s.line(3, 1, SOUTH, 1);
            s.w.belt(Scene.at(3, 2), WEST, BeltShape.CURVE_RIGHT, BeltTier.RAPID);
            s.line(2, 2, WEST, 2);
            s.w.belt(Scene.at(0, 2), NORTH, BeltShape.CURVE_RIGHT, BeltTier.RAPID);
            s.line(0, 1, NORTH, 1).rule(0, 0, rule).feed(-4, 0, "x");
            s.w.shredder(Scene.at(0, -1), SOUTH);
            s.w.built(Scene.at(0, -1));
            s.run(3000, 1);
            int shredded = s.w.shredded.size();
            Map<Integer, Double> before = where(s);
            s.run(20, 1);
            Map<Integer, Double> after = where(s);
            check(rule + ", keeps moving", !before.equals(after) && shredded > 100, shredded);
            s.feeds.clear();
            s.run(3000, 1);
            shredded = s.w.shredded.size();
            before = where(s);
            s.run(1000, 1);
            check(rule + ", without new goods nothing more is lost", s.w.shredded.size() == shredded && before.size() > 5, (s.w.shredded.size() - shredded) + " lost, " + before.size() + " left");
        }
    }

    private static Map<Integer, Double> where(Scene s) {
        Map<Integer, Double> where = new TreeMap<>();
        s.w.graph.forEachCargo((pos, distance, cargo) -> where.put(cargo, pos + distance / 1000.0));
        return where;
    }

    /** The side straight ahead goes first until another is chosen. */
    @Test
    void first() {
        Scene s = new Scene().line(-4, 0, EAST, 9).junction(0, 0, EAST).line(0, 1, SOUTH, 4).rule(0, 0, JunctionRule.PRIORITY);
        long pos = Scene.at(0, 0);
        check("straight ahead", JunctionLinks.first(s.w.lookup, pos, false) == EAST, JunctionLinks.first(s.w.lookup, pos, false));
        s.w.first(pos, false, SOUTH);
        check("chosen", JunctionLinks.first(s.w.lookup, pos, false) == SOUTH, JunctionLinks.first(s.w.lookup, pos, false));
        s.w.removeBelt(Scene.at(0, 1));
        check("gone, so the other", JunctionLinks.first(s.w.lookup, pos, false) == EAST, JunctionLinks.first(s.w.lookup, pos, false));
        s.line(0, 1, SOUTH, 1);
        check("back again", JunctionLinks.first(s.w.lookup, pos, false) == SOUTH, JunctionLinks.first(s.w.lookup, pos, false));
        Scene t = new Scene().line(-4, 0, EAST, 4).junction(0, 0, EAST).line(0, 1, SOUTH, 4).line(0, -1, NORTH, 4).rule(0, 0, JunctionRule.PRIORITY);
        check("none in a T", JunctionLinks.first(t.w.lookup, pos, false) == null, "one");
    }
}
