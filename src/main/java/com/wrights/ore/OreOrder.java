package com.wrights.ore;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import com.wrights.dig.DigMode;
import com.wrights.platform.Nbt;

/** What a port keeps in stock: some kinds of ore, how many of each, and how to dig them. */
public final class OreOrder {
    /** The most of one kind a player can ask for. */
    public static final int MOST = 99_999;

    /** What the port does for its order, or what it waits for. */
    public enum State {
        MINING, SURVEYING, DONE, FULL, NET_FULL, NET_OFF, NO_POWER, BUSY, NO_CHEST, NO_ORE, NOT_LOADED, LAND_AWAY, PORT_AWAY, NO_MODULE, PAUSED, NO_RESEARCH, NO_LENS, NO_GAIN, NO_DIG, MAY_NOT, ADVENTURE, BLOCKED, OTHER_WORK;

        /** @param what the kind or the number it is about, or nothing */
        public Component text(Object what) {
            return Component.translatable("message.wrights.order_" + name().toLowerCase(java.util.Locale.ROOT), what);
        }
    }

    private final GlobalPos port;
    private final UUID owner;
    private final DigMode mode;
    private final Map<String, Integer> wants;
    /** The player has paused it. */
    boolean paused;
    /** The jobs it started that are not over, and the kind each digs. */
    final Map<UUID, String> jobs = new LinkedHashMap<>();

    // What follows is worked out again after the world is opened.
    State state = State.MINING;
    /** Why the job itself stands still, in its own words, or null. */
    @org.jetbrains.annotations.Nullable
    private Component why;
    /** The kind {@link State#NO_ORE} is about, or nothing. */
    String about = "";
    /** The power {@link State#NO_POWER} is about. */
    int power;
    /** Kinds that gave no job, and the tick to try them again. */
    final Map<String, Integer> rests = new HashMap<>();
    /** What was in stock when the last jobs for that kind began. */
    final Map<String, Long> before = new HashMap<>();
    /** Kinds the last jobs dug, and those that came into stock from it. */
    final Set<String> dug = new HashSet<>();
    final Set<String> gained = new HashSet<>();
    /** How many times in a row the jobs for a kind dug nothing. */
    final Map<String, Integer> tries = new HashMap<>();
    /** Server tick from when the digital storage is counted again. When it comes back, its parts join one after another. */
    int settled;
    /** Kinds of which only blocks are left that may not be dug. */
    final Set<String> barred = new HashSet<>();
    /** Kinds it has given up, and why. A new order starts them again. */
    final Map<String, State> stopped = new LinkedHashMap<>();
    final Map<String, Long> stock = new HashMap<>();
    /** Rises with each job, so that every kind gets its turn. */
    int turn;

    OreOrder(GlobalPos port, UUID owner, DigMode mode, Map<String, Integer> wants) {
        this.port = port;
        this.owner = owner;
        // What is gone at once never comes into stock.
        this.mode = mode.keeps() ? mode : DigMode.KEEP;
        this.wants = new LinkedHashMap<>();
        wants.forEach((kind, count) -> this.wants.put(kind, Math.clamp(count, 1, MOST)));
    }

    public GlobalPos port() {
        return port;
    }

    public UUID owner() {
        return owner;
    }

    public DigMode mode() {
        return mode;
    }

    public Map<String, Integer> wants() {
        return Collections.unmodifiableMap(wants);
    }

    /** Takes out what is not in the game any more. True when there was any. */
    boolean dropUnknown() {
        return wants.keySet().removeIf(kind -> !OreKinds.exists(kind));
    }

    public boolean paused() {
        return paused;
    }

    public State state() {
        return state;
    }

    public int power() {
        return power;
    }

    public long stock(String kind) {
        return stock.getOrDefault(kind, 0L);
    }

    /** What it does now, or what it waits for, in words. */
    public Component text() {
        return paused ? Component.translatable("menu.wrights.routine_paused") : why != null ? why : state.text(switch (state) {
            case NO_ORE, NO_GAIN, NO_DIG, MAY_NOT -> OreKind.name(about);
            case NO_POWER -> com.wrights.energy.PortEnergy.fe(power);
            default -> "";
        });
    }

    public boolean waits() {
        return state != State.MINING && state != State.SURVEYING && state != State.DONE;
    }

    void say(State state) {
        say(state, "", 0);
    }

    void say(State state, String about, int power) {
        this.state = state;
        this.about = about;
        this.power = power;
        why = null;
    }

    /** It waits for its job, which says why itself. Without a reason the wrights are just busy. */
    void sayJob(@org.jetbrains.annotations.Nullable Component why) {
        say(State.BUSY);
        this.why = why;
    }

    /** The storage of the port is what it waits for. @param kind one of those from {@link com.wrights.job.BuildJob#storageWait} */
    void sayStorage(int kind) {
        switch (kind) {
            case com.wrights.job.BuildJob.WAIT_NO_CHEST -> say(State.NO_CHEST);
            case com.wrights.job.BuildJob.WAIT_FULL, com.wrights.job.BuildJob.WAIT_CHEST_FULL -> say(State.FULL);
            case com.wrights.job.BuildJob.WAIT_NET_FULL -> say(State.NET_FULL);
            case com.wrights.job.BuildJob.WAIT_NET_OFF -> say(State.NET_OFF);
            default -> {
                String id = com.wrights.job.BuildJob.storageWait(kind);
                say(id == null ? State.NOT_LOADED : State.NO_CHEST);
                why = id == null ? null : Component.translatable("menu.wrights.why_" + id);
            }
        }
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.put("port", GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, port).getOrThrow());
        Nbt.putUUID(tag, "owner", owner);
        tag.putString("mode", mode.id());
        tag.putBoolean("paused", paused);
        ListTag kinds = new ListTag();
        wants.forEach((kind, count) -> {
            CompoundTag each = new CompoundTag();
            each.putString("kind", kind);
            each.putInt("count", count);
            kinds.add(each);
        });
        tag.put("wants", kinds);
        ListTag started = new ListTag();
        jobs.forEach((job, kind) -> {
            CompoundTag each = new CompoundTag();
            Nbt.putUUID(each, "job", job);
            each.putString("kind", kind);
            started.add(each);
        });
        tag.put("jobs", started);
        return tag;
    }

    /** Null for one that cannot be read. */
    @Nullable
    static OreOrder load(CompoundTag tag) {
        GlobalPos port = GlobalPos.CODEC.parse(NbtOps.INSTANCE, tag.get("port")).result().orElse(null);
        DigMode mode = DigMode.byId(Nbt.getString(tag, "mode"));
        Map<String, Integer> wants = new LinkedHashMap<>();
        for (Tag each : Nbt.getList(tag, "wants", Tag.TAG_COMPOUND)) {
            CompoundTag want = (CompoundTag) each;
            if (!Nbt.getString(want, "kind").isEmpty()) {
                wants.put(Nbt.getString(want, "kind"), Nbt.getInt(want, "count"));
            }
        }
        if (port == null || !Nbt.hasUUID(tag, "owner") || wants.isEmpty()) {
            return null;
        }
        OreOrder order = new OreOrder(port, Nbt.getUUID(tag, "owner"), mode == null ? DigMode.KEEP : mode, wants);
        order.paused = Nbt.getBoolean(tag, "paused");
        for (Tag each : Nbt.getList(tag, "jobs", Tag.TAG_COMPOUND)) {
            CompoundTag job = (CompoundTag) each;
            if (Nbt.hasUUID(job, "job")) {
                order.jobs.put(Nbt.getUUID(job, "job"), Nbt.getString(job, "kind"));
            }
        }
        return order;
    }
}
