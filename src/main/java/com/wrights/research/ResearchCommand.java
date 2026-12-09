package com.wrights.research;

import java.util.Collection;
import java.util.List;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import com.wrights.WrightsMod;

/**
 * {@code /wrights research grant|revoke <players> <project|all>} for operators: hand out or take
 * back research without a lab. Handy for testing and for fixing a player's tree on a server.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class ResearchCommand {
    private static final String ALL = "all";
    private static final DynamicCommandExceptionType UNKNOWN = new DynamicCommandExceptionType(
            name -> Component.translatable("commands.wrights.research.unknown", name));
    private static final SuggestionProvider<CommandSourceStack> PROJECTS = (context, builder) -> {
        List<String> names = new java.util.ArrayList<>();
        names.add(ALL);
        for (ResearchNode node : ResearchNode.values()) {
            names.add(node.id());
        }
        return SharedSuggestionProvider.suggest(names, builder);
    };

    private ResearchCommand() {
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wrights")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("research")
                        .then(Commands.literal("grant")
                                .then(Commands.argument("players", EntityArgument.players())
                                        .then(Commands.argument("project", StringArgumentType.word())
                                                .suggests(PROJECTS)
                                                .executes(context -> change(context, true)))))
                        .then(Commands.literal("revoke")
                                .then(Commands.argument("players", EntityArgument.players())
                                        .then(Commands.argument("project", StringArgumentType.word())
                                                .suggests(PROJECTS)
                                                .executes(context -> change(context, false)))))));
    }

    private static int change(CommandContext<CommandSourceStack> context, boolean grant) throws CommandSyntaxException {
        Collection<ServerPlayer> players = EntityArgument.getPlayers(context, "players");
        String name = StringArgumentType.getString(context, "project");
        ResearchNode one = ResearchNode.byId(name);
        if (one == null && !ALL.equals(name)) {
            throw UNKNOWN.create(name);
        }
        ResearchLedger ledger = ResearchLedger.get(context.getSource().getServer());
        for (ServerPlayer player : players) {
            for (ResearchNode node : ResearchNode.values()) {
                if (one != null && one != node) {
                    continue;
                }
                if (grant) {
                    ledger.finish(player.getUUID(), node);
                } else {
                    ledger.forget(player.getUUID(), node);
                }
            }
            Research.sync(player);
        }
        Component what = one == null
                ? Component.translatable("commands.wrights.research.everything")
                : Component.translatable(one.nameKey());
        int count = players.size();
        context.getSource().sendSuccess(() -> Component.translatable(
                grant ? "commands.wrights.research.granted" : "commands.wrights.research.revoked", what, count), true);
        return count;
    }
}
