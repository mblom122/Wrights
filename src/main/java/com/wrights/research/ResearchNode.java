package com.wrights.research;

import java.util.List;

/**
 * One project in the research tree. A project can be started once everything it builds on is
 * done, and it is done once a lab has worked through its samples. No game classes here, so the
 * tree rules can be tested on their own.
 */
public enum ResearchNode {
    /** Mining mode on the controller: Quarry and Dig with me. */
    MINING("mining", 4),
    /** The module slots on the controller. */
    MODULES("modules", 4),
    /** The Scanning Module: the scan pulse and Find ores. */
    SCANNING("scanning", 12, MINING, MODULES),
    /** The module slots on the personal wrightport. */
    PORT_MODULES("port_modules", 4),
    SOLAR("solar", 6, PORT_MODULES),
    KINETIC("kinetic", 6, PORT_MODULES),
    FUEL("fuel", 8, PORT_MODULES),
    /** The kit that raises a personal wrightport to Mk II. */
    PORT_MK2("port_mk2", 8),
    PORT_MK3("port_mk3", 16, PORT_MK2);

    private static final ResearchNode[] VALUES = values();

    private final String id;
    private final int samples;
    private final List<ResearchNode> needs;

    ResearchNode(String id, int samples, ResearchNode... needs) {
        this.id = id;
        this.samples = samples;
        this.needs = List.of(needs);
    }

    /** The name it is saved under. It never changes, so the order of the list may. */
    public String id() {
        return id;
    }

    /** Research Samples it costs before the server's cost setting is applied. */
    public int samples() {
        return samples;
    }

    /** The projects that have to be done first. */
    public List<ResearchNode> needs() {
        return needs;
    }

    public int bit() {
        return 1 << ordinal();
    }

    public String nameKey() {
        return "research.wrights." + id;
    }

    public String textKey() {
        return "research.wrights." + id + ".text";
    }

    public boolean done(int mask) {
        return (mask & bit()) != 0;
    }

    /** True when it can be worked on: not done yet, and everything it builds on is. */
    public boolean available(int mask) {
        if (done(mask)) {
            return false;
        }
        for (ResearchNode need : needs) {
            if (!need.done(mask)) {
                return false;
            }
        }
        return true;
    }

    /** Samples it costs at that percentage of the normal cost. Never less than one. */
    public int cost(int percent) {
        long scaled = ((long) samples * Math.max(1, percent) + 99L) / 100L;
        return (int) Math.max(1L, Math.min(Integer.MAX_VALUE, scaled));
    }

    public static int count() {
        return VALUES.length;
    }

    public static ResearchNode at(int index) {
        return index < 0 || index >= VALUES.length ? null : VALUES[index];
    }

    public static ResearchNode byId(String id) {
        for (ResearchNode node : VALUES) {
            if (node.id.equals(id)) {
                return node;
            }
        }
        return null;
    }

    /** Every project done. */
    public static int all() {
        return (1 << VALUES.length) - 1;
    }
}
