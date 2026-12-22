package com.skottie.justbelts.platform;

import java.util.ArrayList;
import java.util.List;

import com.google.common.collect.Lists;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

/**
 * NeoForge implementation of {@link PlacementGuard}. NeoForge only fires place events for blocks placed in {@code
 * useOn}, so this fires one event for all blocks and restores them if it is cancelled.
 */
public final class NeoForgePlacementGuard implements PlacementGuard {
    @Override
    public boolean place(ServerLevel level, Player player, List<BlockPos> positions, List<BlockState> states, Direction face) {
        // NeoForge captures blocks placed in useOn and fires its own event afterwards. Turn that off here, otherwise
        // there would be two events and onPlace would be delayed.
        boolean capturing = level.captureBlockSnapshots;
        level.captureBlockSnapshots = false;
        try {
            List<BlockSnapshot> snapshots = new ArrayList<>(positions.size());
            for (int i = 0; i < positions.size(); i++) {
                snapshots.add(BlockSnapshot.create(level.dimension(), level, positions.get(i)));
                level.setBlock(positions.get(i), states.get(i), Block.UPDATE_ALL);
            }
            boolean cancelled = snapshots.size() == 1 ? EventHooks.onBlockPlace(player, snapshots.getFirst(), face)
                    : EventHooks.onMultiBlockPlace(player, snapshots, face);
            if (cancelled) {
                for (BlockSnapshot snapshot : Lists.reverse(snapshots)) {
                    level.restoringBlockSnapshots = true;
                    snapshot.restore(snapshot.getFlags() | Block.UPDATE_CLIENTS);
                    level.restoringBlockSnapshots = false;
                }
            }
            return !cancelled;
        } finally {
            level.captureBlockSnapshots = capturing;
        }
    }
}
