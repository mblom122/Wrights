package com.wrights.client;

import java.util.Map;
import java.util.WeakHashMap;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.item.WrightPartItem;

/**
 * Draws a part item (chassis or upgrade kit, rotor, Fabricator Head, Power Core) as its own drone mesh, fitted into the item's
 * block-sized box. The head stands emitter up so the icon shows the claw or emitter, not the mounting plate; its
 * claw is open and its effects hidden.
 */
public final class PartItemRenderer extends BlockEntityWithoutLevelRenderer {
    /** Largest edge of a part inside the 16-pixel item box. */
    private static final float FIT = 14.0F;
    /** Rotor rest angle, so the blades read as a cross like on the wright icon. */
    private static final float REST = 22.5F;
    /** Time in the claw work animation where it is wide open (see {@link WrightModel}). */
    private static final float CLAW_OPEN_AT = 0.7F;
    private static final String[] EFFECTS = {"laser", "sparks", "hologram", "beam"};

    /** Rest-pose bounds per mesh; meshes are replaced on resource reload, so old keys fall away. */
    private final Map<DroneMesh, float[]> bounds = new WeakHashMap<>();

    public PartItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!(stack.getItem() instanceof WrightPartItem part)) {
            return;
        }
        String kind = switch (part.slot()) {
            case CHASSIS -> part.tier() > WrightTier.SCOUT ? DroneMeshes.KIT : DroneMeshes.BODY;
            case ROTOR -> DroneMeshes.ROTOR;
            case FABRICATOR -> DroneMeshes.FABRICATOR;
            case CORE -> DroneMeshes.CORE;
        };
        DroneMesh mesh = DroneMeshes.get(part.tier(), kind);
        if (mesh == null) {
            return;
        }
        double seconds = Util.getMillis() / 1000.0;
        DroneMesh.Pose p = mesh.pose();
        rest(mesh, p, part.slot());
        float[] box = this.bounds.computeIfAbsent(mesh, m -> m.bounds(p));
        if (box == null) {
            return;
        }
        if (part.slot() == PartSlot.CORE) {
            mesh.animate(p, "pulse", seconds, 1.0F);
        }

        float size = Math.max(box[3] - box[0], Math.max(box[4] - box[1], box[5] - box[2]));
        float scale = FIT / Math.max(size, 1.0E-3F);
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        pose.translate(8.0F, 8.0F, 8.0F);
        pose.scale(scale, scale, scale);
        pose.translate(-(box[0] + box[3]) * 0.5F, -(box[1] + box[4]) * 0.5F, -(box[2] + box[5]) * 0.5F);
        DroneDraw draw = new DroneDraw(seconds);
        mesh.draw(draw, pose, p, light);
        pose.popPose();
        draw.flush(buffers);
    }

    /** A part lying still: the claw open and the effects of a head hidden, the blades of a rotor as a cross. */
    static void rest(DroneMesh mesh, DroneMesh.Pose p, PartSlot slot) {
        if (slot == PartSlot.FABRICATOR) {
            if (mesh.bone("finger_L") >= 0) {
                mesh.animate(p, "work", CLAW_OPEN_AT, 1.0F);
            }
            for (String effect : EFFECTS) {
                p.hide(mesh.bone(effect));
            }
        } else if (slot == PartSlot.ROTOR) {
            p.rotate(mesh.bone("blades"), 0.0F, REST, 0.0F);
        }
    }
}
