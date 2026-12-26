package com.wrights.client;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;

/**
 * A number the player can set with - and +, by dragging the bar and by typing it.
 *
 * @param shown what it says instead of the number, or null. Then it cannot be typed.
 */
record MenuNumber(String id, String labelKey, @Nullable String tipKey, int min, int max, IntSupplier value, IntConsumer set, @Nullable IntFunction<Component> shown) {
    MenuNumber(String id, String labelKey, @Nullable String tipKey, int min, int max, IntSupplier value, IntConsumer set) {
        this(id, labelKey, tipKey, min, max, value, set, null);
    }

    void put(int next) {
        int fits = Math.clamp(next, min, max);
        if (fits != value.getAsInt()) {
            set.accept(fits);
        }
    }
}
