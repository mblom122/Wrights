package com.wrights.job;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.AdvancedAssemblerBlockEntity.Mode;
import com.wrights.block.AdvancedAssemblerBlockEntity.Wait;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.AssemblerPlaces;
import com.wrights.drone.AssemblyQueue;
import com.wrights.drone.AssemblyTransfers;
import com.wrights.drone.AssemblyTransfers.Send;
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightportPlaces;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.item.WrightPartItem;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;
import com.wrights.recipe.AssemblerRecipe;
import com.wrights.research.Research;
import com.wrights.research.ResearchCrafting;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalAccess.Trouble;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;

/** The Advanced Assembler: its stock and queue, breaking and saving, digital storage, and wrights sent from their ports. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsAssembler {
    private static final BlockPos AT = new BlockPos(1, 1, 1);
    static final int FULL = 1_000_000;

    private WrightsGameTestsAssembler() {
    }

    static Item item(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
    }

    static void place(GameTestHelper helper, BlockPos pos, String id) {
        place(helper.getLevel(), pos, id);
    }

    static void place(net.minecraft.server.level.ServerLevel level, BlockPos pos, String id) {
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
        if (block == Blocks.AIR) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("Missing block " + id);
        }
        level.setBlockAndUpdate(pos, block.defaultBlockState());
    }

    // ------------------------------------------------------------------ from its own stock

    @GameTest(template = "test_empty")
    public static void advancedBuildsApexFromStock(GameTestHelper helper) {
        var assembler = assembler(helper, fake(helper));
        load(assembler, 5, 1);
        charge(assembler, FULL);
        put(assembler, WrightItem.stack(new Loadout(4, 4, 4, 4), "Berta", 1));
        helper.assertTrue(assembler.order(5, 1) == 1 && assembler.wrights().getStackInSlot(0).isEmpty(), "The order was not taken");
        run(assembler, 2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks() + 5);
        ItemStack apex = assembler.wrights().getStackInSlot(AdvancedAssemblerBlockEntity.OUT);
        helper.assertTrue(WrightItem.parts(apex).equals(new Loadout(5, 5, 5, 5)) && "Berta".equals(WrightItem.nameOf(apex)), "Made " + apex);
        for (PartSlot part : PartSlot.values()) {
            helper.assertTrue(stock(assembler, part, 5) == 0 && stock(assembler, part, 4) == part.perWright(), "Wrong stock of " + part);
        }
        helper.assertTrue(assembler.energy().getEnergyStored() == FULL - WrightsConfig.assemblerEnergy(5), "Wrong energy");
        helper.assertTrue(assembler.job() == null && assembler.mode() == Mode.IDLE && assembler.done().size() == 1, "Not at rest");
        helper.succeed();
    }

    /** From nothing to a full Apex in one block, every wright through every tier. */
    @GameTest(template = "test_empty")
    public static void everyTierIsMadeFromTheOneBelow(GameTestHelper helper) {
        var assembler = assembler(helper, fake(helper));
        int made = 2;
        for (int tier = 1; tier <= 5; tier++) {
            load(assembler, tier, made);
            charge(assembler, FULL);
            if (tier > 1) {
                put(assembler, assembler.wrights().getStackInSlot(AdvancedAssemblerBlockEntity.OUT).copy());
                assembler.wrights().setStackInSlot(AdvancedAssemblerBlockEntity.OUT, ItemStack.EMPTY);
            }
            helper.assertTrue(assembler.order(tier, tier == 1 ? 5 : made) == (tier == 1 ? 5 : made), "Tier " + tier + " took the wrong number of orders");
            if (tier == 1) {
                assembler.orders().stream().skip(made).toList().forEach(order -> assembler.cancel(order.id()));
            }
            run(assembler, made * (3 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks() + 3) + 5);
            ItemStack out = assembler.wrights().getStackInSlot(AdvancedAssemblerBlockEntity.OUT);
            helper.assertTrue(out.getCount() == made && WrightItem.parts(out).equals(new Loadout(tier, tier, tier, tier)), "Tier " + tier + " gave " + out);
        }
        helper.assertTrue(assembler.done().size() == 1, "Something was left over: " + assembler.done());
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aJumpGoesThroughEveryTier(GameTestHelper helper) {
        var assembler = assembler(helper, fake(helper));
        for (int tier = 1; tier <= 5; tier++) {
            load(assembler, tier, 2);
        }
        charge(assembler, FULL);
        put(assembler, WrightItem.tierStack(1).copyWithCount(4));
        for (int tier = 2; tier <= 5; tier++) {
            helper.assertTrue(assembler.order(tier, 1) == 1, "A Scout was not taken for tier " + tier);
            var order = assembler.orders().getLast();
            helper.assertTrue(order.wright() != null && order.target() == 2 && order.goal() == tier, "It does not begin with a Ranger: " + order);
        }
        helper.assertTrue(assembler.wrights().getStackInSlot(0).isEmpty() && assembler.order(2, 1) == 1 && assembler.orders().getLast().wright() == null && assembler.orders().getLast().target() == 1,
                "A Ranger with no Scout does not begin as a new Scout");
        helper.assertTrue(assembler.order(1, 1) == 1, "A new Scout was refused");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void waitingOrderDoesNotStopTheNext(GameTestHelper helper) {
        var assembler = assembler(helper, fake(helper));
        charge(assembler, FULL);
        put(assembler, WrightItem.tierStack(1));
        helper.assertTrue(assembler.order(2, 1) == 1 && assembler.order(1, 1) == 1, "Orders were not taken");
        load(assembler, 1, 1);
        run(assembler, 1);
        helper.assertTrue(assembler.job() != null && assembler.job().target() == 1, "The Scout did not go first");
        helper.assertTrue(assembler.waits(assembler.orders().getFirst()) == Wait.PARTS, "The Ranger does not wait for parts");
        load(assembler, 2, 1);
        // The first one is put down before the second comes.
        run(assembler, 2 * (2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks()) + AdvancedAssemblerBlockEntity.MOVE_TICKS + 10);
        helper.assertTrue(assembler.done().size() == 2 && assembler.orders().isEmpty(), "Not both were made: " + assembler.done());
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void noEnergyPausesWithoutLoss(GameTestHelper helper) {
        var assembler = assembler(helper, fake(helper));
        load(assembler, 2, 1);
        put(assembler, WrightItem.tierStack(1));
        assembler.order(2, 1);
        charge(assembler, WrightsConfig.assemblerEnergy(2) - 1);
        run(assembler, 50);
        helper.assertTrue(assembler.job() == null && assembler.waits(assembler.orders().getFirst()) == Wait.ENERGY && stock(assembler, PartSlot.CORE, 2) == 1,
                "It began or lost something without energy");
        charge(assembler, 1);
        run(assembler, 1);
        helper.assertTrue(assembler.job() != null && assembler.energy().getEnergyStored() == 0, "It did not begin when the energy came");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void fullOutputWaitsAndGoesOn(GameTestHelper helper) {
        var assembler = assembler(helper, fake(helper));
        charge(assembler, FULL);
        load(assembler, 1, 1);
        for (int slot = AdvancedAssemblerBlockEntity.OUT; slot < AdvancedAssemblerBlockEntity.WRIGHT_SLOTS; slot++) {
            assembler.wrights().setStackInSlot(slot, WrightItem.stack(Loadout.SCOUT, "Full " + slot, 1));
        }
        assembler.order(1, 1);
        run(assembler, 30);
        helper.assertTrue(assembler.job() == null && assembler.waits(assembler.orders().getFirst()) == Wait.ROOM, "It began with no room");
        assembler.wrights().setStackInSlot(AdvancedAssemblerBlockEntity.OUT, ItemStack.EMPTY);
        run(assembler, 1);
        helper.assertTrue(assembler.job() != null, "It did not go on when there was room");
        helper.succeed();
    }

    /** Old parts that do not fit in the stock come out with the finished wrights instead. */
    @GameTest(template = "test_empty")
    public static void oldPartsWithNoRoomComeOut(GameTestHelper helper) {
        var assembler = assembler(helper, fake(helper));
        charge(assembler, FULL);
        load(assembler, 2, 1);
        for (PartSlot part : PartSlot.values()) {
            assembler.stock().setStackInSlot(AdvancedAssemblerBlockEntity.slot(part, 1), new ItemStack(part.item(1), 64));
        }
        put(assembler, WrightItem.tierStack(1));
        assembler.order(2, 1);
        run(assembler, 2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks() + 5);
        // The Scout Chassis stays part of the Ranger, or comes out as the plan for its tier says.
        int loose = assembler.done().stream().filter(stack -> stack.getItem() instanceof WrightPartItem).mapToInt(ItemStack::getCount).sum();
        int expected = java.util.Arrays.stream(com.wrights.drone.AssemblyPlan.returns(Loadout.SCOUT, 2)).sum();
        helper.assertTrue(loose == expected, "Expected " + expected + " old parts, got " + assembler.done());
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void hyperAssemblyIsFaster(GameTestHelper helper) {
        var slow = fake(helper);
        var fast = fake(helper);
        research(helper, fast);
        for (ResearchNode node : ResearchNode.values()) {
            if (node != ResearchNode.ASSEMBLER_HYPER) {
                ResearchLedger.get(helper.getLevel().getServer()).finish(slow.getUUID(), node);
            }
        }
        for (var player : List.of(slow, fast)) {
            var assembler = assembler(helper, null);
            assembler.own(player.getUUID());
            charge(assembler, FULL);
            load(assembler, 1, 1);
            assembler.order(1, 1);
            run(assembler, 1);
            boolean hyper = player == fast;
            helper.assertTrue(assembler.hyper() == hyper && assembler.ticks() == (hyper ? WrightsConfig.assemblerHyperTicks() : WrightsConfig.assemblerAdvancedTicks()),
                    "Wrong speed: " + assembler.ticks());
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void researchIsNeededForTheTierNotOnlyTheBlock(GameTestHelper helper) {
        var player = fake(helper);
        var assembler = assembler(helper, null);
        assembler.own(player.getUUID());
        put(assembler, WrightItem.tierStack(1));
        helper.assertTrue(assembler.missingResearch(1, null) == null && assembler.order(1, 1) == 1, "A Scout needs research");
        helper.assertTrue(assembler.missingResearch(2, null) != null && assembler.order(2, 1) == 0, "A Ranger was ordered with no research");
        for (PartSlot part : PartSlot.values()) {
            ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), Research.partNode(part, 2));
        }
        helper.assertTrue(assembler.missingResearch(2, null) == null && assembler.order(2, 1) == 1, "A researched Ranger was refused: " + assembler.missingResearch(2, null));
        helper.succeed();
    }

    // ------------------------------------------------------------------ nothing is lost, nothing is doubled

    @GameTest(template = "test_empty")
    public static void breakDuringWorkDropsWrightAndParts(GameTestHelper helper) {
        breakAt(helper, 10, 1);
    }

    @GameTest(template = "test_empty")
    public static void breakInTheMiddleDropsWrightAndParts(GameTestHelper helper) {
        breakAt(helper, 60, 1);
    }

    @GameTest(template = "test_empty")
    public static void breakWhileItLeavesDropsTheFinishedWright(GameTestHelper helper) {
        breakAt(helper, AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks() + 10, 2);
    }

    /** Three named Scouts are ordered as Rangers with parts for all. It is broken after that many ticks, with the first at the given tier. */
    private static void breakAt(GameTestHelper helper, int ticks, int firstTier) {
        var assembler = assembler(helper, fake(helper));
        charge(assembler, FULL);
        load(assembler, 2, 3);
        put(assembler, WrightItem.stack(Loadout.SCOUT, "Trio", 3));
        helper.assertTrue(assembler.order(2, 3) == 3, "Orders were not taken");
        run(assembler, ticks);
        helper.assertTrue(assembler.job() != null && assembler.orders().size() == 2, "Not in the middle of the first");
        // Two of the Scouts wait in the queue, and one more is in the slot.
        put(assembler, WrightItem.tierStack(1));
        BlockPos pos = assembler.getBlockPos();
        helper.getLevel().destroyBlock(pos, true);
        helper.assertTrue(AssemblerPlaces.get(helper.getLevel().getServer()).of(assembler.owner()).isEmpty(), "The place is still remembered");
        Map<String, Integer> found = drops(helper, pos);
        Map<String, Integer> expected = new HashMap<>();
        expected.put("wrights:advanced_assembler", 1);
        expected.put("wright 1", firstTier == 1 ? 4 : 3);
        if (firstTier == 2) {
            expected.put("wright 2", 1);
        }
        for (PartSlot part : PartSlot.values()) {
            expected.put(id(part.item(2)), part.perWright() * (firstTier == 1 ? 3 : 2));
        }
        if (firstTier == 2) {
            int[] returned = com.wrights.drone.AssemblyPlan.returns(Loadout.SCOUT, 2);
            for (PartSlot part : PartSlot.values()) {
                if (returned[part.ordinal()] > 0) {
                    expected.put(id(part.item(1)), returned[part.ordinal()]);
                }
            }
        }
        helper.assertTrue(found.equals(expected), "Dropped " + found + ", not " + expected);
        helper.succeed();
    }

    private static String id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    static Map<String, Integer> drops(GameTestHelper helper, BlockPos pos) {
        Map<String, Integer> found = new HashMap<>();
        for (ItemEntity entity : helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3))) {
            ItemStack stack = entity.getItem();
            String key = stack.getItem() instanceof WrightItem ? "wright " + WrightItem.parts(stack).chassis() : id(stack.getItem());
            found.merge(key, stack.getCount(), Integer::sum);
            entity.discard();
        }
        return found;
    }

    @GameTest(template = "test_empty")
    public static void cancelGivesEverythingBack(GameTestHelper helper) {
        var assembler = assembler(helper, fake(helper));
        charge(assembler, FULL);
        load(assembler, 2, 1);
        put(assembler, WrightItem.stack(Loadout.SCOUT, "Pair", 2));
        assembler.order(2, 2);
        run(assembler, 50);
        helper.assertTrue(assembler.job() != null, "Did not begin");
        helper.assertTrue(assembler.cancel(assembler.job().id()) && assembler.cancel(assembler.orders().getFirst().id()), "Could not cancel");
        helper.assertTrue(assembler.energy().getEnergyStored() == FULL, "The energy did not come back");
        for (PartSlot part : PartSlot.values()) {
            helper.assertTrue(stock(assembler, part, 2) == part.perWright(), "Parts did not come back: " + part);
        }
        ItemStack back = assembler.wrights().getStackInSlot(AdvancedAssemblerBlockEntity.OUT);
        helper.assertTrue(assembler.done().size() == 1 && back.getCount() == 2 && WrightItem.parts(back).equals(Loadout.SCOUT), "Got back " + assembler.done());
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void reloadKeepsQueue(GameTestHelper helper) {
        var level = helper.getLevel();
        var assembler = assembler(helper, fake(helper));
        charge(assembler, FULL);
        load(assembler, 2, 2);
        put(assembler, WrightItem.stack(Loadout.SCOUT, "Pair", 2));
        assembler.order(2, 2);
        run(assembler, 70);
        int energy = assembler.energy().getEnergyStored();
        var tag = assembler.saveWithFullMetadata(level.registryAccess());
        BlockPos pos = assembler.getBlockPos();
        level.removeBlockEntity(pos);
        level.setBlockEntity(BlockEntity.loadStatic(pos, level.getBlockState(pos), tag, level.registryAccess()));
        var loaded = (AdvancedAssemblerBlockEntity) level.getBlockEntity(pos);
        helper.assertTrue(loaded != assembler && loaded.mode() == Mode.WORKING && loaded.orders().size() == 1 && loaded.job().target() == 2
                && loaded.energy().getEnergyStored() == energy && stock(loaded, PartSlot.ROTOR, 2) == 4, "The job or the queue was not saved");
        run(loaded, 2 * (2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks()));
        ItemStack made = loaded.wrights().getStackInSlot(AdvancedAssemblerBlockEntity.OUT);
        helper.assertTrue(made.getCount() == 2 && WrightItem.parts(made).chassis() == 2 && "Pair".equals(WrightItem.nameOf(made)), "Made " + loaded.done());
        // Cancelling after a reload must still give the energy back.
        load(loaded, 3, 1);
        put(loaded, WrightItem.tierStack(2));
        loaded.order(3, 1);
        int before = loaded.energy().getEnergyStored();
        run(loaded, 5);
        var again = loaded.saveWithFullMetadata(level.registryAccess());
        level.removeBlockEntity(pos);
        level.setBlockEntity(BlockEntity.loadStatic(pos, level.getBlockState(pos), again, level.registryAccess()));
        loaded = (AdvancedAssemblerBlockEntity) level.getBlockEntity(pos);
        helper.assertTrue(loaded.cancel(loaded.job().id()) && loaded.energy().getEnergyStored() == before, "The paid energy was not saved");
        helper.succeed();
    }

    // ------------------------------------------------------------------ pipes and placing

    @GameTest(template = "test_empty")
    public static void pipesFillTheStockAndEmptyTheOutput(GameTestHelper helper) {
        var assembler = assembler(helper, fake(helper));
        BlockPos pos = assembler.getBlockPos();
        for (Direction side : Direction.values()) {
            var pipe = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, pos, side);
            ItemStack core = new ItemStack(PartSlot.CORE.item(4));
            ItemStack left = net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(pipe, core, false);
            helper.assertTrue(left.isEmpty(), "No Core in from " + side);
            helper.assertTrue(net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(pipe, new ItemStack(Items.DIRT), false).getCount() == 1, "Dirt went in");
            helper.assertTrue(net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(pipe, WrightItem.tierStack(1), false).getCount() == 1, "A wright went in by pipe");
        }
        helper.assertTrue(stock(assembler, PartSlot.CORE, 4) == 6, "Not all Cores are in the stock");
        assembler.wrights().setStackInSlot(AdvancedAssemblerBlockEntity.OUT, WrightItem.tierStack(3));
        put(assembler, WrightItem.tierStack(1));
        for (Direction side : Direction.values()) {
            var pipe = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, pos, side);
            int out = 0;
            for (int slot = 0; slot < pipe.getSlots(); slot++) {
                out += pipe.extractItem(slot, 64, true).getCount();
            }
            helper.assertTrue(out == (side == Direction.DOWN ? 1 : 0), side + " gives " + out);
        }
        var cable = helper.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, pos, Direction.NORTH);
        helper.assertTrue(cable.receiveEnergy(500, false) == 500 && cable.extractEnergy(500, false) == 0, "Energy does not only go in");
        helper.succeed();
    }

    // ------------------------------------------------------------------ research and crafting

    @GameTest(template = "test_empty")
    public static void aTempestPlayerCanMakeTheAdvancedAssembler(GameTestHelper helper) {
        var player = fake(helper, false);
        var made = new ItemStack(ModBlocks.ADVANCED_ASSEMBLER_ITEM.get());
        helper.assertTrue(ResearchCrafting.lockedFor(player, made, null) == ResearchNode.ADVANCED_ASSEMBLER, "It is not locked");
        WrightsGameTestsParts.finish(helper, player, ResearchNode.ADVANCED_ASSEMBLER);
        helper.assertTrue(!Research.has(player, ResearchNode.CORE_TEMPEST) && !Research.has(player, ResearchNode.CHASSIS_TEMPEST),
                "The test player has more than the project needs");
        var all = new java.util.LinkedHashSet<Item>();
        WrightsGameTestsParts.walk(helper, made.getItem(), new java.util.LinkedHashSet<>(), all);
        helper.assertTrue(all.contains(item("wrights:resonance_crystal")) && all.contains(item("wrights:basic_assembler")), "It is made of " + all);
        for (Item each : all) {
            ResearchNode left = ResearchCrafting.lockedFor(player, new ItemStack(each), null);
            helper.assertTrue(left == null, each + " still needs " + left);
        }
        // The crystal has no recipe: a Crystal Grower grows it, and asks for its owner, who may be away.
        helper.assertTrue(ResearchCrafting.mayMake(helper.getLevel().getServer(), player.getUUID(), item("wrights:resonance_crystal")),
                "Their Crystal Grower does not grow the crystal");
        helper.succeed();
    }

    // ------------------------------------------------------------------ ports

    @GameTest(template = "test_empty")
    public static void sentWrightLeavesPortAndReturnsUpgraded(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            var port = port(helper, player);
            port.setSwarm(Swarm.EMPTY.addUnit(Loadout.SCOUT, "Berta").addUnit(Loadout.SCOUT, "Ann"));
            int energy = power(port);
            var home = home(helper, player, port);
            UUID berta = port.swarm().units().getFirst().id();
            helper.assertTrue(AssemblyTransfers.send(player, home, berta) == Send.SENT, "Was not sent");
            helper.assertTrue(port.swarm().units().size() == 1 && "Ann".equals(port.swarm().units().getFirst().name()), "The wrong wright left the port");
            helper.assertTrue(AssemblyTransfers.send(player, home, berta) == Send.NOTHING_TO_DO, "It was sent twice");
            helper.assertTrue(assembler.orders().size() == 1 && assembler.waits(assembler.orders().getFirst()) == Wait.PARTS, "It is not in the queue");
            load(assembler, 2, 1);
            charge(assembler, FULL);
            run(assembler, 2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks() + 5);
            var back = port.swarm().units().stream().filter(unit -> unit.name().equals("Berta")).findFirst().orElse(null);
            helper.assertTrue(back != null && back.parts().equals(new Loadout(2, 2, 2, 2)) && port.swarm().units().size() == 2, "In the port: " + port.swarm());
            helper.assertTrue(assembler.done().isEmpty() && power(port) == energy, "It is in two places, or the port lost energy");
        });
    }

    @GameTest(template = "test_empty")
    public static void personalPortWrightComesHome(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            ItemStack port = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
            Swarm.write(port, Swarm.EMPTY.addUnit(Loadout.SCOUT, "Berta"));
            player.getInventory().setItem(3, port);
            var spot = WrightportPlaces.list(player).getFirst();
            var home = Hangar.personal(player.getUUID(), spot.kind(), spot.index());
            helper.assertTrue(AssemblyTransfers.sendBay(player, home, 0) == Send.SENT, "Was not sent");
            // The player moves the port to another slot meanwhile.
            player.getInventory().setItem(20, player.getInventory().removeItemNoUpdate(3));
            helper.assertTrue(Swarm.from(player.getInventory().getItem(20)).units().isEmpty(), "It is still in the port");
            load(assembler, 2, 1);
            charge(assembler, FULL);
            run(assembler, 2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks() + 5);
            var units = Swarm.from(player.getInventory().getItem(20)).units();
            helper.assertTrue(units.size() == 1 && units.getFirst().parts().chassis() == 2 && units.getFirst().name().equals("Berta"), "In the port: " + units);
        });
    }

    @GameTest(template = "test_empty")
    public static void fullPortKeepsWrightInAssembler(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            var port = port(helper, player);
            port.setSwarm(Swarm.EMPTY.addUnit(Loadout.SCOUT, "Berta"));
            helper.assertTrue(AssemblyTransfers.sendBay(player, home(helper, player, port), 0) == Send.SENT, "Was not sent");
            Swarm full = port.swarm();
            while (full.room() > 0) {
                full = full.addUnit(Loadout.SCOUT, "");
            }
            port.setSwarm(full);
            load(assembler, 2, 1);
            load(assembler, 1, 1);
            charge(assembler, FULL);
            assembler.order(1, 1);
            run(assembler, 2 * (2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks()) + 15);
            helper.assertTrue(assembler.homeward().size() == 1 && port.swarm().equals(full), "It did not wait");
            helper.assertTrue(assembler.done().size() == 2 && assembler.orders().isEmpty() && assembler.job() == null, "It stopped the queue");
            port.setSwarm(full.removeUnit(0));
            run(assembler, 10);
            helper.assertTrue(assembler.homeward().isEmpty() && port.swarm().room() == 0, "It did not go home when there was room");
            helper.assertTrue(port.swarm().units().stream().filter(unit -> unit.name().equals("Berta")).count() == 1, "Not one Berta at home");
            // One that waits can also be taken by hand.
            port.setSwarm(Swarm.EMPTY.addUnit(Loadout.SCOUT, "Carl"));
            AssemblyTransfers.sendBay(player, home(helper, player, port), 0);
            helper.getLevel().destroyBlock(port.getBlockPos(), false);
            load(assembler, 2, 1);
            run(assembler, 2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks() + 5);
            helper.assertTrue(assembler.homeward().size() == 1, "Carl did not wait for the broken port");
            helper.assertTrue(assembler.take(player, assembler.homeward().getFirst().id()) && assembler.done().size() == 1, "Could not take Carl");
            helper.assertTrue(player.getInventory().items.stream().filter(stack -> "Carl".equals(WrightItem.nameOf(stack))).count() == 1, "Carl is not in the inventory");
        });
    }

    @GameTest(template = "test_empty")
    public static void sendingIsRefusedWithAReason(GameTestHelper helper) {
        online(helper, player -> {
            var port = port(helper, player);
            port.setSwarm(Swarm.EMPTY.addUnit(Loadout.SCOUT, "Berta").addUnit(new Loadout(5, 5, 5, 5), "Top"));
            var home = home(helper, player, port);
            Swarm before = port.swarm();
            helper.assertTrue(AssemblyTransfers.sendBay(player, home, 0) == Send.NO_ASSEMBLER, "Sent with no assembler");
            helper.assertTrue(AssemblyTransfers.sendBay(player, home, 1) == Send.NOTHING_TO_DO, "An Apex was sent");
            helper.assertTrue(AssemblyTransfers.refusal(Loadout.SCOUT, true, node -> true) == Send.AWAY, "One on a job is not refused");
            helper.assertTrue(AssemblyTransfers.refusal(Loadout.SCOUT, false, node -> node != ResearchNode.ADVANCED_ASSEMBLER) == Send.NOT_RESEARCHED,
                    "Not refused without the assembler's project");
            helper.assertTrue(AssemblyTransfers.refusal(Loadout.SCOUT, false, node -> node != ResearchNode.CORE_RANGER) == Send.NOT_RESEARCHED,
                    "Not refused without the Ranger Core");
            var far = GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(AT).offset(100_000, 0, 0));
            AssemblerPlaces.get(player.level().getServer()).remember(player.getUUID(), far);
            helper.assertTrue(AssemblyTransfers.sendBay(player, home, 0) == Send.NOT_LOADED, "Sent to a place that is not loaded");
            AssemblerPlaces.get(player.level().getServer()).forget(far);
            var assembler = assembler(helper, player);
            for (int i = 0; i < AssemblyQueue.MAX; i++) {
                assembler.order(1, 1);
            }
            helper.assertTrue(assembler.orders().size() == AssemblyQueue.MAX && AssemblyTransfers.sendBay(player, home, 0) == Send.QUEUE_FULL, "Sent to a full queue");
            helper.assertTrue(port.swarm().equals(before), "A refused wright left the port");
            // Somebody else's port is not theirs to send from.
            port.assignOwner(UUID.randomUUID());
            assembler.cancel(assembler.orders().getFirst().id());
            helper.assertTrue(AssemblyTransfers.sendBay(player, home, 0) == Send.NOTHING_TO_DO && port.swarm().equals(before), "Sent from another player's port");
        });
    }

    /** The port tells what is missing before a wright is sent: nothing linked, so only the stock counts. */
    @GameTest(template = "test_empty")
    public static void thePortSaysWhatIsMissing(GameTestHelper helper) {
        online(helper, player -> {
            var none = AssemblyTransfers.check(player, Loadout.SCOUT);
            helper.assertTrue(none.refusal() == Send.NO_ASSEMBLER && none.target() == 2 && lacks(none.missing(), 4, 1, 1, 1), "With no assembler: " + none);
            var far = GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(AT).offset(100_000, 0, 0));
            AssemblerPlaces.get(player.level().getServer()).remember(player.getUUID(), far);
            helper.assertTrue(AssemblyTransfers.check(player, Loadout.SCOUT).refusal() == Send.NOT_LOADED, "It does not say the assembler is not loaded");
            AssemblerPlaces.get(player.level().getServer()).forget(far);
            var assembler = assembler(helper, player);
            hand(assembler, PartSlot.ROTOR, 2, 3);
            hand(assembler, PartSlot.CORE, 2, 1);
            hand(assembler, PartSlot.CHASSIS, 1, 5);
            var some = AssemblyTransfers.check(player, Loadout.SCOUT);
            helper.assertTrue(some.refusal() == null && lacks(some.missing(), 1, 1, 0, 1) && lacks(some.ordered(), 0, 0, 0, 0), "With some parts: " + some);
            helper.assertTrue(some.missingParts().stream().mapToInt(ItemStack::getCount).sum() == 3 && some.missingParts().stream().allMatch(part -> ((WrightPartItem) part.getItem()).tier() == 2),
                    "Shown: " + some.missingParts());
            load(assembler, 2, 1);
            helper.assertTrue(lacks(AssemblyTransfers.check(player, Loadout.SCOUT).missing(), 0, 0, 0, 0), "Something is missing though all is there");
            // One before it in line uses the only kit and head.
            put(assembler, WrightItem.tierStack(1));
            assembler.order(2, 1);
            var second = AssemblyTransfers.check(player, Loadout.SCOUT);
            helper.assertTrue(lacks(second.missing(), 1, 1, 0, 1), "Counted parts that are spoken for: " + second);
            // One that has the kit and rotors already needs a core, of which one is left, and a head.
            var half = AssemblyTransfers.check(player, new Loadout(2, 1, 1, 2));
            helper.assertTrue(lacks(half.missing(), 0, 0, 0, 1), "For a half finished Ranger: " + half);
            helper.assertTrue(AssemblyTransfers.check(player, new Loadout(5, 5, 5, 5)).refusal() == Send.NOTHING_TO_DO, "An Apex has a next tier");
            clear(assembler);
            while (!assembler.full()) {
                assembler.order(1, 1);
            }
            helper.assertTrue(AssemblyTransfers.check(player, Loadout.SCOUT).refusal() == Send.QUEUE_FULL, "It does not say the queue is full");
            var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), helper.getLevel().registryAccess());
            for (var each : List.of(none, some, second)) {
                com.wrights.drone.UpgradeCheck.STREAM_CODEC.encode(buf, each);
                helper.assertTrue(com.wrights.drone.UpgradeCheck.STREAM_CODEC.decode(buf).equals(each) && buf.readableBytes() == 0, "Changed on the way to the client: " + each);
            }
        });
    }

    /** Counts by {@link PartSlot}: rotors, kits, cores and heads. */
    static boolean lacks(List<Integer> counts, int rotors, int kits, int cores, int heads) {
        return counts.get(PartSlot.ROTOR.ordinal()) == rotors && counts.get(PartSlot.CHASSIS.ordinal()) == kits
                && counts.get(PartSlot.CORE.ordinal()) == cores && counts.get(PartSlot.FABRICATOR.ordinal()) == heads;
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void thePortCountsWhatAe2HasAndMakes(GameTestHelper helper) {
        if (!DigitalNetworks.ae2Loaded()) {
            helper.succeed();
            return;
        }
        portAsks(helper, DigitalLink.Kind.AE2, pos -> WrightsGameTestsAe2Network.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(PartSlot.ROTOR.item(2))));
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void thePortCountsWhatRefinedStorageHasAndMakes(GameTestHelper helper) {
        if (!DigitalNetworks.rsLoaded()) {
            helper.succeed();
            return;
        }
        portAsks(helper, DigitalLink.Kind.RS, pos -> WrightsGameTestsRsNetwork.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(PartSlot.ROTOR.item(2))));
    }

    /** One rotor in the assembler and one in the network, which can make the other two; a core in the network; no kit or head anywhere. */
    private static void portAsks(GameTestHelper helper, DigitalLink.Kind kind, Consumer<BlockPos> network) {
        var player = login(helper);
        var assembler = assembler(helper, player);
        BlockPos pos = helper.absolutePos(new BlockPos(5, 1, 5));
        network.accept(pos);
        var link = new DigitalLink(kind, GlobalPos.of(helper.getLevel().dimension(), pos));
        SchematicLibrary.get(player.level().getServer()).setDigital(player.getUUID(), link);
        hand(assembler, PartSlot.ROTOR, 2, 1);
        helper.runAfterDelay(60, () -> {
            into(player, link, new ItemStack(PartSlot.ROTOR.item(2)));
            into(player, link, new ItemStack(PartSlot.CORE.item(2)));
        });
        helper.runAfterDelay(70, () -> {
            var check = AssemblyTransfers.check(player, Loadout.SCOUT);
            helper.getLevel().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            var gone = AssemblyTransfers.check(player, Loadout.SCOUT);
            logout(player);
            helper.assertTrue(check.refusal() == null && lacks(check.missing(), 0, 1, 0, 1) && lacks(check.ordered(), 2, 0, 0, 0), "With " + kind + ": " + check);
            helper.assertTrue(lacks(gone.missing(), 3, 1, 1, 1) && lacks(gone.ordered(), 0, 0, 0, 0), "After " + kind + " went away: " + gone);
            helper.assertTrue(assembler.orders().isEmpty() && stock(assembler, PartSlot.ROTOR, 2) == 1, "Asking changed something");
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 500)
    public static void ae2WithoutPowerIsNotLinked(GameTestHelper helper) {
        if (!DigitalNetworks.ae2Loaded()) {
            helper.succeed();
            return;
        }
        BlockPos pos = helper.absolutePos(new BlockPos(5, 1, 5));
        WrightsGameTestsAe2Network.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(PartSlot.ROTOR.item(2)));
        noPower(helper, DigitalLink.Kind.AE2, pos, () -> helper.getLevel().setBlockAndUpdate(pos.south(), Blocks.AIR.defaultBlockState()),
                () -> place(helper, pos.south(), "ae2:creative_energy_cell"));
    }

    @GameTest(template = "test_empty", timeoutTicks = 500)
    public static void refinedStorageWithoutPowerIsNotLinked(GameTestHelper helper) {
        if (!DigitalNetworks.rsLoaded()) {
            helper.succeed();
            return;
        }
        BlockPos pos = helper.absolutePos(new BlockPos(5, 1, 5));
        WrightsGameTestsRsNetwork.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(PartSlot.ROTOR.item(2)));
        // An ordinary controller, which starts empty and is filled through its energy side.
        noPower(helper, DigitalLink.Kind.RS, pos, () -> place(helper, pos, "refinedstorage:controller"),
                () -> helper.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, pos, Direction.UP).receiveEnergy(1000, false));
    }

    /** Works, loses its power, and works again when it is back. */
    private static void noPower(GameTestHelper helper, DigitalLink.Kind kind, BlockPos pos, Runnable off, Runnable on) {
        var level = helper.getLevel();
        var player = login(helper);
        var assembler = assembler(helper, player);
        var link = new DigitalLink(kind, GlobalPos.of(level.dimension(), pos));
        SchematicLibrary.get(level.getServer()).setDigital(player.getUUID(), link);
        helper.runAfterDelay(60, () -> {
            into(player, link, new ItemStack(PartSlot.CORE.item(2)));
            helper.assertTrue(assembler.look().online() && DigitalNetworks.trouble(level, link) == Trouble.NONE, kind + " is not linked with power");
            off.run();
        });
        helper.runAfterDelay(200, () -> {
            var look = assembler.look();
            helper.assertTrue(!DigitalNetworks.online(level, link) && !look.online(), kind + " without power passes for linked");
            helper.assertTrue(look.kind() == kind && look.trouble() == Trouble.UNPOWERED, "The screen is not told that " + kind + " has no power");
            helper.assertTrue(lacks(AssemblyTransfers.check(player, Loadout.SCOUT).missing(), 4, 1, 1, 1), "Counts parts in " + kind + " without power");
            on.run();
        });
        helper.runAfterDelay(300, () -> {
            boolean back = assembler.look().online() && lacks(AssemblyTransfers.check(player, Loadout.SCOUT).missing(), 0, 1, 0, 1);
            var check = AssemblyTransfers.check(player, Loadout.SCOUT);
            logout(player);
            helper.assertTrue(back, kind + " is not back with its power: " + check);
            helper.succeed();
        });
    }

    /** An access point that touches no network has a grid of its own. It must not pass for a link to one. */
    @GameTest(template = "test_empty", timeoutTicks = 300)
    public static void accessPointWithoutNetworkIsNotLinked(GameTestHelper helper) {
        if (!DigitalNetworks.ae2Loaded()) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var player = login(helper);
        var assembler = assembler(helper, player);
        BlockPos core = helper.absolutePos(new BlockPos(5, 1, 5));
        WrightsGameTestsAe2Network.build(helper, core, new ItemStack(Items.STONE), new ItemStack(PartSlot.ROTOR.item(2)));
        level.setBlockAndUpdate(core.west(), Blocks.AIR.defaultBlockState());
        var facing = net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
        place(helper, core.west(), "ae2:wireless_access_point");
        // Its plug is on the side it faces away from. Turned north, it does not touch the controller.
        level.setBlockAndUpdate(core.west(), level.getBlockState(core.west()).setValue(facing, Direction.NORTH));
        var link = new DigitalLink(DigitalLink.Kind.AE2, GlobalPos.of(level.dimension(), core.west()));
        SchematicLibrary.get(level.getServer()).setDigital(player.getUUID(), link);
        helper.runAfterDelay(60, () -> {
            var look = assembler.look();
            helper.assertTrue(!DigitalNetworks.online(level, link) && !look.online(), "An access point alone passes for a network");
            helper.assertTrue(DigitalNetworks.trouble(level, link) == Trouble.UNWIRED && look.trouble() == Trouble.UNWIRED && look.kind() == DigitalLink.Kind.AE2, "The screen is not told that the access point has no network");
            level.setBlockAndUpdate(core.west(), level.getBlockState(core.west()).setValue(facing, Direction.WEST));
        });
        helper.runAfterDelay(140, () -> {
            var look = assembler.look();
            logout(player);
            helper.assertTrue(DigitalNetworks.online(level, link) && DigitalNetworks.trouble(level, link) == Trouble.NONE && look.online() && look.trouble() == Trouble.NONE, "Not linked when it is joined to the controller");
            helper.succeed();
        });
    }

    /** The button of the hangar, of the ports in the Shift menu and of the personal port, each with its own way in. */
    @GameTest(template = "test_empty")
    public static void theUpgradeButtonWorksInEveryPort(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            var port = port(helper, player);
            port.setSwarm(Swarm.EMPTY.addUnit(Loadout.SCOUT, "Ann").addUnit(Loadout.SCOUT, "Berta"));
            var menu = new com.wrights.menu.WrightportMenu(1, player.getInventory(), port.getBlockPos());
            player.containerMenu = menu;
            com.wrights.drone.WrightportOps.apply(player, menu, com.wrights.drone.HangarOps.SEND, 0);
            player.containerMenu = player.inventoryMenu;
            helper.assertTrue(assembler.orders().size() == 1 && "Berta".equals(port.swarm().units().getFirst().name()), "The hangar did not send Ann");
            String dimension = Ids.of(helper.getLevel().dimension()).toString();
            com.wrights.drone.PlacedPortManage.edit(player, dimension, port.getBlockPos(), com.wrights.drone.HangarOps.SEND, 0);
            helper.assertTrue(assembler.orders().size() == 2 && port.swarm().units().isEmpty(), "The list of ports did not send Berta");
            ItemStack personal = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
            Swarm.write(personal, Swarm.EMPTY.addUnit(Loadout.SCOUT, "Carl"));
            player.getInventory().setItem(3, personal);
            var spot = WrightportPlaces.list(player).getFirst();
            com.wrights.drone.HangarOps.editPort(player, spot.kind(), spot.index(), com.wrights.drone.HangarOps.SEND, 0);
            helper.assertTrue(assembler.orders().size() == 3 && Swarm.from(player.getInventory().getItem(3)).units().isEmpty(), "The personal port did not send Carl");
        });
    }

    /** While the owner is away a finished wright waits, and goes home when they are back. */
    @GameTest(template = "test_empty")
    public static void wrightWaitsForItsOwner(GameTestHelper helper) {
        var player = login(helper);
        research(helper, player);
        var assembler = assembler(helper, player);
        var port = port(helper, player);
        port.setSwarm(Swarm.EMPTY.addUnit(Loadout.SCOUT, "Berta"));
        AssemblyTransfers.sendBay(player, home(helper, player, port), 0);
        load(assembler, 2, 1);
        charge(assembler, FULL);
        logout(player);
        run(assembler, 2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks() + 15);
        helper.assertTrue(assembler.homeward().size() == 1 && port.swarm().units().isEmpty(), "It did not wait for its owner");
        helper.succeed();
    }

    // ------------------------------------------------------------------ digital storage

    @GameTest(template = "test_empty", timeoutTicks = 500)
    public static void missingPartsAreOrderedOnceFromAe2(GameTestHelper helper) {
        if (!DigitalNetworks.ae2Loaded()) {
            helper.succeed();
            return;
        }
        ordered(helper, DigitalLink.Kind.AE2, pos -> WrightsGameTestsAe2Network.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(PartSlot.ROTOR.item(1))));
    }

    @GameTest(template = "test_empty", timeoutTicks = 500)
    public static void missingPartsAreOrderedOnceFromRefinedStorage(GameTestHelper helper) {
        if (!DigitalNetworks.rsLoaded()) {
            helper.succeed();
            return;
        }
        ordered(helper, DigitalLink.Kind.RS, pos -> WrightsGameTestsRsNetwork.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(PartSlot.ROTOR.item(1))));
    }

    /**
     * A new Scout, with all but its rotors in the network and a pattern for those. The four stones for them must turn up at
     * the machine once and no more; when the rotors are put into the network the Scout is built.
     */
    private static void ordered(GameTestHelper helper, DigitalLink.Kind kind, Consumer<BlockPos> network) {
        var level = helper.getLevel();
        var player = login(helper);
        research(helper, player);
        var assembler = assembler(helper, player);
        BlockPos pos = helper.absolutePos(new BlockPos(5, 1, 5));
        network.accept(pos);
        var link = new DigitalLink(kind, GlobalPos.of(level.dimension(), pos));
        SchematicLibrary.get(level.getServer()).setDigital(player.getUUID(), link);
        charge(assembler, FULL);
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(DigitalNetworks.online(level, link), kind + " is not online");
            helper.assertTrue(DigitalNetworks.insert(player, level, link, new ItemStack(Items.STONE, 64)) == 64, "No stone in");
            for (PartSlot part : List.of(PartSlot.CORE, PartSlot.CHASSIS, PartSlot.FABRICATOR)) {
                helper.assertTrue(DigitalNetworks.insert(player, level, link, new ItemStack(part.item(1))) == 1, "No " + part + " in");
            }
            helper.assertTrue(assembler.look().online() && assembler.look().kind() == kind
                    && assembler.look().craftable()[AdvancedAssemblerBlockEntity.slot(PartSlot.ROTOR, 1)], "The screen is not told of the pattern");
            assembler.order(1, 1);
        });
        helper.runAfterDelay(260, () -> {
            // About ten rounds of looking at the network have gone by.
            var chest = level.getCapability(Capabilities.ItemHandler.BLOCK, pos.above(2), Direction.UP);
            int stones = 0;
            for (int slot = 0; slot < chest.getSlots(); slot++) {
                stones += chest.getStackInSlot(slot).getCount();
            }
            helper.assertTrue(stones == 4, kind + " was asked for " + stones + " rotors, not 4");
            helper.assertTrue(stock(assembler, PartSlot.CORE, 1) == 1 && stock(assembler, PartSlot.CHASSIS, 1) == 1 && assembler.job() == null, "What it holds was not fetched");
            DigitalNetworks.insert(player, level, link, new ItemStack(PartSlot.ROTOR.item(1), 4));
        });
        helper.runAfterDelay(330, () -> {
            boolean begun = assembler.job() != null || !assembler.done().isEmpty();
            logout(player);
            helper.assertTrue(begun, "It did not begin when the rotors came");
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 500)
    public static void handAndAe2SupplyTheSameWright(GameTestHelper helper) {
        if (!DigitalNetworks.ae2Loaded()) {
            helper.succeed();
            return;
        }
        bothWays(helper, DigitalLink.Kind.AE2, pos -> WrightsGameTestsAe2Network.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(PartSlot.ROTOR.item(1))));
    }

    @GameTest(template = "test_empty", timeoutTicks = 500)
    public static void handAndRefinedStorageSupplyTheSameWright(GameTestHelper helper) {
        if (!DigitalNetworks.rsLoaded()) {
            helper.succeed();
            return;
        }
        bothWays(helper, DigitalLink.Kind.RS, pos -> WrightsGameTestsRsNetwork.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(PartSlot.ROTOR.item(1))));
    }

    /** Parts from the network alone, from both at once, a cancel, a slow craft in front of a ready order, and the network going away. */
    private static void bothWays(GameTestHelper helper, DigitalLink.Kind kind, Consumer<BlockPos> network) {
        var level = helper.getLevel();
        var player = login(helper);
        research(helper, player);
        var assembler = assembler(helper, player);
        BlockPos pos = helper.absolutePos(new BlockPos(5, 1, 5));
        network.accept(pos);
        var link = new DigitalLink(kind, GlobalPos.of(level.dimension(), pos));
        SchematicLibrary.get(level.getServer()).setDigital(player.getUUID(), link);
        charge(assembler, FULL);
        int whole = 20 + 2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks() + 5;
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(DigitalNetworks.online(level, link), kind + " is not online");
            into(player, link, new ItemStack(Items.STONE, 64));
        });
        helper.runAfterDelay(65, () -> {
            Consumer<ItemStack> into = stack -> helper.assertTrue(DigitalNetworks.insert(player, level, link, stack.copy()) == stack.getCount(), "Not in " + kind + ": " + stack);
            // Counted by taking it out and back: AE2 brings its own count up to date only once a tick.
            java.util.function.ToIntFunction<Item> held = item -> {
                int count = (int) DigitalNetworks.extract(player, level, link, item, 1000);
                if (count > 0) {
                    into.accept(new ItemStack(item, count));
                }
                return count;
            };
            // The network alone, for a new wright and then for its next tier.
            for (PartSlot part : PartSlot.values()) {
                into.accept(new ItemStack(part.item(1), part == PartSlot.ROTOR ? 7 : 1));
                into.accept(new ItemStack(part.item(2), part.perWright()));
            }
            assembler.order(1, 1);
            run(assembler, whole);
            helper.assertTrue(assembler.done().size() == 1 && held.applyAsInt(PartSlot.ROTOR.item(1)) == 3 && held.applyAsInt(PartSlot.CORE.item(1)) == 0,
                    "From " + kind + " alone: " + assembler.done() + ", rotors left " + held.applyAsInt(PartSlot.ROTOR.item(1)));
            put(assembler, assembler.wrights().extractItem(AdvancedAssemblerBlockEntity.OUT, 1, false));
            helper.assertTrue(assembler.order(2, 1) == 1, "The Ranger was not ordered");
            run(assembler, whole);
            helper.assertTrue(WrightItem.parts(assembler.done().getFirst()).equals(new Loadout(2, 2, 2, 2)) && held.applyAsInt(PartSlot.ROTOR.item(2)) == 0,
                    "No Ranger from " + kind + ": " + WrightItem.parts(assembler.done().getFirst()) + ", " + assembler.mode() + ", lacks " + assembler.orders().stream().map(assembler::missing).toList()
                    + ", rotors left " + held.applyAsInt(PartSlot.ROTOR.item(2)));
            // Three rotors and a core by hand. The network has the rest, and more cores than are needed.
            clear(assembler);
            hand(assembler, PartSlot.ROTOR, 1, 3);
            hand(assembler, PartSlot.CORE, 1, 1);
            into.accept(new ItemStack(PartSlot.CORE.item(1), 5));
            into.accept(new ItemStack(PartSlot.CHASSIS.item(1)));
            into.accept(new ItemStack(PartSlot.FABRICATOR.item(1)));
            assembler.order(1, 1);
            run(assembler, whole);
            helper.assertTrue(assembler.done().size() == 1 && held.applyAsInt(PartSlot.ROTOR.item(1)) == 2 && held.applyAsInt(PartSlot.CORE.item(1)) == 5
                    && held.applyAsInt(PartSlot.CHASSIS.item(1)) == 0, "Hand first, then " + kind + ": rotors left " + held.applyAsInt(PartSlot.ROTOR.item(1)));
            for (PartSlot part : PartSlot.values()) {
                helper.assertTrue(stock(assembler, part, 1) == 0, "Too many fetched: " + part);
            }
            // Cancelled in the middle of the work: all of it is in the stock, and the next order takes it from there.
            clear(assembler);
            hand(assembler, PartSlot.ROTOR, 1, 2);
            into.accept(new ItemStack(PartSlot.CHASSIS.item(1)));
            into.accept(new ItemStack(PartSlot.FABRICATOR.item(1)));
            assembler.order(1, 1);
            run(assembler, 40);
            helper.assertTrue(assembler.job() != null && assembler.cancel(assembler.job().id()), "Did not begin with parts from both");
            for (PartSlot part : PartSlot.values()) {
                helper.assertTrue(stock(assembler, part, 1) == part.perWright(), "After the cancel " + stock(assembler, part, 1) + " " + part);
            }
            assembler.order(1, 1);
            run(assembler, whole);
            helper.assertTrue(assembler.done().size() == 1 && held.applyAsInt(PartSlot.CORE.item(1)) == 4 && stock(assembler, PartSlot.CORE, 1) == 0, "The second try took from " + kind);
            // Rotors that have to be made first do not hold up a Ranger that has all it needs.
            clear(assembler);
            into.accept(new ItemStack(PartSlot.CHASSIS.item(1)));
            into.accept(new ItemStack(PartSlot.FABRICATOR.item(1)));
            for (PartSlot part : PartSlot.values()) {
                into.accept(new ItemStack(part.item(2), part.perWright()));
            }
            assembler.order(1, 1);
            put(assembler, WrightItem.tierStack(1));
            assembler.order(2, 1);
            run(assembler, whole);
            helper.assertTrue(assembler.done().size() == 1 && WrightItem.parts(assembler.done().getFirst()).chassis() == 2,
                    "The Ranger waited for the Scout's rotors: " + assembler.done());
            // The old rotors of that Ranger went into the stock, and the Scout may have begun with them. It starts afresh.
            assembler.cancel(assembler.job() != null ? assembler.job().id() : assembler.orders().getFirst().id());
            clear(assembler);
        });
        helper.runAfterDelay(80, () -> {
            into(player, link, new ItemStack(PartSlot.CHASSIS.item(1)));
            into(player, link, new ItemStack(PartSlot.FABRICATOR.item(1)));
            hand(assembler, PartSlot.ROTOR, 1, 1);
            assembler.order(1, 1);
        });
        helper.runAfterDelay(200, () -> {
            var chest = level.getCapability(Capabilities.ItemHandler.BLOCK, pos.above(2), Direction.UP);
            int stones = 0;
            for (int slot = 0; slot < chest.getSlots(); slot++) {
                stones += chest.getStackInSlot(slot).getCount();
            }
            helper.assertTrue(stones == 4, kind + " was asked for " + stones + " rotors");
            // Two of them come, and then the network goes away.
            into(player, link, new ItemStack(PartSlot.ROTOR.item(1), 2));
            run(assembler, 20);
            helper.assertTrue(stock(assembler, PartSlot.ROTOR, 1) == 3 && assembler.job() == null, "Rotors in the stock: " + stock(assembler, PartSlot.ROTOR, 1));
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        });
        helper.runAfterDelay(240, () -> {
            helper.assertTrue(!assembler.look().online() && assembler.look().kind() == kind, "The screen is not told that " + kind + " is gone");
            run(assembler, 60);
            helper.assertTrue(assembler.orders().size() == 1 && stock(assembler, PartSlot.ROTOR, 1) == 3 && stock(assembler, PartSlot.CORE, 1) == 1, "Something was lost with " + kind);
            hand(assembler, PartSlot.ROTOR, 1, 1);
            run(assembler, whole);
            helper.assertTrue(assembler.done().size() == 1 && assembler.orders().isEmpty(), "The last rotor by hand did not finish it");
            // Broken while the next one waits for parts.
            hand(assembler, PartSlot.ROTOR, 1, 3);
            put(assembler, WrightItem.tierStack(1));
            assembler.order(1, 1);
            Map<String, Integer> expected = new HashMap<>(Map.of("wrights:advanced_assembler", 1, "wright 1", 2, id(PartSlot.ROTOR.item(1)), 3));
            level.destroyBlock(assembler.getBlockPos(), true);
            logout(player);
            Map<String, Integer> found = drops(helper, assembler.getBlockPos());
            helper.assertTrue(found.equals(expected), "Dropped " + found + ", not " + expected);
            helper.succeed();
        });
    }

    static void into(ServerPlayer player, DigitalLink link, ItemStack stack) {
        DigitalNetworks.insert(player, Players.level(player), link, stack);
    }

    private static void hand(AdvancedAssemblerBlockEntity assembler, PartSlot part, int tier, int count) {
        assembler.stock().insertItem(AdvancedAssemblerBlockEntity.slot(part, tier), new ItemStack(part.item(tier), count), false);
    }

    private static void clear(AdvancedAssemblerBlockEntity assembler) {
        for (var items : List.of(assembler.stock(), assembler.wrights())) {
            for (int slot = 0; slot < items.getSlots(); slot++) {
                items.setStackInSlot(slot, ItemStack.EMPTY);
            }
        }
    }

    /** What is ordered is fetched from the owner's storage, so on a server nobody else may order, cancel or take a waiting wright. */
    @GameTest(template = "test_empty")
    public static void onlyTheOwnerGivesOrders(GameTestHelper helper) {
        var owner = fake(helper, true);
        var stranger = fake(helper, true);
        var assembler = assembler(helper, owner);
        var theirs = assembler.createMenu(1, stranger.getInventory(), stranger);
        var own = assembler.createMenu(2, owner.getInventory(), owner);
        int scout = com.wrights.menu.AdvancedAssemblerMenu.order(1, 1);
        helper.assertTrue(!theirs.clickMenuButton(stranger, scout) && assembler.orders().isEmpty(), "A stranger could order");
        helper.assertTrue(own.clickMenuButton(owner, scout) && assembler.orders().size() == 1, "The owner could not order");
        helper.assertTrue(!theirs.clickMenuButton(stranger, com.wrights.menu.AdvancedAssemblerMenu.cancel(0)) && assembler.orders().size() == 1, "A stranger could cancel");
        helper.assertTrue(own.clickMenuButton(owner, com.wrights.menu.AdvancedAssemblerMenu.cancel(0)) && assembler.orders().isEmpty(), "The owner could not cancel");
        stranger.getInventory().setItem(12, new ItemStack(PartSlot.CORE.item(2), 3));
        stranger.getInventory().setItem(13, WrightItem.tierStack(1));
        helper.assertTrue(!theirs.clickMenuButton(stranger, com.wrights.menu.AdvancedAssemblerMenu.putAllIn()) && !theirs.clickMenuButton(stranger, com.wrights.menu.AdvancedAssemblerMenu.putWright(2))
                && stranger.getInventory().getItem(12).getCount() == 3 && assembler.wrights().getStackInSlot(0).isEmpty(), "A stranger could put things in with a button");
        helper.succeed();
    }

    /** No storage at all: a Scout from parts that are Shift-clicked in, but for its rotors, which a hopper brings. Then its next tier. */
    @GameTest(template = "test_empty", timeoutTicks = 300)
    public static void shiftClickAndHopperAreEnough(GameTestHelper helper) {
        var player = login(helper);
        research(helper, player);
        var assembler = assembler(helper, player);
        charge(assembler, FULL);
        var inventory = player.getInventory();
        for (PartSlot part : PartSlot.values()) {
            if (part != PartSlot.ROTOR) {
                inventory.setItem(9 + part.ordinal(), new ItemStack(part.item(1)));
            }
            inventory.setItem(18 + part.ordinal(), new ItemStack(part.item(2), part.perWright()));
        }
        var menu = assembler.createMenu(1, inventory, player);
        Runnable shift = () -> {
            for (var slot : menu.slots) {
                if (slot.container == inventory && slot.hasItem()) {
                    menu.quickMoveStack(player, slot.index);
                }
            }
        };
        shift.run();
        helper.assertTrue(inventory.isEmpty() && stock(assembler, PartSlot.ROTOR, 2) == 4 && stock(assembler, PartSlot.CORE, 1) == 1, "Shift-click left some behind");
        helper.assertTrue(assembler.look().kind() == DigitalLink.Kind.NONE, "It has storage");
        BlockPos at = assembler.getBlockPos().east();
        helper.getLevel().setBlockAndUpdate(at, Blocks.HOPPER.defaultBlockState().setValue(net.minecraft.world.level.block.HopperBlock.FACING, Direction.WEST));
        ((net.minecraft.world.level.block.entity.HopperBlockEntity) helper.getLevel().getBlockEntity(at)).setItem(0, new ItemStack(PartSlot.ROTOR.item(1), 4));
        menu.clickMenuButton(player, com.wrights.menu.AdvancedAssemblerMenu.order(1, 1));
        helper.runAfterDelay(150, () -> {
            helper.assertTrue(assembler.done().size() == 1 && assembler.job() == null, "No Scout from hand and hopper");
            for (var slot : menu.slots) {
                if (slot.container != inventory && slot.hasItem() && slot.getItem().getItem() instanceof WrightItem) {
                    menu.quickMoveStack(player, slot.index);
                }
            }
            shift.run();
            helper.assertTrue(menu.clickMenuButton(player, com.wrights.menu.AdvancedAssemblerMenu.order(2, 1)), "The Scout is not in its slot");
            run(assembler, 2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks() + 5);
            logout(player);
            helper.assertTrue(assembler.done().size() == 1 && WrightItem.parts(assembler.done().getFirst()).equals(new Loadout(2, 2, 2, 2)), "No Ranger by hand");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ components

    private static AssemblerRecipe component(GameTestHelper helper, Item item) {
        return AssemblerRecipe.making(AssemblerRecipe.all(helper.getLevel()), item);
    }

    /** One whole job, and a little more. */
    static int whole() {
        return 2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks() + 5;
    }

    static int holds(AdvancedAssemblerBlockEntity assembler, Item item) {
        return AdvancedAssemblerBlockEntity.count(assembler.stock(), item) + AdvancedAssemblerBlockEntity.count(assembler.supplies(), item)
                + AdvancedAssemblerBlockEntity.count(assembler.wrights(), item);
    }

    static void feed(GameTestHelper helper, AdvancedAssemblerBlockEntity assembler, Item item, int count) {
        ItemStack left = ItemHandlerHelper.insertItem(assembler.stock(), new ItemStack(item, count), false);
        helper.assertTrue(ItemHandlerHelper.insertItem(assembler.supplies(), left, false).isEmpty(), "No room for " + item);
    }

    /** What an Apex Core takes with nothing made beforehand: one batch of each plating, and both cores. */
    private static Map<Item, Integer> raw() {
        return Map.of(Items.OBSIDIAN, 8, Items.DIAMOND, 2, Items.GLOWSTONE_DUST, 2, Items.NETHERITE_INGOT, 1, ModItems.SWARM_THREAD.get(), 6, ModItems.LIFT_COIL.get(), 4,
                ModItems.RESONANCE_CRYSTAL.get(), 4, PartSlot.CORE.item(3), 1);
    }

    /** Each of them from what a player Shift-clicks in, ordered with the screen's own buttons. */
    @GameTest(template = "test_empty")
    public static void everyComponentIsMadeByHand(GameTestHelper helper) {
        online(helper, player -> {
            List<AssemblerRecipe> all = AssemblerRecipe.all(helper.getLevel());
            helper.assertTrue(AssemblerRecipe.materials(helper.getLevel()).size() <= AdvancedAssemblerBlockEntity.SUPPLIES, "No room for all");
            for (int i = 0; i < all.size(); i++) {
                AssemblerRecipe recipe = all.get(i);
                var assembler = assembler(helper, player);
                charge(assembler, FULL);
                var inventory = player.getInventory();
                inventory.clearContent();
                for (int j = 0; j < recipe.takes().size(); j++) {
                    inventory.setItem(9 + j, recipe.takes().get(j).copy());
                }
                var menu = assembler.createMenu(1, inventory, player);
                for (var slot : menu.slots) {
                    if (slot.container == inventory && slot.hasItem()) {
                        menu.quickMoveStack(player, slot.index);
                    }
                }
                helper.assertTrue(inventory.isEmpty(), "Shift-click left some behind for " + recipe);
                helper.assertTrue(menu.clickMenuButton(player, com.wrights.menu.AdvancedAssemblerMenu.component(i, 1)) && assembler.orders().size() == 1, "Not ordered: " + recipe);
                run(assembler, whole());
                Item made = recipe.makes().getItem();
                boolean part = made instanceof WrightPartItem;
                helper.assertTrue(AdvancedAssemblerBlockEntity.count(part ? assembler.stock() : assembler.wrights(), made) == recipe.makes().getCount(), "Not made: " + recipe);
                recipe.needs().forEach((item, count) -> helper.assertTrue(holds(assembler, item) == 0, item + " is left over"));
                helper.assertTrue(assembler.energy().getEnergyStored() == FULL - AdvancedAssemblerBlockEntity.energy(recipe), "Wrong energy for " + recipe);
            }
        });
    }

    /** Ticks from when a job is begun until it is out. */
    private static int lasts(AdvancedAssemblerBlockEntity assembler) {
        run(assembler, 1);
        var job = assembler.job();
        int ticks = 0;
        while (job != null && assembler.job() == job && ticks < 1000) {
            run(assembler, 1);
            ticks++;
        }
        return ticks;
    }

    /** A material takes half of what anything else does, all of the way: 4 seconds, not 8, and with Hyper Assembly 2.5, not 5. */
    @GameTest(template = "test_empty")
    public static void materialsTakeHalfTheTime(GameTestHelper helper) {
        for (boolean hyper : new boolean[] {false, true}) {
            var player = fake(helper);
            for (ResearchNode node : ResearchNode.values()) {
                if (hyper || node != ResearchNode.ASSEMBLER_HYPER) {
                    ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), node);
                }
            }
            for (AssemblerRecipe recipe : AssemblerRecipe.all(helper.getLevel())) {
                Item made = recipe.makes().getItem();
                boolean material = ModItems.PLATINGS.stream().anyMatch(each -> each.get() == made) || made == ModItems.LIFT_COIL.get() || made == ModItems.SWARM_THREAD.get();
                int expected = (hyper ? 100 : 160) / (material ? 2 : 1);
                var assembler = assembler(helper, null);
                assembler.own(player.getUUID());
                charge(assembler, FULL);
                recipe.needs().forEach((item, count) -> feed(helper, assembler, item, count));
                assembler.order(recipe, 1);
                int ticks = lasts(assembler);
                helper.assertTrue(ticks == expected && holds(assembler, made) == recipe.makes().getCount(), made + " took " + ticks + " ticks, not " + expected);
            }
        }
        helper.succeed();
    }

    /** The same when it makes the plating by itself for a wright, and when a storage network brings the iron. A wright keeps its time. */
    @GameTest(template = "test_empty")
    public static void materialsAreAsQuickForWrightsAndNetworks(GameTestHelper helper) {
        AssemblerRecipe plating = component(helper, ModItems.PLATINGS.get(1).get());
        var own = assembler(helper, fake(helper));
        charge(own, FULL);
        plating.needs().forEach((item, count) -> feed(helper, own, item, count));
        put(own, WrightItem.tierStack(1));
        own.order(2, 1);
        run(own, 1);
        helper.assertTrue(own.job() != null && own.job().own() && own.job().component() == plating, "It does not make the plating: " + own.job());
        helper.assertTrue(lasts(own) == 49, "Its own plating takes another time");
        var network = assembler(helper, fake(helper));
        charge(network, FULL);
        helper.assertTrue(network.bring(plating.needs(), made -> true, false), "The network's iron was refused");
        helper.assertTrue(lasts(network) == 50, "The network's plating takes another time");
        var wright = assembler(helper, fake(helper));
        charge(wright, FULL);
        load(wright, 1, 1);
        wright.order(1, 1);
        helper.assertTrue(lasts(wright) == 100, "A wright takes another time");
        helper.succeed();
    }

    /** A plating from a world saved when it took twice as long is finished once, wherever in the job it was. */
    @GameTest(template = "test_empty")
    public static void aJobBegunWithAnotherLengthIsFinished(GameTestHelper helper) {
        var level = helper.getLevel();
        AssemblerRecipe plating = component(helper, ModItems.PLATINGS.get(1).get());
        int[][] saved = {{1, 5}, {1, 29}, {21, 99}, {41, 5}, {41, 29}};
        for (int[] at : saved) {
            var assembler = assembler(helper, fake(helper));
            charge(assembler, FULL);
            plating.needs().forEach((item, count) -> feed(helper, assembler, item, count));
            assembler.order(plating, 1);
            run(assembler, at[0]);
            var tag = assembler.saveWithFullMetadata(level.registryAccess());
            tag.putInt("Ticks", 100);
            tag.putInt("Elapsed", at[1]);
            BlockPos pos = assembler.getBlockPos();
            level.removeBlockEntity(pos);
            level.setBlockEntity(BlockEntity.loadStatic(pos, level.getBlockState(pos), tag, level.registryAccess()));
            var loaded = (AdvancedAssemblerBlockEntity) level.getBlockEntity(pos);
            helper.assertTrue(loaded.job() != null && loaded.progress(1.0F) <= 1.0F, "The job is gone");
            run(loaded, 165);
            helper.assertTrue(loaded.job() == null && holds(loaded, plating.makes().getItem()) == 6 && holds(loaded, Items.IRON_INGOT) == 0, "Not finished once from " + loaded.mode() + " " + at[1]);
        }
        helper.succeed();
    }

    /** One click on an Apex Core with nothing but raw things: all four are made, in order, even with a pipe that empties the output. */
    @GameTest(template = "test_empty")
    public static void whatAComponentNeedsIsMadeFirst(GameTestHelper helper) {
        var assembler = assembler(helper, fake(helper));
        charge(assembler, FULL);
        raw().forEach((item, count) -> feed(helper, assembler, item, count));
        AssemblerRecipe apex = component(helper, PartSlot.CORE.item(5));
        helper.assertTrue(assembler.order(apex, 1) == 1, "Not ordered");
        List<Item> order = assembler.orders().stream().map(each -> each.component().makes().getItem()).toList();
        helper.assertTrue(order.equals(List.of(ModItems.PLATINGS.get(3).get(), PartSlot.CORE.item(4), ModItems.PLATINGS.get(4).get(), PartSlot.CORE.item(5))), "Order: " + order);
        var below = assembler.pipes(Direction.DOWN);
        Map<Item, Integer> piped = new HashMap<>();
        for (int i = 0; i < 4 * whole(); i++) {
            run(assembler, 1);
            for (int slot = 0; slot < below.getSlots(); slot++) {
                ItemStack out = below.extractItem(slot, 64, false);
                piped.merge(out.getItem(), out.getCount(), Integer::sum);
            }
        }
        helper.assertTrue(assembler.job() == null && assembler.orders().isEmpty() && stock(assembler, PartSlot.CORE, 5) == 1 && stock(assembler, PartSlot.CORE, 4) == 0,
                "No Apex Core; in line: " + assembler.orders());
        helper.assertTrue(piped.getOrDefault(ModItems.PLATINGS.get(3).get(), 0) == 3 && piped.getOrDefault(ModItems.PLATINGS.get(4).get(), 0) == 2, "Piped out " + piped);
        raw().keySet().forEach(item -> helper.assertTrue(holds(assembler, item) == 0, item + " is left over"));
        helper.succeed();
    }

    /**
     * A recipe with eight ingredients and a module as its result, that exists only here. All is done before another test can
     * see it. The Apex Core and the platings it needs are made first, the module lands in the output, and after the recipe is
     * gone its ingredients still come out.
     */
    @GameTest(template = "test_empty")
    public static void eightIngredientsMakeAModule(GameTestHelper helper) {
        var recipes = helper.getLevel().getRecipeManager();
        var before = List.copyOf(recipes.getRecipes());
        Item module = ModItems.SCANNING_MODULE.get();
        var eight = new AssemblerRecipe(5, List.of(new ItemStack(ModItems.SOLAR_MODULE.get()), new ItemStack(Items.CLOCK), new ItemStack(ModItems.KINETIC_MODULE.get()),
                new ItemStack(PartSlot.CORE.item(5)), new ItemStack(ModItems.RESONANCE_CRYSTAL.get(), 4), new ItemStack(ModItems.LIFT_COIL.get(), 4),
                new ItemStack(ModItems.PLATINGS.get(4).get(), 4), new ItemStack(Items.NETHER_STAR)), new ItemStack(module));
        try {
            var all = new java.util.ArrayList<>(before);
            // First in its tier, so that every slot of a later material moves.
            all.add(new net.minecraft.world.item.crafting.RecipeHolder<>(ResourceLocation.fromNamespaceAndPath("wrights", "aaa_test"), eight));
            var player = fake(helper);
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            raw().forEach((item, count) -> feed(helper, assembler, item, count));
            recipes.replaceRecipes(all);
            run(assembler, 25);
            raw().forEach((item, count) -> helper.assertTrue(holds(assembler, item) == count, "Lost " + item + " when the recipes changed"));
            eight.takes().forEach(each -> {
                if (!(each.getItem() instanceof WrightPartItem) && !each.is(ModItems.PLATINGS.get(4).get())) {
                    feed(helper, assembler, each.getItem(), each.getCount());
                }
            });
            // One ingot gives four platings, of which the core takes two.
            feed(helper, assembler, Items.NETHERITE_INGOT, 1);
            feed(helper, assembler, ModItems.SWARM_THREAD.get(), 2);
            feed(helper, assembler, ModItems.RESONANCE_CRYSTAL.get(), 1);
            var menu = assembler.createMenu(1, player.getInventory(), player);
            int index = AssemblerRecipe.all(helper.getLevel()).indexOf(eight);
            helper.assertTrue(index >= 0 && menu.clickMenuButton(player, com.wrights.menu.AdvancedAssemblerMenu.component(index, 1)), "Not ordered");
            List<Item> order = assembler.orders().stream().map(each -> each.component().makes().getItem()).toList();
            helper.assertTrue(order.size() == 6 && order.get(5) == module && order.indexOf(PartSlot.CORE.item(5)) < 5, "Order: " + order);
            run(assembler, 6 * whole());
            helper.assertTrue(AdvancedAssemblerBlockEntity.count(assembler.wrights(), module) == 1, "No module; job " + assembler.job() + ", in line " + assembler.orders());
            for (ItemStack each : eight.takes()) {
                helper.assertTrue(holds(assembler, each.getItem()) == (each.is(ModItems.PLATINGS.get(4).get()) ? 2 : 0), each + " is left over");
            }
            var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), helper.getLevel().registryAccess());
            new AssemblerRecipe.Serializer().streamCodec().encode(buffer, eight);
            var sent = new AssemblerRecipe.Serializer().streamCodec().decode(buffer);
            helper.assertTrue(sent.takes().size() == 8 && sent.needs().equals(eight.needs()) && ItemStack.matches(sent.makes(), eight.makes()), "Changed on the way to the player");
            feed(helper, assembler, Items.CLOCK, 1);
            recipes.replaceRecipes(before);
            run(assembler, 25);
            helper.assertTrue(AdvancedAssemblerBlockEntity.count(assembler.wrights(), Items.CLOCK) == 1, "A material of a recipe that is gone did not come out");
        } finally {
            recipes.replaceRecipes(before);
        }
        helper.succeed();
    }

    /** What an order in line will use is not counted again, what it will make is, and only what fits in the queue is taken. */
    @GameTest(template = "test_empty")
    public static void componentsInLineAreCounted(GameTestHelper helper) {
        var assembler = assembler(helper, fake(helper));
        AssemblerRecipe tempest = component(helper, PartSlot.CORE.item(4));
        Item plating = ModItems.PLATINGS.get(3).get();
        feed(helper, assembler, plating, 1);
        // Enough of what else the assembler could make by itself.
        feed(helper, assembler, PartSlot.CORE.item(3), 64);
        feed(helper, assembler, ModItems.SWARM_THREAD.get(), 64);
        helper.assertTrue(assembler.order(tempest, 1) == 1 && assembler.orders().size() == 1, "It has a plating for the first");
        helper.assertTrue(assembler.order(tempest, 1) == 1 && assembler.orders().size() == 3 && assembler.orders().get(1).component().makes().is(plating), "The second needs platings");
        helper.assertTrue(assembler.order(tempest, 1) == 1 && assembler.orders().size() == 4, "Three platings of that batch are to spare");
        int taken = assembler.order(tempest, 16);
        helper.assertTrue(taken == 10 && assembler.orders().size() == AssemblyQueue.MAX, "Took " + taken + ", in line " + assembler.orders().size());
        helper.assertTrue(assembler.order(tempest, 1) == 0, "Took one more than there is room for");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void cancelledComponentGivesEverythingBack(GameTestHelper helper) {
        var assembler = assembler(helper, fake(helper));
        charge(assembler, FULL);
        raw().forEach((item, count) -> feed(helper, assembler, item, count));
        assembler.order(component(helper, PartSlot.CORE.item(5)), 1);
        run(assembler, 25);
        helper.assertTrue(assembler.job() != null && holds(assembler, Items.OBSIDIAN) == 0, "Did not begin");
        while (!assembler.orders().isEmpty()) {
            assembler.cancel(assembler.orders().getFirst().id());
        }
        helper.assertTrue(assembler.cancel(assembler.job().id()), "Could not cancel");
        raw().forEach((item, count) -> helper.assertTrue(holds(assembler, item) == count, "Got back " + holds(assembler, item) + " " + item));
        helper.assertTrue(assembler.energy().getEnergyStored() == FULL, "The energy did not come back");
        helper.succeed();
    }

    /** Broken at every stage: either the ingredients or the platings drop, and never both. */
    @GameTest(template = "test_empty")
    public static void breakingDropsTheComponentOrItsIngredients(GameTestHelper helper) {
        AssemblerRecipe recipe = component(helper, ModItems.PLATINGS.get(3).get());
        for (int ticks : new int[] {0, 5, 25, (AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks()) / 2 + 5, whole()}) {
            var assembler = assembler(helper, fake(helper));
            charge(assembler, FULL);
            recipe.needs().forEach((item, count) -> feed(helper, assembler, item, 2 * count));
            assembler.order(recipe, 1);
            run(assembler, ticks);
            boolean made = ticks > (AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks()) / 2;
            Map<String, Integer> expected = new HashMap<>(Map.of("wrights:advanced_assembler", 1));
            recipe.needs().forEach((item, count) -> expected.put(id(item), made ? count : 2 * count));
            if (made) {
                expected.put(id(recipe.makes().getItem()), 4);
            }
            helper.getLevel().destroyBlock(assembler.getBlockPos(), true);
            Map<String, Integer> found = drops(helper, assembler.getBlockPos());
            helper.assertTrue(found.equals(expected), "After " + ticks + " ticks it dropped " + found + ", not " + expected);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void reloadKeepsComponents(GameTestHelper helper) {
        var level = helper.getLevel();
        var assembler = assembler(helper, fake(helper));
        charge(assembler, FULL);
        raw().forEach((item, count) -> feed(helper, assembler, item, count));
        assembler.order(component(helper, PartSlot.CORE.item(5)), 1);
        run(assembler, 25);
        var tag = assembler.saveWithFullMetadata(level.registryAccess());
        BlockPos pos = assembler.getBlockPos();
        level.removeBlockEntity(pos);
        level.setBlockEntity(BlockEntity.loadStatic(pos, level.getBlockState(pos), tag, level.registryAccess()));
        var loaded = (AdvancedAssemblerBlockEntity) level.getBlockEntity(pos);
        helper.assertTrue(loaded != assembler && loaded.mode() == Mode.WORKING && loaded.job().component() != null && loaded.orders().size() == 3
                && holds(loaded, Items.GLOWSTONE_DUST) == 2, "The job, the queue or the materials were not saved");
        run(loaded, 4 * whole());
        helper.assertTrue(stock(loaded, PartSlot.CORE, 5) == 1, "Not finished after a reload");
        helper.succeed();
    }

    /** Pipes and a hopper bring the ingredients from the side, and a hopper below gets the platings and no ingredients. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void pipesAndHoppersServeComponents(GameTestHelper helper) {
        var player = login(helper);
        var assembler = assembler(helper, player);
        charge(assembler, FULL);
        var level = helper.getLevel();
        AssemblerRecipe recipe = component(helper, ModItems.PLATINGS.get(4).get());
        var side = level.getCapability(Capabilities.ItemHandler.BLOCK, assembler.getBlockPos(), Direction.WEST);
        helper.assertTrue(ItemHandlerHelper.insertItem(side, new ItemStack(Items.DIRT), true).getCount() == 1, "Takes dirt");
        helper.assertTrue(ItemHandlerHelper.insertItem(side, new ItemStack(Items.NETHERITE_INGOT), false).isEmpty(), "No ingot by pipe");
        helper.assertTrue(ItemHandlerHelper.insertItem(side, new ItemStack(ModItems.RESONANCE_CRYSTAL.get()), false).isEmpty(), "No crystal by pipe");
        BlockPos at = assembler.getBlockPos().east();
        level.setBlockAndUpdate(at, Blocks.HOPPER.defaultBlockState().setValue(net.minecraft.world.level.block.HopperBlock.FACING, Direction.WEST));
        ((net.minecraft.world.level.block.entity.HopperBlockEntity) level.getBlockEntity(at)).setItem(0, new ItemStack(ModItems.SWARM_THREAD.get(), 2));
        level.setBlockAndUpdate(assembler.getBlockPos().below(), Blocks.HOPPER.defaultBlockState());
        assembler.order(recipe, 1);
        helper.runAfterDelay(200, () -> {
            var below = (net.minecraft.world.level.block.entity.HopperBlockEntity) level.getBlockEntity(assembler.getBlockPos().below());
            boolean out = below.countItem(recipe.makes().getItem()) == 4 && below.countItem(Items.NETHERITE_INGOT) == 0;
            logout(player);
            helper.assertTrue(out, "The hopper below did not get the four platings alone; job " + assembler.job());
            helper.succeed();
        });
    }

    /** A core needs its own project, a plating any part project of its tier, and what is made first needs its project too. */
    @GameTest(template = "test_empty")
    public static void componentsNeedTheirResearch(GameTestHelper helper) {
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        var player = fake(helper);
        var assembler = assembler(helper, null);
        assembler.own(player.getUUID());
        AssemblerRecipe tempest = component(helper, PartSlot.CORE.item(4));
        AssemblerRecipe obsidian = component(helper, ModItems.PLATINGS.get(3).get());
        AssemblerRecipe apex = component(helper, PartSlot.CORE.item(5));
        ledger.finish(player.getUUID(), ResearchNode.ADVANCED_ASSEMBLER);
        for (AssemblerRecipe each : AssemblerRecipe.all(helper.getLevel())) {
            // Copper Plating is for Scouts, which need no research.
            helper.assertTrue(each.tier() == 1 || assembler.missingResearch(each) != null && assembler.order(each, 1) == 0, "Not locked: " + each);
        }
        ledger.finish(player.getUUID(), ResearchNode.ROTOR_TEMPEST);
        helper.assertTrue(assembler.order(obsidian, 1) == 1 && assembler.order(tempest, 1) == 0, "A rotor project opens the plating and not the core");
        ledger.finish(player.getUUID(), ResearchNode.CORE_APEX);
        helper.assertTrue(assembler.order(apex, 1) == 0, "An Apex Core was taken though the Tempest Core before it is locked");
        ledger.finish(player.getUUID(), ResearchNode.CORE_TEMPEST);
        helper.assertTrue(assembler.order(apex, 1) == 1, "Still locked");
        helper.succeed();
    }

    /** The port does not count a core that a component in line will use. */
    @GameTest(template = "test_empty")
    public static void thePortLeavesCoresForComponents(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            load(assembler, 4, 1);
            Loadout vector = new Loadout(3, 3, 3, 3);
            helper.assertTrue(lacks(AssemblyTransfers.check(player, vector).missing(), 0, 0, 0, 0), "Something is missing though all is there");
            assembler.order(component(helper, PartSlot.CORE.item(5)), 1);
            helper.assertTrue(lacks(AssemblyTransfers.check(player, vector).missing(), 0, 0, 1, 0), "The Tempest Core is counted twice");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 500)
    public static void ae2SuppliesComponents(GameTestHelper helper) {
        if (!DigitalNetworks.ae2Loaded()) {
            helper.succeed();
            return;
        }
        supplied(helper, DigitalLink.Kind.AE2, pos -> WrightsGameTestsAe2Network.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(ModItems.SWARM_THREAD.get())));
    }

    @GameTest(template = "test_empty", timeoutTicks = 500)
    public static void refinedStorageSuppliesComponents(GameTestHelper helper) {
        if (!DigitalNetworks.rsLoaded()) {
            helper.succeed();
            return;
        }
        supplied(helper, DigitalLink.Kind.RS, pos -> WrightsGameTestsRsNetwork.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(ModItems.SWARM_THREAD.get())));
    }

    /** Obsidian Plating with the diamonds by hand, the rest in the network, and a pattern for the thread, which is asked for once. */
    private static void supplied(GameTestHelper helper, DigitalLink.Kind kind, Consumer<BlockPos> network) {
        var level = helper.getLevel();
        var player = login(helper);
        var assembler = assembler(helper, player);
        BlockPos pos = helper.absolutePos(new BlockPos(5, 1, 5));
        network.accept(pos);
        var link = new DigitalLink(kind, GlobalPos.of(level.dimension(), pos));
        SchematicLibrary.get(level.getServer()).setDigital(player.getUUID(), link);
        charge(assembler, FULL);
        AssemblerRecipe recipe = component(helper, ModItems.PLATINGS.get(3).get());
        helper.runAfterDelay(60, () -> {
            into(player, link, new ItemStack(Items.STONE, 64));
            into(player, link, new ItemStack(Items.OBSIDIAN, 20));
            into(player, link, new ItemStack(ModItems.RESONANCE_CRYSTAL.get()));
            feed(helper, assembler, Items.DIAMOND, 2);
            int thread = AdvancedAssemblerBlockEntity.fetched(level).indexOf(ModItems.SWARM_THREAD.get());
            helper.assertTrue(assembler.look().craftable()[thread], "The screen is not told of the pattern");
            helper.assertTrue(assembler.order(recipe, 1) == 1, "Not ordered");
        });
        helper.runAfterDelay(260, () -> {
            var chest = level.getCapability(Capabilities.ItemHandler.BLOCK, pos.above(2), Direction.UP);
            int stones = AdvancedAssemblerBlockEntity.count(chest, Items.STONE);
            helper.assertTrue(stones == 4, kind + " was asked for " + stones + " threads, not 4");
            helper.assertTrue(assembler.job() == null && holds(assembler, Items.OBSIDIAN) == 8, "It holds " + holds(assembler, Items.OBSIDIAN) + " obsidian");
            into(player, link, new ItemStack(ModItems.SWARM_THREAD.get(), 4));
        });
        helper.runAfterDelay(420, () -> {
            int made = holds(assembler, recipe.makes().getItem());
            logout(player);
            helper.assertTrue(made == 4, "Made " + made + " platings from " + kind);
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ helpers

    /** Runs the body with a player who is on the server's list and has done all research, and logs them out after. */
    static void online(GameTestHelper helper, Consumer<ServerPlayer> body) {
        var player = login(helper);
        try {
            research(helper, player);
            body.accept(player);
        } finally {
            logout(player);
        }
        helper.succeed();
    }

    /** A player the server finds by id, without a client that would have to understand what it is sent. */
    static ServerPlayer login(GameTestHelper helper) {
        var player = fake(helper);
        listed(player).put(player.getUUID(), player);
        return player;
    }

    static void logout(ServerPlayer player) {
        listed(player).remove(player.getUUID());
    }

    @SuppressWarnings("unchecked")
    static Map<UUID, ServerPlayer> listed(ServerPlayer player) {
        try {
            var field = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");
            field.setAccessible(true);
            return (Map<UUID, ServerPlayer>) field.get(player.level().getServer().getPlayerList());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static ServerPlayer fake(GameTestHelper helper) {
        return fake(helper, false);
    }

    private static ServerPlayer fake(GameTestHelper helper, boolean all) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Assembler"));
        if (all) {
            research(helper, player);
        }
        return player;
    }

    static void research(GameTestHelper helper, ServerPlayer player) {
        for (var node : ResearchNode.values()) {
            ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), node);
        }
    }

    /**
     * Takes away the assembler a test is done with, and what it drops. A new one set down on those items pushes them out,
     * many blocks away, where another test that looks at the ground finds them.
     */
    static void clear(GameTestHelper helper, BlockPos pos) {
        helper.getLevel().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(1)).forEach(net.minecraft.world.entity.Entity::discard);
    }

    /** An assembler of that player's, who gets all research; or one that is nobody's. */
    static AdvancedAssemblerBlockEntity assembler(GameTestHelper helper, ServerPlayer owner) {
        BlockPos pos = helper.absolutePos(AT);
        clear(helper, pos);
        helper.getLevel().setBlockAndUpdate(pos, ModBlocks.ADVANCED_ASSEMBLER.get().defaultBlockState());
        var assembler = (AdvancedAssemblerBlockEntity) helper.getLevel().getBlockEntity(pos);
        if (owner != null) {
            research(helper, owner);
            assembler.own(owner.getUUID());
        }
        return assembler;
    }

    static WrightportBlockEntity port(GameTestHelper helper, ServerPlayer owner) {
        BlockPos pos = helper.absolutePos(new BlockPos(3, 1, 3));
        // One block outside the test's own area, so it can be in the next chunk, which nothing else holds awake.
        helper.getLevel().setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, true);
        WrightsGameTestsLand.awaken(helper.getLevel(), () -> helper.getLevel().isPositionEntityTicking(pos));
        helper.getLevel().setBlockAndUpdate(pos, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        var port = (WrightportBlockEntity) helper.getLevel().getBlockEntity(pos);
        port.assignOwner(owner.getUUID(), "Owner");
        return port;
    }

    private static int power(WrightportBlockEntity port) {
        return port.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, port.getBlockPos(), Direction.DOWN).getEnergyStored();
    }

    static Hangar home(GameTestHelper helper, ServerPlayer owner, WrightportBlockEntity port) {
        return Hangar.placed(owner.getUUID(), helper.getLevel().dimension(), port.getBlockPos());
    }

    static void put(AdvancedAssemblerBlockEntity assembler, ItemStack wright) {
        assembler.wrights().setStackInSlot(0, wright);
    }

    /** Adds the parts for that many wrights to the stock. */
    static void load(AdvancedAssemblerBlockEntity assembler, int tier, int count) {
        for (PartSlot part : PartSlot.values()) {
            assembler.stock().insertItem(AdvancedAssemblerBlockEntity.slot(part, tier), new ItemStack(part.item(tier), count * part.perWright()), false);
        }
    }

    static int stock(AdvancedAssemblerBlockEntity assembler, PartSlot part, int tier) {
        return assembler.stock().getStackInSlot(AdvancedAssemblerBlockEntity.slot(part, tier)).getCount();
    }

    static void charge(AdvancedAssemblerBlockEntity assembler, int amount) {
        assembler.energy().receiveEnergy(amount, false);
    }

    static int assemblerTicks() {
        return WrightsConfig.assemblerHyperTicks();
    }

    static void run(AdvancedAssemblerBlockEntity assembler, int ticks) {
        for (int i = 0; i < ticks; i++) {
            AdvancedAssemblerBlockEntity.serverTick(assembler.getLevel(), assembler.getBlockPos(), assembler.getBlockState(), assembler);
        }
    }

    /** For a Spectator the game opens the menu itself, without going through the block. The client must still get all that its menu reads. */
    @GameTest(template = "test_empty")
    public static void aSpectatorCanOpenBothAssemblers(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
        BlockPos at = new BlockPos(1, 1, 1);
        for (var block : List.of(com.wrights.block.ModBlocks.BASIC_ASSEMBLER.get(), com.wrights.block.ModBlocks.ADVANCED_ASSEMBLER.get())) {
            helper.setBlock(at, block);
            BlockPos pos = helper.absolutePos(at);
            var provider = level.getBlockState(pos).getMenuProvider(level, pos);
            helper.assertTrue(provider != null, "No menu for " + block);
            var menu = provider.createMenu(1, player.getInventory(), player);
            var sent = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), level.registryAccess());
            provider.writeClientSideData(menu, sent);
            // As in the game: when nothing is written, the client's menu gets no data at all.
            String wrong = "";
            try {
                menu.getType().create(1, player.getInventory(), sent.isReadable() ? sent : null);
            } catch (RuntimeException e) {
                wrong = e.toString();
            }
            helper.assertTrue(wrong.isEmpty() && !sent.isReadable(), "The client cannot open " + block + ": " + wrong + ", unread " + sent.readableBytes());
            helper.setBlock(at, net.minecraft.world.level.block.Blocks.AIR);
        }
        helper.succeed();
    }
}
