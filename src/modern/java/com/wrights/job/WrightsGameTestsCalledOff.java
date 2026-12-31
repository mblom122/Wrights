package com.wrights.job;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.gametest.GameTest;
import com.wrights.gametest.GameTestHolder;
import com.wrights.gametest.PrefixGameTestTemplate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** Pipes and cables of other mods may call off a transfer. Then nothing has moved, and nothing is lost or made. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsCalledOff {
    private static final BlockPos AT = new BlockPos(2, 1, 2);
    private static final ItemResource COAL = ItemResource.of(Items.COAL);

    private WrightsGameTestsCalledOff() {
    }

    @GameTest(template = "test_empty")
    public static void aChestGivesBackWhatWasCalledOff(GameTestHelper helper) {
        ResourceHandler<ItemResource> chest = items(helper, ModBlocks.ROLE_CHESTS.getFirst().get());
        move(chest, 40, 0, true);
        // Onto a stack that is there already, into an empty slot, and out again.
        move(chest, 50, 0, false);
        expect(helper, chest, 40);
        move(chest, 0, 30, false);
        expect(helper, chest, 40);
        move(chest, 50, 30, true);
        expect(helper, chest, 60);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aGeneratorGivesBackFuelThatWasCalledOff(GameTestHelper helper) {
        ResourceHandler<ItemResource> fuel = items(helper, ModBlocks.COAL_GENERATOR.get());
        move(fuel, 10, 0, false);
        expect(helper, fuel, 0);
        move(fuel, 10, 0, true);
        move(fuel, 5, 0, false);
        expect(helper, fuel, 10);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aCableTakesBackWhatItHandedOn(GameTestHelper helper) {
        helper.setBlock(AT, ModBlocks.WRIGHTPORT.get());
        helper.setBlock(AT.west(), ModBlocks.ENERGY_CABLE.get());
        EnergyHandler port = energy(helper, AT, Direction.WEST);
        EnergyHandler cable = energy(helper, AT.west(), Direction.WEST);
        long before = port.getAmountAsLong();
        try (Transaction transfer = Transaction.openRoot()) {
            helper.assertTrue(cable.insert(100, transfer) == 100 && port.getAmountAsLong() == before + 100, "The cable does not reach the port");
        }
        helper.assertTrue(port.getAmountAsLong() == before, "The port kept " + (port.getAmountAsLong() - before));
        try (Transaction transfer = Transaction.openRoot()) {
            cable.insert(100, transfer);
            transfer.commit();
        }
        helper.assertTrue(port.getAmountAsLong() == before + 100, "The port got " + (port.getAmountAsLong() - before));
        helper.succeed();
    }

    private static ResourceHandler<ItemResource> items(GameTestHelper helper, Block block) {
        helper.setBlock(AT, block);
        return helper.getLevel().getCapability(Capabilities.Item.BLOCK, helper.absolutePos(AT), Direction.UP);
    }

    private static EnergyHandler energy(GameTestHelper helper, BlockPos at, Direction side) {
        return helper.getLevel().getCapability(Capabilities.Energy.BLOCK, helper.absolutePos(at), side);
    }

    private static void move(ResourceHandler<ItemResource> slots, int in, int out, boolean keep) {
        try (Transaction transfer = Transaction.openRoot()) {
            if (in > 0) {
                slots.insert(COAL, in, transfer);
            }
            if (out > 0) {
                slots.extract(COAL, out, transfer);
            }
            if (keep) {
                transfer.commit();
            }
        }
    }

    private static void expect(GameTestHelper helper, ResourceHandler<ItemResource> slots, int coal) {
        int there = 0;
        for (int slot = 0; slot < slots.size(); slot++) {
            there += slots.getResource(slot).equals(COAL) ? slots.getAmountAsInt(slot) : 0;
        }
        helper.assertTrue(there == coal, "There is " + there + " coal, not " + coal);
    }
}
