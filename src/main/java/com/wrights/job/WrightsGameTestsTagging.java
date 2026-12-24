package com.wrights.job;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.item.ModItems;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.NetKey;
import com.wrights.logistics.StorageEdits;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageNets.Outcome;
import com.wrights.logistics.StorageSync;
import com.wrights.network.StoragePayloads;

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
