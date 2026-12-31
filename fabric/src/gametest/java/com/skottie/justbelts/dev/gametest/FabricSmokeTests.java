package com.skottie.justbelts.dev.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.config.ServerConfig;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.BeltTier;
import com.skottie.justbelts.conveyor.CargoJunctionBlock;
import com.skottie.justbelts.conveyor.WarehouseStore;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.FabricItemStores;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.ItemStore;
import com.skottie.justbelts.platform.TankContent;
import com.skottie.justbelts.platform.Tanks;
import com.skottie.justbelts.platform.WarehouseContent;
import com.skottie.justbelts.port.CargoPortBlock;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.port.PortRole;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModDataComponents;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.justbelts.registry.RegistryEntry;
import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.TransportLine;

import eu.pb4.common.protection.api.CommonProtection;
import eu.pb4.common.protection.api.ProtectionProvider;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Smoke tests for the Fabric side: registration, data, level tick, config, transfer API, claim protection and mixins.
 * The full test suite runs on NeoForge. Run with {@code ./gradlew :fabric:runGameTestServer}. Part of a separate test
 * mod that is not shipped.
 */
public final class FabricSmokeTests {
    private static final TagKey<Block> RELOCATION_NOT_SUPPORTED =
            TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", "relocation_not_supported"));
    /** Empty 9x9 structure from datagen. */
    private static final String AREA = "justbelts:empty_9";
    private static final BlockPos START = new BlockPos(1, 1, 4);
    private static final int TICKS_PER_BLOCK = TransportLine.UNITS_PER_BLOCK / BeltTier.SIMPLE.speed();
    /** Fake claim mod that denies placement at {@link #DENIED}. */
    private static final Identifier CLAIMS = JustBelts.id("smoke_test_claims");
    private static final Set<BlockPos> DENIED = ConcurrentHashMap.newKeySet();

    @GameTest
    public void everyBlockHasItsTags(GameTestHelper helper) {
        for (RegistryEntry<Block, ? extends Block> block : ModBlocks.BLOCKS.entries()) {
            BlockState state = block.get().defaultBlockState();
            helper.assertTrue(state.is(BlockTags.MINEABLE_WITH_PICKAXE), block.id() + " in mineable/pickaxe");
            helper.assertTrue(state.is(RELOCATION_NOT_SUPPORTED), block.id() + " in c:relocation_not_supported");
        }
        helper.succeed();
    }

    @GameTest
    public void everyItemHasARecipe(GameTestHelper helper) {
        for (RegistryEntry<Item, ? extends Item> item : ModItems.ITEMS.entries()) {
            boolean found = helper.getLevel().recipeAccess().getRecipes().stream()
                    .anyMatch(holder -> holder.value() instanceof CraftingRecipe && holder.id().identifier().equals(item.id()));
            helper.assertTrue(found != ModItems.HIDDEN.contains(item), (found ? "no recipe for " : "a recipe for ") + item.id());
        }
        helper.succeed();
    }

    /** Splitters and mergers in old worlds: placed, and in a chest. */
    @GameTest
    public void oldIdsLeadToTheJunction(GameTestHelper helper) {
        for (String old : List.of("splitter", "filter_splitter", "merger")) {
            CompoundTag block = new CompoundTag();
            block.putString("Name", JustBelts.id(old).toString());
            helper.assertTrue(NbtUtils.readBlockState(helper.getLevel().registryAccess().lookupOrThrow(Registries.BLOCK), block)
                    .is(ModBlocks.CARGO_JUNCTION.get()), "the block " + old);
            CompoundTag item = new CompoundTag();
            item.putString("id", JustBelts.id(old).toString());
            item.putInt("count", 3);
            ItemStack stack = ItemStack.CODEC.parse(helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE), item).getOrThrow();
            helper.assertTrue(stack.is(ModItems.CARGO_JUNCTION.get()) && stack.getCount() == 3, "the item " + old + ", got " + stack);
        }
        helper.succeed();
    }

    @GameTest(structure = AREA, maxTicks = 100)
    public void beltCarriesCargo(GameTestHelper helper) {
        BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST)
                .setValue(BeltBlock.SHAPE, BeltShape.STRAIGHT);
        for (int step = 0; step < 4; step++) {
            helper.setBlock(START.east(step), belt);
        }
        BeltGraph graph = BeltStore.in(helper.getLevel()).graph();
        long first = helper.absolutePos(START).asLong();
        List<Integer> taken = new ArrayList<>();
        graph.addFeedPoint(first);
        graph.addTaker(helper.absolutePos(START.east(3)).asLong(), taken::add);
        int cargo = BeltManager.get(helper.getLevel()).items().idOf(ItemKey.of(Items.IRON_INGOT));
        helper.assertTrue(graph.feed(first, cargo), "the start takes cargo");
        // from the center of the first belt to the center of the last one
        helper.runAfterDelay(2 * TICKS_PER_BLOCK, () -> helper.assertTrue(taken.isEmpty(), "still under way"));
        helper.runAfterDelay(4 * TICKS_PER_BLOCK + 4, () -> {
            helper.assertValueEqual(taken, List.of(cargo), "arrived at the end");
            helper.succeed();
        });
    }

    /** Set onto a belt with the item, a belt laid beside it afterwards joins as a second output. */
    @GameTest(structure = AREA, maxTicks = 300)
    public void cargoJunctionJoinsAndShares(GameTestHelper helper) {
        BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState();
        for (int step = 0; step < 5; step++) {
            helper.setBlock(START.east(step), belt.setValue(BeltBlock.FACING, Direction.EAST));
        }
        BlockPos junction = START.east(2);
        click(helper, helper.makeMockPlayer(GameType.SURVIVAL), new ItemStack(ModItems.CARGO_JUNCTION.get()), junction);
        helper.assertBlockPresent(ModBlocks.CARGO_JUNCTION.get(), junction);
        helper.setBlock(junction.north(), belt.setValue(BeltBlock.FACING, Direction.NORTH));
        helper.assertBlockProperty(junction, CargoJunctionBlock.SIDES.get(Direction.WEST), CargoJunctionBlock.Side.IN);
        helper.assertBlockProperty(junction, CargoJunctionBlock.SIDES.get(Direction.EAST), CargoJunctionBlock.Side.OUT);
        helper.assertBlockProperty(junction, CargoJunctionBlock.SIDES.get(Direction.NORTH), CargoJunctionBlock.Side.OUT);
        BeltGraph graph = BeltStore.in(helper.getLevel()).graph();
        long first = helper.absolutePos(START).asLong();
        int[] arrived = new int[2];
        graph.addFeedPoint(first);
        graph.addTaker(helper.absolutePos(START.east(4)).asLong(), cargo -> ++arrived[0] > 0);
        graph.addTaker(helper.absolutePos(junction.north()).asLong(), cargo -> ++arrived[1] > 0);
        int cargo = BeltManager.get(helper.getLevel()).items().idOf(ItemKey.of(Items.IRON_INGOT));
        helper.onEachTick(() -> graph.feed(first, cargo));
        helper.succeedWhen(() -> helper.assertTrue(arrived[0] >= 3 && arrived[1] >= 3, "both outputs get packages, got " + List.of(arrived[0], arrived[1])));
    }

    @GameTest
    public void serverConfigLoads(GameTestHelper helper) {
        helper.assertTrue(ServerConfig.SPEC.isLoaded(), "the server config is loaded");
        int height = ServerConfig.LIFT_MAX_HEIGHT.get();
        helper.assertTrue(height >= 2 && height <= 64, "the lift height is in its range, got " + height);
        helper.succeed();
    }

    /** Ports stay when a neighbor changes and drop when the chest is removed. */
    @GameTest(structure = AREA, maxTicks = 5)
    public void cargoPortsStayOnTheirChest(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 2);
        BlockPos beltChest = new BlockPos(4, 1, 6);
        helper.setBlock(chest, Blocks.CHEST);
        helper.setBlock(beltChest, Blocks.CHEST);
        helper.setBlock(chest.west(), ModBlocks.CARGO_PORT.get().defaultBlockState().setValue(CargoPortBlock.FACING, Direction.WEST));
        helper.setBlock(beltChest.west(), ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.NORTH)
                .setValue(BeltBlock.SHAPE, BeltShape.STRAIGHT).setValue(BeltBlock.PORT, CargoPortSide.towards(Direction.EAST)));
        helper.setBlock(chest.west().above(), Blocks.STONE);
        helper.setBlock(beltChest.west().above(), Blocks.STONE);
        helper.assertBlockPresent(ModBlocks.CARGO_PORT.get(), chest.west());
        helper.assertBlockProperty(beltChest.west(), BeltBlock.PORT, CargoPortSide.towards(Direction.EAST));
        helper.setBlock(chest, Blocks.AIR);
        helper.setBlock(beltChest, Blocks.AIR);
        helper.runAfterDelay(2, () -> {
            helper.assertBlockNotPresent(ModBlocks.CARGO_PORT.get(), chest.west());
            helper.assertBlockProperty(beltChest.west(), BeltBlock.PORT, CargoPortSide.NONE);
            helper.assertItemEntityPresent(ModItems.CARGO_PORT.get(), chest.west(), 1.5);
            helper.assertItemEntityPresent(ModItems.CARGO_PORT.get(), beltChest.west(), 1.5);
            helper.succeed();
        });
    }

    @GameTest(structure = AREA, maxTicks = 600)
    public void cargoPortsMoveItemsBetweenChests(GameTestHelper helper) {
        BlockPos source = new BlockPos(0, 1, 4);
        BlockPos target = source.east(7);
        helper.setBlock(source, Blocks.CHEST);
        helper.getBlockEntity(source, ChestBlockEntity.class).setItem(0, new ItemStack(Items.IRON_INGOT, 16));
        helper.setBlock(target, Blocks.CHEST);
        helper.setBlock(source.east(), ModBlocks.CARGO_PORT.get().defaultBlockState().setValue(CargoPortBlock.FACING, Direction.EAST));
        helper.setBlock(target.west(), ModBlocks.CARGO_PORT.get().defaultBlockState().setValue(CargoPortBlock.FACING, Direction.WEST));
        BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST);
        for (int step = 1; step <= 6; step++) {
            BlockPos at = source.east(step);
            Direction port = CargoPortBlock.portAt(helper.getBlockState(at));
            helper.setBlock(at, port == null ? belt : belt.setValue(BeltBlock.PORT, CargoPortSide.towards(port.getOpposite())));
        }
        PortStore ports = PortStore.in(helper.getLevel());
        helper.assertValueEqual(ports.roleAt(helper.absolutePos(source.east())), PortRole.OUTPUT, "a belt leading away: output");
        helper.assertValueEqual(ports.roleAt(helper.absolutePos(target.west())), PortRole.INPUT, "a belt running in: input");
        helper.succeedWhen(() -> {
            helper.assertValueEqual(count(helper, target), 16, "everything arrived");
            helper.assertValueEqual(count(helper, source), 0, "the source is empty");
        });
    }

    /** A warehouse supplies a furnace from above and at its side, through one port. */
    @GameTest(structure = AREA, maxTicks = 500)
    public void warehouseSuppliesAFurnace(GameTestHelper helper) {
        BlockPos warehouse = new BlockPos(1, 1, 4);
        BlockPos furnace = warehouse.east(5);
        helper.setBlock(warehouse, ModBlocks.CARGO_WAREHOUSE.get());
        helper.setBlock(furnace, Blocks.FURNACE);
        BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST);
        for (int step = 1; step <= 3; step++) {
            helper.setBlock(warehouse.east(step), belt);
        }
        helper.setBlock(furnace.west(), belt.setValue(BeltBlock.PORT, CargoPortSide.towards(Direction.EAST)));
        BeltManager manager = BeltManager.get(helper.getLevel());
        PortStore ports = PortStore.of(manager);
        BlockPos port = helper.absolutePos(furnace.west());
        ports.setOnDemand(port, true);
        List<Item> ordered = List.of(Items.RAW_IRON, Items.COAL);
        // the side has to be found although something else is in the slot
        Container busy = (Container) helper.getLevel().getBlockEntity(helper.absolutePos(furnace));
        busy.setItem(0, new ItemStack(Items.RAW_GOLD));
        for (int slot = 0; slot < ordered.size(); slot++) {
            ItemKey key = ItemKey.of(ordered.get(slot));
            WarehouseStore.of(manager).putBack(helper.absolutePos(warehouse), manager.items().idOf(key), 100);
            helper.assertTrue(ports.setOrder(port, slot, key) && ports.setOrderAmount(port, slot, 8), "it orders " + key);
        }
        busy.setItem(0, ItemStack.EMPTY);
        helper.succeedWhen(() -> {
            Container inside = (Container) helper.getLevel().getBlockEntity(helper.absolutePos(furnace));
            helper.assertTrue(inside.getItem(0).is(Items.RAW_IRON) && inside.getItem(1).is(Items.COAL), "ore above and coal at the side");
            helper.assertTrue(inside.getItem(2).is(Items.IRON_INGOT), "it smelts");
        });
    }

    /** A block with content drops one item that has all of it. */
    @GameTest(structure = AREA)
    public void warehouseKeepsItsContent(GameTestHelper helper) {
        BlockPos at = new BlockPos(4, 1, 4);
        helper.setBlock(at, ModBlocks.CARGO_WAREHOUSE.get());
        BeltManager manager = BeltManager.get(helper.getLevel());
        WarehouseStore.of(manager).putBack(helper.absolutePos(at), manager.items().idOf(ItemKey.of(Items.COAL)), 5000);
        helper.getLevel().destroyBlock(helper.absolutePos(at), true);
        List<ItemEntity> dropped = helper.getEntities(EntityTypes.ITEM);
        helper.assertValueEqual(dropped.size(), 1, "items on the ground");
        WarehouseContent content = dropped.getFirst().getItem().get(ModDataComponents.WAREHOUSE_CONTENT.get());
        helper.assertTrue(content != null && content.entries().equals(List.of(new WarehouseContent.Entry(ItemKey.of(Items.COAL), 5000))), "its content, got " + content);
        helper.succeed();
    }

    /** Storages without slots list each item once and extract from anywhere. */
    @GameTest(structure = AREA)
    public void storeWithoutSlotsGoesByKind(GameTestHelper helper) {
        BlockPos at = new BlockPos(4, 1, 4);
        helper.setBlock(at, Blocks.CHEST);
        ChestBlockEntity chest = helper.getBlockEntity(at, ChestBlockEntity.class);
        chest.setItem(0, new ItemStack(Items.IRON_INGOT, 5));
        chest.setItem(1, new ItemStack(Items.GOLD_INGOT, 3));
        chest.setItem(2, new ItemStack(Items.IRON_INGOT, 4));
        // Storages without slots list each item once and extract from anywhere.
        ItemStore store = FabricItemStores.of(
            new CombinedStorage<ItemVariant, Storage<ItemVariant>>(List.of(ContainerStorage.of(chest, null))));
        ItemKey iron = ItemKey.of(Items.IRON_INGOT);
        helper.assertValueEqual(store.slots(), 2, "two kinds");
        helper.assertValueEqual(store.at(0), iron, "iron first");
        helper.assertValueEqual(store.at(1), ItemKey.of(Items.GOLD_INGOT), "then gold");
        helper.assertValueEqual(store.extract(0, iron, 64, false), 9, "all iron, from both stacks");
        helper.assertValueEqual(store.extract(0, iron, 7, true), 7, "seven taken");
        helper.assertValueEqual(store.extract(ItemStore.ANY_SLOT, iron, 64, false), 2, "two left");
        helper.assertValueEqual(store.insert(iron, 30, true, true), 30, "room for thirty");
        helper.assertValueEqual(chest.countItem(Items.IRON_INGOT), 32, "in the chest");
        helper.succeed();
    }

    /** Another mod can change its block in the middle of a transaction, which the port next to it hears of at once. */
    @GameTest(structure = AREA)
    public void portWaitsWhileAnotherModMovesSomething(GameTestHelper helper) {
        BlockPos chest = new BlockPos(2, 1, 4);
        helper.setBlock(chest, Blocks.CHEST);
        helper.setBlock(chest.east(), ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST)
                .setValue(BeltBlock.PORT, CargoPortSide.towards(Direction.WEST)));
        try (Transaction transaction = Transaction.openOuter()) {
            helper.getBlockEntity(chest, ChestBlockEntity.class).setItem(0, new ItemStack(Items.IRON_INGOT));
            helper.getLevel().updateNeighborsAt(helper.absolutePos(chest), Blocks.CHEST);
            transaction.commit();
        }
        helper.assertValueEqual(count(helper, chest), 1, "nothing taken yet");
        helper.runAfterDelay(2, () -> {
            helper.assertValueEqual(count(helper, chest), 0, "taken right after");
            helper.succeed();
        });
    }

    /** One package of a bucket, from one cauldron into the other. */
    @GameTest(structure = AREA, maxTicks = 600)
    public void portLineMovesFluids(GameTestHelper helper) {
        BlockPos source = new BlockPos(0, 1, 4);
        BlockPos target = source.east(5);
        helper.setBlock(source, Blocks.LAVA_CAULDRON);
        helper.setBlock(target, Blocks.CAULDRON);
        helper.setBlock(source.east(), ModBlocks.CARGO_PORT.get().defaultBlockState().setValue(CargoPortBlock.FACING, Direction.EAST));
        helper.setBlock(target.west(), ModBlocks.CARGO_PORT.get().defaultBlockState().setValue(CargoPortBlock.FACING, Direction.WEST));
        BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST);
        for (int step = 1; step <= 4; step++) {
            BlockPos at = source.east(step);
            Direction port = CargoPortBlock.portAt(helper.getBlockState(at));
            helper.setBlock(at, port == null ? belt : belt.setValue(BeltBlock.PORT, CargoPortSide.towards(port.getOpposite())));
        }
        helper.succeedWhen(() -> {
            helper.assertBlockPresent(Blocks.LAVA_CAULDRON, target);
            helper.assertBlockPresent(Blocks.CAULDRON, source);
        });
    }

    /** Fabric counts in droplets, packages in whole buckets. */
    @GameTest
    public void tankStoreMovesWholeBuckets(GameTestHelper helper) {
        SingleFluidStorage tank = SingleFluidStorage.withFixedCapacity(FluidConstants.BUCKET * 7 / 2, () -> {
        });
        ItemStore store = FabricItemStores.ofFluids(tank);
        ItemKey water = ItemKey.of(TankContent.of(Fluids.WATER));
        helper.assertValueEqual(store.insert(water, 5, true, true), 0, "not all five fit");
        helper.assertValueEqual(store.insert(water, 5, false, true), 3, "three do");
        helper.assertValueEqual(tank.getAmount(), FluidConstants.BUCKET * 3, "in the tank");
        helper.assertValueEqual(store.at(0), water, "water");
        tank.amount = FluidConstants.BUCKET * 5 / 2;
        helper.assertValueEqual(store.extract(0, water, 64, true), 2, "two whole buckets");
        helper.assertValueEqual(tank.getAmount(), FluidConstants.BUCKET / 2, "half a bucket stays");
        helper.assertValueEqual(store.extract(ItemStore.ANY_SLOT, water, 64, true), 0, "and is never taken");
        helper.assertValueEqual(Tanks.INSTANCE.inside(new ItemStack(Items.LAVA_BUCKET)), TankContent.of(Fluids.LAVA), "in a bucket of lava");
        helper.assertTrue(Tanks.INSTANCE.inside(new ItemStack(Items.BUCKET)) == null, "an empty bucket holds nothing");
        helper.assertValueEqual(water.toStack(1).getHoverName(), Component.translatable("block.minecraft.water"), "its name");
        helper.succeed();
    }

    /** A single claimed block prevents the whole route, and no belts are used up. */
    @GameTest(structure = AREA, maxTicks = 5)
    public void claimRefusesTheWholeRoute(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack belts = new ItemStack(ModItems.SIMPLE_BELT.get(), 8);
        BlockPos denied = helper.absolutePos(new BlockPos(3, 0, 4));
        DENIED.add(denied);
        CommonProtection.register(CLAIMS, new Claims());
        try {
            click(helper, player, belts, new BlockPos(1, 0, 4));
            helper.assertFalse(click(helper, player, belts, new BlockPos(5, 0, 4)).consumesAction(), "the route is refused");
        } finally {
            CommonProtection.remove(CLAIMS);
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

    /** Belts in hand: a click opens a chest, a sneaking one starts a route there, and the end of a route opens nothing. */
    @GameTest(structure = AREA, maxTicks = 5)
    public void chestOpensWithBeltsInHand(GameTestHelper helper) {
        @SuppressWarnings("removal")
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        try {
            player.setGameMode(GameType.SURVIVAL);
            BlockPos from = new BlockPos(2, 1, 4);
            BlockPos to = from.east(4);
            helper.setBlock(from, Blocks.CHEST);
            helper.setBlock(to, Blocks.CHEST);
            ItemStack belts = new ItemStack(ModItems.SIMPLE_BELT.get(), 8);
            player.setItemInHand(InteractionHand.MAIN_HAND, belts);
            clickSide(helper, player, from, Direction.EAST);
            helper.assertTrue(player.containerMenu instanceof ChestMenu, "a click opens the chest");
            helper.assertFalse(belts.has(ModDataComponents.BELT_START.get()), "and starts no route");
            player.closeContainer();
            player.setShiftKeyDown(true);
            clickSide(helper, player, from, Direction.EAST);
            player.setShiftKeyDown(false);
            helper.assertTrue(belts.has(ModDataComponents.BELT_START.get()), "a sneaking click takes the chest as the start");
            helper.assertTrue(player.containerMenu == player.inventoryMenu, "and the chest stays shut");
            clickSide(helper, player, to, Direction.WEST);
            helper.assertTrue(player.containerMenu == player.inventoryMenu, "the chest at the end of the route stays shut too");
            for (int step = 1; step < 4; step++) {
                helper.assertBlockPresent(ModBlocks.SIMPLE_BELT.get(), from.east(step));
            }
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static void clickSide(GameTestHelper helper, ServerPlayer player, BlockPos at, Direction side) {
        BlockPos pos = helper.absolutePos(at);
        player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(side.getUnitVec3i()).scale(0.4)), side, pos, false));
    }

    /** Breaks either the port or the belt, depending on where the player looks. */
    @GameTest(structure = AREA, maxTicks = 10)
    public void portOrBeltBreaksAsAimedAt(GameTestHelper helper) {
        @SuppressWarnings("removal")
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        try {
            player.setGameMode(GameType.SURVIVAL);
            breakAsAimedAt(helper, player);
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static void breakAsAimedAt(GameTestHelper helper, ServerPlayer player) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos at = chest.west();
        BlockPos absolute = helper.absolutePos(at);
        helper.setBlock(chest, Blocks.CHEST);
        // front of the port, and top of the belt at the other end
        Vec3 portFace = Vec3.atLowerCornerOf(absolute).add(1 - CargoPortBlock.DEPTH / 16.0 - 0.01, 0.9, 0.5);
        Vec3 beltTop = Vec3.atLowerCornerOf(absolute).add(0.3, 0.05, 0.5);
        player.snapTo(absolute.getX() - 1.5, absolute.getY(), absolute.getZ() + 0.5);
        BlockState port = ModBlocks.CARGO_PORT.get().defaultBlockState().setValue(CargoPortBlock.FACING, Direction.WEST);
        BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.WEST)
                .setValue(BeltBlock.PORT, CargoPortSide.towards(Direction.EAST));
        PortStore ports = PortStore.in(helper.getLevel());

        helper.setBlock(at, port);
        helper.setBlock(at, belt);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, portFace);
        player.gameMode.destroyBlock(absolute);
        helper.assertBlockProperty(at, BeltBlock.PORT, CargoPortSide.NONE);
        helper.assertTrue(BeltStore.in(helper.getLevel()).idAt(absolute) >= 0, "the belt runs on");
        helper.assertValueEqual(ports.idAt(absolute), -1, "the port is gone");
        helper.assertItemEntityPresent(ModItems.CARGO_PORT.get(), at, 2);
        helper.assertItemEntityNotPresent(ModItems.SIMPLE_BELT.get(), at, 2);
        helper.killAllEntitiesOfClass(ItemEntity.class);

        helper.setBlock(at, port);
        helper.setBlock(at, belt);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, beltTop);
        player.gameMode.destroyBlock(absolute);
        helper.assertBlockPresent(ModBlocks.CARGO_PORT.get(), at);
        helper.assertTrue(ports.idAt(absolute) >= 0, "the port stays on its store");
        helper.assertItemEntityPresent(ModItems.SIMPLE_BELT.get(), at, 2);
        helper.assertItemEntityNotPresent(ModItems.CARGO_PORT.get(), at, 2);
    }

    private static int count(GameTestHelper helper, BlockPos chest) {
        return helper.getBlockEntity(chest, ChestBlockEntity.class).countItem(Items.IRON_INGOT);
    }

    private static InteractionResult click(GameTestHelper helper, Player player, ItemStack stack, BlockPos relative) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos at = helper.absolutePos(relative);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false);
        return stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
    }

    private static final class Claims implements ProtectionProvider {
        @Override
        public boolean isProtected(Level level, BlockPos pos) {
            return DENIED.contains(pos);
        }

        @Override
        public boolean isAreaProtected(Level level, AABB area) {
            return false;
        }

        @Override
        public boolean canPlaceBlock(Level level, BlockPos pos, NameAndId profile, @Nullable Player player) {
            return !DENIED.contains(pos);
        }
    }
}
