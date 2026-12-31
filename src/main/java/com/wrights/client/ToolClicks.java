package com.wrights.client;

import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;

/**
 * One rule for the clicks of all tools: a right-click does the next thing, a left-click lets go of the last one, and
 * Shift is only the tool menu. With nothing to let go of, a left-click is the ordinary one.
 */
final class ToolClicks {
    /** What a left-click lets go of. */
    enum Back {
        NONE,
        /** Choosing a chest, for a port, for builds or for what is dug. */
        PICK,
        /** The Beam Link picked in Link mode, wherever the player aims. */
        BEAM,
        /** The spot a shape is held at. */
        SPOT,
        /** The anchor shapes are built from. */
        ANCHOR,
        /** The place a blueprint or a copy is held at. */
        PIN,
        /** The last corner of the area for a harvest. */
        CORNER,
        /** One step of the Copy tool. */
        COPY;

        String key() {
            return "hud.wrights.back_" + name().toLowerCase(Locale.ROOT);
        }
    }

    /** What a right-click does. */
    enum Use {
        BUILD, START, STOP, HOLD_SPOT, SET_SPOT, SWAP, MIRROR, PLACE, DIG, SCAN, MINE, HARVEST, CORNER_ONE, CORNER_TWO, CONFIRM_AREA, SAVE_AREA, LOOK, PICK_BLUEPRINT;

        String key() {
            return "hud.wrights.use_" + name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * @param picking  whether a chest is being chosen
     * @param beam     whether Link mode has a Beam Link picked
     * @param spot     whether a shape is held at a spot
     * @param anchored whether shapes are built from the anchor
     * @param pinned   whether the blueprint in hand is held at a place
     * @param corner   whether an area for a harvest has a corner, or is for one that goes on
     * @param copy     whether the Copy tool has a step to take back
     */
    record Now(boolean picking, boolean beam, boolean spot, boolean anchored, boolean pinned, boolean corner, boolean copy) {
    }

    private ToolClicks() {
    }

    static Back back(Now now) {
        return now.picking ? Back.PICK : now.beam ? Back.BEAM : now.spot ? Back.SPOT : now.anchored ? Back.ANCHOR : now.pinned ? Back.PIN : now.corner ? Back.CORNER : now.copy ? Back.COPY : Back.NONE;
    }

    /**
     * Whether a click, scroll or pick comes with Shift. The player crouches only later in the tick, after the clicks have
     * been taken, so a click right behind the key would go to the tool or the world.
     *
     * @param key whether the key is down
     * @param crouches whether the player crouched in the last tick
     */
    static boolean shift(boolean key, boolean crouches) {
        return key || crouches;
    }

    /**
     * Whether a click opens the tool menu instead of being the tool's or the world's. It does before the menu has come up
     * by itself, so that a fast click and a slow one mean the same. Ctrl + Shift + right-click is the tool's page.
     *
     * @param left whether it is a left-click
     * @param free whether Shift opens the menu there: {@link ControllerAim#shiftOpensMenu}
     */
    static boolean opensMenu(boolean left, boolean shift, boolean control, boolean free) {
        return shift && (left || !control) && free;
    }

    /**
     * The page of the menu that belongs to a tool, which Ctrl + Shift + right-click opens. Info, Jobs and the tools that
     * place a blueprint open theirs with a right-click too. Null for the front page.
     *
     * @param path      the tool's place in the Shift menu
     * @param blueprint whether a blueprint is in hand
     */
    @org.jetbrains.annotations.Nullable
    static String page(String path, boolean blueprint) {
        if (!blueprint && (path.equals("build/copy/use") || path.equals("build/mirror/blueprints"))) {
            return "blueprints";
        }
        if (path.equals("info")) {
            return "stock";
        }
        if (path.equals("routines/harvest")) {
            return "harvest_tool";
        }
        String[] ids = path.split("/");
        return switch (ids[0]) {
            case "build", "routines" -> ids.length > 1 ? ids[1] : null;
            case "dig", "storage", "link" -> ids[0];
            default -> null;
        };
    }

    /** What a left-click lets go of now. */
    static Back back() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen != null || minecraft.player == null || !com.wrights.item.ControllerItem.isHeld(minecraft.player)) {
            return Back.NONE;
        }
        boolean shapes = WrightsClientState.shapeToolActive() || WrightsClientState.exchangeToolActive();
        return back(new Now(ControllerAim.choosing(), beam(), shapes && WrightsClientState.shapeLookSnapActive(),
                shapes && WrightsConfig.allowShapeAnchor() && WrightsClientConfig.SHAPE_USE_ANCHOR.get(),
                WrightsClientState.pinned(), MineTool.active() && HarvestZone.goesBack(), WrightsClientState.copyGoesBack()));
    }

    /** Whether Link mode has a Beam Link picked. */
    static boolean beam() {
        return WrightsClientState.beamPicked && WrightsClientState.mode == WrightsClientState.Mode.LINK;
    }

    /** The corner a left-click takes back when a right-click does that {@link HarvestZone#step}. Before the first one, a harvest keeps the area it has. */
    static String cornerKey(int step) {
        return Back.CORNER.key() + (step == 3 ? "_two" : step == 2 ? "_one" : "");
    }

    static void letGo(Back back) {
        Minecraft minecraft = Minecraft.getInstance();
        switch (back) {
            case PICK -> {
                if (RouteAim.active()) {
                    // The page it was asked from comes back with what is written on it.
                    RouteAim.back();
                    return;
                }
                WrightsClientState.stopChoosing();
                Players.tell(minecraft.player, Component.translatable("message.wrights.port_chest_cancel"), true);
            }
            case BEAM -> {
                WrightsClientState.beamPicked = false;
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.wrights.network.BeamPayloads.LetGo());
            }
            case SPOT -> WrightsClientState.clearShapeLookSnap();
            // The anchor stays where it is, for the next time it is used.
            case ANCHOR -> {
                WrightsClientConfig.setShapeUseAnchor(false);
                WrightsClientState.clearShapeLookSnap();
                Players.tell(minecraft.player, Component.translatable("message.wrights.shape_look_mode"), true);
            }
            case PIN -> WrightsClientState.follow = true;
            case CORNER -> HarvestZone.back();
            case COPY -> WrightsClientState.copyBack();
            case NONE -> {
            }
        }
    }

    /** Middle-click in Link mode: the links of the block that is aimed at go. On a block that cannot be linked it does nothing. */
    static void unlink(Minecraft minecraft) {
        if (!(minecraft.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit) || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) {
            return;
        }
        net.minecraft.core.BlockPos pos = hit.getBlockPos();
        if (minecraft.level.getBlockState(pos).getBlock() instanceof com.wrights.power.BeamLinkBlock
                || com.wrights.storage.DigitalNetworks.bindKindAt(minecraft.level, pos) != com.wrights.storage.DigitalLink.Kind.NONE
                || SelectionRenderer.isSupplyContainer(minecraft.level, pos)) {
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.wrights.network.BeamPayloads.Unlink(pos));
        }
    }

    /** What a right-click does with the tool in hand, or null when its own lines say it. */
    private static Use use() {
        Minecraft minecraft = Minecraft.getInstance();
        if (WrightsClientState.placeToolActive()) {
            return !WrightsClientConfig.placeBridgeStyle() ? Use.BUILD : WrightsClientState.bridgeActive ? Use.STOP : Use.START;
        }
        boolean swap = WrightsClientState.exchangeToolActive();
        if (swap || WrightsClientState.shapeToolActive()) {
            if (WrightsConfig.allowShapeAnchor() && WrightsClientConfig.SHAPE_USE_ANCHOR.get()
                    && (minecraft.level == null || !WrightsClientConfig.shapePlaced(Ids.of(minecraft.level.dimension()).toString()))) {
                return Use.SET_SPOT;
            }
            return swap ? Use.SWAP : WrightsClientConfig.SHAPE_LOOK_LOCK.get() && !WrightsClientConfig.SHAPE_USE_ANCHOR.get() && !WrightsClientState.shapeLookSnapActive()
                    ? Use.HOLD_SPOT : Use.BUILD;
        }
        if (WrightsClientState.mirrorToolActive()) {
            return WrightsClientConfig.mirrorBlocks() ? Use.MIRROR : WrightsClientState.buildId == null ? Use.PICK_BLUEPRINT : Use.PLACE;
        }
        if (MineTool.active()) {
            return switch (MineTool.style()) {
                case MineTool.TUNNEL -> MineTool.digActive ? Use.STOP : Use.START;
                case MineTool.SCAN -> Use.SCAN;
                case MineTool.LOOK -> Use.LOOK;
                case MineTool.MINE_ORES -> OreMap.count() > 0 ? Use.MINE : null;
                case MineTool.HARVEST -> !HarvestZone.active() ? Use.HARVEST : switch (HarvestZone.step()) {
                    case 1 -> Use.CORNER_ONE;
                    case 2 -> Use.CORNER_TWO;
                    default -> HarvestZone.editing() == null ? Use.CONFIRM_AREA : Use.SAVE_AREA;
                };
                default -> Use.DIG;
            };
        }
        return null;
    }

    /** What names the buttons: a line for the right one, and one under it for the left one when it lets go of something. Null when there is nothing to say. */
    static Component hint() {
        Use use = use();
        Component right = use == null ? null : Component.translatable(use.key());
        Component left = left();
        return right == null ? left : left == null ? right : lines(right, left);
    }

    /** Each on a line of its own. A right-click and a left-click never share one. */
    static Component lines(Component first, Component second) {
        return Component.translatable("hud.wrights.click_lines", first, second);
    }

    /** The left-click part alone, for tools with a line of their own for the right one. */
    static Component left() {
        Back back = back();
        return back == Back.NONE || back == Back.COPY ? null : Component.translatable(back == Back.CORNER ? cornerKey(HarvestZone.step()) : back.key());
    }
}
