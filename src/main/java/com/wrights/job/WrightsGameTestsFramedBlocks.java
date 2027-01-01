package com.wrights.job;

import com.wrights.job.WrightsGameTestsBlockCost.Rig;
import com.wrights.platform.Ids;
import com.wrights.platform.Levels;
import com.wrights.platform.Nbt;
import com.wrights.schematic.Schematic;
import com.wrights.util.BlockEntityNbt;
import com.wrights.util.BlockFilters;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.stream.Stream;

/** All that a copied framed block gives back when it is broken has been paid for. */
@GameTestHolder("wrights")
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsFramedBlocks {
    private static final int STOCK = 20;

    private WrightsGameTestsFramedBlocks() {
    }

    @GameTest(template = "test_empty")
    public static void aCopiedFramedBlockGivesBackNoMoreThanItCost(GameTestHelper helper) {
        if (!ModList.get().isLoaded("framedblocks")) {
            helper.succeed();
            return;
        }
        Rig rig = new Rig(helper);
        for (String id : List.of("framed_cube", "framed_double_slab")) {
            BlockState state = Ids.block(ResourceLocation.parse("framedblocks:" + id)).defaultBlockState();
            rig.level.setBlock(rig.target, state, Block.UPDATE_ALL);
            CompoundTag dressed = new CompoundTag();
            dressed.put("camo", camo(Blocks.DIAMOND_BLOCK));
            dressed.put("camo_two", camo(Blocks.GOLD_BLOCK));
            for (String put : List.of("glowing", "intangible", "reinforced", "emissive")) {
                dressed.putBoolean(put, true);
            }
            dressed.putString("overlay", "framedblocks:black_carpet");
            var entity = rig.level.getBlockEntity(rig.target);
            Levels.load(entity, dressed, rig.level.registryAccess());
            // What the version of the mod that is here knows of.
            CompoundTag raw = entity.saveWithoutMetadata(rig.level.registryAccess());
            rig.check(Nbt.getBoolean(raw, "reinforced") && Nbt.contains(raw, "camo", net.minecraft.nbt.Tag.TAG_COMPOUND), id + " did not take it: " + raw);
            clear(rig);

            List<Item> stock = Stream.concat(Stream.of(BlockFilters.payment(state), Items.DIAMOND_BLOCK, Items.GOLD_BLOCK, Items.GLOWSTONE_DUST, Items.BLACK_CARPET),
                    Stream.of("phantom_paste", "framed_reinforcement", "glow_paste").map(name -> ResourceLocation.parse("framedblocks:" + name))
                            .filter(BuiltInRegistries.ITEM::containsKey).map(Ids::item)).toList();
            rig.chest.clearContent();
            for (int i = 0; i < stock.size(); i++) {
                rig.chest.setItem(i, new ItemStack(stock.get(i), STOCK));
            }
            var job = rig.job(false);
            job.setPasteOptions(false, false, false, false, true, true, false);
            CellPlacement.placeOne(rig.level, rig.player, job, rig.target, new Schematic.Entry((short) 0, (short) 0, (short) 0, state, false, BlockEntityNbt.settings(raw), false), true, rig.hand);
            rig.check(rig.there().is(state.getBlock()), id + " was not placed: " + rig.there());
            rig.check(STOCK - rig.chest.countItem(Items.DIAMOND_BLOCK) == 1, id + " did not cost what it looks like");

            rig.level.destroyBlock(rig.target, true);
            List<ItemStack> back = rig.level.getEntitiesOfClass(ItemEntity.class, new AABB(rig.target).inflate(2)).stream().map(ItemEntity::getItem).toList();
            rig.check(back.size() > 2, id + " gave back only " + back);
            for (ItemStack stack : back) {
                int got = back.stream().filter(other -> other.is(stack.getItem())).mapToInt(ItemStack::getCount).sum();
                int paid = stock.contains(stack.getItem()) ? STOCK - rig.chest.countItem(stack.getItem()) : 0;
                if (stack.is(Ids.item(ResourceLocation.parse("framedblocks:framed_slab")))) {
                    // A double slab is made of two slabs, and breaks into them.
                    paid = 2 * (STOCK - rig.chest.countItem(BlockFilters.payment(state)));
                }
                rig.check(got <= paid, id + " cost " + paid + " and gave back " + got + " of " + stack.getItem() + ", with " + raw);
            }
            clear(rig);
        }
        helper.succeed();
    }

    private static CompoundTag camo(Block looks) {
        CompoundTag tag = new CompoundTag();
        tag.putString("type", "framedblocks:block");
        tag.put("state", NbtUtils.writeBlockState(looks.defaultBlockState()));
        return tag;
    }

    private static void clear(Rig rig) {
        rig.level.removeBlockEntity(rig.target);
        rig.level.setBlock(rig.target, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        rig.level.getEntitiesOfClass(ItemEntity.class, new AABB(rig.target).inflate(2)).forEach(ItemEntity::discard);
    }
}
