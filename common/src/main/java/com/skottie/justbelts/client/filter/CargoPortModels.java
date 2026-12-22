package com.skottie.justbelts.client.filter;

import java.util.ArrayList;
import java.util.List;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.port.PortRole;

import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;

/**
 * Parts of the cargo port model for {@link StoreView}, without the belt. Modeled for a store to the north, see {@link
 * #turn}.
 */
public final class CargoPortModels {
    enum Lamp {
        NONE, IN, OUT;

        static Lamp of(PortRole role, boolean reaches) {
            if (!reaches) {
                return NONE;
            }
            return switch (role) {
                case INPUT -> IN;
                case OUTPUT -> OUT;
                case NEUTRAL -> NONE;
            };
        }
    }

    private static final Identifier HOUSING = JustBelts.id("block/cargo_port");
    private static final Identifier CURTAIN = JustBelts.id("block/cargo_port_curtain");
    private static final Identifier LAMP_NONE = JustBelts.id("block/cargo_port_lamp_none");
    private static final Identifier LAMP_IN = JustBelts.id("block/cargo_port_lamp_in");
    private static final Identifier LAMP_OUT = JustBelts.id("block/cargo_port_lamp_out");
    /** Standalone models, registered by the client entry point. */
    public static final List<Identifier> MODELS = List.of(HOUSING, CURTAIN, LAMP_NONE, LAMP_IN, LAMP_OUT);

    private CargoPortModels() {
    }

    /** Empty until the models are baked. */
    static List<BakedQuad> quads(Lamp lamp) {
        List<BakedQuad> quads = new ArrayList<>();
        for (Identifier model : List.of(HOUSING, CURTAIN, switch (lamp) {
            case NONE -> LAMP_NONE;
            case IN -> LAMP_IN;
            case OUT -> LAMP_OUT;
        })) {
            BlockStateModelPart part = ClientPlatform.INSTANCE.standaloneModel(model);
            if (part == null) {
                return List.of();
            }
            quads.addAll(part.getQuads(null));
            for (Direction direction : Direction.values()) {
                quads.addAll(part.getQuads(direction));
            }
        }
        return quads;
    }

    /**
     * Transforms the port model to {@code side} of the store with a gap of {@code gap} blocks. The store's center is
     * the origin.
     */
    static Matrix4f turn(Direction side, float gap) {
        Direction store = side.getOpposite();
        float y = (store.toYRot() + 180.0F) % 360.0F;
        Vector3f middle = new Vector3f(side.getStepX(), side.getStepY(), side.getStepZ()).mul(1.0F + gap);
        return new Matrix4f().translate(middle).rotateY((float) Math.toRadians(-y)).translate(-0.5F, -0.5F, -0.5F);
    }

    /** Center and half size of the port's housing, null until the models are baked. */
    static Vector3f @Nullable [] box(Direction side, float gap) {
        BlockStateModelPart housing = ClientPlatform.INSTANCE.standaloneModel(HOUSING);
        if (housing == null) {
            return null;
        }
        Vector3f min = new Vector3f(Float.MAX_VALUE);
        Vector3f max = new Vector3f(-Float.MAX_VALUE);
        Matrix4f turn = turn(side, gap);
        List<BakedQuad> quads = new ArrayList<>(housing.getQuads(null));
        for (Direction direction : Direction.values()) {
            quads.addAll(housing.getQuads(direction));
        }
        if (quads.isEmpty()) {
            return null;
        }
        for (BakedQuad quad : quads) {
            for (int vertex = 0; vertex < 4; vertex++) {
                Vector3f at = turn.transformPosition(new Vector3f(quad.position(vertex)));
                min.min(at);
                max.max(at);
            }
        }
        return new Vector3f[] {new Vector3f(min).add(max).mul(0.5F), new Vector3f(max).sub(min).mul(0.5F)};
    }
}
