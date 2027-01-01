package com.wrights.compat.framedblocks;

import com.wrights.platform.Nbt;
import java.util.function.Consumer;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

//? if >=26.1 {
/*import io.github.xfacthd.framedblocks.api.block.blockentity.FrameModifier;
import io.github.xfacthd.framedblocks.api.camo.CamoContainer;
import io.github.xfacthd.framedblocks.api.camo.CamoContainerHelper;
import io.github.xfacthd.framedblocks.api.util.FramedConstants;

import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceKey;
import net.neoforged.neoforge.common.CommonHooks;
*///?} else {
import xfacthd.framedblocks.api.camo.CamoContainer;
import xfacthd.framedblocks.api.camo.CamoContainerHelper;
import xfacthd.framedblocks.api.util.Utils;
//?}

/**
 * Extra items a framed block with copied NBT spends on paste: camo skin(s), glowstone,
 * phantom paste, and reinforcement. Mirrors Framed Blocks' Create schematic requirements.
 */
public final class FramedBlockExtras {
    private FramedBlockExtras() {
    }

    public static void collect(BlockState state, CompoundTag nbt, Consumer<Item> out) {
        if (state == null || nbt == null || nbt.isEmpty() || out == null) {
            return;
        }
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (id == null || !"framedblocks".equals(id.getNamespace())) {
            return;
        }
        addCamo(nbt, "camo", out);
        addCamo(nbt, "camo_two", out);
        put(nbt, out);
    }

    //? if >=26.1 {
    /*private static void put(CompoundTag nbt, Consumer<Item> out) {
        for (FrameModifier put : FrameModifier.values()) {
            if (Nbt.getBoolean(nbt, put.getSerializedName())) {
                out.accept(put.getDefaultStack().getItem());
            }
        }
        // What lies over the block, such as a carpet or moss. Each is made with an item of its own.
        ResourceLocation overlay = ResourceLocation.tryParse(Nbt.getString(nbt, "overlay"));
        var overlays = CommonHooks.resolveLookup(FramedConstants.Registries.BLOCK_OVERLAY_REGISTRY_KEY);
        if (overlay != null && overlays != null) {
            overlays.get(ResourceKey.create(FramedConstants.Registries.BLOCK_OVERLAY_REGISTRY_KEY, overlay)).ifPresent(found -> out.accept(found.value().sourceItem().value()));
        }
    }

    private static CamoContainer<?, ?> camo(CompoundTag tag) { return CamoContainerHelper.CODEC.parse(NbtOps.INSTANCE, tag).result().orElse(null); }
    *///?} else {
    private static void put(CompoundTag nbt, Consumer<Item> out) {
        if (Nbt.getBoolean(nbt, "glowing")) {
            out.accept(Items.GLOWSTONE_DUST);
        }
        if (Nbt.getBoolean(nbt, "intangible")) {
            out.accept(Utils.PHANTOM_PASTE.value());
        }
        if (Nbt.getBoolean(nbt, "reinforced")) {
            out.accept(Utils.FRAMED_REINFORCEMENT.value());
        }
    }

    private static CamoContainer<?, ?> camo(CompoundTag tag) { return CamoContainerHelper.readFromDisk(tag); }
    //?}

    private static void addCamo(CompoundTag nbt, String key, Consumer<Item> out) {
        if (!Nbt.contains(nbt, key, Tag.TAG_COMPOUND)) {
            return;
        }
        CamoContainer<?, ?> camo = camo(Nbt.getCompound(nbt, key));
        if (camo == null || camo.isEmpty() || !camo.canTriviallyConvertToItemStack()) {
            return;
        }
        ItemStack drop = CamoContainerHelper.dropCamo(camo);
        if (!drop.isEmpty()) {
            out.accept(drop.getItem());
        }
    }
}
