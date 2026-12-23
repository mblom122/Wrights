package com.wrights.drone;

import java.util.List;
import java.util.Locale;

import com.mojang.serialization.Codec;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;

import net.neoforged.neoforge.registries.DeferredItem;

import com.wrights.item.ModItems;
import com.wrights.item.WrightPartItem;

/**
 * A place on a wright that holds one part, Scout through Apex. The chassis is the wright's frame; the other parts
 * may not be of a higher tier than it, and may be taken out (tier {@link Loadout#EMPTY}).
 */
public enum PartSlot implements StringRepresentable {
    ROTOR,
    FABRICATOR,
    CORE,
    CHASSIS;

    /** Order to raise parts in: the chassis first, so the parts after it may go higher. */
    public static final List<PartSlot> UPGRADE_ORDER = List.of(CHASSIS, ROTOR, FABRICATOR, CORE);
    /** How many of each part one wright is built from: four rotors, one of the rest. */
    public int perWright() {
        return this == ROTOR ? 4 : 1;
    }

    public static final Codec<PartSlot> CODEC = StringRepresentable.fromEnum(PartSlot::values);

    private final String id = name().toLowerCase(Locale.ROOT);

    @Override
    public String getSerializedName() {
        return id;
    }

    /** The part item of this slot at {@code tier}, or null for an empty slot (below Scout). */
    @org.jetbrains.annotations.Nullable
    public Item item(int tier) {
        if (tier < WrightTier.SCOUT) {
            return null;
        }
        return parts().get(Math.min(tier, WrightTier.APEX) - WrightTier.SCOUT).get();
    }

    /** This slot's part items, Scout first. */
    public List<DeferredItem<WrightPartItem>> parts() {
        return switch (this) {
            case ROTOR -> ModItems.ROTORS;
            case FABRICATOR -> ModItems.FABRICATORS;
            case CORE -> ModItems.CORES;
            case CHASSIS -> ModItems.CHASSIS;
        };
    }

    /** "Rotor Assembly", "Fabricator Head", "Power Core", "Chassis". */
    public String nameKey() {
        return "part.wrights." + id;
    }

    /** Name of the part while it sits on a wright: an upgrade kit has become the wright's chassis. */
    public String onWrightKey(int tier) {
        return this == CHASSIS && tier > WrightTier.SCOUT ? "part.wrights.chassis_mk" + Math.min(tier, WrightTier.APEX) : fittedKey(tier);
    }

    /** "Scout Rotor Assembly" for {@code tier}; "Empty" below Scout. */
    public String fittedKey(int tier) {
        if (tier < WrightTier.SCOUT) {
            return "part.wrights.empty";
        }
        return "item.wrights." + id + "_mk" + Math.min(tier, WrightTier.APEX);
    }
}
