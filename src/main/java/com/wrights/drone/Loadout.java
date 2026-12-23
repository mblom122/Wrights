package com.wrights.drone;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The part fitted in each {@link PartSlot} of one wright. The chassis is always there, Scout through Apex; the rotor,
 * fabricator and core slots hold a part up to the chassis tier, or are {@link #EMPTY} while the wright is put together
 * in the hangar. Only a {@link #complete} wright leaves its port for work.
 * <p>
 * The rotor slot holds up to four rotors ({@link #rotors}), all of the {@link #rotor} tier; each one goes in and
 * comes out on its own, and the wright is only {@link #complete} with all four.
 * <p>
 * Wrights saved before the chassis existed (no chassis field) load with Scout parts in their empty slots (the old
 * Basic tier 0) and a chassis of their highest part tier.
 */
public record Loadout(int rotor, int fabricator, int core, int chassis, int rotors) {
    /** Rotors on a whole wright. */
    public static final int ROTORS = 4;
    /** A new wright: all Scout. Stored as no component on the item. */
    public static final Loadout SCOUT = new Loadout(WrightTier.SCOUT, WrightTier.SCOUT, WrightTier.SCOUT, WrightTier.SCOUT);
    /** Tier of a slot with no part in it. */
    public static final int EMPTY = 0;
    /** A bare Scout chassis, as a wright is started in the hangar. */
    public static final Loadout FRAME = new Loadout(EMPTY, EMPTY, EMPTY, WrightTier.SCOUT);
    /** Chassis value of a wright saved before the chassis existed. */
    private static final int LEGACY = 0;

    public static final Codec<Loadout> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("rotor", WrightTier.SCOUT).forGetter(Loadout::rotor),
            Codec.INT.optionalFieldOf("fabricator", WrightTier.SCOUT).forGetter(Loadout::fabricator),
            Codec.INT.optionalFieldOf("core", WrightTier.SCOUT).forGetter(Loadout::core),
            Codec.INT.optionalFieldOf("chassis", LEGACY).forGetter(Loadout::chassis),
            Codec.INT.optionalFieldOf("rotors", ROTORS).forGetter(Loadout::rotors)
    ).apply(instance, Loadout::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, Loadout> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Loadout::rotor,
            ByteBufCodecs.VAR_INT, Loadout::fabricator,
            ByteBufCodecs.VAR_INT, Loadout::core,
            ByteBufCodecs.VAR_INT, Loadout::chassis,
            ByteBufCodecs.VAR_INT, Loadout::rotors,
            Loadout::new);

    public Loadout {
        if (chassis <= LEGACY) {
            // Saved before the chassis: empty slots were the Basic tier, now Scout.
            rotor = Math.max(WrightTier.SCOUT, rotor);
            fabricator = Math.max(WrightTier.SCOUT, fabricator);
            core = Math.max(WrightTier.SCOUT, core);
        }
        rotor = part(rotor);
        fabricator = part(fabricator);
        core = part(core);
        chassis = Math.max(Math.clamp(chassis, WrightTier.SCOUT, WrightTier.APEX), Math.max(rotor, Math.max(fabricator, core)));
        rotors = rotor < WrightTier.SCOUT ? 0 : Math.clamp(rotors, 1, ROTORS);
        if (rotors == 0) {
            rotor = EMPTY;
        }
    }

    /** All four rotors when there is a rotor tier. */
    public Loadout(int rotor, int fabricator, int core, int chassis) {
        this(rotor, fabricator, core, chassis, ROTORS);
    }

    /** Parts on the lowest chassis that takes them. */
    public Loadout(int rotor, int fabricator, int core) {
        this(rotor, fabricator, core, WrightTier.SCOUT);
    }

    /** Upgrade a saved pre-chassis unit, where tier zero was a fitted Basic part. */
    public static Loadout legacy(int rotor, int fabricator, int core) {
        return new Loadout(rotor, fabricator, core, LEGACY);
    }

    private static int part(int tier) {
        return tier < WrightTier.SCOUT ? EMPTY : Math.min(tier, WrightTier.APEX);
    }

    /** The tier of the worst part: a full Ranger wright is 2, one with an empty slot or a rotor missing 0. */
    public int lowest() {
        return rotors < ROTORS ? EMPTY : Math.min(Math.min(rotor, fabricator), Math.min(core, chassis));
    }

    public int tier(PartSlot slot) {
        return switch (slot) {
            case ROTOR -> rotor;
            case FABRICATOR -> fabricator;
            case CORE -> core;
            case CHASSIS -> chassis;
        };
    }

    /** This loadout with {@code slot} at {@code tier}; check {@link #allows} first, or the chassis is raised to fit. */
    public Loadout with(PartSlot slot, int tier) {
        return switch (slot) {
            // A new rotor tier replaces the rotors that are on; into an empty slot goes one.
            case ROTOR -> new Loadout(tier, fabricator, core, chassis, rotors == 0 ? 1 : rotors);
            case FABRICATOR -> new Loadout(rotor, tier, core, chassis, rotors);
            case CORE -> new Loadout(rotor, fabricator, tier, chassis, rotors);
            case CHASSIS -> new Loadout(rotor, fabricator, core, tier, rotors);
        };
    }

    /** This loadout with {@code count} rotors of the {@code tier}; 0 empties the rotor slot. */
    public Loadout withRotors(int tier, int count) {
        return new Loadout(count <= 0 ? EMPTY : tier, fabricator, core, chassis, count);
    }

    /** Parts of {@code slot} on the wright: the rotors counted one by one, one of anything else that is fitted. */
    public int count(PartSlot slot) {
        if (slot == PartSlot.ROTOR) {
            return rotors;
        }
        return has(slot) ? 1 : 0;
    }

    /**
     * Part items of {@code slot} it takes to fit the {@code tier}: one into a free place (a rotor of the tier already
     * on, or an empty slot), otherwise as many as are on now, since they are all swapped.
     */
    public int needFor(PartSlot slot, int tier) {
        if (slot == PartSlot.ROTOR) {
            return rotors == 0 || (tier == rotor && rotors < ROTORS) ? 1 : rotors;
        }
        return 1;
    }

    /** Part items of {@code slot} handed back when the {@code tier} is fitted. */
    public int backFor(PartSlot slot, int tier) {
        if (slot == PartSlot.ROTOR) {
            return tier == rotor ? 0 : rotors;
        }
        return count(slot);
    }

    /** {@code slot} after one {@code tier} part is fitted the way {@link #needFor} counts it. */
    public Loadout fit(PartSlot slot, int tier) {
        if (slot == PartSlot.ROTOR && tier == rotor && rotors > 0) {
            return withRotors(tier, Math.min(ROTORS, rotors + 1));
        }
        return with(slot, tier);
    }

    /** True when fitting {@code tier} to {@code slot} would change nothing: the same part, and no rotor place free for it. */
    public boolean full(PartSlot slot, int tier) {
        return tier(slot) == tier && (slot != PartSlot.ROTOR || rotors >= ROTORS);
    }

    /** Whether {@code slot} may take a part of {@code tier}: parts up to the chassis, a chassis down to the parts. */
    public boolean allows(PartSlot slot, int tier) {
        if (tier < WrightTier.SCOUT || tier > WrightTier.APEX) {
            return false;
        }
        return slot == PartSlot.CHASSIS ? tier >= topPart() : tier <= chassis;
    }

    /** Whether {@code slot} holds a part. The chassis always does. */
    public boolean has(PartSlot slot) {
        return tier(slot) >= WrightTier.SCOUT;
    }

    /** All of rotor, fabricator and core fitted: only then may the wright fly out to work. */
    public boolean complete() {
        return rotors >= ROTORS && fabricator >= WrightTier.SCOUT && core >= WrightTier.SCOUT;
    }

    /** Highest tier among rotor, fabricator and core. */
    public int topPart() {
        return Math.max(rotor, Math.max(fabricator, core));
    }

    /** Highest tier fitted in any slot (the chassis, which is never below its parts). */
    public int topTier() {
        return chassis;
    }

    /** Percent of the configured block cost this wright pays. */
    public int energyPercent() {
        return WrightTier.energyPercent(rotor, fabricator, core);
    }

    /** All Scout, as a new wright comes. */
    public boolean isStock() {
        return equals(SCOUT);
    }

    public boolean isMax() {
        for (PartSlot slot : PartSlot.values()) {
            if (tier(slot) < WrightTier.APEX || count(slot) < (slot == PartSlot.ROTOR ? ROTORS : 1)) {
                return false;
            }
        }
        return true;
    }
}
