package com.wrights.client;

import net.minecraft.network.chat.Component;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.research.ResearchNode.Branch;

/** The button of a category over a research map: its picture and its name. */
final class BranchTab {
    /** Narrower ones have no room for the name beside the picture. */
    private static final int BESIDE = 54;
    /** Narrower ones show the picture only. */
    private static final int UNDER = 44;
    /** What one with the name under the picture needs. */
    static final int TALL = 25;

    enum Look {
        BESIDE, UNDER, PICTURE
    }

    private BranchTab() {
    }

    /** Whether a button this wide has its name under the picture, and so has to be {@link #TALL}. */
    static boolean tall(int width) {
        return width >= UNDER && width < BESIDE;
    }

    static Look look(Area at) {
        return at.w() >= BESIDE ? Look.BESIDE : at.w() >= UNDER && at.h() >= TALL ? Look.UNDER : Look.PICTURE;
    }

    /** The picture and the name, inside a button that is drawn already. */
    static void draw(HoloDraw draw, ResearchArt art, Branch branch, Area at, float picture, float scale, int color) {
        Component name = Component.translatable(branch.nameKey());
        float middle = at.y() + at.h() / 2F;
        switch (look(at)) {
            case BESIDE -> {
                // Many buttons are narrower, and leave less round the picture.
                boolean wide = at.w() >= 70;
                int side = wide ? 23 : 17;
                art.branch(draw, branch, at.x() + (wide ? 12 : 9), middle, picture);
                draw.text(name, at.x() + side, middle - 4, at.w() - side - 3, scale, color);
            }
            case UNDER -> {
                art.branch(draw, branch, at.x() + at.w() / 2F, at.y() + 8, 12);
                draw.centered(name, at.x() + at.w() / 2F, at.y() + 14, at.w() - 4, scale, color);
            }
            default -> art.branch(draw, branch, at.x() + at.w() / 2F, middle, picture);
        }
    }
}
