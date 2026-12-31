package com.skottie.justbelts.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

/** Textured boxes for custom geometry. Vertices are counterclockwise from outside, so back faces are culled. */
public final class Quads {
    private Quads() {
    }

    /**
     * Box for block atlas render types. The UVs follow the position in the block, so the pixel grid of a 16x16 texture is
     * kept. {@code shade} holds one gray value per face, like {@code BlockModelLighter.prepareQuadFlat} without ambient
     * occlusion, so it matches block models next to it.
     */
    public static void blockBox(PoseStack.Pose pose, VertexConsumer buffer, int light, TextureAtlasSprite sprite, float[] shade, float x0, float y0,
            float z0, float x1, float y1, float z1) {
        tintedBox(pose, buffer, light, sprite, 0xFFFFFFFF, shade, x0, y0, z0, x1, y1, z1);
    }

    /** {@link #blockBox} in a color (ARGB). */
    public static void tintedBox(PoseStack.Pose pose, VertexConsumer buffer, int light, TextureAtlasSprite sprite, int color, float[] shade, float x0,
            float y0, float z0, float x1, float y1, float z1) {
        int[] colors = new int[6];
        for (int face = 0; face < colors.length; face++) {
            colors[face] = ARGB.multiply(color, ARGB.gray(shade[face]));
        }
        box(pose, buffer, light, sprite, colors, x0, y0, z0, x1, y1, z1);
    }

    /**
     * Standing strip of a curtain, without top and bottom. Its narrow sides read one column (0 to 15) of the texture each, so a
     * picture can go on round the edge.
     */
    public static void strip(PoseStack.Pose pose, VertexConsumer buffer, int light, TextureAtlasSprite sprite, float[] shade, float x0, float y0,
            float z0, float x1, float y1, float z1, int westColumn, int eastColumn) {
        float bx = Mth.floor(x0);
        float top = Mth.ceil(y1);
        float west = (westColumn + 0.5F) / 16;
        float east = (eastColumn + 0.5F) / 16;
        litQuad(pose, buffer, light, sprite, ARGB.gray(shade[0]), 0, 0, -1,
                x1, y0, z0, 1 - (x1 - bx), top - y0, x0, y0, z0, 1 - (x0 - bx), top - y0,
                x0, y1, z0, 1 - (x0 - bx), top - y1, x1, y1, z0, 1 - (x1 - bx), top - y1);
        litQuad(pose, buffer, light, sprite, ARGB.gray(shade[1]), 0, 0, 1,
                x0, y0, z1, x0 - bx, top - y0, x1, y0, z1, x1 - bx, top - y0,
                x1, y1, z1, x1 - bx, top - y1, x0, y1, z1, x0 - bx, top - y1);
        litQuad(pose, buffer, light, sprite, ARGB.gray(shade[2]), -1, 0, 0,
                x0, y0, z0, west, top - y0, x0, y0, z1, west, top - y0, x0, y1, z1, west, top - y1, x0, y1, z0, west, top - y1);
        litQuad(pose, buffer, light, sprite, ARGB.gray(shade[3]), 1, 0, 0,
                x1, y0, z1, east, top - y0, x1, y0, z0, east, top - y0, x1, y1, z0, east, top - y1, x1, y1, z1, east, top - y1);
    }

    private static void box(PoseStack.Pose pose, VertexConsumer buffer, int light, TextureAtlasSprite sprite, int[] colors, float x0, float y0,
            float z0, float x1, float y1, float z1) {
        float bx = Mth.floor(x0);
        float bz = Mth.floor(z0);
        float top = Mth.ceil(y1);
        // north, south, west, east, up, down
        litQuad(pose, buffer, light, sprite, colors[0], 0, 0, -1,
                x1, y0, z0, 1 - (x1 - bx), top - y0, x0, y0, z0, 1 - (x0 - bx), top - y0,
                x0, y1, z0, 1 - (x0 - bx), top - y1, x1, y1, z0, 1 - (x1 - bx), top - y1);
        litQuad(pose, buffer, light, sprite, colors[1], 0, 0, 1,
                x0, y0, z1, x0 - bx, top - y0, x1, y0, z1, x1 - bx, top - y0,
                x1, y1, z1, x1 - bx, top - y1, x0, y1, z1, x0 - bx, top - y1);
        litQuad(pose, buffer, light, sprite, colors[2], -1, 0, 0,
                x0, y0, z0, z0 - bz, top - y0, x0, y0, z1, z1 - bz, top - y0,
                x0, y1, z1, z1 - bz, top - y1, x0, y1, z0, z0 - bz, top - y1);
        litQuad(pose, buffer, light, sprite, colors[3], 1, 0, 0,
                x1, y0, z1, 1 - (z1 - bz), top - y0, x1, y0, z0, 1 - (z0 - bz), top - y0,
                x1, y1, z0, 1 - (z0 - bz), top - y1, x1, y1, z1, 1 - (z1 - bz), top - y1);
        litQuad(pose, buffer, light, sprite, colors[4], 0, 1, 0,
                x0, y1, z1, x0 - bx, z1 - bz, x1, y1, z1, x1 - bx, z1 - bz,
                x1, y1, z0, x1 - bx, z0 - bz, x0, y1, z0, x0 - bx, z0 - bz);
        litQuad(pose, buffer, light, sprite, colors[5], 0, -1, 0,
                x1, y0, z1, x1 - bx, 1 - (z1 - bz), x0, y0, z1, x0 - bx, 1 - (z1 - bz),
                x0, y0, z0, x0 - bx, 1 - (z0 - bz), x1, y0, z0, x1 - bx, 1 - (z0 - bz));
    }

    private static void litQuad(PoseStack.Pose pose, VertexConsumer buffer, int light, TextureAtlasSprite sprite, int color, float nx, float ny,
            float nz,
            float ax, float ay, float az, float au, float av, float bx, float by, float bz, float bu, float bv,
            float cx, float cy, float cz, float cu, float cv, float dx, float dy, float dz, float du, float dv) {
        litVertex(pose, buffer, light, sprite, color, nx, ny, nz, ax, ay, az, au, av);
        litVertex(pose, buffer, light, sprite, color, nx, ny, nz, bx, by, bz, bu, bv);
        litVertex(pose, buffer, light, sprite, color, nx, ny, nz, cx, cy, cz, cu, cv);
        litVertex(pose, buffer, light, sprite, color, nx, ny, nz, dx, dy, dz, du, dv);
    }

    private static void litVertex(PoseStack.Pose pose, VertexConsumer buffer, int light, TextureAtlasSprite sprite, int color, float nx,
            float ny, float nz, float x, float y, float z, float u, float v) {
        buffer.addVertex(pose, x, y, z).setColor(color).setUv(sprite.getU(u), sprite.getV(v)).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, nx, ny, nz);
    }
}
