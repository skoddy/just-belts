package com.skottie.justbelts.dev.gametest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.LongStream;

import com.mojang.serialization.Codec;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.JunctionLinks;
import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.manager.ItemPalette;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.JunctionRule;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.transfer.item.ItemResource;

/**
 * Compatibility of saved belts: item keys keep the format of {@link ItemResource} used in 0.1.0, and the test world and
 * a world with splitters and mergers load.
 */
final class SaveTests {
    /** Path of the test world, set in neoforge/build.gradle. */
    static final String TEST_WORLD_PROPERTY = "justbelts.dev.testWorldTemplate";
    /** Path of the world with splitters and mergers, set in neoforge/build.gradle. */
    static final String OLD_WORLD_PROPERTY = "justbelts.dev.oldWorld";
    private static final Identifier AREA = JustBelts.id(ModGameTests.emptyName(9));
    private static final Identifier MEDIUM = JustBelts.id(ModGameTests.emptyName(13));
    private static final String OLD_SPLITTER = "justbelts:splitter";

    private SaveTests() {
    }

    static void register() {
        ModGameTests.add("item_keys_read_and_write_as_item_resources", 5, SaveTests::itemKeys);
        ModGameTests.add("the_saved_item_list_reads_and_writes_as_before", 5, SaveTests::itemList);
        ModGameTests.add("the_committed_test_world_loads", 5, SaveTests::testWorld);
        ModGameTests.add("junction_buffer_sides_are_saved", AREA, 300, SaveTests::bufferSides);
        ModGameTests.add("the_old_world_was_saved_at_work", 5, SaveTests::oldWorld);
        ModGameTests.add("the_old_world_loads_with_junctions", 5, SaveTests::oldWorldLoads);
        ModGameTests.add("junction_filters_without_a_slot_go_after_loading", AREA, 10, SaveTests::hiddenFilters);
        ModGameTests.add("old_splitters_and_mergers_become_junctions", MEDIUM, 10, SaveTests::oldJunctions);
    }

    private static RegistryOps<Tag> ops(GameTestHelper helper) {
        return RegistryOps.create(NbtOps.INSTANCE, helper.getLevel().registryAccess());
    }

    /** Empty, a plain item, added components and a removed component. */
    private static List<ItemStack> stacks(GameTestHelper helper) {
        ItemStack named = new ItemStack(Items.IRON_INGOT);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Named"));
        ItemStack worn = new ItemStack(Items.IRON_SWORD);
        worn.set(DataComponents.DAMAGE, 7);
        worn.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 2);
        ItemStack plain = new ItemStack(Items.STONE);
        plain.remove(DataComponents.RARITY);
        return List.of(ItemStack.EMPTY, new ItemStack(Items.IRON_INGOT), named, worn, plain);
    }

    /** Both formats have to be identical and readable by each other. */
    private static void itemKeys(GameTestHelper helper) {
        RegistryOps<Tag> ops = ops(helper);
        for (ItemStack stack : stacks(helper)) {
            ItemResource resource = ItemResource.of(stack);
            ItemKey key = ItemKey.of(stack);
            Tag asResource = ItemResource.OPTIONAL_CODEC.encodeStart(ops, resource).getOrThrow();
            Tag asKey = ItemKey.CODEC.encodeStart(ops, key).getOrThrow();
            helper.assertValueEqual(asKey, asResource, "the tag of " + key);
            helper.assertValueEqual(ItemKey.CODEC.parse(ops, asResource).getOrThrow(), key, "a resource's tag read as a key");
            helper.assertValueEqual(ItemResource.OPTIONAL_CODEC.parse(ops, asKey).getOrThrow(), resource, "a key's tag read as a resource");
            helper.assertTrue(ItemStack.isSameItemSameComponents(key.toStack(3), resource.toStack(3)) && key.toStack(3).getCount() == (stack.isEmpty() ? 0 : 3),
                    "the same stack from " + key);
            helper.assertValueEqual(ItemKey.of(resource.getItem(), resource.getComponentsPatch()), key, "a resource's item and patch make the key");
        }
        ItemStack named = new ItemStack(Items.IRON_INGOT);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Named"));
        DataComponentPatch withDefault = DataComponentPatch.builder()
                .set(DataComponents.CUSTOM_NAME, Component.literal("Named"))
                .set(DataComponents.MAX_STACK_SIZE, Items.IRON_INGOT.getDefaultMaxStackSize())
                .build();
        helper.assertValueEqual(ItemKey.of(Items.IRON_INGOT, withDefault), ItemKey.of(named), "a component at its default is no part of the kind");

        // unknown items and invalid components are read as empty
        Codec<ItemResource> savedResource = ItemResource.OPTIONAL_CODEC.orElse(ItemResource.EMPTY);
        Codec<ItemKey> savedKey = ItemKey.CODEC.orElse(ItemKey.EMPTY);
        CompoundTag gone = new CompoundTag();
        gone.put("id", StringTag.valueOf("justbelts:no_such_item"));
        ItemStack stacked = new ItemStack(Items.IRON_SWORD);
        stacked.set(DataComponents.MAX_STACK_SIZE, 16);
        Tag invalid = ItemResource.OPTIONAL_CODEC.encodeStart(ops, ItemResource.of(stacked)).getOrThrow();
        helper.assertValueEqual(ItemKey.CODEC.encodeStart(ops, ItemKey.of(stacked)).getOrThrow(), invalid, "the tag of a sword that stacks");
        for (Tag tag : List.of(gone, invalid)) {
            helper.assertTrue(savedResource.parse(ops, tag).getOrThrow().isEmpty(), "a resource reads " + tag + " as empty");
            helper.assertTrue(savedKey.parse(ops, tag).getOrThrow().isEmpty(), "a key reads " + tag + " as empty");
        }
        helper.succeed();
    }

    /** The item list keeps its format and ids. */
    private static void itemList(GameTestHelper helper) {
        RegistryOps<Tag> ops = ops(helper);
        Codec<List<ItemResource>> before = ItemResource.OPTIONAL_CODEC.orElse(ItemResource.EMPTY).listOf();
        BeltManager manager = new BeltManager().boundTo(helper.getLevel());
        List<ItemResource> resources = new ArrayList<>(List.of(ItemResource.EMPTY));
        List<Integer> ids = new ArrayList<>();
        for (ItemStack stack : stacks(helper)) {
            if (!stack.isEmpty()) {
                ids.add(manager.items().idOf(ItemKey.of(stack)));
                resources.add(ItemResource.of(stack));
            }
        }
        CompoundTag tag = (CompoundTag) BeltManager.CODEC.encodeStart(ops, manager).getOrThrow();
        Tag written = before.encodeStart(ops, resources).getOrThrow();
        helper.assertValueEqual(tag.get("items"), written, "the item list");

        tag.put("items", written);
        BeltManager loaded = BeltManager.CODEC.parse(ops, tag).getOrThrow().boundTo(helper.getLevel());
        helper.assertValueEqual(loaded.items().size(), resources.size(), "every id");
        helper.assertValueEqual(loaded.items().key(ItemPalette.EMPTY), ItemKey.EMPTY, "the empty one first");
        for (int index = 0; index < ids.size(); index++) {
            int id = ids.get(index);
            helper.assertValueEqual(loaded.items().key(id), manager.items().key(id), "id " + id);
            helper.assertValueEqual(loaded.items().known(manager.items().key(id)), id, "found again by its kind");
        }
        helper.succeed();
    }

    /**
     * Junctions whose packages came from a belt, from a ramp one block lower, and from a replaced belt with nothing behind it.
     */
    private static void bufferSides(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos fromBelt = helper.absolutePos(new BlockPos(3, 1, 2));
        BlockPos fromRamp = helper.absolutePos(new BlockPos(4, 2, 6));
        BlockPos corner = helper.absolutePos(new BlockPos(2, 0, 2));
        // the test area can be below y 0, where a wrong side for NOWHERE would not show
        BlockPos onBelt = corner.atY(Math.max(corner.getY(), 8));
        BlockState splitter = TestStructures.splitter(Direction.EAST);
        BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST);
        level.setBlockAndUpdate(fromBelt, splitter);
        // a dead end, so it fills up
        level.setBlockAndUpdate(fromBelt.east(), belt);
        level.setBlockAndUpdate(fromRamp, splitter);
        level.setBlockAndUpdate(fromRamp.west().below(), belt.setValue(BeltBlock.SHAPE, BeltShape.RAMP_UP));
        for (BlockPos port : List.of(fromBelt.west(), fromRamp.west(2).below())) {
            TestStructures.placePort(level, port, Direction.EAST, true);
            TestStructures.placeChest(level, port.west(), List.of(new ItemStack(Items.IRON_INGOT), new ItemStack(Items.COBBLESTONE),
                    new ItemStack(Items.COAL), new ItemStack(Items.GLASS), new ItemStack(Items.SAND)));
        }
        BeltManager manager = BeltManager.get(level);
        BeltGraph graph = BeltStore.of(manager).graph();
        level.setBlockAndUpdate(onBelt, belt);
        graph.putAt(onBelt.asLong(), BeltGraph.HALF_BLOCK, manager.items().idOf(ItemKey.of(Items.IRON_INGOT)));
        level.setBlockAndUpdate(onBelt, splitter);
        helper.runAfterDelay(200, () -> {
            helper.assertTrue(graph.buffered(fromBelt.asLong()) > 1, "packages wait before the dead end");
            helper.assertValueEqual(graph.buffered(fromRamp.asLong()), 5, "all wait without an output");
            helper.assertValueEqual(graph.buffered(onBelt.asLong()), 1, "the replaced belt's package");
            RegistryOps<Tag> ops = ops(helper);
            CompoundTag saved = (CompoundTag) BeltManager.CODEC.encodeStart(ops, manager).getOrThrow();
            Map<BlockPos, Long> sides = Map.of(fromBelt, fromBelt.west().asLong(), fromRamp, fromRamp.west().asLong(),
                    onBelt, onBelt.west().asLong());
            sides.forEach((at, side) -> {
                List<Held> held = held(helper, saved, at);
                helper.assertValueEqual(held.size(), graph.buffered(at.asLong()), "packages saved at " + at.toShortString());
                for (Held inside : held) {
                    helper.assertValueEqual(inside.side(), side, "the side it came in at " + at.toShortString());
                }
            });
            CompoundTag again = (CompoundTag) BeltManager.CODEC.encodeStart(ops, load(helper, saved)).getOrThrow();
            CompoundTag old = saved.copy();
            old.getCompoundOrEmpty("stores").getCompoundOrEmpty("belts").remove("buffer_sides");
            CompoundTag fromOld = (CompoundTag) BeltManager.CODEC.encodeStart(ops, load(helper, old)).getOrThrow();
            for (BlockPos at : sides.keySet()) {
                List<Held> before = held(helper, saved, at);
                helper.assertValueEqual(held(helper, again, at), before, "loaded at " + at.toShortString());
                helper.assertValueEqual(held(helper, fromOld, at).stream().map(Held::cargo).toList(), before.stream().map(Held::cargo).toList(),
                        "loaded from an old save at " + at.toShortString());
            }
            // outside the area, so nobody else removes it
            level.setBlockAndUpdate(onBelt, Blocks.AIR.defaultBlockState());
            level.getEntitiesOfClass(ItemEntity.class, new AABB(onBelt).inflate(5)).forEach(Entity::discard);
            helper.succeed();
        });
    }

    private record Held(int cargo, long side) {
    }

    /** What the junction at this position holds in a save, oldest first. */
    private static List<Held> held(GameTestHelper helper, CompoundTag saved, BlockPos junction) {
        CompoundTag belts = saved.getCompoundOrEmpty("stores").getCompoundOrEmpty("belts");
        long[] junctions = belts.getLongArray("buffer_splitters").orElseThrow();
        int[] cargo = belts.getIntArray("buffer_cargo").orElseThrow();
        long[] sides = belts.getLongArray("buffer_sides").orElse(new long[0]);
        helper.assertValueEqual(sides.length, cargo.length, "one side per package");
        List<Held> held = new ArrayList<>();
        for (int row = 0; row < cargo.length; row++) {
            if (junctions[row] == junction.asLong()) {
                held.add(new Held(cargo[row], sides[row]));
            }
        }
        return held;
    }

    private static BeltManager load(GameTestHelper helper, CompoundTag saved) {
        return BeltManager.CODEC.parse(ops(helper), saved).getOrThrow().boundTo(helper.getLevel());
    }

    /** Belts of the world named by a system property. */
    private static CompoundTag savedBelts(GameTestHelper helper, String property) {
        String world = System.getProperty(property);
        helper.assertTrue(world != null, "the run names the world (" + property + ")");
        Path file = Path.of(world, "dimensions", "minecraft", "overworld", "data", JustBelts.MODID, "belts.dat");
        helper.assertTrue(Files.isRegularFile(file), "a belt save at " + file);
        try {
            return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getCompoundOrEmpty("data");
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read " + file, exception);
        }
    }

    private static void testWorld(GameTestHelper helper) {
        CompoundTag saved = savedBelts(helper, TEST_WORLD_PROPERTY);
        RegistryOps<Tag> ops = ops(helper);
        BeltManager loaded = BeltManager.CODEC.parse(ops, saved).getOrThrow().boundTo(helper.getLevel());
        // it was saved while the cargo void was still the cargo shredder
        CompoundTag belts = belts(saved);
        helper.assertValueEqual(belts.getLongArray("shredder_cells").orElseThrow().length, 0, "shredders in the test world");
        belts.remove("shredder_cells");
        belts.remove("shredders");
        belts.putLongArray("voids", new long[0]);
        belts.putLongArray("stopped_voids", new long[0]);
        helper.assertValueEqual(BeltManager.CODEC.encodeStart(ops, loaded).getOrThrow(), saved, "written back");
        helper.succeed();
    }

    /**
     * Packages are everywhere a save can hold them. Positions and names come from the file, because they do not depend
     * on how it is loaded. Not compared with what is written back, which only has the current format.
     */
    private static void oldWorld(GameTestHelper helper) {
        CompoundTag saved = savedBelts(helper, OLD_WORLD_PROPERTY);
        BeltManager loaded = BeltManager.CODEC.parse(ops(helper), saved).getOrThrow().boundTo(helper.getLevel());
        CompoundTag belts = saved.getCompoundOrEmpty("stores").getCompoundOrEmpty("belts");
        BeltGraph graph = BeltStore.of(loaded).graph();
        List<Long> lifts = LongStream.of(belts.getLongArray("lift_cells").orElseThrow()).boxed().toList();
        int splitter = idOf(saved, OLD_SPLITTER);
        helper.assertTrue(splitter > 0, "the item list names the splitter");
        int[] found = new int[3];
        graph.forEachCargo((pos, distance, cargo) -> {
            found[lifts.contains(pos) ? 1 : 0]++;
            if (Parcel.kind(cargo) == splitter) {
                found[2]++;
            }
        });
        helper.assertTrue(found[0] > 0, "packages on belts");
        helper.assertTrue(found[1] > 0, "packages in a lift");
        helper.assertTrue(found[2] > 0, "a splitter on a belt");
        helper.assertTrue(LongStream.of(belts.getLongArray("mergers").orElseThrow()).anyMatch(pos -> graph.buffered(pos) == 1), "a package in a merger");
        // fewer could get lost without being noticed in the chests
        helper.assertTrue(LongStream.of(belts.getLongArray("splitters").orElseThrow()).anyMatch(pos -> graph.buffered(pos) > 3),
                "more than three packages in a splitter");

        CompoundTag ports = saved.getCompoundOrEmpty("stores").getCompoundOrEmpty("ports");
        long[] at = ports.getLongArray("pos").orElseThrow();
        int[] filters = ports.getIntArray("filter").orElseThrow();
        boolean filtered = false;
        for (int row = 0; row < at.length; row++) {
            ListTag names = saved.getListOrEmpty("item_filters").getListOrEmpty(filters[row]);
            if (names.contains(StringTag.valueOf(OLD_SPLITTER))) {
                filtered = true;
                helper.assertTrue(loaded.filters().works(PortStore.of(loaded).filterAt(BlockPos.of(at[row]))), "the port's filter works after loading");
            }
        }
        helper.assertTrue(filtered, "a port has a filter with the splitter");
        helper.succeed();
    }

    private static CompoundTag belts(CompoundTag saved) {
        return saved.getCompoundOrEmpty("stores").getCompoundOrEmpty("belts");
    }

    /** The belts, lifts and junctions of this test's area, without any packages, ports or other parts. */
    private static CompoundTag onlyHere(GameTestHelper helper, CompoundTag saved) {
        CompoundTag all = belts(saved);
        CompoundTag kept = new CompoundTag();
        for (List<String> table : List.of(List.of("pos", "belts", "ends"), List.of("cells", "next", "from"), List.of("lift_cells", "lifts"),
                List.of("splitters", "splitter_facings"), List.of("mergers", "merger_facings"), List.of("junction_cells", "junctions"),
                List.of("filter_splitters", "filter_outputs", "filter_cargo"))) {
            long[] positions = all.getLongArray(table.getFirst()).orElse(new long[0]);
            int[] rows = IntStream.range(0, positions.length).filter(row -> helper.getBounds().contains(Vec3.atCenterOf(BlockPos.of(positions[row])))).toArray();
            for (String column : table) {
                all.getLongArray(column).ifPresent(values -> kept.putLongArray(column, IntStream.of(rows).mapToLong(row -> values[row]).toArray()));
                all.getIntArray(column).ifPresent(values -> kept.putIntArray(column, IntStream.of(rows).map(row -> values[row]).toArray()));
                all.getByteArray(column).ifPresent(values -> {
                    byte[] bytes = new byte[rows.length];
                    for (int row = 0; row < rows.length; row++) {
                        bytes[row] = values[rows[row]];
                    }
                    kept.putByteArray(column, bytes);
                });
            }
        }
        CompoundTag stores = new CompoundTag();
        stores.put("belts", kept);
        CompoundTag result = saved.copy();
        result.put("stores", stores);
        return result;
    }

    /** The saved junctions by position, see {@link JunctionLinks}. */
    private static Map<Long, Integer> junctions(CompoundTag saved) {
        long[] cells = belts(saved).getLongArray("junction_cells").orElse(new long[0]);
        int[] junctions = belts(saved).getIntArray("junctions").orElse(new int[0]);
        Map<Long, Integer> found = new HashMap<>();
        for (int row = 0; row < cells.length; row++) {
            found.put(cells[row], junctions[row]);
        }
        return found;
    }

    private static void oldWorldLoads(GameTestHelper helper) {
        CompoundTag saved = savedBelts(helper, OLD_WORLD_PROPERTY);
        CompoundTag old = belts(saved);
        BeltManager loaded = load(helper, saved);
        CompoundTag written = (CompoundTag) BeltManager.CODEC.encodeStart(ops(helper), loaded).getOrThrow();
        Set<Long> before = LongStream.concat(LongStream.of(old.getLongArray("splitters").orElseThrow()), LongStream.of(old.getLongArray("mergers").orElseThrow()))
                .boxed().collect(Collectors.toSet());
        helper.assertValueEqual(junctions(written).keySet(), before, "a junction for every splitter and merger");
        junctions(written).forEach((pos, junction) -> helper.assertValueEqual(JunctionLinks.rule(junction), JunctionRule.BALANCE, "the rule at " + BlockPos.of(pos)));
        for (String column : List.of("cargo", "buffer_cargo", "held_cargo", "filter_cargo")) {
            helper.assertValueEqual(IntStream.of(belts(written).getIntArray(column).orElseThrow()).sorted().boxed().toList(),
                    IntStream.of(old.getIntArray(column).orElseThrow()).sorted().boxed().toList(), "everything is still in " + column);
        }
        long[] filtered = old.getLongArray("filter_splitters").orElseThrow();
        long[] outputs = old.getLongArray("filter_outputs").orElseThrow();
        for (int row = 0; row < filtered.length; row++) {
            BlockPos at = BlockPos.of(filtered[row]);
            Direction side = Direction.getNearest(BlockPos.of(outputs[row]).subtract(at), null);
            helper.assertTrue(JunctionLinks.hasFilter(junctions(written).get(filtered[row]), side), "the filter in the " + side + " of " + at + " stays");
        }
        helper.assertFalse(belts(written).contains("splitters") || belts(written).contains("mergers"), "the old lists are gone");
        helper.assertValueEqual(junctions((CompoundTag) BeltManager.CODEC.encodeStart(ops(helper), load(helper, written)).getOrThrow()), junctions(written),
                "the same junctions after loading again");
        helper.succeed();
    }

    /** Until 0.4.0 a filter stayed with a side that was no output. */
    private static void hiddenFilters(GameTestHelper helper) {
        BlockPos at = new BlockPos(4, 1, 4);
        BlockPos pos = helper.absolutePos(at);
        CargoJunctionTests.sides(helper, at, List.of(Direction.WEST), List.of(Direction.EAST));
        helper.runAfterDelay(2, () -> {
            ItemFilter filter = ItemFilter.of(Items.IRON_INGOT);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BeltStore.in(helper.getLevel()).setFilter(pos, side, filter);
            }
            CompoundTag saved = (CompoundTag) BeltManager.CODEC.encodeStart(ops(helper), BeltManager.get(helper.getLevel())).getOrThrow();
            BeltManager loaded = load(helper, onlyHere(helper, saved));
            loaded.advance(helper.getLevel());
            for (Direction side : Direction.Plane.HORIZONTAL) {
                helper.assertValueEqual(BeltStore.of(loaded).filter(pos, side), side == Direction.EAST ? filter : ItemFilter.NONE, "the filter in the " + side);
            }
            helper.succeed();
        });
    }

    /**
     * A splitter or merger in an old save.
     * @param sides what its sides do as a junction: north, east, south, west, with I for in and O for out
     */
    private record Old(BlockPos at, boolean splitter, Direction facing, String sides) {
    }

    private static void oldJunctions(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos row = new BlockPos(1, 1, 1);
        BlockPos apart = new BlockPos(1, 1, 3);
        BlockPos lifts = new BlockPos(1, 1, 5);
        BlockPos ramps = new BlockPos(1, 2, 9);
        List<Old> old = List.of(
                // an output at an input, an output at an output
                new Old(row, true, Direction.EAST, "-O--"), new Old(row.east(), false, Direction.EAST, "---I"),
                new Old(apart, true, Direction.EAST, "----"), new Old(apart.east(), true, Direction.WEST, "----"),
                // lifts: one end gives and one takes, the upper end gives and the lower one takes
                new Old(lifts, true, Direction.EAST, "-O--"), new Old(lifts.east(2).above(), false, Direction.EAST, "---I"),
                new Old(lifts.east(4), true, Direction.WEST, "-I--"), new Old(lifts.east(6).above(), true, Direction.WEST, "---O"),
                // both give, both take
                new Old(lifts.south(2), true, Direction.EAST, "-O-I"), new Old(lifts.south(2).east(2).above(), false, Direction.WEST, "---I"),
                new Old(lifts.south(2).east(4), false, Direction.WEST, "-OI-"), new Old(lifts.south(2).east(6).above(), false, Direction.EAST, "---I"),
                // a belt that leads into an output, and one that leads out of an input
                new Old(row.east(4), true, Direction.EAST, "-I--"), new Old(apart.east(4), false, Direction.EAST, "---O"),
                // a ramp under the merger takes from the same output, and a ramp that leads into an output
                new Old(ramps, true, Direction.EAST, "-O-I"), new Old(ramps.east(), false, Direction.EAST, "---I"),
                new Old(ramps.east(4), true, Direction.EAST, "-I--"));
        for (BlockPos bottom : List.of(lifts.east(), lifts.east(5), lifts.south(2).east(), lifts.south(2).east(5))) {
            ModBlocks.CARGO_LIFT.get().place(level, helper.absolutePos(bottom), Direction.EAST);
            ModBlocks.CARGO_LIFT.get().place(level, helper.absolutePos(bottom.above()), Direction.WEST);
        }
        BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState();
        helper.setBlock(row.east(5), belt.setValue(BeltBlock.FACING, Direction.WEST));
        helper.setBlock(apart.east(3), belt.setValue(BeltBlock.FACING, Direction.WEST));
        // what feeds the lifts and ramps
        List<BlockPos> feeds = List.of(lifts.south(2).west(), lifts.south(2).east(4).south(), ramps.west(), ramps.east(5).below());
        helper.setBlock(feeds.get(0), belt.setValue(BeltBlock.FACING, Direction.EAST));
        helper.setBlock(feeds.get(1), belt.setValue(BeltBlock.FACING, Direction.NORTH));
        helper.setBlock(feeds.get(2), belt.setValue(BeltBlock.FACING, Direction.EAST));
        helper.setBlock(ramps.east().below(), belt.setValue(BeltBlock.FACING, Direction.EAST).setValue(BeltBlock.SHAPE, BeltShape.RAMP_DOWN));
        helper.setBlock(ramps.east(5).below(), belt.setValue(BeltBlock.FACING, Direction.WEST).setValue(BeltBlock.SHAPE, BeltShape.RAMP_UP));
        CompoundTag saved = (CompoundTag) BeltManager.CODEC.encodeStart(ops(helper), BeltManager.get(level)).getOrThrow();
        for (boolean splitter : new boolean[] {true, false}) {
            List<Old> kind = old.stream().filter(junction -> junction.splitter() == splitter).toList();
            belts(saved).putLongArray(splitter ? "splitters" : "mergers", kind.stream().mapToLong(junction -> helper.absolutePos(junction.at()).asLong()).toArray());
            belts(saved).putIntArray(splitter ? "splitter_facings" : "merger_facings", kind.stream().mapToInt(junction -> junction.facing().get2DDataValue()).toArray());
        }
        Map<Long, Integer> loaded = junctions((CompoundTag) BeltManager.CODEC.encodeStart(ops(helper), load(helper, saved)).getOrThrow());
        List<String> wrong = new ArrayList<>();
        for (Old junction : old) {
            StringBuilder sides = new StringBuilder();
            for (Direction side : List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) {
                sides.append("-IO".charAt(JunctionLinks.side(loaded.get(helper.absolutePos(junction.at()).asLong()), side)));
            }
            if (!sides.toString().equals(junction.sides())) {
                wrong.add(junction + " is " + sides);
            }
        }
        helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));

        // runs beside the level's own belts, so it gets only what stands here, and the blocks go
        CompoundTag here = onlyHere(helper, saved);
        BlockPos.betweenClosedStream(helper.getBounds()).filter(pos -> !level.getBlockState(pos).is(Blocks.BARRIER))
                .forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
        BeltManager manager = load(helper, here);
        BeltGraph graph = BeltStore.of(manager).graph();
        int iron = manager.items().idOf(ItemKey.of(Items.IRON_INGOT));
        feeds.forEach(feed -> graph.addFeedPoint(helper.absolutePos(feed).asLong()));
        for (int tick = 0; tick < 200; tick++) {
            feeds.forEach(feed -> graph.feed(helper.absolutePos(feed).asLong(), iron));
            manager.advance(level);
        }
        for (BlockPos reached : List.of(lifts.south(2).east(2).above(), lifts.south(2).east(6).above(), ramps.east(), ramps.east(4))) {
            helper.assertTrue(graph.buffered(helper.absolutePos(reached).asLong()) > 0, "packages reach the junction at " + reached.toShortString());
        }
        helper.succeed();
    }

    /** Index in the saved item list, -1 if it is not in there. */
    private static int idOf(CompoundTag saved, String item) {
        ListTag items = saved.getListOrEmpty("items");
        for (int id = 0; id < items.size(); id++) {
            if (items.getCompoundOrEmpty(id).getStringOr("id", "").equals(item)) {
                return id;
            }
        }
        return -1;
    }
}
