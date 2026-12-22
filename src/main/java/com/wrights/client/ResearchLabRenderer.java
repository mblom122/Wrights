package com.wrights.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import com.wrights.block.ResearchLabBlock;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.drone.Loadout;
import com.wrights.item.ModItems;

/**
 * The Research Lab's Holo-Forge: a see-through hologram of a wright over the projector, the light cone and scan ring
 * under it, the three small hologram blocks floating in the side window, and the sample canisters lying in the
 * Analysis Bay. The lab itself is the block model.
 */
public class ResearchLabRenderer implements BlockEntityRenderer<ResearchLabBlockEntity> {
    /** Projector centre and lens height in model pixels, with the bay to the south (art/tools research lab build). */
    private static final float PROJECTOR_X = 7.6F;
    private static final float PROJECTOR_Z = 7.4F;
    /** Where the hologram wright's lowest point floats, and its size against a flying wright's chassis. */
    private static final float HOLOGRAM_FLOOR = 14.6F;
    private static final float HOLOGRAM_SCALE = 0.72F;
    /** Where a canister lies in the bay cradles: its centre, the front row first, and its size. */
    private static final float CANISTER_X = 10.2F;
    private static final float CANISTER_Y = 4.19F;
    private static final float[] CANISTER_ROWS = {14.25F, 11.75F};
    private static final float CANISTER_SCALE = 0.38F;
    /** Height of the canister model's middle, along its length. */
    private static final float CANISTER_MIDDLE = 7.95F;
    /** How far the side window's hologram blocks rise and fall, in model pixels. */
    private static final float CELL_BOB = 0.14F;

    private static final int HOLO = 0x6AE4FF;

    public ResearchLabRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(ResearchLabBlockEntity lab, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Direction facing = lab.getBlockState().hasProperty(ResearchLabBlock.FACING) ? lab.getBlockState().getValue(ResearchLabBlock.FACING) : Direction.SOUTH;
        float seconds = (lab.getLevel() == null ? 0 : lab.getLevel().getGameTime() % 24000L) / 20.0F + partialTick / 20.0F;
        boolean working = lab.shownWorking();

        pose.pushPose();
        // The model's bay faces south; turn it the way the blockstate turns the model.
        pose.translate(0.5F, 0.0F, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(-quarterTurns(facing) * 90.0F));
        pose.translate(-0.5F, 0.0F, -0.5F);

        float flicker = 0.92F + 0.08F * Mth.sin(seconds * 23.0F) * Mth.sin(seconds * 7.3F);
        float strength = (working ? 1.0F : 0.55F) * flicker;

        PartModels.renderGlow(pose, buffers, PartModels.LAB_BEAM, argb(strength * 0.85F, 0xFFFFFF));
        pose.pushPose();
        pose.translate(PROJECTOR_X / 16.0F, 0.0F, PROJECTOR_Z / 16.0F);
        pose.mulPose(Axis.YP.rotationDegrees(seconds * (working ? 40.0F : 15.0F)));
        pose.translate(-PROJECTOR_X / 16.0F, 0.0F, -PROJECTOR_Z / 16.0F);
        PartModels.renderGlow(pose, buffers, PartModels.LAB_SCAN, argb(strength, 0xFFFFFF));
        pose.popPose();

        cells(pose, buffers, seconds, working);
        hologram(lab, pose, buffers, seconds, strength, working);
        int samples = lab.shownSamples();
        for (int i = 0; i < samples; i++) {
            canister(lab, pose, buffers, light, CANISTER_ROWS[i]);
        }
        pose.popPose();
    }

    /** The three small hologram blocks in the side window, each floating and pulsing a little out of step. */
    private static void cells(PoseStack pose, MultiBufferSource buffers, float seconds, boolean working) {
        for (int i = 0; i < PartModels.LAB_CELLS.size(); i++) {
            float phase = seconds * 1.4F + i * 2.1F;
            float alpha = (working ? 1.0F : 0.7F) * (0.86F + 0.14F * Mth.sin(phase * 1.7F));
            pose.pushPose();
            pose.translate(0.0F, CELL_BOB * Mth.sin(phase) / 16.0F, 0.0F);
            PartModels.renderGlow(pose, buffers, PartModels.LAB_CELLS.get(i), argb(alpha, 0xFFFFFF));
            pose.popPose();
        }
    }

    /** A full wright of the tier being researched, turning slowly over the lens. */
    private static void hologram(ResearchLabBlockEntity lab, PoseStack pose, MultiBufferSource buffers, float seconds, float strength,
            boolean working) {
        int tier = lab.shownTier();
        Loadout parts = new Loadout(tier, tier, tier, tier);
        float bob = Mth.sin(seconds * 1.6F) * 0.25F;
        pose.pushPose();
        pose.translate(PROJECTOR_X / 16.0F, (HOLOGRAM_FLOOR + bob) / 16.0F, PROJECTOR_Z / 16.0F);
        pose.mulPose(Axis.YP.rotationDegrees(seconds * (working ? 30.0F : 12.0F)));
        pose.scale(HOLOGRAM_SCALE, HOLOGRAM_SCALE, HOLOGRAM_SCALE);
        pose.translate(-0.5F, -WrightModel.BOTTOM / 16.0F, -0.5F);
        WrightModel.State state = new WrightModel.State(seconds, seconds * (working ? 900.0F : 300.0F), 0.0F, ItemStack.EMPTY,
                lab.getLevel(), lab.getBlockPos().hashCode());
        WrightModel.renderHologram(pose, buffers, parts, state, argb(0.45F + 0.55F * strength, HOLO));
        pose.popPose();
    }

    /** A Research Sample lying across the bay cradles in the row at {@code z}, its length along the bay. */
    private static void canister(ResearchLabBlockEntity lab, PoseStack pose, MultiBufferSource buffers, int light, float z) {
        BlockPos pos = lab.getBlockPos();
        pose.pushPose();
        pose.translate(CANISTER_X / 16.0F, CANISTER_Y / 16.0F, z / 16.0F);
        pose.mulPose(Axis.ZP.rotationDegrees(90.0F));
        pose.scale(CANISTER_SCALE, CANISTER_SCALE, CANISTER_SCALE);
        // The item renderer puts the model's centre at the origin; the canister's own middle is a little lower.
        pose.translate(0.0F, (8.0F - CANISTER_MIDDLE) / 16.0F, 0.0F);
        Minecraft.getInstance().getItemRenderer().renderStatic(new ItemStack(ModItems.RESEARCH_SAMPLE.get()), ItemDisplayContext.NONE,
                light, OverlayTexture.NO_OVERLAY, pose, buffers, lab.getLevel(), (int) pos.asLong() + (int) z);
        pose.popPose();
    }

    /** Matches the blockstate: south 0, west 90, north 180, east 270 degrees clockwise from above. */
    private static int quarterTurns(Direction facing) {
        return switch (facing) {
            case WEST -> 1;
            case NORTH -> 2;
            case EAST -> 3;
            default -> 0;
        };
    }

    private static int argb(float alpha, int rgb) {
        return (Mth.clamp(Math.round(alpha * 255.0F), 0, 255) << 24) | (rgb & 0xFFFFFF);
    }

    /** The hologram reaches about 1.4 blocks up. */
    @Override
    public AABB getRenderBoundingBox(ResearchLabBlockEntity lab) {
        BlockPos pos = lab.getBlockPos();
        return new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1.0D, pos.getY() + 1.5D, pos.getZ() + 1.0D);
    }
}
