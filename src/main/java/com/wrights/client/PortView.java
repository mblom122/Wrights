package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.wrights.WrightsConfig;
import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.AssemblyTransfers;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.UpgradeCheck;
import com.wrights.drone.WrightTier;
import com.wrights.research.Research;
import com.wrights.research.ResearchLevels;
import com.wrights.research.ResearchNode;
import com.wrights.research.WorkLevels;

/**
 * What both port screens show about one docked wright: its numbers, and what its upgrade panel says. Holds no drawing, and
 * decides nothing the server does not decide again.
 *
 * @param target the tier the next job gives, 0 at the top
 * @param whole false for a wright of mixed parts, whose next job is to be made whole
 * @param next the numbers it gets, or null at the top
 * @param research the project that is missing, or null
 * @param refusal why no assembler would take it now, or null
 */
record PortView(Kind kind, int target, boolean whole, Stats now, @Nullable Stats next, List<Row> rows, @Nullable ResearchNode research,
        @Nullable AssemblyTransfers.Send refusal) {
    /** The order the parts are listed in. */
    private static final List<PartSlot> ROWS = List.of(PartSlot.ROTOR, PartSlot.CORE, PartSlot.CHASSIS, PartSlot.FABRICATOR);

    enum Kind {
        /** Fully upgraded. */
        TOP,
        /** A part's project is not done. */
        NOT_RESEARCHED,
        /** The Basic Assembler can do it: the player takes the wright there. */
        BY_HAND,
        /** Only the Advanced Assembler can do it, and there is none. */
        NEEDS_ASSEMBLER,
        /** The server has not answered yet. */
        CHECKING,
        MISSING,
        /** The assembler cannot take it now. The answer may be old, so the player may try. */
        REFUSED,
        /** The assembler first makes the parts that are missing. */
        MAKES,
        READY
    }

    /** @param speed blocks a second, @param work blocks at a time with what the player has researched, @param energy for one block */
    record Stats(String speed, int work, int energy) {
        static Stats of(Loadout parts, Predicate<ResearchNode> done) {
            return new Stats(WrightTier.flyRateLabel(parts.rotor()), WorkLevels.atOnce(parts.fabricator(), node -> ResearchLevels.of(done, node)),
                    WrightTier.energyCost(WrightsConfig.placementEnergy(), parts.rotor(), parts.fabricator(), parts.core()));
        }
    }

    /** One part of the next job. @param have how many of the {@code need} are there, @param ordered how many the network can make, @param made how many the assembler makes itself first */
    record Row(PartSlot part, int need, int have, int ordered, int made, boolean researched) {
        boolean ready() {
            return have >= need;
        }

        /** Nothing of it has to be fetched by the player. */
        boolean covered() {
            return have + ordered + made >= need;
        }

        String count() {
            return have + "/" + need;
        }
    }

    static PortView of(Loadout parts, Predicate<ResearchNode> done, @Nullable UpgradeCheck answer) {
        int target = AssemblyPlan.target(parts, 0);
        Stats now = Stats.of(parts, done);
        if (target == 0) {
            return new PortView(Kind.TOP, 0, true, now, null, List.of(), null, null);
        }
        // An answer from before the wright was changed says nothing about it now.
        UpgradeCheck check = answer == null || answer.target() != target ? null : answer;
        int[] needs = AssemblyPlan.needs(parts, target);
        List<Row> rows = new ArrayList<>();
        for (PartSlot part : ROWS) {
            int i = part.ordinal();
            if (needs[i] > 0) {
                int ordered = check == null ? 0 : check.ordered().get(i);
                int missing = check == null ? 0 : check.missing().get(i);
                int made = check == null ? 0 : check.made().get(i);
                ResearchNode node = Research.partNode(part, target);
                rows.add(new Row(part, needs[i], needs[i] - missing - ordered - made, ordered, made, node == null || done.test(node)));
            }
        }
        ResearchNode research = AssemblyPlan.missingResearch(target, needs, done);
        boolean advanced = done.test(ResearchNode.ADVANCED_ASSEMBLER);
        AssemblyTransfers.Send refusal = check == null || !advanced ? null : check.refusal();
        Kind kind;
        if (research != null) {
            kind = Kind.NOT_RESEARCHED;
        } else if (!advanced || refusal == AssemblyTransfers.Send.NO_ASSEMBLER) {
            kind = AssemblyPlan.basicCan(parts) ? Kind.BY_HAND : Kind.NEEDS_ASSEMBLER;
            research = advanced ? null : ResearchNode.ADVANCED_ASSEMBLER;
        } else if (check == null) {
            kind = Kind.CHECKING;
        } else if (!rows.stream().allMatch(Row::ready)) {
            kind = refusal == null && rows.stream().allMatch(row -> row.have() + row.made() >= row.need()) ? Kind.MAKES : Kind.MISSING;
        } else {
            kind = refusal == null ? Kind.READY : Kind.REFUSED;
        }
        return new PortView(kind, target, AssemblyPlan.whole(parts), now, Stats.of(AssemblyPlan.result(target), done), List.copyOf(rows), research, refusal);
    }

    /** Whether the player may ask the server to send it. */
    boolean canSend() {
        return kind != Kind.TOP && kind != Kind.CHECKING && research == null;
    }

    /** Whether the storage network can make some of what is missing. */
    boolean canOrder() {
        return kind == Kind.MISSING && rows.stream().anyMatch(row -> row.ordered() > 0);
    }

    /** The bay to show: where the {@code shown} wright is now, else the one that took its place, else the last one, or -1. */
    static int follow(List<UUID> bays, @Nullable UUID shown, int bay) {
        int at = shown == null ? -1 : bays.indexOf(shown);
        return at >= 0 ? at : Math.min(Math.max(bay, 0), bays.size() - 1);
    }
}
