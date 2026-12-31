package com.wrights.blueprint;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.wrights.item.ControllerItem;
import com.wrights.logistics.ItemAccess;
import com.wrights.platform.Players;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;
import com.wrights.storage.ItemSource;

/**
 * Shared ordered material sources for Shape, blueprint place, Mirror, and Options.
 * Hands come last in the default order so held tools stay put.
 * Main hand is only the selected slot; hotbar is the other eight hotbar slots.
 */
public final class ShapeSupply {
    public static final int MAIN_HAND = 0;
    public static final int OFFHAND = 1;
    public static final int ACTION_BAR = 2;
    public static final int INVENTORY = 3;
    public static final int BOUND_CHEST = 4;
    public static final int DIGITAL = 5;
    public static final int COUNT = 6;

    /** Hotbar → inventory → chest → digital → main → offhand. Hands last so held tools stay put. */
    public static final String DEFAULT_ORDER = "2,3,4,5,0,1";
    /** Previous default; still recognized so installs migrate to {@link #DEFAULT_ORDER}. */
    public static final String LEGACY_DEFAULT_ORDER = "0,1,2,3,4,5";
    /** Bound chest first, then the same player order with hands last. */
    public static final String CHEST_FIRST_ORDER = "4,2,3,5,0,1";

    private ShapeSupply() {
    }

    public static int clamp(int id) {
        return Math.max(0, Math.min(COUNT - 1, id));
    }

    public static List<Integer> parse(String raw) {
        LinkedHashSet<Integer> seen = new LinkedHashSet<>();
        if (raw != null) {
            for (String part : raw.split("[,;\\s]+")) {
                if (part.isBlank()) {
                    continue;
                }
                try {
                    int id = Integer.parseInt(part.trim());
                    if (id >= 0 && id < COUNT) {
                        seen.add(id);
                    }
                } catch (NumberFormatException ignored) {
                    // A damaged id is skipped so the rest of the list still loads.
                }
            }
        }
        if (seen.isEmpty()) {
            return new ArrayList<>(List.of(ACTION_BAR, INVENTORY, BOUND_CHEST, DIGITAL, MAIN_HAND, OFFHAND));
        }
        return new ArrayList<>(seen);
    }

    public static String encode(List<Integer> order) {
        if (order == null || order.isEmpty()) {
            return DEFAULT_ORDER;
        }
        StringBuilder out = new StringBuilder();
        Set<Integer> seen = new LinkedHashSet<>();
        for (int id : order) {
            int next = clamp(id);
            if (!seen.add(next)) {
                continue;
            }
            if (out.length() > 0) {
                out.append(',');
            }
            out.append(next);
        }
        return out.length() == 0 ? DEFAULT_ORDER : out.toString();
    }

    public static List<Integer> missing(List<Integer> order) {
        boolean[] used = new boolean[COUNT];
        for (int id : order) {
            used[clamp(id)] = true;
        }
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < COUNT; i++) {
            if (!used[i]) {
                out.add(i);
            }
        }
        return out;
    }

    public static String labelKey(int id) {
        return switch (clamp(id)) {
            case OFFHAND -> "menu.wrights.shape_src_offhand";
            case ACTION_BAR -> "menu.wrights.shape_src_actionbar";
            case INVENTORY -> "menu.wrights.shape_src_inventory";
            case BOUND_CHEST -> "menu.wrights.shape_src_chest";
            case DIGITAL -> "menu.wrights.shape_src_digital";
            default -> "menu.wrights.shape_src_main";
        };
    }

    /** Compact names for the shape menu summary line. */
    public static String shortLabelKey(int id) {
        return switch (clamp(id)) {
            case OFFHAND -> "menu.wrights.shape_src_offhand_short";
            case ACTION_BAR -> "menu.wrights.shape_src_actionbar_short";
            case INVENTORY -> "menu.wrights.shape_src_inventory_short";
            case BOUND_CHEST -> "menu.wrights.shape_src_chest_short";
            case DIGITAL -> "menu.wrights.shape_src_digital_short";
            default -> "menu.wrights.shape_src_main_short";
        };
    }

    /** True when any player-hand / inventory source appears before the bound chest in {@code order}. */
    public static boolean playerSourcesFirst(List<Integer> order) {
        for (int source : order == null ? List.<Integer>of() : order) {
            int id = clamp(source);
            if (id == BOUND_CHEST) {
                return false;
            }
            if (id == MAIN_HAND || id == OFFHAND || id == ACTION_BAR || id == INVENTORY) {
                return true;
            }
        }
        return true;
    }

    public static long available(ServerPlayer player, Item item, List<Integer> order, ItemAccess chest) {
        if (player == null || item == null) {
            return 0L;
        }
        if (com.wrights.item.FreeWork.of(player)) {
            return Long.MAX_VALUE / 4L;
        }
        long total = 0L;
        for (int source : sources(order)) {
            total += sourceCount(player, item, source, chest);
        }
        return total;
    }

    /**
     * Only the player slots that {@code order} lists: main hand, offhand, hotbar, backpack. Armor never pays,
     * and neither does a slot left out of the list, which is what {@link #withdraw} takes from.
     */
    public static long playerAvailable(ServerPlayer player, Item item, List<Integer> order) {
        if (player == null || item == null) {
            return 0L;
        }
        long total = 0L;
        for (int source : sources(order)) {
            int id = clamp(source);
            if (id == MAIN_HAND || id == OFFHAND || id == ACTION_BAR || id == INVENTORY) {
                total += sourceCount(player, item, id, null);
            }
        }
        return total;
    }

    /** True when {@code order} takes from {@code source} at all. */
    public static boolean lists(List<Integer> order, int source) {
        for (int id : sources(order)) {
            if (clamp(id) == source) {
                return true;
            }
        }
        return false;
    }

    private static List<Integer> sources(List<Integer> order) {
        return order == null || order.isEmpty() ? parse(DEFAULT_ORDER) : order;
    }

    private static long sourceCount(ServerPlayer player, Item item, int source, ItemAccess chest) {
        Inventory inv = player.getInventory();
        long total = 0L;
        switch (clamp(source)) {
            case MAIN_HAND -> total += countSlot(inv, Players.slot(inv), item);
            case OFFHAND -> total += countSlot(inv, Inventory.SLOT_OFFHAND, item);
            case ACTION_BAR -> {
                for (int slot = 0; slot < 9; slot++) {
                    if (slot == Players.slot(inv)) {
                        continue; // Selected is Main hand only.
                    }
                    total += countSlot(inv, slot, item);
                }
            }
            case INVENTORY -> {
                for (int slot = 9; slot < Players.items(inv).size(); slot++) {
                    total += countSlot(inv, slot, item);
                }
            }
            case BOUND_CHEST -> {
                if (chest != null) {
                    total += chest.count(item);
                } else {
                    total += ItemSource.chestCount(player, item);
                }
            }
            case DIGITAL -> total += ItemSource.digitalCount(player, item);
            default -> {
            }
        }
        return total;
    }

    /**
     * Take a real item and return an action that puts it back if placement fails.
     * Null means no source supplied it. A tower must never fall back to the personal chest.
     */
    public static Runnable withdraw(ServerPlayer player, Item item, List<Integer> order, ItemAccess chest, boolean personal) {
        Inventory inv = player.getInventory();
        ItemAccess slots = ItemAccess.of(inv);
        for (int source : sources(order)) {
            Runnable refund = switch (source) {
                case MAIN_HAND -> takeSlot(player, slots, Players.slot(inv), item);
                case OFFHAND -> takeSlot(player, slots, Inventory.SLOT_OFFHAND, item);
                case ACTION_BAR -> takeRange(player, slots, 0, 9, Players.slot(inv), item);
                case INVENTORY -> takeRange(player, slots, 9, Players.items(inv).size(), -1, item);
                case BOUND_CHEST -> {
                    ItemAccess bound = chest == null && personal
                            ? ItemSource.access(player, ItemSource.chestOf(player)) : chest;
                    yield bound == null ? null : takeRange(player, bound, 0, bound.slots(), -1, item);
                }
                case DIGITAL -> takeDigital(player, item);
                default -> null;
            };
            if (refund != null) {
                return refund;
            }
        }
        return null;
    }

    private static Runnable takeDigital(ServerPlayer player, Item item) {
        DigitalLink link = ItemSource.linkOf(player);
        if (link == null || !link.bound()) {
            return null;
        }
        ServerLevel level = DigitalNetworks.levelOf(player, link.pos());
        if (level == null) {
            return null;
        }
        List<ItemStack> extracted = DigitalNetworks.extractStacks(player, level, link, item, 1);
        if (extracted.isEmpty()) {
            return null;
        }
        ItemStack stack = extracted.getFirst();
        return () -> {
            if (DigitalNetworks.insert(player, level, link, stack) == 0L) {
                player.getInventory().placeItemBackInInventory(stack);
            }
        };
    }

    private static Runnable takeRange(ServerPlayer player, ItemAccess source, int start, int end, int skip, Item item) {
        for (int slot = start; slot < end; slot++) {
            if (slot != skip) {
                Runnable refund = takeSlot(player, source, slot, item);
                if (refund != null) {
                    return refund;
                }
            }
        }
        return null;
    }

    private static Runnable takeSlot(ServerPlayer player, ItemAccess source, int slot, Item item) {
        if (slot < 0 || slot >= source.slots() || !source.stack(slot).is(item)
                || item instanceof ControllerItem) {
            return null;
        }
        ItemStack removed = source.extract(slot, 1);
        if (removed.isEmpty()) {
            return null;
        }
        source.changed();
        return () -> {
            // Back into the slot it came from. A slot refilled with something else sends it to the player.
            ItemStack left = source.gone() ? removed : source.restore(slot, removed);
            if (!left.isEmpty()) {
                player.getInventory().placeItemBackInInventory(left);
            }
        };
    }


    private static long countSlot(Inventory inv, int slot, Item item) {
        if (slot < 0 || slot >= inv.getContainerSize() || item == null) {
            return 0L;
        }
        ItemStack stack = inv.getItem(slot);
        if (!stack.is(item) || stack.getItem() instanceof ControllerItem) {
            return 0L;
        }
        return stack.getCount();
    }
}
