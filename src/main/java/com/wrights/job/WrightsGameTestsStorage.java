package com.wrights.job;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.NetKey;
import com.wrights.logistics.StorageIndex;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageNets.Outcome;
import com.wrights.platform.Players;
import com.wrights.schematic.SchematicLibrary;

/** Chest tags: who may set them, where they are kept and when a chest drops out. Uses live Minecraft registries. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsStorage {
    private static final ResourceLocation COBBLE = ResourceLocation.parse("minecraft:cobblestone");
    private static final ResourceLocation DIRT = ResourceLocation.parse("minecraft:dirt");

    // The test structure is 3 by 3 by 3. Everything a test places has to stay inside it: one block
    // further out is the barrier wall, and a chest under a barrier cannot be opened.

    /** A player of their own, standing in the test, so tests do not share an inventory or a personal net. */
    static ServerPlayer player(GameTestHelper helper, String name) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
        var at = helper.absolutePos(new BlockPos(1, 2, 1));
        player.setPos(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D);
        researched(helper, player);
        return player;
    }

    /** Gives a test player the research that tagging chests and the mod's own chests need. */
    static void researched(GameTestHelper helper, ServerPlayer player) {
        var ledger = com.wrights.research.ResearchLedger.get(helper.getLevel().getServer());
        ledger.finish(player.getUUID(), com.wrights.research.ResearchNode.CHEST_TAGS);
        ledger.finish(player.getUUID(), com.wrights.research.ResearchNode.WRIGHTS_CHESTS);
    }

    /** A placed wrightport at the corner of the test, owned by the player. */
    static WrightportBlockEntity port(GameTestHelper helper, ServerPlayer owner) {
        var level = helper.getLevel();
        var home = helper.absolutePos(new BlockPos(0, 1, 0));
        level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        var port = (WrightportBlockEntity) level.getBlockEntity(home);
        if (owner != null) {
            port.assignOwner(owner.getUUID(), Players.name(owner.getGameProfile()));
        }
        return port;
    }

    static Container barrel(GameTestHelper helper, BlockPos relative, ItemStack... stacks) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(relative);
        level.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState());
        var barrel = (Container) level.getBlockEntity(pos);
        for (int slot = 0; slot < stacks.length; slot++) {
            barrel.setItem(slot, stacks[slot]);
        }
        return barrel;
    }

    private static GlobalPos at(ServerLevel level, BlockPos pos) {
        return GlobalPos.of(level.dimension(), pos);
    }

    @GameTest(template = "test_empty")
    public static void aDoubleChestHasOneTagWhicheverHalfIsTagged(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Tagger");
        var port = port(helper, owner);
        var left = WrightsGameTestsLogistics.doubleChest(level, helper.absolutePos(new BlockPos(1, 1, 2)));
        var result = StorageNets.tag(owner, level, left.east(), ChestRole.STORAGE, ChestFilter.any());
        helper.assertTrue(result.ok(), "Tagging the right half gave " + result.outcome());
        helper.assertTrue(result.tag().pos().equals(at(level, left)) && left.east().equals(result.tag().other()),
                "The tag is not kept on the first half: " + result.tag());
        helper.assertTrue(result.tag().equals(StorageNets.tagAt(level, left)) && result.tag().equals(StorageNets.tagAt(level, left.east())),
                "The halves answer with different tags");
        helper.assertTrue(NetKey.placed(at(level, port.getBlockPos())).equals(result.tag().net()),
                "A chest inside the owner's port area did not join that port's net");
        helper.assertTrue(StorageNets.tag(owner, level, left, ChestRole.DUMP, null).ok(), "Tagging the left half again failed");
        var net = StorageNets.netOfPort(level, port.getBlockPos());
        helper.assertTrue(net.chests().size() == 1 && net.chests().getFirst().role() == ChestRole.DUMP,
                "Tagging the other half made a second tag: " + net.chests());
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aChestHasOneOwner(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Owner");
        var visitor = player(helper, "Visitor");
        var port = port(helper, owner);
        var pos = helper.absolutePos(new BlockPos(2, 1, 0));
        barrel(helper, new BlockPos(2, 1, 0));
        helper.assertTrue(StorageNets.tag(owner, level, pos, ChestRole.STORAGE, ChestFilter.any()).ok(), "The owner could not tag");
        helper.assertTrue(StorageNets.tag(visitor, level, pos, ChestRole.DUMP, null).outcome() == Outcome.NOT_YOURS,
                "Another player retagged the chest");
        helper.assertTrue(StorageNets.tag(visitor, level, pos, ChestRole.DUMP, null, port.getBlockPos()).outcome() == Outcome.NOT_YOURS,
                "Another player retagged the chest through the port");
        helper.assertTrue(StorageNets.untag(visitor, level, pos, false).outcome() == Outcome.NOT_YOURS, "Another player removed the tag");
        helper.assertTrue(StorageNets.tagAt(level, pos).role() == ChestRole.STORAGE, "The tag changed");
        var free = helper.absolutePos(new BlockPos(0, 1, 2));
        barrel(helper, new BlockPos(0, 1, 2));
        helper.assertTrue(StorageNets.tag(visitor, level, free, ChestRole.STORAGE, null, port.getBlockPos()).outcome() == Outcome.NOT_YOURS,
                "A visitor added a chest to the owner's port");
        helper.assertTrue(StorageNets.untag(visitor, level, pos, true).ok() && StorageNets.tagAt(level, pos) == null,
                "An operator could not remove the tag");
        helper.assertTrue(StorageNets.untag(owner, level, pos, false).outcome() == Outcome.NO_TAG, "Removing a missing tag did not say so");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void onlyBlocksThatHoldItemsNearEnoughCanBeTagged(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Careful");
        var stone = helper.absolutePos(new BlockPos(2, 1, 0));
        level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
        helper.assertTrue(StorageNets.tag(owner, level, stone, ChestRole.STORAGE, null).outcome() == Outcome.NOT_STORAGE, "Stone was tagged");
        var pos = helper.absolutePos(new BlockPos(0, 1, 2));
        barrel(helper, new BlockPos(0, 1, 2));
        // No placed port here: the chest goes to the personal net, which reaches as far as binding a chest does.
        var personal = StorageNets.tag(owner, level, pos, ChestRole.SUPPLY, null);
        helper.assertTrue(personal.ok() && personal.tag().port() == null && NetKey.personal(owner.getUUID()).equals(personal.tag().net()),
                "A chest with no port near did not join the personal net: " + personal.outcome());
        helper.assertTrue(StorageNets.netOfPlayer(level.getServer(), owner.getUUID()).chests().size() == 1, "The personal net does not hold it");
        owner.setPos(pos.getX() + 2000.5D, pos.getY(), pos.getZ());
        helper.assertTrue(StorageNets.tag(owner, level, pos, ChestRole.DUMP, null).outcome() == Outcome.TOO_FAR,
                "A chest far from the player joined the personal net");
        boolean on = WrightsConfig.CHEST_SORTING.get();
        WrightsConfig.CHEST_SORTING.set(false);
        try {
            helper.assertTrue(StorageNets.tag(owner, level, pos, ChestRole.DUMP, null).outcome() == Outcome.DISABLED,
                    "A chest was tagged while sorting is off");
        } finally {
            WrightsConfig.CHEST_SORTING.set(on);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void tagsAreSavedWithTheWorld(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Saver");
        var port = port(helper, owner);
        barrel(helper, new BlockPos(2, 1, 0), new ItemStack(Items.COBBLESTONE, 3));
        barrel(helper, new BlockPos(0, 1, 2));
        barrel(helper, new BlockPos(2, 1, 2));
        var stone = helper.absolutePos(new BlockPos(2, 1, 0));
        var request = helper.absolutePos(new BlockPos(0, 1, 2));
        var picked = helper.absolutePos(new BlockPos(2, 1, 2));
        helper.assertTrue(StorageNets.tag(owner, level, stone, ChestRole.STORAGE, ChestFilter.remember(List.of())).ok(), "remember");
        helper.assertTrue(StorageNets.tag(owner, level, request, ChestRole.REQUEST, ChestFilter.request(Map.of(DIRT, 32))).ok(), "request");
        helper.assertTrue(StorageNets.tag(owner, level, picked, ChestRole.SUPPLY,
                ChestFilter.pick(List.of(DIRT), List.of(ResourceLocation.parse("minecraft:planks")))).ok(), "pick");
        helper.assertTrue(StorageNets.setPriority(owner, level, picked, 5, false).ok()
                && StorageNets.setName(owner, level, picked, "Planks and dirt", false).ok(), "priority and name");
        helper.assertTrue(StorageNets.want(owner, level, request, COBBLE, 8, false).ok(), "a second request line");

        var ledger = StorageLedger.get(level.getServer());
        var loaded = StorageLedger.load(ledger.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
        var key = NetKey.placed(at(level, port.getBlockPos()));
        helper.assertTrue(loaded.net(key).chests().equals(ledger.net(key).chests()) && loaded.net(key).chests().size() == 3,
                "The net changed in saving: " + loaded.net(key).chests());
        var remembered = loaded.tag(at(level, stone));
        helper.assertTrue(remembered.filter().mode() == ChestFilter.Mode.REMEMBER && remembered.filter().matches(new ItemStack(Items.COBBLESTONE))
                && !remembered.filter().matches(new ItemStack(Items.DIRT)), "What the chest remembered was not saved: " + remembered);
        var asked = loaded.tag(at(level, request));
        helper.assertTrue(asked.filter().wanted(DIRT) == 32 && asked.filter().wanted(COBBLE) == 8, "The request lines were not saved: " + asked);
        var supply = loaded.tag(at(level, picked));
        helper.assertTrue(supply.priority() == 5 && "Planks and dirt".equals(supply.name()) && supply.filter().matches(new ItemStack(Items.OAK_PLANKS))
                && !supply.filter().matches(new ItemStack(Items.COBBLESTONE)), "Priority, name or picked tag was not saved: " + supply);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aBrokenChestDropsOutOfTheNet(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var owner = player(helper, "Breaker");
        var port = port(helper, owner);
        var ledger = StorageLedger.get(server);
        var pos = helper.absolutePos(new BlockPos(2, 1, 0));
        barrel(helper, new BlockPos(2, 1, 0), new ItemStack(Items.COBBLESTONE, 3));
        var cratePos = helper.absolutePos(new BlockPos(0, 1, 2));
        WrightsGameTestsCrate.place(level, cratePos, 3);
        helper.assertTrue(StorageNets.tag(owner, level, pos, ChestRole.STORAGE, null).ok()
                && StorageNets.tag(owner, level, cratePos, ChestRole.DUMP, null).ok(), "Could not tag");
        helper.assertTrue(StorageIndex.of(at(level, pos)).count(Items.COBBLESTONE) == 3, "The tagged barrel was not counted");
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(cratePos, Blocks.AIR.defaultBlockState());
        helper.assertTrue(StorageIndex.look(server, ledger, at(level, pos)) == null && StorageIndex.look(server, ledger, at(level, cratePos)) == null,
                "A broken chest still has a tag");
        helper.assertTrue(StorageNets.netOfPort(level, port.getBlockPos()).isEmpty(), "The net still lists a broken chest");
        helper.assertTrue(!StorageIndex.of(at(level, pos)).reachable() && StorageIndex.of(at(level, pos)).count(Items.COBBLESTONE) == 0,
                "The index still counts a broken chest");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theTagFollowsADoubleChestThatLosesOrGainsAHalf(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var owner = player(helper, "Splitter");
        port(helper, owner);
        var ledger = StorageLedger.get(server);
        var left = WrightsGameTestsLogistics.doubleChest(level, helper.absolutePos(new BlockPos(1, 1, 2)));
        helper.assertTrue(StorageNets.tag(owner, level, left, ChestRole.STORAGE, ChestFilter.pick(List.of(DIRT), List.of())).ok(), "Could not tag");
        // The half that carries the tag is broken. The other half is still a chest and keeps the tag.
        level.setBlockAndUpdate(left, Blocks.AIR.defaultBlockState());
        var kept = StorageIndex.look(server, ledger, at(level, left));
        helper.assertTrue(kept != null && kept.pos().equals(at(level, left.east())) && kept.other() == null
                && kept.filter().items().contains(DIRT), "The tag did not move to the half that is left: " + kept);
        helper.assertTrue(ledger.tag(at(level, left)) == null, "The broken half still has a tag");
        // The chest is made double again. The tag goes back to the first half.
        WrightsGameTestsLogistics.doubleChest(level, left);
        var joined = StorageIndex.look(server, ledger, at(level, left.east()));
        helper.assertTrue(joined != null && joined.pos().equals(at(level, left)) && left.east().equals(joined.other()),
                "The tag did not follow the joined chest: " + joined);
        helper.assertTrue(ledger.tag(at(level, left.east())) == null && StorageIndex.of(at(level, left)).slots() == 54,
                "The joined chest is not indexed as one chest of 54 slots");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void anUntaggedChestIsInvisible(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Looker");
        var port = port(helper, owner);
        barrel(helper, new BlockPos(2, 1, 0), new ItemStack(Items.COBBLESTONE, 10));
        barrel(helper, new BlockPos(0, 1, 2), new ItemStack(Items.COBBLESTONE, 20));
        var tagged = helper.absolutePos(new BlockPos(2, 1, 0));
        var plain = helper.absolutePos(new BlockPos(0, 1, 2));
        helper.assertTrue(StorageNets.tag(owner, level, tagged, ChestRole.STORAGE, null).ok(), "Could not tag");
        var net = StorageNets.netOfPort(level, port.getBlockPos());
        helper.assertTrue(net.chests().size() == 1 && net.chests().getFirst().pos().equals(at(level, tagged)), "The net holds " + net.chests());
        helper.assertTrue(StorageNets.tagAt(level, plain) == null, "An untagged chest has a tag");
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(StorageIndex.of(at(level, tagged)).count(Items.COBBLESTONE) == 10, "The tagged chest was not counted");
            var unseen = StorageIndex.of(at(level, plain));
            helper.assertTrue(!unseen.reachable() && unseen.count(Items.COBBLESTONE) == 0 && unseen.slots() == 0,
                    "The index looked into an untagged chest");
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void theIndexLooksAgainByItself(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = player(helper, "Counter");
        port(helper, owner);
        var pos = helper.absolutePos(new BlockPos(2, 1, 0));
        var barrel = barrel(helper, new BlockPos(2, 1, 0), new ItemStack(Items.COBBLESTONE, 10));
        helper.assertTrue(StorageNets.tag(owner, level, pos, ChestRole.STORAGE, ChestFilter.remember(List.of())).ok(), "Could not tag");
        var first = StorageIndex.of(at(level, pos));
        helper.assertTrue(first.reachable() && first.count(Items.COBBLESTONE) == 10 && first.emptySlots() == 26 && first.slots() == 27
                && first.room(Items.COBBLESTONE) == 54 + 26 * 64, "The first look counted " + first);
        // The player adds dirt by hand. Nobody tells the index: it finds out on its round.
        barrel.setItem(1, new ItemStack(Items.DIRT, 64));
        var ledger = StorageLedger.get(level.getServer());
        helper.succeedWhen(() -> {
            // The round takes a few chests a tick, and every test's tagged chests are in the one ledger of the test
            // server. With many of them, the round is hurried along here by the same call the server makes, so that
            // the test does not hang on how many other tests there are: a whole round in 50 ticks at the most.
            for (int more = ledger.all().size() / 100; more > 0 && StorageIndex.of(at(level, pos)).count(Items.DIRT) != 64; more--) {
                StorageIndex.tick(level.getServer());
            }
            var entry = StorageIndex.of(at(level, pos));
            helper.assertTrue(entry.count(Items.DIRT) == 64 && entry.emptySlots() == 25, "The index has not seen the dirt, with " + ledger.all().size() + " tagged chests in its round");
            helper.assertTrue(StorageNets.tagAt(level, pos).filter().matches(new ItemStack(Items.DIRT)), "The chest did not learn dirt");
        });
    }

    @GameTest(template = "test_empty")
    public static void aBlockedChestKeepsItsTagAndAnUnloadedOneIsNotOpened(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var owner = player(helper, "Waiter");
        var port = port(helper, owner);
        var ledger = StorageLedger.get(server);
        var pos = helper.absolutePos(new BlockPos(2, 1, 0));
        level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
        ((Container) level.getBlockEntity(pos)).setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        helper.assertTrue(StorageNets.tag(owner, level, pos, ChestRole.STORAGE, null).ok(), "Could not tag");
        level.setBlockAndUpdate(pos.above(), Blocks.STONE.defaultBlockState());
        var blocked = StorageIndex.look(server, ledger, at(level, pos));
        helper.assertTrue(blocked != null && !StorageIndex.of(at(level, pos)).reachable(), "A chest under a block lost its tag or counts as reachable");
        level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
        helper.assertTrue(StorageIndex.look(server, ledger, at(level, pos)) != null && StorageIndex.of(at(level, pos)).reachable(),
                "A freed chest is not reachable again");

        var far = at(level, pos.offset(4096, 0, 4096));
        ledger.put(new ChestTag(far, null, owner.getUUID(), at(level, port.getBlockPos()), ChestRole.STORAGE, ChestFilter.any(), 0, "", false));
        var chunks = level.getChunkSource();
        int before = chunks.getLoadedChunksCount();
        helper.assertTrue(StorageIndex.look(server, ledger, far) != null, "A chest in an unloaded chunk lost its tag");
        helper.assertTrue(StorageNets.tagAt(level, far.pos()) != null, "Asking for a far tag lost it");
        helper.assertTrue(chunks.getLoadedChunksCount() == before && !StorageIndex.of(far).reachable(), "Looking at a far chest loaded its chunk");
        ledger.remove(far);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theOldBoundChestOfAPortBecomesAStorageTagOnce(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var owner = player(helper, "Old hand");
        var port = port(helper, owner);
        var home = port.getBlockPos();
        var first = helper.absolutePos(new BlockPos(2, 1, 0));
        var second = helper.absolutePos(new BlockPos(0, 1, 2));
        barrel(helper, new BlockPos(2, 1, 0));
        barrel(helper, new BlockPos(0, 1, 2));
        // A port from before tags: the chest is only set in the port itself.
        port.setSupplyChest(first);
        StorageNets.portLoaded(level, home);
        StorageNets.adoptLoadedPorts(server);
        var tag = StorageNets.tagAt(level, first);
        helper.assertTrue(tag != null && tag.role() == ChestRole.STORAGE && tag.filter().mode() == ChestFilter.Mode.ANY && tag.bound()
                && owner.getUUID().equals(tag.owner()) && NetKey.placed(at(level, home)).equals(tag.net()),
                "The bound chest did not become a storage tag that takes anything: " + tag);
        helper.assertTrue(first.equals(port.supplyChest()), "The old binding was changed");

        // The player removes the tag. Loading the port again must not bring it back.
        helper.assertTrue(StorageNets.untag(owner, level, first, false).ok(), "Could not remove the tag");
        StorageNets.portLoaded(level, home);
        StorageNets.adoptLoadedPorts(server);
        helper.assertTrue(StorageNets.tagAt(level, first) == null, "The removed tag came back");

        // Binding another chest the old way tags it, and the tag follows the binding.
        JobManager.bindPortChest(owner, home, second, false);
        helper.assertTrue(second.equals(port.supplyChest()) && StorageNets.tagAt(level, second) != null && StorageNets.tagAt(level, second).bound(),
                "A newly bound chest got no tag");
        JobManager.bindPortChest(owner, home, first, false);
        helper.assertTrue(StorageNets.tagAt(level, second) == null && StorageNets.tagAt(level, first) != null, "The tag did not follow the binding");
        // A chest the player tagged themselves keeps that tag when the binding goes.
        helper.assertTrue(StorageNets.tag(owner, level, first, ChestRole.SUPPLY, null).ok(), "Could not retag the bound chest");
        JobManager.bindPortChest(owner, home, null, true);
        helper.assertTrue(port.supplyChest() == null && StorageNets.tagAt(level, first) != null
                && StorageNets.tagAt(level, first).role() == ChestRole.SUPPLY, "Clearing the binding removed a tag the player set");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theStorageCommandTagsAsksAndUntags(GameTestHelper helper) {
        var level = helper.getLevel();
        var commands = level.getServer().getCommands();
        var owner = player(helper, "Operator");
        port(helper, owner);
        var pos = helper.absolutePos(new BlockPos(2, 1, 0));
        var other = helper.absolutePos(new BlockPos(0, 1, 2));
        barrel(helper, new BlockPos(2, 1, 0));
        barrel(helper, new BlockPos(0, 1, 2));
        String at = pos.getX() + " " + pos.getY() + " " + pos.getZ();
        String second = other.getX() + " " + other.getY() + " " + other.getZ();
        var operator = WrightsGameTestsHelp.withRights(owner.createCommandSourceStack(), 2).withSuppressedOutput();
        var guest = WrightsGameTestsHelp.withRights(owner.createCommandSourceStack(), 0).withSuppressedOutput();

        commands.performPrefixedCommand(guest, "wrights storage tag " + at + " dump");
        helper.assertTrue(StorageNets.tagAt(level, pos) == null, "A player without operator rights used the command");

        commands.performPrefixedCommand(operator, "wrights storage tag " + at + " storage pick minecraft:dirt #minecraft:planks");
        var picked = StorageNets.tagAt(level, pos);
        helper.assertTrue(picked != null && picked.role() == ChestRole.STORAGE && picked.filter().mode() == ChestFilter.Mode.PICK
                && picked.filter().matches(new ItemStack(Items.DIRT)) && picked.filter().matches(new ItemStack(Items.OAK_PLANKS))
                && !picked.filter().matches(new ItemStack(Items.COBBLESTONE)), "tag ... storage pick gave " + picked);
        commands.performPrefixedCommand(operator, "wrights storage tag " + at + " storage pick minecraft:no_such_item");
        helper.assertTrue(picked.equals(StorageNets.tagAt(level, pos)), "A misspelled item changed the tag");
        commands.performPrefixedCommand(operator, "wrights storage priority " + at + " 7");
        helper.assertTrue(StorageNets.tagAt(level, pos).priority() == 7, "priority was not set");

        commands.performPrefixedCommand(operator, "wrights storage tag " + second + " request minecraft:dirt 32");
        commands.performPrefixedCommand(operator, "wrights storage want " + second + " minecraft:cobblestone 8");
        var request = StorageNets.tagAt(level, other);
        helper.assertTrue(request != null && request.role() == ChestRole.REQUEST && request.filter().wanted(DIRT) == 32
                && request.filter().wanted(COBBLE) == 8, "tag ... request and want gave " + request);
        commands.performPrefixedCommand(operator, "wrights storage want " + second + " minecraft:dirt 0");
        helper.assertTrue(StorageNets.tagAt(level, other).filter().wanted().equals(Map.of(COBBLE, 8)), "want ... 0 did not remove the line");
        commands.performPrefixedCommand(operator, "wrights storage want " + at + " minecraft:dirt 4");
        helper.assertTrue(StorageNets.tagAt(level, pos).filter().wanted().isEmpty(), "A storage chest was given a request line");

        commands.performPrefixedCommand(operator, "wrights storage tag " + at + " supply remember");
        helper.assertTrue(StorageNets.tagAt(level, pos).role() == ChestRole.SUPPLY
                && StorageNets.tagAt(level, pos).filter().mode() == ChestFilter.Mode.REMEMBER && StorageNets.tagAt(level, pos).priority() == 7,
                "Retagging lost the priority or the filter");
        commands.performPrefixedCommand(operator, "wrights storage tag " + at + " dump");
        helper.assertTrue(StorageNets.tagAt(level, pos).role() == ChestRole.DUMP, "tag ... dump failed");
        commands.performPrefixedCommand(operator, "wrights storage list");
        helper.assertTrue(StorageNets.list(level.getServer(), owner.getUUID()).size() == 2, "The player should own two tags");
        commands.performPrefixedCommand(operator, "wrights storage untag " + at);
        commands.performPrefixedCommand(operator, "wrights storage untag " + second);
        helper.assertTrue(StorageNets.list(level.getServer(), owner.getUUID()).isEmpty(), "untag left a tag");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theOldBoundChestOfAPlayerJoinsTheirPersonalNet(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var owner = player(helper, "Carrier");
        var pos = helper.absolutePos(new BlockPos(2, 1, 0));
        barrel(helper, new BlockPos(2, 1, 0));
        SchematicLibrary.get(server).setSupply(owner.getUUID(), at(level, pos));
        StorageNets.adoptPlayer(owner);
        var net = StorageNets.netOfPlayer(server, owner.getUUID());
        helper.assertTrue(net.chests().size() == 1 && net.chests().getFirst().pos().equals(at(level, pos))
                && net.chests().getFirst().role() == ChestRole.STORAGE && net.chests().getFirst().bound(),
                "The player's bound chest is not in their personal net: " + net.chests());
        helper.assertTrue(StorageNets.untag(owner, level, pos, false).ok(), "Could not remove the tag");
        StorageNets.adoptPlayer(owner);
        helper.assertTrue(StorageNets.netOfPlayer(server, owner.getUUID()).isEmpty(), "Logging in again brought the tag back");
        helper.assertTrue(at(level, pos).equals(SchematicLibrary.get(server).supply(owner.getUUID())), "The old binding was changed");
        SchematicLibrary.get(server).setSupply(owner.getUUID(), null);
        helper.succeed();
    }
}
