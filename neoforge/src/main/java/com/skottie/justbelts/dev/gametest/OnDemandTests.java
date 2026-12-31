package com.skottie.justbelts.dev.gametest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.WarehouseStore;
import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.port.CargoPortMenu;
import com.skottie.justbelts.port.OrderSlotPayload;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.linecore.Demand;
import com.skottie.linecore.Supply;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import static com.skottie.justbelts.dev.gametest.CargoJunctionTests.*;
import static com.skottie.justbelts.dev.gametest.WarehouseTests.content;
import static com.skottie.justbelts.dev.gametest.WarehouseTests.put;
import static com.skottie.justbelts.dev.gametest.WarehouseTests.warehouse;
import static net.minecraft.core.Direction.*;

/** Input ports that order from a warehouse. In most of them it stands at {@link #STORE} and its belt leads east to a port. */
final class OnDemandTests {
    static final BlockPos STORE = new BlockPos(1, 2, 4);
    static final BlockPos PORT = new BlockPos(6, 2, 4);
    static final BlockPos MACHINE = PORT.east();

    private OnDemandTests() {
    }

    static void register() {
        ModGameTests.add("on_demand_keeps_the_amount", AREA, 700, OnDemandTests::keepsAmount);
        ModGameTests.add("on_demand_finds_its_port_through_junctions", AREA, 500, OnDemandTests::throughJunctions);
        ModGameTests.add("on_demand_shows_each_state", AREA, 40, OnDemandTests::states);
        ModGameTests.add("on_demand_machine_full_leaves_the_belt_free", AREA, 500, OnDemandTests::machineFull);
        ModGameTests.add("on_demand_slot_changed_with_packages_on_the_way", AREA, 500, OnDemandTests::slotChanged);
        ModGameTests.add("on_demand_broken_drops_what_is_inside", AREA, 300, OnDemandTests::broken);
        ModGameTests.add("on_demand_survives_saving", AREA, 200, OnDemandTests::saved);
        ModGameTests.add("on_demand_without_its_machine_orders_nothing", AREA, 200, OnDemandTests::machineGone);
        ModGameTests.add("on_demand_one_block_of_belt", AREA, 200, OnDemandTests::oneBelt);
        ModGameTests.add("on_demand_shared_slots_leave_room_for_what_is_missing", AREA, 400, OnDemandTests::sharedSlots);
        ModGameTests.add("on_demand_furnace_gets_ore_and_coal", AREA, 600, OnDemandTests::furnace);
        ModGameTests.add("on_demand_never_moves_coal_to_the_top", AREA, 600, OnDemandTests::coalStaysAtTheSide);
        ModGameTests.add("on_demand_side_belongs_to_one_port", AREA, 40, OnDemandTests::sideOfOnePort);
        ModGameTests.add("on_demand_refuses_what_a_client_makes_up", AREA, 20, OnDemandTests::invalid);
        ModGameTests.add("on_demand_needs_a_warehouse_to_be_switched_on", AREA, 40, OnDemandTests::needsWarehouse);
        ModGameTests.add("on_demand_screen_shows_and_sets", AREA, 100, OnDemandTests::screen);
        ModGameTests.add("on_demand_test_structure_smelts", LARGE, 800, OnDemandTests::structure);
        ModGameTests.add("on_demand_without_items_takes_everything", AREA, 300, OnDemandTests::withoutItems);
        ModGameTests.add("on_demand_faster_machine_is_noticed", AREA, 1200, OnDemandTests::fasterMachine);
        ModGameTests.add("on_demand_short_supply_is_shared", AREA, 2000, OnDemandTests::shortSupply);
        ModGameTests.add("on_demand_long_belt_never_runs_dry", LARGE, 4000, OnDemandTests::longBelt);
        ModGameTests.add("on_demand_broken_drops_stacks_of_the_right_size", AREA, 200, OnDemandTests::brokenPearls);
        ModGameTests.add("on_demand_switched_off_still_takes_what_is_on_the_way", AREA, 300, OnDemandTests::switchedOff);
        ModGameTests.add("on_demand_finds_another_side_when_switched_on_again", AREA, 40, OnDemandTests::sideTaken);
        ModGameTests.add("on_demand_two_sides_of_a_chest_add_up", AREA, 300, OnDemandTests::twoSides);
    }

    private static PortStore ports(GameTestHelper helper) {
        return PortStore.in(helper.getLevel());
    }

    /** Belts from the warehouse to a port at the machine, whose block stands already. */
    static void toMachine(GameTestHelper helper) {
        warehouse(helper, STORE);
        line(helper, STORE.east(), EAST, PORT.getX() - STORE.getX() - 1);
        port(helper, PORT, EAST);
    }

    /** An input port on the belt that runs {@code way} into its store. */
    static void port(GameTestHelper helper, BlockPos at, Direction way) {
        TestStructures.placePort(helper.getLevel(), helper.absolutePos(at), way.getOpposite(), false);
    }

    static void order(GameTestHelper helper, BlockPos port, int slot, Item item, int amount) {
        BlockPos at = helper.absolutePos(port);
        ports(helper).setOnDemand(at, true);
        helper.assertTrue(ports(helper).setOrder(at, slot, ItemKey.of(item)), "the slot takes " + item);
        helper.assertTrue(ports(helper).setOrderAmount(at, slot, amount), "the slot takes " + amount);
    }

    static Demand demand(GameTestHelper helper, BlockPos port, Item item) {
        return WarehouseStore.in(helper.getLevel()).supply().demand(helper.absolutePos(port).asLong(), id(helper, item));
    }

    private static Supply.Link link(GameTestHelper helper, Item item) {
        return WarehouseStore.in(helper.getLevel()).supply().link(helper.absolutePos(PORT).asLong(), id(helper, item));
    }

    private static boolean connected(GameTestHelper helper) {
        return WarehouseStore.in(helper.getLevel()).supply().connected(helper.absolutePos(PORT).asLong());
    }

    static int in(GameTestHelper helper, BlockPos container, Item item) {
        return helper.getLevel().getBlockEntity(helper.absolutePos(container)) instanceof Container store ? store.countItem(item) : 0;
    }

    private static void take(GameTestHelper helper, BlockPos container, Item item, int count) {
        Container store = (Container) helper.getLevel().getBlockEntity(helper.absolutePos(container));
        int left = count;
        for (int slot = 0; slot < store.getContainerSize() && left > 0; slot++) {
            if (store.getItem(slot).is(item)) {
                left -= store.removeItem(slot, left).getCount();
            }
        }
        helper.assertValueEqual(left, 0, "missing items");
    }

    /** Ordered packages on belts and in blocks. */
    static int moving(GameTestHelper helper, Item item) {
        BeltManager manager = BeltManager.get(helper.getLevel());
        int[] moving = {0};
        WarehouseStore.in(helper.getLevel()).supply().ways().forEachMoving((cargo, stands) -> {
            if (manager.items().place(cargo) == helper.absolutePos(PORT).asLong() && manager.items().key(cargo).item() == item) {
                moving[0] += Parcel.count(cargo);
            }
        });
        return moving[0];
    }

    private static void keepsAmount(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.CHEST);
        toMachine(helper);
        put(helper, STORE, Items.IRON_INGOT, 500);
        order(helper, PORT, 0, Items.IRON_INGOT, 100);
        int[] left = {0};
        helper.runAfterDelay(250, () -> {
            helper.assertValueEqual(in(helper, MACHINE, Items.IRON_INGOT), 100, "iron in the chest");
            helper.assertValueEqual(content(helper, STORE), Map.of(Items.IRON_INGOT, 400L), "what is left");
            helper.assertValueEqual(moving(helper, Items.IRON_INGOT), 0, "nothing more comes");
            take(helper, MACHINE, Items.IRON_INGOT, 40);
        });
        helper.runAfterDelay(450, () -> {
            helper.assertValueEqual(in(helper, MACHINE, Items.IRON_INGOT), 100, "iron in the chest again");
            // what is on the way or in the port already still goes in
            left[0] = 60 + demand(helper, PORT, Items.IRON_INGOT).inside() + moving(helper, Items.IRON_INGOT);
            ports(helper).setOnDemand(helper.absolutePos(PORT), false);
            take(helper, MACHINE, Items.IRON_INGOT, 40);
        });
        helper.runAfterDelay(600, () -> {
            helper.assertValueEqual(in(helper, MACHINE, Items.IRON_INGOT), left[0], "nothing comes while it is off");
            helper.succeed();
        });
    }

    /** Two ports behind a row of junctions, each gets only its own. */
    private static void throughJunctions(GameTestHelper helper) {
        warehouse(helper, STORE);
        put(helper, STORE, Items.IRON_INGOT, 500);
        put(helper, STORE, Items.COAL, 500);
        line(helper, STORE.east(), EAST, 1);
        BlockPos first = STORE.east(2);
        BlockPos second = first.east(2);
        helper.setBlock(first, ModBlocks.CARGO_JUNCTION.get());
        line(helper, first.east(), EAST, 1);
        helper.setBlock(second, ModBlocks.CARGO_JUNCTION.get());
        BlockPos north = second.north();
        BlockPos south = second.south();
        helper.setBlock(north.north(2), Blocks.CHEST);
        helper.setBlock(south.south(2), Blocks.CHEST);
        line(helper, north, NORTH, 1);
        line(helper, south, SOUTH, 1);
        port(helper, north.north(), NORTH);
        port(helper, south.south(), SOUTH);
        // a dead end that would take everything
        line(helper, first.north(), NORTH, 2);
        order(helper, north.north(), 0, Items.IRON_INGOT, 64);
        order(helper, south.south(), 0, Items.COAL, 32);
        helper.runAfterDelay(400, () -> {
            helper.assertValueEqual(in(helper, north.north(2), Items.IRON_INGOT), 64, "iron in the north");
            helper.assertValueEqual(in(helper, north.north(2), Items.COAL), 0, "coal in the north");
            helper.assertValueEqual(in(helper, south.south(2), Items.COAL), 32, "coal in the south");
            helper.assertValueEqual(content(helper, STORE), Map.of(Items.IRON_INGOT, 436L, Items.COAL, 468L), "what is left");
            helper.succeed();
        });
    }

    private static void states(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.CHEST);
        port(helper, PORT, EAST);
        order(helper, PORT, 0, Items.IRON_INGOT, 64);
        helper.assertValueEqual(link(helper, Items.IRON_INGOT), Supply.Link.NO_WAREHOUSE, "without a warehouse");
        helper.assertFalse(connected(helper), "without a warehouse");
        toMachine(helper);
        helper.runAfterDelay(2, () -> {
            helper.assertValueEqual(link(helper, Items.IRON_INGOT), Supply.Link.NOT_IN_STOCK, "with an empty warehouse");
            put(helper, STORE, Items.IRON_INGOT, 1000);
            helper.assertValueEqual(link(helper, Items.IRON_INGOT), Supply.Link.CONNECTED, "with iron");
            helper.setBlock(STORE.east(2), ModBlocks.CARGO_JUNCTION.get());
        });
        helper.runAfterDelay(4, () -> {
            helper.assertValueEqual(link(helper, Items.IRON_INGOT), Supply.Link.CONNECTED, "through a junction");
            store(helper).setFilter(helper.absolutePos(STORE.east(2)), EAST, ItemFilter.of(Items.COAL));
            helper.assertValueEqual(link(helper, Items.IRON_INGOT), Supply.Link.FILTER, "with a filter for coal");
            helper.assertTrue(connected(helper), "the filter leaves the port connected");
            store(helper).setFilter(helper.absolutePos(STORE.east(2)), EAST, ItemFilter.NONE);
            helper.assertValueEqual(link(helper, Items.IRON_INGOT), Supply.Link.CONNECTED, "without the filter");
            helper.setBlock(STORE.east(3), Blocks.AIR);
            helper.assertValueEqual(link(helper, Items.IRON_INGOT), Supply.Link.NO_WAREHOUSE, "without a belt");
            helper.assertFalse(connected(helper), "without a belt");
            helper.succeed();
        });
    }

    /** What the machine does not take waits in the port. */
    private static void machineFull(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.HOPPER);
        // it would pass its items on
        helper.setBlock(MACHINE.below(), Blocks.REDSTONE_BLOCK);
        Container machine = (Container) helper.getLevel().getBlockEntity(helper.absolutePos(MACHINE));
        for (int slot = 0; slot < machine.getContainerSize(); slot++) {
            machine.setItem(slot, new ItemStack(Items.STICK, 64));
        }
        toMachine(helper);
        put(helper, STORE, Items.IRON_INGOT, 500);
        order(helper, PORT, 0, Items.IRON_INGOT, 128);
        helper.runAfterDelay(300, () -> {
            helper.assertValueEqual(demand(helper, PORT, Items.IRON_INGOT).inside(), 128, "iron in the port");
            helper.assertValueEqual(moving(helper, Items.IRON_INGOT), 0, "nothing on the belt");
            machine.setItem(2, ItemStack.EMPTY);
        });
        helper.runAfterDelay(400, () -> {
            helper.assertValueEqual(machine.getItem(2).getCount(), 64, "iron in the free slot");
            helper.assertValueEqual(demand(helper, PORT, Items.IRON_INGOT).inside(), 64, "the rest still waits");
            helper.succeed();
        });
    }

    private static void slotChanged(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.CHEST);
        toMachine(helper);
        put(helper, STORE, Items.IRON_INGOT, 500);
        put(helper, STORE, Items.COAL, 500);
        order(helper, PORT, 0, Items.IRON_INGOT, 128);
        int[] way = {0};
        helper.runAfterDelay(20, () -> {
            way[0] = moving(helper, Items.IRON_INGOT);
            helper.assertTrue(way[0] > 0 && in(helper, MACHINE, Items.IRON_INGOT) == 0, "iron is on the way");
            order(helper, PORT, 0, Items.COAL, 64);
        });
        helper.runAfterDelay(250, () -> {
            helper.assertValueEqual(moving(helper, Items.IRON_INGOT), 0, "it arrived");
            helper.assertValueEqual(in(helper, MACHINE, Items.IRON_INGOT), 0, "and waits in the port");
            helper.assertValueEqual(in(helper, MACHINE, Items.COAL), 64, "coal in the chest");
            order(helper, PORT, 1, Items.IRON_INGOT, 64);
            helper.assertValueEqual(demand(helper, PORT, Items.IRON_INGOT).inside(), way[0], "it counts again");
        });
        helper.runAfterDelay(400, () -> {
            helper.assertValueEqual(in(helper, MACHINE, Items.IRON_INGOT), 64, "iron in the chest");
            helper.succeed();
        });
    }

    private static void broken(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.FURNACE);
        toMachine(helper);
        put(helper, STORE, Items.IRON_INGOT, 500);
        order(helper, PORT, 0, Items.IRON_INGOT, 100);
        // no fuel
        ports(helper).setOrderSide(helper.absolutePos(PORT), 0, WEST.get3DDataValue());
        helper.runAfterDelay(250, () -> {
            helper.assertValueEqual(demand(helper, PORT, Items.IRON_INGOT).inside(), 100, "iron in the port");
            helper.getLevel().destroyBlock(helper.absolutePos(MACHINE), false);
        });
        helper.runAfterDelay(255, () -> {
            int dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(1)).stream().map(ItemEntity::getItem)
                    .filter(stack -> stack.is(Items.IRON_INGOT)).mapToInt(ItemStack::getCount).sum();
            helper.assertValueEqual(dropped, 100, "iron on the ground");
            helper.assertTrue(demand(helper, PORT, Items.IRON_INGOT) == null, "nothing is ordered any more");
            helper.succeed();
        });
    }

    private static void brokenPearls(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.FURNACE);
        toMachine(helper);
        put(helper, STORE, Items.ENDER_PEARL, 500);
        order(helper, PORT, 0, Items.ENDER_PEARL, 48);
        // no fuel
        ports(helper).setOrderSide(helper.absolutePos(PORT), 0, WEST.get3DDataValue());
        helper.runAfterDelay(150, () -> {
            helper.assertValueEqual(demand(helper, PORT, Items.ENDER_PEARL).inside(), 48, "pearls in the port");
            helper.getLevel().destroyBlock(helper.absolutePos(MACHINE), false);
        });
        helper.runAfterDelay(155, () -> {
            List<ItemStack> dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(1)).stream()
                    .map(ItemEntity::getItem).filter(stack -> stack.is(Items.ENDER_PEARL)).toList();
            helper.assertValueEqual(dropped.stream().mapToInt(ItemStack::getCount).sum(), 48, "pearls on the ground");
            helper.assertTrue(dropped.stream().allMatch(stack -> stack.getCount() <= 16), "whole stacks at most, got " + dropped);
            helper.succeed();
        });
    }

    /** The port has no side of its own, only that of its slot. */
    private static void switchedOff(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.CHEST);
        toMachine(helper);
        put(helper, STORE, Items.IRON_INGOT, 500);
        BlockPos at = helper.absolutePos(PORT);
        order(helper, PORT, 0, Items.IRON_INGOT, 64);
        helper.assertTrue(ports(helper).setAccess(at, PortStore.NO_ACCESS), "no side of its own");
        helper.runAfterDelay(20, () -> {
            helper.assertValueEqual(moving(helper, Items.IRON_INGOT), 64, "iron on the way");
            ports(helper).setOnDemand(at, false);
        });
        helper.runAfterDelay(200, () -> {
            helper.assertValueEqual(in(helper, MACHINE, Items.IRON_INGOT), 64, "iron in the chest");
            helper.succeed();
        });
    }

    private static void sideTaken(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.CHEST);
        toMachine(helper);
        BlockPos other = MACHINE.north();
        line(helper, other.north(), SOUTH, 1);
        port(helper, other, SOUTH);
        order(helper, PORT, 0, Items.RAW_IRON, 16);
        PortStore ports = ports(helper);
        BlockPos at = helper.absolutePos(PORT);
        helper.assertTrue(ports.setOrderSide(at, 0, UP.get3DDataValue()), "the top");
        ports.setOnDemand(at, false);
        helper.assertTrue(ports.setAccess(helper.absolutePos(other), UP.get3DDataValue()), "the other port may have the top meanwhile");
        ports.setOnDemand(at, true);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        int side = new CargoPortMenu(9, player.getInventory(), at).orderSide(0);
        helper.assertTrue(side != UP.get3DDataValue(), "now it needs another side, got " + side);
        helper.succeed();
    }

    private static void twoSides(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.CHEST);
        toMachine(helper);
        put(helper, STORE, Items.IRON_INGOT, 500);
        order(helper, PORT, 0, Items.IRON_INGOT, 64);
        order(helper, PORT, 1, Items.IRON_INGOT, 64);
        helper.assertTrue(ports(helper).setOrderSide(helper.absolutePos(PORT), 1, UP.get3DDataValue()), "the second at the top");
        helper.runAfterDelay(250, () -> {
            helper.assertValueEqual(in(helper, MACHINE, Items.IRON_INGOT), 128, "iron in the chest");
            helper.succeed();
        });
    }

    private static void saved(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.FURNACE);
        toMachine(helper);
        put(helper, STORE, Items.IRON_INGOT, 500);
        order(helper, PORT, 0, Items.RAW_IRON, 200);
        order(helper, PORT, 2, Items.IRON_INGOT, 100);
        BlockPos at = helper.absolutePos(PORT);
        ports(helper).setOrderSide(at, 2, WEST.get3DDataValue());
        ports(helper).setOrdersFirst(at, true);
        helper.runAfterDelay(150, () -> {
            int inside = demand(helper, PORT, Items.IRON_INGOT).inside();
            helper.assertTrue(inside > 0, "iron in the port");
            RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, helper.getLevel().registryAccess());
            CompoundTag saved = (CompoundTag) BeltManager.CODEC.encodeStart(ops, BeltManager.get(helper.getLevel())).getOrThrow();
            // 40 usual packages came in
            CompoundTag stored = saved.getCompoundOrEmpty("stores").getCompoundOrEmpty("ports");
            stored.putIntArray("order_switches", Arrays.stream(stored.getIntArray("order_switches").orElseThrow()).map(switches -> switches | 40 << 2).toArray());
            BeltManager loaded = BeltManager.CODEC.parse(ops, saved).getOrThrow().boundTo(helper.getLevel());
            CompoundTag again = (CompoundTag) BeltManager.CODEC.encodeStart(ops, loaded).getOrThrow();
            helper.assertValueEqual(again.getCompoundOrEmpty("stores").get("ports"), saved.getCompoundOrEmpty("stores").get("ports"), "written back");
            loaded.advance(helper.getLevel());
            helper.assertTrue(PortStore.of(loaded).orders(at), "the switch");
            Demand demand = WarehouseStore.of(loaded).supply().demand(at.asLong(), loaded.items().idOf(ItemKey.of(Items.IRON_INGOT)));
            helper.assertValueEqual(demand.amount(), 100, "the amount");
            helper.assertValueEqual(demand.inside(), inside, "iron in the port");
            helper.succeed();
        });
    }

    /** With its machine the port goes, with a belt in between it only stops. */
    private static void machineGone(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.CHEST);
        toMachine(helper);
        put(helper, STORE, Items.IRON_INGOT, 500);
        order(helper, PORT, 0, Items.IRON_INGOT, 64);
        // the belt turns away from the machine
        helper.setBlock(PORT, helper.getBlockState(PORT).setValue(BeltBlock.FACING, NORTH));
        helper.runAfterDelay(100, () -> {
            helper.assertValueEqual(content(helper, STORE), Map.of(Items.IRON_INGOT, 500L), "nothing was sent");
            helper.assertTrue(demand(helper, PORT, Items.IRON_INGOT) == null, "nothing is ordered");
            helper.succeed();
        });
    }

    private static void oneBelt(GameTestHelper helper) {
        warehouse(helper, STORE);
        put(helper, STORE, Items.IRON_INGOT, 500);
        helper.setBlock(STORE.east(2), Blocks.CHEST);
        port(helper, STORE.east(), EAST);
        order(helper, STORE.east(), 0, Items.IRON_INGOT, 192);
        helper.runAfterDelay(150, () -> {
            helper.assertValueEqual(in(helper, STORE.east(2), Items.IRON_INGOT), 192, "iron in the chest");
            helper.succeed();
        });
    }

    /** Five slots for everything, four items that are ordered with more than one slot each. */
    private static void sharedSlots(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.HOPPER);
        helper.setBlock(MACHINE.below(), Blocks.REDSTONE_BLOCK);
        toMachine(helper);
        List<Item> items = List.of(Items.IRON_INGOT, Items.COAL, Items.COPPER_INGOT, Items.GOLD_INGOT);
        for (int slot = 0; slot < items.size(); slot++) {
            order(helper, PORT, slot, items.get(slot), 256);
        }
        put(helper, STORE, Items.IRON_INGOT, 1000);
        helper.runAfterDelay(200, () -> {
            helper.assertValueEqual(in(helper, MACHINE, Items.IRON_INGOT), 128, "iron leaves three slots free");
            for (Item item : items.subList(1, items.size())) {
                put(helper, STORE, item, 64);
            }
        });
        helper.runAfterDelay(380, () -> {
            for (Item item : items.subList(1, items.size())) {
                helper.assertValueEqual(in(helper, MACHINE, item), 64, "items of " + item);
            }
            helper.succeed();
        });
    }

    private static void furnace(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.FURNACE);
        toMachine(helper);
        order(helper, PORT, 0, Items.RAW_IRON, 16);
        order(helper, PORT, 1, Items.COAL, 8);
        put(helper, STORE, Items.RAW_IRON, 100);
        put(helper, STORE, Items.COAL, 100);
        Container furnace = (Container) helper.getLevel().getBlockEntity(helper.absolutePos(MACHINE));
        helper.runAfterDelay(550, () -> {
            helper.assertTrue(furnace.getItem(0).is(Items.RAW_IRON) && furnace.getItem(0).getCount() > 8, "ore above, got " + furnace.getItem(0));
            helper.assertTrue(furnace.getItem(1).is(Items.COAL) && furnace.getItem(1).getCount() > 4, "coal at the side, got " + furnace.getItem(1));
            helper.assertTrue(furnace.getItem(2).getCount() >= 1, "it smelts, got " + furnace.getItem(2));
            helper.succeed();
        });
    }

    private static void coalStaysAtTheSide(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.FURNACE);
        toMachine(helper);
        order(helper, PORT, 1, Items.COAL, 128);
        put(helper, STORE, Items.COAL, 500);
        Container furnace = (Container) helper.getLevel().getBlockEntity(helper.absolutePos(MACHINE));
        helper.runAfterDelay(300, () -> {
            helper.assertTrue(furnace.getItem(0).isEmpty(), "nothing above");
            helper.assertValueEqual(furnace.getItem(1).getCount(), 64, "coal at the side");
            helper.assertValueEqual(demand(helper, PORT, Items.COAL).inside(), 64, "the rest waits in the port");
            helper.succeed();
        });
    }

    private static void sideOfOnePort(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.FURNACE);
        toMachine(helper);
        BlockPos other = MACHINE.north();
        line(helper, other.north(), SOUTH, 1);
        port(helper, other, SOUTH);
        order(helper, PORT, 0, Items.RAW_IRON, 16);
        PortStore ports = ports(helper);
        BlockPos second = helper.absolutePos(other);
        helper.assertFalse(ports.setAccess(second, UP.get3DDataValue()), "the top belongs to the first port");
        order(helper, other, 0, Items.RAW_IRON, 16);
        helper.assertFalse(ports.setOrderSide(second, 0, UP.get3DDataValue()), "also for its orders");
        helper.assertTrue(ports.setOrder(helper.absolutePos(PORT), 0, ItemKey.EMPTY), "the first gives it back");
        helper.assertTrue(ports.setOrderSide(second, 0, UP.get3DDataValue()), "now it is free");
        helper.succeed();
    }

    private static void invalid(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.CHEST);
        toMachine(helper);
        PortStore ports = ports(helper);
        BlockPos at = helper.absolutePos(PORT);
        helper.assertFalse(ports.setOrderAmount(at, 0, 5), "no amount without an item");
        for (int slot : List.of(-1, 4)) {
            helper.assertFalse(ports.setOrder(at, slot, ItemKey.of(Items.IRON_INGOT)), "slot " + slot);
        }
        helper.assertFalse(ports.setOrder(at, 0, ItemKey.of(WarehouseTests.filled(Map.of(Items.COAL, 5L)))), "a warehouse with content");
        helper.assertTrue(ports.setOrder(at, 0, ItemKey.of(Items.ENDER_PEARL)), "pearls");
        List<Integer> refused = new ArrayList<>(List.of(0, -5, 16 * 16 + 1));
        refused.forEach(amount -> helper.assertFalse(ports.setOrderAmount(at, 0, amount), "amount " + amount));
        helper.assertTrue(ports.setOrderAmount(at, 0, 16 * 16), "16 stacks");
        for (int side : List.of(-1, 6)) {
            helper.assertFalse(ports.setOrderSide(at, 0, side), "side " + side);
        }
        helper.assertFalse(ports.setOnDemand(at.above(3), true), "no port there");
        helper.succeed();
    }

    /** It stays on when the warehouse goes, and can be switched off then. */
    private static void needsWarehouse(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.FURNACE);
        line(helper, STORE.east(), EAST, PORT.getX() - STORE.getX() - 1);
        port(helper, PORT, EAST);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        CargoPortMenu menu = new CargoPortMenu(9, player.getInventory(), helper.absolutePos(PORT));
        helper.assertFalse(menu.clickMenuButton(player, CargoPortMenu.ON), "no warehouse, no On Demand");
        helper.assertFalse(menu.onDemand() || menu.switchable(), "still off");
        warehouse(helper, STORE);
        helper.runAfterDelay(3, () -> {
            menu.broadcastChanges();
            helper.assertTrue(menu.switchable(), "with a warehouse, although it is empty");
            helper.assertTrue(menu.clickMenuButton(player, CargoPortMenu.ON) && menu.onDemand(), "it is on");
            helper.setBlock(STORE, Blocks.AIR);
        });
        helper.runAfterDelay(6, () -> {
            menu.broadcastChanges();
            helper.assertTrue(menu.onDemand() && !menu.connected(), "it stays on without the warehouse");
            helper.assertTrue(menu.clickMenuButton(player, CargoPortMenu.OFF) && !menu.onDemand(), "and can be switched off");
            helper.assertFalse(menu.clickMenuButton(player, CargoPortMenu.ON), "but not on again");
            helper.succeed();
        });
    }

    private static void screen(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.FURNACE);
        toMachine(helper);
        put(helper, STORE, Items.COAL, 500);
        build(helper, builder -> {
            ServerPlayer player = builder.player();
            player.setPos(Vec3.atCenterOf(helper.absolutePos(PORT.north())));
            CargoPortMenu menu = new CargoPortMenu(9, player.getInventory(), helper.absolutePos(PORT));
            player.containerMenu = menu;
            helper.assertFalse(menu.onDemand(), "off at first");
            helper.assertTrue(menu.clickMenuButton(player, CargoPortMenu.ON), "it can be switched on");
            helper.assertTrue(menu.onDemand(), "it is on");
            helper.assertTrue(menu.connected(), "with a warehouse, before anything is ordered");
            OrderSlotPayload.handle(new OrderSlotPayload(9, 2, new ItemStack(Items.COAL)), player);
            OrderSlotPayload.handle(new OrderSlotPayload(9, -1, new ItemStack(Items.RAW_IRON)), player);
            // already ordered
            OrderSlotPayload.handle(new OrderSlotPayload(9, -1, new ItemStack(Items.COAL)), player);
            // another window
            OrderSlotPayload.handle(new OrderSlotPayload(8, 3, new ItemStack(Items.STICK)), player);
            menu.broadcastChanges();
            helper.assertTrue(menu.order(2).is(Items.COAL) && menu.order(0).is(Items.RAW_IRON) && menu.order(1).isEmpty() && menu.order(3).isEmpty(), "what the slots show");
            helper.assertValueEqual(menu.orderAmount(2), 64, "a stack at first");
            helper.assertValueEqual(menu.orderSide(2), WEST.get3DDataValue(), "coal at the port's side");
            helper.assertValueEqual(menu.orderSide(0), UP.get3DDataValue(), "ore above");
            helper.assertValueEqual(menu.orderLink(2), Supply.Link.CONNECTED, "coal");
            helper.assertValueEqual(menu.orderLink(0), Supply.Link.NOT_IN_STOCK, "ore");
            helper.assertTrue(menu.connected(), "the port has a warehouse");
            helper.assertTrue(menu.clickMenuButton(player, CargoPortMenu.orderAmountButton(2, 1024)), "16 stacks");
            helper.assertFalse(menu.clickMenuButton(player, CargoPortMenu.orderAmountButton(2, 1025)), "more than that");
            helper.assertFalse(menu.clickMenuButton(player, CargoPortMenu.orderAmountButton(1, 5)), "an empty slot");
            helper.assertFalse(menu.clickMenuButton(player, CargoPortMenu.orderAmountButton(100, 5)), "no such slot");
            helper.assertTrue(menu.clickMenuButton(player, CargoPortMenu.orderSideButton(2, EAST.get3DDataValue())), "another side");
            helper.assertValueEqual(menu.orderAmount(2), 1024, "the amount");
            helper.assertValueEqual(menu.orderSide(2), EAST.get3DDataValue(), "the side");
            int order = IntStream.range(0, menu.slots.size()).filter(slot -> menu.orderAt(menu.slots.get(slot)) == 2).findFirst().orElseThrow();
            for (ContainerInput input : ContainerInput.values()) {
                menu.clicked(order, 0, input, player);
            }
            helper.assertTrue(menu.getCarried().isEmpty() && menu.order(2).is(Items.COAL), "nothing comes out of an order slot");
            OrderSlotPayload.handle(new OrderSlotPayload(9, 2, ItemStack.EMPTY), player);
            menu.broadcastChanges();
            helper.assertTrue(menu.order(2).isEmpty(), "cleared");
        });
        helper.succeed();
    }

    private static void structure(GameTestHelper helper) {
        BlockPos origin = new BlockPos(2, 1, 2);
        TestStructures.ALL.get("on_demand").place(helper.getLevel(), helper.absolutePos(origin));
        BlockPos furnace = origin.offset(TestStructures.ORDER_FURNACE);
        helper.succeedWhen(() -> helper.assertTrue(in(helper, furnace, Items.IRON_INGOT) > 0 && in(helper, furnace, Items.RAW_IRON) > 8, "it smelts"));
    }

    /** The switch alone changes nothing. */
    private static void withoutItems(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.CHEST);
        line(helper, STORE.east(), EAST, PORT.getX() - STORE.getX() - 1);
        port(helper, PORT, EAST);
        ports(helper).setOnDemand(helper.absolutePos(PORT), true);
        new Cargo(helper).limit(10).feed(STORE.east(), Items.IRON_INGOT);
        helper.runAfterDelay(250, () -> {
            helper.assertValueEqual(in(helper, MACHINE, Items.IRON_INGOT), 10, "iron in the chest");
            helper.succeed();
        });
    }

    /** Takes up to {@code count} items out of a chest and returns how many there were. */
    static int use(GameTestHelper helper, BlockPos chest, Item item, int count) {
        int there = Math.min(count, in(helper, chest, item));
        take(helper, chest, item, there);
        return there;
    }

    /** A machine becomes eight times as fast. It waits for one trip at most and never again. */
    private static void fasterMachine(GameTestHelper helper) {
        helper.setBlock(MACHINE, Blocks.CHEST);
        toMachine(helper);
        put(helper, STORE, Items.IRON_INGOT, 5_000);
        order(helper, PORT, 0, Items.IRON_INGOT, 64);
        int[] lacking = {0, 0};
        helper.onEachTick(() -> {
            long tick = helper.getTick();
            if (tick < 200 || tick % 8 != 0) {
                return;
            }
            int wanted = tick < 500 ? 1 : 8;
            int got = use(helper, MACHINE, Items.IRON_INGOT, wanted);
            lacking[tick < 500 || tick >= 700 ? 0 : 1] += wanted - got;
        });
        helper.runAfterDelay(1100, () -> {
            int trip = demand(helper, PORT, Items.IRON_INGOT).travel();
            helper.assertTrue(trip > 0 && lacking[1] <= trip, "short for a trip of " + trip + " ticks at most, lacked " + lacking[1]);
            helper.assertValueEqual(lacking[0], 0, "what lacked before and after");
            helper.succeed();
        });
    }

    /** Less iron than three machines use. Each gets a part, however far away it is, and copper comes for the fourth as if nothing was. */
    private static void shortSupply(GameTestHelper helper) {
        BlockPos store = new BlockPos(0, 2, 4);
        warehouse(helper, store);
        put(helper, store, Items.COPPER_INGOT, 5_000);
        line(helper, store.east(), EAST, 6);
        List<BlockPos> chests = new ArrayList<>();
        for (int step = 2; step <= 6; step += 4) {
            BlockPos junction = store.east(step);
            helper.setBlock(junction, ModBlocks.CARGO_JUNCTION.get());
            for (Direction side : List.of(NORTH, SOUTH)) {
                line(helper, junction.relative(side), side, 1);
                helper.setBlock(junction.relative(side, 3), Blocks.CHEST);
                port(helper, junction.relative(side, 2), side);
                order(helper, junction.relative(side, 2), 0, chests.size() == 3 ? Items.COPPER_INGOT : Items.IRON_INGOT, 32);
                chests.add(junction.relative(side, 3));
            }
        }
        int[] got = new int[4];
        helper.onEachTick(() -> {
            long tick = helper.getTick();
            if (tick % 20 == 0) {
                put(helper, store, Items.IRON_INGOT, 1);
            }
            if (tick >= 200 && tick % 20 == 0) {
                for (int machine = 0; machine < 4; machine++) {
                    got[machine] += use(helper, chests.get(machine), machine == 3 ? Items.COPPER_INGOT : Items.IRON_INGOT, 1);
                }
            }
        });
        helper.runAfterDelay(1801, () -> {
            helper.assertValueEqual(got[3], 81, "copper for the fourth");
            for (int machine = 0; machine < 3; machine++) {
                helper.assertTrue(got[machine] >= 18, "a part of the iron for each: " + IntStream.of(got).boxed().toList());
            }
            helper.succeed();
        });
    }

    /** The structure's chest, 54 seconds of belt away, is never empty once the machine's use is known. */
    private static void longBelt(GameTestHelper helper) {
        BlockPos origin = new BlockPos(1, 2, 1);
        TestStructures.ALL.get("on_demand_far").place(helper.getLevel(), helper.absolutePos(origin));
        BlockPos chest = origin.offset(TestStructures.FAR_CHEST);
        helper.onEachTick(() -> {
            if (helper.getTick() > 2800) {
                helper.assertTrue(in(helper, chest, Items.IRON_INGOT) > 0, "iron in the chest after " + helper.getTick() + " ticks");
            }
        });
        helper.runAfterDelay(3900, helper::succeed);
    }
}
