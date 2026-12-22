package com.skottie.justbelts.client.model;

import java.util.List;
import java.util.Map;

import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.ShadeMode;
import net.fabricmc.fabric.api.client.renderer.v1.model.MeshQuadCollection;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelDebugName;
import net.minecraft.client.resources.model.cuboid.CuboidFace;
import net.minecraft.client.resources.model.cuboid.CuboidModelElement;
import net.minecraft.client.resources.model.cuboid.UnbakedCuboidGeometry;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.geometry.UnbakedGeometry;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;

/** Bakes cuboid models with {@link FaceData} on Fabric. Faces without extra data are the same as in vanilla. */
final class FaceDataGeometry implements UnbakedGeometry {
    /** Null means no cull face. */
    private static final Direction[] CULL_FACES = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH,
            Direction.WEST, Direction.EAST};

    private final List<CuboidModelElement> elements;
    private final List<Map<Direction, FaceData>> faceData;

    FaceDataGeometry(List<CuboidModelElement> elements, List<Map<Direction, FaceData>> faceData) {
        this.elements = elements;
        this.faceData = faceData;
    }

    @Override
    public QuadCollection bake(TextureSlots slots, ModelBaker baker, ModelState state, ModelDebugName name) {
        MutableMesh baked = Renderer.get().mutableMesh();
        QuadEmitter emitter = baked.emitter();
        for (int index = 0; index < elements.size(); index++) {
            CuboidModelElement element = elements.get(index);
            for (Map.Entry<Direction, CuboidFace> face : element.faces().entrySet()) {
                FaceData data = faceData.get(index).getOrDefault(face.getKey(), FaceData.DEFAULT);
                // bake faces one by one to know which quad belongs to which face
                CuboidModelElement single = new CuboidModelElement(element.from(), element.to(), Map.of(face.getKey(), face.getValue()),
                        element.rotation(), element.shadeDirectionOverride(), element.lightEmission());
                QuadCollection quads = UnbakedCuboidGeometry.bake(List.of(single), slots, baker, state, name);
                for (Direction cull : CULL_FACES) {
                    for (BakedQuad quad : quads.getQuads(cull)) {
                        emit(emitter, quad, cull, data);
                    }
                }
            }
        }
        return new MeshQuadCollection(baked.immutableCopy());
    }

    private static void emit(QuadEmitter emitter, BakedQuad quad, Direction cull, FaceData data) {
        emitter.cullFace(cull);
        emitter.fromBakedQuad(quad);
        emitter.shadeMode(ShadeMode.VANILLA);
        if (data.color() != FaceData.DEFAULT.color()) {
            emitter.color(data.color(), data.color(), data.color(), data.color());
        }
        int lightEmission = Math.max(quad.materialInfo().lightEmission(), data.lightEmission());
        if (lightEmission != quad.materialInfo().lightEmission()) {
            int light = LightCoordsUtil.pack(lightEmission, lightEmission);
            emitter.lightmap(light, light, light, light);
            emitter.emissive(lightEmission == 15);
        }
        if (!data.ambientOcclusion()) {
            emitter.ambientOcclusion(TriState.FALSE);
        }
        emitter.emit();
    }
}
