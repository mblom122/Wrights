package com.wrights.logistics;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import com.wrights.item.ControllerItem;
import com.wrights.logistics.StorageNets.Outcome;
import com.wrights.logistics.StorageNets.Result;
import com.wrights.network.StoragePayloads;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/**
 * What a player does to chest tags with the controller in hand. The client only asks; everything is
 * checked here again, and {@link StorageNets} checks whose chest and whose port it is.
 */
public final class StorageEdits {
    /** A chest further away than this was not clicked on by this player. */
    private static final double REACH = 64.0D;
    /** The research project that opens tagging chests and the Storage page. Asked for here and nowhere else. */
    public static final ResearchNode TAGS = ResearchNode.CHEST_TAGS;
    /** The research project that opens the mod's own chests. */
    public static final ResearchNode CHESTS = ResearchNode.WRIGHTS_CHESTS;
    /** The research project that opens the Machine role. Machines tagged before it keep being fed. */
    public static final ResearchNode MACHINES = ResearchNode.MACHINE_FEEDING;

    private StorageEdits() {
    }

    /**
     * Whether this player may tag chests and open the Storage page: Chest Tags is researched. As with every
     * project, it is open while research is switched off, in creative mode and with a Creative Controller.
     * Chests that are tagged already keep their tags and their hauling without it.
     */
    public static boolean unlocked(ServerPlayer player) {
        return Research.has(player, TAGS);
    }

    /** Whether the player may make the mod's own chests and have them tagged when placed. */
    public static boolean chestsUnlocked(ServerPlayer player) {
        return Research.has(player, CHESTS);
    }

    /** Null when the player may edit the chest at {@code pos}, else why not. */
    private static Outcome refused(ServerPlayer player, BlockPos pos) {
        if (player.isSpectator()) {
            return Outcome.LOOK_ONLY;
        }
        if (!unlocked(player)) {
            return Outcome.NEEDS_RESEARCH;
        }
        // With the controller in hand, or from the button in the screen of the chest itself.
        if (!ControllerItem.isHeld(player) && !ChestPlates.atHand(player, pos)) {
            return Outcome.NO_ACCESS;
        }
        if (StorageNets.fixedRole(player.serverLevel(), pos) && !chestsUnlocked(player)) {
            return Outcome.NEEDS_CHESTS;
        }
        if (player.distanceToSqr(Vec3.atCenterOf(pos)) > REACH * REACH) {
            return Outcome.TOO_FAR;
        }
        return null;
    }

    public static Result setRole(ServerPlayer player, StoragePayloads.SetRole ask) {
        ServerLevel level = player.serverLevel();
        Outcome refused = refused(player, ask.pos());
        if (refused != null) {
            return done(player, Result.of(refused));
        }
        ChestTag old = StorageNets.tagAt(level, ask.pos());
        if (ask.role() == ChestRole.MACHINE && !Research.has(player, MACHINES)) {
            return done(player, Result.of(Outcome.NEEDS_MACHINES));
        }
        Result result;
        if (ask.role() == null) {
            result = StorageNets.untag(player, level, ask.pos(), false);
        } else {
            // No filter is named: the chest keeps what it was told, in use or not, whatever its role becomes.
            result = StorageNets.tag(player, level, ask.pos(), ask.role(), null);
        }
        if (result.outcome() == Outcome.ROLE_FIXED) {
            // Named, so that it does not read as something still to unlock.
            player.displayClientMessage(Component.translatable("commands.wrights.storage.role_fixed_named", level.getBlockState(ask.pos()).getBlock().getName()), true);
            return result;
        }
        done(player, result);
        // Every click gets an answer the player can see, also one that worked.
        Component answer = result.ok() ? answer(old == null ? null : old.role(), ask.role()) : null;
        if (answer != null) {
            player.displayClientMessage(answer, true);
        }
        return result;
    }

    /** What the player is told when a chest's role was set, changed or taken away; null when nothing changed. */
    @javax.annotation.Nullable
    public static Component answer(@javax.annotation.Nullable ChestRole before, @javax.annotation.Nullable ChestRole after) {
        if (before == after) {
            return null;
        }
        if (after == null) {
            return Component.translatable("commands.wrights.storage.tag_removed");
        }
        if (after == ChestRole.MACHINE) {
            // A furnace is no chest, so it is not called one.
            return Component.translatable("commands.wrights.storage.now_machine");
        }
        Component role = Component.translatable("hud.wrights.storage_role_" + after.id());
        return Component.translatable(before == null ? "commands.wrights.storage.now_tagged" : "commands.wrights.storage.now_role", role);
    }

    public static Result setFilter(ServerPlayer player, StoragePayloads.SetFilter ask) {
        ServerLevel level = player.serverLevel();
        Outcome refused = refused(player, ask.pos());
        ChestTag old = StorageNets.tagAt(level, ask.pos());
        if (refused == null && (old == null || old.role() != ChestRole.STORAGE)) {
            refused = Outcome.NO_TAG;
        }
        if (refused == null && !old.ownedBy(player.getUUID())) {
            refused = Outcome.NOT_YOURS;
        }
        // A picked list is taken whole or not at all: every tag must be one the game has, and the list no longer than
        // a player can make it rule by rule. Names of items the game does not know are left out below, as before.
        if (refused == null && ask.mode() == ChestFilter.Mode.PICK && (ask.items().size() + ask.tags().size() > ChestFilter.MAX_RULES || !knownTags(ask.tags()))) {
            refused = Outcome.NO_TAG;
        }
        if (refused != null) {
            return done(player, Result.of(refused));
        }
        ChestFilter filter = switch (ask.mode()) {
            case ANY -> ChestFilter.any();
            // Going back to remembering keeps what it had learned; the chest's contents are looked at again below.
            case REMEMBER -> old.filter().mode() == ChestFilter.Mode.REMEMBER ? old.filter() : ChestFilter.remember(List.of());
            // A chest that already has rules keeps them: this only names the mode, and the rules are changed one at a time.
            // The screen sends the names it shows. Of a chest that remembered more kinds than a message carries it
            // was sent a part only, so there the chest's own list is used and none of them is dropped.
            case PICK -> old.filter().ruled() ? old.filter()
                    : old.filter().mode() == ChestFilter.Mode.REMEMBER && old.filter().items().size() > StoragePayloads.MAX_NAMES
                            ? ChestFilter.pick(old.filter().items(), List.of())
                    : ChestFilter.pick(known(ask.items()), ask.tags());
        };
        return done(player, StorageNets.tag(player, level, ask.pos(), ChestRole.STORAGE, filter));
    }

    public static Result setWant(ServerPlayer player, StoragePayloads.SetWant ask) {
        Outcome refused = refused(player, ask.pos());
        if (refused == null && ask.count() > 0 && known(List.of(ask.item())).isEmpty()) {
            refused = Outcome.NO_TAG;
        }
        if (refused != null) {
            return done(player, Result.of(refused));
        }
        return done(player, StorageNets.want(player, player.serverLevel(), ask.pos(), ask.item(), ask.count(), false));
    }

    public static Result setPriority(ServerPlayer player, StoragePayloads.SetPriority ask) {
        Outcome refused = refused(player, ask.pos());
        if (refused != null) {
            return done(player, Result.of(refused));
        }
        return done(player, StorageNets.setPriority(player, player.serverLevel(), ask.pos(), Math.clamp(ask.priority(), -99, 99), false));
    }

    /** Whether every one of these is an item tag the game has, with something in it. */
    public static boolean knownTags(List<ResourceLocation> tags) {
        for (ResourceLocation tag : tags) {
            if (BuiltInRegistries.ITEM.getTag(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, tag)).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** Only items that exist: a name the game does not know could never be matched. */
    private static List<ResourceLocation> known(List<ResourceLocation> items) {
        List<ResourceLocation> known = new ArrayList<>();
        for (ResourceLocation item : items) {
            if (BuiltInRegistries.ITEM.get(item) != Items.AIR) {
                known.add(item);
            }
        }
        return known;
    }

    /** Tells the player why not, or sends them their tags again so the change shows at once. */
    private static Result done(ServerPlayer player, Result result) {
        if (result.ok()) {
            StorageSync.push(player);
        } else {
            player.displayClientMessage(message(result.outcome()), true);
        }
        return result;
    }

    /** What the player is told when a change was refused. */
    public static Component message(Outcome outcome) {
        return switch (outcome) {
            case NEEDS_RESEARCH -> Research.needs(TAGS);
            case NEEDS_CHESTS -> Research.needs(CHESTS);
            case NEEDS_MACHINES -> Research.needs(MACHINES);
            default -> Component.translatable(messageKey(outcome));
        };
    }

    public static String messageKey(Outcome outcome) {
        if (outcome == Outcome.LOOK_ONLY) {
            // The same words as for every other change a spectator tries.
            return "message.wrights.spectator_look";
        }
        return "commands.wrights.storage." + outcome.name().toLowerCase(java.util.Locale.ROOT);
    }
}
