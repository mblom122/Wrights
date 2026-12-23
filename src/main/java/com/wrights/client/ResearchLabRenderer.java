package com.wrights.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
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

import com.wrights.block.LabLook;
import com.wrights.block.ResearchLabBlock;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.item.ModItems;
import com.wrights.research.ResearchNode;

/**
 * What moves in a lab, each where the block's {@link LabLook} has it. On the Research Lab's Holo-Forge: over the projector a see-through hologram of what is being researched right now, with
 * the light cone and scan ring under it. They are off while the lab is not working. Then the three small hologram blocks floating in the side window, and the sample canisters in the Analysis Bay,
 * which roll and get scanned while the lab works. A Resonance Crystal grows in front in the bay; the samples then keep to the back holder. The lab itself is the block model.
 */
public class ResearchLabRenderer implements BlockEntityRenderer<ResearchLabBlockEntity> {
    /** How high the label is, in blocks: over the hologram. */
    private static final float LABEL = 1.72F;
    private static final float HOLOGRAM_BOB = 0.25F;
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

    /** The lowest point of the crystal's item model. */
    private static final float CRYSTAL_FOOT = 0.65F;

    private static final int HOLO = 0x6AE4FF;
    private static final int SCAN = 0xB4F4FF;

    public ResearchLabRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(ResearchLabBlockEntity lab, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!(lab.getBlockState().getBlock() instanceof ResearchLabBlock block)) {
            return;
        }
        LabLook look = block.look();
        LabLook.Projector projector = look.projector();
        Direction facing = lab.getBlockState().hasProperty(ResearchLabBlock.FACING) ? lab.getBlockState().getValue(ResearchLabBlock.FACING) : Direction.SOUTH;
        float seconds = (lab.getLevel() == null ? 0 : lab.getLevel().getGameTime() % 24000L) / 20.0F + partialTick / 20.0F;
        boolean working = lab.shownWorking();
        LabLabel.draw(lab, LABEL, partialTick, pose, buffers);

        pose.pushPose();
        // The model's bay faces south; turn it the way the blockstate turns the model.
        pose.translate(0.5F, 0.0F, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(-quarterTurns(facing) * 90.0F));
        pose.translate(-0.5F, 0.0F, -0.5F);

        float flicker = 0.92F + 0.08F * Mth.sin(seconds * 23.0F) * Mth.sin(seconds * 7.3F);
        double now = (lab.getLevel() == null ? 0L : lab.getLevel().getGameTime()) + (double) partialTick;
        float on = lab.hologram().light(now) * flicker;
        if (projector != null && on > 0.0F) {
            PartModels.renderGlow(pose, buffers, PartModels.LAB_BEAM, argb(on * 0.85F, 0xFFFFFF));
            pose.pushPose();
            pose.translate(projector.x() / 16.0F, 0.0F, projector.z() / 16.0F);
            pose.mulPose(Axis.YP.rotationDegrees(seconds * 40.0F));
            pose.translate(-projector.x() / 16.0F, 0.0F, -projector.z() / 16.0F);
            PartModels.renderGlow(pose, buffers, PartModels.LAB_SCAN, argb(on, 0xFFFFFF));
            pose.popPose();
        }

        cells(pose, buffers, seconds, working);
        if (projector != null) {
            float toEyes = quarterTurns(facing) * 90.0F + 180.0F - Minecraft.getInstance().gameRenderer.getMainCamera().getYRot();
            hologram(lab.hologram().leaving(), projector, pose, buffers, seconds, lab.hologram().leavingStrength(now), flicker, toEyes);
            hologram(lab.hologram().project(), projector, pose, buffers, seconds, lab.hologram().strength(now), flicker, toEyes);
        }
        int holders = Math.min(ResearchLabBlockEntity.BAY_HOLDERS, look.samples().size());
        float place = lab.crystal() == null ? 0.0F : lab.crystal().shownPlace(now);
        for (int holder = 0; holder < holders; holder++) {
            canister(lab, look.samples().get(holder), pose, buffers, light, holder, shown(lab, holder, place, partialTick), partialTick);
        }
        if (lab.crystal() != null && look.crystal() != null) {
            crystal(lab, look.crystal(), lab.crystal().shownSize(now), pose, buffers, light);
        }
        if (lab.shownScan(partialTick) > 0.0F) {
            // The tubes have to be on screen before the light that shines over them, or it cuts them away.
            if (buffers instanceof MultiBufferSource.BufferSource source) {
                source.endBatch(Sheets.translucentCullBlockSheet());
            }
            for (int holder = 0; holder < holders; holder++) {
                scanRing(lab, look.samples().get(holder), pose, buffers, holder, shown(lab, holder, place, partialTick), partialTick);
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

    /** What is being researched, turning slowly over the lens. {@code shown} is how far it has faded in. */
    private static void hologram(ResearchNode node, LabLook.Projector projector, PoseStack pose, MultiBufferSource buffers, float seconds, float shown, float flicker,
            float toEyes) {
        if (node == null || shown <= 0.0F) {
            return;
        }
        // Never below the floor, however far it bobs.
        float middle = projector.floor() + HOLOGRAM_BOB + ResearchHologram.HEIGHT / 2.0F + HOLOGRAM_BOB * Mth.sin(seconds * 1.6F);
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        pose.translate(projector.x(), middle, projector.z());
        ResearchHologram.draw(node, pose, buffers, seconds, seconds * 30.0F % 360.0F, toEyes, argb((0.45F + 0.55F * flicker) * shown, HOLO));
        pose.popPose();
    }

    /** How much of a sample shows in a holder. {@code place} is how far a crystal has pushed the front one out, 0 to 1. */
    private static float shown(ResearchLabBlockEntity lab, int holder, float place, float partialTick) {
        float own = lab.shownSample(holder, partialTick);
        return holder == 0 ? own * (1.0F - place) : Math.max(own, lab.shownSample(0, partialTick) * place);
    }

    /** The Resonance Crystal on the bay's tray, {@code size} of full size. The bigger it is, the more it shines by itself. */
    private static void crystal(ResearchLabBlockEntity lab, LabLook.Spot spot, float size, PoseStack pose, MultiBufferSource buffers, int light) {
        if (size <= 0.0F) {
            return;
        }
        float scale = LabLook.CRYSTAL_SCALE * size;
        int shine = Math.round(Mth.lerp(size * size, LightTexture.block(light), 15.0F));
        pose.pushPose();
        pose.translate(spot.x() / 16.0F, spot.y() / 16.0F, spot.z() / 16.0F);
        pose.scale(scale, scale, scale);
        // The item renderer puts the model's centre at the origin; this puts its foot there.
        pose.translate(0.0F, (8.0F - CRYSTAL_FOOT) / 16.0F, 0.0F);
        Minecraft.getInstance().getItemRenderer().renderStatic(new ItemStack(ModItems.RESONANCE_CRYSTAL.get()), ItemDisplayContext.NONE,
                LightTexture.pack(shine, LightTexture.sky(light)), OverlayTexture.NO_OVERLAY, pose, buffers, lab.getLevel(), 0);
        pose.popPose();
    }

    /**
     * A Research Sample across its holder, its length along the bay. While the lab works it rolls, the
     * two of them opposite ways.
     */
    private static void canister(ResearchLabBlockEntity lab, LabLook.Spot spot, PoseStack pose, MultiBufferSource buffers, int light, int holder, float shown,
            float partialTick) {
        if (shown <= 0.0F) {
            return;
        }
        // One sample alone moves to the back holder when a crystal takes its place.
        int from = lab.shownSample(holder, partialTick) > 0.0F ? holder : 0;
        float way = holder == 0 ? 1.0F : -1.0F;
        pose.pushPose();
        toHolder(pose, spot, shown);
        pose.mulPose(Axis.YP.rotationDegrees(way * lab.shownTurning(partialTick) * CANISTER_DEGREES_PER_SECOND % 360.0F));
        // The item renderer puts the model's centre at the origin; the canister's own middle is a little lower.
        pose.translate(0.0F, (8.0F - CANISTER_MIDDLE) / 16.0F, 0.0F);
        Minecraft.getInstance().getItemRenderer().renderStatic(new ItemStack(ModItems.sample(lab.shownSampleAge(from))), ItemDisplayContext.NONE,
                light, OverlayTexture.NO_OVERLAY, pose, buffers, lab.getLevel(), holder);
        pose.popPose();
    }

    /** Moves to the middle of a holder's canister, its length up, in the canister model's scale. */
    private static void toHolder(PoseStack pose, LabLook.Spot spot, float shown) {
        float scale = CANISTER_SCALE * shown;
        pose.translate(spot.x() / 16.0F, spot.y() / 16.0F, spot.z() / 16.0F);
        pose.mulPose(Axis.ZP.rotationDegrees(90.0F));
        pose.scale(scale, scale, scale);
    }

    /** A bright band round a canister, sweeping back and forth over the glass and trailing light behind it. */
    private static void scanRing(ResearchLabBlockEntity lab, LabLook.Spot spot, PoseStack pose, MultiBufferSource buffers, int holder, float shown,
            float partialTick) {
        if (shown <= 0.0F) {
            return;
        }
        float strength = lab.shownScan(partialTick) * shown;
        float phase = lab.shownTurning(partialTick) * 1.9F + holder * Mth.HALF_PI;
        float y = RING_MIDDLE - CANISTER_MIDDLE + RING_SWEEP * Mth.sin(phase);
        float going = Mth.cos(phase);
        pose.pushPose();
        toHolder(pose, spot, shown);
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
    static int quarterTurns(Direction facing) {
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

    /** The hologram reaches about 1.4 blocks up. No lab's model may be higher than 1.5. */
    @Override
    public AABB getRenderBoundingBox(ResearchLabBlockEntity lab) {
        BlockPos pos = lab.getBlockPos();
        return new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1.0D, pos.getY() + 1.5D, pos.getZ() + 1.0D);
    }
}
