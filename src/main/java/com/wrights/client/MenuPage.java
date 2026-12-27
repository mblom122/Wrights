package com.wrights.client;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;

/** One page of the main menu. {@link MenuFrame} draws the window around it and hands it the mouse and the keys. */
interface MenuPage {
    /**
     * The one bright button.
     *
     * @param lock why it cannot be used now, or null
     * @param tip  what it does, or null
     */
    record Action(Component label, @Nullable Component lock, @Nullable Component tip, Runnable run) {
        Action(Component label, @Nullable Component lock, Runnable run) {
            this(label, lock, null, run);
        }
    }

    Component title();

    /** What the button at the bottom left says. */
    default Component backLabel() {
        return Component.translatable("menu.wrights.back");
    }

    /** Lists everything on the page. Called for each frame, so it always shows what is true now. */
    void parts(MenuParts parts);

    @Nullable
    default Action action() {
        return null;
    }

    /** The line beside the bright button, or null. */
    @Nullable
    default Component foot() {
        return null;
    }

    /** Shown at the top right, or null. */
    @Nullable
    default Component corner() {
        return null;
    }

    /** True when there is nothing left to show, such as a job that is over. The menu key then goes to the page before it. */
    default boolean gone() {
        return false;
    }

    /**
     * The page in a few words with spaces between, for {@link MenuPlaces} to make it again in another game. Null for one
     * that cannot be: a question, or something half written. The page before it then opens.
     */
    @Nullable
    default String place() {
        return null;
    }

    default void opened(MenuFrame frame) {
    }

    default void closed() {
    }

    default void tick() {
    }

    /** True when the page used the key; Escape and Backspace then do nothing else. */
    default boolean key(int key, int modifiers) {
        return false;
    }

    /** Enter was pressed in a text field of the page. */
    default void entered() {
    }

    /** The wheel was turned at a place on the canvas. True when the page used it. */
    default boolean wheel(double x, double y, double turned) {
        return false;
    }

    /** Items are dragged onto the page from JEI, so its list needs room beside the window. */
    default boolean besideJei() {
        return false;
    }

    /** Where an item can be dropped to be named on the page, by its place on the canvas. */
    default java.util.Map<com.wrights.client.QuickEditLayout.Area, java.util.function.Consumer<net.minecraft.world.item.ItemStack>> ghosts() {
        return java.util.Map.of();
    }

    /** The mouse was let go, at a place on the canvas. */
    default void released(double x, double y) {
    }
}
