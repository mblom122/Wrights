package com.wrights.job;

import static com.wrights.job.WrightsGameTestsAssembler.*;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.drone.AssemblyTransfers;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.Swarm;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.recipe.AssemblerRecipe;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;

/** The Advanced Assembler makes the parts itself that a wright in line lacks, and what those are made of. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsOwnParts {
    private WrightsGameTestsOwnParts() {
    }

    /** Raw things and old parts, enough for all that a Ranger needs. */
    private static final Map<Item, Integer> RAW = Map.of(Items.IRON_INGOT, 64, Items.COPPER_INGOT, 64, Items.REDSTONE, 64, Items.GLOWSTONE_DUST, 64, Items.AMETHYST_SHARD, 64);

    private static void old(GameTestHelper helper, AdvancedAssemblerBlockEntity assembler) {
        feed(helper, assembler, PartSlot.ROTOR.item(1), 4);
        feed(helper, assembler, PartSlot.CORE.item(1), 1);
        feed(helper, assembler, PartSlot.FABRICATOR.item(1), 1);
    }

    /** Four parts, two batches of plating and one of coils, and nothing more than that is used. */
    @GameTest(template = "test_empty")
    public static void aSentWrightHasItsPartsMade(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            RAW.forEach((item, count) -> feed(helper, assembler, item, count));
            old(helper, assembler);
            var port = port(helper, player);
            port.setSwarm(Swarm.EMPTY.addUnit(Loadout.SCOUT, "Berta"));
            var check = AssemblyTransfers.check(player, Loadout.SCOUT);
            helper.assertTrue(check.refusal() == null && lacks(check.missing(), 0, 0, 0, 0) && lacks(check.ordered(), 0, 0, 0, 0) && lacks(check.made(), 4, 1, 1, 1), "The port says " + check);
            helper.assertTrue(AssemblyTransfers.sendBay(player, home(helper, player, port), 0) == AssemblyTransfers.Send.SENT, "Not sent");
            var second = AssemblyTransfers.check(player, Loadout.SCOUT);
            helper.assertTrue(lacks(second.missing(), 4, 0, 1, 1) && lacks(second.made(), 0, 1, 0, 0), "The old parts are counted twice: " + second);
            for (int i = 0; i < 8; i++) {
                charge(assembler, FULL);
                run(assembler, whole());
                helper.assertTrue(assembler.orders().size() <= 1, "It fills the queue: " + assembler.orders());
            }
            helper.assertTrue(port.swarm().units().size() == 1 && port.swarm().units().getFirst().parts().equals(new Loadout(2, 2, 2, 2))
                    && port.swarm().units().getFirst().name().equals("Berta"), "Not home as a Ranger: " + port.swarm().units() + ", job " + assembler.job());
            Map<Item, Integer> left = Map.of(Items.IRON_INGOT, 64 - 25, Items.COPPER_INGOT, 64 - 16, Items.REDSTONE, 64 - 18, Items.GLOWSTONE_DUST, 62, Items.AMETHYST_SHARD, 62,
                    ModItems.PLATINGS.get(1).get(), 3, ModItems.LIFT_COIL.get(), 2, PartSlot.ROTOR.item(2), 0);
            left.forEach((item, count) -> helper.assertTrue(holds(assembler, item) == count, "Left of " + item + ": " + holds(assembler, item) + ", not " + count));
            run(assembler, 2 * whole());
            helper.assertTrue(assembler.job() == null && holds(assembler, Items.IRON_INGOT) == 39, "It goes on with no wright in line");
        });
    }

    /** What can be made is made, and the rest when the player brings what is missing. */
    @GameTest(template = "test_empty")
    public static void itWaitsOnlyForWhatItCannotMake(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            RAW.forEach((item, count) -> {
                if (item != Items.AMETHYST_SHARD) {
                    feed(helper, assembler, item, count);
                }
            });
            old(helper, assembler);
            var check = AssemblyTransfers.check(player, Loadout.SCOUT);
            helper.assertTrue(lacks(check.missing(), 0, 0, 0, 1) && lacks(check.made(), 4, 1, 1, 0), "The port says " + check);
            put(assembler, WrightItem.tierStack(1));
            assembler.order(2, 1);
            for (int i = 0; i < 8; i++) {
                charge(assembler, FULL);
                run(assembler, whole());
            }
            helper.assertTrue(assembler.job() == null && assembler.orders().size() == 1 && stock(assembler, PartSlot.ROTOR, 2) == 4 && stock(assembler, PartSlot.CORE, 2) == 1
                    && stock(assembler, PartSlot.CHASSIS, 2) == 1 && holds(assembler, PartSlot.FABRICATOR.item(1)) == 1, "It did not make the other three and wait");
            feed(helper, assembler, Items.AMETHYST_SHARD, 2);
            run(assembler, 2 * whole() + 25);
            helper.assertTrue(assembler.done().size() == 1 && WrightItem.parts(assembler.done().getFirst()).equals(new Loadout(2, 2, 2, 2)), "It did not go on; job " + assembler.job());
        });
    }

    /** An Apex from raw things and Scout parts: every part through every tier, with one order in line. */
    @GameTest(template = "test_empty")
    public static void everyLevelIsMade(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            put(assembler, WrightItem.tierStack(4));
            assembler.order(5, 1);
            List<AssemblerRecipe> all = AssemblerRecipe.all(helper.getLevel());
            for (int i = 0; i < 60 && assembler.done().isEmpty(); i++) {
                // The player keeps the raw things filled up, and never puts in what an assembler makes.
                for (int slot = 0; slot < AdvancedAssemblerBlockEntity.SUPPLIES; slot++) {
                    Item item = assembler.supplies().belongs(slot);
                    if (item != null && AssemblerRecipe.making(all, item) == null) {
                        assembler.supplies().setStackInSlot(slot, new ItemStack(item, item.getDefaultMaxStackSize()));
                    }
                }
                for (PartSlot part : PartSlot.values()) {
                    assembler.stock().setStackInSlot(AdvancedAssemblerBlockEntity.slot(part, 1), new ItemStack(part.item(1), 8));
                }
                charge(assembler, FULL);
                run(assembler, whole());
                helper.assertTrue(assembler.orders().size() <= 1, "It fills the queue");
            }
            helper.assertTrue(assembler.done().size() == 1 && WrightItem.parts(assembler.done().getFirst()).equals(new Loadout(5, 5, 5, 5)),
                    "No Apex; job " + assembler.job() + ", lacks " + assembler.orders().stream().map(assembler::missing).toList() + ", plan " + assembler.plan().lacks());
        });
    }

    /** Saved in the middle, the wright called back, and broken: what it was making for the wright is never lost or doubled. */
    @GameTest(template = "test_empty")
    public static void whatItMakesByItselfIsNeverLost(GameTestHelper helper) {
        online(helper, player -> {
            var level = helper.getLevel();
            var first = assembler(helper, player);
            charge(first, FULL);
            feed(helper, first, Items.IRON_INGOT, 8);
            put(first, WrightItem.tierStack(1));
            first.order(2, 1);
            run(first, 25);
            helper.assertTrue(first.job() != null && first.job().own() && holds(first, Items.IRON_INGOT) == 0, "It did not begin the plating: " + first.job());
            helper.assertFalse(first.cancel(first.job().id()), "What it makes by itself was cancelled");
            var tag = first.saveWithFullMetadata(level.registryAccess());
            BlockPos pos = first.getBlockPos();
            level.removeBlockEntity(pos);
            level.setBlockEntity(BlockEntity.loadStatic(pos, level.getBlockState(pos), tag, level.registryAccess()));
            var assembler = (AdvancedAssemblerBlockEntity) level.getBlockEntity(pos);
            helper.assertTrue(assembler.job() != null && assembler.job().own(), "Not the same after a reload: " + assembler.job());
            assembler.cancel(assembler.orders().getFirst().id());
            run(assembler, 2 * whole());
            helper.assertTrue(assembler.job() == null && holds(assembler, ModItems.PLATINGS.get(1).get()) == 6 && assembler.done().size() == 1, "The plating or the Scout is not there");
            // And broken in the middle of the next.
            feed(helper, assembler, Items.IRON_INGOT, 1);
            feed(helper, assembler, Items.AMETHYST_SHARD, 2);
            feed(helper, assembler, PartSlot.FABRICATOR.item(1), 1);
            put(assembler, assembler.wrights().extractItem(AdvancedAssemblerBlockEntity.OUT, 1, false));
            assembler.order(2, 1);
            run(assembler, 40);
            helper.assertTrue(assembler.job() != null && assembler.job().own(), "It did not begin the head");
            level.destroyBlock(pos, true);
            Map<String, Integer> found = drops(helper, pos);
            helper.assertTrue(found.getOrDefault("minecraft:iron_ingot", 0) == 1 && found.getOrDefault("minecraft:amethyst_shard", 0) == 2 && found.getOrDefault("wrights:fabricator_mk1", 0) == 1
                    && found.getOrDefault("wrights:iron_plating", 0) == 6 && !found.containsKey("wrights:fabricator_mk2") && found.size() == 6, "It dropped " + found);
        });
    }

    private static void order(GameTestHelper helper, AdvancedAssemblerBlockEntity assembler, Item item) {
        helper.assertTrue(assembler.order(AssemblerRecipe.making(AssemblerRecipe.all(helper.getLevel()), item), 1) == 1, "Not ordered: " + item);
    }

    private static boolean makes(AdvancedAssemblerBlockEntity assembler, Item item, boolean own) {
        return assembler.job() != null && assembler.job().component() != null && assembler.job().component().makes().is(item) && assembler.job().own() == own;
    }

    /** The only two shards are for the Vector Head the player ordered, which waits for energy. The Ranger's own head is cheaper, but does not get them. */
    @GameTest(template = "test_empty")
    public static void itLeavesWhatAnOrderWaitsToUse(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            Map.of(Items.AMETHYST_SHARD, 2, Items.GOLD_INGOT, 1, ModItems.SWARM_THREAD.get(), 2, Items.IRON_INGOT, 1).forEach((item, count) -> feed(helper, assembler, item, count));
            feed(helper, assembler, PartSlot.FABRICATOR.item(1), 1);
            feed(helper, assembler, PartSlot.FABRICATOR.item(2), 1);
            order(helper, assembler, PartSlot.FABRICATOR.item(3));
            // The Ranger wants the head the order takes, too.
            put(assembler, WrightItem.tierStack(1));
            assembler.order(2, 1);
            int needs = AdvancedAssemblerBlockEntity.energy(assembler.orders().getFirst());
            charge(assembler, needs - 1);
            run(assembler, 45);
            helper.assertTrue(assembler.job() == null && holds(assembler, Items.AMETHYST_SHARD) == 2, "It took them for " + assembler.job());
            charge(assembler, 1);
            run(assembler, 1);
            helper.assertTrue(makes(assembler, PartSlot.FABRICATOR.item(3), false), "The order did not begin: " + assembler.job());
            charge(assembler, FULL);
            run(assembler, 2 * whole());
            helper.assertTrue(assembler.job() == null && stock(assembler, PartSlot.FABRICATOR, 3) == 1, "The order is not done");
            feed(helper, assembler, Items.AMETHYST_SHARD, 2);
            run(assembler, whole() + 25);
            helper.assertTrue(stock(assembler, PartSlot.FABRICATOR, 2) == 1, "The wright's own head is not made after that");
        });
    }

    /** An order with no room for what it makes keeps its iron, but only its own: with 8 more the wright's plating is made. */
    @GameTest(template = "test_empty")
    public static void itUsesWhatIsLeftBesideAnOrder(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            for (int slot = AdvancedAssemblerBlockEntity.OUT; slot < AdvancedAssemblerBlockEntity.WRIGHT_SLOTS; slot++) {
                assembler.wrights().setStackInSlot(slot, WrightItem.stack(Loadout.SCOUT, "Full " + slot, 1));
            }
            Map.of(Items.IRON_INGOT, 8, Items.COPPER_INGOT, 16, Items.REDSTONE, 8).forEach((item, count) -> feed(helper, assembler, item, count));
            order(helper, assembler, ModItems.LIFT_COIL.get());
            put(assembler, WrightItem.tierStack(1));
            assembler.order(2, 1);
            run(assembler, 45);
            helper.assertTrue(assembler.job() == null && holds(assembler, Items.IRON_INGOT) == 8, "It took the iron for " + assembler.job());
            feed(helper, assembler, Items.IRON_INGOT, 8);
            run(assembler, 25);
            helper.assertTrue(makes(assembler, ModItems.PLATINGS.get(1).get(), true) && holds(assembler, Items.IRON_INGOT) == 8, "It does not use the other iron: " + assembler.job());
            assembler.wrights().setStackInSlot(AdvancedAssemblerBlockEntity.GOODS, ItemStack.EMPTY);
            run(assembler, 2 * whole());
            helper.assertTrue(holds(assembler, ModItems.LIFT_COIL.get()) == 6, "The order was not made when there was room");
        });
    }

    /** An order that lacks what only the player can bring keeps nothing, or it and the wright could wait for each other for ever. */
    @GameTest(template = "test_empty")
    public static void anOrderThatCannotBeMadeHoldsUpNoWright(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            // The Ranger Core lacks a Scout Core, and that is on the wright: it comes off when the Ranger is done.
            Map.of(ModItems.PLATINGS.get(1).get(), 1, Items.GLOWSTONE_DUST, 2, Items.IRON_INGOT, 40).forEach((item, count) -> feed(helper, assembler, item, count));
            order(helper, assembler, PartSlot.CORE.item(2));
            Map.of(Items.COPPER_INGOT, 16, Items.REDSTONE, 64, Items.AMETHYST_SHARD, 2).forEach((item, count) -> feed(helper, assembler, item, count));
            feed(helper, assembler, PartSlot.ROTOR.item(1), 4);
            feed(helper, assembler, PartSlot.FABRICATOR.item(1), 1);
            feed(helper, assembler, PartSlot.CORE.item(2), 1);
            // Another that lacks its string, and one behind it that waits for that one's thread.
            order(helper, assembler, ModItems.PLATINGS.get(2).get());
            put(assembler, WrightItem.tierStack(1));
            assembler.order(2, 1);
            for (int i = 0; i < 9; i++) {
                charge(assembler, FULL);
                run(assembler, whole());
            }
            helper.assertTrue(assembler.done().stream().anyMatch(each -> each.getItem() instanceof WrightItem && WrightItem.parts(each).equals(new Loadout(2, 2, 2, 2))),
                    "No Ranger; job " + assembler.job() + ", in line " + assembler.orders().stream().map(assembler::missing).toList());
            helper.assertTrue(stock(assembler, PartSlot.CORE, 2) == 1, "The core that came off was not used for the order");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 700)
    public static void itLeavesWhatAnOrderFetchesTheRestForFromAe2(GameTestHelper helper) {
        if (!DigitalNetworks.ae2Loaded()) {
            helper.succeed();
            return;
        }
        fetches(helper, DigitalLink.Kind.AE2, pos -> WrightsGameTestsAe2Network.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(PartSlot.CHASSIS.item(2))));
    }

    @GameTest(template = "test_empty", timeoutTicks = 700)
    public static void itLeavesWhatAnOrderFetchesTheRestForFromRefinedStorage(GameTestHelper helper) {
        if (!DigitalNetworks.rsLoaded()) {
            helper.succeed();
            return;
        }
        fetches(helper, DigitalLink.Kind.RS, pos -> WrightsGameTestsRsNetwork.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(PartSlot.CHASSIS.item(2))));
    }

    /** The iron is there and the rest of a coil is in the network, from where it comes once a second. The wright's plating does not get in between. */
    private static void fetches(GameTestHelper helper, DigitalLink.Kind kind, Consumer<BlockPos> network) {
        var level = helper.getLevel();
        var player = login(helper);
        var assembler = assembler(helper, player);
        BlockPos pos = helper.absolutePos(new BlockPos(5, 1, 5));
        network.accept(pos);
        var link = new DigitalLink(kind, GlobalPos.of(level.dimension(), pos));
        SchematicLibrary.get(level.getServer()).setDigital(player.getUUID(), link);
        helper.runAfterDelay(60, () -> {
            into(player, link, new ItemStack(Items.COPPER_INGOT, 16));
            into(player, link, new ItemStack(Items.REDSTONE, 8));
        });
        helper.runAfterDelay(70, () -> {
            // No energy until both are in line, and then right after the network was last asked.
            order(helper, assembler, ModItems.LIFT_COIL.get());
            put(assembler, WrightItem.tierStack(1));
            assembler.order(2, 1);
            feed(helper, assembler, Items.IRON_INGOT, 8);
            charge(assembler, FULL);
            run(assembler, 1);
            boolean taken = assembler.job() != null && assembler.job().own();
            run(assembler, 25);
            boolean coil = makes(assembler, ModItems.LIFT_COIL.get(), false);
            logout(player);
            helper.assertTrue(!taken && coil, "The iron went to the wright; job " + assembler.job());
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 700)
    public static void itMakesRatherThanAsksAe2(GameTestHelper helper) {
        if (!DigitalNetworks.ae2Loaded()) {
            helper.succeed();
            return;
        }
        before(helper, DigitalLink.Kind.AE2, pos -> WrightsGameTestsAe2Network.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(PartSlot.CHASSIS.item(2))));
    }

    @GameTest(template = "test_empty", timeoutTicks = 700)
    public static void itMakesRatherThanAsksRefinedStorage(GameTestHelper helper) {
        if (!DigitalNetworks.rsLoaded()) {
            helper.succeed();
            return;
        }
        before(helper, DigitalLink.Kind.RS, pos -> WrightsGameTestsRsNetwork.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(PartSlot.CHASSIS.item(2))));
    }

    /** The network has a pattern for the kit, and also the iron and redstone to make one from: it is not asked, and those are fetched. */
    private static void before(GameTestHelper helper, DigitalLink.Kind kind, Consumer<BlockPos> network) {
        var level = helper.getLevel();
        var player = login(helper);
        var assembler = assembler(helper, player);
        BlockPos pos = helper.absolutePos(new BlockPos(5, 1, 5));
        network.accept(pos);
        var link = new DigitalLink(kind, GlobalPos.of(level.dimension(), pos));
        SchematicLibrary.get(level.getServer()).setDigital(player.getUUID(), link);
        charge(assembler, FULL);
        helper.runAfterDelay(60, () -> {
            into(player, link, new ItemStack(Items.STONE, 64));
            into(player, link, new ItemStack(Items.IRON_INGOT, 8));
            into(player, link, new ItemStack(Items.REDSTONE, 2));
        });
        helper.runAfterDelay(70, () -> {
            var check = AssemblyTransfers.check(player, Loadout.SCOUT);
            helper.assertTrue(lacks(check.made(), 0, 1, 0, 0) && lacks(check.ordered(), 0, 0, 0, 0) && lacks(check.missing(), 4, 0, 1, 1), "The port says " + check);
            put(assembler, WrightItem.tierStack(1));
            assembler.order(2, 1);
            run(assembler, 2 * whole() + 60);
            helper.assertTrue(stock(assembler, PartSlot.CHASSIS, 2) == 1, "It did not make the kit; job " + assembler.job());
        });
        helper.runAfterDelay(200, () -> {
            var chest = level.getCapability(Capabilities.ItemHandler.BLOCK, pos.above(2), Direction.UP);
            int stones = AdvancedAssemblerBlockEntity.count(chest, Items.STONE);
            logout(player);
            helper.assertTrue(stones == 0, kind + " was asked for " + stones + " kits as well");
            helper.succeed();
        });
    }
}
