package com.wrights.client;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

import net.minecraft.network.chat.Component;

import com.wrights.WrightsConfig;
import com.wrights.block.CrystalGrowth;
import com.wrights.block.GrowerPrice;

/**
 * Help topics for the Help menu. Content lives in lang under {@code help.wrights.*}.
 * Line kinds: {@code H} heading, {@code P} body, {@code K} key chips (pipe-separated), {@code T} tip.
 */
public final class HelpTopics {
    public record Topic(String id, String navKey) {
    }

    /** One drawn line. {@code kind} is H, P, K, or T. */
    public record Line(String kind, String text) {
    }

    public static final Topic[] TOPICS = {
            new Topic("start", "help.wrights.nav.start"),
            new Topic("modes", "help.wrights.nav.modes"),
            new Topic("research", "help.wrights.nav.research"),
            new Topic("new", "help.wrights.nav.new"),
            new Topic("build", "help.wrights.nav.build"),
            new Topic("place", "help.wrights.nav.place"),
            new Topic("mirror", "help.wrights.nav.mirror"),
            new Topic("shape", "help.wrights.nav.shape"),
            new Topic("exchange", "help.wrights.nav.exchange"),
            new Topic("bind", "help.wrights.nav.bind"),
            new Topic("mining", "help.wrights.nav.mining"),
            new Topic("modules", "help.wrights.nav.modules"),
            new Topic("carry", "help.wrights.nav.carry"),
            new Topic("chests", "help.wrights.nav.chests"),
            new Topic("jobs", "help.wrights.nav.jobs"),
            new Topic("work", "help.wrights.nav.work"),
            new Topic("ports", "help.wrights.nav.ports"),
            new Topic("hangar", "help.wrights.nav.hangar"),
            new Topic("parts", "help.wrights.nav.parts"),
            new Topic("energy", "help.wrights.nav.energy"),
            new Topic("manage", "help.wrights.nav.manage"),
            new Topic("info", "help.wrights.nav.info"),
            new Topic("link", "help.wrights.nav.link"),
            new Topic("library", "help.wrights.nav.library"),
            new Topic("supply", "help.wrights.nav.supply"),
            new Topic("keys", "help.wrights.nav.keys")
    };

    private static final String GROWER = "help.wrights.research.p_grower";
    private static final String LAB_POWER = "help.wrights.research.p_power";
    private static final String GROWER_PRICE = "help.wrights.research.p_grower_price";

    private HelpTopics() {
    }

    /** The words of a line. What a crystal costs depends on the server. */
    static Component words(String key) {
        if (GROWER.equals(key)) {
            return Component.translatable(key, CrystalGrowth.INGREDIENTS.stream().map(CrystalGrowth.Ingredient::count).toArray());
        }
        if (LAB_POWER.equals(key)) {
            int most = WrightsConfig.researchMostPerTick(com.wrights.research.Ages.LAST);
            return most <= 0 ? Component.translatable("help.wrights.research.p_power_free")
                    : Component.translatable(key, java.util.stream.IntStream.rangeClosed(1, 5).mapToObj(age -> LabPowerText.number(WrightsConfig.researchPerTick(age))).toArray());
        }
        if (!GROWER_PRICE.equals(key)) {
            return Component.translatable(key);
        }
        String minutes = new DecimalFormat("0.#", DecimalFormatSymbols.getInstance(Locale.ROOT)).format(WrightsConfig.crystalGrowTicks() / 1200.0);
        return GrowerPrice.shown() <= 0 ? Component.translatable("help.wrights.research.p_grower_free", minutes)
                : Component.translatable(key, minutes, String.format(Locale.ROOT, "%,d", GrowerPrice.shownForOne()));
    }

    public static Line[] lines(String id) {
        return switch (id) {
            case "start" -> new Line[] {
                    line("H", "help.wrights.start.h1"),
                    line("P", "help.wrights.start.p1"),
                    line("P", "help.wrights.start.p2"),
                    line("H", "help.wrights.start.h2"),
                    line("P", "help.wrights.start.p3"),
                    line("P", "help.wrights.start.p_menu"),
                    line("H", "help.wrights.start.h3"),
                    line("P", "help.wrights.start.p4"),
                    line("K", "B|Ctrl+Shift+Scroll|Shift+Scroll"),
                    line("T", "help.wrights.start.tip")
            };
            case "modes" -> new Line[] {
                    line("H", "help.wrights.modes.h1"),
                    line("P", "help.wrights.modes.p1"),
                    line("H", "help.wrights.modes.h2"),
                    line("P", "help.wrights.modes.p_build"),
                    line("P", "help.wrights.modes.p_mine"),
                    line("P", "help.wrights.modes.p_storage"),
                    line("P", "help.wrights.modes.p_locked"),
                    line("P", "help.wrights.modes.p_jobs"),
                    line("P", "help.wrights.modes.p_info"),
                    line("P", "help.wrights.modes.p_link"),
                    line("P", "help.wrights.modes.p_manage"),
                    line("K", "Ctrl+Shift+Scroll|Shift+Scroll|B"),
                    line("T", "help.wrights.modes.tip")
            };
            case "research" -> new Line[] {
                    line("H", "help.wrights.research.h1"),
                    line("P", "help.wrights.research.p1"),
                    line("P", "help.wrights.research.p2"),
                    line("P", LAB_POWER),
                    line("P", GROWER),
                    line("P", GROWER_PRICE),
                    line("H", "help.wrights.research.h2"),
                    line("P", "help.wrights.research.p_map"),
                    line("P", "help.wrights.research.p_queue"),
                    line("H", "help.wrights.research.h_ages"),
                    line("P", "help.wrights.research.p_ages"),
                    line("P", "help.wrights.research.p_goals"),
                    line("P", "help.wrights.research.p_build"),
                    line("P", "help.wrights.research.p3"),
                    line("P", "help.wrights.research.p4"),
                    line("H", "help.wrights.research.h3"),
                    line("P", "help.wrights.research.p5"),
                    line("P", "help.wrights.research.p6"),
                    line("T", "help.wrights.research.tip")
            };
            case "new" -> new Line[] {
                    line("H", "help.wrights.new.h1"),
                    line("P", "help.wrights.new.p1"),
                    line("H", "help.wrights.new.h2"),
                    line("P", "help.wrights.new.p_corners"),
                    line("P", "help.wrights.new.p_box"),
                    line("P", "help.wrights.new.p_move"),
                    line("K", "Shift+Scroll|Right-click|Shift+Right-click|Ctrl+Scroll"),
                    line("H", "help.wrights.new.h3"),
                    line("P", "help.wrights.new.p2"),
                    line("T", "help.wrights.new.tip")
            };
            case "build" -> new Line[] {
                    line("H", "help.wrights.build.h1"),
                    line("P", "help.wrights.build.p1"),
                    line("H", "help.wrights.build.h2"),
                    line("P", "help.wrights.build.p_tools"),
                    line("P", "help.wrights.build.p_place"),
                    line("P", "help.wrights.build.p_menu"),
                    line("K", "Right-click|Ctrl+Right-click|Ctrl+Shift+Right-click|Ctrl+Scroll|Alt+Right-click"),
                    line("H", "help.wrights.build.h3"),
                    line("P", "help.wrights.build.p2"),
                    line("T", "help.wrights.build.tip")
            };
            case "mirror" -> new Line[] {
                    line("H", "help.wrights.mirror.h1"),
                    line("P", "help.wrights.mirror.p1"),
                    line("H", "help.wrights.mirror.h2"),
                    line("P", "help.wrights.mirror.p_blocks"),
                    line("P", "help.wrights.mirror.p_plans"),
                    line("P", "help.wrights.mirror.p_copies"),
                    line("P", "help.wrights.mirror.p_mine"),
                    line("K", "Ctrl+Right-click|Right-click|Ctrl+Shift+Right-click"),
                    line("T", "help.wrights.mirror.tip")
            };
            case "shape" -> new Line[] {
                    line("H", "help.wrights.shape.h1"),
                    line("P", "help.wrights.shape.p1"),
                    line("H", "help.wrights.shape.h2"),
                    line("P", "help.wrights.shape.p_kinds"),
                    line("P", "help.wrights.shape.p_mats"),
                    line("P", "help.wrights.shape.p_aim"),
                    line("P", "help.wrights.shape.p_void"),
                    line("K", "Right-click|Shift+Right-click|Ctrl+Right-click|Ctrl+Shift+Right-click|Middle-click|Ctrl+Scroll"),
                    line("T", "help.wrights.shape.tip")
            };
            case "place" -> new Line[] {
                    line("H", "help.wrights.place.h1"),
                    line("P", "help.wrights.place.p1"),
                    line("H", "help.wrights.place.h2"),
                    line("P", "help.wrights.place.p2"),
                    line("K", "Right-click|Shift+Right-click|Ctrl+Shift+Right-click|Middle-click|Ctrl+Scroll"),
                    line("T", "help.wrights.place.tip")
            };
            case "mining" -> new Line[] {
                    line("H", "help.wrights.mining.h1"),
                    line("P", "help.wrights.mining.p1"),
                    line("H", "help.wrights.mining.h2"),
                    line("P", "help.wrights.mining.p_quarry"),
                    line("P", "help.wrights.mining.p_dig"),
                    line("P", "help.wrights.mining.p_ores"),
                    line("P", "help.wrights.mining.p_harvest"),
                    line("H", "help.wrights.mining.h3"),
                    line("P", "help.wrights.mining.p_rules"),
                    line("P", "help.wrights.mining.p_ways"),
                    line("K", "Right-click|Shift+Right-click|Shift+Scroll|Ctrl+Scroll|Ctrl+Shift+Right-click"),
                    line("T", "help.wrights.mining.tip")
            };
            case "modules" -> new Line[] {
                    line("H", "help.wrights.modules.h2"),
                    line("P", "help.wrights.modules.p2"),
                    line("P", "help.wrights.modules.p_lens"),
                    line("H", "help.wrights.modules.h_map"),
                    line("P", "help.wrights.modules.p_survey"),
                    line("P", "help.wrights.modules.p_map"),
                    line("H", "help.wrights.modules.h_order"),
                    line("P", "help.wrights.modules.p_order"),
                    line("P", "help.wrights.modules.p_order_wait"),
                    line("H", "help.wrights.modules.h1"),
                    line("P", "help.wrights.modules.p1"),
                    line("K", "Right-click"),
                    line("H", "help.wrights.modules.h3"),
                    line("P", "help.wrights.modules.p3")
            };
            case "carry" -> new Line[] {
                    line("H", "help.wrights.carry.h1"),
                    line("P", "help.wrights.carry.p1"),
                    line("P", "help.wrights.carry.p_fit"),
                    line("H", "help.wrights.carry.h2"),
                    line("P", "help.wrights.carry.p_lift"),
                    line("P", "help.wrights.carry.p_cost"),
                    line("K", "Right-click|Ctrl+Scroll"),
                    line("H", "help.wrights.carry.h3"),
                    line("P", "help.wrights.carry.p_rules"),
                    line("P", "help.wrights.carry.p_safe"),
                    line("T", "help.wrights.carry.tip")
            };
            case "chests" -> new Line[] {
                    line("H", "help.wrights.chests.h1"),
                    line("P", "help.wrights.chests.p_roles"),
                    line("P", "help.wrights.chests.p_place"),
                    line("P", "help.wrights.chests.p_page"),
                    line("P", "help.wrights.chests.p_digital"),
                    line("P", "help.wrights.chests.p_logistics"),
                    line("P", "help.wrights.chests.p_machine"),
                    line("H", "help.wrights.chests.h_sides"),
                    line("P", "help.wrights.chests.p_sides"),
                    line("P", "help.wrights.chests.p_furnace"),
                    line("H", "help.wrights.chests.h2"),
                    line("P", "help.wrights.chests.p_label"),
                    line("P", "help.wrights.chests.p_rules"),
                    line("P", "help.wrights.chests.p_sort"),
                    line("H", "help.wrights.chests.h3"),
                    line("P", "help.wrights.chests.p_space"),
                    line("P", "help.wrights.chests.p_stacks"),
                    line("H", "help.wrights.chests.h4"),
                    line("P", "help.wrights.chests.p_kept"),
                    line("T", "help.wrights.chests.tip")
            };
            case "exchange" -> new Line[] {
                    line("H", "help.wrights.exchange.h1"),
                    line("P", "help.wrights.exchange.p1"),
                    line("H", "help.wrights.exchange.h2"),
                    line("P", "help.wrights.exchange.p2"),
                    line("P", "help.wrights.exchange.undo"),
                    line("K", "Right-click|Middle-click|Ctrl+Right-click|Ctrl+Shift+Right-click|Ctrl+Scroll"),
                    line("T", "help.wrights.exchange.tip")
            };
            case "bind" -> new Line[] {
                    line("H", "help.wrights.bind.h1"),
                    line("P", "help.wrights.bind.p1"),
                    line("H", "help.wrights.bind.h2"),
                    line("P", "help.wrights.bind.p2"),
                    line("K", "Right-click|Shift+Right-click|Ctrl+Shift+Right-click"),
                    line("T", "help.wrights.bind.tip")
            };
            case "jobs" -> new Line[] {
                    line("H", "help.wrights.jobs.h1"),
                    line("P", "help.wrights.jobs.p1"),
                    line("H", "help.wrights.jobs.h2"),
                    line("P", "help.wrights.jobs.p2"),
                    line("P", "help.wrights.jobs.p_history"),
                    line("H", "help.wrights.jobs.h_crew"),
                    line("P", "help.wrights.jobs.p_crew"),
                    line("P", "help.wrights.jobs.p_crew_table"),
                    line("P", "help.wrights.jobs.p_crew_one"),
                    line("H", "help.wrights.jobs.h3"),
                    line("P", "help.wrights.jobs.p_running"),
                    line("P", "help.wrights.jobs.p_stalled"),
                    line("P", "help.wrights.jobs.p_toast"),
                    line("H", "help.wrights.jobs.h4"),
                    line("P", "help.wrights.jobs.p_credits"),
                    line("P", "help.wrights.jobs.p_credits2"),
                    line("P", "help.wrights.jobs.p_cap"),
                    line("T", "help.wrights.jobs.tip")
            };
            case "work" -> new Line[] {
                    line("H", "help.wrights.work.h1"),
                    line("P", "help.wrights.work.p1"),
                    line("P", "help.wrights.work.p2"),
                    line("H", "help.wrights.work.h2"),
                    line("P", "help.wrights.work.p3"),
                    line("P", "help.wrights.work.p4"),
                    line("T", "help.wrights.work.tip")
            };
            case "ports" -> new Line[] {
                    line("H", "help.wrights.ports.h1"),
                    line("P", "help.wrights.ports.p1"),
                    line("H", "help.wrights.ports.h_tier"),
                    line("P", "help.wrights.ports.p_tier"),
                    line("H", "help.wrights.ports.h_gen"),
                    line("P", "help.wrights.ports.p_gen"),
                    line("P", "help.wrights.ports.p_gen2"),
                    line("H2", "help.wrights.ports.h_fusion"),
                    line("P", "help.wrights.ports.p_fusion"),
                    line("H", "help.wrights.ports.h2"),
                    line("P", "help.wrights.ports.p2"),
                    line("P", "help.wrights.ports.p3"),
                    line("P", "help.wrights.ports.p_store"),
                    line("H", "help.wrights.ports.h_map"),
                    line("P", "help.wrights.ports.p_map"),
                    line("P", "help.wrights.ports.p_home"),
                    line("P", "help.wrights.ports.p_work"),
                    line("H", "help.wrights.ports.h3"),
                    line("P", "help.wrights.ports.p4"),
                    line("T", "help.wrights.ports.tip")
            };
            case "hangar" -> new Line[] {
                    line("H", "help.wrights.hangar.h1"),
                    line("P", "help.wrights.hangar.p1"),
                    line("P", "help.wrights.hangar.p2"),
                    line("P", "help.wrights.hangar.p_orders"),
                    line("P", "help.wrights.hangar.p3"),
                    line("K", "Click|Corner click|Double-click|Right-click|Shift+Click|Ctrl+Click"),
                    line("H", "help.wrights.hangar.h2"),
                    line("P", "help.wrights.hangar.p4"),
                    line("P", "help.wrights.hangar.p5"),
                    line("H", "help.wrights.hangar.h_modules"),
                    line("P", "help.wrights.hangar.p_modules"),
                    line("H", "help.wrights.hangar.h3"),
                    line("P", "help.wrights.hangar.p6"),
                    line("T", "help.wrights.hangar.tip")
            };
            case "parts" -> new Line[] {
                    line("H", "help.wrights.parts.h1"),
                    line("P", "help.wrights.parts.p_rotor"),
                    line("P", "help.wrights.parts.p_fab"),
                    line("P", "help.wrights.parts.p_core"),
                    line("H", "help.wrights.parts.h2"),
                    line("P", "help.wrights.parts.p_tiers"),
                    line("K", "Basic|Scout|Ranger|Vector|Tempest|Apex"),
                    line("H", "help.wrights.parts.h_bench"),
                    line("P", "help.wrights.parts.p_bench"),
                    line("H", "help.wrights.parts.h_advanced"),
                    line("P", "help.wrights.parts.p_advanced"),
                    line("P", "help.wrights.parts.p_steps"),
                    line("P", "help.wrights.parts.p_keep"),
                    line("P", "help.wrights.parts.p_network"),
                    line("P", "help.wrights.parts.p_send"),
                    line("H", "help.wrights.parts.h_make"),
                    line("P", "help.wrights.parts.p_make"),
                    line("P", "help.wrights.parts.p_make_more"),
                    line("P", "help.wrights.parts.p_make_bench"),
                    line("H", "help.wrights.parts.h3"),
                    line("P", "help.wrights.parts.p_item"),
                    line("T", "help.wrights.parts.tip")
            };
            case "energy" -> new Line[] {
                    line("H", "help.wrights.energy.h1"),
                    line("P", "help.wrights.energy.p1"),
                    line("P", "help.wrights.energy.p2"),
                    line("H", "help.wrights.energy.h2"),
                    line("P", "help.wrights.energy.p3"),
                    line("P", "help.wrights.energy.p4"),
                    line("H", "help.wrights.energy.h3"),
                    line("P", "help.wrights.energy.p5"),
                    line("H", "help.wrights.energy.h4"),
                    line("P", "help.wrights.energy.p6"),
                    line("P", "help.wrights.energy.p7"),
                    line("P", "help.wrights.energy.p8"),
                    line("P", "help.wrights.energy.p9"),
                    line("P", "help.wrights.energy.p10"),
                    line("P", "help.wrights.energy.p11"),
                    line("P", "help.wrights.energy.p12"),
                    line("T", "help.wrights.energy.tip")
            };
            case "manage" -> new Line[] {
                    line("H", "help.wrights.manage.h1"),
                    line("P", "help.wrights.manage.p1"),
                    line("H", "help.wrights.manage.h2"),
                    line("P", "help.wrights.manage.p2"),
                    line("P", "help.wrights.manage.p3"),
                    line("T", "help.wrights.manage.tip")
            };
            case "info" -> new Line[] {
                    line("H", "help.wrights.info.h1"),
                    line("P", "help.wrights.info.p1"),
                    line("H", "help.wrights.info.h2"),
                    line("P", "help.wrights.info.p2"),
                    line("T", "help.wrights.info.tip")
            };
            case "link" -> new Line[] {
                    line("H", "help.wrights.link.h1"),
                    line("P", "help.wrights.link.p1"),
                    line("H", "help.wrights.link.h2"),
                    line("P", "help.wrights.link.p_ae2"),
                    line("P", "help.wrights.link.p_chest"),
                    line("P", "help.wrights.link.p_rs"),
                    line("P", "help.wrights.link.p_beam"),
                    line("P", "help.wrights.link.p_clear"),
                    line("T", "help.wrights.link.tip")
            };
            case "library" -> new Line[] {
                    line("H", "help.wrights.library.h1"),
                    line("P", "help.wrights.library.p1"),
                    line("H", "help.wrights.library.h2"),
                    line("P", "help.wrights.library.p_world"),
                    line("P", "help.wrights.library.p_global"),
                    line("P", "help.wrights.library.p_restore"),
                    line("P", "help.wrights.library.p_transfer"),
                    line("T", "help.wrights.library.tip")
            };
            case "supply" -> new Line[] {
                    line("H", "help.wrights.supply.h1"),
                    line("P", "help.wrights.supply.p1"),
                    line("H", "help.wrights.supply.h2"),
                    line("P", "help.wrights.supply.p_player"),
                    line("P", "help.wrights.supply.p_chest"),
                    line("P", "help.wrights.supply.p_digital"),
                    line("P", "help.wrights.supply.p_materials"),
                    line("T", "help.wrights.supply.tip")
            };
            case "keys" -> new Line[] {
                    line("H", "help.wrights.keys.h1"),
                    line("P", "help.wrights.keys.p1"),
                    line("K", "B|Ctrl+Shift+Scroll|Shift+Scroll|Ctrl+Scroll"),
                    line("H", "help.wrights.keys.h2"),
                    line("P", "help.wrights.keys.p2"),
                    line("K", "Right-click|Ctrl+Right-click|Shift+Right-click|Ctrl+Shift+Right-click|Alt+Right-click"),
                    line("H", "help.wrights.keys.h3"),
                    line("P", "help.wrights.keys.p3"),
                    line("K", "1 · Ctrl 5 · Shift 10 · Alt 50 · Ctrl+Shift 100"),
                    line("H", "help.wrights.keys.h4"),
                    line("P", "help.wrights.keys.p4"),
                    line("K", "Click|Corner click|Right-click|Shift+Click"),
                    line("T", "help.wrights.keys.tip")
            };
            default -> new Line[] {
                    line("P", "help.wrights.missing")
            };
        };
    }

    private static Line line(String kind, String text) {
        return new Line(kind, text);
    }
}
