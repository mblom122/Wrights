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

/**
 * What a player does to chest tags with the controller in hand. The client only asks; everything is
 * checked here again, and {@link StorageNets} checks whose chest and whose port it is.
 */
public final class StorageEdits {
    /** A chest further away than this was not clicked on by this player. */
    private static final double REACH = 64.0D;

    private StorageEdits() {
    }

    /**
     * Whether this player may tag chests at all. Open to everyone for now; the one place to ask for a
     * research project when tagging becomes one.
     */
    public static boolean unlocked(ServerPlayer player) {
        return true;
    }

    /** Null when the player may edit the chest at {@code pos}, else why not. */
    private static Outcome refused(ServerPlayer player, BlockPos pos) {
        if (player.isSpectator()) {
            return Outcome.LOOK_ONLY;
        }
        if (!unlocked(player) || !ControllerItem.isHeld(player)) {
            return Outcome.NO_ACCESS;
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
        if (ask.role() == null) {
            return done(player, StorageNets.untag(player, level, ask.pos(), false));
        }
        // Setting the role a chest already has keeps what it was told to take.
        ChestTag old = StorageNets.tagAt(level, ask.pos());
        ChestFilter kept = old != null && old.role() == ask.role() ? old.filter() : null;
        return done(player, StorageNets.tag(player, level, ask.pos(), ask.role(), kept));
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
        if (refused != null) {
            return done(player, Result.of(refused));
        }
        ChestFilter filter = switch (ask.mode()) {
            case ANY -> ChestFilter.any();
            // Going back to remembering keeps what it had learned; the chest's contents are looked at again below.
            case REMEMBER -> old.filter().mode() == ChestFilter.Mode.REMEMBER ? old.filter() : ChestFilter.remember(List.of());
            case PICK -> ChestFilter.pick(known(ask.items()), ask.tags());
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
            player.displayClientMessage(Component.translatable(messageKey(result.outcome())), true);
        }
        return result;
    }

    public static String messageKey(Outcome outcome) {
        if (outcome == Outcome.LOOK_ONLY) {
            // The same words as for every other change a spectator tries.
            return "message.wrights.spectator_look";
        }
        return "commands.wrights.storage." + outcome.name().toLowerCase(java.util.Locale.ROOT);
    }
}
