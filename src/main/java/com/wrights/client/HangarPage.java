package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsConfig;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.drone.WrightportPlaces;
import com.wrights.energy.FusionCore;
import com.wrights.energy.PortEnergy;
import com.wrights.item.ModItems;
import com.wrights.item.PersonalWrightportItem;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.BlueprintPayloads.JobLine;
import com.wrights.network.BlueprintPayloads.PlacedPort;
import com.wrights.network.PortPayloads;
import com.wrights.platform.Ids;

/** The ports a player carries and those they have placed, and the wrights in the chosen one. */
final class HangarPage implements MenuPage {
    /** A port the player carries. */
    record Carried(int kind, int index, Component name, Component where, Swarm swarm, long energy, long capacity, FusionCore.State core) {
        Carried(int kind, int index, Component name, Component where, Swarm swarm, long energy, long capacity) {
            this(kind, index, name, where, swarm, energy, capacity, FusionCore.State.NONE);
        }

    }

    private static final Area LIST = new Area(24, 38, 206, 184);
    private static final Area SIDE = new Area(240, 38, 216, 184);
    private static final Area NAME = new Area(248, 46, 134, 16);
    private static final Area WRIGHTS = new Area(246, 104, 204, 114);
    private static final int ROW = 27;
    private static final int HEAD = 14;
    private static final int WRIGHT_ROW = 29;
    private static final UUID HOME = new UUID(0L, 0L);

    private final Supplier<List<Carried>> carried;
    private final Consumer<CustomPacketPayload> send;
    private final Supplier<Component> lock;
    @Nullable
    private MenuFrame frame;
    @Nullable
    private EditBox name;
    /** The name the server has, or that was sent to it. */
    private String sent = "";
    private int kind = -1;
    private int index;
    @Nullable
    private PlacedPort placed;
    /** The placed port to open on, until the server has told of it. */
    @Nullable
    private BlockPos wanted;
    /** Its dimension, or null for the one the player is in. */
    @Nullable
    private String wantedIn;
    private int scroll;
    private int wrightScroll;
    private int ticks;

    /** @param lock why no wright can be sent home now, or null */
    HangarPage(Supplier<List<Carried>> carried, Consumer<CustomPacketPayload> send, Supplier<Component> lock) {
        this.carried = carried;
        this.send = send;
        this.lock = lock;
    }

    /** Opens on the placed port there, or with null on the one the player wears. */
    HangarPage at(@Nullable BlockPos pos) {
        wanted = pos;
        return this;
    }

    /** Opens on that placed port, in any dimension, or with null on the one the player wears. */
    HangarPage on(@Nullable PortTabs.Chosen port) {
        wantedIn = port == null ? null : port.dimension();
        return at(port == null ? null : port.pos());
    }

    static List<Carried> live() {
        Player player = Minecraft.getInstance().player;
        List<Carried> ports = new ArrayList<>();
        if (player != null) {
            for (WrightportPlaces.Spot spot : WrightportPlaces.list(player)) {
                ItemStack stack = WrightportPlaces.stack(player, spot.kind(), spot.index());
                Component name = stack.isEmpty() ? Component.translatable("item.wrights.personal_wrightport") : stack.getHoverName();
                ports.add(new Carried(spot.kind(), spot.index(), name, WrightportPlaces.where(spot), stack.getItem() instanceof PersonalWrightportItem ? Swarm.from(stack) : Swarm.EMPTY,
                        PortEnergy.itemStored(stack), PortEnergy.itemCapacity(stack), FusionCore.state(stack)));
            }
        }
        return ports;
    }

    @Override
    public String place() {
        return "hangar" + MenuPlaces.at(placed != null ? new PortTabs.Chosen(placed.dimension(), placed.pos())
                : wanted != null && wantedIn != null ? new PortTabs.Chosen(wantedIn, wanted) : null);
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.front_hangar");
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        name = frame.field(NAME, Component.translatable("menu.wrights.hangar_name"), 32);
        name.visible = false;
        send.accept(new BlueprintPayloads.PlacedPortsAsk());
        if (placed != null) {
            choose(placed);
        }
    }

    @Override
    public void closed() {
        rename();
    }

    @Override
    public void entered() {
        rename();
    }

    @Override
    public void tick() {
        if (placed != null && ticks++ % 20 == 0) {
            send.accept(new BlueprintPayloads.PlacedSwarmAsk(placed.dimension(), placed.pos()));
        }
    }

    // ------------------------------------------------------------------ the chosen port

    private static boolean same(@Nullable PlacedPort one, @Nullable PlacedPort two) {
        return one != null && two != null && one.dimension().equals(two.dimension()) && one.pos().equals(two.pos());
    }

    private static String name(PlacedPort port) {
        return port.name() == null ? "" : port.name();
    }

    void choose(PlacedPort port) {
        rename();
        placed = port;
        kind = -1;
        wrightScroll = 0;
        ticks = 1;
        WrightsClientState.placedKnown = false;
        send.accept(new BlueprintPayloads.PlacedSwarmAsk(port.dimension(), port.pos()));
        sent = name(port);
        if (name != null) {
            name.setValue(sent);
            name.visible = true;
        }
    }

    private void choose(Carried port) {
        rename();
        placed = null;
        kind = port.kind();
        index = port.index();
        wrightScroll = 0;
        if (name != null) {
            name.visible = false;
        }
    }

    /** Sends the written name when it is a new one. */
    private void rename() {
        if (placed != null && name != null) {
            rename(name.getValue());
        }
    }

    void rename(String value) {
        if (!value.equals(sent)) {
            sent = value;
            send.accept(new BlueprintPayloads.RenameWrightport(placed.dimension(), placed.pos(), value));
        }
    }

    /** A port that is gone is not chosen any more, and one is always chosen while there are any. */
    @Nullable
    private Carried settle(List<Carried> mine) {
        Minecraft game = Minecraft.getInstance();
        if (wanted != null && (wantedIn != null || game != null && game.level != null)) {
            String here = wantedIn != null ? wantedIn : Ids.of(game.level.dimension()).toString();
            WrightsClientState.placedPorts.stream().filter(port -> port.pos().equals(wanted) && port.dimension().equals(here)).findFirst().ifPresent(port -> {
                wanted = null;
                choose(port);
            });
        }
        if (placed != null) {
            for (PlacedPort port : WrightsClientState.placedPorts) {
                if (same(port, placed)) {
                    placed = port;
                    return null;
                }
            }
            placed = null;
            if (name != null) {
                name.visible = false;
            }
        }
        for (Carried port : mine) {
            if (port.kind() == kind && port.index() == index) {
                return port;
            }
        }
        if (!mine.isEmpty()) {
            choose(mine.getFirst());
            return mine.getFirst();
        }
        if (!WrightsClientState.placedPorts.isEmpty()) {
            choose(WrightsClientState.placedPorts.getFirst());
        }
        return null;
    }

    private boolean known() {
        return WrightsClientState.placedKnown && placed.dimension().equals(WrightsClientState.placedDim) && placed.pos().equals(WrightsClientState.placedPos);
    }

    // ------------------------------------------------------------------ the page

    @Override
    public void parts(MenuParts parts) {
        PortTabs.add(parts, PortTabs.LIST, frame, placed == null ? null : new PortTabs.Chosen(placed.dimension(), placed.pos()));
        Component closed = !WrightsConfig.allowManage() ? Component.translatable("menu.wrights.learn_off") : null;
        if (closed != null) {
            if (name != null) {
                name.visible = false;
            }
            parts.wrapped(new Area(90, 110, 300, 40), closed, 1.2F, HoloStyle.TEXT);
            return;
        }
        List<Carried> mine = carried.get();
        Carried own = settle(mine);
        if (name != null) {
            name.visible = placed != null;
        }
        list(parts, mine, own);
        parts.panel(SIDE, HoloStyle.INNER_EDGE);
        if (own != null) {
            own(parts, own);
        } else if (placed != null) {
            placed(parts);
        } else {
            parts.wrapped(new Area(SIDE.x() + 8, 110, SIDE.w() - 16, 40), Component.translatable("menu.wrights.hangar_empty"), 1F, HoloStyle.MUTED);
        }
        if (!WrightsClientState.markedPorts.isEmpty()) {
            parts.button("unmark", new Area(116, 228, 114, 22), Component.translatable("menu.wrights.clear_highlights"), false, WrightsClientState.markedPorts::clear);
        }
    }

    /** The whole screen of the chosen port. */
    @Override
    @Nullable
    public Action action() {
        if (!WrightsConfig.allowManage()) {
            return null;
        }
        if (placed != null) {
            PlacedPort port = placed;
            return PortTabs.opens(PortTabs.lock.apply(new PortTabs.Chosen(port.dimension(), port.pos())), () -> send.accept(new PortPayloads.Open(port.pos())));
        }
        return carried.get().stream().filter(port -> port.kind() == kind && port.index() == index).findFirst()
                .map(port -> PortTabs.opens(null, () -> send.accept(new PortPayloads.OpenCarried(port.kind(), port.index())))).orElse(null);
    }

    private void list(MenuParts parts, List<Carried> mine, @Nullable Carried own) {
        List<PlacedPort> ports = WrightsClientState.placedPorts;
        int content = 2 * HEAD + (Math.max(1, mine.size()) + Math.max(1, ports.size())) * ROW;
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - LIST.h()));
        parts.scroll(LIST, content, scroll, ROW, value -> scroll = value);
        int y = LIST.y() - scroll;
        y = head(parts, y, "menu.wrights.hangar_carried", mine.isEmpty() ? "menu.wrights.manage_none" : null);
        for (Carried port : mine) {
            Component line = Component.translatable("menu.wrights.hangar_line", port.where(), port.swarm().units().size());
            row(parts, "own/" + port.kind() + "/" + port.index(), y, () -> new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()), port.name(), line, port == own, false, () -> {
                wanted = null;
                choose(port);
            });
            y += ROW;
        }
        y = head(parts, y, "menu.wrights.hangar_placed", ports.isEmpty() ? "menu.wrights.placed_none" : null);
        for (PlacedPort port : ports) {
            Component title = name(port).isBlank() ? Component.translatable("block.wrights.wrightport") : WrightportBlockEntity.titled(port.name());
            Component line = Component.translatable("menu.wrights.hangar_line", JobCrew.at(port.pos()), port.units());
            row(parts, "placed/" + port.dimension() + "/" + port.pos().toShortString(), y, () -> new ItemStack(ModBlocks.WRIGHTPORT.get()), title, line, same(port, placed), WrightsClientState.portMarked(port.dimension(), port.pos()), () -> {
                wanted = null;
                choose(port);
            });
            y += ROW;
        }
        parts.clip(null);
    }

    /** @return where the rows under it start */
    private static int head(MenuParts parts, int y, String title, @Nullable String none) {
        parts.text(new Area(LIST.x(), y + 3, LIST.w() - 6, 9), Component.translatable(title), 0.9F, HoloStyle.LIGHT_CYAN);
        if (none != null) {
            parts.text(new Area(LIST.x() + 6, y + HEAD + 7, LIST.w() - 12, 9), Component.translatable(none), 0.9F, HoloStyle.MUTED);
            return y + HEAD + ROW;
        }
        return y + HEAD;
    }

    private static void row(MenuParts parts, String id, int y, Supplier<ItemStack> port, Component title, Component line, boolean on, boolean marked, Runnable click) {
        if (y + ROW <= LIST.y() || y >= LIST.y() + LIST.h()) {
            return;
        }
        parts.add(id, new Area(LIST.x(), y, LIST.w() - 6, ROW - 2), (draw, at, hover) -> {
            draw.button(at.x(), at.y(), at.w(), at.h(), on, hover);
            draw.item(port.get(), at.x() + 14, at.y() + at.h() / 2F, 18);
            draw.text(title, at.x() + 28, at.y() + 4, at.w() - 35, 0.95F, marked ? 0xFFF2D48A : HoloStyle.TEXT);
            draw.text(line, at.x() + 28, at.y() + 15, at.w() - 35, 0.8F, HoloStyle.MUTED);
        }).click(click);
    }

    private void own(MenuParts parts, Carried port) {
        parts.text(new Area(248, 46, 200, 14), port.name(), 1.3F, HoloStyle.TEXT);
        int percent = port.capacity() <= 0 ? 0 : (int) Math.min(100, port.energy() * 100 / port.capacity());
        boolean free = port.core() == FusionCore.State.RUNNING;
        Component stored = Component.literal(String.format(java.util.Locale.ROOT, "%,d / %,d FE", port.energy(), port.capacity()));
        parts.text(new Area(248, 68, 96, 9), Component.translatable("menu.wrights.front_energy", free ? "\u221E" : percent + "%"), 0.9F, free ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN);
        parts.add("energy", new Area(248, 79, 96, 7), (draw, at, hover) -> draw.bar(at.x(), at.y(), at.w(), at.h(), 10, free ? 1F : percent / 100F, free ? 0xFFFFFFFF : HoloStyle.CYAN))
                .tip(port.core() == FusionCore.State.NONE ? stored : FusionCore.line(port.core(), (int) port.capacity()));
        parts.toggle("range", new Area(354, 72, 96, 16), Component.translatable("menu.wrights.hangar_range"), WrightportBounds.personalShowing(), WrightportBounds::togglePersonal)
                .tip(Component.translatable("menu.wrights.hangar_range_tip"));
        wrights(parts, port.swarm());
    }

    private void placed(MenuParts parts) {
        PlacedPort port = placed;
        parts.button("rename", new Area(386, 46, 64, 16), Component.translatable("menu.wrights.rename"), false, () -> {
            if (name != null && name.getValue().equals(sent) && frame != null) {
                frame.write(name);
            } else {
                rename();
            }
        });
        Component where = Component.literal(JobCrew.at(port.pos()));
        Minecraft game = Minecraft.getInstance();
        if (game != null && game.level != null && !Ids.of(game.level.dimension()).toString().equals(port.dimension())) {
            where = where.copy().append(" (" + port.dimension().substring(port.dimension().indexOf(':') + 1) + ")");
        }
        if (port.unowned()) {
            where = where.copy().append(", ").append(Component.translatable("block.wrights.wrightport.no_owner"));
        }
        parts.text(new Area(248, 67, 200, 9), where, 0.9F, HoloStyle.LIGHT_CYAN);
        boolean marked = WrightsClientState.portMarked(port.dimension(), port.pos());
        parts.button("mark", new Area(248, 79, 98, 15), Component.translatable(marked ? "menu.wrights.mark_on" : "menu.wrights.mark"), marked, () -> WrightsClientState.togglePortMark(port.dimension(), port.pos()))
                .tip(Component.translatable("menu.wrights.hangar_mark_tip"));
        if (JobCrew.visits()) {
            parts.button("visit", new Area(352, 79, 98, 15), Component.translatable("menu.wrights.crew_visit"), false, () -> {
                send.accept(new BlueprintPayloads.PlacedVisit(port.dimension(), port.pos()));
                if (frame != null) {
                    frame.onClose();
                }
            }).lock(lock.get());
        }
        if (known() && !WrightsClientState.placedMissing) {
            wrights(parts, WrightsClientState.placedSwarm);
        } else {
            parts.text(new Area(248, 108, 200, 9), Component.translatable(known() ? "menu.wrights.placed_missing" : "menu.wrights.placed_loading"), 0.9F, HoloStyle.MUTED);
        }
    }

    private void wrights(MenuParts parts, Swarm swarm) {
        List<Swarm.Unit> units = swarm.units();
        if (units.isEmpty()) {
            parts.wrapped(new Area(248, 108, 200, 40), Component.translatable("menu.wrights.hangar_no_wrights"), 0.9F, HoloStyle.MUTED);
            return;
        }
        int content = units.size() * WRIGHT_ROW - 2;
        wrightScroll = Mth.clamp(wrightScroll, 0, Math.max(0, content - WRIGHTS.h()));
        parts.scroll(WRIGHTS, content, wrightScroll, WRIGHT_ROW, value -> wrightScroll = value);
        for (int i = 0; i < units.size(); i++) {
            int y = WRIGHTS.y() + i * WRIGHT_ROW - wrightScroll;
            if (y + WRIGHT_ROW <= WRIGHTS.y() || y >= WRIGHTS.y() + WRIGHTS.h()) {
                continue;
            }
            Swarm.Unit unit = units.get(i);
            Component title = unit.title(i + 1);
            JobLine job = WrightsClientState.jobs.stream().filter(line -> !line.finished() && line.crew().contains(unit.id())).findFirst().orElse(null);
            BlueprintPayloads.WrightSpot spot = WrightsClientState.wrightSpot(unit.id());
            Component status = job != null ? Component.translatable("menu.wrights.wright_on_job", job.name() == null || job.name().isBlank() ? Component.translatable("menu.wrights.job") : job.name())
                    : Component.translatable(spot != null && spot.state() == 1 ? "menu.wrights.wright_flying" : "menu.wrights.wright_home");
            int room = WRIGHTS.w() - 44 - (job != null ? 62 : 0);
            parts.add("wright/" + unit.id(), new Area(WRIGHTS.x(), y, WRIGHTS.w() - 6, WRIGHT_ROW - 2), (draw, at, hover) -> {
                draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.INNER_EDGE);
                draw.item(WrightPicture.item(unit.parts()), at.x() + 14, at.y() + at.h() / 2F, 20);
                draw.text(title, at.x() + 30, at.y() + 4, room * 0.55F, 0.9F, HoloStyle.TEXT);
                float wide = Math.min(room * 0.42F, draw.font.width(status) * 0.8F);
                draw.text(status, at.x() + 30 + room - wide, at.y() + 5, wide, 0.8F, job != null ? HoloStyle.LIGHT_CYAN : MenuParts.GOOD);
                float x = at.x() + 30;
                x += draw.text(WrightTier.number(unit.parts().chassis()), x, at.y() + 16, room / 5F - 3, 0.75F, HoloStyle.TEXT) + 8;
                for (PartSlot slot : PartSlot.values()) {
                    int tier = unit.parts().tier(slot);
                    x += draw.text(Component.translatable(WrightTier.nameKey(tier)), x, at.y() + 16, room / 5F - 4, 0.75F, WrightTier.textColor(tier) | 0xFF000000) + 5;
                }
            }).tip(parts(unit.parts()));
            if (job != null) {
                parts.button("home/" + unit.id(), new Area(WRIGHTS.x() + WRIGHTS.w() - 70, y + 5, 60, 17), Component.translatable("menu.wrights.wright_send_home"), false,
                        () -> send.accept(new BlueprintPayloads.MoveDrone(unit.id(), HOME))).lock(lock.get());
            }
        }
        parts.clip(null);
    }

    /** Every part with its tier, one on each line. */
    static Component parts(Loadout fitted) {
        var lines = Component.empty().append(WrightTier.called(fitted.chassis()));
        for (PartSlot slot : PartSlot.values()) {
            lines.append("\n").append(Component.translatable("menu.wrights.hangar_part", Component.translatable("part.wrights." + slot.getSerializedName()),
                    Component.translatable(WrightTier.nameKey(fitted.tier(slot)))));
        }
        return lines;
    }
}
