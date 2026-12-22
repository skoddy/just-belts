package com.skottie.justbelts.dev.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.conveyor.BeltEnd;
import com.skottie.justbelts.conveyor.BeltEnds;
import com.skottie.justbelts.conveyor.BeltLinks;
import com.skottie.justbelts.conveyor.BeltRoute;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.GateLink;
import com.skottie.justbelts.conveyor.JunctionBlock;
import com.skottie.justbelts.conveyor.MergerBlock;
import com.skottie.justbelts.conveyor.SplitterBlock;
import com.skottie.justbelts.registry.ModBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Routes starting or ending at cargo ports, splitters, mergers and lifts, including curves directly at the block. Each
 * test reports all failures at once.
 */
final class EntranceRouteTests {
    private static final Identifier AREA = JustBelts.id(ModGameTests.emptyName(9));
    private static final BlockPos AT = new BlockPos(4, 1, 4);

    private EntranceRouteTests() {
    }

    static void register() {
        ModGameTests.add("entrance_routes_at_a_splitter", AREA, 5, EntranceRouteTests::splitter);
        ModGameTests.add("entrance_routes_at_a_merger", AREA, 5, EntranceRouteTests::merger);
        ModGameTests.add("entrance_routes_at_a_lift", AREA, 5, EntranceRouteTests::lift);
        ModGameTests.add("entrance_belt_ends_at_junctions", AREA, 5, EntranceRouteTests::beltEnds);
    }

    /** Collected failures of one test. */
    private record Misses(GameTestHelper helper, List<String> found) {
        Misses(GameTestHelper helper) {
            this(helper, new ArrayList<>());
        }

        void check(boolean ok, String message) {
            if (!ok) {
                found.add(message);
            }
        }

        void equal(Object actual, Object expected, String message) {
            check(Objects.equals(actual, expected), message + ": expected " + expected + ", was " + actual);
        }

        void done() {
            helper.assertTrue(found.isEmpty(), String.join("; ", found));
            helper.succeed();
        }
    }

    private static BlockPos abs(GameTestHelper helper, BlockPos at) {
        return helper.absolutePos(at);
    }

    private static BeltRoute.Anchor anchor(GameTestHelper helper, BlockPos at, Optional<Direction> way) {
        return new BeltRoute.Anchor(abs(helper, at), way);
    }

    private static void ground(GameTestHelper helper) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    /**
     * Plans and places a route, then checks the shape at {@code curve} and the connection to {@code entrance}. Removes
     * the belts afterwards.
     */
    private static void route(Misses misses, String name, BeltRoute.Anchor start, BeltRoute.Anchor end, Direction look, BlockPos curve, BeltShape shape,
            BlockPos entrance, boolean out) {
        GameTestHelper helper = misses.helper();
        BeltRoute.Route route = BeltRoute.plan(helper.getLevel(), start, end, look);
        misses.check(route.placeable(), name + ": route placeable " + route.steps());
        BlockPos absCurve = abs(helper, curve);
        BeltShape planned = route.steps().stream().filter(step -> step.pos().equals(absCurve)).map(BeltRoute.Step::shape).findFirst().orElse(null);
        misses.equal(planned, shape, name + ": planned shape");
        for (BeltRoute.Step step : route.steps()) {
            helper.setBlock(ModGameTests.relative(helper, step.pos()), ModBlocks.SIMPLE_BELT.get().defaultBlockState()
                    .setValue(BeltBlock.FACING, step.facing()).setValue(BeltBlock.SHAPE, step.shape()));
        }
        BlockState laid = helper.getBlockState(curve);
        misses.equal(laid.is(ModBlocks.SIMPLE_BELT.get()) ? laid.getValue(BeltBlock.SHAPE) : null, shape, name + ": laid shape");
        if (laid.is(ModBlocks.SIMPLE_BELT.get())) {
            BeltEnds ends = ModGameTests.ends(helper, helper.absolutePos(curve));
            misses.equal(out ? ends.back() : ends.front(), BeltEnd.GATE, name + ": end at it");
        }
        BlockState entranceState = helper.getBlockState(entrance);
        Direction towards = Direction.getApproximateNearest(curve.getX() - entrance.getX(), 0, curve.getZ() - entrance.getZ());
        if (entranceState.hasProperty(JunctionBlock.SIDES.get(towards))) {
            misses.equal(entranceState.getValue(JunctionBlock.SIDES.get(towards)), GateLink.LINKED, name + ": its side");
        }
        BeltLinks.Lookup lookup = BeltRoute.lookup(helper.getLevel());
        long pos = absCurve.asLong();
        int belt = lookup.beltAt(pos);
        if (belt != BeltLinks.NONE) {
            long linked = out ? BeltLinks.from(lookup, pos, belt) : BeltLinks.next(lookup, pos, belt);
            misses.equal(BlockPos.of(linked), abs(helper, entrance), name + (out ? ": takes from it" : ": runs into it"));
        }
        for (BeltRoute.Step step : route.steps()) {
            helper.setBlock(ModGameTests.relative(helper, step.pos()), Blocks.AIR);
        }
    }

    private static void splitter(GameTestHelper helper) {
        Misses misses = new Misses(helper);
        ground(helper);
        helper.setBlock(AT, JunctionBlock.unlinked(ModBlocks.SPLITTER.get().defaultBlockState()).setValue(SplitterBlock.FACING, Direction.NORTH));
        entrances(misses, Direction.NORTH, List.of(Direction.NORTH, Direction.EAST, Direction.WEST), List.of(Direction.SOUTH));
        misses.done();
    }

    private static void merger(GameTestHelper helper) {
        Misses misses = new Misses(helper);
        ground(helper);
        helper.setBlock(AT, JunctionBlock.unlinked(ModBlocks.MERGER.get().defaultBlockState()).setValue(MergerBlock.FACING, Direction.NORTH));
        entrances(misses, Direction.NORTH, List.of(Direction.NORTH), List.of(Direction.SOUTH, Direction.EAST, Direction.WEST));
        misses.done();
    }

    /** Tests all outputs and inputs of the block at {@link #AT}. */
    private static void entrances(Misses misses, Direction facing, List<Direction> outs, List<Direction> ins) {
        GameTestHelper helper = misses.helper();
        for (Direction side : outs) {
            BlockPos first = AT.relative(side);
            String name = "out " + side;
            BeltRoute.Anchor expected = anchor(helper, first, Optional.of(side));
            misses.equal(BeltRoute.start(helper.getLevel(), abs(helper, AT), side), expected, name + ": click on its face");
            misses.equal(BeltRoute.start(helper.getLevel(), abs(helper, first.below()), Direction.UP), expected, name + ": click on the ground");
            Direction turn = side.getClockWise();
            route(misses, name + " straight", expected, anchor(helper, first.relative(side, 2), Optional.empty()), side, first, BeltShape.STRAIGHT, AT, true);
            route(misses, name + " curve", expected, anchor(helper, first.relative(turn, 2), Optional.empty()), turn, first, BeltShape.CURVE_RIGHT, AT, true);
        }
        for (Direction side : ins) {
            BlockPos last = AT.relative(side);
            Direction way = side.getOpposite();
            String name = "in " + side;
            BeltRoute.Anchor expected = anchor(helper, last, Optional.of(way));
            misses.equal(BeltRoute.end(helper.getLevel(), abs(helper, AT), side), expected, name + ": click on its face");
            misses.equal(BeltRoute.end(helper.getLevel(), abs(helper, last.below()), Direction.UP), expected, name + ": click on the ground");
            // coming from the side, i.e. a left curve
            Direction along = side.getCounterClockWise();
            BlockPos from = last.relative(along.getOpposite(), 2);
            route(misses, name + " straight", anchor(helper, last.relative(side, 2), Optional.empty()), expected, way, last, BeltShape.STRAIGHT, AT, false);
            BeltShape turnIn = way == along.getClockWise() ? BeltShape.CURVE_RIGHT : BeltShape.CURVE_LEFT;
            route(misses, name + " curve", anchor(helper, from, Optional.empty()), expected, along, last, turnIn, AT, false);
        }
    }

    private static void lift(GameTestHelper helper) {
        Misses misses = new Misses(helper);
        ground(helper);
        // inlet at AT with its port to the west, outlet above with its port to the east
        misses.check(ModBlocks.CARGO_LIFT.get().place(helper.getLevel(), abs(helper, AT), Direction.EAST), "inlet stands");
        misses.check(ModBlocks.CARGO_LIFT.get().place(helper.getLevel(), abs(helper, AT.above()), Direction.WEST), "outlet stands");
        BlockPos first = AT.above().east();
        BeltRoute.Anchor out = anchor(helper, first, Optional.of(Direction.EAST));
        misses.equal(BeltRoute.start(helper.getLevel(), abs(helper, AT.above()), Direction.EAST), out, "out: click on its face");
        helper.setBlock(first.below(), Blocks.STONE);
        misses.equal(BeltRoute.start(helper.getLevel(), abs(helper, first.below()), Direction.UP), out, "out: click on the ground");
        route(misses, "out straight", out, anchor(helper, first.east(2), Optional.empty()), Direction.EAST, first, BeltShape.STRAIGHT, AT.above(), true);
        route(misses, "out curve", out, anchor(helper, first.south(2), Optional.empty()), Direction.SOUTH, first, BeltShape.CURVE_RIGHT, AT.above(), true);
        helper.setBlock(first.below(), Blocks.AIR);
        BlockPos last = AT.west();
        BeltRoute.Anchor in = anchor(helper, last, Optional.of(Direction.EAST));
        misses.equal(BeltRoute.end(helper.getLevel(), abs(helper, AT), Direction.WEST), in, "in: click on its face");
        misses.equal(BeltRoute.end(helper.getLevel(), abs(helper, last.below()), Direction.UP), in, "in: click on the ground");
        route(misses, "in straight", anchor(helper, last.west(2), Optional.empty()), in, Direction.EAST, last, BeltShape.STRAIGHT, AT, false);
        route(misses, "in curve", anchor(helper, last.north(2), Optional.empty()), in, Direction.SOUTH, last, BeltShape.CURVE_LEFT, AT, false);
        misses.done();
    }

    /**
     * Belts at every side of a splitter and merger, straight and curved, placed before and after the block. They have
     * to be connected and must not have caps.
     */
    private static void beltEnds(GameTestHelper helper) {
        Misses misses = new Misses(helper);
        for (int kind = 0; kind < 3; kind++) {
            boolean merger = kind == 1;
            BlockState block = JunctionBlock.unlinked((kind == 0 ? ModBlocks.SPLITTER.get() : merger ? ModBlocks.MERGER.get() : ModBlocks.FILTER_SPLITTER.get())
                    .defaultBlockState()).setValue(SplitterBlock.FACING, Direction.NORTH);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                boolean out = merger ? side == Direction.NORTH : side != Direction.SOUTH;
                for (boolean curve : new boolean[] {false, true}) {
                    // a single curve would turn straight, so one at an output is placed after the block, and one at an
                    // input gets a belt behind it first
                    for (boolean blockFirst : curve && out ? new boolean[] {true} : new boolean[] {false, true}) {
                        Direction facing = out ? curve ? side.getClockWise() : side : side.getOpposite();
                        BeltShape shape = !curve ? BeltShape.STRAIGHT : out ? BeltShape.CURVE_RIGHT : BeltShape.CURVE_LEFT;
                        BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, facing)
                                .setValue(BeltBlock.SHAPE, shape);
                        BlockPos at = AT.relative(side);
                        BlockPos feeder = at.relative(facing.getCounterClockWise());
                        if (curve && !out) {
                            helper.setBlock(feeder, ModBlocks.SIMPLE_BELT.get().defaultBlockState()
                                    .setValue(BeltBlock.FACING, facing.getClockWise()));
                        }
                        if (blockFirst) {
                            helper.setBlock(AT, block);
                            helper.setBlock(at, belt);
                        } else {
                            helper.setBlock(at, belt);
                            helper.setBlock(AT, block);
                        }
                        String name = (kind == 0 ? "splitter " : merger ? "merger " : "filter splitter ") + (out ? "out " : "in ") + side + (curve ? " curve" : " straight")
                                + (blockFirst ? ", block first" : ", belt first");
                        BlockState laid = helper.getBlockState(at);
                        misses.equal(laid.getValue(BeltBlock.SHAPE), shape, name + ": shape");
                        BeltEnds ends = ModGameTests.ends(helper, helper.absolutePos(at));
                        misses.equal(out ? ends.back() : ends.front(), BeltEnd.GATE, name + ": end at the block");
                        misses.equal(helper.getBlockState(AT).getValue(JunctionBlock.SIDES.get(side)), GateLink.LINKED, name + ": side");
                        helper.setBlock(at, Blocks.AIR);
                        helper.setBlock(AT, Blocks.AIR);
                        helper.setBlock(feeder, Blocks.AIR);
                    }
                }
            }
        }
        misses.done();
    }
}
