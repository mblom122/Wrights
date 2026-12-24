package com.wrights.client;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.network.BlueprintPayloads;

/** The pictures on the blueprint cards. They are asked for one at a time, and only for cards that show. */
final class PlanPictures {
    private static final int KEPT = 60;
    private static final int GIVE_UP_TICKS = 100;

    /** @param model null when the server shows no blocks */
    private record Picture(BlueprintPayloads.Summary of, @Nullable QuickEditModel model) {
    }

    private static final Map<UUID, Picture> PICTURES = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, Picture> eldest) {
            return size() > KEPT;
        }
    };
    /** Never answered; not asked for again until the library is another. */
    private static final Set<UUID> SILENT = new HashSet<>();
    private static List<BlueprintPayloads.Summary> library = List.of();
    @Nullable
    private static BlueprintPayloads.Summary asked;
    private static int wait;

    private PlanPictures() {
    }

    /** Called each tick with the cards that show. */
    static void tick(List<BlueprintPayloads.Summary> visible) {
        if (library != WrightsClientState.library) {
            library = WrightsClientState.library;
            SILENT.clear();
        }
        if (asked != null) {
            if (--wait > 0) {
                return;
            }
            SILENT.add(asked.id());
            asked = null;
        }
        for (BlueprintPayloads.Summary plan : visible) {
            if (!fresh(plan) && !SILENT.contains(plan.id())) {
                asked = plan;
                wait = GIVE_UP_TICKS;
                PacketDistributor.sendToServer(new BlueprintPayloads.PreviewBlueprint(plan.id()));
                return;
            }
        }
    }

    private static boolean fresh(BlueprintPayloads.Summary plan) {
        Picture picture = PICTURES.get(plan.id());
        return picture != null && picture.of.blocks() == plan.blocks() && picture.of.sizeX() == plan.sizeX() && picture.of.sizeY() == plan.sizeY()
                && picture.of.sizeZ() == plan.sizeZ();
    }

    /** True when it was only for a card, so that nothing else is to change. */
    static boolean received(BlueprintPayloads.Preview payload, List<WrightsClientState.Ghost> blocks) {
        if (payload.forBuild() || payload.openEditor() || asked == null || !asked.id().equals(payload.id())) {
            return false;
        }
        PICTURES.put(payload.id(), new Picture(asked, QuickEditModel.stored(blocks)));
        asked = null;
        return true;
    }

    /** It is about to change. */
    static void forget(UUID id) {
        PICTURES.remove(id);
    }

    static boolean waiting(UUID id) {
        return !PICTURES.containsKey(id) && !SILENT.contains(id);
    }

    @Nullable
    static QuickEditModel model(UUID id) {
        Picture picture = PICTURES.get(id);
        return picture == null ? null : picture.model;
    }
}
