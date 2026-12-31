package com.wrights.job;

import com.wrights.compat.create.CopycatExtras;
import com.wrights.job.WrightsGameTestsBlockCost.Rig;
import com.wrights.platform.Nbt;
import com.wrights.schematic.Schematic;
import com.wrights.util.BlockCost;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Every skin on a copied copycat is paid for, and comes back when it is broken. */
@GameTestHolder("wrights")
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsCopycats {
    private WrightsGameTestsCopycats() {
    }

    private static CompoundTag skin(Block looks, ItemStack put, GameTestHelper helper) {
        CompoundTag tag = new CompoundTag();
        tag.put("material", NbtUtils.writeBlockState(looks.defaultBlockState()));
        tag.put("consumedItem", put.isEmpty() ? new CompoundTag() : put.save(helper.getLevel().registryAccess()));
        tag.putBoolean("enableCT", true);
        return tag;
    }

    private static List<Item> paid(CompoundTag tag) {
        List<Item> items = new ArrayList<>();
        CopycatExtras.collect(tag, items::add);
        return items;
    }

    /** As Copycats+ saves a block of three parts. This needs no other mod. */
    @GameTest(template = "test_empty")
    public static void everyPartIsPaidForAndRemembered(GameTestHelper helper) {
        ItemStack full = new ItemStack(Items.SHULKER_BOX, 7);
        full.set(net.minecraft.core.component.DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND))));
        CompoundTag parts = new CompoundTag();
        parts.put("top", skin(Blocks.DIAMOND_BLOCK, new ItemStack(Items.DIAMOND_BLOCK), helper));
        parts.put("bottom", skin(Blocks.SHULKER_BOX, full, helper));
        parts.put("old", skin(Blocks.GOLD_BLOCK, ItemStack.EMPTY, helper));
        CompoundTag raw = new CompoundTag();
        raw.put("material_data", parts);
        CompoundTag kept = BlockEntityNbt.settings(raw);
        helper.assertTrue(paid(raw).size() == 3 && Set.copyOf(paid(raw)).equals(Set.of(Items.DIAMOND_BLOCK, Items.SHULKER_BOX, Items.GOLD_BLOCK)), "It costs " + paid(raw));
        helper.assertTrue(paid(kept).equals(paid(raw)), "Saved it costs " + paid(kept));
        CompoundTag bottom = Nbt.getCompound(Nbt.getCompound(Nbt.getCompound(kept, "material_data"), "bottom"), "consumedItem");
        helper.assertTrue(Nbt.keys(bottom).equals(Set.of("id", "count")) && Nbt.getInt(bottom, "count") == 1, "More than one, or something in it: " + bottom);
        CopycatExtras.notePaid(kept);
        CompoundTag old = Nbt.getCompound(Nbt.getCompound(Nbt.getCompound(kept, "material_data"), "old"), "consumedItem");
        helper.assertTrue(Nbt.getString(old, "id").equals("minecraft:gold_block"), "What was paid is not noted: " + old);
        helper.succeed();
    }

    /** The real blocks, when Create and Copycats+ are there. */
    @GameTest(template = "test_empty")
    public static void copiedCopycatsGiveBackWhatTheyCost(GameTestHelper helper) throws ReflectiveOperationException {
        if (!ModList.get().isLoaded("copycats")) {
            helper.succeed();
            return;
        }
        var rig = new Rig(helper);
        for (String id : List.of("create:copycat_panel", "copycats:copycat_block", "copycats:copycat_slab", "copycats:copycat_byte", "copycats:copycat_board")) {
            BlockState state = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState();
            for (var property : state.getProperties()) {
                if (property instanceof BooleanProperty flag && !flag.getName().equals("waterlogged")) {
                    state = state.setValue(flag, true);
                }
            }
            rig.level.setBlock(rig.target, state, Block.UPDATE_ALL);
            int skins = dress(rig);
            CompoundTag raw = rig.level.getBlockEntity(rig.target).saveWithoutMetadata(rig.level.registryAccess());
            // A copy from before the skins were remembered, too.
            for (boolean old : new boolean[] {false, true}) {
                CompoundTag kept = BlockEntityNbt.settings(raw);
                if (old) {
                    CompoundTag parts = Nbt.getCompound(kept, "material_data");
                    Nbt.keys(parts).forEach(part -> Nbt.getCompound(parts, part).remove("consumedItem"));
                }
                clear(rig);
                Item own = BlockFilters.payment(state);
                rig.chest.clearContent();
                rig.chest.setItem(0, new ItemStack(own, 20));
                rig.chest.setItem(1, new ItemStack(Items.DIAMOND_BLOCK, 20));
                var job = rig.job(false);
                job.setPasteOptions(false, false, false, false, true, true, false);
                CellPlacement.placeOne(rig.level, rig.player, job, rig.target, new Schematic.Entry((short) 0, (short) 0, (short) 0, state, false, kept, false), true, rig.hand);
                rig.check(rig.there().is(state.getBlock()) && 20 - rig.chest.countItem(Items.DIAMOND_BLOCK) == skins
                        && 20 - rig.chest.countItem(own) == BlockCost.count(state), id + " did not cost " + skins + " skins, old " + old);
                rig.level.destroyBlock(rig.target, false);
                int back = rig.level.getEntitiesOfClass(ItemEntity.class, new AABB(rig.target).inflate(2)).stream().map(ItemEntity::getItem)
                        .filter(item -> item.is(Items.DIAMOND_BLOCK)).mapToInt(ItemStack::getCount).sum();
                rig.check(back == skins, id + " cost " + skins + " skins and gave back " + back + ", old " + old);
            }
            clear(rig);
        }
        helper.succeed();
    }

    private static void clear(Rig rig) {
        rig.level.removeBlockEntity(rig.target);
        rig.level.setBlock(rig.target, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        rig.level.getEntitiesOfClass(ItemEntity.class, new AABB(rig.target).inflate(2)).forEach(ItemEntity::discard);
    }

    /** A diamond block on every part. Returns how many. */
    private static int dress(Rig rig) throws ReflectiveOperationException {
        var entity = rig.level.getBlockEntity(rig.target);
        var kind = entity.getClass();
        try {
            var storage = kind.getMethod("getMaterialItemStorage").invoke(entity);
            var parts = (Set<?>) storage.getClass().getMethod("getAllProperties").invoke(storage);
            for (Object part : parts) {
                kind.getMethod("setMaterial", String.class, BlockState.class).invoke(entity, part, Blocks.DIAMOND_BLOCK.defaultBlockState());
                kind.getMethod("setConsumedItem", String.class, ItemStack.class).invoke(entity, part, new ItemStack(Items.DIAMOND_BLOCK));
            }
            return parts.size();
        } catch (NoSuchMethodException single) {
            kind.getMethod("setMaterial", BlockState.class).invoke(entity, Blocks.DIAMOND_BLOCK.defaultBlockState());
            kind.getMethod("setConsumedItem", ItemStack.class).invoke(entity, new ItemStack(Items.DIAMOND_BLOCK));
            return 1;
        }
    }
}
