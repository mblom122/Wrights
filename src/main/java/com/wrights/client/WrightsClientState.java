package com.wrights.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.util.Mth;
import net.minecraft.Util;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsClientConfig;
import com.wrights.drone.Swarm;
import com.wrights.WrightsConfig;
import com.wrights.blueprint.BoxEdits;
import com.wrights.blueprint.BlueprintClientFlags;
import com.wrights.blueprint.Shapes;
import com.wrights.item.ControllerItem;
import com.wrights.network.BlueprintPayloads;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

public final class WrightsClientState {
    public enum Mode {
        NONE,
        CAPTURE,
        SAVING,
        BUILD,
        JOBS,
        MANAGE,
        INFO,
        LINK,
        /** Mining: Quarry and Dig with me. Last, so the ordinals the server sends for the others stay put. */
        MINE
    }

    public static Mode mode = Mode.NONE;
    public static BlockPos cornerA;
    public static BlockPos cornerB;
    public static String name = "Blueprint";
    public static UUID editingId;
    public static int generation;
    public static int seq;
    public static List<BlueprintPayloads.Summary> library = List.of();
    public static List<BlueprintPayloads.FolderLine> folders = List.of();
    public static Set<UUID> openFolders = Set.of();
    public static boolean busy;
    public static List<BlueprintPayloads.JobLine> jobs = List.of();
    public static List<BlueprintPayloads.HistoryLine> history = List.of();
    public static boolean libraryKnown;
    /** False = this world's library. True = shared AppData / global library. */
    public static boolean libraryGlobal;
    public static UUID selected;
    public static UUID buildId;
    /** Next build preview should reload this blueprint's saved paste / NBT place toggles. */
    private static boolean restorePlacementPending;
    public static String buildName = "";
    public static int fullX = 1;
    public static int fullY = 1;
    public static int fullZ = 1;
    public static int viewX = 1;
    public static int viewY = 1;
    public static int viewZ = 1;
    public static int blockCount;
    public static boolean deployChosen;
    public static int deployCount = 1;
    /** Free wrights the server can see. -1 until the build screen has asked. */
    public static int poolFree = -1;
    /** Wrights stored nearby, including ones already out. -1 until the build screen has asked. */
    public static int poolStored = -1;
    public static boolean bindFromMenu;
    public static final List<JobNotice> jobNotices = new ArrayList<>();
    public static DockNotice dockNotice;
    public static boolean storedSettings;
    public static boolean storedAll;
    /** Fingerprint of the last loaded/saved blueprint options + geometry. */
    private static String blueprintCleanKey = "";
    public static boolean sampled;
    public static boolean concealed;
    public static boolean follow;
    public static boolean bindSupply;
    /** Build-tool slot that sets the face a mirror is measured from. */
    public static boolean mirrorAim;
    /** Build-tool slot for Shape mode. */
    public static boolean shapeAim;
    /** Build-tool slot for Exchange mode (shape volume + replace filter). */
    public static boolean exchangeAim;
    /** Place tool — Exchange-style forms that build instead of swap. */
    public static boolean placeAim;
    /** Bridge style armed — right-click toggles while Place is active. */
    public static boolean bridgeActive;
    private static int bridgeCooldown;

    /** True only while the mirror build-tool is the active tool in Build mode. */
    public static boolean mirrorToolActive() {
        return mode == Mode.BUILD && mirrorAim;
    }

    /** True only while the shape build-tool is the active tool in Build mode. */
    public static boolean shapeToolActive() {
        return mode == Mode.BUILD && shapeAim;
    }

    /** True only while the exchange build-tool is the active tool in Build mode. */
    public static boolean exchangeToolActive() {
        return mode == Mode.BUILD && exchangeAim;
    }

    public static boolean placeToolActive() {
        return mode == Mode.BUILD && placeAim;
    }

    /**
     * Look-mode snap lock: when set, the shape preview pins here instead of following the crosshair.
     * Right-click locks; right-click again builds; clear unlocks.
     */
    public static boolean shapeLookSnapLocked;
    public static BlockPos shapeLookSnapPos;
    public static Direction shapeLookSnapFace = Direction.UP;
    /** Placed wrightport waiting for a chest click. Null when not binding. */
    public static BlockPos bindPort;
    public static boolean supplyBound;
    public static BlockPos supplyPos;
    public static long supplyHighlightUntil;
    /** Wrightport supply chest pulse (Bind Chest → Highlight). */
    public static BlockPos portChestHighlightPos;
    public static long portChestHighlightUntil;
    public static String portGlowDim = "";
    public static BlockPos portGlowPos;
    public static BlockPos portGlowAnchor;
    public static boolean portGlowLine;
    public static long portGlowUntil;
    public static String mirrorGlowDim = "";
    public static BlockPos mirrorGlowPos;
    public static long mirrorGlowUntil;
    public static String shapeGlowDim = "";
    public static BlockPos shapeGlowPos;
    public static long shapeGlowUntil;
    public static int digitalKind;
    public static boolean digitalOnline;
    public static boolean digitalBound;
    public static BlockPos digitalPos;
    public static String digitalDim = "";
    public static List<BlueprintPayloads.DigitalInfoLine> digitalLines = List.of();
    public static long digitalInfoAt;
    public static List<Component> digitalUseTip = List.of();
    public static long digitalUseUntil;
    public static Component notice = Component.empty();
    public static long noticeUntil;
    /** Tip-strip color for {@link #notice}; 0 means the hangar default. */
    public static int noticeColor;
    /** Brief white mid-screen tip (no-op exchange / already done). */
    public static Component centerTip = Component.empty();
    public static long centerTipUntil;
    public static BlockPos anchor;
    public static int pivotX;
    public static int pivotY;
    public static int pivotZ;
    public static List<Ghost> ghosts = List.of();
    public static List<Ghost> captureGhosts = List.of();
    public static boolean captureConcealed;
    public static List<Ghost> editGhosts = List.of();
    public static UUID editId;
    public static String editName = "";
    public static int editX = 1;
    public static int editY = 1;
    public static int editZ = 1;
    public static int editBlocks;
    public static boolean previewSampled;
    public static boolean previewConcealed;
    public static int editPivotX;
    public static int editPivotY;
    public static int editPivotZ;
    public static int buildCooldown;
    public enum CaptureStyle {
        CORNERS,
        BOX,
        MOVE
    }

    public static CaptureStyle captureStyle = CaptureStyle.CORNERS;

    /**
     * One row of the Shift mode list. Depth 0 is a main mode, 1 a sub-mode, 2 a sub-sub-mode.
     * The selected path is marked so the open branch stays obvious.
     */
    public static final class ShiftRow {
        public final String labelKey;
        public final int depth;
        public final boolean on;
        public final boolean enabled;
        /** Shown in place of Selected when the row cannot be chosen yet. */
        public final String lockedKey;

        private ShiftRow(String labelKey, int depth, boolean on, boolean enabled, String lockedKey) {
            this.labelKey = labelKey;
            this.depth = depth;
            this.on = on;
            this.enabled = enabled;
            this.lockedKey = lockedKey;
        }
    }
    public static boolean boxDragging;
    public static boolean moveGrabbed;
    /** Ticks the mode list stays up after a change. One second. */
    public static final int STYLE_HUD_TICKS = 20;
    public static int styleHudTicks;
    public static boolean styleAnnounce;
    public static boolean mainPicker;
    private static int pickCooldown;
    private static int boxSlot = -1;
    private static int moveSlot = -1;
    private static int moveOffX;
    private static int moveOffY;
    private static int moveOffZ;
    private static int moveSizeX = 1;
    private static int moveSizeY = 1;
    private static int moveSizeZ = 1;
    private static BlockPos moveOriginA;
    private static BlockPos moveOriginB;

    private WrightsClientState() {
    }

    public record Ghost(int x, int y, int z, float r, float g, float b, int stateId, float a) {
        /** Opaque ghost (menu / world holograms that do not fade). */
        public Ghost(int x, int y, int z, float r, float g, float b, int stateId) {
            this(x, y, z, r, g, b, stateId, 1.0F);
        }
    }

    record ActiveBuild(BlockPos origin, int clipX, int clipY, int clipZ, JobGhosts cells, String dimension, boolean mine) {
        List<Ghost> ghosts() {
            return cells.view();
        }

        boolean visibleIn(String here) {
            return dimension.isEmpty() || dimension.equals(here);
        }

        boolean inBounds(int x, int y, int z) {
            return x < clipX && y < clipY && z < clipZ;
        }

        long position(int x, int y, int z) {
            return BlockPos.asLong(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
        }
    }

    static final Map<UUID, ActiveBuild> activeBuilds = new LinkedHashMap<>();
    // Build previews hide cells covered by one or more jobs in this dimension.
    private static Long2IntOpenHashMap activeCells = new Long2IntOpenHashMap();
    private static String activeDimension;
    public static final Set<UUID> markedJobs = new HashSet<>();
    /** Until when the player→job guide line is drawn after a job is highlighted (5s). */
    private static final Map<UUID, Long> markedJobGuideUntil = new HashMap<>();
    private static final long MARK_GUIDE_MS = 5_000L;
    public static final Set<UUID> markedWrights = new HashSet<>();
    public static Map<UUID, BlueprintPayloads.WrightSpot> wrightSpots = Map.of();
    public static List<BlueprintPayloads.PlacedPort> placedPorts = List.of();
    public static final Set<String> markedPorts = new HashSet<>();
    public static String placedDim = "";
    public static BlockPos placedPos = BlockPos.ZERO;
    public static Swarm placedSwarm = Swarm.EMPTY;
    public static boolean placedKnown;
    public static boolean placedMissing;
    private static final Map<UUID, Pace> paces = new HashMap<>();

    public static void applyJobHologram(BlueprintPayloads.JobHologram payload) {
        if (payload.clear()) {
            if (payload.jobId().equals(Util.NIL_UUID)) {
                activeBuilds.clear();
            } else {
                activeBuilds.remove(payload.jobId());
            }
        } else if (finishedJob(payload.jobId()) && !cellMarksJob(payload.jobId())) {
            activeBuilds.remove(payload.jobId());
        } else {
            JobGhosts ghosts = new JobGhosts(payload.bits().size());
            for (BlueprintPayloads.Bit bit : payload.bits()) {
                BlockState state = Block.stateById(bit.stateId());
                if (state.isAir()) {
                    continue;
                }
                ghosts.put(new Ghost(Short.toUnsignedInt(bit.x()), Short.toUnsignedInt(bit.y()), Short.toUnsignedInt(bit.z()), 1.0F, 1.0F, 1.0F, bit.stateId()));
            }
            activeBuilds.put(payload.jobId(), new ActiveBuild(payload.origin(), payload.clipX(), payload.clipY(), payload.clipZ(), ghosts, payload.dimension(), payload.mine()));
        }
        activeDimension = null;
    }

    /** A placed cell is finished. Breaking that block later must not bring its ghost back. */
    public static void dropJobGhost(UUID jobId, int x, int y, int z) {
        ActiveBuild build = activeBuilds.get(jobId);
        if (build == null || !build.cells().remove(x, y, z)) {
            return;
        }
        if (activeDimension != null && build.visibleIn(activeDimension) && build.inBounds(x, y, z)) {
            long position = build.position(x, y, z);
            if (activeCells.addTo(position, -1) <= 1) {
                activeCells.remove(position);
            }
        }
    }

    public static void applyHistory(BlueprintPayloads.HistorySync payload) {
        history = payload == null || payload.events() == null ? List.of() : List.copyOf(payload.events());
    }

    public static void applyJobs(BlueprintPayloads.JobSync payload) {
        jobs = List.copyOf(payload.jobs());
        busy = false;
        long now = System.currentTimeMillis();
        Set<UUID> seen = new HashSet<>();
        for (BlueprintPayloads.JobLine job : jobs) {
            seen.add(job.id());
            if (!job.finished()) {
                busy = true;
            }
            notePace(job, now);
        }
        paces.keySet().retainAll(seen);
        markedJobs.retainAll(seen);
        markedJobGuideUntil.keySet().retainAll(markedJobs);
        // A removed job never sends another clear, so drop outlines that no longer have a job.
        // Finished mirror jobs stay in the list and keep their block marks.
        if (activeBuilds.keySet().removeIf(id -> !seen.contains(id) || (finishedJob(id) && !cellMarksJob(id)))) {
            activeDimension = null;
        }
    }

    private static boolean cellMarksJob(UUID id) {
        for (BlueprintPayloads.JobLine job : jobs) {
            if (job.id().equals(id)) {
                return job.cellMarks();
            }
        }
        return false;
    }

    private static boolean finishedJob(UUID id) {
        for (BlueprintPayloads.JobLine job : jobs) {
            if (job.id().equals(id)) {
                return job.finished();
            }
        }
        return false;
    }

    /** Only a second placement preview needs this index. Batch full updates until it is drawn. */
    static LongSet activeCellsIn(String dimension) {
        if (!dimension.equals(activeDimension)) {
            activeCells.clear();
            for (ActiveBuild build : activeBuilds.values()) {
                if (!build.visibleIn(dimension)) {
                    continue;
                }
                for (Ghost ghost : build.ghosts()) {
                    if (build.inBounds(ghost.x(), ghost.y(), ghost.z())) {
                        activeCells.addTo(build.position(ghost.x(), ghost.y(), ghost.z()), 1);
                    }
                }
            }
            activeDimension = dimension;
        }
        return activeCells.keySet();
    }

    public static String portMark(String dimension, BlockPos pos) {
        return dimension + "|" + pos.asLong();
    }

    public static boolean portMarked(String dimension, BlockPos pos) {
        return markedPorts.contains(portMark(dimension, pos));
    }

    public static void togglePortMark(String dimension, BlockPos pos) {
        String key = portMark(dimension, pos);
        if (!markedPorts.add(key)) {
            markedPorts.remove(key);
        }
    }

    public static void applyPlacedPorts(List<BlueprintPayloads.PlacedPort> ports) {
        List<BlueprintPayloads.PlacedPort> mine = new ArrayList<>();
        if (ports != null) {
            for (BlueprintPayloads.PlacedPort port : ports) {
                if (port != null && !port.unowned()) {
                    mine.add(port);
                }
            }
        }
        placedPorts = List.copyOf(mine);
        Set<String> live = new HashSet<>();
        for (BlueprintPayloads.PlacedPort port : placedPorts) {
            live.add(portMark(port.dimension(), port.pos()));
        }
        markedPorts.retainAll(live);
    }

    public static void applyPlacedSwarm(String dimension, BlockPos pos, boolean missing, Swarm swarm) {
        placedDim = dimension == null ? "" : dimension;
        placedPos = pos == null ? BlockPos.ZERO : pos;
        placedMissing = missing;
        placedKnown = true;
        placedSwarm = swarm == null ? Swarm.EMPTY : swarm;
    }

    public static void toggleMark(UUID id) {
        if (id == null) {
            return;
        }
        if (!markedJobs.add(id)) {
            markedJobs.remove(id);
            markedJobGuideUntil.remove(id);
            return;
        }
        markedJobGuideUntil.put(id, System.currentTimeMillis() + MARK_GUIDE_MS);
    }

    /** True for the first few seconds after a job is highlighted — draws the guide from the player. */
    public static boolean markGuideActive(UUID id) {
        if (id == null || !markedJobs.contains(id)) {
            return false;
        }
        Long until = markedJobGuideUntil.get(id);
        if (until == null) {
            return false;
        }
        if (System.currentTimeMillis() >= until) {
            markedJobGuideUntil.remove(id);
            return false;
        }
        return true;
    }

    public static void clearMarkedJobs() {
        markedJobs.clear();
        markedJobGuideUntil.clear();
    }

    public static void applyWrightSpots(BlueprintPayloads.WrightSpots payload) {
        Map<UUID, BlueprintPayloads.WrightSpot> next = new HashMap<>();
        if (payload != null && payload.spots() != null) {
            for (BlueprintPayloads.WrightSpot spot : payload.spots()) {
                if (spot != null && spot.unit() != null) {
                    next.put(spot.unit(), spot);
                }
            }
        }
        wrightSpots = next;
        markedWrights.retainAll(next.keySet());
    }

    public static BlueprintPayloads.WrightSpot wrightSpot(UUID unit) {
        return unit == null ? null : wrightSpots.get(unit);
    }

    /**
     * True when this wright is physically out of its hangar (working or flying home).
     * Docked crew leftovers on a stalled/queued job are not away.
     */
    public static boolean wrightAway(UUID unit) {
        if (unit == null) {
            return false;
        }
        for (BlueprintPayloads.JobLine job : jobs) {
            if (job.finished()) {
                continue;
            }
            for (BlueprintPayloads.CrewHand hand : job.crewHands()) {
                if (unit.equals(hand.unit()) && hand.out()) {
                    return true;
                }
            }
        }
        BlueprintPayloads.WrightSpot spot = wrightSpot(unit);
        // 0 = on site, 1 = flying home. 2 = assigned but docked.
        return spot != null && (spot.state() == 0 || spot.state() == 1);
    }

    public static boolean wrightMarked(UUID unit) {
        return unit != null && markedWrights.contains(unit);
    }

    public static void toggleWright(UUID unit) {
        if (unit == null || !markedWrights.add(unit)) {
            if (unit != null) {
                markedWrights.remove(unit);
            }
        }
    }

    public static String jobStatusKey(BlueprintPayloads.JobLine job) {
        if (job == null) {
            return "menu.wrights.running";
        }
        if (job.undoing()) {
            return "menu.wrights.undoing";
        }
        if (job.finished()) {
            if (job.stopped()) {
                return "menu.wrights.stopped";
            }
            if (job.undone()) {
                return "menu.wrights.undone";
            }
            return "menu.wrights.completed";
        }
        if (job.saving()) {
            return "menu.wrights.saving";
        }
        if (job.paused()) {
            return holdStatusKey(job.hold(), true);
        }
        if (job.waitKind() == com.wrights.job.BuildJob.WAIT_ITEMS) {
            return "menu.wrights.stalled";
        }
        if (job.waitKind() == com.wrights.job.BuildJob.WAIT_ENERGY) {
            return "menu.wrights.stalled_energy";
        }
        if (job.waitKind() == com.wrights.job.BuildJob.WAIT_CREDITS) {
            return "menu.wrights.stalled_credits";
        }
        if (job.waitKind() == com.wrights.job.BuildJob.WAIT_FULL) {
            return "menu.wrights.stalled_full";
        }
        if (job.queued()) {
            return "menu.wrights.queued";
        }
        if (job.hold() != com.wrights.job.BuildJob.HOLD_NONE && job.hold() != com.wrights.job.BuildJob.HOLD_MANUAL) {
            return holdStatusKey(job.hold(), false);
        }
        return "menu.wrights.running";
    }

    public static String holdStatusKey(int hold, boolean paused) {
        return switch (hold) {
            case com.wrights.job.BuildJob.HOLD_NO_WRIGHTS -> "menu.wrights.hold_no_wrights";
            case com.wrights.job.BuildJob.HOLD_PLAYER_RANGE -> paused ? "menu.wrights.hold_player" : "menu.wrights.hold_waiting_player";
            case com.wrights.job.BuildJob.HOLD_PORT_RANGE -> "menu.wrights.hold_port";
            case com.wrights.job.BuildJob.HOLD_DIMENSION -> "menu.wrights.hold_dimension";
            case com.wrights.job.BuildJob.HOLD_CHUNK -> "menu.wrights.hold_chunk";
            default -> "menu.wrights.paused";
        };
    }

    public static int percent(BlueprintPayloads.JobLine job) {
        int total = Math.max(1, job.total());
        return Mth.clamp(job.done() * 100 / total, 0, 100);
    }

    /** A job waiting on a block that is not ready: a build waits for the floor, Mine ores for its tunnel. */
    public static String floorWaitKey(BlueprintPayloads.JobLine job) {
        ActiveBuild build = job == null ? null : activeBuilds.get(job.id());
        return build != null && build.mine() ? "hud.wrights.wait_tunnel" : "hud.wrights.wait_floor";
    }

    /** Why a running job is standing still, or null when it is placing blocks. */
    public static Component jobWait(BlueprintPayloads.JobLine job) {
        if (job == null || job.finished() || job.paused() || job.undoing()) {
            return null;
        }
        String key = switch (job.waitKind()) {
            case com.wrights.job.BuildJob.WAIT_FLOOR -> floorWaitKey(job);
            case com.wrights.job.BuildJob.WAIT_CHUNK -> "hud.wrights.wait_chunk";
            case com.wrights.job.BuildJob.WAIT_ITEMS -> "hud.wrights.wait_items";
            case com.wrights.job.BuildJob.WAIT_ENERGY -> "hud.wrights.wait_energy";
            case com.wrights.job.BuildJob.WAIT_CREDITS -> "hud.wrights.wait_credits";
            case com.wrights.job.BuildJob.WAIT_FULL -> "hud.wrights.wait_full";
            default -> null;
        };
        return key == null ? null : Component.translatable(key);
    }

    public static String timeLeft(BlueprintPayloads.JobLine job) {
        if (job.finished()) {
            return "";
        }
        Pace pace = paces.get(job.id());
        if (pace == null || pace.shownSeconds < 0) {
            return "";
        }
        double seconds = pace.shownSeconds;
        // Paused / stalled jobs keep the last ETA frozen instead of counting down or clearing.
        if (!etaFrozen(job)) {
            seconds -= (System.currentTimeMillis() - pace.shownAt) / 1000.0D;
        }
        if (seconds < 1) {
            return "1s";
        }
        return formatSeconds((long) Math.ceil(seconds));
    }

    /** True when the job is not placing (paused, waiting, or held) so ETA should not drain. */
    private static boolean etaFrozen(BlueprintPayloads.JobLine job) {
        if (job.paused()) {
            return true;
        }
        if (job.waitKind() != com.wrights.job.BuildJob.WAIT_NONE) {
            return true;
        }
        int hold = job.hold();
        return hold != com.wrights.job.BuildJob.HOLD_NONE && hold != com.wrights.job.BuildJob.HOLD_MANUAL;
    }

    /** Short elapsed / ETA text: {@code 12s}, {@code 1m 5s}, {@code 2h 10m}. */
    public static String formatSeconds(long seconds) {
        if (seconds < 60) {
            return seconds + "s";
        }
        long minutes = seconds / 60;
        long rest = seconds % 60;
        if (minutes < 10) {
            return rest == 0 ? minutes + "m" : minutes + "m " + rest + "s";
        }
        if (minutes < 60) {
            return minutes + "m";
        }
        long hours = minutes / 60;
        long min = minutes % 60;
        return min == 0 ? hours + "h" : hours + "h " + min + "m";
    }

    private static void notePace(BlueprintPayloads.JobLine job, long now) {
        Pace pace = paces.computeIfAbsent(job.id(), id -> new Pace());
        if (job.finished() || job.done() < pace.done) {
            pace.samples.clear();
            pace.shownSeconds = -1;
            pace.done = job.done();
            pace.shownAt = now;
            return;
        }
        if (etaFrozen(job)) {
            // Bake the countdown into shownSeconds once, then hold it until work resumes.
            if (pace.shownSeconds >= 0) {
                pace.shownSeconds = Math.max(0, pace.shownSeconds - (now - pace.shownAt) / 1000.0D);
            }
            pace.samples.clear();
            pace.shownAt = now;
            pace.done = job.done();
            return;
        }
        boolean progressed = job.done() > pace.done;
        pace.samples.addLast(new Sample(now, job.done()));
        long keep = now - 15_000L;
        while (pace.samples.size() > 2 && pace.samples.peekFirst().at < keep) {
            pace.samples.removeFirst();
        }
        pace.done = job.done();
        double rate = paceRate(pace, job);
        if (rate <= 0.02D) {
            return;
        }
        int left = Math.max(0, job.total() - job.done());
        double raw = left / rate;
        if (!progressed && pace.shownSeconds >= 0 && raw > pace.shownSeconds) {
            return;
        }
        if (pace.shownSeconds < 0) {
            pace.shownSeconds = raw;
            pace.shownAt = now;
            return;
        }
        double aged = Math.max(0, pace.shownSeconds - (now - pace.shownAt) / 1000.0D);
        pace.shownAt = now;
        double error = raw - aged;
        double deadband = Math.max(3.0D, aged * 0.1D);
        if (Math.abs(error) <= deadband) {
            pace.shownSeconds = aged;
            return;
        }
        double delta = error * 0.4D;
        double cap = Math.max(3.0D, raw * 0.1D);
        if (delta > cap) {
            delta = cap;
        } else if (delta < -cap) {
            delta = -cap;
        }
        pace.shownSeconds = Math.max(0, aged + delta);
    }

    private static double paceRate(Pace pace, BlueprintPayloads.JobLine job) {
        double lifetime = 0;
        double worked = job.workedTicks() / 20.0D;
        if (worked >= 8.0D && job.done() > 0) {
            lifetime = job.done() / worked;
        }
        double window = 0;
        if (pace.samples.size() >= 2) {
            Sample first = pace.samples.peekFirst();
            Sample last = pace.samples.peekLast();
            double span = (last.at - first.at) / 1000.0D;
            int gained = last.done - first.done;
            if (span >= 8.0D && gained > 0) {
                window = gained / span;
            }
        }
        if (window > 0) {
            return window;
        }
        if (pace.shownSeconds >= 0) {
            return 0;
        }
        return lifetime;
    }

    private static final class Sample {
        private final long at;
        private final int done;

        private Sample(long at, int done) {
            this.at = at;
            this.done = done;
        }
    }

    private static final class Pace {
        private int done;
        private long shownAt;
        private double shownSeconds = -1;
        private final ArrayDeque<Sample> samples = new ArrayDeque<>();
    }

    public static void updateFlags() {
        BlueprintClientFlags.capture = mode == Mode.CAPTURE || mode == Mode.SAVING;
        BlueprintClientFlags.build = mode == Mode.BUILD;
        BlueprintClientFlags.suppressController = BlueprintClientFlags.capture || BlueprintClientFlags.build;
        rememberMode();
    }

    private static int rememberedMode = -1;
    private static int rememberedStyle = -1;
    private static int rememberedTool = -1;
    private static String rememberedBuild = "";
    /** Last Shape (2) or Place (5) leaf, so scrolling back to Build restores that sub-mode. */
    private static int rememberedBuildLeaf = 5;

    private static int currentBuildTool() {
        if (mirrorAim) {
            return 1;
        }
        if (shapeAim) {
            return 2;
        }
        if (bindSupply || bindPort != null) {
            return 3;
        }
        if (exchangeAim) {
            return 4;
        }
        if (placeAim) {
            return 5;
        }
        return 0;
    }

    private static void rememberMode() {
        int modeId = switch (mode) {
            case CAPTURE, SAVING -> 1;
            case BUILD -> 2;
            case JOBS -> 3;
            case MANAGE -> 4;
            case INFO -> 5;
            case LINK -> 6;
            case MINE -> 7;
            default -> 0;
        };
        if (modeId == 0) {
            return;
        }
        String id = rememberedBuild;
        if (mode == Mode.BUILD && buildId != null) {
            id = buildId.toString();
        } else if (id.isEmpty()) {
            String stored = com.wrights.WrightsClientConfig.LAST_BUILD.get();
            id = stored == null ? "" : stored;
        }
        int style = captureStyle.ordinal();
        int tool = modeId == 2 ? currentBuildTool() : rememberedTool >= 0
                ? rememberedTool
                : com.wrights.WrightsClientConfig.LAST_BUILD_TOOL.get();
        if (modeId == rememberedMode && style == rememberedStyle && tool == rememberedTool && id.equals(rememberedBuild)) {
            return;
        }
        rememberedMode = modeId;
        rememberedStyle = style;
        rememberedTool = tool;
        rememberedBuild = id;
        com.wrights.WrightsClientConfig.setLastMode(modeId, style, tool, id);
    }

    /** Drop Shape / Mirror / Exchange / Bind-inventory aims without changing mode or remembered tool. */
    public static void clearBuildAims() {
        mirrorAim = false;
        shapeAim = false;
        exchangeAim = false;
        placeAim = false;
        bridgeActive = false;
        bindSupply = false;
        bindFromMenu = false;
    }

    /** Leave wrightport Bind Chest aim (tool switch, cancel, or finished bind). */
    public static void clearPortChestAim() {
        bindPort = null;
    }

    /** Restore Mirror / Shape / Exchange / Bind inventory after Build mode comes back. */
    public static void applyLastBuildTool() {
        // Port-chest bind is exclusive — do not restore Place/Shape over it after Bind Chest.
        if (bindPort != null) {
            return;
        }
        clearBuildAims();
        int tool = com.wrights.WrightsClientConfig.LAST_BUILD_TOOL.get();
        if (tool == 1 && BuildModes.mirror()) {
            mirrorAim = true;
            WrightsClientConfig.setMirrorBlocks(mirrorBlocksAllowed(WrightsClientConfig.mirrorBlocks()));
        } else if (tool == 2 && BuildModes.shape()) {
            shapeAim = true;
            rememberedBuildLeaf = 2;
        } else if (tool == 3) {
            bindSupply = true;
        } else if (tool == 4 && BuildModes.exchange()) {
            exchangeAim = true;
            if (WrightsClientConfig.exchangeForm().stairsPath()) {
                WrightsClientConfig.applyExchangeForm(Shapes.ExchangeForm.FLOOR.ordinal(), null);
            }
        } else if (tool == 5 && WrightsConfig.allowPlaceTool()) {
            // A saved Look style is not a tool. Shape places that form at look, or on the
            // anchor when use-anchor is already on.
            if (WrightsClientConfig.placeStyle() == 0 && BuildModes.shape()) {
                shapeAim = true;
                rememberedBuildLeaf = 2;
            } else {
                if (WrightsClientConfig.placeStyle() == 0) {
                    WrightsClientConfig.setPlaceStyle(1);
                }
                placeAim = true;
                rememberedBuildLeaf = 5;
            }
        }
        rememberedTool = currentBuildTool();
    }

    public static void prepareJoin() {
        resetSession(Minecraft.getInstance());
        int style = WrightsClientConfig.LAST_STYLE.get();
        CaptureStyle[] styles = CaptureStyle.values();
        captureStyle = styles[Math.clamp(style, 0, styles.length - 1)];
    }

    /** Release server-owned data even when the player disconnects during a preview or dock fly-in. */
    static void resetSession(Minecraft minecraft) {
        endDockCamera(minecraft);
        dockWaitRemaining = 0;
        Research.resetClient();
        MineTool.stop();
        OreMap.clear();
        clearLocal();
        clearBuildAims();
        clearPortChestAim();
        clearShapeLookSnap();
        generation = seq = clearedGeneration = -1;
        captureDirty = false;
        pendingShape = null;
        solidA = solidB = moveOriginA = moveOriginB = null;
        solidCount = boxSlot = moveSlot = -1;
        styleHudTicks = bridgeCooldown = buildCooldown = pickCooldown = 0;
        styleAnnounce = mainPicker = false;
        rememberedMode = rememberedStyle = rememberedTool = -1;
        rememberedBuildLeaf = 5;
        rememberedBuild = "";
        restorePlacementPending = false;

        library = List.of();
        folders = List.of();
        openFolders = Set.of();
        libraryKnown = libraryGlobal = false;
        selected = editId = null;
        editGhosts = List.of();
        name = "Blueprint";
        editName = buildName = blueprintCleanKey = "";
        editX = editY = editZ = fullX = fullY = fullZ = viewX = viewY = viewZ = 1;
        editBlocks = blockCount = 0;
        editPivotX = editPivotY = editPivotZ = pivotX = pivotY = pivotZ = 0;
        anchor = null;
        storedSettings = storedAll = sampled = concealed = previewSampled = previewConcealed = false;

        activeBuilds.clear();
        activeCells = new Long2IntOpenHashMap();
        activeDimension = null;
        clearMarkedJobs();
        paces.clear();
        jobs = List.of();
        history = List.of();
        jobNotices.clear();
        dockNotice = null;
        busy = deployChosen = false;
        deployCount = 1;
        poolFree = poolStored = -1;
        markedWrights.clear();
        wrightSpots = Map.of();
        placedPorts = List.of();
        markedPorts.clear();
        placedDim = "";
        placedPos = BlockPos.ZERO;
        placedSwarm = Swarm.EMPTY;
        placedKnown = placedMissing = false;

        supplyBound = digitalOnline = digitalBound = portGlowLine = false;
        supplyPos = digitalPos = portChestHighlightPos = portGlowPos = portGlowAnchor = mirrorGlowPos = shapeGlowPos = null;
        portGlowDim = mirrorGlowDim = shapeGlowDim = digitalDim = "";
        supplyHighlightUntil = portChestHighlightUntil = portGlowUntil = mirrorGlowUntil = shapeGlowUntil = 0L;
        digitalLines = List.of();
        digitalUseTip = List.of();
        digitalKind = noticeColor = 0;
        digitalInfoAt = digitalUseUntil = noticeUntil = centerTipUntil = 0L;
        notice = centerTip = Component.empty();
    }

    public static void releaseSelection() {
        cornerA = null;
        cornerB = null;
        boxDragging = false;
        moveGrabbed = false;
        clearCapturePreview();
    }

    public static void showCapturePreview(List<Ghost> ghosts, boolean concealed) {
        captureGhosts = ghosts == null ? List.of() : ghosts;
        captureConcealed = concealed;
    }

    public static void clearCapturePreview() {
        captureGhosts = List.of();
        captureConcealed = false;
    }

    private static boolean resumeSent;

    public static void forgetMode() {
        WrightsClientConfig.setLastMode(0, captureStyle.ordinal(), currentBuildTool(), "");
        rememberedMode = 0;
        rememberedTool = currentBuildTool();
        rememberedBuild = "";
    }

    /**
     * Put the local task away so the next hold always runs {@link #tryResume()} from config.
     * Server session stays; Resume / CaptureSync brings corners and build draft back.
     */
    public static void noteUnequipped() {
        if (mode != Mode.NONE || cornerA != null || cornerB != null || buildId != null || !ghosts.isEmpty()) {
            if (mode != Mode.NONE) {
                rememberMode();
            }
            mode = Mode.NONE;
            clearBuildAims();
            buildId = null;
            ghosts = List.of();
            concealed = false;
            follow = false;
            cornerA = null;
            cornerB = null;
            editingId = null;
            boxDragging = false;
            moveGrabbed = false;
            clearCapturePreview();
            updateFlags();
        }
        resumeSent = false;
    }

    public static void tryResume() {
        if (mode != Mode.NONE || resumeSent || !Research.clientReady()) {
            return;
        }
        resumeSent = true;
        int last = com.wrights.WrightsClientConfig.LAST_MODE.get();
        if (last == 3 && WrightsConfig.allowJobs()) {
            enterJobs();
            return;
        }
        // 4 was Manage on the controller — that task lives on the B menu now.
        if (last == 5 && WrightsConfig.allowInfo()) {
            enterInfo();
            return;
        }
        if (last == 6 && WrightsConfig.allowLink()) {
            enterLink();
            return;
        }
        if (last == 7 && WrightsConfig.allowMining()) {
            enterMine();
            return;
        }
        if (last == 2 && WrightsConfig.allowPlace()) {
            java.util.UUID id = net.minecraft.Util.NIL_UUID;
            String raw = com.wrights.WrightsClientConfig.LAST_BUILD.get();
            if (raw != null && !raw.isBlank()) {
                try {
                    id = java.util.UUID.fromString(raw);
                } catch (IllegalArgumentException ignored) {
                    id = net.minecraft.Util.NIL_UUID;
                }
            }
            // Drop a missing or locked blueprint so Build (and Shape/Mirror) still resumes.
            if (!BuildModes.blueprints() || !id.equals(net.minecraft.Util.NIL_UUID) && libraryKnown && summary(id) == null) {
                id = net.minecraft.Util.NIL_UUID;
            }
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.wrights.network.BlueprintPayloads.Resume(2, id));
            return;
        }
        if (last == 1 && WrightsConfig.allowCapture() && BuildModes.blueprints()) {
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                    new com.wrights.network.BlueprintPayloads.Resume(1, net.minecraft.Util.NIL_UUID));
            return;
        }
        // New player / no last task / retired Manage: Place until Blueprints is researched,
        // then New blueprint (box is the default lastStyle).
        enterDefaultNew();
    }

    /**
     * Never leave the controller on Ready while it is held — restore the last task, or New box.
     * Safe to call every tick; no-ops when already on a task or the tool is not equipped.
     */
    public static void ensureMode() {
        if (mode != Mode.NONE) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !com.wrights.item.ControllerItem.isHeld(minecraft.player)) {
            return;
        }
        resumeSent = false;
        tryResume();
    }

    /**
     * Put away a tool the player has not researched: the last one used in creative mode or before
     * the project was taken away. Place takes over, or the first tool the server allows.
     */
    static void leaveLockedTool() {
        ResearchNode needed = toolResearch();
        if (needed != null && Research.clientReady() && !BuildModes.known(needed)) {
            enterOpenTool();
        }
    }

    /** What the Build tool in hand needs researched, or null. Binding a chest and Place need nothing. */
    private static ResearchNode toolResearch() {
        if (mode == Mode.CAPTURE) {
            return ResearchNode.BLUEPRINTS;
        }
        if (mode != Mode.BUILD || bindSupply || bindPort != null || placeAim) {
            return null;
        }
        return mirrorAim ? ResearchNode.MIRROR
                : shapeAim ? ResearchNode.SHAPE
                : exchangeAim ? ResearchNode.EXCHANGE
                : ResearchNode.BLUEPRINTS;
    }

    /** Place, or the first other thing this player may use. Changes nothing when there is none. */
    private static void enterOpenTool() {
        boolean build = WrightsConfig.allowPlace();
        if (build && WrightsConfig.allowPlaceTool()) {
            selectPlaceTool();
        } else if (build && BuildModes.shape()) {
            selectShapeTool();
        } else if (build && BuildModes.exchange()) {
            selectExchangeTool();
        } else if (build && BuildModes.mirror()) {
            selectMirrorMode(WrightsClientConfig.mirrorBlocks());
        } else if (WrightsConfig.allowJobs()) {
            enterJobs();
        } else if (WrightsConfig.allowInfo()) {
            enterInfo();
        } else if (WrightsConfig.allowLink()) {
            enterLink();
        }
    }

    /** First-hold / empty last-mode: New template with the saved style (defaults to box). */
    private static void enterDefaultNew() {
        if (!BuildModes.blueprints()) {
            enterOpenTool();
            return;
        }
        if (!WrightsConfig.allowCapture()) {
            if (WrightsConfig.allowPlace()) {
                enterBuildFromLast();
                applyLastBuildTool();
            } else if (WrightsConfig.allowJobs()) {
                enterJobs();
            } else if (WrightsConfig.allowInfo()) {
                enterInfo();
            } else if (WrightsConfig.allowLink()) {
                enterLink();
            }
            return;
        }
        int style = com.wrights.WrightsClientConfig.LAST_STYLE.get();
        CaptureStyle[] styles = CaptureStyle.values();
        captureStyle = styles[Math.max(0, Math.min(styles.length - 1, style))];
        // Brand-new config uses box; Move needs an existing box so fall back to box.
        if (captureStyle == CaptureStyle.MOVE) {
            captureStyle = CaptureStyle.BOX;
        }
        enterNewMode();
        rememberMode();
    }

    public static void beginCaptureLocal() {
        mode = Mode.CAPTURE;
        cornerA = null;
        cornerB = null;
        name = com.wrights.blueprint.BlueprintActions.suggestName(libraryNames());
        editingId = null;
        ghosts = List.of();
        clearCapturePreview();
        follow = false;
        boxDragging = false;
        moveGrabbed = false;
        moveOriginA = null;
        moveOriginB = null;
        captureDirty = false;
        clearedGeneration = generation;
        clearBuildAims();
        clearPortChestAim();
        styleHudTicks = STYLE_HUD_TICKS;
        updateFlags();
        rememberMode();
    }

    private static List<String> libraryNames() {
        List<String> names = new ArrayList<>();
        for (com.wrights.network.BlueprintPayloads.Summary summary : library) {
            names.add(summary.name());
        }
        return names;
    }

    public static void enterJobs() {
        leaveCapture();
        mode = Mode.JOBS;
        clearBuildAims();
        clearPortChestAim();
        updateFlags();
        rememberMode();
    }

    public static void enterManage() {
        if (dockWaiting()) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player != null) {
                minecraft.player.displayClientMessage(
                        net.minecraft.network.chat.Component.translatable("message.wrights.dock_wait_busy"), true);
            }
            return;
        }
        leaveCapture();
        mode = Mode.MANAGE;
        clearBuildAims();
        clearPortChestAim();
        updateFlags();
        rememberMode();
    }

    public static void enterInfo() {
        leaveCapture();
        mode = Mode.INFO;
        clearBuildAims();
        clearPortChestAim();
        updateFlags();
        rememberMode();
    }

    public static void enterLink() {
        leaveCapture();
        mode = Mode.LINK;
        clearBuildAims();
        clearPortChestAim();
        updateFlags();
        rememberMode();
    }

    /** Mining mode. Dig with me always starts switched off. */
    public static void enterMine() {
        leaveCapture();
        mode = Mode.MINE;
        clearBuildAims();
        clearPortChestAim();
        MineTool.stop();
        updateFlags();
        rememberMode();
    }

    /** True once New has been left for Build, so coming back starts a blank capture. */
    private static boolean captureDirty;
    /** Server generation at the moment New was cleared. Older syncs must not restore that box. */
    private static int clearedGeneration = -1;

    public static void enterNewMode() {
        if (mode == Mode.SAVING) {
            return;
        }
        beginCaptureLocal();
        PacketDistributor.sendToServer(new BlueprintPayloads.StartCapture());
    }

    public static void enterBuildFromLast() {
        if (mode == Mode.BUILD && buildId != null) {
            return;
        }
        UUID id = BuildModes.blueprints() ? lastBlueprintId() : null;
        BlueprintPayloads.Summary known = summary(id);
        if (known != null) {
            armBuild(known);
            PacketDistributor.sendToServer(new BlueprintPayloads.BeginBuild(known.id()));
            return;
        }
        mode = Mode.BUILD;
        buildId = null;
        buildName = "";
        ghosts = List.of();
        follow = false;
        clearBuildAims();
        cornerA = null;
        cornerB = null;
        boxDragging = false;
        moveGrabbed = false;
        clearCapturePreview();
        updateFlags();
        UUID send = id != null && !libraryKnown ? id : Util.NIL_UUID;
        PacketDistributor.sendToServer(new BlueprintPayloads.BeginBuild(send));
    }

    /**
     * Controller scroll tasks, in scroll order. Manage is only on the B menu now.
     * Ids: 0 Building, 4 Mining, 1 Jobs, 2 Info, 3 Link.
     */
    /** Main modes the server allows, in Shift-list order. 0 Build, 4 Mining, 1 Jobs, 2 Info, 3 Link. */
    public static int[] mainModeIds() {
        return mainModes();
    }

    /** Which main mode is on, by the ids of {@link #mainModeIds()}; -1 for none. */
    public static int currentMainMode() {
        if (MineTool.active()) {
            return 4;
        }
        return switch (mode) {
            case CAPTURE, SAVING, BUILD -> 0;
            case JOBS -> 1;
            case INFO -> 2;
            case LINK -> 3;
            case MINE -> 4;
            default -> -1;
        };
    }

    private static int[] mainModes() {
        int count = 0;
        if (WrightsConfig.showBuilding()) {
            count++;
        }
        if (WrightsConfig.allowMining()) {
            count++;
        }
        if (WrightsConfig.allowJobs()) {
            count++;
        }
        if (WrightsConfig.allowInfo()) {
            count++;
        }
        if (WrightsConfig.allowLink()) {
            count++;
        }
        int[] modes = new int[Math.max(1, count)];
        int n = 0;
        if (WrightsConfig.showBuilding()) {
            modes[n++] = 0;
        }
        if (WrightsConfig.allowMining()) {
            modes[n++] = 4;
        }
        if (WrightsConfig.allowJobs()) {
            modes[n++] = 1;
        }
        if (WrightsConfig.allowInfo()) {
            modes[n++] = 2;
        }
        if (WrightsConfig.allowLink()) {
            modes[n++] = 3;
        }
        if (n == 0) {
            return new int[0];
        }
        if (n == modes.length) {
            return modes;
        }
        int[] trimmed = new int[n];
        System.arraycopy(modes, 0, trimmed, 0, n);
        return trimmed;
    }

    /**
     * Shift+scroll walks one long list: the tools of the main mode you are in, then on into
     * the next main mode. Scrolling down lands on that mode's first tool, scrolling up on its last.
     * Jobs, Info and Link have no tools, so one step moves straight past them.
     */
    public static void shiftScroll(int direction) {
        int main = currentMainMode();
        if (main == 0) {
            // Saving a name keeps you where you are; the list only shows it.
            if (mode == Mode.SAVING || !buildToolAtEnd(direction)) {
                cycleBuildTool(direction);
                return;
            }
        } else if (main == 4 && MineTool.step(direction)) {
            return;
        }
        stepMainMode(direction, true);
    }

    /** True when the next Shift step in {@code direction} would wrap past the first or last Build tool. */
    private static boolean buildToolAtEnd(int direction) {
        ShiftModel model = shiftModel();
        if (model.picks.isEmpty()) {
            return true;
        }
        int at = model.anchorSlot();
        if (at < 0) {
            return false;
        }
        for (int i = at + direction; i >= 0 && i < model.picks.size(); i += direction) {
            if (model.picks.get(i).enabled) {
                return false;
            }
        }
        return true;
    }

    public static void cycleMainMode(int delta) {
        stepMainMode(delta, false);
    }

    /**
     * @param intoTools true from Shift+scroll: land on the first tool of the new mode when
     *                  scrolling down, or its last tool when scrolling up. Ctrl+Shift+scroll
     *                  keeps the tool you last used there.
     */
    private static void stepMainMode(int delta, boolean intoTools) {
        int[] modes = mainModes();
        if (modes.length == 0) {
            return;
        }
        int current = switch (mode) {
            case CAPTURE, SAVING, BUILD -> 0;
            case JOBS -> 1;
            case INFO -> 2;
            case LINK -> 3;
            case MINE -> 4;
            default -> -1;
        };
        int at = 0;
        for (int i = 0; i < modes.length; i++) {
            if (modes[i] == current) {
                at = i;
                break;
            }
        }
        if (current < 0) {
            at = delta > 0 ? -1 : 0;
        }
        int next = modes[Math.floorMod(at + delta, modes.length)];
        if (next == 0) {
            enterBuildFromLast();
            applyLastBuildTool();
            if (intoTools) {
                enterBuildAtEnd(delta > 0);
            }
            rememberMode();
        } else if (next == 1) {
            enterJobs();
        } else if (next == 2) {
            enterInfo();
        } else if (next == 4) {
            enterMine();
            if (intoTools) {
                MineTool.enterAt(delta > 0);
            }
        } else {
            enterLink();
        }
        // From Shift, a mode with tools announces the tool; Jobs / Info / Link announce the mode.
        mainPicker = !intoTools || next == 1 || next == 2 || next == 3;
        styleHudTicks = STYLE_HUD_TICKS;
        styleAnnounce = true;
    }

    /** Pick Build's first tool ({@code first}) or its last one, as if scrolling onto it. */
    private static void enterBuildAtEnd(boolean first) {
        ShiftModel model = shiftModel();
        int size = model.picks.size();
        for (int step = 0; step < size; step++) {
            Pick pick = model.picks.get(first ? step : size - 1 - step);
            if (pick.enabled) {
                model.apply(pick, first ? 1 : -1);
                return;
            }
        }
    }

    private static UUID lastBlueprintId() {
        UUID saved = parseId(rememberedBuild);
        if (saved == null) {
            saved = parseId(com.wrights.WrightsClientConfig.LAST_BUILD.get());
        }
        if (saved != null && (!libraryKnown || summary(saved) != null)) {
            return saved;
        }
        UUID best = null;
        long bestTime = 0L;
        for (BlueprintPayloads.Summary entry : library) {
            if (entry.lastUsed() > bestTime) {
                bestTime = entry.lastUsed();
                best = entry.id();
            }
        }
        return best;
    }

    private static BlueprintPayloads.Summary summary(UUID id) {
        if (id == null) {
            return null;
        }
        for (BlueprintPayloads.Summary entry : library) {
            if (entry.id().equals(id)) {
                return entry;
            }
        }
        return null;
    }

    private static UUID parseId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            UUID id = UUID.fromString(raw);
            return id.equals(Util.NIL_UUID) ? null : id;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public static BlueprintPayloads.JobLine jobAimed() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return null;
        }
        String here = minecraft.level.dimension().location().toString();
        Vec3 eye = minecraft.player.getEyePosition();
        Vec3 end = eye.add(minecraft.player.getViewVector(1.0F).scale(WrightsConfig.MAX_RANGE.getAsInt()));
        BlueprintPayloads.JobLine best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlueprintPayloads.JobLine job : jobs) {
            if (job.finished() || job.saving() || !here.equals(job.dimension())) {
                continue;
            }
            BlockPos origin = job.origin();
            AABB box = new AABB(
                    origin.getX(),
                    origin.getY(),
                    origin.getZ(),
                    origin.getX() + Math.max(1, job.sizeX()),
                    origin.getY() + Math.max(1, job.sizeY()),
                    origin.getZ() + Math.max(1, job.sizeZ()));
            var hit = box.clip(eye, end);
            if (hit.isEmpty()) {
                continue;
            }
            double distance = hit.get().distanceToSqr(eye);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = job;
            }
        }
        return best;
    }

    private static void leaveCapture() {
        if (mode != Mode.CAPTURE && mode != Mode.SAVING) {
            return;
        }
        PacketDistributor.sendToServer(new BlueprintPayloads.CaptureCancel());
        cornerA = null;
        cornerB = null;
        editingId = null;
        boxDragging = false;
        moveGrabbed = false;
    }

    public static void markSaving() {
        mode = Mode.SAVING;
        updateFlags();
    }

    public static void clearLocal() {
        mode = Mode.NONE;
        resumeSent = false;
        cornerA = null;
        cornerB = null;
        editingId = null;
        buildId = null;
        ghosts = List.of();
        clearCapturePreview();
        follow = false;
        boxDragging = false;
        moveGrabbed = false;
        updateFlags();
    }

    public static void armBuild(BlueprintPayloads.Summary summary) {
        mode = Mode.BUILD;
        buildId = summary.id();
        buildName = summary.name();
        fullX = Math.max(1, summary.sizeX());
        fullY = Math.max(1, summary.sizeY());
        fullZ = Math.max(1, summary.sizeZ());
        viewX = fullX;
        viewY = fullY;
        viewZ = fullZ;
        blockCount = summary.blocks();
        sampled = false;
        concealed = false;
        ghosts = List.of();
        follow = true;
        anchor = lookTarget();
        pivotX = 0;
        pivotY = 0;
        pivotZ = 0;
        cornerA = null;
        cornerB = null;
        clearCapturePreview();
        // Menu Build always means Use template — leave Shape / Mirror / Bind inventory.
        // Do not rememberMode here: hotbar entry calls armBuild then applyLastBuildTool.
        clearBuildAims();
        restorePlacementPending = true;
        updateFlags();
    }

    public static void applyLibrary(BlueprintPayloads.LibrarySync payload) {
        library = List.copyOf(payload.entries());
        folders = List.copyOf(payload.folders());
        openFolders = Set.copyOf(payload.open());
        busy = payload.busy();
        libraryGlobal = payload.global();
        libraryKnown = true;
        if (selected != null && library.stream().noneMatch(entry -> entry.id().equals(selected))
                && folders.stream().noneMatch(folder -> folder.id().equals(selected))) {
            selected = null;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof WrightsMenuScreen menu) {
            menu.refresh();
        }
    }

    public static void setLibraryScope(boolean global) {
        if (libraryGlobal == global && libraryKnown) {
            return;
        }
        libraryGlobal = global;
        libraryKnown = false;
        selected = null;
        PacketDistributor.sendToServer(new BlueprintPayloads.LibraryRequest(global));
    }

    public static void setOpenLocal(UUID id, boolean open) {
        Set<UUID> next = new HashSet<>(openFolders);
        if (open) {
            next.add(id);
        } else {
            next.remove(id);
        }
        openFolders = Set.copyOf(next);
    }

    public static void toggleFavoriteLocal(UUID id) {
        List<BlueprintPayloads.Summary> next = new ArrayList<>(library.size());
        for (BlueprintPayloads.Summary summary : library) {
            next.add(summary.id().equals(id) ? summary.withFavorite(!summary.favorite()) : summary);
        }
        library = List.copyOf(next);
    }

    public static void applyCapture(BlueprintPayloads.CaptureSync payload) {
        Mode previous = mode;
        int previousGeneration = generation;
        boolean hadBoth = cornerA != null && cornerB != null;
        Mode incoming = modeOf(payload.mode());
        boolean apply = payload.generation() > generation || (payload.generation() == generation && payload.seq() >= seq);
        if (apply) {
            boolean keepLive = boxDragging && incoming == Mode.CAPTURE && payload.hasA() && !payload.hasB();
            BlockPos liveB = cornerB;
            generation = payload.generation();
            seq = payload.seq();
            name = payload.name();
            editingId = payload.hasEdit() ? payload.editId() : null;
            cornerA = payload.hasA() ? payload.cornerA() : null;
            cornerB = payload.hasB() ? payload.cornerB() : null;
            if (keepLive && liveB != null) {
                cornerB = liveB;
            }
            if (incoming == Mode.CAPTURE && payload.generation() <= clearedGeneration) {
                cornerA = null;
                cornerB = null;
                boxDragging = false;
            }
            // Client tasks (and Build) must not be wiped to Ready by a late CaptureCancel NONE sync.
            boolean keepTask = previous == Mode.JOBS || previous == Mode.MANAGE
                    || previous == Mode.INFO || previous == Mode.LINK
                    || previous == Mode.MINE
                    || previous == Mode.BUILD;
            if (incoming == Mode.NONE && keepTask) {
                cornerA = null;
                cornerB = null;
                editingId = null;
                boxDragging = false;
                if (previous != Mode.BUILD) {
                    buildId = null;
                    ghosts = List.of();
                    concealed = false;
                    follow = false;
                }
                clearCapturePreview();
            } else {
                mode = incoming;
                if (incoming == Mode.NONE) {
                    resumeSent = false;
                }
                if (incoming != Mode.CAPTURE) {
                    boxDragging = false;
                } else if (previous != Mode.CAPTURE) {
                    styleHudTicks = Math.max(styleHudTicks, STYLE_HUD_TICKS);
                }
                if (incoming != Mode.BUILD) {
                    buildId = null;
                    ghosts = List.of();
                    concealed = false;
                    follow = false;
                    if (incoming == Mode.CAPTURE || incoming == Mode.SAVING) {
                        clearBuildAims();
                        clearPortChestAim();
                    }
                } else if (previous != Mode.BUILD) {
                    applyLastBuildTool();
                }
                if ((incoming != Mode.CAPTURE && incoming != Mode.SAVING) || cornerA == null || cornerB == null) {
                    clearCapturePreview();
                }
                if (mode != Mode.NONE) {
                    rememberMode();
                }
            }
        }
        updateFlags();
        if (mode == Mode.NONE) {
            ensureMode();
        }
        Minecraft minecraft = Minecraft.getInstance();
        boolean hasBoth = cornerA != null && cornerB != null;
        if (apply && !boxDragging && mode == Mode.CAPTURE && hasBoth && (!hadBoth || payload.generation() > previousGeneration)) {
            if (!(minecraft.screen instanceof BlueprintAdjustScreen)) {
                minecraft.setScreen(new BlueprintAdjustScreen());
            }
        }
        if (previous == Mode.SAVING && mode == Mode.CAPTURE && hasBoth && minecraft.screen == null) {
            minecraft.setScreen(new BlueprintAdjustScreen());
        }
        if (minecraft.screen instanceof BlueprintAdjustScreen adjust) {
            adjust.refresh();
        }
        if (minecraft.screen instanceof WrightsMenuScreen menu) {
            menu.refresh();
        }
    }

    public static void applyPreview(BlueprintPayloads.Preview payload) {
        Minecraft minecraft = Minecraft.getInstance();
        List<Ghost> parsed = new ArrayList<>();
        for (BlueprintPayloads.Bit bit : payload.bits()) {
            BlockState state = Block.stateById(bit.stateId());
            if (state.isAir()) {
                continue;
            }
            int rgb = 0x8AA0B8;
            if (minecraft.level != null && minecraft.player != null) {
                int color = state.getMapColor(minecraft.level, minecraft.player.blockPosition()).col;
                if (color != 0) {
                    rgb = color;
                }
            }
            parsed.add(new Ghost(
                    Short.toUnsignedInt(bit.x()),
                    Short.toUnsignedInt(bit.y()),
                    Short.toUnsignedInt(bit.z()),
                    channel(rgb, 16),
                    channel(rgb, 8),
                    channel(rgb, 0),
                    bit.stateId()));
        }
        editGhosts = parsed;
        boolean switching = editId == null || !payload.id().equals(editId);
        editId = payload.id();
        editName = payload.name();
        editX = Math.max(1, payload.sizeX());
        editY = Math.max(1, payload.sizeY());
        editZ = Math.max(1, payload.sizeZ());
        editBlocks = payload.blocks();
        previewSampled = payload.sampled();
        previewConcealed = payload.concealed();
        storedSettings = payload.storedSettings();
        storedAll = payload.storedAll();
        editPivotX = clamp(payload.anchorX(), editX);
        editPivotY = clamp(payload.anchorY(), editY);
        editPivotZ = clamp(payload.anchorZ(), editZ);
        if (payload.forBuild()) {
            boolean wasBuild = mode == Mode.BUILD;
            boolean same = wasBuild && payload.id().equals(buildId);
            boolean sizeChanged = fullX != editX || fullY != editY || fullZ != editZ;
            // Hotbar / style-wheel entry restores last Shape/Mirror/Bind tool.
            // Explicit menu Build (armBuild) already chose Use template via restorePlacementPending.
            if (!wasBuild && !restorePlacementPending) {
                applyLastBuildTool();
            }
            mode = Mode.BUILD;
            buildId = payload.id();
            buildName = payload.name();
            fullX = editX;
            fullY = editY;
            fullZ = editZ;
            blockCount = payload.blocks();
            sampled = payload.sampled();
            concealed = payload.concealed();
            ghosts = parsed;
            pivotX = editPivotX;
            pivotY = editPivotY;
            pivotZ = editPivotZ;
            if (!same || sizeChanged) {
                viewX = fullX;
                viewY = fullY;
                viewZ = fullZ;
            }
            if (!same) {
                follow = true;
                anchor = lookTarget();
                deployChosen = false;
            }
            // Restore saved paste options when starting/reselecting a blueprint, not on mid-place mesh refreshes.
            if (restorePlacementPending || !same || !wasBuild) {
                applySavedPlacementOptions(payload);
                restorePlacementPending = false;
                markBlueprintClean(false);
            }
            cornerA = null;
            cornerB = null;
        } else if (switching || payload.openEditor()) {
            applySavedPlacementOptions(payload);
            restorePlacementPending = false;
            markBlueprintClean(true);
        }
        updateFlags();
        if (payload.openEditor()) {
            if (!(minecraft.screen instanceof BlueprintEditScreen)) {
                minecraft.setScreen(new BlueprintEditScreen());
            }
        } else if (payload.forBuild() && minecraft.screen instanceof BlueprintAdjustScreen) {
            // Menu Build already closes itself. Do not dismiss WrightsMenuScreen here —
            // silent Resume after join would slam shut a menu the player just opened with B.
            minecraft.setScreen(null);
        }
        if (minecraft.screen instanceof WrightsMenuScreen menu) {
            menu.refresh();
        }
        if (minecraft.screen instanceof BlueprintEditScreen editor) {
            editor.refresh();
        }
        if (minecraft.screen instanceof PlacementScreen placement) {
            placement.refresh();
        }
    }

    /**
     * Load place/void/NBT toggles from the blueprint payload. Session-only changes stay until the next
     * start; they are not written back to the blueprint unless the player saves it.
     */
    private static void applySavedPlacementOptions(BlueprintPayloads.Preview payload) {
        WrightsClientConfig.setPlaceFluids(payload.placeFluids());
        WrightsClientConfig.setVoidBlocks(payload.voidBlocks());
        WrightsClientConfig.setVoidFluids(payload.voidFluids());
        WrightsClientConfig.setVoidNbt(payload.voidNbt());
        WrightsClientConfig.setPlaceNbtBlocks(true);
        // placeAll and placeSettings clear each other — prefer a full copy when the blueprint has one.
        if (payload.storedAll()) {
            WrightsClientConfig.setPlaceNbtAll(true);
        } else {
            WrightsClientConfig.setPlaceNbtAll(false);
            WrightsClientConfig.setPlaceNbtSettings(payload.storedSettings());
        }
    }

    /** Call before BeginBuild so a reselected blueprint restores its saved options. */
    public static void markRestorePlacement() {
        restorePlacementPending = true;
    }

    public static int placeableBlocks() {
        if (blockCount <= 0) {
            return 0;
        }
        boolean smaller = viewX < fullX || viewY < fullY || viewZ < fullZ;
        if (!smaller || sampled || ghosts.isEmpty()) {
            return blockCount;
        }
        int inside = 0;
        for (Ghost ghost : ghosts) {
            if (ghost.x() < viewX && ghost.y() < viewY && ghost.z() < viewZ) {
                inside++;
            }
        }
        return inside > 0 ? inside : blockCount;
    }

    public static void showJobDone(net.minecraft.network.chat.Component name, net.minecraft.network.chat.Component detail, int seconds) {
        showJobDone(net.minecraft.network.chat.Component.empty(), name, detail, seconds);
    }

    public static void showJobDone(
            net.minecraft.network.chat.Component header,
            net.minecraft.network.chat.Component name,
            net.minecraft.network.chat.Component detail,
            int seconds) {
        // Timed job finishes under the Options minimum are skipped to avoid toast spam.
        // seconds < 0 is a status notice (return / rejoin / etc.) and always shows.
        if (seconds >= 0 && seconds < com.wrights.WrightsClientConfig.jobDoneMinSeconds()) {
            return;
        }
        net.minecraft.network.chat.Component title = name == null ? net.minecraft.network.chat.Component.translatable("hud.wrights.tool_build") : name;
        net.minecraft.network.chat.Component line = detail == null ? net.minecraft.network.chat.Component.empty() : detail;
        net.minecraft.network.chat.Component top = header == null ? net.minecraft.network.chat.Component.empty() : header;
        jobNotices.add(new JobNotice(top, title, line, seconds));
        while (jobNotices.size() > 3) {
            jobNotices.remove(0);
        }
    }

    public static void showDockToast(com.wrights.network.BlueprintPayloads.DockToast toast) {
        if (toast == null || toast.docked() + toast.digital() + toast.dropped() <= 0) {
            return;
        }
        dockNotice = new DockNotice(toast);
    }

    /** Hangar-add fly-ins still in the air. Hangar stays closed until this hits zero. */
    public static int dockWaitRemaining;
    /** Camera type before a hangar-add dock fly-in forced third-person back. */
    private static CameraType dockSavedCamera;
    private static boolean dockCameraActive;

    public static boolean dockWaiting() {
        return dockWaitRemaining > 0;
    }

    public static void dockWait(com.wrights.network.BlueprintPayloads.DockWait payload) {
        if (payload == null) {
            return;
        }
        int next = Math.max(0, payload.remaining());
        dockWaitRemaining = next;
        Minecraft minecraft = Minecraft.getInstance();
        boolean watch = WrightsClientConfig.DOCK_WATCH.get();
        if (next > 0) {
            if (watch) {
                if (minecraft.screen instanceof PersonalHangarScreen || minecraft.screen instanceof WrightportScreen) {
                    minecraft.setScreen(null);
                }
                beginDockCamera(minecraft);
            }
            return;
        }
        endDockCamera(minecraft);
        // Server reopens the personal/placed hangar after the fly-in.
    }

    private static void beginDockCamera(Minecraft minecraft) {
        if (minecraft == null || minecraft.options == null) {
            return;
        }
        if (!dockCameraActive) {
            dockSavedCamera = minecraft.options.getCameraType();
            dockCameraActive = true;
        }
        minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
    }

    private static void endDockCamera(Minecraft minecraft) {
        if (!dockCameraActive) {
            return;
        }
        dockCameraActive = false;
        CameraType restore = dockSavedCamera;
        dockSavedCamera = null;
        if (minecraft != null && minecraft.options != null && restore != null) {
            minecraft.options.setCameraType(restore);
        }
    }

    public static void applyDeploy() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        com.wrights.drone.Swarm swarm = com.wrights.drone.Wrightports.swarm(minecraft.player);
        int next = WrightsClientConfig.deployTarget(freeWrights(), placeableBlocks(), viewX, viewY, viewZ, exchangeToolActive() || placeToolActive());
        if (next <= 0 || next == swarm.assignCount()) {
            return;
        }
        com.wrights.drone.Wrightports.replaceWorn(minecraft.player, swarm.withAssign(next));
        PacketDistributor.sendToServer(new BlueprintPayloads.SetAssign(next));
    }

    public static void applyPool(int free, int stored) {
        poolFree = Math.max(0, free);
        poolStored = Math.max(0, stored);
        clampDeploy();
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof PlacementScreen screen) {
            screen.refresh();
        }
    }

    public static int deployCap() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return 0;
        }
        int blocks = Math.max(0, placeableBlocks());
        if (blocks <= 0) {
            return 0;
        }
        int stored = knownStored();
        if (stored <= 0) {
            return 0;
        }
        int free = knownFree();
        if (free <= 0) {
            return 0;
        }
        boolean boosted = exchangeToolActive() || placeToolActive();
        int useful = WrightsConfig.usefulCrewFor(blocks, viewX, viewY, viewZ, bestFreeFabricator());
        int ceiling = Math.min(useful, WrightsConfig.maxWrightsPerJob(boosted));
        return Math.min(Math.max(1, WrightsClientConfig.droneCountFor(boosted)), Math.min(free, ceiling));
    }

    /** Wrights that can leave a worn port or a nearby placed wrightport. */
    public static int freeWrights() {
        return knownFree();
    }

    /** Best fabricator tier among free wrights the client can see. Apex when none are loaded. */
    private static int bestFreeFabricator() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return com.wrights.drone.WrightTier.APEX;
        }
        return com.wrights.drone.WrightHomes.bestFabricator(minecraft.player, WrightsClientState::wrightFree);
    }

    private static int knownFree() {
        if (poolFree >= 0) {
            return poolFree;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return 0;
        }
        return com.wrights.drone.WrightHomes.countUnits(minecraft.player, WrightsClientState::wrightFree);
    }

    private static int knownStored() {
        if (poolStored >= 0) {
            return poolStored;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return 0;
        }
        return com.wrights.drone.WrightHomes.countUnits(minecraft.player, id -> true);
    }

    private static boolean wrightFree(java.util.UUID id) {
        for (BlueprintPayloads.JobLine job : jobs) {
            if (!job.finished() && !job.saving() && job.crew().contains(id)) {
                return false;
            }
        }
        return true;
    }

    /** How many wrights this build can ask for. With nobody free, that is still the job's own limit. */
    public static int requestCap() {
        int blocks = Math.max(0, placeableBlocks());
        if (blocks <= 0) {
            return 0;
        }
        boolean boosted = exchangeToolActive() || placeToolActive();
        int useful = WrightsConfig.usefulCrewFor(blocks, viewX, viewY, viewZ, bestFreeFabricator());
        int ceiling = Math.min(useful, WrightsConfig.maxWrightsPerJob(boosted));
        int freeCap = deployCap();
        return freeCap > 0 ? freeCap : ceiling;
    }

    /** True when a new build should wait, because no wright is free to send right now. */
    public static boolean queueInstead() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return false;
        }
        if (minecraft.player.getAbilities().instabuild && !minecraft.player.isSpectator() && WrightsClientConfig.INSTANT_JOBS.get()) {
            return false;
        }
        return deployCap() <= 0 && requestCap() > 0;
    }

    /** Keeps this job's wright count inside what the port and the blueprint can use. */
    public static void clampDeploy() {
        int cap = requestCap();
        if (cap <= 0) {
            deployCount = 0;
            return;
        }
        if (!deployChosen) {
            if (deployCap() > 0) {
                deployCount = WrightsClientConfig.deployTarget(freeWrights(), placeableBlocks(), viewX, viewY, viewZ, exchangeToolActive() || placeToolActive());
            } else {
                int wanted = WrightsClientConfig.droneCount();
                deployCount = Math.max(1, wanted);
            }
        }
        deployCount = Mth.clamp(Math.max(1, deployCount), 1, cap);
    }

    /** Apply {@link WrightsUi#nudgeStep()} in {@code direction} (±1), clamped to {@code [min, max]}. */
    public static int stepped(int current, int direction, int min, int max) {
        if (max < min) {
            return min;
        }
        int step = WrightsUi.nudgeStep();
        return Mth.clamp(current + Integer.signum(direction) * step, min, max);
    }

    /**
     * Close the wrightport UI and put the held controller into Bind mode for that port
     * (right-click a chest inside the boundary; sneak-click to cancel).
     */
    public static boolean beginPortChest(BlockPos port) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return false;
        }
        if (!ControllerItem.isHeld(minecraft.player)) {
            minecraft.player.displayClientMessage(Component.translatable("message.wrights.need_controller"), true);
            return false;
        }
        if (port == null) {
            bindPort = null;
            return false;
        }
        leaveCapture();
        clearBuildAims();
        clearShapeLookSnap();
        mode = Mode.BUILD;
        bindPort = port.immutable();
        // Drop any armed blueprint follow so Place/Shape clicks cannot run under a Bind HUD.
        follow = false;
        styleHudTicks = STYLE_HUD_TICKS;
        styleAnnounce = true;
        updateFlags();
        minecraft.player.displayClientMessage(Component.translatable("hud.wrights.port_chest"), true);
        return true;
    }

    public static void finishPortChest(BlockPos chest) {
        if (bindPort == null || chest == null) {
            clearPortChestAim();
            return;
        }
        PacketDistributor.sendToServer(new BlueprintPayloads.BindPortChest(bindPort, chest, false));
        clearPortChestAim();
        WrightsInput.swallowUse = true;
    }

    /** True while aiming a wrightport supply chest (controller Bind tool for that port). */
    public static boolean portChestAim() {
        return bindPort != null;
    }

    public static void finishSupplyBind(BlockPos pos) {
        WrightsInput.swallowUse = true;
        supplyBound = true;
        supplyPos = pos.immutable();
        PacketDistributor.sendToServer(new BlueprintPayloads.BindSupply(pos, false));
        bindFromMenu = false;
    }

    public static void clearSupplyBind() {
        supplyBound = false;
        supplyPos = null;
        supplyHighlightUntil = 0L;
        PacketDistributor.sendToServer(new BlueprintPayloads.BindSupply(BlockPos.ZERO, true));
    }

    public static void highlightSupply() {
        if (supplyPos == null) {
            return;
        }
        supplyHighlightUntil = System.currentTimeMillis() + 5000L;
    }

    /** Pulse the wrightport's bound chest in the world for 5 seconds. */
    public static void highlightPortChest(BlockPos chest) {
        if (chest == null) {
            return;
        }
        portChestHighlightPos = chest.immutable();
        portChestHighlightUntil = System.currentTimeMillis() + 5000L;
    }

    public static boolean portChestHighlighting() {
        return portChestHighlightPos != null && System.currentTimeMillis() < portChestHighlightUntil;
    }

    /** Creative-only teleport to the bound supply chest. */
    public static void visitSupply() {
        if (!supplyBound || supplyPos == null) {
            return;
        }
        PacketDistributor.sendToServer(new BlueprintPayloads.VisitSupply());
    }

    public static boolean tryBuild() {
        return tryBuild(false);
    }

    public static boolean tryBuild(boolean force) {
        return tryBuild(force, WrightsClientConfig.QUEUE_JOBS.get());
    }

    public static boolean tryBuild(boolean force, boolean queue) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !ControllerItem.isHeld(minecraft.player)) {
            return false;
        }
        if (mode != Mode.BUILD || buildId == null || anchor == null || buildCooldown > 0) {
            return false;
        }
        clampDeploy();
        buildCooldown = 2;
        follow = true;
        PacketDistributor.sendToServer(new BlueprintPayloads.LaunchBuild(
                buildId,
                anchor,
                viewX,
                viewY,
                viewZ,
                pivotX,
                pivotY,
                pivotZ,
                Math.max(0, deployCount),
                WrightsClientConfig.PLACE_FLUIDS.get(),
                WrightsClientConfig.VOID_BLOCKS.get(),
                WrightsClientConfig.VOID_FLUIDS.get(),
                WrightsClientConfig.VOID_NBT.get(),
                force,
                com.wrights.blueprint.ShapeSupply.encode(WrightsClientConfig.shapeSupplyOrder()),
                queue,
                WrightsClientConfig.PLACE_NBT_BLOCKS.get(),
                placeSettingsChosen(),
                placeAllChosen(),
                mirrorSend(),
                mirrorSend() ? WrightsClientConfig.mirrorAnchor() : BlockPos.ZERO,
                WrightsClientConfig.MIRROR_FACE.get(),
                WrightsClientConfig.MIRROR_PATTERN.get(),
                WrightsClientConfig.MIRROR_SHAPES.get(),
                WrightsClientConfig.MIRROR_AXES.get()));
        return true;
    }

    private static boolean mirrorSend() {
        Minecraft minecraft = Minecraft.getInstance();
        // Only the Mirror tool mirrors a blueprint; Use template places it once.
        if (minecraft.level == null || !mirrorToolActive() || WrightsClientConfig.mirrorBlocks()) {
            return false;
        }
        return WrightsConfig.allowMirrorBlueprints() && WrightsClientConfig.mirrorArmed(minecraft.level.dimension().location().toString());
    }

    public static void setMirrorAnchor(BlockPos pos, Direction face) {
        Minecraft minecraft = Minecraft.getInstance();
        String dimension = minecraft.level == null ? "" : minecraft.level.dimension().location().toString();
        WrightsClientConfig.setMirror(pos, face.get3DDataValue(), dimension);
    }

    public static void setShapeAnchor(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        String dimension = minecraft.level == null ? "" : minecraft.level.dimension().location().toString();
        WrightsClientConfig.setShapeAnchor(pos, dimension);
        glowShapeAnchor(dimension, pos);
    }

    public static boolean shapeLookSnapActive() {
        return shapeLookSnapLocked && shapeLookSnapPos != null;
    }

    /** Pin look-mode preview to the look-corner (Shape / Place) or the aimed cell (Exchange). */
    public static void lockShapeLookSnap(BlockPos clicked, Direction face) {
        if (clicked == null) {
            return;
        }
        Direction side = face == null ? Direction.UP : face;
        // Exchange pins on the aimed solid; Shape / Place pin in the adjacent cell outside that face.
        BlockPos pin = exchangeToolActive()
                ? clicked.immutable()
                : Shapes.lookCorner(clicked, side);
        setShapeLookSnapTarget(pin);
        shapeLookSnapFace = side;
    }

    /** Pin look-mode preview to an absolute world cell (the shape pivot lands here). */
    public static void setShapeLookSnapTarget(BlockPos target) {
        if (target == null) {
            return;
        }
        shapeLookSnapPos = target.immutable();
        shapeLookSnapLocked = true;
    }

    public static void clearShapeLookSnap() {
        shapeLookSnapLocked = false;
        shapeLookSnapPos = null;
        shapeLookSnapFace = Direction.UP;
    }

    /** World cell the look-mode shape pivot pins to (locked snap or current aim). */
    public static BlockPos shapeLookTarget() {
        if (placeToolActive()) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player == null) {
                return null;
            }
            int style = WrightsClientConfig.placeStyle();
            if (style == 0 || style == 1) {
                // To me: start outside the aimed face (same pin as Shape), then fill toward the player.
                // Style 0 is a saved Look, which is no longer a Place tool.
                BlockHitResult aim = shapeLookHit();
                return aim == null ? null : Shapes.lookCorner(aim.getBlockPos(), aim.getDirection());
            }
            if (WrightsClientConfig.placePathStyle() || WrightsClientConfig.placeStairsStyle()) {
                return placePathCell(minecraft.player);
            }
            if (shapeLookSnapActive()) {
                return shapeLookSnapPos;
            }
            BlockHitResult hit = shapeLookHit();
            if (hit == null) {
                return null;
            }
            return Shapes.lookCorner(hit.getBlockPos(), hit.getDirection());
        }
        if (shapeLookSnapActive()) {
            return shapeLookSnapPos;
        }
        BlockHitResult hit = shapeLookHit();
        if (hit == null) {
            return null;
        }
        // Exchange: pin on the aimed block. Shape: pin in the adjacent place cell.
        if (exchangeToolActive()) {
            return hit.getBlockPos();
        }
        return Shapes.lookCorner(hit.getBlockPos(), hit.getDirection());
    }

    private static BlueprintPayloads.ShapePlace pendingShape;

    public static boolean tryShape(boolean force) {
        if (pendingShape == null) {
            return false;
        }
        return tryShape(force, pendingShape.pos(), Direction.from3DDataValue(pendingShape.face()));
    }

    public static boolean tryShape(boolean force, BlockPos pos, Direction face) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !ControllerItem.isHeld(minecraft.player)) {
            return false;
        }
        if (WrightsClientConfig.shapeMaterials().isEmpty()) {
            minecraft.player.displayClientMessage(Component.translatable("message.wrights.shape_need_materials"), true);
            return false;
        }
        String dimension = minecraft.level == null ? "" : minecraft.level.dimension().location().toString();
        boolean useAnchor = WrightsConfig.allowShapeAnchor() && WrightsClientConfig.SHAPE_USE_ANCHOR.get();
        boolean anchorSet = WrightsClientConfig.shapePlaced(dimension);
        if (useAnchor && !anchorSet) {
            minecraft.player.displayClientMessage(Component.translatable("message.wrights.shape_need_anchor"), true);
            return false;
        }
        boolean lookPinned = false;
        if (!useAnchor) {
            if (shapeLookSnapActive()) {
                // Snap already stores the pin cell — server must not lookCorner again.
                pos = shapeLookSnapPos;
                face = Direction.UP;
                lookPinned = true;
            } else if (pos == null || face == null) {
                BlockHitResult aim = shapeLookHit();
                if (aim == null) {
                    minecraft.player.displayClientMessage(Component.translatable("message.wrights.shape_look"), true);
                    return false;
                }
                pos = aim.getBlockPos();
                face = aim.getDirection();
            }
        }
        pendingShape = new BlueprintPayloads.ShapePlace(
                pos == null ? BlockPos.ZERO : pos,
                face == null ? 0 : face.get3DDataValue(),
                useAnchor,
                anchorSet,
                anchorSet ? WrightsClientConfig.shapeAnchor() : BlockPos.ZERO,
                WrightsClientConfig.SHAPE_KIND.get(),
                WrightsClientConfig.SHAPE_SIZE.get(),
                WrightsClientConfig.SHAPE_HEIGHT.get(),
                WrightsClientConfig.SHAPE_THICKNESS.get(),
                WrightsClientConfig.SHAPE_PLANE.get(),
                WrightsClientConfig.SHAPE_YAW.get(),
                WrightsClientConfig.SHAPE_PIVOT.get(),
                WrightsClientConfig.SHAPE_HOLLOW.get(),
                WrightsClientConfig.SHAPE_VOID.get(),
                force,
                lookPinned,
                WrightsClientConfig.SHAPE_FILL_MODE.get(),
                WrightsClientConfig.SHAPE_ORDER_BATCH.get(),
                WrightsClientConfig.SHAPE_MATERIALS.get(),
                WrightsClientConfig.SHAPE_SUPPLY.get(),
                false,
                "",
                false,
                WrightsClientConfig.droneCountFor(false),
                false,
                WrightsClientConfig.QUEUE_JOBS.get());
        PacketDistributor.sendToServer(pendingShape);
        if (lookPinned) {
            clearShapeLookSnap();
        }
        return true;
    }

    public static boolean tryExchange(boolean force) {
        if (pendingShape == null) {
            return false;
        }
        return tryExchange(force, pendingShape.pos(), Direction.from3DDataValue(pendingShape.face()));
    }

    public static boolean tryExchange(boolean force, BlockPos pos, Direction face) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !ControllerItem.isHeld(minecraft.player)) {
            return false;
        }
        if (WrightsClientConfig.shapeMaterials().isEmpty()) {
            minecraft.player.displayClientMessage(Component.translatable("message.wrights.shape_need_materials"), true);
            return false;
        }
        String dimension = minecraft.level == null ? "" : minecraft.level.dimension().location().toString();
        boolean useAnchor = WrightsConfig.allowShapeAnchor() && WrightsClientConfig.SHAPE_USE_ANCHOR.get();
        boolean anchorSet = WrightsClientConfig.shapePlaced(dimension);
        if (useAnchor && !anchorSet) {
            minecraft.player.displayClientMessage(Component.translatable("message.wrights.shape_need_anchor"), true);
            return false;
        }
        boolean lookPinned = false;
        if (!useAnchor) {
            if (shapeLookSnapActive()) {
                pos = shapeLookSnapPos;
                face = Direction.UP;
                lookPinned = true;
            } else if (pos == null || face == null) {
                BlockHitResult aim = shapeLookHit();
                if (aim == null) {
                    minecraft.player.displayClientMessage(Component.translatable("message.wrights.shape_look"), true);
                    return false;
                }
                pos = aim.getBlockPos();
                face = aim.getDirection();
            }
        }
        WrightsClientConfig.enforceExchangeLineFootprint();
        BlockPos pin = pos == null ? BlockPos.ZERO : pos;
        String from = WrightsClientConfig.exchangeFromFilter(minecraft.level, pin);
        if (WrightsClientConfig.exchangeMatch().needsLook() && (from == null || from.isBlank())) {
            minecraft.player.displayClientMessage(Component.translatable("message.wrights.exchange_same_look"), true);
            return false;
        }
        pendingShape = new BlueprintPayloads.ShapePlace(
                pin,
                face == null ? 0 : face.get3DDataValue(),
                useAnchor,
                anchorSet,
                anchorSet ? WrightsClientConfig.shapeAnchor() : BlockPos.ZERO,
                WrightsClientConfig.exchangeKind().ordinal(),
                WrightsClientConfig.SHAPE_SIZE.get(),
                WrightsClientConfig.SHAPE_HEIGHT.get(),
                WrightsClientConfig.SHAPE_THICKNESS.get(),
                WrightsClientConfig.SHAPE_PLANE.get(),
                WrightsClientConfig.SHAPE_YAW.get(),
                WrightsClientConfig.exchangePivot(),
                WrightsClientConfig.SHAPE_HOLLOW.get(),
                WrightsClientConfig.SHAPE_VOID.get(),
                force,
                lookPinned,
                WrightsClientConfig.SHAPE_FILL_MODE.get(),
                WrightsClientConfig.SHAPE_ORDER_BATCH.get(),
                WrightsClientConfig.SHAPE_MATERIALS.get(),
                WrightsClientConfig.SHAPE_SUPPLY.get(),
                true,
                from == null ? "" : from,
                WrightsClientConfig.exchangeSilk(),
                WrightsClientConfig.droneCountFor(true),
                false,
                WrightsClientConfig.QUEUE_JOBS.get());
        PacketDistributor.sendToServer(pendingShape);
        if (lookPinned) {
            clearShapeLookSnap();
        }
        return true;
    }

    public static boolean tryPlace(boolean force) {
        if (pendingShape == null) {
            return false;
        }
        return tryPlace(force, pendingShape.pos(), Direction.from3DDataValue(pendingShape.face()));
    }

    /**
     * Place tool: same footprint as Exchange, but builds instead of swaps.
     * Look -> aim form (including Stairs); To me -> fill along the aim-face axis;
     * Bridge -> toggle continuous path.
     */
    public static boolean tryPlace(boolean force, BlockPos pos, Direction face) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !ControllerItem.isHeld(minecraft.player)) {
            return false;
        }
        if (WrightsClientConfig.shapeMaterials().isEmpty()) {
            minecraft.player.displayClientMessage(Component.translatable("message.wrights.shape_need_materials"), true);
            return false;
        }
        int style = WrightsClientConfig.placeStyle();
        if (WrightsClientConfig.placePathStyle() && !force) {
            bridgeActive = !bridgeActive;
            bridgeCooldown = 0;
            Component stateMsg = Component.translatable(
                            bridgeActive
                                    ? "hud.wrights.place_bridge_state_on"
                                    : "hud.wrights.place_bridge_state_off")
                    .withStyle(bridgeActive
                            ? net.minecraft.ChatFormatting.GREEN
                            : net.minecraft.ChatFormatting.RED);
            minecraft.player.displayClientMessage(
                    Component.translatable(
                            "message.wrights.place_bridge_toggle",
                            stateMsg,
                            WrightsClientConfig.placeBridgeOffset()),
                    true);
            return true;
        }
        WrightsClientConfig.enforceExchangeLineFootprint();
        if (WrightsClientConfig.placePathStyle()) {
            boolean voidBlocks = WrightsClientConfig.placeReplace() && WrightsConfig.allowShapeVoid();
            return sendPlaceCells(
                    placePathCells(minecraft.player),
                    voidBlocks,
                    force,
                    "Place - Bridge",
                    !voidBlocks);
        }
        if (WrightsClientConfig.placeStairsStyle()) {
            boolean voidBlocks = WrightsClientConfig.SHAPE_VOID.get() && WrightsConfig.allowShapeVoid();
            if (!sendPlaceCells(
                    placePathCells(minecraft.player),
                    voidBlocks,
                    force,
                    "Place - Stairs",
                    false)) {
                minecraft.player.displayClientMessage(Component.translatable("message.wrights.shape_nowhere"), true);
                return false;
            }
            return true;
        }
        if (style == 0 || style == 1) {
            BlockHitResult aim = shapeLookHit();
            if (aim == null) {
                minecraft.player.displayClientMessage(Component.translatable("message.wrights.shape_look"), true);
                return false;
            }
            boolean voidBlocks = WrightsClientConfig.SHAPE_VOID.get() && WrightsConfig.allowShapeVoid();
            // Start outside the aimed face, same pin as Shape look.
            BlockPos start = Shapes.lookCorner(aim.getBlockPos(), aim.getDirection());
            if (!sendPlaceCells(
                    placeToMeCells(minecraft.player, start, aim.getDirection()),
                    voidBlocks,
                    force,
                    "Place - To me",
                    false)) {
                minecraft.player.displayClientMessage(Component.translatable("message.wrights.shape_nowhere"), true);
                return false;
            }
            return true;
        }
        boolean lookPinned = false;
        if (shapeLookSnapActive()) {
            // Snap already stores the outside pin cell — server must not lookCorner again.
            pos = shapeLookSnapPos;
            face = shapeLookSnapFace == null ? Direction.UP : shapeLookSnapFace;
            lookPinned = true;
        } else if (pos == null || face == null) {
            BlockHitResult aim = shapeLookHit();
            if (aim == null) {
                minecraft.player.displayClientMessage(Component.translatable("message.wrights.shape_look"), true);
                return false;
            }
            pos = aim.getBlockPos();
            face = aim.getDirection();
        }
        pendingShape = new BlueprintPayloads.ShapePlace(
                pos,
                face.get3DDataValue(),
                false,
                false,
                BlockPos.ZERO,
                WrightsClientConfig.exchangeKind().ordinal(),
                WrightsClientConfig.SHAPE_SIZE.get(),
                WrightsClientConfig.SHAPE_HEIGHT.get(),
                WrightsClientConfig.SHAPE_THICKNESS.get(),
                WrightsClientConfig.SHAPE_PLANE.get(),
                WrightsClientConfig.SHAPE_YAW.get(),
                WrightsClientConfig.exchangePivot(),
                false,
                WrightsClientConfig.SHAPE_VOID.get(),
                force,
                lookPinned,
                WrightsClientConfig.SHAPE_FILL_MODE.get(),
                WrightsClientConfig.SHAPE_ORDER_BATCH.get(),
                WrightsClientConfig.SHAPE_MATERIALS.get(),
                WrightsClientConfig.SHAPE_SUPPLY.get(),
                false,
                "",
                false,
                WrightsClientConfig.droneCountFor(true),
                true,
                WrightsClientConfig.QUEUE_JOBS.get());
        PacketDistributor.sendToServer(pendingShape);
        if (lookPinned) {
            clearShapeLookSnap();
        }
        return true;
    }

    /**
     * Far end of the Bridge / Stairs path (for single-pin callers).
     * Prefer {@link #placePathCells} when filling the whole path.
     */
    public static BlockPos placePathCell(Player player) {
        java.util.List<BlockPos> cells = placePathCells(player);
        return cells.isEmpty() ? player.blockPosition().below() : cells.get(cells.size() - 1);
    }

    /**
     * Every Bridge / Stairs cell from 1 block ahead through the path offset.
     * Bridge: floor under each step ahead.
     * Stairs up: rising steps (feet Y, then +1, …).
     * Stairs down: descending steps under the floor ahead.
     */
    public static java.util.List<BlockPos> placePathCells(Player player) {
        return placePathCells(
                player.blockPosition(),
                player.getDirection(),
                Math.max(1, WrightsClientConfig.placeBridgeOffset()),
                Math.max(1, WrightsClientConfig.placeBridgeWidth()),
                WrightsClientConfig.placeStairsStyle(),
                WrightsClientConfig.placeStairsUp());
    }

    /**
     * Path cells for Bridge / Stairs from an arbitrary feet position (menu preview uses
     * {@link BlockPos#ZERO} + south so the miniature matches in-world geometry).
     */
    public static java.util.List<BlockPos> placePathCells(
            BlockPos feet,
            Direction forward,
            int offset,
            int width,
            boolean stairs,
            boolean up) {
        Direction side = forward.getClockWise();
        int length = Math.max(1, offset);
        int span = Math.max(1, width);
        int sideStart = -(span - 1) / 2;
        java.util.ArrayList<BlockPos> cells = new java.util.ArrayList<>(length * span);
        for (int d = 1; d <= length; d++) {
            BlockPos ahead = feet.relative(forward, d);
            BlockPos center = stairs
                    ? (up ? ahead.above(d - 1) : ahead.below(d + 1))
                    : ahead.below();
            for (int s = 0; s < span; s++) {
                cells.add(center.relative(side, sideStart + s));
            }
        }
        return cells;
    }

    /**
     * To me: from {@code start} (outside the aimed face), along the face axis, to the player's matching axis value.
     * Width / height thicken a rectangular cross-section on the two axes perpendicular to that fill.
     */
    public static java.util.List<BlockPos> placeToMeCells(Player player, BlockPos aim, Direction face) {
        Direction.Axis axis = face.getAxis();
        Direction.Axis widthAxis;
        Direction.Axis heightAxis;
        if (axis == Direction.Axis.Y) {
            Direction forward = player.getDirection();
            widthAxis = forward.getClockWise().getAxis();
            heightAxis = forward.getAxis();
        } else {
            heightAxis = Direction.Axis.Y;
            widthAxis = axis == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
        }
        int from = aim.get(axis);
        int to = player.blockPosition().get(axis);
        int step = Integer.compare(to, from);
        int max = WrightsConfig.maxShapeAxis();
        int width = Math.max(1, WrightsClientConfig.placeBridgeWidth());
        int height = Math.max(1, WrightsClientConfig.placeToMeHeight());
        int widthStart = -(width - 1) / 2;
        int heightStart = -(height - 1) / 2;
        java.util.ArrayList<BlockPos> cells = new java.util.ArrayList<>();
        int span = step == 0 ? 0 : Math.abs(to - from);
        for (int i = 0; i <= span && i < max; i++) {
            BlockPos along = step == 0 ? aim.immutable() : aim.relative(axis, i * step);
            for (int w = 0; w < width; w++) {
                for (int h = 0; h < height; h++) {
                    cells.add(along.relative(widthAxis, widthStart + w).relative(heightAxis, heightStart + h));
                }
            }
            if (step == 0) {
                break;
            }
        }
        return cells;
    }

    /**
     * One Place job for every empty / replaceable cell in the path (Bridge, Stairs, To me).
     * Returns false when nothing was sent.
     */
    private static boolean sendPlaceCells(java.util.List<BlockPos> cells, boolean voidBlocks, boolean force, String title, boolean skipOccupied) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || cells == null || cells.isEmpty()) {
            return false;
        }
        java.util.ArrayList<BlockPos> open = new java.util.ArrayList<>(cells.size());
        for (BlockPos at : cells) {
            BlockState state = minecraft.level.getBlockState(at);
            if (!voidBlocks && skipOccupied && !openPlaceCell(state)) {
                continue;
            }
            if (!voidBlocks && !skipOccupied && !state.isAir() && !state.canBeReplaced()) {
                continue;
            }
            open.add(at.immutable());
        }
        if (open.isEmpty()) {
            return false;
        }
        PacketDistributor.sendToServer(new BlueprintPayloads.PlaceCells(
                open,
                voidBlocks,
                force,
                WrightsClientConfig.SHAPE_FILL_MODE.get(),
                WrightsClientConfig.SHAPE_ORDER_BATCH.get(),
                WrightsClientConfig.SHAPE_MATERIALS.get(),
                WrightsClientConfig.SHAPE_SUPPLY.get(),
                title,
                WrightsClientConfig.droneCountFor(true),
                WrightsClientConfig.QUEUE_JOBS.get(),
                skipOccupied));
        return true;
    }

    /** Air, or a replaceable fluid. A solid or plant stays put unless Bridge replace is on. */
    private static boolean openPlaceCell(BlockState state) {
        if (state == null || state.isAir()) {
            return true;
        }
        return !state.getFluidState().isEmpty() && state.canBeReplaced();
    }

    /** Place every empty Bridge / Stairs cell from the player out to the offset while the toggle is on. */
    public static void tickBridge() {
        if (!placeToolActive() || !bridgeActive || !WrightsClientConfig.placePathStyle()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || !ControllerItem.isHeld(minecraft.player)) {
            bridgeActive = false;
            return;
        }
        if (bridgeCooldown > 0) {
            bridgeCooldown--;
            return;
        }
        if (WrightsClientConfig.shapeMaterials().isEmpty()) {
            return;
        }
        boolean voidBlocks = WrightsClientConfig.placeReplace() && WrightsConfig.allowShapeVoid();
        boolean placed = sendPlaceCells(
                placePathCells(minecraft.player),
                voidBlocks,
                false,
                "Place - Bridge",
                !voidBlocks);
        bridgeCooldown = placed ? 3 : 2;
    }

    public static boolean showStoredSettings() {
        return storedSettings || storedAll;
    }

    public static boolean showStoredAll() {
        Minecraft minecraft = Minecraft.getInstance();
        return storedAll && WrightsConfig.copyAll() && minecraft.player != null
                && minecraft.player.getAbilities().instabuild && !minecraft.player.isSpectator();
    }

    /** Settings to apply on this build. Off when All is on, since All already includes them. */
    public static boolean placeSettingsChosen() {
        return showStoredSettings() && WrightsClientConfig.PLACE_NBT_SETTINGS.get() && !placeAllChosen();
    }

    public static boolean placeAllChosen() {
        return showStoredAll() && WrightsClientConfig.PLACE_NBT_ALL.get();
    }

    /** Keep full NBT on save when the All control is hidden, so a survival save does not strip it. */
    public static boolean keepStoredAll() {
        if (!storedAll) {
            return false;
        }
        if (!showStoredAll()) {
            return true;
        }
        return WrightsClientConfig.PLACE_NBT_ALL.get();
    }

    public static boolean keepStoredSettings() {
        if (keepStoredAll()) {
            return false;
        }
        if (!showStoredSettings()) {
            return storedSettings;
        }
        return WrightsClientConfig.PLACE_NBT_SETTINGS.get();
    }

    /** Record the current blueprint options/geometry as the saved baseline. */
    public static void markBlueprintClean(boolean edit) {
        blueprintCleanKey = blueprintChangeKey(edit);
    }

    /** True when paste options or geometry differ from the last loaded/saved blueprint. */
    public static boolean hasUnsavedBlueprintChanges(boolean edit) {
        if (edit) {
            if (editId == null) {
                return false;
            }
        } else if (buildId == null) {
            return false;
        }
        return !blueprintChangeKey(edit).equals(blueprintCleanKey);
    }

    private static String blueprintChangeKey(boolean edit) {
        int blocks = edit ? editBlocks : blockCount;
        int sx = edit ? editX : fullX;
        int sy = edit ? editY : fullY;
        int sz = edit ? editZ : fullZ;
        int ax = edit ? editPivotX : pivotX;
        int ay = edit ? editPivotY : pivotY;
        int az = edit ? editPivotZ : pivotZ;
        return blocks + "|" + sx + "|" + sy + "|" + sz + "|" + ax + "|" + ay + "|" + az
                + "|" + bool(WrightsClientConfig.PLACE_FLUIDS.get())
                + "|" + bool(WrightsClientConfig.VOID_BLOCKS.get())
                + "|" + bool(WrightsClientConfig.VOID_FLUIDS.get())
                + "|" + bool(WrightsClientConfig.VOID_NBT.get())
                + "|" + bool(WrightsClientConfig.PLACE_NBT_BLOCKS.get())
                + "|" + bool(keepStoredSettings())
                + "|" + bool(keepStoredAll());
    }

    private static String bool(boolean value) {
        return value ? "1" : "0";
    }

    public static void stepAnchor() {
        Minecraft minecraft = Minecraft.getInstance();
        if (anchor == null || minecraft.player == null) {
            return;
        }
        follow = false;
        net.minecraft.core.Direction facing = minecraft.player.getDirection();
        anchor = anchor.offset(facing.getStepX() * Math.max(1, viewX), 0, facing.getStepZ() * Math.max(1, viewZ));
    }

    public static void tickFollow() {
        if (buildCooldown > 0) {
            buildCooldown--;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (mode == Mode.BUILD && follow && minecraft.player != null && ControllerItem.isHeld(minecraft.player)
                && (minecraft.screen == null || minecraft.screen instanceof PlacementScreen)
                && !(mirrorToolActive() && WrightsClientConfig.mirrorBlocks())) {
            anchor = lookTarget();
        }
    }

    public static void tickCapture() {
        if (!jobNotices.isEmpty()) {
            jobNotices.removeIf(notice -> --notice.ticks <= 0);
        }
        if (dockNotice != null && --dockNotice.ticks <= 0) {
            dockNotice = null;
        }
        if (pickCooldown > 0) {
            pickCooldown--;
        }
        if (styleHudTicks > 0) {
            styleHudTicks--;
        } else {
            styleAnnounce = false;
        }
        if (moveGrabbed) {
            tickMove();
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (!boxDragging) {
            return;
        }
        if (minecraft.player == null || minecraft.screen != null || mode != Mode.CAPTURE || captureStyle != CaptureStyle.BOX
                || !ControllerItem.isHeld(minecraft.player) || minecraft.player.getInventory().selected != boxSlot || cornerA == null) {
            releaseBoxDrag();
            return;
        }
        cornerB = aimCorner(cornerA);
    }

    public static void cycleStyle(int direction) {
        mainPicker = false;
        CaptureStyle[] values = CaptureStyle.values();
        int next = captureStyle.ordinal();
        for (int step = 0; step < values.length; step++) {
            next = Math.floorMod(next + direction, values.length);
            if (values[next] != CaptureStyle.MOVE || hasBox()) {
                break;
            }
        }
        if (values[next] == captureStyle) {
            styleHudTicks = STYLE_HUD_TICKS;
            styleAnnounce = true;
            return;
        }
        if (moveGrabbed) {
            moveGrabbed = false;
            sendUpdate();
        }
        releaseBoxDrag();
        captureStyle = values[next];
        styleHudTicks = STYLE_HUD_TICKS;
        styleAnnounce = true;
        rememberMode();
    }

    /**
     * Shift list: Build, Blueprint, Exchange, Mirror, plus the tools of the open mode.
     * Shape forms, stair direction, capture style, exchange forms, and mirror targets are not rows.
     */
    public static List<ShiftRow> shiftRows() {
        return shiftModel().rows;
    }

    /** Hotbar title: main mode and the selected leaf (Shape · Circle, Stairs · Up, …). */
    public static Component shiftTask() {
        return Component.translatable("hud.wrights.task_path",
                Component.translatable(branchLabel(shiftBranch())),
                shiftAnnounce());
    }

    /** Name used in the "Changed to" line after a Shift scroll. */
    public static Component shiftAnnounce() {
        if (shapeToolActive()) {
            Shapes.Kind kind = Shapes.Kind.byId(WrightsClientConfig.SHAPE_KIND.get());
            return Component.translatable("hud.wrights.task_shape_kind",
                    Component.translatable("menu.wrights.shape_kind_" + kind.name().toLowerCase()));
        }
        if (placeToolActive() && WrightsClientConfig.placeStairsStyle()) {
            return Component.translatable("hud.wrights.task_stairs",
                    Component.translatable(WrightsClientConfig.placeStairsUp()
                            ? "menu.wrights.place_stairs_up"
                            : "menu.wrights.place_stairs_down"));
        }
        if (mode == Mode.CAPTURE) {
            return Component.translatable("hud.wrights.task_path",
                    Component.translatable("hud.wrights.tool_new"),
                    Component.translatable(captureStyleKey()));
        }
        if (exchangeAim) {
            Shapes.ExchangeForm form = WrightsClientConfig.exchangeForm();
            if (form.stairsPath()) {
                form = Shapes.ExchangeForm.FLOOR;
            }
            return Component.translatable(form.langKey());
        }
        if (mirrorAim) {
            boolean blocks = WrightsClientConfig.mirrorBlocks() && WrightsConfig.allowMirrorBlocks();
            if (!blocks && !WrightsConfig.allowMirrorBlueprints()) {
                blocks = WrightsConfig.allowMirrorBlocks();
            }
            return Component.translatable(blocks ? "menu.wrights.mirror_blocks" : "menu.wrights.mirror_blueprints");
        }
        if (mode == Mode.BUILD && (bindSupply || bindPort != null)) {
            return Component.translatable("hud.wrights.tool_bind");
        }
        String leaf = shiftLeafKey();
        return Component.translatable(leaf);
    }

    private static String captureStyleKey() {
        return switch (captureStyle) {
            case BOX -> "hud.wrights.mode_box";
            case MOVE -> "hud.wrights.mode_move";
            case CORNERS -> "hud.wrights.mode_corners";
        };
    }

    public static void cycleBuildTool(int direction) {
        mainPicker = false;
        if (mode == Mode.SAVING) {
            styleHudTicks = STYLE_HUD_TICKS;
            styleAnnounce = true;
            return;
        }
        ShiftModel model = shiftModel();
        if (model.picks.isEmpty()) {
            styleHudTicks = STYLE_HUD_TICKS;
            styleAnnounce = true;
            return;
        }
        int current = model.anchorSlot();
        if (current < 0) {
            current = 0;
        }
        int next = current;
        for (int step = 0; step < model.picks.size(); step++) {
            next = Math.floorMod(next + direction, model.picks.size());
            if (model.picks.get(next).enabled) {
                break;
            }
        }
        // Branch headers (collapsed Build / Blueprint) open to the leaf that is next in
        // list order: first child when scrolling down, last child when scrolling up.
        model.apply(model.picks.get(next), direction);
        styleHudTicks = STYLE_HUD_TICKS;
        styleAnnounce = true;
        rememberMode();
    }

    private enum ShiftBranch {
        BUILD,
        BLUEPRINT,
        EXCHANGE,
        MIRROR
    }

    private enum PickKind {
        ENTER_BUILD,
        ENTER_SHAPE,
        TO_ME,
        BRIDGE,
        STAIRS,
        ENTER_BLUEPRINT,
        ENTER_NEW,
        USE,
        ENTER_EXCHANGE,
        ENTER_MIRROR
    }

    private record Pick(PickKind kind, int arg, boolean enabled, int row) {
    }

    private static final class ShiftModel {
        private final List<ShiftRow> rows = new ArrayList<>();
        private final List<Pick> picks = new ArrayList<>();

        private void header(String key, int depth, boolean on) {
            rows.add(new ShiftRow(key, depth, on, true, null));
        }

        private void choice(String key, int depth, boolean on, boolean enabled, String locked, PickKind kind, int arg) {
            rows.add(new ShiftRow(key, depth, on, enabled, locked));
            picks.add(new Pick(kind, arg, enabled, rows.size() - 1));
        }

        private int currentSlot() {
            int slot = -1;
            for (int i = 0; i < picks.size(); i++) {
                if (rows.get(picks.get(i).row).on) {
                    slot = i;
                }
            }
            return slot;
        }

        /** Scroll anchor. Bind inventory is not a row, so that aim sits on Use template. */
        private int anchorSlot() {
            int slot = currentSlot();
            if (slot >= 0) {
                return slot;
            }
            for (int i = 0; i < picks.size(); i++) {
                if (picks.get(i).kind == PickKind.USE) {
                    return i;
                }
            }
            return picks.isEmpty() ? -1 : 0;
        }

        /**
         * @param direction scroll step that landed on this pick ({@code +1} next / down,
         *                  {@code -1} previous / up). Branch headers use it so entering a
         *                  closed group does not skip to the remembered or last leaf.
         */
        private void apply(Pick pick, int direction) {
            switch (pick.kind) {
                case ENTER_BUILD -> enterBuildBranch(direction >= 0);
                case ENTER_SHAPE -> selectShapeTool();
                case TO_ME -> choosePlaceStyle(1);
                case BRIDGE -> choosePlaceStyle(2);
                case STAIRS -> choosePlaceStyle(3);
                // Closed Blueprint row: next → New (first child), previous → Use (last child).
                case ENTER_BLUEPRINT -> {
                    if (direction >= 0) {
                        enterNewTemplate();
                    } else {
                        selectBlueprintTool();
                    }
                }
                case USE -> selectBlueprintTool();
                case ENTER_NEW -> enterNewTemplate();
                case ENTER_EXCHANGE -> selectExchangeTool();
                // Keep the last Blocks / Blueprints choice when scrolling back to Mirror.
                case ENTER_MIRROR -> selectMirrorMode(WrightsClientConfig.mirrorBlocks());
                default -> {
                }
            }
        }
    }

    private static void enterNewTemplate() {
        CaptureStyle style = captureStyle == CaptureStyle.MOVE && !hasBox()
                ? CaptureStyle.CORNERS
                : captureStyle;
        selectNewStyle(style);
    }

    private static ShiftBranch shiftBranch() {
        if (mode == Mode.CAPTURE || mode == Mode.SAVING) {
            return ShiftBranch.BLUEPRINT;
        }
        if (shapeAim || placeAim) {
            return ShiftBranch.BUILD;
        }
        if (exchangeAim) {
            return ShiftBranch.EXCHANGE;
        }
        if (mirrorAim) {
            return ShiftBranch.MIRROR;
        }
        return ShiftBranch.BLUEPRINT;
    }

    private static String branchLabel(ShiftBranch branch) {
        return switch (branch) {
            case BUILD -> "hud.wrights.main_build";
            case BLUEPRINT -> "hud.wrights.mode_blueprint";
            case EXCHANGE -> "hud.wrights.tool_exchange";
            case MIRROR -> "hud.wrights.tool_mirror";
        };
    }

    private static String shiftLeafKey() {
        ShiftModel model = shiftModel();
        int slot = model.currentSlot();
        if (slot >= 0) {
            return model.rows.get(model.picks.get(slot).row).labelKey;
        }
        return branchLabel(shiftBranch());
    }

    /**
     * Open the Build group. {@code fromTop} is true when scrolling onto Build from above
     * (pick the first leaf); false when scrolling up from below (pick the last leaf).
     */
    private static void enterBuildBranch(boolean fromTop) {
        if (fromTop) {
            if (BuildModes.shape()) {
                selectShapeTool();
                return;
            }
            if (WrightsConfig.allowPlaceTool()) {
                WrightsClientConfig.setPlaceStyle(1);
                selectPlaceTool();
            }
            return;
        }
        if (WrightsConfig.allowPlaceTool()) {
            WrightsClientConfig.setPlaceStyle(3);
            selectPlaceTool();
            return;
        }
        if (BuildModes.shape()) {
            selectShapeTool();
        }
    }

    private static void choosePlaceStyle(int style) {
        if (style <= 0) {
            if (BuildModes.shape()) {
                selectShapeTool();
                return;
            }
            style = 1;
        }
        WrightsClientConfig.setPlaceStyle(style);
        selectPlaceTool();
    }

    private static ShiftModel shiftModel() {
        ShiftModel menu = new ShiftModel();
        ShiftBranch here = shiftBranch();
        boolean showBuild = WrightsConfig.allowShape() || WrightsConfig.allowPlaceTool();
        if (showBuild) {
            boolean open = here == ShiftBranch.BUILD;
            String shapeLock = BuildModes.lockedKey(ResearchNode.SHAPE);
            String groupLock = WrightsConfig.allowPlaceTool() ? null : shapeLock;
            // Not "Build": the full Shift list already has Build as the main mode above this group.
            if (open) {
                menu.header("hud.wrights.group_shape_place", 0, true);
            } else {
                menu.choice("hud.wrights.group_shape_place", 0, false, groupLock == null, groupLock, PickKind.ENTER_BUILD, 0);
            }
            if (open) {
                if (WrightsConfig.allowShape()) {
                    menu.choice("hud.wrights.tool_shape", 1, shapeAim, shapeLock == null, shapeLock, PickKind.ENTER_SHAPE, 0);
                }
                if (WrightsConfig.allowPlaceTool()) {
                    int style = WrightsClientConfig.placeStyle();
                    menu.choice("menu.wrights.place_aim_me", 1, placeAim && style == 1, true, null, PickKind.TO_ME, 0);
                    menu.choice("menu.wrights.place_aim_bridge", 1, placeAim && style == 2, true, null, PickKind.BRIDGE, 0);
                    menu.choice("menu.wrights.place_aim_stairs", 1, placeAim && style == 3, true, null, PickKind.STAIRS, 0);
                }
            }
        }
        boolean blueprint = here == ShiftBranch.BLUEPRINT;
        String blueprintLock = BuildModes.lockedKey(ResearchNode.BLUEPRINTS);
        if (blueprint) {
            menu.header("hud.wrights.mode_blueprint", 0, true);
            boolean making = mode == Mode.CAPTURE || mode == Mode.SAVING;
            menu.choice("hud.wrights.tool_new", 1, making, blueprintLock == null, blueprintLock, PickKind.ENTER_NEW, 0);
            boolean useOn = mode == Mode.BUILD && !bindSupply && bindPort == null
                    && !mirrorAim && !shapeAim && !exchangeAim && !placeAim;
            menu.choice("hud.wrights.tool_build", 1, useOn, blueprintLock == null, blueprintLock, PickKind.USE, 0);
        } else {
            menu.choice("hud.wrights.mode_blueprint", 0, false, blueprintLock == null, blueprintLock, PickKind.ENTER_BLUEPRINT, 0);
        }
        if (WrightsConfig.allowExchange()) {
            boolean open = here == ShiftBranch.EXCHANGE;
            String lock = BuildModes.lockedKey(ResearchNode.EXCHANGE);
            menu.choice("hud.wrights.tool_exchange", 0, open, lock == null, lock, PickKind.ENTER_EXCHANGE, 0);
        }
        if (WrightsConfig.allowMirror()) {
            boolean open = here == ShiftBranch.MIRROR;
            String lock = BuildModes.lockedKey(ResearchNode.MIRROR);
            menu.choice("hud.wrights.tool_mirror", 0, open, lock == null, lock, PickKind.ENTER_MIRROR, 0);
        }
        return menu;
    }

    /** Use-template / blueprints strip — clears Mirror, Shape, Exchange, and Bind inventory aims. */
    public static void selectBlueprintTool() {
        if (BuildModes.refuse(ResearchNode.BLUEPRINTS)) {
            return;
        }
        selectBuildTool(false);
    }

    public static void selectBindTool() {
        selectBuildTool(true);
    }

    public static void selectMirrorTool() {
        selectMirrorMode(true);
    }

    /** Mirror a saved blueprint instead of the blocks in the world. */
    public static void selectMirrorPlans() {
        selectMirrorMode(false);
    }

    private static void selectMirrorMode(boolean blocks) {
        if (BuildModes.refuse(ResearchNode.MIRROR)) {
            return;
        }
        selectBuildTool(false);
        mirrorAim = true;
        WrightsClientConfig.setMirrorBlocks(mirrorBlocksAllowed(blocks));
        rememberMode();
    }

    /** The wanted Blocks / Blueprints target, or the other one when the server turned it off. */
    private static boolean mirrorBlocksAllowed(boolean blocks) {
        boolean useBlocks = blocks && WrightsConfig.allowMirrorBlocks();
        if (!useBlocks && !WrightsConfig.allowMirrorBlueprints()) {
            useBlocks = WrightsConfig.allowMirrorBlocks();
        }
        return useBlocks;
    }

    public static void selectShapeTool() {
        if (BuildModes.refuse(ResearchNode.SHAPE)) {
            return;
        }
        selectBuildTool(false);
        shapeAim = true;
        rememberedBuildLeaf = 2;
        rememberMode();
    }

    public static void selectExchangeTool() {
        if (BuildModes.refuse(ResearchNode.EXCHANGE)) {
            return;
        }
        selectBuildTool(false);
        exchangeAim = true;
        // Stairs is a Place style now. Exchange keeps Floor / Wall / Pillar / Beam / Circle.
        int form = WrightsClientConfig.EXCHANGE_FORM.get();
        if (Shapes.ExchangeForm.byId(form).stairsPath()) {
            form = Shapes.ExchangeForm.FLOOR.ordinal();
        }
        WrightsClientConfig.applyExchangeForm(form, Minecraft.getInstance().player);
        // Default Void on so look-aim swaps solids instead of skipping every occupied cell.
        if (WrightsConfig.allowShapeVoid() && !WrightsClientConfig.SHAPE_VOID.get()) {
            WrightsClientConfig.setShapeVoid(true);
        }
        rememberMode();
    }

    public static void selectPlaceTool() {
        // Look is Shape's aim choice. Place itself is To me, Bridge, or Stairs.
        if (WrightsClientConfig.placeStyle() == 0) {
            WrightsClientConfig.setPlaceStyle(1);
        }
        selectBuildTool(false);
        placeAim = true;
        bridgeActive = false;
        rememberedBuildLeaf = 5;
        // Stairs is a path style and does not use the exchange footprint.
        if (!WrightsClientConfig.placeStairsStyle()) {
            WrightsClientConfig.applyExchangeForm(WrightsClientConfig.EXCHANGE_FORM.get(), Minecraft.getInstance().player);
        }
        rememberMode();
    }

    private static void selectBuildTool(boolean bind) {
        if (mode == Mode.CAPTURE) {
            captureDirty = true;
        }
        if (mode != Mode.BUILD) {
            boxDragging = false;
            moveGrabbed = false;
            moveOriginA = null;
            moveOriginB = null;
            clearCapturePreview();
            enterBuildFromLast();
        }
        clearBuildAims();
        clearPortChestAim();
        bindSupply = bind;
        if (bind) {
            bindFromMenu = false;
        }
        rememberMode();
    }

    private static void selectNewStyle(CaptureStyle style) {
        if (BuildModes.refuse(ResearchNode.BLUEPRINTS)) {
            return;
        }
        clearBuildAims();
        clearPortChestAim();
        if (mode == Mode.SAVING) {
            return;
        }
        boolean restart = mode != Mode.CAPTURE || captureDirty;
        if (restart) {
            enterNewMode();
        }
        if (mode != Mode.CAPTURE || (style == captureStyle && !restart)) {
            return;
        }
        if (moveGrabbed) {
            moveGrabbed = false;
            sendUpdate();
        }
        releaseBoxDrag();
        captureStyle = style;
        rememberMode();
    }

    /** Shift+right-click style picker for New template. Move stays locked until a box exists. */
    public static void chooseCaptureStyle(CaptureStyle style) {
        if (style == null || (style == CaptureStyle.MOVE && !hasBox())) {
            return;
        }
        selectNewStyle(style);
        styleHudTicks = STYLE_HUD_TICKS;
        styleAnnounce = true;
    }

    /**
     * Opens the capture-style tweak when Shift+right-click is not already
     * the second corner, a box-drag cancel, or a move cancel.
     */
    public static boolean openCaptureTweak(BlockPos clicked) {
        if (mode != Mode.CAPTURE || !captureTweakInstead(clicked)) {
            return false;
        }
        Minecraft.getInstance().setScreen(new CaptureTweakScreen());
        return true;
    }

    private static boolean captureTweakInstead(BlockPos clicked) {
        if (captureStyle == CaptureStyle.BOX) {
            return !boxDragging;
        }
        if (captureStyle == CaptureStyle.MOVE) {
            return !moveGrabbed;
        }
        return cornerA == null || clicked == null;
    }

    public static boolean supplyHighlighting() {
        return supplyPos != null && System.currentTimeMillis() < supplyHighlightUntil;
    }

    public static void glowPort(String dimension, BlockPos pos, boolean line, BlockPos anchor) {
        portGlowDim = dimension == null ? "" : dimension;
        portGlowPos = pos;
        portGlowLine = line && anchor != null;
        portGlowAnchor = portGlowLine ? anchor : null;
        portGlowUntil = System.currentTimeMillis() + 10_000L;
    }

    public static boolean portGlowing() {
        return portGlowPos != null && System.currentTimeMillis() < portGlowUntil;
    }

    /** Marks the mirror anchor for five seconds, with a line back to the player. */
    public static void glowMirrorAnchor(String dimension, BlockPos pos) {
        mirrorGlowDim = dimension == null ? "" : dimension;
        mirrorGlowPos = pos == null ? null : pos.immutable();
        mirrorGlowUntil = System.currentTimeMillis() + 5000L;
    }

    public static boolean mirrorGlowing() {
        return mirrorGlowPos != null && System.currentTimeMillis() < mirrorGlowUntil;
    }

    public static void glowShapeAnchor(String dimension, BlockPos pos) {
        shapeGlowDim = dimension == null ? "" : dimension;
        shapeGlowPos = pos == null ? null : pos.immutable();
        shapeGlowUntil = System.currentTimeMillis() + 5000L;
    }

    public static boolean shapeGlowing() {
        return shapeGlowPos != null && System.currentTimeMillis() < shapeGlowUntil;
    }

    public static void applySupply(BlueprintPayloads.SupplySync payload) {
        supplyBound = payload.chest();
        supplyPos = payload.chest() ? payload.pos() : null;
        if (!supplyBound) {
            supplyHighlightUntil = 0L;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof PlacementScreen placement) {
            placement.refresh();
        }
    }

    public static void applyDigital(BlueprintPayloads.DigitalSync payload) {
        digitalKind = payload.kind();
        digitalOnline = payload.online();
        digitalBound = payload.kind() != com.wrights.storage.DigitalLink.Kind.NONE.ordinal();
        digitalPos = digitalBound ? payload.pos() : null;
        digitalDim = payload.dim() == null ? "" : payload.dim();
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof WrightsMenuScreen menu) {
            menu.refreshDigital();
        }
    }

    public static void showDigitalUse(List<BlueprintPayloads.DigitalUseLine> lines) {
        List<Component> tip = new ArrayList<>();
        if (lines != null) {
            for (BlueprintPayloads.DigitalUseLine line : lines) {
                net.minecraft.world.item.Item item = net.minecraft.world.item.Item.byId(line.itemId());
                Component name = new net.minecraft.world.item.ItemStack(item).getHoverName();
                if (line.pulled() > 0) {
                    tip.add(Component.translatable("message.wrights.digital_pulled", line.pulled(), name));
                }
                if (line.crafted() > 0) {
                    tip.add(Component.translatable("message.wrights.digital_crafted", line.crafted(), name));
                }
            }
        }
        digitalUseTip = tip;
        digitalUseUntil = tip.isEmpty() ? 0L : System.currentTimeMillis() + 4500L;
    }

    public static void showNotice(Component text) {
        showNotice(text, 0);
    }

    public static void showNotice(Component text, int color) {
        notice = text == null ? Component.empty() : text;
        noticeColor = color;
        noticeUntil = notice.getString().isEmpty() ? 0L : System.currentTimeMillis() + 1400L;
    }

    public static void showCenterTip(Component text) {
        centerTip = text == null ? Component.empty() : text;
        centerTipUntil = centerTip.getString().isEmpty() ? 0L : System.currentTimeMillis() + 2200L;
    }

    public static void applyDigitalInfo(BlueprintPayloads.DigitalInfoSync payload) {
        applyDigital(new BlueprintPayloads.DigitalSync(payload.kind(), payload.online(), payload.pos(), payload.dim()));
        digitalLines = payload.lines() == null ? List.of() : List.copyOf(payload.lines());
        digitalInfoAt = System.currentTimeMillis();
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof WrightsMenuScreen menu) {
            menu.refreshDigital();
        }
    }

    public static void openUndoPrompt(BlueprintPayloads.UndoPrompt payload) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.setScreen(new UndoConfirmScreen(payload.id(), payload.extra(), payload.drop(), minecraft.screen));
    }

    public static void onCaptureClick(BlockPos clicked, boolean shift) {
        if (mode != Mode.CAPTURE || pickCooldown > 0) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !ControllerItem.isHeld(minecraft.player)) {
            return;
        }
        pickCooldown = 4;
        if (captureStyle == CaptureStyle.MOVE) {
            if (!hasBox()) {
                return;
            }
            if (shift) {
                cancelMove();
                return;
            }
            if (moveGrabbed) {
                moveGrabbed = false;
                sendUpdate();
                minecraft.setScreen(new BlueprintAdjustScreen());
                return;
            }
            if (grabMove()) {
                if (minecraft.screen instanceof BlueprintAdjustScreen) {
                    minecraft.setScreen(null);
                }
            }
            return;
        }
        if (captureStyle == CaptureStyle.BOX) {
            if (shift) {
                releaseBoxDrag();
                return;
            }
            if (!boxDragging) {
                if (cornerA != null && cornerB == null) {
                    boxDragging = true;
                    boxSlot = minecraft.player.getInventory().selected;
                    cornerB = aimCorner(cornerA);
                    return;
                }
                if (hasBox() && aimingAtSelection()) {
                    minecraft.setScreen(new BlueprintAdjustScreen());
                    return;
                }
                clearCapturePreview();
                BlockPos pos = clicked != null ? clicked : aimCorner(null);
                cornerA = pos;
                cornerB = pos;
                boxDragging = true;
                boxSlot = minecraft.player.getInventory().selected;
                PacketDistributor.sendToServer(new BlueprintPayloads.CapturePick(pos, BlueprintPayloads.CapturePick.BOX_BEGIN));
                return;
            }
            BlockPos pos = cornerB != null ? cornerB : aimCorner(cornerA);
            cornerB = pos;
            boxDragging = false;
            PacketDistributor.sendToServer(new BlueprintPayloads.CapturePick(pos, BlueprintPayloads.CapturePick.BOX_COMMIT));
            return;
        }
        // Two corners: right-click sets / moves corner A, Shift+right-click sets / moves corner B.
        // Never clear the other corner here — only leaving New / capture clears the box.
        if (hasBox() && !shift && aimingAtSelection()) {
            minecraft.setScreen(new BlueprintAdjustScreen());
            return;
        }
        if (clicked == null) {
            return;
        }
        if (shift) {
            if (cornerA == null) {
                return;
            }
            cornerB = clicked;
            PacketDistributor.sendToServer(new BlueprintPayloads.CapturePick(clicked, BlueprintPayloads.CapturePick.SECOND));
            return;
        }
        cornerA = clicked;
        PacketDistributor.sendToServer(new BlueprintPayloads.CapturePick(clicked, BlueprintPayloads.CapturePick.CORNER));
    }

    public static boolean hasBox() {
        return cornerA != null && cornerB != null;
    }

    private static boolean aimingAtSelection() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || !hasBox()) {
            return false;
        }
        AABB box = selection(cornerA, cornerB);
        AABB target = box.inflate(0.25D);
        Vec3 eye = minecraft.player.getEyePosition(1.0F);
        Vec3 end = eye.add(minecraft.player.getViewVector(1.0F).scale(WrightsConfig.MAX_RANGE.getAsInt()));
        if (target.contains(eye)) {
            return true;
        }
        Vec3 hit = target.clip(eye, end).orElse(null);
        if (hit == null) {
            return false;
        }
        BlockHitResult world = minecraft.level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, minecraft.player));
        if (world.getType() != HitResult.Type.BLOCK || world.getLocation().distanceToSqr(eye) + 1.0E-3D >= hit.distanceToSqr(eye)) {
            return true;
        }
        return box.inflate(0.01D).contains(Vec3.atCenterOf(world.getBlockPos()));
    }

    private static boolean grabMove() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || !hasBox()) {
            return false;
        }
        AABB box = selection(cornerA, cornerB).inflate(0.35D);
        Vec3 eye = minecraft.player.getEyePosition(1.0F);
        Vec3 end = eye.add(minecraft.player.getViewVector(1.0F).scale(WrightsConfig.MAX_RANGE.getAsInt()));
        Vec3 hit = box.clip(eye, end).orElse(null);
        if (hit == null) {
            return false;
        }
        BlockPos min = BoxEdits.min(cornerA, cornerB);
        BlockPos handle = BlockPos.containing(hit);
        moveOffX = handle.getX() - min.getX();
        moveOffY = handle.getY() - min.getY();
        moveOffZ = handle.getZ() - min.getZ();
        moveSizeX = BoxEdits.span(cornerA, cornerB, 0);
        moveSizeY = BoxEdits.span(cornerA, cornerB, 1);
        moveSizeZ = BoxEdits.span(cornerA, cornerB, 2);
        moveOriginA = cornerA;
        moveOriginB = cornerB;
        moveSlot = minecraft.player.getInventory().selected;
        moveGrabbed = true;
        return true;
    }

    private static void tickMove() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.screen != null || mode != Mode.CAPTURE || captureStyle != CaptureStyle.MOVE
                || !ControllerItem.isHeld(minecraft.player) || minecraft.player.getInventory().selected != moveSlot || !hasBox()) {
            cancelMove();
            return;
        }
        BlockPos aim = aimFree(WrightsConfig.MAX_RANGE.getAsInt());
        BlockPos min = new BlockPos(aim.getX() - moveOffX, aim.getY() - moveOffY, aim.getZ() - moveOffZ);
        BlockPos max = min.offset(moveSizeX - 1, moveSizeY - 1, moveSizeZ - 1);
        if (!BoxEdits.inWorld(min) || !BoxEdits.inWorld(max) || !BoxEdits.fits(min, max)) {
            return;
        }
        if (min.equals(BoxEdits.min(cornerA, cornerB)) && max.equals(BoxEdits.max(cornerA, cornerB))) {
            return;
        }
        cornerA = min;
        cornerB = max;
        sendUpdate();
    }

    private static void cancelMove() {
        moveGrabbed = false;
        if (moveOriginA != null && moveOriginB != null && mode == Mode.CAPTURE) {
            cornerA = moveOriginA;
            cornerB = moveOriginB;
            sendUpdate();
        }
        moveOriginA = null;
        moveOriginB = null;
    }

    /** Ctrl-scroll grows or shrinks the boundary face under the crosshair. */
    public static boolean nudgeBoundary(double scrollY) {
        if (scrollY == 0.0D) {
            return false;
        }
        int outward = scrollY > 0.0D ? 1 : -1;
        if (mode == Mode.CAPTURE && hasBox() && !boxDragging) {
            return nudgeSelection(outward);
        }
        if (mode == Mode.BUILD && !bindSupply && anchor != null && buildId != null && !(mirrorToolActive() && WrightsClientConfig.mirrorBlocks())) {
            return nudgeAnchored(outward);
        }
        return false;
    }

    private static boolean nudgeSelection(int outward) {
        AABB box = selection(cornerA, cornerB);
        Direction face = lookedFace(box);
        if (face == null) {
            return false;
        }
        BlockPos low = BoxEdits.min(cornerA, cornerB);
        BlockPos high = BoxEdits.max(cornerA, cornerB);
        int[] min = {low.getX(), low.getY(), low.getZ()};
        int[] max = {high.getX(), high.getY(), high.getZ()};
        int axis = face.getAxis().ordinal();
        if (face.getAxisDirection() == Direction.AxisDirection.POSITIVE) {
            max[axis] += outward;
        } else {
            min[axis] -= outward;
        }
        if (min[axis] > max[axis]) {
            return true;
        }
        BlockPos nextMin = new BlockPos(min[0], min[1], min[2]);
        BlockPos nextMax = new BlockPos(max[0], max[1], max[2]);
        if (!boxAllowed(nextMin, nextMax)) {
            return true;
        }
        int dMinX = nextMin.getX() - low.getX();
        int dMinY = nextMin.getY() - low.getY();
        int dMinZ = nextMin.getZ() - low.getZ();
        int dMaxX = nextMax.getX() - high.getX();
        int dMaxY = nextMax.getY() - high.getY();
        int dMaxZ = nextMax.getZ() - high.getZ();
        cornerA = nextMin;
        cornerB = nextMax;
        if (moveGrabbed) {
            BlockPos aim = aimFree(WrightsConfig.MAX_RANGE.getAsInt());
            moveOffX = aim.getX() - nextMin.getX();
            moveOffY = aim.getY() - nextMin.getY();
            moveOffZ = aim.getZ() - nextMin.getZ();
            moveSizeX = nextMax.getX() - nextMin.getX() + 1;
            moveSizeY = nextMax.getY() - nextMin.getY() + 1;
            moveSizeZ = nextMax.getZ() - nextMin.getZ() + 1;
            if (moveOriginA != null && moveOriginB != null) {
                BlockPos originMin = BoxEdits.min(moveOriginA, moveOriginB);
                BlockPos originMax = BoxEdits.max(moveOriginA, moveOriginB);
                moveOriginA = originMin.offset(dMinX, dMinY, dMinZ);
                moveOriginB = originMax.offset(dMaxX, dMaxY, dMaxZ);
            }
        }
        sendUpdate();
        return true;
    }

    private static boolean nudgeAnchored(int outward) {
        int minX = anchor.getX() - pivotX;
        int minY = anchor.getY() - pivotY;
        int minZ = anchor.getZ() - pivotZ;
        int[] min = {minX, minY, minZ};
        int[] size = {Math.max(1, viewX), Math.max(1, viewY), Math.max(1, viewZ)};
        AABB box = new AABB(minX, minY, minZ, minX + size[0], minY + size[1], minZ + size[2]);
        Direction face = lookedFace(box);
        if (face == null) {
            return false;
        }
        int axis = face.getAxis().ordinal();
        int next = size[axis] + outward;
        if (next < 1 || next > WrightsConfig.MAX_AXIS.getAsInt()) {
            return true;
        }
        if (face.getAxisDirection() == Direction.AxisDirection.NEGATIVE) {
            min[axis] -= outward;
        }
        BlockPos nextMin = new BlockPos(min[0], min[1], min[2]);
        BlockPos nextMax = nextMin.offset(
                (axis == 0 ? next : size[0]) - 1,
                (axis == 1 ? next : size[1]) - 1,
                (axis == 2 ? next : size[2]) - 1);
        if (!BoxEdits.inWorld(nextMin) || !BoxEdits.inWorld(nextMax) || !insideBuildHeight(nextMin, nextMax)) {
            return true;
        }
        size[axis] = next;
        viewX = size[0];
        viewY = size[1];
        viewZ = size[2];
        follow = false;
        anchor = new BlockPos(nextMin.getX() + pivotX, nextMin.getY() + pivotY, nextMin.getZ() + pivotZ);
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof PlacementScreen placement) {
            placement.refresh();
        }
        return true;
    }

    private static boolean boxAllowed(BlockPos min, BlockPos max) {
        if (!BoxEdits.inWorld(min) || !BoxEdits.inWorld(max) || !BoxEdits.fits(min, max)) {
            return false;
        }
        return insideBuildHeight(min, max);
    }

    private static boolean insideBuildHeight(BlockPos min, BlockPos max) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return true;
        }
        int floor = minecraft.level.getMinBuildHeight();
        int ceil = minecraft.level.getMaxBuildHeight() - 1;
        int lowY = Math.min(min.getY(), max.getY());
        int highY = Math.max(min.getY(), max.getY());
        return lowY >= floor && highY <= ceil;
    }

    private static Direction lookedFace(AABB box) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return null;
        }
        Vec3 eye = minecraft.player.getEyePosition(1.0F);
        Vec3 look = minecraft.player.getViewVector(1.0F);
        double range = WrightsConfig.MAX_RANGE.getAsInt();
        double best = range;
        double bestAlign = 0.0D;
        Direction face = null;
        double slack = 0.08D;
        for (Direction direction : Direction.values()) {
            double plane = switch (direction) {
                case WEST -> box.minX;
                case EAST -> box.maxX;
                case DOWN -> box.minY;
                case UP -> box.maxY;
                case NORTH -> box.minZ;
                case SOUTH -> box.maxZ;
            };
            double component = switch (direction.getAxis()) {
                case X -> look.x;
                case Y -> look.y;
                case Z -> look.z;
            };
            if (Math.abs(component) < 1.0E-6D) {
                continue;
            }
            double origin = switch (direction.getAxis()) {
                case X -> eye.x;
                case Y -> eye.y;
                case Z -> eye.z;
            };
            double distance = (plane - origin) / component;
            if (distance < 0.0D || distance > best + 1.0E-4D) {
                continue;
            }
            Vec3 hit = eye.add(look.scale(distance));
            if (hit.x < box.minX - slack || hit.x > box.maxX + slack
                    || hit.y < box.minY - slack || hit.y > box.maxY + slack
                    || hit.z < box.minZ - slack || hit.z > box.maxZ + slack) {
                continue;
            }
            double align = Math.abs(component);
            if (face != null && distance > best - 1.0E-4D && align <= bestAlign) {
                continue;
            }
            best = distance;
            bestAlign = align;
            face = direction;
        }
        return face;
    }

    private static AABB selection(BlockPos first, BlockPos second) {
        return new AABB(
                Math.min(first.getX(), second.getX()),
                Math.min(first.getY(), second.getY()),
                Math.min(first.getZ(), second.getZ()),
                Math.max(first.getX(), second.getX()) + 1.0D,
                Math.max(first.getY(), second.getY()) + 1.0D,
                Math.max(first.getZ(), second.getZ()) + 1.0D);
    }

    private static BlockPos aimFree(double range) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return BlockPos.ZERO;
        }
        Vec3 eye = minecraft.player.getEyePosition(1.0F);
        Vec3 look = minecraft.player.getViewVector(1.0F);
        Vec3 end = eye.add(look.scale(range));
        BlockHitResult hit = minecraft.level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, minecraft.player));
        BlockPos pos = hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : BlockPos.containing(eye.add(look.scale(12.0D)));
        int y = Mth.clamp(pos.getY(), minecraft.level.getMinBuildHeight(), minecraft.level.getMaxBuildHeight() - 1);
        return new BlockPos(pos.getX(), y, pos.getZ());
    }

    public static void releaseBoxDrag() {
        if (!boxDragging) {
            return;
        }
        boxDragging = false;
        cornerB = null;
    }

    private static BlockPos aimCorner(BlockPos origin) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return BlockPos.ZERO;
        }
        double range = origin == null ? 8.0D : WrightsConfig.MAX_RANGE.getAsInt();
        Vec3 eye = minecraft.player.getEyePosition(1.0F);
        Vec3 end = eye.add(minecraft.player.getViewVector(1.0F).scale(range));
        BlockHitResult hit = minecraft.level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, minecraft.player));
        BlockPos pos = hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : BlockPos.containing(hit.getLocation());
        if (origin != null) {
            int limit = Math.max(0, WrightsConfig.MAX_AXIS.getAsInt() - 1);
            pos = new BlockPos(
                    Mth.clamp(pos.getX(), origin.getX() - limit, origin.getX() + limit),
                    Mth.clamp(pos.getY(), origin.getY() - limit, origin.getY() + limit),
                    Mth.clamp(pos.getZ(), origin.getZ() - limit, origin.getZ() + limit));
        }
        int y = Mth.clamp(pos.getY(), minecraft.level.getMinBuildHeight(), minecraft.level.getMaxBuildHeight() - 1);
        return new BlockPos(pos.getX(), y, pos.getZ());
    }

    public static void applyFinished(BlueprintPayloads.CaptureFinished payload) {
        if (payload.saved() && !payload.id().equals(Util.NIL_UUID)) {
            selected = payload.id();
        }
        if (payload.stay()) {
            if (payload.saved() && !payload.id().equals(Util.NIL_UUID)) {
                editingId = payload.id();
            }
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.screen instanceof BlueprintAdjustScreen adjust) {
                adjust.onSaveFinished(payload.saved());
            }
            return;
        }
        if (mode != Mode.NONE) {
            rememberMode();
        }
        mode = Mode.NONE;
        resumeSent = false;
        cornerA = null;
        cornerB = null;
        editingId = null;
        boxDragging = false;
        moveGrabbed = false;
        clearBuildAims();
        clearCapturePreview();
        updateFlags();
        Minecraft.getInstance().setScreen(new WrightsMenuScreen());
        ensureMode();
    }

    public static void sendUpdate() {
        if (mode != Mode.CAPTURE) {
            return;
        }
        seq++;
        boolean hasA = cornerA != null;
        boolean hasB = cornerB != null;
        PacketDistributor.sendToServer(new BlueprintPayloads.CaptureUpdate(
                generation,
                seq,
                hasA,
                hasA ? cornerA : BlockPos.ZERO,
                hasB,
                hasB ? cornerB : BlockPos.ZERO,
                name == null ? com.wrights.blueprint.BlueprintActions.suggestName(libraryNames()) : name));
    }

    private static BlockPos solidA;
    private static BlockPos solidB;
    private static int solidCount = -1;

    public static int solidSelection() {
        if (cornerA == null || cornerB == null) {
            solidCount = -1;
            return 0;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return 0;
        }
        if (cornerA.equals(solidA) && cornerB.equals(solidB) && solidCount >= 0) {
            return solidCount;
        }
        solidA = cornerA;
        solidB = cornerB;
        solidCount = BoxEdits.solid(minecraft.level, cornerA, cornerB);
        return solidCount;
    }

    public static BlockPos lookTarget() {
        BlockHitResult hit = lookHit();
        if (hit != null) {
            return hit.getBlockPos().relative(hit.getDirection());
        }
        Player player = Minecraft.getInstance().player;
        return player != null ? fallbackAnchor(player) : BlockPos.ZERO;
    }

    /**
     * Long-range block under the crosshair — same reach as build holograms ({@link WrightsConfig#MAX_RANGE}).
     * Null when looking at air / too far.
     */
    public static BlockHitResult lookHit() {
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.player;
        if (player == null || minecraft.level == null) {
            return null;
        }
        double range = WrightsConfig.MAX_RANGE.getAsInt();
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 end = eye.add(player.getViewVector(1.0F).scale(range));
        BlockHitResult hit = minecraft.level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.BLOCK && eye.distanceToSqr(hit.getLocation()) <= range * range) {
            return hit;
        }
        return null;
    }

    /**
     * Shape “where I look” aim: a real long-range block hit, or a synthetic hit on the hologram
     * fallback cell when looking at air so placement still works out to {@link WrightsConfig#MAX_RANGE}.
     */
    public static BlockHitResult shapeLookHit() {
        BlockHitResult hit = lookHit();
        if (hit != null) {
            return hit;
        }
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return null;
        }
        BlockPos place = shapeAirAnchor(player);
        // lookCorner(place.below(), UP) == place — that cell is where the shape pivot pins
        return new BlockHitResult(Vec3.atCenterOf(place), Direction.UP, place.below(), false);
    }

    /**
     * Air aim for shapes: in front of the player by {@link WrightsClientConfig#SHAPE_AIR_OFFSET}
     * so the preview sits clear of the flight path. Side/up still follow the general build offset.
     */
    public static BlockPos shapeAirAnchor(Player player) {
        return offsetFromPlayer(
                player,
                WrightsClientConfig.SHAPE_AIR_OFFSET.get(),
                WrightsClientConfig.PLACE_X.get(),
                WrightsClientConfig.PLACE_Y.get());
    }

    public static BlockPos fallbackAnchor(Player player) {
        return offsetFromPlayer(
                player,
                WrightsClientConfig.PLACE_Z.get(),
                WrightsClientConfig.PLACE_X.get(),
                WrightsClientConfig.PLACE_Y.get());
    }

    private static BlockPos offsetFromPlayer(Player player, int forward, int side, int up) {
        Direction facing = player.getDirection();
        BlockPos pos = player.blockPosition();
        if (forward > 0) {
            pos = pos.relative(facing, forward);
        } else if (forward < 0) {
            pos = pos.relative(facing.getOpposite(), -forward);
        }
        Direction right = facing.getClockWise();
        if (side > 0) {
            pos = pos.relative(right, side);
        } else if (side < 0) {
            pos = pos.relative(right.getOpposite(), -side);
        }
        return pos.offset(0, up, 0);
    }

    private static Mode modeOf(int ordinal) {
        Mode[] values = Mode.values();
        if (ordinal < 0 || ordinal >= values.length) {
            return Mode.NONE;
        }
        return values[ordinal];
    }

    private static int clamp(int value, int size) {
        if (size <= 1) {
            return 0;
        }
        return Math.max(0, Math.min(size - 1, value));
    }

    private static float channel(int rgb, int shift) {
        return Math.min(1.0F, ((rgb >> shift) & 255) / 255.0F * 1.25F + 0.08F);
    }

    public static final class JobNotice {
        /** Empty → HUD uses the default "Job finished" banner. */
        public final net.minecraft.network.chat.Component header;
        public final net.minecraft.network.chat.Component name;
        public final net.minecraft.network.chat.Component detail;
        /** Negative → HUD hides the elapsed-time line. */
        public final int seconds;
        public int ticks = 100;

        public JobNotice(net.minecraft.network.chat.Component name, net.minecraft.network.chat.Component detail, int seconds) {
            this(net.minecraft.network.chat.Component.empty(), name, detail, seconds);
        }

        public JobNotice(
                net.minecraft.network.chat.Component header,
                net.minecraft.network.chat.Component name,
                net.minecraft.network.chat.Component detail,
                int seconds) {
            this.header = header == null ? net.minecraft.network.chat.Component.empty() : header;
            this.name = name;
            this.detail = detail;
            this.seconds = seconds;
        }
    }

    /** Wrights that left a missing dock. Replaced while more of them arrive, then it fades. */
    public static final class DockNotice {
        public final int docked;
        public final int dx;
        public final int dy;
        public final int dz;
        public final String port;
        public final int digital;
        public final int sx;
        public final int sy;
        public final int sz;
        public final int dropped;
        public final int gx;
        public final int gy;
        public final int gz;
        public int ticks = 140;

        public DockNotice(com.wrights.network.BlueprintPayloads.DockToast toast) {
            this.docked = toast.docked();
            this.dx = toast.dx();
            this.dy = toast.dy();
            this.dz = toast.dz();
            this.port = toast.port() == null ? "" : toast.port();
            this.digital = toast.digital();
            this.sx = toast.sx();
            this.sy = toast.sy();
            this.sz = toast.sz();
            this.dropped = toast.dropped();
            this.gx = toast.gx();
            this.gy = toast.gy();
            this.gz = toast.gz();
        }
    }
}
