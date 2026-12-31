package com.wrights.platform.client;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import org.joml.Quaternionf;

/** Where the world is seen from: the player's eyes, or a camera behind them. */
public final class Eyes {
    private Eyes() {}

    private static Camera camera() { return Minecraft.getInstance().gameRenderer.getMainCamera(); }

    /** How to turn something so it faces the one who looks. */
    public static Quaternionf facing() { return new Quaternionf(camera().rotation()); }

    //? if >=26.1 {
    /*public static Vec3 at() { return camera().position(); }
    public static float pitch() { return camera().xRot(); }
    public static float yaw() { return camera().yRot(); }
    public static Entity whose() { return camera().entity(); }
    public static Vec3 forward() { return new Vec3(camera().forwardVector()); }
    public static Vec3 up() { return new Vec3(camera().upVector()); }
    public static Vec3 left() { return new Vec3(camera().leftVector()); }
    *///?} else {
    public static Vec3 at() { return camera().getPosition(); }
    public static float pitch() { return camera().getXRot(); }
    public static float yaw() { return camera().getYRot(); }
    public static Entity whose() { return camera().getEntity(); }
    public static Vec3 forward() { return new Vec3(camera().getLookVector()); }
    public static Vec3 up() { return new Vec3(camera().getUpVector()); }
    public static Vec3 left() { return new Vec3(camera().getLeftVector()); }
    //?}
}
