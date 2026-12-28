package com.wrights.logistics;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * The items in a block as some of its sides show them, by the block's own rules for each side. Two sides often show the
 * same slot, as the four sides of a furnace all show its fuel: what lies there is counted once.
 * <p>
 * Things are taken out of it as out of a chest. They are put in side by side, the top first, then the four sides and the
 * bottom last, see {@link #ways}: never by {@link #insert}, which takes nothing.
 */
final class SideAccess extends ItemAccess {
    record Face(Direction side, ItemAccess access) {
    }

    /**
     * Some of what lies there that stays.
     *
     * @param of    what is counted together: all that one rule names
     * @param count how many of it stay
     */
    record Leave(Object of, int count) {
    }

    /** The order the sides are tried in when something is put in. */
    private static final List<Direction> IN = List.of(Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.DOWN);

    private final List<Face> faces;
    /**
     * All sides of a block wrights know as a machine. It has a side for each thing: it gives at the bottom and nowhere else,
     * and what several of its sides would take goes in through the first of them only, so that logs do not end up as fuel too.
     */
    private final boolean machine;
    /** A furnace of any kind: it shows its fuel below too, and that is never taken for something it gives. */
    private final boolean burner;
    /** What is shown of what the sides give; null shows everything that lies there, also what they never give. */
    @javax.annotation.Nullable
    private final Predicate<ItemStack> shown;
    /** What stays of each kind, and is not shown; null when nothing does. */
    @javax.annotation.Nullable
    private final java.util.function.Function<ItemStack, Leave> leave;
    /** The number of the first slot of each side, and after the last how many there are. */
    private final int[] starts;

    private SideAccess(List<Face> faces, boolean machine, boolean burner, @javax.annotation.Nullable Predicate<ItemStack> shown,
            @javax.annotation.Nullable java.util.function.Function<ItemStack, Leave> leave) {
        this.faces = faces;
        this.machine = machine;
        this.burner = burner;
        this.shown = shown;
        this.leave = leave;
        this.starts = new int[faces.size() + 1];
        for (int i = 0; i < faces.size(); i++) {
            starts[i + 1] = starts[i] + faces.get(i).access().slots();
        }
    }

    /** @param sides one bit for each side: see {@link SideTag#bit} */
    static SideAccess of(ServerLevel level, BlockPos pos, int sides) {
        List<Face> faces = new ArrayList<>();
        BlockEntity entity = level.getBlockEntity(pos);
        for (Direction side : IN) {
            IItemHandler handler = (sides & SideTag.bit(side)) == 0 ? null : MachineAccess.side(level, pos, side);
            if (handler != null && faces.stream().noneMatch(face -> face.access().same(handler))) {
                faces.add(new Face(side, ItemAccess.of(handler, entity)));
            }
        }
        return new SideAccess(List.copyOf(faces), (sides & SideTag.ALL) == SideTag.ALL && MachineAccess.known(level, pos), entity instanceof AbstractFurnaceBlockEntity, null, null);
    }

    /** A whole chest, showing only what may be taken out of it. */
    static SideAccess whole(ItemAccess chest, Predicate<ItemStack> shown, java.util.function.Function<ItemStack, Leave> leave) {
        return new SideAccess(List.of(new Face(Direction.DOWN, chest)), false, false, shown, leave);
    }

    /** The same sides, showing only some of what can be taken out: a furnace shows its fuel below too, and never gives it. */
    SideAccess only(Predicate<ItemStack> next) {
        // The bottom comes first here: it is where a machine gives, and what another side shows too is counted there.
        List<Face> out = new ArrayList<>(faces.stream().filter(face -> face.side() == Direction.DOWN).toList());
        faces.stream().filter(face -> !machine && face.side() != Direction.DOWN).forEach(out::add);
        return new SideAccess(List.copyOf(out), machine, burner, next, leave);
    }

    /** The same sides without what is to stay: the first items of each kind are not shown, and cannot be taken. */
    SideAccess leaving(java.util.function.Function<ItemStack, Leave> next) {
        return new SideAccess(faces, machine, burner, shown, next);
    }

    /**
     * The sides this kind of thing goes in through, in the order they are tried: what the first has no room for goes to the
     * next. None when every one of them refuses it. A side that is only full now is one of them.
     */
    List<Face> ways(ServerLevel level, BlockPos pos, ItemStack stack) {
        List<Face> ways = new ArrayList<>();
        for (Face face : faces) {
            if (!(machine && face.side() == Direction.DOWN) && MachineAccess.lets(level, pos, face.side(), stack) && face.access().takesKind(stack)) {
                ways.add(face);
                if (machine) {
                    break;
                }
            }
        }
        return ways;
    }

    private int face(int slot) {
        int face = 0;
        while (starts[face + 1] <= slot) {
            face++;
        }
        return face;
    }

    private static ItemStack stack(Face face, int slot) {
        return face.access().stack(slot);
    }

    @Override
    public int slots() {
        return starts[faces.size()];
    }

    /** Empty also for a slot that another side has shown already, and for what is not to be shown. */
    @Override
    public ItemStack stack(int slot) {
        ItemStack stack = all(slot);
        Leave stays = leave == null || stack.isEmpty() ? null : leave.apply(stack);
        if (stays == null) {
            return stack;
        }
        int left = stays.count();
        for (int before = 0; before < slot && left > 0; before++) {
            ItemStack other = all(before);
            Leave same = other.isEmpty() ? null : leave.apply(other);
            left -= same != null && same.of().equals(stays.of()) ? other.getCount() : 0;
        }
        return left <= 0 ? stack : left >= stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - left);
    }

    private ItemStack all(int slot) {
        int at = face(slot);
        ItemStack stack = stack(faces.get(at), slot - starts[at]);
        if (stack.isEmpty() || shown != null && (!shown.test(stack) || !faces.get(at).access().gives(slot - starts[at]))) {
            return ItemStack.EMPTY;
        }
        if (at == 0) {
            return stack;
        }
        if (stack != stack(faces.get(at), slot - starts[at])) {
            // The block hands out a copy each time, so nobody can tell which slots are the same. Only its first side is counted.
            return ItemStack.EMPTY;
        }
        for (int face = 0; face < at; face++) {
            for (int other = 0; other < faces.get(face).access().slots(); other++) {
                // A side that shows it and does not give it is no reason to leave it when this one does.
                if (stack(faces.get(face), other) == stack && (shown == null || burner || faces.get(face).access().gives(other))) {
                    return ItemStack.EMPTY;
                }
            }
        }
        return stack;
    }

    @Override
    public ItemStack extract(int slot, int count) {
        int at = face(slot);
        ItemStack stack = stack(slot);
        return stack.isEmpty() ? ItemStack.EMPTY : faces.get(at).access().extract(slot - starts[at], leave == null ? count : Math.min(count, stack.getCount()));
    }

    @Override
    public ItemStack insert(ItemStack stack) {
        return stack;
    }

    @Override
    public ItemStack restore(int slot, ItemStack stack) {
        int at = face(slot);
        return faces.get(at).access().restore(slot - starts[at], stack);
    }

    @Override
    public boolean accepts(int slot, ItemStack stack) {
        return false;
    }

    @Override
    public int limit(int slot, ItemStack stack) {
        int at = face(slot);
        return faces.get(at).access().limit(slot - starts[at], stack);
    }

    @Override
    public boolean gives(int slot) {
        int at = face(slot);
        return faces.get(at).access().gives(slot - starts[at]);
    }

    @Override
    public boolean gone() {
        return !faces.isEmpty() && faces.getFirst().access().gone();
    }

    @Override
    public void changed() {
        if (!faces.isEmpty()) {
            faces.getFirst().access().changed();
        }
    }

    /** What can be taken out through these sides now, by kind. */
    Map<Item, Integer> given() {
        Map<Item, Integer> given = new LinkedHashMap<>();
        for (int slot = 0; slot < slots(); slot++) {
            ItemStack stack = stack(slot);
            if (!stack.isEmpty() && gives(slot)) {
                given.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
        }
        return given;
    }

    /**
     * How many of this stack one of the sides would take now, the one that takes the most.
     *
     * @param coming what else is on its way: a kind that needs an empty slot of its own leaves one less
     */
    int room(ServerLevel level, BlockPos pos, ItemStack stack, Map<Item, Integer> coming) {
        int most = 0;
        for (Face face : ways(level, pos, stack)) {
            ItemAccess access = face.access();
            ItemStack one = stack.copyWithCount(1);
            int room = 0;
            List<Integer> empty = new ArrayList<>();
            Map<Item, Boolean> lies = new HashMap<>();
            for (int slot = 0; slot < access.slots(); slot++) {
                ItemStack held = access.stack(slot);
                lies.put(held.getItem(), true);
                if (held.isEmpty() && access.accepts(slot, one) && access.tries(slot, one)) {
                    empty.add(access.limit(slot, stack));
                } else if (!held.isEmpty() && ItemStack.isSameItemSameComponents(held, stack) && access.accepts(slot, one)) {
                    room += Math.max(0, access.limit(slot, stack) - held.getCount());
                }
            }
            long others = coming.keySet().stream().filter(item -> item != stack.getItem() && !lies.containsKey(item)
                    && MachineAccess.lets(level, pos, face.side(), new ItemStack(item)) && MachineAccess.takes(access, new ItemStack(item)) > 0).count();
            for (int i = (int) others; i < empty.size(); i++) {
                room += empty.get(i);
            }
            most = Math.max(most, room);
        }
        return Math.min(most, stack.getCount());
    }
}
