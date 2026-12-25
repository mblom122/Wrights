package com.wrights.job;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.Loadout;
import com.wrights.drone.PlacedPortManage;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightLedger;

/** Placed ports that work together. Every test has an owner of its own, so tests beside each other do not connect. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsPorts {
    private WrightsGameTestsPorts() {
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

    private static List<BlockPos> network(GameTestHelper helper, UUID owner, BlockPos port) {
        return WrightLedger.get(helper.getLevel().getServer()).networks(owner, helper.getLevel().dimension()).network(port);
    }

    @GameTest(template = "test_empty")
    public static void placedPortsConnectUntilOneIsBroken(GameTestHelper helper) {
        var owner = UUID.randomUUID();
        var one = helper.absolutePos(new BlockPos(0, 1, 1));
        var two = one.east(2);
        port(helper, one, owner);
        port(helper, two, owner);
        port(helper, one.south(2), UUID.randomUUID());
        helper.assertTrue(network(helper, owner, one).equals(List.of(one, two)), "Two ports of one player did not connect");
        helper.getLevel().removeBlock(two, false);
        helper.assertTrue(network(helper, owner, one).equals(List.of(one)), "A broken port stayed in the network");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void portSwitchIsSavedAndOnInOlderWorlds(GameTestHelper helper) {
        var owner = UUID.randomUUID();
        var one = helper.absolutePos(new BlockPos(0, 1, 1));
        var two = one.east(2);
        var port = port(helper, one, owner);
        port(helper, two, owner);
        var registries = helper.getLevel().registryAccess();
        CompoundTag older = port.saveWithoutMetadata(registries);
        helper.assertTrue(port.joins() && !older.contains("Alone"), "A new port does not work with others");
        port.setJoins(false);
        helper.assertTrue(network(helper, owner, two).equals(List.of(two)), "A port that was switched off stayed connected");
        CompoundTag saved = port.saveWithoutMetadata(registries);
        port.loadWithComponents(older, registries);
        helper.assertTrue(port.joins(), "A port from an older world does not work with others");
        port.loadWithComponents(saved, registries);
        helper.assertTrue(!port.joins(), "The switch was not saved");
        port.setJoins(true);
        helper.assertTrue(network(helper, owner, two).size() == 2, "The port did not connect again");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void onlyTheOwnerTurnsThePortSwitch(GameTestHelper helper) {
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var owner = player(helper, "Owner", pos);
        var visitor = player(helper, "Visitor", pos);
        var port = port(helper, pos, owner.getUUID());
        String here = helper.getLevel().dimension().location().toString();
        PlacedPortManage.join(visitor, here, pos, false);
        helper.assertTrue(port.joins(), "Another player turned the switch");
        PlacedPortManage.join(owner, here, pos, false);
        helper.assertTrue(!port.joins(), "The owner could not turn the switch");
        PlacedPortManage.join(owner, "no:where", pos, true);
        helper.assertTrue(!port.joins(), "A port in no dimension was changed");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void thePortMapKnowsBaysAndLoadsNoChunk(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var owner = player(helper, "Owner", pos);
        var port = port(helper, pos, owner.getUUID());
        port.setSwarm(Swarm.EMPTY.addUnit(Loadout.SCOUT, "One"));
        var ledger = WrightLedger.get(level.getServer());
        var far = pos.east(16 * 4096);
        ledger.remember(owner.getUUID(), level.dimension(), far, 2, "Far", 4, true);
        try {
            var near = ledger.listed(owner.getUUID()).stream().filter(placed -> placed.pos().equals(pos)).findFirst().orElseThrow();
            helper.assertTrue(near.units() == 1 && near.bays() == port.swarm().slots() && near.bays() > 0, "The list has other wrights or bays than the port");
            int before = level.getChunkSource().getLoadedChunksCount();
            PlacedPortManage.map(owner);
            helper.assertTrue(level.getChunkSource().getLoadedChunksCount() == before, "The map loaded a chunk");
            helper.assertTrue(ledger.listed(owner.getUUID()).size() == 2, "The map forgot a port that is not loaded");
        } finally {
            ledger.forget(level.dimension(), far);
        }
        helper.succeed();
    }
}
