package com.skottie.justbelts.client.dev;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.vertex.QuadInstance;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.dev.DevEnvironment;
import com.skottie.justbelts.registry.ModBlocks;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockModelLighter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.model.ao.EnhancedBlockModelLighter;

/**
 * Finds faces affected by a bug in NeoForge's ambient occlusion cache: {@code FullFaceCalculator} caches 84 variants
 * but tracks them in a 32-bit mask, so it can read slots that were never filled. Lights all faces of each block state
 * once in chunk order with a poisoned cache and once individually, then compares the results.
 * <p>Run with {@code ./gradlew runTest -PaoCheck=true}, writes {@code run/ao_cache_check.txt}. Dev only, uses
 * reflection.
 */
public final class AoCacheCheck {
    private static final boolean ACTIVE = Boolean.getBoolean("justbelts.dev.aoCheck") && DevEnvironment.isActive();
    private static final int RUN_AT = 60;
    private static final int HEIGHT = 60;
    private static final Direction[] DIRECTIONS = Direction.values();
    private static int ticks;

    private AoCacheCheck() {
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!ACTIVE || minecraft.level == null || minecraft.player == null || ++ticks != RUN_AT) {
            return;
        }
        List<String> lines = new ArrayList<>();
        int states = 0;
        int faces = 0;
        try {
            BlockPos at = minecraft.player.blockPosition().above(HEIGHT);
            for (var entry : ModBlocks.BLOCKS.entries()) {
                Block block = entry.get();
                for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                    states++;
                    faces += check(minecraft, minecraft.level, at, state, lines);
                }
            }
        } catch (ReflectiveOperationException exception) {
            JustBelts.LOGGER.error("AO cache check could not reach the lighter", exception);
        }
        String summary = String.format(Locale.ROOT, "AO cache check: %d block states, %d faces with ambient occlusion, %d lit wrong",
                states, faces, lines.size());
        lines.addFirst(summary);
        Path file = minecraft.gameDirectory.toPath().resolve("ao_cache_check.txt");
        try {
            Files.write(file, lines);
        } catch (IOException exception) {
            JustBelts.LOGGER.error("Could not write the AO cache check", exception);
        }
        JustBelts.LOGGER.info("{}, written to {}", summary, file.toAbsolutePath());
        minecraft.stop();
    }

    /** Returns the number of faces with ambient occlusion. */
    private static int check(Minecraft minecraft, ClientLevel level, BlockPos at, BlockState state, List<String> lines)
            throws ReflectiveOperationException {
        BlockStateModel model = minecraft.getModelManager().getBlockStateModelSet().get(state);
        List<BlockStateModelPart> parts = new ArrayList<>();
        model.collectParts(level, at, state, RandomSource.create(state.getSeed(at)), parts);
        // same order as ModelBlockRenderer.tesselateAmbientOcclusion: culled faces first, then the rest
        List<BakedQuad> quads = new ArrayList<>();
        for (BlockStateModelPart part : parts) {
            if (part.ambientOcclusion() == net.minecraft.util.TriState.FALSE) {
                continue;
            }
            for (Direction direction : DIRECTIONS) {
                part.getQuads(direction).stream().filter(quad -> quad.materialInfo().ambientOcclusion()).forEach(quads::add);
            }
            part.getQuads(null).stream().filter(quad -> quad.materialInfo().ambientOcclusion()).forEach(quads::add);
        }
        if (quads.isEmpty()) {
            return 0;
        }
        BlockModelLighter lighter = EnhancedBlockModelLighter.newInstance();
        lighter.reset();
        poison();
        List<QuadInstance> together = new ArrayList<>();
        for (BakedQuad quad : quads) {
            QuadInstance instance = new QuadInstance();
            lighter.prepareQuadAmbientOcclusion(level, state, at, quad, instance);
            together.add(instance);
        }
        for (int index = 0; index < quads.size(); index++) {
            BakedQuad quad = quads.get(index);
            QuadInstance alone = new QuadInstance();
            lighter.reset();
            lighter.prepareQuadAmbientOcclusion(level, state, at, quad, alone);
            QuadInstance first = together.get(index);
            for (int vertex = 0; vertex < 4; vertex++) {
                if (first.getBrightness(vertex) != alone.getBrightness(vertex) || first.getLightCoords(vertex) != alone.getLightCoords(vertex)) {
                    lines.add(String.format(Locale.ROOT, "%s face %s texture %s shade %s", state, quad.direction().getSerializedName(),
                            quad.materialInfo().sprite().contents().name(), quad.materialInfo().shadeDirectionOverride()));
                    break;
                }
            }
        }
        return quads.size();
    }

    /** Fills the cache with invalid values. */
    private static void poison() throws ReflectiveOperationException {
        Field cacheField = EnhancedBlockModelLighter.class.getDeclaredField("AO_OBJECT_CACHE");
        cacheField.setAccessible(true);
        Object objects = ((ThreadLocal<?>) cacheField.get(null)).get();
        var accessor = objects.getClass().getDeclaredMethod("calculator");
        accessor.setAccessible(true);
        Object calculator = accessor.invoke(objects);
        Field facesField = calculator.getClass().getDeclaredField("aoFaces");
        facesField.setAccessible(true);
        for (Object face : (Object[]) facesField.get(calculator)) {
            for (int corner = 0; corner < 4; corner++) {
                Field brightness = face.getClass().getDeclaredField("brightness" + corner);
                brightness.setAccessible(true);
                brightness.setFloat(face, 0.123F);
                Field lightmap = face.getClass().getDeclaredField("lightmap" + corner);
                lightmap.setAccessible(true);
                lightmap.setInt(face, 0x00500050);
            }
        }
    }
}
