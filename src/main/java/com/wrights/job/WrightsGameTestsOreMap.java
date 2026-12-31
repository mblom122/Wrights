package com.wrights.job;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.MineLaunch;
import com.wrights.dig.DigMode;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.item.ModItems;
import com.wrights.job.WrightsGameTestsSurvey.Camp;
import com.wrights.network.OrePayloads;
import com.wrights.ore.OreBoard;
import com.wrights.ore.OreDig;
import com.wrights.ore.OreLedger;
import com.wrights.ore.OreSight;
import com.wrights.ore.OreSurvey;
import com.wrights.platform.Chunks;
import com.wrights.platform.Entities;
import com.wrights.platform.Players;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;

/** The ore map of a port, and mining from it. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsOreMap {
    private static final String IRON = "c:ores/iron";
    private static final String GOLD = "c:ores/gold";
    private static final String DIAMOND = "c:ores/diamond";

    private WrightsGameTestsOreMap() {
    }

    /** A camp whose player has that lens and a controller, and the chunks round it on the map. */
    private static Camp camp(GameTestHelper helper, int number, int lens) {
        Camp camp = new Camp(helper, 20 + number, 2);
        ready(camp.player, lens);
        return camp;
    }

    private static void ready(ServerPlayer player, int lens) {
        var ledger = ResearchLedger.get(player.level().getServer());
        ledger.finish(player.getUUID(), ResearchNode.SURVEY);
        ledger.finish(player.getUUID(), ResearchNode.KEEP_BLOCKS);
        ledger.takeLenses(player.getUUID());
        for (int level = 1; level <= lens; level++) {
            ledger.fitLens(player.getUUID(), level);
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
    }

    private static void survey(Camp camp, UUID player) {
        camp.around(1).forEach(chunk -> OreSurvey.survey(camp.level, chunk, player, done -> {
        }));
    }

    private static boolean mine(ServerPlayer player, GlobalPos port) {
        return mine(player, port, DigMode.KEEP);
    }

    private static boolean mine(ServerPlayer player, GlobalPos port, DigMode mode) {
        return OreBoard.mine(player, new OrePayloads.MapMine(port, mode.ordinal(), 0));
    }

    private static List<BuildJob> jobs(Camp camp, UUID player) {
        return SchematicLibrary.get(camp.level.getServer()).jobsFor(player).stream().filter(job -> MineLaunch.oresTitle(job.blueprintName())).toList();
    }

    /** The blocks of a job, with what they are. */
    private static List<String> blocks(Camp camp, BuildJob job) {
        Schematic schematic = SchematicLibrary.get(camp.level.getServer()).schematic(job.schematicId()).orElseThrow();
        return schematic.entries().stream().map(entry -> camp.level.getBlockState(job.min().offset(entry.x(), entry.y(), entry.z())).getBlock().getName().getString()).sorted().toList();
    }

    /** Whether wrights can work in every chunk round the port. It takes a moment after they are loaded. */
    private static boolean awake(Camp camp) {
        return camp.around(1).stream().allMatch(chunk -> camp.level.isPositionEntityTicking(chunk.getMiddleBlockPosition(0)));
    }

    private static String why(Camp camp, UUID player) {
        return jobs(camp, player).stream().map(job -> ", queued " + job.queued() + ", paused " + job.paused() + ", crew " + job.crewUnits().size() + ", waits " + job.waitKind() + ", at " + job.cursor()).toList().toString();
    }

    private static void over(Camp camp, UUID... players) {
        var library = SchematicLibrary.get(camp.level.getServer());
        for (UUID player : players) {
            List.copyOf(library.jobsFor(player)).forEach(library::removeJob);
        }
        camp.over();
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void eachChunkWithThePickIsOneJobTheNearestFirst(GameTestHelper helper) {
        Camp camp = camp(helper, 1, 1);
        ChunkPos corner = new ChunkPos(Chunks.x(camp.middle) + 1, Chunks.z(camp.middle) + 1);
        camp.put(corner, 40, Blocks.IRON_ORE);
        camp.put(corner, 41, Blocks.DEEPSLATE_IRON_ORE);
        camp.put(corner, 60, Blocks.GOLD_ORE);
        camp.put(camp.middle, 40, Blocks.IRON_ORE);
        camp.put(new ChunkPos(Chunks.x(camp.middle) - 1, Chunks.z(camp.middle)), 40, Blocks.GOLD_ORE);
        survey(camp, camp.id);
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.mapped() == 9, "Not on the map"))
                .thenExecute(() -> {
                    camp.check(!mine(camp.player, camp.at), "It mines without a pick");
                    OreSight.pick(camp.player, IRON);
                    var view = OreBoard.view(camp.player, Optional.empty(), DigMode.KEEP);
                    camp.check(view.port().equals(Optional.of(camp.at)) && view.tiles().size() == 9 && view.radius() == 1, "Another map: " + view);
                    camp.check(view.plan().blocks() == 3 && view.plan().veins() == 2 && view.plan().energy() > 0 && view.plan().ticks() > 0, "The plan is " + view.plan());
                    camp.power(0);
                    var flat = OreBoard.view(camp.player, Optional.of(camp.at), DigMode.KEEP).plan();
                    camp.check(flat.blocks() == 3 && flat.energy() == OrePayloads.Plan.NO_POWER, "Without power the plan is " + flat);
                    camp.power(1_000_000);
                    camp.check(mine(camp.player, camp.at), "It did not start");
                    camp.check(!mine(camp.player, camp.at), "It started twice at once");
                })
                .thenWaitUntil(() -> camp.check(!OreDig.busy(camp.at), "Still at it"))
                .thenExecute(() -> {
                    List<BuildJob> jobs = jobs(camp, camp.id);
                    camp.check(jobs.size() == 2, "Jobs: " + jobs.size());
                    camp.check(blocks(camp, jobs.get(0)).size() == 1 && Chunks.at(jobs.get(0).min()).equals(camp.middle), "The nearest is not first");
                    camp.check(blocks(camp, jobs.get(1)).equals(List.of("Deepslate Iron Ore", "Iron Ore")), "It digs " + blocks(camp, jobs.get(1)));
                    camp.check(mine(camp.player, camp.at), "It cannot look once more");
                })
                .thenWaitUntil(() -> camp.check(!OreDig.busy(camp.at), "Still at it"))
                .thenExecute(() -> {
                    camp.check(jobs(camp, camp.id).size() == 2, "Ore that is on a job was given to another: " + jobs(camp, camp.id).stream().map(job -> blocks(camp, job) + " at " + job.min()).toList() + why(camp, camp.id));
                    // Stop all is a button in the menu, so the controller may be in the bag.
                    camp.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    MineLaunch.stopOres(camp.player);
                    camp.check(jobs(camp, camp.id).stream().noneMatch(BuildJob::finished), "Stopped without a controller");
                    camp.player.getInventory().setItem(20, new ItemStack(ModItems.CONTROLLER.get()));
                    MineLaunch.stopOres(camp.player);
                    camp.check(jobs(camp, camp.id).stream().allMatch(BuildJob::finished), "Not stopped from the menu");
                    camp.player.getInventory().setItem(20, ItemStack.EMPTY);
                    camp.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
                    over(camp, camp.id);
                })
                .thenSucceed();
    }

    /** The job takes what is there now, and the map is put right. */
    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void whatChangedSinceTheSurveyCounts(GameTestHelper helper) {
        Camp camp = camp(helper, 2, 1);
        ChunkPos other = new ChunkPos(Chunks.x(camp.middle) + 1, Chunks.z(camp.middle));
        camp.put(camp.middle, 40, Blocks.IRON_ORE);
        camp.put(other, 40, Blocks.IRON_ORE);
        survey(camp, camp.id);
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.mapped() == 9, "Not on the map"))
                .thenExecute(() -> {
                    // Nobody is told of these.
                    camp.level.setBlock(camp.middle.getBlockAt(3, 40, 3), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    camp.put(other, 50, Blocks.IRON_ORE);
                    OreSight.pick(camp.player, IRON);
                    camp.check(camp.count(camp.middle, IRON) == 1 && mine(camp.player, camp.at), "It did not start");
                })
                .thenWaitUntil(() -> camp.check(!OreDig.busy(camp.at), "Still at it"))
                .thenExecute(() -> {
                    List<BuildJob> jobs = jobs(camp, camp.id);
                    camp.check(jobs.size() == 1 && blocks(camp, jobs.getFirst()).size() == 2, "Jobs: " + jobs.size());
                    camp.check(camp.count(camp.middle, IRON) == 0 && camp.count(other, IRON) == 2, "The map is as it was");
                    over(camp, camp.id);
                })
                .thenSucceed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void whatHasNoNameIsNeitherShownNorMined(GameTestHelper helper) {
        Camp camp = camp(helper, 3, 1);
        camp.put(camp.middle, 40, Blocks.DIAMOND_ORE);
        survey(camp, camp.id);
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.mapped() == 9, "Not on the map"))
                .thenExecute(() -> {
                    camp.check(!OreSight.pick(camp.player, DIAMOND) && !mine(camp.player, camp.at), "A client can ask for diamonds");
                    var view = OreBoard.view(camp.player, Optional.of(camp.at), DigMode.KEEP);
                    camp.check(!view.toString().contains("diamond") && view.tiles().getFirst().ores().counts().get("") == 1, "It tells " + view);
                    camp.player.getInventory().setItem(5, new ItemStack(Items.ANCIENT_DEBRIS));
                    camp.player.getInventory().setItem(6, new ItemStack(Items.STONE));
                    camp.check(!OreBoard.add(camp.player, new OrePayloads.MapAdd(5)), "Added without the Deep Lens");
                    ready(camp.player, 4);
                    camp.check(OreBoard.add(camp.player, new OrePayloads.MapAdd(5)) && OreSight.picked(camp.player).equals(List.of("c:ores/netherite_scrap")), "Picks " + OreSight.picked(camp.player));
                    camp.check(OreBoard.add(camp.player, new OrePayloads.MapAdd(5)) && OreSight.picked(camp.player).size() == 1, "The second time takes it out");
                    camp.check(!OreBoard.add(camp.player, new OrePayloads.MapAdd(6)) && !OreBoard.add(camp.player, new OrePayloads.MapAdd(-1)) && !OreBoard.add(camp.player, new OrePayloads.MapAdd(9999)), "Stone is an ore");
                    camp.check(camp.player.getInventory().getItem(5).getCount() == 1, "It took the block");
                    over(camp, camp.id);
                })
                .thenSucceed();
    }

    /** A port of somebody else shows nothing and sends nobody. */
    @GameTest(template = "test_empty")
    public static void aPortIsOnlyForItsOwner(GameTestHelper helper) {
        Camp camp = camp(helper, 4, 1);
        ServerPlayer stranger = FakePlayerFactory.get(camp.level, new GameProfile(UUID.randomUUID(), "Stranger"));
        stranger.setGameMode(GameType.SURVIVAL);
        ready(stranger, 1);
        OreSight.pick(stranger, GOLD);
        camp.check(OreBoard.view(stranger, Optional.of(camp.at), DigMode.KEEP).port().isEmpty(), "A stranger sees the port");
        camp.check(!mine(stranger, camp.at), "A stranger sends its wrights");
        OreBoard.survey(stranger, new OrePayloads.MapSurvey(Optional.of(camp.at), true));
        camp.check(camp.job() == null, "A stranger starts a survey");
        OreBoard.survey(camp.player, new OrePayloads.MapSurvey(Optional.of(camp.at), true));
        camp.check(camp.job() != null, "The owner cannot start one");
        OreBoard.survey(stranger, new OrePayloads.MapSurvey(Optional.of(camp.at), false));
        camp.check(camp.job() != null, "A stranger stops it");
        OreBoard.survey(camp.player, new OrePayloads.MapSurvey(Optional.of(camp.at), false));
        camp.check(camp.job() == null, "The owner cannot stop it");
        // Look for ore under Dig names no port: the nearest of the player's own.
        OreBoard.survey(stranger, new OrePayloads.MapSurvey(Optional.empty(), true));
        camp.check(camp.job() == null, "A stranger without a port starts a survey");
        OreBoard.survey(camp.player, new OrePayloads.MapSurvey(Optional.empty(), true));
        camp.check(camp.job() != null, "Nothing starts at the nearest port");
        OreBoard.survey(camp.player, new OrePayloads.MapSurvey(Optional.empty(), false));
        camp.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        OreSight.pick(camp.player, GOLD);
        camp.check(!mine(camp.player, camp.at), "It starts without a controller");
        // A choice in the menu: any place on the hotbar or the other hand will do, but not the bag.
        var inventory = camp.player.getInventory();
        for (int slot : new int[] {20, (Players.slot(inventory) + 5) % 9, net.minecraft.world.entity.player.Inventory.SLOT_OFFHAND}) {
            inventory.setItem(slot, new ItemStack(ModItems.CONTROLLER.get()));
            OreBoard.survey(camp.player, new OrePayloads.MapSurvey(Optional.of(camp.at), true));
            camp.check((camp.job() != null) == (slot != 20), "With the controller in place " + slot + " the survey is " + camp.job());
            OreBoard.survey(camp.player, new OrePayloads.MapSurvey(Optional.of(camp.at), false));
            inventory.setItem(slot, ItemStack.EMPTY);
        }
        over(camp, camp.id);
        helper.succeed();
    }

    /** A chunk that is not loaded is left out, and the others are mined. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aChunkThatWentAwayIsLeftOut(GameTestHelper helper) {
        Camp camp = camp(helper, 5, 1);
        ChunkPos gone = new ChunkPos(Chunks.x(camp.middle) + 1, Chunks.z(camp.middle) + 1);
        camp.put(camp.middle, 40, Blocks.IRON_ORE);
        camp.put(gone, 40, Blocks.IRON_ORE);
        survey(camp, camp.id);
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.mapped() == 9, "Not on the map"))
                .thenExecute(() -> camp.hold(gone, false))
                .thenWaitUntil(() -> camp.check(!camp.level.isPositionEntityTicking(gone.getMiddleBlockPosition(0)), "Still loaded"))
                .thenExecute(() -> {
                    OreSight.pick(camp.player, IRON);
                    camp.check(mine(camp.player, camp.at), "It did not start");
                })
                .thenWaitUntil(() -> camp.check(!OreDig.busy(camp.at), "Still at it"))
                .thenExecute(() -> {
                    camp.check(jobs(camp, camp.id).size() == 1, "Jobs: " + jobs(camp, camp.id).size());
                    camp.check(camp.count(gone, IRON) == 1, "The chunk is off the map");
                    over(camp, camp.id);
                })
                .thenSucceed();
    }

    /** Two players want the same vein. One gets each block, and both jobs come to an end. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void twoPlayersWantTheSameVein(GameTestHelper helper) {
        Camp camp = camp(helper, 6, 1);
        ServerPlayer rival = FakePlayerFactory.get(camp.level, new GameProfile(UUID.randomUUID(), "Rival"));
        rival.setGameMode(GameType.SURVIVAL);
        Entities.put(rival, camp.player.position());
        ready(rival, 1);
        BlockPos second = camp.at.pos().east(3);
        camp.level.setBlockAndUpdate(second, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        var port = (WrightportBlockEntity) camp.level.getBlockEntity(second);
        port.assignOwner(rival.getUUID(), "Rival");
        port.setSwarm(Swarm.EMPTY.addUnit(new Loadout(5, 5, 5, 5), ""));
        port.energyStorage().loadAmount(1_000_000);
        GlobalPos other = GlobalPos.of(camp.level.dimension(), second);
        for (int i = 0; i < 6; i++) {
            camp.put(camp.middle, 90 + i, Blocks.IRON_ORE);
        }
        survey(camp, camp.id);
        survey(camp, rival.getUUID());
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.mapped() == 9 && OreLedger.get(camp.level.getServer()).map(rival.getUUID()).size() == 9, "Not on the maps"))
                .thenExecute(() -> {
                    OreSight.pick(camp.player, IRON);
                    OreSight.pick(rival, IRON);
                    camp.check(mine(camp.player, camp.at, DigMode.VOID) && mine(rival, other, DigMode.VOID), "They did not start");
                })
                .thenWaitUntil(() -> camp.check(!OreDig.busy(camp.at) && !OreDig.busy(other), "Still at it"))
                .thenExecute(() -> {
                    camp.check(jobs(camp, camp.id).size() == 1 && jobs(camp, rival.getUUID()).size() == 1, "They have no jobs");
                    var library = SchematicLibrary.get(camp.level.getServer());
                    BuildJob mine = jobs(camp, camp.id).getFirst();
                    BuildJob theirs = jobs(camp, rival.getUUID()).getFirst();
                    // The first one digs it all. Whoever comes after finds nothing left to do, and is done.
                    for (int i = 0; i < 6; i++) {
                        camp.level.setBlockAndUpdate(camp.middle.getBlockAt(3, 90 + i, 3), Blocks.AIR.defaultBlockState());
                    }
                    CrewRoster.topUpQueued(camp.player, library, mine);
                    CrewRoster.topUpQueued(rival, library, theirs);
                    camp.check((mine.finished() || library.job(mine.id()).isEmpty()) && (theirs.finished() || library.job(theirs.id()).isEmpty()), "A job goes on for ever" + why(camp, camp.id) + why(camp, rival.getUUID()));
                })
                .thenWaitUntil(() -> camp.check(camp.count(camp.middle, IRON) == 0, "Left on the map: " + camp.count(camp.middle, IRON)))
                .thenExecute(() -> {
                    camp.level.removeBlock(second, false);
                    over(camp, camp.id, rival.getUUID());
                })
                .thenSucceed();
    }
}
