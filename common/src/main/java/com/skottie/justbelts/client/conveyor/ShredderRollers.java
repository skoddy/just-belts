package com.skottie.justbelts.client.conveyor;

import java.util.ArrayList;
import java.util.List;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.client.platform.RenderKey;
import com.skottie.justbelts.client.render.Quads;
import com.skottie.justbelts.conveyor.CargoShredderBlock;
import com.skottie.justbelts.conveyor.LiftEndChanges;

import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * Draws the toothed rollers of shredders, turning or standing still. They are not in the block model. The block has no block
 * entity, so shredders in chunks that were already there are found by looking through the sections nearby.
 */
public final class ShredderRollers {
    private static final SpriteId COPPER = Sheets.BLOCKS_MAPPER.apply(JustBelts.id("shredder_copper"));
    private static final SpriteId STEEL = Sheets.BLOCKS_MAPPER.apply(JustBelts.id("shredder_steel"));
    private static final SpriteId CORE = Sheets.BLOCKS_MAPPER.apply(JustBelts.id("shredder_core"));
    private static final RenderKey<List<Rollers>> ROLLERS = ClientPlatform.INSTANCE.renderKey(JustBelts.id("shredder_rollers"));
    /** Same as for packages. */
    private static final double DRAW_DISTANCE = 48;
    private static final int SEARCH_TICKS = 10;
    /** A little further than drawn, so none appears late. */
    private static final int SEARCH_DISTANCE = 56;
    /** Same measures as the item's rollers, for an opening to the north. */
    private static final float[] CENTER_X = {5.25F / 16F, 10.75F / 16F};
    private static final float CENTER_Z = 5.9F / 16F;
    private static final float CORE_FROM = 3 / 16F;
    private static final float CORE_TO = 13 / 16F;
    private static final float CORE_HALF = 1.1F / 16F;
    private static final int RINGS = 5;
    private static final float RING_FROM = 3.1F / 16F;
    private static final float RING_STEP = 1.97F / 16F;
    private static final float RING_WIDTH = 1.75F / 16F;
    private static final float RING_HALF = 1.75F / 16F;
    private static final float EIGHTH = Mth.PI / 4;
    /** Radians per tick. */
    private static final float SPEED = 0.12F;
    private static final Direction[] FACES = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.UP, Direction.DOWN};
    /** Current angle by position. */
    private static final Long2FloatOpenHashMap ANGLES = new Long2FloatOpenHashMap();
    private static int untilSearch;

    private ShredderRollers() {
    }

    private record Rollers(float x, float y, float z, float yaw, float angle, int light, CardinalLighting lighting) {
    }

    public static void onClientTick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            LiftEndChanges.shredders().clear();
            ANGLES.clear();
        } else if (--untilSearch <= 0) {
            untilSearch = SEARCH_TICKS;
            search(minecraft.level, minecraft.gameRenderer.getMainCamera().blockPosition());
        }
        ShredderSound.onClientTick();
    }

    private static void search(ClientLevel level, BlockPos around) {
        SectionPos low = SectionPos.of(around.offset(-SEARCH_DISTANCE, -SEARCH_DISTANCE, -SEARCH_DISTANCE));
        SectionPos high = SectionPos.of(around.offset(SEARCH_DISTANCE, SEARCH_DISTANCE, SEARCH_DISTANCE));
        for (int x = low.x(); x <= high.x(); x++) {
            for (int z = low.z(); z <= high.z(); z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                for (int y = Math.max(low.y(), level.getMinSectionY()); chunk != null && y <= Math.min(high.y(), level.getMaxSectionY()); y++) {
                    // only checks the kinds of blocks in the section
                    if (chunk.getSection(level.getSectionIndexFromSectionY(y)).maybeHas(ShredderRollers::isShredder)) {
                        for (BlockPos pos : BlockPos.betweenClosed(x << 4, y << 4, z << 4, (x << 4) + 15, (y << 4) + 15, (z << 4) + 15)) {
                            if (isShredder(chunk.getBlockState(pos))) {
                                LiftEndChanges.shredders().add(pos.asLong());
                            }
                        }
                    }
                }
            }
        }
    }

    private static boolean isShredder(BlockState state) {
        return state.getBlock() instanceof CargoShredderBlock;
    }

    public static void onExtract(LevelRenderState levelState, DeltaTracker deltaTracker) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || LiftEndChanges.shredders().isEmpty()) {
            return;
        }
        Vec3 camera = levelState.cameraRenderState.pos;
        float turn = Minecraft.getInstance().isPaused() ? 0 : deltaTracker.getGameTimeDeltaTicks() * SPEED;
        List<Rollers> drawn = new ArrayList<>();
        for (LongIterator shredders = LiftEndChanges.shredders().iterator(); shredders.hasNext(); ) {
            long at = shredders.nextLong();
            BlockPos pos = BlockPos.of(at);
            BlockState state = level.getBlockState(pos);
            if (!isShredder(state)) {
                shredders.remove();
                ANGLES.remove(at);
            } else if (pos.distToCenterSqr(camera) <= DRAW_DISTANCE * DRAW_DISTANCE) {
                float angle = ANGLES.get(at) + (CargoShredderBlock.turns(state) ? turn : 0);
                ANGLES.put(at, angle % Mth.TWO_PI);
                Direction mouth = state.getValue(CargoShredderBlock.FACING);
                drawn.add(new Rollers((float) (pos.getX() - camera.x), (float) (pos.getY() - camera.y), (float) (pos.getZ() - camera.z),
                        (float) Math.toRadians(180 - mouth.toYRot()), angle, LevelRenderer.getLightCoords(level, pos.relative(mouth)),
                        level.cardinalLighting()));
            }
        }
        if (!drawn.isEmpty()) {
            ClientPlatform.INSTANCE.putRenderData(levelState, ROLLERS, drawn);
        }
    }

    public static void onSubmit(LevelRenderState levelState, PoseStack poses, SubmitNodeCollector collector) {
        List<Rollers> drawn = ClientPlatform.INSTANCE.renderData(levelState, ROLLERS);
        if (drawn == null) {
            return;
        }
        TextureAtlasSprite copper = Minecraft.getInstance().getAtlasManager().get(COPPER);
        TextureAtlasSprite steel = Minecraft.getInstance().getAtlasManager().get(STEEL);
        TextureAtlasSprite core = Minecraft.getInstance().getAtlasManager().get(CORE);
        for (Rollers rollers : drawn) {
            poses.pushPose();
            poses.translate(rollers.x() + 0.5F, rollers.y(), rollers.z() + 0.5F);
            poses.mulPose(new Quaternionf().rotationY(rollers.yaw()));
            poses.translate(-0.5F, 0, -0.5F);
            collector.submitCustomGeometry(poses, RenderTypes.solidMovingBlock(), (pose, buffer) -> {
                for (int roller = 0; roller < CENTER_X.length; roller++) {
                    // both pull inwards
                    float angle = roller == 0 ? -rollers.angle() : rollers.angle();
                    box(rollers, pose, buffer, core, roller, angle, CORE_FROM, CORE_TO, CORE_HALF);
                    for (int ring = 0; ring < RINGS; ring++) {
                        float y = RING_FROM + ring * RING_STEP;
                        // neighbors have the other color and are turned by half a tooth
                        boolean even = (ring + roller) % 2 == 0;
                        float turned = angle + (even ? 0 : EIGHTH / 2);
                        for (int square = 0; square < 2; square++) {
                            box(rollers, pose, buffer, even ? copper : steel, roller, turned + square * EIGHTH, y, y + RING_WIDTH, RING_HALF);
                        }
                    }
                }
            });
            poses.popPose();
        }
    }

    /** Square across the roller's axis, turned around it. */
    private static void box(Rollers rollers, PoseStack.Pose pose, VertexConsumer buffer, TextureAtlasSprite sprite, int roller, float angle, float y0,
            float y1, float half) {
        PoseStack.Pose turned = pose.copy();
        turned.rotateAround(new Quaternionf().rotationY(angle), CENTER_X[roller], 0, CENTER_Z);
        Quads.blockBox(turned, buffer, rollers.light(), sprite, shade(rollers, angle), CENTER_X[roller] - half, y0, CENTER_Z - half,
                CENTER_X[roller] + half, y1, CENTER_Z + half);
    }

    /** Block shading per face, blended between the directions so it does not jump while turning. */
    private static float[] shade(Rollers rollers, float angle) {
        float[] shade = new float[FACES.length];
        for (int face = 0; face < FACES.length; face++) {
            Direction local = FACES[face];
            Vector3f normal = new Vector3f(local.getStepX(), local.getStepY(), local.getStepZ()).rotateY(angle + rollers.yaw());
            shade[face] = normal.x * normal.x * rollers.lighting().byFace(normal.x > 0 ? Direction.EAST : Direction.WEST)
                    + normal.y * normal.y * rollers.lighting().byFace(normal.y > 0 ? Direction.UP : Direction.DOWN)
                    + normal.z * normal.z * rollers.lighting().byFace(normal.z > 0 ? Direction.SOUTH : Direction.NORTH);
        }
        return shade;
    }
}
