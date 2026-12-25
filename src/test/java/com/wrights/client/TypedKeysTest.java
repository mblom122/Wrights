package com.wrights.client;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a screen does not take, JEI is asked about: its Bookmark key is A, and a letter it uses is never written. */
class TypedKeysTest {
    private static final class Page extends WrightsScaledScreen {
        private Page(boolean focused) {
            super(Component.empty());
            // A field says no to the press of a letter: it waits for the letter itself.
            EditBox box = new EditBox(null, 0, 0, 80, 16, Component.empty()) {
                @Override
                public boolean keyPressed(int key, int scanCode, int modifiers) {
                    return false;
                }
            };
            addWidget(box);
            if (focused) {
                setFocused(box);
            }
        }
    }

    @Test
    void aLetterTypedInATextFieldIsTakenByTheScreen() {
        Page page = new Page(true);
        for (int key = GLFW.GLFW_KEY_A; key <= GLFW.GLFW_KEY_Z; key++) {
            assertTrue(page.keyPressed(key, 0, 0), "The screen let go of " + (char) key);
        }
    }

    @Test
    void withNoTextFieldInUseTheKeysAreLeftForOthers() {
        assertFalse(new Page(false).keyPressed(GLFW.GLFW_KEY_A, 0, 0));
    }
}
