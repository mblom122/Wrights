package com.wrights.client;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import org.jetbrains.annotations.Nullable;

/** A number the player can set with - and +, by dragging the bar and by typing it. */
record MenuNumber(String id, String labelKey, @Nullable String tipKey, int min, int max, IntSupplier value, IntConsumer set) {
    void put(int next) {
        int fits = Math.clamp(next, min, max);
        if (fits != value.getAsInt()) {
            set.accept(fits);
        }
    }
}
