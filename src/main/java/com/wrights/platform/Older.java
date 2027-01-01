package com.wrights.platform;

import com.mojang.serialization.Codec;

import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
//? if >=26.1 {
/*import com.mojang.datafixers.DSL;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;

import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
*///?}

/**
 * Items and blocks that an older game version saved, in files and tags of our own: the game brings its own up to date,
 * but knows nothing of ours. What is saved says which version did it. 1.21.1 is the first we support and does not say.
 */
public final class Older {
    private Older() {}

    //? if >=26.1 {
    /*private static final String VERSION = "DataVersion";
    private static final int FIRST = 3955;
    private static final int STATES_KEPT = 4096;
    // The same few blocks come again and again in a blueprint.
    private static final Map<CompoundTag, CompoundTag> STATES = new ConcurrentHashMap<>();

    public static final Codec<DataComponentPatch> PATCH = reading(DataComponentPatch.CODEC, Older::patch);

    private static int now() { return SharedConstants.getCurrentVersion().dataVersion().version(); }

    public static void stamp(CompoundTag tag) { tag.putInt(VERSION, now()); }
    public static int version(CompoundTag tag) { return tag.getIntOr(VERSION, FIRST); }

    public static CompoundTag state(CompoundTag state, int version) {
        if (version >= now() || state.isEmpty()) {
            return state;
        }
        if (version != FIRST) {
            return fixed(References.BLOCK_STATE, state, version);
        }
        if (STATES.size() > STATES_KEPT) {
            STATES.clear();
        }
        CompoundTag known = STATES.get(state);
        if (known == null) {
            known = fixed(References.BLOCK_STATE, state, version);
            STATES.put(state.copy(), known);
        }
        return known.copy();
    }

    public static CompoundTag data(CompoundTag data, BlockState state, int version) {
        if (version >= now()) {
            return data;
        }
        if (data.contains("id")) {
            return fixed(References.BLOCK_ENTITY, data, version);
        }
        var type = BuiltInRegistries.BLOCK_ENTITY_TYPE.stream().filter(each -> each.isValid(state)).findFirst();
        if (type.isEmpty()) {
            return data;
        }
        CompoundTag named = data.copy();
        named.putString("id", BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type.get()).toString());
        named = fixed(References.BLOCK_ENTITY, named, version);
        named.remove("id");
        return named;
    }

    private static CompoundTag fixed(DSL.TypeReference kind, CompoundTag tag, int version) {
        return (CompoundTag) DataFixers.getDataFixer().update(kind, new Dynamic<>(NbtOps.INSTANCE, tag), version, now()).getValue();
    }

    static Tag item(Tag item) { return item instanceof CompoundTag tag ? item(item, version(tag)) : item; }
    static Tag item(Tag item, int version) { return version < now() ? item(new Dynamic<>(NbtOps.INSTANCE, item), version).getValue() : item; }
    static <T> Dynamic<T> item(Dynamic<T> item, int version) { return DataFixers.getDataFixer().update(References.ITEM_STACK, item, version, now()); }

    // What an item has besides its kind, as the game saves it on an item.
    static <T> Dynamic<T> patch(Dynamic<T> patch, int version) {
        Dynamic<T> item = patch.emptyMap().set("id", patch.createString("minecraft:stone")).set("count", patch.createInt(1)).set("components", patch);
        return item(item, version).get("components").result().orElseGet(patch::emptyMap);
    }

    // Saves as the codec does and says by which version, and reads what an older one saved.
    static <A> Codec<A> reading(Codec<A> codec, Fix fix) {
        return new Codec<>() {
            @Override
            public <T> DataResult<T> encode(A value, DynamicOps<T> ops, T prefix) {
                return codec.encode(value, ops, prefix).map(saved ->
                        // The game also makes check sums this way, and nothing can be added to those.
                        ops.mergeToMap(saved, ops.createString(VERSION), ops.createInt(now())).result().orElse(saved));
            }

            @Override
            public <T> DataResult<Pair<A, T>> decode(DynamicOps<T> ops, T saved) {
                int version = ops.get(saved, VERSION).flatMap(ops::getNumberValue).result().map(Number::intValue).orElse(FIRST);
                T bare = ops.remove(saved, VERSION);
                return codec.decode(ops, version >= now() ? bare : fix.fix(new Dynamic<>(ops, bare), version).convert(ops).getValue());
            }
        };
    }

    interface Fix {
        <T> Dynamic<T> fix(Dynamic<T> saved, int version);
    }
    *///?} else {
    /** What an item has besides its kind, for saving apart from the item. */
    public static final Codec<DataComponentPatch> PATCH = DataComponentPatch.CODEC;

    /** Says in the tag which version saved it. */
    public static void stamp(CompoundTag tag) { }
    /** The version that saved the tag, for the methods below. */
    public static int version(CompoundTag tag) { return 0; }

    /** A saved block state, as this version would save it. */
    public static CompoundTag state(CompoundTag state, int version) { return state; }
    /** What the block entity of that block had, as this version would save it. */
    public static CompoundTag data(CompoundTag data, BlockState state, int version) { return data; }
    //?}
}
