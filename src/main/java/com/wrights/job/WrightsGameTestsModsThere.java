package com.wrights.job;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.stream.Stream;

/** Tests of another mod pass when it is not loaded, so a file for the wrong loader would go unseen without this. */
@GameTestHolder("wrights")
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsModsThere {
    private WrightsGameTestsModsThere() {
    }

    @GameTest(template = "test_empty")
    public static void theModsOfThisProfileAreLoaded(GameTestHelper helper) {
        List<String> gone = Stream.of(System.getProperty("wrights.expectedMods", "").split(",")).filter(id -> !id.isEmpty() && !ModList.get().isLoaded(id)).toList();
        helper.assertTrue(gone.isEmpty(), "Not loaded: " + gone);
        helper.succeed();
    }
}
