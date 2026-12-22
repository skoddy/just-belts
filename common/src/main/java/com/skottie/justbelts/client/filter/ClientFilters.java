package com.skottie.justbelts.client.filter;

import com.skottie.justbelts.filter.FilterMenu;
import com.skottie.justbelts.filter.FilterShownPayload;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

public final class ClientFilters {
    private ClientFilters() {
    }

    public static void handleShown(FilterShownPayload payload) {
        Player player = Minecraft.getInstance().player;
        if (player != null && player.containerMenu.containerId == payload.containerId() && player.containerMenu instanceof FilterMenu holder
                && payload.slot() >= 0 && payload.slot() < holder.filters()) {
            holder.show(payload.slot(), payload.filter());
        }
    }
}
