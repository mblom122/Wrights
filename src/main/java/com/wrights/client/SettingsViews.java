package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;

import com.wrights.WrightsClientConfig;
import com.wrights.client.MenuSetting.Buttons;
import com.wrights.client.MenuSetting.Choice;
import com.wrights.client.MenuSetting.Line;
import com.wrights.client.MenuSetting.Number;
import com.wrights.client.MenuSetting.Option;
import com.wrights.client.MenuSetting.Press;
import com.wrights.client.MenuSetting.Switch;
import com.wrights.network.BlueprintPayloads;

/** What {@link SettingsPage} shows, made from the settings as they are now. */
final class SettingsViews {
    /** The corners of the screen, in the order of {@link PortHud}. */
    private static final String[] CORNERS = {"top_left", "top_right", "bottom_left", "bottom_right"};

    enum Category {
        LOOK, BUILDING, SUPPLY, MESSAGES, SCREEN;

        String key() {
            return "menu.wrights.set_" + name().toLowerCase(Locale.ROOT);
        }
    }

    /** @param reset puts the category back to normal, or null when it has nothing to put back */
    record View(List<MenuSetting> left, List<MenuSetting> right, @Nullable Runnable reset) {
    }

    private final Consumer<CustomPacketPayload> send;
    /** The player may let jobs finish at once. */
    private final BooleanSupplier creative;
    private final Consumer<Function<Screen, Screen>> show;
    Consumer<Component> say = message -> {
    };
    /** Look shows every colour by itself instead of the few choices. */
    private boolean all;

    SettingsViews(Consumer<CustomPacketPayload> send, BooleanSupplier creative, Consumer<Function<Screen, Screen>> show) {
        this.send = send;
        this.creative = creative;
        this.show = show;
    }

    View view(Category category) {
        return switch (category) {
            case LOOK -> look();
            case BUILDING -> building();
            case SUPPLY -> new View(List.of(note("menu.wrights.set_supply_how", 3), new MenuSetting.Sources()), List.of(new MenuSetting.MoreSources()),
                    reset(WrightsClientConfig.SHAPE_SUPPLY));
            case MESSAGES -> new View(
                    List.of(number("done", "menu.wrights.set_done", "menu.wrights.set_done_tip", 0, 120, WrightsClientConfig::jobDoneMinSeconds, WrightsClientConfig::setJobDoneMinSeconds),
                            press("move_messages", "menu.wrights.hud_place", "menu.wrights.hud_place_hint", () -> show.accept(HudPlaceScreen::new))),
                    List.of(note("menu.wrights.set_places", 1), new MenuSetting.Places(true, () -> show.accept(HudPlaceScreen::new))),
                    reset(WrightsClientConfig.JOB_DONE_MIN_SECONDS, WrightsClientConfig.HUD_HINT, WrightsClientConfig.HUD_HINT_X, WrightsClientConfig.HUD_HINT_Y,
                            WrightsClientConfig.HUD_TOAST, WrightsClientConfig.HUD_TOAST_X, WrightsClientConfig.HUD_TOAST_Y));
            case SCREEN -> new View(
                    List.of(flip("key_hints", "menu.wrights.key_hints", "menu.wrights.key_hints_hint", WrightsClientConfig.KEY_HINTS),
                            flip("menu_return", "menu.wrights.set_return", "menu.wrights.set_return_tip", WrightsClientConfig.MENU_RETURN),
                            press("move_modes", "menu.wrights.mode_place", "menu.wrights.mode_place_hint", () -> show.accept(ModePlaceScreen::new)),
                            press("intro", "menu.wrights.set_intro", "menu.wrights.set_intro_tip", () -> {
                                WrightsClientConfig.setMenuIntroSeen(false);
                                say.accept(Component.translatable("menu.wrights.set_intro_done"));
                            }),
                            flip("port_panel", "menu.wrights.set_port_panel", "menu.wrights.set_port_panel_tip", WrightsClientConfig.PORT_PANEL),
                            new Choice("port_corner", "menu.wrights.set_port_corner", "menu.wrights.set_port_corner_tip", 2,
                                    java.util.stream.IntStream.range(0, CORNERS.length).mapToObj(corner -> new Option("menu.wrights.corner_" + CORNERS[corner],
                                            WrightsClientConfig.PORT_PANEL_CORNER.get() == corner, () -> WrightsClientConfig.setPortPanelCorner(corner))).toList())),
                    List.of(flip("tidy_button", "menu.wrights.set_tidy_button", "menu.wrights.set_tidy_button_tip", WrightsClientConfig.TIDY_BUTTON),
                            note("menu.wrights.set_places", 1), new MenuSetting.Places(false, () -> show.accept(ModePlaceScreen::new))),
                    reset(WrightsClientConfig.KEY_HINTS, WrightsClientConfig.MENU_RETURN, WrightsClientConfig.PORT_PANEL, WrightsClientConfig.PORT_PANEL_CORNER, WrightsClientConfig.TIDY_BUTTON, WrightsClientConfig.HUD_MODE, WrightsClientConfig.HUD_MODE_X, WrightsClientConfig.HUD_MODE_Y));
        };
    }

    // ------------------------------------------------------------------ look

    private View look() {
        List<MenuSetting> list = new ArrayList<>();
        if (all) {
            list.add(new MenuSetting.Colors("wall", "menu.wrights.wall_color", null, WrightsClientConfig.wallRgb(), WrightsClientConfig::setWallRgb));
            list.add(percent("wall_clear", "menu.wrights.wall_transparency", null, WrightsClientConfig.WALL_TRANSPARENCY::get, WrightsClientConfig::setWallTransparency));
            list.add(new MenuSetting.Colors("edge", "menu.wrights.edge_color", null, WrightsClientConfig.edgeRgb(), WrightsClientConfig::setEdgeRgb));
            list.add(percent("edge_strength", "menu.wrights.edge_opacity", null, WrightsClientConfig.EDGE_OPACITY::get, WrightsClientConfig::setEdgeOpacity));
            list.add(new MenuSetting.Colors("place", "menu.wrights.set_placing", "menu.wrights.set_placing_tip", WrightsClientConfig.placeEdgeRgb(), WrightsClientConfig::setPlaceEdgeRgb));
            list.add(new MenuSetting.Colors("queue", "menu.wrights.set_waiting", "menu.wrights.set_waiting_tip", WrightsClientConfig.queueEdgeRgb(), WrightsClientConfig::setQueueEdgeRgb));
            list.add(percent("ghosts", "menu.wrights.set_ghosts", "menu.wrights.ghost_hint", WrightsClientConfig.GHOST_TRANSPARENCY::get, WrightsClientConfig::setGhostTransparency));
        } else {
            list.add(new MenuSetting.Colors("color", "menu.wrights.set_color", "menu.wrights.set_color_tip", WrightsClientConfig.wallRgb(), color -> {
                WrightsClientConfig.setWallRgb(color);
                WrightsClientConfig.setEdgeRgb(color);
                WrightsClientConfig.setPlaceEdgeRgb(color);
            }));
            list.add(percent("ghosts", "menu.wrights.set_ghosts", "menu.wrights.ghost_hint", WrightsClientConfig.GHOST_TRANSPARENCY::get, WrightsClientConfig::setGhostTransparency));
        }
        list.add(flip("corners", "menu.wrights.corner_markers", "menu.wrights.set_corners_tip", WrightsClientConfig.CORNER_MARKERS));
        list.add(press("all", all ? "menu.wrights.set_few" : "menu.wrights.set_all", null, () -> all = !all));
        return new View(list, List.of(new MenuSetting.BoxPreview()), reset(WrightsClientConfig.WALL_RED, WrightsClientConfig.WALL_GREEN, WrightsClientConfig.WALL_BLUE,
                WrightsClientConfig.WALL_TRANSPARENCY, WrightsClientConfig.EDGE_RED, WrightsClientConfig.EDGE_GREEN, WrightsClientConfig.EDGE_BLUE, WrightsClientConfig.EDGE_OPACITY,
                WrightsClientConfig.QUEUE_EDGE_RED, WrightsClientConfig.QUEUE_EDGE_GREEN, WrightsClientConfig.QUEUE_EDGE_BLUE, WrightsClientConfig.PLACE_EDGE_RED,
                WrightsClientConfig.PLACE_EDGE_GREEN, WrightsClientConfig.PLACE_EDGE_BLUE, WrightsClientConfig.GHOST_TRANSPARENCY, WrightsClientConfig.CORNER_MARKERS));
    }

    // ------------------------------------------------------------------ building

    private View building() {
        boolean may = creative.getAsBoolean();
        List<MenuSetting> left = new ArrayList<>(ToolViews.crew(send));
        left.add(new Switch("instant", "menu.wrights.set_instant", "menu.wrights.build_speed_hint", may && WrightsClientConfig.INSTANT_JOBS.get(),
                may ? null : Component.translatable("menu.wrights.set_instant_locked"), () -> instant(!WrightsClientConfig.INSTANT_JOBS.get())));
        left.add(flip("build_menu", "menu.wrights.set_ask", "menu.wrights.open_build_menu_hint", WrightsClientConfig.BUILD_MENU));
        List<MenuSetting> right = List.of(
                new Line("air", Component.translatable("menu.wrights.set_air"), 1, HoloStyle.TEXT, Component.translatable("menu.wrights.place_hint"), null),
                number("place_x", "menu.wrights.set_air_x", "menu.wrights.place_axes", -32, 32, WrightsClientConfig.PLACE_X::get, value -> offset(0, value)),
                number("place_y", "menu.wrights.set_air_y", "menu.wrights.place_axes", -32, 32, WrightsClientConfig.PLACE_Y::get, value -> offset(1, value)),
                number("place_z", "menu.wrights.set_air_z", "menu.wrights.place_axes", -32, 32, WrightsClientConfig.PLACE_Z::get, value -> offset(2, value)),
                number("shape_air", "menu.wrights.set_shape_air", "menu.wrights.shape_air_offset_hint", 0, 32, WrightsClientConfig.SHAPE_AIR_OFFSET::get, WrightsClientConfig::setShapeAirOffset));
        Runnable reset = reset(WrightsClientConfig.DRONE_COUNT, WrightsClientConfig.DRONE_MAX, WrightsClientConfig.QUEUE_JOBS, WrightsClientConfig.PORT_PLAYER_FIRST,
                WrightsClientConfig.INSTANT_JOBS, WrightsClientConfig.BUILD_MENU, WrightsClientConfig.PLACE_X, WrightsClientConfig.PLACE_Y,
                WrightsClientConfig.PLACE_Z, WrightsClientConfig.SHAPE_AIR_OFFSET);
        return new View(left, right, () -> {
            reset.run();
            send.accept(new BlueprintPayloads.SetPace(WrightsClientConfig.INSTANT_JOBS.get()));
            send.accept(new BlueprintPayloads.SetPortOrder(WrightsClientConfig.PORT_PLAYER_FIRST.get()));
            ToolViews.crewChanged();
        });
    }

    private void instant(boolean on) {
        WrightsClientConfig.setInstantJobs(on);
        send.accept(new BlueprintPayloads.SetPace(on));
    }

    private static void offset(int axis, int value) {
        WrightsClientConfig.setPlace(axis == 0 ? value : WrightsClientConfig.PLACE_X.get(), axis == 1 ? value : WrightsClientConfig.PLACE_Y.get(),
                axis == 2 ? value : WrightsClientConfig.PLACE_Z.get());
    }

    // ------------------------------------------------------------------ rows

    private static MenuSetting note(String key, int lines) {
        return new Line("note", Component.translatable(key), lines, HoloStyle.LIGHT_CYAN, null, null);
    }

    private static MenuSetting number(String id, String label, @Nullable String tip, int min, int max, IntSupplier value, IntConsumer set) {
        return new Number(id, label, tip, min, max, value, set);
    }

    private static MenuSetting percent(String id, String label, @Nullable String tip, IntSupplier value, IntConsumer set) {
        return number(id, label, tip, 0, 100, value, set);
    }

    private static MenuSetting press(String id, String label, @Nullable String tip, Runnable run) {
        return new Buttons(new Press(id, label, tip, null, run));
    }

    private static MenuSetting flip(String id, String label, String tip, BooleanValue value) {
        return new Switch(id, label, tip, value.get(), null, () -> {
            value.set(!value.get());
            WrightsClientConfig.save();
        });
    }

    private static Runnable reset(ConfigValue<?>... values) {
        return () -> {
            for (ConfigValue<?> value : values) {
                normal(value);
            }
            WrightsClientConfig.save();
        };
    }

    private static <T> void normal(ConfigValue<T> value) {
        value.set(value.getDefault());
    }
}
