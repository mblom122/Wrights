package com.wrights.client;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsClientConfig;
import com.wrights.blueprint.ShapeSupply;
import com.wrights.network.BlueprintPayloads;

/** The blocks the chosen blueprint needs, counted by the server while its page is open. */
final class PlanNeeds {
    private static final int ASK_TICKS = 40;

    record Line(int itemId, long have, int need) {
        long missing() {
            return Math.max(0, need - have);
        }
    }

    @Nullable
    private static UUID asked;
    private static int waiting;
    private static int wait;
    @Nullable
    private static List<BlueprintPayloads.MaterialLine> lines;

    private PlanNeeds() {
    }

    static void forget() {
        asked = null;
        lines = null;
        waiting = 0;
    }

    /** Called each tick with the one blueprint chosen, or null. */
    static void tick(@Nullable UUID plan) {
        if (plan == null) {
            forget();
            return;
        }
        if (plan.equals(asked) && --wait > 0) {
            return;
        }
        if (!plan.equals(asked)) {
            forget();
        }
        asked = plan;
        wait = ASK_TICKS;
        waiting++;
        PacketDistributor.sendToServer(new BlueprintPayloads.MaterialsRequest(plan, 0, 0, 0, WrightsClientConfig.PLACE_FLUIDS.get(), WrightsClientConfig.PLACE_NBT_BLOCKS.get(),
                WrightsClientState.placeSettingsChosen(), WrightsClientState.placeAllChosen(), false, null, 0, 0, 0, ShapeSupply.encode(WrightsClientConfig.shapeSupplyOrder())));
    }

    /** True when it was only for the page, so no list is to open. */
    static boolean received(BlueprintPayloads.Materials payload) {
        if (payload.shortage() || !payload.id().equals(asked) || waiting == 0) {
            return false;
        }
        waiting--;
        lines = payload.lines();
        return true;
    }

    /** Null until the server has answered. */
    @Nullable
    static List<Line> most(int count) {
        return lines == null ? null : most(lines, count);
    }

    /** The ones that lack most first. */
    static List<Line> most(List<BlueprintPayloads.MaterialLine> lines, int count) {
        return lines.stream().map(line -> new Line(line.itemId(), (long) Math.max(0, line.player()) + Math.max(0, line.supply()) + Math.max(0, line.digital()), line.count()))
                .sorted(Comparator.comparingLong(Line::missing).reversed()).limit(count).toList();
    }
}
