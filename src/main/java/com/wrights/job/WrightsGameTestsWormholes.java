package com.wrights.job;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.Loadout;
import com.wrights.drone.PortalTrip.Stage;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightTier;
import com.wrights.drone.Wormholes;
import com.wrights.entity.DroneEntity;
import com.wrights.entity.ModEntities;
import com.wrights.item.WrightItem;
import com.wrights.job.WrightsGameTestsDryPort.Work;
import com.wrights.job.WrightsGameTestsDryPort.Yard;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.HaulTrip;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

import static com.wrights.job.WrightsGameTestsDryPort.BLOCKS;
import static com.wrights.job.WrightsGameTestsDryPort.FULL;
import static com.wrights.job.WrightsGameTestsDryPort.run;
import static com.wrights.job.WrightsGameTestsPortal.all;
import static com.wrights.job.WrightsGameTestsPortal.drops;
import static com.wrights.job.WrightsGameTestsPortal.flyers;
import static com.wrights.job.WrightsGameTestsPortal.note;
import static com.wrights.job.WrightsGameTestsPortal.research;
import static com.wrights.job.WrightsGameTestsPortal.stones;

/**
 * How wrights travel with one port without research, with Wormhole, which is only for ways between two ports, and an Apex with Apex Wormhole: who flies, who takes a portal, and that nobody and
 * nothing is lost or there twice.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsWormholes {
    private static final int ROW = 7700;

    private WrightsGameTestsWormholes() {
    }

    // ------------------------------------------------------------------ one wright, flown by hand

    /** A long strip of land in the air, and a wright that is moved tick by tick as a job does it. */
    static final class Strip {
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos corner;
        final FakePlayer player;
        final Set<Integer> chunks = new HashSet<>();
        final EnumSet<Stage> seen = EnumSet.noneOf(Stage.class);
        /** What happens each tick. */
        Consumer<DroneEntity> watch = drone -> { };

        Strip(GameTestHelper helper, int row) {
            this.helper = helper;
            this.level = helper.getLevel();
            this.corner = new BlockPos(ROW * 16, 150, (ROW + row * 6) * 16);
            this.player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "Pilot"));
            this.player.setPos(corner.getX() + 8, corner.getY(), corner.getZ() + 3);
        }

        Strip chunks(int from, int to) {
            for (int x = from; x <= to; x++) {
                chunks.add(x);
                level.setChunkForced(ROW + x, corner.getZ() >> 4, true);
            }
            return this;
        }

        boolean awake() {
            return chunks.stream().allMatch(x -> level.isPositionEntityTicking(corner.offset(x * 16 + 8, 0, 8)));
        }

        /** Runs it in one tick, as soon as the land is there. */
        void go(Runnable test) {
            boolean[] ran = {false};
            helper.onEachTick(() -> {
                if (!ran[0]) {
                    WrightsGameTestsLand.awaken(level, this::awake);
                }
                if (ran[0] || !awake()) {
                    return;
                }
                ran[0] = true;
                WrightsGameTestsAssembler.listed(player).put(player.getUUID(), player);
                try {
                    test.run();
                } finally {
                    WrightsGameTestsAssembler.logout(player);
                    for (int x : chunks) {
                        for (BlockPos pos : BlockPos.betweenClosed(corner.offset(x * 16, 0, 0), corner.offset(x * 16 + 15, 30, 15))) {
                            if (!level.getBlockState(pos).isAir()) {
                                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_KNOWN_SHAPE);
                            }
                        }
                        level.setChunkForced(ROW + x, corner.getZ() >> 4, false);
                    }
                }
                helper.succeed();
            });
        }

        void check(boolean right, String message) {
            helper.assertTrue(right, message);
        }

        Vec3 at(double x, double y) {
            return new Vec3(corner.getX() + x, corner.getY() + y, corner.getZ() + 8.5D);
        }

        BlockPos port(int x) {
            BlockPos at = corner.offset(x, 0, 8);
            level.setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
            ((WrightportBlockEntity) level.getBlockEntity(at)).assignOwner(player.getUUID(), "Pilot");
            return at;
        }

        DroneEntity wright(int tier, Vec3 at) {
            var drone = unemployed();
            drone.setParts(new Loadout(tier, tier, tier, tier));
            drone.setPos(at.x, at.y, at.z);
            drone.setHomePort(null);
            seen.clear();
            return drone;
        }

        /** One with no job, that is not put away for it while it is out. Only its way home ends it. */
        private DroneEntity unemployed() {
            return new DroneEntity(ModEntities.DRONE.get(), level) {
                @Override
                public void remove(Entity.RemovalReason reason) {
                    if (returning()) {
                        super.remove(reason);
                    }
                }
            };
        }

        void tick(DroneEntity drone) {
            seen.add(drone.portalStage());
            drone.tick();
            seen.add(drone.portalStage());
            watch.accept(drone);
        }

        /** Ticks until it can work there. The first one is the one in which it sets out. */
        int out(DroneEntity drone, Vec3 to) {
            for (int ticks = 0; ticks < 3000; ticks++) {
                if (!drone.launching()) {
                    if (drone.position().distanceToSqr(to) < 0.01D) {
                        return ticks;
                    }
                    drone.travel(to, CellPlacement.flyStep(drone.rotor(), drone.distanceToSqr(to)));
                }
                tick(drone);
            }
            throw new IllegalStateException("It never came: " + drone.position() + ", " + drone.portalStage());
        }

        /** Ticks until it is put away. */
        int home(DroneEntity drone) {
            check(!drone.isRemoved() && drone.returning(), "It is gone before it flew home");
            for (int ticks = 1; ticks < 3000; ticks++) {
                tick(drone);
                if (drone.isRemoved()) {
                    return ticks;
                }
            }
            throw new IllegalStateException("It never came home: " + drone.position() + ", " + drone.portalStage());
        }

        DroneEntity reloaded(DroneEntity drone) {
            var loaded = unemployed();
            loaded.load(drone.saveWithoutId(new CompoundTag()));
            check(loaded.portalStage() == drone.portalStage() && loaded.position().distanceTo(drone.position()) < 1.0E-6D, "Saved as " + drone.portalStage() + ", loaded as " + loaded);
            return loaded;
        }
    }

    private static final int[] WAYS = {3, 5, 8, 12, 16, 18, 20, 22, 24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 36, 40, 48, 56, 64};

    /** The numbers behind the limit. Over it an Apex must save time by its wormhole, every time. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void theWormholeOfAnApexIsFasterFromItsLimit(GameTestHelper helper) {
        var strip = new Strip(helper, 0).chunks(0, 5);
        strip.go(() -> {
            StringBuilder table = new StringBuilder("WORMHOLE blocks: flown by Scout, Ranger, Vector, Tempest, Apex / wormhole of an Apex");
            Map<Integer, Integer> saved = new HashMap<>();
            for (int way : WAYS) {
                Vec3 from = strip.at(2.5D, 5.5D);
                Vec3 to = from.add(way, 0.0D, 0.0D);
                table.append("\n").append(way).append(": ");
                int flown = 0;
                for (int tier = 1; tier <= 5; tier++) {
                    flown = strip.out(strip.wright(tier, from), to);
                    strip.check(!strip.seen.contains(Stage.SLIP_IN) && strip.seen.stream().noneMatch(Stage::portal), "Tier " + tier + " took a portal without research");
                    table.append(flown).append(tier < 5 ? ", " : " / ");
                }
                var apex = strip.wright(5, from);
                slipOnly(apex, to);
                strip.seen.clear();
                int slipped = strip.out(apex, to);
                table.append(slipped);
                saved.put(way, flown - slipped);
            }
            WrightsMod.LOGGER.info(table.toString());
            saved.forEach((way, ticks) -> strip.check(!Wormholes.far(way) || ticks >= 1, way + " blocks by wormhole save " + ticks + " ticks"));
            strip.check(saved.get(64) >= 4, "64 blocks save only " + saved.get(64));
        });
    }

    /** Ticks out and home for an Apex, flown and through its own portals, from a placed port and from the one a player wears. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void throughAPortalItIsQuicker(GameTestHelper helper) {
        var strip = new Strip(helper, 8).chunks(0, 15);
        strip.go(() -> {
            WrightsGameTestsCarryFollow.wear(strip.player, new ItemStack(com.wrights.item.ModItems.PERSONAL_WRIGHTPORT.get()));
            BlockPos port = strip.port(4);
            Vec3 stand = strip.at(8.5D, 0.0D);
            var ledger = ResearchLedger.get(strip.level.getServer());
            StringBuilder table = new StringBuilder("TRIPS port, blocks, tier: out flown > portal, home flown > portal");
            List<String> slow = new ArrayList<>();
            for (boolean worn : new boolean[] {false, true}) {
                for (int way : new int[] {8, 16, 32, 64, 224}) {
                    for (int tier : new int[] {5}) {
                        int[] ticks = new int[4];
                        for (int portal = 0; portal < 2; portal++) {
                            ledger.forget(strip.player.getUUID(), ResearchNode.APEX_WORMHOLE);
                            if (portal == 1) {
                                research(strip.level, strip.player.getUUID(), ResearchNode.WORMHOLE, ResearchNode.APEX_WORMHOLE);
                            }
                            strip.player.setPos(stand);
                            noTurns();
                            Vec3 work = worn ? stand.add(way, 1.0D, 0.0D) : WrightHomes.hatch(port).add(way, 0.0D, 0.0D);
                            var drone = strip.wright(tier, work);
                            if (worn) {
                                drone.departFromPlayer(strip.player, work, 0, 1);
                            } else {
                                drone.departFromBlock(port, work, 0, 1);
                            }
                            ticks[portal] = strip.out(drone, work);
                            drone.flyHome(strip.player, 0, 1, worn ? null : port);
                            ticks[2 + portal] = strip.home(drone);
                        }
                        String line = (worn ? "worn, " : "placed, ") + way + ", " + tier + ": " + ticks[0] + " > " + ticks[1] + ", " + ticks[2] + " > " + ticks[3];
                        table.append("\n").append(line);
                        if (ticks[1] >= ticks[0] || ticks[3] >= ticks[2]) {
                            slow.add(line);
                        }
                    }
                }
            }
            WrightsMod.LOGGER.info(table.toString());
            WrightsGameTestsCarryFollow.wear(strip.player, ItemStack.EMPTY);
            strip.check(slow.isEmpty(), "A portal saves too little: " + slow);
        });
    }

    /** The old limit in an existing settings file becomes the new one once. What the owner of a server chose stays. */
    @GameTest(template = "test_empty")
    public static void theOldLimitMovesOnce(GameTestHelper helper) {
        int first = WrightsConfig.APEX_WORMHOLE_BLOCKS.get();
        try {
            WrightsConfig.APEX_WORMHOLE_LEVELS.set(0);
            WrightsConfig.APEX_WORMHOLE_BLOCKS.set(32);
            helper.assertTrue(WrightsConfig.movedApexWormhole() && WrightsConfig.apexWormholeBlocks() == 28 && WrightsConfig.APEX_WORMHOLE_LEVELS.get() == 1,
                    "The old limit became " + WrightsConfig.apexWormholeBlocks());
            WrightsConfig.APEX_WORMHOLE_BLOCKS.set(32);
            helper.assertTrue(!WrightsConfig.movedApexWormhole() && WrightsConfig.apexWormholeBlocks() == 32, "Moved twice");
            WrightsConfig.APEX_WORMHOLE_LEVELS.set(0);
            WrightsConfig.APEX_WORMHOLE_BLOCKS.set(50);
            helper.assertTrue(WrightsConfig.movedApexWormhole() && WrightsConfig.apexWormholeBlocks() == 50, "A chosen limit was moved");
        } finally {
            WrightsConfig.APEX_WORMHOLE_BLOCKS.set(first);
            WrightsConfig.APEX_WORMHOLE_LEVELS.set(1);
        }
        helper.succeed();
    }

    /** Forgets who went through a portal. All trips of a test set out in one tick, and would wait for each other. */
    private static void noTurns() {
        try {
            var turns = com.wrights.drone.PortalTrip.class.getDeclaredField("NEXT");
            turns.setAccessible(true);
            ((Map<?, ?>) turns.get(null)).clear();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Opens its wormhole for a way of any length, to measure it. */
    private static void slipOnly(DroneEntity drone, Vec3 to) {
        try {
            var trip = DroneEntity.class.getDeclaredField("trip");
            trip.setAccessible(true);
            ((com.wrights.drone.PortalTrip) trip.get(drone)).slip(drone.blockPosition(), to);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Only a whole Apex, only with its research, and only over the limit. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void onlyAnApexOpensItsOwnWormhole(GameTestHelper helper) {
        var strip = new Strip(helper, 1).chunks(0, 5);
        strip.go(() -> {
            BlockPos port = strip.port(4);
            Vec3 first = strip.at(20.5D, 3.5D);
            Vec3 near = first.add(WrightsConfig.apexWormholeBlocks() - 1, 0.0D, 0.0D);
            Vec3 far = first.add(WrightsConfig.apexWormholeBlocks() + 10, 0.0D, 0.0D);
            for (int step = 0; step < 3; step++) {
                if (step > 0) {
                    research(strip.level, strip.player.getUUID(), step == 1 ? ResearchNode.WORMHOLE : ResearchNode.APEX_WORMHOLE);
                }
                for (int tier = 1; tier <= 5; tier++) {
                    String who = "Tier " + tier + " with " + step + " projects";
                    boolean own = step == 2 && tier == 5;
                    var drone = strip.wright(tier, first);
                    drone.departFromBlock(port, first, 0, 1);
                    strip.out(drone, first);
                    strip.check(strip.seen.contains(Stage.RISE) == own && strip.seen.contains(Stage.ARRIVE) == own, who + " left as " + strip.seen);
                    strip.seen.clear();
                    strip.out(drone, near);
                    strip.check(!strip.seen.contains(Stage.SLIP_IN), who + " took a wormhole for a short way");
                    strip.out(drone, first);
                    strip.seen.clear();
                    strip.out(drone, far);
                    strip.check(strip.seen.contains(Stage.SLIP_IN) == (step == 2 && tier == 5), who + " went far as " + strip.seen);
                    strip.seen.clear();
                    drone.flyHome(strip.player, 0, 1, port);
                    int home = strip.home(drone);
                    strip.check(strip.seen.contains(Stage.DOWN) == own && (own || strip.seen.stream().noneMatch(Stage::portal)), who + " came home as " + strip.seen);
                    strip.check(step < 2 || tier < 5 || home < 30, "An Apex took " + home + " ticks home");
                }
            }
            // One with a lesser part is no Apex.
            var mixed = strip.wright(5, first);
            mixed.setParts(new Loadout(5, 4, 5, 5));
            mixed.departFromBlock(port, first, 0, 1);
            strip.out(mixed, first);
            strip.check(strip.seen.stream().noneMatch(Stage::portal), "One with a Tempest part left as " + strip.seen);
            strip.seen.clear();
            strip.out(mixed, far);
            strip.check(!strip.seen.contains(Stage.SLIP_IN), "One with a Tempest part took a wormhole");
        });
    }

    /** It comes out one block from its goal, in a free block, whatever stands there. With no free block it flies. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aBlockedPlaceToComeOut(GameTestHelper helper) {
        var strip = new Strip(helper, 2).chunks(0, 5);
        strip.go(() -> {
            research(strip.level, strip.player.getUUID(), ResearchNode.WORMHOLE, ResearchNode.APEX_WORMHOLE);
            BlockPos port = strip.port(4);
            Vec3 first = strip.at(8.5D, 6.5D);
            Vec3 goal = strip.at(70.5D, 6.5D);
            BlockPos middle = BlockPos.containing(goal);
            // In the order in which it looks for a free one, so that each block shuts the place it came out at before.
            BlockPos[] around = {middle.west(), middle.south(), middle.north(), middle.east(), middle.above(), middle.below()};
            List<Vec3> outs = new ArrayList<>();
            for (int shut = 0; shut <= around.length; shut++) {
                if (shut > 0) {
                    strip.level.setBlockAndUpdate(around[shut - 1], Blocks.STONE.defaultBlockState());
                }
                var drone = strip.wright(5, first);
                drone.departFromBlock(port, first, 0, 1);
                strip.out(drone, first);
                strip.seen.clear();
                Vec3[] out = {null};
                strip.watch = one -> out[0] = out[0] == null && one.portalStage() == Stage.SLIP_OUT ? one.position() : out[0];
                strip.out(drone, goal);
                strip.watch = one -> { };
                if (out[0] == null) {
                    strip.check(shut == around.length, "It flew with " + shut + " blocks shut");
                } else {
                    strip.check(Math.abs(out[0].distanceTo(goal) - 1.0D) < 0.01D && strip.level.getBlockState(BlockPos.containing(out[0])).isAir() && !outs.contains(out[0]),
                            "With " + shut + " shut it came out at " + out[0]);
                    outs.add(out[0]);
                }
            }
            strip.check(outs.size() == around.length && outs.getFirst().x < goal.x, "It came out at " + outs);
            // The place is shut while it is on its way.
            for (BlockPos pos : around) {
                strip.level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            }
            var drone = strip.wright(5, first);
            drone.departFromBlock(port, first, 0, 1);
            strip.out(drone, first);
            Vec3[] out = {null};
            strip.watch = one -> {
                if (one.portalStage() == Stage.SLIP_IN) {
                    strip.level.setBlockAndUpdate(middle.west(), Blocks.STONE.defaultBlockState());
                }
                out[0] = out[0] == null && one.portalStage() == Stage.SLIP_OUT ? one.position() : out[0];
            };
            strip.out(drone, goal);
            strip.watch = one -> { };
            strip.check(out[0] != null && strip.level.getBlockState(BlockPos.containing(out[0])).isAir() && Math.abs(out[0].distanceTo(goal) - 1.0D) < 0.01D, "It came out in a block: " + out[0]);
        });
    }

    /** Saved and loaded in every tick of the way out, between two places and home. It always comes to the end. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void savedInEveryTickOfTheWay(GameTestHelper helper) {
        var strip = new Strip(helper, 3).chunks(0, 5);
        strip.go(() -> {
            BlockPos port = strip.port(4);
            Vec3 first = strip.at(12.5D, 3.5D);
            Vec3 far = strip.at(70.5D, 3.5D);
            for (int step = 0; step < 2; step++) {
                if (step == 1) {
                    research(strip.level, strip.player.getUUID(), ResearchNode.WORMHOLE, ResearchNode.APEX_WORMHOLE);
                }
                for (int leg = 0; leg < 3; leg++) {
                    for (int after = 0; after < 45; after++) {
                        var drone = strip.wright(5, first);
                        drone.departFromBlock(port, first, 0, 1);
                        if (leg > 0) {
                            strip.out(drone, first);
                        }
                        if (leg == 2) {
                            strip.out(drone, far);
                            drone.flyHome(strip.player, 0, 1, port);
                        }
                        Vec3 to = leg == 0 ? first : far;
                        for (int i = 0; i < after && !(leg == 2 && drone.isRemoved()); i++) {
                            if (leg < 2 && !drone.launching() && drone.position().distanceToSqr(to) > 0.01D) {
                                drone.travel(to, CellPlacement.flyStep(5, drone.distanceToSqr(to)));
                            }
                            drone.tick();
                        }
                        if (leg == 2 && drone.isRemoved()) {
                            break;
                        }
                        var again = strip.reloaded(drone);
                        if (leg < 2) {
                            strip.check(strip.out(again, to) < 60, "Leg " + leg + " took too long after " + after);
                        } else {
                            strip.check(again.returning() && strip.home(again) < 100, "Home took too long after " + after);
                        }
                    }
                }
            }
        });
    }

    /** The research is finished, and the port broken, in every tick of a flight home and out. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void researchedOrBrokenInEveryTickOfAFlight(GameTestHelper helper) {
        var strip = new Strip(helper, 4).chunks(0, 5);
        strip.go(() -> {
            Vec3 work = strip.at(50.5D, 3.5D);
            var ledger = ResearchLedger.get(strip.level.getServer());
            for (int what = 0; what < 3; what++) {
                for (int after = 0; after < 90; after++) {
                    BlockPos port = strip.port(4);
                    var drone = strip.wright(5, work);
                    int[] left = {after};
                    int kind = what;
                    strip.watch = one -> {
                        if (left[0]-- == 0) {
                            if (kind == 0) {
                                research(strip.level, strip.player.getUUID(), ResearchNode.WORMHOLE, ResearchNode.APEX_WORMHOLE);
                            } else if (kind == 1) {
                                strip.level.setBlock(port, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
                            } else {
                                strip.level.setBlockAndUpdate(port.above(2), Blocks.STONE.defaultBlockState());
                            }
                        }
                    };
                    drone.departFromBlock(port, work, 0, 1);
                    strip.out(drone, work);
                    boolean flies = left[0] >= 0 || kind != 0;
                    drone.flyHome(strip.player, 0, 1, port);
                    strip.seen.clear();
                    int home = strip.home(drone);
                    strip.watch = one -> { };
                    strip.check(home < 150, "Home after " + home);
                    strip.check(strip.seen.contains(Stage.DOWN) != flies, "Event " + kind + " after " + after + ": it came home as " + strip.seen);
                    ledger.forget(strip.player.getUUID(), ResearchNode.APEX_WORMHOLE);
                    strip.level.setBlock(port.above(2), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        });
    }

    /** Hills are flown over, also by the fastest, and a wright that starts or works under a roof goes straight and is never held up. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void overHillsAndOutOfRooms(GameTestHelper helper) {
        var strip = new Strip(helper, 5).chunks(0, 5);
        strip.go(() -> {
            BlockPos port = strip.port(2);
            Vec3 work = strip.at(80.5D, 2.5D);
            int plain = 0;
            for (int height : new int[] {0, 6, 20}) {
                for (int x = 34; height > 0 && x < 40; x++) {
                    for (int y = 0; y < height; y++) {
                        strip.level.setBlock(strip.corner.offset(x, y, 8), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
                for (int tier = 1; tier <= 5; tier++) {
                    int[] inside = {0};
                    strip.watch = one -> inside[0] += one.portalStage().hidden() || !one.level().getBlockState(one.blockPosition()).is(Blocks.STONE) ? 0 : 1;
                    var drone = strip.wright(tier, work);
                    drone.departFromBlock(port, work, 0, 1);
                    int there = strip.out(drone, work);
                    drone.flyHome(strip.player, 0, 1, port);
                    int home = strip.home(drone);
                    strip.check(inside[0] == 0, "Tier " + tier + " was " + inside[0] + " ticks inside a hill of " + height);
                    plain = height == 0 && tier == 1 ? there : plain;
                    strip.check(tier > 1 || there <= plain + 30, "A hill of " + height + " takes a Scout " + there + " ticks and not " + plain);
                    strip.check(home < 400, "Home after " + home);
                    strip.watch = one -> { };
                }
            }
            // A roof over the port, with the free block it needs.
            for (int x = 0; x < 12; x++) {
                for (int z = 2; z < 15; z++) {
                    strip.level.setBlock(strip.corner.offset(x, 4, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            var drone = strip.wright(1, work);
            drone.departFromBlock(port, work, 0, 1);
            strip.check(strip.out(drone, work) <= plain + 60, "It was held up under a roof");
            drone.flyHome(strip.player, 0, 1, port);
            strip.check(strip.home(drone) < 400, "It did not come in under the roof");
        });
    }

    /** Ten chunks between the port and the work are not loaded. The wright is never lost there, both ways, with and without research. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void pastLandThatIsNotLoaded(GameTestHelper helper) {
        var strip = new Strip(helper, 6).chunks(0, 1).chunks(14, 15);
        strip.go(() -> {
            strip.check(!strip.level.isLoaded(strip.corner.offset(8 * 16, 0, 8)), "The land between is loaded");
            BlockPos port = strip.port(4);
            Vec3 work = strip.at(15 * 16 + 4, 3.5D);
            for (int step = 0; step < 3; step++) {
                if (step > 0) {
                    research(strip.level, strip.player.getUUID(), step == 1 ? ResearchNode.WORMHOLE : ResearchNode.APEX_WORMHOLE);
                }
                for (int tier : new int[] {1, 5}) {
                    var drone = strip.wright(tier, work);
                    strip.watch = one -> strip.check(one.isRemoved() || strip.level.isPositionEntityTicking(one.blockPosition()), "It hangs where nothing moves: " + one.position());
                    drone.departFromBlock(port, work, 0, 1);
                    int there = strip.out(drone, work);
                    drone.flyHome(strip.player, 0, 1, port);
                    int home = strip.home(drone);
                    strip.watch = one -> { };
                    WrightsMod.LOGGER.info("WORMHOLE past {} blocks with {} projects, tier {}: out {} home {} ticks", 14 * 16, step, tier, there, home);
                    strip.check(!strip.seen.contains(Stage.SLIP_IN) || tier == 5 && step == 2, "Tier " + tier + " with " + step + " projects took a wormhole of its own");
                    boolean own = tier == 5 && step == 2;
                    strip.check(strip.seen.contains(Stage.DOWN) == own && (own || strip.seen.stream().noneMatch(Stage::portal)), "Tier " + tier + " with " + step + " projects came home as " + strip.seen);
                    int flight = com.wrights.drone.PortalTrip.flight(work.distanceTo(WrightHomes.hatch(port)), tier);
                    strip.check(!own ? home >= flight * 8 / 10 : home < flight, "Home after " + home + " ticks, and the flight takes " + flight);
                }
            }
        });
    }

    /** From the port a player wears and back to it, while the player goes on: only an Apex with its own research by portal. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void fromThePortAPlayerWears(GameTestHelper helper) {
        var strip = new Strip(helper, 7).chunks(0, 5);
        strip.go(() -> {
            Vec3 work = strip.at(74.5D, 3.5D);
            WrightsGameTestsCarryFollow.wear(strip.player, new ItemStack(com.wrights.item.ModItems.PERSONAL_WRIGHTPORT.get()));
            for (int step = 0; step < 3; step++) {
                if (step > 0) {
                    research(strip.level, strip.player.getUUID(), step == 1 ? ResearchNode.WORMHOLE : ResearchNode.APEX_WORMHOLE);
                }
                for (int tier : new int[] {1, 4, 5}) {
                    boolean portal = step == 2 && tier == 5;
                    strip.player.setPos(strip.at(8.5D, 0.0D));
                    var drone = strip.wright(tier, work);
                    drone.departFromPlayer(strip.player, work, 0, 1);
                    strip.out(drone, work);
                    strip.check(strip.seen.contains(Stage.PACK_OUT) == portal && strip.seen.contains(Stage.ARRIVE) == portal && !strip.seen.contains(Stage.SLIP_IN) && !strip.seen.contains(Stage.RISE), "Tier " + tier + " with " + step + " projects left as " + strip.seen);
                    strip.seen.clear();
                    drone.flyHome(strip.player, 0, 1, null);
                    strip.watch = one -> {
                        // The player walks.
                        Vec3 at = strip.player.position();
                        strip.player.setPos(at.x + (at.x < strip.corner.getX() + 24 ? 0.2D : 0.0D), at.y, at.z);
                    };
                    strip.home(drone);
                    strip.watch = one -> { };
                    strip.check(strip.seen.contains(Stage.ENTER) == portal && strip.seen.contains(Stage.PACK_IN) == portal && !strip.seen.contains(Stage.SLIP_IN) && !strip.seen.contains(Stage.DOWN), "Tier " + tier + " with " + step + " projects came home as " + strip.seen);
                }
            }
        });
    }

    // ------------------------------------------------------------------ whole jobs

    private static List<Yard> yards(GameTestHelper helper, int row, int each) {
        List<Yard> yards = new ArrayList<>();
        for (Work work : Work.values()) {
            for (int i = 0; i < each; i++) {
                yards.add(new Yard(helper.getLevel(), 7300 + yards.size() * 4, 7600 + row * 8, work));
            }
        }
        return yards;
    }

    /** Jobs of every kind with ports that work together: with no research, with both projects, and with Wormhole finished on the way. Only an Apex opens a portal at its work. */
    @GameTest(template = "test_empty", batch = "wormhole1", timeoutTicks = 6000)
    public static void jobsWithAndWithoutTheResearch(GameTestHelper helper) {
        Map<Yard, List<UUID>> before = new HashMap<>();
        Map<Yard, EnumSet<Stage>> seen = new HashMap<>();
        Map<Yard, Integer> kind = new HashMap<>();
        Set<Yard> found = new HashSet<>();
        run(helper, yards(helper, 0, 6), 2500, 2, (yard, i) -> {
            kind.put(yard, i % 3);
            seen.put(yard, EnumSet.noneOf(Stage.class));
            yard.together = true;
            yard.port(i % 2 == 0 ? 5 : 1, FULL);
            yard.port(3, FULL);
            note(before, yard);
            if (i % 3 == 1) {
                research(yard.level, yard.player.getUUID(), ResearchNode.WORMHOLE, ResearchNode.APEX_WORMHOLE);
            }
        }, (yard, now) -> {
            flyers(yard).forEach(drone -> {
                seen.get(yard).add(drone.portalStage());
                helper.assertTrue(kind.get(yard) == 1 && drone.parts().rotor() == 5 || !WrightsGameTestsPortHops.awayFromPorts(drone), "A portal away from a port, at " + drone.position());
            });
            if (kind.get(yard) == 2 && yard.changed() >= 2 && found.add(yard)) {
                research(yard.level, yard.player.getUUID(), ResearchNode.WORMHOLE);
            }
        }, (yard, i) -> {
            var stages = seen.get(yard);
            boolean out = stages.contains(Stage.ARRIVE);
            boolean right = switch (kind.get(yard)) {
                case 0 -> stages.stream().noneMatch(Stage::portal);
                case 1 -> out || i % 2 == 1;
                default -> found.contains(yard);
            };
            if (!right || stages.contains(Stage.SLIP_IN)) {
                return "kind " + kind.get(yard) + " travelled as " + stages;
            }
            // Ports that work together may swap wrights. All of them are in one of the two, once.
            List<UUID> there = yard.ports.stream().flatMap(port -> ((WrightportBlockEntity) yard.level.getBlockEntity(port.getBlockPos())).swarm().units().stream()).map(Swarm.Unit::id).sorted().toList();
            String wrong = WrightsGameTestsDryPort.finished(yard, 3);
            return wrong != null ? wrong : there.equals(before.get(yard).stream().sorted().toList()) ? null : "had " + before.get(yard) + " and has " + there;
        });
    }

    /** Parts of the way without a portal. */
    private enum Part {
        RISES, FLIES_OUT, WORKS, FLIES_HOME, DOCKS;

        boolean is(DroneEntity drone, BlockPos port) {
            double away = drone.position().distanceTo(WrightHomes.hatch(port));
            return switch (this) {
                case RISES -> !drone.returning() && drone.launching();
                case FLIES_OUT -> !drone.returning() && !drone.launching() && away < 6.0D;
                case WORKS -> !drone.returning() && !drone.launching();
                case FLIES_HOME -> drone.returning() && drone.dockShrink() == 0.0F;
                case DOCKS -> drone.returning() && drone.dockShrink() > 0.0F;
            };
        }
    }

    /** With no research, the port is broken, or the wright saved and loaded, in each part of the way. One wright afterwards, and all blocks. */
    @GameTest(template = "test_empty", batch = "wormhole2", timeoutTicks = 6000)
    public static void aFlightBrokenOffInEachPart(GameTestHelper helper) {
        Part[] parts = Part.values();
        Map<Yard, Part> at = new HashMap<>();
        Map<Yard, Integer> what = new HashMap<>();
        Map<Yard, List<UUID>> before = new HashMap<>();
        Set<Yard> done = new HashSet<>();
        run(helper, yards(helper, 1, parts.length * 3), 1500, 1, (yard, i) -> {
            int kind = i / parts.length % 3;
            what.put(yard, kind);
            at.put(yard, parts[i % parts.length]);
            yard.port(3, FULL);
            ItemStack wright = WrightsGameTestsModules.fitted(3);
            WrightItem.writeName(wright, "Atlas");
            yard.ports.getFirst().setSwarm(Swarm.EMPTY.addWright(wright, null));
            if (kind == 1) {
                yard.port(3, FULL);
                yard.ports.getLast().setSwarm(Swarm.EMPTY);
            }
            before.put(yard, List.of(yard.ports.getFirst().swarm().units().getFirst().id()));
        }, (yard, now) -> {
            WrightsGameTestsAssembler.listed(yard.player).put(yard.player.getUUID(), yard.player);
            BlockPos port = yard.ports.getFirst().getBlockPos();
            for (DroneEntity drone : done.contains(yard) ? List.<DroneEntity>of() : flyers(yard)) {
                if (!at.get(yard).is(drone, port) || !done.add(yard)) {
                    continue;
                }
                if (what.get(yard) < 2) {
                    yard.level.destroyBlock(port, true);
                    continue;
                }
                CompoundTag saved = new CompoundTag();
                if (!drone.saveAsPassenger(saved)) {
                    done.remove(yard);
                    continue;
                }
                drone.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                yard.level.addFreshEntity(EntityType.loadEntityRecursive(saved, yard.level, entity -> entity));
            }
        }, (yard, i) -> {
            WrightsGameTestsAssembler.logout(yard.player);
            var there = all(yard);
            int stones = yard.wall() + drops(yard.level, yard.corner).stream().mapToInt(item -> stones(item.getItem())).sum()
                    + yard.chest().countItem(Items.STONE) + yard.chest().countItem(Items.COBBLESTONE) + yard.player.getInventory().countItem(Items.STONE) + yard.player.getInventory().countItem(Items.COBBLESTONE);
            String wrong = !done.contains(yard) ? "never seen" : !flyers(yard).isEmpty() ? "still out" : there.size() != 1 ? there.size() + " wrights"
                    : !there.getFirst().name().equals("Atlas") ? "it is now " + there.getFirst()
                    : stones != (yard.work == Work.DIG ? 64 + BLOCKS : 64) ? stones + " stones"
                    : what.get(yard) > 0 && (!yard.job.finished() || yard.changed() != BLOCKS) ? "not done" : null;
            drops(yard.level, yard.corner).forEach(ItemEntity::discard);
            return wrong == null ? null : at.get(yard) + ", kind " + what.get(yard) + ": " + wrong;
        });
    }

    // ------------------------------------------------------------------ hauling

    /** Two chests 44 blocks apart. All is carried and paid the same, and only an Apex with its research slips between them. */
    @GameTest(template = "test_empty", batch = "wormhole3", timeoutTicks = 2400)
    public static void haulingBetweenFarChests(GameTestHelper helper) {
        var level = helper.getLevel();
        int[] tiers = {1, 5, 1, 5, 4, 5};
        int[] projects = {0, 0, 1, 1, 2, 2};
        int count = tiers.length;
        BlockPos[] ports = new BlockPos[count];
        var owners = new net.minecraft.server.level.ServerPlayer[count];
        List<EnumSet<Stage>> seen = new ArrayList<>();
        int[] done = new int[count];
        int[] now = {0};
        for (int i = 0; i < count; i++) {
            ports[i] = new BlockPos(7300 * 16 + 24, 150, (7660 + i * 10) * 16 + 4);
            seen.add(EnumSet.noneOf(Stage.class));
            for (int x = 0; x < 4; x++) {
                level.setChunkForced(7300 + x, ports[i].getZ() >> 4, true);
            }
        }
        helper.onEachTick(() -> {
            if (now[0] == 0) {
                WrightsGameTestsLand.awaken(level, () -> java.util.Arrays.stream(ports).allMatch(port -> java.util.stream.IntStream.range(0, 4)
                        .allMatch(x -> level.isPositionEntityTicking(new BlockPos((7300 + x) * 16 + 8, 150, port.getZ())))));
                for (BlockPos port : ports) {
                    for (int x = 0; x < 4; x++) {
                        if (!level.isPositionEntityTicking(new BlockPos((7300 + x) * 16 + 8, 150, port.getZ()))) {
                            return;
                        }
                    }
                }
                for (int i = 0; i < count; i++) {
                    owners[i] = WrightsGameTestsStorage.player(helper, "Hauler" + i);
                    if (projects[i] > 0) {
                        research(level, owners[i].getUUID(), ResearchNode.WORMHOLE);
                    }
                    if (projects[i] > 1) {
                        research(level, owners[i].getUUID(), ResearchNode.APEX_WORMHOLE);
                    }
                    level.setBlockAndUpdate(ports[i], ModBlocks.WRIGHTPORT.get().defaultBlockState());
                    var port = (WrightportBlockEntity) level.getBlockEntity(ports[i]);
                    port.assignOwner(owners[i].getUUID(), "Hauler" + i);
                    port.setSwarm(Swarm.EMPTY.addWright(WrightItem.tierStack(tiers[i]), null));
                    port.energyStorage().loadAmount(10_000);
                    for (int side : new int[] {-22, 22}) {
                        level.setBlockAndUpdate(ports[i].offset(side, 0, 0), Blocks.BARREL.defaultBlockState());
                    }
                    ((Container) level.getBlockEntity(ports[i].offset(-22, 0, 0))).setItem(0, new ItemStack(Items.COBBLESTONE, 64));
                    owners[i].setPos(ports[i].getX() + 2, ports[i].getY(), ports[i].getZ() + 2);
                    helper.assertTrue(StorageNets.tag(owners[i], level, ports[i].offset(-22, 0, 0), ChestRole.DUMP, null, ports[i]).ok()
                            && StorageNets.tag(owners[i], level, ports[i].offset(22, 0, 0), ChestRole.STORAGE, null, ports[i]).ok(), "Not tagged");
                }
            }
            now[0]++;
            for (int i = 0; i < count; i++) {
                BlockPos at = ports[i];
                int carried = 0;
                for (HaulTrip trip : StorageLedger.get(level.getServer()).trips()) {
                    if (trip.port().pos().equals(at)) {
                        carried += trip.carried();
                        if (trip.entityId() != null && level.getEntity(trip.entityId()) instanceof DroneEntity drone) {
                            seen.get(i).add(drone.portalStage());
                        }
                    }
                }
                int there = ((Container) level.getBlockEntity(at.offset(22, 0, 0))).countItem(Items.COBBLESTONE);
                int all = there + carried + ((Container) level.getBlockEntity(at.offset(-22, 0, 0))).countItem(Items.COBBLESTONE);
                helper.assertTrue(all == 64, "Owner " + i + " has " + all + " cobblestone");
                done[i] = done[i] == 0 && there == 64 ? now[0] : done[i];
            }
        });
        helper.succeedWhen(() -> {
            for (int i = 0; i < count; i++) {
                helper.assertTrue(done[i] > 0, "Not carried: " + i);
                boolean slip = projects[i] == 2 && tiers[i] == 5;
                helper.assertTrue(seen.get(i).contains(Stage.SLIP_IN) == slip && seen.get(i).contains(Stage.RISE) == slip, "Owner " + i + " travelled as " + seen.get(i));
            }
            WrightsMod.LOGGER.info("WORMHOLE hauling 64 over 44 blocks, tiers {} with {} projects: {} ticks", tiers, projects, done);
            for (int i = 0; i < count; i++) {
                for (int side : new int[] {-22, 22}) {
                    StorageNets.untag(owners[i], level, ports[i].offset(side, 0, 0), true);
                    level.setBlock(ports[i].offset(side, 0, 0), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
                }
                level.setBlock(ports[i], Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                level.getEntitiesOfClass(DroneEntity.class, new AABB(ports[i]).inflate(40, 20, 8)).forEach(DroneEntity::discard);
                for (int x = 0; x < 4; x++) {
                    level.setChunkForced(7300 + x, ports[i].getZ() >> 4, false);
                }
            }
        });
    }

    /** Giving all research in creative mode, or by command, gives these too. */
    @GameTest(template = "test_empty")
    public static void allResearchCoversWormholes(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = WrightsGameTestsAssembler.login(helper);
        var apex = new Loadout(WrightTier.APEX, WrightTier.APEX, WrightTier.APEX, WrightTier.APEX);
        try {
            helper.assertTrue(!Wormholes.ports(level, player.getUUID()) && !Wormholes.slips(level, player.getUUID(), apex), "It was free from the start");
            player.getAbilities().instabuild = true;
            helper.assertTrue(Wormholes.ports(level, player.getUUID()) && Wormholes.slips(level, player.getUUID(), apex), "Not in creative mode");
            player.getAbilities().instabuild = false;
            WrightsGameTestsAssembler.research(helper, player);
            helper.assertTrue(Wormholes.ports(level, player.getUUID()) && Wormholes.slips(level, player.getUUID(), apex), "Not with all research");
        } finally {
            player.getAbilities().instabuild = false;
            WrightsGameTestsAssembler.logout(player);
        }
        helper.succeed();
    }
}
