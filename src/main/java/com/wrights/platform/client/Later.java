package com.wrights.platform.client;

import net.minecraft.client.Minecraft;

/** Work that waits until the game is done with what it is doing now. */
public final class Later {
    private Later() {}

    //? if >=26.1 {
    /*public static void run(Minecraft game, Runnable work) { game.schedule(work); }
    *///?} else {
    public static void run(Minecraft game, Runnable work) { game.tell(work); }
    //?}
}
