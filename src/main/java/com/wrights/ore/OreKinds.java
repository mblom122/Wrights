package com.wrights.ore;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.TagsUpdatedEvent;

import com.wrights.WrightsMod;

/** Every kind of ore in this pack and the lens it takes, from the block tags. Worked out again when the tags change. */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class OreKinds {
    /** Lists that say which lens an ore takes: {@code data/wrights/tags/block/ore_lens/}. They go before the pickaxe it needs. */
    private static final Map<OreLens, TagKey<Block>> LISTS = new EnumMap<>(OreLens.class);

    static {
        for (OreLens lens : OreLens.values()) {
            LISTS.put(lens, TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "ore_lens/" + lens.id())));
        }
    }

    /** One reading of the tags. It never changes, so any thread may use it. */
    private record Known(Map<Block, String> kinds, Map<String, OreLens> lenses, List<String> order) {
    }

    private static volatile Known known;

    private OreKinds() {
    }

    @SubscribeEvent
    public static void onTags(TagsUpdatedEvent event) {
        known = null;
        OreStock.reset();
        com.wrights.job.DropRoom.reset();
    }

    private static Known known() {
        Known now = known;
        if (now == null) {
            now = read();
            known = now;
        }
        return now;
    }

    private static Known read() {
        Map<Block, String> kinds = new IdentityHashMap<>();
        Map<String, OreLens> listed = new HashMap<>();
        Map<String, OreLens> guessed = new HashMap<>();
        for (var holder : BuiltInRegistries.BLOCK.getTagOrEmpty(Tags.Blocks.ORES)) {
            Block block = holder.value();
            String kind = OreKind.id(BuiltInRegistries.BLOCK.getKey(block).toString(), holder.tags().map(tag -> tag.location().toString()).toList());
            kinds.put(block, kind);
            BlockState state = block.defaultBlockState();
            for (OreLens lens : OreLens.values()) {
                if (state.is(LISTS.get(lens))) {
                    listed.merge(kind, lens, OreKinds::lower);
                }
            }
            guessed.merge(kind, OreLens.byPickaxe(state.is(BlockTags.NEEDS_IRON_TOOL) || state.is(BlockTags.INCORRECT_FOR_STONE_TOOL),
                    state.is(BlockTags.NEEDS_DIAMOND_TOOL) || state.is(BlockTags.INCORRECT_FOR_IRON_TOOL),
                    state.is(BlockTags.INCORRECT_FOR_DIAMOND_TOOL)), OreKinds::lower);
        }
        Map<String, OreLens> lenses = new HashMap<>(guessed);
        lenses.putAll(listed);
        List<String> order = new ArrayList<>(lenses.keySet());
        order.sort(Comparator.<String>comparingInt(kind -> lenses.get(kind).level()).thenComparingInt(OreKind::place)
                .thenComparing(OreKind::plain).thenComparing(Comparator.naturalOrder()));
        return new Known(kinds, lenses, List.copyOf(order));
    }

    /** With blocks that differ, a kind takes the lens that comes first. */
    private static OreLens lower(OreLens one, OreLens other) {
        return one.level() <= other.level() ? one : other;
    }

    /** The kind of that ore, or null for a block that is none. */
    public static String of(BlockState state) {
        return known().kinds().get(state.getBlock());
    }

    /** The blocks of that kind. */
    static List<Block> blocks(String kind) {
        return known().kinds().entrySet().stream().filter(each -> each.getValue().equals(kind)).map(Map.Entry::getKey).toList();
    }

    /** The lens that names this kind, or null for a kind that is not in this pack. */
    public static OreLens lens(String kind) {
        return known().lenses().get(kind);
    }

    public static boolean exists(String kind) {
        return lens(kind) != null;
    }

    /** The kinds that have a name at that lens level, those of the first lens first. */
    public static List<String> known(int level) {
        return known().order().stream().filter(kind -> lens(kind).level() <= level).toList();
    }
}
