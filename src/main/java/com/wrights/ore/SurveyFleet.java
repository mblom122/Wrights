package com.wrights.ore;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.util.Messages;
import com.wrights.crew.CrewBook;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.JobType;
import com.wrights.item.FreeWork;
import com.wrights.drone.ManageLock;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.PortMoves;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightLedger;
import com.wrights.drone.WrightModules;
import com.wrights.drone.WrightTier;
import com.wrights.entity.DroneEntity;
import com.wrights.entity.ModEntities;
import com.wrights.item.WrightModuleItem;
import com.wrights.job.CrewRoster;
import com.wrights.job.FarWrights;
import com.wrights.job.WrightFlights;
import com.wrights.logistics.HaulPlanner;
import com.wrights.logistics.Reservation;
import com.wrights.logistics.StorageLedger;
import com.wrights.network.BlueprintNetwork;
import com.wrights.platform.Chunks;
import com.wrights.platform.Entities;
import com.wrights.research.Research;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

/**
 * Sends the wrights that carry a Survey Module over the land round a port and round those it works with, one to a chunk, and puts
 * what they find in their player's ore map. Any idle wright of those ports may go, and the port it lives in pays. A chunk is read
 * while its wright flies over it, and saved and paid for in the same tick, when the sweep is done. Until then it counts as not done, whatever happens to the wright, the chunk or the world.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class SurveyFleet {
    /** What a survey is doing, or what it waits for. */
    public enum State {
        NONE, FLYING, NO_MODULE, NO_WRIGHT, NO_POWER, NOT_LOADED, BLOCKED, OTHER_WORK;

        public Component text() {
            return Component.translatable("message.wrights.survey_" + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    /** A wright in the air. @param progress how much of the chunk is done, 0 to 1 */
    public record InAir(ChunkPos chunk, float progress) {
    }

    /** Blocks over the ground. */
    private static final double HOVER = 4;
    private static final double ARRIVE_SQR = 0.36;
    private static final int LAUNCH_TICKS = 5;

    private SurveyFleet() {
    }

    // ------------------------------------------------------------------ start and stop

    /** The chunks this player may have surveyed from that port, the nearest first. */
    public static List<ChunkPos> area(ServerPlayer player, BlockPos port) {
        return SurveyArea.around(Chunks.at(port), SurveyArea.radius(node -> Research.has(player, node)));
    }

    /** The chunks this player may have surveyed from that port and from those it works with, the nearest to it first. */
    static List<ChunkPos> reach(ServerPlayer player, GlobalPos port) {
        ServerLevel level = player.level().getServer().getLevel(port.dimension());
        List<BlockPos> with = level == null ? List.of() : PortMoves.with(level, player.getUUID(), port.pos());
        if (with.size() < 2) {
            return area(player, port.pos());
        }
        int radius = SurveyArea.radius(node -> Research.has(player, node));
        Set<ChunkPos> chunks = new HashSet<>();
        with.forEach(pos -> chunks.addAll(SurveyArea.around(Chunks.at(pos), radius)));
        return chunks.stream().sorted(SurveyArea.nearest(Chunks.at(port.pos()))).toList();
    }

    /** The survey that port takes part in: its own, or that of a port it works with. Null when there is none. */
    @Nullable
    public static SurveyJob at(MinecraftServer server, GlobalPos port) {
        SurveyBook book = SurveyBook.get(server);
        SurveyJob own = book.at(port);
        if (own != null || book.jobs().isEmpty()) {
            return own;
        }
        WrightLedger ledger = WrightLedger.get(server);
        UUID owner = ledger.owner(port.dimension(), port.pos());
        List<BlockPos> with = owner == null ? List.of() : ledger.networks(owner, port.dimension()).network(port.pos());
        return with.size() < 2 ? null : book.jobs().stream()
                .filter(job -> job.owner().equals(owner) && job.port().dimension().equals(port.dimension()) && with.contains(job.port().pos())).findFirst().orElse(null);
    }

    /** Starts looking over what is not in the player's map yet. Null when it started, or else why it did not. */
    @Nullable
    public static Component start(ServerPlayer player, WrightportBlockEntity port) {
        if (!(port.getLevel() instanceof ServerLevel level) || !player.getUUID().equals(port.owner())) {
            return Component.translatable("screen.wrights.port_not_yours");
        }
        if (!Research.has(player, ResearchNode.SURVEY)) {
            return Component.translatable("message.wrights.survey_research", Research.name(ResearchNode.SURVEY));
        }
        GlobalPos home = GlobalPos.of(level.dimension(), port.getBlockPos());
        SurveyBook book = SurveyBook.get(level.getServer());
        if (at(level.getServer(), home) != null) {
            return Component.translatable("message.wrights.survey_running");
        }
        if (homes(level, player.getUUID(), home.pos()).isEmpty() && !FarWrights.any(player, level, home.pos(), SurveyFleet::able)) {
            return State.NO_MODULE.text();
        }
        var map = OreLedger.get(level.getServer()).map(player.getUUID());
        List<ChunkPos> chunks = reach(player, home).stream().filter(chunk -> !map.containsKey(OrePlace.of(level, chunk))).toList();
        if (chunks.isEmpty()) {
            return Component.translatable("message.wrights.survey_all_done");
        }
        book.add(new SurveyJob(home, player.getUUID(), CrewBook.get(level.getServer()).takeAnswer(player, JobType.SURVEY), chunks));
        return null;
    }

    /** Ends the survey that port takes part in. The chunks that are done stay in the map. */
    public static void stop(MinecraftServer server, GlobalPos port) {
        SurveyBook book = SurveyBook.get(server);
        SurveyJob job = at(server, port);
        if (job != null) {
            end(server, book, job);
        }
    }

    private static void end(MinecraftServer server, SurveyBook book, SurveyJob job) {
        ServerLevel level = server.getLevel(job.port().dimension());
        for (SurveyJob.Flight flight : List.copyOf(job.flights())) {
            job.back(flight);
            if (level != null) {
                home(level, job, flight);
            }
        }
        book.remove(job);
        sync(server, job.owner());
    }

    // ------------------------------------------------------------------ what others ask

    public static boolean able(Swarm.Unit unit) {
        return WrightModules.of(unit).in(ModuleSlot.MINING).getItem() instanceof WrightModuleItem module && module.kind() == WrightModuleItem.Kind.SURVEY;
    }

    /** Whether that wright is out on a survey. */
    public static boolean out(MinecraftServer server, UUID unit) {
        for (SurveyJob job : SurveyBook.get(server).jobs()) {
            if (job.flies(unit)) {
                return true;
            }
        }
        return false;
    }

    /** True while {@code entity} is the wright on that flight. One whose flight is over removes itself. */
    public static boolean flies(MinecraftServer server, UUID unit, UUID entity) {
        for (SurveyJob job : SurveyBook.get(server).jobs()) {
            for (SurveyJob.Flight flight : job.flights()) {
                if (flight.unit.equals(unit) && entity.equals(flight.entity)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** This player's wrights that are out on a survey now. */
    public static List<DroneEntity> flyers(MinecraftServer server, UUID owner) {
        List<DroneEntity> flyers = new ArrayList<>();
        for (SurveyJob job : SurveyBook.get(server).jobs()) {
            ServerLevel level = owner.equals(job.owner()) ? server.getLevel(job.port().dimension()) : null;
            for (SurveyJob.Flight flight : level == null ? List.<SurveyJob.Flight>of() : job.flights()) {
                DroneEntity drone = drone(level, flight);
                if (drone != null) {
                    flyers.add(drone);
                }
            }
        }
        return flyers;
    }

    public static List<InAir> inAir(SurveyJob job) {
        return job.flights().stream().map(flight -> new InAir(flight.chunk, flight.progress())).toList();
    }

    /** What the survey that port takes part in is doing. */
    public static State state(MinecraftServer server, GlobalPos at) {
        SurveyJob job = at(server, at);
        ServerLevel level = server.getLevel(at.dimension());
        if (job == null) {
            return State.NONE;
        }
        if (port(level, job.port().pos()) == null) {
            return State.NOT_LOADED;
        }
        boolean free = free(server, job.owner());
        if (job.flights().stream().anyMatch(flight -> !ripe(flight) || port(level, flight.home) != null && pays(port(level, flight.home), 1, free))) {
            return State.FLYING;
        }
        if (!job.flights().isEmpty()) {
            return State.NO_POWER;
        }
        List<WrightportBlockEntity> homes = homes(level, job.owner(), job.port().pos());
        if (homes.isEmpty()) {
            ServerPlayer player = server.getPlayerList().getPlayer(job.owner());
            return player != null && FarWrights.any(player, level, job.port().pos(), SurveyFleet::able) ? State.NO_WRIGHT : State.NO_MODULE;
        }
        if (job.left().stream().noneMatch(chunk -> awake(level, chunk))) {
            return State.NOT_LOADED;
        }
        // The port that comes nearest to sending one says what it waits for.
        State why = null;
        for (WrightportBlockEntity port : homes) {
            State here = !WrightHomes.canLaunch(level, port.getBlockPos()) ? State.BLOCKED : !pays(port, 1, free) ? State.NO_POWER : null;
            if (here == null) {
                // They are free, and would go if they were not set to other work.
                List<Swarm.Unit> idle = idle(server, port, job);
                here = allowed(server, job, idle).isEmpty() && !wish(server, job).order(idle, Swarm.Unit::id).isEmpty() ? State.OTHER_WORK : State.NO_WRIGHT;
            }
            if (here == State.NO_WRIGHT) {
                return here;
            }
            why = why == null || here == State.OTHER_WORK ? here : why;
        }
        return why;
    }

    /** The ports that have wrights for a survey from that port: itself, and those that can lend it one. */
    private static List<WrightportBlockEntity> homes(ServerLevel level, UUID owner, BlockPos port) {
        return PortMoves.awake(level, owner, port).stream()
                .filter(home -> home.swarm().units().stream().anyMatch(unit -> able(unit) && lends(level, owner, home, port, unit))).toList();
    }

    /** One that stays at its port is lent to no other. */
    private static boolean lends(ServerLevel level, UUID owner, WrightportBlockEntity home, BlockPos port, Swarm.Unit unit) {
        return home.getBlockPos().equals(port) || !CrewBook.get(level.getServer()).stays(owner, unit.id());
    }

    // ------------------------------------------------------------------ each tick

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        SurveyBook book = SurveyBook.get(server);
        for (SurveyJob job : List.copyOf(book.jobs())) {
            step(server, book, job);
        }
    }

    @Nullable
    private static WrightportBlockEntity port(@Nullable ServerLevel level, BlockPos at) {
        return level != null && level.isLoaded(at) && level.getBlockEntity(at) instanceof WrightportBlockEntity port ? port : null;
    }

    private static void step(MinecraftServer server, SurveyBook book, SurveyJob job) {
        ServerLevel level = server.getLevel(job.port().dimension());
        BlockPos home = job.port().pos();
        if (level == null || !level.isLoaded(home) || !level.isPositionEntityTicking(home)) {
            // It goes on when somebody is near the port again.
            return;
        }
        WrightportBlockEntity port = port(level, home);
        if (port == null || !job.owner().equals(port.owner())) {
            end(server, book, job);
            return;
        }
        boolean free = free(server, job.owner());
        for (SurveyJob.Flight flight : List.copyOf(job.flights())) {
            step(server, book, level, job, flight, free);
        }
        trim(server, book, job);
        // One wright leaves at a time.
        if (!job.left().isEmpty() && level.getGameTime() % LAUNCH_TICKS == 0 && job.left().stream().anyMatch(chunk -> awake(level, chunk))) {
            send(server, level, job, free);
            ServerPlayer player = job.flights().isEmpty() ? server.getPlayerList().getPlayer(job.owner()) : null;
            if (player != null) {
                CrewChoice going = CrewBook.get(server).going(job.owner(), JobType.SURVEY, job.choice());
                FarWrights.forPort(player, level, "survey", home, unit -> able(unit) && going.allows(unit.id()), unit -> WrightsConfig.surveyEnergy());
            }
        }
        if (job.over()) {
            book.remove(job);
            ServerPlayer player = server.getPlayerList().getPlayer(job.owner());
            if (player != null) {
                Messages.actionBar(player, "message.wrights.survey_done", job.count());
            }
        }
    }

    /** Leaves out what no port of the network reaches any more, and what is in the map by now, also when another survey brought it. */
    private static void trim(MinecraftServer server, SurveyBook book, SurveyJob job) {
        WrightLedger ledger = WrightLedger.get(server);
        if (job.left().isEmpty() || job.ports == ledger.version()) {
            return;
        }
        job.ports = ledger.version();
        List<BlockPos> with = ledger.networks(job.owner(), job.port().dimension()).network(job.port().pos());
        var map = OreLedger.get(server).map(job.owner());
        if (!with.isEmpty() && job.drop(chunk -> map.containsKey(OrePlace.of(job.port().dimension(), Chunks.key(chunk)))
                || with.stream().noneMatch(port -> chunk.getChessboardDistance(Chunks.at(port)) <= WrightHomes.PORT_CHUNKS))) {
            book.setDirty();
        }
    }

    private static void send(MinecraftServer server, ServerLevel level, SurveyJob job, boolean free) {
        for (WrightportBlockEntity home : homes(level, job.owner(), job.port().pos())) {
            if (!pays(home, job.from(home.getBlockPos()) + 1, free)) {
                continue;
            }
            for (Swarm.Unit unit : allowed(server, job, idle(server, home, job))) {
                ChunkPos chunk = lends(level, job.owner(), home, job.port().pos(), unit) ? next(level, job, home.getBlockPos(), unit.id()) : null;
                if (chunk != null) {
                    launch(level, job, job.fly(unit.id(), chunk, home.getBlockPos()), unit);
                    sync(server, job.owner());
                    return;
                }
            }
        }
    }

    private static void step(MinecraftServer server, SurveyBook book, ServerLevel level, SurveyJob job, SurveyJob.Flight flight, boolean free) {
        // Its own port pays, also when it is lent. A port that is gone, or works alone now, calls it back.
        WrightportBlockEntity port = PortMoves.runs(level, flight.home) && PortMoves.with(level, job.owner(), job.port().pos()).contains(flight.home)
                ? PortMoves.port(level, job.owner(), flight.home) : null;
        Swarm.Unit unit = port == null ? null : port.swarm().units().stream().filter(each -> each.id().equals(flight.unit)).findFirst().orElse(null);
        if (unit == null || !able(unit) || !unit.parts().complete() || HaulPlanner.onJob(server, job.owner(), flight.unit) || !awake(level, flight.chunk)
                || flight.reading != null && flight.reading.failed()) {
            // The wright or its module is gone, a build took it, or the chunk went away. Nothing was saved and nothing paid.
            job.back(flight);
            home(level, job, flight);
            sync(server, job.owner());
            return;
        }
        DroneEntity drone = drone(level, flight);
        if (drone == null) {
            flight.flown = -1;
            flight.reading = null;
            launch(level, job, flight, unit);
            return;
        }
        if (drone.launching()) {
            return;
        }
        if (flight.flown < 0) {
            approach(level, job, flight, drone);
            return;
        }
        if (flight.flown < flight.ticks) {
            flight.flown++;
            drone.setBeam(ResearchLedger.get(server).age(job.owner()));
            drone.moveToward(SurveyArea.sweep(flight.chunk, flight.height, flight.progress()), 16);
        }
        if (flight.flown >= flight.ticks) {
            drone.setBeam(0);
        }
        if (!ripe(flight) || !pays(port, 1, free)) {
            return;
        }
        if (!free) {
            port.energyStorage().consume(WrightsConfig.surveyEnergy());
        }
        flight.reading.save(job.owner());
        RichFind.look(server.getPlayerList().getPlayer(job.owner()), job.port(), OrePlace.of(level, flight.chunk));
        job.done(flight);
        book.jobs().stream().filter(other -> other != job).forEach(other -> other.ports = -1);
        book.setDirty();
        ChunkPos next = next(level, job, flight.home, unit.id());
        if (next != null && pays(port, job.from(flight.home) + 1, free) && allowed(server, job, List.of(unit)).contains(unit) && lends(level, job.owner(), port, job.port().pos(), unit)
                && !CrewRoster.wanted(server.getPlayerList().getPlayer(job.owner()), unit.id(), flight.home)) {
            // Straight on to the next chunk, without going home between them.
            job.fly(unit.id(), next, flight.home).entity = flight.entity;
        } else {
            home(level, job, flight);
            sync(server, job.owner());
        }
    }

    /** Flown to the end and read to the end. */
    private static boolean ripe(SurveyJob.Flight flight) {
        return flight.flown >= flight.ticks && flight.reading != null && flight.reading.ready();
    }

    private static void approach(ServerLevel level, SurveyJob job, SurveyJob.Flight flight, DroneEntity drone) {
        Vec3 start = SurveyArea.sweep(flight.chunk, height(level, flight), 0);
        double distance = drone.distanceToSqr(start);
        if (distance > ARRIVE_SQR) {
            double step = WrightTier.flyClose(drone.rotor());
            drone.travel(start, distance > 64 ? step * 2.1 : step);
            if (!drone.launching() && !awake(level, drone.chunkPosition())) {
                // Over land that is not loaded it would be lost, so it is there at once.
                Entities.put(drone, start.x, start.y, start.z);
            }
            return;
        }
        flight.height = start.y;
        flight.ticks = WrightsConfig.surveyTicks(drone.rotor());
        flight.flown = 0;
        flight.reading = OreSurvey.read(level, flight.chunk);
    }

    /** Over the highest ground of the chunk, or the port when that is higher. Under a roof like the Nether's there is no surface to go by. */
    private static double height(ServerLevel level, SurveyJob.Flight flight) {
        ChunkPos chunk = flight.chunk;
        int top = flight.home.getY();
        if (!level.dimensionType().hasCeiling()) {
            var land = level.getChunk(Chunks.x(chunk), Chunks.z(chunk));
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    top = Math.max(top, land.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z));
                }
            }
        }
        return top + HOVER;
    }

    // ------------------------------------------------------------------ who, where and what it costs

    static boolean awake(ServerLevel level, ChunkPos chunk) {
        return level.getChunkSource().getChunkNow(Chunks.x(chunk), Chunks.z(chunk)) != null && level.isPositionEntityTicking(chunk.getMiddleBlockPosition(0));
    }

    /** The chunk left for that wright: loaded, and the nearest to its port. One that stays at its port does not go further than that port reaches. */
    @Nullable
    private static ChunkPos next(ServerLevel level, SurveyJob job, BlockPos home, UUID unit) {
        ChunkPos from = Chunks.at(home);
        int most = CrewBook.get(level.getServer()).stays(job.owner(), unit) ? WrightHomes.PORT_CHUNKS : Integer.MAX_VALUE;
        return job.left().stream().filter(chunk -> chunk.getChessboardDistance(from) <= most).sorted(SurveyArea.nearest(from))
                .filter(chunk -> awake(level, chunk) && !flown(level, job, chunk)).findFirst().orElse(null);
    }

    /** Whether another survey of the player has a wright there now, as when two networks became one. */
    private static boolean flown(ServerLevel level, SurveyJob job, ChunkPos chunk) {
        return SurveyBook.get(level.getServer()).jobs().stream().anyMatch(other -> other != job && other.owner().equals(job.owner()) && other.port().dimension().equals(job.port().dimension())
                && other.flights().stream().anyMatch(flight -> flight.chunk.equals(chunk)));
    }

    private static boolean pays(WrightportBlockEntity port, int chunks, boolean free) {
        return free || port.energyStorage().canPay((int) Math.min(Integer.MAX_VALUE, (long) WrightsConfig.surveyEnergy() * chunks));
    }

    private static boolean free(MinecraftServer server, UUID owner) {
        return FreeWork.of(server.getPlayerList().getPlayer(owner));
    }

    private static List<Swarm.Unit> allowed(MinecraftServer server, SurveyJob job, List<Swarm.Unit> units) {
        return CrewBook.get(server).going(job.owner(), JobType.SURVEY, job.choice()).order(units, Swarm.Unit::id);
    }

    /** Who the player wants on it, whatever work they are set to. */
    private static CrewChoice wish(MinecraftServer server, SurveyJob job) {
        return job.choice() != null ? job.choice() : CrewBook.get(server).choice(job.owner(), JobType.SURVEY);
    }

    /** Those that could go: whole, with the module, and at home with nothing to do. The fastest first. */
    private static List<Swarm.Unit> idle(MinecraftServer server, WrightportBlockEntity port, SurveyJob job) {
        if (!WrightHomes.canLaunch(port.getLevel(), port.getBlockPos())) {
            return List.of();
        }
        ServerPlayer owner = server.getPlayerList().getPlayer(job.owner());
        return port.swarm().units().stream()
                .filter(unit -> able(unit) && unit.parts().complete() && !out(server, unit.id()) && !com.wrights.tidy.TidyFleet.out(server, unit.id()) && !WrightFlights.isReturning(unit.id())
                        && !Reservation.flying(StorageLedger.get(server).trips(), unit.id()) && !FarWrights.travels(server, unit.id()) && !HaulPlanner.onJob(server, job.owner(), unit.id())
                        && (owner == null || !ManageLock.blocks(owner, unit.id())))
                .sorted(Comparator.comparingInt((Swarm.Unit unit) -> unit.parts().rotor()).reversed()).toList();
    }

    @Nullable
    private static DroneEntity drone(ServerLevel level, SurveyJob.Flight flight) {
        return flight.entity != null && level.getEntity(flight.entity) instanceof DroneEntity drone && drone.isAlive() ? drone : null;
    }

    private static void launch(ServerLevel level, SurveyJob job, SurveyJob.Flight flight, Swarm.Unit unit) {
        DroneEntity drone = new DroneEntity(ModEntities.DRONE.get(), level);
        drone.assignUnit(unit.id());
        drone.setParts(unit.parts());
        drone.setSurveying(true);
        flight.entity = drone.getUUID();
        level.addFreshEntity(drone);
        drone.departFromBlock(flight.home, SurveyArea.sweep(flight.chunk, flight.home.getY() + HOVER, 0), 0, 1);
    }

    private static void home(ServerLevel level, SurveyJob job, SurveyJob.Flight flight) {
        DroneEntity drone = drone(level, flight);
        if (drone == null) {
            return;
        }
        drone.setSurveying(false);
        drone.setBeam(0);
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(job.owner());
        BlockPos port = flight.home;
        if (owner != null && owner.level() == level && port(level, port) != null && awake(level, drone.chunkPosition()) && !HaulPlanner.onJob(level.getServer(), job.owner(), flight.unit)) {
            drone.flyHome(owner, 0, 1, port);
        } else {
            // Nobody sees it, or a build has the wright now and sends it out itself.
            drone.discard();
        }
    }

    /** The menus show which wrights are out. */
    private static void sync(MinecraftServer server, UUID owner) {
        ServerPlayer player = server.getPlayerList().getPlayer(owner);
        if (player != null) {
            BlueprintNetwork.syncJobs(player);
        }
    }
}
