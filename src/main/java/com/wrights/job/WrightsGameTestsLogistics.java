package com.wrights.job;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.Loadout;
import com.wrights.logistics.ItemAccess;
import com.wrights.schematic.Schematic;

/** Chests, barrels and other mods' storage as the wrights see them. Uses live Minecraft registries. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsLogistics {
    /** Places a double chest and returns its left half; the right half is one block east. */
    static BlockPos doubleChest(ServerLevel level, BlockPos left) {
        var half = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        level.setBlockAndUpdate(left, half.setValue(ChestBlock.TYPE, ChestType.LEFT));
        level.setBlockAndUpdate(left.east(), half.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        return left;
    }

    @GameTest(template = "test_empty")
    public static void doubleChestIsOneStorageFromEitherHalf(GameTestHelper helper) {
        var level = helper.getLevel();
        var left = doubleChest(level, helper.absolutePos(new BlockPos(1, 1, 1)));
        var fromLeft = ItemAccess.at(level, left);
        var fromRight = ItemAccess.at(level, left.east());
        helper.assertTrue(fromLeft != null && fromLeft.slots() == 54, "The left half is not a 54 slot chest");
        helper.assertTrue(fromRight != null && fromRight.slots() == 54, "The right half is not a 54 slot chest");
        for (int stack = 0; stack < 30; stack++) {
            helper.assertTrue(fromLeft.insert(new ItemStack(Items.STONE, 64)).isEmpty(), "Stack " + stack + " did not fit");
        }
        helper.assertTrue(fromRight.count(Items.STONE) == 30 * 64, "The right half counts " + fromRight.count(Items.STONE));
        helper.assertTrue(fromRight.take(Items.STONE, 29 * 64 + 10) == 29 * 64 + 10, "Could not take across both halves");
        helper.assertTrue(fromLeft.count(Items.STONE) == 54, "The left half counts " + fromLeft.count(Items.STONE));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void barrelStorageKeepsNamesApartAndReturnsTheRest(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState());
        var barrel = (Container) level.getBlockEntity(pos);
        for (int slot = 2; slot < barrel.getContainerSize(); slot++) {
            barrel.setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        barrel.setItem(0, new ItemStack(Items.GLASS, 60));
        var access = ItemAccess.at(level, pos);
        helper.assertTrue(access != null && access.slots() == 27 && access.hasEmptySlot(), "The barrel is not a 27 slot storage");
        var named = new ItemStack(Items.GLASS, 3);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Marker"));
        helper.assertTrue(access.insert(named).isEmpty(), "The named glass did not fit");
        helper.assertTrue(barrel.getItem(0).getCount() == 60 && barrel.getItem(1).getCount() == 3
                && "Marker".equals(barrel.getItem(1).getHoverName().getString()), "Named glass merged with plain glass");
        helper.assertTrue(!access.hasEmptySlot(), "A full barrel reports an empty slot");
        var left = access.insert(new ItemStack(Items.GLASS, 10));
        helper.assertTrue(left.getCount() == 6 && barrel.getItem(0).getCount() == 64, "Only four glass fit, " + left.getCount() + " came back");
        helper.assertTrue(access.count(Items.GLASS) == 67, "The barrel counts " + access.count(Items.GLASS) + " glass");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void blocksWithoutItemsAndBlockedChestsAreNoStorage(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        helper.assertTrue(ItemAccess.at(level, pos) == null, "Stone counts as storage");
        level.setBlockAndUpdate(pos, Blocks.REINFORCED_DEEPSLATE.defaultBlockState());
        helper.assertTrue(ItemAccess.at(level, pos) == null, "A block with no crate in it counts as storage");
        level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
        helper.assertTrue(ItemAccess.at(level, pos) != null, "A free chest is no storage");
        level.setBlockAndUpdate(pos.above(), Blocks.STONE.defaultBlockState());
        helper.assertTrue(ItemAccess.at(level, pos) == null, "A chest under a solid block can still be used");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void capabilityOnlyStorageWorksSlotBySlot(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var items = WrightsGameTestsCrate.place(level, pos, 3);
        var access = ItemAccess.at(level, pos);
        helper.assertTrue(access != null && access.slots() == 3, "The crate is not seen through its capability");
        helper.assertTrue(access.insert(new ItemStack(Items.GLASS, 100)).isEmpty(), "100 glass did not fit in three slots");
        helper.assertTrue(items.getStackInSlot(0).getCount() == 64 && items.getStackInSlot(1).getCount() == 36, "Glass was not stacked");
        helper.assertTrue(access.insert(new ItemStack(Items.GLASS, 100)).getCount() == 8, "A full crate took more than it holds");
        helper.assertTrue(access.take(Items.GLASS, 70) == 70 && access.count(Items.GLASS) == 122, "Taking 70 left " + access.count(Items.GLASS));
        var one = access.extract(2, 1);
        helper.assertTrue(one.getCount() == 1 && access.restore(2, one).isEmpty() && items.getStackInSlot(2).getCount() == 64,
                "An item did not go back into its slot");
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        helper.assertTrue(ItemAccess.at(level, pos) == null, "A broken crate is still storage");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void portPaysFromACapabilityOnlyChestAndReturnsIntoIt(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.getMinecraft(level);
        var home = helper.absolutePos(new BlockPos(0, 1, 0));
        var supplies = helper.absolutePos(new BlockPos(1, 1, 0));
        var target = helper.absolutePos(new BlockPos(2, 1, 0));
        level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        level.setBlockAndUpdate(target, Blocks.DIRT.defaultBlockState());
        var crate = WrightsGameTestsCrate.place(level, supplies, 2);
        crate.setStackInSlot(0, new ItemStack(Items.GLASS, 2));
        var port = (WrightportBlockEntity) level.getBlockEntity(home);
        JobManager.bindPortChest(player, home, supplies, false);
        helper.assertTrue(supplies.equals(port.supplyChest()), "The crate could not be bound as the port's chest");
        helper.assertTrue(JobSupply.portSupplyReady(level, player, home), "A port with a crate has no supply");
        port.energyStorage().loadAmount(1000);
        var hand = new BuildJob.Hand();
        hand.homePort = home;
        hand.fit(Loadout.SCOUT);
        var job = BuildJob.shape(player.getUUID(), UUID.randomUUID(), level.dimension(), target, target);
        job.setShapeStream(0, 1, 1, 1, 0, 0, 0, false, target, "", 0, 0, 0L, true, "minecraft:dirt");
        job.setPasteOptions(false, false, false, false);
        job.setSupply(supplies, level.dimension());
        helper.assertTrue(JobSupply.hasAmount(player, level, job, hand, Items.GLASS, 2), "Two glass in the crate were not counted");
        helper.assertTrue(!JobSupply.hasAmount(player, level, job, hand, Items.GLASS, 3), "The crate counted more glass than it holds");

        // A placement that fails after paying gets its glass back into the same slot.
        try (var payment = new JobSupply.Payment()) {
            helper.assertTrue(payment.take(level, player, job, hand, Items.GLASS, List.of()), "Could not pay from the crate");
            helper.assertTrue(crate.getStackInSlot(0).getCount() == 1, "Paying did not take one glass");
        }
        helper.assertTrue(crate.getStackInSlot(0).getCount() == 2, "The refund did not return to the crate");

        var entry = new Schematic.Entry((short) 0, (short) 0, (short) 0, Blocks.GLASS.defaultBlockState(), false);
        CellPlacement.placeOne(level, player, job, target, entry, true, hand);
        helper.assertTrue(level.getBlockState(target).is(Blocks.GLASS), "The exchange failed");
        helper.assertTrue(crate.getStackInSlot(0).getCount() == 1 && crate.getStackInSlot(1).is(Items.DIRT),
                "The exchange should take one glass and return the dirt to the crate");
        helper.succeed();
    }
}
