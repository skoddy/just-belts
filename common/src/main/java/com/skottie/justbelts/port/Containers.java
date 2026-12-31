package com.skottie.justbelts.port;

import java.util.Arrays;
import java.util.stream.IntStream;

import com.skottie.justbelts.platform.ItemKey;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;

/** What only Minecraft's own kind of inventory tells about its slots. Sides are 3D data values. */
final class Containers {
    private Containers() {
    }

    private static int[] slots(Container container, int side) {
        return container instanceof WorldlyContainer sided ? sided.getSlotsForFace(Direction.from3DDataValue(side))
                : IntStream.range(0, container.getContainerSize()).toArray();
    }

    /** Whether a slot of this side is meant for the item, whatever is in it now. */
    static boolean takes(ServerLevel level, BlockPos pos, int side, ItemKey key) {
        ItemStack stack = key.toStack(1);
        return level.getBlockEntity(pos) instanceof Container container && Arrays.stream(slots(container, side)).anyMatch(slot -> container.canPlaceItem(slot, stack)
                && (!(container instanceof WorldlyContainer sided) || sided.canPlaceItemThroughFace(slot, stack, Direction.from3DDataValue(side))));
    }

    static boolean sameSlots(ServerLevel level, BlockPos pos, int side, int other) {
        return level.getBlockEntity(pos) instanceof Container container
                && Arrays.equals(Arrays.stream(slots(container, side)).sorted().toArray(), Arrays.stream(slots(container, other)).sorted().toArray());
    }
}
