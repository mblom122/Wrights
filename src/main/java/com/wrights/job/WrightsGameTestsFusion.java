package com.wrights.job;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.OreScan;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightportPlaces;
import com.wrights.energy.EnergyBars;
import com.wrights.energy.FusionCore;
import com.wrights.energy.FusionCore.State;
import com.wrights.energy.PortEnergy;
import com.wrights.energy.PortGenerators;
import com.wrights.item.ModItems;
import com.wrights.item.PortItems;
import com.wrights.job.JobManager.PlaceResult;
import com.wrights.menu.PersonalHangarMenu;
import com.wrights.menu.WrightportMenu;
import com.wrights.platform.Entities;
import com.wrights.platform.Ids;
import com.wrights.platform.Stacks;
import com.wrights.research.ResearchCrafting;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.Schematic;

/** The Fusion Core: starting it, free work, taking it out, saving, and what it must not do. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsFusion {
    private static final BlockPos AT = new BlockPos(1, 1, 1);

    private WrightsGameTestsFusion() {
    }

    private static ServerPlayer player(GameTestHelper helper, ResearchNode... done) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Fusion"));
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Entities.put(player, helper.absoluteVec(AT.getCenter().add(0, 1.5, 0)));
        for (ResearchNode node : done) {
            ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), node);
        }
        return player;
    }

    /** A player who has researched the core and carries a port with one wright in the first hotbar slot. */
    private static ServerPlayer carrier(GameTestHelper helper, boolean core, int energy) {
        ServerPlayer player = player(helper, ResearchNode.FUSION_CORE);
        ItemStack port = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
        player.getInventory().setItem(0, port);
        WrightportPlaces.write(player, WrightportPlaces.MAIN, 0, Swarm.EMPTY.addUnit(Loadout.SCOUT, "Test"));
        if (core) {
            fit(port, 0, ModItems.FUSION_CORE_MODULE.get());
        }
        PortEnergy.writeItem(port, energy);
        return player;
    }

    private static int start(ServerPlayer player) {
        return FusionCore.startsAt(PortEnergy.itemCapacity(port(player)));
    }

    private static ItemStack port(ServerPlayer player) {
        return player.getInventory().getItem(0);
    }

    private static void fit(ItemStack port, int slot, Item module) {
        NonNullList<ItemStack> items = PortItems.read(port);
        items.set(slot, module == null ? ItemStack.EMPTY : new ItemStack(module));
        PortItems.write(port, items);
    }

    /** Started, then emptied. */
    private static ServerPlayer lit(GameTestHelper helper) {
        ServerPlayer player = carrier(helper, true, 0);
        PortEnergy.writeItem(port(player), PortEnergy.itemCapacity(port(player)));
        PortEnergy.writeItem(port(player), 0);
        return player;
    }

    private static void is(GameTestHelper helper, ItemStack port, State expected, String when) {
        helper.assertTrue(FusionCore.state(port) == expected, when + ": expected " + expected + ", got " + FusionCore.state(port));
    }

    private static BuildJob crewed(ServerPlayer player, BuildJob job) {
        job.setCrew(List.of(1), 1, 1, 1);
        job.setCrewUnits(List.of(Swarm.from(port(player)).units().getFirst().id()));
        return job;
    }

    private static BuildJob paste(GameTestHelper helper, ServerPlayer player, BlockPos pos) {
        return crewed(player, BuildJob.paste(player.getUUID(), UUID.randomUUID(), helper.getLevel().dimension(), pos, UUID.randomUUID(), 1));
    }

    private static PlaceResult act(GameTestHelper helper, ServerPlayer player, BuildJob job, BlockPos pos, Block block) {
        var entry = new Schematic.Entry((short) 0, (short) 0, (short) 0, block.defaultBlockState(), false);
        return CellPlacement.actOne(helper.getLevel(), player, job, pos, entry, true, job.hands().getFirst());
    }

    private static PlaceResult place(GameTestHelper helper, ServerPlayer player) {
        BlockPos pos = helper.absolutePos(AT);
        helper.getLevel().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        player.getInventory().setItem(5, new ItemStack(Items.GLASS, 8));
        return act(helper, player, paste(helper, player, pos), pos, Blocks.GLASS);
    }

    private static PlaceResult dig(GameTestHelper helper, ServerPlayer player, boolean voiding, ItemStack tool) {
        BlockPos pos = helper.absolutePos(AT);
        helper.getLevel().setBlockAndUpdate(pos, Blocks.COAL_ORE.defaultBlockState());
        BuildJob job = paste(helper, player, pos);
        job.setMining(true);
        job.setMineVoid(voiding);
        job.setMineTool(tool);
        return act(helper, player, job, pos, Blocks.COAL_ORE);
    }

    private static ItemStack tool(GameTestHelper helper, net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment> key, int level) {
        ItemStack tool = new ItemStack(Items.DIAMOND_PICKAXE);
        HolderLookup.RegistryLookup<net.minecraft.world.item.enchantment.Enchantment> all = helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        tool.enchant(all.getOrThrow(key), level);
        return tool;
    }

    // ------------------------------------------------------------------ starting

    @GameTest(template = "test_empty")
    public static void aPortWithTooLittlePaysTheNormalPrice(GameTestHelper helper) {
        ServerPlayer player = carrier(helper, true, 0);
        int before = start(player) - 1;
        PortEnergy.writeItem(port(player), before);
        is(helper, port(player), State.WAITING, "One FE short");
        helper.assertTrue(place(helper, player) == PlaceResult.DONE, "It did not place");
        int waiting = before - PortEnergy.itemStored(port(player));
        ServerPlayer other = carrier(helper, false, before);
        place(helper, other);
        int without = before - PortEnergy.itemStored(port(other));
        helper.assertTrue(waiting > 0 && waiting == without, "A waiting core cost " + waiting + ", no core " + without);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void enoughChargeStartsItAndIsKept(GameTestHelper helper) {
        ServerPlayer player = carrier(helper, true, 0);
        ItemStack port = port(player);
        int start = start(player);
        helper.assertTrue(start == 50_000 && start < PortEnergy.itemCapacity(port), "It starts at " + start);
        var storage = port.getCapability(Capabilities.EnergyStorage.ITEM);
        PortEnergy.writeItem(port, start - 100);
        helper.assertTrue(storage.receiveEnergy(100, true) == 100, "It took no charge");
        is(helper, port, State.WAITING, "After a trial charge");
        storage.receiveEnergy(100, false);
        is(helper, port, State.RUNNING, "Charged by a cable or charger");
        helper.assertTrue(PortEnergy.itemStored(port) == start, "Starting used energy");
        PortEnergy.writeItem(port, 0);
        is(helper, port, State.RUNNING, "Emptied afterwards");
        helper.assertTrue(PortEnergy.itemBars(port) == EnergyBars.BARS && PortEnergy.itemStored(port) == 0, "The bars should be full, the store empty");

        ServerPlayer charged = carrier(helper, false, start);
        fit(port(charged), 1, ModItems.FUSION_CORE_MODULE.get());
        is(helper, port(charged), State.RUNNING, "Put in a port that already held enough");
        helper.assertTrue(FusionCore.startsAt(20_000) == 20_000, "A small port could never start it");
        helper.succeed();
    }

    // ------------------------------------------------------------------ free work

    @GameTest(template = "test_empty")
    public static void everyKindOfWorkIsFreeWithAnEmptyPort(GameTestHelper helper) {
        ServerPlayer with = lit(helper);
        ServerPlayer without = carrier(helper, false, 0);
        for (ServerPlayer player : List.of(with, without)) {
            boolean free = player == with;
            var expected = free ? PlaceResult.DONE : PlaceResult.ENERGY;
            helper.assertTrue(place(helper, player) == expected, "Placing, core " + free);
            helper.assertTrue(helper.getBlockState(AT).is(Blocks.GLASS) == free, "The glass, core " + free);
            helper.assertTrue(dig(helper, player, false, ItemStack.EMPTY) == expected, "Digging, core " + free);
            helper.assertTrue(dig(helper, player, true, ItemStack.EMPTY) == expected, "Voiding, core " + free);
            helper.assertTrue(dig(helper, player, false, tool(helper, Enchantments.SILK_TOUCH, 1)) == expected, "Silk Touch, core " + free);
            helper.assertTrue(dig(helper, player, false, tool(helper, Enchantments.FORTUNE, 3)) == expected, "Fortune, core " + free);
            helper.assertTrue(helper.getBlockState(AT).isAir() == free, "The ore, core " + free);
            helper.assertTrue((OreScan.cost(player) == 0) == free, "A scan costs " + OreScan.cost(player) + ", core " + free);
            BuildJob job = paste(helper, player, helper.absolutePos(AT));
            for (int base : new int[] {1, 75, 1_000_000}) {
                helper.assertTrue((PortEnergy.costFor(player, job, job.hands().getFirst(), base) == 0) == free, "Price " + base + ", core " + free);
                helper.assertTrue(PortEnergy.canFund(helper.getLevel(), player, job, base) == free, "Can pay " + base + ", core " + free);
            }
            helper.assertTrue(PortEnergy.itemStored(port(player)) == 0, "The port holds " + PortEnergy.itemStored(port(player)));
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void exchangingAndReplacingAreFree(GameTestHelper helper) {
        ServerPlayer player = lit(helper);
        BlockPos pos = helper.absolutePos(AT);
        BuildJob replace = paste(helper, player, pos);
        var registries = helper.getLevel().registryAccess();
        var saved = BuildJob.shape(player.getUUID(), UUID.randomUUID(), helper.getLevel().dimension(), pos, pos).save(registries);
        saved.putBoolean("exchange", true);
        BuildJob exchange = crewed(player, BuildJob.load(saved, Ids.lookup(BuiltInRegistries.BLOCK), registries));
        helper.assertTrue(exchange.exchangeJob(), "Not an exchange");
        for (BuildJob job : List.of(replace, exchange)) {
            int base = WrightsConfig.energyCost(job, true, false);
            helper.assertTrue(base > 0, "This work has no price to take away");
            helper.assertTrue(PortEnergy.costFor(player, job, job.hands().getFirst(), base) == 0, "It costs energy, exchange " + job.exchangeJob());
        }
        helper.succeed();
    }

    /** Only the wrights that live in the port with the core. */
    @GameTest(template = "test_empty")
    public static void otherWrightsStillPay(GameTestHelper helper) {
        ServerPlayer player = lit(helper);
        BuildJob job = paste(helper, player, helper.absolutePos(AT));
        BuildJob.Hand hand = job.hands().getFirst();
        job.setCrewUnits(List.of(UUID.randomUUID()));
        helper.assertTrue(PortEnergy.costFor(player, job, hand, 75) > 0, "A wright from another port worked for free");
        job = paste(helper, player, helper.absolutePos(AT));
        hand = job.hands().getFirst();
        helper.assertTrue(PortEnergy.costFor(player, job, hand, 75) == 0, "Its own wright paid");
        hand.homePort = helper.absolutePos(AT);
        helper.assertTrue(PortEnergy.costFor(player, job, hand, 75) > 0, "A wright from a placed port worked for free");
        helper.succeed();
    }

    // ------------------------------------------------------------------ taking it out, saving

    @GameTest(template = "test_empty")
    public static void takingItOutStopsIt(GameTestHelper helper) {
        ServerPlayer player = lit(helper);
        var menu = new PersonalHangarMenu(1, player.getInventory(), WrightportPlaces.MAIN, 0);
        player.containerMenu = menu;
        PortItems.click(player, WrightportPlaces.MAIN, 0, 0, 0, false);
        helper.assertTrue(menu.getCarried().is(ModItems.FUSION_CORE_MODULE.get()), "The core did not come out");
        is(helper, port(player), State.NONE, "Taken out");
        helper.assertTrue(dig(helper, player, false, ItemStack.EMPTY) == PlaceResult.ENERGY, "Work was still free");
        PortItems.click(player, WrightportPlaces.MAIN, 0, 0, 0, false);
        is(helper, port(player), State.WAITING, "Put back");
        PortEnergy.writeItem(port(player), start(player));
        is(helper, port(player), State.RUNNING, "Charged once more");
        PortEnergy.writeItem(port(player), 0);
        // One core swapped for another in a single click is a new core.
        menu.setCarried(new ItemStack(ModItems.FUSION_CORE_MODULE.get()));
        PortItems.click(player, WrightportPlaces.MAIN, 0, 0, 0, false);
        is(helper, port(player), State.WAITING, "Swapped for another core");
        player.containerMenu = player.inventoryMenu;
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void onlyOneGoesInAPort(GameTestHelper helper) {
        ServerPlayer player = carrier(helper, true, 0);
        ItemStack more = new ItemStack(ModItems.FUSION_CORE_MODULE.get(), 3);
        helper.assertTrue(!PortItems.quickFit(player, WrightportPlaces.MAIN, 0, more) && more.getCount() == 3, "A second core went in");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void itStaysStartedWhenSavedMovedAndDropped(GameTestHelper helper) {
        ServerPlayer player = lit(helper);
        var registries = helper.getLevel().registryAccess();
        ItemStack loaded = Stacks.parseOptional(registries, (net.minecraft.nbt.CompoundTag) Stacks.save(port(player), registries));
        is(helper, loaded, State.RUNNING, "Saved and loaded");
        player.getInventory().setItem(20, port(player));
        player.getInventory().setItem(0, ItemStack.EMPTY);
        helper.assertTrue(FusionCore.pays(player), "It stopped in the bag");
        ItemEntity dropped = player.drop(player.getInventory().removeItemNoUpdate(20), true, false);
        helper.assertTrue(!FusionCore.pays(player), "It works while it lies on the ground");
        is(helper, dropped.getItem(), State.RUNNING, "On the ground");
        dropped.discard();
        helper.succeed();
    }

    // ------------------------------------------------------------------ what it must not do

    @GameTest(template = "test_empty")
    public static void itMakesNoEnergy(GameTestHelper helper) {
        ServerPlayer player = lit(helper);
        ItemStack battery = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
        player.getInventory().setItem(3, battery);
        var storage = port(player).getCapability(Capabilities.EnergyStorage.ITEM);
        helper.assertTrue(storage.extractEnergy(1_000, false) == 0, "An empty port gave energy away");
        for (int i = 0; i < 60; i++) {
            player.tickCount++;
            PortGenerators.onPlayerTick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(player));
            PortEnergy.fillPersonalPortsFromCarried(player);
        }
        helper.assertTrue(PortEnergy.itemStored(port(player)) == 0 && PortEnergy.itemStored(battery) == 0, "Energy came from nowhere");
        helper.assertTrue(!PortEnergy.spend(player, 1), "Something else was paid with energy the port does not have");
        BuildJob job = paste(helper, player, helper.absolutePos(AT));
        PortEnergy.refund(helper.getLevel(), player, job.hands().getFirst(), PortEnergy.costFor(player, job, job.hands().getFirst(), 75));
        helper.assertTrue(PortEnergy.itemStored(port(player)) == 0, "Undoing free work paid energy back");
        helper.succeed();
    }

    // ------------------------------------------------------------------ setting, placed port, research

    @GameTest(template = "test_empty", batch = "fusion_config")
    public static void theServerCanTurnItOff(GameTestHelper helper) {
        ServerPlayer player = lit(helper);
        WrightsConfig.FUSION_CORE.set(false);
        try {
            is(helper, port(player), State.OFF, "Turned off");
            helper.assertTrue(dig(helper, player, false, ItemStack.EMPTY) == PlaceResult.ENERGY, "Work was still free");
            ServerPlayer other = carrier(helper, true, 0);
            PortEnergy.writeItem(port(other), PortEnergy.itemCapacity(port(other)));
            is(helper, port(other), State.OFF, "Filled while turned off");
            var lines = new java.util.ArrayList<net.minecraft.network.chat.Component>();
            new ItemStack(ModItems.FUSION_CORE_MODULE.get()).getItem().appendHoverText(ItemStack.EMPTY, Item.TooltipContext.EMPTY, lines,
                    net.minecraft.world.item.TooltipFlag.NORMAL);
            helper.assertTrue(lines.contains(FusionCore.line(State.OFF, 0)), "The tooltip does not say it is turned off");
        } finally {
            WrightsConfig.FUSION_CORE.set(true);
        }
        is(helper, port(player), State.RUNNING, "Turned on again");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aPlacedPortRefusesIt(GameTestHelper helper) {
        ServerPlayer player = player(helper, ResearchNode.FUSION_CORE, ResearchNode.SOLAR);
        BlockPos at = helper.absolutePos(AT);
        helper.getLevel().setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        var block = (WrightportBlockEntity) helper.getLevel().getBlockEntity(at);
        block.assignOwner(player.getUUID(), "Owner");
        var menu = (WrightportMenu) block.createMenu(1, player.getInventory(), player);
        var slot = menu.getSlot(WrightportMenu.MODULE_START);
        helper.assertTrue(slot.mayPlace(new ItemStack(ModItems.SOLAR_MODULE.get())), "A Solar Module should fit");
        helper.assertTrue(!slot.mayPlace(new ItemStack(ModItems.FUSION_CORE_MODULE.get())), "The core went in a placed port");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void itNeedsItsProject(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        ItemStack port = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
        player.getInventory().setItem(0, port);
        ItemStack core = new ItemStack(ModItems.FUSION_CORE_MODULE.get());
        helper.assertTrue(!PortItems.quickFit(player, WrightportPlaces.MAIN, 0, core), "It went in without research");
        // Someone else's port with a core that runs.
        fit(port, 0, ModItems.FUSION_CORE_MODULE.get());
        PortEnergy.writeItem(port, PortEnergy.itemCapacity(port));
        helper.assertTrue(FusionCore.running(port) && !FusionCore.pays(player), "It works for a player without the project");
        ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), ResearchNode.FUSION_CORE);
        helper.assertTrue(FusionCore.pays(player), "It does not work after the project");
        helper.assertTrue(ResearchCrafting.nodeFor(core) == ResearchNode.FUSION_CORE, "The recipe is not locked behind the project");
        helper.assertTrue(ResearchNode.FUSION_CORE.samples(1) == 64 && ResearchNode.FUSION_CORE.age() == 5
                && ResearchNode.FUSION_CORE.needs().equals(List.of(ResearchNode.SOLAR, ResearchNode.KINETIC, ResearchNode.ENERGY_UPGRADE_3,
                        ResearchNode.CORE_APEX)), "The project changed");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theAdvancedAssemblerMakesIt(GameTestHelper helper) {
        var recipe = com.wrights.recipe.AssemblerRecipe.making(com.wrights.recipe.AssemblerRecipe.all(helper.getLevel()), ModItems.FUSION_CORE_MODULE.get());
        helper.assertTrue(recipe != null && recipe.tier() == 5 && recipe.makes().getCount() == 1, "The Build tab does not have the Fusion Core");
        helper.assertTrue(recipe.needs().equals(java.util.Map.of(ModItems.SOLAR_MODULE.get(), 1, ModItems.FUEL_MODULE.get(), 1, ModItems.KINETIC_MODULE.get(), 1,
                com.wrights.drone.PartSlot.CORE.item(5), 1, ModItems.RESONANCE_CRYSTAL.get(), 4, ModItems.LIFT_COIL.get(), 4,
                ModItems.PLATINGS.get(4).get(), 4, Items.NETHER_STAR, 1)), "The ingredients changed: " + recipe.needs());
        helper.assertTrue(ResearchCrafting.missing(ModItems.FUSION_CORE_MODULE.get(), node -> false) == ResearchNode.FUSION_CORE
                && ResearchCrafting.missing(ModItems.FUSION_CORE_MODULE.get(), node -> node == ResearchNode.FUSION_CORE) == null, "It is not locked behind its project");
        helper.succeed();
    }
}
