package com.wrights.job;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.CrystalGrowth;
import com.wrights.block.ModBlocks;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.item.ModItems;
import com.wrights.menu.ResearchLabMenu;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

/** The Resonance Crystal that grows in a Research Lab. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsCrystal {
    private static final BlockPos AT = new BlockPos(1, 1, 1);

    private WrightsGameTestsCrystal() {
    }

    private static ServerPlayer player(GameTestHelper helper, ResearchNode... done) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Grower"));
        for (ResearchNode node : done) {
            ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), node);
        }
        return player;
    }

    private static ResearchLabBlockEntity lab(GameTestHelper helper, ServerPlayer owner, Block block) {
        helper.setBlock(AT, Blocks.AIR);
        helper.setBlock(AT, block);
        ResearchLabBlockEntity lab = helper.getBlockEntity(AT);
        if (owner != null) {
            lab.assignOwner(owner.getUUID(), "Grower");
        }
        return lab;
    }

    /** A lab whose owner may make crystals. */
    private static ResearchLabBlockEntity lab(GameTestHelper helper) {
        return lab(helper, player(helper, ResearchNode.CORE_TEMPEST), ModBlocks.RESEARCH_LAB.get());
    }

    private static void fill(ResearchLabBlockEntity lab, int crystals) {
        for (int slot = 0; slot < CrystalGrowth.RESULT; slot++) {
            var part = CrystalGrowth.INGREDIENTS.get(slot);
            lab.crystal().items().setStackInSlot(slot, new ItemStack(part.item().get(), part.count() * crystals));
        }
    }

    private static void work(ResearchLabBlockEntity lab, int ticks) {
        for (int i = 0; i < ticks; i++) {
            ResearchLabBlockEntity.serverTick(lab.getLevel(), lab.getBlockPos(), lab.getBlockState(), lab);
        }
    }

    private static int total() {
        return WrightsConfig.crystalGrowTicks();
    }

    private static String slots(ResearchLabBlockEntity lab) {
        var text = new StringBuilder();
        for (int slot = 0; slot < CrystalGrowth.SLOTS; slot++) {
            text.append(slot == 0 ? "" : " ").append(lab.crystal().items().getStackInSlot(slot).getCount());
        }
        return text.toString();
    }

    private static void holds(GameTestHelper helper, ResearchLabBlockEntity lab, String expected, String when) {
        helper.assertTrue(slots(lab).equals(expected), when + ": expected " + expected + ", got " + slots(lab));
    }

    private static int progress(ResearchLabBlockEntity lab) {
        return lab.crystal().data().get(CrystalGrowth.DATA_PROGRESS);
    }

    private static void state(GameTestHelper helper, ResearchLabBlockEntity lab, CrystalGrowth.State expected) {
        helper.assertTrue(lab.crystal().state() == expected, "Expected " + expected + ", got " + lab.crystal().state());
    }

    /** The lab as another block entity that got what this one saves or sends. */
    private static ResearchLabBlockEntity reloaded(ResearchLabBlockEntity lab) {
        var registries = lab.getLevel().registryAccess();
        var copy = new ResearchLabBlockEntity(lab.getBlockPos(), lab.getBlockState());
        copy.setLevel(lab.getLevel());
        copy.loadWithComponents(lab.saveWithoutMetadata(registries), registries);
        return copy;
    }

    private static CrystalGrowth client(ResearchLabBlockEntity lab) {
        var registries = lab.getLevel().registryAccess();
        var copy = new ResearchLabBlockEntity(lab.getBlockPos(), lab.getBlockState());
        copy.handleUpdateTag(lab.getUpdateTag(registries), registries);
        return copy.crystal();
    }

    private static ItemStack samples(int age, int count) {
        return new ItemStack(ModItems.sample(age), count);
    }

    // ------------------------------------------------------------------ growing

    @GameTest(template = "test_empty")
    public static void aCrystalTakesFiveMinutesAndItsIngredients(GameTestHelper helper) {
        helper.assertTrue(total() == 6000, "It takes " + total() + " ticks");
        var lab = lab(helper);
        fill(lab, 1);
        lab.crystal().items().insertItem(0, new ItemStack(Items.AMETHYST_SHARD, 3), false);
        work(lab, total() - 1);
        holds(helper, lab, "7 1 2 0", "One tick before the end");
        state(helper, lab, CrystalGrowth.State.GROWING);
        work(lab, 1);
        holds(helper, lab, "3 0 0 1", "At the end");
        helper.assertTrue(lab.crystal().items().getStackInSlot(CrystalGrowth.RESULT).is(ModItems.RESONANCE_CRYSTAL.get()), "It is no crystal");
        state(helper, lab, CrystalGrowth.State.MISSING);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theNextCrystalStartsByItself(GameTestHelper helper) {
        var lab = lab(helper);
        fill(lab, 2);
        work(lab, total() * 2 - 1);
        holds(helper, lab, "4 1 2 1", "During the second");
        work(lab, 1);
        holds(helper, lab, "0 0 0 2", "After two");
        work(lab, total());
        holds(helper, lab, "0 0 0 2", "With nothing left");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void takingAnIngredientOutStartsOverAndUsesNothing(GameTestHelper helper) {
        for (int slot = 0; slot < CrystalGrowth.RESULT; slot++) {
            var lab = lab(helper);
            fill(lab, 1);
            work(lab, total() / 2);
            helper.assertTrue(progress(lab) == 500, "Half way it is at " + progress(lab));
            // Out and in again between two ticks counts too.
            var taken = lab.crystal().items().extractItem(slot, 1, false);
            helper.assertTrue(progress(lab) == 0, "Slot " + slot + " did not start it over");
            lab.crystal().items().insertItem(slot, taken, false);
            holds(helper, lab, "4 1 2 0", "Nothing may be lost");
            work(lab, total() - 1);
            holds(helper, lab, "4 1 2 0", "It went on from the middle");
            work(lab, 1);
            holds(helper, lab, "0 0 0 1", "After a full time");
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void takingOutMoreThanIsNeededDoesNotDisturbIt(GameTestHelper helper) {
        var lab = lab(helper);
        fill(lab, 2);
        work(lab, total() / 2);
        lab.crystal().items().extractItem(0, 4, false);
        helper.assertTrue(progress(lab) == 500, "It started over with enough left");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aFullOutputSlotPausesIt(GameTestHelper helper) {
        var lab = lab(helper);
        fill(lab, 1);
        work(lab, total() / 2);
        lab.crystal().items().setStackInSlot(CrystalGrowth.RESULT, new ItemStack(ModItems.RESONANCE_CRYSTAL.get(), 64));
        state(helper, lab, CrystalGrowth.State.FULL);
        work(lab, total());
        holds(helper, lab, "4 1 2 64", "While it is full");
        helper.assertTrue(progress(lab) == 500, "A pause lost progress");
        lab.crystal().items().extractItem(CrystalGrowth.RESULT, 1, false);
        work(lab, total() - total() / 2);
        holds(helper, lab, "0 0 0 64", "After one was taken out");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void onlyWhoMayMakeCrystalsGrowsThem(GameTestHelper helper) {
        for (ResearchNode node : ResearchNode.values()) {
            var lab = lab(helper, player(helper, node), ModBlocks.RESEARCH_LAB.get());
            fill(lab, 1);
            work(lab, 40);
            boolean may = node == ResearchNode.CORE_TEMPEST || node == ResearchNode.CORE_APEX
                    // Made with a crystal too, and its project needs no core project.
                    || node == ResearchNode.ADVANCED_ASSEMBLER;
            helper.assertTrue(progress(lab) > 0 == may, "With only " + node + " it is at " + progress(lab));
            state(helper, lab, may ? CrystalGrowth.State.GROWING : CrystalGrowth.State.LOCKED);
        }
        var nobody = lab(helper, player(helper), ModBlocks.RESEARCH_LAB.get());
        fill(nobody, 1);
        WrightsConfig.RESEARCH.set(false);
        try {
            work(nobody, total());
        } finally {
            WrightsConfig.RESEARCH.set(true);
        }
        holds(helper, nobody, "0 0 0 1", "With research off");
        // As with research, a lab that nobody owns does nothing until someone opens it.
        var unowned = lab(helper, null, ModBlocks.RESEARCH_LAB.get());
        fill(unowned, 1);
        work(unowned, total());
        holds(helper, unowned, "4 1 2 0", "With no owner");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void researchAndACrystalGoOnSideBySide(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.CORE_TEMPEST);
        var lab = lab(helper, owner, ModBlocks.RESEARCH_LAB.get());
        fill(lab, 1);
        lab.samples().insertItem(0, samples(1, 64), false);
        lab.pick(ResearchNode.MINING);
        int sample = WrightsConfig.researchSampleTicks();
        work(lab, sample);
        helper.assertTrue(lab.samples().getStackInSlot(0).getCount() == 63, "The research did not use one sample in its time");
        helper.assertTrue(progress(lab) == sample * 1000 / total(), "The crystal is at " + progress(lab));
        work(lab, total() - sample);
        holds(helper, lab, "0 0 0 1", "Beside research");
        helper.assertTrue(ResearchLedger.get(helper.getLevel().getServer()).has(owner.getUUID(), ResearchNode.MINING), "The research did not finish");
        helper.succeed();
    }

    // ------------------------------------------------------------------ breaking, saving, sending

    @GameTest(template = "test_empty")
    public static void aBrokenLabDropsEverythingOnce(GameTestHelper helper) {
        var lab = lab(helper);
        fill(lab, 3);
        lab.samples().insertItem(0, samples(2, 5), false);
        work(lab, total() + total() / 2);
        helper.destroyBlock(AT);
        var box = new AABB(helper.absolutePos(AT)).inflate(2.0);
        Object[][] expected = {{Items.AMETHYST_SHARD, 8}, {Items.DIAMOND, 2}, {ModItems.SWARM_THREAD.get(), 4},
                {ModItems.RESONANCE_CRYSTAL.get(), 1}, {ModItems.sample(2), 5}};
        for (Object[] each : expected) {
            int found = helper.getLevel().getEntitiesOfClass(ItemEntity.class, box, item -> item.getItem().is((Item) each[0])).stream()
                    .mapToInt(item -> item.getItem().getCount()).sum();
            helper.assertTrue(found == (int) each[1], "Dropped " + found + " " + each[0] + " and not " + each[1]);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aGrowingCrystalIsSaved(GameTestHelper helper) {
        var lab = lab(helper);
        fill(lab, 2);
        work(lab, total() + total() / 2);
        lab.samples().insertItem(0, samples(3, 7), false);
        lab.pick(ResearchNode.MINING);
        lab.toggleQueue(ResearchNode.MODULES);
        var back = reloaded(lab);
        holds(helper, back, "4 1 2 1", "After loading");
        helper.assertTrue(progress(back) == 500, "Loaded at " + progress(back));
        helper.assertTrue(back.samples().getStackInSlot(0).getCount() == 7 && back.target() == ResearchNode.MINING
                && back.queue().equals(lab.queue()), "The research was not saved with it");
        work(back, total() - total() / 2);
        holds(helper, back, "0 0 0 2", "Grown on after loading");
        helper.succeed();
    }

    /** The queue has no limit, and a long one and a crystal come back together. */
    @GameTest(template = "test_empty")
    public static void aCrystalAndALongQueueAreSavedTogether(GameTestHelper helper) {
        var lab = lab(helper);
        ResearchLedger.get(lab.getLevel().getServer()).setAge(lab.owner(), 5);
        fill(lab, 2);
        work(lab, total() / 2);
        lab.pick(ResearchNode.MINING);
        for (int pass = 0; pass < 5; pass++) {
            for (var node : ResearchNode.values()) {
                if (!lab.queue().contains(node)) {
                    lab.toggleQueue(node);
                }
            }
        }
        helper.assertTrue(lab.queue().size() > 10, "Only " + lab.queue().size() + " in the queue");
        var back = reloaded(lab);
        helper.assertTrue(back.queue().equals(lab.queue()) && back.target() == ResearchNode.MINING, "The queue came back as " + back.queue());
        holds(helper, back, slots(lab), "After loading");
        helper.assertTrue(progress(back) == progress(lab) && progress(back) > 0, "The crystal came back at " + progress(back));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aLabFromBeforeCrystalsLoads(GameTestHelper helper) {
        var lab = lab(helper);
        lab.samples().insertItem(0, samples(3, 7), false);
        lab.pick(ResearchNode.MINING);
        lab.toggleQueue(ResearchNode.MODULES);
        var registries = helper.getLevel().registryAccess();
        var old = lab.saveWithoutMetadata(registries);
        helper.assertTrue(old.contains("Crystal"), "Nothing is saved for the crystal");
        old.remove("Crystal");
        var back = new ResearchLabBlockEntity(lab.getBlockPos(), lab.getBlockState());
        back.setLevel(helper.getLevel());
        back.loadWithComponents(old, registries);
        helper.assertTrue(back.samples().getStackInSlot(0).getCount() == 7 && back.target() == ResearchNode.MINING
                && back.queue().equals(lab.queue()) && lab.owner().equals(back.owner()), "The old lab lost something");
        holds(helper, back, "0 0 0 0", "An old lab");
        fill(back, 1);
        work(back, total());
        holds(helper, back, "0 0 0 1", "Grown in an old lab");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void clientsAreToldOnlyWhenSomethingChanges(GameTestHelper helper) {
        var lab = lab(helper);
        work(lab, 1);
        helper.assertTrue(!lab.crystal().tick(), "An empty lab keeps sending");
        helper.assertTrue(client(lab).shownSize(0) == 0.0F, "An empty lab shows a crystal");
        fill(lab, 2);
        helper.assertTrue(lab.crystal().tick(), "The start was not sent");
        for (int i = 2; i < total(); i++) {
            helper.assertTrue(!lab.crystal().tick(), "Sent again at tick " + i);
        }
        var almost = client(lab).shown();
        helper.assertTrue(almost.growing() && !almost.finished() && almost.grown() == total() - 1 && almost.total() == total(), "Told " + almost);
        helper.assertTrue(lab.crystal().tick(), "A finished crystal was not sent");
        helper.assertTrue(client(lab).shown().finished() && client(lab).shownSize(0) == 1.0F, "A finished crystal is not shown");
        work(lab, total() / 2);
        helper.assertTrue(!lab.crystal().tick(), "Sent during the second");
        lab.crystal().items().extractItem(CrystalGrowth.RESULT, 1, false);
        helper.assertTrue(lab.crystal().tick(), "Taking it out was not sent");
        float half = client(lab).shownSize(0);
        helper.assertTrue(half > 0.6F && half < 0.65F, "Half way it shows " + half);
        lab.crystal().items().extractItem(1, 1, false);
        helper.assertTrue(lab.crystal().tick() && client(lab).shownSize(0) == 0.0F, "An interrupted crystal is still shown");
        helper.succeed();
    }

    // ------------------------------------------------------------------ hoppers and pipes

    private static IItemHandler pipe(GameTestHelper helper, Direction side) {
        return helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(AT), side);
    }

    @GameTest(template = "test_empty")
    public static void pipesReachTheRightSlotsFromEverySide(GameTestHelper helper) {
        for (Direction side : Direction.values()) {
            var lab = lab(helper);
            var pipe = pipe(helper, side);
            for (ItemStack stack : new ItemStack[] {new ItemStack(ModItems.SWARM_THREAD.get(), 2), new ItemStack(Items.DIAMOND),
                    new ItemStack(Items.AMETHYST_SHARD, 4), samples(4, 3)}) {
                helper.assertTrue(ItemHandlerHelper.insertItem(pipe, stack, false).isEmpty(), side + " refused " + stack);
            }
            for (Item other : new Item[] {ModItems.RESONANCE_CRYSTAL.get(), Items.COBBLESTONE}) {
                helper.assertTrue(ItemHandlerHelper.insertItem(pipe, new ItemStack(other), false).getCount() == 1, side + " took " + other);
            }
            holds(helper, lab, "4 1 2 0", "Filled from " + side);
            helper.assertTrue(lab.samples().getStackInSlot(0).getCount() == 3, "The samples went elsewhere");
            lab.crystal().items().setStackInSlot(CrystalGrowth.RESULT, new ItemStack(ModItems.RESONANCE_CRYSTAL.get(), 2));
            int out = 0;
            for (int slot = 0; slot < pipe.getSlots(); slot++) {
                ItemStack taken = pipe.extractItem(slot, 64, false);
                helper.assertTrue(taken.isEmpty() || taken.is(ModItems.RESONANCE_CRYSTAL.get()), side + " gave " + taken);
                out += taken.getCount();
            }
            helper.assertTrue(out == 2, side + " gave " + out + " crystals");
            holds(helper, lab, "4 1 2 0", "Emptied from " + side);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void hoppersFillAndEmptyTheLab(GameTestHelper helper) {
        BlockPos middle = AT.above();
        helper.setBlock(AT, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        helper.setBlock(middle, ModBlocks.RESEARCH_LAB.get());
        ResearchLabBlockEntity lab = helper.getBlockEntity(middle);
        lab.assignOwner(player(helper, ResearchNode.CORE_TEMPEST).getUUID(), "Grower");
        lab.crystal().items().setStackInSlot(CrystalGrowth.RESULT, new ItemStack(ModItems.RESONANCE_CRYSTAL.get()));
        helper.setBlock(middle.above(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        HopperBlockEntity top = helper.getBlockEntity(middle.above());
        top.setItem(0, samples(1, 1));
        top.setItem(1, new ItemStack(ModItems.SWARM_THREAD.get(), 2));
        top.setItem(2, new ItemStack(Items.DIAMOND));
        top.setItem(3, new ItemStack(Items.AMETHYST_SHARD, 4));
        HopperBlockEntity under = helper.getBlockEntity(AT);
        helper.succeedWhen(() -> {
            holds(helper, lab, "4 1 2 0", "Filled by a hopper");
            helper.assertTrue(lab.samples().getStackInSlot(0).getCount() == 1, "The sample did not arrive, or was taken out");
            helper.assertTrue(under.getItem(0).is(ModItems.RESONANCE_CRYSTAL.get()) && under.getItem(1).isEmpty(), "The hopper under it has " + under.getItem(0));
        });
    }

    // ------------------------------------------------------------------ the menu, and the basic lab

    @GameTest(template = "test_empty")
    public static void shiftClickPutsThingsWhereTheyBelong(GameTestHelper helper) {
        var player = player(helper, ResearchNode.CORE_TEMPEST);
        var lab = lab(helper, player, ModBlocks.RESEARCH_LAB.get());
        player.getInventory().clearContent();
        player.getInventory().setItem(9, new ItemStack(Items.AMETHYST_SHARD, 10));
        player.getInventory().setItem(10, new ItemStack(Items.DIAMOND, 2));
        player.getInventory().setItem(0, new ItemStack(ModItems.SWARM_THREAD.get(), 5));
        player.getInventory().setItem(1, samples(1, 6));
        player.getInventory().setItem(11, new ItemStack(Items.COBBLESTONE, 7));
        var menu = new ResearchLabMenu(1, player.getInventory(), lab);
        for (int slot = ResearchLabMenu.PLAYER_INV_START; slot < ResearchLabMenu.HOTBAR_END; slot++) {
            if (!menu.getSlot(slot).getItem().is(Items.COBBLESTONE)) {
                menu.quickMoveStack(player, slot);
            }
        }
        holds(helper, lab, "10 2 5 0", "After Shift-click in");
        helper.assertTrue(lab.samples().getStackInSlot(0).getCount() == 6, "The samples went elsewhere");
        helper.assertTrue(!menu.crystalSlot(CrystalGrowth.RESULT).mayPlace(new ItemStack(ModItems.RESONANCE_CRYSTAL.get())), "The output slot takes a crystal");
        helper.assertTrue(!menu.crystalSlot(0).mayPlace(new ItemStack(Items.DIAMOND)), "The shard slot takes a diamond");
        lab.crystal().items().setStackInSlot(CrystalGrowth.RESULT, new ItemStack(ModItems.RESONANCE_CRYSTAL.get(), 3));
        for (int slot = 0; slot < CrystalGrowth.SLOTS; slot++) {
            menu.quickMoveStack(player, menu.crystalSlot(slot).index);
        }
        holds(helper, lab, "0 0 0 0", "After Shift-click out");
        helper.assertTrue(player.getInventory().countItem(Items.AMETHYST_SHARD) == 10 && player.getInventory().countItem(Items.DIAMOND) == 2
                && player.getInventory().countItem(ModItems.SWARM_THREAD.get()) == 5
                && player.getInventory().countItem(ModItems.RESONANCE_CRYSTAL.get()) == 3, "Something was lost on the way out");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aBasicLabHasNothingToDoWithCrystals(GameTestHelper helper) {
        var player = player(helper, ResearchNode.CORE_TEMPEST);
        var lab = lab(helper, player, ModBlocks.BASIC_RESEARCH_LAB.get());
        helper.assertTrue(lab.crystal() == null, "A basic lab grows crystals");
        var menu = new ResearchLabMenu(1, player.getInventory(), lab);
        helper.assertTrue(!menu.growsCrystals() && menu.slots.size() == ResearchLabMenu.HOTBAR_END, "A basic lab has " + menu.slots.size() + " slots");
        for (Direction side : Direction.values()) {
            var pipe = pipe(helper, side);
            helper.assertTrue(pipe.getSlots() == 1, "Pipes see " + pipe.getSlots() + " slots");
            for (var part : CrystalGrowth.INGREDIENTS) {
                helper.assertTrue(pipe.insertItem(0, new ItemStack(part.item().get()), true).getCount() == 1, "A basic lab took an ingredient");
            }
        }
        player.getInventory().clearContent();
        player.getInventory().setItem(9, new ItemStack(Items.DIAMOND, 2));
        menu.quickMoveStack(player, ResearchLabMenu.PLAYER_INV_START);
        helper.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 2, "Shift-click lost a diamond");
        var registries = helper.getLevel().registryAccess();
        helper.assertTrue(!lab.saveWithoutMetadata(registries).contains("Crystal") && !lab.getUpdateTag(registries).contains("Crystal"), "A basic lab saves a crystal");
        // Samples go in and out of it as before.
        helper.assertTrue(pipe(helper, Direction.UP).insertItem(0, samples(1, 2), false).isEmpty()
                && pipe(helper, Direction.DOWN).extractItem(0, 1, false).getCount() == 1, "Samples no longer go through a basic lab");
        helper.succeed();
    }
}
