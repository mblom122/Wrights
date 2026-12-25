package com.wrights.research;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.mojang.brigadier.arguments.IntegerArgumentType;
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
 * {@code /wrights research grant|revoke <players> <project|all>} and
 * {@code /wrights research age <players> <1-5>} for operators: hand out or take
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
                                                .executes(context -> change(context, false)))))
                        .then(Commands.literal("age")
                                .then(Commands.argument("players", EntityArgument.players())
                                        .then(Commands.argument("age", IntegerArgumentType.integer(Ages.FIRST, Ages.LAST))
                                                .executes(ResearchCommand::age))))));
    }

    /** Gives or takes one project, or every project when {@code one} is null: then the player also gets the last age, or the first. */
    static void change(ResearchLedger ledger, UUID player, ResearchNode one, boolean grant) {
        for (ResearchNode node : ResearchNode.values()) {
            if (one != null && one != node) {
                continue;
            }
            if (grant) {
                ledger.finish(player, node);
            } else {
                ledger.forget(player, node);
            }
        }
        if (one == null && !grant) {
            ledger.forgetUnknown(player);
            ledger.takeLenses(player);
        }
        if (one == null) {
            ledger.setAge(player, grant ? Ages.LAST : Ages.FIRST);
        }
    }

    private static int age(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        Collection<ServerPlayer> players = EntityArgument.getPlayers(context, "players");
        int age = IntegerArgumentType.getInteger(context, "age");
        ResearchLedger ledger = ResearchLedger.get(context.getSource().getServer());
        for (ServerPlayer player : players) {
            ledger.setAge(player.getUUID(), age);
            Research.sync(player);
        }
        int count = players.size();
        context.getSource().sendSuccess(() -> Component.translatable("commands.wrights.research.age",
                Component.translatable(Ages.nameKey(age)), count), true);
        return count;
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
            change(ledger, player.getUUID(), one, grant);
            Research.sync(player);
        }
        Component what = one == null
                ? Component.translatable("commands.wrights.research.everything")
                : Research.name(one);
        int count = players.size();
        context.getSource().sendSuccess(() -> Component.translatable(
                grant ? "commands.wrights.research.granted" : "commands.wrights.research.revoked", what, count), true);
        return count;
    }
}
