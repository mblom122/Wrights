package com.wrights.client;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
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
    static final float FABRICATOR_SCALE = 0.3F;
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
     * @param light the hologram or beam, which ends on top of the block and turns with it, or null for a claw or the laser
     */
    record Grip(float height, float size, float close, boolean turn, @Nullable CarryGrip.Light light) {
        /** The top of a full block. */
        float top() {
            return height - size / 2.0F;
        }
    }

    /** The least block light, of 15, on a block that a hologram or beam holds, as if that lights it up. */
    private static final int HELD_LIGHT = 11;
    /** The lowest a lower block than a full one is wrapped in light, in blocks. */
    private static final float THIN = 0.2F;

    /** Scout to Apex. */
    private static final Grip[] GRIPS = {
            new Grip(6.5F, 3.0F, 0.6F, false, null),
            new Grip(6.5F, 3.0F, 0.45F, false, null),
            // The laser is modelled to end on top of the block.
            new Grip(10.0F, 3.0F, 0.0F, true, null),
            under(18.82F, "hologram", 3.15F, 18.52F, 0.49F),
            under(19.0F, "beam", 3.5F, 18.35F, 0.65F),
    };

    /**
     * What moves on one draw of a wright.
     *
     * @param seconds clock for animations and animated textures
     * @param spin rotor angle in degrees; alternate rotors turn the other way
     * @param grip 0 with the fabricator open and idle, 1 with it closed on its cargo
     * @param cargo the block held by the fabricator, or empty
     * @param carried a block it carries for a player, drawn larger and instead of the cargo, or null
     */
    public record State(double seconds, float spin, float grip, ItemStack cargo, @Nullable Level level, int seed, @Nullable CarryDraw carried) {
        public State(double seconds, float spin, float grip, ItemStack cargo, @Nullable Level level, int seed) {
            this(seconds, spin, grip, cargo, level, seed, null);
        }

        /** An idle wright with its rotors at {@code spin}, for icons and previews. */
        public static State idle(float spin) {
            return new State(Util.getMillis() / 1000.0, spin, 0.0F, ItemStack.EMPTY, null, 0);
        }
    }

    private WrightModel() {
    }

    public static void render(PoseStack pose, MultiBufferSource buffers, Loadout parts, State state, int light) {
        DroneDraw draw = new DroneDraw(state.seconds());
        draw(draw, pose, buffers, parts, state, light);
        // The head's hologram and beams write depth, so the light round the block goes before them and after the hull.
        draw.flushSolid(buffers);
        glow(pose, buffers, parts, state);
        draw.flush(buffers);
    }

    /** The wright as a glowing hologram in {@code argb}, as the Research Lab projects it. Its cargo is not drawn. */
    public static void renderHologram(PoseStack pose, MultiBufferSource buffers, Loadout parts, State state, int argb) {
        DroneDraw draw = DroneDraw.hologram(state.seconds(), argb);
        draw(draw, pose, buffers, parts,
                new State(state.seconds(), state.spin(), state.grip(), ItemStack.EMPTY, state.level(), state.seed()), PartModels.FULL_BRIGHT);
        draw.flush(buffers);
    }

    /** Queues the wright in {@code draw}, which the caller flushes; only the held block goes straight to {@code buffers}. */
    private static void draw(DroneDraw draw, PoseStack pose, MultiBufferSource buffers, Loadout parts, State state, int light) {
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);

        DroneMesh body = DroneMeshes.get(Math.max(WrightTier.SCOUT, parts.topTier()), DroneMeshes.BODY);
        if (body != null) {
            body.draw(draw, pose, body.pose(), light);
        }

        if (parts.has(PartSlot.CORE)) {
            core(draw, pose, parts.core(), state.seconds(), light);
        }
        // Only the rotors that are on: a wright is put together one rotor at a time.
        for (int i = 0; i < Math.min(PODS.length, parts.rotors()); i++) {
            rotor(draw, pose, parts.rotor(), i, state.spin(), light);
        }

        if (parts.has(PartSlot.FABRICATOR)) {
            fabricator(draw, pose, buffers, parts.fabricator(), state, light);
        }
        if (state.carried() != null && parts.has(PartSlot.FABRICATOR)) {
            pose.pushPose();
            toCarried(pose, CarryGrip.of(parts.fabricator()));
            HeldGlow.InOrder ordered = HeldGlow.wraps(parts.fabricator()) ? new HeldGlow.InOrder(buffers) : null;
            if (CarryGrip.of(parts.fabricator()).light() != null) {
                pose.translate(0.0F, 1.0F - heightOf(state.carried().state()), 0.0F);
            }
            state.carried().draw(pose, ordered == null ? buffers : ordered, ordered == null ? light : lit(light));
            if (ordered != null) {
                ordered.send();
            }
            pose.popPose();
        }
        pose.popPose();
    }

    /**
     * Draws one part where it sits on a wright, in chassis pixels, queued in {@code draw}.
     *
     * @param rotor which rotor, 0 to 3; not used for the other parts
     */
    static void part(DroneDraw draw, PoseStack pose, PartSlot slot, int tier, int rotor, double seconds, int light) {
        switch (slot) {
            case ROTOR -> rotor(draw, pose, tier, rotor, 0.0F, light);
            case FABRICATOR -> {
                pose.pushPose();
                underBelly(pose);
                head(draw, pose, tier, 0.0F, false, seconds, light);
                pose.popPose();
            }
            case CORE -> core(draw, pose, tier, seconds, light);
            case CHASSIS -> {
            }
        }
    }

    /** The box round a part where it sits on a wright, in chassis pixels: {minX, minY, minZ, maxX, maxY, maxZ}. Null until resources load. */
    @Nullable
    static float[] partBounds(PartSlot slot, int tier, int rotor) {
        DroneMesh mesh = DroneMeshes.get(tier, switch (slot) {
            case ROTOR -> DroneMeshes.ROTOR;
            case FABRICATOR -> DroneMeshes.FABRICATOR;
            case CORE -> DroneMeshes.CORE;
            case CHASSIS -> DroneMeshes.BODY;
        });
        if (mesh == null) {
            return null;
        }
        DroneMesh.Pose p = mesh.pose();
        if (slot == PartSlot.FABRICATOR) {
            headPose(mesh, p, tier, 0.0F, false, 0.0);
        }
        float[] box = mesh.bounds(p);
        if (box == null) {
            return null;
        }
        return switch (slot) {
            case ROTOR -> placed(box, ROTOR_SCALE, PODS[rotor][0], PLATE_TOP - ROTOR_BASE * ROTOR_SCALE, PODS[rotor][1]);
            case CORE -> placed(box, CORE_SCALE, 8.0F, TOP_PLATE, 8.0F);
            case FABRICATOR -> {
                // Upside down under the belly.
                float[] at = placed(box, FABRICATOR_SCALE, 8.0F, 0.0F, 8.0F);
                yield new float[] {at[0], BELLY - at[4], 16.0F - at[5], at[3], BELLY - at[1], 16.0F - at[2]};
            }
            case CHASSIS -> box;
        };
    }

    private static float[] placed(float[] box, float scale, float x, float y, float z) {
        return new float[] {x + (box[0] - 8.0F) * scale, y + box[1] * scale, z + (box[2] - 8.0F) * scale,
                x + (box[3] - 8.0F) * scale, y + box[4] * scale, z + (box[5] - 8.0F) * scale};
    }

    private static void core(DroneDraw draw, PoseStack pose, int tier, double seconds, int light) {
        DroneMesh core = DroneMeshes.get(tier, DroneMeshes.CORE);
        if (core == null) {
            return;
        }
        pose.pushPose();
        pose.translate(8.0F, TOP_PLATE, 8.0F);
        pose.scale(CORE_SCALE, CORE_SCALE, CORE_SCALE);
        pose.translate(-8.0F, 0.0F, -8.0F);
        DroneMesh.Pose p = core.pose();
        core.animate(p, "pulse", seconds, 1.0F);
        core.draw(draw, pose, p, light);
        pose.popPose();
    }

    private static void rotor(DroneDraw draw, PoseStack pose, int tier, int i, float spin, int light) {
        DroneMesh rotor = DroneMeshes.get(tier, DroneMeshes.ROTOR);
        if (rotor == null) {
            return;
        }
        pose.pushPose();
        pose.translate(PODS[i][0], PLATE_TOP, PODS[i][1]);
        pose.scale(ROTOR_SCALE, ROTOR_SCALE, ROTOR_SCALE);
        pose.translate(-8.0F, -ROTOR_BASE, -8.0F);
        DroneMesh.Pose p = rotor.pose();
        p.rotate(rotor.bone("blades"), 0.0F, i == 0 || i == 3 ? spin : -spin, 0.0F);
        rotor.draw(draw, pose, p, light);
        pose.popPose();
    }

    private static void fabricator(DroneDraw draw, PoseStack pose, MultiBufferSource buffers, int tier, State state, int light) {
        pose.pushPose();
        underBelly(pose);
        boolean carries = state.carried() != null;
        if (head(draw, pose, tier, Math.max(0.0F, Math.min(1.0F, state.grip())), carries, state.seconds(), light) && !carries && !state.cargo().isEmpty()) {
            cargo(pose, buffers, tier, state, HeldGlow.wraps(tier) ? lit(light) : light);
        }
        pose.popPose();
    }

    private static void underBelly(PoseStack pose) {
        pose.translate(8.0F, BELLY, 8.0F);
        pose.mulPose(Axis.XP.rotationDegrees(180.0F));
        pose.scale(FABRICATOR_SCALE, FABRICATOR_SCALE, FABRICATOR_SCALE);
        pose.translate(-8.0F, 0.0F, -8.0F);
    }

    /** From chassis pixels to the middle of a carried block, upright and one unit wide. */
    private static void toCarried(PoseStack pose, CarryGrip grip) {
        underBelly(pose);
        pose.translate(8.0F, grip.height(), 8.0F);
        pose.mulPose(Axis.XP.rotationDegrees(180.0F));
        pose.scale(grip.size(), grip.size(), grip.size());
    }

    /** False until resources load. */
    private static boolean head(DroneDraw draw, PoseStack pose, int tier, float hold, boolean carries, double seconds, int light) {
        DroneMesh head = DroneMeshes.get(tier, DroneMeshes.FABRICATOR);
        if (head == null) {
            return false;
        }
        CarryGrip.Light reach = carries ? CarryGrip.of(tier).light() : grip(tier).light();
        if (reach != null) {
            head = reach.reaching(head);
        }
        DroneMesh.Pose p = head.pose();
        headPose(head, p, tier, hold, carries, seconds);
        head.draw(draw, pose, p, light);
        return true;
    }

    /** A Fabricator Head holding its cargo ({@code hold} 1) or open and idle (0). One that carries a larger block keeps its claw open on it. */
    static void headPose(DroneMesh head, DroneMesh.Pose p, int tier, float hold, boolean carries, double seconds) {
        Grip grip = grip(tier);
        if (head.bone("finger_L") >= 0) {
            // A claw: wide open when idle, closed on the block it holds.
            head.animate(p, "work", CLAW_OPEN_AT, carries ? 1.0F : 1.0F - grip.close() * hold);
        } else if (hold > 0.01F) {
            head.animate(p, "work", seconds, 1.0F);
            for (String effect : EFFECTS) {
                p.scale(head.bone(effect), hold);
            }
            if (carries) {
                CarryGrip.of(tier).pose(head, p);
            } else if (grip.light() != null) {
                // It keeps its sides along the sides of the block, or its corners would stick out over it.
                int light = head.bone(grip.light().bone());
                p.unturn(light);
                p.rotate(light, 0.0F, -turned(seconds), 0.0F);
            }
        } else {
            for (String effect : EFFECTS) {
                p.hide(head.bone(effect));
            }
        }
    }

    /** Under a light that ends on top of the block, as wide there as the shell round it. */
    private static Grip under(float height, String bone, float from, float length, float wide) {
        float size = 5.0F;
        return new Grip(height, size, 0.0F, true, new CarryGrip.Light(bone, from, length, height - size / 2.0F - CarryGrip.OVER, wide));
    }

    /** How far the cargo has turned, in degrees. */
    private static float turned(double seconds) {
        return (float) (seconds * CARGO_TURN % 360.0);
    }

    /** How high that block is, 1 for a full one. A lower one is held so that its top is where the light ends. */
    static float heightOf(@Nullable BlockState block) {
        if (block == null) {
            return 1.0F;
        }
        try {
            var shape = block.getShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO);
            return shape.isEmpty() ? 1.0F : (float) Math.clamp(shape.max(net.minecraft.core.Direction.Axis.Y), 1.0 / 16.0, 1.0);
        } catch (RuntimeException | LinkageError broken) {
            // A block of another mod that has to see its place.
            return 1.0F;
        }
    }

    @Nullable
    private static BlockState block(ItemStack cargo) {
        BlockState block = cargo.getItem() instanceof BlockItem item ? item.getBlock().defaultBlockState() : null;
        return block == null || block.getRenderShape() == RenderShape.INVISIBLE ? null : block;
    }

    static Grip grip(int tier) {
        return GRIPS[Math.max(WrightTier.SCOUT, Math.min(WrightTier.APEX, tier)) - WrightTier.SCOUT];
    }

    /** From under the belly to the held block: upright, one unit across, its middle at the origin. */
    private static void toCargo(PoseStack pose, Grip grip, double seconds) {
        pose.translate(8.0F, grip.height(), 8.0F);
        pose.mulPose(Axis.XP.rotationDegrees(180.0F));
        if (grip.turn()) {
            pose.mulPose(Axis.YP.rotationDegrees(turned(seconds)));
        }
        pose.scale(grip.size(), grip.size(), grip.size());
    }

    /** The light round the held block, over the block and the hull but under the see-through parts of the wright. It stays a moment when the block is let go. */
    private static void glow(PoseStack pose, MultiBufferSource buffers, Loadout parts, State state) {
        if (!parts.has(PartSlot.FABRICATOR) || !HeldGlow.wraps(parts.fabricator()) || state.grip() <= 0.0F) {
            return;
        }
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        float high;
        if (state.carried() != null) {
            toCarried(pose, CarryGrip.of(parts.fabricator()));
            high = heightOf(state.carried().state());
        } else {
            underBelly(pose);
            toCargo(pose, grip(parts.fabricator()), state.seconds());
            high = heightOf(block(state.cargo()));
        }
        if (high < 1.0F) {
            float wrapped = Math.max(THIN, high);
            pose.translate(0.0F, (1.0F - wrapped) / 2.0F, 0.0F);
            pose.scale(1.0F, wrapped, 1.0F);
        }
        HeldGlow.draw(pose, buffers, parts.fabricator(), state.seconds(), state.grip());
        pose.popPose();
    }

    /** {@code light} with at least {@link #HELD_LIGHT} from blocks, and the sky's part as it was. */
    static int lit(int light) {
        return LightTexture.pack(Math.max(HELD_LIGHT, LightTexture.block(light)), LightTexture.sky(light));
    }

    /** Draws the held block at the head's grip point. */
    private static void cargo(PoseStack pose, MultiBufferSource buffers, int tier, State state, int light) {
        pose.pushPose();
        toCargo(pose, grip(tier), state.seconds());
        HeldGlow.InOrder ordered = HeldGlow.wraps(tier) ? new HeldGlow.InOrder(buffers) : null;
        MultiBufferSource out = ordered == null ? buffers : ordered;
        Minecraft mc = Minecraft.getInstance();
        ItemStack cargo = state.cargo();
        BlockState block = block(cargo);
        if (block != null) {
            pose.translate(-0.5F, (grip(tier).turn() ? 1.0F - heightOf(block) : 0.0F) - 0.5F, -0.5F);
            mc.getBlockRenderer().renderSingleBlock(block, pose, out, light, OverlayTexture.NO_OVERLAY,
                        net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null);
        } else {
            mc.getItemRenderer().renderStatic(cargo, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, out,
                    state.level(), state.seed());
        }
        if (ordered != null) {
            ordered.send();
        }
        pose.popPose();
    }
}
