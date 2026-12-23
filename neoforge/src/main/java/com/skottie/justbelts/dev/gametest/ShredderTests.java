package com.skottie.justbelts.dev.gametest;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltInput;
import com.skottie.justbelts.conveyor.BeltRoute;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.CargoJunctionBlock.Side;
import com.skottie.justbelts.conveyor.CargoShredderBlock;
import com.skottie.justbelts.conveyor.GateLink;
import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.dev.gametest.CargoJunctionTests.Builder;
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

final class ShredderTests {
    private ShredderTests() {
    }

    static void register() {
        ModGameTests.add("shredder_destroys_what_arrives", AREA, 400, ShredderTests::destroys);
        ModGameTests.add("shredder_stops_with_redstone_and_keeps_one", AREA, 600, ShredderTests::stops);
        ModGameTests.add("shredder_faces_what_was_clicked", AREA, 20, ShredderTests::faces);
        ModGameTests.add("shredder_ends_a_route_at_its_opening", AREA, 20, ShredderTests::route);
        ModGameTests.add("shredder_after_a_lift_and_a_junction", AREA, 500, ShredderTests::afterLiftAndJunction);
        ModGameTests.add("shredder_only_gets_the_rest_under_both_rules", AREA, 1050, ShredderTests::rest);
        ModGameTests.add("shredder_goes_first_only_with_a_filter_or_priority", AREA, 900, ShredderTests::first);
        ModGameTests.add("shredder_gives_nothing_back", AREA, 400, ShredderTests::givesNothing);
        ModGameTests.add("shredder_set_onto_a_belt_takes_its_place", AREA, 400, ShredderTests::replacesBelt);
        ModGameTests.add("shredder_works_after_reload", AREA, 400, ShredderTests::reload);
        ModGameTests.add("shredder_and_junction_take_each_others_place", AREA, 500, ShredderTests::swapped);
        ModGameTests.add("shredder_turned_round_takes_from_its_new_opening", AREA, 300, ShredderTests::turned);
        ModGameTests.add("shredder_above_a_ramp_still_comes_last", AREA, 400, ShredderTests::aboveRamp);
        ModGameTests.add("shredder_turns_the_joins_that_lead_to_it", AREA, 300, ShredderTests::turnsJoins);
        ModGameTests.add("shredder_gives_no_lift_anything", AREA, 300, ShredderTests::liftBehind);
        ModGameTests.add("shredder_ends_a_lane_of_a_crossing", AREA, 400, ShredderTests::crossing);
        ModGameTests.add("shredder_catches_up_when_its_chunk_is_back", AREA, 100, ShredderTests::chunkBack);
        ModGameTests.add("shredder_test_structure_destroys_the_surplus", LARGE, 2000, ShredderTests::structure);
    }

    private static void shredder(Builder builder, BlockPos at, Direction mouth) {
        builder.look(mouth.getOpposite());
        builder.set(ModItems.CARGO_SHREDDER.get(), at);
        assertShredder(builder.helper(), at, mouth);
    }

    private static void assertShredder(GameTestHelper helper, BlockPos at, Direction mouth) {
        helper.assertBlockPresent(ModBlocks.CARGO_SHREDDER.get(), at);
        helper.assertBlockProperty(at, CargoShredderBlock.FACING, mouth);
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
        line(helper, AT.west(3), EAST, 3);
        build(helper, builder -> shredder(builder, AT, WEST));
        helper.assertBlockProperty(AT, CargoShredderBlock.LINK, GateLink.LINKED);
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT).limit(30);
        helper.runAfterDelay(350, () -> {
            helper.assertValueEqual(cargo.fed(), 30, "packages fed");
            helper.assertValueEqual(on(helper, AT.west(3), EAST, 3), 0, "packages on the belts");
            helper.assertValueEqual(inside(helper, AT), 0, "packages inside");
            helper.assertEntityNotPresent(EntityTypes.ITEM);
            helper.succeed();
        });
    }

    private static void stops(GameTestHelper helper) {
        line(helper, AT.west(3), EAST, 3);
        build(helper, builder -> shredder(builder, AT, WEST));
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT);
        int[] stoppedAt = {0};
        helper.runAfterDelay(100, () -> helper.setBlock(AT.north(), Blocks.REDSTONE_BLOCK));
        helper.runAfterDelay(250, () -> {
            helper.assertBlockProperty(AT, CargoShredderBlock.POWERED, true);
            assertTurns(helper, AT, false);
            helper.assertValueEqual(inside(helper, AT), 1, "packages inside while stopped");
            helper.assertValueEqual(on(helper, AT.west(3), EAST, 3), 4, "packages in the queue");
            helper.assertValueEqual(BeltInput.after(helper.getLevel(), helper.absolutePos(AT.west())), new BeltInput(helper.absolutePos(AT), WEST, false),
                    "the lamps that turn yellow");
            stoppedAt[0] = cargo.fed();
        });
        helper.runAfterDelay(300, () -> {
            helper.assertValueEqual(cargo.fed(), stoppedAt[0], "nothing moves while stopped");
            helper.assertValueEqual(inside(helper, AT), 1, "still one inside");
            helper.setBlock(AT.north(), Blocks.AIR);
        });
        helper.runAfterDelay(400, () -> {
            helper.assertBlockProperty(AT, CargoShredderBlock.POWERED, false);
            helper.assertTrue(cargo.fed() > stoppedAt[0] + 10, "goes on without the signal");
            // placed beside a signal it stands still from the start
            helper.setBlock(AT.south(2).east(), Blocks.REDSTONE_BLOCK);
            helper.setBlock(AT.south(2), ModBlocks.CARGO_SHREDDER.get());
            helper.assertBlockProperty(AT.south(2), CargoShredderBlock.POWERED, true);
            helper.succeed();
        });
    }

    private static void faces(GameTestHelper helper) {
        BlockPos junction = new BlockPos(1, 1, 1);
        BlockPos belt = new BlockPos(1, 1, 4);
        BlockPos lift = new BlockPos(1, 1, 7);
        BlockPos stone = new BlockPos(5, 1, 1);
        BlockPos ramp = new BlockPos(5, 1, 4);
        helper.setBlock(junction, ModBlocks.CARGO_JUNCTION.get());
        helper.setBlock(belt, belt(EAST, BeltShape.STRAIGHT));
        helper.setBlock(ramp, belt(EAST, BeltShape.RAMP_UP));
        helper.setBlock(stone, Blocks.STONE);
        build(helper, builder -> {
            builder.look(EAST);
            builder.set(ModItems.CARGO_LIFT.get(), lift);
            builder.look(NORTH);
            for (BlockPos at : List.of(junction, belt, lift, stone, ramp)) {
                builder.click(ModItems.CARGO_SHREDDER.get(), at, EAST);
            }
            // the side of a belt is no end
            builder.click(ModItems.CARGO_SHREDDER.get(), belt, SOUTH);
        });
        for (BlockPos at : List.of(junction, belt, lift)) {
            assertShredder(helper, at.east(), WEST);
        }
        for (BlockPos at : List.of(stone.east(), ramp.east(), belt.south())) {
            assertShredder(helper, at, SOUTH);
        }
        helper.runAfterDelay(BUILT, () -> {
            helper.assertBlockProperty(belt.east(), CargoShredderBlock.LINK, GateLink.LINKED);
            assertTurns(helper, belt.east(), true);
            helper.assertBlockProperty(stone.east(), CargoShredderBlock.LINK, GateLink.NONE);
            assertTurns(helper, stone.east(), false);
            helper.setBlock(stone.east().south(), belt(SOUTH, BeltShape.STRAIGHT));
            helper.assertBlockProperty(stone.east(), CargoShredderBlock.LINK, GateLink.WRONG);
            assertTurns(helper, stone.east(), false);
            helper.setBlock(belt, Blocks.AIR);
            assertTurns(helper, belt.east(), false);
            helper.succeed();
        });
    }

    private static void assertTurns(GameTestHelper helper, BlockPos at, boolean turns) {
        helper.assertValueEqual(CargoShredderBlock.turns(helper.getBlockState(at)), turns, "rollers turning at " + at.toShortString());
    }

    private static void route(GameTestHelper helper) {
        build(helper, builder -> {
            shredder(builder, AT, WEST);
            builder.belts(AT.west().north(3), AT.west());
        });
        helper.assertBlockProperty(AT.west(), BeltBlock.FACING, EAST);
        helper.assertBlockProperty(AT, CargoShredderBlock.LINK, GateLink.LINKED);
        // the clicked opening decides, even with another line that could take the belt
        helper.setBlock(AT.west(), Blocks.AIR);
        line(helper, AT.west().south(), SOUTH, 2);
        BeltRoute.Anchor end = BeltRoute.end(helper.getLevel(), helper.absolutePos(AT), WEST);
        helper.assertValueEqual(end, new BeltRoute.Anchor(helper.absolutePos(AT.west()), Optional.of(EAST)), "the end at the opening");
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
                builder.look(NORTH);
                builder.click(ModItems.CARGO_SHREDDER.get(), before, EAST);
                assertShredder(helper, before.east(), WEST);
            }
        });
        Cargo cargo = new Cargo(helper).feed(low.west(3), Items.IRON_INGOT).feed(junction.west(3), Items.COPPER_INGOT).limit(40);
        helper.runAfterDelay(400, () -> {
            for (BlockPos at : List.of(afterLift, junction.east())) {
                helper.assertBlockProperty(at, CargoShredderBlock.LINK, GateLink.JOINED);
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

    /** West in, east out, the shredder straight on to the north or beside. */
    private static BlockPos junctionWithShredder(GameTestHelper helper, int z, JunctionRule rule, Cargo cargo) {
        BlockPos junction = new BlockPos(4, 1, z);
        build(helper, builder -> {
            builder.junction(junction, EAST);
            builder.belts(junction.west(3), junction.west());
            builder.belts(junction.south(), junction.south(2));
            builder.look(NORTH);
            // straight on, where the rules alone would send everything
            builder.click(ModItems.CARGO_SHREDDER.get(), junction, EAST);
        });
        store(helper).setRule(helper.absolutePos(junction), rule);
        cargo.feed(junction.west(3), Items.IRON_INGOT).end(junction.south(2), "end");
        return junction;
    }

    private static void rest(GameTestHelper helper) {
        for (JunctionRule rule : List.of(JunctionRule.BALANCE, JunctionRule.PRIORITY)) {
            Cargo cargo = new Cargo(helper).limit(30);
            BlockPos junction = junctionWithShredder(helper, rule == JunctionRule.BALANCE ? 1 : 5, rule, cargo);
            helper.runAfterDelay(350, () -> {
                helper.assertValueEqual(cargo.all("end"), 30, rule + ": all go to the other output");
                cargo.closed.add("end");
                cargo.limit(80);
            });
            helper.runAfterDelay(1000, () -> {
                helper.assertValueEqual(cargo.fed(), 80, rule + ": nothing jams");
                helper.assertValueEqual(cargo.all("end"), 30, rule + ": the end is closed");
                helper.assertValueEqual(on(helper, junction.west(3), EAST, 3) + inside(helper, junction), 0, rule + ": packages before the shredder");
                if (rule == JunctionRule.PRIORITY) {
                    helper.succeed();
                }
            });
        }
    }

    private static void first(GameTestHelper helper) {
        Cargo filtered = new Cargo(helper).limit(20);
        BlockPos sorter = junctionWithShredder(helper, 1, JunctionRule.BALANCE, filtered);
        store(helper).setFilter(helper.absolutePos(sorter), EAST, ItemFilter.of(Items.IRON_INGOT));
        Cargo clicked = new Cargo(helper).limit(20);
        BlockPos priority = junctionWithShredder(helper, 5, JunctionRule.PRIORITY, clicked);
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
        helper.setBlock(AT, ModBlocks.CARGO_SHREDDER.get().defaultBlockState().setValue(CargoShredderBlock.FACING, WEST));
        line(helper, AT.east(), EAST, 3);
        line(helper, AT.north(), SOUTH, 1);
        load(helper, AT.north());
        helper.setBlock(AT.above(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, DOWN));
        helper.setBlock(AT.south(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, NORTH));
        for (BlockPos hopper : List.of(AT.above(), AT.south())) {
            helper.getBlockEntity(hopper, HopperBlockEntity.class).setItem(0, new ItemStack(Items.IRON_INGOT, 5));
        }
        helper.setBlock(AT.below(), Blocks.HOPPER);
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT);
        helper.runAfterDelay(300, () -> {
            helper.assertTrue(cargo.fed() > 30, "the shredder runs, fed " + cargo.fed());
            helper.assertValueEqual(on(helper, AT.east(), EAST, 3), 0, "packages on the belt that starts there");
            helper.assertValueEqual(on(helper, AT.north(), SOUTH, 1), 1, "the package at its closed side");
            for (BlockPos hopper : List.of(AT.above(), AT.south())) {
                helper.assertValueEqual(helper.getBlockEntity(hopper, HopperBlockEntity.class).countItem(Items.IRON_INGOT), 5, "items left in the hopper");
            }
            helper.assertTrue(helper.getBlockEntity(AT.below(), HopperBlockEntity.class).isEmpty(), "nothing in the hopper below");
            helper.assertEntityNotPresent(EntityTypes.ITEM);
            helper.succeed();
        });
    }

    /** The replaced belt's package and the one waiting in a stopped shredder are not lost with the block. */
    private static void replacesBelt(GameTestHelper helper) {
        line(helper, AT.west(3), EAST, 3);
        helper.setBlock(AT.north(), Blocks.REDSTONE_BLOCK);
        helper.setBlock(AT, ModBlocks.CARGO_SHREDDER.get().defaultBlockState().setValue(CargoShredderBlock.FACING, WEST));
        new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT).limit(2);
        helper.runAfterDelay(150, () -> {
            helper.assertValueEqual(inside(helper, AT), 1, "packages inside");
            helper.setBlock(AT, belt(EAST, BeltShape.STRAIGHT));
        });
        helper.runAfterDelay(250, () -> {
            helper.assertItemEntityCountIs(Items.IRON_INGOT, AT, 3, 1);
            helper.assertValueEqual(on(helper, AT.west(3), EAST, 4), 1, "the other package on the belts");
            helper.setBlock(AT, ModBlocks.CARGO_SHREDDER.get().defaultBlockState().setValue(CargoShredderBlock.FACING, WEST));
            helper.assertValueEqual(inside(helper, AT), 1, "the belt's package is inside");
            helper.succeed();
        });
    }

    /** With and without telling the old block that it goes, as commands and structures do. */
    private static void swapped(GameTestHelper helper) {
        Cargo cargo = new Cargo(helper);
        int[] ways = {Block.UPDATE_ALL, Block.UPDATE_CLIENTS};
        BlockState shredder = ModBlocks.CARGO_SHREDDER.get().defaultBlockState().setValue(CargoShredderBlock.FACING, WEST);
        for (int row = 0; row < ways.length; row++) {
            BlockPos toJunction = new BlockPos(4, 1, 1 + row);
            BlockPos toShredder = new BlockPos(4, 1, 4 + row);
            BlockPos onBelt = new BlockPos(4, 1, 7 + row);
            for (BlockPos at : List.of(toJunction, toShredder, onBelt)) {
                line(helper, at.west(3), EAST, 3);
                line(helper, at.east(), EAST, 3);
                cargo.feed(at.west(3), Items.IRON_INGOT).end(at.east(3), at.toShortString());
            }
            helper.setBlock(onBelt, belt(EAST, BeltShape.STRAIGHT));
            helper.setBlock(toJunction, shredder);
            helper.setBlock(toShredder, ModBlocks.CARGO_JUNCTION.get());
            helper.getLevel().setBlock(helper.absolutePos(toJunction), ModBlocks.CARGO_JUNCTION.get().defaultBlockState(), ways[row]);
            helper.getLevel().setBlock(helper.absolutePos(toShredder), shredder, ways[row]);
            helper.getLevel().setBlock(helper.absolutePos(onBelt), shredder, ways[row]);
        }
        helper.runAfterDelay(200, () -> cargo.limit(cargo.fed()));
        helper.runAfterDelay(400, () -> {
            int arrived = 0;
            for (int row = 0; row < ways.length; row++) {
                arrived += cargo.all(new BlockPos(4, 1, 1 + row).toShortString());
                for (BlockPos at : List.of(new BlockPos(4, 1, 4 + row), new BlockPos(4, 1, 7 + row))) {
                    cargo.nothing(at.toShortString());
                    helper.assertValueEqual(on(helper, at.west(3), EAST, 3) + inside(helper, at), 0, "packages before the shredder at " + at.toShortString());
                }
            }
            // six lines were fed alike, two of them lead on
            helper.assertTrue(Math.abs(3 * arrived - cargo.fed()) <= 12, "all of the junctions' packages, got " + arrived + " of " + cargo.fed());
            helper.assertTrue(arrived > 40, "the junctions run, got " + arrived);
            helper.succeed();
        });
    }

    private static void turned(GameTestHelper helper) {
        line(helper, AT.west(3), EAST, 3);
        line(helper, AT.east(3), WEST, 3);
        BlockState shredder = ModBlocks.CARGO_SHREDDER.get().defaultBlockState();
        helper.setBlock(AT, shredder.setValue(CargoShredderBlock.FACING, WEST));
        helper.setBlock(AT, shredder.setValue(CargoShredderBlock.FACING, EAST));
        Cargo old = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT);
        Cargo now = new Cargo(helper).feed(AT.east(3), Items.IRON_INGOT);
        helper.runAfterDelay(200, () -> {
            helper.assertBlockProperty(AT, CargoShredderBlock.LINK, GateLink.LINKED);
            helper.assertTrue(old.fed() <= 4, "the closed side takes nothing, fed " + old.fed());
            helper.assertTrue(now.fed() > 20, "the opening takes, fed " + now.fed());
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
            helper.setBlock(junction.east(), ModBlocks.CARGO_SHREDDER.get().defaultBlockState().setValue(CargoShredderBlock.FACING, WEST));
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
            build(helper, builder -> {
                builder.look(NORTH);
                builder.click(ModItems.CARGO_SHREDDER.get(), next, EAST);
            });
        });
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT);
        helper.runAfterDelay(250, () -> {
            assertSides(helper, AT, Side.NONE, Side.OUT, Side.NONE, Side.IN);
            assertSides(helper, next, Side.NONE, Side.OUT, Side.NONE, Side.IN);
            helper.assertTrue(cargo.fed() > 30, "the shredder gets everything, fed " + cargo.fed());
            helper.succeed();
        });
    }

    /** The inlet of a running lift touches the opening and a closed side. */
    private static void liftBehind(GameTestHelper helper) {
        BlockState shredder = ModBlocks.CARGO_SHREDDER.get().defaultBlockState().setValue(CargoShredderBlock.FACING, WEST);
        line(helper, AT.west(3), EAST, 3);
        helper.setBlock(AT, shredder);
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
            helper.assertTrue(cargo.fed() > 30, "the shredder runs, fed " + cargo.fed());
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
        helper.setBlock(AT.east(), ModBlocks.CARGO_SHREDDER.get().defaultBlockState().setValue(CargoShredderBlock.FACING, WEST));
        store(helper).setRule(helper.absolutePos(AT), JunctionRule.CROSSING);
        Cargo shredded = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT);
        Cargo across = new Cargo(helper).feed(AT.north(3), Items.COPPER_INGOT).end(AT.south(3), "across");
        int[] before = new int[2];
        helper.runAfterDelay(150, () -> {
            helper.assertTrue(shredded.fed() > 15, "the lane to the shredder runs, fed " + shredded.fed());
            helper.setBlock(AT.east(2), Blocks.REDSTONE_BLOCK);
        });
        helper.runAfterDelay(220, () -> {
            before[0] = shredded.fed();
            before[1] = across.all("across");
        });
        helper.runAfterDelay(350, () -> {
            helper.assertValueEqual(shredded.fed(), before[0], "its lane stands with it");
            helper.assertTrue(across.all("across") > before[1] + 10, "the other lane goes on");
            across.only("across", Items.COPPER_INGOT);
            helper.succeed();
        });
    }

    /** Blocks that change without telling the store, as in a chunk that was not loaded. */
    private static void chunkBack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        line(helper, AT.west(3), EAST, 3);
        helper.setBlock(AT, ModBlocks.CARGO_SHREDDER.get().defaultBlockState().setValue(CargoShredderBlock.FACING, WEST));
        level.setBlock(helper.absolutePos(AT), Blocks.AIR.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
        BeltManager.onChunkLoad(level, ChunkPos.containing(helper.absolutePos(AT)));
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT);
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(cargo.fed() <= 4, "nothing is destroyed where no shredder stands, fed " + cargo.fed());
            helper.succeed();
        });
    }

    private static void reload(GameTestHelper helper) {
        BlockPos stopped = AT.south(3);
        for (BlockPos at : List.of(AT, stopped)) {
            line(helper, at.west(3), EAST, 3);
            helper.setBlock(at, ModBlocks.CARGO_SHREDDER.get().defaultBlockState().setValue(CargoShredderBlock.FACING, WEST));
        }
        helper.setBlock(stopped.east(), Blocks.REDSTONE_BLOCK);
        new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT);
        new Cargo(helper).feed(stopped.west(3), Items.IRON_INGOT);
        helper.runAfterDelay(200, () -> {
            helper.assertValueEqual(inside(helper, stopped), 1, "one waits inside");
            RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, helper.getLevel().registryAccess());
            CompoundTag saved = (CompoundTag) BeltManager.CODEC.encodeStart(ops, BeltManager.get(helper.getLevel())).getOrThrow();
            BeltGraph loaded = BeltStore.of(BeltManager.CODEC.parse(ops, saved).getOrThrow().boundTo(helper.getLevel())).graph();
            long running = helper.absolutePos(AT.west(3)).asLong();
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
            helper.succeed();
        });
    }

    private static void structure(GameTestHelper helper) {
        BlockPos origin = new BlockPos(0, 1, 0);
        TestStructures.ALL.get("shredder").place(helper.getLevel(), helper.absolutePos(origin));
        BlockPos stopped = origin.offset(TestStructures.SHREDDER_STOPPED);
        int feed = TestStructures.RULES_FEED;
        helper.succeedWhen(() -> {
            for (BlockPos at : List.of(TestStructures.SHREDDER_ALONE, TestStructures.SHREDDER_SPARE, TestStructures.SHREDDER_FULL)) {
                BlockPos line = origin.offset(at);
                helper.assertTrue(helper.getBlockEntity(line.west(TestStructures.RULES_CHEST), ChestBlockEntity.class).isEmpty(), "all sent to " + at);
                helper.assertValueEqual(on(helper, line.west(2), EAST, 2) + inside(helper, line), 0, "packages on the way to " + at);
            }
            helper.assertValueEqual(helper.getBlockEntity(origin.offset(TestStructures.SHREDDER_SPARE).east(TestStructures.RULES_CHEST),
                    ChestBlockEntity.class).countItem(Items.IRON_INGOT), feed, "all in the chest that has room");
            helper.assertValueEqual(inside(helper, stopped), 1, "one waits in the stopped shredder");
            int left = helper.getBlockEntity(stopped.west(TestStructures.RULES_CHEST), ChestBlockEntity.class).countItem(Items.IRON_INGOT);
            helper.assertValueEqual(left + on(helper, stopped.west(2), EAST, 2) + 1, feed, "nothing destroyed while stopped");
        });
    }
}
