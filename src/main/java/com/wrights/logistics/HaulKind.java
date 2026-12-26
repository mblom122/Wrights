package com.wrights.logistics;

import java.util.Locale;

/** Carrying that goes on by itself, from the roles of the player's chests. Each kind can be paused, and has its own choice of who carries. */
public enum HaulKind {
    /** What lies in Dump chests is carried to where it belongs. */
    DUMP(ChestRole.DUMP),
    /** Request chests are kept filled. */
    REQUEST(ChestRole.REQUEST),
    /** Machines are fed, and what they have made is carried out. */
    MACHINE(ChestRole.MACHINE);

    private final ChestRole role;

    HaulKind(ChestRole role) {
        this.role = role;
    }

    /** The chests it is there for. */
    public ChestRole role() {
        return role;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The kind that a haul between chests of these roles belongs to. */
    public static HaulKind of(ChestRole from, ChestRole to) {
        return to == ChestRole.REQUEST ? REQUEST : from == ChestRole.MACHINE || to == ChestRole.MACHINE ? MACHINE : DUMP;
    }

    /** The kind that serves chests of this role, or null for one that nothing is done for by itself. */
    @javax.annotation.Nullable
    public static HaulKind of(ChestRole role) {
        for (HaulKind kind : values()) {
            if (kind.role == role) {
                return kind;
            }
        }
        return null;
    }
}
