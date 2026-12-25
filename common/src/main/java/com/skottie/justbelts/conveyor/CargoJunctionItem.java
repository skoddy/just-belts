package com.skottie.justbelts.conveyor;

import java.util.List;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.common.PlayerPlacement;
import com.skottie.justbelts.JustBelts;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Places cargo junctions. Clicking a level belt replaces it: the junction takes its packages, and the belt is returned. */
public class CargoJunctionItem extends BlockItem {
    public static final String NOT_ON_A_RAMP = "message." + JustBelts.MODID + ".junction.not_on_a_ramp";
    public static final String NOT_ON_A_CARGO_PORT = "message." + JustBelts.MODID + ".junction.not_on_a_cargo_port";

    public CargoJunctionItem(CargoJunctionBlock block, Properties properties) {
        super(block, properties);
    }

    /** Message why it does not fit on this belt, or null if it does. */
    private static @Nullable String refusal(BlockState belt) {
        if (belt.getValue(BeltBlock.PORT).store() != null) {
            return NOT_ON_A_CARGO_PORT;
        }
        return belt.getValue(BeltBlock.SHAPE).isRamp() ? NOT_ON_A_RAMP : null;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockState clicked = level.getBlockState(pos);
        if (!(clicked.getBlock() instanceof BeltBlock belt)) {
            return super.useOn(context);
        }
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        String refusal = refusal(clicked);
        if (refusal != null) {
            if (level instanceof ServerLevel) {
                player.sendOverlayMessage(Component.translatable(refusal));
            }
            return InteractionResult.FAIL;
        }
        if (level instanceof ServerLevel server) {
            Direction ahead = clicked.getValue(BeltBlock.FACING);
            Direction behind = clicked.getValue(BeltBlock.SHAPE).from(ahead);
            BlockState junction = ((CargoJunctionBlock) getBlock()).forPlacing(level, pos, behind, ahead);
            if (!PlayerPlacement.place(server, player, List.of(new PlayerPlacement.Spot(pos, junction)), context.getClickedFace())) {
                return InteractionResult.FAIL;
            }
            BeltStore.in(server).builtJunction(pos, behind, ahead, true);
            BeltBlock.dropSensor(clicked, server, pos, player);
            level.playSound(null, pos, SoundEvents.METAL.placeSound().orElseThrow(), SoundSource.BLOCKS, 1, 1);
            if (!player.hasInfiniteMaterials()) {
                context.getItemInHand().shrink(1);
                player.getInventory().placeItemBackInInventory(new ItemStack(belt), Prediction.SERVER_ONLY);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        Direction ahead = CargoJunctionBlock.ahead(context);
        InteractionResult result = super.place(context);
        if (result.consumesAction() && context.getLevel() instanceof ServerLevel server) {
            BeltStore.in(server).builtJunction(context.getClickedPos(), ahead.getOpposite(), ahead, false);
        }
        return result;
    }
}
