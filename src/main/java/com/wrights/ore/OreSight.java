package com.wrights.ore;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.item.FreeWork;
import com.wrights.network.OrePayloads;
import com.wrights.research.Research;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

/** What a player can tell apart and looks for, decided on the server: a client is only ever told what this allows. */
public final class OreSight {
    private static final int EVERY_TICKS = 20;
    /** What each player was told last, so they are only told of a change. */
    private static final Map<UUID, OrePayloads.Sight> SENT = new HashMap<>();

    private OreSight() {
    }

    /** The player's lens level, 0 to 4. All of them in creative, with a Creative Controller and while research is off. */
    public static int level(ServerPlayer player) {
        return !WrightsConfig.research() || FreeWork.of(player) ? OreLens.values().length
                : ResearchLedger.get(player.level().getServer()).lens(player.getUUID());
    }

    /** How many kinds the player may pick at once. */
    public static int picks(ServerPlayer player) {
        return WrightsConfig.orePicks(level(player));
    }

    /** Whether the player may know the name of that kind. */
    public static boolean names(ServerPlayer player, String kind) {
        return names(level(player), kind);
    }

    public static boolean names(int level, String kind) {
        OreLens lens = kind == null ? null : OreKinds.lens(kind);
        return lens != null && lens.level() <= level;
    }

    /** The kinds the player's scanner looks for. Empty for all of them. */
    public static List<String> picked(ServerPlayer player) {
        int level = level(player);
        return OreFilter.counting(OreLedger.get(player.level().getServer()).picks(player.getUUID()), kind -> names(level, kind), WrightsConfig.orePicks(level));
    }

    /** Looks for that kind too, or no more. False for one the player cannot tell apart: the client may ask for anything. */
    public static boolean pick(ServerPlayer player, String kind) {
        if (!names(player, kind) || picks(player) == 0) {
            return false;
        }
        OreLedger.get(player.level().getServer()).setPicks(player.getUUID(), OreFilter.toggle(picked(player), kind, picks(player)));
        sync(player);
        return true;
    }

    public static void pickAll(ServerPlayer player) {
        OreLedger.get(player.level().getServer()).setPicks(player.getUUID(), List.of());
        sync(player);
    }

    /** The player's ore map as they may see it, the oldest chunk first: ores without a name are one lump. */
    public static Map<OrePlace, OreChunk> map(ServerPlayer player) {
        int level = level(player);
        Map<OrePlace, OreChunk> seen = new java.util.LinkedHashMap<>();
        OreLedger.get(player.level().getServer()).map(player.getUUID()).forEach((place, chunk) -> seen.put(place, chunk.seen(kind -> names(level, kind))));
        return seen;
    }

    /** What the player's client is told of the filter. */
    public static OrePayloads.Sight view(ServerPlayer player) {
        int level = level(player);
        return new OrePayloads.Sight(Research.has(player, ResearchNode.SCANNING), level, WrightsConfig.orePicks(level), OreKinds.known(level), picked(player));
    }

    public static void sync(ServerPlayer player) {
        OrePayloads.Sight now = view(player);
        if (!now.equals(SENT.put(player.getUUID(), now))) {
            PacketDistributor.sendToPlayer(player, now);
        }
    }

    /** Now and then, since research, creative mode and a Creative Controller all change it. */
    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % EVERY_TICKS == 0) {
            server.getPlayerList().getPlayers().forEach(OreSight::sync);
        }
    }

    /** A player who just came in has nothing yet, whatever they were sent the last time. */
    public static void forget(ServerPlayer player) {
        SENT.remove(player.getUUID());
    }

    public static void reset() {
        SENT.clear();
    }
}
