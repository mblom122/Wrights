package com.wrights.client;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wrights.WrightsClientConfig;
import com.wrights.energy.FusionCore;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * The Fusion Core on the wearer's chest, held by straps and fed by cables from the port on the back. It is
 * in the same space as the port's own mesh. Over a chestplate the ring moves out in front of it, and the
 * straps and cables go round it while their ends stay at the port.
 */
final class FusionCoreWorn {
    static final String MESH = "fusion_core_worn";
    private static final String PULSE = "pulse";
    private static final String PREFIX = "fusion_core_worn_";
    private static final Set<String> ROUND_THE_BODY = Set.of(PREFIX + "straps", PREFIX + "cables");
    private static final String[] LIGHTS = {"halo", "sparks_a", "sparks_b", "sparks_c", "sparks_d"};
    /** How far a chestplate stands out from the body, in pixels, and a little more so they do not share a surface. */
    static final float ARMOUR = 1.05F;
    /** The body in the mesh's space: its back, its chest, its middle and the underside of the head. */
    private static final float BACK = 16.0F;
    private static final float CHEST = 20.0F;
    private static final float MIDDLE = 8.0F;
    private static final float CHIN = 24.0F;

    /** The mesh the bent copies were made from: a resource reload makes them again. */
    private static DroneMesh source;
    private static final Map<Float, DroneMesh> BENT = new HashMap<>();

    private FusionCoreWorn() {
    }

    /** Draws it at the port's place, in model pixels, for whoever wears {@code port}. */
    static void draw(ItemStack port, LivingEntity entity, PoseStack stack, MultiBufferSource buffers, int light, double seconds) {
        FusionCore.State state = FusionCore.state(port);
        if (state == FusionCore.State.NONE || !WrightsClientConfig.FUSION_CORE_WORN.get()) {
            return;
        }
        float out = WrightsClientConfig.FUSION_CORE_DISTANCE.get()
                + (armoured(entity.getItemBySlot(EquipmentSlot.CHEST)) ? ARMOUR : 0.0F);
        DroneMesh mesh = bent(DroneMeshes.gear(MESH), out);
        if (mesh == null) {
            return;
        }
        boolean lit = state == FusionCore.State.RUNNING;
        DroneMesh.Pose pose = mesh.pose();
        pose.move(mesh.bone(PREFIX + "ring"), 0.0F, 0.0F, out);
        pose.move(mesh.bone(PREFIX + "core"), 0.0F, 0.0F, out);
        if (lit) {
            mesh.animate(pose, PULSE, seconds, 1.0F);
        } else {
            for (String name : LIGHTS) {
                pose.hide(mesh.bone(PREFIX + name));
            }
        }
        DroneDraw draw = lit ? new DroneDraw(seconds) : new DroneDraw(0.0D).unlit();
        mesh.draw(draw, stack, pose, light);
        draw.flush(buffers);
    }

    /** Whether that covers the chest as a chestplate does. Wings are worn there as well. */
    private static boolean armoured(ItemStack worn) {
        //? if >=26.1 {
        /*var how = worn.get(net.minecraft.core.component.DataComponents.EQUIPPABLE);
        return how != null && how.slot() == EquipmentSlot.CHEST && !worn.has(net.minecraft.core.component.DataComponents.GLIDER);
        *///?} else {
        return worn.getItem() instanceof net.minecraft.world.item.ArmorItem;
        //?}
    }

    private static DroneMesh bent(DroneMesh mesh, float out) {
        if (mesh == null || out == 0.0F) {
            return mesh;
        }
        if (source != mesh) {
            BENT.clear();
            source = mesh;
        }
        return BENT.computeIfAbsent(out, by -> mesh.bent(ROUND_THE_BODY, point -> bend(point, by)));
    }

    /**
     * Moves a point of a strap or cable off the body: forward on the chest and out at the waist. Behind the back it
     * stays where it was, at the port. Up at the shoulders too: there it goes in under the head, and further out it
     * would cover the chin.
     */
    static void bend(Vector3f point, float out) {
        float front = smooth(BACK, CHEST, point.z) * (1.0F - smooth(CHIN - 1.6F, CHIN, point.y));
        float side = smooth(BACK, 17.0F, point.z) * (1.0F - smooth(15.0F, 17.0F, point.y)) * smooth(3.2F, 3.8F, Math.abs(point.x - MIDDLE));
        point.x += Math.signum(point.x - MIDDLE) * side * out;
        point.z += front * out;
    }

    private static float smooth(float from, float to, float value) {
        float t = Mth.clamp((value - from) / (to - from), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }
}
