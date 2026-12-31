package com.wrights.ore;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;

import com.wrights.util.Messages;

/** A chunk with a big vein in it. The player hears of it once, when a wright finds it, and the ore map marks it. It gives nothing else. */
public final class RichFind {
    /** Blocks in one vein. */
    public static final int BLOCKS = 12;

    private RichFind() {
    }

    /** The biggest vein that is big enough, of the kinds the player looks for. {@code ores} is what they may be told. */
    public static Optional<Map.Entry<String, Integer>> in(OreChunk ores, Set<String> wanted) {
        return ores.rich().entrySet().stream().filter(vein -> vein.getValue() >= BLOCKS && !vein.getKey().equals(OreChunk.UNKNOWN) && wanted.contains(vein.getKey()))
                .max(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey(Comparator.reverseOrder())));
    }

    /** What the player looks for: the kinds they have picked, and those of the standing order of that port. */
    public static Set<String> wanted(ServerPlayer player, GlobalPos port) {
        Set<String> wanted = new HashSet<>(OreSight.picked(player));
        OreOrder order = OreOrders.get(player.level().getServer()).at(port);
        if (order != null && order.owner().equals(player.getUUID())) {
            wanted.addAll(order.wants().keySet());
        }
        return wanted;
    }

    /** A survey from that port has read this chunk for that player. */
    static void look(@Nullable ServerPlayer player, GlobalPos port, OrePlace place) {
        if (player == null) {
            return;
        }
        OreLedger ledger = OreLedger.get(player.level().getServer());
        OreChunk ores = ledger.map(player.getUUID()).get(place);
        if (ores != null) {
            in(ores.seen(kind -> OreSight.names(player, kind)), wanted(player, port)).filter(vein -> ledger.tell(player.getUUID(), place))
                    .ifPresent(vein -> Messages.actionBar(player, "message.wrights.rich_find", vein.getValue(), OreKind.name(vein.getKey())));
        }
    }
}
