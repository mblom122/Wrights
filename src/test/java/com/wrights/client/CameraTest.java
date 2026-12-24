package com.wrights.client;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The view belongs to the player. Only the test pictures set it. */
class CameraTest {
    /** The classes of the mod that call something of that name. */
    private static List<String> using(String name) throws Exception {
        Path classes = Path.of(MainMenu.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        try (Stream<Path> files = Files.walk(classes)) {
            return files.filter(file -> file.toString().endsWith(".class")).filter(file -> {
                try {
                    return new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1).contains(name);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }).map(file -> file.getFileName().toString()).toList();
        }
    }

    @Test
    void nothingInTheModChangesThePlayersView() throws Exception {
        assertFalse(using("setCameraType").isEmpty(), "the test pictures set it, so they have to be found");
        for (String name : List.of("setCameraType", "setCameraEntity", "ComputeCameraAngles")) {
            assertEquals(List.of(), using(name).stream().filter(file -> !file.startsWith("DevShot")).toList(), name);
        }
    }
}
