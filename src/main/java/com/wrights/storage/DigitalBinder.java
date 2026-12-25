package com.wrights.storage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import com.wrights.WrightsConfig;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.item.ControllerItem;
import com.wrights.network.BlueprintNetwork;
import com.wrights.power.BeamLinkBlockEntity;
import com.wrights.power.BeamLinking;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.util.Messages;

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
            if (player.level().mayInteract(player, pos) && player.canInteractWithBlock(pos, 1.0)) {
                beam.claim(player);
                BeamLinking.click(player, beam);
            } else {
                Messages.actionBar(player, "message.wrights.out_of_range");
            }
            return;
        }
        SchematicLibrary library = SchematicLibrary.get(player.getServer());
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
        if (player == null || pos == null || player.getServer() == null) {
            return;
        }
        ServerLevel level = player.getServer().getLevel(pos.dimension());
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
        SchematicLibrary.get(player.getServer()).setDigital(player.getUUID(), link);
        BlueprintNetwork.syncDigital(player);
        tellBound(player, level, link);
    }
}
