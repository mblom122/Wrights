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
import com.wrights.platform.Players;

/**
 * Joining Beam Links by hand. The first right-click picks the link the power comes from, and the second the link it goes to, whether
 * they send or receive. The same two clicks again part them, and the two in the other order turn the beam round. The beam belongs to
 * the link it comes from: that one's level says how far it reaches and how much it carries. A beam that would let power go round in a
 * ring is refused. A right-click on the picked link itself lets go of it. What happened is said over the hotbar.
 * The clicks are the same with empty hands and with the controller in Link mode, where a left-click lets go too.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class BeamLinking {
    /** The link each player has picked. Not saved: it is a click in progress. */
    private static final Map<UUID, GlobalPos> PICKED = new HashMap<>();

    /** What a click did. */
    public enum Result {
        PICKED, CANCELLED, GONE, TOO_FAR, RING, CONNECTED, TURNED, DISCONNECTED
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
            say(player, Component.translatable("message.wrights.beam_link.picked", name(clicked), at(clicked.getBlockPos())));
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
            say(player, Component.translatable("message.wrights.beam_link.gone", name(clicked), at(clicked.getBlockPos())));
            return Result.GONE;
        }
        hold(player, null);
        if (first.targets().contains(clicked.getBlockPos())) {
            first.disconnect(clicked.getBlockPos());
            say(player, Component.translatable("message.wrights.beam_link.disconnected", at(first.getBlockPos()), at(clicked.getBlockPos())));
            clicked.getLevel().playSound(null, clicked.getBlockPos(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.BLOCKS, 0.6F, 1.2F);
            return Result.DISCONNECTED;
        }
        Result refused = refused(player, first, clicked);
        if (refused != null) {
            return refused;
        }
        boolean turned = clicked.targets().contains(first.getBlockPos());
        clicked.disconnect(first.getBlockPos());
        first.connect(clicked.getBlockPos());
        // A Receive link has only what others beam to it. The two may have been clicked in the wrong order.
        String how = first.mode() == BeamMode.RECEIVE && !BeamNets.aimedAt(first) ? "connected_dark" : turned ? "turned" : "connected";
        say(player, Component.translatable("message.wrights.beam_link." + how, name(first), at(first.getBlockPos()), name(clicked), at(clicked.getBlockPos())));
        clicked.getLevel().playSound(null, clicked.getBlockPos(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8F, turned ? 1.3F : 1.6F);
        return turned ? Result.TURNED : Result.CONNECTED;
    }

    private static Component name(BeamLinkBlockEntity link) {
        return Component.translatable(link.mode().nameKey());
    }

    /** Says why power cannot be beamed from the one to the other. Null when it can. */
    @Nullable
    private static Result refused(ServerPlayer player, BeamLinkBlockEntity from, BeamLinkBlockEntity to) {
        BlockPos way = to.getBlockPos().subtract(from.getBlockPos());
        int range = WrightsConfig.beamLinkRange(from.lookUpTier());
        if (!BeamMath.inRange(way.getX(), way.getY(), way.getZ(), range)) {
            say(player, Component.translatable("message.wrights.beam_link.too_far", BeamMath.distance(way.getX(), way.getY(), way.getZ()), range));
            return Result.TOO_FAR;
        }
        if (BeamNets.leads(to, from)) {
            say(player, Component.translatable("message.wrights.beam_link.ring"));
            return Result.RING;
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
        Players.tell(player, text, true);
    }
}
