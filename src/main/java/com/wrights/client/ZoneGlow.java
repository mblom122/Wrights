package com.wrights.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Places with a name, outlined in the world for a few seconds and seen through everything. Any list can show its rows with it. */
final class ZoneGlow {
    static final long MILLIS = 5000;
    /** Far off, names lie on top of each other, so only the nearest have one. */
    private static final int NAMES = 24;
    private static final float RED = 1.0F;
    private static final float GREEN = 0.86F;
    private static final float BLUE = 0.25F;

    private record Zone(String dimension, List<AABB> boxes, AABB whole, Component name, long until) {
    }

    private static final Map<Object, Zone> ZONES = new HashMap<>();

    private ZoneGlow() {
    }

    /** Outlines those boxes from now on. Asked for again, it starts afresh. */
    static void show(Object id, String dimension, List<AABB> boxes, Component name) {
        if (!boxes.isEmpty()) {
            AABB whole = boxes.stream().reduce(AABB::minmax).orElseThrow();
            ZONES.put(id, new Zone(dimension, List.copyOf(boxes), whole, name, now() + MILLIS));
        }
    }

    static void hide(Object id) {
        ZONES.remove(id);
    }

    static void clear() {
        ZONES.clear();
    }

    static boolean shows(Object id) {
        Zone zone = ZONES.get(id);
        return zone != null && now() < zone.until();
    }

    private static long now() {
        return net.minecraft.Util.getMillis();
    }

    static void draw(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft game) {
        if (ZONES.isEmpty() || game.level == null) {
            return;
        }
        long now = now();
        ZONES.values().removeIf(zone -> now >= zone.until());
        String here = game.level.dimension().location().toString();
        List<Zone> zones = ZONES.values().stream().filter(zone -> zone.dimension().equals(here))
                .sorted(java.util.Comparator.comparingDouble(zone -> zone.whole().getCenter().distanceToSqr(camera))).toList();
        if (zones.isEmpty()) {
            return;
        }
        float pulse = 0.75F + 0.25F * (float) Math.sin(now / 160.0);
        VertexConsumer lines = buffers.getBuffer(OreRenderType.LINES);
        for (Zone zone : zones) {
            for (AABB box : zone.boxes()) {
                SelectionRenderer.drawBox(pose, lines, box.inflate(0.03), camera, RED, GREEN, BLUE, pulse);
            }
        }
        buffers.endBatch(OreRenderType.LINES);
        for (Zone zone : zones.subList(0, Math.min(NAMES, zones.size()))) {
            name(pose, buffers, camera, game, zone.whole(), zone.name(), 0xFFFFE27A);
        }
        buffers.endBatch();
    }

    /** Words over a box, turned to the player, seen through blocks and as large far off as near by. */
    static void name(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft game, AABB box, @Nullable Component text, int color) {
        if (text == null) {
            return;
        }
        Vec3 at = new Vec3((box.minX + box.maxX) / 2, box.maxY + 0.5, (box.minZ + box.maxZ) / 2);
        if (box.contains(camera)) {
            // From inside, the top is over the player's head.
            Vec3 look = game.gameRenderer.getMainCamera().getEntity().getViewVector(1F);
            at = camera.add(look.scale(4)).add(0, 1, 0);
        }
        float size = 0.025F * (float) Math.max(1, at.distanceTo(camera) / 8);
        Font font = game.font;
        List<FormattedCharSequence> rows = font.split(text, 220);
        pose.pushPose();
        pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
        pose.mulPose(game.getEntityRenderDispatcher().cameraOrientation());
        pose.scale(size, -size, size);
        // The dark plate can be drawn after letters of the same call and dim them, so the words come once more on top.
        for (int plate : new int[] { 0xA0040810, 0 }) {
            for (int i = 0; i < rows.size(); i++) {
                font.drawInBatch(rows.get(i), -font.width(rows.get(i)) / 2F, (i - rows.size()) * 10F, color, false, pose.last().pose(), buffers, Font.DisplayMode.SEE_THROUGH, plate, LightTexture.FULL_BRIGHT);
            }
            buffers.endBatch();
        }
        pose.popPose();
    }
}
