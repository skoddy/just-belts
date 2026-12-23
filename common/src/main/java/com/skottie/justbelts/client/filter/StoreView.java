package com.skottie.justbelts.client.filter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.ToIntFunction;

import org.joml.Matrix3f;
import org.joml.Matrix3x2f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.common.ColorLanguage;
import com.skottie.justbelts.port.PortRole;
import com.skottie.justbelts.port.PortSides;
import com.skottie.justbelts.port.PortStore;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;

/**
 * Rotatable 3D view of the store behind a cargo port. Clicking a face selects the one the port connects to. Faces in
 * use are blue for input and orange for output. The ports float in front of the store, so the faces behind them stay
 * clickable.
 * <p>Rendered by {@link StoreBlockRenderer}. The projection is parallel, clicks are resolved here with the same
 * projection.
 */
final class StoreView {
    /** Pixels per block. Smaller for double chests. */
    private static final float SCALE = 46.0F;
    private static final float SCALE_PAIR = 36.0F;
    /** Distance between port and store in blocks. */
    private static final float GAP = 0.34F;
    /** Size of the face inside its selection frame. */
    private static final float FRAMED = 0.74F;
    /** Offset against z-fighting. */
    private static final float LIFT = 0.004F;
    private static final float MARK_PIXELS = 2.0F;
    private static final int TINT_ALPHA = 0x90;
    private static final int HOVER_ALPHA = 0x60;
    /** Rotation per pixel (radians), and max movement for a press to count as a click. */
    private static final float TURN = 0.012F;
    private static final double CLICK_TRAVEL = 3.0;
    private static final float START_PITCH = 0.5F;
    private static final Vector3f START_SIDE = new Vector3f(-0.6F, 0.0F, 0.8F);

    private static final int IDLE = 0xFFE4E4E4;
    private static final int FREE = 0xFF79828B;
    private static final int CLOSED = 0xFF3B3E42;
    private static final int EDGE = 0xFF16181B;
    private static final int MARK = 0xFFFFFFFF;
    private static final int LABEL_SIGN = 0xE016181B;
    private static final int REFUSED = 0xFFE04848;

    /** Clockwise from north. */
    private static final Direction[] NUMBERED = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    record Scene(Direction gate, int access, PortRole wanted, IntPredicate opens, ToIntFunction<Direction> beside) {
        int port(Direction side) {
            return beside.applyAsInt(side);
        }

        boolean has(Direction side) {
            return PortSides.present(port(side));
        }

        /** {@link PortStore#NO_ACCESS} if none. */
        int access(Direction side) {
            return side == gate ? access : PortSides.access(port(side));
        }

        PortRole role(Direction side) {
            return side == gate ? wanted : PortSides.role(port(side));
        }

        /** Port number clockwise from north, 0 if there is no port. */
        int number(Direction side) {
            int number = 0;
            for (Direction numbered : NUMBERED) {
                if (has(numbered)) {
                    number++;
                }
                if (numbered == side) {
                    return has(side) ? number : 0;
                }
            }
            return 0;
        }

        /** Numbers of all ports using this face, e.g. "1,3". */
        String numbersAt(int face) {
            StringBuilder label = new StringBuilder();
            for (Direction side : NUMBERED) {
                if (has(side) && access(side) == face) {
                    label.append(label.isEmpty() ? "" : ",").append(number(side));
                }
            }
            return label.toString();
        }

        @Nullable PortRole otherRole(int face) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                int port = port(side);
                if (side != gate && PortSides.present(port) && PortSides.access(port) == face) {
                    return PortSides.role(port);
                }
            }
            return null;
        }

        /** True for free faces and for the one already selected (which clears it). */
        boolean chooseable(int face) {
            return face == access || opens.test(face) && otherRole(face) == null;
        }
    }

    /** {@code face} is a 3D data value or -1, {@code port} is null if no port was hit. */
    record Hit(int face, @Nullable Direction port) {
    }

    private enum Kind {
        STORE, PARTNER, PORT
    }

    private record Box(Vector3f center, Vector3f half, Kind kind, @Nullable Direction side) {
    }

    private record Shown(float[] xy, Box box, Direction face) {
    }

    private float yaw;
    private float pitch = START_PITCH;
    private boolean placed;
    private boolean pressed;
    private double travel;
    /** Right edge of the last frame. */
    private int right;
    /** Visible faces of the last frame, front to back. */
    private List<Shown> shown = List.of();

    void reset(Direction gate) {
        float best = 0.0F;
        float closest = Float.MAX_VALUE;
        for (int degree = 0; degree < 360; degree++) {
            float turn = (float) Math.toRadians(degree);
            float distance = new Matrix3f().rotateY(turn).transform(new Vector3f(gate.getStepX(), 0, gate.getStepZ())).distanceSquared(START_SIDE);
            if (distance < closest) {
                closest = distance;
                best = turn;
            }
        }
        yaw = best;
        pitch = START_PITCH;
        placed = true;
    }

    boolean over(double x, double y, int left, int top) {
        return FilterWindowScreen.in(x, y, left + FilterWindowScreen.PICTURE_X, top + FilterWindowScreen.PICTURE_Y, FilterWindowScreen.PICTURE_WIDTH,
                FilterWindowScreen.PICTURE_HEIGHT);
    }

    void press() {
        pressed = true;
        travel = 0;
    }

    boolean pressed() {
        return pressed;
    }

    /** Pitch is limited to straight up and down. */
    boolean drag(double dx, double dy) {
        if (!pressed) {
            return false;
        }
        travel += Math.abs(dx) + Math.abs(dy);
        yaw += (float) dx * TURN;
        pitch = Math.clamp(pitch + (float) dy * TURN, (float) -Math.PI / 2, (float) Math.PI / 2);
        return true;
    }

    /** Returns true if it was a click and not a drag. */
    boolean release() {
        boolean click = pressed && travel < CLICK_TRAVEL;
        pressed = false;
        return click;
    }

    /** Uses the faces of the last frame. */
    Hit hit(double x, double y) {
        Shown top = x < right ? topAt((float) x, (float) y) : null;
        if (top == null) {
            return new Hit(-1, null);
        }
        return switch (top.box().kind()) {
            case STORE -> new Hit(top.face().get3DDataValue(), null);
            case PORT -> new Hit(-1, top.box().side());
            case PARTNER -> new Hit(-1, null);
        };
    }

    /** Uses the faces of the last frame. */
    private @Nullable Shown topAt(float x, float y) {
        for (Shown face : shown) {
            if (inside(face.xy(), x, y)) {
                return face;
            }
        }
        return null;
    }

    /** Draws the store in the middle of the picture's first {@code width} pixels. */
    void extract(GuiGraphicsExtractor graphics, Font font, int left, int top, int width, Scene scene, BlockPos store, int mouseX, int mouseY) {
        if (!placed) {
            reset(scene.gate());
        }
        int x0 = left + FilterWindowScreen.PICTURE_X;
        int y0 = top + FilterWindowScreen.PICTURE_Y;
        int x1 = x0 + width;
        int y1 = y0 + FilterWindowScreen.PICTURE_HEIGHT;
        right = x1;
        ClientLevel level = Minecraft.getInstance().level;
        boolean real = level != null && StoreBlockRenderer.drawable(level, store);
        Direction partner = real ? StoreBlockRenderer.partner(level, store) : null;
        float scale = partner == null ? SCALE : SCALE_PAIR;
        // double chests rotate around their common center
        Vector3f focus = partner == null ? new Vector3f() : step(partner, 0.5F);
        View view = new View(new Matrix3f().rotateX(pitch).rotateY(yaw), (x0 + x1) / 2.0F, (y0 + y1) / 2.0F, scale, focus);

        List<Box> boxes = new ArrayList<>();
        Vector3f[] outline = real ? StoreBlockRenderer.outline(level, store) : new Vector3f[] {new Vector3f(), new Vector3f(0.5F)};
        boxes.add(new Box(outline[0], outline[1], Kind.STORE, null));
        if (partner != null) {
            boxes.add(new Box(step(partner, 1.0F), new Vector3f(0.5F), Kind.PARTNER, null));
        }
        List<Direction> portSides = new ArrayList<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            Vector3f[] around = scene.has(side) ? CargoPortModels.box(side, GAP) : null;
            if (around != null) {
                boxes.add(new Box(around[0], around[1], Kind.PORT, side));
                portSides.add(side);
            }
        }
        // front to back, for mouse picking and labels
        boxes.sort(Comparator.comparingDouble(box -> -view.depth(box.center())));
        List<Shown> faces = new ArrayList<>();
        for (Box box : boxes) {
            for (Direction face : Direction.values()) {
                // skip the inner face of a double chest
                if (view.facesEye(face) && !(box.kind() == Kind.STORE && face == partner)) {
                    faces.add(new Shown(view.project(corners(box, face, 0.0F, 0.0F)), box, face));
                }
            }
        }
        shown = faces;
        Hit hit = over(mouseX, mouseY, left, top) && !pressed ? hit(mouseX, mouseY) : new Hit(-1, null);

        List<StoreBlockState.Quad> solid = new ArrayList<>();
        List<StoreBlockState.Quad> translucent = new ArrayList<>();
        float pixel = 1.0F / scale;
        for (Shown face : faces) {
            switch (face.box().kind()) {
                case STORE -> {
                    if (real) {
                        realFace(solid, translucent, face, scene, hit, pixel);
                    } else {
                        abstractFace(solid, face, scene, hit, pixel);
                    }
                }
                case PORT -> {
                    if (face.box().side() == scene.gate()) {
                        frame(solid, face.box(), face.face(), pixel, LIFT, MARK);
                    }
                }
                case PARTNER -> {
                }
            }
        }
        List<StoreBlockState.Port> ports = new ArrayList<>();
        for (Direction side : portSides) {
            boolean lit = hit.port() == side || hit.face() >= 0 && scene.access(side) == hit.face();
            CargoPortModels.Lamp lamp = CargoPortModels.Lamp.of(scene.role(side), scene.access(side) != PortStore.NO_ACCESS);
            ports.add(new StoreBlockState.Port(side, GAP, lamp, side != scene.gate() && !lit));
        }
        List<Vec3i> blocks = !real ? List.of() : partner == null ? List.of(Vec3i.ZERO) : List.of(Vec3i.ZERO, partner.getUnitVec3i());
        ClientPlatform.INSTANCE.submitPictureInPicture(graphics, new StoreBlockState(store, yaw, pitch, x0, y0, x1, y1, scale,
                new Matrix3x2f(graphics.pose()), ClientPlatform.INSTANCE.scissor(graphics),
                new StoreBlockState.Drawing(blocks, false, focus, List.copyOf(solid), List.copyOf(translucent), List.copyOf(ports))));

        // only where the port is not covered
        graphics.enableScissor(x0, y0, x1, y1);
        for (Shown face : faces) {
            if (face.box().kind() == Kind.STORE) {
                String numbers = scene.numbersAt(face.face().get3DDataValue());
                float[] middle = view.project(new Vector3f[] {faceMiddle(face.box(), face.face())});
                if (!numbers.isEmpty() && topAt(middle[0], middle[1]) == face) {
                    label(graphics, font, numbers, middle[0], middle[1]);
                }
            }
        }
        for (Box box : boxes) {
            if (box.kind() == Kind.PORT) {
                float[] middle = view.project(new Vector3f[] {box.center()});
                Shown above = topAt(middle[0], middle[1]);
                if (above != null && above.box() == box) {
                    label(graphics, font, Integer.toString(scene.number(box.side())), middle[0], middle[1]);
                }
            }
        }
        graphics.disableScissor();
    }

    private static boolean lit(Hit hit, Scene scene, int face) {
        return hit.face() == face || hit.port() != null && scene.access(hit.port()) == face;
    }

    private static int roleOf(Scene scene, int face) {
        if (scene.access() == face) {
            return roleColor(scene.wanted());
        }
        PortRole other = scene.otherRole(face);
        return other == null ? 0 : roleColor(other);
    }

    private static void abstractFace(List<StoreBlockState.Quad> solid, Shown shown, Scene scene, Hit hit, float pixel) {
        int face = shown.face().get3DDataValue();
        boolean own = scene.access() == face;
        int role = roleOf(scene, face);
        boolean closed = role == 0 && !scene.opens().test(face);
        int color = role != 0 ? role : closed ? CLOSED : FREE;
        color = shade(color, shown.face());
        if (hit.face() == face && !scene.chooseable(face)) {
            color = shade(REFUSED, shown.face());
        } else if (lit(hit, scene, face)) {
            color = mix(color, 0xFFFFFFFF, 0.3F);
        }
        Box box = shown.box();
        if (own) {
            quad(solid, corners(box, shown.face(), 0.0F, 0.0F), MARK);
            quad(solid, part(box, shown.face(), FRAMED, LIFT), color);
        } else {
            quad(solid, corners(box, shown.face(), 0.0F, 0.0F), color);
        }
        frame(solid, box, shown.face(), pixel, 2 * LIFT, EDGE);
        if (closed) {
            cross(solid, box, shown.face(), 1.5F * pixel, 2 * LIFT, EDGE);
        }
    }

    /**
     * Tints the face so the block stays visible. Blocked faces are crossed out, the selected one gets a white frame.
     */
    private static void realFace(List<StoreBlockState.Quad> solid, List<StoreBlockState.Quad> translucent, Shown shown, Scene scene, Hit hit,
            float pixel) {
        int face = shown.face().get3DDataValue();
        Box box = shown.box();
        Direction side = shown.face();
        boolean own = scene.access() == face;
        int role = roleOf(scene, face);
        boolean closed = role == 0 && !scene.opens().test(face);
        int color = role != 0 ? role : closed ? CLOSED : 0;
        if (color != 0) {
            quad(translucent, corners(box, side, 0.0F, LIFT), withAlpha(shade(color, side), TINT_ALPHA));
        }
        if (closed) {
            cross(solid, box, side, 1.5F * pixel, 2 * LIFT, EDGE);
        }
        if (own) {
            frame(solid, box, side, MARK_PIXELS * pixel, 2 * LIFT, MARK);
        }
        if (hit.face() == face && !scene.chooseable(face)) {
            quad(translucent, corners(box, side, 0.0F, 3 * LIFT), withAlpha(REFUSED, HOVER_ALPHA * 2));
        } else if (lit(hit, scene, face)) {
            quad(translucent, corners(box, side, 0.0F, 3 * LIFT), withAlpha(0xFFFFFFFF, HOVER_ALPHA));
        }
    }

    /** The dark background keeps the number readable. An outline around the digits filled their gaps. */
    private static void label(GuiGraphicsExtractor graphics, Font font, String text, float x, float y) {
        int width = font.width(text) - 1;
        int left = Math.round(x - width / 2.0F);
        int top = Math.round(y - 4);
        graphics.fill(left - 2, top - 2, left + width + 2, top + 9, LABEL_SIGN);
        graphics.text(font, text, left, top, MARK, false);
    }

    /** Parallel projection, has to match {@link StoreBlockRenderer}. */
    private record View(Matrix3f turn, float cx, float cy, float scale, Vector3f focus) {
        float[] project(Vector3f[] points) {
            float[] xy = new float[points.length * 2];
            for (int i = 0; i < points.length; i++) {
                Vector3f seen = turn.transform(new Vector3f(points[i]).sub(focus));
                xy[i * 2] = cx + seen.x * scale;
                xy[i * 2 + 1] = cy - seen.y * scale;
            }
            return xy;
        }

        /** Larger is closer. */
        float depth(Vector3f point) {
            return turn.transform(new Vector3f(point).sub(focus)).z;
        }

        boolean facesEye(Direction face) {
            return turn.transform(new Vector3f(face.getStepX(), face.getStepY(), face.getStepZ())).z > 1e-4F;
        }
    }

    private static int roleColor(PortRole role) {
        return switch (role) {
            case INPUT -> ColorLanguage.ITEMS_IN;
            case OUTPUT -> ColorLanguage.ITEMS_OUT;
            case NEUTRAL -> IDLE;
        };
    }

    /** Simple block shading. */
    private static int shade(int color, Direction face) {
        float light = switch (face) {
            case UP -> 1.0F;
            case DOWN -> 0.55F;
            case NORTH, SOUTH -> 0.85F;
            case WEST, EAST -> 0.7F;
        };
        return mix(0xFF000000, color, light);
    }

    private static int mix(int from, int to, float part) {
        int color = 0xFF000000;
        for (int shift = 0; shift < 24; shift += 8) {
            float a = from >> shift & 0xFF;
            float b = to >> shift & 0xFF;
            color |= Math.round(a + (b - a) * part) << shift;
        }
        return color;
    }

    private static int withAlpha(int color, int alpha) {
        return alpha << 24 | color & 0xFFFFFF;
    }

    private static void quad(List<StoreBlockState.Quad> quads, Vector3f[] corners, int color) {
        quads.add(new StoreBlockState.Quad(corners[0], corners[1], corners[2], corners[3], color));
    }

    private static void frame(List<StoreBlockState.Quad> quads, Box box, Direction face, float width, float lift, int color) {
        Vector3f[] outer = corners(box, face, 0.0F, lift);
        Vector3f[] inner = corners(box, face, width, lift);
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            quads.add(new StoreBlockState.Quad(outer[i], outer[j], inner[j], inner[i], color));
        }
    }

    private static void cross(List<StoreBlockState.Quad> quads, Box box, Direction face, float width, float lift, int color) {
        Vector3f[] at = part(box, face, 0.6F, lift);
        Vector3f normal = new Vector3f(face.getStepX(), face.getStepY(), face.getStepZ());
        for (int i = 0; i < 2; i++) {
            Vector3f from = at[i];
            Vector3f to = at[i + 2];
            Vector3f aside = new Vector3f(to).sub(from).cross(normal).normalize(width / 2);
            quads.add(new StoreBlockState.Quad(new Vector3f(from).add(aside), new Vector3f(to).add(aside), new Vector3f(to).sub(aside),
                    new Vector3f(from).sub(aside), color));
        }
    }

    private static Vector3f faceMiddle(Box box, Direction face) {
        return new Vector3f(box.center()).add(step(face, get(box.half(), face.getAxis())));
    }

    private static float halfAlong(Box box, Direction face, boolean u) {
        return get(box.half(), u ? uAxis(face.getAxis()) : vAxis(face.getAxis()));
    }

    private static Direction.Axis uAxis(Direction.Axis axis) {
        return axis == Direction.Axis.X ? Direction.Axis.Y : Direction.Axis.X;
    }

    private static Direction.Axis vAxis(Direction.Axis axis) {
        return axis == Direction.Axis.Z ? Direction.Axis.Y : Direction.Axis.Z;
    }

    private static Vector3f[] part(Box box, Direction face, float part, float lift) {
        return corners(box, face, (1.0F - part) * halfAlong(box, face, true), (1.0F - part) * halfAlong(box, face, false), lift);
    }

    private static Vector3f[] corners(Box box, Direction face, float inset, float lift) {
        return corners(box, face, inset, inset, lift);
    }

    private static Vector3f[] corners(Box box, Direction face, float insetU, float insetV, float lift) {
        Direction.Axis axis = face.getAxis();
        Direction.Axis u = uAxis(axis);
        Direction.Axis v = vAxis(axis);
        Vector3f middle = faceMiddle(box, face).add(step(face, lift));
        Vector3f along = axisStep(u, get(box.half(), u) - insetU);
        Vector3f across = axisStep(v, get(box.half(), v) - insetV);
        return new Vector3f[] {
                new Vector3f(middle).add(along).add(across),
                new Vector3f(middle).sub(along).add(across),
                new Vector3f(middle).sub(along).sub(across),
                new Vector3f(middle).add(along).sub(across)};
    }

    private static Vector3f step(Direction direction, float length) {
        return new Vector3f(direction.getStepX(), direction.getStepY(), direction.getStepZ()).mul(length);
    }

    private static Vector3f axisStep(Direction.Axis axis, float length) {
        return switch (axis) {
            case X -> new Vector3f(length, 0, 0);
            case Y -> new Vector3f(0, length, 0);
            case Z -> new Vector3f(0, 0, length);
        };
    }

    private static float get(Vector3f vector, Direction.Axis axis) {
        return switch (axis) {
            case X -> vector.x;
            case Y -> vector.y;
            case Z -> vector.z;
        };
    }

    private static boolean inside(float[] xy, float x, float y) {
        int n = xy.length / 2;
        boolean positive = false;
        boolean negative = false;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float cross = (xy[j * 2] - xy[i * 2]) * (y - xy[i * 2 + 1]) - (xy[j * 2 + 1] - xy[i * 2 + 1]) * (x - xy[i * 2]);
            positive |= cross > 0;
            negative |= cross < 0;
        }
        return !(positive && negative);
    }
}
