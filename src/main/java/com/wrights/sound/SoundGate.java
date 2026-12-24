package com.wrights.sound;

import java.util.HashMap;
import java.util.Map;

/**
 * Lets one sound through where many are asked for at once: ten wrights leaving a port together, or a job for each mirrored
 * copy. Server thread only.
 */
public final class SoundGate {
    private static final int MAX = 256;

    private final int ticks;
    private final boolean sliding;
    private final Map<Object, Long> last = new HashMap<>();

    /**
     * @param ticks how long a key stays quiet after a sound
     * @param sliding whether being asked again starts that time over, so a steady stream is heard only once
     */
    public SoundGate(int ticks, boolean sliding) {
        this.ticks = ticks;
        this.sliding = sliding;
    }

    public boolean open(Object key, long now) {
        Long before = last.get(key);
        // A clock that went back belongs to another world.
        boolean open = before == null || now < before || now - before >= ticks;
        if (open || sliding) {
            if (last.size() >= MAX) {
                last.clear();
            }
            last.put(key, now);
        }
        return open;
    }
}
