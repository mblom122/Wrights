package com.wrights.job;

import com.wrights.job.WrightsGameTestsBlockCost.Rig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** A swap leaves what hangs on the block, and what the new block can't carry is not lost. */
@GameTestHolder("wrights")
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsSwapInPlace {
    private static final BlockState LEAVES = Blocks.OAK_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true);

    private WrightsGameTestsSwapInPlace() {
    }

    /** A torch, a lever, a sign with words and redstone on the block. All but the redstone hang on its sides. */
    private static Map<BlockPos, BlockState> hang(Rig rig, Block on) {
        rig.ground(Blocks.STONE);
        rig.level.setBlockAndUpdate(rig.target, on.defaultBlockState());
        rig.level.setBlockAndUpdate(rig.target.east(), Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.EAST));
        rig.level.setBlockAndUpdate(rig.target.west(), Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.WALL).setValue(LeverBlock.FACING, Direction.WEST));
        rig.level.setBlockAndUpdate(rig.target.south(), Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.SOUTH));
        rig.level.setBlockAndUpdate(rig.target.above(), Blocks.REDSTONE_WIRE.defaultBlockState());
        var sign = (SignBlockEntity) rig.level.getBlockEntity(rig.target.south());
        sign.setText(sign.getFrontText().setMessage(0, Component.literal("Home")), true);
        litter(rig).forEach(ItemEntity::discard);
        orbs(rig).forEach(ExperienceOrb::discard);
        return Map.of(rig.target.east(), rig.level.getBlockState(rig.target.east()), rig.target.west(), rig.level.getBlockState(rig.target.west()),
                rig.target.south(), rig.level.getBlockState(rig.target.south()), rig.target.above(), rig.level.getBlockState(rig.target.above()));
    }

    private static List<ItemEntity> litter(Rig rig) {
        return rig.level.getEntitiesOfClass(ItemEntity.class, new AABB(rig.target).inflate(4));
    }

    private static List<ExperienceOrb> orbs(Rig rig) {
        return rig.level.getEntitiesOfClass(ExperienceOrb.class, new AABB(rig.target).inflate(4));
    }

    private static boolean asBefore(Rig rig, Map<BlockPos, BlockState> hung) {
        boolean words = rig.level.getBlockEntity(rig.target.south()) instanceof SignBlockEntity sign && sign.getFrontText().getMessage(0, false).getString().equals("Home");
        return words && hung.entrySet().stream().allMatch(each -> rig.level.getBlockState(each.getKey()).equals(each.getValue()));
    }

    private static void holds(Rig rig, Map<Item, Integer> all, String when) {
        int count = 0;
        for (int slot = 0; slot < rig.chest.getContainerSize(); slot++) {
            count += rig.chest.getItem(slot).getCount();
        }
        rig.check(all.entrySet().stream().allMatch(each -> rig.chest.countItem(each.getKey()) == each.getValue())
                && count == all.values().stream().mapToInt(Integer::intValue).sum(), "Not " + all + " " + when);
        rig.check(litter(rig).isEmpty(), "Something lies on the ground " + when);
    }

    /** Stone for bricks and back. */
    @GameTest(template = "test_empty")
    public static void whatHangsOnASwappedBlockStays(GameTestHelper helper) {
        var rig = new Rig(helper);
        for (boolean voids : new boolean[] {false, true}) {
            var hung = hang(rig, Blocks.STONE);
            rig.stock(Items.BRICKS, 1);
            var job = rig.job(true, voids);
            rig.check(rig.put(job, Blocks.BRICKS.defaultBlockState()) == JobManager.PlaceResult.DONE && rig.there().is(Blocks.BRICKS), "Not swapped");
            rig.check(asBefore(rig, hung), "Something came off, void " + voids);
            holds(rig, voids ? Map.of() : Map.of(Items.COBBLESTONE, 1), "after the swap");
            rig.stock(Items.STONE, 1);
            rig.check(rig.undo(job) && rig.there().is(Blocks.STONE) && asBefore(rig, hung), "Something came off when undone, void " + voids);
        }
        helper.succeed();
    }

    /** Leaves carry no torch, lever or redstone. */
    @GameTest(template = "test_empty")
    public static void whatTheNewBlockCannotCarryIsReturned(GameTestHelper helper) {
        var rig = new Rig(helper);
        for (boolean voids : new boolean[] {false, true}) {
            hang(rig, Blocks.STONE);
            rig.level.setBlockAndUpdate(rig.target.south(), Blocks.AIR.defaultBlockState());
            litter(rig).forEach(ItemEntity::discard);
            rig.stock(Items.OAK_LEAVES, 1);
            rig.check(rig.put(rig.job(true, voids), LEAVES) == JobManager.PlaceResult.DONE && rig.there().is(Blocks.OAK_LEAVES), "Not swapped");
            rig.check(rig.level.getBlockState(rig.target.east()).isAir() && rig.level.getBlockState(rig.target.west()).isAir() && rig.level.getBlockState(rig.target.above()).isAir(), "Something hangs on nothing");
            holds(rig, voids ? Map.of() : Map.of(Items.COBBLESTONE, 1, Items.TORCH, 1, Items.LEVER, 1, Items.REDSTONE, 1), "with void " + voids);
        }
        helper.succeed();
    }

    /** Another mod lets the old block go but not the new one come. Then nothing has happened, not even a bit of experience. */
    @GameTest(template = "test_empty")
    public static void aRefusedSwapChangesNothing(GameTestHelper helper) {
        var rig = new Rig(helper);
        Consumer<BlockEvent.EntityPlaceEvent> refuse = event -> {
            if (event.getPos().equals(rig.target)) {
                event.setCanceled(true);
            }
        };
        for (BlockState wanted : List.of(Blocks.BRICKS.defaultBlockState(), LEAVES, Blocks.SAND.defaultBlockState())) {
            for (boolean voids : new boolean[] {false, true}) {
                var hung = hang(rig, Blocks.DIAMOND_ORE);
                rig.stock(wanted.getBlock().asItem(), 1);
                NeoForge.EVENT_BUS.addListener(BlockEvent.EntityPlaceEvent.class, refuse);
                try {
                    for (int i = 0; i < 5; i++) {
                        rig.put(rig.job(true, voids), wanted);
                    }
                } finally {
                    NeoForge.EVENT_BUS.unregister(refuse);
                }
                String when = "after " + wanted.getBlock() + " was refused, void " + voids;
                rig.check(rig.there().is(Blocks.DIAMOND_ORE) && asBefore(rig, hung), "Something is gone " + when);
                holds(rig, Map.of(wanted.getBlock().asItem(), 1), when);
                rig.check(orbs(rig).isEmpty(), "Free experience " + when);
            }
        }
        // When it is let through, the experience comes once.
        hang(rig, Blocks.DIAMOND_ORE);
        rig.stock(Items.BRICKS, 1);
        rig.put(rig.job(true), Blocks.BRICKS.defaultBlockState());
        rig.check(rig.chest.countItem(Items.DIAMOND) == 1 && !orbs(rig).isEmpty(), "No diamond or no experience");
        helper.succeed();
    }

    /** One sign under another, and both halves of a door. */
    @GameTest(template = "test_empty")
    public static void chainsAndHalvesComeBackWhole(GameTestHelper helper) {
        var rig = new Rig(helper);
        rig.level.setBlock(rig.target.below(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        rig.level.setBlockAndUpdate(rig.target, Blocks.STONE.defaultBlockState());
        rig.level.setBlockAndUpdate(rig.target.below(), Blocks.OAK_HANGING_SIGN.defaultBlockState());
        rig.level.setBlockAndUpdate(rig.target.below(2), Blocks.OAK_HANGING_SIGN.defaultBlockState());
        rig.stock(Items.OAK_LEAVES, 1);
        rig.put(rig.job(true), LEAVES);
        boolean stay = rig.level.getBlockState(rig.target.below()).is(Blocks.OAK_HANGING_SIGN);
        int back = rig.chest.countItem(Items.OAK_HANGING_SIGN);
        rig.check(rig.there().is(Blocks.OAK_LEAVES) && back == (stay ? 0 : 2), "Of the two signs came " + back + ", still there: " + stay);
        rig.level.setBlock(rig.target.below(2), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        for (int half = 0; half < 2; half++) {
            BlockPos lower = rig.target.below(half);
            rig.level.setBlock(rig.target.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            rig.level.setBlock(rig.target, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            rig.level.setBlockAndUpdate(lower.below(), Blocks.STONE.defaultBlockState());
            rig.level.setBlock(lower, Blocks.OAK_DOOR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            rig.level.setBlock(lower.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            litter(rig).forEach(ItemEntity::discard);
            rig.stock(Items.BRICKS, 1);
            rig.put(rig.job(true), Blocks.BRICKS.defaultBlockState());
            rig.check(rig.there().is(Blocks.BRICKS) && !rig.level.getBlockState(half == 0 ? rig.target.above() : lower).is(Blocks.OAK_DOOR), "Half a door is left, half " + half);
            holds(rig, Map.of(Items.OAK_DOOR, 1), "with half " + half);
        }
        helper.succeed();
    }

    /** A banner with a name would lose it, so its block is swapped only for one that carries it. */
    @GameTest(template = "test_empty")
    public static void aNamedBannerStaysOnItsBlock(GameTestHelper helper) {
        var rig = new Rig(helper);
        rig.level.setBlockAndUpdate(rig.target, Blocks.STONE.defaultBlockState());
        rig.level.setBlockAndUpdate(rig.target.above(), Blocks.RED_BANNER.defaultBlockState());
        ItemStack banner = new ItemStack(Items.RED_BANNER);
        banner.set(DataComponents.CUSTOM_NAME, Component.literal("Ours"));
        ((BannerBlockEntity) rig.level.getBlockEntity(rig.target.above())).applyComponentsFromItemStack(banner);
        BlockEntity named = rig.level.getBlockEntity(rig.target.above());
        rig.stock(Items.WHITE_CARPET, 1);
        rig.put(rig.job(true), Blocks.WHITE_CARPET.defaultBlockState());
        rig.check(rig.there().is(Blocks.STONE) && rig.chest.countItem(Items.WHITE_CARPET) == 1, "The banner lost its block");
        rig.stock(Items.BRICKS, 1);
        rig.put(rig.job(true), Blocks.BRICKS.defaultBlockState());
        rig.check(rig.there().is(Blocks.BRICKS) && rig.level.getBlockEntity(rig.target.above()) == named, "The banner kept its block, or is another");
        helper.succeed();
    }

    /** Farmland under a gate turns into dirt under a stone. It does not go. */
    @GameTest(template = "test_empty")
    public static void farmlandUnderASwapIsNotTaken(GameTestHelper helper) {
        var rig = new Rig(helper);
        rig.ground(Blocks.FARMLAND);
        rig.level.setBlockAndUpdate(rig.target, Blocks.OAK_FENCE_GATE.defaultBlockState());
        rig.stock(Items.STONE, 1);
        rig.put(rig.job(true, true), Blocks.STONE.defaultBlockState());
        BlockState below = rig.level.getBlockState(rig.target.below());
        rig.check(rig.there().is(Blocks.STONE) && (below.is(Blocks.FARMLAND) || below.is(Blocks.DIRT)), "Under it is " + below);
        helper.succeed();
    }
}
