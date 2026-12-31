package com.wrights.job;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.job.WrightsGameTestsSpectator.Guest;
import com.wrights.platform.Players;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;

/** What a job has dug and found no room for is its owner's, however the job ends. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsJobHolds {
    private WrightsGameTestsJobHolds() {
    }

    private static SchematicLibrary library(GameTestHelper helper) {
        return SchematicLibrary.get(helper.getLevel().getServer());
    }

    /** A job that holds seven raw iron. Its blueprint is gone. */
    private static BuildJob holding(GameTestHelper helper, UUID owner) {
        BuildJob job = BuildJob.paste(owner, UUID.randomUUID(), helper.getLevel().dimension(), helper.absolutePos(new BlockPos(2, 1, 2)), UUID.randomUUID(), 1);
        job.harvestHeld().add(new ItemStack(Items.RAW_IRON, 7));
        library(helper).addJob(job);
        return job;
    }

    private static BuildJob again(GameTestHelper helper, CompoundTag saved) {
        var registries = helper.getLevel().registryAccess();
        return BuildJob.load(saved, Schematic.lookup(registries), registries);
    }

    private static int bag(Guest guest) {
        return guest.player().getInventory().countItem(Items.RAW_IRON);
    }

    private static List<ItemEntity> ground(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(new BlockPos(2, 1, 2))).inflate(4), item -> item.getItem().is(Items.RAW_IRON));
    }

    /** The owner is away while {@code ends} takes the job off the list. It is theirs when they come back. */
    private static void away(GameTestHelper helper, java.util.function.Consumer<BuildJob> ends) {
        Guest guest = Guest.join(helper, GameType.SURVIVAL);
        var profile = guest.player().getGameProfile();
        guest.leave();
        BuildJob job = holding(helper, Players.id(profile));
        ends.accept(job);
        helper.assertTrue(library(helper).job(job.id()).isEmpty(), "The job is still on the list");
        Guest[] back = {null};
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> back[0] = Guest.join(helper, profile))
                .thenIdle(5)
                .thenExecute(() -> {
                    int has = bag(back[0]);
                    back[0].leave();
                    helper.assertTrue(has == 7, "Of 7 raw iron the owner got " + has);
                })
                .thenSucceed();
    }

    @GameTest(template = "test_empty")
    public static void anyJobKeepsWhatItHoldsOverARestart(GameTestHelper helper) {
        BuildJob job = holding(helper, UUID.randomUUID());
        library(helper).removeJob(job);
        job.harvestHeld().clear();
        job.harvestHeld().add(new ItemStack(Items.RAW_IRON, 7));
        var saved = job.save(helper.getLevel().registryAccess());
        var held = again(helper, saved).harvestHeld();
        helper.assertTrue(held.size() == 1 && held.getFirst().is(Items.RAW_IRON) && held.getFirst().getCount() == 7, "After a restart it holds " + held);
        saved.remove("harvestHeld");
        helper.assertTrue(again(helper, saved).harvestHeld().isEmpty(), "An old job holds something");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aJobRemovedWhileItsOwnerIsAwayGivesItLater(GameTestHelper helper) {
        away(helper, job -> library(helper).removeJob(job));
    }

    @GameTest(template = "test_empty")
    public static void aJobWithoutItsBlueprintGivesItLater(GameTestHelper helper) {
        away(helper, job -> JobManager.tickPaste(helper.getLevel().getServer(), library(helper), job));
    }

    /** The list itself is saved and opened again before the owner is back. */
    @GameTest(template = "test_empty")
    public static void whatIsKeptForThePlayerIsSaved(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        SchematicLibrary list = new SchematicLibrary();
        BuildJob job = holding(helper, UUID.randomUUID());
        library(helper).removeJob(job);
        job.harvestHeld().clear();
        job.harvestHeld().add(new ItemStack(Items.RAW_IRON, 7));
        list.addJob(job);
        list.removeJob(job);
        String saved = SchematicLibrary.load(list.save(new CompoundTag(), registries), registries).save(new CompoundTag(), registries).toString();
        helper.assertTrue(saved.contains("minecraft:raw_iron") && saved.contains("count:7"), "Not in " + saved);
        helper.succeed();
    }

    /** The bag of a player on the death screen is thrown away when they come back to life. */
    @GameTest(template = "test_empty")
    public static void aJobStoppedWhileItsOwnerIsDeadGivesItLater(GameTestHelper helper) {
        Guest guest = Guest.join(helper, GameType.SURVIVAL);
        BuildJob job = holding(helper, guest.player().getUUID());
        guest.player().setHealth(0);
        JobManager.stop(guest.player(), job);
        int dead = bag(guest);
        guest.player().setHealth(20);
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    int has = bag(guest);
                    guest.leave();
                    helper.assertTrue(dead == 0 && has == 7 && ground(helper).isEmpty(), "Dead with " + dead + ", then " + has + ", on the ground " + ground(helper));
                })
                .thenSucceed();
    }

    @GameTest(template = "test_empty")
    public static void whatIsDugWhileTheOwnerIsDeadStaysWithTheJob(GameTestHelper helper) {
        Guest guest = Guest.join(helper, GameType.SURVIVAL);
        BuildJob job = holding(helper, guest.player().getUUID());
        guest.player().setHealth(0);
        HarvestJobs.store(helper.getLevel(), guest.player(), job, null, List.of(new ItemStack(Items.RAW_IRON, 2)));
        int held = job.harvestHeld().stream().mapToInt(ItemStack::getCount).sum();
        int has = bag(guest);
        library(helper).removeJob(job);
        guest.leave();
        helper.assertTrue(held == 9 && has == 0, "The job holds " + held + " and the dead player " + has);
        helper.succeed();
    }

    /** What Exchange and taking back give goes the same way. */
    @GameTest(template = "test_empty")
    public static void whatIsHandedToADeadPlayerWaitsForThem(GameTestHelper helper) {
        Guest guest = Guest.join(helper, GameType.SURVIVAL);
        BuildJob job = holding(helper, guest.player().getUUID());
        job.harvestHeld().clear();
        guest.player().setHealth(0);
        JobSupply.giveReturns(helper.getLevel(), guest.player(), job, null, List.of(new ItemStack(Items.RAW_IRON, 3)));
        int dead = bag(guest);
        guest.player().setHealth(20);
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    int has = bag(guest);
                    library(helper).removeJob(job);
                    guest.leave();
                    helper.assertTrue(dead == 0 && has == 3, "Dead with " + dead + ", then " + has);
                })
                .thenSucceed();
    }

    /** The last block of a job gave something there is no room for: the job is not over before that is stored. */
    @GameTest(template = "test_empty")
    public static void aJobThatHoldsSomethingIsNotDone(GameTestHelper helper) {
        Guest guest = Guest.join(helper, GameType.SURVIVAL);
        BuildJob job = holding(helper, guest.player().getUUID());
        JobManager.finishPaste(helper.getLevel().getServer(), library(helper), guest.player(), job);
        boolean over = job.finished();
        int held = job.harvestHeld().size();
        JobManager.stop(guest.player(), job);
        int has = bag(guest);
        guest.leave();
        helper.assertTrue(!over && held == 1, "Finished " + over + " with " + held + " held");
        helper.assertTrue(has == 7, "Stop gave " + has);
        helper.succeed();
    }

    /** With a full bag it lies at the player's feet, and does not go away by itself. */
    @GameTest(template = "test_empty")
    public static void whatDoesNotFitLiesUntilItIsTaken(GameTestHelper helper) {
        Guest guest = Guest.join(helper, GameType.SURVIVAL);
        Players.items(guest.player().getInventory()).replaceAll(stack -> new ItemStack(Items.SAND, 64));
        JobManager.stop(guest.player(), holding(helper, guest.player().getUUID()));
        var ground = helper.getLevel().getEntitiesOfClass(ItemEntity.class, guest.player().getBoundingBox().inflate(4), item -> item.getItem().is(Items.RAW_IRON));
        int lies = ground.stream().mapToInt(item -> item.getItem().getCount()).sum();
        boolean stays = ground.stream().allMatch(item -> item.getAge() == -32768);
        ground.forEach(ItemEntity::discard);
        guest.leave();
        helper.assertTrue(lies == 7 && stays, lies + " lie there, for good " + stays);
        helper.succeed();
    }
}
