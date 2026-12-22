package com.wrights.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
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
 * under it, the three small hologram blocks floating in the side window, and the sample canisters in the Analysis Bay,
 * which roll and get scanned while the lab works. The lab itself is the block model.
 */
public class ResearchLabRenderer implements BlockEntityRenderer<ResearchLabBlockEntity> {
    /** Projector centre and lens height in model pixels, with the bay to the south (art/tools research lab build). */
    private static final float PROJECTOR_X = 7.6F;
    private static final float PROJECTOR_Z = 7.4F;
    /** Where the hologram wright's lowest point floats, and its size against a flying wright's chassis. */
    private static final float HOLOGRAM_FLOOR = 14.6F;
    private static final float HOLOGRAM_SCALE = 0.72F;
    /** Where a canister lies in the bay's two holders, one behind the other: its centre, the front one first, and its size. */
    private static final float CANISTER_X = 10.3F;
    private static final float CANISTER_Y = 4.68F;
    private static final float[] CANISTER_Z = {13.75F, 10.1F};
    private static final float CANISTER_SCALE = 0.54F;
    /** Height of the canister model's middle, along its length. */
    private static final float CANISTER_MIDDLE = 7.95F;
    /** How fast a canister being worked on rolls. */
    private static final float CANISTER_DEGREES_PER_SECOND = 70.0F;
    /** The scan ring round a canister, in the canister model's pixels: the glass's middle, how far it sweeps, its size. */
    private static final float RING_MIDDLE = 7.7F;
    private static final float RING_SWEEP = 2.9F;
    private static final float RING_RADIUS = 2.9F;
    private static final float RING_CORE = 0.18F;
    private static final float RING_FADE = 1.1F;
    private static final int RING_SIDES = 16;
    /** How far the side window's hologram blocks rise and fall, in model pixels. */
    private static final float CELL_BOB = 0.14F;

    private static final int HOLO = 0x6AE4FF;
    private static final int SCAN = 0xB4F4FF;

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
        for (int holder = 0; holder < CANISTER_Z.length; holder++) {
            canister(lab, pose, buffers, light, holder, partialTick);
        }
        if (lab.shownScan(partialTick) > 0.0F) {
            // The tubes have to be on screen before the light that shines over them, or it cuts them away.
            if (buffers instanceof MultiBufferSource.BufferSource source) {
                source.endBatch(Sheets.translucentCullBlockSheet());
            }
            for (int holder = 0; holder < CANISTER_Z.length; holder++) {
                scanRing(lab, pose, buffers, holder, partialTick);
            }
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

    /**
     * A Research Sample across its holder, its length along the bay. While the lab works it rolls, the
     * two of them opposite ways.
     */
    private static void canister(ResearchLabBlockEntity lab, PoseStack pose, MultiBufferSource buffers, int light, int holder, float partialTick) {
        float shown = lab.shownSample(holder, partialTick);
        if (shown <= 0.0F) {
            return;
        }
        float way = holder == 0 ? 1.0F : -1.0F;
        pose.pushPose();
        toHolder(pose, holder, shown);
        pose.mulPose(Axis.YP.rotationDegrees(way * lab.shownTurning(partialTick) * CANISTER_DEGREES_PER_SECOND % 360.0F));
        // The item renderer puts the model's centre at the origin; the canister's own middle is a little lower.
        pose.translate(0.0F, (8.0F - CANISTER_MIDDLE) / 16.0F, 0.0F);
        Minecraft.getInstance().getItemRenderer().renderStatic(new ItemStack(ModItems.RESEARCH_SAMPLE.get()), ItemDisplayContext.NONE,
                light, OverlayTexture.NO_OVERLAY, pose, buffers, lab.getLevel(), holder);
        pose.popPose();
    }

    /** Moves to the middle of a holder's canister, its length up, in the canister model's scale. */
    private static void toHolder(PoseStack pose, int holder, float shown) {
        float scale = CANISTER_SCALE * shown;
        pose.translate(CANISTER_X / 16.0F, CANISTER_Y / 16.0F, CANISTER_Z[holder] / 16.0F);
        pose.mulPose(Axis.ZP.rotationDegrees(90.0F));
        pose.scale(scale, scale, scale);
    }

    /** A bright band round a canister, sweeping back and forth over the glass and trailing light behind it. */
    private static void scanRing(ResearchLabBlockEntity lab, PoseStack pose, MultiBufferSource buffers, int holder, float partialTick) {
        float shown = lab.shownSample(holder, partialTick);
        if (shown <= 0.0F) {
            return;
        }
        float strength = lab.shownScan(partialTick) * shown;
        float phase = lab.shownTurning(partialTick) * 1.9F + holder * Mth.HALF_PI;
        float y = RING_MIDDLE - CANISTER_MIDDLE + RING_SWEEP * Mth.sin(phase);
        float going = Mth.cos(phase);
        pose.pushPose();
        toHolder(pose, holder, shown);
        VertexConsumer out = buffers.getBuffer(RenderType.lightning());
        int bright = argb(0.75F * strength, SCAN);
        int clear = argb(0.0F, SCAN);
        float up = RING_FADE * (0.35F + 0.65F * Math.max(0.0F, -going));
        float down = RING_FADE * (0.35F + 0.65F * Math.max(0.0F, going));
        band(out, pose, y - RING_CORE - down, y - RING_CORE, clear, bright);
        band(out, pose, y - RING_CORE, y + RING_CORE, bright, bright);
        band(out, pose, y + RING_CORE, y + RING_CORE + up, bright, clear);
        pose.popPose();
    }

    /** One strip of the ring from {@code y0} up to {@code y1}, facing out. */
    private static void band(VertexConsumer out, PoseStack pose, float y0, float y1, int color0, int color1) {
        for (int i = 0; i < RING_SIDES; i++) {
            float a = Mth.TWO_PI * i / RING_SIDES;
            float b = Mth.TWO_PI * (i + 1) / RING_SIDES;
            ringPoint(out, pose, a, y0, color0);
            ringPoint(out, pose, b, y0, color0);
            ringPoint(out, pose, b, y1, color1);
            ringPoint(out, pose, a, y1, color1);
        }
    }

    private static void ringPoint(VertexConsumer out, PoseStack pose, float angle, float y, int color) {
        out.addVertex(pose.last(), RING_RADIUS * Mth.sin(angle) / 16.0F, y / 16.0F, RING_RADIUS * Mth.cos(angle) / 16.0F).setColor(color);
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
