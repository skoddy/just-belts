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
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Lifts with packages: the shaft, its ends in the hatches and the trays from all sides, open to the north and to the east. */
public final class FabricLiftShots implements FabricClientGameTest {
    private static final int HEIGHT = 5;

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            BlockPos first = world.getServer().computeOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                BlockPos start = player.blockPosition().offset(12, 1, 0);
                lift(player.level(), start, Direction.NORTH);
                lift(player.level(), start.east(8), Direction.EAST);
                return start;
            });
            world.getServer().runCommand("time set noon");
            world.getServer().runCommand("gamemode spectator @a");
            context.runOnClient(minecraft -> minecraft.gui.hud.toggle());
            context.waitTicks(300);
            Vec3 lift = Vec3.atBottomCenterOf(first);
            shot(context, world, "front", lift.add(2.6, 3.4, -4), lift.add(0, 2.5, 0));
            shot(context, world, "low_hatch", lift.add(0.9, 2.1, -1.5), lift.add(0, 1.1, 0));
            shot(context, world, "high_hatch", lift.add(0.9, 2.7, -1.6), lift.add(0, 3.8, 0));
            shot(context, world, "side", lift.add(3, 2.5, 0.1), lift.add(0, 2.5, 0));
            shot(context, world, "back", lift.add(-1.4, 3, 2.4), lift.add(0, 2.4, 0));
            for (int frame = 0; frame < 4; frame++) {
                shot(context, world, "moves_" + frame, lift.add(0.8, 3, -1.9), lift.add(0, 2.5, 0));
            }
            Vec3 other = Vec3.atBottomCenterOf(first.east(8));
            shot(context, world, "east", other.add(4, 3.4, 2.6), other.add(0, 2.5, 0));
            world.getServer().runCommand("time set midnight");
            shot(context, world, "night", lift.add(2.6, 3.4, -4), lift.add(0, 2.5, 0));
            context.runOnClient(minecraft -> minecraft.gui.hud.toggle());
        }
    }

    private static void shot(ClientGameTestContext context, TestSingleplayerContext world, String name, Vec3 eyes, Vec3 at) {
        float height = context.computeOnClient(minecraft -> minecraft.player.getEyeHeight());
        world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f", eyes.x, eyes.y - height, eyes.z));
        context.waitTicks(4);
        context.runOnClient(minecraft -> minecraft.player.lookAt(EntityAnchorArgument.Anchor.EYES, at));
        context.waitTicks(3);
        FrameShot.take(context, "lift_" + name);
    }

    /** Up, open to this side, where a chest feeds it. The packages leave at the back, into a void. */
    private static void lift(ServerLevel level, BlockPos bottom, Direction front) {
        for (int height = 0; height < HEIGHT; height++) {
            ModBlocks.CARGO_LIFT.get().place(level, bottom.above(height), height == HEIGHT - 1 ? front : front.getOpposite());
        }
        BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, front.getOpposite());
        BlockPos top = bottom.above(HEIGHT - 1).relative(front.getOpposite());
        level.setBlockAndUpdate(top, belt);
        level.setBlockAndUpdate(top.relative(front.getOpposite()), ModBlocks.CARGO_VOID.get().defaultBlockState());
        level.setBlockAndUpdate(bottom.relative(front, 3), Blocks.CHEST.defaultBlockState());
        if (level.getBlockEntity(bottom.relative(front, 3)) instanceof ChestBlockEntity chest) {
            for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                chest.setItem(slot, new ItemStack(slot % 3 == 0 ? Items.OAK_LOG : slot % 3 == 1 ? Items.COPPER_INGOT : Items.BONE_BLOCK, slot % 2 == 0 ? 64 : 1));
            }
        }
        level.setBlockAndUpdate(bottom.relative(front), belt);
        level.setBlockAndUpdate(bottom.relative(front, 2), belt.setValue(BeltBlock.PORT, CargoPortSide.towards(front)));
    }
}
