package com.wrights.drone;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.phys.Vec3;

/**
 * How far a wright is on its way between a placed wrightport and a place of work. It goes through a portal above the port
 * and another one over the work, and is out of sight between them for as long as the flight would have taken. The wright
 * ({@link com.wrights.entity.DroneEntity}) asks each tick what to do. Nothing here knows the world, so it can be tested alone.
 */
public final class PortalTrip {
    /** Blocks from the lower half of a port to the block the portal opens in. All blocks up to there have to be free. */
    public static final int ABOVE = 2;
    /** Where the portal lies over the floor of the port: a little over the middle of that block. */
    public static final double PORTAL_Y = ABOVE + 0.6D;
    /** How far over the wright the portal at a place of work opens. */
    public static final double OPEN_Y = 0.8D;

    /** Ticks a wright waits in the port, so that the roof is open before it comes. */
    static final int WAIT = 1;
    public static final int RISE = 6;
    public static final int ARRIVE = 7;
    public static final int ENTER = 7;
    public static final int DOWN = 11;
    /** The least it is out of sight. The portal behind it closes in that time. */
    static final int AWAY = 3;
    /** So long before it comes into sight it is put where it is going. */
    static final int MOVE = 2;
    /** Wrights from one port go through its portal one after another, so many ticks apart, and the last never waits longer than that. */
    private static final int GAP = 1;
    private static final int LONGEST_WAIT = 2;
    /** No flight counts as longer. */
    private static final int LONGEST = 200;

    public enum Stage {
        /** Not on a trip. */
        NONE,
        /** In the port, before it leaves. */
        WAIT,
        /** Up out of the port and through the portal. */
        RISE,
        /** Between the portals. */
        AWAY,
        /** Out of the portal at the place of work. */
        ARRIVE,
        /** Into the portal at the place of work. */
        ENTER,
        /** Out of the portal and down into the port. */
        DOWN;

        /** Nothing of the wright is to be seen. */
        public boolean hidden() {
            return this == WAIT || this == AWAY;
        }

        public boolean portal() {
            return this == RISE || this == ARRIVE || this == ENTER || this == DOWN;
        }

        /** The portal is the one above the port. */
        public boolean atPort() {
            return this == RISE || this == DOWN;
        }

        public int ticks() {
            return switch (this) {
                case RISE -> PortalTrip.RISE;
                case ARRIVE -> PortalTrip.ARRIVE;
                case ENTER -> PortalTrip.ENTER;
                case DOWN -> PortalTrip.DOWN;
                default -> 1;
            };
        }
    }

    /** What the wright has to do now. */
    public enum Step {
        GO,
        /** It starts to rise out of the port. */
        RISES,
        /** Put it at the other end and call {@link #moved}, or {@link #hold} when that is not possible yet. */
        MOVE,
        /** It comes out of the other portal: call {@link #emerge}, or {@link #clear} when it is home without that. */
        EMERGE,
        /** The trip is over. */
        DONE
    }

    private static final Map<GlobalPos, Long> NEXT = new HashMap<>();

    private Stage stage = Stage.NONE;
    private int left;
    /** Ticks it is out of sight after this stage. */
    private int away = AWAY;
    /** Ticks it is still seen on its way out, or waits. */
    private int spent;
    private boolean home;
    /** It is at the port and not at the place of work. */
    private boolean atPort;
    /** It goes from one place of work to another: the end it starts at counts as the port, but is none. */
    private boolean hops;
    @Nullable
    private BlockPos port;
    @Nullable
    private Vec3 far;

    public Stage stage() {
        return stage;
    }

    public boolean on() {
        return stage != Stage.NONE;
    }

    public boolean home() {
        return on() && home;
    }

    public boolean out() {
        return on() && !home;
    }

    /** On its way out, and not there yet. As soon as it comes out of the portal it can work, so the portals cost no time. */
    public boolean leaving() {
        return out() && stage != Stage.ARRIVE;
    }

    /** The end at the place of work. */
    @Nullable
    public Vec3 far() {
        return far;
    }

    /** Ticks a flight that long takes for a rotor of that tier: fast at first, and slower over the last eight blocks. */
    public static int flight(double blocks, int rotor) {
        double step = WrightTier.flyClose(rotor);
        int ticks = 0;
        for (double left = blocks; left > 0.0D && ticks < LONGEST; ticks++) {
            left -= left > 8.0D ? step * 2.1D : step;
        }
        return ticks;
    }

    /** How long a wright has to wait for its turn at the portal of that port. It takes that turn. */
    public static int turn(GlobalPos port, long now) {
        if (NEXT.size() > 64) {
            NEXT.values().removeIf(next -> next <= now || next > now + LONGEST_WAIT + GAP);
        }
        long next = NEXT.getOrDefault(port, now);
        // One from another world, where the clock was ahead, does not count.
        long at = next < now || next > now + LONGEST_WAIT + GAP ? now : Math.min(next, now + LONGEST_WAIT);
        NEXT.put(port, at + GAP);
        return (int) (at - now);
    }

    /**
     * Leaves the port.
     *
     * @param turn  ticks to wait for its turn
     * @param free  the portal above the port can open. Without it the wright is just gone, and comes out at the other end.
     */
    public void leave(BlockPos port, Vec3 far, int turn, boolean free) {
        this.port = port.immutable();
        this.far = far;
        this.home = false;
        this.atPort = true;
        this.hops = false;
        int wait = WAIT + turn;
        this.away = AWAY;
        this.spent = free ? wait + RISE : 0;
        set(free ? Stage.WAIT : Stage.AWAY, free ? wait : away);
    }

    /**
     * Goes from one place of work to another that is too far away to fly to.
     *
     * @param from  the block it is in now
     * @param usual ticks the way may take. It takes longer only when the portals need more.
     */
    public void hop(BlockPos from, Vec3 far, int usual) {
        this.port = from.immutable();
        this.far = far;
        this.home = false;
        this.atPort = true;
        this.hops = true;
        this.away = Math.max(AWAY, usual - ENTER);
        set(Stage.ENTER, ENTER);
    }

    /** Its work is somewhere else by now. It comes out there, when it has not been put at the other end yet. */
    public void aim(Vec3 far) {
        if (out() && atPort) {
            this.far = far;
        }
    }

    /** Told when it starts: ticks until it can work. It takes longer only when the portals need more. */
    public void takes(int usual) {
        away = Math.max(AWAY, usual - spent);
        if (stage == Stage.AWAY && atPort && !home) {
            left = away;
        }
    }

    /**
     * Turns home, from wherever it is.
     *
     * @param at    where it is now
     * @param usual ticks the way may take. It takes longer only when the portals need more.
     */
    public void goHome(BlockPos port, Vec3 at, int usual) {
        if (hops) {
            // It was at a place of work all the time.
            atPort = false;
            hops = false;
        }
        boolean there = on() && atPort && port.equals(this.port);
        boolean hidden = stage.hidden();
        boolean inside = stage == Stage.WAIT;
        boolean lands = stage == Stage.DOWN;
        this.port = port.immutable();
        this.home = true;
        if (there) {
            if (inside) {
                // It has not left yet.
                set(Stage.DOWN, 1);
            } else if (!lands) {
                set(Stage.AWAY, MOVE);
            }
            return;
        }
        this.far = on() && atPort ? far : at;
        this.away = Math.max(AWAY, usual - ENTER - DOWN);
        if (hidden || atPort && on()) {
            set(Stage.AWAY, AWAY);
        } else {
            set(Stage.ENTER, ENTER);
        }
        if (stage == Stage.ENTER) {
            this.atPort = false;
        }
    }

    /** Only the last part: out of the portal and down into the port, after that many ticks. */
    public void land(BlockPos port, int after) {
        this.port = port.immutable();
        this.far = null;
        this.home = true;
        this.atPort = true;
        set(Stage.AWAY, Math.max(1, after));
    }

    /** It gets new work on its way home. From the port it goes back to where it came from, and its work takes it on from there. */
    public void again() {
        if (!home()) {
            return;
        }
        this.home = false;
        this.away = AWAY;
        if (far == null || stage == Stage.ENTER) {
            clear();
        } else if (stage == Stage.DOWN) {
            set(Stage.RISE, RISE);
        } else {
            set(Stage.AWAY, atPort ? AWAY : 1);
        }
    }

    public Step tick() {
        if (!on()) {
            return Step.DONE;
        }
        if (left > 0) {
            left--;
        }
        if (stage == Stage.AWAY && atPort != home && left <= MOVE) {
            return Step.MOVE;
        }
        if (left > 0) {
            return Step.GO;
        }
        switch (stage) {
            case WAIT -> {
                set(Stage.RISE, RISE);
                return Step.RISES;
            }
            case RISE, ENTER -> {
                set(Stage.AWAY, away);
                return Step.GO;
            }
            case AWAY -> {
                return Step.EMERGE;
            }
            default -> {
                clear();
                return Step.DONE;
            }
        }
    }

    public void moved() {
        atPort = home;
        hops = false;
        left = Math.max(left, MOVE);
    }

    /** It stays out of sight until it can be put at the other end. */
    public void hold() {
        left = MOVE + 1;
    }

    public void emerge() {
        set(home ? Stage.DOWN : Stage.ARRIVE, home ? DOWN : ARRIVE);
    }

    public void clear() {
        stage = Stage.NONE;
        left = 0;
        atPort = false;
        hops = false;
    }

    private void set(Stage stage, int ticks) {
        this.stage = stage;
        this.left = ticks;
    }

    @Nullable
    public CompoundTag save() {
        if (!on() || port == null) {
            return null;
        }
        CompoundTag tag = new CompoundTag();
        tag.putString("Stage", stage.name());
        tag.putInt("Left", left);
        tag.putInt("Away", away);
        tag.putBoolean("Home", home);
        tag.putBoolean("AtPort", atPort);
        if (hops) {
            tag.putBoolean("Hops", true);
        }
        tag.put("Port", NbtUtils.writeBlockPos(port));
        if (far != null) {
            tag.putDouble("X", far.x);
            tag.putDouble("Y", far.y);
            tag.putDouble("Z", far.z);
        }
        return tag;
    }

    public void load(CompoundTag tag) {
        clear();
        port = NbtUtils.readBlockPos(tag, "Port").orElse(null);
        far = tag.contains("X") ? new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z")) : null;
        home = tag.getBoolean("Home");
        for (Stage one : Stage.values()) {
            if (port != null && (home || far != null) && one.name().equals(tag.getString("Stage"))) {
                stage = one;
            }
        }
        left = Math.clamp(tag.getInt("Left"), 0, LONGEST);
        away = Math.clamp(tag.getInt("Away"), AWAY, LONGEST);
        atPort = on() && tag.getBoolean("AtPort");
        hops = atPort && tag.getBoolean("Hops");
    }
}
