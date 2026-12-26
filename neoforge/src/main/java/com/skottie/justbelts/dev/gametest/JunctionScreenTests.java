package com.skottie.justbelts.dev.gametest;

import java.util.List;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.CargoJunctionBlock;
import com.skottie.justbelts.conveyor.CargoJunctionBlock.Rule;
import com.skottie.justbelts.conveyor.CargoJunctionBlock.Side;
import com.skottie.justbelts.conveyor.CargoJunctionBlock.Sign;
import com.skottie.justbelts.conveyor.CargoJunctionMenu;
import com.skottie.justbelts.conveyor.ConveyorInteraction;
import com.skottie.justbelts.conveyor.JunctionLinks;
import com.skottie.justbelts.filter.FilterKeys;
import com.skottie.justbelts.filter.FilterSlotPayload;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.manager.ItemPalette;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.port.CargoPortBlock;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModDataComponents;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.linecore.JunctionRule;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static com.skottie.justbelts.dev.gametest.CargoJunctionTests.*;
import static net.minecraft.core.Direction.*;

/** The menu of the cargo junction. Clicks go through the packets a client sends. */
final class JunctionScreenTests {
    private JunctionScreenTests() {
    }

    static void register() {
        ModGameTests.add("junction_screen_sets_rule_first_and_join", AREA, 20, JunctionScreenTests::buttons);
        ModGameTests.add("junction_screen_joins_a_row_with_shift", AREA, 20, JunctionScreenTests::row);
        ModGameTests.add("junction_screen_hides_filters_that_do_not_count", AREA, 20, JunctionScreenTests::hiddenFilters);
        ModGameTests.add("junction_screen_shift_click_order", AREA, 20, JunctionScreenTests::shiftClick);
        ModGameTests.add("junction_screen_refuses_far_and_wrong_clicks", AREA, 20, JunctionScreenTests::refused);
        ModGameTests.add("junction_screen_title_says_what_it_is", AREA, 20, JunctionScreenTests::title);
        ModGameTests.add("junction_screen_shows_only_what_is_connected", AREA, 20, JunctionScreenTests::connected);
        ModGameTests.add("junction_screen_shows_what_is_stuck", AREA, 500, JunctionScreenTests::stuck);
        ModGameTests.add("junction_use_with_a_belt_builds", AREA, 20, JunctionScreenTests::use);
        ModGameTests.add("port_screens_open_with_a_belt_in_hand", AREA, 5, JunctionScreenTests::ports);
    }

    /** With a player who stands beside the junction and looks this way. */
    private static CargoJunctionMenu open(GameTestHelper helper, Builder builder, BlockPos at, Direction view) {
        ServerPlayer player = builder.player();
        Vec3 stand = Vec3.atBottomCenterOf(helper.absolutePos(at.above()));
        player.snapTo(stand.x, stand.y, stand.z, view.toYRot(), 30);
        CargoJunctionMenu menu = new CargoJunctionMenu(7, player.getInventory(), helper.absolutePos(at));
        player.containerMenu = menu;
        return menu;
    }

    private static void press(Builder builder, int button) {
        builder.player().connection.handleContainerButtonClick(new ServerboundContainerButtonClickPacket(7, button));
    }

    private static void buttons(GameTestHelper helper) {
        BlockPos beside = AT.east();
        sides(helper, AT, List.of(SOUTH), List.of(NORTH, WEST));
        helper.setBlock(beside, ModBlocks.CARGO_JUNCTION.get());
        build(helper, builder -> {
            CargoJunctionMenu menu = open(helper, builder, AT, NORTH);
            helper.assertValueEqual(menu.number(NORTH), 0, "no number with Balance");
            assertSigns(helper, Sign.EQUAL, null, Sign.EQUAL, Sign.EQUAL);
            press(builder, CargoJunctionMenu.ruleButton(JunctionRule.PRIORITY));
            assertSides(helper, AT, Side.OUT, Side.NONE, Side.IN, Side.OUT_SECOND);
            helper.assertFalse(menu.canGoFirst(NORTH) || menu.canGoFirst(SOUTH) || menu.canGoFirst(EAST), "the first, the only and a free side are no buttons");
            helper.assertTrue(menu.canGoFirst(WEST), "the second is one");
            press(builder, CargoJunctionMenu.firstButton(WEST));
            assertSides(helper, AT, Side.OUT_SECOND, Side.NONE, Side.IN, Side.OUT);
            assertSigns(helper, Sign.TWO, null, Sign.ONE, Sign.ONE);
            helper.assertTrue(menu.joins(EAST) && !menu.joins(WEST), "a join only where a junction is");
            for (Side side : new Side[] {Side.OUT_SECOND, Side.IN, Side.NONE}) {
                press(builder, CargoJunctionMenu.joinButton(EAST, menu.nextJoin(EAST), false));
                helper.assertBlockProperty(AT, CargoJunctionBlock.SIDES.get(EAST), side);
            }
            helper.assertBlockProperty(beside, CargoJunctionBlock.SIDES.get(WEST), Side.NONE);
            press(builder, CargoJunctionMenu.ruleButton(JunctionRule.CROSSING));
            helper.assertBlockProperty(AT, CargoJunctionBlock.RULE, Rule.CROSSING);
            assertSigns(helper, Sign.CROSS, null, Sign.CROSS, Sign.CROSS);
            helper.assertTrue(menu.joins(EAST), "a crossing beside another rule still has a join");
            store(helper).setRule(helper.absolutePos(beside), JunctionRule.CROSSING);
            helper.assertFalse(menu.joins(EAST), "two crossings have none");
        });
        helper.succeed();
    }

    /** North, east, south, west. */
    private static void assertSigns(GameTestHelper helper, Sign... signs) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            helper.assertTrue(CargoJunctionBlock.sign(helper.getBlockState(AT), side) == signs[(side.get2DDataValue() + 2) % 4], "the sign " + side);
        }
    }

    private static void row(GameTestHelper helper) {
        for (int step = 0; step < 4; step++) {
            helper.setBlock(AT.east(step), ModBlocks.CARGO_JUNCTION.get());
        }
        build(helper, builder -> {
            open(helper, builder, AT.east(), NORTH);
            press(builder, CargoJunctionMenu.joinButton(EAST, JunctionLinks.OUT, false));
            assertSides(helper, AT.east(2), Side.NONE, Side.NONE, Side.NONE, Side.IN);
            assertSides(helper, AT, Side.NONE, Side.NONE, Side.NONE, Side.NONE);
            press(builder, CargoJunctionMenu.joinButton(EAST, JunctionLinks.IN, true));
            assertSides(helper, AT, Side.NONE, Side.IN, Side.NONE, Side.NONE);
            assertSides(helper, AT.east(), Side.NONE, Side.IN, Side.NONE, Side.OUT);
            assertSides(helper, AT.east(2), Side.NONE, Side.IN, Side.NONE, Side.OUT);
            assertSides(helper, AT.east(3), Side.NONE, Side.NONE, Side.NONE, Side.OUT);
        });
        helper.succeed();
    }

    private static List<Integer> filters(Direction... sides) {
        return List.of(sides).stream().map(Direction::get2DDataValue).toList();
    }

    private static void hiddenFilters(GameTestHelper helper) {
        sides(helper, AT, List.of(SOUTH, WEST), List.of(NORTH));
        CargoJunctionMenu[] open = new CargoJunctionMenu[1];
        build(helper, builder -> {
            CargoJunctionMenu menu = open(helper, builder, AT, NORTH);
            helper.assertValueEqual(menu.filling(), filters(NORTH), "only the output");
            for (Direction side : List.of(EAST, SOUTH, WEST)) {
                FilterSlotPayload.run(builder.player(), menu, side.get2DDataValue(), 0, ItemKey.of(Items.IRON_INGOT));
            }
            FilterSlotPayload.run(builder.player(), menu, NORTH.get2DDataValue(), 0, ItemKey.of(Items.IRON_INGOT));
            FilterSlotPayload.run(builder.player(), menu, NORTH.get2DDataValue(), 0, ItemKey.of(Items.AIR));
            helper.assertTrue(store(helper).graph().filters(helper.absolutePos(AT).asLong()).isEmpty(), "no filter once its last slot is empty, and none at the other sides");
            FilterSlotPayload.run(builder.player(), menu, NORTH.get2DDataValue(), 0, ItemKey.of(Items.IRON_INGOT));
            open[0] = menu;
            line(helper, AT.east(2), WEST, 2);
            helper.assertValueEqual(menu.filling(), List.of(), "none with three inputs");
            helper.setBlock(AT.east(), Blocks.AIR);
            store(helper).setRule(helper.absolutePos(AT), JunctionRule.CROSSING);
            helper.assertValueEqual(menu.filling(), List.of(), "none in a crossing");
        });
        helper.runAfterDelay(2, () -> {
            store(helper).setRule(helper.absolutePos(AT), JunctionRule.PRIORITY);
            helper.assertValueEqual(open[0].filling(), filters(NORTH), "back again");
            open[0].broadcastChanges();
            helper.assertTrue(open[0].shown(NORTH.get2DDataValue()).isNone(), "but empty, also in a screen that stayed open");
            helper.succeed();
        });
    }

    /** By how the player looks: left, right, top, bottom. */
    private static void shiftClick(GameTestHelper helper) {
        BlockPos other = AT.above(3);
        // in from the west, straight on to the east and to the south
        sides(helper, AT, List.of(WEST), List.of(EAST, SOUTH));
        sides(helper, other, List.of(), List.of(NORTH, EAST, SOUTH, WEST));
        build(helper, builder -> {
            helper.assertValueEqual(open(helper, builder, other, NORTH).filling(), filters(WEST, EAST, NORTH, SOUTH), "looking north");
            helper.assertValueEqual(open(helper, builder, other, WEST).filling(), filters(SOUTH, NORTH, WEST, EAST), "looking west");
            CargoJunctionMenu menu = open(helper, builder, AT, NORTH);
            helper.assertValueEqual(menu.filling(), filters(SOUTH, EAST), "to the side, straight on");
            Item[] items = {Items.STONE, Items.DIRT, Items.SAND, Items.CLAY, Items.COAL};
            for (Item item : items) {
                FilterSlotPayload.run(builder.player(), menu, menu.fillsNext(ItemKey.of(item)), -1, ItemKey.of(item));
            }
            helper.assertValueEqual(menu.stored(helper.getLevel(), SOUTH.get2DDataValue()), ItemFilter.of(Items.STONE, Items.DIRT, Items.SAND, Items.CLAY), "the first one is full");
            helper.assertValueEqual(menu.stored(helper.getLevel(), EAST.get2DDataValue()), ItemFilter.of(Items.COAL), "then the other");
            helper.assertValueEqual(menu.fillsNext(ItemKey.of(Items.DIRT)), -1, "an item that is already in one");
        });
        helper.succeed();
    }

    private static void refused(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(AT);
        helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
        helper.setBlock(AT.east(), ModBlocks.CARGO_JUNCTION.get());
        build(helper, builder -> {
            CargoJunctionMenu menu = open(helper, builder, AT, NORTH);
            for (int bad : new int[] {-1, 3, 0xF, 0x14, 0x1F, 0x2C, 0x3F, 0x40, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
                helper.assertFalse(menu.clickMenuButton(builder.player(), bad), "turned down: " + bad);
            }
            helper.assertFalse(menu.clickMenuButton(builder.player(), CargoJunctionMenu.firstButton(NORTH)), "a free side does not go first");
            helper.assertFalse(menu.clickMenuButton(builder.player(), CargoJunctionMenu.joinButton(WEST, JunctionLinks.OUT, true)), "no junction there");
            builder.player().snapTo(pos.getX() + 20, pos.getY(), pos.getZ());
            press(builder, CargoJunctionMenu.ruleButton(JunctionRule.PRIORITY));
            helper.assertBlockProperty(AT, CargoJunctionBlock.RULE, Rule.BALANCE);
            open(helper, builder, AT, NORTH);
            press(builder, CargoJunctionMenu.ruleButton(JunctionRule.PRIORITY));
            helper.assertBlockProperty(AT, CargoJunctionBlock.RULE, Rule.PRIORITY);
            helper.setBlock(AT, Blocks.STONE);
            helper.assertFalse(menu.stillValid(builder.player()), "the screen closes with the block");
            press(builder, CargoJunctionMenu.ruleButton(JunctionRule.BALANCE));
        });
        helper.succeed();
    }

    private static void title(GameTestHelper helper, CargoJunctionMenu menu, String name) {
        helper.assertValueEqual(menu.title(), Component.translatable(FilterKeys.key("junction." + name)), "the title");
    }

    private static void title(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(AT);
        build(helper, builder -> {
            sides(helper, AT, List.of(SOUTH), List.of(NORTH));
            CargoJunctionMenu menu = open(helper, builder, AT, NORTH);
            title(helper, menu, "none");
            line(helper, AT.east(), EAST, 2);
            title(helper, menu, "splitter");
            FilterSlotPayload.run(builder.player(), menu, WEST.get2DDataValue(), 0, ItemKey.of(Items.IRON_INGOT));
            title(helper, menu, "splitter");
            FilterSlotPayload.run(builder.player(), menu, EAST.get2DDataValue(), 0, ItemKey.of(Items.IRON_INGOT));
            title(helper, menu, "filter_splitter");
            store(helper).setRule(pos, JunctionRule.PRIORITY);
            title(helper, menu, "overflow_splitter");
            line(helper, AT.west(2), EAST, 2);
            title(helper, menu, "priority_balancer");
            store(helper).setRule(pos, JunctionRule.BALANCE);
            title(helper, menu, "balancer");
            line(helper, AT.east(2), WEST, 2);
            title(helper, menu, "merger");
            store(helper).setRule(pos, JunctionRule.PRIORITY);
            title(helper, menu, "priority_merger");
            store(helper).setRule(pos, JunctionRule.CROSSING);
            title(helper, menu, "crossing");
        });
        helper.succeed();
    }

    private static void connected(GameTestHelper helper) {
        // in from the south up a ramp, out to the east around a curve
        helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
        helper.setBlock(AT.south().below(), belt(NORTH, BeltShape.RAMP_UP));
        line(helper, AT.south(3).below(), NORTH, 2);
        helper.setBlock(AT.east(), belt(SOUTH, BeltShape.CURVE_RIGHT));
        line(helper, AT.east().south(), SOUTH, 3);
        // not connected: a block with a belt behind it, and a belt that passes by
        helper.setBlock(AT.north(), Blocks.STONE);
        line(helper, AT.north(3), SOUTH, 2);
        line(helper, AT.west().south(), NORTH, 3);
        build(helper, builder -> {
            CargoJunctionMenu menu = open(helper, builder, AT, NORTH);
            assertConnected(helper, menu, SOUTH, AT.south().below());
            assertConnected(helper, menu, EAST, AT.east());
            assertConnected(helper, menu, NORTH, null);
            assertConnected(helper, menu, WEST, null);
            helper.setBlock(AT.north(), ModBlocks.CARGO_JUNCTION.get());
            press(builder, CargoJunctionMenu.joinButton(NORTH, JunctionLinks.FREE, false));
            helper.assertValueEqual(menu.way(NORTH), JunctionLinks.FREE, "the junction in the north is set apart");
            assertConnected(helper, menu, NORTH, AT.north());
        });
        helper.succeed();
    }

    private static void assertConnected(GameTestHelper helper, CargoJunctionMenu menu, Direction side, @Nullable BlockPos expected) {
        BlockPos shown = menu.connected(side);
        helper.assertTrue(Objects.equals(shown, expected == null ? null : helper.absolutePos(expected)), "what the picture shows to the " + side + ": " + shown);
    }

    /** Only after two seconds without a package leaving, per lane, and while the screen stays open. */
    private static void stuck(GameTestHelper helper) {
        sides(helper, AT, List.of(WEST, NORTH), List.of(EAST, SOUTH));
        store(helper).setRule(helper.absolutePos(AT), JunctionRule.CROSSING);
        Cargo cargo = new Cargo(helper).feed(AT.west(2), Items.IRON_INGOT).feed(AT.north(2), Items.COPPER_INGOT).end(AT.east(2), "east").end(AT.south(2), "south");
        CargoJunctionMenu[] menu = new CargoJunctionMenu[1];
        helper.runAfterDelay(100, () -> build(helper, builder -> {
            menu[0] = open(helper, builder, AT, NORTH);
            assertStuck(helper, menu[0], Items.AIR, Items.AIR);
            cargo.closed.add("south");
        }));
        helper.runAfterDelay(250, () -> {
            assertStuck(helper, menu[0], Items.AIR, Items.COPPER_INGOT);
            cargo.closed.add("east");
        });
        helper.runAfterDelay(400, () -> {
            assertStuck(helper, menu[0], Items.IRON_INGOT, Items.COPPER_INGOT);
            // a package that was refused waits at the end of its belt, so the lines get longer
            line(helper, AT.east(3), EAST, 2);
            line(helper, AT.south(3), SOUTH, 2);
        });
        helper.runAfterDelay(430, () -> {
            assertStuck(helper, menu[0], Items.AIR, Items.AIR);
            helper.succeed();
        });
    }

    private static void assertStuck(GameTestHelper helper, CargoJunctionMenu menu, Item westToEast, Item northToSouth) {
        menu.broadcastChanges();
        ItemPalette items = BeltManager.get(helper.getLevel()).items();
        helper.assertValueEqual(items.key(menu.stuckWith(0)), ItemKey.of(westToEast), "from west to east");
        helper.assertValueEqual(items.key(menu.stuckWith(1)), ItemKey.of(northToSouth), "from north to south");
    }

    private static void use(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(AT);
        helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
        build(helper, builder -> {
            ServerPlayer player = builder.player();
            Vec3 stand = Vec3.atBottomCenterOf(pos.east(2));
            player.snapTo(stand.x, stand.y, stand.z, WEST.toYRot(), 30);
            builder.click(ModItems.CARGO_JUNCTION.get(), AT, EAST);
            helper.assertBlockPresent(ModBlocks.CARGO_JUNCTION.get(), AT.east());
            builder.click(ModItems.CARGO_LIFT.get(), AT, UP);
            helper.assertBlockPresent(ModBlocks.CARGO_LIFT.get(), AT.above());
            builder.click(ModItems.SIMPLE_BELT.get(), AT, NORTH);
            builder.click(ModItems.SIMPLE_BELT.get(), AT.north(3).below(), UP);
            helper.assertTrue(player.containerMenu == player.inventoryMenu, "no screen opened");
            // a test player has no client that could open a screen
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), WEST, pos, false);
            for (Item item : List.of(Items.STONE, ModItems.CARGO_JUNCTION.get(), ModItems.CARGO_LIFT.get(), ModItems.CARGO_PORT.get(), ModItems.SIMPLE_BELT.get())) {
                assertOpens(helper, player, new ItemStack(item), hit);
            }
        });
        helper.succeed();
    }

    /** Without sneaking the click goes to the block, whatever is in the hand. */
    private static void assertOpens(GameTestHelper helper, ServerPlayer player, ItemStack held, BlockHitResult hit) {
        BlockState state = helper.getLevel().getBlockState(hit.getBlockPos());
        helper.assertFalse(ConveyorInteraction.skipsBlockUse(held), held + " leaves the click to the block");
        helper.assertValueEqual(state.useItemOn(held, helper.getLevel(), player, InteractionHand.MAIN_HAND, hit), InteractionResult.TRY_WITH_EMPTY_HAND,
                held + " opens the screen");
    }

    /** A port alone and one on a belt open with a belt in hand, the belt beside the port lets one be laid. The end of a route is no click for a screen. */
    private static void ports(GameTestHelper helper) {
        BlockPos chest = AT;
        helper.setBlock(chest, Blocks.CHEST);
        helper.setBlock(chest.east(), ModBlocks.CARGO_PORT.get().defaultBlockState().setValue(CargoPortBlock.FACING, EAST));
        helper.setBlock(chest.west(), ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, EAST).setValue(BeltBlock.PORT, CargoPortSide.towards(EAST)));
        build(helper, builder -> {
            BlockPos alone = helper.absolutePos(chest.east());
            BlockPos onBelt = helper.absolutePos(chest.west());
            BlockHitResult port = new BlockHitResult(Vec3.atCenterOf(onBelt).add(0.45, 0, 0), UP, onBelt, false);
            BlockHitResult belt = new BlockHitResult(Vec3.atCenterOf(onBelt).add(-0.3, 0, 0), UP, onBelt, false);
            ItemStack held = new ItemStack(ModItems.SIMPLE_BELT.get());
            assertOpens(helper, builder.player(), held, new BlockHitResult(Vec3.atCenterOf(alone), UP, alone, false));
            assertOpens(helper, builder.player(), held, port);
            helper.assertValueEqual(helper.getLevel().getBlockState(onBelt).useItemOn(held, helper.getLevel(), builder.player(), InteractionHand.MAIN_HAND, belt),
                    InteractionResult.PASS, "the belt beside the port is for laying");
            builder.click(ModItems.SIMPLE_BELT.get(), chest.east(), EAST);
            ItemStack started = builder.player().getMainHandItem();
            helper.assertTrue(started.has(ModDataComponents.BELT_START.get()), "sneaking starts a route at the port");
            helper.assertTrue(ConveyorInteraction.skipsBlockUse(started), "the next click ends it");
            builder.player().setShiftKeyDown(true);
            builder.click(ModItems.SIMPLE_BELT.get(), chest.east(), EAST);
            builder.player().setShiftKeyDown(false);
            helper.assertFalse(builder.player().getMainHandItem().has(ModDataComponents.BELT_START.get()), "sneaking again cancels it");
        });
        helper.succeed();
    }
}
