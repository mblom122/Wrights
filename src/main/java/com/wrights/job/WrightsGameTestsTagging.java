package com.wrights.job;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.item.ModItems;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestPlates;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.NetKey;
import com.wrights.logistics.StorageCommand;
import com.wrights.logistics.StorageEdits;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageNets.Outcome;
import com.wrights.logistics.StorageSync;
import com.wrights.network.StoragePayloads;
import com.wrights.platform.Players;

/** Tagging chests with the controller: what the server does with each thing a client may ask. Uses live Minecraft registries. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsTagging {
    private static final ResourceLocation COBBLE = ResourceLocation.parse("minecraft:cobblestone");
    private static final ResourceLocation DIRT = ResourceLocation.parse("minecraft:dirt");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final BlockPos CHEST = new BlockPos(2, 1, 0);

    /** A player standing in the test with a controller in hand. */
    private static ServerPlayer holder(GameTestHelper helper, String name) {
        var player = WrightsGameTestsStorage.player(helper, name);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        return player;
    }

    private static StoragePayloads.SetRole role(BlockPos pos, ChestRole role) {
        return new StoragePayloads.SetRole(pos, role);
    }

    @GameTest(template = "test_empty")
    public static void theControllerTagsRetagsAndUntags(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = holder(helper, "Tagger");
        var port = WrightsGameTestsStorage.port(helper, owner);
        var pos = helper.absolutePos(CHEST);
        WrightsGameTestsStorage.barrel(helper, CHEST, new ItemStack(Items.COBBLESTONE, 8));
        var tagged = StorageEdits.setRole(owner, role(pos, ChestRole.STORAGE));
        helper.assertTrue(tagged.ok() && tagged.tag().role() == ChestRole.STORAGE, "Tagging gave " + tagged.outcome());
        helper.assertTrue(NetKey.placed(net.minecraft.core.GlobalPos.of(level.dimension(), port.getBlockPos())).equals(tagged.tag().net()),
                "A chest in the owner's port area did not join that port's net");
        var picked = StorageEdits.setFilter(owner, new StoragePayloads.SetFilter(pos, ChestFilter.Mode.PICK, List.of(DIRT), List.of()));
        helper.assertTrue(picked.ok() && picked.tag().filter().items().equals(java.util.Set.of(DIRT)), "Pick gave " + picked.outcome());
        // The same role again keeps what the chest was told to take.
        var again = StorageEdits.setRole(owner, role(pos, ChestRole.STORAGE));
        helper.assertTrue(again.ok() && again.tag().filter().equals(picked.tag().filter()), "Setting the same role again lost the filter");
        var dump = StorageEdits.setRole(owner, role(pos, ChestRole.DUMP));
        helper.assertTrue(dump.ok() && dump.tag().role() == ChestRole.DUMP && !dump.tag().filter().locked(), "Retagging as dump gave " + dump.outcome());
        helper.assertTrue(StorageEdits.setRole(owner, role(pos, null)).ok() && StorageNets.tagAt(level, pos) == null, "No tag did not remove the tag");
        helper.assertTrue(StorageEdits.setRole(owner, role(pos, null)).outcome() == Outcome.NO_TAG, "Removing a tag that is not there was not refused");
        var stone = helper.absolutePos(new BlockPos(0, 1, 2));
        level.setBlockAndUpdate(stone, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        helper.assertTrue(StorageEdits.setRole(owner, role(stone, ChestRole.DUMP)).outcome() == Outcome.NOT_STORAGE, "Stone was tagged");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void onlyTheOwnerHoldingAControllerNearbyMayChangeATag(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = holder(helper, "Owner");
        var visitor = holder(helper, "Visitor");
        WrightsGameTestsStorage.port(helper, owner);
        var pos = helper.absolutePos(CHEST);
        WrightsGameTestsStorage.barrel(helper, CHEST);
        helper.assertTrue(StorageEdits.setRole(owner, role(pos, ChestRole.STORAGE)).ok(), "The owner could not tag");
        helper.assertTrue(StorageEdits.setRole(visitor, role(pos, ChestRole.DUMP)).outcome() == Outcome.NOT_YOURS, "Another player retagged the chest");
        helper.assertTrue(StorageEdits.setRole(visitor, role(pos, null)).outcome() == Outcome.NOT_YOURS, "Another player removed the tag");
        helper.assertTrue(StorageEdits.setFilter(visitor, new StoragePayloads.SetFilter(pos, ChestFilter.Mode.PICK, List.of(DIRT), List.of()))
                .outcome() == Outcome.NOT_YOURS, "Another player set the filter");
        helper.assertTrue(StorageEdits.setPriority(visitor, new StoragePayloads.SetPriority(pos, 5)).outcome() == Outcome.NOT_YOURS,
                "Another player set the priority");
        // Without the controller in hand nothing is changed, whoever asks.
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.assertTrue(StorageEdits.setRole(owner, role(pos, ChestRole.DUMP)).outcome() == Outcome.NO_ACCESS, "Tagged without a controller");
        helper.assertTrue(StorageEdits.setPriority(owner, new StoragePayloads.SetPriority(pos, 5)).outcome() == Outcome.NO_ACCESS,
                "Priority set without a controller");
        owner.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        // A chest far from the player was not clicked on by them.
        owner.setPos(pos.getX() + 200.5D, pos.getY(), pos.getZ());
        helper.assertTrue(StorageEdits.setRole(owner, role(pos, ChestRole.DUMP)).outcome() == Outcome.TOO_FAR, "Tagged from far away");
        helper.assertTrue(StorageEdits.setFilter(owner, new StoragePayloads.SetFilter(pos, ChestFilter.Mode.ANY, List.of(), List.of()))
                .outcome() == Outcome.TOO_FAR, "Filter set from far away");
        var tag = StorageNets.tagAt(level, pos);
        helper.assertTrue(tag != null && tag.role() == ChestRole.STORAGE && tag.priority() == 0 && tag.ownedBy(owner.getUUID()), "The tag changed: " + tag);
        helper.succeed();
    }

    /**
     * A tagged chest whose port was broken is not left behind. When it is next looked at it joins the owner's nearest
     * port that covers it, and their personal net when there is none, with all it had. A port set down later takes
     * it in, and it is emptied again with no new tag. A chest the player tagged with no port near stays as it was.
     */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aChestWhosePortIsGoneJoinsTheNextPortThatCoversIt(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var owner = holder(helper, "Mover");
        var ledger = com.wrights.logistics.StorageLedger.get(server);
        var apart = net.minecraft.core.GlobalPos.of(level.dimension(), helper.absolutePos(new BlockPos(1, 1, 2)));
        WrightsGameTestsStorage.barrel(helper, new BlockPos(1, 1, 2));
        helper.assertTrue(StorageNets.tag(owner, level, apart.pos(), ChestRole.STORAGE, null).ok() && ledger.tag(apart).port() == null, "Not tagged into the personal net");
        var port = WrightsGameTestsStorage.port(helper, owner);
        var home = port.getBlockPos();
        Container dump = WrightsGameTestsStorage.barrel(helper, CHEST, new ItemStack(Items.COBBLESTONE, 5));
        Container store = WrightsGameTestsStorage.barrel(helper, new BlockPos(2, 1, 2));
        var from = net.minecraft.core.GlobalPos.of(level.dimension(), helper.absolutePos(CHEST));
        var to = net.minecraft.core.GlobalPos.of(level.dimension(), helper.absolutePos(new BlockPos(2, 1, 2)));
        helper.assertTrue(StorageNets.tag(owner, level, from.pos(), ChestRole.DUMP, null).ok()
                && StorageNets.tag(owner, level, to.pos(), ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of())).ok()
                && StorageNets.setPriority(owner, level, to.pos(), 4, false).ok(), "Could not tag");
        ledger.put(ledger.tag(to).withName("Stone"));
        var before = ledger.tag(to);
        helper.assertTrue(before.port() != null && before.port().pos().equals(home), "The chest is not in the port's net: " + before);

        // The port is broken, and no other covers the chests.
        level.removeBlock(home, false);
        com.wrights.logistics.StorageIndex.look(server, ledger, from);
        com.wrights.logistics.StorageIndex.look(server, ledger, to);
        var alone = ledger.tag(to);
        helper.assertTrue(alone != null && alone.port() == null && ledger.tag(from) != null && ledger.tag(from).port() == null,
                "A chest is still in the net of a port that is gone: " + alone + " and " + ledger.tag(from));
        helper.assertTrue(alone.role() == before.role() && alone.filter().equals(before.filter()) && alone.priority() == 4 && alone.name().equals("Stone")
                && alone.label().equals(before.label()) && alone.owner().equals(before.owner()), "The tag changed: " + alone + ", was " + before);
        helper.assertTrue(ledger.tag(from).role() == ChestRole.DUMP && dump.countItem(Items.COBBLESTONE) == 5, "The dump chest changed");

        // A new port two blocks off, with a wright in it.
        var spot = helper.absolutePos(new BlockPos(0, 1, 2));
        level.setBlockAndUpdate(spot, com.wrights.block.ModBlocks.WRIGHTPORT.get().defaultBlockState());
        var next = (com.wrights.block.WrightportBlockEntity) level.getBlockEntity(spot);
        next.assignOwner(owner.getUUID(), Players.name(owner.getGameProfile()));
        next.setSwarm(next.swarm().addUnit());
        next.energyStorage().loadAmount(1000);
        var joined = net.minecraft.core.GlobalPos.of(level.dimension(), spot);
        helper.succeedWhen(() -> {
            // The game tells of a new port on the tick after it was set down.
            helper.assertTrue(joined.equals(ledger.tag(from).port()) && joined.equals(ledger.tag(to).port()), "The chests did not join the new port: " + ledger.tag(from) + " and " + ledger.tag(to));
            helper.assertTrue(ledger.tag(apart).port() == null, "A chest the player tagged with no port near was moved into the new port's net");
            helper.assertTrue(store.countItem(Items.COBBLESTONE) + dump.countItem(Items.COBBLESTONE) <= 5, "Cobblestone was made");
            helper.assertTrue(store.countItem(Items.COBBLESTONE) == 5 && dump.countItem(Items.COBBLESTONE) == 0, "The dump chest is not emptied: " + dump.countItem(Items.COBBLESTONE) + " left");
            var kept = ledger.tag(to);
            helper.assertTrue(kept.priority() == 4 && kept.name().equals("Stone") && kept.filter().equals(before.filter()), "The tag changed: " + kept);
        });
    }

    /** The player clicks the container and its screen opens, as the game tells the mod of it. */
    private static void open(ServerPlayer player, BlockPos pos, Container container, int id) {
        var menu = new ChestMenu(MenuType.GENERIC_9x3, id, player.getInventory(), container, 3);
        player.containerMenu = menu;
        ChestPlates.clicked(player, pos);
        ChestPlates.opened(player, menu);
    }

    /**
     * The button in an open chest opens what the chest takes, with no controller in hand. So the server lets the
     * owner set the tag of the chest they opened last, sends them its tag, and lets nothing else through.
     */
    @GameTest(template = "test_empty")
    public static void theChestAPlayerOpenedIsSetWithoutTheController(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = holder(helper, "Opener");
        var visitor = holder(helper, "Peeker");
        WrightsGameTestsStorage.port(helper, owner);
        var pos = helper.absolutePos(CHEST);
        var other = helper.absolutePos(new BlockPos(2, 1, 2));
        var plain = helper.absolutePos(new BlockPos(0, 1, 2));
        Container chest = WrightsGameTestsStorage.barrel(helper, CHEST);
        Container second = WrightsGameTestsStorage.barrel(helper, new BlockPos(2, 1, 2));
        Container untagged = WrightsGameTestsStorage.barrel(helper, new BlockPos(0, 1, 2));
        helper.assertTrue(StorageEdits.setRole(owner, role(pos, ChestRole.STORAGE)).ok() && StorageEdits.setRole(owner, role(other, ChestRole.STORAGE)).ok(), "The owner could not tag");
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        visitor.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        var filter = new StoragePayloads.SetFilter(pos, ChestFilter.Mode.PICK, List.of(DIRT), List.of());
        // Not opened yet: as before, nothing without the controller.
        helper.assertTrue(StorageEdits.setFilter(owner, filter).outcome() == Outcome.NO_ACCESS, "Filter set without a controller on a chest that was not opened");
        helper.assertTrue(!StorageSync.watching(owner), "Tags are sent to a player with no controller and no chest open");

        open(owner, pos, chest, 7);
        helper.assertTrue(StorageSync.watching(owner), "The tag of the open chest is not sent, so its button has nothing to show");
        helper.assertTrue(StorageEdits.setFilter(owner, filter).ok(), "The filter of the open chest could not be set without a controller");
        helper.assertTrue(StorageEdits.setPriority(owner, new StoragePayloads.SetPriority(pos, 5)).ok(), "The priority of the open chest could not be set");
        var tag = StorageNets.tagAt(level, pos);
        helper.assertTrue(tag != null && tag.filter().mode() == ChestFilter.Mode.PICK && tag.priority() == 5, "The tag is " + tag);
        // The settings open in a screen of their own, and the chest closes for it.
        ChestPlates.closed(owner);
        owner.containerMenu = owner.inventoryMenu;
        helper.assertTrue(StorageEdits.setPriority(owner, new StoragePayloads.SetPriority(pos, 6)).ok(), "Nothing can be set once the chest has closed for its settings");
        helper.assertTrue(StorageEdits.setRole(owner, role(pos, ChestRole.DUMP)).ok() && StorageEdits.setRole(owner, role(pos, ChestRole.STORAGE)).ok(), "The role could not be set");
        // Only that chest.
        helper.assertTrue(StorageEdits.setPriority(owner, new StoragePayloads.SetPriority(other, 5)).outcome() == Outcome.NO_ACCESS, "A chest that was not opened was set");
        // Another player who opens it sets nothing.
        open(visitor, pos, chest, 8);
        helper.assertTrue(!StorageSync.watching(visitor), "Another player is sent tags for opening the chest");
        helper.assertTrue(!StorageEdits.setPriority(visitor, new StoragePayloads.SetPriority(pos, 9)).ok() && StorageNets.tagAt(level, pos).priority() == 6, "Another player set the chest");
        // From far off it is not at hand.
        double x = owner.getX();
        owner.setPos(pos.getX() + 20.5D, pos.getY(), pos.getZ());
        helper.assertTrue(StorageEdits.setPriority(owner, new StoragePayloads.SetPriority(pos, 7)).outcome() == Outcome.NO_ACCESS, "Set from far away");
        helper.assertTrue(!StorageSync.watching(owner), "Tags are still sent from far away");
        owner.setPos(x, owner.getY(), owner.getZ());
        // Opening another chest moves it there.
        open(owner, other, second, 9);
        helper.assertTrue(StorageEdits.setPriority(owner, new StoragePayloads.SetPriority(other, 3)).ok(), "The chest opened now could not be set");
        helper.assertTrue(StorageEdits.setPriority(owner, new StoragePayloads.SetPriority(pos, 7)).outcome() == Outcome.NO_ACCESS, "The chest opened before was set");
        // A chest without a tag is tagged with the controller only, open or not. So is one whose tag was just taken off.
        open(owner, plain, untagged, 10);
        helper.assertTrue(StorageEdits.setRole(owner, role(plain, ChestRole.STORAGE)).outcome() == Outcome.NO_ACCESS && StorageNets.tagAt(level, plain) == null,
                "A chest was tagged without the controller");
        helper.assertTrue(!StorageSync.watching(owner), "Tags are sent for opening a chest without a tag");
        open(owner, other, second, 11);
        helper.assertTrue(StorageEdits.setRole(owner, role(other, null)).ok() && StorageNets.tagAt(level, other) == null, "The tag could not be taken off");
        helper.assertTrue(StorageEdits.setRole(owner, role(other, ChestRole.STORAGE)).outcome() == Outcome.NO_ACCESS, "Tagged again without the controller");
        helper.assertTrue(StorageNets.tagAt(level, pos).priority() == 6, "The first chest changed: " + StorageNets.tagAt(level, pos));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aChestInAnotherPlayersPortAreaJoinsYourOwnNet(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = holder(helper, "PortOwner");
        var visitor = holder(helper, "Guest");
        var port = WrightsGameTestsStorage.port(helper, owner);
        var pos = helper.absolutePos(CHEST);
        WrightsGameTestsStorage.barrel(helper, CHEST);
        var tagged = StorageEdits.setRole(visitor, role(pos, ChestRole.SUPPLY));
        helper.assertTrue(tagged.ok(), "A free chest could not be tagged: " + tagged.outcome());
        helper.assertTrue(tagged.tag().port() == null && NetKey.personal(visitor.getUUID()).equals(tagged.tag().net()),
                "The chest joined a port that is not the tagger's: " + tagged.tag());
        helper.assertTrue(StorageNets.netOfPort(level, port.getBlockPos()).chests().isEmpty(), "The other player's port net holds the chest");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void filtersAndRequestsAreCheckedByTheServer(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = holder(helper, "Sorter");
        WrightsGameTestsStorage.port(helper, owner);
        var pos = helper.absolutePos(CHEST);
        WrightsGameTestsStorage.barrel(helper, CHEST, new ItemStack(Items.COBBLESTONE, 8));
        var any = new StoragePayloads.SetFilter(pos, ChestFilter.Mode.ANY, List.of(), List.of());
        helper.assertTrue(StorageEdits.setFilter(owner, any).outcome() == Outcome.NO_TAG, "A filter was set on a chest with no tag");
        helper.assertTrue(StorageEdits.setRole(owner, role(pos, ChestRole.DUMP)).ok(), "Could not tag");
        helper.assertTrue(StorageEdits.setFilter(owner, any).outcome() == Outcome.NO_TAG, "A filter was set on a dump chest");
        helper.assertTrue(StorageEdits.setWant(owner, new StoragePayloads.SetWant(pos, COAL, 64)).outcome() == Outcome.NO_TAG,
                "A dump chest was made to ask for items");
        helper.assertTrue(StorageEdits.setRole(owner, role(pos, ChestRole.STORAGE)).ok(), "Could not retag");
        // Remember learns what lies in the chest at once.
        var remember = StorageEdits.setFilter(owner, new StoragePayloads.SetFilter(pos, ChestFilter.Mode.REMEMBER, List.of(DIRT), List.of()));
        helper.assertTrue(remember.ok() && remember.tag().filter().mode() == ChestFilter.Mode.REMEMBER
                && remember.tag().filter().items().equals(java.util.Set.of(COBBLE)), "Remember gave " + remember.tag());
        // A name the game does not know is left out of a pick.
        var pick = StorageEdits.setFilter(owner, new StoragePayloads.SetFilter(pos, ChestFilter.Mode.PICK,
                List.of(DIRT, ResourceLocation.parse("wrights:no_such_item")), List.of(ResourceLocation.parse("c:ores"))));
        helper.assertTrue(pick.ok() && pick.tag().filter().items().equals(java.util.Set.of(DIRT))
                && pick.tag().filter().tags().equals(java.util.Set.of(ResourceLocation.parse("c:ores"))), "Pick gave " + pick.tag());
        helper.assertTrue(StorageEdits.setFilter(owner, any).tag().filter().equals(ChestFilter.any()), "Any did not clear the filter");
        var priority = StorageEdits.setPriority(owner, new StoragePayloads.SetPriority(pos, 5000));
        helper.assertTrue(priority.ok() && priority.tag().priority() == 99, "Priority was not held to its range: " + priority.tag());
        helper.assertTrue(StorageEdits.setRole(owner, role(pos, ChestRole.REQUEST)).tag().priority() == 99, "Retagging lost the priority");
        var want = StorageEdits.setWant(owner, new StoragePayloads.SetWant(pos, COAL, 64));
        helper.assertTrue(want.ok() && want.tag().filter().wanted(COAL) == 64, "Asking for coal gave " + want.outcome());
        helper.assertTrue(StorageEdits.setWant(owner, new StoragePayloads.SetWant(pos, ResourceLocation.parse("wrights:no_such_item"), 3)).outcome()
                != Outcome.OK, "An item that does not exist was asked for");
        // The same role again keeps the lines; a count of zero takes one away.
        helper.assertTrue(StorageEdits.setRole(owner, role(pos, ChestRole.REQUEST)).tag().filter().wanted(COAL) == 64, "Retagging lost the request");
        var none = StorageEdits.setWant(owner, new StoragePayloads.SetWant(pos, COAL, 0));
        helper.assertTrue(none.ok() && none.tag().filter().wanted().isEmpty(), "Zero did not remove the line");
        helper.assertTrue(StorageNets.tagAt(level, pos).role() == ChestRole.REQUEST, "The chest is no longer a request chest");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aPickedListWithATagTheGameDoesNotHaveOrTooManyNamesIsRefusedWhole(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = holder(helper, "Strict");
        WrightsGameTestsStorage.port(helper, owner);
        var pos = helper.absolutePos(CHEST);
        WrightsGameTestsStorage.barrel(helper, CHEST, new ItemStack(Items.COBBLESTONE, 8));
        helper.assertTrue(StorageEdits.setRole(owner, role(pos, ChestRole.STORAGE)).ok(), "Could not tag");
        ChestFilter before = StorageNets.tagAt(level, pos).filter();
        // One tag the game does not have among good names: nothing of the list is kept.
        var unknown = StorageEdits.setFilter(owner, new StoragePayloads.SetFilter(pos, ChestFilter.Mode.PICK, List.of(DIRT),
                List.of(ResourceLocation.parse("c:ores"), ResourceLocation.parse("wrights:" + "x".repeat(200)))));
        helper.assertTrue(!unknown.ok() && StorageNets.tagAt(level, pos).filter().equals(before), "A tag that does not exist was kept: " + StorageNets.tagAt(level, pos).filter().rules().size());
        // More names than a list holds when it is made rule by rule.
        List<ResourceLocation> many = new java.util.ArrayList<>();
        for (var item : net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet()) {
            if (many.size() < ChestFilter.MAX_RULES) {
                many.add(item);
            }
        }
        var tooMany = StorageEdits.setFilter(owner, new StoragePayloads.SetFilter(pos, ChestFilter.Mode.PICK, many, List.of(ResourceLocation.parse("c:ores"))));
        helper.assertTrue(!tooMany.ok() && StorageNets.tagAt(level, pos).filter().equals(before), "A list of " + (many.size() + 1) + " names was kept");
        var full = StorageEdits.setFilter(owner, new StoragePayloads.SetFilter(pos, ChestFilter.Mode.PICK, many.subList(1, many.size()), List.of(ResourceLocation.parse("c:ores"))));
        helper.assertTrue(full.ok() && full.tag().filter().rules().size() == ChestFilter.MAX_RULES, "A full list was not taken: " + full.outcome());
        // The command has the same cap and knows the same tags.
        StringBuilder words = new StringBuilder("#c:ores");
        many.forEach(item -> words.append(' ').append(item));
        try {
            StorageCommand.picked(words.toString());
            helper.fail("The command took " + (many.size() + 1) + " names");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException expected) {
        }
        try {
            StorageCommand.picked("minecraft:dirt #wrights:no_such_tag");
            helper.fail("The command took a tag that does not exist");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException expected) {
        }
        try {
            helper.assertTrue(StorageCommand.picked(words.substring(0, words.lastIndexOf(" "))).rules().size() == ChestFilter.MAX_RULES, "The command cut a full list");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException wrong) {
            helper.fail("The command refused a full list: " + wrong.getMessage());
        }
        // A request chest holds no more lines than the page shows, by the command's way too.
        helper.assertTrue(StorageEdits.setRole(owner, role(pos, ChestRole.REQUEST)).ok(), "Could not retag");
        for (int i = 0; i < StoragePayloads.MAX_NAMES; i++) {
            helper.assertTrue(StorageNets.want(owner, level, pos, many.get(i), 1, true).ok(), "Line " + i + " was refused");
        }
        ResourceLocation extra = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.NETHER_STAR);
        helper.assertTrue(!many.contains(extra) && !StorageNets.want(owner, level, pos, extra, 1, true).ok()
                && !StorageEdits.setWant(owner, new StoragePayloads.SetWant(pos, extra, 1)).ok(), "A line past the last was taken");
        helper.assertTrue(StorageNets.want(owner, level, pos, many.get(3), 9, true).ok() && StorageNets.tagAt(level, pos).filter().wanted(many.get(3)) == 9
                && StorageNets.tagAt(level, pos).filter().wanted().size() == StoragePayloads.MAX_NAMES, "A line that was there could not be changed");
        helper.succeed();
    }

    /** How long a filter of a thousand rules takes to read for the 54 slots of a chest; the numbers go in the log. */
    @GameTest(template = "test_empty")
    public static void aFilterOfAThousandRulesIsReadFastEnoughForAFullChest(GameTestHelper helper) {
        List<ChestFilter.Rule> rules = new java.util.ArrayList<>();
        List<ItemStack> stacks = new java.util.ArrayList<>();
        var tags = net.minecraft.core.registries.BuiltInRegistries.ITEM.getTagNames().map(net.minecraft.tags.TagKey::location).toList();
        int at = 0;
        for (var item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
            if (item == Items.AIR) {
                continue;
            }
            // The last 54 kinds are what lies in the chest: none of them is named, so every rule is read for each.
            if (rules.size() < 1000) {
                rules.add(at % 4 == 3 ? ChestFilter.Rule.takeTag(ResourceLocation.parse("wrights:timing_" + at)) : ChestFilter.Rule.take(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item)));
            } else if (stacks.size() < 54) {
                stacks.add(new ItemStack(item));
            }
            at++;
        }
        ChestFilter filter = ChestFilter.rules(rules);
        // The first reading of each kind goes through every rule; this is what a filter costs once after it was changed.
        long first = System.nanoTime();
        for (ItemStack stack : stacks) {
            helper.assertTrue(!filter.matches(stack), "A kind that no rule names was taken");
        }
        double once = (System.nanoTime() - first) / 1000.0D;
        // The answers are the same as reading rule by rule, for kinds that rules name and kinds they do not.
        for (var item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
            ItemStack stack = new ItemStack(item);
            if (!stack.isEmpty()) {
                var byRules = filter.match(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item), tag -> stack.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, tag)));
                helper.assertTrue(filter.match(stack) == byRules && filter.match(stack) == byRules, "A kept answer differs for " + item);
            }
        }
        // After the tags were loaded anew nothing kept is used: a filter on a tag answers by the tags as they are.
        ChestFilter ores = ChestFilter.rules(List.of(ChestFilter.Rule.takeTag(ResourceLocation.parse("c:ores"))));
        helper.assertTrue(ores.matches(new ItemStack(Items.IRON_ORE)) && !ores.matches(new ItemStack(Items.DIRT)), "The ores filter is wrong");
        ChestFilter.tagsChanged();
        helper.assertTrue(ores.matches(new ItemStack(Items.IRON_ORE)) && !ores.matches(new ItemStack(Items.DIRT)), "The ores filter is wrong after the tags were loaded anew");
        helper.assertTrue(filter.rules().size() == 1000 && stacks.size() == 54, "The scene has " + filter.rules().size() + " rules and " + stacks.size() + " kinds; " + tags.size() + " tags");
        int taken = 0;
        for (int warm = 0; warm < 200; warm++) {
            for (ItemStack stack : stacks) {
                taken += filter.matches(stack) ? 1 : 0;
            }
        }
        int rounds = 500;
        long start = System.nanoTime();
        for (int round = 0; round < rounds; round++) {
            for (ItemStack stack : stacks) {
                taken += filter.matches(stack) ? 1 : 0;
            }
        }
        double each = (System.nanoTime() - start) / 1000.0D / rounds;
        ChestFilter small = ChestFilter.rules(rules.subList(0, ChestFilter.MAX_RULES));
        start = System.nanoTime();
        for (int round = 0; round < rounds; round++) {
            for (ItemStack stack : stacks) {
                taken += small.matches(stack) ? 1 : 0;
            }
        }
        double eachSmall = (System.nanoTime() - start) / 1000.0D / rounds;
        com.wrights.WrightsMod.LOGGER.info("Reading a filter for a full chest of 54 kinds: the first time {} microseconds with 1000 rules (250 of them tags); after that {} with 1000 rules, {} with {} rules; taken {}",
                String.format(java.util.Locale.ROOT, "%.1f", once), String.format(java.util.Locale.ROOT, "%.1f", each), String.format(java.util.Locale.ROOT, "%.1f", eachSmall), ChestFilter.MAX_RULES, taken);
        // A tick is 50 000 microseconds. A whole chest must cost far less than a hundredth of one.
        helper.assertTrue(each < 50.0D, "A filter of a thousand rules took " + each + " microseconds for one chest");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aPlayerIsSentOnlyTheirOwnTagsNearThem(GameTestHelper helper) {
        var owner = holder(helper, "Mine");
        var other = holder(helper, "Theirs");
        var mine = helper.absolutePos(CHEST);
        var theirs = helper.absolutePos(new BlockPos(0, 1, 2));
        WrightsGameTestsStorage.barrel(helper, CHEST);
        WrightsGameTestsStorage.barrel(helper, new BlockPos(0, 1, 2));
        helper.assertTrue(StorageEdits.setRole(owner, role(mine, ChestRole.REQUEST)).ok(), "Could not tag");
        helper.assertTrue(StorageEdits.setWant(owner, new StoragePayloads.SetWant(mine, COAL, 64)).ok(), "Could not ask for coal");
        helper.assertTrue(StorageEdits.setRole(other, role(theirs, ChestRole.DUMP)).ok(), "The other player could not tag");
        var sent = StorageSync.near(owner);
        helper.assertTrue(sent.size() == 1 && sent.getFirst().pos().equals(mine) && sent.getFirst().role() == ChestRole.REQUEST
                && sent.getFirst().filter().wanted(COAL) == 64 && sent.getFirst().other().isEmpty(), "The owner is sent " + sent);
        owner.setPos(mine.getX() + StorageSync.RANGE + 5.5D, mine.getY(), mine.getZ());
        helper.assertTrue(StorageSync.near(owner).isEmpty(), "A chest out of range was sent");
        helper.succeed();
    }
}
