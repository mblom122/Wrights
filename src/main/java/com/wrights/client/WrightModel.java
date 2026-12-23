package com.wrights.client;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.drone.Loadout;
import com.wrights.drone.WrightTier;

/**
 * A wright built from its fitted parts, from the meshes in {@link DroneMeshes}: the chassis, a rotor on each of
 * the four pods, the Power Core in the well on top, and the Fabricator Head under the belly, holding its cargo.
 * The mount points match art/tools/assemble_tier.py with the Apex chassis mounts. Draws in the chassis' own 0..16
 * model space at the pose origin, so the entity and the item icon share it.
 */
public final class WrightModel {
    /** Rotor pod centres (x, z) in chassis pixels. */
    private static final float[][] PODS = {{2.5F, 4.6F}, {13.5F, 4.6F}, {2.5F, 11.4F}, {13.5F, 11.4F}};
    /** Pod top, where a rotor's flange (its model y 3.5) sits. */
    private static final float PLATE_TOP = 7.0F;
    private static final float ROTOR_BASE = 3.5F;
    private static final float ROTOR_SCALE = 0.34F;
    /** Belly mount, where a Fabricator Head's base (its model y 0) is fixed, emitter down. */
    private static final float BELLY = 5.5F;
    private static final float FABRICATOR_SCALE = 0.3F;
    /** Floor of the core well, where a Power Core's base (its model y 0) stands. */
    private static final float TOP_PLATE = 7.33F;
    private static final float CORE_SCALE = 0.36F;
    /** Lowest point of the hull (the claw tips) in chassis pixels; callers stand the wright on this. */
    public static final float BOTTOM = 3.1F;

    /** Time in the Scout and Ranger work animation where the claw is wide open. */
    private static final float CLAW_OPEN_AT = 0.7F;
    /** Fabricator groups shown only while the head holds a block: Vector laser, Tempest hologram, Apex beam. */
    private static final String[] EFFECTS = {"laser", "sparks", "hologram", "beam"};
    /** Degrees a second the cargo turns inside a laser, hologram or beam. */
    private static final float CARGO_TURN = 60.0F;

    /**
     * Where a Fabricator Head holds its cargo, in head pixels before the head is turned under the belly.
     *
     * @param height centre of the block along the head's axis
     * @param size block edge
     * @param close how far a claw closes from wide open toward its rest pose to touch a block of this size
     * @param turn whether the block slowly turns (held by a beam rather than a claw)
     */
    private record Grip(float height, float size, float close, boolean turn) {
    }

    /** Scout to Apex. */
    private static final Grip[] GRIPS = {
            new Grip(6.5F, 3.0F, 0.6F, false),
            new Grip(6.5F, 3.0F, 0.45F, false),
            new Grip(10.0F, 3.0F, 0.0F, true),
            new Grip(12.0F, 5.0F, 0.0F, true),
            new Grip(13.0F, 5.0F, 0.0F, true),
    };

    /**
     * What moves on one draw of a wright.
     *
     * @param seconds clock for animations and animated textures
     * @param spin rotor angle in degrees; alternate rotors turn the other way
     * @param grip 0 with the fabricator open and idle, 1 with it closed on its cargo
     * @param cargo the block held by the fabricator, or empty
     */
    public record State(double seconds, float spin, float grip, ItemStack cargo, @Nullable Level level, int seed) {
        /** An idle wright with its rotors at {@code spin}, for icons and previews. */
        public static State idle(float spin) {
            return new State(Util.getMillis() / 1000.0, spin, 0.0F, ItemStack.EMPTY, null, 0);
        }
    }

    private WrightModel() {
    }

    public static void render(PoseStack pose, MultiBufferSource buffers, Loadout parts, State state, int light) {
        draw(new DroneDraw(state.seconds()), pose, buffers, parts, state, light);
    }

    /** The wright as a glowing hologram in {@code argb}, as the Research Lab projects it. Its cargo is not drawn. */
    public static void renderHologram(PoseStack pose, MultiBufferSource buffers, Loadout parts, State state, int argb) {
        draw(DroneDraw.hologram(state.seconds(), argb), pose, buffers, parts,
                new State(state.seconds(), state.spin(), state.grip(), ItemStack.EMPTY, state.level(), state.seed()), PartModels.FULL_BRIGHT);
    }

    private static void draw(DroneDraw draw, PoseStack pose, MultiBufferSource buffers, Loadout parts, State state, int light) {
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);

        DroneMesh body = DroneMeshes.get(Math.max(WrightTier.SCOUT, parts.topTier()), DroneMeshes.BODY);
        if (body != null) {
            body.draw(draw, pose, body.pose(), light);
        }

        DroneMesh core = parts.has(com.wrights.drone.PartSlot.CORE) ? DroneMeshes.get(parts.core(), DroneMeshes.CORE) : null;
        if (core != null) {
            pose.pushPose();
            pose.translate(8.0F, TOP_PLATE, 8.0F);
            pose.scale(CORE_SCALE, CORE_SCALE, CORE_SCALE);
            pose.translate(-8.0F, 0.0F, -8.0F);
            DroneMesh.Pose p = core.pose();
            core.animate(p, "pulse", state.seconds(), 1.0F);
            core.draw(draw, pose, p, light);
            pose.popPose();
        }

        DroneMesh rotor = parts.has(com.wrights.drone.PartSlot.ROTOR) ? DroneMeshes.get(parts.rotor(), DroneMeshes.ROTOR) : null;
        if (rotor != null) {
            int blades = rotor.bone("blades");
            // Only the rotors that are on: a wright is put together one rotor at a time.
            for (int i = 0; i < Math.min(PODS.length, parts.rotors()); i++) {
                pose.pushPose();
                pose.translate(PODS[i][0], PLATE_TOP, PODS[i][1]);
                pose.scale(ROTOR_SCALE, ROTOR_SCALE, ROTOR_SCALE);
                pose.translate(-8.0F, -ROTOR_BASE, -8.0F);
                DroneMesh.Pose p = rotor.pose();
                p.rotate(blades, 0.0F, i == 0 || i == 3 ? state.spin() : -state.spin(), 0.0F);
                rotor.draw(draw, pose, p, light);
                pose.popPose();
            }
        }

        if (parts.has(com.wrights.drone.PartSlot.FABRICATOR)) {
            fabricator(draw, pose, buffers, parts.fabricator(), state, light);
        }
        pose.popPose();
        draw.flush(buffers);
    }

    private static void fabricator(DroneDraw draw, PoseStack pose, MultiBufferSource buffers, int tier, State state, int light) {
        DroneMesh head = DroneMeshes.get(tier, DroneMeshes.FABRICATOR);
        if (head == null) {
            return;
        }
        Grip grip = GRIPS[Math.max(WrightTier.SCOUT, Math.min(WrightTier.APEX, tier)) - WrightTier.SCOUT];
        float hold = Math.max(0.0F, Math.min(1.0F, state.grip()));
        pose.pushPose();
        pose.translate(8.0F, BELLY, 8.0F);
        pose.mulPose(Axis.XP.rotationDegrees(180.0F));
        pose.scale(FABRICATOR_SCALE, FABRICATOR_SCALE, FABRICATOR_SCALE);
        pose.translate(-8.0F, 0.0F, -8.0F);
        DroneMesh.Pose p = head.pose();
        if (head.bone("finger_L") >= 0) {
            // A claw: wide open when idle, closed on the block it holds.
            head.animate(p, "work", CLAW_OPEN_AT, 1.0F - grip.close() * hold);
        } else if (hold > 0.01F) {
            head.animate(p, "work", state.seconds(), 1.0F);
            for (String effect : EFFECTS) {
                p.scale(head.bone(effect), hold);
            }
        } else {
            for (String effect : EFFECTS) {
                p.hide(head.bone(effect));
            }
        }
        head.draw(draw, pose, p, light);
        if (!state.cargo().isEmpty()) {
            cargo(pose, buffers, grip, state, light);
        }
        pose.popPose();
    }

    /** Draws the held block at the head's grip point, upright, {@code grip.size} head pixels across. */
    private static void cargo(PoseStack pose, MultiBufferSource buffers, Grip grip, State state, int light) {
        pose.pushPose();
        pose.translate(8.0F, grip.height(), 8.0F);
        pose.mulPose(Axis.XP.rotationDegrees(180.0F));
        if (grip.turn()) {
            pose.mulPose(Axis.YP.rotationDegrees((float) (state.seconds() * CARGO_TURN % 360.0)));
        }
        pose.scale(grip.size(), grip.size(), grip.size());
        Minecraft mc = Minecraft.getInstance();
        ItemStack cargo = state.cargo();
        BlockState block = cargo.getItem() instanceof BlockItem item ? item.getBlock().defaultBlockState() : null;
        if (block != null && block.getRenderShape() != RenderShape.INVISIBLE) {
            pose.translate(-0.5F, -0.5F, -0.5F);
            mc.getBlockRenderer().renderSingleBlock(block, pose, buffers, light, OverlayTexture.NO_OVERLAY,
                        net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null);
        } else {
            mc.getItemRenderer().renderStatic(cargo, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers,
                    state.level(), state.seed());
        }
        pose.popPose();
    }
}
