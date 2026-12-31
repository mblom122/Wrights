package com.wrights.job;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.Shapes;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.entity.DroneEntity;
import com.wrights.platform.Chunks;
import com.wrights.schematic.SchematicLibrary;

/**
 * Measures how fast crews build Shape jobs. Not part of the normal test run: it has its own namespace, and only
 * {@code runBuildMeasure} enables it. Every case is built twice, and the first round only warms up the JVM.
 * The owner works for free, so energy, materials and credits never hold a crew back.
 */
@GameTestHolder(WrightsGameTestsMeasure.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsMeasure {
    static final String NAMESPACE = "wrights_measure";
    private static final Loadout APEX = tier(WrightTier.APEX);
    private static final int MAX_TICKS = 12_000;
    private static final BlockPos SITE = new BlockPos(4096 + 8, 0, 4096 + 8);
    private static final int CHUNKS = 3;

    private WrightsGameTestsMeasure() {
    }

    private static Loadout tier(int tier) {
        return new Loadout(tier, tier, tier, tier);
    }

    private record Shape(String name, Shapes.Kind kind, int size, int height, int depth, boolean hollow, Block block) {
        static Shape box(String name, int x, int y, int z) {
            return new Shape(name, Shapes.Kind.BOX, x, y, z, false, Blocks.STONE);
        }
    }

    private record Case(Shape shape, int crew, String tier, Loadout parts) {
    }

    private static List<Case> cases() {
        var column = Shape.box("column 1x100", 1, 100, 1);
        var cube = new Shape("cube 16", Shapes.Kind.CUBE, 16, 16, 16, false, Blocks.STONE);
        var shapes = List.of(
                column,
                Shape.box("wall 20x10 east-west", 20, 10, 1),
                Shape.box("wall 20x10 north-south", 1, 10, 20),
                Shape.box("wall 12x8 east-west", 12, 8, 1),
                Shape.box("wall 12x8 north-south", 1, 8, 12),
                new Shape("cube 9", Shapes.Kind.CUBE, 9, 9, 9, false, Blocks.STONE),
                cube,
                new Shape("sphere d16", Shapes.Kind.SPHERE, 16, 16, 16, false, Blocks.STONE),
                new Shape("hollow cube 16", Shapes.Kind.CUBE, 16, 16, 16, true, Blocks.STONE));
        List<Case> out = new ArrayList<>();
        for (var shape : shapes) {
            for (int crew : new int[] {1, 2, 4, 8}) {
                out.add(new Case(shape, crew, "Apex", APEX));
            }
        }
        out.add(new Case(column, 10, "Apex", APEX));
        out.add(new Case(cube, 1, "Ranger", tier(WrightTier.RANGER)));
        out.add(new Case(cube, 1, "Scout", tier(WrightTier.SCOUT)));
        out.add(new Case(new Shape("sand column 1x100", Shapes.Kind.BOX, 1, 100, 1, false, Blocks.SAND), 10, "Apex", APEX));
        out.add(new Case(Shape.box("wall 3x3", 3, 3, 1), 8, "Apex", APEX));
        out.add(new Case(Shape.box("floor 3x3", 3, 1, 3), 8, "Apex", APEX));
        out.add(new Case(new Shape("sphere d3", Shapes.Kind.SPHERE, 3, 3, 3, false, Blocks.STONE), 8, "Apex", APEX));
        out.add(new Case(Shape.box("column 1x3", 1, 3, 1), 8, "Apex", APEX));
        return out;
    }

    @GameTest(template = "test_empty", timeoutTicks = 5_000_000)
    public static void measureShapeCrews(GameTestHelper helper) {
        new Runner(helper).start();
    }

    /** Times the job tick from the outside: one listener runs before the mod's own, the other after it. */
    private static final class Runner {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final ServerPlayer player;
        private final List<Case> cases = cases();
        private final List<String> rows = new ArrayList<>();
        private final Consumer<ServerTickEvent.Post> before = event -> guard(this::beforeTick);
        private final Consumer<ServerTickEvent.Post> after = event -> guard(this::afterTick);
        private int next;
        private int settle = 60;
        private Run run;
        private long startedAt;

        Runner(GameTestHelper helper) {
            this.helper = helper;
            this.level = helper.getLevel();
            this.player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "Measure"));
        }

        void start() {
            player.getAbilities().instabuild = true;
            player.setPos(SITE.getX() + 0.5, SITE.getY(), SITE.getZ() + 24.5);
            chunks(true);
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, ServerTickEvent.Post.class, before);
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, ServerTickEvent.Post.class, after);
        }

        private void guard(Runnable step) {
            try {
                step.run();
            } catch (RuntimeException ex) {
                WrightsMod.LOGGER.error("Measurement stopped", ex);
                stop();
                helper.fail("Measurement stopped: " + ex);
            }
        }

        private void stop() {
            NeoForge.EVENT_BUS.unregister(before);
            NeoForge.EVENT_BUS.unregister(after);
            chunks(false);
        }

        private void chunks(boolean on) {
            var middle = Chunks.at(SITE);
            for (int x = -CHUNKS; x <= CHUNKS; x++) {
                for (int z = -CHUNKS; z <= CHUNKS; z++) {
                    level.setChunkForced(Chunks.x(middle) + x, Chunks.z(middle) + z, on);
                }
            }
        }

        private void beforeTick() {
            online(player, true);
            if (run == null) {
                if (settle-- > 0) {
                    return;
                }
                if (next >= cases.size() * 2) {
                    write();
                    stop();
                    helper.succeed();
                    return;
                }
                run = new Run(cases.get(next % cases.size()));
                run.launch();
            }
            ShapeJobs.cellChecks = 0;
            ShapeJobs.stateChecks = 0;
            startedAt = System.nanoTime();
        }

        private void afterTick() {
            long took = System.nanoTime() - startedAt;
            online(player, false);
            if (run == null) {
                return;
            }
            if (!run.over) {
                run.sample(took);
                run.over = run.done();
                return;
            }
            // Sand that was not hung would only start to fall after its scheduled tick.
            if (run.rest-- > 0) {
                return;
            }
            String row = run.row();
            if (next >= cases.size()) {
                rows.add(row);
                WrightsMod.LOGGER.info("MEASURE {}", row);
            }
            run.clear();
            run = null;
            next++;
            settle = 5;
        }

        private void write() {
            Path dir = Path.of(System.getProperty("wrights.measure.out", "."));
            var table = new StringBuilder();
            String head = "shape,tier,asked,sent,ticks,seconds,stops per wright,blocks,checks avg,checks peak,"
                    + "cells avg,cells peak,us avg,us peak,exact,shared stand ticks,shared aim ticks";
            table.append("| ").append(head.replace(",", " | ")).append(" |\n|")
                    .append("---|".repeat(head.split(",").length)).append('\n');
            for (var row : rows) {
                table.append("| ").append(row.replace(",", " | ")).append(" |\n");
            }
            try {
                Files.createDirectories(dir);
                Files.writeString(dir.resolve("measure.csv"), head + "\n" + String.join("\n", rows) + "\n");
                Files.writeString(dir.resolve("measure.md"), table);
            } catch (IOException ex) {
                throw new java.io.UncheckedIOException(ex);
            }
        }

        private final class Run {
            private final Case of;
            private final Shapes.Bounds box;
            private final BlockPos center;
            private BuildJob job;
            private boolean over;
            private int rest = 10;
            private int ticks;
            private int lastPlacedAt;
            private int placed;
            private int sent;
            private long nanos;
            private long nanosPeak;
            private long states;
            private long statesPeak;
            private long cells;
            private long cellsPeak;
            private int working;
            private int sharedStand;
            private int sharedAim;
            /** Crew and wrights as sent: a finished job lets go of both in the tick that places the last block. */
            private List<BuildJob.Hand> crew = List.of();
            private final Map<BuildJob.Hand, UUID> flyers = new HashMap<>();
            private final Map<UUID, Vec3> last = new HashMap<>();
            private final Map<UUID, BlockPos> stood = new HashMap<>();
            private final Map<UUID, Integer> stops = new HashMap<>();

            Run(Case of) {
                this.of = of;
                var shape = of.shape();
                var local = Shapes.bounds(shape.kind(), BlockPos.ZERO, shape.size(), shape.height(), shape.depth(), shape.hollow(), 0, 0);
                // Every shape rests on the same floor height, so flights from the port compare.
                this.center = SITE.above(-local.min().getY());
                this.box = Shapes.bounds(shape.kind(), center, shape.size(), shape.height(), shape.depth(), shape.hollow(), 0, 0);
            }

            void launch() {
                wipe();
                var at = SITE.offset(0, 0, 16);
                level.setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
                var port = (WrightportBlockEntity) level.getBlockEntity(at);
                port.assignOwner(player.getUUID(), "Measure");
                Swarm swarm = Swarm.EMPTY;
                for (int i = 0; i < of.crew(); i++) {
                    swarm = swarm.addUnit(of.parts(), "M" + i);
                }
                port.setSwarm(swarm);
                var shape = of.shape();
                boolean ok = ShapeJobs.startShapeBuild(player, box.min(), box.max(), center, shape.kind().ordinal(), shape.size(),
                        shape.height(), shape.depth(), 0, 0, Shapes.PIVOT_CENTER, shape.hollow(), false,
                        net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(shape.block()).toString(),
                        0, 1, 1L, "", false, false, "", false, of.crew(), false, false);
                var jobs = SchematicLibrary.get(level.getServer()).jobsFor(player.getUUID()).stream()
                        .filter(job -> !job.finished()).toList();
                if (!ok || jobs.size() != 1) {
                    throw new IllegalStateException("Job did not start: " + of);
                }
                job = jobs.getFirst();
                crew = List.copyOf(job.hands());
                sent = crew.size();
            }

            void sample(long took) {
                ticks++;
                if (job.placed() != placed) {
                    placed = job.placed();
                    lastPlacedAt = ticks;
                }
                nanos += took;
                nanosPeak = Math.max(nanosPeak, took);
                states += ShapeJobs.stateChecks;
                statesPeak = Math.max(statesPeak, ShapeJobs.stateChecks);
                cells += ShapeJobs.cellChecks;
                cellsPeak = Math.max(cellsPeak, ShapeJobs.cellChecks);
                working++;
                Set<BlockPos> stands = new HashSet<>();
                Set<Integer> aims = new HashSet<>();
                boolean twoOnStand = false;
                boolean twoOnAim = false;
                boolean over = done();
                for (var hand : crew) {
                    if (hand.entityId != null) {
                        flyers.put(hand, hand.entityId);
                    }
                    var id = flyers.get(hand);
                    if (id == null || !(level.getEntity(id) instanceof DroneEntity drone)) {
                        continue;
                    }
                    twoOnAim |= hand.aim >= 0 && !aims.add(hand.aim);
                    var pos = drone.position();
                    var before = last.put(id, pos);
                    if (drone.launching() || hand.idle && !over || before == null || !before.equals(pos)) {
                        continue;
                    }
                    // A wright flies in one tick and builds in the next, so every stop has a tick without movement.
                    var stand = BlockPos.containing(pos.x, pos.y - 0.85D, pos.z);
                    twoOnStand |= !stands.add(stand);
                    if (!stand.equals(stood.put(id, stand))) {
                        stops.merge(id, 1, Integer::sum);
                    }
                }
                sharedStand += twoOnStand ? 1 : 0;
                sharedAim += twoOnAim ? 1 : 0;
            }

            boolean done() {
                return job.finished() || job.cursor() >= job.total() || ticks >= MAX_TICKS;
            }

            String row() {
                var each = stops.values().stream().sorted().map(String::valueOf).toList();
                String exact = ticks >= MAX_TICKS ? "TIMEOUT" : wrongBlocks() == 0 ? "yes" : "NO " + wrongBlocks();
                return String.join(",", of.shape().name(), of.tier(), "" + of.crew(), "" + sent, "" + lastPlacedAt,
                        String.format(Locale.ROOT, "%.1f", lastPlacedAt / 20.0), String.join("/", each), "" + placed,
                        "" + states / working, "" + statesPeak, "" + cells / working, "" + cellsPeak,
                        "" + nanos / working / 1000, "" + nanosPeak / 1000, exact, "" + sharedStand, "" + sharedAim);
            }

            /** Compares the site and a one-block margin around it with the shape. */
            private int wrongBlocks() {
                var shape = of.shape();
                int wrong = 0;
                for (var pos : BlockPos.betweenClosed(box.min().offset(-1, -1, -1), box.max().offset(1, 1, 1))) {
                    boolean wanted = Shapes.containsWorld(shape.kind(), pos, center, shape.size(), shape.height(), shape.depth(),
                            shape.hollow(), 0, 0, Shapes.PIVOT_CENTER);
                    if (level.getBlockState(pos).is(shape.block()) != wanted) {
                        wrong++;
                    }
                }
                return wrong;
            }

            void clear() {
                var server = level.getServer();
                DroneFleet.discardDrone(server, job);
                SchematicLibrary.get(server).removeJob(job);
                wipe();
            }

            private void wipe() {
                for (var drone : level.getEntitiesOfClass(DroneEntity.class, new AABB(SITE).inflate(160.0D))) {
                    drone.discard();
                }
                level.removeBlock(SITE.offset(0, 0, 16), false);
                for (var pos : BlockPos.betweenClosed(SITE.offset(-12, -1, -12), SITE.offset(12, 102, 12))) {
                    if (!level.getBlockState(pos).isAir()) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    }
                }
            }
        }
    }

    /** Jobs only run for players on the list. The server cannot sync a fake player, so it is there for the job tick only. */
    @SuppressWarnings("unchecked")
    static void online(ServerPlayer player, boolean on) {
        try {
            var list = player.level().getServer().getPlayerList();
            var players = PlayerList.class.getDeclaredField("players");
            var byId = PlayerList.class.getDeclaredField("playersByUUID");
            players.setAccessible(true);
            byId.setAccessible(true);
            if (on) {
                ((List<ServerPlayer>) players.get(list)).add(player);
                ((Map<UUID, ServerPlayer>) byId.get(list)).put(player.getUUID(), player);
            } else {
                ((List<ServerPlayer>) players.get(list)).remove(player);
                ((Map<UUID, ServerPlayer>) byId.get(list)).remove(player.getUUID());
            }
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
