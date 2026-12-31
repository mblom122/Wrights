package com.wrights.gametest;

import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTestHelper;

/** One test, as the game had it before 26.1. */
public record TestFunction(String batchName, String testName, String structureName, int maxTicks, long setupTicks, boolean required,
        Consumer<GameTestHelper> function) {
}
