package com.wrights.platform;

import org.jetbrains.annotations.Nullable;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
//? if >=26.1 {
/*import com.google.common.base.Suppliers;

import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.TypedEntityData;

import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;
import java.util.stream.IntStream;
*///?} else {
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;
//?}
import com.mojang.serialization.Codec;

import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;
import java.util.function.Supplier;

/** Saves and loads items. The saved form must stay readable by every supported game version. */
public final class Stacks {
    //? if >=26.1 {
    /*private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    *///?}

    private Stacks() {}

    /** Slots with the number of each. An empty slot is left out. */
    public static CompoundTag saveSlots(NonNullList<ItemStack> slots, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (int slot = 0; slot < slots.size(); slot++) {
            if (!slots.get(slot).isEmpty()) {
                CompoundTag item = new CompoundTag();
                item.putByte("Slot", (byte) slot);
                list.add(save(slots.get(slot), registries, item));
            }
        }
        CompoundTag tag = new CompoundTag();
        tag.put("Items", list);
        return tag;
    }

    public static void loadSlots(CompoundTag tag, NonNullList<ItemStack> into, HolderLookup.Provider registries) {
        for (Tag each : Nbt.getList(tag, "Items", Tag.TAG_COMPOUND)) {
            CompoundTag item = (CompoundTag) each;
            int slot = Nbt.getByte(item, "Slot") & 255;
            if (slot < into.size()) {
                into.set(slot, parse(registries, item).orElse(ItemStack.EMPTY));
            }
        }
    }

    //? if >=26.1 {
    /*// Its count is written too. The older versions, which leave it out, are read as one.
    public static final Codec<ItemStack> SINGLE = Older.reading(ItemStack.CODEC, Older::item);
    public static final Codec<DataComponentPatch> PATCH = Older.reading(DataComponentPatch.CODEC, Older::patch);

    private record Slot(int slot, ItemStack item) {
        static final Codec<Slot> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(0, 255).fieldOf("slot").forGetter(Slot::slot), SINGLE.fieldOf("item").forGetter(Slot::item)).apply(instance, Slot::new));

        static List<Slot> of(ItemContainerContents contents) {
            List<ItemStack> items = contents.allItemsCopyStream().toList();
            return IntStream.range(0, items.size()).filter(slot -> !items.get(slot).isEmpty()).mapToObj(slot -> new Slot(slot, items.get(slot))).toList();
        }

        static ItemContainerContents contents(List<Slot> slots) {
            NonNullList<ItemStack> items = NonNullList.withSize(slots.stream().mapToInt(slot -> slot.slot + 1).max().orElse(0), ItemStack.EMPTY);
            slots.forEach(slot -> items.set(slot.slot, slot.item));
            return ItemContainerContents.fromItems(items);
        }
    }

    public static final Codec<ItemContainerContents> CONTENTS = Slot.CODEC.sizeLimitedListOf(256).xmap(Slot::contents, Slot::of);
    // An item knows nothing of itself yet when recipes are read, so the stack is made when somebody asks for it.
    public static final Codec<Supplier<ItemStack>> IN_RECIPE = ItemStackTemplate.CODEC.xmap(template -> Suppliers.memoize(template::create), stack -> ItemStackTemplate.fromNonEmptyStack(stack.get()));

    public static Iterable<ItemStack> inside(ItemContainerContents contents) { return contents.nonEmptyItemCopyStream().toList(); }
    public static <T> Optional<T> changed(DataComponentPatch patch, DataComponentType<T> type) { return Optional.ofNullable(patch.get(DataComponentMap.EMPTY, type)); }

    public static @Nullable CompoundTag blockData(ItemStack stack) {
        var data = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        return data == null ? null : data.getUnsafe();
    }

    public static void setBlockData(ItemStack stack, BlockEntityType<?> type, CompoundTag data) {
        stack.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.<BlockEntityType<?>>of(type, data));
    }

    public static void saveBlock(SavedBlockEntity entity, ItemStack stack, HolderLookup.Provider registries, String... without) {
        CompoundTag tag = entity.saveCustomOnly(registries);
        entity.saidByComponents().forEach(tag::remove);
        for (String key : without) {
            tag.remove(key);
        }
        if (tag.isEmpty()) {
            stack.remove(DataComponents.BLOCK_ENTITY_DATA);
        } else {
            setBlockData(stack, entity.getType(), tag);
        }
        stack.applyComponents(entity.collectComponents());
    }

    public static @Nullable CompoundTag customData(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? null : data.copyTag();
    }

    public static Optional<ItemStack> parse(HolderLookup.Provider registries, Tag tag) {
        return ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), Older.item(tag)).resultOrPartial(wrong -> LOGGER.error("Tried to load invalid item: '{}'", wrong));
    }

    public static ItemStack parseOptional(HolderLookup.Provider registries, CompoundTag tag) { return tag.isEmpty() ? ItemStack.EMPTY : parse(registries, tag).orElse(ItemStack.EMPTY); }

    public static Tag save(ItemStack stack, HolderLookup.Provider registries) { return save(stack, registries, new CompoundTag()); }

    public static Tag save(ItemStack stack, HolderLookup.Provider registries, Tag into) {
        if (stack.isEmpty()) {
            throw new IllegalStateException("Cannot save an empty stack");
        }
        Tag saved = ItemStack.CODEC.encode(stack, registries.createSerializationContext(NbtOps.INSTANCE), into).getOrThrow();
        Older.stamp((CompoundTag) saved);
        return saved;
    }

    public static ItemStack leftover(ItemStack stack) {
        var left = stack.getItem().getCraftingRemainder(stack);
        return left == null ? ItemStack.EMPTY : left.create();
    }

    public static int burnTime(ItemStack stack, @Nullable RecipeType<?> type) {
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        var fuels = server != null ? server.fuelValues() : Game.dist() == net.neoforged.api.distmarker.Dist.CLIENT ? com.wrights.platform.client.ClientFuel.values() : null;
        return fuels == null ? 0 : stack.getBurnTime(type, fuels);
    }
    *///?} else {
    /** One item, whose count is not read. */
    public static final Codec<ItemStack> SINGLE = ItemStack.SINGLE_ITEM_CODEC;
    /** What an item has besides its kind, for saving apart from the item. */
    public static final Codec<DataComponentPatch> PATCH = DataComponentPatch.CODEC;
    /** What lies in an item of ours that holds others. */
    public static final Codec<ItemContainerContents> CONTENTS = ItemContainerContents.CODEC;
    /** An item and how many, as a recipe has it. */
    public static final Codec<Supplier<ItemStack>> IN_RECIPE = ItemStack.STRICT_CODEC.xmap(stack -> () -> stack, Supplier::get);

    /** What lies in an item that holds others. Not to be changed. */
    public static Iterable<ItemStack> inside(ItemContainerContents contents) { return contents.nonEmptyItems(); }

    /** What the patch sets that component to. Empty also when it takes it away. */
    public static <T> Optional<T> changed(DataComponentPatch patch, DataComponentType<T> type) {
        Optional<? extends T> value = patch.get(type);
        return value == null ? Optional.empty() : Optional.ofNullable(value.orElse(null));
    }

    /** What the item keeps for the block it becomes, or null. Not to be changed. */
    @SuppressWarnings("deprecation")
    public static @Nullable CompoundTag blockData(ItemStack stack) {
        CustomData data = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        return data == null ? null : data.getUnsafe();
    }

    public static void setBlockData(ItemStack stack, BlockEntityType<?> type, CompoundTag data) {
        BlockEntity.addEntityType(data, type);
        stack.set(DataComponents.BLOCK_ENTITY_DATA, CustomData.of(data));
    }

    /** Puts what the block remembers in its item, all but these keys. */
    public static void saveBlock(SavedBlockEntity entity, ItemStack stack, HolderLookup.Provider registries, String... without) {
        entity.saveToItem(stack, registries);
        CustomData.update(DataComponents.BLOCK_ENTITY_DATA, stack, data -> List.of(without).forEach(data::remove));
    }

    /** What else is kept on the item, or null. Not to be changed. */
    @SuppressWarnings("deprecation")
    public static @Nullable CompoundTag customData(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? null : data.getUnsafe();
    }

    public static Optional<ItemStack> parse(HolderLookup.Provider registries, Tag tag) { return ItemStack.parse(registries, tag); }

    /** An empty tag gives an empty stack. */
    public static ItemStack parseOptional(HolderLookup.Provider registries, CompoundTag tag) { return ItemStack.parseOptional(registries, tag); }

    /** Fails for an empty stack. */
    public static Tag save(ItemStack stack, HolderLookup.Provider registries) { return stack.save(registries); }
    public static Tag save(ItemStack stack, HolderLookup.Provider registries, Tag into) { return stack.save(registries, into); }

    /** What is left of it when it is used up, such as the bucket. Empty when nothing is. */
    public static ItemStack leftover(ItemStack stack) { return stack.hasCraftingRemainingItem() ? stack.getCraftingRemainingItem() : ItemStack.EMPTY; }
    /** Ticks it burns in a furnace. */
    public static int burnTime(ItemStack stack, @Nullable RecipeType<?> type) { return stack.getBurnTime(type); }
    //?}
}
