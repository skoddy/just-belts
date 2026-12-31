package com.skottie.justbelts.conveyor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.BreakAware;
import com.skottie.justbelts.platform.StateChangeAware;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.port.CargoPortBlock;
import com.skottie.justbelts.port.CargoPortMenu;
import com.skottie.justbelts.port.PortRole;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.linecore.TransportLine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Conveyor belt. No block entity: the belt is part of the {@link BeltStore} and its cargo is rendered from there. */
public class BeltBlock extends HorizontalDirectionalBlock implements BreakAware, StateChangeAware {
    private static final Codec<BeltTier> TIER_CODEC = Codec.STRING.comapFlatMap(name -> Arrays.stream(BeltTier.values())
            .filter(tier -> tier.name().equals(name)).findFirst().map(DataResult::success)
            .orElseGet(() -> DataResult.error(() -> "Unknown belt tier: " + name)), BeltTier::name);
    public static final MapCodec<BeltBlock> CODEC = RecordCodecBuilder.mapCodec(instance -> instance
            .group(propertiesCodec(), TIER_CODEC.fieldOf("tier").forGetter(BeltBlock::tier)).apply(instance, BeltBlock::new));
    public static final EnumProperty<BeltShape> SHAPE = EnumProperty.create("shape", BeltShape.class);
    /**
     * Side of the cargo port sharing this block, or a cargo sensor. Port data is in {@link
     * com.skottie.justbelts.port.PortStore}, sensors are in {@link BeltStore}.
     */
    public static final EnumProperty<CargoPortSide> PORT = EnumProperty.create("port", CargoPortSide.class);
    /**
     * Visual only: the port has no face of its store, for example because another port already uses it. With a sensor: the
     * belt is stopped.
     */
    public static final BooleanProperty UNLINKED = BooleanProperty.create("unlinked");
    /** Belt surface height in blocks. */
    public static final float SURFACE = 4 / 16F;
    /** Matches the rails of the model, facing north. The belt floats, so the box starts above the ground. */
    private static final VoxelShape THROUGH = Block.box(3, 2.4, 0, 13, 4.6, 16);
    /** Boxes approximating the outer rail of a left curve: from, to, and extent to the east. */
    private static final double[][] CURVE_STRIPS = {{0, 3, 13}, {3, 6, 12.7}, {6, 9, 11.6}, {9, 11, 9.4}, {11, 13, 7}};
    private static final Map<Direction, VoxelShape> STRAIGHTS = Shapes.rotateHorizontal(THROUGH);
    private static final Map<Direction, VoxelShape> CURVES_LEFT = curve(false);
    private static final Map<Direction, VoxelShape> CURVES_RIGHT = curve(true);
    /** Collision ignores the rails. */
    private static final VoxelShape WALKWAY = Block.box(0, 0, 0, 16, 4, 16);
    /** Stepped so it can be walked on. */
    private static final Map<Direction, VoxelShape> RAMPS = Shapes.rotateHorizontal(Shapes.or(
            Block.box(0, 0, 12, 16, 8, 16), Block.box(0, 0, 8, 16, 12, 12), Block.box(0, 0, 4, 16, 16, 8), Block.box(0, 0, 0, 16, 16, 4)));
    /** Around the marks of a sensor in both rails, for a belt facing north. Larger than the marks, so they are easy to hit. */
    private static final Map<Direction, VoxelShape> SENSORS = Shapes.rotateHorizontal(
            Shapes.or(Block.box(2.5, 2, 5, 4.5, 5, 11), Block.box(11.5, 2, 5, 13.5, 5, 11)));
    /** Makes a cargo sensor of a belt and comes back when it goes. */
    static final Item SENSOR_ITEM = Items.REDSTONE;
    private final BeltTier tier;
    /** Speed added per tick. Ground friction keeps 0.546 of it, so entities settle at belt speed. */
    private final double ridePush;

    public BeltBlock(Properties properties, BeltTier tier) {
        super(properties);
        this.tier = tier;
        ridePush = (double) tier.speed() / TransportLine.UNITS_PER_BLOCK * (1 - 0.546);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SHAPE, BeltShape.STRAIGHT)
                .setValue(PORT, CargoPortSide.NONE).setValue(UNLINKED, false));
    }

    public BeltTier tier() {
        return tier;
    }

    @Override
    public MapCodec<BeltBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SHAPE, PORT, UNLINKED);
    }

    /** See {@link BeltLinks}. */
    public static int packed(BlockState state) {
        return BeltLinks.pack(state.getValue(FACING), state.getValue(SHAPE), ((BeltBlock) state.getBlock()).tier);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape shape = withPort(state, beltShape(state));
        return hasSensor(state) ? Shapes.or(shape, SENSORS.get(state.getValue(FACING))) : shape;
    }

    private static VoxelShape withPort(BlockState state, VoxelShape shape) {
        Direction store = state.getValue(PORT).store();
        return store == null ? shape : Shapes.or(shape, CargoPortBlock.SLABS.get(store));
    }

    private static VoxelShape beltShape(BlockState state) {
        return switch (state.getValue(SHAPE)) {
            case RAMP_UP -> RAMPS.get(state.getValue(FACING));
            case RAMP_DOWN -> RAMPS.get(state.getValue(FACING).getOpposite());
            case CURVE_LEFT -> CURVES_LEFT.get(state.getValue(FACING));
            case CURVE_RIGHT -> CURVES_RIGHT.get(state.getValue(FACING));
            case STRAIGHT -> STRAIGHTS.get(state.getValue(FACING));
        };
    }

    /** Right curves are mirrored. */
    private static Map<Direction, VoxelShape> curve(boolean right) {
        VoxelShape[] strips = new VoxelShape[CURVE_STRIPS.length];
        for (int index = 0; index < strips.length; index++) {
            double[] strip = CURVE_STRIPS[index];
            // the first strip starts at the inner rail
            double west = index == 0 ? 3 : 0;
            strips[index] = right ? Block.box(16 - strip[2], 2.4, strip[0], 16 - west, 4.6, strip[1]) : Block.box(west, 2.4, strip[0], strip[2], 4.6, strip[1]);
        }
        return Shapes.rotateHorizontal(Shapes.or(strips[0], Arrays.copyOfRange(strips, 1, strips.length)));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(SHAPE).isRamp() ? getShape(state, level, pos, context) : withPort(state, WALKWAY);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        Direction store = state.getValue(PORT).store();
        BlockState turned = super.rotate(state, rotation);
        return store == null ? turned : turned.setValue(PORT, CargoPortSide.towards(rotation.rotate(store)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        Direction store = state.getValue(PORT).store();
        BlockState mirrored = super.mirror(state, mirror);
        return store == null ? mirrored : mirrored.setValue(PORT, CargoPortSide.towards(mirror.mirror(store)));
    }

    /**
     * Redstone dust turns the belt into a cargo sensor. Only an empty hand picks up cargo. Otherwise vanilla would continue with
     * {@link #useWithoutItem} and placing a junction on a loaded belt would take its cargo instead.
     */
    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
            BlockHitResult hit) {
        Direction store = state.getValue(PORT).store();
        if (stack.isEmpty() || store != null && onPort(pos, store, hit)) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        if (stack.is(SENSOR_ITEM) && player.mayBuild()) {
            InteractionResult put = CargoSensorItem.put(level, pos, player, stack, hit.getDirection());
            // never lets the dust fall through to the ground beside the belt, sneaking does that
            return put.consumesAction() ? put : InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    /** Picks up a package from this block, or drops it if the inventory is full. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        Direction store = state.getValue(PORT).store();
        if (store != null && onPort(pos, store, hit)) {
            // clicked the port: open its screen
            if (player instanceof ServerPlayer serverPlayer) {
                CargoPortMenu.open(serverPlayer, pos, ModBlocks.CARGO_PORT.get().getName());
            }
            return InteractionResult.SUCCESS;
        }
        if (level instanceof ServerLevel server) {
            BeltManager manager = BeltManager.get(server);
            int[] cargo = BeltStore.of(manager).graph().cargoOn(pos.asLong());
            // what comes from a tank can't be held
            if (cargo.length == 0 || manager.items().key(cargo[0]).tank() != null) {
                return InteractionResult.PASS;
            }
            ItemStack stack = manager.items().stack(BeltStore.of(manager).graph().take(pos.asLong()));
            manager.setDirty();
            if (!player.getInventory().add(stack)) {
                Block.popResource(server, pos.above(), stack);
            }
        }
        return InteractionResult.SUCCESS;
    }

    /** True if this belt feeds the store behind its port. Only uses the block state, so client and server agree. */
    public static boolean feedsStore(BlockState state) {
        return portRole(state) == PortRole.INPUT;
    }

    /**
     * What the belt wants from the port's store, based on the block state only. {@link PortRole#NEUTRAL} without a
     * port. See {@link PortStore#role} for the actual role.
     */
    public static PortRole portRole(BlockState state) {
        Direction store = state.getBlock() instanceof BeltBlock ? state.getValue(PORT).store() : null;
        return store == null ? PortRole.NEUTRAL : PortStore.byBelt(packed(state), store.getOpposite());
    }

    public static boolean hitsPort(BlockState state, BlockPos pos, BlockHitResult hit) {
        Direction store = state.getBlock() instanceof BeltBlock ? state.getValue(PORT).store() : null;
        return store != null && onPort(pos, store, hit);
    }

    public static boolean hasSensor(BlockState state) {
        return portOf(state) == CargoPortSide.SENSOR;
    }

    /** For items that take the place of a sensor, once it is certain that they may. */
    public static void dropSensor(BlockState before, ServerLevel level, BlockPos pos, Player player) {
        if (hasSensor(before) && !player.hasInfiniteMaterials()) {
            Block.popResource(level, pos, new ItemStack(SENSOR_ITEM));
        }
    }

    public static boolean hitsSensor(BlockState state, BlockPos pos, BlockHitResult hit) {
        Vec3 at = hit.getLocation().subtract(Vec3.atLowerCornerOf(pos));
        return hasSensor(state) && SENSORS.get(state.getValue(FACING)).toAabbs().stream().anyMatch(mark -> mark.inflate(1e-4).contains(at));
    }

    private static boolean onPort(BlockPos pos, Direction store, BlockHitResult hit) {
        double along = hit.getLocation().subtract(Vec3.atCenterOf(pos)).dot(Vec3.atLowerCornerOf(store.getUnitVec3i()));
        return along >= 0.5 - CargoPortBlock.DEPTH / 16.0 - 1e-4;
    }

    /**
     * Also called on the client. Belts that just took over a port are added to {@link LiftEndChanges} to keep the
     * curtain visible until the client belts catch up.
     */
    @Override
    public void onBlockStateChange(LevelReader level, BlockPos pos, BlockState oldState, BlockState newState) {
        if (level.isClientSide() && newState.getValue(PORT).store() != null && portOf(oldState).store() == null) {
            LiftEndChanges.tookPort(pos.asLong());
        }
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (level instanceof ServerLevel server) {
            BeltManager manager = BeltManager.get(server);
            Direction store = state.getValue(PORT).store();
            // port removed while the belt stays, must happen before the belt updates its ends
            if (store == null && portOf(oldState).store() != null) {
                PortStore.of(manager).removeAt(pos);
            }
            BeltStore belts = BeltStore.of(manager);
            if (!hasSensor(state)) {
                belts.removedSensor(pos);
            } else if (!hasSensor(oldState)) {
                belts.placedSensor(pos, level.hasNeighborSignal(pos));
            }
            belts.placed(pos, packed(state));
            // port added with or onto the belt
            if (store != null && portOf(oldState) != state.getValue(PORT)) {
                PortStore.of(manager).setAgain(pos, store.getOpposite());
            }
        }
    }

    /** {@link CargoPortSide#NONE} for other blocks. */
    private static CargoPortSide portOf(BlockState state) {
        return state.getBlock() instanceof BeltBlock ? state.getValue(PORT) : CargoPortSide.NONE;
    }

    /** The store behind the port may be gone. In that case the port drops a tick later ({@link CargoPortBlock}). A signal stops a belt with a sensor. */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean movedByPiston) {
        Direction store = state.getValue(PORT).store();
        if (level instanceof ServerLevel server && hasSensor(state)) {
            BeltStore.in(server).stopSensor(pos, level.hasNeighborSignal(pos));
        }
        if (level instanceof ServerLevel server && store != null) {
            if (!PortStore.hasInventory(server, pos.relative(store))) {
                server.scheduleTick(pos, this, 1);
            }
            PortStore.in(server).relinkAt(pos);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        Direction store = state.getValue(PORT).store();
        if (store != null && !PortStore.hasInventory(level, pos.relative(store))) {
            Block.popResource(level, pos, new ItemStack(ModBlocks.CARGO_PORT.get()));
            level.setBlock(pos, state.setValue(PORT, CargoPortSide.NONE), Block.UPDATE_ALL);
        }
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return hasSensor(state);
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return level instanceof ServerLevel server ? BeltStore.in(server).sensorReading(pos) : 0;
    }

    /** Switching the tier keeps the belt and its cargo ({@link #onPlace}). */
    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        BeltManager manager = BeltManager.get(level);
        int id = BeltStore.of(manager).idAt(pos);
        Block now = level.getBlockState(pos).getBlock();
        // a junction takes the belt out itself, so that the belts beside it never see a gap
        if (id >= 0 && !(now instanceof BeltBlock || now instanceof CargoJunctionBlock)) {
            BeltStore.of(manager).remove(id);
        }
        // the port goes too, unless the belt was broken off it (onDestroyedByPlayer)
        if (state.getValue(PORT).store() != null && CargoPortBlock.portAt(level.getBlockState(pos)) == null) {
            PortStore.of(manager).removeAt(pos);
        }
    }

    /** With the port, unless a player broke the belt off it ({@link #onDestroyedByPlayer}). */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        Direction store = state.getValue(PORT).store();
        BlockPos pos = BlockPos.containing(params.getParameter(LootContextParams.ORIGIN));
        if (store == null || params.getLevel().getBlockState(pos).getBlock() instanceof CargoPortBlock) {
            return drops;
        }
        List<ItemStack> both = new ArrayList<>(drops);
        both.addAll(portAlone(store).getDrops(params));
        return both;
    }

    private static BlockState portAlone(Direction store) {
        return ModBlocks.CARGO_PORT.get().defaultBlockState().setValue(CargoPortBlock.FACING, store.getOpposite());
    }

    /**
     * Breaks either the port or the belt, depending on where the player is looking. The other one stays. A sensor breaks alone
     * as well, but goes with the belt.
     */
    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, ItemStack toolStack, boolean willHarvest,
            FluidState fluid) {
        Direction store = state.getValue(PORT).store();
        if (aimsAtSensor(state, pos, player)) {
            if (willHarvest && level instanceof ServerLevel server) {
                Block.popResource(server, pos, new ItemStack(SENSOR_ITEM));
            }
            level.setBlock(pos, state.setValue(PORT, CargoPortSide.NONE).setValue(UNLINKED, false),
                    level.isClientSide() ? Block.UPDATE_ALL_IMMEDIATE : Block.UPDATE_ALL);
            return false;
        }
        if (store == null) {
            return BreakAware.removeAsGame(level, pos, fluid);
        }
        BlockState port = portAlone(store);
        int flags = level.isClientSide() ? Block.UPDATE_ALL_IMMEDIATE : Block.UPDATE_ALL;
        if (!aimsAtPort(state, pos, player)) {
            return level.setBlock(pos, port, flags);
        }
        // the block stays a belt, so drop the port here and report it as not removed
        if (willHarvest && level instanceof ServerLevel server) {
            Block.dropResources(port, server, pos, null, player, toolStack);
        }
        level.setBlock(pos, state.setValue(PORT, CargoPortSide.NONE), flags);
        return false;
    }

    @Override
    protected void spawnDestroyParticles(Level level, Player player, BlockPos pos, BlockState state) {
        Direction store = state.getValue(PORT).store();
        super.spawnDestroyParticles(level, player, pos, store != null && aimsAtPort(state, pos, player) ? portAlone(store) : state);
    }

    private static boolean aimsAtPort(BlockState state, BlockPos pos, @Nullable Entity entity) {
        BlockHitResult hit = aim(pos, entity);
        return hit != null && hitsPort(state, pos, hit);
    }

    private static boolean aimsAtSensor(BlockState state, BlockPos pos, @Nullable Entity entity) {
        BlockHitResult hit = hasSensor(state) ? aim(pos, entity) : null;
        return hit != null && hitsSensor(state, pos, hit);
    }

    /** Where the player looks at this block, null if they look somewhere else. */
    private static @Nullable BlockHitResult aim(BlockPos pos, @Nullable Entity entity) {
        return entity instanceof Player player
                && player.pick(player.blockInteractionRange(), 1, false) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && hit.getBlockPos().equals(pos) ? hit : null;
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        if (entity instanceof LivingEntity && !entity.isSteppingCarefully()) {
            // ramps are longer than a block, so horizontal speed is lower (BeltLinks.RAMP_LENGTH)
            double slower = state.getValue(SHAPE).isRamp() ? (double) TransportLine.UNITS_PER_BLOCK / BeltLinks.RAMP_LENGTH : 1;
            Vec3 push = Vec3.atLowerCornerOf(state.getValue(FACING).getUnitVec3i()).scale(ridePush * slower);
            entity.setDeltaMovement(entity.getDeltaMovement().add(push));
        }
        super.stepOn(level, pos, state, entity);
    }
}
