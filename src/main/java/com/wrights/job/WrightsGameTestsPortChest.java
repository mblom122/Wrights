package com.wrights.job;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.logistics.BoundChest;
import com.wrights.logistics.BoundChest.State;

/** What a port says about the chest it is bound to. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsPortChest {
    private static final BlockPos PORT = new BlockPos(1, 1, 0);
    private static final BlockPos CHEST = new BlockPos(1, 1, 2);

    private WrightsGameTestsPortChest() {
    }

    private static void chest(GameTestHelper helper, boolean full) {
        helper.setBlock(CHEST, Blocks.CHEST);
        ChestBlockEntity chest = WrightsGameTestsHelp.blockEntity(helper, CHEST);
        chest.applyComponents(net.minecraft.core.component.DataComponentMap.builder().set(DataComponents.CUSTOM_NAME, Component.literal("Stone here")).build(),
                net.minecraft.core.component.DataComponentPatch.EMPTY);
        for (int i = 0; full && i < chest.getContainerSize(); i++) {
            chest.setItem(i, new ItemStack(Items.STONE, 64));
        }
    }

    private static void is(GameTestHelper helper, State state, BoundChest found) {
        helper.assertTrue(found.state() == state, "Should be " + state + " and is " + found.state());
    }

    @GameTest(template = "test_empty", timeoutTicks = 40)
    public static void aPortTellsHowItsChestIs(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(PORT);
        helper.setBlock(PORT, ModBlocks.WRIGHTPORT.get());
        WrightportBlockEntity port = WrightsGameTestsHelp.blockEntity(helper, PORT);
        is(helper, State.NONE, BoundChest.ofPort(level, at));
        chest(helper, false);
        port.setSupplyChest(helper.absolutePos(CHEST));
        BoundChest bound = BoundChest.ofPort(level, at);
        is(helper, State.OK, bound);
        helper.assertTrue(bound.name().getString().equals("Stone here"), "Its name is " + bound.name().getString());
        helper.assertTrue(helper.absolutePos(CHEST).equals(bound.pos()), "Its place");
        chest(helper, true);
        is(helper, State.FULL, BoundChest.ofPort(level, at));
        chest(helper, false);
        helper.setBlock(CHEST.above(), Blocks.STONE);
        is(helper, State.FAR, BoundChest.ofPort(level, at));
        helper.setBlock(CHEST.above(), Blocks.AIR);
        helper.setBlock(CHEST, Blocks.AIR);
        is(helper, State.GONE, BoundChest.ofPort(level, at));
        port.setSupplyChest(at.offset(4000, 0, 0));
        is(helper, State.FAR, BoundChest.ofPort(level, at));
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 40)
    public static void thePlayersOwnChestIsToldTheSameWay(GameTestHelper helper) {
        ServerPlayer player = WrightsGameTestsAssembler.fake(helper);
        BlueprintSessions.get(player).setSupply(null, null);
        is(helper, State.NONE, BoundChest.ofPlayer(player));
        chest(helper, false);
        GlobalPos at = GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(CHEST));
        BlueprintSessions.get(player).setSupply(at.pos(), at.dimension());
        is(helper, State.OK, BoundChest.ofPlayer(player));
        chest(helper, true);
        is(helper, State.FULL, BoundChest.ofPlayer(player));
        helper.setBlock(CHEST, Blocks.AIR);
        is(helper, State.GONE, BoundChest.ofPlayer(player));
        // A chest far off still works for a job, and is not loaded just to tell about it.
        BlueprintSessions.get(player).setSupply(at.pos().offset(4000, 0, 0), at.dimension());
        is(helper, State.OK, BoundChest.ofPlayer(player));
        helper.succeed();
    }
}
