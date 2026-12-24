package com.wrights.block;

import java.util.List;
import java.util.function.Predicate;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.network.GrowerPriceSync;

/**
 * What a Crystal Grower uses each tick. The full price is meant for worlds with a mod that makes power; without one it is a fifth.
 * The server decides, and tells every player: a client may have other mods.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class GrowerPrice {
    public enum Mode {
        AUTO, FULL, LOW
    }

    private static final int CHEAPER = 5;
    private static final int UNKNOWN = -1;

    /** The list the answer below is for: the settings give the same one until they change. */
    private static List<? extends String> asked;
    private static boolean powerMod;
    /** Server side: what the players were told last. */
    private static int told = UNKNOWN;
    /** Client side: what the server said. */
    private static int heard = UNKNOWN;

    private GrowerPrice() {
    }

    /** Server side: Forge Energy for each tick a crystal grows. 0 when it needs none. */
    public static int perTick() {
        return of(WrightsConfig.crystalGrowerFullPrice(), WrightsConfig.crystalGrowerPrice(), GrowerPrice::hasPowerMod);
    }

    static int of(int full, Mode mode, java.util.function.BooleanSupplier powerMod) {
        boolean low = mode == Mode.LOW || mode == Mode.AUTO && !powerMod.getAsBoolean();
        return full <= 0 ? 0 : low ? Math.max(1, full / CHEAPER) : full;
    }

    private static boolean hasPowerMod() {
        List<? extends String> list = WrightsConfig.crystalGrowerPowerMods();
        if (list != asked) {
            powerMod = anyLoaded(list, ModList.get()::isLoaded);
            asked = list;
        }
        return powerMod;
    }

    /** The generators of this mod never count, only what other mods make. */
    static boolean anyLoaded(List<? extends String> ids, Predicate<String> loaded) {
        return ids.stream().map(id -> id.toLowerCase(java.util.Locale.ROOT)).anyMatch(id -> !id.equals(WrightsMod.MOD_ID) && loaded.test(id));
    }

    /** Client side: the price on this server. */
    public static int shown() {
        return heard == UNKNOWN ? WrightsConfig.crystalGrowerFullPrice() : heard;
    }

    /** Client side: what one crystal costs on this server. */
    public static long shownForOne() {
        return (long) shown() * WrightsConfig.crystalGrowTicks();
    }

    public static void hear(int price) {
        heard = price;
    }

    public static void forget() {
        heard = UNKNOWN;
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, new GrowerPriceSync(perTick()));
        }
    }

    /** Settings can change while the server runs. */
    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 20 != 0) {
            return;
        }
        int now = perTick();
        if (now != told) {
            told = now;
            PacketDistributor.sendToAllPlayers(new GrowerPriceSync(now));
        }
    }
}
