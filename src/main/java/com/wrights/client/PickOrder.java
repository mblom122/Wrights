package com.wrights.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.ToLongFunction;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import com.wrights.logistics.StorageBoard;
import com.wrights.network.OwnedPayloads;

/**
 * The one order of every list an item is picked from: what the player has the most of first, and then by name. What
 * they have is what they carry, what lies in their chests and what their digital storage holds. With a word typed, the
 * item with just that name stays first. A list asks when it opens, so what is stored is not known right away: until
 * then what is carried decides.
 */
public final class PickOrder {
    private static Map<ResourceLocation, Long> stored = Map.of();
    private static int news;

    private PickOrder() {
    }

    /** A list opens: what was known before is old, and the server is asked again. */
    static void ask(Consumer<CustomPacketPayload> send) {
        stored = Map.of();
        news++;
        send.accept(new OwnedPayloads.Ask());
    }

    /** The server's answer. */
    public static void hear(OwnedPayloads.Stored answer) {
        Map<ResourceLocation, Long> next = new HashMap<>();
        for (StorageBoard.Total total : answer.totals()) {
            next.merge(total.item(), total.count(), Long::sum);
        }
        stored = next;
        news++;
    }

    /** Goes up when more or less is known of what is stored: a list that is put together is then put together again. */
    static int news() {
        return news;
    }

    /** How many of each item the player has, as far as that is known. */
    static Map<ResourceLocation, Long> owned() {
        Minecraft game = Minecraft.getInstance();
        List<ItemStack> carried = new ArrayList<>();
        if (game != null && game.player != null) {
            for (int i = 0; i < game.player.getInventory().getContainerSize(); i++) {
                carried.add(game.player.getInventory().getItem(i));
            }
        }
        return owned(carried);
    }

    static Map<ResourceLocation, Long> owned(List<ItemStack> carried) {
        Map<ResourceLocation, Long> owned = new HashMap<>(stored);
        for (ItemStack stack : carried) {
            if (!stack.isEmpty()) {
                owned.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()), (long) stack.getCount(), Long::sum);
            }
        }
        return owned;
    }

    /** The order itself. Those with the same name and count stay as they came. */
    static <T> List<T> sorted(Collection<T> items, String typed, Function<T, String> name, ToLongFunction<T> owned) {
        record Key<T>(T item, boolean exact, long owned, String name) {
        }
        String wanted = typed.strip().toLowerCase(Locale.ROOT);
        List<Key<T>> keys = new ArrayList<>(items.size());
        for (T item : items) {
            String called = name.apply(item).toLowerCase(Locale.ROOT);
            keys.add(new Key<>(item, !wanted.isEmpty() && called.equals(wanted), owned.applyAsLong(item), called));
        }
        keys.sort(Comparator.<Key<T>, Boolean>comparing(key -> !key.exact()).thenComparing(key -> key.owned(), Comparator.reverseOrder()).thenComparing(key -> key.name()));
        return keys.stream().map(Key::item).toList();
    }

    /**
     * A list that stays put while the player looks at it, so that nothing jumps away from under the mouse. It is put in
     * order again when something else is typed or the server has answered; what is new meanwhile comes at its end.
     */
    static final class Still {
        private final Set<ResourceLocation> order = new LinkedHashSet<>();
        private final Map<ResourceLocation, Long> amounts = new LinkedHashMap<>();
        private String typed = "";
        private int heard = -1;

        /** The list was opened anew. */
        void reset() {
            heard = -1;
        }

        List<ResourceLocation> of(Collection<ResourceLocation> now, String search, Function<ResourceLocation, String> name) {
            if (heard != news || !typed.equals(search)) {
                heard = news;
                typed = search;
                order.clear();
                amounts.clear();
            }
            List<ResourceLocation> fresh = now.stream().filter(item -> !order.contains(item)).distinct().toList();
            if (!fresh.isEmpty()) {
                Map<ResourceLocation, Long> owned = owned();
                fresh.forEach(item -> amounts.put(item, owned.getOrDefault(item, 0L)));
                order.addAll(sorted(fresh, search, name, amounts::get));
            }
            Set<ResourceLocation> here = Set.copyOf(now);
            return order.stream().filter(here::contains).toList();
        }

        /** How many the player had when the item got its place. */
        long amount(ResourceLocation item) {
            return amounts.getOrDefault(item, 0L);
        }
    }
}
