package com.skottie.justbelts.client.dev;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.conveyor.BeltRenderer;
import com.skottie.justbelts.dev.DevEnvironment;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;

/** Client dev tools. A separate mod entry point that is not part of the release jar. */
@Mod(value = JustBelts.MODID, dist = Dist.CLIENT)
public final class DevClient {
    public DevClient(IEventBus modEventBus) {
        if (!DevEnvironment.isActive()) {
            return;
        }
        NeoForge.EVENT_BUS.addListener(FreezeWatch::onFrame);
        NeoForge.EVENT_BUS.addListener(FreezeWatch::onClientTick);
        NeoForge.EVENT_BUS.addListener(FreeMouse::onClientTick);
        NeoForge.EVENT_BUS.addListener(BeltStats::onClientTick);
        NeoForge.EVENT_BUS.addListener(BeltStats::onRenderGui);
        NeoForge.EVENT_BUS.addListener(BeltTrace::onClientTick);
        if (BeltTrace.ACTIVE) {
            BeltRenderer.watch(BeltTrace.PROBE);
        }
        NeoForge.EVENT_BUS.addListener(TestWorldGeneratorClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(StructureTour::onClientTick);
        NeoForge.EVENT_BUS.addListener(AoCacheCheck::onClientTick);
        NeoForge.EVENT_BUS.addListener(ViewShot::onClientTick);
        NeoForge.EVENT_BUS.addListener(ItemShot::onClientTick);
        NeoForge.EVENT_BUS.addListener(BreakShot::onClientTick);
        NeoForge.EVENT_BUS.addListener(JadeShot::onClientTick);
        NeoForge.EVENT_BUS.addListener(GuiShot::onClientTick);
    }
}
