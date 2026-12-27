package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.RoleChestBlock;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.item.ControllerItem;
import com.wrights.item.ModItems;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.MachineAccess;
import com.wrights.logistics.SideTag;
import com.wrights.logistics.StorageEdits;
import com.wrights.logistics.StorageNets;
import com.wrights.network.ControllerClicks;
import com.wrights.network.StoragePayloads;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

/**
 * The hint of the Storage tool held against what the server does with the click, on real blocks. The rules asked here
 * touch nothing of the client, so a server can run them.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsStorageClicks {
    private static final BlockPos AT = new BlockPos(1, 1, 1);

    private WrightsGameTestsStorageClicks() {
    }

    private static StorageClicks.Spot spot(GameTestHelper helper, Direction face) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(AT);
        ChestTag tag = StorageNets.tagAt(level, pos);
        ChestRole fixed = RoleChestBlock.fixedRole(level.getBlockState(pos));
        var side = fixed != null || !MachineAccess.sided(level, pos) ? null : new StorageSides.Aim(pos, face, MachineAccess.known(level, pos), MachineAccess.open(level, pos, face),
                tag == null || tag.role() == ChestRole.STORAGE ? List.of() : tag.tags(), tag != null && tag.sided());
        return new StorageClicks.Spot(new StorageClicks.Aim(tag == null ? null : tag.role(), fixed, ControllerItem.opens(level, pos), false), side, MachineAccess.is(level, pos),
                MachineAccess.brews(level, pos), true);
    }

    /** A right-click as the game sends it, after the word that a tool has it when one has. */
    private static boolean opened(GameTestHelper helper, ServerPlayer player, Direction face, boolean taken) {
        var pos = helper.absolutePos(AT);
        if (taken) {
            ControllerClicks.take(player, pos);
        }
        var event = CommonHooks.onRightClickBlock(player, InteractionHand.MAIN_HAND, pos, new BlockHitResult(pos.getCenter(), face, pos, false));
        return !event.isCanceled() && !event.getUseBlock().isFalse();
    }

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void whatTheHintSaysIsWhatTheClickDoes(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(AT);
        ServerPlayer player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "HintReader"));
        for (ResearchNode node : new ResearchNode[] {StorageEdits.TAGS, StorageEdits.CHESTS, StorageEdits.MACHINES}) {
            ResearchLedger.get(level.getServer()).finish(player.getUUID(), node);
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        player.setPos(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 2.0D);
        // As after the Build tool: the server is not told that the player went on to Storage.
        BlueprintSessions.get(player).setMode(BlueprintSessions.Mode.BUILD);
        int rows = 0;
        ChestRole[] roles = {null, ChestRole.DUMP, ChestRole.STORAGE, ChestRole.SUPPLY, ChestRole.REQUEST, ChestRole.MACHINE};
        for (Block block : new Block[] {Blocks.CHEST, Blocks.BARREL, Blocks.FURNACE, Blocks.BLAST_FURNACE, Blocks.BREWING_STAND, Blocks.HOPPER,
                ModBlocks.roleChest(ChestRole.DUMP).get(), ModBlocks.roleChest(ChestRole.STORAGE).get()}) {
            for (ChestRole tagged : roles) {
                for (ChestRole pick : roles) {
                    for (Direction face : Direction.values()) {
                        StorageNets.untag(player, level, pos, true);
                        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                        level.setBlockAndUpdate(pos, block.defaultBlockState());
                        if (tagged != null) {
                            // As the first click would: some roles are refused on some blocks, and those stay without a tag.
                            StorageEdits.setRole(player, new StoragePayloads.SetRole(pos, tagged));
                            if (StorageNets.tagAt(level, pos) != null && MachineAccess.sided(level, pos) && tagged != ChestRole.STORAGE && face != Direction.DOWN) {
                                StorageEdits.side(player, StoragePayloads.SideEdit.less(pos, 1, SideTag.bit(Direction.DOWN)));
                            }
                        }
                        row(helper, player, StorageClicks.Pick.of(pick), face, block + " tagged " + tagged + ", picked " + pick + ", " + face);
                        rows++;
                    }
                }
            }
        }
        StorageNets.untag(player, level, pos, true);
        BlueprintSessions.remove(player.getUUID());
        helper.assertTrue(rows == 8 * 6 * 6 * 6, "rows: " + rows);
        helper.succeed();
    }

    private static void row(GameTestHelper helper, ServerPlayer player, StorageClicks.Pick pick, Direction face, String what) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(AT);
        StorageClicks.Spot spot = spot(helper, face);
        StorageClicks.Plan plan = StorageClicks.plan(pick, spot);
        ChestTag before = StorageNets.tagAt(level, pos);
        List<SideTag> had = before == null ? List.of() : new ArrayList<>(before.tags());
        String said = what + ", " + plan;
        boolean open = opened(helper, player, face, plan.use() != StorageClicks.Do.OPEN);
        helper.assertTrue(open == (plan.use() == StorageClicks.Do.OPEN), said + ": opened " + open);
        switch (plan.use()) {
            case TAG, CHANGE -> {
                var result = StorageEdits.setRole(player, new StoragePayloads.SetRole(pos, StorageClicks.sets(pick, spot.aim())));
                helper.assertTrue(result.ok(), said + ": " + result.outcome());
                helper.assertTrue(StorageNets.tagAt(level, pos).role() == StorageClicks.sets(pick, spot.aim()), said + ": " + StorageNets.tagAt(level, pos));
            }
            case SIDE_NEW, SIDE_MORE -> {
                var result = StorageEdits.side(player, StoragePayloads.SideEdit.click(pos, pick.role(), face));
                helper.assertTrue(result.ok(), said + ": " + result.outcome());
                var now = StorageNets.tagAt(level, pos).tags();
                int kept = spot.side().tags().size();
                helper.assertTrue(now.size() == kept + (plan.use() == StorageClicks.Do.SIDE_NEW ? 1 : 0), said + ": now " + now);
                helper.assertTrue(now.stream().anyMatch(tag -> tag.role() == pick.role() && (tag.sides() & plan.useSide().sides()) == plan.useSide().sides()), said + ": now " + now);
                return;
            }
            case NOT_MACHINE -> helper.assertFalse(StorageEdits.setRole(player, new StoragePayloads.SetRole(pos, ChestRole.MACHINE)).ok(), said + ": it was set all the same");
            case WHOLE_ONLY -> helper.assertFalse(StorageEdits.setRole(player, new StoragePayloads.SetRole(pos, ChestRole.STORAGE)).ok(), said + ": it was set all the same");
            default -> {
            }
        }
        if (plan.use() == StorageClicks.Do.TAG || plan.use() == StorageClicks.Do.CHANGE) {
            return;
        }
        switch (plan.back()) {
            case SIDE_LESS -> {
                helper.assertTrue(StorageEdits.side(player, StoragePayloads.SideEdit.less(pos, plan.backSide().tag(), plan.backSide().sides())).ok(), said);
                helper.assertTrue(StorageNets.tagAt(level, pos).tags().size() == had.size(), said + ": the tag is gone");
            }
            case REMOVE -> {
                helper.assertTrue((plan.backSide() == null ? StorageEdits.setRole(player, new StoragePayloads.SetRole(pos, null))
                        : StorageEdits.side(player, StoragePayloads.SideEdit.remove(pos, plan.backSide().tag()))).ok(), said);
                ChestTag after = StorageNets.tagAt(level, pos);
                helper.assertTrue(after == null ? had.size() <= 1 : after.tags().size() == had.size() - 1, said + ": left " + after);
            }
            case FIXED -> helper.assertFalse(StorageEdits.setRole(player, new StoragePayloads.SetRole(pos, null)).ok(), said + ": the tag came off");
            default -> {
            }
        }
    }
}
