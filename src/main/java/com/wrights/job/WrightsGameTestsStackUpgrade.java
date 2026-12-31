package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.RoleChestBlockEntity;
import com.wrights.item.ModItems;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestSort;
import com.wrights.logistics.ChestSorter;
import com.wrights.logistics.ChestSpace;
import com.wrights.logistics.ItemAccess;
import com.wrights.logistics.StackUpgrades;
import com.wrights.logistics.StorageIndex;
import com.wrights.logistics.StorageLedger;
import com.wrights.menu.RoleChestMenu;
import com.wrights.platform.Levels;
import com.wrights.platform.Nbt;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

/**
 * Stack Upgrades: with one in a chest of the mod, every slot holds 2, 4, 8 or 16 stacks. A stack that large exists
 * only inside the chest, so every way out of it is tested to give ordinary stacks, and every test that moves items
 * counts each kind exactly, before and after.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsStackUpgrade {
    /**
     * The kinds of item this class's tests use. A check for items on the ground counts these and the mod's own
     * items only: other tests run close by, and a torch that fell from one of them is none of this test's business.
     */
    private static final java.util.Set<net.minecraft.world.item.Item> OWN_KINDS = java.util.Set.of(net.minecraft.world.item.Items.COBBLESTONE, net.minecraft.world.item.Items.DIAMOND, net.minecraft.world.item.Items.DIRT, net.minecraft.world.item.Items.ENDER_PEARL, net.minecraft.world.item.Items.GOLD_INGOT, net.minecraft.world.item.Items.IRON_SWORD, net.minecraft.world.item.Items.STONE);

    private static boolean own(net.minecraft.world.entity.item.ItemEntity lying) {
        return OWN_KINDS.contains(lying.getItem().getItem())
                || net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(lying.getItem().getItem()).getNamespace().equals("wrights");
    }

    static final BlockPos AT = new BlockPos(1, 1, 1);

    private WrightsGameTestsStackUpgrade() {
    }

    /** A player with the chests, this many Chest Space projects and the Stack Upgrades up to a tier. */
    static ServerPlayer player(GameTestHelper helper, String name, int space, int tier) {
        var level = helper.getLevel();
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), name));
        var ledger = ResearchLedger.get(level.getServer());
        ledger.finish(player.getUUID(), ResearchNode.CHEST_TAGS);
        ledger.finish(player.getUUID(), ResearchNode.WRIGHTS_CHESTS);
        for (int i = 1; i <= space; i++) {
            ledger.finish(player.getUUID(), ChestSpace.node(i));
        }
        for (int i = 1; i <= tier; i++) {
            ledger.finish(player.getUUID(), StackUpgrades.node(i));
        }
        player.getInventory().clearContent();
        // Where the tests look for what a player drops.
        player.setPos(helper.absolutePos(AT).getCenter().add(0.0D, 1.0D, 0.0D));
        return player;
    }

    /** Places one of the chests as a player does, with the upgrade of a tier in it (0 for none). */
    static RoleChestBlockEntity place(GameTestHelper helper, ServerPlayer placer, BlockPos relative, ChestRole role, int tier) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(relative);
        var block = ModBlocks.roleChest(role).get();
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        block.setPlacedBy(level, pos, level.getBlockState(pos), placer, new ItemStack(block));
        var chest = (RoleChestBlockEntity) level.getBlockEntity(pos);
        if (tier > 0) {
            chest.upgrades().setItem(0, new ItemStack(ModItems.stackUpgrade(tier)));
        }
        return chest;
    }

    static Map<String, Integer> counts(List<ItemStack> stacks) {
        Map<String, Integer> counts = new TreeMap<>();
        for (ItemStack stack : stacks) {
            if (!stack.isEmpty()) {
                counts.merge(stack.getItem() + " " + stack.getComponentsPatch(), stack.getCount(), Integer::sum);
            }
        }
        return counts;
    }

    static List<ItemStack> held(Container container) {
        List<ItemStack> stacks = new ArrayList<>();
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            stacks.add(container.getItem(slot).copy());
        }
        return stacks;
    }

    /** Every item lying around the chest, of any kind: for tests that put items of every kind in it. */
    static List<ItemEntity> droppedOfAnyKind(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(AT)).inflate(6));
    }

    static List<ItemEntity> dropped(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(AT)).inflate(6), WrightsGameTestsStackUpgrade::own);
    }

    /** Everything the chest, the player, the player's hand in the menu and the ground hold, as counts by kind. */
    static Map<String, Integer> everything(GameTestHelper helper, RoleChestBlockEntity chest, ServerPlayer player, RoleChestMenu menu) {
        List<ItemStack> all = new ArrayList<>(held(chest.inside()));
        all.add(chest.upgrade().copy());
        if (player != null) {
            all.addAll(held(player.getInventory()));
        }
        if (menu != null) {
            all.add(menu.getCarried().copy());
        }
        for (ItemEntity entity : dropped(helper)) {
            all.add(entity.getItem().copy());
        }
        return counts(all);
    }

    /** Nothing outside the chest is ever more than a stack: not in hand, not in the player's slots, not on the ground. */
    private static void ordinary(GameTestHelper helper, ServerPlayer player, RoleChestMenu menu, String after) {
        List<ItemStack> outside = new ArrayList<>(held(player.getInventory()));
        outside.add(menu.getCarried());
        for (ItemEntity entity : dropped(helper)) {
            outside.add(entity.getItem());
        }
        for (ItemStack stack : outside) {
            helper.assertTrue(stack.getCount() <= stack.getMaxStackSize(), after + ": " + stack + " is more than a stack, outside the chest");
        }
    }

    static void tidy(GameTestHelper helper) {
        StorageLedger ledger = StorageLedger.get(helper.getLevel().getServer());
        var bounds = helper.getBounds();
        for (var tag : List.copyOf(ledger.all())) {
            if (bounds.contains(tag.pos().pos().getCenter())) {
                ledger.remove(tag.pos());
            }
        }
        for (ItemEntity entity : dropped(helper)) {
            entity.discard();
        }
    }

    // ------------------------------------------------------------------ how much a slot holds

    /** Each tier, each kind of stack size, through the pipes and through the wrights' own way in: exact limits and exact rests. */
    @GameTest(template = "test_empty")
    public static void aSlotHoldsTwoFourEightAndSixteenStacks(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Owner", 3, 4);
        for (int tier = 0; tier <= StackUpgrades.TIERS; tier++) {
            int stacks = tier == 0 ? 1 : 1 << tier;
            var chest = place(helper, owner, AT, ChestRole.STORAGE, tier);
            String what = "Tier " + tier;
            helper.assertTrue(chest.stacks() == stacks, what + " gives " + chest.stacks() + " stacks in a slot");
            IItemHandler pipes = level.getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(AT), null);
            ItemAccess access = ItemAccess.at(level, helper.absolutePos(AT));
            helper.assertTrue(pipes != null && pipes.getSlots() == 54 && access != null && access.slots() == 54 && access.stacks() == stacks, what + ": the chest shows other slots than its 54");
            Item[] kinds = {Items.COBBLESTONE, Items.ENDER_PEARL, Items.IRON_SWORD};
            for (int kind = 0; kind < kinds.length; kind++) {
                ItemStack one = new ItemStack(kinds[kind]);
                int limit = one.getMaxStackSize() * stacks;
                helper.assertTrue(access.limit(kind, one) == limit && pipes.getSlotLimit(kind) == 64 * stacks, what + ": the limit for " + one + " is " + access.limit(kind, one));
                // Pushed in a stack at a time until the slot takes no more: exactly the limit, and the rest comes back whole.
                int offered = 0;
                int back = 0;
                for (int push = 0; push < stacks + 2; push++) {
                    offered += one.getMaxStackSize();
                    back += pipes.insertItem(kind, one.copyWithCount(one.getMaxStackSize()), false).getCount();
                }
                helper.assertTrue(chest.inside().getItem(kind).getCount() == limit && back == offered - limit,
                        what + ": a slot took " + chest.inside().getItem(kind).getCount() + " of " + one + " and gave back " + back + " of " + offered);
                helper.assertTrue(!access.accepts(kind, one.copyWithCount(limit + 1)) && access.accepts(kind + 10, one.copyWithCount(limit)), what + ": what a slot accepts is not its limit");
                // Out again: never more than one ordinary stack for one asking, however much is asked for.
                ItemStack looked = pipes.extractItem(kind, Integer.MAX_VALUE, true);
                ItemStack out = pipes.extractItem(kind, Integer.MAX_VALUE, false);
                helper.assertTrue(looked.getCount() == one.getMaxStackSize() && out.getCount() == one.getMaxStackSize() && chest.inside().getItem(kind).getCount() == limit - out.getCount(),
                        what + ": one asking gave " + out.getCount() + " of " + one);
                ItemStack mine = access.extract(kind, Integer.MAX_VALUE);
                helper.assertTrue(mine.getCount() == Math.min(one.getMaxStackSize(), limit - out.getCount()), what + ": a wright got " + mine.getCount() + " of " + one + " in one go");
            }
            chest.inside().clearContent();
            // The whole chest through the wrights' way in, a stack at a time: 54 slots of the limit and not one more.
            int in = 0;
            for (int push = 0; push < 54 * stacks + 3; push++) {
                in += 64 - access.insert(new ItemStack(Items.COBBLESTONE, 64)).getCount();
            }
            helper.assertTrue(in == 54 * 64 * stacks && chest.inside().countItem(Items.COBBLESTONE) == in, what + ": the chest took " + in + " cobblestone and holds " + chest.inside().countItem(Items.COBBLESTONE));
            helper.assertTrue(access.take(Items.COBBLESTONE, 64 * stacks + 7) == 64 * stacks + 7 && chest.inside().countItem(Items.COBBLESTONE) == in - 64 * stacks - 7,
                    what + ": taking across slots left " + chest.inside().countItem(Items.COBBLESTONE));
            chest.inside().clearContent();
            chest.upgrades().clearContent();
            level.setBlockAndUpdate(helper.absolutePos(AT), Blocks.AIR.defaultBlockState());
        }
        tidy(helper);
        helper.succeed();
    }

    /** Counts far above what the game saves in a stack come back as they were; a chest from before loads as it was. */
    @GameTest(template = "test_empty")
    public static void savingKeepsEveryCountAndOldChestsLoadAsTheyWere(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Owner", 3, 4);
        var chest = place(helper, owner, AT, ChestRole.STORAGE, 4);
        ItemStack named = new ItemStack(Items.DIAMOND, 1000);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Mine"));
        chest.inside().setItem(0, new ItemStack(Items.COBBLESTONE, 1024));
        chest.inside().setItem(5, new ItemStack(Items.ENDER_PEARL, 256));
        chest.inside().setItem(26, new ItemStack(Items.IRON_SWORD, 16));
        chest.inside().setItem(27, new ItemStack(Items.DIRT, 99));
        chest.inside().setItem(28, new ItemStack(Items.DIRT, 100));
        chest.inside().setItem(53, named);
        var before = held(chest.inside());
        CompoundTag saved = chest.saveWithoutMetadata(level.registryAccess());
        helper.assertTrue(!saved.contains("Items"), "The chest still writes the game's own list of stacks");
        // Through text and back, as a world on disk goes.
        CompoundTag read;
        try {
            read = net.minecraft.nbt.TagParser.parseTag(saved.toString());
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
        var copy = place(helper, owner, AT.east(2), ChestRole.STORAGE, 0);
        Levels.load(copy, read, level.registryAccess());
        helper.assertTrue(before.toString().equals(held(copy.inside()).toString()), "Saved " + before + " and loaded " + held(copy.inside()));
        helper.assertTrue(copy.upgrade().is(ModItems.stackUpgrade(4)) && copy.stacks() == 16, "The upgrade came back as " + copy.upgrade());
        helper.assertTrue(ItemStack.isSameItemSameComponents(copy.inside().getItem(53), named), "The name of the diamonds is gone");

        // A chest as step 7 and the Chest Space step wrote it: the game's own list, here with all 54 slots in use.
        NonNullList<ItemStack> old = NonNullList.withSize(54, ItemStack.EMPTY);
        for (int slot = 0; slot < 54; slot++) {
            old.set(slot, new ItemStack(slot % 2 == 0 ? Items.COBBLESTONE : Items.ENDER_PEARL, slot % 16 + 1));
        }
        CompoundTag oldTag = new CompoundTag();
        ContainerHelper.saveAllItems(oldTag, old, level.registryAccess());
        Nbt.putUUID(oldTag, "placer", owner.getUUID());
        var loaded = place(helper, owner, AT.east(4), ChestRole.STORAGE, 0);
        Levels.load(loaded, oldTag, level.registryAccess());
        helper.assertTrue(old.toString().equals(held(loaded.inside()).toString()) && loaded.upgrade().isEmpty() && loaded.stacks() == 1, "An old chest loaded as " + held(loaded.inside()));
        // And once saved in the new way it still is what it was.
        var again = place(helper, owner, AT.south(2), ChestRole.STORAGE, 0);
        Levels.load(again, loaded.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        helper.assertTrue(old.toString().equals(held(again.inside()).toString()), "An old chest saved anew loaded as " + held(again.inside()));
        for (var one : List.of(chest, copy, loaded, again)) {
            one.inside().clearContent();
            one.upgrades().clearContent();
        }
        tidy(helper);
        helper.succeed();
    }

    // ------------------------------------------------------------------ the menu

    /** Every kind of click on a slot that holds a thousand: at most a stack comes out, and nothing is ever lost or made. */
    @GameTest(template = "test_empty")
    public static void clicksTakeAtMostAStackFromASlotThatHoldsMore(GameTestHelper helper) {
        var owner = player(helper, "Owner", 3, 4);
        var chest = place(helper, owner, AT, ChestRole.STORAGE, 4);
        var slots = chest.inside();
        slots.setItem(0, new ItemStack(Items.COBBLESTONE, 1000));
        slots.setItem(1, new ItemStack(Items.ENDER_PEARL, 200));
        slots.setItem(2, new ItemStack(Items.DIRT, 30));
        RoleChestMenu menu = (RoleChestMenu) chest.createMenu(3, owner.getInventory(), owner);
        var before = everything(helper, chest, owner, menu);
        Runnable same = () -> helper.assertTrue(before.equals(everything(helper, chest, owner, menu)), "Was " + before + " and is " + everything(helper, chest, owner, menu));

        // A click takes one stack; a click with it puts it back.
        menu.clicked(0, 0, ClickType.PICKUP, owner);
        helper.assertTrue(menu.getCarried().getCount() == 64 && slots.getItem(0).getCount() == 936, "A click took " + menu.getCarried().getCount() + " and left " + slots.getItem(0).getCount());
        ordinary(helper, owner, menu, "A click");
        menu.clicked(0, 0, ClickType.PICKUP, owner);
        helper.assertTrue(menu.getCarried().isEmpty() && slots.getItem(0).getCount() == 1000, "Putting it back left " + menu.getCarried() + " in hand");
        // A right click takes half a stack, and a right click with it puts one back.
        menu.clicked(0, 1, ClickType.PICKUP, owner);
        helper.assertTrue(menu.getCarried().getCount() == 32 && slots.getItem(0).getCount() == 968, "A right click took " + menu.getCarried().getCount());
        menu.clicked(0, 1, ClickType.PICKUP, owner);
        helper.assertTrue(menu.getCarried().getCount() == 31 && slots.getItem(0).getCount() == 969, "A right click put back " + (32 - menu.getCarried().getCount()));
        menu.clicked(0, 0, ClickType.PICKUP, owner);
        helper.assertTrue(menu.getCarried().isEmpty() && slots.getItem(0).getCount() == 1000, "The rest did not go back");
        // Pearls stack to 16: a click takes 16 of the 200.
        menu.clicked(1, 0, ClickType.PICKUP, owner);
        helper.assertTrue(menu.getCarried().getCount() == 16 && slots.getItem(1).getCount() == 184, "A click took " + menu.getCarried().getCount() + " pearls");
        // With pearls in hand a click on the cobblestone swaps nothing: the slot holds more than a hand can.
        menu.clicked(0, 0, ClickType.PICKUP, owner);
        helper.assertTrue(menu.getCarried().is(Items.ENDER_PEARL) && menu.getCarried().getCount() == 16 && slots.getItem(0).getCount() == 1000, "Another kind in hand changed the slot to " + slots.getItem(0));
        // On the slot with 30 dirt, an ordinary stack, the game's own swap is fine.
        menu.clicked(2, 0, ClickType.PICKUP, owner);
        helper.assertTrue(menu.getCarried().is(Items.DIRT) && menu.getCarried().getCount() == 30 && slots.getItem(2).is(Items.ENDER_PEARL) && slots.getItem(2).getCount() == 16, "The swap with an ordinary stack went wrong");
        menu.clicked(3, 0, ClickType.PICKUP, owner);
        same.run();
        ordinary(helper, owner, menu, "Swapping");

        // Number keys. An empty hotbar slot gets one stack; a hotbar slot with another kind changes nothing; the same kind goes in.
        menu.clicked(0, 0, ClickType.SWAP, owner);
        helper.assertTrue(owner.getInventory().getItem(0).getCount() == 64 && slots.getItem(0).getCount() == 936, "A number key moved " + owner.getInventory().getItem(0).getCount());
        owner.getInventory().setItem(1, slots.removeItem(3, 30));
        menu.clicked(0, 1, ClickType.SWAP, owner);
        helper.assertTrue(owner.getInventory().getItem(1).is(Items.DIRT) && owner.getInventory().getItem(1).getCount() == 30 && slots.getItem(0).getCount() == 936, "A number key swapped the big slot with dirt");
        menu.clicked(0, 0, ClickType.SWAP, owner);
        helper.assertTrue(owner.getInventory().getItem(0).isEmpty() && slots.getItem(0).getCount() == 1000, "A number key on the same kind left " + owner.getInventory().getItem(0));
        same.run();

        // Q drops one, Ctrl+Q one stack.
        menu.clicked(0, 0, ClickType.THROW, owner);
        menu.clicked(0, 1, ClickType.THROW, owner);
        helper.assertTrue(slots.getItem(0).getCount() == 1000 - 65, "Dropping left " + slots.getItem(0).getCount());
        ordinary(helper, owner, menu, "Dropping");
        same.run();

        // Shift-click out: stack after stack until the player's 36 slots are full. One holds dirt, so 35 stacks go.
        menu.clicked(0, 0, ClickType.QUICK_MOVE, owner);
        helper.assertTrue(owner.getInventory().countItem(Items.COBBLESTONE) == 935 && slots.getItem(0).isEmpty(), "A shift-click moved " + owner.getInventory().countItem(Items.COBBLESTONE) + " of 935");
        menu.clicked(1, 0, ClickType.QUICK_MOVE, owner);
        int free = 36 - 1 - (int) Math.ceil(935 / 64.0);
        helper.assertTrue(owner.getInventory().countItem(Items.ENDER_PEARL) == Math.min(184, free * 16), "A shift-click moved " + owner.getInventory().countItem(Items.ENDER_PEARL) + " pearls into " + free + " free slots");
        ordinary(helper, owner, menu, "Shift-clicking out");
        same.run();

        // Shift-click in: every stack of the same kind into one slot, up to what it holds, then on to the next slot.
        for (int slot = 54; slot < 90; slot++) {
            if (menu.slots.get(slot).getItem().is(Items.COBBLESTONE)) {
                menu.clicked(slot, 0, ClickType.QUICK_MOVE, owner);
            }
        }
        helper.assertTrue(owner.getInventory().countItem(Items.COBBLESTONE) == 0 && slots.getItem(0).getCount() == 935, "Shift-clicking in gave slot 0 " + slots.getItem(0).getCount());
        slots.setItem(0, new ItemStack(Items.COBBLESTONE, 1000));
        owner.getInventory().setItem(5, new ItemStack(Items.COBBLESTONE, 64));
        var more = everything(helper, chest, owner, menu);
        menu.clicked(54 + 27 + 5, 0, ClickType.QUICK_MOVE, owner);
        helper.assertTrue(slots.getItem(0).getCount() == 1024 && owner.getInventory().getItem(5).isEmpty() && slots.countItem(Items.COBBLESTONE) == 1064, "A full slot took " + slots.getItem(0).getCount());
        helper.assertTrue(more.equals(everything(helper, chest, owner, menu)), "Shift-clicking into a nearly full slot changed the counts");

        // A double click gathers into the hand, to one stack and no more.
        menu.setCarried(slots.removeItem(0, 10));
        // The game gathers on a double click over an empty slot, from slots that fit in the hand with what is there:
        // the 40 of the second slot come, and the slot with a thousand is left alone.
        menu.clicked(40, 0, ClickType.PICKUP_ALL, owner);
        helper.assertTrue(menu.getCarried().getCount() == 50 && slots.getItem(0).getCount() == 1014 && slots.getItem(1).isEmpty(), "A double click left " + menu.getCarried().getCount() + " in hand");
        helper.assertTrue(more.equals(everything(helper, chest, owner, menu)), "A double click changed the counts");
        ordinary(helper, owner, menu, "A double click");
        helper.assertTrue(!menu.canDragTo(menu.slots.get(0)) && menu.canDragTo(menu.slots.get(40)), "Dragging over a slot that holds more than a stack is allowed");
        menu.removed(owner);
        slots.clearContent();
        chest.upgrades().clearContent();
        tidy(helper);
        helper.succeed();
    }

    /** The upgrade slot: who may put one in, one for another, and never out while a slot holds more than is left room for. */
    @GameTest(template = "test_empty")
    public static void anUpgradeStaysWhileASlotHoldsMoreThanTheSmallerSizeAllows(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Owner", 0, 3);
        var chest = place(helper, owner, AT, ChestRole.STORAGE, 0);
        var slots = chest.inside();
        RoleChestMenu menu = (RoleChestMenu) chest.createMenu(4, owner.getInventory(), owner);
        int at = RoleChestMenu.UPGRADE;
        IItemHandler pipes = level.getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(AT), null);
        // A tier the player has not researched does not go in, by click or by shift-click.
        menu.setCarried(new ItemStack(ModItems.stackUpgrade(4)));
        menu.clicked(at, 0, ClickType.PICKUP, owner);
        helper.assertTrue(chest.upgrade().isEmpty() && menu.getCarried().is(ModItems.stackUpgrade(4)), "An upgrade without its research went in");
        owner.getInventory().setItem(9, menu.getCarried());
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(54, 0, ClickType.QUICK_MOVE, owner);
        // It is an item like any other to this player, so it goes among the chest's things.
        helper.assertTrue(chest.upgrade().isEmpty() && slots.getItem(0).is(ModItems.stackUpgrade(4)) && chest.stacks() == 1, "A shift-click put in an upgrade without its research");
        slots.clearContent();
        owner.getInventory().clearContent();
        // Anything else does not go in either.
        menu.setCarried(new ItemStack(Items.DIAMOND));
        menu.clicked(at, 0, ClickType.PICKUP, owner);
        helper.assertTrue(chest.upgrade().isEmpty() && menu.getCarried().is(Items.DIAMOND), "A diamond went into the upgrade slot");
        // Two in hand: one goes in.
        menu.setCarried(new ItemStack(ModItems.stackUpgrade(2), 2));
        menu.clicked(at, 0, ClickType.PICKUP, owner);
        helper.assertTrue(chest.upgrade().is(ModItems.stackUpgrade(2)) && chest.upgrade().getCount() == 1 && menu.getCarried().getCount() == 1 && chest.stacks() == 4, "The slot took " + chest.upgrade());
        owner.getInventory().setItem(9, menu.getCarried());
        menu.setCarried(ItemStack.EMPTY);
        helper.assertTrue(pipes.getSlots() == 54, "The upgrade slot shows to pipes");
        // 200 cobblestone in a slot: more than tier I holds (128) and more than a chest without an upgrade (64).
        helper.assertTrue(pipes.insertItem(0, new ItemStack(Items.COBBLESTONE, 64), false).isEmpty() && pipes.insertItem(0, new ItemStack(Items.COBBLESTONE, 64), false).isEmpty()
                && pipes.insertItem(0, new ItemStack(Items.COBBLESTONE, 64), false).isEmpty() && pipes.insertItem(0, new ItemStack(Items.COBBLESTONE, 8), false).isEmpty(), "200 did not go in");
        owner.getInventory().setItem(10, new ItemStack(ModItems.stackUpgrade(1)));
        owner.getInventory().setItem(12, new ItemStack(ModItems.stackUpgrade(3)));
        var before = everything(helper, chest, owner, menu);
        menu.clicked(at, 0, ClickType.PICKUP, owner);
        helper.assertTrue(menu.getCarried().isEmpty() && chest.stacks() == 4, "The upgrade came out from under 200 in a slot");
        menu.clicked(at, 0, ClickType.QUICK_MOVE, owner);
        helper.assertTrue(chest.stacks() == 4 && !menu.upgradeFree(), "A shift-click took the upgrade out from under 200 in a slot");
        // Tier I for tier II: refused, it holds 128. Tier III for tier II: fine.
        menu.setCarried(owner.getInventory().removeItemNoUpdate(10));
        menu.clicked(at, 0, ClickType.PICKUP, owner);
        helper.assertTrue(chest.upgrade().is(ModItems.stackUpgrade(2)) && menu.getCarried().is(ModItems.stackUpgrade(1)), "A smaller upgrade replaced the one that holds 200");
        owner.getInventory().setItem(10, menu.getCarried());
        menu.setCarried(owner.getInventory().removeItemNoUpdate(12));
        menu.clicked(at, 0, ClickType.PICKUP, owner);
        helper.assertTrue(chest.upgrade().is(ModItems.stackUpgrade(3)) && menu.getCarried().is(ModItems.stackUpgrade(2)) && chest.stacks() == 8, "A larger upgrade did not replace the smaller");
        owner.getInventory().setItem(11, menu.getCarried());
        menu.setCarried(ItemStack.EMPTY);
        helper.assertTrue(before.equals(everything(helper, chest, owner, menu)) && slots.getItem(0).getCount() == 200, "The upgrade clicks changed what there is");
        // Down to 128: tier I may come in. Down to 64: the upgrade may come out, and the slot takes no more than 64 then.
        slots.removeItem(0, 64);
        slots.removeItem(0, 8);
        menu.setCarried(owner.getInventory().removeItemNoUpdate(10));
        menu.clicked(at, 0, ClickType.PICKUP, owner);
        helper.assertTrue(chest.upgrade().is(ModItems.stackUpgrade(1)) && chest.stacks() == 2, "Tier I did not replace tier III over 128 in a slot");
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(at, 0, ClickType.PICKUP, owner);
        helper.assertTrue(chest.stacks() == 2 && menu.getCarried().isEmpty(), "The upgrade came out from under 128");
        slots.removeItem(0, 64);
        menu.clicked(at, 0, ClickType.PICKUP, owner);
        helper.assertTrue(chest.upgrade().isEmpty() && chest.stacks() == 1 && menu.getCarried().is(ModItems.stackUpgrade(1)), "The upgrade did not come out over 64");
        helper.assertTrue(pipes.insertItem(0, new ItemStack(Items.COBBLESTONE, 5), false).getCount() == 5 && pipes.getSlotLimit(0) == 64, "Without the upgrade a full slot took more");
        // A shift-click on an upgrade in the player's slots puts it in.
        menu.setCarried(ItemStack.EMPTY);
        owner.getInventory().clearContent();
        owner.getInventory().setItem(9, new ItemStack(ModItems.stackUpgrade(3), 2));
        menu.clicked(54, 0, ClickType.QUICK_MOVE, owner);
        helper.assertTrue(chest.upgrade().is(ModItems.stackUpgrade(3)) && owner.getInventory().getItem(9).getCount() == 1, "A shift-click did not put the upgrade in");
        menu.removed(owner);
        slots.clearContent();
        chest.upgrades().clearContent();
        tidy(helper);
        helper.succeed();
    }

    // ------------------------------------------------------------------ sorting, the comparator and the count of room

    @GameTest(template = "test_empty")
    public static void sortingAComparatorAndTheCountOfRoomUseWhatASlotReallyHolds(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Owner", 0, 4);
        var chest = place(helper, owner, AT, ChestRole.STORAGE, 2);
        var slots = chest.inside();
        var pos = helper.absolutePos(AT);
        var state = level.getBlockState(pos);
        // Tier II: 256 in a slot. 27 slots are open.
        slots.setItem(0, new ItemStack(Items.COBBLESTONE, 100));
        slots.setItem(5, new ItemStack(Items.COBBLESTONE, 60));
        slots.setItem(9, new ItemStack(Items.COBBLESTONE, 256));
        slots.setItem(20, new ItemStack(Items.DIRT, 3));
        slots.setItem(22, new ItemStack(Items.COBBLESTONE, 250));
        slots.setItem(26, new ItemStack(Items.ENDER_PEARL, 70));
        slots.setItem(25, new ItemStack(Items.ENDER_PEARL, 10));
        var before = counts(held(slots));
        ItemAccess access = ItemAccess.at(level, pos);
        for (ChestSort sort : ChestSort.values()) {
            helper.assertTrue(ChestSorter.sort(level, pos, access, sort), "The sort by " + sort + " was refused");
            helper.assertTrue(before.equals(counts(held(slots))), "By " + sort + ": was " + before + " and is " + counts(held(slots)));
            // 666 cobblestone are two slots of 256 and one of 154; 80 pearls are one slot of 64 and one of 16.
            List<Integer> stone = new ArrayList<>();
            List<Integer> pearls = new ArrayList<>();
            int used = 0;
            for (int slot = 0; slot < 54; slot++) {
                ItemStack stack = slots.getItem(slot);
                if (stack.is(Items.COBBLESTONE)) {
                    stone.add(stack.getCount());
                } else if (stack.is(Items.ENDER_PEARL)) {
                    pearls.add(stack.getCount());
                }
                used += stack.isEmpty() ? 0 : 1;
                helper.assertTrue(stack.isEmpty() || slot < 6, "By " + sort + ": slot " + slot + " holds " + stack);
            }
            helper.assertTrue(stone.equals(List.of(256, 256, 154)) && pearls.equals(List.of(64, 16)) && used == 6 && slots.countItem(Items.DIRT) == 3, "By " + sort + ": cobblestone in " + stone + ", pearls in " + pearls);
        }
        helper.assertTrue(dropped(helper).isEmpty(), "A sort dropped " + dropped(helper));

        // The count of room, as the wrights' planner reads it: what is left in the slots that hold the kind, and every empty slot whole.
        var tag = StorageLedger.get(level.getServer()).tag(GlobalPos.of(level.dimension(), pos));
        helper.assertTrue(tag != null, "The chest has no tag");
        StorageIndex.look(level.getServer(), StorageLedger.get(level.getServer()), tag.pos());
        var entry = StorageIndex.of(tag.pos());
        helper.assertTrue(entry.count(Items.COBBLESTONE) == 666 && entry.room(Items.COBBLESTONE) == (256 - 154) + 21 * 256L, "Room for cobblestone is " + entry.room(Items.COBBLESTONE));
        helper.assertTrue(entry.room(Items.ENDER_PEARL) == (64 - 16) + 21 * 64L && entry.room(Items.IRON_SWORD) == 21 * 4L, "Room for pearls is " + entry.room(Items.ENDER_PEARL) + " and for swords " + entry.room(Items.IRON_SWORD));

        // The comparator: full is every open slot at what it holds with the upgrade.
        slots.clearContent();
        for (int slot = 0; slot < 27; slot++) {
            slots.setItem(slot, new ItemStack(Items.STONE, 128));
        }
        helper.assertTrue(state.getAnalogOutputSignal(level, pos) == 8, "27 slots half full give " + state.getAnalogOutputSignal(level, pos));
        for (int slot = 0; slot < 27; slot++) {
            slots.setItem(slot, new ItemStack(Items.STONE, 256));
        }
        helper.assertTrue(state.getAnalogOutputSignal(level, pos) == 15, "27 full slots give " + state.getAnalogOutputSignal(level, pos));
        slots.clearContent();
        slots.setItem(0, new ItemStack(Items.STONE, 1));
        helper.assertTrue(state.getAnalogOutputSignal(level, pos) == 1, "One item gives " + state.getAnalogOutputSignal(level, pos));
        slots.clearContent();
        chest.upgrades().clearContent();
        tidy(helper);
        helper.succeed();
    }

    // ------------------------------------------------------------------ hoppers and wrights

    @GameTest(template = "test_empty", timeoutTicks = 500)
    public static void aHopperFillsASlotPastOneStackAndAHopperBelowTakesItOutAgain(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Owner", 0, 1);
        // Tier I, 27 open slots: 26 full of dirt at 128 each, one with 100 cobblestone. Room for 28 more cobblestone.
        var chest = place(helper, owner, AT.above(), ChestRole.STORAGE, 1);
        for (int slot = 0; slot < 26; slot++) {
            chest.inside().setItem(slot, new ItemStack(Items.DIRT, 128));
        }
        chest.inside().setItem(26, new ItemStack(Items.COBBLESTONE, 100));
        level.setBlockAndUpdate(helper.absolutePos(AT.above(2)), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        Container above = (Container) level.getBlockEntity(helper.absolutePos(AT.above(2)));
        above.setItem(0, new ItemStack(Items.COBBLESTONE, 40));
        // A second chest with 100 gold in one slot, and a hopper under it.
        var full = place(helper, owner, AT.east(2).above(), ChestRole.STORAGE, 1);
        full.inside().setItem(3, new ItemStack(Items.GOLD_INGOT, 100));
        level.setBlockAndUpdate(helper.absolutePos(AT.east(2)), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        Container below = (Container) level.getBlockEntity(helper.absolutePos(AT.east(2)));
        helper.runAfterDelay(450, () -> {
            helper.assertTrue(chest.inside().getItem(26).getCount() == 128 && above.countItem(Items.COBBLESTONE) == 12,
                    "The hopper filled the slot to " + chest.inside().getItem(26).getCount() + " and kept " + above.countItem(Items.COBBLESTONE) + " of 40");
            helper.assertTrue(chest.inside().countItem(Items.DIRT) == 26 * 128, "The dirt changed");
            // One item for each eight ticks: about half of the 100 by now, and every one of them is in the hopper or still in the chest.
            int taken = below.countItem(Items.GOLD_INGOT);
            helper.assertTrue(taken >= 40 && taken + full.inside().countItem(Items.GOLD_INGOT) == 100 && full.inside().getItem(3).getCount() == 100 - taken,
                    "The hopper below took " + taken + " of 100 gold and the chest holds " + full.inside().countItem(Items.GOLD_INGOT));
            for (int slot = 0; slot < below.getContainerSize(); slot++) {
                helper.assertTrue(below.getItem(slot).getCount() <= 64, "The hopper holds " + below.getItem(slot));
            }
            chest.inside().clearContent();
            chest.upgrades().clearContent();
            full.inside().clearContent();
            full.upgrades().clearContent();
            above.clearContent();
            below.clearContent();
            tidy(helper);
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void wrightsFillSlotsToWhatTheyHoldAndTakeFromSlotsThatHoldMore(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Owner", 0, 2);
        var port = WrightsGameTestsStorage.port(helper, owner);
        port.setSwarm(port.swarm().addUnit().addUnit());
        port.energyStorage().loadAmount(4000);
        // A Dump Chest with tier II and 400 cobblestone in two slots: wrights take from slots that hold more than a stack.
        var dump = place(helper, owner, new BlockPos(2, 1, 0), ChestRole.DUMP, 2);
        dump.inside().setItem(0, new ItemStack(Items.COBBLESTONE, 250));
        dump.inside().setItem(1, new ItemStack(Items.COBBLESTONE, 150));
        // A Storage Chest with tier I and 27 open slots: 25 full of dirt, one with 100 cobblestone, one empty. Room for 28 + 128.
        var store = place(helper, owner, new BlockPos(0, 1, 2), ChestRole.STORAGE, 1);
        for (int slot = 0; slot < 25; slot++) {
            store.inside().setItem(slot, new ItemStack(Items.DIRT, 128));
        }
        store.inside().setItem(25, new ItemStack(Items.COBBLESTONE, 100));
        var home = GlobalPos.of(level.dimension(), port.getBlockPos());
        helper.succeedWhen(() -> {
            boolean idle = StorageLedger.get(level.getServer()).trips().stream().noneMatch(trip -> trip.port().equals(home));
            int stored = store.inside().countItem(Items.COBBLESTONE);
            helper.assertTrue(stored == 256 && idle, "The chest holds " + stored + " cobblestone or a wright is still out");
            helper.assertTrue(dump.inside().countItem(Items.COBBLESTONE) == 244, "500 cobblestone became 256 in the chest and " + dump.inside().countItem(Items.COBBLESTONE) + " in the dump chest");
            helper.assertTrue(store.inside().getItem(25).getCount() == 128 && store.inside().getItem(26).getCount() == 128 && store.inside().countItem(Items.DIRT) == 25 * 128,
                    "The slots hold " + store.inside().getItem(25).getCount() + " and " + store.inside().getItem(26).getCount());
            for (int slot = 27; slot < 54; slot++) {
                helper.assertTrue(store.inside().getItem(slot).isEmpty(), "Something went into a locked row");
            }
            dump.inside().clearContent();
            dump.upgrades().clearContent();
            store.inside().clearContent();
            store.upgrades().clearContent();
            tidy(helper);
        });
    }

    /**
     * A click with a mouse that moves a little is a drag to the game. The upgrade slot is never part of one, so
     * that such a click stays an ordinary click, which lays the upgrade in, swaps it and takes it out.
     */
    @GameTest(template = "test_empty")
    public static void theUpgradeSlotIsNeverPartOfADragSoThatEveryClickOnItCounts(GameTestHelper helper) {
        ServerPlayer owner = player(helper, "Clicker", 3, 4);
        RoleChestBlockEntity chest = place(helper, owner, AT, ChestRole.STORAGE, 0);
        RoleChestMenu menu = (RoleChestMenu) chest.createMenu(3, owner.getInventory(), owner);
        var slot = menu.slots.get(RoleChestMenu.UPGRADE);
        helper.assertTrue(!menu.canDragTo(slot), "The upgrade slot can be part of a drag");
        helper.assertTrue(menu.canDragTo(menu.slots.get(0)) && menu.canDragTo(menu.slots.get(60)), "An ordinary slot cannot be dragged over");
        // A click, left or right, lays one upgrade in.
        for (int button = 0; button < 2; button++) {
            menu.setCarried(new ItemStack(com.wrights.item.ModItems.stackUpgrade(1)));
            menu.clicked(RoleChestMenu.UPGRADE, button, ClickType.PICKUP, owner);
            helper.assertTrue(slot.getItem().is(com.wrights.item.ModItems.stackUpgrade(1)) && menu.getCarried().isEmpty(), "Button " + button + " laid in " + slot.getItem() + ", in hand " + menu.getCarried());
            // A better one over it: they change places.
            menu.setCarried(new ItemStack(com.wrights.item.ModItems.stackUpgrade(3)));
            menu.clicked(RoleChestMenu.UPGRADE, button, ClickType.PICKUP, owner);
            helper.assertTrue(slot.getItem().is(com.wrights.item.ModItems.stackUpgrade(3)) && menu.getCarried().is(com.wrights.item.ModItems.stackUpgrade(1)), "Swapped to " + slot.getItem() + ", in hand " + menu.getCarried());
            menu.setCarried(ItemStack.EMPTY);
            // And out again with an empty hand.
            menu.clicked(RoleChestMenu.UPGRADE, button, ClickType.PICKUP, owner);
            helper.assertTrue(!slot.hasItem() && menu.getCarried().is(com.wrights.item.ModItems.stackUpgrade(3)) && menu.getCarried().getCount() == 1, "Taken out: " + menu.getCarried());
        }
        // A double click, a number key and a throw key do nothing to it and lose nothing.
        menu.setCarried(ItemStack.EMPTY);
        chest.upgrades().setItem(0, new ItemStack(com.wrights.item.ModItems.stackUpgrade(2)));
        for (ClickType type : new ClickType[] {ClickType.PICKUP_ALL, ClickType.SWAP, ClickType.THROW}) {
            menu.clicked(RoleChestMenu.UPGRADE, 0, type, owner);
            helper.assertTrue(slot.getItem().is(com.wrights.item.ModItems.stackUpgrade(2)) && slot.getItem().getCount() == 1 && menu.getCarried().isEmpty(), type + " changed the slot to " + slot.getItem());
        }
        chest.upgrades().clearContent();
        tidy(helper);
        helper.succeed();
    }
}
