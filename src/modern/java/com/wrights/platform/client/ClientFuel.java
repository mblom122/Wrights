package com.wrights.platform.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.entity.FuelValues;

import org.jspecify.annotations.Nullable;

/** What burns, as the server has told this client. A class of its own, so that a server never loads it. */
public final class ClientFuel {
    private ClientFuel() {
    }

    public static @Nullable FuelValues values() {
        var level = Minecraft.getInstance().level;
        return level == null ? null : level.fuelValues();
    }
}
