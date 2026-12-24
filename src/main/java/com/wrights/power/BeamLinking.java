package com.wrights.power;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;

/**
 * Joining Beam Links by hand. A right-click picks a link; a right-click on a link of the other kind joins the two, or parts them
 * when they were joined already. A right-click on the picked link itself lets go of it. What happened is said over the hotbar.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class BeamLinking {
    /** The link each player has picked. Not saved: it is a click in progress. */
    private static final Map<UUID, GlobalPos> PICKED = new HashMap<>();

    /** What a click did. */
    public enum Result {
        PICKED, CANCELLED, GONE, SAME_KIND, TOO_FAR, FULL, CONNECTED, DISCONNECTED
    }

    private BeamLinking() {
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        PICKED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PICKED.clear();
    }

    /** Send becomes Receive and back. The links of a Send link go when it stops sending. */
    public static void change(ServerPlayer player, BeamLinkBlockEntity link) {
        PICKED.remove(player.getUUID());
        BeamMode mode = link.change();
        say(player, Component.translatable("message.wrights.beam_link.mode_" + mode.getSerializedName()));
        link.getLevel().playSound(null, link.getBlockPos(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7F, mode == BeamMode.SEND ? 1.3F : 0.9F);
    }

    /** A right-click on a link. */
    public static Result click(ServerPlayer player, BeamLinkBlockEntity clicked) {
        GlobalPos here = GlobalPos.of(clicked.getLevel().dimension(), clicked.getBlockPos());
        GlobalPos picked = PICKED.remove(player.getUUID());
        if (picked == null) {
            PICKED.put(player.getUUID(), here);
            say(player, Component.translatable("message.wrights.beam_link.picked_" + clicked.mode().getSerializedName(), at(clicked.getBlockPos())));
            return Result.PICKED;
        }
        if (picked.equals(here)) {
            say(player, Component.translatable("message.wrights.beam_link.cancelled"));
            return Result.CANCELLED;
        }
        if (!picked.dimension().equals(here.dimension()) || !clicked.getLevel().isLoaded(picked.pos())
                || !(clicked.getLevel().getBlockEntity(picked.pos()) instanceof BeamLinkBlockEntity first)) {
            // The first one is no longer there: this click picks anew.
            PICKED.put(player.getUUID(), here);
            say(player, Component.translatable("message.wrights.beam_link.gone_" + clicked.mode().getSerializedName(), at(clicked.getBlockPos())));
            return Result.GONE;
        }
        if (first.mode() == clicked.mode()) {
            say(player, Component.translatable("message.wrights.beam_link.same_" + clicked.mode().getSerializedName()));
            return Result.SAME_KIND;
        }
        BeamLinkBlockEntity send = first.mode() == BeamMode.SEND ? first : clicked;
        BeamLinkBlockEntity receive = send == first ? clicked : first;
        BlockPos from = send.getBlockPos();
        BlockPos to = receive.getBlockPos();
        if (send.targets().contains(to)) {
            send.disconnect(to);
            say(player, Component.translatable("message.wrights.beam_link.disconnected", at(from), at(to)));
            send.getLevel().playSound(null, clicked.getBlockPos(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.BLOCKS, 0.6F, 1.2F);
            return Result.DISCONNECTED;
        }
        int range = WrightsConfig.beamLinkRange(send.lookUpTier());
        if (!BeamMath.inRange(to.getX() - from.getX(), to.getY() - from.getY(), to.getZ() - from.getZ(), range)) {
            say(player, Component.translatable("message.wrights.beam_link.too_far",
                    BeamMath.distance(to.getX() - from.getX(), to.getY() - from.getY(), to.getZ() - from.getZ()), range));
            return Result.TOO_FAR;
        }
        if (send.targets().size() >= WrightsConfig.beamLinkMostLinks()) {
            say(player, Component.translatable("message.wrights.beam_link.full", WrightsConfig.beamLinkMostLinks()));
            return Result.FULL;
        }
        send.connect(to);
        say(player, Component.translatable("message.wrights.beam_link.connected", at(from), at(to)));
        send.getLevel().playSound(null, clicked.getBlockPos(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8F, 1.6F);
        return Result.CONNECTED;
    }

    private static String at(BlockPos pos) {
        return pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }

    private static void say(ServerPlayer player, Component text) {
        player.displayClientMessage(text, true);
    }
}
