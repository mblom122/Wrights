package com.wrights.research;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One project in the research tree. A project can be started once its age is
 * reached and everything it builds on is done, and it is done once a lab has worked through its samples. No game classes here, so the
 * tree rules can be tested on their own.
 * <p>
 * Upgrades of the same thing in the same age are one project with levels ({@link #leveled}). It is researched once for each level,
 * and each level has a price and a saved name of its own. Where levels are not mentioned, a project is done when all of them are.
 * <p>
 * Known from the start, so not in this tree: the Basic Research Lab, the Scout parts, the Wrightport
 * block, the module slots on a wrightport, the Fuel Generator module and Place on the controller.
 */
public enum ResearchNode {
    /** The Shape tool. Place is the one Build tool that needs no research. */
    SHAPE("shape", Branch.CONTROLLER, 1, Group.BUILDING, 0, 4),
    /** Blueprint: capturing, editing and building templates. */
    BLUEPRINTS("blueprints", Branch.CONTROLLER, 1, Group.BUILDING, 0, 6),
    EXCHANGE("exchange", Branch.CONTROLLER, 1, Group.BUILDING, 0, 6, SHAPE),
    /** Mirror, for blocks and for blueprints. */
    MIRROR("mirror", Branch.CONTROLLER, 2, Group.BUILDING, 0, 10, BLUEPRINTS),

    /** Mining mode on the controller: Quarry and Dig with me. */
    MINING("mining", Branch.DIGGING, 1, Group.TOOLS, 0, 4),
    /** The module slots the controller had for a Scanning Module. Opens nothing now, see {@link #researchable}. */
    MODULES("modules", Branch.DIGGING, 1, Group.TOOLS, 0, 4),
    /** The scanner, which finds ores further off than Ore Ping. It needs that project too, see {@link #needs()}. */
    SCANNING("scanning", Branch.DIGGING, 2, Group.TOOLS, 0, 12, MINING),

    CHASSIS_RANGER("chassis_ranger", Branch.WRIGHTS, 2, Group.CHASSIS, 2, 6),
    CHASSIS_VECTOR("chassis_vector", Branch.WRIGHTS, 3, Group.CHASSIS, 3, 10, CHASSIS_RANGER),
    CHASSIS_TEMPEST("chassis_tempest", Branch.WRIGHTS, 4, Group.CHASSIS, 4, 16, CHASSIS_VECTOR),
    CHASSIS_APEX("chassis_apex", Branch.WRIGHTS, 5, Group.CHASSIS, 5, 24, CHASSIS_TEMPEST),

    /** How fast the Basic Assembler works. */
    ASSEMBLER_FAST_1("assembler_fast_1", Branch.WRIGHTS, 2, Group.TOOLS, 0, 6, CHASSIS_RANGER),
    ASSEMBLER_FAST_2("assembler_fast_2", Branch.WRIGHTS, 3, Group.TOOLS, 0, 10, ASSEMBLER_FAST_1, CHASSIS_VECTOR),

    ROTOR_RANGER("rotor_ranger", Branch.WRIGHTS, 2, Group.ROTOR, 2, 6),
    ROTOR_VECTOR("rotor_vector", Branch.WRIGHTS, 3, Group.ROTOR, 3, 10, ROTOR_RANGER),
    ROTOR_TEMPEST("rotor_tempest", Branch.WRIGHTS, 4, Group.ROTOR, 4, 16, ROTOR_VECTOR),
    ROTOR_APEX("rotor_apex", Branch.WRIGHTS, 5, Group.ROTOR, 5, 24, ROTOR_TEMPEST),

    FABRICATOR_RANGER("fabricator_ranger", Branch.WRIGHTS, 2, Group.FABRICATOR, 2, 6),
    FABRICATOR_VECTOR("fabricator_vector", Branch.WRIGHTS, 3, Group.FABRICATOR, 3, 10, FABRICATOR_RANGER),
    FABRICATOR_TEMPEST("fabricator_tempest", Branch.WRIGHTS, 4, Group.FABRICATOR, 4, 16, FABRICATOR_VECTOR),
    FABRICATOR_APEX("fabricator_apex", Branch.WRIGHTS, 5, Group.FABRICATOR, 5, 24, FABRICATOR_TEMPEST),

    /** How many blocks a wright of each tier does at a time ({@code WorkLevels}). */
    WORK_SCOUT("work_scout", Branch.WRIGHTS, 1, Group.WORK, 1, steps("work_scout_", 6)),
    WORK_RANGER("work_ranger", Branch.WRIGHTS, 2, Group.WORK, 2, steps("work_ranger_", 6, 10), FABRICATOR_RANGER),
    WORK_VECTOR("work_vector", Branch.WRIGHTS, 3, Group.WORK, 3, steps("work_vector_", 10, 14), FABRICATOR_VECTOR),
    WORK_TEMPEST("work_tempest", Branch.WRIGHTS, 4, Group.WORK, 4, steps("work_tempest_", 16, 24), FABRICATOR_TEMPEST),
    WORK_APEX("work_apex", Branch.WRIGHTS, 5, Group.WORK, 5, steps("work_apex_", 24, 32, 48, 56, 64, 72, 80, 88, 96, 104, 112), FABRICATOR_APEX),

    CORE_RANGER("core_ranger", Branch.WRIGHTS, 2, Group.CORE, 2, 6),
    CORE_VECTOR("core_vector", Branch.WRIGHTS, 3, Group.CORE, 3, 10, CORE_RANGER),
    CORE_TEMPEST("core_tempest", Branch.WRIGHTS, 4, Group.CORE, 4, 16, CORE_VECTOR),
    CORE_APEX("core_apex", Branch.WRIGHTS, 5, Group.CORE, 5, 24, CORE_TEMPEST),

    /** The Personal Wrightport itself. Saved as "port_mk1" from when ports had tiers. */
    PERSONAL_PORT("port_mk1", Branch.PORTS, 1, Group.PORTS, 0, 6),

    SOLAR("solar", Branch.PORTS, 1, Group.PORT_MODULE, 0, 6),
    KINETIC("kinetic", Branch.PORTS, 2, Group.PORT_MODULE, 0, 6),

    /** How many Energy Upgrades a wrightport takes: level 1 to 3 (see {@code PortUpgrades}). */
    ENERGY_UPGRADE_1("energy_upgrade_1", Branch.PORTS, 2, Group.ENERGY_UPGRADE, 1, 6),
    ENERGY_UPGRADE_2("energy_upgrade_2", Branch.PORTS, 3, Group.ENERGY_UPGRADE, 2, 12, ENERGY_UPGRADE_1),
    ENERGY_UPGRADE_3("energy_upgrade_3", Branch.PORTS, 4, Group.ENERGY_UPGRADE, 3, 20, ENERGY_UPGRADE_2),

    /** How many Wright Bay Upgrades a wrightport takes: level 1 to 3. */
    BAY_UPGRADE_1("bay_upgrade_1", Branch.PORTS, 2, Group.BAY_UPGRADE, 1, 6),
    BAY_UPGRADE_2("bay_upgrade_2", Branch.PORTS, 3, Group.BAY_UPGRADE, 2, 12, BAY_UPGRADE_1),
    BAY_UPGRADE_3("bay_upgrade_3", Branch.PORTS, 4, Group.BAY_UPGRADE, 3, 20, BAY_UPGRADE_2),

    /** The Research Lab, which projects from the Vector age on are done in. */
    RESEARCH_LAB("research_lab", Branch.WRIGHTS, 2, Group.TOOLS, 0, 12, FABRICATOR_RANGER, CORE_RANGER),

    /** The Advanced Assembler, and how fast it works. */
    ADVANCED_ASSEMBLER("advanced_assembler", Branch.WRIGHTS, 4, Group.TOOLS, 0, 16, CHASSIS_VECTOR),
    ASSEMBLER_HYPER("assembler_hyper", Branch.WRIGHTS, 5, Group.TOOLS, 0, 24, ADVANCED_ASSEMBLER, CHASSIS_APEX),

    /** The Fusion Core for the Personal Wrightport ({@code FusionCore}). */
    FUSION_CORE("fusion_core", Branch.PORTS, 5, Group.PORT_MODULE, 0, 64, SOLAR, KINETIC, ENERGY_UPGRADE_3, CORE_APEX),

    /** How much a Coal Generator and a Fuel Generator Module make, and how much they get from their fuel: level 1 to 3. */
    HOTTER_BURN_1("hotter_burn_1", Branch.POWER, 2, Group.GENERATOR, 1, 6),
    HOTTER_BURN_2("hotter_burn_2", Branch.POWER, 3, Group.GENERATOR, 2, 12, HOTTER_BURN_1),
    HOTTER_BURN_3("hotter_burn_3", Branch.POWER, 4, Group.GENERATOR, 3, 20, HOTTER_BURN_2),

    /** The Solar Panels after the first, which the Solar Module's project opens: one for each age. */
    RANGER_SOLAR_PANEL("ranger_solar_panel", Branch.POWER, 2, Group.SOLAR_PANEL, 2, 6, SOLAR),
    VECTOR_SOLAR_PANEL("vector_solar_panel", Branch.POWER, 3, Group.SOLAR_PANEL, 3, 12, RANGER_SOLAR_PANEL),
    TEMPEST_SOLAR_PANEL("tempest_solar_panel", Branch.POWER, 4, Group.SOLAR_PANEL, 4, 20, VECTOR_SOLAR_PANEL),
    APEX_SOLAR_PANEL("apex_solar_panel", Branch.POWER, 5, Group.SOLAR_PANEL, 5, 32, TEMPEST_SOLAR_PANEL),

    /** Carry: a wright lifts a block with everything in it and follows the player. */
    CARRY("carry", Branch.WRIGHTS, 4, Group.TOOLS, 0, 20, FABRICATOR_VECTOR),

    /**
     * Portals ({@code Wormholes}): the first gives them to the wrightports, for wrights of every tier. The second is the last upgrade
     * of the wrights and needs a whole Apex: an Apex then opens a wormhole by itself, wherever it is.
     */
    WORMHOLE("wormhole", Branch.WRIGHTS, 3, Group.TOOLS, 0, 16, ROTOR_VECTOR),
    APEX_WORMHOLE("apex_wormhole", Branch.WRIGHTS, 5, Group.TOOLS, 0, 64, WORMHOLE, CHASSIS_APEX, ROTOR_APEX, CORE_APEX, WORK_APEX),

    /**
     * The Crystal Generator, which the Advanced Assembler makes, Resonance Overdrive that lifts what it gives ({@code CrystalLevels}),
     * and the two levels that lift it further. The first of those is saved as "resonance_overdrive", from when it was the only
     * project; the second needs a project more, and an Overdrive Core fitted to the generator.
     */
    CRYSTAL_GENERATOR("crystal_generator", Branch.POWER, 4, Group.GENERATOR, 4, 24, ADVANCED_ASSEMBLER, CORE_TEMPEST),
    RESONANCE_OVERDRIVE_1("resonance_overdrive_1", Branch.POWER, 4, Group.GENERATOR, 4, 24, CRYSTAL_GENERATOR),
    STRONGER_OVERDRIVE("stronger_overdrive", Branch.POWER, 5, Group.GENERATOR, 5,
            List.of(new Step("resonance_overdrive", 40), new Step("resonance_overdrive_3", 64)), RESONANCE_OVERDRIVE_1, CORE_APEX),

    /** Beam Links, which send power without cables, and the research that lets them reach further and carry more, in two levels. */
    BEAM_LINKS("beam_links", Branch.POWER, 4, Group.GENERATOR, 4, 20, ADVANCED_ASSEMBLER),
    STRONGER_BEAMS("stronger_beams", Branch.POWER, 5, Group.GENERATOR, 5,
            List.of(new Step("beam_links_2", 32), new Step("beam_links_3", 48)), BEAM_LINKS),

    /** Tagging chests with the Storage task, and the Storage page. Chests tagged before it was a project keep working. */
    CHEST_TAGS("chest_tags", Branch.STORAGE, 1, Group.STORAGE, 0, 4),
    /** The mod's own chests, with their role built in: making them, and the tag they get when placed. */
    WRIGHTS_CHESTS("wrights_chests", Branch.STORAGE, 2, Group.STORAGE, 0, 6, CHEST_TAGS),
    /** The Machine role: wrights put into a furnace or another machine what the player names, keep its fuel up and carry out what it makes. */
    MACHINE_FEEDING("machine_feeding", Branch.STORAGE, 3, Group.STORAGE, 0, 12, CHEST_TAGS),
    /** One more row of slots in each of the mod's own chests, for each of them: 36, 45 and 54 slots. */
    CHEST_SPACE_1("chest_space_1", Branch.STORAGE, 3, Group.CHEST_SPACE, 1, 12, WRIGHTS_CHESTS),
    CHEST_SPACE_2("chest_space_2", Branch.STORAGE, 4, Group.CHEST_SPACE, 2, 20, CHEST_SPACE_1),
    CHEST_SPACE_3("chest_space_3", Branch.STORAGE, 5, Group.CHEST_SPACE, 3, 32, CHEST_SPACE_2),
    /** The Stack Upgrades: with one in a chest of the mod, each slot holds 2, 4, 8 or 16 stacks. One for each age from Ranger. */
    STACK_UPGRADE_1("stack_upgrade_1", Branch.STORAGE, 2, Group.STACK_UPGRADE, 1, 6, WRIGHTS_CHESTS),
    STACK_UPGRADE_2("stack_upgrade_2", Branch.STORAGE, 3, Group.STACK_UPGRADE, 2, 12, STACK_UPGRADE_1),
    STACK_UPGRADE_3("stack_upgrade_3", Branch.STORAGE, 4, Group.STACK_UPGRADE, 3, 20, STACK_UPGRADE_2),
    STACK_UPGRADE_4("stack_upgrade_4", Branch.STORAGE, 5, Group.STACK_UPGRADE, 4, 32, STACK_UPGRADE_3),

    /** Digging that gives the blocks, the modules that change what they give, and last the wright's own pickaxe. */
    KEEP_BLOCKS("keep_blocks", Branch.DIGGING, 1, Group.TOOLS, 0, 4, MINING),
    FORTUNE_1("fortune_1", Branch.DIGGING, 2, Group.TOOLS, 0, 8, KEEP_BLOCKS),
    SILK_TOUCH("silk_touch", Branch.DIGGING, 2, Group.TOOLS, 0, 8, KEEP_BLOCKS),
    FORTUNE_2("fortune_2", Branch.DIGGING, 3, Group.TOOLS, 0, 12, FORTUNE_1),
    /** Harvest crystals: wrights that keep taking the full-grown crystals of a place. */
    HARVEST("harvest", Branch.DIGGING, 3, Group.TOOLS, 0, 14, KEEP_BLOCKS),
    FORTUNE_3("fortune_3", Branch.DIGGING, 5, Group.TOOLS, 0, 24, FORTUNE_2),
    TOOL_SLOT("tool_slot", Branch.DIGGING, 5, Group.TOOLS, 0, 32, FORTUNE_3, SILK_TOUCH),

    /** The ways of looking for ores, from a ping that only shows where they are, and the lenses that tell them apart. */
    ORE_PING("ore_ping", Branch.DIGGING, 1, Group.TOOLS, 0, 6, MINING),
    METALS_LENS("metals_lens", Branch.DIGGING, 2, Group.TOOLS, 0, 10, SCANNING),
    SURVEY("survey", Branch.DIGGING, 3, Group.TOOLS, 0, 16, SCANNING),
    MINERALS_LENS("minerals_lens", Branch.DIGGING, 3, Group.TOOLS, 0, 16, METALS_LENS, SURVEY),
    STANDING_ORDER("standing_order", Branch.DIGGING, 4, Group.TOOLS, 0, 24, SURVEY),
    GEMS_LENS("gems_lens", Branch.DIGGING, 4, Group.TOOLS, 0, 28, MINERALS_LENS, STANDING_ORDER),
    DEEP_SCAN("deep_scan", Branch.DIGGING, 5, Group.TOOLS, 0, 36, STANDING_ORDER),
    DEEP_LENS("deep_lens", Branch.DIGGING, 5, Group.TOOLS, 0, 40, GEMS_LENS, DEEP_SCAN);

    /** A row of the tree on the lab's screen. */
    public enum Group {
        BUILDING, TOOLS, CHASSIS, ROTOR, FABRICATOR, WORK, CORE, PORTS, PORT_MODULE, ENERGY_UPGRADE, BAY_UPGRADE, GENERATOR, SOLAR_PANEL, STORAGE, CHEST_SPACE, STACK_UPGRADE;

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
    }

    /** One level of a project: the name it is saved under, and the Research Samples it costs before the server's cost setting. */
    private record Step(String id, int samples) {
    }

    /** A level of a project, 1 for the first, as a saved name or a command says it. */
    public record Level(ResearchNode node, int level) {
    }

    /** Levels with those prices, saved as {@code start} and their number. */
    private static List<Step> steps(String start, int... samples) {
        List<Step> steps = new ArrayList<>();
        for (int cost : samples) {
            steps.add(new Step(start + (steps.size() + 1), cost));
        }
        return List.copyOf(steps);
    }

    /** Whether a sample of that age is good enough: of this project's age or a later one. */
    public boolean takes(int sampleAge) {
        return sampleAge >= Ages.FIRST && sampleAge >= age();
    }

    /**
     * The slices of the research map, in the order of their buttons. How large each is follows from its number of projects.
     * One with no projects is not shown anywhere.
     */
    public enum Branch {
        CONTROLLER, WRIGHTS, DIGGING, PORTS, POWER, STORAGE;

        public String nameKey() {
            return "research.wrights.branch." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private static final ResearchNode[] VALUES = values();
    private static final List<Branch> SLICES = java.util.Arrays.stream(Branch.values())
            .filter(branch -> java.util.Arrays.stream(VALUES).anyMatch(node -> node.branch == branch)).toList();

    private final String id;
    private final Branch branch;
    private final int age;
    private final Group group;
    private final int tier;
    private final List<Step> steps;
    private final boolean leveled;
    private List<ResearchNode> needs;
    /** The needs that only count from a later level on, with that level. */
    private java.util.Map<ResearchNode, Integer> needsFrom = java.util.Map.of();
    /** The needs that do not have to have all their levels, with the one that is enough. */
    private java.util.Map<ResearchNode, Integer> needsLevel = java.util.Map.of();
    /** How many levels the projects before it in the list have together. */
    private int place;
    private static final int PLACES;

    static {
        // Ore Ping came later and stands further down, where a project in the list cannot name it.
        SCANNING.needs = List.of(MINING, ORE_PING);
        APEX_WORMHOLE.needsLevel = java.util.Map.of(WORK_APEX, 3);
        STRONGER_OVERDRIVE.needsFrom = java.util.Map.of(CORE_APEX, 2);
        int places = 0;
        for (ResearchNode node : VALUES) {
            node.place = places;
            places += node.steps.size();
        }
        PLACES = places;
    }

    /**
     * Those that open nothing in this version. This is the one place to switch a project on: take it out when what it
     * opens is built, and everything that only waited for it can be researched too.
     */
    private static final java.util.Set<ResearchNode> OPENS_NOTHING = java.util.EnumSet.of(MODULES);

    /** What the plan says each lens needs, also what is switched off. */
    private static final java.util.Map<ResearchNode, List<ResearchNode>> LENSES = java.util.Map.of(
            METALS_LENS, METALS_LENS.needs, MINERALS_LENS, MINERALS_LENS.needs, GEMS_LENS, GEMS_LENS.needs, DEEP_LENS, DEEP_LENS.needs);

    static {
        LENSES.keySet().forEach(lens -> lens.needs = lens.needs(OPENS_NOTHING));
    }

    /**
     * What it needs while those projects are switched off. A lens then does without the way of looking that belongs to
     * it, so that every ore can get its colour. Nothing else lets go of a need.
     */
    List<ResearchNode> needs(java.util.Set<ResearchNode> off) {
        List<ResearchNode> plan = LENSES.get(this);
        return plan == null ? needs : plan.stream().filter(need -> LENSES.containsKey(need) || need.on(off)).toList();
    }

    private boolean on(java.util.Set<ResearchNode> off) {
        return !off.contains(this) && needs.stream().allMatch(need -> need.on(off));
    }

    ResearchNode(String id, Branch branch, int age, Group group, int tier, int samples, ResearchNode... needs) {
        this(id, branch, age, group, tier, List.of(new Step(id, samples)), false, needs);
    }

    ResearchNode(String id, Branch branch, int age, Group group, int tier, List<Step> steps, ResearchNode... needs) {
        this(id, branch, age, group, tier, steps, true, needs);
    }

    ResearchNode(String id, Branch branch, int age, Group group, int tier, List<Step> steps, boolean leveled, ResearchNode... needs) {
        this.id = id;
        this.branch = branch;
        this.age = age;
        this.group = group;
        this.tier = tier;
        this.steps = steps;
        this.leveled = leveled;
        this.needs = List.of(needs);
    }

    /** Its name. It never changes, so the order of the list may. One with levels is saved by {@link #stepId}. */
    public String id() {
        return id;
    }

    /** Whether it is upgrades of the same thing, researched one by one. The player is shown "3/11", also when there is only one. */
    public boolean leveled() {
        return leveled;
    }

    /** How many times it is researched: 1 for most. */
    public int levels() {
        return steps.size();
    }

    /** The name a level is saved under, 1 for the first. For a project without levels its own. These never change either. */
    public String stepId(int level) {
        return step(level).id();
    }

    private Step step(int level) {
        return steps.get(Math.clamp(level, 1, steps.size()) - 1);
    }

    /** The level this player gets next. The last one when they have them all. */
    public int next(ResearchSet mask) {
        return Math.min(mask.level(this) + 1, steps.size());
    }

    /** Where its levels start in a {@link ResearchSet}. */
    int place() {
        return place;
    }

    /** The levels of all projects together. */
    public static int places() {
        return PLACES;
    }

    public Group group() {
        return group;
    }

    public Branch branch() {
        return branch;
    }

    /** The age it belongs to, 1 (Scout) to 5 (Apex). It can be researched once that age is reached. */
    public int age() {
        return age;
    }

    /** The part tier it unlocks or adds to (2 = Ranger), the upgrade level (1 to 3), or 0 when it unlocks neither. */
    public int tier() {
        return tier;
    }

    /** Whether it unlocks a tier of a wright part. */
    public boolean part() {
        return group == Group.CHASSIS || group == Group.ROTOR || group == Group.FABRICATOR || group == Group.CORE;
    }

    /** Research Samples a level costs before the server's cost setting is applied. */
    public int samples(int level) {
        return step(level).samples();
    }

    /** The projects that have to be done first, for any of its levels. */
    public List<ResearchNode> needs() {
        return needs;
    }

    /** The projects that have to be done before that level. The levels before it have to be done too. */
    public List<ResearchNode> needs(int level) {
        return needsFrom.isEmpty() ? needs : needs.stream().filter(need -> needsFrom(need) <= level).toList();
    }

    /** The first of its levels that needs that project. */
    public int needsFrom(ResearchNode need) {
        return needsFrom.getOrDefault(need, 1);
    }

    /** The level it needs that project to have: all there are, unless less is enough. */
    public int needsLevel(ResearchNode need) {
        return needsLevel.getOrDefault(need, need.levels());
    }

    /** Whether that project, which this one needs, is far enough. */
    public boolean met(ResearchNode need, ResearchSet mask) {
        return mask.level(need) >= needsLevel(need);
    }

    /** What the next level still needs. */
    public List<ResearchNode> missing(ResearchSet mask) {
        return needs(next(mask)).stream().filter(need -> !met(need, mask)).toList();
    }

    /** The projects that need this one, in tree order. */
    public List<ResearchNode> opens() {
        List<ResearchNode> list = new ArrayList<>();
        for (ResearchNode node : VALUES) {
            if (node.needs.contains(this)) {
                list.add(node);
            }
        }
        return Collections.unmodifiableList(list);
    }

    /** The projects of an age, in tree order. */
    public static List<ResearchNode> ofAge(int age) {
        List<ResearchNode> list = new ArrayList<>();
        for (ResearchNode node : VALUES) {
            if (node.age == age) {
                list.add(node);
            }
        }
        return Collections.unmodifiableList(list);
    }

    public String nameKey() {
        return "research.wrights." + id;
    }

    /** What it does. Of one with levels: what they do when all are done. */
    public String textKey() {
        return "research.wrights." + id + ".text";
    }

    /** What that level does. The Head Boosts have one text with numbers instead ({@code Research.about}). */
    public String textKey(int level) {
        return "research.wrights." + stepId(level) + ".text";
    }

    /** False for one that opens nothing in this version, or that builds on such a one. Those who have it keep it. */
    public boolean researchable() {
        return !OPENS_NOTHING.contains(this) && needs.stream().allMatch(ResearchNode::researchable);
    }

    /** Whether it is done, with all its levels. */
    public boolean done(ResearchSet mask) {
        return mask.has(this);
    }

    /** True when its next level can be worked on in that age: its age is reached, it is not done yet, and everything it builds on is. */
    public boolean available(ResearchSet mask, int age) {
        return this.age <= age && available(mask);
    }

    /** True when it can be researched, is not done yet and everything its next level builds on is, whatever its age. */
    public boolean available(ResearchSet mask) {
        return researchable() && !done(mask) && missing(mask).isEmpty();
    }

    /** Samples a level costs at that percentage of the normal cost. Never less than one. */
    public int cost(int level, int percent) {
        long scaled = ((long) samples(level) * Math.max(1, percent) + 99L) / 100L;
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

    /** The slices that have projects. */
    public static List<Branch> slices() {
        return SLICES;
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

    /** The level saved under that name. The name of a whole project with levels means the last of them. Null for a name that is not known. */
    public static Level byName(String name) {
        for (ResearchNode node : VALUES) {
            for (int level = 1; level <= node.steps.size(); level++) {
                if (node.stepId(level).equals(name)) {
                    return new Level(node, level);
                }
            }
        }
        ResearchNode whole = byId(name);
        return whole == null ? null : new Level(whole, whole.levels());
    }

    /**
     * What a finished project from an older version counts as now. Wrightports had tiers (Mk II and
     * III) before they took upgrades: Mk II is level 1 of both upgrades, Mk III level 2 of both.
     */
    public static List<ResearchNode> retired(String id) {
        return switch (id) {
            case "port_mk2", "wrightport_mk2" -> List.of(ENERGY_UPGRADE_1, BAY_UPGRADE_1);
            case "port_mk3", "wrightport_mk3" -> List.of(ENERGY_UPGRADE_1, ENERGY_UPGRADE_2, BAY_UPGRADE_1, BAY_UPGRADE_2);
            default -> List.of();
        };
    }

}
