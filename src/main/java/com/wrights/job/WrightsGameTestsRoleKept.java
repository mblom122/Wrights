package com.wrights.job;

import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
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
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.StorageEdits;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.network.StoragePayloads;
import com.wrights.platform.Nbt;

/**
 * Changing a chest's role never destroys what the chest was told: its filter rules and its request lines stay with
 * the tag, unused while the role has no use for them, and are there again when the role comes back. Only taking
 * the tag away drops them. Every way of changing a role is counted here, rule by rule and line by line.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsRoleKept {
    private static final ResourceLocation COBBLE = ResourceLocation.parse("minecraft:cobblestone");
    private static final ResourceLocation DIRT = ResourceLocation.parse("minecraft:dirt");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final BlockPos FIRST = new BlockPos(2, 1, 0);
    private static final BlockPos SECOND = new BlockPos(0, 1, 2);
    private static final BlockPos THIRD = new BlockPos(2, 1, 2);
    private static final List<ChestFilter.Rule> RULES = List.of(ChestFilter.Rule.not(COAL), ChestFilter.Rule.take(DIRT));

    private WrightsGameTestsRoleKept() {
    }

    private static ServerPlayer player(GameTestHelper helper, String name) {
        ServerPlayer player = WrightsGameTestsStorage.player(helper, name);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        return player;
    }

    private static ChestTag tag(GameTestHelper helper, BlockPos relative) {
        return StorageLedger.get(helper.getLevel().getServer()).tag(GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(relative)));
    }

    private static void role(GameTestHelper helper, ServerPlayer player, BlockPos relative, ChestRole role) {
        var result = StorageEdits.setRole(player, new StoragePayloads.SetRole(helper.absolutePos(relative), role));
        helper.assertTrue(result.ok(), "The role of " + relative + " could not be set to " + role + ": " + result.outcome());
    }

    private static void rulesAre(GameTestHelper helper, BlockPos relative, ChestRole role, String when) {
        ChestTag tag = tag(helper, relative);
        helper.assertTrue(tag != null && tag.role() == role && tag.filter().rules().equals(RULES) && tag.filter().rules().size() == 2,
                when + ": the chest is " + (tag == null ? "untagged" : tag.role() + " with " + tag.filter().rules().size() + " rules " + tag.filter().rules()));
    }

    private static void linesAre(GameTestHelper helper, BlockPos relative, String when) {
        ChestTag tag = tag(helper, relative);
        helper.assertTrue(tag != null && tag.role() == ChestRole.REQUEST && tag.filter().wanted().equals(Map.of(COBBLE, 12, DIRT, 3)),
                when + ": the chest is " + (tag == null ? "untagged" : tag.role() + " with lines " + tag.filter().wanted()));
    }

    /** The click of the Storage tool, the role row and the settings screen all send the same message: this one. */
    @GameTest(template = "test_empty")
    public static void aRoleChangedByAClickAndBackKeepsEveryRuleAndEveryLine(GameTestHelper helper) {
        var player = player(helper, "Switcher");
        WrightsGameTestsStorage.barrel(helper, FIRST);
        WrightsGameTestsStorage.barrel(helper, SECOND);
        helper.assertTrue(StorageNets.tag(player, helper.getLevel(), helper.absolutePos(FIRST), ChestRole.STORAGE, ChestFilter.rules(RULES)).ok(), "Not tagged");
        helper.assertTrue(StorageNets.tag(player, helper.getLevel(), helper.absolutePos(SECOND), ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 12, DIRT, 3))).ok(), "Not tagged");
        helper.assertTrue(StorageNets.setPriority(player, helper.getLevel(), helper.absolutePos(FIRST), 7, false).ok(), "No priority");
        // The main thread's two cases: Storage to Supply and back, Request to Dump and back.
        role(helper, player, FIRST, ChestRole.SUPPLY);
        helper.assertTrue(tag(helper, FIRST).role() == ChestRole.SUPPLY, "Not a Supply chest");
        role(helper, player, FIRST, ChestRole.STORAGE);
        rulesAre(helper, FIRST, ChestRole.STORAGE, "Storage to Supply and back");
        role(helper, player, SECOND, ChestRole.DUMP);
        helper.assertTrue(tag(helper, SECOND).role() == ChestRole.DUMP && tag(helper, SECOND).filter().wanted().isEmpty() && !tag(helper, SECOND).filter().locked(),
                "A Dump chest uses lines or a filter: " + tag(helper, SECOND).filter());
        role(helper, player, SECOND, ChestRole.REQUEST);
        linesAre(helper, SECOND, "Request to Dump and back");
        // The long way round, through every role, for both.
        for (ChestRole next : new ChestRole[] {ChestRole.DUMP, ChestRole.REQUEST, ChestRole.SUPPLY, ChestRole.DUMP, ChestRole.STORAGE}) {
            role(helper, player, FIRST, next);
        }
        rulesAre(helper, FIRST, ChestRole.STORAGE, "Through every role and back");
        helper.assertTrue(tag(helper, FIRST).priority() == 7, "The priority is " + tag(helper, FIRST).priority());
        for (ChestRole next : new ChestRole[] {ChestRole.STORAGE, ChestRole.SUPPLY, ChestRole.DUMP, ChestRole.REQUEST}) {
            role(helper, player, SECOND, next);
        }
        linesAre(helper, SECOND, "Through every role and back");
        // A chest that has been both keeps both: lines given while it was a Request chest, rules from when it was Storage.
        role(helper, player, FIRST, ChestRole.REQUEST);
        helper.assertTrue(tag(helper, FIRST).filter().wanted().isEmpty(), "A new Request chest asks for " + tag(helper, FIRST).filter().wanted());
        helper.assertTrue(StorageNets.want(player, helper.getLevel(), helper.absolutePos(FIRST), COAL, 5, false).ok(), "No line");
        role(helper, player, FIRST, ChestRole.STORAGE);
        rulesAre(helper, FIRST, ChestRole.STORAGE, "After it was a Request chest with a line");
        role(helper, player, FIRST, ChestRole.REQUEST);
        helper.assertTrue(tag(helper, FIRST).filter().wanted().equals(Map.of(COAL, 5)), "Its line is " + tag(helper, FIRST).filter().wanted());
        // Only taking the tag away drops them.
        role(helper, player, FIRST, null);
        helper.assertTrue(tag(helper, FIRST) == null, "Still tagged");
        role(helper, player, FIRST, ChestRole.STORAGE);
        helper.assertTrue(tag(helper, FIRST).filter().rules().isEmpty() && !tag(helper, FIRST).filter().locked(), "A removed tag came back with " + tag(helper, FIRST).filter());
        role(helper, player, FIRST, ChestRole.REQUEST);
        helper.assertTrue(tag(helper, FIRST).filter().wanted().isEmpty(), "A removed tag came back with lines " + tag(helper, FIRST).filter().wanted());
        helper.succeed();
    }

    /** The command and every other caller that names a role and no filter. */
    @GameTest(template = "test_empty")
    public static void aRoleSetWithoutAFilterKeepsWhatTheChestHadAndAGivenFilterReplacesIt(GameTestHelper helper) {
        var player = player(helper, "Commander");
        var level = helper.getLevel();
        var at = helper.absolutePos(FIRST);
        WrightsGameTestsStorage.barrel(helper, FIRST);
        helper.assertTrue(StorageNets.tag(player, level, at, ChestRole.STORAGE, ChestFilter.rules(RULES)).ok(), "Not tagged");
        // /wrights storage tag <pos> supply, then storage, with no list of items.
        helper.assertTrue(StorageNets.tag(player, level, at, ChestRole.SUPPLY, null).ok() && StorageNets.tag(player, level, at, ChestRole.DUMP, null).ok()
                && StorageNets.tag(player, level, at, ChestRole.STORAGE, null).ok(), "Not retagged");
        rulesAre(helper, FIRST, ChestRole.STORAGE, "Retagged by command without a list");
        // The same role again with no list changes nothing.
        helper.assertTrue(StorageNets.tag(player, level, at, ChestRole.STORAGE, null).ok(), "Not retagged");
        rulesAre(helper, FIRST, ChestRole.STORAGE, "Tagged Storage again without a list");
        // A list that is given is what the chest takes from then on.
        helper.assertTrue(StorageNets.tag(player, level, at, ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of())).ok(), "Not retagged");
        helper.assertTrue(tag(helper, FIRST).filter().rules().equals(List.of(ChestFilter.Rule.take(COBBLE))), "A given list did not replace the rules: " + tag(helper, FIRST).filter().rules());
        helper.assertTrue(StorageNets.tag(player, level, at, ChestRole.STORAGE, ChestFilter.any()).ok() && !tag(helper, FIRST).filter().locked(), "Any did not replace the rules");
        // Request lines the same way.
        helper.assertTrue(StorageNets.tag(player, level, at, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 12, DIRT, 3))).ok()
                && StorageNets.tag(player, level, at, ChestRole.SUPPLY, null).ok() && StorageNets.tag(player, level, at, ChestRole.REQUEST, null).ok(), "Not retagged");
        linesAre(helper, FIRST, "Request to Supply and back by command");
        helper.succeed();
    }

    /** A chest a wright carries to another place takes its unused rules and lines along, and data from before reads as it did. */
    @GameTest(template = "test_empty")
    public static void aCarriedTagTakesItsUnusedRulesAndLinesAlong(GameTestHelper helper) {
        var player = player(helper, "Mover");
        var level = helper.getLevel();
        WrightsGameTestsStorage.barrel(helper, FIRST);
        WrightsGameTestsStorage.barrel(helper, SECOND);
        helper.assertTrue(StorageNets.tag(player, level, helper.absolutePos(FIRST), ChestRole.STORAGE, ChestFilter.rules(RULES)).ok(), "Not tagged");
        role(helper, player, FIRST, ChestRole.REQUEST);
        helper.assertTrue(StorageNets.want(player, level, helper.absolutePos(FIRST), COAL, 5, false).ok(), "No line");
        role(helper, player, FIRST, ChestRole.SUPPLY);
        var data = StorageNets.takeTag(level, helper.absolutePos(FIRST));
        helper.assertTrue(Nbt.getInt(data, "v") == 1 && Nbt.getString(data, "role").equals("supply") && tag(helper, FIRST) == null, "Taken as " + data);
        helper.assertTrue(StorageNets.putTag(level, helper.absolutePos(SECOND), data), "Not put");
        helper.assertTrue(tag(helper, SECOND).role() == ChestRole.SUPPLY, "Put as " + tag(helper, SECOND).role());
        role(helper, player, SECOND, ChestRole.STORAGE);
        rulesAre(helper, SECOND, ChestRole.STORAGE, "After being carried as a Supply chest");
        role(helper, player, SECOND, ChestRole.REQUEST);
        helper.assertTrue(tag(helper, SECOND).filter().wanted().equals(Map.of(COAL, 5)), "Its line after being carried is " + tag(helper, SECOND).filter().wanted());
        // Data from before, with a role and a filter and nothing more, is put as it always was.
        var old = StorageNets.takeTag(level, helper.absolutePos(SECOND));
        old.remove("rest_rules");
        old.remove("rest_lines");
        helper.assertTrue(StorageNets.putTag(level, helper.absolutePos(SECOND), old) && tag(helper, SECOND).filter().wanted().equals(Map.of(COAL, 5)), "Old data was not put");
        // And the world's own save.
        var ledger = StorageLedger.get(level.getServer());
        var loaded = StorageLedger.load(ledger.save(new net.minecraft.nbt.CompoundTag(), level.registryAccess()), level.registryAccess());
        helper.assertTrue(loaded.tag(tag(helper, SECOND).pos()).equals(tag(helper, SECOND)), "The tag changed in saving");
        helper.succeed();
    }

    /** Rules that are not in use decide nothing: a Supply chest gives what is asked for, and a Dump chest is emptied, whatever their old rules say. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void rulesThatAreNotInUseDecideNothingForTheWrights(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = player(helper, "Planner");
        var port = WrightsGameTestsStorage.port(helper, player);
        port.setSwarm(port.swarm().addUnit());
        port.energyStorage().loadAmount(2000);
        // Both were Storage chests that took dirt only and never coal.
        var supply = WrightsGameTestsStorage.barrel(helper, FIRST, new ItemStack(Items.COAL, 6));
        var dump = WrightsGameTestsStorage.barrel(helper, SECOND, new ItemStack(Items.COAL, 4));
        var request = WrightsGameTestsStorage.barrel(helper, THIRD);
        for (BlockPos at : List.of(FIRST, SECOND)) {
            helper.assertTrue(StorageNets.tag(player, level, helper.absolutePos(at), ChestRole.STORAGE, ChestFilter.rules(RULES)).ok(), "Not tagged");
        }
        role(helper, player, FIRST, ChestRole.SUPPLY);
        role(helper, player, SECOND, ChestRole.DUMP);
        helper.assertTrue(StorageNets.tag(player, level, helper.absolutePos(THIRD), ChestRole.REQUEST, ChestFilter.request(Map.of(COAL, 10))).ok(), "Not tagged");
        helper.succeedWhen(() -> {
            helper.assertTrue(request.countItem(Items.COAL) == 10 && supply.isEmpty() && dump.isEmpty(),
                    "The request chest holds " + request.countItem(Items.COAL) + " of 10 coal; supply " + supply.countItem(Items.COAL) + ", dump " + dump.countItem(Items.COAL));
            role(helper, player, FIRST, ChestRole.STORAGE);
            role(helper, player, SECOND, ChestRole.STORAGE);
            rulesAre(helper, FIRST, ChestRole.STORAGE, "The Supply chest afterwards");
            rulesAre(helper, SECOND, ChestRole.STORAGE, "The Dump chest afterwards");
        });
    }
}
