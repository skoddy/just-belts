package com.skottie.justbelts.client.dev.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.skottie.justbelts.client.filter.CargoPortScreen;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.port.CargoPortMenu;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.ModBlocks;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

/** The cargo port's screen at a chest, a double chest and as an input, and clicks on everything in it. */
public final class FabricPortShots implements FabricClientGameTest {
    private static final int WIDTH = 176;
    private static final int OUTPUT = 228;
    private static final int INPUT = 228;

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getClientLevel().waitForChunksRender();
            BlockPos start = world.getServer().computeOnServer(server -> {
                ServerPlayer player = player(server);
                player.getInventory().setItem(0, new ItemStack(Items.RAW_IRON, 16));
                BlockPos at = player.blockPosition().east(2);
                place(player.level(), at);
                return at;
            });
            context.waitTicks(20);

            BlockPos single = start.south();
            open(context, world, single);
            move(context, OUTPUT, 2, 2);
            FrameShot.take(context, "port_output");
            click(context, OUTPUT, 40, 134);
            click(context, OUTPUT, 160, 134);
            // the item from the first hotbar slot into the fourth filter slot and back
            click(context, OUTPUT, 16, 212);
            click(context, OUTPUT, 156, 82);
            click(context, OUTPUT, 16, 212);
            // the chest's top
            click(context, OUTPUT, 69, 55);
            move(context, OUTPUT, 130, 134);
            FrameShot.take(context, "port_output_set");
            check(world, single, 2, true, ItemFilter.of(Items.RAW_IRON), Direction.UP);
            // between the store and the filter is no face, and the filter's slots do not reach through to the store
            click(context, OUTPUT, 126, 40);
            click(context, OUTPUT, 138, 82);
            check(world, single, 2, true, ItemFilter.of(Items.RAW_IRON), Direction.UP);
            // three steps up before the server has answered
            move(context, OUTPUT, 160, 134);
            for (int turn = 0; turn < 3; turn++) {
                context.getInput().scroll(1);
            }
            context.waitTicks(8);
            check(world, single, 5, true, ItemFilter.of(Items.RAW_IRON), Direction.UP);
            context.setScreen(() -> null);

            open(context, world, start.east(4).south());
            move(context, OUTPUT, 2, 2);
            FrameShot.take(context, "port_double");
            drag(context, 0, 60);
            FrameShot.take(context, "port_double_above");
            drag(context, 60, 0);
            FrameShot.take(context, "port_double_turned");
            context.setScreen(() -> null);

            BlockPos input = start.east(9).south();
            open(context, world, input);
            move(context, INPUT, 2, 2);
            FrameShot.take(context, "port_input");
            click(context, INPUT, 88, 55);
            FrameShot.take(context, "port_input_top");
            check(world, input, 1, false, ItemFilter.NONE, Direction.UP);
            context.setScreen(() -> null);
        }
    }

    private static void check(TestSingleplayerContext world, BlockPos at, int take, boolean exact, ItemFilter filter, Direction access) {
        String now = world.getServer().computeOnServer(server -> {
            ServerLevel level = player(server).level();
            PortStore ports = PortStore.in(level);
            return ports.takeAt(at) + " " + ports.exactAt(at) + " " + items(BeltManager.get(level).filters().filter(ports.filterAt(at))) + " " + ports.accessAt(at);
        });
        String wanted = take + " " + exact + " " + items(filter) + " " + access.get3DDataValue();
        if (!now.equals(wanted)) {
            throw new AssertionError("The port should be " + wanted + ", but it is " + now);
        }
    }

    /** Without the slots' order. */
    private static String items(ItemFilter filter) {
        StringBuilder items = new StringBuilder();
        for (int slot = 0; slot < ItemFilter.SLOTS; slot++) {
            if (!filter.key(slot).isEmpty()) {
                items.append(filter.key(slot));
            }
        }
        return items.toString();
    }

    private static void open(ClientGameTestContext context, TestSingleplayerContext world, BlockPos at) {
        world.getServer().runCommand(String.format("tp @a %d %d %d 180 40", at.getX(), at.getY(), at.getZ() + 2));
        context.waitTicks(4);
        world.getServer().runOnServer(server -> CargoPortMenu.open(player(server), at, ModBlocks.CARGO_PORT.get().getName()));
        context.waitForScreen(CargoPortScreen.class);
        context.waitTicks(4);
    }

    private static void move(ClientGameTestContext context, int height, int x, int y) {
        double[] at = context.computeOnClient(minecraft -> {
            double scale = minecraft.getWindow().getGuiScale();
            int left = (minecraft.getWindow().getGuiScaledWidth() - WIDTH) / 2;
            int top = (minecraft.getWindow().getGuiScaledHeight() - height) / 2;
            return new double[] {(left + x + 0.5) * scale, (top + y + 0.5) * scale};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTicks(2);
    }

    private static void click(ClientGameTestContext context, int height, int x, int y) {
        move(context, height, x, y);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        // longer than a double click
        context.waitTicks(8);
    }

    /** From the left side of the picture. */
    private static void drag(ClientGameTestContext context, int x, int y) {
        move(context, OUTPUT, 12, 40);
        context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        move(context, OUTPUT, 12 + x, 40 + y);
        context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        move(context, OUTPUT, 2, 2);
    }

    private static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }

    /** A chest and a double chest with an output, a barrel with an input. */
    private static void place(ServerLevel level, BlockPos start) {
        BlockState chest = Blocks.CHEST.defaultBlockState();
        level.setBlockAndUpdate(start, chest);
        port(level, start.south(), Direction.SOUTH);
        BlockPos pair = start.east(4);
        level.setBlockAndUpdate(pair, chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
        level.setBlockAndUpdate(pair.east(), chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        port(level, pair.south(), Direction.SOUTH);
        level.setBlockAndUpdate(start.east(9), Blocks.BARREL.defaultBlockState());
        port(level, start.east(9).south(), Direction.NORTH);
    }

    /** On the south side of a store. */
    private static void port(ServerLevel level, BlockPos pos, Direction belt) {
        level.setBlockAndUpdate(pos, ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, belt)
                .setValue(BeltBlock.PORT, CargoPortSide.towards(Direction.NORTH)));
    }
}
