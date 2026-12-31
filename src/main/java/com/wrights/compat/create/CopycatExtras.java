package com.wrights.compat.create;

import com.wrights.platform.Nbt;
import java.util.function.Consumer;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Create copycats and Copycats+ store the consumed skin as {@code Item} + {@code Material}.
 * Parsed from NBT only — Create does not need to be on the compile classpath.
 */
public final class CopycatExtras {
    private CopycatExtras() {
    }

    public static void collect(BlockState state, CompoundTag nbt, Consumer<Item> out) {
        if (state == null || nbt == null || nbt.isEmpty() || out == null) {
            return;
        }
        if (!Nbt.contains(nbt, "Material", Tag.TAG_COMPOUND) && !Nbt.contains(nbt, "material", Tag.TAG_COMPOUND)) {
            return;
        }
        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (blockId == null || !isCopycatMod(blockId.getNamespace())) {
            return;
        }
        Item fromStack = itemFromConsumed(nbt);
        if (fromStack != null) {
            out.accept(fromStack);
            return;
        }
        CompoundTag materialTag = Nbt.contains(nbt, "Material", Tag.TAG_COMPOUND)
                ? Nbt.getCompound(nbt, "Material")
                : Nbt.getCompound(nbt, "material");
        BlockState material = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), materialTag);
        if (material == null || material.isAir() || isCopycatBase(material)) {
            return;
        }
        Item item = material.getBlock().asItem();
        if (item != null && item != Items.AIR) {
            out.accept(item);
        }
    }

    private static boolean isCopycatMod(String namespace) {
        return "create".equals(namespace)
                || "copycats".equals(namespace)
                || "copycatsplus".equals(namespace);
    }

    private static boolean isCopycatBase(BlockState material) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(material.getBlock());
        if (id == null) {
            return true;
        }
        String path = id.getPath();
        return path.equals("copycat_base") || path.contains("copycat_base");
    }

    private static Item itemFromConsumed(CompoundTag nbt) {
        if (!Nbt.contains(nbt, "Item", Tag.TAG_COMPOUND) && !Nbt.contains(nbt, "item", Tag.TAG_COMPOUND)) {
            return null;
        }
        CompoundTag itemTag = Nbt.contains(nbt, "Item", Tag.TAG_COMPOUND) ? Nbt.getCompound(nbt, "Item") : Nbt.getCompound(nbt, "item");
        if (itemTag.isEmpty() || !Nbt.contains(itemTag, "id", Tag.TAG_STRING)) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(Nbt.getString(itemTag, "id"));
        if (id == null) {
            return null;
        }
        Item item = BuiltInRegistries.ITEM.get(id);
        return item == null || item == Items.AIR ? null : item;
    }
}
