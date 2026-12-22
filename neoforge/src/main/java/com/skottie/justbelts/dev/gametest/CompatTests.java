package com.skottie.justbelts.dev.gametest;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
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
import net.minecraft.world.entity.player.Player;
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
        ModGameTests.add("compat_pickaxe_mines_every_block", 5, CompatTests::pickaxe);
        ModGameTests.add("compat_block_tags", 5, CompatTests::blockTags);
        ModGameTests.add("compat_no_piston_moves_a_block", AREA, 20, CompatTests::piston);
        ModGameTests.add("compat_belt_route_respects_protection", AREA, 5, CompatTests::beltRoute);
        ModGameTests.add("compat_far_belt_click_respects_protection", AREA, 5, CompatTests::farBeltClick);
        ModGameTests.add("compat_belt_upgrade_respects_protection", AREA, 10, CompatTests::beltUpgrade);
        ModGameTests.add("compat_splitter_respects_protection", AREA, 5, CompatTests::splitter);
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

    private static void splitter(GameTestHelper helper) {
        BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST);
        for (int x = 1; x <= 3; x++) {
            helper.setBlock(new BlockPos(x, 1, 4), belt);
        }
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack splitter = new ItemStack(ModItems.SPLITTER.get());
        BlockPos denied = helper.absolutePos(new BlockPos(2, 1, 4));
        DENIED.add(denied);
        try {
            helper.assertFalse(click(helper, player, splitter, new BlockPos(2, 1, 4)).consumesAction(), "the splitter is refused");
        } finally {
            DENIED.remove(denied);
        }
        helper.assertBlockPresent(ModBlocks.SIMPLE_BELT.get(), new BlockPos(2, 1, 4));
        helper.assertValueEqual(splitter.getCount(), 1, "the splitter is kept");
        helper.assertValueEqual(player.getInventory().countItem(ModItems.SIMPLE_BELT.get()), 0, "no belt came back");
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
