package com.wrights.blueprint;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import com.wrights.WrightsConfig;
import com.wrights.item.ControllerItem;
import com.wrights.job.JobManager;
import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.util.BlockEntityNbt;
import com.wrights.util.BlockFilters;
import com.wrights.util.KeptBlocks;
import com.wrights.util.Messages;

/** Starts one wright job for each reflected copy. */
public final class MirrorLaunch {
    public record Result(int started, boolean nowhere) {
    }

    private record Stamp(long tick, BlockPos pos) {
    }

    /** One click can reach the server twice, once for each hand. The second place stacks a slab. */
    private static final Map<UUID, Stamp> LAST_PLACE = new ConcurrentHashMap<>();

    private MirrorLaunch() {
    }

    /** Forgets the last-place stamps when the server stops. */
    public static void reset() {
        LAST_PLACE.clear();
    }

    /** Places the block in the other hand, then asks wrights to build the reflected copies. */
    public static void placeHeld(ServerPlayer player, BlueprintPayloads.MirrorPlace payload) {
        if (!ControllerItem.isHeld(player) || payload == null || WrightsConfig.refuse(player, WrightsConfig.allowMirrorBlocks())
                || Research.refuse(player, ResearchNode.MIRROR)) {
            return;
        }
        InteractionHand hand = blockHand(player);
        if (hand == null) {
            Messages.actionBar(player, "message.wrights.mirror_need_block");
            return;
        }
        Direction face = Direction.from3DDataValue(Mth.clamp(payload.face(), 0, 5));
        BlockPos clicked = payload.pos();
        Vec3 at = new Vec3(payload.x(), payload.y(), payload.z());
        if (player.distanceToSqr(at) > range()) {
            Messages.actionBar(player, "message.wrights.place_out_of_range");
            return;
        }
        ServerLevel level = Players.level(player);
        BlockPos side = clicked.relative(face);
        BlockState beforeClick = level.getBlockState(clicked);
        BlockState beforeSide = level.getBlockState(side);
        ItemStack stack = player.getItemInHand(hand);
        UseOnContext context = new UseOnContext(player, hand, new BlockHitResult(at, face, clicked, false));
        BlockPlaceContext planned = new BlockPlaceContext(context);
        if (!planned.canPlace()) {
            return;
        }
        // The block you place follows vanilla (grass, snow and slabs are fine). Replace only steers the copies.
        BlockPos target = planned.getClickedPos();
        boolean replace = payload.replace() && WrightsConfig.allowMirrorReplace();
        if (placedAlready(player, level.getGameTime(), target)) {
            return;
        }
        InteractionResult result = stack.useOn(context);
        if (!result.consumesAction()) {
            return;
        }
        player.swing(hand, true);
        BlockPos placed = null;
        if (!level.getBlockState(clicked).equals(beforeClick)) {
            placed = clicked.immutable();
        } else if (!level.getBlockState(side).equals(beforeSide)) {
            placed = side.immutable();
        }
        if (placed == null || !payload.mirror() || !payload.enabled() || payload.anchor() == null) {
            if (placed != null && payload.enabled() && !payload.mirror()) {
                Messages.actionBar(player, "message.wrights.mirror_need_anchor");
            }
            return;
        }
        if (player.distanceToSqr(payload.anchor().getX() + 0.5D, payload.anchor().getY() + 0.5D, payload.anchor().getZ() + 0.5D) > range()) {
            Messages.actionBar(player, "message.wrights.mirror_far");
            return;
        }
        BlockState state = level.getBlockState(placed);
        boolean copyNbt = payload.copyNbt();
        boolean settings = copyNbt && payload.copySettings() && WrightsConfig.copySettings();
        boolean all = copyNbt && payload.copyAll() && WrightsConfig.copyAll() && player.getAbilities().instabuild && !player.isSpectator();
        if (all) {
            settings = false;
        }
        if (!BlockFilters.canCopy(level, placed, state, false, copyNbt)) {
            if (state.hasBlockEntity()) {
                Messages.actionBar(player, "message.wrights.mirror_skip_nbt");
            }
            return;
        }
        CompoundTag nbt = null;
        boolean full = false;
        if (state.hasBlockEntity() && (settings || all)) {
            BlockEntity entity = level.getBlockEntity(placed);
            if (entity != null) {
                CompoundTag raw = entity.saveWithoutMetadata(level.registryAccess());
                if (all) {
                    nbt = raw.isEmpty() ? null : raw;
                    full = nbt != null;
                } else if (WrightsConfig.settingsAllowed(state.getBlock())) {
                    nbt = BlockEntityNbt.settings(raw);
                }
            }
        }
        Schematic.Entry entry = new Schematic.Entry((short) 0, (short) 0, (short) 0, state, BlockFilters.isSecondary(state), nbt, full);
        Schematic source = new Schematic(UUID.randomUUID(), blockMirrorName(state), 1, 1, 1, List.of(entry), placed, placed, "", 0, 0, 0, true);
        Direction plane = Direction.from3DDataValue(Mth.clamp(payload.anchorFace(), 0, 5));
        int pattern = WrightsConfig.allowedPattern(payload.pattern());
        int axes = WrightsConfig.allowedAxes(payload.axes());
        if (Mirror.copyCount(pattern, axes) <= 1) {
            // One copy is only the block you placed.
            return;
        }
        List<Mirror.Placed> copies = Mirror.place(source, placed, 1, 1, 1, payload.anchor(), plane, pattern, payload.shapes(), axes);
        if (copies.isEmpty()) {
            Messages.actionBar(player, "message.wrights.mirror_same");
            return;
        }
        List<Mirror.Placed> ready = new java.util.ArrayList<>();
        for (Mirror.Placed copy : copies) {
            BlockPos min = copy.origin();
            Schematic schematic = copy.schematic();
            BlockPos far = min.offset(schematic.sizeX() - 1, schematic.sizeY() - 1, schematic.sizeZ() - 1);
            if (!BoxEdits.inWorld(min) || !BoxEdits.inWorld(far)) {
                continue;
            }
            if (!replace && (!level.isLoaded(min) || !level.getBlockState(min).isAir())) {
                continue;
            }
            ready.add(copy);
        }
        String order = payload.supplyOrder() == null || payload.supplyOrder().isBlank()
                ? ShapeSupply.DEFAULT_ORDER
                : ShapeSupply.encode(ShapeSupply.parse(payload.supplyOrder()));
        int started = startUnited(player, ready, 0, false, replace, replace, replace, order, payload.queue(), false, copyNbt, settings, all);
        if (started > 0) {
            Messages.actionBar(player, "message.wrights.mirror_started", started);
        }
    }

    private static boolean placedAlready(ServerPlayer player, long tick, BlockPos target) {
        Stamp stamp = new Stamp(tick, target.immutable());
        Stamp previous = LAST_PLACE.put(player.getUUID(), stamp);
        return previous != null && previous.tick == tick && previous.pos.equals(target);
    }

    /** Block mirrors are named after the block, so they are not mistaken for a mirrored blueprint. */
    private static String blockMirrorName(BlockState state) {
        String label = state == null ? "" : state.getBlock().getName().getString();
        if (label.length() > 28) {
            label = label.substring(0, 28).trim();
        }
        return label.isBlank() ? "Mirror" : "Mirror - " + label;
    }

    private static InteractionHand blockHand(ServerPlayer player) {
        boolean mainTool = player.getMainHandItem().getItem() instanceof ControllerItem;
        boolean offTool = player.getOffhandItem().getItem() instanceof ControllerItem;
        if (mainTool && player.getOffhandItem().getItem() instanceof BlockItem) {
            return InteractionHand.OFF_HAND;
        }
        if (offTool && player.getMainHandItem().getItem() instanceof BlockItem) {
            return InteractionHand.MAIN_HAND;
        }
        return null;
    }

    private static double range() {
        double reach = WrightsConfig.MAX_RANGE.getAsInt();
        return reach * reach;
    }

    public static Result spawn(ServerPlayer player, Schematic source, BlockPos origin, int clipX, int clipY, int clipZ, int drones, boolean placeFluids, boolean voidBlocks, boolean voidFluids, boolean voidNbt, String supplyOrder, boolean queue, boolean deferSupplies, boolean placeNbt, boolean placeSettings, boolean placeAll, BlockPos plane, int face, int pattern, boolean shapes, int axes) {
        if (Mirror.copyCount(pattern, axes) <= 1) {
            return new Result(0, false);
        }
        Direction direction = Direction.from3DDataValue(Mth.clamp(face, 0, 5));
        java.util.List<Mirror.Placed> copies = Mirror.place(source, origin, clipX, clipY, clipZ, plane, direction, pattern, shapes, axes);
        if (copies.isEmpty()) {
            return new Result(0, true);
        }
        List<Mirror.Placed> ready = new java.util.ArrayList<>();
        for (Mirror.Placed placed : copies) {
            BlockPos min = placed.origin();
            Schematic schematic = placed.schematic();
            BlockPos far = min.offset(schematic.sizeX() - 1, schematic.sizeY() - 1, schematic.sizeZ() - 1);
            if (!BoxEdits.inWorld(min) || !BoxEdits.inWorld(far)) {
                continue;
            }
            ready.add(placed);
        }
        int started = startUnited(player, ready, drones, placeFluids, voidBlocks, voidFluids, voidNbt, supplyOrder, queue, deferSupplies, placeNbt, placeSettings, placeAll);
        return new Result(started, false);
    }

    /** Starts one job that holds every copy. Falls back to a job per copy when they cannot share a schematic. */
    private static int startUnited(ServerPlayer player, List<Mirror.Placed> copies, int drones, boolean placeFluids, boolean voidBlocks, boolean voidFluids, boolean voidNbt, String supplyOrder, boolean queue, boolean deferSupplies, boolean placeNbt, boolean placeSettings, boolean placeAll) {
        if (copies.isEmpty()) {
            return 0;
        }
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        Mirror.Placed united = Mirror.unite(copies);
        if (united != null) {
            Schematic schematic = united.schematic().withName(Mirror.mirrorName(united.schematic().name()));
            library.putSchematic(schematic);
            boolean ok = JobManager.startBlueprintBuild(player, schematic.id(), united.origin(), schematic.sizeX(), schematic.sizeY(), schematic.sizeZ(), drones, placeFluids, voidBlocks, voidFluids, voidNbt, supplyOrder, queue, deferSupplies, placeNbt, placeSettings, placeAll);
            if (ok) {
                return copies.size();
            }
            library.removeSchematic(schematic.id());
        }
        int started = 0;
        for (Mirror.Placed placed : copies) {
            Schematic schematic = placed.schematic().withName(Mirror.mirrorName(placed.schematic().name()));
            library.putSchematic(schematic);
            boolean ok = JobManager.startBlueprintBuild(player, schematic.id(), placed.origin(), schematic.sizeX(), schematic.sizeY(), schematic.sizeZ(), drones, placeFluids, voidBlocks, voidFluids, voidNbt, supplyOrder, queue, deferSupplies, placeNbt, placeSettings, placeAll);
            if (!ok) {
                library.removeSchematic(schematic.id());
                continue;
            }
            started++;
        }
        return started;
    }

    /** Breaking one block also breaks the reflected copies that match the mining rule. */
    public static void mine(ServerPlayer player, BlueprintPayloads.MirrorMine payload) {
        if (player == null || payload == null || WrightsConfig.refuse(player, WrightsConfig.allowMirrorMine())) {
            return;
        }
        if (!ControllerItem.isHeld(player) || Research.refuse(player, ResearchNode.MIRROR)) {
            return;
        }
        ServerLevel level = Players.level(player);
        BlockPos origin = payload.pos();
        double reach = player.blockInteractionRange() + 1.5D;
        if (origin == null || player.distanceToSqr(origin.getCenter()) > reach * reach) {
            return;
        }
        BlockState mined = net.minecraft.world.level.block.Block.stateById(payload.stateId());
        if (mined.isAir()) {
            return;
        }
        BlockState now = level.getBlockState(origin);
        if (!now.isAir() && now.getBlock() != mined.getBlock()) {
            return;
        }
        Direction face = Direction.from3DDataValue(Mth.clamp(payload.anchorFace(), 0, 5));
        int pattern = WrightsConfig.allowedPattern(payload.pattern());
        int axes = WrightsConfig.allowedAxes(payload.axes());
        List<BlockPos> copies = new ArrayList<>();
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        int left = 0;
        for (BlockPos copy : Mirror.copiesOf(origin, payload.anchor(), face, pattern, axes)) {
            if (!level.isLoaded(copy) || !level.mayInteract(player, copy)) {
                continue;
            }
            if (!accepts(level, copy, mined.getBlock(), payload.any())) {
                BlockState there = level.getBlockState(copy);
                left += KeptBlocks.fromDigging(level, copy) && (payload.any() || there.is(mined.getBlock())) ? 1 : 0;
                continue;
            }
            copies.add(copy.immutable());
            minX = Math.min(minX, copy.getX());
            minY = Math.min(minY, copy.getY());
            minZ = Math.min(minZ, copy.getZ());
            maxX = Math.max(maxX, copy.getX());
            maxY = Math.max(maxY, copy.getY());
            maxZ = Math.max(maxZ, copy.getZ());
        }
        if (copies.isEmpty()) {
            com.wrights.util.Messages.actionBar(player, left > 0 ? "message.wrights.mine_only_kept" : "message.wrights.mine_none");
            return;
        }
        int sizeX = maxX - minX + 1;
        int sizeY = maxY - minY + 1;
        int sizeZ = maxZ - minZ + 1;
        if (sizeX > Short.MAX_VALUE || sizeY > Short.MAX_VALUE || sizeZ > Short.MAX_VALUE) {
            com.wrights.util.Messages.actionBar(player, "message.wrights.mine_none");
            return;
        }
        List<Schematic.Entry> entries = new ArrayList<>(copies.size());
        for (BlockPos copy : copies) {
            entries.add(new Schematic.Entry(
                    (short) (copy.getX() - minX),
                    (short) (copy.getY() - minY),
                    (short) (copy.getZ() - minZ),
                    level.getBlockState(copy),
                    false));
        }
        BlockPos min = new BlockPos(minX, minY, minZ);
        BlockPos max = new BlockPos(maxX, maxY, maxZ);
        Schematic schematic = new Schematic(UUID.randomUUID(), "Mirror - Mine", sizeX, sizeY, sizeZ, entries, min, max, Ids.of(level.dimension()).toString(), 0, 0, 0, true);
        com.wrights.dig.DigMode mode = payload.voidBlocks() && WrightsConfig.allowVoidBlocks() ? com.wrights.dig.DigMode.VOID : com.wrights.dig.DigMode.KEEP;
        JobManager.startMirrorMine(player, schematic, origin, payload.any(), com.wrights.dig.DigRules.allowed(player, mode), payload.queue(), left);
    }

    /**
     * Breaks the block with the tool that started the job.
     * Returns every drop given to the player (merged by item) so the wright can tally its haul icon.
     */
    public static List<ItemStack> harvest(ServerPlayer player, ServerLevel level, BlockPos pos, ItemStack tool, boolean voiding) {
        return harvest(player, level, pos, tool, voiding, com.wrights.util.EarlierMode.creative(player));
    }

    /** @param creative nothing drops, and what comes back is only the block, to be shown */
    public static List<ItemStack> harvest(ServerPlayer player, ServerLevel level, BlockPos pos, ItemStack tool, boolean voiding, boolean creative) {
        com.wrights.job.JobSaves.changed(level, pos);
        List<ItemStack> signs = takeSigns(player, level, pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), sign -> true, tool, voiding);
        if (voiding) {
            level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_SUPPRESS_DROPS);
            return List.of();
        }
        BlockState state = level.getBlockState(pos);
        BlockEntity entity = level.getBlockEntity(pos);
        ItemStack used = tool == null ? ItemStack.EMPTY : tool;
        Set<UUID> already = creative ? Set.of() : nearbyItems(level, pos);
        if (!creative) {
            net.minecraft.world.level.block.Block.dropResources(state, level, pos, entity, player, used);
        }
        level.destroyBlock(pos, false, player);
        if (creative) {
            net.minecraft.world.item.Item item = state.getBlock().asItem();
            return item == net.minecraft.world.item.Items.AIR ? List.of() : List.of(new ItemStack(item));
        }
        List<ItemStack> claimed = claimDrops(level, pos, already);
        signs.forEach(sign -> mergeClaim(claimed, sign));
        return claimed;
    }

    /**
     * Takes down the signs that would fall off when this block goes, so that their items do not end on the ground.
     *
     * @param after what stands here in the end
     * @param which only these of them
     * @return their items, or none when they are thrown away
     */
    public static List<ItemStack> takeSigns(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState after, java.util.function.Predicate<BlockPos> which, ItemStack tool, boolean voiding) {
        List<ItemStack> items = new ArrayList<>();
        List<BlockPos> signs = KeptBlocks.signsOn(level, pos, after).stream().filter(which).toList();
        // All are asked before any goes, for one can hang from another.
        for (BlockPos sign : signs) {
            BlockState state = level.getBlockState(sign);
            if (!voiding && !com.wrights.util.EarlierMode.creative(player)) {
                items.addAll(net.minecraft.world.level.block.Block.getDrops(state, level, sign, level.getBlockEntity(sign), player, tool == null ? ItemStack.EMPTY : tool));
            }
        }
        for (BlockPos sign : signs) {
            BlockState state = level.getBlockState(sign);
            com.wrights.job.JobSaves.changed(level, sign);
            level.setBlock(sign, state.getFluidState().createLegacyBlock(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_SUPPRESS_DROPS);
        }
        return items;
    }

    /** Item entities already sitting on the block, so the new drops can be told apart. */
    public static Set<UUID> nearbyItems(ServerLevel level, BlockPos pos) {
        Set<UUID> ids = new HashSet<>();
        for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1.0D))) {
            ids.add(entity.getUUID());
        }
        return ids;
    }

    /**
     * Collects drops from this break. Does not deposit them — callers route to a port chest,
     * digital store, or the player via {@link com.wrights.job.JobSupply#giveReturns}.
     */
    public static List<ItemStack> claimDrops(ServerLevel level, BlockPos pos, Set<UUID> already) {
        List<ItemStack> claimed = new ArrayList<>();
        for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1.0D))) {
            if (!entity.isAlive() || already.contains(entity.getUUID())) {
                continue;
            }
            ItemStack stack = entity.getItem().copy();
            entity.discard();
            if (stack.isEmpty()) {
                continue;
            }
            mergeClaim(claimed, stack);
        }
        return claimed;
    }

    private static void mergeClaim(List<ItemStack> claimed, ItemStack stack) {
        for (int i = 0; i < claimed.size(); i++) {
            ItemStack existing = claimed.get(i);
            if (ItemStack.isSameItemSameComponents(existing, stack)) {
                existing.grow(stack.getCount());
                claimed.remove(i);
                claimed.add(existing);
                return;
            }
        }
        claimed.add(stack.copy());
    }

    /** Same block, or any block. Never one that can store something, can't be moved, or holds up something with contents. */
    public static boolean accepts(net.minecraft.world.level.Level level, BlockPos pos, net.minecraft.world.level.block.Block mined, boolean any) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || state.getDestroySpeed(level, pos) < 0.0F || state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) {
            return false;
        }
        return (any || state.getBlock() == mined) && !KeptBlocks.fromDigging(level, pos);
    }
}
