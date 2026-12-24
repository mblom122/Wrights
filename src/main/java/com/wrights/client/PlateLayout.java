package com.wrights.client;

/**
 * Where the parts of the plate on a chest's front lie, in blocks, with the plate's middle at 0, 0. Only numbers, so
 * that it can be tested without the game.
 *
 * @param width     the plate from side to side
 * @param height    the plate from top to bottom
 * @param iconX     the middle of the picture, when there is one
 * @param iconSize  how wide and high the picture is drawn; 0 for none
 * @param textX     where the text starts
 * @param textScale blocks for each pixel of the font
 */
record PlateLayout(float width, float height, float iconX, float iconSize, float textX, float textScale) {
    /** The plate of one chest, a little narrower than its front. */
    static final float SINGLE = 0.8125F;
    /** The plate of a double chest, laid across both halves. */
    static final float DOUBLE = 1.5F;
    static final float HEIGHT = 0.25F;
    static final float PAD = 0.03F;
    static final float ICON = 0.19F;
    /** The height of a line of the font, in its own pixels. */
    static final float FONT_HEIGHT = 8.0F;
    /** Text is never drawn larger than this, however short the name. */
    static final float MOST = (HEIGHT - 2.0F * PAD - 0.04F) / FONT_HEIGHT;

    /**
     * @param textWidth the name's width in pixels of the font
     * @param icon      there is a picture to the left of the name
     * @param pair      the chest is a double chest
     */
    static PlateLayout of(int textWidth, boolean icon, boolean pair) {
        float width = pair ? DOUBLE : SINGLE;
        float left = -width / 2.0F + PAD;
        float room = width - 2.0F * PAD - (icon ? ICON + PAD : 0.0F);
        float scale = Math.min(MOST, room / Math.max(1, textWidth));
        float start = left + (icon ? ICON + PAD : 0.0F);
        // The name sits in the middle of the room it has.
        float textX = start + (room - textWidth * scale) / 2.0F;
        return new PlateLayout(width, HEIGHT, left + ICON / 2.0F, icon ? ICON : 0.0F, textX, scale);
    }

    /** How wide the text is drawn. */
    float textWidth(int pixels) {
        return pixels * textScale;
    }

    /** The top of the text, so that it sits in the middle of the plate's height. */
    float textTop() {
        return FONT_HEIGHT * textScale / 2.0F;
    }
}
