package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.BlueprintActions;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.drone.DockRecovery;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightLedger;
import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.Ids;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;

/** Server regression tests. Unique profiles keep tests in neighboring structures independent. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsServer {
    private WrightsGameTestsServer() {
    }

    private static ServerPlayer player(GameTestHelper helper, String name, BlockPos pos) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        return player;
    }

    private static WrightportBlockEntity port(GameTestHelper helper, BlockPos pos, UUID owner) {
        var level = helper.getLevel();
        level.setBlockAndUpdate(pos, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        var port = (WrightportBlockEntity) level.getBlockEntity(pos);
        port.assignOwner(owner, "Builder");
        return port;
    }

    @GameTest(template = "test_empty")
    public static void offlineDroneKeepsItsOwner(GameTestHelper helper) {
        var owner = UUID.randomUUID();
        var drone = UUID.randomUUID();
        var pos = helper.absolutePos(new BlockPos(0, 1, 1));
        var replacement = port(helper, pos, UUID.randomUUID());
        var backup = port(helper, pos.east(2), owner);
        var result = DockRecovery.recover(helper.getLevel(), null, owner, pos, drone, Loadout.SCOUT, "Survey");
        helper.assertTrue(backup.getBlockPos().equals(result), "Stranded wright missed the owner's alternate port");
        helper.assertTrue(replacement.swarm().units().isEmpty(), "Offline wright entered another player's port");
        DockRecovery.recover(helper.getLevel(), null, owner, result, drone, Loadout.SCOUT, "Survey");
        var units = backup.swarm().units();
        helper.assertTrue(units.size() == 1 && units.getFirst().id().equals(drone)
                && "Survey".equals(units.getFirst().name()), "Recovery duplicated or renamed a wright");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void recoveryFallsBackFromFullPort(GameTestHelper helper) {
        var owner = UUID.randomUUID();
        var pos = helper.absolutePos(new BlockPos(0, 1, 1));
        var full = port(helper, pos, owner);
        Swarm swarm = Swarm.EMPTY;
        for (int i = 0; i < Swarm.capacity(); i++) {
            swarm = swarm.addUnit(Loadout.SCOUT, "Docked");
        }
        full.setSwarm(swarm);
        var backup = port(helper, pos.east(2), owner);
        var drone = UUID.randomUUID();
        DockRecovery.recover(helper.getLevel(), null, owner, pos, drone, Loadout.SCOUT, "Spare");
        helper.assertTrue(backup.swarm().contains(drone) && !full.swarm().contains(drone),
                "Full port acknowledged a wright that it did not accept");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void ownedPortLookupLoadsNothing(GameTestHelper helper) {
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var owner = player(helper, "Owner", pos);
        var visitor = player(helper, "Visitor", pos);
        var port = port(helper, pos, owner.getUUID());
        var swarm = Swarm.EMPTY.addUnit(Loadout.SCOUT, "One");
        port.setSwarm(swarm);
        var id = swarm.units().getFirst().id();
        helper.assertTrue(WrightHomes.findUnit(visitor, id) == null && WrightHomes.homeOf(visitor, id) == null,
                "Another player found the owner's wright");
        helper.assertTrue(pos.equals(WrightHomes.homeOf(owner, id)) && WrightHomes.freeNear(owner, id::equals, 1).size() == 1,
                "Nearby owner could not find the wright");
        owner.setPos(pos.getX(), pos.getY() + 9, pos.getZ());
        helper.assertTrue(WrightHomes.freeNear(owner, id::equals, 1).isEmpty(), "Changed vertical range");
        owner.setPos(pos.getX() + 4096, pos.getY(), pos.getZ() + 4096);
        var chunks = helper.getLevel().getChunkSource();
        int before = chunks.getLoadedChunksCount();
        helper.assertTrue(!WrightHomes.hasAny(owner), "Port found outside the search radius");
        helper.assertTrue(WrightHomes.findUnit(owner, id) != null && pos.equals(WrightHomes.homeOf(owner, id)) && WrightHomes.findUnit(owner, UUID.randomUUID()) == null,
                "The owner's wright is not found from far away, or one that is not there is");
        helper.assertTrue(chunks.getLoadedChunksCount() == before, "Empty-area lookup loaded chunks");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void loadedChunkKeepsOtherPortRecords(GameTestHelper helper) {
        var owner = UUID.randomUUID();
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var far = pos.east(320);
        var ledger = new WrightLedger();
        ledger.remember(owner, level.dimension(), pos, 1, "Old");
        ledger.remember(owner, Level.NETHER, pos, 2, "Nether");
        ledger.remember(owner, level.dimension(), far, 3, "Away");
        var registries = level.registryAccess();
        var restored = WrightLedger.load(ledger.save(new CompoundTag(), registries), registries);
        restored.reconcile(level.dimension(), level.getChunkAt(pos));
        helper.assertTrue(restored.blockUnits(owner) == 5 && restored.listed(owner).size() == 2,
                "Loading an empty chunk removed other ports or kept a missing one");
        helper.assertTrue("Nether".equals(restored.label(Ids.of(Level.NETHER).toString(), pos)),
                "Same coordinates in another dimension were forgotten");
        restored.forget(level.dimension(), far);
        helper.assertTrue(restored.blockUnits(owner) == 2, "Port removal corrupted owner totals");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void brokenDockOnlyAffectsItsDimension(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var library = SchematicLibrary.get(level.getServer());
        var owner = UUID.randomUUID();
        var here = BuildJob.shape(owner, UUID.randomUUID(), level.dimension(), pos, pos);
        var there = BuildJob.shape(owner, UUID.randomUUID(), Level.NETHER, pos, pos);
        try {
            for (var job : List.of(here, there)) {
                job.setCrew(List.of(1), 1, 1, 1);
                job.setCrewUnits(List.of(UUID.randomUUID()));
                job.hands().getFirst().homePort = pos;
                library.addJob(job);
            }
            var stranded = DroneFleet.strandFromDock(level, pos);
            helper.assertTrue(stranded.contains(here.crewUnits().getFirst()) && here.hands().getFirst().stranded,
                    "Local crew missed the broken dock");
            helper.assertTrue(!stranded.contains(there.crewUnits().getFirst()) && !there.hands().getFirst().stranded,
                    "A dock broke at the same coordinates in another dimension");
        } finally {
            library.removeJob(here);
            library.removeJob(there);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void ownerQueueExcludesOtherPlayersAndHistory(GameTestHelper helper) {
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var owner = UUID.randomUUID();
        var library = new SchematicLibrary();
        var live = BuildJob.shape(owner, UUID.randomUUID(), Level.OVERWORLD, pos, pos);
        var done = BuildJob.shape(owner, UUID.randomUUID(), Level.OVERWORLD, pos, pos);
        done.markFinished(1, false);
        library.addJob(done);
        library.addJob(BuildJob.shape(UUID.randomUUID(), UUID.randomUUID(), Level.OVERWORLD, pos, pos));
        library.addJob(live);
        var selected = new ArrayList<BuildJob>();
        library.collectActiveJobs(owner, selected);
        helper.assertTrue(selected.equals(List.of(live)), "Mixed live work with archived or foreign jobs");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void disabledGlobalLibraryStopsAnOpenSession(GameTestHelper helper) {
        var session = new BlueprintSessions.BlueprintSession();
        boolean original = WrightsConfig.ALLOW_GLOBAL.get();
        try {
            WrightsConfig.ALLOW_GLOBAL.set(true);
            session.setLibraryGlobal(true);
            helper.assertTrue(session.libraryGlobal(), "Could not select the shared library");
            WrightsConfig.ALLOW_GLOBAL.set(false);
            helper.assertTrue(!session.libraryGlobal(), "The open library ignored the server setting");
        } finally {
            WrightsConfig.ALLOW_GLOBAL.set(original);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void lampSnapshotFollowsCrew(GameTestHelper helper) {
        var library = new SchematicLibrary();
        var unit = UUID.randomUUID();
        var job = BuildJob.shape(UUID.randomUUID(), UUID.randomUUID(), Level.OVERWORLD, BlockPos.ZERO, BlockPos.ZERO);
        job.setCrewUnits(List.of(unit));
        helper.assertTrue(!library.busyForLamp(1, unit), "Unexpected assignment");
        library.addJob(job);
        helper.assertTrue(library.busyForLamp(1, unit), "New job missed the lamp update");
        helper.assertTrue(!new SchematicLibrary().busyForLamp(1, unit), "Lamp state leaked to another server");
        job.markFinished(1, false);
        helper.assertTrue(!library.busyForLamp(2, unit), "Completed crew still shown as busy");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void competingEditorsKeepFirstSave(GameTestHelper helper) {
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var first = player(helper, "EditorA", pos);
        var second = player(helper, "EditorB", pos);
        var library = SchematicLibrary.get(helper.getLevel().getServer());
        var id = UUID.randomUUID();
        var entry = new Schematic.Entry((short) 0, (short) 0, (short) 0, Blocks.STONE.defaultBlockState(), false);
        var original = new Schematic(id, 3, 1, 1, List.of(entry));
        library.putSchematic(original);
        try {
            BlueprintSessions.get(first).armEdit(original, false, false);
            BlueprintSessions.get(second).armEdit(original, false, false);
            BlueprintActions.setAnchor(first, id, 1, 0, 0);
            BlueprintActions.setAnchor(second, id, 2, 0, 0);
            helper.assertTrue(library.schematic(id).orElseThrow() == original, "An unfinished edit was published");
            BlueprintActions.finishEdit(first, true);
            BlueprintActions.finishEdit(second, true);
            var saved = library.schematic(id).orElseThrow();
            helper.assertTrue(saved.sameRevision(original.withAnchor(1, 0, 0)), "The stale editor changed the anchor");
            BlueprintSessions.get(second).armEdit(saved, false, false);
            BlueprintActions.setAnchor(second, id, 2, 0, 0);
            library.removeSchematic(id);
            BlueprintActions.finishEdit(second, false);
            helper.assertTrue(library.schematic(id).isEmpty(), "Cancel restored a deleted blueprint");
        } finally {
            library.removeSchematic(id);
            BlueprintSessions.remove(first.getUUID());
            BlueprintSessions.remove(second.getUUID());
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void longHistoryTextPreservesPacket(GameTestHelper helper) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess(), ConnectionType.NEOFORGE);
        try {
            String prefix = "a".repeat(127);
            var line = new BlueprintPayloads.HistoryLine(1, prefix + "\uD83D\uDE80", "b".repeat(300),
                    "c".repeat(100), 123L, 1, 2, 3, 4, 5);
            line.write(buffer);
            var result = BlueprintPayloads.HistoryLine.read(buffer);
            helper.assertTrue(result.jobName().equals(prefix) && result.detail().length() == 256
                    && result.location().length() == 64 && result.elapsedSeconds() == 5 && !buffer.isReadable(),
                    "History text broke the packet or split a surrogate pair");
        } finally {
            buffer.release();
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void largeHologramInModdedDimension(GameTestHelper helper) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess(), ConnectionType.NEOFORGE);
        int before = WrightsConfig.MAX_PREVIEW_BLOCKS.get();
        try {
            WrightsConfig.MAX_PREVIEW_BLOCKS.set(1_000_000);
            String dimension = "test_pack:" + "subregion/".repeat(12) + "mines";
            var cell = new BlueprintPayloads.Bit((short) 1, (short) 2, (short) 3, Integer.MAX_VALUE);
            var cells = java.util.Collections.nCopies(WrightsConfig.networkPreviewLimit(), cell);
            var hologram = new BlueprintPayloads.JobHologram(UUID.randomUUID(), BlockPos.ZERO, 64, 64, 64,
                    false, cells, dimension, false);
            hologram.write(buffer);
            helper.assertTrue(!cells.isEmpty() && buffer.readableBytes() < 1_048_576, "Oversized hologram packet");
            helper.assertTrue(hologram.equals(BlueprintPayloads.JobHologram.read(buffer)), "Lost hologram data");
            var spot = new BlueprintPayloads.WrightSpot(UUID.randomUUID(), dimension, BlockPos.ZERO, 1);
            var spots = new BlueprintPayloads.WrightSpots(List.of(spot));
            BlueprintPayloads.WrightSpots.STREAM_CODEC.encode(buffer, spots);
            helper.assertTrue(spots.equals(BlueprintPayloads.WrightSpots.STREAM_CODEC.decode(buffer)), "Lost drone position");
            new BlueprintPayloads.OreMarks(dimension, BlockPos.ZERO, 1, new long[]{1}, java.util.List.of(), new int[]{0}).write(buffer);
            helper.assertTrue(dimension.equals(BlueprintPayloads.OreMarks.read(buffer).dimension()) && !buffer.isReadable(),
                    "Lost the original ore dimension or left trailing data");
        } finally {
            WrightsConfig.MAX_PREVIEW_BLOCKS.set(before);
            buffer.release();
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void disabledPreviewPreservesBounds(GameTestHelper helper) {
        int before = WrightsConfig.MAX_PREVIEW_BLOCKS.get();
        try {
            WrightsConfig.MAX_PREVIEW_BLOCKS.set(0);
            var entry = new Schematic.Entry((short) 0, (short) 0, (short) 0, Blocks.STONE.defaultBlockState(), false);
            var design = new Schematic(UUID.randomUUID(), 2, 1, 1, List.of(entry));
            for (boolean build : List.of(true, false)) {
                var preview = BlueprintActions.previewOf(design, build, false);
                helper.assertTrue(preview.bits().isEmpty() && preview.concealed() && preview.sizeX() == 2 && preview.blocks() == 1,
                        "Disabled preview lost its bounds or still sent block data");
            }
            WrightsConfig.MAX_PREVIEW_BLOCKS.set(1);
            var pair = new Schematic(UUID.randomUUID(), 2, 1, 1, List.of(entry,
                    new Schematic.Entry((short) 1, (short) 0, (short) 0, Blocks.DIRT.defaultBlockState(), false)));
            var preview = BlueprintActions.previewOf(pair, false, false);
            helper.assertTrue(preview.bits().size() == 1 && preview.sampled(), "Menu ignored a low preview cap");
        } finally {
            WrightsConfig.MAX_PREVIEW_BLOCKS.set(before);
        }
        helper.succeed();
    }
}
