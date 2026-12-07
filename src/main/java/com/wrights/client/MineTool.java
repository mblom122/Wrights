package com.wrights.client;

import java.util.HashMap;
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
import com.wrights.network.BlueprintPayloads;

/**
 * Mining mode on the controller. Quarry digs a box into the face you aim at; Dig with me keeps
 * a tunnel open in front of you while it is switched on.
 */
public final class MineTool {
    public static final int QUARRY = BlueprintPayloads.MineArea.QUARRY;
    public static final int DIG = BlueprintPayloads.MineArea.DIG;

    /** Dig with me is switched on. Right-click toggles it while that style is selected. */
    public static boolean digActive;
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

    public static boolean dig() {
        return WrightsClientConfig.mineStyle() == DIG;
    }

    public static String styleKey() {
        return dig() ? "hud.wrights.mine_dig" : "hud.wrights.mine_quarry";
    }

    /** Leaving the mode or putting the controller away always stops the tunnel. */
    public static void stop() {
        digActive = false;
        digCooldown = 0;
        SENT.clear();
    }

    /** Shift+scroll: the next style. There are two today; Find ores joins with the scanning module. */
    public static void cycleStyle(int direction) {
        WrightsClientConfig.setMineStyle(Math.floorMod(WrightsClientConfig.mineStyle() + direction, 2));
        WrightsClientState.mainPicker = false;
        WrightsClientState.styleHudTicks = WrightsClientState.STYLE_HUD_TICKS;
        WrightsClientState.styleAnnounce = true;
    }

    /** Ctrl+scroll: Quarry depth, or how far ahead Dig with me clears. */
    public static void scroll(int step) {
        if (dig()) {
            WrightsClientConfig.setDigAhead(WrightsClientConfig.digAhead() + step);
        } else {
            WrightsClientConfig.setMineDepth(WrightsClientConfig.mineDepth() + step);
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

    /** The box the HUD and the outline should show for the selected style. */
    public static int[] previewBox(Player player) {
        return dig() ? digBox(player) : quarryBox(player);
    }

    /** Right-click: start a Quarry, or switch Dig with me on or off. */
    public static void click(Player player) {
        if (player == null || !ControllerItem.isHeld(player)) {
            return;
        }
        // The game repeats a held right-click every 4 ticks. Without this a slow click would
        // switch Dig with me on and straight off again, or ask for the same Quarry twice.
        long now = player.level().getGameTime();
        boolean repeat = now - lastClick < CLICK_GAP_TICKS && now >= lastClick;
        lastClick = now;
        if (repeat) {
            return;
        }
        if (!WrightsConfig.allowMining()) {
            player.displayClientMessage(Component.translatable("message.wrights.feature_off"), true);
            return;
        }
        if (dig()) {
            digActive = !digActive;
            digCooldown = 0;
            SENT.clear();
            Component state = Component.translatable(digActive ? "hud.wrights.mine_dig_state_on" : "hud.wrights.mine_dig_state_off")
                    .withStyle(digActive ? ChatFormatting.GREEN : ChatFormatting.RED);
            player.displayClientMessage(
                    Component.translatable("message.wrights.mine_dig_toggle", state, WrightsClientConfig.digAhead()),
                    true);
            return;
        }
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
                || !ControllerItem.isHeld(minecraft.player) || !WrightsConfig.allowMining()) {
            if (digActive || !SENT.isEmpty()) {
                stop();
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
        send(box, DIG);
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
                WrightsClientConfig.droneCountFor(false)));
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
