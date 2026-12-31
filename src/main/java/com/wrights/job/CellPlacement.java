package com.wrights.job;

import com.wrights.job.JobManager.PlaceResult;
import com.wrights.job.WorkPicker.Falling;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import com.wrights.WrightsConfig;
import com.wrights.network.BlueprintNetwork;
import com.wrights.drone.WrightTier;
import com.wrights.entity.DroneEntity;
import com.wrights.platform.Levels;
import com.wrights.research.WorkLevels;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.util.BlockCost;
import com.wrights.util.BlockFilters;
import com.wrights.util.KeptBlocks;

/** Places, mines and voids a single cell: gating, item costs, block entity data, hang/fall scrubbing and skip bookkeeping. */
public final class CellPlacement {
    private CellPlacement() {
    }

    /**
     * Blocks this hand does in one operation. Shared for every job kind. Do not clamp to {@code blocksPerTick}.
     */
    static int actionBudget(BuildJob.Hand hand) {
        return hand != null && hand.atOnce > 0 ? hand.atOnce : WrightTier.actions(ShapeJobs.handFabricator(hand), 0);
    }

    /** Looks up how much each wright of the job does at a time. */
    static void fitWork(ServerPlayer owner, BuildJob job) {
        for (BuildJob.Hand hand : job.hands()) {
            hand.atOnce = WorkLevels.atOnce(owner, hand.fabricator);
        }
    }

    static double flyStep(int speed, double distanceSqr) {
        double step = WrightTier.flyClose(speed);
        if (distanceSqr > 64.0D) {
            step *= 2.1D;
        }
        return step;
    }

    static void placeAll(ServerLevel level, ServerPlayer player, SchematicLibrary library, BuildJob job, Schematic schematic) {
        int count = Math.min(job.total(), schematic.blockCount());
        boolean[] done = new boolean[count];
        int guard = count + 1;
        boolean progress = true;
        while (progress && guard-- > 0) {
            progress = false;
            for (int i = 0; i < count; i++) {
                if (done[i]) {
                    continue;
                }
                Schematic.Entry entry = schematic.entry(i);
                if (job.outsideClip(entry) || job.isSettled(entry.x(), entry.y(), entry.z())
                        || job.harvests() && WorkPicker.satisfied(level, job, entry)) {
                    done[i] = true;
                    progress = true;
                    continue;
                }
                BlockPos pos = job.min().offset(entry.x(), entry.y(), entry.z());
                if (!level.isLoaded(pos)) {
                    level.getChunkAt(pos);
                }
                PlaceResult placed = actOne(level, player, job, pos, entry, true, null);
                if (placed == PlaceResult.PAUSE || placed == PlaceResult.FULL) {
                    job.setQueued(job.queued() || placed == PlaceResult.FULL);
                    library.setDirty();
                    return;
                }
                if (placed == PlaceResult.WAIT || placed == PlaceResult.ENERGY) {
                    if (placed == PlaceResult.ENERGY) {
                        job.setWaitKind(BuildJob.WAIT_ENERGY);
                        job.setQueued(true);
                    }
                    continue;
                }
                done[i] = true;
                progress = true;
                // Instant finish has no hover AOE — each successful cell is one operation.
                job.operationOne();
            }
        }
        for (int i = 0; i < count; i++) {
            if (!done[i]) {
                job.skippedOne();
            }
        }
        while (job.cursor() < job.total()) {
            job.advance();
        }
        library.setDirty();
        if (job.cursor() >= job.total()) {
            JobManager.finishPaste(player.level().getServer(), library, player, job);
        }
    }

    static void undoAll(ServerLevel level, MinecraftServer server, SchematicLibrary library, ServerPlayer player, BuildJob job) {
        while (job.hasRefunds()) {
            BuildJob.Refund refund = job.pollRefund();
            BlockPos pos = job.min().offset(refund.x(), refund.y(), refund.z());
            if (!level.isLoaded(pos)) {
                level.getChunkAt(pos);
            }
            if (!level.isLoaded(pos)) {
                job.skippedOne();
                continue;
            }
            if (!JobManager.removeOne(level, player, library, job, null, pos, refund, true)) {
                return;
            }
        }
        JobManager.finishUndo(server, library, player, job);
    }

    static PlaceResult actOne(ServerLevel level, ServerPlayer player, BuildJob job, BlockPos pos, Schematic.Entry entry, boolean quiet, BuildJob.Hand hand) {
        if (job.mining()) {
            return mineOne(level, player, job, pos, entry, hand);
        }
        return placeOne(level, player, job, pos, entry, quiet, hand);
    }

    /** What the drops are decided with: the wright's own, or the player's tool for a job from before wrights had any. */
    private static ItemStack diggingTool(ServerLevel level, BuildJob job, BuildJob.Hand hand) {
        com.wrights.dig.DigMode mode = job.digMode();
        if (mode == null || mode == com.wrights.dig.DigMode.VOID) {
            return job.mineTool();
        }
        return com.wrights.dig.DigTools.of(level.registryAccess(), ShapeJobs.handFabricator(hand), mode, hand == null ? 0 : com.wrights.dig.DigGear.level(hand.modules(), mode));
    }

    /** Whether what that block gives has somewhere to go. If not, the job remembers what it waits for. */
    private static boolean roomFor(ServerLevel level, ServerPlayer player, BuildJob job, BuildJob.Hand hand, BlockPos pos, ItemStack tool, boolean bag) {
        List<ItemStack> drops = DropRoom.gives(level, pos, level.getBlockState(pos), tool == null ? ItemStack.EMPTY : tool);
        return DropRoom.takes(level, player, job, hand == null ? null : hand.homePort, drops, bag);
    }

    /** Breaks one mirrored block and sends its drops to the player who started the job. */
    private static PlaceResult mineOne(ServerLevel level, ServerPlayer player, BuildJob job, BlockPos pos, Schematic.Entry entry, BuildJob.Hand hand) {
        if (level.isOutsideBuildHeight(pos)) {
            job.skippedOne();
            clearPlacedGhost(player, job, entry);
            return PlaceResult.DONE;
        }
        if (!level.isLoaded(pos)) {
            if (WrightsConfig.REQUIRE_CHUNKS_LOADED.getAsBoolean()) {
                return PlaceResult.PAUSE;
            }
            job.skippedOne();
            clearPlacedGhost(player, job, entry);
            return PlaceResult.DONE;
        }
        if (!jobMayWork(player, level, pos)
                || !com.wrights.blueprint.MirrorLaunch.accepts(level, pos, entry.state().getBlock(), job.digsAny())) {
            if (KeptBlocks.fromDigging(level, pos)) {
                job.leftStanding(1);
            }
            job.skippedOne();
            clearPlacedGhost(player, job, entry);
            return PlaceResult.DONE;
        }
        // A standing order is about the stock, so its ore comes in creative too.
        com.wrights.ore.OreOrders.Delivery order = com.wrights.ore.OreOrders.delivery(level, player, job);
        boolean free = creative(player) && order == null;
        if (!job.mineVoid() && free && hand != null && hand.homePort != null
                && !JobSupply.portSupplyReady(level, player, hand.homePort)) {
            return PlaceResult.WAIT;
        }
        ItemStack tool = diggingTool(level, job, hand);
        // Asked before the block is dug: what has nowhere to go stays in the ground.
        if (!job.mineVoid() && !free && !roomFor(level, player, job, hand != null || order == null ? hand : BuildJob.Hand.of(order.port()), pos, tool, order == null)) {
            return PlaceResult.FULL;
        }
        if (!allowBreak(player, level, pos, level.getBlockState(pos))) {
            return skipCell(player, job, entry);
        }
        if (!freePlace(player)) {
            int cost = com.wrights.energy.PortEnergy.costFor(player, job, hand, WrightsConfig.energyCost(job, hand, false, false));
            if (cost > 0 && !com.wrights.energy.PortEnergy.tryPay(level, player, hand, cost)) {
                noteCharging(hand, cost);
                return PlaceResult.ENERGY;
            }
        }
        java.util.List<ItemStack> drops = com.wrights.ore.OreOrbs.dig(level, job, pos,
                () -> com.wrights.blueprint.MirrorLaunch.harvest(player, level, pos, tool, job.mineVoid(), free));
        if (!job.mineVoid() && !free && (order != null || !drops.isEmpty())) {
            if (order != null) {
                order.store(() -> HarvestJobs.store(level, player, job, hand != null ? hand : BuildJob.Hand.of(order.port()), drops));
            } else {
                HarvestJobs.store(level, player, job, hand, drops);
            }
        }
        showCarry(level, job, hand, drops, null);
        workSound(level, job, hand, null, true);
        clearPlacedGhost(player, job, entry);
        job.placedOne();
        return PlaceResult.DONE;
    }

    /**
     * Fold this break’s drops into the wright’s haul, then clear the place/mine preview
     * so the under-wright icon switches to what was actually received (mine / exchange void-off).
     */
    private static void showCarry(
            ServerLevel level,
            BuildJob job,
            BuildJob.Hand hand,
            java.util.List<ItemStack> drops,
            DroneEntity actor) {
        if (drops == null || drops.isEmpty()) {
            return;
        }
        DroneEntity drone = resolveCargoDrone(level, job, hand, actor);
        if (drone == null) {
            return;
        }
        drone.takeHaul(drops);
        if (!drone.carried().isEmpty()) {
            drone.clearCurrentBlock();
        }
    }

    /** The wright that did it is heard at work. Instant jobs have none and stay quiet. */
    static void workSound(ServerLevel level, BuildJob job, BuildJob.Hand hand, DroneEntity actor, boolean digs) {
        java.util.UUID id = hand != null ? hand.entityId : job.droneId();
        Entity wright = actor != null ? actor : id == null ? null : level.getEntity(id);
        if (wright instanceof DroneEntity drone && drone.isAlive()) {
            drone.workSound(digs);
        }
    }

    /** Prefer the wright that just acted, then hand / job flyer, then any job-bound flyer nearby. */
    private static DroneEntity resolveCargoDrone(
            ServerLevel level,
            BuildJob job,
            BuildJob.Hand hand,
            DroneEntity actor) {
        if (actor != null && actor.isAlive()) {
            return actor;
        }
        if (hand != null && hand.entityId != null) {
            Entity existing = level.getEntity(hand.entityId);
            if (existing instanceof DroneEntity drone && drone.isAlive()) {
                return drone;
            }
        }
        if (job.droneId() != null) {
            Entity existing = level.getEntity(job.droneId());
            if (existing instanceof DroneEntity drone && drone.isAlive()) {
                return drone;
            }
        }
        for (BuildJob.Hand other : job.hands()) {
            if (other.entityId == null) {
                continue;
            }
            Entity existing = level.getEntity(other.entityId);
            if (existing instanceof DroneEntity drone && drone.isAlive()) {
                return drone;
            }
        }
        BlockPos at = job.min();
        for (DroneEntity drone : level.getEntitiesOfClass(
                DroneEntity.class,
                new AABB(at).inflate(96.0D),
                entity -> entity.isAlive() && entity.jobId().filter(job.id()::equals).isPresent())) {
            return drone;
        }
        return null;
    }

    /**
     * Under-wright place preview for Shape / Exchange status.
     * Exchange void-off while idle/paused leaves current empty so haul shows after a swap;
     * the fly-to-next path sets the place material again when outbound. Void-on keeps the place icon.
     */
    static ItemStack shapeStatusCargo(BuildJob job, BlockState state, int waitReason) {
        if (state == null) {
            return ItemStack.EMPTY;
        }
        if (job != null && job.exchangeJob() && !job.voidBlocks()
                && (waitReason == DroneEntity.WAIT_NONE || waitReason == DroneEntity.WAIT_PAUSED)) {
            return ItemStack.EMPTY;
        }
        return BlockFilters.icon(state);
    }

    static PlaceResult placeOne(ServerLevel level, ServerPlayer player, BuildJob job, BlockPos pos, Schematic.Entry entry, boolean quiet) {
        return placeOne(level, player, job, pos, entry, quiet, null, null);
    }

    static PlaceResult placeOne(ServerLevel level, ServerPlayer player, BuildJob job, BlockPos pos, Schematic.Entry entry, boolean quiet, BuildJob.Hand hand) {
        return placeOne(level, player, job, pos, entry, quiet, hand, null);
    }

    static PlaceResult placeOne(
            ServerLevel level,
            ServerPlayer player,
            BuildJob job,
            BlockPos pos,
            Schematic.Entry entry,
            boolean quiet,
            BuildJob.Hand hand,
            DroneEntity actor) {
        if (level.isOutsideBuildHeight(pos)) {
            return skipCell(player, job, entry);
        }
        if (!level.isLoaded(pos)) {
            if (WrightsConfig.REQUIRE_CHUNKS_LOADED.getAsBoolean()) {
                return PlaceResult.PAUSE;
            }
            return skipCell(player, job, entry);
        }
        if (!jobMayWork(player, level, pos)) {
            return skipCell(player, job, entry);
        }
        boolean free = freePlace(player);
        // What the items pay for. A copied crop is planted, and a copied cauldron comes empty.
        BlockState state = free ? entry.state() : BlockCost.placed(entry.state());
        boolean plain = !state.equals(entry.state());
        Item payment = BlockFilters.payment(state);
        java.util.List<Item> extras = new java.util.ArrayList<>(BlockCost.more(state));
        if (WorkPicker.willApplyExtras(player, job, entry)) {
            extras.addAll(com.wrights.util.BlockExtras.of(entry));
        }
        BlockState existing = level.getBlockState(pos);
        // The upper half of a plant grows by itself, and one that is growing there already is left alone.
        if (existing.equals(state) || plain && (entry.secondary() || existing.is(state.getBlock()))) {
            // This block was already here. Applying default components or a settings-only
            // tag can empty a player's container even when replacing stored blocks is off.
            clearPlacedGhost(player, job, entry);
            return PlaceResult.DONE;
        }
        if (skippedContent(job, entry)) {
            return skipCell(player, job, entry);
        }
        if (keptStored(level, pos, job, existing, state)) {
            if (job.voidBlocks() || job.exchangeJob()) {
                job.leftStanding(1);
            }
            return skipCell(player, job, entry);
        }
        boolean clearFirst = shouldVoid(job, existing, state);
        if (clearFirst && existing.getDestroySpeed(level, pos) < 0.0F) {
            return skipCell(player, job, entry);
        }
        // Void off: leave the world block alone and never revisit this schematic cell.
        if (!clearFirst && !existing.isAir() && !existing.canBeReplaced()) {
            return skipCell(player, job, entry);
        }
        if (entry.secondary()) {
            BlockState below = level.getBlockState(pos.below());
            if (below.getBlock() != state.getBlock()) {
                if (below.isAir() || below.canBeReplaced()) {
                    return PlaceResult.WAIT;
                }
                return skipCell(player, job, entry);
            }
        } else if (level.isLoaded(pos.below()) && !state.canSurvive(level, pos)) {
            // Wrong floor, or cactus against a neighbor — do not place (and do not retry forever).
            return skipCell(player, job, entry);
        } else if (!free && (payment != null || !extras.isEmpty())) {
            if (!WorkPicker.hasPlaceCosts(player, level, job, hand, entry)) {
                return PlaceResult.WAIT;
            }
        }
        // Hang gravity blocks when nothing solid is under them (worldgen-style), instead of
        // waiting forever or refusing the cell.
        boolean suspendFall = false;
        if (BlockFilters.falls(state)) {
            BlockPos below = pos.below();
            if (level.isOutsideBuildHeight(below) || !level.isLoaded(below)) {
                return PlaceResult.WAIT;
            }
            suspendFall = FallingBlock.isFree(level.getBlockState(below));
        }
        if (clearFirst && job.exchangeJob() && !job.voidBlocks() && hand != null && hand.homePort != null
                && !JobSupply.portSupplyReady(level, player, hand.homePort)) {
            return PlaceResult.WAIT;
        }
        if (clearFirst && job.exchangeJob() && !job.voidBlocks() && !creative(player)
                && !roomFor(level, player, job, hand, pos, job.exchangeSilk() ? JobManager.silkTouchPick(level.getServer()) : ItemStack.EMPTY, true)) {
            return PlaceResult.FULL;
        }
        boolean paid = !entry.secondary() && !free && (payment != null || !extras.isEmpty());
        BlockState after;
        BlockState restore;
        List<ItemStack> drops = List.of();
        try (JobSupply.Payment charge = new JobSupply.Payment()) {
            if (!free) {
                int cost = com.wrights.energy.PortEnergy.costFor(player, job, hand, WrightsConfig.energyCost(job, clearFirst, mirrorPlace(job)));
                if (cost > 0) {
                    if (!com.wrights.energy.PortEnergy.tryPay(level, player, hand, cost)) {
                        noteCharging(hand, cost);
                        return PlaceResult.ENERGY;
                    }
                    charge.reserve(() -> com.wrights.energy.PortEnergy.refund(level, player, hand, cost));
                }
            }
            // Availability can be stale, especially on digital networks. Require a real
            // withdrawal before clearing or replacing anything in the world.
            if (paid && !charge.take(level, player, job, hand, payment, extras)) {
                return PlaceResult.WAIT;
            }
            if (clearFirst && !allowBreak(player, level, pos, existing)) {
                return skipCell(player, job, entry);
            }
            // Capture before a clear, including block entity data. Keep the drops pending
            // until placement succeeds so a cancelled swap cannot both restore and pay out.
            BlockSnapshot snapshot = BlockSnapshot.create(level.dimension(), level, pos);
            // What the new block can't carry goes back after the block, and the nearest first.
            List<BlockPos> loose = clearFirst ? KeptBlocks.attachedTo(level, pos, state) : List.of();
            for (BlockPos each : loose.reversed()) {
                BlockSnapshot hung = BlockSnapshot.create(level.dimension(), level, each);
                charge.reserve(() -> restoreSnapshot(level, hung));
            }
            charge.reserve(() -> restoreSnapshot(level, snapshot));
            restore = job.exchangeJob() && clearFirst ? existing : null;
            boolean gives = clearFirst && job.exchangeJob() && !job.voidBlocks();
            boolean claims = gives ? !creative(player) : !loose.isEmpty();
            BlockEntity stood = clearFirst ? level.getBlockEntity(pos) : null;
            ItemStack tool = gives && job.exchangeSilk() ? JobManager.silkTouchPick(level.getServer()) : ItemStack.EMPTY;
            java.util.Set<java.util.UUID> lying = gives || claims ? com.wrights.blueprint.MirrorLaunch.nearbyItems(level, pos) : java.util.Set.of();
            List<ItemStack> signs = List.of();
            if (clearFirst) {
                if (gives || claims) {
                    charge.reserve(() -> com.wrights.blueprint.MirrorLaunch.claimDrops(level, pos, lying));
                }
                signs = com.wrights.blueprint.MirrorLaunch.takeSigns(player, level, pos, state, sign -> true, tool, !gives);
                if (!gives || existing.is(state.getBlock())) {
                    // The same kind of block would keep what is saved in the old one.
                    KeptBlocks.forget(level, pos);
                }
                if (suspendFall && !loose.isEmpty()) {
                    // A hung block tells nothing to those beside it.
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | (gives ? 0 : Block.UPDATE_SUPPRESS_DROPS));
                }
            }
            // Straight over the old block, so that what hangs on it stays where the new one can carry it.
            writePlaced(level, pos, state, suspendFall, clearFirst && !gives);
            after = level.getBlockState(pos);
            if (after.getBlock() != state.getBlock()) {
                return skipCell(player, job, entry);
            }
            BlockEvent.EntityPlaceEvent event = new BlockEvent.EntityPlaceEvent(snapshot, existing, player);
            NeoForge.EVENT_BUS.post(event);
            if (event.isCanceled()) {
                return skipCell(player, job, entry);
            }
            if (suspendFall) {
                job.noteHungFall(pos.immutable());
            }
            // The old block gives its items and experience only now that nobody refuses the new one.
            if (gives) {
                level.levelEvent(2001, pos, Block.getId(existing));
                level.gameEvent(GameEvent.BLOCK_DESTROY, pos, GameEvent.Context.of(player, existing));
                if (!creative(player)) {
                    Block.dropResources(existing, level, pos, stood, player, tool);
                }
            }
            if (claims) {
                List<ItemStack> claimed = com.wrights.blueprint.MirrorLaunch.claimDrops(level, pos, lying);
                if (gives) {
                    claimed.addAll(signs);
                    drops = claimed;
                }
            }
            charge.commit();
        }
        if (restore != null && !job.voidBlocks()) {
            if (!drops.isEmpty() && !creative(player)) {
                JobSupply.giveReturns(level, player, job, hand, drops);
            }
            if (drops.isEmpty()) {
                ItemStack visual = BlockFilters.icon(restore);
                if (!visual.isEmpty()) {
                    drops = List.of(visual);
                }
            }
            showCarry(level, job, hand, drops, actor);
        }
        int[] extraIds = paid && !extras.isEmpty()
                ? extras.stream().mapToInt(Item::getId).toArray() : BuildJob.Refund.NO_EXTRAS;
        boolean first = !job.isSettled(entry.x(), entry.y(), entry.z());
        applyEntryNbt(level, player, job, pos, entry);
        job.recordPlaced(entry.x(), entry.y(), entry.z(), after, paid, extraIds, restore, KeptBlocks.data(level, pos));
        clearPlacedGhost(player, job, entry);
        if (!quiet) {
            level.gameEvent(player, GameEvent.BLOCK_PLACE, pos);
            level.playSound(null, pos, state.getSoundType(level, pos, player).getPlaceSound(), SoundSource.BLOCKS, 1.0F, 1.0F);
            workSound(level, job, hand, actor, false);
            level.levelEvent(2001, pos, Block.getId(state));
        }
        if (first) {
            job.placedOne();
            com.wrights.research.ResearchLedger.get(level.getServer()).placed(job.owner(), 1, hand == null ? 0 : hand.parts().lowest());
        }
        return PlaceResult.DONE;
    }

    /**
     * Writes a block into the world. Gravity blocks with nothing under them are hung like
     * worldgen: {@link FallingBlock#onPlace} is skipped (NeoForge snapshot capture), clients
     * are notified without neighbour updates, and any fall ticks from later neighbour places
     * during this paste are scrubbed so the sand stays until something updates it after the job.
     */
    private static void writePlaced(ServerLevel level, BlockPos pos, BlockState state, boolean suspendFall, boolean dropsNothing) {
        JobSaves.changed(level, pos);
        if (!suspendFall) {
            level.setBlock(pos, state, Block.UPDATE_ALL | (dropsNothing ? Block.UPDATE_SUPPRESS_DROPS : 0));
            // A normal place can schedule fall ticks on already-hung sand beside it — drop those.
            scrubHangAround(level, pos);
            return;
        }
        hangWrite(level, pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /**
     * Undo write: air or restore without neighbour shape updates that would knock down hung
     * sand/gravel left from the paste. Restored gravity blocks use the same hang path as place.
     */
    static void writeUndo(ServerLevel level, BuildJob job, BlockPos pos, BlockState putBack) {
        JobSaves.changed(level, pos);
        boolean suspendFall = false;
        if (BlockFilters.falls(putBack)) {
            BlockPos below = pos.below();
            if (!level.isOutsideBuildHeight(below) && level.isLoaded(below)) {
                suspendFall = FallingBlock.isFree(level.getBlockState(below));
            }
        }
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
        if (suspendFall) {
            hangWrite(level, pos, putBack, flags);
            if (job != null) {
                job.noteHungFall(pos.immutable());
            }
            return;
        }
        // KNOWN_SHAPE: clearing a cell must not schedule falls on hung neighbours.
        level.setBlock(pos, putBack, flags);
        if (job != null) {
            job.clearHungFall(pos);
        }
        scrubHangAround(level, pos);
    }

    /** Snapshot-capture setBlock so {@link FallingBlock#onPlace} does not schedule a fall. */
    private static void hangWrite(ServerLevel level, BlockPos pos, BlockState state, int flags) {
        BlockState old = level.getBlockState(pos);
        boolean capturing = level.captureBlockSnapshots;
        int priorSnapshots = level.capturedBlockSnapshots.size();
        level.captureBlockSnapshots = true;
        try {
            level.setBlock(pos, state, flags);
        } finally {
            level.captureBlockSnapshots = capturing;
            if (level.capturedBlockSnapshots.size() > priorSnapshots) {
                level.capturedBlockSnapshots.remove(priorSnapshots);
            }
        }
        // Capture skips markAndNotify — push the new block to clients ourselves.
        level.sendBlockUpdated(pos, old, state, Block.UPDATE_CLIENTS);
        cancelHangAt(level, pos);
        scrubHangAround(level, pos);
    }

    static void scrubHangAround(ServerLevel level, BlockPos center) {
        cancelHangAt(level, center);
        for (Direction direction : Direction.values()) {
            cancelHangAt(level, center.relative(direction));
        }
    }

    static void scrubHangRegion(ServerLevel level, BuildJob job) {
        for (long packed : job.hungFalls()) {
            cancelHangAt(level, BlockPos.of(packed));
        }
    }

    private static void cancelHangAt(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        Block block = state.getBlock();
        if (!(block instanceof FallingBlock)) {
            return;
        }
        BlockPos below = pos.below();
        if (level.isOutsideBuildHeight(below) || !level.isLoaded(below) || !FallingBlock.isFree(level.getBlockState(below))) {
            return;
        }
        cancelFallTick(level, pos, block);
    }

    @SuppressWarnings("unchecked")
    private static void cancelFallTick(ServerLevel level, BlockPos pos, Block block) {
        if (!(level.getChunkAt(pos).getBlockTicks() instanceof LevelChunkTicks<?> ticks)) {
            return;
        }
        ((LevelChunkTicks<Block>) ticks).removeIf(tick -> tick.pos().equals(pos) && tick.type() == block);
    }

    /**
     * Permanent skip for this job (occupied without void, can't survive, etc.).
     * Soft waits (need floor first) use {@link Falling#WAIT} and do not call this.
     */
    private static PlaceResult skipCell(ServerPlayer player, BuildJob job, Schematic.Entry entry) {
        boolean first = !job.isSettled(entry.x(), entry.y(), entry.z());
        clearPlacedGhost(player, job, entry);
        if (first) {
            job.skippedOne();
        }
        return PlaceResult.DONE;
    }

    /** Permanent give-up from falling/ground rules. Count once; never retry this cell. */
    static void giveUpCell(BuildJob job, Schematic.Entry entry, int index) {
        if (job.retire(index)) {
            job.skippedOne();
            if (job.keepsBlocks()) {
                job.tooHardOne(com.wrights.dig.DigSpeed.needs(entry.state()));
            }
        }
        job.settleGhost(entry.x(), entry.y(), entry.z());
    }

    /** The cell is filled, so the preview ghost for it is finished. */
    private static void clearPlacedGhost(ServerPlayer player, BuildJob job, Schematic.Entry entry) {
        job.settleGhost(entry.x(), entry.y(), entry.z());
        // Per-block packets on a 20k+ job flood the client; the throttled hologram refresh covers those.
        if (job.total() > 8000) {
            return;
        }
        com.wrights.network.BlueprintNetwork.dropJobGhost(player, job.id(), entry.x(), entry.y(), entry.z());
    }

    static boolean skippedContent(BuildJob job, Schematic.Entry entry) {
        net.minecraft.world.level.block.state.BlockState state = entry.state();
        if (!job.placeFluids() && BlockFilters.isFluid(state)) {
            return true;
        }
        return !job.placeNbtBlocks() && state.hasBlockEntity() || KeptBlocks.special(state);
    }

    /**
     * A placed machine starts like a hand-placed one. Copied settings are applied on top.
     * A full copy replaces that, and only a creative player may place one.
     */
    private static void applyEntryNbt(ServerLevel level, ServerPlayer player, BuildJob job, BlockPos pos, Schematic.Entry entry) {
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) {
            return;
        }
        Item item = be.getBlockState().getBlock().asItem();
        if (item != Items.AIR) {
            try {
                be.applyComponentsFromItemStack(new ItemStack(item));
            } catch (RuntimeException ignored) {
                // A mod item with a broken default component must not abort the place.
            }
        }
        if (entry.nbt() == null) {
            return;
        }
        net.minecraft.nbt.CompoundTag data = entry.nbt();
        boolean full = job.placeAll() && entry.nbtFull() && WrightsConfig.copyAll() && creative(player);
        if (!full) {
            if (!job.placeSettings() || !WrightsConfig.copySettings() || !WrightsConfig.settingsAllowed(be.getBlockState().getBlock())) {
                return;
            }
            data = com.wrights.util.BlockEntityNbt.settings(data);
            if (data == null) {
                return;
            }
            if (!freePlace(player)) {
                com.wrights.compat.create.CopycatExtras.notePaid(be.getBlockState(), data);
            }
        }
        try {
            Levels.load(be, data, level.registryAccess());
            be.setChanged();
        } catch (RuntimeException ignored) {
            // Bad or version-mismatched settings NBT must not break the place.
        }
    }

    /** In Creative, or a spectator who came from there. */
    static boolean creative(ServerPlayer player) {
        return com.wrights.util.EarlierMode.creative(player);
    }

    /**
     * A special block always stays. A chest or machine stays unless replacing those is on and it holds nothing. So does
     * a block that is to be swapped for one that can't carry the named banner on it, or the sand under one. Signs never keep it.
     */
    static boolean keptStored(ServerLevel level, BlockPos pos, BuildJob job, BlockState existing, BlockState target) {
        if (existing.equals(target)) {
            return false;
        }
        return KeptBlocks.special(existing) || KeptBlocks.stores(existing) && (!job.voidNbt() || KeptBlocks.holdsData(level, pos, existing))
                || shouldVoid(job, existing, target) && KeptBlocks.holdsUp(level, pos, target, target, there -> false);
    }

    /** Remove a solid block or a fluid that does not match, when that void option is on. */
    static boolean shouldVoid(BuildJob job, BlockState existing, BlockState target) {
        if (existing.isAir() || existing.equals(target) || existing.canBeReplaced()) {
            return false;
        }
        if (KeptBlocks.stores(existing) && !job.voidNbt()) {
            return false;
        }
        if (BlockFilters.isFluid(existing)) {
            return job.voidFluids();
        }
        // Exchange always clears matching solids; Void only controls whether drops return.
        if (job.exchangeJob()) {
            return true;
        }
        return job.voidBlocks();
    }

    public static boolean allowBreak(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
        var event = new BlockEvent.BreakEvent(level, pos, state, player);
        NeoForge.EVENT_BUS.post(event);
        return !event.isCanceled() && level.getBlockState(pos).equals(state);
    }

    private static void restoreSnapshot(ServerLevel level, BlockSnapshot snapshot) {
        boolean restoring = level.restoringBlockSnapshots;
        level.restoringBlockSnapshots = true;
        try {
            snapshot.restore(Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        } finally {
            level.restoringBlockSnapshots = restoring;
        }
    }

    public static boolean canBuild(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (player.isSpectator()) {
            return false;
        }
        if (!level.mayInteract(player, pos)) {
            return false;
        }
        return !player.blockActionRestricted(level, pos, player.gameMode.getGameModeForPlayer());
    }

    /**
     * Whether a job of this player's may work here. An owner who went into Spectator after the start counts as in the game mode
     * they came from. A spectator starts no job of their own: their messages are refused.
     */
    static boolean jobMayWork(ServerPlayer player, ServerLevel level, BlockPos pos) {
        return level.mayInteract(player, pos) && !player.blockActionRestricted(level, pos, com.wrights.util.EarlierMode.of(player));
    }

    private static void noteCharging(BuildJob.Hand hand, int cost) {
        if (hand != null) {
            hand.charging = cost;
        }
    }

    /** False when the owner can change no block of the job. In Adventure a tool in the hand can be made to break some of them. */
    static boolean ownerMayWork(ServerPlayer player, BuildJob job) {
        return !com.wrights.util.EarlierMode.of(player).isBlockPlacingRestricted() || player.mayBuild()
                || job.mining() && !job.undoing() && player.getMainHandItem().has(net.minecraft.core.component.DataComponents.CAN_BREAK);
    }

    static boolean mirrorPlace(BuildJob job) {
        return job != null && !job.mining() && !job.exchangeJob()
                && com.wrights.blueprint.Mirror.marksBlocks(job.blueprintName());
    }

    /** Creative mode or a carried Creative Controller: no Forge Energy and no items are spent. Also for a spectator who came from there. */
    static boolean freePlace(ServerPlayer player) {
        return com.wrights.item.FreeWork.of(player);
    }
}
