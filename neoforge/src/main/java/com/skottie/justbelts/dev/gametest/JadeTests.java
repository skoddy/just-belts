package com.skottie.justbelts.dev.gametest;

import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.compat.jade.JadeData;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.CargoJunctionBlock;
import com.skottie.justbelts.filter.FilterKeys;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.JunctionRule;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Server data for the Jade plugin ({@link JadeData}). */
final class JadeTests {
    private static final Identifier AREA = JustBelts.id(ModGameTests.emptyName(9));

    private JadeTests() {
    }

    static void register() {
        ModGameTests.add("jade_junction_says_what_it_is", AREA, 5, JadeTests::junction);
        ModGameTests.add("jade_belt_shows_what_lies_on_it", AREA, 5, JadeTests::belt);
        ModGameTests.add("jade_sensor_shows_what_a_comparator_reads", AREA, 60, JadeTests::sensor);
    }

    private static int iron(GameTestHelper helper) {
        return BeltManager.get(helper.getLevel()).items().idOf(ItemKey.of(Items.IRON_INGOT));
    }

    /** Only a filter that counts makes it a filter splitter. */
    private static void junction(GameTestHelper helper) {
        BlockPos at = new BlockPos(4, 1, 4);
        BlockPos pos = helper.absolutePos(at);
        helper.setBlock(at, ModBlocks.CARGO_JUNCTION.get());
        helper.assertValueEqual(JadeData.junction(helper.getLevel(), pos).buffered(), 0, "an empty buffer");
        CargoJunctionTests.line(helper, at.west(2), Direction.EAST, 2);
        CargoJunctionTests.line(helper, at.east(), Direction.EAST, 2);
        CargoJunctionTests.line(helper, at.south(), Direction.SOUTH, 2);
        BeltStore store = BeltStore.in(helper.getLevel());
        store.setFilter(pos, Direction.NORTH, ItemFilter.of(Items.IRON_INGOT));
        assertTitle(helper, at, "splitter");
        store.setFilter(pos, Direction.SOUTH, ItemFilter.of(Items.IRON_INGOT));
        assertTitle(helper, at, "filter_splitter");
        store.setRule(pos, JunctionRule.CROSSING);
        assertTitle(helper, at, "crossing");
        helper.assertFalse(JadeData.junction(helper.getLevel(), pos).filtered(), "no filters in a crossing");
        helper.succeed();
    }

    private static void assertTitle(GameTestHelper helper, BlockPos at, String name) {
        JadeData.Junction data = JadeData.junction(helper.getLevel(), helper.absolutePos(at));
        helper.assertValueEqual(CargoJunctionBlock.title(helper.getBlockState(at), data.filtered()),
                Component.translatable(FilterKeys.key("junction." + name)), "the name");
    }

    private static void sensor(GameTestHelper helper) {
        for (int x = 1; x <= 4; x++) {
            helper.setBlock(new BlockPos(x, 1, 4), ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST));
        }
        BlockPos at = new BlockPos(3, 1, 4);
        BlockPos pos = helper.absolutePos(at);
        helper.setBlock(at, helper.getBlockState(at).setValue(BeltBlock.PORT, CargoPortSide.SENSOR));
        helper.setBlock(at.below(), Blocks.REDSTONE_BLOCK);
        helper.assertValueEqual(JadeData.belt(helper.getLevel(), pos).signal(), 0, "nothing in the beam");
        BeltStore.in(helper.getLevel()).graph().putAt(helper.absolutePos(at.west()).asLong(), 40, Parcel.of(iron(helper), 32));
        helper.runAfterDelay(40, () -> {
            helper.assertBlockProperty(at, BeltBlock.UNLINKED, true);
            helper.assertValueEqual(JadeData.belt(helper.getLevel(), pos).signal(), 8, "half a stack waits in the beam");
            helper.assertValueEqual(helper.getBlockState(at).getAnalogOutputSignal(helper.getLevel(), pos, Direction.NORTH), 8, "the same as a comparator");
            helper.assertValueEqual(JadeData.belt(helper.getLevel(), pos.west()).signal(), 0, "the belt beside it has no sensor");
            helper.succeed();
        });
    }

    /** Items on the same belt block are shown as one stack. */
    private static void belt(GameTestHelper helper) {
        for (int x = 1; x <= 3; x++) {
            helper.setBlock(new BlockPos(x, 1, 4), ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST));
        }
        BlockPos middle = helper.absolutePos(new BlockPos(2, 1, 4));
        BeltGraph graph = BeltStore.in(helper.getLevel()).graph();
        graph.putAt(middle.asLong(), 40, iron(helper));
        graph.putAt(middle.asLong(), 200, iron(helper));
        JadeData.Belt data = JadeData.belt(helper.getLevel(), middle);
        helper.assertValueEqual(data.cargo().size(), 1, "one kind");
        helper.assertTrue(data.cargo().getFirst().is(Items.IRON_INGOT) && data.cargo().getFirst().getCount() == 2, "two irons");
        helper.assertTrue(JadeData.belt(helper.getLevel(), helper.absolutePos(new BlockPos(1, 1, 4))).cargo().isEmpty(), "nothing on the first");
        helper.succeed();
    }
}
