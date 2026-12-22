package com.skottie.justbelts.dev.gametest;

import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.compat.jade.JadeData;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.SplitterBlock;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.linecore.BeltGraph;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;

/** Server data for the Jade plugin ({@link JadeData}). */
final class JadeTests {
    private static final Identifier AREA = JustBelts.id(ModGameTests.emptyName(9));

    private JadeTests() {
    }

    static void register() {
        ModGameTests.add("jade_splitter_shows_its_buffer", AREA, 5, JadeTests::splitter);
        ModGameTests.add("jade_belt_shows_what_lies_on_it", AREA, 5, JadeTests::belt);
    }

    private static int iron(GameTestHelper helper) {
        return BeltManager.get(helper.getLevel()).items().idOf(ItemKey.of(Items.IRON_INGOT));
    }

    private static void splitter(GameTestHelper helper) {
        BlockPos at = new BlockPos(3, 1, 4);
        helper.setBlock(at, ModBlocks.FILTER_SPLITTER.get().defaultBlockState().setValue(SplitterBlock.FACING, Direction.EAST));
        BlockPos splitter = helper.absolutePos(at);
        helper.assertValueEqual(JadeData.junction(helper.getLevel(), splitter).buffered(), 0, "an empty buffer");
        helper.succeed();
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
