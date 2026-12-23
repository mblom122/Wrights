package com.wrights.client;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.wrights.WrightsMod;
import com.wrights.WrightsConfig;
import com.wrights.WrightsClientConfig;
import com.wrights.blueprint.Mirror;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.item.ControllerItem;
import com.wrights.network.BlueprintPayloads;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
public final class SelectionRenderer {
    private static int previewBudget() {
        return WrightsConfig.ghostBudget();
    }

    /** Large previews should not pin their sort buffers or shape coordinates in the title screen. */
    static void releasePreview() {
        order = new int[0];
        distanceSq = new double[0];
        shapeLocalKey = Long.MIN_VALUE;
        shapeLocal = List.of();
    }

    private static double rangeSqr() {
        double range = WrightsConfig.ghostRange();
        return range * range;
    }
    private static int[] order = new int[0];
    private static double[] distanceSq = new double[0];
    /** Look direction for this frame, so box edges can stop just in front of the camera. */
    private static Vec3 viewLook = new Vec3(0.0D, 0.0D, 1.0D);
    /** Keep line vertices this far in front of the camera. A vertex behind it makes the whole edge vanish. */
    private static final double EDGE_NEAR = 0.08D;
    /** Local (unpinned) shape cells — rebuilt only when shape settings change, not every look-frame. */
    private static long shapeLocalKey = Long.MIN_VALUE;
    private static List<BlockPos> shapeLocal = List.of();
    private static BlockPos shapeLocalMin = BlockPos.ZERO;
    private static BlockPos shapeLocalMax = BlockPos.ZERO;
    /** True when the cell list was skipped and only the AABB wire should be drawn. */
    private static boolean shapeBoundsOnly;

    private SelectionRenderer() {
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return;
        }
        PoseStack pose = event.getPoseStack();
        Vec3 camera = event.getCamera().getPosition();
        viewLook = Vec3.directionFromRotation(event.getCamera().getXRot(), event.getCamera().getYRot());
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        drawPortBounds(pose, buffers, camera, minecraft);
        drawPersonalBounds(pose, buffers, camera, minecraft);
        drawPortGlow(pose, buffers, camera, minecraft);
        drawMarkedPorts(pose, buffers, camera, minecraft);
        drawMarkedWrights(pose, buffers, camera, minecraft);
        // Highlighted jobs stay visible without the controller (same as marked ports / wrights).
        drawMarkedJobs(pose, buffers, camera, minecraft);
        drawPortChestHighlight(pose, buffers, camera, minecraft);
        drawMirrorAnchorGlow(pose, buffers, camera, minecraft);
        drawMineMarks(pose, buffers, camera, minecraft);
        // Scanned ores show in Scan (all of them) and Mine ores (the aimed vein), whatever is in hand,
        // so the map is still there while you dig with a pickaxe.
        drawOreMarks(pose, buffers, camera);
        boolean placing = minecraft.screen instanceof PlacementScreen;
        boolean adjust = minecraft.screen instanceof BlueprintAdjustScreen;
        boolean shapeSnap = minecraft.screen instanceof ShapeLookSnapScreen;
        boolean gui = minecraft.screen != null;
        boolean guiOk = !gui || placing || shapeSnap;
        boolean capture = WrightsClientState.mode == WrightsClientState.Mode.CAPTURE || WrightsClientState.mode == WrightsClientState.Mode.SAVING;
        if (!ControllerItem.isHeld(player)) {
            return;
        }
        if (!capture) {
            drawActiveBuilds(pose, buffers, camera, minecraft, !gui);
        }
        if ((adjust || !gui) && capture) {
            drawCapture(pose, buffers, camera);
            drawCaptureGhosts(pose, buffers, camera, minecraft);
        } else if (guiOk && (WrightsClientState.shapeToolActive()
                || WrightsClientState.exchangeToolActive()
                || WrightsClientState.placeToolActive())) {
            drawShapeGhosts(pose, buffers, camera, minecraft);
        } else if (guiOk && WrightsClientState.mode == WrightsClientState.Mode.BUILD
                && !WrightsClientState.bindSupply
                && !WrightsClientState.portChestAim()
                && !mirrorBlocks()) {
            drawPreview(pose, buffers, camera);
        } else if (guiOk && mirrorBlocks()) {
            drawMirrorBlockGhosts(pose, buffers, camera, minecraft);
            drawMirrorMine(pose, buffers, camera, minecraft);
        } else if (guiOk && MineTool.active()) {
            drawMinePreview(pose, buffers, camera, player);
        }
        if (guiOk && WrightsClientState.mode == WrightsClientState.Mode.BUILD
                && (WrightsClientState.bindSupply || WrightsClientState.portChestAim() || WrightsClientState.supplyBound)) {
            drawSupplyMarkers(pose, buffers, camera, minecraft);
        } else if (guiOk && (WrightsClientState.mode == WrightsClientState.Mode.LINK
                || WrightsClientState.supplyHighlighting()
                || MineTool.active() && (MineTool.bindAim || WrightsClientState.supplyBound))) {
            // Mining puts its drops in the same chest, so show it while you mine.
            drawSupplyMarkers(pose, buffers, camera, minecraft);
        }
        // Mirror plane / shape anchor glow only while that tool is the active Build mode.
        drawMirror(pose, buffers, camera, minecraft);
        if (WrightsClientState.shapeToolActive()
                || WrightsClientState.exchangeToolActive()
                || WrightsClientState.placeToolActive()) {
            drawShapeAnchorGlow(pose, buffers, camera, minecraft);
        }
    }

    private static boolean mirrorBlocks() {
        return WrightsClientState.mirrorToolActive() && WrightsClientConfig.mirrorBlocks();
    }

    private static void drawShapeGhosts(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        boolean place = WrightsClientState.placeToolActive();
        boolean exchange = WrightsClientState.exchangeToolActive();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        if (place ? !WrightsConfig.allowPlaceTool() : !WrightsConfig.allowShape() && !exchange) {
            return;
        }
        if (exchange && !WrightsConfig.allowExchange()) {
            return;
        }
        String here = minecraft.level.dimension().location().toString();
        BlockPos target;
        // To me, Bridge, and Stairs never use the Shape world anchor.
        boolean useAnchor = !place
                && WrightsConfig.allowShapeAnchor()
                && WrightsClientConfig.SHAPE_USE_ANCHOR.get();
        if (useAnchor) {
            if (!WrightsClientConfig.shapePlaced(here)) {
                return;
            }
            target = WrightsClientConfig.shapeAnchor();
        } else {
            target = WrightsClientState.shapeLookTarget();
            if (target == null) {
                return;
            }
        }
        List<com.wrights.blueprint.ShapeMaterials.Entry> materials = WrightsClientConfig.shapeMaterials();
        if (com.wrights.blueprint.ShapeMaterials.states(materials).isEmpty()) {
            return;
        }
        boolean formPresets = exchange || place;
        com.wrights.blueprint.Shapes.Kind kind = formPresets
                ? WrightsClientConfig.exchangeKind()
                : com.wrights.blueprint.Shapes.Kind.byId(WrightsClientConfig.SHAPE_KIND.get());
        if (formPresets) {
            WrightsClientConfig.enforceExchangeLineFootprint();
        }
        // Stairs: stepped cells (up or down), not the old square footprint.
        if (place && WrightsClientConfig.placeStairsStyle()) {
            boolean voidBlocks = WrightsClientConfig.SHAPE_VOID.get() && WrightsConfig.allowShapeVoid();
            drawPlaceCellGhosts(
                    pose,
                    buffers,
                    camera,
                    minecraft,
                    materials,
                    WrightsClientState.placePathCells(minecraft.player),
                    voidBlocks,
                    false);
            return;
        }
        // Bridge / To me: multi-cell path ghosts instead of a form footprint.
        if (place && WrightsClientConfig.placePathStyle()) {
            drawPlacePathGhosts(pose, buffers, camera, minecraft, materials);
            return;
        }
        if (place && (WrightsClientConfig.placeStyle() == 0 || WrightsClientConfig.placeStyle() == 1)) {
            drawPlaceToMeGhosts(pose, buffers, camera, minecraft, materials);
            return;
        }
        int size = WrightsClientConfig.SHAPE_SIZE.get();
        int height = WrightsClientConfig.SHAPE_HEIGHT.get();
        int thickness = WrightsClientConfig.SHAPE_THICKNESS.get();
        boolean hollow = !place && WrightsClientConfig.SHAPE_HOLLOW.get() && WrightsConfig.allowShapeHollow();
        int plane = WrightsClientConfig.SHAPE_PLANE.get();
        int yaw = com.wrights.blueprint.Shapes.clampYaw(WrightsClientConfig.SHAPE_YAW.get());
        int pivot = formPresets
                ? WrightsClientConfig.exchangePivot()
                : WrightsClientConfig.SHAPE_PIVOT.get();
        // Cache axis-only mesh; yaw orbits the pin in world space (same as placement).
        ensureShapeLocal(kind, size, height, thickness, hollow, plane, 0);
        BlockPos pinLocal = com.wrights.blueprint.Shapes.pivotBlock(shapeLocalMin, shapeLocalMax, pivot);
        com.wrights.blueprint.Shapes.Bounds worldBox = com.wrights.blueprint.Shapes.pinnedBounds(
                kind, target, size, height, thickness, hollow, plane, yaw, pivot);
        // Bounds are O(1). Wire-box placement cue — always cheap even for huge volumes.
        drawShapeBounds(pose, buffers, camera, worldBox.min(), worldBox.max(), target);
        if (shapeBoundsOnly || shapeLocal.isEmpty()) {
            buffers.endBatch();
            return;
        }

        boolean voidBlocks = WrightsClientConfig.SHAPE_VOID.get() && WrightsConfig.allowShapeVoid();
        int budget = Math.max(1, previewBudget());
        int total = shapeLocal.size();
        // Rank among cells that will actually be built, in shape order, so the ghost is that cell's block.
        int[] placeRank = exchange ? null : new int[total];
        if (placeRank != null) {
            Arrays.fill(placeRank, -1);
        }
        int openCount = 0;
        // Keep only the nearest `budget` cells with a bounded max-heap — never allocate
        // order/distance arrays the size of a huge shape (that was crashing the menu open).
        prepare(budget);
        double limit = rangeSqr();
        int filled = 0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int pinX = pinLocal.getX();
        int pinY = pinLocal.getY();
        int pinZ = pinLocal.getZ();
        int tx = target.getX();
        int ty = target.getY();
        int tz = target.getZ();
        // Match look / Similar: only ghost cells matching the aimed (or pin) block family.
        java.util.Set<net.minecraft.world.item.Item> matchItems = null;
        com.wrights.util.ExchangeFamilies.Match exchangeMatch = WrightsClientConfig.exchangeMatch();
        if (exchange && exchangeMatch.needsLook()) {
            BlockPos sample = target;
            BlockHitResult aim = WrightsClientState.shapeLookHit();
            if (aim != null) {
                sample = aim.getBlockPos();
            }
            net.minecraft.world.item.Item item = minecraft.level.getBlockState(sample).getBlock().asItem();
            if (item instanceof net.minecraft.world.item.BlockItem) {
                if (exchangeMatch == com.wrights.util.ExchangeFamilies.Match.SIMILAR) {
                    matchItems = com.wrights.util.ExchangeFamilies.similarTo(item);
                } else {
                    matchItems = java.util.Set.of(item);
                }
            }
        }
        for (int i = 0; i < total; i++) {
            BlockPos local = shapeLocal.get(i);
            int rx = local.getX() - pinX;
            int ry = local.getY() - pinY;
            int rz = local.getZ() - pinZ;
            for (int t = 0; t < yaw; t++) {
                int nextX = rz;
                int nextZ = -rx;
                rx = nextX;
                rz = nextZ;
            }
            int wx = tx + rx;
            int wy = ty + ry;
            int wz = tz + rz;
            double dx = wx + 0.5D - camera.x;
            double dy = wy + 0.5D - camera.y;
            double dz = wz + 0.5D - camera.z;
            double distance = dx * dx + dy * dy + dz * dz;
            BlockState world = minecraft.level.getBlockState(cursor.set(wx, wy, wz));
            if (exchange) {
                // Ghosts mark solids Exchange will swap (Void only controls whether drops return).
                if (!com.wrights.util.BlockFilters.canExchange(minecraft.level, cursor, world)) {
                    continue;
                }
                if (matchItems != null) {
                    if (!matchItems.contains(world.getBlock().asItem())) {
                        continue;
                    }
                } else if (exchange && exchangeMatch.needsLook()) {
                    continue;
                }
            } else if (!receivesBlock(world, voidBlocks, false)) {
                continue;
            }
            if (placeRank != null) {
                placeRank[i] = openCount++;
            }
            if (distance > limit) {
                continue;
            }
            if (filled < budget) {
                order[filled] = i;
                distanceSq[filled] = distance;
                filled++;
                if (filled == budget) {
                    buildFarthestHeap(filled);
                }
            } else if (distance < distanceSq[0]) {
                order[0] = i;
                distanceSq[0] = distance;
                siftFarthestDown(0, filled);
            }
        }
        if (filled <= 0) {
            return;
        }
        int keep = filled;
        java.util.Random previewRandom = new java.util.Random(target.asLong() ^ materials.hashCode());
        int planCount = placeRank == null ? keep : openCount;
        List<BlockState> planned = com.wrights.blueprint.ShapeMaterials.assign(
                materials,
                planCount,
                WrightsClientConfig.shapeFillMode(),
                WrightsClientConfig.SHAPE_ORDER_BATCH.get(),
                previewRandom,
                true,
                item -> Long.MAX_VALUE / 4L,
                true);
        BlockRenderDispatcher renderer = minecraft.getBlockRenderer();
        for (int n = 0; n < keep; n++) {
            BlockPos local = shapeLocal.get(order[n]);
            int rx = local.getX() - pinX;
            int ry = local.getY() - pinY;
            int rz = local.getZ() - pinZ;
            for (int t = 0; t < yaw; t++) {
                int nextX = rz;
                int nextZ = -rx;
                rx = nextX;
                rz = nextZ;
            }
            int wx = tx + rx;
            int wy = ty + ry;
            int wz = tz + rz;
            int planIndex = placeRank == null ? n : placeRank[order[n]];
            BlockState state = planIndex >= 0 && planIndex < planned.size() ? planned.get(planIndex) : null;
            if (state == null || !ghostVisible(state)) {
                continue;
            }
            drawGhost(pose, buffers, renderer, camera, wx, wy, wz, state);
        }
        buffers.endBatch();
    }

    /** Shared with the shape menu so opening B does not rebuild a million-block list. */
    static void ensureShapeCache(
            com.wrights.blueprint.Shapes.Kind kind,
            int size,
            int height,
            int thickness,
            boolean hollow,
            int plane,
            int yaw) {
        ensureShapeLocal(kind, size, height, thickness, hollow, plane, yaw);
    }

    static List<BlockPos> shapeCacheCells() {
        return shapeLocal;
    }

    static BlockPos shapeCacheMin() {
        return shapeLocalMin;
    }

    static BlockPos shapeCacheMax() {
        return shapeLocalMax;
    }

    /** Rebuild local shape cells only when kind/size/etc change — not when the look target moves. */
    private static void ensureShapeLocal(
            com.wrights.blueprint.Shapes.Kind kind,
            int size,
            int height,
            int thickness,
            boolean hollow,
            int plane,
            int yaw) {
        long key = (((long) kind.ordinal() & 0xF) << 56)
                | (((long) size & 0x3FF) << 46)
                | (((long) height & 0x3FF) << 36)
                | (((long) thickness & 0x3FF) << 26)
                | (((long) plane & 0x3) << 24)
                | (((long) yaw & 0x3) << 22)
                | (hollow ? 1L << 21 : 0L);
        if (key == shapeLocalKey) {
            return;
        }
        shapeLocalKey = key;
        com.wrights.blueprint.Shapes.Bounds box = com.wrights.blueprint.Shapes.bounds(
                kind, BlockPos.ZERO, size, height, thickness, hollow, plane, yaw);
        shapeLocalMin = box.min();
        shapeLocalMax = box.max();
        long scan = com.wrights.blueprint.Shapes.scanVolume(kind, size, height, thickness);
        int soft = WrightsConfig.shapePreviewListCap();
        // Huge shapes only show the wire box — never allocate millions of BlockPos.
        if (scan > soft) {
            shapeLocal = List.of();
            shapeBoundsOnly = true;
            return;
        }
        shapeBoundsOnly = false;
        try {
            shapeLocal = com.wrights.blueprint.Shapes.blocks(
                    kind, BlockPos.ZERO, size, height, thickness, hollow, plane, yaw, soft + 1);
            if (shapeLocal.size() > soft) {
                shapeLocal = List.of();
                shapeBoundsOnly = true;
            }
        } catch (OutOfMemoryError error) {
            shapeLocal = List.of();
            shapeBoundsOnly = true;
            System.gc();
        }
    }

    /** Max-heap on distance so the root is the farthest of the current nearest set. */
    private static void buildFarthestHeap(int size) {
        for (int i = (size >>> 1) - 1; i >= 0; i--) {
            siftFarthestDown(i, size);
        }
    }

    private static void siftFarthestDown(int root, int size) {
        while (true) {
            int largest = root;
            int left = (root << 1) + 1;
            int right = left + 1;
            if (left < size && distanceSq[left] > distanceSq[largest]) {
                largest = left;
            }
            if (right < size && distanceSq[right] > distanceSq[largest]) {
                largest = right;
            }
            if (largest == root) {
                return;
            }
            swap(root, largest);
            root = largest;
        }
    }

    /** Ghost every Bridge / Stairs cell from the player through the path offset. */
    private static void drawPlacePathGhosts(
            PoseStack pose,
            MultiBufferSource.BufferSource buffers,
            Vec3 camera,
            Minecraft minecraft,
            List<com.wrights.blueprint.ShapeMaterials.Entry> materials) {
        if (minecraft.player == null) {
            return;
        }
        boolean replace = WrightsClientConfig.placeReplace() && WrightsConfig.allowShapeVoid();
        drawPlaceCellGhosts(
                pose,
                buffers,
                camera,
                minecraft,
                materials,
                WrightsClientState.placePathCells(minecraft.player),
                replace,
                true);
    }

    /** Ghost the To me axis line from the aimed block to the player's matching axis value. */
    private static void drawPlaceToMeGhosts(
            PoseStack pose,
            MultiBufferSource.BufferSource buffers,
            Vec3 camera,
            Minecraft minecraft,
            List<com.wrights.blueprint.ShapeMaterials.Entry> materials) {
        if (minecraft.player == null) {
            return;
        }
        BlockHitResult aim = WrightsClientState.shapeLookHit();
        if (aim == null) {
            return;
        }
        boolean voidBlocks = WrightsClientConfig.SHAPE_VOID.get() && WrightsConfig.allowShapeVoid();
        BlockPos start = com.wrights.blueprint.Shapes.lookCorner(aim.getBlockPos(), aim.getDirection());
        drawPlaceCellGhosts(
                pose,
                buffers,
                camera,
                minecraft,
                materials,
                WrightsClientState.placeToMeCells(minecraft.player, start, aim.getDirection()),
                voidBlocks,
                false);
    }

    private static void drawPlaceCellGhosts(
            PoseStack pose,
            MultiBufferSource.BufferSource buffers,
            Vec3 camera,
            Minecraft minecraft,
            List<com.wrights.blueprint.ShapeMaterials.Entry> materials,
            List<BlockPos> cells,
            boolean replace,
            boolean bridge) {
        if (minecraft.level == null || cells.isEmpty()) {
            return;
        }
        BlockPos min = cells.get(0);
        BlockPos max = cells.get(0);
        for (BlockPos cell : cells) {
            min = new BlockPos(
                    Math.min(min.getX(), cell.getX()),
                    Math.min(min.getY(), cell.getY()),
                    Math.min(min.getZ(), cell.getZ()));
            max = new BlockPos(
                    Math.max(max.getX(), cell.getX()),
                    Math.max(max.getY(), cell.getY()),
                    Math.max(max.getZ(), cell.getZ()));
        }
        drawShapeBounds(pose, buffers, camera, min, max, cells.get(cells.size() - 1));
        if (shapeBoundsOnly) {
            buffers.endBatch();
            return;
        }
        java.util.ArrayList<BlockPos> open = new java.util.ArrayList<>(cells.size());
        for (BlockPos cell : cells) {
            BlockState world = minecraft.level.getBlockState(cell);
            if (!receivesBlock(world, replace, bridge)) {
                continue;
            }
            open.add(cell);
        }
        if (open.isEmpty()) {
            buffers.endBatch();
            return;
        }
        java.util.Random previewRandom = new java.util.Random(open.get(0).asLong() ^ materials.hashCode());
        List<BlockState> planned = com.wrights.blueprint.ShapeMaterials.assign(
                materials,
                open.size(),
                WrightsClientConfig.shapeFillMode(),
                WrightsClientConfig.SHAPE_ORDER_BATCH.get(),
                previewRandom,
                true,
                item -> Long.MAX_VALUE / 4L,
                true);
        BlockRenderDispatcher renderer = minecraft.getBlockRenderer();
        for (int n = 0; n < open.size(); n++) {
            BlockPos cell = open.get(n);
            BlockState state = n < planned.size() ? planned.get(n) : null;
            if (state == null || !ghostVisible(state)) {
                continue;
            }
            drawGhost(pose, buffers, renderer, camera, cell.getX(), cell.getY(), cell.getZ(), state);
        }
        buffers.endBatch();
    }

    /** Wire AABB around the full shape plus a see-through pivot marker at the pin cell. */
    private static void drawShapeBounds(
            PoseStack pose,
            MultiBufferSource.BufferSource buffers,
            Vec3 camera,
            BlockPos min,
            BlockPos max,
            BlockPos pin) {
        AABB box = new AABB(min.getX(), min.getY(), min.getZ(), max.getX() + 1.0D, max.getY() + 1.0D, max.getZ() + 1.0D)
                .inflate(0.015D);
        float pulse = 0.55F + 0.35F * (float) Math.sin(System.currentTimeMillis() / 280.0D);
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        // Same yellow place outline as blueprint holograms (respects client placeEdge color).
        int place = com.wrights.WrightsClientConfig.placeEdgeRgb();
        drawBox(
                pose,
                lines,
                box,
                camera,
                com.wrights.WrightsClientConfig.channel(place, 16),
                com.wrights.WrightsClientConfig.channel(place, 8),
                com.wrights.WrightsClientConfig.channel(place, 0),
                0.45F * pulse);
        buffers.endBatch(RenderType.lines());

        if (pin != null) {
            drawAnchorMarker(pose, buffers, camera, pin);
        }
    }

    /**
     * Shared blue cross + cube used for shape pins, build anchors, and mirror anchors.
     * Drawn through blocks so the point stays readable. Yellow = selection border; blue = anchor.
     * Size is fixed to one cell — it must not grow when Ctrl+scroll turns a shape and the AABB span changes.
     */
    private static void drawAnchorMarker(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, BlockPos block) {
        drawAnchorMarker(pose, buffers, camera, block, 0.0D);
    }

    private static void drawAnchorMarker(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, BlockPos block, double ignoredSpan) {
        if (block == null) {
            return;
        }
        double cx = block.getX() + 0.5D;
        double cy = block.getY() + 0.5D;
        double cz = block.getZ() + 0.5D;
        double arm = 0.85D;
        double marker = 0.55D;
        float ar = WrightsUi.anchorR();
        float ag = WrightsUi.anchorG();
        float ab = WrightsUi.anchorB();
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        VertexConsumer pivot = buffers.getBuffer(RenderType.lines());
        drawLine(pose, pivot, camera, new Vec3(cx - arm, cy, cz), new Vec3(cx + arm, cy, cz), ar, ag, ab, 1.0F);
        drawLine(pose, pivot, camera, new Vec3(cx, cy - arm, cz), new Vec3(cx, cy + arm, cz), ar, ag, ab, 1.0F);
        drawLine(pose, pivot, camera, new Vec3(cx, cy, cz - arm), new Vec3(cx, cy, cz + arm), ar, ag, ab, 1.0F);
        drawBox(pose, pivot, new AABB(cx - marker, cy - marker, cz - marker, cx + marker, cy + marker, cz + marker), camera, ar, ag, ab, 1.0F);
        buffers.endBatch(RenderType.lines());
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
    }

    private static void drawMirrorBlockGhosts(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        if (minecraft.player == null || minecraft.level == null || !(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }
        InteractionHand hand = mirrorBlockHand(minecraft.player);
        if (hand == null || !(minecraft.player.getItemInHand(hand).getItem() instanceof BlockItem blockItem)) {
            return;
        }
        BlockPlaceContext place = new BlockPlaceContext(new UseOnContext(minecraft.player, hand, hit));
        if (!place.canPlace()) {
            return;
        }
        BlockState state = blockItem.getBlock().getStateForPlacement(place);
        if (state == null) {
            state = blockItem.getBlock().defaultBlockState();
        }
        if (!ghostVisible(state)) {
            return;
        }
        BlockPos at = place.getClickedPos();
        boolean replace = WrightsClientConfig.mirrorReplace();
        double dx = at.getX() + 0.5D - camera.x;
        double dy = at.getY() + 0.5D - camera.y;
        double dz = at.getZ() + 0.5D - camera.z;
        if (dx * dx + dy * dy + dz * dz > rangeSqr()) {
            return;
        }
        BlockRenderDispatcher renderer = minecraft.getBlockRenderer();
        drawGhost(pose, buffers, renderer, camera, at.getX(), at.getY(), at.getZ(), state);
        String here = minecraft.level.dimension().location().toString();
        if (WrightsConfig.allowMirrorBlocks() && WrightsClientConfig.mirrorArmed(here)) {
            BlockPos anchor = WrightsClientConfig.mirrorAnchor();
            Direction face = Direction.from3DDataValue(WrightsClientConfig.MIRROR_FACE.get());
            int pattern = WrightsConfig.allowedPattern(WrightsClientConfig.MIRROR_PATTERN.get());
            int axes = WrightsConfig.allowedAxes(WrightsClientConfig.MIRROR_AXES.get());
            boolean shapes = WrightsClientConfig.MIRROR_SHAPES.get();
            for (BlockPos copy : Mirror.copiesOf(at, anchor, face, pattern, axes)) {
                if (!replace && !minecraft.level.getBlockState(copy).isAir()) {
                    continue;
                }
                double cx = copy.getX() + 0.5D - camera.x;
                double cy = copy.getY() + 0.5D - camera.y;
                double cz = copy.getZ() + 0.5D - camera.z;
                if (cx * cx + cy * cy + cz * cz > rangeSqr()) {
                    continue;
                }
                BlockState styled = Mirror.restyle(state, at, copy, anchor, face, pattern, shapes, axes);
                if (ghostVisible(styled)) {
                    drawGhost(pose, buffers, renderer, camera, copy.getX(), copy.getY(), copy.getZ(), styled);
                }
            }
        }
        buffers.endBatch();
    }

    /** Mining jobs up to this many blocks mark each block; bigger ones draw one box around the dig. */
    private static final long MINE_MARK_CELLS = 216L;

    /** The box a right-click would dig in Mining mode: Quarry at the aimed block, Dig with me in front of the player. */
    private static void drawMinePreview(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, LocalPlayer player) {
        if (!WrightsConfig.allowMining()) {
            return;
        }
        java.util.List<int[]> boxes = MineTool.previewBoxes(player);
        if (boxes.isEmpty() || MineTool.bindAim) {
            return;
        }
        int[] whole = com.wrights.blueprint.MineBoxes.bounds(boxes);
        boolean fits = MineTool.stairs()
                ? MineTool.previewCells(player) <= WrightsConfig.maxMineBlocks()
                : com.wrights.blueprint.MineBoxes.fits(whole, WrightsConfig.MAX_MINE_AXIS, WrightsConfig.maxMineBlocks());
        // Tunnel is dim until it is switched on; a dig that is over the server cap pulses faster.
        boolean live = !MineTool.dig() || MineTool.digActive;
        float pulse = 0.55F + 0.35F * (float) Math.sin(System.currentTimeMillis() / (fits ? 280.0D : 90.0D));
        float alpha = (live ? 0.9F : 0.4F) * pulse;
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        // Stairs draw one box per step, so the staircase shape shows.
        for (int[] box : boxes) {
            AABB bounds = new AABB(box[0], box[1], box[2], box[3] + 1.0D, box[4] + 1.0D, box[5] + 1.0D).inflate(0.015D);
            drawBox(pose, lines, bounds, camera, 0.86F, 0.45F, 0.38F, alpha);
        }
        buffers.endBatch(RenderType.lines());
    }

    /** Red borders left on a mirror mine job until each block is broken. */
    private static void drawMineMarks(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        if (minecraft.level == null || WrightsClientState.activeBuilds.isEmpty()) {
            return;
        }
        String here = minecraft.level.dimension().location().toString();
        boolean on = (System.currentTimeMillis() / 180L) % 2L == 0L;
        float alpha = on ? 0.95F : 0.28F;
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        boolean drawn = false;
        for (java.util.Map.Entry<UUID, WrightsClientState.ActiveBuild> active : WrightsClientState.activeBuilds.entrySet()) {
            WrightsClientState.ActiveBuild build = active.getValue();
            if (!build.mine() || (!build.dimension().isEmpty() && !build.dimension().equals(here))) {
                continue;
            }
            // A big Quarry only sends a sample of its blocks, so outline the whole dig instead of scattered cells.
            // Find ores is the other way round: a few blocks spread through a wide box, so each one is marked.
            long volume = (long) build.clipX() * build.clipY() * build.clipZ();
            boolean queued = queuedBuild(active.getKey());
            float red = queued ? com.wrights.WrightsClientConfig.channel(com.wrights.WrightsClientConfig.queueEdgeRgb(), 16) : 0.86F;
            float green = queued ? com.wrights.WrightsClientConfig.channel(com.wrights.WrightsClientConfig.queueEdgeRgb(), 8) : 0.45F;
            float blue = queued ? com.wrights.WrightsClientConfig.channel(com.wrights.WrightsClientConfig.queueEdgeRgb(), 0) : 0.38F;
            if (volume > MINE_MARK_CELLS && !scattered(active.getKey(), volume)) {
                BlockPos origin = build.origin();
                AABB bounds = new AABB(
                        origin.getX(), origin.getY(), origin.getZ(),
                        origin.getX() + build.clipX(), origin.getY() + build.clipY(), origin.getZ() + build.clipZ())
                        .inflate(0.02D);
                drawBox(pose, lines, bounds, camera, red, green, blue, alpha);
                drawn = true;
                continue;
            }
            for (WrightsClientState.Ghost ghost : build.ghosts()) {
                if (ghost.x() >= build.clipX() || ghost.y() >= build.clipY() || ghost.z() >= build.clipZ()) {
                    continue;
                }
                BlockPos world = build.origin().offset(ghost.x(), ghost.y(), ghost.z());
                double dx = world.getX() + 0.5D - camera.x;
                double dy = world.getY() + 0.5D - camera.y;
                double dz = world.getZ() + 0.5D - camera.z;
                if (dx * dx + dy * dy + dz * dz > rangeSqr()) {
                    continue;
                }
                if (minecraft.level.isLoaded(world) && minecraft.level.getBlockState(world).isAir()) {
                    continue;
                }
                drawBox(pose, lines, new AABB(world).inflate(0.02D), camera, red, green, blue, alpha);
                drawn = true;
            }
        }
        if (drawn) {
            buffers.endBatch(RenderType.lines());
        }
    }

    /** True for a mining job whose blocks fill less than a quarter of its box, such as Find ores. */
    private static boolean scattered(UUID jobId, long volume) {
        for (BlueprintPayloads.JobLine job : WrightsClientState.jobs) {
            if (job.id().equals(jobId)) {
                return job.total() * 4L < volume;
            }
        }
        return false;
    }

    /** Marks closer than this are drawn edge by edge, so an edge that passes behind the camera is cut instead of dropped. */
    private static final double ORE_NEAR_SQR = 36.0D;

    /** Outlines the scanned ores the current mode shows, through the rock, each in its ore's colour. */
    private static void drawOreMarks(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera) {
        List<OreMap.Mark> marks = OreMap.visible();
        if (marks.isEmpty()) {
            return;
        }
        double wave = OreMap.wave();
        long now = System.currentTimeMillis();
        float pulse = 0.8F + 0.2F * (float) Math.sin(now / 320.0D);
        // Veins wrights are on their way to blink, with a second outline round each block.
        boolean blinkOn = (now / 250L) % 2L == 0L;
        VertexConsumer lines = buffers.getBuffer(OreRenderType.LINES);
        for (OreMap.Mark mark : marks) {
            if (mark.reach() > wave) {
                continue;
            }
            BlockPos pos = mark.pos();
            double dx = pos.getX() + 0.5D - camera.x;
            double dy = pos.getY() + 0.5D - camera.y;
            double dz = pos.getZ() + 0.5D - camera.z;
            double distance = dx * dx + dy * dy + dz * dz;
            float red = (mark.color() >> 16 & 0xFF) / 255.0F;
            float green = (mark.color() >> 8 & 0xFF) / 255.0F;
            float blue = (mark.color() & 0xFF) / 255.0F;
            boolean mining = OreMap.mining(mark);
            // Far marks fade a little, so the nearest veins stand out.
            float alpha = mining
                    ? (blinkOn ? 1.0F : 0.2F)
                    : pulse * Mth.clamp(1.0F - (float) Math.sqrt(distance) / 96.0F, 0.35F, 1.0F);
            AABB box = new AABB(pos).inflate(0.01D);
            drawOreBox(pose, lines, box, camera, distance, red, green, blue, alpha);
            if (mining) {
                drawOreBox(pose, lines, box.inflate(0.09D), camera, distance, 1.0F, 1.0F, 1.0F, alpha * 0.8F);
            }
        }
        buffers.endBatch(OreRenderType.LINES);
    }

    private static void drawOreBox(PoseStack pose, VertexConsumer lines, AABB box, Vec3 camera, double distance,
            float red, float green, float blue, float alpha) {
        if (distance < ORE_NEAR_SQR) {
            drawBox(pose, lines, box, camera, red, green, blue, alpha);
        } else {
            LevelRenderer.renderLineBox(pose, lines, box.move(-camera.x, -camera.y, -camera.z), red, green, blue, alpha);
        }
    }

    /** Outlines the copies that mirror mining will break. */
    private static void drawMirrorMine(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        if (minecraft.level == null || !WrightsClientConfig.mirrorMine() || !WrightsConfig.allowMirrorMine()) {
            return;
        }
        if (!(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }
        String here = minecraft.level.dimension().location().toString();
        if (!WrightsClientConfig.mirrorArmed(here)) {
            return;
        }
        BlockPos at = hit.getBlockPos();
        BlockState mined = minecraft.level.getBlockState(at);
        if (mined.isAir()) {
            return;
        }
        BlockPos anchor = WrightsClientConfig.mirrorAnchor();
        Direction face = Direction.from3DDataValue(WrightsClientConfig.MIRROR_FACE.get());
        int pattern = WrightsConfig.allowedPattern(WrightsClientConfig.MIRROR_PATTERN.get());
        int axes = WrightsConfig.allowedAxes(WrightsClientConfig.MIRROR_AXES.get());
        boolean any = WrightsClientConfig.mirrorMineAny();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        boolean drawn = false;
        for (BlockPos copy : Mirror.copiesOf(at, anchor, face, pattern, axes)) {
            if (!com.wrights.blueprint.MirrorLaunch.accepts(minecraft.level, copy, mined.getBlock(), any)) {
                continue;
            }
            double dx = copy.getX() + 0.5D - camera.x;
            double dy = copy.getY() + 0.5D - camera.y;
            double dz = copy.getZ() + 0.5D - camera.z;
            if (dx * dx + dy * dy + dz * dz > rangeSqr()) {
                continue;
            }
            drawBox(pose, lines, new AABB(copy).inflate(0.02D), camera, 0.86F, 0.45F, 0.38F, 0.9F);
            drawn = true;
        }
        if (drawn) {
            buffers.endBatch(RenderType.lines());
        }
    }

    private static InteractionHand mirrorBlockHand(LocalPlayer player) {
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

    private static void drawMirror(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        if (!WrightsClientState.mirrorToolActive() || minecraft.level == null || !WrightsConfig.allowMirror()) {
            return;
        }
        String here = minecraft.level.dimension().location().toString();
        if (!WrightsClientConfig.mirrorPlaced(here)) {
            return;
        }
        BlockPos anchor = WrightsClientConfig.mirrorAnchor();
        Direction face = Direction.from3DDataValue(WrightsClientConfig.MIRROR_FACE.get());
        int axes = WrightsConfig.allowedAxes(WrightsClientConfig.MIRROR_AXES.get());
        int pattern = WrightsConfig.allowedPattern(WrightsClientConfig.MIRROR_PATTERN.get());
        float pulse = 0.55F + 0.45F * (float) Math.sin(System.currentTimeMillis() / 220.0D);
        boolean faceMode = (axes & 7) == 0;
        AABB border = new AABB(anchor).inflate(0.02D);
        java.util.List<AABB> slabs = new java.util.ArrayList<>();
        if (faceMode) {
            slabs.add(axisBeam(border, face.getAxis()));
        } else {
            slabs.addAll(mirrorSlabs(anchor, face, axes));
        }
        VertexConsumer fill = buffers.getBuffer(RenderType.debugFilledBox());
        float alpha = faceMode ? 0.19F + (pulse - 0.10F) / 0.90F * 0.46F : 0.18F + 0.10F * pulse;
        for (AABB slab : slabs) {
            AABB local = slab.move(-camera.x, -camera.y, -camera.z);
            LevelRenderer.addChainedFilledBoxVertices(pose, fill, local.minX, local.minY, local.minZ, local.maxX, local.maxY, local.maxZ, 0.35F, 0.78F, 0.74F, alpha);
        }
        buffers.endBatch(RenderType.debugFilledBox());
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        float lineAlpha = 0.85F + 0.15F * pulse;
        if (faceMode) {
            if (!slabs.isEmpty()) {
                drawBox(pose, lines, slabs.get(0), camera, 0.45F, 0.92F, 0.86F, lineAlpha);
            }
        } else {
            for (AABB slab : slabs) {
                drawBox(pose, lines, slab, camera, 0.45F, 0.92F, 0.86F, lineAlpha);
            }
        }
        if (WrightsConfig.allowMirrorBlueprints() && !WrightsClientConfig.mirrorBlocks() && WrightsClientConfig.mirrorArmed(here) && WrightsClientState.mode == WrightsClientState.Mode.BUILD && WrightsClientState.anchor != null && WrightsClientState.buildId != null) {
            BlockPos origin = WrightsClientState.anchor.offset(-WrightsClientState.pivotX, -WrightsClientState.pivotY, -WrightsClientState.pivotZ);
            for (AABB copy : Mirror.volumes(origin, WrightsClientState.viewX, WrightsClientState.viewY, WrightsClientState.viewZ, anchor, face, pattern, axes)) {
                drawBox(pose, lines, copy, camera, 0.35F, 0.78F, 0.74F, 0.55F);
            }
        }
        buffers.endBatch(RenderType.lines());
        drawAnchorMarker(pose, buffers, camera, anchor);
        if (faceMode) {
            drawMirrorCount(pose, buffers, camera, minecraft, anchor, face, pattern);
        }
    }

    /** The chosen copy count, sitting past the positive end of the anchor axis. */
    private static void drawMirrorCount(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft, BlockPos anchor, Direction face, int pattern) {
        String text = Integer.toString(Mirror.copyCount(pattern, 0));
        Font font = minecraft.font;
        float width = font.width(text);
        Direction end = Direction.get(Direction.AxisDirection.POSITIVE, face.getAxis());
        double out = 0.40D;
        pose.pushPose();
        pose.translate(
                anchor.getX() + 0.5D + end.getStepX() * out - camera.x,
                anchor.getY() + 0.5D + end.getStepY() * out - camera.y,
                anchor.getZ() + 0.5D + end.getStepZ() * out - camera.z);
        pose.mulPose(minecraft.getEntityRenderDispatcher().cameraOrientation());
        float scale = 0.05F;
        pose.scale(-scale, -scale, scale);
        font.drawInBatch(text, -width / 2.0F, -font.lineHeight / 2.0F, WrightsUi.TEAL, false, pose.last().pose(), buffers, Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
        buffers.endBatch();
    }

    /** Face mode marks the clicked side. Axis mode draws a plane through the middle. */
    private static java.util.List<AABB> mirrorSlabs(BlockPos anchor, Direction face, int axes) {
        java.util.List<AABB> slabs = new java.util.ArrayList<>();
        int mask = axes & 7;
        if ((mask & Mirror.AXIS_X) != 0) {
            slabs.add(centerSlab(anchor, Direction.Axis.X));
        }
        if ((mask & Mirror.AXIS_Y) != 0) {
            slabs.add(centerSlab(anchor, Direction.Axis.Y));
        }
        if ((mask & Mirror.AXIS_Z) != 0) {
            slabs.add(centerSlab(anchor, Direction.Axis.Z));
        }
        return slabs;
    }

    private static AABB centerSlab(BlockPos anchor, Direction.Axis axis) {
        double x0 = anchor.getX();
        double y0 = anchor.getY();
        double z0 = anchor.getZ();
        double x1 = x0 + 1.0D;
        double y1 = y0 + 1.0D;
        double z1 = z0 + 1.0D;
        double thin = 0.03D;
        return switch (axis) {
            case X -> new AABB(x0 + 0.5D - thin, y0, z0, x0 + 0.5D + thin, y1, z1);
            case Y -> new AABB(x0, y0 + 0.5D - thin, z0, x1, y0 + 0.5D + thin, z1);
            case Z -> new AABB(x0, y0, z0 + 0.5D - thin, x1, y1, z0 + 0.5D + thin);
        };
    }

    /** A beam through the middle of the anchor, from one face to the opposite face on this axis. */
    private static AABB axisBeam(AABB border, Direction.Axis axis) {
        double cx = (border.minX + border.maxX) * 0.5D;
        double cy = (border.minY + border.maxY) * 0.5D;
        double cz = (border.minZ + border.maxZ) * 0.5D;
        double radius = 0.12D;
        return switch (axis) {
            case X -> new AABB(border.minX, cy - radius, cz - radius, border.maxX, cy + radius, cz + radius);
            case Y -> new AABB(cx - radius, border.minY, cz - radius, cx + radius, border.maxY, cz + radius);
            case Z -> new AABB(cx - radius, cy - radius, border.minZ, cx + radius, cy + radius, border.maxZ);
        };
    }

    public static BlockPos supplyTarget(Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null || !(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        BlockPos pos = hit.getBlockPos();
        if (!isSupplyContainer(minecraft.level, pos) || minecraft.player.distanceToSqr(Vec3.atCenterOf(pos)) > 96.0D * 96.0D) {
            return null;
        }
        return pos;
    }

    public static boolean isSupplyContainer(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock) {
            return true;
        }
        BlockEntity entity = level.getBlockEntity(pos);
        return entity instanceof Container;
    }

    private static void drawPortBounds(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        Level level = minecraft.level;
        if (level == null) {
            return;
        }
        java.util.List<BlockPos> ports = WrightportBounds.visible(level.dimension());
        if (ports.isEmpty()) {
            return;
        }
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        boolean any = false;
        for (BlockPos pos : ports) {
            if (level.isLoaded(pos) && !(level.getBlockEntity(pos) instanceof WrightportBlockEntity)) {
                WrightportBounds.forget(pos);
                continue;
            }
            drawBox(pose, lines, WrightportBounds.cube(pos), camera, 0.77F, 0.48F, 0.23F, 1.0F);
            any = true;
        }
        if (any) {
            buffers.endBatch(RenderType.lines());
        }
    }

    private static void drawPersonalBounds(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        if (!WrightportBounds.personalShowing() || minecraft.player == null) {
            return;
        }
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        drawBox(pose, lines, WrightportBounds.personalCube(minecraft.player), camera, 0.77F, 0.48F, 0.23F, 1.0F);
        buffers.endBatch(RenderType.lines());
    }

    /** 5s pulse from the wrightport Bind Chest → Highlight button (no controller required). */
    private static void drawPortChestHighlight(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        if (!WrightsClientState.portChestHighlighting() || minecraft.level == null) {
            return;
        }
        BlockPos pos = WrightsClientState.portChestHighlightPos;
        if (pos == null || !minecraft.level.isLoaded(pos)) {
            return;
        }
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        float pulse = 0.4F + 0.6F * (float) Math.sin(System.currentTimeMillis() / 90.0D);
        AABB glow = supplyBox(minecraft.level, pos).inflate(0.14D);
        drawBox(pose, lines, glow, camera, 1.0F, 0.86F, 0.2F, pulse);
        drawBox(pose, lines, glow.inflate(0.08D), camera, 1.0F, 0.96F, 0.55F, pulse * 0.7F);
        buffers.endBatch(RenderType.lines());
    }

    private static void drawSupplyMarkers(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        Level level = minecraft.level;
        if (level == null) {
            return;
        }
        BlockPos bound = WrightsClientState.supplyBound ? WrightsClientState.supplyPos : null;
        BlockPos aim = WrightsClientState.bindSupply || WrightsClientState.portChestAim() || MineTool.bindAim
                || WrightsClientState.mode == WrightsClientState.Mode.LINK
                ? supplyTarget(minecraft)
                : null;
        if (bound != null && !level.isLoaded(bound)) {
            bound = null;
        }
        boolean same = bound != null && aim != null && sameContainer(level, bound, aim);
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        boolean any = false;
        if (bound != null && !same) {
            drawBox(pose, lines, supplyBox(level, bound), camera, 0.35F, 0.62F, 1.0F, 1.0F);
            any = true;
        }
        if (WrightsClientState.supplyHighlighting() && bound != null) {
            float pulse = 0.4F + 0.6F * (float) Math.sin(System.currentTimeMillis() / 90.0D);
            AABB glow = supplyBox(level, bound).inflate(0.14D);
            drawBox(pose, lines, glow, camera, 1.0F, 0.86F, 0.2F, pulse);
            drawBox(pose, lines, glow.inflate(0.08D), camera, 1.0F, 0.96F, 0.55F, pulse * 0.7F);
            any = true;
        }
        if (aim != null) {
            drawBox(pose, lines, supplyBox(level, aim), camera, 0.95F, 0.78F, 0.22F, 1.0F);
            any = true;
        }
        if (any) {
            buffers.endBatch(RenderType.lines());
        }
    }

    private static boolean sameContainer(Level level, BlockPos first, BlockPos second) {
        return first.equals(second) || connectedChest(level, first).equals(second) || connectedChest(level, second).equals(first);
    }

    private static BlockPos connectedChest(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            return pos.relative(ChestBlock.getConnectedDirection(state));
        }
        return pos;
    }

    private static AABB supplyBox(Level level, BlockPos pos) {
        AABB box = new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1.0D, pos.getY() + 1.0D, pos.getZ() + 1.0D);
        BlockPos other = connectedChest(level, pos);
        if (!other.equals(pos)) {
            box = box.minmax(new AABB(other.getX(), other.getY(), other.getZ(), other.getX() + 1.0D, other.getY() + 1.0D, other.getZ() + 1.0D));
        }
        return box.inflate(0.02D);
    }

    /**
     * Solid fill for marked job boxes larger than this washes the whole view when you stand inside
     * (e.g. a 200³ Shape). Those jobs get outline + guide only.
     */
    private static final long MARK_SOLID_MAX = 48L * 48L * 48L;

    private static void drawMarkedJobs(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        if (WrightsClientState.markedJobs.isEmpty() || minecraft.level == null) {
            return;
        }
        String here = minecraft.level.dimension().location().toString();
        boolean any = false;
        for (BlueprintPayloads.JobLine job : WrightsClientState.jobs) {
            if (markedHere(job, here)) {
                any = true;
                break;
            }
        }
        if (!any) {
            return;
        }
        float pulse = 0.65F + 0.35F * (float) Math.sin(System.currentTimeMillis() / 180.0D);
        VertexConsumer fill = buffers.getBuffer(RenderType.debugFilledBox());
        boolean filled = false;
        for (BlueprintPayloads.JobLine job : WrightsClientState.jobs) {
            if (!markedHere(job, here)) {
                continue;
            }
            if (job.cellMarks()) {
                markCells(pose, fill, null, camera, job, pulse, true);
                filled = true;
                continue;
            }
            if (markVolume(job) > MARK_SOLID_MAX) {
                continue;
            }
            AABB local = markedBox(job).move(-camera.x, -camera.y, -camera.z);
            LevelRenderer.addChainedFilledBoxVertices(
                    pose, fill, local.minX, local.minY, local.minZ, local.maxX, local.maxY, local.maxZ,
                    0.95F, 0.82F, 0.28F, 0.14F + 0.08F * pulse);
            filled = true;
        }
        if (filled) {
            buffers.endBatch(RenderType.debugFilledBox());
        }
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        AABB body = minecraft.player == null ? null : minecraft.player.getBoundingBox();
        boolean lined = false;
        for (BlueprintPayloads.JobLine job : WrightsClientState.jobs) {
            if (!markedHere(job, here)) {
                continue;
            }
            if (job.cellMarks()) {
                markCells(pose, null, lines, camera, job, pulse, false);
                lined = true;
                continue;
            }
            AABB box = markedBox(job);
            drawBox(pose, lines, box, camera, 0.98F, 0.86F, 0.32F, pulse);
            if (body != null && WrightsClientState.markGuideActive(job.id())) {
                drawGuide(pose, lines, camera, body, box, 0.98F, 0.86F, 0.32F, pulse);
            }
            lined = true;
        }
        if (lined) {
            buffers.endBatch(RenderType.lines());
        }
    }

    private static long markVolume(BlueprintPayloads.JobLine job) {
        return (long) Math.max(1, job.sizeX()) * Math.max(1, job.sizeY()) * Math.max(1, job.sizeZ());
    }

    /** Mirror jobs mark each placed block. The bounding box would cover the empty space between copies. */
    private static void markCells(PoseStack pose, VertexConsumer fill, VertexConsumer lines, Vec3 camera, BlueprintPayloads.JobLine job, float pulse, boolean fillPass) {
        WrightsClientState.ActiveBuild build = WrightsClientState.activeBuilds.get(job.id());
        if (build == null) {
            return;
        }
        double range = rangeSqr();
        for (WrightsClientState.Ghost ghost : build.ghosts()) {
            if (ghost.x() >= build.clipX() || ghost.y() >= build.clipY() || ghost.z() >= build.clipZ()) {
                continue;
            }
            BlockPos world = build.origin().offset(ghost.x(), ghost.y(), ghost.z());
            double dx = world.getX() + 0.5D - camera.x;
            double dy = world.getY() + 0.5D - camera.y;
            double dz = world.getZ() + 0.5D - camera.z;
            if (dx * dx + dy * dy + dz * dz > range) {
                continue;
            }
            AABB box = new AABB(world).inflate(0.04D);
            if (fillPass) {
                AABB local = box.move(-camera.x, -camera.y, -camera.z);
                LevelRenderer.addChainedFilledBoxVertices(
                        pose, fill, local.minX, local.minY, local.minZ, local.maxX, local.maxY, local.maxZ,
                        0.95F, 0.82F, 0.28F, 0.22F + 0.12F * pulse);
            } else {
                drawBox(pose, lines, box, camera, 0.98F, 0.86F, 0.32F, pulse);
            }
        }
    }

    private static void drawPortGlow(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        if (!WrightsClientState.portGlowing() || minecraft.level == null) {
            return;
        }
        if (!minecraft.level.dimension().location().toString().equals(WrightsClientState.portGlowDim)) {
            return;
        }
        boolean on = (System.currentTimeMillis() / 180L) % 2L == 0L;
        float alpha = on ? 1.0F : 0.2F;
        AABB box = new AABB(WrightsClientState.portGlowPos).inflate(0.08D);
        VertexConsumer fill = buffers.getBuffer(RenderType.debugFilledBox());
        AABB local = box.move(-camera.x, -camera.y, -camera.z);
        LevelRenderer.addChainedFilledBoxVertices(
                pose, fill, local.minX, local.minY, local.minZ, local.maxX, local.maxY, local.maxZ,
                0.95F, 0.72F, 0.18F, on ? 0.28F : 0.06F);
        buffers.endBatch(RenderType.debugFilledBox());
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        drawBox(pose, lines, box, camera, 1.0F, 0.78F, 0.2F, alpha);
        drawBox(pose, lines, box.inflate(0.06D), camera, 1.0F, 0.92F, 0.45F, alpha * 0.7F);
        if (WrightsClientState.portGlowLine && WrightsClientState.portGlowAnchor != null) {
            drawGuide(pose, lines, camera, new AABB(WrightsClientState.portGlowAnchor), new AABB(WrightsClientState.portGlowPos), 1.0F, 0.78F, 0.2F, alpha);
        }
        buffers.endBatch(RenderType.lines());
    }

    private static void drawMarkedPorts(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        if (WrightsClientState.markedPorts.isEmpty() || minecraft.level == null || minecraft.player == null || WrightsClientState.placedPorts.isEmpty()) {
            return;
        }
        String here = minecraft.level.dimension().location().toString();
        float pulse = 0.65F + 0.35F * (float) Math.sin(System.currentTimeMillis() / 180.0D);
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        boolean any = false;
        AABB body = minecraft.player.getBoundingBox();
        for (BlueprintPayloads.PlacedPort port : WrightsClientState.placedPorts) {
            if (!here.equals(port.dimension()) || !WrightsClientState.portMarked(port.dimension(), port.pos())) {
                continue;
            }
            drawBox(pose, lines, WrightportBounds.cube(port.pos()), camera, 0.30F, 0.92F, 0.42F, pulse);
            AABB block = new AABB(port.pos()).inflate(0.12D);
            drawBox(pose, lines, block, camera, 0.55F, 1.0F, 0.62F, 1.0F);
            drawBox(pose, lines, block.inflate(0.08D), camera, 0.85F, 1.0F, 0.55F, pulse);
            drawGuide(pose, lines, camera, body, new AABB(port.pos()), 0.45F, 1.0F, 0.55F, pulse);
                any = true;
        }
        if (any) {
            buffers.endBatch(RenderType.lines());
        }
    }

    /** A blinking box and a guide line on each highlighted wright, including one whose flyer is already gone. */
    private static void drawMarkedWrights(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        if (WrightsClientState.markedWrights.isEmpty() || minecraft.level == null || minecraft.player == null) {
            return;
        }
        String here = minecraft.level.dimension().location().toString();
        boolean on = (System.currentTimeMillis() / 180L) % 2L == 0L;
        float alpha = on ? 1.0F : 0.2F;
        VertexConsumer fill = buffers.getBuffer(RenderType.debugFilledBox());
        boolean filled = false;
        for (UUID unit : WrightsClientState.markedWrights) {
            BlueprintPayloads.WrightSpot spot = WrightsClientState.wrightSpot(unit);
            if (spot == null || spot.pos() == null || !here.equals(spot.dimension())) {
                continue;
            }
            AABB box = new AABB(spot.pos()).inflate(0.12D);
            AABB local = box.move(-camera.x, -camera.y, -camera.z);
            LevelRenderer.addChainedFilledBoxVertices(
                    pose, fill, local.minX, local.minY, local.minZ, local.maxX, local.maxY, local.maxZ,
                    0.95F, 0.82F, 0.28F, on ? 0.28F : 0.06F);
            filled = true;
        }
        buffers.endBatch(RenderType.debugFilledBox());
        if (!filled) {
            return;
        }
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        boolean any = false;
        AABB body = minecraft.player.getBoundingBox();
        for (UUID unit : WrightsClientState.markedWrights) {
            BlueprintPayloads.WrightSpot spot = WrightsClientState.wrightSpot(unit);
            if (spot == null || spot.pos() == null || !here.equals(spot.dimension())) {
                continue;
            }
            AABB box = new AABB(spot.pos()).inflate(0.12D);
            drawBox(pose, lines, box, camera, 0.98F, 0.86F, 0.32F, alpha);
            drawBox(pose, lines, box.inflate(0.08D), camera, 1.0F, 0.94F, 0.55F, alpha * 0.7F);
            drawGuide(pose, lines, camera, body, box, 0.98F, 0.86F, 0.32F, alpha);
            any = true;
        }
        if (any) {
        buffers.endBatch(RenderType.lines());
        }
    }

    private static boolean markedHere(BlueprintPayloads.JobLine job, String dimension) {
        return WrightsClientState.markedJobs.contains(job.id()) && dimension.equals(job.dimension());
    }

    private static AABB markedBox(BlueprintPayloads.JobLine job) {
        BlockPos origin = job.origin();
        return new AABB(
                origin.getX(),
                origin.getY(),
                origin.getZ(),
                origin.getX() + Math.max(1, job.sizeX()),
                origin.getY() + Math.max(1, job.sizeY()),
                origin.getZ() + Math.max(1, job.sizeZ())).inflate(0.04D);
    }

    private static void drawCapture(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera) {
        BlockPos first = WrightsClientState.cornerA;
        BlockPos second = WrightsClientState.cornerB;
        if (first == null && second == null) {
            return;
        }
        float pulse = 0.55F + 0.45F * (float) Math.sin(System.currentTimeMillis() / 220.0D);
        VertexConsumer fill = buffers.getBuffer(RenderType.debugFilledBox());
        if (first != null && second != null) {
            AABB box = selectionBox(first, second);
            AABB border = box.inflate(0.02D);
            float alpha = com.wrights.WrightsClientConfig.wallAlpha();
            if (alpha > 0.01F) {
                int rgb = com.wrights.WrightsClientConfig.wallRgb();
                AABB wall = border.move(-camera.x, -camera.y, -camera.z);
                LevelRenderer.addChainedFilledBoxVertices(
                        pose, fill, wall.minX, wall.minY, wall.minZ, wall.maxX, wall.maxY, wall.maxZ,
                        com.wrights.WrightsClientConfig.channel(rgb, 16),
                        com.wrights.WrightsClientConfig.channel(rgb, 8),
                        com.wrights.WrightsClientConfig.channel(rgb, 0),
                        alpha);
            }
            if (com.wrights.WrightsClientConfig.CORNER_MARKERS.get()) {
                drawCorners(pose, fill, box, camera, 1.0F, 0.72F, 0.25F);
            }
            buffers.endBatch(RenderType.debugFilledBox());
            int edge = com.wrights.WrightsClientConfig.edgeRgb();
            drawBox(pose, buffers.getBuffer(RenderType.lines()), border, camera,
                    com.wrights.WrightsClientConfig.channel(edge, 16),
                    com.wrights.WrightsClientConfig.channel(edge, 8),
                    com.wrights.WrightsClientConfig.channel(edge, 0),
                    pulse * com.wrights.WrightsClientConfig.edgeAlpha());
        } else {
            BlockPos only = first != null ? first : second;
            AABB box = new AABB(only.getX(), only.getY(), only.getZ(), only.getX() + 1.0D, only.getY() + 1.0D, only.getZ() + 1.0D);
            drawCorners(pose, fill, box, camera, 1.0F, 0.72F, 0.25F);
            buffers.endBatch(RenderType.debugFilledBox());
            drawBox(pose, buffers.getBuffer(RenderType.lines()), box, camera, 1.0F, 0.78F, 0.2F, pulse);
        }
        buffers.endBatch(RenderType.lines());
    }

    private static void drawCaptureGhosts(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        if (WrightsClientState.captureConcealed || minecraft.level == null) {
            return;
        }
        var ghosts = WrightsClientState.captureGhosts;
        BlockPos first = WrightsClientState.cornerA;
        BlockPos second = WrightsClientState.cornerB;
        if (ghosts.isEmpty() || first == null || second == null) {
            return;
        }
        BlockPos origin = com.wrights.blueprint.BoxEdits.min(first, second);
        prepare(ghosts.size());
        int count = 0;
        for (int i = 0; i < ghosts.size(); i++) {
            WrightsClientState.Ghost ghost = ghosts.get(i);
            double x = origin.getX() + ghost.x();
            double y = origin.getY() + ghost.y();
            double z = origin.getZ() + ghost.z();
            double dx = x + 0.5D - camera.x;
            double dy = y + 0.5D - camera.y;
            double dz = z + 0.5D - camera.z;
            double distance = dx * dx + dy * dy + dz * dz;
            if (distance > rangeSqr()) {
                continue;
            }
            BlockState state = Block.stateById(ghost.stateId());
            if (!ghostVisible(state)) {
                continue;
            }
            order[count] = i;
            distanceSq[count] = distance;
            count++;
        }
        int keep = Math.min(count, previewBudget());
        nearest(count, keep);
        BlockRenderDispatcher renderer = minecraft.getBlockRenderer();
        boolean any = false;
        for (int n = 0; n < keep; n++) {
            WrightsClientState.Ghost ghost = ghosts.get(order[n]);
            any = true;
            drawGhost(pose, buffers, renderer, camera, origin.getX() + ghost.x(), origin.getY() + ghost.y(), origin.getZ() + ghost.z(), Block.stateById(ghost.stateId()));
        }
        if (any) {
            buffers.endBatch();
        }
    }

    private static void drawPreview(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera) {
        BlockPos anchor = WrightsClientState.anchor;
        var level = Minecraft.getInstance().level;
        if (anchor == null || level == null) {
            return;
        }
        var active = WrightsClientState.activeCellsIn(level.dimension().location().toString());
        double range = rangeSqr();
        var ghosts = WrightsClientState.ghosts;
        prepare(ghosts.size());
        int count = 0;
        for (int i = 0; i < ghosts.size(); i++) {
            WrightsClientState.Ghost ghost = ghosts.get(i);
            if (outsideView(ghost)) {
                continue;
            }
            double x = anchor.getX() - WrightsClientState.pivotX + ghost.x();
            double y = anchor.getY() - WrightsClientState.pivotY + ghost.y();
            double z = anchor.getZ() - WrightsClientState.pivotZ + ghost.z();
            double dx = x + 0.5D - camera.x;
            double dy = y + 0.5D - camera.y;
            double dz = z + 0.5D - camera.z;
            double distance = dx * dx + dy * dy + dz * dz;
            if (distance > range) {
                continue;
            }
            BlockPos world = BlockPos.containing(x, y, z);
            if (active.contains(world.asLong()) || alreadyBuilt(world, ghost.stateId())) {
                continue;
            }
            BlockState state = Block.stateById(ghost.stateId());
            if (!ghostVisible(state)) {
                continue;
            }
            order[count] = i;
            distanceSq[count] = distance;
            count++;
        }
        int keep = Math.min(count, previewBudget());
        nearest(count, keep);
        BlockRenderDispatcher renderer = Minecraft.getInstance().getBlockRenderer();
        boolean any = false;
        for (int n = 0; n < keep; n++) {
            WrightsClientState.Ghost ghost = ghosts.get(order[n]);
            double x = anchor.getX() - WrightsClientState.pivotX + ghost.x();
            double y = anchor.getY() - WrightsClientState.pivotY + ghost.y();
            double z = anchor.getZ() - WrightsClientState.pivotZ + ghost.z();
            any = true;
            drawGhost(pose, buffers, renderer, camera, x, y, z, Block.stateById(ghost.stateId()));
        }
        if (any) {
            buffers.endBatch();
        }
        float pulse = 0.65F + 0.35F * (float) Math.sin(System.currentTimeMillis() / 260.0D);
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        AABB box = new AABB(
                anchor.getX() - WrightsClientState.pivotX,
                anchor.getY() - WrightsClientState.pivotY,
                anchor.getZ() - WrightsClientState.pivotZ,
                anchor.getX() - WrightsClientState.pivotX + WrightsClientState.viewX,
                anchor.getY() - WrightsClientState.pivotY + WrightsClientState.viewY,
                anchor.getZ() - WrightsClientState.pivotZ + WrightsClientState.viewZ);
        int place = com.wrights.WrightsClientConfig.placeEdgeRgb();
        float placeRed = com.wrights.WrightsClientConfig.channel(place, 16);
        float placeGreen = com.wrights.WrightsClientConfig.channel(place, 8);
        float placeBlue = com.wrights.WrightsClientConfig.channel(place, 0);
        drawBox(pose, lines, box, camera, placeRed, placeGreen, placeBlue, pulse);
        buffers.endBatch(RenderType.lines());
        int span = Math.max(WrightsClientState.viewX, Math.max(WrightsClientState.viewY, WrightsClientState.viewZ));
        drawAnchorMarker(pose, buffers, camera, anchor, Math.max(8, span));
    }

    private static void drawActiveBuilds(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft, boolean models) {
        if (WrightsClientState.activeBuilds.isEmpty() || minecraft.level == null) {
            return;
        }
        BlockRenderDispatcher renderer = minecraft.getBlockRenderer();
        boolean any = false;
        String here = minecraft.level.dimension().location().toString();
        if (models) {
            double range = rangeSqr();
            for (WrightsClientState.ActiveBuild build : WrightsClientState.activeBuilds.values()) {
                if (!build.dimension().isEmpty() && !build.dimension().equals(here)) {
                    continue;
                }
                if (build.mine()) {
                    continue;
                }
                var ghosts = build.ghosts();
                prepare(ghosts.size());
                int count = 0;
                for (int i = 0; i < ghosts.size(); i++) {
                    WrightsClientState.Ghost ghost = ghosts.get(i);
                    if (ghost.x() >= build.clipX() || ghost.y() >= build.clipY() || ghost.z() >= build.clipZ()) {
                        continue;
                    }
                    double x = build.origin().getX() + ghost.x() + 0.5D - camera.x;
                    double y = build.origin().getY() + ghost.y() + 0.5D - camera.y;
                    double z = build.origin().getZ() + ghost.z() + 0.5D - camera.z;
                    double distance = x * x + y * y + z * z;
                    if (distance > range || alreadyBuilt(build.origin().offset(ghost.x(), ghost.y(), ghost.z()), ghost.stateId())) {
                        continue;
                    }
                    order[count] = i;
                    distanceSq[count] = distance;
                    count++;
                }
                int keep = Math.min(count, previewBudget());
                nearest(count, keep);
                for (int n = 0; n < keep; n++) {
                    WrightsClientState.Ghost ghost = ghosts.get(order[n]);
                    BlockState state = Block.stateById(ghost.stateId());
                    if (!ghostVisible(state)) {
                        continue;
                    }
                    BlockPos world = build.origin().offset(ghost.x(), ghost.y(), ghost.z());
                    any = true;
                    drawGhost(pose, buffers, renderer, camera, world.getX(), world.getY(), world.getZ(), state);
                }
            }
        }
        if (any) {
            buffers.endBatch();
        }
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        boolean boxed = false;
        for (var entry : WrightsClientState.activeBuilds.entrySet()) {
            WrightsClientState.ActiveBuild build = entry.getValue();
            if (!build.dimension().isEmpty() && !build.dimension().equals(here)) {
                continue;
            }
            if (build.mine() || cellMarks(entry.getKey())) {
                continue;
            }
            BlockPos origin = build.origin();
            AABB box = new AABB(origin.getX(), origin.getY(), origin.getZ(), origin.getX() + build.clipX(), origin.getY() + build.clipY(), origin.getZ() + build.clipZ())
                    .inflate(0.015D);
            boolean queued = queuedBuild(entry.getKey());
            int rgb = queued ? com.wrights.WrightsClientConfig.queueEdgeRgb() : com.wrights.WrightsClientConfig.placeEdgeRgb();
            float pulse = 0.55F + 0.35F * (float) Math.sin(System.currentTimeMillis() / 280.0D);
            drawBox(pose, lines, box, camera,
                    com.wrights.WrightsClientConfig.channel(rgb, 16),
                    com.wrights.WrightsClientConfig.channel(rgb, 8),
                    com.wrights.WrightsClientConfig.channel(rgb, 0),
                    (queued ? 0.9F : 0.45F) * pulse);
            boxed = true;
        }
        if (boxed) {
            buffers.endBatch(RenderType.lines());
        }
        for (var entry : WrightsClientState.activeBuilds.entrySet()) {
            WrightsClientState.ActiveBuild build = entry.getValue();
            if (build.mine() || (!build.dimension().isEmpty() && !build.dimension().equals(here))) {
                continue;
            }
            BlockPos pin = shownJobPin(entry.getKey());
            if (pin != null) {
                drawAnchorMarker(pose, buffers, camera, pin);
            }
        }
    }

    /**
     * The blue pin a job hologram shows, or null for none. Only a live job with a real anchor gets one:
     * a mirror job's anchor is just the corner of the box around its copies, and a finished job has no
     * anchor left to move. Info mode asks the same thing, so every pin drawn can be named.
     */
    static BlockPos shownJobPin(java.util.UUID id) {
        for (com.wrights.network.BlueprintPayloads.JobLine job : WrightsClientState.jobs) {
            if (!job.id().equals(id)) {
                continue;
            }
            if (job.anchor() == null || job.finished() || job.cellMarks()) {
                return null;
            }
            return job.anchor();
        }
        return null;
    }

    private static boolean cellMarks(java.util.UUID id) {
        for (com.wrights.network.BlueprintPayloads.JobLine job : WrightsClientState.jobs) {
            if (job.id().equals(id)) {
                return job.cellMarks();
            }
        }
        return false;
    }

    private static boolean queuedBuild(java.util.UUID id) {
        for (com.wrights.network.BlueprintPayloads.JobLine job : WrightsClientState.jobs) {
            if (job.id().equals(id)) {
                return job.queued();
            }
        }
        return false;
    }

    private static boolean alreadyBuilt(BlockPos pos, int stateId) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !minecraft.level.isLoaded(pos)) {
            return false;
        }
        return minecraft.level.getBlockState(pos).getBlock() == Block.stateById(stateId).getBlock();
    }

    private static boolean outsideView(WrightsClientState.Ghost ghost) {
        return ghost.x() >= WrightsClientState.viewX || ghost.y() >= WrightsClientState.viewY || ghost.z() >= WrightsClientState.viewZ;
    }

    private static void drawCorners(PoseStack pose, VertexConsumer fill, AABB box, Vec3 camera, float red, float green, float blue) {
        AABB local = box.move(-camera.x, -camera.y, -camera.z);
        double out = 0.06D;
        double size = 0.24D;
        double[] xs = {local.minX - out, local.maxX + out - size};
        double[] ys = {local.minY - out, local.maxY + out - size};
        double[] zs = {local.minZ - out, local.maxZ + out - size};
        for (double x : xs) {
            for (double y : ys) {
                for (double z : zs) {
                    LevelRenderer.addChainedFilledBoxVertices(pose, fill, x, y, z, x + size, y + size, z + size, red, green, blue, 0.95F);
                }
            }
        }
    }

    private static AABB selectionBox(BlockPos first, BlockPos second) {
        return new AABB(
                Math.min(first.getX(), second.getX()),
                Math.min(first.getY(), second.getY()),
                Math.min(first.getZ(), second.getZ()),
                Math.max(first.getX(), second.getX()) + 1.0D,
                Math.max(first.getY(), second.getY()) + 1.0D,
                Math.max(first.getZ(), second.getZ()) + 1.0D);
    }

    private static void drawBox(PoseStack pose, VertexConsumer lines, AABB box, Vec3 camera, float red, float green, float blue, float alpha) {
        double x0 = box.minX;
        double y0 = box.minY;
        double z0 = box.minZ;
        double x1 = box.maxX;
        double y1 = box.maxY;
        double z1 = box.maxZ;
        edge(pose, lines, camera, x0, y0, z0, x1, y0, z0, red, green, blue, alpha);
        edge(pose, lines, camera, x1, y0, z0, x1, y0, z1, red, green, blue, alpha);
        edge(pose, lines, camera, x1, y0, z1, x0, y0, z1, red, green, blue, alpha);
        edge(pose, lines, camera, x0, y0, z1, x0, y0, z0, red, green, blue, alpha);
        edge(pose, lines, camera, x0, y1, z0, x1, y1, z0, red, green, blue, alpha);
        edge(pose, lines, camera, x1, y1, z0, x1, y1, z1, red, green, blue, alpha);
        edge(pose, lines, camera, x1, y1, z1, x0, y1, z1, red, green, blue, alpha);
        edge(pose, lines, camera, x0, y1, z1, x0, y1, z0, red, green, blue, alpha);
        edge(pose, lines, camera, x0, y0, z0, x0, y1, z0, red, green, blue, alpha);
        edge(pose, lines, camera, x1, y0, z0, x1, y1, z0, red, green, blue, alpha);
        edge(pose, lines, camera, x1, y0, z1, x1, y1, z1, red, green, blue, alpha);
        edge(pose, lines, camera, x0, y0, z1, x0, y1, z1, red, green, blue, alpha);
    }

    /** Draws one box edge, cutting it off just in front of the camera so standing close does not hide it. */
    private static void edge(PoseStack pose, VertexConsumer lines, Vec3 camera, double x1, double y1, double z1, double x2, double y2, double z2, float red, float green, float blue, float alpha) {
        double ax = x1 - camera.x;
        double ay = y1 - camera.y;
        double az = z1 - camera.z;
        double bx = x2 - camera.x;
        double by = y2 - camera.y;
        double bz = z2 - camera.z;
        double da = ax * viewLook.x + ay * viewLook.y + az * viewLook.z;
        double db = bx * viewLook.x + by * viewLook.y + bz * viewLook.z;
        boolean inA = da >= EDGE_NEAR;
        boolean inB = db >= EDGE_NEAR;
        if (!inA && !inB) {
            return;
        }
        if (inA && inB) {
            drawLine(pose, lines, camera, new Vec3(x1, y1, z1), new Vec3(x2, y2, z2), red, green, blue, alpha);
            return;
        }
        double span = db - da;
        if (Math.abs(span) < 1.0E-6D) {
            return;
        }
        double t = Mth.clamp((EDGE_NEAR - da) / span, 0.0D, 1.0D);
        double hx = x1 + (x2 - x1) * t;
        double hy = y1 + (y2 - y1) * t;
        double hz = z1 + (z2 - z1) * t;
        if (inA) {
            drawLine(pose, lines, camera, new Vec3(x1, y1, z1), new Vec3(hx, hy, hz), red, green, blue, alpha);
        } else {
            drawLine(pose, lines, camera, new Vec3(hx, hy, hz), new Vec3(x2, y2, z2), red, green, blue, alpha);
        }
    }

    private static void drawMirrorAnchorGlow(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        if (!WrightsClientState.mirrorGlowing() || minecraft.level == null || minecraft.player == null) {
            return;
        }
        if (!minecraft.level.dimension().location().toString().equals(WrightsClientState.mirrorGlowDim)) {
            return;
        }
        BlockPos pos = WrightsClientState.mirrorGlowPos;
        if (pos == null) {
            return;
        }
        drawWorldAnchorSolid(pose, buffers, camera, pos);
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        drawGuide(
                pose,
                lines,
                camera,
                minecraft.player.getBoundingBox(),
                new AABB(pos),
                WrightsUi.anchorR(),
                WrightsUi.anchorG(),
                WrightsUi.anchorB(),
                1.0F);
        buffers.endBatch(RenderType.lines());
    }

    private static void drawShapeAnchorGlow(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        if (!WrightsClientState.shapeGlowing() || minecraft.level == null || minecraft.player == null) {
            return;
        }
        if (!minecraft.level.dimension().location().toString().equals(WrightsClientState.shapeGlowDim)) {
            return;
        }
        BlockPos pos = WrightsClientState.shapeGlowPos;
        if (pos == null) {
            return;
        }
        drawWorldAnchorSolid(pose, buffers, camera, pos);
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        drawGuide(
                pose,
                lines,
                camera,
                minecraft.player.getBoundingBox(),
                new AABB(pos),
                WrightsUi.anchorR(),
                WrightsUi.anchorG(),
                WrightsUi.anchorB(),
                1.0F);
        buffers.endBatch(RenderType.lines());
    }

    /** Solid fill + wire cross for the look/anchor tweak glow in the world (menu preview stays wire-only). */
    private static void drawWorldAnchorSolid(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, BlockPos block) {
        if (block == null) {
            return;
        }
        float ar = WrightsUi.anchorR();
        float ag = WrightsUi.anchorG();
        float ab = WrightsUi.anchorB();
        AABB cell = new AABB(block).inflate(0.02D);
        AABB local = cell.move(-camera.x, -camera.y, -camera.z);
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        VertexConsumer fill = buffers.getBuffer(RenderType.debugFilledBox());
        LevelRenderer.addChainedFilledBoxVertices(
                pose, fill, local.minX, local.minY, local.minZ, local.maxX, local.maxY, local.maxZ,
                ar, ag, ab, 0.55F);
        buffers.endBatch(RenderType.debugFilledBox());
        drawAnchorMarker(pose, buffers, camera, block);
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
    }

    /** A solid guide from the face it leaves to the face it arrives on. */
    private static void drawGuide(PoseStack pose, VertexConsumer lines, Vec3 camera, AABB fromBox, AABB toBox, float red, float green, float blue, float alpha) {
        Vec3 fromCenter = fromBox.getCenter();
        Vec3 toCenter = toBox.getCenter();
        drawLine(pose, lines, camera, faceCenter(fromBox, toCenter), faceCenter(toBox, fromCenter), red, green, blue, alpha);
    }

    /** Center of the side the line crosses on its way toward the other point. */
    private static Vec3 faceCenter(AABB box, Vec3 toward) {
        Vec3 center = box.getCenter();
        double dx = toward.x - center.x;
        double dy = toward.y - center.y;
        double dz = toward.z - center.z;
        double ax = Math.abs(dx);
        double ay = Math.abs(dy);
        double az = Math.abs(dz);
        double tx = ax < 1.0E-6D ? Double.POSITIVE_INFINITY : (box.maxX - box.minX) * 0.5D / ax;
        double ty = ay < 1.0E-6D ? Double.POSITIVE_INFINITY : (box.maxY - box.minY) * 0.5D / ay;
        double tz = az < 1.0E-6D ? Double.POSITIVE_INFINITY : (box.maxZ - box.minZ) * 0.5D / az;
        if (tx <= ty && tx <= tz) {
            return new Vec3(dx >= 0.0D ? box.maxX : box.minX, center.y, center.z);
        }
        if (ty <= tz) {
            return new Vec3(center.x, dy >= 0.0D ? box.maxY : box.minY, center.z);
        }
        return new Vec3(center.x, center.y, dz >= 0.0D ? box.maxZ : box.minZ);
    }

    private static void drawLine(PoseStack pose, VertexConsumer lines, Vec3 camera, Vec3 from, Vec3 to, float red, float green, float blue, float alpha) {
        float x1 = (float) (from.x - camera.x);
        float y1 = (float) (from.y - camera.y);
        float z1 = (float) (from.z - camera.z);
        float x2 = (float) (to.x - camera.x);
        float y2 = (float) (to.y - camera.y);
        float z2 = (float) (to.z - camera.z);
        float dx = x2 - x1;
        float dy = y2 - y1;
        float dz = z2 - z1;
        float length = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 1.0E-4F) {
            return;
        }
        dx /= length;
        dy /= length;
        dz /= length;
        PoseStack.Pose last = pose.last();
        lines.addVertex(last, x1, y1, z1).setColor(red, green, blue, alpha).setNormal(last, dx, dy, dz);
        lines.addVertex(last, x2, y2, z2).setColor(red, green, blue, alpha).setNormal(last, dx, dy, dz);
    }

    private static void drawGhost(PoseStack pose, MultiBufferSource buffers, BlockRenderDispatcher renderer, Vec3 camera, double x, double y, double z, BlockState state) {
        float alpha = com.wrights.WrightsClientConfig.ghostAlpha();
        if (alpha <= 0.004F) {
            return;
        }
        pose.pushPose();
        // 90% of a block, sitting in the middle of the cell.
        float inset = 0.05F;
        pose.translate(x - camera.x + inset, y - camera.y + inset, z - camera.z + inset);
        pose.scale(0.9F, 0.9F, 0.9F);
        MultiBufferSource output = buffers;
        if (alpha < 0.996F && buffers instanceof MultiBufferSource.BufferSource source) {
            int packed = Math.round(alpha * 255.0F);
            output = type -> new GhostConsumer(source.getBuffer(ghostLayer(type)), packed);
        }
        if (state.getBlock() instanceof LiquidBlock) {
            BlueprintModelView.renderFluid(pose, output, state);
        } else {
        renderer.renderSingleBlock(state, pose, output, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                        net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null);
        }
        pose.popPose();
    }

    /**
     * A cell gets a ghost when a block will be placed there.
     * Bridge without Replace only fills air and fluids. Shape and To me also replace grass and other replaceable blocks unless void is on, which replaces solids too.
     */
    private static boolean receivesBlock(BlockState world, boolean replace, boolean bridge) {
        if (world == null || world.isAir()) {
            return true;
        }
        if (replace) {
            return true;
        }
        if (bridge) {
            return !world.getFluidState().isEmpty() && world.canBeReplaced();
        }
        return world.canBeReplaced();
    }

    /** Source water and lava have no block model, but the preview still draws them. */
    private static boolean ghostVisible(BlockState state) {
        if (state.isAir()) {
            return false;
        }
        if (state.getBlock() instanceof LiquidBlock) {
            return true;
        }
        return state.getRenderShape() != RenderShape.INVISIBLE;
    }

    private static void prepare(int needed) {
        if (order.length >= needed) {
            return;
        }
        int size = Math.max(needed, 256);
        order = new int[size];
        distanceSq = new double[size];
    }

    private static void nearest(int count, int keep) {
        if (keep <= 0 || keep >= count) {
            return;
        }
        // Keep the `keep` nearest: quickselect around index keep-1.
        selectNearest(0, count - 1, keep - 1);
    }

    private static void selectNearest(int left, int right, int keep) {
        while (left < right) {
            int mid = partition(left, right);
            if (mid == keep) {
                return;
            }
            if (mid > keep) {
                right = mid - 1;
            } else {
                left = mid + 1;
            }
        }
    }

    private static int partition(int left, int right) {
        int pivot = left + ((right - left) >>> 1);
        swap(pivot, right);
        double value = distanceSq[right];
        int store = left;
        for (int index = left; index < right; index++) {
            if (distanceSq[index] < value) {
                swap(store, index);
                store++;
            }
        }
        swap(store, right);
        return store;
    }

    private static void swap(int first, int second) {
        int index = order[first];
        order[first] = order[second];
        order[second] = index;
        double distance = distanceSq[first];
        distanceSq[first] = distanceSq[second];
        distanceSq[second] = distance;
    }

    /**
     * Ordinary blocks share the block atlas, so they can fade on the translucent layer.
     * Chests, shulkers, beds, banners and pots use their own atlas; drawing those UVs on the block atlas shows a collage of item sprites.
     */
    private static RenderType ghostLayer(RenderType type) {
        if (usesBlockAtlas(type)) {
            return RenderType.translucent();
        }
        if (type == Sheets.chestSheet()) {
            return RenderType.entityTranslucentCull(Sheets.CHEST_SHEET);
        }
        if (type == Sheets.shulkerBoxSheet()) {
            return RenderType.entityTranslucent(Sheets.SHULKER_SHEET);
        }
        if (type == Sheets.signSheet()) {
            return RenderType.entityTranslucent(Sheets.SIGN_SHEET);
        }
        if (type == Sheets.bedSheet()) {
            return RenderType.entityTranslucentCull(Sheets.BED_SHEET);
        }
        if (type == Sheets.bannerSheet() || type == RenderType.entitySolid(Sheets.BANNER_SHEET)) {
            return RenderType.entityTranslucent(Sheets.BANNER_SHEET);
        }
        if (type == RenderType.entitySolid(Sheets.DECORATED_POT_SHEET)) {
            return RenderType.entityTranslucentCull(Sheets.DECORATED_POT_SHEET);
        }
        return type;
    }

    private static boolean usesBlockAtlas(RenderType type) {
        return type == RenderType.solid()
                || type == RenderType.cutout()
                || type == RenderType.cutoutMipped()
                || type == RenderType.translucent()
                || type == RenderType.tripwire()
                || type == Sheets.solidBlockSheet()
                || type == Sheets.cutoutBlockSheet()
                || type == Sheets.translucentCullBlockSheet()
                || type == Sheets.translucentItemSheet()
                || type == RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
    }

    private static final class GhostConsumer implements VertexConsumer {
        private final VertexConsumer delegate;
        private final int alpha;

        private GhostConsumer(VertexConsumer delegate, int alpha) {
            this.delegate = delegate;
            this.alpha = alpha;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            delegate.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int ignored) {
            delegate.setColor(red, green, blue, alpha);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            delegate.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            delegate.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            delegate.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            delegate.setNormal(x, y, z);
            return this;
        }
    }
}
