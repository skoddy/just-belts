package com.skottie.justbelts.client.dev;

import java.util.ArrayList;
import java.util.List;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.ItemTooltips;
import com.skottie.justbelts.client.tooltip.TooltipParts;
import com.skottie.justbelts.dev.DevEnvironment;
import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.registry.ModItems;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Places test structures one after another and takes a screenshot of each. Run with {@code ./gradlew runTest
 * -PstructureTour=all} or a comma-separated list of {@link TestStructures#ALL}, saved as {@code
 * run/screenshots/tour_<name>.png}. Also logs all item names and tooltips. After {@code all}
 * come the screens ({@link GuiShot}). Dev only.
 */
public final class StructureTour {
    private static final String WHICH = System.getProperty("justbelts.dev.structureTour", "");
    /**
     * Additional view per structure, {@code -PstructureTourView=dx,dy,dz,yaw,pitch} relative to the player's position.
     */
    private static final double[] VIEW_AT = view(System.getProperty("justbelts.dev.structureTourView", ""));
    /** Additional frames of that view, {@code -PstructureTourBurst=<frames>}, for animations. */
    private static final int BURST = Integer.getInteger("justbelts.dev.structureTourBurst", 0);
    private static final int BURST_EVERY = 2;
    /** {@code -PstructureTourTime=midnight} shows emissive parts. */
    private static final String TIME = System.getProperty("justbelts.dev.structureTourTime", "noon");
    /** {@code -PstructureTourMode=creative} shows block outlines, which spectators do not see. */
    private static final boolean CREATIVE = System.getProperty("justbelts.dev.structureTourMode", "spectator").equals("creative");
    static final boolean ACTIVE = !WHICH.isBlank() && DevEnvironment.isActive();
    /** Gives chunks and player time to load. */
    private static final int START = 80;
    /** Ticks before the screenshot. */
    private static final int RUN = 240;
    /** Ticks per structure. */
    private static final int STEP = RUN + 40 + BURST * BURST_EVERY;
    /** Blocks between structures. */
    private static final int SPACING = 48;
    /** The superflat floor is at y = -61. */
    private static final int GROUND = -60;

    private static final List<String> NAMES = new ArrayList<>();
    private static int ticks;
    private static boolean done;

    private StructureTour() {
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!ACTIVE || done || minecraft.level == null || minecraft.player == null) {
            return;
        }
        if (NAMES.isEmpty()) {
            NAMES.addAll(WHICH.equals("all") ? TestStructures.ALL.keySet().stream().sorted().toList() : List.of(WHICH.split(",")));
        }
        int tick = ticks++;
        if (tick == 0) {
            // keep running without focus
            minecraft.options.pauseOnLostFocus = false;
            // spectators do not fall and have no hotbar
            minecraft.player.connection.sendCommand("gamemode " + (CREATIVE ? "creative" : "spectator"));
            // the test world itself is at midnight
            minecraft.player.connection.sendCommand("time set " + TIME);
        }
        if (CREATIVE && !minecraft.player.getAbilities().flying) {
            minecraft.player.getAbilities().flying = true;
            minecraft.player.onUpdateAbilities();
        }
        if (tick == START) {
            logTooltips();
        }
        if (tick < START) {
            return;
        }
        int index = (tick - START) / STEP;
        int phase = (tick - START) % STEP;
        if (index >= NAMES.size()) {
            JustBelts.LOGGER.info("[tour] done, {} structures", NAMES.size());
            done = true;
            if (WHICH.equals("all")) {
                GuiShot.start();
            } else {
                minecraft.stop();
            }
            return;
        }
        String name = NAMES.get(index);
        int x = slot(name) * SPACING;
        if (phase == 0) {
            // facing east, the structure is placed four blocks ahead
            minecraft.player.connection.sendCommand("tp @s " + x + " " + GROUND + " 0 -90 0");
        } else if (phase == 10) {
            minecraft.player.connection.sendCommand("justbelts-test place " + name);
        } else if (phase == 20) {
            // overview from above
            minecraft.player.connection.sendCommand("tp @s " + (x + 2) + " " + (GROUND + 7) + " -5 -50 42");
        } else if (phase == RUN) {
            Screenshot.grab(minecraft.gameDirectory, "tour_" + name + ".png", minecraft.gameRenderer.mainRenderTarget(), 1,
                    message -> JustBelts.LOGGER.info("[tour] {}: {}", name, message.getString()));
        } else if (phase == RUN + 5 && VIEW_AT != null) {
            // relative to the block center, tp only centers whole numbers
            minecraft.player.connection.sendCommand("tp @s " + (x + 0.5 + VIEW_AT[0]) + " " + (GROUND + VIEW_AT[1]) + " " + (0.5 + VIEW_AT[2])
                    + " " + VIEW_AT[3] + " " + VIEW_AT[4]);
        } else if (phase == RUN + 30 && VIEW_AT != null) {
            Screenshot.grab(minecraft.gameDirectory, "tour_" + name + "_view.png", minecraft.gameRenderer.mainRenderTarget(), 1,
                    message -> JustBelts.LOGGER.info("[tour] {} view: {}", name, message.getString()));
        } else if (VIEW_AT != null && phase > RUN + 30 && phase <= RUN + 30 + BURST * BURST_EVERY && (phase - RUN - 30) % BURST_EVERY == 0) {
            int shot = (phase - RUN - 30) / BURST_EVERY;
            Screenshot.grab(minecraft.gameDirectory, "tour_" + name + "_view_" + shot + ".png", minecraft.gameRenderer.mainRenderTarget(), 1,
                    message -> JustBelts.LOGGER.info("[tour] {} view {}: {}", name, shot, message.getString()));
        }
    }

    /** Fixed position per structure, so a partial tour does not place them on top of older ones. */
    private static int slot(String name) {
        int slot = TestStructures.ALL.keySet().stream().sorted().toList().indexOf(name);
        return Math.max(slot, 0);
    }

    /** Null if the option is missing or invalid. */
    private static double[] view(String value) {
        if (value.isBlank()) {
            return null;
        }
        String[] parts = value.split(",");
        try {
            if (parts.length == 5) {
                double[] view = new double[5];
                for (int i = 0; i < 5; i++) {
                    view[i] = Double.parseDouble(parts[i].trim());
                }
                return view;
            }
        } catch (NumberFormatException e) {
            // logged below
        }
        JustBelts.LOGGER.warn("[tour] structureTourView is not dx,dy,dz,yaw,pitch: {}", value);
        return null;
    }

    private static void logTooltips() {
        for (var item : ModItems.ITEMS.entries()) {
            Component name = item.get().getDefaultInstance().getHoverName();
            JustBelts.LOGGER.info("[tour] name {}: {} {}", item.id().getPath(), name.getString(), name.getStyle().getColor());
            for (boolean withControls : new boolean[] {false, true}) {
                for (var part : ItemTooltips.parts(item.get().getDefaultInstance(), name, withControls)) {
                    if (part instanceof TooltipParts.Described line) {
                        JustBelts.LOGGER.info("[tour] tooltip {}{}: {}", item.id().getPath(), withControls ? " (shift)" : "", line.describe());
                    }
                }
            }
        }
    }
}
