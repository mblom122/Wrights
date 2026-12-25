package com.wrights.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wrights.block.AdvancedAssemblerBlock;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.AdvancedAssemblerBlockEntity.Mode;
import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.AssemblyQueue.Order;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.recipe.AssemblerRecipe;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/**
 * The Advanced Assembler: its four arms, the wright they work on and what lies finished beside it. Parts from a storage network
 * come down out of the teleport ring, and so does a wright from a port, which leaves through it too. The arms fetch all other parts
 * out of hatches in the deck, and old ones go down there ({@link CellPlan}).
 */
public class AdvancedAssemblerRenderer implements BlockEntityRenderer<AdvancedAssemblerBlockEntity> {
    static final String BONE = "advanced_assembler_";
    /** The deck under the wright, and the ring's opening. */
    private static final float DECK = 5.55F;
    private static final Vector3f RING = new Vector3f(CellPlan.MIDDLE.x, 22.4F, CellPlan.MIDDLE.z);
    private static final float RING_RADIUS = 3.4F;
    private static final float RING_ALPHA = 0.75F;
    private static final float BEAM_ALPHA = 0.16F;
    private static final int TEAL = 0x3CF0E6;
    private static final int WELD_LIGHT = 14;
    private static final float RIM = 0.18F;
    private static final float SEAM = 0.05F;
    private static final int HATCH_RIM = 0xC98A2B;
    private static final int HATCH_LID = 0x4A4550;
    private static final int HATCH_DARK = 0x07080B;
    /** Share of the way in in which the arms get ready, and of the way out after which they rest. */
    static final float READY = 0.35F;
    /** Size of an item on the plate. */
    private static final float ITEM = 5.0F;
    private static final float SPIN_DEGREES = 1400.0F;
    /** What a wright that is put down grows from: under its belly, in chassis pixels. */
    private static final Vector3f PIVOT = new Vector3f(8.0F, 0.0F, 8.0F);

    public AdvancedAssemblerRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(AdvancedAssemblerBlockEntity assembler, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        DroneMesh mesh = DroneMeshes.advancedAssembler();
        if (mesh == null) {
            return;
        }
        Direction facing = assembler.getBlockState().hasProperty(AdvancedAssemblerBlock.FACING)
                ? assembler.getBlockState().getValue(AdvancedAssemblerBlock.FACING) : Direction.SOUTH;
        int quarters = BasicAssemblerRenderer.quarterTurns(facing);
        double seconds = ((assembler.getLevel() == null ? 0 : assembler.getLevel().getGameTime() % 24000L) + partialTick) / 20.0;
        Mode mode = assembler.mode();
        Order job = assembler.job();
        float progress = assembler.progress(partialTick);
        CellPlan plan = plan(assembler);
        float share = mode == Mode.WORKING || plan != null && plan.lifts() ? progress : mode == Mode.LEAVING ? 1.0F : 0.0F;

        pose.pushPose();
        // The model's front faces south.
        pose.translate(0.5F, 0.0F, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(-quarters * 90.0F));
        pose.translate(-0.5F, 0.0F, -0.5F);
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);

        DroneDraw draw = new DroneDraw(seconds);
        float ready = plan == null ? 0.0F : switch (mode) {
            case IDLE -> 0.0F;
            case ARRIVING -> ease(progress / READY);
            case WORKING -> 1.0F;
            case LEAVING -> ease((1.0F - progress) / READY);
        };
        DroneMesh.Pose p = mesh.pose();
        mesh.animate(p, "idle", seconds, 1.0F - ready);
        if (plan != null) {
            arms(mesh, p, plan, share, ready);
        }
        mesh.draw(draw, pose, p, light);

        float passing = 0.0F;
        if (plan != null && job != null) {
            boolean welding = mode == Mode.WORKING && plan.welds.stream().anyMatch(w -> share >= w.begins() && share < w.ends());
            int lit = welding ? LightTexture.pack(Math.max(LightTexture.block(light), WELD_LIGHT), LightTexture.sky(light)) : light;
            if (job.component() != null) {
                draw.flush(buffers);
                passing = mode == Mode.WORKING ? plan.teleporting(share) : 0.0F;
                component(assembler, job.component(), plan, mode, progress, pose, buffers, lit);
            } else if (mode == Mode.WORKING) {
                pose.pushPose();
                pose.mulPose(CellPlan.matrix(plan.turn(share)));
                CellDraw.onWright(draw, pose, plan, share, false, seconds, lit);
                pose.popPose();
                CellDraw.loose(draw, pose, plan, share, seconds, lit);
                passing = plan.teleporting(share);
                draw.flush(buffers);
            } else {
                draw.flush(buffers);
                passing = assembler.ring() ? (float) Math.sin(Math.PI * progress) : 0.0F;
                if (plan.lifts()) {
                    lifted(draw, plan, progress, pose, seconds, light);
                    draw.flush(buffers);
                } else {
                    moving(assembler, job, mode == Mode.LEAVING, progress, pose, buffers, seconds, light);
                }
            }
        } else {
            draw.flush(buffers);
        }
        resting(assembler, job, mode, pose, buffers, seconds, light);
        boolean fetches = plan != null && (mode == Mode.WORKING || plan.lifts());
        for (int arm = 0; arm < CellPlan.HATCHES.length; arm++) {
            hatch(pose, buffers, CellPlan.HATCHES[arm], fetches ? plan.open(arm, share) : 0.0F, light);
        }
        // Last, so they lie over everything else.
        if (passing > 0.01F) {
            teleport(pose, buffers, passing);
        }
        if (plan != null && mode == Mode.WORKING) {
            welds(plan, share, assembler.ticks(), pose, buffers, quarters);
        }
        pose.popPose();
    }

    @Nullable
    static CellPlan plan(AdvancedAssemblerBlockEntity assembler) {
        Order job = assembler.job();
        if (job == null) {
            return null;
        }
        if (job.component() != null) {
            List<ItemStack> takes = job.component().takes();
            Map<Item, Integer> came = new HashMap<>();
            int ring = 0;
            for (int i = 0; i < takes.size(); i++) {
                // The first ones of a kind are those from the network.
                int before = came.merge(takes.get(i).getItem(), takes.get(i).getCount(), Integer::sum) - takes.get(i).getCount();
                ring |= assembler.brought(takes.get(i).getItem()) > before ? 1 << i : 0;
            }
            return CellPlan.component(takes.size(), ring);
        }
        if (assembler.lifts()) {
            return CellPlan.lifting(job.target());
        }
        Loadout old = AdvancedAssemblerBlockEntity.parts(job);
        return CellPlan.of(old == null ? 0 : old.chassis(), job.target(), assembler.hyper(), CellPlan.ring(brought(assembler, PartSlot.ROTOR),
                brought(assembler, PartSlot.CHASSIS) > 0, brought(assembler, PartSlot.CORE) > 0, brought(assembler, PartSlot.FABRICATOR) > 0));
    }

    private static int brought(AdvancedAssemblerBlockEntity assembler, PartSlot part) {
        return assembler.brought(part.item(assembler.job().target()));
    }

    private static void arms(DroneMesh mesh, DroneMesh.Pose p, CellPlan plan, float share, float ready) {
        for (int i = 0; i < CellArm.ARMS.size(); i++) {
            CellArm arm = CellArm.ARMS.get(i);
            float[] turns = arm.turns(arm.angles(plan.tip(i, share)), plan.roll(i, share), ready);
            String bone = BONE + arm.bone();
            p.rotate(mesh.bone(bone), 0.0F, turns[0], 0.0F);
            p.rotate(mesh.bone(bone + "_upper"), turns[1], 0.0F, 0.0F);
            p.rotate(mesh.bone(bone + "_fore"), turns[2], 0.0F, 0.0F);
            p.rotate(mesh.bone(bone + "_hand"), turns[3], turns[4], turns[5]);
        }
    }

    /** What is finished and lies on the deck until it is taken. While another one is on its way there or from there, it is out of the way. */
    private static void resting(AdvancedAssemblerBlockEntity assembler, @Nullable Order job, Mode mode, PoseStack pose, MultiBufferSource buffers, double seconds, int light) {
        boolean moves = job != null && !assembler.ring() && (mode == Mode.LEAVING || mode == Mode.ARRIVING);
        if (!assembler.laid().isEmpty() && !(moves && job.component() == null)) {
            wright(assembler, com.wrights.item.WrightItem.parts(assembler.laid()), CellPlan.resting(0.0F), 0.0F, pose, buffers, seconds, light);
        }
        if (!assembler.laidItem().isEmpty() && !(moves && mode == Mode.LEAVING && job.component() != null)) {
            item(assembler, assembler.laidItem(), CellPlan.laid(0.0F), pose, buffers, light);
        }
    }

    /** The ingredients of a component on their way and on the plate, what they become, and how that is laid aside. */
    private static void component(AdvancedAssemblerBlockEntity assembler, AssemblerRecipe recipe, CellPlan plan, Mode mode, float progress, PoseStack pose,
            MultiBufferSource buffers, int light) {
        if (mode == Mode.WORKING) {
            for (CellPlan.Piece piece : plan.pieces) {
                item(assembler, recipe.takes().get(piece.rotor()), plan.ingredient(piece, progress), pose, buffers, light);
            }
            item(assembler, recipe.makes(), CellPlan.finished(progress), pose, buffers, light);
        } else if (mode == Mode.LEAVING) {
            float up = ease(progress / (1.0F - READY));
            item(assembler, recipe.makes(), CellPlan.laid(1.0F - up), pose, buffers, light);
        }
    }

    /** An item lying down with its middle there. */
    private static void item(AdvancedAssemblerBlockEntity assembler, ItemStack stack, Matrix4f at, PoseStack pose, MultiBufferSource buffers, int light) {
        if (at.m11() < 0.02F) {
            return;
        }
        pose.pushPose();
        pose.mulPose(at);
        pose.scale(ITEM, ITEM, ITEM);
        pose.mulPose(Axis.XP.rotationDegrees(90.0F));
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, assembler.getLevel(), 0);
        pose.popPose();
    }

    /** The bare chassis of a new wright on its way out of the bench, and where it is put. */
    private static void lifted(DroneDraw draw, CellPlan plan, float progress, PoseStack pose, double seconds, int light) {
        CellDraw.loose(draw, pose, plan, progress, seconds, light);
        if (plan.pieces.getFirst().on(progress)) {
            pose.pushPose();
            pose.mulPose(CellPlan.matrix(CellPlan.ON_ITS_FEET));
            CellDraw.onWright(draw, pose, plan, progress, false, seconds, light);
            pose.popPose();
        }
    }

    /** The hatch in the deck beside an arm's foot, that parts come up through. It opens from the middle. */
    private static void hatch(PoseStack pose, MultiBufferSource buffers, Vector3f at, float open, int light) {
        VertexConsumer out = buffers.getBuffer(RenderType.debugQuads());
        float half = CellPlan.HATCH / 2.0F;
        float lit = Math.max(LightTexture.block(light), LightTexture.sky(light)) / 15.0F * 0.8F + 0.2F;
        square(out, pose, at, half, half, 0.02F, shade(HATCH_RIM, lit));
        square(out, pose, at, half - RIM, half - RIM, 0.04F, shade(HATCH_LID, lit));
        // Shut, it is the seam between its two halves.
        square(out, pose, at, Math.max(SEAM, (half - RIM) * open), half - RIM, 0.06F, shade(HATCH_DARK, 1.0F));
    }

    private static int shade(int color, float lit) {
        return 0xFF000000 | (int) ((color >> 16 & 0xFF) * lit) << 16 | (int) ((color >> 8 & 0xFF) * lit) << 8 | (int) ((color & 0xFF) * lit);
    }

    private static void square(VertexConsumer out, PoseStack pose, Vector3f at, float x, float z, float up, int color) {
        PoseStack.Pose on = pose.last();
        out.addVertex(on, at.x - x, at.y + up, at.z - z).setColor(color);
        out.addVertex(on, at.x - x, at.y + up, at.z + z).setColor(color);
        out.addVertex(on, at.x + x, at.y + up, at.z + z).setColor(color);
        out.addVertex(on, at.x + x, at.y + up, at.z - z).setColor(color);
    }

    /** The wright between the ring, or where it rests on the deck, and where it is worked on. */
    private static void moving(AdvancedAssemblerBlockEntity assembler, Order job, boolean leaves, float progress, PoseStack pose, MultiBufferSource buffers,
            double seconds, int light) {
        Loadout old = AdvancedAssemblerBlockEntity.parts(job);
        Loadout shown = leaves ? AssemblyPlan.result(job.target())
                : old != null ? old : new Loadout(Loadout.EMPTY, Loadout.EMPTY, Loadout.EMPTY, job.target());
        // The arms make room before it comes, and it is gone before they rest.
        float down = leaves ? 1.0F - ease(progress / (1.0F - READY)) : ease((progress - READY) / (1.0F - READY));
        float spin = shown.has(com.wrights.drone.PartSlot.ROTOR) ? (float) (seconds * SPIN_DEGREES % 360.0) : 0.0F;
        if (!assembler.ring()) {
            // One that was not here before is put down first.
            float there = leaves || assembler.fromBench() ? 1.0F : Math.min(1.0F, progress / READY);
            wright(assembler, shown, CellPlan.resting(down).translate(PIVOT).scale(Math.max(0.02F, there)).translate(new Vector3f(PIVOT).negate()),
                    down > 0.0F && down < 1.0F ? spin : 0.0F, pose, buffers, seconds, light);
            return;
        }
        float size = Math.min(1.0F, down * 5.0F);
        if (size < 0.02F) {
            return;
        }
        pose.pushPose();
        pose.translate(CellPlan.MIDDLE.x, CellPlan.MIDDLE.y + (1.0F - down) * (CellPlan.TELEPORT - CellPlan.MIDDLE.y), CellPlan.MIDDLE.z);
        pose.scale(size, size, size);
        pose.translate(-CellPlan.MIDDLE.x, -CellPlan.MIDDLE.y, -CellPlan.MIDDLE.z);
        wright(assembler, shown, CellPlan.matrix(CellPlan.ON_ITS_FEET), spin, pose, buffers, seconds, light);
        pose.popPose();
    }

    private static void wright(AdvancedAssemblerBlockEntity assembler, Loadout shown, Matrix4f at, float spin, PoseStack pose, MultiBufferSource buffers, double seconds, int light) {
        pose.pushPose();
        pose.mulPose(at);
        // render() draws a block-sized wright.
        pose.scale(16.0F, 16.0F, 16.0F);
        WrightModel.render(pose, buffers, shown, new WrightModel.State((float) seconds, spin, 0.0F, ItemStack.EMPTY, assembler.getLevel(), 0), light);
        pose.popPose();
    }

    /** The ring lights up, with a faint beam down from it. */
    private static void teleport(PoseStack pose, MultiBufferSource buffers, float strength) {
        VertexConsumer out = buffers.getBuffer(BenchLamp.LIGHT);
        BenchLamp.disc(out, pose.last(), RING, RING_RADIUS, RING_ALPHA * strength, TEAL);
        for (int shell = 1; shell <= 3; shell++) {
            float radius = RING_RADIUS * shell / 3.0F;
            BenchLamp.wall(out, pose.last(), RING, radius, BEAM_ALPHA * strength / shell, new Vector3f(CellPlan.MIDDLE), radius * 0.8F, 0.0F, TEAL);
        }
    }

    private static void welds(CellPlan plan, float share, int ticks, PoseStack pose, MultiBufferSource buffers, int quarters) {
        float seconds = ticks / 20.0F;
        for (CellPlan.Weld weld : plan.welds) {
            if (share >= weld.begins() && (share - weld.ends()) * seconds < BenchWeld.LIFE) {
                BenchWeld.draw(pose, buffers, weld.at(), (share - weld.begins()) * seconds, (weld.ends() - weld.begins()) * seconds, quarters, DECK);
            }
        }
    }

    private static float ease(float t) {
        float at = Math.clamp(t, 0.0F, 1.0F);
        return at * at * (3.0F - 2.0F * at);
    }

    /** It is one and a half blocks tall, and the arms reach a little over its edges. */
    @Override
    public AABB getRenderBoundingBox(AdvancedAssemblerBlockEntity assembler) {
        return new AABB(assembler.getBlockPos()).expandTowards(0.0, 1.0, 0.0).inflate(0.5);
    }
}
