package com.wrights.block;

import com.wrights.research.Ages;
import com.wrights.research.ResearchNode;

/**
 * What a Research Lab shows in the world: the project it is working on right now (null when it is not
 * working), how many samples lie in it (0, 1, or 2 for more), the age of those samples and how far the project
 * is, in tenths. A lab that has a project but cannot go on with it has it as {@code waiting}, and {@code dark} when only power
 * is missing. Sent as one number.
 */
public record LabDisplay(ResearchNode project, int samples, int sampleAge, int tenths, ResearchNode waiting, boolean dark) {
    public static final int MOST = 2;
    /** Projects it can tell apart. */
    static final int PROJECTS = 0x7FF;
    public static final LabDisplay OFF = new LabDisplay(null, 0, 0, 0);

    public LabDisplay(ResearchNode project, int samples, int sampleAge, int tenths) {
        this(project, samples, sampleAge, tenths, null);
    }

    public LabDisplay(ResearchNode project, int samples, int sampleAge, int tenths, ResearchNode waiting) {
        this(project, samples, sampleAge, tenths, waiting, false);
    }

    public LabDisplay {
        samples = Math.clamp(samples, 0, MOST);
        sampleAge = samples == 0 ? 0 : Ages.clamp(sampleAge);
        tenths = project == null ? 0 : Math.clamp(tenths, 0, 10);
        waiting = project == null ? waiting : null;
        dark &= waiting != null;
    }

    /** How far a project is, 0 to 10: {@code done} samples of {@code cost}, and {@code ticks} of the {@code sampleTicks} the next one takes. */
    static int tenths(int done, int ticks, int sampleTicks, int cost) {
        return (int) Math.clamp(10L * ((long) done * sampleTicks + ticks) / Math.max(1L, (long) cost * sampleTicks), 0L, 10L);
    }

    public int pack() {
        return (project == null ? 0 : project.ordinal() + 1) | (waiting == null ? 0 : waiting.ordinal() + 1) << 11
                | samples << 22 | sampleAge << 24 | tenths << 27 | (dark ? 1 << 31 : 0);
    }

    public static LabDisplay unpack(int packed) {
        return new LabDisplay(ResearchNode.at((packed & PROJECTS) - 1), packed >> 22 & 0x3, packed >> 24 & 0x7, packed >> 27 & 0xF,
                ResearchNode.at((packed >> 11 & PROJECTS) - 1), packed < 0);
    }
}
