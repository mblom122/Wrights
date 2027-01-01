package com.wrights.job;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.schematic.SchematicLibrary;

/** What a player is told who asks for wrights while they fly home from the last job. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsHomeward {
    private static final String BUSY = "No available wrights for this job";

    private WrightsGameTestsHomeward() {
    }

    private static final class Listener extends FakePlayer {
        private String told = "";

        Listener(GameTestHelper helper, BlockPos at) {
            super(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Listener"));
            setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        }

        @Override
        //? if >=26.1 {
        /*public void sendSystemMessage(Component message, boolean bar) {
        *///?} else {
        public void displayClientMessage(Component message, boolean bar) {
        //?}
            told = message.getString();
        }
    }

    /** What the player is told when they undo a finished job now, or nothing when somebody goes. */
    private static String undo(Listener player, SchematicLibrary library, BlockPos target) {
        player.told = "";
        return CrewRoster.assignUndoCrew(player, library, finished(player, target)) ? "" : player.told;
    }

    private static BuildJob finished(Listener player, BlockPos target) {
        var level = player.level();
        var job = BuildJob.shape(player.getUUID(), UUID.randomUUID(), level.dimension(), target, target);
        job.recordPlaced((short) 0, (short) 0, (short) 0, Blocks.GLASS.defaultBlockState(), true);
        job.markFinished(1, false);
        return job;
    }

    @GameTest(template = "test_empty")
    public static void undoSaysWhenTheWrightsAreOnTheirWayHome(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos home = helper.absolutePos(new BlockPos(1, 1, 1));
        var player = new Listener(helper, home);
        level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        var port = (WrightportBlockEntity) level.getBlockEntity(home);
        port.assignOwner(player.getUUID(), "Owner");
        port.setSwarm(Swarm.EMPTY.addUnit(Loadout.SCOUT, "One").addUnit(Loadout.SCOUT, "Two"));
        List<UUID> wrights = port.swarm().units().stream().map(Swarm.Unit::id).toList();
        var library = SchematicLibrary.get(level.getServer());
        BuildJob other = BuildJob.shape(player.getUUID(), UUID.randomUUID(), level.dimension(), home.east(2), home.east(2));
        try {
            WrightFlights.holdReturn(wrights.get(0));
            WrightFlights.holdReturn(wrights.get(1));
            says(helper, "Wrights are on their way home", undo(player, library, home.east()));

            // One works on something else, so only the other is soon free.
            WrightFlights.releaseReturn(wrights.get(1));
            other.setCrew(List.of(1), 1, 1, 1);
            other.setCrewUnits(List.of(wrights.get(1)));
            library.addJob(other);
            says(helper, "A wright is on its way home", undo(player, library, home.east()));

            // One that flies home and already has its next job is not soon free.
            other.setCrew(List.of(1, 1), 1, 1, 1);
            other.setCrewUnits(wrights);
            says(helper, BUSY, undo(player, library, home.east()));

            library.removeJob(other);
            WrightFlights.releaseReturn(wrights.get(0));
            says(helper, "", undo(player, library, home.east()));
        } finally {
            library.removeJob(other);
            wrights.forEach(WrightFlights::releaseReturn);
        }
        helper.succeed();
    }

    /** A build that the one on its way home may not work on does not promise it. */
    @GameTest(template = "test_empty")
    public static void aBuildSpeaksOnlyOfThoseThatMayGo(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos home = helper.absolutePos(new BlockPos(1, 1, 1));
        var player = new Listener(helper, home);
        level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        var port = (WrightportBlockEntity) level.getBlockEntity(home);
        port.assignOwner(player.getUUID(), "Owner");
        port.setSwarm(Swarm.EMPTY.addUnit(Loadout.SCOUT, "One"));
        UUID wright = port.swarm().units().getFirst().id();
        BuildJob job = BuildJob.shape(player.getUUID(), UUID.randomUUID(), level.dimension(), home.east(), home.east());
        try {
            WrightFlights.holdReturn(wright);
            CrewRoster.tellNoCrew(player, job, false);
            says(helper, "A wright is on its way home", player.told);
            job.setCrewChoice(com.wrights.crew.CrewChoice.EVERYONE.without(java.util.Set.of(wright)));
            CrewRoster.tellNoCrew(player, job, false);
            helper.assertTrue(!player.told.contains("way home"), "It promises one that may not go: " + player.told);
        } finally {
            WrightFlights.releaseReturn(wright);
        }
        helper.succeed();
    }

    private static void says(GameTestHelper helper, String wanted, String told) {
        helper.assertTrue(told.equals(wanted), "Said \"" + told + "\" and not \"" + wanted + "\"");
    }
}
