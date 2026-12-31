package com.wrights.job;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.dig.DigMode;
import com.wrights.job.WrightsGameTestsPortWake.Second;
import com.wrights.job.WrightsGameTestsSurvey.Camp;
import com.wrights.network.OrePayloads;
import com.wrights.ore.OreBoard;
import com.wrights.ore.OreDig;
import com.wrights.ore.OreSight;
import com.wrights.ore.OreSurvey;
import com.wrights.platform.Chunks;
import com.wrights.schematic.SchematicLibrary;

import static com.wrights.job.WrightsGameTestsOrders.IRON;
import static com.wrights.job.WrightsGameTestsOrders.VEIN;

/** Mine selected on the ore map, for ports that work together. In a batch of its own: all chunks are read in one line, and other tests wait for theirs. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsMineNetwork {
    private WrightsGameTestsMineNetwork() {
    }

    private static BlockPos ore(ChunkPos chunk, int index) {
        return chunk.getBlockAt(4 + index % 6, 94 + index / 6, 8);
    }

    /** A vein of iron in that chunk, that the map knows of. */
    private static void vein(Camp camp, ChunkPos chunk) {
        for (int i = 0; i < VEIN; i++) {
            camp.level.setBlockAndUpdate(ore(chunk, i), Blocks.IRON_ORE.defaultBlockState());
        }
        OreSurvey.survey(camp.level, chunk, camp.id, done -> { });
    }

    private static int left(Camp camp, ChunkPos chunk) {
        return (int) java.util.stream.IntStream.range(0, VEIN).filter(i -> camp.level.getBlockState(ore(chunk, i)).is(Blocks.IRON_ORE)).count();
    }

    private static boolean mine(Camp camp, GlobalPos port, int wrights) {
        return OreBoard.mine(camp.player, new OrePayloads.MapMine(port, DigMode.KEEP.ordinal(), wrights));
    }

    private static OrePayloads.MapView view(Camp camp, GlobalPos port) {
        return OreBoard.view(camp.player, Optional.of(port), DigMode.KEEP);
    }

    private static GlobalPos at(Second second) {
        return GlobalPos.of(second.camp.level.dimension(), second.at);
    }

    /** Everywhere that what is dug may end up. */
    private static int iron(Camp camp, Second second) {
        return ((Container) camp.level.getBlockEntity(WrightsGameTestsOrders.chestAt(camp.at.pos()))).countItem(Items.RAW_IRON) + second.chest().countItem(Items.RAW_IRON)
                + camp.player.getInventory().countItem(Items.RAW_IRON)
                + camp.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(camp.at.pos()).inflate(200)).stream().filter(item -> item.getItem().is(Items.RAW_IRON)).mapToInt(item -> item.getItem().getCount()).sum();
    }

    private static List<BlockPos> blocks(Camp camp, BuildJob job) {
        return SchematicLibrary.get(camp.level.getServer()).schematic(job.schematicId()).orElseThrow().entries().stream().map(entry -> job.min().offset(entry.x(), entry.y(), entry.z())).toList();
    }

    /** The blocks of all the jobs there are now, each as often as it is on one. */
    private static List<BlockPos> planned(Camp camp) {
        return WrightsGameTestsOrders.jobs(camp).stream().flatMap(job -> blocks(camp, job).stream()).toList();
    }

    private static void ready(Camp camp, Second second, ChunkPos... veins) {
        camp.check(WrightsGameTestsOrders.awake(camp) && second.awake(), "Not loaded");
        for (ChunkPos chunk : veins) {
            camp.check(camp.count(chunk, IRON) == VEIN && camp.level.isPositionEntityTicking(ore(chunk, 0)), "Not on the map");
        }
        OreSight.pickAll(camp.player);
        camp.check(OreSight.pick(camp.player, IRON), "No pick");
    }

    /** The ore lies where only the other port reaches. The page counts it, and the wright that lives there digs it. */
    @GameTest(template = "test_empty", batch = "mine_network", timeoutTicks = 3600)
    public static void itDigsInTheLandOfAConnectedPort(GameTestHelper helper) {
        Camp camp = WrightsGameTestsOrders.camp(helper, 700, 1);
        Second second = new Second(camp, 1);
        ChunkPos beyond = new ChunkPos(Chunks.x(second.chunk) + 1, Chunks.z(second.chunk));
        vein(camp, beyond);
        var near = second.port().swarm().units().getFirst().id();
        helper.startSequence()
                .thenWaitUntil(() -> ready(camp, second, beyond))
                .thenExecute(() -> {
                    var view = view(camp, camp.at);
                    camp.check(view.tiles().isEmpty(), "The ore is among the chunks round the first port");
                    camp.check(view.land().ports() == 2 && view.land().counts().getOrDefault(IRON, 0) == VEIN && view.land().left() == 49, "It counts " + view.land());
                    camp.check(view.plan().blocks() == VEIN && view.plan().energy() > 0, "The plan is " + view.plan());
                    camp.check(mine(camp, camp.at, 1), "It did not start");
                })
                .thenWaitUntil(() -> camp.check(!OreDig.busy(camp.at), "Still at it"))
                .thenExecute(() -> camp.check(planned(camp).size() == VEIN, "On jobs: " + planned(camp).size()))
                .thenWaitUntil(() -> camp.check(WrightsGameTestsOrders.jobs(camp).stream().anyMatch(job -> !job.crewUnits().isEmpty()), "Nobody goes"))
                .thenExecute(() -> camp.check(WrightsGameTestsOrders.jobs(camp).getFirst().crewUnits().contains(near), "The one far away goes"))
                .thenWaitUntil(() -> camp.check(WrightsGameTestsOrders.jobs(camp).isEmpty() && left(camp, beyond) == 0 && iron(camp, second) == VEIN, "Left " + left(camp, beyond) + ", dug " + iron(camp, second)))
                .thenExecute(second::over)
                .thenSucceed();
    }

    /** Two veins where both ports reach, and it is started at both. Each block is counted, dug and paid for once. */
    @GameTest(template = "test_empty", batch = "mine_network", timeoutTicks = 3600)
    public static void landOfTwoPortsIsDugOnce(GameTestHelper helper) {
        Camp camp = WrightsGameTestsOrders.camp(helper, 710, 1);
        Second second = new Second(camp, 1, 3);
        ChunkPos one = new ChunkPos(Chunks.x(camp.middle) + 1, Chunks.z(camp.middle));
        ChunkPos two = new ChunkPos(Chunks.x(camp.middle) + 2, Chunks.z(camp.middle));
        vein(camp, one);
        vein(camp, two);
        // The first job may be done before the last one is there.
        Map<UUID, List<BlockPos>> jobs = new HashMap<>();
        helper.onEachTick(() -> WrightsGameTestsOrders.jobs(camp).forEach(job -> jobs.computeIfAbsent(job.id(), id -> blocks(camp, job))));
        helper.startSequence()
                .thenWaitUntil(() -> ready(camp, second, one, two))
                .thenExecute(() -> {
                    for (GlobalPos port : List.of(camp.at, at(second))) {
                        var land = view(camp, port).land();
                        // Two squares of 5 by 5, 3 apart.
                        camp.check(land.ports() == 2 && land.counts().getOrDefault(IRON, 0) == 2 * VEIN && land.left() == 40 - 2, "It counts " + land);
                    }
                    camp.check(mine(camp, camp.at, 0) && mine(camp, at(second), 0), "It did not start");
                })
                .thenWaitUntil(() -> camp.check(!OreDig.busy(camp.at) && !OreDig.busy(at(second)), "Still at it"))
                .thenIdle(1)
                .thenExecute(() -> {
                    List<BlockPos> blocks = jobs.values().stream().flatMap(List::stream).toList();
                    camp.check(blocks.size() == 2 * VEIN && new HashSet<>(blocks).size() == blocks.size(), "On jobs: " + blocks.size() + ", of them different " + new HashSet<>(blocks).size());
                })
                .thenWaitUntil(() -> camp.check(WrightsGameTestsOrders.jobs(camp).isEmpty() && left(camp, one) + left(camp, two) == 0, "Left " + left(camp, one) + " and " + left(camp, two)))
                .thenIdle(40)
                .thenExecute(() -> {
                    camp.check(iron(camp, second) == 2 * VEIN, "Dug " + iron(camp, second));
                    second.over();
                })
                .thenSucceed();
    }

    /** A port that is set to work alone keeps its land to itself, and does not take from others. */
    @GameTest(template = "test_empty", batch = "mine_network", timeoutTicks = 3600)
    public static void aPortThatWorksAloneIsLeftOut(GameTestHelper helper) {
        Camp camp = WrightsGameTestsOrders.camp(helper, 720, 1);
        Second second = new Second(camp, 1);
        ChunkPos beyond = new ChunkPos(Chunks.x(second.chunk) + 1, Chunks.z(second.chunk));
        vein(camp, beyond);
        second.port().setJoins(false);
        helper.startSequence()
                .thenWaitUntil(() -> ready(camp, second, beyond))
                .thenExecute(() -> {
                    var view = view(camp, camp.at);
                    camp.check(view.land().ports() == 1 && view.land().counts().isEmpty() && view.plan().blocks() == 0, "It counts " + view.land());
                    camp.check(!mine(camp, camp.at, 0), "It digs in the land of a port that works alone");
                    vein(camp, camp.middle);
                })
                .thenWaitUntil(() -> ready(camp, second, camp.middle, beyond))
                .thenExecute(() -> {
                    camp.check(view(camp, at(second)).land().counts().getOrDefault(IRON, 0) == VEIN, "The one alone counts " + view(camp, at(second)).land());
                    camp.check(mine(camp, at(second), 0), "The one alone does not dig its own");
                })
                .thenWaitUntil(() -> camp.check(!OreDig.busy(at(second)), "Still at it"))
                .thenExecute(() -> {
                    camp.check(planned(camp).size() == VEIN && planned(camp).stream().allMatch(pos -> Chunks.at(pos).equals(beyond)), "It digs " + planned(camp));
                    second.over();
                })
                .thenSucceed();
    }

    /** The other port's land is on the map and not loaded. It is left out as for an ore order, stays on the map, and the rest is dug. */
    @GameTest(template = "test_empty", batch = "mine_network", timeoutTicks = 3600)
    public static void landThatIsNotLoadedIsLeftOut(GameTestHelper helper) {
        Camp camp = WrightsGameTestsOrders.camp(helper, 730, 1);
        Second second = new Second(camp, 0);
        ChunkPos beyond = new ChunkPos(Chunks.x(second.chunk) + 1, Chunks.z(second.chunk));
        vein(camp, beyond);
        helper.startSequence()
                .thenWaitUntil(() -> ready(camp, second, beyond))
                .thenExecute(() -> second.hold(false))
                .thenWaitUntil(() -> camp.check(!second.awake() && !camp.level.isPositionEntityTicking(ore(beyond, 0)), "Still loaded"))
                .thenExecute(() -> {
                    camp.check(view(camp, camp.at).land().counts().getOrDefault(IRON, 0) == VEIN, "It is not counted");
                    camp.check(mine(camp, camp.at, 0), "It did not start");
                })
                .thenWaitUntil(() -> camp.check(!OreDig.busy(camp.at), "Still at it"))
                .thenExecute(() -> {
                    camp.check(planned(camp).isEmpty(), "A job where nobody can work: " + planned(camp));
                    vein(camp, camp.middle);
                })
                .thenWaitUntil(() -> camp.check(camp.count(camp.middle, IRON) == VEIN, "Not on the map"))
                .thenExecute(() -> camp.check(mine(camp, camp.at, 0), "It did not start again"))
                .thenWaitUntil(() -> camp.check(!OreDig.busy(camp.at), "Still at it"))
                .thenExecute(() -> camp.check(planned(camp).size() == VEIN, "On jobs: " + planned(camp).size()))
                .thenWaitUntil(() -> camp.check(WrightsGameTestsOrders.jobs(camp).isEmpty() && left(camp, camp.middle) == 0, "Left " + left(camp, camp.middle)))
                .thenExecute(() -> {
                    camp.check(camp.count(beyond, IRON) == VEIN, "The land that is away went off the map");
                    second.over();
                })
                .thenSucceed();
    }
}
