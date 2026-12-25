package com.wrights.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wrights.client.CellPlan.Kind;
import com.wrights.client.CellPlan.Piece;
import com.wrights.drone.PartSlot;

/** Draws the wright in an Advanced Assembler, and the parts on their way on or off it. */
final class CellDraw {
    private CellDraw() {
    }

    /**
     * What is on the wright now, in chassis pixels.
     *
     * @param bare without the parts whose hand has not let go yet
     */
    static void onWright(DroneDraw draw, PoseStack pose, CellPlan plan, float progress, boolean bare, double seconds, int light) {
        boolean skinned = plan.old == 0;
        boolean closed = true;
        for (Piece piece : plan.pieces) {
            boolean on = piece.on(progress);
            if (on && !(bare && held(plan, piece, progress))) {
                piece(draw, pose, plan, piece, seconds, light);
            }
            skinned |= piece.kind() == Kind.OLD_BODY && on;
            closed &= on || piece.kind() != Kind.LEFT && piece.kind() != Kind.RIGHT && piece.kind() != Kind.HOOD;
        }
        if (plan.old == 0) {
            DroneMesh body = DroneMeshes.get(plan.tier, DroneMeshes.BODY);
            if (body != null) {
                body.draw(draw, pose, body.pose(), light);
            }
        }
        DroneMesh frame = DroneMeshes.frame();
        if (!skinned && !closed && frame != null) {
            frame.draw(draw, pose, frame.pose(), light);
        }
    }

    /** Whether a hand still has hold of a new part that is in its place. */
    private static boolean held(CellPlan plan, Piece piece, float progress) {
        return !piece.kind().old() && plan.welds.stream().anyMatch(w -> w.begins() > piece.third() - 0.001F && w.begins() < piece.third() + 0.045F && progress < w.ends() + 0.005F);
    }

    /** The parts in the hands and in the teleport, in the block's pixels. */
    static void loose(DroneDraw draw, PoseStack pose, CellPlan plan, float progress, double seconds, int light) {
        for (Piece piece : plan.pieces) {
            if (piece.loose(progress)) {
                pose.pushPose();
                pose.mulPose(plan.loose(piece, progress));
                piece(draw, pose, plan, piece, seconds, light);
                pose.popPose();
            }
        }
    }

    private static void piece(DroneDraw draw, PoseStack pose, CellPlan plan, Piece piece, double seconds, int light) {
        switch (piece.kind()) {
            case ROTOR -> WrightModel.part(draw, pose, PartSlot.ROTOR, plan.tier, piece.rotor(), seconds, light);
            case CORE -> WrightModel.part(draw, pose, PartSlot.CORE, plan.tier, 0, seconds, light);
            case HEAD -> WrightModel.part(draw, pose, PartSlot.FABRICATOR, plan.tier, 0, seconds, light);
            case OLD_CORE -> WrightModel.part(draw, pose, PartSlot.CORE, plan.old, 0, seconds, light);
            case OLD_HEAD -> WrightModel.part(draw, pose, PartSlot.FABRICATOR, plan.old, 0, seconds, light);
            case ITEM -> {
                // An item is drawn by the game (see AdvancedAssemblerRenderer).
            }
            case BODY -> {
                DroneMesh body = DroneMeshes.get(plan.tier, DroneMeshes.BODY);
                if (body != null) {
                    body.draw(draw, pose, body.pose(), light);
                }
            }
            case OLD_BODY -> BenchUpgrade.body(draw, pose, plan.old, seconds, light);
            case LEFT, RIGHT, HOOD -> {
                DroneMesh skin = DroneMeshes.get(plan.tier, DroneMeshes.SKIN);
                if (skin != null) {
                    skin.drawBone(draw, pose, skin.pose(), BenchUpgrade.PIECES[piece.kind().ordinal() - Kind.LEFT.ordinal()], light);
                }
            }
        }
    }
}
