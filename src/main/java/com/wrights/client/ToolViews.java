package com.wrights.client;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;
import com.wrights.blueprint.Mirror;
import com.wrights.blueprint.ShapeMaterials;
import com.wrights.blueprint.Shapes;
import com.wrights.client.MenuSetting.Buttons;
import com.wrights.client.MenuSetting.Choice;
import com.wrights.client.MenuSetting.Line;
import com.wrights.client.MenuSetting.Number;
import com.wrights.client.MenuSetting.Option;
import com.wrights.client.MenuSetting.Press;
import com.wrights.client.MenuSetting.Switch;
import com.wrights.client.ToolView.Category;
import com.wrights.client.ToolView.Pick;
import com.wrights.client.WrightsClientState.CaptureStyle;
import com.wrights.dig.DigMode;
import com.wrights.energy.PortEnergy;
import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;
import com.wrights.util.ExchangeFamilies;

/** The tools of the Build and Dig pages, with every setting they have. */
final class ToolViews {
    /** The shapes in the row. The chosen one takes the last place when it is not among them. */
    private static final List<Shapes.Kind> COMMON = List.of(Shapes.Kind.BOX, Shapes.Kind.SQUARE, Shapes.Kind.CIRCLE, Shapes.Kind.CYLINDER,
            Shapes.Kind.SPHERE, Shapes.Kind.PYRAMID);
    private static final int PLACE_MAX = 12;

    private ToolViews() {
    }

    /** @param open opens another page of the menu by its name */
    static ToolView of(String id, Consumer<String> open) {
        return switch (id) {
            case "place" -> place();
            case "copy" -> copy(open);
            case "swap" -> swap();
            case "mirror" -> mirror();
            case "shape" -> shape(open);
            case "carry" -> carry();
            default -> dig(style(id), open);
        };
    }

    static int style(String id) {
        return switch (id) {
            case "tunnel" -> MineTool.TUNNEL;
            case "stairs_down" -> MineTool.STAIRS_DOWN;
            case "stairs_up" -> MineTool.STAIRS_UP;
            case "harvest" -> MineTool.HARVEST;
            case "scan" -> MineTool.SCAN;
            case "mine_ores" -> MineTool.MINE_ORES;
            case "look_ore" -> MineTool.LOOK;
            default -> MineTool.QUARRY;
        };
    }

    static String id(int style) {
        return switch (style) {
            case MineTool.TUNNEL -> "tunnel";
            case MineTool.STAIRS_DOWN -> "stairs_down";
            case MineTool.STAIRS_UP -> "stairs_up";
            case MineTool.HARVEST -> "harvest";
            case MineTool.SCAN -> "scan";
            case MineTool.MINE_ORES -> "mine_ores";
            case MineTool.LOOK -> "look_ore";
            default -> "quarry";
        };
    }

    // ------------------------------------------------------------------ helpers

    /** Collects the categories of a tool. */
    private static final class More {
        private final Map<Category, List<MenuSetting>> settings = new EnumMap<>(Category.class);
        private final Map<Category, Runnable> resets = new EnumMap<>(Category.class);

        /** An empty category is left out. */
        void add(Category category, List<MenuSetting> list, ConfigValue<?>... values) {
            add(category, list, () -> {
            }, values);
        }

        void add(Category category, List<MenuSetting> list, Runnable after, ConfigValue<?>... values) {
            if (!list.isEmpty()) {
                settings.put(category, List.copyOf(list));
                resets.put(category, () -> {
                    for (ConfigValue<?> value : values) {
                        reset(value);
                    }
                    after.run();
                    WrightsClientConfig.save();
                });
            }
        }
    }

    private static <T> void reset(ConfigValue<T> value) {
        value.set(value.getDefault());
    }

    private static Minecraft game() {
        return Minecraft.getInstance();
    }

    @Nullable
    private static Player player() {
        return game() == null ? null : game().player;
    }

    private static void close() {
        game().setScreen(null);
    }

    private static void show(java.util.function.Function<Screen, Screen> over) {
        game().setScreen(over.apply(game().screen));
    }

    private static String dimension() {
        return game() == null || game().level == null ? "" : Ids.of(game().level.dimension()).toString();
    }

    @Nullable
    private static Component off(boolean allowed) {
        return allowed ? null : Component.translatable("screen.wrights.copy_off_hint");
    }

    /** Puts the tool in the hand and closes the menu. */
    private static Runnable arm(Runnable select) {
        return () -> {
            if (!ControllerHand.take()) {
                return;
            }
            select.run();
            WrightsClientState.mainPicker = false;
            WrightsClientState.styleHudTicks = WrightsClientState.STYLE_HUD_TICKS;
            WrightsClientState.styleAnnounce = true;
            close();
        };
    }

    /** An area that goes so many blocks out from one. */
    static Component around(int reach) {
        return sides(reach * 2 + 1, reach * 2 + 1, reach * 2 + 1);
    }

    static Component sides(int x, int y, int z) {
        return x == 1 && y == 1 && z == 1 ? Component.translatable("menu.wrights.harvest_one") : size(x, y, z);
    }

    private static Component size(int x, int y, int z) {
        return Component.translatable("menu.wrights.size", x, y, z);
    }

    // ------------------------------------------------------------------ categories several tools share

    private static final MenuSetting.Blocks BLOCKS = new MenuSetting.Blocks("menu.wrights.tool_blocks", "menu.wrights.shape_materials_hint");

    private static List<MenuSetting> blocks() {
        ShapeMaterials.FillMode mode = WrightsClientConfig.shapeFillMode();
        List<MenuSetting> list = new ArrayList<>();
        list.add(new MenuSetting.BlockList());
        list.add(new Buttons(new Press("blocks", "menu.wrights.shape_materials_pick", "menu.wrights.shape_materials_hint", null, QuickEditScreen::pickMaterials)));
        list.add(new Choice("fill", "menu.wrights.tool_mix", "menu.wrights.tool_mix_hint",
                fill("random", mode, ShapeMaterials.FillMode.RANDOM), fill("priority", mode, ShapeMaterials.FillMode.PRIORITY), fill("order", mode, ShapeMaterials.FillMode.ORDER)));
        if (mode == ShapeMaterials.FillMode.ORDER) {
            list.add(new Number("batch", "menu.wrights.tool_batch", "menu.wrights.tool_batch_hint", 1, 64, WrightsClientConfig.SHAPE_ORDER_BATCH::get, WrightsClientConfig::setShapeOrderBatch));
        }
        return list;
    }

    private static Option fill(String name, ShapeMaterials.FillMode now, ShapeMaterials.FillMode mode) {
        return new Option("menu.wrights.shape_fill_" + name, "menu.wrights.tool_mix_" + name, now == mode, () -> WrightsClientConfig.setShapeFillMode(mode.ordinal()));
    }

    private static Switch voids(String hint) {
        return new Switch("void", "menu.wrights.shape_void", hint, WrightsClientConfig.SHAPE_VOID.get(), null,
                () -> WrightsClientConfig.setShapeVoid(!WrightsClientConfig.SHAPE_VOID.get()));
    }

    private static void order(More more) {
        more.add(Category.ORDER, List.of(
                new Line("order_title", Component.translatable("menu.wrights.shape_priority"), 1, HoloStyle.LIGHT_CYAN, Component.translatable("menu.wrights.shape_priority_hint"), null),
                new MenuSetting.Sources(), new MenuSetting.MoreSources()),
                WrightsClientConfig.SHAPE_SUPPLY);
    }

    /** How many wrights go, and from where. */
    static List<MenuSetting> crew(java.util.function.Consumer<net.minecraft.network.protocol.common.custom.CustomPacketPayload> send) {
        int cap = WrightsConfig.maxWrightsPerJob(true);
        boolean all = WrightsClientConfig.DRONE_MAX.get();
        boolean mine = WrightsClientConfig.PORT_PLAYER_FIRST.get();
        return List.of(
                new Number("crew", "menu.wrights.drone_deploy", "menu.wrights.drone_fixed_hint", 1, cap, WrightsClientConfig::droneCount, ToolViews::crew),
                new Switch("crew_all", "menu.wrights.tool_crew_all", "menu.wrights.drone_max_hint", all, null, () -> {
                    if (all) {
                        crew(WrightsClientConfig.DRONE_COUNT.get());
                    } else {
                        WrightsClientConfig.setDroneMax(true);
                        crewChanged();
                    }
                }),
                new Switch("queue", "menu.wrights.queue_jobs", "menu.wrights.queue_jobs_hint", WrightsClientConfig.QUEUE_JOBS.get(), null,
                        () -> WrightsClientConfig.setQueueJobs(!WrightsClientConfig.QUEUE_JOBS.get())),
                new Choice("port_order", "menu.wrights.port_order", null,
                        new Option("menu.wrights.port_player_first", "menu.wrights.port_order_player_hint", mine, () -> portOrder(true, send)),
                        new Option("menu.wrights.port_block_first", "menu.wrights.port_order_block_hint", !mine, () -> portOrder(false, send))));
    }

    private static void crew(int count) {
        WrightsClientConfig.setDroneCount(count);
        crewChanged();
    }

    /** The build being placed right now asks for the new number of wrights too. */
    static void crewChanged() {
        if (player() != null) {
            WrightsClientState.deployChosen = false;
            WrightsClientState.applyDeploy();
        }
    }

    private static void portOrder(boolean mine, java.util.function.Consumer<net.minecraft.network.protocol.common.custom.CustomPacketPayload> send) {
        WrightsClientConfig.setPortPlayerFirst(mine);
        send.accept(new com.wrights.network.BlueprintPayloads.SetPortOrder(mine));
    }

    private static void toServer(net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
        if (player() != null) {
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(payload);
        }
    }

    private static void crew(More more) {
        more.add(Category.CREW, crew(ToolViews::toServer), () -> {
            toServer(new com.wrights.network.BlueprintPayloads.SetPortOrder(WrightsClientConfig.PORT_PLAYER_FIRST.get()));
            crewChanged();
        }, WrightsClientConfig.DRONE_COUNT, WrightsClientConfig.DRONE_MAX, WrightsClientConfig.QUEUE_JOBS, WrightsClientConfig.PORT_PLAYER_FIRST);
    }

    /** Where you aim or at a fixed anchor, and which point of the shape sits there. */
    private static void where(More more, boolean swap) {
        boolean allowed = WrightsConfig.allowShapeAnchor();
        boolean anchor = allowed && WrightsClientConfig.SHAPE_USE_ANCHOR.get();
        List<MenuSetting> list = new ArrayList<>();
        if (allowed) {
            list.add(new Choice("place", "menu.wrights.shape_place", "menu.wrights.shape_place_hint",
                    new Option("menu.wrights.tool_at_look", !anchor, () -> anchored(false, swap)),
                    new Option("menu.wrights.tool_at_anchor", anchor, () -> anchored(true, swap))));
        }
        if (anchor) {
            boolean set = WrightsClientConfig.SHAPE_SET.get();
            BlockPos at = WrightsClientConfig.shapeAnchor();
            String dimension = WrightsClientConfig.SHAPE_DIM.get();
            list.add(set ? new Line("anchor", Component.translatable("menu.wrights.shape_anchor", at.getX(), at.getY(), at.getZ()), 1, HoloStyle.LIGHT_CYAN,
                    Component.translatable("menu.wrights.tool_anchor_show", dimension.substring(dimension.indexOf(':') + 1)), () -> {
                        WrightsClientState.glowShapeAnchor(dimension, at);
                        close();
                    }) : new Line("anchor", Component.translatable("menu.wrights.tool_anchor_none"), 1, HoloStyle.MUTED, Component.translatable("menu.wrights.shape_none"), null));
            list.add(new Buttons(
                    new Press("anchor_here", "menu.wrights.shape_under_me", "menu.wrights.shape_under_me_hint", null, ToolViews::anchorHere),
                    new Press("anchor_change", "menu.wrights.shape_change", "menu.wrights.shape_anchor_section_hint", null, () -> show(ShapeAnchorScreen::new)),
                    new Press("anchor_clear", "menu.wrights.shape_clear", null, set ? null : Component.translatable("menu.wrights.tool_anchor_none"), WrightsClientConfig::clearShapeAnchor)));
        } else if (!swap) {
            list.add(new Switch("look_lock", "menu.wrights.shape_look_lock", "menu.wrights.shape_look_lock_hint", WrightsClientConfig.SHAPE_LOOK_LOCK.get(), null, () -> {
                WrightsClientConfig.setShapeLookLock(!WrightsClientConfig.SHAPE_LOOK_LOCK.get());
                WrightsClientState.clearShapeLookSnap();
            }));
        }
        if (swap) {
            list.add(pivots());
            more.add(Category.WHERE, list, WrightsClientState::clearShapeLookSnap, WrightsClientConfig.SHAPE_USE_ANCHOR, WrightsClientConfig.EXCHANGE_PIVOT);
            return;
        }
        list.add(new Line("pivot_now", Component.translatable("menu.wrights.tool_pivot", ShapePivotScreen.pivotSummary(WrightsClientConfig.SHAPE_PIVOT.get())), 2,
                HoloStyle.LIGHT_CYAN, Component.translatable("menu.wrights.shape_pivot_hint"), null));
        list.add(new Buttons(new Press("pivot", "menu.wrights.shape_pivot_btn", "menu.wrights.shape_pivot_hint", null, () -> show(ShapePivotScreen::new))));
        more.add(Category.WHERE, list, WrightsClientState::clearShapeLookSnap, WrightsClientConfig.SHAPE_USE_ANCHOR, WrightsClientConfig.SHAPE_LOOK_LOCK, WrightsClientConfig.SHAPE_PIVOT);
    }

    private static void anchored(boolean anchor, boolean swap) {
        WrightsClientConfig.setShapeUseAnchor(anchor && WrightsConfig.allowShapeAnchor());
        WrightsClientState.clearShapeLookSnap();
        if (swap && !anchor) {
            WrightsClientConfig.setShapeLookLock(false);
        }
    }

    private static void anchorHere() {
        Player player = player();
        if (player != null) {
            BlockPos at = player.blockPosition();
            WrightsClientState.setShapeAnchor(at);
            WrightsClientConfig.setShapeUseAnchor(true);
            Players.tell(player, Component.translatable("message.wrights.shape_under_me", at.getX(), at.getY(), at.getZ()), true);
        }
    }

    private static MenuSetting.Points pivots() {
        String key = "menu.wrights.exchange_pivot";
        Shapes.ExchangeForm form = WrightsClientConfig.exchangeForm();
        java.util.function.IntConsumer pick = slot -> WrightsClientConfig.setExchangePivot(Shapes.pivotId(0, slot));
        int now = WrightsClientConfig.exchangePivotSlot();
        if (form == Shapes.ExchangeForm.PILLAR) {
            return new MenuSetting.Points("pivot", key, key + "_hint", 1, new int[] {2, 1, 0}, new String[] {key + "_bottom", key + "_middle", key + "_top"}, now, pick);
        }
        if (form.line()) {
            return new MenuSetting.Points("pivot", key, key + "_hint", 3, new int[] {0, 1, 2}, new String[] {key + "_end_a", key + "_middle", key + "_end_b"}, now, pick);
        }
        String slot = "screen.wrights.shape_pivot_slot_";
        return new MenuSetting.Points("pivot", key, key + "_hint", 3, new int[] {0, 1, 2, 3, 4, 5, 6, 7, 8},
                new String[] {slot + "nw", slot + "n", slot + "ne", slot + "w", slot + "c", slot + "e", slot + "sw", slot + "s", slot + "se"}, now, pick);
    }

    // ------------------------------------------------------------------ Shape

    static List<Pick> shapes(List<Shapes.Kind> kinds) {
        Shapes.Kind now = Shapes.Kind.byId(WrightsClientConfig.SHAPE_KIND.get());
        List<Pick> picks = new ArrayList<>();
        for (Shapes.Kind kind : kinds) {
            String name = kind.name().toLowerCase(Locale.ROOT);
            picks.add(new Pick(name, "menu.wrights.shape_kind_" + name, HoldMenuTree.icon(kind), kind == now, null, () -> WrightsClientConfig.setShapeKind(kind.ordinal())));
        }
        return picks;
    }

    private static ToolView shape(Consumer<String> open) {
        Shapes.Kind kind = Shapes.Kind.byId(WrightsClientConfig.SHAPE_KIND.get());
        boolean equal = WrightsClientConfig.shapeEqualSides();
        List<Shapes.Kind> row = new ArrayList<>(COMMON);
        if (!row.contains(kind)) {
            row.set(row.size() - 1, kind);
        }
        List<Pick> picks = shapes(row);
        picks.add(new Pick("more", "menu.wrights.tool_more_shapes", "cube", false, null, () -> open.accept("shapes")));

        MenuNumber size = shapeSize(kind, equal);
        List<MenuSetting> simple = new ArrayList<>(List.of(new MenuSetting.Number(size)));
        List<MenuSetting> sizes = new ArrayList<>();
        if (kind.equalSidesOption()) {
            sizes.add(new Switch("equal", "menu.wrights.exchange_equal", "menu.wrights.exchange_equal_hint", equal, null,
                    () -> WrightsClientConfig.setShapeEqualSides(!WrightsClientConfig.SHAPE_EQUAL_SIDES.get())));
        }
        sizes.add(new MenuSetting.Number(size));
        int max = WrightsConfig.maxShapeAxis();
        if (!equal && (kind == Shapes.Kind.BOX || kind == Shapes.Kind.RING)) {
            String key = kind == Shapes.Kind.BOX ? "menu.wrights.shape_depth" : "menu.wrights.shape_thickness";
            sizes.add(new Number("depth", key, key + "_hint", 1, max, WrightsClientConfig.SHAPE_THICKNESS::get, WrightsClientConfig::setShapeThickness));
        }
        if (!equal && kind.usesHeight()) {
            sizes.add(new Number("height", "menu.wrights.shape_height", "menu.wrights.shape_height_hint", 1, max, WrightsClientConfig.SHAPE_HEIGHT::get, WrightsClientConfig::setShapeHeight));
        }
        if (WrightsConfig.allowShapeHollow()) {
            boolean hollow = WrightsClientConfig.SHAPE_HOLLOW.get();
            Choice inside = new Choice("inside", "menu.wrights.tool_inside", "menu.wrights.shape_hollow_hint",
                    new Option("menu.wrights.tool_empty", hollow, () -> WrightsClientConfig.setShapeHollow(true)),
                    new Option("menu.wrights.tool_full", !hollow, () -> WrightsClientConfig.setShapeHollow(false)));
            simple.add(inside);
            sizes.add(inside);
        }
        simple.add(BLOCKS);

        More more = new More();
        more.add(Category.SIZE, sizes, WrightsClientConfig::syncShapeEqualDims, WrightsClientConfig.SHAPE_SIZE, WrightsClientConfig.SHAPE_HEIGHT,
                WrightsClientConfig.SHAPE_THICKNESS, WrightsClientConfig.SHAPE_HOLLOW, WrightsClientConfig.SHAPE_EQUAL_SIDES);
        more.add(Category.TURN, turns(), WrightsClientConfig.SHAPE_PLANE, WrightsClientConfig.SHAPE_YAW);
        where(more, false);
        List<MenuSetting> blocks = blocks();
        if (WrightsConfig.allowShapeVoid()) {
            blocks.add(voids("menu.wrights.shape_void_hint"));
        }
        more.add(Category.BLOCKS, blocks, WrightsClientConfig.SHAPE_FILL_MODE, WrightsClientConfig.SHAPE_ORDER_BATCH, WrightsClientConfig.SHAPE_VOID);
        order(more);
        crew(more);
        int yaw = WrightsClientConfig.SHAPE_YAW.get();
        Shapes.Bounds box = QuickEditModel.shapeBounds(kind, yaw);
        return new ToolView("shape", "menu.wrights.shape_kind_" + kind.name().toLowerCase(Locale.ROOT), HoldMenuTree.icon(kind), picks, null, simple,
                more.settings, more.resets, () -> QuickEditModel.shape(kind, yaw), size(box.sizeX(), box.sizeY(), box.sizeZ()), QuickEditModel.count(kind, yaw), true, null,
                "menu.wrights.tool_build", arm(WrightsClientState::selectShapeTool));
    }

    private static MenuNumber shapeSize(Shapes.Kind kind, boolean equal) {
        String key = equal ? "size" : switch (kind) {
            case BOX, SQUARE -> "width";
            case CIRCLE, CYLINDER, SPHERE, DOME, RING, PYRAMID -> "diameter";
            default -> "size";
        };
        return new MenuNumber("size", "menu.wrights.shape_" + key, key.equals("diameter") ? "menu.wrights.tool_diameter_hint" : "menu.wrights.shape_" + key + "_hint",
                1, WrightsConfig.maxShapeAxis(), WrightsClientConfig.SHAPE_SIZE::get, value -> {
                    WrightsClientConfig.setShapeSize(value);
                    WrightsClientConfig.syncShapeEqualDims();
                });
    }

    private static List<MenuSetting> turns() {
        int plane = Shapes.clampPlane(WrightsClientConfig.SHAPE_PLANE.get());
        int yaw = Shapes.clampYaw(WrightsClientConfig.SHAPE_YAW.get());
        List<Option> ways = new ArrayList<>();
        // Saved as 0 up, 1 along Z, 2 along X.
        String[] planes = {"y", "z", "x"};
        for (int i = 0; i < planes.length; i++) {
            int way = i;
            ways.add(new Option("menu.wrights.tool_lies_" + planes[i], "menu.wrights.shape_axis_hint", plane == i, () -> WrightsClientConfig.setShapePlane(way)));
        }
        List<Option> turns = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            int turn = i;
            turns.add(new Option("menu.wrights.shape_rot_" + i * 90, yaw == i, () -> WrightsClientConfig.setShapeYaw(turn)));
        }
        return List.of(new Choice("plane", "menu.wrights.tool_lies", "menu.wrights.shape_axis_hint", 3, ways),
                new Choice("yaw", "menu.wrights.tool_turned", "menu.wrights.shape_rotation_hint", 4, turns));
    }

    // ------------------------------------------------------------------ Swap

    /** It has no settings: what is lifted and where it goes is chosen in the world. */
    private static ToolView carry() {
        return new ToolView("carry", "hud.wrights.main_carry", "cube", List.of(), Component.translatable("menu.wrights.carry_about"), List.of(), Map.of(), Map.of(), () -> null, null, -1, false, null,
                CarryTool.carrying() ? "menu.wrights.carry_set_down" : "menu.wrights.carry_use", () -> {
                    if (ControllerHand.take()) {
                        close();
                        WrightsClientState.enterCarry();
                    }
                });
    }

    private static ToolView swap() {
        Shapes.ExchangeForm saved = WrightsClientConfig.exchangeForm();
        Shapes.ExchangeForm form = saved.stairsPath() ? Shapes.ExchangeForm.FLOOR : saved;
        List<Pick> picks = new ArrayList<>();
        for (Shapes.ExchangeForm entry : Shapes.ExchangeForm.exchangeForms()) {
            picks.add(new Pick(entry.name().toLowerCase(Locale.ROOT), entry.langKey(), HoldMenuTree.icon(entry), entry == form, null,
                    () -> WrightsClientConfig.applyExchangeForm(entry.ordinal(), player())));
        }
        Shapes.Kind kind = WrightsClientConfig.exchangeKind();
        boolean equal = form.plate() && WrightsClientConfig.exchangeEqualSides();
        int max = WrightsConfig.maxShapeAxis();
        List<MenuSetting> sizes = new ArrayList<>();
        if (form.plate()) {
            sizes.add(new Switch("equal", "menu.wrights.exchange_equal", "menu.wrights.exchange_equal_hint", equal, null, () -> {
                if (form == Shapes.ExchangeForm.WALL) {
                    WrightsClientConfig.setExchangeWallEqual(!WrightsClientConfig.exchangeWallEqual());
                } else {
                    WrightsClientConfig.setExchangeFloorEqual(!WrightsClientConfig.exchangeFloorEqual());
                }
            }));
        }
        MenuNumber size;
        if (form.line()) {
            boolean pillar = form == Shapes.ExchangeForm.PILLAR;
            size = new MenuNumber("size", pillar ? "menu.wrights.shape_height" : "menu.wrights.exchange_beam_length",
                    pillar ? "menu.wrights.exchange_pillar_height_hint" : "menu.wrights.exchange_beam_length_hint", 1, max,
                    WrightsClientConfig::exchangeLineLength, value -> {
                        WrightsClientConfig.setExchangeLineLength(value);
                        WrightsClientConfig.enforceExchangeLineFootprint();
                    });
        } else {
            MenuNumber plain = shapeSize(kind, equal);
            size = new MenuNumber("size", plain.labelKey(), plain.tipKey(), 1, max, plain.value(), value -> {
                WrightsClientConfig.setShapeSize(value);
                if (form.plate()) {
                    WrightsClientConfig.syncExchangeEqualDims();
                }
            });
        }
        sizes.add(new MenuSetting.Number(size));
        if (!form.line() && kind.usesHeight() && !equal) {
            sizes.add(new Number("height", "menu.wrights.shape_height", "menu.wrights.shape_height_hint", 1, max, WrightsClientConfig.SHAPE_HEIGHT::get, WrightsClientConfig::setShapeHeight));
        }
        if (WrightsClientConfig.circleForm()) {
            boolean wall = WrightsClientConfig.circleWallMount();
            sizes.add(new Choice("mount", "menu.wrights.place_circle_mount", "menu.wrights.place_circle_mount_hint",
                    new Option("menu.wrights.place_circle_floor", !wall, () -> WrightsClientConfig.setCircleWall(false, player())),
                    new Option("menu.wrights.place_circle_wall", wall, () -> WrightsClientConfig.setCircleWall(true, player()))));
        }
        ExchangeFamilies.Match match = WrightsClientConfig.exchangeMatch();
        MenuSetting.Blocks to = new MenuSetting.Blocks("menu.wrights.tool_swap_to", "menu.wrights.exchange_to_hint");
        Choice what = new Choice("match", "menu.wrights.tool_swap_what", "menu.wrights.exchange_match_hint",
                match("same", match, ExchangeFamilies.Match.SAME), match("similar", match, ExchangeFamilies.Match.SIMILAR), match("any", match, ExchangeFamilies.Match.ANY));

        More more = new More();
        more.add(Category.SIZE, sizes, () -> WrightsClientConfig.applyExchangeForm(form.ordinal(), player()), WrightsClientConfig.SHAPE_SIZE, WrightsClientConfig.SHAPE_HEIGHT,
                WrightsClientConfig.SHAPE_THICKNESS, WrightsClientConfig.EXCHANGE_FLOOR_EQUAL, WrightsClientConfig.EXCHANGE_WALL_EQUAL);
        where(more, true);
        List<MenuSetting> blocks = blocks();
        blocks.add(new Switch("silk", "menu.wrights.exchange_silk", "menu.wrights.exchange_silk_hint", WrightsClientConfig.exchangeSilk(), null,
                () -> WrightsClientConfig.setExchangeSilk(!WrightsClientConfig.exchangeSilk())));
        if (WrightsConfig.allowShapeVoid()) {
            blocks.add(voids("menu.wrights.exchange_void_hint"));
        }
        more.add(Category.BLOCKS, blocks, WrightsClientConfig.SHAPE_FILL_MODE, WrightsClientConfig.SHAPE_ORDER_BATCH, WrightsClientConfig.EXCHANGE_SILK, WrightsClientConfig.SHAPE_VOID);
        order(more);
        crew(more);
        Shapes.Bounds box = QuickEditModel.shapeBounds(kind, 0);
        return new ToolView("swap", form.langKey(), HoldMenuTree.icon(form), picks, null, List.of(new MenuSetting.Number(size), what, to), more.settings, more.resets,
                () -> QuickEditModel.shape(kind), size(box.sizeX(), box.sizeY(), box.sizeZ()), QuickEditModel.count(kind, 0), false, null,
                "menu.wrights.tool_swap", arm(WrightsClientState::selectExchangeTool));
    }

    private static Option match(String name, ExchangeFamilies.Match now, ExchangeFamilies.Match match) {
        return new Option("menu.wrights.exchange_match_" + name, now == match, () -> WrightsClientConfig.setExchangeMatch(match));
    }

    // ------------------------------------------------------------------ Place

    private static ToolView place() {
        boolean bridge = WrightsClientConfig.placeBridgeStyle();
        boolean stairs = WrightsClientConfig.placeStairsStyle();
        boolean up = WrightsClientConfig.placeStairsUp();
        List<Pick> picks = List.of(
                new Pick("to_me", "menu.wrights.place_aim_me", "path", !bridge && !stairs, null, () -> WrightsClientConfig.setPlaceStyle(1)),
                new Pick("bridge", "menu.wrights.place_aim_bridge", "bridge", bridge, null, () -> WrightsClientConfig.setPlaceStyle(2)),
                new Pick("stairs_up", "hud.wrights.mine_stairs_up", "stairs", stairs && up, null, () -> stairs(true)),
                new Pick("stairs_down", "hud.wrights.mine_stairs_down", "stairs_down", stairs && !up, null, () -> stairs(false)));
        Number width = number("width", stairs ? "menu.wrights.place_stairs_width" : "menu.wrights.place_bridge_width", PLACE_MAX,
                WrightsClientConfig::placeBridgeWidth, WrightsClientConfig::setPlaceBridgeWidth);
        Number length = bridge || stairs
                ? number("length", stairs ? "menu.wrights.place_stairs_height" : "menu.wrights.place_bridge_offset", PLACE_MAX,
                        WrightsClientConfig::placeBridgeOffset, WrightsClientConfig::setPlaceBridgeOffset)
                : number("height", "menu.wrights.place_to_me_height", PLACE_MAX, WrightsClientConfig::placeToMeHeight, WrightsClientConfig::setPlaceToMeHeight);
        List<MenuSetting> sizes = List.of(length, width);
        More more = new More();
        more.add(Category.SIZE, sizes, WrightsClientConfig.PLACE_BRIDGE_OFFSET, WrightsClientConfig.PLACE_BRIDGE_WIDTH, WrightsClientConfig.PLACE_TO_ME_HEIGHT);
        List<MenuSetting> blocks = blocks();
        if (bridge) {
            boolean replace = WrightsClientConfig.placeReplace();
            blocks.add(new Choice("replace", null, "menu.wrights.place_replace_hint",
                    new Option("menu.wrights.place_replace_off", !replace, () -> WrightsClientConfig.setPlaceReplace(false)),
                    new Option("menu.wrights.place_replace_on", replace, () -> WrightsClientConfig.setPlaceReplace(true))));
        }
        if (WrightsConfig.allowShapeVoid()) {
            blocks.add(voids("menu.wrights.place_void_hint"));
        }
        more.add(Category.BLOCKS, blocks, WrightsClientConfig.SHAPE_FILL_MODE, WrightsClientConfig.SHAPE_ORDER_BATCH, WrightsClientConfig.PLACE_REPLACE, WrightsClientConfig.SHAPE_VOID);
        order(more);
        crew(more);
        int wide = WrightsClientConfig.placeBridgeWidth();
        int far = WrightsClientConfig.placeBridgeOffset();
        boolean path = bridge || stairs;
        String name = bridge ? "menu.wrights.place_aim_bridge" : stairs ? (up ? "hud.wrights.mine_stairs_up" : "hud.wrights.mine_stairs_down") : "menu.wrights.place_aim_me";
        return new ToolView("place", name, bridge ? "bridge" : stairs ? (up ? "stairs" : "stairs_down") : "path", picks, null, List.of(length, width, BLOCKS),
                more.settings, more.resets, path ? QuickEditModel::path : QuickEditModel::toMe,
                stairs ? size(wide, far, far) : Component.translatable("screen.wrights.quick_edit_size", wide, bridge ? far : WrightsClientConfig.placeToMeHeight()),
                path ? WrightsClientState.placePathCells(BlockPos.ZERO, Direction.SOUTH, far, wide, stairs, up).size() : -1, path, null,
                "menu.wrights.tool_place", arm(WrightsClientState::selectPlaceTool));
    }

    private static void stairs(boolean up) {
        WrightsClientConfig.setPlaceStairsUp(up);
        WrightsClientConfig.setPlaceStyle(3);
    }

    private static Number number(String id, String key, int max, java.util.function.IntSupplier value, java.util.function.IntConsumer set) {
        return new Number(id, key, key + "_hint", 1, max, value, set);
    }

    // ------------------------------------------------------------------ Copy

    private static ToolView copy(Consumer<String> open) {
        List<Pick> picks = new ArrayList<>();
        CaptureStyle now = WrightsClientState.captureStyle;
        if (WrightsConfig.allowCapture()) {
            picks.add(capture(CaptureStyle.CORNERS, "corners", "floor", now, null));
            picks.add(capture(CaptureStyle.BOX, "box", "box", now, null));
            picks.add(capture(CaptureStyle.MOVE, "move", "path", now, WrightsClientState.hasBox() ? null : "hud.wrights.mode_move_need"));
        }
        if (WrightsConfig.allowPlace()) {
            picks.add(new Pick("use", "menu.wrights.tool_use_saved", "house", false, null, () -> open.accept("blueprints")));
        }
        List<MenuSetting> simple = new ArrayList<>();
        if (WrightsConfig.allowCopyFluids()) {
            simple.add(new Switch("fluids", "screen.wrights.copy_fluids", "screen.wrights.copy_fluids_hint", WrightsClientConfig.COPY_FLUIDS.get(), null,
                    () -> WrightsClientConfig.setCopyFluids(!WrightsClientConfig.COPY_FLUIDS.get())));
        }
        simple.addAll(copying().subList(0, 2));
        String style = "hud.wrights.mode_" + now.name().toLowerCase(Locale.ROOT);
        return new ToolView("copy", style, "copy", picks, null, simple, Map.of(), Map.of(), () -> null, null, -1, false, null,
                "menu.wrights.tool_copy", arm(() -> WrightsClientState.chooseCaptureStyle(now == CaptureStyle.MOVE && !WrightsClientState.hasBox() ? CaptureStyle.CORNERS : now)));
    }

    private static Pick capture(CaptureStyle style, String name, String icon, CaptureStyle now, @Nullable String locked) {
        return new Pick(name, "hud.wrights.mode_" + name, icon, style == now, locked, () -> WrightsClientState.captureStyle = style);
    }

    /** What is copied along with the blocks: chests and machines, their setup, and everything (creative). */
    private static List<MenuSetting> copying() {
        boolean blocks = WrightsClientConfig.COPY_NBT_BLOCKS.get();
        boolean settings = WrightsConfig.copySettings();
        Player player = player();
        boolean all = WrightsConfig.copyAll() && player != null && player.getAbilities().instabuild && !player.isSpectator();
        Component first = blocks ? null : Component.translatable("menu.wrights.tool_copy_first");
        return List.of(
                new Switch("copy_blocks", "screen.wrights.copy_nbt_blocks", "screen.wrights.copy_nbt_blocks_hint", blocks, null, () -> WrightsClientConfig.setCopyNbtBlocks(!blocks)),
                new Switch("copy_settings", "screen.wrights.copy_nbt_settings",
                        WrightsConfig.copySettingsWhitelist() ? "screen.wrights.copy_nbt_settings_whitelist_hint" : "screen.wrights.copy_nbt_settings_hint",
                        settings && WrightsClientConfig.COPY_NBT_SETTINGS.get(), settings ? first : off(false),
                        () -> WrightsClientConfig.setCopyNbtSettings(!WrightsClientConfig.COPY_NBT_SETTINGS.get())),
                new Switch("copy_all", "screen.wrights.copy_nbt_all", "screen.wrights.copy_nbt_all_hint", all && WrightsClientConfig.COPY_NBT_ALL.get(),
                        !WrightsConfig.copyAll() ? off(false) : !all ? Component.translatable("screen.wrights.copy_nbt_all_hint") : first,
                        () -> WrightsClientConfig.setCopyNbtAll(!WrightsClientConfig.COPY_NBT_ALL.get())));
    }

    // ------------------------------------------------------------------ Mirror

    private static ToolView mirror() {
        boolean blocks = WrightsClientConfig.mirrorBlocks();
        List<Pick> picks = new ArrayList<>();
        if (WrightsConfig.allowMirrorBlocks()) {
            picks.add(new Pick("blocks", "menu.wrights.mirror_blocks", "cube", blocks || !WrightsConfig.allowMirrorBlueprints(), null, () -> WrightsClientConfig.setMirrorBlocks(true)));
        }
        if (WrightsConfig.allowMirrorBlueprints()) {
            picks.add(new Pick("blueprints", "menu.wrights.mirror_blueprints", "house", !blocks || !WrightsConfig.allowMirrorBlocks(), null, () -> WrightsClientConfig.setMirrorBlocks(false)));
        }
        int axes = WrightsClientConfig.MIRROR_AXES.get() & 7;
        boolean byAxis = WrightsConfig.allowMirrorAxes() && axes != 0;
        List<MenuSetting> simple = new ArrayList<>();
        simple.add(flag("ghosts", "menu.wrights.mirror_on", WrightsClientConfig.MIRROR_ON::get, WrightsClientConfig::setMirrorOn));
        if (WrightsConfig.allowMirrorAxes()) {
            simple.add(new Choice("style", "menu.wrights.mirror_style", "menu.wrights.mirror_style_hint",
                    new Option("menu.wrights.mirror_style_axis", byAxis, WrightsClientConfig::setMirrorStyleAxes),
                    new Option("menu.wrights.mirror_style_face", !byAxis, WrightsClientConfig::setMirrorStyleAnchored)));
        }
        if (byAxis) {
            simple.add(new Choice("axes", "menu.wrights.mirror_axis", "menu.wrights.mirror_axis_hint",
                    axis("x", axes, Mirror.AXIS_X), axis("y", axes, Mirror.AXIS_Y), axis("z", axes, Mirror.AXIS_Z)));
        } else {
            simple.add(number("copies", "menu.wrights.mirror_pattern", Math.max(1, WrightsConfig.maxMirrorCopies()),
                    () -> WrightsConfig.allowedPattern(WrightsClientConfig.MIRROR_PATTERN.get()), WrightsClientConfig::setMirrorPattern));
        }

        More more = new More();
        // Reset leaves the anchor; Clear anchor takes it away.
        more.add(Category.WHERE, anchor(), WrightsClientConfig.MIRROR_FACE);
        List<MenuSetting> copies = new ArrayList<>(copying());
        copies.add(flag("shapes", "menu.wrights.mirror_shapes", WrightsClientConfig.MIRROR_SHAPES::get, WrightsClientConfig::setMirrorShapes));
        if (blocks && WrightsConfig.allowMirrorReplace()) {
            copies.add(flag("mirror_replace", "menu.wrights.mirror_replace", WrightsClientConfig::mirrorReplace, WrightsClientConfig::setMirrorReplace));
        }
        more.add(Category.BLOCKS, copies, WrightsClientConfig.COPY_NBT_BLOCKS, WrightsClientConfig.COPY_NBT_SETTINGS, WrightsClientConfig.COPY_NBT_ALL,
                WrightsClientConfig.MIRROR_SHAPES, WrightsClientConfig.MIRROR_REPLACE);
        if (blocks && WrightsConfig.allowMirrorMine()) {
            List<MenuSetting> digs = new ArrayList<>();
            digs.add(flag("mirror_mine", "menu.wrights.mirror_mine", WrightsClientConfig::mirrorMine, WrightsClientConfig::setMirrorMine));
            if (WrightsClientConfig.mirrorMine()) {
                boolean any = WrightsClientConfig.mirrorMineAny();
                digs.add(new Choice("mirror_any", "menu.wrights.tool_mirror_which", null,
                        new Option("menu.wrights.mirror_mine_same", !any, () -> WrightsClientConfig.setMirrorMineAny(false)),
                        new Option("menu.wrights.mirror_mine_any", any, () -> WrightsClientConfig.setMirrorMineAny(true))));
                if (WrightsConfig.allowVoidBlocks()) {
                    digs.add(flag("mirror_void", "menu.wrights.mirror_mine_void", WrightsClientConfig::mirrorMineVoid, WrightsClientConfig::setMirrorMineVoid));
                }
            }
            more.add(Category.DIG, digs, WrightsClientConfig.MIRROR_MINE, WrightsClientConfig.MIRROR_MINE_ANY, WrightsClientConfig.MIRROR_MINE_VOID);
        }
        order(more);
        Runnable use = arm(() -> WrightsClientState.selectMirrorMode(WrightsClientConfig.mirrorBlocks()));
        return new ToolView("mirror", blocks ? "menu.wrights.mirror_blocks" : "menu.wrights.mirror_blueprints", "mirror", picks, null, simple, more.settings, more.resets,
                () -> null, null, -1, false, null, "menu.wrights.tool_mirror", use);
    }

    private static Option axis(String name, int axes, int bit) {
        return new Option("menu.wrights.mirror_axis_" + name, "menu.wrights.mirror_axis_" + name + "_hint", (axes & bit) != 0, () -> WrightsClientConfig.toggleMirrorAxis(bit));
    }

    private static Switch flag(String id, String key, BooleanSupplier now, Consumer<Boolean> set) {
        boolean on = now.getAsBoolean();
        return new Switch(id, key, key + "_hint", on, null, () -> set.accept(!on));
    }

    private static List<MenuSetting> anchor() {
        String dimension = dimension();
        boolean set = WrightsClientConfig.MIRROR_SET.get();
        boolean here = WrightsClientConfig.mirrorPlaced(dimension);
        List<MenuSetting> list = new ArrayList<>();
        if (here) {
            BlockPos at = WrightsClientConfig.mirrorAnchor();
            Direction.Axis axis = Direction.from3DDataValue(WrightsClientConfig.MIRROR_FACE.get()).getAxis();
            int copies = Mirror.copyCount(WrightsClientConfig.MIRROR_PATTERN.get(), WrightsClientConfig.MIRROR_AXES.get());
            boolean armed = WrightsClientConfig.mirrorArmed(dimension);
            Runnable show = () -> {
                WrightsClientState.glowMirrorAnchor(dimension, at);
                close();
            };
            list.add(new Line("mirror_at", Component.translatable("menu.wrights.mirror_anchor", at.getX(), at.getY(), at.getZ(), axis.getName().toUpperCase(Locale.ROOT)), 1,
                    HoloStyle.LIGHT_CYAN, Component.translatable("menu.wrights.mirror_highlight_hint"), show));
            list.add(new Line("mirror_copies", Component.translatable(armed ? "menu.wrights.mirror_copies" : "menu.wrights.mirror_paused", copies), 2,
                    armed ? HoloStyle.TEXT : HoloStyle.MUTED, null, null));
            List<Option> faces = new ArrayList<>();
            for (Direction.Axis face : Direction.Axis.values()) {
                faces.add(new Option("menu.wrights.mirror_axis_" + face.getName(), face == axis,
                        () -> WrightsClientConfig.setMirrorFace(Direction.get(Direction.AxisDirection.POSITIVE, face).get3DDataValue())));
            }
            list.add(new Choice("face", "menu.wrights.mirror_axis_anchor", null, 3, faces));
            list.add(new Buttons(new Press("mirror_show", "menu.wrights.mirror_highlight", "menu.wrights.mirror_highlight_hint", null, show)));
        } else {
            list.add(new Line("mirror_at", Component.translatable(set ? "menu.wrights.mirror_other_world" : "menu.wrights.mirror_none"), 4, HoloStyle.MUTED, null, null));
        }
        list.add(new Buttons(new Press("mirror_clear", "menu.wrights.mirror_clear", "menu.wrights.mirror_clear_hint",
                set ? null : Component.translatable("menu.wrights.tool_anchor_none"), WrightsClientConfig::clearMirror)));
        return list;
    }

    // ------------------------------------------------------------------ Dig

    private static ToolView dig(int style, Consumer<String> open) {
        List<MenuSetting> simple = new ArrayList<>();
        More more = new More();
        String name = MineTool.styleKey(style);
        Component size = null;
        long blocks = -1;
        java.util.function.Supplier<QuickEditModel> model = () -> null;
        String about;
        switch (style) {
            case MineTool.TUNNEL -> {
                about = "dig";
                simple.add(dug("width", "menu.wrights.mine_width", 1, 9, WrightsClientConfig::digWidth, WrightsClientConfig::setDigWidth));
                simple.add(dug("height", "menu.wrights.mine_height", 1, 9, WrightsClientConfig::digHeight, WrightsClientConfig::setDigHeight));
                simple.add(dug("ahead", "menu.wrights.mine_ahead", 1, 12, WrightsClientConfig::digAhead, WrightsClientConfig::setDigAhead));
                more.add(Category.SIZE, simple, WrightsClientConfig.DIG_WIDTH, WrightsClientConfig.DIG_HEIGHT, WrightsClientConfig.DIG_AHEAD);
                int w = WrightsClientConfig.digWidth();
                int h = WrightsClientConfig.digHeight();
                int d = WrightsClientConfig.digAhead();
                size = size(w, h, d);
                blocks = (long) w * h * d;
                model = () -> QuickEditModel.dug(w, h, d);
            }
            case MineTool.STAIRS_DOWN, MineTool.STAIRS_UP -> {
                about = "stairs";
                simple.add(dug("steps", "menu.wrights.mine_steps", 1, 32, WrightsClientConfig::stairsSteps, WrightsClientConfig::setStairsSteps));
                simple.add(dug("width", "menu.wrights.mine_width", 1, 9, WrightsClientConfig::stairsWidth, WrightsClientConfig::setStairsWidth));
                simple.add(dug("headroom", "menu.wrights.mine_headroom", 3, 9, WrightsClientConfig::stairsHeight, WrightsClientConfig::setStairsHeight));
                more.add(Category.SIZE, simple, WrightsClientConfig.STAIRS_STEPS, WrightsClientConfig.STAIRS_WIDTH, WrightsClientConfig.STAIRS_HEIGHT);
                int steps = WrightsClientConfig.stairsSteps();
                int w = WrightsClientConfig.stairsWidth();
                int h = WrightsClientConfig.stairsHeight();
                size = Component.translatable("screen.wrights.quick_edit_size", w, h);
                blocks = (long) steps * w * h;
                model = () -> QuickEditModel.dugStairs(steps, w, h, style == MineTool.STAIRS_UP);
            }
            case MineTool.HARVEST -> {
                about = "harvest";
                boolean corners = WrightsClientConfig.harvestCorners();
                simple.add(new Choice("zone", "menu.wrights.harvest_pick", "menu.wrights.harvest_pick_tip",
                        new Option("menu.wrights.harvest_pick_block", !corners, () -> WrightsClientConfig.setHarvestCorners(false)),
                        new Option("hud.wrights.mode_corners", corners, () -> WrightsClientConfig.setHarvestCorners(true))));
                simple.add(corners ? new Line("corners", Component.translatable("menu.wrights.harvest_corners_how"), 2, HoloStyle.LIGHT_CYAN, null, null)
                        : dug("reach", "menu.wrights.harvest_reach", 0, 16, WrightsClientConfig::harvestReach, WrightsClientConfig::setHarvestReach).says(ToolViews::around));
                more.add(Category.SIZE, simple, WrightsClientConfig.HARVEST_REACH, WrightsClientConfig.HARVEST_CORNERS);
            }
            case MineTool.SCAN -> {
                about = "scan";
                int cost = com.wrights.blueprint.OreScan.cost(player());
                simple.add(new Line("pulse", cost > 0 ? Component.translatable("menu.wrights.mine_scan_pulse", PortEnergy.fe(cost), MineTool.scanReach())
                        : Component.translatable("menu.wrights.mine_scan_pulse_free", MineTool.scanReach()), 3, HoloStyle.TEXT, null, null));
                simple.add(marks());
            }
            case MineTool.LOOK -> {
                about = "look_ore";
                simple.add(new Line("reach", lookReach(), 3, HoloStyle.TEXT, null, null));
            }
            case MineTool.MINE_ORES -> {
                about = "ores";
                simple.add(marks());
                simple.add(new Line("tunnels", Component.translatable("menu.wrights.ore_tunnels", Component.translatable(WrightsClientConfig.oreTunnel() ? "menu.wrights.on" : "menu.wrights.off")), 1,
                        HoloStyle.LIGHT_CYAN, Component.translatable("menu.wrights.mine_tunnel_hint"), null));
                more.add(Category.DIG, List.of(flag("ore_tunnel", "menu.wrights.mine_tunnel", WrightsClientConfig::oreTunnel, WrightsClientConfig::setOreTunnel)), WrightsClientConfig.ORE_TUNNEL);
                simple.add(new Buttons(new Press("ores_stop", "menu.wrights.mine_ores_stop_all", "menu.wrights.mine_ores_stop_all_hint", null, () -> {
                    PacketDistributor.sendToServer(new BlueprintPayloads.MineOresStop());
                    close();
                })));
            }
            default -> {
                about = "quarry";
                int max = WrightsConfig.MAX_MINE_AXIS;
                simple.add(dug("width", "menu.wrights.mine_width", 1, max, WrightsClientConfig::mineWidth, WrightsClientConfig::setMineWidth));
                simple.add(dug("height", "menu.wrights.mine_height", 1, max, WrightsClientConfig::mineHeight, WrightsClientConfig::setMineHeight));
                simple.add(dug("depth", "menu.wrights.mine_depth", 1, max, WrightsClientConfig::mineDepth, WrightsClientConfig::setMineDepth));
                more.add(Category.SIZE, simple, WrightsClientConfig.MINE_WIDTH, WrightsClientConfig.MINE_HEIGHT, WrightsClientConfig.MINE_DEPTH);
                int w = WrightsClientConfig.mineWidth();
                int h = WrightsClientConfig.mineHeight();
                int d = WrightsClientConfig.mineDepth();
                size = size(w, h, d);
                blocks = (long) w * h * d;
                model = () -> QuickEditModel.dug(w, h, d);
            }
        }
        Line note = null;
        if (!MineTool.finds(style)) {
            // A harvest always gives the crystals.
            boolean voids = WrightsClientConfig.mineVoid() && style != MineTool.HARVEST;
            note = drops(voids);
            List<MenuSetting> where = new ArrayList<>();
            where.add(note);
            where.add(new Buttons(
                    new Press("bind", "menu.wrights.mine_bind_chest", "menu.wrights.mine_drops_hint", null, () -> {
                        if (!ControllerHand.take()) {
                            return;
                        }
                        WrightsClientState.enterMine();
                        MineTool.bindAim = true;
                        close();
                        Players.tell(player(), Component.translatable("hud.wrights.mine_bind_aim"), true);
                    }),
                    new Press("unbind", "menu.wrights.mine_clear_chest", "menu.wrights.mine_drops_hint",
                            WrightsClientState.supplyBound ? null : Component.translatable("menu.wrights.tool_no_chest"), WrightsClientState::clearSupplyBind)));
            List<Option> ways = new ArrayList<>();
            for (DigMode way : DigMode.values()) {
                if (DigCards.lock(way, style == MineTool.HARVEST) == null) {
                    ways.add(new Option(DigCards.key(way, ""), DigCards.key(way, "_tip"), DigCards.chosen(style == MineTool.HARVEST) == way, () -> WrightsClientConfig.setDigMode(way)));
                }
            }
            where.add(new Choice("dig_way", "menu.wrights.dig_way", null, 2, ways));
            where.add(new Buttons(new Press("levels", "menu.wrights.dig_levels", "menu.wrights.dig_levels_about", null, () -> open.accept("dig_levels"))));
            more.add(Category.BLOCKS, where, WrightsClientConfig.DIG_MODE, WrightsClientConfig.MINE_VOID);
            crew(more);
        }
        return new ToolView(id(style), name, HoldMenuTree.icon(style), List.of(), Component.translatable("menu.wrights.tool_about_" + about), List.copyOf(simple), more.settings, more.resets,
                model, size, blocks, false, note, style == MineTool.SCAN ? "menu.wrights.tool_scan" : style == MineTool.HARVEST ? "menu.wrights.tool_harvest"
                        : style == MineTool.LOOK ? "menu.wrights.tool_look_ore" : "menu.wrights.tool_dig", arm(() -> {
                    WrightsClientConfig.setMineStyle(style);
                    WrightsClientState.enterMine();
                    if (style == MineTool.LOOK) {
                        // Nothing to aim at: the button sends the wrights too.
                        MineTool.look();
                    }
                }));
    }

    /** How far the wrights fly with what is researched. */
    static Component lookReach() {
        Player player = player();
        int side = Math.max(0, com.wrights.ore.SurveyArea.radius(node -> player == null || com.wrights.research.Research.has(player, node))) * 2 + 1;
        return Component.translatable("menu.wrights.look_ore_reach", side, side);
    }

    private static Number dug(String id, String key, int min, int max, java.util.function.IntSupplier value, java.util.function.IntConsumer set) {
        return new Number(id, key, null, min, max, value, set);
    }

    private static Line marks() {
        int marks = OreMap.count();
        return new Line("marks", marks > 0 ? Component.translatable("menu.wrights.mine_scan_marks", marks, WrightsHud.clock(OreMap.secondsLeft()))
                : Component.translatable("menu.wrights.mine_scan_none"), 2, marks > 0 ? HoloStyle.LIGHT_CYAN : HoloStyle.MUTED, null, null);
    }

    /** Where the blocks go. A chest can be clicked and then lights up in the world. */
    private static Line drops(boolean voids) {
        BlockPos chest = WrightsClientState.supplyBound ? WrightsClientState.supplyPos : null;
        if (voids || chest == null) {
            return new Line("drops", Component.translatable(voids ? "menu.wrights.mine_drops_void" : "hud.wrights.mine_drops_inventory"), 1,
                    HoloStyle.LIGHT_CYAN, Component.translatable("menu.wrights.mine_drops_hint"), null);
        }
        return new Line("drops", Component.translatable("hud.wrights.mine_drops_chest", chest.getX(), chest.getY(), chest.getZ()), 1, HoloStyle.LIGHT_CYAN,
                Component.translatable("menu.wrights.mine_drops_chest_hint"), () -> {
                    WrightsClientState.highlightSupply();
                    close();
                });
    }
}
