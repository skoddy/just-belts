package com.skottie.justbelts.client.model;

import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import org.jspecify.annotations.Nullable;

import com.google.gson.JsonObject;
import com.skottie.justbelts.JustBelts;

import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.PreparableModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperUnbakedModel;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.client.resources.model.cuboid.UnbakedCuboidGeometry;
import net.minecraft.client.resources.model.geometry.UnbakedGeometry;
import net.minecraft.core.Direction;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;

/**
 * Loads our block models that rely on NeoForge's model loading on Fabric: OBJ models ({@code "loader": "neoforge:obj"},
 * {@link ObjMesh}) and models with {@code neoforge_data} ({@link FaceData}).
 * <p>Vanilla reads these files too, but without the extra data. The model loading plugin replaces only the geometry
 * ({@link ObjGeometry}, {@link FaceDataGeometry}), everything else is kept. Child models inherit it as usual.
 */
public final class NeoForgeModels {
    private static final FileToIdConverter MODELS = FileToIdConverter.json("models");
    /** NeoForge keys that are not supported here. None of our models use them. */
    private static final Set<String> NOT_READ = Set.of("transform", "render_type", "visibility");

    /** By model id. */
    record Prepared(Map<Identifier, ObjMesh> meshes, Map<Identifier, List<Map<Direction, FaceData>>> faceData) {
    }

    private NeoForgeModels() {
    }

    public static void register() {
        PreparableModelLoadingPlugin.register(NeoForgeModels::load, NeoForgeModels::initialize);
    }

    private static CompletableFuture<Prepared> load(PreparableReloadListener.SharedState state, Executor executor) {
        return CompletableFuture.supplyAsync(() -> read(state.resourceManager()), executor);
    }

    /** Unreadable files are logged and use the vanilla result. */
    private static Prepared read(ResourceManager resources) {
        Map<Identifier, ObjMesh> meshes = new HashMap<>();
        Map<ObjMesh.Settings, ObjMesh> bySettings = new HashMap<>();
        Map<Identifier, List<Map<Direction, FaceData>>> faceData = new HashMap<>();
        Map<Identifier, Resource> files = resources.listResources("models",
                file -> file.getNamespace().equals(JustBelts.MODID) && file.getPath().endsWith(".json"));
        for (Map.Entry<Identifier, Resource> file : files.entrySet()) {
            Identifier model = MODELS.fileToId(file.getKey());
            try (Reader reader = file.getValue().openAsReader()) {
                JsonObject json = GsonHelper.parse(reader);
                warnNotRead(model, json);
                ObjMesh.Settings settings = ObjMesh.Settings.of(json);
                if (settings != null) {
                    ObjMesh mesh = bySettings.get(settings);
                    if (mesh == null) {
                        mesh = ObjMesh.read(settings, resources::openAsReader);
                        bySettings.put(settings, mesh);
                    }
                    meshes.put(model, mesh);
                    continue;
                }
                List<Map<Direction, FaceData>> data = FaceData.ofElements(json);
                if (data != null) {
                    faceData.put(model, data);
                }
            } catch (IOException | RuntimeException e) {
                JustBelts.LOGGER.error("Could not read model {} for Fabric", model, e);
            }
        }
        return new Prepared(Map.copyOf(meshes), Map.copyOf(faceData));
    }

    private static void warnNotRead(Identifier model, JsonObject json) {
        for (String key : NOT_READ) {
            if (json.has(key)) {
                JustBelts.LOGGER.warn("Model {}: '{}' is not read on Fabric", model, key);
            }
        }
    }

    private static void initialize(Prepared prepared, ModelLoadingPlugin.Context context) {
        context.modifyModelOnLoad().register((model, loading) -> {
            ObjMesh mesh = prepared.meshes().get(loading.id());
            if (mesh != null) {
                return new WithGeometry(model, new ObjGeometry(mesh));
            }
            List<Map<Direction, FaceData>> data = prepared.faceData().get(loading.id());
            if (data != null && model.geometry() instanceof UnbakedCuboidGeometry cuboid && cuboid.elements().size() == data.size()) {
                return new WithGeometry(model, new FaceDataGeometry(cuboid.elements(), data));
            }
            return model;
        });
    }

    private static final class WithGeometry extends WrapperUnbakedModel {
        private final UnbakedGeometry geometry;

        WithGeometry(UnbakedModel wrapped, UnbakedGeometry geometry) {
            super(wrapped);
            this.geometry = geometry;
        }

        @Override
        public @Nullable UnbakedGeometry geometry() {
            return geometry;
        }
    }
}
