package com.wrights.crew;

import com.wrights.platform.Nbt;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Who does one kind of job.
 *
 * @param chosen the wrights that go first or alone. Kept while everyone goes, so the choice is there when it is wanted again
 * @param never  the wrights that never go, whatever the rest says
 * @param ask    the player picks each time such a job starts
 */
public record CrewChoice(Mode mode, Set<UUID> chosen, Set<UUID> never, boolean ask) {
    public enum Mode {
        /** Everyone who is free. */
        EVERYONE,
        /** The chosen go first and the others help. */
        FIRST,
        /** Only the chosen. The job waits when they are away. */
        ONLY;

        static Mode at(int index) {
            return index >= 0 && index < values().length ? values()[index] : EVERYONE;
        }
    }

    /** What one wright does in this kind of job. */
    public enum Part {
        HELP, FIRST, ONLY, NEVER;

        public Part next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    /** More wrights than anyone has, so that a message can't be made endless. */
    private static final int MOST = 256;

    public static final CrewChoice EVERYONE = new CrewChoice(Mode.EVERYONE, Set.of(), Set.of(), false);

    /** Stands for a chosen one when none of those that were chosen can go, so that "only these" does not turn into everyone. */
    private static final UUID NOBODY = new UUID(0L, 0L);

    public CrewChoice {
        mode = mode == null ? Mode.EVERYONE : mode;
        chosen = held(chosen);
        never = held(never);
    }

    private static Set<UUID> held(Set<UUID> ids) {
        return ids == null || ids.isEmpty() ? Set.of() : java.util.Collections.unmodifiableSet(new LinkedHashSet<>(ids));
    }

    /** "Only these" with nobody chosen would never start, so then everyone goes. */
    public Mode works() {
        return chosen.stream().allMatch(never::contains) ? Mode.EVERYONE : mode;
    }

    /** True when it makes no difference who is asked. */
    public boolean plain() {
        return works() == Mode.EVERYONE && never.isEmpty();
    }

    public boolean allows(UUID wright) {
        return !NOBODY.equals(wright) && !never.contains(wright) && (works() != Mode.ONLY || chosen.contains(wright));
    }

    public boolean first(UUID wright) {
        return works() != Mode.EVERYONE && chosen.contains(wright) && !never.contains(wright);
    }

    /** Those who may go, the chosen first. Otherwise in the order they came. */
    public <T> List<T> order(List<T> wrights, Function<T, UUID> id) {
        if (plain()) {
            return wrights;
        }
        List<T> order = new ArrayList<>();
        for (boolean chosenNow : new boolean[] {true, false}) {
            for (T wright : wrights) {
                if (allows(id.apply(wright)) && first(id.apply(wright)) == chosenNow) {
                    order.add(wright);
                }
            }
        }
        return order;
    }

    /** The same without these, who are set to other work. When they are all that were to go alone, nobody goes. Not to be saved or sent. */
    public CrewChoice without(Set<UUID> others) {
        if (others.isEmpty()) {
            return this;
        }
        Set<UUID> in = new LinkedHashSet<>(chosen);
        Set<UUID> out = new LinkedHashSet<>(never);
        in.removeAll(others);
        out.addAll(others);
        if (works() == Mode.ONLY && out.containsAll(in)) {
            in.add(NOBODY);
        }
        return new CrewChoice(mode, in, out, ask);
    }

    public CrewChoice withMode(Mode mode) {
        return new CrewChoice(mode, chosen, never, ask);
    }

    public CrewChoice withAsk(boolean ask) {
        return new CrewChoice(mode, chosen, never, ask);
    }

    public CrewChoice toggle(UUID wright) {
        return with(wright, !chosen.contains(wright), false);
    }

    private CrewChoice with(UUID wright, boolean isChosen, boolean isNever) {
        Set<UUID> in = new LinkedHashSet<>(chosen);
        Set<UUID> out = new LinkedHashSet<>(never);
        if (isChosen) {
            in.add(wright);
        } else {
            in.remove(wright);
        }
        if (isNever) {
            out.add(wright);
        } else {
            out.remove(wright);
        }
        return new CrewChoice(mode, in, out, ask);
    }

    public Part part(UUID wright) {
        if (never.contains(wright)) {
            return Part.NEVER;
        }
        return !first(wright) ? Part.HELP : mode == Mode.ONLY ? Part.ONLY : Part.FIRST;
    }

    /** Sets what that wright does. FIRST and ONLY hold for the whole kind of job, so the other chosen ones follow along. */
    public CrewChoice withPart(UUID wright, Part part) {
        CrewChoice next = with(wright, part == Part.FIRST || part == Part.ONLY, part == Part.NEVER);
        return switch (part) {
            case FIRST -> next.withMode(Mode.FIRST);
            case ONLY -> next.withMode(Mode.ONLY);
            // The last chosen one is gone, and the next to be chosen should not find an old mode waiting.
            default -> next.chosen.isEmpty() ? next.withMode(Mode.EVERYONE) : next;
        };
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("mode", mode.ordinal());
        tag.putBoolean("ask", ask);
        tag.put("chosen", ids(chosen));
        tag.put("never", ids(never));
        return tag;
    }

    private static ListTag ids(Set<UUID> ids) {
        ListTag list = new ListTag();
        ids.forEach(id -> list.add(Nbt.createUUID(id)));
        return list;
    }

    public static CrewChoice load(CompoundTag tag) {
        return new CrewChoice(Mode.at(Nbt.getInt(tag, "mode")), ids(tag, "chosen"), ids(tag, "never"), Nbt.getBoolean(tag, "ask"));
    }

    private static Set<UUID> ids(CompoundTag tag, String key) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (Tag id : Nbt.getList(tag, key, Tag.TAG_INT_ARRAY)) {
            ids.add(Nbt.loadUUID(id));
        }
        return ids;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(mode.ordinal());
        buf.writeBoolean(ask);
        for (Set<UUID> ids : List.of(chosen, never)) {
            buf.writeVarInt(Math.min(MOST, ids.size()));
            ids.stream().limit(MOST).forEach(buf::writeUUID);
        }
    }

    public static CrewChoice read(FriendlyByteBuf buf) {
        Mode mode = Mode.at(buf.readVarInt());
        boolean ask = buf.readBoolean();
        return new CrewChoice(mode, readIds(buf), readIds(buf), ask);
    }

    private static Set<UUID> readIds(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MOST) {
            throw new io.netty.handler.codec.DecoderException("Too many wrights: " + count);
        }
        Set<UUID> ids = new LinkedHashSet<>();
        for (int i = 0; i < count; i++) {
            ids.add(buf.readUUID());
        }
        return ids;
    }
}
