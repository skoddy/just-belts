package com.skottie.justbelts.dev;

import java.util.Arrays;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.BeltSegment;

import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestLiteralString;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /justbelts-dev}: {@code bench <count> <mix>} and {@code bench clear} control the {@link BeltBench}, {@code
 * belts <radius>} logs the server's belt segments around the player.
 */
final class DevCommand {
    private DevCommand() {
    }

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("justbelts-dev")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("bench")
                        .then(Commands.literal("clear").executes(DevCommand::benchClear))
                        .then(Commands.argument("count", IntegerArgument.integer(1, 1_000_000))
                                .then(Commands.argument("mix", StringArgument.word())
                                        .suggests(SuggestLiteralString.suggestLiteral(
                                                Arrays.stream(BeltBench.Mix.values()).map(BeltBench.Mix::id).toArray(String[]::new)))
                                        .executes(DevCommand::bench))))
                .then(Commands.literal("belts")
                        .then(Commands.argument("radius", IntegerArgument.integer(1, 64)).executes(DevCommand::belts))));
    }

    private static int bench(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        BeltBench.Mix mix = BeltBench.Mix.byId(StringArgument.getString(context, "mix"));
        if (mix == null || BeltBench.running()) {
            context.getSource().sendFailure(Component.literal(mix == null ? "Unknown mix" : "A benchmark is running"));
            return 0;
        }
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        BeltBench.start(source.getLevel(), player.blockPosition().above(32), IntegerArgument.getInteger(context, "count"), mix,
                result -> source.sendSuccess(() -> Component.literal(result), false), () -> {
                });
        source.sendSuccess(() -> Component.literal("Benchmark started, about 50 s"), false);
        return 1;
    }

    private static int belts(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        BlockPos center = context.getSource().getPlayerOrException().blockPosition();
        int radius = IntegerArgument.getInteger(context, "radius");
        BeltManager manager = BeltManager.get(context.getSource().getLevel());
        BeltGraph graph = BeltStore.of(manager).graph();
        JustBelts.LOGGER.info("Belt dump at tick {} around {}", graph.tickCount(), center);
        graph.forEachSegment((id, cells) -> {
            if (Arrays.stream(cells).noneMatch(cell -> BlockPos.of(cell).closerThan(center, radius))) {
                return;
            }
            BeltSegment segment = graph.segment(id);
            JustBelts.LOGGER.info("Belt segment {} cells {} lead {} speed {} length {} items {} gaps {} reserve {} rigid {}", id,
                    Arrays.stream(cells).mapToObj(cell -> BlockPos.of(cell).toShortString()).toList(), segment.lead(), segment.speed(),
                    segment.length(), Arrays.toString(segment.items()), Arrays.toString(segment.gaps()), segment.reserve(), segment.rigid());
        });
        return 1;
    }

    private static int benchClear(CommandContext<CommandSourceStack> context) {
        if (!BeltBench.clear()) {
            context.getSource().sendFailure(Component.literal("Nothing to clear"));
            return 0;
        }
        return 1;
    }
}
