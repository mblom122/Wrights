package com.wrights.job;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.drone.HangarDock;
import com.wrights.drone.HangarOps;
import com.wrights.drone.Loadout;
import com.wrights.drone.PlacedPortManage;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightStore;
import com.wrights.drone.WrightportOps;
import com.wrights.drone.WrightportPlaces;
import com.wrights.entity.DroneEntity;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.menu.WrightportMenu;
import com.wrights.platform.Ids;
import com.wrights.platform.Entities;

import static com.wrights.job.WrightsGameTestsAssembler.*;

/** A wright put in from close by is just in its bay; one put in from a distance flies in. Neither way loses or doubles one. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsNearAdd {
    private static final int BAG = 6;

    private WrightsGameTestsNearAdd() {
    }

    private static void standBy(ServerPlayer player, BlockPos port, double away) {
        Entities.put(player, port.getX() + 0.5D + away, port.getY(), port.getZ() + 0.5D);
    }

    private static void fill(ServerPlayer player) {
        player.getInventory().clearContent();
        player.getInventory().setItem(0, WrightItem.stack(Loadout.SCOUT, "", BAG));
    }

    private static int inBag(ServerPlayer player) {
        return player.getInventory().countItem(ModItems.WRIGHT.get());
    }

    private static int flying(GameTestHelper helper, ServerPlayer player, BlockPos port) {
        return helper.getLevel().getEntitiesOfClass(DroneEntity.class, new AABB(port).inflate(64.0D, 200.0D, 64.0D),
                drone -> drone.isAlive() && player.getUUID().equals(drone.ownerId())).size();
    }

    private static void land(GameTestHelper helper, ServerPlayer player, BlockPos port) {
        helper.getLevel().getEntitiesOfClass(DroneEntity.class, new AABB(port).inflate(64.0D, 200.0D, 64.0D),
                drone -> player.getUUID().equals(drone.ownerId())).forEach(DroneEntity::discard);
    }

    /** The port has that many, the bag the rest, and so many are in the air. */
    private static void expect(GameTestHelper helper, ServerPlayer player, BlockPos port, Swarm swarm, int in, int flying, String way) {
        helper.assertTrue(swarm.units().size() == in && inBag(player) == BAG - in,
                way + ": " + swarm.units().size() + " in the port and " + inBag(player) + " in the bag");
        int seen = flying(helper, player, port);
        helper.assertTrue(seen == flying, way + ": " + seen + " flying, not " + flying);
    }

    /** Each way into a placed port, by the player at the block and by one far from it. */
    @GameTest(template = "test_empty")
    public static void aPlacedPortFliesThemInOnlyFromAfar(GameTestHelper helper) {
        online(helper, player -> {
            WrightportBlockEntity port = port(helper, player);
            BlockPos pos = port.getBlockPos();
            String dimension = Ids.of(helper.getLevel().dimension()).toString();
            Hangar home = Hangar.placed(player.getUUID(), helper.getLevel().dimension(), pos);
            // Eight and a half blocks is about as far as the screen stays open; the far one is well past the limit.
            for (double away : new double[] {1.0D, 8.5D, HangarDock.CLOSE_BLOCKS + 8.0D}) {
                int flies = away > HangarDock.CLOSE_BLOCKS ? 1 : 0;
                standBy(player, pos, away);

                start(player, port);
                var menu = new WrightportMenu(1, player.getInventory(), pos);
                player.containerMenu = menu;
                helper.assertTrue(WrightportOps.quickDepositWright(player, menu, player.getInventory().getItem(0)), "Shift-click did nothing");
                expect(helper, player, pos, port.swarm(), 1, flies, "Shift-click from " + away);
                land(helper, player, pos);

                start(player, port);
                WrightportOps.batch(player, menu, HangarOps.ADD_STOCK, 2, new int[0]);
                expect(helper, player, pos, port.swarm(), 2, 2 * flies, "The + list from " + away);
                land(helper, player, pos);

                start(player, port);
                helper.assertTrue(WrightStore.put(player, home, WrightItem.stack(Loadout.SCOUT, "", 1)), "Picking one did nothing");
                expect(helper, player, pos, port.swarm(), 1, flies, "Picking one from " + away);
                land(helper, player, pos);
                player.containerMenu = player.inventoryMenu;

                start(player, port);
                PlacedPortManage.batch(player, dimension, pos, HangarOps.ADD_STOCK, 2, new int[0]);
                expect(helper, player, pos, port.swarm(), 2, 2 * flies, "The list of ports from " + away);
                land(helper, player, pos);
            }
            port.setSwarm(Swarm.EMPTY);
        });
    }

    private static void start(ServerPlayer player, WrightportBlockEntity port) {
        port.setSwarm(Swarm.EMPTY);
        fill(player);
    }

    /** The port the player carries is always close, wherever they stand. */
    @GameTest(template = "test_empty")
    public static void thePersonalPortNeverFliesThemIn(GameTestHelper helper) {
        online(helper, player -> {
            BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
            standBy(player, at, 0.0D);
            fill(player);
            player.getInventory().setItem(8, new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()));
            var spot = WrightportPlaces.list(player).getFirst();
            Hangar home = Hangar.personal(player.getUUID(), spot.kind(), spot.index());

            helper.assertTrue(HangarOps.quickDepositPort(player, spot.kind(), spot.index(), player.getInventory().getItem(0)), "Shift-click did nothing");
            expect(helper, player, at, personal(player), 1, 0, "Shift-click");
            HangarOps.batchPort(player, spot.kind(), spot.index(), HangarOps.ADD_STOCK, 1, new int[0]);
            expect(helper, player, at, personal(player), 2, 0, "The + list");
            helper.assertTrue(WrightStore.put(player, home, WrightItem.stack(Loadout.SCOUT, "", 1)), "Picking one did nothing");
            expect(helper, player, at, personal(player), 3, 0, "Picking one");
        });
    }

    private static Swarm personal(ServerPlayer player) {
        return Swarm.from(player.getInventory().getItem(8));
    }

    /** Several adds in the same tick, more than there are bays for: those without a bay stay in the bag. */
    @GameTest(template = "test_empty")
    public static void aPortThatFillsLeavesTheRestInTheBag(GameTestHelper helper) {
        online(helper, player -> {
            WrightportBlockEntity port = port(helper, player);
            BlockPos pos = port.getBlockPos();
            String dimension = Ids.of(helper.getLevel().dimension()).toString();
            standBy(player, pos, 1.0D);
            fill(player);
            while (port.swarm().room() > 2) {
                port.setSwarm(port.swarm().addUnit(Loadout.SCOUT, ""));
            }
            int before = port.swarm().units().size();
            int room = port.swarm().room();
            helper.assertTrue(room > 0 && room < BAG, "Room for " + room);
            PlacedPortManage.batch(player, dimension, pos, HangarOps.ADD_STOCK, BAG, new int[0]);
            PlacedPortManage.batch(player, dimension, pos, HangarOps.ADD_STOCK, 1, new int[0]);
            WrightStore.put(player, Hangar.placed(player.getUUID(), helper.getLevel().dimension(), pos), WrightItem.stack(Loadout.SCOUT, "", 1));
            helper.assertTrue(port.swarm().units().size() == before + room && inBag(player) == BAG - room,
                    port.swarm().units().size() + " in the port and " + inBag(player) + " in the bag, with room for " + room);
            helper.assertTrue(flying(helper, player, pos) == 0, "One flies");
            port.setSwarm(Swarm.EMPTY);
        });
    }

    /** Only what the player had on them is just there. One out of their chest is seen to come, also close by and into the worn port. */
    @GameTest(template = "test_empty")
    public static void oneOutOfAChestIsSeenToComeAlsoCloseBy(GameTestHelper helper) {
        online(helper, player -> {
            WrightportBlockEntity port = port(helper, player);
            BlockPos pos = port.getBlockPos();
            standBy(player, pos, 1.0D);
            var chest = WrightsGameTestsStorage.barrel(helper, new BlockPos(2, 1, 0), WrightItem.stack(Loadout.SCOUT, "", 3));
            var at = net.minecraft.core.GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(new BlockPos(2, 1, 0)));
            com.wrights.blueprint.BlueprintSessions.get(player).setSupply(at.pos(), at.dimension());
            com.wrights.schematic.SchematicLibrary.get(player.level().getServer()).setSupply(player.getUUID(), at);
            player.getInventory().clearContent();
            player.getInventory().setItem(0, WrightItem.stack(Loadout.SCOUT, "", 1));
            PlacedPortManage.batch(player, Ids.of(helper.getLevel().dimension()).toString(), pos, HangarOps.ADD_STOCK, 3, new int[0]);
            helper.assertTrue(port.swarm().units().size() == 3 && chest.countItem(ModItems.WRIGHT.get()) == 1 && inBag(player) == 0, port.swarm().units().size() + " in the port");
            helper.assertTrue(flying(helper, player, pos) == 2, flying(helper, player, pos) + " are seen to come, not the 2 from the chest");
            land(helper, player, pos);
            player.getInventory().setItem(8, new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()));
            var spot = WrightportPlaces.list(player).getFirst();
            HangarOps.batchPort(player, spot.kind(), spot.index(), HangarOps.ADD_STOCK, 1, new int[0]);
            helper.assertTrue(personal(player).units().size() == 1 && chest.isEmpty() && flying(helper, player, pos) == 1, flying(helper, player, pos) + " are seen to come to the worn port");
            land(helper, player, pos);
            port.setSwarm(Swarm.EMPTY);
        });
    }
}
