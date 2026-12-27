package com.wrights.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import com.wrights.logistics.ChestRole;
import com.wrights.network.StoragePayloads;

/** While the Storage task is on and a chest is looked at: its name, its tag, and the row of roles to scroll through. */
final class StorageHud {
    private static final float ROW_Y = 200F;
    private static final float HEAD_Y = 146F;
    private static final float STEP = 62F;
    private static final float RADIUS = 20F;
    private static final String[][] HINTS = {
            {"hud.wrights.hold_key_scroll", "hud.wrights.storage_do_pick"},
            {"hud.wrights.storage_key_settings", "hud.wrights.storage_settings"}};

    private StorageHud() {
    }

    /** Where the roles and the head over them go on the canvas. */
    record Places(float scale, float row, float head) {
        /** Bottom of the line under a role's name. */
        float rowBottom() {
            return row + RADIUS * HoldMenuLayout.SQUASH + 18;
        }

        float headTop() {
            // Room for a line for each button.
            return head - 30;
        }

        float headBottom() {
            return head + 24;
        }
    }

    /** @param bars how high the hearts and the other bars at the bottom stand, in GUI pixels */
    static Places places(int guiW, int guiH, int bars) {
        float scale = Math.min(1F, Math.min(guiW / (float) HoldMenuLayout.WIDTH, guiH / (float) HoldMenuLayout.HEIGHT));
        float under = RADIUS * HoldMenuLayout.SQUASH + 18;
        float row = Math.min(ROW_Y, HoldMenuLayout.HEIGHT - (bars + 1) / scale - under);
        float head = row - (ROW_Y - HEAD_Y);
        // The head goes over what is aimed at, not on it.
        float aim = HoldMenuLayout.HEIGHT - guiH / 2F / scale;
        if (head - 30 < aim + 8 && head + 24 > aim - 8) {
            head = aim - 8 - 24;
        }
        return new Places(scale, row, head);
    }

    /** Left, top, right and bottom of the head and the row together, in GUI pixels. */
    static int[] panel(Places places, int guiW, int guiH) {
        float half = STEP * StorageTool.ROLES.length / 2F * places.scale();
        float top = guiH - HoldMenuLayout.HEIGHT * places.scale();
        return new int[] {(int) (guiW / 2F - half), (int) (top + places.headTop() * places.scale()), (int) Math.ceil(guiW / 2F + half),
                (int) Math.ceil(top + places.rowBottom() * places.scale())};
    }

    /** False when no chest is looked at, and the ordinary lines of the task show instead. */
    static boolean draw(GuiGraphics graphics, Minecraft minecraft) {
        BlockPos pos = StorageTool.aimed(minecraft);
        if (pos == null) {
            return false;
        }
        Places places = places(graphics.guiWidth(), graphics.guiHeight(), Math.max(minecraft.gui.leftHeight, minecraft.gui.rightHeight));
        float scale = places.scale();
        int[] panel = panel(places, graphics.guiWidth(), graphics.guiHeight());
        WrightsHud.panel(panel[0], panel[1], panel[2], panel[3]);
        graphics.flush();
        graphics.pose().pushPose();
        graphics.pose().translate((graphics.guiWidth() - HoldMenuLayout.WIDTH * scale) / 2F, graphics.guiHeight() - HoldMenuLayout.HEIGHT * scale, 0F);
        graphics.pose().scale(scale, scale, 1F);
        HoloDraw draw = new HoloDraw(graphics);
        float middle = HoldMenuLayout.WIDTH / 2F;
        StoragePayloads.TagView tag = StorageTool.tagAt(pos);
        // One of the mod's own chests has its role built in: the head says so, and the other roles are greyed and cannot be set.
        ChestRole fixed = StorageTool.fixedRole(minecraft.level, pos);
        Component block = minecraft.level.getBlockState(pos).getBlock().getName();
        StorageClicks.Pick pick = StorageTool.pick();
        StorageClicks.Aim aim = StorageTool.aim(minecraft.level, pos);
        // What wrights do with a chest of the picked role, in one sentence, over what the buttons do now.
        Component tip = pick.role() == null ? null : Component.translatable("hud.wrights.storage_role_tip_" + pick.role().id());
        boolean machine = StorageTool.machine(minecraft.level, pos);
        // On a block with sides a click is for the side looked at, and the lines say which.
        StorageSides.Aim side = fixed != null ? null : StorageSides.aim(minecraft, pos);
        java.util.List<Component> hints = side == null ? null : StorageSides.hints(minecraft.level, side, pick, aim.opens());
        if (side != null && side.use(pick.role()) != null) {
            tip = Component.translatable("hud.wrights.side_tip_" + pick.role().id());
        }
        head(draw, middle, places.head(), block, tag, fixed != null, fixed != null ? Component.translatable("hud.wrights.storage_role_tip_" + fixed.id()) : tip,
                hints != null ? hints : lines(hint(pick, aim, block, machine, com.wrights.logistics.MachineAccess.brews(minecraft.level, pos))));
        // One of the mod's own chests shows its one role: there is nothing to scroll to.
        ChestRole[] roles = fixed != null ? new ChestRole[] {fixed} : StorageTool.ROLES;
        for (int i = 0; i < roles.length; i++) {
            float x = middle + (i - (roles.length - 1) / 2F) * STEP;
            boolean selected = fixed != null || i == StorageTool.picked();
            ChestRole role = roles[i];
            // Machine is dimmed on a block that is none, and not locked: there is nothing to unlock.
            boolean dimmed = role == ChestRole.MACHINE && !machine;
            draw.platform(x, places.row(), RADIUS, selected && !dimmed, dimmed);
            draw.hologram(StorageTool.icon(role), x, places.row(), 0.55F, selected && !dimmed, dimmed, i);
            float nameY = places.row() + RADIUS * HoldMenuLayout.SQUASH + 7;
            draw.centered(Component.translatable(StorageTool.nameKey(role)), x, nameY, STEP - 4, 1F,
                    dimmed ? HoloStyle.MUTED : selected ? HoloStyle.TEXT : StorageTool.color(role));
            // A line under the role the chest has now, or the roles of its tags.
            if (tag == null ? role == null : tag.tags().stream().anyMatch(one -> one.role() == role)) {
                draw.rect(x - 14, nameY + 10, 28, 1, StorageTool.color(role));
            }
        }
        hints(draw, fixed == null);
        graphics.pose().popPose();
        graphics.flush();
        return true;
    }

    /** "Looking at: Chest", and under it what the chest is tagged as. */
    private static void head(HoloDraw draw, float middle, float y, Component block, StoragePayloads.TagView tag, boolean builtIn, @javax.annotation.Nullable Component tip, java.util.List<Component> hints) {
        Component looking = Component.translatable("hud.wrights.storage_looking", block);
        MutableComponent now = Component.translatable(StorageTool.nameKey(tag == null ? null : tag.role()));
        Component summary = tag == null || tag.sided() ? null : StorageTool.summary(tag);
        if (tag != null && tag.sided()) {
            now = Component.empty();
            for (com.wrights.logistics.SideTag part : tag.tags()) {
                now.append(now.getSiblings().isEmpty() ? "" : " · ").append(StorageSides.title(Minecraft.getInstance().level, tag.pos(), part));
            }
        }
        if (summary != null) {
            now.append(": ").append(summary);
        }
        if (builtIn) {
            now.append(" · ").append(Component.translatable("hud.wrights.storage_role_built_in"));
        }
        float width = Math.min(440F, Math.max(tip == null ? 0 : draw.font.width(tip), Math.max(hints.stream().mapToInt(draw.font::width).max().orElse(0), Math.max(draw.font.width(looking), draw.font.width(now)))) + 16F);
        // The last line stays where it is, and those over it move up.
        float more = 10F * (hints.size() - 1);
        y -= more;
        float lift = tip == null ? 0F : 10F;
        draw.framed(middle - width / 2, y - 10 - lift, width, 34 + lift + more, 3, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.CYAN);
        draw.graphics.flush();
        draw.centered(looking, middle, y - 7 - lift, width - 10, 1F, HoloStyle.TEXT);
        draw.centered(now, middle, y + 3 - lift, width - 10, 1F, StorageTool.color(tag == null ? null : tag.role()));
        if (tip != null) {
            draw.centered(tip, middle, y + 3, width - 10, 1F, HoloStyle.LIGHT_CYAN);
        }
        // What the buttons do right now.
        for (int i = 0; i < hints.size(); i++) {
            draw.centered(hints.get(i), middle, y + 13 + 10F * i, width - 10, 1F, HoloStyle.TEXT);
        }
    }

    /** What the right button does, and under it what the left one does. */
    private static java.util.List<Component> lines(Component hint) {
        return java.util.Arrays.stream(hint.getString().split("\n")).<Component>map(Component::literal).toList();
    }

    /** The line that names the buttons for what is picked and looked at. */
    static Component hint(StorageClicks.Pick pick, StorageClicks.Aim aim, Component block, boolean machine, boolean brewing) {
        String key = StorageClicks.hint(pick, aim, machine);
        if (key.equals("hud.wrights.storage_hint_not_machine") && brewing) {
            return Component.translatable("hud.wrights.storage_hint_not_machine_brewing");
        }
        if (aim.fixed() != null && aim.tagged() != null) {
            return Component.translatable(key, block);
        }
        StorageClicks.Do next = StorageClicks.use(pick, aim);
        if (next == StorageClicks.Do.TAG || next == StorageClicks.Do.CHANGE) {
            return Component.translatable(key, Component.translatable(StorageTool.nameKey(StorageClicks.sets(pick, aim))));
        }
        return Component.translatable(key);
    }

    /** The keys and what they do, in the corner where the Shift menu has them. */
    private static void hints(HoloDraw draw, boolean scrolls) {
        float y = 268F - 12F * (scrolls ? HINTS.length : 1);
        for (int i = scrolls ? 0 : 1; i < HINTS.length; i++) {
            Component key = Component.translatable(HINTS[i][0]);
            int width = draw.font.width(key) + 6;
            draw.rect(8, y, width, 11, i == 0 ? HoloStyle.CYAN : HoloStyle.KEY);
            draw.graphics.flush();
            draw.text(key, 11, y + 2, width, 1F, HoloStyle.DARK_TEXT);
            draw.text(Component.translatable(HINTS[i][1]), 13 + width, y + 2, 172 - width, 1F, HoloStyle.TEXT);
            y += 12F;
        }
    }
}
