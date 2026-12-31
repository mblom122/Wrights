package com.wrights.tidy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

import com.wrights.item.ControllerItem;
import com.wrights.item.PersonalWrightportItem;
import com.wrights.item.WrightItem;
import com.wrights.platform.Nbt;
import com.wrights.platform.Stacks;

/**
 * How a player wants their inventory kept. It never changes; the methods give a new one.
 *
 * @param inventory the 27 places of the inventory are tidied
 * @param hotbar    the 9 places of the hotbar are
 * @param autoTidy  what should not be there is sent away now and then without being asked
 * @param autoFill  the places that keep an item are filled now and then without being asked
 * @param tools     what does not stack, such as tools, is left alone also in a free place
 * @param places    one for each place, numbered as the game does: the hotbar first
 */
public record TidyRules(boolean inventory, boolean hotbar, boolean autoTidy, boolean autoFill, boolean tools, List<Place> places) {
    public static final int HOTBAR = 9;
    public static final int PLACES = 36;
    /** An item with more data than this, in bytes, is not remembered. */
    static final int LARGEST = 8192;

    public enum Mode {
        /** What lies there goes to the storage. */
        FREE,
        /** Never touched. */
        LOCKED,
        /** Holds so many of one item. */
        KEEP;

        private String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        /** Locked for what is not known, so nothing is taken by mistake. */
        private static Mode byId(String id) {
            for (Mode mode : values()) {
                if (mode.id().equals(id)) {
                    return mode;
                }
            }
            return LOCKED;
        }
    }

    /** The switches of the page. */
    public enum Switch {
        INVENTORY, HOTBAR, AUTO_TIDY, AUTO_FILL, TOOLS
    }

    /**
     * What one place is for.
     *
     * @param item  the kept item with its name and other components, one of it. Never change it. Empty unless something is kept
     * @param count how many are kept
     */
    public record Place(Mode mode, ItemStack item, int count) {
        public static final Place FREE = new Place(Mode.FREE, ItemStack.EMPTY, 0);
        public static final Place LOCKED = new Place(Mode.LOCKED, ItemStack.EMPTY, 0);

        /** Without an item there is nothing to keep, and the place is locked. No more than a stack is kept. */
        public static Place keep(ItemStack item, int count) {
            return item.isEmpty() ? LOCKED : new Place(Mode.KEEP, item.copyWithCount(1), Math.clamp(count, 1, item.getMaxStackSize()));
        }

        /** A whole stack of it is kept. */
        public static Place stack(ItemStack item) {
            return item.isEmpty() ? LOCKED : keep(item, item.getMaxStackSize());
        }

        public static Place of(Mode mode, ItemStack item, int count) {
            return switch (mode) {
                case FREE -> FREE;
                case LOCKED -> LOCKED;
                case KEEP -> keep(item, count);
            };
        }

        public boolean keeps() {
            return mode == Mode.KEEP;
        }

        public boolean keeps(ItemStack stack) {
            return keeps() && ItemStack.isSameItemSameComponents(item, stack);
        }
    }

    public TidyRules {
        if (places.size() != PLACES) {
            throw new IllegalArgumentException("places: " + places.size());
        }
        places = List.copyOf(places);
    }

    /** Before the player has chosen anything: the hotbar is locked, and so is each place with something that does not stack. */
    public static TidyRules first(List<ItemStack> items) {
        List<Place> places = new ArrayList<>();
        for (int slot = 0; slot < PLACES; slot++) {
            ItemStack stack = items.get(slot);
            places.add(slot < HOTBAR || always(stack) || single(stack) ? Place.LOCKED : Place.FREE);
        }
        return new TidyRules(true, true, false, false, true, places);
    }

    /** A player's ports, wrights and controller never go to the storage by themselves. */
    static boolean always(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        return stack.getItem() instanceof PersonalWrightportItem || stack.getItem() instanceof ControllerItem || stack.getItem() instanceof WrightItem;
    }

    private static boolean single(ItemStack stack) {
        return !stack.isEmpty() && stack.getMaxStackSize() == 1;
    }

    /** Whether this is left where it is, also in a free place. */
    public boolean stays(ItemStack stack) {
        return always(stack) || tools && single(stack);
    }

    /** Whether that part of the inventory is tidied. */
    public boolean covers(int slot) {
        return slot < HOTBAR ? hotbar : inventory;
    }

    public Place place(int slot) {
        return places.get(slot);
    }

    public TidyRules with(int slot, Place place) {
        List<Place> next = new ArrayList<>(places);
        next.set(slot, place);
        return new TidyRules(inventory, hotbar, autoTidy, autoFill, tools, next);
    }

    public boolean on(Switch which) {
        return switch (which) {
            case INVENTORY -> inventory;
            case HOTBAR -> hotbar;
            case AUTO_TIDY -> autoTidy;
            case AUTO_FILL -> autoFill;
            case TOOLS -> tools;
        };
    }

    public TidyRules with(Switch which, boolean on) {
        return new TidyRules(which == Switch.INVENTORY ? on : inventory, which == Switch.HOTBAR ? on : hotbar, which == Switch.AUTO_TIDY ? on : autoTidy,
                which == Switch.AUTO_FILL ? on : autoFill, which == Switch.TOOLS ? on : tools, places);
    }

    // ------------------------------------------------------------------ saved and sent

    CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        for (Switch each : Switch.values()) {
            tag.putBoolean(each.name().toLowerCase(java.util.Locale.ROOT), on(each));
        }
        ListTag list = new ListTag();
        for (Place place : places) {
            CompoundTag one = new CompoundTag();
            one.putString("mode", place.mode.id());
            if (place.keeps()) {
                one.put("item", Stacks.save(place.item, registries));
                one.putInt("count", place.count);
            }
            list.add(one);
        }
        tag.put("places", list);
        return tag;
    }

    /** A place whose item is not in the game any more, or that is missing, is locked. */
    static TidyRules load(CompoundTag tag, HolderLookup.Provider registries) {
        List<Place> places = new ArrayList<>(Collections.nCopies(PLACES, Place.LOCKED));
        ListTag list = Nbt.getList(tag, "places", Tag.TAG_COMPOUND);
        for (int slot = 0; slot < Math.min(PLACES, list.size()); slot++) {
            CompoundTag one = Nbt.getCompound(list, slot);
            places.set(slot, Place.of(Mode.byId(Nbt.getString(one, "mode")), one.contains("item") ? Stacks.parseOptional(registries, Nbt.getCompound(one, "item")) : ItemStack.EMPTY,
                    Nbt.getInt(one, "count")));
        }
        // Before there were two switches, one did both.
        boolean both = Nbt.getBoolean(tag, "auto");
        return new TidyRules(Nbt.getBoolean(tag, "inventory"), Nbt.getBoolean(tag, "hotbar"), both || Nbt.getBoolean(tag, "auto_tidy"), both || Nbt.getBoolean(tag, "auto_fill"), !tag.contains("tools") || Nbt.getBoolean(tag, "tools"), places);
    }

    public void write(RegistryFriendlyByteBuf buf) {
        for (Switch each : Switch.values()) {
            buf.writeBoolean(on(each));
        }
        places.forEach(place -> writePlace(buf, place));
    }

    public static TidyRules read(RegistryFriendlyByteBuf buf) {
        boolean inventory = buf.readBoolean();
        boolean hotbar = buf.readBoolean();
        boolean autoTidy = buf.readBoolean();
        boolean autoFill = buf.readBoolean();
        boolean tools = buf.readBoolean();
        List<Place> places = new ArrayList<>();
        for (int slot = 0; slot < PLACES; slot++) {
            places.add(readPlace(buf));
        }
        return new TidyRules(inventory, hotbar, autoTidy, autoFill, tools, places);
    }

    public static void writePlace(RegistryFriendlyByteBuf buf, Place place) {
        buf.writeEnum(place.mode);
        if (place.keeps()) {
            ItemStack.STREAM_CODEC.encode(buf, place.item);
            buf.writeVarInt(place.count);
        }
    }

    public static Place readPlace(RegistryFriendlyByteBuf buf) {
        Mode mode = buf.readEnum(Mode.class);
        return mode == Mode.KEEP ? Place.keep(ItemStack.STREAM_CODEC.decode(buf), buf.readVarInt()) : Place.of(mode, ItemStack.EMPTY, 0);
    }
}
