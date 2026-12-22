package com.skottie.justbelts.client.dev;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.dev.DevEnvironment;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Takes screenshots of the world as the player left it. Run with {@code ./gradlew runTest -PviewShot=here}, optionally
 * with more positions as {@code here;x,y,z,yaw,pitch;...}. Saved as {@code run/screenshots/view_<n>.png}. {@code
 * -PviewShotBurst=<frames>} adds more frames per position. Dev only. Moves the player back afterwards.
 */
public final class ViewShot {
    private static final String VIEWS = System.getProperty("justbelts.dev.viewShot", "");
    private static final boolean ACTIVE = !VIEWS.isBlank() && DevEnvironment.isActive();
    /** Gives chunks and belts time to load. */
    private static final int START = 100;
    /** Ticks per position. */
    private static final int BURST = Integer.getInteger("justbelts.dev.viewShotBurst", 0);
    private static final int BURST_EVERY = 2;
    private static final int SHOT_AT = 35;
    private static final int STEP = SHOT_AT + 5 + BURST * BURST_EVERY;

    private static final List<double[]> SPOTS = new ArrayList<>();
    private static int ticks;
    private static double[] home;
    private static GameType mode;

    private ViewShot() {
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!ACTIVE || minecraft.level == null || minecraft.player == null) {
            return;
        }
        int tick = ticks++;
        if (tick == 0) {
            minecraft.options.pauseOnLostFocus = false;
            home = new double[] {minecraft.player.getX(), minecraft.player.getY(), minecraft.player.getZ(), minecraft.player.getYRot(),
                    minecraft.player.getXRot()};
            mode = minecraft.gameMode.getPlayerMode();
            for (String spot : VIEWS.split(";")) {
                SPOTS.add(spot.trim().equalsIgnoreCase("here") ? home : parse(spot));
            }
            JustBelts.LOGGER.info("[view shot] standing at {} {} {} yaw {} pitch {}, {} shots", home[0], home[1], home[2], home[3], home[4],
                    SPOTS.size());
            return;
        }
        if (tick == START - 1 && minecraft.hitResult instanceof BlockHitResult aimed) {
            JustBelts.LOGGER.info("[view shot] aiming at {} ({})", aimed.getBlockPos().toShortString(),
                    minecraft.level.getBlockState(aimed.getBlockPos()));
        }
        int shot = (tick - START) / STEP;
        int phase = (tick - START) % STEP;
        if (tick < START || shot > SPOTS.size()) {
            return;
        }
        if (shot == SPOTS.size()) {
            if (phase == 0) {
                teleport(minecraft, home);
                minecraft.player.connection.sendCommand("gamemode " + mode.getName());
            } else if (phase == 10) {
                minecraft.stop();
            }
            return;
        }
        double[] spot = SPOTS.get(shot);
        if (phase == 0 && spot != null) {
            if (spot != home) {
                minecraft.player.connection.sendCommand("gamemode spectator");
            }
            teleport(minecraft, spot);
        } else if (phase >= SHOT_AT && (phase - SHOT_AT) % BURST_EVERY == 0 && (phase - SHOT_AT) / BURST_EVERY <= BURST && spot != null) {
            int frame = (phase - SHOT_AT) / BURST_EVERY;
            String name = "view_" + shot + (frame == 0 ? "" : "_" + frame) + ".png";
            Screenshot.grab(minecraft.gameDirectory, name, minecraft.gameRenderer.mainRenderTarget(), 1,
                    message -> JustBelts.LOGGER.info("[view shot] {}", message.getString()));
        }
    }

    private static void teleport(Minecraft minecraft, double[] spot) {
        minecraft.player.connection.sendCommand(String.format(Locale.ROOT, "tp @s %.3f %.3f %.3f %.2f %.2f", spot[0], spot[1], spot[2], spot[3],
                spot[4]));
    }

    private static double[] parse(String spot) {
        String[] parts = spot.split(",");
        if (parts.length != 5) {
            JustBelts.LOGGER.warn("[view shot] not x,y,z,yaw,pitch: {}", spot);
            return null;
        }
        double[] view = new double[5];
        for (int i = 0; i < 5; i++) {
            view[i] = Double.parseDouble(parts[i].trim());
        }
        return view;
    }
}
