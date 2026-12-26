package com.wrights.client;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.wrights.client.DevShotSteps.Step;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.CrewChoice.Mode;
import com.wrights.crew.JobType;
import com.wrights.network.CrewPayloads;

/** The pictures of the crew: who does what, the table, the question before a job, one job's own choice, and a wright's card. */
final class DevShotStepsCrew {
    private static final UUID JOB = new UUID(8, 0);

    private DevShotStepsCrew() {
    }

    static void add(Map<String, Step> steps) {
        put(steps, "crew_jobs", () -> page(CrewPage.View.JOBS, JobType.QUARRY));
        put(steps, "crew_jobs_first", () -> page(CrewPage.View.JOBS, JobType.ORES));
        put(steps, "crew_jobs_everyone", () -> page(CrewPage.View.JOBS, JobType.BUILD));
        put(steps, "crew_table", () -> page(CrewPage.View.TABLE, JobType.BUILD));
        put(steps, "crew_ask", () -> DevShotSteps.menuPage(new CrewAskPage(JobType.QUARRY, choice -> {
        })));
        put(steps, "crew_one", () -> {
            page(CrewPage.View.JOBS, JobType.BUILD);
            DevShotSteps.jobPage(new JobChoicePage(JOB, payload -> {
            }, () -> null), 3);
        });
        nine(steps, "crew_nine_jobs", CrewPage.View.JOBS, false);
        nine(steps, "crew_nine_table", CrewPage.View.TABLE, false);
        nine(steps, "crew_nine_table_more", CrewPage.View.TABLE, true);
        nine(steps, "crew_nine_wright", CrewPage.View.WRIGHTS, true);
        steps.put("crew_wright_port", new Step(DevShotSteps::hangar, () -> {
        }, () -> {
            page(CrewPage.View.WRIGHTS, JobType.BUILD);
            DevShotSteps.press("near");
            DevShotSteps.press("wright/");
        }));
        put(steps, "crew_wright", () -> {
            CrewPage page = page(CrewPage.View.WRIGHTS, JobType.BUILD);
            MenuParts parts = new MenuParts();
            page.parts(parts);
            parts.all().stream().filter(part -> part.id().startsWith("wright/")).findFirst().ifPresent(part -> part.click().run());
        });
    }

    /** With three kinds of job more than there are. */
    private static void nine(Map<String, Step> steps, String name, CrewPage.View view, boolean click) {
        put(steps, name, () -> {
            List<JobType> nine = new java.util.ArrayList<>(JobType.SHOWN);
            nine.addAll(List.of(JobType.ORES, JobType.BUILD, JobType.QUARRY));
            CrewPage.kinds = nine;
            CrewPage page = page(view, JobType.BUILD);
            if (click) {
                MenuParts parts = new MenuParts();
                page.parts(parts);
                parts.all().stream().filter(part -> part.id().equals("more") || part.id().startsWith("wright/")).findFirst().ifPresent(part -> part.click().run());
            }
        });
    }

    private static void put(Map<String, Step> steps, String name, Runnable open) {
        // The same wrights as in the pictures of digging.
        steps.put(name, new Step(steps.get("dig_keep").setup(), () -> {
        }, () -> {
            choices();
            open.run();
        }));
    }

    private static void choices() {
        List<CrewWrights.Member> all = CrewWrights.all(List.of());
        if (all.size() < 3) {
            return;
        }
        UUID digger = all.get(0).id();
        UUID molly = all.get(1).id();
        UUID annabelle = all.get(2).id();
        CrewState.set(JobType.BUILD, CrewChoice.EVERYONE);
        CrewState.set(JobType.QUARRY, new CrewChoice(Mode.ONLY, Set.of(digger), Set.of(), true));
        CrewState.set(JobType.TUNNEL, new CrewChoice(Mode.FIRST, Set.of(annabelle), Set.of(), false));
        CrewState.set(JobType.ORES, new CrewChoice(Mode.FIRST, new java.util.LinkedHashSet<>(List.of(molly, digger)), Set.of(annabelle), false));
        CrewState.set(JobType.SWAP, new CrewChoice(Mode.EVERYONE, Set.of(), Set.of(molly), false));
        CrewState.accept(new CrewPayloads.JobCrews(List.of(new CrewPayloads.JobCrewLine(JOB, JobType.QUARRY, new CrewChoice(Mode.FIRST, Set.of(molly), Set.of(), false), null, null))));
    }

    private static CrewPage page(CrewPage.View view, JobType kind) {
        CrewPage page = new CrewPage(payload -> {
        }, () -> null).on(view, kind);
        DevShotSteps.menuPage(page);
        return page;
    }
}
