package com.wrights.logistics;

import javax.annotation.Nullable;

/**
 * Why a chest with work waiting is not being served: a Dump chest that holds items, or a Request chest that is
 * short. The most basic cause comes first, so the player is told of the first thing to put right.
 */
public enum WaitReason {
    /** The chest is in no placed port's net: none of the owner's ports covers it. */
    NO_PORT("no_port", true),
    NO_WRIGHTS("no_wrights", true),
    NO_POWER("no_power", true),
    /** The chest cannot be opened where it stands. */
    BLOCKED("blocked", true),
    /** No storage chest takes what lies in the Dump chest. Names the item. */
    NO_ROOM("no_room", true),
    /** No chest holds what the Request chest asks for. Names the item. */
    NO_STOCK("no_stock", true),
    /** Every wright is out. Told only after a long wait, and it is no fault. */
    BUSY("busy", false),
    /** A port covers the chest, but the chest was tagged or set down before the port was, and is in no port's net. */
    NOT_JOINED("not_joined", true),
    /** The owner lets none of the port's wrights carry between chests. */
    NOT_ALLOWED("not_allowed", true),
    /** What was carried between the chest and the digital storage kept coming back, so the two are left alone for a while. */
    COMES_BACK("comes_back", true),
    /** The chest the items were for took none of them, and is left alone for a while. */
    REFUSED("refused", true),
    /** A block is in the way above the port, so its wrights cannot leave. */
    PORT_BLOCKED("port_blocked", true),
    /** The port is in charge of the chest, but its player has set it to use other storage or none. */
    NOT_USED("not_used", true),
    /** The only chest that holds or takes the item is in a chunk that is not loaded. Names the item. */
    NOT_LOADED("not_loaded", true),
    /** The wrights that are free are set to other work than carrying. */
    OTHER_WORK("other_work", true),
    /** A machine that did not hold what it was given. Wrights leave it alone until it is tagged again. */
    STOPPED("stopped", true),
    /** The player has paused this kind of carrying on the Logistics page. */
    PAUSED("paused", false),
    /** One tag of a block brings in what another of its tags would take out again, so it stays. Names the item. */
    SAME_BLOCK("same_block", true),
    /** Every side the block may be filled through has been tried, and none of them takes what is to go in. Names the item. */
    NO_SIDE("no_side", true);

    /** Ticks a chest must wait with nothing moving before anything is said. */
    public static final long SHORT_WAIT = 100L;
    /** Ticks before "all wrights are busy" is said. */
    public static final long LONG_WAIT = 600L;

    private final String id;
    private final boolean warns;

    WaitReason(String id, boolean warns) {
        this.id = id;
        this.warns = warns;
    }

    public String id() {
        return id;
    }

    /** Whether it is shown as a warning. A busy crew is only told of. */
    public boolean warns() {
        return warns;
    }

    public String key() {
        return "menu.wrights.wait_" + id;
    }

    /** Whether the sentence names an item. */
    public boolean namesItem() {
        return this == NO_ROOM || this == NO_STOCK || this == NOT_LOADED || this == SAME_BLOCK || this == NO_SIDE;
    }

    /** Whether the sentence tells in how many minutes wrights try again. */
    public boolean namesTime() {
        return this == COMES_BACK || this == REFUSED;
    }

    @Nullable
    public static WaitReason byOrdinal(int ordinal) {
        return ordinal < 0 || ordinal >= values().length ? null : values()[ordinal];
    }

    /**
     * @param placed    the chest is in the net of a placed port that stands
     * @param covered   a port of the owner covers the chest, whether the chest is in its net or not
     * @param wrights   whole wrights in that port, out or in
     * @param allowed   the owner lets at least one of them carry
     * @param power     the port can pay for the haul that waits
     * @param reachable the chest can be opened
     * @param place     there is somewhere to carry to, or to fetch from
     * @param request   the chest is a Request chest
     * @param idle      a wright of the port is free to go
     * @param waited    ticks the work has waited with nothing moving
     * @return null when there is nothing to say yet
     */
    @Nullable
    public static WaitReason pick(boolean placed, boolean covered, int wrights, boolean allowed, boolean power, boolean reachable, boolean place, boolean request,
            boolean idle, long waited) {
        if (waited < SHORT_WAIT) {
            return null;
        }
        if (!placed) {
            return covered ? NOT_JOINED : NO_PORT;
        }
        if (wrights <= 0) {
            return NO_WRIGHTS;
        }
        if (!allowed) {
            return NOT_ALLOWED;
        }
        if (!power) {
            return NO_POWER;
        }
        if (!reachable) {
            return BLOCKED;
        }
        if (!place) {
            return request ? NO_STOCK : NO_ROOM;
        }
        return !idle && waited >= LONG_WAIT ? BUSY : null;
    }
}
