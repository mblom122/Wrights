package com.wrights.job;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestFilter.Rule;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.HaulTrip;
import com.wrights.logistics.StorageBoards;
import com.wrights.logistics.StorageEdits;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageNets.Outcome;
import com.wrights.network.StoragePayloads;
import com.wrights.platform.Players;

/**
 * Two players side by side, each with a port, chests and wrights of their own. Neither's wrights take from, fill or
 * feed what the other tagged, and neither can change the other's tags, from the world, from the settings or from
 * the Storage page.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsTwoPlayers {
    private static final ResourceLocation COBBLE = ResourceLocation.parse("minecraft:cobblestone");
    private static final ResourceLocation RAW_IRON = ResourceLocation.parse("minecraft:raw_iron");
    private static final BlockPos HER_DUMP = new BlockPos(2, 1, 0);
    private static final BlockPos HER_STORE = new BlockPos(0, 1, 2);
    private static final BlockPos HIS_PORT = new BlockPos(2, 1, 2);
    private static final BlockPos HIS_STORE = new BlockPos(1, 2, 2);
    private static final BlockPos HIS_REQUEST = new BlockPos(1, 1, 2);
    private static final BlockPos HIS_FURNACE = new BlockPos(1, 2, 0);
    private static final BlockPos HIS_DUMP = new BlockPos(0, 2, 2);

    private WrightsGameTestsTwoPlayers() {
    }

    private static WrightportBlockEntity crewed(WrightportBlockEntity port, int energy) {
        port.setSwarm(port.swarm().addUnit().addUnit());
        port.energyStorage().loadAmount(energy);
        return port;
    }

    private static Container tagged(GameTestHelper helper, ServerPlayer owner, BlockPos relative, ChestRole role, ChestFilter filter, WrightportBlockEntity port, ItemStack... stacks) {
        var barrel = WrightsGameTestsStorage.barrel(helper, relative, stacks);
        var outcome = StorageNets.tag(owner, helper.getLevel(), helper.absolutePos(relative), role, filter, port.getBlockPos());
        helper.assertTrue(outcome.ok(), "Could not tag " + relative + " as " + role + ": " + outcome.outcome());
        return barrel;
    }

    private static GlobalPos at(GameTestHelper helper, BlockPos relative) {
        return GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(relative));
    }

    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void onePlayersWrightsLeaveTheOthersChestsAndMachinesAlone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var she = WrightsGameTestsStorage.player(helper, "Hers");
        var he = WrightsGameTestsStorage.player(helper, "His");
        int energy = 5000;
        var herPort = crewed(WrightsGameTestsStorage.port(helper, she), energy);
        level.setBlockAndUpdate(helper.absolutePos(HIS_PORT), ModBlocks.WRIGHTPORT.get().defaultBlockState());
        var hisPort = (WrightportBlockEntity) level.getBlockEntity(helper.absolutePos(HIS_PORT));
        hisPort.assignOwner(he.getUUID(), Players.name(he.getGameProfile()));
        crewed(hisPort, energy);
        // Hers: a Dump chest with stone, raw iron and coal, and a Storage chest that takes anything.
        var herDump = tagged(helper, she, HER_DUMP, ChestRole.DUMP, null, herPort, new ItemStack(Items.COBBLESTONE, 20), new ItemStack(Items.RAW_IRON, 9), new ItemStack(Items.COAL, 8));
        var herStore = tagged(helper, she, HER_STORE, ChestRole.STORAGE, ChestFilter.any(), herPort);
        // His: everything that would like her things. A Storage chest that takes anything first of all, a Request
        // chest that asks for her stone and iron, a furnace fed raw iron and burning coal, and a Dump chest of his own.
        var hisStore = tagged(helper, he, HIS_STORE, ChestRole.STORAGE, ChestFilter.any(), hisPort);
        StorageLedger ledger = StorageLedger.get(level.getServer());
        ledger.put(ledger.tag(at(helper, HIS_STORE)).withPriority(10));
        var hisRequest = tagged(helper, he, HIS_REQUEST, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 20, RAW_IRON, 9)), hisPort);
        level.setBlockAndUpdate(helper.absolutePos(HIS_FURNACE), Blocks.FURNACE.defaultBlockState());
        helper.assertTrue(StorageNets.tag(he, level, helper.absolutePos(HIS_FURNACE), ChestRole.MACHINE, ChestFilter.rules(List.of(Rule.take(RAW_IRON))), hisPort.getBlockPos()).ok(),
                "His furnace could not be tagged");
        var hisFurnace = (Container) level.getBlockEntity(helper.absolutePos(HIS_FURNACE));
        var hisDump = tagged(helper, he, HIS_DUMP, ChestRole.DUMP, null, hisPort, new ItemStack(Items.DIRT, 5));
        int[] hauls = {0, 0};
        java.util.Set<java.util.UUID> counted = new java.util.HashSet<>();
        helper.onEachTick(() -> {
            for (HaulTrip trip : ledger.trips()) {
                boolean hers = trip.port().equals(GlobalPos.of(level.dimension(), herPort.getBlockPos()));
                if (!hers && !trip.port().equals(GlobalPos.of(level.dimension(), hisPort.getBlockPos()))) {
                    // A haul of another test that runs beside this one.
                    continue;
                }
                java.util.UUID owner = hers ? she.getUUID() : he.getUUID();
                for (GlobalPos end : List.of(trip.source(), trip.target())) {
                    ChestTag tag = ledger.tag(end);
                    helper.assertTrue(tag == null || tag.ownedBy(owner), (hers ? "Her" : "His") + " wright flies to a chest of the other player: " + tag);
                }
                if (counted.add(trip.id())) {
                    hauls[hers ? 0 : 1]++;
                }
            }
            helper.assertTrue(hisRequest.isEmpty() && hisFurnace.isEmpty(), "Something of hers came into his request chest or his furnace");
            helper.assertTrue(hisStore.countItem(Items.COBBLESTONE) + hisStore.countItem(Items.RAW_IRON) + hisStore.countItem(Items.COAL) == 0, "Something of hers lies in his storage chest");
            helper.assertTrue(herStore.countItem(Items.DIRT) == 0 && herDump.countItem(Items.DIRT) == 0, "His dirt lies in one of her chests");
        });
        helper.succeedWhen(() -> {
            boolean flying = ledger.trips().stream().anyMatch(trip -> trip.port().pos().equals(herPort.getBlockPos()) || trip.port().pos().equals(hisPort.getBlockPos()));
            helper.assertTrue(!flying && helper.getTick() > 600, "Hauls are still flown, or it is too early to say");
            helper.assertTrue(herStore.countItem(Items.COBBLESTONE) == 20 && herStore.countItem(Items.RAW_IRON) == 9 && herStore.countItem(Items.COAL) == 8 && herDump.isEmpty(),
                    "Her things are not all in her storage chest: " + herStore.countItem(Items.COBBLESTONE) + " stone, " + herStore.countItem(Items.RAW_IRON) + " iron, "
                            + herStore.countItem(Items.COAL) + " coal");
            helper.assertTrue(hisStore.countItem(Items.DIRT) == 5 && hisDump.isEmpty(), "His dirt is not in his storage chest: " + hisStore.countItem(Items.DIRT));
            // Each port paid for its own hauls and no more: hers for her 37 items, his for his 5.
            int carry = WrightsConfig.haulCarry(com.wrights.drone.WrightTier.SCOUT);
            int herPaid = energy - herPort.energyStored();
            int hisPaid = energy - hisPort.energyStored();
            helper.assertTrue(hisPaid == WrightsConfig.haulEnergy(5) && hauls[1] == 1, "His port paid " + hisPaid + " FE for " + hauls[1] + " hauls, not for one of five dirt");
            helper.assertTrue(herPaid > 0 && hauls[0] >= (37 + carry - 1) / carry, "Her port paid " + herPaid + " FE for " + hauls[0] + " hauls");
            WrightsMod.LOGGER.info("Two players: her port flew {} hauls for {} FE, his {} for {} FE, and nothing crossed over", hauls[0], herPaid, hauls[1], hisPaid);
        });
    }

    @GameTest(template = "test_empty")
    public static void onePlayerCannotChangeTheOthersTagsByAnyWay(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var she = WrightsGameTestsStorage.player(helper, "Hers");
        var he = WrightsGameTestsStorage.player(helper, "His");
        com.wrights.research.ResearchLedger.get(level.getServer()).finish(he.getUUID(), com.wrights.research.ResearchNode.MACHINE_FEEDING);
        com.wrights.research.ResearchLedger.get(level.getServer()).finish(she.getUUID(), com.wrights.research.ResearchNode.MACHINE_FEEDING);
        // Both hold the controller, so that neither is refused for not holding it.
        she.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(com.wrights.item.ModItems.CONTROLLER.get()));
        he.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(com.wrights.item.ModItems.CONTROLLER.get()));
        var herPort = WrightsGameTestsStorage.port(helper, she);
        tagged(helper, she, HER_STORE, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.take(COBBLE))), herPort, new ItemStack(Items.COBBLESTONE, 3));
        tagged(helper, she, HIS_REQUEST, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 4)), herPort);
        level.setBlockAndUpdate(helper.absolutePos(HIS_FURNACE), Blocks.FURNACE.defaultBlockState());
        helper.assertTrue(StorageNets.tag(she, level, helper.absolutePos(HIS_FURNACE), ChestRole.MACHINE, ChestFilter.rules(List.of(Rule.take(RAW_IRON))), herPort.getBlockPos()).ok(),
                "Her furnace could not be tagged");
        StorageLedger ledger = StorageLedger.get(level.getServer());
        BlockPos store = helper.absolutePos(HER_STORE);
        GlobalPos storeAt = at(helper, HER_STORE);
        GlobalPos requestAt = at(helper, HIS_REQUEST);
        GlobalPos furnaceAt = at(helper, HIS_FURNACE);
        ChestTag storeTag = ledger.tag(storeAt);
        ChestTag requestTag = ledger.tag(requestAt);
        ChestTag furnaceTag = ledger.tag(furnaceAt);
        // The same asks made by her change something: so a refusal below is for who asks, not for how it is asked.
        helper.assertTrue(StorageEdits.setPriority(she, new StoragePayloads.SetPriority(store, 2)).ok() && ledger.tag(storeAt).priority() == 2, "She could not set her own priority");
        helper.assertTrue(StorageBoards.rename(she, new StoragePayloads.PageRename(storeAt, "Hers")).ok() && ledger.tag(storeAt).name().equals("Hers"), "She could not name her own chest");
        storeTag = ledger.tag(storeAt);
        Map<String, Supplier<Outcome>> asks = new java.util.LinkedHashMap<>();
        asks.put("tag in the world", () -> StorageNets.tag(he, level, store, ChestRole.DUMP, null).outcome());
        asks.put("tag through her port", () -> StorageNets.tag(he, level, store, ChestRole.DUMP, null, herPort.getBlockPos()).outcome());
        asks.put("untag", () -> StorageNets.untag(he, level, store, false).outcome());
        asks.put("role by a click", () -> StorageEdits.setRole(he, new StoragePayloads.SetRole(store, ChestRole.DUMP)).outcome());
        asks.put("role removed by a click", () -> StorageEdits.setRole(he, new StoragePayloads.SetRole(store, null)).outcome());
        asks.put("machine role by a click", () -> StorageEdits.setRole(he, new StoragePayloads.SetRole(furnaceAt.pos(), ChestRole.STORAGE)).outcome());
        asks.put("filter", () -> StorageEdits.setFilter(he, new StoragePayloads.SetFilter(store, ChestFilter.Mode.ANY, List.of(), List.of())).outcome());
        asks.put("want", () -> StorageEdits.setWant(he, new StoragePayloads.SetWant(requestAt.pos(), COBBLE, 64)).outcome());
        asks.put("priority", () -> StorageEdits.setPriority(he, new StoragePayloads.SetPriority(store, 9)).outcome());
        asks.put("label", () -> StorageBoards.label(he, new StoragePayloads.LabelSet(storeAt, StoragePayloads.LabelSet.COLOR, 3, Optional.empty())).outcome());
        asks.put("name", () -> StorageBoards.rename(he, new StoragePayloads.PageRename(storeAt, "His")).outcome());
        asks.put("page priority", () -> StorageBoards.set(he, new StoragePayloads.PageSet(storeAt, StoragePayloads.PageSet.PRIORITY, 9)).outcome());
        asks.put("page remove", () -> StorageBoards.set(he, new StoragePayloads.PageSet(storeAt, StoragePayloads.PageSet.REMOVE, 0)).outcome());
        asks.put("page toggle", () -> StorageBoards.toggle(he, new StoragePayloads.PageToggle(storeAt, RAW_IRON)).outcome());
        asks.put("rule", () -> StorageBoards.rule(he, new StoragePayloads.RuleEdit(storeAt, StoragePayloads.RuleEdit.ADD, 0, 0, Optional.of(Rule.take(RAW_IRON)))).outcome());
        asks.put("rule removed", () -> StorageBoards.rule(he, new StoragePayloads.RuleEdit(storeAt, StoragePayloads.RuleEdit.REMOVE, 0, 0, Optional.empty())).outcome());
        asks.put("machine rule", () -> StorageBoards.rule(he, new StoragePayloads.RuleEdit(furnaceAt, StoragePayloads.RuleEdit.ADD, 0, 0, Optional.of(Rule.take(COBBLE)))).outcome());
        asks.put("fuel", () -> StorageBoards.fuel(he, new StoragePayloads.FuelEdit(furnaceAt, StoragePayloads.FuelEdit.ADD, Optional.of(ResourceLocation.parse("minecraft:oak_planks")))).outcome());
        asks.put("sort", () -> StorageBoards.sort(he, new StoragePayloads.SortAsk(storeAt, true)).outcome());
        asks.put("page want", () -> StorageBoards.want(he, new StoragePayloads.PageWant(requestAt, COBBLE, 64)).outcome());
        StringBuilder said = new StringBuilder();
        for (var ask : asks.entrySet()) {
            Outcome outcome = ask.getValue().get();
            helper.assertTrue(outcome != Outcome.OK, "He changed her chest: " + ask.getKey());
            helper.assertTrue(outcome == Outcome.NOT_YOURS || outcome == Outcome.NO_TAG, "He was refused for another reason than whose it is: " + ask.getKey() + " said " + outcome);
            helper.assertTrue(storeTag.equals(ledger.tag(storeAt)) && requestTag.equals(ledger.tag(requestAt)) && furnaceTag.equals(ledger.tag(furnaceAt)),
                    "Her tags changed after: " + ask.getKey());
            said.append(ask.getKey()).append('=').append(outcome).append(' ');
        }
        // Her Storage page is not his to read either: asked for her port, he is shown nothing of hers.
        var page = StorageBoards.view(he, Optional.of(GlobalPos.of(level.dimension(), herPort.getBlockPos())), false, 0);
        helper.assertTrue(page.rows().isEmpty(), "He reads " + page.rows().size() + " rows of her Storage page");
        helper.assertTrue(((Container) level.getBlockEntity(store)).countItem(Items.COBBLESTONE) == 3, "Her chest was emptied");
        WrightsMod.LOGGER.info("Two players, {} ways to change another's tag, all refused: {}", asks.size(), said);
        helper.succeed();
    }
}
