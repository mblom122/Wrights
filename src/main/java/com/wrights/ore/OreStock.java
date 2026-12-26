package com.wrights.ore;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.Tags;

import com.wrights.dig.DigMode;
import com.wrights.dig.DigTools;
import com.wrights.drone.WrightTier;
import com.wrights.job.DropRoom;
import com.wrights.job.JobSupply;
import com.wrights.logistics.ItemAccess;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;
import com.wrights.storage.ItemSource;

/**
 * How much of a kind of ore a port has: the ore blocks, what they drop, and the ingots and gems of the same name. Nine
 * nuggets are one. It looks where the wrights of the port put what they dig: its chests, and then the digital storage.
 */
public final class OreStock {
    private static final int WHOLE = 9;
    private static final String GROUP = "c:ores/";

    /** What counts for each kind, in ninths. Worked out when it is asked for, as the drops need a world. */
    private static final Map<String, Map<Item, Integer>> ITEMS = new HashMap<>();
    /** What one block gives, for each kind and way of digging. */
    private static final Map<String, Double> YIELDS = new HashMap<>();
    private static final int SAMPLES = 200;

    private OreStock() {
    }

    public static void reset() {
        ITEMS.clear();
        YIELDS.clear();
    }

    /** The items that count for that kind. */
    public static Map<Item, Integer> items(ServerLevel level, String kind) {
        return ITEMS.computeIfAbsent(kind, id -> read(level, id));
    }

    private static Map<Item, Integer> read(ServerLevel level, String kind) {
        Map<Item, Integer> items = new LinkedHashMap<>();
        for (Block block : OreKinds.blocks(kind)) {
            add(items, block.asItem());
            for (ItemStack drop : Block.getDrops(block.defaultBlockState(), level, BlockPos.ZERO, null, null, new ItemStack(Items.NETHERITE_PICKAXE))) {
                add(items, drop.getItem());
            }
        }
        if (kind.startsWith(GROUP)) {
            String name = kind.substring(GROUP.length());
            for (String group : List.of("raw_materials/", "ingots/", "gems/")) {
                TagKey<Item> tag = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", group + name));
                BuiltInRegistries.ITEM.getTagOrEmpty(tag).forEach(item -> add(items, item.value()));
            }
        }
        return Map.copyOf(items);
    }

    private static void add(Map<Item, Integer> items, Item item) {
        if (item != Items.AIR && !item.builtInRegistryHolder().is(Tags.Items.COBBLESTONES)) {
            items.putIfAbsent(item, item.builtInRegistryHolder().is(Tags.Items.NUGGETS) ? 1 : WHOLE);
        }
    }

    public static long count(ServerPlayer owner, ServerLevel level, BlockPos port, String kind) {
        return ninths(owner, level, port, kind) / WHOLE;
    }

    static long ninths(ServerPlayer owner, ServerLevel level, BlockPos port, String kind) {
        ItemAccess chests = JobSupply.portStock(level, port);
        DigitalLink link = link(owner);
        long ninths = 0;
        for (var item : items(level, kind).entrySet()) {
            long many = (chests == null ? 0 : chests.count(item.getKey())) + (link == null ? 0 : DigitalNetworks.count(level, link, item.getKey()));
            ninths += many * item.getValue();
        }
        return ninths;
    }

    /**
     * How many blocks of that kind it usually takes to get that many. One block of redstone gives four or five.
     *
     * @param level how strong the Fortune is
     */
    static int blocks(ServerLevel world, String kind, DigMode mode, int level, long missing) {
        double each = YIELDS.computeIfAbsent(kind + ' ' + mode.id() + ' ' + level, key -> perBlock(world, kind, mode, level));
        return (int) Math.clamp((long) Math.ceil(missing / each - 1e-6), 1, missing);
    }

    /** What one block gives, on average. At least one, as an order never digs more blocks than it lacks. */
    private static double perBlock(ServerLevel world, String kind, DigMode mode, int level) {
        Map<Item, Integer> items = items(world, kind);
        ItemStack tool = DigTools.of(world.registryAccess(), WrightTier.APEX, mode, level);
        long ninths = 0;
        int dug = 0;
        for (Block block : OreKinds.blocks(kind)) {
            for (int i = 0; i < SAMPLES; i++) {
                dug++;
                for (ItemStack drop : Block.getDrops(block.defaultBlockState(), world, BlockPos.ZERO, null, null, tool)) {
                    ninths += (long) drop.getCount() * items.getOrDefault(drop.getItem(), 0);
                }
            }
        }
        return dug == 0 ? 1 : Math.max(1, ninths / (double) (dug * WHOLE));
    }

    /** Whether that port has anywhere to put ore. */
    static boolean has(ServerPlayer owner, ServerLevel level, BlockPos port) {
        return JobSupply.portStock(level, port) != null || link(owner) != null;
    }

    /** Whether there is room for more of that kind there, in the chests or in the digital storage. */
    static boolean room(ServerPlayer owner, ServerLevel level, BlockPos port, String kind, DigMode mode) {
        DigitalLink link = link(owner);
        return chestRoom(level, port, kind, mode) || link != null
                && drops(level, kind, mode).stream().allMatch(item -> DropRoom.networkRoom(owner, level, link, new ItemStack(item)) > 0);
    }

    /** Whether the owner has a digital storage linked. */
    static boolean linked(ServerPlayer owner) {
        return link(owner) != null;
    }

    /** Whether the port's chests have an empty slot, or room beside what they hold of everything that kind drops. */
    static boolean chestRoom(ServerLevel level, BlockPos port, String kind, DigMode mode) {
        ItemAccess chests = JobSupply.portStore(level, port);
        return chests != null && (chests.hasEmptySlot() || drops(level, kind, mode).stream().allMatch(item -> fits(chests, item)));
    }

    private static boolean fits(ItemAccess chests, Item item) {
        for (int slot = 0; slot < chests.slots(); slot++) {
            ItemStack stack = chests.stack(slot);
            if (stack.is(item) && stack.getCount() < chests.limit(slot, stack)) {
                return true;
            }
        }
        return false;
    }

    private static Set<Item> drops(ServerLevel level, String kind, DigMode mode) {
        Set<Item> drops = new HashSet<>();
        for (Block block : OreKinds.blocks(kind)) {
            if (mode == DigMode.SILK) {
                drops.add(block.asItem());
            } else {
                Block.getDrops(block.defaultBlockState(), level, BlockPos.ZERO, null, null, new ItemStack(Items.NETHERITE_PICKAXE)).forEach(drop -> drops.add(drop.getItem()));
            }
        }
        return drops;
    }

    @Nullable
    private static DigitalLink link(ServerPlayer owner) {
        DigitalLink link = ItemSource.linkOf(owner);
        return link != null && link.bound() ? link : null;
    }
}
