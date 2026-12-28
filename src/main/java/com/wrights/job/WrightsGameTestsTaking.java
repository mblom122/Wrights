package com.wrights.job;

import java.util.List;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.item.ModItems;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestFilter.Rule;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.HaulTrip;
import com.wrights.logistics.SideTag;
import com.wrights.logistics.StorageBoards;
import com.wrights.logistics.StorageEdits;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.network.StoragePayloads;
import com.wrights.network.StoragePayloads.RuleEdit;
import com.wrights.network.StoragePayloads.SideEdit;
import com.wrights.network.StoragePayloads.TakingEdit;
import com.wrights.research.ResearchNode;

/** When and what a rule takes out: right away or from a number on, everything or what is picked, and what stays. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsTaking {
    private static final ResourceLocation INGOT = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation SAND = ResourceLocation.parse("minecraft:sand");
    private static final ResourceLocation DIRT = ResourceLocation.parse("minecraft:dirt");
    // The port stands at 0, 1, 0. Both are inside its 3 by 3 by 3.
    private static final BlockPos STORE = new BlockPos(2, 1, 0);
    private static final BlockPos BLOCK = new BlockPos(0, 1, 2);
    /** The slot of a furnace where what it has made lies. */
    private static final int MADE = 2;

    private WrightsGameTestsTaking() {
    }

    private static ServerPlayer player(GameTestHelper helper, String name) {
        var player = WrightsGameTestsStorage.player(helper, name);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        return player;
    }

    private static WrightportBlockEntity port(GameTestHelper helper, ServerPlayer owner, int wrights) {
        var port = WrightsGameTestsStorage.port(helper, owner);
        var swarm = port.swarm();
        for (int i = 0; i < wrights; i++) {
            swarm = swarm.addUnit();
        }
        port.setSwarm(swarm);
        port.energyStorage().loadAmount(20000);
        return port;
    }

    private static Container chest(GameTestHelper helper, ServerPlayer owner, BlockPos at, ChestRole role, ItemStack... stacks) {
        var barrel = WrightsGameTestsStorage.barrel(helper, at, stacks);
        ok(helper, StorageEdits.setRole(owner, new StoragePayloads.SetRole(helper.absolutePos(at), role)), at + " as " + role);
        return barrel;
    }

    private static Container furnace(GameTestHelper helper, ServerPlayer owner, ChestRole role) {
        var pos = helper.absolutePos(BLOCK);
        helper.getLevel().setBlockAndUpdate(pos, Blocks.FURNACE.defaultBlockState());
        ok(helper, role == ChestRole.MACHINE ? StorageEdits.setRole(owner, new StoragePayloads.SetRole(pos, role)) : StorageEdits.side(owner, SideEdit.add(pos, role, SideTag.bit(Direction.DOWN))), "the rule");
        return (Container) helper.getLevel().getBlockEntity(pos);
    }

    private static void ok(GameTestHelper helper, StorageNets.Result result, String what) {
        helper.assertTrue(result.ok(), what + ": " + result.outcome());
    }

    private static GlobalPos at(GameTestHelper helper, BlockPos relative) {
        return GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(relative));
    }

    private static ChestTag tag(GameTestHelper helper) {
        return StorageLedger.get(helper.getLevel().getServer()).tag(at(helper, BLOCK));
    }

    private static ChestFilter filter(GameTestHelper helper) {
        return tag(helper).tags().getFirst().filter();
    }

    private static List<HaulTrip> trips(GameTestHelper helper, WrightportBlockEntity port) {
        var home = GlobalPos.of(helper.getLevel().dimension(), port.getBlockPos());
        return StorageLedger.get(helper.getLevel().getServer()).trips().stream().filter(trip -> trip.port().equals(home)).toList();
    }

    /** Nothing is lost and nothing doubled: in the block, in the air and in storage there are {@code all}. */
    private static void counted(GameTestHelper helper, WrightportBlockEntity port, Container block, Container store, Item item, int all) {
        int there = block.countItem(item) + store.countItem(item) + trips(helper, port).stream().flatMap(trip -> trip.cargo().stream()).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
        helper.assertTrue(there == all, "There are " + there + " " + item + " and not " + all);
    }

    /** One ingot is enough. It waited for half a minute, or for the eight a Common wright carries. */
    @GameTest(template = "test_empty", timeoutTicks = 500)
    public static void oneIngotIsFetchedRightAway(GameTestHelper helper) {
        var owner = player(helper, "Right away");
        var port = port(helper, owner, 2);
        var store = chest(helper, owner, STORE, ChestRole.STORAGE);
        var furnace = furnace(helper, owner, ChestRole.DUMP);
        furnace.setItem(MADE, new ItemStack(Items.IRON_INGOT));
        helper.onEachTick(() -> counted(helper, port, furnace, store, Items.IRON_INGOT, 1));
        helper.succeedWhen(() -> helper.assertTrue(store.countItem(Items.IRON_INGOT) == 1 && trips(helper, port).isEmpty(), "Not fetched yet"));
    }

    /** What a machine is fed and makes: the ingots come out one by one, and still only one wright is on its way for them. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void oneWrightAtATimeComesForAFew(GameTestHelper helper) {
        var owner = player(helper, "One by one");
        var port = port(helper, owner, 4);
        var store = chest(helper, owner, STORE, ChestRole.STORAGE);
        var furnace = furnace(helper, owner, ChestRole.DUMP);
        int[] made = {0};
        helper.onEachTick(() -> {
            if (made[0] < 8 && helper.getTick() % 15 == 0) {
                made[0]++;
                furnace.setItem(MADE, new ItemStack(Items.IRON_INGOT, furnace.getItem(MADE).getCount() + 1));
            }
            counted(helper, port, furnace, store, Items.IRON_INGOT, made[0]);
            // One that is on its way there. One that flies home with some may be out as well.
            long coming = trips(helper, port).stream().filter(trip -> trip.cargo().isEmpty()).count();
            helper.assertTrue(coming <= 1, coming + " wrights come for " + furnace.getItem(MADE));
        });
        helper.succeedWhen(() -> helper.assertTrue(made[0] == 8 && store.countItem(Items.IRON_INGOT) == 8 && trips(helper, port).isEmpty(), "In storage: " + store.countItem(Items.IRON_INGOT)));
    }

    @GameTest(template = "test_empty", timeoutTicks = 1400)
    public static void aRuleThatWaitsComesWhenItsNumberLiesThere(GameTestHelper helper) {
        var owner = player(helper, "Waits");
        var port = port(helper, owner, 2);
        var store = chest(helper, owner, STORE, ChestRole.STORAGE);
        var furnace = furnace(helper, owner, ChestRole.DUMP);
        ok(helper, StorageBoards.taking(owner, TakingEdit.waits(at(helper, BLOCK), 1, 6)), "waiting for 6");
        furnace.setItem(MADE, new ItemStack(Items.IRON_INGOT, 5));
        helper.startSequence()
                .thenExecuteFor(500, () -> helper.assertTrue(furnace.getItem(MADE).getCount() == 5 && trips(helper, port).isEmpty(), "One came for five"))
                .thenExecute(() -> furnace.setItem(MADE, new ItemStack(Items.IRON_INGOT, 6)))
                .thenWaitUntil(() -> helper.assertTrue(store.countItem(Items.IRON_INGOT) == 6 && trips(helper, port).isEmpty(), "The six are not fetched yet"))
                .thenSucceed();
    }

    /** Fewer than the number do not lie there for ever: a minute after the last one came they are fetched too. */
    @GameTest(template = "test_empty", timeoutTicks = 2600)
    public static void whatIsLeftOverIsFetchedAfterAMinute(GameTestHelper helper) {
        var owner = player(helper, "Left over");
        var port = port(helper, owner, 1);
        var store = chest(helper, owner, STORE, ChestRole.STORAGE);
        var furnace = furnace(helper, owner, ChestRole.DUMP);
        ok(helper, StorageBoards.taking(owner, TakingEdit.waits(at(helper, BLOCK), 1, 64)), "waiting for a stack");
        furnace.setItem(MADE, new ItemStack(Items.IRON_INGOT, 5));
        helper.startSequence()
                .thenExecuteFor(1000, () -> helper.assertTrue(furnace.getItem(MADE).getCount() == 5 && trips(helper, port).isEmpty(), "Fetched too soon"))
                .thenWaitUntil(() -> helper.assertTrue(store.countItem(Items.IRON_INGOT) == 5 && trips(helper, port).isEmpty(), "The rest is not fetched yet"))
                .thenSucceed();
    }

    /** Run machine takes out what it makes by the same choice. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void whatAMachineMakesMayWaitToo(GameTestHelper helper) {
        var owner = player(helper, "Machine");
        var port = port(helper, owner, 2);
        com.wrights.research.ResearchLedger.get(helper.getLevel().getServer()).finish(owner.getUUID(), ResearchNode.MACHINE_FEEDING);
        var store = chest(helper, owner, STORE, ChestRole.STORAGE);
        var furnace = furnace(helper, owner, ChestRole.MACHINE);
        ok(helper, StorageBoards.taking(owner, TakingEdit.waits(at(helper, BLOCK), 0, 4)), "waiting for 4");
        furnace.setItem(MADE, new ItemStack(Items.IRON_INGOT, 3));
        helper.startSequence()
                .thenExecuteFor(400, () -> helper.assertTrue(furnace.getItem(MADE).getCount() == 3, "One came for three"))
                .thenExecute(() -> ok(helper, StorageBoards.taking(owner, TakingEdit.waits(at(helper, BLOCK), 0, 1)), "right away"))
                .thenWaitUntil(() -> helper.assertTrue(store.countItem(Items.IRON_INGOT) == 3 && trips(helper, port).isEmpty(), "Not fetched yet"))
                .thenSucceed();
    }

    /** A whole chest: first only the picks, less what stays, then everything but what is never taken. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aWholeChestGivesThePicksOrEverything(GameTestHelper helper) {
        var owner = player(helper, "Whole");
        var port = port(helper, owner, 2);
        var store = chest(helper, owner, STORE, ChestRole.STORAGE);
        var at = at(helper, BLOCK);
        var barrel = WrightsGameTestsStorage.barrel(helper, BLOCK);
        ok(helper, StorageEdits.setRole(owner, new StoragePayloads.SetRole(helper.absolutePos(BLOCK), ChestRole.DUMP)), "the rule");
        ok(helper, StorageBoards.rule(owner, RuleEdit.add(at, Rule.take(INGOT))), "a pick");
        ok(helper, StorageBoards.amount(owner, new StoragePayloads.SetAmount(at, 0, false, INGOT, 3)), "what stays of it");
        barrel.setItem(0, new ItemStack(Items.IRON_INGOT, 10));
        barrel.setItem(1, new ItemStack(Items.SAND, 5));
        barrel.setItem(2, new ItemStack(Items.DIRT, 6));
        helper.onEachTick(() -> {
            counted(helper, port, barrel, store, Items.IRON_INGOT, 10);
            counted(helper, port, barrel, store, Items.SAND, 5);
            counted(helper, port, barrel, store, Items.DIRT, 6);
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(store.countItem(Items.IRON_INGOT) == 7 && trips(helper, port).isEmpty(), "The picks are not fetched yet"))
                .thenExecuteFor(300, () -> helper.assertTrue(barrel.countItem(Items.IRON_INGOT) == 3 && barrel.countItem(Items.SAND) == 5 && barrel.countItem(Items.DIRT) == 6, "More than the picks left"))
                .thenExecute(() -> {
                    ok(helper, StorageBoards.rule(owner, RuleEdit.notThis(at, SAND)), "never sand");
                    ok(helper, StorageBoards.taking(owner, TakingEdit.all(at, 0, true)), "everything");
                    ok(helper, StorageBoards.taking(owner, TakingEdit.leaves(at, 0, 1)), "but one of each");
                })
                .thenWaitUntil(() -> helper.assertTrue(store.countItem(Items.IRON_INGOT) == 9 && store.countItem(Items.DIRT) == 5 && trips(helper, port).isEmpty(), "Not everything is fetched yet"))
                .thenExecuteFor(300, () -> helper.assertTrue(barrel.countItem(Items.IRON_INGOT) == 1 && barrel.countItem(Items.SAND) == 5 && barrel.countItem(Items.DIRT) == 1, "What should stay did not"))
                .thenSucceed();
    }

    /** The switch loses nothing, a new pick turns the picks on, and the last pick taken away does not turn into everything. */
    @GameTest(template = "test_empty")
    public static void theSwitchRemembersThePicks(GameTestHelper helper) {
        var owner = player(helper, "Switch");
        port(helper, owner, 0);
        var at = at(helper, BLOCK);
        furnace(helper, owner, ChestRole.DUMP);
        helper.assertTrue(filter(helper).everything(), "A new rule without items does not take everything");
        ok(helper, StorageBoards.rule(owner, RuleEdit.add(at, Rule.take(INGOT)).on(1)), "a pick");
        helper.assertTrue(!filter(helper).everything(), "A pick, and still everything");
        ok(helper, StorageBoards.amount(owner, new StoragePayloads.SetAmount(at, 1, false, INGOT, 3)), "its number");
        ok(helper, StorageBoards.taking(owner, TakingEdit.waits(at, 1, Rule.take(INGOT), 16)), "its wait");
        var picks = filter(helper);
        ok(helper, StorageBoards.taking(owner, TakingEdit.all(at, 1, true)), "everything");
        helper.assertTrue(filter(helper).everything() && filter(helper).rules().equals(picks.rules()), "The picks are gone");
        var ledger = StorageLedger.get(helper.getLevel().getServer());
        var data = ledger.save(new net.minecraft.nbt.CompoundTag(), helper.getLevel().registryAccess());
        helper.assertTrue(StorageLedger.load(data, helper.getLevel().registryAccess()).tag(at).equals(tag(helper)), "It is another rule after a save");
        // Never something, while everything is on, keeps everything on.
        ok(helper, StorageBoards.rule(owner, RuleEdit.notThis(at, SAND).on(1)), "never sand");
        helper.assertTrue(filter(helper).everything(), "Everything went off");
        // The same thing clicked again turns the picks on, with its numbers.
        ok(helper, StorageBoards.rule(owner, RuleEdit.add(at, Rule.take(INGOT)).on(1)), "the pick again");
        helper.assertTrue(!filter(helper).everything() && filter(helper).amount(false, INGOT) == 3 && filter(helper).taking().least(Rule.take(INGOT)) == 16 && filter(helper).rules().size() == 2,
                "It came back as " + filter(helper).rules());
        while (!filter(helper).rules().isEmpty()) {
            ok(helper, StorageBoards.rule(owner, RuleEdit.remove(at, 0).on(1)), "taking one off");
        }
        helper.assertTrue(!filter(helper).everything() && !filter(helper).gives(new ItemStack(Items.IRON_INGOT)), "With nothing picked everything is taken");
        helper.succeed();
    }

    /** What a changed client may ask for changes nothing, or is held within what a player can set. */
    @GameTest(template = "test_empty")
    public static void whatCannotBeAskedForChangesNothing(GameTestHelper helper) {
        var owner = player(helper, "Owner");
        port(helper, owner, 0);
        var at = at(helper, BLOCK);
        furnace(helper, owner, ChestRole.DUMP);
        ok(helper, StorageBoards.rule(owner, RuleEdit.add(at, Rule.take(INGOT)).on(1)), "a pick");
        var before = tag(helper);
        var other = player(helper, "Neighbour");
        for (TakingEdit ask : List.of(TakingEdit.all(at, 1, true), TakingEdit.waits(at, 1, 5), TakingEdit.leaves(at, 1, 5), TakingEdit.waits(at, 1, Rule.take(INGOT), 5))) {
            helper.assertTrue(!StorageBoards.taking(other, ask).ok(), "Another player did " + ask);
        }
        for (TakingEdit ask : List.of(TakingEdit.all(at, 9, true), TakingEdit.waits(at, 0, 5), new TakingEdit(at, 1, 77, Optional.empty(), 1), new TakingEdit(at, 1, TakingEdit.PICK_WAIT, Optional.empty(), 1),
                TakingEdit.waits(at, 1, Rule.take(DIRT), 5))) {
            helper.assertTrue(!StorageBoards.taking(owner, ask).ok(), "It took " + ask);
        }
        helper.assertTrue(tag(helper).equals(before), "Something changed");
        ok(helper, StorageBoards.taking(owner, TakingEdit.waits(at, 1, Integer.MAX_VALUE)), "a huge number");
        ok(helper, StorageBoards.taking(owner, TakingEdit.leaves(at, 1, -7)), "less than none");
        helper.assertTrue(filter(helper).taking().least() == ChestFilter.Taking.MOST && filter(helper).taking().leave() == 0, "It is " + filter(helper).taking());
        // What is put in is always picked, and a Supply rule does not fetch by itself.
        var pos = helper.absolutePos(BLOCK);
        ok(helper, StorageEdits.side(owner, SideEdit.role(pos, 1, ChestRole.REQUEST)), "Keep filled");
        for (int action : new int[] {TakingEdit.ALL, TakingEdit.WAIT, TakingEdit.LEAVE}) {
            helper.assertTrue(!StorageBoards.taking(owner, new TakingEdit(at, 1, action, Optional.empty(), 1)).ok(), "Keep filled took " + action);
        }
        ok(helper, StorageEdits.side(owner, SideEdit.role(pos, 1, ChestRole.SUPPLY)), "Supply");
        helper.assertTrue(!StorageBoards.taking(owner, TakingEdit.waits(at, 1, 5)).ok(), "Supply waits");
        ok(helper, StorageBoards.taking(owner, TakingEdit.all(at, 1, true)), "Supply with everything");
        helper.succeed();
    }
}
