package com.wrights.logistics;

import java.util.List;

import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.Swarm;

/**
 * What hauling asks about ports: which ports have work, which chests belong together, which wrights may carry and
 * in what order, and which port pays. The planner asks here and nowhere else, so another answer can be put in
 * without touching the planner: {@link #PER_PORT} is how it is today, each placed port on its own.
 */
public interface HaulDispatch {
    /** The placed ports to plan for, taken in turn. A port with no chest of its own is one when it works on others' chests. */
    List<NetKey> ports(StorageLedger ledger);

    /**
     * The chests the wrights of this port carry between. Every chest a wright of the port fetches from or brings to
     * is one of these, on the way as well: a chest left out is never used, also when all the others are full.
     *
     * @return a net with the same key. What waits at the port and its digital storage follow the key, not the chests
     */
    StorageNet together(StorageLedger ledger, NetKey net);

    /**
     * The wrights that may be sent on a haul for this port now, the one to send first at the front. Those that
     * {@link #payer} gives the same port must stand in that port's own order.
     */
    List<Swarm.Unit> carriers(MinecraftServer server, StorageLedger ledger, ServerLevel level, WrightportBlockEntity port);

    /**
     * The port that pays for a haul this wright flies for {@code port}: the one the wright lives in. It leaves from
     * there and comes home there, and the haul is planned from that port's {@link #together}.
     */
    WrightportBlockEntity payer(ServerLevel level, WrightportBlockEntity port, Swarm.Unit wright);

    /** Each placed port on its own: its own tagged chests, its own wrights, its own energy. */
    HaulDispatch PER_PORT = new HaulDispatch() {
        @Override
        public List<NetKey> ports(StorageLedger ledger) {
            // Only placed ports haul. A personal net has no wrights standing by it.
            java.util.Set<NetKey> nets = new java.util.LinkedHashSet<>(ledger.netKeys());
            // A port without chests may still have something waiting for its digital storage.
            ledger.heldPorts().forEach(port -> nets.add(NetKey.placed(port)));
            return nets.stream().filter(NetKey::isPlaced).toList();
        }

        @Override
        public StorageNet together(StorageLedger ledger, NetKey net) {
            return PortStorage.hauls(ledger, ledger.net(net));
        }

        @Override
        public List<Swarm.Unit> carriers(MinecraftServer server, StorageLedger ledger, ServerLevel level, WrightportBlockEntity port) {
            return HaulPlanner.idleWrights(server, ledger, level, port);
        }

        @Override
        public WrightportBlockEntity payer(ServerLevel level, WrightportBlockEntity port, Swarm.Unit wright) {
            return port;
        }
    };

    /** Holds the answer in use. */
    final class Current {
        private static HaulDispatch dispatch = PER_PORT;

        private Current() {
        }
    }

    static HaulDispatch get() {
        return Current.dispatch;
    }

    /** Puts another answer in. Null puts {@link #PER_PORT} back. */
    static void set(HaulDispatch dispatch) {
        Current.dispatch = dispatch == null ? PER_PORT : dispatch;
    }

    /** The net of the port at {@code port}, as hauling sees it. */
    static StorageNet netOf(StorageLedger ledger, GlobalPos port) {
        return get().together(ledger, NetKey.placed(port));
    }
}
