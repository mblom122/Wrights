package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.blueprint.BoxEdits;
import com.wrights.blueprint.MineBoxes;
import com.wrights.blueprint.MineLaunch;
import com.wrights.blueprint.MirrorLaunch;
import com.wrights.dig.DigMode;
import com.wrights.dig.DigRules;
import com.wrights.item.ControllerItem;
import com.wrights.logistics.SafeGive;
import com.wrights.network.BlueprintNetwork;
import com.wrights.network.BlueprintPayloads;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.util.Messages;

/**
 * Harvest crystals: a digging job that does not end. The player picks budding blocks, one or many at a time. The job watches
 * the few places where their crystals can stand, sends a free wright as soon as one is full-grown, and holds none meanwhile.
 */
public final class HarvestJobs {
    /** What a harvest takes: crystals that are full-grown. Packs can add more. */
    public static final TagKey<Block> CLUSTERS = tag("crystal_clusters");
    /** What crystals grow on. A harvest never takes it, and only starts where there is some, or a crystal. */
    public static final TagKey<Block> BUDS = tag("crystal_buds");
    /** Longest side of what is picked at once. A geode is at most about 17 across. */
    public static final int MAX_SIDE = 33;
    /** Longest side of all that one job looks after. */
    static final int MAX_SPAN = 64;
    private static final int MAX_AREAS = 256;
    /** A pick with no more than this many blocks between it and a harvest becomes part of it. */
    static final int NEAR = 4;
    /** How often the places are looked at. */
    static final int WATCH_TICKS = 20;
    /** How often it looks for new blocks to watch. */
    static final int REFRESH_TICKS = 600;
    /** How long a crystal the wrights could not take is left alone. */
    static final int SKIP_TICKS = 6_000;
    private static final int HELD_TICKS = 20;

    private HarvestJobs() {
    }

    private static TagKey<Block> tag(String name) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, name));
    }

    /** Whether a harvest works on this: a crystal, or what crystals grow on. */
    public static boolean target(net.minecraft.world.level.block.state.BlockState state) {
        return state.is(CLUSTERS) || state.is(BUDS);
    }

    public static void start(ServerPlayer player, BlueprintPayloads.HarvestArea payload) {
        if (!ControllerItem.isHeld(player) || WrightsConfig.refuse(player, WrightsConfig.allowMining())
                || Research.refuse(player, ResearchNode.HARVEST)
                || !BoxEdits.inWorld(payload.min()) || !BoxEdits.inWorld(payload.max())) {
            return;
        }
        int[] box = MineBoxes.span(payload.min().getX(), payload.min().getY(), payload.min().getZ(),
                payload.max().getX(), payload.max().getY(), payload.max().getZ());
        if (!MineBoxes.fits(box, MAX_SIDE, MAX_SIDE * MAX_SIDE * MAX_SIDE)) {
            return;
        }
        double reach = WrightsConfig.MAX_RANGE.getAsInt();
        if (MineBoxes.distanceSqr(box, player.getX(), player.getEyeY(), player.getZ()) > reach * reach) {
            Messages.actionBar(player, "message.wrights.place_out_of_range");
            return;
        }
        ServerLevel level = player.serverLevel();
        BlockPos min = new BlockPos(box[0], box[1], box[2]);
        BlockPos max = new BlockPos(box[3], box[4], box[5]);
        if (find(level, min, max, CLUSTERS).isEmpty() && find(level, min, max, BUDS).isEmpty()) {
            Messages.actionBar(player, "message.wrights.harvest_none");
            return;
        }
        SchematicLibrary library = SchematicLibrary.get(player.getServer());
        BlueprintSessions.BlueprintSession session = BlueprintSessions.get(player);
        DigMode mode = DigRules.allowed(player, payload.mode());
        // Shards are what it is for, also when digging is set to give nothing.
        mode = mode.keeps() ? mode : DigMode.KEEP;
        List<BuildJob> here = library.jobsFor(player.getUUID()).stream()
                .filter(job -> !job.finished() && job.harvests() && job.dimension().equals(level.dimension())).toList();
        if (here.stream().anyMatch(job -> job.harvestAreas().stream().anyMatch(area -> apart(area, box, true) == 0))) {
            Messages.actionBar(player, "message.wrights.harvest_already");
            return;
        }
        for (BuildJob job : here) {
            if (job.digMode() == mode && java.util.Objects.equals(job.supplyPos(), session.supplyPos()) && joins(job, box)) {
                job.harvestAreas().removeIf(area -> apart(box, area, true) == 0);
                job.harvestAreas().add(box);
                job.harvestSpots.forget();
                if (job.resting()) {
                    fit(level, job);
                    job.lookAgain(0);
                }
                library.setDirty();
                com.wrights.sound.WrightSounds.jobConfirmed(player);
                Messages.actionBar(player, "message.wrights.harvest_added", growing(level, job));
                BlueprintNetwork.syncJobs(player);
                return;
            }
        }
        if (!JobManager.jobSlotOpen(player, library)) {
            return;
        }
        Schematic none = crystals(level, min, max, List.of());
        library.putSchematic(none);
        BuildJob job = BuildJob.paste(player.getUUID(), player.getUUID(), level.dimension(), min, none.id(), 0);
        job.setMining(true);
        job.setDigMode(mode);
        job.setBlueprintName(MineLaunch.TITLE_HARVEST);
        job.harvestAreas().add(box);
        fit(level, job);
        job.setSupply(session.supplyPos(), session.supplyDimension());
        job.setHarvestCrew(payload.drones());
        CrewRoster.settleChoice(player, library, job);
        job.rest(0);
        library.addJob(job);
        JobAnnouncements.noteHistory(player, library, job, JobEventLog.LAUNCHED, Component.translatable("history.wrights.harvest_started").getString());
        com.wrights.sound.WrightSounds.jobConfirmed(player);
        Messages.actionBar(player, "message.wrights.harvest_started");
        BlueprintNetwork.syncJobs(player);
    }

    /** A stopped harvest from the list of finished jobs goes on. */
    static void again(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        if (!JobManager.jobSlotOpen(player, library)) {
            return;
        }
        ServerLevel level = player.getServer().getLevel(job.dimension());
        job.restart();
        if (level != null) {
            fit(level, job);
        }
        job.rest(0);
        library.setDirty();
        BlueprintNetwork.syncJobs(player);
        Messages.actionBar(player, "message.wrights.harvest_started");
    }

    /** Whether that pick can be a part of this job: it is near something it looks after, and the whole stays small enough. */
    private static boolean joins(BuildJob job, int[] box) {
        List<int[]> all = new ArrayList<>(job.harvestAreas());
        all.add(box);
        return all.size() <= MAX_AREAS && MineBoxes.fits(MineBoxes.bounds(all), MAX_SPAN, Integer.MAX_VALUE)
                && job.harvestAreas().stream().anyMatch(area -> apart(area, box, false) <= NEAR);
    }

    /** Blocks between two boxes, 0 when they touch or overlap. With {@code inside}, 0 only when the second lies within the first. */
    private static int apart(int[] one, int[] two, boolean inside) {
        int most = 0;
        for (int axis = 0; axis < 3; axis++) {
            most = Math.max(most, inside ? Math.max(one[axis] - two[axis], two[axis + 3] - one[axis + 3])
                    : Math.max(one[axis] - two[axis + 3], two[axis] - one[axis + 3]) - 1);
        }
        return most;
    }

    /** The job's box: all it looks after, and one block more for the crystals on the outside. */
    private static void fit(ServerLevel level, BuildJob job) {
        if (job.harvestAreas().isEmpty()) {
            return;
        }
        int[] box = MineBoxes.bounds(job.harvestAreas());
        int bottom = Math.max(level.getMinBuildHeight(), box[1] - 1);
        int top = Math.min(level.getMaxBuildHeight() - 1, box[4] + 1);
        job.setHarvestBox(new BlockPos(box[0] - 1, bottom, box[2] - 1), box[3] - box[0] + 3, top - bottom + 1, box[5] - box[2] + 3);
        job.setAnchor(new BlockPos((box[0] + box[3]) / 2, (box[1] + box[4]) / 2, (box[2] + box[5]) / 2));
    }

    /** How many blocks that crystals grow on it looks after. */
    static int growing(ServerLevel level, BuildJob job) {
        return job.harvestSpots.refresh(level, job.harvestAreas(), level.getServer().getTickCount());
    }

    /**
     * Whether another job has to wait for this one to leave the place. A harvest is only there while wrights are, and two
     * harvests never are in each other's way: a crystal one of them took is simply gone for the other.
     */
    static boolean inTheWay(BuildJob job, @Nullable BuildJob other) {
        return !job.harvests() || CrewRoster.holdsWrights(job) && (other == null || !other.harvests());
    }

    /** Called at the top of a harvest's tick. False when there is nothing more to do in it. */
    static boolean ready(ServerLevel level, ServerPlayer player, SchematicLibrary library, BuildJob job) {
        if (job.paused()) {
            return !job.resting();
        }
        int now = level.getServer().getTickCount();
        if (!job.harvestHeld().isEmpty()) {
            if (now % HELD_TICKS == 0) {
                List<ItemStack> held = new ArrayList<>(job.harvestHeld());
                job.harvestHeld().clear();
                store(level, player, job, job.hands().isEmpty() ? null : job.hands().getFirst(), held);
                library.setDirty();
            }
            if (!job.harvestHeld().isEmpty()) {
                if (job.waitKind() != BuildJob.WAIT_FULL) {
                    DroneFleet.stall(level, player, library, job, BuildJob.WAIT_FULL);
                }
                return false;
            }
        }
        if (!job.resting()) {
            return true;
        }
        if (now >= job.harvestLook()) {
            look(level, player, library, job);
        }
        return false;
    }

    private static void look(ServerLevel level, ServerPlayer player, SchematicLibrary library, BuildJob job) {
        int now = level.getServer().getTickCount();
        List<BlockPos> grown = job.harvestSpots.grown(level, job.harvestAreas(), now,
                pos -> MirrorLaunch.accepts(level, pos, null, true) && level.mayInteract(player, pos));
        if (grown.isEmpty()) {
            job.lookAgain(now + WATCH_TICKS);
            return;
        }
        Schematic crystals = crystals(level, job.min(), job.min().offset(job.clipX() - 1, job.clipY() - 1, job.clipZ() - 1), grown);
        UUID before = job.schematicId();
        library.putSchematic(crystals);
        // One crystal is work for one wright.
        int room = Math.max(1, CrewRoster.crewRoom(crystals, job));
        job.harvestNext(crystals.id(), grown.size(), job.harvestCrew() > 0 ? Math.min(job.harvestCrew(), room) : room);
        library.removeSchematic(before);
        BlueprintNetwork.showJobHologram(player, job, crystals);
        BlueprintNetwork.syncJobs(player);
    }

    /** All that was ready is taken. The wrights go on to other work or home. */
    static void rest(MinecraftServer server, SchematicLibrary library, ServerPlayer player, BuildJob job) {
        ServerLevel level = server.getLevel(job.dimension());
        int now = server.getTickCount();
        JobManager.freeCrew(server, player, library, job);
        if (level != null) {
            // What still stands could not be taken. Without this a wright would come back for it every second.
            library.schematic(job.schematicId()).ifPresent(crystals -> crystals.entries().forEach(entry -> {
                BlockPos pos = job.min().offset(entry.x(), entry.y(), entry.z());
                if (level.isLoaded(pos) && level.getBlockState(pos).is(CLUSTERS)) {
                    job.harvestSpots.leave(pos, now);
                }
            }));
            fit(level, job);
        }
        job.rest(now + WATCH_TICKS);
        library.setDirty();
        BlueprintNetwork.clearJobHologram(player, job.id());
        BlueprintNetwork.syncJobs(player);
    }

    /** Where digging sends its finds. What there is no room for stays with the job, which then waits. */
    static void store(ServerLevel level, ServerPlayer player, BuildJob job, @Nullable BuildJob.Hand hand, List<ItemStack> stacks) {
        for (ItemStack left : JobSupply.storeReturns(level, player, job, hand, stacks)) {
            ItemStack rest = SafeGive.give(player, left);
            if (!rest.isEmpty()) {
                job.harvestHeld().add(rest);
            }
        }
    }

    /** The job is over: the player gets what it still holds, at their feet when there is no room. */
    static void giveHeld(ServerPlayer player, BuildJob job) {
        List<ItemStack> held = new ArrayList<>(job.harvestHeld());
        job.harvestHeld().clear();
        held.forEach(player.getInventory()::placeItemBackInInventory);
    }

    private static Schematic crystals(ServerLevel level, BlockPos min, BlockPos max, List<BlockPos> grown) {
        List<Schematic.Entry> entries = new ArrayList<>(grown.size());
        for (BlockPos pos : grown) {
            entries.add(new Schematic.Entry((short) (pos.getX() - min.getX()), (short) (pos.getY() - min.getY()), (short) (pos.getZ() - min.getZ()),
                    level.getBlockState(pos), false));
        }
        return new Schematic(UUID.randomUUID(), MineLaunch.TITLE_HARVEST, max.getX() - min.getX() + 1, max.getY() - min.getY() + 1, max.getZ() - min.getZ() + 1,
                entries, min, max, level.dimension().location().toString(), 0, 0, 0, true);
    }

    /** Blocks of that kind in the box, in chunks that are loaded. Parts of the world without any are passed over at once. */
    static List<BlockPos> find(ServerLevel level, BlockPos min, BlockPos max, TagKey<Block> kind) {
        List<BlockPos> found = new ArrayList<>();
        int bottom = Math.max(min.getY(), level.getMinBuildHeight());
        int top = Math.min(max.getY(), level.getMaxBuildHeight() - 1);
        for (int cx = min.getX() >> 4; cx <= max.getX() >> 4; cx++) {
            for (int cz = min.getZ() >> 4; cz <= max.getZ() >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                for (int cy = top >> 4; chunk != null && cy >= bottom >> 4; cy--) {
                    LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(cy));
                    if (section.hasOnlyAir() || !section.maybeHas(state -> state.is(kind))) {
                        continue;
                    }
                    BlockPos from = SectionPos.of(cx, cy, cz).origin();
                    for (int y = Math.min(top, from.getY() + 15); y >= Math.max(bottom, from.getY()); y--) {
                        for (int x = Math.max(min.getX(), from.getX()); x <= Math.min(max.getX(), from.getX() + 15); x++) {
                            for (int z = Math.max(min.getZ(), from.getZ()); z <= Math.min(max.getZ(), from.getZ() + 15); z++) {
                                BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
                                if (state.is(kind)) {
                                    found.add(new BlockPos(x, y, z));
                                }
                            }
                        }
                    }
                }
            }
        }
        return found;
    }
}
