package com.wrights.job;

import com.wrights.platform.Ids;
import com.wrights.platform.Nbt;
import com.wrights.platform.Older;
import com.wrights.platform.Stacks;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.schematic.Schematic;

public final class BuildJob {
    public enum Kind {
        COPY,
        PASTE,
        /** Walk the AABB and test membership; never materialize every BlockPos. */
        SHAPE
    }

    public enum Phase {
        RUNNING,
        BINDING
    }

    private final UUID id;
    private final UUID owner;
    private final UUID controllerId;
    private final Kind kind;
    private final ResourceKey<Level> dimension;
    /** Moves only for a harvest that gets more to look after. */
    private BlockPos min;
    private final BlockPos max;
    /** Changes only for a harvest, which has a new number of crystals each time it looks. */
    private int total;
    private final List<Schematic.Entry> partial = new ArrayList<>();
    private final List<Refund> refunds = new ArrayList<>();
    /** When a wright without a crew last did something. Not saved. */
    private long soloWorked = -100;
    /** Local cells whose ghost is done. Placed cells also live in {@link #refunds}. */
    private final Set<Long> settledGhosts = new HashSet<>();
    /** The shape cursor counts cells, but a crew can finish them in any order. */
    private ShapeProgress shapeProgress;
    /**
     * World positions where a falling block was hung without support this paste.
     * Not saved — used only to scrub fall ticks at job end. Packed with {@link BlockPos#asLong()}.
     */
    private final Set<Long> hungFalls = new HashSet<>();

    private UUID schematicId;
    private UUID resultSchematicId;
    private int cursor;
    private int placed;
    /**
     * Place/mine bursts that actually changed the world. One AOE hover that places several
     * blocks counts as one operation, not one per block.
     */
    private int operations;
    private int skipped;
    private int skippedSpecial;
    private int left;
    /** Those of them that were known before the job began, and so are not among its cells. */
    private int leftOut;
    private UUID droneId;
    private final List<Hand> hands = new ArrayList<>();
    private final List<UUID> crewUnits = new ArrayList<>();
    /** They count up each time who works on any job, or where any job is, may have changed. The library then looks again. */
    private static int crewChanges;
    private static int placeChanges;
    /** Snapshot for Jobs UI after hands clear: 0 unknown, 1 you, 2 port, 3 both. */
    private int crewSource;
    private BlockPos crewSourcePort;
    private int spanX = 1;
    private int spanY = 1;
    private int spanZ = 1;
    private BlockPos lastDronePos;
    private Phase phase = Phase.RUNNING;
    private int messageDelay;
    private String blueprintName;
    private boolean mining;
    private boolean mineAny;
    private boolean mineVoid;
    /** How the blocks are dug. Null for a job from before there was a choice, and for what is not a digging job. */
    private com.wrights.dig.DigMode digMode;
    /** Blocks left standing because no wright on the job could dig them. */
    private int tooHard;
    private int hardNeeds;
    /** Only blocks that were too hard for its wrights are left. */
    private boolean waitsForBetter;
    @org.jetbrains.annotations.Nullable
    private UUID wholeId;
    private int wholeFirst;
    private int mineFirst;
    /** Not saved: worked out again after a reload. */
    private boolean firstDone;
    private boolean firstOpen;
    private long firstCheckedTick = Long.MIN_VALUE;
    private ItemStack mineTool = ItemStack.EMPTY;
    private boolean copyFluids;
    private boolean copyNbtBlocks;
    private boolean copyNbtSettings;
    private boolean copyNbtAll;
    private byte[] copyTurns = new byte[0];
    private boolean placeFluids = true;
    private boolean voidBlocks;
    private boolean voidFluids;
    private boolean voidNbt;
    /** Place chests and machines. Off skips those blocks for this build. */
    private boolean placeNbtBlocks = true;
    /** Apply saved machine settings. Off leaves a stored block freshly placed. */
    private boolean placeSettings = true;
    /** Apply a full NBT copy. Creative only, and only when the blueprint still has one. */
    private boolean placeAll = true;
    private UUID replaceSchematicId;
    /** A copy that goes to the player's hand and not into the library. */
    private boolean quickCopy;
    private boolean quickKeepsBox;
    private int clipX = Integer.MAX_VALUE;
    private int clipY = Integer.MAX_VALUE;
    private int clipZ = Integer.MAX_VALUE;
    private BlockPos anchor;
    private int workedTicks;
    /** Approximate held-for-floor count for the HUD. Refreshed on a throttle; never scanned every sync. */
    private int heldHint;

    private BuildJob(UUID id, UUID owner, UUID controllerId, Kind kind, ResourceKey<Level> dimension, BlockPos min, BlockPos max, int total) {
        this.id = id;
        this.owner = owner;
        this.controllerId = controllerId;
        this.kind = kind;
        this.dimension = dimension;
        this.min = min;
        this.max = max;
        this.total = total;
    }

    public static BuildJob copy(UUID owner, UUID controllerId, ResourceKey<Level> dimension, BlockPos min, BlockPos max) {
        int width = max.getX() - min.getX() + 1;
        int height = max.getY() - min.getY() + 1;
        int depth = max.getZ() - min.getZ() + 1;
        return new BuildJob(UUID.randomUUID(), owner, controllerId, Kind.COPY, dimension, min, max, width * height * depth);
    }

    public static BuildJob paste(UUID owner, UUID controllerId, ResourceKey<Level> dimension, BlockPos origin, UUID schematicId, int total) {
        BuildJob job = new BuildJob(UUID.randomUUID(), owner, controllerId, Kind.PASTE, dimension, origin, origin, total);
        job.schematicId = schematicId;
        return job;
    }

    public static BuildJob shape(UUID owner, UUID controllerId, ResourceKey<Level> dimension, BlockPos min, BlockPos max) {
        int width = Math.max(1, max.getX() - min.getX() + 1);
        int height = Math.max(1, max.getY() - min.getY() + 1);
        int depth = Math.max(1, max.getZ() - min.getZ() + 1);
        long volume = (long) width * (long) height * (long) depth;
        int total = volume > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) volume;
        return new BuildJob(UUID.randomUUID(), owner, controllerId, Kind.SHAPE, dimension, min, max, total);
    }

    public UUID id() {
        return id;
    }

    public UUID owner() {
        return owner;
    }

    public UUID controllerId() {
        return controllerId;
    }

    public Kind kind() {
        return kind;
    }

    public Phase phase() {
        return phase;
    }

    public void setPhase(Phase phase) {
        this.phase = phase;
    }

    public ResourceKey<Level> dimension() {
        return dimension;
    }

    public BlockPos min() {
        return min;
    }

    public BlockPos max() {
        return max;
    }

    public int total() {
        return total;
    }

    public int cursor() {
        return cursor;
    }

    /** Scan point for a single wright that has to step past a falling block and come back. Not saved. */
    private int pasteProbe;

    public int pasteProbe() {
        return pasteProbe;
    }

    public void setPasteProbe(int pasteProbe) {
        this.pasteProbe = Math.max(0, pasteProbe);
    }

    public void advance() {
        cursor++;
    }

    public boolean isShapeResolved(int index) {
        return shapeProgress != null && shapeProgress.resolved(index);
    }

    int nextShapeIndex() {
        return shapeProgress == null ? 0 : shapeProgress.next;
    }

    boolean resolveShapeIndex(int index) {
        if (shapeProgress == null) {
            shapeProgress = new ShapeProgress(total);
        }
        if (!shapeProgress.resolve(index)) {
            return false;
        }
        cursor++;
        return true;
    }

    /** Sequential scans need only a prefix. Keep a bit per cell once crew work leaves holes. */
    static final class ShapeProgress {
        private final int total;
        private int next;
        private BitSet cells;

        ShapeProgress(int total) {
            this.total = Math.max(0, total);
        }

        boolean resolved(int index) {
            return index >= 0 && (index < next || (cells != null && cells.get(index)));
        }

        boolean resolve(int index) {
            if (index < 0 || index >= total || resolved(index)) {
                return false;
            }
            if (cells == null && index == next) {
                next++;
                return true;
            }
            if (cells == null) {
                cells = new BitSet();
                cells.set(0, next);
            }
            cells.set(index);
            if (index == next) {
                next = cells.nextClearBit(next);
            }
            return true;
        }

        int count() {
            return cells == null ? next : cells.cardinality();
        }

        long[] save() {
            return cells == null ? new long[0] : cells.toLongArray();
        }

        static ShapeProgress load(int total, int cursor, long[] words) {
            ShapeProgress progress = new ShapeProgress(total);
            if (words.length == 0) {
                progress.next = Math.clamp(cursor, 0, progress.total);
            } else {
                BitSet cells = BitSet.valueOf(words);
                if (cells.length() > progress.total) {
                    cells.clear(progress.total, cells.length());
                }
                progress.cells = cells;
                progress.next = cells.nextClearBit(0);
            }
            return progress;
        }
    }

    public int placed() {
        return placed;
    }

    /** How many placed blocks have already been charged to the owner's job credits. */
    private int creditMark;

    public int creditMark() {
        return creditMark;
    }

    public void setCreditMark(int creditMark) {
        this.creditMark = Math.max(0, creditMark);
    }

    public void placedOne() {
        placed++;
    }

    public int operations() {
        return operations;
    }

    /** Count one build/mine operation (one AOE hover or solo place burst). */
    public void operationOne() {
        operations++;
    }

    /** Stall toast already shown for this stall. Cleared when a tick ends with no wait. Not saved. */
    private boolean stallNoticed;

    public boolean stallNoticed() {
        return stallNoticed;
    }

    public void setStallNoticed(boolean stallNoticed) {
        this.stallNoticed = stallNoticed;
    }

    public int skipped() {
        return skipped;
    }

    public void skippedOne() {
        skipped++;
    }

    /** Blocks this job left standing because they hold something or can never be moved. */
    public int left() {
        return left;
    }

    public int leftOut() {
        return leftOut;
    }

    public void leftStanding(int blocks) {
        left += blocks;
    }

    /** Blocks that were left out of the job from the start. */
    public void leaveOut(int blocks) {
        left += blocks;
        leftOut += blocks;
    }

    /** Placed + skipped, capped at the schematic size. Used for HUD progress (not the raw cursor). */
    public int progressDone() {
        if (undoing) {
            return Math.max(0, undoTotal() - refundCount());
        }
        // Shape jobs scan an AABB; cursor is the real progress (most cells are not shape members).
        if (kind == Kind.SHAPE) {
            return Math.min(Math.max(0, cursor), Math.max(1, total));
        }
        int total = Math.max(1, this.total);
        long sum = (long) placed + (long) skipped;
        if (sum < 0L || sum > total) {
            return total;
        }
        return (int) sum;
    }

    /** Skipped cells for display, never more than the remaining schematic after placed. */
    public int progressSkipped() {
        int total = Math.max(0, this.total);
        int placedSafe = Math.min(Math.max(0, placed), total);
        return Math.min(Math.max(0, skipped), total - placedSafe);
    }

    /** Schematic indexes already counted as skipped. Not saved; a reload may count one of them once more. */
    private final Set<Integer> retired = new HashSet<>();

    /** True the first time this block is given up on. Later passes must not count it again. */
    public boolean retire(int index) {
        return retired.add(index);
    }

    /** Whether that block was given up on since the last reload. */
    boolean gaveUp(int index) {
        return retired.contains(index);
    }

    public int skippedSpecial() {
        return skippedSpecial;
    }

    public void skippedSpecialOne() {
        skippedSpecial++;
    }

    public UUID schematicId() {
        return schematicId;
    }

    public void setSchematicId(UUID schematicId) {
        this.schematicId = schematicId;
    }

    public UUID resultSchematicId() {
        return resultSchematicId;
    }

    public void setResultSchematicId(UUID resultSchematicId) {
        this.resultSchematicId = resultSchematicId;
    }

    public UUID droneId() {
        return droneId;
    }

    public static int crewChanges() {
        return crewChanges;
    }

    public static int placeChanges() {
        return placeChanges;
    }

    public void setDroneId(UUID droneId) {
        this.droneId = droneId;
        crewChanges++;
    }

    public boolean hasCrew() {
        return !hands.isEmpty();
    }

    public List<Hand> hands() {
        return hands;
    }

    public int spanX() {
        return spanX;
    }

    public int spanY() {
        return spanY;
    }

    public int spanZ() {
        return spanZ;
    }

    public List<UUID> crewUnits() {
        return List.copyOf(crewUnits);
    }

    /** The wright, by its id in its port, that this hand is; null when it is not known. */
    @Nullable
    public UUID unitOf(Hand hand) {
        int at = hands.indexOf(hand);
        return at >= 0 && at < crewUnits.size() ? crewUnits.get(at) : null;
    }

    public void setCrewUnits(List<UUID> ids) {
        crewChanges++;
        waitOwed = null;
        crewUnits.clear();
        if (ids != null) {
            crewUnits.addAll(ids);
        }
    }

    public void setCrew(List<Integer> rotors, int sizeX, int sizeY, int sizeZ) {
        crewChanges++;
        hands.clear();
        crewUnits.clear();
        awaitDrones = false;
        spanX = Math.max(1, sizeX);
        spanY = Math.max(1, sizeY);
        spanZ = Math.max(1, sizeZ);
        int lanes = rotors.size();
        for (int i = 0; i < lanes; i++) {
            Hand hand = new Hand();
            hand.lane = i;
            hand.lanes = lanes;
            hand.rotor = com.wrights.drone.WrightTier.clamp(rotors.get(i));
            hands.add(hand);
        }
        refreshCrewSource();
    }

    /** 0 unknown, 1 from you, 2 from Wrightport, 3 both — kept after hands clear for the Jobs card. */
    public int crewSource() {
        return crewSource;
    }

    public BlockPos crewSourcePort() {
        return crewSourcePort == null ? BlockPos.ZERO : crewSourcePort;
    }

    /** How many wrights went home because their port no longer reaches it, and that port. Not saved. */
    int cutOff;
    BlockPos cutOffPort;

    /** What it still lacks, as it was a moment ago, for {@link CrewHomes}. Not saved. */
    DroneFleet.Owed owedLately;
    long owedUntil;
    /** The same for a job without wrights, see {@link DroneFleet#owedLately}. Gone when it gets or loses any. */
    DroneFleet.Owed waitOwed;
    Schematic waitOwedOf;
    long waitOwedUntil;

    public void refreshCrewSource() {
        if (hands.isEmpty()) {
            return;
        }
        boolean you = false;
        boolean port = false;
        BlockPos firstPort = null;
        for (Hand hand : hands) {
            if (hand.homePort == null) {
                you = true;
            } else {
                port = true;
                if (firstPort == null) {
                    firstPort = hand.homePort;
                }
            }
        }
        crewSource = you && port ? 3 : port ? 2 : you ? 1 : 0;
        if (firstPort != null) {
            crewSourcePort = firstPort.immutable();
        }
    }

    public boolean awaitingDrones() {
        return awaitDrones;
    }

    public int crewQuota() {
        return crewQuota;
    }

    public void setCrewQuota(int crewQuota) {
        this.crewQuota = Math.max(0, crewQuota);
    }

    int crewLimit() {
        return crewLimit;
    }

    void setCrewLimit(int most) {
        crewLimit = Math.max(0, most);
    }

    boolean crewFixed() {
        return crewFixed;
    }

    void setCrewFixed(boolean fixed) {
        crewFixed = fixed;
    }

    public boolean queued() {
        return queued;
    }

    public void setQueued(boolean queued) {
        this.queued = queued;
    }

    /** Missing blocks wait for items instead of being skipped. The build stays queued while this is on. */
    public boolean deferSupplies() {
        return deferSupplies;
    }

    public void setDeferSupplies(boolean deferSupplies) {
        this.deferSupplies = deferSupplies;
    }

    /** Keeps the largest crew this job was given, so a later resume can refill it. */
    public boolean rememberCrewQuota(int count) {
        if (count > crewQuota) {
            crewQuota = count;
            return true;
        }
        return false;
    }

    public void clearAssigned() {
        crewChanges++;
        waitOwed = null;
        refreshCrewSource();
        hands.clear();
        crewUnits.clear();
        awaitDrones = true;
    }

    public List<UUID> resizeCrew(List<Integer> rotors, int sizeX, int sizeY, int sizeZ, boolean rescan) {
        if (hands.isEmpty()) {
            spanX = Math.max(1, sizeX);
            spanY = Math.max(1, sizeY);
            spanZ = Math.max(1, sizeZ);
        }
        int lanes = rotors.size();
        boolean scan = hands.size() != lanes || (hands.isEmpty() && rescan);
        List<UUID> dropped = new ArrayList<>();
        List<Hand> next = new ArrayList<>();
        for (int i = 0; i < lanes; i++) {
            Hand hand = i < hands.size() ? hands.get(i) : new Hand();
            hand.lane = i;
            hand.lanes = lanes;
            hand.rotor = com.wrights.drone.WrightTier.clamp(rotors.get(i));
            if (scan) {
                hand.cursor = 0;
                hand.rescan = true;
                hand.shareFrom = -1;
                hand.shareTo = -1;
                hand.shareRemain = 0;
            }
            next.add(hand);
        }
        for (int i = lanes; i < hands.size(); i++) {
            if (hands.get(i).entityId != null) {
                dropped.add(hands.get(i).entityId);
            }
        }
        hands.clear();
        hands.addAll(next);
        crewChanges++;
        awaitDrones = false;
        refreshCrewSource();
        return dropped;
    }

    public void resetCrew() {
        for (Hand hand : hands) {
            hand.cursor = 0;
            hand.probe = 0;
            hand.aim = -1;
            hand.opStand = Integer.MIN_VALUE;
            hand.awaitingItems = false;
            hand.waitingOnOthers = false;
            hand.entityId = null;
            hand.lastPos = null;
            hand.rescan = false;
            hand.idle = false;
            hand.shareFrom = -1;
            hand.shareTo = -1;
            hand.shareRemain = 0;
            for (Slice slice : hand.slices) {
                slice.cursor = 0;
                slice.probe = 0;
            }
        }
    }

    public boolean ownsDrone(UUID id) {
        if (id == null) {
            return false;
        }
        if (id.equals(droneId)) {
            return true;
        }
        for (Hand hand : hands) {
            if (id.equals(hand.entityId)) {
                return true;
            }
        }
        return false;
    }

    public BlockPos lastDronePos() {
        return lastDronePos;
    }

    public void setLastDronePos(BlockPos lastDronePos) {
        this.lastDronePos = lastDronePos;
    }

    public List<Schematic.Entry> partial() {
        return partial;
    }

    public String blueprintName() {
        return blueprintName;
    }

    public void setBlueprintName(String blueprintName) {
        this.blueprintName = blueprintName;
    }

    public boolean mining() {
        return mining;
    }

    /** Whether that wright takes blocks away here and does not build: in a digging job, or while it digs one out of the way. */
    public boolean digs(@Nullable Hand hand) {
        return mining || hand != null && !hand.digs.cells().isEmpty();
    }

    public void setMining(boolean mining) {
        this.mining = mining;
    }

    public boolean mineAny() {
        return mineAny;
    }

    /** Whether it digs whatever stands there. When only the rest of it is left it takes just that, and not what was built there while it waited. */
    public boolean digsAny() {
        return mineAny && wholeId == null;
    }

    public void setMineAny(boolean mineAny) {
        this.mineAny = mineAny;
    }

    public boolean mineVoid() {
        return mineVoid;
    }

    /** Null: a job from before there was a choice. It digs at once, with {@link #mineVoid} and {@link #mineTool} as it did then. */
    public com.wrights.dig.DigMode digMode() {
        return digMode;
    }

    public void setDigMode(com.wrights.dig.DigMode mode) {
        this.digMode = mode;
        this.mineVoid = mode == com.wrights.dig.DigMode.VOID;
    }

    /** How many wrights the player wants on a harvest, or 0 for as many as there is work for. */
    private int harvestCrew;
    /** Crystals a harvest took before the ones it is at now. */
    private int harvested;
    /** What a job has dug and found no room for yet. */
    private final List<ItemStack> harvestHeld = new ArrayList<>();
    /**
     * The same from the wrights of ports that may not use the player's inventory: each port keeps its own, and stores it
     * where that port may.
     */
    private final java.util.Map<BlockPos, List<ItemStack>> portHeld = new java.util.LinkedHashMap<>();

    /** What a port has no room for: one of the kinds from {@link #storageWait}, and what the next block may give. */
    record PortWait(int kind, List<ItemStack> need) {
    }

    /** Not saved: the ports whose wrights have to wait for room. Null stands for the player's own port. */
    final java.util.Map<BlockPos, PortWait> portWaits = new java.util.HashMap<>();
    /** Not saved: all work is done, and only what the job holds is still to be stored. */
    boolean onlyHeld;
    /** The boxes a harvest looks after, each with its lowest corner first. */
    private final List<int[]> harvestAreas = new ArrayList<>();
    /** What the player calls a harvest. */
    private String harvestName = "";
    /** Its area was picked from corner to corner, so a block picked beside it does not become part of it. */
    private boolean harvestCorners;
    /** Server tick of the next look. Not saved, so a harvest looks as soon as the world is open again. */
    private int harvestLook;
    /** Where the crystals of a harvest can stand. Found again after a restart. */
    final HarvestSpots harvestSpots = new HarvestSpots();

    /** A job that goes on until it is stopped: it takes the crystals that are full-grown and waits for new ones. */
    public boolean harvests() {
        return mining && com.wrights.blueprint.MineLaunch.harvestTitle(blueprintName);
    }

    /** A harvest that waits for crystals to grow. It holds no wrights and is in nobody's way. */
    public boolean resting() {
        return waitKind == WAIT_GROW && !finished && harvests();
    }

    public void setHarvestCrew(int wrights) {
        this.harvestCrew = Math.max(0, wrights);
    }

    public int harvestCrew() {
        return harvestCrew;
    }

    /** All the crystals it has taken. */
    public int harvested() {
        return harvested + placed;
    }

    public List<ItemStack> harvestHeld() {
        return harvestHeld;
    }

    /** What it holds for each port that may not use the player's inventory. */
    java.util.Map<BlockPos, List<ItemStack>> portHeld() {
        return portHeld;
    }

    void hold(BlockPos port, ItemStack stack) {
        portHeld.computeIfAbsent(port.immutable(), key -> new ArrayList<>()).add(stack);
    }

    /** Takes what it holds for the ports, to store it. */
    public java.util.Map<BlockPos, List<ItemStack>> takePortHeld() {
        java.util.Map<BlockPos, List<ItemStack>> all = new java.util.LinkedHashMap<>(portHeld);
        portHeld.clear();
        return all;
    }

    /** Whether it holds anything that found no room. */
    public boolean holds() {
        return !harvestHeld.isEmpty() || !portHeld.isEmpty();
    }

    /** Everything it holds, for whichever port. */
    public List<ItemStack> allHeld() {
        List<ItemStack> all = new ArrayList<>(harvestHeld);
        portHeld.values().forEach(all::addAll);
        return all;
    }

    List<int[]> harvestAreas() {
        return harvestAreas;
    }

    /** Nothing for one from before harvests had names. */
    public String harvestName() {
        return harvestName;
    }

    void setHarvestName(String name) {
        this.harvestName = name;
    }

    boolean harvestCorners() {
        return harvestCorners;
    }

    void setHarvestCorners(boolean corners) {
        this.harvestCorners = corners;
    }

    /** The box around all a harvest looks after. Only while it rests: the crystals on its list are counted from the corner. */
    void setHarvestBox(BlockPos min, int sizeX, int sizeY, int sizeZ) {
        placeChanges++;
        this.min = min;
        setClip(sizeX, sizeY, sizeZ);
    }

    void lookAgain(int tick) {
        harvestLook = tick;
    }

    int harvestLook() {
        return harvestLook;
    }

    /** Everything is taken: no crew, and nothing to do before that server tick. */
    void rest(int look) {
        clearAssigned();
        setDroneId(null);
        harvestLook = look;
        waitKind = WAIT_GROW;
        // Like any job without wrights. Pause and resume then need none either.
        queued = true;
        if (!paused) {
            clearHold();
        }
    }

    /** These many crystals are ready, and wrights may come. */
    void harvestNext(UUID crystals, int count, int crew) {
        restart();
        schematicId = crystals;
        total = count;
        crewQuota = crew;
        queued = true;
    }

    /** True for a digging job that gives its blocks and takes its time over them. */
    public boolean keepsBlocks() {
        return mining && digMode != null && digMode.keeps();
    }

    /** Whether a wright with those modules can work on this job. */
    public boolean suits(com.wrights.drone.WrightModules modules) {
        return digMode == null || !digMode.special() || com.wrights.dig.DigGear.level(modules, digMode) > 0;
    }

    /** Whether some wright on the job gets anything out of that block. */
    public boolean canHarvest(BlockState state) {
        for (Hand hand : hands) {
            if (com.wrights.dig.DigSpeed.canHarvest(state, hand.fabricator)) {
                return true;
            }
        }
        return hands.isEmpty();
    }

    public int tooHard() {
        return tooHard;
    }

    /** The lowest tier that would have taken all of those, or one above Apex when none does. */
    public int hardNeeds() {
        return hardNeeds;
    }

    public void tooHardOne(int needs) {
        tooHard++;
        hardNeeds = Math.max(hardNeeds, needs);
    }

    /** Those blocks are open again, and are all that is left. {@code first} of them belong to the part that is mined first. */
    void waitForBetter(java.util.Collection<Schematic.Entry> left, int first) {
        for (Schematic.Entry entry : left) {
            settledGhosts.remove(BlockPos.asLong(Short.toUnsignedInt(entry.x()), Short.toUnsignedInt(entry.y()), Short.toUnsignedInt(entry.z())));
        }
        // The rest of them have new places in the list.
        retired.clear();
        skipped = Math.max(0, skipped - left.size());
        tooHard = Math.max(0, tooHard - left.size());
        hardNeeds = tooHard > 0 ? com.wrights.drone.WrightTier.APEX + 1 : 0;
        cursor = 0;
        pasteProbe = 0;
        crewWork = null;
        hardBlocks = null;
        setMineFirst(first);
        waitsForBetter = true;
        waitKind = WAIT_NONE;
    }

    /** The schematic with all of its blocks, while the job itself has only the rest of them. Null when it never waited. */
    @org.jetbrains.annotations.Nullable
    public UUID wholeId() {
        return wholeId;
    }

    /** From now on it has only the rest of its blocks. The whole is remembered the first time. */
    void takeRest(UUID rest) {
        if (wholeId == null) {
            wholeId = schematicId;
            wholeFirst = mineFirst;
        }
        schematicId = rest;
    }

    /** It has all of its blocks again, for its page and for Do again. */
    void takeWhole() {
        schematicId = wholeId;
        setMineFirst(wholeFirst);
        wholeId = null;
        wholeFirst = 0;
        hardBlocks = null;
    }

    /** It waits in line for a wright that can dig what the others could not. It holds no other job back. */
    public boolean waitsForBetter() {
        return waitsForBetter && queued && !finished && crewUnits.isEmpty();
    }

    /** Mining: the first this many blocks (a tunnel) are all mined before any block after them. 0 = any order. */
    public int mineFirst() {
        return mineFirst;
    }

    public void setMineFirst(int mineFirst) {
        this.mineFirst = Math.max(0, mineFirst);
        this.firstDone = false;
        this.firstCheckedTick = Long.MIN_VALUE;
    }

    /**
     * True while some of the first {@link #mineFirst()} blocks still stand. {@code open} does the check; it runs
     * at most once a game tick, and once the first part is done it stays done.
     */
    public boolean firstPartOpen(long tick, java.util.function.BooleanSupplier open) {
        if (mineFirst <= 0 || firstDone) {
            return false;
        }
        if (tick != firstCheckedTick) {
            firstCheckedTick = tick;
            firstOpen = open.getAsBoolean();
            if (!firstOpen) {
                firstDone = true;
            }
        }
        return firstOpen;
    }

    /** Who the player chose for this one job. Null when its kind decides. */
    @org.jetbrains.annotations.Nullable
    public com.wrights.crew.CrewChoice crewChoice() {
        return crewChoice;
    }

    public void setCrewChoice(@org.jetbrains.annotations.Nullable com.wrights.crew.CrewChoice choice) {
        this.crewChoice = choice;
    }

    /** The wrights that go on this job whatever work they are set to: those the player put on it by hand, and those that were on it when they were set to other work. */
    public java.util.Set<UUID> picked() {
        return picked;
    }

    public void setMineVoid(boolean mineVoid) {
        this.mineVoid = mineVoid;
    }

    public ItemStack mineTool() {
        return mineTool;
    }

    public void setMineTool(ItemStack mineTool) {
        this.mineTool = mineTool == null || mineTool.isEmpty() ? ItemStack.EMPTY : mineTool.copy();
    }

    public boolean copyFluids() {
        return copyFluids;
    }

    public void setCopyFluids(boolean copyFluids) {
        this.copyFluids = copyFluids;
    }

    public boolean copyNbtBlocks() {
        return copyNbtBlocks;
    }

    public boolean copyNbtSettings() {
        return copyNbtSettings;
    }

    public boolean copyNbtAll() {
        return copyNbtAll;
    }

    public void setCopyNbt(boolean copyNbtBlocks, boolean copyNbtSettings, boolean copyNbtAll) {
        this.copyNbtBlocks = copyNbtBlocks;
        this.copyNbtSettings = copyNbtBlocks && copyNbtSettings && !copyNbtAll;
        this.copyNbtAll = copyNbtBlocks && copyNbtAll;
    }

    public byte[] copyTurns() {
        return copyTurns;
    }

    public void setCopyTurns(byte[] copyTurns) {
        if (copyTurns == null || copyTurns.length == 0) {
            this.copyTurns = new byte[0];
            return;
        }
        int count = Math.min(copyTurns.length, 24);
        this.copyTurns = new byte[count];
        System.arraycopy(copyTurns, 0, this.copyTurns, 0, count);
    }

    public boolean placeFluids() {
        return placeFluids;
    }

    public boolean voidBlocks() {
        return voidBlocks;
    }

    public boolean voidFluids() {
        return voidFluids;
    }

    public boolean voidNbt() {
        return voidNbt;
    }

    public boolean placeNbtBlocks() {
        return placeNbtBlocks;
    }

    public boolean placeSettings() {
        return placeSettings;
    }

    public boolean placeAll() {
        return placeAll;
    }

    public void setPasteOptions(boolean placeFluids, boolean voidBlocks, boolean voidFluids, boolean voidNbt) {
        setPasteOptions(placeFluids, voidBlocks, voidFluids, voidNbt, true, true, true);
    }

    public void setPasteOptions(boolean placeFluids, boolean voidBlocks, boolean voidFluids, boolean voidNbt, boolean placeNbt, boolean placeSettings, boolean placeAll) {
        this.placeFluids = placeFluids;
        this.voidBlocks = voidBlocks;
        this.voidFluids = voidFluids;
        this.voidNbt = voidNbt;
        this.placeNbtBlocks = placeNbt;
        this.placeSettings = placeSettings;
        this.placeAll = placeAll;
    }

    public boolean quickCopy() {
        return quickCopy;
    }

    /** Whether the box stays when a quick copy finds nothing in it. */
    public boolean quickKeepsBox() {
        return quickKeepsBox;
    }

    public void setQuickCopy(boolean keepsBox) {
        quickCopy = true;
        quickKeepsBox = keepsBox;
    }

    public UUID replaceSchematicId() {
        return replaceSchematicId;
    }

    public void setReplaceSchematicId(UUID replaceSchematicId) {
        this.replaceSchematicId = replaceSchematicId;
    }

    public void setClip(int clipX, int clipY, int clipZ) {
        placeChanges++;
        this.clipX = Math.max(1, clipX);
        this.clipY = Math.max(1, clipY);
        this.clipZ = Math.max(1, clipZ);
    }

    public int clipX() {
        return clipX;
    }

    public int clipY() {
        return clipY;
    }

    public int clipZ() {
        return clipZ;
    }

    public boolean outsideClip(Schematic.Entry entry) {
        return entry.x() >= clipX || entry.y() >= clipY || entry.z() >= clipZ;
    }

    public void setAnchor(BlockPos anchor) {
        this.anchor = anchor == null ? null : anchor.immutable();
    }

    public BlockPos anchor() {
        return anchor != null ? anchor : min;
    }

    /** The corner of its box across from {@link #min()}. */
    public BlockPos boxMax() {
        return kind == Kind.COPY || kind == Kind.SHAPE ? max : min.offset(boxSizeX() - 1, boxSizeY() - 1, boxSizeZ() - 1);
    }

    /** True when it has wrights of its own, at work or docked and waiting. */
    public boolean holdsWrights() {
        return !crewUnits.isEmpty() || !hands.isEmpty() || droneId != null;
    }

    public int boxSizeX() {
        if (kind == Kind.COPY || kind == Kind.SHAPE) {
            return Math.max(1, max.getX() - min.getX() + 1);
        }
        return clipX == Integer.MAX_VALUE ? 1 : clipX;
    }

    public int boxSizeY() {
        if (kind == Kind.COPY || kind == Kind.SHAPE) {
            return Math.max(1, max.getY() - min.getY() + 1);
        }
        return clipY == Integer.MAX_VALUE ? 1 : clipY;
    }

    public int boxSizeZ() {
        if (kind == Kind.COPY || kind == Kind.SHAPE) {
            return Math.max(1, max.getZ() - min.getZ() + 1);
        }
        return clipZ == Integer.MAX_VALUE ? 1 : clipZ;
    }

    public static final int HOLD_NONE = 0;
    public static final int HOLD_MANUAL = 1;
    public static final int HOLD_NO_WRIGHTS = 2;
    public static final int HOLD_PLAYER_RANGE = 3;
    public static final int HOLD_PORT_RANGE = 4;
    public static final int HOLD_DIMENSION = 5;
    public static final int HOLD_CHUNK = 6;

    public static final int WAIT_NONE = 0;
    public static final int WAIT_FLOOR = 1;
    public static final int WAIT_CHUNK = 2;
    public static final int WAIT_ITEMS = 3;
    public static final int WAIT_ENERGY = 4;
    /** The owner's job credits ran out. The crew is home and the job carries on as the pool refills. */
    public static final int WAIT_CREDITS = 5;
    /** A mining job has nowhere to put what it breaks: the bound chest and the owner's inventory are full. */
    public static final int WAIT_FULL = 6;
    /** A harvest with nothing to take: it looks again after a while and has no wrights until then. */
    public static final int WAIT_GROW = 7;
    /** The owner is in Adventure, or in Spectator from there, and may not change anything. */
    public static final int WAIT_ADVENTURE = 8;
    /** The same as {@link #WAIT_FULL}, but it is the linked network that has no room for what is dug. */
    public static final int WAIT_NET_FULL = 9;
    /** There is only the linked network to put it in, and that is off. */
    public static final int WAIT_NET_OFF = 10;
    /** No chest is bound to the port, and it may use nothing else. */
    public static final int WAIT_NO_CHEST = 11;
    /** The port's chest is not there any more. */
    public static final int WAIT_CHEST_GONE = 12;
    /** The port's chest is out of reach, or something keeps it shut. */
    public static final int WAIT_CHEST_SHUT = 13;
    /** The port may only use its chest, and it is full. */
    public static final int WAIT_CHEST_FULL = 14;
    /** The rules of the port's chest do not let the items in. */
    public static final int WAIT_CHEST_REFUSES = 15;
    /** The port may only use digital storage, and none is linked. */
    public static final int WAIT_NO_NETWORK = 16;
    /** The port is set to use no storage. */
    public static final int WAIT_NO_STORAGE = 17;
    /** The port may use the storage network, and there is no chest in it. */
    public static final int WAIT_NO_NET_CHEST = 18;
    private static final int WAIT_LAST = WAIT_NO_NET_CHEST;

    /** What the texts for a job that waits for storage end with, or null when it waits for something else. */
    @org.jetbrains.annotations.Nullable
    public static String storageWait(int kind) {
        return switch (kind) {
            case WAIT_FULL -> "full";
            case WAIT_NET_FULL -> "net_full";
            case WAIT_NET_OFF -> "net_off";
            case WAIT_NO_CHEST -> "no_chest";
            case WAIT_CHEST_GONE -> "chest_gone";
            case WAIT_CHEST_SHUT -> "chest_shut";
            case WAIT_CHEST_FULL -> "chest_full";
            case WAIT_CHEST_REFUSES -> "chest_refuses";
            case WAIT_NO_NETWORK -> "no_network";
            case WAIT_NO_STORAGE -> "no_storage";
            case WAIT_NO_NET_CHEST -> "no_net_chest";
            default -> null;
        };
    }

    private boolean paused;
    private int hold = HOLD_NONE;
    private int waitKind = WAIT_NONE;
    private BlockPos holdPort;
    private boolean awaitDrones;
    private int crewQuota;
    /** No more than this, or 0 for as many as make it end sooner. */
    private int crewLimit;
    /** The player told how many on the job's page. */
    private boolean crewFixed;
    /** Not saved: how much there is to do, and for which blueprint. */
    com.wrights.crew.CrewPick.Work crewWork;
    UUID crewWorkFor;
    /** Not saved. What of it is too hard for some, counted once. */
    HardBlocks hardBlocks;
    @org.jetbrains.annotations.Nullable
    private com.wrights.crew.CrewChoice crewChoice;
    private final java.util.Set<UUID> picked = new java.util.LinkedHashSet<>();
    /** Waiting for wrights. It only accepts homes that can reach the build. */
    private boolean queued;
    /** Survival queue: place blocks as items arrive, and keep the queued ghost until the job ends. */
    private boolean deferSupplies;
    private boolean finished;
    private boolean stopped;
    private boolean undone;
    private boolean undoing;
    private int historyOrder;
    private int undoTotal;
    private int returned;

    public boolean paused() {
        return paused;
    }

    public int hold() {
        return hold;
    }

    public int waitKind() {
        return waitKind;
    }

    public void setWaitKind(int waitKind) {
        this.waitKind = waitKind;
    }

    public void noteHold(int reason, BlockPos port) {
        this.hold = reason;
        this.holdPort = port == null ? null : port.immutable();
    }

    public void clearHold() {
        hold = HOLD_NONE;
        holdPort = null;
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    public void workedTick() {
        if (workedTicks < Integer.MAX_VALUE) {
            workedTicks++;
        }
    }

    public int workedTicks() {
        return workedTicks;
    }

    public int heldHint() {
        return heldHint;
    }

    public void setHeldHint(int heldHint) {
        this.heldHint = Math.max(0, heldHint);
    }

    public int elapsedSeconds() {
        return workedTicks / 20;
    }

    public boolean finished() {
        return finished;
    }

    public boolean stopped() {
        return stopped;
    }

    public boolean undone() {
        return undone;
    }

    public boolean undoing() {
        return undoing;
    }

    public int historyOrder() {
        return historyOrder;
    }

    public int undoTotal() {
        return undoTotal;
    }

    public int returned() {
        return returned;
    }

    private BlockPos supplyPos;

    public BlockPos supplyPos() {
        return supplyPos;
    }

    private String supplyDimension;

    public void setSupply(BlockPos supplyPos, ResourceKey<Level> dimension) {
        this.supplyPos = supplyPos == null ? null : supplyPos.immutable();
        this.supplyDimension = supplyPos == null || dimension == null ? null : Ids.of(dimension).toString();
    }

    public String supplyDimension() {
        return supplyDimension;
    }

    private boolean supplyPlayerFirst = true;
    private String supplyOrder = com.wrights.blueprint.ShapeSupply.DEFAULT_ORDER;

    public String supplyOrder() {
        return supplyOrder == null || supplyOrder.isBlank() ? com.wrights.blueprint.ShapeSupply.DEFAULT_ORDER : supplyOrder;
    }

    public void setSupplyOrder(String supplyOrder) {
        this.supplyOrder = com.wrights.blueprint.ShapeSupply.encode(com.wrights.blueprint.ShapeSupply.parse(supplyOrder));
        this.supplyPlayerFirst = com.wrights.blueprint.ShapeSupply.playerSourcesFirst(com.wrights.blueprint.ShapeSupply.parse(this.supplyOrder));
    }

    public List<Refund> refunds() {
        return refunds;
    }

    public int refundCount() {
        return refunds.size();
    }

    public boolean canUndo() {
        return finished && (kind == Kind.PASTE || kind == Kind.SHAPE) && !refunds.isEmpty();
    }

    // --- Shape stream (no full cell list) ---
    private int shapeKind;
    private int shapeSize = 1;
    private int shapeHeight = 1;
    private int shapeThickness = 1;
    private int shapeAxis;
    private int shapeYaw;
    private int shapePivot;
    private boolean shapeHollow;
    private BlockPos shapeCenter = BlockPos.ZERO;
    private String shapeMaterials = "";
    /** Exchange replaces matching world blocks instead of only filling air. */
    private boolean exchange;
    /** Blocks to replace when {@link #exchange}; blank = any non-air. */
    private String exchangeFrom = "";
    /** When true, Exchange silk-touches replaced blocks instead of voiding them. */
    private boolean exchangeSilk;
    /** Place tool job (not Shape / Exchange) — may use the doubled wright cap. */
    private boolean placeTool;
    private int shapeFillMode;
    private int shapeOrderBatch = 1;
    private long shapeSeed;
    private int shapeOrderIndex;

    public void setShapeStream(
            int kind,
            int size,
            int height,
            int thickness,
            int axis,
            int yaw,
            int pivot,
            boolean hollow,
            BlockPos center,
            String materials,
            int fillMode,
            int orderBatch,
            long seed,
            boolean exchange,
            String exchangeFrom) {
        setShapeStream(kind, size, height, thickness, axis, yaw, pivot, hollow, center, materials, fillMode, orderBatch, seed, exchange, exchangeFrom, false);
    }

    public void setShapeStream(
            int kind,
            int size,
            int height,
            int thickness,
            int axis,
            int yaw,
            int pivot,
            boolean hollow,
            BlockPos center,
            String materials,
            int fillMode,
            int orderBatch,
            long seed,
            boolean exchange,
            String exchangeFrom,
            boolean exchangeSilk) {
        this.shapeKind = kind;
        this.shapeSize = Math.max(1, size);
        this.shapeHeight = Math.max(1, height);
        this.shapeThickness = Math.max(1, thickness);
        this.shapeAxis = axis;
        this.shapeYaw = yaw;
        this.shapePivot = pivot;
        this.shapeHollow = hollow;
        this.shapeCenter = center == null ? BlockPos.ZERO : center.immutable();
        this.shapeMaterials = materials == null ? "" : materials;
        this.exchange = exchange;
        this.exchangeFrom = exchangeFrom == null ? "" : exchangeFrom;
        this.exchangeSilk = exchange && exchangeSilk;
        this.shapeFillMode = fillMode;
        this.shapeOrderBatch = Math.max(1, orderBatch);
        this.shapeSeed = seed;
        this.shapeOrderIndex = 0;
    }

    public boolean exchangeJob() {
        return exchange;
    }

    public String exchangeFrom() {
        return exchangeFrom;
    }

    public boolean exchangeSilk() {
        return exchangeSilk;
    }

    public boolean placeTool() {
        return placeTool;
    }

    public void setPlaceTool(boolean placeTool) {
        this.placeTool = placeTool;
    }

    public int shapeKind() {
        return shapeKind;
    }

    public int shapeSize() {
        return shapeSize;
    }

    public int shapeHeight() {
        return shapeHeight;
    }

    public int shapeThickness() {
        return shapeThickness;
    }

    public int shapeAxis() {
        return shapeAxis;
    }

    public int shapeYaw() {
        return shapeYaw;
    }

    public int shapePivot() {
        return shapePivot;
    }

    public boolean shapeHollow() {
        return shapeHollow;
    }

    public BlockPos shapeCenter() {
        return shapeCenter;
    }

    public String shapeMaterials() {
        return shapeMaterials;
    }

    public int shapeFillMode() {
        return shapeFillMode;
    }

    public int shapeOrderBatch() {
        return shapeOrderBatch;
    }

    public long shapeSeed() {
        return shapeSeed;
    }

    public void shapeOrderAdvance() {
        shapeOrderIndex++;
    }

    public void recordPlaced(short x, short y, short z, BlockState state, boolean paid) {
        recordPlaced(x, y, z, state, paid, Refund.NO_EXTRAS, null, null);
    }

    /**
     * @param restore for Exchange: the block that was swapped out, put back on undo.
     *                Null for normal place undos (remove to air).
     */
    public void recordPlaced(short x, short y, short z, BlockState state, boolean paid, int[] extras,
            @Nullable BlockState restore, @Nullable Integer data) {
        refunds.add(new Refund(x, y, z, state, paid, paid ? extras : Refund.NO_EXTRAS, restore, data));
        settleGhost(x, y, z);
    }

    /** Remember a gravity block that was intentionally left floating during this paste. */
    public void noteHungFall(BlockPos worldPos) {
        hungFalls.add(worldPos.asLong());
    }

    /** Drop a cell from the hang list once undo cleared it (or it no longer needs scrubbing). */
    public void clearHungFall(BlockPos worldPos) {
        hungFalls.remove(worldPos.asLong());
    }

    public Set<Long> hungFalls() {
        return hungFalls;
    }

    /** The real block has this cell, so its ghost should not come back if the block is broken. */
    public void settleGhost(short x, short y, short z) {
        settledGhosts.add(BlockPos.asLong(Short.toUnsignedInt(x), Short.toUnsignedInt(y), Short.toUnsignedInt(z)));
    }

    /**
     * True once this cell was placed or skipped. Later world changes (a cactus popping off, a player
     * breaking the block) must not make the job try that schematic cell again.
     * <p>
     * Must stay O(1): crew scans call this for every unfinished cell many times per tick. Walking
     * {@link #refunds} here made large jobs slow down as more blocks were placed.
     */
    public boolean isSettled(short x, short y, short z) {
        return settledGhosts.contains(
                BlockPos.asLong(Short.toUnsignedInt(x), Short.toUnsignedInt(y), Short.toUnsignedInt(z)));
    }

    /** Ensure every refund cell is marked settled (covers older saves that only stored refunds). */
    private void syncSettledFromRefunds() {
        for (Refund refund : refunds) {
            settledGhosts.add(BlockPos.asLong(
                    Short.toUnsignedInt(refund.x()),
                    Short.toUnsignedInt(refund.y()),
                    Short.toUnsignedInt(refund.z())));
        }
    }

    public Refund pollRefund() {
        if (refunds.isEmpty()) {
            return null;
        }
        return refunds.remove(refunds.size() - 1);
    }

    public Refund takeRefund(int index) {
        return refunds.remove(index);
    }

    public void restoreRefund(Refund refund) {
        refunds.add(refund);
    }

    public void restoreRefund(int index, Refund refund) {
        refunds.add(Math.min(Math.max(0, index), refunds.size()), refund);
    }

    /** Undo leaves this place alone from now on: what stands there, or stood there, was moved by the player. */
    public boolean forgetPlaced(BlockPos worldPos) {
        int before = refunds.size();
        int x = worldPos.getX() - min.getX();
        int y = worldPos.getY() - min.getY();
        int z = worldPos.getZ() - min.getZ();
        refunds.removeIf(refund -> refund.x() == x && refund.y() == y && refund.z() == z);
        int gone = before - refunds.size();
        if (undoing) {
            skipped += gone;
        }
        return gone > 0;
    }

    public boolean hasRefunds() {
        return !refunds.isEmpty();
    }

    /** Whether the one wright of a job without a crew is ready for its next operation. */
    boolean soloRested(long now, int fabricator) {
        return now - soloWorked >= com.wrights.drone.WrightTier.restTicks(fabricator) || now < soloWorked;
    }

    void soloWorked(long now) {
        soloWorked = now;
    }

    public BlockPos lastRefundPos() {
        Refund refund = refunds.get(refunds.size() - 1);
        return min.offset(refund.x(), refund.y(), refund.z());
    }

    public void returnedOne() {
        returned++;
    }

    /** A fresh pass must not inherit a queue or wait reason from a stopped build. */
    private void clearWaiting() {
        paused = false;
        queued = false;
        deferSupplies = false;
        stallNoticed = false;
        waitKind = WAIT_NONE;
        heldHint = 0;
        clearHold();
    }

    public boolean beginUndo() {
        if (refunds.isEmpty() || (kind != Kind.PASTE && kind != Kind.SHAPE)) {
            return false;
        }
        undoing = true;
        finished = false;
        crewChanges++;
        stopped = false;
        undone = false;
        clearWaiting();
        undoTotal = refunds.size();
        returned = 0;
        skipped = 0;
        left = 0;
        leftOut = 0;
        cursor = 0;
        // Fresh op count for the undo pass — do not keep the place job's bursts.
        operations = 0;
        for (Hand hand : hands) {
            hand.opStand = Integer.MIN_VALUE;
        }
        return true;
    }

    /** Job history keeps the size and source, never a claim to a drone that has flown home. */
    private void releaseArchivedCrew() {
        rememberCrewQuota(hands.size());
        hands.clear();
        crewUnits.clear();
        awaitDrones = false;
        droneId = null;
    }

    public void markFinished(int order, boolean stopped) {
        refreshCrewSource();
        releaseArchivedCrew();
        finished = true;
        crewChanges++;
        this.stopped = stopped;
        if (stopped) {
            undone = false;
        }
        undoing = false;
        historyOrder = order;
        shapeProgress = null;
        clearWaiting();
    }

    public void markUndone() {
        undone = true;
        stopped = false;
    }

    public void restart() {
        finished = false;
        crewChanges++;
        waitOwed = null;
        stopped = false;
        undone = false;
        undoing = false;
        clearWaiting();
        awaitDrones = false;
        cursor = 0;
        creditMark = 0;
        operations = 0;
        undoTotal = 0;
        returned = 0;
        retired.clear();
        firstDone = false;
        firstCheckedTick = Long.MIN_VALUE;
        pasteProbe = 0;
        if (harvests()) {
            harvested += placed;
        } else {
            // Do again is a new job.
            picked.clear();
        }
        placed = 0;
        settledGhosts.clear();
        shapeProgress = null;
        skipped = 0;
        skippedSpecial = 0;
        tooHard = 0;
        hardNeeds = 0;
        waitsForBetter = false;
        droneId = null;
        lastDronePos = null;
        workedTicks = 0;
        resetCrew();
    }

    public boolean tickMessage() {
        if (messageDelay > 0) {
            messageDelay--;
            return false;
        }
        messageDelay = 20;
        return true;
    }

    public BlockPos scanPos() {
        return scanPosAt(cursor);
    }

    /** AABB cell for a linear scan index (same X→Y→Z order as {@link #scanPos()}). */
    public BlockPos scanPosAt(int index) {
        int width = max.getX() - min.getX() + 1;
        int height = max.getY() - min.getY() + 1;
        int x = min.getX() + (index % width);
        int y = min.getY() + ((index / width) % height);
        int z = min.getZ() + (index / (width * height));
        return new BlockPos(x, y, z);
    }

    /** Linear scan index for a world cell inside this job's box, or -1 when outside. */
    public int scanIndex(BlockPos pos) {
        if (pos == null || !contains(pos)) {
            return -1;
        }
        int width = max.getX() - min.getX() + 1;
        int height = max.getY() - min.getY() + 1;
        int lx = pos.getX() - min.getX();
        int ly = pos.getY() - min.getY();
        int lz = pos.getZ() - min.getZ();
        return lx + ly * width + lz * width * height;
    }

    public boolean contains(BlockPos pos) {
        return pos.getX() >= min.getX() && pos.getX() <= max.getX()
                && pos.getY() >= min.getY() && pos.getY() <= max.getY()
                && pos.getZ() >= min.getZ() && pos.getZ() <= max.getZ();
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = saveWithoutRefunds(registries);
        tag.put("refunds", saveRefunds(refunds));
        return tag;
    }

    /** One for each block that is done, so in a large job this is most of it. They never change, so any thread may do this with a copy of the list. */
    public static ListTag saveRefunds(List<Refund> refunds) {
        ListTag list = new ListTag();
        for (Refund refund : refunds) {
            list.add(refund.save());
        }
        return list;
    }

    public CompoundTag saveWithoutRefunds(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        Older.stamp(tag);
        Nbt.putUUID(tag, "id", id);
        Nbt.putUUID(tag, "owner", owner);
        Nbt.putUUID(tag, "controller", controllerId);
        tag.putString("kind", kind.name());
        tag.putString("phase", phase.name());
        tag.putString("dimension", Ids.of(dimension).toString());
        tag.put("min", Nbt.writeBlockPos(min));
        tag.put("max", Nbt.writeBlockPos(max));
        tag.putInt("total", total);
        tag.putInt("cursor", cursor);
        tag.putInt("placed", placed);
        tag.putInt("creditMark", creditMark);
        tag.putInt("operations", operations);
        tag.putInt("skipped", skipped);
        tag.putInt("skippedSpecial", skippedSpecial);
        tag.putInt("left", left);
        tag.putInt("leftOut", leftOut);
        if (schematicId != null) {
            Nbt.putUUID(tag, "schematic", schematicId);
        }
        if (resultSchematicId != null) {
            Nbt.putUUID(tag, "result", resultSchematicId);
        }
        if (droneId != null) {
            Nbt.putUUID(tag, "drone", droneId);
        }
        if (lastDronePos != null) {
            tag.put("dronePos", Nbt.writeBlockPos(lastDronePos));
        }
        if (!hands.isEmpty()) {
            ListTag crew = new ListTag();
            for (Hand hand : hands) {
                CompoundTag handTag = new CompoundTag();
                handTag.putInt("lane", hand.lane);
                handTag.putInt("lanes", hand.lanes);
                hand.saveParts(handTag);
                handTag.putInt("placeCredit", hand.placeCredit);
                handTag.putInt("cursor", hand.cursor);
                handTag.putInt("shareFrom", hand.shareFrom);
                handTag.putInt("shareTo", hand.shareTo);
                handTag.putInt("shareRemain", hand.shareRemain);
                handTag.putBoolean("rescan", hand.rescan);
                handTag.putBoolean("idle", hand.idle);
                if (!hand.slices.isEmpty()) {
                    ListTag slices = new ListTag();
                    for (Slice slice : hand.slices) {
                        CompoundTag sliceTag = new CompoundTag();
                        sliceTag.putInt("x0", slice.x0);
                        sliceTag.putInt("y0", slice.y0);
                        sliceTag.putInt("z0", slice.z0);
                        sliceTag.putInt("x1", slice.x1);
                        sliceTag.putInt("y1", slice.y1);
                        sliceTag.putInt("z1", slice.z1);
                        sliceTag.putInt("cursor", slice.cursor);
                        slices.add(sliceTag);
                    }
                    handTag.put("slices", slices);
                }
                if (hand.entityId != null) {
                    Nbt.putUUID(handTag, "entity", hand.entityId);
                }
                if (hand.lastPos != null) {
                    handTag.put("pos", Nbt.writeBlockPos(hand.lastPos));
                }
                if (hand.homePort != null) {
                    handTag.put("home", Nbt.writeBlockPos(hand.homePort));
                }
                if (hand.stranded) {
                    handTag.putBoolean("stranded", true);
                }
                if (hand.sheltering) {
                    handTag.putBoolean("sheltering", true);
                }
                if (hand.wrightName != null && !hand.wrightName.isBlank()) {
                    handTag.putString("wrightName", hand.wrightName);
                }
                com.wrights.drone.Swarm.writeExtra(handTag, "wrightExtra", hand.wrightExtra, registries);
                crew.add(handTag);
            }
            tag.put("hands", crew);
            tag.putInt("spanX", spanX);
            tag.putInt("spanY", spanY);
            tag.putInt("spanZ", spanZ);
        }
        if (!crewUnits.isEmpty()) {
            ListTag units = new ListTag();
            for (UUID unit : crewUnits) {
                CompoundTag unitTag = new CompoundTag();
                Nbt.putUUID(unitTag, "id", unit);
                units.add(unitTag);
            }
            tag.put("crewUnits", units);
        }
        if (blueprintName != null) {
            tag.putString("blueprintName", blueprintName);
        }
        if (registries != null && !harvestHeld.isEmpty()) {
            tag.put("harvestHeld", com.wrights.schematic.HeldBack.save(harvestHeld, registries));
        }
        if (registries != null && !portHeld.isEmpty()) {
            net.minecraft.nbt.ListTag ports = new net.minecraft.nbt.ListTag();
            portHeld.forEach((port, stacks) -> {
                CompoundTag entry = new CompoundTag();
                entry.put("port", Nbt.writeBlockPos(port));
                entry.put("items", com.wrights.schematic.HeldBack.save(stacks, registries));
                ports.add(entry);
            });
            tag.put("portHeld", ports);
        }
        if (mining) {
            tag.putBoolean("mining", true);
            tag.putBoolean("mineAny", mineAny);
            tag.putBoolean("mineVoid", mineVoid);
            if (digMode != null) {
                tag.putString("digMode", digMode.id());
                tag.putInt("tooHard", tooHard);
                tag.putInt("hardNeeds", hardNeeds);
                tag.putBoolean("waitsForBetter", waitsForBetter);
            }
            if (wholeId != null) {
                Nbt.putUUID(tag, "whole", wholeId);
                tag.putInt("wholeFirst", wholeFirst);
            }
            if (mineFirst > 0) {
                tag.putInt("mineFirst", mineFirst);
            }
            if (harvests()) {
                tag.putInt("harvestCrew", harvestCrew);
                tag.putInt("harvested", harvested);
                ListTag areas = new ListTag();
                harvestAreas.forEach(area -> areas.add(new net.minecraft.nbt.IntArrayTag(area)));
                tag.put("harvestAreas", areas);
                tag.putString("harvestName", harvestName);
                tag.putBoolean("harvestCorners", harvestCorners);
            }
            if (mineTool != null && !mineTool.isEmpty() && registries != null) {
                tag.put("mineTool", Stacks.save(mineTool, registries));
            }
        }
        if (kind == Kind.SHAPE) {
            if (!finished && !undoing && shapeProgress != null) {
                tag.putLongArray("shapeResolved", shapeProgress.save());
            }
            tag.putInt("shapeKind", shapeKind);
            tag.putInt("shapeSize", shapeSize);
            tag.putInt("shapeHeight", shapeHeight);
            tag.putInt("shapeThickness", shapeThickness);
            tag.putInt("shapeAxis", shapeAxis);
            tag.putInt("shapeYaw", shapeYaw);
            tag.putInt("shapePivot", shapePivot);
            tag.putBoolean("shapeHollow", shapeHollow);
            tag.put("shapeCenter", Nbt.writeBlockPos(shapeCenter));
            tag.putString("shapeMaterials", shapeMaterials == null ? "" : shapeMaterials);
            tag.putBoolean("exchange", exchange);
            tag.putString("exchangeFrom", exchangeFrom == null ? "" : exchangeFrom);
            tag.putBoolean("exchangeSilk", exchangeSilk);
            tag.putBoolean("placeTool", placeTool);
            tag.putInt("shapeFillMode", shapeFillMode);
            tag.putInt("shapeOrderBatch", shapeOrderBatch);
            tag.putLong("shapeSeed", shapeSeed);
            tag.putInt("shapeOrderIndex", shapeOrderIndex);
        }
        tag.putBoolean("copyFluids", copyFluids);
        tag.putBoolean("copyNbtBlocks", copyNbtBlocks);
        tag.putBoolean("copyNbtSettings", copyNbtSettings);
        tag.putBoolean("copyNbtAll", copyNbtAll);
        if (copyTurns.length > 0) {
            tag.putByteArray("copyTurns", copyTurns);
        }
        tag.putBoolean("placeFluids", placeFluids);
        tag.putBoolean("voidBlocks", voidBlocks);
        tag.putBoolean("voidFluids", voidFluids);
        tag.putBoolean("voidNbt", voidNbt);
        tag.putBoolean("placeNbtBlocks", placeNbtBlocks);
        tag.putBoolean("placeSettings", placeSettings);
        tag.putBoolean("placeAll", placeAll);
        if (replaceSchematicId != null) {
            Nbt.putUUID(tag, "replace", replaceSchematicId);
        }
        if (quickCopy) {
            tag.putBoolean("quickCopy", true);
        }
        if (supplyPos != null) {
            tag.put("supply", Nbt.writeBlockPos(supplyPos));
            if (supplyDimension != null) {
                tag.putString("supplyDim", supplyDimension);
            }
        }
        tag.putBoolean("supplyPlayerFirst", supplyPlayerFirst);
        tag.putString("supplyOrder", supplyOrder());
        if (anchor != null) {
            tag.put("anchor", Nbt.writeBlockPos(anchor));
        }
        tag.putInt("workedTicks", workedTicks);
        tag.putBoolean("paused", paused);
        tag.putInt("hold", hold);
        tag.putInt("waitKind", waitKind);
        if (holdPort != null) {
            tag.put("holdPort", Nbt.writeBlockPos(holdPort));
        }
        if (crewChoice != null) {
            tag.put("crewChoice", crewChoice.save());
        }
        if (!picked.isEmpty()) {
            ListTag by = new ListTag();
            picked.forEach(wright -> by.add(Nbt.createUUID(wright)));
            tag.put("picked", by);
        }
        tag.putBoolean("awaitDrones", awaitDrones);
        tag.putInt("crewQuota", crewQuota);
        tag.putInt("crewLimit", crewLimit);
        tag.putBoolean("crewFixed", crewFixed);
        tag.putBoolean("queued", queued);
        tag.putBoolean("deferSupplies", deferSupplies);
        tag.putBoolean("finished", finished);
        tag.putBoolean("stopped", stopped);
        tag.putBoolean("undone", undone);
        tag.putBoolean("undoing", undoing);
        if (crewSource != 0) {
            tag.putInt("crewSource", crewSource);
        }
        if (crewSourcePort != null && !crewSourcePort.equals(BlockPos.ZERO)) {
            tag.put("crewSourcePort", Nbt.writeBlockPos(crewSourcePort));
        }
        tag.putInt("historyOrder", historyOrder);
        tag.putInt("undoTotal", undoTotal);
        tag.putInt("returned", returned);
        if (!settledGhosts.isEmpty()) {
            long[] packed = new long[settledGhosts.size()];
            int i = 0;
            for (long key : settledGhosts) {
                packed[i++] = key;
            }
            tag.putLongArray("settledGhosts", packed);
        }
        if (clipX != Integer.MAX_VALUE) {
            tag.putInt("clipX", clipX);
            tag.putInt("clipY", clipY);
            tag.putInt("clipZ", clipZ);
        }
        ListTag list = new ListTag();
        for (Schematic.Entry entry : partial) {
            list.add(entry.save());
        }
        tag.put("partial", list);
        return tag;
    }

    public static BuildJob load(CompoundTag tag, HolderGetter<Block> blocks, HolderLookup.Provider registries) {
        ResourceLocation dimensionId = ResourceLocation.parse(Nbt.getString(tag, "dimension"));
        ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, dimensionId);
        BuildJob job = new BuildJob(
                Nbt.getUUID(tag, "id"),
                Nbt.getUUID(tag, "owner"),
                Nbt.getUUID(tag, "controller"),
                Kind.valueOf(Nbt.getString(tag, "kind")),
                dimension,
                Nbt.readBlockPos(tag, "min").orElse(BlockPos.ZERO),
                Nbt.readBlockPos(tag, "max").orElse(BlockPos.ZERO),
                Nbt.getInt(tag, "total"));
        job.phase = Phase.valueOf(Nbt.getString(tag, "phase"));
        job.cursor = Nbt.getInt(tag, "cursor");
        job.placed = Nbt.getInt(tag, "placed");
        // A job saved before credits existed owes nothing for the blocks it has already placed.
        job.creditMark = tag.contains("creditMark") ? Math.max(0, Nbt.getInt(tag, "creditMark")) : job.placed;
        job.operations = Math.max(0, Nbt.getInt(tag, "operations"));
        if (tag.contains("settledGhosts")) {
            for (long key : Nbt.getLongArray(tag, "settledGhosts")) {
                job.settledGhosts.add(key);
            }
        }
        job.skipped = Nbt.getInt(tag, "skipped");
        job.skippedSpecial = Nbt.getInt(tag, "skippedSpecial");
        job.left = Nbt.getInt(tag, "left");
        job.leftOut = Nbt.getInt(tag, "leftOut");
        if (Nbt.hasUUID(tag, "schematic")) {
            job.schematicId = Nbt.getUUID(tag, "schematic");
        }
        if (Nbt.hasUUID(tag, "result")) {
            job.resultSchematicId = Nbt.getUUID(tag, "result");
        }
        if (Nbt.hasUUID(tag, "drone")) {
            job.droneId = Nbt.getUUID(tag, "drone");
        }
        if (tag.contains("dronePos")) {
            job.lastDronePos = Nbt.readBlockPos(tag, "dronePos").orElse(null);
        }
        if (tag.contains("hands")) {
            job.spanX = Math.max(1, Nbt.getInt(tag, "spanX"));
            job.spanY = Math.max(1, Nbt.getInt(tag, "spanY"));
            job.spanZ = Math.max(1, Nbt.getInt(tag, "spanZ"));
            ListTag crew = Nbt.getList(tag, "hands", Tag.TAG_COMPOUND);
            for (int i = 0; i < crew.size(); i++) {
                CompoundTag handTag = Nbt.getCompound(crew, i);
                Hand hand = new Hand();
                hand.lane = Nbt.getInt(handTag, "lane");
                hand.lanes = Nbt.getInt(handTag, "lanes");
                hand.loadParts(handTag);
                hand.placeCredit = Nbt.getInt(handTag, "placeCredit");
                hand.cursor = Nbt.getInt(handTag, "cursor");
                hand.shareFrom = handTag.contains("shareFrom") ? Nbt.getInt(handTag, "shareFrom") : -1;
                hand.shareTo = handTag.contains("shareTo") ? Nbt.getInt(handTag, "shareTo") : -1;
                hand.shareRemain = Math.max(0, Nbt.getInt(handTag, "shareRemain"));
                hand.rescan = Nbt.getBoolean(handTag, "rescan");
                hand.idle = Nbt.getBoolean(handTag, "idle");
                ListTag slices = Nbt.getList(handTag, "slices", Tag.TAG_COMPOUND);
                for (int sliceIndex = 0; sliceIndex < slices.size(); sliceIndex++) {
                    CompoundTag sliceTag = Nbt.getCompound(slices, sliceIndex);
                    Slice slice = new Slice();
                    slice.x0 = Nbt.getInt(sliceTag, "x0");
                    slice.y0 = Nbt.getInt(sliceTag, "y0");
                    slice.z0 = Nbt.getInt(sliceTag, "z0");
                    slice.x1 = Nbt.getInt(sliceTag, "x1");
                    slice.y1 = Nbt.getInt(sliceTag, "y1");
                    slice.z1 = Nbt.getInt(sliceTag, "z1");
                    slice.cursor = Nbt.getInt(sliceTag, "cursor");
                    hand.slices.add(slice);
                }
                if (Nbt.hasUUID(handTag, "entity")) {
                    hand.entityId = Nbt.getUUID(handTag, "entity");
                }
                if (handTag.contains("pos")) {
                    hand.lastPos = Nbt.readBlockPos(handTag, "pos").orElse(null);
                }
                if (handTag.contains("home")) {
                    hand.homePort = Nbt.readBlockPos(handTag, "home").orElse(null);
                }
                hand.stranded = Nbt.getBoolean(handTag, "stranded");
                hand.sheltering = Nbt.getBoolean(handTag, "sheltering");
                hand.wrightName = Nbt.getString(handTag, "wrightName");
                hand.wrightExtra = com.wrights.drone.Swarm.readExtra(handTag, "wrightExtra", registries);
                job.hands.add(hand);
            }
        }
        if (tag.contains("crewUnits")) {
            ListTag units = Nbt.getList(tag, "crewUnits", Tag.TAG_COMPOUND);
            for (int i = 0; i < units.size(); i++) {
                CompoundTag unitTag = Nbt.getCompound(units, i);
                if (Nbt.hasUUID(unitTag, "id")) {
                    job.crewUnits.add(Nbt.getUUID(unitTag, "id"));
                }
            }
        }
        if (tag.contains("blueprintName")) {
            job.blueprintName = Nbt.getString(tag, "blueprintName");
        }
        job.mining = Nbt.getBoolean(tag, "mining");
        job.mineAny = Nbt.getBoolean(tag, "mineAny");
        job.mineVoid = Nbt.getBoolean(tag, "mineVoid");
        job.digMode = com.wrights.dig.DigMode.byId(Nbt.getString(tag, "digMode"));
        job.tooHard = Nbt.getInt(tag, "tooHard");
        // One from before this was kept: what a Scout could not take was most often obsidian.
        job.hardNeeds = tag.contains("hardNeeds") ? Nbt.getInt(tag, "hardNeeds") : com.wrights.drone.WrightTier.VECTOR;
        job.waitsForBetter = Nbt.getBoolean(tag, "waitsForBetter");
        job.wholeId = Nbt.hasUUID(tag, "whole") ? Nbt.getUUID(tag, "whole") : null;
        job.wholeFirst = Math.max(0, Nbt.getInt(tag, "wholeFirst"));
        job.mineFirst = Math.max(0, Nbt.getInt(tag, "mineFirst"));
        job.harvestCrew = Math.max(0, Nbt.getInt(tag, "harvestCrew"));
        job.harvested = Math.max(0, Nbt.getInt(tag, "harvested"));
        job.harvestName = Nbt.getString(tag, "harvestName");
        job.harvestCorners = Nbt.getBoolean(tag, "harvestCorners");
        for (Tag area : Nbt.getList(tag, "harvestAreas", Tag.TAG_INT_ARRAY)) {
            int[] box = ((net.minecraft.nbt.IntArrayTag) area).getAsIntArray();
            if (box.length == 6) {
                job.harvestAreas.add(box);
            }
        }
        if (registries != null) {
            job.harvestHeld.addAll(com.wrights.schematic.HeldBack.load(Nbt.getList(tag, "harvestHeld", Tag.TAG_COMPOUND), registries));
        }
        for (Tag each : registries == null ? new net.minecraft.nbt.ListTag() : Nbt.getList(tag, "portHeld", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) each;
            Nbt.readBlockPos(entry, "port").ifPresentOrElse(
                    port -> com.wrights.schematic.HeldBack.load(Nbt.getList(entry, "items", Tag.TAG_COMPOUND), registries).forEach(stack -> job.hold(port, stack)),
                    () -> job.harvestHeld.addAll(com.wrights.schematic.HeldBack.load(Nbt.getList(entry, "items", Tag.TAG_COMPOUND), registries)));
        }
        if (registries != null && tag.contains("mineTool")) {
            job.mineTool = Stacks.parseOptional(registries, Nbt.getCompound(tag, "mineTool"));
        }
        if (job.kind == Kind.SHAPE || tag.contains("shapeKind")) {
            job.shapeKind = Nbt.getInt(tag, "shapeKind");
            job.shapeSize = Math.max(1, Nbt.getInt(tag, "shapeSize"));
            job.shapeHeight = Math.max(1, Nbt.getInt(tag, "shapeHeight"));
            job.shapeThickness = Math.max(1, tag.contains("shapeThickness") ? Nbt.getInt(tag, "shapeThickness") : 1);
            job.shapeAxis = Nbt.getInt(tag, "shapeAxis");
            job.shapeYaw = Nbt.getInt(tag, "shapeYaw");
            job.shapePivot = Nbt.getInt(tag, "shapePivot");
            job.shapeHollow = Nbt.getBoolean(tag, "shapeHollow");
            job.shapeCenter = Nbt.readBlockPos(tag, "shapeCenter").orElse(BlockPos.ZERO);
            job.shapeMaterials = Nbt.getString(tag, "shapeMaterials");
            job.exchange = Nbt.getBoolean(tag, "exchange");
            job.exchangeFrom = tag.contains("exchangeFrom") ? Nbt.getString(tag, "exchangeFrom") : "";
            job.exchangeSilk = job.exchange && Nbt.getBoolean(tag, "exchangeSilk");
            job.placeTool = Nbt.getBoolean(tag, "placeTool");
            job.shapeFillMode = Nbt.getInt(tag, "shapeFillMode");
            job.shapeOrderBatch = Math.max(1, tag.contains("shapeOrderBatch") ? Nbt.getInt(tag, "shapeOrderBatch") : 1);
            job.shapeSeed = Nbt.getLong(tag, "shapeSeed");
            job.shapeOrderIndex = Math.max(0, Nbt.getInt(tag, "shapeOrderIndex"));
        }
        job.copyFluids = Nbt.getBoolean(tag, "copyFluids");
        job.copyNbtBlocks = Nbt.getBoolean(tag, "copyNbtBlocks");
        job.copyNbtAll = job.copyNbtBlocks && Nbt.getBoolean(tag, "copyNbtAll");
        if (tag.contains("copyTurns")) {
            job.setCopyTurns(Nbt.getByteArray(tag, "copyTurns"));
        }
        job.copyNbtSettings = job.copyNbtBlocks && !job.copyNbtAll && Nbt.getBoolean(tag, "copyNbtSettings");
        job.placeFluids = !tag.contains("placeFluids") || Nbt.getBoolean(tag, "placeFluids");
        job.voidBlocks = Nbt.getBoolean(tag, "voidBlocks");
        job.voidFluids = Nbt.getBoolean(tag, "voidFluids");
        job.voidNbt = Nbt.getBoolean(tag, "voidNbt");
        job.placeNbtBlocks = !tag.contains("placeNbtBlocks") || Nbt.getBoolean(tag, "placeNbtBlocks");
        job.placeSettings = !tag.contains("placeSettings") || Nbt.getBoolean(tag, "placeSettings");
        job.placeAll = !tag.contains("placeAll") || Nbt.getBoolean(tag, "placeAll");
        if (Nbt.hasUUID(tag, "replace")) {
            job.replaceSchematicId = Nbt.getUUID(tag, "replace");
        }
        job.quickCopy = Nbt.getBoolean(tag, "quickCopy");
        if (tag.contains("supply")) {
            job.supplyPos = Nbt.readBlockPos(tag, "supply").orElse(null);
            if (tag.contains("supplyDim")) {
                job.supplyDimension = Nbt.getString(tag, "supplyDim");
            }
        }
        job.supplyPlayerFirst = !tag.contains("supplyPlayerFirst") || Nbt.getBoolean(tag, "supplyPlayerFirst");
        if (tag.contains("supplyOrder")) {
            job.setSupplyOrder(Nbt.getString(tag, "supplyOrder"));
        } else if (!job.supplyPlayerFirst) {
            // Legacy chest-first jobs: bound chest before player slots, then digital.
            job.setSupplyOrder(com.wrights.blueprint.ShapeSupply.CHEST_FIRST_ORDER);
        }
        if (tag.contains("anchor")) {
            job.anchor = Nbt.readBlockPos(tag, "anchor").orElse(null);
        }
        if (tag.contains("clipX")) {
            job.clipX = Nbt.getInt(tag, "clipX");
            job.clipY = Nbt.getInt(tag, "clipY");
            job.clipZ = Nbt.getInt(tag, "clipZ");
        }
        job.workedTicks = Nbt.getInt(tag, "workedTicks");
        job.paused = Nbt.getBoolean(tag, "paused");
        job.hold = Nbt.getInt(tag, "hold");
        int waitKind = Nbt.getInt(tag, "waitKind");
        if (waitKind >= WAIT_NONE && waitKind <= WAIT_LAST) {
            job.waitKind = waitKind;
        }
        if (tag.contains("holdPort")) {
            job.holdPort = Nbt.readBlockPos(tag, "holdPort").orElse(null);
        }
        job.awaitDrones = Nbt.getBoolean(tag, "awaitDrones");
        job.crewQuota = Math.max(0, Nbt.getInt(tag, "crewQuota"));
        job.crewLimit = Math.max(0, Nbt.getInt(tag, "crewLimit"));
        job.crewFixed = Nbt.getBoolean(tag, "crewFixed");
        job.queued = Nbt.getBoolean(tag, "queued");
        job.deferSupplies = Nbt.getBoolean(tag, "deferSupplies");
        job.finished = Nbt.getBoolean(tag, "finished");
        job.stopped = Nbt.getBoolean(tag, "stopped");
        job.undone = Nbt.getBoolean(tag, "undone");
        job.undoing = Nbt.getBoolean(tag, "undoing");
        // Before, the game paused a job that lost its wrights. One the player took the last wright from has no quota.
        if (job.paused && !job.finished && (job.hold == HOLD_PORT_RANGE || job.hold == HOLD_NO_WRIGHTS && job.crewQuota > 0)) {
            job.paused = false;
            job.queued = !job.undoing;
            job.hold = HOLD_NONE;
            job.crewQuota = Math.max(1, job.crewQuota);
        }
        job.crewChoice = tag.contains("crewChoice") ? com.wrights.crew.CrewChoice.load(Nbt.getCompound(tag, "crewChoice")) : null;
        Nbt.getList(tag, "picked", net.minecraft.nbt.Tag.TAG_INT_ARRAY).forEach(wright -> job.picked.add(Nbt.loadUUID(wright)));
        if (tag.contains("crewSource")) {
            job.crewSource = Nbt.getInt(tag, "crewSource");
        }
        if (tag.contains("crewSourcePort")) {
            job.crewSourcePort = Nbt.readBlockPos(tag, "crewSourcePort").orElse(null);
        }
        if (job.crewSource == 0) {
            job.refreshCrewSource();
        }
        if (job.finished && !job.undoing) {
            job.releaseArchivedCrew();
        }
        job.historyOrder = Nbt.getInt(tag, "historyOrder");
        job.undoTotal = Nbt.getInt(tag, "undoTotal");
        job.returned = Nbt.getInt(tag, "returned");
        ListTag refundList = Nbt.getList(tag, "refunds", Tag.TAG_COMPOUND);
        for (int i = 0; i < refundList.size(); i++) {
            job.refunds.add(Refund.load(Nbt.getCompound(refundList, i), blocks, Older.version(tag)));
        }
        job.syncSettledFromRefunds();
        if (job.kind == Kind.SHAPE && !job.finished && !job.undoing) {
            if (Nbt.contains(tag, "shapeResolved", Tag.TAG_LONG_ARRAY) || (!job.hasCrew() && !job.awaitingDrones())) {
                job.shapeProgress = ShapeProgress.load(job.total, job.cursor, Nbt.getLongArray(tag, "shapeResolved"));
                job.cursor = job.shapeProgress.count();
            } else if (job.cursor > 0) {
                // Legacy crews saved only a count. Keep known placements and rescan unknown
                // skips/outside cells rather than treating the count as a contiguous prefix.
                job.cursor = 0;
                for (long key : job.settledGhosts) {
                    job.resolveShapeIndex(job.scanIndex(job.min.offset(BlockPos.of(key))));
                }
                job.skipped = Math.max(0, job.cursor - job.placed);
                for (Hand hand : job.hands) {
                    hand.cursor = 0;
                }
            }
        }
        ListTag list = Nbt.getList(tag, "partial", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            job.partial.add(Schematic.Entry.load(Nbt.getCompound(list, i), blocks, Older.version(tag)));
        }
        return job;
    }

    public static final class Slice {
        public int x0;
        public int y0;
        public int z0;
        public int x1;
        public int y1;
        public int z1;
        public int cursor;
        /** Next schematic index to inspect. Not saved; a reload starts again at {@link #cursor}. */
        public int probe;

        public boolean contains(int x, int y, int z) {
            return x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1;
        }
    }

    public static final class Hand {
        /** Nobody's hand, for work that is done at once: what it gives goes to that port. */
        static Hand of(BlockPos port) {
            Hand hand = new Hand();
            hand.homePort = port;
            return hand;
        }

        public int lane;
        public int lanes;
        /** Rotor tier; flight speed. */
        public int rotor;
        /** Fabricator tier; actions/tick and reach for this hand. */
        public int fabricator;
        /** Power Core tier; with the rotor, sets the energy each block costs. */
        public int core;

        // The chassis can outrank every fitted part. Recovery needs the actual tier.
        private int chassis;
        /** The blocks it is digging. Not saved. */
        public final com.wrights.dig.DigCells digs = new com.wrights.dig.DigCells();

        public com.wrights.drone.Loadout parts() {
            return new com.wrights.drone.Loadout(rotor, fabricator, core, chassis);
        }

        /** Only complete units join a crew, so all four rotors are present. */
        public void fit(com.wrights.drone.Loadout parts) {
            rotor = parts.rotor();
            fabricator = parts.fabricator();
            core = parts.core();
            chassis = parts.chassis();
        }

        public void fit(com.wrights.drone.Swarm.Unit unit) {
            fit(unit.parts());
            wrightExtra = unit.extra();
        }

        /** They count until the wright is home again, like its parts. */
        public com.wrights.drone.WrightModules modules() {
            return com.wrights.drone.WrightModules.of(wrightExtra);
        }

        void saveParts(CompoundTag tag) {
            tag.putInt("rotor", rotor);
            tag.putInt("fabricator", fabricator);
            tag.putInt("core", core);
            tag.putInt("chassis", chassis);
        }

        void loadParts(CompoundTag tag) {
            // Absent chassis is the legacy marker. Infer the minimum that fits these parts.
            fit(new com.wrights.drone.Loadout(
                    tag.contains("rotor") ? Nbt.getInt(tag, "rotor") : Nbt.getInt(tag, "speed"),
                    tag.contains("fabricator") ? Nbt.getInt(tag, "fabricator") : Nbt.getInt(tag, "ops"),
                    Nbt.getInt(tag, "core"), Nbt.getInt(tag, "chassis")));
        }

        /** {@code base} Forge Energy for one block, after this wright's rotor draw, fabricator draw and core. */
        public int energyCost(int base) {
            return com.wrights.drone.WrightTier.energyCost(base, rotor, fabricator, core);
        }
        /**
         * Shape/Exchange ownership along the long box axis, in local blocks
         * {@code [shareFrom, shareTo)}. {@code -1} until the crew assigns shares.
         * Finished hands may claim half of the busiest peer's range.
         */
        public int shareFrom = -1;
        public int shareTo = -1;
        /** Rough unresolved cells left in this share; used to pick who to join. */
        public int shareRemain;
        /** Leftover eighths of a block, so a fractional place rate stays exact across ticks. */
        public int placeCredit;
        public int cursor;
        /** Next schematic index to inspect when this hand has no slices. Not saved. */
        public int probe;
        public boolean rescan;
        public boolean idle;
        /** Consecutive ticks with no work while still out on site. Not saved. */
        public int idleTicks;
        /** What the block costs that its port could not pay for, and 0 when it can. It stays at home that long. Not saved. */
        public int charging;
        /** It charges only because something stands above its port. Not saved: worked out again. */
        boolean blocked;
        /** Its port has nowhere to put what it digs, so it stays at home. Not saved. */
        public boolean noRoom;

        /** It stays at home until its port has power or room, and others do its work meanwhile. */
        public boolean staysHome() {
            return charging > 0 || noRoom;
        }

        /** This tick the only work left is a block another wright has to place first. Not saved. */
        public boolean waitingOnOthers;
        /** Home because every block it can reach needs an item its supply does not have. Not saved. */
        public boolean awaitingItems;
        /** Shape/Exchange: which blocks this wright could pay for, as checked on {@link #payTick}. Not saved. */
        public final java.util.Map<net.minecraft.world.level.block.state.BlockState, Boolean> payable = new java.util.HashMap<>();
        public long payTick = Long.MIN_VALUE;
        /**
         * Schematic index this wright is flying to or placing. Not saved.
         * Helpers skip indexes already aimed at so the crew does not pile onto one block.
         */
        public int aim = -1;
        /** The block a wright hangs over until nothing is left to do within its reach. Not saved. */
        public BlockPos digStand;
        /** Which corners of the 3×3×3 round it it does from there, by {@link com.wrights.dig.DigStops#corner}. Not saved. */
        int digCorners;
        /** Blocks it does in one operation, by the research of the job's owner. Worked out each tick, not saved. */
        public int atOnce;
        /** When it can start its next operation. Not saved. */
        public long nextOp;

        /** Ready for its next operation. It flies there meanwhile. */
        boolean rested(long now) {
            return now >= nextOp || nextOp > now + com.wrights.drone.WrightTier.restTicks(fabricator);
        }

        void rest(long now) {
            nextOp = now + com.wrights.drone.WrightTier.restTicks(fabricator);
        }
        /** Hover index that already counted as one build operation. Not saved. */
        public int opStand = Integer.MIN_VALUE;
        public UUID entityId;
        public BlockPos lastPos;
        /** Null = personal wrightport (player back). Set = placed wrightport block. */
        public BlockPos homePort;
        /** The port it leaves from, when it has moved to another one and has not set out yet. Not saved. */
        BlockPos leaves;
        /** When it looks for a better port again while it waits at home, and when it last moved on the way. Not saved. */
        long lookAt;
        long movedAt;
        /** The dock this wright left is gone. Recover it on the way home. */
        public boolean stranded;
        /** That dock did not work with others. Not saved. */
        boolean alone;
        /** Flying to another wrightport because the old dock is gone. Not dropped from the crew yet. */
        public boolean sheltering;
        /** Name to keep when this wright has to leave a dock that is gone. */
        public String wrightName = "";
        /** What its item carried besides its parts and name, to keep for the same reason. */
        public net.minecraft.core.component.DataComponentPatch wrightExtra = net.minecraft.core.component.DataComponentPatch.EMPTY;
        public final List<Slice> slices = new ArrayList<>();
    }

    public record Refund(short x, short y, short z, BlockState state, boolean paid, int[] extras,
            @Nullable BlockState restore, @Nullable Integer data) {
        public static final int[] NO_EXTRAS = new int[0];

        public Refund(short x, short y, short z, BlockState state, boolean paid) {
            this(x, y, z, state, paid, NO_EXTRAS, null, null);
        }

        public Refund {
            extras = extras == null || extras.length == 0 ? NO_EXTRAS : extras.clone();
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putShort("x", x);
            tag.putShort("y", y);
            tag.putShort("z", z);
            tag.putBoolean("paid", paid);
            tag.put("state", NbtUtils.writeBlockState(state));
            if (extras.length > 0) {
                tag.putIntArray("extras", extras);
            }
            if (restore != null && !restore.isAir()) {
                tag.put("restore", NbtUtils.writeBlockState(restore));
            }
            if (data != null) {
                tag.putInt("data", data);
            }
            return tag;
        }

        public static Refund load(CompoundTag tag, HolderGetter<Block> blocks, int version) {
            BlockState state = NbtUtils.readBlockState(blocks, Older.state(Nbt.getCompound(tag, "state"), version));
            int[] extras = tag.contains("extras") ? Nbt.getIntArray(tag, "extras") : NO_EXTRAS;
            BlockState restore = tag.contains("restore")
                    ? NbtUtils.readBlockState(blocks, Older.state(Nbt.getCompound(tag, "restore"), version))
                    : null;
            return new Refund(Nbt.getShort(tag, "x"), Nbt.getShort(tag, "y"), Nbt.getShort(tag, "z"), state, Nbt.getBoolean(tag, "paid"), extras, restore,
                    tag.contains("data") ? Nbt.getInt(tag, "data") : null);
        }
    }
}
