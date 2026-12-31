package com.wrights.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import com.wrights.client.QuickEditLayout.Area;

/** Search the installed items, including tiers, without depending on an optional recipe viewer. */
final class GuideIndex implements MenuPage {
    private record Entry(ItemStack icon, Component name, GuideScene scene) {}
    private final List<Entry> items = new ArrayList<>();
    private final List<Entry> examples = new ArrayList<>();
    private List<Entry> shown = List.of();
    private String query = "";
    private static final String[] GROUPS = {"all", "basics", "building", "digging", "storage", "power"};
    private String group = "all";
    private boolean byItem;
    private int scroll;
    private MenuFrame frame;

    GuideIndex() {
        for (GuideScene scene : GuideScene.ALL) {
            examples.add(new Entry(GuideScene.model(scene.icon()), title(scene), scene));
        }
        for (var key : BuiltInRegistries.ITEM.keySet()) {
            if (!key.getNamespace().equals("wrights")) continue;
            ItemStack stack = GuideScene.model(key.toString());
            items.add(new Entry(stack, stack.getHoverName(), GuideScene.get(related(key.getPath()))));
        }
        items.sort(Comparator.comparing(e -> e.name().getString()));
        filter("");
    }

    static String related(String id) {
        return switch (id) {
            case "controller" -> "modes";
            case "carry_module" -> "carry";
            case "survey_module" -> "survey";
            case "silk_touch_module" -> "silk";
            case "basic_assembler" -> "parts";
            case "basic_research_lab" -> "research";
            case "wright" -> "start";
            case "crystal_grower" -> "crystal";
            case "coal_generator" -> "energy";
            case "dump_chest" -> "chests";
            case "request_chest" -> "request";
            case "beam_link" -> "beam";
            case "scout_solar_panel" -> "solar";
            case "supply_chest" -> "supply";
            case "blueprint_folder" -> "library";
            default -> "item_" + id;
        };
    }

    private static Component title(GuideScene scene) {
        return Component.translatable("guide.wrights." + scene.id() + ".title");
    }

    @Override public Component title() { return Component.translatable("guide.wrights.catalog"); }
    @Override public Component corner() { return Component.literal(Integer.toString(shown.size())); }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        var box = frame.field(new Area(24, 38, 202, 20), Component.translatable("menu.wrights.help_search"), 48);
        box.setValue(query);
        box.setResponder(this::filter);
    }

    static boolean matches(String words, String query) {
        String low = words.toLowerCase(Locale.ROOT);
        for (String term : query.toLowerCase(Locale.ROOT).strip().split("\\s+")) {
            if (!low.contains(term)) return false;
        }
        return true;
    }

    private String searchable(Entry entry) {
        if (byItem) return entry.name().getString();
        GuideScene scene = entry.scene();
        StringBuilder words = new StringBuilder(entry.name().getString());
        for (String id : List.of(scene.first(), scene.middle(), scene.last(), scene.cargo())) {
            words.append(' ').append(GuideScene.model(id).getHoverName().getString());
        }
        for (int i = 0; i < 3; i++) {
            words.append(' ').append(Component.translatable("guide.wrights." + scene.id() + ".step" + i).getString());
        }
        for (var cue : GuideSteps.frames(scene.id())) {
            words.append(' ').append(Component.translatable("guide.wrights." + cue.text()).getString());
        }
        return words.toString();
    }

    private void filter(String text) {
        query = text;
        scroll = 0;
        String needle = text.strip().toLowerCase(Locale.ROOT);
        shown = (byItem ? items : examples).stream()
                .filter(e -> byItem || group.equals("all") || group.equals(e.scene().category()))
                .filter(e -> needle.isEmpty() || matches(searchable(e), needle)).toList();
    }

    void tab(boolean items) {
        if (byItem == items) return;
        byItem = items;
        filter(query);
    }

    @Override
    public void parts(MenuParts parts) {
        parts.button("examples", new Area(234, 38, 108, 20), Component.translatable("guide.wrights.examples"), !byItem, () -> tab(false));
        parts.button("items", new Area(346, 38, 110, 20), Component.translatable("guide.wrights.items"), byItem, () -> tab(true));
        if (!byItem) {
            for (int i = 0; i < GROUPS.length; i++) {
                String category = GROUPS[i];
                parts.button("category/" + category, new Area(116 + 57 * i, 228, 54, 22),
                        Component.translatable("guide.wrights." + category), group.equals(category), () -> {
                            group = category;
                            filter(query);
                        });
            }
        }
        Area view = new Area(24, 66, 422, 154);
        if (shown.isEmpty()) {
            parts.wrapped(view, Component.translatable("menu.wrights.help_none"), 1F, HoloStyle.MUTED);
            return;
        }
        parts.scroll(view, ((shown.size() + 1) / 2) * 38, scroll, 38, next -> scroll = next);
        for (int i = 0; i < shown.size(); i++) {
            int y = 66 + i / 2 * 38 - scroll;
            if (y + 35 <= 66 || y >= 220) continue;
            int x = 24 + i % 2 * 212;
            Entry entry = shown.get(i);
            parts.add("entry/" + i, new Area(x, y, 209, 35), (d, a, hover) -> {
                d.button(x, y, a.w(), a.h(), false, hover);
                d.item(entry.icon(), x + 18, y + 17, 25);
                d.text(entry.name(), x + 36, y + (byItem ? 6 : 13), 167, 1F, HoloStyle.TEXT);
                if (byItem) d.text(title(entry.scene()), x + 36, y + 20, 167, 0.85F, HoloStyle.LIGHT_CYAN);
            }).click(() -> frame.open(byItem ? new GuideItem(entry.icon(), entry.scene()) : new GuidePage(entry.scene()))).tip(entry.name());
        }
        parts.clip(null);
    }
}
