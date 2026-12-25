package com.wrights.logistics;

import java.util.Locale;

/** What a tagged chest is for. Wrights never touch a chest that has no tag. */
public enum ChestRole {
    /** Whatever is put in is carried away to where it belongs. */
    DUMP,
    /** Keeps items. Its filter says which ones. */
    STORAGE,
    /** Items lie ready here until a build or a request needs them. Nothing is delivered to it. */
    SUPPLY,
    /** Asks for items and is kept filled to a count. */
    REQUEST,
    /**
     * A furnace or another machine. Wrights put in what its filter names, keep its fuel up, and carry out what it
     * makes. Last, so that the numbers the other roles are sent as stay what they were.
     */
    MACHINE;

    /** The roles of a chest, in the order they are sent and saved: all but {@link #MACHINE}. */
    public static final java.util.List<ChestRole> CHESTS = java.util.List.of(DUMP, STORAGE, SUPPLY, REQUEST);

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static ChestRole byId(String id) {
        for (ChestRole role : values()) {
            if (role.id().equals(id)) {
                return role;
            }
        }
        return null;
    }

    public String nameKey() {
        return "commands.wrights.storage.role." + id();
    }
}
