package com.skottie.justbelts.conveyor;

import com.skottie.justbelts.JustBelts;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;

/** Shows a message when the lift would exceed the max height. */
public class CargoLiftItem extends BlockItem {
    public static final String TOO_HIGH = "message." + JustBelts.MODID + ".lift.too_high";

    public CargoLiftItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        Player player = context.getPlayer();
        if (player != null && context.getLevel() instanceof ServerLevel && context.canPlace()
                && LiftColumn.forPlacing(context.getLevel(), context.getClickedPos(), context.getHorizontalDirection(), getBlock().defaultBlockState()) == null) {
            player.sendOverlayMessage(Component.translatable(TOO_HIGH));
        }
        InteractionResult result = super.place(context);
        if (result.consumesAction() && context.getLevel() instanceof ServerLevel server) {
            BeltStore.in(server).built(context.getClickedPos());
        }
        return result;
    }
}
