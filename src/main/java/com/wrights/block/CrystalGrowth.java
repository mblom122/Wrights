package com.wrights.block;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import com.wrights.WrightsConfig;
import com.wrights.item.ModItems;
import com.wrights.research.ResearchCrafting;

/**
 * Grows Resonance Crystals in a block, one after another: in a Crystal Grower, or in a Research Lab beside its research. The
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
        GROWING, MISSING, FULL, LOCKED, NO_POWER
    }

    /** Numbers for the open screen: the {@link State}, parts per thousand done, and seconds left. */
    public static final int DATA_STATE = 0;
    public static final int DATA_PROGRESS = 1;
    public static final int DATA_SECONDS = 2;
    public static final int DATA_COUNT = 3;

    private static final String TAG = "Crystal";
    private static final DustParticleOptions SPARK = new DustParticleOptions(new Vector3f(0.66F, 0.42F, 0.98F), 0.7F);

    private final BlockEntity block;
    private final Supplier<UUID> owner;
    /** Null for a block that grows without power. */
    @Nullable
    private final GrowerPower power;
    /** Ticks it has waited for power. A weak supply that pays now and then still counts as growing. */
    private int dry = DRY;
    private static final int DRY = 40;
    private final ItemStackHandler items = new Slots() {
        @Override
        protected void onContentsChanged(int slot) {
            if (!stocked()) {
                startOver();
            }
            block.setChanged();
        }
    };
    private int grown;
    /** Goes up each time the growth is back at the start, so clients are told. */
    private int round;
    private Sent sent;
    /** How far clients believe it has grown. */
    private int sentGrown;

    /** What clients were last told, without the ticks they count themselves. */
    private record Sent(State state, boolean finished, int round, int total, int missing) {
    }

    /** Client side: what was last sent, and the game times it came and a crystal last appeared or went. */
    private CrystalDisplay shown = CrystalDisplay.NONE;
    private long shownAt;
    private long placedAt = LONG_AGO;
    private boolean received;
    /** Client side: the stage last seen, or {@link #UNSEEN}. */
    private int seenStage = UNSEEN;
    private static final int UNSEEN = -2;
    private static final long LONG_AGO = -1000L;
    /** Client side: the game times it last began or stopped growing, was finished or taken, and reached a stage. */
    private long workedAt = LONG_AGO;
    private long doneAt = LONG_AGO;
    private long stageAt = LONG_AGO;
    /** Ticks its lights take to come and go. */
    private static final float FADE_TICKS = 10.0F;
    private static final float FLASH_TICKS = 12.0F;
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
        this(lab, lab::owner, null);
    }

    /** @param owner whose research it works with; null while the block has none */
    CrystalGrowth(BlockEntity block, Supplier<UUID> owner, @Nullable GrowerPower power) {
        this.block = block;
        this.owner = owner;
        this.power = power;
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

    /** Puts in from the hand what one crystal still needs of it, and returns how many that was. */
    public int insertFrom(ItemStack stack, boolean simulate) {
        int slot = slotFor(stack);
        if (slot < 0) {
            return 0;
        }
        int count = GrowerClick.insert(stack.getCount(), items.getStackInSlot(slot).getCount(), INGREDIENTS.get(slot).count());
        return count <= 0 ? 0 : count - items.insertItem(slot, stack.copyWithCount(count), simulate).getCount();
    }

    /** Whether a finished crystal waits to be taken out. */
    public boolean finished() {
        return !items.getStackInSlot(RESULT).isEmpty();
    }

    /** The stage it is at, or {@link CrystalDisplay#EMPTY}. */
    public int stage() {
        return display().stage(0);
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
        if (owner.get() == null || !(block.getLevel() instanceof ServerLevel server)
                || !ResearchCrafting.mayMake(server.getServer(), owner.get(), ModItems.RESONANCE_CRYSTAL.get())) {
            return State.LOCKED;
        }
        ItemStack result = items.getStackInSlot(RESULT);
        if (!result.isEmpty() && result.getCount() >= Math.min(items.getSlotLimit(RESULT), result.getMaxStackSize())) {
            return State.FULL;
        }
        if (!stocked()) {
            return State.MISSING;
        }
        return dry < DRY || powered() ? State.GROWING : State.NO_POWER;
    }

    private boolean powered() {
        return power == null || power.pay(true);
    }

    /** One tick of growing. True when clients have to be told. */
    public boolean tick() {
        if (!stocked()) {
            startOver();
        }
        State before = state();
        if ((before == State.GROWING || before == State.NO_POWER) && !powered()) {
            dry = Math.min(DRY, dry + 1);
        } else if (before == State.GROWING) {
            dry = 0;
            if (power != null) {
                power.pay(false);
            }
            grown++;
            if (grown >= WrightsConfig.crystalGrowTicks()) {
                finish();
            }
            if (grown % 20 == 0) {
                block.setChanged();
            }
        }
        CrystalDisplay now = display();
        Sent next = new Sent(now.state(), now.finished(), round, now.total(), now.missing());
        sentGrown += now.growing() ? 1 : 0;
        // With too little power it grows slower than clients count.
        boolean changed = !next.equals(sent) || Math.abs(sentGrown - grown) >= 20;
        if (changed) {
            sentGrown = grown;
        }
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
        int[] missing = new int[INGREDIENTS.size()];
        for (int slot = 0; slot < missing.length; slot++) {
            missing[slot] = Math.max(0, INGREDIENTS.get(slot).count() - items.getStackInSlot(slot).getCount());
        }
        return new CrystalDisplay(state(), finished(), grown, WrightsConfig.crystalGrowTicks(), CrystalDisplay.packMissing(missing));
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
        own.putInt("State", display.state().ordinal());
        own.putBoolean("Finished", display.finished());
        own.putInt("Grown", display.grown());
        own.putInt("Total", display.total());
        own.putInt("Missing", display.missing());
        tag.put(TAG, own);
    }

    void show(CompoundTag tag, long now) {
        if (!tag.contains(TAG)) {
            return;
        }
        CompoundTag own = tag.getCompound(TAG);
        State[] states = State.values();
        CrystalDisplay next = new CrystalDisplay(states[Math.clamp(own.getInt("State"), 0, states.length - 1)], own.getBoolean("Finished"),
                own.getInt("Grown"), own.getInt("Total"), own.getInt("Missing"));
        boolean before = shown.size(0) > 0.0F;
        if (received && working(shown) != working(next)) {
            workedAt = now;
        }
        if (received && shown.finished() != next.finished()) {
            doneAt = now;
        }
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

    /** Client side: the stage of the crystal, or {@link CrystalDisplay#EMPTY}. */
    public int shownStage(double now) {
        return shown.stage(now - shownAt);
    }

    /** Client side: seconds the crystal still needs. */
    public int shownSeconds(double now) {
        return shown.seconds(now - shownAt);
    }

    /** A finished crystal is shown until it is taken, also while the next one grows. */
    private static boolean working(CrystalDisplay display) {
        return display.growing() && !display.finished();
    }

    private static float fade(boolean on, double since) {
        float t = (float) Math.clamp(since / FADE_TICKS, 0.0D, 1.0D);
        return on ? t : 1.0F - t;
    }

    /** Client side: how strong the lights of a growing crystal are, 0 to 1. */
    public float shownWork(double now) {
        return fade(working(shown), now - workedAt);
    }

    /** Client side: how strong the lights of a finished crystal are, 0 to 1. */
    public float shownDone(double now) {
        return fade(shown.finished(), now - doneAt);
    }

    /** Client side: the flash of a new stage, 1 and then down to 0. */
    public float shownFlash(double now) {
        return (float) Math.clamp(1.0D - (now - stageAt) / FLASH_TICKS, 0.0D, 1.0D);
    }

    /** Client side: a chime and a few sparks when the crystal reaches a new stage. {@code at} is where it stands. */
    void clientTick(Level level, Vec3 at) {
        if (working(shown)) {
            splinters(level, at);
        }
        if (!reachedStage(level.getGameTime())) {
            return;
        }
        stageAt = level.getGameTime();
        for (int i = 0; i < 10; i++) {
            level.addParticle(SPARK, at.x + (level.random.nextDouble() - 0.5) * 0.35, at.y + level.random.nextDouble() * 0.5,
                    at.z + (level.random.nextDouble() - 0.5) * 0.35, 0.0, 0.02, 0.0);
        }
        if (power != null) {
            // The sounds of a Crystal Grower are played by what listens to it.
            return;
        }
        level.playLocalSound(at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.4F, 1.0F, false);
    }

    /** A few splinters a second come loose from the crystal's sides. The game leaves them out far away and when the player wants few particles. */
    private void splinters(Level level, Vec3 at) {
        int stage = Math.max(0, shownStage(level.getGameTime()));
        if (level.random.nextFloat() >= 0.12F + 0.05F * stage) {
            return;
        }
        double angle = level.random.nextDouble() * Math.PI * 2.0;
        double wide = 0.05 + 0.017 * stage;
        double up = level.random.nextDouble() * (0.1 + 0.11 * stage);
        level.addParticle(ModParticles.CRYSTAL_SPLINTER.get(), at.x + Math.cos(angle) * wide, at.y + 0.03 + up, at.z + Math.sin(angle) * wide,
                Math.cos(angle) * 0.006, 0.007 + level.random.nextDouble() * 0.005, Math.sin(angle) * 0.006);
    }

    /** True once each time the crystal reaches a new stage. Not for what was there when the block came into view. */
    private boolean reachedStage(double now) {
        if (!received) {
            return false;
        }
        int before = seenStage;
        seenStage = shownStage(now);
        return before != UNSEEN && seenStage > before;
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

    /** The slots as hoppers and pipes see them: ingredients go in, only finished crystals come out. */
    IItemHandler pipes() {
        return pipes(new ItemStackHandler(0));
    }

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
