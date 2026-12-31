package com.wrights.job;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.drone.Loadout;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.StorageNets;
import com.wrights.platform.Players;

/** Building from the storage net and sorting what is dug up into it. Uses live Minecraft registries. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsNetSupply {
    private static final ResourceLocation COBBLE = ResourceLocation.parse("minecraft:cobblestone");

    // The port stands at 0, 1, 0. Everything stays inside the 3 by 3 by 3 of the test.
    private static final BlockPos FIRST = new BlockPos(2, 1, 0);
    private static final BlockPos SECOND = new BlockPos(0, 1, 2);
    private static final BlockPos THIRD = new BlockPos(2, 1, 2);
    private static final BlockPos FOURTH = new BlockPos(1, 1, 2);
    private static final BlockPos FIFTH = new BlockPos(1, 1, 0);

    private static Container tagged(GameTestHelper helper, ServerPlayer owner, BlockPos relative, ChestRole role, ChestFilter filter,
            ItemStack... stacks) {
        var barrel = WrightsGameTestsStorage.barrel(helper, relative, stacks);
        var outcome = StorageNets.tag(owner, helper.getLevel(), helper.absolutePos(relative), role, filter);
        helper.assertTrue(outcome.ok(), "Could not tag " + relative + " as " + role + ": " + outcome);
        return barrel;
    }

    /** A wright of the placed port, as a job sees it. */
    private static BuildJob.Hand hand(BlockPos home) {
        var hand = new BuildJob.Hand();
        hand.homePort = home;
        hand.fit(Loadout.SCOUT);
        return hand;
    }

    private static BuildJob job(GameTestHelper helper, ServerPlayer owner) {
        var site = helper.absolutePos(new BlockPos(1, 1, 1));
        return BuildJob.shape(owner.getUUID(), UUID.randomUUID(), helper.getLevel().dimension(), site, site);
    }

    @GameTest(template = "test_empty")
    public static void aBuildTakesFromEveryStorageAndSupplyChestOfThePort(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Mason");
        var home = WrightsGameTestsStorage.port(helper, owner).getBlockPos();
        var one = tagged(helper, owner, FIRST, ChestRole.STORAGE, null, new ItemStack(Items.GLASS));
        var two = tagged(helper, owner, SECOND, ChestRole.STORAGE, ChestFilter.pick(List.of(ResourceLocation.parse("minecraft:glass")), List.of()),
                new ItemStack(Items.GLASS));
        var three = tagged(helper, owner, THIRD, ChestRole.SUPPLY, null, new ItemStack(Items.GLASS));
        // A build never takes from a dump or a request chest.
        var dump = tagged(helper, owner, FOURTH, ChestRole.DUMP, null, new ItemStack(Items.GLASS, 5));
        var request = tagged(helper, owner, FIFTH, ChestRole.REQUEST, ChestFilter.request(Map.of(ResourceLocation.parse("minecraft:glass"), 5)),
                new ItemStack(Items.GLASS, 5));
        var hand = hand(home);
        var job = job(helper, owner);
        helper.assertTrue(JobSupply.portSupplyReady(level, owner, home), "A port with only tagged chests counts as having no supply");
        helper.assertTrue(JobSupply.hasAmount(owner, level, job, hand, Items.GLASS, 3), "The three chests were not counted together");
        helper.assertTrue(!JobSupply.hasAmount(owner, level, job, hand, Items.GLASS, 4), "A dump or request chest was counted as supply");
        for (int block = 1; block <= 3; block++) {
            try (var payment = new JobSupply.Payment()) {
                helper.assertTrue(payment.take(level, owner, job, hand, Items.GLASS, List.of()), "No glass for block " + block);
                if (block == 1) {
                    helper.assertTrue(three.isEmpty() && !one.isEmpty() && !two.isEmpty(), "The supply chest was not used first");
                }
                payment.commit();
            }
        }
        helper.assertTrue(one.isEmpty() && two.isEmpty() && three.isEmpty(), "Glass was left in a storage or supply chest");
        try (var payment = new JobSupply.Payment()) {
            helper.assertTrue(!payment.take(level, owner, job, hand, Items.GLASS, List.of()), "A fourth glass came from somewhere");
        }
        helper.assertTrue(dump.countItem(Items.GLASS) == 5 && request.countItem(Items.GLASS) == 5, "A build took from a dump or request chest");
        helper.assertTrue(owner.getInventory().isEmpty(), "Something ended with the player");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void whatIsDugUpIsSortedIntoTheNet(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Miner");
        var home = WrightsGameTestsStorage.port(helper, owner).getBlockPos();
        var anything = tagged(helper, owner, FIRST, ChestRole.STORAGE, null);
        var stone = tagged(helper, owner, SECOND, ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of()));
        var asked = tagged(helper, owner, THIRD, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 4)));
        var dump = tagged(helper, owner, FOURTH, ChestRole.DUMP, null);
        var hand = hand(home);
        var job = job(helper, owner);
        JobSupply.giveReturns(level, owner, job, hand, List.of(new ItemStack(Items.COBBLESTONE, 30), new ItemStack(Items.DIRT, 7)));
        helper.assertTrue(asked.countItem(Items.COBBLESTONE) == 4, "The request chest got " + asked.countItem(Items.COBBLESTONE) + " cobblestone, wanted 4");
        helper.assertTrue(stone.countItem(Items.COBBLESTONE) == 26, "The chest picked for cobblestone got " + stone.countItem(Items.COBBLESTONE));
        helper.assertTrue(anything.countItem(Items.DIRT) == 7 && anything.countItem(Items.COBBLESTONE) == 0 && stone.countItem(Items.DIRT) == 0,
                "Dirt did not go to the chest that takes anything");
        helper.assertTrue(dump.isEmpty() && owner.getInventory().isEmpty(), "Something went to the dump chest or the player");

        // The highest priority comes before the filter, as the wrights that carry have it.
        helper.assertTrue(StorageNets.setPriority(owner, level, helper.absolutePos(FIRST), 9, false).ok(), "priority");
        JobSupply.giveReturns(level, owner, job, hand, List.of(new ItemStack(Items.COBBLESTONE, 5)));
        helper.assertTrue(anything.countItem(Items.COBBLESTONE) == 5 && stone.countItem(Items.COBBLESTONE) == 26, "The highest priority did not come first");
        anything.removeItem(1, 5);
        helper.assertTrue(anything.countItem(Items.COBBLESTONE) == 0 && StorageNets.setPriority(owner, level, helper.absolutePos(FIRST), 0, false).ok(), "priority back");

        // A full stone chest: the rest goes to the chest that takes anything, and only then to the player.
        for (int slot = 0; slot < stone.getContainerSize(); slot++) {
            stone.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        }
        JobSupply.giveReturns(level, owner, job, hand, List.of(new ItemStack(Items.COBBLESTONE, 10)));
        helper.assertTrue(anything.countItem(Items.COBBLESTONE) == 10 && owner.getInventory().isEmpty(), "Overflow did not fall back to open storage");

        // A mining job may go on while a storage chest of the net has an empty slot, also with a full player.
        job.setCrew(List.of(1), 1, 1, 1);
        job.hands().add(hand);
        for (int slot = 0; slot < Players.items(owner.getInventory()).size(); slot++) {
            Players.items(owner.getInventory()).set(slot, new ItemStack(Items.DIRT, 64));
        }
        helper.assertTrue(DropRoom.wait(level, owner, job, home, List.of(new ItemStack(Items.DIAMOND)), true) == BuildJob.WAIT_NONE, "A net with empty storage slots counts as full");
        for (int slot = 0; slot < anything.getContainerSize(); slot++) {
            anything.setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        helper.assertTrue(DropRoom.wait(level, owner, job, home, List.of(new ItemStack(Items.DIAMOND)), true) == BuildJob.WAIT_FULL, "Full chests and a full player still count as room");
        owner.getInventory().clearContent();
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aPortWithOnlyItsOldBoundChestWorksAsBefore(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Veteran");
        var port = WrightsGameTestsStorage.port(helper, owner);
        var home = port.getBlockPos();
        var chest = WrightsGameTestsStorage.barrel(helper, FIRST, new ItemStack(Items.GLASS, 2));
        // A port from before tags: the chest is only set in the port itself, and is taken into the net on load.
        port.setSupplyChest(helper.absolutePos(FIRST));
        StorageNets.portLoaded(level, home);
        StorageNets.adoptLoadedPorts(level.getServer());
        var tag = StorageNets.tagAt(level, helper.absolutePos(FIRST));
        helper.assertTrue(tag != null && tag.bound() && tag.role() == ChestRole.STORAGE, "The old bound chest was not taken into the net: " + tag);
        var hand = hand(home);
        var job = job(helper, owner);
        helper.assertTrue(JobSupply.portSupplyReady(level, owner, home), "The port has no supply");
        // Bound chest and its own tag are one chest: two glass, not four.
        helper.assertTrue(JobSupply.hasAmount(owner, level, job, hand, Items.GLASS, 2) && !JobSupply.hasAmount(owner, level, job, hand, Items.GLASS, 3),
                "The bound chest was counted twice or not at all");
        try (var payment = new JobSupply.Payment()) {
            helper.assertTrue(payment.take(level, owner, job, hand, Items.GLASS, List.of()), "No glass from the bound chest");
            payment.commit();
        }
        helper.assertTrue(chest.countItem(Items.GLASS) == 1, "The bound chest holds " + chest.countItem(Items.GLASS) + " glass after one block");
        JobSupply.giveReturns(level, owner, job, hand, List.of(new ItemStack(Items.DIRT, 3)));
        helper.assertTrue(chest.countItem(Items.DIRT) == 3 && owner.getInventory().isEmpty(), "What was dug up did not go to the bound chest");

        // Without its tag it is still the port's chest, the way it was before tags.
        helper.assertTrue(StorageNets.untag(owner, level, helper.absolutePos(FIRST), false).ok(), "Could not remove the tag");
        helper.assertTrue(JobSupply.hasAmount(owner, level, job, hand, Items.GLASS, 1) && JobSupply.portSupplyReady(level, owner, home),
                "An untagged bound chest no longer supplies the port");
        JobSupply.giveReturns(level, owner, job, hand, List.of(new ItemStack(Items.DIRT, 2)));
        helper.assertTrue(chest.countItem(Items.DIRT) == 5 && owner.getInventory().isEmpty(), "An untagged bound chest no longer takes what is dug up");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aPaymentThatFailsGoesBackIntoTheNet(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Payer");
        var home = WrightsGameTestsStorage.port(helper, owner).getBlockPos();
        var store = tagged(helper, owner, FIRST, ChestRole.STORAGE, null, new ItemStack(Items.DIRT, 64), new ItemStack(Items.GLASS, 1));
        var other = tagged(helper, owner, SECOND, ChestRole.STORAGE, null, new ItemStack(Items.TORCH, 1));
        var hand = hand(home);
        var job = job(helper, owner);
        try (var payment = new JobSupply.Payment()) {
            helper.assertTrue(payment.take(level, owner, job, hand, Items.GLASS, List.of(Items.TORCH)), "Could not pay from two chests");
            helper.assertTrue(store.countItem(Items.GLASS) == 0 && other.isEmpty(), "The payment took nothing");
            // Never committed: the placement failed.
        }
        helper.assertTrue(store.getItem(1).is(Items.GLASS) && store.countItem(Items.GLASS) == 1 && other.getItem(0).is(Items.TORCH),
                "The refund did not put the items back where they came from");
        helper.assertTrue(owner.getInventory().isEmpty(), "The refund went to the player");

        // The chest is broken between paying and the refund: the item goes to the player, not away.
        try (var payment = new JobSupply.Payment()) {
            helper.assertTrue(payment.take(level, owner, job, hand, Items.TORCH, List.of()), "Could not pay the second time");
            other.clearContent();
            level.setBlockAndUpdate(helper.absolutePos(SECOND), Blocks.AIR.defaultBlockState());
        }
        helper.assertTrue(owner.getInventory().countItem(Items.TORCH) == 1, "An item paid from a chest that was then broken is gone");
        helper.succeed();
    }
}
