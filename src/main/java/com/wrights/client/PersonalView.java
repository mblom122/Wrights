package com.wrights.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import com.wrights.client.HangarView.Does;
import com.wrights.client.HangarView.Port;
import com.wrights.client.HangarView.Tool;
import com.wrights.client.HangarView.Trip;
import com.wrights.client.HangarView.Wright;
import com.wrights.client.PortView.Kind;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.drone.AssemblyTransfers.Stage;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.platform.client.Draw;
import com.wrights.research.Ages;
import com.wrights.research.ResearchNode;

/**
 * The Personal Wrightport: the player with their wrights on platforms around them, as {@link RingLayout} places them, and what the
 * picked one can do above. There is no window; the world lies dimmed behind.
 */
final class PersonalView extends PortPicks {
    static final Area NAME = new Area(104, 14, 130, 17);
    /** The bag with the port's own places, a drawer from below. */
    static final Area BAG = new Area(80, 112, 320, 156);
    /** Over everything else, where nothing is. */
    static final Area MESSAGE = new Area(12, 0, 456, 10);
    private static final Area STATE = new Area(236, 20, 106, 10);
    /** Under the picture of the wright, where its state goes when its modules take that place. */
    private static final Area UNDER = new Area(16, 62, 84, 10);
    /** The corner in front at the right is free of platforms too. */
    private static final Area WORK = new Area(378, 223, 90, 18);
    private static final Area SIDE = new Area(352, 14, 108, 56);
    private static final int FOOT_Y = 247;
    private static final long GLIDE = 200;
    private static final long DOUBLE_CLICK = 300;
    /** The drawer lies over the player and the wrights, but under the items in it. */
    private static final float DRAWER = 120F;

    /** Where a platform is on its way from and to. */
    private static final class Spot {
        private RingLayout.Place from;
        private RingLayout.Place to;
        private RingLayout.Place at;
        private long start;

        Spot(RingLayout.Place place) {
            from = to = at = place;
        }

        void go(RingLayout.Place goal, long now) {
            if (!goal.equals(to)) {
                from = at;
                to = goal;
                start = now;
            }
            double t = Math.clamp((now - start) / (double) GLIDE, 0D, 1D);
            double ease = 1 - (1 - t) * (1 - t);
            at = t >= 1 ? to : new RingLayout.Place(between(from.x(), to.x(), ease), between(from.y(), to.y(), ease), between(from.size(), to.size(), ease),
                    between(from.tall(), to.tall(), ease));
        }

        private static int between(int a, int b, double t) {
            return (int) Math.round(a + (b - a) * t);
        }
    }

    private final Map<UUID, Spot> spots = new HashMap<>();
    private RingLayout ring = RingLayout.of(0, false, HoldMenuLayout.WIDTH, HoldMenuLayout.HEIGHT);
    @Nullable
    private UUID clicked;
    private long clickedAt;
    private long listed;
    /** The page that tidies the player's inventory. */
    private final TidyView tidy;
    private final java.util.function.Supplier<TidyView.Look> tidyLook;
    private boolean tidying;

    PersonalView(Does does, TidyView tidy, java.util.function.Supplier<TidyView.Look> tidyLook) {
        super(does);
        this.tidy = tidy;
        this.tidyLook = tidyLook;
    }

    /** Whether the page that tidies the inventory shows. */
    boolean tidying() {
        return tidying && !adding.isOpen() && !choosing.isOpen() && !picking.isOpen();
    }

    /** Where JEI can drop an item. */
    Map<Area, java.util.function.Consumer<net.minecraft.world.item.ItemStack>> ghosts() {
        return tidying() ? tidy.ghosts(tidyLook.get()) : Map.of();
    }

    /** The mouse wheel. True when it turned a page. */
    boolean wheel(double x, double y, double turn) {
        return tidying() && tidy.wheel(x, y, turn);
    }

    /** Shows the page that tidies the inventory. */
    void tidy() {
        while (back()) {
            continue;
        }
        tidy.open();
        tidying = true;
    }

    @Override
    boolean back() {
        if (tidying()) {
            // The list of items to pick from closes first.
            tidying = tidy.back();
            return true;
        }
        return super.back();
    }

    @Override
    void showBag(boolean open) {
        tidying = false;
        super.showBag(open);
    }

    @Override
    protected void add() {
        tidying = false;
        super.add();
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("screen.wrights.port_" + key, values);
    }

    private static Area area(RingLayout.Place place) {
        return new Area(place.x() - place.size() / 2, place.y() - place.tall() / 2, place.size(), place.tall());
    }

    private static Area mark(Area platform) {
        return new Area(platform.x() + 1, platform.y() + 1, 9, 9);
    }

    /** What lies over the platforms, or null. */
    @Nullable
    private Area cover() {
        return adding.isOpen() || choosing.isOpen() || picking.isOpen() ? new Area(90, 98, AddWrights.W, AddWrights.H) : tidying ? TidyView.AREA : bag || working ? BAG : null;
    }

    private boolean covered(double x, double y) {
        Area cover = cover();
        return cover != null && cover.has(x, y);
    }

    /** A click on a platform. True when it was on a wright. @param now in milliseconds */
    boolean clicked(double x, double y, int button, boolean ctrl, boolean shift, long now) {
        if (tidying() && button == 1 && tidy.rightClicked(x, y, tidyLook.get())) {
            return true;
        }
        if (button > 1 || covered(x, y)) {
            return false;
        }
        for (Wright wright : front()) {
            Area platform = area(spots.get(wright.id()).at);
            if (!platform.has(x, y)) {
                continue;
            }
            boolean plain = button == 0 && !ctrl && !shift;
            if (plain && !wright.status().out() && mark(platform).has(x, y)) {
                return false;
            }
            boolean twice = plain && wright.id().equals(clicked) && now - clickedAt < DOUBLE_CLICK;
            clicked = plain && !twice ? wright.id() : null;
            clickedAt = now;
            if (button == 0 && ctrl) {
                mark(wright);
            } else if (plain && !twice) {
                pick(wright);
            } else if (wright.status().out()) {
                does.away();
            } else {
                take(List.of(wright.id()));
            }
            return true;
        }
        return false;
    }

    /** The wrights, the nearest first. */
    private List<Wright> front() {
        List<Wright> out = new ArrayList<>(drawn.stream().filter(one -> spots.containsKey(one.id())).toList());
        out.sort(Comparator.comparingInt((Wright one) -> spots.get(one.id()).at.y()).reversed());
        return out;
    }

    private void pick(Wright wright) {
        shown = wright.id();
        bay = drawn.indexOf(wright);
        naming = false;
    }

    private void mark(Wright wright) {
        if (!wright.status().out() && !marked.remove(wright.id())) {
            marked.add(wright.id());
        }
    }

    // ------------------------------------------------------------------ what there is

    /**
     * @param free the wrights work without energy
     * @param now in milliseconds
     * @param down a mouse button is held, so nothing moves away from under it
     */
    void parts(MenuParts parts, Port port, boolean free, long now, boolean down) {
        Wright wright = follow(port.wrights().stream().limit(Swarm.HANGAR_SLOTS + 1).toList());
        place(port, now, down);
        ring(parts, port);
        info(parts, port, wright);
        foot(parts, port, wright, free);
        Area cover = cover();
        if (cover != null) {
            MenuParts over = new MenuParts();
            if (adding.isOpen()) {
                adding.parts(over, cover.x(), cover.y(), port.stock(), port.room());
            } else if (choosing.isOpen()) {
                choosing.parts(over, cover.x(), cover.y(), does.wrights(), port.stock(), port.room(), does::put, this::several);
            } else if (picking.isOpen()) {
                picking.parts(over, cover.x(), cover.y(), wright, does);
            } else if (tidying) {
                tidy.parts(over, tidyLook.get(), () -> tidying = false);
            } else if (working) {
                over.panel(BAG, HoloStyle.CYAN);
                WorkPick.parts(over, BAG, wright, does::work);
                over.button("close", new Area(BAG.x() + BAG.w() - 26, BAG.y() + 5, 20, 20), Component.literal("x"), false, this::back);
            } else {
                over.panel(BAG, HoloStyle.CYAN);
                over.text(new Area(BAG.x() + 10, BAG.y() + 8, 200, 10), text("bag"), 1.25F, HoloStyle.TEXT);
                does.bag(over);
                over.button("close", new Area(BAG.x() + BAG.w() - 26, BAG.y() + 5, 20, 20), Component.literal("x"), false, this::back);
            }
            parts.lifted(over, DRAWER);
        }
        if (port.notice() != null) {
            MessageBox.add(parts, MESSAGE, port.notice(), HangarView.AMBER);
        }
    }

    private void place(Port port, long now, boolean down) {
        Set<UUID> there = new HashSet<>();
        if (!down) {
            ring = RingLayout.of(drawn.size(), port.room() > 0, HoldMenuLayout.WIDTH, HoldMenuLayout.HEIGHT);
        }
        for (int i = 0; i < drawn.size(); i++) {
            UUID id = drawn.get(i).id();
            there.add(id);
            RingLayout.Place goal = i < ring.wrights().size() ? ring.wrights().get(i) : null;
            Spot spot = spots.get(id);
            if (spot != null && down) {
                spot.start += now - listed;
            } else if (spot != null && goal != null) {
                spot.go(goal, now);
            } else if (spot == null && goal != null) {
                spots.put(id, new Spot(goal));
            }
        }
        spots.keySet().retainAll(there);
        listed = now;
    }

    // ------------------------------------------------------------------ the ring

    private void ring(MenuParts parts, Port port) {
        RingLayout.Box player = ring.player();
        parts.add("ring", new Area(0, player.y(), HoldMenuLayout.WIDTH, FOOT_Y - player.y()), (draw, at, hover) -> {
            draw.ellipse(at.x() + at.w() / 2F, at.y() + at.h() * 0.56F, at.w() / 2F - 40, at.h() * 0.33F, 1, true, HoloDraw.alpha(HoloStyle.CYAN, 0.4F));
            Draw.flush(draw.graphics);
        });
        parts.add("player", new Area(player.x(), player.y(), player.w(), player.h()), (draw, at, hover) -> {
            float x = at.x() + at.w() / 2F;
            float floor = at.y() + at.h() - 14;
            draw.platform(x, floor, 30, false, false);
            draw.beam(x, 24, floor, 32, at.y() + 4);
            PlayerPicture.draw(draw, x, floor, (at.h() - 20) / 2F, parts.mouseX(), parts.mouseY());
        });
        Area cover = cover();
        if (ring.free() != null && port.room() > 0) {
            Area at = area(ring.free());
            boolean open = cover == null || !overlap(cover, at);
            parts.add("bay_" + drawn.size(), at, (draw, box, hover) -> {
                float x = box.x() + box.w() / 2F;
                float y = floor(box);
                draw.platform(x, y, box.w() * 0.36F, false, true);
                int color = hover ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN;
                draw.rect(x - 5, y - 1, 10, 2, color);
                draw.rect(x - 1, y - 5, 2, 10, color);
                draw.centered(text("free"), x, box.y() + box.h() - 8, box.w(), 0.9F, hover ? HoloStyle.TEXT : HoloStyle.MUTED);
            }).click(open ? this::add : null).tip(open ? text("free_tip") : null);
        }
        for (Wright wright : front().reversed()) {
            platform(parts, wright, cover);
        }
    }

    /** The middle of the platform in its area. */
    private static float floor(Area area) {
        return area.y() + area.h() - 14 - area.w() * 0.36F * HoldMenuLayout.SQUASH;
    }

    private static boolean overlap(Area a, Area b) {
        return a.x() < b.x() + b.w() && b.x() < a.x() + a.w() && a.y() < b.y() + b.h() && b.y() < a.y() + a.h();
    }

    private void platform(MenuParts parts, Wright wright, @Nullable Area cover) {
        Area area = area(spots.get(wright.id()).at);
        boolean picked = shown(wright.id());
        boolean out = wright.status().out();
        boolean open = cover == null || !overlap(cover, area);
        int color = wright.status() == WrightStatus.READY ? picked ? HoloStyle.TEXT : HoloStyle.MUTED : wright.status().color();
        parts.add("bay_" + drawn.indexOf(wright), area, (draw, at, hover) -> {
            float x = at.x() + at.w() / 2F;
            float y = floor(at);
            draw.platform(x, y, at.w() * 0.36F, picked, false);
            if (hover && !picked) {
                draw.rim(x, y, at.w() * 0.36F, HoloStyle.TEXT);
            }
            Draw.flush(draw.graphics);
            if (out) {
                WrightPicture.ghost(draw, wright.parts(), x, y - 13, at.w() * 0.7F, 0x7022E0F2);
            } else {
                WrightPicture.live(draw, wright.parts(), x, y - 13, at.w() * 0.7F);
            }
            MenuParts.overItems(draw, () -> draw.centered(wright.status().text(), x, at.y() + at.h() - 8, at.w() + 12, 0.9F, color));
        }).click(open ? () -> pick(wright) : null).tip(open ? wright.labelled().copy().append("\n").append(wright.status().text()).append("\n").append(text("platform_tip")) : null);
        if (open && !out) {
            boolean on = marked.contains(wright.id());
            parts.add("mark_" + drawn.indexOf(wright), mark(area), (draw, at, hover) -> {
                if (on || hover) {
                    HangarView.markBox(draw, at, on);
                }
            }).onTop().click(() -> mark(wright)).tip(text("mark_tip"));
        }
    }

    // ------------------------------------------------------------------ the picked wright

    private void info(MenuParts parts, Port port, @Nullable Wright wright) {
        Area panel = new Area(ring.info().x(), ring.info().y(), ring.info().w(), ring.info().h());
        parts.panel(panel, HoloStyle.CYAN);
        if (wright == null) {
            parts.add("ghost", new Area(16, 14, 80, 56), (draw, at, hover) -> WrightPicture.ghost(draw, Loadout.SCOUT, at.x() + 40, at.y() + 30, 62, 0x5022E0F2));
            parts.text(new Area(104, 17, 236, 14), text("empty"), 1.5F, HoloStyle.TEXT);
            parts.wrapped(new Area(104, 38, 236, 32), text("empty_panel"), 1F, HoloStyle.MUTED);
            parts.bright("add", new Area(SIDE.x(), 32, SIDE.w(), 24), text("add"), this::add).lock(port.room() > 0 ? null : text("full"));
            return;
        }
        boolean out = wright.status().out();
        PortView view = port.upgrade().apply(wright);
        parts.add("wright", new Area(16, 14, 80, 56), (draw, at, hover) -> {
            if (out) {
                WrightPicture.ghost(draw, wright.parts(), at.x() + 40, at.y() + 30, 62, 0x7022E0F2);
            } else {
                WrightPicture.live(draw, wright.parts(), at.x() + 40, at.y() + 30, 62);
            }
        });
        if (!naming) {
            parts.add("name", NAME, (draw, at, hover) -> {
                int color = hover ? HoloStyle.TEXT : Ages.color(Math.max(1, wright.parts().chassis()));
                if (wright.name().isBlank()) {
                    draw.text(Component.literal(wright.labelled().getString().toUpperCase(java.util.Locale.ROOT)), at.x(), at.y() + 1, at.w(), 2F, color);
                } else {
                    draw.name(wright.labelled().getString(), at, 1.5F, false, color);
                }
            }).click(() -> does.run(Tool.NAME)).tip(text("name_tip")).lock(wright.away());
        }
        Trip trip = wright.trip();
        MutableComponent state = wright.status().text().copy();
        if (trip != null && trip.stage() == Stage.WORKING) {
            state.append(" " + Math.round(trip.progress() * 100) + "%");
        }
        int places = wright.modules().size();
        MenuParts.Part status = places > 0 ? parts.centered(UNDER, state, 1F, wright.status().color()) : HangarView.right(parts, STATE, state, wright.status().color());
        WrightModuleRow.parts(parts, STATE.x() + STATE.w() - WrightModuleRow.wide(places), 13, wright, wright.away(), does, picking);
        if (trip != null) {
            status.tip(text("stage_" + trip.stage().name().toLowerCase(java.util.Locale.ROOT)));
        }
        stat(parts, 104, 38, PartSlot.ROTOR, wright, view);
        stat(parts, 104, 54, PartSlot.FABRICATOR, wright, view);
        stat(parts, 228, 38, PartSlot.CORE, wright, view);
        stat(parts, 228, 54, PartSlot.CHASSIS, wright, view);
        side(parts, wright, view);
    }

    /** One part with its number. Pointing at it tells what it does and what the next tier gives. */
    private static void stat(MenuParts parts, int x, int y, PartSlot slot, Wright wright, PortView view) {
        Component number = HangarView.number(slot, wright.parts(), view.now());
        boolean lacks = wright.parts().tier(slot) < WrightTier.SCOUT || slot == PartSlot.ROTOR && wright.parts().rotors() < Loadout.ROTORS;
        MutableComponent tip = HangarView.part(slot).copy().append("\n").append(text("about_" + slot.name().toLowerCase(java.util.Locale.ROOT)))
                .append("\n").append(text("card_now", number)).append("\n").append(HangarView.next(slot, view));
        parts.add("stat_" + slot.name(), new Area(x, y - 2, 114, 13), (draw, at, hover) -> {
            float wide = Math.min(68, draw.font.width(number));
            draw.text(HangarView.part(slot), at.x(), at.y() + 2, at.w() - wide - 4, 1F, HoloStyle.MUTED);
            draw.text(number, at.x() + at.w() - wide, at.y() + 2, wide, 1F, lacks ? HangarView.AMBER : hover ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN);
        }).tip(tip);
    }

    /** At the right: what the wright can become, and the button for it. */
    private void side(MenuParts parts, Wright wright, PortView view) {
        Area title = new Area(SIDE.x(), SIDE.y() + 1, SIDE.w(), 10);
        Area line = new Area(SIDE.x(), SIDE.y() + 13, SIDE.w(), 10);
        Area button = new Area(SIDE.x(), SIDE.y() + 28, SIDE.w(), 24);
        Trip trip = wright.trip();
        if (trip != null) {
            Component tier = Component.translatable(WrightTier.nameKey(wright.parts().chassis()));
            parts.centered(title, text("away_title"), 1F, HoloStyle.TEXT);
            parts.centered(line, trip.target() > 0 ? text("becomes", tier, Component.translatable(WrightTier.nameKey(trip.target()))) : text("is_now", tier), 1F, HoloStyle.LIGHT_CYAN);
            parts.button("recall", button, text("recall"), false, () -> moves(() -> does.recall(wright.id()))).tip(text("recall_tip"))
                    .lock(trip.stage().recallable() ? null : Component.translatable("message.wrights.recall_too_late"));
            return;
        }
        if (view.kind() == Kind.TOP) {
            parts.centered(title, text("top"), 1F, MenuParts.GOOD);
            parts.wrapped(new Area(SIDE.x(), SIDE.y() + 20, SIDE.w(), 30), text("top_about"), 1F, HoloStyle.MUTED);
            return;
        }
        Component tier = Component.translatable(WrightTier.nameKey(view.target()));
        parts.centered(title, view.whole() ? text("tier_upgrade", tier) : text("make_whole"), 1F, HoloStyle.TEXT);
        ResearchNode node = view.research();
        MutableComponent needs = HangarView.foot(view).copy();
        for (PortView.Row row : view.rows()) {
            boolean ok = view.kind() == Kind.NOT_RESEARCHED ? row.researched() : row.ready();
            needs.append("\n").append(row.need() > 1 ? text("row_many", HangarView.part(row.part()), row.need()) : HangarView.part(row.part()));
            if (view.kind() == Kind.NOT_RESEARCHED) {
                needs.append(ok ? "" : " - ").append(ok ? Component.empty() : Component.translatable("message.wrights.upgrade_not_researched"));
            } else if (view.kind() == Kind.READY || view.kind() == Kind.MAKES || view.kind() == Kind.MISSING) {
                needs.append(" " + row.count());
            }
        }
        if (node != null) {
            needs.append("\n").append(text("research_tip", does.name(node)));
        }
        parts.add(node != null ? "research" : "needs", line, (draw, at, hover) -> {
            draw.centered(HangarView.foot(view), at.x() + at.w() / 2F, at.y(), at.w(), 1F, node != null && hover ? HoloStyle.TEXT : HangarView.footColor(view));
            if (node != null) {
                draw.rect(at.x() + 14, at.y() + 9, at.w() - 28, 1, HoloDraw.alpha(HangarView.footColor(view), hover ? 0.9F : 0.4F));
            }
        }).click(node == null ? null : () -> does.research(node)).tip(needs);
        Runnable send = () -> moves(() -> does.send(wright.id()));
        if (view.kind() == Kind.BY_HAND) {
            parts.bright("along", button, text("along"), () -> take(List.of(wright.id()))).tip(text("along_tip")).lock(wright.away());
        } else if (node != null || view.kind() == Kind.NEEDS_ASSEMBLER) {
            parts.button("send", button, text("send"), false, send)
                    .lock(node != null ? Component.translatable("message.wrights.research_needed", does.name(node)) : Component.translatable("message.wrights.upgrade_no_assembler"));
        } else {
            HangarView.send(parts, button, wright, view, send);
        }
    }

    // ------------------------------------------------------------------ below

    private void foot(MenuParts parts, Port port, @Nullable Wright wright, boolean free) {
        int x = ring.energy().x();
        // The corner in front is free of platforms, however many there are.
        int up = FOOT_Y - 24;
        parts.add("energy", new Area(x, up, 90, 9), (draw, at, hover) -> {
            if (free) {
                draw.text(text("no_energy"), at.x(), at.y() + 1, at.w(), 1F, HoloStyle.LIGHT_CYAN);
                return;
            }
            boolean low = port.energy() < 0.15F;
            float wide = draw.text(text("energy", Math.round(port.energy() * 100)), at.x(), at.y() + 1, 62, 1F, low ? MenuParts.BAD : HoloStyle.LIGHT_CYAN);
            draw.bar(at.x() + wide + 5, at.y() + 1, at.w() - wide - 5, 7, 7, port.energy(), low ? MenuParts.BAD : HoloStyle.CYAN);
        }).tip(free ? text("no_energy_tip") : text("energy_tip"));
        parts.add("bays", new Area(x, up + 11, 90, 9), (draw, at, hover) ->
                draw.text(text("bays_count", port.taken(), port.bays()), at.x(), at.y(), at.w(), 1F, port.room() == 0 ? HangarView.AMBER : HoloStyle.MUTED));
        PortChestLine chest = port.chest();
        boolean bind = chest.bind() && cover() == null;
        chest.parts(parts, new Area(x, FOOT_Y, cover() != null ? 66 : bind ? 72 : 108, 20), false, false, () -> does.run(Tool.FIND));
        if (bind) {
            parts.button("bind", new Area(x + 74, FOOT_Y, 34, 20), text("chest_bind"), false, () -> does.run(Tool.LINK))
                    .tip(text("link_tip_own")).lock(HangarView.unlinkable(port));
        }
        if (cover() == null) {
            List<UUID> taken = wright == null ? List.of() : toTake(wright);
            parts.button("take", new Area(124, FOOT_Y, 66, 20), marked.isEmpty() ? text("take") : text("take_marked", taken.size()), false, () -> take(taken))
                    .tip(text("take_tip")).lock(wright == null ? text("mark_none") : marked.isEmpty() ? wright.away() : null);
            parts.button("bag", new Area(194, FOOT_Y, 74, 20), text("bag"), false, () -> {
                does.run(Tool.BAG);
                showBag(true);
            }).tip(text("bag_tip"));
            parts.button("tidy", new Area(272, FOOT_Y, 44, 20), Component.translatable("screen.wrights.tidy"), false, this::tidy).tip(Component.translatable("screen.wrights.tidy_tip"));
            HangarView.tool(parts, 320, FOOT_Y, "area", port.area(), () -> does.run(Tool.AREA), HangarView.REACH).tip(text("area_tip"));
            boolean all = !atHome().isEmpty() && marked.containsAll(atHome());
            HangarView.tool(parts, 352, FOOT_Y, "mark_all", all, () -> markAll(!all), HangarView.TICK).tip(text("mark_all_tip"))
                    .lock(atHome().isEmpty() ? text("mark_none") : null);
            if (wright != null) {
                WorkPick.button(parts, WORK, wright, this::work);
            }
        }
        ResearchNode node = HangarView.opens(port.bays());
        if (node == null || cover() != null) {
            return;
        }
        boolean research = !port.done().test(node);
        parts.add("more", new Area(384, FOOT_Y, 84, 20), (draw, at, hover) -> {
            Component label = text(research ? "more_bays" : "fit_bays");
            float wide = Math.min(at.w(), draw.font.width(label));
            draw.text(label, at.x() + at.w() - wide, at.y() + 11, wide, 1F, hover ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN);
        }).click(research ? () -> does.research(node) : () -> {
            does.run(Tool.BAG);
            showBag(true);
        }).tip(research ? text("bay_research", does.name(node)) : text("bay_upgrade"));
    }
}
