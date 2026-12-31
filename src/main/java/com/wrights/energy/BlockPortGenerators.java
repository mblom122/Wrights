package com.wrights.energy;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.item.PortItems;
import com.wrights.item.PortModuleItem;
import com.wrights.research.Research;
import com.wrights.platform.Levels;
import com.wrights.platform.Stacks;

/**
 * The generator modules of a Wrightport block: solar under open sky, and fuel from its fuel slot.
 * A Kinetic Charger needs to be carried, so it does nothing in a block. Modules the owner has not
 * researched do nothing, as on a personal wrightport.
 */
public final class BlockPortGenerators {
    private BlockPortGenerators() {
    }

    /** One run over {@code ticks} ticks. */
    public static void run(ServerLevel level, WrightportBlockEntity port, int ticks) {
        int slots = port.moduleSlots();
        boolean solar = false;
        boolean fuel = false;
        for (int slot = 0; slot < slots; slot++) {
            if (port.modules().getItem(slot).getItem() instanceof PortModuleItem module
                    && Research.has(level.getServer(), port.owner(), PortModuleItem.research(module.kind()))) {
                solar |= module.kind() == PortModuleItem.Kind.SOLAR;
                fuel |= module.kind() == PortModuleItem.Kind.FUEL;
            }
        }
        if (!solar && !fuel && port.burnLeft() <= 0) {
            return;
        }
        int capacity = port.energyCapacity();
        int stored = port.energyStored();
        int made = 0;
        if (solar && level.dimensionType().hasSkyLight()) {
            BlockPos top = port.getBlockPos().above(2);
            made += GeneratorMath.solar(WrightsConfig.solarEnergy(), ticks, Levels.isDay(level), level.canSeeSky(top), level.isRaining(),
                    capacity - stored);
        }
        if (fuel) {
            made += burn(port, ticks, capacity - stored - made, com.wrights.power.HotterBurn.level(level.getServer(), port.owner()));
        }
        if (made > 0) {
            port.refundEnergy(made);
        }
    }

    /** {@code level}: the owner's Hotter Burn research, 0 to 3. */
    private static int burn(WrightportBlockEntity port, int ticks, int room, int level) {
        ItemStack stack = port.modules().getItem(PortItems.FUEL);
        boolean usable = PortItems.isFuel(stack);
        int burnTime = usable ? com.wrights.power.HotterBurn.moduleBurnTime(Stacks.burnTime(stack, RecipeType.SMELTING), level) : 0;
        GeneratorMath.Burned burned = GeneratorMath.burn(port.burnLeft(), usable ? stack.getCount() : 0, burnTime,
                com.wrights.power.HotterBurn.moduleRate(level), ticks, Math.max(0, room));
        if (burned.lit() > 0) {
            ItemStack left = Stacks.leftover(stack);
            ItemStack next = stack.copy();
            next.shrink(burned.lit());
            // A lava bucket leaves its bucket in the slot, to be taken out like fuel.
            port.modules().setItem(PortItems.FUEL, next.isEmpty() ? left : next);
        }
        int total = burned.lit() > 0 ? burnTime : port.burnTotal();
        port.setBurn(burned.left(), burned.left() > 0 ? total : 0);
        return burned.gain();
    }
}
