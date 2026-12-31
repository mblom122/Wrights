package com.wrights.sound;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;

import com.wrights.util.Messages;
import com.wrights.platform.Players;

/** The sounds the server plays for wrights, their ports and the jobs a player starts. */
public final class WrightSounds {
    /** A crew leaves or docks as one sound per port. */
    private static final SoundGate PORT = new SoundGate(4, false);
    /** Mirrored copies, bridges and Dig with me start many jobs for one thing the player did. */
    private static final SoundGate CONFIRM = new SoundGate(20, true);

    private record PortKey(Object port, SoundEvent sound) {
    }

    private WrightSounds() {
    }

    /** A wright leaves a placed port or docks in it. */
    public static void port(ServerLevel level, BlockPos port, SoundEvent sound) {
        if (PORT.open(new PortKey(port.immutable(), sound), level.getGameTime())) {
            level.playSound(null, port, sound, SoundSource.BLOCKS, 0.6F, 1.0F);
        }
    }

    /** A wright leaves the port on this player's back or docks in it. */
    public static void pack(ServerPlayer wearer, SoundEvent sound) {
        if (PORT.open(new PortKey(wearer.getUUID(), sound), wearer.level().getGameTime())) {
            wearer.level().playSound(null, wearer.getX(), wearer.getY(), wearer.getZ(), sound, SoundSource.NEUTRAL, 0.5F, 1.0F);
        }
    }

    public static void at(Entity wright, SoundEvent sound, float volume, float pitch) {
        wright.level().playSound(null, wright.getX(), wright.getY(), wright.getZ(), sound, SoundSource.NEUTRAL, volume, pitch);
    }

    /** Only this player hears it. */
    public static void tell(ServerPlayer player, SoundEvent sound, float volume) {
        Players.hear(player, sound, SoundSource.PLAYERS, volume, 1.0F);
    }

    /** A job of this player's was started or put in the queue. */
    public static void jobConfirmed(ServerPlayer player) {
        if (!Messages.quiet() && CONFIRM.open(player.getUUID(), player.level().getServer().getTickCount())) {
            tell(player, ModSounds.BLUEPRINT_CONFIRM.get(), 0.6F);
        }
    }
}
