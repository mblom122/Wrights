package com.wrights.client;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import com.wrights.client.QuickEditLayout.Area;

/** A picture and a first use for the exact item selected, followed by a related setup. */
final class GuideItem implements MenuPage {
    private final ItemStack stack;
    private final GuideScene scene;
    private final String hint;
    private MenuFrame frame;

    GuideItem(ItemStack stack, GuideScene scene) {
        this.stack = stack;
        this.scene = scene;
        String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        hint = "guide.wrights.item." + family(path);
    }

    static String family(String id) {
        if (id.matches("(rotor|core|fabricator|chassis)_mk[1-5]")) return id.substring(0, id.indexOf('_'));
        if (id.endsWith("_plating")) return "plating";
        if (id.startsWith("research_sample")) return "sample";
        if (id.endsWith("_solar_panel")) return "solar";
        if (id.endsWith("_lens")) return "lens";
        if (id.startsWith("stack_upgrade")) return "stack";
        if (id.startsWith("fortune_module")) return "fortune";
        return id;
    }

    @Override public void opened(MenuFrame frame) { this.frame = frame; }
    @Override public Component title() { return Component.translatable("guide.wrights.items"); }

    @Override
    public void parts(MenuParts parts) {
        parts.panel(new Area(24, 38, 432, 182), HoloStyle.INNER_EDGE);
        parts.add("model", new Area(30, 48, 136, 157), (d, a, hover) -> {
            d.band(98, 182, 49, 10, 47, 8, HoloStyle.CYAN);
            d.item(stack, 98, 122, hover ? 115 : 104);
        }).tip(stack.getHoverName());
        parts.text(new Area(178, 61, 264, 20), stack.getHoverName(), 1.4F, HoloStyle.TEXT);
        parts.wrapped(new Area(178, 92, 260, 86), Component.translatable(hint), 1.05F, HoloStyle.LIGHT_CYAN);
        parts.text(new Area(178, 190, 260, 14), Component.translatable("guide.wrights.related",
                Component.translatable("guide.wrights." + scene.id() + ".title")), 1F, HoloStyle.CYAN);
    }

    @Override
    public Action action() {
        return new Action(Component.translatable("guide.wrights.watch"), null, () -> frame.open(new GuidePage(scene)));
    }
}

