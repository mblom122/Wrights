package com.wrights.client;

import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import org.junit.jupiter.api.Test;

import com.wrights.client.ChestLabelBar.Hit;
import com.wrights.client.ChestLabelBar.Key;
import com.wrights.client.ChestLabelBar.Part;
import com.wrights.logistics.ChestLabel;
import com.wrights.logistics.ChestRole;
import com.wrights.network.StoragePayloads;
import com.wrights.network.StoragePayloads.LabelSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChestLabelBarTest {
    private static final GlobalPos POS = GlobalPos.of(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("minecraft:overworld")), new BlockPos(4, 70, -2));
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final int E = 69;

    private static StoragePayloads.OpenLabel label(boolean glow, ResourceLocation icon) {
        return new StoragePayloads.OpenLabel(3, POS, ChestRole.STORAGE, "Ores", glow, ChestLabel.ROLE_COLOR, Optional.ofNullable(icon), Optional.of(COAL));
    }

    @Test
    void theBarGoesAboveTheChestWhenThereIsRoomElseBelowElseNowhere() {
        // A vanilla chest in a 480 by 270 window: 176 by 166 at 152, 52.
        ChestLabelBar above = ChestLabelBar.place(152, 52, 176, 166, 270);
        assertNotNull(above);
        assertTrue(above.y() + ChestLabelBar.HEIGHT <= 52 && above.y() >= 2, "Above the chest and on the screen: " + above);
        assertEquals(152, above.x());
        assertEquals(176, above.w());
        // A tall screen that starts at the top: below it.
        ChestLabelBar below = ChestLabelBar.place(100, 4, 176, 200, 270);
        assertNotNull(below);
        assertTrue(below.y() >= 204 && below.y() + ChestLabelBar.HEIGHT <= 270);
        // No room either way, or a screen too narrow for the bar: nothing is shown.
        assertNull(ChestLabelBar.place(100, 4, 176, 262, 270));
        assertNull(ChestLabelBar.place(100, 60, 120, 100, 270));
    }

    @Test
    void thePartsLieSideBySideInsideTheBarWithoutOverlap() {
        ChestLabelBar bar = ChestLabelBar.place(152, 52, 176, 166, 270);
        assertTrue(bar.iconX() + ChestLabelBar.HEIGHT <= bar.nameX());
        assertTrue(bar.nameX() + bar.nameWidth() <= bar.sortX());
        assertTrue(bar.sortX() + ChestLabelBar.BUTTON <= bar.modeX());
        assertTrue(bar.modeX() + ChestLabelBar.BUTTON <= bar.colorX());
        assertTrue(bar.colorX() + ChestLabelBar.BUTTON <= bar.glowX());
        assertEquals(bar.x() + bar.w(), bar.glowX() + ChestLabelBar.BUTTON);
        assertTrue(bar.nameWidth() >= 80, "Room for a name: " + bar.nameWidth());
        assertTrue(bar.swatchWidth() * ChestLabelBar.SWATCHES <= bar.w(), "The colour row fits the bar");
    }

    @Test
    void eachPartIsHitWhereItIsDrawnAndNothingOutsideTheBar() {
        ChestLabelBar bar = ChestLabelBar.place(152, 52, 176, 166, 270);
        int y = bar.y() + 5;
        assertEquals(Part.ICON, bar.hit(bar.iconX() + 3, y, false).part());
        assertEquals(Part.NAME, bar.hit(bar.nameX() + 20, y, false).part());
        assertEquals(Part.SORT, bar.hit(bar.sortX() + 3, y, false).part());
        assertEquals(Part.MODE, bar.hit(bar.modeX() + 3, y, false).part());
        assertEquals(Part.COLOR, bar.hit(bar.colorX() + 3, y, false).part());
        assertEquals(Part.GLOW, bar.hit(bar.glowX() + 3, y, false).part());
        assertEquals(Hit.NONE, bar.hit(bar.x() - 1, y, false));
        assertEquals(Hit.NONE, bar.hit(bar.x() + 40, bar.y() + ChestLabelBar.HEIGHT, false), "The chest's own slots start under the bar");
        assertEquals(Hit.NONE, bar.hit(bar.x() + 40, 90, true), "The open colour row does not reach over the slots either");
    }

    @Test
    void theColourRowIsTheRoleColourThenTheSixteenDyes() {
        ChestLabelBar bar = ChestLabelBar.place(152, 52, 176, 166, 270);
        int y = bar.y() + 5;
        assertEquals(new Hit(Part.SWATCH, 0), bar.hit(bar.x() + 1, y, true));
        assertEquals(new Hit(Part.SWATCH, 16), bar.hit(bar.x() + 16 * bar.swatchWidth() + 1, y, true));
        assertEquals(ChestLabel.ROLE_COLOR, ChestLabelBar.colorOf(0));
        assertEquals(0, ChestLabelBar.colorOf(1));
        assertEquals(15, ChestLabelBar.colorOf(16));
        assertEquals(Optional.of(LabelSet.color(POS, 15)), ChestLabelBar.click(label(true, null), new Hit(Part.SWATCH, 16), null));
        assertEquals(Optional.of(LabelSet.color(POS, ChestLabel.ROLE_COLOR)), ChestLabelBar.click(label(true, null), new Hit(Part.SWATCH, 0), IRON));
    }

    @Test
    void thePictureSlotOnlyNamesTheItemOnTheCursorAndAnEmptyHandClearsAPick() {
        Hit icon = new Hit(Part.ICON, 0);
        assertEquals(Optional.of(LabelSet.icon(POS, IRON)), ChestLabelBar.click(label(true, null), icon, IRON));
        assertEquals(Optional.of(LabelSet.icon(POS, IRON)), ChestLabelBar.click(label(true, COAL), icon, IRON), "A new item replaces the pick");
        assertEquals(Optional.of(LabelSet.icon(POS, null)), ChestLabelBar.click(label(true, COAL), icon, null), "An empty hand clears it");
        assertEquals(Optional.empty(), ChestLabelBar.click(label(true, null), icon, null), "Nothing picked and nothing in hand: nothing to ask");
    }

    @Test
    void glowFlipsAndTheOtherPartsAskTheServerNothing() {
        assertEquals(Optional.of(LabelSet.glow(POS, false)), ChestLabelBar.click(label(true, null), new Hit(Part.GLOW, 0), null));
        assertEquals(Optional.of(LabelSet.glow(POS, true)), ChestLabelBar.click(label(false, null), new Hit(Part.GLOW, 0), IRON));
        assertEquals(Optional.empty(), ChestLabelBar.click(label(true, null), new Hit(Part.NAME, 0), IRON));
        assertEquals(Optional.empty(), ChestLabelBar.click(label(true, null), new Hit(Part.COLOR, 0), IRON));
        assertEquals(Optional.empty(), ChestLabelBar.click(label(true, null), Hit.NONE, IRON));
    }

    @Test
    void theSortButtonSortsAndTheOneBesideItChangesTheWay() {
        assertEquals(Optional.of(new com.wrights.network.StoragePayloads.SortAsk(POS, false)), ChestLabelBar.click(label(true, null), new Hit(Part.SORT, 0), IRON));
        assertEquals(Optional.of(new com.wrights.network.StoragePayloads.SortAsk(POS, true)), ChestLabelBar.click(label(true, null), new Hit(Part.MODE, 0), null));
    }

    @Test
    void keysAreTheChestsUnlessTheNameIsBeingTyped() {
        for (int key : new int[] {E, ChestLabelBar.ESCAPE, ChestLabelBar.ENTER, 49, 81, 340}) {
            assertEquals(Key.PASS, ChestLabelBar.key(key, false), "Key " + key + " was taken from the chest");
        }
        assertEquals(Key.TYPE, ChestLabelBar.key(E, true), "E is a letter while typing, and must not close the chest");
        assertEquals(Key.TYPE, ChestLabelBar.key(49, true), "A number key must not move a stack while typing");
        assertEquals(Key.SAVE, ChestLabelBar.key(ChestLabelBar.ENTER, true));
        assertEquals(Key.SAVE, ChestLabelBar.key(ChestLabelBar.KEYPAD_ENTER, true));
        assertEquals(Key.SAVE, ChestLabelBar.key(ChestLabelBar.ESCAPE, true), "Escape leaves the field, and only the next one closes the chest");
    }

    /** The screen of the mod's own chests, six rows high, has the bar above it in every window the game can have. */
    @Test
    void theSixRowChestOfTheModLeavesRoomForTheBar() {
        assertEquals(212, RoleChestLayout.HEIGHT);
        // The game never makes its screen less than 320 by 240.
        for (int[] window : new int[][] {{480, 270}, {384, 240}, {320, 240}, {427, 240}, {640, 360}, {320, 255}}) {
            int left = (window[0] - RoleChestLayout.WIDTH) / 2;
            int top = RoleChestLayout.top(window[1]);
            String size = window[0] + " by " + window[1];
            assertTrue(left >= 0 && left + RoleChestLayout.WIDTH <= window[0], size);
            assertTrue(top >= ChestLabelBar.ROOM && top + RoleChestLayout.HEIGHT <= window[1], size + ": the chest is at " + top);
            ChestLabelBar bar = ChestLabelBar.place(left, top, RoleChestLayout.WIDTH, RoleChestLayout.HEIGHT, window[1]);
            assertTrue(bar != null, size + ": no bar");
            assertTrue(bar.y() >= 0 && bar.y() + ChestLabelBar.HEIGHT <= top, size + ": the bar is at " + bar.y() + " and the chest at " + top);
            assertTrue(bar.nameWidth() >= 80, size + ": the name has " + bar.nameWidth());
        }
        // In a tall window it stands in the middle, as every chest does.
        assertEquals((360 - 212) / 2, RoleChestLayout.top(360));
        assertEquals(ChestLabelBar.ROOM, RoleChestLayout.top(240));
        // The rows of the picture that are left out lie between the chest's slots and the player's.
        assertEquals(com.wrights.menu.RoleChestMenu.CHEST_Y + 6 * 18 + 1, RoleChestLayout.CUT_FROM);
        assertEquals(222 - RoleChestLayout.CUT, RoleChestLayout.HEIGHT);
    }

    @Test
    void theLineByTheBarSaysWhatTheChestTakesAndEveryRoleHasAButton() {
        var any = ChestLabelBar.Takes.of(ChestRole.STORAGE, com.wrights.logistics.ChestFilter.Mode.ANY, false);
        assertEquals("menu.wrights.filter_any", any.textKey());
        assertEquals("menu.wrights.filter_button", any.buttonKey());
        assertEquals("menu.wrights.filter_remember", ChestLabelBar.Takes.of(ChestRole.STORAGE, com.wrights.logistics.ChestFilter.Mode.REMEMBER, false).textKey());
        assertEquals("menu.wrights.filter_rules", ChestLabelBar.Takes.of(ChestRole.STORAGE, com.wrights.logistics.ChestFilter.Mode.PICK, true).textKey());
        assertEquals("menu.wrights.filter_nothing", ChestLabelBar.Takes.of(ChestRole.STORAGE, com.wrights.logistics.ChestFilter.Mode.PICK, false).textKey());
        var wants = ChestLabelBar.Takes.of(ChestRole.REQUEST, com.wrights.logistics.ChestFilter.Mode.ANY, true);
        assertEquals("menu.wrights.wants_list", wants.textKey());
        assertEquals("menu.wrights.wants_button", wants.buttonKey());
        assertEquals("menu.wrights.wants_nothing", ChestLabelBar.Takes.of(ChestRole.REQUEST, com.wrights.logistics.ChestFilter.Mode.ANY, false).textKey());
        // A machine says what it is fed, and that nothing is fed yet with what to do about it.
        var feed = ChestLabelBar.Takes.of(ChestRole.MACHINE, com.wrights.logistics.ChestFilter.Mode.PICK, true);
        assertEquals("menu.wrights.feed_list", feed.textKey());
        assertEquals("menu.wrights.feed_button", feed.buttonKey());
        assertEquals("menu.wrights.feed_nothing", ChestLabelBar.Takes.of(ChestRole.MACHINE, com.wrights.logistics.ChestFilter.Mode.PICK, false).textKey());
        // A dump and a supply chest take no filter: the line says what wrights do with them, and the button opens their settings.
        for (ChestRole role : new ChestRole[] {ChestRole.DUMP, ChestRole.SUPPLY}) {
            var line = ChestLabelBar.Takes.of(role, com.wrights.logistics.ChestFilter.Mode.ANY, false);
            assertEquals("hud.wrights.storage_role_tip_" + role.id(), line.textKey());
            assertEquals("menu.wrights.filter_button", line.buttonKey());
            assertEquals("menu.wrights.settings_tip", line.tipKey());
        }
        // No role is without the button: it is the way in from the open chest.
        for (ChestRole role : ChestRole.values()) {
            for (boolean listed : new boolean[] {false, true}) {
                var line = ChestLabelBar.Takes.of(role, com.wrights.logistics.ChestFilter.Mode.PICK, listed);
                assertNotNull(line.buttonKey(), role + " has no button");
                assertNotNull(line.tipKey(), role + " has no tooltip");
            }
        }
    }

    /** The scale the game draws its screens at: the one asked for, or the biggest that leaves 320 by 240. 0 asks for the biggest. */
    private static int guiScale(int asked, int width, int height) {
        int scale = 1;
        while (scale != asked && scale < width && scale < height && width / (scale + 1) >= 320 && height / (scale + 1) >= 240) {
            scale++;
        }
        return scale;
    }

    private static int scaled(int pixels, int scale) {
        return (int) Math.ceil(pixels / (double) scale);
    }

    @Test
    void theButtonIsOnTheScreenAtEveryGuiScaleAndWindowSizeForEveryChest() {
        // Vanilla's chest of 27 and of 54 slots, and the mod's own, which is the biggest.
        int[][] chests = {{176, 168, 0}, {176, 222, 0}, {RoleChestLayout.WIDTH, RoleChestLayout.HEIGHT, 1}};
        int onLine = 0;
        int inTitle = 0;
        for (int[] window : new int[][] {{854, 480}, {1280, 720}, {1920, 1080}, {2560, 1440}}) {
            for (int asked = 0; asked <= 4; asked++) {
                int scale = guiScale(asked, window[0], window[1]);
                int width = scaled(window[0], scale);
                int height = scaled(window[1], scale);
                for (int[] chest : chests) {
                    // "Filter" and the longer "Request".
                    for (int button : new int[] {ChestLabelBar.TAKES_BUTTON, 52}) {
                        int left = (width - chest[0]) / 2;
                        int top = chest[2] == 1 ? RoleChestLayout.top(height) : (height - chest[1]) / 2;
                        String where = window[0] + " by " + window[1] + " at scale " + scale + ", chest " + chest[1] + " high at " + top;
                        ChestLabelBar bar = ChestLabelBar.place(left, top, chest[0], chest[1], height);
                        ChestLabelBar.Spot spot = ChestLabelBar.takesSpot(bar, left, top, chest[0], width, height, button);
                        assertTrue(spot.x() >= 0 && spot.x() + spot.w() <= width && spot.y() >= 0 && spot.y() + spot.h() <= height, where + ": off the screen, " + spot);
                        assertEquals(button, spot.w(), where);
                        assertTrue(spot.h() >= 11, where + ": too low to read, " + spot);
                        if (bar != null) {
                            assertTrue(spot.y() + spot.h() <= bar.y() || spot.y() >= bar.y() + ChestLabelBar.HEIGHT, where + ": on the bar, " + spot + " and " + bar);
                        }
                        if (spot.onLine()) {
                            onLine++;
                            assertTrue(spot.y() + spot.h() <= top || spot.y() >= top + chest[1], where + ": the line lies on the chest, " + spot);
                        } else {
                            inTitle++;
                            // In the chest's own title row, right of the title and over the first row of slots.
                            assertTrue(spot.y() >= top + 3 && spot.y() + spot.h() <= top + 17, where + ": not in the title row, " + spot);
                            assertTrue(spot.x() >= left + chest[0] / 2 && spot.x() + spot.w() <= left + chest[0] - 6, where + ": not at the right of the title row, " + spot);
                        }
                        assertTrue(spot.over(spot.x(), spot.y()) && spot.over(spot.x() + spot.w() - 1, spot.y() + spot.h() - 1), where);
                        assertTrue(!spot.over(spot.x() - 1, spot.y()) && !spot.over(spot.x(), spot.y() + spot.h()), where);
                    }
                }
            }
        }
        assertTrue(onLine > 0 && inTitle > 0, "Both places are used: " + onLine + " on the line, " + inTitle + " in the title row");
        // The mod's own chest in a 1920 by 1080 window at the scale the game picks itself, 480 by 270: the line has
        // no room over the bar, and the button is in the title row. Before, there was no button at all there.
        int top = RoleChestLayout.top(270);
        ChestLabelBar bar = ChestLabelBar.place(152, top, 176, RoleChestLayout.HEIGHT, 270);
        assertNotNull(bar);
        assertEquals(-1, bar.takesY(top, 270));
        assertTrue(!ChestLabelBar.takesSpot(bar, 152, top, 176, 480, 270, 36).onLine());
        // The mark of a chest that waits stands left of the button there, beside it and on the screen.
        ChestLabelBar.Spot button = ChestLabelBar.takesSpot(bar, 152, top, 176, 480, 270, 36);
        ChestLabelBar.Spot mark = ChestLabelBar.markSpot(button);
        assertTrue(mark.x() >= 152 && mark.x() + mark.w() <= button.x() && mark.y() == button.y() && mark.h() == button.h(), "The mark: " + mark + " by " + button);
        assertTrue(ChestLabelBar.markSpot(new ChestLabelBar.Spot(3, 4, 36, 12, false)).x() >= 0);
        // A screen too narrow for the bar, or with no room for it: the button is there all the same.
        ChestLabelBar.Spot narrow = ChestLabelBar.takesSpot(null, 100, 60, 120, 320, 240, 36);
        assertTrue(narrow.x() >= 100 && narrow.x() + narrow.w() <= 220 && narrow.y() >= 60 && narrow.y() + narrow.h() <= 77, "In the narrow window: " + narrow);
        ChestLabelBar.Spot cramped = ChestLabelBar.takesSpot(null, 100, 0, 176, 376, 240, 36);
        assertTrue(cramped.y() >= 0 && cramped.x() + cramped.w() <= 276, "At the top of the screen: " + cramped);
    }

    @Test
    void theLineLiesOnTheFarSideOfTheBarAndItsButtonTakesOnlyItsOwnClicks() {
        // Above a vanilla chest: the line is over the bar, on the screen, and does not touch it.
        ChestLabelBar above = ChestLabelBar.place(152, 52, 176, 166, 270);
        int y = above.takesY(52, 270);
        assertTrue(y >= 1 && y + ChestLabelBar.TAKES_HEIGHT < above.y(), "Over the bar: " + y + " and " + above);
        ChestLabelBar.Spot spot = ChestLabelBar.takesSpot(above, 152, 52, 176, 480, 270, ChestLabelBar.TAKES_BUTTON);
        assertTrue(spot.onLine() && spot.x() == above.x() && spot.y() == y, "On the line: " + spot);
        assertTrue(spot.over(above.x() + 5, y + 5));
        assertTrue(!spot.over(above.x() + ChestLabelBar.TAKES_BUTTON + 1, y + 5), "Beside the button");
        assertTrue(!spot.over(above.x() + 5, above.y() + 5), "On the bar");
        assertEquals(Part.NONE, above.hit(above.x() + 5, y + 5, false).part());
        // Under a tall screen: the line is under the bar.
        ChestLabelBar below = ChestLabelBar.place(100, 4, 176, 200, 270);
        int under = below.takesY(4, 270);
        assertTrue(under > below.y() + ChestLabelBar.HEIGHT && under + ChestLabelBar.TAKES_HEIGHT <= 270, "Under the bar: " + under);
        // No room for the line: the button moves into the chest's title row, and is clicked there.
        ChestLabelBar tight = ChestLabelBar.place(152, 24, 176, 166, 270);
        assertEquals(-1, tight.takesY(24, 270));
        ChestLabelBar.Spot inside = ChestLabelBar.takesSpot(tight, 152, 24, 176, 480, 270, ChestLabelBar.TAKES_BUTTON);
        assertTrue(!inside.onLine() && inside.y() >= 24 && inside.over(inside.x() + 3, inside.y() + 3) && !inside.over(tight.x() + 5, 2), "In the title row: " + inside);
    }

    @Test
    void anUntaggedChestSaysHowToTagItOnlyToAPlayerWhoCan() {
        assertTrue(ChestLabelBar.untaggedLine(true, true, true, false));
        assertTrue(!ChestLabelBar.untaggedLine(false, true, true, false), "Without the research");
        assertTrue(!ChestLabelBar.untaggedLine(true, false, true, false), "Without the controller");
        assertTrue(!ChestLabelBar.untaggedLine(true, true, false, false), "Not a container in the world");
        assertTrue(!ChestLabelBar.untaggedLine(true, true, true, true), "Tagged already");
    }
}
