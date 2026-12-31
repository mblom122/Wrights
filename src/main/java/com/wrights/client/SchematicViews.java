package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.WrightsConfig;
import com.wrights.item.ClipboardExchange;
import com.wrights.platform.Nbt;
import com.wrights.platform.client.Draw;
import com.wrights.schematic.Schematic;

/** The spinning block model used by the blueprint list, shared with import and item tooltips. */
public final class SchematicViews {
    public record Shot(List<WrightsClientState.Ghost> ghosts, int sizeX, int sizeY, int sizeZ, boolean sampled) {
        private static final Shot EMPTY = new Shot(List.of(), 1, 1, 1, false);

        public boolean visible() {
            return !ghosts.isEmpty();
        }

        /** Previews sample instead of concealing; always false. */
        @Deprecated
        public boolean concealed() {
            return false;
        }
    }

    private static CompoundTag tagKey;
    private static Shot tagShot = Shot.EMPTY;
    private static byte[] clipKey;
    private static Shot clipShot = Shot.EMPTY;
    private static float yaw = 35.0F;

    private SchematicViews() {
    }

    public static Shot fromTag(CompoundTag tag) {
        if (tag == null || !tag.contains("blocks")) {
            return Shot.EMPTY;
        }
        if (tag == tagKey) {
            return tagShot;
        }
        tagKey = tag;
        tagShot = build(tag);
        return tagShot;
    }

    public static Shot fromClipboard() {
        byte[] data = BlueprintClipboard.data();
        if (data.length == 0) {
            return Shot.EMPTY;
        }
        if (data == clipKey) {
            return clipShot;
        }
        clipKey = data;
        CompoundTag wrapper = ClipboardExchange.decode(data);
        if (wrapper == null || Nbt.getBoolean(wrapper, "folder") || !wrapper.contains("body")) {
            clipShot = Shot.EMPTY;
            return clipShot;
        }
        clipShot = build(Nbt.getCompound(wrapper, "body"));
        return clipShot;
    }

    public static void draw(GuiGraphics graphics, Font font, int x, int y, int width, int height, Shot shot) {
        if (width < 8 || height < 8 || shot == null || !shot.visible()) {
            return;
        }
        graphics.fill(x, y, x + width, y + height, HoloStyle.PANEL_SOLID);
        WrightsUi.border(graphics, x, y, width, height, HoloStyle.INNER_EDGE);
        if (shot.ghosts().isEmpty()) {
            Draw.centered(graphics, font, Component.translatable("screen.wrights.preview_hidden"), x + width / 2, y + height / 2 - 4, HoloStyle.MUTED);
            return;
        }
        render(graphics, x + 1, y + 1, width - 2, height - 2, shot);
        if (shot.sampled()) {
            WrightsUi.text(graphics, Component.translatable("screen.wrights.sampled"), x + 2, y + 2, width - 4, HoloStyle.MUTED);
        }
    }

    public static void render(GuiGraphics graphics, int x, int y, int width, int height, Shot shot) {
        if (shot == null || shot.ghosts().isEmpty() || width < 8 || height < 8) {
            return;
        }
        yaw += 0.35F;
        BlueprintModelView.render(graphics, x, y, width, height, shot.ghosts(), shot.sizeX(), shot.sizeY(), shot.sizeZ(), yaw, 28.0F);
    }

    private static Shot build(CompoundTag tag) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return Shot.EMPTY;
        }
        try {
            Schematic schematic = Schematic.load(tag, Schematic.lookup(minecraft.level.registryAccess()));
            int sizeX = Math.max(1, schematic.sizeX());
            int sizeY = Math.max(1, schematic.sizeY());
            int sizeZ = Math.max(1, schematic.sizeZ());
            List<Schematic.Entry> entries = schematic.entries();
            int budget = WrightsConfig.previewSampleBudget();
            boolean sampled = entries.size() > budget;
            int step = sampled ? Math.max(1, (entries.size() + budget - 1) / budget) : 1;
            List<WrightsClientState.Ghost> ghosts = new ArrayList<>(Math.min(entries.size(), budget));
            for (int i = 0; i < entries.size(); i += step) {
                Schematic.Entry entry = entries.get(i);
                BlockState state = entry.state();
                if (state.isAir()) {
                    continue;
                }
                ghosts.add(new WrightsClientState.Ghost(
                        Short.toUnsignedInt(entry.x()),
                        Short.toUnsignedInt(entry.y()),
                        Short.toUnsignedInt(entry.z()),
                        1.0F,
                        1.0F,
                        1.0F,
                        Block.getId(state)));
            }
            return new Shot(List.copyOf(ghosts), sizeX, sizeY, sizeZ, sampled);
        } catch (RuntimeException ignored) {
            return Shot.EMPTY;
        }
    }
}
