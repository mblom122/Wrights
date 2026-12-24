package com.wrights.client;

import java.util.List;
import java.util.function.IntConsumer;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsClientConfig;
import com.wrights.blueprint.ShapeMaterials;
import com.wrights.blueprint.ShapeSupply;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.item.ControllerModules;
import com.wrights.item.CreativeControllerItem;
import com.wrights.network.BlueprintPayloads;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/** One setting on a page of the main menu. It knows its height and lists its own parts. */
interface MenuSetting {
    int GAP = 4;
    int SLOT = 18;

    int height(int w);

    void add(MenuParts parts, int x, int y, int w);

    static int height(List<MenuSetting> settings, int w) {
        return Math.max(0, settings.stream().mapToInt(setting -> setting.height(w) + GAP).sum() - GAP);
    }

    static void add(MenuParts parts, List<MenuSetting> settings, int x, int y, int w) {
        for (MenuSetting setting : settings) {
            setting.add(parts, x, y, w);
            y += setting.height(w) + GAP;
        }
    }

    @Nullable
    static Component text(@Nullable String key) {
        return key == null ? null : Component.translatable(key);
    }

    record Number(MenuNumber number) implements MenuSetting {
        Number(String id, String labelKey, @Nullable String tipKey, int min, int max, java.util.function.IntSupplier value, IntConsumer set) {
            this(new MenuNumber(id, labelKey, tipKey, min, max, value, set));
        }

        @Override
        public int height(int w) {
            return MenuParts.NUMBER_H;
        }

        @Override
        public void add(MenuParts parts, int x, int y, int w) {
            parts.number(x, y, w, number);
        }
    }

    record Switch(String id, String labelKey, @Nullable String tipKey, boolean on, @Nullable Component lock, Runnable flip) implements MenuSetting {
        @Override
        public int height(int w) {
            return 13;
        }

        @Override
        public void add(MenuParts parts, int x, int y, int w) {
            parts.toggle(id, new Area(x, y, w, 13), Component.translatable(labelKey), on, flip).tip(text(tipKey)).lock(lock);
        }
    }

    record Option(String labelKey, @Nullable String tipKey, boolean on, Runnable run) {
        Option(String labelKey, boolean on, Runnable run) {
            this(labelKey, null, on, run);
        }
    }

    /** Buttons side by side, {@code across} to a line. */
    record Choice(String id, @Nullable String labelKey, @Nullable String tipKey, int across, List<Option> options) implements MenuSetting {
        Choice(String id, @Nullable String labelKey, @Nullable String tipKey, Option... options) {
            this(id, labelKey, tipKey, options.length, List.of(options));
        }

        private int lines() {
            return (options.size() + across - 1) / across;
        }

        @Override
        public int height(int w) {
            return (labelKey == null ? 0 : 11) + lines() * 18 - 2;
        }

        @Override
        public void add(MenuParts parts, int x, int y, int w) {
            if (labelKey != null) {
                parts.text(new Area(x, y, w, 9), Component.translatable(labelKey), 0.9F, HoloStyle.LIGHT_CYAN).tip(text(tipKey));
                y += 11;
            }
            for (int i = 0; i < options.size(); i++) {
                Option option = options.get(i);
                Area at = QuickEditLayout.split(new Area(x, y + i / across * 18, w, 16), across, 3).get(i % across);
                parts.button(id + "/" + i, at, Component.translatable(option.labelKey()), option.on(), option.run())
                        .tip(text(option.tipKey() == null ? tipKey : option.tipKey()));
            }
        }
    }

    record Press(String id, String labelKey, @Nullable String tipKey, @Nullable Component lock, Runnable run) {
    }

    record Buttons(List<Press> presses) implements MenuSetting {
        Buttons(Press... presses) {
            this(List.of(presses));
        }

        @Override
        public int height(int w) {
            return 16;
        }

        @Override
        public void add(MenuParts parts, int x, int y, int w) {
            List<Area> places = QuickEditLayout.split(new Area(x, y, w, 16), presses.size(), 3);
            for (int i = 0; i < places.size(); i++) {
                Press press = presses.get(i);
                parts.button(press.id(), places.get(i), Component.translatable(press.labelKey()), false, press.run()).tip(text(press.tipKey())).lock(press.lock());
            }
        }
    }

    /** Text over {@code lines} lines. With {@code click} it can be clicked, such as a place that is then shown in the world. */
    record Line(String id, Component text, int lines, int color, @Nullable Component tip, @Nullable Runnable click) implements MenuSetting {
        @Override
        public int height(int w) {
            return lines * 9 + 1;
        }

        @Override
        public void add(MenuParts parts, int x, int y, int w) {
            Area at = new Area(x, y, w, height(w));
            if (click == null) {
                parts.wrapped(at, text, 0.9F, color).tip(tip);
                return;
            }
            parts.add(id, at, (draw, area, hover) -> {
                float wide = draw.text(text, area.x(), area.y(), area.w(), 0.9F, hover ? HoloStyle.TEXT : color);
                draw.rect(area.x(), area.y() + 9, wide, 1, hover ? HoloStyle.TEXT : HoloStyle.EDGE);
            }).click(click).tip(tip);
        }
    }

    /** The point of the shape that sits where you aim: a grid of small squares. */
    record Points(String id, String labelKey, String tipKey, int across, int[] order, String[] names, int on, IntConsumer pick) implements MenuSetting {
        private static final int CELL = 16;

        @Override
        public int height(int w) {
            return 11 + (order.length + across - 1) / across * (CELL + 2) - 2;
        }

        @Override
        public void add(MenuParts parts, int x, int y, int w) {
            parts.text(new Area(x, y, w, 9), Component.translatable(labelKey), 0.9F, HoloStyle.LIGHT_CYAN).tip(Component.translatable(tipKey));
            for (int i = 0; i < order.length; i++) {
                int point = order[i];
                Area at = new Area(x + i % across * (CELL + 2), y + 11 + i / across * (CELL + 2), CELL, CELL);
                parts.add(id + "/" + point, at, (draw, area, hover) -> {
                    draw.button(area.x(), area.y(), CELL, CELL, point == on, hover);
                    draw.rect(area.x() + 6, area.y() + 6, 4, 4, point == on ? HoloStyle.CYAN : HoloStyle.MUTED);
                }).click(() -> pick.accept(point)).tip(Component.translatable(names[point]));
            }
        }
    }

    // ------------------------------------------------------------------ blocks

    static void slot(HoloDraw draw, Area at, ItemStack stack, boolean on, boolean hover, @Nullable String badge) {
        draw.button(at.x(), at.y(), at.w(), at.h(), on, hover);
        if (!stack.isEmpty()) {
            draw.item(stack, at.x() + at.w() / 2F, at.y() + at.h() / 2F, 16);
        }
        if (badge != null) {
            MenuParts.overItems(draw, () -> {
                Component text = Component.literal(badge);
                float wide = draw.font.width(text) * 0.75F;
                draw.rect(at.x() + at.w() - 2 - wide, at.y() + at.h() - 8, wide + 1, 7, 0xC00A0C14);
                draw.text(text, at.x() + at.w() - 1 - wide, at.y() + at.h() - 7.5F, wide, 0.75F, HoloStyle.LIGHT_CYAN);
            });
        }
    }

    /** The first few chosen blocks and a button for choosing others. */
    record Blocks(String labelKey, @Nullable String tipKey) implements MenuSetting {
        private static final int SHOWN = 3;

        @Override
        public int height(int w) {
            return 11 + SLOT;
        }

        @Override
        public void add(MenuParts parts, int x, int y, int w) {
            List<ShapeMaterials.Entry> entries = WrightsClientConfig.shapeMaterials();
            parts.text(new Area(x, y, w, 9), Component.translatable(labelKey), 0.9F, HoloStyle.LIGHT_CYAN).tip(text(tipKey));
            y += 11;
            for (int i = 0; i < Math.min(SHOWN, entries.size()); i++) {
                ItemStack stack = entries.get(i).item().getDefaultInstance();
                parts.add("block/" + i, new Area(x + i * (SLOT + 2), y, SLOT, SLOT), (draw, at, hover) -> slot(draw, at, stack, false, hover, null))
                        .click(QuickEditScreen::pickMaterials).tip(stack.getHoverName());
            }
            if (entries.size() > SHOWN) {
                parts.text(new Area(x + SHOWN * (SLOT + 2) + 1, y + 6, 20, 9), Component.literal("+" + (entries.size() - SHOWN)), 0.9F, HoloStyle.MUTED);
            }
            int left = entries.isEmpty() ? 0 : SHOWN * (SLOT + 2) + 22;
            parts.button("blocks", new Area(x + left, y, w - left, SLOT), Component.translatable(entries.isEmpty() ? "menu.wrights.shape_materials_pick" : "menu.wrights.shape_change"),
                    false, QuickEditScreen::pickMaterials).tip(Component.translatable("menu.wrights.shape_materials_hint"));
        }
    }

    /** Every chosen block with how it is mixed. The one clicked last can be moved, weighted and taken out. */
    final class BlockList implements MenuSetting {
        private static int chosen;

        private static int across(int w) {
            return Math.max(1, (w + 2) / (SLOT + 2));
        }

        @Override
        public int height(int w) {
            int size = WrightsClientConfig.shapeMaterials().size();
            return size == 0 ? 10 : (size + across(w) - 1) / across(w) * (SLOT + 2) + 16;
        }

        @Override
        public void add(MenuParts parts, int x, int y, int w) {
            List<ShapeMaterials.Entry> entries = WrightsClientConfig.shapeMaterials();
            if (entries.isEmpty()) {
                parts.text(new Area(x, y, w, 9), Component.translatable("menu.wrights.shape_materials_empty"), 0.9F, HoloStyle.MUTED);
                return;
            }
            chosen = Mth.clamp(chosen, 0, entries.size() - 1);
            int now = chosen;
            boolean mix = WrightsClientConfig.shapeFillMode() == ShapeMaterials.FillMode.RANDOM;
            int across = across(w);
            for (int i = 0; i < entries.size(); i++) {
                int index = i;
                ItemStack stack = entries.get(i).item().getDefaultInstance();
                String badge = Integer.toString(mix ? entries.get(i).weight() : i + 1);
                parts.add("list/" + i, new Area(x + i % across * (SLOT + 2), y + i / across * (SLOT + 2), SLOT, SLOT),
                        (draw, at, hover) -> slot(draw, at, stack, index == now, hover, badge)).click(() -> chosen = index).tip(stack.getHoverName());
            }
            y += (entries.size() + across - 1) / across * (SLOT + 2) + 1;
            ShapeMaterials.Entry entry = entries.get(now);
            int right = x + w;
            parts.text(new Area(x, y + 3, w - 62, 9), entry.item().getDefaultInstance().getHoverName(), 0.9F, HoloStyle.TEXT);
            parts.button("list_out", new Area(right - 14, y, 14, 14), Component.literal("x"), false, () -> WrightsClientConfig.shapeMaterialRemove(now))
                    .tip(Component.translatable("menu.wrights.tool_block_out")).lock(entries.size() > 1 ? null : Component.translatable("menu.wrights.shape_materials_empty"));
            if (mix) {
                parts.button("list_more", new Area(right - 31, y, 14, 14), Component.literal("+"), false,
                        () -> WrightsClientConfig.shapeMaterialWeight(now, entry.weight() + WrightsUi.nudgeStep())).tip(Component.translatable("menu.wrights.tool_block_more"));
                parts.button("list_less", new Area(right - 47, y, 14, 14), Component.literal("-"), false,
                        () -> WrightsClientConfig.shapeMaterialWeight(now, Math.max(1, entry.weight() - WrightsUi.nudgeStep()))).tip(Component.translatable("menu.wrights.tool_block_less"));
                return;
            }
            parts.button("list_later", new Area(right - 31, y, 14, 14), Component.literal(">"), false, () -> move(now, 1, entries.size()))
                    .tip(Component.translatable("menu.wrights.tool_block_later"));
            parts.button("list_sooner", new Area(right - 47, y, 14, 14), Component.literal("<"), false, () -> move(now, -1, entries.size()))
                    .tip(Component.translatable("menu.wrights.tool_block_sooner"));
        }

        private static void move(int from, int by, int size) {
            if (from + by >= 0 && from + by < size) {
                WrightsClientConfig.shapeMaterialMove(from, by);
                chosen = from + by;
            }
        }
    }

    // ------------------------------------------------------------------ settings

    /** The six colours, the one in use with a frame. */
    record Colors(String id, String labelKey, @Nullable String tipKey, int now, IntConsumer pick) implements MenuSetting {
        @Override
        public int height(int w) {
            return 27;
        }

        @Override
        public void add(MenuParts parts, int x, int y, int w) {
            parts.text(new Area(x, y, w, 9), Component.translatable(labelKey), 0.9F, HoloStyle.LIGHT_CYAN).tip(text(tipKey));
            List<Area> places = QuickEditLayout.split(new Area(x, y + 11, w, 16), WrightsClientConfig.COLORS.length, 3);
            for (int i = 0; i < places.size(); i++) {
                int color = WrightsClientConfig.COLORS[i];
                parts.add(id + "/" + i, places.get(i), (draw, at, hover) -> {
                    boolean on = color == now;
                    draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM, on ? HoloStyle.TEXT : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
                    draw.box(at.x() + 3, at.y() + 3, at.w() - 6, at.h() - 6, 1, 0xFF000000 | color, 0xFF000000 | color);
                }).click(() -> pick.accept(color)).tip(text(tipKey));
            }
        }
    }

    /** Where blocks are taken from, the first one first. */
    record Sources() implements MenuSetting {
        private static final int ROW = 18;

        @Override
        public int height(int w) {
            return WrightsClientConfig.shapeSupplyOrder().size() * ROW - 2;
        }

        @Override
        public void add(MenuParts parts, int x, int y, int w) {
            List<Integer> order = WrightsClientConfig.shapeSupplyOrder();
            for (int i = 0; i < order.size(); i++) {
                int at = i;
                int top = y + i * ROW;
                parts.panel(new Area(x, top, w - 54, 16), HoloStyle.INNER_EDGE);
                parts.text(new Area(x + 5, top + 4, w - 64, 9), Component.literal((i + 1) + ". ").append(Component.translatable(ShapeSupply.labelKey(order.get(i)))), 0.9F, HoloStyle.TEXT);
                if (i > 0) {
                    parts.button("source/" + i + "/sooner", new Area(x + w - 52, top, 16, 16), Component.literal("\u2191"), false, () -> WrightsClientConfig.shapeSupplyMove(at, -1))
                            .tip(Component.translatable("menu.wrights.set_source_sooner"));
                }
                if (i < order.size() - 1) {
                    parts.button("source/" + i + "/later", new Area(x + w - 34, top, 16, 16), Component.literal("\u2193"), false, () -> WrightsClientConfig.shapeSupplyMove(at, 1))
                            .tip(Component.translatable("menu.wrights.set_source_later"));
                }
                boolean last = order.size() == 1;
                parts.button("source/" + i + "/out", new Area(x + w - 16, top, 16, 16), Component.literal(last ? "" : "x"), false, () -> WrightsClientConfig.shapeSupplyRemove(at))
                        .tip(Component.translatable("menu.wrights.set_source_out")).lock(last ? Component.translatable("menu.wrights.set_source_last") : null);
            }
        }
    }

    /** The places blocks are not taken from. A click takes one in use. */
    record MoreSources() implements MenuSetting {
        @Override
        public int height(int w) {
            int size = ShapeSupply.missing(WrightsClientConfig.shapeSupplyOrder()).size();
            return size == 0 ? 0 : 11 + size * 18 - 2;
        }

        @Override
        public void add(MenuParts parts, int x, int y, int w) {
            List<Integer> missing = ShapeSupply.missing(WrightsClientConfig.shapeSupplyOrder());
            if (!missing.isEmpty()) {
                parts.text(new Area(x, y, w, 9), Component.translatable("menu.wrights.set_source_unused"), 0.9F, HoloStyle.LIGHT_CYAN);
            }
            for (int i = 0; i < missing.size(); i++) {
                int source = missing.get(i);
                parts.button("source_add/" + source, new Area(x, y + 11 + i * 18, w, 16), Component.literal("+ ").append(Component.translatable(ShapeSupply.labelKey(source))), false,
                        () -> WrightsClientConfig.shapeSupplyAdd(source));
            }
        }
    }

    /** A small picture of the screen with where the messages, or the key help, show up. */
    record Places(boolean messages, Runnable move) implements MenuSetting {
        private static final int SCREEN_W = 480;
        private static final int SCREEN_H = 270;

        @Override
        public int height(int w) {
            return w * SCREEN_H / SCREEN_W;
        }

        @Override
        public void add(MenuParts parts, int x, int y, int w) {
            parts.add("places", new Area(x, y, w, height(w)), (draw, at, hover) -> {
                draw.framed(at.x(), at.y(), at.w(), at.h(), 2, 0xFF1B3040, 0xFF0D1720, hover ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
                float scale = w / (float) SCREEN_W;
                spot(draw, at, scale, (SCREEN_W - HudAnchor.HOTBAR_WIDTH) / 2, SCREEN_H - 22, HudAnchor.HOTBAR_WIDTH, 20, HoloStyle.MUTED);
                if (messages) {
                    spot(draw, at, scale, HudAnchor.hintX(SCREEN_W, 140), HudAnchor.hintY(SCREEN_H, 36), 140, 36, HoloStyle.CYAN);
                    spot(draw, at, scale, HudAnchor.toastX(SCREEN_W, 150), HudAnchor.toastY(SCREEN_H, 60), 150, 60, 0xFF6BE58A);
                } else {
                    spot(draw, at, scale, HudAnchor.modeX(SCREEN_W, 130), HudAnchor.modeY(SCREEN_H, 110), 130, 110, HoloStyle.CYAN);
                }
            }).click(move).tip(Component.translatable(messages ? "menu.wrights.set_places_messages" : "menu.wrights.set_places_modes"));
        }

        private static void spot(HoloDraw draw, Area at, float scale, int x, int y, int w, int h, int color) {
            draw.framed(at.x() + x * scale, at.y() + y * scale, w * scale, h * scale, 1, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, color);
        }
    }

    /** A box in the colours that are set, as it looks in the world. */
    record BoxPreview() implements MenuSetting {
        @Override
        public int height(int w) {
            return 176;
        }

        @Override
        public void add(MenuParts parts, int x, int y, int w) {
            parts.add("look", new Area(x, y, w, 176), (draw, at, hover) -> {
                draw.framed(at.x(), at.y(), at.w(), at.h(), 3, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.INNER_EDGE);
                float mid = at.x() + at.w() / 2F;
                draw.graphics.flush();
                draw.fade = WrightsClientConfig.ghostAlpha();
                draw.hologram("house", mid, at.y() + 88, 1.1F, false, false, 0);
                draw.fade = 1F;
                box(draw, mid, at.y() + 64, 44, HoloDraw.alpha(WrightsClientConfig.wallRgb(), WrightsClientConfig.wallAlpha()),
                        HoloDraw.alpha(WrightsClientConfig.edgeRgb(), WrightsClientConfig.edgeAlpha()), WrightsClientConfig.CORNER_MARKERS.get());
                small(draw, at.x() + at.w() / 4F, at.y() + 138, WrightsClientConfig.placeEdgeRgb(), "menu.wrights.set_placing");
                small(draw, at.x() + at.w() * 3 / 4F, at.y() + 138, WrightsClientConfig.queueEdgeRgb(), "menu.wrights.set_waiting");
            });
        }

        private static void small(HoloDraw draw, float x, float y, int color, String key) {
            box(draw, x, y, 14, HoloDraw.alpha(color, 0.12F), 0xFF000000 | color, false);
            draw.centered(Component.translatable(key), x, y + 24, 66, 0.8F, HoloStyle.LIGHT_CYAN);
        }

        /** The three sides seen from above, {@code r} from the middle to a corner. */
        private static void box(HoloDraw draw, float x, float y, float r, int wall, int edge, boolean corners) {
            float half = r / 2;
            float[] cx = {x, x + r, x + r, x, x - r, x - r};
            float[] cy = {y - r, y - half, y + half, y + r, y + half, y - half};
            for (int i = 1; i < 6; i += 2) {
                draw.face(x, y, cx[i], cy[i], cx[i == 5 ? 0 : i + 1], cy[i == 5 ? 0 : i + 1], cx[(i + 2) % 6], cy[(i + 2) % 6], wall);
            }
            for (int i = 0; i < 6; i++) {
                draw.line(cx[i], cy[i], cx[(i + 1) % 6], cy[(i + 1) % 6], 1.5F, edge);
                if (i % 2 == 1) {
                    draw.line(x, y, cx[i], cy[i], 1.5F, edge);
                }
                if (corners) {
                    draw.rect(cx[i] - 2.5F, cy[i] - 2.5F, 5, 5, edge);
                }
            }
            draw.graphics.flush();
        }
    }

    /** The modules in the controller in your hand. A click takes one out. */
    record Modules() implements MenuSetting {
        static final int WIDTH = ControllerModules.SLOTS * (SLOT + 2) - 2;

        @Override
        public int height(int w) {
            return SLOT;
        }

        @Override
        public void add(MenuParts parts, int x, int y, int w) {
            Player player = Minecraft.getInstance() == null ? null : Minecraft.getInstance().player;
            if (player == null) {
                return;
            }
            ItemStack controller = ControllerModules.held(player);
            if (controller.getItem() instanceof CreativeControllerItem) {
                parts.wrapped(new Area(x, y, w, SLOT), Component.translatable("menu.wrights.modules_all"), 0.8F, 0xFFD9A8FF);
                return;
            }
            List<ItemStack> modules = ControllerModules.of(controller);
            for (int i = 0; i < ControllerModules.SLOTS; i++) {
                int slot = i;
                ItemStack module = i < modules.size() ? modules.get(i) : ItemStack.EMPTY;
                Component tip = controller.isEmpty() ? Component.translatable("menu.wrights.modules_no_controller")
                        : !module.isEmpty() ? Component.translatable("menu.wrights.modules_take", module.getHoverName())
                        : Research.has(player, ResearchNode.MODULES) ? Component.translatable("menu.wrights.modules_empty") : Research.needs(ResearchNode.MODULES);
                parts.add("module/" + i, new Area(x + i * (SLOT + 2), y, SLOT, SLOT), (draw, at, hover) -> slot(draw, at, module, false, hover && !module.isEmpty(), null))
                        .click(module.isEmpty() ? null : () -> PacketDistributor.sendToServer(new BlueprintPayloads.ModuleEject(slot))).tip(tip);
            }
        }
    }
}
