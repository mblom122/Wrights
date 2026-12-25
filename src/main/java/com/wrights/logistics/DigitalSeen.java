package com.wrights.logistics;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;

/**
 * Whether carrying between a tagged chest and a digital storage network moves anything that lasts. An Applied
 * Energistics 2 storage bus or a Refined Storage external storage on a chest makes the chest a part of the
 * network: what a wright puts into the network lands in the chest it was taken from. An export bus or a pipe can
 * do the same more slowly.
 *
 * <p>Nothing is ever moved to find out. Two things are read:
 * <ul>
 * <li>The blocks beside the chest: a device of the network that reaches into the chest means the network sees
 * it. That is asked of the mod the network belongs to, see {@link DigitalStore.Spot#reaches}.</li>
 * <li>The loads that wrights carry anyway. Each one out of a chest into the network is counted, with how many of
 * the item the chest and the network hold. After a few loads with nothing to show for them, the chest no emptier
 * and the network no fuller, the two rest from each other, for longer each time. And a load that is seen to
 * come straight back, in the step it was put in or taken out, makes them rest at once.</li>
 * </ul>
 * So the energy spent on carrying a chest into the network in a ring is bounded, whatever makes the ring.
 *
 * <p>Loads out of the network into a Request chest are not counted that way. A chest that is emptied as fast as
 * it is filled, by hoppers that feed furnaces, while a farm fills the network as fast, looks just like a ring and
 * is an ordinary build. It is never made to rest for that.
 */
public final class DigitalSeen {
    /** How long what was read beside a chest is kept. */
    static final int FRESH_TICKS = 20;
    /** How many loads out of a chest into a network are counted before their result is first looked at. */
    static final int LOADS = 4;
    /** How long loads are counted together, from the first of them. */
    static final int WINDOW_TICKS = 6000;
    /** The first rest, a minute. Each rest after it is {@link #GROWTH} times longer, up to {@link #LONGEST_REST}. */
    static final int FIRST_REST = 1200;
    static final int GROWTH = 4;
    /** An hour. */
    static final int LONGEST_REST = 72_000;
    private static final int MOST = 4096;

    private record Pair(GlobalPos chest, GlobalPos network) {
    }

    private record Read(boolean reaches, long at) {
    }

    /** @param period how long this rest is, kept after it ends so that the next one is longer */
    private record Rest(long until, int period) {
    }

    private record Way(Pair pair, @Nullable Item item) {
    }

    private static final class Flow {
        private long since;
        private long carried;
        private int loads;
        private long chestAtStart;
        private long networkAtStart;
        /** The same for the last few loads alone. */
        private long lately;
        private int latelyLoads;
        private long chestLately;
        private long networkLately;
    }

    private static final Map<Pair, Read> READ = new HashMap<>();
    private static final Map<Pair, Rest> RESTS = new HashMap<>();
    private static final Map<Way, Flow> FLOWS = new HashMap<>();
    /** False only in tests of what happens when nothing can be read beside the chest. */
    private static boolean asking = true;

    private DigitalSeen() {
    }

    public static void reset() {
        READ.clear();
        RESTS.clear();
        FLOWS.clear();
        asking = true;
    }

    /** For tests: carry on as if nothing could be read beside a chest. */
    public static void asking(boolean on) {
        asking = on;
        READ.clear();
    }

    /**
     * True when nothing is to be carried between this chest and the network: a device of the network reaches into
     * the chest, or the two rest from each other.
     */
    public static boolean sees(DigitalStore.Spot network, ChestTag chest) {
        ServerLevel level = network.level();
        long now = level.getGameTime();
        if (resting(chest.pos(), network.pos(), now)) {
            return true;
        }
        if (!asking || !chest.pos().dimension().equals(level.dimension())) {
            return false;
        }
        Pair pair = new Pair(chest.pos(), network.pos());
        Read read = READ.get(pair);
        if (read == null || now < read.at() || now - read.at() >= FRESH_TICKS) {
            // Both halves of a double chest: a device on either reaches into all of it.
            boolean reaches = level.isLoaded(chest.pos().pos()) && network.reaches(chest.pos().pos())
                    || chest.other() != null && level.isLoaded(chest.other()) && network.reaches(chest.other());
            if (READ.size() >= MOST) {
                READ.clear();
            }
            read = new Read(reaches, now);
            READ.put(pair, read);
        }
        return read.reaches();
    }

    /**
     * Told when a load was seen to come straight back: put into the network and found in the chest it came from,
     * or taken from the network and found missing in a chest the network reads. The two rest at once.
     */
    static void ring(GlobalPos chest, GlobalPos network, long now) {
        rest(new Pair(chest, network), now);
    }

    /**
     * Told of every load a wright has carried out of a chest into the network, once it is delivered.
     *
     * @param count      how many items the load was
     * @param chestNow   how many of the item the chest holds after it
     * @param networkNow how many of the item the network holds after it
     * @return true when this load made the two rest: the last few loads left the chest no emptier and the network no fuller
     */
    static boolean carried(GlobalPos chest, GlobalPos network, @Nullable Item item, int count, long chestNow, long networkNow, long now) {
        if (count <= 0) {
            return false;
        }
        Pair pair = new Pair(chest, network);
        Way way = new Way(pair, item);
        Flow flow = FLOWS.get(way);
        if (flow != null && now - flow.since > WINDOW_TICKS) {
            // A whole count went by and what was carried stayed where it was put. Whatever made them rest before is over.
            RESTS.remove(pair);
        }
        if (flow == null || now < flow.since || now - flow.since > WINDOW_TICKS) {
            if (FLOWS.size() >= MOST) {
                FLOWS.clear();
            }
            flow = new Flow();
            flow.since = now;
            // As they stood before this load.
            flow.chestAtStart = chestNow + count;
            flow.networkAtStart = networkNow - count;
            FLOWS.put(way, flow);
        }
        if (flow.latelyLoads == 0) {
            flow.chestLately = chestNow + count;
            flow.networkLately = networkNow - count;
        }
        flow.carried += count;
        flow.loads++;
        flow.lately += count;
        flow.latelyLoads++;
        if (flow.latelyLoads >= LOADS) {
            // The last few loads by themselves: a ring that has found its pace shows here at once.
            long stayed = Math.max(flow.chestLately - chestNow, networkNow - flow.networkLately);
            boolean ring = stayed * 2 < flow.lately;
            flow.lately = 0;
            flow.latelyLoads = 0;
            if (ring) {
                rest(pair, now);
                return true;
            }
        }
        if (flow.loads < LOADS) {
            return false;
        }
        // What is left of all that carrying: the chest emptier, or the network fuller. The count goes on for as long
        // as that is at least half of it: an export bus sends back slowly, and only shows over many loads.
        long lasting = Math.max(flow.chestAtStart - chestNow, networkNow - flow.networkAtStart);
        if (lasting * 2 >= flow.carried) {
            return false;
        }
        rest(pair, now);
        return true;
    }

    private static void rest(Pair pair, long now) {
        Rest last = RESTS.get(pair);
        int period = last == null ? FIRST_REST : (int) Math.min(LONGEST_REST, (long) last.period() * GROWTH);
        if (RESTS.size() >= MOST) {
            RESTS.clear();
        }
        RESTS.put(pair, new Rest(now + period, period));
        FLOWS.keySet().removeIf(way -> way.pair().equals(pair));
    }

    /**
     * Forgets the loads counted out of this chest and ends its rest: a player has just had it open. What they put in
     * is no ring, though they may have taken the same items out of the network: against the numbers from before it
     * would look like one. If something does send the items back, that shows again after a few loads, and the next
     * rest is longer as always.
     */
    static void forgive(GlobalPos chest, long now) {
        FLOWS.keySet().removeIf(way -> way.pair().chest().equals(chest));
        RESTS.replaceAll((pair, rest) -> pair.chest().equals(chest) && now < rest.until() ? new Rest(now, rest.period()) : rest);
    }

    /** True while the chest and the network rest from each other. */
    public static boolean resting(GlobalPos chest, GlobalPos network, long now) {
        Rest rest = RESTS.get(new Pair(chest, network));
        return rest != null && now < rest.until() && now >= rest.until() - rest.period();
    }

    /** How many ticks are left of that rest, or 0 when they do not rest. */
    static long restLeft(GlobalPos chest, GlobalPos network, long now) {
        return resting(chest, network, now) ? RESTS.get(new Pair(chest, network)).until() - now : 0L;
    }

    /** For the Storage page: the network is known to reach into the chest, or the two rest from each other. */
    public static boolean part(GlobalPos chest, GlobalPos network, long now) {
        if (resting(chest, network, now)) {
            return true;
        }
        Read read = READ.get(new Pair(chest, network));
        return read != null && read.reaches() && now >= read.at() && now - read.at() < 10 * FRESH_TICKS;
    }
}
