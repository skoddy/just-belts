package com.skottie.justbelts.client.dev;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.dev.TestWorldGenerator;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Client part of {@code ./gradlew generateTestWorld}: creates the world, waits until the rules are applied ({@link
 * TestWorldGenerator}) and quits.
 */
public final class TestWorldGeneratorClient {
    private static final int TICKS_IN_WORLD_BEFORE_QUIT = 40;

    private static Stage stage = Stage.WAITING_FOR_RESOURCES;
    private static int ticksInWorld;

    private TestWorldGeneratorClient() {
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        String worldName = TestWorldGenerator.requestedWorldName();
        if (worldName == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        switch (stage) {
            case WAITING_FOR_RESOURCES -> {
                if (minecraft.gui.overlay() != null || minecraft.level != null) {
                    return;
                }
                if (minecraft.getLevelSource().levelExists(worldName)) {
                    JustBelts.LOGGER.error("Test world '{}' already exists in this game directory, not overwriting it", worldName);
                    stage = Stage.DONE;
                    minecraft.stop();
                    return;
                }
                JustBelts.LOGGER.info("Generating test world '{}'", worldName);
                stage = Stage.IN_WORLD;
                minecraft.createWorldOpenFlows().createFreshLevel(
                        worldName,
                        TestWorldGenerator.levelSettings(worldName),
                        TestWorldGenerator.worldOptions(),
                        TestWorldGenerator::dimensions,
                        new TitleScreen());
            }
            case IN_WORLD -> {
                if (minecraft.player != null && ++ticksInWorld >= TICKS_IN_WORLD_BEFORE_QUIT) {
                    JustBelts.LOGGER.info("Test world '{}' generated, quitting", worldName);
                    stage = Stage.DONE;
                    minecraft.stop();
                }
            }
            case DONE -> {
            }
        }
    }

    private enum Stage {
        WAITING_FOR_RESOURCES,
        IN_WORLD,
        DONE
    }
}
