package com.wrights.platform;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

public final class Game {
    private Game() {}

    /** Whether this is a player's game or a dedicated server. */
    //? if >=26.1 {
    /*public static Dist dist() { return FMLEnvironment.getDist(); }
    *///?} else {
    public static Dist dist() { return FMLEnvironment.dist; }
    //?}
}
