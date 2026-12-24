package com.wrights.drone;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.wrights.item.ModDataComponents;

/**
 * What is in a wright's {@link ModuleSlot}s. It is a component on the wright's item, left out when all are empty so that such
 * wrights stack, and with the rest of the item it is in {@link Swarm.Unit#extra} while the wright is in a port.
 * An item that cannot be read, as from a mod that is gone, leaves its own slot empty and no other.
 */
public record WrightModules(ItemStack mining, ItemStack tool, ItemStack work) {
    public static final WrightModules NONE = new WrightModules(ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY);

    public static final Codec<WrightModules> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            saved(ModuleSlot.MINING), saved(ModuleSlot.TOOL), saved(ModuleSlot.WORK)
    ).apply(instance, (mining, tool, work) -> new WrightModules(mining.orElse(ItemStack.EMPTY), tool.orElse(ItemStack.EMPTY), work.orElse(ItemStack.EMPTY))));

    public static final StreamCodec<RegistryFriendlyByteBuf, WrightModules> STREAM_CODEC = StreamCodec.composite(
            ItemStack.OPTIONAL_STREAM_CODEC, WrightModules::mining,
            ItemStack.OPTIONAL_STREAM_CODEC, WrightModules::tool,
            ItemStack.OPTIONAL_STREAM_CODEC, WrightModules::work,
            WrightModules::new);

    private static RecordCodecBuilder<WrightModules, Optional<ItemStack>> saved(ModuleSlot slot) {
        MapCodec<Optional<ItemStack>> field = ItemStack.SINGLE_ITEM_CODEC.lenientOptionalFieldOf(slot.id());
        return field.forGetter(modules -> Optional.of(modules.in(slot)).filter(stack -> !stack.isEmpty()));
    }

    public WrightModules {
        mining = mining.copyWithCount(1);
        tool = tool.copyWithCount(1);
        work = work.copyWithCount(1);
    }

    public static WrightModules of(ItemStack wright) {
        return wright.getOrDefault(ModDataComponents.WRIGHT_MODULES.get(), NONE);
    }

    public static WrightModules of(Swarm.Unit unit) {
        return of(unit.extra());
    }

    public static WrightModules of(DataComponentPatch extra) {
        Optional<? extends WrightModules> modules = extra.get(ModDataComponents.WRIGHT_MODULES.get());
        return modules != null && modules.isPresent() ? modules.get() : NONE;
    }

    /** The same item with these modules. */
    public void write(ItemStack wright) {
        if (isEmpty()) {
            wright.remove(ModDataComponents.WRIGHT_MODULES.get());
        } else {
            wright.set(ModDataComponents.WRIGHT_MODULES.get(), this);
        }
    }

    /** The other components of a wright's item, with these modules. */
    public DataComponentPatch in(DataComponentPatch extra) {
        PatchedDataComponentMap map = PatchedDataComponentMap.fromPatch(DataComponentMap.EMPTY, extra);
        if (isEmpty()) {
            map.remove(ModDataComponents.WRIGHT_MODULES.get());
        } else {
            map.set(ModDataComponents.WRIGHT_MODULES.get(), this);
        }
        return map.asPatch();
    }

    /** What is in that slot. Not to be changed. */
    public ItemStack in(ModuleSlot slot) {
        return switch (slot) {
            case MINING -> mining;
            case TOOL -> tool;
            case WORK -> work;
        };
    }

    public WrightModules with(ModuleSlot slot, ItemStack stack) {
        return new WrightModules(slot == ModuleSlot.MINING ? stack : mining, slot == ModuleSlot.TOOL ? stack : tool, slot == ModuleSlot.WORK ? stack : work);
    }

    public boolean has(ModuleSlot slot) {
        return !in(slot).isEmpty();
    }

    public boolean has(Item module) {
        return mining.is(module) || tool.is(module) || work.is(module);
    }

    public boolean isEmpty() {
        return mining.isEmpty() && tool.isEmpty() && work.isEmpty();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof WrightModules modules && ItemStack.matches(mining, modules.mining) && ItemStack.matches(tool, modules.tool)
                && ItemStack.matches(work, modules.work);
    }

    @Override
    public int hashCode() {
        return 31 * (31 * ItemStack.hashItemAndComponents(mining) + ItemStack.hashItemAndComponents(tool)) + ItemStack.hashItemAndComponents(work);
    }
}
