package com.skottie.justbelts.client.conveyor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.client.platform.RenderKey;
import com.skottie.justbelts.common.ColorLanguage;
import com.skottie.justbelts.conveyor.BeltEnd;
import com.skottie.justbelts.conveyor.BeltEnds;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltLinks;
import com.skottie.justbelts.conveyor.BeltRoute;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltItem;
import com.skottie.justbelts.registry.ModDataComponents;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Previews the route while a belt item is held. Green blocks are free, red ones are blocked. Everything is red if the
 * route cannot be built. Routes over {@link BeltRoute#MAX_LENGTH} are only red past the limit.
 */
public final class BeltRouteOverlay {
    private static final RenderKey<Preview> PREVIEW = ClientPlatform.INSTANCE.renderKey(JustBelts.id("belt_route_preview"));
    private static final int FREE = ColorLanguage.PLACEABLE;
    private static final int BLOCKED = ColorLanguage.WRONG;

    private BeltRouteOverlay() {
    }

    /** {@code clear} is true if nothing but the length prevents building. */
    private record Preview(List<BeltRoute.Step> steps, List<BlockState> states, List<BeltEnds> ends, boolean clear) {
    }

    private static List<BlockState> states(List<BeltRoute.Step> steps, BeltBlock block) {
        List<BlockState> states = new ArrayList<>(steps.size());
        for (BeltRoute.Step step : steps) {
            states.add(block.defaultBlockState().setValue(BeltBlock.FACING, step.facing()).setValue(BeltBlock.SHAPE, step.shape()));
        }
        return states;
    }

    /** Belt ends as they will look once built. */
    private static List<BeltEnds> ends(ClientLevel level, List<BeltRoute.Step> steps, BeltBlock block) {
        Map<Long, Integer> planned = new HashMap<>();
        for (BeltRoute.Step step : steps) {
            planned.put(step.pos().asLong(), BeltLinks.pack(step.facing(), step.shape(), block.tier()));
        }
        BeltLinks.Lookup belts = BeltRoute.withBelts(BeltRoute.lookup(level), planned, false);
        List<BeltEnds> ends = new ArrayList<>(steps.size());
        for (BeltRoute.Step step : steps) {
            long pos = step.pos().asLong();
            BeltEnds built = BeltEnds.of(belts, pos, planned.get(pos));
            ends.add(new BeltEnds(shown(built.back(), step.shape()), shown(built.front(), step.shape())));
        }
        return ends;
    }

    /** Outlines have no caps, so free ends are drawn plain or round. */
    private static BeltEnd shown(BeltEnd end, BeltShape shape) {
        return end != BeltEnd.CAP ? end : shape.isRamp() ? BeltEnd.ROUND : BeltEnd.PLAIN;
    }

    public static void onExtract(LevelRenderState levelState) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;
        if (level == null || player == null) {
            return;
        }
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof BeltItem item)) {
            return;
        }
        BeltRoute.Anchor start = stack.get(ModDataComponents.BELT_START.get());
        if (start == null) {
            return;
        }
        BeltItem.Aim aim = BeltItem.aim(player, 1, start);
        BeltRoute.Route route = item.route(level, player, start, aim);
        BeltBendControl.shown(route.bend());
        Component refused = BeltItem.refusal(level, route);
        if (refused != null) {
            minecraft.gui.hud.setOverlayMessage(refused, false);
        }
        BeltBlock block = (BeltBlock) item.getBlock();
        ClientPlatform.INSTANCE.putRenderData(levelState, PREVIEW, new Preview(route.steps(), states(route.steps(), block),
                ends(level, route.steps(), block), route.clear() && item.hasBelts(player, item.needed(level, route))));
    }

    public static void onSubmit(LevelRenderState levelState, PoseStack poseStack, SubmitNodeCollector collector) {
        Preview preview = ClientPlatform.INSTANCE.renderData(levelState, PREVIEW);
        if (preview == null) {
            return;
        }
        Vec3 camera = levelState.cameraRenderState.pos;
        for (int i = 0; i < preview.steps().size(); i++) {
            BeltRoute.Step step = preview.steps().get(i);
            boolean fits = i < BeltRoute.MAX_LENGTH && preview.clear() && step.free();
            BeltOutline.submitPreview(collector, poseStack, camera, step.pos(), preview.states().get(i), preview.ends().get(i), fits ? FREE : BLOCKED);
        }
    }
}
