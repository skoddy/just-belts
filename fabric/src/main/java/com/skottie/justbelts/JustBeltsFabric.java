package com.skottie.justbelts;

import com.skottie.justbelts.config.ServerConfig;
import com.skottie.justbelts.conveyor.BeltNamesPayload;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.WarehouseStore;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.FabricPayloads;
import com.skottie.justbelts.registry.ModRegistries;

import fuzs.forgeconfigapiport.fabric.api.v5.ConfigRegistry;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.neoforged.fml.config.ModConfig;

/** Fabric entry point. Forwards Fabric events to the common hooks. */
public final class JustBeltsFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        // Fabric registers immediately, ModRegistries takes care of the order
        ModRegistries.init();
        ConfigRegistry.INSTANCE.register(JustBelts.MODID, ModConfig.Type.SERVER, ServerConfig.SPEC);
        FabricPayloads.register();
        // belts first, the others depend on them
        BeltManager.stores(BeltStore.KEY, PortStore.KEY, WarehouseStore.KEY);
        ServerTickEvents.END_LEVEL_TICK.register(BeltManager::onLevelTick);
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> BeltManager.onChunkLoad(level, chunk.getPos()));
        ServerLevelEvents.UNLOAD.register((server, level) -> BeltManager.onLevelUnload(level));
        // JOIN fires before the player enters the level, so the item names arrive before any chunk or belt data
        ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> BeltNamesPayload.sendAll(listener.player));
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> BeltNamesPayload.sendAll(player));
    }
}
