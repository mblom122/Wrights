package com.wrights.platform.client;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
//? if >=26.1 {
/*import com.wrights.WrightsMod;

import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.resources.Identifier;
*///?}

/** The keyboard and the mouse. */
public final class Keys {
    private Keys() {}

    //? if >=26.1 {
    /*private static final KeyMapping.Category OURS = new KeyMapping.Category(Identifier.fromNamespaceAndPath(WrightsMod.MOD_ID, "keys"));

    public static void start(RegisterKeyMappingsEvent event) { event.registerCategory(OURS); }

    public static KeyMapping key(String name, IKeyConflictContext where, KeyModifier with, InputConstants.Key key) { return new KeyMapping(name, where, with, key, OURS); }

    public static boolean shift() { return Minecraft.getInstance().hasShiftDown(); }
    public static boolean control() { return Minecraft.getInstance().hasControlDown(); }
    public static boolean alt() { return Minecraft.getInstance().hasAltDown(); }
    public static boolean down(int key) { return InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), key); }
    public static long window() { return Minecraft.getInstance().getWindow().handle(); }

    public static boolean matches(KeyMapping mapping, int key, int scanCode) { return mapping.matches(new KeyEvent(key, scanCode, 0)); }
    public static boolean matchesMouse(KeyMapping mapping, int button) { return mapping.matchesMouse(click(0, 0, button)); }

    private static MouseButtonEvent click(double x, double y, int button) { return new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0)); }
    public static boolean click(GuiEventListener on, double x, double y, int button) { return on.mouseClicked(click(x, y, button), false); }
    public static boolean release(GuiEventListener on, double x, double y, int button) { return on.mouseReleased(click(x, y, button)); }
    public static boolean drag(GuiEventListener on, double x, double y, int button, double dragX, double dragY) { return on.mouseDragged(click(x, y, button), dragX, dragY); }
    public static boolean press(GuiEventListener on, int key, int scanCode, int modifiers) { return on.keyPressed(new KeyEvent(key, scanCode, modifiers)); }
    public static boolean type(GuiEventListener on, int letter) { return on.charTyped(new CharacterEvent(letter)); }
    *///?} else {
    public static void start(RegisterKeyMappingsEvent event) { }

    /** A key of the mod, which the player can change. */
    public static KeyMapping key(String name, IKeyConflictContext where, KeyModifier with, InputConstants.Key key) { return new KeyMapping(name, where, with, key, "key.categories.wrights"); }

    /** Held now. */
    public static boolean shift() { return Screen.hasShiftDown(); }
    public static boolean control() { return Screen.hasControlDown(); }
    public static boolean alt() { return Screen.hasAltDown(); }
    public static boolean down(int key) { return InputConstants.isKeyDown(window(), key); }
    /** The number of the game's window, for GLFW. */
    public static long window() { return Minecraft.getInstance().getWindow().getWindow(); }

    public static boolean matches(KeyMapping mapping, int key, int scanCode) { return mapping.matches(key, scanCode); }
    public static boolean matchesMouse(KeyMapping mapping, int button) { return mapping.matchesMouse(button); }

    /** Tells a part of a screen of a click, as the game does. True when it used it. The same for what follows. */
    public static boolean click(GuiEventListener on, double x, double y, int button) { return on.mouseClicked(x, y, button); }
    public static boolean release(GuiEventListener on, double x, double y, int button) { return on.mouseReleased(x, y, button); }
    public static boolean drag(GuiEventListener on, double x, double y, int button, double dragX, double dragY) { return on.mouseDragged(x, y, button, dragX, dragY); }
    public static boolean press(GuiEventListener on, int key, int scanCode, int modifiers) { return on.keyPressed(key, scanCode, modifiers); }
    public static boolean type(GuiEventListener on, int letter) { return on.charTyped((char) letter, 0); }
    //?}
}
