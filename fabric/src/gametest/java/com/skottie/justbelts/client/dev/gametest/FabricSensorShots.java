package com.skottie.justbelts.client.dev.gametest;

import java.util.Locale;

import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.registry.ModBlocks;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Sensors on belts: without a package and with packages running by, each with and without a signal that stops the belt. */
public final class FabricSensorShots implements FabricClientGameTest {
    private static final int SPACING = 3;

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            BlockPos first = world.getServer().computeOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                BlockPos start = player.blockPosition().offset(8, 1, 0);
                ServerLevel level = player.level();
                line(level, start, false, false);
                line(level, start.east(SPACING), true, false);
                line(level, start.east(2 * SPACING), true, true);
                line(level, start.east(3 * SPACING), false, true);
                return start;
            });
            world.getServer().runCommand("time set noon");
            world.getServer().runCommand("gamemode spectator @a");
            context.runOnClient(minecraft -> minecraft.gui.hud.toggle());
            view(context, world, Vec3.atCenterOf(first).add(SPACING + 1, 2.2, 3.6), Vec3.atCenterOf(first).add(SPACING, -0.3, 0));
            // until the stopped line stands
            context.waitTicks(200);
            FrameShot.take(context, "sensor_row");
            view(context, world, Vec3.atCenterOf(first).add(1.1, 0.7, 1.2), Vec3.atCenterOf(first).add(0, -0.2, 0));
            FrameShot.take(context, "sensor_idle");
            view(context, world, Vec3.atCenterOf(first).add(SPACING + 1.1, 0.7, 1.2), Vec3.atCenterOf(first).add(SPACING, -0.2, 0));
            for (int frame = 0; frame < 6; frame++) {
                FrameShot.take(context, "sensor_runs_" + frame);
                context.waitTicks(3);
            }
            view(context, world, Vec3.atCenterOf(first).add(2 * SPACING + 1.1, 0.7, 1.2), Vec3.atCenterOf(first).add(2 * SPACING, -0.2, 0));
            FrameShot.take(context, "sensor_stopped");
            Vec3 empty = Vec3.atCenterOf(first).add(3 * SPACING, 0, 0);
            view(context, world, empty.add(1.1, 0.7, 1.2), empty.add(0, -0.2, 0));
            FrameShot.take(context, "sensor_stopped_empty");
            view(context, world, empty.add(1.2, -0.85, 0.8), empty.add(0.3, -0.25, 0));
            FrameShot.take(context, "sensor_stopped_below");
            // off lamps do not glow
            world.getServer().runCommand("time set midnight");
            view(context, world, Vec3.atCenterOf(first).add(SPACING + 1, 2.2, 3.6), Vec3.atCenterOf(first).add(SPACING, -0.3, 0));
            FrameShot.take(context, "sensor_night");
            world.getServer().runCommand("time set noon");
            view(context, world, Vec3.atCenterOf(first).add(1.0, -0.35, 0.3), Vec3.atCenterOf(first).add(0, -0.2, 0));
            FrameShot.take(context, "sensor_side");
            context.runOnClient(minecraft -> minecraft.gui.hud.toggle());
            // spectators see no outline
            world.getServer().runCommand("gamemode creative @a");
            world.getServer().runOnServer(server -> server.getPlayerList().getPlayers().getFirst().getAbilities().flying = true);
            world.getServer().runOnServer(server -> server.getPlayerList().getPlayers().getFirst().onUpdateAbilities());
            view(context, world, Vec3.atCenterOf(first).add(1.4, 0.9, 1.2), Vec3.atCenterOf(first).add(0.4, -0.2, 0));
            FrameShot.take(context, "sensor_outline");
        }
    }

    private static void view(ClientGameTestContext context, TestSingleplayerContext world, Vec3 eyes, Vec3 at) {
        float height = context.computeOnClient(minecraft -> minecraft.player.getEyeHeight());
        world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f", eyes.x, eyes.y - height, eyes.z));
        context.waitTicks(4);
        context.runOnClient(minecraft -> minecraft.player.lookAt(EntityAnchorArgument.Anchor.EYES, at));
        context.waitTicks(2);
    }

    /** Seven belts to the north with a sensor in the middle and a comparator beside it. */
    private static void line(ServerLevel level, BlockPos pos, boolean fed, boolean stopped) {
        BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.NORTH);
        for (int step = -3; step <= 3; step++) {
            level.setBlockAndUpdate(pos.north(step), step == 0 ? belt.setValue(BeltBlock.PORT, CargoPortSide.SENSOR) : belt);
        }
        level.setBlockAndUpdate(pos.west().below(), Blocks.SMOOTH_STONE.defaultBlockState());
        level.setBlockAndUpdate(pos.west(), Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, Direction.EAST));
        if (stopped) {
            level.setBlockAndUpdate(pos.below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        }
        level.setBlockAndUpdate(pos.north(4), ModBlocks.CARGO_VOID.get().defaultBlockState());
        BlockPos chest = pos.south(5);
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        if (fed && level.getBlockEntity(chest) instanceof ChestBlockEntity store) {
            for (int slot = 0; slot < store.getContainerSize(); slot++) {
                store.setItem(slot, new ItemStack(slot % 2 == 0 ? Items.OAK_LOG : Items.COPPER_BLOCK.weathering().unaffected(), 64));
            }
        }
        level.setBlockAndUpdate(pos.south(4), belt.setValue(BeltBlock.PORT, CargoPortSide.towards(Direction.SOUTH)));
    }
}
