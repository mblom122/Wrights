package com.wrights.job;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.block.WrightportBlock;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.energy.BlockPortGenerators;
import com.wrights.item.ModItems;
import com.wrights.item.PortItems;
import com.wrights.menu.CoalGeneratorMenu;
import com.wrights.platform.Levels;
import com.wrights.power.CableNets;
import com.wrights.power.CoalGeneratorBlock;
import com.wrights.power.CoalGeneratorBlockEntity;
import com.wrights.power.CoalGeneratorBlockEntity.State;
import com.wrights.power.EnergyCableBlock;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

/** The Coal Generator and the Energy Cable: burning, sharing, cable runs, research, and that no power is made or lost on the way. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsPower {
    private static final BlockPos WEST = new BlockPos(0, 1, 1);
    private static final BlockPos AT = new BlockPos(1, 1, 1);
    private static final BlockPos EAST = new BlockPos(2, 1, 1);
    private static final BlockPos SOUTH = new BlockPos(1, 1, 2);
    /** What a stick gives without research: 100 ticks of the 1600 of a coal. */
    private static final int STICK = 4_000;

    private WrightsGameTestsPower() {
    }

    private static ServerPlayer player(GameTestHelper helper, ResearchNode... done) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Power"));
        for (ResearchNode node : done) {
            ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), node);
        }
        return player;
    }

    private static CoalGeneratorBlockEntity generator(GameTestHelper helper, BlockPos at, ServerPlayer owner) {
        helper.setBlock(at, ModBlocks.COAL_GENERATOR.get());
        CoalGeneratorBlockEntity generator = WrightsGameTestsHelp.blockEntity(helper, at);
        generator.claim(owner);
        return generator;
    }

    private static CoalGeneratorBlockEntity generator(GameTestHelper helper, BlockPos at) {
        return generator(helper, at, player(helper));
    }

    /** A machine that takes power and uses none while it has nothing to work on. */
    private static ResearchLabBlockEntity lab(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, ModBlocks.RESEARCH_LAB.get());
        return WrightsGameTestsHelp.blockEntity(helper, at);
    }

    private static WrightportBlockEntity port(GameTestHelper helper, BlockPos lower, UUID owner) {
        var pos = helper.absolutePos(lower);
        var state = ModBlocks.WRIGHTPORT.get().defaultBlockState();
        helper.getLevel().setBlockAndUpdate(pos, state);
        helper.getLevel().setBlockAndUpdate(pos.above(), state.setValue(WrightportBlock.HALF, DoubleBlockHalf.UPPER));
        var port = (WrightportBlockEntity) helper.getLevel().getBlockEntity(pos);
        port.assignOwner(owner, "Power");
        port.energyStorage().loadAmount(0);
        return port;
    }

    /** A cable put down as a player would, with its arms out to what is there. */
    private static void cable(GameTestHelper helper, BlockPos at) {
        var pos = helper.absolutePos(at);
        helper.getLevel().setBlockAndUpdate(pos, Block.updateFromNeighbourShapes(ModBlocks.ENERGY_CABLE.get().defaultBlockState(), helper.getLevel(), pos));
    }

    private static boolean powered(GameTestHelper helper, BlockPos at) {
        return helper.getBlockState(at).getValue(EnergyCableBlock.POWERED);
    }

    private static void tick(CoalGeneratorBlockEntity generator) {
        CoalGeneratorBlockEntity.serverTick(generator.getLevel(), generator.getBlockPos(), generator.getBlockState(), generator);
    }

    private static void tick(CoalGeneratorBlockEntity generator, int ticks) {
        for (int i = 0; i < ticks; i++) {
            tick(generator);
        }
    }

    private static int stored(CoalGeneratorBlockEntity generator) {
        return generator.buffer().getEnergyStored();
    }

    private static int fuel(CoalGeneratorBlockEntity generator) {
        return generator.fuel().getStackInSlot(0).getCount();
    }

    private static boolean lit(CoalGeneratorBlockEntity generator) {
        return generator.getBlockState().getValue(CoalGeneratorBlock.LIT);
    }

    // ------------------------------------------------------------------ burning

    @GameTest(template = "test_empty")
    public static void oneCoalBurnsToItsFullWorthAtTheStandardRate(GameTestHelper helper) {
        var generator = generator(helper, AT);
        helper.assertTrue(generator.state() == State.NO_FUEL && !lit(generator), "A new one is " + generator.state());
        generator.fuel().setStackInSlot(0, new ItemStack(Items.COAL));
        tick(generator);
        helper.assertTrue(stored(generator) == 40 && fuel(generator) == 0 && generator.burnLeft() == 64_000 - 40, "The first tick made " + stored(generator));
        helper.assertTrue(generator.state() == State.BURNING && lit(generator), "While it burns it is " + generator.state() + ", lit " + lit(generator));
        helper.assertTrue(generator.getBlockState().getLightEmission(helper.getLevel(), generator.getBlockPos()) == 13, "It gives no light");
        tick(generator, 1599);
        helper.assertTrue(stored(generator) == 64_000 && generator.burnLeft() == 0, "One coal made " + stored(generator));
        tick(generator);
        helper.assertTrue(stored(generator) == 64_000 && generator.state() == State.NO_FUEL, "Without fuel it made power: " + stored(generator));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void otherFuelsGiveByTheirBurnTime(GameTestHelper helper) {
        var generator = generator(helper, AT);
        generator.fuel().setStackInSlot(0, new ItemStack(Items.STICK));
        tick(generator, 150);
        helper.assertTrue(stored(generator) == STICK, "A stick made " + stored(generator));
        generator.fuel().setStackInSlot(0, new ItemStack(Items.COAL_BLOCK));
        tick(generator);
        helper.assertTrue(generator.burnLeft() == 640_000 - 40, "A block of coal holds " + generator.burnLeft());
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aFullOneWaitsAndBurnsNothing(GameTestHelper helper) {
        var generator = generator(helper, AT);
        int capacity = WrightsConfig.coalGeneratorCapacity();
        generator.buffer().set(capacity - 20);
        generator.fuel().setStackInSlot(0, new ItemStack(Items.COAL, 2));
        tick(generator);
        helper.assertTrue(stored(generator) == capacity && fuel(generator) == 1 && generator.burnLeft() == 64_000 - 20, "With room for 20 it holds " + stored(generator) + " and " + generator.burnLeft());
        tick(generator, 50);
        helper.assertTrue(stored(generator) == capacity && fuel(generator) == 1 && generator.burnLeft() == 64_000 - 20, "A full one burnt on: " + generator.burnLeft());
        helper.assertTrue(generator.state() == State.FULL, "A full one is " + generator.state());
        generator.buffer().set(0);
        tick(generator);
        helper.assertTrue(stored(generator) == 40 && generator.state() == State.BURNING, "With room again it made " + stored(generator));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theFireGoesDarkWhenItStopsAndLightsAgain(GameTestHelper helper) {
        var generator = generator(helper, AT);
        generator.fuel().setStackInSlot(0, new ItemStack(Items.COAL, 2));
        helper.runAtTickTime(3, () -> {
            helper.assertTrue(lit(generator), "It burns and is dark");
            generator.buffer().set(WrightsConfig.coalGeneratorCapacity());
        });
        int[] left = new int[1];
        helper.runAtTickTime(20, () -> {
            helper.assertTrue(!lit(generator) && generator.state() == State.FULL, "Full, and it still glows: " + generator.state());
            helper.assertTrue(helper.getBlockState(AT).getLightEmission(helper.getLevel(), helper.absolutePos(AT)) == 0, "A dark one gives light");
            left[0] = generator.burnLeft();
        });
        helper.runAtTickTime(30, () -> {
            helper.assertTrue(generator.burnLeft() == left[0] && fuel(generator) == 1, "It burnt while it waited");
            generator.buffer().set(0);
        });
        helper.runAtTickTime(33, () -> {
            helper.assertTrue(lit(generator) && generator.state() == State.BURNING, "With room again it stays dark");
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty")
    public static void aLavaBucketLeavesItsBucket(GameTestHelper helper) {
        var generator = generator(helper, AT);
        generator.fuel().setStackInSlot(0, new ItemStack(Items.LAVA_BUCKET));
        tick(generator);
        helper.assertTrue(generator.fuel().getStackInSlot(0).is(Items.BUCKET) && generator.burnLeft() == 800_000 - 40, "Lava left " + generator.fuel().getStackInSlot(0));
        helper.assertTrue(generator.pipes().extractItem(0, 1, false).is(Items.BUCKET) && fuel(generator) == 0, "A pipe cannot take the bucket");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void pipesPutInFuelAndTakeOutOnlyWhatIsLeft(GameTestHelper helper) {
        for (Direction side : Direction.values()) {
            var generator = generator(helper, AT);
            generator.fuel().setStackInSlot(0, ItemStack.EMPTY);
            var pipe = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(AT), side);
            helper.assertTrue(pipe != null, "No way in at " + side);
            helper.assertTrue(ItemHandlerHelper.insertItem(pipe, new ItemStack(Items.COBBLESTONE), false).getCount() == 1, side + " took a stone");
            helper.assertTrue(ItemHandlerHelper.insertItem(pipe, new ItemStack(Items.COAL, 3), false).isEmpty() && fuel(generator) == 3, side + " refused coal");
            helper.assertTrue(pipe.extractItem(0, 64, false).isEmpty() && fuel(generator) == 3, side + " gave the fuel back");
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void hoppersFeedItAndTakeTheBucket(GameTestHelper helper) {
        BlockPos middle = AT.above();
        helper.setBlock(AT, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        var generator = generator(helper, middle);
        helper.setBlock(middle.above(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        HopperBlockEntity in = WrightsGameTestsHelp.blockEntity(helper, middle.above());
        in.setItem(0, new ItemStack(Items.LAVA_BUCKET));
        HopperBlockEntity under = WrightsGameTestsHelp.blockEntity(helper, AT);
        helper.succeedWhen(() -> {
            helper.assertTrue(in.isEmpty(), "The hopper above keeps its lava");
            helper.assertTrue(under.getItem(0).is(Items.BUCKET), "The hopper under it has " + under.getItem(0));
            helper.assertTrue(generator.burnLeft() > 0 && lit(generator), "It does not burn by itself");
        });
    }

    @GameTest(template = "test_empty")
    public static void theWindowShowsItAndShiftClickFuelsIt(GameTestHelper helper) {
        var player = player(helper, ResearchNode.HOTTER_BURN_1);
        var generator = generator(helper, AT, player);
        var menu = new CoalGeneratorMenu(1, player.getInventory(), generator);
        for (int energy : new int[] {0, 999, 32_767, 32_768, 65_536, 100_000}) {
            generator.buffer().set(energy);
            helper.assertTrue(menu.energy() == energy, "Shows " + menu.energy() + " and not " + energy);
        }
        generator.buffer().set(0);
        player.getInventory().setItem(9, new ItemStack(Items.COAL, 5));
        player.getInventory().setItem(10, new ItemStack(Items.COBBLESTONE, 5));
        menu.quickMoveStack(player, CoalGeneratorMenu.PLAYER_INV_START);
        menu.quickMoveStack(player, CoalGeneratorMenu.PLAYER_INV_START + 1);
        helper.assertTrue(fuel(generator) == 5 && player.getInventory().countItem(Items.COBBLESTONE) == 5, "Shift-click put in " + generator.fuel().getStackInSlot(0));
        tick(generator);
        helper.assertTrue(menu.level() == 1 && menu.state() == State.BURNING && menu.burn() > 0.99F, "It shows level " + menu.level() + ", " + menu.state() + ", " + menu.burn());
        menu.quickMoveStack(player, 0);
        helper.assertTrue(fuel(generator) == 0 && player.getInventory().countItem(Items.COAL) == 4, "Shift-click out lost coal");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void everythingIsSaved(GameTestHelper helper) {
        var generator = generator(helper, AT);
        generator.fuel().setStackInSlot(0, new ItemStack(Items.COAL, 7));
        tick(generator, 100);
        var registries = helper.getLevel().registryAccess();
        var back = new CoalGeneratorBlockEntity(generator.getBlockPos(), generator.getBlockState());
        back.setLevel(helper.getLevel());
        Levels.load(back, generator.saveWithoutMetadata(registries), registries);
        helper.assertTrue(stored(back) == 4_000 && back.burnLeft() == 60_000 && fuel(back) == 6 && generator.owner().equals(back.owner()),
                "Loaded " + stored(back) + " FE, " + back.burnLeft() + " to burn and " + fuel(back) + " coal");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aBrokenOneDropsItsFuelAndItself(GameTestHelper helper) {
        var generator = generator(helper, AT);
        generator.fuel().setStackInSlot(0, new ItemStack(Items.COAL, 5));
        var pos = helper.absolutePos(AT);
        BlockState state = generator.getBlockState();
        var drops = Block.getDrops(state, helper.getLevel(), pos, generator, null, new ItemStack(Items.IRON_PICKAXE));
        helper.assertTrue(drops.size() == 1 && drops.getFirst().is(ModBlocks.COAL_GENERATOR.get().asItem()), "Dropped " + drops);
        helper.assertTrue(state.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE), "A pickaxe is no help");
        helper.setBlock(AT, Blocks.AIR);
        int coal = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2.0), item -> item.getItem().is(Items.COAL)).stream().mapToInt(item -> item.getItem().getCount()).sum();
        helper.assertTrue(coal == 5, "Dropped " + coal + " coal");
        var cable = ModBlocks.ENERGY_CABLE.get().defaultBlockState();
        var cableDrops = Block.getDrops(cable, helper.getLevel(), pos, null, null, new ItemStack(Items.IRON_PICKAXE));
        helper.assertTrue(cableDrops.size() == 1 && cableDrops.getFirst().is(ModBlocks.ENERGY_CABLE.get().asItem()), "A cable dropped " + cableDrops);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void energySwitchedOffInTheConfigStopsIt(GameTestHelper helper) {
        var generator = generator(helper, AT);
        generator.fuel().setStackInSlot(0, new ItemStack(Items.COAL, 2));
        WrightsConfig.ENERGY.set(false);
        try {
            tick(generator, 5);
            helper.assertTrue(generator.state() == State.OFF && fuel(generator) == 2 && stored(generator) == 0, "Switched off it is " + generator.state());
        } finally {
            WrightsConfig.ENERGY.set(true);
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ sharing

    @GameTest(template = "test_empty")
    public static void itFillsAPortAndAMachineBesideItInEqualShares(GameTestHelper helper) {
        var owner = player(helper);
        var generator = generator(helper, AT, owner);
        var port = port(helper, WEST, owner.getUUID());
        var lab = lab(helper, EAST);
        generator.buffer().set(1_000);
        tick(generator);
        helper.assertTrue(port.energyStored() == 500 && lab.power().getEnergyStored() == 500 && stored(generator) == 0,
                "The port got " + port.energyStored() + " and the lab " + lab.power().getEnergyStored());
        generator.fuel().setStackInSlot(0, new ItemStack(Items.STICK));
        tick(generator, 150);
        int total = port.energyStored() + lab.power().getEnergyStored() + stored(generator);
        helper.assertTrue(total == 1_000 + STICK && stored(generator) == 0, "1,000 and a stick came to " + total);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void whatAFullMachineLeavesGoesToTheOther(GameTestHelper helper) {
        var generator = generator(helper, AT);
        var full = lab(helper, WEST);
        var empty = lab(helper, EAST);
        full.power().set(WrightsConfig.labCapacity() - 100);
        generator.buffer().set(1_000);
        tick(generator);
        helper.assertTrue(full.power().getEnergyStored() == WrightsConfig.labCapacity() && empty.power().getEnergyStored() == 900 && stored(generator) == 0,
                "The empty one got " + empty.power().getEnergyStored() + ", left " + stored(generator));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aRowOfGeneratorsWorksAsOne(GameTestHelper helper) {
        var first = generator(helper, WEST);
        var middle = generator(helper, AT);
        var last = generator(helper, EAST);
        var lab = lab(helper, EAST.south());
        first.fuel().setStackInSlot(0, new ItemStack(Items.STICK, 2));
        for (int i = 0; i < 400; i++) {
            tick(first);
            tick(middle);
            tick(last);
        }
        int got = lab.power().getEnergyStored();
        int total = got + stored(first) + stored(middle) + stored(last);
        helper.assertTrue(total == 2 * STICK, "Two sticks came to " + total);
        helper.assertTrue(got >= 2 * STICK - 8, "Only " + got + " reached the machine at the far end");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void generatorsDoNotFillEachOtherThroughACable(GameTestHelper helper) {
        var one = generator(helper, WEST);
        cable(helper, AT);
        var other = generator(helper, EAST);
        one.buffer().set(1_000);
        for (int i = 0; i < 20; i++) {
            tick(one);
            tick(other);
        }
        helper.assertTrue(stored(one) == 1_000 && stored(other) == 0, "It moved: " + stored(one) + " and " + stored(other));
        helper.assertTrue(!powered(helper, AT), "A cable that carries nothing is lit");
        helper.succeed();
    }

    // ------------------------------------------------------------------ cables

    @GameTest(template = "test_empty")
    public static void aCableJoinsWhatHasPowerAndNothingElse(GameTestHelper helper) {
        generator(helper, WEST);
        helper.setBlock(AT.north(), Blocks.STONE);
        cable(helper, AT);
        cable(helper, AT.above());
        lab(helper, EAST);
        BlockState state = helper.getBlockState(AT);
        for (Direction side : Direction.values()) {
            // The test area is turned with the test, so the sides are found from where the blocks are.
            BlockPos beside = helper.absolutePos(AT).relative(side);
            boolean joins = !helper.getLevel().getBlockState(beside).isAir() && !helper.getLevel().getBlockState(beside).is(Blocks.STONE);
            helper.assertTrue(state.getValue(EnergyCableBlock.ARMS.get(side)) == joins, "The arm to " + side + " is " + !joins);
        }
        helper.setBlock(EAST, Blocks.AIR);
        int arms = 0;
        for (Direction side : Direction.values()) {
            arms += helper.getBlockState(AT).getValue(EnergyCableBlock.ARMS.get(side)) ? 1 : 0;
        }
        helper.assertTrue(arms == 2, "With the machine gone it has " + arms + " arms");
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 260)
    public static void aCableCarriesPowerAndItsLineGlowsWhileItDoes(GameTestHelper helper) {
        var generator = generator(helper, WEST);
        cable(helper, AT);
        cable(helper, AT.above());
        var lab = lab(helper, EAST);
        helper.assertTrue(!powered(helper, AT), "A new cable is lit");
        generator.fuel().setStackInSlot(0, new ItemStack(Items.STICK));
        helper.runAtTickTime(5, () -> {
            helper.assertTrue(lab.power().getEnergyStored() > 0, "Nothing came through");
            helper.assertTrue(powered(helper, AT) && powered(helper, AT.above()), "The line is dark while power flows");
        });
        // Longer than the line glows by itself: it has to stay lit, not blink.
        helper.runAtTickTime(90, () -> helper.assertTrue(powered(helper, AT) && powered(helper, AT.above()), "The line went dark while power flows"));
        helper.runAtTickTime(200, () -> {
            helper.assertTrue(!powered(helper, AT) && !powered(helper, AT.above()), "The line is lit long after the power stopped");
            helper.assertTrue(lab.power().getEnergyStored() == STICK && stored(generator) == 0, "A stick came to " + lab.power().getEnergyStored());
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty")
    public static void aCableSharesBetweenTheMachinesOnIt(GameTestHelper helper) {
        var generator = generator(helper, WEST);
        cable(helper, AT);
        var one = lab(helper, EAST);
        var two = lab(helper, SOUTH);
        var three = lab(helper, AT.above());
        generator.buffer().set(1_000);
        tick(generator);
        int a = one.power().getEnergyStored();
        int b = two.power().getEnergyStored();
        int c = three.power().getEnergyStored();
        helper.assertTrue(a + b + c == 1_000 && stored(generator) == 0, "1,000 came to " + (a + b + c));
        helper.assertTrue(Math.min(a, Math.min(b, c)) >= 333 && Math.max(a, Math.max(b, c)) <= 334, "Shared as " + a + ", " + b + ", " + c);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aPortTakesPowerAtItsLowerHalfOnly(GameTestHelper helper) {
        var port = port(helper, AT, player(helper).getUUID());
        BlockPos[] places = {EAST, EAST.above(), AT.above(2)};
        for (BlockPos at : places) {
            boolean low = at.equals(EAST);
            cable(helper, at);
            int taken = EnergyCableBlock.socket(helper.getLevel(), helper.absolutePos(at), null).receiveEnergy(100, false);
            helper.assertTrue(taken == (low ? 100 : 0), "The cable at " + at + " gave the port " + taken);
            int arms = 0;
            for (Direction side : Direction.values()) {
                arms += helper.getBlockState(at).getValue(EnergyCableBlock.ARMS.get(side)) ? 1 : 0;
            }
            helper.assertTrue(arms == (low ? 1 : 0), "The cable at " + at + " has " + arms + " arms");
            helper.setBlock(at, Blocks.AIR);
        }
        // A generator that stands there gives it nothing either, and no Beam Link goes on.
        var beside = generator(helper, EAST.above());
        beside.buffer().set(500);
        tick(beside);
        helper.assertTrue(port.energyStored() == 100 && stored(beside) == 500, "Power went in at the upper half");
        var link = ModBlocks.BEAM_LINK.get().defaultBlockState();
        helper.assertTrue(!link.canSurvive(helper.getLevel(), helper.absolutePos(AT.above(2))), "A Beam Link sits on the hatch");
        // Without a side it still tells what it holds, for Jade.
        helper.assertTrue(helper.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, helper.absolutePos(AT.above()), null) != null, "The upper half says nothing");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aCableCarriesNoMoreThanItsLimitInATick(GameTestHelper helper) {
        cable(helper, WEST);
        cable(helper, AT);
        var lab = lab(helper, EAST);
        WrightsConfig.ENERGY_CABLE_TRANSFER.set(300);
        try {
            var socket = EnergyCableBlock.socket(helper.getLevel(), helper.absolutePos(WEST), null);
            helper.assertTrue(socket.canReceive() && !socket.canExtract() && socket.getEnergyStored() == 0, "A cable holds power");
            helper.assertTrue(socket.receiveEnergy(1_000, true) == 300 && lab.power().getEnergyStored() == 0, "A trial run moved power");
            helper.assertTrue(socket.receiveEnergy(200, false) == 200 && socket.receiveEnergy(1_000, false) == 100 && socket.receiveEnergy(1_000, false) == 0,
                    "More than 300 went through in one tick");
            // The other end of the same run shares the same limit.
            helper.assertTrue(EnergyCableBlock.socket(helper.getLevel(), helper.absolutePos(AT), null).receiveEnergy(1_000, false) == 0, "The limit is for each cable");
            helper.assertTrue(lab.power().getEnergyStored() == 300 && socket.extractEnergy(100, false) == 0, "The machine has " + lab.power().getEnergyStored());
        } finally {
            WrightsConfig.ENERGY_CABLE_TRANSFER.set(10_000);
        }
        helper.succeed();
    }

    /** A Resonance Cable put down as a player would. */
    private static void resonance(GameTestHelper helper, BlockPos at) {
        var pos = helper.absolutePos(at);
        helper.getLevel().setBlockAndUpdate(pos, Block.updateFromNeighbourShapes(ModBlocks.RESONANCE_CABLE.get().defaultBlockState(), helper.getLevel(), pos));
    }

    @GameTest(template = "test_empty")
    public static void aRunOfResonanceCablesCarriesAMillionAndAMixedRunWhatItsWeakestCableDoes(GameTestHelper helper) {
        helper.assertTrue(ModBlocks.RESONANCE_CABLE.get().transfer() == 1_000_000 && ModBlocks.ENERGY_CABLE.get().transfer() == 10_000,
                "The cables carry " + ModBlocks.ENERGY_CABLE.get().transfer() + " and " + ModBlocks.RESONANCE_CABLE.get().transfer());
        resonance(helper, WEST);
        resonance(helper, AT);
        var lab = lab(helper, EAST);
        helper.assertTrue(helper.getBlockState(WEST).getValue(EnergyCableBlock.ARMS.get(Direction.EAST)) && helper.getBlockState(AT).getValue(EnergyCableBlock.ARMS.get(Direction.WEST))
                && helper.getBlockState(AT).getValue(EnergyCableBlock.ARMS.get(Direction.EAST)), "Resonance Cables do not join each other and the machine");
        WrightsConfig.RESONANCE_CABLE_TRANSFER.set(900);
        WrightsConfig.ENERGY_CABLE_TRANSFER.set(300);
        try {
            var socket = EnergyCableBlock.socket(helper.getLevel(), helper.absolutePos(WEST), null);
            helper.assertTrue(socket.receiveEnergy(5_000, true) == 900, "A run of Resonance Cables would take " + socket.receiveEnergy(5_000, true));
            helper.assertTrue(socket.receiveEnergy(800, false) == 800 && socket.receiveEnergy(5_000, false) == 100 && socket.receiveEnergy(5_000, false) == 0
                    && lab.power().getEnergyStored() == 900, "More than 900 went through in one tick: " + lab.power().getEnergyStored());
            // One Energy Cable in the run, joined to the other kind, and the whole run carries what that one does.
            cable(helper, AT);
            helper.assertTrue(helper.getBlockState(WEST).getValue(EnergyCableBlock.ARMS.get(Direction.EAST)) && helper.getBlockState(AT).getValue(EnergyCableBlock.ARMS.get(Direction.WEST)),
                    "The two kinds of cable do not join");
            helper.runAfterDelay(2, () -> {
                try {
                    WrightsConfig.RESONANCE_CABLE_TRANSFER.set(900);
                    WrightsConfig.ENERGY_CABLE_TRANSFER.set(300);
                    var mixed = EnergyCableBlock.socket(helper.getLevel(), helper.absolutePos(WEST), null);
                    int before = lab.power().getEnergyStored();
                    helper.assertTrue(mixed.receiveEnergy(5_000, true) == 300, "A mixed run would take " + mixed.receiveEnergy(5_000, true));
                    helper.assertTrue(mixed.receiveEnergy(5_000, false) == 300 && mixed.receiveEnergy(5_000, false) == 0 && lab.power().getEnergyStored() - before == 300,
                            "Through a mixed run came " + (lab.power().getEnergyStored() - before));
                } finally {
                    WrightsConfig.RESONANCE_CABLE_TRANSFER.set(1_000_000);
                    WrightsConfig.ENERGY_CABLE_TRANSFER.set(10_000);
                }
                helper.succeed();
            });
        } finally {
            WrightsConfig.RESONANCE_CABLE_TRANSFER.set(1_000_000);
            WrightsConfig.ENERGY_CABLE_TRANSFER.set(10_000);
        }
    }

    @GameTest(template = "test_empty")
    public static void aResonanceCableDropsItselfAndIsMadeEightAtATime(GameTestHelper helper) {
        var cable = ModBlocks.RESONANCE_CABLE.get().defaultBlockState();
        var drops = Block.getDrops(cable, helper.getLevel(), helper.absolutePos(AT), null, null, new ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE));
        helper.assertTrue(drops.size() == 1 && drops.getFirst().is(ModBlocks.RESONANCE_CABLE_ITEM.get()) && cable.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE),
                "A Resonance Cable dropped " + drops);
        var recipe = helper.getLevel().getRecipeManager().byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.wrights.WrightsMod.MOD_ID, "resonance_cable"));
        helper.assertTrue(recipe.isPresent(), "No recipe for the Resonance Cable");
        ItemStack made = recipe.get().value().getResultItem(helper.getLevel().registryAccess());
        helper.assertTrue(made.is(ModBlocks.RESONANCE_CABLE_ITEM.get()) && made.getCount() == 8, "The recipe makes " + made);
        helper.succeed();
    }

    /** A generator may be set to hold all an int can: the shares are still right, and nothing is made or lost. */
    @GameTest(template = "test_empty")
    public static void sharesAreRightWhenABufferHoldsAllAnIntCan(GameTestHelper helper) {
        var west = lab(helper, WEST);
        var east = lab(helper, EAST);
        helper.setBlock(AT, ModBlocks.CRYSTAL_GENERATOR.get());
        var generator = (com.wrights.power.CrystalGeneratorBlockEntity) WrightsGameTestsHelp.blockEntity(helper, AT);
        generator.buffer().set(Integer.MAX_VALUE);
        com.wrights.power.PowerShare.tick(helper.getLevel(), helper.absolutePos(AT), generator.buffer());
        long all = (long) generator.buffer().getEnergyStored() + west.power().getEnergyStored() + east.power().getEnergyStored();
        helper.assertTrue(west.power().getEnergyStored() > 0 && east.power().getEnergyStored() > 0 && all == Integer.MAX_VALUE,
                "West got " + west.power().getEnergyStored() + ", east " + east.power().getEnergyStored() + ", in all " + all);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aRingOfCablesGivesPowerOnce(GameTestHelper helper) {
        BlockPos[] ring = {new BlockPos(0, 1, 0), new BlockPos(1, 1, 0), WEST, AT};
        for (BlockPos at : ring) {
            cable(helper, at);
        }
        var lab = lab(helper, EAST);
        var level = helper.getLevel();
        helper.assertTrue(CableNets.at(level, helper.absolutePos(ring[0])).size() == 4, "The ring is " + CableNets.at(level, helper.absolutePos(ring[0])).size() + " cables");
        var socket = EnergyCableBlock.socket(level, helper.absolutePos(ring[0]), null);
        helper.assertTrue(socket.receiveEnergy(500, false) == 500 && lab.power().getEnergyStored() == 500, "500 came to " + lab.power().getEnergyStored());
        for (BlockPos at : ring) {
            helper.assertTrue(powered(helper, at), "The cable at " + at + " is dark");
        }
        // With nothing at the other end it takes nothing, so nothing can be lost in it.
        helper.setBlock(EAST, Blocks.AIR);
        helper.assertTrue(socket.receiveEnergy(500, false) == 0, "A run that leads nowhere took power");
        // A cut run is two runs.
        helper.setBlock(ring[1], Blocks.AIR);
        helper.setBlock(WEST, Blocks.AIR);
        helper.assertTrue(CableNets.at(level, helper.absolutePos(ring[0])).size() == 1 && CableNets.at(level, helper.absolutePos(AT)).size() == 1, "A cut run is still one");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aFullMachineTakesNothingAndTheGeneratorKeepsIt(GameTestHelper helper) {
        var generator = generator(helper, WEST);
        cable(helper, AT);
        var lab = lab(helper, EAST);
        lab.power().set(WrightsConfig.labCapacity());
        generator.buffer().set(5_000);
        tick(generator, 10);
        helper.assertTrue(stored(generator) == 5_000 && lab.power().getEnergyStored() == WrightsConfig.labCapacity(), "It lost " + (5_000 - stored(generator)));
        helper.assertTrue(!powered(helper, AT), "A cable that carries nothing is lit");
        helper.succeed();
    }

    // ------------------------------------------------------------------ research

    @GameTest(template = "test_empty")
    public static void researchReachesAGeneratorThatAlreadyStands(GameTestHelper helper) {
        var owner = player(helper);
        var generator = generator(helper, AT, owner);
        generator.fuel().setStackInSlot(0, new ItemStack(Items.COAL, 8));
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        int[] before = new int[1];
        helper.runAtTickTime(2, () -> {
            helper.assertTrue(generator.level() == 0 && helper.getBlockState(AT).getValue(CoalGeneratorBlock.LEVEL) == 0, "It starts at level " + generator.level());
            before[0] = stored(generator);
        });
        helper.runAtTickTime(3, () -> {
            helper.assertTrue(stored(generator) - before[0] == 40, "Without research a tick made " + (stored(generator) - before[0]));
            ledger.finish(owner.getUUID(), ResearchNode.HOTTER_BURN_1);
        });
        helper.runAtTickTime(26, () -> {
            helper.assertTrue(generator.level() == 1 && helper.getBlockState(AT).getValue(CoalGeneratorBlock.LEVEL) == 1, "After Hotter Burn I it is level " + generator.level());
            before[0] = stored(generator);
        });
        helper.runAtTickTime(27, () -> {
            helper.assertTrue(stored(generator) - before[0] == 80, "At level 1 a tick made " + (stored(generator) - before[0]));
            ledger.finish(owner.getUUID(), ResearchNode.HOTTER_BURN_2);
            ledger.finish(owner.getUUID(), ResearchNode.HOTTER_BURN_3);
        });
        helper.runAtTickTime(50, () -> {
            helper.assertTrue(generator.level() == 3 && helper.getBlockState(AT).getValue(CoalGeneratorBlock.LEVEL) == 3, "After Hotter Burn III it is level " + generator.level());
            before[0] = stored(generator);
        });
        helper.runAtTickTime(51, () -> {
            helper.assertTrue(stored(generator) - before[0] == 320, "At level 3 a tick made " + (stored(generator) - before[0]));
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty")
    public static void aCoalIsWorthMoreWithResearchAndOnlyTheOwnersCounts(GameTestHelper helper) {
        var top = generator(helper, WEST, player(helper, ResearchNode.HOTTER_BURN_1, ResearchNode.HOTTER_BURN_2, ResearchNode.HOTTER_BURN_3));
        var plain = generator(helper, EAST, player(helper));
        top.fuel().setStackInSlot(0, new ItemStack(Items.COAL));
        plain.fuel().setStackInSlot(0, new ItemStack(Items.COAL));
        tick(top);
        tick(plain);
        helper.assertTrue(top.level() == 3 && stored(top) == 320 && top.burnLeft() == 125_000 - 320, "With all research the first tick made " + stored(top));
        helper.assertTrue(plain.level() == 0 && stored(plain) == 40 && plain.burnLeft() == 64_000 - 40, "A stranger's research counted: " + stored(plain));
        // Only the first counts: I alone, without II, is level 1 however much else is done.
        var gap = generator(helper, AT.above(2), player(helper, ResearchNode.HOTTER_BURN_1, ResearchNode.HOTTER_BURN_3));
        tick(gap);
        helper.assertTrue(gap.level() == 1, "I and III without II is level " + gap.level());
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void hotterBurnAlsoLiftsTheFuelModuleOfAPort(GameTestHelper helper) {
        var owner = player(helper);
        var port = port(helper, AT, owner.getUUID());
        port.modules().setItem(0, new ItemStack(ModItems.FUEL_MODULE.get()));
        port.modules().setItem(PortItems.FUEL, new ItemStack(Items.COAL, 8));
        int base = WrightsConfig.fuelEnergy();
        BlockPortGenerators.run(helper.getLevel(), port, 8);
        helper.assertTrue(port.energyStored() == base * 8 && port.burnTotal() == 1600, "Without research 8 ticks made " + port.energyStored());
        ResearchLedger.get(helper.getLevel().getServer()).finish(owner.getUUID(), ResearchNode.HOTTER_BURN_1);
        int before = port.energyStored();
        BlockPortGenerators.run(helper.getLevel(), port, 8);
        helper.assertTrue(port.energyStored() - before == base * 2 * 8, "With Hotter Burn I 8 ticks made " + (port.energyStored() - before));
        // A coal lit now burns 1000 ticks at the double rate: 80,000 where it was 64,000.
        port.setBurn(0, 0);
        BlockPortGenerators.run(helper.getLevel(), port, 8);
        helper.assertTrue(port.burnTotal() == 1000, "A coal burns " + port.burnTotal() + " ticks");
        WrightsConfig.HOTTER_BURN_FUEL_MODULE.set(false);
        try {
            before = port.energyStored();
            BlockPortGenerators.run(helper.getLevel(), port, 8);
            helper.assertTrue(port.energyStored() - before == base * 8, "Switched off in the config 8 ticks made " + (port.energyStored() - before));
        } finally {
            WrightsConfig.HOTTER_BURN_FUEL_MODULE.set(true);
        }
        helper.succeed();
    }
}
