package com.wrights.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.WrightsClientConfig;
import com.wrights.blueprint.ShapeSupply;
import com.wrights.client.SettingsViews.Category;
import com.wrights.network.BlueprintPayloads;

import static com.wrights.client.ToolPageTest.part;
import static com.wrights.client.ToolPageTest.parts;
import static org.junit.jupiter.api.Assertions.*;

class SettingsPageTest {
    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private int screens;
    private boolean creative;
    private long now = 100000;

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
    }

    private SettingsPage page(Category category) {
        return new SettingsPage(new SettingsViews(sent::add, () -> creative, screen -> screens++), () -> now, category);
    }

    private static void click(MenuPage page, String id) {
        MenuParts.Part part = part(parts(page), id);
        assertNotNull(part.click(), id + " can be clicked");
        part.click().run();
    }

    @Test
    void everyCategoryFitsTheWindow() {
        for (Category category : Category.values()) {
            SettingsPage page = page(category);
            MenuChecks.page(parts(page).all());
            if (category == Category.LOOK) {
                click(page, "all");
                MenuChecks.page(parts(page).all());
            }
        }
    }

    @Test
    void everyOldOptionIsHere() {
        Set<String> ids = new HashSet<>();
        for (Category category : Category.values()) {
            SettingsPage page = page(category);
            parts(page).all().forEach(part -> ids.add(part.id()));
            if (category == Category.LOOK) {
                click(page, "all");
                parts(page).all().forEach(part -> ids.add(part.id()));
            }
        }
        for (String id : List.of("wall/0", "wall_clear/bar", "wall_clear/value", "edge/0", "edge_strength/bar", "queue/0", "place/0", "ghosts/bar", "corners", "instant", "crew/less",
                "crew/more", "crew_all", "queue", "port_order/0", "port_order/1", "build_menu", "place_x/value", "place_y/value", "place_z/value", "shape_air/value",
                "source/0/later", "source/0/out", "done/less", "done/more", "move_messages", "move_modes", "key_hints", "menu_return", "intro", "port_panel", "port_corner/0", "port_corner/3")) {
            assertTrue(ids.contains(id), id);
        }
    }

    @Test
    void oneColourSetsWallsEdgesAndPlacing() {
        int waiting = WrightsClientConfig.queueEdgeRgb();
        click(page(Category.LOOK), "color/2");
        int color = WrightsClientConfig.COLORS[2];
        assertEquals(List.of(color, color, color, waiting),
                List.of(WrightsClientConfig.wallRgb(), WrightsClientConfig.edgeRgb(), WrightsClientConfig.placeEdgeRgb(), WrightsClientConfig.queueEdgeRgb()));
    }

    @Test
    void backToNormalAsksFirstAndLeavesOtherCategoriesAlone() {
        WrightsClientConfig.setWallRgb(WrightsClientConfig.COLORS[3]);
        WrightsClientConfig.setQueueJobs(false);
        SettingsPage page = page(Category.LOOK);
        click(page, "reset");
        assertEquals(WrightsClientConfig.COLORS[3], WrightsClientConfig.wallRgb());
        now += SettingsPage.SURE;
        click(page, "reset");
        assertEquals(WrightsClientConfig.COLORS[3], WrightsClientConfig.wallRgb(), "the first click is forgotten");
        click(page, "reset");
        assertEquals(0xF0C420, WrightsClientConfig.wallRgb());
        assertFalse(WrightsClientConfig.QUEUE_JOBS.get());
    }

    @Test
    void anotherCategoryForgetsTheFirstClick() {
        WrightsClientConfig.setQueueJobs(false);
        SettingsPage page = page(Category.LOOK);
        click(page, "reset");
        click(page, "category/BUILDING");
        click(page, "reset");
        assertFalse(WrightsClientConfig.QUEUE_JOBS.get());
    }

    @Test
    void theServerHearsAboutPaceAndPortOrder() {
        SettingsPage page = page(Category.BUILDING);
        assertTrue(part(parts(page), "instant").locked(), "only in creative");
        creative = true;
        click(page, "instant");
        click(page, "port_order/1");
        assertEquals(List.of(new BlueprintPayloads.SetPace(true), new BlueprintPayloads.SetPortOrder(false)), sent);
        sent.clear();
        click(page, "reset");
        click(page, "reset");
        assertEquals(List.of(new BlueprintPayloads.SetPace(false), new BlueprintPayloads.SetPortOrder(true)), sent);
    }

    @Test
    void blockSourcesMoveLeaveAndComeBack() {
        SettingsPage page = page(Category.SUPPLY);
        List<Integer> old = WrightsClientConfig.shapeSupplyOrder();
        click(page, "source/0/later");
        assertEquals(old.get(0), WrightsClientConfig.shapeSupplyOrder().get(1));
        int gone = WrightsClientConfig.shapeSupplyOrder().get(0);
        click(page, "source/0/out");
        assertFalse(WrightsClientConfig.shapeSupplyOrder().contains(gone));
        click(page, "source_add/" + gone);
        assertEquals(gone, WrightsClientConfig.shapeSupplyOrder().getLast());
        while (WrightsClientConfig.shapeSupplyOrder().size() > 1) {
            click(page, "source/0/out");
        }
        assertTrue(part(parts(page), "source/0/out").locked(), "one always stays");
        assertEquals(old.size() - 1, ShapeSupply.missing(WrightsClientConfig.shapeSupplyOrder()).size());
        MenuChecks.page(parts(page).all());
    }

    @Test
    void placesAreMovedOnTheirOwnScreens() {
        click(page(Category.MESSAGES), "move_messages");
        click(page(Category.SCREEN), "move_modes");
        assertEquals(2, screens);
    }

    @Test
    void theFirstTimeCardComesBack() {
        WrightsClientConfig.setMenuIntroSeen(true);
        click(page(Category.SCREEN), "intro");
        assertFalse(WrightsClientConfig.menuIntroSeen());
    }
}
