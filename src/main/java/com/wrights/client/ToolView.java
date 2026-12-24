package com.wrights.client;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;

/**
 * One tool as the menu shows it. {@link ToolViews} makes it from the settings as they are now.
 *
 * @param id     its id in the Shift menu
 * @param picks  the row of forms, or empty
 * @param about  what the tool does, shown when there is no row of forms
 * @param simple the few settings on the first page, three at most
 * @param more   everything else, by category
 * @param resets puts one category back to normal
 * @param model  the hologram of what it makes, or null for a picture
 * @param size   the size in words, or null
 * @param blocks how many blocks, or -1 when that cannot be told
 * @param needs  the blocks have to be in stock
 * @param note   a line under the settings, such as where the drops go, or null
 */
record ToolView(String id, String nameKey, String icon, List<Pick> picks, @Nullable Component about, List<MenuSetting> simple,
        Map<Category, List<MenuSetting>> more, Map<Category, Runnable> resets, Supplier<QuickEditModel> model, @Nullable Component size,
        long blocks, boolean needs, @Nullable MenuSetting.Line note, String useKey, Runnable use) {
    /** One form of the tool in the row over the preview. */
    record Pick(String id, String labelKey, String icon, boolean on, @Nullable String lockedKey, Runnable run) {
    }

    enum Category {
        SIZE, TURN, WHERE, BLOCKS, DIG, ORDER, CREW;

        String key() {
            return "menu.wrights.tool_cat_" + name().toLowerCase(Locale.ROOT);
        }
    }
}
