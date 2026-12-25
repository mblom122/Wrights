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
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.AdvancedAssemblerBlockEntity.Why;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.menu.AdvancedAssemblerMenu;
import com.wrights.recipe.AssemblerRecipe;
import com.wrights.research.Research;
import com.wrights.research.ResearchLedger;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;

/** The Advanced Assembler keeps a chosen number of things in stock, and makes new ones when there are fewer. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsKeepStock {
    private WrightsGameTestsKeepStock() {
    }

    private static final Item ROTOR = PartSlot.ROTOR.item(2);

    private static Item plating() {
        return ModItems.PLATINGS.get(1).get();
    }

    private static Item coil() {
        return ModItems.LIFT_COIL.get();
    }

    private static AssemblerRecipe recipe(AdvancedAssemblerBlockEntity assembler, Item item) {
        return AssemblerRecipe.making(AssemblerRecipe.all(assembler.getLevel()), item);
    }

    private static void keep(GameTestHelper helper, AdvancedAssemblerBlockEntity assembler, Item item, int number) {
        AssemblerRecipe recipe = recipe(assembler, item);
        assembler.keep(recipe, number / recipe.makes().getCount());
        helper.assertTrue(assembler.kept(recipe).number() == number, "Keeps " + assembler.kept(recipe) + " of " + item + ", not " + number);
    }

    private static Why why(AdvancedAssemblerBlockEntity assembler, Item item) {
        return assembler.kept(recipe(assembler, item)).why();
    }

    /** That many whole jobs, with all the power it can use, and never anything in the queue. */
    private static void jobs(GameTestHelper helper, AdvancedAssemblerBlockEntity assembler, int count) {
        for (int i = 0; i < count; i++) {
            charge(assembler, FULL);
            run(assembler, whole() + 20);
            helper.assertTrue(assembler.orders().isEmpty(), "It fills the queue");
        }
    }

    private static boolean makes(AdvancedAssemblerBlockEntity assembler, Item item) {
        return assembler.job() != null && assembler.job().component() != null && assembler.job().component().makes().is(item);
    }

    private static void order(GameTestHelper helper, AdvancedAssemblerBlockEntity assembler, Item item) {
        helper.assertTrue(assembler.order(recipe(assembler, item), 1) == 1, "Not ordered: " + item);
    }

    private static void feed(GameTestHelper helper, AdvancedAssemblerBlockEntity assembler, Map<Item, Integer> items) {
        items.forEach((item, count) -> WrightsGameTestsAssembler.feed(helper, assembler, item, count));
    }

    private static void left(GameTestHelper helper, AdvancedAssemblerBlockEntity assembler, Map<Item, Integer> items) {
        items.forEach((item, count) -> helper.assertTrue(holds(assembler, item) == count, "There are " + holds(assembler, item) + " " + item + ", not " + count + "; job " + assembler.job()));
    }

    private static void fillOutput(AdvancedAssemblerBlockEntity assembler, int free) {
        for (int slot = AdvancedAssemblerBlockEntity.OUT; slot < AdvancedAssemblerBlockEntity.WRIGHT_SLOTS - free; slot++) {
            assembler.wrights().setStackInSlot(slot, WrightItem.stack(Loadout.SCOUT, "Full " + slot, 1));
        }
    }

    /** Nothing without a number. With one it makes just that many, and more when some are taken. */
    @GameTest(template = "test_empty")
    public static void itKeepsTheNumber(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            feed(helper, assembler, Map.of(Items.IRON_INGOT, 64));
            jobs(helper, assembler, 2);
            left(helper, assembler, Map.of(Items.IRON_INGOT, 64, plating(), 0));
            helper.assertTrue(why(assembler, plating()) == Why.OFF, "It says " + why(assembler, plating()));
            keep(helper, assembler, plating(), 12);
            run(assembler, 25);
            helper.assertTrue(makes(assembler, plating()) && assembler.job().forStock() && why(assembler, plating()) == Why.MAKING, "It did not begin: " + assembler.job());
            helper.assertFalse(assembler.cancel(assembler.job().id()), "What it makes for the stock was cancelled");
            jobs(helper, assembler, 4);
            left(helper, assembler, Map.of(Items.IRON_INGOT, 48, plating(), 12));
            helper.assertTrue(assembler.job() == null && why(assembler, plating()) == Why.FULL && assembler.kept(recipe(assembler, plating())).here() == 12, "Not full");
            for (int slot = 0; slot < AdvancedAssemblerBlockEntity.SUPPLIES; slot++) {
                if (assembler.supplies().getStackInSlot(slot).is(plating())) {
                    assembler.supplies().extractItem(slot, 1, false);
                }
            }
            jobs(helper, assembler, 3);
            left(helper, assembler, Map.of(Items.IRON_INGOT, 40, plating(), 17));
            assembler.keep(recipe(assembler, plating()), -5);
            helper.assertTrue(assembler.kept(recipe(assembler, plating())).number() == 0, "The number went below 0");
        });
    }

    /** All the way from raw things. Only the Scout rotors have to be given, and it uses no more than one set takes. */
    @GameTest(template = "test_empty")
    public static void aRangerRotorSetIsMadeFromRawThings(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            feed(helper, assembler, Map.of(Items.IRON_INGOT, 64, Items.COPPER_INGOT, 64, Items.REDSTONE, 64));
            keep(helper, assembler, ROTOR, 4);
            jobs(helper, assembler, 2);
            // Nothing is begun that cannot be finished.
            left(helper, assembler, Map.of(Items.IRON_INGOT, 64, Items.COPPER_INGOT, 64, Items.REDSTONE, 64));
            var kept = assembler.kept(recipe(assembler, ROTOR));
            helper.assertTrue(kept.why() == Why.LACKS && kept.lacks() == PartSlot.ROTOR.item(1), "It says " + kept);
            feed(helper, assembler, Map.of(PartSlot.ROTOR.item(1), 4));
            jobs(helper, assembler, 5);
            left(helper, assembler, Map.of(ROTOR, 4, PartSlot.ROTOR.item(1), 0, Items.IRON_INGOT, 48, Items.COPPER_INGOT, 48, Items.REDSTONE, 48, plating(), 2, coil(), 2));
            helper.assertTrue(assembler.job() == null, "It goes on");
        });
    }

    /** The best rotors from Scout rotors and raw things. That takes more redstone than there is room for at once, so it begins with a full slot. */
    @GameTest(template = "test_empty")
    public static void anApexRotorSetIsMadeFromRawThings(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            List<AssemblerRecipe> all = AssemblerRecipe.all(helper.getLevel());
            keep(helper, assembler, PartSlot.ROTOR.item(5), 4);
            for (int i = 0; i < 40 && holds(assembler, PartSlot.ROTOR.item(5)) < 4; i++) {
                for (int slot = 0; slot < AdvancedAssemblerBlockEntity.SUPPLIES; slot++) {
                    Item item = assembler.supplies().belongs(slot);
                    if (item != null && AssemblerRecipe.making(all, item) == null) {
                        assembler.supplies().setStackInSlot(slot, new ItemStack(item, item.getDefaultMaxStackSize()));
                    }
                }
                assembler.stock().setStackInSlot(AdvancedAssemblerBlockEntity.slot(PartSlot.ROTOR, 1), new ItemStack(PartSlot.ROTOR.item(1), 4));
                jobs(helper, assembler, 1);
            }
            helper.assertTrue(holds(assembler, PartSlot.ROTOR.item(5)) == 4, "No Apex rotors; " + assembler.kept(recipe(assembler, PartSlot.ROTOR.item(5))));
        });
    }

    /** A real hopper on top with a mix, and dirt that nothing takes in its first place. Both numbers are reached. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aHopperWithAMixServesTwoNumbers(GameTestHelper helper) {
        var player = login(helper);
        var assembler = assembler(helper, player);
        charge(assembler, FULL);
        keep(helper, assembler, plating(), 12);
        keep(helper, assembler, coil(), 6);
        BlockPos above = assembler.getBlockPos().above();
        helper.getLevel().setBlockAndUpdate(above, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        var hopper = (HopperBlockEntity) helper.getLevel().getBlockEntity(above);
        hopper.setItem(0, new ItemStack(Items.DIRT, 3));
        hopper.setItem(1, new ItemStack(Items.IRON_INGOT, 14));
        hopper.setItem(2, new ItemStack(Items.REDSTONE, 8));
        hopper.setItem(3, new ItemStack(Items.IRON_INGOT, 10));
        hopper.setItem(4, new ItemStack(Items.COPPER_INGOT, 16));
        helper.runAfterDelay(1000, () -> {
            logout(player);
            helper.assertTrue(hopper.countItem(Items.DIRT) == 3 && hopper.getItem(1).isEmpty() && hopper.getItem(4).isEmpty(), "The hopper is not done");
            left(helper, assembler, Map.of(plating(), 12, coil(), 6, Items.IRON_INGOT, 0, Items.COPPER_INGOT, 0, Items.REDSTONE, 0));
            helper.assertTrue(assembler.job() == null, "It goes on");
            helper.succeed();
        });
    }

    /** An order comes while it works for the stock: it is next, and then the stock goes on. */
    @GameTest(template = "test_empty")
    public static void anOrderGoesBeforeTheStock(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            feed(helper, assembler, Map.of(Items.IRON_INGOT, 64, Items.COPPER_INGOT, 64, Items.REDSTONE, 64));
            keep(helper, assembler, plating(), 18);
            run(assembler, 45);
            helper.assertTrue(makes(assembler, plating()) && assembler.job().forStock(), "It does not work for the stock: " + assembler.job());
            order(helper, assembler, coil());
            put(assembler, WrightItem.tierStack(1));
            for (int i = 0; i < whole() && !makes(assembler, coil()); i++) {
                run(assembler, 1);
                helper.assertTrue(assembler.job() == null || makes(assembler, coil()) || holds(assembler, plating()) == 0, "The stock went first");
            }
            helper.assertTrue(makes(assembler, coil()) && !assembler.job().forStock(), "The order is not next: " + assembler.job());
            jobs(helper, assembler, 4);
            left(helper, assembler, Map.of(plating(), 18, coil(), 6, Items.IRON_INGOT, 64 - 24 - 8));
        });
    }

    /** The iron there is belongs to an order that waits for copper. The stock takes only what is over, and says why it waits. */
    @GameTest(template = "test_empty")
    public static void theStockLeavesWhatAnOrderIsToUse(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            feed(helper, assembler, Map.of(Items.IRON_INGOT, 5));
            order(helper, assembler, coil());
            keep(helper, assembler, plating(), 12);
            // As a hopper brings it, one by one.
            for (int i = 0; i < 4; i++) {
                feed(helper, assembler, Map.of(Items.IRON_INGOT, 2));
                run(assembler, 45);
                helper.assertTrue(assembler.job() == null, "It took the order's iron with " + holds(assembler, Items.IRON_INGOT));
            }
            helper.assertTrue(why(assembler, plating()) == Why.LACKS, "It says " + why(assembler, plating()));
            feed(helper, assembler, Map.of(Items.IRON_INGOT, 3));
            run(assembler, whole() + 45);
            left(helper, assembler, Map.of(Items.IRON_INGOT, 8, plating(), 6));
            feed(helper, assembler, Map.of(Items.COPPER_INGOT, 16, Items.REDSTONE, 8));
            run(assembler, whole() + 45);
            left(helper, assembler, Map.of(coil(), 6));
        });
    }

    /** A Ranger waits for Scout rotors. What its other parts are made of is not for the stock, and neither are finished parts it is to have. */
    @GameTest(template = "test_empty")
    public static void theStockLeavesWhatAWrightIsToUse(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            put(assembler, WrightItem.tierStack(1));
            assembler.order(2, 1);
            feed(helper, assembler, Map.of(PartSlot.CHASSIS.item(2), 1, PartSlot.CORE.item(2), 1, PartSlot.FABRICATOR.item(2), 1, plating(), 4, Items.REDSTONE, 2));
            keep(helper, assembler, PartSlot.CHASSIS.item(2), 1);
            for (int i = 0; i < 3; i++) {
                charge(assembler, FULL);
                run(assembler, whole());
            }
            left(helper, assembler, Map.of(PartSlot.CHASSIS.item(2), 1, plating(), 4, Items.REDSTONE, 2));
            helper.assertTrue(assembler.kept(recipe(assembler, PartSlot.CHASSIS.item(2))).here() == 0, "The kit of the wright is counted as stock");
            // With plenty for both there is a kit for the stock, too.
            feed(helper, assembler, Map.of(Items.IRON_INGOT, 64, Items.COPPER_INGOT, 64, Items.REDSTONE, 60));
            for (int i = 0; i < 8; i++) {
                charge(assembler, FULL);
                run(assembler, whole());
            }
            left(helper, assembler, Map.of(PartSlot.CHASSIS.item(2), 2));
            feed(helper, assembler, Map.of(PartSlot.ROTOR.item(1), 4));
            for (int i = 0; i < 4; i++) {
                charge(assembler, FULL);
                run(assembler, whole());
            }
            helper.assertTrue(assembler.done().stream().anyMatch(each -> each.getItem() instanceof WrightItem && WrightItem.parts(each).equals(new Loadout(2, 2, 2, 2))), "No Ranger");
            left(helper, assembler, Map.of(PartSlot.CHASSIS.item(2), 1));
        });
    }

    /** The order takes more energy than the plating. The stock does not use up what the order waits for. */
    @GameTest(template = "test_empty")
    public static void theStockLeavesTheEnergyToAnOrder(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            load(assembler, 2, 1);
            put(assembler, WrightItem.tierStack(1));
            assembler.order(2, 1);
            feed(helper, assembler, Map.of(Items.IRON_INGOT, 64));
            keep(helper, assembler, plating(), 6);
            charge(assembler, com.wrights.WrightsConfig.assemblerEnergy(2) - 1);
            run(assembler, 60);
            helper.assertTrue(assembler.job() == null && why(assembler, plating()) == Why.ORDERS, "It began " + assembler.job() + ", " + why(assembler, plating()));
            charge(assembler, 1);
            run(assembler, whole() + 45);
            helper.assertTrue(assembler.done().size() == 1 && assembler.job() == null && why(assembler, plating()) == Why.ENERGY, "Not done, or " + why(assembler, plating()));
            charge(assembler, FULL);
            run(assembler, whole() + 45);
            left(helper, assembler, Map.of(plating(), 6));
        });
    }

    /** Vector rotors are made of Ranger rotors. Both are kept: four more are made, and the four that are kept stay. */
    @GameTest(template = "test_empty")
    public static void oneNumberDoesNotEatAnother(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            Item vector = PartSlot.ROTOR.item(3);
            feed(helper, assembler, Map.of(ROTOR, 4, ModItems.PLATINGS.get(2).get(), 4, coil(), 8, Items.REDSTONE, 64));
            keep(helper, assembler, ROTOR, 4);
            keep(helper, assembler, vector, 4);
            jobs(helper, assembler, 3);
            left(helper, assembler, Map.of(ROTOR, 4, vector, 0, coil(), 8));
            feed(helper, assembler, Map.of(plating(), 4, PartSlot.ROTOR.item(1), 4));
            for (int i = 0; i < 4 * whole(); i++) {
                charge(assembler, FULL);
                run(assembler, 1);
                helper.assertTrue(holds(assembler, ROTOR) >= 4, "It used the rotors that are kept for " + assembler.job());
            }
            left(helper, assembler, Map.of(ROTOR, 4, vector, 4, coil(), 0));
        });
    }

    /** Iron for either a stack of plating or a bit of both. The one that has least of its number goes first, and is finished once begun. */
    @GameTest(template = "test_empty")
    public static void twoNumbersShareTheIron(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            feed(helper, assembler, Map.of(Items.IRON_INGOT, 40, Items.COPPER_INGOT, 64, Items.REDSTONE, 64, PartSlot.ROTOR.item(1), 8));
            keep(helper, assembler, plating(), 60);
            keep(helper, assembler, ROTOR, 4);
            jobs(helper, assembler, 7);
            // Two platings and one coil for the rotors at most, and the rest is plating.
            left(helper, assembler, Map.of(ROTOR, 4, PartSlot.ROTOR.item(1), 4, Items.IRON_INGOT, 0, plating(), 4 * 6 - 4, coil(), 2));
            helper.assertTrue(assembler.job() == null, "It goes on");
        });
    }

    /** A pipe below gets what is kept in stock, also parts, and new ones are made. It does not get raw things, or parts for a wright in line. */
    @GameTest(template = "test_empty")
    public static void aPipeBelowEmptiesTheStock(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            var pipe = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, assembler.getBlockPos(), Direction.DOWN);
            var side = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, assembler.getBlockPos(), Direction.EAST);
            feed(helper, assembler, Map.of(plating(), 24, Items.REDSTONE, 6, PartSlot.CHASSIS.item(2), 2, PartSlot.CORE.item(2), 1));
            helper.assertTrue(pull(pipe).isEmpty(), "It gives out parts with no number");
            keep(helper, assembler, PartSlot.CHASSIS.item(2), 1);
            helper.assertTrue(pull(side).isEmpty(), "It gives out parts on a side");
            put(assembler, WrightItem.tierStack(1));
            assembler.order(2, 1);
            Map<Item, Integer> out = pull(pipe);
            helper.assertTrue(out.equals(Map.of(PartSlot.CHASSIS.item(2), 1)), "Beside the wright's own kit it gave out " + out);
            assembler.cancel(assembler.orders().getFirst().id());
            for (int slot = AdvancedAssemblerBlockEntity.OUT; slot < AdvancedAssemblerBlockEntity.WRIGHT_SLOTS; slot++) {
                assembler.wrights().setStackInSlot(slot, ItemStack.EMPTY);
            }
            int got = 0;
            for (int i = 0; i < 5; i++) {
                out = pull(pipe);
                helper.assertTrue(out.isEmpty() || out.keySet().equals(java.util.Set.of(PartSlot.CHASSIS.item(2))), "It gave out " + out);
                got += out.getOrDefault(PartSlot.CHASSIS.item(2), 0);
                jobs(helper, assembler, 1);
            }
            left(helper, assembler, Map.of(Items.REDSTONE, 0, plating(), 12, PartSlot.CORE.item(2), 1));
            helper.assertTrue(got + holds(assembler, PartSlot.CHASSIS.item(2)) == 4, "Kits: " + got);
        });
    }

    private static Map<Item, Integer> pull(net.neoforged.neoforge.items.IItemHandler from) {
        Map<Item, Integer> out = new java.util.HashMap<>();
        for (int slot = 0; slot < from.getSlots(); slot++) {
            ItemStack would = from.extractItem(slot, 64, true);
            ItemStack got = from.extractItem(slot, 64, false);
            if (!ItemStack.matches(would, got)) {
                throw new net.minecraft.gametest.framework.GameTestAssertException("Said " + would + " and gave " + got);
            }
            if (!got.isEmpty()) {
                out.merge(got.getItem(), got.getCount(), Integer::sum);
            }
        }
        return out;
    }

    /** What is made on the way for something better is not pulled out from under it. */
    @GameTest(template = "test_empty")
    public static void aPipeDoesNotStarveWhatIsMadeOfTheSame(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            var pipe = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, assembler.getBlockPos(), Direction.DOWN);
            Item vector = PartSlot.ROTOR.item(3);
            feed(helper, assembler, Map.of(plating(), 60, ModItems.PLATINGS.get(2).get(), 8, coil(), 60, Items.REDSTONE, 64, PartSlot.ROTOR.item(1), 24));
            keep(helper, assembler, ROTOR, 4);
            keep(helper, assembler, vector, 4);
            Map<Item, Integer> out = new java.util.HashMap<>();
            for (int i = 0; i < 7 * whole(); i++) {
                charge(assembler, FULL);
                run(assembler, 1);
                pull(pipe).forEach((item, count) -> out.merge(item, count, Integer::sum));
            }
            helper.assertTrue(out.getOrDefault(vector, 0) >= 4 && out.getOrDefault(ROTOR, 0) >= 4, "The pipe got " + out);
        });
    }

    /** Four finished wrights lie there and one place is free. A module for the stock waits, but an order may use it. */
    @GameTest(template = "test_empty")
    public static void oneOutputPlaceIsLeftForOrders(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            Item module = ModItems.CARRY_MODULE.get();
            AssemblerRecipe carry = recipe(assembler, module);
            carry.needs().forEach((item, count) -> feed(helper, assembler, Map.of(item, 2 * count)));
            fillOutput(assembler, 1);
            keep(helper, assembler, module, 1);
            jobs(helper, assembler, 2);
            helper.assertTrue(holds(assembler, module) == 0 && why(assembler, module) == Why.ROOM, "It says " + why(assembler, module));
            order(helper, assembler, module);
            run(assembler, whole() + 25);
            helper.assertTrue(holds(assembler, module) == 1 && why(assembler, module) == Why.FULL, "The order was not made, or " + why(assembler, module));
            assembler.wrights().setStackInSlot(AdvancedAssemblerBlockEntity.WRIGHT_SLOTS - 1, ItemStack.EMPTY);
            assembler.wrights().setStackInSlot(AdvancedAssemblerBlockEntity.GOODS, ItemStack.EMPTY);
            jobs(helper, assembler, 2);
            helper.assertTrue(holds(assembler, module) == 1, "It did not go on when there was room");
        });
    }

    /** The numbers and the job are the same after a reload, broken it drops everything, and a world from before has no numbers. */
    @GameTest(template = "test_empty")
    public static void theNumberIsSaved(GameTestHelper helper) {
        online(helper, player -> {
            var level = helper.getLevel();
            var first = assembler(helper, player);
            charge(first, FULL);
            feed(helper, first, Map.of(Items.IRON_INGOT, 16));
            keep(helper, first, plating(), 12);
            keep(helper, first, ROTOR, 8);
            run(first, 45);
            helper.assertTrue(first.job() != null && first.job().forStock(), "It did not begin");
            var tag = first.saveWithFullMetadata(level.registryAccess());
            helper.assertFalse(first.getUpdateTag(level.registryAccess()).toString().contains("Goals"), "Everybody near is sent the numbers");
            BlockPos pos = first.getBlockPos();
            level.removeBlockEntity(pos);
            level.setBlockEntity(BlockEntity.loadStatic(pos, level.getBlockState(pos), tag, level.registryAccess()));
            var second = (AdvancedAssemblerBlockEntity) level.getBlockEntity(pos);
            helper.assertTrue(second.kept(recipe(second, plating())).number() == 12 && second.kept(recipe(second, ROTOR)).number() == 8 && second.job().forStock(), "Not the same after a reload");
            for (int i = 0; i < whole() && holds(second, plating()) == 0; i++) {
                run(second, 1);
            }
            left(helper, second, Map.of(plating(), 6));
            run(second, 10);
            helper.assertTrue(makes(second, plating()) && holds(second, Items.IRON_INGOT) == 0, "It did not go on");
            tag = second.saveWithFullMetadata(level.registryAccess());
            level.destroyBlock(pos, true);
            Map<String, Integer> found = drops(helper, pos);
            helper.assertTrue(found.equals(Map.of("wrights:advanced_assembler", 1, "wrights:iron_plating", 6, "minecraft:iron_ingot", 8)), "It dropped " + found);
            tag.remove("Goals");
            tag.remove("Job");
            var old = assembler(helper, player);
            old.loadWithComponents(tag, level.registryAccess());
            helper.assertTrue(old.kept(recipe(old, plating())).number() == 0, "An old world has a number");
            jobs(helper, old, 1);
            left(helper, old, Map.of(plating(), 6));
        });
    }

    /** Only the owner, not as a spectator, only what is researched, in whole batches and not more than there is room for. */
    @GameTest(template = "test_empty")
    public static void onlyTheOwnerSetsTheNumber(GameTestHelper helper) {
        online(helper, player -> {
            var stranger = fake(helper);
            research(helper, stranger);
            var assembler = assembler(helper, player);
            List<AssemblerRecipe> all = AssemblerRecipe.all(helper.getLevel());
            int rotor = all.indexOf(recipe(assembler, ROTOR));
            var own = assembler.createMenu(1, player.getInventory(), player);
            var theirs = assembler.createMenu(2, stranger.getInventory(), stranger);
            java.util.function.IntSupplier number = () -> assembler.kept(all.get(rotor)).number();
            helper.assertTrue(!theirs.clickMenuButton(stranger, AdvancedAssemblerMenu.keep(rotor, true, false)) && number.getAsInt() == 0, "A stranger could set it");
            helper.assertTrue(own.clickMenuButton(player, AdvancedAssemblerMenu.keep(rotor, true, false)) && number.getAsInt() == 4, "The owner could not set it");
            helper.assertTrue(!theirs.clickMenuButton(stranger, AdvancedAssemblerMenu.keep(rotor, false, true)) && number.getAsInt() == 4, "A stranger could lower it");
            own.clickMenuButton(player, AdvancedAssemblerMenu.keep(rotor, true, true));
            helper.assertTrue(number.getAsInt() == 24, "Shift gave " + number.getAsInt());
            for (int i = 0; i < 5; i++) {
                own.clickMenuButton(player, AdvancedAssemblerMenu.keep(rotor, true, true));
            }
            helper.assertTrue(number.getAsInt() == 64 && AdvancedAssemblerBlockEntity.mostKept(all.get(rotor)) == 64 && AdvancedAssemblerBlockEntity.mostKept(recipe(assembler, plating())) == 60,
                    "The most is " + number.getAsInt());
            own.clickMenuButton(player, AdvancedAssemblerMenu.keep(rotor, false, false));
            helper.assertTrue(number.getAsInt() == 60, "Minus gave " + number.getAsInt());
            helper.assertFalse(own.clickMenuButton(player, AdvancedAssemblerMenu.keep(all.size(), true, false)), "It keeps what there is no recipe for");
            player.setGameMode(GameType.SPECTATOR);
            boolean could = own.clickMenuButton(player, AdvancedAssemblerMenu.keep(rotor, false, false));
            player.setGameMode(GameType.SURVIVAL);
            helper.assertTrue(!could && number.getAsInt() == 60, "A spectator could set it");
        });
        // Someone with no research but for what plating takes.
        var beginner = login(helper);
        var assembler = assembler(helper, null);
        assembler.own(beginner.getUUID());
        assembler.keep(recipe(assembler, ROTOR), 1);
        boolean refused = assembler.kept(recipe(assembler, ROTOR)).number() == 0;
        ResearchLedger.get(helper.getLevel().getServer()).finish(beginner.getUUID(), Research.partNode(PartSlot.ROTOR, 2));
        assembler.keep(recipe(assembler, ROTOR), 1);
        boolean taken = assembler.kept(recipe(assembler, ROTOR)).number() == 4;
        logout(beginner);
        helper.assertTrue(refused && taken, "Research is not asked for, or not enough");
    }

    @GameTest(template = "test_empty", timeoutTicks = 700)
    public static void theStockNeverAsksAe2(GameTestHelper helper) {
        if (!DigitalNetworks.ae2Loaded()) {
            helper.succeed();
            return;
        }
        alone(helper, DigitalLink.Kind.AE2, pos -> WrightsGameTestsAe2Network.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(PartSlot.CHASSIS.item(2))));
    }

    @GameTest(template = "test_empty", timeoutTicks = 700)
    public static void theStockNeverAsksRefinedStorage(GameTestHelper helper) {
        if (!DigitalNetworks.rsLoaded()) {
            helper.succeed();
            return;
        }
        alone(helper, DigitalLink.Kind.RS, pos -> WrightsGameTestsRsNetwork.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(PartSlot.CHASSIS.item(2))));
    }

    /** The network can make the kit and holds what it is made of. None of that is used, also not with another order in line. */
    private static void alone(GameTestHelper helper, DigitalLink.Kind kind, Consumer<BlockPos> network) {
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
            into(player, link, new ItemStack(Items.IRON_INGOT, 64));
            into(player, link, new ItemStack(Items.REDSTONE, 2));
        });
        helper.runAfterDelay(70, () -> {
            keep(helper, assembler, PartSlot.CHASSIS.item(2), 1);
            order(helper, assembler, coil());
        });
        helper.runAfterDelay(240, () -> {
            var chest = level.getCapability(Capabilities.ItemHandler.BLOCK, pos.above(2), Direction.UP);
            int stones = AdvancedAssemblerBlockEntity.count(chest, Items.STONE);
            boolean waits = assembler.job() == null && holds(assembler, PartSlot.CHASSIS.item(2)) == 0 && holds(assembler, Items.IRON_INGOT) == 8 && holds(assembler, Items.REDSTONE) == 2;
            // The order is gone, and with it the claim on the iron: now it makes the kit of just that.
            assembler.cancel(assembler.orders().getFirst().id());
            run(assembler, 3 * whole());
            int kits = holds(assembler, PartSlot.CHASSIS.item(2));
            logout(player);
            helper.assertTrue(stones == 0 && waits, kind + " was asked for " + stones + " kits, or the stock used what the order fetched");
            helper.assertTrue(kits == 1, "No kit of what lies there");
            helper.succeed();
        });
    }
}
