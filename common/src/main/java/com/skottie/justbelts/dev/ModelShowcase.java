package com.skottie.justbelts.dev;

import java.util.List;
import java.util.function.Supplier;

import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.CargoJunctionBlock;
import com.skottie.justbelts.conveyor.WarehouseStore;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.port.CargoPortBlock;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.registry.ModBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Scene with every block model, used to compare rendering between NeoForge ({@code ./gradlew runTest
 * -PstructureTour=model_showcase}) and Fabric ({@code FabricModelShots}). Dev only.
 * <p>Layout relative to the origin (x east, z south):
 * <ul>
 * <li>x 0-5, z 0-10: one line per belt tier with caps, curves and straight pieces</li>
 * <li>x 0-5, z 13 and 15: ramps</li>
 * <li>x 8-25, z 13-18: cargo junctions with balance, twice priority and crossing (z 14), the same without belts (z 18)</li>
 * <li>x 13-31: a lift per belt tier (z 1), x 34 one that stands</li>
 * <li>x 13-16: cargo port on a chest (z 6), belt with a port (z 9)</li>
 * <li>x 19-21: cargo void with a belt (z 6), the same without (z 9)</li>
 * <li>x 23-25: cargo warehouse with a belt into and out of it (z 6), one with content (z 9)</li>
 * </ul>
 */
public final class ModelShowcase {
    private static final List<Supplier<? extends Block>> TIERS = List.of(ModBlocks.SIMPLE_BELT, ModBlocks.SWIFT_BELT,
            ModBlocks.RAPID_BELT, ModBlocks.LIGHTSPEED_BELT);
    private static final int TIER_SPACING = 3;
    private static final int LIFT_HEIGHT = 3;
    private static final int LIFT_SPACING = 5;

    private ModelShowcase() {
    }

    public static void place(ServerLevel level, BlockPos pos) {
        for (int tier = 0; tier < TIERS.size(); tier++) {
            Block belt = TIERS.get(tier).get();
            BlockPos row = pos.south(tier * TIER_SPACING);
            for (int step = 0; step < 3; step++) {
                belt(level, row.east(step), belt, Direction.EAST, BeltShape.STRAIGHT);
            }
            belt(level, row.east(3), belt, Direction.SOUTH, BeltShape.STRAIGHT);
            for (int step = 3; step < 6; step++) {
                belt(level, row.east(step).south(), belt, Direction.EAST, BeltShape.STRAIGHT);
            }
        }
        slopes(level, pos.south(13), ModBlocks.SIMPLE_BELT.get());
        slopes(level, pos.south(15), ModBlocks.LIGHTSPEED_BELT.get());

        List<CargoJunctionBlock.Rule> rules = List.of(CargoJunctionBlock.Rule.BALANCE, CargoJunctionBlock.Rule.PRIORITY,
                CargoJunctionBlock.Rule.PRIORITY, CargoJunctionBlock.Rule.CROSSING);
        for (int step = 0; step < rules.size(); step++) {
            BlockPos at = pos.east(9 + 5 * step).south(14);
            BlockState junction = ModBlocks.CARGO_JUNCTION.get().defaultBlockState().setValue(CargoJunctionBlock.RULE, rules.get(step));
            junction(level, at, junction);
            level.setBlockAndUpdate(at.south(4), junction);
        }
        first(level, pos.east(14).south(14), Direction.WEST, Direction.NORTH);
        first(level, pos.east(19).south(14), Direction.SOUTH, Direction.EAST);

        BlockPos lift = pos.east(14).south(1);
        for (int tier = 0; tier < TIERS.size(); tier++) {
            BlockPos at = lift.east(tier * LIFT_SPACING);
            Block belt = TIERS.get(tier).get();
            belt(level, at.west(), belt, Direction.EAST, BeltShape.STRAIGHT);
            lift(level, at);
            for (int step = 1; step <= 2; step++) {
                belt(level, at.above(LIFT_HEIGHT - 1).east(step), belt, Direction.EAST, BeltShape.STRAIGHT);
            }
        }
        lift(level, lift.east(TIERS.size() * LIFT_SPACING));

        BlockPos chest = pos.east(13).south(6);
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(chest.east(), ModBlocks.CARGO_PORT.get().defaultBlockState().setValue(CargoPortBlock.FACING, Direction.EAST));
        BlockPos source = pos.east(13).south(9);
        level.setBlockAndUpdate(source, Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(source.east(), ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST)
                .setValue(BeltBlock.PORT, CargoPortSide.towards(Direction.WEST)));
        for (int step = 2; step <= 3; step++) {
            belt(level, source.east(step), ModBlocks.SIMPLE_BELT.get(), Direction.EAST, BeltShape.STRAIGHT);
        }

        BlockPos cargoVoid = pos.east(20).south(6);
        belt(level, cargoVoid.south(), ModBlocks.SIMPLE_BELT.get(), Direction.NORTH, BeltShape.STRAIGHT);
        BlockPos sensor = pos.east(16).south(11);
        belt(level, sensor, ModBlocks.SIMPLE_BELT.get(), Direction.EAST, BeltShape.STRAIGHT);
        level.setBlockAndUpdate(sensor, level.getBlockState(sensor).setValue(BeltBlock.PORT, CargoPortSide.SENSOR));
        for (BlockPos at : List.of(cargoVoid, cargoVoid.south(3))) {
            level.setBlockAndUpdate(at, ModBlocks.CARGO_VOID.get().defaultBlockState());
        }
        warehouse(level, pos.east(24).south(6));
    }

    private static void warehouse(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos, ModBlocks.CARGO_WAREHOUSE.get().defaultBlockState());
        belt(level, pos.west(), ModBlocks.SIMPLE_BELT.get(), Direction.EAST, BeltShape.STRAIGHT);
        belt(level, pos.east(), ModBlocks.SIMPLE_BELT.get(), Direction.EAST, BeltShape.STRAIGHT);
        BlockPos filled = pos.south(3);
        level.setBlockAndUpdate(filled, ModBlocks.CARGO_WAREHOUSE.get().defaultBlockState());
        BeltManager manager = BeltManager.get(level);
        WarehouseStore.of(manager).putBack(filled, manager.items().idOf(ItemKey.of(Items.IRON_INGOT)), 64);
    }

    private static void lift(ServerLevel level, BlockPos bottom) {
        for (int height = 0; height < LIFT_HEIGHT; height++) {
            ModBlocks.CARGO_LIFT.get().place(level, bottom.above(height), height == LIFT_HEIGHT - 1 ? Direction.WEST : Direction.EAST);
        }
    }

    /** Level, ramp up, level, ramp down, level. */
    private static void slopes(ServerLevel level, BlockPos start, Block belt) {
        belt(level, start, belt, Direction.EAST, BeltShape.STRAIGHT);
        belt(level, start.east(), belt, Direction.EAST, BeltShape.RAMP_UP);
        belt(level, start.east(2).above(), belt, Direction.EAST, BeltShape.STRAIGHT);
        // falling ramps are one block below the belt that feeds them
        belt(level, start.east(3), belt, Direction.EAST, BeltShape.RAMP_DOWN);
        belt(level, start.east(4), belt, Direction.EAST, BeltShape.STRAIGHT);
    }

    /** Two lines cross, from the west and from the south. */
    private static void junction(ServerLevel level, BlockPos pos, BlockState junction) {
        Block belt = ModBlocks.SIMPLE_BELT.get();
        level.setBlockAndUpdate(pos, junction);
        belt(level, pos.west(), belt, Direction.EAST, BeltShape.STRAIGHT);
        belt(level, pos.south(), belt, Direction.NORTH, BeltShape.STRAIGHT);
        belt(level, pos.east(), belt, Direction.EAST, BeltShape.STRAIGHT);
        belt(level, pos.north(), belt, Direction.NORTH, BeltShape.STRAIGHT);
    }

    private static void first(ServerLevel level, BlockPos junction, Direction input, Direction output) {
        BeltStore.in(level).setFirst(junction, input);
        BeltStore.in(level).setFirst(junction, output);
    }

    private static void belt(ServerLevel level, BlockPos pos, Block belt, Direction facing, BeltShape shape) {
        level.setBlockAndUpdate(pos, belt.defaultBlockState().setValue(BeltBlock.FACING, facing).setValue(BeltBlock.SHAPE, shape));
    }
}
