package com.wrights.block;

import java.util.List;

import org.jetbrains.annotations.Nullable;

/**
 * How a lab is built and where it shows its work, in model pixels with the front to the south. The renderers draw only
 * what is here.
 *
 * @param projector where the hologram of the project floats, null for a lab without one
 * @param samples   where each sample is, the first to fill first: its middle where it lies, its bottom where it stands
 * @param solid     the boxes to click and bump into: from x, y, z to x, y, z
 * @param baked     whether the lab itself is a block model, and not drawn by its renderer
 */
public record LabLook(@Nullable Projector projector, List<Spot> samples, List<double[]> solid, boolean baked) {
    /** Middle of the projector's lens, and the lowest a hologram reaches. */
    public record Projector(float x, float z, float floor) {
    }

    public record Spot(float x, float y, float z) {
    }

    /** The desk with the chalk board: desk, board, sample rack and microscope. */
    public static final LabLook BASIC = new LabLook(null, List.of(new Spot(2.125F, 10.85F, 10.0F), new Spot(5.475F, 10.85F, 10.0F)), List.of(
            new double[] {0.0, 0.0, 0.0, 16.0, 9.65, 16.0},
            new double[] {0.2, 9.65, 0.5, 15.8, 20.5, 2.6},
            new double[] {0.15, 9.65, 8.0, 7.45, 14.5, 12.0},
            new double[] {10.8, 9.65, 7.4, 14.6, 19.0, 12.0}), false);

    /** The Holo-Forge: body, back console, front console and projector. */
    public static final LabLook HOLO_FORGE = new LabLook(new Projector(7.6F, 7.4F, 14.6F),
            List.of(new Spot(10.3F, 4.68F, 13.75F), new Spot(10.3F, 4.68F, 10.1F)), List.of(
            new double[] {0.0, 0.0, 0.0, 16.0, 11.0, 16.0},
            new double[] {0.3, 11.0, 0.3, 11.4, 14.3, 3.2},
            new double[] {8.0, 11.0, 11.6, 14.4, 12.6, 15.3},
            new double[] {3.3, 11.0, 3.1, 11.9, 12.3, 11.7}), true);
}
