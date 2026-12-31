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
import net.minecraft.nbt.CompoundTag;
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
import com.wrights.block.BasicAssemblerBlockEntity;
import com.wrights.block.ModBlocks;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.ShapeSupply;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.Swarm;
import com.wrights.item.ModItems;
import com.wrights.item.PortUpgradeItem;
import com.wrights.item.PortUpgrades;
import com.wrights.item.WrightItem;
import com.wrights.logistics.ItemAccess;
import com.wrights.menu.BasicAssemblerMenu;
import com.wrights.platform.Ids;
import com.wrights.platform.Levels;
import com.wrights.platform.Nbt;
import com.wrights.platform.Players;
import com.wrights.platform.Stacks;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;

/** Uses live Minecraft registries. Run with the isolated runGameTestServer task. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTests {
    @GameTest(template = "test_empty")
    public static void undoLeavesAnotherPlayersReplacementAlone(GameTestHelper helper) {
        var level = helper.getLevel();
        var other = FakePlayerFactory.getMinecraft(level);
        var library = SchematicLibrary.get(level.getServer());
        var pos = helper.absolutePos(new BlockPos(1, 3, 1));
        var job = BuildJob.shape(UUID.randomUUID(), UUID.randomUUID(), level.dimension(), pos, pos.east());
        var bricks = Blocks.BRICKS.defaultBlockState();
        job.recordPlaced((short) 0, (short) 0, (short) 0, bricks, true);
        job.recordPlaced((short) 1, (short) 0, (short) 0, bricks, true);
        job.markFinished(1, false);
        library.addJob(job);
        try {
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            var snapshot = net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, pos);
            level.setBlockAndUpdate(pos, bricks);
            var event = new BlockEvent.EntityPlaceEvent(snapshot, Blocks.AIR.defaultBlockState(), other);
            event.setCanceled(true);
            UndoPlacements.placed(event);
            helper.assertTrue(job.refundCount() == 2, "A canceled placement changed undo history");
            NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(snapshot, Blocks.AIR.defaultBlockState(), other));
            helper.assertTrue(job.refundCount() == 1 && job.refunds().getFirst().x() == 1,
                    "Undo must keep the original neighbor and exclude the new brick");
        } finally {
            library.removeJob(job);
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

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
            aeStorage(helper, ae);
        }
        if (DigitalNetworks.rsLoaded()) {
            rsStorage(helper, rs);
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

    /** A working AE2 network with room for items, and its controller there. */
    static void aeStorage(GameTestHelper helper, BlockPos ae) {
        var level = helper.getLevel();
        placeStorageBlock(helper, ae, "ae2:controller");
        placeStorageBlock(helper, ae.above(), "ae2:creative_energy_cell");
        // The drive faces north by default. Its front panel cannot join an AE2 grid.
        placeStorageBlock(helper, ae.east(), "ae2:drive");
        var drive = level.getCapability(Capabilities.ItemHandler.BLOCK, ae.east(), Direction.UP);
        var cell = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2:item_storage_cell_1k")));
        helper.assertTrue(drive != null && !cell.isEmpty() && drive.insertItem(0, cell, false).isEmpty(),
                "Could not install an AE2 storage cell");
    }

    /** The same with Refined Storage. */
    static void rsStorage(GameTestHelper helper, BlockPos rs) {
        placeStorageBlock(helper, rs, "refinedstorage:creative_controller");
        placeStorageBlock(helper, rs.south(), "refinedstorage:1k_storage_block");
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

        var scout = WrightItem.stack(Loadout.SCOUT, "", 2);
        var custom = WrightItem.stack(new Loadout(2, 1, 3, 5), "", 1);
        var reserved = WrightItem.stack(Loadout.SCOUT, "Reserved", 1);
        helper.assertTrue(DigitalNetworks.insert(player, level, link, custom) == 1, kind + " rejected a mixed loadout");
        helper.assertTrue(DigitalNetworks.insert(player, level, link, reserved) == 1, kind + " rejected a named wright");
        helper.assertTrue(DigitalNetworks.insert(player, level, link, scout) == 2, kind + " rejected stock wrights");
    }

    private static void checkWithdrawal(GameTestHelper helper, ServerPlayer player, DigitalLink link) {
        var level = helper.getLevel();
        helper.assertTrue(!DigitalNetworks.craftable(level, link, ModItems.WRIGHT.get()),
                link.kind() + " advertised crafting without a pattern");
        var counts = DigitalNetworks.counts(level, link, List.of(Items.STONE, Items.DIAMOND, ModItems.WRIGHT.get()));
        helper.assertTrue(counts.size() == 3 && counts.get(Items.STONE) == 5 && counts.get(Items.DIAMOND) == 0
                        && counts.get(ModItems.WRIGHT.get()) == 4 && !counts.containsKey(Items.GLASS),
                link.kind() + " returned incorrect Info counts for mixed variants or absent items");
        helper.assertTrue(DigitalNetworks.count(level, link, Items.STONE) == 5,
                link.kind() + " balance should be five after withdrawing two of seven");
        var scout = WrightItem.stack(Loadout.SCOUT, "", 1);
        var custom = WrightItem.stack(new Loadout(2, 1, 3, 5), "", 1);
        var reserved = WrightItem.stack(Loadout.SCOUT, "Reserved", 1);
        helper.assertTrue(DigitalNetworks.extractExact(player, level, link, scout, 4) == 2,
                link.kind() + " substituted another wright for the missing Scouts");
        helper.assertTrue(DigitalNetworks.extractExact(player, level, link, scout, 1) == 0,
                link.kind() + " took a wright while the ordered variant was unavailable");
        helper.assertTrue(DigitalNetworks.extractExact(player, level, link, reserved, 1) == 1,
                link.kind() + " did not preserve the named Scout");
        helper.assertTrue(DigitalNetworks.extractExact(player, level, link, custom, 1) == 1,
                link.kind() + " did not preserve the mixed loadout");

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
            helper.assertTrue(charge.reserve(ShapeSupply.withdraw(player, Items.GLASS, fromChest, ItemAccess.of(chest), false)),
                    "Could not reserve the glass");
            helper.assertTrue(chest.getItem(0).getCount() == 1, "Expected a single withdrawal");
            helper.assertTrue(!charge.reserve(ShapeSupply.withdraw(player, Items.STONE, fromChest, ItemAccess.of(chest), false)),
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
        helper.assertTrue(level.getCapability(Capabilities.EnergyStorage.BLOCK, pos.above(), Direction.UP) == null, "Power goes in over the hatch");
        // Without a side the upper half still tells what the port holds.
        var top = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos.above(), null);
        var side = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, Direction.NORTH);
        var bottom = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, Direction.DOWN);
        helper.assertTrue(top != null && side != null && bottom != null, "One half has no cable connection");
        helper.assertTrue(side.receiveEnergy(500, false) == 500 && top.getEnergyStored() == 500, "Could not charge through a side");
        helper.assertTrue(bottom.extractEnergy(7, false) == 7, "Tower halves do not share charge");
        var registries = level.registryAccess();
        var saved = port.saveWithoutMetadata(registries);
        var loaded = new WrightportBlockEntity(pos, state);
        Levels.load(loaded, saved, registries);
        helper.assertTrue(loaded.energyStored() == 493, "Charge lost on reload");
        helper.assertTrue(loaded.upgrades(kind) == 2, "Upgrades lost on reload");
        helper.assertTrue(loaded.swarm().equals(crew), "Lost a chassis, name, id or partial build");
        helper.assertTrue("First".equals(loaded.ownerName()), "Owner not restored");
        var empty = new WrightportBlockEntity(pos, state);
        Levels.load(loaded, empty.saveWithoutMetadata(registries), registries);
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

    /** With no room for the old block it stays, and nothing is paid. */
    @GameTest(template = "test_empty")
    public static void anExchangeWaitsForRoom(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(UUID.randomUUID(), "NoRoom"));
        Players.items(player.getInventory()).replaceAll(stack -> new ItemStack(Items.SAND, 64));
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
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            chest.setItem(slot, new ItemStack(Items.SAND, 64));
        }
        chest.setItem(0, new ItemStack(Items.GLASS, 2));
        var hand = new BuildJob.Hand();
        hand.homePort = home;
        hand.fit(Loadout.SCOUT);
        var job = BuildJob.shape(player.getUUID(), UUID.randomUUID(), level.dimension(), target, target);
        job.setShapeStream(0, 1, 1, 1, 0, 0, 0, false, target, "", 0, 0, 0L, true, "minecraft:dirt");
        job.setPasteOptions(false, false, false, false);
        job.setSupply(supplies, level.dimension());
        var entry = new Schematic.Entry((short) 0, (short) 0, (short) 0, Blocks.GLASS.defaultBlockState(), false);
        var first = CellPlacement.placeOne(level, player, job, target, entry, true, hand);
        helper.assertTrue(first == JobManager.PlaceResult.FULL && job.waitKind() == BuildJob.WAIT_CHEST_FULL, "It did not wait: " + first);
        helper.assertTrue(level.getBlockState(target).is(Blocks.DIRT) && chest.countItem(Items.GLASS) == 2 && port.energyStored() == 1000, "Something was paid or changed");
        chest.setItem(1, ItemStack.EMPTY);
        var second = CellPlacement.placeOne(level, player, job, target, entry, true, hand);
        helper.assertTrue(second == JobManager.PlaceResult.DONE && level.getBlockState(target).is(Blocks.GLASS) && chest.countItem(Items.DIRT) == 1, "It did not go on: " + second);
        helper.succeed();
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
        var resumed = BuildJob.load(job.save(registries), Ids.lookup(net.minecraft.core.registries.BuiltInRegistries.BLOCK), registries);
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
        ResearchLedger.get(level.getServer()).setAge(lab.owner(), 5);
        lab.pick(ResearchNode.BLUEPRINTS);
        var queued = List.of(ResearchNode.SHAPE, ResearchNode.EXCHANGE, ResearchNode.MINING, ResearchNode.SOLAR);
        queued.forEach(lab::toggleQueue);
        helper.assertTrue(lab.target() == ResearchNode.BLUEPRINTS && queued.equals(lab.queue()), "The queue is not in order");
        lab.pick(ResearchNode.MINING);
        var restored = reloaded(level).of(lab.owner()).line();
        helper.assertTrue(restored.target() == ResearchNode.MINING, "Active research was not saved");
        helper.assertTrue(restored.waiting().equals(List.of(ResearchNode.BLUEPRINTS, ResearchNode.SHAPE,
                ResearchNode.EXCHANGE, ResearchNode.SOLAR)), "Research queue changed during reload");
        helper.succeed();
    }

    /** All research, as it comes back when the world is opened again. */
    private static ResearchLedger reloaded(net.minecraft.server.level.ServerLevel level) {
        return ResearchLedger.load(ResearchLedger.get(level.getServer()).save(new CompoundTag(), level.registryAccess()), level.registryAccess());
    }

    /** Every project can wait, one with levels once for each, and the open screen is told of all of them. */
    @GameTest(template = "test_empty")
    public static void theResearchQueueHasNoLimit(GameTestHelper helper) {
        var player = benchPlayer(helper);
        ResearchLedger.get(helper.getLevel().getServer()).setAge(player.getUUID(), 5);
        var lab = lab(helper, player);
        var menu = new com.wrights.menu.ResearchLabMenu(1, player.getInventory(), lab);
        lab.pick(ResearchNode.SHAPE);
        for (int pass = 0; pass < 12; pass++) {
            for (var node : ResearchNode.values()) {
                if (node.levels() > 1 || !lab.queue().contains(node)) {
                    menu.clickMenuButton(player, com.wrights.menu.ResearchLabMenu.button(com.wrights.menu.ResearchLabMenu.QUEUE, node));
                }
            }
        }
        helper.assertTrue(lab.queue().size() == java.util.Arrays.stream(ResearchNode.values()).filter(ResearchNode::researchable).mapToInt(ResearchNode::levels).sum() - 1 && menu.queue().equals(lab.queue()), "Queued " + lab.queue().size() + ", shown " + menu.queue().size());
        helper.assertTrue(reloaded(helper.getLevel()).of(player.getUUID()).line().waiting().equals(lab.queue()), "The queue was not saved whole");
        lab.toggleQueue(ResearchNode.CORE_RANGER);
        helper.assertTrue(lab.queue().stream().noneMatch(node -> node.group() == ResearchNode.Group.CORE || node == ResearchNode.RESEARCH_LAB)
                && lab.queue().contains(ResearchNode.ROTOR_APEX), "What needs the Ranger core did not go with it: " + lab.queue());
        helper.succeed();
    }

    /** One project with two levels: queued twice, worked on twice, and saved in between under the names each level always had. */
    @GameTest(template = "test_empty")
    public static void aLabWorksOnOneLevelAtATime(GameTestHelper helper) {
        var player = benchPlayer(helper);
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        ledger.setAge(player.getUUID(), 2);
        ledger.finish(player.getUUID(), ResearchNode.FABRICATOR_RANGER);
        var lab = lab(helper, player);
        var menu = new com.wrights.menu.ResearchLabMenu(1, player.getInventory(), lab);
        var boost = ResearchNode.WORK_RANGER;
        int one = com.wrights.research.Research.cost(boost, 1);
        int two = com.wrights.research.Research.cost(boost, 2);
        lab.pick(boost);
        for (int i = 0; i < 3; i++) {
            menu.clickMenuButton(player, com.wrights.menu.ResearchLabMenu.button(com.wrights.menu.ResearchLabMenu.QUEUE, boost));
        }
        helper.assertTrue(lab.target() == boost && lab.queue().equals(List.of(boost)), "Queued " + lab.queue());
        lab.samples().insertItem(1, samples(2, one + two), false);
        work(lab, one);
        helper.assertTrue(ledger.level(player.getUUID(), boost) == 1 && lab.target() == boost && lab.queue().isEmpty(),
                "After the first level: level " + ledger.level(player.getUUID(), boost) + ", on " + lab.target() + ", queue " + lab.queue());
        helper.assertTrue(com.wrights.research.WorkLevels.atOnce(player, 2) == 3, "The first level gives " + com.wrights.research.WorkLevels.atOnce(player, 2));
        work(lab, two - 1);
        var saved = reloaded(helper.getLevel());
        helper.assertTrue(ledger.level(player.getUUID(), boost) == 1 && saved.level(player.getUUID(), boost) == 1
                && saved.points(player.getUUID(), boost, two) == two - 1 && saved.of(player.getUUID()).line().target() == boost, "A level half done was not saved");
        work(lab, 1);
        helper.assertTrue(ledger.has(player.getUUID(), boost) && lab.target() == null && lab.samples().getStackInSlot(1).isEmpty(), "The second level was not finished");
        helper.assertTrue(com.wrights.research.WorkLevels.atOnce(player, 2) == 4, "Both levels give " + com.wrights.research.WorkLevels.atOnce(player, 2));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aLabWithoutSamplesGoesOnByItself(GameTestHelper helper) {
        var player = benchPlayer(helper);
        var lab = lab(helper, player);
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        int cost = com.wrights.research.Research.cost(ResearchNode.SHAPE, 1);
        lab.pick(ResearchNode.SHAPE);
        lab.toggleQueue(ResearchNode.EXCHANGE);
        lab.samples().insertItem(0, samples(1, cost - 1), false);
        work(lab, cost + 3);
        helper.assertTrue(lab.target() == ResearchNode.SHAPE && lab.queue().equals(List.of(ResearchNode.EXCHANGE)) && !ledger.has(player.getUUID(), ResearchNode.SHAPE),
                "It did not wait for samples");
        lab.samples().insertItem(0, samples(1, 2), false);
        work(lab, 2);
        helper.assertTrue(ledger.has(player.getUUID(), ResearchNode.SHAPE) && lab.target() == ResearchNode.EXCHANGE && lab.queue().isEmpty()
                && ledger.points(player.getUUID(), ResearchNode.EXCHANGE, 6) == 1, "It did not go on with the queue");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void mixedChassisAndRotors(GameTestHelper helper) {
        var fitted = new Loadout(2, 1, 3, 5);
        ItemStack item = WrightItem.stack(fitted, "Test crew", 1);
        helper.assertTrue(fitted.equals(WrightItem.parts(item)), "Lost parts in item");
        helper.assertTrue("Test crew".equals(WrightItem.nameOf(item)), "Lost name in item");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void queuedJobsRetainInsertionOrder(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        var owner = UUID.randomUUID();
        var other = UUID.randomUUID();
        var library = new SchematicLibrary();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        // UUID hash buckets sort these in a different order than the player queued them.
        for (int id : new int[] {7, 2, 5, 1}) {
            var job = BuildJob.shape(id == 5 ? other : owner, UUID.randomUUID(), level.dimension(), pos, pos);
            job.setQueued(true);
            var saved = job.save(registries);
            Nbt.putUUID(saved, "id", new UUID(0L, id));
            library.addJob(BuildJob.load(saved, Ids.lookup(BuiltInRegistries.BLOCK), registries));
        }
        var restored = SchematicLibrary.load(library.save(new CompoundTag(), registries), registries);
        var order = restored.jobsFor(owner).stream().map(job -> job.id().getLeastSignificantBits()).toList();
        helper.assertTrue(order.equals(List.of(7L, 2L, 1L)), "Changed queue order on reload " + order);
        helper.assertTrue(restored.jobsFor(other).size() == 1, "Mixed two players' queues");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void undoUsesAvailableCrewAfterReload(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.getMinecraft(level);
        var home = helper.absolutePos(new BlockPos(1, 1, 1));
        var target = home.east();
        level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        var port = (WrightportBlockEntity) level.getBlockEntity(home);
        port.assignOwner(player.getUUID(), "Owner");
        var available = Swarm.EMPTY.addUnit(Loadout.SCOUT, "Available");
        port.setSwarm(available);
        var job = BuildJob.shape(player.getUUID(), UUID.randomUUID(), level.dimension(), target, target);
        job.setCrew(List.of(5), 1, 1, 1);
        job.setCrewUnits(List.of(UUID.randomUUID()));
        job.hands().getFirst().homePort = home;
        job.recordPlaced((short) 0, (short) 0, (short) 0, Blocks.GLASS.defaultBlockState(), true);
        job.markFinished(1, false);
        helper.assertTrue(!job.hasCrew() && job.crewUnits().isEmpty() && job.crewSource() == 2,
                "History kept a live crew or lost the port label");
        var restored = BuildJob.load(job.save(level.registryAccess()), Ids.lookup(BuiltInRegistries.BLOCK), level.registryAccess());
        var library = new SchematicLibrary();
        library.addJob(restored);
        helper.assertTrue(CrewRoster.assignUndoCrew(player, library, restored), "Available crew did not join undo");
        helper.assertTrue(restored.crewUnits().equals(List.of(available.units().getFirst().id()))
                && home.equals(restored.hands().getFirst().homePort) && restored.hands().getFirst().rotor == 1,
                "Undo reused an archived drone or its upgrades");
        helper.assertTrue(restored.beginUndo() && WorkPicker.refundIndex(level, restored, restored.hands().getFirst()) == 0,
                "Replacement crew could not reach the saved refund");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void resumedShapeCountsEachCellOnce(GameTestHelper helper) {
        var level = helper.getLevel();
        var min = helper.absolutePos(new BlockPos(0, 1, 0));
        var job = BuildJob.shape(UUID.randomUUID(), UUID.randomUUID(), level.dimension(), min, min.east(2));
        job.setCrew(List.of(1, 1), 3, 1, 1);
        job.resolveShapeIndex(2);
        job.recordPlaced((short) 2, (short) 0, (short) 0, Blocks.GLASS.defaultBlockState(), true);
        job.placedOne();
        job.resolveShapeIndex(0);
        job.skippedOne();
        job.setWaitKind(BuildJob.WAIT_ITEMS);
        job.setQueued(true);
        var saved = job.save(level.registryAccess());
        var resumed = BuildJob.load(saved, Ids.lookup(BuiltInRegistries.BLOCK), level.registryAccess());
        helper.assertTrue(resumed.queued() && resumed.waitKind() == BuildJob.WAIT_ITEMS, "Lost the queued wait reason");
        helper.assertTrue(resumed.cursor() == 2 && resumed.nextShapeIndex() == 1, "Lost an out-of-order shape cell");
        helper.assertTrue(!resumed.resolveShapeIndex(2) && !resumed.resolveShapeIndex(0),
                "Recounted finished cells");
        helper.assertTrue(resumed.resolveShapeIndex(1) && resumed.cursor() == 3, "Lost the final cell");
        saved.remove("shapeResolved");
        var legacy = BuildJob.load(saved, Ids.lookup(BuiltInRegistries.BLOCK), level.registryAccess());
        helper.assertTrue(legacy.cursor() == 1 && legacy.isShapeResolved(2) && !legacy.isShapeResolved(0),
                "Legacy recovery must preserve known placements and rescan unknown skips");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void existingBarrelKeepsContentsWhenPasting(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.getMinecraft(level);
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var state = Blocks.BARREL.defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        var barrel = (Container) level.getBlockEntity(pos);
        barrel.setItem(0, new ItemStack(Items.DIAMOND, 5));
        var job = BuildJob.paste(player.getUUID(), UUID.randomUUID(), level.dimension(), pos, UUID.randomUUID(), 1);
        var settings = new CompoundTag();
        settings.putString("CustomName", "\"Blueprint\"");
        var entry = new Schematic.Entry((short) 0, (short) 0, (short) 0, state, false, settings);
        CellPlacement.placeOne(level, player, job, pos, entry, true);
        helper.assertTrue(barrel.countItem(Items.DIAMOND) == 5, "Pasting over a matching barrel emptied it");
        helper.assertTrue(!job.hasRefunds() && job.placed() == 0, "Matching barrel was charged as a new block");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void deniedMiningCellStaysClosed(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.getMinecraft(level);
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState());
        var job = BuildJob.paste(player.getUUID(), UUID.randomUUID(), level.dimension(), pos, UUID.randomUUID(), 1);
        job.setMining(true);
        var entry = new Schematic.Entry((short) 0, (short) 0, (short) 0, Blocks.DIRT.defaultBlockState(), false);
        Consumer<BlockEvent.BreakEvent> cancel = event -> {
            if (pos.equals(event.getPos())) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(BlockEvent.BreakEvent.class, cancel);
        try {
            helper.assertTrue(!WorkPicker.satisfied(level, job, entry), "Valid mining target was initially skipped");
            CellPlacement.actOne(level, player, job, pos, entry, true, null);
        } finally {
            NeoForge.EVENT_BUS.unregister(cancel);
        }
        helper.assertTrue(level.getBlockState(pos).is(Blocks.DIRT) && job.skipped() == 1, "Denied break changed the block");
        var resumed = BuildJob.load(job.save(level.registryAccess()), Ids.lookup(BuiltInRegistries.BLOCK), level.registryAccess());
        helper.assertTrue(WorkPicker.satisfied(level, resumed, entry), "Rescan tried to mine the protected cell again");
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 480)
    public static void basicAssemblerBuildsScoutAfterFourHundredTicks(GameTestHelper helper) {
        var bench = bench(helper);
        var player = benchPlayer(helper);
        helper.assertTrue(!bench.start(player), "Started with nothing in it");
        fill(bench, 1);
        helper.assertTrue(bench.start(player), "Did not start with every Scout part");
        helper.runAfterDelay(380, () -> helper.assertTrue(bench.working() && partCount(bench, PartSlot.ROTOR) == 4,
                "Finished early or used the parts too soon"));
        helper.runAfterDelay(410, () -> {
            var made = bench.items().getStackInSlot(BasicAssemblerBlockEntity.RESULT);
            helper.assertTrue(!bench.working() && made.getCount() == 1 && WrightItem.parts(made).equals(Loadout.SCOUT), "No Scout wright came out");
            for (var slot : PartSlot.values()) {
                helper.assertTrue(partCount(bench, slot) == 0, slot + " was not used");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 480)
    public static void basicAssemblerUpgradesAndReturnsOldParts(GameTestHelper helper) {
        var bench = bench(helper);
        var player = benchPlayer(helper);
        var berta = WrightsGameTestsModules.fitted(1);
        WrightItem.writeName(berta, "Berta");
        bench.items().setStackInSlot(BasicAssemblerBlockEntity.WRIGHT, berta);
        fill(bench, 2);
        helper.assertTrue(!bench.start(player), "Started without the research");
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        for (var node : List.of(ResearchNode.CHASSIS_RANGER, ResearchNode.ROTOR_RANGER, ResearchNode.FABRICATOR_RANGER,
                ResearchNode.CORE_RANGER, ResearchNode.ASSEMBLER_FAST_1)) {
            ledger.finish(player.getUUID(), node);
        }
        helper.assertTrue(bench.start(player), "Did not start with the research and the parts");
        helper.runAfterDelay(260, () -> {
            var made = bench.items().getStackInSlot(BasicAssemblerBlockEntity.RESULT);
            helper.assertTrue(WrightItem.parts(made).equals(new Loadout(2, 2, 2, 2)) && "Berta".equals(WrightItem.nameOf(made))
                            && com.wrights.drone.WrightModules.of(made).has(com.wrights.item.ModItems.CARRY_MODULE.get()),
                    "The upgraded wright is wrong, or Faster Assembly I did not count");
            helper.assertTrue(bench.items().getStackInSlot(BasicAssemblerBlockEntity.WRIGHT).isEmpty(), "The old wright is still there");
            for (var slot : PartSlot.values()) {
                int back = 0;
                for (int i = BasicAssemblerBlockEntity.RETURNED; i < BasicAssemblerBlockEntity.SLOTS; i++) {
                    var stack = bench.items().getStackInSlot(i);
                    back += stack.is(slot.item(1)) ? stack.getCount() : 0;
                }
                helper.assertTrue(back == slot.perWright(), "Old " + slot + " returned: " + back);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty")
    public static void basicAssemblerRefusesTempest(GameTestHelper helper) {
        var bench = bench(helper);
        var player = benchPlayer(helper);
        bench.items().setStackInSlot(BasicAssemblerBlockEntity.WRIGHT, WrightItem.tierStack(3));
        fill(bench, 4);
        for (var node : ResearchNode.values()) {
            ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), node);
        }
        helper.assertTrue(!bench.start(player), "The Basic Assembler started on a Tempest wright");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void basicAssemblerStopsWhenAPartIsTaken(GameTestHelper helper) {
        var bench = bench(helper);
        fill(bench, 1);
        helper.assertTrue(bench.start(benchPlayer(helper)), "Did not start");
        helper.runAfterDelay(20, () -> {
            bench.items().extractItem(BasicAssemblerBlockEntity.PARTS + PartSlot.ROTOR.ordinal(), 1, false);
            helper.runAfterDelay(2, () -> {
                helper.assertTrue(!bench.working() && partCount(bench, PartSlot.ROTOR) == 3 && partCount(bench, PartSlot.CHASSIS) == 1
                        && bench.items().getStackInSlot(BasicAssemblerBlockEntity.RESULT).isEmpty(), "Taking a part did not stop it at no cost");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "test_empty")
    public static void breakingAssemblerDropsEverythingOnce(GameTestHelper helper) {
        var bench = bench(helper);
        fill(bench, 1);
        bench.start(benchPlayer(helper));
        helper.runAfterDelay(10, () -> {
            helper.getLevel().destroyBlock(bench.getBlockPos(), true);
            for (var slot : PartSlot.values()) {
                helper.assertItemEntityCountIs(slot.item(1), new BlockPos(1, 1, 1), 3, slot.perWright());
            }
            helper.assertItemEntityCountIs(ModBlocks.BASIC_ASSEMBLER_ITEM.get(), new BlockPos(1, 1, 1), 3, 1);
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty")
    public static void reloadKeepsProgressAndItems(GameTestHelper helper) {
        var bench = bench(helper);
        fill(bench, 1);
        bench.start(benchPlayer(helper));
        helper.runAfterDelay(40, () -> {
            var registries = helper.getLevel().registryAccess();
            var restored = new BasicAssemblerBlockEntity(bench.getBlockPos(), bench.getBlockState());
            Levels.load(restored, bench.saveWithoutMetadata(registries), registries);
            helper.assertTrue(restored.working() && restored.target() == 1 && restored.progress(0F) == bench.progress(0F)
                    && restored.progress(0F) > 0.05F, "Progress was lost");
            for (var slot : PartSlot.values()) {
                helper.assertTrue(partCount(restored, slot) == slot.perWright(), slot + " was lost");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty")
    public static void assemblerShiftClickSortsParts(GameTestHelper helper) {
        var bench = bench(helper);
        var player = benchPlayer(helper);
        var inventory = player.getInventory();
        for (var slot : PartSlot.values()) {
            inventory.setItem(9 + slot.ordinal(), new ItemStack(slot.item(1), 10));
        }
        inventory.setItem(13, WrightItem.stack(Loadout.SCOUT, "", 5));
        var menu = new BasicAssemblerMenu(1, inventory, bench);
        for (int i = 0; i < 5; i++) {
            menu.quickMoveStack(player, BasicAssemblerBlockEntity.SLOTS + i);
        }
        for (var slot : PartSlot.values()) {
            helper.assertTrue(partCount(bench, slot) == 10 && inventory.countItem(slot.item(1)) == 0, slot + " did not move to its slot");
        }
        helper.assertTrue(bench.items().getStackInSlot(BasicAssemblerBlockEntity.WRIGHT).getCount() == 5
                && inventory.countItem(ModItems.WRIGHT.get()) == 0, "The wrights did not move to their slot");
        menu.quickMoveStack(player, BasicAssemblerBlockEntity.PARTS);
        helper.assertTrue(partCount(bench, PartSlot.ROTOR) == 0 && inventory.countItem(PartSlot.ROTOR.item(1)) == 10, "Rotors did not come back");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void assemblerBuildsFiveInOnePress(GameTestHelper helper) {
        var bench = bench(helper);
        load(bench, 1, 5);
        bench.items().setStackInSlot(BasicAssemblerBlockEntity.PARTS + PartSlot.CORE.ordinal(), new ItemStack(PartSlot.CORE.item(1), 9));
        helper.assertTrue(bench.start(benchPlayer(helper)), "Did not start");
        run(bench, 4 * 400 + 399);
        helper.assertTrue(bench.getBlockState().getLightEmission(helper.getLevel(), bench.getBlockPos()) == 11, "The lamp is not bright while it works");
        helper.assertTrue(result(bench).getCount() == 4 && bench.made() == 4 && partCount(bench, PartSlot.ROTOR) == 4, "Not four after four");
        run(bench, 1);
        helper.assertTrue(result(bench).getCount() == 5 && WrightItem.parts(result(bench)).equals(Loadout.SCOUT), "Five Scouts did not stack");
        helper.assertTrue(bench.getBlockState().getLightEmission(helper.getLevel(), bench.getBlockPos()) == 0, "The lamp is not off at rest");
        helper.assertTrue(!bench.running() && partCount(bench, PartSlot.ROTOR) == 0 && partCount(bench, PartSlot.CORE) == 4,
                "Did not stop when the parts ran out");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void assemblerCountsPartsAddedDuringARun(GameTestHelper helper) {
        var bench = bench(helper);
        load(bench, 1, 1);
        bench.start(benchPlayer(helper));
        run(bench, 200);
        load(bench, 1, 2);
        run(bench, 600);
        helper.assertTrue(result(bench).getCount() == 2 && !bench.running(), "Parts added on the way did not count");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void assemblerNeverMergesNamedWrights(GameTestHelper helper) {
        var bench = bench(helper);
        var player = benchPlayer(helper);
        bench.items().setStackInSlot(BasicAssemblerBlockEntity.WRIGHT, WrightItem.stack(new Loadout(1, 1, 1, 1, 2), "Berta", 1));
        load(bench, 1, 3);
        bench.start(player);
        run(bench, 400);
        helper.assertTrue(!bench.running() && result(bench).getCount() == 1 && "Berta".equals(WrightItem.nameOf(result(bench))), "Berta was not made whole");
        helper.assertTrue(!bench.start(player), "Started a wright that does not fit in the result slot");
        helper.assertTrue("Berta".equals(WrightItem.nameOf(result(bench))) && partCount(bench, PartSlot.CORE) == 3, "Berta or the parts were lost");
        bench.items().extractItem(BasicAssemblerBlockEntity.RESULT, 1, false);
        helper.assertTrue(bench.start(player), "Did not start with room");
        run(bench, 400);
        helper.assertTrue(result(bench).getCount() == 1 && WrightItem.nameOf(result(bench)).isEmpty(), "The new wright took over a name");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void assemblerUpgradesAStack(GameTestHelper helper) {
        var bench = bench(helper);
        var player = benchPlayer(helper);
        research(helper, player);
        bench.items().setStackInSlot(BasicAssemblerBlockEntity.WRIGHT, WrightItem.stack(Loadout.SCOUT, "Trio", 3));
        load(bench, 2, 4);
        helper.assertTrue(bench.start(player), "Did not start");
        run(bench, 160 * 3);
        helper.assertTrue(!bench.running() && bench.items().getStackInSlot(BasicAssemblerBlockEntity.WRIGHT).isEmpty(), "Did not stop after the stack");
        helper.assertTrue(result(bench).getCount() == 3 && WrightItem.parts(result(bench)).equals(new Loadout(2, 2, 2, 2))
                && "Trio".equals(WrightItem.nameOf(result(bench))), "Three named Rangers did not come out");
        for (var slot : PartSlot.values()) {
            helper.assertTrue(returned(bench, slot.item(1)) == 3 * slot.perWright(), "Old " + slot + ": " + returned(bench, slot.item(1)));
            helper.assertTrue(partCount(bench, slot) == slot.perWright(), "Used too many or too few " + slot);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void assemblerWaitsForRoom(GameTestHelper helper) {
        var bench = bench(helper);
        var player = benchPlayer(helper);
        research(helper, player);
        bench.items().setStackInSlot(BasicAssemblerBlockEntity.RESULT, WrightItem.stack(Loadout.SCOUT, "", 63));
        load(bench, 1, 3);
        helper.assertTrue(bench.start(player), "Did not start with room for one");
        run(bench, 500);
        helper.assertTrue(bench.running() && !bench.working() && result(bench).getCount() == 64 && partCount(bench, PartSlot.ROTOR) == 8,
                "Did not wait at a full result slot without using parts");
        helper.assertTrue(bench.getBlockState().getLightEmission(helper.getLevel(), bench.getBlockPos()) == 0, "The lamp is lit while it waits");
        bench.items().extractItem(BasicAssemblerBlockEntity.RESULT, 64, false);
        run(bench, 330);
        helper.assertTrue(!bench.running() && result(bench).getCount() == 2 && partCount(bench, PartSlot.ROTOR) == 0, "Did not go on when emptied");

        // Old parts with nowhere to go: the four slots are taken by other things.
        bench.items().extractItem(BasicAssemblerBlockEntity.RESULT, 64, false);
        for (int i = BasicAssemblerBlockEntity.RETURNED; i < BasicAssemblerBlockEntity.SLOTS; i++) {
            bench.items().setStackInSlot(i, new ItemStack(PartSlot.CORE.item(3), 1));
        }
        bench.items().setStackInSlot(BasicAssemblerBlockEntity.WRIGHT, WrightItem.tierStack(1));
        load(bench, 2, 1);
        helper.assertTrue(!bench.start(player), "Started without room for the old parts");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void assemblerGoesOnAfterReloadInARun(GameTestHelper helper) {
        var bench = bench(helper);
        var player = benchPlayer(helper);
        research(helper, player);
        bench.items().setStackInSlot(BasicAssemblerBlockEntity.WRIGHT, WrightItem.stack(Loadout.SCOUT, "", 3));
        load(bench, 2, 3);
        bench.start(player);
        run(bench, 160 + 80);
        var level = helper.getLevel();
        var saved = bench.saveWithoutMetadata(level.registryAccess());
        // The block is gone and comes back from what was saved, as a chunk does.
        level.removeBlockEntity(bench.getBlockPos());
        var restored = (BasicAssemblerBlockEntity) level.getBlockEntity(bench.getBlockPos());
        Levels.load(restored, saved, level.registryAccess());
        helper.assertTrue(restored.working() && restored.made() == 1 && restored.progress(0F) == 0.5F, "The run was lost");
        run(restored, 80 + 160);
        helper.assertTrue(!restored.running() && result(restored).getCount() == 3 && returned(restored, PartSlot.ROTOR.item(1)) == 12,
                "The run did not go on where it was");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void higherTiersNeedTheFinishedWrightBelow(GameTestHelper helper) {
        var bench = bench(helper);
        var player = benchPlayer(helper);
        research(helper, player);
        for (int tier = 2; tier <= 5; tier++) {
            load(bench, tier, 2);
            bench.items().setStackInSlot(BasicAssemblerBlockEntity.WRIGHT, ItemStack.EMPTY);
            helper.assertTrue(!bench.start(player), "Built tier " + tier + " straight from parts");
            var reason = BasicAssemblerBlockEntity.reason(bench.items(), player);
            helper.assertTrue(tier > 3 || reason.key().equals(com.wrights.drone.AssemblyText.NEED_WRIGHT) && reason.count() == tier - 1, "Wrong reason: " + reason);
            for (int below = 1; below < tier - 1; below++) {
                bench.items().setStackInSlot(BasicAssemblerBlockEntity.WRIGHT, WrightItem.tierStack(below));
                helper.assertTrue(!bench.start(player), "Went from tier " + below + " to " + tier);
                reason = BasicAssemblerBlockEntity.reason(bench.items(), player);
                // Above Vector it says that this bench cannot do it, which no wright would change.
                helper.assertTrue(tier > 3 ? reason.key().equals(com.wrights.drone.AssemblyText.ADVANCED)
                        : reason.key().equals(com.wrights.drone.AssemblyText.NEED_WRIGHT) && reason.count() == tier - 1, "Wrong reason for a jump: " + reason);
            }
        }
        // A run begun before this rule stops and costs nothing.
        load(bench, 2, 1);
        bench.items().setStackInSlot(BasicAssemblerBlockEntity.WRIGHT, ItemStack.EMPTY);
        var registries = helper.getLevel().registryAccess();
        var saved = bench.saveWithoutMetadata(registries);
        saved.putInt("Target", 2);
        saved.putInt("Ticks", 400);
        saved.putInt("Progress", 200);
        Levels.load(bench, saved, registries);
        run(bench, 300);
        helper.assertTrue(!bench.running() && result(bench).isEmpty() && partCount(bench, PartSlot.ROTOR) == 4, "An old run built a Ranger from parts");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void craftingGridBuildsNoWright(GameTestHelper helper) {
        for (int tier = 1; tier <= 5; tier++) {
            var rotor = new ItemStack(PartSlot.ROTOR.item(tier));
            var input = CraftingInput.of(3, 3, List.of(rotor, new ItemStack(PartSlot.CORE.item(tier)), rotor, ItemStack.EMPTY,
                    new ItemStack(PartSlot.CHASSIS.item(tier)), ItemStack.EMPTY, rotor, new ItemStack(PartSlot.FABRICATOR.item(tier)), rotor));
            var made = helper.getLevel().getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, input, helper.getLevel());
            helper.assertTrue(made.isEmpty(), "Tier " + tier + " in the grid: " + made);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void upgradeKeepsAllTheWrightCarries(GameTestHelper helper) {
        var bench = bench(helper);
        var player = benchPlayer(helper);
        research(helper, player);
        var wright = WrightItem.stack(Loadout.SCOUT, "Berta", 1);
        var data = new net.minecraft.nbt.CompoundTag();
        data.putInt("energy", 1234);
        wright.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(data));
        for (int tier = 2; tier <= 3; tier++) {
            bench.items().setStackInSlot(BasicAssemblerBlockEntity.WRIGHT, wright);
            load(bench, tier, 1);
            helper.assertTrue(bench.start(player), "Did not start on tier " + tier);
            run(bench, 160);
            wright = bench.items().extractItem(BasicAssemblerBlockEntity.RESULT, 1, false);
            helper.assertTrue(WrightItem.parts(wright).equals(new Loadout(tier, tier, tier, tier)) && "Berta".equals(WrightItem.nameOf(wright)), "Not Berta of tier " + tier);
            helper.assertTrue(Nbt.getInt(wright.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA).copyTag(), "energy") == 1234, "What she carried was lost");
            for (var slot : PartSlot.values()) {
                helper.assertTrue(returned(bench, slot.item(tier - 1)) == slot.perWright(), "Old " + slot + " of tier " + (tier - 1) + " did not come back once");
            }
            for (int i = BasicAssemblerBlockEntity.RETURNED; i < BasicAssemblerBlockEntity.SLOTS; i++) {
                bench.items().setStackInSlot(i, ItemStack.EMPTY);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void oldChassisLoadsAsTheKit(GameTestHelper helper) {
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putString("id", "wrights:chassis_mk2");
        tag.putInt("count", 3);
        var kits = Stacks.parseOptional(helper.getLevel().registryAccess(), tag);
        helper.assertTrue(kits.getCount() == 3 && kits.is(PartSlot.CHASSIS.item(2)), "An old Ranger Chassis did not load");
        var bench = bench(helper);
        var player = benchPlayer(helper);
        research(helper, player);
        load(bench, 2, 1);
        bench.items().setStackInSlot(BasicAssemblerBlockEntity.PARTS + PartSlot.CHASSIS.ordinal(), kits);
        bench.items().setStackInSlot(BasicAssemblerBlockEntity.WRIGHT, WrightItem.tierStack(1));
        helper.assertTrue(bench.start(player), "The bench does not take it as a kit");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void breakingAnUpgradeDropsEverythingOnce(GameTestHelper helper) {
        var bench = bench(helper);
        var player = benchPlayer(helper);
        research(helper, player);
        bench.items().setStackInSlot(BasicAssemblerBlockEntity.WRIGHT, WrightItem.tierStack(1));
        load(bench, 2, 1);
        helper.assertTrue(bench.start(player), "Did not start");
        run(bench, 110);
        helper.assertTrue(bench.upgrading() != null, "Not in the middle of an upgrade");
        helper.runAfterDelay(1, () -> {
            helper.getLevel().destroyBlock(bench.getBlockPos(), true);
            for (var slot : PartSlot.values()) {
                helper.assertItemEntityCountIs(slot.item(2), new BlockPos(1, 1, 1), 3, slot.perWright());
                helper.assertItemEntityCountIs(slot.item(1), new BlockPos(1, 1, 1), 3, 0);
            }
            helper.assertItemEntityCountIs(ModItems.WRIGHT.get(), new BlockPos(1, 1, 1), 3, 1);
            helper.succeed();
        });
    }

    /** Lets the bench work that many ticks at once. */
    private static void run(BasicAssemblerBlockEntity bench, int ticks) {
        for (int i = 0; i < ticks; i++) {
            BasicAssemblerBlockEntity.serverTick(bench.getLevel(), bench.getBlockPos(), bench.getBlockState(), bench);
        }
    }

    private static void research(GameTestHelper helper, ServerPlayer player) {
        for (var node : ResearchNode.values()) {
            ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), node);
        }
    }

    private static ItemStack result(BasicAssemblerBlockEntity bench) {
        return bench.items().getStackInSlot(BasicAssemblerBlockEntity.RESULT);
    }

    private static int returned(BasicAssemblerBlockEntity bench, net.minecraft.world.item.Item part) {
        int count = 0;
        for (int i = BasicAssemblerBlockEntity.RETURNED; i < BasicAssemblerBlockEntity.SLOTS; i++) {
            var stack = bench.items().getStackInSlot(i);
            count += stack.is(part) ? stack.getCount() : 0;
        }
        return count;
    }

    private static BasicAssemblerBlockEntity bench(GameTestHelper helper) {
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        helper.getLevel().setBlockAndUpdate(pos, ModBlocks.BASIC_ASSEMBLER.get().defaultBlockState());
        return (BasicAssemblerBlockEntity) helper.getLevel().getBlockEntity(pos);
    }

    /** A player of its own, so research done in one test does not count in another. */
    private static ServerPlayer benchPlayer(GameTestHelper helper) {
        return FakePlayerFactory.get(helper.getLevel(), new com.mojang.authlib.GameProfile(UUID.randomUUID(), "Assembler"));
    }

    private static void fill(BasicAssemblerBlockEntity bench, int tier) {
        load(bench, tier, 1);
    }

    /** The parts for that many wrights. */
    private static void load(BasicAssemblerBlockEntity bench, int tier, int wrights) {
        for (var slot : PartSlot.values()) {
            bench.items().setStackInSlot(BasicAssemblerBlockEntity.PARTS + slot.ordinal(), new ItemStack(slot.item(tier), wrights * slot.perWright()));
        }
    }

    private static int partCount(BasicAssemblerBlockEntity bench, PartSlot slot) {
        return bench.items().getStackInSlot(BasicAssemblerBlockEntity.PARTS + slot.ordinal()).getCount();
    }

    // ------------------------------------------------------------------ ages of research

    private static ResearchLabBlockEntity lab(GameTestHelper helper, ServerPlayer owner) {
        return lab(helper, owner, ModBlocks.RESEARCH_LAB.get());
    }

    private static ResearchLabBlockEntity lab(GameTestHelper helper, ServerPlayer owner, net.minecraft.world.level.block.Block block) {
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        helper.getLevel().setBlockAndUpdate(pos, block.defaultBlockState());
        var lab = (ResearchLabBlockEntity) helper.getLevel().getBlockEntity(pos);
        lab.assignOwner(owner.getUUID(), "Researcher");
        // Enough for all these tests do. What a lab does without is tested in WrightsGameTestsLabPower.
        lab.power().set(com.wrights.WrightsConfig.labCapacity());
        return lab;
    }

    private static void work(ResearchLabBlockEntity lab, int samples) {
        for (int i = 0; i < samples * com.wrights.WrightsConfig.researchSampleTicks(); i++) {
            ResearchLabBlockEntity.serverTick(lab.getLevel(), lab.getBlockPos(), lab.getBlockState(), lab);
        }
    }

    private static void tick(ResearchLabBlockEntity lab) {
        ResearchLabBlockEntity.serverTick(lab.getLevel(), lab.getBlockPos(), lab.getBlockState(), lab);
    }

    private static ItemStack samples(int age, int count) {
        return new ItemStack(ModItems.sample(age), count);
    }

    /** What the lab tells clients, read back the way they read it. */
    private static com.wrights.block.LabDisplay shown(ResearchLabBlockEntity lab) {
        var tag = lab.getUpdateTag(lab.getLevel().registryAccess());
        var client = new ResearchLabBlockEntity(lab.getBlockPos(), lab.getBlockState());
        client.handleUpdateTag(tag, lab.getLevel().registryAccess());
        return client.shown();
    }

    @GameTest(template = "test_empty")
    public static void crewBlocksCountTowardsTheAge(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = benchPlayer(helper);
        player.getAbilities().instabuild = true;
        var ledger = ResearchLedger.get(level.getServer());
        var target = helper.absolutePos(new BlockPos(1, 1, 1));
        var job = BuildJob.shape(player.getUUID(), UUID.randomUUID(), level.dimension(), target, target.east());
        for (short x = 0; x < 2; x++) {
            var hand = new BuildJob.Hand();
            hand.fit(Loadout.SCOUT);
            var entry = new Schematic.Entry(x, (short) 0, (short) 0, Blocks.GLASS.defaultBlockState(), false);
            CellPlacement.placeOne(level, player, job, target.east(x), entry, true, x == 0 ? null : hand);
            helper.assertTrue(ledger.built(player.getUUID()) == x + 1, "Built " + ledger.built(player.getUUID()));
            helper.assertTrue(ledger.flown(player.getUUID()) == (x == 1), "A full Scout wright counted wrong at block " + x);
        }
        // The same cell again changes nothing in the world and counts for nothing.
        CellPlacement.placeOne(level, player, job, target, new Schematic.Entry((short) 0, (short) 0, (short) 0,
                Blocks.GLASS.defaultBlockState(), false), true, null);
        helper.assertTrue(ledger.built(player.getUUID()) == 2, "A block that was there counted");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aWeakSampleIsKept(GameTestHelper helper) {
        var player = benchPlayer(helper);
        var lab = lab(helper, player);
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        lab.pick(ResearchNode.CORE_RANGER);
        helper.assertTrue(lab.target() == null, "Picked a project of an age not reached");
        ledger.setAge(player.getUUID(), 2);
        lab.pick(ResearchNode.CORE_RANGER);
        lab.samples().insertItem(0, samples(1, 3), false);
        work(lab, 2);
        helper.assertTrue(lab.sampleCount() == 3 && lab.target() == ResearchNode.CORE_RANGER
                && ledger.points(player.getUUID(), ResearchNode.CORE_RANGER, 6) == 0, "A Scout sample was used on a Ranger project");
        lab.samples().setStackInSlot(1, samples(2, 3));
        work(lab, 1);
        helper.assertTrue(lab.sampleCount() == 3 + 2
                && ledger.points(player.getUUID(), ResearchNode.CORE_RANGER, 6) == 1, "A Ranger sample did not work on a Ranger project");
        lab.samples().setStackInSlot(0, ItemStack.EMPTY);
        lab.pick(ResearchNode.MINING);
        work(lab, 1);
        helper.assertTrue(ledger.points(player.getUUID(), ResearchNode.MINING, 4) == 1, "A Ranger sample did not work on a Scout project");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void anOldLabKeepsAProjectOfALaterAge(GameTestHelper helper) {
        var player = benchPlayer(helper);
        var lab = lab(helper, player);
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        ledger.setAge(player.getUUID(), 2);
        lab.pick(ResearchNode.KINETIC);
        lab.toggleQueue(ResearchNode.CORE_RANGER);
        lab.samples().insertItem(4, samples(5, 9), false);
        ledger.setAge(player.getUUID(), 1);
        var saved = lab.saveWithoutMetadata(helper.getLevel().registryAccess());
        Levels.load(lab, saved, helper.getLevel().registryAccess());
        work(lab, 1);
        helper.assertTrue(lab.target() == ResearchNode.KINETIC && lab.queue().equals(List.of(ResearchNode.CORE_RANGER))
                && lab.sampleCount() == 9, "The lab lost what it was saved with");
        lab.toggleQueue(ResearchNode.MINING);
        work(lab, 1);
        helper.assertTrue(lab.target() == ResearchNode.MINING && lab.queue().equals(List.of(ResearchNode.KINETIC, ResearchNode.CORE_RANGER)),
                "A project that can start did not go first: " + lab.target() + lab.queue());
        ledger.setAge(player.getUUID(), 2);
        work(lab, 4);
        helper.assertTrue(ledger.has(player.getUUID(), ResearchNode.MINING) && lab.target() == ResearchNode.KINETIC, "It did not go on once the age came");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aBasicLabDoesOnlyTheFirstTwoAges(GameTestHelper helper) {
        var player = benchPlayer(helper);
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        ledger.setAge(player.getUUID(), 3);
        ledger.finish(player.getUUID(), ResearchNode.CHASSIS_RANGER);
        var lab = lab(helper, player, ModBlocks.BASIC_RESEARCH_LAB.get());
        helper.assertTrue(lab.samples().getSlots() == 2, "It has " + lab.samples().getSlots() + " slots");
        for (int slot = 0; slot < 2; slot++) {
            helper.assertTrue(lab.samples().insertItem(slot, samples(3, 5), false).getCount() == 5, "It took Vector samples");
        }
        lab.samples().insertItem(1, samples(2, 5), false);
        var menu = new com.wrights.menu.ResearchLabMenu(1, player.getInventory(), lab);
        helper.assertTrue(menu.labAge() == 2 && menu.stillValid(player) == new com.wrights.menu.ResearchLabMenu(2, player.getInventory(), lab).stillValid(player), "Wrong lab age");
        menu.clickMenuButton(player, com.wrights.menu.ResearchLabMenu.button(com.wrights.menu.ResearchLabMenu.PICK, ResearchNode.CHASSIS_VECTOR));
        menu.clickMenuButton(player, com.wrights.menu.ResearchLabMenu.button(com.wrights.menu.ResearchLabMenu.QUEUE, ResearchNode.CHASSIS_VECTOR));
        work(lab, 1);
        helper.assertTrue(lab.target() == null && lab.queue().isEmpty() && lab.sampleCount() == 5, "It took a Vector project");
        lab.pick(ResearchNode.CORE_RANGER);
        work(lab, 1);
        helper.assertTrue(ledger.points(player.getUUID(), ResearchNode.CORE_RANGER, 6) == 1 && lab.sampleCount() == 4,
                "It did not work on a Ranger project");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aLaterProjectWaitsInABasicLab(GameTestHelper helper) {
        var player = benchPlayer(helper);
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        ledger.setAge(player.getUUID(), 3);
        ledger.finish(player.getUUID(), ResearchNode.CHASSIS_RANGER);
        ledger.finish(player.getUUID(), ResearchNode.CORE_RANGER);
        var better = lab(helper, player);
        better.pick(ResearchNode.CHASSIS_VECTOR);
        better.toggleQueue(ResearchNode.CORE_VECTOR);
        var lab = lab(helper, player, ModBlocks.BASIC_RESEARCH_LAB.get());
        lab.samples().insertItem(1, samples(2, 5), false);
        work(lab, 2);
        helper.assertTrue(lab.target() == ResearchNode.CHASSIS_VECTOR && lab.queue().equals(List.of(ResearchNode.CORE_VECTOR))
                && lab.sampleCount() == 5 && shown(lab).project() == null, "It did not wait");
        lab.pick(ResearchNode.MINING);
        work(lab, 1);
        helper.assertTrue(lab.target() == ResearchNode.MINING && lab.sampleCount() == 4 && lab.queue().getFirst() == ResearchNode.CHASSIS_VECTOR, "Mining did not go first");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void bothLabsSurviveSaveAndLoadAndDropTheirSamples(GameTestHelper helper) {
        var level = helper.getLevel();
        for (var block : List.of(ModBlocks.BASIC_RESEARCH_LAB.get(), ModBlocks.RESEARCH_LAB.get())) {
            var player = benchPlayer(helper);
            var lab = lab(helper, player, block);
            lab.samples().insertItem(0, samples(1, 7), false);
            lab.pick(ResearchNode.MINING);
            lab.toggleQueue(ResearchNode.SHAPE);
            ResearchLabBlockEntity.serverTick(level, lab.getBlockPos(), lab.getBlockState(), lab);
            helper.assertTrue(lab.samples().getStackInSlot(0).getCount() == 6, "No sample was started");
            var state = lab.getBlockState();
            var loaded = (ResearchLabBlockEntity) net.minecraft.world.level.block.entity.BlockEntity.loadStatic(lab.getBlockPos(), state,
                    lab.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
            helper.assertTrue(loaded != null && loaded.getType() == lab.getType() && loaded.getType().isValid(state) && loaded.ownedBy(player)
                    && loaded.sampleCount() == 7, block + " was not saved whole");
            level.destroyBlock(lab.getBlockPos(), true);
            var dropped = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(lab.getBlockPos()).inflate(2));
            helper.assertTrue(dropped.stream().filter(e -> e.getItem().is(ModItems.sample(1))).mapToInt(e -> e.getItem().getCount()).sum() == 7, "Samples were lost");
            helper.assertTrue(dropped.stream().anyMatch(e -> e.getItem().is(block.asItem())), block + " did not drop itself");
            dropped.forEach(net.minecraft.world.entity.Entity::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theResearchLabIsLockedAndTheBasicOneIsNot(GameTestHelper helper) {
        var player = benchPlayer(helper);
        var better = new ItemStack(ModBlocks.RESEARCH_LAB.get());
        helper.assertTrue(com.wrights.research.ResearchCrafting.lockedFor(player, better, null) == ResearchNode.RESEARCH_LAB, "The Research Lab is not locked");
        helper.assertTrue(com.wrights.research.ResearchCrafting.lockedFor(player, new ItemStack(ModBlocks.BASIC_RESEARCH_LAB.get()), null) == null, "The basic lab is locked");
        ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), ResearchNode.RESEARCH_LAB);
        helper.assertTrue(com.wrights.research.ResearchCrafting.lockedFor(player, better, null) == null, "It is still locked");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void bothLabsTellHowFarTheProjectIs(GameTestHelper helper) {
        for (var block : List.of(ModBlocks.BASIC_RESEARCH_LAB.get(), ModBlocks.RESEARCH_LAB.get())) {
            var lab = lab(helper, benchPlayer(helper), block);
            lab.samples().insertItem(0, samples(1, 9), false);
            lab.pick(ResearchNode.MINING);
            ResearchLabBlockEntity.serverTick(lab.getLevel(), lab.getBlockPos(), lab.getBlockState(), lab);
            helper.assertTrue(shown(lab).tenths() == 0, "It starts at " + shown(lab));
            work(lab, 2);
            helper.assertTrue(shown(lab).project() == ResearchNode.MINING && shown(lab).tenths() == 5, "Two samples of four: " + shown(lab));
            work(lab, 1);
            helper.assertTrue(shown(lab).tenths() == 7, "Three samples of four: " + shown(lab));
            work(lab, 1);
            helper.assertTrue(shown(lab).tenths() == 0 && shown(lab).project() == null, "Done: " + shown(lab));
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void bothLabsCanBeCrafted(GameTestHelper helper) {
        var glass = new ItemStack(Items.GLASS);
        var copper = new ItemStack(Items.COPPER_INGOT);
        var iron = new ItemStack(Items.IRON_INGOT);
        var gold = new ItemStack(Items.GOLD_INGOT);
        var basic = new ItemStack(ModBlocks.BASIC_RESEARCH_LAB.get());
        helper.assertTrue(crafted(helper, glass, glass, glass, copper, new ItemStack(Items.REDSTONE), copper, iron, iron, iron).is(basic.getItem()), "No basic lab");
        helper.assertTrue(crafted(helper, glass, new ItemStack(Items.AMETHYST_SHARD), glass, copper, basic, copper, gold, gold, gold)
                .is(ModBlocks.RESEARCH_LAB.get().asItem()), "No Research Lab");
        helper.succeed();
    }

    private static ItemStack crafted(GameTestHelper helper, ItemStack... grid) {
        var input = net.minecraft.world.item.crafting.CraftingInput.of(3, 3, List.of(grid));
        return helper.getLevel().getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, input, helper.getLevel())
                .map(recipe -> recipe.value().assemble(input, helper.getLevel().registryAccess())).orElse(ItemStack.EMPTY);
    }

    @GameTest(template = "test_empty")
    public static void theVectorAgeNeedsTheResearchLab(GameTestHelper helper) {
        var player = benchPlayer(helper);
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        ledger.setAge(player.getUUID(), 2);
        ResearchNode.ofAge(2).stream().filter(node -> node != ResearchNode.RESEARCH_LAB).forEach(node -> ledger.finish(player.getUUID(), node));
        ledger.placed(player.getUUID(), 1500, 2);
        player.getInventory().add(new ItemStack(PartSlot.CORE.item(2), 1));
        player.getInventory().add(new ItemStack(Items.GOLD_INGOT, 8));
        player.experienceLevel = 15;
        var menu = new com.wrights.menu.ResearchLabMenu(1, player.getInventory(), lab(helper, player, ModBlocks.BASIC_RESEARCH_LAB.get()));
        int click = com.wrights.menu.ResearchLabMenu.openAge(2);
        helper.assertTrue(com.wrights.research.Breakthrough.check(player).missing() == com.wrights.research.Breakthrough.Missing.LAB
                && !menu.clickMenuButton(player, click) && player.experienceLevel == 15, "The Vector age opened without the Research Lab");
        ledger.finish(player.getUUID(), ResearchNode.RESEARCH_LAB);
        helper.assertTrue(menu.clickMenuButton(player, click) && ledger.age(player.getUUID()) == 3, "A basic lab could not open the Vector age");
        helper.succeed();
    }

    /** A player who has done all that the Scout age asks for, one level short of the price. */
    private static ServerPlayer readyForRanger(GameTestHelper helper) {
        var player = benchPlayer(helper);
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        ResearchNode.ofAge(1).forEach(node -> ledger.finish(player.getUUID(), node));
        ledger.placed(player.getUUID(), 500, 1);
        player.getInventory().add(new ItemStack(PartSlot.CORE.item(1), 2));
        player.getInventory().add(new ItemStack(Items.IRON_INGOT, 20));
        player.experienceLevel = 4;
        return player;
    }

    @GameTest(template = "test_empty")
    public static void oneLevelTooFewChangesNothing(GameTestHelper helper) {
        var player = readyForRanger(helper);
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        helper.assertTrue(com.wrights.research.Breakthrough.check(player).missing() == com.wrights.research.Breakthrough.Missing.LEVELS, "Levels are not what is missing");
        helper.assertTrue(!com.wrights.research.Breakthrough.open(player), "Opened an age without the levels");
        helper.assertTrue(ledger.age(player.getUUID()) == 1 && ledger.built(player.getUUID()) == 500 && player.experienceLevel == 4
                && player.getInventory().countItem(Items.IRON_INGOT) == 20 && player.getInventory().countItem(PartSlot.CORE.item(1)) == 2,
                "Something was taken");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void twoClicksPayOnce(GameTestHelper helper) {
        var player = readyForRanger(helper);
        player.experienceLevel = 40;
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        var menu = new com.wrights.menu.ResearchLabMenu(1, player.getInventory(), lab(helper, player));
        int click = com.wrights.menu.ResearchLabMenu.openAge(1);
        helper.assertTrue(menu.clickMenuButton(player, click), "The age did not open");
        helper.assertTrue(!menu.clickMenuButton(player, click), "The second click opened something");
        helper.assertTrue(ledger.age(player.getUUID()) == 2 && ledger.built(player.getUUID()) == 0 && player.experienceLevel == 35
                && player.getInventory().countItem(Items.IRON_INGOT) == 4 && player.getInventory().countItem(PartSlot.CORE.item(1)) == 1,
                "Paid wrong: " + player.experienceLevel + " levels, " + player.getInventory().countItem(Items.IRON_INGOT) + " iron");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void creativeOpensAnAgeForFree(GameTestHelper helper) {
        var player = readyForRanger(helper);
        player.getAbilities().instabuild = true;
        helper.assertTrue(com.wrights.research.Breakthrough.open(player), "Creative could not open the age");
        helper.assertTrue(player.experienceLevel == 4 && player.getInventory().countItem(Items.IRON_INGOT) == 20, "Creative paid");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void someoneElsesLabCannotBeChanged(GameTestHelper helper) {
        var guest = readyForRanger(helper);
        guest.experienceLevel = 40;
        var lab = lab(helper, benchPlayer(helper));
        var menu = new com.wrights.menu.ResearchLabMenu(1, guest.getInventory(), lab);
        for (int action : new int[] {com.wrights.menu.ResearchLabMenu.PICK, com.wrights.menu.ResearchLabMenu.QUEUE}) {
            helper.assertTrue(!menu.clickMenuButton(guest, com.wrights.menu.ResearchLabMenu.button(action, ResearchNode.MINING)), "A guest changed the lab");
        }
        helper.assertTrue(!menu.clickMenuButton(guest, com.wrights.menu.ResearchLabMenu.openAge(1)), "A guest opened an age");
        helper.assertTrue(lab.target() == null && lab.queue().isEmpty() && guest.experienceLevel == 40
                && ResearchLedger.get(helper.getLevel().getServer()).age(guest.getUUID()) == 1, "A guest's click did something");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theLabMenuTellsAgeBlocksAndFlight(GameTestHelper helper) {
        var player = benchPlayer(helper);
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        ledger.setAge(player.getUUID(), 4);
        ledger.placed(player.getUUID(), 123_456_789, 4);
        var menu = new com.wrights.menu.ResearchLabMenu(1, player.getInventory(), lab(helper, player));
        helper.assertTrue(menu.age() == 4 && menu.built() == 123_456_789 && menu.flown(), "Read " + menu.age() + ", " + menu.built());
        for (int i = 0; i < ResearchLabBlockEntity.DATA_COUNT; i++) {
            int value = lab(helper, player).data().get(i);
            helper.assertTrue(value == (short) value, "Number " + i + " does not fit in what is sent: " + value);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theLabShowsWhatItWorksOnAndItsStock(GameTestHelper helper) {
        var player = benchPlayer(helper);
        var lab = lab(helper, player);
        helper.assertTrue(shown(lab).equals(new com.wrights.block.LabDisplay(null, 0, 0, 0)), "An empty lab shows something");
        lab.pick(ResearchNode.MINING);
        helper.assertTrue(shown(lab).project() == null && shown(lab).waiting() == ResearchNode.MINING, "A project without samples counts as running");
        lab.samples().insertItem(1, samples(2, 1), false);
        tick(lab);
        helper.assertTrue(shown(lab).equals(new com.wrights.block.LabDisplay(ResearchNode.MINING, 1, 2, 0)), "One sample: " + shown(lab));
        lab.samples().insertItem(1, samples(2, 4), false);
        helper.assertTrue(shown(lab).equals(new com.wrights.block.LabDisplay(ResearchNode.MINING, 2, 2, 0)), "Five samples: " + shown(lab));
        lab.samples().extractItem(1, 4, false);
        work(lab, 1);
        helper.assertTrue(shown(lab).equals(new com.wrights.block.LabDisplay(null, 0, 0, 0, ResearchNode.MINING)), "The last sample is used up: " + shown(lab));

        lab.toggleQueue(ResearchNode.SOLAR);
        lab.samples().insertItem(0, samples(1, 5), false);
        work(lab, 3);
        tick(lab);
        helper.assertTrue(shown(lab).project() == ResearchNode.SOLAR, "It did not move on to the next project");
        lab.pick(ResearchNode.SOLAR);
        tick(lab);
        helper.assertTrue(shown(lab).project() == null && shown(lab).waiting() == null && shown(lab).samples() == 2, "A stopped lab: " + shown(lab));
        lab.pick(ResearchNode.SHAPE);
        lab.samples().insertItem(0, samples(1, 5), false);
        work(lab, 4);
        helper.assertTrue(shown(lab).project() == null && shown(lab).waiting() == null, "Finished with an empty queue, and still showing something");
        ResearchLedger.get(helper.getLevel().getServer()).setAge(player.getUUID(), 2);
        lab.pick(ResearchNode.KINETIC);
        tick(lab);
        helper.assertTrue(shown(lab).project() == null && shown(lab).samples() == 2, "A sample too weak counts as running");
        helper.succeed();
    }

    /** The menu says how many blocks there are: those on the player, and none of what the player does not have. */
    @GameTest(template = "test_empty")
    public static void theMenuCountsTheBlocksOfThePlayer(GameTestHelper helper) {
        var player = benchPlayer(helper);
        player.getInventory().add(new ItemStack(Items.STONE, 64));
        player.getInventory().add(new ItemStack(Items.STONE, 6));
        int stone = net.minecraft.world.item.Item.getId(Items.STONE);
        int dirt = net.minecraft.world.item.Item.getId(Items.DIRT);
        var stock = com.wrights.network.BlueprintNetwork.stock(player, new com.wrights.network.BlueprintPayloads.StockRequest(List.of(stone, dirt), ""));
        helper.assertTrue(stock.lines().size() == 2 && stock.lines().get(0).itemId() == stone && stock.lines().get(0).count() == 70
                && stock.lines().get(1).count() == 0, "Counted " + stock.lines());
        helper.assertTrue(player.getInventory().countItem(Items.STONE) == 70, "Counting took blocks");
        helper.succeed();
    }
}
