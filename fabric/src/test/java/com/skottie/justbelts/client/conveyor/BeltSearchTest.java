package com.skottie.justbelts.client.conveyor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.skottie.justbelts.conveyor.BeltLinks;
import com.skottie.justbelts.conveyor.LiftEndChanges;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;

/** Entrance blocks that only touch others are found as well. */
class BeltSearchTest {
    private final LongSet warehouses = new LongOpenHashSet();
    private final BeltLinks.Lookup belts = new BeltLinks.Lookup() {
        @Override
        public int beltAt(long pos) {
            return BeltLinks.NONE;
        }

        @Override
        public boolean warehouseAt(long pos) {
            return warehouses.contains(pos);
        }
    };

    @AfterEach
    void forget() {
        LiftEndChanges.junctions().clear();
    }

    private void search(long from) {
        BeltSearch.entrances(belts, from, new LongOpenHashSet());
    }

    @Test
    void aBlockWhoseChunkCameLaterIsFoundBesideAKnownOne() {
        long known = BlockPos.asLong(15, 64, 0);
        long later = BlockPos.asLong(16, 64, 0);
        warehouses.add(known);
        search(known);
        assertFalse(LiftEndChanges.junctions().contains(later));
        warehouses.add(later);
        search(known);
        assertTrue(LiftEndChanges.junctions().contains(later));
    }

    @Test
    void aVeryLargeFieldIsSearchedToItsEnd() {
        for (int x = 0; x < 200; x++) {
            for (int z = 0; z < 200; z++) {
                warehouses.add(BlockPos.asLong(x, 64, z));
            }
        }
        search(BlockPos.asLong(0, 64, 0));
        assertEquals(warehouses, LiftEndChanges.junctions());
    }
}
