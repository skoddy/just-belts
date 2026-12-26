package com.skottie.justbelts.dev.gametest;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.LongStream;

import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltInput;
import com.skottie.justbelts.conveyor.BeltRoute;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.CargoJunctionBlock.Side;
import com.skottie.justbelts.conveyor.CargoVoidBlock;
import com.skottie.justbelts.conveyor.GateLink;
import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.dev.gametest.CargoJunctionTests.Cargo;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.JunctionRule;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import static com.skottie.justbelts.dev.gametest.CargoJunctionTests.*;
import static net.minecraft.core.Direction.*;

final class VoidTests {
    private VoidTests() {
    }

    static void register() {
        ModGameTests.add("void_destroys_what_arrives_at_every_side", AREA, 400, VoidTests::destroys);
        ModGameTests.add("void_stops_with_redstone_and_keeps_one", AREA, 600, VoidTests::stops);
        ModGameTests.add("void_stopped_keeps_two_from_each_of_two_belts", AREA, 400, VoidTests::stopsTwo);
        ModGameTests.add("void_shows_what_is_connected_at_each_side", AREA, 40, VoidTests::sides);
        ModGameTests.add("void_ends_a_route_at_any_side", AREA, 20, VoidTests::route);
        ModGameTests.add("void_after_a_lift_and_a_junction", AREA, 500, VoidTests::afterLiftAndJunction);
        ModGameTests.add("void_only_gets_the_rest_under_both_rules", AREA, 1050, VoidTests::rest);
        ModGameTests.add("void_goes_first_only_with_a_filter_or_priority", AREA, 900, VoidTests::first);
        ModGameTests.add("void_gives_nothing_back", AREA, 400, VoidTests::givesNothing);
        ModGameTests.add("void_set_onto_a_belt_takes_its_place", AREA, 400, VoidTests::replacesBelt);
        ModGameTests.add("void_works_after_reload", AREA, 400, VoidTests::reload);
        ModGameTests.add("void_takes_over_an_old_shredder", AREA, 10, VoidTests::oldBlock);
        ModGameTests.add("void_and_junction_take_each_others_place", AREA, 500, VoidTests::swapped);
        ModGameTests.add("void_above_a_ramp_still_comes_last", AREA, 400, VoidTests::aboveRamp);
        ModGameTests.add("void_turns_the_joins_that_lead_to_it", AREA, 300, VoidTests::turnsJoins);
        ModGameTests.add("void_gives_no_lift_anything", AREA, 300, VoidTests::liftBehind);
        ModGameTests.add("void_ends_a_lane_of_a_crossing", AREA, 400, VoidTests::crossing);
        ModGameTests.add("void_catches_up_when_its_chunk_is_back", AREA, 100, VoidTests::chunkBack);
        ModGameTests.add("void_test_structure_destroys_the_surplus", LARGE, 2000, VoidTests::structure);
    }

    private static void assertLinks(GameTestHelper helper, BlockPos at, GateLink north, GateLink east, GateLink south, GateLink west) {
        Map<Direction, GateLink> expected = new TreeMap<>(Map.of(NORTH, north, EAST, east, SOUTH, south, WEST, west));
        Map<Direction, GateLink> actual = new TreeMap<>();
        CargoVoidBlock.SIDES.forEach((side, property) -> actual.put(side, helper.getBlockState(at).getValue(property)));
        helper.assertValueEqual(actual, expected, "the sides at " + at.toShortString());
    }

    /** Packages on a row of belts, with the one that already reaches into the block after it. */
    private static int on(GameTestHelper helper, BlockPos from, Direction way, int length) {
        Set<Long> row = new HashSet<>();
        for (int step = 0; step < length; step++) {
            row.add(helper.absolutePos(from.relative(way, step)).asLong());
        }
        int[] packages = {0};
        store(helper).graph().forEachCargo((pos, distance, cargo) -> packages[0] += row.contains(pos) ? 1 : 0);
        return packages[0];
    }

    private static void destroys(GameTestHelper helper) {
        Cargo cargo = new Cargo(helper).limit(120);
        for (Direction side : Plane.HORIZONTAL) {
            line(helper, AT.relative(side, 3), side.getOpposite(), 3);
            cargo.feed(AT.relative(side, 3), Items.IRON_INGOT);
        }
        build(helper, builder -> builder.set(ModItems.CARGO_VOID.get(), AT));
        assertLinks(helper, AT, GateLink.LINKED, GateLink.LINKED, GateLink.LINKED, GateLink.LINKED);
        helper.runAfterDelay(350, () -> {
            helper.assertValueEqual(cargo.fed(), 120, "packages fed");
            for (Direction side : Plane.HORIZONTAL) {
                helper.assertValueEqual(on(helper, AT.relative(side, 3), side.getOpposite(), 3), 0, "packages on the belts from the " + side);
            }
            helper.assertValueEqual(inside(helper, AT), 0, "packages inside");
            helper.assertEntityNotPresent(EntityTypes.ITEM);
            helper.succeed();
        });
    }

    private static void stops(GameTestHelper helper) {
        line(helper, AT.west(3), EAST, 3);
        build(helper, builder -> builder.set(ModItems.CARGO_VOID.get(), AT));
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT);
        int[] stoppedAt = {0};
        helper.runAfterDelay(100, () -> helper.setBlock(AT.north(), Blocks.REDSTONE_BLOCK));
        helper.runAfterDelay(250, () -> {
            helper.assertBlockProperty(AT, CargoVoidBlock.POWERED, true);
            helper.assertValueEqual(inside(helper, AT), 1, "packages inside while stopped");
            helper.assertValueEqual(on(helper, AT.west(3), EAST, 3), 4, "packages in the queue");
            helper.assertTrue(BeltInput.after(helper.getLevel(), helper.absolutePos(AT.west())) == null, "no yellow lamps over the red ones");
            stoppedAt[0] = cargo.fed();
        });
        helper.runAfterDelay(300, () -> {
            helper.assertValueEqual(cargo.fed(), stoppedAt[0], "nothing moves while stopped");
            helper.assertValueEqual(inside(helper, AT), 1, "still one inside");
            helper.setBlock(AT.north(), Blocks.AIR);
        });
        helper.runAfterDelay(400, () -> {
            helper.assertBlockProperty(AT, CargoVoidBlock.POWERED, false);
            helper.assertTrue(cargo.fed() > stoppedAt[0] + 10, "goes on without the signal");
            // placed beside a signal it stands still from the start
            helper.setBlock(AT.south(2).east(), Blocks.REDSTONE_BLOCK);
            helper.setBlock(AT.south(2), ModBlocks.CARGO_VOID.get());
            helper.assertBlockProperty(AT.south(2), CargoVoidBlock.POWERED, true);
            helper.succeed();
        });
    }

    private static void stopsTwo(GameTestHelper helper) {
        Cargo cargo = new Cargo(helper);
        for (Direction side : List.of(WEST, NORTH)) {
            line(helper, AT.relative(side, 3), side.getOpposite(), 3);
            cargo.feed(AT.relative(side, 3), Items.IRON_INGOT);
        }
        helper.setBlock(AT.above(), Blocks.REDSTONE_BLOCK);
        helper.setBlock(AT, ModBlocks.CARGO_VOID.get());
        int[] stoppedAt = {0};
        helper.runAfterDelay(200, () -> {
            helper.assertValueEqual(inside(helper, AT), 4, "packages inside while stopped");
            stoppedAt[0] = cargo.fed();
            helper.setBlock(AT.above(), Blocks.AIR);
        });
        helper.runAfterDelay(300, () -> {
            helper.assertTrue(cargo.fed() > stoppedAt[0] + 20, "both go on without the signal");
            helper.assertEntityNotPresent(EntityTypes.ITEM);
            helper.succeed();
        });
    }

    /** Belts in and away, a ramp from below, a junction and both ends of a lift. A belt that passes by does not count. */
    private static void sides(GameTestHelper helper) {
        BlockPos junction = new BlockPos(6, 2, 2);
        BlockPos atJunction = junction.west();
        BlockPos low = new BlockPos(3, 1, 7);
        BlockPos atOutlet = low.above(2).east();
        BlockPos atInlet = low.west();
        for (BlockPos at : List.of(AT, atJunction, atOutlet, atInlet)) {
            helper.setBlock(at, ModBlocks.CARGO_VOID.get());
            assertLinks(helper, at, GateLink.NONE, GateLink.NONE, GateLink.NONE, GateLink.NONE);
        }
        helper.setBlock(AT.west(), belt(EAST, BeltShape.STRAIGHT));
        helper.setBlock(AT.east(), belt(EAST, BeltShape.STRAIGHT));
        helper.setBlock(AT.south().below(), belt(NORTH, BeltShape.RAMP_UP));
        helper.setBlock(AT.north(), belt(EAST, BeltShape.STRAIGHT));
        assertLinks(helper, AT, GateLink.NONE, GateLink.WRONG, GateLink.LINKED, GateLink.LINKED);
        helper.setBlock(AT.west(), Blocks.AIR);
        helper.setBlock(AT.east(), Blocks.AIR);
        assertLinks(helper, AT, GateLink.NONE, GateLink.NONE, GateLink.LINKED, GateLink.NONE);
        build(helper, builder -> {
            for (int step = 0; step < 3; step++) {
                // the port lies towards the player
                builder.look(step == 2 ? WEST : EAST);
                builder.set(ModItems.CARGO_LIFT.get(), low.above(step));
                if (step == 0) {
                    assertLinks(helper, atInlet, GateLink.NONE, GateLink.NONE, GateLink.NONE, GateLink.NONE);
                }
            }
        });
        helper.setBlock(junction, ModBlocks.CARGO_JUNCTION.get());
        helper.setBlock(junction.east(), belt(WEST, BeltShape.STRAIGHT));
        helper.runAfterDelay(20, () -> {
            assertSides(helper, junction, Side.NONE, Side.IN, Side.NONE, Side.OUT);
            assertLinks(helper, atJunction, GateLink.NONE, GateLink.LINKED, GateLink.NONE, GateLink.NONE);
            // nothing feeds the lift, so one end gives and the other one takes
            assertLinks(helper, atOutlet, GateLink.NONE, GateLink.NONE, GateLink.NONE, GateLink.LINKED);
            assertLinks(helper, atInlet, GateLink.NONE, GateLink.WRONG, GateLink.NONE, GateLink.NONE);
            helper.setBlock(junction, Blocks.AIR);
            assertLinks(helper, atJunction, GateLink.NONE, GateLink.NONE, GateLink.NONE, GateLink.NONE);
            helper.succeed();
        });
    }

    private static void route(GameTestHelper helper) {
        build(helper, builder -> {
            builder.set(ModItems.CARGO_VOID.get(), AT);
            builder.belts(AT.west().north(3), AT.west());
        });
        helper.assertBlockProperty(AT.west(), BeltBlock.FACING, EAST);
        assertLinks(helper, AT, GateLink.NONE, GateLink.NONE, GateLink.NONE, GateLink.LINKED);
        // the clicked side decides, even with another line that could take the belt
        line(helper, AT.east().south(), SOUTH, 2);
        for (Direction side : List.of(NORTH, EAST, SOUTH)) {
            helper.assertValueEqual(BeltRoute.end(helper.getLevel(), helper.absolutePos(AT), side),
                    new BeltRoute.Anchor(helper.absolutePos(AT.relative(side)), Optional.of(side.getOpposite())), "the end at the side to the " + side);
        }
        helper.succeed();
    }

    private static void afterLiftAndJunction(GameTestHelper helper) {
        BlockPos low = new BlockPos(3, 1, 2);
        BlockPos junction = new BlockPos(3, 1, 6);
        BlockPos afterLift = low.east().above(2);
        build(helper, builder -> {
            builder.belts(low.west(3), low.west());
            for (int step = 0; step < 3; step++) {
                // the port lies towards the player
                builder.look(step == 2 ? WEST : EAST);
                builder.set(ModItems.CARGO_LIFT.get(), low.above(step));
            }
            builder.junction(junction, EAST);
            builder.belts(junction.west(3), junction.west());
            for (BlockPos before : List.of(low.above(2), junction)) {
                builder.click(ModItems.CARGO_VOID.get(), before, EAST);
            }
        });
        Cargo cargo = new Cargo(helper).feed(low.west(3), Items.IRON_INGOT).feed(junction.west(3), Items.COPPER_INGOT).limit(40);
        helper.runAfterDelay(400, () -> {
            for (BlockPos at : List.of(afterLift, junction.east())) {
                assertLinks(helper, at, GateLink.NONE, GateLink.NONE, GateLink.NONE, GateLink.LINKED);
                helper.assertValueEqual(inside(helper, at), 0, "packages inside at " + at.toShortString());
            }
            assertSides(helper, junction, Side.NONE, Side.OUT, Side.NONE, Side.IN);
            helper.assertValueEqual(cargo.fed(), 40, "packages fed");
            helper.assertValueEqual(on(helper, low.west(3), EAST, 3) + on(helper, junction.west(3), EAST, 3) + on(helper, low, UP, 3)
                    + inside(helper, junction), 0, "packages left");
            helper.assertEntityNotPresent(EntityTypes.ITEM);
            helper.succeed();
        });
    }

    /** West in, south out, the void straight on. */
    private static BlockPos junctionWithVoid(GameTestHelper helper, int z, JunctionRule rule, Cargo cargo) {
        BlockPos junction = new BlockPos(4, 1, z);
        build(helper, builder -> {
            builder.junction(junction, EAST);
            builder.belts(junction.west(3), junction.west());
            builder.belts(junction.south(), junction.south(2));
            // straight on, where the rules alone would send everything
            builder.click(ModItems.CARGO_VOID.get(), junction, EAST);
        });
        store(helper).setRule(helper.absolutePos(junction), rule);
        cargo.feed(junction.west(3), Items.IRON_INGOT).end(junction.south(2), "end");
        return junction;
    }

    private static void rest(GameTestHelper helper) {
        for (JunctionRule rule : List.of(JunctionRule.BALANCE, JunctionRule.PRIORITY)) {
            Cargo cargo = new Cargo(helper).limit(30);
            BlockPos junction = junctionWithVoid(helper, rule == JunctionRule.BALANCE ? 1 : 5, rule, cargo);
            helper.runAfterDelay(350, () -> {
                helper.assertValueEqual(cargo.all("end"), 30, rule + ": all go to the other output");
                cargo.closed.add("end");
                cargo.limit(80);
            });
            helper.runAfterDelay(1000, () -> {
                helper.assertValueEqual(cargo.fed(), 80, rule + ": nothing jams");
                helper.assertValueEqual(cargo.all("end"), 30, rule + ": the end is closed");
                helper.assertValueEqual(on(helper, junction.west(3), EAST, 3) + inside(helper, junction), 0, rule + ": packages before the void");
                if (rule == JunctionRule.PRIORITY) {
                    helper.succeed();
                }
            });
        }
    }

    private static void first(GameTestHelper helper) {
        Cargo filtered = new Cargo(helper).limit(20);
        BlockPos sorter = junctionWithVoid(helper, 1, JunctionRule.BALANCE, filtered);
        store(helper).setFilter(helper.absolutePos(sorter), EAST, ItemFilter.of(Items.IRON_INGOT));
        Cargo clicked = new Cargo(helper).limit(20);
        BlockPos priority = junctionWithVoid(helper, 5, JunctionRule.PRIORITY, clicked);
        store(helper).setFirst(helper.absolutePos(priority), EAST);
        helper.runAfterDelay(400, () -> {
            for (Cargo cargo : List.of(filtered, clicked)) {
                helper.assertValueEqual(cargo.fed(), 20, "packages fed");
                cargo.nothing("end");
            }
            // the click does not count with Balance
            store(helper).setRule(helper.absolutePos(priority), JunctionRule.BALANCE);
            clicked.limit(40);
        });
        helper.runAfterDelay(800, () -> {
            helper.assertValueEqual(clicked.all("end"), 20, "all to the other output with Balance");
            helper.succeed();
        });
    }

    private static void givesNothing(GameTestHelper helper) {
        line(helper, AT.west(3), EAST, 3);
        helper.setBlock(AT, ModBlocks.CARGO_VOID.get());
        line(helper, AT.east(), EAST, 3);
        helper.setBlock(AT.above(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, DOWN));
        helper.setBlock(AT.south(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, NORTH));
        for (BlockPos hopper : List.of(AT.above(), AT.south())) {
            helper.getBlockEntity(hopper, HopperBlockEntity.class).setItem(0, new ItemStack(Items.IRON_INGOT, 5));
        }
        helper.setBlock(AT.below(), Blocks.HOPPER);
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT);
        helper.runAfterDelay(300, () -> {
            helper.assertTrue(cargo.fed() > 30, "the void runs, fed " + cargo.fed());
            helper.assertValueEqual(on(helper, AT.east(), EAST, 3), 0, "packages on the belt that starts there");
            for (BlockPos hopper : List.of(AT.above(), AT.south())) {
                helper.assertValueEqual(helper.getBlockEntity(hopper, HopperBlockEntity.class).countItem(Items.IRON_INGOT), 5, "items left in the hopper");
            }
            helper.assertTrue(helper.getBlockEntity(AT.below(), HopperBlockEntity.class).isEmpty(), "nothing in the hopper below");
            helper.assertEntityNotPresent(EntityTypes.ITEM);
            helper.succeed();
        });
    }

    /** The replaced belt's package and the one waiting in a stopped void are not lost with the block. */
    private static void replacesBelt(GameTestHelper helper) {
        line(helper, AT.west(3), EAST, 3);
        helper.setBlock(AT.north(), Blocks.REDSTONE_BLOCK);
        helper.setBlock(AT, ModBlocks.CARGO_VOID.get());
        new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT).limit(2);
        helper.runAfterDelay(150, () -> {
            helper.assertValueEqual(inside(helper, AT), 1, "packages inside");
            helper.setBlock(AT, belt(EAST, BeltShape.STRAIGHT));
        });
        helper.runAfterDelay(250, () -> {
            helper.assertItemEntityCountIs(Items.IRON_INGOT, AT, 3, 1);
            helper.assertValueEqual(on(helper, AT.west(3), EAST, 4), 1, "the other package on the belts");
            helper.setBlock(AT, ModBlocks.CARGO_VOID.get());
            helper.assertValueEqual(inside(helper, AT), 1, "the belt's package is inside");
            helper.succeed();
        });
    }

    /** With and without telling the old block that it goes, as commands and structures do. */
    private static void swapped(GameTestHelper helper) {
        Cargo cargo = new Cargo(helper);
        int[] ways = {Block.UPDATE_ALL, Block.UPDATE_CLIENTS};
        BlockState cargoVoid = ModBlocks.CARGO_VOID.get().defaultBlockState();
        for (int row = 0; row < ways.length; row++) {
            BlockPos toJunction = new BlockPos(4, 1, 1 + row);
            BlockPos toVoid = new BlockPos(4, 1, 4 + row);
            BlockPos onBelt = new BlockPos(4, 1, 7 + row);
            for (BlockPos at : List.of(toJunction, toVoid, onBelt)) {
                line(helper, at.west(3), EAST, 3);
                line(helper, at.east(), EAST, 3);
                cargo.feed(at.west(3), Items.IRON_INGOT).end(at.east(3), at.toShortString());
            }
            helper.setBlock(onBelt, belt(EAST, BeltShape.STRAIGHT));
            helper.setBlock(toJunction, cargoVoid);
            helper.setBlock(toVoid, ModBlocks.CARGO_JUNCTION.get());
            helper.getLevel().setBlock(helper.absolutePos(toJunction), ModBlocks.CARGO_JUNCTION.get().defaultBlockState(), ways[row]);
            helper.getLevel().setBlock(helper.absolutePos(toVoid), cargoVoid, ways[row]);
            helper.getLevel().setBlock(helper.absolutePos(onBelt), cargoVoid, ways[row]);
        }
        helper.runAfterDelay(200, () -> cargo.limit(cargo.fed()));
        helper.runAfterDelay(400, () -> {
            int arrived = 0;
            for (int row = 0; row < ways.length; row++) {
                arrived += cargo.all(new BlockPos(4, 1, 1 + row).toShortString());
                for (BlockPos at : List.of(new BlockPos(4, 1, 4 + row), new BlockPos(4, 1, 7 + row))) {
                    cargo.nothing(at.toShortString());
                    helper.assertValueEqual(on(helper, at.west(3), EAST, 3) + inside(helper, at), 0, "packages before the void at " + at.toShortString());
                }
            }
            // six lines were fed alike, two of them lead on
            helper.assertTrue(Math.abs(3 * arrived - cargo.fed()) <= 12, "all of the junctions' packages, got " + arrived + " of " + cargo.fed());
            helper.assertTrue(arrived > 40, "the junctions run, got " + arrived);
            helper.succeed();
        });
    }

    private static void aboveRamp(GameTestHelper helper) {
        for (JunctionRule rule : List.of(JunctionRule.BALANCE, JunctionRule.PRIORITY)) {
            BlockPos junction = new BlockPos(4, 2, rule == JunctionRule.BALANCE ? 1 : 5);
            line(helper, junction.west(3), EAST, 3);
            helper.setBlock(junction, ModBlocks.CARGO_JUNCTION.get());
            helper.setBlock(junction.east().below(), belt(EAST, BeltShape.RAMP_DOWN));
            line(helper, junction.east(2).below(), EAST, 2);
            helper.setBlock(junction.east(), ModBlocks.CARGO_VOID.get());
            store(helper).setRule(helper.absolutePos(junction), rule);
            Cargo cargo = new Cargo(helper).feed(junction.west(3), Items.IRON_INGOT).end(junction.east(3).below(), "ramp").limit(30);
            helper.runAfterDelay(350, () -> {
                helper.assertValueEqual(cargo.all("ramp"), 30, rule + ": all go down the ramp");
                if (rule == JunctionRule.PRIORITY) {
                    helper.succeed();
                }
            });
        }
    }

    private static void turnsJoins(GameTestHelper helper) {
        BlockPos next = AT.east();
        build(helper, builder -> {
            builder.junction(next, WEST);
            builder.junction(AT, WEST);
            builder.belts(AT.west(3), AT.west());
        });
        helper.runAfterDelay(BUILT, () -> {
            assertSides(helper, AT, Side.NONE, Side.IN, Side.NONE, Side.IN);
            build(helper, builder -> builder.click(ModItems.CARGO_VOID.get(), next, EAST));
        });
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT);
        helper.runAfterDelay(250, () -> {
            assertSides(helper, AT, Side.NONE, Side.OUT, Side.NONE, Side.IN);
            assertSides(helper, next, Side.NONE, Side.OUT, Side.NONE, Side.IN);
            helper.assertTrue(cargo.fed() > 30, "the void gets everything, fed " + cargo.fed());
            helper.succeed();
        });
    }

    /** The lift's lower end opens to the void. */
    private static void liftBehind(GameTestHelper helper) {
        line(helper, AT.west(3), EAST, 3);
        helper.setBlock(AT, ModBlocks.CARGO_VOID.get());
        BlockPos low = AT.east();
        build(helper, builder -> {
            for (int step = 0; step < 3; step++) {
                // the port lies towards the player
                builder.look(step == 2 ? WEST : EAST);
                builder.set(ModItems.CARGO_LIFT.get(), low.above(step));
            }
        });
        line(helper, low.above(2).east(), EAST, 2);
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT).end(low.above(2).east(2), "lift");
        helper.runAfterDelay(250, () -> {
            helper.assertTrue(cargo.fed() > 30, "the void runs, fed " + cargo.fed());
            cargo.nothing("lift");
            helper.assertValueEqual(on(helper, low, UP, 3), 0, "packages in the lift");
            helper.succeed();
        });
    }

    private static void crossing(GameTestHelper helper) {
        line(helper, AT.west(3), EAST, 3);
        line(helper, AT.north(3), SOUTH, 3);
        line(helper, AT.south(), SOUTH, 3);
        helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
        helper.setBlock(AT.east(), ModBlocks.CARGO_VOID.get());
        store(helper).setRule(helper.absolutePos(AT), JunctionRule.CROSSING);
        Cargo destroyed = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT);
        Cargo across = new Cargo(helper).feed(AT.north(3), Items.COPPER_INGOT).end(AT.south(3), "across");
        int[] before = new int[2];
        helper.runAfterDelay(150, () -> {
            helper.assertTrue(destroyed.fed() > 15, "the lane to the void runs, fed " + destroyed.fed());
            helper.setBlock(AT.east(2), Blocks.REDSTONE_BLOCK);
        });
        helper.runAfterDelay(220, () -> {
            before[0] = destroyed.fed();
            before[1] = across.all("across");
        });
        helper.runAfterDelay(350, () -> {
            helper.assertValueEqual(destroyed.fed(), before[0], "its lane stands with it");
            helper.assertTrue(across.all("across") > before[1] + 10, "the other lane goes on");
            across.only("across", Items.COPPER_INGOT);
            helper.succeed();
        });
    }

    /** Blocks that change without telling the store, as in a chunk that was not loaded. */
    private static void chunkBack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        line(helper, AT.west(3), EAST, 3);
        helper.setBlock(AT, ModBlocks.CARGO_VOID.get());
        level.setBlock(helper.absolutePos(AT), Blocks.AIR.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
        BeltManager.onChunkLoad(level, ChunkPos.containing(helper.absolutePos(AT)));
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT);
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(cargo.fed() <= 4, "nothing is destroyed where no void stands, fed " + cargo.fed());
            helper.succeed();
        });
    }

    private static void reload(GameTestHelper helper) {
        BlockPos stopped = AT.south(3);
        for (BlockPos at : List.of(AT, stopped)) {
            line(helper, at.west(3), EAST, 3);
            helper.setBlock(at, ModBlocks.CARGO_VOID.get());
        }
        helper.setBlock(stopped.east(), Blocks.REDSTONE_BLOCK);
        new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT);
        new Cargo(helper).feed(stopped.west(3), Items.IRON_INGOT);
        helper.runAfterDelay(200, () -> {
            helper.assertValueEqual(inside(helper, stopped), 1, "one waits inside");
            RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, helper.getLevel().registryAccess());
            CompoundTag saved = (CompoundTag) BeltManager.CODEC.encodeStart(ops, BeltManager.get(helper.getLevel())).getOrThrow();
            assertWorks(helper, saved, ops, AT, stopped);
            CompoundTag belts = saved.getCompoundOrEmpty("stores").getCompoundOrEmpty("belts");
            // as an old save had all of them, open to the west
            long[] cells = belts.getLongArray("voids").orElseThrow();
            List<Long> stoppedCells = LongStream.of(belts.getLongArray("stopped_voids").orElseThrow()).boxed().toList();
            belts.remove("voids");
            belts.remove("stopped_voids");
            belts.putLongArray("shredder_cells", cells);
            belts.putIntArray("shredders", LongStream.of(cells).mapToInt(cell -> WEST.get2DDataValue() | (stoppedCells.contains(cell) ? 4 : 0)).toArray());
            assertWorks(helper, saved, ops, AT, stopped);
            helper.succeed();
        });
    }

    private static void assertWorks(GameTestHelper helper, CompoundTag saved, RegistryOps<Tag> ops, BlockPos at, BlockPos stopped) {
        // loading keeps the arrays and changes them
        BeltGraph loaded = BeltStore.of(BeltManager.CODEC.parse(ops, saved.copy()).getOrThrow().boundTo(helper.getLevel())).graph();
        long running = helper.absolutePos(at.west(3)).asLong();
        long waiting = helper.absolutePos(stopped.west(3)).asLong();
        loaded.addFeedPoint(running);
        loaded.addFeedPoint(waiting);
        int[] fed = new int[2];
        for (int tick = 0; tick < 300; tick++) {
            fed[0] += loaded.feed(running, id(helper, Items.IRON_INGOT)) ? 1 : 0;
            fed[1] += loaded.feed(waiting, id(helper, Items.IRON_INGOT)) ? 1 : 0;
            loaded.tick();
        }
        helper.assertTrue(fed[0] > 30, "goes on after loading, fed " + fed[0]);
        helper.assertTrue(fed[1] <= 1, "the stopped one stands still after loading, fed " + fed[1]);
        helper.assertValueEqual(loaded.buffered(helper.absolutePos(stopped).asLong()), 1, "still one inside");
    }

    private static void oldBlock(GameTestHelper helper) {
        CompoundTag old = new CompoundTag();
        old.putString("Name", "justbelts:cargo_shredder");
        CompoundTag properties = new CompoundTag();
        properties.putString("facing", "west");
        properties.putString("link", "linked");
        properties.putString("powered", "true");
        old.put("Properties", properties);
        BlockState loaded = BlockState.CODEC.parse(NbtOps.INSTANCE, old).getPartialOrThrow();
        helper.assertValueEqual(loaded, ModBlocks.CARGO_VOID.get().defaultBlockState().setValue(CargoVoidBlock.POWERED, true), "the block that was a shredder");
        CompoundTag item = new CompoundTag();
        item.putString("id", "justbelts:cargo_shredder");
        ItemStack stack = ItemStack.CODEC.parse(RegistryOps.create(NbtOps.INSTANCE, helper.getLevel().registryAccess()), item).getOrThrow();
        helper.assertTrue(stack.is(ModItems.CARGO_VOID.get()), "the item that was a shredder, got " + stack);
        helper.succeed();
    }

    private static void structure(GameTestHelper helper) {
        BlockPos origin = new BlockPos(0, 1, 0);
        TestStructures.ALL.get("cargo_void").place(helper.getLevel(), helper.absolutePos(origin));
        BlockPos stopped = origin.offset(TestStructures.VOID_STOPPED);
        int feed = TestStructures.RULES_FEED;
        helper.succeedWhen(() -> {
            for (Direction side : Plane.HORIZONTAL) {
                assertAllGone(helper, origin.offset(TestStructures.VOID_ALONE), side);
            }
            for (BlockPos at : List.of(TestStructures.VOID_SPARE, TestStructures.VOID_FULL)) {
                assertAllGone(helper, origin.offset(at), WEST);
            }
            helper.assertValueEqual(helper.getBlockEntity(origin.offset(TestStructures.VOID_SPARE).east(TestStructures.RULES_CHEST),
                    ChestBlockEntity.class).countItem(Items.IRON_INGOT), feed, "all in the chest that has room");
            helper.assertValueEqual(inside(helper, stopped), 1, "one waits in the stopped void");
            int left = helper.getBlockEntity(stopped.west(TestStructures.RULES_CHEST), ChestBlockEntity.class).countItem(Items.IRON_INGOT);
            helper.assertValueEqual(left + on(helper, stopped.west(2), EAST, 2) + 1, feed, "nothing destroyed while stopped");
        });
    }

    private static void assertAllGone(GameTestHelper helper, BlockPos at, Direction side) {
        helper.assertTrue(helper.getBlockEntity(at.relative(side, TestStructures.RULES_CHEST), ChestBlockEntity.class).isEmpty(), "all sent to " + at + " from the " + side);
        helper.assertValueEqual(on(helper, at.relative(side, 2), side.getOpposite(), 2) + inside(helper, at), 0, "packages on the way to " + at);
    }
}
