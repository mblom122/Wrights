package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.ShapeSupply;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.Swarm;
import com.wrights.item.PortUpgradeItem;
import com.wrights.item.PortUpgrades;
import com.wrights.item.WrightItem;
import com.wrights.recipe.WrightAssemblyRecipe;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;

/** Uses live Minecraft registries. Run with the isolated runGameTestServer task. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTests {
    @GameTest(template = "test_empty", timeoutTicks = 160)
    public static void storageLinksStayInTheirDimension(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.getMinecraft(level);
        var ae = helper.absolutePos(new BlockPos(0, 1, 0));
        var rs = helper.absolutePos(new BlockPos(2, 1, 0));
        var missing = ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "missing_dimension"));
        helper.assertTrue(DigitalNetworks.levelOf(player, GlobalPos.of(missing, rs)) == null,
                "A missing dimension resolved to the player's level");
        helper.assertTrue(DigitalNetworks.ae2Loaded() == (DigitalNetworks.access(DigitalLink.Kind.AE2) != null),
                "AE2 adapter availability does not match the loaded mods");
        helper.assertTrue(DigitalNetworks.rsLoaded() == (DigitalNetworks.access(DigitalLink.Kind.RS) != null),
                "Refined Storage adapter availability does not match the loaded mods");
        if (DigitalNetworks.ae2Loaded()) {
            placeStorageBlock(helper, ae, "ae2:controller");
            placeStorageBlock(helper, ae.above(), "ae2:creative_energy_cell");
            // The drive faces north by default. Its front panel cannot join an AE2 grid.
            placeStorageBlock(helper, ae.east(), "ae2:drive");
            var drive = level.getCapability(Capabilities.ItemHandler.BLOCK, ae.east(), Direction.UP);
            var cell = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2:item_storage_cell_1k")));
            helper.assertTrue(drive != null && !cell.isEmpty() && drive.insertItem(0, cell, false).isEmpty(),
                    "Could not install an AE2 storage cell");
        }
        if (DigitalNetworks.rsLoaded()) {
            placeStorageBlock(helper, rs, "refinedstorage:creative_controller");
            placeStorageBlock(helper, rs.south(), "refinedstorage:1k_storage_block");
        }

        helper.runAfterDelay(60, () -> {
            var links = new ArrayList<DigitalLink>();
            if (DigitalNetworks.ae2Loaded()) {
                links.add(assertController(helper, ae, DigitalLink.Kind.AE2, GlobalPos.of(missing, ae)));
            }
            if (DigitalNetworks.rsLoaded()) {
                links.add(assertController(helper, rs, DigitalLink.Kind.RS, GlobalPos.of(missing, rs)));
            }
            for (var link : links) {
                depositItems(helper, player, link);
            }
            // Allow the networks to refresh their inventory caches before querying variants.
            helper.runAfterDelay(10, () -> {
                for (var link : links) {
                    checkWithdrawal(helper, player, link);
                }
                helper.succeed();
            });
        });
    }

    private static void placeStorageBlock(GameTestHelper helper, BlockPos pos, String id) {
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
        helper.assertTrue(block != Blocks.AIR, "Missing block " + id);
        helper.getLevel().setBlockAndUpdate(pos, block.defaultBlockState());
    }

    private static void depositItems(GameTestHelper helper, ServerPlayer player, DigitalLink link) {
        var level = helper.getLevel();
        var kind = link.kind();
        var named = new ItemStack(Items.GLASS, 3);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Marker"));
        helper.assertTrue(DigitalNetworks.insert(player, level, link, new ItemStack(Items.STONE, 7)) == 7,
                kind + " rejected the deposit");
        helper.assertTrue(DigitalNetworks.extract(player, level, link, Items.STONE, 2) == 2, kind + " withdrawal failed");
        helper.assertTrue(DigitalNetworks.insert(player, level, link, named) == 3, kind + " rejected named items");
    }

    private static void checkWithdrawal(GameTestHelper helper, ServerPlayer player, DigitalLink link) {
        var level = helper.getLevel();
        helper.assertTrue(DigitalNetworks.count(level, link, Items.STONE) == 5,
                link.kind() + " balance should be five after withdrawing two of seven");
        var stacks = DigitalNetworks.extractStacks(player, level, link, Items.GLASS, 4);
        helper.assertTrue(stacks.size() == 3 && stacks.stream().allMatch(stack -> stack.getCount() == 1
                && "Marker".equals(stack.getHoverName().getString())), link.kind() + " lost named items");
    }

    private static DigitalLink assertController(GameTestHelper helper, BlockPos pos, DigitalLink.Kind kind, GlobalPos missing) {
        var level = helper.getLevel();
        var link = new DigitalLink(kind, GlobalPos.of(level.dimension(), pos));
        helper.assertTrue(DigitalNetworks.bindKindAt(level, pos) == kind, "Could not bind " + kind);
        helper.assertTrue(DigitalNetworks.online(level, link), "Local controller is offline for " + kind);
        helper.assertTrue(!DigitalNetworks.online(level, new DigitalLink(kind, missing)),
                "Storage in the wrong dimension was accessible through " + kind);
        return link;
    }

    @GameTest(template = "test_empty")
    public static void returnsOnlyTheRemainderWhenPartOfTheStackFits(GameTestHelper helper) {
        var chest = new SimpleContainer(new ItemStack(Items.STONE, 62));
        var leftover = JobSupply.insert(chest, new ItemStack(Items.STONE, 7));
        helper.assertTrue(chest.getItem(0).getCount() == 64, "Two blocks should fill the existing stack to 64");
        helper.assertTrue(leftover.getCount() == 5, "The five blocks that did not fit must be returned");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void preservesComponentsAndDoesNotMergeDifferentNames(GameTestHelper helper) {
        var chest = new SimpleContainer(new ItemStack(Items.STONE, 1), ItemStack.EMPTY);
        var named = new ItemStack(Items.STONE, 3);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Marker"));
        helper.assertTrue(JobSupply.insert(chest, named).isEmpty(), "Did not insert named stack");
        helper.assertTrue(chest.getItem(0).getCount() == 1, "Named items merged with the plain stack");
        helper.assertTrue(chest.getItem(1).getCount() == 3, "All three named items should occupy the second slot");
        helper.assertTrue("Marker".equals(chest.getItem(1).getHoverName().getString()), "Name was lost");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void rejectedSlotsNeitherGrowNorConsumeReturns(GameTestHelper helper) {
        var chest = new SimpleContainer(2) {
            @Override
            public boolean canPlaceItem(int slot, ItemStack stack) {
                return false;
            }
        };
        chest.setItem(0, new ItemStack(Items.STONE, 3));
        helper.assertTrue(JobSupply.insert(chest, new ItemStack(Items.STONE, 4)).getCount() == 4, "Lost rejected items");
        helper.assertTrue(chest.getItem(0).getCount() == 3, "A locked slot accepted extra items");
        helper.assertTrue(chest.getItem(1).isEmpty(), "Rejected slot accepted an item");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void visitChecksHeadroomAndPartialBlocks(GameTestHelper helper) {
        var level = helper.getLevel();
        var feet = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(feet, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(feet.above(), Blocks.AIR.defaultBlockState());
        helper.assertTrue(JobManager.openStand(level, feet), "Open destination rejected");
        level.setBlockAndUpdate(feet.above(), Blocks.STONE_SLAB.defaultBlockState());
        helper.assertTrue(!JobManager.openStand(level, feet), "Destination inside a slab accepted");
        level.setBlockAndUpdate(feet.above(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(feet, Blocks.OAK_FENCE.defaultBlockState());
        helper.assertTrue(!JobManager.openStand(level, feet), "Destination inside a fence accepted");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void paidPartsReturnOnFailure(GameTestHelper helper) {
        var chest = new SimpleContainer(2);
        var named = new ItemStack(Items.GLASS, 2);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Panel"));
        chest.setItem(0, named);
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        List<Integer> fromChest = List.of(ShapeSupply.BOUND_CHEST);
        try (var charge = new JobSupply.Payment()) {
            helper.assertTrue(charge.reserve(ShapeSupply.withdraw(player, Items.GLASS, fromChest, chest, false)),
                    "Could not reserve the glass");
            helper.assertTrue(chest.getItem(0).getCount() == 1, "Expected a single withdrawal");
            helper.assertTrue(!charge.reserve(ShapeSupply.withdraw(player, Items.STONE, fromChest, chest, false)),
                    "Missing extra should cancel payment");
        }
        helper.assertTrue(chest.getItem(0).getCount() == 2, "Rollback lost the glass");
        helper.assertTrue("Panel".equals(chest.getItem(0).getHoverName().getString()), "Rollback lost custom name");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void bothPortHalvesPersistChargeAndCrew(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var block = ModBlocks.WRIGHTPORT.get();
        var state = block.defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        block.setPlacedBy(level, pos, state, null, new ItemStack(block));
        var port = (WrightportBlockEntity) level.getBlockEntity(pos);
        var crew = Swarm.EMPTY.addUnit(new Loadout(2, 1, 3, 5), "Survey").addUnit(Loadout.FRAME, "Spare");
        port.setSwarm(crew);
        port.assignOwner(UUID.randomUUID(), "First");
        var kind = PortUpgrades.Kind.ENERGY;
        port.modules().setItem(kind.slot(), new ItemStack(PortUpgradeItem.item(kind), 2));
        var top = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos.above(), Direction.UP);
        var bottom = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, Direction.DOWN);
        helper.assertTrue(top != null && bottom != null, "One half has no cable connection");
        helper.assertTrue(top.receiveEnergy(500, false) == 500, "Could not charge through top");
        helper.assertTrue(bottom.extractEnergy(7, false) == 7, "Tower halves do not share charge");
        var registries = level.registryAccess();
        var saved = port.saveWithoutMetadata(registries);
        var loaded = new WrightportBlockEntity(pos, state);
        loaded.loadWithComponents(saved, registries);
        helper.assertTrue(loaded.energyStored() == 493, "Charge lost on reload");
        helper.assertTrue(loaded.upgrades(kind) == 2, "Upgrades lost on reload");
        helper.assertTrue(loaded.swarm().equals(crew), "Lost a chassis, name, id or partial build");
        helper.assertTrue("First".equals(loaded.ownerName()), "Owner not restored");
        var empty = new WrightportBlockEntity(pos, state);
        loaded.loadWithComponents(empty.saveWithoutMetadata(registries), registries);
        helper.assertTrue(loaded.owner() == null && loaded.ownerName().isEmpty(), "Stale port owner");
        helper.assertTrue(loaded.swarm().units().isEmpty() && loaded.upgrades(kind) == 0 && loaded.energyStored() == 0,
                "Empty port retained old data");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void cancelledExchangeKeepsWorldAndSupplies(GameTestHelper helper) {
        exchange(helper, true, false);
    }

    @GameTest(template = "test_empty")
    public static void exchangeThenUndoConservesBothBlocks(GameTestHelper helper) {
        exchange(helper, false, false);
    }

    @GameTest(template = "test_empty")
    public static void missingOriginalCanBeRestockedBeforeRetry(GameTestHelper helper) {
        exchange(helper, false, true);
    }

    private static void exchange(GameTestHelper helper, boolean cancelled, boolean restock) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.getMinecraft(level);
        var home = helper.absolutePos(new BlockPos(0, 1, 0));
        var supplies = helper.absolutePos(new BlockPos(1, 1, 0));
        var target = helper.absolutePos(new BlockPos(2, 1, 0));
        level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        level.setBlockAndUpdate(supplies, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(target, Blocks.DIRT.defaultBlockState());
        var port = (WrightportBlockEntity) level.getBlockEntity(home);
        port.setSupplyChest(supplies);
        port.energyStorage().loadAmount(1000);
        var chest = (Container) level.getBlockEntity(supplies);
        chest.setItem(0, new ItemStack(Items.GLASS));
        var hand = new BuildJob.Hand();
        hand.homePort = home;
        hand.fit(Loadout.SCOUT);
        var job = BuildJob.shape(player.getUUID(), UUID.randomUUID(), level.dimension(), target, target);
        job.setShapeStream(0, 1, 1, 1, 0, 0, 0, false, target, "", 0, 0, 0L, true, "minecraft:dirt");
        job.setPasteOptions(false, false, false, false);
        var entry = new Schematic.Entry((short) 0, (short) 0, (short) 0, Blocks.GLASS.defaultBlockState(), false);
        if (!cancelled) {
            job.setSupply(supplies, level.dimension());
            CellPlacement.placeOne(level, player, job, target, entry, true, hand);
            helper.assertTrue(level.getBlockState(target).is(Blocks.GLASS), "Exchange failed");
            helper.assertTrue(chest.countItem(Items.DIRT) == 1 && chest.countItem(Items.GLASS) == 0,
                    "Exchange should consume the glass and return the dirt");
            helper.assertTrue(port.energyStored() == 835, "Scout did not spend 165 FE for exchange");
            helper.assertTrue(job.beginUndo(), "No refund recorded");
            var library = SchematicLibrary.get(level.getServer());
            if (restock) {
                chest.clearContent();
                boolean completed = JobManager.removeOne(level, player, library, job, hand, target, job.pollRefund(), true);
                helper.assertTrue(!completed && job.canUndo() && job.hasRefunds(), "Undo could not be retried");
                helper.assertTrue(level.getBlockState(target).is(Blocks.GLASS), "Missing original removed the replacement");
                helper.assertTrue(chest.isEmpty(), "Failed undo returned an item");
                chest.setItem(0, new ItemStack(Items.DIRT));
                helper.assertTrue(job.beginUndo(), "Could not resume after restocking");
            }
            boolean undone = JobManager.removeOne(level, player, library, job, hand, target, job.pollRefund(), true);
            helper.assertTrue(undone && level.getBlockState(target).is(Blocks.DIRT), "Undo did not restore dirt");
            helper.assertTrue(chest.countItem(Items.DIRT) == 0 && chest.countItem(Items.GLASS) == 1,
                    "Undo duplicated or lost a block");
            helper.succeed();
            return;
        }
        boolean[] observed = {false};
        Consumer<BlockEvent.EntityPlaceEvent> cancel = event -> {
            if (target.equals(event.getPos())) {
                observed[0] = true;
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(BlockEvent.EntityPlaceEvent.class, cancel);
        try {
            CellPlacement.placeOne(level, player, job, target, entry, true, hand);
        } finally {
            NeoForge.EVENT_BUS.unregister(cancel);
        }
        helper.assertTrue(observed[0], "Exchange did not reach the placement event");
        helper.assertTrue(level.getBlockState(target).is(Blocks.DIRT), "Cancelled placement destroyed the original");
        helper.assertTrue(chest.countItem(Items.DIRT) == 0, "Cancelled exchange paid out the old block");
        helper.assertTrue(chest.countItem(Items.GLASS) == 1, "Replacement was not refunded");
        helper.assertTrue(port.energyStored() == 1000, "Cancelled placement consumed energy");
        helper.assertTrue(!job.hasRefunds(), "Cancelled placement produced an undo refund");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void savedCrewKeepsHigherChassis(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var job = BuildJob.paste(UUID.randomUUID(), UUID.randomUUID(), level.dimension(), pos, UUID.randomUUID(), 5);
        var mixed = new Loadout(2, 1, 3, 5);
        job.setCrew(List.of(mixed.rotor()), 1, 1, 5);
        job.hands().getFirst().fit(mixed);
        var resumed = BuildJob.load(job.save(registries), net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(), registries);
        helper.assertTrue(mixed.equals(resumed.hands().getFirst().parts()), "Job failed to restore its Apex chassis");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void fullResearchQueueSurvivesSwitchAndReload(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var state = ModBlocks.RESEARCH_LAB.get().defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        var lab = (ResearchLabBlockEntity) level.getBlockEntity(pos);
        lab.assignOwner(UUID.randomUUID(), "Researcher");
        lab.pick(ResearchNode.BLUEPRINTS);
        var queued = List.of(ResearchNode.SHAPE, ResearchNode.EXCHANGE, ResearchNode.MINING, ResearchNode.MODULES);
        queued.forEach(lab::toggleQueue);
        lab.pick(ResearchNode.SOLAR);
        helper.assertTrue(lab.target() == ResearchNode.BLUEPRINTS && queued.equals(lab.queue()), "Full queue was displaced");
        lab.pick(ResearchNode.MINING);
        var restored = new ResearchLabBlockEntity(pos, state);
        restored.loadWithComponents(lab.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        helper.assertTrue(restored.target() == ResearchNode.MINING, "Active research was not saved");
        helper.assertTrue(restored.queue().equals(List.of(ResearchNode.BLUEPRINTS, ResearchNode.SHAPE,
                ResearchNode.EXCHANGE, ResearchNode.MODULES)), "Research queue changed during reload");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void mixedChassisAndRotors(GameTestHelper helper) {
        ItemStack rotor = new ItemStack(PartSlot.ROTOR.item(2));
        var grid = new ArrayList<>(List.of(
                rotor, new ItemStack(PartSlot.CORE.item(3)), rotor.copy(),
                ItemStack.EMPTY, new ItemStack(PartSlot.CHASSIS.item(5)), ItemStack.EMPTY,
                rotor.copy(), new ItemStack(PartSlot.FABRICATOR.item(1)), rotor.copy()));
        var fitted = WrightAssemblyRecipe.loadout(CraftingInput.of(3, 3, grid));
        helper.assertTrue(new Loadout(2, 1, 3, 5).equals(fitted), "Lost mixed tiers in assembly");
        ItemStack item = WrightItem.stack(fitted, "Test crew", 1);
        helper.assertTrue(fitted.equals(WrightItem.parts(item)), "Lost parts in item");
        helper.assertTrue("Test crew".equals(WrightItem.nameOf(item)), "Lost name in item");

        grid.set(8, ItemStack.EMPTY);
        helper.assertTrue(WrightAssemblyRecipe.loadout(CraftingInput.of(3, 3, grid)) == null, "Accepted three rotors");
        grid.set(8, new ItemStack(PartSlot.ROTOR.item(3)));
        helper.assertTrue(WrightAssemblyRecipe.loadout(CraftingInput.of(3, 3, grid)) == null, "Accepted mixed rotors");
        grid.set(8, rotor.copy());
        grid.set(4, new ItemStack(PartSlot.CHASSIS.item(2)));
        helper.assertTrue(WrightAssemblyRecipe.loadout(CraftingInput.of(3, 3, grid)) == null, "Core exceeded chassis");
        helper.succeed();
    }
}
