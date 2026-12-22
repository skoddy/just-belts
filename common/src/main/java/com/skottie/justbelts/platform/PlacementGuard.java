package com.skottie.justbelts.platform;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;

/** Places blocks while respecting claim mods. Vanilla checks are done before, in {@code common.PlayerPlacement}. */
public interface PlacementGuard {
    PlacementGuard INSTANCE = Services.load(PlacementGuard.class);

    /** Places all blocks, or none if one of them is denied. */
    boolean place(ServerLevel level, Player player, List<BlockPos> positions, List<BlockState> states, Direction face);
}
