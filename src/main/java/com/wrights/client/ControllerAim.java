package com.wrights.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import com.wrights.WrightsConfig;
import com.wrights.drone.Wrightports;
import com.wrights.drone.carry.CarryActions;
import com.wrights.drone.carry.CarryRules;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.job.HarvestJobs;
import com.wrights.util.KeptBlocks;

/**
 * What the block under the crosshair decides while the controller is in hand. Tools that work where you aim rest
 * over a chest, a machine or another block that digging leaves: the preview is grey, a click is the block's own,
 * and Shift keeps the menu away from those that store something. Only the aim counts: an area that holds a chest still runs, and leaves the chest.
 */
final class ControllerAim {
    /** Who gets a right-click. */
    enum Click {
        TOOL,
        /** The block opens as without the controller. */
        BLOCK,
        /** Nobody: the player is told why. */
        REFUSE
    }

    /** The quick settings a right-click opens for the tool in use in the Shift menu. */
    enum Settings {
        PLACE, SHAPE, SWAP, MIRROR, COPY, PASTE, BIND, DIG, NONE
    }

    private ControllerAim() {
    }

    /** Whether this is a block that digging leaves: one that stores something, or one that can never be got back. Signs are not. */
    static boolean dataBlock(Level level, BlockPos pos) {
        return KeptBlocks.fromDigging(level.getBlockState(pos));
    }

    /**
     * Whether the block aimed at keeps the tools away.
     *
     * @param data       whether it is a {@link #dataBlock}
     * @param target     whether it is something Harvest works on. Budding Amethyst is both.
     * @param harvesting whether Harvest is the tool in use
     */
    static boolean keeps(boolean data, boolean target, boolean harvesting) {
        return data && !(target && harvesting);
    }

    private static boolean keeps(Level level, BlockPos pos) {
        return keeps(dataBlock(level, pos), HarvestJobs.target(level.getBlockState(pos)), MineTool.active() && MineTool.style() == MineTool.HARVEST);
    }

    /**
     * Whether the tool in use rests over the block aimed at.
     *
     * @param path the tool's place in the Shift menu
     * @param data whether the block aimed at {@link #keeps} tools away
     * @param only whether it does so only by being one that is never dug: then what builds goes on over it
     */
    static boolean rests(String path, boolean data, boolean only) {
        return data && (path.startsWith("dig/") && !path.equals("dig/scan") && !path.equals("dig/look_ore") || path.equals("routines/harvest")
                || path.startsWith("build/swap/") || !only && (path.startsWith("build/shape/") || path.startsWith("build/place/")));
    }

    /**
     * @param rests   whether the tool rests over the block aimed at
     * @param far     whether that block is too far away to be opened, or has nothing to open
     * @param keys    whether Ctrl is held: those clicks set anchors and open the tool's page
     * @param running whether Tunnel or Bridge is on, and this click would stop it
     */
    static Click click(boolean rests, boolean far, boolean keys, boolean running) {
        if (!rests || keys) {
            return Click.TOOL;
        }
        if (!far) {
            return Click.BLOCK;
        }
        return running ? Click.TOOL : Click.REFUSE;
    }

    /**
     * Whether holding Shift opens the Shift menu by itself. Ctrl + Shift opens it anywhere.
     *
     * @param data     whether a chest, a machine or the like is looked at: Shift + right-click may be the block's own there
     * @param choosing whether the player is choosing a chest
     */
    static boolean shiftOpensMenu(boolean data, boolean choosing, boolean control) {
        return control || !data && !choosing;
    }

    static Settings settings(String path) {
        if (path.startsWith("dig/") || path.equals("routines/harvest")) {
            return Settings.DIG;
        }
        if (path.equals("build/copy/use")) {
            return Settings.PASTE;
        }
        if (path.equals("wrights/link")) {
            return Settings.BIND;
        }
        String[] ids = path.split("/");
        if (ids.length < 3 || !ids[0].equals("build")) {
            return Settings.NONE;
        }
        return switch (ids[1]) {
            case "place" -> Settings.PLACE;
            case "shape" -> Settings.SHAPE;
            case "swap" -> Settings.SWAP;
            case "mirror" -> Settings.MIRROR;
            case "copy" -> Settings.COPY;
            default -> Settings.NONE;
        };
    }

    /**
     * Whether the block within reach under the crosshair stores something. Shift may be its own there. A block that is
     * only never dug is an ordinary one here: a pack can put stone in that tag, and the menu still opens over it. So it
     * does over a bed and a bell.
     */
    static boolean overStoringBlock(Minecraft minecraft) {
        return minecraft.level != null && minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && KeptBlocks.mayHoldThings(minecraft.level.getBlockState(hit.getBlockPos()));
    }

    /**
     * What to say while Shift is held and the menu stays away, or null.
     *
     * @param shift    whether Shift is held
     * @param data     whether a block that stores something is looked at
     * @param choosing whether the player is choosing a chest: then the line about that stays
     */
    @org.jetbrains.annotations.Nullable
    static String menuAway(boolean shift, boolean data, boolean choosing, boolean control) {
        return shift && data && !choosing && !shiftOpensMenu(true, false, control) ? "hud.wrights.aim_no_menu" : null;
    }

    /** Whether the player is choosing a chest for a port, for builds or for what is dug. */
    static boolean choosing() {
        return WrightsClientState.portChestAim() || WrightsClientState.bindSupply || MineTool.active() && MineTool.bindAim;
    }

    /** Whether Tunnel or Bridge is on. */
    static boolean running() {
        return MineTool.active() && MineTool.digActive || WrightsClientState.placeToolActive() && WrightsClientState.bridgeActive;
    }

    /** Whether the tool in use rests over this block. */
    static boolean restsOver(Level level, BlockPos pos) {
        // The block first: most are ordinary ones, and then the tool need not be looked up.
        return keeps(level, pos) && !choosing() && rests(HoldMenuTree.inUse(), true, KeptBlocks.onlyNeverDug(level.getBlockState(pos)));
    }

    /** The block the tool in use rests over, as far off as tools aim, or null. A tool that is on goes on. */
    static BlockPos resting() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || running()) {
            return null;
        }
        BlockHitResult aim = WrightsClientState.lookHit();
        return aim != null && restsOver(minecraft.level, aim.getBlockPos()) ? aim.getBlockPos() : null;
    }

    /** Why nothing starts at this block. */
    static Component why(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!KeptBlocks.special(state)) {
            return Component.translatable(KeptBlocks.mayHoldThings(state) ? "hud.wrights.aim_stored" : "hud.wrights.aim_special");
        }
        if (KeptBlocks.onlyNeverDug(state)) {
            return Component.translatable("hud.wrights.aim_protected");
        }
        Player player = Minecraft.getInstance().player;
        return Component.translatable(player == null ? "hud.wrights.aim_special" : special(CarryRules.block(level, pos, state) == CarryRules.Refusal.NONE, WrightsConfig.carryEnabled(),
                Research.has(player, ResearchNode.CARRY), Wrightports.swarm(player).units().stream().anyMatch(CarryActions::able)));
    }

    /**
     * What to say at a block that is never dug and stores something, such as a spawner.
     *
     * @param liftable   a wright could lift it
     * @param on         the server has Carry on
     * @param researched the player has researched it
     * @param able       a wright in the port the player wears can carry
     */
    static String special(boolean liftable, boolean on, boolean researched, boolean able) {
        return !liftable || !on ? "hud.wrights.aim_special" : !researched ? "hud.wrights.aim_carry_research" : !able ? "hud.wrights.aim_carry_module" : "hud.wrights.aim_carry";
    }
}
