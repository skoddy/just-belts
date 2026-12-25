package com.skottie.justbelts.dev;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /justbelts-test place <structure>}: places a structure from {@link TestStructures#ALL} in front of the player,
 * always extending to the east. Dev only.
 */
public final class TestStructureCommand {
    private static final int DISTANCE = 4;

    private TestStructureCommand() {
    }

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("justbelts-test")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("place")
                        .then(Commands.argument("structure", StringArgument.word())
                                .suggests(SuggestionProviders.serverOnly(
                                        (server, context, builder) -> SuggestionContext.suggest(TestStructures.ALL.keySet(), builder)))
                                .executes(TestStructureCommand::place))));
    }

    private static int place(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        String name = StringArgument.getString(context, "structure");
        TestStructures.Placer structure = TestStructures.ALL.get(name);
        if (structure == null) {
            context.getSource().sendFailure(Component.literal("Unknown test structure: " + name));
            return 0;
        }
        ServerPlayer player = context.getSource().getPlayerOrException();
        Direction look = player.getDirection();
        BlockPos pos = player.blockPosition().relative(look, DISTANCE);
        structure.place(player.level(), pos);
        context.getSource().sendSuccess(() -> Component.literal("Placed " + name + " at " + pos.toShortString()), true);
        return 1;
    }
}
