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
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;

/** Who goes to which job, by the player's own choice. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsCrew {
    private WrightsGameTestsCrew() {
    }

    /** A port with four wrights, and rows of stone to dig beside it. */
    private static final class Site {
        private static final int LONG = 40;
        private static int sites;
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final ServerPlayer player;
        private final BlockPos first;
        private final WrightportBlockEntity port;
        private final SchematicLibrary library;
        private final CrewBook book;

        Site(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            library = SchematicLibrary.get(level.getServer());
            book = CrewBook.get(level.getServer());
            player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "Boss"));
            // Each at its own height, as the rows reach into the places of the tests beside it.
            first = helper.absolutePos(new BlockPos(0, 50 + 3 * (sites++ % 60), 0));
            player.moveTo(first.getX() + 0.5, first.getY(), first.getZ() + 6.5);
            player.getInventory().items.set(player.getInventory().selected, new ItemStack(ModItems.CONTROLLER.get()));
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

        UUID wright(int index) {
            return port.swarm().units().get(index).id();
        }

        void choose(JobType type, Mode mode, UUID... chosen) {
            book.choose(player.getUUID(), type, new CrewChoice(mode, Set.of(chosen), Set.of(), false));
        }

        /** Another port of the same player, ready with a chest and two wrights. */
        WrightportBlockEntity second() {
            BlockPos at = first.south(8).west(4);
            level.setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
            level.setBlockAndUpdate(at.west(2), Blocks.CHEST.defaultBlockState());
            WrightportBlockEntity other = (WrightportBlockEntity) level.getBlockEntity(at);
            other.assignOwner(player.getUUID(), "Boss");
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
            Schematic schematic = new Schematic(UUID.randomUUID(), title, LONG, 1, 1, entries, from, from.east(LONG - 1), level.dimension().location().toString(), 0, 0, 0, true);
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
        tag.getList("players", 10).getCompound(0).getCompound("jobs").put("later", choice.save());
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
                site.player.moveTo(site.first.getX() + 5000, site.first.getY(), site.first.getZ());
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

    /** Without power a wright does take the job, and then the job says that it needs energy. */
    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void aWrightWithoutPowerIsTold(GameTestHelper helper) {
        Site site = new Site(helper);
        site.port.consumeEnergy(site.port.energyStored());
        site.name(0, "Digger");
        site.choose(JobType.QUARRY, Mode.ONLY, site.wright(0));
        BuildJob job = site.dig(0, MineLaunch.TITLE_QUARRY, 1, DigMode.VOID, true);
        helper.onEachTick(() -> {
            WrightsGameTestsMeasure.online(site.player, true);
            try {
                JobManager.tickPaste(site.level.getServer(), site.library, job);
            } finally {
                WrightsGameTestsMeasure.online(site.player, false);
            }
        });
        helper.succeedWhen(() -> site.check(job.waitKind() == BuildJob.WAIT_ENERGY && site.waiting(job).isEmpty(), "Waits for " + job.waitKind() + ", \"" + site.waiting(job) + "\""));
    }

    /** Also when everyone may go: the queue tells what each job waits for. */
    @GameTest(template = "test_empty")
    public static void aJobForEveryoneSaysWhyToo(GameTestHelper helper) {
        Site site = new Site(helper);
        BuildJob busy = site.dig(9, MineLaunch.TITLE_STAIRS, 4);
        site.check(busy.crewUnits().size() == 4, "Not all are busy");
        site.says(site.dig(0, MineLaunch.TITLE_QUARRY, 1, DigMode.VOID, true), "free wright");
        site.says(site.dig(9, MineLaunch.TITLE_QUARRY, 1, DigMode.VOID, true), "other build");
        CrewRoster.placeCrew(site.player, site.library, busy, List.of());
        JobManager.stop(site.player, busy);
        site.port.setSupplyChest(null);
        site.name(0, "Digger");
        site.says(site.dig(1, MineLaunch.TITLE_QUARRY, 1, DigMode.VOID, true), "chest");
        helper.succeed();
    }
}
