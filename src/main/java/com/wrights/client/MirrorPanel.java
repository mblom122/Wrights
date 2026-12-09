package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;

/**
 * The Mirror page. What a mirror needs to work (mode, style, axis or copies, the anchor) is always
 * on show; copy options, mirror mining and material priority sit in groups that fold away.
 * Everything drawn registers its own click area, so drawing and clicking cannot drift apart.
 */
final class MirrorPanel {
    private static final int GAP = 6;
    private static final String FOLD_MORE = "mirror.copy";
    private static final String FOLD_MINE = "mirror.mine";
    private static final String FOLD_SUPPLY = "mirror.supply";

    private final WrightsMenuScreen s;
    private final List<Hit> hits = new ArrayList<>();
    private int viewTop;
    private int bodyW;
    /** Top of the copies slider this frame, or -1 when the page shows axis cards instead. */
    private int sliderY = -1;
    /** Cursor for hover tests: moved far away while it is outside the scrolling view. */
    private int mouseX;
    private int mouseY;

    MirrorPanel(WrightsMenuScreen s) {
        this.s = s;
    }

    void renderMirror(GuiGraphics graphics, int realMouseX, int realMouseY) {
        hits.clear();
        s.mirrorTip = null;
        sliderY = -1;
        int x = s.listX + 8;
        int w = Math.max(120, s.panelX + s.panelW - 28 - s.listX);
        s.mirrorBodyX = x;
        bodyW = w;
        viewTop = s.panelY + 40;
        // Keep the page above the shared Use and Close buttons.
        int closeTop = s.closeButton != null && s.closeButton.visible ? s.closeButton.getY() - 6 : s.panelY + s.panelH - 28;
        s.mirrorViewH = Math.max(40, closeTop - viewTop);
        s.mirrorScroll = Mth.clamp(s.mirrorScroll, 0, Math.max(0, s.mirrorContentH - s.mirrorViewH));
        boolean inside = realMouseY >= viewTop && realMouseY < viewTop + s.mirrorViewH;
        mouseX = inside ? realMouseX : -10000;
        mouseY = inside ? realMouseY : -10000;
        graphics.enableScissor(x - 4, viewTop, x + w + 4, viewTop + s.mirrorViewH);
        int y = viewTop - s.mirrorScroll;
        int lineEnd = x + w;

        graphics.drawString(s.font(), Component.translatable("menu.wrights.mirror_title"), x, y + 2, WrightsUi.COPPER, false);
        Component ghosts = Component.translatable("menu.wrights.mirror_on");
        int ghostsW = WrightsUi.TOGGLE_LABEL + s.font().width(ghosts);
        toggle(graphics, x + w - ghostsW, y, ghostsW, WrightsClientConfig.MIRROR_ON.get(), true,
                "menu.wrights.mirror_on", "menu.wrights.mirror_on_hint",
                () -> WrightsClientConfig.setMirrorOn(!WrightsClientConfig.MIRROR_ON.get()));
        y += 18;

        boolean blocksOn = WrightsConfig.allowMirrorBlocks();
        boolean plansOn = WrightsConfig.allowMirrorBlueprints();
        boolean blocks = WrightsClientConfig.mirrorBlocks();
        y = section(graphics, x, y, lineEnd, "menu.wrights.mirror_mode", "menu.wrights.mirror_mode_hint", true);
        int modeX = x;
        if (blocksOn) {
            int width = plansOn ? (w - GAP) / 2 : w;
            card(graphics, modeX, y, width, 28, blocks, "menu.wrights.mirror_blocks", () -> WrightsClientConfig.setMirrorBlocks(true));
            modeX += width + GAP;
        }
        if (plansOn) {
            card(graphics, modeX, y, x + w - modeX, 28, !blocksOn || !blocks, "menu.wrights.mirror_blueprints", () -> WrightsClientConfig.setMirrorBlocks(false));
        }
        y += 36;

        int axes = WrightsClientConfig.MIRROR_AXES.get() & 7;
        boolean axisMode = WrightsConfig.allowMirrorAxes() && axes != 0;
        if (WrightsConfig.allowMirrorAxes()) {
            y = section(graphics, x, y, lineEnd, "menu.wrights.mirror_style", "menu.wrights.mirror_style_hint", false);
            int styleW = (w - GAP) / 2;
            card(graphics, x, y, styleW, 28, axisMode, "menu.wrights.mirror_style_axis", WrightsClientConfig::setMirrorStyleAxes);
            card(graphics, x + styleW + GAP, y, w - styleW - GAP, 28, !axisMode, "menu.wrights.mirror_style_face", WrightsClientConfig::setMirrorStyleAnchored);
            y += 36;
        }
        if (axisMode) {
            y = section(graphics, x, y, lineEnd, "menu.wrights.mirror_axis", "menu.wrights.mirror_axis_hint", false);
            int axisW = Math.max(36, (w - GAP * 2) / 3);
            String[] axisNames = {"menu.wrights.mirror_axis_x", "menu.wrights.mirror_axis_y", "menu.wrights.mirror_axis_z"};
            int[] axisBits = {com.wrights.blueprint.Mirror.AXIS_X, com.wrights.blueprint.Mirror.AXIS_Y, com.wrights.blueprint.Mirror.AXIS_Z};
            for (int i = 0; i < axisNames.length; i++) {
                int cardX = x + (axisW + GAP) * i;
                int width = i == axisNames.length - 1 ? x + w - cardX : axisW;
                int bit = 1 << i;
                card(graphics, cardX, y, width, 28, (axes & axisBits[i]) != 0, axisNames[i], () -> WrightsClientConfig.toggleMirrorAxis(bit));
            }
            y += 36;
        } else {
            y = section(graphics, x, y, lineEnd, "menu.wrights.mirror_pattern", "menu.wrights.mirror_pattern_hint", false);
            int copies = WrightsConfig.allowedPattern(WrightsClientConfig.MIRROR_PATTERN.get());
            int maxCopies = Math.max(1, WrightsConfig.maxMirrorCopies());
            int numberW = Math.max(16, s.font().width("32"));
            int sliderW = Math.max(40, w - numberW - 8);
            sliderY = y;
            s.mirrorCardW = sliderW;
            WrightsUi.slider(graphics, x, y, sliderW, copies - 1, Math.max(1, maxCopies - 1));
            graphics.drawString(s.font(), Integer.toString(copies), x + sliderW + 8, y + 2, WrightsUi.TEXT, false);
            y += 18;
        }

        y = section(graphics, x, y + 2, lineEnd, "menu.wrights.mirror_section_anchor", "menu.wrights.mirror_section_anchor_hint", false);
        y += drawStatus(graphics, x, y, w) + 6;
        String dimension = dimension();
        boolean here = WrightsClientConfig.mirrorPlaced(dimension);
        boolean set = WrightsClientConfig.MIRROR_SET.get();
        int clearW = Math.min(108, Math.max(72, (w - 8) / 2));
        int highlightW = Math.max(72, w - 8 - clearW);
        button(graphics, x, y, highlightW, "menu.wrights.mirror_highlight", "menu.wrights.mirror_highlight_hint", WrightsUi.Kind.GOOD, here, () -> {
            WrightsClientState.glowMirrorAnchor(dimension, WrightsClientConfig.mirrorAnchor());
            if (s.minecraft() != null) {
                s.minecraft().setScreen(null);
            }
        });
        button(graphics, x + highlightW + 8, y, clearW, "menu.wrights.mirror_clear", "menu.wrights.mirror_clear_hint", WrightsUi.Kind.DANGER, set, WrightsClientConfig::clearMirror);
        y += 26;

        y = drawMore(graphics, x, y, w, blocks);
        if (blocks && WrightsConfig.allowMirrorMine()) {
            y = drawMine(graphics, x, y, w);
        }
        y = drawSupply(graphics, x, y, w);

        s.mirrorContentH = y + 2 - (viewTop - s.mirrorScroll);
        graphics.disableScissor();
        s.mirrorScroll = Mth.clamp(s.mirrorScroll, 0, Math.max(0, s.mirrorContentH - s.mirrorViewH));
        WrightsUi.scrollBar(graphics, x + w + 1, viewTop, s.mirrorViewH, s.mirrorScroll, s.mirrorContentH);
    }

    /** What is copied along with the blocks. */
    private int drawMore(GuiGraphics graphics, int x, int y, int w, boolean blocks) {
        boolean nbt = WrightsClientConfig.COPY_NBT_BLOCKS.get();
        boolean settingsOn = WrightsConfig.copySettings();
        boolean replaceOn = blocks && WrightsConfig.allowMirrorReplace();
        List<String> onNow = new ArrayList<>();
        if (nbt) {
            onNow.add("screen.wrights.copy_nbt_blocks");
        }
        if (nbt && settingsChosen()) {
            onNow.add("screen.wrights.copy_nbt_settings");
        }
        if (nbt && allChosen()) {
            onNow.add("screen.wrights.copy_nbt_all");
        }
        if (WrightsClientConfig.MIRROR_SHAPES.get()) {
            onNow.add("menu.wrights.mirror_shapes");
        }
        if (replaceOn && WrightsClientConfig.mirrorReplace()) {
            onNow.add("menu.wrights.mirror_replace");
        }
        if (!fold(graphics, x, y, w, FOLD_MORE, "menu.wrights.fold_copy", "menu.wrights.fold_copy_hint", summary(onNow))) {
            return y + WrightsUi.FOLD_H + 4;
        }
        y += WrightsUi.FOLD_H + 6;
        int col = (w - GAP) / 2;
        int right = x + col + GAP;
        toggle(graphics, x, y, col, nbt, true, "screen.wrights.copy_nbt_blocks", "screen.wrights.copy_nbt_blocks_hint",
                () -> WrightsClientConfig.setCopyNbtBlocks(!WrightsClientConfig.COPY_NBT_BLOCKS.get()));
        String settingsHint = settingsOn
                ? (WrightsConfig.copySettingsWhitelist() ? "screen.wrights.copy_nbt_settings_whitelist_hint" : "screen.wrights.copy_nbt_settings_hint")
                : "screen.wrights.copy_off_hint";
        toggle(graphics, right, y, col, settingsChosen(), nbt && settingsOn, "screen.wrights.copy_nbt_settings", settingsHint,
                () -> WrightsClientConfig.setCopyNbtSettings(!WrightsClientConfig.COPY_NBT_SETTINGS.get()));
        y += 16;
        String allHint = WrightsConfig.copyAll() ? "screen.wrights.copy_nbt_all_hint" : "screen.wrights.copy_off_hint";
        toggle(graphics, x, y, col, allChosen(), nbt && allUsable(), "screen.wrights.copy_nbt_all", allHint,
                () -> WrightsClientConfig.setCopyNbtAll(!WrightsClientConfig.COPY_NBT_ALL.get()));
        toggle(graphics, right, y, col, WrightsClientConfig.MIRROR_SHAPES.get(), true, "menu.wrights.mirror_shapes", "menu.wrights.mirror_shapes_hint",
                () -> WrightsClientConfig.setMirrorShapes(!WrightsClientConfig.MIRROR_SHAPES.get()));
        y += 16;
        if (replaceOn) {
            toggle(graphics, x, y, w, WrightsClientConfig.mirrorReplace(), true, "menu.wrights.mirror_replace", "menu.wrights.mirror_replace_hint",
                    () -> WrightsClientConfig.setMirrorReplace(!WrightsClientConfig.mirrorReplace()));
            y += 16;
        }
        return y + 4;
    }

    /** Mirror mining: breaking a block breaks its mirrored copies too. */
    private int drawMine(GuiGraphics graphics, int x, int y, int w) {
        boolean mine = WrightsClientConfig.mirrorMine();
        Component state = Component.translatable(mine ? "menu.wrights.on" : "menu.wrights.off");
        if (!fold(graphics, x, y, w, FOLD_MINE, "menu.wrights.fold_mining", "menu.wrights.fold_mining_hint", state)) {
            return y + WrightsUi.FOLD_H + 4;
        }
        y += WrightsUi.FOLD_H + 6;
        toggle(graphics, x, y, w, mine, true, "menu.wrights.mirror_mine", "menu.wrights.mirror_mine_hint",
                () -> WrightsClientConfig.setMirrorMine(!WrightsClientConfig.mirrorMine()));
        y += 16;
        if (mine) {
            int half = (w - GAP) / 2;
            boolean any = WrightsClientConfig.mirrorMineAny();
            card(graphics, x, y, half, 22, !any, "menu.wrights.mirror_mine_same", () -> WrightsClientConfig.setMirrorMineAny(false));
            card(graphics, x + half + GAP, y, w - half - GAP, 22, any, "menu.wrights.mirror_mine_any", () -> WrightsClientConfig.setMirrorMineAny(true));
            y += 28;
            if (WrightsConfig.allowVoidBlocks()) {
                toggle(graphics, x, y, w, WrightsClientConfig.mirrorMineVoid(), true, "menu.wrights.mirror_mine_void", "menu.wrights.mirror_mine_void_hint",
                        () -> WrightsClientConfig.setMirrorMineVoid(!WrightsClientConfig.mirrorMineVoid()));
                y += 16;
            }
        }
        return y + 4;
    }

    /** Where the wrights take their blocks from first. */
    private int drawSupply(GuiGraphics graphics, int x, int y, int w) {
        Component order = Component.literal(WrightsClientConfig.supplyOrderSummary());
        if (!fold(graphics, x, y, w, FOLD_SUPPLY, "menu.wrights.fold_supply", "menu.wrights.fold_supply_hint", order)) {
            return y + WrightsUi.FOLD_H + 4;
        }
        y += WrightsUi.FOLD_H + 6;
        graphics.drawString(s.font(), s.font().plainSubstrByWidth(order.getString(), Math.max(8, w)), x, y, WrightsUi.MUTED, false);
        y += 12;
        button(graphics, x, y, w, "menu.wrights.shape_priority_edit", null, WrightsUi.Kind.NORMAL, true,
                () -> s.minecraft().setScreen(new ShapePriorityScreen(s)));
        return y + 22;
    }

    private int drawStatus(GuiGraphics graphics, int x, int y, int w) {
        String dimension = dimension();
        boolean placed = WrightsClientConfig.mirrorPlaced(dimension);
        boolean armed = WrightsClientConfig.mirrorArmed(dimension);
        int height = placed ? 52 : 34;
        WrightsUi.status(graphics, x, y, w, height, placed ? WrightsUi.CYAN : WrightsUi.COPPER_DIM);
        if (!WrightsClientConfig.MIRROR_SET.get()) {
            drawWrapped(graphics, Component.translatable("menu.wrights.mirror_none"), x + 10, y + 6, w - 16, WrightsUi.TEXT);
        } else if (!placed) {
            drawWrapped(graphics, Component.translatable("menu.wrights.mirror_other_world"), x + 10, y + 6, w - 16, WrightsUi.TEXT);
        } else {
            net.minecraft.core.BlockPos anchor = WrightsClientConfig.mirrorAnchor();
            Direction.Axis axis = Direction.from3DDataValue(WrightsClientConfig.MIRROR_FACE.get()).getAxis();
            graphics.drawString(s.font(), Component.translatable("menu.wrights.mirror_anchor", anchor.getX(), anchor.getY(), anchor.getZ(), Component.translatable(axisKey(axis))), x + 10, y + 6, WrightsUi.TEXT, false);
            int copies = com.wrights.blueprint.Mirror.copyCount(WrightsClientConfig.MIRROR_PATTERN.get(), WrightsClientConfig.MIRROR_AXES.get());
            graphics.drawString(s.font(), Component.translatable(armed ? "menu.wrights.mirror_copies" : "menu.wrights.mirror_paused", copies), x + 10, y + 18, armed ? WrightsUi.CYAN : WrightsUi.MUTED, false);
            int faceY = y + 31;
            int pad = 8;
            int gap = 4;
            int buttonW = (w - pad * 2 - gap * 2) / 3;
            Direction.Axis[] faces = {Direction.Axis.X, Direction.Axis.Y, Direction.Axis.Z};
            for (int i = 0; i < faces.length; i++) {
                int bx = x + pad + i * (buttonW + gap);
                int bw = i == faces.length - 1 ? x + w - pad - bx : buttonW;
                Direction.Axis face = faces[i];
                card(graphics, bx, faceY, bw, 16, axis == face, axisKey(face),
                        () -> WrightsClientConfig.setMirrorFace(Direction.get(Direction.AxisDirection.POSITIVE, face).get3DDataValue()));
            }
        }
        return height;
    }

    private String dimension() {
        return s.minecraft() != null && s.minecraft().level != null ? s.minecraft().level.dimension().location().toString() : "";
    }

    private static String axisKey(Direction.Axis axis) {
        return switch (axis) {
            case X -> "menu.wrights.mirror_axis_x";
            case Y -> "menu.wrights.mirror_axis_y";
            case Z -> "menu.wrights.mirror_axis_z";
        };
    }

    /** The names of what is switched on, joined for a fold header; "Off" when nothing is. */
    private Component summary(List<String> keys) {
        if (keys.isEmpty()) {
            return Component.translatable("menu.wrights.off");
        }
        StringBuilder text = new StringBuilder();
        for (String key : keys) {
            if (text.length() > 0) {
                text.append(", ");
            }
            text.append(Component.translatable(key).getString());
        }
        return Component.literal(text.toString());
    }

    private boolean over(int x, int y, int w, int h) {
        return WrightsUi.over(mouseX, mouseY, x, y, w, h);
    }

    /** Copper section title; the title carries the hover tip. Returns the y under it. */
    private int section(GuiGraphics graphics, int x, int y, int lineEnd, String label, String hint, boolean first) {
        if (!first) {
            WrightsUi.sectionBreak(graphics, x, y, Math.max(0, lineEnd - x));
            y += 8;
        }
        int titleW = WrightsUi.section(graphics, s.font(), x, y, label, lineEnd);
        if (hint != null && WrightsUi.tipMark(graphics, x, y, titleW, mouseX, mouseY)) {
            s.mirrorTip = Component.translatable(hint);
        }
        return y + 12;
    }

    /** Folding group header. Returns true when the group is open. */
    private boolean fold(GuiGraphics graphics, int x, int y, int w, String id, String title, String hint, Component summary) {
        boolean open = WrightsClientConfig.foldOpen(id);
        boolean hover = over(x, y, w, WrightsUi.FOLD_H);
        WrightsUi.fold(graphics, s.font(), x, y, w, Component.translatable(title), open ? null : summary, open, hover);
        if (hover && hint != null) {
            s.mirrorTip = Component.translatable(hint);
        }
        hits.add(new Hit(x, y, w, WrightsUi.FOLD_H, () -> WrightsClientConfig.toggleFold(id)));
        return open;
    }

    private void card(GuiGraphics graphics, int x, int y, int w, int h, boolean on, String title, Runnable run) {
        WrightsUi.choice(graphics, x, y, w, h, on, over(x, y, w, h));
        String label = s.font().plainSubstrByWidth(Component.translatable(title).getString(), Math.max(8, w - 12));
        graphics.drawString(s.font(), label, x + 6, y + (h - 8) / 2, on ? WrightsUi.TEXT : WrightsUi.MUTED, false);
        hits.add(new Hit(x, y, w, h, run));
    }

    private void toggle(GuiGraphics graphics, int x, int y, int columnW, boolean on, boolean enabled, String label, String hint, Runnable run) {
        String title = s.font().plainSubstrByWidth(Component.translatable(label).getString(), Math.max(8, columnW - WrightsUi.TOGGLE_LABEL));
        int hitW = Math.min(columnW, WrightsUi.TOGGLE_LABEL + s.font().width(title) + 2);
        boolean hover = over(x, y, hitW, 12);
        WrightsUi.toggle(graphics, x, y, on && enabled, hover && enabled, enabled);
        boolean tipped = WrightsUi.tipLabel(graphics, s.font(), x + WrightsUi.TOGGLE_LABEL, y + 2, title,
                enabled ? WrightsUi.TEXT : WrightsUi.DISABLED, mouseX, mouseY, hint != null);
        if (tipped) {
            s.mirrorTip = Component.translatable(hint);
        }
        // A switch that cannot be used still swallows the click, so it does not fall through to something else.
        hits.add(new Hit(x, y, hitW, 12, enabled ? run : () -> {
        }));
    }

    private void button(GuiGraphics graphics, int x, int y, int w, String label, String hint, WrightsUi.Kind kind, boolean enabled, Runnable run) {
        boolean hover = over(x, y, w, 18);
        WrightsUi.button(graphics, s.font(), x, y, w, 18, Component.translatable(label), hover && enabled, kind, enabled);
        if (hover && hint != null) {
            s.mirrorTip = Component.translatable(hint);
        }
        if (enabled) {
            hits.add(new Hit(x, y, w, 18, run));
        }
    }

    private int drawWrapped(GuiGraphics graphics, Component text, int x, int y, int width, int color) {
        for (var line : s.font().split(text, Math.max(20, width))) {
            graphics.drawString(s.font(), line, x, y, color, false);
            y += 10;
        }
        return y;
    }

    boolean insideMirrorView(double mouseX, double mouseY) {
        return s.mirrorPage && mouseX >= s.mirrorBodyX - 4 && mouseX < s.mirrorBodyX + bodyW + 4
                && mouseY >= viewTop && mouseY < viewTop + s.mirrorViewH;
    }

    boolean clickMirror(double mouseX, double mouseY) {
        if (!insideMirrorView(mouseX, mouseY)) {
            return false;
        }
        if (sliderY >= 0 && s.hitSlider(mouseX, mouseY, s.mirrorBodyX, sliderY, s.mirrorCardW)) {
            s.drag = 4;
            s.applyDrag(mouseX);
            return true;
        }
        for (Hit hit : hits) {
            if (mouseX >= hit.x() && mouseX < hit.x() + hit.w() && mouseY >= hit.y() && mouseY < hit.y() + hit.h()) {
                hit.run().run();
                return true;
            }
        }
        return false;
    }

    private boolean settingsChosen() {
        return WrightsConfig.copySettings() && WrightsClientConfig.COPY_NBT_SETTINGS.get() && !allChosen();
    }

    private boolean allChosen() {
        return allUsable() && WrightsClientConfig.COPY_NBT_ALL.get();
    }

    private boolean allUsable() {
        return WrightsConfig.copyAll() && s.minecraft() != null && s.minecraft().player != null
                && s.minecraft().player.getAbilities().instabuild && !s.minecraft().player.isSpectator();
    }

    private record Hit(int x, int y, int w, int h, Runnable run) {
    }
}
