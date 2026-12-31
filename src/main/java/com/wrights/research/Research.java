package com.wrights.research;

import java.util.UUID;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.drone.WrightTier;
import com.wrights.item.FreeWork;
import com.wrights.network.BlueprintPayloads;
import com.wrights.sound.ModSounds;
import com.wrights.util.Messages;
import com.wrights.platform.Players;

/**
 * The one place that answers "may this player use that yet". Every feature and recipe that
 * research gates asks here, on the server and on the client alike.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class Research {
    /** What the server last said this client's player has finished. Only read on the client. */
    private static volatile ResearchSet clientMask = ResearchSet.EMPTY;
    /** The age the server last said this client's player has reached. Only read on the client. */
    private static volatile int clientAge = Ages.FIRST;
    /** False from joining a world until the server has said what is finished. Only read on the client. */
    private static volatile boolean clientReady;

    private Research() {
    }

    /**
     * True when this player may use what that project unlocks, for one with levels all of it ({@link #level}). Always true while research is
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
            return ResearchLedger.get(server.level().getServer()).has(server.getUUID(), node);
        }
        return node.done(clientMask);
    }

    /** The level this player has of a project, 0 for none. All levels whenever {@link #has} would be true for everything. */
    public static int level(Player player, ResearchNode node) {
        if (!WrightsConfig.research() || player != null && FreeWork.of(player)) {
            return node.levels();
        }
        if (player == null) {
            return 0;
        }
        return player instanceof ServerPlayer server ? ResearchLedger.get(server.level().getServer()).level(server.getUUID(), node) : clientMask.level(node);
    }

    /** The same for a player who may be offline, by their id. */
    public static int level(MinecraftServer server, UUID owner, ResearchNode node) {
        if (!WrightsConfig.research()) {
            return node.levels();
        }
        return server == null || owner == null ? 0 : ResearchLedger.get(server).level(owner, node);
    }

    /** What the server has told this client its player has, for where no player is at hand: see {@link #knownToClient}. */
    public static ResearchSet known() {
        return WrightsConfig.research() ? clientMask : ResearchSet.all();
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

    /** What a project is called. A chassis project has the name of its item, so the two never differ. */
    public static Component name(ResearchNode node) {
        return node.group() == ResearchNode.Group.CHASSIS ? Component.translatable("item.wrights.chassis_mk" + node.tier())
                : Component.translatable(node.nameKey());
    }

    /** The same with its level, "Apex Head Boost 3/11", for a project that has them. */
    public static Component name(ResearchNode node, int level) {
        return node.leveled() ? Component.translatable("research.wrights.with_level", name(node), level, node.levels()) : name(node);
    }

    /**
     * What a project does, for a player who has {@code mask}: of one with levels what the next one gives, with what a later level
     * needs besides, and when all are done what they give together.
     */
    public static Component about(ResearchNode node, ResearchSet mask) {
        if (!node.leveled()) {
            return Component.translatable(node.textKey());
        }
        int level = node.next(mask);
        boolean work = node.group() == ResearchNode.Group.WORK;
        if (node.done(mask)) {
            return work ? Component.translatable(node.textKey(), WrightTier.actions(node.tier(), level)) : Component.translatable(node.textKey());
        }
        int atOnce = WrightTier.actions(node.tier(), level);
        int corners = work ? WrightTier.corners(node.tier(), atOnce) : 0;
        MutableComponent about = work ? Component.translatable(node.nameKey() + ".next", atOnce, WrightTier.actions(node.tier(), level - 1))
                : Component.translatable(node.textKey(level));
        if (corners > 0) {
            about.append(" ").append(Component.translatable("research.wrights.work_apex.corners", corners));
        }
        for (ResearchNode need : node.needs()) {
            if (node.needsFrom(need) > level && !node.met(need, mask)) {
                about.append(" ").append(Component.translatable("research.wrights.level_needs", node.needsFrom(need), node.levels(), name(need, node.needsLevel(need))));
            }
        }
        return about;
    }

    /** "Needs research: Mining". Of a project with levels the last one. */
    public static Component needs(ResearchNode node) {
        return Component.translatable("message.wrights.research_needed", name(node, node.levels()));
    }

    /** Samples that level of the project costs on this server. */
    public static int cost(ResearchNode node, int level) {
        return node.cost(level, WrightsConfig.researchCostPercent());
    }

    /** Samples the next level costs a player who has {@code mask}. */
    public static int cost(ResearchNode node, ResearchSet mask) {
        return cost(node, node.next(mask));
    }

    /** Whether a sample of that age is good enough for this project: one of its own age, or of a later one. */
    public static boolean sampleWorks(int sampleAge, ResearchNode node) {
        return node != null && node.takes(sampleAge);
    }

    /** The age this client's player has reached. */
    public static int clientAge() {
        return clientAge;
    }

    public static void acceptClient(ResearchSet mask, int age) {
        clientMask = mask;
        clientAge = Ages.clamp(age);
        clientReady = true;
    }

    /** A new world is being joined: what the last one said no longer counts. */
    public static void resetClient() {
        clientMask = ResearchSet.EMPTY;
        clientAge = Ages.FIRST;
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
        ResearchLedger ledger = ResearchLedger.get(player.level().getServer());
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.ResearchSync(ledger.mask(player.getUUID()), ledger.age(player.getUUID())));
    }

    /** A lab finished that level of a project for this player. They are told if they are online, wherever they are. */
    public static void finished(MinecraftServer server, UUID owner, ResearchNode node, int level) {
        ServerPlayer player = server == null || owner == null ? null : server.getPlayerList().getPlayer(owner);
        if (player == null) {
            return;
        }
        sync(player);
        player.sendSystemMessage(Component.translatable("message.wrights.research_done", name(node, level))
                .withStyle(ChatFormatting.GREEN));
        Players.hear(player, ModSounds.RESEARCH_COMPLETE.get(), player.getSoundSource(), 0.6F, 1.0F);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            sync(player);
        }
    }
}
