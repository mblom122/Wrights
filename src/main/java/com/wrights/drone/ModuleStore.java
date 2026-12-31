package com.wrights.drone;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.item.WrightItem;
import com.wrights.item.WrightModuleItem;
import com.wrights.job.JobSupply;
import com.wrights.logistics.ChestSpots;
import com.wrights.logistics.ItemAccess;
import com.wrights.logistics.NetStock;
import com.wrights.logistics.PortStorage;
import com.wrights.logistics.StorageNet;
import com.wrights.logistics.StorageNets;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;
import com.wrights.storage.ItemSource;

/**
 * The modules and pickaxes a player has for the wrights of a port: in the inventory, in the port's chests and in the bound
 * digital network. It counts them, and puts one of them in from where it lies.
 */
public final class ModuleStore {
    /** Kinds that are told of at most. A player with more has the best of them. */
    public static final int MAX = 64;

    private ModuleStore() {
    }

    /**
     * One kind, and how many of it lie where.
     *
     * @param one what it is, a stack of one
     * @param net how many the network has besides those in the chests: it can reach into them, and then holds the same ones
     */
    public record Found(ModuleSlot slot, ItemStack one, int bag, int chest, int net) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Found> STREAM_CODEC = StreamCodec.composite(
                NeoForgeStreamCodecs.enumCodec(ModuleSlot.class), Found::slot, ItemStack.STREAM_CODEC, Found::one,
                ByteBufCodecs.VAR_INT, Found::bag, ByteBufCodecs.VAR_INT, Found::chest, ByteBufCodecs.VAR_INT, Found::net, Found::new);

        public long total() {
            return (long) bag + chest + net;
        }
    }

    /** What a player's network held when it was last read. @param until the server tick it is read again */
    private record Read(DigitalLink link, int until, List<Kind> kinds) {
    }

    private record Kind(ItemStack one, long count) {
    }

    /** An open port asks every second, and a network can hold thousands of kinds, so it is read this seldom for each player. */
    private static final int FRESH_TICKS = 100;
    /** After a change it is read again this soon. Not at once: a network may tell the old number for a moment. */
    private static final int SETTLE_TICKS = 20;
    private static final Map<UUID, Read> READ = new HashMap<>();

    /** Reads the player's network again the next time it is asked for. */
    public static void forget(UUID player) {
        READ.remove(player);
    }

    public static void reset() {
        READ.clear();
    }

    /** So many more or fewer of it were just put into the network or taken out. */
    private static void moved(ServerPlayer player, ItemStack one, int more) {
        Read read = READ.get(player.getUUID());
        if (read == null) {
            return;
        }
        List<Kind> kinds = new ArrayList<>();
        long before = 0;
        for (Kind kind : read.kinds()) {
            if (ItemStack.isSameItemSameComponents(kind.one(), one)) {
                before += kind.count();
            } else {
                kinds.add(kind);
            }
        }
        if (before + more > 0) {
            kinds.add(new Kind(one.copyWithCount(1), before + more));
        }
        READ.put(player.getUUID(), new Read(read.link(), Math.min(read.until(), player.level().getServer().getTickCount() + SETTLE_TICKS), List.copyOf(kinds)));
    }

    private static final class Tally {
        private final List<Found> found = new ArrayList<>();

        private void add(ServerPlayer player, ItemStack stack, long count, int where) {
            if (count <= 0 || stack.getItem() instanceof WrightModuleItem module && !module.kind().works(player)) {
                return;
            }
            for (ModuleSlot slot : ModuleSlot.values()) {
                if (!slot.accepts(stack) || !slot.open(player)) {
                    continue;
                }
                int more = (int) Math.min(count, Integer.MAX_VALUE / 4);
                int at = 0;
                while (at < found.size() && !(found.get(at).slot() == slot && ItemStack.isSameItemSameComponents(found.get(at).one(), stack))) {
                    at++;
                }
                Found old = at < found.size() ? found.get(at) : new Found(slot, stack.copyWithCount(1), 0, 0, 0);
                Found now = new Found(slot, old.one(), old.bag() + (where == 0 ? more : 0), old.chest() + (where == 1 ? more : 0), old.net() + (where == 2 ? more : 0));
                if (at < found.size()) {
                    found.set(at, now);
                } else {
                    found.add(now);
                }
            }
        }
    }

    static final int BAG = 0;
    static final int CHEST = 1;
    static final int NET = 2;

    interface Visitor {
        /** @param where {@link #BAG}, {@link #CHEST} or {@link #NET}, and there only what is not in a chest that was visited */
        void visit(ItemStack stack, long count, int where);
    }

    /** Goes through what the player has for that port, of the kinds that {@link #fits}. */
    static void walk(ServerPlayer player, Hangar home, Predicate<ItemStack> which, Visitor visitor) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (which.test(inventory.getItem(i))) {
                visitor.visit(inventory.getItem(i), inventory.getItem(i).getCount(), BAG);
            }
        }
        ItemAccess chest = chest(player, home);
        for (int i = 0; chest != null && i < chest.slots(); i++) {
            if (which.test(chest.stack(i))) {
                visitor.visit(chest.stack(i), chest.stack(i).getCount(), CHEST);
            }
        }
        DigitalLink link = link(player, home);
        ServerLevel level = network(player, link);
        List<Kind> kinds = kinds(player, level, link).stream().filter(kind -> which.test(kind.one())).toList();
        if (!kinds.isEmpty()) {
            List<ItemAccess> reached = reached(player, home, level, link);
            for (Kind kind : kinds) {
                long count = kind.count() - held(reached, kind.one());
                if (count > 0) {
                    visitor.visit(kind.one(), count, NET);
                }
            }
        }
    }

    /** All of them by slot, the best first. */
    public static List<Found> find(ServerPlayer player, Hangar home) {
        Tally tally = new Tally();
        walk(player, home, stack -> !(stack.getItem() instanceof WrightItem), (stack, count, where) -> tally.add(player, stack, count, where));
        Comparator<Found> best = Comparator.comparing(Found::slot);
        return tally.found.stream().sorted(best.thenComparing(each -> -level(each.one()))).limit(MAX).toList();
    }

    /** The modules, pickaxes and wrights in the network, as read a few seconds ago at most. Nothing from one that is off. */
    private static List<Kind> kinds(ServerPlayer player, @Nullable ServerLevel level, @Nullable DigitalLink link) {
        if (level == null || !DigitalNetworks.online(level, link)) {
            forget(player.getUUID());
            return List.of();
        }
        int now = player.level().getServer().getTickCount();
        Read read = READ.get(player.getUUID());
        if (read == null || !read.link().equals(link) || now >= read.until() || read.until() - now > FRESH_TICKS) {
            List<Kind> kinds = new ArrayList<>();
            DigitalNetworks.variants(level, link, ModuleStore::fits, (stack, count) -> kinds.add(new Kind(stack.copyWithCount(1), count)));
            read = new Read(link, now + FRESH_TICKS, List.copyOf(kinds));
            READ.put(player.getUUID(), read);
        }
        return read.kinds();
    }

    /** Those of the port's chests that the network reaches into. */
    private static List<ItemAccess> reached(ServerPlayer player, Hangar home, ServerLevel level, DigitalLink link) {
        List<GlobalPos> places = new ArrayList<>();
        StorageNet net;
        GlobalPos own;
        if (home.placed()) {
            ServerLevel at = port(player, home) == null ? null : player.level().getServer().getLevel(home.dimension());
            if (at == null) {
                return List.of();
            }
            own = JobSupply.portChest(at, home.pos()) == null ? null : GlobalPos.of(home.dimension(), port(player, home).supplyChest());
            net = PortStorage.of(at, home.pos()).net();
        } else {
            own = ItemSource.chestOf(player);
            net = StorageNets.netOfPlayer(player.level().getServer(), player.getUUID());
        }
        if (own != null) {
            places.add(own);
        }
        NetStock.feeding(net, own).forEach(chest -> places.add(chest.pos()));
        List<ItemAccess> reached = new ArrayList<>();
        for (GlobalPos place : places) {
            if (!place.dimension().equals(level.dimension()) || !level.isLoaded(place.pos())) {
                continue;
            }
            BlockPos other = ChestSpots.partner(level, place.pos());
            if (DigitalNetworks.reaches(level, link, place.pos()) || other != null && level.isLoaded(other) && DigitalNetworks.reaches(level, link, other)) {
                ItemAccess access = ItemAccess.at(level, place.pos());
                if (access != null) {
                    reached.add(access);
                }
            }
        }
        return reached;
    }

    private static long held(List<ItemAccess> chests, ItemStack one) {
        long held = 0;
        for (ItemAccess chest : chests) {
            for (int i = 0; i < chest.slots(); i++) {
                held += ItemStack.isSameItemSameComponents(chest.stack(i), one) ? chest.stack(i).getCount() : 0;
            }
        }
        return held;
    }

    /** That placed port, when it is loaded and the player's own. */
    @Nullable
    private static WrightportBlockEntity port(ServerPlayer player, Hangar home) {
        ServerLevel level = player.level().getServer().getLevel(home.dimension());
        return level != null && level.isLoaded(home.pos()) && level.getBlockEntity(home.pos()) instanceof WrightportBlockEntity port && player.getUUID().equals(port.owner()) ? port : null;
    }

    /** A quick look, for the many kinds of item in a network. */
    @SuppressWarnings("deprecation")
    private static boolean fits(Item item) {
        return item instanceof WrightModuleItem || item instanceof WrightItem || item.builtInRegistryHolder().is(ItemTags.PICKAXES);
    }

    private static int level(ItemStack stack) {
        return stack.getItem() instanceof WrightModuleItem module ? module.kind().level() : stack.getMaxDamage();
    }

    @Nullable
    private static ServerLevel network(ServerPlayer player, @Nullable DigitalLink link) {
        return link == null || !link.bound() ? null : DigitalNetworks.levelOf(player, link.pos());
    }

    /** The player's network, when that port may use it. */
    private static DigitalLink link(ServerPlayer player, Hangar home) {
        ServerLevel at = home.placed() && port(player, home) != null ? player.level().getServer().getLevel(home.dimension()) : null;
        return at == null ? ItemSource.linkOf(player) : PortStorage.of(at, home.pos()).link(player);
    }

    /** The chests that belong to the port: its own for a placed one, and only for its owner, else the player's. */
    @Nullable
    private static ItemAccess chest(ServerPlayer player, Hangar home) {
        if (home.placed()) {
            return port(player, home) == null ? null : JobSupply.portStock(player.level().getServer().getLevel(home.dimension()), home.pos());
        }
        GlobalPos at = ItemSource.chestOf(player);
        return NetStock.forBuild(player.level().getServer(), StorageNets.netOfPlayer(player.level().getServer(), player.getUUID()), ItemSource.access(player, at), at);
    }

    /**
     * Puts one like {@code wanted} in that slot of the wright, from the inventory, else a chest, else the network. What was in
     * the slot goes to the inventory, or with no room there to where the new one came from. Nothing changes, and the player is
     * told why, when none is left, the wright is out or the old one finds no room.
     */
    public static boolean put(ServerPlayer player, Hangar home, UUID wright, ModuleSlot slot, ItemStack wanted) {
        if (!slot.accepts(wanted)) {
            return false;
        }
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (ItemStack.isSameItemSameComponents(inventory.getItem(i), wanted)) {
                return WrightActions.putModule(player, home, wright, slot, i);
            }
        }
        return WrightActions.fetchModule(player, home, wright, slot, wanted, source(player, home));
    }

    static Source source(ServerPlayer player, Hangar home) {
        return new Source(player, chest(player, home), link(player, home));
    }

    /** Where a module or a wright comes from when it is not in the inventory. */
    static final class Source {
        private final ServerPlayer player;
        @Nullable
        private final ItemAccess chest;
        @Nullable
        private final DigitalLink link;
        @Nullable
        private final ServerLevel level;
        /** The chest slot the last one was taken from, or -1 when it was the network. */
        private int from = -1;

        private Source(ServerPlayer player, @Nullable ItemAccess chest, DigitalLink link) {
            this.player = player;
            this.chest = chest;
            this.link = link;
            this.level = network(player, link);
        }

        /** Takes one out, or gives an empty stack when there is none. */
        ItemStack take(ItemStack wanted) {
            for (int i = 0; chest != null && i < chest.slots(); i++) {
                if (ItemStack.isSameItemSameComponents(chest.stack(i), wanted)) {
                    ItemStack got = chest.extract(i, 1);
                    if (!got.isEmpty()) {
                        chest.changed();
                        from = i;
                        return got;
                    }
                }
            }
            from = -1;
            if (level == null || !DigitalNetworks.online(level, link) || DigitalNetworks.extractExact(player, level, link, wanted, 1) != 1) {
                return ItemStack.EMPTY;
            }
            moved(player, wanted, -1);
            return wanted.copyWithCount(1);
        }

        /** Stores one there: in the very chest the last one was taken from. False when there is no room. */
        boolean store(ItemStack one) {
            if (chest != null) {
                boolean in = (from >= 0 ? chest.insertBeside(from, one.copy()) : chest.insert(one.copy())).isEmpty();
                chest.changed();
                if (in) {
                    return true;
                }
            }
            return send(one);
        }

        private boolean send(ItemStack one) {
            if (level == null || DigitalNetworks.insert(player, level, link, one) != 1) {
                return false;
            }
            moved(player, one, 1);
            return true;
        }

        /** Puts back what {@link #take} gave. */
        void undo(ItemStack one) {
            ItemStack left = one;
            if (from >= 0) {
                left = chest.restore(from, one);
                chest.changed();
            } else if (send(one)) {
                left = ItemStack.EMPTY;
            }
            if (!left.isEmpty()) {
                player.getInventory().placeItemBackInInventory(left);
            }
        }
    }
}
