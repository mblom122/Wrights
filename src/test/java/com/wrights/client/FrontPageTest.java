package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import org.junit.jupiter.api.Test;

import com.wrights.client.FrontPage.Job;
import com.wrights.client.FrontPage.Status;

import static org.junit.jupiter.api.Assertions.*;

class FrontPageTest {
    private final List<String> went = new ArrayList<>();
    private Status status = new Status(true, 6, 5, 84, 3, new Job(Component.literal("House"), 42, "2m"));
    private List<HoldMenu.Entry> tools = List.of(tool("build", null), tool("wrights", null), tool("dig", null));
    private int news;
    private final FrontPage page = new FrontPage(() -> status, () -> tools, () -> news, went::add);

    private static HoldMenu.Entry tool(String id, String lock) {
        List<HoldMenu.Entry> inside = id.equals("build") ? List.of(new HoldMenu.Entry("copy", "hud.wrights.hold_copy", "copy", lock, false, () -> {
        }, List.of())) : List.of();
        return new HoldMenu.Entry(id, "label." + id, "house", lock, false, () -> {
        }, inside);
    }

    private MenuParts parts() {
        MenuParts parts = new MenuParts();
        page.parts(parts);
        return parts;
    }

    private static MenuParts.Part part(MenuParts parts, String id) {
        return parts.all().stream().filter(part -> part.id().equals(id)).findFirst().orElseThrow(() -> new AssertionError("no " + id));
    }

    private static String key(Component text) {
        return text == null ? null : ((TranslatableContents) text.getContents()).getKey();
    }

    @Test
    void everythingIsInTheWindowAndNothingLiesOnAnother() {
        MenuChecks.page(parts().all());
        status = new Status(false, 0, 0, -1, 0, null);
        MenuChecks.page(parts().all());
        tools = List.of(tool("wrights", null));
        MenuChecks.page(parts().all());
    }

    @Test
    void everyButtonOpensItsPage() {
        for (String id : List.of("build", "wrights", "dig", "blueprints", "research", "hangar", "learn", "settings", "job")) {
            part(parts(), id).click().run();
        }
        assertEquals(List.of("build", "wrights", "dig", "blueprints", "research", "hangar", "learn", "settings", "wrights"), went);
    }

    @Test
    void aLockedToolSaysWhyAndCannotBeOpened() {
        tools = List.of(tool("wrights", null), tool("build", "hud.wrights.lock_mining"), tool("dig", "hud.wrights.lock_mining"));
        var dig = part(parts(), "dig");
        assertNull(dig.click());
        assertEquals("hud.wrights.lock_mining", key(dig.tip()));
        assertTrue(part(parts(), "blueprints").locked());
    }

    @Test
    void theOrderIsThatOfTheShiftMenu() {
        tools = List.of(tool("wrights", null), tool("build", null), tool("dig", "x"));
        assertTrue(part(parts(), "wrights").area().x() < part(parts(), "build").area().x());
        assertTrue(part(parts(), "build").area().x() < part(parts(), "dig").area().x());
    }

    @Test
    void aToolTheServerTurnedOffIsNotShown() {
        tools = List.of(tool("wrights", null));
        assertTrue(parts().all().stream().noneMatch(part -> part.id().equals("build") || part.id().equals("dig") || part.id().equals("blueprints")));
    }

    @Test
    void theTextTellsHowManyAreBusy() {
        assertEquals("menu.wrights.front_busy", key(FrontPage.crew(status)));
        assertArrayEquals(new Object[] {5, 6}, ((TranslatableContents) FrontPage.crew(status).getContents()).getArgs());
        assertEquals("menu.wrights.front_none", key(FrontPage.crew(new Status(true, 0, 0, -1, 0, null))));
        assertEquals("menu.wrights.front_free", key(FrontPage.crew(new Status(true, 6, 0, -1, 0, null))));
    }

    @Test
    void energyIsShownOnlyWhenThereIsAPort() {
        assertEquals("menu.wrights.front_energy", key(page.corner()));
        status = new Status(true, 0, 0, -1, 0, null);
        assertNull(page.corner());
    }

    @Test
    void theLineUnderThePlatformsExplainsTheOneUnderTheMouse() {
        assertEquals("menu.wrights.front_hint", key(FrontPage.line(status, null)));
        assertEquals("menu.wrights.front_dig", key(FrontPage.line(status, "dig")));
        assertEquals("menu.wrights.front_no_controller", key(FrontPage.line(new Status(false, 1, 0, 50, 1, null), null)));
    }

    @Test
    void theLearnButtonTellsOfNewLessons() {
        assertNull(part(parts(), "learn").tip());
        news = 1;
        assertEquals("menu.wrights.front_news_one", key(part(parts(), "learn").tip()));
        news = 3;
        assertEquals("menu.wrights.front_news", key(part(parts(), "learn").tip()));
        assertNull(part(parts(), "settings").tip());
        MenuChecks.page(parts().all());
    }
}
