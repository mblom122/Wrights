package com.wrights.storage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import com.wrights.WrightsConfig;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.item.ControllerItem;
import com.wrights.job.JobManager;
import com.wrights.logistics.ChestSpots;
import com.wrights.network.BlueprintNetwork;
import com.wrights.power.BeamLinkBlockEntity;
import com.wrights.power.BeamLinking;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.util.Messages;
import com.wrights.platform.Players;

/** Server-side bind / unbind for the per-player digital storage link. */
public final class DigitalBinder {
    private DigitalBinder() {
    }

    public static void bind(ServerPlayer player, BlockPos pos, boolean clear) {
        if (!ControllerItem.isHeld(player) && !clear) {
            Messages.actionBar(player, "message.wrights.need_controller");
            return;
        }
        // A Beam Link is picked, joined or parted, as with empty hands and from no further away.
        if (!clear && pos != null && player.level().isLoaded(pos) && player.level().getBlockEntity(pos) instanceof BeamLinkBlockEntity beam) {
            if (player.level().mayInteract(player, pos) && Players.reaches(player, pos, 1.0)) {
                beam.claim(player);
                BeamLinking.click(player, beam);
            } else {
                Messages.actionBar(player, "message.wrights.out_of_range");
            }
            return;
        }
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        BlueprintSessions.BlueprintSession session = BlueprintSessions.get(player);
        if (!clear && WrightsConfig.refuse(player, WrightsConfig.allowLink())) {
            return;
        }
        if (clear || pos == null || pos.equals(BlockPos.ZERO)) {
            session.setDigitalLink(DigitalLink.NONE);
            library.setDigital(player.getUUID(), DigitalLink.NONE);
            BlueprintNetwork.syncDigital(player);
            Messages.actionBar(player, "message.wrights.digital_unbound");
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        double range = WrightsConfig.MAX_RANGE.getAsInt();
        if (!level.mayInteract(player, pos) || player.distanceToSqr(Vec3.atCenterOf(pos)) > range * range) {
            Messages.actionBar(player, "message.wrights.out_of_range");
            return;
        }
        DigitalLink.Kind kind = DigitalNetworks.bindKindAt(level, pos);
        if (kind == DigitalLink.Kind.AE2) {
            Messages.actionBar(player, "message.wrights.digital_ae2_slot");
            return;
        }
        if (kind != DigitalLink.Kind.RS) {
            Messages.actionBar(player, "message.wrights.digital_not_target");
            return;
        }
        DigitalLink link = new DigitalLink(kind, GlobalPos.of(level.dimension(), pos.immutable()));
        // One without power is linked all the same, with a word about it, as an AE2 network is.
        if (!DigitalNetworks.online(level, link) && DigitalNetworks.trouble(level, link) == DigitalAccess.Trouble.NONE) {
            Messages.actionBar(player, "message.wrights.digital_offline");
            return;
        }
        session.setDigitalLink(link);
        library.setDigital(player.getUUID(), link);
        BlueprintNetwork.syncDigital(player);
        tellBound(player, level, link);
    }

    /**
     * Middle-click in Link mode: takes away what the block that is aimed at is linked to. A Beam Link loses all its beams, a chest is no
     * longer the one the player's builds use, and a digital storage is no longer theirs. From no further away than it was linked from.
     */
    public static void unlink(ServerPlayer player, BlockPos pos) {
        if (!ControllerItem.isHeld(player)) {
            Messages.actionBar(player, "message.wrights.need_controller");
            return;
        }
        if (!(player.level() instanceof ServerLevel level) || !level.isLoaded(pos)) {
            return;
        }
        BeamLinkBlockEntity beam = level.getBlockEntity(pos) instanceof BeamLinkBlockEntity link ? link : null;
        double range = WrightsConfig.MAX_RANGE.getAsInt();
        if (!level.mayInteract(player, pos) || (beam != null ? !Players.reaches(player, pos, 1.0) : player.distanceToSqr(Vec3.atCenterOf(pos)) > range * range)) {
            Messages.actionBar(player, "message.wrights.out_of_range");
            return;
        }
        if (beam != null) {
            BeamLinking.clear(player, beam);
            return;
        }
        BlueprintSessions.BlueprintSession session = BlueprintSessions.get(player);
        String at = pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
        DigitalLink digital = session.digitalLink();
        if (digital != null && digital.bound() && digital.pos().equals(GlobalPos.of(level.dimension(), pos))) {
            bind(player, null, true);
            Messages.actionBar(player, "message.wrights.link_digital_cleared", at);
            return;
        }
        // Either half of a double chest is the chest.
        BlockPos chest = session.supplyPos();
        if (chest != null && level.dimension().equals(session.supplyDimension()) && (chest.equals(pos) || chest.equals(ChestSpots.partner(level, pos)))) {
            JobManager.bindSupply(player, null, true);
            Messages.actionBar(player, "message.wrights.link_chest_cleared", at);
            return;
        }
        Messages.actionBar(player, "message.wrights.link_nothing");
    }

    private static void tellBound(ServerPlayer player, ServerLevel level, DigitalLink link) {
        DigitalAccess.Trouble trouble = DigitalNetworks.trouble(level, link);
        if (trouble != DigitalAccess.Trouble.NONE) {
            Messages.actionBar(player, 0xFFFF5555, "message.wrights.digital_" + trouble.key());
            return;
        }
        Messages.actionBar(player, link.kind() == DigitalLink.Kind.AE2
                ? "message.wrights.digital_bound_ae2"
                : "message.wrights.digital_bound_rs");
    }

    /**
     * Bind from an AE2 wireless access point link slot. The controller is in that slot, not in the hand,
     * and the access point may have been opened through the network rather than by standing beside it.
     */
    public static void bindLinked(ServerPlayer player, GlobalPos pos) {
        if (player == null || pos == null || player.level().getServer() == null) {
            return;
        }
        ServerLevel level = player.level().getServer().getLevel(pos.dimension());
        if (level == null) {
            return;
        }
        DigitalLink.Kind kind = DigitalNetworks.bindKindAt(level, pos.pos());
        if (kind == DigitalLink.Kind.NONE) {
            Messages.actionBar(player, "message.wrights.digital_not_target");
            return;
        }
        DigitalLink link = new DigitalLink(kind, GlobalPos.of(pos.dimension(), pos.pos().immutable()));
        BlueprintSessions.get(player).setDigitalLink(link);
        SchematicLibrary.get(player.level().getServer()).setDigital(player.getUUID(), link);
        BlueprintNetwork.syncDigital(player);
        tellBound(player, level, link);
    }
}
