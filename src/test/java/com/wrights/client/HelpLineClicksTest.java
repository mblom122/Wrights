package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Every line on the screen that names a click, with the method that takes that click. A new line without one fails, and
 * so does one whose method is gone. That the method does what the line says is for the tests of each tool.
 */
class HelpLineClicksTest {
    private static final Map<String, String> TAKES = new LinkedHashMap<>();

    private static void takes(String handlers, String... keys) {
        for (String key : keys) {
            TAKES.put("hud.wrights." + key, handlers);
        }
    }

    static {
        takes("WrightsClientState.onCaptureClick", "capture", "capture_second", "box_idle", "box_sub", "move_aim", "move_sub", "shape_open");
        takes("WrightsClientState.onCaptureClick ToolClicks.letGo", "capture_undo", "copy_it", "box_set", "move_drop");
        takes("WrightsInput.useBuildClick ToolClicks.letGo", "copy_place", "copy_place_pinned");
        takes("WrightsInput.useBuildClick", "build_inventory", "build_chest", "bind_explain");
        takes("WrightsInput.openToolMenu", "pick_blueprint", "manage_explain", "info_explain", "keys_options");
        takes("WrightsInput.onSaveKey WrightsInput.pickKey", "copy_turn_save");
        takes("WrightsInput.onPickBlock WrightsInput.materialKey", "shape_pick_material");
        takes("WrightsInput.pickKey", "keys_pick");
        takes("WrightsInput.openAimedJob WrightsInput.openToolMenu", "jobs_explain");
        takes("WrightsInput.onBlock", "link_explain", "link_beam");
        takes("PersonalWrightportItem.use Wrightports.wear", "port_wear", "port_swap");
        takes("PersonalWrightportItem.use PersonalHangars.open", "port_open");
        takes("CarryTool.click", "carry_explain", "carry_drop_explain");
        takes("MineTool.click", "mine_bind_aim", "mine_ores_scan");
        takes("WrightsClientState.finishPortChest", "port_chest");
        takes("WrightsClientState.finishPortChest RouteAim.click", "route_aim_from", "route_aim_to", "route_aim_add", "route_aim_drop", "route_aim_side_only", "route_aim_side_more",
                "route_aim_side_less");
        takes("ToolClicks.letGo RouteAim.back", "route_aim_done");
        takes("WrightsInput.setShapeWorldAnchor", "need_shape_anchor");
        takes("WrightsInput.useMirrorClick", "need_mirror_anchor");
        takes("WrightsInput.onHoldMenuClick WrightsInput.openSettings", "keys_shift_use");
        takes("ToolClicks.letGo", "keys_attack");
        takes("HarvestZone.back", "back_corner", "back_corner_one", "back_corner_two");
        takes("StorageTool.use", "storage_explain", "storage_hint_tag", "storage_hint_tag_machine", "storage_hint_open", "storage_hint_pick",
                "storage_hint_change", "storage_hint_settings", "side_hint_new", "side_hint_more");
        takes("StorageTool.click StorageTool.back", "side_hint_less", "storage_hint_remove", "storage_remove_warn");
        takes("StorageTool.shiftAim StorageTool.openSettings", "storage_filter_hint", "storage_key_settings");
        takes("WrightsInput.onHoldMenuClick", "hold_key_right_click", "hold_key_left_click");
        for (ToolClicks.Back back : ToolClicks.Back.values()) {
            TAKES.put(back.key(), "ToolClicks.letGo");
        }
        for (ToolClicks.Use use : ToolClicks.Use.values()) {
            TAKES.put(use.key(), switch (use) {
                case DIG, SCAN, MINE, HARVEST, LOOK -> "MineTool.click";
                case CORNER_ONE, CORNER_TWO, CONFIRM_AREA, SAVE_AREA -> "HarvestZone.click";
                case MIRROR, PLACE, PICK_BLUEPRINT -> "WrightsInput.useMirrorClick";
                case SWAP -> "WrightsInput.useExchangeClick";
                case HOLD_SPOT -> "WrightsInput.useShapeClick";
                case SET_SPOT -> "WrightsInput.setShapeWorldAnchor";
                case BUILD -> "WrightsInput.useShapeClick WrightsInput.usePlaceClick";
                case START, STOP -> "WrightsInput.usePlaceClick MineTool.click";
            });
        }
    }

    @Test
    void everyLineThatNamesAClickHasOneThatTakesIt() throws Exception {
        JsonObject texts;
        try (var in = new InputStreamReader(getClass().getResourceAsStream("/assets/wrights/lang/en_us.json"), StandardCharsets.UTF_8)) {
            texts = JsonParser.parseReader(in).getAsJsonObject();
        }
        String code = code();
        assertTrue(code.contains((char) 0 + "" + (char) "hud.wrights.capture_second".length() + "hud.wrights.capture_second"), "The code was not read");
        var bare = new TreeSet<String>();
        for (String key : texts.keySet()) {
            boolean names = texts.get(key).getAsString().toLowerCase(java.util.Locale.ROOT).contains("click");
            // A text no code asks for is never on the screen.
            if (key.startsWith("hud.wrights.") && names && !TAKES.containsKey(key) && code.contains((char) 0 + "" + (char) key.length() + key)) {
                bare.add(key);
            }
        }
        assertEquals(new TreeSet<>(), bare, "These lines name a click that nothing is known to take");
    }

    /** What a right-click and a left-click do stand under each other, and each line fits on a small screen. */
    @Test
    void theToolsWithCornersHaveALineForEachButton() {
        for (String key : java.util.List.of("copy_it", "copy_place", "copy_place_pinned", "box_set", "box_sub", "move_drop")) {
            String[] rows = com.wrights.TestLang.text(net.minecraft.network.chat.Component.translatable("hud.wrights." + key)).split("\n");
            assertEquals(2, rows.length, key);
            assertTrue(rows[0].startsWith("Right-click") && rows[1].startsWith("Left-click"), key);
            // 300 wide at GUI scale 4, and no letter is wider than 6.
            assertTrue(Arrays.stream(rows).allMatch(row -> row.length() <= 50), key);
        }
        assertEquals("hud.wrights.back_corner_two", ToolClicks.cornerKey(3));
        assertEquals("hud.wrights.back_corner_one", ToolClicks.cornerKey(2));
        assertEquals("hud.wrights.back_corner", ToolClicks.cornerKey(1));
        String both = com.wrights.TestLang.text(ToolClicks.lines(net.minecraft.network.chat.Component.translatable(ToolClicks.Use.CONFIRM_AREA.key()),
                net.minecraft.network.chat.Component.translatable(ToolClicks.cornerKey(3))));
        assertEquals("Right-click again: confirm the area\nLeft-click: pick corner 2 again", both);
    }

    /** The class of that name, on the screen's side or among the items and ports. */
    private static Class<?> owner(String name) throws ClassNotFoundException {
        for (String part : java.util.List.of("client", "item", "drone")) {
            try {
                return Class.forName("com.wrights." + part + "." + name, false, HelpLineClicksTest.class.getClassLoader());
            } catch (ClassNotFoundException e) {
                // It may be in the next one.
            }
        }
        throw new ClassNotFoundException(name);
    }

    @Test
    void whatTakesEachClickIsThere() throws Exception {
        for (var line : TAKES.entrySet()) {
            for (String handler : line.getValue().split(" ")) {
                String[] at = handler.split("\\.");
                Class<?> owner = owner(at[0]);
                assertTrue(Arrays.stream(owner.getDeclaredMethods()).anyMatch(method -> method.getName().equals(at[1])), line.getKey() + " needs " + handler);
            }
        }
    }

    @Test
    void theToolMenuSaysWhyNothingOpens() {
        for (String key : java.util.List.of("hud.wrights.hold_no_settings", "hud.wrights.hold_no_blueprint")) {
            assertTrue(com.wrights.TestLang.has(key), key);
        }
    }

    /** All the compiled classes. Each text in them has its length in front of it. */
    private static String code() throws Exception {
        Path classes = Path.of(MainMenu.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        try (var files = Files.walk(classes)) {
            return files.filter(file -> file.toString().endsWith(".class")).map(file -> {
                try {
                    return Files.readString(file, StandardCharsets.ISO_8859_1);
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }).collect(Collectors.joining());
        }
    }
}
