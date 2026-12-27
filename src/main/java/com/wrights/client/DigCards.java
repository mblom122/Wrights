package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.dig.DigGear;
import com.wrights.dig.DigMode;
import com.wrights.dig.DigPlan;
import com.wrights.dig.DigPlan.Digger;
import com.wrights.dig.DigRules;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightModules;
import com.wrights.drone.WrightTier;
import com.wrights.energy.FusionCore;
import com.wrights.energy.PortEnergy;
import com.wrights.item.FreeWork;
import com.wrights.research.Research;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.CrewNeed;
import com.wrights.crew.JobType;
import com.wrights.research.ResearchNode;
import com.wrights.research.WorkLevels;

/** The four ways to dig as cards, and under them the energy and the wrights the chosen one takes. */
final class DigCards {
    private static final int TOP = 91;
    private static final int W = 105;
    private static final int H = 92;
    private static final Area BAR = new Area(24, 185, 280, 7);
    private static final Area ENERGY = new Area(24, 194, 280, 9);
    private static final Area WHO = new Area(24, 205, 280, 9);
    private static final Area WHERE = new Area(24, 217, 280, 9);
    private static final int TAKES = 0xFFFFA62B;

    private DigCards() {
    }

    static Area card(int place) {
        return new Area(24 + place * (W + 4), TOP, W, H);
    }

    static String key(DigMode mode, String what) {
        return "menu.wrights.dig_" + mode.id() + what;
    }

    static String icon(DigMode mode) {
        return switch (mode) {
            case VOID -> "pit";
            case KEEP -> "cube";
            case FORTUNE -> "ore";
            case SILK -> "box";
        };
    }

    /** What the chosen way gives, drawn as items. */
    private static List<Item> gives(DigMode mode) {
        return switch (mode) {
            case VOID -> List.of();
            case KEEP -> List.of(Items.COBBLESTONE);
            case FORTUNE -> List.of(Items.DIAMOND, Items.DIAMOND, Items.DIAMOND);
            case SILK -> List.of(Items.DIAMOND_ORE);
        };
    }

    /** Why a way of digging cannot be picked, or null. */
    @Nullable
    static Component lock(DigMode mode) {
        if (!WrightsConfig.allowMineVoid() && !mode.special()) {
            return mode == DigMode.VOID ? Component.translatable("menu.wrights.dig_off") : null;
        }
        ResearchNode node = missing(mode);
        return node == null ? null : Research.needs(node);
    }

    @Nullable
    private static ResearchNode missing(DigMode mode) {
        Minecraft game = Minecraft.getInstance();
        return DigRules.missing(mode, node -> Research.has(game == null ? null : game.player, node));
    }

    /**
     * The wrights the player lets do it.
     *
     * @param all  those near, with a job or not
     * @param free those without a job, with power
     * @param flat those without a job that have no power to go with
     * @param only nobody but the ones the player picked
     */
    record Team(List<Digger> all, List<Digger> free, List<Digger> flat, boolean only) {
        int can(DigMode mode) {
            return (int) all.stream().filter(digger -> digger.level(mode) > 0).count();
        }

        /** Someone would go if there was power. */
        boolean needsPower(DigMode mode) {
            return free.stream().noneMatch(digger -> digger.level(mode) > 0) && flat.stream().anyMatch(digger -> digger.level(mode) > 0);
        }
    }

    private static Team team(JobType type) {
        CrewChoice choice = CrewState.going(type);
        boolean only = choice.works() == CrewChoice.Mode.ONLY;
        Minecraft game = Minecraft.getInstance();
        if (game == null || game.player == null) {
            return new Team(List.of(), List.of(), List.of(), only);
        }
        boolean creative = FreeWork.of(game.player);
        boolean atOnce = game.player.getAbilities().instabuild && !game.player.isSpectator() && com.wrights.WrightsClientConfig.INSTANT_JOBS.get();
        List<Swarm.Unit> worn = com.wrights.drone.Wrightports.swarm(game.player).units();
        boolean fusion = FusionCore.pays(game.player);
        List<Digger> all = new ArrayList<>();
        List<Digger> free = new ArrayList<>();
        List<Digger> flat = new ArrayList<>();
        java.util.Set<java.util.UUID> unpowered = CrewWrights.unpowered.get();
        int number = 0;
        for (Swarm.Unit unit : WrightHomes.nearby(game.player).units()) {
            number++;
            if (unit.parts().complete() && choice.allows(unit.id())) {
                WrightModules modules = WrightModules.of(unit);
                Digger digger = new Digger(unit.name().isBlank() ? unit.title(number).getString() : unit.name(), unit.rotor(), head(unit.fabricator(), atOnce), unit.core(),
                        DigGear.level(modules, DigMode.FORTUNE), DigGear.level(modules, DigMode.SILK), creative || fusion && worn.contains(unit), choice.first(unit.id()));
                all.add(digger);
                if (WrightsClientState.wrightFree(unit.id())) {
                    (unpowered.contains(unit.id()) ? flat : free).add(digger);
                }
            }
        }
        return new Team(all, free, flat, only);
    }

    /** What a job of that kind needs of the wrights before it starts, or null when all of them can do it. */
    @Nullable
    static Component needs(JobType type) {
        DigMode mode = switch (type) {
            case QUARRY, TUNNEL, ORES -> chosen(false);
            case HARVEST -> chosen(true);
            default -> null;
        };
        return mode == null ? null : needs(mode, team(type));
    }

    @Nullable
    static Component needs(DigMode mode, Team team) {
        return CrewNeed.gear(mode, team.can(mode), team.all.size(), team.only);
    }

    /** The build head it digs with. Creative makes the work free, and only Instant jobs makes it take no time. */
    static int head(int fabricator, boolean atOnce) {
        return atOnce ? WrightTier.APEX : fabricator;
    }

    private static WrightHomes.Nearby ports() {
        Minecraft game = Minecraft.getInstance();
        return game == null || game.player == null ? new WrightHomes.Nearby(List.of(), 0, 0, List.of(), java.util.Set.of()) : WrightHomes.nearby(game.player);
    }

    /** About how long, or null when that cannot be told. */
    @Nullable
    static Component time(DigPlan plan) {
        if (plan.ticks() < 0) {
            return null;
        }
        if (plan.mode() == DigMode.VOID || plan.ticks() < 20) {
            return Component.translatable("menu.wrights.dig_time_instant");
        }
        double seconds = plan.ticks() / 20.0;
        if (seconds < 60) {
            return Component.translatable("menu.wrights.dig_time_seconds", Math.round(seconds));
        }
        double minutes = seconds / 60;
        return minutes < 120 ? Component.translatable("menu.wrights.dig_time_minutes", number(minutes)) : Component.translatable("menu.wrights.dig_time_hours", number(minutes / 60));
    }

    /** One decimal for small numbers, unless it is 0. */
    static String number(double value) {
        String text = String.format(Locale.ROOT, value < 9.95 ? "%.1f" : "%.0f", value);
        return text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
    }

    /** What stands in the way of the job, or null. */
    @Nullable
    static Component trouble(DigPlan plan, long stored, Team team) {
        if (plan.crew().isEmpty() && team.needsPower(plan.mode())) {
            return Component.translatable("menu.wrights.dig_no_energy");
        }
        if (plan.crew().isEmpty()) {
            return !plan.mode().special() ? null : Component.translatable(team.can(plan.mode()) > 0 ? "menu.wrights.dig_gear_busy"
                    : team.only ? "menu.wrights.dig_nobody_chosen" : "menu.wrights.dig_nobody");
        }
        return plan.energy() > stored ? Component.translatable("menu.wrights.dig_no_energy") : null;
    }

    private static Component fe(long amount) {
        return PortEnergy.fe((int) Math.min(Integer.MAX_VALUE, amount));
    }

    /** Why it cannot be picked for that tool, or null. A harvest is there for the crystals, so it cannot throw them away. */
    @Nullable
    static Component lock(DigMode mode, boolean harvest) {
        return harvest && mode == DigMode.VOID ? Component.translatable("menu.wrights.dig_not_crystals") : lock(mode);
    }

    /** The way that tool digs now. */
    static DigMode chosen(boolean harvest) {
        DigMode mode = WrightsClientConfig.digMode();
        return harvest && mode == DigMode.VOID ? DigMode.KEEP : mode;
    }

    /**
     * @param blocks how many blocks the tool takes, or -1
     * @param size   how far it goes each way, or null
     * @param type   the kind of job it starts
     */
    static void parts(MenuParts parts, long blocks, @Nullable int[] size, JobType type) {
        boolean harvest = type == JobType.HARVEST;
        Team team = team(type);
        WrightHomes.Nearby ports = ports();
        DigMode chosen = chosen(harvest);
        for (DigMode mode : DigMode.values()) {
            DigPlan plan = DigPlan.of(mode, blocks, size, team.free, WrightsClientConfig.droneCountFor(false), WrightsConfig::digEnergy,
                    DigCards::atOnce);
            card(parts, plan, mode == chosen, ports.energy(), harvest, team);
            if (mode == chosen) {
                below(parts, plan, ports, team, harvest);
            }
        }
    }

    /** How many blocks a build head of that tier does at a time for this player. */
    static int atOnce(int tier) {
        Minecraft game = Minecraft.getInstance();
        return WorkLevels.atOnce(game == null ? null : game.player, tier);
    }

    private static void card(MenuParts parts, DigPlan plan, boolean on, long stored, boolean harvest, Team team) {
        DigMode mode = plan.mode();
        Component lock = lock(mode, harvest);
        Component time = time(plan);
        Component stops = trouble(plan, stored, team);
        // Some of them can. That is no fault, so it is not red.
        boolean some = stops == null && mode.special() && team.can(mode) < team.all.size();
        Component trouble = some ? Component.translatable("menu.wrights.dig_gear_some", team.can(mode), team.all.size()) : stops;
        parts.add("way/" + mode.id(), card(mode.ordinal()), (draw, at, hover) -> {
            boolean open = lock == null;
            float middle = at.x() + at.w() / 2F;
            draw.button(at.x(), at.y(), at.w(), at.h(), on && open, hover && open);
            List<Item> gives = gives(mode);
            if (gives.isEmpty()) {
                draw.icon(icon(mode) + (open ? "_c" : "_g"), middle - 17, at.y() + 4, 34, 28, 1F);
            }
            for (int i = 0; i < gives.size(); i++) {
                draw.item(gives.get(i).getDefaultInstance(), middle + (i - (gives.size() - 1) / 2F) * 17, at.y() + 18, gives.size() > 1 ? 18 : 24);
            }
            int bright = open ? HoloStyle.TEXT : HoloStyle.MUTED;
            int soft = open ? HoloStyle.LIGHT_CYAN : HoloStyle.MUTED;
            MenuParts.overItems(draw, () -> {
                draw.centered(Component.translatable(key(mode, "")), middle, at.y() + 34, at.w() - 8, 1F, bright);
                draw.centered(Component.translatable(harvest && mode == DigMode.FORTUNE ? "menu.wrights.harvest_fortune_line" : key(mode, "_line")), middle, at.y() + 46, at.w() - 8, 0.85F, soft);
                draw.centered(Component.translatable("menu.wrights.dig_each", fe(plan.each())), middle, at.y() + 58, at.w() - 8, 0.85F, soft);
                if (!open) {
                    draw.lock(at.x() + at.w() - 11, at.y() + 5);
                    draw.centered(harvest && mode == DigMode.VOID ? lock : Component.translatable(missing(mode) == null ? "menu.wrights.dig_off" : "menu.wrights.dig_locked"), middle, at.y() + 80, at.w() - 8, 0.85F, HoloStyle.MUTED);
                    return;
                }
                if (time != null) {
                    draw.centered(time, middle, at.y() + 68, at.w() - 8, 0.85F, soft);
                }
                if (trouble != null) {
                    draw.centered(trouble, middle, at.y() + 80, at.w() - 8, 0.85F, some ? TAKES : MenuParts.BAD);
                }
            });
        }).click(() -> WrightsClientConfig.setDigMode(mode)).tip(Component.translatable(key(mode, "_tip"))).lock(lock);
    }

    private static void below(MenuParts parts, DigPlan plan, WrightHomes.Nearby ports, Team team, boolean harvest) {
        long takes = Math.max(0, plan.energy());
        float full = ports.capacity() <= 0 ? 0F : Math.clamp(ports.energy() / (float) ports.capacity(), 0F, 1F);
        float after = ports.capacity() <= 0 ? 0F : Math.clamp((ports.energy() - takes) / (float) ports.capacity(), 0F, 1F);
        parts.add("energy", BAR, (draw, at, hover) -> {
            draw.bar(at.x(), at.y(), at.w(), at.h(), 40, full, TAKES);
            if (after > 0) {
                draw.bar(at.x(), at.y(), at.w() * after, at.h(), Math.max(1, Math.round(40 * after)), 1F, HoloStyle.CYAN);
            }
        }).tip(Component.translatable("menu.wrights.dig_energy_tip"));
        boolean short_ = takes > ports.energy();
        Component energy = plan.crew().isEmpty() || plan.energy() < 0 ? Component.translatable("menu.wrights.dig_energy_now", fe(ports.energy()))
                : takes == 0 ? Component.translatable("menu.wrights.dig_energy_free")
                : short_ ? Component.translatable("menu.wrights.dig_energy_short", fe(takes - ports.energy()))
                : Component.translatable("menu.wrights.dig_energy_left", fe(ports.energy() - takes));
        parts.text(ENERGY, energy, 0.9F, short_ ? MenuParts.BAD : HoloStyle.TEXT);
        Component who = who(plan, team, harvest);
        Component needs = needs(plan.mode(), team);
        if (needs == null || plan.crew().isEmpty()) {
            parts.text(WHO, who, 0.9F, plan.crew().isEmpty() ? MenuParts.BAD : HoloStyle.LIGHT_CYAN).tip(who);
        } else {
            parts.text(WHO, needs, 0.9F, TAKES).tip(Component.empty().append(needs).append("\n").append(who));
        }
    }

    /** Which wrights go and how fast they are together. */
    static Component who(DigPlan plan, Team team, boolean harvest) {
        List<Digger> crew = plan.crew();
        if (crew.isEmpty() && team.needsPower(plan.mode())) {
            return Component.translatable("menu.wrights.dig_no_power");
        }
        if (crew.isEmpty()) {
            Component needs = needs(plan.mode(), team);
            return team.can(plan.mode()) > 0 || needs == null ? Component.translatable(team.can(plan.mode()) > 0 && plan.mode().special() ? "menu.wrights.dig_gear_busy"
                    : team.only ? "menu.wrights.dig_chosen_away" : "menu.wrights.tool_nobody") : needs;
        }
        String speed = number(plan.perSecond());
        String does = harvest ? "menu.wrights.harvest_who_" : "menu.wrights.dig_who_";
        return switch (crew.size()) {
            case 1 -> Component.translatable(does + "one", crew.get(0).name(), speed);
            case 2 -> Component.translatable(does + "two", crew.get(0).name(), crew.get(1).name(), speed);
            default -> Component.translatable(does + "many", crew.get(0).name(), crew.get(1).name(), crew.size() - 2, speed);
        };
    }

    /** Where the blocks go, or how to get them. */
    static void where(MenuParts parts, MenuSetting.Line note) {
        if (WrightsClientConfig.digMode() == DigMode.VOID && lock(DigMode.KEEP) != null) {
            parts.text(WHERE, Component.translatable("menu.wrights.dig_need_keep"), 0.9F, TAKES);
        } else {
            note.add(parts, WHERE.x(), WHERE.y() - 1, WHERE.w());
        }
    }
}
