package com.wrights.compat.jei;

import com.wrights.client.JeiPreview;

import mezz.jei.api.gui.handlers.IGuiProperties;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;

final class WrightsJeiScreens {
    private WrightsJeiScreens() {
    }

    static IGuiProperties area(Screen screen) {
        if (!(screen instanceof JeiPreview preview)) {
            return null;
        }
        // Match JEI's GuiProperties.create: refuse unsized screens. A live Area that
        // reports 0×0 gets cached as invalid; later areEqual() sees the now-valid live
        // width/height and skips revalidation, so JEI stays hidden for the whole open.
        if (screen.width <= 0 || screen.height <= 0
                || preview.jeiWidth() <= 0 || preview.jeiHeight() <= 0) {
            return null;
        }
        return Area.snapshot(screen.getClass(), preview);
    }

    /**
     * Snapshot of hangar/menu bounds JEI should leave free. Values are frozen at creation
     * so JEI's equality/cache cannot latch onto pre-init 0×0 dimensions. When
     * the page is shrunk, visual bounds are smaller than leftPos/imageWidth;
     * without that adjustment JEI hides the list.
     */
    private record Area(
            Class<? extends Screen> screenClass,
            int guiLeft,
            int guiTop,
            int guiXSize,
            int guiYSize,
            int screenWidth,
            int screenHeight
    ) implements IGuiProperties {
        static Area snapshot(Class<? extends Screen> screenClass, JeiPreview preview) {
            Rect2i shown = preview.jeiOnWindow(preview.jeiLeft(), preview.jeiTop(), preview.jeiWidth(), preview.jeiHeight());
            return new Area(screenClass, shown.getX(), shown.getY(), shown.getWidth(), shown.getHeight(),
                    preview.jeiScreenWidth(), preview.jeiScreenHeight());
        }
    }
}
