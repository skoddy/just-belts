package com.skottie.justbelts.client.conveyor;

import java.util.Objects;

import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.platform.InputConstants;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.conveyor.BeltBendPayload;
import com.skottie.justbelts.conveyor.BeltBends;
import com.skottie.justbelts.conveyor.BeltRoute;
import com.skottie.justbelts.conveyor.BeltItem;
import com.skottie.justbelts.registry.ModDataComponents;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;

/**
 * Picks which leg of an L-shaped route comes first.
 * <p>The first leg follows the axis along which the crosshair left the start block, and stays there until the crosshair
 * returns to the start. The bend key flips it. The server gets the choice through {@link BeltBendPayload}.
 */
public final class BeltBendControl {
    public static final KeyMapping.Category CATEGORY = new KeyMapping.Category(JustBelts.id("main"));
    public static final KeyMapping BEND = new KeyMapping("key." + JustBelts.MODID + ".belt_bend", InputConstants.KEY_B, CATEGORY);
    /** Distance from the start (per axis) before the direction locks in. */
    private static final int NEAR = 1;

    private static BeltRoute.@Nullable Anchor start;
    private static Direction.@Nullable Axis shown;

    private BeltBendControl() {
    }

    /** Axis of the first leg in the current preview, null if there is no bend. */
    public static void shown(Direction.@Nullable Axis axis) {
        shown = axis;
    }

    public static void onClientTick() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            start = null;
            while (BEND.consumeClick()) {
            }
            return;
        }
        ItemStack stack = player.getMainHandItem();
        BeltRoute.Anchor now = stack.getItem() instanceof BeltItem ? stack.get(ModDataComponents.BELT_START.get()) : null;
        BeltRoute.Bend bend = BeltBends.of(player);
        BeltRoute.Bend next = bend;
        if (!Objects.equals(now, start)) {
            start = now;
            shown = null;
            next = BeltRoute.Bend.NONE;
        }
        while (BEND.consumeClick()) {
            if (now != null && shown != null) {
                shown = other(shown);
                next = BeltRoute.Bend.of(shown, true);
            }
        }
        if (now != null && !next.forced()) {
            BeltItem.Aim aim = BeltItem.aim(player, 1, now);
            if (aim != null) {
                BlockPos end = BeltRoute.end(minecraft.level, aim.pos(), aim.face()).pos();
                int dx = Math.abs(end.getX() - now.pos().getX());
                int dz = Math.abs(end.getZ() - now.pos().getZ());
                if (Math.max(dx, dz) <= NEAR) {
                    next = BeltRoute.Bend.NONE;
                } else if (next == BeltRoute.Bend.NONE) {
                    next = BeltRoute.Bend.of(dx > dz ? Direction.Axis.X : dz > dx ? Direction.Axis.Z : player.getDirection().getAxis(), false);
                }
            }
        }
        if (next != bend) {
            BeltBends.set(player, next);
            ClientPlatform.INSTANCE.sendToServer(new BeltBendPayload(next));
        }
    }

    private static Direction.Axis other(Direction.Axis axis) {
        return axis == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
    }
}
