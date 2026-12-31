package com.wrights.drone;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsConfig;
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.item.WrightItem;
import com.wrights.util.Messages;

/**
 * The wrights a player can put into a port: in the inventory, in the port's chests and in the bound digital network. It counts
 * them, and puts one of them in from where it lies.
 */
public final class WrightStore {
    /** Kinds that are told of at most. A player with more sees those of the highest tiers. */
    public static final int MAX = 128;

    private WrightStore() {
    }

    /**
     * Wrights that are the same in everything, and how many of them lie where.
     *
     * @param one what they are, a stack of one
     * @param net how many the network has besides those in the chests
     */
    public record Found(ItemStack one, int bag, int chest, int net) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Found> STREAM_CODEC = StreamCodec.composite(
                ItemStack.STREAM_CODEC, Found::one, ByteBufCodecs.VAR_INT, Found::bag, ByteBufCodecs.VAR_INT, Found::chest, ByteBufCodecs.VAR_INT, Found::net, Found::new);
    }

    /** All of them, those of the highest tier first. */
    public static List<Found> find(ServerPlayer player, Hangar home) {
        List<Found> found = new ArrayList<>();
        ModuleStore.walk(player, home, stack -> stack.getItem() instanceof WrightItem, (stack, count, where) -> {
            int at = 0;
            while (at < found.size() && !ItemStack.isSameItemSameComponents(found.get(at).one(), stack)) {
                at++;
            }
            if (at == found.size()) {
                found.add(new Found(stack.copyWithCount(1), 0, 0, 0));
            }
            int more = (int) Math.min(count, Integer.MAX_VALUE / 4);
            Found old = found.get(at);
            found.set(at, new Found(old.one(), old.bag() + (where == ModuleStore.BAG ? more : 0), old.chest() + (where == ModuleStore.CHEST ? more : 0), old.net() + (where == ModuleStore.NET ? more : 0)));
        });
        Comparator<Found> best = Comparator.comparingInt(each -> -WrightItem.parts(each.one()).chassis());
        return found.stream().sorted(best.thenComparingInt(each -> -WrightItem.parts(each.one()).topTier()).thenComparing(each -> WrightItem.nameOf(each.one()))).limit(MAX).toList();
    }

    /** How many more wrights the owner of that port may have. */
    public static int left(ServerPlayer player, Hangar home) {
        return WrightLedger.room(player.level().getServer(), WrightActions.owner(player, home));
    }

    /**
     * Puts one like {@code wanted} into the port, from the inventory, else a chest, else the network. It keeps all it carries.
     * Nothing changes, and the player is told why, when none is left or there is no room.
     */
    public static boolean put(ServerPlayer player, Hangar home, ItemStack wanted) {
        if (!(wanted.getItem() instanceof WrightItem)) {
            return false;
        }
        UUID owner = WrightActions.owner(player, home);
        return WrightActions.change(player, home, swarm -> {
            int room = HangarOps.addRoom(player, owner, swarm);
            if (room <= 0) {
                return swarm;
            }
            int left = WrightLedger.room(player.level().getServer(), owner);
            ItemStack wright = fromBag(player.getInventory(), wanted);
            boolean byHand = !wright.isEmpty();
            if (!byHand) {
                wright = ModuleStore.source(player, home).take(wanted);
            }
            if (wright.isEmpty()) {
                Messages.actionBar(player, 0xFFFF5555, "message.wrights.wright_not_there");
                return swarm;
            }
            HangarDock.show(player, home.of(owner), List.of(WrightItem.parts(wright)), byHand);
            if (left <= 1) {
                Messages.actionBar(player, "message.wrights.wright_cap_added", 1, WrightsConfig.maxWrightsOwned());
            } else {
                Messages.actionBar(player, "message.wrights.wrights_added", 1);
            }
            return swarm.addWright(wright, null);
        });
    }

    private static ItemStack fromBag(Inventory inventory, ItemStack wanted) {
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (ItemStack.isSameItemSameComponents(inventory.getItem(i), wanted)) {
                ItemStack one = inventory.getItem(i).split(1);
                inventory.setChanged();
                return one;
            }
        }
        return ItemStack.EMPTY;
    }
}
