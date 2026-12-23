package com.wrights.blueprint;

import com.wrights.WrightsConfig;

/**
 * How many wrights a Shape job can use, and how its box is cut between them. Closed form, no world lookups.
 * Blueprints have their own rule in {@link WrightsConfig#usefulCrewFor}, which keeps columns to one wright.
 * Shape jobs hang gravity blocks while they build, so a column can be built from several heights at once.
 */
public final class ShapeCrew {
    /** A shape no wider than this across its long side is a line: one wright reaches all the way across it. */
    private static final int LINE_SIDE = SmallBoxStands.MAX_SIDE;

    public enum Axis {
        X, Y, Z
    }

    private ShapeCrew() {
    }

    /**
     * Wrights that can work side by side: one for each hover station, but no more than there are slices to cut.
     * A shape one wright builds from a single stop gets one wright, and a small shape never gets more than its stops.
     */
    public static int useful(int blocks, int sizeX, int sizeY, int sizeZ, boolean hollow, int kind, int fabricator, int reachSqr) {
        if (blocks <= 0) {
            return 0;
        }
        int sx = Math.max(1, sizeX);
        int sy = Math.max(1, sizeY);
        int sz = Math.max(1, sizeZ);
        int line = WrightsConfig.placeAoeLine(fabricator);
        long stations = (long) stations(sx, line) * stations(sy, line) * stations(sz, line);
        int slices = Math.max(sx, Math.max(sy, sz));
        int crew = (int) Math.min(stations, Math.min(blocks, slices));
        int stops = SmallBoxStands.count(sx, sy, sz, hollow, kind, reachSqr);
        return Math.max(1, stops > 0 ? Math.min(crew, stops) : crew);
    }

    private static int stations(int side, int line) {
        return (side + line - 1) / line;
    }

    /** The box is cut across its longest side, so a thin wall is never split through its thickness. Ties stay level. */
    public static Axis cutAxis(int sizeX, int sizeY, int sizeZ) {
        if (sizeX >= sizeZ && sizeX >= sizeY) {
            return Axis.X;
        }
        return sizeZ >= sizeY ? Axis.Z : Axis.Y;
    }

    /**
     * Every second wright on a line starts at the far end of its share, so neighbours meet in the middle:
     * two wrights on a column start at the bottom and the top.
     */
    public static boolean startsAtFarEnd(int lane, int sizeX, int sizeY, int sizeZ) {
        if (lane % 2 == 0) {
            return false;
        }
        return switch (cutAxis(sizeX, sizeY, sizeZ)) {
            case X -> Math.max(sizeY, sizeZ) <= LINE_SIDE;
            case Y -> Math.max(sizeX, sizeZ) <= LINE_SIDE;
            case Z -> Math.max(sizeX, sizeY) <= LINE_SIDE;
        };
    }
}
