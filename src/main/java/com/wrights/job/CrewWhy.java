package com.wrights.job;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.item.WrightportBlockItem;
import com.wrights.crew.CrewBook;
import com.wrights.crew.CrewChoice;
import com.wrights.drone.ManageLock;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightLedger;
import com.wrights.drone.Wrightports;
import com.wrights.item.PersonalWrightportItem;
import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.Ids;
import com.wrights.schematic.SchematicLibrary;

/**
 * Why a job waits, worked out from the wrights that may go on it, with the same rule that decides who joins
 * ({@link CrewRoster#homeStop}). A job that waits always has a reason, and the reason says what the player can do.
 */
final class CrewWhy {
    /** What keeps one wright from a job. The first are those that end by themselves, and then those that are easiest to put right. */
    enum Stop {
        BUSY, RETURNING, CARRYING, BLOCKED, POWER, ITEMS, HANGAR_OPEN, STORAGE, GEAR, PART, WEAK, PLAYER_FAR, WORN, PACKED, OWN_ONLY, STAYS, PORT_FAR, PLAYER_WORLD, PORT_WORLD, MISSING;

        /** It comes back by itself. */
        boolean passes() {
            return this == BUSY || this == RETURNING || this == CARRYING;
        }

        String key() {
            return "message.wrights.crew_why_" + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Where a wright is. {@code level} is null when the player has it with them. */
    private record Place(Swarm.Unit unit, @Nullable ServerLevel level, @Nullable BlockPos port, @Nullable Stop away) {
    }

    /** What to tell, and the port it is about, when that can be shown. */
    record Why(@Nullable Stop stop, Component text, @Nullable BlockPos port) {
    }

    private static final String OTHER_WORK = "message.wrights.crew_other_work";

    private CrewWhy() {
    }

    /** Null when somebody is on it, or can go now. */
    @Nullable
    static Why of(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        if (level != null && !JobManager.instant(player) && blocked(level, job)) {
            return new Why(Stop.BLOCKED, Component.translatable(Stop.BLOCKED.key()), CrewHomes.door(level, job.hands().getFirst()));
        }
        if (level == null || JobManager.instant(player) || job.resting() || !CrewRoster.usesDrones(job) || CrewRoster.holdsWrights(job)) {
            return null;
        }
        CrewChoice wish = CrewRoster.wishFor(player, library, job);
        if (job.undoing()) {
            return CrewRoster.freeAreSetToOther(player, library, job, wish) ? say(OTHER_WORK) : null;
        }
        java.util.Set<UUID> others = CrewRoster.setToOther(player, library, job, wish);
        CrewChoice choice = wish.without(others);
        boolean only = choice.works() == CrewChoice.Mode.ONLY;
        boolean queued = job.queued() && !job.paused();
        if (queued && CrewRoster.atWorkingCap(player, library, job)) {
            return say("message.wrights.crew_why_limit");
        }
        if (queued && JobManager.areaBlocksStart(library, job)) {
            return say("message.wrights.crew_why_overlap");
        }
        // One that is refused at once, and not put in the queue, has its own words, unless it is the choice that keeps it.
        Map<UUID, Place> places = places(player);
        Collection<UUID> may = (only ? choice.chosen() : places.keySet()).stream().filter(choice::allows).toList();
        Component better = CrewRoster.needsBetter(library, job);
        if (may.isEmpty() && places.isEmpty() && queued && better != null) {
            return new Why(Stop.WEAK, better, null);
        }
        if (may.isEmpty() && others.stream().anyMatch(places::containsKey) || CrewRoster.freeAreSetToOther(player, library, job, wish)) {
            return say(OTHER_WORK);
        }
        if (may.isEmpty()) {
            return !places.isEmpty() ? say("message.wrights.crew_none_may") : queued ? say("menu.wrights.why_no_wrights") : null;
        }
        if (!only && !queued) {
            return null;
        }
        Stop best = null;
        List<UUID> who = new ArrayList<>();
        DroneFleet.Owed[] owed = new DroneFleet.Owed[1];
        CrewHomes homes = new CrewHomes(player, level, job);
        for (UUID wright : may) {
            Stop stop = stop(player, library, level, job, wright, places.get(wright), owed, homes);
            if (stop == null) {
                return null;
            }
            if (best == null || stop.compareTo(best) < 0 && !(best.passes() && stop.passes())) {
                best = stop;
                who.clear();
            }
            if (stop == best || best.passes() && stop.passes()) {
                who.add(wright);
            }
        }
        return new Why(best, text(player, library, job, best, who, only, places), places.get(who.get(0)) == null ? null : places.get(who.get(0)).port);
    }

    /** It has wrights, and all of them are at home in ports with something above them. */
    static boolean blocked(ServerLevel level, BuildJob job) {
        return !job.finished() && !job.hands().isEmpty() && job.hands().stream().allMatch(hand -> hand.entityId == null && !WrightHomes.canLaunch(level, CrewHomes.door(level, hand)));
    }

    private static Why say(String key) {
        return new Why(null, Component.translatable(key), null);
    }

    /** What a job says that waits for storage, or null for another kind. */
    @Nullable
    static Component waits(int kind) {
        String id = kind == BuildJob.WAIT_CHUNK ? "chunk" : BuildJob.storageWait(kind);
        return id == null ? null : Component.translatable("menu.wrights.why_" + id);
    }

    private static Component text(ServerPlayer player, SchematicLibrary library, BuildJob job, Stop stop, List<UUID> who, boolean only, Map<UUID, Place> places) {
        if (stop == Stop.ITEMS) {
            return Component.translatable("menu.wrights.why_items");
        }
        Place first = stop == Stop.STORAGE ? places.get(who.get(0)) : null;
        if (first != null && first.level != null && first.port != null) {
            BuildJob.PortWait room = job.portWaits.get(first.port);
            Component storage = room == null ? JobSupply.portProblem(first.level, player, first.port) : waits(room.kind());
            // Without a chest it says whose port needs one.
            if (storage != null && com.wrights.logistics.PortStorage.of(first.level, first.port).missing(
                    com.wrights.storage.ItemSource.linkOf(player)) != com.wrights.logistics.PortStorage.Problem.NO_CHEST) {
                return storage;
            }
        }
        if (stop == Stop.WEAK) {
            return CrewRoster.tooWeak(library, job, places.get(who.get(0)).unit);
        }
        if (stop.passes() && !only) {
            Component better = CrewRoster.needsBetter(library, job);
            if (better != null) {
                return better;
            }
            return Component.translatable("menu.wrights.why_queued");
        }
        if (stop == Stop.POWER && (who.size() > 1 || !only && CrewBook.get(player.level().getServer()).called(player.getUUID(), who.get(0)).isEmpty())) {
            return Component.translatable(stop.key() + (who.size() == 1 ? "_yours" : only ? "_chosen" : "_all"));
        }
        Component called = name(player, who.get(0), only);
        if (stop.passes() && who.size() > 1) {
            return who.size() == 2 ? Component.translatable("message.wrights.crew_waits_two", called, name(player, who.get(1), only))
                    : Component.translatable("message.wrights.crew_waits_many", called, who.size() - 1);
        }
        return Component.translatable(stop == Stop.GEAR ? stop.key() + "_" + job.digMode().id() : stop.key(), called);
    }

    private static Component name(ServerPlayer player, UUID wright, boolean chosen) {
        String name = CrewBook.get(player.level().getServer()).called(player.getUUID(), wright);
        return name.isEmpty() ? Component.translatable(chosen ? "message.wrights.crew_why_someone" : "message.wrights.crew_why_yours") : Component.literal(name);
    }

    /** Those of a port's wrights that could go on the job now, when nobody asks who may. */
    static List<UUID> ready(ServerPlayer player, SchematicLibrary library, ServerLevel level, BuildJob job, BlockPos port, List<Swarm.Unit> units) {
        DroneFleet.Owed[] owed = new DroneFleet.Owed[1];
        CrewHomes homes = new CrewHomes(player, level, job);
        return units.stream().filter(unit -> stop(player, library, level, job, unit.id(), new Place(unit, level, port, null), owed, homes) == null).map(Swarm.Unit::id).toList();
    }

    /** What keeps this wright from the job now, or null when it can go. */
    @Nullable
    private static Stop stop(ServerPlayer player, SchematicLibrary library, ServerLevel level, BuildJob job, UUID wright, @Nullable Place place, DroneFleet.Owed[] owed, CrewHomes homes) {
        if (place == null) {
            return Stop.MISSING;
        }
        if (place.away != null) {
            return place.away;
        }
        if (place.level != null && place.level != level) {
            return Stop.PORT_WORLD;
        }
        if (place.level == null && player.level() != level) {
            return Stop.PLAYER_WORLD;
        }
        if (!place.unit.parts().complete()) {
            return Stop.PART;
        }
        if (!CrewRoster.suits(job, place.unit)) {
            return Stop.GEAR;
        }
        if (CrewRoster.tooWeak(library, job, place.unit) != null) {
            return Stop.WEAK;
        }
        Stop home = CrewRoster.homeStop(player, level, job, place.port);
        if (home != null && !(home == Stop.STORAGE && homes.helps(place.unit, place.port))) {
            return home;
        }
        if (CrewRoster.staysAway(player, level, job, place.port, wright)) {
            return Stop.STAYS;
        }
        if (CrewRoster.carries(player, wright)) {
            return Stop.CARRYING;
        }
        if (CrewRoster.onAnotherJob(player, library, job.id(), wright) || CrewRoster.atOtherWork(player, wright)) {
            return Stop.BUSY;
        }
        if (WrightFlights.isReturning(wright)) {
            return Stop.RETURNING;
        }
        if (place.level == null && ManageLock.blocks(player, wright)) {
            return Stop.HANGAR_OPEN;
        }
        if (!WrightHomes.canLaunch(level, place.port)) {
            return Stop.BLOCKED;
        }
        if (!CrewRoster.hasPower(player, job, place.unit, place.port, homes)) {
            return Stop.POWER;
        }
        if (owed[0] == null) {
            owed[0] = CrewRoster.owedLately(library, level, job);
        }
        return CrewRoster.canPay(player, level, job, place.port, owed[0]) || homes.helps(place.unit, place.port) ? null : Stop.ITEMS;
    }

    /** All the player's wrights that can be seen now: worn, in placed ports that are loaded, and in ports they carry. */
    private static Map<UUID, Place> places(ServerPlayer player) {
        Map<UUID, Place> places = new java.util.LinkedHashMap<>();
        for (Swarm.Unit unit : Wrightports.swarm(player).units()) {
            places.put(unit.id(), new Place(unit, null, null, null));
        }
        Map<String, ServerLevel> levels = new HashMap<>();
        for (WrightLedger.Placed placed : WrightLedger.get(player.level().getServer()).listed(player.getUUID())) {
            ServerLevel level = levels.computeIfAbsent(placed.dimension(), id -> {
                ResourceLocation at = ResourceLocation.tryParse(id);
                return at == null ? null : player.level().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, at));
            });
            if (level != null && com.wrights.drone.PortMoves.sends(level, placed.pos()) && level.getBlockEntity(placed.pos()) instanceof WrightportBlockEntity port && player.getUUID().equals(port.owner())) {
                for (Swarm.Unit unit : port.swarm().units()) {
                    places.putIfAbsent(unit.id(), new Place(unit, level, placed.pos(), null));
                }
            }
        }
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            Stop stop = stack.getItem() instanceof PersonalWrightportItem ? Stop.WORN : stack.getItem() instanceof WrightportBlockItem ? Stop.PACKED : null;
            if (stop != null) {
                for (Swarm.Unit unit : Swarm.from(stack).units()) {
                    places.putIfAbsent(unit.id(), new Place(unit, null, null, stop));
                }
            }
        }
        return places;
    }

    /** Lets the port the words are about blink for the player. */
    static void show(ServerPlayer player, BuildJob job, Why why) {
        if (why.port != null && (why.stop == Stop.STORAGE || why.stop == Stop.PORT_FAR || why.stop == Stop.GEAR || why.stop == Stop.PART || why.stop == Stop.POWER || why.stop == Stop.BLOCKED)) {
            boolean covers = why.stop != Stop.PORT_FAR;
            PacketDistributor.sendToPlayer(player, new BlueprintPayloads.PortGlow(Ids.of(job.dimension()).toString(), why.port, covers, covers ? job.min() : BlockPos.ZERO));
        }
    }
}
