package com.wrights.drone;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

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
import com.wrights.item.WrightModuleItem;
import com.wrights.job.JobSupply;
import com.wrights.logistics.ItemAccess;
import com.wrights.logistics.NetStock;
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

    /** One kind, and how many of it lie where. @param one what it is, a stack of one */
    public record Found(ModuleSlot slot, ItemStack one, int bag, int chest, int net) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Found> STREAM_CODEC = StreamCodec.composite(
                NeoForgeStreamCodecs.enumCodec(ModuleSlot.class), Found::slot, ItemStack.STREAM_CODEC, Found::one,
                ByteBufCodecs.VAR_INT, Found::bag, ByteBufCodecs.VAR_INT, Found::chest, ByteBufCodecs.VAR_INT, Found::net, Found::new);

        public long total() {
            return ModuleStore.total(bag, chest, net);
        }

    }

    /**
     * How many there are for certain. A network can see into the chest, and then the same ones lie in both, so only the
     * larger of the two counts.
     */
    public static long total(int bag, int chest, int net) {
        return (long) bag + Math.max(chest, net);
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

    /** All of them by slot, the best first. */
    public static List<Found> find(ServerPlayer player, Hangar home) {
        Tally tally = new Tally();
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            tally.add(player, inventory.getItem(i), inventory.getItem(i).getCount(), 0);
        }
        ItemAccess chest = chest(player, home);
        for (int i = 0; chest != null && i < chest.slots(); i++) {
            tally.add(player, chest.stack(i), chest.stack(i).getCount(), 1);
        }
        DigitalLink link = ItemSource.linkOf(player);
        DigitalNetworks.variants(network(player, link), link, ModuleStore::fits, (stack, count) -> tally.add(player, stack, count, 2));
        Comparator<Found> best = Comparator.comparing(Found::slot);
        return tally.found.stream().sorted(best.thenComparing(each -> -level(each.one()))).limit(MAX).toList();
    }

    /** A quick look, for the many kinds of item in a network. */
    @SuppressWarnings("deprecation")
    private static boolean fits(Item item) {
        return item instanceof WrightModuleItem || item.builtInRegistryHolder().is(ItemTags.PICKAXES);
    }

    private static int level(ItemStack stack) {
        return stack.getItem() instanceof WrightModuleItem module ? module.kind().level() : stack.getMaxDamage();
    }

    @Nullable
    private static ServerLevel network(ServerPlayer player, @Nullable DigitalLink link) {
        return link == null || !link.bound() ? null : DigitalNetworks.levelOf(player, link.pos());
    }

    /** The chests that belong to the port: its own for a placed one, and only for its owner, else the player's. */
    @Nullable
    private static ItemAccess chest(ServerPlayer player, Hangar home) {
        if (home.placed()) {
            ServerLevel level = player.server.getLevel(home.dimension());
            return level != null && level.isLoaded(home.pos()) && level.getBlockEntity(home.pos()) instanceof WrightportBlockEntity port && player.getUUID().equals(port.owner())
                    ? JobSupply.portStock(level, home.pos()) : null;
        }
        GlobalPos at = ItemSource.chestOf(player);
        return NetStock.forBuild(player.server, StorageNets.netOfPlayer(player.server, player.getUUID()), ItemSource.access(player, at), at);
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
        return WrightActions.fetchModule(player, home, wright, slot, wanted, new Source(player, chest(player, home)));
    }

    /** Where a module comes from when it is not in the inventory. */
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

        private Source(ServerPlayer player, @Nullable ItemAccess chest) {
            this.player = player;
            this.chest = chest;
            this.link = ItemSource.linkOf(player);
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
            return level != null && DigitalNetworks.online(level, link) && DigitalNetworks.extractExact(player, level, link, wanted, 1) == 1 ? wanted.copyWithCount(1) : ItemStack.EMPTY;
        }

        /** Stores one there. False when there is no room. */
        boolean store(ItemStack one) {
            if (chest != null) {
                boolean in = chest.insert(one.copy()).isEmpty();
                chest.changed();
                if (in) {
                    return true;
                }
            }
            return level != null && DigitalNetworks.insert(player, level, link, one) == 1;
        }

        /** Puts back what {@link #take} gave. */
        void undo(ItemStack one) {
            ItemStack left = one;
            if (from >= 0) {
                left = chest.restore(from, one);
                chest.changed();
            } else if (level != null && DigitalNetworks.insert(player, level, link, one) == 1) {
                left = ItemStack.EMPTY;
            }
            if (!left.isEmpty()) {
                player.getInventory().placeItemBackInInventory(left);
            }
        }
    }
}
