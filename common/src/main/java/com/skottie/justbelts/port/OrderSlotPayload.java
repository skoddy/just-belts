package com.skottie.justbelts.port;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.platform.ItemKey;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Sets what a slot of an input port orders, or clears it. Unlike a filter it means exactly this item, with its enchantments and the like.
 * @param containerId ignored if this menu is no longer open
 * @param slot        -1 for the first free one
 * @param item        an empty stack clears the slot
 */
public record OrderSlotPayload(int containerId, int slot, ItemStack item) implements CustomPacketPayload {
    public static final Type<OrderSlotPayload> TYPE = new Type<>(JustBelts.id("order_slot"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OrderSlotPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OrderSlotPayload::containerId,
            ByteBufCodecs.VAR_INT, OrderSlotPayload::slot,
            ItemStack.validatedStreamCodec(ItemStack.OPTIONAL_UNTRUSTED_STREAM_CODEC), OrderSlotPayload::item,
            OrderSlotPayload::new);

    @Override
    public Type<OrderSlotPayload> type() {
        return TYPE;
    }

    public static void handle(OrderSlotPayload payload, ServerPlayer player) {
        if (player.containerMenu.containerId == payload.containerId() && player.containerMenu instanceof CargoPortMenu menu
                && menu.input() && menu.stillValid(player) && !player.isSpectator()) {
            menu.setOrder((ServerLevel) player.level(), payload.slot(), ItemKey.of(payload.item()));
        }
    }
}
