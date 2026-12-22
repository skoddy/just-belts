package com.skottie.justbelts.registry;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Registers {@link ModPayloads}. Handlers run on the main thread by default. */
public final class NeoForgePayloads {
    private NeoForgePayloads() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(ModPayloads.PROTOCOL_VERSION);
        ModPayloads.TO_CLIENT.forEach(payload -> toClient(registrar, payload));
        ModPayloads.TO_SERVER.forEach(payload -> toServer(registrar, payload));
    }

    private static <P extends CustomPacketPayload> void toClient(PayloadRegistrar registrar, ModPayloads.ToClient<P> payload) {
        registrar.playToClient(payload.type(), payload.codec());
    }

    private static <P extends CustomPacketPayload> void toServer(PayloadRegistrar registrar, ModPayloads.ToServer<P> payload) {
        registrar.playToServer(payload.type(), payload.codec(), (received, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                payload.handler().accept(received, player);
            }
        });
    }
}
