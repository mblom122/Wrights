package com.wrights.job;

import static com.wrights.job.WrightsGameTestsAssembler.into;
import static com.wrights.job.WrightsGameTestsAssembler.login;
import static com.wrights.job.WrightsGameTestsAssembler.logout;
import static com.wrights.job.WrightsGameTestsAssembler.place;

import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What is asked for twice while the network still plans it is made once. One iron ingot goes to the machine for each glass. */
@GameTestHolder("wrights")
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsOneOrder {
    private static final BlockPos FIRST = new BlockPos(3, 2, 3);
    private static final BlockPos SECOND = new BlockPos(3, 2, 8);

    private WrightsGameTestsOneOrder() {
    }

    /** With a second controller to link to, and two crafting units, so that a second order would be taken. */
    private static DigitalLink ae2(GameTestHelper helper, BlockPos at) {
        BlockPos pos = helper.absolutePos(at);
        WrightsGameTestsAe2Network.build(helper, pos, new ItemStack(Items.IRON_INGOT), new ItemStack(Items.GLASS));
        place(helper, pos.north(), "ae2:controller");
        place(helper, pos.east().south(), "ae2:1k_crafting_storage");
        return link(helper, DigitalLink.Kind.AE2, pos);
    }

    private static DigitalLink link(GameTestHelper helper, DigitalLink.Kind kind, BlockPos pos) {
        return new DigitalLink(kind, GlobalPos.of(helper.getLevel().dimension(), pos));
    }

    private static int sent(GameTestHelper helper, DigitalLink link) {
        return ((Container) helper.getLevel().getBlockEntity(link.pos().pos().above(2))).countItem(Items.IRON_INGOT);
    }

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void ae2IsAskedThroughTwoBlocks(GameTestHelper helper) {
        if (!DigitalNetworks.ae2Loaded()) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var link = ae2(helper, FIRST);
        var other = link(helper, DigitalLink.Kind.AE2, link.pos().pos().north());
        var player = login(helper);
        helper.runAfterDelay(60, () -> into(player, link, new ItemStack(Items.IRON_INGOT, 64)));
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(DigitalNetworks.online(level, other), "The other controller is off");
            helper.assertTrue(DigitalNetworks.requestCraft(player, level, link, Items.GLASS, 5) && DigitalNetworks.requestCraft(player, level, other, Items.GLASS, 5), "Not taken");
            helper.assertTrue(DigitalNetworks.crafting(level, other, Items.GLASS), "The other block does not know that it is planned");
        });
        helper.runAfterDelay(200, () -> {
            logout(player);
            helper.assertTrue(sent(helper, link) == 5, "Asked for 5, it makes " + sent(helper, link));
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void ae2IsAskedByTwoPlayers(GameTestHelper helper) {
        if (!DigitalNetworks.ae2Loaded()) {
            helper.succeed();
            return;
        }
        twoPlayers(helper, ae2(helper, FIRST));
    }

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void refinedStorageIsAskedByTwoPlayers(GameTestHelper helper) {
        if (!DigitalNetworks.rsLoaded()) {
            helper.succeed();
            return;
        }
        BlockPos pos = helper.absolutePos(FIRST);
        WrightsGameTestsRsNetwork.build(helper, pos, new ItemStack(Items.IRON_INGOT), new ItemStack(Items.GLASS));
        twoPlayers(helper, link(helper, DigitalLink.Kind.RS, pos));
    }

    /** There is iron for three. They are made, asking again makes no more, and more than that is refused. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void refinedStorageMakesWhatThereIsFor(GameTestHelper helper) {
        if (!DigitalNetworks.rsLoaded()) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(FIRST);
        WrightsGameTestsRsNetwork.build(helper, pos, new ItemStack(Items.IRON_INGOT), new ItemStack(Items.GLASS));
        var link = link(helper, DigitalLink.Kind.RS, pos);
        var player = login(helper);
        helper.runAfterDelay(60, () -> into(player, link, new ItemStack(Items.IRON_INGOT, 3)));
        helper.runAfterDelay(80, () -> helper.assertTrue(DigitalNetworks.requestCraft(player, level, link, Items.GLASS, 5), "Made nothing of the three"));
        helper.runAfterDelay(160, () -> {
            helper.assertTrue(sent(helper, link) == 3, "There is iron for 3, it makes " + sent(helper, link));
            helper.assertTrue(DigitalNetworks.requestCraft(player, level, link, Items.GLASS, 3), "It does not know of the three it makes");
            helper.assertTrue(!DigitalNetworks.requestCraft(player, level, link, Items.GLASS, 5), "Took an order without iron");
        });
        helper.runAfterDelay(220, () -> {
            logout(player);
            helper.assertTrue(sent(helper, link) == 3, "There was iron for 3, it makes " + sent(helper, link));
            helper.succeed();
        });
    }

    private static void twoPlayers(GameTestHelper helper, DigitalLink link) {
        var level = helper.getLevel();
        var one = login(helper);
        var two = login(helper);
        helper.runAfterDelay(60, () -> into(one, link, new ItemStack(Items.IRON_INGOT, 64)));
        helper.runAfterDelay(80, () -> helper.assertTrue(DigitalNetworks.requestCraft(one, level, link, Items.GLASS, 5)
                && DigitalNetworks.requestCraft(two, level, link, Items.GLASS, 5), "Not taken"));
        helper.runAfterDelay(200, () -> {
            logout(one);
            logout(two);
            helper.assertTrue(sent(helper, link) == 5, "Asked for 5, it makes " + sent(helper, link));
            helper.succeed();
        });
    }

    /** The player links another network before the first has begun: only the new one makes it. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void ae2DropsThePlanWhenAnotherNetworkIsLinked(GameTestHelper helper) {
        if (!DigitalNetworks.ae2Loaded()) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var library = SchematicLibrary.get(level.getServer());
        var first = ae2(helper, FIRST);
        var second = ae2(helper, SECOND);
        var player = login(helper);
        library.setDigital(player.getUUID(), first);
        helper.runAfterDelay(60, () -> {
            into(player, first, new ItemStack(Items.IRON_INGOT, 64));
            into(player, second, new ItemStack(Items.IRON_INGOT, 64));
        });
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(DigitalNetworks.requestCraft(player, level, first, Items.GLASS, 5), "The first did not take it");
            library.setDigital(player.getUUID(), second);
            helper.assertTrue(DigitalNetworks.requestCraft(player, level, second, Items.GLASS, 5), "The second did not take it");
        });
        helper.runAfterDelay(200, () -> {
            library.setDigital(player.getUUID(), DigitalLink.NONE);
            logout(player);
            helper.assertTrue(sent(helper, first) == 0 && sent(helper, second) == 5, "The first makes " + sent(helper, first) + " and the second " + sent(helper, second));
            helper.succeed();
        });
    }
}
