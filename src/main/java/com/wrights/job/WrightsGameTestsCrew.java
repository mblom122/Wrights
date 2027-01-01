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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.MineLaunch;
import com.wrights.crew.CrewBook;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.CrewChoice.Mode;
import com.wrights.crew.JobType;
import com.wrights.dig.DigMode;
import com.wrights.drone.Swarm;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.platform.Entities;
import com.wrights.platform.Ids;
import com.wrights.platform.Nbt;
import com.wrights.platform.Players;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;

/** Who goes to which job, by the player's own choice. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsCrew {
    private WrightsGameTestsCrew() {
    }

    /** A port with four wrights, and rows of stone to dig beside it. */
    static final class Site {
        private static final int LONG = 40;
        /** As high as the boxes that are dug, which reach past the next height. */
        private static final int HIGH = 5;
        private static final int NEAR = 64;
        private static final List<BlockPos> USED = new ArrayList<>();
        final GameTestHelper helper;
        final ServerLevel level;
        final ServerPlayer player;
        final BlockPos first;
        final WrightportBlockEntity port;
        final SchematicLibrary library;
        final CrewBook book;

        Site(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            library = SchematicLibrary.get(level.getServer());
            book = CrewBook.get(level.getServer());
            player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "Boss"));
            // Each at its own height, as the rows reach into the places of the tests beside it. The harvest tests are at 40, 60, 80
            // and so on, and a row that is never done there would keep a harvest waiting for ever.
            first = free(helper, library);
            USED.add(first);
            Entities.put(player, first.getX() + 0.5, first.getY(), first.getZ() + 6.5);
            Players.items(player.getInventory()).set(Players.slot(player.getInventory()), new ItemStack(ModItems.CONTROLLER.get()));
            level.setBlockAndUpdate(first.south(8), ModBlocks.WRIGHTPORT.get().defaultBlockState());
            level.setBlockAndUpdate(first.south(8).east(2), Blocks.CHEST.defaultBlockState());
            port = (WrightportBlockEntity) level.getBlockEntity(first.south(8));
            port.assignOwner(player.getUUID(), "Boss");
            port.setSupplyChest(((ChestBlockEntity) level.getBlockEntity(first.south(8).east(2))).getBlockPos());
            port.refundEnergy(200_000);
            Swarm swarm = Swarm.EMPTY;
            for (int i = 0; i < 4; i++) {
                swarm = swarm.addWright(WrightItem.tierStack(1), null);
            }
            port.setSwarm(swarm);
        }

        /** The height that no test near here has had and no other job is at, or else the one it is longest since. */
        private static BlockPos free(GameTestHelper helper, SchematicLibrary library) {
            BlockPos best = null;
            int oldest = 0;
            for (int i = 0; i < 52; i++) {
                int height = (USED.size() + i) % 52;
                BlockPos at = helper.absolutePos(new BlockPos(0, 46 + 20 * (height / 4) + 3 * (height % 4), 0));
                int last = USED.size() - 1;
                while (last >= 0 && !(USED.get(last).getY() == at.getY() && Math.abs(USED.get(last).getX() - at.getX()) < NEAR && Math.abs(USED.get(last).getZ() - at.getZ()) < NEAR)) {
                    last--;
                }
                if (library.jobsNear(helper.getLevel().dimension(), at.offset(-LONG, -2, -LONG), at.offset(LONG, HIGH, LONG)).stream().anyMatch(job -> !job.finished())) {
                    last += USED.size();
                }
                if (best == null || last < oldest) {
                    best = at;
                    oldest = last;
                }
            }
            return best;
        }

        UUID wright(int index) {
            return port.swarm().units().get(index).id();
        }

        void choose(JobType type, Mode mode, UUID... chosen) {
            book.choose(player.getUUID(), type, new CrewChoice(mode, Set.of(chosen), Set.of(), false));
        }

        /** What stands over the two ports, where the wrights go out. */
        String above() {
            BlockPos at = first.south(8);
            return "over the ports: " + level.getBlockState(at.above(2)) + " and " + level.getBlockState(at.west(4).above(2)) + ", at " + at + " in " + level.getBlockState(at.west(4));
        }

        /** Another port of the same player, ready with a chest and two wrights. */
        WrightportBlockEntity second() {
            BlockPos at = first.south(8).west(4);
            level.setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
            level.setBlockAndUpdate(at.west(2), Blocks.CHEST.defaultBlockState());
            WrightportBlockEntity other = (WrightportBlockEntity) level.getBlockEntity(at);
            other.assignOwner(player.getUUID(), "Boss");
            // Each on its own, or one of them would take in the wrights that the other cannot send.
            other.setJoins(false);
            other.setSupplyChest(at.west(2));
            other.refundEnergy(200_000);
            other.setSwarm(Swarm.EMPTY.addWright(WrightItem.tierStack(1), null).addWright(WrightItem.tierStack(1), null));
            return other;
        }

        void name(int index, String name) {
            port.setSwarm(port.swarm().withName(index, name));
            CrewBook.look(player);
        }

        BuildJob dig(int row, String title, int drones) {
            return dig(row, title, drones, DigMode.VOID, false);
        }

        BuildJob dig(int row, String title, int drones, DigMode mode, boolean queue) {
            List<Schematic.Entry> entries = new ArrayList<>();
            BlockPos from = first.north(row * 3);
            for (int i = 0; i < LONG; i++) {
                level.setBlockAndUpdate(from.east(i), Blocks.STONE.defaultBlockState());
                entries.add(new Schematic.Entry((short) i, (short) 0, (short) 0, Blocks.STONE.defaultBlockState(), false));
            }
            Schematic schematic = new Schematic(UUID.randomUUID(), title, LONG, 1, 1, entries, from, from.east(LONG - 1), Ids.of(level.dimension()).toString(), 0, 0, 0, true);
            if (!JobManager.startMine(player, schematic, from, true, mode, title, drones, queue)) {
                return null;
            }
            return library.jobsFor(player.getUUID()).stream().filter(job -> schematic.id().equals(job.schematicId())).findFirst().orElse(null);
        }

        BuildJob quarry(int row, int drones) {
            return dig(row, MineLaunch.TITLE_QUARRY, drones);
        }

        String waiting(BuildJob job) {
            var text = CrewRoster.waitingText(player, library, job);
            return text == null ? "" : text.getString();
        }

        void says(BuildJob job, String... words) {
            String text = waiting(job);
            check(!text.isEmpty() && java.util.Arrays.stream(words).allMatch(text::contains), "It says \"" + text + "\"");
        }

        /** How many cells of the job's row are done. */
        int changed(BuildJob job) {
            boolean dig = job.mining();
            return (int) java.util.stream.IntStream.range(0, dig ? LONG : 8).filter(i -> level.getBlockState(job.min().east(i)).isAir() == dig).count();
        }

        void check(boolean ok, String otherwise) {
            helper.assertTrue(ok, otherwise);
        }
    }

    @GameTest(template = "test_empty")
    public static void theChosenGoFirstAndOthersHelp(GameTestHelper helper) {
        Site site = new Site(helper);
        site.choose(JobType.QUARRY, Mode.FIRST, site.wright(3));
        BuildJob one = site.quarry(0, 1);
        site.check(one != null && one.crewUnits().equals(List.of(site.wright(3))), "Not the chosen one: " + (one == null ? null : one.crewUnits()));
        BuildJob two = site.quarry(1, 2);
        site.check(two != null && two.crewUnits().equals(List.of(site.wright(0), site.wright(1))), "The others did not help");
        helper.succeed();
    }

    /** With the queue off a job that can't start is refused, but this one waits for its wright. */
    @GameTest(template = "test_empty")
    public static void aJobWaitsForItsOwnWright(GameTestHelper helper) {
        Site site = new Site(helper);
        site.choose(JobType.QUARRY, Mode.ONLY, site.wright(1));
        CrewBook.look(site.player);
        String name = site.book.called(site.player.getUUID(), site.wright(1));
        site.check(!name.isEmpty(), "It has no name");
        BuildJob one = site.quarry(0, 3);
        site.check(one != null && one.crewUnits().equals(List.of(site.wright(1))), "Others went along");
        BuildJob two = site.quarry(1, 1);
        site.check(two != null && two.queued() && two.crewUnits().isEmpty(), "It does not wait");
        site.check(site.waiting(two).contains(name), "It says \"" + site.waiting(two) + "\"");
        CrewRoster.topUpQueued(site.player, site.library, two);
        site.check(two.crewUnits().isEmpty(), "Someone else took it");
        site.check(site.waiting(one).isEmpty(), "One that is worked on waits");
        BuildJob other = site.dig(2, MineLaunch.TITLE_STAIRS, 1);
        site.check(other != null && other.crewUnits().equals(List.of(site.wright(0))), "Another kind of job was held back");
        CrewRoster.placeCrew(site.player, site.library, one, List.of());
        JobManager.stop(site.player, one);
        CrewRoster.topUpQueued(site.player, site.library, two);
        site.check(two.crewUnits().equals(List.of(site.wright(1))), "It did not start when its wright was free: " + two.crewUnits());
        helper.succeed();
    }

    /** Jobs and who does them are run from the menu, so a Controller anywhere on the player is enough. Without one nothing is changed. */
    @GameTest(template = "test_empty")
    public static void aControllerInTheBagIsEnoughToRunJobs(GameTestHelper helper) {
        Site site = new Site(helper);
        BuildJob job = site.quarry(0, 1);
        var bag = site.player.getInventory();
        ItemStack controller = site.player.getMainHandItem().copy();
        site.library.setSupply(site.player.getUUID(), net.minecraft.core.GlobalPos.of(site.level.dimension(), site.first));
        for (boolean with : new boolean[] {false, true}) {
            bag.clearContent();
            if (with) {
                Players.items(bag).set(20, controller);
            }
            String said = with ? "With one in the bag" : "Without one";
            CrewRoster.setJobQuota(site.player, job.id(), 2);
            site.check(job.crewQuota() == (with ? 2 : 1), said + " the crew is " + job.crewQuota());
            CrewRoster.setJobChoice(site.player, job.id(), new CrewChoice(Mode.FIRST, Set.of(site.wright(3)), Set.of(), false));
            site.check((job.crewChoice() != null) == with, said + " the choice is " + job.crewChoice());
            CrewRoster.setJobDrones(site.player, job.id(), site.wright(2), true);
            site.check(job.crewUnits().contains(site.wright(2)) == with, said + " the wrights are " + job.crewUnits());
            CrewRoster.moveDrone(site.player, site.wright(2), null);
            site.check(!job.crewUnits().contains(site.wright(2)), said + " it was not sent home");
            JobManager.control(site.player, job.id(), com.wrights.network.BlueprintPayloads.JobControl.PAUSE);
            site.check(job.paused() == with, said + " paused is " + job.paused());
            JobManager.bindSupply(site.player, BlockPos.ZERO, true);
            site.check((site.library.supply(site.player.getUUID()) == null) == with, said + " its chest is " + site.library.supply(site.player.getUUID()));
        }
        bag.clearContent();
        site.player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, controller);
        JobManager.control(site.player, job.id(), com.wrights.network.BlueprintPayloads.JobControl.STOP);
        site.check(job.finished(), "In the off hand it does not stop the job");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void neverMeansNever(GameTestHelper helper) {
        Site site = new Site(helper);
        site.book.choose(site.player.getUUID(), JobType.QUARRY, new CrewChoice(Mode.EVERYONE, Set.of(), Set.of(site.wright(0), site.wright(1)), false));
        BuildJob job = site.quarry(0, 0);
        site.check(job != null && !job.crewUnits().isEmpty() && !job.crewUnits().contains(site.wright(0)) && !job.crewUnits().contains(site.wright(1)), "One that never digs went");
        CrewRoster.setJobQuota(site.player, job.id(), 4);
        site.check(!job.crewUnits().contains(site.wright(0)) && !job.crewUnits().contains(site.wright(1)), "One that never digs was sent after");
        helper.succeed();
    }

    /** The answer to "who goes?" holds for that job, and only that one. */
    @GameTest(template = "test_empty")
    public static void anAnswerIsForOneJob(GameTestHelper helper) {
        Site site = new Site(helper);
        site.book.answer(site.player, JobType.QUARRY, new CrewChoice(Mode.ONLY, Set.of(site.wright(2)), Set.of(), false));
        BuildJob stairs = site.dig(0, MineLaunch.TITLE_STAIRS, 1);
        site.check(stairs.crewUnits().equals(List.of(site.wright(0))), "It was used for another kind of job");
        BuildJob one = site.quarry(1, 2);
        site.check(one.crewUnits().equals(List.of(site.wright(2))), "The answer was not used");
        BuildJob two = site.quarry(2, 1);
        site.check(two.crewUnits().equals(List.of(site.wright(1))) && two.crewChoice() == null, "The answer was used twice");
        BuildJob again = BuildJob.load(one.save(site.level.registryAccess()), site.level.holderLookup(net.minecraft.core.registries.Registries.BLOCK), site.level.registryAccess());
        site.check(one.crewChoice().equals(again.crewChoice()), "The choice is not saved with the job");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aJobAtWorkChangesOver(GameTestHelper helper) {
        Site site = new Site(helper);
        BuildJob job = site.quarry(0, 2);
        site.check(job.crewUnits().equals(List.of(site.wright(0), site.wright(1))), "Not the first two");
        CrewRoster.setJobChoice(site.player, job.id(), new CrewChoice(Mode.FIRST, Set.of(site.wright(3)), Set.of(), false));
        site.check(Set.copyOf(job.crewUnits()).equals(Set.of(site.wright(0), site.wright(3))), "The chosen one did not take over: " + job.crewUnits());
        CrewRoster.setJobChoice(site.player, job.id(), new CrewChoice(Mode.ONLY, Set.of(site.wright(2)), Set.of(), false));
        site.check(job.crewUnits().equals(List.of(site.wright(2))) && !job.paused(), "Not only the chosen one: " + job.crewUnits());
        site.check(job.hands().size() == 1, job.hands().size() + " hands");
        CrewRoster.setJobChoice(site.player, job.id(), null);
        site.check(job.crewUnits().size() == 2, "Nobody came to help again");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void wrightsGetShortNames(GameTestHelper helper) {
        Site site = new Site(helper);
        site.port.setSwarm(site.port.swarm().withName(2, "Molly"));
        CrewBook.look(site.player);
        List<String> names = site.port.swarm().units().stream().map(unit -> site.book.called(site.player.getUUID(), unit.id())).toList();
        site.check(Set.copyOf(names).size() == 4 && !names.contains(""), "Names: " + names);
        site.check(names.get(2).equals("Molly"), "Its own name is gone");
        site.check(site.port.swarm().units().get(0).title(1).getString().contains(names.get(0)), "The screens do not show it");
        site.check(site.port.swarm().units().get(0).name().isEmpty(), "It was written on the wright, which would keep its item from stacking");
        CrewBook.look(site.player);
        site.check(site.book.called(site.player.getUUID(), site.wright(0)).equals(names.get(0)), "It changed");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theBookIsSaved(GameTestHelper helper) {
        Site site = new Site(helper);
        UUID boss = site.player.getUUID();
        CrewChoice choice = new CrewChoice(Mode.ONLY, Set.of(site.wright(1)), Set.of(site.wright(2)), true);
        CrewBook book = new CrewBook();
        book.choose(boss, JobType.SWAP, choice);
        var registries = site.level.registryAccess();
        CompoundTag tag = book.save(new CompoundTag(), registries);
        Nbt.getCompound(Nbt.getCompound(Nbt.getList(tag, "players", 10), 0), "jobs").put("later", choice.save());
        CrewBook again = CrewBook.load(tag, registries);
        site.check(again.choice(boss, JobType.SWAP).equals(choice) && again.choice(boss, JobType.BUILD).equals(CrewChoice.EVERYONE), "Not the same");
        site.check(again.save(new CompoundTag(), registries).equals(tag), "A kind from a newer version is lost");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void everyJobHasItsKind(GameTestHelper helper) {
        Site site = new Site(helper);
        site.check(CrewRoster.typeOf(site.library, site.dig(0, MineLaunch.TITLE_DIG, 1)) == JobType.TUNNEL, "Tunnel");
        site.check(CrewRoster.typeOf(site.library, site.dig(1, MineLaunch.TITLE_ORES, 1)) == JobType.ORES, "Ores");
        site.check(CrewRoster.typeOf(site.library, site.dig(2, "Mirror - Mine", 1)) == JobType.QUARRY, "Mirror mining");
        BuildJob build = BuildJob.paste(site.player.getUUID(), site.player.getUUID(), site.level.dimension(), site.first, null, 1);
        site.check(JobType.of(build, null) == JobType.COPY, "Blueprint");
        helper.succeed();
    }

    /** The chosen wright is home, but its port has nothing to build from. The other port is ready, and that is no help. */
    @GameTest(template = "test_empty")
    public static void aChosenWrightWithoutStorageIsTold(GameTestHelper helper) {
        Site site = new Site(helper);
        site.second();
        site.name(0, "Digger");
        site.port.setSupplyChest(null);
        site.choose(JobType.QUARRY, Mode.ONLY, site.wright(0));
        BuildJob job = site.dig(0, MineLaunch.TITLE_QUARRY, 0, DigMode.VOID, true);
        site.check(job != null && job.queued(), "It is not in the queue");
        CrewRoster.topUpQueued(site.player, site.library, job);
        site.check(job.crewUnits().isEmpty(), "Someone went");
        site.says(job, "Digger", "chest");
        site.port.setSupplyChest(site.first.south(8).east(2));
        CrewRoster.topUpQueued(site.player, site.library, job);
        site.check(job.crewUnits().equals(List.of(site.wright(0))) && site.waiting(job).isEmpty(), "It did not go with a chest: " + site.waiting(job));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aJobThatChangesToAWrightWithoutStorageIsTold(GameTestHelper helper) {
        Site site = new Site(helper);
        WrightportBlockEntity other = site.second();
        site.name(0, "Digger");
        site.port.setSupplyChest(null);
        UUID ready = other.swarm().units().get(0).id();
        site.choose(JobType.QUARRY, Mode.FIRST, ready);
        BuildJob job = site.quarry(0, 1);
        site.check(job != null && job.crewUnits().equals(List.of(ready)), "The ready one is not on it");
        CrewRoster.setJobChoice(site.player, job.id(), new CrewChoice(Mode.ONLY, Set.of(site.wright(0)), Set.of(), false));
        site.check(job.crewUnits().isEmpty() && job.queued(), "It does not wait");
        site.says(job, "Digger", "chest");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aChosenWrightWithoutFortuneIsTold(GameTestHelper helper) {
        Site site = new Site(helper);
        site.name(0, "Digger");
        site.choose(JobType.QUARRY, Mode.ONLY, site.wright(0));
        site.says(site.dig(0, MineLaunch.TITLE_QUARRY, 1, DigMode.FORTUNE, true), "Digger", "Fortune");
        site.says(site.dig(1, MineLaunch.TITLE_QUARRY, 1, DigMode.SILK, true), "Digger", "Silk Touch");
        helper.succeed();
    }

    /** One thing that keeps a chosen wright at home. */
    private record Stop(String name, java.util.function.Consumer<Site> make, String... says) {
    }

    private static ItemStack portWith(Swarm swarm) {
        ItemStack stack = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
        Swarm.write(stack, swarm);
        return stack;
    }

    private static final List<Stop> STOPS = List.of(
            new Stop("busy", site -> {
                BuildJob other = site.dig(9, MineLaunch.TITLE_STAIRS, 4);
                site.check(other.crewUnits().contains(site.wright(0)), "It is not busy");
            }, "Digger", "busy"),
            new Stop("no storage", site -> site.port.setSupplyChest(null), "Digger", "chest"),
            new Stop("a part is gone", site -> site.port.setSwarm(site.port.swarm().withParts(0, com.wrights.drone.Loadout.FRAME)), "Digger", "part"),
            new Stop("port gone", site -> site.level.setBlockAndUpdate(site.first.south(8), Blocks.AIR.defaultBlockState()), "Digger"),
            new Stop("port packed away", site -> {
                Swarm swarm = site.port.swarm();
                site.level.setBlockAndUpdate(site.first.south(8), Blocks.AIR.defaultBlockState());
                site.player.getInventory().setItem(20, portWith(swarm));
            }, "Digger", "Wear"),
            new Stop("out of range", site -> {
                Swarm swarm = site.port.swarm();
                site.port.setSwarm(Swarm.EMPTY);
                BlockPos far = site.first.east(200);
                site.level.setBlockAndUpdate(far, ModBlocks.WRIGHTPORT.get().defaultBlockState());
                WrightportBlockEntity port = (WrightportBlockEntity) site.level.getBlockEntity(far);
                port.assignOwner(site.player.getUUID(), "Boss");
                port.setSwarm(swarm);
            }, "Digger"),
            new Stop("another world", site -> {
                Swarm swarm = site.port.swarm();
                site.port.setSwarm(Swarm.EMPTY);
                ServerLevel nether = site.level.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
                site.check(nether != null, "No other world here");
                BlockPos at = new BlockPos(site.first.getX(), 60, site.first.getZ());
                nether.setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
                WrightportBlockEntity port = (WrightportBlockEntity) nether.getBlockEntity(at);
                port.assignOwner(site.player.getUUID(), "Boss");
                port.setSwarm(swarm);
            }, "Digger"),
            new Stop("the player is away", site -> {
                Swarm swarm = site.port.swarm();
                site.port.setSwarm(Swarm.EMPTY);
                WrightsGameTestsCarryFollow.wear(site.player, portWith(swarm));
                Entities.put(site.player, site.first.getX() + 5000, site.first.getY(), site.first.getZ());
            }, "Digger", "closer"));

    /** A job that nobody may start always says why, and what to do. Whoever is said to be able to go does go. */
    @GameTest(template = "test_empty")
    public static void aWaitingJobAlwaysSaysWhy(GameTestHelper helper) {
        List<String> silent = new ArrayList<>();
        for (Stop stop : STOPS) {
            Site site = new Site(helper);
            site.second();
            site.name(0, "Digger");
            UUID digger = site.wright(0);
            site.choose(JobType.QUARRY, Mode.ONLY, digger);
            stop.make.accept(site);
            BuildJob job = site.dig(0, MineLaunch.TITLE_QUARRY, 1, DigMode.VOID, true);
            site.check(job != null && job.queued(), stop.name + ": it is not in the queue");
            CrewRoster.topUpQueued(site.player, site.library, job);
            site.check(job.crewUnits().isEmpty(), stop.name + ": someone went");
            String text = site.waiting(job);
            WrightsMod.LOGGER.info("Waiting, {}: {}", stop.name, text);
            if (text.isEmpty() || !java.util.Arrays.stream(stop.says).allMatch(text::contains)) {
                silent.add(stop.name + " says \"" + text + "\"");
            }
            for (BuildJob each : List.copyOf(site.library.jobsFor(site.player.getUUID()))) {
                JobManager.stop(site.player, each);
            }
            site.player.getInventory().clearContent();
        }
        helper.assertTrue(silent.isEmpty(), String.join("; ", silent));
        helper.succeed();
    }

    /** The best wright has no power, or too little for one block of this job. Then the next best with power goes, and the job does not wait. */
    @GameTest(template = "test_empty")
    public static void aWrightWithPowerGoesBeforeABetterOneWithout(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        for (DigMode mode : List.of(DigMode.VOID, DigMode.KEEP)) {
            int price = com.wrights.drone.WrightTier.energyCost(com.wrights.WrightsConfig.digEnergy(mode, 1), 5, 5, 5);
            for (int energy : new int[] {0, price - 1, price}) {
                for (Mode who : List.of(Mode.EVERYONE, Mode.FIRST)) {
                    Site site = apexAndVector(helper, energy);
                    site.choose(JobType.QUARRY, who, site.wright(0));
                    List<String> sent = sent(site, MineLaunch.TITLE_QUARRY, mode, 1, 1, 1);
                    if (!sent.equals(List.of(energy < price ? "Vector" : "Apex"))) {
                        wrong.add(mode + " with " + energy + " of " + price + " FE, " + who + ": " + sent);
                    }
                }
            }
        }
        helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        helper.succeed();
    }

    /** Apex alone in the first port, with this much energy, and Vector in a full one beside it. */
    private static Site apexAndVector(GameTestHelper helper, int energy) {
        Site site = new Site(helper);
        site.port.setSwarm(Swarm.EMPTY.addWright(WrightItem.tierStack(5), null));
        site.port.energyStorage().loadAmount(energy);
        site.name(0, "Apex");
        WrightportBlockEntity other = site.second();
        other.setSwarm(Swarm.EMPTY.addWright(WrightItem.tierStack(3), null).withName(0, "Vector"));
        CrewBook.look(site.player);
        return site;
    }

    @GameTest(template = "test_empty")
    public static void aBuildAlsoTakesTheWrightWithPower(GameTestHelper helper) {
        for (boolean shape : new boolean[] {false, true}) {
            Site site = apexAndVector(helper, 0);
            for (int west : new int[] {-2, 6}) {
                ((ChestBlockEntity) site.level.getBlockEntity(site.first.south(8).west(west))).setItem(0, new ItemStack(net.minecraft.world.item.Items.STONE, 64));
            }
            BlockPos at = site.first.north(4);
            if (shape) {
                site.check(ShapeJobs.startShapeBuild(site.player, at, at.offset(2, 0, 2), at.offset(1, 0, 1), com.wrights.blueprint.Shapes.Kind.BOX.ordinal(),
                        3, 1, 3, 0, 0, 0, false, false, "minecraft:stone", 0, 0, 0L, com.wrights.blueprint.ShapeSupply.CHEST_FIRST_ORDER, false), "The shape did not start");
            } else {
                Schematic wall = box(site, 0, 3, 3, 1, "Wall");
                site.library.putSchematic(wall);
                site.check(JobManager.startBlueprintBuild(site.player, wall.id(), at, 3, 3, 1), "The copy did not start");
            }
            BuildJob job = site.library.jobsFor(site.player.getUUID()).get(0);
            site.check(names(site, job).equals(List.of("Vector")) && !job.queued(), (shape ? "Shape: " : "Copy: ") + names(site, job) + ", queued " + job.queued());
        }
        helper.succeed();
    }

    /** All without power: the job waits also for a player who does not use the queue, says why, and starts when the port has power. */
    private static void waitsForPower(GameTestHelper helper, boolean only, boolean queue) {
        Site site = new Site(helper);
        site.port.setSwarm(Swarm.EMPTY.addWright(WrightItem.tierStack(1), null));
        site.name(0, "Digger");
        if (only) {
            site.second();
            site.choose(JobType.QUARRY, Mode.ONLY, site.wright(0));
        }
        site.port.energyStorage().loadAmount(0);
        BuildJob job = site.dig(0, MineLaunch.TITLE_QUARRY, 0, DigMode.VOID, queue);
        site.check(job != null && job.queued() && job.crewUnits().isEmpty(), "It does not wait: " + (job == null ? "no job" : names(site, job)));
        waitsThenGoes(site, job, site.wright(0), "Digger is without power. Charge its wrightport", () -> {
        }, () -> site.port.energyStorage().loadAmount(200_000));
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void aJobWaitsWhenAllAreWithoutPower(GameTestHelper helper) {
        waitsForPower(helper, false, true);
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void aJobWaitsForPowerWithoutTheQueueToo(GameTestHelper helper) {
        waitsForPower(helper, false, false);
    }

    /** The player's own choice holds: another one with power does not take the job. */
    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void aJobWaitsForTheChosenOneWithoutPower(GameTestHelper helper) {
        waitsForPower(helper, true, true);
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void aBuildWaitsForPowerAndNotForBlocks(GameTestHelper helper) {
        Site site = new Site(helper);
        site.port.setSwarm(Swarm.EMPTY.addWright(WrightItem.tierStack(1), null));
        site.name(0, "Digger");
        site.port.energyStorage().loadAmount(0);
        ((ChestBlockEntity) site.level.getBlockEntity(site.first.south(8).east(2))).setItem(0, new ItemStack(net.minecraft.world.item.Items.BRICKS, 64));
        List<Schematic.Entry> entries = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            site.level.setBlockAndUpdate(site.first.east(i).below(), Blocks.STONE.defaultBlockState());
            entries.add(new Schematic.Entry((short) i, (short) 0, (short) 0, Blocks.BRICKS.defaultBlockState(), false));
        }
        Schematic schematic = new Schematic(UUID.randomUUID(), 8, 1, 1, entries);
        site.library.putSchematic(schematic);
        site.check(JobManager.startBlueprintBuild(site.player, schematic.id(), site.first, 8, 1, 1, 1, true, false, false, false, true, true, true), "It did not start");
        BuildJob job = site.library.jobsFor(site.player.getUUID()).get(0);
        waitsThenGoes(site, job, site.wright(0), "Digger is without power. Charge its wrightport",
                () -> site.check(job.waitKind() != BuildJob.WAIT_ITEMS, "It says that it lacks blocks"), () -> site.port.energyStorage().loadAmount(200_000));
    }

    /** A paused job whose wright has run out of power goes on with one that has it. When none has, it keeps its own and waits. */
    @GameTest(template = "test_empty")
    public static void aPausedJobGoesOnWithAWrightThatHasPower(GameTestHelper helper) {
        Site site = apexAndVector(helper, 200_000);
        BuildJob job = site.dig(0, MineLaunch.TITLE_QUARRY, 1, DigMode.VOID, true);
        site.check(names(site, job).equals(List.of("Apex")), "First: " + names(site, job));
        site.port.energyStorage().loadAmount(0);
        job.setPaused(true);
        site.check(CrewRoster.restorePausedCrew(site.player, site.library, job) && names(site, job).equals(List.of("Vector")), "Goes on with " + names(site, job));
        ((WrightportBlockEntity) site.level.getBlockEntity(site.first.south(8).west(4))).energyStorage().loadAmount(0);
        site.check(CrewRoster.restorePausedCrew(site.player, site.library, job) && names(site, job).equals(List.of("Vector")), "Without any power: " + names(site, job));
        helper.succeed();
    }

    /** The best one was without power when the job began. It comes when its port is charged. */
    @GameTest(template = "test_empty")
    public static void theBestJoinsWhenItHasPower(GameTestHelper helper) {
        Site site = apexAndVector(helper, 0);
        BuildJob job = site.dig(0, MineLaunch.TITLE_QUARRY, 0, DigMode.KEEP, true);
        site.check(names(site, job).equals(List.of("Vector")), "First: " + names(site, job) + ", " + site.above());
        site.check(CrewRoster.handOver(site.player, site.library, job, List.of(site.wright(0)), List.of(site.port.getBlockPos()), null, 4).isEmpty(), "It flies on from another job without power");
        int[] ticks = new int[1];
        helper.succeedWhen(() -> {
            CrewRoster.joinRunning(site.player, site.library, job);
            if (++ticks[0] < 40) {
                site.check(names(site, job).equals(List.of("Vector")), "It came without power: " + names(site, job));
                site.check(false, "Not yet");
            }
            site.port.energyStorage().loadAmount(200_000);
            site.check(names(site, job).containsAll(List.of("Vector", "Apex")), "Now: " + names(site, job));
        });
    }

    /** The time estimate asks how many can go. */
    @GameTest(template = "test_empty")
    public static void thoseWithoutPowerAreNotCountedAsFree(GameTestHelper helper) {
        Site site = apexAndVector(helper, 0);
        site.check(CrewRoster.freeWrightCount(site.player) == 1, "Free: " + CrewRoster.freeWrightCount(site.player));
        site.port.energyStorage().loadAmount(200_000);
        site.check(CrewRoster.freeWrightCount(site.player) == 2, "Free with power: " + CrewRoster.freeWrightCount(site.player));
        helper.succeed();
    }

    /** Work that costs nothing never waits for power: with a Creative Controller, and when it is taken back. */
    @GameTest(template = "test_empty")
    public static void freeWorkNeedsNoPower(GameTestHelper helper) {
        Site site = apexAndVector(helper, 0);
        Players.items(site.player.getInventory()).set(Players.slot(site.player.getInventory()), new ItemStack(ModItems.CREATIVE_CONTROLLER.get()));
        site.check(sent(site, MineLaunch.TITLE_QUARRY, DigMode.KEEP, 1, 1, 1).equals(List.of("Apex")), "Apex waits for power it does not need");
        Players.items(site.player.getInventory()).set(Players.slot(site.player.getInventory()), new ItemStack(ModItems.CONTROLLER.get()));
        BuildJob job = site.dig(1, MineLaunch.TITLE_QUARRY, 1, DigMode.VOID, true);
        CrewRoster.placeCrew(site.player, site.library, job, List.of());
        job.recordPlaced((short) 0, (short) 0, (short) 0, Blocks.STONE.defaultBlockState(), true);
        site.check(job.beginUndo(), "It is not taken back");
        site.check(CrewRoster.freeUnits(site.player, site.library, job, 9).size() == 2, "Taking back costs no power");
        helper.succeed();
    }

    /** A running Fusion Core pays for the wrights of its port, so Apex goes from an empty one. */
    @GameTest(template = "test_empty")
    public static void aFusionCoreLetsTheBestGoFromAnEmptyPort(GameTestHelper helper) {
        Site site = apexAndVector(helper, 0);
        Swarm apex = site.port.swarm();
        site.port.setSwarm(Swarm.EMPTY);
        ItemStack worn = portWith(apex);
        WrightsGameTestsCarryFollow.wear(site.player, worn);
        site.check(sent(site, MineLaunch.TITLE_QUARRY, DigMode.VOID, 1, 1, 1).equals(List.of("Vector")), "Apex went from an empty worn port");
        com.wrights.research.ResearchLedger.get(site.level.getServer()).finish(site.player.getUUID(), com.wrights.research.ResearchNode.FUSION_CORE);
        var items = com.wrights.item.PortItems.read(worn);
        items.set(0, new ItemStack(ModItems.FUSION_CORE_MODULE.get()));
        com.wrights.item.PortItems.write(worn, items);
        com.wrights.energy.PortEnergy.writeItem(worn, com.wrights.energy.PortEnergy.itemCapacity(worn));
        com.wrights.energy.PortEnergy.writeItem(worn, 0);
        WrightsGameTestsCarryFollow.wear(site.player, worn);
        List<String> sent = sent(site, MineLaunch.TITLE_QUARRY, DigMode.VOID, 1, 1, 1);
        site.check(sent.equals(List.of("Apex")), "With a Fusion Core: " + sent);
        helper.succeed();
    }

    @GameTest(template = "test_empty", batch = "crew_power_off")
    public static void withPowerTurnedOffTheBestGoes(GameTestHelper helper) {
        Site site = apexAndVector(helper, 0);
        com.wrights.WrightsConfig.ENERGY.set(false);
        try {
            List<String> sent = sent(site, MineLaunch.TITLE_QUARRY, DigMode.KEEP, 1, 1, 1);
            site.check(sent.equals(List.of("Apex")), "With power turned off: " + sent);
        } finally {
            com.wrights.WrightsConfig.ENERGY.set(true);
        }
        helper.succeed();
    }

    /** Also when everyone may go: the queue tells what each job waits for. */
    @GameTest(template = "test_empty")
    public static void aJobForEveryoneSaysWhyToo(GameTestHelper helper) {
        Site site = new Site(helper);
        BuildJob busy = site.dig(9, MineLaunch.TITLE_STAIRS, 4);
        site.check(busy.crewUnits().size() == 4, "Not all are busy");
        site.says(site.dig(0, MineLaunch.TITLE_QUARRY, 1, DigMode.VOID, true), "free wright");
        site.says(site.dig(9, MineLaunch.TITLE_QUARRY, 1, DigMode.VOID, true), "same place");
        CrewRoster.placeCrew(site.player, site.library, busy, List.of());
        JobManager.stop(site.player, busy);
        site.port.setSupplyChest(null);
        site.name(0, "Digger");
        site.says(site.dig(1, MineLaunch.TITLE_QUARRY, 1, DigMode.VOID, true), "chest");
        helper.succeed();
    }

    // The rare reasons. Each job is ticked as in the game: it waits and says why, and goes on by itself when the cause is gone.

    /** Where the wright Digger is worn, and the port beside the site is empty. */
    private static Site worn(GameTestHelper helper) {
        Site site = new Site(helper);
        site.port.setSwarm(Swarm.EMPTY);
        WrightsGameTestsCarryFollow.wear(site.player, charged());
        CrewBook.look(site.player);
        site.choose(JobType.QUARRY, Mode.ONLY, digger(site));
        return site;
    }

    private static ItemStack charged() {
        ItemStack stack = portWith(Swarm.EMPTY.addWright(WrightsGameTestsModules.fitted(1), null).withName(0, "Digger"));
        var fitted = com.wrights.item.PortItems.read(stack);
        fitted.set(com.wrights.item.PortItems.UPGRADES + com.wrights.item.PortUpgrades.Kind.ENERGY.ordinal(), new ItemStack(ModItems.ENERGY_UPGRADE.get(), com.wrights.item.PortUpgrades.MAX));
        com.wrights.item.PortItems.write(stack, fitted);
        com.wrights.energy.PortEnergy.writeItem(stack, 1_000_000);
        return stack;
    }

    private static UUID digger(Site site) {
        return com.wrights.drone.Wrightports.swarm(site.player).units().get(0).id();
    }

    private static void tick(Site site, BuildJob job) {
        if (job.finished()) {
            return;
        }
        WrightsGameTestsMeasure.online(site.player, true);
        try {
            JobManager.tickPaste(site.level.getServer(), site.library, job);
            // Without a real player the chunks around the tests stand still, and so would a wright in one of them.
            for (BuildJob.Hand hand : job.hands()) {
                var flyer = hand.entityId == null ? null : site.level.getEntity(hand.entityId);
                if (flyer != null && !site.level.isPositionEntityTicking(flyer.blockPosition())) {
                    flyer.tick();
                }
            }
        } finally {
            WrightsGameTestsMeasure.online(site.player, false);
        }
    }

    /** What the job's page says, also when the job itself knows that it lacks blocks. */
    private static String reason(Site site, BuildJob job) {
        String text = site.waiting(job);
        return text.isEmpty() && job.waitKind() == BuildJob.WAIT_ITEMS ? net.minecraft.network.chat.Component.translatable("menu.wrights.why_items").getString() : text;
    }

    /** Waits for a second with this reason, and is then at work within the time of the test. */
    private static void waitsThenGoes(Site site, BuildJob job, UUID wright, String says, Runnable still, Runnable gone) {
        int[] ticks = new int[1];
        site.helper.onEachTick(() -> {
            if (ticks[0] < 20) {
                still.run();
            }
            tick(site, job);
            if (ticks[0] < 20) {
                site.check(job.crewUnits().isEmpty() && !job.finished(), "It does not wait: " + job.crewUnits());
                site.check(reason(site, job).equals(says), "Tick " + ticks[0] + " says \"" + reason(site, job) + "\"");
            }
            if (++ticks[0] == 20) {
                gone.run();
            }
        });
        site.helper.succeedWhen(() -> site.check(ticks[0] > 20 && job.crewUnits().contains(wright) && site.waiting(job).isEmpty() && site.changed(job) > 0,
                "It does not go on: " + state(site, job)));
    }

    private static String state(Site site, BuildJob job) {
        StringBuilder text = new StringBuilder("crew " + job.crewUnits().size() + ", queued " + job.queued() + ", wait " + job.waitKind() + ", done " + site.changed(job) + ", says \"" + reason(site, job) + "\", job at " + job.min() + ", player at " + site.player.position() + " in " + Ids.of(site.player.level().dimension()));
        for (BuildJob.Hand hand : job.hands()) {
            var drone = hand.entityId == null ? null : site.level.getEntity(hand.entityId);
            text.append(", wright ").append(hand.entityId).append(drone == null ? " is not in the world" : " at " + drone.position() + " removed " + drone.isRemoved() + " ticks " + drone.tickCount);
            text.append(", returning ").append(drone instanceof com.wrights.entity.DroneEntity d && d.returning());
        }
        return text.toString();
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void waitsWhileItsWrightFliesHome(GameTestHelper helper) {
        Site site = new Site(helper);
        site.name(0, "Digger");
        UUID digger = site.wright(0);
        site.choose(JobType.QUARRY, Mode.ONLY, digger);
        BuildJob one = site.quarry(0, 1);
        BuildJob[] two = new BuildJob[1];
        UUID[] flyer = new UUID[1];
        helper.onEachTick(() -> {
            if (two[0] != null) {
                tick(site, two[0]);
                return;
            }
            tick(site, one);
            if (one.hands().isEmpty() || one.hands().get(0).entityId == null || site.changed(one) == 0) {
                return;
            }
            flyer[0] = one.hands().get(0).entityId;
            JobManager.stop(site.player, one);
            site.check(WrightFlights.isReturning(digger), "It does not fly home");
            two[0] = site.dig(1, MineLaunch.TITLE_QUARRY, 1, DigMode.VOID, true);
            site.check(two[0] != null && two[0].crewUnits().isEmpty(), "It does not wait");
            site.check(site.waiting(two[0]).equals("Waiting for Digger, who is flying home"), site.waiting(two[0]));
            // At once, as a wright whose owner has left is put away, and the owner is only here while a job is ticked.
            tick(site, two[0]);
        });
        helper.succeedWhen(() -> {
            site.check(two[0] != null && two[0].crewUnits().equals(List.of(digger)) && site.changed(two[0]) > 0 && site.waiting(two[0]).isEmpty(), "It does not go on: " + (two[0] == null ? "none, " + state(site, one) : state(site, two[0])));
            site.check(flyer[0].equals(two[0].hands().get(0).entityId), "A second one flies for the same wright");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void waitsWhileItsWrightCarriesABlock(GameTestHelper helper) {
        Site site = worn(helper);
        BlockPos block = site.player.blockPosition().west(2);
        site.level.setBlockAndUpdate(block.below(), Blocks.STONE.defaultBlockState());
        site.level.setBlockAndUpdate(block, Blocks.CRAFTING_TABLE.defaultBlockState());
        WrightsGameTestsCarry.open(() -> WrightsGameTestsCarry.done(helper, com.wrights.drone.carry.CarryActions.pickUp(site.player, block)));
        BuildJob job = site.dig(0, MineLaunch.TITLE_QUARRY, 1, DigMode.VOID, true);
        waitsThenGoes(site, job, digger(site), "Waiting for Digger, who carries a block",
                () -> com.wrights.drone.carry.CarryFollow.tick(site.player),
                () -> WrightsGameTestsCarry.open(() -> WrightsGameTestsCarry.done(helper, com.wrights.drone.carry.CarryActions.drop(site.player, block.below(), net.minecraft.core.Direction.UP, 0))));
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void waitsWhileTheHangarIsOpen(GameTestHelper helper) {
        Site site = worn(helper);
        Runnable open = () -> com.wrights.drone.ManageLock.hold(site.player, com.wrights.drone.WrightportPlaces.CURIO, 0);
        open.run();
        BuildJob job = site.dig(0, MineLaunch.TITLE_QUARRY, 1, DigMode.VOID, true);
        waitsThenGoes(site, job, digger(site), "Close the hangar to let Digger go", open, () -> com.wrights.drone.ManageLock.clear(site.player));
    }

    /** The port is broken and picked up, and set down again, as a player does it. */
    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void waitsWhileThePortIsInTheBag(GameTestHelper helper) {
        Site site = new Site(helper);
        site.name(0, "Digger");
        UUID digger = site.wright(0);
        site.choose(JobType.QUARRY, Mode.ONLY, digger);
        BlockPos at = site.first.south(8);
        var state = site.level.getBlockState(at);
        ItemStack port = net.minecraft.world.level.block.Block.getDrops(state, site.level, at, site.port).get(0);
        site.level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        site.player.getInventory().setItem(20, port);
        BuildJob job = site.dig(0, MineLaunch.TITLE_QUARRY, 1, DigMode.VOID, true);
        waitsThenGoes(site, job, digger, "Place the wrightport Digger is in", () -> {
        }, () -> {
            site.player.getInventory().setItem(20, ItemStack.EMPTY);
            site.level.setBlockAndUpdate(at, state);
            state.getBlock().setPlacedBy(site.level, at, state, site.player, port);
            WrightportBlockEntity again = (WrightportBlockEntity) site.level.getBlockEntity(at);
            if (again.supplyChest() == null) {
                again.setSupplyChest(at.east(2));
            }
        });
    }

    /** A job that was begun by a wright you wear goes on only with one you wear. */
    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void waitsForAWrightYouWear(GameTestHelper helper) {
        Site site = worn(helper);
        UUID digger = digger(site);
        BuildJob job = site.quarry(0, 1);
        site.check(job != null && job.crewUnits().equals(List.of(digger)) && job.crewSource() == 1, "It is not begun by the one you wear");
        CrewRoster.setJobChoice(site.player, job.id(), new CrewChoice(Mode.ONLY, Set.of(UUID.randomUUID()), Set.of(), false));
        site.check(job.crewUnits().isEmpty() && job.queued(), "It still has its wright");
        Swarm swarm = com.wrights.drone.Wrightports.swarm(site.player);
        WrightsGameTestsCarryFollow.wear(site.player, ItemStack.EMPTY);
        site.port.setSwarm(swarm);
        CrewRoster.setJobChoice(site.player, job.id(), new CrewChoice(Mode.ONLY, Set.of(digger), Set.of(), false));
        waitsThenGoes(site, job, digger, "Put Digger in the wrightport you wear", () -> {
        }, () -> {
            site.port.setSwarm(Swarm.EMPTY);
            ItemStack port = charged();
            Swarm.write(port, swarm);
            WrightsGameTestsCarryFollow.wear(site.player, port);
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void waitsWhileThereAreNoBlocks(GameTestHelper helper) {
        Site site = new Site(helper);
        site.name(0, "Digger");
        UUID digger = site.wright(0);
        site.choose(JobType.COPY, Mode.ONLY, digger);
        List<Schematic.Entry> entries = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            site.level.setBlockAndUpdate(site.first.east(i).below(), Blocks.STONE.defaultBlockState());
            entries.add(new Schematic.Entry((short) i, (short) 0, (short) 0, Blocks.BRICKS.defaultBlockState(), false));
        }
        Schematic schematic = new Schematic(UUID.randomUUID(), 8, 1, 1, entries);
        site.library.putSchematic(schematic);
        site.check(JobManager.startBlueprintBuild(site.player, schematic.id(), site.first, 8, 1, 1, 1, true, false, false, false, true, true, true), "It did not start");
        BuildJob job = site.library.jobsFor(site.player.getUUID()).get(0);
        waitsThenGoes(site, job, digger, "Needs more blocks", () -> {
        }, () -> ((ChestBlockEntity) site.level.getBlockEntity(site.first.south(8).east(2))).setItem(0, new ItemStack(net.minecraft.world.item.Items.BRICKS, 64)));
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void waitsWhileThePlayerIsInAnotherWorld(GameTestHelper helper) {
        Site site = worn(helper);
        UUID digger = digger(site);
        // Queued at home while the hangar is open, and then the player leaves.
        com.wrights.drone.ManageLock.hold(site.player, com.wrights.drone.WrightportPlaces.CURIO, 0);
        BuildJob job = site.dig(0, MineLaunch.TITLE_QUARRY, 1, DigMode.VOID, true);
        com.wrights.drone.ManageLock.clear(site.player);
        var home = site.player.position();
        site.player.setServerLevel(site.level.getServer().getLevel(net.minecraft.world.level.Level.NETHER));
        waitsThenGoes(site, job, digger, "Go to the job's world with Digger", () -> {
        }, () -> {
            site.player.setServerLevel(site.level);
            Entities.put(site.player, home);
        });
    }

    // One port with a wright of each tier: Vector has Fortune and Tempest has Silk Touch, as at the digging station of the test world.

    private static Site five(GameTestHelper helper) {
        Site site = new Site(helper);
        Swarm swarm = Swarm.EMPTY;
        for (int tier = 1; tier <= 5; tier++) {
            ItemStack wright = WrightItem.tierStack(tier);
            if (tier == 3 || tier == 4) {
                com.wrights.drone.WrightModules.NONE.with(com.wrights.drone.ModuleSlot.MINING,
                        new ItemStack((tier == 3 ? ModItems.FORTUNE_MODULE_2 : ModItems.SILK_TOUCH_MODULE).get())).write(wright);
            }
            swarm = swarm.addWright(wright, null);
        }
        site.port.setSwarm(swarm);
        for (int i = 0; i < 5; i++) {
            site.name(i, List.of("Scout", "Ranger", "Vector", "Tempest", "Apex").get(i));
        }
        return site;
    }

    private static List<String> names(Site site, BuildJob job) {
        return job == null ? null : job.crewUnits().stream().map(id -> site.book.called(site.player.getUUID(), id)).toList();
    }

    /** Blocks of stone in a box north of the port, one box for each number. */
    private static Schematic box(Site site, int number, int x, int y, int z, String title) {
        BlockPos from = site.first.offset(number * 7, 0, 0);
        List<Schematic.Entry> entries = new ArrayList<>();
        for (int i = 0; i < x * y * z; i++) {
            BlockPos at = new BlockPos(i % x, i / (x * z), i / x % z);
            site.level.setBlockAndUpdate(from.offset(at), Blocks.STONE.defaultBlockState());
            entries.add(new Schematic.Entry((short) at.getX(), (short) at.getY(), (short) at.getZ(), Blocks.STONE.defaultBlockState(), false));
        }
        return new Schematic(UUID.randomUUID(), title, x, y, z, entries, from, from.offset(x - 1, y - 1, z - 1), Ids.of(site.level.dimension()).toString(), 0, 0, 0, true);
    }

    /** Starts it, tells who went, and stops it again. */
    private static List<String> sent(Site site, String title, DigMode mode, int x, int y, int z) {
        Schematic schematic = box(site, 0, x, y, z, title);
        site.check(JobManager.startMine(site.player, schematic, schematic.sourceMin(), true, mode, title, 0, true), "It did not start");
        BuildJob job = site.library.jobsFor(site.player.getUUID()).stream().filter(each -> schematic.id().equals(each.schematicId())).findFirst().orElseThrow();
        List<String> sent = names(site, job);
        CrewRoster.placeCrew(site.player, site.library, job, List.of());
        JobManager.stop(site.player, job);
        return sent;
    }

    private static final List<String> ORDER = List.of("Apex", "Tempest", "Vector", "Ranger", "Scout");

    /** Everyone may go: the best one first, and then so many of the next ones as make it finish sooner. */
    @GameTest(template = "test_empty")
    public static void theBestGoFirst(GameTestHelper helper) {
        Site site = five(helper);
        List<String> wrong = new ArrayList<>();
        for (String title : List.of(MineLaunch.TITLE_QUARRY, MineLaunch.TITLE_STAIRS, "Mine - Ores")) {
            for (int[] size : new int[][] {{1, 1, 1}, {3, 3, 1}, {1, 3, 3}, {3, 1, 3}, {5, 2, 5}, {5, 5, 1}, {3, 5, 2}, {6, 4, 6}}) {
                for (DigMode mode : DigMode.values()) {
                    List<String> sent = sent(site, title, mode, size[0], size[1], size[2]);
                    boolean small = size[0] * size[1] * size[2] <= 9;
                    boolean right = mode == DigMode.FORTUNE ? sent.equals(List.of("Vector")) : mode == DigMode.SILK ? sent.equals(List.of("Tempest"))
                            : small ? sent.equals(List.of("Apex")) : (sent.size() > 1 || size[2] == 2) && sent.equals(ORDER.subList(0, sent.size()));
                    if (!right) {
                        wrong.add(title + " " + size[0] + "x" + size[1] + "x" + size[2] + " " + mode + ": " + sent);
                    }
                }
            }
        }
        helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theNextBestGoesWhenTheBestIsBusy(GameTestHelper helper) {
        Site site = five(helper);
        site.choose(JobType.QUARRY, Mode.ONLY, site.wright(4));
        site.check(names(site, site.dig(1, "Mine - Quarry", 0, DigMode.KEEP, true)).equals(List.of("Apex")), "Apex did not start");
        site.choose(JobType.QUARRY, Mode.EVERYONE);
        site.check(sent(site, MineLaunch.TITLE_QUARRY, DigMode.KEEP, 3, 3, 1).equals(List.of("Tempest")), "Not Tempest");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theChosenStillGoFirst(GameTestHelper helper) {
        Site site = five(helper);
        site.choose(JobType.QUARRY, Mode.FIRST, site.wright(0), site.wright(1));
        site.check(sent(site, MineLaunch.TITLE_QUARRY, DigMode.KEEP, 1, 1, 1).equals(List.of("Ranger")), "The best of the chosen is not first: " + sent(site, MineLaunch.TITLE_QUARRY, DigMode.KEEP, 1, 1, 1));
        List<String> big = sent(site, MineLaunch.TITLE_QUARRY, DigMode.KEEP, 6, 4, 6);
        site.check(big.size() > 2 && big.subList(0, 3).equals(List.of("Ranger", "Scout", "Apex")), "Big job: " + big + ", " + site.library.jobsNear(site.level.dimension(), site.first, site.first.offset(6, 4, 6)).size() + " jobs there");
        site.choose(JobType.QUARRY, Mode.ONLY, site.wright(1));
        site.check(sent(site, MineLaunch.TITLE_QUARRY, DigMode.KEEP, 5, 2, 5).equals(List.of("Ranger")), "Others went too");
        helper.succeed();
    }

    /** For building too: the player's own choice first, and among the chosen ones the highest tier, also when they live in two ports. */
    @GameTest(template = "test_empty")
    public static void theBestOfTheChosenBuildFirst(GameTestHelper helper) {
        for (Mode mode : List.of(Mode.FIRST, Mode.ONLY)) {
            for (int side : new int[] {3, 12}) {
                // A place of its own each time, as the wrights of the one before are still on their way home.
                Site site = five(helper);
                WrightportBlockEntity other = site.second();
                other.setSwarm(Swarm.EMPTY.addWright(WrightItem.tierStack(4), null).withName(0, "Far Tempest"));
                CrewBook.look(site.player);
                for (BlockPos chest : List.of(site.first.south(8).west(6), site.first.south(8).east(2))) {
                    ((ChestBlockEntity) site.level.getBlockEntity(chest)).setItem(0, new ItemStack(net.minecraft.world.item.Items.STONE, 64));
                }
                for (JobType type : List.of(JobType.BUILD, JobType.QUARRY)) {
                    site.choose(type, mode, site.wright(0), site.wright(2), other.swarm().units().getFirst().id());
                }
                List<String> small = sent(site, MineLaunch.TITLE_QUARRY, DigMode.KEEP, 1, 1, 1);
                site.check(small.equals(List.of("Far Tempest")), mode + ", a small dig: " + small);
                BlockPos floor = site.first.north(4);
                site.check(ShapeJobs.startShapeBuild(site.player, floor, floor.offset(side - 1, 0, side - 1), floor.offset(side / 2, 0, side / 2), com.wrights.blueprint.Shapes.Kind.BOX.ordinal(),
                        side, 1, side, 0, 0, 0, false, false, "minecraft:stone", 0, 0, 0L, com.wrights.blueprint.ShapeSupply.CHEST_FIRST_ORDER, false), "The shape did not start");
                BuildJob job = site.library.jobsFor(site.player.getUUID()).stream().filter(each -> !each.finished()).findFirst().orElseThrow();
                List<String> sent = names(site, job);
                List<String> order = mode == Mode.ONLY ? List.of("Far Tempest", "Vector", "Scout") : List.of("Far Tempest", "Vector", "Scout", "Apex", "Tempest", "Ranger");
                site.check(side == 3 ? sent.equals(order.subList(0, 1)) : sent.size() > 1 && sent.size() <= order.size() && sent.equals(order.subList(0, sent.size())), mode + ", shape " + side + ": " + sent);
                CrewRoster.placeCrew(site.player, site.library, job, List.of());
                JobManager.stop(site.player, job);
            }
        }
        helper.succeed();
    }

    /** A paused job goes on with its own wright. When that one is gone, the rule for a new job holds: the chosen first, then the best. */
    @GameTest(template = "test_empty")
    public static void aPausedJobGoesOnWithTheChosenAndThenTheBest(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        for (int round = 0; round < 4; round++) {
            Site site = five(helper);
            WrightportBlockEntity other = site.second();
            other.setSwarm(Swarm.EMPTY.addWright(WrightItem.tierStack(1), null).withName(0, "Far Scout"));
            CrewBook.look(site.player);
            BuildJob job = site.dig(0, MineLaunch.TITLE_QUARRY, 1, DigMode.VOID, true);
            site.check(names(site, job).equals(List.of("Apex")), "First: " + names(site, job));
            job.setPaused(true);
            if (round == 1) {
                site.choose(JobType.QUARRY, Mode.FIRST, site.wright(0), site.wright(1));
            } else if (round == 2) {
                site.choose(JobType.QUARRY, Mode.FIRST, other.swarm().units().getFirst().id());
            }
            if (round < 3) {
                site.port.setSwarm(site.port.swarm().without(Set.of(site.wright(4))));
            }
            String expected = List.of("Tempest", "Ranger", "Far Scout", "Apex").get(round);
            boolean on = CrewRoster.restorePausedCrew(site.player, site.library, job);
            if (!on || !names(site, job).equals(List.of(expected))) {
                wrong.add(expected + " should go, and not " + names(site, job));
            }
            CrewRoster.placeCrew(site.player, site.library, job, List.of());
            JobManager.stop(site.player, job);
        }
        helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theBestBuildFirst(GameTestHelper helper) {
        for (int side : new int[] {3, 12}) {
            Site site = five(helper);
            ((ChestBlockEntity) site.level.getBlockEntity(site.first.south(8).east(2))).setItem(0, new ItemStack(net.minecraft.world.item.Items.STONE, 64));
            Schematic wall = box(site, 0, side, 3, side == 3 ? 1 : 3, "Wall");
            site.library.putSchematic(wall);
            site.check(JobManager.startBlueprintBuild(site.player, wall.id(), site.first.north(4), side, 3, side == 3 ? 1 : 3), "The copy did not start");
            rightCrew(site, "copy " + side, side == 3);
            site = five(helper);
            ((ChestBlockEntity) site.level.getBlockEntity(site.first.south(8).east(2))).setItem(0, new ItemStack(net.minecraft.world.item.Items.STONE, 64));
            BlockPos floor = site.first.north(4);
            site.check(ShapeJobs.startShapeBuild(site.player, floor, floor.offset(side - 1, 0, side - 1), floor.offset(side / 2, 0, side / 2), com.wrights.blueprint.Shapes.Kind.BOX.ordinal(),
                    side, 1, side, 0, 0, 0, false, false, "minecraft:stone", 0, 0, 0L, com.wrights.blueprint.ShapeSupply.CHEST_FIRST_ORDER, false), "The shape did not start");
            rightCrew(site, "shape " + side, side == 3);
        }
        helper.succeed();
    }

    private static void rightCrew(Site site, String what, boolean small) {
        BuildJob job = site.library.jobsFor(site.player.getUUID()).stream().filter(each -> !each.finished()).findFirst().orElseThrow();
        List<String> sent = names(site, job);
        site.check(small ? sent.equals(List.of("Apex")) : sent.size() > 1 && sent.equals(ORDER.subList(0, sent.size())), what + ": " + sent);
        CrewRoster.placeCrew(site.player, site.library, job, List.of());
        JobManager.stop(site.player, job);
    }

    /** The job of 25 December: only Apex may go, the job digs with Fortune, and Apex has no Fortune Module. */
    @GameTest(template = "test_empty")
    public static void onlyApexOnAFortuneJob(GameTestHelper helper) {
        Site site = five(helper);
        site.choose(JobType.QUARRY, Mode.ONLY, site.wright(4));
        site.check(sent(site, MineLaunch.TITLE_QUARRY, DigMode.KEEP, 3, 5, 2).equals(List.of("Apex")), "It does not go without Fortune");
        Schematic coal = box(site, 0, 3, 5, 2, MineLaunch.TITLE_QUARRY);
        site.check(JobManager.startMine(site.player, coal, coal.sourceMin(), true, DigMode.FORTUNE, MineLaunch.TITLE_QUARRY, 0, true), "It did not start");
        BuildJob job = site.library.jobsFor(site.player.getUUID()).stream().filter(each -> coal.id().equals(each.schematicId())).findFirst().orElseThrow();
        site.check(job.queued() && job.crewUnits().isEmpty(), "Someone went: " + names(site, job));
        site.says(job, "Put a Fortune Module in Apex");
        site.port.setSwarm(site.port.swarm().withModules(4, com.wrights.drone.WrightModules.NONE.with(com.wrights.drone.ModuleSlot.MINING, new ItemStack(ModItems.FORTUNE_MODULE_3.get()))));
        CrewRoster.topUpQueued(site.player, site.library, job);
        site.check(names(site, job).equals(List.of("Apex")), "It does not go with the module: " + names(site, job));
        helper.succeed();
    }

    /** The best one was busy when the job began. It comes when it is free, and nobody is sent home for it. */
    @GameTest(template = "test_empty")
    public static void theBestJoinsLater(GameTestHelper helper) {
        Site site = five(helper);
        site.choose(JobType.QUARRY, Mode.ONLY, site.wright(3), site.wright(4));
        BuildJob first = site.dig(1, MineLaunch.TITLE_QUARRY, 0, DigMode.KEEP, true);
        site.choose(JobType.QUARRY, Mode.EVERYONE);
        Schematic big = box(site, 0, 12, 3, 6, MineLaunch.TITLE_QUARRY);
        site.check(JobManager.startMine(site.player, big, big.sourceMin(), true, DigMode.KEEP, MineLaunch.TITLE_QUARRY, 0, false), "It did not start");
        BuildJob job = site.library.jobsFor(site.player.getUUID()).stream().filter(each -> big.id().equals(each.schematicId())).findFirst().orElseThrow();
        List<String> before = names(site, job);
        site.check(before.equals(List.of("Vector", "Ranger", "Scout")), "First: " + before);
        CrewRoster.placeCrew(site.player, site.library, first, List.of());
        JobManager.stop(site.player, first);
        helper.succeedWhen(() -> {
            CrewRoster.joinRunning(site.player, site.library, job);
            site.check(names(site, job).containsAll(List.of("Vector", "Ranger", "Scout", "Apex")), "Now: " + names(site, job));
        });
    }

    /** A number the player gave on the job's page holds, also when fewer would do. */
    @GameTest(template = "test_empty")
    public static void theNumberFromThePlayerHolds(GameTestHelper helper) {
        Site site = five(helper);
        BuildJob job = site.dig(1, MineLaunch.TITLE_QUARRY, 1, DigMode.KEEP, true);
        site.check(names(site, job).equals(List.of("Apex")), "First: " + names(site, job));
        CrewRoster.setJobQuota(site.player, job.id(), 3);
        site.check(names(site, job).equals(List.of("Apex", "Tempest", "Vector")), "Three: " + names(site, job));
        CrewRoster.setJobQuota(site.player, job.id(), 1);
        site.check(names(site, job).equals(List.of("Apex")), "One: " + names(site, job));
        CrewRoster.setJobQuota(site.player, job.id(), 2);
        var registries = site.level.registryAccess();
        BuildJob again = BuildJob.load(job.save(registries), registries.lookupOrThrow(net.minecraft.core.registries.Registries.BLOCK), registries);
        site.check(again.crewFixed() && again.crewQuota() == 2, "The number is forgotten");
        helper.succeed();
    }

    /** A job on its way, whose wrights go away and come back. It waits, says why, and goes on by itself. */
    private static void comesBack(GameTestHelper helper, boolean build, java.util.function.Consumer<Site> away, java.util.function.Consumer<Site> back) {
        Site site = new Site(helper);
        Swarm one = Swarm.EMPTY.addWright(WrightItem.tierStack(1), null);
        site.port.setSwarm(one);
        site.name(0, "Digger");
        UUID digger = site.wright(0);
        BuildJob[] job = new BuildJob[1];
        if (build) {
            ((ChestBlockEntity) site.level.getBlockEntity(site.first.south(8).east(2))).setItem(0, new ItemStack(net.minecraft.world.item.Items.STONE, 64));
            List<Schematic.Entry> entries = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                site.level.setBlockAndUpdate(site.first.offset(i, -1, 0), Blocks.STONE.defaultBlockState());
                entries.add(new Schematic.Entry((short) i, (short) 0, (short) 0, Blocks.STONE.defaultBlockState(), false));
            }
            job[0] = BuildJob.paste(site.player.getUUID(), site.player.getUUID(), site.level.dimension(), site.first, UUID.randomUUID(), 8);
            Schematic schematic = new Schematic(job[0].schematicId(), "Row", 8, 1, 1, entries, site.first, site.first.east(7), Ids.of(site.level.dimension()).toString(), 0, 0, 0, false);
            site.library.putSchematic(schematic);
            job[0].setSupply(site.first.south(8).east(2), site.level.dimension());
            job[0].setQueued(true);
            job[0].setCrewQuota(1);
            site.library.addJob(job[0]);
        } else {
            job[0] = site.dig(0, MineLaunch.TITLE_QUARRY, 0, DigMode.VOID, true);
        }
        int[] ticks = {0, 0};
        helper.onEachTick(() -> {
            tick(site, job[0]);
            if (ticks[0] == 0) {
                if (site.changed(job[0]) > 0 && !job[0].finished()) {
                    away.accept(site);
                    ticks[0] = 1;
                }
                return;
            }
            ticks[0]++;
            if (ticks[0] == 30) {
                site.check(!job[0].paused() && job[0].queued() && job[0].crewUnits().isEmpty(), "It does not wait in line: paused " + job[0].paused() + ", " + state(site, job[0]));
                site.check(!site.waiting(job[0]).isEmpty(), "It does not say why it waits");
                ticks[1] = site.changed(job[0]);
                // The server is started again in between.
                var registries = site.level.registryAccess();
                BuildJob loaded = BuildJob.load(job[0].save(registries), registries.lookupOrThrow(net.minecraft.core.registries.Registries.BLOCK), registries);
                Schematic schematic = site.library.schematic(job[0].schematicId()).orElseThrow();
                site.library.removeJob(job[0]);
                site.library.putSchematic(schematic);
                site.library.addJob(loaded);
                job[0] = loaded;
                back.accept(site);
            }
        });
        helper.succeedWhen(() -> site.check(ticks[0] > 30 && (job[0].finished() || site.changed(job[0]) > ticks[1] && job[0].crewUnits().contains(digger)), "It does not go on: " + ticks[0] + ", " + state(site, job[0])));
    }

    private static void takeOut(GameTestHelper helper, boolean build) {
        Swarm[] kept = new Swarm[1];
        comesBack(helper, build, site -> {
            kept[0] = site.port.swarm();
            site.port.setSwarm(Swarm.EMPTY);
        }, site -> site.port.setSwarm(kept[0]));
    }

    @GameTest(template = "test_empty", timeoutTicks = 800)
    public static void aDigWaitsForAWrightThatWasTakenOut(GameTestHelper helper) {
        takeOut(helper, false);
    }

    @GameTest(template = "test_empty", timeoutTicks = 800)
    public static void aBuildWaitsForAWrightThatWasTakenOut(GameTestHelper helper) {
        takeOut(helper, true);
    }

    /** Taken to pieces on the bench and put back with a better part. */
    @GameTest(template = "test_empty", timeoutTicks = 800)
    public static void aDigWaitsWhileItsWrightIsUpgraded(GameTestHelper helper) {
        Swarm[] kept = new Swarm[1];
        comesBack(helper, false, site -> {
            kept[0] = site.port.swarm();
            site.port.setSwarm(Swarm.EMPTY);
        }, site -> site.port.setSwarm(kept[0].withParts(0, new com.wrights.drone.Loadout(3, 3, 3))));
    }

    @GameTest(template = "test_empty", timeoutTicks = 800)
    public static void aDigWaitsForAPortThatWasBroken(GameTestHelper helper) {
        ItemStack[] port = new ItemStack[1];
        Swarm[] kept = new Swarm[1];
        var state = ModBlocks.WRIGHTPORT.get().defaultBlockState();
        comesBack(helper, false, site -> {
            BlockPos at = site.first.south(8);
            kept[0] = site.port.swarm();
            port[0] = net.minecraft.world.level.block.Block.getDrops(site.level.getBlockState(at), site.level, at, site.port).get(0);
            site.level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        }, site -> {
            BlockPos at = site.first.south(8);
            site.level.setBlockAndUpdate(at, state);
            state.getBlock().setPlacedBy(site.level, at, state, site.player, port[0]);
            // A wright that was out when its port broke comes down as an item, and the player puts it back in.
            ((WrightportBlockEntity) site.level.getBlockEntity(at)).setSwarm(kept[0]);
            WrightportBlockEntity again = (WrightportBlockEntity) site.level.getBlockEntity(at);
            if (again.supplyChest() == null) {
                again.setSupplyChest(at.east(2));
            }
        });
    }

    /** Jobs the game paused in an older version go on. Those the player paused, or took the last wright from, stay. */
    @GameTest(template = "test_empty")
    public static void onlyThePlayerPauses(GameTestHelper helper) {
        Site site = new Site(helper);
        var registries = site.level.registryAccess();
        BuildJob job = site.quarry(0, 1);
        for (int[] each : new int[][] {{BuildJob.HOLD_NO_WRIGHTS, 1, 0}, {BuildJob.HOLD_PORT_RANGE, 1, 0}, {BuildJob.HOLD_NO_WRIGHTS, 0, 1}, {BuildJob.HOLD_MANUAL, 1, 1}}) {
            job.noteHold(each[0], null);
            job.setCrewQuota(each[1]);
            job.setPaused(true);
            job.setQueued(false);
            BuildJob loaded = BuildJob.load(job.save(registries), registries.lookupOrThrow(net.minecraft.core.registries.Registries.BLOCK), registries);
            site.check(loaded.paused() == (each[2] == 1) && loaded.queued() == (each[2] == 0), "Hold " + each[0] + " with " + each[1] + ": paused " + loaded.paused());
        }
        helper.succeed();
    }

    /** Resume all lets go on what is paused and the player's own, and touches nothing else. */
    @GameTest(template = "test_empty")
    public static void resumeAllTakesOnlyThePaused(GameTestHelper helper) {
        Site site = new Site(helper);
        BuildJob runs = site.quarry(0, 1);
        BuildJob one = site.quarry(1, 1);
        BuildJob two = site.quarry(2, 1);
        BuildJob done = site.quarry(3, 1);
        JobManager.stop(site.player, done);
        Site other = new Site(helper);
        BuildJob theirs = other.quarry(0, 1);
        theirs.setPaused(true);
        JobManager.control(site.player, one.id(), com.wrights.network.BlueprintPayloads.JobControl.PAUSE);
        JobManager.control(site.player, two.id(), com.wrights.network.BlueprintPayloads.JobControl.PAUSE);
        // It waits for items, and that does not go away.
        runs.setWaitKind(BuildJob.WAIT_ITEMS);
        site.check(one.paused() && two.paused() && !runs.paused(), "Not paused");
        site.check(JobManager.resumeAll(site.player, site.library) == 2, "Another number of jobs went on");
        site.check(!one.paused() && !two.paused() && one.hold() == BuildJob.HOLD_NONE, "Still paused");
        site.check(runs.waitKind() == BuildJob.WAIT_ITEMS && done.finished() && theirs.paused(), "It changed another job");
        site.check(JobManager.resumeAll(site.player, site.library) == 0, "Something went on twice");
        JobManager.control(site.player, net.minecraft.Util.NIL_UUID, com.wrights.network.BlueprintPayloads.JobControl.PAUSE_ALL);
        site.check(runs.paused() && one.paused() && two.paused() && done.finished(), "Pause all did not pause all");
        // Without its controller nothing goes on.
        site.player.getInventory().clearContent();
        JobManager.control(site.player, net.minecraft.Util.NIL_UUID, com.wrights.network.BlueprintPayloads.JobControl.RESUME_ALL);
        site.check(runs.paused() && one.paused(), "Resumed without a controller");
        helper.succeed();
    }

    /** A wright that ends one job flies on to the next only when it may go there and has what that job needs. */
    @GameTest(template = "test_empty")
    public static void onlyThoseWhoMayFlyOnToTheNextJob(GameTestHelper helper) {
        Site site = new Site(helper);
        List<UUID> units = List.of(site.wright(0), site.wright(1));
        List<BlockPos> homes = List.of(site.port.getBlockPos(), site.port.getBlockPos());
        BuildJob one = site.quarry(0, 1);
        CrewRoster.setJobChoice(site.player, one.id(), new CrewChoice(Mode.ONLY, Set.of(site.wright(3)), Set.of(), false));
        CrewRoster.placeCrew(site.player, site.library, one, List.of());
        site.check(CrewRoster.handOver(site.player, site.library, one, units, homes, null, 4).isEmpty(), "One that was not chosen flies on");
        CrewRoster.setJobChoice(site.player, one.id(), new CrewChoice(Mode.ONLY, Set.of(site.wright(1)), Set.of(), false));
        CrewRoster.placeCrew(site.player, site.library, one, List.of());
        site.check(CrewRoster.handOver(site.player, site.library, one, units, homes, null, 4).equals(List.of(site.wright(1))), "The chosen one does not fly on");
        BuildJob fortune = site.dig(2, MineLaunch.TITLE_QUARRY, 0, DigMode.FORTUNE, true);
        site.check(fortune != null && CrewRoster.handOver(site.player, site.library, fortune, units, homes, null, 4).isEmpty(), "One without Fortune flies on");
        helper.succeed();
    }
}
