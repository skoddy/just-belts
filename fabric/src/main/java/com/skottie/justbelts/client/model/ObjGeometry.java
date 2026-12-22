package com.skottie.justbelts.client.model;

import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.platform.Transparency;

import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadAtlas;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.model.MeshQuadCollection;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelDebugName;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.geometry.UnbakedGeometry;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;

/**
 * Bakes a {@code neoforge:obj} model on Fabric, matching NeoForge's OBJ loader. Uses a Fabric mesh, because vanilla
 * quads cannot store the vertex colors ({@code Kd}) and normals. An emission ({@code Ka}) of 15 renders at full
 * brightness.
 */
final class ObjGeometry implements UnbakedGeometry {
    private final ObjMesh mesh;

    ObjGeometry(ObjMesh mesh) {
        this.mesh = mesh;
    }

    @Override
    public QuadCollection bake(TextureSlots slots, ModelBaker baker, ModelState state, ModelDebugName name) {
        MutableMesh baked = Renderer.get().mutableMesh();
        QuadEmitter emitter = baked.emitter();
        Map<String, Material.Baked> materials = new HashMap<>();
        for (ObjMesh.Quad quad : mesh.quads(state.transformation())) {
            Material.Baked material = materials.computeIfAbsent(quad.texture(), slot -> baker.materials().resolveSlot(slots, slot, name));
            TextureAtlasSprite sprite = material.sprite();
            for (int vertex = 0; vertex < 4; vertex++) {
                emitter.pos(vertex, quad.positions()[vertex]);
                emitter.normal(vertex, quad.normals()[vertex]);
                emitter.color(vertex, quad.colors()[vertex]);
                emitter.uv(vertex, sprite.getU(quad.u()[vertex]), sprite.getV(quad.v()[vertex]));
            }
            int light = LightCoordsUtil.pack(quad.lightEmission(), quad.lightEmission());
            emitter.lightmap(light, light, light, light);
            emitter.emissive(quad.lightEmission() == 15);
            // cullFace also sets the nominal face, which should come from the normal
            emitter.cullFace(quad.cullFace());
            emitter.nominalFace(quad.direction());
            emitter.tintIndex(quad.tintIndex());
            // unshaded quads are lit like the top face, same as in NeoForge's OBJ loader
            emitter.shadeDirectionOverride(quad.shade() ? null : Direction.UP);
            material(emitter, material);
            emitter.emit();
        }
        return new MeshQuadCollection(baked.immutableCopy());
    }

    /** Same values as {@code BakedQuad.MaterialInfo.of}. */
    static void material(QuadEmitter emitter, Material.Baked material) {
        TextureAtlasSprite sprite = material.sprite();
        QuadAtlas atlas = QuadAtlas.ofLocation(sprite.atlasLocation());
        emitter.atlas(atlas == null ? QuadAtlas.BLOCK : atlas);
        emitter.animated(sprite.contents().isAnimated());
        Transparency transparency = material.forceTranslucent() ? Transparency.TRANSLUCENT : sprite.transparency();
        emitter.chunkLayer(ChunkSectionLayer.byTransparency(transparency));
        boolean translucent = transparency.hasTranslucent();
        if (atlas == QuadAtlas.BLOCK) {
            emitter.itemRenderType(translucent ? Sheets.translucentBlockItemSheet() : Sheets.cutoutBlockItemSheet());
            emitter.itemGlintRenderType(translucent ? Sheets.translucentBlockItemGlintSheet() : Sheets.cutoutBlockItemGlintSheet());
            emitter.itemGlintSpecialRenderType(translucent ? Sheets.translucentBlockItemGlintSpecialSheet()
                    : Sheets.cutoutBlockItemGlintSpecialSheet());
        } else {
            emitter.itemRenderType(translucent ? Sheets.translucentItemSheet() : Sheets.cutoutItemSheet());
            emitter.itemGlintRenderType(translucent ? Sheets.translucentItemGlintSheet() : Sheets.cutoutItemGlintSheet());
            emitter.itemGlintSpecialRenderType(translucent ? Sheets.translucentItemGlintSpecialSheet() : Sheets.cutoutItemGlintSpecialSheet());
        }
    }
}
