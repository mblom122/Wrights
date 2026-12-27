package com.wrights.power;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

import org.jetbrains.annotations.Nullable;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.network.BeamPayloads;

/**
 * Joining Beam Links by hand. A right-click picks a link; a right-click on another link joins the two, or parts them when they
 * were joined already. A Send link is joined to a Receive link, or to another Send link, which makes a chain. A Receive link is
 * joined to another Receive link to send on what its own block has no room for. The beam belongs to the Send link, and between two
 * of a kind to the one that was picked first: its level says how far the beam reaches and how much it carries. A right-click on the
 * picked link itself lets go of it. What happened is said over the hotbar.
 * The clicks are the same with empty hands and with the controller in Link mode, where a left-click lets go too.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class BeamLinking {
    /** The link each player has picked. Not saved: it is a click in progress. */
    private static final Map<UUID, GlobalPos> PICKED = new HashMap<>();

    /** What a click did. */
    public enum Result {
        PICKED, CANCELLED, GONE, TOO_FAR, FED, RING, CONNECTED, DISCONNECTED
    }

    private BeamLinking() {
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        PICKED.remove(event.getEntity().getUUID());
    }

    /** The player's game forgets the pick when it comes to another world, or back from death. */
    @SubscribeEvent
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        PICKED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        PICKED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PICKED.clear();
        BeamNets.reset();
    }

    /** Whether the player has picked a link and not joined it yet. */
    public static boolean picking(Player player) {
        return PICKED.containsKey(player.getUUID());
    }

    /** Keeps the pick, or ends it with null, and tells the player's game, which shows what the next click does. */
    private static void hold(ServerPlayer player, @Nullable GlobalPos pos) {
        boolean before = (pos == null ? PICKED.remove(player.getUUID()) : PICKED.put(player.getUUID(), pos)) != null;
        if (before != (pos != null)) {
            PacketDistributor.sendToPlayer(player, new BeamPayloads.Picked(pos != null));
        }
    }

    /** Lets go of the picked link, as a second click on it does. */
    public static void letGo(ServerPlayer player) {
        if (picking(player)) {
            hold(player, null);
            say(player, Component.translatable("message.wrights.beam_link.cancelled"));
        }
    }

    /** Send becomes Receive and back. The beams the link owns go. */
    public static void change(ServerPlayer player, BeamLinkBlockEntity link) {
        hold(player, null);
        BeamMode mode = link.change();
        say(player, Component.translatable("message.wrights.beam_link.mode_" + mode.getSerializedName()));
        link.getLevel().playSound(null, link.getBlockPos(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7F, mode == BeamMode.SEND ? 1.3F : 0.9F);
    }

    /** A right-click on a link. */
    public static Result click(ServerPlayer player, BeamLinkBlockEntity clicked) {
        GlobalPos here = GlobalPos.of(clicked.getLevel().dimension(), clicked.getBlockPos());
        GlobalPos picked = PICKED.get(player.getUUID());
        if (picked == null) {
            hold(player, here);
            say(player, Component.translatable("message.wrights.beam_link.picked_" + clicked.mode().getSerializedName(), at(clicked.getBlockPos())));
            return Result.PICKED;
        }
        if (picked.equals(here)) {
            letGo(player);
            return Result.CANCELLED;
        }
        if (!picked.dimension().equals(here.dimension()) || !clicked.getLevel().isLoaded(picked.pos())
                || !(clicked.getLevel().getBlockEntity(picked.pos()) instanceof BeamLinkBlockEntity first)) {
            // The first one is no longer there: this click picks anew.
            hold(player, here);
            say(player, Component.translatable("message.wrights.beam_link.gone_" + clicked.mode().getSerializedName(), at(clicked.getBlockPos())));
            return Result.GONE;
        }
        hold(player, null);
        BeamLinkBlockEntity from = owner(first, clicked);
        BeamLinkBlockEntity to = from == first ? clicked : first;
        if (from.targets().contains(to.getBlockPos())) {
            from.disconnect(to.getBlockPos());
            say(player, Component.translatable("message.wrights.beam_link.disconnected", at(from.getBlockPos()), at(to.getBlockPos())));
            clicked.getLevel().playSound(null, clicked.getBlockPos(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.BLOCKS, 0.6F, 1.2F);
            return Result.DISCONNECTED;
        }
        Result refused = refused(player, from, to);
        if (refused != null) {
            return refused;
        }
        from.connect(to.getBlockPos());
        String how = from.mode() == BeamMode.RECEIVE ? "connected_on" : to.mode() == BeamMode.SEND ? "connected_send" : "connected";
        say(player, Component.translatable("message.wrights.beam_link." + how, at(from.getBlockPos()), at(to.getBlockPos())));
        clicked.getLevel().playSound(null, clicked.getBlockPos(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8F, 1.6F);
        return Result.CONNECTED;
    }

    /**
     * Which of two links the beam between them belongs to. The one that has it, when they are joined already. Else the Send link, and
     * between two of a kind the first one; but when only the second of two Receive links gets any power, it is that one that sends on.
     */
    private static BeamLinkBlockEntity owner(BeamLinkBlockEntity first, BeamLinkBlockEntity clicked) {
        if (first.targets().contains(clicked.getBlockPos())) {
            return first;
        }
        if (clicked.targets().contains(first.getBlockPos())) {
            return clicked;
        }
        if (first.mode() != clicked.mode()) {
            return first.mode() == BeamMode.SEND ? first : clicked;
        }
        return first.mode() == BeamMode.RECEIVE && !BeamNets.aimedAt(first) && BeamNets.aimedAt(clicked) ? clicked : first;
    }

    /** Says why the two cannot be joined. Null when they can. */
    @Nullable
    private static Result refused(ServerPlayer player, BeamLinkBlockEntity from, BeamLinkBlockEntity to) {
        BlockPos way = to.getBlockPos().subtract(from.getBlockPos());
        int range = WrightsConfig.beamLinkRange(from.lookUpTier());
        if (!BeamMath.inRange(way.getX(), way.getY(), way.getZ(), range)) {
            say(player, Component.translatable("message.wrights.beam_link.too_far", BeamMath.distance(way.getX(), way.getY(), way.getZ()), range));
            return Result.TOO_FAR;
        }
        if (from.mode() == BeamMode.SEND) {
            return null;
        }
        // A beam of a Receive link that closed a ring, or was the second into the same links, would never carry anything.
        if (BeamNets.joinedTo(from, to)) {
            say(player, Component.translatable("message.wrights.beam_link.ring"));
            return Result.RING;
        }
        BeamLinkBlockEntity feeder = BeamNets.feeder(to);
        if (feeder != null) {
            say(player, Component.translatable("message.wrights.beam_link.fed", at(to.getBlockPos()), at(feeder.getBlockPos())));
            return Result.FED;
        }
        return null;
    }

    /** Takes away all the beams a link has, its own and those of others to it. Returns how many there were. */
    public static int clear(ServerPlayer player, BeamLinkBlockEntity link) {
        int cleared = 0;
        for (BlockPos target : List.copyOf(link.targets())) {
            link.disconnect(target);
            cleared++;
        }
        for (BeamLinkBlockEntity owner : BeamNets.owners(link)) {
            owner.disconnect(link.getBlockPos());
            cleared++;
        }
        String at = at(link.getBlockPos());
        say(player, cleared == 0 ? Component.translatable("message.wrights.beam_link.cleared_none", at)
                : cleared == 1 ? Component.translatable("message.wrights.beam_link.cleared_one", at) : Component.translatable("message.wrights.beam_link.cleared", at, cleared));
        if (cleared > 0) {
            link.getLevel().playSound(null, link.getBlockPos(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.BLOCKS, 0.6F, 1.2F);
        }
        return cleared;
    }

    private static String at(BlockPos pos) {
        return pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }

    private static void say(ServerPlayer player, Component text) {
        player.displayClientMessage(text, true);
    }
}
