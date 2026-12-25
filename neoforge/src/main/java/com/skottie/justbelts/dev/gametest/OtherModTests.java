package com.skottie.justbelts.dev.gametest;

import java.util.List;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.port.CargoPortBlock;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.justbelts.registry.RegistryEntry;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** Machines and storages of other mods, only with {@code -Pmekanism=true}, {@code -Pae2=true} or {@code -PsophisticatedStorage=true}. */
final class OtherModTests {
    private static final Identifier AREA = JustBelts.id(ModGameTests.emptyName(9));
    /** Chest, port, belt, port, machine, port, belt, port, chest. */
    private static final BlockPos SOURCE = new BlockPos(0, 1, 4);
    private static final BlockPos MACHINE = SOURCE.east(4);
    private static final BlockPos TARGET = SOURCE.east(8);
    private static final int FED = 4;

    private OtherModTests() {
    }

    /** Sophisticated Core sends each player that joins a payload, which the connection of a mock server player refuses. */
    static boolean refusesMockPlayers() {
        return ModList.get().isLoaded("sophisticatedcore");
    }

    static void register() {
        if (ModList.get().isLoaded("mekanism")) {
            mekanism();
            MekanismGasTests.register();
        }
        if (ModList.get().isLoaded("ae2")) {
            ModGameTests.add("ae2_ports_feed_and_empty_a_network", AREA, 600, OtherModTests::network);
        }
        if (ModList.get().isLoaded("sophisticatedstorage")) {
            for (String store : List.of("chest", "barrel", "limited_barrel_1")) {
                ModGameTests.add("sophisticated_ports_feed_and_empty_a_" + store, AREA, 600,
                        helper -> throughMachine(helper, "sophisticatedstorage:" + store, Items.COBBLESTONE));
            }
            ModGameTests.add("sophisticated_ports_stay_on_an_upgraded_chest", AREA, 400,
                    helper -> upgraded(helper, "sophisticatedstorage:chest", "sophisticatedstorage:basic_to_iron_tier_upgrade"));
            ModGameTests.add("sophisticated_ports_stay_on_an_upgraded_vanilla_chest", AREA, 400,
                    helper -> upgraded(helper, "minecraft:chest", "sophisticatedstorage:basic_tier_upgrade"));
        }
    }

    private static void mekanism() {
        ModGameTests.add("mekanism_ports_feed_and_empty_a_crusher", AREA, 2000, helper -> throughMachine(helper, "mekanism:crusher", Items.GRAVEL));
        ModGameTests.add("mekanism_ports_feed_and_empty_a_factory", AREA, 2000,
                helper -> throughMachine(helper, "mekanism:basic_crushing_factory", Items.GRAVEL));
        ModGameTests.add("mekanism_ports_feed_and_empty_a_bin", AREA, 600, helper -> throughMachine(helper, "mekanism:basic_bin", Items.COBBLESTONE));
        ModGameTests.add("mekanism_cardboard_box_leaves_every_block", AREA, 10, OtherModTests::cardboardBox);
        ModGameTests.add("mekanism_port_drops_when_its_store_is_boxed", AREA, 10, OtherModTests::boxedStore);
    }

    static Item item(String name) {
        return BuiltInRegistries.ITEM.getValue(Identifier.parse(name));
    }

    static void use(GameTestHelper helper, Player player, ItemStack stack, BlockPos relative) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos at = helper.absolutePos(relative);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at).add(0, 0.5, 0), Direction.UP, at, false)));
    }

    static void port(GameTestHelper helper, BlockPos at, Direction gate) {
        helper.setBlock(at, ModBlocks.CARGO_PORT.get().defaultBlockState().setValue(CargoPortBlock.FACING, gate));
    }

    /** From one store to the next, four blocks to the east. */
    static void line(GameTestHelper helper, BlockPos store) {
        port(helper, store.east(), Direction.EAST);
        port(helper, store.east(3), Direction.WEST);
        for (int step = 1; step <= 3; step++) {
            BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST);
            Direction port = CargoPortBlock.portAt(helper.getBlockState(store.east(step)));
            helper.setBlock(store.east(step), port == null ? belt : belt.setValue(BeltBlock.PORT, CargoPortSide.towards(port.getOpposite())));
        }
    }

    private static int count(GameTestHelper helper, BlockPos at, Item item) {
        ChestBlockEntity chest = helper.getBlockEntity(at, ChestBlockEntity.class);
        int count = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = chest.getItem(slot);
            count += stack.is(item) ? stack.getCount() : 0;
        }
        return count;
    }

    /** Cobblestone runs in from the west, the result leaves to the east. */
    private static void throughMachine(GameTestHelper helper, String name, Item result) {
        helper.setBlock(SOURCE, Blocks.CHEST);
        helper.getBlockEntity(SOURCE, ChestBlockEntity.class).setItem(0, new ItemStack(Items.COBBLESTONE, FED));
        helper.setBlock(TARGET, Blocks.CHEST);
        // Placed from its item, which holds the default sides: output on the right, input on the left.
        // The player looks north, so the machine faces south.
        helper.setBlock(MACHINE.below(), Blocks.STONE);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setYRot(180);
        use(helper, player, new ItemStack(item(name)), MACHINE.below());
        helper.assertBlockPresent(Block.byItem(item(name)), MACHINE);
        line(helper, SOURCE);
        line(helper, MACHINE);
        BlockPos machine = helper.absolutePos(MACHINE);
        helper.assertTrue(helper.getLevel().getCapability(Capabilities.Item.BLOCK, machine, Direction.UP) != null, "the top is open for a port too");
        helper.onEachTick(() -> {
            EnergyHandler energy = helper.getLevel().getCapability(Capabilities.Energy.BLOCK, machine, Direction.UP);
            if (energy != null) {
                try (Transaction transaction = Transaction.openRoot()) {
                    energy.insert(Integer.MAX_VALUE, transaction);
                    transaction.commit();
                }
            }
        });
        helper.succeedWhen(() -> helper.assertValueEqual(count(helper, TARGET, result), FED, "what arrived in the chest"));
    }

    /** The box works before the block's own use. */
    private static void box(GameTestHelper helper, Player player, BlockPos relative) {
        ItemStack box = new ItemStack(item("mekanism:cardboard_box"));
        player.setItemInHand(InteractionHand.MAIN_HAND, box);
        BlockPos at = helper.absolutePos(relative);
        box.onItemUseFirst(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false)));
    }

    /** A chest shows that the box works at all. */
    private static void cardboardBox(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos at = new BlockPos(4, 1, 4);
        helper.setBlock(at, Blocks.CHEST);
        box(helper, player, at);
        helper.assertBlockNotPresent(Blocks.CHEST, at);
        for (RegistryEntry<Block, ? extends Block> block : ModBlocks.BLOCKS.entries()) {
            helper.setBlock(at, Blocks.AIR);
            helper.setBlock(at, block.get());
            BlockState before = helper.getBlockState(at);
            box(helper, player, at);
            helper.assertValueEqual(helper.getBlockState(at), before, block.id() + " after the box");
        }
        helper.succeed();
    }

    /** The box deletes everything that drops while it takes a block. */
    private static void boxedStore(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos chest = new BlockPos(4, 1, 2);
        BlockPos beltChest = new BlockPos(4, 1, 6);
        helper.setBlock(chest, Blocks.CHEST);
        helper.setBlock(beltChest, Blocks.CHEST);
        port(helper, chest.west(), Direction.WEST);
        helper.setBlock(beltChest.west(), ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.WEST)
                .setValue(BeltBlock.PORT, CargoPortSide.towards(Direction.EAST)));
        box(helper, player, chest);
        box(helper, player, beltChest);
        helper.assertBlockNotPresent(Blocks.CHEST, chest);
        helper.assertBlockNotPresent(Blocks.CHEST, beltChest);
        helper.runAfterDelay(2, () -> {
            helper.assertBlockNotPresent(ModBlocks.CARGO_PORT.get(), chest.west());
            helper.assertItemEntityPresent(ModItems.CARGO_PORT.get(), chest.west(), 1.5);
            helper.assertBlockProperty(beltChest.west(), BeltBlock.PORT, CargoPortSide.NONE);
            helper.assertItemEntityPresent(ModItems.CARGO_PORT.get(), beltChest.west(), 1.5);
            helper.succeed();
        });
    }

    /** In through one interface and out through another, with nothing but the network between them. */
    private static void network(GameTestHelper helper) {
        BlockPos in = MACHINE.north();
        BlockPos drive = MACHINE;
        BlockPos out = MACHINE.south();
        helper.setBlock(in.west(4), Blocks.CHEST);
        helper.getBlockEntity(in.west(4), ChestBlockEntity.class).setItem(0, new ItemStack(Items.COBBLESTONE, FED));
        helper.setBlock(out.east(4), Blocks.CHEST);
        // the front of a drive does not connect
        helper.setBlock(drive, Block.byItem(item("ae2:drive")).defaultBlockState().setValue(BlockStateProperties.FACING, Direction.WEST));
        ResourceHandler<ItemResource> cells = helper.getLevel().getCapability(Capabilities.Item.BLOCK, helper.absolutePos(drive), Direction.UP);
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(cells.insert(ItemResource.of(item("ae2:item_storage_cell_1k")), 1, transaction), 1, "cells in the drive");
            transaction.commit();
        }
        helper.setBlock(drive.above(), Block.byItem(item("ae2:creative_energy_cell")));
        helper.setBlock(in, Block.byItem(item("ae2:interface")));
        helper.setBlock(out, Block.byItem(item("ae2:interface")));
        // what the second interface keeps in stock
        BlockPos stocked = helper.absolutePos(out);
        helper.getLevel().getServer().getCommands().performPrefixedCommand(
                helper.getLevel().getServer().createCommandSourceStack().withLevel(helper.getLevel()),
                "data merge block " + stocked.getX() + " " + stocked.getY() + " " + stocked.getZ()
                        + " {config:[{\"#t\":\"ae2:i\",id:\"minecraft:cobblestone\",\"#\":" + FED + "L}]}");
        line(helper, in.west(4));
        line(helper, out);
        helper.succeedWhen(() -> helper.assertValueEqual(count(helper, out.east(4), Items.COBBLESTONE), FED, "what came out of the network"));
    }

    /** The upgrade takes the chest out before it sets the better one. */
    private static void upgraded(GameTestHelper helper, String chest, String upgrade) {
        helper.setBlock(MACHINE, Block.byItem(item(chest)));
        helper.setBlock(TARGET, Blocks.CHEST);
        port(helper, MACHINE.west(), Direction.WEST);
        line(helper, MACHINE);
        BlockPos at = helper.absolutePos(MACHINE);
        PortStore ports = PortStore.in(helper.getLevel());
        ports.setTake(at.east(), 2);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack held = new ItemStack(item(upgrade));
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        held.onItemUseFirst(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false)));
        helper.assertBlockNotPresent(Block.byItem(item(chest)), MACHINE);
        ResourceHandler<ItemResource> store = helper.getLevel().getCapability(Capabilities.Item.BLOCK, at, Direction.UP);
        try (Transaction transaction = Transaction.openRoot()) {
            store.insert(ItemResource.of(Items.COBBLESTONE), FED, transaction);
            transaction.commit();
        }
        helper.succeedWhen(() -> {
            helper.assertBlockPresent(ModBlocks.CARGO_PORT.get(), MACHINE.west());
            helper.assertValueEqual(ports.takeAt(at.east()), 2, "the port's setting");
            helper.assertValueEqual(count(helper, TARGET, Items.COBBLESTONE), FED, "what the port took out of the better chest");
        });
    }
}
