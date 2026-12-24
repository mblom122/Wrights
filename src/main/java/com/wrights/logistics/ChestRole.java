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
    REQUEST;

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
