package com.skottie.justbelts.client.model;

import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.model.MeshQuadCollection;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.core.Direction;

/**
 * Converts baked Fabric meshes back to vanilla quads, for code that needs {@code getQuads} (store view, jam lamps).
 * Vertex colors are lost, which is fine for the port models.
 */
public final class VanillaQuads {
    private VanillaQuads() {
    }

    /** Returns {@code part} itself if it already has vanilla quads. */
    public static BlockStateModelPart of(BlockStateModelPart part, ModelBaker baker) {
        if (!(part instanceof SimpleModelWrapper wrapper) || !(wrapper.quads() instanceof MeshQuadCollection mesh)) {
            return part;
        }
        QuadCollection.Builder quads = new QuadCollection.Builder();
        QuadEmitter emitter = Renderer.get().quadEmitter(quad -> {
            TextureAtlasSprite sprite = baker.materials().spriteFinder(quad.atlas()).find(quad);
            Direction cull = quad.cullFace();
            if (cull == null) {
                quads.addUnculledFace(quad.toBakedQuad(sprite));
            } else {
                quads.addCulledFace(cull, quad.toBakedQuad(sprite));
            }
        });
        mesh.getMesh().outputTo(emitter);
        return new SimpleModelWrapper(quads.build(), wrapper.useAmbientOcclusion(), wrapper.particleMaterial());
    }
}
