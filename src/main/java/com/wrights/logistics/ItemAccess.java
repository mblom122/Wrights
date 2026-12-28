package com.wrights.logistics;

import java.util.List;

import com.wrights.block.RoleChestBlockEntity;
import com.wrights.job.JobSaves;
import com.wrights.menu.ChestSlots;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

/**
 * The items in one block, read and changed the same way whatever the block is: a chest (both halves of a
 * double chest as one), any block that offers the item capability, or a plain vanilla container.
 * Other mods' chests often have only the capability, so that is asked first.
 */
public abstract class ItemAccess {
    ItemAccess() {
    }

    /** The storage at {@code pos}, or null when that block holds no items or the chest is blocked. */
    public static ItemAccess at(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) {
            return null;
        }
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock chest) {
            // Both halves of a double chest, and nothing from a chest that cannot be opened.
            Container container = ChestBlock.getContainer(chest, state, level, pos, false);
            return container == null ? null : new Slots(container, level, pos);
        }
        BlockEntity entity = level.getBlockEntity(pos);
        if (entity instanceof RoleChestBlockEntity own) {
            // The mod's own chest, whose slots can hold more than a stack. What it shows other mods gives the same.
            return new Chest(own);
        }
        IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, state, entity, null);
        if (handler instanceof InvWrapper wrapper) {
            // NeoForge wraps vanilla containers. Using the container itself keeps slot rules as they were.
            return new Slots(wrapper.getInv());
        }
        if (handler != null && handler.getSlots() > 0) {
            return new Handler(handler, entity);
        }
        if (entity instanceof Container container) {
            return new Slots(container);
        }
        return null;
    }

    /** A side that lets nothing through. */
    static final ItemAccess NOTHING = new Joined(List.of(), false);

    /**
     * As {@link #at}, and for a block that shows its items only to one side or another, the first side that has any.
     * Told by this: whether the block holds items at all, and about what lies in it.
     */
    public static ItemAccess anySide(ServerLevel level, BlockPos pos) {
        ItemAccess whole = at(level, pos);
        if (whole != null || level == null || pos == null || level.getBlockState(pos).getBlock() instanceof ChestBlock) {
            return whole;
        }
        SideAccess sides = SideAccess.of(level, pos, SideTag.ALL);
        return sides.slots() == 0 ? null : sides;
    }

    public static ItemAccess of(Container container) {
        return container == null ? null : new Slots(container);
    }

    public static ItemAccess of(IItemHandler handler) {
        return handler == null ? null : new Handler(handler, null);
    }

    /** A handler of a block: one side of a machine. The block is told when its items change. */
    static ItemAccess of(IItemHandler handler, BlockEntity owner) {
        return handler == null ? null : new Handler(handler, owner);
    }

    /**
     * Several storages read as one, slot after slot in the order given.
     *
     * @param insertIntoFirst true when {@link #insert} may fill the first one; the others have rules of
     *                        their own about what goes in, so nothing is ever inserted into them here
     */
    public static ItemAccess join(List<ItemAccess> parts, boolean insertIntoFirst) {
        return new Joined(List.copyOf(parts), insertIntoFirst);
    }

    public abstract int slots();

    /** The stack in a slot. Never change it: use {@link #extract} and {@link #insert}. */
    public abstract ItemStack stack(int slot);

    /**
     * Takes up to {@code count} items out of a slot and returns them. Never more than one stack of the item, also
     * from a slot that holds more: ask again for the rest.
     */
    public abstract ItemStack extract(int slot, int count);

    /** Adds to matching stacks first, then to empty slots. Returns what did not fit; use that, not {@code stack}. */
    public abstract ItemStack insert(ItemStack stack);

    /** {@link #insert}, but into the storage that this slot is a part of, when several are joined. */
    public ItemStack insertBeside(int slot, ItemStack stack) {
        return insert(stack);
    }

    /**
     * Puts items into one slot: the slot they came from, or an empty one. Never more than the slot holds. Returns
     * what the slot did not take, which may be a part of the stack; use that, not {@code stack}.
     */
    public abstract ItemStack restore(int slot, ItemStack stack);

    /**
     * Whether the storage lets this stack lie in this slot: the kind of item, as a furnace lets only fuel into its
     * fuel slot, and the count, which may be less than the item's own stack size.
     */
    public boolean accepts(int slot, ItemStack stack) {
        return stack.getCount() <= limit(slot, stack);
    }

    /** Whether an empty slot takes one of this now. Asked without changing anything: many blocks say no only when it is tried. */
    boolean tries(int slot, ItemStack one) {
        return true;
    }

    /** Whether any slot is for this kind of thing, also while it is full: what lies in it now may be used up. */
    boolean takesKind(ItemStack stack) {
        ItemStack one = stack.copyWithCount(1);
        for (int slot = 0; slot < slots(); slot++) {
            if (accepts(slot, one) && (!stack(slot).isEmpty() || tries(slot, one))) {
                return true;
            }
        }
        return false;
    }

    /**
     * The most of this kind of item the slot holds: the storage's own limit or the item's, whichever is less. More
     * than the item's stack size only in one of the mod's own chests with a Stack Upgrade.
     */
    public abstract int limit(int slot, ItemStack stack);

    /** How many stacks of an item an empty slot holds: 1, and more in one of the mod's own chests with a Stack Upgrade. */
    public int stacks() {
        return 1;
    }

    /** Whether this reads that very handler. */
    boolean same(IItemHandler other) {
        return false;
    }

    /** Whether everything in the slot can be taken out of it now. */
    public boolean gives(int slot) {
        return true;
    }

    /**
     * False for a slot that takes nothing in at all, whatever the item: a row of one of the mod's own chests that
     * research has not opened. What lies in such a slot can still be taken out, and put back where it was.
     */
    public boolean open(int slot) {
        return true;
    }

    /** True when the block behind this storage has been removed. */
    public abstract boolean gone();

    public abstract void changed();

    public long count(Item item) {
        long total = 0L;
        for (int slot = 0; slot < slots(); slot++) {
            ItemStack stack = stack(slot);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    public boolean hasEmptySlot() {
        for (int slot = 0; slot < slots(); slot++) {
            if (stack(slot).isEmpty() && open(slot)) {
                return true;
            }
        }
        return false;
    }

    /** Removes up to {@code count} of {@code item}, whatever their components. Returns how many left. */
    public int take(Item item, int count) {
        if (count <= 0) {
            return 0;
        }
        int taken = 0;
        for (int slot = 0; slot < slots() && taken < count; slot++) {
            // A slot gives a stack at a time, and may hold more than one.
            while (taken < count && stack(slot).is(item)) {
                int got = extract(slot, count - taken).getCount();
                if (got <= 0) {
                    break;
                }
                taken += got;
            }
        }
        if (taken > 0) {
            changed();
        }
        return taken;
    }

    /** A vanilla container, slot by slot. */
    private static final class Slots extends ItemAccess {
        private final Container container;
        /** Where it is, or null for one that is not a block. */
        private final Level level;
        private final BlockPos pos;

        private Slots(Container container) {
            this(container, container instanceof BlockEntity block ? block.getLevel() : null, container instanceof BlockEntity block ? block.getBlockPos() : null);
        }

        private Slots(Container container, Level level, BlockPos pos) {
            this.container = container;
            this.level = level;
            this.pos = pos;
        }

        @Override
        public int slots() {
            return container.getContainerSize();
        }

        @Override
        public ItemStack stack(int slot) {
            return container.getItem(slot);
        }

        @Override
        public ItemStack extract(int slot, int count) {
            return container.removeItem(slot, count);
        }

        @Override
        public ItemStack insert(ItemStack stack) {
            int limit = container.getMaxStackSize(stack);
            for (int slot = 0; slot < container.getContainerSize() && !stack.isEmpty(); slot++) {
                ItemStack existing = container.getItem(slot);
                if (!existing.isEmpty() && ItemStack.isSameItemSameComponents(existing, stack)
                        && existing.getCount() < limit && container.canPlaceItem(slot, stack)) {
                    int move = Math.min(stack.getCount(), limit - existing.getCount());
                    existing.grow(move);
                    stack.shrink(move);
                    container.setItem(slot, existing);
                }
            }
            for (int slot = 0; slot < container.getContainerSize() && !stack.isEmpty(); slot++) {
                if (container.getItem(slot).isEmpty() && container.canPlaceItem(slot, stack)) {
                    container.setItem(slot, stack.split(Math.min(limit, stack.getCount())));
                }
            }
            return stack;
        }

        @Override
        public boolean accepts(int slot, ItemStack stack) {
            return container.canPlaceItem(slot, stack) && stack.getCount() <= limit(slot, stack);
        }

        @Override
        public int limit(int slot, ItemStack stack) {
            return Math.min(container.getMaxStackSize(stack), stack.getMaxStackSize());
        }

        @Override
        public boolean gives(int slot) {
            return container.canTakeItem(container, slot, container.getItem(slot));
        }

        @Override
        public ItemStack restore(int slot, ItemStack stack) {
            ItemStack current = container.getItem(slot);
            if (!current.isEmpty() && !ItemStack.isSameItemSameComponents(current, stack)) {
                return stack;
            }
            // Never more than the slot holds: a container cuts a stack that is too large without a word.
            int move = Math.min(stack.getCount(), limit(slot, stack) - current.getCount());
            if (move <= 0) {
                return stack;
            }
            ItemStack rest = stack.copy();
            ItemStack moved = rest.split(move);
            if (current.isEmpty()) {
                container.setItem(slot, moved);
            } else {
                current.grow(move);
                container.setItem(slot, current);
            }
            container.setChanged();
            return rest;
        }

        @Override
        public boolean gone() {
            return container instanceof BlockEntity block && block.isRemoved();
        }

        @Override
        public void changed() {
            container.setChanged();
            if (pos != null) {
                JobSaves.changed(level, pos);
            }
        }
    }

    /** One of the mod's own chests: locked rows, and slots that hold several stacks with a Stack Upgrade. */
    private static final class Chest extends ItemAccess {
        private final RoleChestBlockEntity chest;
        private final ChestSlots slots;

        private Chest(RoleChestBlockEntity chest) {
            this.chest = chest;
            this.slots = chest.inside();
        }

        @Override
        public int slots() {
            return slots.getContainerSize();
        }

        @Override
        public ItemStack stack(int slot) {
            return slots.getItem(slot);
        }

        @Override
        public ItemStack extract(int slot, int count) {
            return slots.take(slot, count, true);
        }

        @Override
        public ItemStack insert(ItemStack stack) {
            stack.shrink(slots.add(stack, 0, slots.getContainerSize()));
            return stack;
        }

        @Override
        public boolean accepts(int slot, ItemStack stack) {
            return chest.open(slot) && !com.wrights.item.RoleChestItem.filled(stack) && stack.getCount() <= limit(slot, stack);
        }

        @Override
        public int limit(int slot, ItemStack stack) {
            return slots.limit(stack);
        }

        @Override
        public int stacks() {
            return slots.stacks();
        }

        @Override
        public boolean open(int slot) {
            return chest.open(slot);
        }

        /** Also into a locked slot: this puts back what was taken from it. */
        @Override
        public ItemStack restore(int slot, ItemStack stack) {
            int moved = slots.put(slot, stack, true);
            return moved == 0 ? stack : stack.copyWithCount(stack.getCount() - moved);
        }

        @Override
        public boolean gone() {
            return chest.isRemoved();
        }

        @Override
        public void changed() {
            chest.setChanged();
            JobSaves.changed(chest);
        }
    }

    /** Several storages as one. A slot number counts through them in order. */
    private static final class Joined extends ItemAccess {
        private final List<ItemAccess> parts;
        private final boolean insertIntoFirst;
        /** The number of the first slot of each part, and after the last how many there are. */
        private final int[] starts;

        private Joined(List<ItemAccess> parts, boolean insertIntoFirst) {
            this.parts = parts;
            this.insertIntoFirst = insertIntoFirst;
            this.starts = new int[parts.size() + 1];
            for (int i = 0; i < parts.size(); i++) {
                starts[i + 1] = starts[i] + parts.get(i).slots();
            }
        }

        @Override
        public int slots() {
            return starts[parts.size()];
        }

        @Override
        public long count(Item item) {
            long total = 0L;
            for (ItemAccess part : parts) {
                total += part.count(item);
            }
            return total;
        }

        /** The part that holds a slot, with the slot's number inside it written to {@code inner[0]}. */
        private ItemAccess part(int slot, int[] inner) {
            if (slot < 0 || slot >= slots()) {
                return null;
            }
            // The last part that starts at or before the slot. Parts without slots start where the next one does.
            int at = java.util.Arrays.binarySearch(starts, slot);
            at = at < 0 ? -at - 2 : at;
            while (starts[at + 1] <= slot) {
                at++;
            }
            inner[0] = slot - starts[at];
            return parts.get(at);
        }

        @Override
        public ItemStack stack(int slot) {
            int[] inner = new int[1];
            ItemAccess part = part(slot, inner);
            return part == null ? ItemStack.EMPTY : part.stack(inner[0]);
        }

        @Override
        public ItemStack extract(int slot, int count) {
            int[] inner = new int[1];
            ItemAccess part = part(slot, inner);
            if (part == null) {
                return ItemStack.EMPTY;
            }
            ItemStack taken = part.extract(inner[0], count);
            if (!taken.isEmpty()) {
                part.changed();
            }
            return taken;
        }

        @Override
        public ItemStack insert(ItemStack stack) {
            if (!insertIntoFirst || parts.isEmpty()) {
                return stack;
            }
            ItemStack left = parts.getFirst().insert(stack);
            parts.getFirst().changed();
            return left;
        }

        @Override
        public ItemStack insertBeside(int slot, ItemStack stack) {
            int[] inner = new int[1];
            ItemAccess part = part(slot, inner);
            if (part == null || part.gone()) {
                return stack;
            }
            ItemStack left = part.insertBeside(inner[0], stack);
            part.changed();
            return left;
        }

        @Override
        public boolean accepts(int slot, ItemStack stack) {
            int[] inner = new int[1];
            ItemAccess part = part(slot, inner);
            return part != null && !part.gone() && part.accepts(inner[0], stack);
        }

        @Override
        public boolean open(int slot) {
            int[] inner = new int[1];
            ItemAccess part = part(slot, inner);
            return part != null && part.open(inner[0]);
        }

        @Override
        public int limit(int slot, ItemStack stack) {
            int[] inner = new int[1];
            ItemAccess part = part(slot, inner);
            return part == null ? 0 : part.limit(inner[0], stack);
        }

        @Override
        public boolean gives(int slot) {
            int[] inner = new int[1];
            ItemAccess part = part(slot, inner);
            return part != null && !part.gone() && part.gives(inner[0]);
        }

        @Override
        public ItemStack restore(int slot, ItemStack stack) {
            int[] inner = new int[1];
            ItemAccess part = part(slot, inner);
            if (part == null || part.gone()) {
                return stack;
            }
            ItemStack left = part.restore(inner[0], stack);
            part.changed();
            return left;
        }

        @Override
        public boolean gone() {
            // Asked slot by slot in restore: one chest broken does not make the others gone.
            return false;
        }

        @Override
        public void changed() {
            // Each part is marked when something is taken from it or put back, so untouched chests stay clean.
        }
    }

    /** A block that only offers the item capability. The handler decides what each slot takes. */
    private static final class Handler extends ItemAccess {
        private final IItemHandler handler;
        private final BlockEntity owner;

        private Handler(IItemHandler handler, BlockEntity owner) {
            this.handler = handler;
            this.owner = owner;
        }

        @Override
        boolean same(IItemHandler other) {
            return handler.equals(other);
        }

        @Override
        public int slots() {
            return handler.getSlots();
        }

        @Override
        public ItemStack stack(int slot) {
            return handler.getStackInSlot(slot);
        }

        @Override
        public ItemStack extract(int slot, int count) {
            return handler.extractItem(slot, count, false);
        }

        @Override
        public ItemStack insert(ItemStack stack) {
            return ItemHandlerHelper.insertItemStacked(handler, stack, false);
        }

        @Override
        public boolean accepts(int slot, ItemStack stack) {
            return handler.isItemValid(slot, stack) && stack.getCount() <= limit(slot, stack);
        }

        @Override
        boolean tries(int slot, ItemStack one) {
            return handler.insertItem(slot, one.copy(), true).isEmpty();
        }

        @Override
        public int limit(int slot, ItemStack stack) {
            return Math.min(handler.getSlotLimit(slot), stack.getMaxStackSize());
        }

        @Override
        public boolean gives(int slot) {
            ItemStack held = handler.getStackInSlot(slot);
            return held.isEmpty() || handler.extractItem(slot, held.getCount(), true).getCount() == held.getCount();
        }

        @Override
        public ItemStack restore(int slot, ItemStack stack) {
            return handler.insertItem(slot, stack, false);
        }

        @Override
        public boolean gone() {
            return owner != null && owner.isRemoved();
        }

        @Override
        public void changed() {
            if (owner != null) {
                owner.setChanged();
                JobSaves.changed(owner);
            }
        }
    }
}
