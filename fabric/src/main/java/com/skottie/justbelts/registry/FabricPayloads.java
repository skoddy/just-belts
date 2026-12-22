package com.skottie.justbelts.registry;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Registers the server side of {@link ModPayloads}. The client registers its handlers itself. */
public final class FabricPayloads {
    /**
     * Max size of client-bound payloads. The first bundle and the item names grow with the factory. Fabric only splits
     * payloads that are registered as large, so this uses NeoForge's default of 128 MiB.
     */
    static final int LARGEST_TO_CLIENT = 128 * 1024 * 1024;

    private FabricPayloads() {
    }

    public static void register() {
        ModPayloads.TO_CLIENT.forEach(FabricPayloads::toClient);
        ModPayloads.TO_SERVER.forEach(FabricPayloads::toServer);
    }

    private static <P extends CustomPacketPayload> void toClient(ModPayloads.ToClient<P> payload) {
        PayloadTypeRegistry.clientboundPlay().registerLarge(payload.type(), payload.codec(), LARGEST_TO_CLIENT);
    }

    private static <P extends CustomPacketPayload> void toServer(ModPayloads.ToServer<P> payload) {
        PayloadTypeRegistry.serverboundPlay().register(payload.type(), payload.codec());
        ServerPlayNetworking.registerGlobalReceiver(payload.type(), (received, context) -> payload.handler().accept(received, context.player()));
    }
}
