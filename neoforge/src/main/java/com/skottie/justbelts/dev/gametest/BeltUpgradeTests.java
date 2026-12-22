package com.skottie.justbelts.dev.gametest;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.SplitterBlock;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.port.CargoPortBlock;
import com.skottie.justbelts.port.PortRole;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.linecore.BeltGraph;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Changing the tier of existing belts. */
final class BeltUpgradeTests {
    private static final Identifier AREA = JustBelts.id(ModGameTests.emptyName(9));
    private static final Identifier LONG_AREA = JustBelts.id(ModGameTests.emptyName(21));
    private static final BlockPos START = new BlockPos(1, 1, 4);
    /** Straight belts, a curve, a ramp and a belt one block higher. */
    private static final List<BlockPos> LINE = List.of(START, START.east(), START.east(2), START.east(2).south(), START.east(2).south(2).above());

    private BeltUpgradeTests() {
    }

    static void register() {
        ModGameTests.add("belt_upgrade_keeps_the_line_and_its_cargo", AREA, 10, BeltUpgradeTests::wholeLine);
        ModGameTests.add("belt_upgrade_against_the_line_changes_only_other_tiers", AREA, 5, BeltUpgradeTests::againstTheLine);
        ModGameTests.add("belt_upgrade_of_one_belt", AREA, 5, BeltUpgradeTests::oneBelt);
        ModGameTests.add("belt_upgrade_needs_a_belt_for_each", AREA, 5, BeltUpgradeTests::tooFewBelts);
        ModGameTests.add("belt_upgrade_from_afar_gives_the_belts_back", AREA, 5, BeltUpgradeTests::fromAfar);
        ModGameTests.add("belt_upgrade_is_sixteen_blocks_at_most", LONG_AREA, 5, BeltUpgradeTests::longest);
        ModGameTests.add("belt_upgrade_ends_at_a_splitter", AREA, 5, BeltUpgradeTests::endsAtASplitter);
        ModGameTests.add("belt_upgrade_keeps_a_port_with_its_settings", AREA, 5, BeltUpgradeTests::port);
    }

    private static BlockState belt(Direction facing, BeltShape shape) {
        return ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, facing).setValue(BeltBlock.SHAPE, shape);
    }

    private static void straight(GameTestHelper helper, int length) {
        for (int step = 0; step < length; step++) {
            helper.setBlock(START.east(step), belt(Direction.EAST, BeltShape.STRAIGHT));
        }
    }

    private static void line(GameTestHelper helper) {
        straight(helper, 2);
        helper.setBlock(LINE.get(2), belt(Direction.SOUTH, BeltShape.STRAIGHT));
        helper.setBlock(LINE.get(3), belt(Direction.SOUTH, BeltShape.RAMP_UP));
        helper.setBlock(LINE.get(4), belt(Direction.SOUTH, BeltShape.STRAIGHT));
    }

    private static Player playerWith(GameTestHelper helper, int swiftBelts) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.SWIFT_BELT.get(), swiftBelts));
        return player;
    }

    /** Clicks both belts and returns the result of the second click. */
    private static InteractionResult upgrade(GameTestHelper helper, Player player, BlockPos from, BlockPos to) {
        click(helper, player, from);
        return click(helper, player, to);
    }

    private static InteractionResult click(GameTestHelper helper, Player player, BlockPos relative) {
        BlockPos at = helper.absolutePos(relative);
        return player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false)));
    }

    private static void assertBelts(GameTestHelper helper, Player player, int swift, int simple) {
        helper.assertValueEqual(player.getInventory().countItem(ModItems.SWIFT_BELT.get()), swift, "Swift Belts left");
        helper.assertValueEqual(player.getInventory().countItem(ModItems.SIMPLE_BELT.get()), simple, "Simple Belts that came back");
    }

    private static void wholeLine(GameTestHelper helper) {
        line(helper);
        BeltGraph graph = BeltStore.in(helper.getLevel()).graph();
        int iron = BeltManager.get(helper.getLevel()).items().idOf(ItemKey.of(Items.IRON_INGOT));
        List<BlockState> before = new ArrayList<>();
        for (BlockPos at : LINE) {
            before.add(helper.getBlockState(at));
            graph.putAt(helper.absolutePos(at).asLong(), BeltGraph.HALF_BLOCK, iron);
        }
        Player player = playerWith(helper, 8);
        helper.assertTrue(upgrade(helper, player, LINE.getFirst(), LINE.getLast()).consumesAction(), "the line is upgraded");
        Set<Long> carrying = new HashSet<>();
        graph.forEachCargo((pos, distance, cargo) -> carrying.add(pos));
        for (int i = 0; i < LINE.size(); i++) {
            helper.assertValueEqual(helper.getBlockState(LINE.get(i)), ModBlocks.SWIFT_BELT.get().withPropertiesOf(before.get(i)), "belt " + i);
            helper.assertTrue(carrying.contains(helper.absolutePos(LINE.get(i)).asLong()), "the package on belt " + i + " stays");
        }
        helper.assertBlockPresent(Blocks.AIR, START.above());
        assertBelts(helper, player, 3, 5);
        helper.runAfterDelay(3, () -> {
            helper.assertItemEntityNotPresent(Items.IRON_INGOT, LINE.get(2), 5);
            helper.succeed();
        });
    }

    private static void againstTheLine(GameTestHelper helper) {
        line(helper);
        helper.setBlock(LINE.get(1), ModBlocks.SWIFT_BELT.get().withPropertiesOf(helper.getBlockState(LINE.get(1))));
        Player player = playerWith(helper, 4);
        helper.assertTrue(upgrade(helper, player, LINE.getLast(), LINE.getFirst()).consumesAction(), "four belts are enough");
        for (BlockPos at : LINE) {
            helper.assertBlockPresent(ModBlocks.SWIFT_BELT.get(), at);
        }
        helper.assertBlockProperty(START, BeltBlock.FACING, Direction.EAST);
        assertBelts(helper, player, 0, 4);
        helper.succeed();
    }

    private static void oneBelt(GameTestHelper helper) {
        straight(helper, 3);
        Player player = playerWith(helper, 8);
        helper.assertTrue(upgrade(helper, player, START.east(), START.east()).consumesAction(), "the belt is upgraded");
        helper.assertBlockPresent(ModBlocks.SIMPLE_BELT.get(), START);
        helper.assertBlockPresent(ModBlocks.SWIFT_BELT.get(), START.east());
        helper.assertBlockPresent(ModBlocks.SIMPLE_BELT.get(), START.east(2));
        assertBelts(helper, player, 7, 1);
        helper.succeed();
    }

    private static void tooFewBelts(GameTestHelper helper) {
        straight(helper, 4);
        Player player = playerWith(helper, 3);
        helper.assertFalse(upgrade(helper, player, START, START.east(3)).consumesAction(), "three belts do not do for four");
        helper.assertBlockPresent(ModBlocks.SIMPLE_BELT.get(), START);
        assertBelts(helper, player, 3, 0);
        helper.succeed();
    }

    /**
     * Distant clicks go through the item's {@code use}. The belts returned to the hand slot must not be overwritten.
     */
    private static void fromAfar(GameTestHelper helper) {
        straight(helper, 4);
        // needs a connection, placing blocks sends packets
        @SuppressWarnings("removal")
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.getInventory().setSelectedSlot(0);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.SWIFT_BELT.get(), 4));
            click(helper, player, START);
            Vec3 above = Vec3.atBottomCenterOf(helper.absolutePos(START.east(3).above(5)));
            player.snapTo(above.x, above.y, above.z, 0, 90);
            player.gameMode.useItem(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
            helper.assertBlockPresent(ModBlocks.SWIFT_BELT.get(), START.east(3));
            assertBelts(helper, player, 0, 4);
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static void longest(GameTestHelper helper) {
        straight(helper, 17);
        Player player = playerWith(helper, 64);
        helper.assertFalse(upgrade(helper, player, START, START.east(16)).consumesAction(), "seventeen are too many");
        helper.assertBlockPresent(ModBlocks.SIMPLE_BELT.get(), START);
        helper.assertTrue(click(helper, player, START.east(15)).consumesAction(), "sixteen are not");
        helper.assertBlockPresent(ModBlocks.SWIFT_BELT.get(), START.east(15));
        helper.assertBlockPresent(ModBlocks.SIMPLE_BELT.get(), START.east(16));
        assertBelts(helper, player, 48, 16);
        helper.succeed();
    }

    /** A splitter separates two lines, so nothing changes. */
    private static void endsAtASplitter(GameTestHelper helper) {
        straight(helper, 5);
        helper.setBlock(START.east(2), ModBlocks.SPLITTER.get().defaultBlockState().setValue(SplitterBlock.FACING, Direction.EAST));
        Player player = playerWith(helper, 64);
        upgrade(helper, player, START, START.east(4));
        for (int step : new int[] {0, 1, 3, 4}) {
            helper.assertBlockPresent(ModBlocks.SIMPLE_BELT.get(), START.east(step));
        }
        helper.assertBlockPresent(ModBlocks.SPLITTER.get(), START.east(2));
        helper.succeed();
    }

    private static void port(GameTestHelper helper) {
        BlockPos at = START.east(3);
        helper.setBlock(at.east(), Blocks.CHEST);
        helper.setBlock(at, ModBlocks.CARGO_PORT.get().defaultBlockState().setValue(CargoPortBlock.FACING, Direction.WEST));
        PortStore ports = PortStore.in(helper.getLevel());
        BlockPos absolute = helper.absolutePos(at);
        int iron = BeltManager.get(helper.getLevel()).filters().idOf(ItemFilter.of(Items.IRON_INGOT));
        ports.setFilter(absolute, iron);
        ports.setTake(absolute, 5);
        ports.setAccess(absolute, Direction.UP.get3DDataValue());
        // placed by a player, so the last belt takes over the port
        Player player = playerWith(helper, 8);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.SIMPLE_BELT.get(), 4));
        helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
        upgrade(helper, player, START, at);
        BlockState before = helper.getBlockState(at);
        helper.assertTrue(BeltBlock.feedsStore(before), "the belt runs into the chest through the port");
        player.getInventory().clearContent();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.SWIFT_BELT.get(), 4));
        helper.assertTrue(upgrade(helper, player, START, at).consumesAction(), "the line is upgraded");
        helper.assertValueEqual(helper.getBlockState(at), ModBlocks.SWIFT_BELT.get().withPropertiesOf(before), "the belt with the port");
        helper.assertValueEqual(ports.role(ports.idAt(absolute)), PortRole.INPUT, "still an input");
        helper.assertValueEqual(ports.filterAt(absolute), iron, "the filter kept");
        helper.assertValueEqual(ports.takeAt(absolute), 5, "the count kept");
        helper.assertValueEqual(ports.accessAt(absolute), Direction.UP.get3DDataValue(), "the face kept");
        assertBelts(helper, player, 0, 4);
        helper.succeed();
    }
}
