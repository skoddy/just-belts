package com.skottie.justbelts.client.conveyor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.joml.Matrix4f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.client.platform.RenderKey;
import com.skottie.justbelts.conveyor.SplitterBlock;
import com.skottie.justbelts.conveyor.SplitterFiltersPayload;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Client copy of the splitter filters. Shows the first filter item of each output as a small icon on top of the block.
 */
public final class ClientSplitters {
    private static final RenderKey<List<Tag>> TAGS = ClientPlatform.INSTANCE.renderKey(JustBelts.id("splitter_filters"));
    /** Icon size. */
    private static final float PICTURE_SIZE = 3 / 16F;
    private static final float PICTURE_DEPTH = 0.002F;
    private static final float PICTURE_Y = 0.5F + PICTURE_DEPTH;
    private static final float PICTURE_Z = 3.5F / 16F - 0.5F;
    private static final double DRAW_DISTANCE = 48;

    /** Filters by splitter position, then by output belt. */
    private static final Map<Long, Map<Long, Item>> FILTERS = new HashMap<>();
    /** Splitters whose block has been seen on the client. */
    private static final Set<Long> SEEN = new HashSet<>();

    private ClientSplitters() {
    }

    private record Tag(float x, float y, float z, Direction side, ItemStackRenderState picture, int light) {
    }

    public static void handle(SplitterFiltersPayload payload) {
        for (long splitter : payload.splitters()) {
            FILTERS.remove(splitter);
        }
        for (int i = 0; i < payload.pictures().size(); i++) {
            FILTERS.computeIfAbsent(payload.filterSplitters()[i], key -> new HashMap<>()).put(payload.outputs()[i], payload.pictures().get(i));
        }
    }

    public static void onClientTick() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            FILTERS.clear();
            SEEN.clear();
        } else {
            // Only forget filters after the block was seen once, they can arrive before the block itself.
            FILTERS.keySet().removeIf(pos -> {
                if (!level.isLoaded(BlockPos.of(pos))) {
                    return false;
                }
                if (level.getBlockState(BlockPos.of(pos)).getBlock() instanceof SplitterBlock) {
                    SEEN.add(pos);
                    return false;
                }
                return SEEN.contains(pos);
            });
            SEEN.retainAll(FILTERS.keySet());
        }
    }

    public static void onExtract(LevelRenderState levelState) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || FILTERS.isEmpty()) {
            return;
        }
        Vec3 camera = levelState.cameraRenderState.pos;
        Minecraft minecraft = Minecraft.getInstance();
        List<Tag> tags = new ArrayList<>();
        for (Map.Entry<Long, Map<Long, Item>> entry : FILTERS.entrySet()) {
            BlockPos splitter = BlockPos.of(entry.getKey());
            if (splitter.distToCenterSqr(camera) > DRAW_DISTANCE * DRAW_DISTANCE) {
                continue;
            }
            for (Map.Entry<Long, Item> filter : entry.getValue().entrySet()) {
                BlockPos output = BlockPos.of(filter.getKey());
                Direction side = Direction.getNearest(output.getX() - splitter.getX(), 0, output.getZ() - splitter.getZ(), null);
                ItemStack stack = new ItemStack(filter.getValue());
                if (side != null && !stack.isEmpty()) {
                    ItemStackRenderState picture = new ItemStackRenderState();
                    minecraft.getItemModelResolver().updateForTopItem(picture, stack, ItemDisplayContext.GUI, level, null, 0);
                    tags.add(new Tag((float) (splitter.getX() + 0.5 - camera.x), (float) (splitter.getY() + 0.5 - camera.y),
                            (float) (splitter.getZ() + 0.5 - camera.z), side, picture,
                            LevelRenderer.getLightCoords(level, splitter.relative(side))));
                }
            }
        }
        if (!tags.isEmpty()) {
            ClientPlatform.INSTANCE.putRenderData(levelState, TAGS, tags);
        }
    }

    public static void onSubmit(LevelRenderState levelState, PoseStack poses, SubmitNodeCollector collector) {
        List<Tag> tags = ClientPlatform.INSTANCE.renderData(levelState, TAGS);
        if (tags == null) {
            return;
        }
        Matrix4f rotation = new Matrix4f();
        for (Tag tag : tags) {
            poses.pushPose();
            poses.translate(tag.x(), tag.y(), tag.z());
            // rotate to the output side, GUI items face south
            poses.mulPose(rotation.rotationY((float) Math.toRadians(-tag.side().toYRot() + 180)));
            poses.translate(0, PICTURE_Y, PICTURE_Z);
            // lay it flat, readable from the output side
            poses.mulPose(rotation.rotationX((float) Math.toRadians(-90)));
            poses.mulPose(rotation.rotationZ((float) Math.PI));
            poses.scale(PICTURE_SIZE, PICTURE_SIZE, PICTURE_DEPTH);
            tag.picture().submit(poses, collector, tag.light(), OverlayTexture.NO_OVERLAY, 0);
            poses.popPose();
        }
    }
}
