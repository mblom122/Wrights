package com.wrights.crew;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;

import com.wrights.dig.DigMode;

/** What a job needs of the wrights, and how many have it. The same words everywhere: on the job, before it starts and when it starts. */
public final class CrewNeed {
    private CrewNeed() {
    }

    /**
     * Null when every one of them can go.
     *
     * @param can  how many of the wrights that may go have what it digs with
     * @param all  how many may go
     * @param only the player picked who may go, and nobody else does
     */
    @Nullable
    public static Component gear(@Nullable DigMode mode, int can, int all, boolean only) {
        if (mode == null || !mode.special() || all <= 0 || can >= all) {
            return null;
        }
        String key = "message.wrights.need_" + mode.id();
        if (can == 0) {
            return Component.translatable(only ? key + "_chosen" : key + "_none");
        }
        return Component.translatable(key, can, all - can);
    }

    /** That the ones who went are enough, when others stayed. Null when nobody stayed. */
    @Nullable
    public static Component enough(Component first, int went, int all) {
        if (went <= 0 || went >= all) {
            return null;
        }
        return went == 1 ? Component.translatable("message.wrights.enough_one", first) : Component.translatable("message.wrights.enough", went, all);
    }
}
