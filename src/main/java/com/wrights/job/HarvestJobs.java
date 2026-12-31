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
import com.wrights.platform.Ids;
import com.wrights.platform.Levels;
import com.wrights.platform.Players;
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
    /** Longest side of an area, and of all that one job looks after. A geode is at most about 17 across. */
    public static final int MAX_SPAN = 64;
    /** The most blocks in one area. */
    public static final int MAX_BLOCKS = 33 * 33 * 33;
    /** Longest name of a harvest. */
    public static final int MAX_NAME = 32;
    private static final int MAX_AREAS = 256;
    /** A pick with no more than this many blocks between it and a harvest becomes part of it. */
    static final int NEAR = 4;
    /** How often the places are looked at. */
    static final int WATCH_TICKS = 20;
    /** How often it looks for new blocks to watch. */
    static final int REFRESH_TICKS = 600;
    /** How long a crystal the wrights could not take is left alone. */
    static final int SKIP_TICKS = 6_000;

    private HarvestJobs() {
    }

    private static TagKey<Block> tag(String name) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, name));
    }

    /** Whether a harvest works on this: a crystal, or what crystals grow on. */
    public static boolean target(net.minecraft.world.level.block.state.BlockState state) {
        return state.is(CLUSTERS) || state.is(BUDS);
    }

    /** Whether that box is small enough for one harvest. */
    public static boolean fits(int[] box) {
        return MineBoxes.fits(box, MAX_SPAN, MAX_BLOCKS);
    }

    /** The area the player picked in the world they are in, or null when it may not be one. Says why. */
    @Nullable
    private static int[] picked(ServerPlayer player, BlockPos one, BlockPos other) {
        if (!ControllerItem.isHeld(player) || WrightsConfig.refuse(player, WrightsConfig.allowMining())
                || Research.refuse(player, ResearchNode.HARVEST) || !BoxEdits.inWorld(one) || !BoxEdits.inWorld(other)) {
            return null;
        }
        int[] box = MineBoxes.span(one.getX(), one.getY(), one.getZ(), other.getX(), other.getY(), other.getZ());
        if (!fits(box)) {
            Messages.actionBar(player, "message.wrights.harvest_too_big", MAX_SPAN, MAX_BLOCKS);
            return null;
        }
        double reach = WrightsConfig.MAX_RANGE.getAsInt();
        if (MineBoxes.distanceSqr(box, player.getX(), player.getEyeY(), player.getZ()) > reach * reach) {
            Messages.actionBar(player, "message.wrights.place_out_of_range");
            return null;
        }
        BlockPos min = new BlockPos(box[0], box[1], box[2]);
        BlockPos max = new BlockPos(box[3], box[4], box[5]);
        if (find(Players.level(player), min, max, CLUSTERS).isEmpty() && find(Players.level(player), min, max, BUDS).isEmpty()) {
            Messages.actionBar(player, "message.wrights.harvest_none");
            return null;
        }
        return box;
    }

    public static void start(ServerPlayer player, BlueprintPayloads.HarvestArea payload) {
        int[] box = picked(player, payload.min(), payload.max());
        if (box == null) {
            return;
        }
        ServerLevel level = Players.level(player);
        BlockPos min = new BlockPos(box[0], box[1], box[2]);
        BlockPos max = new BlockPos(box[3], box[4], box[5]);
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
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
            if (!payload.corners() && !job.harvestCorners() && job.digMode() == mode && java.util.Objects.equals(job.supplyPos(), session.supplyPos()) && joins(job, box)) {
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
        job.setHarvestName(freeName(library.jobsFor(player.getUUID())));
        job.setHarvestCorners(payload.corners());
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
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        job.restart();
        if (level != null) {
            fit(level, job);
        }
        job.rest(0);
        library.setDirty();
        BlueprintNetwork.syncJobs(player);
        Messages.actionBar(player, "message.wrights.harvest_started");
    }

    // ------------------------------------------------------------------ names, and changes to one that goes on

    /** "Harvest 1", or the lowest number none of those has. */
    private static String freeName(java.util.Collection<BuildJob> jobs) {
        java.util.Set<String> taken = new java.util.HashSet<>();
        jobs.forEach(job -> taken.add(job.harvestName()));
        int number = 1;
        while (taken.contains("Harvest " + number)) {
            number++;
        }
        return "Harvest " + number;
    }

    /** Harvests from before they had names get one, in the order they were saved and those that go on first. */
    public static void nameOld(java.util.Collection<BuildJob> jobs) {
        for (boolean finished : new boolean[] {false, true}) {
            for (BuildJob job : jobs) {
                if (job.finished() == finished && job.harvests() && job.harvestName().isEmpty()) {
                    job.setHarvestName(freeName(jobs.stream().filter(other -> other.owner().equals(job.owner())).toList()));
                }
            }
        }
    }

    /** The player's own harvest when they may change it now, or null. The client may ask for anything. */
    @Nullable
    private static BuildJob mine(ServerPlayer player, UUID id) {
        if (!ControllerItem.isCarried(player)) {
            Messages.actionBar(player, "message.wrights.need_controller_carried");
            return null;
        }
        BuildJob job = SchematicLibrary.get(player.level().getServer()).job(id).orElse(null);
        if (job == null || !job.owner().equals(player.getUUID()) || job.finished() || !job.harvests()) {
            BlueprintNetwork.syncJobs(player);
            return null;
        }
        return job;
    }

    /** False when it may not be. Without a name it gets a number again. */
    public static boolean rename(ServerPlayer player, UUID id, String name) {
        BuildJob job = mine(player, id);
        if (job == null) {
            return false;
        }
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        String clean = com.wrights.drone.Swarm.cleanName(name);
        if (!clean.equals(job.harvestName())) {
            job.setHarvestName("");
            job.setHarvestName(clean.isEmpty() ? freeName(library.jobsFor(player.getUUID())) : clean);
            library.setDirty();
        }
        BlueprintNetwork.syncJobs(player);
        return true;
    }

    /** Another area for a harvest, from corner to corner. False when it may not be. */
    public static boolean move(ServerPlayer player, UUID id, BlockPos one, BlockPos other) {
        BuildJob job = mine(player, id);
        if (job == null) {
            return false;
        }
        if (!job.dimension().equals(player.level().dimension())) {
            Messages.actionBar(player, "message.wrights.harvest_other_world");
            return false;
        }
        int[] box = picked(player, one, other);
        if (box == null) {
            return false;
        }
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        if (library.jobsFor(player.getUUID()).stream().anyMatch(each -> each != job && !each.finished() && each.harvests() && each.dimension().equals(job.dimension())
                && each.harvestAreas().stream().anyMatch(area -> apart(area, box, true) == 0))) {
            Messages.actionBar(player, "message.wrights.harvest_already");
            return false;
        }
        if (job.harvestAreas().size() != 1 || !java.util.Arrays.equals(job.harvestAreas().getFirst(), box)) {
            endRound(player, library, job);
            job.harvestAreas().clear();
            job.harvestAreas().add(box);
            fit(Players.level(player), job);
        }
        job.setHarvestCorners(true);
        library.setDirty();
        com.wrights.sound.WrightSounds.jobConfirmed(player);
        Messages.actionBar(player, "message.wrights.harvest_moved", job.harvestName());
        BlueprintNetwork.syncJobs(player);
        return true;
    }

    /** Another way to dig for one harvest. False when it may not be. */
    public static boolean dig(ServerPlayer player, UUID id, DigMode mode) {
        BuildJob job = mine(player, id);
        if (job == null || WrightsConfig.refuse(player, WrightsConfig.allowMining()) || !mode.keeps() || DigRules.allowed(player, mode) != mode) {
            return false;
        }
        ResearchNode missing = mode.special() ? DigRules.missing(mode, node -> Research.has(player, node)) : null;
        if (missing != null && Research.refuse(player, missing)) {
            return false;
        }
        if (job.digMode() != mode) {
            SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
            endRound(player, library, job);
            job.setDigMode(mode);
            library.setDirty();
        }
        BlueprintNetwork.syncJobs(player);
        return true;
    }

    /** How many wrights it may have, or 0 for as many as there is work for. False when it may not be. */
    public static boolean crew(ServerPlayer player, UUID id, int wrights) {
        BuildJob job = mine(player, id);
        if (job == null) {
            return false;
        }
        if (wrights > 0 && !job.paused() && !job.resting()) {
            CrewRoster.setJobQuota(player, id, wrights);
            return true;
        }
        // Those on it stay, and one that is paused stays paused. The next round goes by the new number.
        int most = Math.min(wrights, WrightsConfig.maxWrightsPerJob(job));
        job.setHarvestCrew(most);
        job.setCrewFixed(most > 0);
        if (most > 0) {
            job.setCrewQuota(most);
        }
        SchematicLibrary.get(player.level().getServer()).setDirty();
        BlueprintNetwork.syncJobs(player);
        return true;
    }

    /**
     * The wrights on it leave as they do when all is taken, and it looks again at once. What was dug is stored already, or held
     * by the job, so nothing is on its way. Pause, count and name stay.
     */
    private static void endRound(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        if (!job.resting()) {
            JobManager.freeCrew(player.level().getServer(), player, library, job);
            BlueprintNetwork.clearJobHologram(player, job.id());
        }
        job.rest(0);
        job.harvestSpots.startOver();
    }

    /** Pauses all those jobs of the player, lets them go on or removes them, with one new list at the end. */
    public static void control(ServerPlayer player, List<UUID> jobs, int action) {
        if (action == BlueprintPayloads.JobControl.PAUSE || action == BlueprintPayloads.JobControl.RESUME || action == BlueprintPayloads.JobControl.REMOVE) {
            BlueprintNetwork.syncOnce(player, () -> new java.util.LinkedHashSet<>(jobs).forEach(job -> JobManager.control(player, job, action)));
        }
    }

    /** What the player's list shows of the areas. */
    public static com.wrights.network.RoutinePayloads.HarvestZones zones(List<BuildJob> jobs) {
        return new com.wrights.network.RoutinePayloads.HarvestZones(jobs.stream().filter(job -> !job.finished() && job.harvests() && !job.harvestAreas().isEmpty()).map(job -> {
            // Hundreds of single blocks are shown as the box around them.
            List<int[]> areas = job.harvestAreas().size() > com.wrights.network.RoutinePayloads.AREAS ? List.of(MineBoxes.bounds(job.harvestAreas())) : job.harvestAreas();
            return new com.wrights.network.RoutinePayloads.Zone(job.id(), job.digMode() == null ? DigMode.KEEP : job.digMode(), areas.stream()
                    .map(area -> new com.wrights.network.RoutinePayloads.Box(new BlockPos(area[0], area[1], area[2]), new BlockPos(area[3], area[4], area[5]))).toList(),
                    job.harvestCrew(), java.util.Optional.ofNullable(job.supplyPos()));
        }).toList());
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
        int bottom = Math.max(Levels.bottom(level), box[1] - 1);
        int top = Math.min(Levels.top(level) - 1, box[4] + 1);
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
        if (!DropRoom.unload(level, player, library, job)) {
            return false;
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
        boolean bag = JobSupply.mayUseBag(level, job, hand);
        for (ItemStack left : JobSupply.storeReturns(level, player, job, hand, stacks)) {
            if (!bag) {
                job.hold(hand.homePort, left);
                SchematicLibrary.get(level.getServer()).setDirty();
                continue;
            }
            // The bag of a player on the death screen is thrown away.
            ItemStack rest = player.isAlive() ? SafeGive.give(player, left) : left.copy();
            if (!rest.isEmpty()) {
                job.harvestHeld().add(rest);
                SchematicLibrary.get(level.getServer()).setDirty();
            }
        }
    }

    /** The player gets what jobs that are over still held, at their feet when there is no room. It waits while they are dead. */
    static void giveHeld(ServerPlayer player, SchematicLibrary library) {
        if (player.isAlive()) {
            library.takeHeld(player.getUUID()).forEach(stack -> JobSupply.giveOrDrop(player, stack));
        }
    }

    private static Schematic crystals(ServerLevel level, BlockPos min, BlockPos max, List<BlockPos> grown) {
        List<Schematic.Entry> entries = new ArrayList<>(grown.size());
        for (BlockPos pos : grown) {
            entries.add(new Schematic.Entry((short) (pos.getX() - min.getX()), (short) (pos.getY() - min.getY()), (short) (pos.getZ() - min.getZ()),
                    level.getBlockState(pos), false));
        }
        return new Schematic(UUID.randomUUID(), MineLaunch.TITLE_HARVEST, max.getX() - min.getX() + 1, max.getY() - min.getY() + 1, max.getZ() - min.getZ() + 1,
                entries, min, max, Ids.of(level.dimension()).toString(), 0, 0, 0, true);
    }

    /** Blocks of that kind in the box, in chunks that are loaded. Parts of the world without any are passed over at once. */
    static List<BlockPos> find(ServerLevel level, BlockPos min, BlockPos max, TagKey<Block> kind) {
        List<BlockPos> found = new ArrayList<>();
        int bottom = Math.max(min.getY(), Levels.bottom(level));
        int top = Math.min(max.getY(), Levels.top(level) - 1);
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
