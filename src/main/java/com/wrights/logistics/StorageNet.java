package com.wrights.logistics;

import java.util.ArrayList;
import java.util.List;

/** The tagged chests that work together: those of one placed port, or one player's personal ones. */
public record StorageNet(NetKey key, List<ChestTag> chests) {
    public StorageNet {
        chests = List.copyOf(chests);
    }

    public boolean isEmpty() {
        return chests.isEmpty();
    }

    public List<ChestTag> withRole(ChestRole role) {
        List<ChestTag> found = new ArrayList<>();
        for (ChestTag chest : chests) {
            if (chest.role() == role) {
                found.add(chest);
            }
        }
        return found;
    }
}
