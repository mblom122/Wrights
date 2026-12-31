package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemStackHandler;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestSort;
import com.wrights.logistics.ChestSorter;
import com.wrights.logistics.ItemAccess;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.platform.Entities;
import com.wrights.platform.Levels;
import com.wrights.platform.Stacks;

/**
 * Sorting and hauling never lose, double or change an item, whatever the storage is like: one that holds less in a
 * slot than an item stacks to, one that takes only a part of what it is given, one that cuts a stack without a
 * word, one that does not give up what it holds. Every test counts each kind of item exactly, before and after.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsSortSafe {
    /**
     * The kinds of item this class's tests use. A check for items on the ground counts these and the mod's own
     * items only: other tests run close by, and a torch that fell from one of them is none of this test's business.
     */
    private static final java.util.Set<net.minecraft.world.item.Item> OWN_KINDS = java.util.Set.of(net.minecraft.world.item.Items.APPLE, net.minecraft.world.item.Items.BREAD, net.minecraft.world.item.Items.COBBLESTONE, net.minecraft.world.item.Items.DIAMOND_PICKAXE, net.minecraft.world.item.Items.DIRT, net.minecraft.world.item.Items.ENDER_PEARL, net.minecraft.world.item.Items.IRON_INGOT, net.minecraft.world.item.Items.OAK_LOG);

    private static boolean own(net.minecraft.world.entity.item.ItemEntity lying) {
        return OWN_KINDS.contains(lying.getItem().getItem())
                || net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(lying.getItem().getItem()).getNamespace().equals("wrights");
    }

    private static final BlockPos AT = new BlockPos(1, 1, 1);

    private WrightsGameTestsSortSafe() {
    }

    /** Every kind of item with its data, and how many there are of it. */
    private static Map<String, Integer> counts(List<ItemStack> stacks) {
        Map<String, Integer> counts = new TreeMap<>();
        for (ItemStack stack : stacks) {
            if (!stack.isEmpty()) {
                counts.merge(stack.getItem() + " " + stack.getComponentsPatch(), stack.getCount(), Integer::sum);
            }
        }
        return counts;
    }

    private static List<ItemStack> held(ItemAccess access) {
        List<ItemStack> stacks = new ArrayList<>();
        for (int slot = 0; slot < access.slots(); slot++) {
            stacks.add(access.stack(slot).copy());
        }
        return stacks;
    }

    private static String layout(List<ItemStack> stacks) {
        StringBuilder text = new StringBuilder();
        for (ItemStack stack : stacks) {
            text.append(stack.isEmpty() ? "." : stack.getCount() + " " + stack.getItem() + stack.getComponentsPatch()).append(" | ");
        }
        return text.toString();
    }

    /** The items lying loose around the test's chest: what a failed sort may have had to drop. */
    private static List<ItemStack> dropped(GameTestHelper helper) {
        List<ItemStack> stacks = new ArrayList<>();
        helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(helper.absolutePos(AT)).inflate(4), WrightsGameTestsSortSafe::own)
                .forEach(entity -> stacks.add(entity.getItem().copy()));
        return stacks;
    }

    private static ItemStack named(String name) {
        ItemStack pick = new ItemStack(Items.DIAMOND_PICKAXE);
        pick.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return pick;
    }

    /** A sort that goes through: the same items exactly, no stack over the limit, and none of them on the ground. */
    private static void sortsWhole(GameTestHelper helper, ItemAccess access, int limit, String what) {
        var before = counts(held(access));
        for (ChestSort sort : ChestSort.values()) {
            boolean sorted = ChestSorter.sort(helper.getLevel(), helper.absolutePos(AT), access, sort);
            var after = held(access);
            helper.assertTrue(sorted, what + ": the sort by " + sort + " was refused");
            helper.assertTrue(before.equals(counts(after)), what + ", by " + sort + ": held " + before + " and holds " + counts(after));
            helper.assertTrue(after.stream().allMatch(stack -> stack.getCount() <= limit), what + ": a stack is over the limit: " + layout(after));
            boolean gap = false;
            for (ItemStack stack : after) {
                helper.assertTrue(!gap || stack.isEmpty(), what + ": the stacks are not laid from the first slot: " + layout(after));
                gap |= stack.isEmpty();
            }
        }
        helper.assertTrue(dropped(helper).isEmpty(), what + ": items were dropped: " + dropped(helper));
    }

    /** A sort that must not go through: refused, and every slot exactly as it was. */
    private static void leavesAlone(GameTestHelper helper, ItemAccess access, String what) {
        var before = held(access);
        for (ChestSort sort : ChestSort.values()) {
            boolean sorted = ChestSorter.sort(helper.getLevel(), helper.absolutePos(AT), access, sort);
            var after = held(access);
            helper.assertTrue(!sorted, what + ": the sort by " + sort + " says it went through");
            helper.assertTrue(layout(before).equals(layout(after)), what + ", by " + sort + ": was " + layout(before) + " and is " + layout(after));
        }
        helper.assertTrue(dropped(helper).isEmpty(), what + ": items were dropped: " + dropped(helper));
    }

    private static void fill(Container container, ItemStack... stacks) {
        for (int slot = 0; slot < stacks.length; slot++) {
            container.setItem(slot, stacks[slot]);
        }
    }

    private static void fill(ItemStackHandler handler, ItemStack... stacks) {
        for (int slot = 0; slot < stacks.length; slot++) {
            handler.setStackInSlot(slot, stacks[slot]);
        }
    }

    private static SimpleContainer limited(int slots, int limit) {
        return new SimpleContainer(slots) {
            @Override
            public int getMaxStackSize() {
                return limit;
            }
        };
    }

    private static ItemStackHandler limitedHandler(int slots, int limit) {
        return new ItemStackHandler(slots) {
            @Override
            public int getSlotLimit(int slot) {
                return limit;
            }
        };
    }

    // ------------------------------------------------------------------ storages that hold less in a slot

    /** The loss that was found: five slots of 16 cobblestone in a container that holds 16 in a slot became 32. */
    @GameTest(template = "test_empty")
    public static void aContainerThatHoldsSixteenInASlotKeepsAllEightyCobblestone(GameTestHelper helper) {
        SimpleContainer container = limited(9, 16);
        fill(container, ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE, 16), new ItemStack(Items.COBBLESTONE, 16), ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE, 16),
                new ItemStack(Items.COBBLESTONE, 16), ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE, 16));
        ItemAccess access = ItemAccess.of(container);
        sortsWhole(helper, access, 16, "A container of 16 to a slot");
        helper.assertTrue(container.countItem(Items.COBBLESTONE) == 80, "80 cobblestone became " + container.countItem(Items.COBBLESTONE));
        for (int slot = 0; slot < 5; slot++) {
            helper.assertTrue(container.getItem(slot).getCount() == 16, "Slot " + slot + " holds " + container.getItem(slot));
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aContainerThatHoldsSixteenInASlotSortsAMixOfThings(GameTestHelper helper) {
        SimpleContainer container = limited(27, 16);
        fill(container, new ItemStack(Items.DIRT, 7), ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE, 16), new ItemStack(Items.ENDER_PEARL, 9), new ItemStack(Items.DIRT, 12),
                named("Old"), new ItemStack(Items.COBBLESTONE, 3), ItemStack.EMPTY, new ItemStack(Items.ENDER_PEARL, 16), named("New"), new ItemStack(Items.COBBLESTONE, 16),
                new ItemStack(Items.IRON_INGOT, 1), ItemStack.EMPTY, new ItemStack(Items.DIRT, 16), new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.IRON_INGOT, 15));
        sortsWhole(helper, ItemAccess.of(container), 16, "A mixed container of 16 to a slot");
        helper.assertTrue(container.countItem(Items.DIRT) == 35 && container.countItem(Items.COBBLESTONE) == 35 && container.countItem(Items.ENDER_PEARL) == 25
                && container.countItem(Items.IRON_INGOT) == 16 && container.countItem(Items.DIAMOND_PICKAXE) == 3, "The counts changed: " + layout(held(ItemAccess.of(container))));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aStorageSeenOnlyThroughTheItemCapabilityThatHoldsSixteenKeepsEverything(GameTestHelper helper) {
        ItemStackHandler handler = limitedHandler(9, 16);
        fill(handler, ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE, 16), new ItemStack(Items.COBBLESTONE, 16), new ItemStack(Items.DIRT, 5), new ItemStack(Items.COBBLESTONE, 16),
                new ItemStack(Items.COBBLESTONE, 16), ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE, 16), new ItemStack(Items.DIRT, 14));
        sortsWhole(helper, ItemAccess.of(handler), 16, "A capability of 16 to a slot");
        // The same in the world, where the storage is found by asking the block.
        var level = helper.getLevel();
        ItemStackHandler crate = WrightsGameTestsCrate.place(level, helper.absolutePos(AT), 9, 16);
        fill(crate, new ItemStack(Items.DIRT, 3), new ItemStack(Items.COBBLESTONE, 16), ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE, 16), new ItemStack(Items.DIRT, 16),
                new ItemStack(Items.COBBLESTONE, 16), new ItemStack(Items.COBBLESTONE, 16), new ItemStack(Items.COBBLESTONE, 16));
        ItemAccess access = ItemAccess.at(level, helper.absolutePos(AT));
        helper.assertTrue(access != null && access.slots() == 9, "The crate is not seen through its capability");
        sortsWhole(helper, access, 16, "A crate of 16 to a slot");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void storagesThatHoldOneInASlotKeepEverything(GameTestHelper helper) {
        SimpleContainer container = limited(12, 1);
        fill(container, new ItemStack(Items.DIRT), ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE), new ItemStack(Items.DIRT), named("Mine"), new ItemStack(Items.COBBLESTONE),
                ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE), new ItemStack(Items.DIRT), new ItemStack(Items.COBBLESTONE), new ItemStack(Items.COBBLESTONE));
        sortsWhole(helper, ItemAccess.of(container), 1, "A container of one to a slot");
        helper.assertTrue(container.countItem(Items.COBBLESTONE) == 5 && container.countItem(Items.DIRT) == 3, "The counts changed");
        ItemStackHandler handler = limitedHandler(12, 1);
        fill(handler, ItemStack.EMPTY, new ItemStack(Items.DIRT), new ItemStack(Items.COBBLESTONE), ItemStack.EMPTY, new ItemStack(Items.DIRT), named("Mine"), new ItemStack(Items.COBBLESTONE),
                new ItemStack(Items.COBBLESTONE), new ItemStack(Items.DIRT), new ItemStack(Items.COBBLESTONE), ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE));
        sortsWhole(helper, ItemAccess.of(handler), 1, "A capability of one to a slot");
        helper.succeed();
    }

    /** Slots of different sizes in one storage: every stack is planned for the smallest of them. */
    @GameTest(template = "test_empty")
    public static void aStorageWhoseSlotsDifferInSizeKeepsEverything(GameTestHelper helper) {
        ItemStackHandler handler = new ItemStackHandler(9) {
            @Override
            public int getSlotLimit(int slot) {
                return slot % 2 == 0 ? 8 : 64;
            }
        };
        fill(handler, new ItemStack(Items.DIRT, 8), new ItemStack(Items.COBBLESTONE, 40), ItemStack.EMPTY, new ItemStack(Items.DIRT, 3), new ItemStack(Items.COBBLESTONE, 2));
        sortsWhole(helper, ItemAccess.of(handler), 8, "A storage with small and large slots");
        helper.succeed();
    }

    // ------------------------------------------------------------------ storages that do not do as they say

    /** It says a slot holds 64 and then takes half of what it is given. The sort stops, and nothing is lost or doubled. */
    @GameTest(template = "test_empty")
    public static void aStorageThatTakesOnlyAPartOfAStackIsLeftAsItWas(GameTestHelper helper) {
        boolean[] strict = {false};
        ItemStackHandler handler = new ItemStackHandler(9) {
            @Override
            public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                if (!strict[0] || simulate || stack.getCount() < 2 || !getStackInSlot(slot).isEmpty()) {
                    return super.insertItem(slot, stack, simulate);
                }
                // Half goes in, half is handed back.
                ItemStack rest = stack.copy();
                super.insertItem(slot, rest.split(stack.getCount() / 2), false);
                return rest;
            }
        };
        fill(handler, ItemStack.EMPTY, new ItemStack(Items.DIRT, 5), new ItemStack(Items.COBBLESTONE, 20), ItemStack.EMPTY, named("Mine"), new ItemStack(Items.DIRT, 9),
                new ItemStack(Items.COBBLESTONE, 30), ItemStack.EMPTY, new ItemStack(Items.ENDER_PEARL, 4));
        strict[0] = true;
        ItemAccess access = ItemAccess.of(handler);
        var before = counts(held(access));
        for (ChestSort sort : ChestSort.values()) {
            boolean sorted = ChestSorter.sort(helper.getLevel(), helper.absolutePos(AT), access, sort);
            helper.assertTrue(!sorted, "A sort that a storage stopped halfway says it went through");
            List<ItemStack> all = new ArrayList<>(held(access));
            all.addAll(dropped(helper));
            helper.assertTrue(before.equals(counts(all)), "By " + sort + ": held " + before + ", and now holds or dropped " + counts(all));
        }
        helper.succeed();
    }

    /** The sort fails at the fifth stack it lays down, with four already in their new slots. */
    @GameTest(template = "test_empty")
    public static void aSortThatFailsHalfwayPutsEverySlotBackExactly(GameTestHelper helper) {
        int[] puts = {-1};
        ItemStackHandler handler = new ItemStackHandler(12) {
            @Override
            public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                if (simulate || puts[0] < 0) {
                    return super.insertItem(slot, stack, simulate);
                }
                // The fifth put of each sort is turned away whole; every put after it, the laying back, goes in.
                return ++puts[0] == 5 ? stack : super.insertItem(slot, stack, false);
            }
        };
        fill(handler, ItemStack.EMPTY, new ItemStack(Items.DIRT, 5), new ItemStack(Items.COBBLESTONE, 20), named("Mine"), ItemStack.EMPTY, new ItemStack(Items.OAK_LOG, 9),
                new ItemStack(Items.APPLE, 30), new ItemStack(Items.BREAD, 2), new ItemStack(Items.ENDER_PEARL, 4), ItemStack.EMPTY, new ItemStack(Items.IRON_INGOT, 4), new ItemStack(Items.DIRT, 60));
        ItemAccess access = ItemAccess.of(handler);
        var before = held(access);
        for (ChestSort sort : ChestSort.values()) {
            puts[0] = 0;
            boolean sorted = ChestSorter.sort(helper.getLevel(), helper.absolutePos(AT), access, sort);
            helper.assertTrue(!sorted && puts[0] >= 5, "The sort by " + sort + " did not fail halfway: " + sorted + " after " + puts[0] + " puts");
            helper.assertTrue(layout(before).equals(layout(held(access))), "By " + sort + ": was " + layout(before) + " and is " + layout(held(access)));
        }
        helper.assertTrue(dropped(helper).isEmpty(), "Items were dropped: " + dropped(helper));
        helper.succeed();
    }

    /** It gives up less than it shows when a stack is really taken. */
    @GameTest(template = "test_empty")
    public static void aStorageThatGivesUpLessThanItShowsIsLeftAsItWas(GameTestHelper helper) {
        boolean[] strict = {false};
        // Slot 4 shows nine and gives three of them at each asking, three times, and at the fourth nothing: six in all
        // would be a storage that gives a stack in parts, which is fine, so this one stops short of what it shows.
        int[] asked = {0};
        ItemStackHandler handler = new ItemStackHandler(9) {
            @Override
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                if (!strict[0] || simulate || slot != 4) {
                    return super.extractItem(slot, amount, simulate);
                }
                return asked[0]++ % 3 == 2 ? ItemStack.EMPTY : super.extractItem(slot, Math.min(amount, 3), false);
            }
        };
        fill(handler, new ItemStack(Items.DIRT, 5), ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE, 20), ItemStack.EMPTY, new ItemStack(Items.DIRT, 9), named("Mine"),
                new ItemStack(Items.COBBLESTONE, 30));
        strict[0] = true;
        ItemAccess access = ItemAccess.of(handler);
        var before = held(access);
        for (ChestSort sort : ChestSort.values()) {
            boolean sorted = ChestSorter.sort(helper.getLevel(), helper.absolutePos(AT), access, sort);
            helper.assertTrue(!sorted, "A sort that a storage stopped says it went through");
            helper.assertTrue(layout(before).equals(layout(held(access))), "By " + sort + ": was " + layout(before) + " and is " + layout(held(access)));
        }
        helper.assertTrue(dropped(helper).isEmpty(), "Items were dropped: " + dropped(helper));
        helper.succeed();
    }

    /** It says a slot holds 64 and cuts every stack to ten without a word, as a container's setItem can. */
    @GameTest(template = "test_empty")
    public static void aContainerThatCutsStacksWithoutAWordLosesNothing(GameTestHelper helper) {
        boolean[] strict = {false};
        SimpleContainer container = new SimpleContainer(12) {
            @Override
            public void setItem(int slot, ItemStack stack) {
                super.setItem(slot, strict[0] && stack.getCount() > 10 ? stack.copyWithCount(10) : stack);
            }
        };
        fill(container, new ItemStack(Items.DIRT, 10), ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE, 10), new ItemStack(Items.DIRT, 10), ItemStack.EMPTY,
                new ItemStack(Items.COBBLESTONE, 10), new ItemStack(Items.DIRT, 4), new ItemStack(Items.COBBLESTONE, 10));
        strict[0] = true;
        ItemAccess access = ItemAccess.of(container);
        var before = held(access);
        for (ChestSort sort : ChestSort.values()) {
            boolean sorted = ChestSorter.sort(helper.getLevel(), helper.absolutePos(AT), access, sort);
            helper.assertTrue(!sorted, "A sort that lost items on the way says it went through");
            List<ItemStack> all = new ArrayList<>(held(access));
            all.addAll(dropped(helper));
            helper.assertTrue(counts(before).equals(counts(all)), "By " + sort + ": held " + counts(before) + ", and now holds or dropped " + counts(all));
        }
        helper.assertTrue(container.countItem(Items.DIRT) == 24 && container.countItem(Items.COBBLESTONE) == 30, "The container holds " + layout(held(access)));
        helper.succeed();
    }

    // ------------------------------------------------------------------ slots that are not ours to take from

    @GameTest(template = "test_empty")
    public static void aSlotThatDoesNotGiveUpItsItemsStopsTheSortBeforeAnythingIsTouched(GameTestHelper helper) {
        int[] taken = {0};
        SimpleContainer container = new SimpleContainer(9) {
            @Override
            public boolean canTakeItem(Container target, int slot, ItemStack stack) {
                return slot != 3;
            }

            @Override
            public ItemStack removeItem(int slot, int amount) {
                taken[0]++;
                return super.removeItem(slot, amount);
            }
        };
        fill(container, ItemStack.EMPTY, new ItemStack(Items.DIRT, 5), new ItemStack(Items.COBBLESTONE, 20), new ItemStack(Items.DIRT, 9), named("Mine"));
        leavesAlone(helper, ItemAccess.of(container), "A container with a slot that gives nothing");
        helper.assertTrue(taken[0] == 0, "Items were taken out of a container that the sort may not empty: " + taken[0] + " times");

        int[] pulled = {0};
        ItemStackHandler handler = new ItemStackHandler(9) {
            @Override
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                if (!simulate) {
                    pulled[0]++;
                }
                return slot == 2 ? ItemStack.EMPTY : super.extractItem(slot, amount, simulate);
            }
        };
        fill(handler, ItemStack.EMPTY, new ItemStack(Items.DIRT, 5), new ItemStack(Items.COBBLESTONE, 20), new ItemStack(Items.DIRT, 9), named("Mine"));
        leavesAlone(helper, ItemAccess.of(handler), "A capability with a slot that gives nothing");
        helper.assertTrue(pulled[0] == 0, "Items were taken out of a storage that the sort may not empty: " + pulled[0] + " times");
        helper.succeed();
    }

    // ------------------------------------------------------------------ the mod's own chests from before

    /** A Storage Chest as it was saved before this change: its items by slot, and nothing more. */
    @GameTest(template = "test_empty")
    public static void aRoleChestSavedBeforeStillLoadsAndSorts(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(AT);
        level.setBlockAndUpdate(pos, ModBlocks.roleChest(ChestRole.STORAGE).get().defaultBlockState());
        BlockEntity chest = level.getBlockEntity(pos);
        CompoundTag saved = new CompoundTag();
        ListTag items = new ListTag();
        ItemStack[] stacks = {new ItemStack(Items.DIRT, 40), named("Mine"), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.DIRT, 40), new ItemStack(Items.ENDER_PEARL, 7)};
        int[] slots = {26, 3, 11, 0, 19};
        for (int i = 0; i < stacks.length; i++) {
            CompoundTag line = new CompoundTag();
            line.putByte("Slot", (byte) slots[i]);
            items.add(Stacks.save(stacks[i], level.registryAccess(), line));
        }
        saved.put("Items", items);
        Levels.load(chest, saved, level.registryAccess());
        ItemAccess access = ItemAccess.at(level, pos);
        helper.assertTrue(access != null, "The chest is no storage");
        var before = counts(held(access));
        helper.assertTrue(before.equals(counts(List.of(stacks))), "The chest did not load what was saved: " + layout(held(access)));
        helper.assertTrue(access.stack(26).getCount() == 40 && access.stack(3).has(DataComponents.CUSTOM_NAME), "The items are not in the slots they were saved in");
        sortsWhole(helper, access, 64, "A Storage Chest saved before");
        helper.assertTrue(access.count(Items.DIRT) == 80 && access.count(Items.COBBLESTONE) == 64 && access.count(Items.ENDER_PEARL) == 7 && access.count(Items.DIAMOND_PICKAXE) == 1,
                "The counts changed: " + layout(held(access)));
        helper.succeed();
    }

    // ------------------------------------------------------------------ filters longer than a player can make them

    /** A chest that remembered a hundred kinds keeps them all when it is switched to Pick, from the page and from the quick menu, and through the saved file. */
    @GameTest(template = "test_empty")
    public static void aChestThatRememberedAHundredKindsLosesNoneWhenSwitchedToPick(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Smith");
        var ledger = StorageLedger.get(level.getServer());
        List<net.minecraft.resources.ResourceLocation> kinds = net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet().stream()
                .filter(id -> !id.getPath().equals("air")).sorted().limit(100).toList();
        helper.assertTrue(kinds.size() == 100, "The game has fewer than a hundred items");
        for (boolean page : new boolean[] {true, false}) {
            BlockPos spot = page ? AT : AT.east(2);
            var pos = net.minecraft.core.GlobalPos.of(level.dimension(), helper.absolutePos(spot));
            WrightsGameTestsStorage.barrel(helper, spot);
            helper.assertTrue(StorageNets.tag(owner, level, pos.pos(), ChestRole.STORAGE, ChestFilter.any()).ok(), "Could not tag the barrel");
            ledger.put(ledger.tag(pos).withFilter(ChestFilter.remember(kinds)));
            if (page) {
                var set = com.wrights.logistics.StorageBoards.set(owner, new com.wrights.network.StoragePayloads.PageSet(pos, com.wrights.network.StoragePayloads.PageSet.MODE,
                        ChestFilter.Mode.PICK.ordinal()));
                helper.assertTrue(set.ok(), "The page could not switch the chest to Pick: " + set.outcome());
            } else {
                owner.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(com.wrights.item.ModItems.CONTROLLER.get()));
                Entities.put(owner, pos.pos().getCenter().add(0, 1, 0));
                // The quick menu was sent the first 64 names only, and sends those back.
                var set = com.wrights.logistics.StorageEdits.setFilter(owner, new com.wrights.network.StoragePayloads.SetFilter(pos.pos(), ChestFilter.Mode.PICK,
                        kinds.subList(0, com.wrights.network.StoragePayloads.MAX_NAMES), List.of()));
                helper.assertTrue(set.ok(), "The quick menu could not switch the chest to Pick: " + set.outcome());
            }
            ChestFilter picked = ledger.tag(pos).filter();
            helper.assertTrue(picked.mode() == ChestFilter.Mode.PICK && picked.rules().size() == 100, (page ? "From the page" : "From the quick menu") + " the filter has "
                    + picked.rules().size() + " rules");
            // Saved and read again, as the world's file is.
            var read = StorageLedger.load(ledger.save(new CompoundTag(), level.registryAccess()), level.registryAccess()).tag(pos).filter();
            helper.assertTrue(read.rules().equals(picked.rules()), "The saved filter has " + read.rules().size() + " rules");
            for (var kind : kinds) {
                helper.assertTrue(read.match(new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(kind))) == ChestFilter.Match.EXACT, kind + " is no longer taken");
            }
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ hauling into a storage that holds less in a slot

    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void wrightsFillAStorageOfSixteenToASlotAndTheRestStaysInTheDumpChest(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Smith");
        var port = WrightsGameTestsStorage.port(helper, owner);
        port.setSwarm(port.swarm().addUnit().addUnit());
        port.energyStorage().loadAmount(1000);
        BlockPos dumpAt = new BlockPos(2, 1, 0);
        BlockPos crateAt = new BlockPos(0, 1, 2);
        Container dump = WrightsGameTestsStorage.barrel(helper, dumpAt, new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 36));
        helper.assertTrue(StorageNets.tag(owner, level, helper.absolutePos(dumpAt), ChestRole.DUMP, null).ok(), "Could not tag the dump chest");
        // Four slots of 16: room for 64 of the 100 cobblestone.
        ItemStackHandler crate = WrightsGameTestsCrate.place(level, helper.absolutePos(crateAt), 4, 16);
        helper.assertTrue(StorageNets.tag(owner, level, helper.absolutePos(crateAt), ChestRole.STORAGE, ChestFilter.any()).ok(), "Could not tag the crate");
        var home = net.minecraft.core.GlobalPos.of(level.dimension(), port.getBlockPos());
        helper.succeedWhen(() -> {
            int cobble = 0;
            for (int slot = 0; slot < crate.getSlots(); slot++) {
                ItemStack stack = crate.getStackInSlot(slot);
                helper.assertTrue(stack.getCount() <= 16 && (stack.isEmpty() || stack.is(Items.COBBLESTONE)), "A slot of the crate holds " + stack);
                cobble += stack.getCount();
            }
            boolean idle = StorageLedger.get(level.getServer()).trips().stream().noneMatch(trip -> trip.port().equals(home));
            helper.assertTrue(cobble == 64 && idle, "The crate is not full yet or a wright is still out: " + cobble + " cobblestone");
            helper.assertTrue(dump.countItem(Items.COBBLESTONE) == 36, "100 cobblestone became 64 in the crate and " + dump.countItem(Items.COBBLESTONE) + " in the dump chest");
            helper.assertTrue(dropped(helper).isEmpty(), "Items were dropped: " + dropped(helper));
        });
    }
}
