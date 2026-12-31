package com.wrights.client;

import com.wrights.platform.client.ToServer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.Mth;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.WrightsConfig;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.JobType;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightTier;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.BlueprintPayloads.JobLine;
import com.wrights.network.CrewPayloads;
import com.wrights.platform.Ids;
import com.wrights.platform.client.Draw;

/** Every wright and what it does now, who does which kind of job, and both in one table. */
final class CrewPage implements MenuPage {
    enum View {
        WRIGHTS, JOBS, TABLE
    }

    private static final Area LIST = new Area(24, 54, 226, 168);
    private static final Area SIDE = new Area(266, 54, 190, 168);
    private static final Area MOVES = new Area(272, 139, 172, 79);
    private static final Area PICK = new Area(196, 54, 260, 148);
    private static final Area TABLE = new Area(24, 62, 432, 144);
    private static final int NAME_W = 104;
    private static final int COLUMN_W = 53;
    private static final int TABLE_ROW = 20;
    /** So many kinds of job at a time in the table. A click shows the next ones. */
    private static final int COLUMNS = 6;
    private static final Area KINDS = new Area(24, 38, 162, 184);
    private static final int KIND_ROW = 28;
    private static final Area MAY = new Area(272, 139, 172, 59);
    private static final int ROW = 28;
    private static final int HEAD = 17;
    private static final int MOVE_ROW = 19;

    private final Consumer<CustomPacketPayload> send;
    private final Supplier<Component> lock;
    @Nullable
    private MenuFrame frame;
    @Nullable
    private UUID chosen;
    private int scroll;
    private int moveScroll;
    private int tableScroll;
    private int kindScroll;
    private int mayScroll;
    private int tablePage;
    private View view = View.WRIGHTS;
    /** The kind looked at last, also after the page has been closed. */
    private static JobType kind = JobType.BUILD;
    /** Tests and pictures put more in, to see that there is room for them. */
    static List<JobType> kinds = JobType.SHOWN;
    /** What the wright's card shows: what it can do and does, its modules, the jobs it may do, or where it can go now. */
    private enum Card {
        STATS, MODULES, MAY, GOES
    }

    private Card card = Card.STATS;
    /** The wright whose modules show, or null. */
    @Nullable
    private Row asks;
    private int ticks;
    /** The wrights in the ports nearby are shown, and not those in the port the player wears. */
    private boolean near;
    /** Which of the two lists shows is settled, by what there was when the page opened or by a click. It does not turn after that. */
    private boolean settled;
    /** Ticks left in which ports that come late are still shown at once. */
    private int late = 60;
    private final CrewPicker picker = new CrewPicker();

    CrewPage(Consumer<CustomPacketPayload> send, Supplier<Component> lock) {
        this.send = send;
        this.lock = lock;
    }

    static CrewPage live(View view) {
        return new CrewPage(ToServer::send, PlanActions::carries).on(view, kind);
    }

    @Override
    public String place() {
        return "crew " + view + " " + kind.id();
    }

    @Override
    public Component title() {
        return WrightsTabs.title();
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
    }

    /** The same page on one kind of job. */
    CrewPage on(View view, JobType kind) {
        this.view = view;
        CrewPage.kind = kind;
        return this;
    }

    private void set(JobType type, CrewChoice choice) {
        CrewState.set(type, choice);
        send.accept(new CrewPayloads.SetCrew(type, choice));
    }

    @Override
    public void parts(MenuParts parts) {
        WrightsTabs.add(parts, switch (view) {
            case WRIGHTS -> WrightsTabs.INFO;
            case JOBS -> WrightsTabs.WHO;
            case TABLE -> WrightsTabs.TABLE;
        }, frame);
        switch (view) {
            case WRIGHTS -> wrights(parts);
            case JOBS -> jobs(parts);
            case TABLE -> table(parts);
        }
    }

    // ------------------------------------------------------------------ who does which kind of job

    private void jobs(MenuParts parts) {
        int content = kinds.size() * KIND_ROW - 2;
        kindScroll = Mth.clamp(kindScroll, 0, Math.max(0, content - KINDS.h()));
        parts.scroll(KINDS, content, kindScroll, KIND_ROW, value -> kindScroll = value);
        for (int i = 0; i < kinds.size(); i++) {
            int y = KINDS.y() + i * KIND_ROW - kindScroll;
            if (y + KIND_ROW <= KINDS.y() || y >= KINDS.y() + KINDS.h()) {
                continue;
            }
            JobType type = kinds.get(i);
            CrewChoice choice = CrewState.choice(type);
            Component brief = CrewPicker.brief(choice);
            parts.add("job/" + type.id(), new Area(KINDS.x(), y, KINDS.w(), KIND_ROW - 2), (draw, at, hover) -> {
                draw.button(at.x(), at.y(), at.w(), at.h(), type == kind, hover);
                draw.icon(CrewWrights.icon(type) + "_c", at.x() + 4, at.y() + 3, 24, 20, type == kind ? 1.3F : 1F);
                draw.text(CrewWrights.name(type), at.x() + 33, at.y() + 4, at.w() - 48, 0.95F, HoloStyle.TEXT);
                draw.text(draw.cut(brief.getString(), at.w() - 40, 0.8F), at.x() + 33, at.y() + 15, at.w() - 40, 0.8F, HoloStyle.LIGHT_CYAN);
                CrewPicker.mark(draw, choice.works() == CrewChoice.Mode.EVERYONE ? CrewChoice.Part.HELP : choice.mode() == CrewChoice.Mode.ONLY ? CrewChoice.Part.ONLY : CrewChoice.Part.FIRST, at.x() + at.w() - 12, at.y() + 4);
            }).click(() -> {
                kind = type;
                picker.reset();
            }).tip(brief);
        }
        parts.clip(null);
        CrewChoice now = CrewState.choice(kind);
        parts.text(new Area(PICK.x(), 40, PICK.w(), 10), CrewWrights.question(kind), 1.1F, HoloStyle.TEXT);
        picker.parts(parts, PICK, now, choice -> set(kind, choice), lock.get());
        parts.toggle("ask", new Area(PICK.x(), 206, PICK.w(), 16), Component.translatable("menu.wrights.crew_ask"), now.ask(), () -> set(kind, now.withAsk(!now.ask())))
                .lock(lock.get()).tip(Component.translatable("menu.wrights.crew_ask_tip"));
    }

    // ------------------------------------------------------------------ all wrights and all kinds of job

    private void table(MenuParts parts) {
        Set<UUID> also = new LinkedHashSet<>();
        for (JobType type : kinds) {
            also.addAll(CrewState.choice(type).chosen());
            also.addAll(CrewState.choice(type).never());
        }
        List<CrewWrights.Member> members = CrewWrights.all(also);
        if (members.isEmpty()) {
            parts.centered(new Area(24, 120, 432, 10), Component.translatable("menu.wrights.front_none"), 1F, HoloStyle.MUTED);
            return;
        }
        int pages = Math.ceilDiv(kinds.size(), COLUMNS);
        tablePage = Mth.clamp(tablePage, 0, pages - 1);
        List<JobType> shown = kinds.subList(tablePage * COLUMNS, Math.min(kinds.size(), (tablePage + 1) * COLUMNS));
        if (pages > 1) {
            boolean last = tablePage == pages - 1;
            parts.button("more", new Area(24, 38, NAME_W - 8, 20), Component.translatable(last ? "menu.wrights.crew_table_first" : "menu.wrights.crew_table_more"), false, () -> tablePage = last ? 0 : tablePage + 1);
        }
        for (int i = 0; i < shown.size(); i++) {
            JobType type = shown.get(i);
            parts.add("head/" + type.id(), new Area(TABLE.x() + NAME_W + i * COLUMN_W, 38, COLUMN_W - 2, 23), (draw, at, hover) -> {
                draw.icon(CrewWrights.icon(type) + "_c", at.x() + at.w() / 2F - 8, at.y(), 16, 13, 1F);
                draw.centered(CrewWrights.name(type), at.x() + at.w() / 2F, at.y() + 14, at.w(), 0.8F, HoloStyle.LIGHT_CYAN);
            }).tip(CrewWrights.name(type).copy().append("\n").append(CrewPicker.brief(CrewState.choice(type))));
        }
        int content = members.size() * TABLE_ROW - 2;
        tableScroll = Mth.clamp(tableScroll, 0, Math.max(0, content - TABLE.h()));
        parts.scroll(TABLE, content, tableScroll, TABLE_ROW, value -> tableScroll = value);
        for (int row = 0; row < members.size(); row++) {
            CrewWrights.Member member = members.get(row);
            int y = TABLE.y() + row * TABLE_ROW - tableScroll;
            if (y + TABLE_ROW <= TABLE.y() || y >= TABLE.y() + TABLE.h()) {
                continue;
            }
            parts.add("name/" + member.id(), new Area(TABLE.x(), y + 5, NAME_W - 6, 9), (draw, at, hover) ->
                    draw.text(draw.cut(member.name().getString(), at.w(), 0.9F), at.x(), at.y(), at.w(), 0.9F, member.here() ? HoloStyle.TEXT : HoloStyle.MUTED))
                    .tip(member.here() ? member.name() : member.name().copy().append("\n").append(Component.translatable("menu.wrights.crew_away")));
            for (int i = 0; i < shown.size(); i++) {
                box(parts, "box/" + member.id() + "/" + shown.get(i).id(), new Area(TABLE.x() + NAME_W + i * COLUMN_W, y, COLUMN_W - 4, TABLE_ROW - 2), member.id(), shown.get(i), null);
            }
        }
        parts.clip(null);
        parts.text(new Area(24, 211, 432, 9), Component.translatable("menu.wrights.crew_table_hint"), 0.85F, HoloStyle.MUTED);
    }

    /** What one wright does in one kind of job. A click goes to the next. */
    private void box(MenuParts parts, String id, Area area, UUID wright, JobType type, @Nullable Component name) {
        CrewChoice choice = CrewState.choice(type);
        CrewChoice.Part part = choice.part(wright);
        boolean takes = CrewState.takes(wright, type);
        Component says = Component.translatable(takes ? CrewPicker.partKey(part) + "_short" : "menu.wrights.crew_part_other_short");
        parts.add(id, area, (draw, at, hover) -> {
            draw.button(at.x(), at.y(), at.w(), at.h(), part == CrewChoice.Part.FIRST || part == CrewChoice.Part.ONLY, hover);
            CrewPicker.mark(draw, part, at.x() + 4, at.y() + at.h() / 2F - 4);
            int left = part == CrewChoice.Part.HELP ? 4 : 14;
            draw.text(name == null ? says : name, at.x() + left, at.y() + at.h() / 2F - 3.5F, at.w() - left - 3, 0.85F, part == CrewChoice.Part.HELP && name == null || part == CrewChoice.Part.NEVER || !takes ? HoloStyle.MUTED : HoloStyle.TEXT);
        }).click(() -> set(type, choice.withPart(wright, part.next()))).tip(CrewWrights.name(type).copy().append("\n").append(Component.translatable(CrewPicker.partKey(part)))
                .append(takes ? Component.empty() : Component.literal("\n").append(Component.translatable("menu.wrights.crew_part_other")))).lock(lock.get());
    }

    // ------------------------------------------------------------------ the wrights

    /** @param port where it lives, or null for the port the player wears, @param powered it has power to work with */
    private record Row(Swarm.Unit unit, Component name, @Nullable BlockPos port, boolean powered) {
        UUID id() {
            return unit.id();
        }

        int tier() {
            return WrightTier.clamp(unit.rotor());
        }

        @Nullable
        JobLine job() {
            return JobCrew.jobOf(unit.id());
        }

        WrightStatus status() {
            return WrightStatus.of(unit, powered);
        }

        /** One word, and the job when it has one. */
        Component state() {
            JobLine job = job();
            return job == null ? status().text() : Component.translatable("menu.wrights.wrights_on_job", status().text(), job.name());
        }
    }

    /** The ready ones first. */
    private static List<Row> rows(Swarm swarm, @Nullable BlockPos port, java.util.Set<UUID> unpowered) {
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < swarm.units().size(); i++) {
            Swarm.Unit unit = swarm.units().get(i);
            rows.add(new Row(unit, unit.title(i + 1), port, !unpowered.contains(unit.id())));
        }
        rows.sort(Comparator.comparing(row -> row.status() != WrightStatus.READY));
        return rows;
    }

    private void wrights(MenuParts parts) {
        java.util.Set<UUID> unpowered = CrewWrights.unpowered.get();
        List<Row> yours = rows(JobCrew.worn.get(), null, unpowered);
        List<WrightHomes.Port> ports = CrewWrights.ports.get();
        List<Row> theirs = new ArrayList<>();
        ports.forEach(port -> theirs.addAll(rows(port.swarm(), port.pos(), unpowered)));
        if (!settled) {
            near = yours.isEmpty() && !ports.isEmpty();
            settled = near || !yours.isEmpty();
        }
        parts.button("yours", new Area(24, 34, 112, 17), Component.translatable("menu.wrights.wrights_yours", yours.size()), !near, () -> look(false)).tip(Component.translatable("menu.wrights.wrights_yours_tip"));
        parts.button("near", new Area(138, 34, 112, 17), Component.translatable("menu.wrights.wrights_near", ports.size()), near, () -> look(true)).tip(Component.translatable("menu.wrights.wrights_near_tip"));
        List<Row> shown = near ? theirs : yours;
        if (!shown.isEmpty()) {
            CrewCount count = CrewCount.of(shown.stream().map(Row::unit).toList(), unpowered);
            parts.text(new Area(266, 39, 190, 9), count.text(), 0.9F, HoloStyle.LIGHT_CYAN).tip(count.full());
        }
        if (near ? ports.isEmpty() : yours.isEmpty()) {
            parts.wrapped(new Area(LIST.x() + 10, 110, LIST.w() - 20, 40), Component.translatable(near ? "menu.wrights.wrights_none_near" : "menu.wrights.wrights_none_worn"), 1F, HoloStyle.MUTED);
        } else {
            int content = shown.size() * ROW - 2;
            for (WrightHomes.Port port : near ? ports : List.<WrightHomes.Port>of()) {
                content += HEAD + (port.swarm().units().isEmpty() ? 12 : 0);
            }
            scroll = Mth.clamp(scroll, 0, Math.max(0, content - LIST.h()));
            parts.scroll(LIST, content, scroll, ROW, value -> scroll = value);
            int y = LIST.y() - scroll;
            if (near) {
                for (WrightHomes.Port port : ports) {
                    y = head(parts, port, y);
                    for (Row row : theirs) {
                        if (port.pos().equals(row.port())) {
                            row(parts, row, y);
                            y += ROW;
                        }
                    }
                }
            } else {
                for (Row row : yours) {
                    row(parts, row, y);
                    y += ROW;
                }
            }
            parts.clip(null);
        }
        parts.panel(SIDE, HoloStyle.INNER_EDGE);
        Row one = shown.stream().filter(row -> row.id().equals(chosen)).findFirst().orElse(null);
        Row before = asks;
        asks = card == Card.MODULES ? one : null;
        if (before == null || asks == null || !before.id().equals(asks.id())) {
            ticks = 0;
        }
        if (one == null) {
            parts.wrapped(new Area(SIDE.x() + 8, 110, SIDE.w() - 16, 40), Component.translatable("menu.wrights.wrights_pick"), 1F, HoloStyle.MUTED);
        } else {
            side(parts, one);
        }
    }

    private void look(boolean near) {
        this.near = near;
        settled = true;
        scroll = 0;
    }

    private static boolean shows(int y, int h) {
        return y + h > LIST.y() && y < LIST.y() + LIST.h();
    }

    /** The name of a port over its wrights. @return where they start */
    private static int head(MenuParts parts, WrightHomes.Port port, int y) {
        Minecraft game = Minecraft.getInstance();
        String dimension = game == null || game.level == null ? "" : Ids.of(game.level.dimension()).toString();
        int blocks = game == null || game.player == null ? 0 : (int) Math.round(Math.sqrt(port.pos().distToCenterSqr(game.player.position())));
        if (shows(y, HEAD - 3)) {
            boolean marked = WrightsClientState.portMarked(dimension, port.pos());
            Component title = Component.translatable("menu.wrights.wrights_port_away", port.name(), blocks);
            parts.add("port/" + port.pos().toShortString(), new Area(LIST.x(), y, LIST.w() - 6, HEAD - 3), (draw, at, hover) ->
                    draw.text(draw.cut(title.getString(), at.w() - 6, 0.9F), at.x() + 3, at.y() + 4, at.w() - 6, 0.9F, marked ? 0xFFF2D48A : hover ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN))
                    .click(() -> WrightsClientState.togglePortMark(dimension, port.pos()))
                    .tip(title.copy().append("\n").append(JobCrew.at(port.pos())).append("\n").append(Component.translatable("menu.wrights.wrights_port_tip")));
        }
        if (!port.swarm().units().isEmpty()) {
            return y + HEAD;
        }
        if (shows(y + HEAD, 10)) {
            parts.text(new Area(LIST.x() + 8, y + HEAD, LIST.w() - 16, 9), Component.translatable("menu.wrights.wrights_port_empty"), 0.85F, HoloStyle.MUTED);
        }
        return y + HEAD + 12;
    }

    private void row(MenuParts parts, Row row, int y) {
        if (!shows(y, ROW)) {
            return;
        }
        WrightStatus status = row.status();
        boolean ready = status == WrightStatus.READY;
        Component tier = WrightTier.called(row.tier());
        List<WrightModuleRow.Place> modules = CrewWrights.modules.apply(row.unit()).stream().filter(place -> place.picture() != null).toList();
        int signs = modules.size() * 15;
        parts.add("wright/" + row.id(), new Area(LIST.x(), y, LIST.w() - 6, ROW - 2), (draw, at, hover) -> {
            draw.button(at.x(), at.y(), at.w(), at.h(), row.id().equals(chosen), hover);
            draw.item(WrightPicture.item(row.unit().parts()), at.x() + 14, at.y() + at.h() / 2F, 20);
            for (int i = 0; i < modules.size(); i++) {
                modules.get(i).picture().paint(draw, new Area(at.x() + at.w() - signs + i * 15 - 3, at.y() + 5, 15, 16));
            }
            MenuParts.overItems(draw, () -> {
                float wide = Math.min(66, draw.font.width(tier) * 0.8F);
                float end = at.x() + at.w() - 6 - signs;
                draw.text(draw.cut(row.name().getString(), end - wide - 6 - at.x() - 30, 0.9F), at.x() + 30, at.y() + 4, end - wide - 6 - at.x() - 30, 0.9F, ready ? HoloStyle.TEXT : HoloStyle.MUTED);
                draw.text(tier, end - wide, at.y() + 5, wide, 0.8F, com.wrights.research.Ages.color(Math.max(1, row.tier())));
                draw.text(draw.cut(row.state().getString(), end - at.x() - 30, 0.8F), at.x() + 30, at.y() + 15, end - at.x() - 30, 0.8F, status.color());
            });
        }).click(() -> {
            chosen = row.id();
            moveScroll = 0;
        }).tip(row.name().copy().append("\n").append(tier).append("\n").append(row.state()));
    }

    private void side(MenuParts parts, Row wright) {
        JobLine job = wright.job();
        parts.add("model", new Area(270, 57, 62, 58), (draw, at, hover) -> {
            draw.platform(301, 102, 26, false, false);
            Draw.flush(draw.graphics);
            AgePage.wright(draw.graphics, Math.max(1, wright.tier()), 301, 87, 44, LightTexture.FULL_BRIGHT);
        });
        parts.name(new Area(336, 60, 114, 10), wright.name(), 1F, HoloStyle.TEXT).tip(wright.name());
        parts.text(new Area(336, 71, 114, 9), WrightTier.called(wright.tier()), 0.9F, HoloStyle.MUTED);
        Component doing = job == null ? wright.status().text() : JobCrew.doing(job, wright.id());
        parts.wrapped(new Area(336, 81, 114, 17), doing, 0.8F, job == null ? wright.status().color() : HoloStyle.LIGHT_CYAN).tip(job == null ? doing : JobCrew.where(job, wright.id()));
        if (job != null) {
            boolean marked = WrightsClientState.wrightMarked(wright.id());
            boolean visits = JobCrew.visits();
            parts.button("mark", new Area(336, 100, visits ? 56 : 114, 15), Component.translatable(marked ? "menu.wrights.jobs_marked" : "menu.wrights.jobs_mark"), marked, () -> WrightsClientState.toggleWright(wright.id()))
                    .tip(Component.translatable("menu.wrights.crew_mark_tip"));
            if (visits) {
                parts.button("visit", new Area(394, 100, 56, 15), Component.translatable("menu.wrights.crew_visit"), false, () -> {
                    send.accept(new BlueprintPayloads.VisitWright(wright.id()));
                    if (frame != null) {
                        frame.onClose();
                    }
                });
            }
        }
        String[] names = {"menu.wrights.wrights_stats", "menu.wrights.wrights_modules", "menu.wrights.crew_may", "menu.wrights.crew_move"};
        String[] ids = {"stats", "modules", "may", "goes"};
        for (Card each : Card.values()) {
            parts.button(ids[each.ordinal()], new Area(268 + each.ordinal() * 47, 119, 45, 16), Component.translatable(names[each.ordinal()]), card == each, () -> card = each);
        }
        switch (card) {
            case STATS -> stats(parts, wright);
            case MODULES -> modules(parts, wright);
            case MAY -> may(parts, wright.id());
            case GOES -> moves(parts, wright);
        }
    }

    private void toPort(Row wright) {
        if (frame != null) {
            frame.open(new HangarPage(HangarPage::live, send, lock).at(wright.port()));
        }
    }

    /** While the places for modules show, the server is asked once a second what the player has for them. */
    @Override
    public void tick() {
        if (view == View.WRIGHTS && late-- <= 0) {
            settled = true;
        }
        if (asks != null && view == View.WRIGHTS && ticks++ % 20 == 0) {
            var home = CrewWrights.home(asks.id(), asks.port());
            if (home != null) {
                ModuleHave.ask(home);
            }
        }
    }

    /** Its numbers, where it lives and what it works on. The mod keeps no count of what a wright has done before. */
    private void stats(MenuParts parts, Row wright) {
        Loadout has = wright.unit().parts();
        PortView.Stats now = PortView.Stats.of(has, PortStock.RESEARCH);
        int reach = WrightTier.operationReachCells(has.fabricator()) + WrightTier.corners(has.fabricator(), now.work());
        List<WrightModuleRow.Place> places = CrewWrights.modules.apply(wright.unit());
        long filled = places.stream().filter(place -> place.name() != null).count();
        stat(parts, 0, "speed", Component.literal(now.speed()));
        stat(parts, 1, "work", Component.literal(Integer.toString(now.work())));
        stat(parts, 2, "reach", Component.literal(Integer.toString(reach)));
        stat(parts, 3, "bag", Component.literal(Integer.toString(WrightsConfig.haulCarry(has.fabricator()))));
        stat(parts, 4, "energy", Component.literal(now.energy() + " FE"));
        stat(parts, 5, "modules", Component.translatable("menu.wrights.stats_of", filled, places.size()));
        Component home = wright.port() == null ? Component.translatable("item.wrights.personal_wrightport")
                : CrewWrights.ports.get().stream().filter(port -> port.pos().equals(wright.port())).map(WrightHomes.Port::name).findFirst().orElse(Component.translatable("block.wrights.wrightport"));
        line(parts, "home", 187, home, wright.port() == null ? null : Component.literal(JobCrew.at(wright.port())));
        JobLine job = wright.job();
        line(parts, "job", 203, job == null ? Component.translatable("menu.wrights.wrights_no_job")
                : Component.translatable("menu.wrights.stats_job_at", job.name() == null || job.name().isBlank() ? Component.translatable("menu.wrights.job") : job.name(), WrightsClientState.percent(job)), null);
    }

    /** One number, two beside each other. */
    private static void stat(MenuParts parts, int at, String id, Component value) {
        Component name = Component.translatable("menu.wrights.stats_" + id);
        parts.add("stat/" + id, new Area(272 + at % 2 * 87, 139 + at / 2 * 16, 85, 14), (draw, area, hover) -> {
            draw.framed(area.x(), area.y(), area.w(), area.h(), 2, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.INNER_EDGE);
            float wide = Math.min(42, draw.font.width(value) * 0.85F);
            draw.text(name, area.x() + 4, area.y() + 4, area.w() - wide - 10, 0.8F, HoloStyle.LIGHT_CYAN);
            draw.text(value, area.x() + area.w() - 4 - wide, area.y() + 4, wide, 0.85F, HoloStyle.TEXT);
        }).tip(Component.translatable("menu.wrights.stats_" + id + "_tip"));
    }

    private static void line(MenuParts parts, String id, int y, Component value, @Nullable Component more) {
        Component name = Component.translatable("menu.wrights.stats_" + id);
        parts.add("stat/" + id, new Area(272, y, 172, 14), (draw, area, hover) -> {
            draw.framed(area.x(), area.y(), area.w(), area.h(), 2, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.INNER_EDGE);
            draw.text(name, area.x() + 4, area.y() + 4, 34, 0.8F, HoloStyle.LIGHT_CYAN);
            draw.text(draw.cut(value.getString(), area.w() - 44, 0.85F), area.x() + 40, area.y() + 4, area.w() - 44, 0.85F, HoloStyle.TEXT);
        }).tip(more == null ? value : value.copy().append("\n").append(more));
    }

    /** What is in each place for a module, and the way to its port and its job. */
    private void modules(MenuParts parts, Row wright) {
        List<WrightModuleRow.Place> places = CrewWrights.modules.apply(wright.unit());
        if (places.isEmpty()) {
            parts.wrapped(new Area(272, 146, 172, 30), Component.translatable("menu.wrights.wrights_modules_closed"), 0.9F, HoloStyle.MUTED);
        }
        for (int i = 0; i < places.size(); i++) {
            WrightModuleRow.Place place = places.get(i);
            Component slot = Component.translatable(place.slot().nameKey());
            long have = place.name() == null ? CrewWrights.have.of(wright.id(), wright.port(), place.slot()) : 0;
            Component says = place.name() != null ? Component.translatable("menu.wrights.wrights_module_in", slot, place.name())
                    : have > 0 ? Component.translatable("menu.wrights.wrights_module_have", slot, ModulePick.brief(have)) : Component.translatable("menu.wrights.wrights_module_empty", slot);
            int color = place.name() != null ? HoloStyle.TEXT : have > 0 ? HoloStyle.LIGHT_CYAN : HoloStyle.MUTED;
            MenuParts.Part line = parts.add("place/" + place.slot().id(), new Area(272, 139 + i * 19, 172, 18), (draw, at, hover) -> {
                draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, hover && have > 0 ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE);
                if (place.picture() != null) {
                    place.picture().paint(draw, new Area(at.x() + 1, at.y(), 18, 18));
                } else if (have > 0) {
                    draw.rect(at.x() + 6, at.y() + 8.5F, 8, 1, color);
                    draw.rect(at.x() + 9.5F, at.y() + 5, 1, 8, color);
                }
                MenuParts.overItems(draw, () -> draw.text(draw.cut(says.getString(), at.w() - 26, 0.85F), at.x() + 22, at.y() + 6, at.w() - 26, 0.85F, color));
            }).tip(have > 0 ? says.copy().append("\n").append(Component.translatable("menu.wrights.wrights_module_go")) : says);
            if (have > 0) {
                line.click(() -> toPort(wright));
            }
        }
        parts.button("to_port", new Area(272, 200, 85, 18), Component.translatable("menu.wrights.wrights_open_port"), false, () -> toPort(wright));
        JobLine job = wright.job();
        parts.button("to_job", new Area(359, 200, 85, 18), Component.translatable("menu.wrights.wrights_open_job"), false, () -> {
            if (frame != null && job != null) {
                frame.open(JobsPage.live().page(job.id()));
            }
        }).lock(job == null ? Component.translatable("menu.wrights.wrights_no_job") : null);
    }

    /** Its kinds of job, and one click for all of them. */
    private void may(MenuParts parts, UUID wright) {
        int content = Math.ceilDiv(kinds.size(), 2) * 20 - 2;
        mayScroll = Mth.clamp(mayScroll, 0, Math.max(0, content - MAY.h()));
        parts.scroll(MAY, content, mayScroll, 20, value -> mayScroll = value);
        for (int i = 0; i < kinds.size(); i++) {
            int y = MAY.y() + i / 2 * 20 - mayScroll;
            if (y + 18 > MAY.y() && y < MAY.y() + MAY.h()) {
                JobType type = kinds.get(i);
                box(parts, "may/" + type.id(), new Area(MAY.x() + i % 2 * 87, y, 85, 18), wright, type, CrewWrights.name(type));
            }
        }
        parts.clip(null);
        boolean all = kinds.stream().allMatch(type -> CrewState.choice(type).first(wright));
        parts.button("all", new Area(272, 200, 172, 18), Component.translatable("menu.wrights.crew_all"), all, () -> {
            for (JobType type : kinds) {
                CrewChoice choice = CrewState.choice(type);
                if (all || !choice.first(wright)) {
                    set(type, choice.withPart(wright, all ? CrewChoice.Part.HELP : choice.works() == CrewChoice.Mode.ONLY ? CrewChoice.Part.ONLY : CrewChoice.Part.FIRST));
                }
            }
        }).tip(Component.translatable("menu.wrights.crew_all_tip")).lock(lock.get());
    }

    private void moves(MenuParts parts, Row wright) {
        JobLine job = wright.job();
        List<JobLine> to = WrightsClientState.jobs.stream().filter(line -> !line.finished() && !line.saving()).toList();
        int content = (to.size() + 1) * MOVE_ROW - 2;
        moveScroll = Mth.clamp(moveScroll, 0, Math.max(0, content - MOVES.h()));
        parts.scroll(MOVES, content, moveScroll, MOVE_ROW, value -> moveScroll = value);
        move(parts, 0, wright, Util.NIL_UUID, Component.translatable("menu.wrights.crew_home"), job == null);
        for (int i = 0; i < to.size(); i++) {
            JobLine line = to.get(i);
            move(parts, i + 1, wright, line.id(), Component.literal(line.name()), job != null && job.id().equals(line.id()));
        }
        parts.clip(null);
    }

    private void move(MenuParts parts, int row, Row wright, UUID job, Component label, boolean here) {
        parts.button("move/" + job, new Area(MOVES.x(), MOVES.y() + row * MOVE_ROW - moveScroll, MOVES.w() - 2, MOVE_ROW - 2), label, here, () -> {
            if (!here) {
                send.accept(new BlueprintPayloads.MoveDrone(wright.id(), job));
            }
        }).lock(lock.get());
    }
}
