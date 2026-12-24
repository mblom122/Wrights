package com.wrights.learn;

import java.util.Locale;
import java.util.function.BooleanSupplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

import com.wrights.WrightsConfig;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/** The lessons of the Learn page, in the order they are learned. The order is saved: add new ones at the end. */
public enum Lesson {
    WAKE("drone", null, () -> true),
    BRIDGE("bridge", null, WrightsConfig::allowPlaceTool),
    SHAPE("sphere", ResearchNode.SHAPE, WrightsConfig::allowShape),
    COPY("copy", ResearchNode.BLUEPRINTS, WrightsConfig::allowCapture),
    DIG("pit", ResearchNode.MINING, WrightsConfig::allowMining),
    PARTS("box", null, () -> true);

    public static final int STEPS = 3;

    private final String icon;
    @Nullable
    private final ResearchNode node;
    private final BooleanSupplier allowed;

    Lesson(String icon, @Nullable ResearchNode node, BooleanSupplier allowed) {
        this.icon = icon;
        this.node = node;
        this.allowed = allowed;
    }

    /** The hologram picture of what is learned. */
    public String icon() {
        return icon;
    }

    /** A text of this lesson: "name", "about", "step1" or "now1". */
    public String key(String what) {
        return "learn.wrights." + name().toLowerCase(Locale.ROOT) + "." + what;
    }

    /** Why this player cannot take the lesson now, or null. */
    @Nullable
    public Component lock(Player player) {
        return !allowed.getAsBoolean() ? Component.translatable("menu.wrights.learn_off")
                : player != null && !Research.has(player, node) ? Research.needs(node) : null;
    }

    /** Null when there is no such lesson. */
    @Nullable
    public static Lesson at(int index) {
        return index < 0 || index >= values().length ? null : values()[index];
    }
}
