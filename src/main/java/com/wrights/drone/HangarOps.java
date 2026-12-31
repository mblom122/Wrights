package com.wrights.drone;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.item.ModItems;
import com.wrights.item.PersonalWrightportItem;
import com.wrights.item.WrightItem;
import com.wrights.logistics.SafeGive;
import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.Players;
import com.wrights.storage.DigitalNetworks;
import com.wrights.storage.ItemSource;
import com.wrights.util.Messages;

public final class HangarOps {
    public static final int REMOVE = 1;
    public static final int ASSIGN = 3;
    public static final int UP = 4;
    public static final int DOWN = 5;
    public static final int INSERT = 6;
    public static final int EXTRACT = 7;
    public static final int TAKE = 9;

    public static final int ADD_COUNT = 1;
    public static final int TAKE_MARKED = 4;
    /** Puts in wrights from the inventory, the bound chest and digital storage, and orders none. */
    public static final int ADD_STOCK = 6;
    /** Orders new Scouts in the player's Advanced Assembler, without looking for ready ones. */
    public static final int ADD_CRAFT = 7;
    /** Sends the wright to the player's Advanced Assembler ({@link AssemblyTransfers}). */
    public static final int SEND = 60;
    /**
     * What changed parts or built a chassis in the hangar before the assemblers did it, as edits and as batches. They are only
     * refused, and never mean anything else.
     */
    private static final Set<Integer> OLD_EDITS = Set.of(0, 20, 21, 22, 23, 30, 31, 32, 33);
    private static final Set<Integer> OLD_BATCHES = Set.of(3, 40, 41, 42, 43);
    /** Hangar tip strip: took out a wright. */
    private static final int TIP_TAKE = 0xFFC47A3A;
    /** Hangar tip strip: warnings (no space, away, …). */
    private static final int TIP_WARN = 0xFFFF5555;

    public static final int ONE = 0;
    public static final int SIXTEEN = 1;
    public static final int STACK = 2;
    public static final int ALL = 3;

    private HangarOps() {
    }

    public static void editPort(ServerPlayer player, int kind, int index, int action, int unit) {
        ItemStack stack = WrightportPlaces.stack(player, kind, index);
        if (!(stack.getItem() instanceof PersonalWrightportItem)) {
            Messages.actionBar(player, "message.wrights.manage_missing");
            return;
        }
        if (action == SEND) {
            AssemblyTransfers.sendBay(player, CraftDeliveries.Hangar.personal(player.getUUID(), kind, index), unit);
            return;
        }
        Swarm swarm = Swarm.from(stack);
        CraftDeliveries.push(CraftDeliveries.Hangar.personal(player.getUUID(), kind, index));
        try {
            storePort(player, kind, index, swarm, edit(player, swarm, action, unit));
        } finally {
            CraftDeliveries.pop();
        }
    }

    public static void batchPort(ServerPlayer player, int kind, int index, int action, int value, int[] units) {
        ItemStack stack = WrightportPlaces.stack(player, kind, index);
        if (!(stack.getItem() instanceof PersonalWrightportItem)) {
            Messages.actionBar(player, "message.wrights.manage_missing");
            return;
        }
        Swarm swarm = Swarm.from(stack);
        int[] home = isAdd(action) ? units : homeUnits(player, swarm, units);
        if (!isAdd(action) && units != null && units.length > 0 && home.length == 0) {
            Messages.actionBar(player, TIP_WARN, "message.wrights.wright_away");
            ManageLock.hold(player, kind, index);
            return;
        }
        CraftDeliveries.push(CraftDeliveries.Hangar.personal(player.getUUID(), kind, index));
        try {
            storePort(player, kind, index, swarm, applyBatch(player, swarm, action, value, home));
        } finally {
            CraftDeliveries.pop();
        }
    }

    static Swarm applyBatch(ServerPlayer player, Swarm swarm, int action, int value, int[] units) {
        return applyBatchOwned(player, player.getUUID(), swarm, action, value, units);
    }

    static Swarm applyBatchOwned(ServerPlayer player, UUID owner, Swarm swarm, int action, int value, int[] units) {
        return switch (action) {
            case ADD_COUNT -> insert(player, owner, swarm, value, true, true);
            case ADD_STOCK -> insert(player, owner, swarm, value, true, false);
            case ADD_CRAFT -> insert(player, owner, swarm, value, false, true);
            case TAKE_MARKED -> takeMarked(player, swarm, units);
            default -> refuseOld(player, swarm, OLD_BATCHES.contains(action));
        };
    }

    /** Tells one who asks in the old way where it is done now. Nothing is changed. */
    private static Swarm refuseOld(ServerPlayer player, Swarm swarm, boolean old) {
        if (old) {
            Messages.actionBar(player, TIP_WARN, "message.wrights.parts_in_assembler");
        }
        return swarm;
    }

    private static void storePort(ServerPlayer player, int kind, int index, Swarm swarm, Swarm next) {
        if (next != swarm) {
            WrightportPlaces.write(player, kind, index, next);
        }
        ManageLock.hold(player, kind, index);
    }

    /** Shift-click one wright item into a personal wrightport hangar bay. */
    public static boolean quickDepositPort(ServerPlayer player, int kind, int index, ItemStack stack) {
        if (!(stack.getItem() instanceof WrightItem) || stack.isEmpty()) {
            return false;
        }
        ItemStack port = WrightportPlaces.stack(player, kind, index);
        if (!(port.getItem() instanceof PersonalWrightportItem)) {
            return false;
        }
        Swarm swarm = Swarm.from(port);
        if (swarm.room() <= 0) {
            Messages.actionBar(player, "message.wrights.drone_full", swarm.slots());
            return false;
        }
        int capRoom = WrightLedger.room(Players.level(player).getServer(), player.getUUID());
        if (capRoom <= 0) {
            Messages.actionBar(player, "message.wrights.wright_cap", WrightsConfig.maxWrightsOwned());
            return false;
        }
        Loadout parts = WrightItem.parts(stack);
        Swarm next = swarm.addWright(stack, null);
        stack.shrink(1);
        HangarDock.show(player, CraftDeliveries.Hangar.personal(player.getUUID(), kind, index), java.util.List.of(parts), true);
        WrightportPlaces.write(player, kind, index, next);
        if (capRoom <= 1) {
            Messages.actionBar(player, "message.wrights.wright_cap_added", 1, WrightsConfig.maxWrightsOwned());
        } else {
            Messages.actionBar(player, "message.wrights.wrights_added", 1);
        }
        ManageLock.hold(player, kind, index);
        if (player.containerMenu instanceof com.wrights.menu.PersonalHangarMenu open
                && open.kind() == kind && open.index() == index) {
            open.broadcastChanges();
        }
        return true;
    }

    private static boolean targetsUnit(int action) {
        return action == REMOVE || action == UP || action == DOWN || action == TAKE;
    }

    private static boolean awayUnit(ServerPlayer player, Swarm swarm, int unit) {
        return unit >= 0 && unit < swarm.units().size() && ManageLock.away(player, swarm.units().get(unit).id());
    }

    static int[] homeUnits(ServerPlayer player, Swarm swarm, int[] units) {
        if (units == null || units.length == 0) {
            return new int[0];
        }
        int[] kept = new int[units.length];
        int count = 0;
        for (int unit : units) {
            if (unit < 0 || unit >= swarm.units().size()) {
                continue;
            }
            if (ManageLock.away(player, swarm.units().get(unit).id())) {
                continue;
            }
            kept[count++] = unit;
        }
        if (count == kept.length) {
            return kept;
        }
        int[] trimmed = new int[count];
        System.arraycopy(kept, 0, trimmed, 0, count);
        return trimmed;
    }

    public static Swarm edit(ServerPlayer player, Swarm swarm, int action, int index) {
        return editOwned(player, player.getUUID(), swarm, action, index);
    }

    public static Swarm editOwned(ServerPlayer player, UUID owner, Swarm swarm, int action, int index) {
        if (targetsUnit(action) && awayUnit(player, swarm, index)) {
            Messages.actionBar(player, TIP_WARN, "message.wrights.wright_away");
            return swarm;
        }
        return switch (action) {
            case REMOVE -> swarm.removeUnit(index);
            case ASSIGN -> swarm.withAssign(index);
            case UP -> swarm.move(index, -1);
            case DOWN -> swarm.move(index, 1);
            case INSERT -> insert(player, owner, swarm, wanted(index, Math.max(1, swarm.room())), true, true);
            case EXTRACT -> extract(player, swarm, index);
            case TAKE -> take(player, swarm, index);
            default -> refuseOld(player, swarm, OLD_EDITS.contains(action));
        };
    }

    private static int wanted(int mode, int available) {
        int ask = switch (mode) {
            case SIXTEEN -> 16;
            case STACK -> 64;
            case ALL -> available;
            default -> 1;
        };
        return Math.min(Math.max(0, available), Math.max(0, ask));
    }

    static boolean isAdd(int action) {
        return action == ADD_COUNT || action == ADD_STOCK || action == ADD_CRAFT;
    }

    /**
     * Puts up to {@code count} wrights in the port.
     *
     * @param ready takes those that are at hand
     * @param order has the Advanced Assembler build the rest, which come when they are done
     */
    private static Swarm insert(ServerPlayer player, UUID owner, Swarm swarm, int count, boolean ready, boolean order) {
        int want = Math.min(addRoom(player, owner, swarm), count);
        if (want <= 0) {
            return swarm;
        }
        int before = inHand(player);
        List<ItemStack> wrights = ready ? pullWrights(player, want) : new ArrayList<>();
        int byHand = before - inHand(player);
        while (player.getAbilities().instabuild && wrights.size() < want) {
            wrights.add(WrightItem.stack(Loadout.SCOUT, "", 1));
        }
        Swarm next = swarm;
        for (ItemStack wright : wrights) {
            next = next.addWright(wright, null);
        }
        if (!wrights.isEmpty()) {
            HangarDock.show(player, wrights.stream().map(WrightItem::parts).toList(), byHand);
            if (wrights.size() >= WrightLedger.room(Players.level(player).getServer(), owner)) {
                Messages.actionBar(player, "message.wrights.wright_cap_added", wrights.size(), WrightsConfig.maxWrightsOwned());
            } else {
                Messages.actionBar(player, "message.wrights.wrights_added", wrights.size());
            }
        }
        if (order && wrights.size() < want) {
            AssemblyTransfers.orderScouts(player, CraftDeliveries.active(), want - wrights.size(), next.room(),
                    WrightLedger.room(Players.level(player).getServer(), owner) - wrights.size());
        } else if (wrights.isEmpty()) {
            Messages.actionBar(player, "message.wrights.need_wright_item");
        }
        return next;
    }

    /** How many wrights that port can take now. Tells the player when it is none. */
    static int addRoom(ServerPlayer player, UUID owner, Swarm swarm) {
        int portRoom = swarm.room();
        if (portRoom <= 0) {
            Messages.actionBar(player, "message.wrights.drone_full", swarm.slots());
            return 0;
        }
        int capRoom = WrightLedger.room(Players.level(player).getServer(), owner);
        if (capRoom <= 0) {
            Messages.actionBar(player, "message.wrights.wright_cap", WrightsConfig.maxWrightsOwned());
            return 0;
        }
        return Math.min(portRoom, capRoom);
    }

    /** How many wrights the player has on their pointer and in their inventory. */
    private static int inHand(ServerPlayer player) {
        ItemStack carried = player.containerMenu == null ? ItemStack.EMPTY : player.containerMenu.getCarried();
        return player.getInventory().countItem(ModItems.WRIGHT.get()) + (carried.getItem() instanceof WrightItem ? carried.getCount() : 0);
    }

    /** Takes that many wrights, each as an item of its own: from the cursor, the inventory, the bound chest and then digital storage. */
    private static List<ItemStack> pullWrights(ServerPlayer player, int count) {
        List<ItemStack> out = new ArrayList<>();
        // Cursor first so clicking a bay with a picked-up wright deposits that stack.
        if (player.containerMenu != null) {
            ItemStack carried = player.containerMenu.getCarried();
            takeInto(out, carried, count);
            player.containerMenu.setCarried(carried);
        }
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            takeInto(out, inventory.getItem(slot), count);
        }
        var chest = ItemSource.access(player, ItemSource.chestOf(player));
        if (chest != null) {
            for (int slot = 0; slot < chest.slots() && out.size() < count; slot++) {
                // One at a time, so each wright keeps its own parts and name.
                while (out.size() < count && chest.stack(slot).getItem() instanceof WrightItem) {
                    ItemStack taken = chest.extract(slot, 1);
                    if (taken.isEmpty()) {
                        break;
                    }
                    out.add(taken);
                }
            }
            chest.changed();
        }
        int need = count - out.size();
        var link = ItemSource.linkOf(player);
        var level = need <= 0 ? null : DigitalNetworks.levelOf(player, link == null ? null : link.pos());
        if (level != null) {
            int before = out.size();
            for (ItemStack wright : DigitalNetworks.extractWrights(player, level, link, need)) {
                takeInto(out, wright, count);
            }
            if (out.size() > before) {
                PacketDistributor.sendToPlayer(player, new BlueprintPayloads.DigitalUse(List.of(
                        new BlueprintPayloads.DigitalUseLine(Item.getId(ModItems.WRIGHT.get()), out.size() - before, 0))));
            }
        }
        return out;
    }

    /** Moves wrights one by one from the stack until there are {@code count}. False when it held none that were needed. */
    private static boolean takeInto(List<ItemStack> out, ItemStack stack, int count) {
        boolean any = false;
        while (out.size() < count && stack.getItem() instanceof WrightItem) {
            out.add(stack.split(1));
            any = true;
        }
        return any;
    }

    /** Takes wrights from the last bay on. Those that are out stay. */
    private static Swarm extract(ServerPlayer player, Swarm swarm, int mode) {
        if (swarm.units().isEmpty()) {
            Messages.actionBar(player, "message.wrights.no_wrights");
            return swarm;
        }
        int[] home = homeUnits(player, swarm, java.util.stream.IntStream.range(0, swarm.units().size()).toArray());
        if (home.length == 0) {
            Messages.actionBar(player, TIP_WARN, "message.wrights.wright_away");
            return swarm;
        }
        int count = wanted(mode, home.length);
        Swarm next = swarm;
        int taken = 0;
        while (taken < count) {
            int index = home[home.length - 1 - taken];
            if (!giveUnit(player, next.units().get(index))) {
                break;
            }
            next = next.removeUnit(index);
            taken++;
        }
        boolean blocked = taken < count;
        if (blocked && taken == 0) {
            Messages.actionBar(player, "message.wrights.inv_no_space");
        } else if (taken > 0) {
            Messages.actionBar(player, TIP_TAKE, "message.wrights.wrights_removed", taken);
            if (blocked) {
                Messages.actionBar(player, TIP_WARN, "message.wrights.inv_no_space");
            }
        }
        return next;
    }

    private static Swarm take(ServerPlayer player, Swarm swarm, int index) {
        if (index < 0 || index >= swarm.units().size()) {
            Messages.actionBar(player, "message.wrights.no_wrights");
            return swarm;
        }
        if (!giveUnit(player, swarm.units().get(index))) {
            Messages.actionBar(player, "message.wrights.inv_no_space");
            return swarm;
        }
        Messages.actionBar(player, TIP_TAKE, "message.wrights.wrights_removed", 1);
        return swarm.removeUnit(index);
    }

    private static Swarm takeMarked(ServerPlayer player, Swarm swarm, int[] units) {
        int[] picked = unique(swarm, units);
        if (picked.length == 0) {
            Messages.actionBar(player, "message.wrights.no_wrights");
            return swarm;
        }
        List<ItemStack> stacks = new ArrayList<>(picked.length);
        for (int index : picked) {
            stacks.add(WrightItem.stack(swarm.units().get(index)));
        }
        if (!canFitAll(player, stacks)) {
            Messages.actionBar(player, "message.wrights.inv_no_space");
            return swarm;
        }
        int[] order = picked.clone();
        java.util.Arrays.sort(order);
        Swarm next = swarm;
        for (int i = order.length - 1; i >= 0; i--) {
            int index = order[i];
            if (!giveUnit(player, next.units().get(index))) {
                Messages.actionBar(player, "message.wrights.inv_no_space");
                return next;
            }
            next = next.removeUnit(index);
        }
        Messages.actionBar(player, TIP_TAKE, "message.wrights.wrights_removed", order.length);
        return next;
    }

    private static int[] unique(Swarm swarm, int[] units) {
        if (units == null || units.length == 0) {
            return new int[0];
        }
        boolean[] seen = new boolean[swarm.units().size()];
        int count = 0;
        for (int unit : units) {
            if (unit >= 0 && unit < seen.length && !seen[unit]) {
                seen[unit] = true;
                count++;
            }
        }
        int[] picked = new int[count];
        int cursor = 0;
        for (int i = 0; i < seen.length; i++) {
            if (seen[i]) {
                picked[cursor++] = i;
            }
        }
        return picked;
    }

    private static boolean giveStack(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) {
            return true;
        }
        return canFit(player, stack) && SafeGive.give(player, stack.copy()).isEmpty();
    }

    /** True when every stack fits in the player inventory (main + hotbar). Asked in Creative too, where the game would let the rest vanish. */
    private static boolean canFitAll(ServerPlayer player, List<ItemStack> stacks) {
        if (stacks == null || stacks.isEmpty()) {
            return true;
        }
        NonNullList<ItemStack> sim = copyPlayerItems(player);
        for (ItemStack stack : stacks) {
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            ItemStack left = stack.copy();
            mergeInto(sim, left);
            if (!left.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static boolean canFit(ServerPlayer player, ItemStack stack) {
        return canFitAll(player, List.of(stack));
    }

    private static NonNullList<ItemStack> copyPlayerItems(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        NonNullList<ItemStack> copy = NonNullList.withSize(Players.items(inventory).size(), ItemStack.EMPTY);
        for (int i = 0; i < Players.items(inventory).size(); i++) {
            ItemStack stack = Players.items(inventory).get(i);
            copy.set(i, stack.isEmpty() ? ItemStack.EMPTY : stack.copy());
        }
        return copy;
    }

    private static void mergeInto(NonNullList<ItemStack> items, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        for (int i = 0; i < items.size() && !stack.isEmpty(); i++) {
            ItemStack have = items.get(i);
            if (have.isEmpty() || !ItemStack.isSameItemSameComponents(have, stack)) {
                continue;
            }
            int room = have.getMaxStackSize() - have.getCount();
            if (room <= 0) {
                continue;
            }
            int move = Math.min(room, stack.getCount());
            have.grow(move);
            stack.shrink(move);
        }
        for (int i = 0; i < items.size() && !stack.isEmpty(); i++) {
            if (!items.get(i).isEmpty()) {
                continue;
            }
            int put = Math.min(stack.getMaxStackSize(), stack.getCount());
            items.set(i, stack.split(put));
        }
    }

    static Swarm rename(ServerPlayer player, Swarm swarm, int index, String name) {
        if (index < 0 || index >= swarm.units().size()) {
            return swarm;
        }
        if (ManageLock.away(player, swarm.units().get(index).id())) {
            Messages.actionBar(player, TIP_WARN, "message.wrights.wright_away");
            return swarm;
        }
        return swarm.withName(index, name);
    }

    public static void renamePort(ServerPlayer player, int kind, int index, int unit, String name) {
        ItemStack stack = WrightportPlaces.stack(player, kind, index);
        if (!(stack.getItem() instanceof PersonalWrightportItem)) {
            Messages.actionBar(player, "message.wrights.manage_missing");
            return;
        }
        Swarm swarm = Swarm.from(stack);
        storePort(player, kind, index, swarm, rename(player, swarm, unit, name));
    }

    /** Any other change to the wrights in that port. */
    static void changePort(ServerPlayer player, int kind, int index, java.util.function.UnaryOperator<Swarm> change) {
        ItemStack stack = WrightportPlaces.stack(player, kind, index);
        if (!(stack.getItem() instanceof PersonalWrightportItem)) {
            Messages.actionBar(player, "message.wrights.manage_missing");
            return;
        }
        Swarm swarm = Swarm.from(stack);
        storePort(player, kind, index, swarm, change.apply(swarm));
    }

    private static boolean giveUnit(ServerPlayer player, Swarm.Unit unit) {
        return giveStack(player, WrightItem.stack(unit));
    }

}
