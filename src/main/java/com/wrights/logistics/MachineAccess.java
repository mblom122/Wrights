package com.wrights.logistics;

import java.util.Arrays;

import javax.annotation.Nullable;

import com.wrights.block.RoleChestBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SmokerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.items.wrapper.SidedInvWrapper;

/**
 * A block that things are put into on one side and come out of on another: a furnace, a blast furnace, a smoker,
 * and other mods' machines. Wrights put in through the top, take out through the bottom, and add fuel through a
 * side, each by the block's own rules for that side. They never take from where they put in, and never put in
 * where they take out.
 */
public final class MachineAccess {
    /**
     * The sides of one machine.
     *
     * @param input  what the top side lets in
     * @param fuel   what a side lets in, for a furnace of any kind; null for every other machine
     * @param output what the bottom side gives
     * @param cooks  what a furnace of any kind makes its things by; null for every other machine
     * @param further the sides that are tried after {@code input} for what it refuses; none for a furnace
     */
    public record Sides(ItemAccess input, @Nullable ItemAccess fuel, ItemAccess output, @Nullable RecipeType<? extends AbstractCookingRecipe> cooks, java.util.List<ItemAccess> further) {
        /** Where this is put in: the first side that is for it. When none is, the first one, which then takes nothing. */
        ItemAccess into(ItemStack stack) {
            return further.isEmpty() || input.takesKind(stack) ? input : further.stream().filter(side -> side.takesKind(stack)).findFirst().orElse(input);
        }
    }

    private MachineAccess() {
    }

    /** Whether the block at {@code pos} is a machine: it has sides of its own for what goes in and what comes out. */
    /** Mods whose blocks are parts of a digital storage network: none of them is offered the Machine role. */
    private static final java.util.Set<String> NOT_MACHINES = java.util.Set.of("ae2", "refinedstorage");

    /**
     * The machines wrights know and may feed, besides every furnace kind. A pack maker adds a block here once they
     * have seen that it only takes what it works on from above and gives what it made below. Nothing is guessed
     * from a block's sides: a bin, a tank or a heater answers for its sides too, and swallows what it is fed.
     */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> MACHINES = net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.BLOCK, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.wrights.WrightsMod.MOD_ID, "machines"));

    /** Blocks that are never a machine, whatever else says they are. */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> NOT_MACHINES_TAG = net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.BLOCK, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.wrights.WrightsMod.MOD_ID, "not_machines"));

    /** Set by test builds only: the stand-in machines the game tests place. Null in the released mod. */
    @Nullable
    public static java.util.function.BiPredicate<Level, BlockPos> alsoKnown;

    /** Whether wrights know this block as a machine: a furnace of any kind, or a block on the list. */
    public static boolean known(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.is(NOT_MACHINES_TAG)) {
            return false;
        }
        return level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity || state.is(MACHINES) || alsoKnown != null && alsoKnown.test(level, pos);
    }

    public static boolean is(Level level, BlockPos pos) {
        return at(level, pos) != null;
    }

    /** The machine at {@code pos}, or null when the block is none: a chest, a barrel, or anything with the same slots on every side. */
    @Nullable
    public static Sides at(Level level, BlockPos pos) {
        if (level == null || pos == null) {
            return null;
        }
        BlockState state = level.getBlockState(pos);
        BlockEntity entity = level.getBlockEntity(pos);
        if (state.isAir() || state.getBlock() instanceof ChestBlock || entity instanceof RoleChestBlockEntity || brews(level, pos)) {
            return null;
        }
        if (!known(level, pos)) {
            return null;
        }
        if (NOT_MACHINES.contains(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace())) {
            // A block of a storage network is no machine here: its sides lead into the network, and what a wright
            // put in on one could come out on another for ever.
            return null;
        }
        if (entity instanceof WorldlyContainer worldly && Arrays.equals(sorted(worldly.getSlotsForFace(Direction.UP)), sorted(worldly.getSlotsForFace(Direction.DOWN)))) {
            // The same slots above and below, as a shulker box has: a container, not a machine.
            return null;
        }
        IItemHandler top = side(level, pos, state, entity, Direction.UP);
        IItemHandler bottom = side(level, pos, state, entity, Direction.DOWN);
        if (top == null || bottom == null || top == bottom || top instanceof InvWrapper || bottom instanceof InvWrapper
                || top.getSlots() <= 0 || bottom.getSlots() <= 0) {
            return null;
        }
        AbstractFurnaceBlockEntity furnace = entity instanceof AbstractFurnaceBlockEntity found ? found : null;
        IItemHandler beside = furnace != null ? side(level, pos, state, entity, Direction.NORTH) : null;
        return new Sides(ItemAccess.of(top, entity), beside == null ? null : ItemAccess.of(beside, entity), ItemAccess.of(bottom, entity),
                furnace == null ? null : cooking(furnace), furnace == null ? further(level, pos, SideTag.AROUND, top, bottom) : java.util.List.of());
    }

    /** Those of the four sides between top and bottom that are chosen and let something through, but for the handlers that are used already. */
    private static java.util.List<ItemAccess> further(Level level, BlockPos pos, int sides, IItemHandler... used) {
        java.util.List<IItemHandler> found = new java.util.ArrayList<>(Arrays.asList(used));
        for (Direction side : Direction.Plane.HORIZONTAL) {
            IItemHandler handler = (sides & SideTag.bit(side)) == 0 ? null : side(level, pos, side);
            if (handler != null && !found.contains(handler)) {
                found.add(handler);
            }
        }
        return found.stream().skip(used.length).map(handler -> ItemAccess.of(handler, level.getBlockEntity(pos))).toList();
    }

    /**
     * The machine at {@code pos} through some of its sides only: it is fed from above, takes fuel at the four sides
     * around, and gives below. A side that is left out does nothing. What the top of another mod's machine refuses, or all
     * it is fed when its top is left out, goes in through the first of its four sides that takes it.
     *
     * @param sides one bit for each side: see {@link SideTag#bit}
     */
    @Nullable
    public static Sides at(Level level, BlockPos pos, int sides) {
        Sides all = at(level, pos);
        if (all == null || sides == SideTag.ALL) {
            return all;
        }
        ItemAccess input = (sides & SideTag.bit(Direction.UP)) != 0 ? all.input() : null;
        java.util.List<ItemAccess> further = all.cooks() != null ? java.util.List.of()
                : input == null ? further(level, pos, sides) : further(level, pos, sides, side(level, pos, Direction.UP), side(level, pos, Direction.DOWN));
        if (input == null && !further.isEmpty()) {
            input = further.getFirst();
            further = further.subList(1, further.size());
        }
        return new Sides(input == null ? ItemAccess.NOTHING : input, (sides & SideTag.AROUND) != 0 ? all.fuel() : null,
                (sides & SideTag.bit(Direction.DOWN)) != 0 ? all.output() : ItemAccess.NOTHING, all.cooks(), further);
    }

    /** What that side of the block at {@code pos} lets through, or null when it lets nothing through. */
    @Nullable
    static IItemHandler side(Level level, BlockPos pos, Direction side) {
        IItemHandler handler = side(level, pos, level.getBlockState(pos), level.getBlockEntity(pos), side);
        return handler == null || handler.getSlots() <= 0 ? null : handler;
    }

    /**
     * Whether it matters which side of the block is used, so that a tag is for the side that is clicked: a furnace,
     * and any block that says another thing about its items on one side than on another. A chest, a barrel, a shulker
     * box, and a block of a storage network are the same all round, and have one tag for the whole block.
     */
    public static boolean sided(@Nullable Level level, @Nullable BlockPos pos) {
        if (level == null || pos == null) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        BlockEntity entity = level.getBlockEntity(pos);
        if (entity == null && !known(level, pos) || state.getBlock() instanceof ChestBlock || entity instanceof RoleChestBlockEntity || brews(level, pos) || state.is(NOT_MACHINES_TAG)
                || NOT_MACHINES.contains(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace())) {
            return false;
        }
        if (known(level, pos)) {
            return true;
        }
        IItemHandler first = null;
        for (Direction side : Direction.values()) {
            IItemHandler handler = side(level, pos, state, entity, side);
            handler = handler != null && handler.getSlots() <= 0 ? null : handler;
            if (side != Direction.DOWN && !alike(entity, first, handler, side)) {
                return true;
            }
            first = side == Direction.DOWN ? handler : first;
        }
        return false;
    }

    /** Whether a side of a block is as its bottom is. Told by the slots, for a block that makes its answer anew each time it is asked. */
    private static boolean alike(BlockEntity entity, @Nullable IItemHandler bottom, @Nullable IItemHandler other, Direction side) {
        if (bottom == null || other == null) {
            return bottom == other;
        }
        if (bottom.equals(other)) {
            return true;
        }
        if (entity instanceof WorldlyContainer worldly && bottom instanceof SidedInvWrapper && other instanceof SidedInvWrapper) {
            return Arrays.equals(sorted(worldly.getSlotsForFace(Direction.DOWN)), sorted(worldly.getSlotsForFace(side)));
        }
        IItemHandler again = entity.getLevel() == null ? null : side(entity.getLevel(), entity.getBlockPos(), side);
        return !other.equals(again) && bottom.getSlots() == other.getSlots();
    }

    /** Whether anything goes in or out at that side of the block at {@code pos}. */
    public static boolean open(Level level, BlockPos pos, Direction side) {
        return side(level, pos, side) != null;
    }

    /**
     * Whether a wright may put this in at that side. Into a furnace only what it can make something of from above, and
     * only what burns at the sides, though it would take more: what it cannot use would stop it. Never a thing that
     * holds a fluid or leaves something behind when it is used: see {@link MachineFeed#safe}.
     */
    public static boolean lets(Level level, BlockPos pos, Direction side, ItemStack stack) {
        if (!MachineFeed.safe(stack)) {
            return false;
        }
        if (!(level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity furnace)) {
            return true;
        }
        return side == Direction.UP ? cooks(level, furnace, stack) : side != Direction.DOWN && MachineFeed.burns(stack);
    }

    private static boolean cooks(Level level, AbstractFurnaceBlockEntity furnace, ItemStack stack) {
        return level.getRecipeManager().getRecipeFor(cooking(furnace), new SingleRecipeInput(stack), level).isPresent();
    }

    private static RecipeType<? extends AbstractCookingRecipe> cooking(AbstractFurnaceBlockEntity furnace) {
        return furnace instanceof BlastFurnaceBlockEntity ? RecipeType.BLASTING : furnace instanceof SmokerBlockEntity ? RecipeType.SMOKING : RecipeType.SMELTING;
    }

    /**
     * A brewing stand is no machine yet, though it has sides. Its top takes only the ingredient: the bottles go in
     * from the side, where wrights put fuel and nothing else, and blaze powder is no furnace fuel. And its bottom
     * gives every bottle at once, brewed or not, so wrights would carry off the water bottles a player has just
     * put in. So the role is not offered on it, and the player is told why.
     */
    public static boolean brews(Level level, BlockPos pos) {
        return level != null && pos != null && level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
    }

    /** What a side of the block lets through: the block's own answer, and for a vanilla machine without one, its slots for that face. */
    @Nullable
    private static IItemHandler side(Level level, BlockPos pos, BlockState state, BlockEntity entity, Direction side) {
        IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, state, entity, side);
        if (handler == null && entity instanceof WorldlyContainer worldly) {
            return new SidedInvWrapper(worldly, side);
        }
        return handler;
    }

    private static int[] sorted(int[] slots) {
        int[] copy = slots.clone();
        Arrays.sort(copy);
        return copy;
    }

    /** Whether a furnace of any kind can make something of this item. True for every other machine: only it knows. */
    public static boolean makes(Level level, Sides sides, ItemStack stack) {
        return sides.cooks() == null || level.getRecipeManager().getRecipeFor(sides.cooks(), new SingleRecipeInput(stack), level).isPresent();
    }

    /** How many of this stack the side would take now. Asked without changing anything. */
    public static int takes(ItemAccess side, ItemStack stack) {
        int room = 0;
        for (int slot = 0; slot < side.slots() && room < stack.getCount(); slot++) {
            ItemStack held = side.stack(slot);
            if (held.isEmpty()) {
                room += side.accepts(slot, stack.copyWithCount(1)) && side.tries(slot, stack.copyWithCount(1)) ? side.limit(slot, stack) : 0;
            } else if (ItemStack.isSameItemSameComponents(held, stack) && side.accepts(slot, stack.copyWithCount(1))) {
                room += Math.max(0, side.limit(slot, stack) - held.getCount());
            }
        }
        return Math.min(room, stack.getCount());
    }
}
