package com.skottie.justbelts.dev.gametest;

import java.util.List;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.conveyor.CargoJunctionMenu;
import com.skottie.justbelts.filter.FilterMenu;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.manager.FilterPalette;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.port.CargoPortMenu;

import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.connection.ConnectionType;

/**
 * Filter contents, slots and saving. Menu clicks are covered by {@code ConveyorTests.filterScreen} and {@code
 * PortTests.filterRules}.
 */
final class FilterTests {
    private static final Identifier AREA = JustBelts.id(ModGameTests.emptyName(9));

    private FilterTests() {
    }

    static void register() {
        ModGameTests.add("a_filter_lets_through_the_items_of_its_slots", AREA, 5, FilterTests::palette);
        ModGameTests.add("filter_slots_take_an_item_once", AREA, 5, FilterTests::slots);
        ModGameTests.add("filters_are_saved_and_loaded_as_items", AREA, 5, FilterTests::saved);
        ModGameTests.add("a_broken_filter_does_not_lose_the_save", AREA, 5, FilterTests::brokenFilter);
        ModGameTests.add("a_filter_menu_opens_with_its_block_and_filters", AREA, 5, FilterTests::opening);
    }

    /** Only the item type matters, not its components. */
    private static void palette(GameTestHelper helper) {
        BeltManager manager = BeltManager.get(helper.getLevel());
        FilterPalette filters = manager.filters();
        int iron = manager.items().idOf(ItemKey.of(Items.IRON_INGOT));
        int stone = manager.items().idOf(ItemKey.of(Items.STONE));
        ItemStack named = new ItemStack(Items.IRON_INGOT);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Named"));
        int filter = filters.idOf(ItemFilter.of(Items.IRON_INGOT, Items.GOLD_INGOT));
        helper.assertTrue(filters.passes(filter, iron) && !filters.passes(filter, stone), "iron, not stone");
        helper.assertTrue(filters.passes(filter, Parcel.of(iron, 12)), "a package by its kind, whatever its count");
        helper.assertTrue(filters.passes(filter, ItemKey.of(named)), "a named iron is iron");
        helper.assertTrue(filters.passes(filter, ItemKey.of(Items.GOLD_INGOT)) && !filters.passes(filter, ItemKey.of(Items.DIRT)),
                "an item without an id the same");
        helper.assertTrue(!filters.passes(FilterPalette.NONE, stone), "no filter lets nothing through by itself");
        helper.assertValueEqual(filters.idOf(ItemFilter.of(Items.IRON_INGOT, Items.GOLD_INGOT)), filter, "the same filter keeps its id");
        helper.assertValueEqual(filters.idOf(ItemFilter.NONE), FilterPalette.NONE, "a filter with every slot empty is none");
        helper.assertTrue(filters.filter(9999).isNone() && !filters.works(9999), "an id never handed out is none");
        helper.succeed();
    }

    /** Duplicate items and invalid slots are ignored. */
    private static void slots(GameTestHelper helper) {
        ItemFilter iron = ItemFilter.NONE.with(2, ItemKey.of(Items.IRON_INGOT));
        helper.assertValueEqual(iron, ItemFilter.of(Items.AIR, Items.AIR, Items.IRON_INGOT, Items.AIR), "into the slot asked for");
        helper.assertValueEqual(iron.with(0, ItemKey.of(Items.IRON_INGOT)), iron, "not a second time");
        helper.assertValueEqual(iron.with(2, ItemKey.of(Items.IRON_INGOT)), iron, "the same slot again is no change");
        helper.assertValueEqual(iron.with(4, ItemKey.of(Items.STONE)), iron, "no fifth slot");
        helper.assertValueEqual(iron.with(-1, ItemKey.of(Items.STONE)), iron, "nor one before the first");
        helper.assertValueEqual(iron.firstFree(), 0, "the first empty slot");
        helper.assertValueEqual(iron.picture(), ItemKey.of(Items.IRON_INGOT), "the picture is the first item");
        helper.assertTrue(iron.with(2, ItemKey.of(Items.AIR)).isNone(), "emptied, no filter");
        helper.assertValueEqual(ItemFilter.of(Items.STONE, Items.DIRT, Items.SAND, Items.GRAVEL).firstFree(), -1, "a full filter has no empty slot");
        helper.succeed();
    }

    private static CompoundTag encode(GameTestHelper helper, BeltManager manager) {
        RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, helper.getLevel().registryAccess());
        return (CompoundTag) BeltManager.CODEC.encodeStart(ops, manager).getOrThrow();
    }

    private static BeltManager decode(GameTestHelper helper, CompoundTag tag) {
        RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, helper.getLevel().registryAccess());
        return BeltManager.CODEC.parse(ops, tag).getOrThrow().boundTo(helper.getLevel());
    }

    private static void saved(GameTestHelper helper) {
        BeltManager manager = new BeltManager().boundTo(helper.getLevel());
        ItemFilter several = ItemFilter.of(Items.STONE, Items.AIR, Items.IRON_INGOT, Items.AIR);
        int severalId = manager.filters().idOf(several);
        CompoundTag tag = encode(helper, manager);
        helper.assertTrue(tag.contains("item_filters"), "saved as items: " + tag.keySet());
        BeltManager loaded = decode(helper, tag);
        helper.assertValueEqual(loaded.filters().filter(severalId), several, "the slots as set, the empty ones too");
        helper.assertValueEqual(loaded.filters().idOf(several), severalId, "with its id");
        helper.succeed();
    }

    /** An unreadable filter is loaded as empty and does not affect the others. */
    private static void brokenFilter(GameTestHelper helper) {
        BeltManager manager = new BeltManager().boundTo(helper.getLevel());
        int stone = manager.items().idOf(ItemKey.of(Items.STONE));
        int broken = manager.filters().idOf(ItemFilter.of(Items.IRON_INGOT));
        int kept = manager.filters().idOf(ItemFilter.of(Items.STONE));
        CompoundTag tag = encode(helper, manager);
        ListTag wrong = new ListTag();
        wrong.add(StringTag.valueOf("minecraft:iron_ingot"));
        tag.getListOrEmpty("item_filters").set(broken, wrong);
        BeltManager loaded = decode(helper, tag);
        helper.assertTrue(!loaded.filters().works(broken), "the broken filter is none");
        helper.assertValueEqual(loaded.filters().filter(kept), ItemFilter.of(Items.STONE), "the filter after it keeps its id");
        helper.assertTrue(loaded.filters().passes(kept, stone), "and works on the saved items");
        helper.succeed();
    }

    /** The open packet contains the position and the filters. A menu only accepts its own number of filters. */
    private static void opening(GameTestHelper helper) {
        BlockPos pos = new BlockPos(12, -3, 40);
        List<ItemFilter> filters = List.of(ItemFilter.of(Items.IRON_INGOT), ItemFilter.NONE, ItemFilter.of(Items.STONE, Items.DIRT), ItemFilter.NONE);
        RegistryFriendlyByteBuf written = buffer(helper);
        CargoJunctionMenu.OPENING.encode(written, new FilterMenu.Opening(pos, filters));
        RegistryFriendlyByteBuf expected = buffer(helper);
        expected.writeBlockPos(pos);
        filters.forEach(filter -> ItemFilter.STREAM_CODEC.encode(expected, filter));
        helper.assertTrue(ByteBufUtil.equals(written, expected), "the position, then each filter");
        helper.assertValueEqual(CargoJunctionMenu.OPENING.decode(written), new FilterMenu.Opening(pos, filters), "read back as written");
        helper.assertValueEqual(written.readableBytes(), 0, "all of it read");
        boolean turnedDown = false;
        try {
            CargoPortMenu.OPENING.encode(buffer(helper), new FilterMenu.Opening(pos, filters));
        } catch (IllegalArgumentException wrongCount) {
            turnedDown = true;
        }
        helper.assertTrue(turnedDown, "a port's menu has one filter, not four");
        helper.succeed();
    }

    private static RegistryFriendlyByteBuf buffer(GameTestHelper helper) {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess(), ConnectionType.NEOFORGE);
    }
}
