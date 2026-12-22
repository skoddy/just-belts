package com.skottie.justbelts.client.dev.gametest;

import java.util.ArrayList;
import java.util.List;

import com.skottie.justbelts.client.filter.CargoPortScreen;
import com.skottie.justbelts.client.filter.SplitterScreen;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.FilterSplitterMenu;
import com.skottie.justbelts.conveyor.SplitterBlock;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.port.CargoPortMenu;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModItems;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Takes screenshots of blocks, screens and tooltips on Fabric for visual checks. Only asserts that the screens open.
 * Run with {@code ./gradlew :fabric:runClientGameTest}, the images are saved to {@code
 * fabric/build/client-gametest/screenshots}.
 */
public final class FabricClientShots implements FabricClientGameTest {
    private static final int LINE_X = 3;
    private static final int FILTER_SPLITTER = 4;
    private static final int SPLITTER = 7;
    private static final int TARGET_STORE = 11;

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getClientLevel().waitForChunksRender();
            BlockPos line = world.getServer().computeOnServer(server -> {
                ServerPlayer player = player(server);
                BlockPos start = player.blockPosition().east(LINE_X);
                placeLine(player.level(), start);
                return start;
            });
            // overview from above
            BlockPos look = line.east(SPLITTER / 2 + 2);
            context.waitTicks(120);
            // before the player starts falling
            world.getServer().runCommand(String.format("tp @a %d %d %d 180 35", look.getX(), look.getY() + 5, look.getZ() + 8));
            context.waitTicks(2);
            world.getClientLevel().waitForChunksRender();
            FrameShot.take(context, "justbelts_belt_line");

            BlockPos jam = line.south(20);
            world.getServer().runOnServer(server -> placeJam(player(server).level(), jam));
            // from the west, where the inputs are
            world.getServer().runCommand(String.format("tp @a %d %d %d -90 35", jam.getX(), jam.getY() + 2, jam.getZ() + 2));
            context.waitTicks(120);
            FrameShot.take(context, "justbelts_jam");

            // close enough to target the block and show its outline
            BlockPos filter = line.east(FILTER_SPLITTER);
            world.getServer().runCommand(String.format("tp @a %d %d %d", filter.getX(), filter.getY(), filter.getZ() + 2));
            context.waitTicks(5);
            context.runOnClient(minecraft -> minecraft.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(filter)));
            context.waitTicks(5);
            FrameShot.take(context, "justbelts_splitter_outline");

            world.getServer().runOnServer(server -> FilterSplitterMenu.open(player(server), line.east(FILTER_SPLITTER),
                    ModBlocks.FILTER_SPLITTER.get().getName()));
            context.waitForScreen(SplitterScreen.class);
            context.waitTicks(5);
            FrameShot.take(context, "justbelts_filter_splitter_screen");
            context.setScreen(() -> null);

            // output port: opens on the filter tab, input port: on the store view
            portScreen(context, world, line.east(), "justbelts_cargo_port_screen");
            portScreen(context, world, line.east(TARGET_STORE - 1), "justbelts_cargo_port_store_view");

            tooltips(context, world);
        }
    }

    private static void portScreen(ClientGameTestContext context, TestSingleplayerContext world, BlockPos port, String shot) {
        world.getServer().runOnServer(server -> CargoPortMenu.open(player(server), port, ModBlocks.CARGO_PORT.get().getName()));
        context.waitForScreen(CargoPortScreen.class);
        context.waitTicks(10);
        FrameShot.take(context, shot);
        context.setScreen(() -> null);
    }

    /**
     * Item tooltips with and without Shift, also in the creative inventory, where the mod name must only appear once.
     */
    private static void tooltips(ClientGameTestContext context, TestSingleplayerContext world) {
        world.getServer().runOnServer(server -> {
            ServerPlayer player = player(server);
            player.getInventory().setItem(0, new ItemStack(ModItems.FILTER_SPLITTER.get()));
            player.getInventory().setItem(1, new ItemStack(ModItems.RAPID_BELT.get(), 16));
        });
        context.waitTicks(2);
        context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
        context.waitForScreen(InventoryScreen.class);
        hoverHotbar(context, 0);
        FrameShot.take(context, "justbelts_tooltip");
        context.getInput().holdShift();
        context.waitTicks(2);
        FrameShot.take(context, "justbelts_tooltip_shift");
        context.getInput().releaseShift();
        hoverHotbar(context, 1);
        FrameShot.take(context, "justbelts_tooltip_belt");
        context.setScreen(() -> null);
        world.getServer().runCommand("gamemode creative @a");
        context.waitTicks(2);
        context.setScreen(() -> {
            Minecraft minecraft = Minecraft.getInstance();
            return new CreativeModeInventoryScreen(minecraft.player, minecraft.player.connection.enabledFeatures(), false);
        });
        context.waitForScreen(CreativeModeInventoryScreen.class);
        hoverCreativeHotbar(context, 0);
        FrameShot.take(context, "justbelts_tooltip_creative");
        context.setScreen(() -> null);
        world.getServer().runCommand("gamemode survival @a");
    }

    /** Creative inventory: 195x136, hotbar at 9, 112. */
    private static void hoverCreativeHotbar(ClientGameTestContext context, int slot) {
        double[] at = context.computeOnClient(minecraft -> {
            double scale = minecraft.getWindow().getGuiScale();
            int left = (minecraft.getWindow().getGuiScaledWidth() - 195) / 2;
            int top = (minecraft.getWindow().getGuiScaledHeight() - 136) / 2;
            return new double[] {(left + 9 + slot * 18 + 8) * scale, (top + 112 + 8) * scale};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTicks(3);
    }

    /** Inventory: 176x166, hotbar at 8, 142. */
    private static void hoverHotbar(ClientGameTestContext context, int slot) {
        double[] at = context.computeOnClient(minecraft -> {
            double scale = minecraft.getWindow().getGuiScale();
            int left = (minecraft.getWindow().getGuiScaledWidth() - 176) / 2;
            int top = (minecraft.getWindow().getGuiScaledHeight() - 166) / 2;
            return new double[] {(left + 8 + slot * 18 + 8) * scale, (top + 142 + 8) * scale};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTicks(3);
    }

    private static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }

    /** Two jammed lines: a merger without an output, and a full barrel. */
    private static void placeJam(ServerLevel level, BlockPos start) {
        for (int row = 0; row <= 4; row += 4) {
            BlockPos from = start.south(row);
            belt(level, from.east(2), Direction.EAST);
            if (row == 0) {
                level.setBlockAndUpdate(from.east(3), ModBlocks.MERGER.get().defaultBlockState().setValue(SplitterBlock.FACING, Direction.EAST));
            } else {
                port(level, from.east(3), Direction.WEST, false);
                level.setBlockAndUpdate(from.east(4), Blocks.BARREL.defaultBlockState());
                if (level.getBlockEntity(from.east(4)) instanceof BarrelBlockEntity barrel) {
                    for (int slot = 0; slot < barrel.getContainerSize(); slot++) {
                        barrel.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
                    }
                }
            }
            level.setBlockAndUpdate(from, Blocks.CHEST.defaultBlockState());
            if (level.getBlockEntity(from) instanceof ChestBlockEntity chest) {
                for (int slot = 0; slot < 8; slot++) {
                    chest.setItem(slot, new ItemStack(Items.RAW_IRON, 16));
                }
            }
            port(level, from.east(), Direction.EAST, true);
        }
    }

    /** Chest, filter splitter, splitter and three stores, connected by belts and ports. */
    private static void placeLine(ServerLevel level, BlockPos start) {
        for (int step = 2; step < TARGET_STORE - 1; step++) {
            if (step != FILTER_SPLITTER && step != SPLITTER) {
                belt(level, start.east(step), Direction.EAST);
            }
        }
        BlockPos filter = start.east(FILTER_SPLITTER);
        level.setBlockAndUpdate(filter, ModBlocks.FILTER_SPLITTER.get().defaultBlockState().setValue(SplitterBlock.FACING, Direction.EAST));
        BeltManager manager = BeltManager.get(level);
        int iron = manager.filters().idOf(ItemFilter.of(Items.RAW_IRON));
        BeltStore.of(manager).graph().setFilter(filter.asLong(), filter.east().asLong(), iron);
        branch(level, filter, Direction.NORTH);
        BlockPos splitter = start.east(SPLITTER);
        level.setBlockAndUpdate(splitter, ModBlocks.SPLITTER.get().defaultBlockState().setValue(SplitterBlock.FACING, Direction.EAST));
        branch(level, splitter, Direction.SOUTH);
        port(level, start.east(TARGET_STORE - 1), Direction.WEST, false);
        // a barrel uses its block model in the store view, a chest its block entity renderer
        level.setBlockAndUpdate(start.east(TARGET_STORE), Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
        List<ItemStack> feed = new ArrayList<>();
        for (int slot = 0; slot < 27; slot++) {
            feed.add(new ItemStack(slot % 2 == 0 ? Items.RAW_IRON : Items.COBBLESTONE, 64));
        }
        // source last, so the items have somewhere to go
        chest(level, start, feed);
        port(level, start.east(), Direction.EAST, true);
    }

    private static void branch(ServerLevel level, BlockPos splitter, Direction side) {
        belt(level, splitter.relative(side), side);
        belt(level, splitter.relative(side, 2), side);
        port(level, splitter.relative(side, 3), side.getOpposite(), false);
        chest(level, splitter.relative(side, 4), List.of());
    }

    private static void belt(ServerLevel level, BlockPos pos, Direction facing) {
        level.setBlockAndUpdate(pos, ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, facing));
    }

    private static void port(ServerLevel level, BlockPos pos, Direction gate, boolean output) {
        BlockState state = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, output ? gate : gate.getOpposite())
                .setValue(BeltBlock.PORT, CargoPortSide.towards(gate.getOpposite()));
        level.setBlockAndUpdate(pos, state);
    }

    private static void chest(ServerLevel level, BlockPos pos, List<ItemStack> items) {
        level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
        if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest) {
            for (int slot = 0; slot < items.size(); slot++) {
                chest.setItem(slot, items.get(slot).copy());
            }
        }
    }
}
