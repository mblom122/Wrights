package com.wrights.drone;

import com.wrights.platform.Nbt;
import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.phys.Vec3;

/**
 * How far a wright is on its way through two portals ({@link Wormholes}). With the Wormhole research every wright may go from one
 * wrightport to another ({@link PortHops}): through a portal above a placed port, or a small one behind the back of the player who
 * wears one, and out of that of the other port. It does so when it {@link #leaveFor leaves} its port, comes {@link #homeBy home} to it
 * or {@link #cross crosses} between two places of work. Only an Apex with the Apex Wormhole research also {@link #leave goes} from its
 * port to a portal over its work and {@link #goHome back}, and {@link #slip slips} through two small ones from wherever it is. All that
 * takes the same short time however far it is. Land that sleeps is {@link #skip skipped} without a portal. The wright
 * ({@link com.wrights.entity.DroneEntity}) asks each tick what to do. Nothing here knows the world, so it can be tested alone.
 */
public final class PortalTrip {
    /** Blocks from the lower half of a port to the block the portal opens in. All blocks up to there have to be free. */
    public static final int ABOVE = 2;
    /** Where the portal lies over the floor of the port: a little over the middle of that block. */
    public static final double PORTAL_Y = ABOVE + 0.6D;
    /** How far over the wright the portal at a place of work opens. */
    public static final double OPEN_Y = 0.8D;
    /** The same for the small ones an Apex opens by itself. */
    public static final double SLIP_Y = 0.5D;
    /** How far over a wright behind its player's back the portal there opens: lower than the player's eyes. */
    public static final double PACK_Y = 0.5D;

    /** Ticks a wright waits in the port, so that the roof is open before it comes. */
    static final int WAIT = 1;
    public static final int RISE = 6;
    public static final int ARRIVE = 7;
    public static final int ENTER = 6;
    public static final int DOWN = 9;
    /** From inside a worn port out through its ring, and then up through the portal behind the player. */
    public static final int PACK_OUT = 11;
    /** Out of that portal, and in through the ring. */
    public static final int PACK_IN = 14;
    /** Ticks a wright is held between two ports: into the one portal, and out of the other. */
    public static final int CROSSES = ENTER + 2 + ARRIVE;
    /** Ticks the ring takes of {@link #PACK_OUT}, at its start, and of {@link #PACK_IN}, at its end. */
    private static final int RING_OUT = 7;
    private static final int RING_IN = 9;
    /** Ticks the portal takes of the same two, at the other end. The two parts meet in one tick. */
    private static final int LIFT = 5;
    private static final int DROP = 6;
    public static final int SLIP_IN = 3;
    public static final int SLIP_OUT = 5;
    /** The least it is out of sight. */
    static final int AWAY = 2;
    /** So long before it comes into sight it is put where it is going. The players' computers need that one tick. */
    static final int MOVE = 1;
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
        DOWN,
        /** Into the small portal an Apex opens where it is. */
        SLIP_IN,
        /** Out of the small portal beside the place it goes to. */
        SLIP_OUT,
        /** Out of the port a player wears, and into the portal behind that player. */
        PACK_OUT,
        /** Out of the portal behind the player, and into the port the player wears. */
        PACK_IN,
        /** From outside into the portal behind a player, on the way to another port. */
        PACK_ENTER,
        /** Out of the portal behind a player, on the way from another port to a place of work. */
        PACK_ARRIVE;

        /** Nothing of the wright is to be seen. */
        public boolean hidden() {
            return this == WAIT || this == AWAY;
        }

        public boolean portal() {
            return this == RISE || this == ARRIVE || this == ENTER || this == DOWN || slips() || pack();
        }

        /** The portal is one of the small ones an Apex opens by itself. */
        public boolean slips() {
            return this == SLIP_IN || this == SLIP_OUT;
        }

        /** It is behind the player who wears its port, and moves with that player. */
        public boolean pack() {
            return this == PACK_OUT || this == PACK_IN || this == PACK_ENTER || this == PACK_ARRIVE;
        }

        /** It goes into the portal, and not out of it. */
        public boolean in() {
            return this == RISE || this == ENTER || this == SLIP_IN || this == PACK_OUT || this == PACK_ENTER;
        }

        /** Ticks of this stage before its portal begins to open. */
        public int before() {
            return this == PACK_OUT ? PortalTrip.PACK_OUT - LIFT : 0;
        }

        /** Ticks it takes to go through the portal. */
        public int through() {
            return this == PACK_OUT ? LIFT : this == PACK_IN ? DROP : ticks();
        }

        /** Ticks it takes to go through the ring of a worn port. */
        public int ring() {
            return this == PACK_OUT ? RING_OUT : this == PACK_IN ? RING_IN : 0;
        }

        /** How far it is into a worn port after that many ticks: 0 behind the player, 1 gone inside. */
        public float inside(float ticks) {
            return switch (this) {
                case PACK_OUT -> Math.clamp(1.0F - ticks / RING_OUT, 0.0F, 1.0F);
                case PACK_IN -> Math.clamp((ticks - (PortalTrip.PACK_IN - RING_IN)) / RING_IN, 0.0F, 1.0F);
                default -> 0.0F;
            };
        }

        /** It can work already: it is there, and only the picture of it still comes out of the portal. */
        public boolean there() {
            return this == ARRIVE || this == SLIP_OUT;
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
                case SLIP_IN -> PortalTrip.SLIP_IN;
                case SLIP_OUT -> PortalTrip.SLIP_OUT;
                case PACK_OUT -> PortalTrip.PACK_OUT;
                case PACK_IN -> PortalTrip.PACK_IN;
                case PACK_ENTER -> LIFT;
                case PACK_ARRIVE -> DROP;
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

    private enum Kind {
        /** Through the portals of a port. */
        PORT,
        /** Through the small ones of an Apex. */
        SLIP,
        /** In through the portal of one port and out of the portal of another. */
        CROSS,
        /** Without a portal, past land where nothing moves. Nobody is there to see it. */
        SKIP
    }

    private static final Map<Object, Long> NEXT = new HashMap<>();

    private Stage stage = Stage.NONE;
    private Kind kind = Kind.PORT;
    private int left;
    /** Ticks it is out of sight after this stage. */
    private int away = AWAY;
    private boolean home;
    /** It is at the port and not at the place of work. */
    private boolean atPort;
    /** It goes from one place of work to another: the end it starts at counts as the port, but is none. */
    private boolean hops;
    /** The port is the one a player wears, wherever that player is by now. */
    private boolean pack;
    /** The same for the port at the other end, when it crosses from one to another. */
    private boolean packFar;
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

    /** On its way out, and not there yet. As soon as it comes out of the portal it can work, so the portals cost no time. One that crosses to another port has a way to fly from there. */
    public boolean leaving() {
        return out() && (crosses() || !stage.there());
    }

    /** From one port to another. */
    public boolean crosses() {
        return on() && kind == Kind.CROSS;
    }

    /** It comes out behind the player who wears a port, wherever that player is by then. Only for one that {@link #crosses}. */
    public boolean toPack() {
        return crosses() && packFar;
    }

    /** Whether it goes through the small portals of an Apex. It then comes out beside {@link #far}, and not in it. */
    public boolean slips() {
        return on() && kind == Kind.SLIP;
    }

    /** Whether it can stay where it is when the other end sleeps by now. One in a placed port cannot: it waits. */
    public boolean canStay() {
        return kind != Kind.PORT || pack;
    }

    /** It is at the port a player wears, and has to be kept behind that player: in sight, or waiting inside. */
    public boolean atPack() {
        return on() && (atPort ? pack : packFar);
    }

    /** The end at the place of work. */
    @Nullable
    public Vec3 far() {
        return far;
    }

    /** Ticks a flight that long takes for a rotor of that tier: fast at first, and slower over the last eight blocks. */
    public static int flight(double blocks, int rotor) {
        return Math.min(LONGEST, flown(blocks, rotor));
    }

    /** The same without a limit, to compare two ways. */
    public static int flown(double blocks, int rotor) {
        double step = WrightTier.flyClose(rotor);
        int ticks = 0;
        for (double left = blocks; left > 0.0D; ticks++) {
            left -= left > 8.0D ? step * 2.1D : step;
        }
        return ticks;
    }

    /**
     * How long a wright has to wait for its turn at the portal of that port. It takes that turn.
     *
     * @param port the place of a placed port, or the id of the player who wears one
     */
    public static int turn(Object port, long now) {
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
        this.pack = false;
        this.packFar = false;
        this.kind = Kind.PORT;
        this.away = AWAY;
        set(free ? Stage.WAIT : Stage.AWAY, free ? WAIT + turn : away);
    }

    /**
     * Leaves its port for another one, out through that one's portal.
     *
     * @param port    where the port stands, or the player who wears it
     * @param far     where it comes out, below the portal of the other port
     * @param pack    it leaves the port a player wears
     * @param packFar the other one is that
     */
    public void leaveFor(BlockPos port, Vec3 far, boolean pack, boolean packFar, int turn) {
        leave(port, far, turn, true);
        this.pack = pack;
        this.packFar = packFar;
        this.kind = Kind.CROSS;
    }

    /** Leaves the port a player wears. */
    public void leavePack(BlockPos player, Vec3 far, int turn) {
        leave(player, far, turn, true);
        this.pack = true;
    }

    /**
     * Goes from one port to another. It is below the portal of the first one now, outside the port. How far it is makes no
     * difference to the time.
     *
     * @param far     where it comes out, below the portal of the other port
     * @param pack    the first port is one that a player wears
     * @param packFar the other one is
     */
    public void cross(BlockPos from, Vec3 far, boolean pack, boolean packFar) {
        between(from, far, Kind.CROSS);
        this.pack = pack;
        this.packFar = packFar;
        this.away = AWAY;
        Stage enter = pack ? Stage.PACK_ENTER : Stage.ENTER;
        set(enter, enter.ticks());
    }

    /** It cannot come out of the other port any more. Out again where it went in, to fly from there. */
    public void back() {
        packFar = pack;
        moved(0);
    }

    /** An Apex goes through a small wormhole of its own, from wherever it is. How far it is makes no difference to the time. */
    public void slip(BlockPos from, Vec3 far) {
        between(from, far, Kind.SLIP);
        this.away = 1;
        set(Stage.SLIP_IN, SLIP_IN);
    }

    /** It flies on where the land is awake again, after the ticks the flight over the land between takes. */
    public void skip(BlockPos from, Vec3 far, int usual) {
        between(from, far, Kind.SKIP);
        this.away = Math.max(AWAY, usual);
        set(Stage.AWAY, away);
    }

    private void between(BlockPos from, Vec3 far, Kind kind) {
        this.port = from.immutable();
        this.far = far;
        this.home = false;
        this.atPort = true;
        this.hops = true;
        this.pack = false;
        this.packFar = false;
        this.kind = kind;
    }

    /**
     * Home from another port, below whose portal it is now.
     *
     * @param port    its own placed port, or null for the one its player wears
     * @param packFar the port it is at now is one that a player wears
     */
    public void homeBy(@Nullable BlockPos port, Vec3 at, boolean packFar) {
        between(BlockPos.containing(at), at, Kind.CROSS);
        this.pack = packFar;
        Stage enter = packFar ? Stage.PACK_ENTER : Stage.ENTER;
        set(enter, enter.ticks());
        goHome(port, at);
    }

    /** It is in the port it left or below its roof, and not outside. */
    public boolean inside() {
        return on() && atPort && !hops && !pack;
    }

    /** It leaves that port, or lands in it. */
    public boolean at(@Nullable BlockPos port) {
        return on() && atPort && !hops && (port == null ? pack : !pack && port.equals(this.port));
    }

    /** The placed port it left or lands in. */
    @Nullable
    public BlockPos port() {
        return port;
    }

    /** Its work is somewhere else by now. It comes out there, when it has not been put at the other end yet. */
    public void aim(Vec3 far) {
        if (out() && atPort && kind != Kind.SKIP && kind != Kind.CROSS) {
            this.far = far;
        }
    }

    /**
     * Turns home, from wherever it is.
     *
     * @param port the placed port, or null for the one its player wears
     * @param at   where it is now
     */
    public void goHome(@Nullable BlockPos port, Vec3 at) {
        boolean there = at(port);
        boolean toPack = port == null;
        // Between two ports it is at one of them now, and goes in there.
        boolean crosses = crosses();
        boolean goesIn = crosses && stage.in();
        boolean fromPack = crosses && (atPort ? pack : packFar);
        if (!crosses) {
            this.kind = Kind.PORT;
        }
        if (hops) {
            // It was outside a port all the time.
            atPort = false;
            hops = false;
        }
        Vec3 back = !crosses && on() && atPort ? far : at;
        boolean hidden = stage.hidden();
        boolean inside = stage == Stage.WAIT;
        boolean lands = stage == Stage.DOWN || stage == Stage.PACK_IN;
        this.port = toPack ? BlockPos.containing(at) : port.immutable();
        this.pack = toPack;
        this.home = true;
        if (there) {
            if (inside) {
                // It has not left yet.
                set(lands(), 1);
            } else if (!lands) {
                set(Stage.AWAY, AWAY);
            }
            return;
        }
        this.packFar = fromPack;
        this.far = back;
        this.away = AWAY;
        if (hidden || atPort && on() && !goesIn) {
            set(Stage.AWAY, AWAY);
        } else if (!goesIn) {
            Stage enter = fromPack ? Stage.PACK_ENTER : Stage.ENTER;
            set(enter, enter.ticks());
        }
        this.atPort = false;
    }

    private Stage lands() {
        return pack ? Stage.PACK_IN : Stage.DOWN;
    }

    private Stage rises() {
        return pack ? Stage.PACK_OUT : Stage.RISE;
    }

    /**
     * Only the last part: out of the portal and into the port, after that many ticks.
     *
     * @param pack the port is the one worn by the player who is there
     */
    public void land(BlockPos port, boolean pack, int after) {
        this.port = port.immutable();
        this.pack = pack;
        this.packFar = false;
        this.far = null;
        this.kind = Kind.PORT;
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
        } else if (stage == lands()) {
            set(rises(), rises().ticks());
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
                set(rises(), rises().ticks());
                return Step.RISES;
            }
            case RISE, ENTER, SLIP_IN, PACK_OUT, PACK_ENTER -> {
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
        moved(0);
    }

    /** @param turn ticks it waits for its turn at the portal it comes out of */
    public void moved(int turn) {
        atPort = home;
        hops = false;
        left = Math.max(left, MOVE + turn);
    }

    /** It stays out of sight until it can be put at the other end. */
    public void hold() {
        left = MOVE + 1;
    }

    public void emerge() {
        if (kind == Kind.SKIP) {
            clear();
            return;
        }
        if (kind == Kind.SLIP) {
            set(Stage.SLIP_OUT, SLIP_OUT);
            return;
        }
        Stage next = home ? lands() : packFar ? Stage.PACK_ARRIVE : Stage.ARRIVE;
        set(next, next.ticks());
    }

    public void clear() {
        stage = Stage.NONE;
        kind = Kind.PORT;
        left = 0;
        atPort = false;
        hops = false;
        pack = false;
        packFar = false;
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
        if (pack) {
            tag.putBoolean("Pack", true);
        }
        if (packFar) {
            tag.putBoolean("PackFar", true);
        }
        if (kind != Kind.PORT) {
            tag.putString("Kind", kind.name());
        }
        tag.put("Port", Nbt.writeBlockPos(port));
        if (far != null) {
            tag.putDouble("X", far.x);
            tag.putDouble("Y", far.y);
            tag.putDouble("Z", far.z);
        }
        return tag;
    }

    public void load(CompoundTag tag) {
        clear();
        port = Nbt.readBlockPos(tag, "Port").orElse(null);
        far = tag.contains("X") ? new Vec3(Nbt.getDouble(tag, "X"), Nbt.getDouble(tag, "Y"), Nbt.getDouble(tag, "Z")) : null;
        home = Nbt.getBoolean(tag, "Home");
        for (Stage one : Stage.values()) {
            if (port != null && (home || far != null) && one.name().equals(Nbt.getString(tag, "Stage"))) {
                stage = one;
            }
        }
        left = Math.clamp(Nbt.getInt(tag, "Left"), 0, LONGEST);
        kind = !on() ? Kind.PORT : switch (Nbt.getString(tag, "Kind")) {
            case "SLIP" -> Kind.SLIP;
            case "SKIP" -> Kind.SKIP;
            case "CROSS" -> Kind.CROSS;
            default -> Kind.PORT;
        };
        kind = home && kind != Kind.CROSS ? Kind.PORT : kind;
        away = Math.clamp(Nbt.getInt(tag, "Away"), kind == Kind.SLIP ? 1 : AWAY, LONGEST);
        pack = on() && (kind == Kind.PORT || kind == Kind.CROSS) && Nbt.getBoolean(tag, "Pack");
        packFar = kind == Kind.CROSS && Nbt.getBoolean(tag, "PackFar");
        atPort = on() && Nbt.getBoolean(tag, "AtPort");
        hops = atPort && Nbt.getBoolean(tag, "Hops");
        if (hops && !home && kind == Kind.PORT) {
            // An older version opened a portal between two places of work. It goes on without one.
            kind = Kind.SKIP;
            if (stage == Stage.ENTER) {
                set(Stage.AWAY, left + away);
            }
        }
    }
}
