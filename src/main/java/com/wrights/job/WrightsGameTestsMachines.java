package com.wrights.job;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.WrightTier;
import com.wrights.item.ModItems;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestFilter.Rule;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.HaulTrip;
import com.wrights.logistics.MachineAccess;
import com.wrights.logistics.StorageBoards;
import com.wrights.logistics.StorageEdits;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageNets.Outcome;
import com.wrights.network.StoragePayloads;
import com.wrights.network.StoragePayloads.FuelEdit;
import com.wrights.schematic.SchematicLibrary;

/**
 * Blocks tagged as a machine: wrights put in what the tag's rules name, keep the fuel of a furnace up, and carry
 * out what the machine has made. Every test that moves items counts them in the chests, in the machine and in the
 * air on every tick, and the exact counts at the end.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsMachines {
    /**
     * The kinds of item this class's tests use. A check for items on the ground counts these and the mod's own
     * items only: other tests run close by, and a torch that fell from one of them is none of this test's business.
     */
    private static final java.util.Set<net.minecraft.world.item.Item> OWN_KINDS = java.util.Set.of(net.minecraft.world.item.Items.BLAZE_POWDER, net.minecraft.world.item.Items.CHARCOAL, net.minecraft.world.item.Items.COAL, net.minecraft.world.item.Items.COBBLESTONE, net.minecraft.world.item.Items.DIRT, net.minecraft.world.item.Items.GLASS, net.minecraft.world.item.Items.GRAVEL, net.minecraft.world.item.Items.HONEY_BOTTLE, net.minecraft.world.item.Items.IRON_INGOT, net.minecraft.world.item.Items.LAVA_BUCKET, net.minecraft.world.item.Items.MILK_BUCKET, net.minecraft.world.item.Items.NETHER_WART, net.minecraft.world.item.Items.POTION, net.minecraft.world.item.Items.RAW_GOLD, net.minecraft.world.item.Items.RAW_IRON, net.minecraft.world.item.Items.SAND, net.minecraft.world.item.Items.STICK, net.minecraft.world.item.Items.WATER_BUCKET);

    private static boolean own(net.minecraft.world.entity.item.ItemEntity lying) {
        return OWN_KINDS.contains(lying.getItem().getItem())
                || net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(lying.getItem().getItem()).getNamespace().equals("wrights");
    }

    private static final ResourceLocation RAW_IRON = ResourceLocation.parse("minecraft:raw_iron");
    private static final ResourceLocation IRON_INGOT = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final ResourceLocation CHARCOAL = ResourceLocation.parse("minecraft:charcoal");
    private static final ResourceLocation RAW_GOLD = ResourceLocation.parse("minecraft:raw_gold");

    // The port stands at 0, 1, 0. These are the three other corners of the test, all inside its 3 by 3 by 3.
    private static final BlockPos STORE = new BlockPos(2, 1, 0);
    private static final BlockPos MACHINE = new BlockPos(0, 1, 2);
    private static final BlockPos INGOTS = new BlockPos(2, 1, 2);

    private WrightsGameTestsMachines() {
    }

    private static WrightportBlockEntity crewedPort(GameTestHelper helper, ServerPlayer owner, int wrights, int energy) {
        var port = WrightsGameTestsStorage.port(helper, owner);
        var swarm = port.swarm();
        for (int i = 0; i < wrights; i++) {
            swarm = swarm.addUnit();
        }
        port.setSwarm(swarm);
        port.energyStorage().loadAmount(energy);
        return port;
    }

    private static Container tagged(GameTestHelper helper, ServerPlayer owner, BlockPos relative, ChestRole role, ChestFilter filter, ItemStack... stacks) {
        var barrel = WrightsGameTestsStorage.barrel(helper, relative, stacks);
        var outcome = StorageNets.tag(owner, helper.getLevel(), helper.absolutePos(relative), role, filter);
        helper.assertTrue(outcome.ok(), "Could not tag " + relative + " as " + role + ": " + outcome.outcome());
        return barrel;
    }

    /** A furnace of some kind at the machine's place, tagged as a machine that is fed by these rules. */
    private static Container machine(GameTestHelper helper, ServerPlayer owner, Block block, List<Rule> rules) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(MACHINE);
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        var outcome = StorageNets.tag(owner, level, pos, ChestRole.MACHINE, ChestFilter.rules(rules));
        helper.assertTrue(outcome.ok(), "Could not tag the " + block + " as a machine: " + outcome.outcome());
        return (Container) level.getBlockEntity(pos);
    }

    private static GlobalPos at(GameTestHelper helper, BlockPos relative) {
        return GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(relative));
    }

    private static ChestTag tag(GameTestHelper helper, BlockPos relative) {
        return StorageLedger.get(helper.getLevel().getServer()).tag(at(helper, relative));
    }

    private static List<HaulTrip> trips(ServerLevel level, WrightportBlockEntity port) {
        var home = GlobalPos.of(level.dimension(), port.getBlockPos());
        return StorageLedger.get(level.getServer()).trips().stream().filter(trip -> trip.port().equals(home)).toList();
    }

    private static int carried(List<HaulTrip> out, Item item) {
        int total = 0;
        for (HaulTrip trip : out) {
            for (ItemStack stack : trip.cargo()) {
                total += stack.is(item) ? stack.getCount() : 0;
            }
        }
        return total;
    }

    private static int slot(Container container, int slot, Item item) {
        return container.getItem(slot).is(item) ? container.getItem(slot).getCount() : 0;
    }

    /** Items of a kind lying on the ground in and around the test. */
    private static int dropped(GameTestHelper helper, Item item) {
        AABB box = new AABB(helper.absolutePos(new BlockPos(1, 1, 1))).inflate(6.0D);
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, box, entity -> entity.getItem().is(item)).stream().mapToInt(entity -> entity.getItem().getCount()).sum();
    }

    // ------------------------------------------------------------------ what can be a machine

    @GameTest(template = "test_empty")
    public static void onlyABlockWithSidesOfItsOwnCanBeAMachine(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Tagger");
        WrightsGameTestsStorage.port(helper, owner);
        var pos = helper.absolutePos(MACHINE);
        for (Block block : List.of(Blocks.FURNACE, Blocks.BLAST_FURNACE, Blocks.SMOKER)) {
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            helper.assertTrue(MachineAccess.is(level, pos), block + " is no machine");
            var sides = MachineAccess.at(level, pos);
            helper.assertTrue(sides.fuel() != null && sides.cooks() != null && sides.input().slots() == 1 && sides.fuel().slots() == 1, block + " has the wrong sides");
            helper.assertTrue(StorageNets.tag(owner, level, pos, ChestRole.MACHINE, null).ok(), block + " could not be tagged as a machine");
            // A furnace can still be any of the four chest roles, as before.
            helper.assertTrue(StorageNets.tag(owner, level, pos, ChestRole.STORAGE, null).ok(), block + " could no longer be a Storage chest");
            StorageNets.untag(owner, level, pos, true);
        }
        // Chests of every kind, a hopper and a shulker box hold items and have no side for what goes in and another for what comes out.
        for (Block block : List.of(Blocks.BARREL, Blocks.CHEST, Blocks.HOPPER, Blocks.SHULKER_BOX, Blocks.DROPPER, com.wrights.block.ModBlocks.roleChest(ChestRole.STORAGE).get())) {
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            helper.assertTrue(!MachineAccess.is(level, pos), block + " is taken for a machine");
            var outcome = StorageNets.tag(owner, level, pos, ChestRole.MACHINE, null).outcome();
            helper.assertTrue(outcome == Outcome.NOT_MACHINE, block + " as a machine: " + outcome);
            helper.assertTrue(tag(helper, MACHINE) == null || tag(helper, MACHINE).role() != ChestRole.MACHINE, block + " got the Machine role");
            StorageNets.untag(owner, level, pos, true);
        }
        // What holds no items is no storage at all, and air is nothing.
        level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        helper.assertTrue(StorageNets.tag(owner, level, pos, ChestRole.MACHINE, null).outcome() == Outcome.NOT_STORAGE, "Stone as a machine");
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        helper.assertTrue(!MachineAccess.is(level, pos), "Air is taken for a machine");
        // Another mod's machine: items in on top, out below.
        WrightsGameTestsMill.place(level, pos, 2, 5, stack -> true);
        helper.assertTrue(MachineAccess.is(level, pos) && MachineAccess.at(level, pos).fuel() == null && MachineAccess.at(level, pos).cooks() == null, "The mill is no machine");
        helper.assertTrue(StorageNets.tag(owner, level, pos, ChestRole.MACHINE, null).ok(), "The mill could not be tagged");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theMachineRoleNeedsItsResearchAndAMachineTaggedBeforeKeepsItsTag(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Student");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        WrightsGameTestsStorage.port(helper, owner);
        var pos = helper.absolutePos(MACHINE);
        level.setBlockAndUpdate(pos, Blocks.FURNACE.defaultBlockState());
        var research = com.wrights.research.ResearchLedger.get(level.getServer());
        boolean free = com.wrights.research.Research.has(owner, StorageEdits.MACHINES);
        if (!free) {
            var refused = StorageEdits.setRole(owner, new StoragePayloads.SetRole(pos, ChestRole.MACHINE));
            helper.assertTrue(refused.outcome() == Outcome.NEEDS_MACHINES && tag(helper, MACHINE) == null, "Tagged without the research: " + refused.outcome());
            // The four chest roles need Chest Tags only.
            helper.assertTrue(StorageEdits.setRole(owner, new StoragePayloads.SetRole(pos, ChestRole.STORAGE)).ok(), "A furnace could not be a Storage chest");
            research.finish(owner.getUUID(), com.wrights.research.ResearchNode.MACHINE_FEEDING);
        }
        var done = StorageEdits.setRole(owner, new StoragePayloads.SetRole(pos, ChestRole.MACHINE));
        helper.assertTrue(done.ok() && tag(helper, MACHINE).role() == ChestRole.MACHINE, "Not tagged with the research: " + done.outcome());
        helper.assertTrue(tag(helper, MACHINE).filter().ruled() && tag(helper, MACHINE).filter().rules().isEmpty() && !tag(helper, MACHINE).feeds(),
                "A new machine is fed something: " + tag(helper, MACHINE).filter());
        helper.assertTrue(tag(helper, MACHINE).fuels().equals(List.of(COAL, CHARCOAL)), "A new machine burns " + tag(helper, MACHINE).fuels());
        // A barrel is refused with words of its own, also for a player who has the research.
        var barrel = helper.absolutePos(STORE);
        level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState());
        helper.assertTrue(StorageEdits.setRole(owner, new StoragePayloads.SetRole(barrel, ChestRole.MACHINE)).outcome() == Outcome.NOT_MACHINE, "A barrel became a machine");
        helper.succeed();
    }

    // ------------------------------------------------------------------ the fuels of a machine

    @GameTest(template = "test_empty")
    public static void fuelsAreMarkedOneByOneAndNeverABucketOrATool(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Stoker");
        WrightsGameTestsStorage.port(helper, owner);
        machine(helper, owner, Blocks.FURNACE, List.of(Rule.take(RAW_IRON)));
        var pos = at(helper, MACHINE);
        ResourceLocation planks = ResourceLocation.parse("minecraft:oak_planks");
        helper.assertTrue(StorageBoards.fuel(owner, new FuelEdit(pos, FuelEdit.ADD, Optional.of(planks))).ok() && tag(helper, MACHINE).fuels().equals(List.of(COAL, CHARCOAL, planks)),
                "Planks were not added: " + tag(helper, MACHINE).fuels());
        // What leaves something behind, what wears, what does not burn and what is not in the game is never a fuel.
        for (String name : List.of("minecraft:lava_bucket", "minecraft:wooden_pickaxe", "minecraft:bow", "minecraft:cobblestone", "minecraft:water_bucket", "wrights:no_such_item")) {
            var refused = StorageBoards.fuel(owner, new FuelEdit(pos, FuelEdit.ADD, Optional.of(ResourceLocation.parse(name))));
            helper.assertTrue(refused.outcome() == Outcome.NOT_FUEL, name + " as a fuel: " + refused.outcome());
        }
        helper.assertTrue(tag(helper, MACHINE).fuels().equals(List.of(COAL, CHARCOAL, planks)), "A refused fuel changed the list: " + tag(helper, MACHINE).fuels());
        // The same one twice, one that is not there, and nothing at all change nothing.
        for (FuelEdit ask : List.of(new FuelEdit(pos, FuelEdit.ADD, Optional.of(COAL)), new FuelEdit(pos, FuelEdit.REMOVE, Optional.of(RAW_IRON)),
                new FuelEdit(pos, FuelEdit.ADD, Optional.empty()), new FuelEdit(pos, FuelEdit.REMOVE, Optional.empty()), new FuelEdit(pos, 42, Optional.of(COAL)))) {
            helper.assertTrue(!StorageBoards.fuel(owner, ask).ok(), ask + " was done");
        }
        helper.assertTrue(StorageBoards.fuel(owner, new FuelEdit(pos, FuelEdit.REMOVE, Optional.of(COAL))).ok() && tag(helper, MACHINE).fuels().equals(List.of(CHARCOAL, planks)),
                "Coal was not removed: " + tag(helper, MACHINE).fuels());
        // The fuels are saved with the tag, stay through a change of rules, and follow the tag through a save.
        helper.assertTrue(StorageBoards.rule(owner, StoragePayloads.RuleEdit.add(pos, Rule.not(RAW_GOLD))).ok() && tag(helper, MACHINE).fuels().equals(List.of(CHARCOAL, planks)),
                "A new rule changed the fuels");
        var ledger = StorageLedger.get(level.getServer());
        var loaded = StorageLedger.load(ledger.save(new net.minecraft.nbt.CompoundTag(), level.registryAccess()), level.registryAccess()).tag(pos);
        helper.assertTrue(loaded.role() == ChestRole.MACHINE && loaded.fuels().equals(List.of(CHARCOAL, planks))
                // A list that is shown by name is kept with what is never taken first, so that it always counts.
                && loaded.filter().rules().equals(List.of(Rule.not(RAW_GOLD), Rule.take(RAW_IRON))) && loaded.feeds(), "Saved and loaded: " + loaded.fuels() + " " + loaded.filter().rules());
        // None at all is a choice, and the usual ones come back with one click.
        helper.assertTrue(StorageBoards.fuel(owner, new FuelEdit(pos, FuelEdit.REMOVE, Optional.of(CHARCOAL))).ok()
                && StorageBoards.fuel(owner, new FuelEdit(pos, FuelEdit.REMOVE, Optional.of(planks))).ok() && tag(helper, MACHINE).fuels().isEmpty(), "Not emptied");
        var empty = StorageLedger.load(ledger.save(new net.minecraft.nbt.CompoundTag(), level.registryAccess()), level.registryAccess()).tag(pos);
        helper.assertTrue(empty.fuels().isEmpty(), "An empty list came back as " + empty.fuels());
        helper.assertTrue(StorageBoards.fuel(owner, new FuelEdit(pos, FuelEdit.USUAL, Optional.empty())).ok() && tag(helper, MACHINE).fuels().equals(List.of(COAL, CHARCOAL)),
                "The usual fuels did not come back");
        helper.assertTrue(!StorageBoards.fuel(owner, new FuelEdit(pos, FuelEdit.USUAL, Optional.empty())).ok(), "The usual fuels were set twice");
        // Never more than the list holds.
        int added = 0;
        for (Item item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
            if (com.wrights.logistics.MachineFeed.burns(new ItemStack(item)) && tag(helper, MACHINE).fuels().size() < ChestTag.MAX_FUELS + 4) {
                added += StorageBoards.fuel(owner, new FuelEdit(pos, FuelEdit.ADD, Optional.of(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item)))).ok() ? 1 : 0;
            }
        }
        helper.assertTrue(tag(helper, MACHINE).fuels().size() == ChestTag.MAX_FUELS && added == ChestTag.MAX_FUELS - 2, "The list holds " + tag(helper, MACHINE).fuels().size());
        // A chest has no fuels to set, and neither has another player's machine.
        tagged(helper, owner, STORE, ChestRole.STORAGE, null);
        helper.assertTrue(StorageBoards.fuel(owner, new FuelEdit(at(helper, STORE), FuelEdit.ADD, Optional.of(planks))).outcome() == Outcome.NO_TAG, "A chest got a fuel");
        var other = WrightsGameTestsStorage.player(helper, "Neighbour");
        helper.assertTrue(!StorageBoards.fuel(other, new FuelEdit(pos, FuelEdit.USUAL, Optional.empty())).ok() && tag(helper, MACHINE).fuels().size() == ChestTag.MAX_FUELS,
                "Another player changed the fuels");
        helper.succeed();
    }

    // ------------------------------------------------------------------ the smelter

    /**
     * Raw iron and coal lie in a Storage chest, a furnace is a machine that is fed raw iron, and a Storage chest
     * keeps iron ingots. All the raw iron ends as ingots in the ingot chest, nothing in a wrong chest, and the
     * furnace never holds more than a stack of fuel though the chest has more.
     */
    @GameTest(template = "test_empty", timeoutTicks = 4800)
    public static void rawIronIsSmeltedAndEveryIngotEndsInTheIngotChest(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Smelter");
        var port = crewedPort(helper, owner, 2, 20000);
        int ore = 11;
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.take(RAW_IRON), Rule.take(COAL))),
                new ItemStack(Items.RAW_IRON, ore), new ItemStack(Items.COAL, 64), new ItemStack(Items.COAL, 36));
        var ingots = tagged(helper, owner, INGOTS, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.take(IRON_INGOT))));
        var furnace = machine(helper, owner, Blocks.FURNACE, List.of(Rule.take(RAW_IRON)));
        int[] coalLeft = {100};
        helper.onEachTick(() -> {
            var out = trips(level, port);
            int raw = store.countItem(Items.RAW_IRON) + slot(furnace, 0, Items.RAW_IRON) + carried(out, Items.RAW_IRON);
            int made = slot(furnace, 2, Items.IRON_INGOT) + ingots.countItem(Items.IRON_INGOT) + carried(out, Items.IRON_INGOT);
            helper.assertTrue(raw + made == ore, "Iron was lost or made: " + raw + " raw and " + made + " ingots of " + ore);
            helper.assertTrue(furnace.getItem(1).getCount() <= 64 && (furnace.getItem(1).isEmpty() || furnace.getItem(1).is(Items.COAL)), "The fuel slot holds " + furnace.getItem(1));
            helper.assertTrue(furnace.getItem(0).isEmpty() || furnace.getItem(0).is(Items.RAW_IRON), "The input holds " + furnace.getItem(0));
            helper.assertTrue(furnace.getItem(2).isEmpty() || furnace.getItem(2).is(Items.IRON_INGOT), "The output holds " + furnace.getItem(2));
            // Coal only ever goes one way: from the chest into the fuel slot, and from there into the fire.
            int coal = store.countItem(Items.COAL) + slot(furnace, 1, Items.COAL) + carried(out, Items.COAL);
            helper.assertTrue(coal <= coalLeft[0] && coal >= 100 - 2, "Coal went from " + coalLeft[0] + " to " + coal);
            coalLeft[0] = coal;
            helper.assertTrue(store.countItem(Items.IRON_INGOT) == 0 && ingots.countItem(Items.RAW_IRON) == 0 && ingots.countItem(Items.COAL) == 0, "Something lies in a wrong chest");
            helper.assertTrue(out.stream().map(HaulTrip::unit).distinct().count() == out.size(), "One wright flies two hauls");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(ingots.countItem(Items.IRON_INGOT) == ore && trips(level, port).isEmpty(),
                    "Not all smelted and carried yet: " + ingots.countItem(Items.IRON_INGOT) + " of " + ore + " ingots, trips " + trips(level, port).size());
            helper.assertTrue(store.countItem(Items.RAW_IRON) == 0 && furnace.getItem(0).isEmpty() && furnace.getItem(2).isEmpty(), "Iron is left behind");
            // Eleven items burn two coal, and the rest is in the chest or waits in the fuel slot.
            helper.assertTrue(store.countItem(Items.COAL) + slot(furnace, 1, Items.COAL) == 98, "Coal: " + store.countItem(Items.COAL) + " in the chest and " + furnace.getItem(1));
            helper.assertTrue(slot(furnace, 1, Items.COAL) >= 1 && slot(furnace, 1, Items.COAL) <= 64, "The fuel slot holds " + furnace.getItem(1));
        });
    }

    /** A machine with no rules is fed nothing, no fuel either, and what it has made is still carried out. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aMachineWithNoRulesIsFedNothingAndWhatItMadeIsStillCarriedOut(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Careful");
        var port = crewedPort(helper, owner, 2, 20000);
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.take(RAW_IRON), Rule.take(COAL))),
                new ItemStack(Items.RAW_IRON, 20), new ItemStack(Items.COAL, 20));
        var ingots = tagged(helper, owner, INGOTS, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.take(IRON_INGOT))));
        var furnace = machine(helper, owner, Blocks.FURNACE, List.of());
        furnace.setItem(2, new ItemStack(Items.IRON_INGOT, 13));
        helper.onEachTick(() -> {
            var out = trips(level, port);
            helper.assertTrue(furnace.getItem(0).isEmpty() && furnace.getItem(1).isEmpty(), "Something was put into a machine with no rules: " + furnace.getItem(0) + ", " + furnace.getItem(1));
            helper.assertTrue(store.countItem(Items.RAW_IRON) == 20 && store.countItem(Items.COAL) == 20, "Something was taken for a machine with no rules");
            helper.assertTrue(slot(furnace, 2, Items.IRON_INGOT) + ingots.countItem(Items.IRON_INGOT) + carried(out, Items.IRON_INGOT) == 13, "Ingots were lost or made");
        });
        long[] since = { -1L };
        helper.succeedWhen(() -> {
            boolean done = ingots.countItem(Items.IRON_INGOT) == 13 && trips(level, port).isEmpty();
            since[0] = !done ? -1L : since[0] < 0L ? level.getGameTime() : since[0];
            helper.assertTrue(done && level.getGameTime() - since[0] >= 100L, "Not carried out and settled yet: " + ingots.countItem(Items.IRON_INGOT) + " of 13");
        });
    }

    /**
     * A rule that is too wide: "everything but raw gold". A furnace is fed only what it can smelt, one kind at a
     * time, and nothing it is fed or burns is ever carried out of it again.
     */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void aFurnaceIsFedOnlyWhatItCanSmeltAndABlastFurnaceOnlyWhatItCanBlast(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Wide");
        var port = crewedPort(helper, owner, 2, 20000);
        // Cobblestone smelts in a furnace and not in a blast furnace. Dirt and sticks smelt nowhere, raw gold is ruled out.
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.not(IRON_INGOT), Rule.not(ResourceLocation.parse("minecraft:gold_ingot")))),
                new ItemStack(Items.COBBLESTONE, 9), new ItemStack(Items.DIRT, 7), new ItemStack(Items.RAW_GOLD, 5), new ItemStack(Items.RAW_IRON, 3),
                new ItemStack(Items.STICK, 6), new ItemStack(Items.CHARCOAL, 10));
        var ingots = tagged(helper, owner, INGOTS, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.take(IRON_INGOT))));
        var furnace = machine(helper, owner, Blocks.BLAST_FURNACE, List.of(Rule.not(RAW_GOLD)));
        helper.onEachTick(() -> {
            var out = trips(level, port);
            helper.assertTrue(furnace.getItem(0).isEmpty() || furnace.getItem(0).is(Items.RAW_IRON), "The blast furnace was fed " + furnace.getItem(0));
            helper.assertTrue(furnace.getItem(1).isEmpty() || furnace.getItem(1).is(Items.CHARCOAL), "The fuel slot holds " + furnace.getItem(1));
            helper.assertTrue(store.countItem(Items.COBBLESTONE) == 9 && store.countItem(Items.DIRT) == 7 && store.countItem(Items.RAW_GOLD) == 5 && store.countItem(Items.STICK) == 6,
                    "Something the blast furnace cannot work on left its chest");
            int iron = store.countItem(Items.RAW_IRON) + slot(furnace, 0, Items.RAW_IRON) + carried(out, Items.RAW_IRON) + slot(furnace, 2, Items.IRON_INGOT)
                    + ingots.countItem(Items.IRON_INGOT) + carried(out, Items.IRON_INGOT);
            helper.assertTrue(iron == 3, "Iron was lost or made: " + iron);
            helper.assertTrue(store.countItem(Items.CHARCOAL) + slot(furnace, 1, Items.CHARCOAL) + carried(out, Items.CHARCOAL) >= 9, "More than one charcoal burned for three items");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(ingots.countItem(Items.IRON_INGOT) == 3 && trips(level, port).isEmpty(), "Not blasted and carried yet: " + ingots.countItem(Items.IRON_INGOT)
                    + " of 3; the furnace holds " + furnace.getItem(0) + ", " + furnace.getItem(1) + ", " + furnace.getItem(2) + "; trips " + trips(level, port).size());
            helper.assertTrue(store.countItem(Items.CHARCOAL) + slot(furnace, 1, Items.CHARCOAL) == 9, "Charcoal: " + store.countItem(Items.CHARCOAL) + " and " + furnace.getItem(1));
        });
    }

    // ------------------------------------------------------------------ nothing is lost

    /** The furnace is broken while raw iron waits in it, ingots lie in it and a wright is on its way: every item is in a chest or on the ground. */
    @GameTest(template = "test_empty", timeoutTicks = 6000)
    public static void aFurnaceBrokenInTheMiddleLosesNothing(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Breaker");
        var port = crewedPort(helper, owner, 2, 20000);
        int ore = 21;
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.take(RAW_IRON), Rule.take(COAL))),
                new ItemStack(Items.RAW_IRON, ore), new ItemStack(Items.COAL, 9));
        var ingots = tagged(helper, owner, INGOTS, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.take(IRON_INGOT))));
        var furnace = machine(helper, owner, Blocks.FURNACE, List.of(Rule.take(RAW_IRON)));
        var pos = helper.absolutePos(MACHINE);
        long[] broken = { -1L };
        int[] burned = new int[1];
        long began = level.getGameTime();
        long[] untagged = { -1L };
        helper.onEachTick(() -> {
            var out = trips(level, port);
            boolean stands = broken[0] < 0L;
            if (!stands && untagged[0] < 0L && tag(helper, MACHINE) == null) {
                untagged[0] = level.getGameTime();
            }
            int raw = store.countItem(Items.RAW_IRON) + carried(out, Items.RAW_IRON) + dropped(helper, Items.RAW_IRON) + (stands ? slot(furnace, 0, Items.RAW_IRON) : 0);
            int made = ingots.countItem(Items.IRON_INGOT) + carried(out, Items.IRON_INGOT) + dropped(helper, Items.IRON_INGOT) + (stands ? slot(furnace, 2, Items.IRON_INGOT) : 0);
            helper.assertTrue(raw + made == ore, "Iron was lost or made: " + raw + " raw and " + made + " ingots of " + ore + (stands ? "" : ", the furnace is broken"));
            // Broken when it has made an ingot, still holds raw iron, and a wright flies with a load.
            if (stands && slot(furnace, 2, Items.IRON_INGOT) + ingots.countItem(Items.IRON_INGOT) + carried(out, Items.IRON_INGOT) >= 2
                    && slot(furnace, 0, Items.RAW_IRON) > 0 && out.stream().anyMatch(trip -> trip.carried() > 0)) {
                burned[0] = 9 - store.countItem(Items.COAL) - slot(furnace, 1, Items.COAL) - carried(out, Items.COAL);
                level.destroyBlock(pos, true);
                broken[0] = level.getGameTime();
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(broken[0] >= 0L && level.getGameTime() >= broken[0] + 200L && trips(level, port).isEmpty(), "Not broken and settled for ten seconds yet");
            helper.assertTrue(tag(helper, MACHINE) == null, "The tag of the broken furnace is still there");
            int raw = store.countItem(Items.RAW_IRON) + dropped(helper, Items.RAW_IRON);
            int made = ingots.countItem(Items.IRON_INGOT) + dropped(helper, Items.IRON_INGOT);
            helper.assertTrue(raw + made == ore, "After the break: " + raw + " raw and " + made + " ingots of " + ore);
            helper.assertTrue(store.countItem(Items.COAL) + dropped(helper, Items.COAL) == 9 - burned[0], "Coal: " + store.countItem(Items.COAL) + " in the chest, "
                    + dropped(helper, Items.COAL) + " on the ground, " + burned[0] + " burned");
            helper.assertTrue(store.countItem(Items.IRON_INGOT) == 0 && ingots.countItem(Items.RAW_IRON) == 0, "Something lies in a wrong chest");
            WrightsMod.LOGGER.info("Broken furnace: broken after {} ticks, its tag was gone {} ticks later, all settled after {} ticks", broken[0] - began,
                    untagged[0] - broken[0], level.getGameTime() - began);
        });
    }

    /** A build takes a wright that carries raw iron for the furnace: its load is put away at once, into the furnace or back into its chest. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aJobThatTakesAWrightWithCargoForAMachineLosesNothing(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Foreman");
        var port = crewedPort(helper, owner, 1, 20000);
        int carry = WrightsConfig.haulCarry(WrightTier.SCOUT);
        int ore = carry * 2 + 3;
        // No fuel in the net: the raw iron stays raw, so it can be counted to the last one.
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.take(RAW_IRON))), new ItemStack(Items.RAW_IRON, ore));
        var furnace = machine(helper, owner, Blocks.FURNACE, List.of(Rule.take(RAW_IRON)));
        var library = SchematicLibrary.get(level.getServer());
        var site = helper.absolutePos(new BlockPos(1, 1, 1));
        var job = BuildJob.shape(owner.getUUID(), UUID.randomUUID(), level.dimension(), site, site);
        long[] claimed = { -1L };
        helper.onEachTick(() -> {
            var out = trips(level, port);
            helper.assertTrue(store.countItem(Items.RAW_IRON) + slot(furnace, 0, Items.RAW_IRON) + carried(out, Items.RAW_IRON) + dropped(helper, Items.RAW_IRON) == ore,
                    "Raw iron was lost or made");
            // The wright must have its load on board. One that has just delivered may wait a tick or two over the
            // furnace with nothing, still on its way "to the target", until its next load is planned: many hauls
            // are planned in turn, one a tick. Taken then, the second load would never leave the chest.
            if (claimed[0] < 0L && slot(furnace, 0, Items.RAW_IRON) == carry && !out.isEmpty() && out.getFirst().phase() == HaulTrip.Phase.TO_TARGET
                    && out.getFirst().carried() > 0) {
                job.setCrewUnits(List.of(out.getFirst().unit()));
                library.addJob(job);
                claimed[0] = level.getGameTime();
            } else if (claimed[0] >= 0L && level.getGameTime() > claimed[0] + 1L) {
                helper.assertTrue(out.isEmpty(), "A haul goes on with a wright that a job has taken");
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(claimed[0] >= 0L && level.getGameTime() >= claimed[0] + 60L, "The job has not had the wright for three seconds");
            helper.assertTrue(dropped(helper, Items.RAW_IRON) == 0 && owner.getInventory().countItem(Items.RAW_IRON) == 0, "The load was dropped or handed to the player");
            helper.assertTrue(slot(furnace, 0, Items.RAW_IRON) == carry * 2 && store.countItem(Items.RAW_IRON) == 3,
                    "The furnace holds " + furnace.getItem(0) + ", the chest " + store.countItem(Items.RAW_IRON));
            helper.assertTrue(furnace.getItem(1).isEmpty() && furnace.getItem(2).isEmpty(), "Something lies where it should not: " + furnace.getItem(1) + ", " + furnace.getItem(2));
            library.removeJob(job);
        });
    }

    /** A port that cannot pay takes nothing out of a machine: what a machine has made cannot be put back, so it is never picked up unpaid. */
    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void aPortThatCannotPayTakesNothingOutOfAMachine(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Broke");
        var port = crewedPort(helper, owner, 1, WrightsConfig.haulEnergy(1) - 1);
        var ingots = tagged(helper, owner, INGOTS, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.take(IRON_INGOT))));
        var furnace = machine(helper, owner, Blocks.FURNACE, List.of(Rule.take(RAW_IRON)));
        furnace.setItem(2, new ItemStack(Items.IRON_INGOT, 5));
        int energy = port.energyStored();
        helper.onEachTick(() -> helper.assertTrue(slot(furnace, 2, Items.IRON_INGOT) == 5 && ingots.isEmpty() && carried(trips(level, port), Items.IRON_INGOT) == 0
                && port.energyStored() == energy, "Something was taken that the port could not pay for"));
        helper.runAfterDelay(200, helper::succeed);
    }

    // ------------------------------------------------------------------ another mod's machine

    /**
     * A machine of another mod with two input slots of five that takes sand only: it gets ten and no more, what it
     * refuses never leaves its chest, and what it has made is carried to the chest that keeps it.
     */
    @GameTest(template = "test_empty", timeoutTicks = 1800)
    public static void anotherModsMachineGetsOnlyWhatItsSlotsTakeAndIsEmptiedFromBelow(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Miller");
        var port = crewedPort(helper, owner, 2, 20000);
        ResourceLocation sand = ResourceLocation.parse("minecraft:sand");
        ResourceLocation gravel = ResourceLocation.parse("minecraft:gravel");
        ResourceLocation glass = ResourceLocation.parse("minecraft:glass");
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.take(sand), Rule.take(gravel), Rule.take(COAL))),
                new ItemStack(Items.SAND, 33), new ItemStack(Items.GRAVEL, 12), new ItemStack(Items.COAL, 17));
        var kept = tagged(helper, owner, INGOTS, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.take(glass))));
        var pos = helper.absolutePos(MACHINE);
        var mill = WrightsGameTestsMill.place(level, pos, 2, 5, stack -> stack.is(Items.SAND));
        mill.out.setStackInSlot(0, new ItemStack(Items.GLASS, 7));
        // Sand that already lies in the output is the machine's own business: it is fed sand, so sand is never carried out.
        mill.out.setStackInSlot(1, new ItemStack(Items.SAND, 4));
        helper.assertTrue(StorageNets.tag(owner, level, pos, ChestRole.MACHINE, ChestFilter.rules(List.of(Rule.take(sand), Rule.take(gravel)))).ok(), "The mill could not be tagged");
        helper.onEachTick(() -> {
            var out = trips(level, port);
            helper.assertTrue(store.countItem(Items.SAND) + mill.in(Items.SAND) + carried(out, Items.SAND) == 33, "Sand was lost or made");
            helper.assertTrue(mill.in(Items.SAND) <= 10 && mill.out(Items.SAND) == 4, "The mill holds " + mill.in(Items.SAND) + " sand to work on and " + mill.out(Items.SAND) + " below");
            helper.assertTrue(store.countItem(Items.GRAVEL) == 12 && store.countItem(Items.COAL) == 17, "Gravel or coal left its chest for a machine that takes neither");
            helper.assertTrue(mill.out(Items.GLASS) + kept.countItem(Items.GLASS) + carried(out, Items.GLASS) == 7, "Glass was lost or made");
        });
        long[] since = { -1L };
        helper.succeedWhen(() -> {
            boolean done = mill.in(Items.SAND) == 10 && kept.countItem(Items.GLASS) == 7 && trips(level, port).isEmpty();
            since[0] = !done ? -1L : since[0] < 0L ? level.getGameTime() : since[0];
            helper.assertTrue(done && level.getGameTime() - since[0] >= 100L, "Not fed, emptied and settled yet: " + mill.in(Items.SAND) + " sand, " + kept.countItem(Items.GLASS) + " glass");
            helper.assertTrue(store.countItem(Items.SAND) == 23 && mill.in.getStackInSlot(0).getCount() == 5 && mill.in.getStackInSlot(1).getCount() == 5, "The sand is not five and five");
        });
    }

    /**
     * A block that says it took what it was given and keeps none of it costs one item and no more: the first item
     * of a load is put in alone and counted, and when it is not there the machine is never fed again.
     */
    @GameTest(template = "test_empty", timeoutTicks = 1800)
    public static void aMachineThatDestroysWhatItIsGivenCostsOneItemAndIsThenLeftAlone(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Voided");
        var port = crewedPort(helper, owner, 2, 20000);
        ResourceLocation sand = ResourceLocation.parse("minecraft:sand");
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.take(sand))), new ItemStack(Items.SAND, 40));
        var pos = helper.absolutePos(MACHINE);
        var mill = WrightsGameTestsMill.place(level, pos, 2, 64, stack -> stack.is(Items.SAND));
        mill.voids = true;
        helper.assertTrue(StorageNets.tag(owner, level, pos, ChestRole.MACHINE, ChestFilter.rules(List.of(Rule.take(sand)))).ok(), "The mill could not be tagged");
        helper.onEachTick(() -> {
            int there = store.countItem(Items.SAND) + carried(trips(level, port), Items.SAND);
            helper.assertTrue(there >= 39, (40 - there) + " sand is gone into a block that keeps nothing");
        });
        long[] since = { -1L };
        helper.succeedWhen(() -> {
            boolean done = store.countItem(Items.SAND) == 39 && trips(level, port).isEmpty();
            since[0] = !done ? -1L : since[0] < 0L ? level.getGameTime() : since[0];
            helper.assertTrue(done && level.getGameTime() - since[0] >= 700L, "Not stopped and settled yet: " + store.countItem(Items.SAND) + " sand in the chest");
        });
    }

    /**
     * What a machine is fed bit by bit is not "no room": raw iron in a Dump chest that the furnace takes is waiting
     * its turn. What nothing takes is still told of, and so is the raw iron once the furnace is no longer fed.
     */
    @GameTest(template = "test_empty")
    public static void whatAMachineTakesBitByBitIsNotToldOfAsNoRoom(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Patient");
        var port = crewedPort(helper, owner, 0, 20000);
        tagged(helper, owner, STORE, ChestRole.DUMP, null, new ItemStack(Items.RAW_IRON, 40), new ItemStack(Items.COBBLESTONE, 7), new ItemStack(Items.COAL, 9));
        machine(helper, owner, Blocks.FURNACE, List.of(Rule.take(RAW_IRON)));
        var home = net.minecraft.core.GlobalPos.of(level.dimension(), port.getBlockPos());
        helper.runAfterDelay(5, () -> {
            var view = com.wrights.logistics.StorageBoards.view(owner, java.util.Optional.of(home), false, 0);
            var names = view.noRoom().stream().map(stuck -> stuck.item().getPath() + " " + stuck.count()).toList();
            // Coal is the furnace's fuel, so it waits its turn too. Cobblestone has nowhere to go.
            helper.assertTrue(names.equals(List.of("cobblestone 7")), "No room is told of for " + names);
            com.wrights.logistics.StorageLedger.get(level.getServer()).stop(net.minecraft.core.GlobalPos.of(level.dimension(), helper.absolutePos(MACHINE)));
            var after = com.wrights.logistics.StorageBoards.view(owner, java.util.Optional.of(home), false, 0).noRoom().stream().map(stuck -> stuck.item().getPath()).toList();
            helper.assertTrue(after.contains("raw_iron") && after.contains("cobblestone"), "With the furnace no longer fed, no room is told of for " + after);
            helper.succeed();
        });
    }

    /** A bucket or a bottle with something in it is never put into a machine, whatever its rules say: the machine could empty it. */
    @GameTest(template = "test_empty", timeoutTicks = 1800)
    public static void bucketsAndFilledBottlesAreNeverFedToAMachine(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Buckets");
        var port = crewedPort(helper, owner, 2, 20000);
        ItemStack bottle = net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION, net.minecraft.world.item.alchemy.Potions.WATER);
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.any(), new ItemStack(Items.LAVA_BUCKET), new ItemStack(Items.LAVA_BUCKET),
                new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.MILK_BUCKET), bottle.copy(), bottle.copy(), new ItemStack(Items.HONEY_BOTTLE, 3), new ItemStack(Items.SAND, 10));
        var pos = helper.absolutePos(MACHINE);
        var mill = WrightsGameTestsMill.place(level, pos, 4, 64, stack -> true);
        List<Rule> rules = new java.util.ArrayList<>();
        for (String id : List.of("sand", "lava_bucket", "water_bucket", "milk_bucket", "potion", "honey_bottle")) {
            rules.add(Rule.take(ResourceLocation.parse("minecraft:" + id)));
        }
        helper.assertTrue(StorageNets.tag(owner, level, pos, ChestRole.MACHINE, ChestFilter.rules(rules)).ok(), "The mill could not be tagged");
        helper.onEachTick(() -> {
            for (Item item : List.of(Items.LAVA_BUCKET, Items.WATER_BUCKET, Items.MILK_BUCKET, Items.POTION, Items.HONEY_BOTTLE)) {
                helper.assertTrue(mill.in(item) == 0 && carried(trips(level, port), item) == 0, item + " left its chest for a machine");
            }
        });
        long[] since = { -1L };
        helper.succeedWhen(() -> {
            boolean done = mill.in(Items.SAND) == 10 && trips(level, port).isEmpty();
            since[0] = !done ? -1L : since[0] < 0L ? level.getGameTime() : since[0];
            helper.assertTrue(done && level.getGameTime() - since[0] >= 200L, "The sand is not in the mill yet: " + mill.in(Items.SAND));
            helper.assertTrue(store.countItem(Items.LAVA_BUCKET) == 2 && store.countItem(Items.WATER_BUCKET) == 1 && store.countItem(Items.MILK_BUCKET) == 1
                    && store.countItem(Items.POTION) == 2 && store.countItem(Items.HONEY_BOTTLE) == 3, "A bucket or bottle is gone from the chest");
        });
    }

    /** The machine closes while a wright is on its way with a load: the whole load goes back into the chest it came from, and no wright tries again at once. */
    @GameTest(template = "test_empty", timeoutTicks = 1800)
    public static void aMachineThatRefusesALoadSendsItBackWhereItCameFrom(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Refused");
        var port = crewedPort(helper, owner, 1, 20000);
        ResourceLocation sand = ResourceLocation.parse("minecraft:sand");
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.take(sand))), new ItemStack(Items.SAND, 40));
        var pos = helper.absolutePos(MACHINE);
        // Three of the load fit, the rest does not: the slot holds three.
        var mill = WrightsGameTestsMill.place(level, pos, 1, 64, stack -> stack.is(Items.SAND));
        helper.assertTrue(StorageNets.tag(owner, level, pos, ChestRole.MACHINE, ChestFilter.rules(List.of(Rule.take(sand)))).ok(), "The mill could not be tagged");
        int[] loads = new int[1];
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        helper.onEachTick(() -> {
            var out = trips(level, port);
            out.forEach(trip -> loads[0] += seen.add(trip.id()) ? 1 : 0);
            helper.assertTrue(store.countItem(Items.SAND) + mill.in(Items.SAND) + carried(out, Items.SAND) + dropped(helper, Items.SAND) == 40, "Sand was lost or made");
            if (!mill.closed && out.stream().anyMatch(trip -> trip.carried() > 0)) {
                mill.closed = true;
            }
        });
        long[] since = { -1L };
        helper.succeedWhen(() -> {
            boolean done = mill.closed && trips(level, port).isEmpty();
            since[0] = !done ? -1L : since[0] < 0L ? level.getGameTime() : since[0];
            helper.assertTrue(done && level.getGameTime() - since[0] >= 200L, "Not refused and settled for ten seconds yet");
            helper.assertTrue(store.countItem(Items.SAND) == 40 && mill.in(Items.SAND) == 0 && dropped(helper, Items.SAND) == 0,
                    "The chest holds " + store.countItem(Items.SAND) + " sand, the mill " + mill.in(Items.SAND));
            helper.assertTrue(loads[0] == 1, loads[0] + " loads were flown to a machine that takes nothing");
        });
    }

    /**
     * A brewing stand has sides, and still it is not offered as a Machine. Shown here why: its top takes the
     * ingredient and no bottle, and its bottom gives a water bottle that was only just put in. With the role
     * refused, wrights neither feed it nor take anything out of it.
     */
    @GameTest(template = "test_empty", timeoutTicks = 700)
    public static void aBrewingStandIsNotOfferedAsAMachineAndIsLeftAlone(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Brewer");
        var port = crewedPort(helper, owner, 2, 20000);
        var pos = helper.absolutePos(MACHINE);
        level.setBlockAndUpdate(pos, Blocks.BREWING_STAND.defaultBlockState());
        var stand = (net.minecraft.world.level.block.entity.BrewingStandBlockEntity) level.getBlockEntity(pos);
        ItemStack water = net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION, net.minecraft.world.item.alchemy.Potions.WATER);
        // Why: asked of the stand itself, by its own rules for each side. Nothing is put in to find out.
        helper.assertTrue(stand.canPlaceItemThroughFace(3, new ItemStack(Items.NETHER_WART), net.minecraft.core.Direction.UP)
                && !java.util.stream.IntStream.of(stand.getSlotsForFace(net.minecraft.core.Direction.UP)).anyMatch(slot -> slot < 3),
                "The top of a brewing stand takes bottles now: it could be fed, look at this again");
        stand.setItem(0, water.copy());
        helper.assertTrue(stand.canTakeItemThroughFace(0, stand.getItem(0), net.minecraft.core.Direction.DOWN),
                "The bottom of a brewing stand no longer gives an unbrewed bottle: look at this again");
        helper.assertTrue(MachineAccess.brews(level, pos) && !MachineAccess.is(level, pos), "A brewing stand is taken for a machine");
        var outcome = StorageNets.tag(owner, level, pos, ChestRole.MACHINE, null).outcome();
        helper.assertTrue(outcome == Outcome.NOT_MACHINE, "A brewing stand as a machine: " + outcome);
        var click = StorageEdits.setRole(owner, new StoragePayloads.SetRole(pos, ChestRole.MACHINE));
        helper.assertTrue(!click.ok(), "A click made a brewing stand a machine: " + click.outcome());
        helper.assertTrue(tag(helper, MACHINE) == null, "The brewing stand got a tag");
        // With nether wart and bottles to be had and a chest for potions, wrights still leave it alone.
        stand.setItem(1, water.copy());
        stand.setItem(4, new ItemStack(Items.BLAZE_POWDER, 3));
        var dump = tagged(helper, owner, STORE, ChestRole.DUMP, null, new ItemStack(Items.NETHER_WART, 8), new ItemStack(Items.BLAZE_POWDER, 8));
        var store = tagged(helper, owner, INGOTS, ChestRole.STORAGE, ChestFilter.any());
        int energy = port.energyStored();
        helper.runAfterDelay(500, () -> {
            helper.assertTrue(stand.getItem(0).is(Items.POTION) && stand.getItem(1).is(Items.POTION) && stand.getItem(3).isEmpty(),
                    "The brewing stand was touched: " + stand.getItem(0) + " " + stand.getItem(1) + " " + stand.getItem(3));
            helper.assertTrue(store.countItem(Items.POTION) == 0 && dump.countItem(Items.POTION) == 0, "A bottle was carried off");
            // The wart and the powder go where a Dump chest's things go, to the Storage chest, and not into the stand.
            helper.assertTrue(dump.countItem(Items.NETHER_WART) + store.countItem(Items.NETHER_WART) + carried(trips(level, port), Items.NETHER_WART) == 8,
                    "Nether wart is missing");
            WrightsMod.LOGGER.info("Brewing stand: refused as a machine, untouched after 500 ticks, {} FE paid for the Dump chest's own hauls", energy - port.energyStored());
            helper.succeed();
        });
    }

    /**
     * A full stop and start of the server, as far as the storage net goes: the ledger is written as it goes into
     * the world's save and read again, the port and the blocks given are read again from what their chunks hold,
     * the flying wrights are gone, since one that carries is not saved, and everything kept in memory is forgotten.
     */
    static WrightportBlockEntity restart(GameTestHelper helper, WrightportBlockEntity port, BlockPos... blocks) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        var registries = level.registryAccess();
        StorageLedger read = StorageLedger.load(StorageLedger.get(server).save(new net.minecraft.nbt.CompoundTag(), registries), registries);
        server.overworld().getDataStorage().set(StorageLedger.DATA_ID, read);
        BlockPos home = port.getBlockPos();
        for (var flyer : level.getEntitiesOfClass(com.wrights.entity.DroneEntity.class, new AABB(home).inflate(24.0D))) {
            flyer.discard();
        }
        WrightsGameTestsBigChestNetworks.reload(level, home, new net.minecraft.nbt.CompoundTag());
        for (BlockPos relative : blocks) {
            WrightsGameTestsBigChestNetworks.reload(level, helper.absolutePos(relative), new net.minecraft.nbt.CompoundTag());
        }
        com.wrights.logistics.StorageIndex.reset();
        com.wrights.logistics.HaulPlanner.reset();
        com.wrights.logistics.StorageSync.reset();
        com.wrights.logistics.StorageBoards.reset();
        com.wrights.logistics.ChestSorter.reset();
        helper.assertTrue(StorageLedger.get(server) == read, "The ledger that was read is not the one in use");
        return (WrightportBlockEntity) level.getBlockEntity(home);
    }

    /** The server stops while a wright is in the air with a load from a Dump chest: after the start every item arrives. */
    @GameTest(batch = "stop_and_start_3", template = "test_empty", timeoutTicks = 2400)
    public static void aServerStoppedInTheMiddleOfAHaulLosesNothing(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Stopper");
        WrightportBlockEntity[] port = {crewedPort(helper, owner, 2, 20000)};
        int stone = 37;
        tagged(helper, owner, STORE, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, stone));
        tagged(helper, owner, INGOTS, ChestRole.STORAGE, ChestFilter.any());
        int[] stops = {0, 0};
        helper.onEachTick(() -> {
            Container dump = (Container) level.getBlockEntity(helper.absolutePos(STORE));
            Container store = (Container) level.getBlockEntity(helper.absolutePos(INGOTS));
            var out = trips(level, port[0]);
            int all = dump.countItem(Items.COBBLESTONE) + store.countItem(Items.COBBLESTONE) + carried(out, Items.COBBLESTONE);
            helper.assertTrue(all == stone, "There are " + all + " cobblestone of " + stone + " after " + stops[0] + " stops");
            // Twice: once with the first load in the air, and once more a little later, wherever the wrights are then.
            if (stops[0] == 0 && carried(out, Items.COBBLESTONE) > 0 || stops[0] == 1 && helper.getTick() == stops[1] + 45) {
                port[0] = restart(helper, port[0], STORE, INGOTS);
                stops[0]++;
                stops[1] = (int) helper.getTick();
            }
        });
        helper.succeedWhen(() -> {
            Container store = (Container) level.getBlockEntity(helper.absolutePos(INGOTS));
            helper.assertTrue(stops[0] == 2 && store.countItem(Items.COBBLESTONE) == stone && trips(level, port[0]).isEmpty(),
                    "Not all there yet: " + store.countItem(Items.COBBLESTONE) + " of " + stone + " after " + stops[0] + " stops");
            helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(port[0].getBlockPos()).inflate(12.0D), WrightsGameTestsMachines::own).isEmpty(), "Something lies on the ground");
            WrightsMod.LOGGER.info("Stop and start in a haul: {} of {} cobblestone arrived after two stops, {} FE paid", store.countItem(Items.COBBLESTONE), stone,
                    20000 - port[0].energyStored());
        });
    }

    /** The server stops while a furnace is being fed and has made its first ingots: after the start every ingot ends in its chest. */
    @GameTest(batch = "stop_and_start_4", template = "test_empty", timeoutTicks = 4000)
    public static void aServerStoppedInTheMiddleOfFeedingAFurnaceLosesNothing(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Stoker");
        WrightportBlockEntity[] port = {crewedPort(helper, owner, 2, 20000)};
        int ore = 13;
        tagged(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.take(RAW_IRON), Rule.take(COAL))), new ItemStack(Items.RAW_IRON, ore), new ItemStack(Items.COAL, 16));
        tagged(helper, owner, INGOTS, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.take(IRON_INGOT))));
        machine(helper, owner, Blocks.FURNACE, List.of(Rule.take(RAW_IRON)));
        int[] stops = {0};
        helper.onEachTick(() -> {
            Container store = (Container) level.getBlockEntity(helper.absolutePos(STORE));
            Container ingots = (Container) level.getBlockEntity(helper.absolutePos(INGOTS));
            Container furnace = (Container) level.getBlockEntity(helper.absolutePos(MACHINE));
            var out = trips(level, port[0]);
            int raw = store.countItem(Items.RAW_IRON) + slot(furnace, 0, Items.RAW_IRON) + carried(out, Items.RAW_IRON);
            int made = slot(furnace, 2, Items.IRON_INGOT) + ingots.countItem(Items.IRON_INGOT) + carried(out, Items.IRON_INGOT);
            helper.assertTrue(raw + made == ore, "Iron after " + stops[0] + " stops: " + raw + " raw and " + made + " ingots of " + ore);
            // Once with a load for the furnace in the air, once with ingots lying in it and more to smelt, once with ingots in the air.
            boolean now = stops[0] == 0 && carried(out, Items.RAW_IRON) + carried(out, Items.COAL) > 0
                    || stops[0] == 1 && slot(furnace, 2, Items.IRON_INGOT) >= 1 && slot(furnace, 0, Items.RAW_IRON) > 0
                    || stops[0] == 2 && carried(out, Items.IRON_INGOT) > 0;
            if (now) {
                port[0] = restart(helper, port[0], STORE, INGOTS, MACHINE);
                stops[0]++;
                helper.assertTrue(tag(helper, MACHINE) != null && tag(helper, MACHINE).role() == ChestRole.MACHINE && tag(helper, MACHINE).filter().rules().equals(List.of(Rule.take(RAW_IRON))),
                        "The furnace is no machine with its rule after the start: " + tag(helper, MACHINE));
            }
        });
        helper.succeedWhen(() -> {
            Container ingots = (Container) level.getBlockEntity(helper.absolutePos(INGOTS));
            helper.assertTrue(stops[0] == 3 && ingots.countItem(Items.IRON_INGOT) == ore && trips(level, port[0]).isEmpty(),
                    "Not all smelted and carried yet: " + ingots.countItem(Items.IRON_INGOT) + " of " + ore + " ingots after " + stops[0] + " stops");
            helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(port[0].getBlockPos()).inflate(12.0D), WrightsGameTestsMachines::own).isEmpty(), "Something lies on the ground");
            WrightsMod.LOGGER.info("Stop and start in feeding: {} of {} ingots in their chest after three stops", ingots.countItem(Items.IRON_INGOT), ore);
        });
    }
}
