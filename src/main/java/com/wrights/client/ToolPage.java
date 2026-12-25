package com.wrights.client;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.crew.JobType;
import com.wrights.item.ControllerItem;

/** Build and Dig, and Harvest under Routines: the tools, and the few settings of the chosen one. Dig has the four ways to dig too. Everything else is under More settings. */
final class ToolPage implements MenuPage {
    private static final int[] RAIL_X = {52, 116};
    private static final int RAIL_Y = 70;
    private static final int RAIL_STEP = 62;
    private static final Area NAME = new Area(168, 36, 180, 18);
    private static final Area ABOUT = new Area(168, 60, 288, 40);
    private static final Area PREVIEW = new Area(168, 108, 132, 108);
    private static final Area SETTINGS = new Area(312, 103, 144, 90);
    private static final Area LINE = new Area(312, 195, 144, 9);
    private static final Area MORE = new Area(312, 205, 144, 17);

    /** "build", "dig" or "routines". */
    private final String group;
    private final Supplier<List<HoldMenu.Entry>> tree;
    private final Consumer<String> open;
    private final MenuPreview preview = new MenuPreview();
    private String tool;
    @Nullable
    private MenuFrame frame;

    /** @param open opens another page of the menu by its name */
    ToolPage(String group, String tool, Supplier<List<HoldMenu.Entry>> tree, Consumer<String> open) {
        this.group = group;
        this.tool = tool;
        this.tree = tree;
        this.open = open;
    }

    ToolView view() {
        return ToolViews.of(tool, this::go);
    }

    private void go(String page) {
        if (page.equals("dig_levels") && frame != null) {
            frame.open(new DigLevelsPage());
            return;
        }
        if (page.equals("shapes") && frame != null) {
            frame.open(new ShapesPage(frame::back));
        } else {
            open.accept(page);
        }
    }

    private HoldMenu.Entry group() {
        return tree.get().stream().filter(entry -> entry.id().equals(group)).findFirst().orElse(null);
    }

    @Override
    public Component title() {
        return group.equals("routines") ? RoutineTabs.title() : Component.translatable(group.equals("dig") ? "hud.wrights.hold_dig" : "hud.wrights.main_build");
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        MenuStock.forget();
    }

    @Override
    public void tick() {
        if (group.equals("build")) {
            MenuStock.tick();
        }
    }

    @Override
    public void released(double x, double y) {
        preview.released();
    }

    static Component ready(int wrights) {
        return wrights == 0 ? Component.translatable("menu.wrights.tool_nobody") : wrights == 1 ? Component.translatable("menu.wrights.tool_one_ready")
                : Component.translatable("menu.wrights.tool_ready", wrights);
    }

    @Override
    public Component foot() {
        return ready(WrightsClientState.freeWrights());
    }

    @Override
    public Action action() {
        ToolView view = view();
        return new Action(Component.translatable(view.useKey()), lock(), Component.translatable("menu.wrights.tool_use_tip"), view.use());
    }

    @Nullable
    private Component lock() {
        HoldMenu.Entry all = group();
        if (all != null) {
            for (HoldMenu.Entry entry : all.children()) {
                if (entry.id().equals(tool) && entry.locked()) {
                    return Component.translatable(entry.lockedKey());
                }
            }
            if (all.locked()) {
                return Component.translatable(all.lockedKey());
            }
        }
        Minecraft game = Minecraft.getInstance();
        return game != null && ControllerItem.isHeld(game.player) ? null : Component.translatable("menu.wrights.controller_needed");
    }

    @Override
    public void parts(MenuParts parts) {
        ToolView view = view();
        if (group.equals("dig")) {
            tabs(parts);
            dig(parts, view);
            return;
        }
        if (group.equals("routines")) {
            RoutineTabs.add(parts, RoutineTabs.HARVEST, frame);
            parts.wrapped(new Area(24, 36, 432, 20), view.about(), 0.9F, HoloStyle.LIGHT_CYAN);
            dig(parts, view);
            return;
        }
        rail(parts);
        parts.text(NAME, Component.translatable(view.nameKey()), 2F, HoloStyle.TEXT);
        if (view.about() != null) {
            parts.wrapped(ABOUT, view.about(), 0.9F, HoloStyle.LIGHT_CYAN);
        }
        for (int i = 0; i < view.picks().size(); i++) {
            ToolView.Pick pick = view.picks().get(i);
            parts.tile("pick/" + pick.id(), new Area(168 + Math.round(i * 41.5F), 58, 38, 42), pick.icon(), Component.translatable(pick.labelKey()), pick.on(), pick.run())
                    .lock(MenuSetting.text(pick.lockedKey())).tip(Component.translatable(pick.labelKey()));
        }
        preview.add(parts, PREVIEW, view);
        MenuSetting.add(parts, view.simple(), SETTINGS.x(), SETTINGS.y(), SETTINGS.w());
        line(parts, view);
        more(parts, view);
    }

    private void more(MenuParts parts, ToolView view) {
        if (!view.more().isEmpty()) {
            parts.button("more", MORE, Component.translatable("menu.wrights.tool_more"), false, () -> {
                if (frame != null) {
                    frame.open(new MorePage(this::view, view.more().keySet().iterator().next()));
                }
            });
        }
    }

    /** The digging tools in a row, so the four ways to dig have the whole width under them. */
    private void tabs(MenuParts parts) {
        HoldMenu.Entry all = group();
        List<HoldMenu.Entry> tools = all == null ? List.of() : all.children();
        List<Area> places = tools.isEmpty() ? List.of() : QuickEditLayout.split(new Area(24, 36, 432, 20), tools.size(), 4);
        for (int i = 0; i < tools.size(); i++) {
            HoldMenu.Entry entry = tools.get(i);
            parts.button("rail/" + entry.id(), places.get(i), Component.translatable(entry.labelKey()), entry.id().equals(tool), () -> choose(entry.id()))
                    .tip(ToolViews.of(entry.id(), this::go).about()).lock(MenuSetting.text(entry.lockedKey()));
        }
    }

    private void dig(MenuParts parts, ToolView view) {
        if (view.note() == null) {
            preview.add(parts, new Area(24, 64, 132, 152), view);
            parts.text(new Area(168, 64, 288, 18), Component.translatable(view.nameKey()), 2F, HoloStyle.TEXT);
            parts.wrapped(new Area(168, 88, 288, 30), view.about(), 0.9F, HoloStyle.LIGHT_CYAN);
            MenuSetting.add(parts, view.simple(), 168, 126, 288);
            return;
        }
        List<Area> places = QuickEditLayout.split(new Area(24, 61, view.blocks() < 0 ? 432 : 318, MenuParts.NUMBER_H), view.simple().size(), 12);
        for (int i = 0; i < places.size(); i++) {
            Area at = places.get(i);
            MenuSetting setting = view.simple().get(i);
            setting.add(parts, at.x(), at.y() + Math.max(0, (at.h() - setting.height(at.w())) / 2), at.w());
        }
        if (view.blocks() >= 0) {
            int most = WrightsConfig.maxMineBlocks();
            boolean over = view.id().equals("quarry") && view.blocks() > most;
            parts.wrapped(new Area(354, 62, 102, 27), over ? Component.translatable("menu.wrights.mine_blocks_over", WrightsUi.count(view.blocks()), WrightsUi.count(most)) : count(view),
                    over ? 0.85F : 1F, over ? MenuParts.BAD : HoloStyle.TEXT);
        }
        DigCards.parts(parts, view.blocks(), view.id().equals("quarry") ? new int[] {WrightsClientConfig.mineWidth(), WrightsClientConfig.mineHeight(), WrightsClientConfig.mineDepth()} : null,
                switch (view.id()) {
                    case "quarry" -> JobType.QUARRY;
                    case "harvest" -> JobType.HARVEST;
                    case "ores" -> JobType.ORES;
                    default -> JobType.TUNNEL;
                });
        DigCards.where(parts, view.note());
        more(parts, view);
    }

    private void rail(MenuParts parts) {
        HoldMenu.Entry all = group();
        List<HoldMenu.Entry> tools = all == null ? List.of() : all.children();
        for (int i = 0; i < tools.size(); i++) {
            HoldMenu.Entry entry = tools.get(i);
            parts.platform("rail/" + entry.id(), RAIL_X[i % 2], RAIL_Y + i / 2 * RAIL_STEP, 28, 0.62F, entry.icon(), Component.translatable(entry.labelKey()), 0.9F, 60,
                    entry.id().equals(tool), i, () -> choose(entry.id())).lock(MenuSetting.text(entry.lockedKey()));
        }
        parts.add("line", new Area(156, 38, 1, 182), (draw, at, hover) -> draw.rect(at.x(), at.y(), 1, at.h(), HoloStyle.INNER_EDGE));
    }

    private void choose(String id) {
        tool = id;
        if (group.equals("dig")) {
            WrightsClientConfig.setMineStyle(ToolViews.style(id));
        }
    }

    /** Whether there are blocks enough. */
    private void line(MenuParts parts, ToolView view) {
        if (view.note() != null) {
            view.note().add(parts, LINE.x(), LINE.y() - 1, LINE.w());
        } else if (count(view) != null) {
            parts.text(LINE, count(view), 0.9F, HoloStyle.LIGHT_CYAN);
        }
    }

    /** How many blocks it is, with whether there are enough when that is known. */
    @Nullable
    static Component count(ToolView view) {
        if (view.blocks() < 0) {
            return view.needs() ? Component.translatable("menu.wrights.tool_too_many") : null;
        }
        Component stock = view.needs() ? MenuStock.line(view.blocks()) : null;
        return stock != null ? stock : Component.translatable(view.id().equals("swap") ? "menu.wrights.tool_up_to" : "menu.wrights.mine_blocks", WrightsUi.count(view.blocks()));
    }
}
