package com.wrights.client;

import java.util.List;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

import com.wrights.network.BlueprintPayloads.JobLine;

/** The server sends the player's finished jobs newest first. Never advance past an unconfirmed undo locally. */
record UndoHistory(JobLine next, int remaining) {
    static UndoHistory from(List<JobLine> jobs) {
        JobLine next = null;
        int count = 0;
        for (JobLine job : jobs) {
            if (job.finished() && job.canUndo() && !job.undoing() && !job.undone()) {
                if (next == null) {
                    next = job;
                }
                count++;
            }
        }
        return new UndoHistory(next, count);
    }

    Component label(Font font) {
        if (next == null) {
            return Component.translatable("message.wrights.no_undo_job");
        }
        // Preserve the mode and submode at the start without shrinking the HUD for a long blueprint title.
        String title = next.name();
        if (font.width(title) > 108) {
            title = font.plainSubstrByWidth(title, 108 - font.width("...")).stripTrailing() + "...";
        }
        return Component.translatable("hud.wrights.undo_next", title, remaining);
    }

    /** Ignore keyboard repeats, including a key that was already down when the controller was equipped. */
    static final class Press {
        private boolean held;

        boolean tick(boolean clicked, boolean down) {
            boolean fire = clicked && !held;
            held = down;
            return fire;
        }
    }
}
