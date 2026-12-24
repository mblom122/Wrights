package com.wrights.block;

import java.util.UUID;

import javax.annotation.Nullable;

import com.wrights.item.FreeWork;
import com.wrights.logistics.ChestSpace;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.StorageNets;
import com.wrights.menu.RoleChestMenu;
import com.wrights.research.Research;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

/**
 * The slots of a Dump, Storage, Supply or Request Chest. There are always six rows of them, and research decides
 * how many can be used: see {@link ChestSpace}. A row that is locked takes nothing in, from a player, a hopper, a
 * pipe or a wright, but what lies in it stays and can be taken out. A chest saved when there were only three rows
 * loads as it was, into the first three.
 */
public class RoleChestBlockEntity extends BaseContainerBlockEntity {
    public static final int SLOTS = ChestSpace.SLOTS;
    private static final String PLACER = "placer";

    private NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
    /** Who placed it: whose research counts while the chest has no tag. */
    @Nullable
    private UUID placer;
    /** {@link #open()} as it was worked out at {@link #openAt}, so that a hopper asking slot by slot asks once a tick. */
    private int open = ChestSpace.slots(0);
    private long openAt = Long.MIN_VALUE;
    private final IItemHandler pipes = new InvWrapper(this) {
        @Override
        public int getSlotLimit(int slot) {
            return open(slot) ? super.getSlotLimit(slot) : 0;
        }
    };

    public RoleChestBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ROLE_CHEST.get(), pos, state);
    }

    @Override
    public int getContainerSize() {
        return SLOTS;
    }

    /** What hoppers and pipes see: every slot, and locked ones as slots that hold nothing more. */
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
        return slot >= 0 && slot < open();
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return open(slot);
    }

    /** What a comparator reads: how full the slots that can be used are. */
    public int signal() {
        int open = open();
        float fill = 0F;
        boolean any = false;
        for (int slot = 0; slot < open; slot++) {
            ItemStack stack = items.get(slot);
            if (!stack.isEmpty()) {
                fill += stack.getCount() / (float) getMaxStackSize(stack);
                any = true;
            }
        }
        return ChestSpace.signal(fill, any, open);
    }

    @Override
    protected Component getDefaultName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    protected NonNullList<ItemStack> getItems() {
        return items;
    }

    @Override
    protected void setItems(NonNullList<ItemStack> next) {
        items = next;
    }

    @Override
    protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
        return new RoleChestMenu(id, inventory, this);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
        placer = tag.hasUUID(PLACER) ? tag.getUUID(PLACER) : null;
        openAt = Long.MIN_VALUE;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
        if (placer != null) {
            tag.putUUID(PLACER, placer);
        }
    }
}
