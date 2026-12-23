package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;
import com.wrights.blueprint.Shapes;
import com.wrights.util.ExchangeFamilies;

/**
 * Shift+right-click quick settings for Shape / Exchange: form, size, Look vs Anchor,
 * materials / Replace with, and Edit point.
 */
public class ShapeTweakScreen extends QuickEditScreen {
    private final boolean exchange;

    public ShapeTweakScreen(boolean exchange) {
        super(exchange ? "screen.wrights.exchange_tweak_title" : "screen.wrights.shape_tweak_title", "screen.wrights.shape_tweak_hint");
        this.exchange = exchange;
    }

    @Override
    protected void init() {
        if (exchange && WrightsClientConfig.exchangeForm().line()) {
            WrightsClientConfig.enforceExchangeLineFootprint();
        }
        if (exchange && WrightsClientConfig.exchangeForm().plate()) {
            WrightsClientConfig.syncExchangeEqualDims();
        }
        if (!exchange && WrightsClientConfig.shapeEqualSides()) {
            WrightsClientConfig.syncShapeEqualDims();
        }
        super.init();
    }

    private Shapes.Kind kind() {
        return exchange ? WrightsClientConfig.exchangeKind() : Shapes.Kind.byId(WrightsClientConfig.SHAPE_KIND.get());
    }

    private static Shapes.ExchangeForm form() {
        Shapes.ExchangeForm form = WrightsClientConfig.exchangeForm();
        return form.stairsPath() ? Shapes.ExchangeForm.FLOOR : form;
    }

    private static String kindKey(Shapes.Kind kind) {
        return "menu.wrights.shape_kind_" + kind.name().toLowerCase(Locale.ROOT);
    }

    /** Flat shapes, then volumes — same order as the Shape page. */
    static List<Shapes.Kind> shapeKindOrder() {
        List<Shapes.Kind> flat = new ArrayList<>();
        List<Shapes.Kind> volume = new ArrayList<>();
        for (Shapes.Kind entry : Shapes.Kind.values()) {
            if (entry.volume()) {
                volume.add(entry);
            } else {
                flat.add(entry);
            }
        }
        flat.addAll(volume);
        return flat;
    }

    @Override
    void addRows() {
        Shapes.Kind kind = kind();
        boolean line = exchange && WrightsClientConfig.exchangeForm().line();
        boolean equal = exchange
                ? WrightsClientConfig.exchangeForm().plate() && WrightsClientConfig.exchangeEqualSides()
                : WrightsClientConfig.shapeEqualSides();
        int max = WrightsConfig.maxShapeAxis();
        tiles(forms());
        if (!line) {
            stepper(usesDiameter(kind) ? "screen.wrights.shape_tweak_diameter" : "screen.wrights.shape_tweak_size", 1, max,
                    WrightsClientConfig.SHAPE_SIZE::get, this::setSize);
        }
        if (line) {
            boolean pillar = WrightsClientConfig.exchangeForm() == Shapes.ExchangeForm.PILLAR;
            stepper(pillar ? "screen.wrights.shape_tweak_height" : "screen.wrights.shape_tweak_length", 1, max,
                    WrightsClientConfig::exchangeLineLength, WrightsClientConfig::setExchangeLineLength);
        } else if (kind.usesHeight() && !equal) {
            stepper("screen.wrights.shape_tweak_height", 1, max, WrightsClientConfig.SHAPE_HEIGHT::get, this::setHeight);
        }
        if (!line && !equal && (kind == Shapes.Kind.BOX || kind == Shapes.Kind.RING)) {
            stepper(kind == Shapes.Kind.BOX ? "screen.wrights.shape_tweak_depth" : "screen.wrights.shape_tweak_band", 1, max,
                    WrightsClientConfig.SHAPE_THICKNESS::get, WrightsClientConfig::setShapeThickness);
        }
        if (exchange && WrightsClientConfig.circleForm()) {
            boolean wall = WrightsClientConfig.circleWallMount();
            choice("menu.wrights.place_circle_mount", null,
                    new Option("menu.wrights.place_circle_floor", !wall, () -> setCircleWall(false)),
                    new Option("menu.wrights.place_circle_wall", wall, () -> setCircleWall(true)));
        }
        boolean anchors = WrightsConfig.allowShapeAnchor();
        boolean useAnchor = anchors && WrightsClientConfig.SHAPE_USE_ANCHOR.get();
        choice("menu.wrights.shape_place", null,
                new Option("menu.wrights.shape_place_look", !useAnchor, () -> {
                    WrightsClientConfig.setShapeUseAnchor(false);
                    WrightsClientState.clearShapeLookSnap();
                    if (exchange) {
                        WrightsClientConfig.setShapeLookLock(false);
                    }
                }),
                new Option("menu.wrights.shape_place_anchor", useAnchor, () -> {
                    if (anchors) {
                        WrightsClientConfig.setShapeUseAnchor(true);
                        WrightsClientState.clearShapeLookSnap();
                    }
                }));
        if (exchange) {
            choice("menu.wrights.exchange_match", null,
                    match("menu.wrights.exchange_match_same", ExchangeFamilies.Match.SAME),
                    match("menu.wrights.exchange_match_similar", ExchangeFamilies.Match.SIMILAR),
                    match("menu.wrights.exchange_match_any", ExchangeFamilies.Match.ANY));
        }
        materials(exchange ? "menu.wrights.exchange_to" : "menu.wrights.shape_materials");
        if (!exchange && anchors && !useAnchor) {
            boolean lock = WrightsClientConfig.SHAPE_LOOK_LOCK.get();
            choice("menu.wrights.shape_look_lock", null,
                    new Option("menu.wrights.off", !lock, () -> {
                        WrightsClientConfig.setShapeLookLock(false);
                        WrightsClientState.clearShapeLookSnap();
                    }),
                    new Option("menu.wrights.on", lock, () -> WrightsClientConfig.setShapeLookLock(true)));
        }
    }

    private List<Tile> forms() {
        List<Tile> tiles = new ArrayList<>();
        if (exchange) {
            for (Shapes.ExchangeForm form : Shapes.ExchangeForm.exchangeForms()) {
                tiles.add(new Tile(form.langKey(), HoldMenuTree.icon(form), form == form(), null,
                        () -> WrightsClientConfig.applyExchangeForm(form.ordinal(), Minecraft.getInstance().player)));
            }
        } else {
            for (Shapes.Kind kind : shapeKindOrder()) {
                tiles.add(new Tile(kindKey(kind), HoldMenuTree.icon(kind), kind == kind(), null,
                        () -> WrightsClientConfig.setShapeKind(kind.ordinal())));
            }
        }
        return tiles;
    }

    private static Option match(String key, ExchangeFamilies.Match match) {
        return new Option(key, WrightsClientConfig.exchangeMatch() == match, () -> WrightsClientConfig.setExchangeMatch(match));
    }

    private static void setCircleWall(boolean wall) {
        WrightsClientConfig.setCircleWall(wall, Minecraft.getInstance().player);
    }

    private void setSize(int size) {
        WrightsClientConfig.setShapeSize(size);
        if (exchange && WrightsClientConfig.exchangeForm().plate()) {
            WrightsClientConfig.syncExchangeEqualDims();
        } else if (!exchange) {
            WrightsClientConfig.syncShapeEqualDims();
        }
    }

    private void setHeight(int height) {
        WrightsClientConfig.setShapeHeight(height);
        if (exchange && WrightsClientConfig.exchangeForm().plate()) {
            WrightsClientConfig.syncExchangeEqualDims();
        }
    }

    @Override
    Action second() {
        return new Action("screen.wrights.shape_tweak_edit_point", true, null, this::openPointEditor);
    }

    @Override
    Subject subject() {
        Shapes.Kind kind = kind();
        Shapes.Bounds box = QuickEditModel.shapeBounds(kind);
        Component size = Component.translatable("menu.wrights.size", box.sizeX(), box.sizeY(), box.sizeZ());
        return exchange
                ? new Subject(path("hud.wrights.main_build", "hud.wrights.hold_swap"), Component.translatable(form().langKey()), HoldMenuTree.icon(form()), size,
                        QuickEditModel.shape(kind))
                : new Subject(path("hud.wrights.main_build", "hud.wrights.tool_shape"), Component.translatable(kindKey(kind)),
                        HoldMenuTree.icon(kind), size, QuickEditModel.shape(kind));
    }

    private void openPointEditor() {
        boolean lookMode = !WrightsClientConfig.SHAPE_USE_ANCHOR.get() || !WrightsConfig.allowShapeAnchor();
        if (lookMode) {
            if (!WrightsClientState.shapeLookSnapActive()) {
                var aim = WrightsClientState.shapeLookHit();
                if (aim == null) {
                    if (this.minecraft != null && this.minecraft.player != null) {
                        this.minecraft.player.displayClientMessage(
                                Component.translatable("message.wrights.shape_look"), true);
                    }
                    return;
                }
                WrightsClientState.lockShapeLookSnap(aim.getBlockPos(), aim.getDirection());
            }
            this.minecraft.setScreen(new ShapeLookSnapScreen());
            return;
        }
        this.minecraft.setScreen(new ShapeAnchorScreen(null));
    }

    private static boolean usesDiameter(Shapes.Kind kind) {
        return kind == Shapes.Kind.CIRCLE
                || kind == Shapes.Kind.CYLINDER
                || kind == Shapes.Kind.SPHERE
                || kind == Shapes.Kind.DOME
                || kind == Shapes.Kind.RING
                || kind == Shapes.Kind.PYRAMID;
    }
}
