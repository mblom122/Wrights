package com.wrights.job;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightTier;
import com.wrights.energy.PortEnergy;
import com.wrights.item.ModItems;
import com.wrights.platform.Entities;

import static com.wrights.job.WrightsGameTestsAssembler.online;

/** "Ready" on the pages means that the wright can go now: whole, at home and with power. Held against what the server lets it do. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsReady {
    private static final BlockPos SITE = new BlockPos(1, 1, 1);

    private WrightsGameTestsReady() {
    }

    private static WrightportBlockEntity port(GameTestHelper helper, ServerPlayer owner, int x, int energy, Loadout... parts) {
        BlockPos pos = helper.absolutePos(new BlockPos(x, 1, 3));
        helper.getLevel().setBlockAndUpdate(pos, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        var port = (WrightportBlockEntity) helper.getLevel().getBlockEntity(pos);
        port.assignOwner(owner.getUUID(), "Owner");
        Swarm swarm = Swarm.EMPTY;
        for (Loadout one : parts) {
            swarm = swarm.addUnit(one, "");
        }
        port.setSwarm(swarm);
        port.energyStorage().loadAmount(energy);
        return port;
    }

    private static void stand(GameTestHelper helper, ServerPlayer player) {
        var at = helper.absoluteVec(SITE.getCenter());
        Entities.put(player, at.x, at.y, at.z);
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
    }

    private static int price(Loadout parts) {
        return WrightTier.energyCost(WrightsConfig.placementEnergy(), parts.rotor(), parts.fabricator(), parts.core());
    }

    /** The server's own answer: a job with this wright pays for one block, and gets the energy back. */
    private static boolean pays(GameTestHelper helper, ServerPlayer player, UUID wright) {
        BuildJob job = BuildJob.paste(player.getUUID(), player.getUUID(), helper.getLevel().dimension(), helper.absolutePos(SITE), UUID.randomUUID(), 1);
        WrightHomes.FreeWright found = WrightHomes.locate(helper.getLevel(), player, wright, new BlockPos[] {helper.absolutePos(SITE), helper.absolutePos(SITE)});
        job.setCrewUnits(List.of(wright));
        job.setCrew(List.of(found.unit().rotor()), 1, 1, 1);
        BuildJob.Hand hand = job.hands().getFirst();
        hand.homePort = found.homePort();
        hand.rotor = found.unit().rotor();
        hand.fabricator = found.unit().fabricator();
        hand.core = found.unit().parts().core();
        int cost = PortEnergy.costFor(player, job, hand, WrightsConfig.placementEnergy());
        boolean paid = PortEnergy.tryPay(helper.getLevel(), player, hand, cost);
        if (paid) {
            PortEnergy.refund(helper.getLevel(), player, hand, cost);
        }
        return paid;
    }

    /** One FE short is without power, and exactly enough is not, for each tier. */
    @GameTest(template = "test_empty")
    public static void aPortThatCannotPayForABlockHasNoPower(GameTestHelper helper) {
        online(helper, player -> {
            stand(helper, player);
            for (int tier = 1; tier <= 5; tier++) {
                Loadout parts = new Loadout(tier, tier, tier, tier);
                for (int energy : new int[] {0, price(parts) - 1, price(parts), 100_000}) {
                    UUID wright = port(helper, player, 3, energy, parts).swarm().units().getFirst().id();
                    boolean lacks = WrightHomes.nearby(player).unpowered().contains(wright);
                    helper.assertTrue(lacks == energy < price(parts) && lacks != pays(helper, player, wright), "Tier " + tier + " with " + energy + " FE of " + price(parts) + ": without power " + lacks);
                }
            }
        });
    }

    /** The one the player wears is paid by all they carry, and by nothing in Creative. */
    @GameTest(template = "test_empty")
    public static void aWornPortIsPaidByWhatThePlayerCarries(GameTestHelper helper) {
        online(helper, player -> {
            stand(helper, player);
            ItemStack worn = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
            Swarm.write(worn, Swarm.EMPTY.addUnit(Loadout.SCOUT, "A"));
            WrightsGameTestsCarryFollow.wear(player, worn);
            UUID wright = Swarm.from(worn).units().getFirst().id();
            helper.assertTrue(WrightHomes.nearby(player).units().size() == 1, "The worn port was not found");
            helper.assertTrue(WrightHomes.nearby(player).unpowered().contains(wright) && !pays(helper, player, wright), "An empty worn port has power");
            ItemStack battery = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
            PortEnergy.writeItem(battery, 5000);
            player.getInventory().setItem(3, battery);
            helper.assertTrue(WrightHomes.nearby(player).unpowered().isEmpty() && pays(helper, player, wright), "What the player carries does not count");
            player.getInventory().setItem(3, ItemStack.EMPTY);
            player.setGameMode(GameType.CREATIVE);
            helper.assertTrue(WrightHomes.nearby(player).unpowered().isEmpty(), "Work is free in Creative");
        });
    }

    /** After running dry a wright waits for several blocks' worth, but never for more than the player can carry. */
    @GameTest(template = "test_empty")
    public static void aWornPortWaitsForAFewBlocksWorth(GameTestHelper helper) {
        online(helper, player -> {
            stand(helper, player);
            BuildJob.Hand hand = new BuildJob.Hand();
            ItemStack battery = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
            int room = PortEnergy.itemCapacity(battery);
            for (int energy : new int[] {0, 99, 100, 799, 800}) {
                PortEnergy.writeItem(battery, energy);
                player.getInventory().setItem(3, battery.copy());
                helper.assertTrue(PortEnergy.canPay(helper.getLevel(), player, hand, 100, 1) == energy >= 100, "One block with " + energy);
                helper.assertTrue(PortEnergy.canPay(helper.getLevel(), player, hand, 100, 8) == energy >= 800, "Eight blocks with " + energy);
            }
            PortEnergy.writeItem(battery, room);
            player.getInventory().setItem(3, battery.copy());
            helper.assertTrue(PortEnergy.canPay(helper.getLevel(), player, hand, 5000, room / 5000 + 10), "A full port is not enough");
        });
    }

    /** A running Fusion Core pays for the wrights of its port, also when the port is empty. */
    @GameTest(template = "test_empty")
    public static void aFusionCoreIsNeverWithoutPower(GameTestHelper helper) {
        online(helper, player -> {
            stand(helper, player);
            com.wrights.research.ResearchLedger.get(player.level().getServer()).finish(player.getUUID(), com.wrights.research.ResearchNode.FUSION_CORE);
            ItemStack worn = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
            Swarm.write(worn, Swarm.EMPTY.addUnit(Loadout.SCOUT, "A"));
            var items = com.wrights.item.PortItems.read(worn);
            items.set(0, new ItemStack(ModItems.FUSION_CORE_MODULE.get()));
            com.wrights.item.PortItems.write(worn, items);
            WrightsGameTestsCarryFollow.wear(player, worn);
            UUID wright = Swarm.from(worn).units().getFirst().id();
            helper.assertTrue(WrightHomes.nearby(player).unpowered().contains(wright), "A core that has not started gives power");
            PortEnergy.writeItem(worn, PortEnergy.itemCapacity(worn));
            PortEnergy.writeItem(worn, 0);
            WrightsGameTestsCarryFollow.wear(player, worn);
            helper.assertTrue(WrightHomes.nearby(player).units().size() == 1 && WrightHomes.nearby(player).unpowered().isEmpty(), "Without power with a running core");
        });
    }

    /** With power turned off in the config an empty port can do all its work. */
    @GameTest(template = "test_empty", batch = "ready_config")
    public static void withPowerTurnedOffNoneIsWithoutIt(GameTestHelper helper) {
        online(helper, player -> {
            stand(helper, player);
            UUID wright = port(helper, player, 3, 0, Loadout.SCOUT).swarm().units().getFirst().id();
            helper.assertTrue(WrightHomes.nearby(player).unpowered().contains(wright), "An empty port has power");
            WrightsConfig.ENERGY.set(false);
            try {
                helper.assertTrue(WrightHomes.nearby(player).unpowered().isEmpty() && pays(helper, player, wright), "Without power, though none is needed");
            } finally {
                WrightsConfig.ENERGY.set(true);
            }
        });
    }

    /** One away, one without power, one that misses parts and two that can go: the pages and the server mean the same two. */
    @GameTest(template = "test_empty")
    public static void thePagesAndTheServerMeanTheSame(GameTestHelper helper) {
        online(helper, player -> {
            stand(helper, player);
            var full = port(helper, player, 3, 100_000, Loadout.SCOUT, Loadout.SCOUT, Loadout.SCOUT, new Loadout(1, 1, 1, 1, 2));
            var empty = port(helper, player, 1, 10, Loadout.SCOUT);
            var library = com.wrights.schematic.SchematicLibrary.get(player.level().getServer());
            BuildJob job = BuildJob.shape(player.getUUID(), UUID.randomUUID(), helper.getLevel().dimension(), helper.absolutePos(SITE), helper.absolutePos(SITE));
            job.setCrewUnits(List.of(full.swarm().units().getFirst().id()));
            library.addJob(job);
            var near = WrightHomes.nearby(player);
            List<UUID> page = near.units().stream().filter(unit -> unit.parts().complete() && !job.crewUnits().contains(unit.id()) && !near.unpowered().contains(unit.id())).map(Swarm.Unit::id).sorted().toList();
            List<UUID> server = WrightHomes.freeNear(player, id -> CrewRoster.idle(player, id), 99).stream().map(free -> free.unit().id()).filter(id -> pays(helper, player, id)).sorted().toList();
            library.removeJob(job);
            helper.assertTrue(near.units().size() == 5 && page.size() == 2 && page.equals(server), "The pages say " + page + ", the server " + server);
            helper.assertTrue(near.unpowered().equals(java.util.Set.of(empty.swarm().units().getFirst().id())), "Without power: " + near.unpowered());
        });
    }

    /** With too little for a block, more or less of too little is nothing new. A weak source would else have it told many times a second. */
    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void aLowPortTellsOnlyWhenItsWrightsCanOrCannotWork(GameTestHelper helper) {
        var player = WrightsGameTestsStorage.player(helper, "Trickle");
        // Not quite empty: that has a lamp of its own, which is told at once.
        var port = port(helper, player, 3, 5, Loadout.SCOUT);
        int cost = price(Loadout.SCOUT);
        int[] told = {-1};
        helper.runAfterDelay(20, () -> {
            told[0] = port.toldEnergy();
            port.energyStorage().loadAmount(cost - 1);
        });
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(told[0] < cost && port.toldEnergy() == told[0], "Told of " + port.toldEnergy() + ", which is still too little");
            port.energyStorage().loadAmount(cost);
        });
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(port.toldEnergy() == cost, "Its wright can work now, and that was not told");
            port.energyStorage().loadAmount(cost + 5);
        });
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(port.toldEnergy() == cost, "It could work before too, and was told again");
            helper.succeed();
        });
    }

    /** A port that runs down stops with a little left. The player's screens must hear of that, not only of a port that is quite empty. */
    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void thePlayerHearsWhenAPortRunsDown(GameTestHelper helper) {
        var player = WrightsGameTestsStorage.player(helper, "Low");
        var port = port(helper, player, 3, 100_000, Loadout.SCOUT);
        int cost = price(Loadout.SCOUT);
        int[] told = {-1};
        helper.runAfterDelay(20, () -> {
            told[0] = port.toldEnergy();
            port.energyStorage().loadAmount(cost + 10);
        });
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(told[0] >= cost, "A full port is told as empty: " + told[0]);
            helper.assertTrue(port.toldEnergy() == cost + 10, "Told of " + port.toldEnergy() + " with " + port.energyStored());
            helper.assertTrue(port.consumeEnergy(cost), "It could not pay");
        });
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(port.toldEnergy() == 10, "Ten left, and the player was told of " + port.toldEnergy());
            helper.succeed();
        });
    }
}
