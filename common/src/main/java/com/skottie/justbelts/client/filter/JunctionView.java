package com.skottie.justbelts.client.filter;

import java.util.ArrayList;
import java.util.List;

import org.joml.Matrix3x2f;
import org.joml.Vector3f;

import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.conveyor.CargoJunctionMenu;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;

/** A cargo junction and what is connected to it, seen straight from above. Rendered by {@link StoreBlockRenderer}. */
final class JunctionView {
    /** Pixels per block. */
    static final int SCALE = 40;

    private JunctionView() {
    }

    static void extract(GuiGraphicsExtractor graphics, int left, int top, CargoJunctionMenu menu) {
        int x0 = left + FilterWindowScreen.PICTURE_X;
        int y0 = top + FilterWindowScreen.PICTURE_Y;
        int x1 = x0 + FilterWindowScreen.PICTURE_WIDTH;
        int y1 = y0 + FilterWindowScreen.PICTURE_HEIGHT;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        float yaw = (float) Math.toRadians(menu.view().toYRot() - 180.0F);
        ClientPlatform.INSTANCE.submitPictureInPicture(graphics, new StoreBlockState(menu.pos(), yaw, (float) Math.PI / 2, x0, y0, x1, y1, SCALE,
                new Matrix3x2f(graphics.pose()), ClientPlatform.INSTANCE.scissor(graphics),
                new StoreBlockState.Drawing(blocks(level, menu), true, new Vector3f(), List.of(), List.of(), List.of())));
    }

    /** The junction and the block connected at each side. */
    private static List<Vec3i> blocks(ClientLevel level, CargoJunctionMenu menu) {
        List<Vec3i> blocks = new ArrayList<>();
        blocks.add(Vec3i.ZERO);
        for (Direction side : menu.sides()) {
            BlockPos at = menu.connected(side);
            if (at != null && StoreBlockRenderer.drawable(level, at)) {
                blocks.add(at.subtract(menu.pos()));
            }
        }
        return blocks;
    }
}
