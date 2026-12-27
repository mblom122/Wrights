package com.wrights.menu;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

import com.wrights.power.ChargeSlot;
import com.wrights.power.CrystalFuel;
import com.wrights.power.CrystalGeneratorBlockEntity;
import com.wrights.power.MachineSlot;

/**
 * The window of a Crystal Generator: a slot for amethyst or Resonance Crystals, one for its Overdrive Core and one to charge an
 * item in. Laid out as the Coal Generator's.
 */
public class CrystalGeneratorMenu extends GeneratorMenu {
    public static final int CORE_Y = CoalGeneratorMenu.FUEL_Y;
    public static final int PLAYER_INV_START = 3;

    private final ContainerData data;

    /** Client side: it is known only by what the server sends. */
    public CrystalGeneratorMenu(int id, Inventory inventory) {
        this(id, inventory, new ItemStackHandler(1) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return CrystalFuel.is(stack);
            }
        }, new ChargeSlot(() -> {
        }), new MachineSlot(CrystalGeneratorBlockEntity::isCore, () -> {
        }), new SimpleContainerData(CrystalGeneratorBlockEntity.DATA_COUNT), null);
    }

    /** Server side. */
    public CrystalGeneratorMenu(int id, Inventory inventory, CrystalGeneratorBlockEntity generator) {
        this(id, inventory, generator.fuel(), generator.charging(), generator.coreSlot(), generator.data(), generator);
    }

    private CrystalGeneratorMenu(int id, Inventory inventory, IItemHandler fuel, ChargeSlot charging, MachineSlot core, ContainerData data, @Nullable CrystalGeneratorBlockEntity generator) {
        super(ModMenus.CRYSTAL_GENERATOR.get(), id, generator);
        this.data = data;
        addSlot(new SlotItemHandler(fuel, 0, CoalGeneratorMenu.FUEL_X, CoalGeneratorMenu.FUEL_Y));
        addSlot(new SlotItemHandler(charging, 0, RIGHT_X, CoalGeneratorMenu.CHARGE_Y));
        addSlot(new SlotItemHandler(core, 0, RIGHT_X, CORE_Y));
        addInventory(inventory, CoalGeneratorMenu.INV_Y);
        addDataSlots(data);
    }

    @Override
    public int energy() {
        return (data.get(CrystalGeneratorBlockEntity.DATA_ENERGY_HIGH) & 0xFFFF) << 15 | data.get(CrystalGeneratorBlockEntity.DATA_ENERGY_LOW) & 0x7FFF;
    }

    /** How much of the burning fuel is left, 0 to 1. */
    public float burn() {
        return Math.clamp(data.get(CrystalGeneratorBlockEntity.DATA_BURN), 0, 1000) / 1000.0F;
    }

    /** Its level of Resonance Overdrive, 0 to 3. */
    public int level() {
        return com.wrights.power.CrystalLevels.level(data.get(CrystalGeneratorBlockEntity.DATA_LEVEL));
    }

    public boolean overdrive() {
        return level() > 0;
    }

    /** The fuel that burns now. Null when none does. */
    @Nullable
    public CrystalFuel.Kind burning() {
        return CrystalFuel.Kind.byNumber(data.get(CrystalGeneratorBlockEntity.DATA_FUEL));
    }

    /** Whole seconds the burning fuel has left at full speed. */
    public int seconds() {
        return Math.max(0, data.get(CrystalGeneratorBlockEntity.DATA_SECONDS));
    }

    /** Whether an Overdrive Core is fitted. */
    public boolean core() {
        return (data.get(CrystalGeneratorBlockEntity.DATA_FLAGS) & CrystalGeneratorBlockEntity.FLAG_CORE) != 0;
    }

    /** Whether the owner has Resonance Overdrive III and the generator has no Overdrive Core, so it stays at level II. */
    public boolean coreMissing() {
        int flags = data.get(CrystalGeneratorBlockEntity.DATA_FLAGS);
        return (flags & CrystalGeneratorBlockEntity.FLAG_THIRD) != 0 && (flags & CrystalGeneratorBlockEntity.FLAG_CORE) == 0;
    }

    public CrystalGeneratorBlockEntity.State state() {
        CrystalGeneratorBlockEntity.State[] all = CrystalGeneratorBlockEntity.State.values();
        return all[Math.clamp(data.get(CrystalGeneratorBlockEntity.DATA_STATE), 0, all.length - 1)];
    }

    public Slot fuelSlot() {
        return slots.get(0);
    }

    @Override
    public Slot chargeSlot() {
        return slots.get(1);
    }

    public Slot coreSlot() {
        return slots.get(2);
    }

    @Override
    protected Slot slotFor(ItemStack stack) {
        return CrystalGeneratorBlockEntity.isCore(stack) ? coreSlot() : CrystalFuel.is(stack) ? fuelSlot() : null;
    }
}
