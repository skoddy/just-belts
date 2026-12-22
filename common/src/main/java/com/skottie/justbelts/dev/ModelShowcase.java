package com.skottie.justbelts.dev;

import java.util.List;
import java.util.function.Supplier;

import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.SplitterBlock;
import com.skottie.justbelts.port.CargoPortBlock;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.registry.ModBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Scene with every block model, used to compare rendering between NeoForge ({@code ./gradlew runTest
 * -PstructureTour=model_showcase}) and Fabric ({@code FabricModelShots}). Dev only.
 * <p>Layout relative to the origin (x east, z south):
 * <ul>
 * <li>x 0-5, z 0-10: one line per belt tier with caps, curves and straight pieces</li>
 * <li>x 0-5, z 13 and 15: ramps</li>
 * <li>x 8-10: splitter (z 1), filter splitter (z 5), merger (z 9)</li>
 * <li>x 13-16: lift (z 1), cargo port on a chest (z 6), belt with a port (z 9)</li>
 * </ul>
 */
public final class ModelShowcase {
    private static final List<Supplier<? extends Block>> TIERS = List.of(ModBlocks.SIMPLE_BELT, ModBlocks.SWIFT_BELT,
            ModBlocks.RAPID_BELT, ModBlocks.LIGHTSPEED_BELT);
    private static final int TIER_SPACING = 3;
    private static final int LIFT_HEIGHT = 3;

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

        junction(level, pos.east(9).south(1), ModBlocks.SPLITTER.get(), true);
        junction(level, pos.east(9).south(5), ModBlocks.FILTER_SPLITTER.get(), true);
        junction(level, pos.east(9).south(9), ModBlocks.MERGER.get(), false);

        BlockPos lift = pos.east(14).south(1);
        belt(level, lift.west(), ModBlocks.SIMPLE_BELT.get(), Direction.EAST, BeltShape.STRAIGHT);
        for (int height = 0; height < LIFT_HEIGHT; height++) {
            ModBlocks.CARGO_LIFT.get().place(level, lift.above(height), height == LIFT_HEIGHT - 1 ? Direction.WEST : Direction.EAST);
        }
        for (int step = 1; step <= 2; step++) {
            belt(level, lift.above(LIFT_HEIGHT - 1).east(step), ModBlocks.SIMPLE_BELT.get(), Direction.EAST, BeltShape.STRAIGHT);
        }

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

    /** A junction facing east with a belt on every side. */
    private static void junction(ServerLevel level, BlockPos pos, Block block, boolean splits) {
        Block belt = ModBlocks.SIMPLE_BELT.get();
        belt(level, pos.west(), belt, Direction.EAST, BeltShape.STRAIGHT);
        level.setBlockAndUpdate(pos, block.defaultBlockState().setValue(SplitterBlock.FACING, Direction.EAST));
        belt(level, pos.east(), belt, Direction.EAST, BeltShape.STRAIGHT);
        belt(level, pos.north(), belt, splits ? Direction.NORTH : Direction.SOUTH, BeltShape.STRAIGHT);
        belt(level, pos.south(), belt, splits ? Direction.SOUTH : Direction.NORTH, BeltShape.STRAIGHT);
    }

    private static void belt(ServerLevel level, BlockPos pos, Block belt, Direction facing, BeltShape shape) {
        level.setBlockAndUpdate(pos, belt.defaultBlockState().setValue(BeltBlock.FACING, facing).setValue(BeltBlock.SHAPE, shape));
    }
}
