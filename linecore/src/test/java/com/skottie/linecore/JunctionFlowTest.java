package com.skottie.linecore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

import com.skottie.linecore.JunctionRuleTest.World;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What a junction carries, compared with what is possible, for many combinations of belts, loads, filters and shut outputs.
 * With Priority the first input moves as if it was alone, and the others get everything that it leaves.
 */
class JunctionFlowTest {
    private static final int EAST = 1;
    private static final int SOUTH = 2;
    private static final int WEST = 3;
    private static final int NORTH = 4;
    private static final int[] SPEEDS = {15, 30, 60, 120};
    private static final int CASES = 600;
    private static final int SETTLE = 3000;
    private static final int RUN = 6000;
    private static final Map<List<Integer>, Double> RATES = new ConcurrentHashMap<>();

    /**
     * By side, 0 for none.
     * @param every  ticks between two packages at an input
     * @param filter kind that an output is limited to
     * @param beside inputs and outputs that lead through a touching junction
     */
    private record Setup(JunctionRule rule, int[] in, int[] out, int[] every, int[] filter, boolean[] shut, boolean[] beside,
            int firstIn, int firstOut, int delay) {
        static Setup random(JunctionRule rule, Random random) {
            int[][] layouts = {{1, 1}, {1, 2}, {1, 3}, {2, 1}, {2, 2}, {2, 2}, {2, 2}, {2, 2}, {3, 1}};
            int[] layout = layouts[random.nextInt(layouts.length)];
            List<Integer> sides = new ArrayList<>(List.of(EAST, SOUTH, WEST, NORTH));
            Collections.shuffle(sides, random);
            int[] in = new int[5];
            int[] out = new int[5];
            int[] every = new int[5];
            int[] filter = new int[5];
            boolean[] shut = new boolean[5];
            boolean[] beside = new boolean[5];
            boolean filtered = layout[1] > 1 && random.nextInt(3) > 0;
            for (int i = 0; i < layout[0]; i++) {
                int side = sides.get(i);
                in[side] = SPEEDS[random.nextInt(4)];
                every[side] = new int[] {1, 1, 2, 3, 4, 10}[random.nextInt(6)] * TransportLine.ITEM_SPACING / in[side] + random.nextInt(2);
                beside[side] = random.nextInt(4) == 0;
            }
            for (int i = layout[0]; i < layout[0] + layout[1]; i++) {
                int side = sides.get(i);
                out[side] = SPEEDS[random.nextInt(4)];
                filter[side] = filtered && random.nextBoolean() ? sides.get(random.nextInt(layout[0])) : 0;
                shut[side] = random.nextInt(4) == 0;
                beside[side] = random.nextInt(4) == 0;
            }
            return new Setup(rule, in, out, every, filter, shut, beside, sides.get(0), sides.get(layout[0]), random.nextInt(60));
        }

        World run() {
            World world = new World().rule(rule, 0);
            for (int side = EAST; side <= NORTH; side++) {
                if (in[side] > 0 && beside[side]) {
                    world.inBeside(side, in[side]);
                } else if (in[side] > 0) {
                    world.in(side, in[side]);
                } else if (out[side] > 0) {
                    if (beside[side]) {
                        world.outBeside(side, out[side]);
                    } else {
                        world.out(side, out[side]);
                    }
                    world.shut[side] = shut[side];
                    if (filter[side] > 0) {
                        world.graph.setFilter(0, beside[side] ? 60 + side : side, filter[side]);
                    }
                }
            }
            world.setRule(rule, beside[firstIn] ? 50 + firstIn : firstIn, beside[firstOut] ? 60 + firstOut : firstOut);
            feed(world, every, delay, settle());
            world.complete();
            return world;
        }

        /** Ticks until everything runs evenly. A shut output first fills up, with what waits in a touching junction. */
        int settle() {
            boolean anyShut = sides(out).stream().anyMatch(side -> shut[side]);
            return anyShut ? SETTLE + 80 * Arrays.stream(every).max().orElseThrow() : SETTLE;
        }

        /** Outputs for a kind, best first. Those in one list are equal. */
        List<List<Integer>> choices(int kind) {
            List<Integer> named = sides(out).stream().filter(side -> filter[side] == kind).toList();
            List<Integer> plain = sides(out).stream().filter(side -> filter[side] == 0).toList();
            if (rule == JunctionRule.BALANCE) {
                return List.of(named.isEmpty() ? plain : named);
            }
            List<List<Integer>> choices = new ArrayList<>();
            for (List<Integer> group : List.of(named, plain)) {
                choices.add(group.stream().filter(side -> side == firstOut).toList());
                choices.add(group.stream().filter(side -> side != firstOut).toList());
            }
            return choices;
        }

        double carries(int output) {
            return shut[output] ? 0 : out[output] * RUN / (double) TransportLine.ITEM_SPACING;
        }

        @Override
        public String toString() {
            StringBuilder text = new StringBuilder(rule + ", first " + firstIn + " to " + firstOut + ", delay " + delay);
            for (int side : sides(in)) {
                text.append(", in " + side + (beside[side] ? " beside" : "") + " at " + in[side] + " every " + every[side]);
            }
            for (int side : sides(out)) {
                text.append(", out " + side + (beside[side] ? " beside" : "") + " at " + out[side] + (filter[side] > 0 ? " only " + filter[side] : "") + (shut[side] ? " shut" : ""));
            }
            return text.toString();
        }
    }

    private static List<Integer> sides(int[] speeds) {
        return IntStream.rangeClosed(EAST, NORTH).filter(side -> speeds[side] > 0).boxed().toList();
    }

    /** Feeds each input at its own pace and counts after everything has settled. */
    private static void feed(World world, int[] every, int delay, int settle) {
        int[] due = new int[5];
        for (int tick = 0; tick < settle + RUN; tick++) {
            if (tick == settle) {
                world.settled();
            }
            for (int side = EAST; side <= NORTH; side++) {
                int since = side == SOUTH ? tick - delay : tick;
                if (every[side] > 0 && since >= 0) {
                    due[side] = Math.min(3, due[side] + (since % every[side] == 0 ? 1 : 0));
                    due[side] -= due[side] > 0 && world.feed(side, side) ? 1 : 0;
                }
            }
            world.graph.tick();
        }
    }

    /** What an input brings with nothing in its way. */
    private static double brings(int speed, int every) {
        return RATES.computeIfAbsent(List.of(speed, every), key -> {
            World world = new World().rule(JunctionRule.BALANCE, 0).in(SOUTH, speed).out(EAST, 120).out(NORTH, 120);
            feed(world, new int[] {0, 0, every, 0, 0}, 0, SETTLE);
            return (double) (world.since(EAST, SOUTH) + world.since(NORTH, SOUTH));
        });
    }

    private static void atLeast(double expected, double actual, String what, Setup setup) {
        assertTrue(actual >= expected * 0.95 - 10, () -> what + ": " + actual + " instead of " + expected + " with " + setup);
    }

    private static List<Setup> setups(JunctionRule rule) {
        Random random = new Random(rule.ordinal());
        return random.ints(CASES).mapToObj(any -> Setup.random(rule, random)).toList();
    }

    @Test
    void withPriorityTheFirstInputMovesAsIfAloneAndTheOthersGetTheRest() {
        setups(JunctionRule.PRIORITY).parallelStream().forEach(setup -> {
            World world = setup.run();
            double[] free = new double[5];
            sides(setup.out).forEach(output -> free[output] = setup.carries(output));
            double rest = brings(setup.in[setup.firstIn], setup.every[setup.firstIn]);
            // the best output gets its full share, the others together what is left
            List<List<Integer>> choices = setup.choices(setup.firstIn).stream().filter(equal -> !equal.isEmpty()).toList();
            List<Integer> best = choices.isEmpty() ? List.of() : choices.getFirst();
            for (List<Integer> equal : List.of(best, choices.stream().skip(1).flatMap(List::stream).toList())) {
                double got = equal.stream().mapToInt(output -> world.since(output, setup.firstIn)).sum();
                double share = Math.min(rest, equal.stream().mapToDouble(output -> free[output]).sum());
                double all = share;
                assertTrue(Math.abs(got - share) <= all * 0.05 + 10,
                        () -> "the first input to " + equal + ": " + got + " instead of " + all + " with " + setup);
                rest -= share;
                equal.forEach(output -> free[output] -= world.since(output, setup.firstIn));
            }
            List<Integer> others = sides(setup.in).stream().filter(input -> input != setup.firstIn).toList();
            double possible = 0;
            double got = 0;
            for (int input : others) {
                double brings = brings(setup.in[input], setup.every[input]);
                double room = setup.choices(input).stream().flatMap(List::stream).mapToDouble(output -> Math.max(0, free[output])).sum();
                double arrived = sides(setup.out).stream().mapToInt(output -> world.since(output, input)).sum();
                // two others have one output here and share it evenly
                atLeast(Math.min(brings, room / others.size()), arrived, "input " + input, setup);
                possible = Math.min(room, possible + brings);
                got += arrived;
            }
            atLeast(possible, got, "the others together", setup);
        });
    }

    @Test
    void withBalanceNoInputHoldsUpAnother() {
        setups(JunctionRule.BALANCE).parallelStream().forEach(setup -> {
            World world = setup.run();
            for (int input : sides(setup.in)) {
                List<Integer> outputs = setup.choices(input).getFirst();
                // others that share the same outputs, all others have outputs of their own
                List<Integer> rivals = sides(setup.in).stream().filter(other -> setup.choices(other).getFirst().equals(outputs)).toList();
                double room = outputs.stream().mapToDouble(setup::carries).sum();
                double arrived = outputs.stream().mapToInt(output -> world.since(output, input)).sum();
                atLeast(Math.min(brings(setup.in[input], setup.every[input]), room / rivals.size()), arrived, "input " + input, setup);
                double brought = rivals.stream().mapToDouble(rival -> brings(setup.in[rival], setup.every[rival])).sum();
                double together = rivals.stream().mapToInt(rival -> outputs.stream().mapToInt(output -> world.since(output, rival)).sum()).sum();
                atLeast(Math.min(brought, room), together, "inputs " + rivals, setup);
            }
        });
    }

    /** Two full belts in, two out: whatever was built or cut off first, the first input gets the first output. */
    @ParameterizedTest
    @ValueSource(ints = {15, 30, 60, 120})
    void theFirstInputGetsTheFirstOutput(int speed) {
        for (int delay = 0; delay < 40; delay++) {
            for (int cut : new int[] {0, EAST, NORTH}) {
                World world = new World().rule(JunctionRule.PRIORITY, 0).in(SOUTH, speed).in(WEST, speed).out(EAST, speed).out(NORTH, speed);
                world.setRule(JunctionRule.PRIORITY, SOUTH, EAST);
                world.in[SOUTH] = false;
                world.run(delay);
                world.in[SOUTH] = true;
                world.run(500);
                if (cut > 0) {
                    world.shut(cut, true);
                    world.run(500);
                    world.shut(cut, false);
                }
                world.run(500);
                world.settled();
                world.run(1000);
                String what = "after " + delay + " ticks, cut off " + cut;
                assertEquals(0, world.since(EAST, WEST), what + ", the second input at the first output");
                assertEquals(0, world.since(NORTH, SOUTH), what + ", the first input at the second output");
                assertTrue(world.since(EAST, SOUTH) >= 1000 * speed / TransportLine.ITEM_SPACING - 1, what + ", the first output is full");
                assertTrue(world.since(NORTH, WEST) >= 1000 * speed / TransportLine.ITEM_SPACING - 1, what + ", the second output is full");
                world.complete();
            }
        }
    }

    /** What has to wait for a shut output leaves the way of the other input free. */
    @ParameterizedTest
    @EnumSource(value = JunctionRule.class, names = {"BALANCE", "PRIORITY"})
    void aShutOutputOnlyStopsTheInputThatNeedsIt(JunctionRule rule) {
        for (int first : new int[] {SOUTH, WEST}) {
            World world = new World().rule(rule, 0).in(SOUTH, 60).in(WEST, 60).out(EAST, 60).out(NORTH, 60);
            world.setRule(rule, first, EAST);
            world.graph.setFilter(0, EAST, SOUTH);
            world.graph.setFilter(0, NORTH, WEST);
            world.shut(EAST, true);
            world.run(1000);
            world.settled();
            world.run(1000);
            assertEquals(250, world.since(NORTH, WEST), rule + ", the other line with " + first + " first");
            world.shut(EAST, false);
            world.run(1000);
            assertTrue(world.since(EAST, SOUTH) >= 240, rule + ", and the first one goes on");
            world.complete();
        }
    }

    /** A ramp below a level belt, both lead into the same side. */
    @ParameterizedTest
    @EnumSource(value = JunctionRule.class, names = {"BALANCE", "PRIORITY"})
    void twoBeltsAtOneSideTakeTurns(JunctionRule rule) {
        for (int other : new int[] {0, WEST}) {
            World world = new World().rule(rule, SOUTH).in(SOUTH, 60).out(EAST, 60);
            if (other > 0) {
                world.in(other, 60);
            }
            world.setRule(rule, SOUTH, EAST);
            for (int i = 0; i < 5; i++) {
                world.graph.setBelt(SOUTH * 100 + 50 + i, i == 0 ? 0 : SOUTH * 100 + 49 + i, SOUTH * 100 + 51 + i, 60);
            }
            world.graph.addFeedPoint(SOUTH * 100 + 54);
            for (int tick = 0; tick < 4000; tick++) {
                if (tick == 2000) {
                    world.settled();
                }
                world.feedAt(SOUTH * 100 + 54, SOUTH, 9);
                world.run(1);
            }
            int one = world.since(EAST, SOUTH);
            int two = world.since(EAST, 9);
            assertTrue(Math.abs(one - two) <= 2 && one > 80, rule + " with " + other + ": " + one + " and " + two);
            world.complete();
        }
    }
}
