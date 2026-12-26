package com.skottie.justbelts.client.conveyor;

import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltLinks;
import com.skottie.justbelts.conveyor.LiftEndChanges;
import com.skottie.linecore.BeltGraph;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Finds the lift ends, junctions and belts with a port among the client belts and adds them to {@link LiftEndChanges}. This
 * looks at every belt, so it only runs after the client belts or a chunk with some of them changed. Single blocks that change
 * add themselves.
 */
public final class BeltSearch {
    /** Blocks the client belts know. */
    private static final LongSet KNOWN = new LongOpenHashSet();
    private static final LongSet CHUNKS = new LongOpenHashSet();
    private static int searched = -1;
    private static boolean chunkLoaded;

    private BeltSearch() {
    }

    /** Also called when the data of a loaded chunk is replaced. */
    public static void onChunkLoaded(ChunkPos chunk) {
        // a junction can be right beside the chunk its belt is in
        for (int x = chunk.x() - 1; x <= chunk.x() + 1; x++) {
            for (int z = chunk.z() - 1; z <= chunk.z() + 1; z++) {
                chunkLoaded |= CHUNKS.contains(ChunkPos.pack(x, z));
            }
        }
    }

    static boolean knows(long pos) {
        return KNOWN.contains(pos);
    }

    static void update(ClientLevel level, BeltLinks.Lookup belts) {
        int changes = ClientBelts.replica().changes();
        if (changes == searched && !chunkLoaded) {
            return;
        }
        searched = changes;
        chunkLoaded = false;
        KNOWN.clear();
        CHUNKS.clear();
        ClientBelts.replica().forEachCell((pos, speed) -> {
            KNOWN.add(pos);
            CHUNKS.add(ChunkPos.pack(BlockPos.of(pos)));
            BlockState state = level.getBlockState(BlockPos.of(pos));
            if (state.getBlock() instanceof BeltBlock) {
                if (state.getValue(BeltBlock.PORT).store() != null) {
                    LiftEndChanges.ports().add(pos);
                }
                junctions(belts, pos, BeltBlock.packed(state));
                return;
            }
            int lift = belts.liftAt(pos);
            if (lift != BeltLinks.NONE && LiftCurtains.hasCurtain(lift)) {
                LiftEndChanges.ends().add(pos);
            }
        });
    }

    /** Adds the junctions connected to a belt. */
    private static void junctions(BeltLinks.Lookup belts, long pos, int belt) {
        for (long beside : new long[] {BeltLinks.next(belts, pos, belt), BeltLinks.from(belts, pos, belt)}) {
            if (beside != BeltGraph.NOWHERE && BeltLinks.junctionAt(belts, beside)) {
                LiftEndChanges.junctions().add(beside);
            }
        }
    }
}
