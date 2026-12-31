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
import com.wrights.item.ModItems;
import com.wrights.menu.CrystalGeneratorMenu;
import com.wrights.platform.Levels;
import com.wrights.power.CrystalFuel;
import com.wrights.power.CrystalGeneratorBlock;
import com.wrights.power.CrystalGeneratorBlockEntity;
import com.wrights.power.CrystalGeneratorBlockEntity.State;
import com.wrights.power.CrystalLevels;
import com.wrights.research.ResearchCrafting;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

/**
 * The Crystal Generator: its three fuels and what each gives, the three levels of Resonance Overdrive and the Overdrive Core, its two
 * blocks, and how it hands power on.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsCrystalGenerator {
    private static final BlockPos WEST = new BlockPos(0, 1, 1);
    private static final BlockPos AT = new BlockPos(1, 1, 1);
    private static final BlockPos EAST = new BlockPos(2, 1, 1);
    private static final int SHARD = 1_200_000;
    /** What it holds without research: ten seconds of what a Resonance Crystal gives. */
    private static final int HOLDS = 2_000_000;
    private static final ResearchNode[] ALL_THREE = {ResearchNode.RESONANCE_OVERDRIVE_1, ResearchNode.STRONGER_OVERDRIVE};

    private WrightsGameTestsCrystalGenerator() {
    }

    private static ServerPlayer player(GameTestHelper helper, ResearchNode... done) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Crystal"));
        for (ResearchNode node : done) {
            ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), node);
        }
        return player;
    }

    /** Gives them the first level of Stronger Overdrive too, and not the second. */
    private static ServerPlayer stronger(ServerPlayer player) {
        ResearchLedger.get(player.level().getServer()).finish(player.getUUID(), ResearchNode.STRONGER_OVERDRIVE, 1);
        return player;
    }

    /** Both its blocks, as a player places it. */
    private static CrystalGeneratorBlockEntity generator(GameTestHelper helper, BlockPos at, ServerPlayer owner) {
        var pos = helper.absolutePos(at);
        BlockState state = ModBlocks.CRYSTAL_GENERATOR.get().defaultBlockState();
        helper.getLevel().setBlockAndUpdate(pos, state);
        state.getBlock().setPlacedBy(helper.getLevel(), pos, state, owner, new ItemStack(ModBlocks.CRYSTAL_GENERATOR_ITEM.get()));
        return WrightsGameTestsHelp.blockEntity(helper, at);
    }

    private static CrystalGeneratorBlockEntity generator(GameTestHelper helper, BlockPos at) {
        return generator(helper, at, player(helper));
    }

    /** A machine that takes power and uses none while it has nothing to work on. */
    private static ResearchLabBlockEntity lab(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, ModBlocks.RESEARCH_LAB.get());
        return WrightsGameTestsHelp.blockEntity(helper, at);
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
        helper.assertTrue(CrystalLevels.rate(CrystalFuel.Kind.SHARD, 0) == 2_000 && CrystalLevels.energy(CrystalFuel.Kind.SHARD, 0) == SHARD
                && CrystalLevels.capacity(0) == HOLDS, "The settings are not the standard ones");
        generator.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD));
        tick(generator, 1);
        helper.assertTrue(stored(generator) == 2_000 && fuel(generator) == 0 && generator.state() == State.BURNING && generator.burnLeft() == SHARD - 2_000
                && generator.burning() == CrystalFuel.Kind.SHARD && generator.shown() == CrystalFuel.Kind.SHARD, "After a tick it holds " + stored(generator));
        tick(generator, 598);
        helper.assertTrue(stored(generator) == SHARD - 2_000 && generator.state() == State.BURNING, "A tick before the end it holds " + stored(generator));
        tick(generator, 2);
        helper.assertTrue(stored(generator) == SHARD && generator.state() == State.NO_FUEL && generator.burning() == null && generator.shown() == null,
                "After thirty seconds it holds " + stored(generator) + " and is " + generator.state());
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aShardGivesItsFullWorthToAMachineAndNoMore(GameTestHelper helper) {
        var generator = generator(helper, AT);
        var lab = lab(helper, EAST);
        generator.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD));
        // A small shard, so the machine and the buffer hold all of it: 20 ticks at 550.
        WrightsConfig.CRYSTAL_GENERATOR_FE_PER_TICK.set(550);
        WrightsConfig.CRYSTAL_GENERATOR_SHARD_SECONDS.set(1);
        try {
            tick(generator, 10);
            helper.assertTrue(generator.state() == State.BURNING && lab.power().getEnergyStored() + stored(generator) == 5_500,
                    "10 ticks came to " + (lab.power().getEnergyStored() + stored(generator)));
            tick(generator, 11);
            helper.assertTrue(generator.burnLeft() == 0 && generator.state() == State.NO_FUEL && lab.power().getEnergyStored() + stored(generator) == 11_000,
                    "One shard came to " + (lab.power().getEnergyStored() + stored(generator)) + " with " + generator.burnLeft() + " left");
        } finally {
            WrightsConfig.CRYSTAL_GENERATOR_FE_PER_TICK.set(2_000);
            WrightsConfig.CRYSTAL_GENERATOR_SHARD_SECONDS.set(30);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aResonanceCrystalBurnsTwoMinutesAtTenThousand(GameTestHelper helper) {
        var generator = generator(helper, AT);
        var crystal = new ItemStack(ModItems.RESONANCE_CRYSTAL.get(), 2);
        helper.assertTrue(CrystalFuel.kind(crystal) == CrystalFuel.Kind.CRYSTAL && CrystalLevels.ticks(CrystalFuel.Kind.CRYSTAL) == 2_400
                && generator.fuel().insertItem(0, crystal, false).isEmpty(), "A Resonance Crystal does not go in");
        tick(generator, 1);
        helper.assertTrue(stored(generator) == 10_000 && fuel(generator) == 1 && generator.burning() == CrystalFuel.Kind.CRYSTAL && generator.burnLeft() == 24_000_000L - 10_000,
                "After a tick it holds " + stored(generator) + " with " + generator.burnLeft() + " left");
        var menu = new CrystalGeneratorMenu(1, player(helper).getInventory(), generator);
        helper.assertTrue(menu.burning() == CrystalFuel.Kind.CRYSTAL && menu.seconds() == 120, "The window says " + menu.burning() + ", " + menu.seconds() + " s");
        helper.succeed();
    }

    /** The piece that burns is burnt out at its own rate before the next is lit, also when the next is another fuel. */
    @GameTest(template = "test_empty")
    public static void whatBurnsIsBurntOutBeforeTheNextFuelIsLit(GameTestHelper helper) {
        var generator = generator(helper, AT);
        WrightsConfig.CRYSTAL_GENERATOR_SHARD_SECONDS.set(1);
        try {
            generator.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD));
            tick(generator, 1);
            generator.fuel().setStackInSlot(0, new ItemStack(ModItems.RESONANCE_CRYSTAL.get(), 3));
            tick(generator, 18);
            helper.assertTrue(stored(generator) == 38_000 && generator.burning() == CrystalFuel.Kind.SHARD && generator.shown() == CrystalFuel.Kind.SHARD && fuel(generator) == 3,
                    "While the shard burns it holds " + stored(generator) + " and burns " + generator.burning());
            tick(generator, 1);
            helper.assertTrue(stored(generator) == 40_000 && generator.burning() == null && generator.shown() == CrystalFuel.Kind.CRYSTAL && fuel(generator) == 3,
                    "As the shard ends it holds " + stored(generator));
            tick(generator, 1);
            helper.assertTrue(stored(generator) == 50_000 && generator.burning() == CrystalFuel.Kind.CRYSTAL && fuel(generator) == 2, "The crystal after it gave " + (stored(generator) - 40_000));
        } finally {
            WrightsConfig.CRYSTAL_GENERATOR_SHARD_SECONDS.set(30);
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
                ModItems.OVERDRIVE_CORE.get())) {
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
        generator.buffer().set(HOLDS);
        generator.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD, 3));
        tick(generator, 40);
        helper.assertTrue(fuel(generator) == 3 && generator.burnLeft() == 0 && generator.state() == State.FULL && !lit(helper, AT), "Full, it lit a shard: " + fuel(generator) + " left");
        helper.assertTrue(generator.shown() == CrystalFuel.Kind.SHARD, "The shard that waits is not on the pedestal");
        generator.buffer().take(1);
        tick(generator, 1);
        helper.assertTrue(fuel(generator) == 2 && stored(generator) == HOLDS && generator.burnLeft() == SHARD - 1, "With room for 1 it holds " + stored(generator));
        helper.succeed();
    }

    /** What a tick makes from a fresh piece of each fuel in a generator of this owner, and what such a generator holds. */
    private static void level(GameTestHelper helper, ServerPlayer owner, boolean core, int level, int amethyst, int crystal, int holds) {
        int[] made = new int[2];
        for (int i = 0; i < 2; i++) {
            var generator = generator(helper, AT, owner);
            if (core) {
                generator.fitCore();
            }
            generator.fuel().setStackInSlot(0, i == 0 ? new ItemStack(Items.AMETHYST_BLOCK) : new ItemStack(ModItems.RESONANCE_CRYSTAL.get()));
            tick(generator, 1);
            made[i] = stored(generator);
            long worth = made[i] * 2_400L;
            helper.assertTrue(generator.level() == level && generator.overdrive() == level > 0 && generator.buffer().getMaxEnergyStored() == holds
                    && generator.burnLeft() == worth - made[i], "Level " + generator.level() + " holds " + generator.buffer().getMaxEnergyStored() + ", lit " + generator.burnLeft());
            helper.assertTrue(helper.getBlockState(AT).getValue(CrystalGeneratorBlock.OVERDRIVE) == level > 0
                    && helper.getBlockState(AT.above()).getValue(CrystalGeneratorBlock.OVERDRIVE) == level > 0, "Its blocks do not show level " + level);
            helper.getLevel().removeBlock(helper.absolutePos(AT), false);
            helper.killAllEntities();
        }
        helper.assertTrue(made[0] == amethyst && made[1] == crystal, "At level " + level + " a tick made " + made[0] + " from amethyst and " + made[1] + " from a crystal");
    }

    @GameTest(template = "test_empty")
    public static void eachLevelOfResonanceOverdriveGivesItsOwnRates(GameTestHelper helper) {
        var owner = player(helper);
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        level(helper, owner, false, 0, 2_000, 10_000, 2_000_000);
        ledger.finish(owner.getUUID(), ResearchNode.RESONANCE_OVERDRIVE_1);
        level(helper, owner, false, 1, 5_000, 25_000, 5_000_000);
        ledger.finish(owner.getUUID(), ResearchNode.STRONGER_OVERDRIVE, 1);
        level(helper, owner, false, 2, 20_000, 100_000, 20_000_000);
        // The third level also needs the part: without it the generator stays at II, with it and without the project too.
        level(helper, owner, true, 2, 20_000, 100_000, 20_000_000);
        ledger.finish(owner.getUUID(), ResearchNode.STRONGER_OVERDRIVE, 2);
        level(helper, owner, false, 2, 20_000, 100_000, 20_000_000);
        level(helper, owner, true, 3, 100_000, 500_000, 100_000_000);
        helper.succeed();
    }

    /** Resonance Overdrive II was the only project once. Someone who has it and not the first keeps what it gives. */
    @GameTest(template = "test_empty")
    public static void theSecondLevelWorksWithoutTheFirst(GameTestHelper helper) {
        var owner = stronger(player(helper));
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        helper.assertTrue(ledger.level(owner.getUUID(), ResearchNode.STRONGER_OVERDRIVE) == 1 && !ledger.has(owner.getUUID(), ResearchNode.RESONANCE_OVERDRIVE_1),
                "The test does not show someone with only the second project");
        var again = ResearchLedger.load(ledger.save(new net.minecraft.nbt.CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(again.level(owner.getUUID(), ResearchNode.STRONGER_OVERDRIVE) == 1, "The second project is lost in a save");
        level(helper, owner, false, 2, 20_000, 100_000, 20_000_000);
        helper.assertTrue("resonance_overdrive".equals(ResearchNode.STRONGER_OVERDRIVE.stepId(1)), "The second project has a new name");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void researchReachesAGeneratorThatAlreadyStands(GameTestHelper helper) {
        var owner = player(helper);
        var generator = generator(helper, AT, owner);
        var other = generator(helper, WEST.north(), player(helper));
        generator.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD, 2));
        tick(generator, 1);
        helper.assertTrue(stored(generator) == 2_000 && !generator.overdrive(), "Without the research it made " + stored(generator));
        // The research belongs to the player, and reaches a generator that already stands at its next look.
        ResearchLedger.get(helper.getLevel().getServer()).finish(owner.getUUID(), ResearchNode.RESONANCE_OVERDRIVE_1);
        tick(generator, 21);
        tick(other, 21);
        helper.assertTrue(generator.level() == 1 && other.level() == 0, "The research reached " + generator.level() + " and " + other.level());
        int before = stored(generator);
        tick(generator, 1);
        helper.assertTrue(stored(generator) - before == 5_000, "With the research a tick made " + (stored(generator) - before));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void anOverdriveCoreIsFittedByHandOnceAndComesOffWithTheGenerator(GameTestHelper helper) {
        var owner = player(helper, ALL_THREE);
        var generator = generator(helper, AT, owner);
        var pos = helper.absolutePos(AT);
        var menu = new CrystalGeneratorMenu(1, owner.getInventory(), generator);
        tick(generator, 1);
        menu.broadcastChanges();
        helper.assertTrue(generator.level() == 2 && !generator.core() && menu.coreMissing(), "Without the part it is at level " + generator.level());
        var cores = new ItemStack(ModItems.OVERDRIVE_CORE.get(), 2);
        owner.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, cores);
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), Direction.NORTH, pos.above(), false);
        // On its upper block, which is the same generator.
        helper.getBlockState(AT.above()).useItemOn(cores, helper.getLevel(), owner, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        helper.assertTrue(generator.core() && generator.level() == 3 && cores.getCount() == 1, "After fitting: core " + generator.core() + ", level " + generator.level() + ", " + cores.getCount() + " left");
        helper.getBlockState(AT).useItemOn(cores, helper.getLevel(), owner, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        helper.assertTrue(cores.getCount() == 1, "A second core went in");
        menu.broadcastChanges();
        helper.assertTrue(menu.core() && !menu.coreMissing() && menu.level() == 3, "The window says level " + menu.level());
        // Saved, and told to the clients.
        var registries = helper.getLevel().registryAccess();
        var back = new CrystalGeneratorBlockEntity(generator.getBlockPos(), generator.getBlockState());
        back.setLevel(helper.getLevel());
        Levels.load(back, generator.saveWithoutMetadata(registries), registries);
        var client = new CrystalGeneratorBlockEntity(generator.getBlockPos(), generator.getBlockState());
        Levels.load(client, generator.getUpdateTag(registries), registries);
        helper.assertTrue(back.core() && client.core(), "The core is not saved or not shown");
        // The clients are told again when it changes, and one without a core shows none.
        Levels.load(client, new CrystalGeneratorBlockEntity(generator.getBlockPos(), generator.getBlockState()).getUpdateTag(registries), registries);
        helper.assertTrue(!client.core(), "A generator without a core shows one");
        helper.getLevel().destroyBlock(pos, false);
        var items = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2.0));
        int dropped = items.stream().filter(item -> item.getItem().is(ModItems.OVERDRIVE_CORE.get())).mapToInt(item -> item.getItem().getCount()).sum();
        helper.assertTrue(dropped == 1, "It dropped " + dropped + " cores");
        helper.succeed();
    }

    /** At the top level a crystal is worth more than an int holds once the settings make it burn longer. */
    @GameTest(template = "test_empty")
    public static void aLongBurnIsCountedInFullAndSaved(GameTestHelper helper) {
        var owner = player(helper, ALL_THREE);
        var generator = generator(helper, AT, owner);
        generator.fitCore();
        WrightsConfig.CRYSTAL_GENERATOR_CRYSTAL_SECONDS.set(600);
        try {
            generator.fuel().setStackInSlot(0, new ItemStack(ModItems.RESONANCE_CRYSTAL.get()));
            tick(generator, 2);
            long left = 6_000_000_000L - 1_000_000;
            helper.assertTrue(generator.burnLeft() == left && stored(generator) == 1_000_000, "Two ticks left " + generator.burnLeft());
            var registries = helper.getLevel().registryAccess();
            var back = new CrystalGeneratorBlockEntity(generator.getBlockPos(), generator.getBlockState());
            back.setLevel(helper.getLevel());
            Levels.load(back, generator.saveWithoutMetadata(registries), registries);
            helper.assertTrue(back.burnLeft() == left && back.burning() == CrystalFuel.Kind.CRYSTAL, "Loaded " + back.burnLeft() + " of " + back.burning());
            var menu = new CrystalGeneratorMenu(1, owner.getInventory(), generator);
            menu.broadcastChanges();
            helper.assertTrue(menu.seconds() == 600 && menu.burn() > 0.99F && menu.burn() <= 1.0F, "The window says " + menu.seconds() + " s, " + menu.burn());
        } finally {
            WrightsConfig.CRYSTAL_GENERATOR_CRYSTAL_SECONDS.set(120);
        }
        helper.succeed();
    }

    /** A generator saved before the fuels had names: its burning piece was amethyst, and its numbers were ints. */
    @GameTest(template = "test_empty")
    public static void anOlderSaveIsReadAsAmethyst(GameTestHelper helper) {
        var generator = generator(helper, AT);
        generator.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD, 2));
        tick(generator, 5);
        var registries = helper.getLevel().registryAccess();
        var tag = generator.saveWithoutMetadata(registries);
        tag.remove("Burning");
        tag.putInt("BurnLeft", 777_000);
        tag.putInt("BurnTotal", SHARD);
        var back = new CrystalGeneratorBlockEntity(generator.getBlockPos(), generator.getBlockState());
        back.setLevel(helper.getLevel());
        Levels.load(back, tag, registries);
        helper.assertTrue(back.burnLeft() == 777_000 && back.burning() == CrystalFuel.Kind.SHARD && !back.core() && fuel(back) == 1,
                "Loaded " + back.burnLeft() + " of " + back.burning());
        helper.succeed();
    }

    private static CrystalGeneratorBlockEntity reload(GameTestHelper helper, net.minecraft.nbt.CompoundTag tag) {
        var pos = helper.absolutePos(AT);
        var back = new CrystalGeneratorBlockEntity(pos, helper.getBlockState(AT));
        Levels.load(back, tag, helper.getLevel().registryAccess());
        // In the place of the one that was there, as when its chunk is read again.
        helper.getLevel().setBlockEntity(back);
        return back;
    }

    /** Saved and read again after every tick, each fuel still gives exactly what it is worth, and each piece is used once. */
    @GameTest(template = "test_empty")
    public static void fuelIsNeitherLostNorBurntTwiceOverSaves(GameTestHelper helper) {
        WrightsConfig.CRYSTAL_GENERATOR_SHARD_SECONDS.set(1);
        WrightsConfig.CRYSTAL_GENERATOR_CRYSTAL_SECONDS.set(1);
        try {
            for (var item : java.util.List.of(Items.AMETHYST_SHARD, Items.AMETHYST_BLOCK, ModItems.RESONANCE_CRYSTAL.get())) {
                var generator = generator(helper, AT);
                generator.fuel().setStackInSlot(0, new ItemStack(item, 3));
                long worth = 3 * CrystalLevels.energy(CrystalFuel.kind(new ItemStack(item)), 0);
                int ticks = 0;
                while (ticks < 400 && (generator.burnLeft() > 0 || fuel(generator) > 0)) {
                    tick(generator, 1);
                    ticks++;
                    long there = stored(generator) + generator.burnLeft() + fuel(generator) * (worth / 3);
                    helper.assertTrue(there == worth, item + ": after " + ticks + " ticks there is " + there + " of " + worth);
                    generator = reload(helper, generator.saveWithoutMetadata(helper.getLevel().registryAccess()));
                }
                helper.assertTrue(stored(generator) == worth && fuel(generator) == 0, item + " gave " + stored(generator) + " of " + worth);
                helper.getLevel().removeBlock(helper.absolutePos(AT), false);
                helper.killAllEntities();
            }
        } finally {
            WrightsConfig.CRYSTAL_GENERATOR_SHARD_SECONDS.set(30);
            WrightsConfig.CRYSTAL_GENERATOR_CRYSTAL_SECONDS.set(120);
        }
        helper.succeed();
    }

    /** What a large generator holds stays when it is read again, before it knows its owner's research. */
    @GameTest(template = "test_empty")
    public static void aFullTopLevelGeneratorKeepsItsPowerWhenItIsRead(GameTestHelper helper) {
        var generator = generator(helper, AT, player(helper, ALL_THREE));
        generator.fitCore();
        generator.buffer().set(100_000_000);
        generator = reload(helper, generator.saveWithoutMetadata(helper.getLevel().registryAccess()));
        helper.assertTrue(stored(generator) == 100_000_000 && generator.core(), "Read, it holds " + stored(generator));
        tick(generator, 1);
        helper.assertTrue(stored(generator) == 100_000_000 && generator.level() == 3 && generator.buffer().getMaxEnergyStored() == 100_000_000,
                "After a tick it holds " + stored(generator) + " at level " + generator.level());
        helper.succeed();
    }

    /** Broken by its upper block after it was saved and read: one generator, one core and the fuel in the slot, no more. */
    @GameTest(template = "test_empty")
    public static void breakingTheTopDropsTheCoreOnce(GameTestHelper helper) {
        var owner = player(helper, ALL_THREE);
        var generator = generator(helper, AT, owner);
        generator.fitCore();
        generator.fuel().setStackInSlot(0, new ItemStack(ModItems.RESONANCE_CRYSTAL.get(), 3));
        tick(generator, 1);
        reload(helper, generator.saveWithoutMetadata(helper.getLevel().registryAccess()));
        var pos = helper.absolutePos(AT);
        BlockState upper = helper.getBlockState(AT.above());
        upper.getBlock().playerWillDestroy(helper.getLevel(), pos.above(), upper, owner);
        helper.getLevel().removeBlock(pos.above(), false);
        var items = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2.0));
        var counts = new java.util.HashMap<net.minecraft.world.item.Item, Integer>();
        items.forEach(item -> counts.merge(item.getItem().getItem(), item.getItem().getCount(), Integer::sum));
        helper.assertTrue(counts.equals(java.util.Map.of(ModItems.OVERDRIVE_CORE.get(), 1, ModItems.RESONANCE_CRYSTAL.get(), 2, ModBlocks.CRYSTAL_GENERATOR_ITEM.get(), 1)),
                "It dropped " + counts);
        helper.succeed();
    }

    /** A copy with settings must not make a second core, or a second piece of fuel that burns. */
    @GameTest(template = "test_empty")
    public static void aCopyWithSettingsHasNoCoreAndNoFire(GameTestHelper helper) {
        var generator = generator(helper, AT, player(helper, ALL_THREE));
        generator.fitCore();
        generator.fuel().setStackInSlot(0, new ItemStack(ModItems.RESONANCE_CRYSTAL.get(), 2));
        tick(generator, 1);
        var registries = helper.getLevel().registryAccess();
        var settings = com.wrights.util.BlockEntityNbt.settings(generator.saveWithoutMetadata(registries));
        var copy = new CrystalGeneratorBlockEntity(generator.getBlockPos(), generator.getBlockState());
        Levels.load(copy, settings == null ? new net.minecraft.nbt.CompoundTag() : settings, registries);
        helper.assertTrue(!copy.core() && copy.burnLeft() == 0 && copy.burning() == null && fuel(copy) == 0 && stored(copy) == 0, "The copy got " + settings);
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
        generator.buffer().set(HOLDS);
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
        WrightsConfig.CRYSTAL_GENERATOR_SHARD_SECONDS.set(2);
        WrightsConfig.CRYSTAL_GENERATOR_BLOCK_SHARDS.set(9);
        WrightsConfig.CRYSTAL_GENERATOR_BUFFER_SECONDS.set(1);
        WrightsConfig.CRYSTAL_GENERATOR_CRYSTAL_FE_PER_TICK.set(700);
        try {
            generator.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_BLOCK));
            tick(generator, 1);
            helper.assertTrue(stored(generator) == 500 && generator.burnLeft() == 9 * 40 * 500 - 500 && generator.buffer().getMaxEnergyStored() == 14_000,
                    "Set to 500 it made " + stored(generator) + " and has " + generator.burnLeft() + " left");
            // A fuel that is switched off does not go in.
            WrightsConfig.CRYSTAL_GENERATOR_CRYSTAL_SECONDS.set(0);
            helper.assertTrue(!CrystalFuel.is(new ItemStack(ModItems.RESONANCE_CRYSTAL.get())), "A crystal that burns no time is fuel");
        } finally {
            WrightsConfig.CRYSTAL_GENERATOR_FE_PER_TICK.set(2_000);
            WrightsConfig.CRYSTAL_GENERATOR_SHARD_SECONDS.set(30);
            WrightsConfig.CRYSTAL_GENERATOR_BLOCK_SHARDS.set(4);
            WrightsConfig.CRYSTAL_GENERATOR_BUFFER_SECONDS.set(10);
            WrightsConfig.CRYSTAL_GENERATOR_CRYSTAL_FE_PER_TICK.set(10_000);
            WrightsConfig.CRYSTAL_GENERATOR_CRYSTAL_SECONDS.set(120);
        }
        helper.succeed();
    }

    /** A server that still had the old 4,000 for Resonance Overdrive gets the new 20,000 once; a number an admin chose stays. */
    @GameTest(template = "test_empty")
    public static void theOldOverdriveRateMovesUpOnce(GameTestHelper helper) {
        int flag = WrightsConfig.CRYSTAL_LEVELS.get();
        try {
            WrightsConfig.CRYSTAL_LEVELS.set(0);
            WrightsConfig.RESONANCE_OVERDRIVE_FE_PER_TICK.set(4_000);
            helper.assertTrue(WrightsConfig.movedCrystalLevels() && WrightsConfig.RESONANCE_OVERDRIVE_FE_PER_TICK.get() == 20_000 && WrightsConfig.CRYSTAL_LEVELS.get() == 1,
                    "4,000 became " + WrightsConfig.RESONANCE_OVERDRIVE_FE_PER_TICK.get());
            WrightsConfig.RESONANCE_OVERDRIVE_FE_PER_TICK.set(4_000);
            helper.assertTrue(!WrightsConfig.movedCrystalLevels() && WrightsConfig.RESONANCE_OVERDRIVE_FE_PER_TICK.get() == 4_000, "It was moved a second time");
            WrightsConfig.CRYSTAL_LEVELS.set(0);
            WrightsConfig.RESONANCE_OVERDRIVE_FE_PER_TICK.set(7_500);
            helper.assertTrue(WrightsConfig.movedCrystalLevels() && WrightsConfig.RESONANCE_OVERDRIVE_FE_PER_TICK.get() == 7_500, "A chosen number was changed");
        } finally {
            WrightsConfig.RESONANCE_OVERDRIVE_FE_PER_TICK.set(20_000);
            WrightsConfig.CRYSTAL_LEVELS.set(flag);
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
        helper.assertTrue(high.insertItem(0, new ItemStack(Items.COAL), false).getCount() == 1 && high.insertItem(0, new ItemStack(Items.AMETHYST_BLOCK), false).getCount() == 1
                && low.insertItem(0, new ItemStack(ModItems.RESONANCE_CRYSTAL.get()), false).getCount() == 1, "Something that is not a shard went in with the shards");
        helper.assertTrue(fuel(generator) == 16 && low.extractItem(0, 64, false).isEmpty() && fuel(generator) == 16, "A pipe took fuel out");
        generator.fuel().setStackInSlot(0, ItemStack.EMPTY);
        helper.assertTrue(high.insertItem(0, new ItemStack(ModItems.RESONANCE_CRYSTAL.get(), 5), false).isEmpty() && low.insertItem(0, new ItemStack(ModItems.RESONANCE_CRYSTAL.get(), 2), false).isEmpty()
                && fuel(generator) == 7 && generator.fuel().getStackInSlot(0).is(ModItems.RESONANCE_CRYSTAL.get()), "Resonance Crystals do not go in through a pipe");
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void aHopperFeedsItFromAbove(GameTestHelper helper) {
        var generator = generator(helper, AT);
        generator.buffer().set(HOLDS);
        helper.setBlock(AT.above(2), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        HopperBlockEntity hopper = WrightsGameTestsHelp.blockEntity(helper, AT.above(2));
        hopper.setItem(0, new ItemStack(ModItems.RESONANCE_CRYSTAL.get(), 3));
        helper.succeedWhen(() -> helper.assertTrue(fuel(generator) == 3 && generator.fuel().getStackInSlot(0).is(ModItems.RESONANCE_CRYSTAL.get()), "The hopper put in " + fuel(generator)));
    }

    /** A right-click by a player with that in the main hand, as the server does it. */
    private static void click(GameTestHelper helper, ServerPlayer player, ItemStack hand, BlockPos at) {
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, hand);
        var pos = helper.absolutePos(at);
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
        player.gameMode.useItemOn(player, helper.getLevel(), hand, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
    }

    /** One that writes down whether a window was opened for it. */
    private static final class Clicker extends FakePlayer {
        int opened;

        Clicker(GameTestHelper helper) {
            super(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Clicker"));
            gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        }

        @Override
        public java.util.OptionalInt openMenu(@org.jetbrains.annotations.Nullable net.minecraft.world.MenuProvider menu, java.util.function.Consumer<net.minecraft.network.RegistryFriendlyByteBuf> data) {
            opened++;
            return java.util.OptionalInt.empty();
        }
    }

    @GameTest(template = "test_empty")
    public static void aRightClickWithFuelPutsInWhatThereIsRoomFor(GameTestHelper helper) {
        var generator = generator(helper, AT);
        var player = new Clicker(helper);
        var shards = new ItemStack(Items.AMETHYST_SHARD, 40);
        click(helper, player, shards, AT);
        helper.assertTrue(fuel(generator) == 40 && player.getMainHandItem().isEmpty() && player.opened == 0,
                fuel(generator) + " went in, " + player.getMainHandItem().getCount() + " left, windows " + player.opened);
        // On its upper block, with more than there is room for.
        click(helper, player, new ItemStack(Items.AMETHYST_SHARD, 40), AT.above());
        helper.assertTrue(fuel(generator) == 64 && player.getMainHandItem().getCount() == 16 && player.opened == 0,
                fuel(generator) + " are in, " + player.getMainHandItem().getCount() + " left, windows " + player.opened);
        // Full, and another fuel than the one that is in: the window, and nothing moves.
        click(helper, player, player.getMainHandItem(), AT);
        helper.assertTrue(fuel(generator) == 64 && player.getMainHandItem().getCount() == 16 && player.opened == 1, "Full: windows " + player.opened);
        click(helper, player, new ItemStack(ModItems.RESONANCE_CRYSTAL.get(), 5), AT);
        helper.assertTrue(fuel(generator) == 64 && player.getMainHandItem().getCount() == 5 && player.opened == 2, "Another fuel: windows " + player.opened);
        for (ItemStack fuel : new ItemStack[] {new ItemStack(ModItems.RESONANCE_CRYSTAL.get(), 5), new ItemStack(Items.AMETHYST_BLOCK, 5)}) {
            generator.fuel().setStackInSlot(0, ItemStack.EMPTY);
            click(helper, player, fuel.copy(), AT);
            helper.assertTrue(generator.fuel().getStackInSlot(0).is(fuel.getItem()) && fuel(generator) == 5 && player.getMainHandItem().isEmpty() && player.opened == 2, fuel + " did not go in");
        }
        helper.assertTrue(helper.getBlockState(AT.north()).isAir(), "The Amethyst Block was placed");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aRightClickWithoutFuelOpensTheWindow(GameTestHelper helper) {
        var generator = generator(helper, AT);
        var player = new Clicker(helper);
        click(helper, player, new ItemStack(Items.COAL, 8), AT);
        helper.assertTrue(player.opened == 1 && player.getMainHandItem().getCount() == 8 && fuel(generator) == 0, "Coal: windows " + player.opened);
        click(helper, player, ItemStack.EMPTY, AT.above());
        helper.assertTrue(player.opened == 2 && fuel(generator) == 0, "An empty hand: windows " + player.opened);
        helper.succeed();
    }

    /** As the game's own blocks do it: a creative player fills it up and keeps what is in the hand. */
    @GameTest(template = "test_empty")
    public static void aCreativePlayerKeepsTheFuelInTheHand(GameTestHelper helper) {
        var generator = generator(helper, AT);
        var player = new Clicker(helper);
        player.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.CREATIVE);
        click(helper, player, new ItemStack(Items.AMETHYST_SHARD, 10), AT);
        helper.assertTrue(fuel(generator) == 10 && player.getMainHandItem().getCount() == 10 && player.opened == 0, fuel(generator) + " went in, " + player.getMainHandItem().getCount() + " in the hand");
        helper.succeed();
    }

    // ------------------------------------------------------------------ window, saving, research

    @GameTest(template = "test_empty")
    public static void theWindowShowsItAndShiftClickFuelsIt(GameTestHelper helper) {
        var owner = stronger(player(helper));
        var generator = generator(helper, AT, owner);
        var menu = new CrystalGeneratorMenu(1, owner.getInventory(), generator);
        owner.getInventory().setItem(9, new ItemStack(Items.AMETHYST_SHARD, 8));
        owner.getInventory().setItem(10, new ItemStack(Items.COAL, 8));
        menu.quickMoveStack(owner, CrystalGeneratorMenu.PLAYER_INV_START);
        menu.quickMoveStack(owner, CrystalGeneratorMenu.PLAYER_INV_START + 1);
        helper.assertTrue(fuel(generator) == 8 && owner.getInventory().getItem(10).getCount() == 8 || owner.getInventory().countItem(Items.COAL) == 8 && fuel(generator) == 8,
                "Shift-click put in " + fuel(generator));
        tick(generator, 2);
        menu.broadcastChanges();
        helper.assertTrue(menu.state() == State.BURNING && menu.overdrive() && menu.level() == 2 && menu.energy() == 40_000 && menu.burn() > 0.9F
                && menu.burning() == CrystalFuel.Kind.SHARD && menu.seconds() == 30 && !menu.coreMissing(), "The window says " + menu.state() + ", " + menu.energy() + ", " + menu.seconds() + " s");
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
        Levels.load(back, generator.saveWithoutMetadata(registries), registries);
        helper.assertTrue(stored(back) == 20_000 && back.burnLeft() == SHARD - 20_000 && fuel(back) == 6 && generator.owner().equals(back.owner())
                && back.burning() == CrystalFuel.Kind.SHARD && !back.core(),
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

    @GameTest(template = "test_empty")
    public static void thePartAndTheCableAreBehindTheirProjects(GameTestHelper helper) {
        var core = new ItemStack(ModItems.OVERDRIVE_CORE.get());
        var cable = new ItemStack(ModBlocks.RESONANCE_CABLE_ITEM.get());
        helper.assertTrue(ResearchCrafting.nodeFor(core) == ResearchNode.STRONGER_OVERDRIVE && ResearchCrafting.nodeFor(cable) == ResearchNode.RESONANCE_OVERDRIVE_1,
                "They are behind " + ResearchCrafting.nodeFor(core) + " and " + ResearchCrafting.nodeFor(cable));
        helper.assertTrue(ResearchCrafting.lockedFor(player(helper), cable, null) == ResearchNode.RESONANCE_OVERDRIVE_1
                && ResearchCrafting.lockedFor(player(helper, ResearchNode.RESONANCE_OVERDRIVE_1), cable, null) == null, "Resonance Overdrive does not open the cable");
        helper.assertTrue(ResearchCrafting.lockedFor(stronger(player(helper)), core, null) == ResearchNode.STRONGER_OVERDRIVE
                && ResearchCrafting.lockedFor(player(helper, ALL_THREE), core, null) == null, "The second level of Stronger Overdrive does not open the core");
        var recipes = helper.getLevel().getRecipeManager();
        helper.assertTrue(recipes.byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "resonance_cable")).isPresent()
                && recipes.byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "assembler/overdrive_core")).isPresent(), "A recipe is missing");
        helper.succeed();
    }
}
