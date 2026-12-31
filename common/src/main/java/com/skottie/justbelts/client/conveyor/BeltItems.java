package com.skottie.justbelts.client.conveyor;

import java.util.List;

import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.math.Axis;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.client.render.Quads;
import com.skottie.justbelts.client.render.TankLook;
import com.skottie.justbelts.common.Parcel;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.state.ItemClusterRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

/**
 * Renders cargo as item models. Flat items lie on the belt, everything else stands on it. The content of a tank is shown
 * in a glass block, a wrapped package as a parcel.
 * <p>Stacks show several items: flat ones are piled up like dropped items, blocks are placed side by side because two
 * on top of each other would not fit through a gate.
 */
public final class BeltItems {
    /** Max depth relative to width or height for a model to count as flat. */
    private static final double FLAT = 0.2;
    private static final double FLAT_SIZE = 7 / 16.0;
    private static final double BLOCK_SIZE = 5 / 16.0;
    /** Two of these fit side by side through a 10 px gate. */
    private static final double CLUSTER_SIZE = 4 / 16.0;
    private static final float CLUSTER_STEP = 2 / 16F;
    /** x/z positions for 2, 3 and 4 cubes, in steps. */
    private static final int[][] CLUSTERS = {{-1, 0, 1, 0}, {-1, -1, 1, -1, 0, 1}, {-1, -1, 1, -1, -1, 1, 1, 1}};
    /** Standalone model, running north. Registered by the client entry point. */
    private static final Identifier PARCEL = JustBelts.id("block/parcel");
    public static final List<Identifier> MODELS = List.of(PARCEL);
    /** Half its length along the belt. */
    private static final float PARCEL_REACH = 3.5F / 16;
    /** Gap between the glass and what is in it, as part of the glass. */
    private static final float GLASS_WALL = 0.5F / 16;
    /** Least height of a liquid as part of the glass, one pixel, or a single bucket would not show. */
    private static final float SHALLOW = 1 / 5F;
    /** Opacity of a gas in an almost empty glass. */
    private static final float THIN_GAS = 0.35F;
    /** North, south, west, east, up, down. */
    private static final float[] CONTENT_SHADE = {0.8F, 0.8F, 0.8F, 0.8F, 1, 0.5F};
    /** x/z offset per layer, so a pile looks a bit messy. */
    private static final float[] LAYER_SHIFT = {0, 0, 1 / 32F, -1 / 64F, -1 / 32F, 1 / 64F, 1 / 64F, 1 / 32F, -1 / 64F, -1 / 32F};
    private static final Int2ObjectOpenHashMap<Look> LOOKS = new Int2ObjectOpenHashMap<>();

    /**
     * @param thick   height of one flat layer
     * @param content what is in the glass, null for items
     */
    private record Look(ItemStackRenderState state, boolean flat, float scale, float lift, float thick, @Nullable TankLook content) {
        /** Number of models for a package. */
        int shown(int count) {
            return content == null ? ItemClusterRenderState.getRenderedAmount(count) : 1;
        }
    }

    private BeltItems() {
    }

    /** Draws one package at the pose origin. Skipped while the item is still unknown. */
    public static void submit(PoseStack poses, SubmitNodeCollector collector, int cargo, int light) {
        Look look = look(Parcel.kind(cargo));
        if (look == null) {
            return;
        }
        int count = Parcel.count(cargo);
        if (look.content() == null && Parcel.isWrapped(cargo)) {
            parcel(poses, collector, light);
            return;
        }
        int shown = look.shown(count);
        if (look.flat()) {
            for (int layer = 0; layer < shown; layer++) {
                one(poses, collector, look, LAYER_SHIFT[2 * layer], layer * look.thick(), LAYER_SHIFT[2 * layer + 1], 1, light);
            }
        } else if (shown == 1) {
            one(poses, collector, look, 0, 0, 0, 1, light);
            if (look.content() != null) {
                content(poses, collector, look.content(), count, light);
            }
        } else {
            // at most 4 cubes, so the two largest stack sizes look the same
            int[] places = CLUSTERS[Math.min(shown, 4) - 2];
            float small = (float) (CLUSTER_SIZE / BLOCK_SIZE);
            for (int i = 0; i < places.length; i += 2) {
                one(poses, collector, look, places[i] * CLUSTER_STEP, 0, places[i + 1] * CLUSTER_STEP, small, light);
            }
        }
    }

    /** Max distance from the package center to its edge along the belt. 0 if the item is unknown. */
    static float reach(int cargo) {
        Look look = look(Parcel.kind(cargo));
        if (look == null) {
            return 0;
        }
        if (look.content() == null && Parcel.isWrapped(cargo)) {
            return PARCEL_REACH;
        }
        int shown = look.shown(Parcel.count(cargo));
        if (look.flat()) {
            return (float) (FLAT_SIZE / 2) + (shown > 1 ? 1 / 32F : 0);
        }
        return shown == 1 ? (float) (BLOCK_SIZE / 2) : CLUSTER_STEP + (float) (CLUSTER_SIZE / 2);
    }

    private static void one(PoseStack poses, SubmitNodeCollector collector, Look look, float x, float y, float z, float size, int light) {
        float scale = look.scale() * size;
        poses.pushPose();
        poses.translate(x, y + look.lift() * size, z);
        poses.scale(scale, scale, scale);
        if (look.flat()) {
            poses.mulPose(Axis.XP.rotationDegrees(-90));
        }
        look.state().submit(poses, collector, light, OverlayTexture.NO_OVERLAY, 0);
        poses.popPose();
    }

    private static void parcel(PoseStack poses, SubmitNodeCollector collector, int light) {
        BlockStateModelPart model = ClientPlatform.INSTANCE.standaloneModel(PARCEL);
        if (model == null) {
            return;
        }
        collector.submitCustomGeometry(poses, RenderTypes.solidMovingBlock(), (pose, buffer) -> {
            QuadInstance instance = new QuadInstance();
            instance.setLightCoords(light);
            instance.setOverlayCoords(OverlayTexture.NO_OVERLAY);
            for (BakedQuad quad : model.getQuads(null)) {
                // turns with the package, so not by the side of the world
                instance.setColor(ARGB.gray(quad.direction() == Direction.UP ? 1 : 0.8F));
                buffer.putBakedQuad(pose, quad, instance);
            }
        });
    }

    /** Fills the glass with {@code count} of at most {@link Parcel#MAX_COUNT} units. */
    private static void content(PoseStack poses, SubmitNodeCollector collector, TankLook content, int count, int light) {
        float full = count / (float) Parcel.MAX_COUNT;
        float top = GLASS_WALL + (content.gas() ? 1 : Math.max(SHALLOW, full)) * (1 - 2 * GLASS_WALL);
        int color = content.gas() ? ARGB.multiplyAlpha(content.color(), Mth.lerp(full, THIN_GAS, 1)) : content.color();
        int lit = LightCoordsUtil.pack(Math.max(LightCoordsUtil.block(light), content.light()), LightCoordsUtil.sky(light));
        float width = (float) BLOCK_SIZE;
        poses.pushPose();
        poses.translate(-width / 2, 0, -width / 2);
        poses.scale(width, width, width);
        collector.submitCustomGeometry(poses, RenderTypes.translucentMovingBlock(), (pose, buffer) -> Quads.tintedBox(pose, buffer, lit,
                content.sprite(), color, CONTENT_SHADE, GLASS_WALL, GLASS_WALL, GLASS_WALL, 1 - GLASS_WALL, top, 1 - GLASS_WALL));
        poses.popPose();
    }

    /** Cached per cargo id. */
    private static @Nullable Look look(int cargo) {
        Look known = LOOKS.get(cargo);
        if (known != null) {
            return known;
        }
        ItemStack stack = ClientBelts.item(cargo);
        Minecraft minecraft = Minecraft.getInstance();
        if (stack == null || stack.isEmpty() || minecraft.level == null) {
            return null;
        }
        TankLook content = TankLook.of(stack);
        ItemStackRenderState state = new ItemStackRenderState();
        minecraft.getItemModelResolver().updateForTopItem(state, content == null ? stack : new ItemStack(Items.GLASS), ItemDisplayContext.FIXED, minecraft.level, null, 0);
        if (state.isEmpty()) {
            return null;
        }
        AABB box = state.getModelBoundingBox();
        boolean flat = box.getZsize() <= FLAT * Math.max(box.getXsize(), box.getYsize());
        double widest = Math.max(box.getXsize(), flat ? box.getYsize() : Math.max(box.getYsize(), box.getZsize()));
        float scale = widest <= 0 ? 1 : (float) ((flat ? FLAT_SIZE : BLOCK_SIZE) / widest);
        // lying flat, the model's back (min z) touches the belt
        float lift = (float) -(flat ? box.minZ : box.minY) * scale;
        Look look = new Look(state, flat, scale, lift, (float) box.getZsize() * scale, content);
        LOOKS.put(cargo, look);
        return look;
    }

    /** Cargo ids are only valid within one level. */
    static void forget() {
        LOOKS.clear();
    }
}
