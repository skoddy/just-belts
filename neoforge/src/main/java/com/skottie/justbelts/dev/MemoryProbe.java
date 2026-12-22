package com.skottie.justbelts.dev;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.util.ArrayList;
import java.util.List;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.RegistryEntry;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * Measures the heap usage of our block states by building each state definition a second time and comparing the heap
 * after garbage collections. During a benchmark it also measures the placed blocks. Enabled with {@code
 * -PmemoryProbe=true}.
 */
public final class MemoryProbe {
    public static final String PROPERTY = "justbelts.dev.memoryProbe";

    /** -1 if not measuring. */
    private static long beforePlacing = -1;

    private MemoryProbe() {
    }

    static void beforePlacing() {
        if (Boolean.getBoolean(PROPERTY)) {
            beforePlacing = usedAfterCollection();
        }
    }

    static void afterPlacing(int count) {
        if (beforePlacing >= 0) {
            long grown = usedAfterCollection() - beforePlacing;
            JustBelts.LOGGER.info("[memory probe] the benchmark's {} parts hold {} KB, {} bytes a part", count, grown / 1024, grown / count);
        }
    }

    static void onServerStarted(ServerStartedEvent event) {
        if (!Boolean.getBoolean(PROPERTY)) {
            return;
        }
        int allStates = Block.BLOCK_STATE_REGISTRY.size();
        int modStates = 0;
        long modBytes = 0;
        List<Object> kept = new ArrayList<>();
        for (RegistryEntry<Block, ? extends Block> entry : ModBlocks.BLOCKS.entries()) {
            Block block = entry.get();
            long before = usedAfterCollection();
            StateDefinition<Block, BlockState> copy = copyOf(block);
            kept.add(copy);
            long after = usedAfterCollection();
            int states = copy.getPossibleStates().size();
            modStates += states;
            modBytes += after - before;
            JustBelts.LOGGER.info("[memory probe] {}: {} states, {} KB, {} bytes a state", entry.id(), states, (after - before) / 1024,
                    states == 0 ? 0 : (after - before) / states);
        }
        JustBelts.LOGGER.info("[memory probe] block states: {} in the game, {} of the mod ({}%); the mod's take {} MB on the heap",
                allStates, modStates, 100 * modStates / Math.max(1, allStates), modBytes / (1024 * 1024));
        JustBelts.LOGGER.info("[memory probe] heap used now: {} MB (kept {} copies)", usedAfterCollection() / (1024 * 1024), kept.size());
    }

    /** Includes the per-state caches. */
    private static StateDefinition<Block, BlockState> copyOf(Block block) {
        StateDefinition.Builder<Block, BlockState> builder = new StateDefinition.Builder<>(block);
        builder.add(block.getStateDefinition().getProperties().toArray(Property<?>[]::new));
        StateDefinition<Block, BlockState> copy = builder.create(Block::defaultBlockState, BlockState::new);
        copy.getPossibleStates().forEach(BlockState::initCache);
        return copy;
    }

    /** Runs full collections first. */
    private static long usedAfterCollection() {
        MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
        for (int i = 0; i < 3; i++) {
            System.gc();
        }
        return memory.getHeapMemoryUsage().getUsed();
    }
}
