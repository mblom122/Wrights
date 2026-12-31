package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.MineLaunch;
import com.wrights.dig.DigMode;
import com.wrights.drone.Swarm;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.platform.Entities;

/** Jobs of two players at the same place, when both wait in line. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsOverlap {
    private static final int LONG = 6;
    private static int sites;

    private WrightsGameTestsOverlap() {
    }

    /** A player with a port near the shared place. Its wrights come when they are let in. */
    private static final class Side {
        final ServerPlayer player;
        final WrightportBlockEntity port;

        Side(ServerLevel level, BlockPos at, String name) {
            player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), name));
            Entities.put(player, at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
            Players.items(player.getInventory()).set(Players.slot(player.getInventory()), new ItemStack(ModItems.CONTROLLER.get()));
            level.setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
            level.setBlockAndUpdate(at.east(), Blocks.CHEST.defaultBlockState());
            port = (WrightportBlockEntity) level.getBlockEntity(at);
            port.assignOwner(player.getUUID(), name);
            port.setSupplyChest(at.east());
            port.refundEnergy(200_000);
        }

        void wrights() {
            port.setSwarm(Swarm.EMPTY.addWright(WrightItem.tierStack(1), null).addWright(WrightItem.tierStack(1), null));
        }
    }

    private static BlockPos place(GameTestHelper helper) {
        BlockPos place = helper.absolutePos(new BlockPos(0, 50 + 5 * (sites++ % 20), 0));
        for (int i = 0; i < LONG; i++) {
            helper.getLevel().setBlockAndUpdate(place.east(i), Blocks.STONE.defaultBlockState());
        }
        return place;
    }

    private static BuildJob dig(ServerPlayer player, BlockPos from) {
        ServerLevel level = Players.level(player);
        List<Schematic.Entry> entries = new ArrayList<>();
        for (int i = 0; i < LONG; i++) {
            entries.add(new Schematic.Entry((short) i, (short) 0, (short) 0, Blocks.STONE.defaultBlockState(), false));
        }
        Schematic schematic = new Schematic(UUID.randomUUID(), MineLaunch.TITLE_QUARRY, LONG, 1, 1, entries, from, from.east(LONG - 1), Ids.of(level.dimension()).toString(), 0, 0, 0, true);
        JobManager.startMine(player, schematic, from, true, DigMode.VOID, MineLaunch.TITLE_QUARRY, 1, true);
        return SchematicLibrary.get(level.getServer()).jobsFor(player.getUUID()).stream().filter(job -> schematic.id().equals(job.schematicId())).findFirst().orElse(null);
    }

    private static String waiting(Side side, SchematicLibrary library, BuildJob job) {
        var text = CrewRoster.waitingText(side.player, library, job);
        return text == null ? "" : text.getString();
    }

    /** The first to get a wright digs, the other says what it waits for, and goes when the first is over. */
    @GameTest(template = "test_empty")
    public static void twoInLineDoNotWaitForEachOther(GameTestHelper helper) {
        BlockPos place = place(helper);
        Side one = new Side(helper.getLevel(), place.south(4), "One");
        Side two = new Side(helper.getLevel(), place.south(7), "Two");
        SchematicLibrary library = SchematicLibrary.get(helper.getLevel().getServer());
        BuildJob first = dig(one.player, place);
        BuildJob second = dig(two.player, place);
        helper.assertTrue(first != null && second != null && first.queued() && second.queued(), "They are not in line");
        one.wrights();
        two.wrights();
        CrewRoster.topUpQueued(one.player, library, first);
        helper.assertTrue(first.crewUnits().size() == 1, "Nobody goes on the first: " + waiting(one, library, first));
        CrewRoster.topUpQueued(two.player, library, second);
        helper.assertTrue(second.crewUnits().isEmpty(), "Both dig the same place at once");
        helper.assertTrue(waiting(two, library, second).equals("Waits for another job at the same place"), "It says \"" + waiting(two, library, second) + "\"");
        JobManager.stop(one.player, first);
        CrewRoster.topUpQueued(two.player, library, second);
        helper.assertTrue(second.crewUnits().size() == 1, "The second does not go on: " + waiting(two, library, second));
        JobManager.stop(two.player, second);
        helper.succeed();
    }

    /** The same for a build in the place another player wants to dig. */
    @GameTest(template = "test_empty")
    public static void aBuildAndADigInLineDoNotWaitForEachOther(GameTestHelper helper) {
        BlockPos place = place(helper);
        Side one = new Side(helper.getLevel(), place.south(4), "One");
        Side two = new Side(helper.getLevel(), place.south(7), "Two");
        SchematicLibrary library = SchematicLibrary.get(helper.getLevel().getServer());
        BuildJob build = BuildJob.shape(two.player.getUUID(), UUID.randomUUID(), helper.getLevel().dimension(), place, place.east(LONG - 1));
        build.setQueued(true);
        library.addJob(build);
        BuildJob dig = dig(one.player, place);
        helper.assertTrue(dig != null && dig.queued(), "It is not in line");
        helper.assertTrue(!JobManager.areaBlocksStart(library, dig) && !JobManager.areaBlocksStart(library, build), "They wait for each other");
        one.wrights();
        CrewRoster.topUpQueued(one.player, library, dig);
        helper.assertTrue(dig.crewUnits().size() == 1, "Nobody digs: " + waiting(one, library, dig));
        helper.assertTrue(JobManager.areaBlocksStart(library, build), "The build starts where somebody digs");
        JobManager.stop(one.player, dig);
        helper.assertTrue(!JobManager.areaBlocksStart(library, build), "The build does not go on");
        library.removeJob(build);
        helper.succeed();
    }
}
