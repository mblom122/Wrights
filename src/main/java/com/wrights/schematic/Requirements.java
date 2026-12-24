package com.wrights.schematic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.WrightsConfig;
import com.wrights.blueprint.ShapeSupply;
import com.wrights.util.BlockFilters;

public final class Requirements {
    public record Cost(int itemId, int count, int player, int supply, int digital) {
        public Cost(int itemId, int count) {
            this(itemId, count, 0, 0, 0);
        }
    }

    private Requirements() {
    }

    public static List<Cost> of(Schematic schematic, int clipX, int clipY, int clipZ) {
        return of(schematic, clipX, clipY, clipZ, true, true, true, false);
    }

    public static List<Cost> of(Schematic schematic, int clipX, int clipY, int clipZ, boolean placeFluids) {
        return of(schematic, clipX, clipY, clipZ, placeFluids, true, true, false);
    }

    /**
     * @param placeNbt include chests / machines / framed blocks (off skips those cells)
     * @param placeSettings include camo / facade / copycat skins and other settings extras
     * @param placeAll creative full-NBT also restores skins, so extras are included
     */
    public static List<Cost> of(
            Schematic schematic,
            int clipX,
            int clipY,
            int clipZ,
            boolean placeFluids,
            boolean placeNbt,
            boolean placeSettings,
            boolean placeAll) {
        // Match JobManager.willApplyExtras: skins only when Settings/All will actually restore them.
        boolean settingsExtras = placeSettings && WrightsConfig.copySettings();
        boolean includeExtras = placeAll || settingsExtras;
        int limitX = clipX <= 0 ? schematic.sizeX() : clipX;
        int limitY = clipY <= 0 ? schematic.sizeY() : clipY;
        int limitZ = clipZ <= 0 ? schematic.sizeZ() : clipZ;
        Map<Item, Integer> counts = new HashMap<>();
        for (Schematic.Entry entry : schematic.entries()) {
            if (entry.secondary() || entry.x() >= limitX || entry.y() >= limitY || entry.z() >= limitZ) {
                continue;
            }
            if (!placeFluids && BlockFilters.isFluid(entry.state())) {
                continue;
            }
            if (!placeNbt && entry.state().hasBlockEntity() || com.wrights.util.KeptBlocks.special(entry.state())) {
                continue;
            }
            Item item = BlockFilters.payment(entry.state());
            if (item != null) {
                counts.merge(item, 1, Integer::sum);
            }
            // Skins only when Settings (or All) will restore NBT — not for empty framed/cable shells.
            if (!includeExtras) {
                continue;
            }
            if (!placeAll && !WrightsConfig.settingsAllowed(entry.state().getBlock())) {
                continue;
            }
            for (Item extra : com.wrights.util.BlockExtras.of(entry)) {
                counts.merge(extra, 1, Integer::sum);
            }
        }
        List<Cost> costs = new ArrayList<>(counts.size());
        for (Map.Entry<Item, Integer> entry : counts.entrySet()) {
            costs.add(new Cost(Item.getId(entry.getKey()), entry.getValue()));
        }
        costs.sort(Comparator.comparingInt(Cost::count).reversed().thenComparingInt(Cost::itemId));
        return costs;
    }

    /**
     * Fills in how much of each item the job can actually take, counted the way the wrights take it.
     * Personal wrights take only from the sources {@code order} lists (never armor), in that order.
     * Placed ports take from their own chest and the digital store whatever the order says.
     *
     * @param jobMin job box corner, or null when the site is not known yet (counts as a personal crew)
     * @param order  the job's supply order; null means {@link ShapeSupply#DEFAULT_ORDER}
     */
    public static List<Cost> stocked(
            ServerPlayer player,
            List<Cost> costs,
            BlockPos supply,
            ResourceKey<Level> dimension,
            BlockPos jobMin,
            BlockPos jobMax,
            List<Integer> order) {
        List<Integer> sources = order == null || order.isEmpty() ? ShapeSupply.parse(ShapeSupply.DEFAULT_ORDER) : order;
        Crew crew = crew(player, jobMin, jobMax);
        boolean chestListed = crew.personal() && ShapeSupply.lists(sources, ShapeSupply.BOUND_CHEST);
        boolean digital = (crew.personal() && ShapeSupply.lists(sources, ShapeSupply.DIGITAL)) || crew.ports();
        List<Cost> stocked = new ArrayList<>(costs.size());
        for (Cost cost : costs) {
            Item item = Item.byId(cost.itemId());
            int mine = crew.personal() ? clampInt(ShapeSupply.playerAvailable(player, item, sources)) : 0;
            long chests = (chestListed ? supplyCount(player, supply, dimension, item) : 0L) + countIn(crew.portChests(), item);
            int network = digital ? digitalCount(player, item) : 0;
            stocked.add(new Cost(cost.itemId(), cost.count(), mine, clampInt(chests), network));
        }
        return stocked;
    }

    /**
     * Who would take this job. Your slots and bound chest only feed personal wrights; a placed port spends
     * its own chest and the digital store. With no wright in reach yet the crew counts as personal.
     */
    private record Crew(boolean personal, boolean ports, List<Container> portChests) {
    }

    private static Crew crew(ServerPlayer player, BlockPos jobMin, BlockPos jobMax) {
        if (player == null || jobMin == null || !(player.level() instanceof ServerLevel level)) {
            return new Crew(true, false, List.of());
        }
        BlockPos max = jobMax == null ? jobMin : jobMax;
        boolean near = com.wrights.drone.WrightHomes.playerCovers(player, level.dimension(), jobMin, max);
        List<com.wrights.drone.WrightHomes.FreeWright> free = com.wrights.drone.WrightHomes.freeFor(
                player, level, jobMin, max, near, false, id -> true, Integer.MAX_VALUE);
        boolean personal = free.isEmpty();
        boolean ports = false;
        List<Container> chests = new ArrayList<>();
        java.util.HashSet<BlockPos> seen = new java.util.HashSet<>();
        for (com.wrights.drone.WrightHomes.FreeWright unit : free) {
            if (unit.personal()) {
                personal = true;
                continue;
            }
            ports = true;
            if (!seen.add(unit.homePort())) {
                continue;
            }
            Container chest = com.wrights.job.JobSupply.portChest(level, unit.homePort());
            if (chest != null) {
                chests.add(chest);
            }
        }
        return new Crew(personal, ports, chests);
    }

    /**
     * Every required item, with stock filled in. Items the player is short on come first,
     * then items they already have enough of.
     */
    public static List<Cost> ordered(
            ServerPlayer player,
            List<Cost> costs,
            BlockPos supply,
            ResourceKey<Level> dimension,
            BlockPos jobMin,
            BlockPos jobMax,
            List<Integer> order) {
        List<Cost> stocked = stocked(player, costs, supply, dimension, jobMin, jobMax, order);
        stocked.sort(Comparator.comparingInt(Requirements::shortFirst).thenComparing(Comparator.comparingInt(Cost::count).reversed()).thenComparingInt(Cost::itemId));
        return stocked;
    }

    private static long countIn(List<Container> chests, Item item) {
        long stored = 0L;
        for (Container chest : chests) {
            for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                ItemStack stack = chest.getItem(slot);
                if (stack.is(item)) {
                    stored += stack.getCount();
                }
            }
        }
        return stored;
    }

    private static int clampInt(long value) {
        return value > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) Math.max(0L, value);
    }

    public static boolean anyShort(List<Cost> costs) {
        for (Cost cost : costs) {
            if (shortOf(cost)) {
                return true;
            }
        }
        return false;
    }

    private static int shortFirst(Cost cost) {
        return shortOf(cost) ? 0 : 1;
    }

    private static boolean shortOf(Cost cost) {
        return (long) cost.player() + cost.supply() + cost.digital() < cost.count();
    }

    public static int supplyCount(ServerPlayer player, BlockPos supply, ResourceKey<Level> dimension, Item item) {
        long stored = 0L;
        ServerLevel level = null;
        if (dimension != null) {
            level = player.server.getLevel(dimension);
        } else if (player.level() instanceof ServerLevel current) {
            level = current;
        }
        if (level != null && supply != null && level.mayInteract(player, supply)) {
            Container container = containerAt(level, supply);
            if (container != null) {
                for (int slot = 0; slot < container.getContainerSize(); slot++) {
                    ItemStack stack = container.getItem(slot);
                    if (stack.is(item)) {
                        stored += stack.getCount();
                    }
                }
            }
        }
        return stored > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) stored;
    }

    public static int digitalCount(ServerPlayer player, Item item) {
        long stored = com.wrights.storage.ItemSource.digitalCount(player, item);
        return stored > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) stored;
    }

    private static Container containerAt(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock chest) {
            return ChestBlock.getContainer(chest, state, level, pos, false);
        }
        BlockEntity entity = level.getBlockEntity(pos);
        if (entity instanceof Container container) {
            return container;
        }
        return null;
    }
}
