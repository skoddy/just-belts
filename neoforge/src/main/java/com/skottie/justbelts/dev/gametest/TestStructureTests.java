package com.skottie.justbelts.dev.gametest;

import java.util.ArrayList;
import java.util.List;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.conveyor.BeltEnd;
import com.skottie.justbelts.conveyor.BeltEnds;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.BeltTier;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.CargoJunctionBlock;
import com.skottie.justbelts.conveyor.CargoLiftBlock;
import com.skottie.justbelts.conveyor.GateLink;
import com.skottie.justbelts.dev.creative.CreativeItemSourceBlockEntity;
import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.port.PortRole;
import com.skottie.justbelts.port.PortStore;
import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.TransportLine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Runs the {@link TestStructures} and checks that everything arrives. */
final class TestStructureTests {
    private static final Identifier SMALL = JustBelts.id(ModGameTests.emptyName(9));
    /** The structures have to fit into the test area, because only that is kept loaded. */
    private static final Identifier MEDIUM = JustBelts.id(ModGameTests.emptyName(13));
    private static final Identifier LARGE = JustBelts.id(ModGameTests.emptyName(21));
    /** Western end, with space for side branches to the north and south. */
    private static final BlockPos LINE_ORIGIN = new BlockPos(0, 1, 6);
    private static final BlockPos SYSTEM_ORIGIN = new BlockPos(0, 1, 10);
    private static final int TICKS_PER_BLOCK = TransportLine.UNITS_PER_BLOCK / BeltTier.SIMPLE.speed();

    private TestStructureTests() {
    }

    static void register() {
        ModGameTests.add("belt_loop_test_structure_keeps_going", MEDIUM, 500, TestStructureTests::beltLoop);
        ModGameTests.add("creative_blocks_test_structure_runs_into_its_voids", LARGE, 500, TestStructureTests::creativeBlocks);
        ModGameTests.add("belt_tiers_curve_and_carry_like_the_belt", LARGE, 500, TestStructureTests::tiers);
        ModGameTests.add("belt_slopes_test_structure_is_straight", LARGE, 500, TestStructureTests::slopes);
        ModGameTests.add("belt_bridge_test_structure_carries_over_and_under", LARGE, 600, TestStructureTests::bridge);
        ModGameTests.add("splitter_shares_over_its_outputs", LARGE, 400, TestStructureTests::splitterShares);
        ModGameTests.add("splitter_with_filters_sorts", LARGE, 400, TestStructureTests::filterSplitter);
        ModGameTests.add("splitter_filter_sorts_a_second_item", LARGE, 400, TestStructureTests::cobblestoneFilterSplitter);
        ModGameTests.add("merger_test_structure_brings_its_inputs_together", LARGE, 600, TestStructureTests::mergerStructure);
        ModGameTests.add("merger_takes_from_its_inputs_by_turns", LARGE, 400, TestStructureTests::mergerTurns);
        ModGameTests.add("lift_test_structure_goes_up_and_down", LARGE, 800, TestStructureTests::liftStructure);
        ModGameTests.add("port_line_test_structure_moves_everything", LARGE, 1500, TestStructureTests::portLine);
        ModGameTests.add("junction_chain_test_structure_empties_its_chests", LARGE, 1500, TestStructureTests::junctionChain);
        ModGameTests.add("lift_links_test_structure_shows_its_lamps", LARGE, 20, TestStructureTests::liftLinks);
        ModGameTests.add("lamp_crafter_test_structure_lights_each_lamp_beside_a_crafter", LARGE, 20, TestStructureTests::lampCrafter);
        ModGameTests.add("port_stacks_test_structure_shows_every_count", LARGE, 600, TestStructureTests::portStacks);
        ModGameTests.add("port_furnace_test_structure_smelts_through_top_and_bottom", LARGE, 1500, TestStructureTests::portFurnace);
        ModGameTests.add("port_taken_face_test_structure_has_a_port_not_connected", SMALL, 600, TestStructureTests::portTakenFace);
        ModGameTests.add("belt_system_carries_through_every_part", LARGE, 1500, TestStructureTests::beltSystem);
    }

    private static BeltGraph graph(GameTestHelper helper) {
        return BeltStore.in(helper.getLevel()).graph();
    }

    private static int cargoId(GameTestHelper helper, Item item) {
        return BeltManager.get(helper.getLevel()).items().idOf(ItemKey.of(item));
    }

    private static int count(GameTestHelper helper, BlockPos chest, Item item) {
        return helper.getBlockEntity(chest, ChestBlockEntity.class).countItem(item);
    }

    /** Limited to {@code box}, because all tests share the same level. */
    private static int cargoIn(GameTestHelper helper, BoundingBox box) {
        int[] cargo = new int[1];
        graph(helper).forEachCargo((pos, distance, item) -> {
            if (box.isInside(BlockPos.of(pos))) {
                cargo[0]++;
            }
        });
        return cargo[0];
    }

    private static void beltLoop(GameTestHelper helper) {
        BlockPos origin = helper.absolutePos(new BlockPos(0, 1, 0));
        // Fails rarely for an unknown reason (21 of 24 packages at tick 400), so log the loaded chunks, feed times,
        // cargo positions and missing belts.
        List<String> chunksAtStart = new ArrayList<>();
        for (int x = origin.getX() >> 4; x <= origin.getX() + TestStructures.BELT_LOOP_WIDTH >> 4; x++) {
            for (int z = origin.getZ() >> 4; z <= origin.getZ() + TestStructures.BELT_LOOP_DEPTH >> 4; z++) {
                chunksAtStart.add((x - (origin.getX() >> 4)) + "," + (z - (origin.getZ() >> 4)) + (helper.getLevel().hasChunk(x, z) ? " loaded" : " not loaded")
                        + (helper.getLevel().areEntitiesActuallyLoadedAndTicking(new ChunkPos(x, z)) ? " ticking" : " not ticking"));
            }
        }
        TestStructures.ALL.get("belt_loop").place(helper.getLevel(), origin);
        BoundingBox loop = BoundingBox.fromCorners(origin, origin.offset(TestStructures.BELT_LOOP_WIDTH, 1, TestStructures.BELT_LOOP_DEPTH));
        List<String> fed = new ArrayList<>();
        int[] last = {cargoIn(helper, loop)};
        long startTime = helper.getLevel().getGameTime();
        fed.add(helper.getTick() + ":" + last[0]);
        helper.onEachTick(() -> {
            int now = cargoIn(helper, loop);
            if (now != last[0]) {
                last[0] = now;
                fed.add(helper.getTick() + "/" + (helper.getLevel().getGameTime() - startTime) + ":" + now + (graph(helper).awakeLines() > 0 ? "" : " asleep"));
            }
        });
        helper.runAfterDelay(24 * TICKS_PER_BLOCK + 40, () -> {
            JustBelts.LOGGER.info("[belt_loop test] at {} (x {} z {} in its chunk) {} packages, chunks at start {}, fed at tick/time:count {}",
                    origin, origin.getX() & 15, origin.getZ() & 15, cargoIn(helper, loop), chunksAtStart, fed);
            if (cargoIn(helper, loop) != 24) {
                List<String> left = new ArrayList<>();
                graph(helper).forEachCargo((pos, distance, item) -> {
                    BlockPos at = BlockPos.of(pos);
                    if (loop.inflatedBy(8).isInside(at)) {
                        left.add((at.getX() - origin.getX()) + "," + (at.getY() - origin.getY()) + "," + (at.getZ() - origin.getZ()));
                    }
                });
                List<String> noBelt = new ArrayList<>();
                for (BlockPos at : BlockPos.betweenClosed(origin, origin.offset(TestStructures.BELT_LOOP_WIDTH, 0, TestStructures.BELT_LOOP_DEPTH))) {
                    boolean edge = at.getX() == origin.getX() || at.getX() == origin.getX() + TestStructures.BELT_LOOP_WIDTH
                            || at.getZ() == origin.getZ() || at.getZ() == origin.getZ() + TestStructures.BELT_LOOP_DEPTH;
                    if (edge && !(helper.getLevel().getBlockState(at).getBlock() instanceof BeltBlock)
                            && !(helper.getLevel().getBlockState(at.above()).getBlock() instanceof BeltBlock)) {
                        noBelt.add((at.getX() - origin.getX()) + "," + (at.getZ() - origin.getZ()) + " " + helper.getLevel().getBlockState(at).getBlock());
                    }
                }
                JustBelts.LOGGER.info("[belt_loop test] cargo within 8 blocks at x,y,z from the loop's start {}; places of the loop without a belt {}", left, noBelt);
            }
            helper.assertValueEqual(cargoIn(helper, loop), 24, "all fed");
            helper.assertTrue(graph(helper).awakeLines() > 0, "the loop keeps moving");
            helper.succeed();
        });
    }

    private static void bridge(GameTestHelper helper) {
        BlockPos origin = helper.absolutePos(new BlockPos(0, 1, 0));
        TestStructures.ALL.get("belt_bridge").place(helper.getLevel(), origin);
        List<BlockPos> ends = new ArrayList<>();
        for (int lines = 1; lines <= 2; lines++) {
            BlockPos row = origin.south(TestStructures.BRIDGE_LINE_LENGTH / 2 + (lines - 1) * TestStructures.BRIDGE_ROW_SPACING);
            helper.assertTrue(helper.getLevel().getBlockState(row.east(TestStructures.BRIDGE_FIRST_LINE).above()).getBlock()
                    instanceof BeltBlock, "a bridge over the first line of row " + lines);
            ends.add(row.east(TestStructures.BRIDGE_ROUTE_LENGTH));
            for (int line = 0; line < lines; line++) {
                ends.add(row.east(TestStructures.BRIDGE_FIRST_LINE + line).south(TestStructures.BRIDGE_LINE_LENGTH / 2));
            }
        }
        helper.succeedWhen(() -> {
            for (BlockPos end : ends) {
                helper.assertTrue(cargoIn(helper, BoundingBox.fromCorners(end, end)) > 0, "cargo at the end " + end);
            }
        });
    }

    /** Checks the ends of all ramps and that cargo passes over them. */
    private static void slopes(GameTestHelper helper) {
        BlockPos origin = helper.absolutePos(new BlockPos(0, 1, 1));
        TestStructures.ALL.get("belt_slopes").place(helper.getLevel(), origin);
        // long slope between level belts
        assertEnds(helper, origin.east(), BeltEnd.PLAIN, BeltEnd.UP, "the belt before the slope rises to it");
        assertEnds(helper, origin.east(2), BeltEnd.LEVEL, BeltEnd.PLAIN, "the slope's first ramp");
        assertEnds(helper, origin.east(3).above(), BeltEnd.PLAIN, BeltEnd.PLAIN, "a ramp within the slope");
        assertEnds(helper, origin.east(4).above(2), BeltEnd.PLAIN, BeltEnd.LEVEL, "the slope's last ramp");
        assertEnds(helper, origin.east(5).above(3), BeltEnd.DOWN, BeltEnd.PLAIN, "the belt after the slope dips to it");
        assertEnds(helper, origin.east(6).above(3), BeltEnd.PLAIN, BeltEnd.DOWN, "the belt before the slope down dips to it");
        assertEnds(helper, origin.east(9), BeltEnd.PLAIN, BeltEnd.LEVEL, "the last ramp down");
        assertEnds(helper, origin.east(10), BeltEnd.UP, BeltEnd.PLAIN, "the belt after it rises to it");
        // hills and a valley
        BlockPos hills = origin.south(3);
        assertEnds(helper, hills.east(2), BeltEnd.LEVEL, BeltEnd.TURN, "up a hill");
        assertEnds(helper, hills.east(3), BeltEnd.TURN, BeltEnd.TURN, "down into a valley");
        assertEnds(helper, hills.east(4), BeltEnd.TURN, BeltEnd.TURN, "up out of it");
        assertEnds(helper, hills.east(6), BeltEnd.TURN, BeltEnd.LEVEL, "the last ramp up");
        // unconnected ramps
        BlockPos free = origin.south(6);
        assertEnds(helper, free, BeltEnd.CAP, BeltEnd.PLAIN, "a ramp with nothing before it");
        assertEnds(helper, free.east(5), BeltEnd.PLAIN, BeltEnd.CAP, "a ramp with nothing after it");
        // slope into a curve
        BlockPos curve = origin.south(9).east(4).above(2);
        helper.assertTrue(helper.getLevel().getBlockState(curve).getValue(BeltBlock.SHAPE) != BeltShape.STRAIGHT, "the slope ends in a curve");
        assertEnds(helper, curve.west().below(), BeltEnd.PLAIN, BeltEnd.LEVEL, "the ramp into the curve");
        assertEnds(helper, curve, BeltEnd.DOWN, BeltEnd.PLAIN, "the curve dips to it");
        long last = origin.east(TestStructures.SLOPES.getFirst().length() - 1).asLong();
        helper.runAfterDelay(20 * TICKS_PER_BLOCK, () -> {
            helper.assertTrue(graph(helper).cargoOn(last).length > 0, "cargo came up the slope and down again");
            helper.succeed();
        });
    }

    private static void assertEnds(GameTestHelper helper, BlockPos pos, BeltEnd back, BeltEnd front, String message) {
        BeltEnds ends = ModGameTests.ends(helper, pos);
        helper.assertValueEqual(ends.back(), back, message + " (back)");
        helper.assertValueEqual(ends.front(), front, message + " (front)");
    }

    private static void tiers(GameTestHelper helper) {
        BlockPos origin = helper.absolutePos(new BlockPos(0, 1, 0));
        TestStructures.ALL.get("belt_tiers").place(helper.getLevel(), origin);
        for (int tier = 0; tier < TestStructures.BELT_TIERS.size(); tier++) {
            BlockState corner = helper.getLevel().getBlockState(origin.south(tier * TestStructures.TIER_LOOP_SPACING));
            helper.assertTrue(corner.is(TestStructures.BELT_TIERS.get(tier).get()), "the tier stands");
            helper.assertTrue(corner.getValue(BeltBlock.SHAPE) != BeltShape.STRAIGHT, "its corner curves");
        }
        int fed = TestStructures.TIER_LOOP_ROUNDS * 6;
        BoundingBox loops = BoundingBox.fromCorners(origin, origin.offset(TestStructures.TIER_LOOP_WIDTH, 1,
                (TestStructures.BELT_TIERS.size() - 1) * TestStructures.TIER_LOOP_SPACING + TestStructures.TIER_LOOP_DEPTH));
        helper.runAfterDelay(fed * TICKS_PER_BLOCK + 40, () -> {
            helper.assertValueEqual(cargoIn(helper, loops), fed * TestStructures.BELT_TIERS.size(), "all fed");
            helper.assertTrue(graph(helper).awakeLines() > 0, "the loops keep moving");
            helper.succeed();
        });
    }

    /** Counts cargo of one kind on an output belt. */
    private static int onOutput(GameTestHelper helper, BlockPos splitter, Direction side, int kind) {
        int[] count = new int[1];
        graph(helper).forEachCargo((pos, distance, cargo) -> {
            for (int step = 1; step <= TestStructures.SPLITTER_OUTPUT_LENGTH; step++) {
                if (pos == splitter.relative(side, step).asLong() && cargo == kind) {
                    count[0]++;
                }
            }
        });
        return count[0];
    }

    /** {@code belt_splitter} with alternating iron and cobblestone. */
    private static BlockPos placeSplitterLine(GameTestHelper helper, boolean filter) {
        TestStructures.placeSplitterLine(helper.getLevel(), helper.absolutePos(LINE_ORIGIN), filter, TestStructures.SPLITTER_OUTPUT_LENGTH + 1);
        return helper.absolutePos(LINE_ORIGIN.east(TestStructures.SPLITTER_POS));
    }

    private static void splitterShares(GameTestHelper helper) {
        BlockPos splitter = placeSplitterLine(helper, false);
        int iron = cargoId(helper, Items.IRON_INGOT);
        int cobblestone = cargoId(helper, Items.COBBLESTONE);
        helper.runAfterDelay(320, () -> {
            // ten packages over three outputs
            List<Integer> shares = new ArrayList<>();
            for (Direction side : List.of(Direction.EAST, Direction.SOUTH, Direction.NORTH)) {
                shares.add(onOutput(helper, splitter, side, iron) + onOutput(helper, splitter, side, cobblestone));
            }
            shares.sort(null);
            helper.assertValueEqual(shares, List.of(3, 3, 4), "shares");
            helper.succeed();
        });
    }

    private static void filterSplitter(GameTestHelper helper) {
        BlockPos splitter = placeSplitterLine(helper, true);
        int iron = cargoId(helper, Items.IRON_INGOT);
        int cobblestone = cargoId(helper, Items.COBBLESTONE);
        helper.runAfterDelay(320, () -> {
            helper.assertValueEqual(onOutput(helper, splitter, Direction.EAST, iron) + onOutput(helper, splitter, Direction.NORTH, iron), 0, "no iron elsewhere");
            helper.assertValueEqual(onOutput(helper, splitter, Direction.SOUTH, cobblestone), 0, "no cobblestone south");
            helper.assertTrue(onOutput(helper, splitter, Direction.SOUTH, iron) > 0, "iron went south");
            helper.assertTrue(onOutput(helper, splitter, Direction.EAST, cobblestone) > 0, "cobblestone went east");
            helper.assertTrue(onOutput(helper, splitter, Direction.NORTH, cobblestone) > 0, "cobblestone went north");
            helper.succeed();
        });
    }

    private static void cobblestoneFilterSplitter(GameTestHelper helper) {
        BlockPos splitter = placeSplitterLine(helper, true);
        BeltManager manager = BeltManager.get(helper.getLevel());
        ItemFilter cobblestones = ItemFilter.of(Items.COBBLESTONE);
        graph(helper).setFilter(splitter.asLong(), splitter.south().asLong(), manager.filters().idOf(cobblestones));
        int iron = cargoId(helper, Items.IRON_INGOT);
        int cobblestone = cargoId(helper, Items.COBBLESTONE);
        helper.runAfterDelay(320, () -> {
            helper.assertValueEqual(onOutput(helper, splitter, Direction.SOUTH, iron), 0, "no iron south");
            helper.assertValueEqual(onOutput(helper, splitter, Direction.EAST, cobblestone) + onOutput(helper, splitter, Direction.NORTH, cobblestone), 0,
                    "no cobblestone elsewhere");
            helper.assertTrue(onOutput(helper, splitter, Direction.SOUTH, cobblestone) > 0, "cobblestone went south");
            helper.assertTrue(onOutput(helper, splitter, Direction.EAST, iron) + onOutput(helper, splitter, Direction.NORTH, iron) > 0, "iron went on");
            helper.succeed();
        });
    }

    private static BlockPos mergerTarget() {
        return LINE_ORIGIN.east(TestStructures.MERGER_TARGET_CHEST);
    }

    private static void mergerStructure(GameTestHelper helper) {
        TestStructures.placeMergerLine(helper.getLevel(), helper.absolutePos(LINE_ORIGIN), BeltTier.RAPID, BeltTier.SIMPLE, BeltTier.SWIFT,
                BeltTier.RAPID, 8);
        helper.succeedWhen(() -> {
            helper.assertValueEqual(count(helper, mergerTarget(), Items.IRON_INGOT), 8, "iron from behind");
            helper.assertValueEqual(count(helper, mergerTarget(), Items.COBBLESTONE), 8, "cobblestone from the north");
            helper.assertValueEqual(count(helper, mergerTarget(), Items.RAW_COPPER), 8, "raw copper from the south");
        });
    }

    /** Two fast inputs and a slow output, so both inputs always wait and have to alternate. */
    private static void mergerTurns(GameTestHelper helper) {
        TestStructures.placeMergerLine(helper.getLevel(), helper.absolutePos(LINE_ORIGIN), BeltTier.RAPID, BeltTier.RAPID, null,
                BeltTier.SIMPLE, 16);
        helper.runAfterDelay(300, () -> {
            int iron = count(helper, mergerTarget(), Items.IRON_INGOT);
            int cobblestone = count(helper, mergerTarget(), Items.COBBLESTONE);
            helper.assertTrue(iron + cobblestone >= 8, "the output ran: " + iron + " iron, " + cobblestone + " cobblestone");
            helper.assertTrue(Math.abs(iron - cobblestone) <= 1, "by turns: " + iron + " iron, " + cobblestone + " cobblestone");
            helper.succeed();
        });
    }

    private static void liftStructure(GameTestHelper helper) {
        TestStructures.placeLiftLine(helper.getLevel(), helper.absolutePos(LINE_ORIGIN), List.of(new ItemStack(Items.IRON_INGOT, 6)));
        helper.runAfterDelay(650, () -> {
            helper.assertValueEqual(count(helper, LINE_ORIGIN.east(TestStructures.LIFT_TARGET_CHEST), Items.IRON_INGOT), 6,
                    "all of it came through both lifts");
            helper.succeed();
        });
    }

    private static void portLine(GameTestHelper helper) {
        TestStructures.ALL.get("port_line").place(helper.getLevel(), helper.absolutePos(LINE_ORIGIN));
        BlockPos target = LINE_ORIGIN.east(TestStructures.PORT_LINE_TARGET);
        helper.succeedWhen(() -> {
            for (ItemStack stack : TestStructures.PORT_LINE_FEED) {
                helper.assertValueEqual(count(helper, target, stack.getItem()), stack.getCount(), "arrived: " + stack.getItem());
            }
        });
    }

    private static void liftLinks(GameTestHelper helper) {
        TestStructures.ALL.get("lift_links").place(helper.getLevel(), helper.absolutePos(LINE_ORIGIN));
        GateLink[][] ends = {{GateLink.JOINED, GateLink.JOINED}, {GateLink.NONE, GateLink.LINKED}, {GateLink.LINKED, GateLink.WRONG},
                {GateLink.JOINED, GateLink.JOINED}};
        helper.runAfterDelay(5, () -> {
            for (int row = 0; row < ends.length; row++) {
                BlockPos bottom = LINE_ORIGIN.south(row * TestStructures.LIFT_LINK_SPACING).east();
                helper.assertBlockProperty(bottom, CargoLiftBlock.LINK, ends[row][0]);
                helper.assertBlockProperty(bottom.above(), CargoLiftBlock.LINK, ends[row][1]);
            }
            BlockPos down = LINE_ORIGIN.south(TestStructures.LIFT_LINK_SPACING).east();
            helper.assertBlockProperty(down, CargoLiftBlock.DOWN, true);
            helper.assertBlockProperty(LINE_ORIGIN.east(2).above(), CargoJunctionBlock.SIDES.get(Direction.WEST), CargoJunctionBlock.Side.IN);
            // the junction placed last decides
            BlockPos turned = LINE_ORIGIN.south(3 * TestStructures.LIFT_LINK_SPACING);
            helper.assertBlockProperty(turned.east(), CargoLiftBlock.DOWN, true);
            helper.assertBlockProperty(turned, CargoJunctionBlock.SIDES.get(Direction.EAST), CargoJunctionBlock.Side.IN);
            helper.assertBlockProperty(turned.east(2).above(), CargoJunctionBlock.SIDES.get(Direction.WEST), CargoJunctionBlock.Side.OUT);
            BlockPos pair = LINE_ORIGIN.south(4 * TestStructures.LIFT_LINK_SPACING);
            helper.assertBlockProperty(pair, CargoJunctionBlock.SIDES.get(Direction.EAST), CargoJunctionBlock.Side.NONE);
            helper.assertBlockProperty(pair.east(), CargoJunctionBlock.SIDES.get(Direction.WEST), CargoJunctionBlock.Side.NONE);
            helper.succeed();
        });
    }

    private static void lampCrafter(GameTestHelper helper) {
        TestStructures.ALL.get("lamp_crafter").place(helper.getLevel(), helper.absolutePos(LINE_ORIGIN));
        helper.runAfterDelay(5, () -> {
            BlockPos row = LINE_ORIGIN.east();
            helper.assertBlockProperty(row, CargoJunctionBlock.SIDES.get(Direction.WEST), CargoJunctionBlock.Side.IN);
            helper.assertBlockProperty(row.south(2), CargoJunctionBlock.SIDES.get(Direction.WEST), CargoJunctionBlock.Side.OUT);
            helper.assertBlockProperty(row.south(4).above(), CargoLiftBlock.LINK, GateLink.WRONG);
            for (int crafter = 1; crafter < TestStructures.LAMP_CRAFTER_ROWS; crafter += 2) {
                helper.assertBlockProperty(row.south(crafter), BlockStateProperties.TRIGGERED, true);
            }
            helper.succeed();
        });
    }

    private static void junctionChain(GameTestHelper helper) {
        TestStructures.ALL.get("junction_chain").place(helper.getLevel(), helper.absolutePos(LINE_ORIGIN));
        helper.succeedWhen(() -> {
            helper.assertValueEqual(TestStructures.count(helper.getLevel(), helper.absolutePos(LINE_ORIGIN)), 0, "the source is empty");
            helper.assertValueEqual(TestStructures.count(helper.getLevel(), helper.absolutePos(LINE_ORIGIN.east(4).north(2))), 0,
                    "the merger's source is empty");
            helper.assertTrue(TestStructures.count(helper.getLevel(), helper.absolutePos(LINE_ORIGIN.east(2).north(2))) > 0,
                    "the first splitter's port filled its chest");
            helper.assertTrue(count(helper, LINE_ORIGIN.east(6), Items.COBBLESTONE) >= 32, "the merger's cobblestone arrived");
        });
    }

    /** The belts run empty after clearing the source. */
    private static void creativeBlocks(GameTestHelper helper) {
        TestStructures.ALL.get("creative_blocks").place(helper.getLevel(), helper.absolutePos(LINE_ORIGIN));
        helper.runAfterDelay(150, () -> {
            helper.assertTrue(packagesOn(helper, LINE_ORIGIN.east(2), TestStructures.PORT_LINE_TARGET - 3) > 0, "the line is busy");
            helper.getBlockEntity(LINE_ORIGIN, CreativeItemSourceBlockEntity.class).setItem(null);
        });
        helper.runAfterDelay(151, () -> helper.succeedWhen(() -> helper.assertValueEqual(
                packagesOn(helper, LINE_ORIGIN.east(2), TestStructures.PORT_LINE_TARGET - 3), 0, "the void took everything")));
    }

    /** Packages on {@code length} belts, starting at {@code first}. */
    private static int packagesOn(GameTestHelper helper, BlockPos first, int length) {
        int count = 0;
        for (int step = 0; step < length; step++) {
            count += BeltStore.in(helper.getLevel()).graph().cargoOn(helper.absolutePos(first.east(step)).asLong()).length;
        }
        return count;
    }

    private static void portStacks(GameTestHelper helper) {
        BlockPos origin = new BlockPos(0, 1, 2);
        TestStructures.ALL.get("port_stacks").place(helper.getLevel(), helper.absolutePos(origin));
        BeltManager manager = BeltManager.get(helper.getLevel());
        helper.succeedWhen(() -> {
            for (int row = 0; row < TestStructures.PORT_STACKS_COUNTS.size(); row++) {
                for (int side : new int[] {0, TestStructures.PORT_STACKS_BLOCKS}) {
                    for (int step = 0; step < TestStructures.PORT_STACKS_BELTS; step++) {
                        BlockPos belt = origin.south(row * TestStructures.PORT_STACKS_ROW).east(side + 2 + step);
                        int[] cargo = BeltStore.of(manager).graph().cargoOn(helper.absolutePos(belt).asLong());
                        helper.assertValueEqual(cargo.length, 1, "one package on " + belt);
                        helper.assertValueEqual(Parcel.count(cargo[0]), TestStructures.PORT_STACKS_COUNTS.get(row), "its count on " + belt);
                    }
                }
            }
        });
    }

    private static void portFurnace(GameTestHelper helper) {
        BlockPos origin = new BlockPos(0, 1, 6);
        TestStructures.ALL.get("port_furnace").place(helper.getLevel(), helper.absolutePos(origin));
        helper.succeedWhen(() -> {
            helper.assertValueEqual(count(helper, origin.east(TestStructures.PORT_FURNACE_TARGET), Items.IRON_INGOT), TestStructures.PORT_FURNACE_ORE,
                    "all the iron smelted and arrived");
            helper.assertValueEqual(count(helper, origin, Items.RAW_IRON), 0, "no ore left in the source");
        });
    }

    private static void portTakenFace(GameTestHelper helper) {
        BlockPos origin = new BlockPos(0, 1, 4);
        TestStructures.ALL.get("port_taken_face").place(helper.getLevel(), helper.absolutePos(origin));
        BlockPos chest = origin.east(TestStructures.PORT_TAKEN_CHEST);
        PortStore ports = PortStore.in(helper.getLevel());
        helper.assertValueEqual(ports.roleAt(helper.absolutePos(chest.north())), PortRole.NEUTRAL, "the north output is not connected");
        helper.assertTrue(helper.getBlockState(chest.north()).getValue(BeltBlock.UNLINKED), "its lamps are off");
        helper.assertValueEqual(ports.roleAt(helper.absolutePos(chest.west())), PortRole.INPUT, "the west input works");
        helper.assertFalse(helper.getBlockState(chest.west()).getValue(BeltBlock.UNLINKED), "its lamps are on");
        helper.succeedWhen(() -> helper.assertValueEqual(count(helper, chest.east(TestStructures.PORT_TAKEN_TARGET), Items.IRON_INGOT), 16,
                "the east output works"));
    }

    private static void beltSystem(GameTestHelper helper) {
        TestStructures.ALL.get("belt_system").place(helper.getLevel(), helper.absolutePos(SYSTEM_ORIGIN));
        BlockPos north = SYSTEM_ORIGIN.east(TestStructures.SYSTEM_FILTER).north(TestStructures.SYSTEM_BRANCH_CHEST);
        BlockPos south = SYSTEM_ORIGIN.east(TestStructures.SYSTEM_SPLITTER).south(TestStructures.SYSTEM_BRANCH_CHEST);
        BlockPos target = SYSTEM_ORIGIN.east(TestStructures.SYSTEM_TARGET_CHEST);
        helper.succeedWhen(() -> {
            helper.assertTrue(count(helper, north, Items.COBBLESTONE) >= 2, "cobblestone filtered north: " + count(helper, north, Items.COBBLESTONE));
            helper.assertValueEqual(count(helper, north, Items.RAW_IRON), 0, "no iron filtered north");
            helper.assertTrue(count(helper, south, Items.RAW_IRON) >= 1, "iron split south: " + count(helper, south, Items.RAW_IRON));
            helper.assertTrue(count(helper, target, Items.RAW_IRON) >= 1, "iron at the end: " + count(helper, target, Items.RAW_IRON));
        });
    }
}
