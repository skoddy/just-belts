package com.skottie.justbelts.conveyor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.common.PlayerPlacement;
import com.skottie.justbelts.common.TooltipKeys;
import com.skottie.justbelts.port.CargoPortItem;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.registry.ModDataComponents;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Places belts as routes: the first click sets the start, the second one builds up to the targeted block. The end can
 * be far away or, with no block in view, on the level of the start. Sneak-click cancels a route, or starts one at a block
 * that reacts to a click itself, like a chest. Clicking two belts of the same line changes the tier in between ({@link BeltRoute#retier}).
 */
public class BeltItem extends BlockItem {
    /** Max distance from the player to the route's end. */
    public static final double ROUTE_REACH = 32;

    /** Half size of the center area of a face, see {@link #singleWay}. */
    private static final double MIDDLE = 2 / 16.0;

    public record Aim(BlockPos pos, Direction face, Vec3 at) {
        /** A click on top of a junction means its free side nearest to the point. Without one it stays the top. */
        static Aim of(BlockGetter level, BlockPos pos, Direction face, Vec3 at) {
            BlockState state = level.getBlockState(pos);
            if (face != Direction.UP || !(state.getBlock() instanceof CargoJunctionBlock junction)) {
                return new Aim(pos, face, at);
            }
            Vec3 middle = Vec3.atCenterOf(pos);
            Direction side = Direction.Plane.HORIZONTAL.stream().filter(free -> !junction.inUse(state, free))
                    .max(Comparator.comparingDouble(free -> at.subtract(middle).dot(Vec3.atLowerCornerOf(free.getUnitVec3i())))).orElse(face);
            return new Aim(pos, side, at);
        }
    }

    public BeltItem(Block block, Properties properties) {
        super(block, properties);
    }

    /** Tier color, unless renamed in an anvil. */
    @Override
    public Component getName(ItemStack stack) {
        return super.getName(stack).copy().withColor(((BeltBlock) getBlock()).tier().nameColor());
    }

    /**
     * Uses {@link #aim} if there is fluid in front of the clicked block. The vanilla ray passes through fluids and
     * would hit the ground below.
     */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        Aim aim = Aim.of(context.getLevel(), context.getClickedPos(), context.getClickedFace(), context.getClickLocation());
        BlockHitResult view = target(player, 1);
        if (view != null && !context.getLevel().getFluidState(view.getBlockPos()).isEmpty()) {
            aim = Aim.of(context.getLevel(), view.getBlockPos(), view.getDirection(), view.getLocation());
        }
        return click(context.getLevel(), player, context.getItemInHand(), aim);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        Aim aim = aim(player, 1, stack.get(ModDataComponents.BELT_START.get()));
        if (aim != null) {
            InteractionResult result = click(level, player, stack, aim);
            // vanilla would restore the clicked stack and overwrite the old belts returned to that slot
            return result instanceof InteractionResult.Success success ? success.heldItemTransformedTo(player.getItemInHand(hand)) : result;
        }
        if (player.isSecondaryUseActive() && stack.has(ModDataComponents.BELT_START.get())) {
            stack.remove(ModDataComponents.BELT_START.get());
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    /** Longer ray than vanilla, and it stops at fluids. */
    public static @Nullable BlockHitResult target(Player player, float partialTick) {
        Vec3 eye = player.getEyePosition(partialTick);
        Vec3 end = eye.add(player.getViewVector(partialTick).scale(ROUTE_REACH));
        BlockHitResult hit = player.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, player));
        return hit.getType() == HitResult.Type.BLOCK ? hit : null;
    }

    /**
     * Target of a click: the block in view, or with a start set and nothing in view, the point on the start's level.
     */
    public static @Nullable Aim aim(Player player, float partialTick, BeltRoute.@Nullable Anchor start) {
        BlockHitResult hit = target(player, partialTick);
        if (hit != null) {
            return Aim.of(player.level(), hit.getBlockPos(), hit.getDirection(), hit.getLocation());
        }
        if (start == null) {
            return null;
        }
        Vec3 at = pointOnLevel(player.getEyePosition(partialTick), player.getViewVector(partialTick), start.pos().getY());
        return at == null ? null : new Aim(BlockPos.containing(at.x, start.pos().getY(), at.z), Direction.UP, at);
    }

    /**
     * Direction of a single belt: towards the nearest edge of the clicked top face. The player's look decides in the
     * center and on other faces.
     */
    public static Direction singleWay(Aim aim, Direction look) {
        if (aim.face() != Direction.UP) {
            return look;
        }
        double dx = aim.at().x - (aim.pos().getX() + 0.5);
        double dz = aim.at().z - (aim.pos().getZ() + 0.5);
        if (Math.max(Math.abs(dx), Math.abs(dz)) < MIDDLE) {
            return look;
        }
        return Math.abs(dx) >= Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
    }

    /** Intersection of the view ray with height {@code y}, null beyond {@link #ROUTE_REACH}. */
    public static @Nullable BlockPos onLevel(Vec3 eye, Vec3 view, int y) {
        Vec3 at = pointOnLevel(eye, view, y);
        return at == null ? null : BlockPos.containing(at.x, y, at.z);
    }

    /** Intersection of the view ray with height {@code y}, null beyond {@link #ROUTE_REACH}. */
    private static @Nullable Vec3 pointOnLevel(Vec3 eye, Vec3 view, int y) {
        double along = view.y == 0 ? -1 : (y - eye.y) / view.y;
        return along <= 0 || along > ROUTE_REACH ? null : eye.add(view.scale(along));
    }

    private InteractionResult click(Level level, Player player, ItemStack stack, Aim aim) {
        BlockPos clicked = aim.pos();
        Direction face = aim.face();
        BeltRoute.Anchor start = stack.get(ModDataComponents.BELT_START.get());
        if (start != null && player.isSecondaryUseActive()) {
            stack.remove(ModDataComponents.BELT_START.get());
            return InteractionResult.SUCCESS;
        }
        if (start == null) {
            stack.set(ModDataComponents.BELT_START.get(), BeltRoute.start(level, clicked, face));
            BeltBends.set(player, BeltRoute.Bend.NONE);
            return InteractionResult.SUCCESS;
        }
        BeltRoute.Route route = route(level, player, start, aim);
        Component refused = refusal(level, route);
        if (refused != null) {
            player.sendOverlayMessage(refused);
            return InteractionResult.FAIL;
        }
        if (!route.placeable() || !hasBelts(player, needed(level, route))) {
            return InteractionResult.FAIL;
        }
        if (level instanceof ServerLevel server) {
            if (!lay(server, player, route, face)) {
                return InteractionResult.FAIL;
            }
            stack.remove(ModDataComponents.BELT_START.get());
        }
        return InteractionResult.SUCCESS;
    }

    /** Route from {@code start} to {@code aim}: a tier change if both are on the same line, otherwise a new route. */
    public BeltRoute.Route route(Level level, Player player, BeltRoute.Anchor start, @Nullable Aim aim) {
        if (aim == null) {
            return BeltRoute.plan(level, start, start, player.getDirection(), BeltBends.of(player));
        }
        BeltRoute.Route retier = BeltRoute.retier(level, start, aim.pos(), getBlock());
        return retier != null ? retier : BeltRoute.plan(level, start, BeltRoute.end(level, aim.pos(), aim.face()),
                singleWay(aim, player.getDirection()), BeltBends.of(player));
    }

    /** Belts needed for the route. Existing belts of this tier are free. */
    public int needed(Level level, BeltRoute.Route route) {
        return (int) route.steps().stream().limit(BeltRoute.MAX_LENGTH).filter(step -> !level.getBlockState(step.pos()).is(getBlock())).count();
    }

    /** Message for routes that are too long, too steep or turn at a port, otherwise null. */
    public static @Nullable Component refusal(Level level, BeltRoute.Route route) {
        if (route.tooLong()) {
            return Component.translatable(TooltipKeys.ROUTE_TOO_LONG, route.length(), BeltRoute.MAX_LENGTH);
        }
        if (route.tooSteep()) {
            return Component.translatable(TooltipKeys.ROUTE_TOO_STEEP);
        }
        return BeltRoute.curvesAtPort(level, route) ? Component.translatable(CargoPortItem.NO_CURVE) : null;
    }

    public boolean hasBelts(Player player, int count) {
        return player.hasInfiniteMaterials() || player.getInventory().countItem(this) >= count;
    }

    /**
     * Builds the route through {@link PlayerPlacement}. Existing belts keep their port and cargo and are returned as
     * items. Returns false without changes if the player may not build here.
     */
    private boolean lay(ServerLevel level, Player player, BeltRoute.Route route, Direction face) {
        List<ItemStack> replaced = new ArrayList<>();
        List<PlayerPlacement.Spot> blocks = new ArrayList<>();
        List<BlockPos> added = new ArrayList<>();
        for (BeltRoute.Step step : route.steps()) {
            BlockState stands = level.getBlockState(step.pos());
            if (stands.is(getBlock())) {
                continue;
            }
            if (stands.getBlock() instanceof BeltBlock) {
                replaced.add(new ItemStack(stands.getBlock()));
                blocks.add(new PlayerPlacement.Spot(step.pos(), getBlock().withPropertiesOf(stands)));
                continue;
            }
            BlockState belt = getBlock().defaultBlockState().setValue(BeltBlock.FACING, step.facing()).setValue(BeltBlock.SHAPE, step.shape());
            added.add(step.pos());
            Direction port = BeltRoute.lonePortAt(level, step.pos());
            blocks.add(new PlayerPlacement.Spot(step.pos(), port == null ? belt : belt.setValue(BeltBlock.PORT, CargoPortSide.towards(port.getOpposite()))));
        }
        if (!PlayerPlacement.place(level, player, blocks, face)) {
            return false;
        }
        if (!added.isEmpty()) {
            BeltStore.in(level).built(added.toArray(BlockPos[]::new));
        }
        if (!player.hasInfiniteMaterials()) {
            player.getInventory().clearOrCountMatchingItems(stack -> stack.is(this), false, blocks.size(), player.inventoryMenu.getCraftSlots());
            replaced.forEach(stack -> player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY));
        }
        level.playSound(null, route.steps().getLast().pos(), SoundEvents.METAL.placeSound().orElseThrow(), SoundSource.BLOCKS, 1, 1);
        return true;
    }

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
        if (slot == null && stack.has(ModDataComponents.BELT_START.get())) {
            stack.remove(ModDataComponents.BELT_START.get());
        }
    }
}
