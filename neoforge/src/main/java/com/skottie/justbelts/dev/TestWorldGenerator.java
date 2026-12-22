package com.skottie.justbelts.dev;

import java.util.List;

import com.skottie.justbelts.JustBelts;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.clock.ClockTimeMarkers;
import net.minecraft.world.clock.ServerClockManager;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * Settings of the "devtest" world, created by {@code ./gradlew generateTestWorld}. The client part is in {@code
 * client.dev.TestWorldGeneratorClient}. {@value #PROPERTY} contains the world name.
 */
public final class TestWorldGenerator {
    public static final String PROPERTY = "justbelts.dev.generateTestWorld";

    // fixed for reproducibility, superflat ignores it
    private static final long SEED = 260_300L;

    private TestWorldGenerator() {
    }

    /** Null if no test world should be generated. */
    public static String requestedWorldName() {
        if (!DevEnvironment.isActive()) {
            return null;
        }
        String name = System.getProperty(PROPERTY);
        return name == null || name.isBlank() ? null : name;
    }

    public static LevelSettings levelSettings(String worldName) {
        return new LevelSettings(
                worldName,
                GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false),
                true,
                WorldDataConfiguration.DEFAULT);
    }

    public static WorldOptions worldOptions() {
        return new WorldOptions(SEED, false, false);
    }

    /** Superflat with a smooth stone floor. The surface is at y = -61, as in the vanilla preset. */
    public static WorldDimensions dimensions(HolderLookup.Provider registries) {
        WorldDimensions flat = registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value()
                .createWorldDimensions();
        FlatLevelGeneratorSettings vanilla = ((FlatLevelSource) flat.overworld()).settings();
        FlatLevelGeneratorSettings floor = vanilla.withBiomeAndLayers(
                List.of(new FlatLayerInfo(1, Blocks.BEDROCK), new FlatLayerInfo(3, Blocks.SMOOTH_STONE)),
                vanilla.structureOverrides(),
                vanilla.getBiome());
        return flat.replaceOverworldGenerator(registries, new FlatLevelSource(floor));
    }

    static void onServerStarted(ServerStartedEvent event) {
        if (requestedWorldName() != null) {
            applyWorldRules(event.getServer());
        }
    }

    /** Midnight, no weather, no mob spawning. */
    private static void applyWorldRules(MinecraftServer server) {
        GameRules rules = server.getGameRules();
        rules.set(GameRules.ADVANCE_TIME, false, server);
        rules.set(GameRules.ADVANCE_WEATHER, false, server);
        rules.set(GameRules.SPAWN_MOBS, false, server);
        rules.set(GameRules.SPAWN_MONSTERS, false, server);
        rules.set(GameRules.SPAWN_PATROLS, false, server);
        rules.set(GameRules.SPAWN_PHANTOMS, false, server);
        rules.set(GameRules.SPAWN_WANDERING_TRADERS, false, server);
        rules.set(GameRules.SPAWN_WARDENS, false, server);

        ServerClockManager.MoveResult time = server.clockManager()
                .moveToTimeMarker(server.registryAccess().getOrThrow(WorldClocks.OVERWORLD), ClockTimeMarkers.MIDNIGHT);
        server.setWeatherParameters(0, 0, false, false);

        JustBelts.LOGGER.info("Test world rules applied (time: {})", time);
    }
}
