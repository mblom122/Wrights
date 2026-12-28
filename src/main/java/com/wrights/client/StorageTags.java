package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;

import com.google.common.collect.MapMaker;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.SideTag;
import com.wrights.network.StoragePayloads;

/**
 * The small tag over each of the player's tagged chests while the controller is held: the name the player gave
 * the chest when it has one, the role in its colour, and under it what the chest is for. A chest without a tag shows nothing.
 */
final class StorageTags {
    /** Every tag within this many blocks of the player is drawn. */
    static final double NEAR_BLOCKS = 5.0D;
    /** The tag of the chest the player looks straight at is drawn this far away. */
    static final double AIM_BLOCKS = 64.0D;
    private static final float SCALE = 0.02F;
    /** From here on a tag grows with the distance, so it can still be read. */
    private static final double NEAR = 8.0D;
    private static final float MOST = 3.0F;
    private static final int LINE = 10;
    private static final int BACK = 0xD0040810;
    /** Behind the picture of an item it is lighter, or coal and other dark things are not seen. */
    private static final int PICTURE_BACK = 0xD05A6880;
    /** How large the picture before a line is: as high as the line. */
    static final int PICTURE = 10;
    /** Between two rules on one line. */
    private static final int GAP = 4;
    /** So many rules have their picture on one line. The rest are counted. */
    static final int MOST_BRIEF = 4;
    /** Stands for everything, on the sign and on the page of the block. */
    static final String EVERYTHING = "\u2605";
    static final int STAR = 0xFFF5D04A;

    private StorageTags() {
    }

    static void draw(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        if (minecraft.level == null || StorageTool.tags().isEmpty() || !StorageTool.allowed()) {
            return;
        }
        boolean controller = minecraft.player != null && com.wrights.item.ControllerItem.isHeld(minecraft.player);
        // The first block in the line of sight, however far: a wall in between is what is looked at, not the chest behind it.
        BlockPos looked = null;
        if (controller && minecraft.getCameraEntity() != null) {
            if (minecraft.getCameraEntity().pick(AIM_BLOCKS, 1.0F, false) instanceof net.minecraft.world.phys.BlockHitResult hit
                    && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                looked = hit.getBlockPos();
            }
        }
        // The lines of the Storage mode say all this about the block looked at, so it is not said over the block as well.
        BlockPos told = StorageTool.aimed(minecraft);
        // First every tag that shows, with where its text would be on the screen. Then they are given room.
        var eye = minecraft.gameRenderer.getMainCamera();
        Vec3 look = new Vec3(eye.getLookVector());
        Vec3 up = new Vec3(eye.getUpVector());
        Vec3 left = new Vec3(eye.getLeftVector());
        List<Vec3> tops = new ArrayList<>();
        List<Float> scales = new ArrayList<>();
        List<List<Line>> texts = new ArrayList<>();
        List<Line> roles = new ArrayList<>();
        List<TagLayout.Ask> asks = new ArrayList<>();
        for (StoragePayloads.TagView tag : StorageTool.tags()) {
            BlockPos pos = tag.pos();
            Vec3 top = Vec3.atBottomCenterOf(pos).add(0.0D, 1.0D, 0.0D);
            if (tag.other().isPresent()) {
                top = top.add(Vec3.atBottomCenterOf(tag.other().get()).add(0.0D, 1.0D, 0.0D)).scale(0.5D);
            }
            double distance = top.distanceTo(camera);
            if (!shows(tag, minecraft.player == null ? camera : minecraft.player.getEyePosition(), looked, controller) || !minecraft.level.isLoaded(pos)
                    || !StorageTool.holdsItems(minecraft.level, pos)) {
                continue;
            }
            if (told != null && StorageTool.waiting(pos) == null && (told.equals(pos) || tag.other().isPresent() && told.equals(tag.other().get()))) {
                continue;
            }
            float scale = SCALE * (float) Math.min(MOST, Math.max(1.0D, distance / NEAR));
            List<Line> lines = lines(tag, StorageTool.summary(tag), ChestPlateRenderer.shows(pos, camera));
            // Work that waits with nobody doing it: the reason stands under the tag, and the mark stays when only the role is shown.
            StoragePayloads.WaitView wait = StorageTool.waiting(pos);
            Line roleLine = role(tag);
            if (wait != null) {
                lines.add(new Line(StorageTool.waitLine(wait, StorageTool::itemName), StorageTool.waitColor(wait)));
                if (wait.reason().warns()) {
                    roleLine = roleLine.next() != null ? new Line(Component.literal(StorageTool.WAIT_MARK), StorageTool.WAIT_WARN, null, roleLine)
                            : new Line(Component.literal(StorageTool.WAIT_MARK + " ").append(roleLine.text()), StorageTool.WAIT_WARN, roleLine.sign());
                }
            }
            int widest = 0;
            for (Line line : lines) {
                widest = Math.max(widest, line.width(minecraft.font));
            }
            Vec3 from = top.add(0.0D, 0.3D, 0.0D).subtract(camera);
            double depth = Math.max(from.dot(look), 0.0D);
            double far = depth <= 0.0D ? 1.0D : depth;
            boolean aimed = looked != null && (looked.equals(pos) || tag.other().isPresent() && looked.equals(tag.other().get()));
            asks.add(new TagLayout.Ask(-from.dot(left) / far, from.dot(up) / far, depth, widest * scale / far, roleLine.width(minecraft.font) * scale / far,
                    LINE * scale / far, lines.size(), aimed));
            tops.add(top);
            scales.add(scale);
            texts.add(lines);
            roles.add(roleLine);
        }
        List<TagLayout.Placed> placed = TagLayout.place(asks);
        boolean any = false;
        for (int at = 0; at < asks.size(); at++) {
            TagLayout.Placed where = placed.get(at);
            if (!where.shown()) {
                continue;
            }
            Vec3 top = tops.get(at);
            float scale = scales.get(at);
            List<Line> lines = texts.get(at);
            if (where.brief()) {
                // Only its role: the rest is read by looking at the chest.
                lines = List.of(roles.get(at));
            }
            pose.pushPose();
            pose.translate(top.x - camera.x, top.y - camera.y + 0.3D, top.z - camera.z);
            pose.mulPose(minecraft.getEntityRenderDispatcher().cameraOrientation());
            // Up on the screen, whichever way the player looks: the text's own height, and what it was moved to be free.
            pose.translate(0.0D, LINE * scale * lines.size() + where.lift() * Math.max(asks.get(at).depth(), 0.0D), 0.0D);
            pose.scale(scale, -scale, scale);
            for (int i = 0; i < lines.size(); i++) {
                line(minecraft, lines.get(i), i * LINE, pose, buffers);
            }
            pose.popPose();
            any = true;
        }
        if (any) {
            buffers.endBatch();
        }
    }

    private static Component sideTitle(StoragePayloads.TagView tag, com.wrights.logistics.SideTag part) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft == null || minecraft.level == null ? Component.literal(StorageTool.number(tag.tags(), part.id()) + " ").append(Component.translatable(StorageTool.nameKey(part.role())))
                : StorageSides.title(minecraft.level, tag.pos(), part, StorageTool.number(tag.tags(), part.id()));
    }

    static Line role(StoragePayloads.TagView tag) {
        if (tag.sided()) {
            // Where there is room for one line only: for each rule its picture and its mark.
            List<com.wrights.logistics.SideTag> parts = tag.tags();
            int more = parts.size() - MOST_BRIEF;
            Line line = more > 0 ? new Line(Component.literal("+" + more), HoloStyle.TEXT) : null;
            for (int i = Math.min(parts.size(), MOST_BRIEF) - 1; i >= 0; i--) {
                var part = parts.get(i);
                line = new Line(Component.literal(StorageTool.mark(part.role())), StorageTool.color(part.role()), sign(part), line);
            }
            return line;
        }
        return new Line(Component.literal(StorageTool.mark(tag.role()) + " ").append(Component.translatable(StorageTool.nameKey(tag.role()))), StorageTool.color(tag.role()), sign(tag.tags().getFirst()));
    }

    /**
     * One line of a tag.
     *
     * @param sign the picture before it, or null
     * @param next what stands after it on the same line, or null
     */
    record Line(Component text, int color, @Nullable Sign sign, @Nullable Line next) {
        Line(Component text, int color) {
            this(text, color, null);
        }

        Line(Component text, int color, @Nullable Sign sign) {
            this(text, color, sign, null);
        }

        int width(Font font) {
            return font.width(text) + (sign == null ? 0 : PICTURE + 2) + (next == null ? 0 : GAP + next.width(font));
        }
    }

    /**
     * What a rule is about, as a picture: the first item in its list, or a star for everything.
     *
     * @param item null for everything
     */
    record Sign(@Nullable ItemStack item) {
        static final Sign EVERYTHING = new Sign(null);
    }

    /** The picture of each filter. A filter never changes, so it is found once and not for each frame; it goes with its filter. */
    private static final Map<ChestFilter, Optional<Sign>> SIGNS = new MapMaker().weakKeys().makeMap();
    private static final int MOST_SIGNS = 4096;

    /** The picture for a rule, or null when it has nothing in its list yet. */
    @Nullable
    static Sign sign(SideTag part) {
        if (StorageTool.everything(part)) {
            return Sign.EVERYTHING;
        }
        if (SIGNS.size() > MOST_SIGNS) {
            SIGNS.clear();
        }
        Optional<Sign> known = SIGNS.get(part.filter());
        if (known == null) {
            ChestFilter.Rule first = StorageTool.first(part);
            ItemStack item = first == null ? null : StorageTool.ruleIcon(first);
            known = item == null || item.isEmpty() ? Optional.empty() : Optional.of(new Sign(item));
            SIGNS.put(part.filter(), known);
        }
        return known.orElse(null);
    }

    /**
     * Whether a chest's tag floats over it: with the controller in hand, on every tagged chest close by and on the
     * one the player looks straight at, however far.
     *
     * @param eye    where the player's eyes are
     * @param looked the first block in the player's line of sight within {@link #AIM_BLOCKS}, or null
     */
    static boolean shows(StoragePayloads.TagView tag, Vec3 eye, @Nullable BlockPos looked, boolean controller) {
        if (!controller) {
            return false;
        }
        if (looked != null && (looked.equals(tag.pos()) || tag.other().isPresent() && looked.equals(tag.other().get()))) {
            return true;
        }
        // Counted to the middle of the chest: five blocks away is in, six is out.
        double near = NEAR_BLOCKS + 0.5D;
        return tag.pos().getCenter().distanceToSqr(eye) <= near * near || tag.other().isPresent() && tag.other().get().getCenter().distanceToSqr(eye) <= near * near;
    }

    /**
     * The lines of one tag from the top: the chest's own name when it has one, its role, and what it is for when that says something.
     *
     * @param plated the name already shows on the plate on the chest's front, and is not said twice
     */
    static List<Line> lines(StoragePayloads.TagView tag, @Nullable Component summary, boolean plated) {
        List<Line> lines = new ArrayList<>();
        if (!tag.name().isBlank() && !plated) {
            lines.add(new Line(Component.literal(tag.name()), HoloStyle.TEXT));
        }
        if (tag.sided()) {
            // One line for each of its tags: "1 Keep filled (top): 64 Raw Iron".
            for (com.wrights.logistics.SideTag part : tag.tags()) {
                Component told = StorageTool.summary(tag, part);
                Component title = sideTitle(tag, part);
                lines.add(new Line(told == null ? title : Component.empty().append(title).append(": ").append(told), StorageTool.color(part.role()), sign(part)));
            }
            return lines;
        }
        lines.add(role(tag));
        if (summary != null) {
            // "Filter: all ingots" on a chest that keeps items, "Wants: 64 Torch" on one that asks for them.
            lines.add(new Line(switch (tag.role()) {
                case STORAGE -> Component.translatable("menu.wrights.filter_rules", summary);
                case REQUEST -> Component.translatable("menu.wrights.wants_list", summary);
                // "Feed: all raw materials, not Raw Gold", or that nothing is fed yet and what to do about it.
                case MACHINE -> Component.translatable(tag.filter().rules().isEmpty() ? "menu.wrights.feed_nothing" : "menu.wrights.feed_list", summary);
                default -> summary;
            }, HoloStyle.LIGHT_CYAN));
        }
        Component fuels = StorageTool.fuels(tag);
        if (fuels != null && !tag.filter().rules().isEmpty()) {
            lines.add(new Line(Component.translatable("menu.wrights.fuel_list", fuels), HoloStyle.LIGHT_CYAN));
        }
        return lines;
    }

    private static void line(Minecraft minecraft, Line line, float y, PoseStack pose, MultiBufferSource buffers) {
        float left = -line.width(minecraft.font) / 2.0F;
        for (Line part = line; part != null; part = part.next()) {
            part(minecraft, part, left, y, pose, buffers);
            left += part.width(minecraft.font) - (part.next() == null ? 0 : part.next().width(minecraft.font));
        }
    }

    private static void part(Minecraft minecraft, Line line, float left, float y, PoseStack pose, MultiBufferSource buffers) {
        Font font = minecraft.font;
        Component text = line.text();
        int color = line.color();
        pose.pushPose();
        if (line.sign() != null) {
            picture(minecraft, line.sign(), left, y, pose, buffers);
            left += PICTURE + 2;
        }
        // First the dark strip with nearly clear letters, then the letters a little nearer the eye, or the strip hides them.
        font.drawInBatch(text, left, y, 0x08FFFFFF, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, BACK, LightTexture.FULL_BRIGHT);
        pose.translate(0.0F, 0.0F, 0.5F);
        font.drawInBatch(text, left, y, color, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    /** The picture before a line, on the same dark strip as its text: the item as it lies in a menu, or a star. */
    private static void picture(Minecraft minecraft, Sign sign, float left, float y, PoseStack pose, MultiBufferSource buffers) {
        var strip = buffers.getBuffer(RenderType.textBackground());
        var matrix = pose.last().pose();
        float[][] corners = {{left - 1, y - 1}, {left - 1, y + LINE - 1}, {left + PICTURE + 1, y + LINE - 1}, {left + PICTURE + 1, y - 1}};
        for (float[] corner : corners) {
            strip.addVertex(matrix, corner[0], corner[1], 0.0F).setColor(sign.item() == null ? BACK : PICTURE_BACK).setLight(LightTexture.FULL_BRIGHT);
        }
        if (sign.item() == null) {
            Component star = Component.literal(EVERYTHING);
            pose.pushPose();
            pose.translate(0.0F, 0.0F, 0.5F);
            minecraft.font.drawInBatch(star, left + (PICTURE - minecraft.font.width(star)) / 2.0F, y, STAR, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            pose.popPose();
            return;
        }
        pose.pushPose();
        pose.translate(left + PICTURE / 2.0F, y + (LINE - 2) / 2.0F, 0.5F);
        // Flat, and the right way up: text runs down and items up.
        pose.scale(PICTURE, -PICTURE, 0.01F);
        minecraft.getItemRenderer().renderStatic(sign.item(), ItemDisplayContext.GUI, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pose, buffers, minecraft.level, 0);
        pose.popPose();
    }
}
