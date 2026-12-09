package com.mohistmc.youer.commands;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.server.commands.PardonCommand;

/**
 * @author Mgazul
 * {@code @date} 2025/11/2 15:18
 */
public class UnbanCommand {

    public static void register(CommandDispatcher<CommandSourceStack> p_138094_) {
        p_138094_.register(
            Commands.literal("unban")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_ADMINS))
                .then(
                    Commands.argument("targets", GameProfileArgument.gameProfile())
                        .suggests(
                            (p_138098_, p_138099_) -> SuggestionContext.suggest(
                                p_138098_.getSource().getServer().getPlayerList().getBans().getUserList(), p_138099_
                            )
                        )
                        .executes(p_138096_ -> PardonCommand.pardonPlayers(p_138096_.getSource(), GameProfileArgument.getGameProfiles(p_138096_, "targets")))
                )
        );
    }
}
