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

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.menu.CrystalGeneratorMenu;
import com.wrights.power.CrystalFuel;
import com.wrights.power.CrystalGeneratorBlock;
import com.wrights.power.CrystalGeneratorBlockEntity;
import com.wrights.power.CrystalGeneratorBlockEntity.State;
import com.wrights.research.ResearchCrafting;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

/** The Crystal Generator: what burns in it and what that gives, Resonance Overdrive, its two blocks, and how it hands power on. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsCrystalGenerator {
    private static final BlockPos WEST = new BlockPos(0, 1, 1);
    private static final BlockPos AT = new BlockPos(1, 1, 1);
    private static final BlockPos EAST = new BlockPos(2, 1, 1);
    private static final int SHARD = 1_200_000;

    private WrightsGameTestsCrystalGenerator() {
    }

    private static ServerPlayer player(GameTestHelper helper, ResearchNode... done) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Crystal"));
        for (ResearchNode node : done) {
            ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), node);
        }
        return player;
    }

    /** Both its blocks, as a player places it. */
    private static CrystalGeneratorBlockEntity generator(GameTestHelper helper, BlockPos at, ServerPlayer owner) {
        var pos = helper.absolutePos(at);
        BlockState state = ModBlocks.CRYSTAL_GENERATOR.get().defaultBlockState();
        helper.getLevel().setBlockAndUpdate(pos, state);
        state.getBlock().setPlacedBy(helper.getLevel(), pos, state, owner, new ItemStack(ModBlocks.CRYSTAL_GENERATOR_ITEM.get()));
        return helper.getBlockEntity(at);
    }

    private static CrystalGeneratorBlockEntity generator(GameTestHelper helper, BlockPos at) {
        return generator(helper, at, player(helper));
    }

    /** A machine that takes power and uses none while it has nothing to work on. */
    private static ResearchLabBlockEntity lab(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, ModBlocks.RESEARCH_LAB.get());
        return helper.getBlockEntity(at);
    }

    private static void tick(CrystalGeneratorBlockEntity generator, int ticks) {
        for (int i = 0; i < ticks; i++) {
            CrystalGeneratorBlockEntity.serverTick(generator.getLevel(), generator.getBlockPos(), generator.getBlockState(), generator);
        }
    }

    private static int stored(CrystalGeneratorBlockEntity generator) {
        return generator.buffer().getEnergyStored();
    }

    private static int fuel(CrystalGeneratorBlockEntity generator) {
        return generator.fuel().getStackInSlot(0).getCount();
    }

    private static boolean lit(GameTestHelper helper, BlockPos at) {
        return helper.getBlockState(at).getValue(CrystalGeneratorBlock.LIT);
    }

    // ------------------------------------------------------------------ burning

    @GameTest(template = "test_empty")
    public static void aShardBurnsThirtySecondsAtTwoThousand(GameTestHelper helper) {
        var generator = generator(helper, AT);
        helper.assertTrue(WrightsConfig.crystalGeneratorPerTick(false) == 2_000 && WrightsConfig.crystalGeneratorPerShard(false) == SHARD
                && WrightsConfig.crystalGeneratorCapacity(false) == 400_000, "The settings are not the standard ones");
        generator.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD));
        tick(generator, 1);
        helper.assertTrue(stored(generator) == 2_000 && fuel(generator) == 0 && generator.state() == State.BURNING && generator.burnLeft() == SHARD - 2_000,
                "After a tick it holds " + stored(generator));
        tick(generator, 598);
        helper.assertTrue(stored(generator) == 400_000 && generator.state() == State.FULL, "Its buffer holds " + stored(generator));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aShardGivesItsFullWorthToAMachineAndNoMore(GameTestHelper helper) {
        var generator = generator(helper, AT);
        var lab = lab(helper, EAST);
        generator.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD));
        // A small shard, so the machine and the buffer hold all of it.
        WrightsConfig.CRYSTAL_GENERATOR_FE_PER_SHARD.set(11_000);
        try {
            tick(generator, 5);
            helper.assertTrue(generator.state() == State.BURNING && lab.power().getEnergyStored() + stored(generator) == 10_000,
                    "5 ticks came to " + (lab.power().getEnergyStored() + stored(generator)));
            tick(generator, 5);
            helper.assertTrue(generator.burnLeft() == 0 && generator.state() == State.NO_FUEL && lab.power().getEnergyStored() + stored(generator) == 11_000,
                    "One shard came to " + (lab.power().getEnergyStored() + stored(generator)) + " with " + generator.burnLeft() + " left");
        } finally {
            WrightsConfig.CRYSTAL_GENERATOR_FE_PER_SHARD.set(SHARD);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void anAmethystBlockCountsAsFourShards(GameTestHelper helper) {
        var generator = generator(helper, AT);
        helper.assertTrue(CrystalFuel.shards(new ItemStack(Items.AMETHYST_BLOCK)) == 4 && CrystalFuel.shards(new ItemStack(Items.AMETHYST_SHARD)) == 1, "A block is not four shards");
        generator.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_BLOCK));
        tick(generator, 1);
        helper.assertTrue(generator.burnLeft() == 4 * SHARD - 2_000 && fuel(generator) == 0, "A block left " + generator.burnLeft());
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void nothingElseBurns(GameTestHelper helper) {
        var generator = generator(helper, AT);
        for (var item : java.util.List.of(Items.COAL, Items.DIAMOND, Items.LAVA_BUCKET, Items.AMETHYST_CLUSTER, Items.BUDDING_AMETHYST, ModBlocks.COAL_GENERATOR_ITEM.get(),
                com.wrights.item.ModItems.RESONANCE_CRYSTAL.get())) {
            var stack = new ItemStack(item);
            helper.assertTrue(!CrystalFuel.is(stack) && generator.fuel().insertItem(0, stack, false).getCount() == 1, item + " goes in");
        }
        tick(generator, 5);
        helper.assertTrue(stored(generator) == 0 && generator.state() == State.NO_FUEL && !lit(helper, AT), "It made " + stored(generator) + " from nothing");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aFullOneWaitsAndBurnsNothing(GameTestHelper helper) {
        var generator = generator(helper, AT);
        generator.buffer().set(400_000);
        generator.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD, 3));
        tick(generator, 40);
        helper.assertTrue(fuel(generator) == 3 && generator.burnLeft() == 0 && generator.state() == State.FULL && !lit(helper, AT), "Full, it lit a shard: " + fuel(generator) + " left");
        generator.buffer().take(1);
        tick(generator, 1);
        helper.assertTrue(fuel(generator) == 2 && stored(generator) == 400_000 && generator.burnLeft() == SHARD - 1, "With room for 1 it holds " + stored(generator));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void resonanceOverdriveDoublesWhatItGives(GameTestHelper helper) {
        var owner = player(helper);
        var generator = generator(helper, AT, owner);
        var other = generator(helper, WEST.north(), player(helper));
        generator.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD, 2));
        tick(generator, 1);
        helper.assertTrue(stored(generator) == 2_000 && !generator.overdrive(), "Without the research it made " + stored(generator));
        // The research belongs to the player, and reaches a generator that already stands at its next look.
        ResearchLedger.get(helper.getLevel().getServer()).finish(owner.getUUID(), ResearchNode.RESONANCE_OVERDRIVE);
        tick(generator, 21);
        tick(other, 21);
        helper.assertTrue(generator.overdrive() && !other.overdrive(), "The research reached " + generator.overdrive() + " and " + other.overdrive());
        helper.assertTrue(helper.getBlockState(AT).getValue(CrystalGeneratorBlock.OVERDRIVE) && helper.getBlockState(AT.above()).getValue(CrystalGeneratorBlock.OVERDRIVE),
                "Its blocks do not show the research");
        helper.assertTrue(WrightsConfig.crystalGeneratorPerTick(true) == 4_000 && WrightsConfig.crystalGeneratorPerShard(true) == 2 * SHARD
                && generator.buffer().getMaxEnergyStored() == 800_000, "With the research it holds up to " + generator.buffer().getMaxEnergyStored());
        int before = stored(generator);
        tick(generator, 1);
        helper.assertTrue(stored(generator) - before == 4_000, "With the research a tick made " + (stored(generator) - before));
        // A shard lit with the research is worth twice as much, so it burns as long.
        var second = generator(helper, EAST, owner);
        second.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD));
        tick(second, 1);
        helper.assertTrue(second.burnLeft() == 2 * SHARD - 4_000, "A shard lit with the research holds " + second.burnLeft());
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void itLightsUpWhileItBurnsAndGoesDarkAfter(GameTestHelper helper) {
        var generator = generator(helper, AT);
        helper.assertTrue(!lit(helper, AT) && helper.getBlockState(AT).getLightEmission(helper.getLevel(), helper.absolutePos(AT)) == 0, "A new one is lit");
        generator.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD));
        tick(generator, 1);
        helper.assertTrue(lit(helper, AT) && lit(helper, AT.above()), "It is dark while it burns");
        helper.assertTrue(helper.getBlockState(AT).getLightEmission(helper.getLevel(), helper.absolutePos(AT)) == 13, "It gives no light");
        generator.buffer().set(400_000);
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(!lit(helper, AT) && !lit(helper, AT.above()), "It is lit while it waits");
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty")
    public static void energySwitchedOffInTheConfigStopsIt(GameTestHelper helper) {
        var generator = generator(helper, AT);
        generator.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD, 2));
        WrightsConfig.ENERGY.set(false);
        try {
            tick(generator, 5);
            helper.assertTrue(generator.state() == State.OFF && fuel(generator) == 2 && stored(generator) == 0, "Switched off it is " + generator.state());
        } finally {
            WrightsConfig.ENERGY.set(true);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theNumbersAreServerSettings(GameTestHelper helper) {
        var generator = generator(helper, AT);
        WrightsConfig.CRYSTAL_GENERATOR_FE_PER_TICK.set(500);
        WrightsConfig.CRYSTAL_GENERATOR_FE_PER_SHARD.set(1_200);
        WrightsConfig.CRYSTAL_GENERATOR_BLOCK_SHARDS.set(9);
        WrightsConfig.CRYSTAL_GENERATOR_BUFFER_SECONDS.set(1);
        try {
            generator.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_BLOCK));
            tick(generator, 1);
            helper.assertTrue(stored(generator) == 500 && generator.burnLeft() == 9 * 1_200 - 500 && generator.buffer().getMaxEnergyStored() == 10_000,
                    "Set to 500 it made " + stored(generator) + " and has " + generator.burnLeft() + " left");
        } finally {
            WrightsConfig.CRYSTAL_GENERATOR_FE_PER_TICK.set(2_000);
            WrightsConfig.CRYSTAL_GENERATOR_FE_PER_SHARD.set(SHARD);
            WrightsConfig.CRYSTAL_GENERATOR_BLOCK_SHARDS.set(4);
            WrightsConfig.CRYSTAL_GENERATOR_BUFFER_SECONDS.set(10);
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ two blocks

    @GameTest(template = "test_empty")
    public static void itStandsInTwoBlocksAndGoesAsOne(GameTestHelper helper) {
        var generator = generator(helper, AT);
        BlockState upper = helper.getBlockState(AT.above());
        helper.assertTrue(upper.is(ModBlocks.CRYSTAL_GENERATOR.get()) && upper.getValue(CrystalGeneratorBlock.HALF) == DoubleBlockHalf.UPPER, "Above it stands " + upper);
        helper.assertTrue(helper.getLevel().getBlockEntity(helper.absolutePos(AT.above())) == null
                && CrystalGeneratorBlock.at(helper.getLevel(), helper.absolutePos(AT.above()), upper) == generator, "The upper block is not the same generator");
        // A top that is lost comes back.
        helper.setBlock(AT.above(), Blocks.AIR);
        helper.assertTrue(helper.getBlockState(AT.above()).is(ModBlocks.CRYSTAL_GENERATOR.get()), "The top did not come back");
        // The bottom takes the top with it.
        helper.getLevel().destroyBlock(helper.absolutePos(AT), false);
        helper.assertTrue(helper.getBlockState(AT).isAir() && helper.getBlockState(AT.above()).isAir(), "After breaking the bottom there stands " + helper.getBlockState(AT.above()));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void breakingTheTopBreaksItAllAndDropsOneGenerator(GameTestHelper helper) {
        var owner = player(helper);
        var generator = generator(helper, AT, owner);
        generator.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD, 5));
        var pos = helper.absolutePos(AT);
        BlockState lower = helper.getBlockState(AT);
        BlockState upper = helper.getBlockState(AT.above());
        var pick = new ItemStack(Items.IRON_PICKAXE);
        var drops = Block.getDrops(lower, helper.getLevel(), pos, generator, null, pick);
        helper.assertTrue(drops.size() == 1 && drops.getFirst().is(ModBlocks.CRYSTAL_GENERATOR_ITEM.get()), "The bottom dropped " + drops);
        helper.assertTrue(Block.getDrops(upper, helper.getLevel(), pos.above(), null, null, pick).isEmpty(), "The top drops something too");
        helper.assertTrue(lower.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE), "A pickaxe is no help");
        upper.getBlock().playerWillDestroy(helper.getLevel(), pos.above(), upper, owner);
        helper.getLevel().removeBlock(pos.above(), false);
        helper.assertTrue(helper.getBlockState(AT).isAir() && helper.getBlockState(AT.above()).isAir(), "Something of it still stands");
        var items = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2.0));
        int shards = items.stream().filter(item -> item.getItem().is(Items.AMETHYST_SHARD)).mapToInt(item -> item.getItem().getCount()).sum();
        int generators = items.stream().filter(item -> item.getItem().is(ModBlocks.CRYSTAL_GENERATOR_ITEM.get())).mapToInt(item -> item.getItem().getCount()).sum();
        helper.assertTrue(shards == 5 && generators == 1, "It dropped " + shards + " shards and " + generators + " generators");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void itIsNotPlacedWhereTheTopHasNoRoom(GameTestHelper helper) {
        helper.setBlock(AT.below(), Blocks.STONE);
        helper.setBlock(AT.above(), Blocks.STONE);
        var pos = helper.absolutePos(AT);
        var player = player(helper);
        var context = new net.minecraft.world.item.context.BlockPlaceContext(helper.getLevel(), player, net.minecraft.world.InteractionHand.MAIN_HAND,
                new ItemStack(ModBlocks.CRYSTAL_GENERATOR_ITEM.get()),
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), Direction.UP, pos.below(), false));
        helper.assertTrue(ModBlocks.CRYSTAL_GENERATOR.get().getStateForPlacement(context) == null, "It goes under a stone");
        helper.setBlock(AT.above(), Blocks.AIR);
        helper.assertTrue(ModBlocks.CRYSTAL_GENERATOR.get().getStateForPlacement(context) != null, "It does not go where there is room");
        helper.succeed();
    }

    // ------------------------------------------------------------------ power and pipes

    @GameTest(template = "test_empty")
    public static void itHandsPowerOnFromBothItsBlocks(GameTestHelper helper) {
        var generator = generator(helper, AT);
        var low = lab(helper, EAST);
        var beside = lab(helper, WEST.above());
        var high = lab(helper, AT.above(2));
        generator.buffer().set(1_000);
        tick(generator, 1);
        int a = low.power().getEnergyStored();
        int b = high.power().getEnergyStored();
        helper.assertTrue(a + b == 1_000 && a > 0 && b > 0 && stored(generator) == 0, "The lower one got " + a + " and the upper one " + b);
        helper.assertTrue(beside.power().getEnergyStored() == 0, "Power went out into the air round its ring");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aCableOnItsTopCarriesItsPower(GameTestHelper helper) {
        var generator = generator(helper, WEST);
        var cable = helper.absolutePos(WEST.above(2));
        var lab = lab(helper, AT.above(2));
        helper.getLevel().setBlockAndUpdate(cable, Block.updateFromNeighbourShapes(ModBlocks.ENERGY_CABLE.get().defaultBlockState(), helper.getLevel(), cable));
        generator.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD));
        tick(generator, 3);
        helper.assertTrue(lab.power().getEnergyStored() == 6_000 && stored(generator) == 0, "Through the cable came " + lab.power().getEnergyStored());
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void otherModsMayTakeItsPowerFromEitherBlockButPutNoneIn(GameTestHelper helper) {
        var generator = generator(helper, AT);
        generator.buffer().set(900);
        helper.assertTrue(helper.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, helper.absolutePos(AT.above()), Direction.NORTH) == null, "There is a socket in the air beside its ring");
        for (BlockPos at : new BlockPos[] {AT, AT.above()}) {
            var storage = helper.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, helper.absolutePos(at), at.equals(AT) ? Direction.NORTH : Direction.UP);
            helper.assertTrue(storage != null && storage.receiveEnergy(50, false) == 0 && storage.extractEnergy(100, false) == 100, "No power to take at " + at);
        }
        helper.assertTrue(stored(generator) == 700, "After taking 200 it holds " + stored(generator));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void pipesPutInAmethystFromEitherBlockAndTakeNothingOut(GameTestHelper helper) {
        var generator = generator(helper, AT);
        var low = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(AT), Direction.WEST);
        var high = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(AT.above()), Direction.UP);
        helper.assertTrue(low != null && high != null, "No slot for pipes");
        helper.assertTrue(low.insertItem(0, new ItemStack(Items.AMETHYST_SHARD, 10), false).isEmpty() && high.insertItem(0, new ItemStack(Items.AMETHYST_SHARD, 6), false).isEmpty(),
                "Shards do not go in");
        helper.assertTrue(high.insertItem(0, new ItemStack(Items.COAL), false).getCount() == 1 && high.insertItem(0, new ItemStack(Items.AMETHYST_BLOCK), false).getCount() == 1,
                "Something that is not a shard went in with the shards");
        helper.assertTrue(fuel(generator) == 16 && low.extractItem(0, 64, false).isEmpty() && fuel(generator) == 16, "A pipe took fuel out");
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void aHopperFeedsItFromAbove(GameTestHelper helper) {
        var generator = generator(helper, AT);
        generator.buffer().set(400_000);
        helper.setBlock(AT.above(2), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        HopperBlockEntity hopper = helper.getBlockEntity(AT.above(2));
        hopper.setItem(0, new ItemStack(Items.AMETHYST_SHARD, 3));
        helper.succeedWhen(() -> helper.assertTrue(fuel(generator) == 3, "The hopper put in " + fuel(generator)));
    }

    // ------------------------------------------------------------------ window, saving, research

    @GameTest(template = "test_empty")
    public static void theWindowShowsItAndShiftClickFuelsIt(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.RESONANCE_OVERDRIVE);
        var generator = generator(helper, AT, owner);
        var menu = new CrystalGeneratorMenu(1, owner.getInventory(), generator);
        owner.getInventory().setItem(9, new ItemStack(Items.AMETHYST_SHARD, 8));
        owner.getInventory().setItem(10, new ItemStack(Items.COAL, 8));
        menu.quickMoveStack(owner, CrystalGeneratorMenu.PLAYER_INV_START);
        menu.quickMoveStack(owner, CrystalGeneratorMenu.PLAYER_INV_START + 1);
        helper.assertTrue(fuel(generator) == 8 && owner.getInventory().getItem(10).getCount() == 8 || owner.getInventory().countItem(Items.COAL) == 8 && fuel(generator) == 8,
                "Shift-click put in " + fuel(generator));
        tick(generator, 2);
        helper.assertTrue(menu.state() == State.BURNING && menu.overdrive() && menu.energy() == 8_000 && menu.burn() > 0.9F, "The window says " + menu.state() + ", " + menu.energy());
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void everythingIsSaved(GameTestHelper helper) {
        var generator = generator(helper, AT);
        generator.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD, 7));
        tick(generator, 10);
        var registries = helper.getLevel().registryAccess();
        var back = new CrystalGeneratorBlockEntity(generator.getBlockPos(), generator.getBlockState());
        back.setLevel(helper.getLevel());
        back.loadWithComponents(generator.saveWithoutMetadata(registries), registries);
        helper.assertTrue(stored(back) == 20_000 && back.burnLeft() == SHARD - 20_000 && fuel(back) == 6 && generator.owner().equals(back.owner()),
                "Loaded " + stored(back) + " FE, " + back.burnLeft() + " to burn and " + fuel(back) + " shards");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void itIsLockedBehindItsProject(GameTestHelper helper) {
        var stack = new ItemStack(ModBlocks.CRYSTAL_GENERATOR_ITEM.get());
        helper.assertTrue(ResearchCrafting.nodeFor(stack) == ResearchNode.CRYSTAL_GENERATOR, "It is behind " + ResearchCrafting.nodeFor(stack));
        helper.assertTrue(ResearchCrafting.missing(stack.getItem(), node -> false) == ResearchNode.CRYSTAL_GENERATOR
                && ResearchCrafting.missing(stack.getItem(), node -> node == ResearchNode.CRYSTAL_GENERATOR) == null, "An assembler would not ask for its project");
        helper.assertTrue(ResearchCrafting.lockedFor(player(helper), stack, null) == ResearchNode.CRYSTAL_GENERATOR
                && ResearchCrafting.lockedFor(player(helper, ResearchNode.CRYSTAL_GENERATOR), stack, null) == null, "Its project does not open it");
        helper.succeed();
    }

    /** The project came to need the Tempest Power Core later. Someone who had it before that keeps it, also after a save and a load. */
    @GameTest(template = "test_empty")
    public static void anEarlierResearcherKeepsTheProject(GameTestHelper helper) {
        var early = player(helper, ResearchNode.CRYSTAL_GENERATOR);
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        helper.assertTrue(ResearchNode.CRYSTAL_GENERATOR.needs().contains(ResearchNode.CORE_TEMPEST) && !ledger.has(early.getUUID(), ResearchNode.CORE_TEMPEST),
                "The test does not show someone without the Tempest Power Core project");
        var again = ResearchLedger.load(ledger.save(new net.minecraft.nbt.CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(ledger.has(early.getUUID(), ResearchNode.CRYSTAL_GENERATOR) && again.has(early.getUUID(), ResearchNode.CRYSTAL_GENERATOR),
                "The project is lost for someone who had it before it needed the Tempest Power Core");
        helper.assertTrue(ResearchCrafting.lockedFor(early, new ItemStack(ModBlocks.CRYSTAL_GENERATOR_ITEM.get()), null) == null, "They can no longer make the generator");
        helper.succeed();
    }
}
