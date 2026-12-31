package com.skottie.justbelts.client.conveyor;

import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltLinks;
import com.skottie.justbelts.conveyor.LiftEndChanges;
import com.skottie.justbelts.conveyor.LiftLinks;
import com.skottie.linecore.BeltGraph;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Finds the lift ends, junctions and belts with a port among the client belts and adds them to {@link LiftEndChanges}. This
 * looks at every belt, so it only runs after the client belts or a chunk with some of them changed. Single blocks that change
 * add themselves.
 */
public final class BeltSearch {
    /** Chunks with client belts. */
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

    static void update(ClientLevel level, BeltLinks.Lookup belts) {
        int changes = ClientBelts.replica().changes();
        if (changes == searched && !chunkLoaded) {
            return;
        }
        searched = changes;
        chunkLoaded = false;
        CHUNKS.clear();
        LongSet seen = new LongOpenHashSet();
        ClientBelts.replica().forEachCell((pos, speed) -> {
            CHUNKS.add(ChunkPos.pack(BlockPos.of(pos)));
            BlockState state = level.getBlockState(BlockPos.of(pos));
            if (state.getBlock() instanceof BeltBlock) {
                if (state.getValue(BeltBlock.PORT).store() != null) {
                    LiftEndChanges.ports().add(pos);
                }
                junctions(belts, pos, BeltBlock.packed(state), seen);
                return;
            }
            int lift = belts.liftAt(pos);
            if (lift != BeltLinks.NONE && LiftCurtains.hasCurtain(lift)) {
                LiftEndChanges.ends().add(pos);
                entrances(belts, BlockPos.offset(pos, LiftLinks.port(lift)), seen);
            }
        });
    }

    /** Adds the junctions and cargo warehouses connected to a belt. */
    private static void junctions(BeltLinks.Lookup belts, long pos, int belt, LongSet seen) {
        for (long beside : new long[] {BeltLinks.next(belts, pos, belt), BeltLinks.from(belts, pos, belt)}) {
            if (beside != BeltGraph.NOWHERE) {
                entrances(belts, beside, seen);
            }
        }
    }

    /**
     * Also those that touch it, because no belt may lead to them.
     * @param seen in this search. Those known from before count again, because blocks beside them may be new.
     */
    static void entrances(BeltLinks.Lookup belts, long first, LongSet seen) {
        LongArrayFIFOQueue open = new LongArrayFIFOQueue();
        open.enqueue(first);
        while (!open.isEmpty()) {
            long pos = open.dequeueLong();
            if ((BeltLinks.junctionAt(belts, pos) || belts.warehouseAt(pos)) && seen.add(pos)) {
                LiftEndChanges.junctions().add(pos);
                Direction.Plane.HORIZONTAL.forEach(side -> open.enqueue(BlockPos.offset(pos, side)));
            }
        }
    }
}
