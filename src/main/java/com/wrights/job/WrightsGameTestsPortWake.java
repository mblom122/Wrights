package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.crew.CrewBook;
import com.wrights.crew.JobType;
import com.wrights.dig.DigMode;
import com.wrights.drone.Loadout;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.PortMoves;
import com.wrights.drone.PortWake;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightModules;
import com.wrights.item.ModItems;
import com.wrights.job.WrightsGameTestsSurvey.Camp;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.ore.OreOrder.State;
import com.wrights.ore.OreOrders;
import com.wrights.ore.OreSurvey;
import com.wrights.ore.SurveyBook;
import com.wrights.ore.SurveyFleet;
import com.wrights.platform.Chunks;
import com.wrights.platform.Players;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

import static com.wrights.job.WrightsGameTestsOrders.IRON;
import static com.wrights.job.WrightsGameTestsOrders.VEIN;
import static com.wrights.job.WrightsGameTestsOrders.chestAt;
import static com.wrights.job.WrightsGameTestsOrders.jobs;
import static com.wrights.job.WrightsGameTestsOrders.left;
import static com.wrights.job.WrightsGameTestsOrders.order;

/** Ore orders and surveys over all the ports that work together, and ports and chests in chunks that are not loaded. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsPortWake {
    private static final int FULL = 1_000_000;
    /** A server with little to do runs thousands of ticks in a second, and land takes real time to load. */
    private static final int LAND = 60_000;

    private WrightsGameTestsPortWake() {
    }

    /** A second port of the same player, six chunks to the east, so that the two only just work together. */
    static final class Second {
        final Camp camp;
        final ChunkPos chunk;
        final BlockPos at;

        Second(Camp camp, int wrights) {
            this(camp, wrights, 6);
        }

        /** @param away how many chunks to the east */
        Second(Camp camp, int wrights, int away) {
            this.camp = camp;
            chunk = new ChunkPos(Chunks.x(camp.middle) + away, Chunks.z(camp.middle));
            at = chunk.getBlockAt(8, 100, 8);
            hold(true);
            camp.level.setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
            var port = port();
            port.assignOwner(camp.id, "Orders");
            for (int i = 0; i < wrights; i++) {
                port.setSwarm(port.swarm().addUnit(new Loadout(5, 5, 5, 5), "Far" + i));
                port.setSwarm(port.swarm().withModules(i, WrightModules.NONE.with(ModuleSlot.MINING, new ItemStack(ModItems.SURVEY_MODULE.get()))));
            }
            port.energyStorage().loadAmount(FULL);
            camp.level.setBlockAndUpdate(chestAt(at), Blocks.CHEST.defaultBlockState());
            port.setSupplyChest(chestAt(at));
        }

        void hold(boolean on) {
            ChunkPos.rangeClosed(chunk, 1).forEach(each -> camp.hold(each, on));
        }

        WrightportBlockEntity port() {
            return (WrightportBlockEntity) camp.level.getBlockEntity(at);
        }

        Container chest() {
            return (Container) camp.level.getBlockEntity(chestAt(at));
        }

        boolean loaded() {
            return PortWake.here(camp.level, at);
        }

        boolean awake() {
            return camp.level.isPositionEntityTicking(at);
        }

        int paid() {
            return Math.min(FULL, port().energyCapacity()) - port().energyStored();
        }

        void over() {
            hold(true);
            camp.level.removeBlock(at, false);
            camp.level.removeBlock(chestAt(at), false);
            hold(false);
            WrightsGameTestsOrders.over(camp);
        }
    }

    private static int inChest(Camp camp) {
        return ((Container) camp.level.getBlockEntity(chestAt(camp.at.pos()))).countItem(Items.RAW_IRON);
    }

    private static int out(Camp camp) {
        return camp.level.getEntitiesOfClass(com.wrights.entity.DroneEntity.class, new AABB(camp.at.pos()).inflate(200), drone -> camp.id.equals(drone.ownerId())).size();
    }

    private static boolean mapped(Camp camp, ChunkPos chunk) {
        return camp.count(chunk, IRON) == VEIN;
    }

    private static void start(Camp camp, int iron) {
        camp.check(order(camp, camp.at, DigMode.KEEP, Map.of(IRON, iron)), "No order was made");
    }

    private static boolean is(Camp camp, State state) {
        return order(camp) != null && order(camp).state() == state;
    }

    private static String says(Camp camp) {
        return order(camp) == null ? "no order" : order(camp).state() + " (" + order(camp).text().getString() + ")";
    }

    private static void ready(Camp camp, Second second) {
        camp.check(WrightsGameTestsOrders.awake(camp) && second.awake() && mapped(camp, camp.middle), "Not on the map");
        camp.check(PortMoves.with(camp.level, camp.id, camp.at.pos()).size() == 2, "The ports do not work together");
    }

    private static Camp camp(GameTestHelper helper, int number, int wrights) {
        Camp camp = WrightsGameTestsOrders.camp(helper, number, wrights);
        WrightsGameTestsOrders.vein(camp);
        WrightsGameTestsOrders.survey(camp, 1);
        return camp;
    }

    // ------------------------------------------------------------------ orders over the network

    /** The port with the order has no wright and no power. The other port lends one and pays, and all the ore comes to the port with the order. */
    @GameTest(template = "test_empty", batch = "wake1", timeoutTicks = LAND)
    public static void anOrderBorrowsAWrightAndGetsTheOre(GameTestHelper helper) {
        Camp camp = camp(helper, 500, 0);
        Second second = new Second(camp, 1);
        UUID wright = second.port().swarm().units().getFirst().id();
        camp.power(0);
        helper.startSequence()
                .thenWaitUntil(() -> ready(camp, second))
                .thenExecute(() -> start(camp, 5))
                .thenWaitUntil(() -> camp.check(is(camp, State.DONE) && out(camp) == 0, says(camp)))
                .thenExecute(() -> {
                    camp.check(inChest(camp) == 5 && second.chest().countItem(Items.RAW_IRON) == 0 && left(camp) == VEIN - 5, "In the chests " + inChest(camp) + " and " + second.chest().countItem(Items.RAW_IRON));
                    camp.check(second.port().swarm().contains(wright) && camp.port.swarm().units().isEmpty(), "The wright does not live where it did");
                    camp.check(second.paid() > 0 && camp.port.energyStored() == 0, "The wrong port paid");
                    second.over();
                })
                .thenSucceed();
    }

    /** The ore lies where only the other port reaches. */
    @GameTest(template = "test_empty", batch = "wake1", timeoutTicks = LAND)
    public static void anOrderDigsInTheWholeNetwork(GameTestHelper helper) {
        Camp camp = WrightsGameTestsOrders.camp(helper, 510, 1);
        Second second = new Second(camp, 0);
        ChunkPos beyond = new ChunkPos(Chunks.x(second.chunk) + 1, Chunks.z(second.chunk));
        for (int i = 0; i < VEIN; i++) {
            camp.level.setBlockAndUpdate(beyond.getBlockAt(4 + i % 6, 94 + i / 6, 8), Blocks.IRON_ORE.defaultBlockState());
        }
        OreSurvey.survey(camp.level, beyond, camp.id, done -> { });
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(WrightsGameTestsOrders.awake(camp) && second.awake() && mapped(camp, beyond), "Not on the map"))
                .thenExecute(() -> start(camp, 5))
                .thenWaitUntil(() -> camp.check(is(camp, State.DONE) && out(camp) == 0, says(camp)))
                .thenExecute(() -> {
                    camp.check(inChest(camp) == 5 && second.chest().countItem(Items.RAW_IRON) == 0, "In the chests " + inChest(camp) + " and " + second.chest().countItem(Items.RAW_IRON));
                    camp.check(camp.port.swarm().units().size() + second.port().swarm().units().size() == 1, "The wright is not in one port");
                    second.over();
                })
                .thenSucceed();
    }

    private static List<BuildJob> harvests(Camp camp) {
        return SchematicLibrary.get(camp.level.getServer()).jobsFor(camp.id).stream().filter(job -> !job.finished() && job.harvests()).toList();
    }

    /** The crystals grow where only the other port reaches, and that one has no wright. Eight shards come home, and the wright too. */
    @GameTest(template = "test_empty", batch = "wake1", timeoutTicks = LAND)
    public static void aHarvestWorksInTheWholeNetwork(GameTestHelper helper) {
        Camp camp = WrightsGameTestsOrders.camp(helper, 515, 1);
        Second second = new Second(camp, 0);
        ResearchLedger.get(camp.level.getServer()).finish(camp.id, ResearchNode.MINING);
        ResearchLedger.get(camp.level.getServer()).finish(camp.id, ResearchNode.HARVEST);
        ChunkPos beyond = new ChunkPos(Chunks.x(second.chunk) + 1, Chunks.z(second.chunk));
        BlockPos bud = beyond.getBlockAt(8, 100, 8);
        camp.level.setBlockAndUpdate(bud, Blocks.BUDDING_AMETHYST.defaultBlockState());
        for (Direction side : Direction.values()) {
            // Two are full-grown, and the other sides are closed.
            camp.level.setBlockAndUpdate(bud.relative(side), side.getAxis() != Direction.Axis.Z ? Blocks.STONE.defaultBlockState()
                    : Blocks.AMETHYST_CLUSTER.defaultBlockState().setValue(AmethystClusterBlock.FACING, side));
        }
        Players.teleport(camp.player, camp.level, bud.getX() + 0.5, bud.getY() + 1, bud.getZ() + 5.5, 0, 0);
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(WrightsGameTestsOrders.awake(camp) && second.awake() && camp.level.isPositionEntityTicking(bud), "Not awake"))
                .thenExecute(() -> {
                    HarvestJobs.start(camp.player, new com.wrights.network.BlueprintPayloads.HarvestArea(bud.offset(-2, -2, -2), bud.offset(2, 2, 2), DigMode.KEEP, 0, false));
                    camp.check(harvests(camp).size() == 1, "The harvest did not start");
                })
                .thenWaitUntil(() -> {
                    camp.check(harvests(camp).size() == 1, "The harvest is gone");
                    BuildJob job = harvests(camp).getFirst();
                    camp.check(job.harvested() >= 2 && job.resting() && out(camp) == 0, "Harvested " + job.harvested() + ", out " + out(camp) + ", waits " + job.waitKind());
                })
                .thenExecute(() -> {
                    int shards = ((Container) camp.level.getBlockEntity(chestAt(camp.at.pos()))).countItem(Items.AMETHYST_SHARD) + second.chest().countItem(Items.AMETHYST_SHARD)
                            + camp.player.getInventory().countItem(Items.AMETHYST_SHARD);
                    camp.check(shards == 8 && camp.level.getBlockState(bud).is(Blocks.BUDDING_AMETHYST), shards + " shards");
                    camp.check(camp.port.swarm().units().size() + second.port().swarm().units().size() == 1, "The wright is not in one port");
                    Direction.stream().forEach(side -> camp.level.removeBlock(bud.relative(side), false));
                    camp.level.removeBlock(bud, false);
                    second.over();
                })
                .thenSucceed();
    }

    /** One that stays at its port, or is set to other work, is not lent. */
    @GameTest(template = "test_empty", batch = "wake1", timeoutTicks = LAND)
    public static void whoStaysOrDoesOtherWorkIsNotLent(GameTestHelper helper) {
        Camp camp = camp(helper, 520, 0);
        Second second = new Second(camp, 1);
        UUID wright = second.port().swarm().units().getFirst().id();
        CrewBook book = CrewBook.get(camp.level.getServer());
        book.stay(camp.id, wright, true);
        helper.startSequence()
                .thenWaitUntil(() -> ready(camp, second))
                .thenExecute(() -> start(camp, 5))
                .thenIdle(200)
                .thenExecute(() -> {
                    camp.check(left(camp) == VEIN && is(camp, State.BUSY) && out(camp) == 0, "One that stays: " + says(camp));
                    book.stay(camp.id, wright, false);
                    book.work(camp.id, wright, java.util.Set.of(JobType.HAUL));
                })
                .thenIdle(200)
                .thenExecute(() -> {
                    camp.check(left(camp) == VEIN && is(camp, State.OTHER_WORK) && out(camp) == 0, "One with other work: " + says(camp));
                    book.work(camp.id, wright, java.util.Set.of());
                })
                .thenWaitUntil(() -> camp.check(is(camp, State.DONE) && inChest(camp) == 5, says(camp)))
                .thenExecute(second::over)
                .thenSucceed();
    }

    private static void inTheMiddle(GameTestHelper helper, int number, java.util.function.Consumer<Second> event, java.util.function.Consumer<Second> check) {
        Camp camp = camp(helper, number, 0);
        Second second = new Second(camp, 1);
        camp.power(0);
        int[] had = new int[1];
        helper.startSequence()
                .thenWaitUntil(() -> ready(camp, second))
                .thenExecute(() -> start(camp, 10))
                .thenWaitUntil(() -> camp.check(inChest(camp) >= 2, says(camp)))
                .thenExecute(() -> event.accept(second))
                .thenIdle(300)
                .thenExecute(() -> {
                    had[0] = inChest(camp);
                    camp.check(had[0] + left(camp) == VEIN, "In the chest " + had[0] + ", left " + left(camp));
                    check.accept(second);
                    second.over();
                })
                .thenSucceed();
    }

    @GameTest(template = "test_empty", batch = "wake1", timeoutTicks = LAND)
    public static void nothingIsLostWhenThePortThatLendsIsBroken(GameTestHelper helper) {
        inTheMiddle(helper, 530, second -> second.camp.level.destroyBlock(second.at, true), second -> {
            Camp camp = second.camp;
            int wrights = camp.port.swarm().units().size();
            for (ItemEntity item : camp.level.getEntitiesOfClass(ItemEntity.class, new AABB(second.at).inflate(16, 400, 16))) {
                wrights += Swarm.from(item.getItem()).units().size();
                item.discard();
            }
            wrights += com.wrights.schematic.SchematicLibrary.get(camp.level.getServer()).jobsFor(camp.id).stream().mapToInt(job -> job.crewUnits().size()).sum() > 0 && wrights == 0 ? 1 : 0;
            camp.check(wrights == 1, "There are " + wrights + " wrights, " + says(camp));
        });
    }

    @GameTest(template = "test_empty", batch = "wake1", timeoutTicks = LAND)
    public static void nothingIsLostWhenTheNetworkIsSplit(GameTestHelper helper) {
        inTheMiddle(helper, 540, second -> second.port().setJoins(false), second -> {
            Camp camp = second.camp;
            camp.check(second.port().swarm().units().size() == 1 && camp.port.swarm().units().isEmpty() && out(camp) == 0, "The wright is not at home, " + says(camp));
            camp.check(inChest(camp) < 10 && order(camp).waits(), "It went on alone: " + says(camp));
        });
    }

    /** The order is read back from the disk while a borrowed wright digs for it. */
    @GameTest(template = "test_empty", batch = "wake1", timeoutTicks = LAND)
    public static void anOrderGoesOnAfterItIsReadBack(GameTestHelper helper) {
        Camp camp = camp(helper, 550, 0);
        Second second = new Second(camp, 1);
        helper.startSequence()
                .thenWaitUntil(() -> ready(camp, second))
                .thenExecute(() -> start(camp, 6))
                .thenWaitUntil(() -> camp.check(inChest(camp) >= 1, says(camp)))
                .thenExecute(() -> {
                    var book = OreOrders.get(camp.level.getServer());
                    book.restore(book.save(new net.minecraft.nbt.CompoundTag(), camp.level.registryAccess()), camp.at);
                })
                .thenWaitUntil(() -> camp.check(is(camp, State.DONE) && jobs(camp).isEmpty() && out(camp) == 0, says(camp)))
                .thenExecute(() -> {
                    camp.check(inChest(camp) == 6 && left(camp) == VEIN - 6, "In the chest " + inChest(camp) + ", left " + left(camp));
                    camp.check(camp.port.swarm().units().size() + second.port().swarm().units().size() == 1, "The wright is not in one port");
                    second.over();
                })
                .thenSucceed();
    }

    // ------------------------------------------------------------------ surveys over the network

    /** The wrights of both ports go, each chunk is looked over once, and each port pays for its own. Read back from the disk on the way. */
    @GameTest(template = "test_empty", batch = "wake1", timeoutTicks = LAND)
    public static void aSurveyCoversTheNetworkAndEachPortPaysForItsOwn(GameTestHelper helper) {
        Camp camp = WrightsGameTestsOrders.camp(helper, 560, 1);
        Second second = new Second(camp, 1);
        int full = camp.port.energyStored();
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(WrightsGameTestsOrders.awake(camp) && second.awake(), "Not loaded"))
                .thenExecute(() -> {
                    camp.start();
                    camp.check(SurveyFleet.start(camp.player, second.port()) != null, "Two surveys in one network");
                    camp.check(SurveyFleet.state(camp.level.getServer(), GlobalPos.of(camp.level.dimension(), second.at)) != SurveyFleet.State.NONE, "The other port does not know of it");
                })
                .thenWaitUntil(() -> camp.check(camp.mapped() >= 5, "Mapped " + camp.mapped()))
                .thenExecute(() -> {
                    var book = SurveyBook.get(camp.level.getServer());
                    book.restore(book.save(new net.minecraft.nbt.CompoundTag(), camp.level.registryAccess()), camp.at);
                })
                .thenWaitUntil(() -> camp.check(ChunkPos.rangeClosed(camp.middle, 1).allMatch(chunk -> camp.count(chunk, IRON) >= 0) && ChunkPos.rangeClosed(second.chunk, 1).allMatch(chunk -> camp.count(chunk, IRON) >= 0),
                        "Mapped " + camp.mapped()))
                .thenExecute(() -> {
                    int price = WrightsConfig.surveyEnergy();
                    int one = full - camp.port.energyStored();
                    camp.check(one > 0 && second.paid() > 0 && one + second.paid() == camp.mapped() * price, "Paid " + one + " and " + second.paid() + " for " + camp.mapped());
                    second.over();
                })
                .thenSucceed();
    }

    // ------------------------------------------------------------------ ports that sleep

    private static void asleep(Camp camp, Second second) {
        camp.check(!second.loaded(), "The far port is still loaded");
    }

    /** Nobody is near. The far port is woken by itself for a moment, one wright moves and needs as long as the way takes, and the chunk goes again. */
    @GameTest(template = "test_empty", batch = "wake2", timeoutTicks = LAND)
    public static void aWrightIsFetchedFromAPortThatSleeps(GameTestHelper helper) {
        Camp camp = camp(helper, 600, 0);
        Second second = new Second(camp, 2);
        int[] times = {0, 0, 0, 0};
        List<String> said = new ArrayList<>();
        helper.onEachTick(() -> {
            if (order(camp) == null || times[3] > 0) {
                return;
            }
            times[0]++;
            camp.check(!second.awake(), "Things run in the far chunk");
            times[1] = times[1] == 0 && PortWake.held(camp.id) > 0 ? times[0] : times[1];
            if (times[2] == 0 && !camp.port.swarm().units().isEmpty()) {
                times[2] = times[0];
            }
            if (out(camp) > 0) {
                times[3] = times[0];
            }
            String now = order(camp).text().getString();
            if (said.isEmpty() || !said.getLast().equals(now)) {
                said.add(now);
            }
        });
        helper.startSequence()
                .thenWaitUntil(() -> ready(camp, second))
                .thenExecute(() -> second.hold(false))
                .thenWaitUntil(() -> asleep(camp, second))
                .thenExecute(() -> {
                    // The game may take its time to put the chunk away. Until then nobody knows who lives there.
                    var known = PortWake.sleeping(camp.level, second.at);
                    camp.check(known == null || known.units().size() == 2, "Its wrights are not known");
                    start(camp, 5);
                })
                .thenWaitUntil(() -> camp.check(is(camp, State.DONE) && inChest(camp) == 5 && out(camp) == 0, says(camp)))
                .thenExecute(() -> {
                    WrightsMod.LOGGER.info("PORTWAKE asked {} moved {} left {}, said {}", times[1], times[2], times[3], said);
                    camp.check(times[3] - times[2] >= com.wrights.drone.PortalTrip.flight(96, 5), "It came at once: " + times[2] + " to " + times[3]);
                    camp.check(said.stream().noneMatch(text -> text.contains("turn")), "It said that it waits in line, and nobody else is there");
                    camp.check(said.contains("A wright is on its way from a far wrightport"), "It said " + said);
                    camp.check(PortWake.held(camp.id) == 0, "A chunk is still held");
                })
                .thenWaitUntil(() -> asleep(camp, second))
                .thenExecute(() -> {
                    second.hold(true);
                    camp.check(camp.port.swarm().units().size() == 1 && second.port().swarm().units().size() == 1, "Wrights: " + camp.port.swarm().units().size() + " and " + second.port().swarm().units().size());
                    camp.check(left(camp) == VEIN - 5 && second.paid() == 0, "Left " + left(camp));
                    second.over();
                })
                .thenSucceed();
    }

    /** With the setting off nothing is woken, and the order says why it waits. On again it goes on. */
    @GameTest(template = "test_empty", batch = "wake3", timeoutTicks = LAND)
    public static void withTheSettingOffNothingIsWoken(GameTestHelper helper) {
        WrightsConfig.WAKE_PORTS.set(true);
        Camp camp = camp(helper, 610, 0);
        Second second = new Second(camp, 1);
        helper.startSequence()
                .thenWaitUntil(() -> ready(camp, second))
                .thenExecute(() -> second.hold(false))
                .thenWaitUntil(() -> asleep(camp, second))
                .thenExecute(() -> {
                    WrightsConfig.WAKE_PORTS.set(false);
                    start(camp, 5);
                })
                .thenIdle(300)
                .thenExecute(() -> {
                    String text = order(camp).text().getString();
                    boolean loaded = second.loaded();
                    WrightsConfig.WAKE_PORTS.set(true);
                    camp.check(!loaded && left(camp) == VEIN && PortWake.held(null) == 0, "Something was woken");
                    camp.check(text.equals("The other wrights are too far away. This server does not call them"), "It said " + text);
                })
                .thenWaitUntil(() -> camp.check(is(camp, State.DONE) && inChest(camp) == 5, says(camp)))
                .thenExecute(second::over)
                .thenSucceed();
    }

    /** An ordinary dig in the queue gets a wright the same way. The port near the work is broken while the wright is on its way: it falls out with the port. */
    @GameTest(template = "test_empty", batch = "wake2", timeoutTicks = LAND)
    public static void aJobGetsAFarWrightAndNoneIsLostWithThePort(GameTestHelper helper) {
        Camp camp = camp(helper, 620, 0);
        Second second = new Second(camp, 1);
        helper.startSequence()
                .thenWaitUntil(() -> ready(camp, second))
                .thenExecute(() -> second.hold(false))
                .thenWaitUntil(() -> asleep(camp, second))
                .thenExecute(() -> {
                    com.wrights.ore.OreSight.pick(camp.player, IRON);
                    camp.check(com.wrights.ore.OreBoard.mine(camp.player, new com.wrights.network.OrePayloads.MapMine(camp.at, DigMode.KEEP.ordinal(), 0)), "The map did not start");
                })
                .thenWaitUntil(() -> camp.check(!jobs(camp).isEmpty(), "No job"))
                .thenWaitUntil(() -> camp.check(camp.port.swarm().units().size() == 1, "No wright has come, " + CrewRoster.waitingText(camp.player, com.wrights.schematic.SchematicLibrary.get(camp.level.getServer()), jobs(camp).getFirst())))
                .thenExecute(() -> {
                    camp.check(out(camp) == 0, "It works before it is there");
                    camp.level.destroyBlock(camp.at.pos(), true);
                })
                .thenIdle(200)
                .thenExecute(() -> {
                    var items = camp.level.getEntitiesOfClass(ItemEntity.class, new AABB(camp.at.pos()).inflate(8, 400, 8));
                    camp.check(items.stream().mapToInt(item -> Swarm.from(item.getItem()).units().size()).sum() == 1 && out(camp) == 0 && left(camp) == VEIN, items.size() + " items, out " + out(camp) + ", left " + left(camp));
                    items.forEach(ItemEntity::discard);
                    second.hold(true);
                    camp.check(second.port().swarm().units().isEmpty(), "The wright is there twice");
                    second.over();
                })
                .thenSucceed();
    }

    // ------------------------------------------------------------------ limits

    /** The limits as they come. A changed setting is written to the file, and would be there in the next run too. */
    private static void usualLimits() {
        WrightsConfig.WAKE_PORTS_PLAYER.set(WrightsConfig.WAKE_PORTS_PLAYER.getDefault());
        WrightsConfig.WAKE_PORTS_TOTAL.set(WrightsConfig.WAKE_PORTS_TOTAL.getDefault());
    }

    /** No more than the server allows at once, for each player and in all. The rest wait in line. Only our own ticket is taken back. */
    @GameTest(template = "test_empty", batch = "wake4", timeoutTicks = 400_000)
    public static void neverMoreThanTheLimitsAndAllAreLetGo(GameTestHelper helper) {
        var level = helper.getLevel();
        List<ServerPlayer> players = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            players.add(WrightsGameTestsCarryPlayer.join(helper, new GameProfile(UUID.randomUUID(), "Waker" + i)));
        }
        BlockPos base = helper.absolutePos(BlockPos.ZERO).offset(9000, 0, 9000);
        List<BlockPos> places = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            places.add(base.offset(i * 320, 0, 0));
        }
        // Both are set, as a test that failed in an earlier run may have left something else in the file.
        WrightsConfig.WAKE_PORTS_PLAYER.set(2);
        WrightsConfig.WAKE_PORTS_TOTAL.set(5);
        ChunkPos forced = Chunks.at(places.getFirst());
        int[] most = {0, 0};
        boolean[] asking = {true};
        java.util.Set<BlockPos> loaded = new java.util.HashSet<>();
        helper.onEachTick(() -> {
            for (int i = 0; asking[0] && i < places.size(); i++) {
                if (!loaded.contains(places.get(i)) && PortWake.ask(level, players.get(i / 4).getUUID(), places.get(i)) == PortWake.Answer.READY) {
                    loaded.add(places.get(i));
                }
            }
            most[0] = Math.max(most[0], PortWake.held(null));
            players.forEach(player -> most[1] = Math.max(most[1], PortWake.held(player.getUUID())));
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(loaded.contains(places.getFirst()), "Nothing was woken"))
                .thenExecute(() -> level.setChunkForced(Chunks.x(forced), Chunks.z(forced), true))
                .thenWaitUntil(() -> helper.assertTrue(loaded.size() == places.size(), "Only " + loaded.size() + " had their turn"))
                .thenExecute(() -> {
                    usualLimits();
                    helper.assertTrue(most[0] == 5 && most[1] == 2, "At once " + most[0] + ", and " + most[1] + " for one player");
                    // Two of the first player's are asked for once more, and then the player leaves.
                    asking[0] = false;
                    PortWake.done(level, places.getFirst());
                    helper.assertTrue(PortWake.here(level, places.getFirst()), "What somebody else holds was let go");
                    PortWake.leave(level.getServer(), players.getFirst().getUUID());
                    helper.assertTrue(PortWake.held(players.getFirst().getUUID()) == 0, "The one who left still holds something");
                    helper.assertTrue(PortWake.ask(level, UUID.randomUUID(), base.offset(0, 0, 640)) == PortWake.Answer.NO, "Woken for somebody who is not here");
                    PortWake.ask(level, players.getLast().getUUID(), base.offset(0, 0, 640));
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    helper.assertTrue(PortWake.held(null) > 0, "Nothing is held");
                    PortWake.stop(level.getServer());
                    helper.assertTrue(PortWake.held(null) == 0, "Something is held after the stop");
                })
                .thenWaitUntil(() -> helper.assertTrue(places.stream().skip(1).noneMatch(place -> PortWake.here(level, place)) && PortWake.here(level, places.getFirst()), "The wrong chunks are loaded"))
                .thenExecute(() -> {
                    level.setChunkForced(Chunks.x(forced), Chunks.z(forced), false);
                    players.forEach(player -> level.getServer().getPlayerList().remove(player));
                })
                .thenSucceed();
    }

    // ------------------------------------------------------------------ chests that sleep

    private static void tag(Camp camp, BlockPos port, BlockPos chest, int priority) {
        camp.level.setBlockAndUpdate(chest, Blocks.BARREL.defaultBlockState());
        camp.check(StorageNets.tag(camp.player, camp.level, chest, ChestRole.STORAGE, null, port).ok(), "Not tagged");
        ChestTag tag = StorageNets.tagAt(camp.level, chest);
        StorageLedger.get(camp.level.getServer()).put(new ChestTag(tag.pos(), tag.other(), tag.owner(), tag.port(), tag.role(), tag.filter(), priority, tag.name(), tag.bound(), tag.label()));
    }

    private static int iron(Camp camp, BlockPos chest) {
        return ((Container) camp.level.getBlockEntity(chest)).countItem(Items.RAW_IRON);
    }

    /** The chest with the highest priority sleeps. What is dug goes there all the same, and not in the one that is awake. */
    @GameTest(template = "test_empty", batch = "wake2", timeoutTicks = LAND)
    public static void whatIsDugGoesToTheFirstChestAlsoWhenItSleeps(GameTestHelper helper) {
        digs(helper, 630, true);
    }

    @GameTest(template = "test_empty", batch = "wake6", timeoutTicks = LAND)
    public static void withTheSettingOffTheNextChestIsUsed(GameTestHelper helper) {
        digs(helper, 640, false);
    }

    private static void digs(GameTestHelper helper, int number, boolean on) {
        Camp camp = camp(helper, number, 1);
        Second second = new Second(camp, 0);
        BlockPos near = camp.at.pos().offset(3, 0, 0);
        BlockPos far = second.at.offset(3, 0, 0);
        camp.port.setSupplyChest(null);
        helper.startSequence()
                .thenWaitUntil(() -> ready(camp, second))
                .thenExecute(() -> {
                    tag(camp, camp.at.pos(), near, 0);
                    tag(camp, second.at, far, 5);
                    second.hold(false);
                })
                .thenWaitUntil(() -> asleep(camp, second))
                .thenExecute(() -> {
                    WrightsConfig.WAKE_PORTS.set(on);
                    com.wrights.ore.OreSight.pick(camp.player, IRON);
                    camp.check(com.wrights.ore.OreBoard.mine(camp.player, new com.wrights.network.OrePayloads.MapMine(camp.at, DigMode.KEEP.ordinal(), 0)), "The map did not start");
                })
                .thenWaitUntil(() -> camp.check(left(camp) == 0 && jobs(camp).isEmpty(), "Left " + left(camp) + ", kind " + jobs(camp).stream().map(BuildJob::waitKind).toList()))
                .thenExecute(() -> WrightsConfig.WAKE_PORTS.set(true))
                .thenWaitUntil(() -> {
                    camp.check(PortWake.held(camp.id) == 0, "The chunk is still held");
                    asleep(camp, second);
                })
                .thenExecute(() -> {
                    second.hold(true);
                    camp.check(iron(camp, far) == (on ? VEIN : 0) && iron(camp, near) == (on ? 0 : VEIN), "In the far chest " + iron(camp, far) + ", in the near one " + iron(camp, near));
                    camp.level.removeBlock(near, false);
                    camp.level.removeBlock(far, false);
                    second.over();
                })
                .thenSucceed();
    }

    /** A wright carries to the first chest, though it sleeps, and is away for as long as the way takes. */
    @GameTest(template = "test_empty", batch = "wake2", timeoutTicks = LAND)
    public static void aWrightCarriesToAChestThatSleeps(GameTestHelper helper) {
        Camp camp = WrightsGameTestsOrders.camp(helper, 650, 1);
        Second second = new Second(camp, 0);
        BlockPos dump = camp.at.pos().offset(4, 0, 2);
        BlockPos near = camp.at.pos().offset(3, 0, 0);
        BlockPos far = second.at.offset(3, 0, 0);
        camp.port.setSupplyChest(null);
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(WrightsGameTestsOrders.awake(camp) && second.awake(), "Not loaded"))
                .thenExecute(() -> {
                    tag(camp, camp.at.pos(), near, 0);
                    tag(camp, second.at, far, 5);
                    second.hold(false);
                })
                .thenWaitUntil(() -> asleep(camp, second))
                .thenExecute(() -> {
                    camp.level.setBlockAndUpdate(dump, Blocks.BARREL.defaultBlockState());
                    ((Container) camp.level.getBlockEntity(dump)).setItem(0, new ItemStack(Items.RAW_IRON, 40));
                    camp.check(StorageNets.tag(camp.player, camp.level, dump, ChestRole.DUMP, null, camp.at.pos()).ok(), "Not tagged");
                })
                .thenWaitUntil(() -> camp.check(iron(camp, dump) == 0 && StorageLedger.get(camp.level.getServer()).trips().stream().noneMatch(trip -> trip.port().equals(camp.at)), "In the dump " + iron(camp, dump)))
                .thenWaitUntil(() -> {
                    camp.check(PortWake.held(camp.id) == 0, "The chunk is still held");
                    asleep(camp, second);
                })
                .thenExecute(() -> {
                    second.hold(true);
                    camp.check(iron(camp, far) == 40 && iron(camp, near) == 0, "In the far chest " + iron(camp, far) + ", in the near one " + iron(camp, near));
                    for (BlockPos chest : List.of(dump, near, far)) {
                        camp.level.removeBlock(chest, false);
                    }
                    second.over();
                })
                .thenSucceed();
    }

    /** What a wake costs the server. It is measured, and only a very bad number fails. */
    @GameTest(template = "test_empty", batch = "wake5", timeoutTicks = 2_000_000)
    public static void whatAWakeCosts(GameTestHelper helper) {
        var level = helper.getLevel();
        ServerPlayer player = WrightsGameTestsCarryPlayer.join(helper, new GameProfile(UUID.randomUUID(), "Meter"));
        BlockPos base = helper.absolutePos(BlockPos.ZERO).offset(-9000, 0, 9000);
        List<BlockPos> places = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            places.add(base.offset(i * 320, 0, 0));
        }
        // Made once, and then let go and written to disk, so that only the loading is measured.
        int[] before = {0};
        long[] quiet = {0};
        places.forEach(place -> level.getChunk(place));
        long[] ticks = {0, 0, 0, 0};
        helper.startSequence()
                .thenWaitUntil(() -> {
                    // The test server hurries, and leaves chunks that are to go for later.
                    level.getChunkSource().tick(() -> true, false);
                    helper.assertTrue(places.stream().allMatch(place -> "null".equals(level.getChunkSource().getChunkDebugData(Chunks.at(place)))), "Still in memory: " + level.getChunkSource().getChunkDebugData(Chunks.at(places.getFirst())));
                })
                .thenExecute(() -> {
                    com.wrights.platform.ChunkFiles.await(level);
                    quiet[0] = System.nanoTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(System.nanoTime() - quiet[0] > 3_000_000_000L, "Not quiet yet"))
                .thenExecute(() -> {
                    WrightsConfig.WAKE_PORTS_PLAYER.set(8);
                    WrightsConfig.WAKE_PORTS_TOTAL.set(8);
                    level.getChunkSource().tick(() -> true, false);
                    before[0] = level.getChunkSource().getLoadedChunksCount();
                    ticks[3] = System.nanoTime();
                    places.forEach(place -> PortWake.ask(level, player.getUUID(), place));
                })
                .thenWaitUntil(() -> {
                    long from = System.nanoTime();
                    boolean all = true;
                    for (BlockPos place : places) {
                        all &= PortWake.ask(level, player.getUUID(), place) == PortWake.Answer.READY;
                    }
                    ticks[0]++;
                    ticks[1] += System.nanoTime() - from;
                    helper.assertTrue(all, "Not loaded");
                })
                .thenExecute(() -> {
                    // How long the ticks took while they loaded, and as many before that. The server notes the last hundred itself.
                    long[] times = level.getServer().getTickTimesNanos();
                    int ran = (int) Math.min(49, ticks[0]);
                    long[] took = new long[4];
                    for (int i = 1; i <= ran * 2; i++) {
                        long each = times[Math.floorMod(level.getServer().getTickCount() - i, 100)];
                        int part = i <= ran ? 0 : 2;
                        took[part] += each;
                        took[part + 1] = Math.max(took[part + 1], each);
                    }
                    // Chunks that were read, in full or in part, and those that are only a number in the list.
                    long read = places.stream().flatMap(place -> ChunkPos.rangeClosed(Chunks.at(place), 9)).filter(chunk -> level.getChunkSource().getChunkDebugData(chunk).contains("Ch: ")).count();
                    long full = places.stream().flatMap(place -> ChunkPos.rangeClosed(Chunks.at(place), 9)).filter(chunk -> level.getChunkSource().getChunkNow(Chunks.x(chunk), Chunks.z(chunk)) != null).count();
                    WrightsMod.LOGGER.info("PORTWAKE 8 chunks loaded from disk after {} ms and {} ticks, {} loaded, {} read, {} in the list, 8 asks take {} us, held {}, ticks took {} us together and {} at most, before {} and {}",
                            (System.nanoTime() - ticks[3]) / 1_000_000, ticks[0], full, read, level.getChunkSource().getLoadedChunksCount() - before[0], ticks[1] / Math.max(1, ticks[0]) / 1000, PortWake.held(null),
                            took[0] / 1000, took[1] / 1000, took[2] / 1000, took[3] / 1000);
                    helper.assertTrue(full == places.size(), full + " chunks are loaded for " + places.size());
                    // A thousand that wait in line.
                    for (int i = 0; i < 1000; i++) {
                        PortWake.ask(level, player.getUUID(), base.offset(i * 16, 0, 90_000));
                    }
                    for (int i = 0; i < 200; i++) {
                        PortWake.tick(level.getServer());
                    }
                    long from = System.nanoTime();
                    for (int i = 0; i < 100; i++) {
                        PortWake.tick(level.getServer());
                    }
                    WrightsMod.LOGGER.info("PORTWAKE a tick with 1000 in line and {} held takes {} us", PortWake.held(null), (System.nanoTime() - from) / 100_000);
                    PortWake.stop(level.getServer());
                    usualLimits();
                    level.getServer().getPlayerList().remove(player);
                })
                .thenSucceed();
    }
}
