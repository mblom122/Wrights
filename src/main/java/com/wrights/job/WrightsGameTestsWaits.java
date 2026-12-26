package com.wrights.job;

import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.StorageIndex;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageWaits;
import com.wrights.logistics.WaitReason;

/**
 * A chest with work waiting and nobody doing it says why: a port with no wrights, a port with no power, no port at
 * all, no chest that takes the item, no chest that holds it. The mark goes when the cause is put right, and it is
 * never there while the work is being done.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsWaits {
    private static final ResourceLocation COBBLE = ResourceLocation.parse("minecraft:cobblestone");
    private static final ResourceLocation TORCH = ResourceLocation.parse("minecraft:torch");
    private static final BlockPos DUMP = new BlockPos(2, 1, 0);
    private static final BlockPos STORE = new BlockPos(2, 1, 2);
    private static final BlockPos THIRD = new BlockPos(0, 1, 2);

    private WrightsGameTestsWaits() {
    }

    private static Container tagged(GameTestHelper helper, ServerPlayer owner, BlockPos relative, ChestRole role, ChestFilter filter, ItemStack... stacks) {
        var barrel = WrightsGameTestsStorage.barrel(helper, relative, stacks);
        var outcome = StorageNets.tag(owner, helper.getLevel(), helper.absolutePos(relative), role, filter);
        helper.assertTrue(outcome.ok(), "Could not tag " + relative + " as " + role + ": " + outcome);
        return barrel;
    }

    private static GlobalPos at(GameTestHelper helper, BlockPos relative) {
        return GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(relative));
    }

    /** Looks at the chests of the test each tick, as the index does in its round and when a player closes a chest. */
    private static void watch(GameTestHelper helper, BlockPos... chests) {
        var server = helper.getLevel().getServer();
        helper.onEachTick(() -> {
            for (BlockPos chest : chests) {
                StorageIndex.look(server, StorageLedger.get(server), at(helper, chest));
            }
        });
    }

    private static WaitReason reason(GameTestHelper helper, BlockPos chest) {
        var wait = StorageWaits.of(at(helper, chest));
        return wait == null ? null : wait.reason();
    }

    private static void crew(WrightportBlockEntity port) {
        port.setSwarm(port.swarm().addUnit());
    }

    /** Waits for the reason, then puts the cause right, then wants the work done and the reason gone. */
    private static void told(GameTestHelper helper, BlockPos chest, WaitReason wanted, Runnable putRight, java.util.function.BooleanSupplier done) {
        long start = helper.getTick();
        boolean[] fixed = new boolean[1];
        helper.onEachTick(() -> {
            WaitReason now = reason(helper, chest);
            helper.assertTrue(now == null || helper.getTick() - start >= WaitReason.SHORT_WAIT, "Told " + now + " after " + (helper.getTick() - start) + " ticks, too soon");
            helper.assertTrue(now == null || now == wanted, "Told " + now + ", the cause is " + wanted);
        });
        helper.succeedWhen(() -> {
            if (!fixed[0]) {
                helper.assertTrue(reason(helper, chest) == wanted, "Not told " + wanted + " yet: " + reason(helper, chest));
                putRight.run();
                fixed[0] = true;
            }
            helper.assertTrue(done.getAsBoolean(), "The work is not done yet");
            helper.assertTrue(reason(helper, chest) == null, "Still told " + reason(helper, chest) + " with the work done");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void aPortWithNoWrightsIsToldOfAndTheMarkGoesWhenAWrightIsPutIn(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Empty");
        var port = WrightsGameTestsStorage.port(helper, owner);
        port.energyStorage().loadAmount(1000);
        var dump = tagged(helper, owner, DUMP, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 5));
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, null);
        watch(helper, DUMP, STORE);
        told(helper, DUMP, WaitReason.NO_WRIGHTS, () -> crew(port), () -> store.countItem(Items.COBBLESTONE) == 5 && dump.isEmpty());
    }

    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void wrightsThatAreSetToOtherWorkAreToldOf(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Digger");
        var port = WrightsGameTestsStorage.port(helper, owner);
        port.energyStorage().loadAmount(1000);
        crew(port);
        var book = com.wrights.crew.CrewBook.get(helper.getLevel().getServer());
        var wright = port.swarm().units().getFirst().id();
        book.work(owner.getUUID(), wright, java.util.Set.of(com.wrights.crew.JobType.QUARRY));
        var dump = tagged(helper, owner, DUMP, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 5));
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, null);
        watch(helper, DUMP, STORE);
        told(helper, DUMP, WaitReason.OTHER_WORK, () -> book.work(owner.getUUID(), wright, java.util.Set.of(com.wrights.crew.JobType.QUARRY, com.wrights.crew.JobType.HAUL)),
                () -> store.countItem(Items.COBBLESTONE) == 5 && dump.isEmpty());
    }

    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void aPortWithABlockAboveItIsToldOf(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Roof");
        var port = WrightsGameTestsStorage.port(helper, owner);
        port.energyStorage().loadAmount(1000);
        crew(port);
        BlockPos roof = port.getBlockPos().above(com.wrights.drone.PortalTrip.ABOVE);
        helper.getLevel().setBlockAndUpdate(roof, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        var dump = tagged(helper, owner, DUMP, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 5));
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, null);
        watch(helper, DUMP, STORE);
        told(helper, DUMP, WaitReason.PORT_BLOCKED, () -> helper.getLevel().removeBlock(roof, false), () -> store.countItem(Items.COBBLESTONE) == 5 && dump.isEmpty());
    }

    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void aPortWithNoPowerIsToldOf(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Dark");
        var port = WrightsGameTestsStorage.port(helper, owner);
        crew(port);
        var dump = tagged(helper, owner, DUMP, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 5));
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, null);
        watch(helper, DUMP, STORE);
        told(helper, DUMP, WaitReason.NO_POWER, () -> port.energyStorage().loadAmount(1000), () -> store.countItem(Items.COBBLESTONE) == 5 && dump.isEmpty());
    }

    /** Tagged with no port near, and again after the port it had was broken: both wait for a port. */
    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void aChestNoPortCoversIsToldOf(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Alone");
        var lone = tagged(helper, owner, THIRD, ChestRole.DUMP, null, new ItemStack(Items.DIRT, 3));
        var port = WrightsGameTestsStorage.port(helper, owner);
        crew(port);
        port.energyStorage().loadAmount(1000);
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of()));
        level.removeBlock(port.getBlockPos(), false);
        var dump = tagged(helper, owner, DUMP, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 5));
        watch(helper, DUMP, STORE, THIRD);
        helper.onEachTick(() -> helper.assertTrue(dump.countItem(Items.COBBLESTONE) == 5 && lone.countItem(Items.DIRT) == 3 && store.isEmpty(), "Something was moved or lost"));
        helper.succeedWhen(() -> helper.assertTrue(reason(helper, DUMP) == WaitReason.NO_PORT && reason(helper, THIRD) == WaitReason.NO_PORT,
                "Told " + reason(helper, DUMP) + " and " + reason(helper, THIRD)));
    }

    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void whatNoChestTakesIsNamed(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Odd");
        var port = WrightsGameTestsStorage.port(helper, owner);
        crew(port);
        port.energyStorage().loadAmount(1000);
        var dump = tagged(helper, owner, DUMP, ChestRole.DUMP, null, new ItemStack(Items.DIRT, 4));
        tagged(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of()));
        watch(helper, DUMP, STORE, THIRD);
        Container[] other = new Container[1];
        told(helper, DUMP, WaitReason.NO_ROOM, () -> {
            var wait = StorageWaits.of(at(helper, DUMP));
            helper.assertTrue(wait.item() == Items.DIRT, "It names " + wait.item());
            // The owner is sent it, and nobody else is.
            var sent = com.wrights.logistics.StorageSync.waits(owner);
            helper.assertTrue(sent.size() == 1 && sent.getFirst().pos().equals(at(helper, DUMP)) && sent.getFirst().reason() == WaitReason.NO_ROOM
                    && sent.getFirst().item().equals(java.util.Optional.of(ResourceLocation.parse("minecraft:dirt"))), "The owner is sent " + sent);
            helper.assertTrue(com.wrights.logistics.StorageSync.waits(WrightsGameTestsStorage.player(helper, "Stranger")).isEmpty(), "Another player is sent it");
            other[0] = tagged(helper, owner, THIRD, ChestRole.STORAGE, null);
        }, () -> other[0].countItem(Items.DIRT) == 4 && dump.isEmpty());
    }

    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void whatNoChestHoldsForARequestIsNamed(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Asking");
        var port = WrightsGameTestsStorage.port(helper, owner);
        crew(port);
        port.energyStorage().loadAmount(1000);
        var request = tagged(helper, owner, DUMP, ChestRole.REQUEST, ChestFilter.request(Map.of(TORCH, 6)));
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, null);
        watch(helper, DUMP, STORE);
        told(helper, DUMP, WaitReason.NO_STOCK, () -> {
            var wait = StorageWaits.of(at(helper, DUMP));
            helper.assertTrue(wait.item() == Items.TORCH, "It names " + wait.item());
            store.setItem(0, new ItemStack(Items.TORCH, 9));
        }, () -> request.countItem(Items.TORCH) == 6 && store.countItem(Items.TORCH) == 3);
    }

    /** A shulker box has empty places and takes no shulker box. The wright comes back with it, and the Dump chest says when the next try is. */
    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void whatDidNotFitIsToldOfWithTheTimeToTheNextTry(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Boxer");
        var port = WrightsGameTestsStorage.port(helper, owner);
        crew(port);
        port.energyStorage().loadAmount(1000);
        var box = net.minecraft.world.level.block.Blocks.SHULKER_BOX;
        helper.setBlock(STORE, box);
        helper.assertTrue(StorageNets.tag(owner, helper.getLevel(), helper.absolutePos(STORE), ChestRole.STORAGE, null).ok(), "Could not tag the shulker box");
        var dump = tagged(helper, owner, DUMP, ChestRole.DUMP, null, new ItemStack(box));
        watch(helper, DUMP, STORE, THIRD);
        Container[] other = new Container[1];
        told(helper, DUMP, WaitReason.REFUSED, () -> {
            var wait = StorageWaits.of(at(helper, DUMP));
            helper.assertTrue(wait.minutes() == 1 && dump.countItem(box.asItem()) == 1, "It says " + wait);
            other[0] = tagged(helper, owner, THIRD, ChestRole.STORAGE, null);
        }, () -> other[0].countItem(box.asItem()) == 1 && dump.isEmpty());
    }

    /** With a wright, power and a chest that takes the item, nothing is ever said, however long the hauling takes. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void nothingIsSaidWhileTheWorkIsBeingDone(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Busy");
        var port = WrightsGameTestsStorage.port(helper, owner);
        crew(port);
        port.energyStorage().loadAmount(100000);
        var dump = tagged(helper, owner, DUMP, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.DIRT, 64));
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, null);
        watch(helper, DUMP, STORE);
        long[] empty = {-1L};
        helper.onEachTick(() -> {
            helper.assertTrue(reason(helper, DUMP) == null && reason(helper, STORE) == null, "Told " + reason(helper, DUMP) + " while a wright is at work");
            if (empty[0] < 0L && dump.isEmpty()) {
                empty[0] = helper.getTick();
            }
        });
        helper.succeedWhen(() -> helper.assertTrue(empty[0] >= 0L && helper.getTick() >= empty[0] + WaitReason.SHORT_WAIT + 40L
                && store.countItem(Items.COBBLESTONE) == 128 && store.countItem(Items.DIRT) == 64, "Not all carried and settled yet"));
    }
}
