package com.wrights.research;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One project in the research tree. A project can be started once everything it builds on is
 * done, and it is done once a lab has worked through its samples. No game classes here, so the
 * tree rules can be tested on their own.
 * <p>
 * Known from the start, so not in this tree: the Research Lab, the Scout parts, the Wrightport
 * Mk I, the module slots on a wrightport and the Fuel Generator module.
 */
public enum ResearchNode {
    /** Mining mode on the controller: Quarry and Dig with me. */
    MINING("mining", Group.TOOLS, 0, 4),
    /** The module slots on the controller. */
    MODULES("modules", Group.TOOLS, 0, 4),
    /** The Scanning Module: the scan pulse and Find ores. */
    SCANNING("scanning", Group.TOOLS, 0, 12, MINING, MODULES),

    CHASSIS_RANGER("chassis_ranger", Group.CHASSIS, 2, 6),
    CHASSIS_VECTOR("chassis_vector", Group.CHASSIS, 3, 10, CHASSIS_RANGER),
    CHASSIS_TEMPEST("chassis_tempest", Group.CHASSIS, 4, 16, CHASSIS_VECTOR),
    CHASSIS_APEX("chassis_apex", Group.CHASSIS, 5, 24, CHASSIS_TEMPEST),

    ROTOR_RANGER("rotor_ranger", Group.ROTOR, 2, 6),
    ROTOR_VECTOR("rotor_vector", Group.ROTOR, 3, 10, ROTOR_RANGER),
    ROTOR_TEMPEST("rotor_tempest", Group.ROTOR, 4, 16, ROTOR_VECTOR),
    ROTOR_APEX("rotor_apex", Group.ROTOR, 5, 24, ROTOR_TEMPEST),

    FABRICATOR_RANGER("fabricator_ranger", Group.FABRICATOR, 2, 6),
    FABRICATOR_VECTOR("fabricator_vector", Group.FABRICATOR, 3, 10, FABRICATOR_RANGER),
    FABRICATOR_TEMPEST("fabricator_tempest", Group.FABRICATOR, 4, 16, FABRICATOR_VECTOR),
    FABRICATOR_APEX("fabricator_apex", Group.FABRICATOR, 5, 24, FABRICATOR_TEMPEST),

    CORE_RANGER("core_ranger", Group.CORE, 2, 6),
    CORE_VECTOR("core_vector", Group.CORE, 3, 10, CORE_RANGER),
    CORE_TEMPEST("core_tempest", Group.CORE, 4, 16, CORE_VECTOR),
    CORE_APEX("core_apex", Group.CORE, 5, 24, CORE_TEMPEST),

    /** The Personal Wrightport itself. */
    PORT_MK1("port_mk1", Group.PERSONAL_PORT, 1, 6),
    /** The kit that raises a personal wrightport to Mk II. */
    PORT_MK2("port_mk2", Group.PERSONAL_PORT, 2, 8, PORT_MK1),
    PORT_MK3("port_mk3", Group.PERSONAL_PORT, 3, 16, PORT_MK2),

    SOLAR("solar", Group.PORT_MODULE, 0, 6),
    KINETIC("kinetic", Group.PORT_MODULE, 0, 6),

    /** The kit that raises a Wrightport block to Mk II. */
    WRIGHTPORT_MK2("wrightport_mk2", Group.WRIGHTPORT, 2, 10),
    WRIGHTPORT_MK3("wrightport_mk3", Group.WRIGHTPORT, 3, 20, WRIGHTPORT_MK2);

    /** A row of the tree on the lab's screen. */
    public enum Group {
        TOOLS, CHASSIS, ROTOR, FABRICATOR, CORE, PERSONAL_PORT, PORT_MODULE, WRIGHTPORT;

        /** The projects in this row, in tree order. */
        public List<ResearchNode> nodes() {
            List<ResearchNode> list = new ArrayList<>();
            for (ResearchNode node : VALUES) {
                if (node.group == this) {
                    list.add(node);
                }
            }
            return Collections.unmodifiableList(list);
        }

        public String nameKey() {
            return "research.wrights.group." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private static final ResearchNode[] VALUES = values();

    private final String id;
    private final Group group;
    private final int tier;
    private final int samples;
    private final List<ResearchNode> needs;

    ResearchNode(String id, Group group, int tier, int samples, ResearchNode... needs) {
        this.id = id;
        this.group = group;
        this.tier = tier;
        this.samples = samples;
        this.needs = List.of(needs);
    }

    /** The name it is saved under. It never changes, so the order of the list may. */
    public String id() {
        return id;
    }

    public Group group() {
        return group;
    }

    /** The part or port tier it unlocks (2 = Ranger / Mk II), or 0 when it unlocks no tier. */
    public int tier() {
        return tier;
    }

    /** Research Samples it costs before the server's cost setting is applied. */
    public int samples() {
        return samples;
    }

    /** The projects that have to be done first. */
    public List<ResearchNode> needs() {
        return needs;
    }

    public long bit() {
        return 1L << ordinal();
    }

    public String nameKey() {
        return "research.wrights." + id;
    }

    public String textKey() {
        return "research.wrights." + id + ".text";
    }

    public boolean done(long mask) {
        return (mask & bit()) != 0;
    }

    /** True when it can be worked on: not done yet, and everything it builds on is. */
    public boolean available(long mask) {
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

    /**
     * The project that unlocks tier {@code tier} of a part row (CHASSIS, ROTOR, FABRICATOR or CORE),
     * or null when that tier needs no research (Scout and below).
     */
    public static ResearchNode partTier(Group group, int tier) {
        if (tier < 2) {
            return null;
        }
        for (ResearchNode node : VALUES) {
            if (node.group == group && node.tier == Math.min(tier, 5)) {
                return node;
            }
        }
        return null;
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
    public static long all() {
        return VALUES.length >= 64 ? -1L : (1L << VALUES.length) - 1;
    }
}
