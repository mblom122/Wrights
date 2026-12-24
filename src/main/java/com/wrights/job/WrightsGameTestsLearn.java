package com.wrights.job;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.BasicAssemblerBlockEntity;
import com.wrights.block.ModBlocks;
import com.wrights.drone.PartSlot;
import com.wrights.item.ModItems;
import com.wrights.learn.Lesson;
import com.wrights.learn.Lessons;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

/** The lessons, as the server decides them. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsLearn {
    private WrightsGameTestsLearn() {
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Pupil"));
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        player.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        return player;
    }

    private static int samples(ServerPlayer player) {
        return player.getInventory().countItem(ModItems.sample(1));
    }

    @GameTest(template = "test_empty")
    public static void aLessonPaysEachPlayerOnce(GameTestHelper helper) {
        ServerPlayer one = player(helper);
        ServerPlayer two = player(helper);
        Lessons.did(one, Lesson.WAKE);
        helper.assertTrue(samples(one) == 0, "Paid for a lesson that was not started");
        for (int time = 0; time < 2; time++) {
            Lessons.start(one, Lesson.WAKE);
            Lessons.did(one, Lesson.WAKE);
            Lessons.did(one, Lesson.WAKE);
            helper.assertTrue(samples(one) == WrightsConfig.lessonSamples(), "The first player has " + samples(one));
        }
        Lessons.start(two, Lesson.WAKE);
        Lessons.did(two, Lesson.WAKE);
        helper.assertTrue(samples(two) == WrightsConfig.lessonSamples(), "The second player has " + samples(two));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aFullInventoryDropsTheSamples(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        for (int i = 0; i < player.getInventory().items.size(); i++) {
            player.getInventory().items.set(i, new ItemStack(Items.DIRT, 64));
        }
        Lessons.start(player, Lesson.BRIDGE);
        Lessons.did(player, Lesson.BRIDGE);
        int lying = helper.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(3)).stream()
                .filter(item -> item.getItem().is(ModItems.sample(1))).mapToInt(item -> item.getItem().getCount()).sum();
        helper.assertTrue(lying == WrightsConfig.lessonSamples(), lying + " samples at the feet");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aLockedLessonDoesNotStart(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Lessons.start(player, Lesson.DIG);
        Lessons.did(player, Lesson.DIG);
        helper.assertTrue(!Lessons.get(player.getServer()).done(player.getUUID(), Lesson.DIG), "A lesson started without its research");
        ResearchLedger.get(player.getServer()).finish(player.getUUID(), ResearchNode.MINING);
        Lessons.start(player, Lesson.DIG);
        Lessons.did(player, Lesson.DIG);
        helper.assertTrue(Lessons.get(player.getServer()).done(player.getUUID(), Lesson.DIG), "The lesson did not end");
        helper.succeed();
    }

    /** Who started the bench is remembered in a save, also when they are not there when it is done. */
    @GameTest(template = "test_empty")
    public static void theAssemblerEndsItsLesson(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos, ModBlocks.BASIC_ASSEMBLER.get());
        BasicAssemblerBlockEntity bench = helper.getBlockEntity(pos);
        for (PartSlot slot : PartSlot.values()) {
            bench.items().setStackInSlot(BasicAssemblerBlockEntity.PARTS + slot.ordinal(), new ItemStack(slot.item(1), 4));
        }
        ServerPlayer player = player(helper);
        Lessons.start(player, Lesson.PARTS);
        helper.assertTrue(bench.start(player), "The assembler did not start");
        CompoundTag saved = bench.saveWithoutMetadata(helper.getLevel().registryAccess());
        bench.loadWithComponents(saved, helper.getLevel().registryAccess());
        Lessons lessons = Lessons.get(player.getServer());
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
