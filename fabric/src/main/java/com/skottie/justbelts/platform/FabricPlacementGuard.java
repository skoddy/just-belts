package com.skottie.justbelts.platform;

import java.util.List;

import eu.pb4.common.protection.api.CommonProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Asks claim mods through the Common Protection API. All positions are checked before the first block is placed. */
public final class FabricPlacementGuard implements PlacementGuard {
    @Override
    public boolean place(ServerLevel level, Player player, List<BlockPos> positions, List<BlockState> states, Direction face) {
        for (BlockPos pos : positions) {
            if (!CommonProtection.canPlaceBlock(level, pos, player.nameAndId(), player)) {
                return false;
            }
        }
        for (int i = 0; i < positions.size(); i++) {
            level.setBlock(positions.get(i), states.get(i), Block.UPDATE_ALL);
        }
        return true;
    }
}
