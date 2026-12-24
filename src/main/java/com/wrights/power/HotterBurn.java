package com.wrights.power;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;

import com.wrights.WrightsConfig;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/** The Hotter Burn research of a player: what it is now, and what it does to the Fuel Generator Module of a wrightport. */
public final class HotterBurn {
    private HotterBurn() {
    }

    /** 0 without the research, to 3. For an owner who may be away. */
    public static int level(@Nullable MinecraftServer server, @Nullable UUID owner) {
        return CoalBurn.level(Research.has(server, owner, ResearchNode.HOTTER_BURN_1), Research.has(server, owner, ResearchNode.HOTTER_BURN_2),
                Research.has(server, owner, ResearchNode.HOTTER_BURN_3));
    }

    /** The same for a player who is here, on either side. */
    public static int level(Player player) {
        return CoalBurn.level(Research.has(player, ResearchNode.HOTTER_BURN_1), Research.has(player, ResearchNode.HOTTER_BURN_2),
                Research.has(player, ResearchNode.HOTTER_BURN_3));
    }

    /** Forge Energy per burning tick a Fuel Generator Module makes at that level. */
    public static int moduleRate(int level) {
        int base = WrightsConfig.fuelEnergy();
        if (level <= 0 || !WrightsConfig.hotterBurnFuelModule()) {
            return base;
        }
        return CoalBurn.scaledRate(base, WrightsConfig.coalGeneratorPerTick(0), WrightsConfig.coalGeneratorPerTick(level));
    }

    /** Ticks a fuel item burns in a Fuel Generator Module at that level. */
    public static int moduleBurnTime(int burnTime, int level) {
        if (level <= 0 || !WrightsConfig.hotterBurnFuelModule()) {
            return burnTime;
        }
        return CoalBurn.scaledBurnTime(burnTime, WrightsConfig.coalGeneratorPerTick(0), WrightsConfig.coalGeneratorPerTick(level),
                WrightsConfig.coalGeneratorPerCoal(0), WrightsConfig.coalGeneratorPerCoal(level));
    }
}
