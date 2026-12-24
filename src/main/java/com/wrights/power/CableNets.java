package com.wrights.power;

import java.util.HashMap;
import java.util.Map;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/** The cable runs of every dimension, found when power first comes in and thrown away when a cable or a block beside one changes. */
public final class CableNets {
    private static final Map<ResourceKey<Level>, Long2ObjectOpenHashMap<CableNet>> NETS = new HashMap<>();

    private CableNets() {
    }

    /** The run the cable at {@code pos} is in. */
    public static CableNet at(ServerLevel level, BlockPos pos) {
        Long2ObjectOpenHashMap<CableNet> nets = NETS.computeIfAbsent(level.dimension(), key -> new Long2ObjectOpenHashMap<>());
        CableNet net = nets.get(pos.asLong());
        if (net != null && !net.stale(level.getGameTime())) {
            return net;
        }
        if (net != null) {
            drop(nets, net);
        }
        net = new CableNet(level, pos);
        for (int i = 0; i < net.cables().size(); i++) {
            CableNet old = nets.put(net.cables().getLong(i), net);
            if (old != null && old != net) {
                old.kill();
            }
        }
        return net;
    }

    /** A cable was put down or taken away at {@code pos}, or a block beside it changed. */
    public static void changed(Level level, BlockPos pos) {
        Long2ObjectOpenHashMap<CableNet> nets = NETS.get(level.dimension());
        CableNet net = nets == null ? null : nets.get(pos.asLong());
        if (net != null) {
            drop(nets, net);
        }
    }

    private static void drop(Long2ObjectOpenHashMap<CableNet> nets, CableNet net) {
        net.kill();
        for (int i = 0; i < net.cables().size(); i++) {
            nets.remove(net.cables().getLong(i), net);
        }
    }

    public static void reset() {
        NETS.clear();
    }
}
