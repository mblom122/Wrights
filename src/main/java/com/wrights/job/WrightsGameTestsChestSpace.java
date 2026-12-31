package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.RoleChestBlockEntity;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestSort;
import com.wrights.logistics.ChestSorter;
import com.wrights.logistics.ChestSpace;
import com.wrights.logistics.ItemAccess;
import com.wrights.logistics.StorageIndex;
import com.wrights.logistics.StorageLedger;
import com.wrights.menu.RoleChestMenu;
import com.wrights.platform.Levels;
import com.wrights.platform.Stacks;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

/**
 * The mod's own chests have six rows, and research opens them. A locked row takes nothing in, from anyone, and gives
 * up what lies in it. Every test that moves items counts each kind exactly, before and after.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsChestSpace {
    private static final BlockPos AT = new BlockPos(1, 1, 1);

    private WrightsGameTestsChestSpace() {
    }

    /** A player with the research for the chests and this many of the Chest Space projects. */
    private static ServerPlayer player(GameTestHelper helper, String name, int level) {
        var player = WrightsGameTestsStorage.player(helper, name);
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        for (int i = 1; i <= level; i++) {
            ledger.finish(player.getUUID(), ChestSpace.node(i));
        }
        return player;
    }

    /** Places one of the chests as a player does: the block, then the call a placed block gets. */
    private static RoleChestBlockEntity place(GameTestHelper helper, ServerPlayer placer, BlockPos relative, ChestRole role) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(relative);
        var block = ModBlocks.roleChest(role).get();
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        block.setPlacedBy(level, pos, level.getBlockState(pos), placer, new ItemStack(block));
        return (RoleChestBlockEntity) level.getBlockEntity(pos);
    }

    private static Map<String, Integer> counts(List<ItemStack> stacks) {
        Map<String, Integer> counts = new TreeMap<>();
        for (ItemStack stack : stacks) {
            if (!stack.isEmpty()) {
                counts.merge(stack.getItem() + " " + stack.getComponentsPatch(), stack.getCount(), Integer::sum);
            }
        }
        return counts;
    }

    private static List<ItemStack> held(Container container) {
        List<ItemStack> stacks = new ArrayList<>();
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            stacks.add(container.getItem(slot).copy());
        }
        return stacks;
    }

    private static int count(Container container, int from, int to) {
        int count = 0;
        for (int slot = from; slot < to; slot++) {
            count += container.getItem(slot).getCount();
        }
        return count;
    }

    private static void tidy(GameTestHelper helper) {
        StorageLedger ledger = StorageLedger.get(helper.getLevel().getServer());
        var bounds = helper.getBounds();
        for (var tag : List.copyOf(ledger.all())) {
            if (bounds.contains(tag.pos().pos().getCenter())) {
                ledger.remove(tag.pos());
            }
        }
    }

    // ------------------------------------------------------------------ how many slots are open

    @GameTest(template = "test_empty")
    public static void eachChestSpaceProjectOpensOneRowMoreInEveryKindOfChest(GameTestHelper helper) {
        var level = helper.getLevel();
        for (int have = 0; have <= ChestSpace.LEVELS; have++) {
            var owner = player(helper, "Owner" + have, have);
            int open = 27 + 9 * have;
            for (ChestRole role : ChestRole.CHESTS) {
                var chest = place(helper, owner, AT, role);
                String what = "A " + role + " chest at level " + have;
                helper.assertTrue(chest.inside().getContainerSize() == 54, what + " has " + chest.inside().getContainerSize() + " slots");
                helper.assertTrue(chest.open() == open, what + " has " + chest.open() + " open slots");
                IItemHandler pipes = level.getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(AT), null);
                ItemAccess access = ItemAccess.at(level, helper.absolutePos(AT));
                helper.assertTrue(pipes != null && pipes.getSlots() == 54 && access != null && access.slots() == 54, what + " is not seen with its 54 slots");
                for (int slot = 0; slot < 54; slot++) {
                    boolean should = slot < open;
                    ItemStack stone = new ItemStack(Items.STONE, 64);
                    helper.assertTrue(chest.inside().canPlaceItem(slot, stone) == should, what + ": slot " + slot + " as a container");
                    helper.assertTrue(pipes.isItemValid(slot, stone) == should && (should ? pipes.getSlotLimit(slot) >= 64 : pipes.getSlotLimit(slot) == 0), what + ": slot " + slot + " for pipes");
                    helper.assertTrue(pipes.insertItem(slot, stone, true).getCount() == (should ? 0 : 64), what + ": slot " + slot + " would take from a pipe");
                    helper.assertTrue(access.open(slot) == should && access.accepts(slot, stone) == should, what + ": slot " + slot + " for wrights");
                }
                // Everything a pipe can push in: the open slots full, and not one item more.
                ItemStack rest = ItemStack.EMPTY;
                for (int stack = 0; stack < 54; stack++) {
                    ItemStack left = ItemHandlerHelper.insertItemStacked(pipes, new ItemStack(Items.STONE, 64), false);
                    rest = left.isEmpty() ? rest : left.copyWithCount(rest.getCount() + left.getCount());
                }
                helper.assertTrue(count(chest.inside(), 0, 54) == open * 64 && rest.getCount() == (54 - open) * 64 && count(chest.inside(), open, 54) == 0,
                        what + " took " + count(chest.inside(), 0, 54) + " of 3456 stone and gave back " + rest.getCount());
                helper.assertTrue(!access.hasEmptySlot() && access.insert(new ItemStack(Items.DIRT, 5)).getCount() == 5, what + " says it has room when its open rows are full");
                chest.inside().clearContent();
                level.setBlockAndUpdate(helper.absolutePos(AT), Blocks.AIR.defaultBlockState());
            }
        }
        tidy(helper);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void allRowsAreOpenWithoutResearchInCreativeModeAndWithACreativeController(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var owner = player(helper, "Owner", 0);
        helper.assertTrue(RoleChestBlockEntity.level(server, owner.getUUID(), owner) == 0, "A player with no Chest Space has a level");
        helper.assertTrue(RoleChestBlockEntity.level(server, owner.getUUID(), null) == 0 && RoleChestBlockEntity.level(server, null, null) == 0, "Nobody has a level");
        owner.getInventory().add(new ItemStack(com.wrights.item.ModItems.CREATIVE_CONTROLLER.get()));
        helper.assertTrue(RoleChestBlockEntity.level(server, owner.getUUID(), owner) == 3, "A Creative Controller does not open all rows");
        helper.assertTrue(RoleChestBlockEntity.level(server, owner.getUUID(), null) == 0, "A Creative Controller counts while its owner is away");
        owner.getInventory().clearContent();
        owner.setGameMode(GameType.CREATIVE);
        helper.assertTrue(RoleChestBlockEntity.level(server, owner.getUUID(), owner) == 3, "Creative mode does not open all rows");
        owner.setGameMode(GameType.SURVIVAL);
        helper.assertTrue(RoleChestBlockEntity.level(server, owner.getUUID(), owner) == 0, "Back in survival the rows stayed open");
        boolean research = WrightsConfig.RESEARCH.get();
        WrightsConfig.RESEARCH.set(false);
        try {
            helper.assertTrue(RoleChestBlockEntity.level(server, owner.getUUID(), owner) == 3 && RoleChestBlockEntity.level(server, null, null) == 3,
                    "With research switched off not all rows are open");
            var chest = place(helper, owner, AT, ChestRole.STORAGE);
            helper.assertTrue(chest.open() == 54 && chest.inside().canPlaceItem(53, new ItemStack(Items.STONE)), "With research switched off the chest has " + chest.open() + " open slots");
        } finally {
            WrightsConfig.RESEARCH.set(research);
        }
        tidy(helper);
        helper.succeed();
    }

    /** The owner of the tag decides, and for a chest with no tag whoever placed it. */
    @GameTest(template = "test_empty")
    public static void theRowsFollowTheOwnerOfTheChestAndSurviveSaving(GameTestHelper helper) {
        var level = helper.getLevel();
        var ledger = ResearchLedger.get(level.getServer());
        var owner = player(helper, "Owner", 2);
        var chest = place(helper, owner, AT, ChestRole.STORAGE);
        helper.assertTrue(owner.getUUID().equals(chest.owner()) && chest.open() == 45, "The owner's chest has " + chest.open() + " open slots");
        // Saved and loaded: the one who placed it is still known when the tag is gone.
        CompoundTag saved = chest.saveWithoutMetadata(level.registryAccess());
        StorageLedger.get(level.getServer()).remove(GlobalPos.of(level.dimension(), helper.absolutePos(AT)));
        level.setBlockAndUpdate(helper.absolutePos(AT.east()), ModBlocks.roleChest(ChestRole.STORAGE).get().defaultBlockState());
        var copy = (RoleChestBlockEntity) level.getBlockEntity(helper.absolutePos(AT.east()));
        helper.assertTrue(copy.owner() == null && copy.open() == 27, "A chest nobody placed has " + copy.open() + " open slots");
        Levels.load(copy, saved, level.registryAccess());
        helper.assertTrue(owner.getUUID().equals(copy.owner()) && copy.open() == 45, "A loaded chest with no tag has " + copy.open() + " open slots");
        // A player who cannot tag chests yet still gets the rows they have researched.
        var early = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Early"));
        ledger.finish(early.getUUID(), ResearchNode.CHEST_SPACE_1);
        var untagged = place(helper, early, AT.south(), ChestRole.DUMP);
        helper.assertTrue(StorageLedger.get(level.getServer()).tag(GlobalPos.of(level.dimension(), helper.absolutePos(AT.south()))) == null, "The chest was tagged without the research");
        helper.assertTrue(untagged.open() == 36, "An untagged chest of a player with Chest Space I has " + untagged.open() + " open slots");
        tidy(helper);
        helper.succeed();
    }

    // ------------------------------------------------------------------ old chests and locked rows

    /** A chest from before, with 27 slots, loads slot for slot. Items in a row that is locked stay and can be taken, and nothing goes in. */
    @GameTest(template = "test_empty")
    public static void oldChestsLoadAsTheyWereAndLockedRowsGiveUpTheirItemsButTakeNone(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Owner", 0);
        var chest = place(helper, owner, AT, ChestRole.STORAGE);
        CompoundTag old = new CompoundTag();
        ListTag items = new ListTag();
        for (int slot = 0; slot < 27; slot++) {
            CompoundTag line = new CompoundTag();
            line.putByte("Slot", (byte) slot);
            items.add(Stacks.save(new ItemStack(slot % 2 == 0 ? Items.COBBLESTONE : Items.DIRT, slot + 1), level.registryAccess(), line));
        }
        old.put("Items", items);
        Levels.load(chest, old, level.registryAccess());
        for (int slot = 0; slot < 54; slot++) {
            ItemStack stack = chest.inside().getItem(slot);
            helper.assertTrue(slot < 27 ? stack.getCount() == slot + 1 && stack.is(slot % 2 == 0 ? Items.COBBLESTONE : Items.DIRT) : stack.isEmpty(), "Slot " + slot + " holds " + stack);
        }
        // A world where the owner had more rows, and has them no longer: the items are still there.
        chest.inside().setItem(30, new ItemStack(Items.DIAMOND, 40));
        chest.inside().setItem(44, new ItemStack(Items.ENDER_PEARL, 16));
        chest.inside().setItem(53, new ItemStack(Items.GOLD_INGOT, 64));
        var before = counts(held(chest.inside()));
        var again = (RoleChestBlockEntity) level.getBlockEntity(helper.absolutePos(AT));
        Levels.load(again, chest.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        helper.assertTrue(before.equals(counts(held(again.inside()))) && again.inside().getItem(53).getCount() == 64 && again.open() == 27, "Saving and loading changed the chest: " + counts(held(again.inside())));
        IItemHandler pipes = level.getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(AT), null);
        ItemAccess access = ItemAccess.at(level, helper.absolutePos(AT));
        // Nothing goes in, not even more of what lies there.
        helper.assertTrue(pipes.insertItem(30, new ItemStack(Items.DIAMOND, 5), false).getCount() == 5 && !chest.inside().canPlaceItem(30, new ItemStack(Items.DIAMOND)), "A locked slot took diamonds");
        helper.assertTrue(access.count(Items.DIAMOND) == 40 && access.count(Items.GOLD_INGOT) == 64, "Wrights do not see what lies in the locked rows");
        // The index counts the items, and no room in the locked rows.
        var tag = StorageLedger.get(level.getServer()).tag(GlobalPos.of(level.dimension(), helper.absolutePos(AT)));
        helper.assertTrue(tag != null, "The chest has no tag");
        StorageIndex.look(level.getServer(), StorageLedger.get(level.getServer()), tag.pos());
        var seen = StorageIndex.of(tag.pos());
        helper.assertTrue(seen.count(Items.DIAMOND) == 40 && seen.emptySlots() == 0 && seen.slots() == 30, "The index sees " + seen.count(Items.DIAMOND) + " diamonds, "
                + seen.emptySlots() + " empty slots of " + seen.slots());
        // A pipe takes the pearls, a wright the diamonds, and every count is as it was but for those.
        ItemStack pearls = pipes.extractItem(44, 64, false);
        ItemStack diamonds = access.extract(30, 40);
        helper.assertTrue(pearls.getCount() == 16 && pearls.is(Items.ENDER_PEARL) && diamonds.getCount() == 40 && diamonds.is(Items.DIAMOND), "Took " + pearls + " and " + diamonds);
        var after = new ArrayList<>(held(chest.inside()));
        after.add(pearls);
        after.add(diamonds);
        helper.assertTrue(before.equals(counts(after)), "Held " + before + " and now holds or gave " + counts(after));
        // A wright that takes one out and has to bring it back may lay it where it lay.
        ItemStack gold = access.extract(53, 10);
        helper.assertTrue(access.restore(53, gold).isEmpty() && chest.inside().getItem(53).getCount() == 64, "Gold did not go back into its locked slot");
        tidy(helper);
        helper.succeed();
    }

    // ------------------------------------------------------------------ the open chest

    @GameTest(template = "test_empty")
    public static void thePlayerPutsNothingIntoALockedRowAndTakesOutWhatLiesThere(GameTestHelper helper) {
        var owner = player(helper, "Owner", 1);
        var chest = place(helper, owner, AT, ChestRole.STORAGE);
        chest.inside().setItem(50, new ItemStack(Items.GOLD_INGOT, 12));
        owner.getInventory().clearContent();
        owner.getInventory().setItem(9, new ItemStack(Items.STONE, 64));
        var before = new ArrayList<>(held(chest.inside()));
        before.addAll(held(owner.getInventory()));
        RoleChestMenu menu = (RoleChestMenu) chest.createMenu(7, owner.getInventory(), owner);
        helper.assertTrue(menu != null && menu.open() == 36 && menu.slots.size() == 54 + 36 + 1, "The menu has " + (menu == null ? 0 : menu.open()) + " open slots");
        for (int slot = 0; slot < 54; slot++) {
            helper.assertTrue(menu.slots.get(slot).mayPlace(new ItemStack(Items.STONE)) == slot < 36, "Slot " + slot + " of the menu");
        }
        // A click with a stack on a locked slot leaves the stack on the cursor.
        menu.setCarried(new ItemStack(Items.DIRT, 20));
        menu.clicked(40, 0, ClickType.PICKUP, owner);
        helper.assertTrue(menu.getCarried().getCount() == 20 && chest.inside().getItem(40).isEmpty(), "A click put " + chest.inside().getItem(40) + " into a locked slot");
        // On the locked slot that holds gold it does not swap either.
        menu.clicked(50, 0, ClickType.PICKUP, owner);
        helper.assertTrue(menu.getCarried().is(Items.DIRT) && menu.getCarried().getCount() == 20 && chest.inside().getItem(50).getCount() == 12, "A click swapped with a locked slot");
        // Into an open slot it goes.
        menu.clicked(35, 0, ClickType.PICKUP, owner);
        helper.assertTrue(menu.getCarried().isEmpty() && chest.inside().getItem(35).getCount() == 20, "A click did not put the stack into the last open slot");
        // An empty hand takes the gold out of the locked slot.
        menu.clicked(50, 0, ClickType.PICKUP, owner);
        helper.assertTrue(menu.getCarried().is(Items.GOLD_INGOT) && menu.getCarried().getCount() == 12 && chest.inside().getItem(50).isEmpty(), "The gold did not come out of the locked slot");
        owner.getInventory().setItem(10, menu.getCarried());
        menu.setCarried(ItemStack.EMPTY);
        // Shift-click from the player's own slots fills open slots only.
        for (int slot = 0; slot < 35; slot++) {
            chest.inside().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        }
        before = new ArrayList<>(held(chest.inside()));
        before.addAll(held(owner.getInventory()));
        menu.quickMoveStack(owner, 54);
        helper.assertTrue(owner.getInventory().getItem(9).getCount() == 64 && count(chest.inside(), 36, 54) == 0, "A shift-click moved stone into a locked row: " + owner.getInventory().getItem(9));
        chest.inside().setItem(34, ItemStack.EMPTY);
        menu.quickMoveStack(owner, 54);
        helper.assertTrue(owner.getInventory().getItem(9).isEmpty() && chest.inside().getItem(34).getCount() == 64 && count(chest.inside(), 36, 54) == 0, "A shift-click did not fill the open slot");
        // And a shift-click on a stack in a locked row brings it out.
        chest.inside().setItem(53, new ItemStack(Items.DIAMOND, 3));
        owner.getInventory().setItem(11, new ItemStack(Items.DIAMOND, 3));
        before = new ArrayList<>(held(chest.inside()));
        before.addAll(held(owner.getInventory()));
        menu.quickMoveStack(owner, 53);
        var after = new ArrayList<>(held(chest.inside()));
        after.addAll(held(owner.getInventory()));
        helper.assertTrue(chest.inside().getItem(53).isEmpty() && owner.getInventory().countItem(Items.DIAMOND) == 6, "A shift-click did not bring the diamonds out of the locked row");
        helper.assertTrue(counts(before).equals(counts(after)), "Held " + counts(before) + " and holds " + counts(after));
        tidy(helper);
        helper.succeed();
    }

    // ------------------------------------------------------------------ comparators and sorting

    @GameTest(template = "test_empty")
    public static void aComparatorReadsTheOpenRowsOnly(GameTestHelper helper) {
        var level = helper.getLevel();
        var none = player(helper, "None", 0);
        var chest = place(helper, none, AT, ChestRole.STORAGE);
        var state = level.getBlockState(helper.absolutePos(AT));
        helper.assertTrue(state.getAnalogOutputSignal(level, helper.absolutePos(AT)) == 0, "An empty chest gives a signal");
        chest.inside().setItem(40, new ItemStack(Items.STONE, 64));
        helper.assertTrue(state.getAnalogOutputSignal(level, helper.absolutePos(AT)) == 0, "Items in a locked row give a signal");
        chest.inside().setItem(0, new ItemStack(Items.STONE, 1));
        helper.assertTrue(state.getAnalogOutputSignal(level, helper.absolutePos(AT)) == 1, "One item gives " + state.getAnalogOutputSignal(level, helper.absolutePos(AT)));
        for (int slot = 0; slot < 27; slot++) {
            chest.inside().setItem(slot, new ItemStack(Items.STONE, 64));
        }
        helper.assertTrue(state.getAnalogOutputSignal(level, helper.absolutePos(AT)) == 15, "27 full slots of 27 give " + state.getAnalogOutputSignal(level, helper.absolutePos(AT)));
        // The same 27 stacks in the chest of a player with every row: half full.
        var all = player(helper, "All", 3);
        var big = place(helper, all, AT.east(2), ChestRole.STORAGE);
        for (int slot = 0; slot < 27; slot++) {
            big.inside().setItem(slot, new ItemStack(Items.STONE, 64));
        }
        var at = helper.absolutePos(AT.east(2));
        helper.assertTrue(level.getBlockState(at).getAnalogOutputSignal(level, at) == 8, "27 full slots of 54 give " + level.getBlockState(at).getAnalogOutputSignal(level, at));
        tidy(helper);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void sortingBringsItemsOutOfLockedRowsWhenTheyFitAndElseChangesNothing(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Owner", 0);
        var chest = place(helper, owner, AT, ChestRole.STORAGE);
        chest.inside().setItem(3, new ItemStack(Items.DIRT, 40));
        chest.inside().setItem(20, new ItemStack(Items.COBBLESTONE, 64));
        chest.inside().setItem(33, new ItemStack(Items.DIRT, 40));
        chest.inside().setItem(52, new ItemStack(Items.ENDER_PEARL, 9));
        var before = counts(held(chest.inside()));
        ItemAccess access = ItemAccess.at(level, helper.absolutePos(AT));
        for (ChestSort sort : ChestSort.values()) {
            helper.assertTrue(ChestSorter.sort(level, helper.absolutePos(AT), access, sort), "The sort by " + sort + " was refused");
            helper.assertTrue(before.equals(counts(held(chest.inside()))) && count(chest.inside(), 27, 54) == 0 && count(chest.inside(), 0, 4) == 153, "By " + sort + ": " + counts(held(chest.inside())));
        }
        // 27 different things in the open rows and one in a locked row: there is no open slot for it, so nothing moves.
        chest.inside().clearContent();
        var kinds = net.minecraft.core.registries.BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR && item.getDefaultMaxStackSize() == 64).limit(28).toList();
        for (int slot = 0; slot < 27; slot++) {
            chest.inside().setItem(26 - slot, new ItemStack(kinds.get(slot), slot + 1));
        }
        chest.inside().setItem(45, new ItemStack(kinds.get(27), 30));
        var layout = held(chest.inside()).toString();
        for (ChestSort sort : ChestSort.values()) {
            helper.assertTrue(!ChestSorter.sort(level, helper.absolutePos(AT), access, sort), "A sort into a locked row went through, by " + sort);
            helper.assertTrue(layout.equals(held(chest.inside()).toString()), "A refused sort by " + sort + " changed the chest");
        }
        tidy(helper);
        helper.succeed();
    }

    // ------------------------------------------------------------------ hoppers and wrights

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void aHopperFillsTheOpenRowsOnlyAndAHopperBelowEmptiesALockedRow(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Owner", 0);
        var chest = place(helper, owner, AT.above(), ChestRole.STORAGE);
        for (int slot = 0; slot < 26; slot++) {
            chest.inside().setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        chest.inside().setItem(26, new ItemStack(Items.COBBLESTONE, 60));
        level.setBlockAndUpdate(helper.absolutePos(AT.above(2)), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        Container above = (Container) level.getBlockEntity(helper.absolutePos(AT.above(2)));
        above.setItem(0, new ItemStack(Items.COBBLESTONE, 20));
        // A second chest, of the same owner, with a stack left in a locked row and a hopper under it.
        var stranded = place(helper, owner, AT.east(2).above(), ChestRole.STORAGE);
        stranded.inside().setItem(48, new ItemStack(Items.GOLD_INGOT, 7));
        level.setBlockAndUpdate(helper.absolutePos(AT.east(2)), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        Container below = (Container) level.getBlockEntity(helper.absolutePos(AT.east(2)));
        helper.runAfterDelay(200, () -> {
            helper.assertTrue(chest.inside().getItem(26).getCount() == 64 && above.countItem(Items.COBBLESTONE) == 16, "The hopper put " + (chest.inside().getItem(26).getCount() - 60)
                    + " cobblestone into the last open slot and kept " + above.countItem(Items.COBBLESTONE));
            helper.assertTrue(count(chest.inside(), 27, 54) == 0 && count(chest.inside(), 0, 26) == 26 * 64, "The hopper reached a locked row: " + count(chest.inside(), 27, 54));
            helper.assertTrue(stranded.inside().isEmpty() && below.countItem(Items.GOLD_INGOT) == 7, "The hopper below took " + below.countItem(Items.GOLD_INGOT) + " of 7 gold out of the locked row");
            tidy(helper);
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void wrightsFillTheOpenRowsOnlyAndTheRestStaysInTheDumpChest(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Owner", 1);
        var port = WrightsGameTestsStorage.port(helper, owner);
        port.setSwarm(port.swarm().addUnit().addUnit());
        port.energyStorage().loadAmount(1000);
        var dump = place(helper, owner, new BlockPos(2, 1, 0), ChestRole.DUMP);
        dump.inside().setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        dump.inside().setItem(1, new ItemStack(Items.COBBLESTONE, 36));
        // Chest Space I: 36 slots. 34 are full of dirt, one holds 60 cobblestone and one is empty: room for 68.
        var store = place(helper, owner, new BlockPos(0, 1, 2), ChestRole.STORAGE);
        for (int slot = 0; slot < 34; slot++) {
            store.inside().setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        store.inside().setItem(34, new ItemStack(Items.COBBLESTONE, 60));
        var home = GlobalPos.of(level.dimension(), port.getBlockPos());
        helper.succeedWhen(() -> {
            boolean idle = StorageLedger.get(level.getServer()).trips().stream().noneMatch(trip -> trip.port().equals(home));
            int stored = store.inside().countItem(Items.COBBLESTONE);
            helper.assertTrue(stored == 128 && idle, "The chest holds " + stored + " cobblestone or a wright is still out");
            helper.assertTrue(dump.inside().countItem(Items.COBBLESTONE) == 32, "160 cobblestone became 128 in the chest and " + dump.inside().countItem(Items.COBBLESTONE) + " in the dump chest");
            helper.assertTrue(count(store.inside(), 36, 54) == 0 && store.inside().countItem(Items.DIRT) == 34 * 64, "Something went into a locked row, or the dirt changed");
            tidy(helper);
        });
    }
}
