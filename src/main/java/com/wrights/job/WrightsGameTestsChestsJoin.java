package com.wrights.job;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;

/** The mod's own chests that stood there before the port did. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsChestsJoin {
    private WrightsGameTestsChestsJoin() {
    }

    /** All four kinds of the mod's own chests stand there first, and an ordinary chest with a tag. Then the port comes. */
    @GameTest(template = "test_empty")
    public static void theModsOwnChestsJoinAPortThatIsPlacedLater(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Early");
        var other = WrightsGameTestsStorage.player(helper, "Neighbour");
        var ledger = StorageLedger.get(level.getServer());
        List<BlockPos> own = new ArrayList<>();
        for (ChestRole role : ChestRole.CHESTS) {
            BlockPos pos = helper.absolutePos(new BlockPos(2, 1 + own.size(), 0));
            place(level, owner, pos, role);
            own.add(pos);
        }
        BlockPos foreign = helper.absolutePos(new BlockPos(2, 1, 2));
        place(level, other, foreign, ChestRole.STORAGE);
        BlockPos plain = helper.absolutePos(new BlockPos(0, 1, 2));
        level.setBlockAndUpdate(plain, Blocks.CHEST.defaultBlockState());
        helper.assertTrue(StorageNets.tag(owner, level, plain, ChestRole.STORAGE, null).ok(), "Not tagged");
        for (BlockPos pos : own) {
            helper.assertTrue(StorageNets.tagAt(level, pos).port() == null, "It has a port before there is one");
        }
        var port = WrightsGameTestsStorage.port(helper, owner);
        var home = GlobalPos.of(level.dimension(), port.getBlockPos());
        StorageNets.portLoaded(level, port.getBlockPos());
        StorageNets.adoptLoadedPorts(level.getServer());
        for (BlockPos pos : own) {
            helper.assertTrue(home.equals(StorageNets.tagAt(level, pos).port()), level.getBlockState(pos) + " did not join");
        }
        helper.assertTrue(StorageNets.netOfPort(level, port.getBlockPos()).chests().size() == own.size(), "Its net is " + StorageNets.netOfPort(level, port.getBlockPos()).chests());
        helper.assertTrue(StorageNets.tagAt(level, plain).port() == null, "The ordinary chest joined by itself");
        helper.assertTrue(StorageNets.tagAt(level, foreign).port() == null, "A chest of another player joined");
        // Tagged again it joins, as before.
        helper.assertTrue(StorageNets.tag(owner, level, plain, ChestRole.STORAGE, null).ok() && home.equals(StorageNets.tagAt(level, plain).port()), "Tagged again it did not join");
        // A second port nearer to a chest takes nothing from the first.
        BlockPos second = helper.absolutePos(new BlockPos(1, 1, 0));
        level.setBlockAndUpdate(second, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        ((WrightportBlockEntity) level.getBlockEntity(second)).assignOwner(owner.getUUID(), "Early");
        StorageNets.portLoaded(level, second);
        StorageNets.adoptLoadedPorts(level.getServer());
        for (BlockPos pos : own) {
            helper.assertTrue(home.equals(StorageNets.tagAt(level, pos).port()), level.getBlockState(pos) + " left a port that works");
        }
        for (BlockPos pos : own) {
            ledger.remove(GlobalPos.of(level.dimension(), pos));
        }
        ledger.remove(GlobalPos.of(level.dimension(), foreign));
        ledger.remove(GlobalPos.of(level.dimension(), plain));
        helper.succeed();
    }

    private static void place(ServerLevel level, ServerPlayer placer, BlockPos pos, ChestRole role) {
        var block = ModBlocks.roleChest(role).get();
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        block.setPlacedBy(level, pos, level.getBlockState(pos), placer, new ItemStack(block));
    }
}
