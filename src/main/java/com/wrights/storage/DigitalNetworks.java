package com.wrights.storage;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;

import com.wrights.WrightsMod;
import com.wrights.util.Messages;


/**
 * Soft gate for AE2 / Refined Storage. Core code only talks to this class; adapters are
 * constructed reflectively so a missing mod never classloads.
 */
public final class DigitalNetworks {
    public static final String AE2_ID = "ae2";
    public static final String RS_ID = "refinedstorage";

    private static final List<DigitalAccess> ACCESS = new ArrayList<>();
    private static final ThreadLocal<Boolean> CRAFT_FAILURE = ThreadLocal.withInitial(() -> false);
    private static boolean booted;
    private static long walks;
    private static final Map<DigitalLink, Long> WALKS = new java.util.HashMap<>();

    private DigitalNetworks() {
    }

    private static void boot() {
        if (booted) {
            return;
        }
        booted = true;
        if (ModList.get().isLoaded(AE2_ID)) {
            load("com.wrights.compat.ae2.Ae2DigitalAccess");
        }
        if (ModList.get().isLoaded(RS_ID)) {
            load("com.wrights.compat.rs.RsDigitalAccess");
        }
    }

    private static void load(String className) {
        try {
            Object instance = Class.forName(className).getConstructor().newInstance();
            if (instance instanceof DigitalAccess access) {
                ACCESS.add(access);
            }
        } catch (ReflectiveOperationException | LinkageError error) {
            WrightsMod.LOGGER.warn("Could not load storage adapter {}. Its network will stay offline.", className, error);
        }
    }

    public static boolean ae2Loaded() {
        return ModList.get().isLoaded(AE2_ID);
    }

    public static boolean rsLoaded() {
        return ModList.get().isLoaded(RS_ID);
    }

    public static DigitalLink.Kind bindKindAt(Level level, BlockPos pos) {
        boot();
        for (DigitalAccess access : ACCESS) {
            if (access.isBindTarget(level, pos)) {
                return access.kind();
            }
        }
        return DigitalLink.Kind.NONE;
    }

    public static DigitalAccess access(DigitalLink.Kind kind) {
        boot();
        for (DigitalAccess access : ACCESS) {
            if (access.kind() == kind) {
                return access;
            }
        }
        return null;
    }

    public static boolean online(ServerLevel level, DigitalLink link) {
        if (link == null || !link.bound()) {
            return false;
        }
        DigitalAccess access = access(link.kind());
        return access != null && access.online(level, link.pos());
    }

    /** Why a link that is there gives nothing, for the player to put right, or NONE. */
    public static DigitalAccess.Trouble trouble(ServerLevel level, DigitalLink link) {
        DigitalAccess access = level == null || link == null || !link.bound() ? null : access(link.kind());
        return access == null ? DigitalAccess.Trouble.NONE : access.trouble(level, link.pos());
    }

    /** How many times a network's whole inventory has been walked since the game started. For tests and timing. */
    public static long walks() {
        return walks;
    }

    /** The same for one network. Others may be at work at the same time. */
    public static long walks(DigitalLink link) {
        return WALKS.getOrDefault(link, 0L);
    }

    private static void walked(DigitalLink link) {
        walks++;
        WALKS.merge(link, 1L, Long::sum);
    }

    /** Everything the network holds, by item, in one walk of its inventory. */
    public static Map<Item, Long> all(ServerLevel level, DigitalLink link) {
        Map<Item, Long> stock = new IdentityHashMap<>();
        DigitalAccess access = level == null || link == null || !link.bound() ? null : access(link.kind());
        if (access != null) {
            walked(link);
            access.forEachStored(level, link.pos(), (item, amount) -> {
                if (amount > 0) {
                    stock.merge(item, amount, DigitalNetworks::addStock);
                }
            });
        }
        return stock;
    }

    /** Every stored variant of the items asked for, in one walk of the network's inventory. Nothing from one that is off. */
    public static void variants(ServerLevel level, DigitalLink link, java.util.function.Predicate<Item> wanted, java.util.function.ObjLongConsumer<ItemStack> visitor) {
        DigitalAccess access = level == null || link == null || !link.bound() ? null : access(link.kind());
        if (access != null && access.online(level, link.pos())) {
            walked(link);
            access.forEachVariant(level, link.pos(), wanted, visitor);
        }
    }

    /** Whether a device of the network stands next to the block at {@code chest} and reaches into it. Only read from the world. */
    public static boolean reaches(ServerLevel level, DigitalLink link, BlockPos chest) {
        DigitalAccess access = level == null || link == null || !link.bound() || chest == null ? null : access(link.kind());
        return access != null && access.reaches(level, link.pos(), chest);
    }

    public static long count(ServerLevel level, DigitalLink link, Item item) {
        DigitalAccess access = level == null || link == null || !link.bound() ? null : access(link.kind());
        if (access == null) {
            return 0L;
        }
        walked(link);
        long[] total = {0L};
        access.forEachStored(level, link.pos(), (stored, amount) -> {
            if (stored == item && amount > 0) {
                total[0] = addStock(total[0], amount);
            }
        });
        return total[0];
    }

    /** One network inventory traversal for the whole Info page. Keep only the requested items. */
    public static Map<Item, Long> counts(ServerLevel level, DigitalLink link, List<Item> items) {
        Map<Item, Long> stock = new IdentityHashMap<>(items.size());
        for (Item item : items) {
            stock.put(item, 0L);
        }
        DigitalAccess access = level == null || link == null || !link.bound() ? null : access(link.kind());
        if (access != null && !stock.isEmpty()) {
            walked(link);
            access.forEachStored(level, link.pos(), (item, amount) -> {
                Long previous = stock.get(item);
                if (previous != null && amount > 0) {
                    stock.put(item, addStock(previous, amount));
                }
            });
        }
        return stock;
    }

    static long addStock(long total, long amount) {
        return amount > Long.MAX_VALUE - total ? Long.MAX_VALUE : total + amount;
    }

    public static long insert(ServerPlayer player, ServerLevel level, DigitalLink link, ItemStack stack) {
        if (player == null || stack == null || stack.isEmpty() || link == null || !link.bound()) {
            return 0L;
        }
        DigitalAccess access = access(link.kind());
        if (access == null || !access.online(level, link.pos())) {
            return 0L;
        }
        return Math.max(0L, access.insert(player, level, link.pos(), stack));
    }

    /** How many of {@code stack} the network would store now, asked without putting anything in. */
    public static long insertable(ServerPlayer player, ServerLevel level, DigitalLink link, ItemStack stack) {
        if (player == null || stack == null || stack.isEmpty() || link == null || !link.bound()) {
            return 0L;
        }
        DigitalAccess access = access(link.kind());
        if (access == null || !access.online(level, link.pos())) {
            return 0L;
        }
        return Math.max(0L, access.insertable(player, level, link.pos(), stack));
    }

    public static long extract(ServerPlayer player, ServerLevel level, DigitalLink link, Item item, long amount) {
        if (amount <= 0L || link == null || !link.bound()) {
            return 0L;
        }
        DigitalAccess access = access(link.kind());
        if (access == null || !access.online(level, link.pos())) {
            return 0L;
        }
        return Math.max(0L, access.extract(player, level, link.pos(), item, amount));
    }

    public static int extractExact(ServerPlayer player, ServerLevel level, DigitalLink link, ItemStack variant, int count) {
        if (count <= 0 || level == null || player == null || link == null || !link.bound() || variant == null || variant.isEmpty()) {
            return 0;
        }
        DigitalAccess access = access(link.kind());
        return access == null ? 0 : access.extractExact(player, level, link.pos(), variant, count);
    }

    /** How many of exactly this the network would give now, asked without taking any and without walking through what it holds. */
    public static int extractableExact(ServerPlayer player, ServerLevel level, DigitalLink link, ItemStack variant, int count) {
        if (count <= 0 || level == null || player == null || link == null || !link.bound() || variant == null || variant.isEmpty()) {
            return 0;
        }
        DigitalAccess access = access(link.kind());
        return access == null ? 0 : Math.max(0, access.extractableExact(player, level, link.pos(), variant, count));
    }

    public static boolean craftable(ServerLevel level, DigitalLink link, Item item) {
        if (link == null || !link.bound()) {
            return false;
        }
        DigitalAccess access = access(link.kind());
        return level != null && access != null && access.craftable(level, link.pos(), item);
    }

    public static boolean crafting(ServerLevel level, DigitalLink link, Item item) {
        if (link == null || !link.bound()) {
            return false;
        }
        DigitalAccess access = access(link.kind());
        return level != null && access != null && access.crafting(level, link.pos(), item);
    }

    /** Action-bar a craft failure and remember it so a generic "you need the item" line does not replace it. */
    public static void explainCraftFailure(ServerPlayer player, String key, Object... args) {
        explainCraftFailure(player, Component.translatable(key, args));
    }

    public static void explainCraftFailure(ServerPlayer player, Component text) {
        CRAFT_FAILURE.set(true);
        if (player != null && text != null) {
            Messages.actionBar(player, text);
        }
    }

    /** The failure was already shown. Keep that line on the action bar. */
    public static void keepCraftFailure() {
        CRAFT_FAILURE.set(true);
    }

    public static void tickCrafts(MinecraftServer server) {
        boot();
        for (DigitalAccess access : ACCESS) {
            access.tickCrafts(server);
        }
    }

    public static void disconnect(java.util.UUID player) {
        for (DigitalAccess access : ACCESS) {
            access.disconnect(player);
        }
    }

    /** Clears per-world craft state in every loaded backend. Does not load backends that are not booted. */
    public static void reset() {
        for (DigitalAccess access : ACCESS) {
            access.reset();
        }
    }

    public static boolean requestCraft(ServerPlayer player, ServerLevel level, DigitalLink link, Item item, long amount) {
        if (amount <= 0L || link == null || !link.bound()) {
            return false;
        }
        DigitalAccess access = access(link.kind());
        return access != null
                && access.online(level, link.pos())
                && access.requestCraft(player, level, link.pos(), item, amount);
    }

    public static List<ItemStack> extractWrights(ServerPlayer player, ServerLevel level, DigitalLink link, int count) {
        return extractStacks(player, level, link, com.wrights.item.ModItems.WRIGHT.get(), count);
    }

    public static List<ItemStack> extractStacks(ServerPlayer player, ServerLevel level,
            DigitalLink link, Item item, int count) {
        if (count <= 0 || level == null || link == null || !link.bound()) {
            return List.of();
        }
        DigitalAccess access = access(link.kind());
        if (access == null || !access.online(level, link.pos())) {
            return List.of();
        }
        return access.extractStacks(player, level, link.pos(), item, count);
    }

    public static ServerLevel levelOf(ServerPlayer player, GlobalPos pos) {
        return pos == null ? null : player.level().getServer().getLevel(pos.dimension());
    }
}
