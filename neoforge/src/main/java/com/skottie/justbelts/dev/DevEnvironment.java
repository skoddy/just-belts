package com.skottie.justbelts.dev;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.dev.creative.CreativeBlocks;
import com.skottie.justbelts.dev.gametest.ModGameTests;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;

/** Dev tools. A separate mod entry point that is not part of the release jar. */
@Mod(JustBelts.MODID)
public final class DevEnvironment {
    public DevEnvironment(IEventBus modEventBus) {
        if (isActive()) {
            init(modEventBus);
        }
    }

    public static boolean isActive() {
        return !FMLEnvironment.isProduction();
    }

    private static void init(IEventBus modEventBus) {
        NeoForge.EVENT_BUS.addListener(TestWorldGenerator::onServerStarted);
        NeoForge.EVENT_BUS.addListener(MemoryProbe::onServerStarted);
        NeoForge.EVENT_BUS.addListener(TestStructureCommand::register);
        NeoForge.EVENT_BUS.addListener(DevCommand::register);
        NeoForge.EVENT_BUS.addListener(BeltBench::onTickStart);
        NeoForge.EVENT_BUS.addListener(BeltBench::onTickEnd);
        CreativeBlocks.register(modEventBus);
        ModGameTests.register(modEventBus);
    }
}
