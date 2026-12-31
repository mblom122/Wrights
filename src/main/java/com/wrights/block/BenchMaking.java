package com.wrights.block;

import com.wrights.platform.Nbt;
import com.wrights.platform.Stacks;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper;

import com.wrights.recipe.AssemblerRecipe;

/**
 * What a Basic Assembler holds for making parts and materials: the chosen recipe, one stack of each ingredient, and one stack
 * of each thing it has finished. What belongs to another recipe stays where it is when the choice changes. Ingredients are only
 * used when a batch is finished.
 */
public final class BenchMaking {
    private final Supplier<Level> level;
    private final Runnable changed;
    private final Map<Item, ItemStack> materials = new LinkedHashMap<>();
    private final Map<Item, ItemStack> finished = new LinkedHashMap<>();
    /** What the chosen recipe makes, or null before anyone has chosen. */
    @Nullable
    private Item chosen;
    /** The recipe it works on, kept as it was when it was started, or null at rest. */
    @Nullable
    private AssemblerRecipe making;

    BenchMaking(Supplier<Level> level, Runnable changed) {
        this.level = level;
        this.changed = changed;
    }

    /** The chosen recipe, the first one before anyone has chosen, or null when there are none. */
    @Nullable
    public AssemblerRecipe chosen() {
        List<AssemblerRecipe> all = AssemblerRecipe.basic(level.get());
        AssemblerRecipe found = chosen == null ? null : AssemblerRecipe.making(all, chosen);
        return found != null || all.isEmpty() ? found : all.getFirst();
    }

    /** False while it works: the work belongs to the choice. */
    public boolean choose(AssemblerRecipe recipe) {
        if (making != null) {
            return false;
        }
        chosen = recipe.makes().getItem();
        changed.run();
        return true;
    }

    @Nullable
    public AssemblerRecipe making() {
        return making;
    }

    void begin(@Nullable AssemblerRecipe recipe) {
        making = recipe;
    }

    /** How many of a finished item wait to be taken. */
    public int finished(Item item) {
        return finished.getOrDefault(item, ItemStack.EMPTY).getCount();
    }

    /** What lies on the bench at rest: the finished things of the chosen recipe. */
    public ItemStack displayed() {
        AssemblerRecipe recipe = chosen();
        return recipe == null ? ItemStack.EMPTY : finished.getOrDefault(recipe.makes().getItem(), ItemStack.EMPTY);
    }

    /** How many batches there are ingredients for. */
    public int enough(AssemblerRecipe recipe) {
        return recipe.needs().entrySet().stream()
                .mapToInt(each -> materials.getOrDefault(each.getKey(), ItemStack.EMPTY).getCount() / each.getValue()).min().orElse(0);
    }

    public boolean fits(AssemblerRecipe recipe) {
        ItemStack there = finished.getOrDefault(recipe.makes().getItem(), ItemStack.EMPTY);
        return there.isEmpty() || ItemStack.isSameItemSameComponents(there, recipe.makes())
                && there.getCount() + recipe.makes().getCount() <= there.getMaxStackSize();
    }

    /** Uses the ingredients of one batch and puts down what it makes. The caller has checked {@link #enough} and {@link #fits}. */
    void finish(AssemblerRecipe recipe) {
        recipe.needs().forEach((item, count) -> put(materials, item, less(materials.get(item), count)));
        Item item = recipe.makes().getItem();
        put(finished, item, recipe.makes().copyWithCount(finished(item) + recipe.makes().getCount()));
    }

    /** Gives a player the finished things of the chosen recipe. What they have no room for stays. */
    public boolean take(Player player) {
        ItemStack there = displayed();
        if (there.isEmpty()) {
            return false;
        }
        ItemStack left = ItemHandlerHelper.insertItemStacked(new PlayerMainInvWrapper(player.getInventory()), there.copy(), false);
        if (left.getCount() == there.getCount()) {
            return false;
        }
        put(finished, there.getItem(), left);
        changed.run();
        return true;
    }

    /** Hands over all it holds. */
    List<ItemStack> empty() {
        List<ItemStack> out = new ArrayList<>(materials.values());
        out.addAll(finished.values());
        materials.clear();
        finished.clear();
        making = null;
        return out;
    }

    private static ItemStack less(ItemStack stack, int count) {
        return stack.copyWithCount(stack.getCount() - count);
    }

    private static void put(Map<Item, ItemStack> in, Item item, ItemStack stack) {
        if (stack.isEmpty()) {
            in.remove(item);
        } else {
            in.put(item, stack);
        }
    }

    // ------------------------------------------------------------------ the boxes on the screen

    /** Whether an item is what that box of a recipe is for. */
    public static boolean belongs(@Nullable AssemblerRecipe recipe, int box, ItemStack stack) {
        return recipe != null && box < recipe.takes().size() && ItemStack.isSameItemSameComponents(stack, recipe.takes().get(box));
    }

    /** One box for each ingredient of the chosen recipe. */
    public IItemHandlerModifiable boxes() {
        return new IItemHandlerModifiable() {
            @Nullable
            private Item item(int box) {
                AssemblerRecipe recipe = chosen();
                return recipe == null || box >= recipe.takes().size() ? null : recipe.takes().get(box).getItem();
            }

            @Override
            public int getSlots() {
                return AssemblerRecipe.MOST;
            }

            @Override
            public ItemStack getStackInSlot(int box) {
                return materials.getOrDefault(item(box), ItemStack.EMPTY);
            }

            @Override
            public void setStackInSlot(int box, ItemStack stack) {
                Item item = item(box);
                if (item != null) {
                    put(materials, item, stack);
                    changed.run();
                }
            }

            @Override
            public ItemStack insertItem(int box, ItemStack stack, boolean simulate) {
                if (stack.isEmpty() || !isItemValid(box, stack)) {
                    return stack;
                }
                int there = getStackInSlot(box).getCount();
                int move = Math.min(stack.getCount(), stack.getMaxStackSize() - there);
                if (move <= 0) {
                    return stack;
                }
                if (!simulate) {
                    setStackInSlot(box, stack.copyWithCount(there + move));
                }
                return less(stack, move);
            }

            @Override
            public ItemStack extractItem(int box, int amount, boolean simulate) {
                ItemStack there = getStackInSlot(box);
                int move = Math.min(amount, there.getCount());
                if (move <= 0) {
                    return ItemStack.EMPTY;
                }
                ItemStack out = there.copyWithCount(move);
                if (!simulate) {
                    setStackInSlot(box, less(there, move));
                }
                return out;
            }

            @Override
            public int getSlotLimit(int box) {
                return Item.DEFAULT_MAX_STACK_SIZE;
            }

            @Override
            public boolean isItemValid(int box, ItemStack stack) {
                return belongs(chosen(), box, stack);
            }
        };
    }

    // ------------------------------------------------------------------ saving

    CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (chosen != null) {
            tag.putString("Chosen", BuiltInRegistries.ITEM.getKey(chosen).toString());
        }
        if (making != null) {
            tag.put("Making", AssemblerRecipe.CODEC.codec().encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), making).getOrThrow());
        }
        tag.put("Materials", save(materials, registries));
        tag.put("Finished", save(finished, registries));
        return tag;
    }

    void load(CompoundTag tag, HolderLookup.Provider registries) {
        ResourceLocation id = ResourceLocation.tryParse(Nbt.getString(tag, "Chosen"));
        chosen = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        making = tag.contains("Making")
                ? AssemblerRecipe.CODEC.codec().parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.get("Making")).result().orElse(null) : null;
        load(materials, Nbt.getList(tag, "Materials", Tag.TAG_COMPOUND), registries);
        load(finished, Nbt.getList(tag, "Finished", Tag.TAG_COMPOUND), registries);
    }

    private static ListTag save(Map<Item, ItemStack> from, HolderLookup.Provider registries) {
        ListTag out = new ListTag();
        from.values().forEach(stack -> out.add(Stacks.save(stack, registries)));
        return out;
    }

    private static void load(Map<Item, ItemStack> into, ListTag from, HolderLookup.Provider registries) {
        into.clear();
        for (Tag each : from) {
            ItemStack stack = Stacks.parseOptional(registries, (CompoundTag) each);
            put(into, stack.getItem(), stack);
        }
    }
}
