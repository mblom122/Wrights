package com.wrights.block;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.wrights.item.FreeWork;
import com.wrights.item.StackUpgradeItem;
import com.wrights.logistics.ChestSpace;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.StackUpgrades;
import com.wrights.logistics.StorageNets;
import com.wrights.menu.ChestSlots;
import com.wrights.menu.RoleChestMenu;
import com.wrights.platform.Nbt;
import com.wrights.platform.Stacks;
import com.wrights.research.Research;
import com.wrights.platform.SavedBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.Nameable;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * The slots of a Dump, Storage, Supply or Request Chest. There are always six rows of them, and research decides
 * how many can be used: see {@link ChestSpace}. A row that is locked takes nothing in, from a player, a hopper, a
 * pipe or a wright, but what lies in it stays and can be taken out.
 * <p>
 * With a Stack Upgrade in its upgrade slot, every slot holds several stacks of one kind: see {@link StackUpgrades}.
 * A stack with a count that large exists only inside {@link ChestSlots}. The game cannot save, drop or carry one,
 * so the chest is no vanilla container: the world reaches it through {@link #pipes()}, which gives at most one
 * ordinary stack at a time, and the chest saves each slot as one item and a number.
 * <p>
 * A chest saved before there were upgrades, with three rows or six, loads as it was.
 */
public class RoleChestBlockEntity extends SavedBlockEntity implements MenuProvider, Nameable, net.minecraft.world.Clearable {
    public static final int SLOTS = ChestSpace.SLOTS;
    public static final String PLACER = "placer";
    /** What chests wrote before Stack Upgrades: the game's own list of stacks. Still read. */
    private static final String OLD_ITEMS = "Items";
    public static final String STORED = "Slots";
    private static final String SLOT = "Slot";
    public static final String COUNT = "Count";
    public static final String ITEM = "Item";
    public static final String UPGRADE = "Upgrade";
    private static final String NAME = "CustomName";

    /**
     * What was saved in a slot and could not be read as an item, such as an item of a mod that is no longer there:
     * kept as it was and written back unchanged, so that it is an item again when it can be read. Null for the
     * other slots. Nothing goes into such a slot and nothing comes out of it.
     */
    private final CompoundTag[] unreadable = new CompoundTag[SLOTS];
    private final ChestSlots slots = new ChestSlots(this::stacks, this::open, this::setChanged, player -> Container.stillValidBlockEntity(this, player));
    /** The upgrade slot: one Stack Upgrade or nothing. */
    private final SimpleContainer upgrades = new SimpleContainer(1) {
        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public boolean stillValid(Player player) {
            return Container.stillValidBlockEntity(RoleChestBlockEntity.this, player);
        }
    };
    /** Who placed it: whose research counts while the chest has no tag. */
    @Nullable
    private UUID placer;
    @Nullable
    private Component name;
    /** {@link #open()} as it was worked out at {@link #openAt}, so that a hopper asking slot by slot asks once a tick. */
    private boolean given;
    private int open = ChestSpace.slots(0);
    private long openAt = Long.MIN_VALUE;
    private final IItemHandler pipes = new Pipes();

    public RoleChestBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ROLE_CHEST.get(), pos, state);
        upgrades.addListener(changed -> setChanged());
    }

    /**
     * The slots themselves, for the chest's menu and for tests. A stack read from here can be larger than the game
     * allows outside the chest: never hand one on.
     */
    public ChestSlots inside() {
        return slots;
    }

    /** The upgrade slot, for the chest's menu. */
    public Container upgrades() {
        return upgrades;
    }

    /** The Stack Upgrade in the chest, or an empty stack. */
    public ItemStack upgrade() {
        return upgrades.getItem(0);
    }

    /** How many stacks every slot holds: 1, or what the Stack Upgrade in the chest gives. */
    public int stacks() {
        return StackUpgradeItem.stacks(upgrades.getItem(0));
    }

    /** What hoppers, pipes and other mods see: every slot, locked ones as slots that hold nothing more. */
    public IItemHandler pipes() {
        return pipes;
    }

    public void placedBy(UUID player) {
        placer = player;
        openAt = Long.MIN_VALUE;
        setChanged();
    }

    /** The player whose research opens the rows: the owner of the chest's tag, else whoever placed it. */
    @Nullable
    public UUID owner() {
        if (level instanceof ServerLevel server) {
            ChestTag tag = StorageNets.tagAt(server, worldPosition);
            if (tag != null) {
                return tag.owner();
            }
        }
        return placer;
    }

    /**
     * How many of the slots can be used, counted from the first: 27, 36, 45 or 54. All of them while research is
     * switched off, and while the owner is in creative mode or carries a Creative Controller.
     */
    public int open() {
        if (!(level instanceof ServerLevel server)) {
            return SLOTS;
        }
        long now = server.getGameTime();
        if (now != openAt) {
            openAt = now;
            UUID owner = owner();
            open = ChestSpace.slots(level(server.getServer(), owner, owner == null ? null : server.getServer().getPlayerList().getPlayer(owner)));
        }
        return open;
    }

    /**
     * The Chest Space level of an owner, 0 to 3.
     *
     * @param online the owner when they are in the game, else null: creative mode and a Creative Controller count
     *               only while they are
     */
    public static int level(net.minecraft.server.MinecraftServer server, @Nullable UUID owner, @Nullable ServerPlayer online) {
        if (online != null && FreeWork.of(online)) {
            return ChestSpace.LEVELS;
        }
        return ChestSpace.level(node -> Research.has(server, owner, node));
    }

    /** Whether anything may be put into that slot. */
    public boolean open(int slot) {
        return slot >= 0 && slot < open() && unreadable[slot] == null;
    }

    /** The slots that hold something the game could not read, one bit for each. */
    public long unreadable() {
        long bits = 0L;
        for (int slot = 0; slot < SLOTS; slot++) {
            if (unreadable[slot] != null) {
                bits |= 1L << slot;
            }
        }
        return bits;
    }

    /** What a comparator reads: how full the slots that can be used are, of what they hold with the upgrade. */
    public int signal() {
        int open = open();
        float fill = 0F;
        boolean any = false;
        for (int slot = 0; slot < open; slot++) {
            ItemStack stack = slots.getItem(slot);
            if (!stack.isEmpty()) {
                fill += Math.min(1F, stack.getCount() / (float) slots.limit(stack));
                any = true;
            }
        }
        return ChestSpace.signal(fill, any, open);
    }

    /** Whether the chest has anything to keep when it is broken: an item, a Stack Upgrade or a name of its own. */
    public boolean holdsAnything() {
        return !slots.isEmpty() || !upgrades.getItem(0).isEmpty() || name != null || unreadable() != 0L;
    }

    /** Whether the chest holds too much for one item, as last weighed, and what {@link #changes} was then. */
    private boolean tooMuch;
    private int weighedAt = -1;
    private int changes;

    @Override
    public void setChanged() {
        changes++;
        super.setChanged();
    }

    /** The answer of {@code weigh}, asked again only after something in the chest changed. */
    public boolean tooMuch(java.util.function.BooleanSupplier weigh) {
        if (weighedAt != changes) {
            tooMuch = weigh.getAsBoolean();
            weighedAt = changes;
        }
        return tooMuch;
    }

    /** True once the chest has given up what it held, as an item or to a command that clears it: it has nothing more to drop. */
    public boolean given() {
        return given;
    }

    /** Empties the chest without dropping anything, after its contents went into its item. */
    public void give() {
        java.util.Arrays.fill(unreadable, null);
        slots.clearContent();
        upgrades.getItems().set(0, ItemStack.EMPTY);
        name = null;
        given = true;
    }

    /** A command that replaces the block clears it first, as with any chest: then nothing is dropped. */
    @Override
    public void clearContent() {
        give();
    }

    /**
     * Everything in the chest as stacks the game can drop: each slot cut into ordinary stacks, and the upgrade.
     * The chest is empty afterwards.
     */
    public List<ItemStack> empty() {
        List<ItemStack> out = new ArrayList<>();
        for (int slot = 0; slot < SLOTS; slot++) {
            for (ItemStack part = slots.take(slot, Integer.MAX_VALUE, true); !part.isEmpty(); part = slots.take(slot, Integer.MAX_VALUE, true)) {
                out.add(part);
            }
        }
        ItemStack upgrade = upgrades.removeItemNoUpdate(0);
        if (!upgrade.isEmpty()) {
            out.add(upgrade);
        }
        setChanged();
        return out;
    }

    @Override
    public Component getName() {
        return name != null ? name : getBlockState().getBlock().getName();
    }

    @Override
    public Component getDisplayName() {
        return getName();
    }

    @Nullable
    @Override
    public Component getCustomName() {
        return name;
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new RoleChestMenu(id, inventory, this);
    }

    @Override
    protected void applyImplicitComponents(BlockEntity.DataComponentInput input) {
        super.applyImplicitComponents(input);
        name = input.get(DataComponents.CUSTOM_NAME);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        components.set(DataComponents.CUSTOM_NAME, name);
    }

    @Override
    public void removeComponentsFromTag(CompoundTag tag) {
        super.removeComponentsFromTag(tag);
        tag.remove(NAME);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ItemStack[] loaded = new ItemStack[SLOTS];
        java.util.Arrays.fill(unreadable, null);
        if (Nbt.contains(tag, STORED, Tag.TAG_LIST)) {
            ListTag list = Nbt.getList(tag, STORED, Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = Nbt.getCompound(list, i);
                int slot = Nbt.getByte(entry, SLOT) & 255;
                int count = Nbt.getInt(entry, COUNT);
                if (slot < SLOTS && count > 0) {
                    ItemStack item = Stacks.parse(registries, Nbt.getCompound(entry, ITEM)).orElse(ItemStack.EMPTY);
                    if (!item.isEmpty()) {
                        item.setCount(count);
                        loaded[slot] = item;
                    } else if (loaded[slot] == null && !Nbt.getCompound(entry, ITEM).isEmpty()) {
                        unreadable[slot] = entry.copy();
                    }
                }
            }
        } else {
            // A chest from before Stack Upgrades: the game's own list, with a count of at most a stack in each.
            ListTag list = Nbt.getList(tag, OLD_ITEMS, Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = Nbt.getCompound(list, i);
                int slot = Nbt.getByte(entry, SLOT) & 255;
                if (slot < SLOTS) {
                    loaded[slot] = Stacks.parse(registries, entry).orElse(ItemStack.EMPTY);
                    if (loaded[slot].isEmpty() && Nbt.contains(entry, "id", Tag.TAG_STRING)) {
                        // Kept in the form the chest saves now: the item as it was, and its count beside it.
                        CompoundTag kept = new CompoundTag();
                        kept.putByte(SLOT, (byte) slot);
                        kept.putInt(COUNT, Math.max(1, Nbt.getInt(entry, "count")));
                        CompoundTag item = entry.copy();
                        item.remove(SLOT);
                        kept.put(ITEM, item);
                        unreadable[slot] = kept;
                    }
                }
            }
        }
        // Set without telling anyone: loading is no change.
        upgrades.getItems().set(0, Nbt.contains(tag, UPGRADE, Tag.TAG_COMPOUND) ? Stacks.parse(registries, Nbt.getCompound(tag, UPGRADE)).orElse(ItemStack.EMPTY) : ItemStack.EMPTY);
        slots.load(loaded);
        changes++;
        placer = Nbt.hasUUID(tag, PLACER) ? Nbt.getUUID(tag, PLACER) : null;
        name = Nbt.contains(tag, NAME, Tag.TAG_STRING) ? parseCustomNameSafe(Nbt.getString(tag, NAME), registries) : null;
        openAt = Long.MIN_VALUE;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        // One item and a number for each slot: the game's own way of saving a stack stops at a count of 99.
        ListTag list = new ListTag();
        for (int slot = 0; slot < SLOTS; slot++) {
            ItemStack stack = slots.getItem(slot);
            if (!stack.isEmpty()) {
                CompoundTag entry = new CompoundTag();
                entry.putByte(SLOT, (byte) slot);
                entry.putInt(COUNT, stack.getCount());
                entry.put(ITEM, Stacks.save(stack.copyWithCount(1), registries));
                list.add(entry);
            } else if (unreadable[slot] != null) {
                list.add(unreadable[slot].copy());
            }
        }
        tag.put(STORED, list);
        if (!upgrades.getItem(0).isEmpty()) {
            tag.put(UPGRADE, Stacks.save(upgrades.getItem(0), registries));
        }
        if (placer != null) {
            Nbt.putUUID(tag, PLACER, placer);
        }
        if (name != null) {
            tag.putString(NAME, Component.Serializer.toJson(name, registries));
        }
    }

    /**
     * The chest as other blocks and other mods reach it. A slot shows all it holds, takes in up to what it holds
     * with the upgrade, and gives out at most one ordinary stack for each asking.
     */
    private final class Pipes implements IItemHandler {
        @Override
        public int getSlots() {
            return SLOTS;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return slots.getItem(slot);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (stack.isEmpty() || !open(slot)) {
                return stack;
            }
            int moved = slots.put(slot, stack, !simulate);
            return moved == 0 ? stack : stack.copyWithCount(stack.getCount() - moved);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return slots.take(slot, amount, !simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            return open(slot) ? slots.getMaxStackSize() : 0;
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return open(slot) && !com.wrights.item.RoleChestItem.filled(stack);
        }
    }
}
