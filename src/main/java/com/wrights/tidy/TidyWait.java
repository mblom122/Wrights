package com.wrights.tidy;

/** Why no wright goes to tidy now. Sent to the client by its place in the list. */
public enum TidyWait {
    NONE,
    /** There is no wright in the worn port, nor in a placed port around the player. */
    NO_WRIGHT,
    /** The free ones are all set to other work. */
    OTHER_WORK,
    /** The free ones are in a port with something on top of it. */
    BLOCKED,
    /** They are all out. */
    BUSY;

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
