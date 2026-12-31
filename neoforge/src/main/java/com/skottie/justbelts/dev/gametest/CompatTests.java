package com.skottie.justbelts.dev.gametest;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModDataComponents;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.justbelts.registry.RegistryEntry;
import com.skottie.linecore.BeltGraph;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;

/** Compatibility with other mods and vanilla: tags, pistons and claim protection. */
final class CompatTests {
    private CompatTests() {
    }

    private static final Identifier AREA = JustBelts.id(ModGameTests.emptyName(9));
    /** Positions where a fake claim mod cancels placement. */
    private static final Set<BlockPos> DENIED = ConcurrentHashMap.newKeySet();

    static void register() {
        ModGameTests.add("warehouse_refused_by_a_claim_neither_loses_nor_doubles", AREA, 20, CompatTests::warehouse);
        ModGameTests.add("compat_pickaxe_mines_every_block", 5, CompatTests::pickaxe);
        ModGameTests.add("compat_block_tags", 5, CompatTests::blockTags);
        ModGameTests.add("compat_no_piston_moves_a_block", AREA, 20, CompatTests::piston);
        ModGameTests.add("compat_belt_route_respects_protection", AREA, 5, CompatTests::beltRoute);
        ModGameTests.add("compat_far_belt_click_respects_protection", AREA, 5, CompatTests::farBeltClick);
        ModGameTests.add("compat_belt_upgrade_respects_protection", AREA, 10, CompatTests::beltUpgrade);
        ModGameTests.add("compat_junction_respects_protection", AREA, 10, CompatTests::junction);
        ModGameTests.add("compat_refused_junction_beside_a_port_loses_nothing", AREA, 10, CompatTests::junctionBesidePort);
        ModGameTests.add("compat_sensor_respects_protection", AREA, 10, CompatTests::sensor);
        NeoForge.EVENT_BUS.addListener(CompatTests::onPlace);
    }

    private static void piston(GameTestHelper helper) {
        List<RegistryEntry<Block, ? extends Block>> blocks = ModBlocks.BLOCKS.entries();
        for (int index = 0; index < blocks.size(); index++) {
            int z = index % 9;
            int x = 1 + index / 9 * 4;
            helper.setBlock(new BlockPos(x, 1, z), Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.EAST));
            helper.setBlock(new BlockPos(x + 1, 1, z), blocks.get(index).get().defaultBlockState());
            helper.setBlock(new BlockPos(x - 1, 1, z), Blocks.REDSTONE_BLOCK);
        }
        helper.runAfterDelay(10, () -> {
            for (int index = 0; index < blocks.size(); index++) {
                int z = index % 9;
                int x = 1 + index / 9 * 4;
                helper.assertBlockPresent(blocks.get(index).get(), new BlockPos(x + 1, 1, z));
                helper.assertBlockPresent(Blocks.AIR, new BlockPos(x + 2, 1, z));
                helper.assertFalse(helper.getBlockState(new BlockPos(x, 1, z)).getValue(PistonBaseBlock.EXTENDED), blocks.get(index).id() + ": the piston stays in");
            }
            helper.succeed();
        });
    }

    private static void onPlace(BlockEvent.EntityPlaceEvent event) {
        List<BlockSnapshot> placed = event instanceof BlockEvent.EntityMultiPlaceEvent multi ? multi.getReplacedBlockSnapshots()
                : List.of(event.getBlockSnapshot());
        if (placed.stream().anyMatch(snapshot -> DENIED.contains(snapshot.getPos()))) {
            event.setCanceled(true);
        }
    }

    private static InteractionResult click(GameTestHelper helper, Player player, ItemStack stack, BlockPos relative) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos at = helper.absolutePos(relative);
        return stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false)));
    }

    /** The content is back in the hand and nowhere else. */
    private static void warehouse(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos at = new BlockPos(4, 1, 4);
        ItemStack held = WarehouseTests.filled(Map.of(Items.IRON_INGOT, 5000L));
        ItemStack before = held.copy();
        DENIED.add(helper.absolutePos(at));
        try {
            helper.assertFalse(click(helper, player, held, at).consumesAction(), "it is refused");
        } finally {
            DENIED.remove(helper.absolutePos(at));
        }
        helper.assertTrue(ItemStack.matches(held, before), "it is kept with its content");
        helper.runAfterDelay(3, () -> {
            helper.assertBlockPresent(Blocks.AIR, at);
            helper.assertItemEntityNotPresent(ModItems.CARGO_WAREHOUSE.get(), at, 5);
            helper.assertTrue(click(helper, player, held, at).consumesAction(), "it is set");
        });
        helper.runAfterDelay(6, () -> {
            helper.assertValueEqual(WarehouseTests.content(helper, at), Map.of(Items.IRON_INGOT, 5000L), "the content");
            helper.assertTrue(held.isEmpty(), "it is used up");
            helper.succeed();
        });
    }

    /** Neither set nor replaced, and nothing drops. */
    private static void sensor(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos at = new BlockPos(4, 1, 4);
        BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST);
        BlockState withSensor = belt.setValue(BeltBlock.PORT, CargoPortSide.SENSOR);
        DENIED.add(helper.absolutePos(at));
        try {
            for (Item item : List.of(ModItems.CARGO_SENSOR.get(), ModItems.CARGO_JUNCTION.get())) {
                BlockState before = item == ModItems.CARGO_SENSOR.get() ? belt : withSensor;
                helper.setBlock(at, before);
                ItemStack stack = new ItemStack(item, 2);
                helper.assertFalse(click(helper, player, stack, at).consumesAction(), item + " is refused");
                helper.assertValueEqual(helper.getBlockState(at), before, "the belt stays");
                helper.assertValueEqual(stack.getCount(), 2, "nothing used up");
                helper.assertItemEntityNotPresent(Items.REDSTONE, at, 2);
            }
            helper.setBlock(at, belt);
            ItemStack dust = new ItemStack(Items.REDSTONE, 2);
            BlockPos clicked = helper.absolutePos(at);
            belt.useItemOn(dust, helper.getLevel(), player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(clicked), Direction.UP, clicked, false));
            helper.assertValueEqual(helper.getBlockState(at), belt, "dust makes no sensor");
            helper.assertValueEqual(dust.getCount(), 2, "no dust used up");
            helper.setBlock(at, withSensor);
            helper.setBlock(at.east(), Blocks.CHEST);
            ItemStack ports = new ItemStack(ModItems.CARGO_PORT.get(), 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, ports);
            BlockPos chest = helper.absolutePos(at.east());
            helper.assertFalse(ports.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(chest), Direction.WEST, chest, false))).consumesAction(), "a port is refused");
            helper.assertValueEqual(helper.getBlockState(at), withSensor, "the sensor stays");
            helper.assertItemEntityNotPresent(Items.REDSTONE, at, 2);
        } finally {
            DENIED.remove(helper.absolutePos(at));
        }
        helper.succeed();
    }

    /** A single denied block prevents the whole route, and no belts are used up. */
    private static void beltRoute(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack belts = new ItemStack(ModItems.SIMPLE_BELT.get(), 8);
        BlockPos denied = helper.absolutePos(new BlockPos(3, 0, 4));
        DENIED.add(denied);
        try {
            click(helper, player, belts, new BlockPos(1, 0, 4));
            helper.assertFalse(click(helper, player, belts, new BlockPos(5, 0, 4)).consumesAction(), "the route is refused");
        } finally {
            DENIED.remove(denied);
        }
        for (int x = 1; x <= 5; x++) {
            helper.assertBlockPresent(Blocks.AIR, new BlockPos(x, 0, 4));
        }
        helper.assertValueEqual(belts.getCount(), 8, "no belt spent");
        helper.assertTrue(belts.has(ModDataComponents.BELT_START.get()), "the start is kept for another try");
        helper.assertTrue(click(helper, player, belts, new BlockPos(5, 0, 4)).consumesAction(), "the route is laid");
        for (int x = 1; x <= 5; x++) {
            helper.assertBlockPresent(ModBlocks.SIMPLE_BELT.get(), new BlockPos(x, 0, 4));
        }
        helper.assertValueEqual(belts.getCount(), 3, "five belts spent");
        helper.succeed();
    }

    /** Distant clicks go through {@code use}, where NeoForge does not capture placements itself. */
    private static void farBeltClick(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack belts = new ItemStack(ModItems.SIMPLE_BELT.get(), 8);
        click(helper, player, belts, new BlockPos(1, 0, 4));
        // looking straight down at the end
        Vec3 above = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(5, 2, 4)));
        player.snapTo(above.x, above.y, above.z, 0, 90);
        BlockPos denied = helper.absolutePos(new BlockPos(3, 0, 4));
        DENIED.add(denied);
        try {
            helper.assertFalse(ModItems.SIMPLE_BELT.get().use(helper.getLevel(), player, InteractionHand.MAIN_HAND).consumesAction(), "the route is refused");
        } finally {
            DENIED.remove(denied);
        }
        helper.assertBlockPresent(Blocks.AIR, new BlockPos(3, 0, 4));
        helper.assertValueEqual(belts.getCount(), 8, "no belt spent");
        helper.assertTrue(ModItems.SIMPLE_BELT.get().use(helper.getLevel(), player, InteractionHand.MAIN_HAND).consumesAction(), "the route is laid");
        helper.assertBlockPresent(ModBlocks.SIMPLE_BELT.get(), new BlockPos(3, 0, 4));
        helper.succeed();
    }

    /** A denied belt prevents the whole upgrade, and no belts are used up or returned. */
    private static void beltUpgrade(GameTestHelper helper) {
        BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST);
        BeltStore store = BeltStore.in(helper.getLevel());
        int cargo = BeltManager.get(helper.getLevel()).items().idOf(ItemKey.of(Items.IRON_INGOT));
        for (int x = 1; x <= 5; x++) {
            helper.setBlock(new BlockPos(x, 1, 4), belt);
            store.graph().putAt(helper.absolutePos(new BlockPos(x, 1, 4)).asLong(), BeltGraph.HALF_BLOCK, cargo);
        }
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack belts = new ItemStack(ModItems.SWIFT_BELT.get(), 8);
        BlockPos denied = helper.absolutePos(new BlockPos(3, 1, 4));
        DENIED.add(denied);
        try {
            click(helper, player, belts, new BlockPos(1, 1, 4));
            helper.assertFalse(click(helper, player, belts, new BlockPos(5, 1, 4)).consumesAction(), "the upgrade is refused");
        } finally {
            DENIED.remove(denied);
        }
        Set<Long> carrying = new HashSet<>();
        store.graph().forEachCargo((pos, distance, kind) -> carrying.add(pos));
        for (int x = 1; x <= 5; x++) {
            helper.assertBlockPresent(ModBlocks.SIMPLE_BELT.get(), new BlockPos(x, 1, 4));
            helper.assertTrue(carrying.contains(helper.absolutePos(new BlockPos(x, 1, 4)).asLong()), "the package on belt " + x + " stays");
        }
        helper.assertValueEqual(belts.getCount(), 8, "no belt spent");
        helper.assertValueEqual(player.getInventory().countItem(ModItems.SIMPLE_BELT.get()), 0, "no belt came back");
        helper.runAfterDelay(3, () -> {
            helper.assertItemEntityNotPresent(Items.IRON_INGOT, new BlockPos(3, 1, 4), 5);
            helper.succeed();
        });
    }

    private static void junction(GameTestHelper helper) {
        BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST);
        BeltGraph graph = BeltStore.in(helper.getLevel()).graph();
        for (int x = 1; x <= 3; x++) {
            helper.setBlock(new BlockPos(x, 1, 4), belt);
        }
        BlockPos at = new BlockPos(2, 1, 4);
        BlockPos denied = helper.absolutePos(at);
        graph.putAt(denied.asLong(), BeltGraph.HALF_BLOCK, BeltManager.get(helper.getLevel()).items().idOf(ItemKey.of(Items.IRON_INGOT)));
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack held = new ItemStack(ModItems.CARGO_JUNCTION.get());
        DENIED.add(denied);
        try {
            helper.assertFalse(click(helper, player, held, at).consumesAction(), "it is refused");
        } finally {
            DENIED.remove(denied);
        }
        helper.assertBlockPresent(ModBlocks.SIMPLE_BELT.get(), at);
        helper.assertValueEqual(held.getCount(), 1, "it is kept");
        helper.assertValueEqual(player.getInventory().countItem(ModItems.SIMPLE_BELT.get()), 0, "no belt came back");
        // applies pending changes
        graph.lineCount();
        helper.assertValueEqual(graph.cargoOn(denied.asLong()).length, 1, "the package stays on the belt under it");
        helper.runAfterDelay(3, () -> {
            helper.assertItemEntityNotPresent(Items.IRON_INGOT, new BlockPos(2, 1, 4), 8);
            helper.succeed();
        });
    }

    /** The port wakes the belts while the junction stands there, so the package is already inside. */
    private static void junctionBesidePort(GameTestHelper helper) {
        BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST);
        BlockPos at = new BlockPos(2, 1, 4);
        helper.setBlock(at.east(2), Blocks.CHEST);
        helper.setBlock(at.west(), belt);
        helper.setBlock(at, belt);
        helper.setBlock(at.east(), belt.setValue(BeltBlock.PORT, CargoPortSide.towards(Direction.EAST)));
        BlockPos denied = helper.absolutePos(at);
        BeltGraph graph = BeltStore.in(helper.getLevel()).graph();
        graph.putAt(denied.asLong(), BeltGraph.HALF_BLOCK, BeltManager.get(helper.getLevel()).items().idOf(ItemKey.of(Items.IRON_INGOT)));
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        DENIED.add(denied);
        try {
            helper.assertFalse(click(helper, player, new ItemStack(ModItems.CARGO_JUNCTION.get()), at).consumesAction(), "it is refused");
        } finally {
            DENIED.remove(denied);
        }
        helper.assertBlockPresent(ModBlocks.SIMPLE_BELT.get(), at);
        graph.lineCount();
        int dropped = helper.getEntities(EntityTypes.ITEM).stream().map(ItemEntity::getItem).filter(stack -> stack.is(Items.IRON_INGOT))
                .mapToInt(ItemStack::getCount).sum();
        helper.assertValueEqual(graph.cargoOn(denied.asLong()).length + dropped, 1, "the package is on the belt or lies there");
        helper.succeed();
    }

    private static void pickaxe(GameTestHelper helper) {
        for (RegistryEntry<Block, ? extends Block> block : ModBlocks.BLOCKS.entries()) {
            BlockState state = block.get().defaultBlockState();
            helper.assertTrue(state.is(BlockTags.MINEABLE_WITH_PICKAXE), block.id() + " in mineable/pickaxe");
            helper.assertFalse(state.requiresCorrectToolForDrops(), block.id() + " drops by hand too");
        }
        helper.succeed();
    }

    private static void blockTags(GameTestHelper helper) {
        for (RegistryEntry<Block, ? extends Block> block : ModBlocks.BLOCKS.entries()) {
            BlockState state = block.get().defaultBlockState();
            helper.assertTrue(state.is(Tags.Blocks.RELOCATION_NOT_SUPPORTED), block.id() + " in c:relocation_not_supported");
        }
        helper.succeed();
    }
}
