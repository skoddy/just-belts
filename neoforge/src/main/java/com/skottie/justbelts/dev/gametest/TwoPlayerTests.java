package com.skottie.justbelts.dev.gametest;

import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.port.AmountStep;
import com.skottie.justbelts.port.CargoPortMenu;
import com.skottie.justbelts.port.OrderSlotPayload;
import com.skottie.justbelts.warehouse.WarehouseMenu;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.HashedStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import static com.skottie.justbelts.dev.gametest.CargoJunctionTests.*;
import static com.skottie.justbelts.dev.gametest.OnDemandTests.*;
import static com.skottie.justbelts.dev.gametest.WarehouseTests.content;
import static com.skottie.justbelts.dev.gametest.WarehouseTests.inside;
import static com.skottie.justbelts.dev.gametest.WarehouseTests.put;
import static com.skottie.justbelts.dev.gametest.WarehouseTests.warehouse;
import static net.minecraft.core.Direction.WEST;

/** Two players at the same warehouse or port at once: nothing is lost or doubled, and both see the same. */
final class TwoPlayerTests {
    private static final Item ITEM = Items.AMETHYST_SHARD;
    private static final int WINDOW = 7;

    private TwoPlayerTests() {
    }

    static void register() {
        ModGameTests.add("two_players_empty_one_warehouse", AREA, 40, TwoPlayerTests::emptyIt);
        ModGameTests.add("two_players_take_the_last_stack_once", AREA, 40, TwoPlayerTests::lastStack);
        ModGameTests.add("two_players_one_breaks_the_open_warehouse", AREA, 40, TwoPlayerTests::brokenWhileOpen);
        ModGameTests.add("two_players_break_one_warehouse_at_once", AREA, 40, TwoPlayerTests::brokenTwice);
        ModGameTests.add("two_players_one_breaks_the_block_next_to_it", AREA, 40, TwoPlayerTests::neighbourBroken);
        ModGameTests.add("two_players_one_leaves_with_a_stack_in_the_hand", AREA, 40, TwoPlayerTests::leaves);
        ModGameTests.add("two_players_set_one_port", AREA, 40, TwoPlayerTests::onePort);
        ModGameTests.add("two_players_change_orders_and_empty_the_warehouse", AREA, 500, TwoPlayerTests::whileOrdering);
        ModGameTests.add("two_players_turn_the_wheel_at_one_port", AREA, 40, TwoPlayerTests::wheel);
    }

    /** A player whose clicks arrive as packets, like those of a client. */
    private record Guest(GameTestHelper helper, ServerPlayer player) {
        @SuppressWarnings("removal")
        static Guest join(GameTestHelper helper, BlockPos at) {
            ServerPlayer player = helper.makeMockServerPlayerInLevel();
            player.setGameMode(GameType.SURVIVAL);
            player.setPos(Vec3.atCenterOf(helper.absolutePos(at)));
            return new Guest(helper, player);
        }

        // set directly, because a test player has no client that could open a screen
        WarehouseMenu openWarehouse(BlockPos at) {
            WarehouseMenu menu = new WarehouseMenu(WINDOW, player.getInventory(), helper.absolutePos(at));
            player.containerMenu = menu;
            return menu;
        }

        CargoPortMenu openPort(BlockPos at) {
            CargoPortMenu menu = new CargoPortMenu(WINDOW, player.getInventory(), helper.absolutePos(at));
            player.containerMenu = menu;
            return menu;
        }

        void click(int slot, ContainerInput input) {
            player.connection.handleContainerClick(new ServerboundContainerClickPacket(WINDOW, player.containerMenu.getStateId(), (short) slot, (byte) 0, input,
                    new Int2ObjectOpenHashMap<>(), HashedStack.EMPTY));
        }

        void press(int button) {
            player.connection.handleContainerButtonClick(new ServerboundContainerButtonClickPacket(WINDOW, button));
        }

        void order(int slot, Item item) {
            OrderSlotPayload.handle(new OrderSlotPayload(WINDOW, slot, new ItemStack(item)), player);
        }

        void destroy(BlockPos at) {
            player.gameMode.destroyBlock(helper.absolutePos(at));
        }

        ItemStack hand() {
            return player.containerMenu.getCarried();
        }

        boolean closed() {
            return player.containerMenu == player.inventoryMenu;
        }

        long has(Item item) {
            return Stream.concat(IntStream.range(0, player.getInventory().getContainerSize()).mapToObj(player.getInventory()::getItem), Stream.of(hand()))
                    .mapToLong(stack -> count(stack, item)).sum();
        }

        void leave() {
            player.connection.onDisconnect(new DisconnectionDetails(Component.literal("test")));
        }
    }

    /** Also what a warehouse holds as an item. */
    private static long count(ItemStack stack, Item item) {
        return (stack.is(item) ? stack.getCount() : 0) + inside(stack).getOrDefault(item, 0L);
    }

    private static long lying(GameTestHelper helper, Item item) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(2)).stream().mapToLong(entity -> count(entity.getItem(), item)).sum();
    }

    private static void assertAll(GameTestHelper helper, long expected, BlockPos warehouse, Guest... guests) {
        long stored = content(helper, warehouse).getOrDefault(ITEM, 0L);
        long found = stored + lying(helper, ITEM) + Stream.of(guests).mapToLong(guest -> guest.has(ITEM)).sum();
        helper.assertValueEqual(found, expected, "items in the warehouse, on the ground and with the players");
    }

    private static void emptyIt(GameTestHelper helper) {
        warehouse(helper, AT);
        put(helper, AT, ITEM, 1000);
        Guest one = Guest.join(helper, AT.north());
        Guest two = Guest.join(helper, AT.south());
        WarehouseMenu first = one.openWarehouse(AT);
        WarehouseMenu second = two.openWarehouse(AT);
        // 16 stacks are in there, the rest are clicks on an empty warehouse
        for (int round = 0; round < 10; round++) {
            one.click(0, ContainerInput.QUICK_MOVE);
            two.click(0, ContainerInput.PICKUP);
            two.click(WarehouseMenu.SHOWN + round, ContainerInput.PICKUP);
            helper.assertTrue(two.hand().isEmpty(), "the hand is free again");
            assertAll(helper, 1000, AT, one, two);
            first.broadcastChanges();
            second.broadcastChanges();
            long left = content(helper, AT).getOrDefault(ITEM, 0L);
            helper.assertValueEqual(first.count(0), left, "what the first player sees");
            helper.assertValueEqual(second.count(0), left, "what the second player sees");
        }
        helper.assertValueEqual(one.has(ITEM) + two.has(ITEM), 1000L, "all of it is with the players");
        one.leave();
        two.leave();
        helper.succeed();
    }

    /** The second click comes from a window that still shows the stack. */
    private static void lastStack(GameTestHelper helper) {
        warehouse(helper, AT);
        put(helper, AT, ITEM, 64);
        Guest one = Guest.join(helper, AT.north());
        Guest two = Guest.join(helper, AT.south());
        one.openWarehouse(AT);
        WarehouseMenu second = two.openWarehouse(AT);
        one.click(0, ContainerInput.PICKUP);
        helper.assertValueEqual(second.count(0), 64L, "the second player still sees it");
        two.click(0, ContainerInput.PICKUP);
        two.click(0, ContainerInput.QUICK_MOVE);
        helper.assertValueEqual(one.has(ITEM), 64L, "with the first player");
        helper.assertValueEqual(two.has(ITEM), 0L, "with the second player");
        helper.assertValueEqual(second.count(0), 0L, "what the second player sees now");
        assertAll(helper, 64, AT, one, two);
        one.leave();
        two.leave();
        helper.succeed();
    }

    private static void brokenWhileOpen(GameTestHelper helper) {
        warehouse(helper, AT);
        put(helper, AT, ITEM, 1000);
        Guest one = Guest.join(helper, AT.north());
        Guest two = Guest.join(helper, AT.south());
        one.openWarehouse(AT);
        helper.runAfterDelay(3, () -> {
            one.click(0, ContainerInput.PICKUP);
            two.destroy(AT);
            // the window closes with the next tick
            one.click(0, ContainerInput.QUICK_MOVE);
            helper.assertValueEqual(one.has(ITEM), 64L, "nothing comes out of a block that is gone");
        });
        helper.runAfterDelay(6, () -> {
            helper.assertBlockPresent(Blocks.AIR, AT);
            helper.assertTrue(one.closed(), "the window is closed");
            helper.assertTrue(one.hand().isEmpty() && one.has(ITEM) >= 64, "the stack in the hand went into the inventory");
            assertAll(helper, 1000, AT, one, two);
            one.leave();
            two.leave();
            helper.succeed();
        });
    }

    private static void brokenTwice(GameTestHelper helper) {
        warehouse(helper, AT);
        put(helper, AT, ITEM, 1000);
        Guest one = Guest.join(helper, AT.north(2));
        Guest two = Guest.join(helper, AT.south(2));
        helper.runAfterDelay(3, () -> {
            one.destroy(AT);
            two.destroy(AT);
        });
        helper.runAfterDelay(6, () -> {
            helper.assertBlockPresent(Blocks.AIR, AT);
            assertAll(helper, 1000, AT, one, two);
            one.leave();
            two.leave();
            helper.succeed();
        });
    }

    /** The window shows only its own block and hears nothing of the other one. */
    private static void neighbourBroken(GameTestHelper helper) {
        BlockPos other = AT.east();
        warehouse(helper, AT);
        warehouse(helper, other);
        put(helper, AT, ITEM, 500);
        put(helper, other, ITEM, 700);
        Guest one = Guest.join(helper, AT.north());
        Guest two = Guest.join(helper, other.south());
        WarehouseMenu menu = one.openWarehouse(AT);
        helper.assertValueEqual(menu.count(0), 500L, "only its own block");
        helper.runAfterDelay(3, () -> {
            two.destroy(other);
            one.click(0, ContainerInput.QUICK_MOVE);
        });
        helper.runAfterDelay(6, () -> {
            helper.assertFalse(one.closed(), "the window stays open");
            helper.assertValueEqual(one.has(ITEM), 64L, "a stack was taken");
            helper.assertValueEqual(menu.count(0), 500L - 64, "what the window shows");
            assertAll(helper, 1200, AT, one, two);
            one.leave();
            two.leave();
            helper.succeed();
        });
    }

    private static void leaves(GameTestHelper helper) {
        warehouse(helper, AT);
        put(helper, AT, ITEM, 200);
        Guest one = Guest.join(helper, AT.north());
        Guest two = Guest.join(helper, AT.south());
        one.openWarehouse(AT);
        WarehouseMenu second = two.openWarehouse(AT);
        one.click(0, ContainerInput.QUICK_MOVE);
        one.click(0, ContainerInput.PICKUP);
        one.leave();
        helper.assertFalse(helper.getLevel().getServer().getPlayerList().getPlayers().contains(one.player()), "the first player is gone");
        assertAll(helper, 200, AT, one, two);
        one.click(0, ContainerInput.QUICK_MOVE);
        helper.assertValueEqual(content(helper, AT).get(ITEM), 72L, "a late click takes nothing");
        two.click(0, ContainerInput.QUICK_MOVE);
        helper.assertValueEqual(two.has(ITEM), 64L, "the second player goes on");
        helper.assertValueEqual(second.count(0), 8L, "what is left");
        assertAll(helper, 200, AT, one, two);
        two.leave();
        helper.succeed();
    }

    /** All clicks of a step come before the other window is brought up to date. */
    private static void onePort(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.CHEST);
        toMachine(helper);
        Guest one = Guest.join(helper, PORT.north());
        Guest two = Guest.join(helper, PORT.south());
        List<CargoPortMenu> menus = List.of(one.openPort(PORT), two.openPort(PORT));
        one.press(CargoPortMenu.ON);
        two.press(CargoPortMenu.ON);
        one.order(-1, Items.COAL);
        two.order(-1, Items.COAL);
        two.order(-1, Items.IRON_INGOT);
        for (CargoPortMenu menu : menus) {
            menu.broadcastChanges();
            helper.assertTrue(menu.onDemand(), "it is on");
            helper.assertTrue(menu.order(0).is(Items.COAL) && menu.order(1).is(Items.IRON_INGOT) && menu.order(2).isEmpty() && menu.order(3).isEmpty(), "each item has one slot");
        }
        one.press(CargoPortMenu.orderStepButton(0, AmountStep.MORE));
        two.press(CargoPortMenu.orderStepButton(0, AmountStep.MORE));
        two.press(CargoPortMenu.orderStepButton(0, AmountStep.STACK_MORE));
        two.press(CargoPortMenu.orderStepButton(0, AmountStep.MORE));
        for (CargoPortMenu menu : menus) {
            menu.broadcastChanges();
            helper.assertValueEqual(menu.orderAmount(0), 129, "a stack, two steps, the next stack and another step");
        }
        one.press(CargoPortMenu.orderAmountButton(0, 32));
        two.press(CargoPortMenu.orderAmountButton(0, 128));
        for (CargoPortMenu menu : menus) {
            menu.broadcastChanges();
            helper.assertValueEqual(menu.orderAmount(0), 128, "the last amount counts");
        }
        one.order(0, Items.AIR);
        two.press(CargoPortMenu.orderAmountButton(0, 16));
        one.press(CargoPortMenu.OFF);
        for (CargoPortMenu menu : menus) {
            menu.broadcastChanges();
            helper.assertTrue(menu.order(0).isEmpty() && menu.orderAmount(0) == 0, "an emptied slot takes no amount");
            helper.assertTrue(menu.order(1).is(Items.IRON_INGOT), "the other slot stays");
            helper.assertFalse(menu.onDemand(), "it is off");
        }
        one.destroy(PORT);
        two.press(CargoPortMenu.ON);
        two.order(-1, Items.COAL);
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(one.closed() && two.closed(), "both windows close without the port");
            one.leave();
            two.leave();
            helper.succeed();
        });
    }

    /** Every step counts, also from a window that does not show the last one yet. */
    private static void wheel(GameTestHelper helper) {
        helper.setBlock(AT, Blocks.CHEST);
        BlockPos output = AT.west();
        TestStructures.placePort(helper.getLevel(), helper.absolutePos(output), WEST, true);
        Guest one = Guest.join(helper, output.north());
        Guest two = Guest.join(helper, output.south());
        CargoPortMenu first = one.openPort(output);
        CargoPortMenu second = two.openPort(output);
        one.press(CargoPortMenu.takeButton(AmountStep.MORE));
        helper.assertValueEqual(second.take(), 1, "the second player does not see it yet");
        two.press(CargoPortMenu.takeButton(AmountStep.MORE));
        two.press(CargoPortMenu.takeButton(AmountStep.MORE));
        first.broadcastChanges();
        helper.assertValueEqual(first.take(), 4, "one item and three steps up");
        one.leave();
        two.leave();
        helper.succeed();
    }

    /** The port orders, both players change the amount, then they take what is left while packages are on their way. */
    private static void whileOrdering(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.CHEST);
        toMachine(helper);
        put(helper, STORE, ITEM, 300);
        Guest one = Guest.join(helper, AT.north());
        Guest two = Guest.join(helper, AT.south());
        one.openPort(PORT);
        two.openPort(PORT);
        one.press(CargoPortMenu.ON);
        one.order(0, ITEM);
        one.press(CargoPortMenu.orderAmountButton(0, 100));
        helper.runAfterDelay(20, () -> two.press(CargoPortMenu.orderAmountButton(0, 16)));
        helper.runAfterDelay(35, () -> one.press(CargoPortMenu.orderAmountButton(0, 200)));
        helper.runAfterDelay(50, () -> {
            one.openWarehouse(STORE);
            two.openWarehouse(STORE);
            for (int click = 0; click < 5; click++) {
                one.click(0, ContainerInput.QUICK_MOVE);
                two.click(0, ContainerInput.QUICK_MOVE);
            }
            helper.assertTrue(content(helper, STORE).isEmpty(), "the players emptied it");
            helper.assertTrue(one.has(ITEM) > 0 && two.has(ITEM) > 0, "both got some");
        });
        helper.runAfterDelay(400, () -> {
            int arrived = in(helper, MACHINE, ITEM);
            helper.assertTrue(arrived > 0, "some were sent before");
            helper.assertValueEqual(moving(helper, ITEM), 0, "nothing is on its way any more");
            assertAll(helper, 300 - arrived - demand(helper, PORT, ITEM).inside(), STORE, one, two);
            one.leave();
            two.leave();
            helper.succeed();
        });
    }
}
