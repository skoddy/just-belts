package com.skottie.justbelts.dev.gametest;

import java.util.HashSet;
import java.util.Set;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltInput;
import com.skottie.justbelts.conveyor.BeltLinks;
import com.skottie.justbelts.conveyor.BeltRoute;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.GateLink;
import com.skottie.justbelts.conveyor.JunctionBlock;
import com.skottie.justbelts.conveyor.SplitterBlock;
import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.port.PortRole;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.ModBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;

/** Splitters, mergers and cargo ports directly next to each other, without belts. */
final class JunctionTests {
    private static final Identifier AREA = JustBelts.id(ModGameTests.emptyName(9));
    private static final BlockPos SOURCE = new BlockPos(1, 1, 4);
    private static final int FED = 24;

    private JunctionTests() {
    }

    static void register() {
        ModGameTests.add("junction_chain_moves_everything_from_chest_to_chest", AREA, 600, JunctionTests::chain);
        ModGameTests.add("junction_splitter_shares_among_ports_beside_it", AREA, 600, JunctionTests::splitIntoPorts);
        ModGameTests.add("junction_output_against_output_stays_apart", AREA, 10, JunctionTests::outputAgainstOutput);
        ModGameTests.add("junction_link_comes_with_the_block_between", AREA, 600, JunctionTests::linkComes);
        ModGameTests.add("junction_takes_a_ramp_climbing_into_it", AREA, 600, JunctionTests::rampIntoJunction);
        ModGameTests.add("filter_splitter_keeps_the_filter_of_a_ramp_output", AREA, 1500, JunctionTests::filterOnRampOutput);
        ModGameTests.add("belt_input_is_found_at_the_end_of_its_line", AREA, 5, JunctionTests::inputs);
    }

    private static void junction(GameTestHelper helper, BlockPos at, Block block, Direction facing) {
        helper.setBlock(at, block.defaultBlockState().setValue(SplitterBlock.FACING, facing));
    }

    /** Places a port and a belt in its block. */
    private static void port(GameTestHelper helper, BlockPos at, Direction gate, boolean output) {
        helper.setBlock(at, TestStructures.portBelt(output ? gate : gate.getOpposite(), gate.getOpposite()));
    }

    private static void chest(GameTestHelper helper, BlockPos at, int iron) {
        helper.setBlock(at, Blocks.CHEST);
        if (iron > 0) {
            helper.getBlockEntity(at, ChestBlockEntity.class).setItem(0, new ItemStack(Items.IRON_INGOT, iron));
        }
    }

    private static int count(GameTestHelper helper, BlockPos chest) {
        ChestBlockEntity entity = helper.getBlockEntity(chest, ChestBlockEntity.class);
        int count = 0;
        for (int slot = 0; slot < entity.getContainerSize(); slot++) {
            count += entity.getItem(slot).getCount();
        }
        return count;
    }

    private static PortRole role(GameTestHelper helper, BlockPos at) {
        return PortStore.in(helper.getLevel()).roleAt(helper.absolutePos(at));
    }

    private static void assertGate(GameTestHelper helper, BlockPos at, Direction side, GateLink link) {
        helper.assertBlockProperty(at, JunctionBlock.SIDES.get(side), link);
    }

    /** Finds the input at the end of a line, used for the jam lamps. */
    private static void inputs(GameTestHelper helper) {
        // port, splitter, merger, port
        BlockPos splitter = SOURCE.east(3);
        chest(helper, SOURCE, 0);
        port(helper, SOURCE.east(), Direction.EAST, true);
        belt(helper, SOURCE.east(2), BeltShape.STRAIGHT);
        junction(helper, splitter, ModBlocks.SPLITTER.get(), Direction.EAST);
        BlockPos merger = splitter.east(2);
        belt(helper, splitter.east(), BeltShape.STRAIGHT);
        junction(helper, merger, ModBlocks.MERGER.get(), Direction.EAST);
        BlockPos intoChest = merger.east();
        port(helper, intoChest, Direction.WEST, false);
        chest(helper, intoChest.east(), 0);
        PortStore.in(helper.getLevel()).relinkAt(helper.absolutePos(intoChest));
        // ramp into a merger one block higher
        BlockPos ramp = SOURCE.north(2);
        belt(helper, ramp, BeltShape.RAMP_UP);
        BlockPos above = ramp.east().above();
        junction(helper, above, ModBlocks.MERGER.get(), Direction.EAST);
        // belt into a lift that feeds a merger directly, and a belt with an open end
        BlockPos inlet = SOURCE.south(3).east();
        belt(helper, inlet.west(), BeltShape.STRAIGHT);
        helper.assertTrue(ModBlocks.CARGO_LIFT.get().place(helper.getLevel(), helper.absolutePos(inlet), Direction.EAST), "the lift's bottom stands");
        BlockPos outlet = inlet.above();
        helper.assertTrue(ModBlocks.CARGO_LIFT.get().place(helper.getLevel(), helper.absolutePos(outlet), Direction.WEST), "the lift's top stands");
        junction(helper, outlet.east(), ModBlocks.MERGER.get(), Direction.EAST);
        belt(helper, inlet.east(3), BeltShape.STRAIGHT);
        // belt into a lift without an outlet, so the lift does not run
        BlockPos standing = SOURCE.north(4).east();
        belt(helper, standing.west(), BeltShape.STRAIGHT);
        helper.assertTrue(ModBlocks.CARGO_LIFT.get().place(helper.getLevel(), helper.absolutePos(standing), Direction.EAST), "the bottom stands");
        helper.assertTrue(ModBlocks.CARGO_LIFT.get().place(helper.getLevel(), helper.absolutePos(standing.above()), Direction.WEST), "the top stands");

        Set<BeltInput> expected = Set.of(input(helper, splitter, false), input(helper, merger, false), input(helper, intoChest, true),
                input(helper, above, false), input(helper, inlet, false), input(helper, outlet.east(), false),
                input(helper, standing, false));
        Set<BeltInput> found = new HashSet<>();
        BeltStore.in(helper.getLevel()).graph().forEachSegment((segment, cells) -> {
            BlockPos last = BlockPos.of(cells[cells.length - 1]);
            BeltInput input = helper.getBounds().contains(Vec3.atCenterOf(last)) ? BeltInput.after(helper.getLevel(), last) : null;
            if (input != null) {
                found.add(input);
            }
        });
        helper.assertValueEqual(found, expected, "the inputs at the lines' ends");
        // next lines: out of the splitter, up the lift, and none after the merger
        ways(helper, splitter.west(), splitter.east());
        ways(helper, merger.west(), intoChest);
        ways(helper, inlet, outlet);
        ways(helper, ramp);
        ways(helper, inlet.east(3));
        // out of the splitter, through the adjacent merger and down a ramp
        BlockPos first = ramp.east(4).above();
        belt(helper, first.west(), BeltShape.STRAIGHT);
        junction(helper, first, ModBlocks.SPLITTER.get(), Direction.EAST);
        junction(helper, first.east(), ModBlocks.MERGER.get(), Direction.EAST);
        belt(helper, first.east(2).below(), BeltShape.RAMP_DOWN);
        ways(helper, first.west(), first.east(2).below());
        // an unlinked port has its lamps off, so it cannot show a jam
        helper.assertTrue(PortStore.in(helper.getLevel()).setAccess(helper.absolutePos(intoChest), Direction.NORTH.get3DDataValue()),
                "the input takes the chest's north face");
        BlockPos taken = intoChest.east().north();
        port(helper, taken, Direction.NORTH, false);
        helper.assertBlockProperty(taken, BeltBlock.UNLINKED, true);
        helper.assertTrue(BeltInput.after(helper.getLevel(), helper.absolutePos(taken)) == null, "a port linked to nothing");
        helper.succeed();
    }

    /** Checks the next lines after the one ending at {@code last}. */
    private static void ways(GameTestHelper helper, BlockPos last, BlockPos... expected) {
        Set<BlockPos> found = new HashSet<>();
        for (long way : BeltLinks.after(BeltRoute.lookup(helper.getLevel()), helper.absolutePos(last).asLong())) {
            found.add(BlockPos.of(way));
        }
        Set<BlockPos> wanted = new HashSet<>();
        for (BlockPos way : expected) {
            wanted.add(helper.absolutePos(way));
        }
        helper.assertValueEqual(found, wanted, "the ways after " + last);
    }

    private static void belt(GameTestHelper helper, BlockPos at, BeltShape shape) {
        helper.setBlock(at, ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST).setValue(BeltBlock.SHAPE, shape));
    }

    /** Input reached from the west. */
    private static BeltInput input(GameTestHelper helper, BlockPos at, boolean port) {
        return new BeltInput(helper.absolutePos(at), Direction.WEST, port);
    }

    /** Chest, port, two splitters, merger, port, chest. */
    private static void chain(GameTestHelper helper) {
        chest(helper, SOURCE, FED);
        port(helper, SOURCE.east(), Direction.EAST, true);
        junction(helper, SOURCE.east(2), ModBlocks.SPLITTER.get(), Direction.EAST);
        junction(helper, SOURCE.east(3), ModBlocks.SPLITTER.get(), Direction.EAST);
        junction(helper, SOURCE.east(4), ModBlocks.MERGER.get(), Direction.EAST);
        port(helper, SOURCE.east(5), Direction.WEST, false);
        BlockPos target = SOURCE.east(6);
        chest(helper, target, 0);
        // the chest was placed after its port
        PortStore.in(helper.getLevel()).relinkAt(helper.absolutePos(SOURCE.east(5)));
        helper.assertValueEqual(role(helper, SOURCE.east()), PortRole.OUTPUT, "its belt runs into a splitter: output");
        helper.assertValueEqual(role(helper, SOURCE.east(5)), PortRole.INPUT, "its belt comes out of a merger: input");
        assertGate(helper, SOURCE.east(2), Direction.WEST, GateLink.LINKED);
        // JOINED shows the belt piece between two blocks
        assertGate(helper, SOURCE.east(2), Direction.EAST, GateLink.JOINED);
        assertGate(helper, SOURCE.east(2), Direction.NORTH, GateLink.NONE);
        assertGate(helper, SOURCE.east(3), Direction.WEST, GateLink.JOINED);
        assertGate(helper, SOURCE.east(4), Direction.WEST, GateLink.JOINED);
        assertGate(helper, SOURCE.east(4), Direction.EAST, GateLink.LINKED);
        helper.succeedWhen(() -> {
            helper.assertValueEqual(count(helper, target), FED, "everything arrived");
            helper.assertValueEqual(count(helper, SOURCE), 0, "the source is empty");
        });
    }

    private static void rampIntoJunction(GameTestHelper helper) {
        BlockPos[] targets = {rampRow(helper, SOURCE.north(2), ModBlocks.MERGER.get()), rampRow(helper, SOURCE.south(2), ModBlocks.SPLITTER.get())};
        helper.succeedWhen(() -> {
            for (BlockPos target : targets) {
                helper.assertValueEqual(count(helper, target), FED, "everything climbed through");
            }
        });
    }

    /** Chest, port, ramp up, {@code block}, port, chest. Returns the target chest. */
    private static BlockPos rampRow(GameTestHelper helper, BlockPos start, Block block) {
        chest(helper, start, FED);
        port(helper, start.east(), Direction.EAST, true);
        helper.setBlock(start.east(2), ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST)
                .setValue(BeltBlock.SHAPE, BeltShape.RAMP_UP));
        BlockPos junction = start.east(3).above();
        junction(helper, junction, block, Direction.EAST);
        BlockPos target = junction.east(2);
        chest(helper, target, 0);
        port(helper, junction.east(), Direction.WEST, false);
        assertGate(helper, junction, Direction.WEST, GateLink.LINKED);
        return target;
    }

    /** The ramp starts one block below the splitter, the filter still has to apply. */
    private static void filterOnRampOutput(GameTestHelper helper) {
        BlockPos source = SOURCE.above();
        chest(helper, source, FED);
        helper.getBlockEntity(source, ChestBlockEntity.class).setItem(1, new ItemStack(Items.COBBLESTONE, FED));
        port(helper, source.east(), Direction.EAST, true);
        BlockPos splitter = source.east(2);
        junction(helper, splitter, ModBlocks.FILTER_SPLITTER.get(), Direction.EAST);
        BlockPos ramp = splitter.east().below();
        helper.setBlock(ramp, ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST)
                .setValue(BeltBlock.SHAPE, BeltShape.RAMP_DOWN));
        BlockPos down = ramp.east(2);
        chest(helper, down, 0);
        port(helper, ramp.east(), Direction.WEST, false);
        BlockPos side = splitter.north(2);
        chest(helper, side, 0);
        port(helper, splitter.north(), Direction.SOUTH, false);
        assertGate(helper, splitter, Direction.EAST, GateLink.LINKED);
        BeltManager manager = BeltManager.get(helper.getLevel());
        BeltStore.of(manager).graph().setFilter(helper.absolutePos(splitter).asLong(), helper.absolutePos(splitter.east()).asLong(),
                manager.filters().idOf(ItemFilter.of(Items.IRON_INGOT)));
        helper.succeedWhen(() -> {
            helper.assertValueEqual(count(helper, down), FED, "all of the iron went down the ramp");
            helper.assertValueEqual(count(helper, side), FED, "all of the cobblestone went out of the side");
            helper.assertValueEqual(helper.getBlockEntity(down, ChestBlockEntity.class).countItem(Items.IRON_INGOT), FED, "only iron down the ramp");
        });
    }

    private static void splitIntoPorts(GameTestHelper helper) {
        chest(helper, SOURCE, FED);
        port(helper, SOURCE.east(), Direction.EAST, true);
        BlockPos splitter = SOURCE.east(2);
        junction(helper, splitter, ModBlocks.SPLITTER.get(), Direction.EAST);
        BlockPos[] chests = new BlockPos[3];
        Direction[] sides = {Direction.NORTH, Direction.EAST, Direction.SOUTH};
        for (int i = 0; i < 3; i++) {
            chests[i] = splitter.relative(sides[i], 2);
            chest(helper, chests[i], 0);
            port(helper, splitter.relative(sides[i]), sides[i].getOpposite(), false);
            helper.assertValueEqual(role(helper, splitter.relative(sides[i])), PortRole.INPUT, "its belt comes out of a splitter: input");
            assertGate(helper, splitter, sides[i], GateLink.LINKED);
        }
        helper.succeedWhen(() -> {
            for (BlockPos chest : chests) {
                helper.assertValueEqual(count(helper, chest), FED / 3, "a third in each");
            }
        });
    }

    /** Two outputs facing each other are not linked. A port without a store does nothing. */
    private static void outputAgainstOutput(GameTestHelper helper) {
        BlockPos west = SOURCE.east(2);
        BlockPos east = SOURCE.east(3);
        junction(helper, west, ModBlocks.SPLITTER.get(), Direction.EAST);
        junction(helper, east, ModBlocks.SPLITTER.get(), Direction.WEST);
        assertGate(helper, west, Direction.EAST, GateLink.WRONG);
        assertGate(helper, east, Direction.WEST, GateLink.WRONG);
        port(helper, west.north(), Direction.SOUTH, false);
        helper.assertValueEqual(role(helper, west.north()), PortRole.NEUTRAL, "no store behind the port");
        assertGate(helper, west, Direction.NORTH, GateLink.LINKED);
        // the port works once there is a store
        chest(helper, west.north(2), 0);
        PortStore.in(helper.getLevel()).relinkAt(helper.absolutePos(west.north()));
        helper.assertValueEqual(role(helper, west.north()), PortRole.INPUT, "its belt comes out of a splitter: input");
        helper.succeed();
    }

    private static void linkComes(GameTestHelper helper) {
        chest(helper, SOURCE, FED);
        port(helper, SOURCE.east(), Direction.EAST, true);
        junction(helper, SOURCE.east(2), ModBlocks.SPLITTER.get(), Direction.EAST);
        BlockPos middle = SOURCE.east(3);
        port(helper, SOURCE.east(4), Direction.WEST, false);
        BlockPos target = SOURCE.east(5);
        chest(helper, target, 0);
        PortStore.in(helper.getLevel()).relinkAt(helper.absolutePos(SOURCE.east(4)));
        // the port is already an input, but nothing reaches it
        helper.assertValueEqual(role(helper, SOURCE.east(4)), PortRole.INPUT, "its belt runs into the store: input");
        helper.runAfterDelay(40, () -> {
            helper.assertValueEqual(count(helper, target), 0, "nothing crossed the gap");
            junction(helper, middle, ModBlocks.SPLITTER.get(), Direction.EAST);
            helper.succeedWhen(() -> helper.assertValueEqual(count(helper, target), FED, "everything arrived"));
        });
    }
}
