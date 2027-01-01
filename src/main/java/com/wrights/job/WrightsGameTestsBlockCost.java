package com.wrights.job;

import com.mojang.authlib.GameProfile;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.Loadout;
import com.wrights.schematic.Requirements;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.util.BlockCost;
import com.wrights.util.BlockFilters;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A block costs as many items as it gives back, so nothing can be made by building it. */
@GameTestHolder("wrights")
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsBlockCost {
    private static final BlockState SLABS = Blocks.STONE_BRICK_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE);
    private static final BlockState CANDLES = Blocks.WHITE_CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 4);

    private WrightsGameTestsBlockCost() {
    }

    /** A Scout's port with a barrel, and one place to work on. */
    static final class Rig {
        final GameTestHelper helper;
        final ServerLevel level;
        final ServerPlayer player;
        final BlockPos target;
        final BlockPos supplies;
        final Container chest;
        final BuildJob.Hand hand = new BuildJob.Hand();

        Rig(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "Builder"));
            BlockPos home = helper.absolutePos(new BlockPos(0, 2, 0));
            supplies = helper.absolutePos(new BlockPos(1, 2, 0));
            target = helper.absolutePos(new BlockPos(4, 2, 4));
            ground(Blocks.STONE);
            level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
            level.setBlockAndUpdate(supplies, Blocks.BARREL.defaultBlockState());
            var port = (WrightportBlockEntity) level.getBlockEntity(home);
            port.setSupplyChest(supplies);
            port.energyStorage().loadAmount(5000);
            chest = (Container) level.getBlockEntity(supplies);
            hand.homePort = home;
            hand.fit(Loadout.SCOUT);
        }

        void ground(Block block) {
            level.setBlock(target, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlockAndUpdate(target.below(), block.defaultBlockState());
        }

        void stock(Item item, int count) {
            chest.clearContent();
            chest.setItem(0, new ItemStack(item, count));
        }

        BuildJob job(boolean exchange) {
            return job(exchange, false);
        }

        BuildJob job(boolean exchange, boolean voids) {
            var job = BuildJob.shape(player.getUUID(), UUID.randomUUID(), level.dimension(), target, target);
            job.setShapeStream(0, 1, 1, 1, 0, 0, 0, false, target, "", 0, 0, 0L, exchange, "");
            job.setPasteOptions(false, voids, voids, false);
            job.setSupply(supplies, level.dimension());
            return job;
        }

        JobManager.PlaceResult put(BuildJob job, BlockState state) {
            return CellPlacement.placeOne(level, player, job, target, entry(state), true, hand);
        }

        boolean undo(BuildJob job) {
            return job.beginUndo() && JobManager.removeOne(level, player, SchematicLibrary.get(level.getServer()), job, hand, target, job.pollRefund(), true);
        }

        BlockState there() {
            return level.getBlockState(target);
        }

        void check(boolean right, String wrong) {
            helper.assertTrue(right, wrong + ". There is " + there() + " and the chest holds " + held());
        }

        private String held() {
            var held = new ArrayList<String>();
            for (int i = 0; i < chest.getContainerSize(); i++) {
                if (!chest.getItem(i).isEmpty()) {
                    held.add(chest.getItem(i).toString());
                }
            }
            return held.toString();
        }
    }

    private static Schematic.Entry entry(BlockState state) {
        return new Schematic.Entry((short) 0, (short) 0, (short) 0, state, false);
    }

    private static int own(Rig rig, BlockState state, Item item, ItemStack tool) {
        return Block.getDrops(state, rig.level, rig.target, null, null, tool).stream().filter(drop -> drop.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    private static double average(Rig rig, BlockState state, Item item, ItemStack tool) {
        int sum = 0;
        for (int i = 0; i < 500; i++) {
            sum += own(rig, state, item, tool);
        }
        return sum / 500.0;
    }

    /** Every state of every Minecraft block, broken by hand, with silk touch and with shears. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void noBlockGivesMoreOfItselfThanItCosts(GameTestHelper helper) {
        var rig = new Rig(helper);
        List<ItemStack> tools = List.of(ItemStack.EMPTY, JobManager.silkTouchPick(rig.level.getServer()), new ItemStack(Items.SHEARS));
        List<String> wrong = new ArrayList<>();
        int looked = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("minecraft")) {
                continue;
            }
            for (BlockState copied : block.getStateDefinition().getPossibleStates()) {
                Item item = BlockFilters.payment(copied);
                if (item == null || BlockFilters.isFluid(copied) || !BlockFilters.canCopy(rig.level, rig.target, copied, false, true)) {
                    continue;
                }
                looked++;
                BlockState placed = BlockCost.placed(copied);
                helper.assertTrue(BlockFilters.payment(placed) == item, copied + " is placed as " + placed);
                for (ItemStack tool : tools) {
                    int most = 0;
                    for (int i = 0; i < 4; i++) {
                        most = Math.max(most, own(rig, placed, item, tool));
                    }
                    // A young stem gives two seeds now and then, but far less than one on average.
                    if (most > BlockCost.count(placed) && average(rig, placed, item, tool) > BlockCost.count(placed)) {
                        wrong.add(copied + " costs " + BlockCost.count(placed) + " and gives " + most);
                        break;
                    }
                }
            }
        }
        helper.assertTrue(looked > 1000, "Only " + looked + " were looked at");
        helper.assertTrue(wrong.isEmpty(), wrong.size() + " of " + looked + " give too much: " + wrong.subList(0, Math.min(12, wrong.size())));
        helper.succeed();
    }

    /** What is paid is what comes back, and one too few pays for nothing. */
    @GameTest(template = "test_empty")
    public static void severalInOneBlockArePaidForAndComeBack(GameTestHelper helper) {
        var rig = new Rig(helper);
        Map<BlockState, Integer> costs = Map.of(SLABS, 2, SLABS.setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP), 1, CANDLES, 4,
                Blocks.SEA_PICKLE.defaultBlockState().setValue(BlockStateProperties.PICKLES, 3).setValue(BlockStateProperties.WATERLOGGED, false), 3,
                Blocks.SNOW.defaultBlockState().setValue(BlockStateProperties.LAYERS, 8), 8, Blocks.BRICKS.defaultBlockState(), 1);
        costs.forEach((state, cost) -> {
            Item item = BlockFilters.payment(state);
            rig.ground(Blocks.STONE);
            if (cost > 1) {
                rig.stock(item, cost - 1);
                rig.check(rig.put(rig.job(false), state) == JobManager.PlaceResult.WAIT && rig.there().isAir() && rig.chest.countItem(item) == cost - 1,
                        state + " was built with one too few");
            }
            rig.stock(item, 10);
            var job = rig.job(false);
            rig.check(rig.put(job, state) == JobManager.PlaceResult.DONE && rig.there().equals(state) && rig.chest.countItem(item) == 10 - cost,
                    state + " did not cost " + cost);
            rig.check(rig.undo(job) && rig.there().isAir() && rig.chest.countItem(item) == 10, "Undo of " + state + " did not give back " + cost);
        });
        helper.succeed();
    }

    /** Swapped for glass and back again, again and again. */
    @GameTest(template = "test_empty")
    public static void swapAndUndoMakesNothing(GameTestHelper helper) {
        var rig = new Rig(helper);
        rig.level.setBlockAndUpdate(rig.target, SLABS);
        rig.stock(Items.GLASS, 1);
        for (int i = 0; i < 5; i++) {
            var job = rig.job(true);
            rig.check(rig.put(job, Blocks.GLASS.defaultBlockState()) == JobManager.PlaceResult.DONE && rig.chest.countItem(Items.STONE_BRICK_SLAB) == 2
                    && rig.chest.countItem(Items.GLASS) == 0, "Swap " + i + " is wrong");
            rig.check(rig.undo(job) && rig.there().equals(SLABS) && rig.chest.countItem(Items.STONE_BRICK_SLAB) == 0 && rig.chest.countItem(Items.GLASS) == 1,
                    "Undo " + i + " is wrong");
        }
        helper.succeed();
    }

    /** From 26.1 the game shows nothing that lies in a chunk until it has been there for a tick, but what comes off a block is known. */
    @GameTest(template = "test_empty")
    public static void whatComesOffIsFoundInAChunkThatWasJustLoaded(GameTestHelper helper) {
        var rig = new Rig(helper);
        BlockPos far = rig.target.offset(5000, 20, 0);
        rig.level.getChunkAt(far);
        rig.level.setBlockAndUpdate(far, SLABS);
        List<ItemStack> got = com.wrights.blueprint.MirrorLaunch.harvest(rig.player, rig.level, far, ItemStack.EMPTY, false, false);
        rig.check(got.size() == 1 && got.getFirst().is(Items.STONE_BRICK_SLAB) && got.getFirst().getCount() == 2, "It gave " + got);
        helper.succeed();
    }

    /** With one slab gone the old block cannot be put back, and nothing is lost. */
    @GameTest(template = "test_empty")
    public static void undoOfASwapNeedsBothSlabs(GameTestHelper helper) {
        var rig = new Rig(helper);
        rig.level.setBlockAndUpdate(rig.target, SLABS);
        rig.stock(Items.GLASS, 1);
        var job = rig.job(true);
        rig.put(job, Blocks.GLASS.defaultBlockState());
        rig.chest.clearContent();
        rig.chest.setItem(0, new ItemStack(Items.STONE_BRICK_SLAB));
        rig.check(!rig.undo(job) && rig.there().is(Blocks.GLASS) && rig.chest.countItem(Items.STONE_BRICK_SLAB) == 1, "One slab paid for two");
        helper.succeed();
    }

    /** What grew or was filled in is not paid for by the item, so it is not copied. */
    @GameTest(template = "test_empty")
    public static void cropsArePlantedAndContainersAreEmpty(GameTestHelper helper) {
        var rig = new Rig(helper);
        Map<BlockState, BlockState> grown = Map.of(
                Blocks.WHEAT.defaultBlockState().setValue(BlockStateProperties.AGE_7, 7), Blocks.WHEAT.defaultBlockState(),
                Blocks.CARROTS.defaultBlockState().setValue(BlockStateProperties.AGE_7, 7), Blocks.CARROTS.defaultBlockState(),
                Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(BlockStateProperties.AGE_3, 3), Blocks.SWEET_BERRY_BUSH.defaultBlockState(),
                Blocks.LAVA_CAULDRON.defaultBlockState(), Blocks.CAULDRON.defaultBlockState(),
                Blocks.COMPOSTER.defaultBlockState().setValue(BlockStateProperties.LEVEL_COMPOSTER, 8), Blocks.COMPOSTER.defaultBlockState(),
                Blocks.RESPAWN_ANCHOR.defaultBlockState().setValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES, 4), Blocks.RESPAWN_ANCHOR.defaultBlockState());
        grown.forEach((copied, placed) -> {
            Item item = BlockFilters.payment(copied);
            rig.ground(copied.is(Blocks.SWEET_BERRY_BUSH) ? Blocks.GRASS_BLOCK : copied.is(Blocks.WHEAT) || copied.is(Blocks.CARROTS) ? Blocks.FARMLAND : Blocks.STONE);
            rig.stock(item, 2);
            var job = rig.job(false);
            rig.check(rig.put(job, copied) == JobManager.PlaceResult.DONE && rig.there().equals(placed) && rig.chest.countItem(item) == 1, copied + " was not placed as " + placed);
            rig.check(job.isSettled((short) 0, (short) 0, (short) 0) && WorkPicker.satisfied(rig.level, job, entry(copied)), copied + " would be built again");
        });
        // One that grows there already is not paid for again.
        rig.ground(Blocks.FARMLAND);
        rig.level.setBlock(rig.target, Blocks.WHEAT.defaultBlockState().setValue(BlockStateProperties.AGE_7, 3), Block.UPDATE_CLIENTS);
        rig.stock(Items.WHEAT_SEEDS, 2);
        var job = rig.job(false);
        BlockState ripe = Blocks.WHEAT.defaultBlockState().setValue(BlockStateProperties.AGE_7, 7);
        rig.check(rig.put(job, ripe) == JobManager.PlaceResult.DONE && rig.there().getValue(BlockStateProperties.AGE_7) == 3 && rig.chest.countItem(Items.WHEAT_SEEDS) == 2
                && WorkPicker.satisfied(rig.level, job, entry(ripe)), "Growing wheat was planted again");
        helper.succeed();
    }

    /** Creative pays nothing, and gets the blueprint as it is. */
    @GameTest(template = "test_empty")
    public static void creativeCopiesExactly(GameTestHelper helper) {
        var rig = new Rig(helper);
        rig.player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
        for (BlockState state : List.of(SLABS, CANDLES, Blocks.LAVA_CAULDRON.defaultBlockState(), Blocks.COMPOSTER.defaultBlockState().setValue(BlockStateProperties.LEVEL_COMPOSTER, 8))) {
            rig.ground(Blocks.STONE);
            rig.check(rig.put(rig.job(false), state) == JobManager.PlaceResult.DONE && rig.there().equals(state), state + " was changed");
        }
        rig.player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        helper.succeed();
    }

    /** Jobs saved before this paid one for a double slab. They get one back. */
    @GameTest(template = "test_empty")
    public static void oldJobsGetBackWhatTheyPaid(GameTestHelper helper) {
        var rig = new Rig(helper);
        rig.level.setBlockAndUpdate(rig.target, SLABS);
        var refund = BuildJob.Refund.load(new BuildJob.Refund((short) 0, (short) 0, (short) 0, SLABS, true).save(), rig.level.holderLookup(Registries.BLOCK), Integer.MAX_VALUE);
        rig.chest.clearContent();
        rig.check(JobManager.removeOne(rig.level, rig.player, SchematicLibrary.get(rig.level.getServer()), rig.job(false), rig.hand, rig.target, refund, true)
                && rig.there().isAir() && rig.chest.countItem(Items.STONE_BRICK_SLAB) == 1, "An old job got more than it paid");
        helper.succeed();
    }

    /** Somebody put in another candle, so the block is no longer the one that was paid for. */
    @GameTest(template = "test_empty")
    public static void undoLeavesABlockThatGotMore(GameTestHelper helper) {
        var rig = new Rig(helper);
        rig.stock(Items.WHITE_CANDLE, 2);
        var job = rig.job(false);
        rig.put(job, CANDLES.setValue(BlockStateProperties.CANDLES, 2));
        rig.level.setBlockAndUpdate(rig.target, CANDLES.setValue(BlockStateProperties.CANDLES, 3));
        rig.check(rig.undo(job) && rig.there().is(Blocks.WHITE_CANDLE) && rig.chest.countItem(Items.WHITE_CANDLE) == 0 && job.left() == 1, "The third candle was lost");
        helper.succeed();
    }

    /** The material list says what will be spent, and no wright comes for a double slab with one in stock. */
    @GameTest(template = "test_empty")
    public static void theListAndTheCrewCountThemAll(GameTestHelper helper) {
        var rig = new Rig(helper);
        var schematic = new Schematic(UUID.randomUUID(), 1, 1, 1, List.of(entry(SLABS)));
        var costs = Requirements.of(schematic, 0, 0, 0, false, false, false, false);
        rig.check(costs.size() == 1 && costs.getFirst().count() == 2, "The list says " + costs);
        var job = rig.job(false);
        rig.stock(Items.STONE_BRICK_SLAB, 1);
        var owed = new DroneFleet.Owed();
        owed.items.add(Items.STONE_BRICK_SLAB);
        owed.least.put(Items.STONE_BRICK_SLAB, 2);
        rig.check(!owed.allows(rig.player, rig.level, job, rig.hand.homePort) && !WorkPicker.canPay(rig.player, rig.level, job, rig.hand, entry(SLABS)), "One slab is enough");
        rig.stock(Items.STONE_BRICK_SLAB, 2);
        rig.check(owed.allows(rig.player, rig.level, job, rig.hand.homePort) && WorkPicker.canPay(rig.player, rig.level, job, rig.hand, entry(SLABS)), "Two slabs are not enough");
        helper.succeed();
    }
}
