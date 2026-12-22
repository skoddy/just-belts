package com.skottie.justbelts.dev.gametest;

import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.dev.creative.CreativeBlocks;
import com.skottie.justbelts.dev.creative.CreativeItemSourceBlockEntity;
import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.port.PortRole;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.ModBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** Creative source and void. */
final class CreativeTests {
    private static final Identifier AREA = JustBelts.id(ModGameTests.emptyName(9));
    /** Source, output port, belts, input port, void. */
    private static final BlockPos SOURCE = new BlockPos(0, 1, 4);
    private static final BlockPos OUT_PORT = SOURCE.east();
    private static final int BELT_FIRST = 2;
    private static final int BELT_LAST = 5;
    private static final BlockPos IN_PORT = SOURCE.east(BELT_LAST + 1);
    private static final BlockPos VOID = SOURCE.east(BELT_LAST + 2);
    /** Not a constant, because item components are not available yet when the tests are registered. */
    private static ItemResource iron() {
        return ItemResource.of(Items.IRON_INGOT);
    }

    private CreativeTests() {
    }

    static void register() {
        ModGameTests.add("creative_handlers_give_without_end_and_take_everything", AREA, 10, CreativeTests::handlers);
        ModGameTests.add("creative_item_source_keeps_its_item_through_a_save", AREA, 10, CreativeTests::saved);
        ModGameTests.add("creative_item_source_fills_its_belt_until_it_waits", AREA, 300, CreativeTests::fillsBelt);
        ModGameTests.add("creative_line_from_source_runs_empty_into_void", AREA, 400, CreativeTests::lineIntoVoid);
        ModGameTests.add("creative_item_void_set_after_its_port_couples", AREA, 10, CreativeTests::voidAfterPort);
    }

    private static PortStore ports(GameTestHelper helper) {
        return PortStore.in(helper.getLevel());
    }

    private static ResourceHandler<ItemResource> handler(GameTestHelper helper, BlockPos at) {
        ResourceHandler<ItemResource> handler = helper.getLevel().getCapability(Capabilities.Item.BLOCK, helper.absolutePos(at), Direction.UP);
        helper.assertTrue(handler != null, "an item handler at " + at);
        return handler;
    }

    private static int insert(ResourceHandler<ItemResource> handler, ItemResource resource, int amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            int done = handler.insert(0, resource, amount, transaction);
            transaction.commit();
            return done;
        }
    }

    private static int extract(ResourceHandler<ItemResource> handler, ItemResource resource, int amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            int done = handler.extract(0, resource, amount, transaction);
            transaction.commit();
            return done;
        }
    }

    private static CreativeItemSourceBlockEntity source(GameTestHelper helper, BlockPos at, ItemResource item) {
        helper.setBlock(at, CreativeBlocks.SOURCE.get());
        CreativeItemSourceBlockEntity source = helper.getBlockEntity(at, CreativeItemSourceBlockEntity.class);
        source.setItem(item);
        return source;
    }

    private static void handlers(GameTestHelper helper) {
        BlockPos at = new BlockPos(2, 1, 2);
        helper.setBlock(at, CreativeBlocks.SOURCE.get());
        CreativeItemSourceBlockEntity source = helper.getBlockEntity(at, CreativeItemSourceBlockEntity.class);
        helper.assertValueEqual(handler(helper, at).size(), 0, "without an item the source has nothing");
        source.setItem(iron());
        ResourceHandler<ItemResource> gives = handler(helper, at);
        helper.assertValueEqual(gives.getResource(0), iron(), "the new item, seen at once");
        for (int round = 0; round < 3; round++) {
            helper.assertValueEqual(extract(gives, iron(), 1000), 1000, "as many as asked, again and again");
        }
        helper.assertValueEqual(extract(gives, ItemResource.of(Items.DIRT), 5), 0, "no other item");
        helper.assertValueEqual(insert(gives, iron(), 5), 0, "it takes nothing back");
        source.setItem(null);
        helper.assertValueEqual(handler(helper, at).size(), 0, "cleared: nothing again");

        BlockPos voidAt = at.east(2);
        helper.setBlock(voidAt, CreativeBlocks.VOID.get());
        ResourceHandler<ItemResource> takes = handler(helper, voidAt);
        helper.assertValueEqual(insert(takes, iron(), 1000), 1000, "the void takes everything");
        helper.assertValueEqual(insert(takes, ItemResource.of(Items.DIRT), 64), 64, "of any item");
        helper.assertValueEqual(extract(takes, iron(), 5), 0, "and gives nothing");
        helper.succeed();
    }

    private static void saved(GameTestHelper helper) {
        BlockPos at = new BlockPos(2, 1, 2);
        CreativeItemSourceBlockEntity source = source(helper, at, iron());
        CompoundTag tag = source.saveWithoutMetadata(helper.getLevel().registryAccess());
        CreativeItemSourceBlockEntity loaded = new CreativeItemSourceBlockEntity(source.getBlockPos(), source.getBlockState());
        loaded.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), tag));
        helper.assertValueEqual(loaded.item(), iron(), "kept through a save");
        helper.succeed();
    }

    private static void placeOpenLine(GameTestHelper helper) {
        source(helper, SOURCE, iron());
        helper.setBlock(OUT_PORT, TestStructures.portBelt(Direction.EAST, Direction.WEST));
        for (int step = BELT_FIRST; step <= BELT_LAST; step++) {
            helper.setBlock(SOURCE.east(step), ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST));
        }
    }

    private static int packagesOnBelts(GameTestHelper helper) {
        int count = 0;
        for (int step = BELT_FIRST; step <= BELT_LAST; step++) {
            count += BeltStore.in(helper.getLevel()).graph().cargoOn(helper.absolutePos(SOURCE.east(step)).asLong()).length;
        }
        return count;
    }

    /** The belts fill up and the source keeps its item. */
    private static void fillsBelt(GameTestHelper helper) {
        placeOpenLine(helper);
        helper.succeedWhen(() -> {
            helper.assertTrue(ports(helper).backedUp(helper.absolutePos(OUT_PORT)), "the output waits for room");
            helper.assertTrue(BeltStore.in(helper.getLevel()).graph().cargoOn(helper.absolutePos(SOURCE.east(BELT_LAST)).asLong()).length > 0,
                    "packages reached the last belt");
        });
    }

    /** The belts only run empty if the void accepts the packages, see {@link #fillsBelt}. */
    private static void lineIntoVoid(GameTestHelper helper) {
        placeOpenLine(helper);
        helper.setBlock(VOID, CreativeBlocks.VOID.get());
        helper.setBlock(IN_PORT, TestStructures.portBelt(Direction.EAST, Direction.EAST));
        helper.runAfterDelay(150, () -> {
            helper.assertTrue(packagesOnBelts(helper) > 0, "the source keeps the line busy");
            helper.getBlockEntity(SOURCE, CreativeItemSourceBlockEntity.class).setItem(null);
        });
        helper.runAfterDelay(151, () -> helper.succeedWhen(() -> helper.assertValueEqual(packagesOnBelts(helper), 0, "the void took everything")));
    }

    /** The void has no block entity, so it has to invalidate the port's capability cache itself. */
    private static void voidAfterPort(GameTestHelper helper) {
        BlockPos voidAt = new BlockPos(4, 1, 4);
        BlockPos port = voidAt.west();
        helper.setBlock(port, TestStructures.portBelt(Direction.EAST, Direction.EAST));
        helper.assertValueEqual(ports(helper).roleAt(helper.absolutePos(port)), PortRole.NEUTRAL, "nothing behind: neutral");
        helper.setBlock(voidAt, CreativeBlocks.VOID.get());
        helper.assertValueEqual(ports(helper).roleAt(helper.absolutePos(port)), PortRole.INPUT, "a void behind: input");
        helper.setBlock(voidAt, Blocks.AIR);
        helper.assertValueEqual(ports(helper).roleAt(helper.absolutePos(port)), PortRole.NEUTRAL, "void gone: neutral");
        helper.succeed();
    }
}
