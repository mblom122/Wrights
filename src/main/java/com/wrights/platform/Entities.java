package com.wrights.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public final class Entities {
    private Entities() {}

    /** Sets it down there at once, without a flight that others see. */
    //? if >=26.1 {
    /*public static void put(Entity entity, double x, double y, double z, float yaw, float pitch) { entity.snapTo(x, y, z, yaw, pitch); }
    public static void put(Entity entity, double x, double y, double z) { entity.snapTo(x, y, z); }
    public static void put(Entity entity, Vec3 at) { entity.snapTo(at); }
    public static void put(Entity entity, BlockPos at, float yaw, float pitch) { entity.snapTo(at, yaw, pitch); }
    *///?} else {
    public static void put(Entity entity, double x, double y, double z, float yaw, float pitch) { entity.moveTo(x, y, z, yaw, pitch); }
    public static void put(Entity entity, double x, double y, double z) { entity.moveTo(x, y, z); }
    public static void put(Entity entity, Vec3 at) { entity.moveTo(at); }
    public static void put(Entity entity, BlockPos at, float yaw, float pitch) { entity.moveTo(at, yaw, pitch); }
    //?}
}
