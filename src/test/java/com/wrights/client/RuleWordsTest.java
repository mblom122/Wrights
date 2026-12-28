package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.network.chat.Component;

import org.junit.jupiter.api.Test;

import com.wrights.TestLang;
import com.wrights.logistics.ChestRole;

/** What wrights do with a block is called a rule wherever a player reads it, and each type of rule has one name. */
class RuleWordsTest {
    /** How wide the letters of the game's font are, with the space after each. All others are 6. */
    private static final Map<Character, Integer> WIDE = Map.ofEntries(Map.entry('i', 2), Map.entry('l', 3), Map.entry('t', 4), Map.entry('f', 5), Map.entry('k', 5), Map.entry('I', 4), Map.entry(' ', 4),
            Map.entry('.', 2), Map.entry(',', 2), Map.entry(':', 2), Map.entry('!', 2), Map.entry('\'', 2), Map.entry('(', 4), Map.entry(')', 4), Map.entry('"', 4));

    private static int wide(String text) {
        return text.chars().map(letter -> WIDE.getOrDefault((char) letter, 6)).sum();
    }

    private static String said(String key, Object... with) {
        assertTrue(TestLang.has(key), key + " has no text");
        return TestLang.text(Component.translatable(key, with));
    }

    private static JsonObject texts() throws Exception {
        try (var in = new InputStreamReader(RuleWordsTest.class.getResourceAsStream("/assets/wrights/lang/en_us.json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        }
    }

    /** "Tag" is only said of the game's own item tags and block tags. */
    @Test
    void aTagIsAlwaysAnItemTagOrABlockTag() throws Exception {
        Pattern tag = Pattern.compile("\\b(un)?tag(s|ged|ging)?\\b", Pattern.CASE_INSENSITIVE);
        Pattern real = Pattern.compile("(item|block) tags?|items and tags|also swap tag cousins", Pattern.CASE_INSENSITIVE);
        List<String> wrong = new ArrayList<>();
        for (Map.Entry<String, JsonElement> text : texts().entrySet()) {
            // The button of a route that adds a group of items says "+ Tag", and so it is one.
            if (!text.getKey().equals("menu.wrights.route_add_tag") && tag.matcher(real.matcher(text.getValue().getAsString()).replaceAll("")).find()) {
                wrong.add(text.getKey() + ": " + text.getValue().getAsString());
            }
        }
        assertEquals(List.of(), wrong);
    }

    @Test
    void theOldWordsForTheTypesAreGone() throws Exception {
        Pattern old = Pattern.compile("\\broles?\\b|\\b(Dump|Request|Machine) (chests?|tags?|rules?)\\b|\\ba Machine\\b");
        List<String> wrong = new ArrayList<>();
        for (Map.Entry<String, JsonElement> text : texts().entrySet()) {
            if (old.matcher(text.getValue().getAsString()).find()) {
                wrong.add(text.getKey() + ": " + text.getValue().getAsString());
            }
        }
        assertEquals(List.of(), wrong);
    }

    @Test
    void everyTypeHasANameALineAndAnExampleThatFit() {
        for (ChestRole role : ChestRole.values()) {
            String name = said("hud.wrights.storage_role_" + role.id());
            assertEquals(name, said(role.nameKey()), "The chat has another name for it");
            // Under its picture in the row of the Storage tool there are 58, at a size of nine tenths or more.
            assertTrue(wide(name) * 0.9F <= 58F, name + " is " + wide(name));
            assertTrue(said("hud.wrights.storage_role_tip_" + role.id()).startsWith(name + ": "), "The sentence of " + name);
            assertTrue(said("menu.wrights.tag_example_" + role.id()).startsWith("Example: "));
            line("menu.wrights.tag_line_" + role.id());
            if (role != ChestRole.STORAGE) {
                assertTrue(said("hud.wrights.side_tip_" + role.id()).startsWith(name + ": "), "The sentence of " + name);
                assertTrue(said("menu.wrights.tag_side_example_" + role.id()).startsWith("Example: "));
                line("menu.wrights.tag_side_line_" + role.id());
                if (role != ChestRole.SUPPLY) {
                    assertEquals(name, said("menu.wrights.logistics_" + role.id()), "The Logistics page has another name for it");
                }
            }
        }
    }

    private static void line(String key) {
        String line = said(key);
        assertTrue(wide(line) * 0.9F <= 226F, line + " is " + wide(line) + " wide");
    }

    @Test
    void theButtonsHaveRoomForTheirWords() {
        for (String key : List.of("menu.wrights.side_add", "menu.wrights.storage_remove", "menu.wrights.storage_remove_sure", "menu.wrights.tag_change", "menu.wrights.tag_cancel")) {
            assertTrue(wide(said(key)) <= 70, said(key) + " is " + wide(said(key)));
        }
        assertTrue(wide(said("menu.wrights.tag_types_new", 8)) <= 188);
        assertTrue(wide(said("menu.wrights.tag_rules")) * 0.9F <= 150F);
        assertTrue(wide(said("menu.wrights.tag_rules_many", 8)) * 0.9F <= 150F);
        for (String key : List.of("keep", "wait_for", "leave")) {
            assertTrue(wide(said("menu.wrights.tag_" + key)) * 0.8F <= 58F, key + " is " + wide(said("menu.wrights.tag_" + key)));
        }
        assertTrue(wide(said("menu.wrights.tag_slots_request")) * 0.9F <= 184F);
        assertTrue(wide(said("menu.wrights.tag_slots_storage")) * 0.9F <= 264F);
        // Each on a button of the page of a block, with six to spare. A letter may shrink by a tenth.
        Map.of("right_away", 62, "wait_for", 50, "stack", 34, "all", 60, "picks", 52, "into_feed", 60, "into_fuel", 60, "except", 86, "kinds", 94, "wait_stack", 55)
                .forEach((key, room) -> assertTrue(wide(said("menu.wrights.tag_" + key)) * 0.9F <= room - 6, key + " is " + wide(said("menu.wrights.tag_" + key))));
        assertTrue(wide(said("menu.wrights.tag_takes")) <= 46 && wide(said("menu.wrights.tag_never")) <= 46);
        for (String key : List.of("fetch", "fetch_made")) {
            assertTrue(wide(said("menu.wrights.tag_" + key)) * 0.75F <= 58F, key + " is " + wide(said("menu.wrights.tag_" + key)));
        }
        for (String key : List.of("all_line", "remembered_one")) {
            assertTrue(wide(said("menu.wrights.tag_" + key)) * 0.9F <= 180F, key);
        }
        assertTrue(wide(said("menu.wrights.tag_remembered", 64)) * 0.9F <= 180F);
        for (String key : List.of("pick_help", "pick_help_out", "pick_help_storage", "pick_help_slot")) {
            assertTrue(wide(said("menu.wrights.tag_" + key)) * 0.9F <= 272F, key + " is " + wide(said("menu.wrights.tag_" + key)));
        }
        assertEquals("1 Keep filled (top)", said("hud.wrights.side_rule", 1, said("hud.wrights.storage_role_request"), said("hud.wrights.side_up")));
        assertFalse(said("hud.wrights.storage_explain").contains("Scroll to"), "The wheel alone moves along the hotbar");
        for (String key : List.of("hud.wrights.storage_explain", "hud.wrights.storage_hint_pick", "menu.wrights.storage_tag_tip", "help.wrights.modes.p_storage")) {
            assertTrue(said(key).toLowerCase(java.util.Locale.ROOT).contains("hold shift and scroll to a rule"), key);
        }
    }
}
