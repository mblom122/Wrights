package com.wrights.job;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;

import com.wrights.WrightsMod;

/**
 * A stand-in for another mod's machine in the game tests: a block with no block entity that lets items in through
 * its top and out through its bottom, each with rules of its own. Test builds give crying obsidian that capability
 * where a test has placed a mill. This class is left out of the released jar, so the game itself is never changed.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class WrightsGameTestsMill {
    /** One mill: what waits to be worked on, and what it has made. */
    static final class Mill {
        final ItemStackHandler in;
        final ItemStackHandler out;
        /** While true the top takes nothing, as a machine that is switched off or full of something else. */
        volatile boolean closed;
        /** While true the top says it took everything and keeps nothing, as a block that destroys what it is given. */
        volatile boolean voids;
        /** What other sides let in, or the same side instead of what the mill has there. */
        private final Map<Direction, ItemStackHandler> sides = new ConcurrentHashMap<>();
        private final IItemHandler top;
        private final IItemHandler bottom;
        private final IItemHandler whole;

        Mill(int slots, int limit, Predicate<ItemStack> takes) {
            in = new ItemStackHandler(slots) {
                @Override
                public int getSlotLimit(int slot) {
                    return limit;
                }

                @Override
                public boolean isItemValid(int slot, ItemStack stack) {
                    return !closed && takes.test(stack);
                }
            };
            out = new ItemStackHandler(2);
            top = new IItemHandler() {
                @Override
                public int getSlots() {
                    return in.getSlots();
                }

                @Override
                public ItemStack getStackInSlot(int slot) {
                    return in.getStackInSlot(slot);
                }

                @Override
                public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                    if (voids && in.isItemValid(slot, stack)) {
                        return ItemStack.EMPTY;
                    }
                    return in.insertItem(slot, stack, simulate);
                }

                @Override
                public ItemStack extractItem(int slot, int amount, boolean simulate) {
                    // Nothing comes out where things go in.
                    return ItemStack.EMPTY;
                }

                @Override
                public int getSlotLimit(int slot) {
                    return in.getSlotLimit(slot);
                }

                @Override
                public boolean isItemValid(int slot, ItemStack stack) {
                    return in.isItemValid(slot, stack);
                }
            };
            bottom = new IItemHandler() {
                @Override
                public int getSlots() {
                    return out.getSlots();
                }

                @Override
                public ItemStack getStackInSlot(int slot) {
                    return out.getStackInSlot(slot);
                }

                @Override
                public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                    // Nothing goes in where things come out.
                    return stack;
                }

                @Override
                public ItemStack extractItem(int slot, int amount, boolean simulate) {
                    return out.extractItem(slot, amount, simulate);
                }

                @Override
                public int getSlotLimit(int slot) {
                    return out.getSlotLimit(slot);
                }

                @Override
                public boolean isItemValid(int slot, ItemStack stack) {
                    return false;
                }
            };
            whole = new CombinedInvWrapper(in, out);
        }

        /** A side with a slot of its own that takes only this, and gives nothing back. */
        ItemStackHandler side(Direction side, int limit, Predicate<ItemStack> takes) {
            ItemStackHandler slot = new ItemStackHandler(1) {
                @Override
                public int getSlotLimit(int slot) {
                    return limit;
                }

                @Override
                public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                    // As many machines do: every item is said to be valid, and the wrong ones are refused when they come.
                    return takes.test(stack) ? super.insertItem(slot, stack, simulate) : stack;
                }

                @Override
                public ItemStack extractItem(int slot, int amount, boolean simulate) {
                    return ItemStack.EMPTY;
                }
            };
            sides.put(side, slot);
            return slot;
        }

        int in(net.minecraft.world.item.Item item) {
            return count(in, item);
        }

        int out(net.minecraft.world.item.Item item) {
            return count(out, item);
        }

        private static int count(ItemStackHandler items, net.minecraft.world.item.Item item) {
            int total = 0;
            for (int slot = 0; slot < items.getSlots(); slot++) {
                total += items.getStackInSlot(slot).is(item) ? items.getStackInSlot(slot).getCount() : 0;
            }
            return total;
        }
    }

    private static final Map<GlobalPos, Mill> MILLS = new ConcurrentHashMap<>();

    private WrightsGameTestsMill() {
    }

    @SubscribeEvent
    public static void register(RegisterCapabilitiesEvent event) {
        // The mills are machines the tests know: the released mod knows furnaces and the blocks on its list only.
        com.wrights.logistics.MachineAccess.alsoKnown = (level, pos) -> level instanceof ServerLevel server && level.getBlockState(pos).is(Blocks.CRYING_OBSIDIAN)
                && MILLS.containsKey(GlobalPos.of(server.dimension(), pos));
        event.registerBlock(Capabilities.ItemHandler.BLOCK, (level, pos, state, entity, side) -> {
            Mill mill = level instanceof ServerLevel server ? MILLS.get(GlobalPos.of(server.dimension(), pos)) : null;
            return mill == null ? null : side != null && mill.sides.containsKey(side) ? mill.sides.get(side) : side == Direction.UP ? mill.top : side == Direction.DOWN ? mill.bottom : side == null ? mill.whole : null;
        }, Blocks.CRYING_OBSIDIAN, Blocks.ENCHANTING_TABLE);
    }

    /**
     * @param slots how many slots wait to be worked on
     * @param limit how many of anything one of them holds
     * @param takes what the mill lets in
     */
    static Mill place(ServerLevel level, BlockPos pos, int slots, int limit, Predicate<ItemStack> takes) {
        return place(level, pos, Blocks.CRYING_OBSIDIAN, slots, limit, takes);
    }

    /** The same mill as a machine that is not on the list of those wrights know: its sides are all there is to go by. */
    static Mill unknown(ServerLevel level, BlockPos pos, int slots, int limit, Predicate<ItemStack> takes) {
        return place(level, pos, Blocks.ENCHANTING_TABLE, slots, limit, takes);
    }

    private static Mill place(ServerLevel level, BlockPos pos, net.minecraft.world.level.block.Block block, int slots, int limit, Predicate<ItemStack> takes) {
        Mill mill = new Mill(slots, limit, takes);
        MILLS.put(GlobalPos.of(level.dimension(), pos.immutable()), mill);
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        level.invalidateCapabilities(pos);
        return mill;
    }
}
