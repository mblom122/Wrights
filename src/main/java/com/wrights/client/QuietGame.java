package com.wrights.client;

import java.nio.file.Path;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.sounds.SoundSource;

import com.wrights.WrightsMod;

/**
 * Keeps a game that takes pictures by itself out of the way of the person at the computer: it never takes or moves
 * their mouse, makes no sound, goes on without focus, and says in its title what it is. The window is seen and closed
 * as any other. Only used by {@link DevShots}, while {@code WRIGHTS_QA} is set.
 */
final class QuietGame {
    /** What the picture is for, if whoever started the game said so. */
    private static final String LABEL = System.getenv("WRIGHTS_QA_LABEL");
    private static final int TITLE_EVERY = 10;

    private static int ticks;
    private static boolean told;

    private QuietGame() {
    }

    /** Before a world is opened, as a game without a screen takes the mouse. False when the mouse could not be made safe. */
    static boolean start(Minecraft minecraft) {
        minecraft.options.pauseOnLostFocus = false;
        minecraft.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0D);
        title(minecraft);
        minecraft.mouseHandler.releaseMouse();
        try {
            Mouse mouse = new Mouse(minecraft);
            var field = Minecraft.class.getDeclaredField("mouseHandler");
            field.setAccessible(true);
            field.set(minecraft, mouse);
            // The window's clicks and moves go to the new one from here on.
            //? if >=26.1 {
            /*mouse.setup(minecraft.getWindow());
            *///?} else {
            mouse.setup(minecraft.getWindow().getWindow());
            //?}
            return field.get(minecraft) == mouse;
        } catch (ReflectiveOperationException e) {
            WrightsMod.LOGGER.error("QA: the mouse is not safe", e);
            return false;
        }
    }

    static void tick(Minecraft minecraft) {
        if (minecraft.mouseHandler.isMouseGrabbed()) {
            minecraft.mouseHandler.releaseMouse();
            if (!told) {
                told = true;
                WrightsMod.LOGGER.error("QA: the game took the mouse");
            }
        }
        // The game writes its own title when a screen opens.
        if (ticks++ % TITLE_EVERY == 0) {
            title(minecraft);
        }
    }

    private static void title(Minecraft minecraft) {
        minecraft.getWindow().setTitle(title(minecraft.gameDirectory.toPath(), LABEL));
    }

    /** @param game the folder the game runs in. Every working copy has one called "run", so that one is named by its parent. */
    static String title(Path game, @Nullable String label) {
        Path folder = game.toAbsolutePath().normalize();
        if (folder.endsWith("run") && folder.getParent() != null && folder.getParent().getFileName() != null) {
            folder = folder.getParent();
        }
        return "Wrights test - " + folder.getFileName() + (label == null || label.isBlank() ? "" : " - " + label.trim());
    }

    /**
     * A mouse the game never takes, also when somebody clicks in the window. The pointer is only ever moved when the
     * mouse is taken or let go, so it stays where it is.
     */
    static final class Mouse extends MouseHandler {
        Mouse(Minecraft minecraft) {
            super(minecraft);
        }

        @Override
        public void grabMouse() {
        }
    }
}
