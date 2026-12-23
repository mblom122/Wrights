package com.wrights.block;

import java.util.List;
import java.util.function.Supplier;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import com.wrights.WrightsConfig;
import com.wrights.item.ModItems;
import com.wrights.research.ResearchCrafting;

/**
 * Grows Resonance Crystals in a Research Lab, one after another, beside the lab's research and independent of it. The
 * ingredients stay in their slots until the crystal is finished; taking one out starts it over.
 */
public final class CrystalGrowth {
    /** What goes into one crystal, each in the slot of its own place in this list. */
    public record Ingredient(Supplier<Item> item, int count) {
    }

    public static final List<Ingredient> INGREDIENTS = List.of(new Ingredient(() -> Items.AMETHYST_SHARD, 4),
            new Ingredient(() -> Items.DIAMOND, 1), new Ingredient(() -> ModItems.SWARM_THREAD.get(), 2));
    /** The slot finished crystals come out of. Nothing can be put into it. */
    public static final int RESULT = INGREDIENTS.size();
    public static final int SLOTS = RESULT + 1;

    /** What it is doing, for the screen. */
    public enum State {
        GROWING, MISSING, FULL, LOCKED
    }

    /** Numbers for the open screen: the {@link State}, parts per thousand done, and seconds left. */
    public static final int DATA_STATE = 0;
    public static final int DATA_PROGRESS = 1;
    public static final int DATA_SECONDS = 2;
    public static final int DATA_COUNT = 3;

    private static final String TAG = "Crystal";

    private final ResearchLabBlockEntity lab;
    private final ItemStackHandler items = new Slots() {
        @Override
        protected void onContentsChanged(int slot) {
            if (!stocked()) {
                startOver();
            }
            lab.setChanged();
        }
    };
    private int grown;
    /** Goes up each time the growth is back at the start, so clients are told. */
    private int round;
    private Sent sent;

    /** What clients were last told, without the ticks they count themselves. */
    private record Sent(boolean growing, boolean finished, int round, int total) {
    }

    /** Client side: what was last sent, and the game times it came and a crystal last appeared or went. */
    private CrystalDisplay shown = CrystalDisplay.NONE;
    private long shownAt;
    private long placedAt = LONG_AGO;
    private boolean received;
    private static final long LONG_AGO = -1000L;
    /** Ticks the samples take to make way for a crystal. */
    private static final float PLACE_TICKS = 14.0F;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            int total = WrightsConfig.crystalGrowTicks();
            return switch (index) {
                case DATA_STATE -> state().ordinal();
                case DATA_PROGRESS -> (int) Math.min(1000L, grown * 1000L / total);
                case DATA_SECONDS -> Math.max(0, (total - grown + 19) / 20);
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return DATA_COUNT;
        }
    };

    CrystalGrowth(ResearchLabBlockEntity lab) {
        this.lab = lab;
    }

    /** The slots with their rules; also the client's stand-in for them, so a click looks right at once. */
    public static class Slots extends ItemStackHandler {
        public Slots() {
            super(SLOTS);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return slot == slotFor(stack);
        }
    }

    /** The slot an ingredient goes into, or -1 for anything else. */
    public static int slotFor(ItemStack stack) {
        for (int slot = 0; slot < INGREDIENTS.size(); slot++) {
            if (stack.is(INGREDIENTS.get(slot).item().get())) {
                return slot;
            }
        }
        return -1;
    }

    public ItemStackHandler items() {
        return items;
    }

    public ContainerData data() {
        return data;
    }

    private boolean stocked() {
        for (int slot = 0; slot < INGREDIENTS.size(); slot++) {
            if (items.getStackInSlot(slot).getCount() < INGREDIENTS.get(slot).count()) {
                return false;
            }
        }
        return true;
    }

    private void startOver() {
        if (grown > 0) {
            grown = 0;
            round++;
        }
    }

    private static ItemStack crystal() {
        return new ItemStack(ModItems.RESONANCE_CRYSTAL.get());
    }

    /** What it is doing now. A lab nobody owns yet does nothing, as with research. */
    public State state() {
        if (lab.owner() == null || !(lab.getLevel() instanceof ServerLevel server)
                || !ResearchCrafting.mayMake(server.getServer(), lab.owner(), ModItems.RESONANCE_CRYSTAL.get())) {
            return State.LOCKED;
        }
        ItemStack result = items.getStackInSlot(RESULT);
        if (!result.isEmpty() && result.getCount() >= Math.min(items.getSlotLimit(RESULT), result.getMaxStackSize())) {
            return State.FULL;
        }
        return stocked() ? State.GROWING : State.MISSING;
    }

    /** One tick of growing. True when clients have to be told. */
    public boolean tick() {
        if (!stocked()) {
            startOver();
        }
        if (state() == State.GROWING) {
            grown++;
            if (grown >= WrightsConfig.crystalGrowTicks()) {
                finish();
            }
            if (grown % 20 == 0) {
                lab.setChanged();
            }
        }
        CrystalDisplay now = display();
        Sent next = new Sent(now.growing(), now.finished(), round, now.total());
        boolean changed = !next.equals(sent);
        sent = next;
        return changed;
    }

    /** The only place the ingredients are used up. */
    private void finish() {
        startOver();
        for (int slot = 0; slot < INGREDIENTS.size(); slot++) {
            items.extractItem(slot, INGREDIENTS.get(slot).count(), false);
        }
        ItemStack result = items.getStackInSlot(RESULT);
        items.setStackInSlot(RESULT, result.isEmpty() ? crystal() : result.copyWithCount(result.getCount() + 1));
    }

    private CrystalDisplay display() {
        return new CrystalDisplay(state() == State.GROWING, !items.getStackInSlot(RESULT).isEmpty(), grown, WrightsConfig.crystalGrowTicks());
    }

    // ------------------------------------------------------------------ saving and syncing

    void save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag own = new CompoundTag();
        own.put("Items", items.serializeNBT(registries));
        own.putInt("Grown", grown);
        tag.put(TAG, own);
    }

    /** A lab from before crystals has none of this, and keeps its empty slots. */
    void load(CompoundTag tag, HolderLookup.Provider registries) {
        if (!tag.contains(TAG)) {
            return;
        }
        CompoundTag own = tag.getCompound(TAG);
        CompoundTag saved = own.getCompound("Items").copy();
        saved.putInt("Size", SLOTS);
        items.deserializeNBT(registries, saved);
        grown = stocked() ? Math.clamp(own.getInt("Grown"), 0, WrightsConfig.crystalGrowTicks() - 1) : 0;
    }

    void saveShown(CompoundTag tag) {
        CrystalDisplay display = display();
        CompoundTag own = new CompoundTag();
        own.putBoolean("Growing", display.growing());
        own.putBoolean("Finished", display.finished());
        own.putInt("Grown", display.grown());
        own.putInt("Total", display.total());
        tag.put(TAG, own);
    }

    void show(CompoundTag tag, long now) {
        if (!tag.contains(TAG)) {
            return;
        }
        CompoundTag own = tag.getCompound(TAG);
        CrystalDisplay next = new CrystalDisplay(own.getBoolean("Growing"), own.getBoolean("Finished"), own.getInt("Grown"), own.getInt("Total"));
        boolean before = shown.size(0) > 0.0F;
        shown = next;
        shownAt = now;
        if (received && before != next.size(0) > 0.0F) {
            placedAt = now;
        }
        received = true;
    }

    /** Client side: what the server last told. */
    public CrystalDisplay shown() {
        return shown;
    }

    /** Client side: how big the crystal in the window is, 0 (none) to 1. */
    public float shownSize(double now) {
        return shown.size(now - shownAt);
    }

    /** Client side: how far the samples have made way for a crystal, 0 to 1. */
    public float shownPlace(double now) {
        float t = (float) Math.clamp((now - placedAt) / PLACE_TICKS, 0.0D, 1.0D);
        t = t * t * (3.0F - 2.0F * t);
        return shown.size(0) > 0.0F ? t : 1.0F - t;
    }

    // ------------------------------------------------------------------ hoppers and pipes

    /** The whole lab as hoppers and pipes see it, from every side: samples and ingredients go in, only finished crystals come out. */
    IItemHandler pipes(ItemStackHandler samples) {
        return new IItemHandler() {
            @Override
            public int getSlots() {
                return samples.getSlots() + SLOTS;
            }

            private ItemStackHandler at(int slot) {
                return slot < samples.getSlots() ? samples : items;
            }

            private int within(int slot) {
                return slot < samples.getSlots() ? slot : slot - samples.getSlots();
            }

            @Override
            public ItemStack getStackInSlot(int slot) {
                return at(slot).getStackInSlot(within(slot));
            }

            @Override
            public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return at(slot).insertItem(within(slot), stack, simulate);
            }

            @Override
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return at(slot) == items && within(slot) == RESULT ? items.extractItem(RESULT, amount, simulate) : ItemStack.EMPTY;
            }

            @Override
            public int getSlotLimit(int slot) {
                return at(slot).getSlotLimit(within(slot));
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return at(slot).isItemValid(within(slot), stack);
            }
        };
    }
}
