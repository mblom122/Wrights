package com.wrights.menu;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.items.SlotItemHandler;

import com.wrights.power.ChargeSlot;
import com.wrights.power.SolarPanelBlock;
import com.wrights.power.SolarPanelBlockEntity;
import com.wrights.power.SolarTier;

/** The window of a Solar Panel: what the sky gives it, what it holds, and a slot to charge an item in. */
public class SolarPanelMenu extends GeneratorMenu {
    public static final int HEIGHT = 157;
    public static final int STATUS_Y = 24;
    public static final int POWER_Y = 46;
    public static final int CHARGE_Y = 46;
    public static final int INV_Y = 73;
    public static final int PLAYER_INV_START = 1;

    private final ContainerData data;

    /** Client side: it is known only by what the server sends. */
    public SolarPanelMenu(int id, Inventory inventory) {
        this(id, inventory, new ChargeSlot(() -> {
        }), new SimpleContainerData(SolarPanelBlockEntity.DATA_COUNT), null);
    }

    /** Server side. */
    public SolarPanelMenu(int id, Inventory inventory, SolarPanelBlockEntity panel) {
        this(id, inventory, panel.charging(), panel.data(), panel);
    }

    private SolarPanelMenu(int id, Inventory inventory, ChargeSlot charging, ContainerData data, @Nullable SolarPanelBlockEntity panel) {
        super(ModMenus.SOLAR_PANEL.get(), id, panel);
        this.data = data;
        addSlot(new SlotItemHandler(charging, 0, RIGHT_X, CHARGE_Y));
        addInventory(inventory, INV_Y);
        addDataSlots(data);
    }

    @Override
    public int energy() {
        return (data.get(SolarPanelBlockEntity.DATA_ENERGY_HIGH) & 0xFFFF) << 15 | data.get(SolarPanelBlockEntity.DATA_ENERGY_LOW) & 0x7FFF;
    }

    public SolarTier tier() {
        SolarTier[] all = SolarTier.values();
        return all[Math.clamp(data.get(SolarPanelBlockEntity.DATA_TIER), 0, all.length - 1)];
    }

    /** What it does now. */
    public SolarPanelBlock.State state() {
        SolarPanelBlock.State[] all = SolarPanelBlock.State.values();
        return all[Math.clamp(data.get(SolarPanelBlockEntity.DATA_STATE), 0, all.length - 1)];
    }

    @Override
    public Slot chargeSlot() {
        return slots.get(0);
    }
}
