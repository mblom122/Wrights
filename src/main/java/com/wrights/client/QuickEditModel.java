package com.wrights.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;
import com.wrights.blueprint.ShapeMaterials;
import com.wrights.blueprint.Shapes;
import com.wrights.platform.client.Scene;
import com.wrights.platform.client.Layers;

/** The quick settings hologram: what the tool would build now, in the chosen blocks, turning slowly. */
final class QuickEditModel {
    /** Seen from a little above, the same angle the platforms are drawn at. */
    private static final float PITCH = 25F;
    static final float DEGREES_PER_SECOND = 14F;
    /** A small shape stays a small shape instead of filling the platform. */
    private static final float MAX_BLOCK = 16F;
    /** To me has no length of its own; it runs from the player to the block aimed at. */
    private static final int TO_ME_LENGTH = 8;

    private static List<Object> shownKey;
    private static QuickEditModel shown;

    private final List<WrightsClientState.Ghost> ghosts;
    /** Open block sides, twelve numbers each: the outline that glows. */
    private final List<float[]> faces;
    private final Shapes.Bounds box;

    private QuickEditModel(List<WrightsClientState.Ghost> ghosts, List<float[]> faces, Shapes.Bounds box) {
        this.ghosts = ghosts;
        this.faces = faces;
        this.box = box;
    }

    /** Full size of the current Shape or Swap form. */
    static Shapes.Bounds shapeBounds(Shapes.Kind kind) {
        return shapeBounds(kind, 0);
    }

    /** @param turn quarter turns */
    static Shapes.Bounds shapeBounds(Shapes.Kind kind, int turn) {
        return Shapes.bounds(kind, BlockPos.ZERO, WrightsClientConfig.SHAPE_SIZE.get(), WrightsClientConfig.SHAPE_HEIGHT.get(),
                WrightsClientConfig.SHAPE_THICKNESS.get(), hollow(), WrightsClientConfig.SHAPE_PLANE.get(), Shapes.clampYaw(turn));
    }

    /** The current Shape or Swap form, or null when no materials are chosen. */
    static QuickEditModel shape(Shapes.Kind kind) {
        return shape(kind, 0);
    }

    static QuickEditModel shape(Shapes.Kind kind, int turn) {
        Shapes.Bounds full = shapeBounds(kind, turn);
        int longest = Math.max(full.sizeX(), Math.max(full.sizeY(), full.sizeZ()));
        int size = QuickEditPreview.cap(WrightsClientConfig.SHAPE_SIZE.get(), longest);
        int height = QuickEditPreview.cap(WrightsClientConfig.SHAPE_HEIGHT.get(), longest);
        int thickness = QuickEditPreview.cap(WrightsClientConfig.SHAPE_THICKNESS.get(), longest);
        boolean hollow = hollow();
        int plane = WrightsClientConfig.SHAPE_PLANE.get();
        int yaw = Shapes.clampYaw(turn);
        return of(List.of(kind, size, height, thickness, hollow, plane, yaw), false,
                () -> Shapes.blocks(kind, BlockPos.ZERO, size, height, thickness, hollow, plane, yaw));
    }

    private static List<Object> countedKey;
    private static long counted;

    /** Blocks in the shape at its full size, or -1 when it is too big to count for each change. */
    static long count(Shapes.Kind kind, int turn) {
        int size = Shapes.clampSize(WrightsClientConfig.SHAPE_SIZE.get());
        int height = Shapes.clampHeight(WrightsClientConfig.SHAPE_HEIGHT.get());
        int thickness = Shapes.clampHeight(WrightsClientConfig.SHAPE_THICKNESS.get());
        int plane = WrightsClientConfig.SHAPE_PLANE.get();
        List<Object> key = List.of(kind, size, height, thickness, hollow(), plane, turn);
        if (!key.equals(countedKey)) {
            counted = Shapes.scanVolume(kind, size, height, thickness) > WrightsConfig.shapePreviewListCap() ? -1
                    : Shapes.blocks(kind, BlockPos.ZERO, size, height, thickness, hollow(), plane, Shapes.clampYaw(turn)).size();
            countedKey = key;
        }
        return counted;
    }

    /** The rock that is dug out, as a solid piece. */
    static QuickEditModel dug(int width, int height, int depth) {
        int longest = Math.max(width, Math.max(height, depth));
        int w = QuickEditPreview.cap(width, longest);
        int h = QuickEditPreview.cap(height, longest);
        int d = QuickEditPreview.cap(depth, longest);
        return of(List.of("dug", w, h, d), true, () -> box(new ArrayList<>(), 0, w, h, 0, d), rock(), ShapeMaterials.FillMode.RANDOM, 1);
    }

    static QuickEditModel dugStairs(int steps, int width, int height, boolean up) {
        int shown = Math.min(steps, QuickEditPreview.CAP);
        return of(List.of("dug_stairs", shown, width, height, up), true, () -> {
            List<BlockPos> cells = new ArrayList<>();
            for (int step = 0; step < shown; step++) {
                box(cells, up ? step : -step, width, height, step, step + 1);
            }
            return cells;
        }, rock(), ShapeMaterials.FillMode.RANDOM, 1);
    }

    private static List<ShapeMaterials.Entry> rock() {
        return List.of(new ShapeMaterials.Entry(net.minecraft.world.item.Items.STONE, 1));
    }

    private static List<BlockPos> box(List<BlockPos> cells, int floor, int width, int height, int from, int to) {
        for (int z = from; z < to; z++) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    cells.add(new BlockPos(x, floor + y, z));
                }
            }
        }
        return cells;
    }

    /** Bridge or Stairs, or null when no materials are chosen. */
    static QuickEditModel path() {
        int offset = WrightsClientConfig.placeBridgeOffset();
        int width = WrightsClientConfig.placeBridgeWidth();
        boolean stairs = WrightsClientConfig.placeStairsStyle();
        boolean up = WrightsClientConfig.placeStairsUp();
        return of(List.of("path", offset, width, stairs, up), true,
                () -> WrightsClientState.placePathCells(BlockPos.ZERO, Direction.SOUTH, offset, width, stairs, up));
    }

    static QuickEditModel toMe() {
        int width = WrightsClientConfig.placeBridgeWidth();
        int height = WrightsClientConfig.placeToMeHeight();
        return of(List.of("to_me", width, height), true, () -> {
            List<BlockPos> cells = new ArrayList<>();
            for (int along = 0; along < TO_ME_LENGTH; along++) {
                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) {
                        cells.add(new BlockPos(x, y, along));
                    }
                }
            }
            return cells;
        });
    }

    private static boolean hollow() {
        return WrightsClientConfig.SHAPE_HOLLOW.get() && WrightsConfig.allowShapeHollow();
    }

    private static QuickEditModel of(List<Object> form, boolean listOrder, Supplier<List<BlockPos>> cells) {
        List<ShapeMaterials.Entry> materials = ShapeMaterials.placeable(WrightsClientConfig.shapeMaterials());
        if (materials.isEmpty()) {
            return null;
        }
        return of(form, listOrder, cells, materials, WrightsClientConfig.shapeFillMode(), WrightsClientConfig.SHAPE_ORDER_BATCH.get());
    }

    private static QuickEditModel of(List<Object> form, boolean listOrder, Supplier<List<BlockPos>> cells, List<ShapeMaterials.Entry> materials,
            ShapeMaterials.FillMode fill, int batch) {
        List<Object> key = List.of(form, materials, fill, batch);
        if (!key.equals(shownKey)) {
            shown = build(cells.get(), listOrder, materials, fill, batch);
            shownKey = key;
        }
        return shown;
    }

    private static QuickEditModel build(List<BlockPos> cells, boolean listOrder, List<ShapeMaterials.Entry> materials,
            ShapeMaterials.FillMode fill, int batch) {
        if (cells.isEmpty()) {
            return null;
        }
        List<BlockPos> outer = QuickEditPreview.outer(cells);
        int[] plan = QuickEditPreview.planIndexes(cells, outer, listOrder);
        Set<BlockPos> filled = new HashSet<>(cells);
        List<WrightsClientState.Ghost> ghosts = new ArrayList<>(outer.size());
        List<float[]> faces = new ArrayList<>();
        for (int i = 0; i < plan.length; i++) {
            BlockPos cell = outer.get(i);
            BlockState state = ShapeMaterials.planAt(materials, fill, batch, QuickEditPreview.SEED, plan[i]);
            ghosts.add(new WrightsClientState.Ghost(cell.getX(), cell.getY(), cell.getZ(), 1F, 1F, 1F, Block.getId(state)));
            for (Direction side : Direction.values()) {
                if (!filled.contains(cell.relative(side))) {
                    faces.add(face(cell, side));
                }
            }
        }
        return new QuickEditModel(ghosts, faces, new Shapes.Bounds(Shapes.origin(cells), Shapes.extent(cells)));
    }

    /** A saved blueprint, or null when there is nothing to see. */
    static QuickEditModel stored(List<WrightsClientState.Ghost> ghosts) {
        if (ghosts.isEmpty()) {
            return null;
        }
        List<BlockPos> cells = ghosts.stream().map(ghost -> new BlockPos(ghost.x(), ghost.y(), ghost.z())).toList();
        return new QuickEditModel(ghosts, List.of(), new Shapes.Bounds(Shapes.origin(cells), Shapes.extent(cells)));
    }

    /** Corners of one block side, counter-clockwise seen from outside. */
    private static float[] face(BlockPos cell, Direction side) {
        boolean out = side.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        int axis = side.getAxis().ordinal();
        int first = (axis + (out ? 1 : 2)) % 3;
        int second = (axis + (out ? 2 : 1)) % 3;
        float[] corners = new float[12];
        for (int i = 0; i < 4; i++) {
            float[] at = {cell.getX(), cell.getY(), cell.getZ()};
            at[axis] += out ? 1F : 0F;
            at[first] += i == 1 || i == 2 ? 1F : 0F;
            at[second] += i >= 2 ? 1F : 0F;
            System.arraycopy(at, 0, corners, i * 3, 3);
        }
        return corners;
    }

    /** Stands on the platform at {@code x, floor}, no wider than {@code radius} each way and no taller than {@code room}. */
    void draw(GuiGraphics graphics, float x, float floor, float radius, float room) {
        draw(graphics, x, floor, radius, room, (Util.getMillis() % 360000L) / 1000F * DEGREES_PER_SECOND % 360F);
    }

    void draw(GuiGraphics graphics, float x, float floor, float radius, float room, float yaw) {
        float around = (float) Math.hypot(box.sizeX(), box.sizeZ()) / 2F;
        double pitch = Math.toRadians(PITCH);
        float tall = (float) (box.sizeY() * Math.cos(pitch) + around * Math.sin(pitch));
        float scale = Math.min(MAX_BLOCK, Math.min(radius / around, room / tall));
        Scene.draw(graphics, x - around * scale - 4F, floor - tall * scale - 4F, around * scale * 2F + 8F, tall * scale + around * scale + 8F, Scene.Light.MODEL, (pose, buffers) -> {
            // A rim of light: the outline a little to every side, behind the blocks.
            for (int i = 0; i < (faces.isEmpty() ? 0 : 16); i++) {
                float away = i < 8 ? 2.6F : 1.3F;
                double angle = i * Math.PI / 4;
                outline(pose, buffers, x + (float) Math.cos(angle) * away, floor + (float) Math.sin(angle) * away, Scene.near(150F) - 130F + i, scale, yaw,
                        HoloDraw.alpha(HoloStyle.CYAN, i < 8 ? 0.10F : 0.22F));
            }
            buffers.endBatch();
            place(pose, x, floor, Scene.near(150F), scale, scale, yaw);
            BlueprintModelView.renderHere(pose, ghosts);
        });
    }

    private void outline(PoseStack pose, MultiBufferSource buffers, float x, float y, float z, float scale, float yaw, int color) {
        pose.pushPose();
        // Flattened, so all of it stays behind the blocks.
        place(pose, x, y, z, scale, 0.004F, yaw);
        VertexConsumer out = buffers.getBuffer(Layers.FLAT);
        for (float[] face : faces) {
            for (int i = 0; i < 12; i += 3) {
                out.addVertex(pose.last(), face[i], face[i + 1], face[i + 2]).setColor(color);
            }
        }
        pose.popPose();
    }

    private void place(PoseStack pose, float x, float floor, float z, float scale, float depth, float yaw) {
        pose.translate(x, floor, z);
        pose.scale(scale, -scale, depth);
        pose.mulPose(Axis.XP.rotationDegrees(PITCH));
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.translate(-(box.min().getX() + box.sizeX() / 2F), -box.min().getY(), -(box.min().getZ() + box.sizeZ() / 2F));
    }
}
