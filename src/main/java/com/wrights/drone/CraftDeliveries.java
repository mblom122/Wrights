package com.wrights.drone;

import java.util.ArrayList;
import java.util.List;
import java.util.ListIterator;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.item.ModItems;
import com.wrights.item.PersonalWrightportItem;
import com.wrights.item.WrightItem;
import com.wrights.network.BlueprintPayloads;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;
import com.wrights.storage.ItemSource;
import com.wrights.util.Messages;

/**
 * After a manage-page craft starts, finished wrights sit in digital storage until this
 * pulls them into the hangar that asked for them.
 */
public final class CraftDeliveries {
    private static final int CANCELLED = -1;
    private static final long LIFE_TICKS = 20L * 60L * 10L;
    private static final ThreadLocal<Hangar> ACTIVE = new ThreadLocal<>();
    private static final List<Delivery> WAITING = new ArrayList<>();

    private CraftDeliveries() {
    }

    /** Forgets waiting deliveries when the server stops, so they cannot fire in another world. */
    public static void reset() {
        WAITING.clear();
        ACTIVE.remove();
    }

    public static void push(Hangar hangar) {
        ACTIVE.set(hangar);
    }

    public static void pop() {
        ACTIVE.remove();
    }

    /** Hangar currently being edited from Manage (personal or placed). */
    @Nullable
    public static Hangar active() {
        return ACTIVE.get();
    }

    /**
     * The network is already making this item, so it took no new order. Parts can wait for that
     * craft. Wrights cannot, because the finished ones belong to the hangar that ordered them.
     * Returns whether the caller may treat the item as ordered.
     */
    public static boolean alreadyRunning(ServerPlayer player, Item item) {
        if (item != ModItems.WRIGHT.get()) {
            return true;
        }
        DigitalNetworks.explainCraftFailure(player, "message.wrights.craft_pending");
        return false;
    }

    /**
     * The network accepted a plan. {@code planned} may be less than {@code requested}. Finished
     * wrights go to {@code hangar}, which is the one that was active when the order was placed.
     */
    public static void accepted(ServerPlayer player, DigitalLink link, @Nullable Hangar hangar, ItemStack variant,
            long planned, long requested) {
        if (player == null || variant.isEmpty() || planned <= 0L) {
            return;
        }
        Item item = variant.getItem();
        ItemStack named = new ItemStack(item);
        if (planned < requested) {
            Messages.actionBar(player, "message.wrights.digital_craft_partial", planned, requested, named.getHoverName());
        } else {
            Messages.actionBar(player, "message.wrights.digital_crafted", planned, named.getHoverName());
        }
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.DigitalUse(List.of(
                new BlueprintPayloads.DigitalUseLine(Item.getId(item), 0, (int) Math.min(Integer.MAX_VALUE, planned)))));
        if (item != ModItems.WRIGHT.get() || hangar == null) {
            return;
        }
        int take = (int) Math.min(Integer.MAX_VALUE, Math.min(requested, planned));
        WAITING.add(new Delivery(player.getUUID(), hangar, link, variant.copyWithCount(1), take,
                player.server.overworld().getGameTime() + LIFE_TICKS));
    }

    public static void tick(MinecraftServer server) {
        // Poll twice a second. Each attempt checks the port, ownership cap and storage network.
        if (WAITING.isEmpty() || server.getTickCount() % 10 != 0) {
            return;
        }
        ListIterator<Delivery> entries = WAITING.listIterator();
        while (entries.hasNext()) {
            Delivery delivery = entries.next();
            if (server.overworld().getGameTime() > delivery.until) {
                entries.remove();
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(delivery.player);
            if (player == null) {
                continue;
            }
            if (!delivery.link.equals(ItemSource.linkOf(player))) {
                Messages.actionBar(player, "message.wrights.delivery_link_changed");
                entries.remove();
                continue;
            }
            int added = deliver(player, delivery);
            if (added == CANCELLED) {
                // Never mutate WAITING directly from a delivery while this iterator is live.
                entries.remove();
                continue;
            }
            if (added == 0) {
                continue;
            }
            int rest = delivery.remaining - added;
            if (rest <= 0) {
                entries.remove();
            } else {
                entries.set(delivery.withRemaining(rest));
            }
        }
    }

    private static int deliver(ServerPlayer player, Delivery delivery) {
        Hangar hangar = delivery.hangar;
        if (!loaded(player.getServer(), hangar)) {
            return 0;
        }
        Swarm swarm = swarmAt(player, hangar);
        if (swarm == null) {
            return CANCELLED;
        }
        int room = room(player, hangar.owner, swarm);
        if (room <= 0) {
            Messages.actionBar(player, "message.wrights.drone_full", swarm.slots());
            return CANCELLED;
        }
        List<ItemStack> delivered = pull(player, delivery, Math.min(room, delivery.remaining));
        if (delivered.isEmpty()) {
            return 0;
        }
        dockAt(player, hangar, delivered);
        HangarDock.show(player, hangar, delivered.stream().map(WrightItem::parts).toList());
        Messages.actionBar(player, "message.wrights.wrights_added", delivered.size());
        return delivered.size();
    }

    /** False for a placed port whose chunk is not loaded. */
    static boolean loaded(MinecraftServer server, Hangar hangar) {
        ServerLevel level = hangar.placed() ? server.getLevel(hangar.dimension) : null;
        return level == null || level.isLoaded(hangar.pos);
    }

    /** What is in that port now, or null when it is gone, not loaded or someone else's. */
    @Nullable
    static Swarm swarmAt(ServerPlayer player, Hangar hangar) {
        if (hangar.placed()) {
            WrightportBlockEntity port = portAt(player, hangar);
            return port == null ? null : port.swarm();
        }
        ItemStack stack = WrightportPlaces.stack(player, hangar.kind, hangar.index);
        return stack.getItem() instanceof PersonalWrightportItem ? Swarm.from(stack) : null;
    }

    @Nullable
    private static WrightportBlockEntity portAt(ServerPlayer player, Hangar hangar) {
        ServerLevel level = player.getServer().getLevel(hangar.dimension);
        return level != null && level.isLoaded(hangar.pos) && level.getBlockEntity(hangar.pos) instanceof WrightportBlockEntity port
                && java.util.Objects.equals(hangar.owner, port.owner()) ? port : null;
    }

    /** Puts these wrights in the port, as many as it has room for. Returns how many that were. */
    static int dockAt(ServerPlayer player, Hangar hangar, List<ItemStack> wrights) {
        Swarm swarm = swarmAt(player, hangar);
        int count = swarm == null ? 0 : Math.min(wrights.size(), room(player, hangar.owner, swarm));
        if (count > 0) {
            write(player, hangar, dock(swarm, wrights.subList(0, count)));
        }
        return count;
    }

    /** Changes what is in a port that {@link #swarmAt} found. */
    static void write(ServerPlayer player, Hangar hangar, Swarm swarm) {
        if (hangar.placed()) {
            WrightportBlockEntity port = portAt(player, hangar);
            if (port != null) {
                port.setSwarm(swarm);
                PlacedPortManage.swarm(player, hangar.dimension.location().toString(), hangar.pos);
            }
        } else {
            WrightportPlaces.write(player, hangar.kind, hangar.index, swarm);
            ManageLock.hold(player, hangar.kind, hangar.index);
        }
    }

    private static int room(ServerPlayer player, UUID owner, Swarm swarm) {
        int portRoom = swarm.room();
        if (portRoom <= 0) {
            return 0;
        }
        int capRoom = WrightLedger.room(player.serverLevel().getServer(), owner);
        if (capRoom <= 0) {
            return 0;
        }
        return Math.min(portRoom, capRoom);
    }

    private static Swarm dock(Swarm swarm, List<ItemStack> stacks) {
        for (ItemStack stack : stacks) {
            swarm = swarm.addUnit(WrightItem.parts(stack), WrightItem.nameOf(stack));
        }
        return swarm;
    }

    /** Takes only the variant that was ordered, so named and custom wrights stay in storage. */
    private static List<ItemStack> pull(ServerPlayer player, Delivery delivery, int want) {
        ServerLevel level = DigitalNetworks.levelOf(player, delivery.link.pos());
        int taken = DigitalNetworks.extractExact(player, level, delivery.link, delivery.variant, want);
        // Docking only reads the parts and name of each identical, single-item variant.
        return java.util.Collections.nCopies(taken, delivery.variant);
    }

    public record Hangar(UUID owner, int kind, int index, ResourceKey<Level> dimension, BlockPos pos) {
        public static Hangar personal(UUID owner, int kind, int index) {
            return new Hangar(owner, kind, index, null, null);
        }

        public static Hangar placed(UUID owner, ResourceKey<Level> dimension, BlockPos pos) {
            return new Hangar(owner, -1, -1, dimension, pos);
        }

        public boolean placed() {
            return pos != null && dimension != null;
        }
    }

    private record Delivery(UUID player, Hangar hangar, DigitalLink link, ItemStack variant, int remaining, long until) {
        private Delivery withRemaining(int rest) {
            return new Delivery(player, hangar, link, variant, rest, until);
        }
    }
}
