package com.wrights.blueprint;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.schematic.Schematic;

@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class BlueprintSessions {
    public enum Mode {
        NONE,
        CAPTURE,
        SAVING,
        BUILD
    }

    private static final Map<UUID, BlueprintSession> SESSIONS = new HashMap<>();

    private BlueprintSessions() {
    }

    public static void reset() {
        SESSIONS.clear();
    }

    public static BlueprintSession get(ServerPlayer player) {
        return SESSIONS.computeIfAbsent(player.getUUID(), id -> new BlueprintSession());
    }

    public static boolean suppressController(ServerPlayer player) {
        Mode mode = get(player).mode;
        return mode == Mode.CAPTURE || mode == Mode.SAVING || mode == Mode.BUILD;
    }

    public static void remove(UUID playerId) {
        SESSIONS.remove(playerId);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SESSIONS.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            remove(player.getUUID());
            com.wrights.item.ControllerItem.quietLegacy(player);
            com.wrights.schematic.SchematicLibrary library = com.wrights.schematic.SchematicLibrary.get(player.level().getServer());
            net.minecraft.core.GlobalPos supply = library.supply(player.getUUID());
            if (supply != null) {
                get(player).setSupply(supply.pos(), supply.dimension());
            }
            get(player).setDigitalLink(library.digital(player.getUUID()));
            com.wrights.network.BlueprintNetwork.syncCapture(player);
            com.wrights.network.BlueprintNetwork.syncJobs(player);
            com.wrights.network.BlueprintNetwork.syncJobHolograms(player);
            com.wrights.network.BlueprintNetwork.syncSupply(player);
            com.wrights.network.BlueprintNetwork.syncDigital(player);
        }
    }

    /**
     * Something copied in the world and held, without being a blueprint in the library.
     *
     * @param first  corner 1 of the box it came from
     * @param second corner 2
     * @param saved  whether it was saved as a blueprint since
     */
    public record Copy(Schematic schematic, BlockPos first, BlockPos second, ResourceKey<Level> dimension, boolean saved) {
        Copy with(Schematic schematic, boolean saved) {
            return new Copy(schematic, first, second, dimension, saved);
        }
    }

    public static final class BlueprintSession {
        private Mode mode = Mode.NONE;
        private BlockPos cornerA;
        private BlockPos cornerB;
        private ResourceKey<Level> dimension;
        private String name = "Blueprint";
        private UUID editingId;
        private UUID buildId;
        private Schematic draft;
        private Schematic draftSource;
        private Schematic editWorking;
        private boolean draftDirty;
        private Schematic editBaseline;
        private boolean editWasDraft;
        private boolean editBaselineDirty;
        private boolean instantJobs;
        private boolean portPlayerFirst = true;
        private boolean buildAfterSave;
        private Copy copy;
        private int generation;
        private int seq;
        private boolean libraryGlobal;

        public Mode mode() {
            return mode;
        }

        public boolean libraryGlobal() {
            return libraryGlobal && WrightsConfig.allowGlobal();
        }

        public void setLibraryGlobal(boolean libraryGlobal) {
            this.libraryGlobal = libraryGlobal;
        }

        public void setMode(Mode mode) {
            this.mode = mode;
        }

        public BlockPos cornerA() {
            return cornerA;
        }

        public void setCornerA(BlockPos cornerA) {
            this.cornerA = cornerA;
        }

        public BlockPos cornerB() {
            return cornerB;
        }

        public void setCornerB(BlockPos cornerB) {
            this.cornerB = cornerB;
        }

        public ResourceKey<Level> dimension() {
            return dimension;
        }

        public void setDimension(ResourceKey<Level> dimension) {
            this.dimension = dimension;
        }

        public String name() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public UUID editingId() {
            return editingId;
        }

        public void setEditingId(UUID editingId) {
            this.editingId = editingId;
        }

        public UUID buildId() {
            return buildId;
        }

        public void setBuildId(UUID buildId) {
            this.buildId = buildId;
        }

        public Schematic draft() {
            return draft;
        }

        public Schematic draftSource() {
            return draftSource;
        }

        public void loadDraft(Schematic source) {
            draftSource = source;
            draft = source;
            draftDirty = false;
        }

        public void setDraft(Schematic draft) {
            this.draft = draft;
        }

        public boolean draftDirty() {
            return draftDirty;
        }

        public void setDraftDirty(boolean draftDirty) {
            this.draftDirty = draftDirty;
        }

        public Schematic editWorking() {
            return editWorking;
        }

        public void setEditWorking(Schematic working) {
            editWorking = working;
        }

        public Schematic editBaseline() {
            return editBaseline;
        }

        public boolean editWasDraft() {
            return editWasDraft;
        }

        public boolean editBaselineDirty() {
            return editBaselineDirty;
        }

        public void armEdit(Schematic baseline, boolean wasDraft, boolean baselineDirty) {
            this.editBaseline = baseline;
            this.editWorking = wasDraft ? null : baseline;
            this.editWasDraft = wasDraft;
            this.editBaselineDirty = baselineDirty;
        }

        public void clearEdit() {
            editBaseline = null;
            editWorking = null;
            editWasDraft = false;
            editBaselineDirty = false;
        }

        public boolean instantJobs() {
            return instantJobs;
        }

        public void setInstantJobs(boolean instantJobs) {
            this.instantJobs = instantJobs;
        }

        public boolean portPlayerFirst() {
            return portPlayerFirst;
        }

        public void setPortPlayerFirst(boolean portPlayerFirst) {
            this.portPlayerFirst = portPlayerFirst;
        }

        public void setBuildAfterSave(boolean buildAfterSave) {
            this.buildAfterSave = buildAfterSave;
        }

        public boolean consumeBuildAfterSave() {
            boolean value = buildAfterSave;
            buildAfterSave = false;
            return value;
        }

        /** The last thing copied in the world, or null. Another tool leaves it, so the paste tool still has it afterwards. */
        public Copy copy() {
            return copy;
        }

        public void setCopy(Copy copy) {
            this.copy = copy;
        }

        /** Whether the last copy is what the next click places. */
        public boolean copyInHand() {
            return mode == Mode.BUILD && copy != null && copy.schematic().id().equals(buildId);
        }

        public int generation() {
            return generation;
        }

        public int seq() {
            return seq;
        }

        public void setSeq(int seq) {
            this.seq = seq;
        }

        public void bump() {
            generation++;
            seq = 0;
        }

        public void startCapture(ResourceKey<Level> dimension, String suggestedName) {
            mode = Mode.CAPTURE;
            cornerA = null;
            cornerB = null;
            editingId = null;
            buildId = null;
            loadDraft(null);
            clearEdit();
            name = suggestedName == null || suggestedName.isBlank() ? "Blueprint 1" : suggestedName;
            buildAfterSave = false;
            this.dimension = dimension;
            bump();
        }

        private BlockPos supplyPos;
        private ResourceKey<Level> supplyDimension;

        public BlockPos supplyPos() {
            return supplyPos;
        }

        public ResourceKey<Level> supplyDimension() {
            return supplyDimension;
        }

        public void setSupply(BlockPos supplyPos, ResourceKey<Level> supplyDimension) {
            this.supplyPos = supplyPos == null ? null : supplyPos.immutable();
            this.supplyDimension = supplyPos == null ? null : supplyDimension;
        }

        private com.wrights.storage.DigitalLink digitalLink = com.wrights.storage.DigitalLink.NONE;

        public com.wrights.storage.DigitalLink digitalLink() {
            return digitalLink == null ? com.wrights.storage.DigitalLink.NONE : digitalLink;
        }

        public void setDigitalLink(com.wrights.storage.DigitalLink digitalLink) {
            this.digitalLink = digitalLink == null ? com.wrights.storage.DigitalLink.NONE : digitalLink;
        }

        public void clear() {
            mode = Mode.NONE;
            cornerA = null;
            cornerB = null;
            editingId = null;
            buildId = null;
            loadDraft(null);
            buildAfterSave = false;
            clearEdit();
            bump();
        }
    }
}
