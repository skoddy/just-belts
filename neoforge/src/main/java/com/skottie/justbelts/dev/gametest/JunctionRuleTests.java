package com.skottie.justbelts.dev.gametest;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltInput;
import com.skottie.justbelts.conveyor.BeltLinks;
import com.skottie.justbelts.conveyor.BeltRoute;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.CargoJunctionBlock;
import com.skottie.justbelts.conveyor.CargoJunctionBlock.Rule;
import com.skottie.justbelts.conveyor.CargoJunctionBlock.Side;
import com.skottie.justbelts.conveyor.JunctionLinks;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

import static com.skottie.justbelts.dev.gametest.CargoJunctionTests.*;
import static net.minecraft.core.Direction.*;

/** The rules Priority and Crossing of the cargo junction, and what changes its settings. */
final class JunctionRuleTests {
    private JunctionRuleTests() {
    }

    static void register() {
        ModGameTests.add("priority_fills_the_straight_output_first", AREA, 500, JunctionRuleTests::straightOutput);
        ModGameTests.add("priority_first_input_is_never_slowed", AREA, 500, JunctionRuleTests::firstInput);
        ModGameTests.add("priority_choice_survives_reload_and_belt", AREA, 500, JunctionRuleTests::choice);
        ModGameTests.add("priority_filter_overflows", AREA, 500, JunctionRuleTests::filterOverflows);
        ModGameTests.add("priority_thin_line_passes_a_full_chest", AREA, 900, JunctionRuleTests::thinLine);
        ModGameTests.add("crossing_lanes_never_mix", AREA, 500, JunctionRuleTests::lanes);
        ModGameTests.add("crossing_starts_where_two_lines_meet", AREA, 500, JunctionRuleTests::linesMeet);
        ModGameTests.add("crossing_starts_with_a_lift_across", AREA, 20, JunctionRuleTests::liftAcross);
        ModGameTests.add("priority_first_input_and_output_are_chosen_apart", AREA, 5, JunctionRuleTests::chosenApart);
        ModGameTests.add("crossing_starts_nowhere_else", AREA, 20, JunctionRuleTests::nowhereElse);
        ModGameTests.add("crossing_set_again_fits_into_its_lane", AREA, 500, JunctionRuleTests::setAgain);
        ModGameTests.add("crossing_leaves_a_new_line_beside_it_alone", AREA, 20, JunctionRuleTests::besideALane);
        ModGameTests.add("crossing_join_turns_with_a_new_line", AREA, 20, JunctionRuleTests::joinOfALane);
        ModGameTests.add("crossing_never_starts_on_a_curve", AREA, 300, JunctionRuleTests::curve);
        ModGameTests.add("crossing_row_over_a_bus", AREA, 500, JunctionRuleTests::bus);
        ModGameTests.add("crossing_jam_lights_its_lane_only", AREA, 5, JunctionRuleTests::jam);
        ModGameTests.add("rule_and_back_leaves_everything_running", AREA, 700, JunctionRuleTests::ruleAndBack);
        ModGameTests.add("filters_rest_in_a_crossing", AREA, 500, JunctionRuleTests::filtersRest);
        ModGameTests.add("join_set_for_a_whole_row", AREA, 900, JunctionRuleTests::wholeRow);
        ModGameTests.add("join_not_set_where_there_is_none", AREA, 10, JunctionRuleTests::noJoin);
        ModGameTests.add("junction_rules_test_structure_does_every_function", LARGE, 3000, JunctionRuleTests::rulesStructure);
        ModGameTests.add("junction_bus_test_structure_keeps_its_lines_apart", LARGE, 3000, JunctionRuleTests::busStructure);
    }

    /** Lines of three blocks at these sides, in from the west, and the junction in the middle. */
    private static void place(GameTestHelper helper, BlockPos at, JunctionRule rule, List<Direction> in, List<Direction> out) {
        in.forEach(side -> line(helper, at.relative(side, 3), side.getOpposite(), 3));
        out.forEach(side -> line(helper, at.relative(side), side, 3));
        helper.setBlock(at, ModBlocks.CARGO_JUNCTION.get());
        helper.assertTrue(store(helper).setRule(helper.absolutePos(at), rule), "the rule is set");
    }

    private static void rule(GameTestHelper helper, BlockPos at, Rule rule) {
        helper.assertBlockProperty(at, CargoJunctionBlock.RULE, rule);
    }

    private static void straightOutput(GameTestHelper helper) {
        place(helper, AT, JunctionRule.PRIORITY, List.of(WEST), List.of(EAST, NORTH, SOUTH));
        assertSides(helper, AT, Side.OUT_SECOND, Side.OUT, Side.OUT_SECOND, Side.IN);
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT);
        for (Direction side : List.of(EAST, NORTH, SOUTH)) {
            cargo.end(AT.relative(side, 3), side.getName());
        }
        int[] before = new int[1];
        helper.runAfterDelay(150, () -> {
            cargo.only("east", Items.IRON_INGOT);
            cargo.nothing("north");
            cargo.nothing("south");
            cargo.closed.add("east");
        });
        helper.runAfterDelay(300, () -> {
            helper.assertTrue(cargo.all("north") > 5 && Math.abs(cargo.all("north") - cargo.all("south")) <= 1, "the others share the rest, got " + cargo.got);
            cargo.open();
        });
        // what was on its way to the sides has arrived
        helper.runAfterDelay(360, () -> before[0] = cargo.all("north") + cargo.all("south"));
        helper.runAfterDelay(450, () -> {
            helper.assertValueEqual(cargo.all("north") + cargo.all("south"), before[0], "packages to the sides once the first one goes on");
            helper.succeed();
        });
    }

    private static void firstInput(GameTestHelper helper) {
        place(helper, AT, JunctionRule.PRIORITY, List.of(WEST, NORTH), List.of(EAST));
        assertSides(helper, AT, Side.IN_SECOND, Side.OUT, Side.NONE, Side.IN);
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT).end(AT.east(3), "end");
        // once the first line is full
        helper.runAfterDelay(60, () -> cargo.feed(AT.north(3), Items.COPPER_INGOT));
        helper.runAfterDelay(250, () -> {
            // one can slip in between two packages of the first line, after that its belt is never empty
            helper.assertTrue(cargo.got("end", Items.COPPER_INGOT) <= 1 && cargo.got("end", Items.IRON_INGOT) > 20, "the first one alone, got " + cargo.got);
            cargo.feeds.removeFirst();
        });
        helper.runAfterDelay(400, () -> {
            helper.assertTrue(cargo.got("end", Items.COPPER_INGOT) > 5, "the other one while the first is empty, got " + cargo.got);
            helper.succeed();
        });
    }

    private static void choice(GameTestHelper helper) {
        place(helper, AT, JunctionRule.PRIORITY, List.of(WEST), List.of(EAST, NORTH));
        BlockPos pos = helper.absolutePos(AT);
        BeltStore store = store(helper);
        helper.assertFalse(store.setFirst(pos, SOUTH), "a free side cannot go first");
        helper.assertTrue(store.setFirst(pos, NORTH), "the north goes first");
        assertSides(helper, AT, Side.OUT, Side.OUT_SECOND, Side.NONE, Side.IN);
        // the belt is broken and laid again
        helper.setBlock(AT.north(), Blocks.AIR);
        assertSides(helper, AT, Side.NONE, Side.OUT, Side.NONE, Side.IN);
        helper.setBlock(AT.north(), belt(NORTH, BeltShape.STRAIGHT));
        assertSides(helper, AT, Side.OUT, Side.OUT_SECOND, Side.NONE, Side.IN);
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT).end(AT.east(3), "east").end(AT.north(3), "north");
        helper.runAfterDelay(200, () -> {
            cargo.only("north", Items.IRON_INGOT);
            cargo.nothing("east");
            RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, helper.getLevel().registryAccess());
            CompoundTag saved = (CompoundTag) BeltManager.CODEC.encodeStart(ops, BeltManager.get(helper.getLevel())).getOrThrow();
            BeltGraph loaded = BeltStore.of(BeltManager.CODEC.parse(ops, saved).getOrThrow().boundTo(helper.getLevel())).graph();
            int[] arrived = new int[2];
            loaded.addTaker(helper.absolutePos(AT.north(3)).asLong(), item -> ++arrived[0] > 0);
            loaded.addTaker(helper.absolutePos(AT.east(3)).asLong(), item -> ++arrived[1] > 0);
            long first = helper.absolutePos(AT.west(3)).asLong();
            loaded.addFeedPoint(first);
            for (int tick = 0; tick < 200; tick++) {
                loaded.feed(first, id(helper, Items.IRON_INGOT));
                loaded.tick();
            }
            helper.assertTrue(arrived[0] > 5 && arrived[1] == 0, "the same side goes first after loading, got " + Arrays.toString(arrived));
            helper.succeed();
        });
    }

    /** Copper is named at the north. While there is room it goes only there, otherwise to the output without a filter. */
    private static void filterOverflows(GameTestHelper helper) {
        place(helper, AT, JunctionRule.PRIORITY, List.of(WEST), List.of(EAST, NORTH));
        store(helper).setFilter(helper.absolutePos(AT), NORTH, ItemFilter.of(Items.COPPER_INGOT));
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.COPPER_INGOT).end(AT.east(3), "east").end(AT.north(3), "north");
        helper.runAfterDelay(120, () -> {
            cargo.only("north", Items.COPPER_INGOT);
            cargo.nothing("east");
            cargo.closed.add("north");
        });
        helper.runAfterDelay(300, () -> {
            helper.assertTrue(cargo.got("east", Items.COPPER_INGOT) > 5, "copper overflows, got " + cargo.got);
            cargo.open();
            cargo.feeds.clear();
            cargo.feed(AT.west(3), Items.IRON_INGOT);
        });
        helper.runAfterDelay(450, () -> {
            helper.assertTrue(cargo.got("east", Items.IRON_INGOT) > 5 && cargo.got("north", Items.IRON_INGOT) == 0, "never past a filter that does not name it, got " + cargo.got);
            helper.succeed();
        });
    }

    /** One package now and then: it waits for the best output only for a while. */
    private static void thinLine(GameTestHelper helper) {
        place(helper, AT, JunctionRule.PRIORITY, List.of(WEST), List.of(NORTH));
        TestStructures.placeChest(helper.getLevel(), helper.absolutePos(AT.east(3)), Collections.nCopies(27, new ItemStack(Items.COBBLESTONE, 64)));
        TestStructures.placePort(helper.getLevel(), helper.absolutePos(AT.east(2)), WEST, false);
        line(helper, AT.east(), EAST, 1);
        assertSides(helper, AT, Side.OUT_SECOND, Side.OUT, Side.NONE, Side.IN);
        long first = helper.absolutePos(AT.west(3)).asLong();
        BeltGraph graph = store(helper).graph();
        graph.addFeedPoint(first);
        Cargo cargo = new Cargo(helper).end(AT.north(3), "north");
        int[] tick = new int[1];
        helper.onEachTick(() -> {
            if (tick[0]++ % 60 == 0) {
                graph.feed(first, id(helper, Items.IRON_INGOT));
            }
        });
        helper.runAfterDelay(840, () -> {
            helper.assertTrue(cargo.all("north") >= 5, "packages pass the full chest, got " + cargo.got);
            helper.assertTrue(inside(helper, AT) <= 1, "none pile up inside, got " + inside(helper, AT));
            helper.succeed();
        });
    }

    private static void lanes(GameTestHelper helper) {
        place(helper, AT, JunctionRule.CROSSING, List.of(WEST, NORTH), List.of(EAST, SOUTH));
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT).feed(AT.north(3), Items.COPPER_INGOT).end(AT.east(3), "east").end(AT.south(3), "south");
        int[] before = new int[1];
        helper.runAfterDelay(200, () -> {
            cargo.only("east", Items.IRON_INGOT);
            cargo.only("south", Items.COPPER_INGOT);
            cargo.closed.add("south");
        });
        helper.runAfterDelay(300, () -> before[0] = cargo.all("east"));
        helper.runAfterDelay(400, () -> {
            cargo.only("east", Items.IRON_INGOT);
            helper.assertTrue(cargo.all("east") > before[0] + 5, "one lane runs while the other stands, got " + cargo.got);
            helper.succeed();
        });
    }

    /** Set into the gap where four belts meet, and onto the belt of a line that another one leads to and away from. */
    private static void linesMeet(GameTestHelper helper) {
        for (boolean onBelt : new boolean[] {false, true}) {
            BlockPos at = onBelt ? AT.above(4) : AT.below();
            build(helper, builder -> {
                if (onBelt) {
                    line(helper, at.west(3), EAST, 7);
                } else {
                    line(helper, at.west(3), EAST, 3);
                    line(helper, at.east(), EAST, 3);
                }
                line(helper, at.north(3), SOUTH, 3);
                line(helper, at.south(), SOUTH, 3);
                builder.junction(at, EAST);
            });
        }
        // a line that only ends there is none
        BlockPos merger = AT.above(2);
        build(helper, builder -> {
            line(helper, merger.west(3), EAST, 7);
            line(helper, merger.north(3), SOUTH, 3);
            builder.junction(merger, EAST);
        });
        BlockPos below = AT.below();
        Cargo cargo = new Cargo(helper).feed(below.west(3), Items.IRON_INGOT).feed(below.north(3), Items.COPPER_INGOT).end(below.east(3), "east")
                .end(below.south(3), "south");
        helper.runAfterDelay(300, () -> {
            for (BlockPos at : List.of(below, AT.above(4))) {
                rule(helper, at, Rule.CROSSING);
                assertSides(helper, at, Side.IN, Side.OUT, Side.OUT, Side.IN);
            }
            rule(helper, merger, Rule.BALANCE);
            cargo.only("east", Items.IRON_INGOT);
            cargo.only("south", Items.COPPER_INGOT);
            helper.succeed();
        });
    }

    private static void liftAcross(GameTestHelper helper) {
        BlockPos at = AT.below();
        BlockPos lift = at.north();
        build(helper, builder -> {
            line(helper, at.west(3), EAST, 7);
            line(helper, at.south(), SOUTH, 3);
            // comes down from a line above
            builder.look(NORTH);
            builder.set(ModItems.CARGO_LIFT.get(), lift);
            builder.set(ModItems.CARGO_LIFT.get(), lift.above());
            builder.look(SOUTH);
            builder.set(ModItems.CARGO_LIFT.get(), lift.above(2));
            line(helper, lift.above(2).north(2), SOUTH, 2);
            builder.junction(at, EAST);
        });
        helper.runAfterDelay(BUILT, () -> {
            rule(helper, at, Rule.CROSSING);
            assertSides(helper, at, Side.IN, Side.OUT, Side.OUT, Side.IN);
            helper.succeed();
        });
    }

    /** Beside a crossing, where a straight belt would become one. */
    private static void curve(GameTestHelper helper) {
        BlockPos next = AT.south();
        // at the side where the row would go on if this was a straight belt to the south
        line(helper, next.east().north(3), SOUTH, 6);
        place(helper, next.east(), JunctionRule.CROSSING, List.of(), List.of());
        line(helper, next.west(3), EAST, 3);
        line(helper, next, SOUTH, 3);
        helper.setBlock(next, belt(SOUTH, BeltShape.CURVE_RIGHT));
        helper.assertBlockProperty(next, BeltBlock.SHAPE, BeltShape.CURVE_RIGHT);
        build(helper, builder -> builder.junction(next, EAST));
        Cargo cargo = new Cargo(helper).feed(next.west(3), Items.IRON_INGOT).end(next.south(2), "end");
        helper.runAfterDelay(200, () -> {
            rule(helper, next, Rule.BALANCE);
            cargo.only("end", Items.IRON_INGOT);
            helper.succeed();
        });
    }

    private static void chosenApart(GameTestHelper helper) {
        place(helper, AT, JunctionRule.PRIORITY, List.of(WEST, NORTH), List.of(EAST, SOUTH));
        // all of them are straight across, so they take turns
        assertSides(helper, AT, Side.IN, Side.OUT, Side.OUT, Side.IN);
        helper.assertTrue(store(helper).setFirst(helper.absolutePos(AT), NORTH), "an input goes first");
        assertSides(helper, AT, Side.IN, Side.OUT, Side.OUT, Side.IN_SECOND);
        helper.assertTrue(store(helper).setFirst(helper.absolutePos(AT), EAST), "an output goes first");
        assertSides(helper, AT, Side.IN, Side.OUT, Side.OUT_SECOND, Side.IN_SECOND);
        helper.succeed();
    }

    private static void nowhereElse(GameTestHelper helper) {
        BlockPos facing = AT.below();
        BlockPos beside = AT.above(2).east();
        build(helper, builder -> {
            // both belts of one line lead in
            line(helper, facing.west(3), EAST, 7);
            line(helper, facing.north(2), SOUTH, 2);
            line(helper, facing.south(2), NORTH, 2);
            builder.junction(facing, EAST);
        });
        line(helper, beside.west().north(3), SOUTH, 7);
        place(helper, beside.west(), JunctionRule.CROSSING, List.of(), List.of());
        // on free ground beside a crossing
        build(helper, builder -> builder.junction(beside, SOUTH));
        helper.runAfterDelay(BUILT, () -> {
            assertSides(helper, facing, Side.IN, Side.OUT, Side.IN, Side.IN);
            rule(helper, facing, Rule.BALANCE);
            rule(helper, beside, Rule.BALANCE);
            helper.succeed();
        });
    }

    /** The middle one of a row across three lines, whose joins were never set. */
    private static void setAgain(GameTestHelper helper) {
        BlockPos middle = AT;
        Cargo cargo = new Cargo(helper);
        for (int row = -1; row <= 1; row++) {
            line(helper, middle.south(row).west(3), EAST, 7);
            helper.setBlock(middle.south(row), ModBlocks.CARGO_JUNCTION.get());
            store(helper).setRule(helper.absolutePos(middle.south(row)), JunctionRule.CROSSING);
        }
        line(helper, middle.north(3), SOUTH, 2);
        line(helper, middle.south(2), SOUTH, 2);
        cargo.feed(middle.west(3), Items.IRON_INGOT).end(middle.east(3), "line").feed(middle.north(3), Items.COPPER_INGOT).end(middle.south(3), "across");
        helper.runAfterDelay(60, () -> {
            assertSides(helper, middle, Side.IN, Side.OUT, Side.OUT, Side.IN);
            helper.setBlock(middle, Blocks.AIR);
            build(helper, builder -> builder.junction(middle, EAST));
        });
        int[] before = new int[1];
        helper.runAfterDelay(120, () -> before[0] = cargo.all("across"));
        helper.runAfterDelay(400, () -> {
            rule(helper, middle, Rule.CROSSING);
            assertSides(helper, middle, Side.IN, Side.OUT, Side.OUT, Side.IN);
            cargo.only("line", Items.IRON_INGOT);
            cargo.only("across", Items.COPPER_INGOT);
            helper.assertTrue(cargo.all("across") > before[0] + 5, "the line across runs again, got " + cargo.got);
            helper.succeed();
        });
    }

    /** Its lane only leads away to the south, and nothing comes from the north. */
    private static void besideALane(GameTestHelper helper) {
        BlockPos beside = AT.north();
        place(helper, AT, JunctionRule.CROSSING, List.of(WEST), List.of(EAST, SOUTH));
        line(helper, beside.west(3), EAST, 7);
        build(helper, builder -> builder.junction(beside, EAST));
        assertSides(helper, beside, Side.NONE, Side.OUT, Side.NONE, Side.IN);
        assertSides(helper, AT, Side.NONE, Side.OUT, Side.OUT, Side.IN);
        // with a line from the north it goes on into the lane
        helper.setBlock(beside, Blocks.AIR);
        line(helper, beside.north(2), SOUTH, 2);
        build(helper, builder -> builder.junction(beside, EAST));
        helper.assertBlockProperty(beside, CargoJunctionBlock.SIDES.get(SOUTH), Side.OUT);
        helper.assertBlockProperty(AT, CargoJunctionBlock.SIDES.get(NORTH), Side.IN);
        helper.succeed();
    }

    /** A line built through two crossings also turns their join, which counts again under another rule. */
    private static void joinOfALane(GameTestHelper helper) {
        BlockPos next = AT.south();
        build(helper, builder -> {
            // the southern one gives to the northern one
            builder.junction(next, NORTH);
            builder.junction(AT, NORTH);
        });
        helper.runAfterDelay(BUILT, () -> {
            helper.assertBlockProperty(AT, CargoJunctionBlock.SIDES.get(SOUTH), Side.IN);
            store(helper).setRule(helper.absolutePos(AT), JunctionRule.CROSSING);
            store(helper).setRule(helper.absolutePos(next), JunctionRule.CROSSING);
            build(helper, builder -> {
                builder.belts(AT.north(2), AT.north());
                builder.belts(next.south(), next.south(2));
            });
        });
        helper.runAfterDelay(2 * BUILT, () -> {
            assertSides(helper, AT, Side.IN, Side.NONE, Side.OUT, Side.NONE);
            store(helper).setRule(helper.absolutePos(next), JunctionRule.BALANCE);
            assertSides(helper, AT, Side.IN, Side.NONE, Side.OUT, Side.NONE);
            assertSides(helper, next, Side.IN, Side.NONE, Side.OUT, Side.NONE);
            helper.succeed();
        });
    }

    /** Only the first junction is set to Crossing, the others follow when they are set onto their belts. */
    private static void bus(GameTestHelper helper) {
        BlockPos first = new BlockPos(4, 1, 3);
        List<Item> items = List.of(Items.IRON_INGOT, Items.GOLD_INGOT, Items.COAL);
        Cargo cargo = new Cargo(helper);
        build(helper, builder -> {
            for (int row = 0; row < 3; row++) {
                line(helper, first.south(row).west(3), EAST, 7);
                cargo.feed(first.south(row).west(3), items.get(row)).end(first.south(row).east(3), "row " + row);
            }
            builder.junction(first, NORTH);
        });
        helper.runAfterDelay(BUILT, () -> {
            rule(helper, first, Rule.BALANCE);
            helper.assertTrue(store(helper).setRule(helper.absolutePos(first), JunctionRule.CROSSING), "the rule is set");
            build(helper, builder -> builder.junction(first.south(), NORTH));
        });
        helper.runAfterDelay(2 * BUILT, () -> build(helper, builder -> {
            builder.junction(first.south(2), NORTH);
            builder.belts(first.north(3), first.north());
            builder.belts(first.south(3), first.south(5));
        }));
        helper.runAfterDelay(3 * BUILT, () -> cargo.feed(first.north(3), Items.COPPER_INGOT).end(first.south(5), "across"));
        helper.runAfterDelay(400, () -> {
            for (int row = 0; row < 3; row++) {
                rule(helper, first.south(row), Rule.CROSSING);
                cargo.only("row " + row, items.get(row));
            }
            cargo.only("across", Items.COPPER_INGOT);
            helper.succeed();
        });
    }

    private static void ways(GameTestHelper helper, BlockPos last, BlockPos... expected) {
        Set<BlockPos> found = new TreeSet<>();
        for (long way : BeltLinks.after(BeltRoute.lookup(helper.getLevel()), helper.absolutePos(last).asLong())) {
            found.add(BlockPos.of(way));
        }
        helper.assertValueEqual(found, new TreeSet<>(Stream.of(expected).map(helper::absolutePos).toList()), "the ways after " + last.toShortString());
    }

    /** A line is jammed when nothing beyond its end moves, so only what lies on its own lane may count. */
    private static void jam(GameTestHelper helper) {
        // west to east runs, both ends of the other lane lead in
        place(helper, AT, JunctionRule.CROSSING, List.of(WEST, NORTH, SOUTH), List.of(EAST));
        ways(helper, AT.west(), AT.east());
        ways(helper, AT.north());
        ways(helper, AT.south());
        helper.assertValueEqual(BeltInput.after(helper.getLevel(), helper.absolutePos(AT.north())), new BeltInput(helper.absolutePos(AT), NORTH, false),
                "the lamps of the lane that stands");
        store(helper).setRule(helper.absolutePos(AT), JunctionRule.BALANCE);
        ways(helper, AT.north(), AT.east());
        // through a second crossing that touches it, then a junction with Balance
        store(helper).setRule(helper.absolutePos(AT), JunctionRule.CROSSING);
        BlockPos next = AT.east();
        line(helper, next.north(), NORTH, 1);
        helper.setBlock(next, TestStructures.cargoJunction(Rule.CROSSING, WEST, EAST));
        ways(helper, AT.west(), next.east());
        store(helper).setRule(helper.absolutePos(next), JunctionRule.BALANCE);
        ways(helper, AT.west(), next.east(), next.north());
        ways(helper, AT.north());
        helper.succeed();
    }

    /** Beside a line with a second junction at its side. */
    private static void ruleAndBack(GameTestHelper helper) {
        BlockPos side = AT.south();
        build(helper, builder -> {
            line(helper, AT.west(3), EAST, 7);
            builder.junction(AT, EAST);
            builder.junction(side, SOUTH);
            builder.belts(side.south(), side.south(2));
        });
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT).end(AT.east(3), "east").end(side.south(2), "south");
        int[] before = new int[2];
        BlockPos pos = helper.absolutePos(AT);
        helper.runAfterDelay(200, () -> {
            assertSides(helper, AT, Side.NONE, Side.OUT, Side.OUT, Side.IN);
            store(helper).setRule(pos, JunctionRule.CROSSING);
            rule(helper, AT, Rule.CROSSING);
        });
        helper.runAfterDelay(230, () -> store(helper).setRule(pos, JunctionRule.PRIORITY));
        helper.runAfterDelay(260, () -> store(helper).setRule(pos, JunctionRule.BALANCE));
        helper.runAfterDelay(320, () -> {
            before[0] = cargo.all("east");
            before[1] = cargo.all("south");
        });
        helper.runAfterDelay(500, () -> {
            assertSides(helper, AT, Side.NONE, Side.OUT, Side.OUT, Side.IN);
            helper.assertTrue(cargo.all("east") > before[0] + 5 && cargo.all("south") > before[1] + 5, "both go on, got " + cargo.got);
            helper.assertItemEntityNotPresent(Items.IRON_INGOT, AT, 5);
            helper.succeed();
        });
    }

    private static void filtersRest(GameTestHelper helper) {
        place(helper, AT, JunctionRule.CROSSING, List.of(WEST, NORTH), List.of(EAST, SOUTH));
        BlockPos pos = helper.absolutePos(AT);
        // would hold up one lane and send the other one's packages here
        store(helper).setFilter(pos, EAST, ItemFilter.of(Items.COPPER_INGOT));
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT).feed(AT.north(3), Items.COPPER_INGOT).end(AT.east(3), "east").end(AT.south(3), "south");
        helper.runAfterDelay(200, () -> {
            cargo.only("east", Items.IRON_INGOT);
            cargo.only("south", Items.COPPER_INGOT);
            helper.assertValueEqual(store(helper).filter(pos, EAST), ItemFilter.of(Items.COPPER_INGOT), "the filter is kept");
            store(helper).setRule(pos, JunctionRule.BALANCE);
        });
        int[] before = new int[1];
        // what was on the belts has left
        helper.runAfterDelay(260, () -> before[0] = cargo.got("east", Items.IRON_INGOT));
        helper.runAfterDelay(400, () -> {
            helper.assertValueEqual(cargo.got("east", Items.IRON_INGOT), before[0], "iron past the filter, which counts again");
            helper.succeed();
        });
    }

    /** A wall of chests: set looking at it, so they stay apart, then joined at once. */
    private static void wholeRow(GameTestHelper helper) {
        BlockPos first = new BlockPos(3, 1, 4);
        int length = 5;
        build(helper, builder -> {
            for (int step = 0; step < length; step++) {
                builder.junction(first.east(step), NORTH);
                builder.belts(first.east(step).north(), first.east(step).north(2));
            }
            builder.belts(first.west(3), first.west());
        });
        Cargo cargo = new Cargo(helper).feed(first.west(3), Items.IRON_INGOT);
        for (int step = 0; step < length; step++) {
            cargo.end(first.east(step).north(2), "chest " + step);
        }
        BlockPos middle = helper.absolutePos(first.east(2));
        helper.runAfterDelay(BUILT, () -> {
            assertSides(helper, first.east(), Side.OUT, Side.NONE, Side.NONE, Side.NONE);
            helper.assertTrue(store(helper).setJoinRow(middle, WEST, JunctionLinks.IN), "the row is joined");
            for (int step = 0; step < length; step++) {
                assertSides(helper, first.east(step), Side.OUT, step < length - 1 ? Side.OUT : Side.NONE, Side.NONE, Side.IN);
            }
        });
        helper.runAfterDelay(800, () -> {
            for (int step = 0; step < length; step++) {
                cargo.only("chest " + step, Items.IRON_INGOT);
            }
            helper.assertTrue(store(helper).setJoinRow(middle, EAST, JunctionLinks.FREE), "the row is taken apart");
            for (int step = 1; step < length; step++) {
                assertSides(helper, first.east(step), Side.OUT, Side.NONE, Side.NONE, Side.NONE);
            }
            helper.succeed();
        });
    }

    private static void noJoin(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(AT);
        helper.assertFalse(store(helper).setJoin(pos, EAST, JunctionLinks.OUT), "no junction at all");
        helper.assertFalse(store(helper).setRule(pos, JunctionRule.CROSSING), "no rule without a junction");
        helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
        helper.assertFalse(store(helper).setJoin(pos, EAST, JunctionLinks.OUT), "nothing beside it");
        helper.setBlock(AT.east(), ModBlocks.CARGO_JUNCTION.get());
        helper.assertTrue(store(helper).setJoin(pos, EAST, JunctionLinks.OUT), "another junction");
        assertSides(helper, AT, Side.NONE, Side.OUT, Side.NONE, Side.NONE);
        assertSides(helper, AT.east(), Side.NONE, Side.NONE, Side.NONE, Side.IN);
        store(helper).setRule(pos, JunctionRule.CROSSING);
        store(helper).setRule(helper.absolutePos(AT.east()), JunctionRule.CROSSING);
        helper.assertFalse(store(helper).setJoin(pos, EAST, JunctionLinks.IN), "a lane goes on by itself");
        // through a lift there is no apart
        BlockPos beyond = AT.south();
        build(helper, builder -> {
            builder.look(SOUTH);
            builder.set(ModItems.CARGO_LIFT.get(), beyond);
            builder.look(NORTH);
            builder.set(ModItems.CARGO_LIFT.get(), beyond.above());
        });
        helper.setBlock(beyond.south().above(), ModBlocks.CARGO_JUNCTION.get());
        helper.assertFalse(store(helper).setJoin(pos, SOUTH, JunctionLinks.FREE), "apart through a lift");
        helper.assertTrue(store(helper).setJoin(pos, SOUTH, JunctionLinks.IN), "down the lift");
        helper.assertBlockProperty(AT, CargoJunctionBlock.SIDES.get(SOUTH), Side.IN);
        helper.assertBlockProperty(beyond.south().above(), CargoJunctionBlock.SIDES.get(NORTH), Side.OUT);
        helper.assertTrue(store(helper).setJoin(pos, SOUTH, JunctionLinks.OUT), "up the lift");
        helper.assertBlockProperty(AT, CargoJunctionBlock.SIDES.get(SOUTH), Side.OUT);
        helper.succeed();
    }

    // ---- structures

    private static int arrived(GameTestHelper helper, BlockPos origin, BlockPos junction, Direction side, Item item) {
        return helper.getBlockEntity(origin.offset(junction).relative(side, TestStructures.RULES_CHEST), ChestBlockEntity.class).countItem(item);
    }

    private static void rulesStructure(GameTestHelper helper) {
        BlockPos origin = new BlockPos(0, 1, 0);
        TestStructures.ALL.get("junction_rules").place(helper.getLevel(), helper.absolutePos(origin));
        int feed = TestStructures.RULES_FEED;
        assertSides(helper, origin.offset(TestStructures.RULES_OVERFLOW), Side.OUT_SECOND, Side.OUT, Side.OUT_SECOND, Side.IN);
        assertSides(helper, origin.offset(TestStructures.RULES_FIRST_INPUT), Side.IN_SECOND, Side.OUT, Side.NONE, Side.IN);
        helper.succeedWhen(() -> {
            for (Direction side : List.of(NORTH, EAST, SOUTH)) {
                helper.assertValueEqual(arrived(helper, origin, TestStructures.RULES_SPLITTER, side, Items.IRON_INGOT), feed / 3, "the splitter to the " + side);
            }
            for (Item item : List.of(Items.IRON_INGOT, Items.COPPER_INGOT)) {
                helper.assertTrue(arrived(helper, origin, TestStructures.RULES_MERGER, EAST, item) >= 12, "the merger's " + item);
                int east = arrived(helper, origin, TestStructures.RULES_BALANCER, EAST, item);
                int north = arrived(helper, origin, TestStructures.RULES_BALANCER, NORTH, item);
                helper.assertValueEqual(east + north, feed, "the balancer's " + item);
                helper.assertTrue(Math.abs(east - north) <= 2, "shared evenly, got " + east + " and " + north + " " + item);
            }
            int over = arrived(helper, origin, TestStructures.RULES_OVERFLOW, NORTH, Items.IRON_INGOT)
                    + arrived(helper, origin, TestStructures.RULES_OVERFLOW, SOUTH, Items.IRON_INGOT);
            helper.assertTrue(over >= feed - 8, "past the full chest, got " + over);
            helper.assertTrue(arrived(helper, origin, TestStructures.RULES_FIRST_INPUT, EAST, Items.IRON_INGOT) == feed, "all of the first input");
            helper.assertValueEqual(arrived(helper, origin, TestStructures.RULES_CROSSING, EAST, Items.IRON_INGOT), feed, "iron straight on");
            helper.assertValueEqual(arrived(helper, origin, TestStructures.RULES_CROSSING, SOUTH, Items.COPPER_INGOT), feed, "copper straight on");
            helper.assertValueEqual(arrived(helper, origin, TestStructures.RULES_SORTER, NORTH, Items.COPPER_INGOT), feed, "sorted copper");
            helper.assertValueEqual(arrived(helper, origin, TestStructures.RULES_SORTER, EAST, Items.IRON_INGOT), feed, "sorted iron");
        });
    }

    private static void busStructure(GameTestHelper helper) {
        BlockPos origin = new BlockPos(0, 1, 0);
        TestStructures.ALL.get("junction_bus").place(helper.getLevel(), helper.absolutePos(origin));
        BlockPos first = origin.offset(TestStructures.BUS_FIRST);
        int lines = TestStructures.BUS_LINES;
        helper.succeedWhen(() -> {
            for (int line = 0; line <= lines; line++) {
                BlockPos chest = line < lines ? first.south(line).east(4) : first.south(lines + 3);
                helper.assertValueEqual(helper.getBlockEntity(chest, ChestBlockEntity.class).countItem(TestStructures.BUS_ITEMS.get(line)),
                        TestStructures.RULES_FEED, "the items of line " + line);
            }
        });
    }
}
