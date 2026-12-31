package com.wrights.job;

import java.util.List;
import net.minecraft.world.level.block.Block;
import java.util.function.Consumer;
import java.util.UUID;
import java.util.function.BiConsumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.dig.DigMode;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.drone.Wrightports;
import com.wrights.energy.CarriedEnergy;
import com.wrights.item.ModItems;
import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.Nbt;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.util.EarlierMode;

import static net.minecraft.world.level.GameType.ADVENTURE;
import static net.minecraft.world.level.GameType.CREATIVE;
import static net.minecraft.world.level.GameType.SPECTATOR;
import static net.minecraft.world.level.GameType.SURVIVAL;

/** What a job takes and gives when its owner goes into Spectator on the way: the same as in the game mode they came from. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsSpectatorPays {
    private static final BlockPos AT = new BlockPos(1, 1, 1);
    private static final int BLOCKS = 6;
    private static final int BAG = 20;

    private WrightsGameTestsSpectatorPays() {
    }

    private enum Work { BUILD, DIG }

    /** One job of six blocks, and what its owner had when it began. */
    private static final class Trial {
        final GameTestHelper helper;
        final Work work;
        final SchematicLibrary library;
        WrightsGameTestsSpectator.Guest guest;
        BuildJob job;
        long energy;
        int stones;

        Trial(GameTestHelper helper, Work work, GameType start, int stones) {
            this(helper, work, start, stones, Blocks.STONE);
        }

        /** @param top what the upper three blocks of a dig are */
        Trial(GameTestHelper helper, Work work, GameType start, int stones, Block top) {
            this.helper = helper;
            this.work = work;
            for (int x = 0; x < 3; x++) {
                for (int y = 0; y < 3; y++) {
                    helper.setBlock(AT.offset(x, y, 0), y == 0 || work == Work.DIG ? Blocks.STONE : Blocks.AIR);
                }
            }
            guest = WrightsGameTestsSpectator.Guest.join(helper, start);
            ServerPlayer player = guest.player();
            library = SchematicLibrary.get(player.level().getServer());
            WrightsGameTestsCarry.equip(helper, player, 500_000);
            // The helper sets some blocks of its own.
            for (int x = 0; x < 3; x++) {
                for (int y = 0; y < 3; y++) {
                    helper.setBlock(AT.offset(x, y, 0), y == 0 || work == Work.DIG ? Blocks.STONE : Blocks.AIR);
                }
            }
            for (int x = 0; x < 3 && work == Work.DIG; x++) {
                helper.setBlock(AT.offset(x, 2, 0), top);
            }
            for (ResearchNode node : ResearchNode.values()) {
                ResearchLedger.get(player.level().getServer()).finish(player.getUUID(), node);
            }
            if (stones > 0) {
                player.getInventory().setItem(20, new ItemStack(Items.STONE, stones));
            }
            this.stones = stones();
            energy = energy();
            guest.send(message());
            List<BuildJob> open = library.jobsFor(player.getUUID()).stream().filter(each -> !each.finished()).toList();
            if (open.size() != 1) {
                close();
                helper.fail(open.size() + " jobs started");
            }
            job = open.getFirst();
        }

        private CustomPacketPayload message() {
            BlockPos low = helper.absolutePos(AT.above());
            if (work == Work.DIG) {
                return new BlueprintPayloads.MineArea(low, low.offset(2, 1, 0), BlueprintPayloads.MineArea.QUARRY, DigMode.KEEP, 0, false);
            }
            return new BlueprintPayloads.PlaceCells(List.of(low, low.east(), low.east(2), low.above(), low.east().above(), low.east(2).above()),
                    false, true, 0, 1, "minecraft:stone=1", "", "Place", 0, false, true);
        }

        ServerPlayer player() {
            return guest.player();
        }

        int stones() {
            return player().getInventory().countItem(Items.STONE) + player().getInventory().countItem(Items.COBBLESTONE);
        }

        long energy() {
            return CarriedEnergy.of(player()).stored();
        }

        /** Blocks built or dug by now. */
        int done() {
            int done = 0;
            for (int x = 0; x < 3; x++) {
                for (int y = 1; y < 3; y++) {
                    BlockState there = helper.getBlockState(AT.offset(x, y, 0));
                    done += there.is(Blocks.STONE) == (work == Work.BUILD) ? 1 : 0;
                }
            }
            return done;
        }

        long price() {
            Swarm.Unit unit = Wrightports.swarm(player()).units().getFirst();
            int base = work == Work.BUILD ? WrightsConfig.placementEnergy() : WrightsConfig.digEnergy(DigMode.KEEP, 1);
            return WrightTier.energyCost(base, unit.parts().rotor(), unit.parts().fabricator(), unit.parts().core());
        }

        /** The player leaves the server, which saves them, and comes back as somebody new to it, as after a restart. */
        void rejoin() {
            var profile = player().getGameProfile();
            guest.leave();
            guest = WrightsGameTestsSpectator.Guest.join(helper, profile);
        }

        void close() {
            List.copyOf(library.jobsFor(player().getUUID())).forEach(library::removeJob);
            guest.leave();
        }

        String state() {
            return "finished " + job.finished() + ", " + done() + " blocks, skipped " + job.skipped() + ", waits " + job.waitKind() + ", stones " + stones + " to " + stones()
                    + ", energy " + energy + " to " + energy() + " at " + price() + " each, now " + player().gameMode.getGameModeForPlayer();
        }

        /** @param paid how many of the blocks cost something, or gave something */
        void expect(int blocks, int paid) {
            int change = work == Work.BUILD ? -paid : paid;
            boolean ok = job.finished() && done() == blocks && stones() - stones == change && energy - energy() == paid * price();
            // The tests beside this one run at the same time. No job here has to do with the mod's own items, so those are theirs.
            List<ItemEntity> ground = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(AT)).inflate(4),
                    item -> !BuiltInRegistries.ITEM.getKey(item.getItem().getItem()).getNamespace().equals(WrightsMod.MOD_ID));
            String how = state() + ", on the ground " + ground;
            close();
            helper.assertTrue(ok && ground.isEmpty(), "Expected " + blocks + " blocks and " + paid + " paid: " + how);
        }
    }

    /** Each step is done once, when so many blocks are done. */
    private static void run(GameTestHelper helper, Trial trial, int blocks, int paid, BiConsumer<Trial, Integer> steps) {
        boolean[] over = {false};
        helper.onEachTick(() -> {
            if (over[0]) {
                return;
            }
            if (trial.job.finished() || helper.getTick() == BAG * 50 + 100) {
                over[0] = true;
                trial.expect(blocks, paid);
                helper.succeed();
                return;
            }
            steps.accept(trial, trial.done());
        });
    }

    private static void into(Trial trial, GameType... path) {
        for (GameType mode : path) {
            trial.player().setGameMode(mode);
        }
    }

    /** Into Spectator after the second block, and there it stays. */
    private static void stays(GameTestHelper helper, Work work, GameType start, int stones, int paid, GameType... path) {
        boolean[] gone = {false};
        run(helper, new Trial(helper, work, start, stones), BLOCKS, paid, (trial, done) -> {
            if (!gone[0] && done >= 2) {
                gone[0] = true;
                into(trial, path);
            }
        });
    }

    /** Into Spectator after the second block, and back after the fourth. */
    private static void returns(GameTestHelper helper, Work work, GameType start, int stones, int paid) {
        int[] step = {0};
        run(helper, new Trial(helper, work, start, stones), BLOCKS, paid, (trial, done) -> {
            if (step[0] == 0 && done >= 2) {
                step[0] = 1;
                into(trial, SPECTATOR);
            } else if (step[0] == 1 && done >= 4) {
                step[0] = 2;
                into(trial, start);
            }
        });
    }

    /** Into Spectator after the second block, then off the server and on again. */
    private static void restarts(GameTestHelper helper, Work work, GameType start, int stones, int paid) {
        boolean[] gone = {false};
        run(helper, new Trial(helper, work, start, stones), BLOCKS, paid, (trial, done) -> {
            if (!gone[0] && done >= 2) {
                gone[0] = true;
                into(trial, SPECTATOR);
                trial.rejoin();
                helper.assertTrue(trial.player().isSpectator() && EarlierMode.of(trial.player()) == start,
                        "Came back in " + trial.player().gameMode.getGameModeForPlayer() + " from " + EarlierMode.of(trial.player()));
            }
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void creativeBuildStaysFreeInSpectator(GameTestHelper helper) {
        stays(helper, Work.BUILD, CREATIVE, 32, 0, SPECTATOR);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void creativeBuildNeedsNoBlocksInSpectator(GameTestHelper helper) {
        stays(helper, Work.BUILD, CREATIVE, 0, 0, SPECTATOR);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void creativeDigGivesNothingInSpectator(GameTestHelper helper) {
        stays(helper, Work.DIG, CREATIVE, 0, 0, SPECTATOR);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void creativeBuildStaysFreeThereAndBack(GameTestHelper helper) {
        returns(helper, Work.BUILD, CREATIVE, 32, 0);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void creativeBuildNeedsNoBlocksThereAndBack(GameTestHelper helper) {
        returns(helper, Work.BUILD, CREATIVE, 0, 0);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void creativeDigGivesNothingThereAndBack(GameTestHelper helper) {
        returns(helper, Work.DIG, CREATIVE, 0, 0);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void survivalBuildPaysExactlyInSpectator(GameTestHelper helper) {
        stays(helper, Work.BUILD, SURVIVAL, 32, BLOCKS, SPECTATOR);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void survivalDigPaysAndGivesInSpectator(GameTestHelper helper) {
        stays(helper, Work.DIG, SURVIVAL, 0, BLOCKS, SPECTATOR);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void survivalBuildPaysExactlyThereAndBack(GameTestHelper helper) {
        returns(helper, Work.BUILD, SURVIVAL, 32, BLOCKS);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void survivalDigPaysAndGivesThereAndBack(GameTestHelper helper) {
        returns(helper, Work.DIG, SURVIVAL, 0, BLOCKS);
    }

    /** Creative some time ago does not count, only the mode right before Spectator. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void onlyTheModeRightBeforeCounts(GameTestHelper helper) {
        stays(helper, Work.BUILD, SURVIVAL, 32, BLOCKS, CREATIVE, SURVIVAL, SPECTATOR);
    }

    /** The owner may change nothing for a while. The job stands still, takes nothing and gives nothing, and does the rest when they are back. */
    private static void waitsInAdventure(GameTestHelper helper, Work work, int stones, GameType... path) {
        Trial trial = new Trial(helper, work, SURVIVAL, stones);
        long[] since = {-1};
        int[] seen = {0};
        run(helper, trial, BLOCKS, BLOCKS, (same, done) -> {
            if (since[0] < 0 && done >= 2) {
                since[0] = helper.getTick();
                into(trial, path);
                seen[0] = done;
            } else if (since[0] >= 0 && since[0] + 80 == helper.getTick()) {
                String state = trial.state();
                into(trial, SURVIVAL);
                if (!state.contains("skipped 0, waits " + BuildJob.WAIT_ADVENTURE) || done != seen[0]) {
                    trial.close();
                    helper.fail("After " + seen[0] + " blocks: " + state);
                }
            }
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aBuildWaitsWhileItsOwnerIsInAdventure(GameTestHelper helper) {
        waitsInAdventure(helper, Work.BUILD, 32, ADVENTURE);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aDigWaitsWhileItsOwnerIsInAdventure(GameTestHelper helper) {
        waitsInAdventure(helper, Work.DIG, 0, ADVENTURE);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aBuildWaitsForASpectatorFromAdventure(GameTestHelper helper) {
        waitsInAdventure(helper, Work.BUILD, 32, ADVENTURE, SPECTATOR);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aDigWaitsForASpectatorFromAdventure(GameTestHelper helper) {
        waitsInAdventure(helper, Work.DIG, 0, ADVENTURE, SPECTATOR);
    }

    /** What was built is taken back when the owner may do that again, and not left standing for good. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void takingBackWaitsInAdventureToo(GameTestHelper helper) {
        Trial trial = new Trial(helper, Work.BUILD, SURVIVAL, 32);
        long[] since = {-1};
        boolean[] over = {false};
        helper.onEachTick(() -> {
            if (over[0]) {
                return;
            }
            if (since[0] < 0) {
                if (trial.job.finished()) {
                    // The wright flies home first.
                    JobManager.control(trial.player(), trial.job.id(), BlueprintPayloads.JobControl.UNDO);
                    if (trial.job.undoing()) {
                        since[0] = helper.getTick();
                        into(trial, ADVENTURE);
                    }
                }
            } else if (since[0] + 80 == helper.getTick()) {
                if (trial.done() != BLOCKS || !trial.job.undoing()) {
                    over[0] = true;
                    String state = trial.state();
                    trial.close();
                    helper.fail("In Adventure: " + state);
                }
                into(trial, SURVIVAL);
            } else if (since[0] + 80 < helper.getTick() && !trial.job.undoing()) {
                over[0] = true;
                int left = trial.done();
                int stones = trial.stones();
                trial.close();
                helper.assertTrue(left == 0 && stones == 32, left + " blocks stand, " + stones + " stones");
                helper.succeed();
            }
        });
    }

    private static void hold(Trial trial, Block... breaks) {
        ItemStack tool = new ItemStack(Items.IRON_PICKAXE);
        tool.set(net.minecraft.core.component.DataComponents.CAN_BREAK, new net.minecraft.world.item.AdventureModePredicate(
                List.of(net.minecraft.advancements.critereon.BlockPredicate.Builder.block().of(breaks).build()), true));
        ServerPlayer player = trial.player();
        // What was in the hand is still carried.
        player.getInventory().setItem(30, player.getMainHandItem());
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, tool);
    }

    private static int count(Trial trial, Block block) {
        int count = 0;
        for (int x = 0; x < 3; x++) {
            for (int y = 1; y < 3; y++) {
                count += trial.helper.getBlockState(AT.offset(x, y, 0)).is(block) ? 1 : 0;
            }
        }
        return count;
    }

    /** Three stones with three iron ores on top, and a tool in the owner's hand that is made for some blocks only. */
    private static void toolInAdventure(GameTestHelper helper, Block made, int ironLeft, int stoneLeft, Consumer<Trial> after) {
        Trial trial = new Trial(helper, Work.DIG, SURVIVAL, 0, Blocks.IRON_ORE);
        hold(trial, made);
        into(trial, ADVENTURE);
        int[] flights = {0};
        java.util.Set<UUID> flown = new java.util.HashSet<>();
        boolean[] over = {false};
        helper.onEachTick(() -> {
            if (over[0]) {
                return;
            }
            trial.job.hands().forEach(hand -> {
                if (hand.entityId != null && flown.add(hand.entityId)) {
                    flights[0]++;
                }
            });
            if (helper.getTick() == 400) {
                String state = trial.state() + ", iron " + count(trial, Blocks.IRON_ORE) + ", stone " + count(trial, Blocks.STONE) + ", flights " + flights[0];
                boolean ok = count(trial, Blocks.IRON_ORE) == ironLeft && count(trial, Blocks.STONE) == stoneLeft && !trial.job.finished()
                        && trial.job.skipped() == 0 && trial.job.waitKind() == BuildJob.WAIT_ADVENTURE && flights[0] <= 3;
                if (!ok) {
                    over[0] = true;
                    trial.close();
                    helper.fail("With a tool for " + made + ": " + state);
                }
                after.accept(trial);
            } else if (helper.getTick() > 400 && (trial.job.finished() || helper.getTick() == 1100)) {
                over[0] = true;
                int iron = trial.player().getInventory().countItem(Items.RAW_IRON);
                String state = trial.state() + ", raw iron " + iron;
                boolean ok = trial.job.finished() && trial.job.skipped() == 0 && trial.stones() == 3 && iron == 3 && count(trial, Blocks.AIR) == BLOCKS;
                trial.close();
                helper.assertTrue(ok, "At the end: " + state);
                helper.succeed();
            }
        });
    }

    /** What the tool may break is dug. The rest waits, and is not left out for good. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aToolInAdventureDigsOnlyWhatItIsMadeFor(GameTestHelper helper) {
        toolInAdventure(helper, Blocks.IRON_ORE, 0, 3, trial -> into(trial, SURVIVAL));
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aToolInAdventureForOtherBlocksDigsNothing(GameTestHelper helper) {
        toolInAdventure(helper, Blocks.DIAMOND_ORE, 3, 3, trial -> into(trial, SURVIVAL));
    }

    /** Another tool in the hand is enough: the owner need not leave Adventure. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void theRightToolInAdventureLetsTheJobGoOn(GameTestHelper helper) {
        toolInAdventure(helper, Blocks.IRON_ORE, 0, 3, trial -> hold(trial, Blocks.STONE));
    }

    /** A tool is made to break blocks, not to place them. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aBuildWaitsInAdventureAlsoWithATool(GameTestHelper helper) {
        Trial trial = new Trial(helper, Work.BUILD, SURVIVAL, 32);
        hold(trial, Blocks.STONE);
        into(trial, ADVENTURE);
        run(helper, trial, BLOCKS, BLOCKS, (same, done) -> {
            if (helper.getTick() == 200) {
                String state = trial.state();
                boolean ok = done == 0 && state.contains("skipped 0, waits " + BuildJob.WAIT_ADVENTURE);
                into(trial, SURVIVAL);
                if (!ok) {
                    trial.close();
                    helper.fail("With a tool: " + state);
                }
            }
        });
    }

    /** A server that puts everyone in Spectator as they come: no change of mode is told, and the job is still free. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aCreativeOwnerPutInSpectatorAtTheDoorPaysNothing(GameTestHelper helper) {
        forced(helper, CREATIVE, 0);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aSurvivalOwnerPutInSpectatorAtTheDoorPays(GameTestHelper helper) {
        forced(helper, SURVIVAL, BLOCKS);
    }

    private static void forced(GameTestHelper helper, GameType start, int paid) {
        boolean[] gone = {false};
        run(helper, new Trial(helper, Work.BUILD, start, 32), BLOCKS, paid, (trial, done) -> {
            if (!gone[0] && done >= 2) {
                gone[0] = true;
                // As the server does it at login: without the event for a change.
                trial.player().gameMode.changeGameModeForPlayer(SPECTATOR);
                trial.rejoin();
                helper.assertTrue(trial.player().isSpectator() && EarlierMode.of(trial.player()) == start, "Came back from " + EarlierMode.of(trial.player()));
            }
        });
    }

    /** The player's own screens must know that the work is free. */
    @GameTest(template = "test_empty")
    public static void thePlayersGameIsToldThatWorkIsFree(GameTestHelper helper) {
        for (GameType before : List.of(CREATIVE, SURVIVAL)) {
            WrightsGameTestsSpectator.Guest guest = WrightsGameTestsSpectator.Guest.join(helper, before);
            try {
                guest.player().setGameMode(SPECTATOR);
                helper.assertTrue(java.util.Objects.equals(told(guest), before == CREATIVE), before + ", then Spectator: " + told(guest));
                var profile = guest.player().getGameProfile();
                guest.leave();
                guest = WrightsGameTestsSpectator.Guest.join(helper, profile);
                helper.assertTrue(java.util.Objects.equals(told(guest), before == CREATIVE), before + ", back in Spectator: " + told(guest));
            } finally {
                guest.leave();
            }
        }
        helper.succeed();
    }

    /** What the player's game heard last, or null. */
    private static Boolean told(WrightsGameTestsSpectator.Guest guest) {
        guest.sent().runPendingTasks();
        Boolean last = null;
        for (Object message : guest.sent().outboundMessages()) {
            if (message instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket custom && custom.payload() instanceof BlueprintPayloads.EarlierCreative with) {
                last = with.creative();
            }
        }
        return last;
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void creativeIsNotForgottenInARestart(GameTestHelper helper) {
        restarts(helper, Work.BUILD, CREATIVE, 32, 0);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void survivalIsNotForgottenInARestart(GameTestHelper helper) {
        restarts(helper, Work.BUILD, SURVIVAL, 32, BLOCKS);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aCreativeDigGivesNothingAfterARestart(GameTestHelper helper) {
        restarts(helper, Work.DIG, CREATIVE, 0, 0);
    }

    /** Somebody carrying a Creative Controller pays nothing in Survival, and so not in Spectator either. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aCreativeControllerIsFreeInSpectatorToo(GameTestHelper helper) {
        Trial trial = new Trial(helper, Work.BUILD, SURVIVAL, 32);
        trial.player().getInventory().setItem(21, new ItemStack(ModItems.CREATIVE_CONTROLLER.get()));
        into(trial, SPECTATOR);
        run(helper, trial, BLOCKS, 0, (same, done) -> { });
    }

    /** All the questions a job asks about its owner, after each way into Spectator. */
    @GameTest(template = "test_empty")
    public static void everyQuestionHasTheSameAnswer(GameTestHelper helper) {
        for (GameType before : List.of(CREATIVE, SURVIVAL, ADVENTURE)) {
            WrightsGameTestsSpectator.Guest guest = WrightsGameTestsSpectator.Guest.join(helper, before);
            ServerPlayer player = guest.player();
            try {
                BlueprintSessions.get(player).setInstantJobs(true);
                boolean free = before == CREATIVE;
                BuildJob job = BuildJob.paste(player.getUUID(), player.getUUID(), helper.getLevel().dimension(), helper.absolutePos(AT), UUID.randomUUID(), 1);
                for (GameType mode : List.of(before, SPECTATOR)) {
                    player.setGameMode(mode);
                    String who = mode + " from " + before;
                    helper.assertTrue(CellPlacement.freePlace(player) == free, who + ": energy");
                    helper.assertTrue(JobSupply.hasItem(player, helper.getLevel(), job, Items.DIAMOND_BLOCK) == free, who + ": blocks");
                    helper.assertTrue(CellPlacement.creative(player) == free, who + ": contents of a copied chest");
                    helper.assertTrue(JobManager.instant(player) == free, who + ": instant jobs");
                }
            } finally {
                guest.leave();
            }
        }
        helper.succeed();
    }

    /** Nobody is taken for Creative by a guess: not one with nothing saved, and not one who was there earlier. A new body keeps it. */
    @GameTest(template = "test_empty")
    public static void nobodyIsGuessedToBeInCreative(GameTestHelper helper) {
        WrightsGameTestsSpectator.Guest guest = WrightsGameTestsSpectator.Guest.join(helper, CREATIVE);
        ServerPlayer player = guest.player();
        try {
            player.setGameMode(SPECTATOR);
            helper.assertTrue(EarlierMode.of(player) == CREATIVE, "from Creative: " + EarlierMode.of(player));
            CompoundTag saved = player.saveWithoutId(new CompoundTag());
            ServerPlayer again = new FakePlayer(helper.getLevel(), player.getGameProfile());
            again.restoreFrom(player, false);
            helper.assertTrue(Nbt.getCompound(again.getPersistentData(), Player.PERSISTED_NBT_TAG).equals(Nbt.getCompound(player.getPersistentData(), Player.PERSISTED_NBT_TAG))
                    && saved.toString().contains("wrights_mode_before_spectator"), "Not kept with the player");
            player.setGameMode(SURVIVAL);
            helper.assertTrue(EarlierMode.of(player) == SURVIVAL && !EarlierMode.creative(player), "in Survival");
            player.setGameMode(SPECTATOR);
            helper.assertTrue(EarlierMode.of(player) == SURVIVAL && !EarlierMode.creative(player), "from Survival: " + EarlierMode.of(player));
            player.getPersistentData().remove(Player.PERSISTED_NBT_TAG);
            helper.assertTrue(EarlierMode.of(player) == SURVIVAL && !EarlierMode.creative(player), "with nothing saved: " + EarlierMode.of(player));
        } finally {
            guest.leave();
        }
        helper.succeed();
    }

    /** Undoing an exchange takes the old block back from the player, but not in Creative. */
    @GameTest(template = "test_empty")
    public static void undoingAnExchangeAsksForTheOldBlockAsBefore(GameTestHelper helper) {
        for (GameType before : List.of(CREATIVE, SURVIVAL)) {
            helper.setBlock(AT, Blocks.STONE);
            WrightsGameTestsSpectator.Guest guest = WrightsGameTestsSpectator.Guest.join(helper, before);
            ServerPlayer player = guest.player();
            try {
                player.getInventory().setItem(20, new ItemStack(Items.DIRT, 2));
                player.setGameMode(SPECTATOR);
                BuildJob job = BuildJob.paste(player.getUUID(), player.getUUID(), helper.getLevel().dimension(), helper.absolutePos(AT), UUID.randomUUID(), 1);
                JobManager.removeOne(helper.getLevel(), player, SchematicLibrary.get(player.level().getServer()), job, null, helper.absolutePos(AT),
                        new BuildJob.Refund((short) 0, (short) 0, (short) 0, Blocks.STONE.defaultBlockState(), true, BuildJob.Refund.NO_EXTRAS, Blocks.DIRT.defaultBlockState(), null), true);
                helper.assertTrue(helper.getBlockState(AT).is(Blocks.DIRT), before + ": " + helper.getBlockState(AT));
                int left = player.getInventory().countItem(Items.DIRT);
                helper.assertTrue(left == (before == CREATIVE ? 2 : 1), before + " has " + left + " dirt left");
            } finally {
                guest.leave();
            }
        }
        helper.succeed();
    }
}
