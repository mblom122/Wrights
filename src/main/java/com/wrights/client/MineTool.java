package com.wrights.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;
import com.wrights.blueprint.MineBoxes;
import com.wrights.blueprint.MirrorLaunch;
import com.wrights.item.ControllerItem;
import com.wrights.item.ControllerModules;
import com.wrights.network.BlueprintPayloads;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/**
 * Mining mode on the controller. Two groups of modes:
 * <ul>
 * <li>Dig: Quarry digs a box into the face you aim at; Tunnel keeps a tunnel open in front of you while
 * it is switched on; Stairs down and Stairs up dig a staircase from your feet.</li>
 * <li>Ores (needs a Scanning module): Scan marks the ores around you; Mine ores sends wrights to what is marked.</li>
 * </ul>
 * Shift+right-click opens the quick settings for the mode you are in.
 */
public final class MineTool {
    public static final int QUARRY = BlueprintPayloads.MineArea.QUARRY;
    /** Tunnel. Was called Dig with me; the saved number is the same. */
    public static final int TUNNEL = BlueprintPayloads.MineArea.DIG;
    /** Scan for ores. Saved as 2, the old Find ores, so an old setting lands here. */
    public static final int SCAN = 2;
    public static final int MINE_ORES = 3;
    public static final int STAIRS_DOWN = 4;
    public static final int STAIRS_UP = 5;

    /** Shift+scroll order: the Dig group, then the Ores group. */
    private static final int[] ORDER = {QUARRY, TUNNEL, STAIRS_DOWN, STAIRS_UP, SCAN, MINE_ORES};

    /** Tunnel is switched on. Right-click toggles it while that mode is selected. */
    public static boolean digActive;
    /** The next right-click on a chest binds it as the drop chest. Set from the quick settings. */
    public static boolean bindAim;
    private static int digCooldown;
    /** Blocks already asked for, and the game tick after which they may be asked for again. */
    private static final Map<Long, Long> SENT = new HashMap<>();
    /** Ticks a block stays in {@link #SENT}. Long enough for a wright to reach it, short enough to retry a refusal. */
    private static final long RESEND_TICKS = 100L;
    /** Clicks closer together than this are one held click. */
    private static final long CLICK_GAP_TICKS = 6L;
    private static long lastClick = Long.MIN_VALUE / 2;

    private MineTool() {
    }

    public static boolean active() {
        return WrightsClientState.mode == WrightsClientState.Mode.MINE;
    }

    /** True when the held controller can scan: a Scanning module is fitted, or it is the Creative Controller. */
    public static boolean scannerReady() {
        Minecraft minecraft = Minecraft.getInstance();
        return WrightsConfig.allowScan() && ControllerModules.scanner(minecraft.player)
                && Research.has(minecraft.player, ResearchNode.SCANNING);
    }

    /** Why the Ores modes are out of reach, or null when the controller can scan. */
    public static String oresLockedKey() {
        if (scannerReady()) {
            return null;
        }
        if (!WrightsConfig.allowScan()) {
            return "message.wrights.feature_off";
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (!Research.has(minecraft.player, ResearchNode.SCANNING)) {
            return "hud.wrights.mine_ores_need_research";
        }
        return "hud.wrights.mine_ores_need_module";
    }

    /** The mode in use. The Ores modes fall back to Quarry while the controller has no scanner. */
    public static int style() {
        int style = WrightsClientConfig.mineStyle();
        return oreStyle(style) && !scannerReady() ? QUARRY : style;
    }

    public static boolean oreStyle(int style) {
        return style == SCAN || style == MINE_ORES;
    }

    /** Tunnel is selected. */
    public static boolean dig() {
        return style() == TUNNEL;
    }

    public static boolean stairs() {
        int style = style();
        return style == STAIRS_DOWN || style == STAIRS_UP;
    }

    /** Scan or Mine ores is selected. */
    public static boolean ores() {
        return oreStyle(style());
    }

    public static boolean scan() {
        return style() == SCAN;
    }

    public static String styleKey() {
        return styleKey(style());
    }

    public static String styleKey(int style) {
        return switch (style) {
            case TUNNEL -> "hud.wrights.mine_dig";
            case SCAN -> "hud.wrights.mine_scan";
            case MINE_ORES -> "hud.wrights.mine_ores";
            case STAIRS_DOWN -> "hud.wrights.mine_stairs_down";
            case STAIRS_UP -> "hud.wrights.mine_stairs_up";
            default -> "hud.wrights.mine_quarry";
        };
    }

    /** Leaving the mode or putting the controller away always stops the tunnel. */
    public static void stop() {
        digActive = false;
        digCooldown = 0;
        bindAim = false;
        SENT.clear();
    }

    /** The modes Shift+scroll can land on, in list order. The Ores modes only while the controller can scan. */
    public static int[] order() {
        if (scannerReady()) {
            return ORDER;
        }
        int[] dig = new int[ORDER.length - 2];
        int n = 0;
        for (int style : ORDER) {
            if (!oreStyle(style)) {
                dig[n++] = style;
            }
        }
        return dig;
    }

    /**
     * Shift+scroll inside Mining: the next mode in {@link #order()}. Returns false, and changes nothing,
     * at either end of the list, so the scroll can go on into the next main mode.
     */
    public static boolean step(int direction) {
        int[] order = order();
        int at = indexOf(order, style());
        int next = at + direction;
        if (at < 0 || next < 0 || next >= order.length) {
            return false;
        }
        choose(order[next]);
        return true;
    }

    /** Land on the first mode ({@code first}) or the last one, as Shift+scroll does when entering Mining. */
    public static void enterAt(boolean first) {
        int[] order = order();
        WrightsClientConfig.setMineStyle(order[first ? 0 : order.length - 1]);
    }

    /** Pick a mode, as a Shift+scroll or a click in the quick settings does. */
    public static void choose(int style) {
        if (oreStyle(style) && !scannerReady()) {
            return;
        }
        WrightsClientConfig.setMineStyle(style);
        bindAim = false;
        WrightsClientState.mainPicker = false;
        WrightsClientState.styleHudTicks = WrightsClientState.STYLE_HUD_TICKS;
        WrightsClientState.styleAnnounce = true;
    }

    private static int indexOf(int[] order, int style) {
        for (int i = 0; i < order.length; i++) {
            if (order[i] == style) {
                return i;
            }
        }
        return -1;
    }

    /** Ctrl+scroll: Quarry depth, how far ahead Tunnel clears, how many Stairs steps, or the Mine ores tunnel on and off. */
    public static void scroll(int step) {
        switch (style()) {
            // Up is on and down is off, so a fast scroll does not flicker between the two.
            case MINE_ORES -> WrightsClientConfig.setOreTunnel(step > 0);
            case TUNNEL -> WrightsClientConfig.setDigAhead(WrightsClientConfig.digAhead() + step);
            case STAIRS_DOWN, STAIRS_UP -> WrightsClientConfig.setStairsSteps(WrightsClientConfig.stairsSteps() + step);
            case SCAN -> {
            }
            default -> WrightsClientConfig.setMineDepth(WrightsClientConfig.mineDepth() + step);
        }
    }

    /**
     * The Quarry box for the block under the crosshair, or null when nothing is aimed at.
     * Width and height span the aimed face; depth runs into it.
     */
    public static int[] quarryBox(Player player) {
        BlockHitResult hit = WrightsClientState.lookHit();
        if (player == null || hit == null) {
            return null;
        }
        BlockPos at = hit.getBlockPos();
        Direction face = hit.getDirection();
        Direction into = face.getOpposite();
        Direction wide;
        Direction tall;
        if (face.getAxis() == Direction.Axis.Y) {
            // Floor or ceiling: width runs to your right, height runs away from you.
            Direction forward = player.getDirection();
            wide = forward.getClockWise();
            tall = forward;
        } else {
            wide = face.getClockWise();
            tall = Direction.UP;
        }
        return MineBoxes.quarry(
                at.getX(), at.getY(), at.getZ(),
                into.getStepX(), into.getStepY(), into.getStepZ(),
                wide.getStepX(), wide.getStepY(), wide.getStepZ(),
                tall.getStepX(), tall.getStepY(), tall.getStepZ(),
                WrightsClientConfig.mineWidth(),
                WrightsClientConfig.mineHeight(),
                WrightsClientConfig.mineDepth());
    }

    /** The tunnel stretch in front of the player right now. */
    public static int[] digBox(Player player) {
        if (player == null) {
            return null;
        }
        BlockPos feet = player.blockPosition();
        Direction forward = player.getDirection();
        return MineBoxes.dig(
                feet.getX(), feet.getY(), feet.getZ(),
                forward.getStepX(), forward.getStepZ(),
                WrightsClientConfig.digWidth(),
                WrightsClientConfig.digHeight(),
                WrightsClientConfig.digAhead());
    }

    /** The step columns a Stairs click would dig from where the player stands. */
    public static List<int[]> stairsColumns(Player player) {
        if (player == null) {
            return List.of();
        }
        BlockPos feet = player.blockPosition();
        Direction forward = player.getDirection();
        return MineBoxes.stairs(
                feet.getX(), feet.getY(), feet.getZ(),
                forward.getStepX(), forward.getStepZ(),
                WrightsClientConfig.stairsWidth(),
                WrightsClientConfig.stairsHeight(),
                WrightsClientConfig.stairsSteps(),
                style() == STAIRS_UP);
    }

    /** The boxes the outline should show for the selected mode. The Ores modes have none: the ore marks are their preview. */
    public static List<int[]> previewBoxes(Player player) {
        int[] box = switch (style()) {
            case TUNNEL -> digBox(player);
            case QUARRY -> quarryBox(player);
            default -> null;
        };
        if (box != null) {
            return List.of(box);
        }
        return stairs() ? stairsColumns(player) : List.of();
    }

    /** One box around the whole preview, for the size line on the HUD. Null when there is nothing to dig. */
    public static int[] previewBox(Player player) {
        return MineBoxes.bounds(previewBoxes(player));
    }

    /** Blocks the preview holds at most (every cell of every box), for the cap check. */
    public static long previewCells(Player player) {
        long cells = 0L;
        for (int[] box : previewBoxes(player)) {
            cells += MineBoxes.volume(box);
        }
        return cells;
    }

    /** Right-click in Mining: bind the drop chest when asked to, otherwise do what the mode does. */
    public static void click(Player player) {
        if (player == null || !ControllerItem.isHeld(player)) {
            return;
        }
        // The game repeats a held right-click every 4 ticks. Without this a slow click would
        // switch Tunnel on and straight off again, or ask for the same Quarry twice.
        long now = player.level().getGameTime();
        boolean repeat = now - lastClick < CLICK_GAP_TICKS && now >= lastClick;
        lastClick = now;
        if (repeat) {
            return;
        }
        if (bindAim) {
            bindAim = false;
            Minecraft minecraft = Minecraft.getInstance();
            BlockPos aim = SelectionRenderer.supplyTarget(minecraft);
            if (aim != null && minecraft.level != null && SelectionRenderer.isSupplyContainer(minecraft.level, aim)) {
                WrightsClientState.finishSupplyBind(aim);
                player.displayClientMessage(Component.translatable("message.wrights.mine_chest_bound", aim.getX(), aim.getY(), aim.getZ()), true);
            } else {
                player.displayClientMessage(Component.translatable("message.wrights.supply_not_container"), true);
            }
            return;
        }
        if (!WrightsConfig.allowMining()) {
            player.displayClientMessage(Component.translatable("message.wrights.feature_off"), true);
            return;
        }
        if (!Research.has(player, ResearchNode.MINING)) {
            player.displayClientMessage(Research.needs(ResearchNode.MINING).copy().withStyle(ChatFormatting.RED), true);
            return;
        }
        switch (style()) {
            case SCAN -> PacketDistributor.sendToServer(new BlueprintPayloads.ScanOres());
            case MINE_ORES -> clickMineOres(player);
            case TUNNEL -> toggleTunnel(player);
            case STAIRS_DOWN, STAIRS_UP -> clickStairs(player);
            default -> clickQuarry(player);
        }
    }

    private static void clickMineOres(Player player) {
        if (OreMap.count() == 0) {
            player.displayClientMessage(Component.translatable("message.wrights.ores_scan_first"), true);
            return;
        }
        long[] vein = OreMap.targetCells();
        if (vein.length == 0) {
            player.displayClientMessage(Component.translatable("message.wrights.ores_out_of_reach"), true);
            return;
        }
        if (OreMap.targetMining()) {
            player.displayClientMessage(Component.translatable("message.wrights.ores_already"), true);
            return;
        }
        PacketDistributor.sendToServer(new BlueprintPayloads.MineOres(
                vein,
                WrightsClientConfig.oreTunnel(),
                WrightsClientConfig.mineVoid(),
                WrightsClientConfig.droneCountFor(false),
                // Always queued: a second vein waits for the wrights on the first instead of being refused.
                true));
    }

    private static void toggleTunnel(Player player) {
        digActive = !digActive;
        digCooldown = 0;
        SENT.clear();
        Component state = Component.translatable(digActive ? "hud.wrights.mine_dig_state_on" : "hud.wrights.mine_dig_state_off")
                .withStyle(digActive ? ChatFormatting.GREEN : ChatFormatting.RED);
        player.displayClientMessage(
                Component.translatable("message.wrights.mine_dig_toggle", state, WrightsClientConfig.digAhead()),
                true);
    }

    private static void clickStairs(Player player) {
        int cap = WrightsConfig.maxMineBlocks();
        if (previewCells(player) > cap) {
            player.displayClientMessage(Component.translatable("message.wrights.mine_too_big", cap), true);
            return;
        }
        Direction forward = player.getDirection();
        PacketDistributor.sendToServer(new BlueprintPayloads.MineStairs(
                player.blockPosition(),
                forward.getStepX(),
                forward.getStepZ(),
                WrightsClientConfig.stairsWidth(),
                WrightsClientConfig.stairsHeight(),
                WrightsClientConfig.stairsSteps(),
                style() == STAIRS_UP,
                WrightsClientConfig.mineVoid(),
                WrightsClientConfig.droneCountFor(false),
                WrightsClientConfig.QUEUE_JOBS.get()));
    }

    private static void clickQuarry(Player player) {
        int[] box = quarryBox(player);
        if (box == null) {
            player.displayClientMessage(Component.translatable("message.wrights.mine_look"), true);
            return;
        }
        int cap = WrightsConfig.maxMineBlocks();
        if (!MineBoxes.fits(box, WrightsConfig.MAX_MINE_AXIS, cap)) {
            player.displayClientMessage(Component.translatable("message.wrights.mine_too_big", cap), true);
            return;
        }
        send(box, QUARRY);
    }

    /** Runs every client tick while the controller is held. */
    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (!active() || !dig() || minecraft.player == null || minecraft.level == null
                || !ControllerItem.isHeld(minecraft.player) || !WrightsConfig.allowMining()
                || !Research.has(minecraft.player, ResearchNode.MINING)) {
            if (digActive || !SENT.isEmpty()) {
                digActive = false;
                digCooldown = 0;
                SENT.clear();
            }
            if (bindAim && (!active() || minecraft.player == null || !ControllerItem.isHeld(minecraft.player))) {
                bindAim = false;
            }
            return;
        }
        if (!digActive) {
            return;
        }
        if (digCooldown > 0) {
            digCooldown--;
            return;
        }
        int[] box = digBox(minecraft.player);
        long now = minecraft.level.getGameTime();
        if (box == null || !fresh(minecraft.level, box, now)) {
            digCooldown = 2;
            return;
        }
        send(box, TUNNEL);
        remember(minecraft.level, box, now);
        // A short pause lets you walk a couple of blocks, so each job is a stretch rather than a single slice.
        digCooldown = 8;
    }

    private static void send(int[] box, int style) {
        PacketDistributor.sendToServer(new BlueprintPayloads.MineArea(
                new BlockPos(box[0], box[1], box[2]),
                new BlockPos(box[3], box[4], box[5]),
                style,
                WrightsClientConfig.mineVoid(),
                WrightsClientConfig.droneCountFor(false),
                WrightsClientConfig.QUEUE_JOBS.get()));
    }

    /** True when the box holds a block wrights can mine that has not been asked for lately. */
    private static boolean fresh(Level level, int[] box, long now) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = box[4]; y >= box[1]; y--) {
            for (int x = box[0]; x <= box[3]; x++) {
                for (int z = box[2]; z <= box[5]; z++) {
                    cursor.set(x, y, z);
                    if (!MirrorLaunch.accepts(level, cursor, null, true)) {
                        continue;
                    }
                    Long until = SENT.get(cursor.asLong());
                    if (until == null || until <= now) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static void remember(Level level, int[] box, long now) {
        SENT.values().removeIf(until -> until <= now);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = box[1]; y <= box[4]; y++) {
            for (int x = box[0]; x <= box[3]; x++) {
                for (int z = box[2]; z <= box[5]; z++) {
                    cursor.set(x, y, z);
                    if (MirrorLaunch.accepts(level, cursor, null, true)) {
                        SENT.put(cursor.asLong(), now + RESEND_TICKS);
                    }
                }
            }
        }
    }
}
