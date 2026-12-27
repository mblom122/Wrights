package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wrights.TestLang;

/** The names on buttons and pages, and the texts that tell the player to press them. */
class MenuNamesTest {
    /** Names that buttons and pages no longer have. Add the old one here when a name is changed. */
    private static final List<String> GONE = List.of("Look something up", "Do it again", "DO IT AGAIN", "Take off the list", "Go on", "All go on", "Go there", "Go to it",
            "Yes, stop", "Yes, delete it", "Lights off", "BUILD IT", "PLACE IT", "COPY IT", "SWAP IT", "MIRROR IT", "DIG IT", "HARVEST IT", "MOVE A BLOCK", "SET IT DOWN",
            "Order it", "Mine my pick", "Look for ore", "Home, so it is free", "Go on copying", "Copy a new one", "Take out of Favorites", "Back to normal",
            "How see-through blocks are", "Finish jobs at once", "Open where I left off", "Offer Learn again", "Use it", "Who does it", "Who does this job", "Ask me each time",
            "Use for everything", "Way to dig", "How it lies", "How to mix them", "How many of each in a row", "Where I look", "At my anchor", "Swap which blocks",
            "Do this one now", "Do it sooner", "Do it later", "Make it whole", "Build it by hand", "Take with you", "Order what is missing", "Try to send", "What do you want to do?");

    @Test
    void noTextNamesAButtonThatIsGone() throws Exception {
        JsonObject texts;
        try (var in = new InputStreamReader(getClass().getResourceAsStream("/assets/wrights/lang/en_us.json"), StandardCharsets.UTF_8)) {
            texts = JsonParser.parseReader(in).getAsJsonObject();
        }
        List<String> wrong = new ArrayList<>();
        for (String gone : GONE) {
            Pattern word = Pattern.compile("(?<![A-Za-z])" + Pattern.quote(gone) + "(?![A-Za-z])");
            texts.entrySet().stream().filter(text -> word.matcher(text.getValue().getAsString()).find()).forEach(text -> wrong.add(text.getKey() + " says " + gone));
        }
        assertEquals(List.of(), wrong);
    }

    /** "An Apex", not "a Apex". */
    @Test
    void aNameThatStartsWithAVowelHasAnBeforeIt() throws Exception {
        JsonObject texts;
        try (var in = new InputStreamReader(getClass().getResourceAsStream("/assets/wrights/lang/en_us.json"), StandardCharsets.UTF_8)) {
            texts = JsonParser.parseReader(in).getAsJsonObject();
        }
        Pattern wrong = Pattern.compile("\\b[Aa] (Apex|Advanced|Assembler|Age|Item|Energy|Overdrive|Ore)\\b");
        assertEquals(List.of(), texts.entrySet().stream().filter(text -> wrong.matcher(text.getValue().getAsString()).find()).map(java.util.Map.Entry::getKey).toList());
    }

    private static String said(String key) {
        return TestLang.text(net.minecraft.network.chat.Component.translatable(key));
    }

    /** The second click has another name than the first, or the button looks as if nothing happened. */
    @Test
    void aButtonThatAsksFirstChangesItsName() {
        assertNotEquals(said("menu.wrights.stop"), said("menu.wrights.jobs_stop_sure"));
        assertNotEquals(said("menu.wrights.stop_all"), said("menu.wrights.jobs_stop_sure"));
        assertNotEquals(said("menu.wrights.delete"), said("menu.wrights.plans_delete_sure"));
        assertNotEquals(said("menu.wrights.set_reset"), said("menu.wrights.set_reset_sure"));
    }
}
