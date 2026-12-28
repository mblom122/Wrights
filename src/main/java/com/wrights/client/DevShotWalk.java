package com.wrights.client;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import org.lwjgl.glfw.GLFW;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsMod;
import com.wrights.client.DevShotSteps.Step;

/**
 * A row of pictures of screens in which one thing is done before each: a click on a part, or the pointer over it. The log says which
 * picture shows what. The pointer is the game's own idea of it, so the mouse of the person at the computer stays where it is.
 * Development only, see {@link DevShots}.
 */
final class DevShotWalk {
    /** @param name what the picture after it shows */
    record Move(String name, Runnable act) {
    }

    private DevShotWalk() {
    }

    static Move move(String name, Runnable act) {
        return new Move(name, act);
    }

    static Move tap(String name, String part) {
        return new Move(name, () -> tap(part));
    }

    static Move over(String name, String part) {
        return new Move(name, () -> over(part));
    }

    /** At that GUI scale, in a window as large as players have with it. */
    static Step at(int scale, String name, int every, BiConsumer<ServerPlayer, BlockPos> setup, Runnable open, Supplier<List<Move>> moves) {
        return new Step(setup, () -> {
            Minecraft game = Minecraft.getInstance();
            WrightsClientConfig.setMenuIntroSeen(true);
            game.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            game.getToasts().clear();
            game.getWindow().setWindowed(scale == 2 ? 1280 : 1920, scale == 2 ? 720 : 1080);
            game.options.guiScale().set(scale);
            game.resizeDisplay();
            point(0, 0);
            open.run();
        }, () -> {
            List<Move> walk = moves.get();
            DevShots.burst(walk.size() + 1, every, shot -> {
                Move next = walk.get(shot - 1);
                WrightsMod.LOGGER.info("QA walk: {} shot {} is {}", name, shot, next.name());
                point(0, 0);
                next.act().run();
            });
        });
    }

    /** A click in the middle of that part, as the screen hears it. */
    static void tap(String part) {
        double[] at = find(part);
        var screen = Minecraft.getInstance().screen;
        if (at != null && screen != null) {
            screen.mouseClicked(at[0], at[1], 0);
            screen.mouseReleased(at[0], at[1], 0);
        }
    }

    static void over(String part) {
        double[] at = find(part);
        if (at != null) {
            point(at[0], at[1]);
        }
    }

    /** So many turns of the wheel at a place on the menu's canvas. Down is less than zero. */
    static void roll(double x, double y, int turns) {
        for (int i = 0; i < Math.abs(turns); i++) {
            DevShotStepsChests.roll(x, y, Integer.signum(turns));
            if (Minecraft.getInstance().screen instanceof MenuFrame frame) {
                // The page is listed anew once for each picture, and the next turn goes on from there.
                try {
                    var list = MenuFrame.class.getDeclaredMethod("list");
                    list.setAccessible(true);
                    list.invoke(frame);
                } catch (ReflectiveOperationException e) {
                    WrightsMod.LOGGER.error("QA walk: FAULT the page is not listed", e);
                }
            }
        }
    }

    static void type(String text) {
        var screen = Minecraft.getInstance().screen;
        for (char letter : text.toCharArray()) {
            if (screen != null) {
                screen.charTyped(letter, 0);
            }
        }
    }

    /** The middle of a part in the window, or null. An id that ends with a star is the first that starts so. */
    static double[] find(String id) {
        var screen = Minecraft.getInstance().screen;
        if (screen instanceof MenuFrame frame) {
            try {
                var field = MenuFrame.class.getDeclaredField("parts");
                field.setAccessible(true);
                for (MenuParts.Part part : ((MenuParts) field.get(frame)).all()) {
                    if (id.endsWith("*") ? part.id().startsWith(id.substring(0, id.length() - 1)) : part.id().equals(id)) {
                        return new double[] {frame.layout().toScreenX(part.area().x() + part.area().w() / 2.0), frame.layout().toScreenY(part.area().y() + part.area().h() / 2.0)};
                    }
                }
            } catch (ReflectiveOperationException e) {
                WrightsMod.LOGGER.error("QA walk: FAULT the page's parts", e);
            }
        } else if (screen instanceof HoloContainerScreen<?> holo) {
            var area = holo.onScreen(id);
            if (area != null) {
                return new double[] {area.x() + area.w() / 2.0, area.y() + area.h() / 2.0};
            }
        }
        WrightsMod.LOGGER.error("QA walk: FAULT no part {} in {}", id, screen);
        return null;
    }

    /** The game thinks the pointer is there, counted as its screens count. */
    static void point(double x, double y) {
        var window = Minecraft.getInstance().getWindow();
        try {
            for (String name : new String[] {"xpos", "ypos"}) {
                var field = MouseHandler.class.getDeclaredField(name);
                field.setAccessible(true);
                field.setDouble(Minecraft.getInstance().mouseHandler, name.equals("xpos") ? x * window.getScreenWidth() / window.getGuiScaledWidth()
                        : y * window.getScreenHeight() / window.getGuiScaledHeight());
            }
        } catch (ReflectiveOperationException e) {
            WrightsMod.LOGGER.error("QA walk: FAULT no pointer", e);
        }
    }

    /** The left button goes down or up where the pointer is, and other mods hear it too. */
    static void button(boolean down) {
        DevShotStepsControls.mouse("onPress", new Class<?>[] {long.class, int.class, int.class, int.class}, Minecraft.getInstance().getWindow().getWindow(), 0,
                down ? GLFW.GLFW_PRESS : GLFW.GLFW_RELEASE, 0);
    }
}
