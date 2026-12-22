package com.skottie.justbelts.common;

import java.util.List;

import com.skottie.justbelts.platform.PlacementGuard;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Places several blocks for a player at once, or none of them.
 * <p>Vanilla only checks spawn protection and the world border at the clicked block, and loaders only ask claim mods
 * for blocks placed inside {@code useOn}. So every position is checked here and passed to the {@link PlacementGuard}.
 */
public final class PlayerPlacement {
    private PlayerPlacement() {
    }

    public record Spot(BlockPos pos, BlockState state) {
    }

    /** Returns false without changing anything if the player may not build at one of the positions. */
    public static boolean place(ServerLevel level, Player player, List<Spot> blocks, Direction face) {
        if (!player.getAbilities().mayBuild) {
            return false;
        }
        for (Spot block : blocks) {
            if (!level.mayInteract(player, block.pos())) {
                if (player instanceof ServerPlayer serverPlayer && level.getServer().isUnderSpawnProtection(level, block.pos(), player)) {
                    serverPlayer.sendSpawnProtectionMessage(block.pos());
                }
                return false;
            }
        }
        return PlacementGuard.INSTANCE.place(level, player, blocks.stream().map(Spot::pos).toList(),
                blocks.stream().map(Spot::state).toList(), face);
    }
}
