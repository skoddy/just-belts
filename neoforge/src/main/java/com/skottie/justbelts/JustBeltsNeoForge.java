package com.skottie.justbelts;

import com.skottie.justbelts.config.ServerConfig;
import com.skottie.justbelts.conveyor.BeltNamesPayload;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.ConveyorInteraction;
import com.skottie.justbelts.conveyor.SplitterFiltersPayload;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.ModRegistries;
import com.skottie.justbelts.registry.NeoForgePayloads;
import com.skottie.justbelts.registry.NeoForgeRegistrar;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.TriState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** NeoForge entry point. Forwards NeoForge events to the common hooks. */
@Mod(JustBelts.MODID)
public class JustBeltsNeoForge {
    public JustBeltsNeoForge(IEventBus modEventBus, ModContainer modContainer) {
        ModRegistries.init();
        NeoForgeRegistrar.attach(modEventBus);
        modContainer.registerConfig(ModConfig.Type.SERVER, ServerConfig.SPEC);
        modEventBus.addListener(NeoForgePayloads::register);
        // belts first, ports depend on them
        BeltManager.stores(BeltStore.KEY, PortStore.KEY);
        NeoForge.EVENT_BUS.addListener(JustBeltsNeoForge::onLevelTick);
        NeoForge.EVENT_BUS.addListener(JustBeltsNeoForge::onChunkLoad);
        NeoForge.EVENT_BUS.addListener(JustBeltsNeoForge::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(JustBeltsNeoForge::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(JustBeltsNeoForge::onPlayerChangedDimension);
        NeoForge.EVENT_BUS.addListener(JustBeltsNeoForge::onPlayerRespawn);
        NeoForge.EVENT_BUS.addListener(JustBeltsNeoForge::onChunkSent);
        NeoForge.EVENT_BUS.addListener(JustBeltsNeoForge::onRightClickBlock);
    }

    private static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) {
            BeltManager.onLevelTick(level);
        }
    }

    private static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) {
            BeltManager.onChunkLoad(level, event.getChunk().getPos());
        }
    }

    private static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            BeltManager.onLevelUnload(level);
        }
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BeltNamesPayload.sendAll(player);
        }
    }

    private static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BeltNamesPayload.sendAll(player);
        }
    }

    /** A respawn can change the level without a dimension change event, and item ids are per level. */
    private static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BeltNamesPayload.sendAll(player);
        }
    }

    private static void onChunkSent(ChunkWatchEvent.Sent event) {
        SplitterFiltersPayload.chunkSent(event.getPlayer(), event.getLevel(), event.getPos());
    }

    /** Skips the block's interaction but still uses the item ({@link ConveyorInteraction}). */
    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (ConveyorInteraction.skipsBlockUse(event.getItemStack())) {
            event.setUseBlock(TriState.FALSE);
        }
    }
}
