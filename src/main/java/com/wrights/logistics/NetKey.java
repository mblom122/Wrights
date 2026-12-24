package com.wrights.logistics;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.GlobalPos;

/**
 * Names one storage net. A placed wrightport has its own net, named by where the port stands.
 * A player has one more for the personal wrightport, named by the player.
 */
public record NetKey(@Nullable GlobalPos port, @Nullable UUID player) {
    public static NetKey placed(GlobalPos port) {
        return new NetKey(port, null);
    }

    public static NetKey personal(UUID player) {
        return new NetKey(null, player);
    }

    public boolean isPlaced() {
        return port != null;
    }
}
