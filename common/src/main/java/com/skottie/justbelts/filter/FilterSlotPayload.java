package com.skottie.justbelts.filter;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.TankContent;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Sets or clears a filter slot. Only the type matters, nothing is consumed.
 * @param containerId ignored if this menu is no longer open
 * @param filter      filter index, for junctions the side
 * @param slot        slot in the filter, -1 for the first free one
 * @param key         {@link ItemKey#EMPTY} clears the slot
 */
public record FilterSlotPayload(int containerId, int filter, int slot, ItemKey key) implements CustomPacketPayload {
    public static final Type<FilterSlotPayload> TYPE = new Type<>(JustBelts.id("filter_slot"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FilterSlotPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, FilterSlotPayload::containerId,
            ByteBufCodecs.VAR_INT, FilterSlotPayload::filter,
            ByteBufCodecs.VAR_INT, FilterSlotPayload::slot,
            ItemFilter.SLOT_STREAM_CODEC, FilterSlotPayload::key,
            FilterSlotPayload::new);

    @Override
    public Type<FilterSlotPayload> type() {
        return TYPE;
    }

    public static void handle(FilterSlotPayload payload, ServerPlayer player) {
        TankContent content = payload.key().tank();
        if (holder(player, payload.containerId(), payload.filter()) instanceof FilterMenu holder && (content == null || content.exists(player.registryAccess()))) {
            run(player, holder, payload.filter(), payload.slot(), payload.key());
        }
    }

    /**
     * The player's open filter menu, or null if the id does not match, the menu is no longer valid or the filter does
     * not exist.
     */
    private static @Nullable FilterMenu holder(ServerPlayer player, int containerId, int filter) {
        boolean open = player.containerMenu.containerId == containerId && player.containerMenu.stillValid(player) && !player.isSpectator();
        return open && player.containerMenu instanceof FilterMenu holder && filter >= 0 && filter < holder.filters() ? holder : null;
    }

    /** Applies the change, stores it and updates everyone who has the filter open. */
    public static void run(Player player, FilterMenu holder, int filter, int slot, ItemKey key) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        ItemFilter before = holder.stored(level, filter);
        int into = slot < 0 && !key.isEmpty() && !before.matches(key) ? before.firstFree() : slot;
        ItemFilter after = before.with(into, key);
        // an empty one is set in any case, because a filter that lost every item looks the same
        if ((after.isNone() || !after.equals(before)) && !holder.setFilter(player, filter, after)) {
            return;
        }
        holder.show(filter, after);
        if (player instanceof ServerPlayer changer) {
            FilterShownPayload.showAll(changer, holder, filter);
        }
    }
}
