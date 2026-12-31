package com.wrights.logistics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.network.StoragePayloads;
import com.wrights.platform.Players;

/**
 * The plate on the front of a named chest, and the label bar over an open chest. Every player near a named chest
 * is told its name, its picture and how it is drawn, whoever owns it and whatever they hold; only when that changed.
 * The owner who opens one of their tagged chests is told its label, so it can be set from there.
 */
public final class ChestPlates {
    /** Named chests further from a player than this are not sent. The plate itself is drawn from nearer. */
    public static final int RANGE = 48;
    private static final int EVERY_TICKS = 20;
    /** A click on a block counts as what opened a container for this many ticks. */
    private static final int OPEN_TICKS = 2;
    private static final Map<UUID, List<StoragePayloads.PlateView>> SENT = new HashMap<>();

    /** The block a player last right-clicked, and when. */
    private record Click(GlobalPos pos, long tick) {
    }

    private static final Map<UUID, Click> CLICKED = new HashMap<>();
    /** The tagged chest each player has open with the label bar over it. */
    private static final Map<UUID, GlobalPos> OPEN = new HashMap<>();
    /** The tagged chest each player has open, whoever tagged it: it is looked at the moment they close it. */
    private static final Map<UUID, GlobalPos> LOOKING = new HashMap<>();
    /** The player's own tagged chest they opened last. It stays theirs to set after its screen has closed for its settings. */
    private static final Map<UUID, GlobalPos> AT_HAND = new HashMap<>();
    private static final double AT_HAND_REACH = 8.0D;

    private ChestPlates() {
    }

    /**
     * Whether this is the player's own tagged chest that they opened last, and they still stand by it. Its settings
     * open from a button in its screen, so they are set with no controller in hand.
     */
    public static boolean atHand(ServerPlayer player, BlockPos pos) {
        GlobalPos opened = AT_HAND.get(player.getUUID());
        if (opened == null || !opened.pos().equals(pos) || !atHand(player)) {
            return false;
        }
        ChestTag tag = StorageNets.tagAt(Players.level(player), pos);
        return tag != null && tag.ownedBy(player.getUUID());
    }

    /** Whether the player stands by a tagged chest of their own that they opened last. */
    public static boolean atHand(ServerPlayer player) {
        GlobalPos opened = AT_HAND.get(player.getUUID());
        return opened != null && opened.dimension().equals(player.level().dimension())
                && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(opened.pos())) <= AT_HAND_REACH * AT_HAND_REACH;
    }

    public static void reset() {
        AT_HAND.clear();
        SENT.clear();
        CLICKED.clear();
        OPEN.clear();
        LOOKING.clear();
    }

    public static void forget(ServerPlayer player) {
        AT_HAND.remove(player.getUUID());
        SENT.remove(player.getUUID());
        CLICKED.remove(player.getUUID());
        OPEN.remove(player.getUUID());
        LOOKING.remove(player.getUUID());
    }

    // ------------------------------------------------------------------ the plate

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % EVERY_TICKS == 0) {
            sendAll(server);
        }
    }

    /** Tells every player now whose list changed: after an edit, so the plate follows at once. */
    public static void sendAll(MinecraftServer server) {
        StorageLedger ledger = StorageLedger.get(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            List<StoragePayloads.PlateView> near = near(ledger, player);
            if (!near.equals(SENT.get(player.getUUID()))) {
                SENT.put(player.getUUID(), near);
                PacketDistributor.sendToPlayer(player, new StoragePayloads.Plates(near));
            }
        }
    }

    /** The named chests in the player's dimension within {@link #RANGE}, nearest first. A chest without a name has no plate. */
    public static List<StoragePayloads.PlateView> near(StorageLedger ledger, ServerPlayer player) {
        if (!WrightsConfig.chestSorting()) {
            return List.of();
        }
        BlockPos at = player.blockPosition();
        List<ChestTag> found = new ArrayList<>();
        for (ChestTag chest : ledger.all()) {
            if (!chest.name().isBlank() && chest.pos().dimension().equals(player.level().dimension()) && chest.pos().pos().closerThan(at, RANGE)) {
                found.add(chest);
            }
        }
        found.sort(Comparator.comparingDouble(chest -> chest.pos().pos().distSqr(at)));
        List<StoragePayloads.PlateView> views = new ArrayList<>();
        for (ChestTag chest : found.subList(0, Math.min(StoragePayloads.MAX_TAGS, found.size()))) {
            views.add(new StoragePayloads.PlateView(chest.pos().pos(), Optional.ofNullable(chest.other()), chest.role(), chest.name(), chest.label().glow(),
                    chest.label().color(), Optional.ofNullable(icon(chest, StorageIndex.of(chest.pos())))));
        }
        return views;
    }

    /** The picture of a chest: the item its owner picked, else what the chest proposes. Null for none. */
    @Nullable
    public static ResourceLocation icon(ChestTag chest, StorageIndex.Entry seen) {
        ResourceLocation picked = chest.label().icon();
        return picked != null && BuiltInRegistries.ITEM.get(picked) != Items.AIR ? picked : proposed(chest.filter(), seen.counts());
    }

    /** The picture a chest proposes for itself, from its filter and what the index last counted in it. */
    @Nullable
    public static ResourceLocation proposed(ChestFilter filter, Map<Item, Integer> held) {
        Map<ResourceLocation, Integer> byName = new HashMap<>();
        held.forEach((item, count) -> byName.put(BuiltInRegistries.ITEM.getKey(item), count));
        return choose(filter, byName, tag -> BuiltInRegistries.ITEM.getTag(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, tag))
                .flatMap(named -> named.stream().findFirst()).map(holder -> BuiltInRegistries.ITEM.getKey(holder.value())).orElse(null));
    }

    @Nullable
    public static ResourceLocation choose(ChestFilter filter, Map<ResourceLocation, Integer> held) {
        return choose(filter, held, tag -> null);
    }

    /**
     * The first item a chest is set aside for, by its first "Take" rule, what it remembers or what it asks for, else
     * the item it holds most of. Null when it is set aside for nothing and holds nothing.
     *
     * @param firstOfTag the first item of an item tag, or null for a tag with nothing in it
     */
    @Nullable
    public static ResourceLocation choose(ChestFilter filter, Map<ResourceLocation, Integer> held, java.util.function.Function<ResourceLocation, ResourceLocation> firstOfTag) {
        // The first thing the rules take: the item itself, or the first item of the tag.
        for (ChestFilter.Rule rule : filter.rules()) {
            ResourceLocation item = !rule.take() ? null : rule.tag() ? firstOfTag.apply(rule.id()) : rule.id();
            if (item != null) {
                return item;
            }
        }
        if (filter.mode() != ChestFilter.Mode.ANY && !filter.ruled()) {
            for (ResourceLocation item : filter.items()) {
                return item;
            }
        }
        for (ResourceLocation item : filter.wanted().keySet()) {
            return item;
        }
        ResourceLocation most = null;
        int count = 0;
        for (Map.Entry<ResourceLocation, Integer> entry : held.entrySet()) {
            // Equal counts by name, so that the picture does not flicker between two items.
            if (entry.getValue() > count || entry.getValue() == count && most != null && entry.getKey().compareTo(most) < 0) {
                most = entry.getKey();
                count = entry.getValue();
            }
        }
        return most;
    }

    // ------------------------------------------------------------------ the open chest

    /** Notes the block a player right-clicked, so that a container opened right after is known to be that block. */
    public static void clicked(ServerPlayer player, BlockPos pos) {
        CLICKED.put(player.getUUID(), new Click(GlobalPos.of(player.level().dimension(), pos.immutable()), player.level().getServer().getTickCount()));
    }

    /** A container opened. When it is one of the player's tagged chests, tells the client its label. */
    public static void opened(ServerPlayer player, AbstractContainerMenu menu) {
        Click click = CLICKED.remove(player.getUUID());
        OPEN.remove(player.getUUID());
        LOOKING.remove(player.getUUID());
        AT_HAND.remove(player.getUUID());
        if (click == null || player.level().getServer().getTickCount() - click.tick() > OPEN_TICKS || !click.pos().dimension().equals(player.level().dimension())) {
            return;
        }
        ChestTag opened = Players.level(player).isLoaded(click.pos().pos()) ? StorageNets.tagAt(Players.level(player), click.pos().pos()) : null;
        if (opened != null) {
            LOOKING.put(player.getUUID(), opened.pos());
        }
        labelFor(player, click.pos().pos(), menu.containerId).ifPresent(label -> {
            OPEN.put(player.getUUID(), label.pos());
            AT_HAND.put(player.getUUID(), label.pos());
            PacketDistributor.sendToPlayer(player, label);
            // The tag itself, for the button that opens what the chest takes: it is otherwise sent only with the controller in hand.
            StorageSync.push(player);
        });
    }

    /**
     * A container closed. A tagged chest is looked at right away, so what the player put in or took out is known
     * at once and not when the slow round of the index comes to it, and its net is asked again.
     */
    public static void closed(ServerPlayer player) {
        OPEN.remove(player.getUUID());
        GlobalPos looked = LOOKING.remove(player.getUUID());
        if (looked != null && WrightsConfig.chestSorting()) {
            StorageLedger ledger = StorageLedger.get(player.level().getServer());
            ChestTag tag = StorageIndex.look(player.level().getServer(), ledger, looked);
            if (tag != null) {
                HaulPlanner.forgive(looked, player.level().getGameTime());
                ledger.netsOf(tag).forEach(net -> HaulPlanner.wake(player.level().getServer(), net.port()));
            }
        }
    }

    /**
     * What the label bar over the chest at {@code pos} shows this player, or empty when they get none: the block has no
     * tag, the tag is another player's, or the player may not change tags now.
     */
    public static Optional<StoragePayloads.OpenLabel> labelFor(ServerPlayer player, BlockPos pos, int container) {
        ServerLevel level = Players.level(player);
        if (!WrightsConfig.chestSorting() || player.isSpectator() || !StorageEdits.unlocked(player) || !level.isLoaded(pos)) {
            return Optional.empty();
        }
        ChestTag tag = StorageNets.tagAt(level, pos);
        if (tag == null || !tag.ownedBy(player.getUUID())) {
            return Optional.empty();
        }
        return Optional.of(view(tag, container));
    }

    private static StoragePayloads.OpenLabel view(ChestTag tag, int container) {
        ResourceLocation picked = tag.label().icon();
        return new StoragePayloads.OpenLabel(container, tag.pos(), tag.role(), tag.name(), tag.label().glow(), tag.label().color(),
                Optional.ofNullable(picked), Optional.ofNullable(proposed(tag.filter(), StorageIndex.of(tag.pos()).counts())), tag.label().sort());
    }

    /** After a change to a tag: the plate for everyone near, and the bar of the owner when they have that chest open. */
    public static void changed(MinecraftServer server, ChestTag tag) {
        sendAll(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (tag.pos().equals(OPEN.get(player.getUUID())) && player.containerMenu != player.inventoryMenu && tag.equals(StorageLedger.get(server).tag(tag.pos()))) {
                PacketDistributor.sendToPlayer(player, view(tag, player.containerMenu.containerId));
            }
        }
    }
}
