package com.skottie.justbelts.port;

import java.util.List;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.common.PlayerPlacement;
import com.skottie.justbelts.conveyor.BeltBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Places cargo ports on inventories. If there already is a straight, level belt in that block, the port is added to it. */
public class CargoPortItem extends BlockItem {
    public static final String NO_CURVE = "message." + JustBelts.MODID + ".port.no_curve";

    public CargoPortItem(Block block, Properties properties) {
        super(block, properties);
    }

    @SuppressWarnings("deprecation") // vanilla overload, same result for this block
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Direction face = context.getClickedFace();
        Level level = context.getLevel();
        BlockPos at = context.getClickedPos().relative(face);
        BlockState belt = level.getBlockState(at);
        Player player = context.getPlayer();
        if (player == null || !face.getAxis().isHorizontal() || !(belt.getBlock() instanceof BeltBlock)
                || belt.getValue(BeltBlock.PORT).store() != null || belt.getValue(BeltBlock.SHAPE).isRamp()) {
            return super.useOn(context);
        }
        if (!PortStore.hasInventory(level, context.getClickedPos())) {
            return InteractionResult.FAIL;
        }
        if (belt.getValue(BeltBlock.SHAPE).isCurve()) {
            if (level instanceof ServerLevel) {
                player.sendOverlayMessage(Component.translatable(NO_CURVE));
            }
            return InteractionResult.FAIL;
        }
        if (level instanceof ServerLevel server) {
            BlockState withPort = belt.setValue(BeltBlock.PORT, CargoPortSide.towards(face.getOpposite()));
            if (!PlayerPlacement.place(server, player, List.of(new PlayerPlacement.Spot(at, withPort)), face)) {
                return InteractionResult.FAIL;
            }
            BeltBlock.dropSensor(belt, server, at, player);
            var sounds = getBlock().defaultBlockState().getSounds(level);
            var placeSound = getPlaceSound(sounds);
            if (placeSound != null) {
                level.playSound(null, at, placeSound, SoundSource.BLOCKS, (sounds.volume() + 1) / 2, sounds.pitch() * 0.8F);
            }
            context.getItemInHand().consume(1, player);
        }
        return InteractionResult.SUCCESS;
    }
}
