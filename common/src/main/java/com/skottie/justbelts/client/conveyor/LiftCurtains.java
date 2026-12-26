package com.skottie.justbelts.client.conveyor;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.render.CameraView;
import com.skottie.justbelts.client.render.Quads;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.CargoJunctionBlock;
import com.skottie.justbelts.conveyor.CargoLiftBlock;
import com.skottie.justbelts.conveyor.LiftLinks;
import com.skottie.justbelts.conveyor.LiftPart;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Animated curtains in the gates of lifts, junctions and cargo ports, and the flaps in lift hatches. Client
 * only. Each strip is a damped spring, pushed by passing packages.
 * <p>Blocks without a linked belt have a static curtain in their block model.
 */
final class LiftCurtains {
    /**
     * Drawn from the block atlas with block shading, so moving strips look the same as the static ones in the block
     * model.
     */
    private static final SpriteId RUBBER = Sheets.BLOCKS_MAPPER.apply(JustBelts.id("gate_strip"));
    /** The same with a sign painted on it. */
    private static final Map<CargoJunctionBlock.Sign, SpriteId> SIGNS = new EnumMap<>(Map.of(
            CargoJunctionBlock.Sign.EQUAL, Sheets.BLOCKS_MAPPER.apply(JustBelts.id("gate_strip_equal")),
            CargoJunctionBlock.Sign.ONE, Sheets.BLOCKS_MAPPER.apply(JustBelts.id("gate_strip_one")),
            CargoJunctionBlock.Sign.TWO, Sheets.BLOCKS_MAPPER.apply(JustBelts.id("gate_strip_two")),
            CargoJunctionBlock.Sign.CROSS, Sheets.BLOCKS_MAPPER.apply(JustBelts.id("gate_strip_cross"))));
    private static final SpriteId FLAP = Sheets.BLOCKS_MAPPER.apply(JustBelts.id("gate_flap"));
    /** Order matches {@link Quads#blockBox}. */
    private static final Direction[] FACES = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.UP, Direction.DOWN};
    /** Distance of the curtain from the port's face, for a port facing north. */
    private static final float PLANE = 1.5F / 16F;
    private static final float THICKNESS = 0.4F / 16F;
    private static final float TOP = 13 / 16F;
    private static final float BOTTOM = 4.05F / 16F;
    /** Without a belt the strips reach the tunnel floor. */
    private static final float BOTTOM_FREE = 3.05F / 16F;
    private static final float[] STRIP_X = {3.05F / 16F, 5.05F / 16F, 7.05F / 16F, 9.05F / 16F, 11.05F / 16F};
    private static final float STRIP_WIDTH = 1.9F / 16F;
    /** Every other strip is slightly offset, so the strips stay distinguishable. */
    private static final float[] OUT = {0.1F / 16F, -0.1F / 16F, 0.1F / 16F, -0.1F / 16F, 0.1F / 16F};
    /** Lean while a package pushes the strip. */
    private static final float LEAN = (float) Math.toRadians(4);
    private static final float FLUTTER = (float) Math.toRadians(3.3);
    /** Flaps are shorter and need larger angles. */
    private static final float FLAP_LEAN = (float) Math.toRadians(6);
    private static final float FLAP_FLUTTER = (float) Math.toRadians(5);
    /** Distance from the curtain to the back plate. */
    static final float ENTRANCE_WALL = 3 / 16F - PLANE;
    static final float PORT_WALL = 1 / 16F - PLANE;
    /** Gap to the back plate, and how much of the overshoot bounces back. */
    private static final float CLEAR = 0.05F / 16F;
    private static final float BOUNCE = 0.6F;
    /** Radians per second. */
    private static final float[] FLUTTER_RATE = {4.1F, 5.3F, 3.6F, 4.7F, 5.9F};
    private static final float[] PHASE = {0, 2.1F, 4.4F, 1.3F, 3.6F};
    /** Spring frequency (rad/s) and damping per strip. */
    private static final float[] SPRING = {11, 12.5F, 10, 13, 11.8F};
    private static final float DAMPING = 0.2F;
    /** Delay per strip when a package has passed. */
    private static final float[] LATE = {0, 0.5F / 16F, 1 / 16F, 0.5F / 16F, 0};
    /** Distance over which the push builds up and fades. */
    private static final float EASE = 3 / 16F;
    private static final float RELEASE = 2 / 16F;
    /** How fast the flutter starts and stops, per second. */
    private static final float STIR_RATE = 8;
    /** Max simulated time per frame and step size, in seconds. */
    private static final float LONGEST_FRAME = 0.1F;
    private static final float STEP = 1 / 120F;
    private static final double NANOS = 1e9;
    /**
     * Flap layout for a port facing west: two rows of three, hinged at the north and south rim, meeting in the middle.
     */
    private static final float[] FLAP_X = {2.85F / 16F, 6 / 16F, 10.15F / 16F};
    private static final float[] FLAP_WIDTH = {3 / 16F, 4 / 16F, 3 / 16F};
    private static final float FLAP_THICKNESS = THICKNESS;
    private static final float[] FLAP_LIFT = {0.1F / 16F, -0.1F / 16F, 0.1F / 16F};
    private static final float[] HINGE_Z = {2.9F / 16F, 13.1F / 16F};
    private static final float[] TIP_Z = {7.9F / 16F, 8.1F / 16F};
    /** Flap height in the bottom and the top housing. */
    private static final float FLAPS_ON_TOP = 14.5F / 16F;
    private static final float FLAPS_ON_BOTTOM = 1.5F / 16F;
    private static final float ROW_PHASE = 1.7F;
    /** Spring states by block position. */
    private static final Long2ObjectOpenHashMap<Sway> SWAYS = new Long2ObjectOpenHashMap<>();
    private static final Long2ObjectOpenHashMap<Sway> HATCH_SWAYS = new Long2ObjectOpenHashMap<>();
    /** Same for gates, by position and side ({@link Direction#get2DDataValue}). */
    private static final Long2ObjectOpenHashMap<Sway[]> HOOD_SWAYS = new Long2ObjectOpenHashMap<>();
    private static long lastFrame;
    private static int frame;

    private LiftCurtains() {
    }

    /** A lift end, packed by {@link LiftLinks#pack}. */
    record Port(BlockPos pos, int lift) {
    }

    /** A curtain to draw. {@code inwards} is the swing direction (inlet or outlet). */
    record Curtain(float x, float y, float z, float yaw, float[] swing, boolean inwards, int light, float[] shade, float bottom,
            CargoJunctionBlock.@Nullable Sign sign) {
    }

    /** A hatch to draw. {@code swing} has the three flaps of the north row, then the south row. */
    record Hatch(float x, float y, float z, float yaw, float flaps, float[] swing, boolean upwards, int light, float[] shade) {
    }

    /**
     * A gate of a junction or cargo port. {@code lit} is the block the light is taken from, {@code wall} the
     * distance to the back plate ({@link #ENTRANCE_WALL}, {@link #PORT_WALL}).
     */
    record Hood(BlockPos pos, Direction side, boolean inwards, BlockPos lit, float wall, CargoJunctionBlock.@Nullable Sign sign) {
    }

    record Ports(List<Curtain> curtains, List<Hatch> hatches) {
    }

    /** Angle and speed per strip, plus the state of the packages inside. */
    private static final class Sway {
        final float[] angle;
        final float[] speed;
        float travel;
        int inside;
        float moving;
        int seen;

        Sway(int strips) {
            angle = new float[strips];
            speed = new float[strips];
        }
    }

    /**
     * Whether something is linked to the lift's port ({@link CargoLiftBlock#LINK}). The strips then end at the belt
     * surface.
     */
    private static boolean linked(ClientLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof CargoLiftBlock && state.getValue(CargoLiftBlock.LINK).linked();
    }

    static boolean hasCurtain(int lift) {
        LiftPart part = LiftLinks.part(lift);
        return part == LiftPart.INLET || part == LiftPart.OUTLET;
    }

    /** Advances all springs to this frame and returns what to draw. */
    static Ports ports(List<Port> ports, List<Hood> hoods, List<BeltRenderer.Parcel> parcels, Vec3 camera, ClientLevel level) {
        long start = System.nanoTime();
        float elapsed = lastFrame == 0 ? 0 : Math.min(LONGEST_FRAME, (float) ((start - lastFrame) / NANOS));
        lastFrame = start;
        float time = (float) (start % (1000 * (long) NANOS) / NANOS);
        frame++;
        Long2ObjectOpenHashMap<List<BeltRenderer.Parcel>> near = new Long2ObjectOpenHashMap<>();
        for (BeltRenderer.Parcel parcel : parcels) {
            long at = BlockPos.asLong(Mth.floor(parcel.x() + camera.x), Mth.floor(parcel.y() + camera.y), Mth.floor(parcel.z() + camera.z));
            near.computeIfAbsent(at, key -> new ArrayList<>()).add(parcel);
        }
        List<Curtain> curtains = new ArrayList<>(ports.size());
        List<Hatch> hatches = new ArrayList<>(ports.size());
        for (Port port : ports) {
            BlockPos pos = port.pos();
            int lift = port.lift();
            Direction side = LiftLinks.port(lift);
            boolean inwards = LiftLinks.part(lift) == LiftPart.INLET;
            Sway sway = SWAYS.computeIfAbsent(pos.asLong(), key -> new Sway(STRIP_X.length));
            sway.seen = frame;
            sway(sway, pos, side, inwards, camera, near, elapsed, time);
            float yaw = -side.toYRot() + 180;
            float foot = linked(level, pos) ? BOTTOM : BOTTOM_FREE;
            curtains.add(new Curtain((float) (pos.getX() - camera.x), (float) (pos.getY() - camera.y), (float) (pos.getZ() - camera.z),
                    yaw, stopped(sway.angle, inwards, foot, ENTRANCE_WALL), inwards, LevelRenderer.getLightCoords(level, pos.relative(side)),
                    shade(level, yaw), foot, null));
            // the hatch is at the top of the lower housing and at the bottom of the upper one
            boolean upwards = !LiftLinks.down(lift);
            boolean bottom = LiftLinks.part(lift) == LiftPart.bottom(LiftLinks.down(lift));
            Direction shaft = bottom ? Direction.UP : Direction.DOWN;
            float flaps = bottom ? FLAPS_ON_TOP : FLAPS_ON_BOTTOM;
            Sway hatch = HATCH_SWAYS.computeIfAbsent(pos.asLong(), key -> new Sway(2 * FLAP_X.length));
            hatch.seen = frame;
            hatchSway(hatch, pos, shaft, flaps, upwards, camera, near, elapsed, time);
            float hatchYaw = -side.toYRot() + 90;
            hatches.add(new Hatch((float) (pos.getX() - camera.x), (float) (pos.getY() - camera.y), (float) (pos.getZ() - camera.z),
                    hatchYaw, flaps, hatch.angle.clone(), upwards, LevelRenderer.getLightCoords(level, pos.relative(shaft)),
                    shade(level, hatchYaw)));
        }
        for (Hood hood : hoods) {
            BlockPos pos = hood.pos();
            Sway[] sides = HOOD_SWAYS.computeIfAbsent(pos.asLong(), key -> new Sway[4]);
            int index = hood.side().get2DDataValue();
            if (sides[index] == null) {
                sides[index] = new Sway(STRIP_X.length);
            }
            Sway sway = sides[index];
            sway.seen = frame;
            sway(sway, pos, hood.side(), hood.inwards(), camera, near, elapsed, time);
            float yaw = -hood.side().toYRot() + 180;
            curtains.add(new Curtain((float) (pos.getX() - camera.x), (float) (pos.getY() - camera.y), (float) (pos.getZ() - camera.z),
                    yaw, stopped(sway.angle, hood.inwards(), BOTTOM, hood.wall()), hood.inwards(), LevelRenderer.getLightCoords(level, hood.lit()),
                    shade(level, yaw), BOTTOM, hood.sign()));
        }
        SWAYS.values().removeIf(sway -> sway.seen != frame);
        HATCH_SWAYS.values().removeIf(sway -> sway.seen != frame);
        HOOD_SWAYS.values().removeIf(sides -> {
            boolean seen = false;
            for (int index = 0; index < sides.length; index++) {
                if (sides[index] != null && sides[index].seen != frame) {
                    sides[index] = null;
                }
                seen |= sides[index] != null;
            }
            return !seen;
        });
        return new Ports(curtains, hatches);
    }

    /**
     * Limits the swing so the strips do not clip into the back plate. Part of the overshoot bounces back, so the strips
     * of input ports still move although there is almost no room behind them.
     */
    private static float[] stopped(float[] angle, boolean inwards, float bottom, float wall) {
        float length = TOP - bottom;
        boolean south = wall > 0;
        float[] swing = new float[angle.length];
        for (int strip = 0; strip < angle.length; strip++) {
            float towards = inwards == south ? angle[strip] : -angle[strip];
            // the lower edge on the plate side hits first
            float face = THICKNESS / 2 + (south ? -OUT[strip] : OUT[strip]);
            float stop = (float) (Math.asin((Math.abs(wall) - CLEAR) / Math.hypot(length, face)) - Math.atan2(face, length));
            if (towards > stop) {
                towards = stop - BOUNCE * (towards - stop);
            }
            swing[strip] = inwards == south ? towards : -towards;
        }
        return swing;
    }

    /** Block shading per face, based on the rotated direction. The swing is ignored, as for baked quads. */
    private static float[] shade(ClientLevel level, float yaw) {
        CardinalLighting lighting = level.cardinalLighting();
        Matrix4f turn = new Matrix4f().rotationY((float) Math.toRadians(yaw));
        float[] shade = new float[FACES.length];
        Vector3f normal = new Vector3f();
        for (int face = 0; face < FACES.length; face++) {
            Direction local = FACES[face];
            turn.transformDirection(normal.set(local.getStepX(), local.getStepY(), local.getStepZ()));
            shade[face] = lighting.byFace(Direction.getApproximateNearest(normal.x, normal.y, normal.z));
        }
        return shade;
    }

    /** Advances one curtain. A package touches it from the moment its front arrives until its back has passed. */
    private static void sway(Sway sway, BlockPos pos, Direction side, boolean inwards, Vec3 camera,
            Long2ObjectOpenHashMap<List<BeltRenderer.Parcel>> near, float elapsed, float time) {
        float[] contact = new float[STRIP_X.length];
        float travel = 0;
        int inside = 0;
        for (long at : new long[] {pos.asLong(), pos.relative(side).asLong()}) {
            for (BeltRenderer.Parcel parcel : near.getOrDefault(at, List.of())) {
                double dx = parcel.x() + camera.x - pos.getX() - 0.5;
                double dz = parcel.z() + camera.z - pos.getZ() - 0.5;
                float out = (float) (dx * side.getStepX() + dz * side.getStepZ()) - (0.5F - PLANE);
                float across = (float) (dx * side.getStepZ() - dz * side.getStepX());
                if (Math.abs(across) > BeltRenderer.HALF_WIDTH) {
                    continue;
                }
                // moving up or down the shaft also counts as leaving
                float rise = Math.abs((float) (parcel.y() + camera.y - pos.getY()) - BeltBlock.SURFACE);
                float along = (inwards ? -out : out) + rise;
                float front = along + BeltRenderer.HALF_WIDTH;
                float back = along - BeltRenderer.HALF_WIDTH;
                if (front <= 0 || back >= RELEASE + LATE[2]) {
                    continue;
                }
                travel += along;
                inside++;
                for (int strip = 0; strip < contact.length; strip++) {
                    float held = Math.clamp(front / EASE, 0, 1) * Math.clamp(1 - (back - LATE[strip]) / RELEASE, 0, 1);
                    contact[strip] = Math.max(contact[strip], held);
                }
            }
        }
        springs(sway, contact, travel, inside, elapsed, time, LEAN, FLUTTER);
    }

    /** Advances the flaps of one hatch. Checks the housing and the shaft block next to it. */
    private static void hatchSway(Sway sway, BlockPos pos, Direction shaft, float plane, boolean upwards, Vec3 camera,
            Long2ObjectOpenHashMap<List<BeltRenderer.Parcel>> near, float elapsed, float time) {
        float[] contact = new float[2 * FLAP_X.length];
        float travel = 0;
        int inside = 0;
        float way = upwards ? 1 : -1;
        for (long at : new long[] {pos.asLong(), pos.relative(shaft).asLong()}) {
            for (BeltRenderer.Parcel parcel : near.getOrDefault(at, List.of())) {
                float bottom = (float) (parcel.y() + camera.y - pos.getY());
                float leading = upwards ? bottom + BeltRenderer.HEIGHT : bottom;
                float trailing = upwards ? bottom : bottom + BeltRenderer.HEIGHT;
                float front = way * (leading - plane);
                float back = way * (trailing - plane);
                if (front <= 0 || back >= RELEASE + LATE[2]) {
                    continue;
                }
                travel += way * bottom;
                inside++;
                for (int flap = 0; flap < contact.length; flap++) {
                    float held = Math.clamp(front / EASE, 0, 1) * Math.clamp(1 - (back - LATE[flap % FLAP_X.length]) / RELEASE, 0, 1);
                    contact[flap] = Math.max(contact[flap], held);
                }
            }
        }
        springs(sway, contact, travel, inside, elapsed, time, FLAP_LEAN, FLAP_FLUTTER);
    }

    /**
     * Spring step for all strips. They flutter while the packages inside are moving. Indices from 5 on are the second
     * flap row.
     */
    private static void springs(Sway sway, float[] contact, float travel, int inside, float elapsed, float time, float lean, float flutter) {
        boolean moves = inside != sway.inside || Math.abs(travel - sway.travel) > 1e-5F;
        sway.travel = travel;
        sway.inside = inside;
        sway.moving += ((moves ? 1 : 0) - sway.moving) * Math.min(1, elapsed * STIR_RATE);
        for (int strip = 0; strip < contact.length; strip++) {
            int kind = strip % FLUTTER_RATE.length;
            float phase = PHASE[kind] + strip / FLUTTER_RATE.length * ROW_PHASE;
            float target = contact[strip] * (lean + flutter * sway.moving * Mth.sin(FLUTTER_RATE[kind] * time + phase));
            float spring = SPRING[kind];
            for (float left = elapsed; left > 0; left -= STEP) {
                float step = Math.min(STEP, left);
                sway.speed[strip] += (spring * spring * (target - sway.angle[strip]) - 2 * DAMPING * spring * sway.speed[strip]) * step;
                sway.angle[strip] += sway.speed[strip] * step;
            }
        }
    }

    static void submit(Ports ports, CameraView view, PoseStack poses, SubmitNodeCollector collector) {
        Matrix4f rotation = new Matrix4f();
        RenderType solid = RenderTypes.solidMovingBlock();
        TextureAtlasSprite rubber = Minecraft.getInstance().getAtlasManager().get(RUBBER);
        TextureAtlasSprite flapSprite = Minecraft.getInstance().getAtlasManager().get(FLAP);
        for (Curtain curtain : ports.curtains()) {
            if (!view.seesBlock(curtain.x(), curtain.y(), curtain.z())) {
                continue;
            }
            TextureAtlasSprite sprite = curtain.sign() == null ? rubber : Minecraft.getInstance().getAtlasManager().get(SIGNS.get(curtain.sign()));
            poses.pushPose();
            poses.translate(curtain.x() + 0.5F, curtain.y(), curtain.z() + 0.5F);
            poses.mulPose(rotation.rotationY((float) Math.toRadians(curtain.yaw())));
            poses.translate(-0.5F, 0, -0.5F);
            for (int strip = 0; strip < STRIP_X.length; strip++) {
                float x0 = STRIP_X[strip];
                poses.pushPose();
                // rotate around the upper edge
                poses.translate(0, TOP, PLANE);
                poses.mulPose(rotation.rotationX(curtain.inwards() ? -curtain.swing()[strip] : curtain.swing()[strip]));
                poses.translate(0, -TOP, -PLANE);
                float z0 = PLANE - OUT[strip] - THICKNESS / 2;
                collector.submitCustomGeometry(poses, solid, (pose, buffer) -> Quads.blockBox(pose, buffer, curtain.light(), sprite,
                        curtain.shade(), x0, curtain.bottom(), z0, x0 + STRIP_WIDTH, TOP, z0 + THICKNESS));
                poses.popPose();
            }
            poses.popPose();
        }
        for (Hatch hatch : ports.hatches()) {
            if (!view.seesBlock(hatch.x(), hatch.y(), hatch.z())) {
                continue;
            }
            poses.pushPose();
            poses.translate(hatch.x() + 0.5F, hatch.y(), hatch.z() + 0.5F);
            poses.mulPose(rotation.rotationY((float) Math.toRadians(hatch.yaw())));
            poses.translate(-0.5F, 0, -0.5F);
            for (int flap = 0; flap < hatch.swing().length; flap++) {
                // the second row is mirrored
                boolean north = flap < FLAP_X.length;
                float hingeZ = HINGE_Z[north ? 0 : 1];
                float swing = hatch.swing()[flap] * (hatch.upwards() == north ? -1 : 1);
                float z0 = north ? hingeZ : TIP_Z[1];
                float z1 = north ? TIP_Z[0] : hingeZ;
                float x0 = FLAP_X[flap % FLAP_X.length];
                float x1 = x0 + FLAP_WIDTH[flap % FLAP_X.length];
                float hinge = hatch.flaps() + FLAP_LIFT[flap % FLAP_X.length];
                float y0 = hinge - FLAP_THICKNESS / 2;
                poses.pushPose();
                poses.translate(0, hinge, hingeZ);
                poses.mulPose(rotation.rotationX(swing));
                poses.translate(0, -hinge, -hingeZ);
                collector.submitCustomGeometry(poses, solid, (pose, buffer) -> Quads.blockBox(pose, buffer, hatch.light(), flapSprite,
                        hatch.shade(), x0, y0, z0, x1, y0 + FLAP_THICKNESS, z1));
                poses.popPose();
            }
            poses.popPose();
        }
    }
}
