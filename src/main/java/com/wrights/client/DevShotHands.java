package com.wrights.client;

import com.wrights.WrightsMod;
import com.wrights.platform.client.Keys;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.inventory.ClickType;
import net.neoforged.neoforge.client.ClientHooks;
//? if >=26.1 {
/*import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
*///?}

import org.lwjgl.glfw.GLFW;

import java.util.function.Consumer;

/** What the screenshot rounds do to the game itself, in every game version. Not in the released mod. */
final class DevShotHands {
    private DevShotHands() {}

    private static Minecraft game() { return Minecraft.getInstance(); }

    //? if >=26.1 {
    /*static final Holder<MobEffect> SPEED = MobEffects.SPEED;
    static final Holder<MobEffect> HASTE = MobEffects.HASTE;

    static void resize() { game().resizeGui(); }
    static void clearToasts() { game().getToastManager().clear(); }
    static void say(Component line) { game().gui.getChat().addClientSystemMessage(line); }
    static void picture(String name, Consumer<Component> told) { Screenshot.grab(game().gameDirectory, name, game().getMainRenderTarget(), 1, told); }
    static void clickSlot(int menu, int slot, int button, ClickType how) { game().gameMode.handleContainerInput(menu, slot, button, how, game().player); }

    static void leave() {
        game().level.disconnect(Component.empty());
        game().disconnect(new TitleScreen(), false);
    }

    static void clearSky(ServerLevel level, int ticks) { level.getServer().setWeatherParameters(ticks, 0, false, false); }
    static BlockPos spawn(ServerLevel level) { return level.getRespawnData().pos(); }
    static void kill(ServerPlayer player) { player.kill(player.level()); }

    private static MouseButtonEvent mouse(double x, double y, int button) { return new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0)); }
    static boolean clickTaken(Screen screen, double x, double y, int button) { return ClientHooks.onScreenMouseClickedPre(screen, mouse(x, y, button), false); }
    static boolean releaseTaken(Screen screen, double x, double y, int button) { return ClientHooks.onScreenMouseReleasedPre(screen, mouse(x, y, button)); }
    static boolean dragTaken(Screen screen, double x, double y, int button, double byX, double byY) { return ClientHooks.onScreenMouseDragPre(screen, mouse(x, y, button), byX, byY); }
    static boolean keyTaken(Screen screen, int key) { return ClientHooks.onScreenKeyPressedPre(screen, new KeyEvent(key, 0, 0)); }
    static boolean letterTaken(Screen screen, char letter) { return ClientHooks.onScreenCharTypedPre(screen, new CharacterEvent(letter)); }

    static void windowMouse(int button, int action) {
        call(MouseHandler.class, game().mouseHandler, "onButton", new Class<?>[] {long.class, MouseButtonInfo.class, int.class}, Keys.window(), new MouseButtonInfo(button, 0), action);
    }

    private static void windowKey(int key, int action) {
        call(KeyboardHandler.class, game().keyboardHandler, "keyPress", new Class<?>[] {long.class, int.class, KeyEvent.class}, Keys.window(), action, new KeyEvent(key, 0, 0));
    }
    *///?} else {
    static final Holder<MobEffect> SPEED = MobEffects.MOVEMENT_SPEED;
    static final Holder<MobEffect> HASTE = MobEffects.DIG_SPEED;

    /** After the GUI scale is changed. */
    static void resize() { game().resizeDisplay(); }
    static void clearToasts() { game().getToasts().clear(); }
    static void say(Component line) { game().gui.getChat().addMessage(line); }
    static void picture(String name, Consumer<Component> told) { Screenshot.grab(game().gameDirectory, name, game().getMainRenderTarget(), told); }
    static void clickSlot(int menu, int slot, int button, ClickType how) { game().gameMode.handleInventoryMouseClick(menu, slot, button, how, game().player); }

    /** Out of the world, to the title screen. */
    static void leave() {
        game().level.disconnect();
        game().disconnect(new TitleScreen());
    }

    static void clearSky(ServerLevel level, int ticks) { level.setWeatherParameters(ticks, 0, false, false); }
    static BlockPos spawn(ServerLevel level) { return level.getSharedSpawnPos(); }
    static void kill(ServerPlayer player) { player.kill(); }

    /** Whether someone who listens to a screen's events took it, so that the screen does not get it. */
    static boolean clickTaken(Screen screen, double x, double y, int button) { return ClientHooks.onScreenMouseClickedPre(screen, x, y, button); }
    static boolean releaseTaken(Screen screen, double x, double y, int button) { return ClientHooks.onScreenMouseReleasedPre(screen, x, y, button); }
    static boolean dragTaken(Screen screen, double x, double y, int button, double byX, double byY) { return ClientHooks.onScreenMouseDragPre(screen, x, y, button, byX, byY); }
    static boolean keyTaken(Screen screen, int key) { return ClientHooks.onScreenKeyPressedPre(screen, key, 0, 0); }
    static boolean letterTaken(Screen screen, char letter) { return ClientHooks.onScreenCharTypedPre(screen, letter, 0); }

    /** As the window tells the game of a mouse button. */
    static void windowMouse(int button, int action) {
        call(MouseHandler.class, game().mouseHandler, "onPress", new Class<?>[] {long.class, int.class, int.class, int.class}, Keys.window(), button, action, 0);
    }

    private static void windowKey(int key, int action) { game().keyboardHandler.keyPress(Keys.window(), key, 0, action, 0); }
    //?}

    /** A key, down and up, as the window tells the game of it. */
    static void windowKey(int key) {
        windowKey(key, GLFW.GLFW_PRESS);
        windowKey(key, GLFW.GLFW_RELEASE);
    }

    static void windowScroll(double way) {
        call(MouseHandler.class, game().mouseHandler, "onScroll", new Class<?>[] {long.class, double.class, double.class}, Keys.window(), 0.0D, way);
    }

    private static <T> void call(Class<T> kind, T on, String name, Class<?>[] kinds, Object... values) {
        try {
            var method = kind.getDeclaredMethod(name, kinds);
            method.setAccessible(true);
            method.invoke(on, values);
        } catch (ReflectiveOperationException e) {
            WrightsMod.LOGGER.error("QA controls: FAULT {}", name, e);
        }
    }
}
