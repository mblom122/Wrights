package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;
import com.wrights.energy.PortEnergy;
import com.wrights.item.FreeWork;

/**
 * Shift+right-click in Mining: quick settings for the mode you are in. Pick a Dig or Ores mode, set its
 * size (Quarry box, Tunnel, Stairs steps and headroom), Stairs up or down, the Mine ores tunnel, Void,
 * and the chest the drops go into.
 */
public class MineTweakScreen extends WrightsScaledScreen {
    private static final int PAD = 8;
    private static final int ROW = 14;
    private static final int GAP = 4;
    private static final int STEP = 14;
    private static final int[] DIG = {MineTool.QUARRY, MineTool.TUNNEL, MineTool.STAIRS_DOWN, MineTool.STAIRS_UP};
    private static final int[] ORES = {MineTool.SCAN, MineTool.MINE_ORES};

    /** A -/+ row: label, value, and what a step does. */
    private record Stepper(int y, String labelKey, IntSupplier value, IntConsumer set) {
    }

    /** A row of side-by-side choices. {@code on} and {@code pick} take the choice index. */
    private record Choices(int y, String[] keys, java.util.function.IntPredicate on, java.util.function.IntPredicate enabled,
            IntConsumer pick, String tipKey) {
    }

    private final List<Stepper> steppers = new ArrayList<>();
    private final List<Choices> choices = new ArrayList<>();
    private final List<int[]> labels = new ArrayList<>();
    private final List<String> labelKeys = new ArrayList<>();
    private final List<int[]> infos = new ArrayList<>();
    private final List<Component> infoTexts = new ArrayList<>();
    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int valueX;
    private int valueW;
    private int dropsY = -1;
    private int stopY = -1;
    private int dropsTextW;
    private Component tip;

    public MineTweakScreen() {
        super(Component.translatable("screen.wrights.mine_tweak_title"));
    }

    @Override
    protected void init() {
        steppers.clear();
        choices.clear();
        labels.clear();
        labelKeys.clear();
        infos.clear();
        infoTexts.clear();
        stopY = -1;
        int style = MineTool.style();
        int labelW = 64;
        for (String key : new String[] {"menu.wrights.mine_width", "menu.wrights.mine_height", "menu.wrights.mine_depth",
                "menu.wrights.mine_ahead", "menu.wrights.mine_steps", "menu.wrights.mine_headroom"}) {
            labelW = Math.max(labelW, this.font.width(Component.translatable(key)));
        }
        int fieldW = 36;
        panelW = WrightsUi.fitW(Math.max(PAD * 2 + labelW + 4 + STEP * 2 + fieldW + 4, 260), this.width);
        valueW = fieldW;
        valueX = panelX + PAD + labelW + 4 + STEP + 2;

        // Lay the rows out first with y relative to the panel top, then place the panel.
        int[] y = {PAD + 12 + GAP};
        label(y, "hud.wrights.mine_group_dig");
        choices(y, new String[] {"hud.wrights.mine_quarry", "hud.wrights.mine_dig", "hud.wrights.mine_stairs_down_short", "hud.wrights.mine_stairs_up_short"},
                i -> style == DIG[i], i -> true, i -> pick(DIG[i]), null);
        label(y, "hud.wrights.mine_group_ores");
        String locked = MineTool.oresLockedKey();
        choices(y, new String[] {"hud.wrights.mine_scan", "hud.wrights.mine_ores"},
                i -> style == ORES[i], i -> locked == null, i -> pick(ORES[i]), locked);
        y[0] += 4;
        switch (style) {
            case MineTool.TUNNEL -> {
                stepper(y, "menu.wrights.mine_width", WrightsClientConfig::digWidth, WrightsClientConfig::setDigWidth);
                stepper(y, "menu.wrights.mine_height", WrightsClientConfig::digHeight, WrightsClientConfig::setDigHeight);
                stepper(y, "menu.wrights.mine_ahead", WrightsClientConfig::digAhead, WrightsClientConfig::setDigAhead);
            }
            case MineTool.STAIRS_DOWN, MineTool.STAIRS_UP -> {
                choices(y, new String[] {"menu.wrights.place_stairs_down", "menu.wrights.place_stairs_up"},
                        i -> (i == 1) == (style == MineTool.STAIRS_UP), i -> true,
                        i -> pick(i == 1 ? MineTool.STAIRS_UP : MineTool.STAIRS_DOWN), "menu.wrights.mine_stairs_dir_hint");
                stepper(y, "menu.wrights.mine_steps", WrightsClientConfig::stairsSteps, WrightsClientConfig::setStairsSteps);
                stepper(y, "menu.wrights.mine_width", WrightsClientConfig::stairsWidth, WrightsClientConfig::setStairsWidth);
                stepper(y, "menu.wrights.mine_headroom", WrightsClientConfig::stairsHeight, WrightsClientConfig::setStairsHeight);
            }
            case MineTool.SCAN -> {
                int cost = FreeWork.of(this.minecraft.player) ? 0 : WrightsConfig.scanEnergy();
                info(y, cost > 0
                        ? Component.translatable("menu.wrights.mine_scan_pulse", PortEnergy.fe(cost), WrightsConfig.scanRadius())
                        : Component.translatable("menu.wrights.mine_scan_pulse_free", WrightsConfig.scanRadius()));
                int marks = OreMap.count();
                info(y, marks > 0
                        ? Component.translatable("menu.wrights.mine_scan_marks", marks, WrightsHud.clock(OreMap.secondsLeft()))
                        : Component.translatable("menu.wrights.mine_scan_none"));
            }
            case MineTool.MINE_ORES -> {
                label(y, "menu.wrights.mine_tunnel");
                choices(y, new String[] {"hud.wrights.mine_ores_only_choice", "hud.wrights.mine_ores_tunnel_choice"},
                        i -> (i == 1) == WrightsClientConfig.oreTunnel(), i -> true,
                        i -> WrightsClientConfig.setOreTunnel(i == 1), "menu.wrights.mine_tunnel_hint");
                stopY = y[0];
                y[0] += ROW + GAP;
            }
            default -> {
                stepper(y, "menu.wrights.mine_width", WrightsClientConfig::mineWidth, WrightsClientConfig::setMineWidth);
                stepper(y, "menu.wrights.mine_height", WrightsClientConfig::mineHeight, WrightsClientConfig::setMineHeight);
                stepper(y, "menu.wrights.mine_depth", WrightsClientConfig::mineDepth, WrightsClientConfig::setMineDepth);
            }
        }
        boolean keepsDrops = style != MineTool.SCAN;
        if (keepsDrops && WrightsConfig.allowMineVoid()) {
            choices(y, new String[] {"menu.wrights.mine_keep_drops", "menu.wrights.mine_void"},
                    i -> (i == 1) == WrightsClientConfig.mineVoid(), i -> true,
                    i -> WrightsClientConfig.setMineVoid(i == 1), "menu.wrights.mine_void_hint");
        }
        if (keepsDrops) {
            y[0] += 4;
            dropsY = y[0];
            y[0] += ROW + GAP;
            y[0] += ROW + GAP;
        } else {
            dropsY = -1;
        }
        int doneY = y[0];
        panelH = WrightsUi.fitH(doneY + ROW + PAD, this.height);
        panelX = WrightsUi.centerX(panelW, this.width);
        panelY = WrightsUi.centerY(panelH, this.height);
        valueX = panelX + PAD + labelW + 4 + STEP + 2;
        int minusX = panelX + PAD + labelW + 4;
        int plusX = valueX + fieldW + 2;
        for (Stepper stepper : steppers) {
            int rowY = panelY + stepper.y();
            addRenderableWidget(new WrightsButton(minusX, rowY, STEP, ROW, Component.literal("-"),
                    button -> stepper.set().accept(stepper.value().getAsInt() - WrightsUi.nudgeStep())));
            addRenderableWidget(new WrightsButton(plusX, rowY, STEP, ROW, Component.literal("+"),
                    button -> stepper.set().accept(stepper.value().getAsInt() + WrightsUi.nudgeStep())));
        }
        if (stopY >= 0) {
            WrightsButton stop = new WrightsButton(panelX + PAD, panelY + stopY, panelW - PAD * 2, ROW,
                    Component.translatable("menu.wrights.mine_ores_stop_all"), button -> {
                        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.wrights.network.BlueprintPayloads.MineOresStop());
                        this.minecraft.setScreen(null);
                    });
            stop.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("menu.wrights.mine_ores_stop_all_hint")));
            addRenderableWidget(stop);
        }
        if (dropsY >= 0) {
            int buttonsY = panelY + dropsY + ROW + GAP;
            int half = (panelW - PAD * 2 - GAP) / 2;
            addRenderableWidget(new WrightsButton(panelX + PAD, buttonsY, half, ROW,
                    Component.translatable("menu.wrights.mine_bind_chest"), button -> startBind()));
            WrightsButton clear = new WrightsButton(panelX + PAD + half + GAP, buttonsY, panelW - PAD * 2 - half - GAP, ROW,
                    Component.translatable("menu.wrights.mine_clear_chest"), button -> {
                        WrightsClientState.clearSupplyBind();
                        rebuild();
                    });
            clear.active = WrightsClientState.supplyBound;
            addRenderableWidget(clear);
        }
        addRenderableWidget(new WrightsButton(panelX + PAD, panelY + doneY, panelW - PAD * 2, ROW,
                Component.translatable("screen.wrights.done"), button -> this.minecraft.setScreen(null)));
    }

    private void label(int[] y, String key) {
        labels.add(new int[] {y[0]});
        labelKeys.add(key);
        y[0] += 11;
    }

    private void info(int[] y, Component text) {
        infos.add(new int[] {y[0]});
        infoTexts.add(text);
        y[0] += 12;
    }

    private void choices(int[] y, String[] keys, java.util.function.IntPredicate on, java.util.function.IntPredicate enabled,
            IntConsumer pick, String tipKey) {
        choices.add(new Choices(y[0], keys, on, enabled, pick, tipKey));
        y[0] += ROW + GAP;
    }

    private void stepper(int[] y, String key, IntSupplier value, IntConsumer set) {
        steppers.add(new Stepper(y[0], key, value, set));
        y[0] += ROW + GAP;
    }

    private void pick(int style) {
        MineTool.choose(style);
        rebuild();
    }

    private void startBind() {
        MineTool.bindAim = true;
        this.minecraft.setScreen(null);
        if (this.minecraft.player != null) {
            this.minecraft.player.displayClientMessage(Component.translatable("hud.wrights.mine_bind_aim"), true);
        }
    }

    private void rebuild() {
        this.minecraft.setScreen(new MineTweakScreen());
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        WrightsUi.scrim(graphics, this.width, this.height);
        WrightsUi.panel(graphics, panelX, panelY, panelW, panelH);
    }

    @Override
    protected void renderScaled(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        tip = null;
        super.renderScaled(graphics, mouseX, mouseY, partialTick);
        Component title = Component.translatable("screen.wrights.mine_tweak_title_mode", Component.translatable(MineTool.styleKey()));
        graphics.drawString(this.font, title, panelX + PAD, panelY + PAD, WrightsUi.COPPER, false);
        for (int i = 0; i < labels.size(); i++) {
            graphics.drawString(this.font, Component.translatable(labelKeys.get(i)), panelX + PAD, panelY + labels.get(i)[0] + 1, WrightsUi.MUTED, false);
        }
        for (int i = 0; i < infos.size(); i++) {
            graphics.drawString(this.font, infoTexts.get(i), panelX + PAD, panelY + infos.get(i)[0] + 2, WrightsUi.TEXT, false);
        }
        for (Stepper stepper : steppers) {
            int rowY = panelY + stepper.y();
            graphics.drawString(this.font, Component.translatable(stepper.labelKey()), panelX + PAD, rowY + 3, WrightsUi.MUTED, false);
            graphics.drawCenteredString(this.font, Integer.toString(stepper.value().getAsInt()), valueX + valueW / 2, rowY + 3, WrightsUi.TEXT);
        }
        for (Choices row : choices) {
            int rowY = panelY + row.y();
            int count = row.keys().length;
            for (int i = 0; i < count; i++) {
                int x = choiceX(i, count);
                int w = choiceX(i + 1, count) - x - (i + 1 < count ? GAP : 0);
                boolean enabled = row.enabled().test(i);
                boolean on = enabled && row.on().test(i);
                boolean hover = hit(mouseX, mouseY, x, rowY, w, ROW);
                WrightsUi.choice(graphics, x, rowY, w, ROW, on, hover && enabled, enabled);
                String label = this.font.plainSubstrByWidth(Component.translatable(row.keys()[i]).getString(), Math.max(8, w - 6));
                graphics.drawCenteredString(this.font, label, x + w / 2, rowY + 3,
                        !enabled ? WrightsUi.DISABLED : on ? WrightsUi.TEXT : WrightsUi.MUTED);
                if (hover && row.tipKey() != null) {
                    tip = Component.translatable(row.tipKey());
                }
            }
        }
        if (dropsY >= 0) {
            Component drops;
            if (WrightsClientConfig.mineVoid()) {
                drops = Component.translatable("menu.wrights.mine_drops_void");
            } else if (WrightsClientState.supplyBound && WrightsClientState.supplyPos != null) {
                BlockPos chest = WrightsClientState.supplyPos;
                drops = Component.translatable("hud.wrights.mine_drops_chest", chest.getX(), chest.getY(), chest.getZ());
            } else {
                drops = Component.translatable("hud.wrights.mine_drops_inventory");
            }
            int rowY = panelY + dropsY;
            String text = this.font.plainSubstrByWidth(drops.getString(), panelW - PAD * 2);
            dropsTextW = this.font.width(text);
            if (WrightsUi.tipLabel(graphics, this.font, panelX + PAD, rowY + 3, text, WrightsUi.TEXT, mouseX, mouseY, true)) {
                tip = Component.translatable(toChest() ? "menu.wrights.mine_drops_chest_hint" : "menu.wrights.mine_drops_hint");
            }
        }
        if (tip != null) {
            graphics.renderTooltip(this.font, this.font.split(tip, 220), mouseX, mouseY);
        }
    }

    /** Left edge of choice {@code index} of {@code count}; index {@code count} is the right edge plus a gap. */
    private int choiceX(int index, int count) {
        int inner = panelW - PAD * 2 + GAP;
        return panelX + PAD + inner * index / count;
    }

    /** True while drops go to the bound chest, so the drops line can show it. */
    private static boolean toChest() {
        return !WrightsClientConfig.mineVoid() && WrightsClientState.supplyBound && WrightsClientState.supplyPos != null;
    }

    @Override
    protected boolean mouseClickedScaled(double mouseX, double mouseY, int button) {
        if (button == 0 && dropsY >= 0 && toChest()
                && hit(mouseX, mouseY, panelX + PAD - 1, panelY + dropsY + 1, dropsTextW + 2, 13)) {
            // Show the drop chest in the world for a few seconds.
            WrightsClientState.highlightSupply();
            this.minecraft.setScreen(null);
            return true;
        }
        if (button == 0) {
            for (Choices row : choices) {
                int rowY = panelY + row.y();
                int count = row.keys().length;
                for (int i = 0; i < count; i++) {
                    int x = choiceX(i, count);
                    int w = choiceX(i + 1, count) - x - (i + 1 < count ? GAP : 0);
                    if (hit(mouseX, mouseY, x, rowY, w, ROW)) {
                        if (row.enabled().test(i)) {
                            row.pick().accept(i);
                        }
                        return true;
                    }
                }
            }
        }
        return super.mouseClickedScaled(mouseX, mouseY, button);
    }

    private static boolean hit(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
