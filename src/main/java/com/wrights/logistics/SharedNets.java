package com.wrights.logistics;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;

import com.wrights.drone.WrightLedger;

/**
 * One storage for all the ports that work together: a chest linked to any of them may be used by the others.
 * What a port is told to use, {@link PortStorage.Choice}, still decides; only a port with the storage network ticked uses this.
 *
 * <p>An ordinary chest that is only bound to a port is that port's own: nobody told it to be storage for the others. One
 * of the mod's own chests, or a chest the player tagged, is shared also while a port is bound to it.
 *
 * <p>Worked out when asked for and kept until a tag, a binding or a port changes, so asking costs no look over the chests.
 */
public final class SharedNets {
    /** What the answers were worked out from. */
    @Nullable
    private static StorageLedger tags;
    @Nullable
    private static WrightLedger ports;
    private static int tagVersion;
    private static int portVersion;

    /** The chests every port of a network shares, by the list of its ports: one list, the same for all of them. */
    private static final Map<List<BlockPos>, List<ChestTag>> SHARED = new java.util.IdentityHashMap<>();
    private static final Map<GlobalPos, StorageNet> NETS = new HashMap<>();
    /** The same for ports that leave their own bound chest alone. */
    private static final Map<GlobalPos, StorageNet> UNBOUND = new HashMap<>();
    /** Ports that plan their hauls as one, or null when it has not been asked for. */
    @Nullable
    private static List<List<GlobalPos>> teams;

    private SharedNets() {
    }

    public static void reset() {
        tags = null;
        ports = null;
        clear();
    }

    private static void clear() {
        SHARED.clear();
        NETS.clear();
        UNBOUND.clear();
        teams = null;
    }

    private static void fresh(MinecraftServer server, StorageLedger ledger) {
        WrightLedger now = WrightLedger.get(server);
        if (ledger != tags || now != ports || ledger.version() != tagVersion || now.version() != portVersion) {
            clear();
            tags = ledger;
            ports = now;
            tagVersion = ledger.version();
            portVersion = now.version();
        }
    }

    /** The ports that share storage with that one, itself among them, also those in chunks that are not loaded. */
    public static List<BlockPos> with(MinecraftServer server, GlobalPos port) {
        WrightLedger ledger = WrightLedger.get(server);
        UUID owner = ledger.owner(port.dimension(), port.pos());
        return owner == null ? List.of() : ledger.networks(owner, port.dimension()).network(port.pos());
    }

    /**
     * Every chest of a port's storage network: those of its own net and those of the ports it works with.
     *
     * @param bound with the chest bound to it. Without, that one is left out when being bound is all it is there for
     */
    public static StorageNet of(MinecraftServer server, StorageLedger ledger, GlobalPos port, boolean bound) {
        fresh(server, ledger);
        Map<GlobalPos, StorageNet> nets = bound ? NETS : UNBOUND;
        StorageNet net = nets.get(port);
        if (net == null) {
            net = make(server, ledger, port, bound);
            nets.put(port, net);
        }
        return net;
    }

    /** An ordinary chest that is in the net of the port because it is bound to it, and not because the player gave it a role. */
    static boolean onlyBound(ChestTag chest, @Nullable GlobalPos bound) {
        return bound != null && chest.bound() && chest.standsAt(bound);
    }

    private static StorageNet make(MinecraftServer server, StorageLedger ledger, GlobalPos port, boolean withBound) {
        StorageNet all = ledger.net(NetKey.placed(port));
        GlobalPos bound = withBound ? null : ledger.binding(port);
        StorageNet own = all.chests().stream().noneMatch(chest -> onlyBound(chest, bound)) ? all
                : new StorageNet(all.key(), all.chests().stream().filter(chest -> !onlyBound(chest, bound)).toList());
        List<BlockPos> network = with(server, port);
        if (network.size() < 2) {
            return own;
        }
        UUID owner = WrightLedger.get(server).owner(port.dimension(), port.pos());
        List<ChestTag> shared = SHARED.get(network);
        if (shared == null) {
            List<ChestTag> found = new ArrayList<>();
            for (BlockPos pos : network) {
                GlobalPos at = GlobalPos.of(port.dimension(), pos);
                for (ChestTag chest : ledger.net(NetKey.placed(at)).chests()) {
                    if (at.equals(chest.port()) && shares(chest, owner, port, network)) {
                        found.add(chest);
                    }
                }
            }
            shared = List.copyOf(found);
            SHARED.put(network, shared);
        }
        List<ChestTag> chests = new ArrayList<>();
        for (ChestTag chest : own.chests()) {
            if (!shares(chest, owner, port, network)) {
                chests.add(chest);
            }
        }
        // A port whose chests are all shared has the very same list as the others.
        if (chests.isEmpty()) {
            return new StorageNet(own.key(), shared);
        }
        chests.addAll(shared);
        return new StorageNet(own.key(), chests);
    }

    /** Whether the chest is linked to one of these ports, and is there for all of them. */
    private static boolean shares(ChestTag chest, @Nullable UUID owner, GlobalPos port, List<BlockPos> network) {
        GlobalPos home = chest.port();
        return owner != null && home != null && !chest.bound() && chest.ownedBy(owner) && home.dimension().equals(port.dimension())
                && chest.pos().dimension().equals(port.dimension()) && network.contains(home.pos());
    }

    /** Whether this chest is one of {@link #of}, without a look over the others. */
    static boolean has(MinecraftServer server, StorageLedger ledger, GlobalPos port, ChestTag chest) {
        GlobalPos bound = ledger.binding(port);
        return port.equals(chest.port()) || bound != null && chest.standsAt(bound)
                || shares(chest, WrightLedger.get(server).owner(port.dimension(), port.pos()), port, with(server, port));
    }

    /**
     * The placed ports whose wrights carry, those that do it as one together: they share every chest and use the digital
     * storage alike, so what there is to do for one of them is what there is to do for all.
     */
    static List<List<GlobalPos>> teams(MinecraftServer server, StorageLedger ledger) {
        fresh(server, ledger);
        if (teams == null) {
            record Team(Object chests, DigitalMember digital) {
            }
            Set<GlobalPos> all = new LinkedHashSet<>();
            for (NetKey key : ledger.netKeys()) {
                if (key.isPlaced() && all.add(key.port())) {
                    with(server, key.port()).forEach(pos -> all.add(GlobalPos.of(key.port().dimension(), pos)));
                }
            }
            Map<Team, List<GlobalPos>> found = new LinkedHashMap<>();
            for (GlobalPos port : all) {
                PortStorage.Choice choice = ledger.storage(port);
                DigitalMember member = ledger.digital(port, WrightLedger.get(server).owner(port.dimension(), port.pos()));
                DigitalMember digital = choice.digital() && member.on() ? member : DigitalMember.OFF;
                // A port with one place to use has nothing to carry between, but for what waits at it.
                StorageNet net = choice.network() || choice.chest() && digital.on() ? PortStorage.hauls(server, ledger, port) : null;
                if (net != null && !net.isEmpty()) {
                    found.computeIfAbsent(new Team(new Same(net.chests()), digital), key -> new ArrayList<>()).add(port);
                }
            }
            teams = found.values().stream().map(List::copyOf).toList();
        }
        return teams;
    }

    /** Equal only to one of the very same list. */
    private record Same(List<ChestTag> chests) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Same same && same.chests == chests;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(chests);
        }
    }

    /** The teams whose wrights may carry from this chest or to it. None when every port near it is set to use something else. */
    static List<List<GlobalPos>> serving(MinecraftServer server, StorageLedger ledger, ChestTag chest) {
        List<List<GlobalPos>> all = teams(server, ledger);
        Set<GlobalPos> near = new LinkedHashSet<>(ledger.portsBoundTo(chest));
        if (chest.port() != null) {
            near.add(chest.port());
            with(server, chest.port()).forEach(pos -> near.add(GlobalPos.of(chest.port().dimension(), pos)));
        }
        List<List<GlobalPos>> serving = new ArrayList<>();
        for (List<GlobalPos> team : all) {
            if (near.contains(team.getFirst()) && has(server, ledger, team.getFirst(), chest) && PortStorage.mayUse(server, ledger, team.getFirst(), chest)) {
                serving.add(team);
            }
        }
        return serving;
    }
}
