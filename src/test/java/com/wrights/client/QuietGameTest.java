package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.lang.reflect.Modifier;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;

class QuietGameTest {
    @Test
    void theTitleSaysWhichCopyAndWhatFor() {
        assertEquals("Wrights test - store-out", QuietGame.title(Path.of("C:/Wrights/store-out/run"), null));
        assertEquals("Wrights test - store-out", QuietGame.title(Path.of("C:/Wrights/store-out/run/."), " "));
        assertEquals("Wrights test - store-out - Research map", QuietGame.title(Path.of("C:/Wrights/store-out/run"), "Research map "));
        assertEquals("Wrights test - qa", QuietGame.title(Path.of("C:/Wrights/qa"), null));
    }

    /** Vanilla asks the game whether its window has focus here, and takes the mouse. This one has no game to ask. */
    @Test
    void theMouseIsNeverTaken() {
        var mouse = new QuietGame.Mouse(null);
        mouse.grabMouse();
        assertFalse(mouse.isMouseGrabbed());
        mouse.releaseMouse();
        assertFalse(mouse.isMouseGrabbed());
    }

    /** The game's mouse is replaced by name. */
    @Test
    void theGamesMouseCanBeReplaced() throws ReflectiveOperationException {
        var field = Minecraft.class.getDeclaredField("mouseHandler");
        assertEquals(MouseHandler.class, field.getType());
        assertFalse(Modifier.isStatic(field.getModifiers()));
        field.setAccessible(true);
    }
}
