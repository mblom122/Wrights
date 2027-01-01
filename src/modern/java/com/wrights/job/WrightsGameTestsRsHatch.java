package com.wrights.job;

import com.wrights.WrightsMod;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.gametest.GameTest;
import com.wrights.gametest.GameTestHolder;
import com.wrights.gametest.PrefixGameTestTemplate;
import com.wrights.storage.DigitalNetworks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

import static com.wrights.job.WrightsGameTestsAssembler.assembler;
import static com.wrights.job.WrightsGameTestsAssembler.place;

/** What an Autocrafter of Refined Storage puts in an Advanced Assembler is one order, or comes out again. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsRsHatch {
    private WrightsGameTestsRsHatch() {
    }

    @GameTest(template = "test_empty")
    public static void aDeliveryIsAnOrderOrComesOut(GameTestHelper helper) {
        if (!DigitalNetworks.rsLoaded()) {
            helper.succeed();
            return;
        }
        WrightsGameTestsAssembler.online(helper, player -> {
            AdvancedAssemblerBlockEntity assembler = assembler(helper, player);
            BlockPos pos = assembler.getBlockPos();
            place(helper, pos.west(), "refinedstorage:autocrafter");
            ResourceHandler<ItemResource> hatch = helper.getLevel().getCapability(Capabilities.Item.BLOCK, pos, Direction.WEST);
            helper.assertTrue(hatch != null && hatch.getResource(0).isEmpty(), "No hatch, or it is not empty");
            // Nothing is made of dirt or of nine iron.
            helper.assertTrue(put(hatch, Items.DIRT, 1, true) == 0 && put(hatch, Items.IRON_INGOT, 9, true) == 0, "It took what nothing is made of");
            // Only asked.
            helper.assertTrue(put(hatch, Items.IRON_INGOT, 8, false) == 8 && assembler.orders().isEmpty() && assembler.done().isEmpty(), "Asking did something");
            helper.assertTrue(put(hatch, Items.IRON_INGOT, 8, true) == 8 && assembler.orders().size() == 1, "No order: " + assembler.orders());
            helper.assertFalse(hatch.getResource(0).isEmpty(), "It says that it is at rest");
            // A pattern that lacks something.
            helper.assertTrue(put(hatch, Items.IRON_INGOT, 3, true) == 3 && assembler.orders().size() == 1, "It ordered with too little");
            int out = assembler.done().stream().filter(each -> each.is(Items.IRON_INGOT)).mapToInt(each -> each.getCount()).sum();
            helper.assertTrue(out == 3, "Of the three iron, " + out + " came out");
        });
    }

    private static int put(ResourceHandler<ItemResource> hatch, Item item, int amount, boolean really) {
        try (Transaction transfer = Transaction.openRoot()) {
            int in = hatch.insert(ItemResource.of(item), amount, transfer);
            if (really) {
                transfer.commit();
            }
            return in;
        }
    }
}
