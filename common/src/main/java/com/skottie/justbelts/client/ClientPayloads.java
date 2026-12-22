package com.skottie.justbelts.client;

import java.util.List;
import java.util.function.Consumer;

import com.skottie.justbelts.client.conveyor.ClientBelts;
import com.skottie.justbelts.client.conveyor.ClientSplitters;
import com.skottie.justbelts.client.filter.ClientFilters;
import com.skottie.justbelts.conveyor.BeltBundlePayload;
import com.skottie.justbelts.conveyor.BeltNamesPayload;
import com.skottie.justbelts.conveyor.SplitterFiltersPayload;
import com.skottie.justbelts.filter.FilterShownPayload;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client-side payload handlers. They run on the main thread. */
public final class ClientPayloads {
    public record Handler<P extends CustomPacketPayload>(CustomPacketPayload.Type<P> type, Consumer<P> handler) {
    }

    public static final List<Handler<?>> ALL = List.of(
            new Handler<>(BeltBundlePayload.TYPE, ClientBelts::handle),
            new Handler<>(BeltNamesPayload.TYPE, ClientBelts::handleNames),
            new Handler<>(SplitterFiltersPayload.TYPE, ClientSplitters::handle),
            new Handler<>(FilterShownPayload.TYPE, ClientFilters::handleShown));

    private ClientPayloads() {
    }
}
