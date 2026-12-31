package com.wrights.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.client.ResearchMapLayout.Bounds;
import com.wrights.drone.PortNetworks;
import com.wrights.drone.WrightHomes;
import com.wrights.network.PortPayloads.Spot;
import com.wrights.platform.client.Draw;

/**
 * The placed ports of one dimension from above: the chunks each of them covers, which are connected, and the player.
 * One unit of the map is one block.
 */
final class PortMap {
    private static final int CHUNK = 16;
    private static final int REACH = WrightHomes.PORT_CHUNKS;
    /** The closest look, in screen units for a block. */
    private static final double CLOSEST = 2.5;
    /** Around all ports, in blocks. */
    private static final int RIM = 24;
    /** A player farther than this from all ports is left out of the whole view, or the ports would be dots. */
    private static final int NEAR = 32 * CHUNK;
    /** No grid when the chunks are smaller than this. */
    private static final double GRID_FROM = 5;
    /** Names show when what a port covers is this wide. */
    private static final double NAMES_FROM = 44;
    private static final int BACK = 0xFF060C13;
    private static final int GRID = 0xFF12222C;
    private static final int GREY = 0x8B93AB;
    private static final int[] COLORS = {0x22E0F2, 0xFFC24A, 0x7BE08A, 0xFF8FC0, 0xB79BFF, 0xFF8A4C, 0x5B9DFF, 0xE6F06A};
    private static final int WEAK = 0x3C000000;
    private static final int STRONG = 0x90000000;

    /** Chunks beside each other in a row that look the same. {@code to} is the last one. */
    record Run(int from, int to, int z, int color) {
    }

    /** What decides how the chunks look. */
    private record Shape(BlockPos pos, boolean joins, boolean loaded) {
    }

    private final MapView view = new MapView();
    private List<Shape> shapes = List.of();
    private List<Spot> ports = List.of();
    private PortNetworks networks = PortNetworks.NONE;
    private final Map<BlockPos, Integer> colors = new HashMap<>();
    private List<Run> runs = List.of();
    private Bounds bounds = new Bounds(-1, -1, 1, 1);
    private Area area = new Area(0, 0, 1, 1);
    private boolean placed;

    // ------------------------------------------------------------------ what is on it

    /** Takes the ports as they are now, and the player when they are in this dimension. */
    void set(List<Spot> now, @Nullable double[] player) {
        ports = now;
        List<Shape> next = now.stream().map(port -> new Shape(port.pos(), port.joins(), port.loaded())).toList();
        if (!next.equals(shapes)) {
            shapes = next;
            networks = PortSpots.networks(now);
            colors.clear();
            for (int i = 0; i < networks.networks().size(); i++) {
                int color = COLORS[i % COLORS.length];
                networks.networks().get(i).forEach(pos -> colors.put(pos, color));
            }
            runs = runs(shapes, networks, colors);
        }
        bounds = bounds(now, player);
    }

    PortNetworks networks() {
        return networks;
    }

    List<Run> runs() {
        return runs;
    }

    static int chunk(int block) {
        return SectionPos.blockToSectionCoord(block);
    }

    /** The middle of the port's chunk, where its area has its middle. */
    private static double middle(int block) {
        return chunk(block) * CHUNK + CHUNK / 2.0;
    }

    static Bounds bounds(List<Spot> ports, @Nullable double[] player) {
        double left = Double.MAX_VALUE;
        double top = Double.MAX_VALUE;
        double right = -Double.MAX_VALUE;
        double bottom = -Double.MAX_VALUE;
        for (Spot port : ports) {
            left = Math.min(left, (chunk(port.pos().getX()) - REACH) * CHUNK);
            right = Math.max(right, (chunk(port.pos().getX()) + REACH + 1) * CHUNK);
            top = Math.min(top, (chunk(port.pos().getZ()) - REACH) * CHUNK);
            bottom = Math.max(bottom, (chunk(port.pos().getZ()) + REACH + 1) * CHUNK);
        }
        if (ports.isEmpty()) {
            return new Bounds(-1, -1, 1, 1);
        }
        if (player != null && player[0] > left - NEAR && player[0] < right + NEAR && player[1] > top - NEAR && player[1] < bottom + NEAR) {
            left = Math.min(left, player[0]);
            right = Math.max(right, player[0]);
            top = Math.min(top, player[1]);
            bottom = Math.max(bottom, player[1]);
        }
        return new Bounds(left - RIM, top - RIM, right + RIM, bottom + RIM);
    }

    private static final class Cell {
        private int ports;
        private boolean loaded;
    }

    /**
     * The chunks the ports cover, network by network. Where two ports of a network cover the same chunk they are connected there,
     * and the colour is stronger. What only ports that are not loaded cover is grey.
     */
    private static List<Run> runs(List<Shape> shapes, PortNetworks networks, Map<BlockPos, Integer> colors) {
        Map<BlockPos, Shape> at = new HashMap<>();
        shapes.forEach(shape -> at.put(shape.pos(), shape));
        List<Run> runs = new ArrayList<>();
        for (List<BlockPos> network : networks.networks()) {
            Map<Integer, TreeMap<Integer, Cell>> rows = new TreeMap<>();
            for (BlockPos pos : network) {
                for (int z = -REACH; z <= REACH; z++) {
                    TreeMap<Integer, Cell> row = rows.computeIfAbsent(chunk(pos.getZ()) + z, ignored -> new TreeMap<>());
                    for (int x = -REACH; x <= REACH; x++) {
                        Cell cell = row.computeIfAbsent(chunk(pos.getX()) + x, ignored -> new Cell());
                        cell.ports++;
                        cell.loaded |= at.get(pos).loaded();
                    }
                }
            }
            int color = colors.get(network.getFirst());
            rows.forEach((z, row) -> {
                Run last = null;
                for (Map.Entry<Integer, Cell> each : row.entrySet()) {
                    int x = each.getKey();
                    int look = (each.getValue().ports > 1 ? STRONG : WEAK) | (each.getValue().loaded ? color : GREY);
                    if (last != null && last.to == x - 1 && last.color == look) {
                        last = new Run(last.from, x, z, look);
                        runs.set(runs.size() - 1, last);
                    } else {
                        last = new Run(x, x, z, look);
                        runs.add(last);
                    }
                }
            });
        }
        return List.copyOf(runs);
    }

    // ------------------------------------------------------------------ where it is looked at

    /** @param first the port whose network is looked at when the map opens */
    void place(Area map, double pixel, double seconds, BlockPos first) {
        area = map;
        view.pixel(pixel);
        view.place(map.x(), map.y(), map.w(), map.h());
        double least = Math.min(CLOSEST / 2, view.fit(bounds));
        boolean whole = placed && view.whole();
        view.keepIn(bounds, least, CLOSEST);
        if (!placed) {
            // All of them could be far apart, and then each is only a dot.
            List<BlockPos> network = networks.network(first);
            Bounds near = bounds(ports.stream().filter(port -> network.contains(port.pos())).toList(), null);
            view.jumpTo((near.left() + near.right()) / 2, (near.top() + near.bottom()) / 2, Math.clamp(view.fit(near), least, CLOSEST));
        } else if (whole) {
            view.jumpTo((bounds.left() + bounds.right()) / 2, (bounds.top() + bounds.bottom()) / 2, least);
        }
        placed = true;
        view.tick(Math.clamp(seconds, 0, 0.1));
    }

    void all() {
        view.flyTo((bounds.left() + bounds.right()) / 2, (bounds.top() + bounds.bottom()) / 2, 0);
    }

    boolean whole() {
        return view.whole();
    }

    /** Another dimension: nothing of where it was looked at holds there. */
    void forget() {
        placed = false;
    }

    void pan(double x, double y) {
        view.pan(x, y);
    }

    void zoom(double turned, double x, double y) {
        view.zoomBy(turned, x, y);
    }

    float x(BlockPos port) {
        return (float) view.toScreenX(middle(port.getX()));
    }

    float y(BlockPos port) {
        return (float) view.toScreenY(middle(port.getZ()));
    }

    // ------------------------------------------------------------------ drawing

    int color(Spot port) {
        return 0xFF000000 | (port.loaded() ? colors.getOrDefault(port.pos(), GREY) : GREY);
    }

    private float chunkX(int x) {
        return (float) view.dotX(x * (double) CHUNK);
    }

    private float chunkY(int z) {
        return (float) view.dotY(z * (double) CHUNK);
    }

    void draw(HoloDraw draw, @Nullable BlockPos chosen, @Nullable BlockPos over, @Nullable double[] player) {
        draw.rect(area.x(), area.y(), area.w(), area.h(), BACK);
        float thin = (float) view.pixel();
        int left = Math.floorDiv((int) Math.floor(view.toMapX(area.x())), CHUNK);
        int right = Math.floorDiv((int) Math.floor(view.toMapX(area.x() + area.w())), CHUNK);
        int top = Math.floorDiv((int) Math.floor(view.toMapY(area.y())), CHUNK);
        int bottom = Math.floorDiv((int) Math.floor(view.toMapY(area.y() + area.h())), CHUNK);
        for (Run run : runs) {
            if (run.z >= top && run.z <= bottom && run.to >= left && run.from <= right) {
                float x = chunkX(run.from);
                float y = chunkY(run.z);
                draw.rect(x, y, chunkX(run.to + 1) - x, chunkY(run.z + 1) - y, run.color);
            }
        }
        if (view.zoom() * CHUNK >= GRID_FROM) {
            for (int x = left; x <= right; x++) {
                draw.rect(chunkX(x), area.y(), thin, area.h(), GRID);
            }
            for (int z = top; z <= bottom; z++) {
                draw.rect(area.x(), chunkY(z), area.w(), thin, GRID);
            }
        }
        for (Spot port : ports) {
            frame(draw, port, port.pos().equals(chosen) ? 2 * thin : thin, port.pos().equals(chosen) ? 0xFFFFFFFF : color(port) & 0xA0FFFFFF);
        }
        for (Spot port : ports) {
            for (BlockPos other : networks.connected(port.pos())) {
                // Each line once.
                if (port.pos().compareTo(other) < 0) {
                    draw.line(x(port.pos()), y(port.pos()), x(other), y(other), 1.5F, 0xFF000000 | colors.getOrDefault(other, GREY));
                }
            }
        }
        for (Spot port : ports) {
            marker(draw, port, port.pos().equals(chosen), port.pos().equals(over));
        }
        if (player != null) {
            float x = (float) view.toScreenX(player[0]);
            float y = (float) view.toScreenY(player[1]);
            draw.box(x - 4, y - 4, 8, 8, 4, 0xFF060C13, 0xFF060C13);
            draw.box(x - 3, y - 3, 6, 6, 3, 0xFFFFFFFF, 0xFFFFFFFF);
        }
        names(draw, chosen, over);
        Draw.flush(draw.graphics);
    }

    private void frame(HoloDraw draw, Spot port, float wide, int color) {
        float x = chunkX(chunk(port.pos().getX()) - REACH);
        float y = chunkY(chunk(port.pos().getZ()) - REACH);
        float w = chunkX(chunk(port.pos().getX()) + REACH + 1) - x;
        float h = chunkY(chunk(port.pos().getZ()) + REACH + 1) - y;
        draw.rect(x, y, w, wide, color);
        draw.rect(x, y + h - wide, w, wide, color);
        draw.rect(x, y, wide, h, color);
        draw.rect(x + w - wide, y, wide, h, color);
    }

    private void marker(HoloDraw draw, Spot port, boolean chosen, boolean over) {
        float x = x(port.pos());
        float y = y(port.pos());
        float half = chosen || over ? 5 : 4;
        draw.rect(x - half, y - half, 2 * half, 2 * half, chosen ? 0xFFFFFFFF : over ? HoloStyle.LIGHT_CYAN : 0xFF060C13);
        draw.rect(x - half + 1, y - half + 1, 2 * half - 2, 2 * half - 2, color(port));
    }

    /** How many wrights it has, and room for when that is known. */
    static String count(Spot port) {
        return port.bays() > 0 ? port.units() + "/" + port.bays() : Integer.toString(port.units());
    }

    /** Below the port, or above it where there is no room below or the name would hide more of the lines there. */
    private float nameY(float x, float port, float w) {
        float below = port + 7;
        float above = port - 26;
        if (below + 19 > area.y() + area.h()) {
            return above;
        }
        return above >= area.y() && lines(x, above, w) < lines(x, below, w) ? above : below;
    }

    /** How many of the lines between ports a name there would hide a part of. */
    private long lines(float x, float y, float w) {
        long hidden = 0;
        for (Spot port : ports) {
            hidden += networks.connected(port.pos()).stream().filter(other -> port.pos().compareTo(other) < 0
                    && crosses(x(port.pos()), y(port.pos()), x(other), y(other), x, y, w, 19)).count();
        }
        return hidden;
    }

    /** Whether a line has any part inside a box. */
    static boolean crosses(float fromX, float fromY, float toX, float toY, float x, float y, float w, float h) {
        float[] step = {fromX - toX, toX - fromX, fromY - toY, toY - fromY};
        float[] room = {fromX - x, x + w - fromX, fromY - y, y + h - fromY};
        float first = 0;
        float last = 1;
        for (int side = 0; side < 4; side++) {
            if (step[side] == 0) {
                if (room[side] < 0) {
                    return false;
                }
            } else if (step[side] < 0) {
                first = Math.max(first, room[side] / step[side]);
            } else {
                last = Math.min(last, room[side] / step[side]);
            }
        }
        return first <= last;
    }

    /** The chosen one and the one under the mouse always have a name, and others where it lies on no other. */
    private void names(HoloDraw draw, @Nullable BlockPos chosen, @Nullable BlockPos over) {
        boolean all = view.zoom() * (2 * REACH + 1) * CHUNK >= NAMES_FROM;
        List<Spot> order = new ArrayList<>(ports);
        order.sort(java.util.Comparator.comparingInt(port -> port.pos().equals(chosen) ? 0 : port.pos().equals(over) ? 1 : 2));
        List<float[]> taken = new ArrayList<>();
        for (Spot port : order) {
            if (!all && !port.pos().equals(chosen) && !port.pos().equals(over)) {
                break;
            }
            Component name = Component.literal(PortSpots.called(port));
            Component count = Component.literal(count(port));
            float w = Math.max(Math.min(90, draw.font.width(name) * 0.8F), draw.font.width(count) * 0.8F) + 6;
            if (x(port.pos()) < area.x() || x(port.pos()) > area.x() + area.w() || y(port.pos()) < area.y() || y(port.pos()) > area.y() + area.h()) {
                continue;
            }
            float x = Math.clamp(x(port.pos()) - w / 2, area.x(), area.x() + area.w() - w);
            float y = nameY(x, y(port.pos()), w);
            if (taken.stream().anyMatch(at -> x < at[0] + at[2] && at[0] < x + w && y < at[1] + 19 && at[1] < y + 19)) {
                continue;
            }
            taken.add(new float[] {x, y, w});
            draw.rect(x, y, w, 19, 0xC0060C13);
            draw.centered(name, x + w / 2, y + 2, w - 6, 0.8F, HoloStyle.TEXT);
            draw.centered(count, x + w / 2, y + 10, w - 6, 0.8F, HoloStyle.LIGHT_CYAN);
        }
    }
}
