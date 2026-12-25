package com.wrights.crew;

import org.jetbrains.annotations.Nullable;

import com.wrights.blueprint.MineLaunch;
import com.wrights.job.BuildJob;
import com.wrights.schematic.Schematic;

/**
 * The kinds of job a player can choose wrights for. A new kind of job is one more line here, with its test for which
 * jobs are of that kind, and its name and picture under {@code menu.wrights.crew_job_<id>} and
 * in CrewWrights.icon. The page lists what is in {@link #SHOWN}.
 * The first line a job fits is its kind. The id is what is saved, so it never changes.
 */
public enum JobType {
    SWAP("swap", (job, schematic) -> job.exchangeJob()),
    ORES("ores", (job, schematic) -> job.mining() && MineLaunch.oresTitle(job.blueprintName())),
    TUNNEL("tunnel", (job, schematic) -> job.mining() && (MineLaunch.digTitle(job.blueprintName()) || MineLaunch.TITLE_STAIRS.equals(job.blueprintName()))),
    /** Looking for ore with the wrights of a port. No build job is one: {@link com.wrights.ore.SurveyFleet} flies it. */
    SURVEY("survey", (job, schematic) -> false),
    HARVEST("harvest", (job, schematic) -> job.harvests()),
    /** Mirror mining too: it digs. */
    QUARRY("quarry", (job, schematic) -> job.mining()),
    /** A blueprint. A schematic that was only made for one job is not one the player has saved. */
    COPY("copy", (job, schematic) -> job.kind() == BuildJob.Kind.PASTE && (schematic == null || !schematic.ephemeral())),
    /** Carrying between tagged chests. No job on the Jobs list is of this kind: the storage net asks for this choice itself. */
    HAUL("haul", (job, schematic) -> false),
    BUILD("build", (job, schematic) -> true);

    /** As the player sees them. */
    public static final java.util.List<JobType> SHOWN = java.util.List.of(BUILD, QUARRY, TUNNEL, ORES, HARVEST, COPY, SWAP, HAUL, SURVEY);

    private interface Fits {
        boolean test(BuildJob job, @Nullable Schematic schematic);
    }

    private final String id;
    private final Fits fits;

    JobType(String id, Fits fits) {
        this.id = id;
        this.fits = fits;
    }

    public String id() {
        return id;
    }

    /** Null for one this version does not know. */
    @Nullable
    public static JobType byId(String id) {
        for (JobType type : values()) {
            if (type.id.equals(id)) {
                return type;
            }
        }
        return null;
    }

    public static JobType of(BuildJob job, @Nullable Schematic schematic) {
        for (JobType type : values()) {
            if (type.fits.test(job, schematic)) {
                return type;
            }
        }
        return BUILD;
    }
}
