package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.blueprint.MineLaunch;
import com.wrights.crew.CrewBook;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.CrewChoice.Mode;
import com.wrights.crew.JobType;
import com.wrights.crew.WorkHint;
import com.wrights.dig.DigMode;
import com.wrights.drone.Loadout;
import com.wrights.item.ModItems;
import com.wrights.job.WrightsGameTestsCrew.Site;
import com.wrights.job.WrightsGameTestsSurvey.Camp;
import com.wrights.ore.SurveyFleet;
import com.wrights.platform.Ids;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;

/** Which work a wright is set to take, and who a job may take from what they do. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsWork {
    private static final String OTHER = "set to other work";

    private WrightsGameTestsWork() {
    }

    private static void set(Site site, int wright, JobType... kinds) {
        CrewRoster.setWork(site.player, site.wright(wright), Set.of(kinds));
    }

    private static BuildJob queued(Site site, int row) {
        return site.dig(row, MineLaunch.TITLE_QUARRY, 0, DigMode.VOID, true);
    }

    private static CrewChoice only(UUID wright) {
        return new CrewChoice(Mode.ONLY, Set.of(wright), Set.of(), false);
    }

    @GameTest(template = "test_empty")
    public static void aWrightIsNeverSentOnOtherWork(GameTestHelper helper) {
        Site site = new Site(helper);
        set(site, 0, JobType.TUNNEL);
        BuildJob job = site.quarry(0, 4);
        site.check(job != null && !job.crewUnits().isEmpty() && !job.crewUnits().contains(site.wright(0)), "It went on a quarry");
        CrewRoster.setJobQuota(site.player, job.id(), 4);
        CrewRoster.topUpQueued(site.player, site.library, job);
        site.check(job.crewUnits().size() == 3 && !job.crewUnits().contains(site.wright(0)), "It was sent after: " + job.crewUnits().size());
        site.check(CrewRoster.handOver(site.player, site.library, job, List.of(site.wright(0)), List.of(site.port.getBlockPos()), null, 4).isEmpty(), "It flies on to a quarry");
        BuildJob stairs = site.dig(1, MineLaunch.TITLE_STAIRS, 1);
        site.check(stairs != null && stairs.crewUnits().equals(List.of(site.wright(0))), "It does not do its own work");
        helper.succeed();
    }

    /** Also when the player lets only that one do it: then nobody goes, and not everyone. */
    @GameTest(template = "test_empty")
    public static void aJobSaysThatTheFreeOnesAreSetToOtherWork(GameTestHelper helper) {
        Site site = new Site(helper);
        for (int i = 0; i < 4; i++) {
            set(site, i, JobType.HARVEST, JobType.HAUL);
        }
        BuildJob job = queued(site, 0);
        site.check(job != null && job.queued() && job.crewUnits().isEmpty(), "It is not in the queue");
        CrewRoster.topUpQueued(site.player, site.library, job);
        site.check(job.crewUnits().isEmpty(), "Someone went");
        site.says(job, OTHER);
        set(site, 2);
        site.check(site.waiting(job).isEmpty(), "It says \"" + site.waiting(job) + "\" though one can go");
        CrewRoster.topUpQueued(site.player, site.library, job);
        site.check(job.crewUnits().equals(List.of(site.wright(2))), "The one that takes any work did not go");
        // The one that may is busy now, and the others are free but set to other work.
        BuildJob next = queued(site, 1);
        site.check(next != null && next.crewUnits().isEmpty(), "Someone went on the next");
        site.says(next, OTHER);
        set(site, 0);
        site.choose(JobType.QUARRY, Mode.ONLY, site.wright(1));
        CrewRoster.topUpQueued(site.player, site.library, next);
        site.check(next.crewUnits().isEmpty(), "Only the first may, but another went");
        site.says(next, OTHER);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void pickedByHandItGoesAnyway(GameTestHelper helper) {
        Site site = new Site(helper);
        set(site, 0, JobType.HARVEST);
        BuildJob job = site.quarry(0, 1);
        site.check(job.crewUnits().equals(List.of(site.wright(1))), "Not the first that takes any work");
        CrewRoster.setJobDrones(site.player, job.id(), site.wright(0), true);
        site.check(job.crewUnits().contains(site.wright(0)), "The player could not add it");
        var registries = site.level.registryAccess();
        BuildJob again = BuildJob.load(job.save(registries), registries.lookupOrThrow(net.minecraft.core.registries.Registries.BLOCK), registries);
        site.check(again.picked().equals(Set.of(site.wright(0))), "That is not saved with the job");
        CrewRoster.setJobDrones(site.player, job.id(), site.wright(0), false);
        site.check(!CrewRoster.choiceFor(site.player, site.library, job).allows(site.wright(0)), "It may come back after the player took it off");
        site.book.answer(site.player, JobType.QUARRY, only(site.wright(0)));
        BuildJob two = site.quarry(1, 1);
        site.check(two != null && two.crewUnits().equals(List.of(site.wright(0))), "Picked for the job it did not go");
        CrewRoster.moveDrone(site.player, site.wright(0), job.id());
        site.check(job.crewUnits().contains(site.wright(0)), "It could not be moved to another job");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void setWhileItWorksItEndsThatJobFirst(GameTestHelper helper) {
        Site site = new Site(helper);
        site.choose(JobType.QUARRY, Mode.FIRST, site.wright(0));
        BuildJob job = site.quarry(0, 1);
        set(site, 0, JobType.HARVEST);
        CrewRoster.bindCrewIds(site.player, site.library);
        site.check(job.crewUnits().equals(List.of(site.wright(0))), "It left its job");
        // Such as when its player went away for a while.
        DroneFleet.sendHome(site.level.getServer(), site.player, job);
        job.clearAssigned();
        CrewRoster.waitForWrights(job);
        site.check(CrewRoster.choiceFor(site.player, site.library, job).allows(site.wright(0)), "It may not come back to its job");
        JobManager.stop(site.player, job);
        BuildJob next = site.quarry(1, 1);
        site.check(next.crewUnits().equals(List.of(site.wright(1))), "It went on the next: " + next.crewUnits());
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theWorkIsSavedAndIsForTheOwnerToSet(GameTestHelper helper) {
        Site site = new Site(helper);
        var registries = site.level.registryAccess();
        UUID boss = site.player.getUUID();
        CompoundTag old = new CrewBook().save(new CompoundTag(), registries);
        site.check(CrewBook.load(old, registries).takes(boss, site.wright(0), JobType.QUARRY), "In an old world it does not take any work");
        CrewBook book = new CrewBook();
        book.work(boss, site.wright(0), Set.of(JobType.QUARRY, JobType.ORES));
        CompoundTag tag = book.save(new CompoundTag(), registries);
        CrewBook again = CrewBook.load(tag, registries);
        site.check(again.works(boss, site.wright(0)).equals(Set.of(JobType.QUARRY, JobType.ORES)) && !again.takes(boss, site.wright(0), JobType.BUILD) && again.takes(boss, site.wright(1), JobType.BUILD), "Not the same");
        site.check(again.save(new CompoundTag(), registries).equals(tag), "It changed in saving");
        again.work(boss, site.wright(0), Set.of(JobType.values()));
        site.check(again.works(boss, site.wright(0)).isEmpty(), "All kinds is not any work");
        var stranger = FakePlayerFactory.get(site.level, new GameProfile(UUID.randomUUID(), "Stranger"));
        CrewRoster.setWork(stranger, site.wright(0), Set.of(JobType.HARVEST));
        site.check(site.book.works(stranger.getUUID(), site.wright(0)).isEmpty() && site.book.works(boss, site.wright(0)).isEmpty(), "A stranger set it");
        helper.succeed();
    }

    /** One of the port's wrights looks for ore and the other has nothing to do. A job gets the idle one, and the other when it has done its chunk. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aJobGetsTheIdleWrightAndWaitsForTheOneOnASurvey(GameTestHelper helper) {
        var player = WrightsGameTestsCarryPlayer.join(helper, new GameProfile(UUID.randomUUID(), "Foreman"));
        player.setInvulnerable(true);
        Camp camp = new Camp(helper, 20, 1, player);
        var server = camp.level.getServer();
        camp.port.setSwarm(camp.port.swarm().addUnit(new Loadout(5, 5, 5, 5), ""));
        UUID surveyor = camp.port.swarm().units().get(0).id();
        UUID idle = camp.port.swarm().units().get(1).id();
        BlockPos home = camp.at.pos();
        camp.level.setBlockAndUpdate(home.east(3), Blocks.CHEST.defaultBlockState());
        camp.port.setSupplyChest(home.east(3));
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        camp.start();
        BuildJob[] jobs = new BuildJob[2];
        helper.onEachTick(() -> {
            for (BuildJob job : jobs) {
                camp.check(job == null || job.finished() || !job.crewUnits().contains(surveyor) || !SurveyFleet.out(server, surveyor), "It was taken from its survey");
            }
        });
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(SurveyFleet.out(server, surveyor), "Nobody looks for ore"))
                .thenExecute(() -> {
                    jobs[0] = quarry(camp, 2);
                    camp.check(jobs[0] != null && jobs[0].crewUnits().equals(List.of(idle)), "The idle one did not go alone");
                    CrewBook.get(server).answer(camp.player, JobType.QUARRY, only(surveyor));
                    jobs[1] = quarry(camp, 4);
                    camp.check(jobs[1] != null && jobs[1].queued() && jobs[1].crewUnits().isEmpty() && SurveyFleet.out(server, surveyor), "The second does not wait");
                })
                .thenWaitUntil(() -> camp.check(jobs[1].crewUnits().equals(List.of(surveyor)), "The second is still without its wright"))
                .thenExecute(() -> camp.check(camp.mapped() >= 1 && camp.job() != null && !camp.job().left().isEmpty(), "The job had to wait for all of the survey, or a chunk was lost: " + camp.mapped()))
                .thenWaitUntil(() -> camp.check(jobs[0].finished() && jobs[1].finished() && camp.job() == null && camp.mapped() == 9, "Not all is done"))
                .thenExecute(() -> {
                    camp.level.removeBlock(home.east(3), false);
                    camp.over();
                    camp.level.getServer().getPlayerList().remove(player);
                })
                .thenSucceed();
    }

    private static BuildJob quarry(Camp camp, int z) {
        BlockPos from = camp.middle.getBlockAt(1, 100, z);
        List<Schematic.Entry> entries = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            camp.level.setBlockAndUpdate(from.east(i), Blocks.STONE.defaultBlockState());
            entries.add(new Schematic.Entry((short) i, (short) 0, (short) 0, Blocks.STONE.defaultBlockState(), false));
        }
        var row = new Schematic(UUID.randomUUID(), MineLaunch.TITLE_QUARRY, 12, 1, 1, entries, from, from.east(11), Ids.of(camp.level.dimension()).toString(), 0, 0, 0, true);
        JobManager.startMine(camp.player, row, from, true, DigMode.VOID, MineLaunch.TITLE_QUARRY, 0, true);
        return SchematicLibrary.get(camp.level.getServer()).jobsFor(camp.id).stream().filter(job -> row.id().equals(job.schematicId())).findFirst().orElse(null);
    }

    /** A survey, too, sends only those that take that work, and says so. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aSurveySaysThatItsWrightsAreSetToOtherWork(GameTestHelper helper) {
        Camp camp = new Camp(helper, 21, 1);
        var server = camp.level.getServer();
        UUID wright = camp.port.swarm().units().getFirst().id();
        CrewRoster.setWork(camp.player, wright, Set.of(JobType.QUARRY));
        camp.start();
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(camp.state() == SurveyFleet.State.OTHER_WORK, "It says " + camp.state()))
                .thenIdle(20)
                .thenExecute(() -> {
                    camp.check(!SurveyFleet.out(server, wright), "It went");
                    CrewRoster.setWork(camp.player, wright, Set.of(JobType.QUARRY, JobType.SURVEY));
                })
                .thenWaitUntil(() -> camp.check(SurveyFleet.out(server, wright), "It does not go"))
                .thenExecute(camp::over)
                .thenSucceed();
    }

    private static java.util.Optional<WorkHint> hint(Site site) {
        return PortHints.of(site.player, site.level, site.port.getBlockPos());
    }

    /** The screen of a port says which work a job near it waits for, but only when the choice of the player is what keeps the wrights there. */
    @GameTest(template = "test_empty")
    public static void aPortTellsOfAJobNobodyInItIsSetToTake(GameTestHelper helper) {
        Site site = new Site(helper);
        for (int i = 0; i < 4; i++) {
            set(site, i, JobType.HARVEST);
        }
        site.check(hint(site).isEmpty(), "There is no job yet");
        BuildJob job = queued(site, 0);
        site.check(job != null && job.queued() && job.crewUnits().isEmpty(), "It is not in the queue");
        site.check(hint(site).equals(java.util.Optional.of(new WorkHint(JobType.QUARRY, site.wright(0), false))), "It says " + hint(site));
        site.check(site.book.works(site.player.getUUID(), site.wright(0)).equals(Set.of(JobType.HARVEST)) && job.crewUnits().isEmpty(), "The hint changed something");
        var stranger = FakePlayerFactory.get(site.level, new GameProfile(UUID.randomUUID(), "Stranger"));
        site.check(PortHints.of(stranger, site.level, site.port.getBlockPos()).isEmpty(), "A stranger is told");
        job.setPaused(true);
        site.check(hint(site).isEmpty(), "The player paused it");
        job.setPaused(false);
        set(site, 2);
        site.check(hint(site).isEmpty(), "One here takes it, and it still says " + hint(site));
        site.choose(JobType.QUARRY, Mode.ONLY, UUID.randomUUID());
        site.check(hint(site).equals(java.util.Optional.of(new WorkHint(JobType.QUARRY, site.wright(2), true))), "With Who does what it says " + hint(site));
        helper.succeed();
    }

    /** Then other work would not help: the port is without power, has no way out, or every wright in it is busy. */
    @GameTest(template = "test_empty")
    public static void aPortSaysNothingOfAJobThatWaitsForSomethingElse(GameTestHelper helper) {
        Site site = new Site(helper);
        site.port.setSwarm(site.port.swarm().removeUnit(3).removeUnit(2).removeUnit(1));
        set(site, 0, JobType.TUNNEL);
        BuildJob job = queued(site, 1);
        site.check(job != null && job.crewUnits().isEmpty(), "Someone went");
        site.check(hint(site).isPresent(), "It says nothing though its wright could go");
        BlockPos over = site.port.getBlockPos().above(2);
        site.level.setBlockAndUpdate(over, Blocks.STONE.defaultBlockState());
        site.check(hint(site).isEmpty(), "It has no way out, and it says " + hint(site));
        site.level.removeBlock(over, false);
        int stored = site.port.energyStored();
        site.port.consumeEnergy(stored);
        site.check(hint(site).isEmpty(), "It is without power, and it says " + hint(site));
        site.port.refundEnergy(stored);
        site.check(hint(site).isPresent(), "It has power again and says nothing");
        BuildJob stairs = site.dig(0, MineLaunch.TITLE_STAIRS, 1);
        site.check(stairs != null && stairs.crewUnits().size() == 1, "Its own work has not begun");
        site.check(hint(site).isEmpty(), "Its wright is busy, and it says " + hint(site));
        helper.succeed();
    }
}
