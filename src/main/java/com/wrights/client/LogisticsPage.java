package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.crew.CrewChoice;
import com.wrights.logistics.HaulKind;
import com.wrights.logistics.HaulRoute;
import com.wrights.logistics.HaulRoutes;
import com.wrights.logistics.RouteBook;
import com.wrights.network.LogisticsPayloads;
import com.wrights.network.LogisticsPayloads.RoutesControl;
import com.wrights.platform.Ids;

/**
 * Carrying between chests, one network of ports at a time: what goes on by itself from the roles of the chests, each kind
 * with its switch and who does it, and under it the player's own routes in the list all routines have.
 */
public final class LogisticsPage implements MenuPage {
    private static final int X = 24;
    private static final int W = 424;
    private static final int KINDS_Y = 50;
    private static final int KIND_H = 24;
    private static final int KIND_STEP = 26;
    private static final int WHO_W = 116;
    private static final int PAUSE_W = 46;
    private static final int ON_W = 34;
    private static final Area ROUTES = new Area(X, 143, 426, 80);

    /** What the server last sent, or null. */
    @Nullable
    private static LogisticsPayloads.View heard;

    private final RoutineWorld world;
    private final Consumer<String> open;
    private final RoutineList list;
    /** The network to show, by one of its ports. Empty for the nearest. */
    private Optional<GlobalPos> port = Optional.empty();
    @Nullable
    private MenuFrame frame;
    private int wait;

    /** @param open opens another page of the menu by its name */
    LogisticsPage(RoutineWorld world, LongSupplier clock, Consumer<String> open) {
        this.world = world;
        this.open = open;
        list = new RoutineList(ROUTES, clock, world::lock);
    }

    static LogisticsPage live() {
        return new LogisticsPage(RoutineWorld.live(), net.minecraft.Util::getMillis, MainMenu::open);
    }

    public static void hear(LogisticsPayloads.View view) {
        heard = view;
    }

    static void reset() {
        heard = null;
    }

    @Nullable
    static LogisticsPayloads.View heard() {
        return heard;
    }

    /** The chest at that place as the server last sent it, by either half, or null. */
    @Nullable
    static LogisticsPayloads.Chest chest(@Nullable GlobalPos at) {
        return heard == null || at == null ? null : heard.chests().stream().filter(chest -> chest.pos().equals(at)
                || chest.pos().dimension().equals(at.dimension()) && chest.other().filter(at.pos()::equals).isPresent()).findFirst().orElse(null);
    }

    @Override
    public boolean gone() {
        return StorageTool.lockedKey() != null;
    }

    @Override
    public String place() {
        return "logistics";
    }

    @Override
    public Component title() {
        return RoutineTabs.title();
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        wait = 0;
    }

    @Override
    public void tick() {
        if (--wait <= 0) {
            ask();
        }
    }

    private void ask() {
        wait = StoragePage.ASK_TICKS;
        world.send(new LogisticsPayloads.Ask(port));
    }

    /** Why nothing here can be changed, or null. */
    @Nullable
    private Component lock() {
        return world.lock() != null ? world.lock() : heard == null ? Component.translatable("menu.wrights.storage_asking") : heard.port().isEmpty() ? text("no_port") : null;
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("menu.wrights.logistics_" + key, values);
    }

    // ------------------------------------------------------------------ names

    /** "Metals", or what the chest is for when it has no name: "Storage at 12, 64, -8". A machine goes by what it is: "Furnace at 12, 64, -8". */
    static Component name(@Nullable GlobalPos at) {
        if (at == null) {
            return Component.translatable("menu.wrights.route_any");
        }
        LogisticsPayloads.Chest chest = chest(at);
        if (chest != null && !chest.name().isBlank()) {
            return Component.literal(chest.name());
        }
        if (chest == null) {
            return Component.translatable("menu.wrights.route_chest_at", StoragePage.coords(at));
        }
        SidePicture.Block block = SidePicture.at(at);
        boolean machine = chest.role() == com.wrights.logistics.ChestRole.MACHINE || block != null && block.sided();
        return Component.translatable("menu.wrights.route_role_at", machine ? Component.translatable(net.minecraft.Util.makeDescriptionId("block", chest.block())) : Component.translatable(StorageTool.nameKey(chest.role())),
                StoragePage.coords(chest.pos()));
    }

    /** "Furnace at 12, 64, -8 (top)", with the sides only where some are chosen. */
    static Component name(HaulRoute.End end) {
        SidePicture.Block block = end.chosen() ? SidePicture.at(end.pos()) : null;
        return !end.chosen() ? name(end.pos()) : Component.translatable("menu.wrights.route_by_side", name(end.pos()), (block == null ? new SidePicture.Block(null, null, true) : block).names(end.sides()));
    }

    /** "Metals", "Metals and 2 more", or any Storage when there are none. */
    static Component names(List<HaulRoute.End> ends) {
        return ends.isEmpty() ? name((GlobalPos) null) : ends.size() == 1 ? name(ends.getFirst()) : Component.translatable("menu.wrights.route_and_more", name(ends.getFirst()), ends.size() - 1);
    }

    /** "Raw Iron, all planks", "everything". */
    static String what(List<com.wrights.logistics.ChestFilter.Rule> what) {
        if (what.isEmpty()) {
            return Component.translatable("menu.wrights.route_everything").getString();
        }
        List<String> names = what.stream().limit(StoragePage.NAMED).map(rule -> rule.tag() ? Component.translatable("menu.wrights.rule_all", StorageTool.tagName(rule.id())).getString()
                : StorageTool.itemName(rule.id())).toList();
        String all = String.join(", ", names);
        return what.size() <= StoragePage.NAMED ? all : Component.translatable("menu.wrights.route_more", all, what.size() - StoragePage.NAMED).getString();
    }

    /** "keep 32 there", "all of it". */
    static Component much(HaulRoute.Much much, int count) {
        return Component.translatable("menu.wrights.route_much_" + much.id() + "_short", WrightsUi.count(count));
    }

    /** "Metals to Furnace 1: Raw Iron, keep 32 there". */
    static Component line(HaulRoute route) {
        return Component.translatable("menu.wrights.route_line", names(route.sources()), names(route.targets()), what(route.what()), much(route.much(), route.count()));
    }

    /** Every block it goes by, each with its name, as they are outlined in the world. */
    static List<RoutineWorld.Shown> ends(HaulRoute route) {
        List<RoutineWorld.Shown> ends = new ArrayList<>();
        for (HaulRoute.End end : java.util.stream.Stream.concat(route.sources().stream(), route.targets().stream()).toList()) {
            GlobalPos at = end.pos();
            LogisticsPayloads.Chest chest = chest(at);
            List<net.minecraft.world.phys.AABB> boxes = new ArrayList<>(List.of(new net.minecraft.world.phys.AABB(at.pos())));
            if (chest != null) {
                chest.other().ifPresent(other -> boxes.add(new net.minecraft.world.phys.AABB(other)));
            }
            ends.add(new RoutineWorld.Shown(at, dimension(at), boxes, name(end)));
        }
        return ends;
    }

    private static String dimension(GlobalPos at) {
        return Ids.of(at.dimension()).toString();
    }

    static int color(HaulRoutes.Tone tone) {
        return switch (tone) {
            case GOOD -> MenuParts.GOOD;
            case PROBLEM -> JobText.WAITS;
            case QUIET -> HoloStyle.LIGHT_CYAN;
        };
    }

    // ------------------------------------------------------------------ the page

    @Override
    public void parts(MenuParts parts) {
        RoutineTabs.add(parts, RoutineTabs.LOGISTICS, frame);
        LogisticsPayloads.View view = heard;
        List<GlobalPos> nets = view == null ? List.of() : view.nets();
        boolean more = nets.size() > 1;
        parts.text(new Area(X, 37, more ? 176 : 262, 9), text("by_itself"), 0.9F, HoloStyle.LIGHT_CYAN);
        if (view != null && view.port().isPresent()) {
            parts.text(new Area(more ? 204 : 292, 37, 84, 9), text("carrying", view.carrying(), view.wrights()), 0.9F, view.carrying() > 0 ? MenuParts.GOOD : HoloStyle.MUTED);
        }
        if (more) {
            int now = Math.max(0, nets.indexOf(view.port().orElse(null)));
            parts.button("net", new Area(292, 31, 84, 16), text("net", now + 1, nets.size()), false, () -> {
                port = Optional.of(nets.get((now + 1) % nets.size()));
                ask();
            }).tip(text("net_tip", StoragePage.coords(nets.get(now))));
        }
        parts.button("storage", new Area(380, 31, 68, 16), Component.translatable("hud.wrights.hold_storage"), false, () -> open.accept("storage"))
                .tip(Component.translatable("menu.wrights.logistics_to_storage_tip")).lock(StorageTool.lockedWhy());
        for (HaulKind kind : HaulKind.values()) {
            kind(parts, kind, KINDS_Y + kind.ordinal() * KIND_STEP);
        }
        int y = KINDS_Y + HaulKind.values().length * KIND_STEP + 3;
        parts.text(new Area(X, y, 110, 9), text("own"), 0.9F, HoloStyle.LIGHT_CYAN);
        parts.text(new Area(X + 116, y, W - 116, 9), text("order"), 0.85F, HoloStyle.MUTED).tip(text("order_tip"));
        List<LogisticsPayloads.RouteLine> routes = view == null ? List.of() : view.routes();
        List<UUID> ids = routes.stream().map(line -> line.route().id()).toList();
        List<LogisticsPayloads.RouteLine> near = routes.stream().filter(line -> far(line.route()) == null).toList();
        list.parts(parts, routes.stream().map(this::row).toList(), new RoutineList.All(near.isEmpty() ? Component.translatable("menu.wrights.list_other_world") : null,
                () -> world.show(near.stream().flatMap(line -> ends(line.route()).stream()).distinct().toList()),
                pause -> control(ids, pause ? RoutesControl.PAUSE : RoutesControl.RESUME), () -> control(ids, RoutesControl.DELETE)),
                Component.translatable(view == null ? "menu.wrights.storage_asking" : view.port().isEmpty() ? "menu.wrights.logistics_no_port" : "menu.wrights.logistics_no_routes"));
    }

    @Nullable
    private static LogisticsPayloads.KindLine now(HaulKind kind) {
        return heard == null ? null : heard.kinds().stream().filter(line -> line.kind() == kind).findFirst().orElse(null);
    }

    /** What that kind of carrying does now: paused, what one of its chests lacks, or for how many it is on. */
    static Component state(HaulKind kind) {
        LogisticsPayloads.KindLine now = now(kind);
        if (now == null) {
            return heard == null ? Component.translatable("menu.wrights.storage_asking") : text("none_" + kind.id());
        }
        if (now.paused()) {
            return text("paused_" + kind.id());
        }
        if (now.chests() == 0) {
            return text("none_" + kind.id());
        }
        if (now.waiting() > 0) {
            return text(now.waiting() == 1 ? "waits_one" : "waits", now.waiting(), now.why());
        }
        Component on = text(kind.id() + (now.chests() == 1 ? "_one" : "_many"), now.chests());
        return now.today() == 0 ? on : text(now.today() == 1 ? "today_one" : "today", on, now.today());
    }

    private void kind(MenuParts parts, HaulKind kind, int y) {
        LogisticsPayloads.KindLine now = now(kind);
        boolean any = now != null && now.chests() > 0;
        boolean paused = now != null && now.paused();
        int color = StorageTool.color(kind.role());
        int buttons = WHO_W + PAUSE_W + ON_W + 8;
        parts.add("kind/" + kind.id(), new Area(X, y, W, KIND_H), (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 3, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.INNER_EDGE);
            draw.rect(at.x() + 1, at.y() + 1, 3, at.h() - 2, paused ? HoloStyle.MUTED : color);
            draw.icon(StorageTool.icon(kind.role()) + (any && !paused ? "_c" : "_g"), at.x() + 7, at.y() + 3, 22, 18, 1F);
        }).tip(text(kind.id() + "_about"));
        int room = W - 34 - buttons - 4;
        parts.text(new Area(X + 34, y + 3, room, 9), text(kind.id()), 1F, any ? HoloStyle.TEXT : HoloStyle.MUTED);
        Component state = state(kind);
        parts.text(new Area(X + 34, y + 14, room, 8), state, 0.85F, paused || any && now.waiting() > 0 ? JobText.WAITS : any ? MenuParts.GOOD : HoloStyle.MUTED).tip(state);
        int x = X + W - buttons;
        Component lock = lock();
        parts.button("on/" + kind.id(), new Area(x, y + 2, ON_W, 20), text("on"), now != null && !paused, () -> set(kind, false, null)).lock(lock);
        parts.button("pause/" + kind.id(), new Area(x + ON_W + 2, y + 2, PAUSE_W, 20), text(paused ? "paused" : "pause"), paused, () -> set(kind, true, null)).tip(text("pause_tip")).lock(lock);
        parts.button("who/" + kind.id(), new Area(x + ON_W + PAUSE_W + 4, y + 2, WHO_W, 20), text("who", CrewPicker.brief(who(kind))), false, () -> {
            if (frame != null) {
                frame.open(new HaulCrewPage(text(kind.id()), () -> who(kind), next -> set(kind, null, next), world::lock));
            }
        }).tip(text("who_tip")).lock(lock);
    }

    private static CrewChoice who(HaulKind kind) {
        LogisticsPayloads.KindLine now = now(kind);
        return now == null ? CrewChoice.EVERYONE : now.who();
    }

    /** @param paused null to leave that as it is @param who null to leave that as it is */
    private void set(HaulKind kind, @Nullable Boolean paused, @Nullable CrewChoice who) {
        LogisticsPayloads.KindLine now = now(kind);
        if (now == null || heard.port().isEmpty()) {
            return;
        }
        LogisticsPayloads.KindLine next = new LogisticsPayloads.KindLine(kind, paused == null ? now.paused() : paused, who == null ? now.who() : who, now.chests(), now.today(), now.waiting(), now.why());
        // Shown at once, and right again with the server's answer.
        heard = new LogisticsPayloads.View(heard.port(), heard.nets(), heard.kinds().stream().map(line -> line.kind() == kind ? next : line).toList(), heard.routes(), heard.chests(),
                heard.carrying(), heard.wrights());
        world.send(new LogisticsPayloads.KindSet(heard.port().get(), kind, next.paused(), next.who()));
    }

    /** Why the ends cannot be shown now, or null. */
    @Nullable
    private Component far(HaulRoute route) {
        return ends(route).stream().map(end -> world.far(end.dimension())).filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    private RoutineList.Row row(LogisticsPayloads.RouteLine line) {
        HaulRoute route = line.route();
        Component name = Component.literal(route.name());
        Component state = line.today() == 0 || route.paused() ? line.state() : text(line.today() == 1 ? "today_one" : "today", line.state(), line.today());
        Component tip = name.copy().append("\n").append(line(route)).append("\n").append(state).append("\n").append(Component.translatable("menu.wrights.list_open_tip"));
        return new RoutineList.Row(route.id(), route.name(), line(route), state, color(line.tone()), route.paused(), tip, far(route), null, () -> open(route), () -> world.show(ends(route)),
                () -> control(List.of(route.id()), route.paused() ? RoutesControl.RESUME : RoutesControl.PAUSE), () -> control(List.of(route.id()), RoutesControl.DELETE));
    }

    private void control(List<UUID> routes, int action) {
        world.send(new RoutesControl(routes, action));
        ask();
    }

    private void open(@Nullable HaulRoute route) {
        if (frame != null && heard != null && heard.port().isPresent()) {
            frame.open(new RoutePage(world, route == null ? RouteDraft.fresh(heard) : RouteDraft.of(route)));
        }
    }

    @Override
    public Action action() {
        Component lock = lock() != null ? lock() : heard.routes().size() >= RouteBook.MOST ? text("full", RouteBook.MOST) : heard.chests().size() < 2 ? text("few") : null;
        return new Action(text("new"), lock, text("new_tip"), () -> open(null));
    }
}
