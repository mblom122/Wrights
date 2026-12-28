package com.wrights.job;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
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
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.HaulTrip;
import com.wrights.logistics.SideTag;
import com.wrights.logistics.StorageBoards;
import com.wrights.logistics.StorageEdits;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageNets.Outcome;
import com.wrights.logistics.StorageWaits;
import com.wrights.logistics.WaitReason;
import com.wrights.network.StoragePayloads;
import com.wrights.network.StoragePayloads.SideEdit;
import com.wrights.research.ResearchNode;

/**
 * Blocks with a tag for each side. Everything is set up with what the player's own clicks send, and every test that
 * moves items counts them on every tick: in the chests, in the block and in the air.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsSides {
    private static final ResourceLocation RAW_IRON = ResourceLocation.parse("minecraft:raw_iron");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final ResourceLocation INGOT = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation SAND = ResourceLocation.parse("minecraft:sand");

    // The port stands at 0, 1, 0. All of these are inside its 3 by 3 by 3.
    private static final BlockPos ORES = new BlockPos(2, 1, 0);
    private static final BlockPos COALS = new BlockPos(2, 1, 1);
    private static final BlockPos INGOTS = new BlockPos(2, 1, 2);
    private static final BlockPos BLOCK = new BlockPos(0, 1, 2);

    private WrightsGameTestsSides() {
    }

    /** A player with the Controller in hand, as for every click in these tests. */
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

    /** Right-click with a role picked, on a chest. */
    private static Container chest(GameTestHelper helper, ServerPlayer owner, BlockPos at, ChestRole role, ItemStack... stacks) {
        var barrel = WrightsGameTestsStorage.barrel(helper, at, stacks);
        ok(helper, StorageEdits.setRole(owner, new StoragePayloads.SetRole(helper.absolutePos(at), role)), at + " as " + role);
        return barrel;
    }

    private static Container furnace(GameTestHelper helper) {
        var pos = helper.absolutePos(BLOCK);
        helper.getLevel().setBlockAndUpdate(pos, Blocks.FURNACE.defaultBlockState());
        return (Container) helper.getLevel().getBlockEntity(pos);
    }

    private static void ok(GameTestHelper helper, StorageNets.Result result, String what) {
        helper.assertTrue(result.ok(), what + ": " + result.outcome());
    }

    private static void click(GameTestHelper helper, ServerPlayer owner, ChestRole role, Direction side) {
        ok(helper, StorageEdits.side(owner, SideEdit.click(helper.absolutePos(BLOCK), role, side)), role + " on " + side);
    }

    private static void line(GameTestHelper helper, ServerPlayer owner, int part, ResourceLocation item, int count) {
        ok(helper, StorageEdits.setWant(owner, new StoragePayloads.SetWant(helper.absolutePos(BLOCK), item, count, part)), "asking for " + item);
    }

    private static GlobalPos at(GameTestHelper helper, BlockPos relative) {
        return GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(relative));
    }

    private static ChestTag tag(GameTestHelper helper) {
        return StorageLedger.get(helper.getLevel().getServer()).tag(at(helper, BLOCK));
    }

    private static List<HaulTrip> trips(ServerLevel level, WrightportBlockEntity port) {
        var home = GlobalPos.of(level.dimension(), port.getBlockPos());
        return StorageLedger.get(level.getServer()).trips().stream().filter(trip -> trip.port().equals(home)).toList();
    }

    private static int carried(List<HaulTrip> out, Item item) {
        return out.stream().flatMap(trip -> trip.cargo().stream()).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    // ------------------------------------------------------------------ the clicks

    @GameTest(template = "test_empty")
    public static void eachClickGivesOrTakesOneSideAndTheBlockStaysAsItIs(GameTestHelper helper) {
        var owner = player(helper, "Clicker");
        port(helper, owner, 0);
        var furnace = furnace(helper);
        furnace.setItem(2, new ItemStack(Items.IRON_INGOT, 3));
        var pos = helper.absolutePos(BLOCK);
        click(helper, owner, ChestRole.REQUEST, Direction.UP);
        helper.assertTrue(tag(helper).parts().equals(List.of(new SideTag(1, SideTag.bit(Direction.UP), ChestRole.REQUEST))), "After the first click: " + tag(helper).parts());
        click(helper, owner, ChestRole.REQUEST, Direction.EAST);
        helper.assertTrue(tag(helper).parts().size() == 1 && tag(helper).part(1).sides() == (SideTag.bit(Direction.UP) | SideTag.bit(Direction.EAST)), "The side was not added");
        // A Dump clicked on the front is for the bottom, where a furnace gives.
        click(helper, owner, ChestRole.DUMP, Direction.NORTH);
        helper.assertTrue(tag(helper).parts().size() == 2 && tag(helper).part(2).sides() == SideTag.bit(Direction.DOWN), "Dump is on " + tag(helper).parts());
        line(helper, owner, 1, RAW_IRON, 12);
        ok(helper, StorageEdits.side(owner, SideEdit.less(pos, 1, SideTag.bit(Direction.UP))), "taking the top away");
        helper.assertTrue(tag(helper).part(1).sides() == SideTag.bit(Direction.EAST) && tag(helper).part(1).filter().wanted().equals(java.util.Map.of(RAW_IRON, 12)), "The rest of the tag changed");
        ok(helper, StorageEdits.side(owner, SideEdit.less(pos, 1, SideTag.bit(Direction.EAST))), "taking the last side away");
        helper.assertTrue(tag(helper).parts().size() == 1 && tag(helper).part(2) != null, "The tag did not go with its last side");
        ok(helper, StorageEdits.side(owner, SideEdit.remove(pos, 2)), "removing the last tag");
        helper.assertTrue(tag(helper) == null, "The block still has a tag");
        helper.assertTrue(helper.getLevel().getBlockState(pos).is(Blocks.FURNACE) && furnace.getItem(2).getCount() == 3, "The furnace was touched");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void whatIsNotAllowedChangesNothing(GameTestHelper helper) {
        var owner = player(helper, "Owner");
        port(helper, owner, 0);
        furnace(helper);
        var pos = helper.absolutePos(BLOCK);
        if (!com.wrights.research.Research.has(owner, StorageEdits.MACHINES)) {
            helper.assertTrue(StorageEdits.side(owner, SideEdit.click(pos, ChestRole.MACHINE, Direction.UP)).outcome() == Outcome.NEEDS_MACHINES && tag(helper) == null, "Machine without its research");
        }
        for (int i = 0; i < SideTag.MOST; i++) {
            ok(helper, StorageEdits.side(owner, SideEdit.add(pos, ChestRole.REQUEST, SideTag.bit(Direction.UP))), "tag " + i);
        }
        var before = tag(helper);
        helper.assertTrue(StorageEdits.side(owner, SideEdit.add(pos, ChestRole.REQUEST, 1)).outcome() == Outcome.TOO_MANY_TAGS, "A ninth tag");
        helper.assertTrue(StorageEdits.side(owner, SideEdit.click(pos, ChestRole.DUMP, Direction.UP)).outcome() == Outcome.TOO_MANY_TAGS, "A ninth tag by a click");
        helper.assertTrue(StorageEdits.setRole(owner, new StoragePayloads.SetRole(pos, ChestRole.STORAGE)).outcome() == Outcome.HAS_SIDES, "Storage over the tags");
        helper.assertTrue(!StorageEdits.side(owner, SideEdit.click(pos, ChestRole.STORAGE, Direction.UP)).ok(), "Storage for one side");
        helper.assertTrue(!StorageEdits.side(owner, SideEdit.less(pos, 77, 1)).ok() && !StorageEdits.side(owner, new SideEdit(pos, 99, 1, null, 1)).ok(), "A tag or an action that is not there");
        var other = player(helper, "Neighbour");
        for (SideEdit ask : List.of(SideEdit.click(pos, ChestRole.DUMP, Direction.UP), SideEdit.remove(pos, 1), SideEdit.sides(pos, 1, 63), SideEdit.role(pos, 1, ChestRole.DUMP))) {
            helper.assertTrue(!StorageEdits.side(other, ask).ok(), "Another player did " + ask);
        }
        helper.assertTrue(tag(helper).equals(before), "Something changed");
        // A barrel is the same on every side and has one tag for all of it.
        WrightsGameTestsStorage.barrel(helper, ORES);
        helper.assertTrue(!StorageEdits.side(owner, SideEdit.click(helper.absolutePos(ORES), ChestRole.DUMP, Direction.UP)).ok()
                && StorageLedger.get(helper.getLevel().getServer()).tag(at(helper, ORES)) == null, "A barrel got a tag for one side");
        helper.succeed();
    }

    /** A machine tag from before is one tag for every side. One side less makes it a tag for the others, with its rules and fuels. */
    @GameTest(template = "test_empty")
    public static void aTagFromBeforeKeepsWhatItWasToldWhenItGetsSides(GameTestHelper helper) {
        var owner = player(helper, "Old");
        port(helper, owner, 0);
        furnace(helper);
        com.wrights.research.ResearchLedger.get(helper.getLevel().getServer()).finish(owner.getUUID(), ResearchNode.MACHINE_FEEDING);
        var pos = helper.absolutePos(BLOCK);
        var rules = com.wrights.logistics.ChestFilter.rules(List.of(com.wrights.logistics.ChestFilter.Rule.take(RAW_IRON)));
        ok(helper, StorageNets.tag(owner, helper.getLevel(), pos, ChestRole.MACHINE, rules), "the old tag");
        ok(helper, StorageBoards.fuel(owner, new StoragePayloads.FuelEdit(at(helper, BLOCK), StoragePayloads.FuelEdit.REMOVE, java.util.Optional.of(COAL))), "its fuel");
        var ledger = StorageLedger.get(helper.getLevel().getServer());
        var loaded = StorageLedger.load(ledger.save(new net.minecraft.nbt.CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess()).tag(at(helper, BLOCK));
        helper.assertTrue(!loaded.sided() && loaded.equals(tag(helper)), "The old tag was loaded as " + loaded);
        // One click with Machine on a tagged machine has nothing to add.
        click(helper, owner, ChestRole.MACHINE, Direction.UP);
        helper.assertTrue(!tag(helper).sided(), "The click changed the tag");
        click(helper, owner, ChestRole.DUMP, Direction.UP);
        helper.assertTrue(tag(helper).parts().size() == 2 && tag(helper).part(1).filter().rules().equals(rules.rules()) && tag(helper).part(1).fuel().size() == 1
                && tag(helper).part(1).everySide(), "With one more tag: " + tag(helper).parts());
        var data = ledger.save(new net.minecraft.nbt.CompoundTag(), helper.getLevel().registryAccess());
        helper.assertTrue(StorageLedger.load(data, helper.getLevel().registryAccess()).tag(at(helper, BLOCK)).equals(tag(helper)), "The tags changed in a save");
        // Moved and put back, as when wrights carry the block to another place.
        var before = tag(helper);
        var moved = StorageNets.takeTag(helper.getLevel(), pos);
        helper.assertTrue(tag(helper) == null && StorageNets.putTag(helper.getLevel(), pos, moved) && tag(helper).parts().equals(before.parts()), "The tags did not follow the block");
        ok(helper, StorageEdits.side(owner, SideEdit.remove(pos, 2)), "taking the second tag away");
        helper.assertTrue(!tag(helper).sided() && tag(helper).filter().rules().equals(rules.rules()), "One Machine tag for every side is not the plain one again");
        helper.succeed();
    }

    // ------------------------------------------------------------------ the furnace, all the way

    /**
     * Ore and coal lie in two chests. Request on the top and a side of a furnace asks for both, Dump on it empties the
     * bottom. All the ore ends as ingots in the third chest. Three clicks and two lines on the furnace are all it takes.
     */
    @GameTest(template = "test_empty", timeoutTicks = 4800)
    public static void oreAndCoalGoIntoAFurnaceAndTheIngotsComeBackToStorage(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Smelter");
        var port = port(helper, owner, 2);
        int ore = 11;
        var ores = chest(helper, owner, ORES, ChestRole.STORAGE, new ItemStack(Items.RAW_IRON, ore));
        var coals = chest(helper, owner, COALS, ChestRole.STORAGE, new ItemStack(Items.COAL, 30));
        var ingots = chest(helper, owner, INGOTS, ChestRole.STORAGE);
        var furnace = furnace(helper);
        click(helper, owner, ChestRole.REQUEST, Direction.UP);
        click(helper, owner, ChestRole.REQUEST, Direction.EAST);
        line(helper, owner, 1, RAW_IRON, 64);
        line(helper, owner, 1, COAL, 8);
        click(helper, owner, ChestRole.DUMP, Direction.EAST);
        int[] coalLeft = {30};
        helper.onEachTick(() -> {
            var out = trips(level, port);
            int raw = furnace.countItem(Items.RAW_IRON) + carried(out, Items.RAW_IRON);
            int made = furnace.countItem(Items.IRON_INGOT) + carried(out, Items.IRON_INGOT);
            int coal = furnace.countItem(Items.COAL) + carried(out, Items.COAL);
            for (Container chest : List.of(ores, coals, ingots)) {
                raw += chest.countItem(Items.RAW_IRON);
                made += chest.countItem(Items.IRON_INGOT);
                coal += chest.countItem(Items.COAL);
            }
            helper.assertTrue(raw + made == ore, "Iron was lost or made: " + raw + " raw and " + made + " ingots of " + ore);
            helper.assertTrue(coal <= coalLeft[0] && coal >= 28, "Coal went from " + coalLeft[0] + " to " + coal);
            coalLeft[0] = coal;
            helper.assertTrue(furnace.getItem(0).isEmpty() || furnace.getItem(0).is(Items.RAW_IRON), "On top lies " + furnace.getItem(0));
            helper.assertTrue(furnace.getItem(1).isEmpty() || furnace.getItem(1).is(Items.COAL) && furnace.getItem(1).getCount() <= 8, "As fuel lies " + furnace.getItem(1));
        });
        helper.succeedWhen(() -> {
            int back = ores.countItem(Items.IRON_INGOT) + coals.countItem(Items.IRON_INGOT) + ingots.countItem(Items.IRON_INGOT);
            helper.assertTrue(back == ore && trips(level, port).isEmpty(), "Not all back in storage yet: " + back + " of " + ore);
        });
    }

    /**
     * Three rules as a player makes them: ore in the top, coal in a side, and what is made out at the bottom. Each has its own
     * sides and its own items. Ore is never brought for the coal side nor coal for the ore side, and only ingots leave.
     */
    @GameTest(template = "test_empty", timeoutTicks = 4800)
    public static void threeRulesOfAFurnaceKeepToTheirOwnSidesAndItems(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Three rules");
        var port = port(helper, owner, 3);
        int ore = 9;
        var store = chest(helper, owner, ORES, ChestRole.STORAGE, new ItemStack(Items.RAW_IRON, ore), new ItemStack(Items.COAL, 20));
        var furnace = furnace(helper);
        var pos = helper.absolutePos(BLOCK);
        ok(helper, StorageEdits.side(owner, SideEdit.add(pos, ChestRole.REQUEST, SideTag.bit(Direction.UP))), "rule 1");
        ok(helper, StorageEdits.side(owner, SideEdit.add(pos, ChestRole.REQUEST, SideTag.bit(Direction.WEST))), "rule 2");
        ok(helper, StorageEdits.side(owner, SideEdit.add(pos, ChestRole.DUMP, SideTag.bit(Direction.DOWN))), "rule 3");
        line(helper, owner, 1, RAW_IRON, 64);
        line(helper, owner, 2, COAL, 5);
        var rules = tag(helper).parts();
        helper.assertTrue(rules.size() == 3 && rules.get(0).filter().wanted().equals(java.util.Map.of(RAW_IRON, 64)) && rules.get(1).filter().wanted().equals(java.util.Map.of(COAL, 5))
                && rules.get(2).filter().rules().isEmpty() && rules.get(2).filter().wanted().isEmpty(), "A rule has items of another: " + rules);
        helper.onEachTick(() -> {
            var out = trips(level, port);
            helper.assertTrue(furnace.getItem(0).isEmpty() || furnace.getItem(0).is(Items.RAW_IRON), "In the top lies " + furnace.getItem(0));
            helper.assertTrue(furnace.getItem(1).isEmpty() || furnace.getItem(1).is(Items.COAL) && furnace.getItem(1).getCount() <= 5, "In the coal side lies " + furnace.getItem(1));
            int iron = store.countItem(Items.RAW_IRON) + furnace.countItem(Items.RAW_IRON) + carried(out, Items.RAW_IRON)
                    + store.countItem(Items.IRON_INGOT) + furnace.countItem(Items.IRON_INGOT) + carried(out, Items.IRON_INGOT);
            helper.assertTrue(iron == ore, "Iron was lost or made: " + iron + " of " + ore);
        });
        helper.succeedWhen(() -> helper.assertTrue(store.countItem(Items.IRON_INGOT) == ore && trips(level, port).isEmpty(), "Not all back yet: " + store.countItem(Items.IRON_INGOT)));
    }

    /**
     * The two items the wrong way round: coal asked for at the top and ore at a side. The furnace would take both at the side of
     * the other rule, but a rule never uses the sides of another, so nothing goes in at all.
     */
    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void aRuleNeverUsesTheSideOfAnotherRule(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Crossed");
        var port = port(helper, owner, 2);
        var store = chest(helper, owner, ORES, ChestRole.STORAGE, new ItemStack(Items.RAW_IRON, 9), new ItemStack(Items.COAL, 9));
        var furnace = furnace(helper);
        var pos = helper.absolutePos(BLOCK);
        ok(helper, StorageEdits.side(owner, SideEdit.add(pos, ChestRole.REQUEST, SideTag.bit(Direction.UP))), "rule 1");
        ok(helper, StorageEdits.side(owner, SideEdit.add(pos, ChestRole.REQUEST, SideTag.bit(Direction.WEST))), "rule 2");
        line(helper, owner, 1, COAL, 8);
        line(helper, owner, 2, RAW_IRON, 8);
        helper.onEachTick(() -> helper.assertTrue(furnace.isEmpty() && trips(level, port).isEmpty() && store.countItem(Items.RAW_IRON) == 9 && store.countItem(Items.COAL) == 9,
                "Something was carried: " + furnace.getItem(0) + ", " + furnace.getItem(1) + ", " + trips(level, port)));
        helper.startSequence().thenIdle(400).thenSucceed();
    }

    /** The same with a tag for the ore and another for the coal, and a Supply tag below: the ingots wait there until a Request chest asks for them. */
    @GameTest(template = "test_empty", timeoutTicks = 4800)
    public static void twoRequestTagsAndASupplyTagServeAChestThatAsks(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Two tags");
        var port = port(helper, owner, 2);
        int ore = 7;
        var store = chest(helper, owner, ORES, ChestRole.STORAGE, new ItemStack(Items.RAW_IRON, ore), new ItemStack(Items.COAL, 20));
        var furnace = furnace(helper);
        var pos = helper.absolutePos(BLOCK);
        ok(helper, StorageEdits.side(owner, SideEdit.add(pos, ChestRole.REQUEST, SideTag.bit(Direction.UP))), "the tag for ore");
        ok(helper, StorageEdits.side(owner, SideEdit.add(pos, ChestRole.REQUEST, SideTag.bit(Direction.EAST))), "the tag for coal");
        line(helper, owner, 1, RAW_IRON, 16);
        line(helper, owner, 2, COAL, 4);
        click(helper, owner, ChestRole.SUPPLY, Direction.UP);
        helper.assertTrue(tag(helper).parts().size() == 3 && tag(helper).part(3).sides() == SideTag.bit(Direction.DOWN), "Tags: " + tag(helper).parts());
        var asks = chest(helper, owner, INGOTS, ChestRole.REQUEST);
        int[] wanted = {0};
        helper.onEachTick(() -> {
            var out = trips(level, port);
            int iron = store.countItem(Items.RAW_IRON) + furnace.countItem(Items.RAW_IRON) + carried(out, Items.RAW_IRON)
                    + furnace.countItem(Items.IRON_INGOT) + asks.countItem(Items.IRON_INGOT) + carried(out, Items.IRON_INGOT);
            helper.assertTrue(iron == ore, "Iron was lost or made: " + iron + " of " + ore);
            helper.assertTrue(store.countItem(Items.IRON_INGOT) == 0, "Supply was put away in storage");
            helper.assertTrue(furnace.getItem(1).getCount() <= 4, "As fuel lies " + furnace.getItem(1));
            helper.assertTrue(asks.countItem(Items.IRON_INGOT) + carried(out, Items.IRON_INGOT) <= wanted[0], "More came than was asked for");
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(furnace.countItem(Items.IRON_INGOT) == ore, "Not smelted yet: " + furnace.getItem(2)))
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertTrue(furnace.countItem(Items.IRON_INGOT) == ore, "The ingots did not wait in the furnace");
                    wanted[0] = 5;
                    ok(helper, StorageEdits.setWant(owner, new StoragePayloads.SetWant(helper.absolutePos(INGOTS), INGOT, 5)), "the chest that asks");
                })
                .thenWaitUntil(() -> helper.assertTrue(asks.countItem(Items.IRON_INGOT) == 5 && trips(level, port).isEmpty(), "Not brought yet"))
                .thenIdle(60)
                .thenExecute(() -> helper.assertTrue(furnace.countItem(Items.IRON_INGOT) == ore - 5, "The rest did not stay"))
                .thenSucceed();
    }

    /** Dump and Supply both show the same slot. What lies there is promised once, however many wrights and places want it. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void twoTagsOverTheSameSlotNeverPromiseItsItemsTwice(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Twice");
        var port = port(helper, owner, 4);
        var furnace = furnace(helper);
        furnace.setItem(2, new ItemStack(Items.IRON_INGOT, 40));
        var store = chest(helper, owner, ORES, ChestRole.STORAGE);
        var asks = chest(helper, owner, INGOTS, ChestRole.REQUEST);
        ok(helper, StorageEdits.setWant(owner, new StoragePayloads.SetWant(helper.absolutePos(INGOTS), INGOT, 64)), "the chest that asks");
        click(helper, owner, ChestRole.DUMP, Direction.UP);
        click(helper, owner, ChestRole.SUPPLY, Direction.UP);
        helper.onEachTick(() -> {
            var out = trips(level, port);
            helper.assertTrue(furnace.countItem(Items.IRON_INGOT) + store.countItem(Items.IRON_INGOT) + asks.countItem(Items.IRON_INGOT) + carried(out, Items.IRON_INGOT) == 40, "Ingots were lost or made");
            int promised = out.stream().filter(trip -> trip.phase() == HaulTrip.Phase.TO_SOURCE).mapToInt(HaulTrip::count).sum();
            helper.assertTrue(promised <= furnace.countItem(Items.IRON_INGOT), promised + " promised of " + furnace.countItem(Items.IRON_INGOT));
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(asks.countItem(Items.IRON_INGOT) == 40 && trips(level, port).isEmpty(), "Not all brought yet: " + asks.countItem(Items.IRON_INGOT));
        });
    }

    /** One tag brings raw iron in and another could take it out of the same slot. It stays, and the player is told why. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void whatOneTagBringsInNoOtherTagOfTheBlockTakesOut(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Circle");
        var port = port(helper, owner, 2);
        var store = chest(helper, owner, ORES, ChestRole.STORAGE, new ItemStack(Items.RAW_IRON, 30));
        var furnace = furnace(helper);
        var pos = helper.absolutePos(BLOCK);
        click(helper, owner, ChestRole.REQUEST, Direction.UP);
        line(helper, owner, 1, RAW_IRON, 8);
        ok(helper, StorageEdits.side(owner, SideEdit.add(pos, ChestRole.DUMP, SideTag.bit(Direction.UP))), "Dump on the same side");
        int[] most = {0};
        helper.onEachTick(() -> {
            int there = furnace.countItem(Items.RAW_IRON);
            helper.assertTrue(there >= most[0], "Raw iron was taken out again: " + most[0] + " to " + there);
            most[0] = there;
            helper.assertTrue(store.countItem(Items.RAW_IRON) + there + carried(trips(level, port), Items.RAW_IRON) == 30, "Raw iron was lost or made");
        });
        helper.succeedWhen(() -> {
            var wait = StorageWaits.of(at(helper, BLOCK));
            helper.assertTrue(most[0] == 8 && trips(level, port).isEmpty() && wait != null && wait.reason() == WaitReason.SAME_BLOCK, "Not settled and told yet: " + most[0] + ", " + wait);
        });
    }

    /** A machine of another mod that is on no list: its sides are asked, and serve the same way as those of a furnace. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void anUnknownMachineIsServedThroughTheSidesItShows(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Modded");
        var port = port(helper, owner, 2);
        var store = chest(helper, owner, ORES, ChestRole.STORAGE, new ItemStack(Items.SAND, 24), new ItemStack(Items.GRAVEL, 9));
        var kept = chest(helper, owner, INGOTS, ChestRole.STORAGE);
        var mill = WrightsGameTestsMill.unknown(level, helper.absolutePos(BLOCK), 1, 64, stack -> stack.is(Items.SAND));
        helper.assertTrue(!com.wrights.logistics.MachineAccess.known(level, helper.absolutePos(BLOCK)), "The mill is on the list");
        click(helper, owner, ChestRole.REQUEST, Direction.UP);
        line(helper, owner, 1, SAND, 8);
        click(helper, owner, ChestRole.DUMP, Direction.DOWN);
        helper.assertTrue(tag(helper).part(1).sides() == SideTag.bit(Direction.UP) && tag(helper).part(2).sides() == SideTag.bit(Direction.DOWN), "Sides: " + tag(helper).parts());
        helper.onEachTick(() -> {
            if (helper.getTick() % 10 == 0 && mill.in(Items.SAND) > 0) {
                mill.in.extractItem(0, 1, false);
                helper.assertTrue(mill.out.insertItem(0, new ItemStack(Items.GLASS), false).isEmpty(), "The mill is full");
            }
            var out = trips(level, port);
            int all = store.countItem(Items.SAND) + kept.countItem(Items.SAND) + mill.in(Items.SAND) + carried(out, Items.SAND)
                    + store.countItem(Items.GLASS) + kept.countItem(Items.GLASS) + mill.out(Items.GLASS) + carried(out, Items.GLASS);
            helper.assertTrue(all == 24, "Sand or glass was lost or made: " + all);
            helper.assertTrue(mill.in(Items.SAND) <= 8 && mill.in(Items.GRAVEL) == 0, "The mill holds " + mill.in(Items.SAND) + " sand");
        });
        helper.succeedWhen(() -> helper.assertTrue(store.countItem(Items.GLASS) + kept.countItem(Items.GLASS) == 24 && trips(level, port).isEmpty(), "Not all back yet"));
    }

    /** A machine with one click and one item, as before: that is still the shortest way. */
    @GameTest(template = "test_empty")
    public static void oneClickWithMachineStillServesTheWholeMachine(GameTestHelper helper) {
        var owner = player(helper, "Quick");
        port(helper, owner, 0);
        furnace(helper);
        com.wrights.research.ResearchLedger.get(helper.getLevel().getServer()).finish(owner.getUUID(), ResearchNode.MACHINE_FEEDING);
        click(helper, owner, ChestRole.MACHINE, Direction.NORTH);
        helper.assertTrue(tag(helper).role() == ChestRole.MACHINE && !tag(helper).sided(), "The click gave " + tag(helper));
        helper.succeed();
    }

    /**
     * 300 furnaces with three tags each that all ask for something nobody has, and 100 full chests: the dearest look there is.
     * It is done once a second for each network of ports as long as there is nothing to carry.
     */
    @GameTest(batch = "sides_cost", template = "test_empty", timeoutTicks = 400)
    public static void hundredsOfBlocksWithTagsForTheirSidesCostLittle(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var ledger = StorageLedger.get(server);
        var owner = player(helper, "Factory");
        var home = GlobalPos.of(level.dimension(), port(helper, owner, 0).getBlockPos());
        var sky = helper.absolutePos(new BlockPos(0, 60, 0));
        var parts = List.of(new SideTag(1, SideTag.bit(Direction.UP), ChestRole.REQUEST, com.wrights.logistics.ChestFilter.request(java.util.Map.of(RAW_IRON, 64)), null, null, null),
                new SideTag(2, SideTag.bit(Direction.EAST), ChestRole.REQUEST, com.wrights.logistics.ChestFilter.request(java.util.Map.of(COAL, 64)), null, null, null),
                new SideTag(3, SideTag.bit(Direction.DOWN), ChestRole.DUMP));
        List<GlobalPos> placed = new java.util.ArrayList<>();
        for (int i = 0; i < 400; i++) {
            BlockPos at = sky.offset(i % 15, 0, i / 15);
            boolean furnace = i < 300;
            level.setBlockAndUpdate(at, (furnace ? Blocks.FURNACE : Blocks.BARREL).defaultBlockState());
            for (int slot = 0; !furnace && slot < 27; slot++) {
                ((Container) level.getBlockEntity(at)).setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
            }
            GlobalPos pos = GlobalPos.of(level.dimension(), at);
            ChestTag tag = new ChestTag(pos, null, owner.getUUID(), home, furnace ? ChestRole.MACHINE : ChestRole.STORAGE, com.wrights.logistics.ChestFilter.any(), 0, "", false);
            ledger.put(furnace ? tag.withParts(parts) : tag);
            com.wrights.logistics.StorageIndex.look(server, ledger, pos);
            placed.add(pos);
        }
        var net = com.wrights.logistics.PortStorage.hauls(server, ledger, home);
        helper.assertTrue(net.chests().size() == 400, "The port has " + net.chests().size() + " of 400 blocks");
        long[] took = new long[61];
        for (int i = 0; i < took.length; i++) {
            long start = System.nanoTime();
            helper.assertTrue(com.wrights.logistics.HaulPlanner.next(server, ledger, level, net, 8) == null, "There is something to carry");
            took[i] = System.nanoTime() - start;
        }
        long start = System.nanoTime();
        placed.forEach(pos -> com.wrights.logistics.StorageIndex.look(server, ledger, pos));
        double looks = (System.nanoTime() - start) / 1_000_000.0D;
        // What is saved for them, and what one player near them is sent.
        int saved = ledger.save(new net.minecraft.nbt.CompoundTag(), level.registryAccess()).sizeInBytes();
        java.util.Arrays.sort(took);
        double one = took[took.length / 2] / 1_000_000.0D;
        WrightsMod.LOGGER.info("MEASURE sides: 300 furnaces with 3 tags each and 100 chests, nothing to carry: one look {} ms, once a second for each network; looking into all 400 {} ms; the whole ledger {} bytes in memory",
                String.format(java.util.Locale.ROOT, "%.3f", one), String.format(java.util.Locale.ROOT, "%.3f", looks), saved);
        for (GlobalPos pos : placed) {
            ledger.remove(pos);
            // Emptied first: what is broken full spills over the other tests.
            ((Container) level.getBlockEntity(pos.pos())).clearContent();
            level.removeBlock(pos.pos(), false);
        }
        helper.assertTrue(one < 25.0D, "One look takes " + one + " ms");
        helper.succeed();
    }

    // ------------------------------------------------------------------ how many are kept

    private static void amount(GameTestHelper helper, ServerPlayer owner, int part, boolean tag, ResourceLocation id, int count) {
        ok(helper, StorageBoards.amount(owner, new StoragePayloads.SetAmount(at(helper, BLOCK), part, tag, id, count)), count + " of " + id);
    }

    private static void rule(GameTestHelper helper, ServerPlayer owner, int part, com.wrights.logistics.ChestFilter.Rule rule) {
        ok(helper, StorageBoards.rule(owner, StoragePayloads.RuleEdit.add(at(helper, BLOCK), rule).on(part)), "the rule " + rule);
    }

    /** Never more ore than 5 above and coal than 3 at the side, and the last 4 ingots stay below. */
    @GameTest(template = "test_empty", timeoutTicks = 6000)
    public static void aFurnaceHoldsTheNumbersThatWereSetForEachSide(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Numbers");
        var port = port(helper, owner, 3);
        int ore = 13;
        var ores = chest(helper, owner, ORES, ChestRole.STORAGE, new ItemStack(Items.RAW_IRON, ore));
        var coals = chest(helper, owner, COALS, ChestRole.STORAGE, new ItemStack(Items.COAL, 30));
        var ingots = chest(helper, owner, INGOTS, ChestRole.STORAGE);
        var furnace = furnace(helper);
        var pos = helper.absolutePos(BLOCK);
        ok(helper, StorageEdits.side(owner, SideEdit.add(pos, ChestRole.REQUEST, SideTag.bit(Direction.UP))), "the tag for ore");
        ok(helper, StorageEdits.side(owner, SideEdit.add(pos, ChestRole.REQUEST, SideTag.bit(Direction.EAST))), "the tag for coal");
        amount(helper, owner, 1, false, RAW_IRON, 5);
        // Any coal will do.
        amount(helper, owner, 2, true, ResourceLocation.parse("minecraft:coals"), 3);
        click(helper, owner, ChestRole.DUMP, Direction.EAST);
        rule(helper, owner, 3, com.wrights.logistics.ChestFilter.Rule.take(INGOT));
        amount(helper, owner, 3, false, INGOT, 4);
        int[] most = {0, 0};
        helper.onEachTick(() -> {
            var out = trips(level, port);
            int iron = furnace.countItem(Items.RAW_IRON) + furnace.countItem(Items.IRON_INGOT) + carried(out, Items.RAW_IRON) + carried(out, Items.IRON_INGOT);
            for (Container chest : List.of(ores, coals, ingots)) {
                iron += chest.countItem(Items.RAW_IRON) + chest.countItem(Items.IRON_INGOT);
            }
            helper.assertTrue(iron == ore, "Iron was lost or made: " + iron + " of " + ore);
            helper.assertTrue(furnace.getItem(0).getCount() <= 5, "On top lies " + furnace.getItem(0));
            helper.assertTrue(furnace.getItem(1).getCount() <= 3, "As fuel lies " + furnace.getItem(1));
            most[0] = Math.max(most[0], furnace.getItem(0).getCount());
            most[1] = Math.max(most[1], furnace.getItem(1).getCount());
            int away = ores.countItem(Items.IRON_INGOT) + coals.countItem(Items.IRON_INGOT) + ingots.countItem(Items.IRON_INGOT) + carried(out, Items.IRON_INGOT);
            helper.assertTrue(away == 0 || furnace.countItem(Items.IRON_INGOT) >= 4, "Too few were left: " + furnace.getItem(2));
        });
        helper.succeedWhen(() -> {
            int back = ores.countItem(Items.IRON_INGOT) + coals.countItem(Items.IRON_INGOT) + ingots.countItem(Items.IRON_INGOT);
            helper.assertTrue(back == ore - 4 && furnace.countItem(Items.IRON_INGOT) == 4 && trips(level, port).isEmpty(), "Not done yet: " + back + " back, " + furnace.getItem(2) + " below");
            helper.assertTrue(most[0] == 5 && most[1] == 3, "It was never filled up: " + most[0] + " and " + most[1]);
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aRequestTagReachesANumberThatTakesSeveralLoads(GameTestHelper helper) {
        reaches(helper, ChestRole.REQUEST, 20);
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aMachineTagReachesANumberThatTakesSeveralLoads(GameTestHelper helper) {
        reaches(helper, ChestRole.MACHINE, 10);
    }

    /** One wright carries less than the number at a time, and the last load is a small one. The number is reached all the same, and not passed. */
    private static void reaches(GameTestHelper helper, ChestRole role, int number) {
        var level = helper.getLevel();
        var owner = player(helper, "Reaches" + number);
        com.wrights.research.ResearchLedger.get(level.getServer()).finish(owner.getUUID(), ResearchNode.MACHINE_FEEDING);
        var port = port(helper, owner, 1);
        int carry = com.wrights.WrightsConfig.haulCarry(port.swarm().units().getFirst().fabricator());
        helper.assertTrue(number % carry != 0 && number > carry, "A wright carries " + carry + ", so this shows nothing");
        var store = chest(helper, owner, ORES, ChestRole.STORAGE, new ItemStack(Items.RAW_IRON, 50));
        // Without fuel, so that nothing is used up.
        var furnace = furnace(helper);
        var pos = helper.absolutePos(BLOCK);
        if (role == ChestRole.MACHINE) {
            ok(helper, StorageEdits.setRole(owner, new StoragePayloads.SetRole(pos, role)), "the machine");
            rule(helper, owner, 0, com.wrights.logistics.ChestFilter.Rule.take(RAW_IRON));
            amount(helper, owner, 0, false, RAW_IRON, number);
        } else {
            ok(helper, StorageEdits.side(owner, SideEdit.add(pos, role, SideTag.bit(Direction.UP))), "the tag");
            amount(helper, owner, 1, false, RAW_IRON, number);
        }
        helper.onEachTick(() -> {
            helper.assertTrue(store.countItem(Items.RAW_IRON) + furnace.countItem(Items.RAW_IRON) + carried(trips(level, port), Items.RAW_IRON) == 50, "Iron was lost or made");
            helper.assertTrue(furnace.countItem(Items.RAW_IRON) <= number, "More than was set: " + furnace.getItem(0));
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(furnace.countItem(Items.RAW_IRON) == number && trips(level, port).isEmpty(), "Not reached yet: " + furnace.getItem(0)))
                .thenIdle(100)
                .thenExecute(() -> helper.assertTrue(furnace.countItem(Items.RAW_IRON) == number && trips(level, port).isEmpty(), "It went on"))
                .thenSucceed();
    }

    /** What a Supply tag is to leave stays, however much is asked for. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aSupplyTagLeavesItsNumberBehind(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Leaves");
        var port = port(helper, owner, 2);
        var furnace = furnace(helper);
        furnace.setItem(2, new ItemStack(Items.IRON_INGOT, 40));
        var asks = chest(helper, owner, INGOTS, ChestRole.REQUEST);
        click(helper, owner, ChestRole.SUPPLY, Direction.UP);
        rule(helper, owner, 1, com.wrights.logistics.ChestFilter.Rule.takeTag(ResourceLocation.parse("c:ingots")));
        amount(helper, owner, 1, true, ResourceLocation.parse("c:ingots"), 10);
        ok(helper, StorageEdits.setWant(owner, new StoragePayloads.SetWant(helper.absolutePos(INGOTS), INGOT, 64)), "the chest that asks");
        helper.onEachTick(() -> {
            helper.assertTrue(furnace.countItem(Items.IRON_INGOT) + asks.countItem(Items.IRON_INGOT) + carried(trips(level, port), Items.IRON_INGOT) == 40, "Ingots were lost or made");
            helper.assertTrue(furnace.countItem(Items.IRON_INGOT) >= 10, "Too few were left: " + furnace.getItem(2));
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(asks.countItem(Items.IRON_INGOT) == 30 && trips(level, port).isEmpty(), "Not brought yet: " + asks.countItem(Items.IRON_INGOT)))
                .thenIdle(100)
                .thenExecute(() -> helper.assertTrue(asks.countItem(Items.IRON_INGOT) == 30, "It went on: " + asks.countItem(Items.IRON_INGOT)))
                .thenSucceed();
    }

    /** A number on what a Machine tag puts in, and on a fuel. */
    @GameTest(template = "test_empty", timeoutTicks = 4800)
    public static void aMachineTagFillsUpToItsNumbers(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Feeder");
        com.wrights.research.ResearchLedger.get(level.getServer()).finish(owner.getUUID(), ResearchNode.MACHINE_FEEDING);
        var port = port(helper, owner, 2);
        int ore = 9;
        var store = chest(helper, owner, ORES, ChestRole.STORAGE, new ItemStack(Items.RAW_IRON, ore), new ItemStack(Items.COAL, 20));
        var furnace = furnace(helper);
        ok(helper, StorageEdits.setRole(owner, new StoragePayloads.SetRole(helper.absolutePos(BLOCK), ChestRole.MACHINE)), "the machine");
        rule(helper, owner, 0, com.wrights.logistics.ChestFilter.Rule.take(RAW_IRON));
        amount(helper, owner, 0, false, RAW_IRON, 4);
        amount(helper, owner, 0, false, COAL, 2);
        int[] most = {0, 0};
        helper.onEachTick(() -> {
            var out = trips(level, port);
            int iron = furnace.countItem(Items.RAW_IRON) + furnace.countItem(Items.IRON_INGOT) + carried(out, Items.RAW_IRON) + carried(out, Items.IRON_INGOT)
                    + store.countItem(Items.RAW_IRON) + store.countItem(Items.IRON_INGOT);
            helper.assertTrue(iron == ore, "Iron was lost or made: " + iron + " of " + ore);
            most[0] = Math.max(most[0], furnace.getItem(0).getCount());
            most[1] = Math.max(most[1], furnace.getItem(1).getCount());
            helper.assertTrue(most[0] <= 4 && most[1] <= 2, "More than was set: " + furnace.getItem(0) + ", " + furnace.getItem(1));
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(store.countItem(Items.IRON_INGOT) == ore && trips(level, port).isEmpty(), "Not all back yet: " + store.countItem(Items.IRON_INGOT));
            helper.assertTrue(most[0] == 4 && most[1] == 2, "It was never filled up: " + most[0] + " and " + most[1]);
        });
    }
}
