package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import org.junit.jupiter.api.Test;

import com.wrights.block.LabDisplay;
import com.wrights.research.Ages;
import com.wrights.research.ResearchNode;

class LabLabelTest {
    private static String text(LabDisplay display, int labAge) {
        Component label = LabLabel.text(LabDisplay.unpack(display.pack()), labAge, node -> Component.literal(node.id()));
        if (label == null) {
            return null;
        }
        var contents = (TranslatableContents) label.getContents();
        StringBuilder out = new StringBuilder(contents.getKey().replace("screen.wrights.lab_", ""));
        for (Object arg : contents.getArgs()) {
            Object shown = arg instanceof Component part ? part.getContents() instanceof TranslatableContents words ? words.getKey() : part.getString() : arg;
            out.append(' ').append(shown);
        }
        return out.toString();
    }

    @Test
    void aWorkingLabTellsTheProjectAndHowFarItIs() {
        assertEquals("world_working mirror 40", text(new LabDisplay(ResearchNode.MIRROR, 2, 2, 4), Ages.LAST));
        assertEquals("world_working mirror 0", text(new LabDisplay(ResearchNode.MIRROR, 1, 2, 0), Ages.LAST));
    }

    @Test
    void aLabWithoutGoodSamplesAsksForThem() {
        assertEquals("world_samples mirror", text(new LabDisplay(null, 0, 0, 0, ResearchNode.MIRROR), Ages.LAST));
        assertEquals("world_samples mirror", text(new LabDisplay(null, 2, 1, 0, ResearchNode.MIRROR), Ages.LAST), "Scout samples are too weak");
    }

    @Test
    void aLabThatWaitsForSomethingElseSaysSo() {
        assertEquals("needs_lab research_lab", text(new LabDisplay(null, 2, 3, 0, ResearchNode.CORE_VECTOR), Ages.BASIC_LAB));
        assertEquals("waits_age " + Ages.nameKey(3), text(new LabDisplay(null, 2, 3, 0, ResearchNode.CORE_VECTOR), Ages.LAST));
    }

    @Test
    void aLabThatRestsSaysNothing() {
        assertNull(text(LabDisplay.OFF, Ages.LAST));
        assertNull(text(new LabDisplay(null, 2, 1, 0), Ages.LAST));
    }

    @Test
    void aLabWithoutPowerSaysHowMuchItNeedsAndHowToGetIt() {
        var dark = LabDisplay.unpack(new LabDisplay(null, 2, 4, 0, ResearchNode.CORE_TEMPEST, true).pack());
        assertEquals("power_needs 300", text(dark, Ages.LAST));
        assertEquals("Put a Coal Generator beside the lab", com.wrights.TestLang.text(LabLabel.more(dark)));
        assertNull(LabLabel.more(new LabDisplay(null, 0, 0, 0, ResearchNode.MIRROR)));
    }
}
