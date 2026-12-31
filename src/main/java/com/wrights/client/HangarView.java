package com.wrights.client;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.wrights.client.PortView.Kind;
import com.wrights.client.PortView.Row;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.crew.JobType;
import com.wrights.crew.WorkHint;
import com.wrights.drone.AssemblyTransfers.Stage;
import com.wrights.drone.Loadout;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.PartSlot;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.item.PortUpgrades;
import com.wrights.logistics.PortStorage.Look;
import com.wrights.logistics.PortStorage.Place;
import com.wrights.platform.client.Draw;
import com.wrights.research.Ages;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/**
 * The Wright Hangar on the canvas of {@link MenuLayout}: the picked wright with what its four parts do, the bays below, and what
 * its upgrade takes at the right. 
 */
final class HangarView extends PortPicks {
    static final Area ENERGY = new Area(150, 16, 100, 12);
    static final Area CHEST = new Area(256, 11, 200, 20);
    static final Area BIND = new Area(410, 11, 46, 20);
    /** Where the wright stands. */
    static final Area STAGE = new Area(106, 64, 136, 95);
    static final Area NAME = new Area(244, 76, 92, 17);
    static final Area PANEL = new Area(344, 34, 112, 162);
    /** The bag with the port's own places, and the window for adding wrights, both in place of the wright. */
    static final Area BAG = new Area(18, 34, 320, 154);
    private static final Area STATE = new Area(244, 94, 92, 10);
    private static final Area TAKE = new Area(244, 105, 92, 20);
    /** Over the plate of the chassis, where nothing else is. */
    private static final int MODULES_X = 24;
    private static final int MODULES_Y = 75;
    /** Beside the fabricator's plate. */
    private static final Area STAYS = new Area(24, 168, 86, 16);
    private static final Area WORK = new Area(24, 144, 90, 16);
    private static final Area HELP = new Area(24, 244, 310, 9);
    static final Area MESSAGE = new Area(20, 242, 318, 18);
    private static final int BAYS_Y = 204;
    static final int AMBER = 0xFFFFC83D;
    /** How wide each of the four tools beside the wright is. */
    private static final int TOOL = 20;

    /** @param name what the player calls it, or empty, @param modules the places for modules the player sees on it */
    record Wright(UUID id, String name, Loadout parts, WrightStatus status, @Nullable Trip trip, List<WrightModuleRow.Place> modules) {
        /** Why nothing on it can be changed now, or null. */
        @Nullable
        Component away() {
            return trip != null ? text("at_assembler") : status.out() ? Component.translatable("message.wrights.wright_away") : null;
        }

        Component title() {
            return name.isBlank() ? Component.translatable(WrightTier.nameKey(parts.chassis())) : Component.literal(name);
        }

        /** Its name with the number of its tier. */
        Component labelled() {
            return WrightTier.numbered(title(), parts.chassis());
        }
    }

    /** Its stay at the Advanced Assembler. @param target the tier it becomes, or 0 when that is done, @param progress 0 to 1 while it is worked on */
    record Trip(int target, Stage stage, float progress) {
    }

    /**
     * @param bays how many the port has now
     * @param energy 0 to 1
     * @param mine whether the player may link its chest
     * @param chest how the bound chest is
     * @param store which storage it uses, or null for the port a player carries
     * @param area its reach is shown in the world
     * @param controller the player has one in a hand or on the hotbar
     * @param storage chest sorting is on, so its chests have a page
     * @param storageLock what must be done before that page opens, or null
     * @param ores it stands in the world, so there is a map of the ores round it
     * @param notice something the server just said, or null
     * @param upgrade what a wright's next job is
     */
    record Port(List<Wright> wrights, int bays, float energy, boolean mine, PortChestLine chest, @Nullable Look store, boolean area, boolean controller, boolean storage, @Nullable Component storageLock, boolean ores, @Nullable Component notice,
            Predicate<ResearchNode> done, Function<Wright, PortView> upgrade, AddWrights.Stock stock) {
        int room() {
            return Math.max(0, bays - taken());
        }

        /** How many bays are in use. One that is at the assembler keeps its own. */
        int taken() {
            return wrights.size();
        }
    }

    enum Tool {
        /** Shows how far the wrights reach. */
        AREA,
        /** Picks the supply chest. */
        LINK,
        /** Lights the chest up in the world. */
        FIND,
        /** Opens the page of the port's tagged chests. */
        STORAGE,
        /** Opens the map of the ores round the port. */
        ORES,
        /** Types a new name for the picked wright. */
        NAME,
        /** Opens or shuts the bag. */
        BAG
    }

    interface Does {
        void take(List<UUID> wrights);

        void send(UUID wright);

        /** Calls it back from the assembler. */
        void recall(UUID wright);

        /** Puts that in the place of the wright. Without one it takes out what is there, or puts in what the player carries. */
        void module(UUID wright, ModuleSlot slot, @Nullable ModulePick.Have one);

        /** Whether something that belongs in that place is on the cursor. */
        default boolean holds(ModuleSlot slot) {
            return false;
        }

        /** Says whether that wright always comes home to this port. */
        default void stay(UUID wright, boolean stays) {
        }

        /** Says which kinds of job that wright takes. None is any. */
        default void work(UUID wright, java.util.Set<com.wrights.crew.JobType> kinds) {
        }

        /** Puts the wright on the cursor into the port. False when there is none. */
        boolean putHeld();

        void add(int count, boolean order);

        /** The wrights the player can put in, or null until they are known. */
        @Nullable
        default WrightPick.Stock wrights() {
            return null;
        }

        /** Puts one of those into the port. */
        default void put(WrightPick.Have one) {
        }

        /** Shows that project on the map. */
        void research(ResearchNode node);

        default Component name(ResearchNode node) {
            return Research.name(node);
        }

        /** Says that the wright is out. */
        void away();

        void run(Tool tool);

        /** The port shall use that place, or leave it alone. */
        default void store(Place place, boolean on) {
        }

        /** Opens the page where the player says who goes on that kind of job. */
        default void who(JobType kind) {
        }

        /** Lists the wells of the open bag. */
        default void bag(MenuParts parts) {
        }
    }

    /** A job that waits because of what the wrights here are set to, or null. */
    @Nullable
    private WorkHint hint;

    void hint(@Nullable WorkHint hint) {
        this.hint = hint;
    }

    HangarView(Does does) {
        super(does);
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("screen.wrights.port_" + key, values);
    }

    static Component part(PartSlot slot) {
        return text("part_" + slot.name().toLowerCase(java.util.Locale.ROOT));
    }

    static Area bay(int i) {
        return new Area(24 + i * 31, BAYS_Y, 28, 36);
    }

    /** Right click or Shift+click: takes the wright in that bay out. */
    boolean second(double x, double y) {
        if (adding.isOpen() || choosing.isOpen() || picking.isOpen()) {
            return false;
        }
        for (int i = 0; i < Math.min(drawn.size(), Swarm.HANGAR_SLOTS); i++) {
            if (bay(i).has(x, y)) {
                if (drawn.get(i).status().out()) {
                    does.away();
                } else {
                    take(List.of(drawn.get(i).id()));
                }
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ what there is

    void parts(MenuParts parts, Port port) {
        Wright wright = follow(port.wrights());

        top(parts, port);
        if (adding.isOpen()) {
            adding.parts(parts, BAG.x() + 10, BAG.y() + 8, port.stock(), port.room());
        } else if (choosing.isOpen()) {
            choosing.parts(parts, BAG.x() + 10, BAG.y() + 8, does.wrights(), port.stock(), port.room(), does::put, this::several);
        } else if (picking.isOpen() && wright != null) {
            picking.parts(parts, BAG.x() + 10, BAG.y() + 8, wright, does);
        } else if (storing && port.store() != null) {
            parts.panel(BAG, HoloStyle.CYAN);
            PortStoreView.parts(parts, BAG, port.store(), port.mine(), does::store);
            parts.button("store_shut", new Area(BAG.x() + BAG.w() - 26, BAG.y() + 5, 20, 20), Component.literal("x"), false, this::back);
        } else if (working && wright != null) {
            parts.panel(BAG, HoloStyle.CYAN);
            WorkPick.parts(parts, BAG, wright, does::work);
            parts.button("work_shut", new Area(BAG.x() + BAG.w() - 26, BAG.y() + 5, 20, 20), Component.literal("x"), false, this::back);
        } else if (bag) {
            parts.panel(BAG, HoloStyle.CYAN);
            parts.text(new Area(BAG.x() + 10, BAG.y() + 8, 200, 10), text("bag"), 1.25F, HoloStyle.TEXT);
            does.bag(parts);
            parts.button("bag", new Area(BAG.x() + BAG.w() - 26, BAG.y() + 5, 20, 20), Component.literal("x"), false, this::back);
        } else {
            side(parts, port, wright);
            if (wright == null) {
                empty(parts, port);
            } else {
                wright(parts, wright, port.upgrade().apply(wright));
            }
        }
        bays(parts, port);
        if (wright == null) {
            parts.panel(PANEL, HoloStyle.INNER_EDGE);
            parts.wrapped(new Area(PANEL.x() + 8, PANEL.y() + 12, PANEL.w() - 16, 90), text("empty_panel"), 1F, HoloStyle.MUTED);
        } else if (wright.trip() != null) {
            trip(parts, wright, wright.trip());
        } else {
            upgrade(parts, wright, port.upgrade().apply(wright));
        }
        if (port.notice() != null) {
            MessageBox.add(parts, MESSAGE, port.notice(), AMBER);
        } else if (hint != null && port.mine() && drawn.stream().anyMatch(one -> one.id().equals(hint.wright())) && (hint.who() || !CrewState.takes(hint.wright(), hint.kind()))) {
            WorkHint about = hint;
            MessageBox.add(parts, MESSAGE, Component.literal(StorageTool.WAIT_MARK + " ").append(text(about.who() ? "hint_who" : "hint_work", CrewWrights.name(about.kind()))), AMBER)
                    .click(() -> {
                        if (about.who()) {
                            does.who(about.kind());
                        } else {
                            work(about.wright());
                        }
                    }).tip(text(about.who() ? "hint_who_tip" : "hint_work_tip"));
        }
    }

    /** The panel of a wright that is at the assembler. */
    private void trip(MenuParts parts, Wright wright, Trip trip) {
        int x = PANEL.x();
        int w = PANEL.w();
        parts.panel(PANEL, HoloStyle.CYAN);
        parts.centered(new Area(x + 6, 40, w - 12, 10), text(trip.target() > 0 ? "upgrade_title" : "built"), 1F, HoloStyle.LIGHT_CYAN);
        name(parts, trip.target() > 0 ? trip.target() : wright.parts().chassis());
        if (trip.stage() == Stage.WORKING) {
            parts.centered(new Area(x + 6, 90, w - 12, 16), Component.literal(Math.round(trip.progress() * 100) + "%"), 2F, HoloStyle.TEXT);
            parts.add("bar", new Area(x + 10, 112, w - 20, 7), (draw, at, hover) -> draw.bar(at.x(), at.y(), at.w(), at.h(), 14, trip.progress(), HoloStyle.CYAN));
        }
        parts.wrapped(new Area(x + 8, 130, w - 16, 60), text("stage_" + trip.stage().name().toLowerCase(java.util.Locale.ROOT)), 1F, HoloStyle.MUTED);
        parts.button("recall", new Area(x, 204, w, 34), text("recall"), false, () -> moves(() -> does.recall(wright.id()))).tip(text("recall_tip"))
                .lock(trip.stage().recallable() ? null : Component.translatable("message.wrights.recall_too_late"));
    }

    private void top(MenuParts parts, Port port) {
        int low = port.energy() < 0.15F ? MenuParts.BAD : HoloStyle.LIGHT_CYAN;
        right(parts, ENERGY, text("energy", Math.round(port.energy() * 100)), low).tip(text("energy_tip"));
        if (port.store() != null && !port.store().choice().chest()) {
            PortStoreView.line(parts, CHEST, port.store(), this::store);
            return;
        }
        PortChestLine chest = port.chest();
        chest.parts(parts, chest.bind() ? new Area(CHEST.x(), CHEST.y(), CHEST.w() - BIND.w() - 6, CHEST.h()) : CHEST, true, true, () -> does.run(Tool.FIND));
        if (chest.bind()) {
            parts.button("bind", BIND, text("chest_bind"), false, () -> does.run(Tool.LINK)).tip(text("link_tip")).lock(unlinkable(port));
        }
    }

    /** Why the player cannot bind a chest now, or null. */
    @Nullable
    static Component unlinkable(Port port) {
        return !port.mine() ? text("not_yours") : !port.controller() ? Component.translatable("screen.wrights.port_chest_need_controller") : null;
    }

    static MenuParts.Part right(MenuParts parts, Area area, Component text, int color) {
        return parts.add("text", area, (draw, at, hover) -> {
            float wide = Math.min(at.w(), draw.font.width(text));
            draw.text(text, at.x() + at.w() - wide, at.y() + 2, wide, 1F, hover ? HoloStyle.TEXT : color);
        });
    }

    /** Beside the wright: its name, what it does, and what can be done with it and with the port. */
    private void side(MenuParts parts, Port port, @Nullable Wright wright) {
        if (wright != null) {
            Component away = wright.away();
            if (!naming) {
                parts.add("name", NAME, (draw, at, hover) -> {
                    int color = Ages.color(Math.max(1, wright.parts().chassis()));
                    draw.name(wright.labelled().getString(), at, 1.25F, true, hover ? HoloStyle.TEXT : color);
                    if (hover) {
                        draw.rect(at.x() + 4, at.y() + at.h() - 1, at.w() - 8, 1, HoloStyle.CYAN);
                    }
                }).click(() -> does.run(Tool.NAME)).tip(text("name_tip")).lock(away);
            }
            parts.centered(STATE, wright.status().text(), 1F, wright.status().color());
            List<UUID> taken = toTake(wright);
            parts.button("take", TAKE, marked.isEmpty() ? text("take") : text("take_marked", taken.size()), false, () -> take(taken))
                    .tip(text("take_tip")).lock(marked.isEmpty() ? away : null);
            if (!wright.modules().isEmpty()) {
                parts.text(new Area(MODULES_X, MODULES_Y - 10, 78, 9), text("modules"), 0.9F, HoloStyle.MUTED);
                WrightModuleRow.parts(parts, MODULES_X, MODULES_Y, wright, away, does, picking);
            }
        }
        if (wright != null) {
            boolean stays = CrewState.stays(wright.id());
            parts.toggle("stays", STAYS, text("stays"), stays, () -> does.stay(wright.id(), !stays)).tip(text("stays_tip"));
            WorkPick.button(parts, WORK, wright, this::work);
        }
        tool(parts, 244, 127, TOOL, "area", port.area(), () -> does.run(Tool.AREA), REACH).tip(text("area_tip"));
        tool(parts, 268, 127, TOOL, "link", false, () -> does.run(Tool.LINK), (draw, at) -> draw.item(new ItemStack(Items.CHEST), at.x() + at.w() / 2F, at.y() + at.h() / 2F, 14))
                .tip(text("link_tip")).lock(unlinkable(port));
        if (port.store() != null) {
            PortStoreView.tool(parts, 292, 127, TOOL, port.store(), this::store);
        }
        List<UUID> home = atHome();
        boolean all = !home.isEmpty() && marked.containsAll(home);
        tool(parts, 316, 127, TOOL, "mark_all", all, () -> markAll(!all), TICK).tip(text("mark_all_tip"))
                .lock(home.isEmpty() ? text("mark_none") : null);
        parts.button("bag", new Area(244, 149, 92, 20), text("bag"), false, () -> {
            does.run(Tool.BAG);
            showBag(true);
        }).tip(text("bag_tip"));
        if (port.storage()) {
            parts.button("storage", new Area(244, 171, port.ores() ? 45 : 92, 20), text("storage"), false, () -> does.run(Tool.STORAGE))
                    .tip(Component.translatable("screen.wrights.help_storage")).lock(port.storageLock());
        }
        if (port.ores()) {
            parts.button("ores", new Area(292, 171, 44, 20), text("ores"), false, () -> does.run(Tool.ORES)).tip(text("ores_tip"))
                    .lock(port.done().test(ResearchNode.SURVEY) ? null : Component.translatable("message.wrights.research_needed", does.name(ResearchNode.SURVEY)));
        }
    }

    interface Sign {
        void paint(HoloDraw draw, Area at);
    }

    static final Sign TICK = (draw, at) -> draw.tick(at.x() + at.w() / 2F - 4, at.y() + at.h() / 2F - 3, HoloStyle.TEXT);
    static final Sign REACH = (draw, at) -> {
        float x = at.x() + at.w() / 2F;
        float y = at.y() + at.h() / 2F;
        draw.ellipse(x, y, 9, 6, 1, true, HoloStyle.CYAN);
        draw.rect(x - 2, y - 2, 4, 4, HoloStyle.TEXT);
    };

    static MenuParts.Part tool(MenuParts parts, int x, int y, String id, boolean on, Runnable click, Sign sign) {
        return tool(parts, x, y, 28, id, on, click, sign);
    }

    static MenuParts.Part tool(MenuParts parts, int x, int y, int wide, String id, boolean on, Runnable click, Sign sign) {
        MenuParts.Part[] self = new MenuParts.Part[1];
        self[0] = parts.add(id, new Area(x, y, wide, 20), (draw, at, hover) -> {
            boolean locked = self[0].locked();
            draw.button(at.x(), at.y(), at.w(), at.h(), on && !locked, hover && !locked);
            sign.paint(draw, at);
            if (locked) {
                MenuParts.overItems(draw, () -> {
                    draw.rect(at.x() + 2, at.y() + 2, at.w() - 4, at.h() - 4, 0xA00A0C14);
                    draw.lock(at.x() + at.w() - 10, at.y() + 9);
                });
            }
        }).click(click);
        return self[0];
    }

    // ------------------------------------------------------------------ the wright

    private void empty(MenuParts parts, Port port) {
        parts.add("ghost", STAGE, (draw, at, hover) -> WrightPicture.ghost(draw, Loadout.SCOUT, at.x() + at.w() / 2F, at.y() + 40, 110, 0x5022E0F2));
        parts.centered(new Area(60, 46, 228, 14), text("empty"), 1.5F, HoloStyle.TEXT);
        parts.centered(new Area(60, 162, 170, 10), port.stock().bag() > 0 ? text("empty_bag", port.stock().bag()) : text("empty_how"), 1F, HoloStyle.LIGHT_CYAN);
        parts.bright("add", new Area(344, 204, 112, 34), text("add"), this::add).lock(port.room() > 0 ? null : text("full"));
    }

    private static Area plate(PartSlot slot) {
        return switch (slot) {
            case CHASSIS -> new Area(24, 98, 78, 26);
            case CORE -> new Area(122, 36, 104, 26);
            case ROTOR -> new Area(240, 36, 96, 26);
            case FABRICATOR -> new Area(118, 162, 112, 26);
        };
    }

    private static Area card(PartSlot slot) {
        return switch (slot) {
            case CHASSIS -> new Area(24, 78, 150, 72);
            case CORE -> new Area(99, 36, 150, 72);
            case ROTOR -> new Area(186, 36, 150, 72);
            case FABRICATOR -> new Area(99, 116, 150, 72);
        };
    }

    /** From the plate to the part of the wright it is about. */
    private static float[] line(PartSlot slot) {
        return switch (slot) {
            case CHASSIS -> new float[] {102, 111, 148, 111};
            case CORE -> new float[] {174, 62, 174, 92};
            case ROTOR -> new float[] {258, 62, 230, 92};
            case FABRICATOR -> new float[] {174, 162, 174, 128};
        };
    }

    static Component number(PartSlot slot, Loadout parts, PortView.Stats stats) {
        if (parts.tier(slot) < WrightTier.SCOUT) {
            return text("part_missing");
        }
        return switch (slot) {
            case CHASSIS -> WrightTier.called(parts.chassis());
            case CORE -> text("number_core", stats.energy());
            case ROTOR -> text("number_rotor", stats.speed());
            case FABRICATOR -> text(stats.work() == 1 ? "number_fabricator_one" : "number_fabricator", stats.work());
        };
    }

    /** What that part gives in the next tier. */
    static Component next(PartSlot slot, PortView view) {
        return view.next() == null ? text("card_top") : text("card_next", Component.translatable(WrightTier.nameKey(view.target())),
                number(slot, new Loadout(view.target(), view.target(), view.target(), view.target()), view.next()));
    }

    private void wright(MenuParts parts, Wright wright, PortView view) {
        boolean out = wright.status().out();
        if (wright.trip() != null) {
            int target = wright.trip().target();
            stage(parts, wright.parts(), true);
            parts.centered(new Area(30, 44, 206, 16), text("away_title"), 1.75F, HoloStyle.TEXT);
            Component tier = WrightTier.called(wright.parts().chassis());
            parts.centered(new Area(30, 160, 206, 10), target > 0 ? text("becomes", tier, WrightTier.called(target)) : text("is_now", tier), 1F, HoloStyle.LIGHT_CYAN);
            parts.centered(new Area(30, 172, 206, 10), text("flies_home"), 1F, HoloStyle.MUTED);
            card = null;
            return;
        }
        stage(parts, wright.parts(), out);
        plates(parts, wright, view);
    }

    private static void stage(MenuParts parts, Loadout shown, boolean out) {
        parts.add("wright", STAGE, (draw, at, hover) -> {
            float x = at.x() + at.w() / 2F;
            float y = at.y() + at.h() / 2F;
            for (int i = 1; i <= 8; i++) {
                draw.band(x, y + 8, 9 * i, 5.5F * i, 0, 0, HoloDraw.alpha(HoloStyle.CYAN, out ? 0.02F : 0.045F));
            }
            Draw.flush(draw.graphics);
            if (out) {
                WrightPicture.ghost(draw, shown, x, y, 110, 0x7022E0F2);
            } else {
                WrightPicture.live(draw, shown, x, y, 110);
            }
        });
    }

    private void plates(MenuParts parts, Wright wright, PortView view) {
        for (PartSlot slot : PartSlot.values()) {
            float[] line = line(slot);
            parts.add("line", STAGE, (draw, at, hover) -> MenuParts.overItems(draw, () -> {
                draw.line(line[0], line[1], line[2], line[3], 1, HoloStyle.CYAN);
                draw.rect(line[2] - 1.5F, line[3] - 1.5F, 3, 3, HoloStyle.CYAN);
            }));
            Component name = slot == PartSlot.ROTOR ? wright.parts().rotors() < Loadout.ROTORS && wright.parts().rotor() > 0
                    ? text("rotors_some", wright.parts().rotors()) : text("rotors_all") : part(slot);
            Component number = number(slot, wright.parts(), view.now());
            boolean lacks = wright.parts().tier(slot) < WrightTier.SCOUT;
            parts.add("plate_" + slot.name(), plate(slot), (draw, at, hover) -> {
                draw.framed(at.x(), at.y(), at.w(), at.h(), 3, HoloStyle.PANEL_TOP, HoloStyle.PANEL_SOLID, hover ? HoloStyle.LIGHT_CYAN : lacks ? AMBER : 0xFF17606C);
                draw.centered(name, at.x() + at.w() / 2F, at.y() + 4, at.w() - 8, 1F, HoloStyle.TEXT);
                draw.centered(number, at.x() + at.w() / 2F, at.y() + 15, at.w() - 8, 1F, lacks ? AMBER : HoloStyle.LIGHT_CYAN);
            }).click(() -> card = slot).tip(text("plate_tip"));
        }
        if (card != null) {
            card(parts, wright, view, card);
        }
    }

    /** What the part does, its number now, and the number of the next tier. */
    private void card(MenuParts parts, Wright wright, PortView view, PartSlot slot) {
        Component number = number(slot, wright.parts(), view.now());
        Component next = next(slot, view);
        parts.add("card", card(slot), (draw, at, hover) -> {
            Draw.flush(draw.graphics);
            Draw.push(draw.graphics);
            Draw.move(draw.graphics, 0F, 0F, WrightPicture.OVER);
            draw.framed(at.x(), at.y(), at.w(), at.h(), 3, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
            Draw.flush(draw.graphics);
            draw.text(part(slot), at.x() + 8, at.y() + 7, at.w() - 16, 1.25F, HoloStyle.TEXT);
            int y = at.y() + 21;
            for (var line : draw.font.split(text("about_" + slot.name().toLowerCase(java.util.Locale.ROOT)), at.w() - 16)) {
                draw.line(line, at.x() + 8, y, 1F, HoloStyle.MUTED);
                y += 10;
            }
            draw.text(text("card_now", number), at.x() + 8, at.y() + 48, at.w() - 16, 1F, HoloStyle.LIGHT_CYAN);
            draw.text(next, at.x() + 8, at.y() + 59, at.w() - 16, 1F, MenuParts.GOOD);
            Draw.flush(draw.graphics);
            Draw.pop(draw.graphics);
        }).onTop().click(() -> card = null);
    }

    // ------------------------------------------------------------------ the bays

    static void markBox(HoloDraw draw, Area at, boolean on) {
        MenuParts.overItems(draw, () -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 1, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, on ? HoloStyle.CYAN : HoloStyle.EDGE);
            Draw.flush(draw.graphics);
            if (on) {
                draw.tick(at.x() + 1, at.y() + 2, HoloStyle.LIGHT_CYAN);
            }
        });
    }

    /** The project that lets a port have that bay, or null when no upgrade reaches it. */
    @Nullable
    static ResearchNode opens(int bay) {
        for (int level = 1; level <= PortUpgrades.LEVELS; level++) {
            if (PortUpgrades.bays(PortUpgrades.limit(level)) > bay) {
                return PortUpgrades.Kind.BAYS.node(level);
            }
        }
        return null;
    }

    private void bays(MenuParts parts, Port port) {
        parts.text(new Area(24, 193, 120, 9), text("wrights"), 1F, HoloStyle.MUTED);
        parts.text(new Area(72, 193, 160, 9), text("bays_count", port.taken(), port.bays()), 1F, port.room() == 0 ? AMBER : HoloStyle.MUTED);
        parts.text(HELP, text("hint"), 1F, HoloStyle.MUTED);
        for (int i = 0; i < Swarm.HANGAR_SLOTS; i++) {
            int place = i;
            Area area = bay(i);
            if (i < drawn.size()) {
                Wright wright = drawn.get(i);
                boolean picked = i == bay;
                boolean out = wright.status().out();
                parts.add("bay_" + i, area, (draw, at, hover) -> {
                    draw.button(at.x(), at.y(), at.w(), at.h(), picked, hover);
                    draw.item(WrightPicture.item(wright.parts()), at.x() + at.w() / 2F, at.y() + 17, 22);
                    MenuParts.overItems(draw, () -> {
                        if (out) {
                            draw.rect(at.x() + 2, at.y() + 4, at.w() - 4, at.h() - 8, 0x900A0C14);
                        }
                        draw.rect(at.x() + 6, at.y() + at.h() - 6, at.w() - 12, 2, wright.status().color());
                    });
                }).click(() -> {
                    shown = wright.id();
                    bay = place;
                    card = null;
                    naming = false;
                }).tip(wright.labelled().copy().append("\n").append(wright.status().text()).append("\n").append(text("bay_tip")));
                if (!out) {
                    boolean on = marked.contains(wright.id());
                    parts.add("mark_" + i, new Area(area.x() + 2, area.y() + 2, 9, 9), (draw, at, hover) -> {
                        if (on || hover) {
                            markBox(draw, at, on);
                        }
                    }).onTop().click(() -> {
                        if (!marked.remove(wright.id())) {
                            marked.add(wright.id());
                        }
                    }).tip(text("mark_tip"));
                }
            } else if (i < port.bays()) {
                parts.add("bay_" + i, area, (draw, at, hover) -> {
                    draw.box(at.x(), at.y(), at.w(), at.h(), 3, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM);
                    int color = hover ? HoloStyle.TEXT : HoloStyle.CYAN;
                    draw.dashes(at.x() + 3, at.y(), at.x() + at.w() - 3, at.y(), 1, 3, 0, color);
                    draw.dashes(at.x() + 3, at.y() + at.h(), at.x() + at.w() - 3, at.y() + at.h(), 1, 3, 0, color);
                    draw.dashes(at.x(), at.y() + 3, at.x(), at.y() + at.h() - 3, 1, 3, 0, color);
                    draw.dashes(at.x() + at.w(), at.y() + 3, at.x() + at.w(), at.y() + at.h() - 3, 1, 3, 0, color);
                    draw.rect(at.x() + at.w() / 2F - 3, at.y() + at.h() / 2F - 0.5F, 6, 1, color);
                    draw.rect(at.x() + at.w() / 2F - 0.5F, at.y() + at.h() / 2F - 3, 1, 6, color);
                }).click(this::add).tip(text("free_tip"));
            } else {
                ResearchNode node = opens(i);
                boolean research = node != null && !port.done().test(node);
                parts.add("bay_" + i, area, (draw, at, hover) -> {
                    draw.framed(at.x(), at.y(), at.w(), at.h(), 3, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, hover ? HoloStyle.EDGE : HoloStyle.INNER_EDGE);
                    draw.lock(at.x() + at.w() / 2F - 3.5F, at.y() + at.h() / 2F - 4);
                }).click(node == null ? null : research ? () -> does.research(node) : () -> {
                    if (!bag) {
                        does.run(Tool.BAG);
                        adding.close();
                        showBag(true);
                    }
                }).tip(node == null ? text("bay_never") : research ? text("bay_research", does.name(node)) : text("bay_upgrade"));
            }
        }
    }

    // ------------------------------------------------------------------ the upgrade

    private void upgrade(MenuParts parts, Wright wright, PortView view) {
        int x = PANEL.x();
        int w = PANEL.w();
        int edge = switch (view.kind()) {
            case TOP, READY, MAKES -> 0xFF17606C;
            case MISSING, REFUSED -> 0xFF9A3B45;
            case NOT_RESEARCHED -> AMBER;
            default -> HoloStyle.EDGE;
        };
        parts.panel(PANEL, edge);
        if (view.kind() == Kind.TOP) {
            parts.centered(new Area(x + 6, 40, w - 12, 10), text("top"), 1F, MenuParts.GOOD);
            name(parts, wright.parts().chassis());
            stat(parts, 78, "speed", view.now().speed(), null);
            stat(parts, 89, "work", Integer.toString(view.now().work()), null);
            parts.wrapped(new Area(x + 8, 110, w - 16, 60), text("top_about"), 1F, HoloStyle.MUTED);
            return;
        }
        parts.centered(new Area(x + 6, 40, w - 12, 10), text(view.whole() ? "upgrade_title" : "make_whole"), 1F, HoloStyle.LIGHT_CYAN);
        name(parts, view.target());
        stat(parts, 72, "speed", view.now().speed(), view.next().speed());
        stat(parts, 83, "work", Integer.toString(view.now().work()), Integer.toString(view.next().work()));
        boolean hand = view.kind() == Kind.BY_HAND || view.kind() == Kind.NEEDS_ASSEMBLER;
        parts.text(new Area(x + 8, 97, w - 16, 9), text(view.kind() == Kind.NOT_RESEARCHED ? "research" : hand ? "you_need" : "in_assembler"), 1F, HoloStyle.MUTED);
        for (int i = 0; i < view.rows().size(); i++) {
            row(parts, new Area(x + 6, 108 + i * 18, w - 12, 16), view, view.rows().get(i));
        }
        Component foot = foot(view);
        parts.centered(new Area(x + 5, 183, w - 10, 10), foot, 1F, footColor(view)).tip(foot);
        buttons(parts, wright, view);
    }

    /** Where the upgrade stands, in a few words. */
    static Component foot(PortView view) {
        return switch (view.kind()) {
            case READY -> text("parts_ready");
            case MAKES -> text("parts_made");
            case MISSING -> text("parts_missing");
            case NOT_RESEARCHED -> Component.translatable("message.wrights.upgrade_not_researched");
            case BY_HAND -> text("by_hand");
            case NEEDS_ASSEMBLER -> view.research() == null ? Component.translatable("message.wrights.upgrade_no_assembler") : text("needs_assembler");
            case REFUSED -> Component.translatable(view.refusal().key());
            case TOP -> text("top");
            default -> Component.translatable("screen.wrights.upgrade_checking");
        };
    }

    static int footColor(PortView view) {
        return switch (view.kind()) {
            case READY, TOP -> MenuParts.GOOD;
            case MISSING, REFUSED -> MenuParts.BAD;
            case NOT_RESEARCHED, NEEDS_ASSEMBLER -> AMBER;
            default -> HoloStyle.LIGHT_CYAN;
        };
    }

    /** The button that sends it, when the player knows what the upgrade needs and has an assembler. */
    static void send(MenuParts parts, Area area, Wright wright, PortView view, Runnable send) {
        Component away = wright.away();
        switch (view.kind()) {
            case READY -> parts.bright("send", area, text("send"), send).tip(text("send_tip")).lock(away);
            case MAKES -> parts.bright("send", area, text("send"), send).tip(text("made_tip")).lock(away);
            case CHECKING -> parts.button("send", area, text("send"), false, send).lock(away != null ? away : Component.translatable("screen.wrights.upgrade_checking"));
            case MISSING -> parts.button("send", area, text(view.canOrder() ? "order" : "send_wait"), false, send)
                    .tip(view.canOrder() ? text("order_tip") : Component.translatable("screen.wrights.upgrade_waits")).lock(away);
            default -> parts.button("send", area, text("try"), false, send).tip(Component.translatable(view.refusal().key())).lock(away);
        }
    }

    private static void name(MenuParts parts, int tier) {
        parts.add("text", new Area(PANEL.x() + 6, 51, PANEL.w() - 12, 17), (draw, at, hover) -> draw.centered(
                Component.literal(WrightTier.called(tier).getString().toUpperCase(java.util.Locale.ROOT)),
                at.x() + at.w() / 2F, at.y() + 1, at.w(), 2F, Ages.color(Math.max(1, tier))));
    }

    private static void stat(MenuParts parts, int y, String key, String now, @Nullable String next) {
        parts.add("text", new Area(PANEL.x() + 8, y, PANEL.w() - 16, 9), (draw, at, hover) -> {
            draw.text(text(key), at.x(), at.y(), 40, 1F, HoloStyle.MUTED);
            float x = at.x() + at.w();
            if (next != null) {
                x -= draw.font.width(next);
                draw.text(Component.literal(next), x, at.y(), 50, 1F, MenuParts.GOOD);
                x -= 9;
                draw.text(Component.literal(">"), x + 1, at.y(), 9, 1F, HoloStyle.CYAN);
            }
            x -= draw.font.width(now) + (next == null ? 0 : 1);
            draw.text(Component.literal(now), x, at.y(), 50, 1F, HoloStyle.TEXT);
        }).tip(text(key + "_tip"));
    }

    private static void row(MenuParts parts, Area area, PortView view, Row row) {
        boolean research = view.kind() == Kind.NOT_RESEARCHED;
        boolean plain = view.kind() == Kind.BY_HAND || view.kind() == Kind.NEEDS_ASSEMBLER || view.kind() == Kind.CHECKING;
        boolean good = research ? row.researched() : row.ready();
        int color = plain ? 0xFF17606C : good ? 0xFF2F7A4B : research || row.covered() ? AMBER : 0xFF9A3B45;
        int light = plain ? HoloStyle.LIGHT_CYAN : good ? MenuParts.GOOD : research || row.covered() ? AMBER : MenuParts.BAD;
        MenuParts.Part part = parts.add("row", area, (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 3, HoloStyle.PANEL_TOP, HoloStyle.PANEL_SOLID, color);
            draw.item(new ItemStack(row.part().item(view.target())), at.x() + 11, at.y() + 8, 14);
            draw.text(row.need() > 1 ? text("row_many", part(row.part()), row.need()) : part(row.part()), at.x() + 21, at.y() + 4, at.w() - 44, 1F, HoloStyle.TEXT);
            if (plain) {
                return;
            }
            if (good) {
                draw.tick(at.x() + at.w() - 13, at.y() + 5, light);
            } else if (research) {
                draw.lock(at.x() + at.w() - 13, at.y() + 4);
            } else {
                Component count = Component.literal(row.count());
                draw.text(count, at.x() + at.w() - 5 - draw.font.width(count), at.y() + 4, 24, 1F, light);
            }
        });
        if (row.ordered() > 0 || row.made() > 0) {
            Component made = text("row_made", row.made());
            Component ordered = text("row_ordered", row.ordered());
            part.tip(row.made() == 0 ? ordered : row.ordered() == 0 ? made : made.copy().append("\n").append(ordered));
        }
    }

    private void buttons(MenuParts parts, Wright wright, PortView view) {
        int x = PANEL.x();
        int w = PANEL.w();
        Component away = wright.away();
        Runnable send = () -> moves(() -> does.send(wright.id()));
        ResearchNode node = view.research();
        if (node != null || view.kind() == Kind.BY_HAND || view.kind() == Kind.NEEDS_ASSEMBLER) {
            boolean along = view.kind() == Kind.BY_HAND;
            int y = 200;
            if (along) {
                parts.bright("along", new Area(x, y, w, 21), text("along"), () -> take(List.of(wright.id()))).tip(text("along_tip")).lock(away);
                y += 24;
            }
            parts.button("send", new Area(x, y, w, 20), text("send"), false, send)
                    .lock(node != null ? Component.translatable("message.wrights.research_needed", does.name(node)) : Component.translatable("message.wrights.upgrade_no_assembler"));
            y += 23;
            if (node != null) {
                boolean assembler = node == ResearchNode.ADVANCED_ASSEMBLER;
                Component label = assembler ? text("opens_in", Component.translatable(Ages.nameKey(node.age()))) : text("open_research");
                parts.add("research", new Area(x, y, w, along ? 13 : 20), (draw, at, hover) -> {
                    if (!along) {
                        draw.button(at.x(), at.y(), at.w(), at.h(), false, hover);
                    }
                    draw.centered(label, at.x() + at.w() / 2F, at.y() + at.h() / 2F - 4, at.w() - 6, 1F, hover ? HoloStyle.TEXT : assembler ? Ages.color(node.age()) : HoloStyle.LIGHT_CYAN);
                }).click(() -> does.research(node)).tip(text("research_tip", does.name(node)));
            }
            return;
        }
        send(parts, new Area(x, 204, w, 34), wright, view, send);
    }
}
