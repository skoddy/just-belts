package com.skottie.justbelts.dev.gametest;

import java.util.List;

import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.CargoJunctionBlock;
import com.skottie.justbelts.conveyor.CargoJunctionBlock.Side;
import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.dev.gametest.CargoJunctionTests.Cargo;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.linecore.JunctionRule;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import static com.skottie.justbelts.dev.gametest.CargoJunctionTests.AREA;
import static com.skottie.justbelts.dev.gametest.CargoJunctionTests.AT;
import static com.skottie.justbelts.dev.gametest.CargoJunctionTests.LARGE;
import static com.skottie.justbelts.dev.gametest.CargoJunctionTests.assertSides;
import static com.skottie.justbelts.dev.gametest.CargoJunctionTests.belt;
import static com.skottie.justbelts.dev.gametest.CargoJunctionTests.line;
import static com.skottie.justbelts.dev.gametest.CargoJunctionTests.store;
import static net.minecraft.core.Direction.*;

/** A junction whose four sides all lead in, or all lead away: the one connected last is wrong. */
final class JunctionOneWayTests {
    private JunctionOneWayTests() {
    }

    static void register() {
        ModGameTests.add("junction_side_connected_last_of_four_is_wrong", AREA, 10, JunctionOneWayTests::last);
        ModGameTests.add("junction_wrong_side_follows_what_is_rebuilt", AREA, 10, JunctionOneWayTests::rebuilt);
        ModGameTests.add("junction_with_a_wrong_side_runs_once_a_side_turns", AREA, 400, JunctionOneWayTests::turned);
        ModGameTests.add("junction_wrong_side_leaves_priority_alone", AREA, 10, JunctionOneWayTests::priority);
        ModGameTests.add("junction_set_between_four_belts_has_one_wrong_side", AREA, 10, JunctionOneWayTests::between);
        ModGameTests.add("junction_one_way_test_structure_shows_both", LARGE, 100, JunctionOneWayTests::structure);
    }

    private static void connect(GameTestHelper helper, Direction side, boolean in) {
        helper.setBlock(AT.relative(side), belt(in ? side.getOpposite() : side, BeltShape.STRAIGHT));
    }

    /** All four sides, this one last. */
    private static void connectAll(GameTestHelper helper, Direction last, boolean in) {
        for (Direction side : List.of(last.getClockWise(), last.getOpposite(), last.getCounterClockWise(), last)) {
            assertWrong(helper, AT, null);
            connect(helper, side, in);
        }
    }

    private static void assertWrong(GameTestHelper helper, BlockPos at, @Nullable Direction wrong) {
        BlockState state = helper.getBlockState(at);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            helper.assertValueEqual(CargoJunctionBlock.wrong(state, side), side == wrong, side + " is wrong");
            boolean signed = side != wrong && state.getValue(CargoJunctionBlock.SIDES.get(side)) != Side.NONE;
            helper.assertValueEqual(CargoJunctionBlock.sign(state, side) != null, signed, side + " has a sign");
        }
    }

    private static void last(GameTestHelper helper) {
        for (boolean in : new boolean[] {true, false}) {
            for (Direction last : Direction.Plane.HORIZONTAL) {
                helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
                connectAll(helper, last, in);
                assertWrong(helper, AT, last);
                BlockState state = helper.getBlockState(AT);
                helper.assertTrue(CargoJunctionBlock.wrong(state.rotate(Rotation.CLOCKWISE_90), last.getClockWise()), "turned with the block");
                helper.assertTrue(CargoJunctionBlock.wrong(state.mirror(Mirror.LEFT_RIGHT), Mirror.LEFT_RIGHT.mirror(last)), "mirrored with the block");
                helper.setBlock(AT, Blocks.AIR);
                Direction.Plane.HORIZONTAL.forEach(side -> helper.setBlock(AT.relative(side), Blocks.AIR));
            }
        }
        helper.succeed();
    }

    private static void rebuilt(GameTestHelper helper) {
        helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
        connectAll(helper, SOUTH, true);
        helper.setBlock(AT.north(), Blocks.AIR);
        assertSides(helper, AT, Side.NONE, Side.IN, Side.IN, Side.IN);
        connect(helper, NORTH, true);
        assertWrong(helper, AT, NORTH);
        // a side that turns round counts as the last one too
        connect(helper, EAST, false);
        assertSides(helper, AT, Side.IN, Side.OUT, Side.IN, Side.IN);
        connect(helper, EAST, true);
        assertWrong(helper, AT, EAST);
        helper.succeed();
    }

    private static void turned(GameTestHelper helper) {
        CargoJunctionTests.sides(helper, AT, List.of(NORTH, EAST, WEST, SOUTH), List.of());
        assertWrong(helper, AT, SOUTH);
        Cargo cargo = new Cargo(helper).feed(AT.north(2), Items.IRON_INGOT).feed(AT.south(2), Items.GOLD_INGOT).limit(40);
        helper.runAfterDelay(100, () -> {
            assertWrong(helper, AT, SOUTH);
            line(helper, AT.west(), WEST, 2);
            cargo.end(AT.west(2), "west");
            assertSides(helper, AT, Side.IN, Side.IN, Side.IN, Side.OUT);
        });
        helper.runAfterDelay(380, () -> {
            helper.assertValueEqual(cargo.all("west"), 40, "every package comes out, also from the side that was wrong");
            helper.assertTrue(cargo.got("west", Items.IRON_INGOT) > 5 && cargo.got("west", Items.GOLD_INGOT) > 5, "from both sides, got " + cargo.got);
            helper.succeed();
        });
    }

    private static void priority(GameTestHelper helper) {
        helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
        store(helper).setRule(helper.absolutePos(AT), JunctionRule.PRIORITY);
        for (Direction side : List.of(NORTH, EAST, SOUTH)) {
            connect(helper, side, false);
        }
        store(helper).setFirst(helper.absolutePos(AT), EAST);
        assertSides(helper, AT, Side.OUT_SECOND, Side.OUT, Side.OUT_SECOND, Side.NONE);
        connect(helper, WEST, false);
        assertWrong(helper, AT, WEST);
        connect(helper, WEST, true);
        assertSides(helper, AT, Side.OUT_SECOND, Side.OUT, Side.OUT_SECOND, Side.IN);
        helper.succeed();
    }

    private static void between(GameTestHelper helper) {
        Direction.Plane.HORIZONTAL.forEach(side -> connect(helper, side, true));
        helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
        assertOneWrong(helper);
        // as a world from before has it
        BlockState unmarked = ModBlocks.CARGO_JUNCTION.get().defaultBlockState();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            unmarked = unmarked.setValue(CargoJunctionBlock.SIDES.get(side), Side.IN);
        }
        helper.setBlock(AT, unmarked);
        assertOneWrong(helper);
        helper.succeed();
    }

    private static void assertOneWrong(GameTestHelper helper) {
        BlockState state = helper.getBlockState(AT);
        long wrong = Direction.Plane.HORIZONTAL.stream().filter(side -> CargoJunctionBlock.wrong(state, side)).count();
        helper.assertValueEqual(wrong, 1L, "wrong sides");
    }

    private static void structure(GameTestHelper helper) {
        BlockPos origin = new BlockPos(0, 1, 0);
        TestStructures.ALL.get("junction_one_way").place(helper.getLevel(), helper.absolutePos(origin));
        helper.runAfterDelay(80, () -> {
            assertWrong(helper, origin.offset(TestStructures.ONE_WAY_IN), SOUTH);
            assertWrong(helper, origin.offset(TestStructures.ONE_WAY_OUT), SOUTH);
            helper.succeed();
        });
    }
}
