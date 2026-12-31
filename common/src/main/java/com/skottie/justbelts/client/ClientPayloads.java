package com.skottie.justbelts.client;

import java.util.List;
import java.util.function.Consumer;

import com.skottie.justbelts.client.conveyor.ClientBelts;
import com.skottie.justbelts.client.filter.ClientFilters;
import com.skottie.justbelts.common.MenuNumbersPayload;
import com.skottie.justbelts.conveyor.BeltBundlePayload;
import com.skottie.justbelts.conveyor.BeltNamesPayload;
import com.skottie.justbelts.filter.FilterShownPayload;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client-side payload handlers. They run on the main thread. */
public final class ClientPayloads {
    public record Handler<P extends CustomPacketPayload>(CustomPacketPayload.Type<P> type, Consumer<P> handler) {
    }

    public static final List<Handler<?>> ALL = List.of(
            new Handler<>(BeltBundlePayload.TYPE, ClientBelts::handle),
            new Handler<>(BeltNamesPayload.TYPE, ClientBelts::handleNames),
            new Handler<>(FilterShownPayload.TYPE, ClientFilters::handleShown),
            new Handler<>(MenuNumbersPayload.TYPE, ClientPayloads::handleNumbers));

    private ClientPayloads() {
    }

    private static void handleNumbers(MenuNumbersPayload payload) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && player.containerMenu.containerId == payload.containerId() && player.containerMenu instanceof MenuNumbersPayload.Shows menu) {
            menu.showNumbers(payload.numbers());
        }
    }
}
