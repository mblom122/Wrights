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
import com.wrights.blueprint.OreScan;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.JobType;
import com.wrights.item.ControllerItem;
import com.wrights.network.BlueprintPayloads;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/**
 * Mining mode on the controller. Two groups of modes:
 * <ul>
 * <li>Dig: Quarry digs a box into the face you aim at; Tunnel keeps a tunnel open in front of you while
 * it is switched on; Stairs down and Stairs up dig a staircase from your feet; Harvest crystals (needs its
 * research) keeps taking the full-grown crystals around the block you aim at.</li>
 * <li>Ores (needs Ore Ping researched): Scan marks the ores around you; Mine ores sends wrights to what is marked.
 * Look for ore (needs Survey) sends wrights out from the nearest port to fill the ore map.</li>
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
    /** Harvest crystals. */
    public static final int HARVEST = 6;
    /** Look for ore: wrights with a Survey Module fly out. */
    public static final int LOOK = 7;

    /** Tunnel is switched on. Right-click toggles it while that mode is selected. */
    public static boolean digActive;
    /** The next right-click on a chest binds it as the drop chest. Set from the quick settings. */
    public static boolean bindAim;
    private static int digCooldown;
    /** Who digs the tunnel, asked once when it is switched on. */
    private static CrewChoice tunnelCrew = CrewChoice.EVERYONE;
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

    /** True when the player can scan for ores. */
    public static boolean scannerReady() {
        Minecraft minecraft = Minecraft.getInstance();
        return WrightsConfig.allowScan() && OreScan.look(minecraft.player) != null;
    }

    /** How far a pulse reaches with what is researched, in blocks. */
    static int scanReach() {
        Minecraft minecraft = Minecraft.getInstance();
        OreScan.Look look = minecraft == null ? null : OreScan.look(minecraft.player);
        return (look == null ? OreScan.Look.PING : look).radius();
    }

    /** Why the Ores modes are out of reach, or null when the player can scan. */
    public static String oresLockedKey() {
        if (scannerReady()) {
            return null;
        }
        if (!WrightsConfig.allowScan()) {
            return "message.wrights.feature_off";
        }
        return "hud.wrights.mine_ores_need_research";
    }

    /** The mode in use. The Ores modes fall back to Quarry until Ore Ping is researched. */
    public static int style() {
        int style = WrightsClientConfig.mineStyle();
        return ready(style) ? style : QUARRY;
    }

    private static boolean ready(int style) {
        return switch (style) {
            case SCAN, MINE_ORES -> scannerReady();
            case HARVEST -> Research.has(Minecraft.getInstance().player, ResearchNode.HARVEST);
            case LOOK -> WrightsConfig.allowScan() && Research.has(Minecraft.getInstance().player, ResearchNode.SURVEY);
            default -> true;
        };
    }

    /** Whether the mode only finds ore and digs nothing. */
    static boolean finds(int style) {
        return style == SCAN || style == LOOK;
    }

    /** Sends the wrights of the nearest port out. The server says why when none goes. */
    static void look() {
        CrewAsk.send(JobType.SURVEY, false, new com.wrights.network.OrePayloads.MapSurvey(java.util.Optional.empty(), true));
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
            case HARVEST -> "hud.wrights.mine_harvest";
            case LOOK -> "hud.wrights.mine_look_ore";
            default -> "hud.wrights.mine_quarry";
        };
    }

    /** Leaving the mode or putting the controller away always stops the tunnel. */
    public static void stop() {
        digActive = false;
        digCooldown = 0;
        bindAim = false;
        SENT.clear();
        HarvestZone.clear();
    }

    /** Pick a mode, as the Shift menu or a click in the quick settings does. */
    public static void choose(int style) {
        if (!ready(style)) {
            return;
        }
        WrightsClientConfig.setMineStyle(style);
        bindAim = false;
        WrightsClientState.mainPicker = false;
        WrightsClientState.styleHudTicks = WrightsClientState.STYLE_HUD_TICKS;
        WrightsClientState.styleAnnounce = true;
    }

    /** Ctrl+scroll: Quarry depth, how far ahead Tunnel clears, how many Stairs steps, or the Mine ores tunnel on and off. */
    public static void scroll(int step) {
        switch (style()) {
            // Up is on and down is off, so a fast scroll does not flicker between the two.
            case MINE_ORES -> WrightsClientConfig.setOreTunnel(step > 0);
            case TUNNEL -> WrightsClientConfig.setDigAhead(WrightsClientConfig.digAhead() + step);
            case STAIRS_DOWN, STAIRS_UP -> WrightsClientConfig.setStairsSteps(WrightsClientConfig.stairsSteps() + step);
            case HARVEST -> {
                if (HarvestZone.active()) {
                    HarvestZone.scroll(step);
                } else {
                    WrightsClientConfig.setHarvestReach(WrightsClientConfig.harvestReach() + step);
                }
            }
            case SCAN, LOOK -> {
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

    /** What a click gives the harvest to look after: the block under the crosshair, or the one the crystal there grows on, and as far to every side as chosen. */
    public static int[] harvestBox(Player player) {
        BlockHitResult hit = WrightsClientState.lookHit();
        if (player == null || hit == null) {
            return null;
        }
        BlockPos at = hit.getBlockPos();
        int reach = WrightsClientConfig.harvestReach();
        Level level = player.level();
        var aimed = level.getBlockState(at);
        if (aimed.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)) {
            BlockPos under = at.relative(aimed.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING).getOpposite());
            if (level.getBlockState(under).is(com.wrights.job.HarvestJobs.BUDS)) {
                at = under;
            }
        }
        return new int[] {
                at.getX() - reach, Math.max(level.getMinBuildHeight(), at.getY() - reach), at.getZ() - reach,
                at.getX() + reach, Math.min(level.getMaxBuildHeight() - 1, at.getY() + reach), at.getZ() + reach
        };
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
            case HARVEST -> HarvestZone.active() ? HarvestZone.preview() : harvestBox(player);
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
            Minecraft minecraft = Minecraft.getInstance();
            BlockPos aim = SelectionRenderer.supplyTarget(minecraft);
            if (aim != null && minecraft.level != null && SelectionRenderer.isSupplyContainer(minecraft.level, aim)) {
                bindAim = false;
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
            case LOOK -> look();
            case TUNNEL -> toggleTunnel(player);
            case STAIRS_DOWN, STAIRS_UP -> clickStairs(player);
            case HARVEST -> clickHarvest(player);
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
        CrewAsk.send(JobType.ORES, false, new BlueprintPayloads.MineOres(
                vein,
                WrightsClientConfig.oreTunnel(),
                WrightsClientConfig.digMode(),
                WrightsClientConfig.droneCountFor(false),
                // Always queued: a second vein waits for the wrights on the first instead of being refused.
                true));
    }

    private static void toggleTunnel(Player player) {
        if (digActive) {
            setTunnel(player, false);
        } else {
            // One answer for the whole walk, not one for each stretch.
            CrewAsk.ask(JobType.TUNNEL, false, choice -> {
                tunnelCrew = choice;
                setTunnel(player, true);
            });
        }
    }

    private static void setTunnel(Player player, boolean on) {
        digActive = on;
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
        CrewAsk.send(JobType.TUNNEL, false, new BlueprintPayloads.MineStairs(
                player.blockPosition(),
                forward.getStepX(),
                forward.getStepZ(),
                WrightsClientConfig.stairsWidth(),
                WrightsClientConfig.stairsHeight(),
                WrightsClientConfig.stairsSteps(),
                style() == STAIRS_UP,
                WrightsClientConfig.digMode(),
                WrightsClientConfig.droneCountFor(false),
                WrightsClientConfig.QUEUE_JOBS.get()));
    }

    private static void clickHarvest(Player player) {
        if (HarvestZone.active()) {
            HarvestZone.click(player);
            return;
        }
        int[] box = harvestBox(player);
        if (box == null) {
            player.displayClientMessage(Component.translatable("message.wrights.mine_look"), true);
            return;
        }
        CrewAsk.send(JobType.HARVEST, false, new BlueprintPayloads.HarvestArea(
                new BlockPos(box[0], box[1], box[2]),
                new BlockPos(box[3], box[4], box[5]),
                WrightsClientConfig.digMode(),
                WrightsClientConfig.droneCountFor(false),
                false));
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
        CrewAsk.send(JobType.QUARRY, false, area(box, QUARRY));
    }

    /** Runs every client tick while the controller is held. */
    public static void tick() {
        HarvestZone.tick();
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
        CrewAsk.answer(JobType.TUNNEL, tunnelCrew);
        PacketDistributor.sendToServer(area(box, TUNNEL));
        remember(minecraft.level, box, now);
        // A short pause lets you walk a couple of blocks, so each job is a stretch rather than a single slice.
        digCooldown = 8;
    }

    private static BlueprintPayloads.MineArea area(int[] box, int style) {
        return new BlueprintPayloads.MineArea(
                new BlockPos(box[0], box[1], box[2]),
                new BlockPos(box[3], box[4], box[5]),
                style,
                WrightsClientConfig.digMode(),
                WrightsClientConfig.droneCountFor(false),
                WrightsClientConfig.QUEUE_JOBS.get());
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
