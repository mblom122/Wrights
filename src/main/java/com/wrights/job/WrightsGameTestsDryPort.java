package com.wrights.job;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.ShapeSupply;
import com.wrights.blueprint.Shapes;
import com.wrights.dig.DigMode;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.entity.DroneEntity;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.platform.Entities;

/** Wrights from several ports on one job, and a port that runs out on the way. The others go on, and nobody flies to and fro. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsDryPort {
    static final int BLOCKS = 30;
    private static final int HAVE = 64;
    static final int FULL = 1_000_000;

    private WrightsGameTestsDryPort() {
    }

    enum Work {
        DIG, BUILD, SHAPE
    }

    /** A wall of 30, a chest with 64 and ports, in a chunk of its own. The ports have one wright each. */
    static final class Yard {
        final ServerLevel level;
        final BlockPos corner;
        final FakePlayer player;
        final Work work;
        final List<WrightportBlockEntity> ports = new ArrayList<>();
        /** Chests of ports outside the yard and the blocks they had at first. What their wrights dig goes there. */
        final Map<BlockPos, Integer> otherChests = new HashMap<>();
        /** The wright each port had when it was put there, or null. */
        final List<Swarm.Unit> had = new ArrayList<>();
        /** The ports work together, so that wrights move between them. */
        boolean together;
        final Map<UUID, Set<UUID>> flights = new HashMap<>();
        BuildJob job;
        int doneAt = -1;

        Yard(ServerLevel level, int x, int z, Work work) {
            this.level = level;
            this.work = work;
            this.corner = new BlockPos(x * 16, 150, z * 16);
            this.player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "Boss"));
            level.setChunkForced(x, z, true);
        }

        boolean awake() {
            return level.isPositionEntityTicking(corner.offset(8, 0, 8));
        }

        BlockPos cell(int i) {
            return corner.offset(3 + i % 10, i / 10, 12);
        }

        BlockPos box() {
            return corner.offset(3, 0, 8);
        }

        ChestBlockEntity chest() {
            return (ChestBlockEntity) level.getBlockEntity(box());
        }

        void ready() {
            // The world stays from one test run to the next, and a run that was cut short leaves everything behind.
            clear();
            Entities.put(player, corner.getX() + 8, corner.getY(), corner.getZ() + 5);
            Players.items(player.getInventory()).set(Players.slot(player.getInventory()), new ItemStack(ModItems.CONTROLLER.get()));
            level.setBlockAndUpdate(box(), Blocks.CHEST.defaultBlockState());
            chest().setItem(0, new ItemStack(work == Work.DIG ? Items.COBBLESTONE : Items.STONE, HAVE));
            for (int i = 0; work == Work.DIG && i < BLOCKS; i++) {
                level.setBlockAndUpdate(cell(i), Blocks.STONE.defaultBlockState());
            }
        }

        /** @param blocks how many blocks its port can pay for */
        void port(int tier, int blocks) {
            port(WrightItem.tierStack(tier), blocks);
        }

        void port(ItemStack wright, int blocks) {
            BlockPos at = corner.offset(1 + ports.size() * 4 + (ports.isEmpty() ? 0 : 2), 0, 8);
            level.setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
            var port = (WrightportBlockEntity) level.getBlockEntity(at);
            port.assignOwner(player.getUUID(), "Boss");
            port.setJoins(together);
            port.setSwarm(wright.isEmpty() ? Swarm.EMPTY : Swarm.EMPTY.addWright(wright, null));
            had.add(port.swarm().units().stream().findFirst().orElse(null));
            port.setSupplyChest(box());
            ports.add(port);
            load(ports.size() - 1, blocks);
        }

        void load(int port, int blocks) {
            ports.get(port).energyStorage().loadAmount(blocks == FULL ? FULL : blocks * price(port) + (blocks > 0 ? 1 : 0));
        }

        int price(int port) {
            var parts = (had.get(port) == null ? had.stream().filter(java.util.Objects::nonNull).findFirst().orElseThrow() : had.get(port)).parts();
            return WrightTier.energyCost(work == Work.DIG ? WrightsConfig.digEnergy(DigMode.KEEP, 1) : WrightsConfig.placementEnergy(), parts.rotor(), parts.fabricator(), parts.core());
        }

        UUID wright(int port) {
            return had.get(port) == null ? null : had.get(port).id();
        }

        void start(int crew) {
            var library = SchematicLibrary.get(level.getServer());
            if (work == Work.SHAPE) {
                // So that its corner is the wall's.
                BlockPos middle = cell(0).subtract(Shapes.bounds(Shapes.Kind.BOX, BlockPos.ZERO, 10, 3, 1, false, 0, 0).min());
                ShapeJobs.startShapeBuild(player, cell(0), cell(BLOCKS - 1), middle, Shapes.Kind.BOX.ordinal(), 10, 3, 1, 0, 0, Shapes.PIVOT_CENTER, false, false,
                        "minecraft:stone", 0, 1, 1L, ShapeSupply.CHEST_FIRST_ORDER, false, false, "", false, crew, false, false);
            } else {
                List<Schematic.Entry> entries = new ArrayList<>();
                for (int i = 0; i < BLOCKS; i++) {
                    entries.add(new Schematic.Entry((short) (i % 10), (short) (i / 10), (short) 0, Blocks.STONE.defaultBlockState(), false));
                }
                var wall = new Schematic(UUID.randomUUID(), work == Work.DIG ? "Mine - Quarry" : "Wall", 10, 3, 1, entries, cell(0), cell(BLOCKS - 1),
                        Ids.of(level.dimension()).toString(), 0, 0, 0, true);
                if (work == Work.DIG) {
                    JobManager.startMine(player, wall, cell(0), true, DigMode.KEEP, "Mine - Quarry", crew, false);
                } else {
                    library.putSchematic(wall);
                    JobManager.startBlueprintBuild(player, wall.id(), cell(0), 10, 3, 1, crew, true, false, false, false, true, false);
                }
            }
            job = library.jobsFor(player.getUUID()).stream().findFirst().orElse(null);
        }

        void tick(int now) {
            if (job == null || job.finished()) {
                return;
            }
            var library = SchematicLibrary.get(level.getServer());
            WrightsGameTestsMeasure.online(player, true);
            try {
                if (work == Work.SHAPE) {
                    ShapeJobs.tickShape(level.getServer(), library, job);
                } else {
                    JobManager.tickPaste(level.getServer(), library, job);
                }
            } finally {
                WrightsGameTestsMeasure.online(player, false);
            }
            for (int i = 0; i < Math.min(job.hands().size(), job.crewUnits().size()); i++) {
                UUID flyer = job.hands().get(i).entityId;
                if (flyer != null) {
                    flights.computeIfAbsent(job.crewUnits().get(i), wright -> new HashSet<>()).add(flyer);
                }
            }
            if (job.finished()) {
                doneAt = now;
            }
        }

        int flown(int port) {
            return flights.getOrDefault(wright(port), Set.of()).size();
        }

        int wall() {
            int count = 0;
            for (int i = 0; i < BLOCKS; i++) {
                count += level.getBlockState(cell(i)).is(Blocks.STONE) ? 1 : 0;
            }
            return count;
        }

        int changed() {
            return work == Work.DIG ? BLOCKS - wall() : wall();
        }

        /** Every block is in the wall, in a chest or with the player. */
        boolean exact() {
            int all = wall() + chest().countItem(Items.STONE) + chest().countItem(Items.COBBLESTONE)
                    + player.getInventory().countItem(Items.STONE) + player.getInventory().countItem(Items.COBBLESTONE);
            for (var other : otherChests.entrySet()) {
                var chest = (ChestBlockEntity) level.getBlockEntity(other.getKey());
                all += chest.countItem(Items.STONE) + chest.countItem(Items.COBBLESTONE) - other.getValue();
            }
            return all == (work == Work.DIG ? HAVE + BLOCKS : HAVE) && level.getEntitiesOfClass(ItemEntity.class, area()).isEmpty();
        }

        AABB area() {
            return new AABB(corner).expandTowards(16, 60, 16).inflate(2, 100, 2);
        }

        boolean allHome() {
            return level.getEntitiesOfClass(DroneEntity.class, area().inflate(40), drone -> player.getUUID().equals(drone.ownerId())).isEmpty();
        }

        String state() {
            if (job == null) {
                return "no job";
            }
            StringBuilder text = new StringBuilder(work + ": finished " + job.finished() + " at " + doneAt + ", " + changed() + " blocks, exact " + exact() + ", waits " + job.waitKind()
                    + ", queued " + job.queued() + ", crew " + job.crewUnits().size() + ", flights");
            for (int i = 0; i < ports.size(); i++) {
                text.append(' ').append(flown(i)).append(" (").append(ports.get(i).energyStored() / Math.max(1, price(i))).append(" blocks left in the port)");
            }
            return text.toString();
        }

        void close() {
            var library = SchematicLibrary.get(level.getServer());
            for (BuildJob one : List.copyOf(library.jobsFor(player.getUUID()))) {
                if (!one.finished()) {
                    JobManager.stop(player, one);
                }
                library.removeJob(one);
            }
            level.getEntitiesOfClass(DroneEntity.class, area().inflate(40), drone -> player.getUUID().equals(drone.ownerId())).forEach(DroneEntity::discard);
            clear();
            level.setChunkForced(corner.getX() >> 4, corner.getZ() >> 4, false);
        }

        private void clear() {
            for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(15, 5, 15))) {
                if (level.getBlockEntity(pos) instanceof net.minecraft.world.Container container) {
                    container.clearContent();
                }
                if (!level.getBlockState(pos).isAir()) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
            level.getEntitiesOfClass(ItemEntity.class, area()).forEach(ItemEntity::discard);
        }
    }

    /** What is wrong with a yard at the end, or null. */
    interface Check {
        String of(Yard yard, int which);
    }

    /** Runs all the yards at once. {@code begin} and {@code steps} get which yard it is, or the tick. */
    static void run(GameTestHelper helper, List<Yard> yards, int ticks, int crew, BiConsumer<Yard, Integer> begin, BiConsumer<Yard, Integer> steps, Check check) {
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (tick[0] == 0) {
                WrightsGameTestsLand.awaken(helper.getLevel(), () -> yards.stream().allMatch(Yard::awake));
            }
            if (tick[0] > ticks || tick[0] == 0 && !yards.stream().allMatch(Yard::awake)) {
                return;
            }
            int now = tick[0]++;
            for (int i = 0; i < yards.size(); i++) {
                Yard yard = yards.get(i);
                if (now == 0) {
                    yard.ready();
                    begin.accept(yard, i);
                    yard.start(crew);
                }
                yard.tick(now);
                steps.accept(yard, now);
            }
            if (now == ticks) {
                List<String> wrong = new ArrayList<>();
                for (int i = 0; i < yards.size(); i++) {
                    String what = yards.get(i).job == null ? "no job" : check.of(yards.get(i), i);
                    if (what != null) {
                        wrong.add("[" + i + "] " + what + ": " + yards.get(i).state());
                    }
                }
                yards.forEach(Yard::close);
                helper.assertTrue(wrong.isEmpty(), wrong.size() + " of " + yards.size() + " wrong. " + String.join(" / ", wrong));
                helper.succeed();
            }
        });
    }

    private static List<Yard> yards(GameTestHelper helper, int row, int each) {
        List<Yard> yards = new ArrayList<>();
        for (Work work : Work.values()) {
            for (int i = 0; i < each; i++) {
                yards.add(new Yard(helper.getLevel(), 7300 + yards.size() * 4, 7360 + row * 8, work));
            }
        }
        return yards;
    }

    static String finished(Yard yard, int mostFlights) {
        if (!yard.job.finished() || yard.changed() != BLOCKS || yard.job.skipped() != 0) {
            return "not done";
        }
        if (!yard.exact()) {
            return "blocks are lost or made";
        }
        for (int i = 0; i < yard.ports.size(); i++) {
            if (yard.flown(i) > mostFlights) {
                return "a wright flew " + yard.flown(i) + " times";
            }
        }
        return yard.allHome() ? null : "somebody is still out";
    }

    private static final int[] STOPS = {1, 2, 3, 5, 8, 11, 29};

    /** One of two runs dry after so many blocks, the better one or the lesser. The other does the rest. */
    @GameTest(template = "test_empty", batch = "dryPort1", timeoutTicks = 6000)
    public static void theOthersGoOnWhenOnePortRunsDry(GameTestHelper helper) {
        run(helper, yards(helper, 0, STOPS.length * 2), 2500, 2, (yard, i) -> {
            int blocks = STOPS[i / 2 % STOPS.length];
            yard.port(5, i % 2 == 0 ? blocks : FULL);
            yard.port(i % 2 == 0 ? 5 : 3, i % 2 == 0 ? FULL : blocks);
        }, (yard, now) -> { }, (yard, i) -> finished(yard, 3));
    }

    /** Both run dry. The job waits and says for what. A little power at a time does not send them to and fro, and with enough they go on. */
    @GameTest(template = "test_empty", batch = "dryPort2", timeoutTicks = 6000)
    public static void aJobWaitsWhenAllPortsAreDryAndGoesOnWhenOneIsCharged(GameTestHelper helper) {
        int[] stops = {1, 5, 11};
        Map<Yard, String> before = new HashMap<>();
        run(helper, yards(helper, 1, stops.length * 2), 3500, 2, (yard, i) -> {
            yard.port(5, stops[i % stops.length]);
            yard.port(3, 1);
        }, (yard, now) -> {
            if (now == 800 && (yard.job.waitKind() != BuildJob.WAIT_ENERGY || !yard.allHome())) {
                before.put(yard, "at 800 " + yard.state());
            }
            if (now >= 800 && now < 1200 && now % 40 == 0) {
                // A weak source: enough for one block, again and again.
                yard.ports.getFirst().energyStorage().loadAmount(yard.ports.getFirst().energyStored() + yard.price(0));
            }
            if (now == 1500) {
                yard.load(yard.flown(0) % 2, FULL);
            }
        }, (yard, i) -> before.containsKey(yard) ? before.get(yard) : finished(yard, 5));
    }

    /** The one that was charging comes back, once, and helps with the rest. */
    @GameTest(template = "test_empty", batch = "dryPort3", timeoutTicks = 6000)
    public static void aChargedWrightComesBack(GameTestHelper helper) {
        Map<Yard, Integer> flown = new HashMap<>();
        run(helper, yards(helper, 2, 2), 2500, 2, (yard, i) -> {
            yard.port(1, FULL);
            yard.port(1, 1 + i % 2);
        }, (yard, now) -> {
            if (yard.job.hands().stream().anyMatch(hand -> hand.charging > 0) && !flown.containsKey(yard) && yard.flown(1) > 0 && yard.changed() < BLOCKS / 2) {
                flown.put(yard, yard.flown(1));
                yard.load(1, FULL);
            }
        }, (yard, i) -> !flown.containsKey(yard) ? "nobody was charging" : yard.flown(1) != flown.get(yard) + 1 ? "it did not come back once" : finished(yard, 3));
    }

    /** All on the job are dry, and another that may go is at home with power. */
    @GameTest(template = "test_empty", batch = "dryPort4", timeoutTicks = 6000)
    public static void aFreeWrightWithPowerTakesOverFromTheDry(GameTestHelper helper) {
        run(helper, yards(helper, 3, 2), 2500, 1, (yard, i) -> {
            yard.port(5, i % 2 == 0 ? 1 : 11);
            yard.port(2, FULL);
        }, (yard, now) -> { }, (yard, i) -> yard.flown(1) != 1 ? "the other did not go" : finished(yard, 3));
    }

    /** The job's card tells how many are charging while the others work. */
    @GameTest(template = "test_empty", batch = "dryPort5", timeoutTicks = 6000)
    public static void theCardTellsWhoIsCharging(GameTestHelper helper) {
        Map<Yard, String> said = new HashMap<>();
        run(helper, yards(helper, 4, 1), 2500, 3, (yard, i) -> {
            yard.port(1, FULL);
            yard.port(1, 1);
            yard.port(1, FULL);
        }, (yard, now) -> {
            var note = yard.job.finished() ? null : CrewRoster.note(yard.player, SchematicLibrary.get(yard.level.getServer()), yard.job);
            if (note != null && note.getContents() instanceof TranslatableContents text && text.getKey().startsWith("message.wrights.charging")) {
                said.put(yard, note.getString());
            }
        }, (yard, i) -> !"1 of 3 wrights is charging".equals(said.get(yard)) ? "it says " + said.get(yard) : finished(yard, 3));
    }

    /** With nobody chosen, nobody is called a chosen wright. */
    @GameTest(template = "test_empty", batch = "dryPort6", timeoutTicks = 1200)
    public static void withoutPowerNobodyIsCalledChosen(GameTestHelper helper) {
        Map<Yard, String> said = new HashMap<>();
        run(helper, yards(helper, 5, 2), 20, 0, (yard, i) -> {
            yard.port(3, 0);
            if (i % 2 == 1) {
                yard.port(2, 0);
            }
        }, (yard, now) -> {
            var text = CrewRoster.waitingText(yard.player, SchematicLibrary.get(yard.level.getServer()), yard.job);
            said.put(yard, text == null ? "" : text.getString());
        }, (yard, i) -> said.get(yard).equals(i % 2 == 0 ? "Your wright is without power. Charge its wrightport" : "Your wrights are without power. Charge their wrightports") ? null
                : "it says \"" + said.get(yard) + "\"");
    }
}
