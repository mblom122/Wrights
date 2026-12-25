package com.wrights.client;

import com.wrights.drone.WrightTier;
import com.wrights.menu.AdvancedAssemblerMenu;

/**
 * Where things are on the Advanced Assembler's screen. The slots in the middle have one size, so on a small window the wright
 * and the heights give way first, and then the columns beside it.
 */
record AdvancedAssemblerLayout(Area panel, int middle, Area tiers, int tierStep, int tierHeight, Area queue, Area view, int tilesY, int statusY) {
    private static final int WIDTH = 448;
    private static final int LEAST_WIDTH = 316;
    private static final int LEAST_HEIGHT = 234;
    static final int TILE_W = 47;
    static final int TILE_H = 50;
    static final int LOW_TILE_H = 32;
    static final int STATUS_H = 44;
    static final int TAB_W = 59;
    static final int TAB_H = 18;
    static final int TABS_Y = 23;
    static final int RUNNING_H = 47;
    static final int WAITING_H = 37;
    /** The line on a running card that says it is for the stock. */
    static final int FOR_STOCK_H = 9;
    static final int CARD_GAP = 3;
    static final int QUEUE_HEAD = 15;
    static final int KEEP_H = 27;
    static final int KEEP_HINT_H = 9;
    /** The row of wright slots over the picture on the Build page. */
    static final int WRIGHTS_H = 21;
    static final int STARTS_H = 10;

    record Area(int x, int y, int w, int h) {
        boolean has(double px, double py) {
            return px >= x && py >= y && px < x + w && py < y + h;
        }

        int right() {
            return x + w;
        }

        int bottom() {
            return y + h;
        }
    }

    static AdvancedAssemblerLayout of(int width, int height) {
        int w = Math.clamp(width - 4, LEAST_WIDTH, WIDTH);
        int h = Math.clamp(height - 4, LEAST_HEIGHT, AdvancedAssemblerMenu.HEIGHT);
        int x = (width - w) / 2;
        int y = (height - h) / 2;
        float wide = (float) (w - LEAST_WIDTH) / (WIDTH - LEAST_WIDTH);
        int edge = 5 + Math.round(10 * wide);
        int gap = 4 + Math.round(5 * wide);
        int end = 5 + Math.round(11 * wide);
        int sides = w - AdvancedAssemblerMenu.WIDTH - edge - 2 * gap - end;
        int left = Math.round(sides * 0.465F);
        int middle = x + edge + left + gap;
        int right = middle + AdvancedAssemblerMenu.WIDTH + gap;
        int tierHeight = Math.min(34, (h - 42 - 14) / WrightTier.APEX - 4);
        int status = y + h - 16 - STATUS_H;
        int tiles = status - 5 - TILE_H;
        int buttons = y + h - 66;
        return new AdvancedAssemblerLayout(new Area(x, y, w, h), middle, new Area(x + edge, y + 42, left, h - 56), tierHeight + 4, tierHeight,
                new Area(right, y + 26, x + w - end - right, buttons - 6 - y - 26),
                new Area(middle, y + TABS_Y + TAB_H + 4, AdvancedAssemblerMenu.WIDTH, tiles - 3 - (y + TABS_Y + TAB_H + 4)), tiles, status);
    }

    Area tier(int tier) {
        return new Area(tiers.x, tiers.y + (tier - 1) * tierStep, tiers.w, tierHeight);
    }

    Area tab(int index) {
        return new Area(middle + index * (TAB_W + 3), panel.y + TABS_Y, TAB_W, TAB_H);
    }

    Area tile(int index) {
        return new Area(middle + index * (AdvancedAssemblerMenu.WIDTH - TILE_W) / 3, tilesY, TILE_W, TILE_H);
    }

    /** One of {@code count} tiles. More than four stand in two rows of low ones, and take a little of the view. */
    Area tile(int index, int count) {
        if (count <= 4) {
            return tile(index);
        }
        Area low = tile(index % 4);
        return new Area(low.x, tilesY + TILE_H - (index < 4 ? 2 * LOW_TILE_H + 2 : LOW_TILE_H), TILE_W, LOW_TILE_H);
    }

    Area view(int tiles) {
        return tiles <= 4 ? view : new Area(view.x, view.y, view.w, view.h - (2 * LOW_TILE_H + 2 - TILE_H));
    }

    /** Under the ingredients on the Components page: how many are kept in stock. */
    Area keep(int count) {
        return new Area(middle, statusY - 3 - (keepsHint(count) ? KEEP_HINT_H : 0) - KEEP_H, AdvancedAssemblerMenu.WIDTH, KEEP_H);
    }

    /** Whether there is room for the line under that box. */
    boolean keepsHint(int count) {
        return count <= 4 && panel.h == AdvancedAssemblerMenu.HEIGHT;
    }

    private int raised(int count) {
        return KEEP_H + 3 + (keepsHint(count) ? KEEP_HINT_H : 0) - 2;
    }

    /** {@link #tile(int, int)} on the Components page, above that box. */
    Area ingredient(int index, int count) {
        Area tile = tile(index, count);
        return new Area(tile.x, tile.y - raised(count), tile.w, tile.h);
    }

    /** What is left of the view there. */
    Area product(int count) {
        Area view = view(count);
        return new Area(view.x, view.y, view.w, view.h - raised(count));
    }

    Area keepMore(int count) {
        Area keep = keep(count);
        return new Area(keep.right() - 17, keep.y + 2, 14, 13);
    }

    /** How far down the help for that box goes: under it, so that the number is seen while it is changed. */
    int keepTip(int count) {
        return keep(count).bottom() + 18;
    }

    Area keepFewer(int count) {
        Area more = keepMore(count);
        return new Area(more.x - 24 - more.w, more.y, more.w, more.h);
    }

    /** The wright to upgrade and the finished ones on the Build page. */
    Area wrights() {
        return new Area(middle, view.y, view.w, WRIGHTS_H - 1);
    }

    /** What is left of the view under them. */
    Area wright() {
        return new Area(view.x, view.y + WRIGHTS_H, view.w, view.h - WRIGHTS_H - STARTS_H);
    }

    /** The wright that it starts from, over the line that says where that is. */
    Area below() {
        return new Area(middle, view.y + WRIGHTS_H, 48, Math.min(40, view.h - WRIGHTS_H - STARTS_H));
    }

    Area starts() {
        return new Area(middle, view.bottom() - STARTS_H, view.w, STARTS_H);
    }

    Area status() {
        return new Area(middle, statusY, AdvancedAssemblerMenu.WIDTH, STATUS_H);
    }

    Area fewer() {
        return new Area(queue.x, queue.bottom() + 6, Math.min(29, queue.w / 4), 21);
    }

    Area more() {
        Area fewer = fewer();
        return new Area(queue.right() - fewer.w, fewer.y, fewer.w, fewer.h);
    }

    Area build() {
        return new Area(queue.x, fewer().bottom() + 5, queue.w, 26);
    }

    /** What the cards of the queue scroll in. */
    Area cards() {
        return new Area(queue.x + 5, queue.y + QUEUE_HEAD, queue.w - 10, queue.h - QUEUE_HEAD - 3);
    }
}
