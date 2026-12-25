package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import com.wrights.WrightsConfig;
import com.wrights.block.PortPower;
import com.wrights.research.Ages;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/** What the lab screens say about power. */
final class LabPowerText {
    private LabPowerText() {
    }

    private static MutableComponent text(String key, Object... values) {
        return Component.translatable("screen.wrights.lab_" + key, values);
    }

    static String number(int energy) {
        return String.format(Locale.ROOT, "%,d", energy);
    }

    /** What a project uses, for its card. Null when no project on this server needs power. */
    @Nullable
    static Component price(ResearchNode node) {
        if (WrightsConfig.researchMostPerTick(Ages.LAST) <= 0) {
            return null;
        }
        int use = WrightsConfig.researchPerTick(node.age());
        return use > 0 ? text("power_price", number(use)) : text("power_none");
    }

    /** How much a lab that stands still lacks. */
    static MutableComponent needs(ResearchNode node) {
        return text("power_needs", number(WrightsConfig.researchPerTick(node.age())));
    }

    /** How to get power to a lab that has none. */
    static MutableComponent how(PortPower.Ports ports) {
        return ports == PortPower.Ports.LOW ? text("crystal_port_low") : text("power_how");
    }

    /** The same in few words, for the narrow place under the project. */
    static MutableComponent howShort(PortPower.Ports ports) {
        return ports == PortPower.Ports.LOW ? text("power_port_short") : text("power_how_short");
    }

    /**
     * What to say about the gauge.
     *
     * @param on     the project this lab is on or lacks the power for, or null
     * @param target the project of all the labs, or null
     */
    static List<Component> gauge(int stored, int capacity, @Nullable ResearchNode on, boolean dark, @Nullable ResearchNode target, PortPower.Ports ports) {
        List<Component> lines = new ArrayList<>();
        lines.add(text("power_stored", number(stored), number(capacity)));
        if (dark && on != null) {
            lines.add(text("power_out"));
            lines.add(needs(on));
            lines.add(how(ports));
            return lines;
        }
        ResearchNode node = on != null ? on : target;
        if (node != null) {
            int use = WrightsConfig.researchPerTick(node.age());
            lines.add(use <= 0 ? text("power_none_for", Research.name(node)) : on != null ? text("power_uses", number(use)) : text("power_will_use", number(use), Research.name(node)));
        }
        if (ports == PortPower.Ports.POWERING) {
            lines.add(text("crystal_port"));
        }
        return lines;
    }
}
