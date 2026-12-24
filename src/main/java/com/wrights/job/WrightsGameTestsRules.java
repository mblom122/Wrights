package com.wrights.job;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestFilter.Rule;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestSort;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.ItemAccess;
import com.wrights.logistics.StorageBoards;
import com.wrights.logistics.StorageEdits;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageNets.Outcome;
import com.wrights.network.StoragePayloads;
import com.wrights.network.StoragePayloads.RuleEdit;
import com.wrights.network.StoragePayloads.SortAsk;

/** Filters made of ordered Take and Not rules, and sorting the contents of a chest. Uses live Minecraft registries. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsRules {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation GOLD = ResourceLocation.parse("minecraft:gold_ingot");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final ResourceLocation INGOTS = ResourceLocation.parse("c:ingots");
    // The port stands at 0, 1, 0.
    private static final BlockPos FIRST = new BlockPos(2, 1, 0);
    private static final BlockPos SECOND = new BlockPos(0, 1, 2);
    private static final BlockPos THIRD = new BlockPos(2, 1, 2);
    private static final BlockPos FOURTH = new BlockPos(1, 1, 2);

    private WrightsGameTestsRules() {
    }

    private static GlobalPos at(GameTestHelper helper, BlockPos relative) {
        return GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(relative));
    }

    private static WrightportBlockEntity crewedPort(GameTestHelper helper, ServerPlayer owner) {
        var port = WrightsGameTestsStorage.port(helper, owner);
        port.setSwarm(port.swarm().addUnit().addUnit());
        port.energyStorage().loadAmount(1000);
        return port;
    }

    private static Container tagged(GameTestHelper helper, ServerPlayer owner, BlockPos relative, ChestRole role, ChestFilter filter, ItemStack... stacks) {
        var barrel = WrightsGameTestsStorage.barrel(helper, relative, stacks);
        var outcome = StorageNets.tag(owner, helper.getLevel(), helper.absolutePos(relative), role, filter);
        helper.assertTrue(outcome.ok(), "Could not tag " + relative + " as " + role + ": " + outcome.outcome());
        return barrel;
    }

    private static boolean idle(GameTestHelper helper, WrightportBlockEntity port) {
        var home = GlobalPos.of(helper.getLevel().dimension(), port.getBlockPos());
        return StorageLedger.get(helper.getLevel().getServer()).trips().stream().noneMatch(trip -> trip.port().equals(home));
    }

    private static List<Rule> rules(GameTestHelper helper, BlockPos relative) {
        return StorageLedger.get(helper.getLevel().getServer()).tag(at(helper, relative)).filter().rules();
    }

    // ------------------------------------------------------------------ hauling by rules

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void allIngotsButNotGoldTakesIronAndCopperAndLeavesTheGold(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Smith");
        var port = crewedPort(helper, owner);
        var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.IRON_INGOT, 5), new ItemStack(Items.COPPER_INGOT, 4),
                new ItemStack(Items.GOLD_INGOT, 3), new ItemStack(Items.DIRT, 2));
        var metals = tagged(helper, owner, SECOND, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.not(GOLD), Rule.takeTag(INGOTS))));
        helper.succeedWhen(() -> {
            helper.assertTrue(metals.countItem(Items.IRON_INGOT) == 5 && metals.countItem(Items.COPPER_INGOT) == 4 && idle(helper, port),
                    "The metals chest holds " + metals.countItem(Items.IRON_INGOT) + " iron and " + metals.countItem(Items.COPPER_INGOT) + " copper");
            helper.assertTrue(metals.countItem(Items.GOLD_INGOT) == 0 && metals.countItem(Items.DIRT) == 0, "Gold or dirt went into the metals chest");
            helper.assertTrue(dump.countItem(Items.GOLD_INGOT) == 3 && dump.countItem(Items.DIRT) == 2, "What no chest takes did not stay in the dump chest");
            // The page says what waits for a chest that takes it.
            var view = StorageBoards.view(owner, java.util.Optional.of(GlobalPos.of(helper.getLevel().dimension(), port.getBlockPos())), false, 0);
            helper.assertTrue(view.noRoom().stream().anyMatch(stuck -> stuck.item().equals(GOLD) && stuck.count() == 3), "The page does not say that the gold has no room: " + view.noRoom());
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void theGoldRuleBelowTheIngotsRuleIsNeverReachedAndGoldGoesIn(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Smith");
        var port = crewedPort(helper, owner);
        var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.IRON_INGOT, 5), new ItemStack(Items.GOLD_INGOT, 3));
        var metals = tagged(helper, owner, SECOND, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.takeTag(INGOTS), Rule.not(GOLD))));
        helper.succeedWhen(() -> helper.assertTrue(metals.countItem(Items.IRON_INGOT) == 5 && metals.countItem(Items.GOLD_INGOT) == 3 && dump.isEmpty() && idle(helper, port),
                "The first rule did not decide: " + metals.countItem(Items.IRON_INGOT) + " iron, " + metals.countItem(Items.GOLD_INGOT) + " gold"));
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void theChestThatNamesTheItemComesBeforeTheTagThenNotOnlyThenAny(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Smith");
        var port = crewedPort(helper, owner);
        var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.GOLD_INGOT, 3), new ItemStack(Items.IRON_INGOT, 2), new ItemStack(Items.DIRT, 1));
        // The chest that takes everything has the highest priority of the three, and still comes last.
        var any = tagged(helper, owner, SECOND, ChestRole.STORAGE, ChestFilter.any());
        StorageNets.setPriority(owner, helper.getLevel(), helper.absolutePos(SECOND), 9, false);
        var ingots = tagged(helper, owner, THIRD, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.takeTag(INGOTS))));
        StorageNets.setPriority(owner, helper.getLevel(), helper.absolutePos(THIRD), 5, false);
        var gold = tagged(helper, owner, FOURTH, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.take(GOLD))));
        helper.succeedWhen(() -> {
            helper.assertTrue(dump.isEmpty() && idle(helper, port), "The dump chest still holds items or a wright is still out");
            helper.assertTrue(gold.countItem(Items.GOLD_INGOT) == 3 && ingots.countItem(Items.IRON_INGOT) == 2 && any.countItem(Items.DIRT) == 1,
                    "Gold " + gold.countItem(Items.GOLD_INGOT) + " in its own chest, iron " + ingots.countItem(Items.IRON_INGOT) + " with the ingots, dirt "
                            + any.countItem(Items.DIRT) + " in the chest for anything");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aChestWithOnlyNotRulesTakesEverythingElse(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Smith");
        var port = crewedPort(helper, owner);
        var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.GOLD_INGOT, 3), new ItemStack(Items.DIRT, 4), new ItemStack(Items.COAL, 2));
        var rest = tagged(helper, owner, SECOND, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.not(GOLD))));
        var empty = tagged(helper, owner, THIRD, ChestRole.STORAGE, ChestFilter.rules(List.of()));
        helper.succeedWhen(() -> {
            helper.assertTrue(rest.countItem(Items.DIRT) == 4 && rest.countItem(Items.COAL) == 2 && idle(helper, port), "The chest holds " + rest.countItem(Items.DIRT) + " dirt");
            helper.assertTrue(rest.countItem(Items.GOLD_INGOT) == 0 && dump.countItem(Items.GOLD_INGOT) == 3, "The gold did not stay");
            helper.assertTrue(empty.isEmpty(), "A chest with no rules took something");
        });
    }

    // ------------------------------------------------------------------ changing the rules

    @GameTest(template = "test_empty")
    public static void theOwnerChangesTheRulesOneAtATimeAndNobodyElseDoes(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Ruler");
        var visitor = WrightsGameTestsStorage.player(helper, "Guest");
        var watcher = WrightsGameTestsStorage.player(helper, "Ghost");
        watcher.setGameMode(GameType.SPECTATOR);
        WrightsGameTestsStorage.port(helper, owner);
        tagged(helper, owner, FIRST, ChestRole.STORAGE, ChestFilter.rules(List.of()));
        GlobalPos pos = at(helper, FIRST);

        helper.assertTrue(StorageBoards.rule(owner, RuleEdit.add(pos, Rule.take(IRON))).ok() && StorageBoards.rule(owner, RuleEdit.add(pos, Rule.take(COAL))).ok(), "Rules were not added");
        helper.assertTrue(rules(helper, FIRST).equals(List.of(Rule.take(IRON), Rule.take(COAL))), "New rules do not go to the bottom: " + rules(helper, FIRST));
        helper.assertTrue(StorageBoards.rule(owner, RuleEdit.notThis(pos, GOLD)).ok() && rules(helper, FIRST).equals(List.of(Rule.not(GOLD), Rule.take(IRON), Rule.take(COAL))),
                "Not this does not go to the top: " + rules(helper, FIRST));
        helper.assertTrue(StorageBoards.rule(owner, RuleEdit.toTag(pos, 1, INGOTS)).ok() && rules(helper, FIRST).equals(List.of(Rule.not(GOLD), Rule.takeTag(INGOTS), Rule.take(COAL))),
                "The iron rule did not become the ingots tag: " + rules(helper, FIRST));
        helper.assertTrue(StorageBoards.rule(owner, RuleEdit.move(pos, 2, 0)).ok() && rules(helper, FIRST).equals(List.of(Rule.take(COAL), Rule.not(GOLD), Rule.takeTag(INGOTS))),
                "The coal rule did not move to the top: " + rules(helper, FIRST));
        helper.assertTrue(StorageBoards.rule(owner, RuleEdit.flip(pos, 0)).ok() && rules(helper, FIRST).equals(List.of(Rule.not(COAL), Rule.not(GOLD), Rule.takeTag(INGOTS))),
                "The coal rule did not flip: " + rules(helper, FIRST));
        List<Rule> set = rules(helper, FIRST);

        for (RuleEdit ask : List.of(RuleEdit.add(pos, Rule.take(GOLD)), RuleEdit.notThis(pos, IRON), RuleEdit.remove(pos, 0), RuleEdit.flip(pos, 1), RuleEdit.move(pos, 0, 2),
                RuleEdit.toTag(pos, 0, INGOTS))) {
            helper.assertTrue(StorageBoards.rule(visitor, ask).outcome() == Outcome.NOT_YOURS, "Another player changed the rules with " + ask);
            helper.assertTrue(StorageBoards.rule(watcher, ask).outcome() == Outcome.LOOK_ONLY, "A spectator changed the rules with " + ask);
        }
        // What does not exist makes no rule, and a place outside the list is no rule.
        for (RuleEdit ask : List.of(RuleEdit.add(pos, Rule.take(ResourceLocation.parse("wrights:no_such_item"))), RuleEdit.add(pos, Rule.takeTag(ResourceLocation.parse("wrights:no_such_tag"))),
                RuleEdit.notThis(pos, ResourceLocation.parse("wrights:no_such_item")), RuleEdit.toTag(pos, 0, ResourceLocation.parse("wrights:no_such_tag")), RuleEdit.remove(pos, 7),
                RuleEdit.flip(pos, -1), RuleEdit.move(pos, 0, 9), new RuleEdit(pos, 42, 0, 0, java.util.Optional.empty()))) {
            helper.assertTrue(!StorageBoards.rule(owner, ask).ok(), "The server took " + ask);
        }
        helper.assertTrue(rules(helper, FIRST).equals(set), "After the refused changes the rules are " + rules(helper, FIRST));

        // The older ways in keep the Not rules: a click in the grid, and naming the mode again.
        helper.assertTrue(StorageBoards.toggle(owner, new StoragePayloads.PageToggle(pos, IRON)).ok() && rules(helper, FIRST).equals(
                List.of(Rule.not(COAL), Rule.not(GOLD), Rule.takeTag(INGOTS), Rule.take(IRON))), "A click in the grid gave " + rules(helper, FIRST));
        helper.assertTrue(StorageBoards.toggle(owner, new StoragePayloads.PageToggle(pos, COAL)).ok() && rules(helper, FIRST).equals(
                List.of(Rule.not(GOLD), Rule.takeTag(INGOTS), Rule.take(IRON))), "A click on an item with a rule gave " + rules(helper, FIRST));
        owner.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(com.wrights.item.ModItems.CONTROLLER.get()));
        owner.moveTo(pos.pos().getCenter().add(0, 1, 0));
        var again = StorageEdits.setFilter(owner, new StoragePayloads.SetFilter(pos.pos(), ChestFilter.Mode.PICK, List.of(COAL), List.of()));
        helper.assertTrue(again.ok(), "Naming the mode again was refused: " + again.outcome());
        helper.assertTrue(rules(helper, FIRST).equals(List.of(Rule.not(GOLD), Rule.takeTag(INGOTS), Rule.take(IRON))), "Naming the mode again gave " + rules(helper, FIRST));
        helper.assertTrue(StorageBoards.rule(owner, RuleEdit.remove(pos, 0)).ok() && rules(helper, FIRST).equals(List.of(Rule.takeTag(INGOTS), Rule.take(IRON))), "The rule was not removed");

        // Saved and read back in the same order.
        var ledger = StorageLedger.get(helper.getLevel().getServer());
        var loaded = StorageLedger.load(ledger.save(new net.minecraft.nbt.CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(loaded.tag(pos).filter().rules().equals(rules(helper, FIRST)), "Saved rules came back as " + loaded.tag(pos).filter().rules());
        // A chest that does not pick has no rules to change.
        tagged(helper, owner, SECOND, ChestRole.STORAGE, ChestFilter.any());
        helper.assertTrue(!StorageBoards.rule(owner, RuleEdit.add(at(helper, SECOND), Rule.take(IRON))).ok(), "A chest that takes anything got a rule");
        helper.succeed();
    }

    // ------------------------------------------------------------------ sorting

    /** Everything in a storage, by item and data, counted. */
    private static Map<List<Object>, Integer> counted(ItemAccess access) {
        Map<List<Object>, Integer> counts = new HashMap<>();
        for (int slot = 0; slot < access.slots(); slot++) {
            ItemStack stack = access.stack(slot);
            if (!stack.isEmpty()) {
                counts.merge(List.of(stack.getItem(), stack.getComponentsPatch()), stack.getCount(), Integer::sum);
            }
        }
        return counts;
    }

    private static List<String> laidOut(ItemAccess access) {
        List<String> slots = new ArrayList<>();
        for (int slot = 0; slot < access.slots(); slot++) {
            ItemStack stack = access.stack(slot);
            slots.add(stack.isEmpty() ? "" : stack.getCount() + " " + stack.getItem() + " " + stack.getComponentsPatch());
        }
        return slots;
    }

    private static List<Item> order(ItemAccess access) {
        List<Item> items = new ArrayList<>();
        for (int slot = 0; slot < access.slots(); slot++) {
            if (!access.stack(slot).isEmpty() && (items.isEmpty() || items.getLast() != access.stack(slot).getItem())) {
                items.add(access.stack(slot).getItem());
            }
        }
        return items;
    }

    private static void mess(Container chest) {
        ItemStack worn = new ItemStack(Items.DIAMOND_SWORD);
        worn.setDamageValue(100);
        ItemStack named = new ItemStack(Items.COBBLESTONE, 7);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Zebra stone"));
        chest.setItem(1, new ItemStack(Items.IRON_INGOT, 40));
        chest.setItem(3, new ItemStack(Items.COBBLESTONE, 50));
        chest.setItem(4, new ItemStack(Items.DIAMOND_SWORD));
        chest.setItem(8, new ItemStack(Items.IRON_INGOT, 40));
        chest.setItem(9, new ItemStack(Items.ENDER_PEARL, 9));
        chest.setItem(13, new ItemStack(Items.COBBLESTONE, 60));
        chest.setItem(17, worn);
        chest.setItem(20, new ItemStack(Items.ENDER_PEARL, 12));
        chest.setItem(22, named);
        chest.setItem(26, new ItemStack(Items.APPLE, 3));
    }

    @GameTest(template = "test_empty")
    public static void sortingMergesStacksKeepsEveryItemAndIsTheSameTheSecondTime(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Tidy");
        var visitor = WrightsGameTestsStorage.player(helper, "Guest");
        var watcher = WrightsGameTestsStorage.player(helper, "Ghost");
        watcher.setGameMode(GameType.SPECTATOR);
        WrightsGameTestsStorage.port(helper, owner);
        Container chest = tagged(helper, owner, FIRST, ChestRole.STORAGE, ChestFilter.any());
        mess(chest);
        GlobalPos pos = at(helper, FIRST);
        ItemAccess access = ItemAccess.at(helper.getLevel(), pos.pos());
        var before = counted(access);
        var lay = laidOut(access);

        helper.assertTrue(StorageBoards.sort(visitor, new SortAsk(pos, false)).outcome() == Outcome.NOT_YOURS, "Another player sorted the chest");
        helper.assertTrue(StorageBoards.sort(watcher, new SortAsk(pos, false)).outcome() == Outcome.LOOK_ONLY, "A spectator sorted the chest");
        helper.assertTrue(StorageBoards.sort(visitor, new SortAsk(pos, true)).outcome() == Outcome.NOT_YOURS, "Another player changed the way of sorting");
        helper.assertTrue(laidOut(access).equals(lay), "A refused sort moved something");

        // By type, the way a new tag sorts: the order of the creative menu.
        helper.assertTrue(StorageBoards.sort(owner, new SortAsk(pos, false)).ok(), "The owner could not sort");
        helper.assertTrue(counted(access).equals(before), "Sorting changed what the chest holds: " + counted(access));
        helper.assertTrue(chest.getItem(0).is(Items.COBBLESTONE) && chest.getItem(0).getCount() == 64 && chest.getItem(1).is(Items.COBBLESTONE) && chest.getItem(1).getCount() == 46,
                "The cobblestone was not merged to 64 and 46: " + laidOut(access));
        helper.assertTrue(chest.countItem(Items.IRON_INGOT) == 80 && chest.countItem(Items.ENDER_PEARL) == 21, "Counts changed");
        int used = 0;
        boolean gap = false;
        for (int slot = 0; slot < access.slots(); slot++) {
            gap |= !access.stack(slot).isEmpty() && slot > 0 && access.stack(slot - 1).isEmpty();
            used += access.stack(slot).isEmpty() ? 0 : 1;
        }
        // Cobblestone 64 + 46, the named 7 apart, iron 64 + 16, pearls 16 + 5, two swords apart, apples.
        helper.assertTrue(used == 10 && !gap, "The stacks do not lie from the first slot without gaps: " + laidOut(access));
        var typed = laidOut(access);
        helper.assertTrue(StorageBoards.sort(owner, new SortAsk(pos, false)).ok() && laidOut(access).equals(typed), "A second sort changed the order");
        helper.assertTrue(order(access).indexOf(Items.COBBLESTONE) < order(access).indexOf(Items.DIAMOND_SWORD), "By type: " + order(access));

        // By name.
        helper.assertTrue(StorageBoards.sort(owner, new SortAsk(pos, true)).ok()
                && StorageLedger.get(helper.getLevel().getServer()).tag(pos).label().sort() == ChestSort.NAME, "The way of sorting did not change to name");
        helper.assertTrue(laidOut(access).equals(typed), "Changing the way sorted the chest by itself");
        helper.assertTrue(StorageBoards.sort(owner, new SortAsk(pos, false)).ok() && counted(access).equals(before), "Sorting by name changed what the chest holds");
        // Apple, Cobblestone, Diamond Sword, Ender Pearl, Iron Ingot, and the cobblestone named Zebra stone last.
        helper.assertTrue(order(access).equals(List.of(Items.APPLE, Items.COBBLESTONE, Items.DIAMOND_SWORD, Items.ENDER_PEARL, Items.IRON_INGOT, Items.COBBLESTONE)),
                "By name: " + order(access));
        var byName = laidOut(access);
        helper.assertTrue(StorageBoards.sort(owner, new SortAsk(pos, false)).ok() && laidOut(access).equals(byName), "A second sort by name changed the order");

        // By count: cobblestone 110, iron 80, pearls 21, the named cobblestone 7, apples 3, then the swords.
        helper.assertTrue(StorageBoards.sort(owner, new SortAsk(pos, true)).ok()
                && StorageLedger.get(helper.getLevel().getServer()).tag(pos).label().sort() == ChestSort.COUNT, "The way of sorting did not change to count");
        helper.assertTrue(StorageBoards.sort(owner, new SortAsk(pos, false)).ok() && counted(access).equals(before), "Sorting by count changed what the chest holds");
        helper.assertTrue(order(access).equals(List.of(Items.COBBLESTONE, Items.IRON_INGOT, Items.ENDER_PEARL, Items.COBBLESTONE, Items.APPLE, Items.DIAMOND_SWORD)),
                "By count: " + order(access));
        // The way is kept with the tag, and the third click is by type again.
        var ledger = StorageLedger.get(helper.getLevel().getServer());
        var loaded = StorageLedger.load(ledger.save(new net.minecraft.nbt.CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(loaded.tag(pos).label().sort() == ChestSort.COUNT, "The way of sorting was not saved");
        helper.assertTrue(StorageBoards.sort(owner, new SortAsk(pos, true)).ok() && ledger.tag(pos).label().sort() == ChestSort.TYPE, "The third click is not by type");
        // The worn sword is still worn and the name still on its stack.
        boolean worn = false;
        boolean named = false;
        for (int slot = 0; slot < access.slots(); slot++) {
            worn |= access.stack(slot).is(Items.DIAMOND_SWORD) && access.stack(slot).getDamageValue() == 100;
            named |= access.stack(slot).getCount() == 7 && "Zebra stone".equals(access.stack(slot).getHoverName().getString());
        }
        helper.assertTrue(worn && named, "An item lost its data in sorting");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aDoubleChestIsSortedAsOneChest(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Tidy");
        WrightsGameTestsStorage.port(helper, owner);
        var level = helper.getLevel();
        BlockPos left = WrightsGameTestsLogistics.doubleChest(level, helper.absolutePos(new BlockPos(1, 1, 2)));
        var tagged = StorageNets.tag(owner, level, left.east(), ChestRole.STORAGE, ChestFilter.any());
        helper.assertTrue(tagged.ok(), "Could not tag the double chest");
        GlobalPos pos = tagged.tag().pos();
        ItemAccess access = ItemAccess.at(level, left.east());
        // Part stacks in both halves.
        Container first = (Container) level.getBlockEntity(left);
        Container second = (Container) level.getBlockEntity(left.east());
        first.setItem(5, new ItemStack(Items.IRON_INGOT, 30));
        first.setItem(26, new ItemStack(Items.COBBLESTONE, 20));
        second.setItem(0, new ItemStack(Items.IRON_INGOT, 50));
        second.setItem(13, new ItemStack(Items.COBBLESTONE, 30));
        second.setItem(26, new ItemStack(Items.IRON_INGOT, 1));
        var before = counted(access);
        var sorted = StorageBoards.sort(owner, new SortAsk(pos, false));
        helper.assertTrue(sorted.ok(), "The double chest was not sorted: " + sorted.outcome());
        helper.assertTrue(counted(access).equals(before), "Sorting changed what the double chest holds");
        helper.assertTrue(access.slots() == 54 && access.stack(0).is(Items.COBBLESTONE) && access.stack(0).getCount() == 50 && access.stack(1).getCount() == 64
                && access.stack(2).is(Items.IRON_INGOT) && access.stack(2).getCount() == 17 && access.stack(3).isEmpty(), "The double chest lies as " + laidOut(access).subList(0, 5));
        for (int slot = 3; slot < 54; slot++) {
            helper.assertTrue(access.stack(slot).isEmpty(), "Slot " + slot + " of the double chest still holds " + access.stack(slot));
        }
        var lay = laidOut(access);
        helper.assertTrue(StorageBoards.sort(owner, new SortAsk(pos, false)).ok() && laidOut(access).equals(lay), "A second sort changed the order");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aChestThatIsNotTaggedOrNotThereIsNotSortedAndAFurnaceKeepsItsSlots(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Tidy");
        WrightsGameTestsStorage.port(helper, owner);
        var level = helper.getLevel();
        // No tag: nothing to sort by, and nothing moves.
        Container plain = WrightsGameTestsStorage.barrel(helper, SECOND);
        plain.setItem(5, new ItemStack(Items.DIRT, 3));
        helper.assertTrue(StorageBoards.sort(owner, new SortAsk(at(helper, SECOND), false)).outcome() == Outcome.NO_TAG && plain.getItem(5).getCount() == 3 && plain.getItem(0).isEmpty(),
                "A chest without a tag was sorted");
        // A furnace: what comes out of it must not be laid into the slot for fuel.
        helper.setBlock(THIRD, Blocks.FURNACE);
        Container furnace = (Container) helper.getBlockEntity(THIRD);
        furnace.setItem(0, new ItemStack(Items.COBBLESTONE, 4));
        furnace.setItem(2, new ItemStack(Items.IRON_INGOT, 6));
        helper.assertTrue(StorageNets.tag(owner, level, helper.absolutePos(THIRD), ChestRole.SUPPLY, null).ok(), "Could not tag the furnace");
        var result = StorageBoards.sort(owner, new SortAsk(at(helper, THIRD), false));
        helper.assertTrue(result.outcome() == Outcome.NOT_SORTED, "Sorting a furnace gave " + result.outcome());
        helper.assertTrue(furnace.getItem(0).is(Items.COBBLESTONE) && furnace.getItem(0).getCount() == 4 && furnace.getItem(1).isEmpty() && furnace.getItem(2).is(Items.IRON_INGOT)
                && furnace.getItem(2).getCount() == 6, "The furnace's slots were changed");
        // A tagged chest that was broken since: nothing to sort, and nothing is made.
        Container gone = tagged(helper, owner, FOURTH, ChestRole.STORAGE, ChestFilter.any(), new ItemStack(Items.DIRT, 2));
        helper.assertTrue(gone.countItem(Items.DIRT) == 2, "setup");
        level.removeBlockEntity(helper.absolutePos(FOURTH));
        level.setBlock(helper.absolutePos(FOURTH), Blocks.AIR.defaultBlockState(), 2);
        helper.assertTrue(!StorageBoards.sort(owner, new SortAsk(at(helper, FOURTH), false)).ok(), "A chest that is gone was sorted");
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void sortingWhileAWrightIsOnItsWayLosesNothing(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Tidy");
        var port = crewedPort(helper, owner);
        var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null);
        dump.setItem(20, new ItemStack(Items.COBBLESTONE, 30));
        dump.setItem(3, new ItemStack(Items.DIRT, 12));
        dump.setItem(11, new ItemStack(Items.COBBLESTONE, 20));
        var store = tagged(helper, owner, SECOND, ChestRole.STORAGE, ChestFilter.any());
        store.setItem(9, new ItemStack(Items.COBBLESTONE, 5));
        // Both chests are sorted every tick while the wrights fly between them.
        helper.onEachTick(() -> {
            StorageBoards.sort(owner, new SortAsk(at(helper, FIRST), false));
            StorageBoards.sort(owner, new SortAsk(at(helper, SECOND), false));
        });
        helper.succeedWhen(() -> helper.assertTrue(dump.isEmpty() && idle(helper, port) && store.countItem(Items.COBBLESTONE) == 55 && store.countItem(Items.DIRT) == 12,
                "The store holds " + store.countItem(Items.COBBLESTONE) + " cobblestone and " + store.countItem(Items.DIRT) + " dirt"));
    }
}
