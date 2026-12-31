package com.wrights.power;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import com.wrights.WrightsConfig;
import com.wrights.block.ModBlockEntities;
import com.wrights.item.PortItems;
import com.wrights.menu.CoalGeneratorMenu;
import com.wrights.platform.Nbt;
import com.wrights.platform.SavedBlockEntity;
import com.wrights.platform.KeptItems;

/** A Coal Generator: one fuel slot, the fuel that burns now, a slot to charge an item in, what it holds, and the player whose research it burns with. */
public class CoalGeneratorBlockEntity extends SavedBlockEntity implements MenuProvider, PowerSource {
    /** What it does, for its window. */
    public enum State {
        BURNING, NO_FUEL, FULL, OFF
    }

    public static final int DATA_ENERGY_LOW = 0;
    public static final int DATA_ENERGY_HIGH = 1;
    /** How much of the burning fuel is left, in thousandths. */
    public static final int DATA_BURN = 2;
    public static final int DATA_LEVEL = 3;
    public static final int DATA_STATE = 4;
    public static final int DATA_COUNT = 5;
    /** Ticks the fire stays lit after it last made power, so a full buffer that is emptied in sips does not make it flicker. */
    static final int GLOWS = 10;
    private static final String OWNER = "Owner";
    private static final String ENERGY = "Energy";
    private static final String FUEL = "Fuel";
    private static final String BURN_LEFT = "BurnLeft";
    private static final String BURN_TOTAL = "BurnTotal";

    @Nullable
    private UUID owner;
    private final PowerBuffer buffer = new PowerBuffer(this, WrightsConfig::coalGeneratorCapacity);
    private final ItemStackHandler fuel = new KeptItems(1) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return PortItems.isFuel(stack);
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    private final ChargeSlot charging = new ChargeSlot(this::setChanged);
    private final IItemHandler pipes = new Pipes();
    /** Forge Energy the fuel that burns now still holds, and what it held when it was lit. */
    private int burnLeft;
    private int burnTotal;
    /** The owner's research, looked up now and then. -1 until the first look. */
    private int level = -1;
    private long glowsUntil = Long.MIN_VALUE;
    private State state = State.NO_FUEL;

    public CoalGeneratorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COAL_GENERATOR.get(), pos, state);
    }

    @Nullable
    public UUID owner() {
        return owner;
    }

    /** One placed by a machine or a command works for the first player to use it. */
    public void claim(Player player) {
        if (owner == null) {
            owner = player.getUUID();
            level = -1;
            setChanged();
        }
    }

    @Override
    public PowerBuffer buffer() {
        return buffer;
    }

    /** The fuel slot as the window sees it. */
    public ItemStackHandler fuel() {
        return fuel;
    }

    /** The slot an item is charged in. Hoppers and pipes do not see it. */
    public ChargeSlot charging() {
        return charging;
    }

    /** What hoppers and pipes see, from every side: fuel goes in, and only what is left of burnt fuel comes out, such as a bucket. */
    public IItemHandler pipes() {
        return pipes;
    }

    /** The owner's Hotter Burn research as last looked up, 0 to 3. */
    public int level() {
        return Math.max(0, level);
    }

    public State state() {
        return state;
    }

    /** Forge Energy the burning fuel still holds. */
    public int burnLeft() {
        return burnLeft;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, CoalGeneratorBlockEntity generator) {
        generator.tick(level, pos, state);
    }

    private void tick(Level world, BlockPos pos, BlockState blockState) {
        long now = world.getGameTime();
        if (level < 0 || (now + pos.asLong()) % 20 == 0) {
            level = HotterBurn.level(world.getServer(), owner);
        }
        int perTick = WrightsConfig.coalGeneratorPerTick(level);
        ItemStack stack = fuel.getStackInSlot(0);
        boolean usable = PortItems.isFuel(stack);
        int fuelEnergy = usable ? CoalBurn.fuelEnergy(stack.getBurnTime(RecipeType.SMELTING), WrightsConfig.coalGeneratorPerCoal(level)) : 0;
        CoalBurn.Step step = CoalBurn.tick(burnLeft, usable ? stack.getCount() : 0, fuelEnergy, perTick, buffer.room());
        if (step.lit()) {
            light(world, pos, stack);
            burnTotal = fuelEnergy;
        }
        if (step.left() != burnLeft || step.lit()) {
            burnLeft = step.left();
            setChanged();
        }
        buffer.add(step.made());
        if (step.made() > 0) {
            glowsUntil = now + GLOWS;
        }
        state = perTick <= 0 ? State.OFF : step.made() > 0 ? State.BURNING : burnLeft > 0 || usable ? State.FULL : State.NO_FUEL;
        charging.charge(buffer);
        PowerShare.tick(world, pos, buffer);
        boolean lit = now < glowsUntil;
        if (blockState.getValue(CoalGeneratorBlock.LIT) != lit || blockState.getValue(CoalGeneratorBlock.LEVEL) != level) {
            world.setBlock(pos, blockState.setValue(CoalGeneratorBlock.LIT, lit).setValue(CoalGeneratorBlock.LEVEL, level), Block.UPDATE_CLIENTS);
        }
    }

    /** Takes one fuel item out of the slot. What it leaves, as a lava bucket its bucket, stays in the slot or drops beside a full one. */
    private void light(Level world, BlockPos pos, ItemStack stack) {
        ItemStack left = stack.hasCraftingRemainingItem() ? stack.getCraftingRemainingItem() : ItemStack.EMPTY;
        ItemStack next = stack.copy();
        next.shrink(1);
        if (next.isEmpty()) {
            fuel.setStackInSlot(0, left);
        } else {
            fuel.setStackInSlot(0, next);
            if (!left.isEmpty()) {
                Containers.dropItemStack(world, pos.getX(), pos.getY() + 1, pos.getZ(), left);
            }
        }
        world.updateNeighbourForOutputSignal(pos, getBlockState().getBlock());
    }

    /** What its window is told. */
    public ContainerData data() {
        return new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case DATA_ENERGY_LOW -> buffer.getEnergyStored() & 0x7FFF;
                    case DATA_ENERGY_HIGH -> buffer.getEnergyStored() >> 15;
                    case DATA_BURN -> burnTotal <= 0 ? 0 : (int) Math.clamp((long) burnLeft * 1000 / burnTotal, 0, 1000);
                    case DATA_LEVEL -> level();
                    case DATA_STATE -> state.ordinal();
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
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) {
            Nbt.putUUID(tag, OWNER, owner);
        }
        tag.putInt(ENERGY, buffer.getEnergyStored());
        tag.put(FUEL, fuel.serializeNBT(registries));
        tag.putInt(BURN_LEFT, burnLeft);
        tag.putInt(BURN_TOTAL, burnTotal);
        charging.save(tag, ChargeSlot.KEY, registries);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = Nbt.hasUUID(tag, OWNER) ? Nbt.getUUID(tag, OWNER) : null;
        buffer.set(Nbt.getInt(tag, ENERGY));
        if (tag.contains(FUEL)) {
            fuel.deserializeNBT(registries, Nbt.getCompound(tag, FUEL));
        }
        burnLeft = Math.max(0, Nbt.getInt(tag, BURN_LEFT));
        burnTotal = Math.max(burnLeft, Nbt.getInt(tag, BURN_TOTAL));
        charging.load(tag, ChargeSlot.KEY, registries);
        level = -1;
    }

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new CoalGeneratorMenu(id, inventory, this);
    }

    /** The fuel slot for hoppers and pipes. */
    private final class Pipes implements IItemHandler {
        @Override
        public int getSlots() {
            return 1;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return fuel.getStackInSlot(slot);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return fuel.insertItem(slot, stack, simulate);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return PortItems.isFuel(fuel.getStackInSlot(slot)) ? ItemStack.EMPTY : fuel.extractItem(slot, amount, simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            return fuel.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return fuel.isItemValid(slot, stack);
        }
    }
}
