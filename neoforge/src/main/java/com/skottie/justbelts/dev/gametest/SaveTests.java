package com.skottie.justbelts.dev.gametest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.mojang.serialization.Codec;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.manager.ItemPalette;
import com.skottie.justbelts.platform.ItemKey;

import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.neoforge.transfer.item.ItemResource;

/**
 * Compatibility of saved belts: item keys keep the format of {@link ItemResource} used in 0.1.0, and the test world
 * loads.
 */
final class SaveTests {
    /** Path of the test world, set in neoforge/build.gradle. */
    static final String TEST_WORLD_PROPERTY = "justbelts.dev.testWorldTemplate";

    private SaveTests() {
    }

    static void register() {
        ModGameTests.add("item_keys_read_and_write_as_item_resources", 5, SaveTests::itemKeys);
        ModGameTests.add("the_saved_item_list_reads_and_writes_as_before", 5, SaveTests::itemList);
        ModGameTests.add("the_committed_test_world_loads", 5, SaveTests::testWorld);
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

    private static void testWorld(GameTestHelper helper) {
        String template = System.getProperty(TEST_WORLD_PROPERTY);
        helper.assertTrue(template != null, "the run names the test world template (" + TEST_WORLD_PROPERTY + ")");
        Path file = Path.of(template, "dimensions", "minecraft", "overworld", "data", JustBelts.MODID, "belts.dat");
        helper.assertTrue(Files.isRegularFile(file), "a belt save at " + file);
        CompoundTag saved;
        try {
            saved = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getCompoundOrEmpty("data");
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read " + file, exception);
        }
        RegistryOps<Tag> ops = ops(helper);
        BeltManager loaded = BeltManager.CODEC.parse(ops, saved).getOrThrow().boundTo(helper.getLevel());
        helper.assertValueEqual(BeltManager.CODEC.encodeStart(ops, loaded).getOrThrow(), saved, "written back");
        helper.succeed();
    }
}
