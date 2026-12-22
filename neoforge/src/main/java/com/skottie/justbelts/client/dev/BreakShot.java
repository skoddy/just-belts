package com.skottie.justbelts.client.dev;

import java.util.List;
import java.util.Locale;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.dev.DevEnvironment;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Takes screenshots of the break particles of each block. Run with {@code ./gradlew runTest -PbreakShot=true}, saved as
 * {@code run/screenshots/break_<n>.png}. Dev only. Needs air three blocks in front of the player.
 */
public final class BreakShot {
    private static final boolean ACTIVE = Boolean.getBoolean("justbelts.dev.breakShot") && DevEnvironment.isActive();
    /** In ticks. */
    private static final int START = 100;
    /** In ticks. */
    private static final int STEP = 30;
    private static final int BREAK = 10;
    private static final int SHOT = BREAK + 3;
    private static final List<String> BLOCKS = List.of("splitter", "merger", "filter_splitter", "cargo_lift", "cargo_port",
            "simple_belt", "rapid_belt");

    private static int ticks;
    private static BlockPos spot;
    private static float[] look;

    private BreakShot() {
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!ACTIVE || minecraft.level == null || minecraft.player == null) {
            return;
        }
        int tick = ticks++ - START;
        if (tick < 0) {
            return;
        }
        if (tick == 0) {
            look = new float[] {minecraft.player.getYRot(), minecraft.player.getXRot()};
            Direction facing = minecraft.player.getDirection();
            spot = minecraft.player.blockPosition().relative(facing, 3).above();
            if (!minecraft.level.getBlockState(spot).isAir()) {
                JustBelts.LOGGER.warn("[break shot] {} is not air, nothing broken", spot);
                minecraft.stop();
                return;
            }
            command(minecraft, String.format(Locale.ROOT, "tp @s ~ ~ ~ %.2f 5", facing.toYRot()));
            hud(minecraft, true);
        }
        int block = tick / STEP;
        int phase = tick % STEP;
        if (block < BLOCKS.size()) {
            String at = spot.getX() + " " + spot.getY() + " " + spot.getZ();
            if (phase == 0) {
                command(minecraft, "setblock " + at + " " + JustBelts.MODID + ":" + BLOCKS.get(block));
            } else if (phase == BREAK) {
                command(minecraft, "setblock " + at + " air destroy");
            } else if (phase == SHOT) {
                Screenshot.grab(minecraft.gameDirectory, "break_" + block + ".png", minecraft.gameRenderer.mainRenderTarget(), 1,
                        message -> JustBelts.LOGGER.info("[break shot] {} {}", BLOCKS.get(block), message.getString()));
            } else if (phase == SHOT + 5) {
                command(minecraft, "kill @e[type=item,distance=..8]");
            }
            return;
        }
        int end = tick - BLOCKS.size() * STEP;
        if (end == 0) {
            hud(minecraft, false);
            command(minecraft, String.format(Locale.ROOT, "tp @s ~ ~ ~ %.2f %.2f", look[0], look[1]));
        } else if (end == 10) {
            minecraft.stop();
        }
    }

    /** Same as F1. {@code Hud} only has a toggle. */
    private static void hud(Minecraft minecraft, boolean hidden) {
        if (minecraft.gui.hud.isHidden() != hidden) {
            minecraft.gui.hud.toggle();
        }
    }

    private static void command(Minecraft minecraft, String command) {
        minecraft.player.connection.sendCommand(command);
    }
}
