package com.wrights.client;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import com.wrights.WrightsMod;
import com.wrights.block.LabDisplay;
import com.wrights.block.LabLook;
import com.wrights.block.ResearchLabBlock;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.item.ModItems;
import com.wrights.research.ResearchNode;

/**
 * The Basic Research Lab: a desk with a microscope, a rack with the samples, and a chalk board where the project is
 * drawn bit by bit as the work goes on. The lamp and the microscope only run while the lab works.
 */
public class BasicLabRenderer implements BlockEntityRenderer<ResearchLabBlockEntity> {
    /** Start of every bone name in the model. */
    static final String BONE = "basic_research_lab_";
    /** How high the label is, in blocks: over the board. */
    private static final float LABEL = 1.48F;
    private static final String WORK = "work";

    private static final float SAMPLE_SCALE = 0.33F;
    /** The bottom of the sample model, and what the item renderer puts at the origin. */
    private static final float SAMPLE_BOTTOM = 1.3F;
    private static final float ITEM_MIDDLE = 8.0F;

    /** Drawings on a chalk strip, from no tenths done at the top to ten. */
    static final int FRAMES = 11;
    /** The board's bone in the model: its pivot and how far it leans back. */
    private static final float BOARD_X = 8.0F;
    private static final float BOARD_Y = 11.25F;
    private static final float BOARD_Z = 1.4F;
    private static final float BOARD_LEAN = -4.0F;
    /** The drawing on the board, from that pivot. */
    private static final float CHALK_UP = 4.55F;
    private static final float CHALK_OUT = 0.12F;
    private static final float CHALK_WIDTH = 13.5F;
    private static final float CHALK_HEIGHT = 7.3F;

    public BasicLabRenderer(BlockEntityRendererProvider.Context context) {
    }

    /** The strip of chalk drawings of a project. */
    static ResourceLocation chalk(ResearchNode node) {
        return ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "textures/entity/research_chalk/" + node.id() + ".png");
    }

    /** Which drawing on the strip shows that progress, 0 to 1. */
    static int frame(double progress) {
        return Math.clamp((int) Math.floor(progress * (FRAMES - 1) + 1.0E-6), 0, FRAMES - 1);
    }

    @Override
    public void render(ResearchLabBlockEntity lab, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        DroneMesh mesh = DroneMeshes.gear("basic_research_lab");
        if (mesh == null || !(lab.getBlockState().getBlock() instanceof ResearchLabBlock block)) {
            return;
        }
        LabLabel.draw(lab, LABEL, partialTick, pose, buffers);
        double seconds = ((lab.getLevel() == null ? 0 : lab.getLevel().getGameTime() % 24000L) + partialTick) / 20.0;
        pose.pushPose();
        // The model's front faces south.
        pose.translate(0.5F, 0.0F, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(-ResearchLabRenderer.quarterTurns(lab.getBlockState().getValue(ResearchLabBlock.FACING)) * 90.0F));
        pose.translate(-0.5F, 0.0F, -0.5F);
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);

        DroneMesh.Pose p = mesh.pose();
        lamp(mesh, p, lab.shownWorking());
        float work = lab.shownScan(partialTick);
        if (work > 0.0F) {
            mesh.animate(p, WORK, seconds, work);
        }
        DroneDraw draw = new DroneDraw(seconds);
        mesh.draw(draw, pose, p, light);
        draw.flush(buffers);

        for (int i = 0; i < Math.min(ResearchLabBlockEntity.BAY_HOLDERS, block.look().samples().size()); i++) {
            sample(lab, block.look().samples().get(i), i, partialTick, pose, buffers, light);
        }
        board(lab.shown(), pose, buffers, light);
        pose.popPose();
    }

    /** The lamp under the microscope: lit or not, never both. */
    static void lamp(DroneMesh mesh, DroneMesh.Pose pose, boolean lit) {
        pose.hide(mesh.bone(BONE + (lit ? "light_unlit" : "light_lit")));
    }

    /** A sample of the kind that lies in the lab's slot, standing in the rack. */
    private static void sample(ResearchLabBlockEntity lab, LabLook.Spot spot, int holder, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float shown = lab.shownSample(holder, partialTick);
        if (shown <= 0.0F) {
            return;
        }
        // The item renderer works in blocks.
        float scale = 16.0F * SAMPLE_SCALE * shown;
        pose.pushPose();
        pose.translate(spot.x(), spot.y(), spot.z());
        pose.scale(scale, scale, scale);
        pose.translate(0.0F, (ITEM_MIDDLE - SAMPLE_BOTTOM) / 16.0F, 0.0F);
        Minecraft.getInstance().getItemRenderer().renderStatic(new ItemStack(ModItems.sample(lab.shownSampleAge(holder))), ItemDisplayContext.NONE,
                light, OverlayTexture.NO_OVERLAY, pose, buffers, lab.getLevel(), holder);
        pose.popPose();
    }

    /** The project in chalk, as far as it is done. A lab that rests has a clean board. */
    private static void board(@Nullable LabDisplay display, PoseStack pose, MultiBufferSource buffers, int light) {
        if (display == null || display.project() == null) {
            return;
        }
        int frame = frame(display.tenths() / 10.0);
        float top = (float) frame / FRAMES;
        float bottom = (float) (frame + 1) / FRAMES;
        pose.pushPose();
        pose.translate(BOARD_X, BOARD_Y, BOARD_Z);
        pose.mulPose(Axis.XP.rotationDegrees(BOARD_LEAN));
        pose.translate(0.0F, CHALK_UP, CHALK_OUT);
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucent(chalk(display.project())));
        float w = CHALK_WIDTH / 2.0F;
        float h = CHALK_HEIGHT / 2.0F;
        corner(out, pose, -w, -h, 0.0F, bottom, light);
        corner(out, pose, w, -h, 1.0F, bottom, light);
        corner(out, pose, w, h, 1.0F, top, light);
        corner(out, pose, -w, h, 0.0F, top, light);
        pose.popPose();
    }

    private static void corner(VertexConsumer out, PoseStack pose, float x, float y, float u, float v, int light) {
        out.addVertex(pose.last(), x, y, 0.0F).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose.last(), 0.0F, 0.0F, 1.0F);
    }

    /** The board reaches higher than the block. */
    @Override
    public AABB getRenderBoundingBox(ResearchLabBlockEntity lab) {
        BlockPos pos = lab.getBlockPos();
        return new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1.0D, pos.getY() + 1.5D, pos.getZ() + 1.0D);
    }
}
