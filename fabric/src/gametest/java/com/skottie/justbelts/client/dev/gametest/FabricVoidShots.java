package com.skottie.justbelts.client.dev.gametest;

import java.util.List;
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
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Cargo voids: without a belt, fed from two sides, stopped, and between a junction, a lift and a belt that leads away. */
public final class FabricVoidShots implements FabricClientGameTest {
    private static final int SPACING = 9;

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            BlockPos first = world.getServer().computeOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                BlockPos start = player.blockPosition().offset(8, 1, 0);
                ServerLevel level = player.level();
                for (int row = 0; row < 4; row++) {
                    level.setBlockAndUpdate(start.east(row * SPACING), ModBlocks.CARGO_VOID.get().defaultBlockState());
                }
                for (int row = 1; row <= 2; row++) {
                    feed(level, start.east(row * SPACING), Direction.SOUTH);
                    feed(level, start.east(row * SPACING), Direction.EAST);
                }
                level.setBlockAndUpdate(start.east(2 * SPACING).below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
                neighbors(level, start.east(3 * SPACING));
                return start;
            });
            world.getServer().runCommand("gamemode spectator @a");
            context.runOnClient(minecraft -> minecraft.options.hideGui = true);
            for (String time : List.of("noon", "midnight")) {
                world.getServer().runCommand("time set " + time);
                // until the stopped lines stand
                context.waitTicks(200);
                String[] names = {"free", "fed", "stopped", "neighbors"};
                for (int row = 0; row < names.length; row++) {
                    Vec3 middle = Vec3.atCenterOf(first.east(row * SPACING));
                    shoot(context, world, "void_" + names[row] + "_" + time, middle, 1.7, 1.1, 2.1);
                    shoot(context, world, "void_" + names[row] + "_front_" + time, middle, 0.35, 0.55, 2);
                }
            }
            world.getServer().runCommand("time set noon");
            Vec3 fed = Vec3.atCenterOf(first.east(SPACING));
            view(context, world, fed.add(0.5, 0.6, 1.7), fed.add(0, -0.1, 0.4));
            for (int frame = 0; frame < 8; frame++) {
                FrameShot.take(context, "void_in_" + frame);
                context.waitTicks(3);
            }
            shoot(context, world, "void_neighbors_behind", Vec3.atCenterOf(first.east(3 * SPACING)), -1.7, 1.1, -2.1);
            // one side is fed, the other one free
            shoot(context, world, "void_stopped_beside", Vec3.atCenterOf(first.east(2 * SPACING)), -1.7, 1.1, 2.1);
            context.runOnClient(minecraft -> minecraft.options.hideGui = false);
        }
    }

    private static void shoot(ClientGameTestContext context, TestSingleplayerContext world, String name, Vec3 middle, double x, double y, double z) {
        view(context, world, middle.add(x, y, z), middle);
        FrameShot.take(context, name);
    }

    private static void view(ClientGameTestContext context, TestSingleplayerContext world, Vec3 eyes, Vec3 at) {
        float height = context.computeOnClient(minecraft -> minecraft.player.getEyeHeight());
        world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f", eyes.x, eyes.y - height, eyes.z));
        context.waitTicks(4);
        context.runOnClient(minecraft -> minecraft.player.lookAt(EntityAnchorArgument.Anchor.EYES, at));
        context.waitTicks(2);
    }

    private static BlockState belt(Direction way) {
        return ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, way);
    }

    /** A chest, a port and two belts to this side of the block. */
    private static void feed(ServerLevel level, BlockPos to, Direction side) {
        level.setBlockAndUpdate(to.relative(side), belt(side.getOpposite()));
        level.setBlockAndUpdate(to.relative(side, 2), belt(side.getOpposite()));
        BlockPos chest = to.relative(side, 4);
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        if (level.getBlockEntity(chest) instanceof ChestBlockEntity store) {
            for (int slot = 0; slot < store.getContainerSize(); slot++) {
                store.setItem(slot, new ItemStack(slot % 2 == 0 ? Items.OAK_LOG : Items.COPPER_INGOT, 64));
            }
        }
        level.setBlockAndUpdate(to.relative(side, 3), belt(side.getOpposite()).setValue(BeltBlock.PORT, CargoPortSide.towards(side)));
    }

    /** A junction to the south, a lift from below to the east, a belt that leads away to the north. */
    private static void neighbors(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos.south(), ModBlocks.CARGO_JUNCTION.get().defaultBlockState());
        feed(level, pos.south(), Direction.WEST);
        ModBlocks.CARGO_LIFT.get().place(level, pos.east().below(), Direction.WEST);
        ModBlocks.CARGO_LIFT.get().place(level, pos.east(), Direction.EAST);
        feed(level, pos.east().below(), Direction.EAST);
        level.setBlockAndUpdate(pos.north(), belt(Direction.NORTH));
    }
}
