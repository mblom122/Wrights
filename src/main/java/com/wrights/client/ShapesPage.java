package com.wrights.client;

import java.util.List;

import net.minecraft.network.chat.Component;

import com.wrights.client.QuickEditLayout.Area;

/** Every shape there is. Choosing one goes back to its settings. */
final class ShapesPage implements MenuPage {
    private static final int ACROSS = 5;

    private final Runnable done;

    ShapesPage(Runnable done) {
        this.done = done;
    }

    @Override
    public String place() {
        return "shapes";
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.tool_all_shapes");
    }

    @Override
    public void parts(MenuParts parts) {
        List<ToolView.Pick> picks = ToolViews.shapes(ShapeTweakScreen.shapeKindOrder());
        for (int i = 0; i < picks.size(); i++) {
            ToolView.Pick pick = picks.get(i);
            parts.tile("pick/" + pick.id(), new Area(24 + i % ACROSS * 87, 44 + i / ACROSS * 88, 84, 82), pick.icon(), Component.translatable(pick.labelKey()), pick.on(), () -> {
                pick.run().run();
                done.run();
            });
        }
    }
}
