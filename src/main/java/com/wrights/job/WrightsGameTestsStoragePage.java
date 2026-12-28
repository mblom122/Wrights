package com.wrights.job;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.DigitalItems;
import com.wrights.logistics.DigitalMember;
import com.wrights.logistics.OwnedCounts;
import com.wrights.logistics.StorageBoard;
import com.wrights.logistics.StorageBoards;
import com.wrights.logistics.StorageEdits;
import com.wrights.logistics.StorageIndex;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageNets.Outcome;
import com.wrights.logistics.StorageNets.Result;
import com.wrights.network.StoragePayloads;
import com.wrights.network.StoragePayloads.PageSet;
import com.wrights.research.Research;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalNetworks;

/**
 * What the Storage page asks of the server: a chest's role, who may change what, the counts for the front page, and the
 * player's one digital storage. The tests with a network need AE2 or Refined Storage and pass at once without them.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsStoragePage {
    private static final ResourceLocation COBBLE = ResourceLocation.parse("minecraft:cobblestone");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final ResourceLocation PLANKS = ResourceLocation.parse("minecraft:planks");
    private static final BlockPos STORE = new BlockPos(2, 1, 0);
    private static final BlockPos DUMP = new BlockPos(1, 1, 0);
    private static final int JOIN_TICKS = 100;

    private static GlobalPos at(GameTestHelper helper, BlockPos relative) {
        return GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(relative));
    }

    private static StorageLedger ledger(GameTestHelper helper) {
        return StorageLedger.get(helper.getLevel().getServer());
    }

    private static void tag(GameTestHelper helper, ServerPlayer player, BlockPos relative, ChestRole role, ChestFilter filter) {
        var result = StorageNets.tag(player, helper.getLevel(), helper.absolutePos(relative), role, filter);
        helper.assertTrue(result.ok(), "Could not tag " + relative + ": " + result.outcome());
    }

    /** Every change to a chest that the page can ask for, but taking the tag away. */
    private static Map<String, java.util.function.Function<ServerPlayer, Result>> changes(GlobalPos pos) {
        return Map.of(
                "name", player -> StorageBoards.rename(player, new StoragePayloads.PageRename(pos, "Changed")),
                "priority", player -> StorageBoards.set(player, new PageSet(pos, PageSet.PRIORITY, 9)),
                "role", player -> StorageBoards.set(player, PageSet.role(pos, ChestRole.DUMP)),
                "mode", player -> StorageBoards.set(player, PageSet.mode(pos, ChestFilter.Mode.ANY)),
                "item", player -> StorageBoards.toggle(player, new StoragePayloads.PageToggle(pos, COAL)),
                "rule", player -> StorageBoards.rule(player, StoragePayloads.RuleEdit.notThis(pos, COBBLE)),
                "color", player -> StorageBoards.label(player, StoragePayloads.LabelSet.color(pos, 14)),
                "picture", player -> StorageBoards.label(player, StoragePayloads.LabelSet.icon(pos, COAL)),
                "sort", player -> StorageBoards.sort(player, new StoragePayloads.SortAsk(pos, true)));
    }

    private static void refused(GameTestHelper helper, ServerPlayer player, GlobalPos pos, Outcome why, String who) {
        ChestTag before = ledger(helper).tag(pos);
        changes(pos).forEach((what, change) -> {
            Outcome outcome = change.apply(player).outcome();
            helper.assertTrue(outcome == why, who + " asked for another " + what + " and got " + outcome + ", not " + why);
            helper.assertTrue(before.equals(ledger(helper).tag(pos)), who + " changed the " + what);
        });
    }

    @GameTest(template = "test_empty")
    public static void nobodyChangesAChestTheyMayNotTouch(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "PageOwner");
        var visitor = WrightsGameTestsStorage.player(helper, "PageVisitor");
        WrightsGameTestsStorage.port(helper, owner);
        WrightsGameTestsStorage.barrel(helper, STORE, new ItemStack(Items.COBBLESTONE, 4));
        tag(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of()));
        GlobalPos pos = at(helper, STORE);
        PageSet remove = new PageSet(pos, PageSet.REMOVE, 0);

        refused(helper, visitor, pos, Outcome.NOT_YOURS, "Another player");
        helper.assertTrue(StorageBoards.set(visitor, remove).outcome() == Outcome.NOT_YOURS && ledger(helper).tag(pos) != null, "Another player took the tag away");

        owner.gameMode.changeGameModeForPlayer(GameType.SPECTATOR);
        refused(helper, owner, pos, Outcome.LOOK_ONLY, "A spectator");
        helper.assertTrue(StorageBoards.set(owner, remove).outcome() == Outcome.LOOK_ONLY && ledger(helper).tag(pos) != null, "A spectator took the tag away");
        owner.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);

        // Blocks the owner may not use, as under spawn protection: the world border is set far away and back within this tick.
        var border = level.getWorldBorder();
        var old = border.createSettings();
        try {
            border.setCenter(pos.pos().getX() + 5000.0D, pos.pos().getZ());
            border.setSize(16.0D);
            helper.assertTrue(!level.mayInteract(owner, pos.pos()), "The chest can still be used");
            refused(helper, owner, pos, Outcome.NO_ACCESS, "An owner who may not use the block");
            // The tag is the player's own, and can always be taken away.
            helper.assertTrue(StorageBoards.set(owner, remove).ok() && ledger(helper).tag(pos) == null, "The owner cannot take their own tag away");
        } finally {
            border.applySettings(old);
        }
        helper.assertTrue(level.mayInteract(owner, pos.pos()), "The world border was not put back");
        tag(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of()));
        changes(pos).forEach((what, change) -> {
            // The role is changed last below: as a dump chest it has no filter.
            helper.assertTrue(what.equals("role") || what.equals("mode") || change.apply(owner).ok(), "The owner cannot change the " + what);
        });
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aChestsRoleIsChangedFromThePageAndItsOldRulesComeBackWithTheOldRole(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "RoleOwner");
        var port = WrightsGameTestsStorage.port(helper, owner);
        GlobalPos home = GlobalPos.of(level.dimension(), port.getBlockPos());
        WrightsGameTestsStorage.barrel(helper, STORE);
        tag(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of()));
        GlobalPos pos = at(helper, STORE);
        StorageBoards.rename(owner, new StoragePayloads.PageRename(pos, "Stones"));
        StorageBoards.set(owner, new PageSet(pos, PageSet.PRIORITY, 4));

        var asked = StorageBoards.set(owner, PageSet.role(pos, ChestRole.REQUEST));
        ChestTag now = ledger(helper).tag(pos);
        helper.assertTrue(asked.ok() && now.role() == ChestRole.REQUEST && now.name().equals("Stones") && now.priority() == 4 && home.equals(now.port()), "The new role gave " + now);
        helper.assertTrue(StorageBoards.want(owner, new StoragePayloads.PageWant(pos, COAL, 32)).ok(), "Nothing can be asked for");
        helper.assertTrue(StorageBoards.set(owner, PageSet.role(pos, ChestRole.STORAGE)).ok() && ledger(helper).tag(pos).filter().items().equals(java.util.Set.of(COBBLE)),
                "The rules are gone: " + ledger(helper).tag(pos).filter());
        helper.assertTrue(StorageBoards.set(owner, PageSet.role(pos, ChestRole.REQUEST)).ok() && ledger(helper).tag(pos).filter().wanted().equals(Map.of(COAL, 32)),
                "What was asked for is gone: " + ledger(helper).tag(pos).filter());

        helper.assertTrue(StorageBoards.set(owner, new PageSet(pos, PageSet.ROLE, 99)).outcome() == Outcome.NO_ACCESS, "A role there is none of was taken");
        // A barrel is no machine. Which refusal comes first depends on whether research is needed here.
        Outcome machine = StorageBoards.set(owner, PageSet.role(pos, ChestRole.MACHINE)).outcome();
        helper.assertTrue(machine == (Research.has(owner, StorageEdits.MACHINES) ? Outcome.NOT_MACHINE : Outcome.NEEDS_MACHINES), "A barrel as a machine gave " + machine);
        // One of the mod's own chests has its role built in.
        BlockPos fixed = helper.absolutePos(DUMP);
        level.setBlockAndUpdate(fixed, ModBlocks.roleChest(ChestRole.DUMP).get().defaultBlockState());
        tag(helper, owner, DUMP, ChestRole.DUMP, null);
        helper.assertTrue(StorageBoards.set(owner, PageSet.role(at(helper, DUMP), ChestRole.SUPPLY)).outcome() == Outcome.ROLE_FIXED
                && ledger(helper).tag(at(helper, DUMP)).role() == ChestRole.DUMP, "A Dump Chest was made something else");
        // The block is gone: there is nothing to give a role.
        level.setBlockAndUpdate(pos.pos(), Blocks.STONE.defaultBlockState());
        if (ledger(helper).tag(pos) != null) {
            helper.assertTrue(StorageBoards.set(owner, PageSet.role(pos, ChestRole.SUPPLY)).outcome() == Outcome.NOT_STORAGE, "A stone was given a role");
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aTagCanBeKeptOutWithARule(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "NotTag");
        WrightsGameTestsStorage.port(helper, owner);
        WrightsGameTestsStorage.barrel(helper, STORE);
        tag(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of()));
        GlobalPos pos = at(helper, STORE);
        helper.assertTrue(StorageBoards.rule(owner, StoragePayloads.RuleEdit.notTag(pos, PLANKS)).ok()
                && ledger(helper).tag(pos).filter().rules().equals(List.of(ChestFilter.Rule.notTag(PLANKS), ChestFilter.Rule.take(COBBLE))),
                "The rules are " + ledger(helper).tag(pos).filter().rules());
        helper.assertTrue(StorageBoards.rule(owner, StoragePayloads.RuleEdit.notTag(pos, ResourceLocation.parse("wrights:no_such_tag"))).outcome() == Outcome.NO_TAG,
                "A tag that does not exist was made a rule");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theFrontPageIsToldOfThePlayersOwnChests(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Counter");
        var visitor = WrightsGameTestsStorage.player(helper, "NoChests");
        WrightsGameTestsStorage.port(helper, owner);
        WrightsGameTestsStorage.barrel(helper, STORE);
        WrightsGameTestsStorage.barrel(helper, DUMP);
        tag(helper, owner, STORE, ChestRole.STORAGE, null);
        tag(helper, owner, DUMP, ChestRole.DUMP, null);
        var counts = StorageBoards.counts(owner);
        helper.assertTrue(counts.chests() == 2 && counts.of(ChestRole.STORAGE) == 1 && counts.of(ChestRole.DUMP) == 1 && counts.nets() == 1 && !counts.digitalOut(), "The counts are " + counts);
        helper.assertTrue(StorageBoards.counts(visitor).chests() == 0 && StorageBoards.counts(visitor).nets() == 0, "Another player's chests are counted");
        var novice = net.neoforged.neoforge.common.util.FakePlayerFactory.get(helper.getLevel(), new com.mojang.authlib.GameProfile(UUID.randomUUID(), "CountNovice"));
        novice.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        helper.assertTrue(StorageBoards.counts(novice).equals(StorageBoard.Counts.NONE), "Chests are counted without the research for them");
        helper.succeed();
    }

    // ------------------------------------------------------------------ the player's one digital storage

    @GameTest(template = "test_empty", timeoutTicks = 300)
    public static void theDigitalStorageHasOneSwitchForAllOfAPlayersPorts(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var server = level.getServer();
        var owner = WrightsGameTestsStorage.player(helper, "OneSwitch");
        var stranger = WrightsGameTestsStorage.player(helper, "OwnSwitch");
        var first = WrightsGameTestsStorage.port(helper, owner);
        var link = WrightsGameTestsDigitalSeen.network(helper, owner);
        SchematicLibrary.get(server).setDigital(stranger.getUUID(), link);
        helper.runAfterDelay(JOIN_TICKS, () -> {
            var ledger = ledger(helper);
            GlobalPos one = GlobalPos.of(level.dimension(), first.getBlockPos());
            GlobalPos two = at(helper, new BlockPos(0, 2, 0));
            level.setBlockAndUpdate(two.pos(), ModBlocks.WRIGHTPORT.get().defaultBlockState());
            ((WrightportBlockEntity) level.getBlockEntity(two.pos())).assignOwner(owner.getUUID(), "OneSwitch");
            boolean ticked = ledger.storage(two).digital();

            helper.assertTrue(StorageBoards.digital(owner, new StoragePayloads.PageDigital(one, StoragePayloads.PageDigital.SWITCH, 1)) == Outcome.OK, "It was not switched on");
            helper.assertTrue(ledger.digital(one, owner.getUUID()).on() && ledger.digital(two, owner.getUUID()).on(), "Another port of the player's did not follow");
            helper.assertTrue(ledger.storage(two).digital() == ticked, "The ticks in the hangar changed");
            helper.assertTrue(!ledger.digital(two, stranger.getUUID()).on() && !ledger.digital(stranger.getUUID()).on(), "Another player's digital storage was switched on");
            // From the personal net, where there is no port.
            helper.assertTrue(StorageBoards.digital(owner, new StoragePayloads.PageDigital(null, StoragePayloads.PageDigital.PRIORITY, 6)) == Outcome.OK
                    && ledger.digital(one, owner.getUUID()).priority() == 6 && ledger.digital(two, owner.getUUID()).priority() == 6, "The priority is not the same at both ports");
            var row = StorageBoards.view(owner, Optional.empty(), false, 0).digital();
            helper.assertTrue(row.isPresent() && row.get().on() && row.get().priority() == 6 && row.get().reachable(), "The personal net shows " + row);
            // Kept with the world, for ports placed later too.
            var again = StorageLedger.load(ledger.save(new net.minecraft.nbt.CompoundTag(), level.registryAccess()), level.registryAccess());
            helper.assertTrue(again.digital(owner.getUUID()).equals(ledger.digital(owner.getUUID())) && again.digital(at(helper, new BlockPos(0, 9, 0)), owner.getUUID()).on(), "It was not saved");
            helper.assertTrue(StorageBoards.digital(owner, new StoragePayloads.PageDigital(null, StoragePayloads.PageDigital.SWITCH, 0)) == Outcome.OK
                    && !ledger.digital(one, owner.getUUID()).on() && !ledger.digital(two, owner.getUUID()).on(), "It is still on at a port");
            level.setBlockAndUpdate(two.pos(), Blocks.AIR.defaultBlockState());
            helper.succeed();
        });
    }

    /** A world from before the one switch: each port had its own, and one of them was on. */
    @GameTest(template = "test_empty")
    public static void aSwitchFromAnOlderWorldIsKeptForThePlayer(GameTestHelper helper) {
        var level = helper.getLevel();
        UUID owner = UUID.randomUUID();
        var old = new StorageLedger();
        old.setDigital(at(helper, STORE), DigitalMember.OFF.switched(owner, false));
        old.setDigital(at(helper, DUMP), DigitalMember.OFF.switched(owner, true).withPriority(owner, 3));
        var saved = old.save(new net.minecraft.nbt.CompoundTag(), level.registryAccess());
        saved.remove("digitalOwners");
        var read = StorageLedger.load(saved, level.registryAccess());
        helper.assertTrue(read.digital(owner).on() && read.digital(owner).priority() == 3, "The player's switch is " + read.digital(owner));
        helper.assertTrue(!read.digital(at(helper, STORE), owner).on() && read.digital(at(helper, DUMP), owner).on(), "A port changed by itself");
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 300)
    public static void theDigitalItemsAreReadOnceForEachOpeningAndNoChestIsCountedTwice(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "OneRead");
        var stranger = WrightsGameTestsStorage.player(helper, "NoRead");
        var port = WrightsGameTestsStorage.port(helper, owner);
        GlobalPos home = GlobalPos.of(level.dimension(), port.getBlockPos());
        // The network reads the chest at STORE, and not the one at DUMP.
        WrightsGameTestsStorage.barrel(helper, STORE, new ItemStack(Items.COBBLESTONE, 40));
        WrightsGameTestsStorage.barrel(helper, DUMP, new ItemStack(Items.COBBLESTONE, 5));
        var link = WrightsGameTestsDigitalSeen.network(helper, owner);
        helper.runAfterDelay(JOIN_TICKS, () -> {
            tag(helper, owner, STORE, ChestRole.STORAGE, null);
            tag(helper, owner, DUMP, ChestRole.SUPPLY, null);
            // So many kinds that they need more than one page. An AE2 cell holds 63 kinds, so both setups get what goes in.
            helper.assertTrue(DigitalNetworks.insert(owner, level, link, new ItemStack(Items.COAL, 30)) == 30, "The network took no coal");
            long held = DigitalNetworks.count(level, link, Items.COBBLESTONE);
            helper.assertTrue(held == 40, "The network does not see the chest: " + held);
            // A page before the first one is not answered.
            helper.assertTrue(DigitalItems.ask(owner, new StoragePayloads.DigitalAsk(1)) == null, "A later page was answered before the first");
            long before = DigitalNetworks.walks(link);
            var read = DigitalItems.ask(owner, new StoragePayloads.DigitalAsk(0));
            helper.assertTrue(read != null && read.state() == DigitalItems.State.READ && count(read.totals(), COBBLE) == 40 && count(read.totals(), COAL) == 30, "The network gave " + read);
            // Everything a page does while it is open: its other pages, its net once a second, and an impatient click.
            helper.assertTrue(DigitalItems.ask(owner, new StoragePayloads.DigitalAsk(1)) == null, "There is a page past the last one");
            helper.assertTrue(DigitalItems.ask(owner, new StoragePayloads.DigitalAsk(0)).stamp() == read.stamp(), "It was read again at once");
            StoragePayloads.PageView view = null;
            for (int i = 0; i < 5; i++) {
                view = StorageBoards.ask(owner, new StoragePayloads.PageAsk(Optional.of(home), false, 0));
            }
            helper.assertTrue(DigitalNetworks.walks(link) == before + 1, "One opening read the network " + (DigitalNetworks.walks(link) - before) + " times");
            helper.assertTrue(view.rows().size() == 2 && count(view.totals(), COBBLE) == 5, "The chest in the network is counted twice: " + view.totals());
            // The order of the lists to pick from counts the chests and the network together, each thing once.
            List<StorageBoard.Total> have = OwnedCounts.count(owner);
            helper.assertTrue(count(have, COBBLE) == 45 && count(have, COAL) == 30, "The lists to pick from are given " + have);
            // A player with no network of their own is told so, and nothing of this one.
            var none = DigitalItems.ask(stranger, new StoragePayloads.DigitalAsk(0));
            helper.assertTrue(none.state() == DigitalItems.State.NONE && none.totals().isEmpty(), "A stranger is shown " + none);
            // The network's block is gone: the page says that it gives no answer, and the chest counts by itself again.
            level.setBlockAndUpdate(link.pos().pos(), Blocks.AIR.defaultBlockState());
            helper.runAfterDelay(30, () -> {
                var gone = DigitalItems.ask(owner, new StoragePayloads.DigitalAsk(0));
                helper.assertTrue(gone.state() == DigitalItems.State.OFFLINE && gone.totals().isEmpty(), "A network that is gone gave " + gone);
                helper.assertTrue(count(StorageBoards.view(owner, Optional.of(home), false, 0).totals(), COBBLE) == 45, "The chest is not counted by itself again");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 100)
    public static void theListsToPickFromCountTheChestsAndTheBoundOneOnce(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "PickOwner");
        var stranger = WrightsGameTestsStorage.player(helper, "PickOther");
        WrightsGameTestsStorage.port(helper, owner);
        WrightsGameTestsStorage.barrel(helper, STORE, new ItemStack(Items.COBBLESTONE, 40));
        WrightsGameTestsStorage.barrel(helper, DUMP, new ItemStack(Items.COAL, 7));
        tag(helper, owner, STORE, ChestRole.STORAGE, null);
        StorageIndex.look(helper.getLevel().getServer(), ledger(helper), at(helper, STORE));
        SchematicLibrary books = SchematicLibrary.get(helper.getLevel().getServer());
        books.setSupply(owner.getUUID(), at(helper, DUMP));
        List<StorageBoard.Total> have = OwnedCounts.count(owner);
        helper.assertTrue(count(have, COBBLE) == 40 && count(have, COAL) == 7, "The chest with rules and the bound one gave " + have);
        // A bound chest that has rules too is not counted twice.
        books.setSupply(owner.getUUID(), at(helper, STORE));
        have = OwnedCounts.count(owner);
        helper.assertTrue(count(have, COBBLE) == 40 && count(have, COAL) == 0, "A bound chest with rules gave " + have);
        helper.assertTrue(OwnedCounts.count(stranger).isEmpty(), "Another player is told of these chests");
        helper.succeed();
    }

    private static long count(List<StorageBoard.Total> totals, ResourceLocation item) {
        return totals.stream().filter(total -> total.item().equals(item)).mapToLong(StorageBoard.Total::count).sum();
    }
}
