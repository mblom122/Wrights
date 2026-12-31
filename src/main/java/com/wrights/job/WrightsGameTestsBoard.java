package com.wrights.job;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.StorageBoard;
import com.wrights.logistics.StorageBoards;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageNets.Outcome;
import com.wrights.network.StoragePayloads;
import com.wrights.network.StoragePayloads.PageSet;
import com.wrights.platform.Nbt;

/** The Storage page: what the server sends of a net, and what it does with each change the page may ask for. Uses live Minecraft registries. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsBoard {
    private static final ResourceLocation COBBLE = ResourceLocation.parse("minecraft:cobblestone");
    private static final ResourceLocation DIRT = ResourceLocation.parse("minecraft:dirt");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final ResourceLocation BARREL = ResourceLocation.parse("minecraft:barrel");
    private static final BlockPos STORE = new BlockPos(2, 1, 0);
    private static final BlockPos DUMP = new BlockPos(2, 1, 2);
    private static final BlockPos OTHER = new BlockPos(0, 1, 2);

    private static GlobalPos at(GameTestHelper helper, BlockPos relative) {
        return GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(relative));
    }

    private static ChestTag tag(GameTestHelper helper, ServerPlayer player, BlockPos relative, ChestRole role, ChestFilter filter) {
        var result = StorageNets.tag(player, helper.getLevel(), helper.absolutePos(relative), role, filter);
        helper.assertTrue(result.ok(), "Could not tag " + relative + ": " + result.outcome());
        return result.tag();
    }

    private static long count(StoragePayloads.PageView view, ResourceLocation item) {
        return view.totals().stream().filter(total -> total.item().equals(item)).mapToLong(StorageBoard.Total::count).sum();
    }

    @GameTest(template = "test_empty")
    public static void thePageIsSentOnlyYourOwnNetWithItsItemsCountedTogether(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Keeper");
        var visitor = WrightsGameTestsStorage.player(helper, "Peeker");
        var port = WrightsGameTestsStorage.port(helper, owner);
        port.setSwarm(Swarm.EMPTY.addUnit(Loadout.SCOUT, "Ada").addUnit(Loadout.SCOUT, "Bo"));
        GlobalPos home = GlobalPos.of(helper.getLevel().dimension(), port.getBlockPos());
        WrightsGameTestsStorage.barrel(helper, STORE, new ItemStack(Items.COBBLESTONE, 8), new ItemStack(Items.DIRT, 4));
        WrightsGameTestsStorage.barrel(helper, DUMP, new ItemStack(Items.COBBLESTONE, 5), new ItemStack(Items.COAL, 3));
        WrightsGameTestsStorage.barrel(helper, OTHER, new ItemStack(Items.DIAMOND, 9));
        tag(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.remember(List.of()));
        tag(helper, owner, DUMP, ChestRole.DUMP, null);
        // The visitor's chest stands in the owner's port area, and is in the visitor's personal net.
        tag(helper, visitor, OTHER, ChestRole.STORAGE, null);

        var view = StorageBoards.view(owner, Optional.of(home), false, 0);
        helper.assertTrue(view.port().equals(Optional.of(home)) && view.nets().equals(List.of(home)) && !view.personal(), "The nets are " + view.nets() + ", personal " + view.personal());
        helper.assertTrue(view.rows().size() == 2, "The owner is sent " + view.rows());
        var store = view.rows().stream().filter(row -> row.pos().equals(at(helper, STORE))).findFirst().orElseThrow();
        helper.assertTrue(store.role() == ChestRole.STORAGE && store.block().equals(BARREL) && store.used() == 2 && store.slots() == 27 && store.reachable()
                && store.filter().items().equals(Set.of(COBBLE, DIRT)) && store.name().isEmpty(), "The storage row is " + store);
        helper.assertTrue(count(view, COBBLE) == 13 && count(view, DIRT) == 4 && count(view, COAL) == 3, "The totals are " + view.totals());
        helper.assertTrue(count(view, ResourceLocation.parse("minecraft:diamond")) == 0, "Another player's diamonds are counted");
        helper.assertTrue(view.totals().getFirst().item().equals(COBBLE) && view.page() == 0 && view.pages() == 1, "The most is not first: " + view.totals());
        helper.assertTrue(view.wrights() == 2 && view.carrying() == 0, view.carrying() + " of " + view.wrights() + " wrights carrying");

        // From the menu the server picks the port; a page past the end is the last one.
        var picked = StorageBoards.ask(owner, new StoragePayloads.PageAsk(Optional.empty(), true, 7));
        helper.assertTrue(picked.port().equals(Optional.of(home)) && picked.rows().size() == 2 && picked.page() == 0, "Auto gave " + picked.port());

        // The visitor sees nothing of the owner's port, and their own chest in their personal net.
        var peek = StorageBoards.view(visitor, Optional.of(home), false, 0);
        helper.assertTrue(peek.rows().isEmpty() && peek.totals().isEmpty() && peek.wrights() == 0 && peek.noRoom().isEmpty() && peek.nets().isEmpty() && peek.personal(),
                "The visitor is sent " + peek);
        var own = StorageBoards.view(visitor, Optional.empty(), true, 0);
        helper.assertTrue(own.port().isEmpty() && own.rows().size() == 1 && own.rows().getFirst().pos().equals(at(helper, OTHER))
                && count(own, ResourceLocation.parse("minecraft:diamond")) == 9, "The visitor's own net is " + own);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void whatNoChestTakesIsNamedUntilAChestTakesIt(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Sorter");
        var port = WrightsGameTestsStorage.port(helper, owner);
        GlobalPos home = GlobalPos.of(helper.getLevel().dimension(), port.getBlockPos());
        WrightsGameTestsStorage.barrel(helper, STORE, new ItemStack(Items.DIRT, 4));
        WrightsGameTestsStorage.barrel(helper, DUMP, new ItemStack(Items.DIRT, 5), new ItemStack(Items.COAL, 3), new ItemStack(Items.COAL, 7));
        tag(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.pick(List.of(DIRT), List.of()));
        tag(helper, owner, DUMP, ChestRole.DUMP, null);
        var view = StorageBoards.view(owner, Optional.of(home), false, 0);
        helper.assertTrue(view.noRoom().equals(List.of(new StorageBoard.Stuck(COAL, 10))), "Nowhere to go: " + view.noRoom());
        // The chest is told to take coal too.
        helper.assertTrue(StorageBoards.toggle(owner, new StoragePayloads.PageToggle(at(helper, STORE), COAL)).ok(), "Could not add coal");
        helper.assertTrue(StorageBoards.view(owner, Optional.of(home), false, 0).noRoom().isEmpty(), "Coal still has nowhere to go");
        // With no chest left to take anything, everything in the dump waits.
        helper.assertTrue(StorageBoards.set(owner, new PageSet(at(helper, STORE), PageSet.REMOVE, 0)).ok(), "Could not remove the tag");
        var all = StorageBoards.view(owner, Optional.of(home), false, 0).noRoom();
        helper.assertTrue(all.equals(List.of(new StorageBoard.Stuck(COAL, 10), new StorageBoard.Stuck(DIRT, 5))), "Nowhere to go: " + all);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aChestIsRenamedOrderedAndUntaggedFromThePageByItsOwnerOnly(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Namer");
        var visitor = WrightsGameTestsStorage.player(helper, "Meddler");
        WrightsGameTestsStorage.port(helper, owner);
        WrightsGameTestsStorage.barrel(helper, STORE);
        tag(helper, owner, STORE, ChestRole.STORAGE, null);
        GlobalPos pos = at(helper, STORE);
        StorageLedger ledger = StorageLedger.get(level.getServer());

        // No controller in hand, and far away: the page works from anywhere, on your own chests.
        owner.setPos(pos.pos().getX() + 500.5D, pos.pos().getY(), pos.pos().getZ());
        var named = StorageBoards.rename(owner, new StoragePayloads.PageRename(pos, "  Ores\nand \u0007ingots  "));
        helper.assertTrue(named.ok() && named.tag().name().equals("Oresand ingots") && ledger.tag(pos).name().equals("Oresand ingots"), "The name is '" + ledger.tag(pos).name() + "'");
        var longName = StorageBoards.rename(owner, new StoragePayloads.PageRename(pos, "n".repeat(200)));
        helper.assertTrue(longName.ok() && ledger.tag(pos).name().length() == ChestTag.MAX_NAME, "A long name was kept at " + ledger.tag(pos).name().length());
        helper.assertTrue(StorageBoards.rename(owner, new StoragePayloads.PageRename(pos, "")).ok() && ledger.tag(pos).name().isEmpty(), "An empty name did not clear it");

        var priority = StorageBoards.set(owner, new PageSet(pos, PageSet.PRIORITY, 7));
        helper.assertTrue(priority.ok() && ledger.tag(pos).priority() == 7, "Priority gave " + priority.outcome());
        helper.assertTrue(StorageBoards.set(owner, new PageSet(pos, PageSet.PRIORITY, -5000)).tag().priority() == -99, "Priority was not held to its range");
        helper.assertTrue(StorageBoards.set(owner, new PageSet(pos, 77, 0)).outcome() == Outcome.NO_ACCESS && ledger.tag(pos) != null, "An unknown action did something");

        helper.assertTrue(StorageBoards.rename(visitor, new StoragePayloads.PageRename(pos, "Mine now")).outcome() == Outcome.NOT_YOURS, "Another player renamed the chest");
        helper.assertTrue(StorageBoards.set(visitor, new PageSet(pos, PageSet.PRIORITY, 3)).outcome() == Outcome.NOT_YOURS, "Another player set the priority");
        helper.assertTrue(StorageBoards.set(visitor, PageSet.mode(pos, ChestFilter.Mode.ANY)).outcome() == Outcome.NOT_YOURS, "Another player set what it takes");
        helper.assertTrue(StorageBoards.toggle(visitor, new StoragePayloads.PageToggle(pos, DIRT)).outcome() == Outcome.NOT_YOURS, "Another player picked an item");
        helper.assertTrue(StorageBoards.set(visitor, new PageSet(pos, PageSet.REMOVE, 0)).outcome() == Outcome.NOT_YOURS, "Another player removed the tag");
        var kept = ledger.tag(pos);
        helper.assertTrue(kept != null && kept.priority() == -99 && kept.name().isEmpty() && kept.ownedBy(owner.getUUID()), "The tag changed: " + kept);

        helper.assertTrue(StorageBoards.set(owner, new PageSet(pos, PageSet.REMOVE, 0)).ok() && ledger.tag(pos) == null, "The owner could not remove the tag");
        helper.assertTrue(StorageBoards.set(owner, new PageSet(pos, PageSet.REMOVE, 0)).outcome() == Outcome.NO_TAG, "Removing a tag that is gone was not refused");
        helper.assertTrue(StorageBoards.rename(owner, new StoragePayloads.PageRename(pos, "Ghost")).outcome() == Outcome.NO_TAG, "A chest with no tag was renamed");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void whatAStorageChestTakesIsSetFromThePage(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Picker");
        WrightsGameTestsStorage.port(helper, owner);
        WrightsGameTestsStorage.barrel(helper, STORE, new ItemStack(Items.COBBLESTONE, 8));
        WrightsGameTestsStorage.barrel(helper, DUMP);
        tag(helper, owner, STORE, ChestRole.STORAGE, null);
        tag(helper, owner, DUMP, ChestRole.DUMP, null);
        GlobalPos pos = at(helper, STORE);
        StorageLedger ledger = StorageLedger.get(level.getServer());

        // From Any, picking starts with what lies in the chest.
        var pick = StorageBoards.set(owner, PageSet.mode(pos, ChestFilter.Mode.PICK));
        helper.assertTrue(pick.ok() && ledger.tag(pos).filter().mode() == ChestFilter.Mode.PICK && ledger.tag(pos).filter().items().equals(Set.of(COBBLE)),
                "Pick gave " + ledger.tag(pos).filter());
        helper.assertTrue(StorageBoards.toggle(owner, new StoragePayloads.PageToggle(pos, DIRT)).ok()
                && ledger.tag(pos).filter().items().equals(Set.of(COBBLE, DIRT)), "Adding dirt gave " + ledger.tag(pos).filter());
        helper.assertTrue(StorageBoards.toggle(owner, new StoragePayloads.PageToggle(pos, COBBLE)).ok()
                && ledger.tag(pos).filter().items().equals(Set.of(DIRT)), "Dropping cobblestone gave " + ledger.tag(pos).filter());
        helper.assertTrue(StorageBoards.toggle(owner, new StoragePayloads.PageToggle(pos, ResourceLocation.parse("wrights:no_such_item"))).outcome() == Outcome.NO_TAG,
                "An item that does not exist was picked");
        // Pick again keeps the list.
        helper.assertTrue(StorageBoards.set(owner, PageSet.mode(pos, ChestFilter.Mode.PICK)).ok() && ledger.tag(pos).filter().items().equals(Set.of(DIRT)), "Pick again lost the list");
        // Remember learns what lies in the chest at once, and picking then starts from that.
        var remember = StorageBoards.set(owner, PageSet.mode(pos, ChestFilter.Mode.REMEMBER));
        helper.assertTrue(remember.ok() && remember.tag().filter().mode() == ChestFilter.Mode.REMEMBER && remember.tag().filter().items().equals(Set.of(COBBLE)),
                "Remember gave " + remember.tag().filter());
        helper.assertTrue(StorageBoards.toggle(owner, new StoragePayloads.PageToggle(pos, DIRT)).outcome() == Outcome.NO_TAG, "An item was picked for a chest that remembers");
        helper.assertTrue(StorageBoards.set(owner, PageSet.mode(pos, ChestFilter.Mode.PICK)).ok() && ledger.tag(pos).filter().items().equals(Set.of(COBBLE)),
                "Picking after remembering gave " + ledger.tag(pos).filter());
        helper.assertTrue(StorageBoards.set(owner, PageSet.mode(pos, ChestFilter.Mode.ANY)).ok() && ledger.tag(pos).filter().equals(ChestFilter.any()), "Any did not clear the filter");
        // Only a storage chest has a filter to set.
        GlobalPos dump = at(helper, DUMP);
        helper.assertTrue(StorageBoards.set(owner, PageSet.mode(dump, ChestFilter.Mode.PICK)).outcome() == Outcome.NO_TAG, "A dump chest was given a filter");
        helper.assertTrue(StorageBoards.toggle(owner, new StoragePayloads.PageToggle(dump, DIRT)).ok(), "No item can be picked for a chest that is emptied");
        helper.assertTrue(ledger.tag(dump).role() == ChestRole.DUMP && ledger.tag(dump).out() != null && ledger.tag(dump).out().items().equals(Set.of(DIRT)), "The dump chest has not that pick: " + ledger.tag(dump));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aRequestChestIsSetFromThePageAndItsNameGoesOnItsTag(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Asker");
        var visitor = WrightsGameTestsStorage.player(helper, "Taker");
        WrightsGameTestsStorage.port(helper, owner);
        WrightsGameTestsStorage.barrel(helper, STORE);
        WrightsGameTestsStorage.barrel(helper, DUMP);
        tag(helper, owner, STORE, ChestRole.REQUEST, null);
        tag(helper, owner, DUMP, ChestRole.DUMP, null);
        GlobalPos pos = at(helper, STORE);
        StorageLedger ledger = StorageLedger.get(helper.getLevel().getServer());

        helper.assertTrue(StorageBoards.want(owner, new StoragePayloads.PageWant(pos, COAL, 64)).ok() && ledger.tag(pos).filter().wanted().equals(java.util.Map.of(COAL, 64)),
                "Asking for coal gave " + ledger.tag(pos).filter());
        helper.assertTrue(StorageBoards.want(owner, new StoragePayloads.PageWant(pos, DIRT, 5)).ok() && StorageBoards.want(owner, new StoragePayloads.PageWant(pos, COAL, 48)).ok()
                && ledger.tag(pos).filter().wanted().equals(java.util.Map.of(COAL, 48, DIRT, 5)), "Two lines gave " + ledger.tag(pos).filter());
        helper.assertTrue(StorageBoards.want(owner, new StoragePayloads.PageWant(pos, COAL, 0)).ok() && ledger.tag(pos).filter().wanted().equals(java.util.Map.of(DIRT, 5)),
                "Zero did not take the line away: " + ledger.tag(pos).filter());
        helper.assertTrue(StorageBoards.want(visitor, new StoragePayloads.PageWant(pos, COAL, 9)).outcome() == Outcome.NOT_YOURS, "A visitor set a request");
        helper.assertTrue(StorageBoards.want(owner, new StoragePayloads.PageWant(pos, ResourceLocation.parse("wrights:no_such_item"), 9)).outcome() == Outcome.NO_TAG,
                "An item that does not exist was asked for");
        helper.assertTrue(StorageBoards.want(owner, new StoragePayloads.PageWant(at(helper, DUMP), COAL, 9)).outcome() == Outcome.NO_TAG, "A dump chest was given a request");
        helper.assertTrue(ledger.tag(pos).filter().wanted().equals(java.util.Map.of(DIRT, 5)) && ledger.tag(pos).role() == ChestRole.REQUEST, "The request changed: " + ledger.tag(pos));

        // The name goes out with the tags the client draws over the chests.
        helper.assertTrue(StorageBoards.rename(owner, new StoragePayloads.PageRename(pos, "Fuel box")).ok(), "Could not name the chest");
        var names = com.wrights.logistics.StorageSync.near(owner).stream().filter(tag -> tag.pos().equals(pos.pos())).map(StoragePayloads.TagView::name).toList();
        helper.assertTrue(names.equals(List.of("Fuel box")), "The tag's name is " + names);
        helper.succeed();
    }

    /** A carried chest set down right under a solid block cannot be opened there. Its tag goes on all the same. */
    @GameTest(template = "test_empty")
    public static void aTagIsPutOnAChestThatIsBlockedAndTheChestIsOutOfReachUntilItIsFreed(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Setter");
        WrightsGameTestsStorage.port(helper, owner);
        WrightsGameTestsStorage.barrel(helper, STORE);
        tag(helper, owner, STORE, ChestRole.STORAGE, null);
        var data = StorageNets.takeTag(level, helper.absolutePos(STORE));
        BlockPos spot = helper.absolutePos(DUMP);
        level.setBlockAndUpdate(spot, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(spot.above(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        helper.assertTrue(StorageNets.putTag(level, spot, data), "The tag was refused on a chest under a solid block");
        GlobalPos at = GlobalPos.of(level.dimension(), spot);
        StorageLedger ledger = StorageLedger.get(level.getServer());
        helper.assertTrue(ledger.tag(at) != null && ledger.tag(at).role() == ChestRole.STORAGE && !com.wrights.logistics.StorageIndex.of(at).reachable(),
                "A blocked chest has the tag " + ledger.tag(at) + " and counts as reachable: " + com.wrights.logistics.StorageIndex.of(at).reachable());
        level.setBlockAndUpdate(spot.above(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        helper.assertTrue(com.wrights.logistics.StorageIndex.look(level.getServer(), ledger, at) != null && com.wrights.logistics.StorageIndex.of(at).reachable(), "The freed chest is not reachable");
        // A block that holds no items at all is still refused.
        level.setBlockAndUpdate(spot.above(2), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        helper.assertTrue(!StorageNets.putTag(level, spot.above(2), data) && ledger.tag(GlobalPos.of(level.dimension(), spot.above(2))) == null,
                "A tag went on a block of stone");
        ledger.remove(at);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aTagIsTakenOffAChestAsDataAndPutOnAnotherWithEverythingKept(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Mover");
        var port = WrightsGameTestsStorage.port(helper, owner);
        GlobalPos home = GlobalPos.of(level.dimension(), port.getBlockPos());
        BlockPos next = STORE.above(2);
        WrightsGameTestsStorage.barrel(helper, STORE);
        WrightsGameTestsStorage.barrel(helper, DUMP);
        WrightsGameTestsStorage.barrel(helper, next);
        tag(helper, owner, STORE, ChestRole.REQUEST, null);
        tag(helper, owner, DUMP, ChestRole.DUMP, null);
        GlobalPos old = at(helper, STORE);
        StorageLedger ledger = StorageLedger.get(level.getServer());
        helper.assertTrue(StorageBoards.want(owner, new StoragePayloads.PageWant(old, COAL, 48)).ok()
                && StorageBoards.rename(owner, new StoragePayloads.PageRename(old, "Fuel box")).ok()
                && StorageBoards.set(owner, new PageSet(old, PageSet.PRIORITY, 3)).ok(), "Could not set the chest up");
        // One haul on its way to fetch from the chest, one carrying to it, and one that has nothing to do with it.
        var fetching = new com.wrights.logistics.HaulTrip(java.util.UUID.randomUUID(), home, java.util.UUID.randomUUID(), old, at(helper, DUMP), Items.COAL, 4, level.getGameTime());
        var bringing = new com.wrights.logistics.HaulTrip(java.util.UUID.randomUUID(), home, java.util.UUID.randomUUID(), at(helper, DUMP), old, Items.COAL, 4, level.getGameTime());
        var other = new com.wrights.logistics.HaulTrip(java.util.UUID.randomUUID(), home, java.util.UUID.randomUUID(), at(helper, DUMP), at(helper, next), Items.COAL, 4, level.getGameTime());
        ledger.addTrip(fetching);
        ledger.addTrip(bringing);
        ledger.addTrip(other);

        var data = StorageNets.takeTag(level, old.pos());
        helper.assertTrue(Nbt.getInt(data, "v") == 1 && ledger.tag(old) == null, "Taking gave " + data + " and left " + ledger.tag(old));
        helper.assertTrue(ledger.trip(fetching.id()) == null && ledger.trip(bringing.id()) == null && ledger.trip(other.id()) != null, "Hauls left: " + ledger.trips().size());
        ledger.removeTrip(other.id());
        helper.assertTrue(StorageNets.takeTag(level, old.pos()).isEmpty(), "A chest without a tag gave one");

        helper.assertTrue(!StorageNets.putTag(level, helper.absolutePos(DUMP), data) && ledger.tag(at(helper, DUMP)).role() == ChestRole.DUMP, "A tagged chest was given another tag");
        helper.assertTrue(!StorageNets.putTag(level, helper.absolutePos(next.above()), data), "Air was tagged");
        helper.assertTrue(!StorageNets.putTag(level, helper.absolutePos(next), new net.minecraft.nbt.CompoundTag()), "Empty data made a tag");
        var newer = data.copy();
        newer.putInt("v", 99);
        var broken = data.copy();
        broken.putString("role", "no_such_role");
        helper.assertTrue(!StorageNets.putTag(level, helper.absolutePos(next), newer) && !StorageNets.putTag(level, helper.absolutePos(next), broken)
                && ledger.tag(at(helper, next)) == null, "Data that cannot be read made a tag");

        helper.assertTrue(StorageNets.putTag(level, helper.absolutePos(next), data), "The tag was not put on the new chest");
        ChestTag moved = ledger.tag(at(helper, next));
        helper.assertTrue(moved != null && moved.role() == ChestRole.REQUEST && moved.filter().wanted().equals(java.util.Map.of(COAL, 48)) && moved.priority() == 3
                && moved.name().equals("Fuel box") && moved.owner().equals(owner.getUUID()) && home.equals(moved.port()) && !moved.bound(), "The moved tag is " + moved);
        helper.assertTrue(!StorageNets.putTag(level, helper.absolutePos(next), data), "The same chest was tagged twice");
        helper.succeed();
    }
}
