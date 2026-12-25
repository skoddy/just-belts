package com.skottie.justbelts.dev.gametest;

import java.util.List;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.compat.jade.JadeData;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.dev.creative.CreativeBlocks;
import com.skottie.justbelts.dev.creative.CreativeItemSourceBlockEntity;
import com.skottie.justbelts.filter.FilterSlotPayload;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.ItemStore;
import com.skottie.justbelts.platform.ItemStores;
import com.skottie.justbelts.platform.JoinedStores;
import com.skottie.justbelts.platform.NeoForgeItemStores;
import com.skottie.justbelts.platform.TankContent;
import com.skottie.justbelts.platform.Tanks;
import com.skottie.justbelts.port.CargoPortBlock;
import com.skottie.justbelts.port.CargoPortMenu;
import com.skottie.justbelts.port.PortRole;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.linecore.BeltGraph;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.fluid.FluidStacksResourceHandler;

/** Fluids in packages: ports, filters, saves and what a player can do with them. */
final class TankTests {
    private static final Identifier AREA = JustBelts.id(ModGameTests.emptyName(9));
    /** Tank, output port, belts, input port, tank. */
    private static final BlockPos SOURCE = new BlockPos(0, 1, 4);
    private static final BlockPos OUT_PORT = SOURCE.east();
    private static final BlockPos IN_PORT = SOURCE.east(6);
    private static final BlockPos TARGET = SOURCE.east(7);

    private TankTests() {
    }

    static void register() {
        ModGameTests.add("port_line_moves_fluids_from_cauldron_to_cauldron", AREA, 600, TankTests::line);
        ModGameTests.add("port_input_waits_for_room_in_a_tank", AREA, 600, TankTests::waits);
        ModGameTests.add("port_stack_size_counts_buckets", AREA, 100, TankTests::stackSize);
        ModGameTests.add("port_filter_picks_a_fluid", AREA, 200, TankTests::portFilter);
        ModGameTests.add("cargo_port_is_set_on_a_tank", AREA, 5, TankTests::portOnTank);
        ModGameTests.add("tank_store_moves_whole_buckets_only", AREA, 5, TankTests::wholeBuckets);
        ModGameTests.add("inventory_and_tanks_are_one_store", AREA, 5, TankTests::joined);
        ModGameTests.add("fluids_stay_on_the_belt_and_go_with_it", AREA, 20, TankTests::goneWithTheBelt);
        ModGameTests.add("a_filter_holds_items_and_fluids", AREA, 5, TankTests::filter);
        ModGameTests.add("fluids_and_their_filters_are_saved", AREA, 5, TankTests::saved);
        ModGameTests.add("a_filled_container_tells_its_content", AREA, 5, TankTests::containers);
        ModGameTests.add("jade_belt_shows_fluids", AREA, 5, TankTests::jade);
    }

    /** Not constants, because item components are not available yet when the tests are registered. */
    private static ItemKey water() {
        return ItemKey.of(TankContent.of(Fluids.WATER));
    }

    private static ItemKey lava() {
        return ItemKey.of(TankContent.of(Fluids.LAVA));
    }

    private static PortStore ports(GameTestHelper helper) {
        return PortStore.in(helper.getLevel());
    }

    private static void placeLine(GameTestHelper helper, Block source, Block target) {
        helper.setBlock(SOURCE, source);
        helper.setBlock(TARGET, target);
        for (BlockPos at = OUT_PORT.east(); !at.equals(IN_PORT); at = at.east()) {
            helper.setBlock(at, ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST));
        }
        helper.setBlock(IN_PORT, TestStructures.portBelt(Direction.EAST, Direction.EAST));
        helper.setBlock(OUT_PORT, TestStructures.portBelt(Direction.EAST, Direction.WEST));
    }

    private static void line(GameTestHelper helper) {
        placeLine(helper, Blocks.LAVA_CAULDRON, Blocks.CAULDRON);
        helper.assertValueEqual(ports(helper).roleAt(helper.absolutePos(OUT_PORT)), PortRole.OUTPUT, "the port at the full cauldron");
        helper.assertValueEqual(ports(helper).roleAt(helper.absolutePos(IN_PORT)), PortRole.INPUT, "the port at the empty one");
        helper.assertBlockPresent(Blocks.CAULDRON, SOURCE);
        helper.assertBlockPresent(Blocks.CAULDRON, TARGET);
        helper.succeedWhen(() -> helper.assertBlockPresent(Blocks.LAVA_CAULDRON, TARGET));
    }

    /** A full tank and one with another fluid keep the package on the belt. */
    private static void waits(GameTestHelper helper) {
        placeLine(helper, Blocks.LAVA_CAULDRON, Blocks.LAVA_CAULDRON);
        long last = helper.absolutePos(IN_PORT).asLong();
        BeltGraph graph = BeltStore.in(helper.getLevel()).graph();
        helper.runAfterDelay(200, () -> {
            helper.assertValueEqual(graph.cargoOn(last).length, 1, "waits in front of the full one");
            helper.setBlock(TARGET, Blocks.CAULDRON);
        });
        helper.runAfterDelay(220, () -> helper.succeedWhen(() -> {
            helper.assertBlockPresent(Blocks.LAVA_CAULDRON, TARGET);
            helper.assertValueEqual(graph.cargoOn(last).length, 0, "the belt is empty");
        }));
    }

    private static CreativeItemSourceBlockEntity source(GameTestHelper helper) {
        helper.setBlock(SOURCE, CreativeBlocks.SOURCE.get());
        CreativeItemSourceBlockEntity source = helper.getBlockEntity(SOURCE, CreativeItemSourceBlockEntity.class);
        source.setFluid(FluidResource.of(Fluids.WATER));
        return source;
    }

    private static void stackSize(GameTestHelper helper) {
        source(helper);
        helper.setBlock(OUT_PORT, ModBlocks.CARGO_PORT.get().defaultBlockState().setValue(CargoPortBlock.FACING, Direction.EAST));
        ports(helper).setTake(helper.absolutePos(OUT_PORT), 40);
        helper.setBlock(OUT_PORT, TestStructures.portBelt(Direction.EAST, Direction.WEST));
        int[] cargo = BeltStore.in(helper.getLevel()).graph().cargoOn(helper.absolutePos(OUT_PORT).asLong());
        BeltManager manager = BeltManager.get(helper.getLevel());
        helper.assertValueEqual(cargo.length, 1, "one package at once");
        helper.assertValueEqual(manager.items().key(cargo[0]), water(), "of water");
        helper.assertValueEqual(Parcel.count(cargo[0]), 40, "with 40 buckets");
        helper.succeed();
    }

    private static void portFilter(GameTestHelper helper) {
        source(helper);
        BeltManager manager = BeltManager.get(helper.getLevel());
        BlockPos port = helper.absolutePos(OUT_PORT);
        helper.setBlock(OUT_PORT, ModBlocks.CARGO_PORT.get().defaultBlockState().setValue(CargoPortBlock.FACING, Direction.EAST));
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        CargoPortMenu menu = new CargoPortMenu(1, player.getInventory(), port);
        FilterSlotPayload.run(player, menu, 0, -1, lava());
        helper.assertValueEqual(manager.filters().filter(ports(helper).filterAt(port)), ItemFilter.of(List.of(lava())), "set in the menu");
        helper.setBlock(OUT_PORT, TestStructures.portBelt(Direction.EAST, Direction.WEST));
        BeltGraph graph = BeltStore.in(helper.getLevel()).graph();
        helper.runAfterDelay(20, () -> {
            helper.assertValueEqual(graph.cargoOn(port.asLong()).length, 0, "water is not lava");
            FilterSlotPayload.run(player, menu, 0, -1, water());
            helper.succeedWhen(() -> helper.assertValueEqual(graph.cargoOn(port.asLong()).length, 1, "now water passes"));
        });
    }

    private static void portOnTank(GameTestHelper helper) {
        BlockPos tank = new BlockPos(4, 1, 4);
        helper.setBlock(tank, Blocks.CAULDRON);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CARGO_PORT.get()));
        BlockPos absolute = helper.absolutePos(tank);
        player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(absolute).add(-0.5, 0, 0), Direction.WEST, absolute, false)));
        helper.assertBlockPresent(ModBlocks.CARGO_PORT.get(), tank.west());
        // a cauldron becomes another block when it is filled
        helper.setBlock(tank, Blocks.LAVA_CAULDRON);
        helper.assertBlockPresent(ModBlocks.CARGO_PORT.get(), tank.west());
        helper.succeed();
    }

    private static void wholeBuckets(GameTestHelper helper) {
        FluidStacksResourceHandler tank = new FluidStacksResourceHandler(1, 3500);
        ItemStore store = NeoForgeItemStores.ofFluids(tank);
        helper.assertValueEqual(store.insert(water(), 5, true, true), 0, "not all five fit");
        helper.assertValueEqual(store.insert(water(), 5, false, false), 3, "three do");
        helper.assertValueEqual(tank.getAmountAsInt(0), 0, "only asked");
        helper.assertValueEqual(store.insert(water(), 5, false, true), 3, "three are put in");
        helper.assertValueEqual(store.insert(water(), 1, false, true), 0, "half a bucket of room is none");
        helper.assertValueEqual(store.insert(lava(), 1, false, true), 0, "no second fluid");
        helper.assertValueEqual(store.insert(ItemKey.of(Items.WATER_BUCKET), 1, false, true), 0, "no items");
        tank.set(0, FluidResource.of(Fluids.WATER), 2500);
        helper.assertValueEqual(store.at(0), water(), "water in it");
        helper.assertValueEqual(store.extract(0, water(), 64, true), 2, "two whole buckets");
        helper.assertValueEqual(tank.getAmountAsInt(0), 500, "half a bucket stays");
        helper.assertValueEqual(store.extract(ItemStore.ANY_SLOT, water(), 64, true), 0, "and is never taken");
        helper.succeed();
    }

    private static void joined(GameTestHelper helper) {
        BlockPos at = new BlockPos(4, 1, 4);
        helper.setBlock(at, Blocks.CHEST);
        ChestBlockEntity chest = helper.getBlockEntity(at, ChestBlockEntity.class);
        chest.setItem(0, new ItemStack(Items.IRON_INGOT, 5));
        FluidStacksResourceHandler tank = new FluidStacksResourceHandler(2, 8000);
        tank.set(1, FluidResource.of(Fluids.LAVA), 3000);
        ItemStores.Cache items = ItemStores.INSTANCE.cache(helper.getLevel(), helper.absolutePos(at), Direction.UP);
        ItemStore tanks = NeoForgeItemStores.ofFluids(tank);
        ItemStore store = new JoinedStores(items, () -> tanks).get();
        ItemKey iron = ItemKey.of(Items.IRON_INGOT);
        int slots = chest.getContainerSize();
        helper.assertValueEqual(store.slots(), slots + 2, "the chest's slots and two tanks");
        helper.assertValueEqual(store.at(0), iron, "iron first");
        helper.assertTrue(store.at(slots).isEmpty(), "an empty tank");
        helper.assertValueEqual(store.at(slots + 1), lava(), "lava last");
        helper.assertValueEqual(store.extract(slots + 1, lava(), 64, true), 3, "out of its tank");
        helper.assertValueEqual(store.extract(ItemStore.ANY_SLOT, iron, 64, false), 5, "iron out of the chest");
        helper.assertValueEqual(store.insert(water(), 9, false, true), 9, "water into the tanks");
        helper.assertValueEqual(store.insert(iron, 3, true, true), 3, "iron into the chest");
        helper.assertValueEqual(chest.countItem(Items.IRON_INGOT), 8, "in the chest");
        helper.assertTrue(new JoinedStores(() -> null, () -> tanks).get() == tanks, "only tanks");
        helper.assertTrue(new JoinedStores(() -> null, () -> null).get() == null, "nothing at all");
        helper.succeed();
    }

    private static void goneWithTheBelt(GameTestHelper helper) {
        BlockPos at = new BlockPos(4, 1, 4);
        for (int x = 3; x <= 5; x++) {
            helper.setBlock(new BlockPos(x, 1, 4), ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST));
        }
        BlockPos pos = helper.absolutePos(at);
        BeltGraph graph = BeltStore.in(helper.getLevel()).graph();
        graph.putAt(pos.asLong(), 100, Parcel.of(BeltManager.get(helper.getLevel()).items().idOf(water()), 8));
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        helper.getBlockState(at).useWithoutItem(helper.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        helper.assertTrue(player.getInventory().isEmpty(), "nothing in the hand");
        helper.assertValueEqual(graph.cargoOn(pos.asLong()).length, 1, "it is still there");
        helper.setBlock(at, Blocks.AIR);
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3),
                    item -> item.getItem().is(ModItems.TANK_PACKAGE.get())).isEmpty(), "nothing drops");
            helper.succeed();
        });
    }

    /** Only the fluid matters, not its components. */
    private static void filter(GameTestHelper helper) {
        BeltManager manager = BeltManager.get(helper.getLevel());
        ItemKey named = ItemKey.of(TankContent.of(Fluids.WATER, DataComponentPatch.builder().set(DataComponents.CUSTOM_NAME, Component.literal("Holy")).build()));
        ItemFilter both = ItemFilter.of(Items.IRON_INGOT).with(1, named);
        helper.assertValueEqual(both.key(1), water(), "kept without components");
        helper.assertValueEqual(both.with(2, water()), both, "not a second time");
        int filter = manager.filters().idOf(both);
        helper.assertTrue(manager.filters().passes(filter, water()) && manager.filters().passes(filter, named), "water passes");
        helper.assertTrue(manager.filters().passes(filter, ItemKey.of(Items.IRON_INGOT)), "iron passes");
        helper.assertFalse(manager.filters().passes(filter, lava()), "lava does not");
        helper.assertFalse(manager.filters().passes(filter, ItemKey.of(Items.WATER_BUCKET)), "nor a bucket of water");
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess(), ConnectionType.NEOFORGE);
        ItemFilter.STREAM_CODEC.encode(buffer, both);
        helper.assertValueEqual(ItemFilter.STREAM_CODEC.decode(buffer), both, "sent and read");
        helper.succeed();
    }

    /** Filters from before fluids are plain names. A fluid that no longer exists is empty and keeps its id. */
    private static void saved(GameTestHelper helper) {
        BeltManager manager = new BeltManager().boundTo(helper.getLevel());
        int lava = manager.items().idOf(lava());
        int gone = manager.items().idOf(ItemKey.of(new TankContent(Identifier.withDefaultNamespace("fluid"), Identifier.withDefaultNamespace("water"),
                DataComponentPatch.EMPTY)));
        int stone = manager.items().idOf(ItemKey.of(Items.STONE));
        int filter = manager.filters().idOf(ItemFilter.of(Items.STONE).with(3, lava()));
        int old = manager.filters().idOf(ItemFilter.of(Items.DIRT));
        RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, helper.getLevel().registryAccess());
        CompoundTag tag = (CompoundTag) BeltManager.CODEC.encodeStart(ops, manager).getOrThrow();
        tag.getListOrEmpty("items").getCompoundOrEmpty(gone).getCompoundOrEmpty("components").getCompoundOrEmpty("justbelts:tank_content")
                .putString("id", "minecraft:no_such_fluid");
        ListTag names = new ListTag();
        for (String name : List.of("minecraft:gravel", "minecraft:air", "minecraft:air", "minecraft:air")) {
            names.add(StringTag.valueOf(name));
        }
        tag.getListOrEmpty("item_filters").set(old, names);
        BeltManager loaded = BeltManager.CODEC.parse(ops, tag).getOrThrow();
        helper.assertValueEqual(loaded.items().key(lava), lava(), "lava");
        helper.assertTrue(loaded.items().key(gone).isEmpty(), "the lost fluid is empty");
        helper.assertValueEqual(loaded.items().key(stone), ItemKey.of(Items.STONE), "the item after it keeps its id");
        helper.assertValueEqual(loaded.filters().filter(filter), ItemFilter.of(Items.STONE).with(3, lava()), "the filter with both");
        helper.assertValueEqual(loaded.filters().filter(old), ItemFilter.of(Items.GRAVEL), "the old filter");
        helper.succeed();
    }

    private static void containers(GameTestHelper helper) {
        helper.assertValueEqual(Tanks.INSTANCE.inside(new ItemStack(Items.WATER_BUCKET)), TankContent.of(Fluids.WATER), "in a bucket of water");
        helper.assertTrue(Tanks.INSTANCE.inside(new ItemStack(Items.BUCKET)) == null, "an empty bucket holds nothing");
        helper.assertTrue(Tanks.INSTANCE.inside(new ItemStack(Items.IRON_INGOT)) == null, "nor does iron");
        helper.assertTrue(Tanks.INSTANCE.inside(ItemStack.EMPTY) == null, "nor an empty hand");
        helper.assertValueEqual(water().toStack(1).getHoverName(), Component.translatable("block.minecraft.water"), "named like the fluid");
        helper.assertFalse(new TankContent(Identifier.withDefaultNamespace("fluid"), Identifier.withDefaultNamespace("empty"), DataComponentPatch.EMPTY).exists(helper.getLevel().registryAccess()),
                "no fluid is no content");
        helper.succeed();
    }

    private static void jade(GameTestHelper helper) {
        BlockPos at = new BlockPos(4, 1, 4);
        helper.setBlock(at, ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST));
        BlockPos pos = helper.absolutePos(at);
        BeltStore.in(helper.getLevel()).graph().putAt(pos.asLong(), 100, Parcel.of(BeltManager.get(helper.getLevel()).items().idOf(water()), 16));
        List<ItemStack> cargo = JadeData.belt(helper.getLevel(), pos).cargo();
        helper.assertValueEqual(cargo.size(), 1, "one package");
        helper.assertValueEqual(ItemKey.of(cargo.getFirst()).tank(), TankContent.of(Fluids.WATER), "of water");
        helper.assertValueEqual(TankContent.amount(cargo.getFirst().getCount()), "16,000", "in mB");
        helper.succeed();
    }
}
