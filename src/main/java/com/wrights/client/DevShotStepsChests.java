package com.wrights.client;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.Shapes;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.entity.DroneEntity;
import com.wrights.item.ModItems;
import com.wrights.job.ShapeJobs;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.SchematicLibrary;

/**
 * Wrights sorting chests, as a row of pictures and a line in the log for each. Development only, see {@link DevShots}.
 * <p>
 * A placed port with four wrights, a dump chest with mixed items, storage for metals and for stone that
 * remember what they hold, one that takes anything, a supply chest, a request for 64 coal, and a chest with
 * no tag. A small build of stone starts part way in and takes two of the wrights.
 */
final class DevShotStepsChests {
    private static final int SHOTS = 48;
    private static final int EVERY = 25;
    private static final int BUILD_AT = 8;
    private static final Map<String, BlockPos> CHESTS = new LinkedHashMap<>();
    private static BlockPos base;

    private DevShotStepsChests() {
    }

    static void add(Map<String, Step> steps) {
        steps.put("chest_sorting", new Step(DevShotStepsChests::scene, () -> {
        }, () -> DevShots.burst(SHOTS, EVERY, shot -> DevShots.server((player, pos) -> {
            if (shot == BUILD_AT) {
                build(player);
            }
            report(player, shot);
        }))));
    }

    private static void scene(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        base = player.blockPosition();
        CHESTS.clear();
        // Survival and empty hands: a creative player builds for free, and then no chest is asked for stone.
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player)
                .flatMap(handler -> handler.findFirstCurio(ModItems.PERSONAL_WRIGHTPORT.get())).ifPresent(found -> found.stack().setCount(0));
        DevShotSteps.research(player, true, ResearchNode.values());
        level.setDayTime(6000L);
        level.setWeatherParameters(20000, 0, false, false);
        for (BlockPos at : BlockPos.betweenClosed(base.offset(-8, -1, -2), base.offset(8, 9, 13))) {
            level.setBlockAndUpdate(at, (at.getY() < base.getY() ? Blocks.SMOOTH_STONE : Blocks.AIR).defaultBlockState());
        }
        level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(base).inflate(16.0D), entity -> !(entity instanceof ServerPlayer))
                .forEach(net.minecraft.world.entity.Entity::discard);

        BlockPos home = base.offset(0, 0, 6);
        level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        WrightportBlockEntity port = (WrightportBlockEntity) level.getBlockEntity(home);
        port.assignOwner(player.getUUID(), player.getGameProfile().getName());
        Swarm swarm = Swarm.EMPTY;
        swarm = swarm.addUnit(Loadout.SCOUT, "Ada").addUnit(Loadout.SCOUT, "Bo");
        Loadout ranger = new Loadout(WrightTier.RANGER, WrightTier.RANGER, WrightTier.RANGER, WrightTier.RANGER);
        swarm = swarm.addUnit(ranger, "Cy").addUnit(ranger, "Di");
        port.setSwarm(swarm);
        port.energyStorage().loadAmount(1_000_000);

        chest(player, "dump", -4, 4, ChestRole.DUMP, null, new ItemStack(Items.IRON_INGOT, 20), new ItemStack(Items.GOLD_INGOT, 12),
                new ItemStack(Items.COBBLESTONE, 48), new ItemStack(Items.STONE, 30), new ItemStack(Items.COAL, 40),
                new ItemStack(Items.OAK_PLANKS, 16), new ItemStack(Items.DIRT, 10));
        chest(player, "metals", -2, 9, ChestRole.STORAGE, ChestFilter.remember(List.of()), new ItemStack(Items.IRON_INGOT, 1), new ItemStack(Items.GOLD_INGOT, 1));
        chest(player, "stone", 2, 9, ChestRole.STORAGE, ChestFilter.remember(List.of()), new ItemStack(Items.COBBLESTONE, 1), new ItemStack(Items.STONE, 16));
        chest(player, "anything", 4, 7, ChestRole.STORAGE, null, new ItemStack(Items.COAL, 40));
        chest(player, "supply", 4, 4, ChestRole.SUPPLY, null, new ItemStack(Items.GLASS, 16));
        chest(player, "request", -4, 8, ChestRole.REQUEST, ChestFilter.request(Map.of(ResourceLocation.parse("minecraft:coal"), 64)));
        chest(player, "untagged", 0, 3, null, null, new ItemStack(Items.DIAMOND, 10), new ItemStack(Items.COAL, 32), new ItemStack(Items.COBBLESTONE, 20));

        // Up on a glass plate, looking down over the chests.
        BlockPos stand = base.offset(0, 6, -1);
        for (BlockPos at : BlockPos.betweenClosed(stand.offset(-1, -1, -1), stand.offset(1, -1, 1))) {
            level.setBlockAndUpdate(at, Blocks.GLASS.defaultBlockState());
        }
        player.teleportTo(level, stand.getX() + 0.5D, stand.getY(), stand.getZ() + 0.5D, 0.0F, 38.0F);
        WrightsMod.LOGGER.info("QA chests: scene at {}, {}, {}", base.getX(), base.getY(), base.getZ());
    }

    private static void chest(ServerPlayer player, String name, int x, int z, ChestRole role, ChestFilter filter, ItemStack... stacks) {
        ServerLevel level = player.serverLevel();
        BlockPos at = base.offset(x, 0, z);
        level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
        Container chest = (Container) level.getBlockEntity(at);
        for (int slot = 0; slot < stacks.length; slot++) {
            chest.setItem(slot, stacks[slot]);
        }
        CHESTS.put(name, at);
        if (role != null) {
            var result = StorageNets.tag(player, level, at, role, filter);
            WrightsMod.LOGGER.info("QA chests: tag {} as {}: {}", name, role, result.ok() ? "ok" : result);
        }
    }

    /** A two by two by two cube of stone beside the port. The stone is only in the stone chest. */
    private static void build(ServerPlayer player) {
        var local = Shapes.bounds(Shapes.Kind.CUBE, BlockPos.ZERO, 2, 2, 2, false, 0, 0);
        BlockPos center = base.offset(-1, -local.min().getY(), 2);
        var box = Shapes.bounds(Shapes.Kind.CUBE, center, 2, 2, 2, false, 0, 0);
        boolean ok = ShapeJobs.startShapeBuild(player, box.min(), box.max(), center, Shapes.Kind.CUBE.ordinal(), 2, 2, 2, 0, 0,
                Shapes.PIVOT_CENTER, false, false, "minecraft:stone", 0, 1, 1L, "", false, false, "", false, 2, false, false);
        WrightsMod.LOGGER.info("QA chests: build started {} from {} to {}", ok, box.min().toShortString(), box.max().toShortString());
    }

    private static void report(ServerPlayer player, int shot) {
        ServerLevel level = player.serverLevel();
        StringBuilder line = new StringBuilder();
        CHESTS.forEach((name, at) -> {
            Map<String, Integer> counts = new TreeMap<>();
            if (level.getBlockEntity(at) instanceof Container chest) {
                for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                    ItemStack stack = chest.getItem(slot);
                    if (!stack.isEmpty()) {
                        counts.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath(), stack.getCount(), Integer::sum);
                    }
                }
            }
            line.append(' ').append(name).append(counts);
        });
        GlobalPos home = GlobalPos.of(level.dimension(), base.offset(0, 0, 6));
        var trips = StorageLedger.get(level.getServer()).trips().stream().filter(trip -> trip.port().equals(home)).toList();
        int carried = trips.stream().mapToInt(trip -> trip.carried()).sum();
        var jobs = SchematicLibrary.get(level.getServer()).jobsFor(player.getUUID()).stream().filter(job -> !job.finished()).toList();
        StringBuilder states = new StringBuilder();
        jobs.forEach(job -> states.append(job.awaitingDrones() ? 'w' : job.paused() ? 'p' : job.queued() ? 'q' : 'r').append(job.crewUnits().size()));
        line.append(" jobstates ").append(states);
        int flyers = level.getEntitiesOfClass(DroneEntity.class, new AABB(base).inflate(24.0D)).size();
        int stone = 0;
        for (BlockPos at : BlockPos.betweenClosed(base.offset(-4, 0, 0), base.offset(2, 3, 3))) {
            stone += level.getBlockState(at).is(Blocks.STONE) ? 1 : 0;
        }
        int energy = level.getBlockEntity(home.pos()) instanceof WrightportBlockEntity port ? port.energyStored() : -1;
        int held = 0;
        for (ItemStack stack : player.getInventory().items) {
            held += stack.getCount();
        }
        WrightsMod.LOGGER.info("QA chests: shot {} hauls {} carrying {} flyers {} jobs {} built {} energy {} player holds {} |{}",
                shot, trips.size(), carried, flyers, jobs.size(), stone, energy, held, line);
    }
}
