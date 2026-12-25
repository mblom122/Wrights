package com.wrights.client;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.PortNetworks;
import com.wrights.network.PortPayloads.Spot;

/** The player's placed ports, as the server last told of them for the map. */
public final class PortSpots {
    /** Null until the server has answered. */
    @Nullable
    private static List<Spot> heard;

    private PortSpots() {
    }

    public static void hear(List<Spot> ports) {
        heard = ports;
    }

    static void forget() {
        heard = null;
    }

    static boolean known() {
        return heard != null;
    }

    static List<Spot> all() {
        return heard == null ? List.of() : heard;
    }

    static List<Spot> in(String dimension) {
        return all().stream().filter(port -> port.dimension().equals(dimension)).toList();
    }

    @Nullable
    static Spot at(String dimension, BlockPos pos) {
        return all().stream().filter(port -> port.pos().equals(pos) && port.dimension().equals(dimension)).findFirst().orElse(null);
    }

    static PortNetworks networks(List<Spot> ports) {
        return PortNetworks.of(ports.stream().map(port -> new PortNetworks.Port(port.pos(), port.joins())).toList());
    }

    static Component title(Spot port) {
        return WrightportBlockEntity.titled(port.name());
    }

    /** What to call it among others: its name, or where it is when it has none. */
    static String called(Spot port) {
        String name = port.name().isBlank() ? JobCrew.at(port.pos()) : port.name();
        return name.length() > 22 ? name.substring(0, 20).stripTrailing() + "..." : name;
    }

    /** Up to two that have a name, and how many more. */
    static Component called(List<Spot> ports) {
        if (ports.size() == 1) {
            return Component.literal(called(ports.getFirst()));
        }
        List<String> names = ports.stream().filter(port -> !port.name().isBlank()).limit(2).map(PortSpots::called).toList();
        if (names.isEmpty()) {
            return Component.translatable("menu.wrights.port_map_ports", ports.size());
        }
        Component named = Component.literal(String.join(", ", names));
        return names.size() == ports.size() ? named : Component.translatable("menu.wrights.port_map_more", named, ports.size() - names.size());
    }
}
