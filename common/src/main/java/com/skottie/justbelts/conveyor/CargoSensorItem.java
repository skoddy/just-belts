package com.skottie.justbelts.conveyor;

import java.util.List;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.common.PlayerPlacement;
import com.skottie.justbelts.port.CargoPortSide;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Puts a cargo sensor on a straight, level belt, as redstone dust does ({@link BeltBlock}). Only worlds from before still have
 * this item.
 */
public class CargoSensorItem extends Item {
    public static final String ONLY_ON_A_STRAIGHT_BELT = "message." + JustBelts.MODID + ".sensor.only_on_a_straight_belt";
    public static final String NOT_ON_A_CARGO_PORT = "message." + JustBelts.MODID + ".sensor.not_on_a_cargo_port";

    public CargoSensorItem(Properties properties) {
        super(properties);
    }

    /** Message why it does not fit on this block, or null if it does. */
    private static @Nullable String refusal(BlockState clicked) {
        if (!(clicked.getBlock() instanceof BeltBlock) || clicked.getValue(BeltBlock.SHAPE) != BeltShape.STRAIGHT) {
            return ONLY_ON_A_STRAIGHT_BELT;
        }
        return clicked.getValue(BeltBlock.PORT).store() != null ? NOT_ON_A_CARGO_PORT : null;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        return player == null ? InteractionResult.PASS : put(context.getLevel(), context.getClickedPos(), player, context.getItemInHand(), context.getClickedFace());
    }

    /** Uses up one of {@code stack}. Passes if the belt has a sensor already, fails with a message where none fits. */
    static InteractionResult put(Level level, BlockPos pos, Player player, ItemStack stack, Direction face) {
        BlockState clicked = level.getBlockState(pos);
        if (BeltBlock.hasSensor(clicked)) {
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
            BlockState withSensor = clicked.setValue(BeltBlock.PORT, CargoPortSide.SENSOR);
            if (!PlayerPlacement.place(server, player, List.of(new PlayerPlacement.Spot(pos, withSensor)), face)) {
                return InteractionResult.FAIL;
            }
            level.playSound(null, pos, SoundEvents.METAL.placeSound().orElseThrow(), SoundSource.BLOCKS, 1, 1);
            stack.consume(1, player);
        }
        return InteractionResult.SUCCESS;
    }
}
