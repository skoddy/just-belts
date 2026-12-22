package com.skottie.justbelts.conveyor;

import java.util.List;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.common.PlayerPlacement;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Places splitters and mergers. Clicking a belt replaces it: the block takes over its direction and cargo, and the belt
 * is returned. Splitters only fit on straight belts, mergers also on curves.
 */
public class SplitterItem extends BlockItem {
    public static final String NOT_ON_THIS_BELT = "message." + JustBelts.MODID + ".splitter.not_on_this_belt";
    public static final String NOT_ON_A_RAMP = "message." + JustBelts.MODID + ".merger.not_on_a_ramp";

    private final boolean merges;

    /** @param merges true for mergers */
    public SplitterItem(Block block, Properties properties, boolean merges) {
        super(block, properties);
        this.merges = merges;
    }

    private boolean fits(BlockState belt) {
        BeltShape shape = belt.getValue(BeltBlock.SHAPE);
        return merges ? !shape.isRamp() : shape == BeltShape.STRAIGHT;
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
        if (!fits(clicked)) {
            if (level instanceof ServerLevel) {
                player.sendOverlayMessage(Component.translatable(merges ? NOT_ON_A_RAMP : NOT_ON_THIS_BELT));
            }
            return InteractionResult.FAIL;
        }
        if (level instanceof ServerLevel server) {
            BlockState splitter = getBlock().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, clicked.getValue(BeltBlock.FACING));
            if (!PlayerPlacement.place(server, player, List.of(new PlayerPlacement.Spot(pos, splitter)), context.getClickedFace())) {
                return InteractionResult.FAIL;
            }
            level.playSound(null, pos, SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 1, 1);
            if (!player.hasInfiniteMaterials()) {
                context.getItemInHand().shrink(1);
                player.getInventory().placeItemBackInInventory(new ItemStack(belt), Prediction.SERVER_ONLY);
            }
        }
        return InteractionResult.SUCCESS;
    }
}
