package com.skottie.justbelts.client.conveyor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.conveyor.BeltTier;
import com.skottie.linecore.TransportLine;
import com.skottie.justbelts.mixin.client.TextureAtlasAccessor;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.data.AtlasIds;

/**
 * Scrolls the belt textures. Vanilla animations advance once per tick, which looks choppy, so belt sprites are excluded
 * there (see {@code SpriteAnimationMixin}) and updated once per frame here, blended between two of its frames: seen from close
 * by, a frame's step is several pixels. One atlas update covers all belts.
 */
public final class BeltSurface {
    /** A quarter texel per frame. */
    private static final int FRAMES = 64;
    /** Steps of the blend from one frame to the next, the frame time in the textures' {@code .mcmeta}. */
    static final int BLENDS = 32;
    private static final int ROUND = TransportLine.UNITS_PER_BLOCK;
    private static final BeltTier[] TIERS = BeltTier.values();

    /**
     * Scroll speed in units per tick. Uses its own clock: a full cycle is not always a whole number of ticks, and the
     * game time gets corrected by the server.
     */
    public static final class Glide {
        private final double speed;
        private double way;
        private int frame;
        private int blend;

        private Glide(double speed) {
            this.speed = speed;
        }
    }

    private static final List<Glide> GLIDES = new ArrayList<>();
    private static final Glide[] OF_TIER = new Glide[TIERS.length];

    static {
        for (BeltTier tier : TIERS) {
            OF_TIER[tier.ordinal()] = add(tier.speed());
        }
    }

    private BeltSurface() {
    }

    /** Implemented by the sprite animation mixin. */
    public interface Scrolling {
        @Nullable Glide justbelts$glide();

        void justbelts$markGlide(Glide glide);

        /** @param blend how far on to the next frame, of {@link #BLENDS} */
        void justbelts$show(int frame, int blend);
    }

    private static Glide add(double speed) {
        Glide glide = new Glide(speed);
        GLIDES.add(glide);
        return glide;
    }

    /** Null if the texture is not a belt surface. */
    public static @Nullable Glide glideOf(String path) {
        BeltTier tier = tierOf(path);
        return tier == null ? null : OF_TIER[tier.ordinal()];
    }

    /** Null if the texture is not a belt surface. */
    private static @Nullable BeltTier tierOf(String path) {
        for (BeltTier tier : TIERS) {
            if (path.startsWith("block/" + tier.name().toLowerCase(Locale.ROOT) + "_belt")) {
                return tier;
            }
        }
        return null;
    }

    public static void onClientTick() {
        if (!Minecraft.getInstance().isPaused()) {
            for (Glide glide : GLIDES) {
                glide.way = (glide.way + glide.speed) % ROUND;
            }
        }
    }

    public static void onExtract(DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return;
        }
        float partial = deltaTracker.getGameTimeDeltaPartialTick(false);
        for (Glide glide : GLIDES) {
            int step = (int) ((glide.way + partial * glide.speed) / ROUND * FRAMES * BLENDS);
            glide.frame = step / BLENDS % FRAMES;
            glide.blend = step % BLENDS;
        }
        BeltProbe probe = BeltRenderer.probe();
        if (probe != null) {
            Glide simple = OF_TIER[BeltTier.SIMPLE.ordinal()];
            probe.mark("B", simple.frame * BLENDS + simple.blend);
        }
        TextureAtlas atlas = minecraft.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        TextureAtlasAccessor accessor = (TextureAtlasAccessor) atlas;
        for (SpriteContents.AnimationState state : accessor.justbelts$animationStates()) {
            Scrolling sprite = (Scrolling) state;
            Glide glide = sprite.justbelts$glide();
            if (glide != null) {
                sprite.justbelts$show(glide.frame, glide.blend);
            }
        }
        accessor.justbelts$uploadAnimationFrames();
    }
}
