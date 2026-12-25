package com.wrights.client;

import org.jetbrains.annotations.Nullable;

import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.drone.PartSlot;

/**
 * Where things are on the Advanced Assembler's screen, in the window's pixels: a grid of tiles and what is chosen in it, or the
 * parts, the materials and the player's own slots. The queue, what is finished and the big button stand to the right of both. On a
 * small window the tiles, the columns of materials, the pictures and then the help give way, but never a slot.
 *
 * @param wide how much of the width between the least and the most there is, from 0 to 1
 */
record AdvancedAssemblerLayout(Area panel, float wide) {
    private static final int WIDTH = 444;
    private static final int HEIGHT = 246;
    private static final int LEAST_WIDTH = 316;
    private static final int LEAST_HEIGHT = 234;
    private static final int SLOT = 18;
    static final int RUNNING_H = 47;
    static final int WAITING_H = 37;
    /** The line on a running card that says it is for the stock. */
    static final int FOR_STOCK_H = 9;
    static final int CARD_GAP = 3;
    static final int QUEUE_HEAD = 15;
    /** Rows of materials that are seen at once. */
    static final int SUPPLY_ROWS = 5;
    private static final int TILE_H = 34;
    /** An ingredient, with two lines for its name. */
    static final int NAMED_TILE_H = 40;
    static final int LOW_TILE_H = 22;
    private static final int NAME_H = 10;
    private static final int STARTS_H = 28;
    private static final int STATUS_H = 46;
    private static final int KEEP_H = 28;
    private static final int GAP = 3;
    /** The least that the help is of use with. */
    private static final int HELP_W = 90;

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
        int h = Math.clamp(height - 4, LEAST_HEIGHT, HEIGHT);
        return new AdvancedAssemblerLayout(new Area((width - w) / 2, (height - h) / 2, w, h), (float) (w - LEAST_WIDTH) / (WIDTH - LEAST_WIDTH));
    }

    private int mix(int least, int most) {
        return least + Math.round((most - least) * wide);
    }

    /** How much lower than usual the panel is. */
    private int less() {
        return HEIGHT - panel.h;
    }

    // ------------------------------------------------------------------ on both pages

    Area tab(int index) {
        int w = mix(50, 58);
        return new Area(panel.x + mix(5, 10) + index * (w + 4), panel.y + 26, w, less() > 6 ? 15 : 17);
    }

    /** Where the pages begin, under the tabs. */
    private int top() {
        return panel.y + (less() > 6 ? 43 : 46);
    }

    private int bottom() {
        return panel.bottom() - 8;
    }

    /** The end of what stands to the left of the queue. */
    private int end() {
        return queue().x - mix(4, 8);
    }

    Area queue() {
        int w = mix(94, 108);
        return new Area(panel.right() - mix(5, 14) - w, panel.y + 24, w, 96 - less());
    }

    /** What the cards of the queue scroll in. */
    Area cards() {
        Area queue = queue();
        return new Area(queue.x + 5, queue.y + QUEUE_HEAD, queue.w - 10, queue.h - QUEUE_HEAD - 3);
    }

    Area done() {
        Area queue = queue();
        return new Area(queue.x, queue.bottom() + 4, queue.w, 53);
    }

    Area fewer() {
        Area done = done();
        return new Area(done.x, done.bottom() + 5, 27, 20);
    }

    Area more() {
        Area fewer = fewer();
        return new Area(done().right() - fewer.w, fewer.y, fewer.w, fewer.h);
    }

    Area build() {
        Area done = done();
        return new Area(done.x, fewer().bottom() + 6, done.w, 25);
    }

    // ------------------------------------------------------------------ the Build page: the tiles

    private int names() {
        return mix(24, 45);
    }

    int stepX() {
        return mix(17, 26);
    }

    int stepY() {
        return mix(23, 25);
    }

    /** The names of the columns, over the tiles. */
    Area heads() {
        return new Area(panel.x + mix(5, 10), top(), names() + BuildGrid.COLUMNS * stepX(), 8);
    }

    /** What the rows of tiles scroll in, with their names. */
    Area grid() {
        Area heads = heads();
        return new Area(heads.x, heads.bottom() + 1, heads.w, bottom() - heads.bottom() - 1);
    }

    Area cell(int column, int row, int scroll) {
        Area grid = grid();
        return new Area(grid.x + names() + column * stepX(), grid.y + row * stepY() - scroll, stepX() - 1, stepY() - 1);
    }

    /** The room for the name of a row. */
    int nameWidth() {
        return names() - 3;
    }

    // ------------------------------------------------------------------ the Build page: what is chosen

    private int middle() {
        return heads().right() + mix(4, 7);
    }

    private int middleWidth() {
        return end() - middle();
    }

    Area name() {
        return new Area(middle(), top(), middleWidth(), NAME_H);
    }

    /** @param part whether the box for what is kept stands under it */
    Area status(boolean part) {
        return new Area(middle(), bottom() - STATUS_H - (part ? KEEP_H + GAP : 0), middleWidth(), STATUS_H);
    }

    /** One of the four parts of a wright. */
    Area tile(int index) {
        return tile(index, 4, status(false).y - GAP - TILE_H, TILE_H);
    }

    private Area tile(int index, int inRow, int y, int h) {
        int w = (middleWidth() - 6) / 4;
        int all = inRow * w + (inRow - 1) * 2;
        return new Area(middle() + (middleWidth() - all) / 2 + index * (w + 2), y, w, h);
    }

    /** What the wright starts from, with the slot for it. */
    Area starts() {
        return new Area(middle(), tile(0).y - GAP - STARTS_H, middleWidth(), STARTS_H);
    }

    /** The picture of the wright. */
    Area wright() {
        return new Area(middle(), name().bottom(), middleWidth(), starts().y - 2 - name().bottom());
    }

    /** One of {@code count} ingredients. More than four stand in two rows of low tiles. */
    Area ingredient(int index, int count) {
        int y = status(true).y - GAP;
        if (count <= 4) {
            return tile(index, count, y - NAMED_TILE_H, NAMED_TILE_H);
        }
        return index < 4 ? tile(index, 4, y - 2 * LOW_TILE_H - 2, LOW_TILE_H) : tile(index - 4, Math.min(4, count - 4), y - LOW_TILE_H, LOW_TILE_H);
    }

    /** The picture of the part. */
    Area product(int count) {
        return new Area(middle(), name().bottom(), middleWidth(), ingredient(0, count).y - 2 - name().bottom());
    }

    /** How many are kept in stock. */
    Area keep() {
        return new Area(middle(), bottom() - KEEP_H, middleWidth(), KEEP_H);
    }

    Area keepMore() {
        Area keep = keep();
        return new Area(keep.right() - 16, keep.y + 3, 13, 12);
    }

    Area keepFewer() {
        Area more = keepMore();
        return new Area(more.x - mix(16, 22) - more.w, more.y, more.w, more.h);
    }

    // ------------------------------------------------------------------ the Storage page

    Area parts() {
        return new Area(panel.x + mix(5, 8), top(), mix(108, 124), 12 + SUPPLY_ROWS * SLOT + 2);
    }

    Area materials() {
        Area parts = parts();
        int x = parts.right() + 4;
        return new Area(x, parts.y, end() - x, parts.h);
    }

    /** How many materials there are in a row. */
    int columns() {
        return Math.min(9, (materials().w - 4) / SLOT);
    }

    /** Turns to the materials before or after those on screen. */
    Area turn(int side) {
        Area box = materials();
        return new Area(box.right() - (side == 0 ? 36 : 12), box.y + 1, 10, 10);
    }

    Area inventoryTitle() {
        Area first = playerSlot(0);
        return new Area(first.x - 1, first.y - 10, 9 * SLOT, 9);
    }

    /** What belongs where, or null when there is no room for it. */
    @Nullable
    Area help() {
        Area parts = parts();
        int y = parts.bottom() + 5;
        int w = playerSlot(0).x - 6 - parts.x;
        return w < HELP_W ? null : new Area(parts.x, y, w, bottom() - y);
    }

    // ------------------------------------------------------------------ slots, 16 by 16 without their frame

    private static Area slot(int x, int y, int column, int row) {
        return new Area(x + column * SLOT, y + row * SLOT, 16, 16);
    }

    /** A tier in each row, with the same order as on the Build page. */
    Area stockSlot(int slot) {
        Area parts = parts();
        PartSlot part = PartSlot.values()[slot / AdvancedAssemblerBlockEntity.TIERS];
        return slot(parts.right() - 2 - BuildGrid.PARTS.size() * SLOT + 1, parts.y + 13, BuildGrid.PARTS.indexOf(part), slot % AdvancedAssemblerBlockEntity.TIERS);
    }

    Area supplySlot(int slot) {
        Area box = materials();
        int columns = columns();
        return slot(box.x + (box.w - columns * SLOT) / 2 + 1, box.y + 13, slot % columns, slot / columns % SUPPLY_ROWS);
    }

    /** The wright to upgrade, or one of those for what is finished: the wrights over the rest. */
    Area wrightSlot(int slot) {
        if (slot == 0) {
            Area starts = starts();
            return slot(starts.right() - 21, starts.y + 6, 0, 0);
        }
        Area done = done();
        int row = (slot - AdvancedAssemblerBlockEntity.OUT) / 5;
        return slot(done.x + (done.w - 5 * SLOT) / 2 + 1, done.y + 14, (slot - AdvancedAssemblerBlockEntity.OUT) % 5, row);
    }

    /** One of the player's: three rows, and then the hotbar. */
    Area playerSlot(int slot) {
        int x = end() - Math.max(1, (materials().w - 9 * SLOT) / 2) - 9 * SLOT + 1;
        // Ends where the big button ends, when there is room.
        int y = panel.bottom() - (less() > 6 ? 77 : 82);
        return slot(x, slot < 27 ? y : y + 3, slot % 9, slot / 9);
    }
}
