package com.wrights.client;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import com.wrights.block.BasicAssemblerBlock;
import com.wrights.block.BasicAssemblerBlockEntity;
import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.item.WrightItem;
import com.wrights.recipe.AssemblerRecipe;

/**
 * The Basic Assembler: the bench, the wright on its clamps, the parts lying on the mat, and the arm that fetches them one
 * by one ({@link BenchArm}). A part in the hand is drawn from where the hand is, so the two never come apart.
 */
public class BasicAssemblerRenderer implements BlockEntityRenderer<BasicAssemblerBlockEntity> {
    /** Start of every bone name in the model. */
    static final String BONE = "basic_assembler_";
    /** Degrees the crank turns a second while the bench works. */
    private static final float CRANK_SPEED = 220.0F;

    /** Block light on the wright while something is soldered on it. */
    private static final int WELD_LIGHT = 14;

    public BasicAssemblerRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(BasicAssemblerBlockEntity bench, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        DroneMesh mesh = DroneMeshes.basicAssembler();
        if (mesh == null) {
            return;
        }
        Direction facing = bench.getBlockState().hasProperty(BasicAssemblerBlock.FACING)
                ? bench.getBlockState().getValue(BasicAssemblerBlock.FACING) : Direction.SOUTH;
        float seconds = ((bench.getLevel() == null ? 0 : bench.getLevel().getGameTime() % 24000L) + partialTick) / 20.0F;
        float progress = bench.progress(partialTick);
        Loadout old = bench.upgrading();
        AssemblerRecipe recipe = bench.make().making();
        BenchJob job = bench.working() && recipe == null ? new BenchJob(old == null ? 0 : old.chassis(), bench.target(), progress) : null;
        BenchMake make = bench.working() && recipe != null ? new BenchMake(recipe.takes().size(), progress) : null;

        pose.pushPose();
        // The model's front faces south.
        pose.translate(0.5F, 0.0F, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(-quarterTurns(facing) * 90.0F));
        pose.translate(-0.5F, 0.0F, -0.5F);
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);

        DroneDraw draw = new DroneDraw(seconds);
        if (make == null) {
            parts(bench, job, draw, pose, seconds, light);
        }
        float[] tip = make != null ? make.tip() : job == null ? BenchArm.home() : job.tip();
        boolean busy = make != null || job != null && job.busy();

        DroneMesh.Pose p = mesh.pose();
        float[] turns = BenchArm.turns(BenchArm.angles(tip), busy ? 1.0F : ease(bench.raised(partialTick)));
        p.rotate(mesh.bone(BONE + "arm"), 0.0F, turns[0], 0.0F);
        p.rotate(mesh.bone(BONE + "arm_upper"), turns[1], 0.0F, 0.0F);
        p.rotate(mesh.bone(BONE + "arm_fore"), turns[2], 0.0F, 0.0F);
        // The clamps are built square to the bench; the wright stands askew on it, and they with it.
        p.rotate(mesh.bone(BONE + "clamps"), 0.0F, (float) Math.toDegrees(BenchLayout.YAW), 0.0F);
        float[] hand = BenchArm.rolled(turns[3], job == null ? 0.0F : job.roll());
        p.rotate(mesh.bone(BONE + "arm_hand"), hand[0], hand[1], hand[2]);
        p.hide(mesh.bone(BONE + (bench.working() ? "lamp_unlit" : "lamp_lit")));
        if (bench.working()) {
            p.rotate(mesh.bone(BONE + "crank"), seconds * CRANK_SPEED % 360.0F, 0.0F, 0.0F);
        }
        mesh.draw(draw, pose, p, light);
        pose.popPose();
        draw.flush(buffers);

        if (job != null && job.soldering() || make != null && make.soldering()) {
            light = LightTexture.pack(Math.max(LightTexture.block(light), WELD_LIGHT), LightTexture.sky(light));
        }
        if (job != null && job.upgrades()) {
            pose.pushPose();
            pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
            BenchLayout.stand(pose, job.turn(), job.tier());
            BenchUpgrade.onWright(draw, pose, progress, job.old(), job.tier(), seconds, light);
            pose.popPose();
            draw.flush(buffers);
        }
        Loadout shown = make != null || job != null && job.upgrades() ? null : shown(bench, progress);
        if (shown != null) {
            AssemblyPlan.Turn turn = job != null ? job.turn() : BenchLayout.ON_ITS_FEET;
            pose.pushPose();
            pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
            BenchLayout.stand(pose, turn, shown.chassis());
            // render() draws a block-sized wright.
            pose.scale(16.0F, 16.0F, 16.0F);
            WrightModel.render(pose, buffers, shown, new WrightModel.State(seconds, 0.0F, 0.0F, ItemStack.EMPTY,
                    bench.getLevel(), 0), light);
            pose.popPose();
        }
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        if (make != null) {
            for (int i = 0; i < make.count(); i++) {
                Vector3f top = make.ingredient(i);
                if (top != null) {
                    item(bench, recipe.takes().get(i), top.sub(0.0F, BenchMake.THICK, 0.0F), make.size(i), pose, buffers, light);
                }
            }
            item(bench, recipe.makes(), BenchMake.middle(), make.work(), pose, buffers, light);
        } else if (shown == null && job == null) {
            item(bench, bench.make().displayed(), BenchMake.middle(), BenchMake.WORK, pose, buffers, light);
        }
        if (job != null || make != null) {
            // Last, so it lies over the wright and the bench.
            BenchLamp.draw(pose.last(), buffers, ease(bench.raised(partialTick)));
            if (make != null) {
                weld(make, bench.ticks(), pose, buffers, quarterTurns(facing));
            } else {
                weld(job, bench.ticks(), pose, buffers, quarterTurns(facing));
            }
        }
        pose.popPose();
    }

    /** An item lying flat, with the middle of its underside there. */
    private static void item(BasicAssemblerBlockEntity bench, ItemStack stack, Vector3f under, float size, PoseStack pose, MultiBufferSource buffers, int light) {
        if (stack.isEmpty() || size < 0.02F) {
            return;
        }
        var items = Minecraft.getInstance().getItemRenderer();
        // A block is drawn half as wide as a flat item, and as high as it is wide.
        boolean block = items.getModel(stack, bench.getLevel(), null, 0).isGui3d();
        pose.pushPose();
        pose.translate(under.x, under.y + size * (block ? 0.25F : 0.035F), under.z);
        pose.mulPose(Axis.YP.rotation(BenchLayout.YAW));
        pose.scale(size, size, size);
        pose.mulPose(Axis.XP.rotationDegrees(90.0F));
        items.renderStatic(stack, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, bench.getLevel(), 0);
        pose.popPose();
    }

    /** The wright on the clamps, or null when they are empty. */
    @Nullable
    private static Loadout shown(BasicAssemblerBlockEntity bench, float progress) {
        if (bench.working()) {
            return AssemblyPlan.shown(bench.target(), progress, false);
        }
        ItemStack wright = bench.displayed();
        if (!wright.isEmpty()) {
            return WrightItem.parts(wright);
        }
        int chassis = BasicAssemblerBlockEntity.tierIn(bench.items(), PartSlot.CHASSIS);
        // An upgrade kit lies beside the clamps.
        return chassis == WrightTier.SCOUT ? new Loadout(Loadout.EMPTY, Loadout.EMPTY, Loadout.EMPTY, chassis) : null;
    }

    /** Draws the parts that are not on the wright yet. */
    private static void parts(BasicAssemblerBlockEntity bench, @Nullable BenchJob job, DroneDraw draw, PoseStack pose, float seconds, int light) {
        int now = job == null ? -1 : job.now();
        int kit = BasicAssemblerBlockEntity.tierIn(bench.items(), PartSlot.CHASSIS);
        if (job == null && kit > WrightTier.SCOUT) {
            BenchUpgrade.kit(draw, pose, kit, 1.0F, light);
        } else if (job != null && job.upgrades()) {
            BenchUpgrade.beside(draw, pose, job.progress(), job.old(), job.tier(), seconds, light);
        }
        for (int part = 0; part < BenchArm.PARTS; part++) {
            PartSlot slot = BenchLayout.slot(part);
            int tier = job != null ? job.tier() : BasicAssemblerBlockEntity.tierIn(bench.items(), slot);
            BenchLayout.Place place = tier <= 0 ? null : BenchLayout.place(part, tier);
            if (place == null) {
                continue;
            }
            Vector3f at = place.lying();
            if (part == now && job.step() >= AssemblyPlan.FETCHED) {
                at = BenchArm.point(job.tip());
            }
            if (job != null ? job.inPlace(part)
                    : bench.items().getStackInSlot(BasicAssemblerBlockEntity.PARTS + slot.ordinal()).getCount() <= BenchLayout.rotor(part)) {
                continue;
            }
            pose.pushPose();
            pose.translate(at.x - place.grip().x, at.y - place.grip().y, at.z - place.grip().z);
            // As it sits on the wright, which is on its back for the Fabricator Head.
            BenchLayout.stand(pose, part == BenchArm.FABRICATOR ? BenchLayout.ON_ITS_BACK : BenchLayout.ON_ITS_FEET, tier);
            WrightModel.part(draw, pose, slot, tier, BenchLayout.rotor(part), seconds, light);
            pose.popPose();
        }
    }

    /** The weld of the part that is, or just was, soldered on. */
    private static void weld(BenchJob job, int ticks, PoseStack pose, MultiBufferSource buffers, int quarters) {
        float share = BenchWeld.LIFE * 20.0F / ticks;
        float seconds = ticks / 20.0F;
        for (int part = 0; part < job.parts(); part++) {
            float begins = job.solderBegins(part);
            float ends = job.solderEnds(part);
            BenchLayout.Place place = job.progress() >= begins && job.progress() < ends + share ? BenchJob.place(part, job.tier()) : null;
            if (place != null) {
                BenchWeld.draw(pose, buffers, place.solder(), (job.progress() - begins) * seconds, (ends - begins) * seconds, quarters);
            }
        }
    }

    private static void weld(BenchMake make, int ticks, PoseStack pose, MultiBufferSource buffers, int quarters) {
        float seconds = ticks / 20.0F;
        for (int i = 0; i < make.count(); i++) {
            float begins = make.solderBegins(i);
            float ends = make.solderEnds(i);
            if (make.progress() >= begins && (make.progress() - ends) * seconds < BenchWeld.LIFE) {
                BenchWeld.draw(pose, buffers, BenchMake.solder(), (make.progress() - begins) * seconds, (ends - begins) * seconds, quarters);
            }
        }
    }

    private static float ease(float t) {
        return t * t * (3.0F - 2.0F * t);
    }

    static int quarterTurns(Direction facing) {
        return switch (facing) {
            case WEST -> 1;
            case NORTH -> 2;
            case EAST -> 3;
            default -> 0;
        };
    }

    /** The arm reaches over the block's edges. */
    @Override
    public AABB getRenderBoundingBox(BasicAssemblerBlockEntity bench) {
        return new AABB(bench.getBlockPos()).inflate(0.5);
    }
}
