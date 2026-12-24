package com.wrights;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsFileTest {
    @TempDir
    Path folder;

    @Test
    void anEditSinceItWasReadIsSeen() throws IOException {
        Path file = Files.writeString(folder.resolve("settings.toml"), "energyMine = 125");
        SettingsFile settings = new SettingsFile();
        settings.read(file);
        assertFalse(settings.edited());
        Files.writeString(file, "energyMine = 150");
        assertTrue(settings.edited());
        settings.read(file);
        assertFalse(settings.edited());
        Files.delete(file);
        assertTrue(settings.edited());
    }

    /** A client has the settings of its server without a file. */
    @Test
    void withoutAFileThereIsNothingToWriteTo() {
        SettingsFile settings = new SettingsFile();
        assertTrue(settings.edited());
        settings.read(null);
        assertTrue(settings.edited());
    }
}
