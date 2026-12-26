package com.wrights.ore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.crew.CrewBook;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.JobType;
import com.wrights.dig.DigMode;
import com.wrights.dig.DigGear;
import com.wrights.drone.WrightTier;
import com.wrights.drone.WrightModules;
import com.wrights.drone.Swarm;
import com.wrights.item.FreeWork;
import com.wrights.job.BuildJob;
import com.wrights.job.HarvestJobs;
import com.wrights.job.JobManager;
import com.wrights.job.JobSupply;
import com.wrights.network.BlueprintPayloads;
import com.wrights.ore.OreOrder.State;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.SchematicLibrary;

/**
 * The standing orders, one for each port at most, kept with the world. Under its number a port sends out a survey or
 * mines what is on the map, a job at a time and only with its own wrights, so that all of it ends up in its own stock.
 * It works while the port's chunk is loaded and, like every job, while its owner is in the game.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class OreOrders extends SavedData {
    public static final String DATA_ID = "wrights_orders";
    public static final SavedData.Factory<OreOrders> FACTORY = new SavedData.Factory<>(OreOrders::new, OreOrders::load, null);
    private static final int EVERY_TICKS = 20;
    /** How long a kind that gave no job is left alone. */
    private static final int REST_TICKS = 600;
    /** How long after a digital storage came back its stock is counted. */
    private static final int SETTLE_TICKS = 60;
    /** How many jobs in a row may dig nothing. */
    private static final int TRIES = 3;

    private final Map<GlobalPos, OreOrder> orders = new LinkedHashMap<>();

    public static OreOrders get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    @Nullable
    public OreOrder at(GlobalPos port) {
        return orders.get(port);
    }

    /** Whether an order started that job. The player gets no message for each of those: the order says how it goes. */
    public static boolean started(MinecraftServer server, UUID job) {
        return get(server).orders.values().stream().anyMatch(order -> order.jobs.containsKey(job));
    }

    /** Whether that job fills the chest of one port, also while it is being started. Its wrights then belong to that port. */
    public static boolean fills(MinecraftServer server, UUID job) {
        return OreDig.ordered || started(server, job);
    }

    /** A new order for that port instead of the one it has. The jobs of kinds that are still wanted go on. */
    void put(MinecraftServer server, OreOrder order) {
        OreOrder old = orders.put(order.port(), order);
        if (old != null) {
            // Changing one that is paused does not start it. Sending the same again does.
            if (old.paused && (old.mode() != order.mode() || !old.wants().equals(order.wants()))) {
                order.paused = true;
            }
            // The new one looks at the map itself for what is still missing.
            OreDig.stop(order.port());
            old.jobs.forEach((job, kind) -> {
                if (old.mode() == order.mode() && order.wants().containsKey(kind)) {
                    order.jobs.put(job, kind);
                } else {
                    stop(server, old, job);
                }
            });
            if (old.paused && !order.paused) {
                control(server, order, BlueprintPayloads.JobControl.RESUME);
            }
        }
        setDirty();
    }

    /** All the orders of that player. */
    public List<OreOrder> of(UUID owner) {
        return orders.values().stream().filter(order -> order.owner().equals(owner)).toList();
    }

    /** Pauses that order with its jobs, or lets it go on. */
    void pause(MinecraftServer server, OreOrder order, boolean on) {
        if (order.paused == on) {
            return;
        }
        order.paused = on;
        if (on) {
            OreDig.stop(order.port());
            // How much came in while it stood still says nothing about its jobs.
            order.before.clear();
        }
        control(server, order, on ? BlueprintPayloads.JobControl.PAUSE : BlueprintPayloads.JobControl.RESUME);
        setDirty();
    }

    private static void control(MinecraftServer server, OreOrder order, int action) {
        ServerPlayer owner = server.getPlayerList().getPlayer(order.owner());
        if (owner != null) {
            HarvestJobs.control(owner, List.copyOf(order.jobs.keySet()), action);
        }
    }

    /** Ends the order of that port, with what it started. */
    void end(MinecraftServer server, GlobalPos port) {
        OreOrder order = orders.remove(port);
        if (order != null) {
            List.copyOf(order.jobs.keySet()).forEach(job -> stop(server, order, job));
            OreDig.stop(port);
            setDirty();
        }
    }

    private static void stop(MinecraftServer server, OreOrder order, UUID id) {
        BuildJob job = SchematicLibrary.get(server).job(id).orElse(null);
        ServerPlayer owner = server.getPlayerList().getPlayer(order.owner());
        if (job != null && owner != null) {
            JobManager.stop(owner, job);
        }
    }

    // ------------------------------------------------------------------ the work

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        OreOrders book = get(server);
        for (OreOrder order : List.copyOf(book.orders.values())) {
            // Not all of them in the same tick.
            if (Math.floorMod(server.getTickCount() + order.port().hashCode(), EVERY_TICKS) == 0) {
                ServerPlayer owner = server.getPlayerList().getPlayer(order.owner());
                if (owner != null) {
                    book.step(owner, order);
                }
            }
        }
    }

    /** Looks at one order and does the next thing for it. */
    public void step(ServerPlayer owner, OreOrder order) {
        MinecraftServer server = owner.getServer();
        BlockPos at = order.port().pos();
        ServerLevel level = server.getLevel(order.port().dimension());
        if (level == null || !level.isLoaded(at) || !level.isPositionEntityTicking(at)) {
            order.say(State.PORT_AWAY);
            return;
        }
        if (!(level.getBlockEntity(at) instanceof WrightportBlockEntity port) || !order.owner().equals(port.owner())) {
            // It waits for the port to be put back. A new owner makes an order of their own.
            return;
        }
        if (order.dropUnknown()) {
            setDirty();
        }
        if (order.wants().isEmpty()) {
            end(server, order.port());
            return;
        }
        if (order.paused) {
            // Only what is in stock is kept up to date.
            lacking(owner, level, order);
            return;
        }
        if (!Research.has(owner, ResearchNode.STANDING_ORDER)) {
            order.say(State.NO_RESEARCH);
            return;
        }
        int now = owner.getServer().getTickCount();
        if (com.wrights.logistics.PortStorage.of(level, at).digital() && JobSupply.networkOff(level, owner)) {
            order.settled = now + SETTLE_TICKS;
        }
        if (order.settled > now && order.settled <= now + SETTLE_TICKS) {
            // What is in stock cannot be counted, and it would dig what is there already.
            if (!order.jobs.isEmpty()) {
                SchematicLibrary library = SchematicLibrary.get(owner.getServer());
                // One that holds something it dug keeps it until there is room.
                order.jobs.keySet().removeIf(id -> {
                    BuildJob job = library.job(id).orElse(null);
                    if (job != null && !job.finished() && job.holds()) {
                        return false;
                    }
                    if (job != null && !job.finished()) {
                        JobManager.stop(owner, job);
                    }
                    return true;
                });
                order.before.clear();
                setDirty();
            }
            order.say(State.NET_OFF);
            return;
        }
        Set<String> lacking = lacking(owner, level, order);
        boolean working = watch(owner, level, port, order, lacking);
        if (lacking.isEmpty()) {
            order.say(order.wants().keySet().stream().allMatch(kind -> OreSight.names(owner, kind)) ? State.DONE : State.NO_LENS);
        } else if (!working && !OreDig.busy(order.port())) {
            next(owner, level, port, order, lacking);
        }
    }

    private static Set<String> lacking(ServerPlayer owner, ServerLevel level, OreOrder order) {
        Set<String> lacking = new LinkedHashSet<>();
        order.stock.clear();
        order.wants().forEach((kind, want) -> {
            long have = OreStock.count(owner, level, order.port().pos(), kind);
            order.stock.put(kind, have);
            if (have < want && OreSight.names(owner, kind)) {
                lacking.add(kind);
            }
        });
        return lacking;
    }

    /** Ends the jobs of what there is enough of or no room for, and says what the others do. False when there are none. */
    private boolean watch(ServerPlayer owner, ServerLevel level, WrightportBlockEntity port, OreOrder order, Set<String> lacking) {
        SchematicLibrary library = SchematicLibrary.get(owner.getServer());
        List<BuildJob> jobs = new ArrayList<>();
        for (var each : List.copyOf(order.jobs.entrySet())) {
            BuildJob job = library.job(each.getKey()).orElse(null);
            if (job != null && !job.finished() && !job.holds()
                    && (!lacking.contains(each.getValue()) || !OreStock.room(owner, level, order.port().pos(), each.getValue(), order.mode()))) {
                JobManager.stop(owner, job);
                // It was not given the time to show what it brings.
                order.before.remove(each.getValue());
                job = null;
            }
            if (job == null || job.finished()) {
                order.jobs.remove(each.getKey());
                setDirty();
            } else {
                jobs.add(job);
            }
        }
        if (jobs.isEmpty()) {
            return false;
        }
        if (jobs.stream().anyMatch(job -> !job.paused() && job.waitKind() == BuildJob.WAIT_NONE && !job.crewUnits().isEmpty())) {
            order.say(State.MINING);
        } else if (jobs.stream().allMatch(BuildJob::paused)) {
            order.say(State.PAUSED);
        } else {
            int power = needs(owner, port, order);
            BuildJob first = jobs.stream().filter(job -> !job.paused()).findFirst().orElseThrow();
            switch (first.waitKind()) {
                case BuildJob.WAIT_ENERGY -> order.say(State.NO_POWER, "", power);
                case BuildJob.WAIT_CHUNK -> order.say(State.NOT_LOADED);
                case BuildJob.WAIT_ADVENTURE -> order.say(State.ADVENTURE);
                case BuildJob.WAIT_CREDITS -> order.sayJob(net.minecraft.network.chat.Component.translatable("menu.wrights.why_credits"));
                // A wright without power is not sent, so the job itself may not know.
                default -> {
                    if (BuildJob.storageWait(first.waitKind()) != null) {
                        order.sayStorage(first.waitKind());
                    } else if (port.energyStorage().canPay(power)) {
                        order.sayJob(com.wrights.job.CrewRoster.waitingText(owner, library, first));
                    } else {
                        order.say(State.NO_POWER, "", power);
                    }
                }
            }
        }
        return true;
    }

    /** What one block costs the wright of that port that digs the cheapest, or 0 when it is free or nobody may go. */
    private static int needs(ServerPlayer owner, WrightportBlockEntity port, OreOrder order) {
        CrewChoice crew = FreeWork.of(owner) ? null : crew(owner, port);
        return crew == null ? 0 : port.swarm().units().stream().filter(unit -> crew.chosen().contains(unit.id()))
                .mapToInt(unit -> WrightTier.energyCost(WrightsConfig.digEnergy(order.mode(), DigGear.level(WrightModules.of(unit), order.mode())),
                        unit.parts().rotor(), unit.parts().fabricator(), unit.parts().core())).min().orElse(0);
    }

    private void next(ServerPlayer owner, ServerLevel level, WrightportBlockEntity port, OreOrder order, Set<String> lacking) {
        MinecraftServer server = owner.getServer();
        if (!OreStock.has(owner, level, port.getBlockPos())) {
            order.sayStorage(OreStock.refusal(owner, level, port.getBlockPos(), lacking.iterator().next(), order.mode()));
            return;
        }
        int power = needs(owner, port, order);
        if (!port.energyStorage().canPay(power)) {
            order.say(State.NO_POWER, "", power);
            return;
        }
        order.rests.values().removeIf(until -> server.getTickCount() >= until);
        List<String> kinds = new ArrayList<>(lacking);
        kinds.forEach(kind -> judge(order, kind));
        kinds.removeIf(order.stopped::containsKey);
        if (kinds.isEmpty()) {
            String kind = lacking.iterator().next();
            order.say(order.stopped.get(kind), kind, 0);
            return;
        }
        kinds.removeIf(kind -> !OreStock.room(owner, level, port.getBlockPos(), kind, order.mode()));
        if (kinds.isEmpty()) {
            order.sayStorage(OreStock.refusal(owner, level, port.getBlockPos(), lacking.iterator().next(), order.mode()));
            return;
        }
        Collections.rotate(kinds, -order.turn);
        for (String kind : kinds) {
            List<ChunkPos> chunks = order.rests.containsKey(kind) ? List.of() : OreBoard.chunks(owner, order.port(), List.of(kind));
            if (!chunks.isEmpty()) {
                mine(owner, port, order, kind, chunks);
                return;
            }
        }
        look(owner, port, order, kinds.getFirst());
        // Ore that may not be dug is a better reason than that there is no more to be found.
        if (order.state == State.NO_ORE || order.state == State.LAND_AWAY || order.state == State.NO_MODULE) {
            lacking.stream().filter(order.barred::contains).findFirst().ifPresent(kind -> order.say(State.MAY_NOT, kind, 0));
        }
    }

    /** Looks at what the last jobs for that kind brought. An order that gets nothing would dig for ever, so it stops. */
    private static void judge(OreOrder order, String kind) {
        Long before = order.before.remove(kind);
        if (before == null) {
            return;
        }
        if (order.gained.contains(kind) || order.stock(kind) > before) {
            order.tries.remove(kind);
        } else if (!order.dug.contains(kind)) {
            if (order.tries.merge(kind, 1, Integer::sum) >= TRIES) {
                order.stopped.put(kind, State.NO_DIG);
            }
        } else {
            order.stopped.put(kind, State.NO_GAIN);
        }
    }

    /** Where a job of an order brings what it digs. */
    public record Delivery(ServerLevel level, ServerPlayer owner, OreOrder order, String kind) {
        public BlockPos port() {
            return order.port().pos();
        }

        /** Runs {@code store} for one block that is dug, and notes whether it came into stock. Once is enough for each job. */
        public void store(Runnable store) {
            order.dug.add(kind);
            if (order.gained.contains(kind)) {
                store.run();
                return;
            }
            long before = OreStock.ninths(owner, level, port(), kind);
            store.run();
            if (OreStock.ninths(owner, level, port(), kind) > before) {
                order.gained.add(kind);
            }
        }
    }

    /** The order that job digs for, or null. */
    @Nullable
    public static Delivery delivery(ServerLevel level, ServerPlayer owner, BuildJob job) {
        for (OreOrder order : get(level.getServer()).orders.values()) {
            String kind = order.jobs.get(job.id());
            if (kind != null) {
                return new Delivery(level, owner, order, kind);
            }
        }
        return null;
    }

    private void mine(ServerPlayer owner, WrightportBlockEntity port, OreOrder order, String kind, List<ChunkPos> chunks) {
        CrewChoice crew = crew(owner, port);
        if (crew == null) {
            order.say(crew(port, CrewBook.get(owner.getServer()).choice(owner.getUUID(), JobType.ORES)) == null ? State.BUSY : State.OTHER_WORK);
            return;
        }
        long had = order.stock(kind);
        long missing = Math.max(1, order.wants().get(kind) - had);
        // Some ores give several for each block. The stock is counted again before the next job, so a few too few is fine.
        int most = OreStock.blocks(owner.serverLevel(), kind, order.mode(), best(port, crew, order), missing);
        order.dug.remove(kind);
        order.gained.remove(kind);
        var wish = new OreDig.Wish(List.of(kind), order.mode(), 0, most, crew, true);
        boolean started = OreDig.start(owner, order.port(), wish, chunks, job -> {
            order.jobs.put(job, kind);
            order.barred.remove(kind);
            order.say(State.MINING);
            setDirty();
        }, outcome -> {
            if (outcome.jobs() > 0) {
                order.before.put(kind, had);
            }
            setDirty();
            if (outcome.jobs() == 0) {
                order.rests.put(kind, owner.getServer().getTickCount() + REST_TICKS);
                if (outcome.full()) {
                    order.say(State.BUSY);
                } else if (outcome.away() > 0) {
                    order.say(State.NOT_LOADED);
                }
                if (outcome.barred() && outcome.away() == 0) {
                    order.barred.add(kind);
                    order.say(State.MAY_NOT, kind, 0);
                } else {
                    order.barred.remove(kind);
                }
            }
        });
        if (started) {
            order.turn++;
            if (!order.waits()) {
                // While it only tries again, it goes on saying what it waits for.
                order.say(State.MINING);
            }
        }
    }

    /** How well the best of that crew digs that way. */
    private static int best(WrightportBlockEntity port, CrewChoice crew, OreOrder order) {
        return port.swarm().units().stream().filter(unit -> crew.chosen().contains(unit.id()))
                .mapToInt(unit -> DigGear.level(WrightModules.of(unit), order.mode())).max().orElse(0);
    }

    /** The wrights of that port that may mine ores. What they dig then comes to its own chest. Null when there is none. */
    @Nullable
    private static CrewChoice crew(ServerPlayer owner, WrightportBlockEntity port) {
        return crew(port, CrewBook.get(owner.getServer()).going(owner.getUUID(), JobType.ORES, null));
    }

    @Nullable
    private static CrewChoice crew(WrightportBlockEntity port, CrewChoice wish) {
        Set<UUID> crew = new LinkedHashSet<>();
        for (Swarm.Unit unit : port.swarm().units()) {
            if (unit.parts().complete() && wish.allows(unit.id())) {
                crew.add(unit.id());
            }
        }
        return crew.isEmpty() ? null : new CrewChoice(CrewChoice.Mode.ONLY, crew, Set.of(), false);
    }

    /** Nothing on the map can be mined now, so somebody looks for more. */
    private static void look(ServerPlayer owner, WrightportBlockEntity port, OreOrder order, String kind) {
        MinecraftServer server = owner.getServer();
        if (SurveyBook.get(server).at(order.port()) == null) {
            var map = OreLedger.get(server).map(owner.getUUID());
            boolean all = SurveyFleet.area(owner, port.getBlockPos()).stream().allMatch(chunk -> map.containsKey(OrePlace.of(order.port().dimension(), chunk.toLong())));
            if (all) {
                if (order.state != State.NOT_LOADED && order.state != State.BUSY || order.rests.isEmpty()) {
                    order.say(State.NO_ORE, kind, 0);
                }
                return;
            }
            if (SurveyFleet.start(owner, port) != null) {
                order.say(State.NO_MODULE);
                return;
            }
            // The first wright leaves in the next tick, if the land is loaded. A better reason stands until then.
            if (order.state != State.MAY_NOT) {
                order.say(State.SURVEYING);
            }
            return;
        }
        switch (SurveyFleet.state(server, order.port())) {
            case NO_MODULE -> order.say(State.NO_MODULE);
            case NO_POWER -> order.say(State.NO_POWER, "", FreeWork.of(owner) ? 0 : WrightsConfig.surveyEnergy());
            case NOT_LOADED -> order.say(State.LAND_AWAY);
            case NO_WRIGHT -> order.say(State.BUSY);
            case BLOCKED -> order.say(State.BLOCKED);
            case OTHER_WORK -> order.say(State.OTHER_WORK);
            default -> order.say(State.SURVEYING);
        }
    }

    // ------------------------------------------------------------------ kept with the world

    /** Takes the order of that port from a saved book, as when a world is opened. */
    public void restore(CompoundTag saved, GlobalPos port) {
        OreOrder order = load(saved, null).at(port);
        if (order != null) {
            orders.put(port, order);
            setDirty();
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        orders.values().forEach(order -> list.add(order.save()));
        tag.put("orders", list);
        return tag;
    }

    static OreOrders load(CompoundTag tag, HolderLookup.Provider registries) {
        OreOrders book = new OreOrders();
        for (Tag each : tag.getList("orders", Tag.TAG_COMPOUND)) {
            OreOrder order = OreOrder.load((CompoundTag) each);
            if (order != null) {
                book.orders.put(order.port(), order);
            }
        }
        return book;
    }
}
