package com.wrights.logistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wrights.job.BuildJob;
import com.wrights.job.DropRoom;
import com.wrights.logistics.PortStorage.Choice;
import com.wrights.logistics.PortStorage.Place;
import com.wrights.logistics.PortStorage.Problem;

class PortStorageTest {
    private static JsonObject texts() {
        return JsonParser.parseReader(new InputStreamReader(PortStorageTest.class.getResourceAsStream("/assets/wrights/lang/en_us.json"), StandardCharsets.UTF_8)).getAsJsonObject();
    }

    @Test
    void aBoundChestDecidesOnlyWhenNothingWasPicked() {
        assertEquals(Choice.ALL, Choice.of(null, false));
        assertEquals(Choice.CHEST, Choice.of(null, true));
        for (Choice choice : Choice.values()) {
            assertEquals(choice, Choice.of(choice, true));
            assertEquals(choice, Choice.of(choice, false));
            assertEquals(choice, Choice.byId(choice.id()));
        }
        assertNull(Choice.byId(""));
    }

    /** One of four was picked before there were ticks. */
    @Test
    void whatWasPickedBeforeBecomesTheSameTicks() {
        assertEquals(Choice.ALL, Choice.byId("all"));
        assertEquals(Choice.CHEST, Choice.byId("chest"));
        assertEquals(Choice.DIGITAL, Choice.byId("digital"));
        assertEquals(Choice.NONE, Choice.byId("none"));
    }

    @Test
    void eachPlaceIsTickedOnItsOwn() {
        for (Choice choice : Choice.values()) {
            for (Place place : Place.values()) {
                for (boolean on : new boolean[] {false, true}) {
                    Choice next = choice.with(place, on);
                    for (Place each : Place.values()) {
                        assertEquals(each == place ? on : choice.has(each), next.has(each), choice + " with " + place + " " + on);
                    }
                }
            }
            assertEquals(choice.chest(), choice.has(Place.CHEST));
            assertEquals(choice.network() && choice.digital(), choice.bag(), choice.name());
        }
        assertEquals(Choice.CHEST_DIGITAL, Choice.CHEST.with(Place.DIGITAL, true));
        assertEquals(Choice.NONE, Choice.CHEST.with(Place.CHEST, false));
    }

    @Test
    void everythingThatCanBeWrongIsToldEverywhere() {
        var texts = texts();
        for (Problem problem : Problem.values()) {
            if (problem == Problem.OK) {
                continue;
            }
            int kind = DropRoom.kind(problem);
            String id = kind == BuildJob.WAIT_CHUNK ? "chunk" : BuildJob.storageWait(kind);
            assertNotNull(id, problem.name());
            for (String key : new String[] {"menu.wrights.why_", "history.wrights.stalled_", "hud.wrights.wait_", "hud.wrights.job_stalled_"}) {
                assertTrue(texts.has(key + id), key + id);
            }
            assertTrue(kind == BuildJob.WAIT_CHUNK || texts.has("menu.wrights.stalled_" + id), id);
            assertTrue(texts.has("screen.wrights.port_store_needs_" + problem.name().toLowerCase(Locale.ROOT)), problem.name());
        }
        for (Choice choice : Choice.values()) {
            assertTrue(texts.has("screen.wrights.port_store_" + choice.id()), choice.id());
        }
        for (Place place : Place.values()) {
            for (String end : new String[] {"", "_about", "_tip"}) {
                assertTrue(texts.has("screen.wrights.port_store_" + place.id() + end), place.id() + end);
            }
        }
    }
}
