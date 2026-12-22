package com.wrights.research;

import java.util.UUID;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.item.FreeWork;
import com.wrights.network.BlueprintPayloads;
import com.wrights.util.Messages;

/**
 * The one place that answers "may this player use that yet". Every feature and recipe that
 * research gates asks here, on the server and on the client alike.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class Research {
    /** What the server last said this client's player has finished. Only read on the client. */
    private static volatile long clientMask;
    /** False from joining a world until the server has said what is finished. Only read on the client. */
    private static volatile boolean clientReady;

    private Research() {
    }

    /**
     * True when this player may use what that project unlocks. Always true while research is
     * switched off, in creative mode, and for a player carrying a Creative Controller.
     */
    public static boolean has(Player player, ResearchNode node) {
        if (node == null || !WrightsConfig.research()) {
            return true;
        }
        if (player == null) {
            return false;
        }
        if (FreeWork.of(player)) {
            return true;
        }
        if (player instanceof ServerPlayer server) {
            return ResearchLedger.get(server.getServer()).has(server.getUUID(), node);
        }
        return node.done(clientMask);
    }

    /**
     * Whether the server has told this client its player finished that project, for tooltips that
     * have no player at hand. Creative mode and a Creative Controller are not counted here.
     */
    public static boolean knownToClient(ResearchNode node) {
        return node == null || !WrightsConfig.research() || node.done(clientMask);
    }

    /** {@link #has} for a player who may be offline, by their id: a port working for its owner. */
    public static boolean has(net.minecraft.server.MinecraftServer server, UUID owner, ResearchNode node) {
        if (node == null || !WrightsConfig.research()) {
            return true;
        }
        return server != null && owner != null && ResearchLedger.get(server).has(owner, node);
    }

    /** Like {@link #has}, and tells the player what to research when the answer is no. True when refused. */
    public static boolean refuse(ServerPlayer player, ResearchNode node) {
        if (has(player, node)) {
            return false;
        }
        if (player != null) {
            Messages.actionBar(player, 0xFFFF5555, needs(node));
        }
        return true;
    }

    /** The project that unlocks this part tier, or null for Scout (known from the start). */
    public static ResearchNode partNode(com.wrights.drone.PartSlot slot, int tier) {
        return slot == null ? null : ResearchNode.partTier(ResearchNode.Group.valueOf(slot.name()), tier);
    }

    /** The highest tier of this part the player may make and fit: Scout, or the last one researched in a row. */
    public static int partTop(Player player, com.wrights.drone.PartSlot slot) {
        int top = com.wrights.drone.WrightTier.SCOUT;
        while (top < com.wrights.drone.WrightTier.APEX && has(player, partNode(slot, top + 1))) {
            top++;
        }
        return top;
    }

    /** "Needs research: Mining". */
    public static Component needs(ResearchNode node) {
        return Component.translatable("message.wrights.research_needed", Component.translatable(node.nameKey()));
    }

    /** Samples this project costs on this server. */
    public static int cost(ResearchNode node) {
        return node.cost(WrightsConfig.researchCostPercent());
    }

    public static void acceptClient(long mask) {
        clientMask = mask;
        clientReady = true;
    }

    /** A new world is being joined: what the last one said no longer counts. */
    public static void resetClient() {
        clientMask = 0L;
        clientReady = false;
    }

    /** Whether this client knows its player's research yet, so nothing is put away as locked too early. */
    public static boolean clientReady() {
        return clientReady;
    }

    public static void sync(ServerPlayer player) {
        if (player == null) {
            return;
        }
        long mask = ResearchLedger.get(player.getServer()).mask(player.getUUID());
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.ResearchSync(mask));
    }

    /** A lab finished a project for this player. They are told if they are online, wherever they are. */
    public static void finished(MinecraftServer server, UUID owner, ResearchNode node) {
        ServerPlayer player = server == null || owner == null ? null : server.getPlayerList().getPlayer(owner);
        if (player == null) {
            return;
        }
        sync(player);
        player.sendSystemMessage(Component.translatable("message.wrights.research_done", Component.translatable(node.nameKey()))
                .withStyle(ChatFormatting.GREEN));
        player.playNotifySound(SoundEvents.PLAYER_LEVELUP, player.getSoundSource(), 0.6F, 1.3F);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            sync(player);
        }
    }
}
