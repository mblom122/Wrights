package com.wrights.logistics;

import java.util.ArrayList;
import java.util.List;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;

import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import com.wrights.WrightsMod;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;

/**
 * {@code /wrights storage tag|want|priority|untag|list} for operators: tag chests for the wrights until the
 * menus for it exist.
 * <pre>
 * /wrights storage tag &lt;pos&gt; dump
 * /wrights storage tag &lt;pos&gt; storage|supply [any|remember|pick &lt;items and #tags&gt;]
 * /wrights storage tag &lt;pos&gt; request [&lt;item&gt; &lt;count&gt;]
 * /wrights storage want &lt;pos&gt; &lt;item&gt; &lt;count&gt;
 * /wrights storage priority &lt;pos&gt; &lt;number&gt;
 * /wrights storage untag &lt;pos&gt;
 * /wrights storage list
 * </pre>
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class StorageCommand {
    private static final DynamicCommandExceptionType TOO_MANY = new DynamicCommandExceptionType(
            most -> Component.translatable("commands.wrights.storage.too_many", most));
    private static final DynamicCommandExceptionType UNKNOWN_ITEM = new DynamicCommandExceptionType(
            name -> Component.translatable("commands.wrights.storage.unknown_item", name));

    private StorageCommand() {
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        CommandBuildContext items = event.getBuildContext();
        event.getDispatcher().register(Commands.literal("wrights")
                .requires(Players::mayCommand)
                .then(Commands.literal("storage")
                        .then(Commands.literal("tag")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .then(Commands.literal("dump")
                                                .executes(context -> tag(context, ChestRole.DUMP, ChestFilter.any())))
                                        .then(filtered("storage", ChestRole.STORAGE))
                                        .then(filtered("supply", ChestRole.SUPPLY))
                                        // A furnace or another machine. What it is fed is set with "pick"; bare, it keeps what it has.
                                        .then(Commands.literal("machine")
                                                .executes(context -> tag(context, ChestRole.MACHINE, null))
                                                .then(Commands.literal("pick")
                                                        .then(Commands.argument("items", StringArgumentType.greedyString())
                                                                .executes(context -> tag(context, ChestRole.MACHINE, picked(StringArgumentType.getString(context, "items")))))))
                                        .then(Commands.literal("request")
                                                .executes(context -> tag(context, ChestRole.REQUEST, null))
                                                .then(Commands.argument("item", ItemArgument.item(items))
                                                        .then(Commands.argument("count", IntegerArgumentType.integer(1))
                                                                .executes(context -> tag(context, ChestRole.REQUEST,
                                                                        ChestFilter.request(java.util.Map.of(item(context),
                                                                                IntegerArgumentType.getInteger(context, "count"))))))))))
                        .then(Commands.literal("want")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .then(Commands.argument("item", ItemArgument.item(items))
                                                .then(Commands.argument("count", IntegerArgumentType.integer(0))
                                                        .executes(StorageCommand::want)))))
                        .then(Commands.literal("priority")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .then(Commands.argument("priority", IntegerArgumentType.integer(-999, 999))
                                                .executes(StorageCommand::priority))))
                        .then(Commands.literal("untag")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(StorageCommand::untag)))
                        .then(Commands.literal("list")
                                .executes(StorageCommand::list))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> filtered(String word, ChestRole role) {
        return Commands.literal(word)
                // Only the role is named: the chest keeps the filter it has. "any" takes it away.
                .executes(context -> tag(context, role, null))
                .then(Commands.literal("any")
                        .executes(context -> tag(context, role, ChestFilter.any())))
                .then(Commands.literal("remember")
                        .executes(context -> tag(context, role, ChestFilter.remember(List.of()))))
                .then(Commands.literal("pick")
                        .then(Commands.argument("items", StringArgumentType.greedyString())
                                .executes(context -> tag(context, role, picked(StringArgumentType.getString(context, "items"))))));
    }

    /** Item ids and, with a # in front, item tag ids, separated by spaces. */
    public static ChestFilter picked(String words) throws CommandSyntaxException {
        List<ResourceLocation> items = new ArrayList<>();
        List<ResourceLocation> tags = new ArrayList<>();
        for (String word : words.trim().split("[\\s,]+")) {
            if (word.isEmpty()) {
                continue;
            }
            boolean tag = word.startsWith("#");
            ResourceLocation id = ResourceLocation.tryParse(tag ? word.substring(1) : word);
            if (id == null || !tag && !BuiltInRegistries.ITEM.containsKey(id)) {
                throw UNKNOWN_ITEM.create(word);
            }
            if (tag && !StorageEdits.knownTags(List.of(id))) {
                throw UNKNOWN_ITEM.create(word);
            }
            (tag ? tags : items).add(id);
        }
        // The same cap as a list made rule by rule on the Storage page.
        if (items.size() + tags.size() > ChestFilter.MAX_RULES) {
            throw TOO_MANY.create(ChestFilter.MAX_RULES);
        }
        return ChestFilter.pick(items, tags);
    }

    private static ResourceLocation item(CommandContext<CommandSourceStack> context) {
        return BuiltInRegistries.ITEM.getKey(Ids.asked(ItemArgument.getItem(context, "item")));
    }

    private static int tag(CommandContext<CommandSourceStack> context, ChestRole role, ChestFilter filter) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        BlockPos pos = BlockPosArgument.getBlockPos(context, "pos");
        StorageNets.Result result = StorageNets.tag(player, Players.level(player), pos, role, filter);
        if (!result.ok()) {
            return fail(context, result);
        }
        ChestTag tag = result.tag();
        context.getSource().sendSuccess(() -> Component.translatable("commands.wrights.storage.tagged",
                where(tag), Component.translatable(role.nameKey()), describe(tag), net(tag)), false);
        return 1;
    }

    private static int want(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        int count = IntegerArgumentType.getInteger(context, "count");
        StorageNets.Result result = StorageNets.want(player, Players.level(player), BlockPosArgument.getBlockPos(context, "pos"),
                item(context), count, true);
        if (!result.ok()) {
            return fail(context, result);
        }
        context.getSource().sendSuccess(() -> Component.translatable("commands.wrights.storage.wants",
                where(result.tag()), describe(result.tag())), false);
        return 1;
    }

    private static int priority(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        int priority = IntegerArgumentType.getInteger(context, "priority");
        StorageNets.Result result = StorageNets.setPriority(player, Players.level(player), BlockPosArgument.getBlockPos(context, "pos"), priority, true);
        if (!result.ok()) {
            return fail(context, result);
        }
        context.getSource().sendSuccess(() -> Component.translatable("commands.wrights.storage.priority", where(result.tag()), priority), false);
        return 1;
    }

    private static int untag(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        StorageNets.Result result = StorageNets.untag(player, Players.level(player), BlockPosArgument.getBlockPos(context, "pos"), true);
        if (!result.ok()) {
            return fail(context, result);
        }
        context.getSource().sendSuccess(() -> Component.translatable("commands.wrights.storage.untagged", where(result.tag())), false);
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        List<ChestTag> tags = StorageNets.list(player.level().getServer(), player.getUUID());
        if (tags.isEmpty()) {
            context.getSource().sendSuccess(() -> Component.translatable("commands.wrights.storage.list_none"), false);
            return 0;
        }
        context.getSource().sendSuccess(() -> Component.translatable("commands.wrights.storage.list_head", tags.size()), false);
        for (ChestTag tag : tags) {
            context.getSource().sendSuccess(() -> Component.translatable("commands.wrights.storage.list_line",
                    where(tag), Component.translatable(tag.role().nameKey()), describe(tag), net(tag), tag.priority()), false);
        }
        return tags.size();
    }

    private static int fail(CommandContext<CommandSourceStack> context, StorageNets.Result result) {
        context.getSource().sendFailure(Component.translatable(result.outcome().messageKey()));
        return 0;
    }

    /** Coordinates the way players read them: x, y, z. */
    static String where(ChestTag tag) {
        BlockPos pos = tag.pos().pos();
        return pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }

    private static Component net(ChestTag tag) {
        if (tag.port() == null) {
            return Component.translatable("commands.wrights.storage.net_personal");
        }
        BlockPos port = tag.port().pos();
        return Component.translatable("commands.wrights.storage.net_port", port.getX() + ", " + port.getY() + ", " + port.getZ());
    }

    private static Component describe(ChestTag tag) {
        ChestFilter filter = tag.filter();
        if (tag.role() == ChestRole.REQUEST) {
            if (filter.wanted().isEmpty()) {
                return Component.translatable("commands.wrights.storage.filter_nothing");
            }
            List<String> lines = new ArrayList<>();
            filter.wanted().forEach((item, count) -> lines.add(count + " " + item));
            return Component.literal(String.join(", ", lines));
        }
        if (filter.mode() == ChestFilter.Mode.ANY) {
            return Component.translatable("commands.wrights.storage.filter_any");
        }
        List<String> names = new ArrayList<>();
        filter.items().forEach(item -> names.add(item.toString()));
        filter.tags().forEach(itemTag -> names.add("#" + itemTag));
        Component list = names.isEmpty()
                ? Component.translatable("commands.wrights.storage.filter_nothing") : Component.literal(String.join(", ", names));
        return Component.translatable(filter.mode() == ChestFilter.Mode.REMEMBER
                ? "commands.wrights.storage.filter_remember" : "commands.wrights.storage.filter_pick", list);
    }
}
