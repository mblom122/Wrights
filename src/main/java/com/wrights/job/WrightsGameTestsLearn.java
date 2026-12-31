package com.wrights.job;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.BasicAssemblerBlockEntity;
import com.wrights.block.ModBlocks;
import com.wrights.drone.PartSlot;
import com.wrights.learn.Lesson;
import com.wrights.learn.Lessons;
import com.wrights.platform.Levels;
import com.wrights.platform.Nbt;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.platform.Entities;

/** The lessons, as the server decides them. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsLearn {
    private WrightsGameTestsLearn() {
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Pupil"));
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        Entities.put(player, at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        return player;
    }

    private static int reward(Lesson lesson) {
        return lesson.experience(WrightsConfig.lessonExperiencePercent());
    }

    private static void take(ServerPlayer player, Lesson lesson) {
        Lessons.start(player, lesson);
        Lessons.did(player, lesson);
    }

    @GameTest(template = "test_empty")
    public static void aLessonPaysEachPlayerOnce(GameTestHelper helper) {
        ServerPlayer one = player(helper);
        ServerPlayer two = player(helper);
        Lessons.did(one, Lesson.WAKE);
        helper.assertTrue(one.totalExperience == 0, "Paid for a lesson that was not started");
        for (int time = 0; time < 2; time++) {
            Lessons.start(one, Lesson.WAKE);
            Lessons.did(one, Lesson.WAKE);
            Lessons.did(one, Lesson.WAKE);
            helper.assertTrue(one.totalExperience == reward(Lesson.WAKE), "The first player has " + one.totalExperience);
        }
        Lessons.start(two, Lesson.WAKE);
        Lessons.did(two, Lesson.WAKE);
        helper.assertTrue(two.totalExperience == reward(Lesson.WAKE), "The second player has " + two.totalExperience);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void allLessonsTogetherDoNotPayForTheNextAge(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        for (ResearchNode node : new ResearchNode[] {ResearchNode.SHAPE, ResearchNode.BLUEPRINTS, ResearchNode.MINING}) {
            ResearchLedger.get(player.level().getServer()).finish(player.getUUID(), node);
        }
        take(player, Lesson.WAKE);
        helper.assertTrue(player.experienceLevel == 1, "The first lesson gave level " + player.experienceLevel);
        for (Lesson lesson : Lesson.values()) {
            take(player, lesson);
            helper.assertTrue(Lessons.get(player.level().getServer()).done(player.getUUID(), lesson), lesson + " did not end");
        }
        helper.assertTrue(player.experienceLevel == WrightsConfig.ageLevels(1) - 1, "All of them gave level " + player.experienceLevel);
        helper.succeed();
    }

    /** The death screen takes away what is given to a dead player. */
    @GameTest(template = "test_empty")
    public static void aDeadPlayerIsPaidWhenTheyAreBack(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Lessons.start(player, Lesson.BRIDGE);
        player.setHealth(0);
        Lessons.did(player, Lesson.BRIDGE);
        helper.assertTrue(player.totalExperience == 0, "Paid while dead");
        player.setHealth(20);
        for (int time = 0; time < 2; time++) {
            Lessons.onRespawn(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerRespawnEvent(player, false));
            helper.assertTrue(player.totalExperience == reward(Lesson.BRIDGE), "Got " + player.totalExperience);
        }
        helper.succeed();
    }

    /** What was learned before lessons gave experience is paid for, and gives nothing again. */
    @GameTest(template = "test_empty")
    public static void whatWasLearnedBeforeGivesNothingAgain(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        CompoundTag old = new CompoundTag();
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        CompoundTag entry = new CompoundTag();
        Nbt.putUUID(entry, "id", player.getUUID());
        entry.putInt("done", 1);
        entry.putInt("owed", 0);
        entry.putInt("active", -1);
        list.add(entry);
        old.put("players", list);
        Lessons loaded = Lessons.load(old, helper.getLevel().registryAccess());
        helper.assertTrue(loaded.done(player.getUUID(), Lesson.WAKE), "The old lesson is gone");
        take(player, Lesson.WAKE);
        int first = player.totalExperience;
        take(player, Lesson.WAKE);
        helper.assertTrue(player.totalExperience == first, "Paid twice");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void onlyOpenLessonsAreSeenAndALaterOneIsNew(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Lessons.see(player);
        int seen = seen(helper, player);
        int dig = 1 << Lesson.DIG.ordinal();
        helper.assertTrue((seen & 1) != 0 && (seen & dig) == 0, "Seen " + seen);
        ResearchLedger.get(player.level().getServer()).finish(player.getUUID(), ResearchNode.MINING);
        helper.assertTrue((seen(helper, player) & dig) == 0, "Seen without a look");
        Lessons.see(player);
        helper.assertTrue((seen(helper, player) & dig) != 0, "Still new after a look");
        helper.succeed();
    }

    /** As it is written to the save. */
    private static int seen(GameTestHelper helper, ServerPlayer player) {
        for (net.minecraft.nbt.Tag tag : Nbt.getList(Lessons.get(player.level().getServer()).save(new CompoundTag(), helper.getLevel().registryAccess()), "players", 10)) {
            if (tag instanceof CompoundTag entry && Nbt.getUUID(entry, "id").equals(player.getUUID())) {
                return Nbt.getInt(entry, "seen");
            }
        }
        return 0;
    }

    /** The wright is in its bay at once, the flight ends by itself, and no screen opens afterwards. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void dockingNeedsNothingFromThePlayer(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos, ModBlocks.WRIGHTPORT.get());
        com.wrights.block.WrightportBlockEntity port = WrightsGameTestsHelp.blockEntity(helper, pos);
        ServerPlayer player = player(helper);
        port.assignOwner(player.getUUID(), "Pupil");
        port.setSwarm(port.swarm().addUnit(com.wrights.drone.Loadout.SCOUT, "One"));
        // Far enough off that the wright flies in.
        Entities.put(player, player.getX() + com.wrights.drone.HangarDock.CLOSE_BLOCKS * 2, player.getY(), player.getZ());
        com.wrights.drone.HangarDock.show(player, com.wrights.drone.CraftDeliveries.Hangar.placed(player.getUUID(), helper.getLevel().dimension(), helper.absolutePos(pos)),
                java.util.List.of(com.wrights.drone.Loadout.SCOUT), true);
        var around = player.getBoundingBox().inflate(60, 200, 60);
        java.util.function.IntSupplier flying = () -> (int) helper.getLevel().getEntitiesOfClass(com.wrights.entity.DroneEntity.class, around).stream()
                .filter(drone -> player.getUUID().equals(drone.ownerId())).count();
        helper.assertTrue(flying.getAsInt() == 1, "In flight: " + flying.getAsInt());
        helper.succeedWhen(() -> {
            helper.assertTrue(flying.getAsInt() == 0, "Still in flight");
            helper.assertTrue(port.swarm().units().size() == 1, "In the port: " + port.swarm().units().size());
            helper.assertTrue(player.containerMenu == player.inventoryMenu, "A screen was opened");
        });
    }

    @GameTest(template = "test_empty")
    public static void aLockedLessonDoesNotStart(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Lessons.start(player, Lesson.DIG);
        Lessons.did(player, Lesson.DIG);
        helper.assertTrue(!Lessons.get(player.level().getServer()).done(player.getUUID(), Lesson.DIG), "A lesson started without its research");
        ResearchLedger.get(player.level().getServer()).finish(player.getUUID(), ResearchNode.MINING);
        Lessons.start(player, Lesson.DIG);
        Lessons.did(player, Lesson.DIG);
        helper.assertTrue(Lessons.get(player.level().getServer()).done(player.getUUID(), Lesson.DIG), "The lesson did not end");
        helper.succeed();
    }

    /** Who started the bench is remembered in a save, also when they are not there when it is done. */
    @GameTest(template = "test_empty")
    public static void theAssemblerEndsItsLesson(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos, ModBlocks.BASIC_ASSEMBLER.get());
        BasicAssemblerBlockEntity bench = WrightsGameTestsHelp.blockEntity(helper, pos);
        for (PartSlot slot : PartSlot.values()) {
            bench.items().setStackInSlot(BasicAssemblerBlockEntity.PARTS + slot.ordinal(), new ItemStack(slot.item(1), 4));
        }
        ServerPlayer player = player(helper);
        Lessons.start(player, Lesson.PARTS);
        helper.assertTrue(bench.start(player), "The assembler did not start");
        CompoundTag saved = bench.saveWithoutMetadata(helper.getLevel().registryAccess());
        Levels.load(bench, saved, helper.getLevel().registryAccess());
        Lessons lessons = Lessons.get(player.level().getServer());
        helper.assertTrue(!lessons.done(player.getUUID(), Lesson.PARTS), "The lesson ended before anything was made");
        for (int i = 0; i < 2_000 && bench.items().getStackInSlot(BasicAssemblerBlockEntity.RESULT).isEmpty(); i++) {
            BasicAssemblerBlockEntity.serverTick(helper.getLevel(), helper.absolutePos(pos), bench.getBlockState(), bench);
        }
        helper.assertTrue(lessons.done(player.getUUID(), Lesson.PARTS), "The lesson has not ended");
        helper.succeed();
    }

    private static BuildJob shape() {
        return BuildJob.shape(UUID.randomUUID(), UUID.randomUUID(), Level.OVERWORLD, BlockPos.ZERO, new BlockPos(2, 2, 2));
    }

    @GameTest(template = "test_empty")
    public static void eachKindOfJobEndsItsOwnLesson(GameTestHelper helper) {
        BuildJob place = shape();
        place.setPlaceTool(true);
        BuildJob dig = shape();
        dig.setMining(true);
        BuildJob blueprint = BuildJob.paste(UUID.randomUUID(), UUID.randomUUID(), Level.OVERWORLD, BlockPos.ZERO, UUID.randomUUID(), 5);
        helper.assertTrue(JobManager.lesson(shape()) == Lesson.SHAPE, "A shape ends " + JobManager.lesson(shape()));
        helper.assertTrue(JobManager.lesson(place) == Lesson.BRIDGE, "Placing ends " + JobManager.lesson(place));
        helper.assertTrue(JobManager.lesson(dig) == Lesson.DIG, "Digging ends " + JobManager.lesson(dig));
        helper.assertTrue(JobManager.lesson(blueprint) == null, "A blueprint ends " + JobManager.lesson(blueprint));
        helper.succeed();
    }
}
