package com.skottie.justbelts.client.dev.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.CargoShredderBlock;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.registry.ModBlocks;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Cargo shredders: screenshots of packages going in, stopped with a queue, and right at a junction, and their hum. */
public final class FabricShredderShots implements FabricClientGameTest {
    private static final int SPACING = 3;

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            BlockPos first = world.getServer().computeOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                BlockPos start = player.blockPosition().offset(8, 1, 0);
                ServerLevel level = player.level();
                feed(level, start, Items.IRON_INGOT);
                feed(level, start.east(SPACING), Items.COBBLESTONE);
                level.setBlockAndUpdate(start.east(SPACING).above(), Blocks.REDSTONE_BLOCK.defaultBlockState());
                feed(level, start.east(2 * SPACING), Items.OAK_LOG);
                level.setBlockAndUpdate(start.east(2 * SPACING), ModBlocks.CARGO_JUNCTION.get().defaultBlockState());
                shredder(level, start.east(2 * SPACING).west(), Direction.EAST);
                shredder(level, start.east(3 * SPACING), Direction.SOUTH);
                return start;
            });
            world.getServer().runCommand("time set noon");
            world.getServer().runCommand("gamemode spectator @a");
            context.runOnClient(minecraft -> minecraft.gui.hud.toggle());
            view(context, world, Vec3.atCenterOf(first).add(4.5, 2.5, 6), Vec3.atCenterOf(first).add(4.5, -0.3, 0));
            // until the stopped line stands
            context.waitTicks(200);
            FrameShot.take(context, "shredder_row");
            view(context, world, Vec3.atCenterOf(first).add(0.7, 0.7, 1.9), Vec3.atCenterOf(first).add(0, 0, 0.3));
            for (int frame = 0; frame < 6; frame++) {
                FrameShot.take(context, "shredder_in_" + frame);
                context.waitTicks(3);
            }
            view(context, world, Vec3.atCenterOf(first).add(SPACING + 0.7, 0.7, 1.9), Vec3.atCenterOf(first).add(SPACING, 0, 0.3));
            FrameShot.take(context, "shredder_stopped");
            view(context, world, Vec3.atCenterOf(first).add(3 * SPACING + 0.7, 0.7, 1.9), Vec3.atCenterOf(first).add(3 * SPACING, 0, 0.3));
            FrameShot.take(context, "shredder_empty");
            // the rollers stand still without a belt
            context.waitTicks(5);
            FrameShot.take(context, "shredder_empty_later");
            context.runOnClient(minecraft -> minecraft.gui.hud.toggle());
            hum(context, world, first);
        }
    }

    /** Heard near a turning shredder, silent a few blocks away and once a signal stops them all. */
    private static void hum(ClientGameTestContext context, TestSingleplayerContext world, BlockPos first) {
        List<SoundInstance> started = new ArrayList<>();
        SoundEventListener listener = (sound, event, range, loaded) -> {
            // a sound that goes on is reported again and again for its subtitle
            if (!started.contains(sound) && sound.getIdentifier().equals(CargoShredderBlock.TURNING.location())) {
                started.add(sound);
            }
        };
        Vec3 near = Vec3.atCenterOf(first).add(0, 1, 2);
        view(context, world, near.add(0, 6, 0), near);
        context.waitTicks(40);
        context.runOnClient(minecraft -> minecraft.getSoundManager().addListener(listener));
        context.waitTicks(20);
        check(started.isEmpty(), "a shredder is heard from 8 blocks away");
        view(context, world, near, Vec3.atCenterOf(first));
        context.waitTicks(40);
        check(started.size() == 1, "the hum started " + started.size() + " times instead of once");
        SoundInstance hum = started.getFirst();
        check(context.computeOnClient(minecraft -> minecraft.getSoundManager().isActive(hum)), "the hum does not go on");
        check(hum.getVolume() > 0.11F && hum.getVolume() < 0.13F, "the hum has volume " + hum.getVolume());
        check(new Vec3(hum.getX(), hum.getY(), hum.getZ()).distanceTo(Vec3.atCenterOf(first)) < 0.1, "the hum is not at the nearest shredder");
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.getPlayerList().getPlayers().getFirst().level();
            level.setBlockAndUpdate(first.above(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(first.east(2 * SPACING).west().above(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        });
        context.waitTicks(60);
        check(!context.computeOnClient(minecraft -> minecraft.getSoundManager().isActive(hum)), "a stopped shredder hums");
        check(started.size() == 1, "a stopped shredder starts to hum");
        context.runOnClient(minecraft -> minecraft.getSoundManager().removeListener(listener));
    }

    private static void check(boolean holds, String otherwise) {
        if (!holds) {
            throw new AssertionError(otherwise);
        }
    }

    private static void view(ClientGameTestContext context, TestSingleplayerContext world, Vec3 eyes, Vec3 at) {
        float height = context.computeOnClient(minecraft -> minecraft.player.getEyeHeight());
        world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f", eyes.x, eyes.y - height, eyes.z));
        context.waitTicks(4);
        context.runOnClient(minecraft -> minecraft.player.lookAt(EntityAnchorArgument.Anchor.EYES, at));
        context.waitTicks(2);
    }

    private static void shredder(ServerLevel level, BlockPos pos, Direction mouth) {
        level.setBlockAndUpdate(pos, ModBlocks.CARGO_SHREDDER.get().defaultBlockState().setValue(CargoShredderBlock.FACING, mouth));
    }

    /** A shredder with a chest, a port and two belts in front of it. */
    private static void feed(ServerLevel level, BlockPos pos, Item item) {
        shredder(level, pos, Direction.SOUTH);
        BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.NORTH);
        level.setBlockAndUpdate(pos.south(), belt);
        level.setBlockAndUpdate(pos.south(2), belt);
        BlockPos chest = pos.south(4);
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        if (level.getBlockEntity(chest) instanceof ChestBlockEntity store) {
            for (int slot = 0; slot < store.getContainerSize(); slot++) {
                store.setItem(slot, new ItemStack(item, 64));
            }
        }
        level.setBlockAndUpdate(pos.south(3), belt.setValue(BeltBlock.PORT, CargoPortSide.towards(Direction.SOUTH)));
    }
}
