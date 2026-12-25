package com.wrights.client;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.logistics.BoundChest;
import com.wrights.logistics.BoundChest.State;

/**
 * What a port's screen says about its bound chest: two short lines, and a button to bind one when it cannot be used.
 *
 * @param blocks how far away it is, or -1 in another dimension
 */
record PortChestLine(State state, Component name, int blocks) {
    static final PortChestLine NONE = new PortChestLine(State.NONE, Component.empty(), 0);

    /** @param from the port, or the player who carries it */
    static PortChestLine of(BoundChest chest, BlockPos from) {
        return new PortChestLine(chest.state(), chest.name(), chest.here() ? (int) Math.round(Math.sqrt(chest.pos().distSqr(from))) : -1);
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("screen.wrights.port_chest_" + key, values);
    }

    Component title() {
        return switch (state) {
            case NONE -> text("none");
            case GONE -> text("gone");
            default -> name.getString().isEmpty() ? text("nameless") : name;
        };
    }

    Component more() {
        return switch (state) {
            case NONE, GONE -> text("bind_one");
            case FULL -> text("full");
            case FAR -> text("far");
            case OK -> blocks < 0 ? text("other_world") : blocks <= 1 ? text("beside") : text("distance", blocks);
        };
    }

    /** @param placed the port stands in the world */
    Component tip(boolean placed) {
        return switch (state) {
            case NONE -> text(placed ? "none_tip" : "none_tip_own");
            case GONE -> text("gone_tip");
            case FAR -> text(placed ? "far_tip" : "far_tip_own");
            case FULL -> text("full_tip").copy().append("\n").append(title());
            case OK -> title().copy().append("\n").append(text("tip"));
        };
    }

    boolean warns() {
        return state != State.OK;
    }

    /** Whether another chest must be bound before the wrights have one. */
    boolean bind() {
        return state == State.NONE || state == State.GONE || state == State.FAR;
    }

    /**
     * Lists the two lines in {@code area}, 10 high each.
     *
     * @param right they stand at its right edge
     * @param find  shows the chest in the world, or null
     */
    void parts(MenuParts parts, Area area, boolean right, boolean placed, Runnable find) {
        int color = warns() ? HangarView.AMBER : HoloStyle.LIGHT_CYAN;
        line(parts, "chest", new Area(area.x(), area.y(), area.w(), 10), title(), right, color, placed, find);
        line(parts, "chest_more", new Area(area.x(), area.y() + 10, area.w(), 10), more(), right, warns() ? HangarView.AMBER : HoloStyle.MUTED, placed, find);
    }

    private void line(MenuParts parts, String id, Area area, Component text, boolean right, int color, boolean placed, Runnable find) {
        parts.add(id, area, (draw, at, hover) -> {
            String said = text.getString();
            // A long name is cut, and is whole where the mouse is.
            if (draw.font.width(said) * 0.85F > at.w()) {
                said = draw.font.plainSubstrByWidth(said, (int) (at.w() / 0.85F) - draw.font.width("...")) + "...";
            }
            float wide = Math.min(at.w(), draw.font.width(said));
            draw.text(Component.literal(said), right ? at.x() + at.w() - wide : at.x(), at.y() + 1, wide, 1F, hover && find != null ? HoloStyle.TEXT : color);
        }).click(state == State.NONE || state == State.GONE || blocks < 0 ? null : find).tip(tip(placed));
    }
}
