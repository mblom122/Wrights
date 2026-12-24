package com.wrights.block;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.AssemblyText;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.item.WrightItem;
import com.wrights.item.WrightPartItem;
import com.wrights.menu.BasicAssemblerMenu;
import com.wrights.recipe.AssemblerRecipe;
import com.wrights.research.Research;
import com.wrights.research.ResearchCrafting;

/**
 * A Basic Assembler. A player puts in wrights, or the parts of new ones, and starts it once; it then works on its own,
 * one wright after another, until the parts run out. The parts are only used when a wright is finished: taking something
 * out before that stops the work and costs nothing. With no room for what comes out, it waits before the next wright.
 * Instead of a wright it can make parts and materials the same way, see {@link BenchMaking}; it does one or the other.
 */
public class BasicAssemblerBlockEntity extends BlockEntity implements MenuProvider {
    /** The wrights to upgrade, one at a time; empty to build a new one. */
    public static final int WRIGHT = 0;
    /** First of the part slots, in {@link PartSlot} order. */
    public static final int PARTS = 1;
    public static final int RESULT = PARTS + PartSlot.values().length;
    /** First of the slots the old parts come out in. */
    public static final int RETURNED = RESULT + 1;
    public static final int SLOTS = RETURNED + PartSlot.values().length;

    /** Numbers the open screen is sent: the work in parts per thousand, the tier it builds (0 at rest) the seconds left
     * for this wright, how many this run has finished, and what it waits for ({@link #ROOM_RESULT}, {@link #ROOM_PARTS} or 0). */
    public static final int DATA_PROGRESS = 0;
    public static final int DATA_TARGET = 1;
    public static final int DATA_SECONDS = 2;
    public static final int DATA_MADE = 3;
    public static final int DATA_WAITING = 4;
    public static final int DATA_COUNT = 5;
    public static final int ROOM_RESULT = 1;
    public static final int ROOM_PARTS = 2;
    /** Something it makes has no room; see {@link BenchMaking}. */
    public static final int ROOM_MADE = 3;
    /** A batch has this many steps when it takes as long as a wright: one for each ingredient, and one to finish. */
    private static final int WRIGHT_STEPS = 8;

    /** The bench's slots. The finished wright and the old parts can only be taken out. */
    public static class Items extends ItemStackHandler {
        public Items() {
            super(SLOTS);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            if (slot == WRIGHT) {
                return stack.getItem() instanceof WrightItem;
            }
            return slot < RESULT && stack.getItem() instanceof WrightPartItem part && part.slot().ordinal() == slot - PARTS;
        }

        @Override
        public void deserializeNBT(HolderLookup.Provider registries, CompoundTag tag) {
            super.deserializeNBT(registries, tag);
            if (stacks.size() != SLOTS) {
                setSize(SLOTS);
            }
        }
    }

    private final Items items = new Items() {
        @Override
        protected void onContentsChanged(int slot) {
            changed();
        }
    };

    private final BenchMaking make = new BenchMaking(() -> level, this::changed);

    /** The tier being built, 0 at rest or while it makes something else. */
    private int target;
    private int progress;
    private int ticks;
    /** The wright being upgraded, or empty for a run of new ones. */
    private ItemStack started = ItemStack.EMPTY;
    /** Wrights this run has finished. */
    private int made;
    /** Who started the run, or null. */
    @org.jetbrains.annotations.Nullable
    private java.util.UUID starter;
    /** What must be emptied before the next wright is begun, or 0. */
    private int waiting;
    /** Client side: how far the arm is raised from its rest, 0 to 1, now and a tick ago; and when sparks last flew. */
    private float raised;
    private float raisedBefore;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case DATA_PROGRESS -> Math.round(progress(0F) * 1000F);
                case DATA_TARGET -> target;
                case DATA_MADE -> made;
                case DATA_WAITING -> waiting;
                case DATA_SECONDS -> working() ? (ticks - progress + 19) / 20 : 0;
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

    public BasicAssemblerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BASIC_ASSEMBLER.get(), pos, state);
    }

    public ItemStackHandler items() {
        return items;
    }

    /** What it holds for making parts and materials, and which of them it is on. */
    public BenchMaking make() {
        return make;
    }

    public ContainerData data() {
        return data;
    }

    /** True while a wright or something else is on its way; not while the run waits for room. */
    public boolean working() {
        return running() && waiting == 0;
    }

    /** True from the start of a run until the last of it is done or it is stopped. */
    public boolean running() {
        return target > 0 || make.making() != null;
    }

    /** Wrights or batches this run has finished. */
    public int made() {
        return made;
    }

    /** The tier being built, 0 at rest. */
    public int target() {
        return target;
    }

    /** The parts of the wright that is being taken up a tier, or null in any other job. */
    @Nullable
    public Loadout upgrading() {
        Loadout before = started.isEmpty() ? null : WrightItem.parts(started);
        return working() && AssemblyPlan.upgrades(before, target) ? before : null;
    }

    /** How far the work is, 0 to 1. */
    public float progress(float partialTick) {
        return working() ? Math.min(1F, (progress + partialTick) / Math.max(1, ticks)) : 0F;
    }

    // ------------------------------------------------------------------ the rules on the slots, for the bench and its screen

    /** The parts on the wright in the slots, or null when a new one is to be built. */
    @Nullable
    public static Loadout current(IItemHandler items) {
        ItemStack wright = items.getStackInSlot(WRIGHT);
        return wright.isEmpty() ? null : WrightItem.parts(wright);
    }

    /** The tier the bench would build from what is in the slots, or 0. */
    public static int targetOf(IItemHandler items) {
        return AssemblyPlan.target(current(items), tierIn(items, PartSlot.CHASSIS));
    }

    /** Tier of the part in a slot, 0 when it is empty. */
    public static int tierIn(IItemHandler items, PartSlot slot) {
        return items.getStackInSlot(PARTS + slot.ordinal()).getItem() instanceof WrightPartItem part ? part.tier() : 0;
    }

    /** Parts of the {@code target} tier in each slot. */
    public static int[] have(IItemHandler items, int target) {
        int[] have = new int[PartSlot.values().length];
        for (PartSlot slot : PartSlot.values()) {
            have[slot.ordinal()] = tierIn(items, slot) == target ? items.getStackInSlot(PARTS + slot.ordinal()).getCount() : 0;
        }
        return have;
    }

    /** What stops this player from starting, or null. */
    @Nullable
    public static AssemblyText.Reason reason(IItemHandler items, Player player) {
        Loadout current = current(items);
        int target = targetOf(items);
        int asked = tierIn(items, PartSlot.CHASSIS);
        if (asked > AssemblyPlan.BASIC_TOP) {
            return new AssemblyText.Reason(AssemblyText.ADVANCED, 0, null);
        }
        int below = AssemblyPlan.missingWright(current, asked);
        if (below > 0 && target <= AssemblyPlan.BASIC_TOP) {
            return AssemblyText.needsWright(below);
        }
        int[] needs = AssemblyPlan.needs(current, target);
        return AssemblyText.reason(target, current != null, have(items, target), needs,
                AssemblyPlan.missingResearch(target, needs, node -> Research.has(player, node)) == null, roomKey(full(items, target)));
    }

    /** How many wrights the slots hold everything for. */
    public static int enough(IItemHandler items, int target) {
        Loadout current = current(items);
        if (current == null && target > WrightTier.SCOUT) {
            return 0;
        }
        int parts = target <= 0 ? 0 : AssemblyPlan.enough(have(items, target), AssemblyPlan.needs(current, target));
        return current == null ? parts : Math.min(parts, items.getStackInSlot(WRIGHT).getCount());
    }

    /** The line for something that must be emptied, or null for 0. */
    @Nullable
    public static String roomKey(int full) {
        return switch (full) {
            case ROOM_RESULT -> AssemblyText.ROOM_RESULT;
            case ROOM_PARTS -> AssemblyText.ROOM_PARTS;
            default -> null;
        };
    }

    /** The wright that comes out next: the one put in, with its name and all else it carries, or a new one. */
    private static ItemStack built(IItemHandler items, int target) {
        ItemStack wright = items.getStackInSlot(WRIGHT);
        ItemStack out = wright.isEmpty() ? WrightItem.tierStack(target) : wright.copyWithCount(1);
        WrightItem.writeParts(out, AssemblyPlan.result(target));
        return out;
    }

    /** What must be emptied before the next wright fits: {@link #ROOM_RESULT}, {@link #ROOM_PARTS} or 0. */
    private static int full(IItemHandler items, int target) {
        if (target <= 0) {
            return 0;
        }
        ItemStack result = items.getStackInSlot(RESULT);
        if (!result.isEmpty() && (result.getCount() >= result.getMaxStackSize() || !ItemStack.isSameItemSameComponents(result, built(items, target)))) {
            return ROOM_RESULT;
        }
        Loadout current = current(items);
        ItemStack[] slots = new ItemStack[SLOTS - RETURNED];
        for (int i = 0; i < slots.length; i++) {
            slots[i] = items.getStackInSlot(RETURNED + i).copy();
        }
        for (PartSlot slot : PartSlot.values()) {
            if (!put(slots, old(current, target, slot))) {
                return ROOM_PARTS;
            }
        }
        return 0;
    }

    /** The old parts of one kind that come off the wright. */
    private static ItemStack old(@Nullable Loadout current, int target, PartSlot slot) {
        int count = AssemblyPlan.returns(current, target)[slot.ordinal()];
        return count <= 0 ? ItemStack.EMPTY : new ItemStack(slot.item(current.tier(slot)), count);
    }

    /** Adds a stack to the first slots that take it; false when some of it is left over. */
    private static boolean put(ItemStack[] slots, ItemStack stack) {
        for (int pass = 0; pass < 2 && !stack.isEmpty(); pass++) {
            for (int i = 0; i < slots.length && !stack.isEmpty(); i++) {
                if (pass == 1 && slots[i].isEmpty()) {
                    slots[i] = stack.split(stack.getCount());
                } else if (pass == 0 && ItemStack.isSameItemSameComponents(slots[i], stack)) {
                    int move = Math.min(stack.getCount(), slots[i].getMaxStackSize() - slots[i].getCount());
                    slots[i].grow(move);
                    stack.shrink(move);
                }
            }
        }
        return stack.isEmpty();
    }

    // ------------------------------------------------------------------ the work

    /** Starts a run with that player's research. False when something is missing. */
    public boolean start(Player player) {
        if (level == null || level.isClientSide || running() || reason(items, player) != null) {
            return false;
        }
        target = targetOf(items);
        ticks = AssemblyPlan.ticks(node -> Research.has(player, node));
        progress = 0;
        made = 0;
        waiting = 0;
        started = items.getStackInSlot(WRIGHT).copyWithCount(1);
        starter = player.getUUID();
        changed();
        return true;
    }

    /** Ticks one batch takes, with that research: the arm needs as long for an ingredient as for a part of a wright. */
    public static int ticks(AssemblerRecipe recipe, java.util.function.Predicate<com.wrights.research.ResearchNode> done) {
        return Math.max(1, AssemblyPlan.ticks(done) * (recipe.takes().size() + 1) / WRIGHT_STEPS);
    }

    /** Starts making the chosen part or material, batch after batch, with that player's research. False when something is missing. */
    public boolean make(Player player) {
        AssemblerRecipe recipe = make.chosen();
        if (level == null || level.isClientSide || running() || recipe == null || make.enough(recipe) < 1 || !make.fits(recipe)
                || ResearchCrafting.missing(recipe.makes().getItem(), node -> Research.has(player, node)) != null) {
            return false;
        }
        make.begin(recipe);
        ticks = ticks(recipe, node -> Research.has(player, node));
        progress = 0;
        made = 0;
        waiting = 0;
        starter = player.getUUID();
        changed();
        return true;
    }

    /** Ends the run. Nothing has been used for the wright or batch it was on. */
    public void stop() {
        if (running()) {
            make.begin(null);
            target = 0;
            progress = 0;
            made = 0;
            waiting = 0;
            started = ItemStack.EMPTY;
            changed();
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BasicAssemblerBlockEntity bench) {
        if (!bench.running()) {
            return;
        }
        if (bench.make.making() != null) {
            bench.makeTick(bench.make.making());
            return;
        }
        if (!bench.ready()) {
            bench.stop();
            return;
        }
        if (bench.waiting != 0) {
            bench.begin();
            return;
        }
        bench.progress++;
        if (bench.progress >= bench.ticks) {
            bench.finish();
        }
        bench.setChanged();
    }

    private void makeTick(AssemblerRecipe recipe) {
        if (make.enough(recipe) < 1) {
            stop();
            return;
        }
        if (waiting != 0) {
            if (make.fits(recipe)) {
                waiting = 0;
                changed();
            }
            return;
        }
        setChanged();
        if (++progress < ticks) {
            return;
        }
        make.finish(recipe);
        level.playSound(null, worldPosition, com.wrights.sound.ModSounds.BASIC_ASSEMBLER_DONE.get(), SoundSource.BLOCKS, 0.7F, 1.0F);
        made++;
        progress = 0;
        if (make.enough(recipe) < 1) {
            stop();
        } else {
            waiting = make.fits(recipe) ? 0 : ROOM_MADE;
            changed();
        }
    }

    /** Whether everything for the wright it is on is still there. Parts and wrights of the same kind may have been added. */
    private boolean ready() {
        ItemStack wright = items.getStackInSlot(WRIGHT);
        boolean same = started.isEmpty() ? wright.isEmpty() : ItemStack.isSameItemSameComponents(started, wright);
        return same && enough(items, target) > 0;
    }

    /** Begins on the next wright of the run, or waits until there is room for it. */
    private void begin() {
        int full = full(items, target);
        if (full != waiting || progress != 0) {
            waiting = full;
            progress = 0;
            changed();
        }
    }

    private void finish() {
        if (full(items, target) != 0) {
            // Someone put something in the way meanwhile. Nothing is used until it fits.
            progress = ticks - 1;
            return;
        }
        Loadout current = current(items);
        int[] needs = AssemblyPlan.needs(current, target);
        ItemStack wright = built(items, target);
        wright.grow(items.getStackInSlot(RESULT).getCount());
        ItemStack[] old = new ItemStack[SLOTS - RETURNED];
        for (int i = 0; i < old.length; i++) {
            old[i] = items.getStackInSlot(RETURNED + i).copy();
        }
        for (PartSlot slot : PartSlot.values()) {
            put(old, old(current, target, slot));
            items.extractItem(PARTS + slot.ordinal(), needs[slot.ordinal()], false);
        }
        items.extractItem(WRIGHT, 1, false);
        items.setStackInSlot(RESULT, wright);
        for (int i = 0; i < old.length; i++) {
            items.setStackInSlot(RETURNED + i, old[i]);
        }
        if (level != null) {
            level.playSound(null, worldPosition, com.wrights.sound.ModSounds.BASIC_ASSEMBLER_DONE.get(), SoundSource.BLOCKS, 0.7F, 1.0F);
        }
        made++;
        if (level != null) {
            com.wrights.learn.Lessons.did(level.getServer(), starter, com.wrights.learn.Lesson.PARTS);
        }
        if (ready()) {
            begin();
        } else {
            stop();
        }
    }

    // ------------------------------------------------------------------ what clients see

    public static void clientTick(Level level, BlockPos pos, BlockState state, BasicAssemblerBlockEntity bench) {
        if (bench.working() && bench.progress < bench.ticks - 1) {
            bench.progress++;
        }
        bench.raisedBefore = bench.raised;
        bench.raised = Math.clamp(bench.raised + (bench.occupied() ? 0.1F : -0.1F), 0F, 1F);
    }

    /** Whether something lies on the clamps. */
    private boolean occupied() {
        return working() || !displayed().isEmpty() || tierIn(items, PartSlot.CHASSIS) > 0 || !make.displayed().isEmpty();
    }

    /** At rest: the wright on the clamps, the one put in or else the finished one. */
    public ItemStack displayed() {
        ItemStack wright = items.getStackInSlot(WRIGHT);
        return wright.isEmpty() ? items.getStackInSlot(RESULT) : wright;
    }

    /** Client side: how far the arm is raised clear of the wright, 0 to 1. */
    public float raised(float partialTick) {
        return raisedBefore + (raised - raisedBefore) * partialTick;
    }

    /** Ticks this wright takes. */
    public int ticks() {
        return Math.max(1, ticks);
    }

    /** Saves, and sends clients what is on the bench. */
    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            if (state.hasProperty(BasicAssemblerBlock.WORKING) && state.getValue(BasicAssemblerBlock.WORKING) != working()) {
                level.setBlock(worldPosition, state.setValue(BasicAssemblerBlock.WORKING, working()), Block.UPDATE_CLIENTS);
            }
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("Items", items.serializeNBT(registries));
        tag.put("Make", make.save(registries));
        tag.putInt("Target", target);
        tag.putInt("Progress", progress);
        tag.putInt("Ticks", ticks);
        tag.putInt("Made", made);
        tag.putInt("Waiting", waiting);
        if (starter != null) {
            tag.putUUID("Starter", starter);
        }
        if (!started.isEmpty()) {
            tag.put("Started", started.save(registries));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items.deserializeNBT(registries, tag.getCompound("Items"));
        make.load(tag.getCompound("Make"), registries);
        target = Math.clamp(tag.getInt("Target"), 0, AssemblyPlan.BASIC_TOP);
        ticks = Math.max(1, tag.getInt("Ticks"));
        progress = Math.clamp(tag.getInt("Progress"), 0, ticks);
        made = Math.max(0, tag.getInt("Made"));
        waiting = Math.clamp(tag.getInt("Waiting"), 0, ROOM_MADE);
        starter = tag.hasUUID("Starter") ? tag.getUUID("Starter") : null;
        started = tag.contains("Started") ? ItemStack.parseOptional(registries, tag.getCompound("Started")) : ItemStack.EMPTY;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.wrights.basic_assembler");
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new BasicAssemblerMenu(id, inventory, this);
    }
}
