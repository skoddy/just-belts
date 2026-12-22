package com.skottie.justbelts.conveyor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.Network;
import com.skottie.linecore.BeltBundle;
import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.BeltTick;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

/**
 * Decides which belt segments each player receives. Players watch all segments near them: new ones are sent in full,
 * after that only events, and a removal when they are out of range.
 */
final class BeltSync {
    /** In chunks. Packages are drawn up to 48 blocks away, plus some margin. */
    private static final int RADIUS = 5;
    /** Ticks between checksum comparisons. */
    private static final int CHECK_INTERVAL = 40;
    /** Spreads the load when a player enters a large factory. */
    private static final int MOST_NEW_PER_TICK = 128;

    private static final class Watcher {
        final IntOpenHashSet segments = new IntOpenHashSet();
        final IntOpenHashSet resync = new IntOpenHashSet();
        long chunk = Long.MIN_VALUE;
        /** The next bundle has to be a reset (after joining or a pause). */
        boolean fresh = true;
        /** Watched segments have to be recomputed. */
        boolean stale = true;
    }

    private final BeltManager manager;
    private final Map<UUID, Watcher> watchers = new HashMap<>();
    /** Number of players per segment. */
    private final Int2IntOpenHashMap watching = new Int2IntOpenHashMap();
    private final Long2ObjectOpenHashMap<IntArrayList> byChunk = new Long2ObjectOpenHashMap<>();
    private boolean indexStale = true;
    /** Number of item ids already sent to the players. Not saved. */
    private int namesSent;

    BeltSync(BeltManager manager) {
        this.manager = manager;
    }

    /** Sends these segments in full with the next bundle. */
    void resync(ServerPlayer player, int[] segments) {
        Watcher watcher = watchers.get(player.getUUID());
        if (watcher != null) {
            watcher.resync.addAll(IntArrayList.wrap(segments));
        }
    }

    void tick(ServerLevel level) {
        BeltGraph graph = BeltStore.of(manager).graph();
        BeltTick tick = graph.takeTick();
        if (tick.reshaped()) {
            indexStale = true;
            watchers.values().forEach(watcher -> watcher.stale = true);
        }
        List<ServerPlayer> players = new ArrayList<>();
        for (ServerPlayer player : level.players()) {
            // fake players and test players have no channel
            if (Network.INSTANCE.canSend(player, BeltBundlePayload.TYPE)) {
                players.add(player);
            }
        }
        forgetWhoLeft(players);
        if (players.isEmpty()) {
            return;
        }
        if (namesSent < manager.items().size()) {
            BeltNamesPayload.sendNew(players, manager, namesSent);
            namesSent = manager.items().size();
        }
        boolean belts = graph.belts() > 0;
        for (ServerPlayer player : players) {
            Watcher watcher = watchers.computeIfAbsent(player.getUUID(), key -> new Watcher());
            BeltBundle.Builder bundle = new BeltBundle.Builder();
            tell(tick, watcher, bundle);
            updateWatched(player, watcher, bundle);
            if (belts || !watcher.segments.isEmpty()) {
                Network.INSTANCE.send(player, new BeltBundlePayload(bundle.build(graph.tickCount(), watcher.fresh, false)));
                watcher.fresh = false;
            } else if (!watcher.fresh) {
                // Start of a pause: tells the client to stop its clock. Otherwise it would keep the old segments and
                // count the pause as lag.
                Network.INSTANCE.send(player, new BeltBundlePayload(bundle.build(graph.tickCount(), false, true)));
                watcher.fresh = true;
            }
        }
    }

    private void forgetWhoLeft(List<ServerPlayer> players) {
        if (watchers.size() == players.size() && players.stream().allMatch(player -> watchers.containsKey(player.getUUID()))) {
            return;
        }
        watchers.keySet().removeIf(id -> {
            if (players.stream().anyMatch(player -> player.getUUID().equals(id))) {
                return false;
            }
            watchers.get(id).segments.forEach(this::release);
            return true;
        });
    }

    private void tell(BeltTick tick, Watcher watcher, BeltBundle.Builder bundle) {
        BeltGraph graph = BeltStore.of(manager).graph();
        for (BeltTick.Events events : tick.events()) {
            if (watcher.segments.contains(events.segment())) {
                bundle.add(events);
            }
        }
        for (int segment : tick.gone()) {
            if (watcher.segments.remove(segment)) {
                bundle.gone(segment);
                release(segment);
            }
        }
        for (int segment : tick.changed()) {
            if (watcher.segments.contains(segment)) {
                bundle.add(graph.segment(segment));
            }
        }
        for (int segment : watcher.resync) {
            if (watcher.segments.contains(segment)) {
                bundle.add(graph.segment(segment));
            }
        }
        watcher.resync.clear();
        long time = graph.tickCount();
        for (int segment : watcher.segments) {
            if ((time + segment) % CHECK_INTERVAL == 0) {
                bundle.check(segment, graph.version(segment), graph.hash(segment));
            }
        }
    }

    private void updateWatched(ServerPlayer player, Watcher watcher, BeltBundle.Builder bundle) {
        long chunk = ChunkPos.pack(player.blockPosition());
        if (!watcher.stale && chunk == watcher.chunk) {
            return;
        }
        watcher.chunk = chunk;
        watcher.stale = false;
        IntOpenHashSet wanted = near(chunk);
        for (int segment : watcher.segments.toIntArray()) {
            if (!wanted.contains(segment)) {
                watcher.segments.remove(segment);
                bundle.gone(segment);
                release(segment);
            }
        }
        BeltGraph graph = BeltStore.of(manager).graph();
        int added = 0;
        for (int segment : wanted) {
            if (added == MOST_NEW_PER_TICK) {
                watcher.stale = true;
                return;
            }
            if (watcher.segments.add(segment)) {
                if (watching.addTo(segment, 1) == 0) {
                    graph.watch(segment, true);
                }
                bundle.add(graph.segment(segment));
                added++;
            }
        }
    }

    private void release(int segment) {
        if (watching.addTo(segment, -1) == 1) {
            watching.remove(segment);
            BeltStore.of(manager).graph().watch(segment, false);
        }
    }

    private IntOpenHashSet near(long chunk) {
        if (indexStale) {
            indexStale = false;
            byChunk.clear();
            BeltStore.of(manager).graph().forEachSegment((segment, cells) -> {
                long last = Long.MIN_VALUE;
                for (long cell : cells) {
                    long at = ChunkPos.pack(BlockPos.of(cell));
                    if (at != last) {
                        last = at;
                        IntArrayList here = byChunk.computeIfAbsent(at, key -> new IntArrayList(1));
                        // lines can re-enter a chunk
                        if (!here.contains(segment)) {
                            here.add(segment);
                        }
                    }
                }
            });
        }
        ChunkPos center = ChunkPos.unpack(chunk);
        IntOpenHashSet wanted = new IntOpenHashSet();
        for (int x = center.x() - RADIUS; x <= center.x() + RADIUS; x++) {
            for (int z = center.z() - RADIUS; z <= center.z() + RADIUS; z++) {
                IntArrayList here = byChunk.get(ChunkPos.pack(x, z));
                if (here != null) {
                    wanted.addAll(here);
                }
            }
        }
        return wanted;
    }
}
