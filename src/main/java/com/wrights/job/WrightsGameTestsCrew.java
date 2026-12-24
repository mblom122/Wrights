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
            first = helper.absolutePos(new BlockPos(0, 50, 0));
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

        BuildJob dig(int row, String title, int drones) {
            List<Schematic.Entry> entries = new ArrayList<>();
            BlockPos from = first.north(row * 3);
            for (int i = 0; i < LONG; i++) {
                level.setBlockAndUpdate(from.east(i), Blocks.STONE.defaultBlockState());
                entries.add(new Schematic.Entry((short) i, (short) 0, (short) 0, Blocks.STONE.defaultBlockState(), false));
            }
            Schematic schematic = new Schematic(UUID.randomUUID(), title, LONG, 1, 1, entries, from, from.east(LONG - 1), level.dimension().location().toString(), 0, 0, 0, true);
            if (!JobManager.startMine(player, schematic, from, true, DigMode.VOID, title, drones)) {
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
}
