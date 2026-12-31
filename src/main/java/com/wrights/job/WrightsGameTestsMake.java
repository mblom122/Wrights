package com.wrights.job;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.BasicAssemblerBlock;
import com.wrights.block.BasicAssemblerBlockEntity;
import com.wrights.block.ModBlocks;
import com.wrights.drone.PartSlot;
import com.wrights.item.ModItems;
import com.wrights.item.WrightPartItem;
import com.wrights.menu.BasicAssemblerMenu;
import com.wrights.platform.Levels;
import com.wrights.platform.Nbt;
import com.wrights.recipe.AssemblerRecipe;
import com.wrights.research.ResearchNode;

/** Making parts and materials in the Basic Assembler, and the recipes both assemblers share. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsMake {
    private static final BlockPos AT = new BlockPos(2, 1, 2);

    private WrightsGameTestsMake() {
    }

    private static BasicAssemblerBlockEntity bench(GameTestHelper helper) {
        helper.setBlock(AT, ModBlocks.BASIC_ASSEMBLER.get());
        return WrightsGameTestsHelp.blockEntity(helper, AT);
    }

    private static AssemblerRecipe recipe(GameTestHelper helper, Item item) {
        return AssemblerRecipe.making(AssemblerRecipe.all(helper.getLevel()), item);
    }

    private static BasicAssemblerMenu open(BasicAssemblerBlockEntity bench, Player player) {
        var menu = (BasicAssemblerMenu) bench.createMenu(1, player.getInventory(), player);
        menu.clickMenuButton(player, BasicAssemblerMenu.MAKE_PAGE);
        return menu;
    }

    private static void choose(GameTestHelper helper, BasicAssemblerMenu menu, Player player, Item item) {
        int index = menu.recipes().indexOf(recipe(helper, item));
        helper.assertTrue(index >= 0 && menu.clickMenuButton(player, BasicAssemblerMenu.choose(index)) && menu.chosen().makes().is(item), "Could not choose " + item);
    }

    /** Shift-clicks everything the player carries. */
    private static void shiftIn(BasicAssemblerMenu menu, Player player) {
        for (var slot : menu.slots) {
            if (slot.container == player.getInventory() && slot.hasItem()) {
                menu.quickMoveStack(player, slot.index);
            }
        }
    }

    private static void run(BasicAssemblerBlockEntity bench, int ticks) {
        for (int i = 0; i < ticks; i++) {
            BasicAssemblerBlockEntity.serverTick(bench.getLevel(), bench.getBlockPos(), bench.getBlockState(), bench);
        }
    }

    private static int ticks(AssemblerRecipe recipe) {
        return BasicAssemblerBlockEntity.ticks(recipe, node -> true);
    }

    /** What the player and the blocks round the bench hold of an item. */
    private static int carried(Player player, Item item) {
        return player.getInventory().countItem(item);
    }

    private static ServerPlayer novice(GameTestHelper helper) {
        return FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Maker"));
    }

    /** One who has done all research. */
    private static ServerPlayer player(GameTestHelper helper) {
        var player = novice(helper);
        for (ResearchNode node : ResearchNode.values()) {
            WrightsGameTestsParts.finish(helper, player, node);
        }
        return player;
    }

    /** AE2 and Refined Storage tell recipes apart by what goes in; two alike would make the wrong thing. */
    @GameTest(template = "test_empty")
    public static void noTwoRecipesTakeTheSame(GameTestHelper helper) {
        var takes = new HashSet<Map<Item, Integer>>();
        var makes = new HashSet<Item>();
        for (AssemblerRecipe recipe : AssemblerRecipe.all(helper.getLevel())) {
            helper.assertTrue(takes.add(recipe.needs()), recipe + " takes the same as another");
            helper.assertTrue(makes.add(recipe.makes().getItem()), recipe + " makes the same as another");
            helper.assertTrue(recipe.needs().size() == recipe.takes().size(), recipe + " has an ingredient twice");
            helper.assertTrue(recipe.takes().stream().allMatch(each -> each.getCount() <= each.getMaxStackSize() && each.isComponentsPatchEmpty()), recipe + " does not fit in its boxes");
            helper.assertTrue(!(recipe.makes().getItem() instanceof WrightPartItem part) || part.tier() == recipe.tier(), recipe + " has another tier than its part");
        }
        helper.succeed();
    }

    /** Every wright part from tier 2 up is made in an assembler: Ranger and Vector in either, Tempest and Apex in the Advanced one. */
    @GameTest(template = "test_empty")
    public static void everyPartHasAnAssembler(GameTestHelper helper) {
        for (int tier = 2; tier <= 5; tier++) {
            for (PartSlot slot : PartSlot.values()) {
                AssemblerRecipe recipe = recipe(helper, slot.item(tier));
                helper.assertTrue(recipe != null && recipe.makes().getCount() == slot.perWright(), slot + " " + tier + " is made with " + recipe);
                helper.assertTrue((recipe.maker() == AssemblerRecipe.Maker.BASIC) == tier <= 3, slot + " " + tier + " is made in the wrong assembler");
            }
        }
        List<AssemblerRecipe> basic = AssemblerRecipe.basic(helper.getLevel());
        for (AssemblerRecipe recipe : basic) {
            for (ItemStack each : recipe.takes()) {
                AssemblerRecipe maker = recipe(helper, each.getItem());
                helper.assertTrue(maker == null || basic.contains(maker), recipe + " needs something only the Advanced Assembler makes");
            }
        }
        helper.succeed();
    }

    /** JEI's page of each assembler lists just what that block makes, and the tooltip names the simplest one and what a crafting grid does. */
    @GameTest(template = "test_empty")
    public static void thePagesAndTooltipsFollowTheRecipes(GameTestHelper helper) {
        var level = helper.getLevel();
        var all = AssemblerRecipe.all(level);
        var bench = bench(helper);
        helper.assertTrue(AssemblerRecipe.Maker.BASIC.makes(level).equals(open(bench, novice(helper)).recipes()), "The Basic Assembler's page has something else than its screen");
        helper.assertTrue(AssemblerRecipe.Maker.ADVANCED.makes(level).equals(all) && all.containsAll(AssemblerRecipe.Maker.BASIC.makes(level)), "The Advanced Assembler's page lacks something");
        for (AssemblerRecipe recipe : all) {
            Item item = recipe.makes().getItem();
            boolean crafted = level.getRecipeManager().getAllRecipesFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING).stream()
                    .anyMatch(found -> found.value().getResultItem(level.registryAccess()).is(item));
            var tooltip = new java.util.ArrayList<net.minecraft.network.chat.Component>();
            AssemblerRecipe.hint(item, level, tooltip);
            String key = tooltip.size() == 1 && tooltip.getFirst().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text ? text.getKey() : "";
            String how = !crafted ? "made_in_" : item instanceof WrightPartItem ? "can_be_made_in_" : "more_in_";
            helper.assertTrue(key.equals("item.wrights." + how + (recipe.maker() == AssemblerRecipe.Maker.BASIC ? "basic" : "advanced")), item + " says " + tooltip);
        }
        helper.succeed();
    }

    /** Each of them with the screen's own buttons and Shift-click, two sets in one go, taken by clicking the picture. */
    @GameTest(template = "test_empty")
    public static void theBasicAssemblerMakesEveryPart(GameTestHelper helper) {
        for (AssemblerRecipe recipe : AssemblerRecipe.basic(helper.getLevel())) {
            var bench = bench(helper);
            var player = player(helper);
            var menu = open(bench, player);
            choose(helper, menu, player, recipe.makes().getItem());
            int slot = 9;
            for (ItemStack each : recipe.takes()) {
                player.getInventory().setItem(slot++, each.copyWithCount(2 * each.getCount()));
            }
            shiftIn(menu, player);
            helper.assertTrue(player.getInventory().isEmpty(), "Shift-click left some behind for " + recipe);
            helper.assertTrue(menu.clickMenuButton(player, BasicAssemblerMenu.MAKE) && bench.working() && menu.making(), "Did not start on " + recipe);
            helper.assertTrue(bench.getBlockState().getValue(BasicAssemblerBlock.WORKING), "The lamp is off");
            int ticks = ticks(recipe);
            run(bench, ticks - 1);
            helper.assertTrue(menu.finished(menu.recipes().indexOf(recipe)) == 0 && menu.inBox(0) == 2 * recipe.takes().getFirst().getCount(), "Used before it was done: " + recipe);
            run(bench, 1);
            helper.assertTrue(menu.finished(menu.recipes().indexOf(recipe)) == recipe.makes().getCount() && bench.working(), "One set is not done: " + recipe);
            run(bench, ticks);
            helper.assertTrue(!bench.running() && !bench.getBlockState().getValue(BasicAssemblerBlock.WORKING), "Did not stop after two sets of " + recipe);
            helper.assertTrue(menu.clickMenuButton(player, BasicAssemblerMenu.TAKE), "Nothing to take");
            helper.assertTrue(carried(player, recipe.makes().getItem()) == 2 * recipe.makes().getCount(), "Got " + carried(player, recipe.makes().getItem()) + " from " + recipe);
            for (int i = 0; i < recipe.takes().size(); i++) {
                helper.assertTrue(menu.inBox(i) == 0, "Left over: " + recipe);
            }
            helper.setBlock(AT, Blocks.AIR);
        }
        helper.killAllEntities();
        helper.succeed();
    }

    /** Materials take 10, 6 and 3 seconds, and parts as long as a wright: 20, 12 and 8. */
    @GameTest(template = "test_empty")
    public static void materialsAreQuickerThanParts(GameTestHelper helper) {
        int[] materials = {200, 120, 60};
        int[] parts = {400, 240, 160};
        for (int speed = 0; speed < 3; speed++) {
            var player = novice(helper);
            for (ResearchNode node : ResearchNode.values()) {
                if (node != ResearchNode.ASSEMBLER_FAST_2 && node != ResearchNode.ASSEMBLER_FAST_1 || speed == 2 || speed == 1 && node == ResearchNode.ASSEMBLER_FAST_1) {
                    WrightsGameTestsParts.finish(helper, player, node);
                }
            }
            for (AssemblerRecipe recipe : AssemblerRecipe.basic(helper.getLevel())) {
                Item made = recipe.makes().getItem();
                int ticks = (made instanceof WrightPartItem ? parts : materials)[speed];
                var bench = bench(helper);
                bench.make().choose(recipe);
                fill(bench.make().boxes(), recipe);
                helper.assertTrue(bench.make(player), "Did not start on " + recipe);
                run(bench, ticks - 1);
                helper.assertTrue(bench.make().finished(made) == 0, made + " was done before " + ticks + " ticks, at speed " + speed);
                run(bench, 1);
                helper.assertTrue(bench.make().finished(made) == recipe.makes().getCount(), made + " was not done after " + ticks + " ticks, at speed " + speed + ", but takes " + bench.ticks());
                helper.setBlock(AT, Blocks.AIR);
                helper.killAllEntities();
            }
        }
        helper.succeed();
    }

    /** A batch from a world saved when it took another time goes on for that time, and is made once. */
    @GameTest(template = "test_empty")
    public static void aBatchBegunWithAnotherLengthIsFinished(GameTestHelper helper) {
        var level = helper.getLevel();
        var bench = bench(helper);
        AssemblerRecipe recipe = recipe(helper, ModItems.LIFT_COIL.get());
        bench.make().choose(recipe);
        recipe.takes().forEach(each -> bench.make().boxes().setStackInSlot(recipe.takes().indexOf(each), each.copy()));
        helper.assertTrue(bench.make(player(helper)), "Did not start");
        var tag = bench.saveWithoutMetadata(level.registryAccess());
        tag.putInt("Ticks", 250);
        tag.putInt("Progress", 230);
        var restored = new BasicAssemblerBlockEntity(bench.getBlockPos(), bench.getBlockState());
        Levels.load(restored, tag, level.registryAccess());
        restored.setLevel(level);
        run(restored, 19);
        helper.assertTrue(restored.working() && restored.make().finished(ModItems.LIFT_COIL.get()) == 0, "Done too early");
        run(restored, 1);
        helper.assertTrue(!restored.running() && restored.make().finished(ModItems.LIFT_COIL.get()) == 6, "Not finished");
        helper.succeed();
    }

    /** A stop, another choice and a save lose nothing, and a broken bench drops it all. */
    @GameTest(template = "test_empty")
    public static void nothingIsLostOnTheMakePage(GameTestHelper helper) {
        var level = helper.getLevel();
        var bench = bench(helper);
        var player = player(helper);
        var menu = open(bench, player);
        Item coil = ModItems.LIFT_COIL.get();
        Item copper = ModItems.PLATINGS.get(0).get();
        AssemblerRecipe recipe = recipe(helper, coil);
        choose(helper, menu, player, coil);
        Map<Item, Integer> put = new HashMap<>();
        int slot = 9;
        for (ItemStack each : recipe.takes()) {
            put.put(each.getItem(), 3 * each.getCount());
            player.getInventory().setItem(slot++, each.copyWithCount(3 * each.getCount()));
        }
        shiftIn(menu, player);
        helper.assertTrue(menu.clickMenuButton(player, BasicAssemblerMenu.MAKE), "Did not start");
        int ticks = ticks(recipe);
        run(bench, ticks + ticks / 2);
        helper.assertFalse(menu.clickMenuButton(player, BasicAssemblerMenu.choose(0)) || !menu.chosen().makes().is(coil), "The choice changed while it worked");
        helper.assertFalse(bench.start(player), "It also builds a wright");

        var restored = new BasicAssemblerBlockEntity(bench.getBlockPos(), bench.getBlockState());
        Levels.load(restored, bench.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        restored.setLevel(level);
        run(restored, ticks - ticks / 2);
        helper.assertTrue(restored.make().finished(coil) == 2 * recipe.makes().getCount() && restored.working(), "The work did not go on after a save");

        helper.assertTrue(menu.clickMenuButton(player, BasicAssemblerMenu.STOP) && !bench.running(), "Did not stop");
        choose(helper, menu, player, copper);
        helper.assertTrue(menu.finished(menu.recipes().indexOf(recipe)) == recipe.makes().getCount(), "Finished things were lost with the choice");
        choose(helper, menu, player, coil);
        for (int i = 0; i < recipe.takes().size(); i++) {
            helper.assertTrue(menu.inBox(i) == 2 * recipe.takes().get(i).getCount(), "Ingredients were lost: " + menu.inBox(i));
        }
        helper.assertTrue(menu.clickMenuButton(player, BasicAssemblerMenu.MAKE), "Did not start again");
        run(bench, ticks / 2);
        level.destroyBlock(helper.absolutePos(AT), false);
        Map<Item, Integer> dropped = new HashMap<>();
        for (ItemEntity each : level.getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(AT)).inflate(2))) {
            dropped.merge(each.getItem().getItem(), each.getItem().getCount(), Integer::sum);
            each.discard();
        }
        Map<Item, Integer> expected = new HashMap<>(Map.of(coil, recipe.makes().getCount()));
        recipe.takes().forEach(each -> expected.put(each.getItem(), 2 * each.getCount()));
        helper.assertTrue(dropped.equals(expected), "Dropped " + dropped + ", not " + expected);
        helper.succeed();
    }

    /** It waits while the finished stack is full, and goes on when it is taken. A full player leaves the rest on the bench. */
    @GameTest(template = "test_empty")
    public static void makingWaitsForRoom(GameTestHelper helper) {
        var bench = bench(helper);
        var player = player(helper);
        var menu = open(bench, player);
        Item copper = ModItems.PLATINGS.get(0).get();
        AssemblerRecipe recipe = recipe(helper, copper);
        choose(helper, menu, player, copper);
        int most = copper.getDefaultMaxStackSize() / recipe.makes().getCount();
        var boxes = bench.make().boxes();
        for (int made = 0; made < most; made++) {
            fill(boxes, recipe);
            helper.assertTrue(bench.running() || bench.make(player), "Did not start");
            run(bench, ticks(recipe));
        }
        fill(boxes, recipe);
        helper.assertFalse(!bench.running() && bench.make(player), "It started with no room");
        run(bench, 5 * ticks(recipe));
        int full = most * recipe.makes().getCount();
        helper.assertTrue(bench.make().finished(copper) == full && !bench.working(), "It went over a stack: " + bench.make().finished(copper));

        for (int i = 0; i < 36; i++) {
            player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
        }
        helper.assertFalse(menu.clickMenuButton(player, BasicAssemblerMenu.TAKE), "Taken with no room");
        player.getInventory().setItem(3, new ItemStack(copper, 60));
        helper.assertTrue(menu.clickMenuButton(player, BasicAssemblerMenu.TAKE) && bench.make().finished(copper) == full - 4 && carried(player, copper) == 64,
                "The rest was lost: " + bench.make().finished(copper));
        player.getInventory().clearContent();
        helper.assertTrue(menu.clickMenuButton(player, BasicAssemblerMenu.TAKE) && carried(player, copper) == full - 4, "Could not take the rest");
        helper.assertTrue(bench.running() || bench.make(player), "Did not start again");
        run(bench, ticks(recipe) + 1);
        helper.assertTrue(bench.make().finished(copper) == recipe.makes().getCount(), "It did not go on");
        helper.succeed();
    }

    private static void fill(net.neoforged.neoforge.items.IItemHandlerModifiable boxes, AssemblerRecipe recipe) {
        for (int i = 0; i < recipe.takes().size(); i++) {
            boxes.setStackInSlot(i, recipe.takes().get(i).copyWithCount(2 * recipe.takes().get(i).getCount()));
        }
    }

    /** Without the research nothing starts; the wrong item, and one with something extra on it, stay out of the boxes. */
    @GameTest(template = "test_empty")
    public static void theMakePageRefusesWhatItShould(GameTestHelper helper) {
        var bench = bench(helper);
        var player = novice(helper);
        var menu = open(bench, player);
        Item kit = PartSlot.CHASSIS.item(2);
        choose(helper, menu, player, kit);
        var boxes = bench.make().boxes();
        ItemStack first = recipe(helper, kit).takes().getFirst();
        ItemStack named = first.copyWithCount(1);
        named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Mine"));
        helper.assertTrue(boxes.insertItem(0, named, false).getCount() == 1 && boxes.insertItem(0, new ItemStack(Items.DIRT), false).getCount() == 1
                && boxes.insertItem(7, first.copy(), false).getCount() == first.getCount(), "Something wrong went into a box");
        fill(boxes, recipe(helper, kit));
        helper.assertFalse(menu.clickMenuButton(player, BasicAssemblerMenu.MAKE), "It started without the research");
        WrightsGameTestsParts.finish(helper, player, com.wrights.research.Research.partNode(PartSlot.CHASSIS, 2));
        helper.assertTrue(menu.clickMenuButton(player, BasicAssemblerMenu.MAKE) && menu.clickMenuButton(player, BasicAssemblerMenu.STOP), "It did not start with the research");
        boxes.extractItem(0, 64, false);
        helper.assertFalse(menu.clickMenuButton(player, BasicAssemblerMenu.MAKE), "It started without an ingredient");
        helper.assertFalse(menu.clickMenuButton(player, BasicAssemblerMenu.choose(menu.recipes().size())), "It chose a recipe that is not there");
        helper.assertTrue(menu.recipes().stream().allMatch(each -> each.maker() == AssemblerRecipe.Maker.BASIC), "It offers what only the Advanced Assembler makes");
        helper.succeed();
    }

    /** An Advanced Assembler that was saved with 18 places for materials keeps what was in them, and gets the new ones. */
    @GameTest(template = "test_empty")
    public static void anOldAssemblerKeepsItsMaterials(GameTestHelper helper) {
        var level = helper.getLevel();
        helper.setBlock(AT, ModBlocks.ADVANCED_ASSEMBLER.get());
        AdvancedAssemblerBlockEntity assembler = WrightsGameTestsHelp.blockEntity(helper, AT);
        assembler.supplies().setStackInSlot(17, new ItemStack(Items.DIAMOND, 7));
        var tag = assembler.saveWithoutMetadata(level.registryAccess());
        Nbt.getCompound(tag, "Supplies").putInt("Size", 18);
        assembler.supplies().setStackInSlot(17, ItemStack.EMPTY);
        Levels.load(assembler, tag, level.registryAccess());
        helper.assertTrue(assembler.supplies().getSlots() == AdvancedAssemblerBlockEntity.SUPPLIES, "It still has " + assembler.supplies().getSlots());
        for (int i = 0; i < 25; i++) {
            AdvancedAssemblerBlockEntity.serverTick(level, assembler.getBlockPos(), assembler.getBlockState(), assembler);
        }
        helper.assertTrue(AdvancedAssemblerBlockEntity.count(assembler.supplies(), Items.DIAMOND) == 7, "The diamonds are gone");
        var materials = AssemblerRecipe.materials(level);
        helper.assertTrue(materials.size() > 18 && materials.size() <= AdvancedAssemblerBlockEntity.SUPPLIES && assembler.supplies().used() == materials.size(), "Materials: " + materials.size());
        for (Item each : materials) {
            helper.assertTrue(net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(assembler.pipes(null), new ItemStack(each), false).isEmpty(), "No place for " + each);
        }
        helper.succeed();
    }
}
