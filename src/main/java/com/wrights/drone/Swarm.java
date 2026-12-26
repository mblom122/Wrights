package com.wrights.drone;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsConfig;
import com.wrights.item.ModDataComponents;
import com.wrights.item.WrightItem;

/**
 * The wrights stored in one wrightport. Each {@link Unit} keeps its fitted parts and its name.
 * <p>
 * {@code bays} is how many wrights the port this swarm was read from may hold; 0 means the
 * server-wide limit. It comes from the port's tier, is never saved, and two swarms that differ
 * only in it are equal.
 */
public record Swarm(List<Unit> units, int assign, int bays) {
    /** Hangar grid size (5×2). Config may not raise the port above this without a larger UI. */
    public static final int HANGAR_SLOTS = 10;

    /** How many wrights any wrightport may hold. Comes from the server config, capped by the hangar. */
    public static int capacity() {
        return Math.min(HANGAR_SLOTS, WrightsConfig.maxWrightsCarried());
    }
    public static final Swarm EMPTY = new Swarm(List.of(), 1);

    public Swarm(List<Unit> units, int assign) {
        this(units, assign, 0);
    }

    /** How many wrights the port this swarm came from may hold: its tier's bays, within the server-wide limit. */
    public int slots() {
        return bays > 0 ? Math.min(bays, capacity()) : capacity();
    }

    /** Free bays. Never negative, even for a port that holds more than its tier now allows. */
    public int room() {
        return Math.max(0, slots() - units.size());
    }

    /** The same wrights, held to that many bays. */
    public Swarm withBays(int bays) {
        return this.bays == bays ? this : new Swarm(units, assign, bays);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Swarm swarm && assign == swarm.assign && units.equals(swarm.units);
    }

    @Override
    public int hashCode() {
        return 31 * units.hashCode() + assign;
    }

    /** @param extra all else its item carried, which it gets back when it is an item again */
    public record Unit(UUID id, Loadout parts, String name, DataComponentPatch extra) {
        public Unit {
            name = cleanName(name);
            parts = parts == null ? Loadout.SCOUT : parts;
            extra = extra == null ? DataComponentPatch.EMPTY : extra;
        }

        public Unit(UUID id, Loadout parts, String name) {
            this(id, parts, name, DataComponentPatch.EMPTY);
        }

        public int rotor() {
            return parts.rotor();
        }

        public int fabricator() {
            return parts.fabricator();
        }

        public int core() {
            return parts.core();
        }

        public Component title(int number) {
            if (name == null || name.isBlank()) {
                String given = com.wrights.crew.WrightNames.of(id);
                return given.isEmpty() ? Component.translatable("screen.wrights.drone_name", number) : Component.translatable("screen.wrights.drone_named", given);
            }
            return Component.translatable("screen.wrights.drone_named", name);
        }
    }

    public static String cleanName(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.replace("§", "").replaceAll("[\\p{Cntrl}]", "").trim();
        if (text.length() > 32) {
            text = text.substring(0, 32).trim();
        }
        return text;
    }

    /**
     * Reads {@code speed}/{@code power} from units saved before parts; writes only {@code parts}. An {@code extra} that cannot
     * be read, as from a mod that is gone, is left out rather than losing the wright.
     */
    public static final Codec<Unit> UNIT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Unit::id),
            Loadout.CODEC.optionalFieldOf("parts").forGetter(unit -> Optional.of(unit.parts())),
            Codec.INT.optionalFieldOf("speed").forGetter(unit -> Optional.empty()),
            Codec.INT.optionalFieldOf("power").forGetter(unit -> Optional.empty()),
            Codec.STRING.optionalFieldOf("name", "").forGetter(Unit::name),
            DataComponentPatch.CODEC.lenientOptionalFieldOf("extra", DataComponentPatch.EMPTY).forGetter(Unit::extra)
    ).apply(instance, (id, parts, speed, power, name, extra) -> new Unit(id,
            parts.orElseGet(() -> Loadout.legacy(speed.orElse(WrightTier.BASIC), power.orElse(WrightTier.BASIC), WrightTier.BASIC)), name, extra)));

    public static final Codec<Swarm> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UNIT_CODEC.listOf().optionalFieldOf("units", List.of()).forGetter(Swarm::units),
            Codec.INT.optionalFieldOf("assign", 1).forGetter(Swarm::assign)
    ).apply(instance, (units, assign) -> new Swarm(units, assign)));

    public static final StreamCodec<RegistryFriendlyByteBuf, Swarm> STREAM_CODEC = ByteBufCodecs.fromCodecWithRegistries(CODEC);

    /** Saves what a wright carries besides its parts and name, for one that is out when its port goes. Nothing when there is none. */
    public static void writeExtra(CompoundTag tag, String key, DataComponentPatch extra, HolderLookup.Provider registries) {
        if (!extra.isEmpty()) {
            DataComponentPatch.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), extra).result().ifPresent(saved -> tag.put(key, saved));
        }
    }

    public static DataComponentPatch readExtra(CompoundTag tag, String key, HolderLookup.Provider registries) {
        return tag.contains(key) ? DataComponentPatch.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.get(key)).result().orElse(DataComponentPatch.EMPTY)
                : DataComponentPatch.EMPTY;
    }

    /** The wrights in this port stack. A personal wrightport gets the bays its Wright Bay Upgrades give. */
    public static Swarm from(ItemStack stack) {
        if (stack.isEmpty()) {
            return EMPTY;
        }
        Swarm swarm = stack.get(ModDataComponents.SWARM.get());
        if (swarm == null) {
            swarm = EMPTY;
        }
        if (stack.getItem() instanceof com.wrights.item.PersonalWrightportItem) {
            return swarm.withBays(com.wrights.item.PortUpgrades.bays(com.wrights.item.PortUpgrades.count(stack, com.wrights.item.PortUpgrades.Kind.BAYS)));
        }
        return swarm;
    }

    public static void write(ItemStack stack, Swarm swarm) {
        // The bay count belongs to the port, not to the saved wrights.
        stack.set(ModDataComponents.SWARM.get(), swarm.withBays(0));
    }

    public int assignCount() {
        if (units.isEmpty()) {
            return 0;
        }
        return Mth.clamp(assign, 1, units.size());
    }

    public Swarm addUnit() {
        return addUnit(Loadout.SCOUT, "");
    }

    public Swarm addUnit(Loadout parts, String name) {
        return add(new Unit(UUID.randomUUID(), parts, name));
    }

    /**
     * Docks a wright item with all it carries. Same swarm when there is no free bay.
     *
     * @param id the id it had, or null for one that has been an item and gets a new one
     */
    public Swarm addWright(ItemStack wright, @Nullable UUID id) {
        return add(new Unit(id == null || contains(id) ? UUID.randomUUID() : id, WrightItem.parts(wright), WrightItem.nameOf(wright), WrightItem.extra(wright)));
    }

    private Swarm add(Unit unit) {
        if (room() <= 0) {
            return this;
        }
        List<Unit> next = new ArrayList<>(units);
        next.add(unit);
        int keep = assign <= 0 ? 1 : assign;
        return new Swarm(List.copyOf(next), keep, bays);
    }

    /**
     * Puts this exact wright into the port when there is a free slot. Same swarm if it is full.
     * A wright coming home is held to the server-wide limit only, never to the port's tier.
     */
    public Swarm adopt(Unit unit) {
        if (unit == null || unit.id() == null || units.size() >= capacity() || contains(unit.id())) {
            return this;
        }
        List<Unit> next = new ArrayList<>(units);
        next.add(unit);
        return new Swarm(List.copyOf(next), assign, bays);
    }

    /** That wright, or null when it is not here. */
    @Nullable
    public Unit unit(UUID id) {
        for (Unit unit : units) {
            if (unit.id().equals(id)) {
                return unit;
            }
        }
        return null;
    }

    public boolean contains(UUID id) {
        if (id == null) {
            return false;
        }
        for (Unit unit : units) {
            if (id.equals(unit.id())) {
                return true;
            }
        }
        return false;
    }

    public Swarm without(java.util.Set<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return this;
        }
        List<Unit> next = new ArrayList<>();
        for (Unit unit : units) {
            if (!ids.contains(unit.id())) {
                next.add(unit);
            }
        }
        if (next.size() == units.size()) {
            return this;
        }
        return new Swarm(List.copyOf(next), assign, bays);
    }

    public Swarm removeUnit(int index) {
        if (index < 0 || index >= units.size()) {
            return this;
        }
        List<Unit> next = new ArrayList<>(units);
        next.remove(index);
        return new Swarm(List.copyOf(next), assign, bays);
    }

    public Swarm withParts(int index, Loadout parts) {
        if (index < 0 || index >= units.size() || units.get(index).parts().equals(parts)) {
            return this;
        }
        List<Unit> next = new ArrayList<>(units);
        Unit unit = next.get(index);
        next.set(index, new Unit(unit.id(), parts, unit.name(), unit.extra()));
        return new Swarm(List.copyOf(next), assign, bays);
    }

    public Swarm withModules(int index, WrightModules modules) {
        if (index < 0 || index >= units.size() || WrightModules.of(units.get(index)).equals(modules)) {
            return this;
        }
        List<Unit> next = new ArrayList<>(units);
        Unit unit = next.get(index);
        next.set(index, new Unit(unit.id(), unit.parts(), unit.name(), modules.in(unit.extra())));
        return new Swarm(List.copyOf(next), assign, bays);
    }

    public Swarm withName(int index, String name) {
        if (index < 0 || index >= units.size()) {
            return this;
        }
        Unit unit = units.get(index);
        String nextName = cleanName(name);
        if (nextName.equals(unit.name())) {
            return this;
        }
        List<Unit> next = new ArrayList<>(units);
        next.set(index, new Unit(unit.id(), unit.parts(), nextName, unit.extra()));
        return new Swarm(List.copyOf(next), assign, bays);
    }

    public Swarm withAssign(int count) {
        if (units.isEmpty()) {
            return new Swarm(units, 1, bays);
        }
        return new Swarm(units, Mth.clamp(count, 1, units.size()), bays);
    }

    public Swarm move(int index, int delta) {
        int to = index + delta;
        if (index < 0 || index >= units.size() || to < 0 || to >= units.size()) {
            return this;
        }
        List<Unit> next = new ArrayList<>(units);
        next.add(to, next.remove(index));
        return new Swarm(List.copyOf(next), assign, bays);
    }
}
