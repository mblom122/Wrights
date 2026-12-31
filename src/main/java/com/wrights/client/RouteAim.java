package com.wrights.client;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import com.wrights.logistics.HaulRoute;
import com.wrights.logistics.SideClicks;
import com.wrights.logistics.SideTag;
import com.wrights.network.StoragePayloads;
import com.wrights.platform.Players;
import com.wrights.sound.ModSounds;

/**
 * Choosing the blocks on one end of a route in the world. The menu closes, right-clicks add tagged blocks and choose their
 * sides, and a left-click brings the page back with what was written on it.
 */
final class RouteAim {
    @Nullable
    private static RouteDraft draft;
    private static boolean first;
    /** The tool the controller had, which it gets back. */
    @Nullable
    private static WrightsClientState.Mode before;

    private RouteAim() {
    }

    static boolean active() {
        return draft != null;
    }

    /** What a right-click does with the block at {@code pos}: the last part of the key of its line, and the side it is about. */
    private record Next(String key, GlobalPos at, @Nullable Direction side, @Nullable SidePicture.Block block) {
        Component line() {
            return Component.translatable("hud.wrights.route_aim_" + key, side == null ? LogisticsPage.name(at) : block.name(side));
        }
    }

    /** Null for a block without a tag. */
    @Nullable
    private static Next next(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        StoragePayloads.TagView tag = StorageTool.tagAt(pos);
        if (draft == null || minecraft.level == null || tag == null) {
            return null;
        }
        GlobalPos at = GlobalPos.of(minecraft.level.dimension(), tag.pos());
        HaulRoute.End end = draft.end(first, at);
        if (end == null) {
            return new Next(draft.end(!first, at) != null ? "other_end" : draft.full(first) ? "full" : "add", at, null, null);
        }
        SidePicture.Block block = SidePicture.of(minecraft.level, tag.pos());
        Direction side = block.sided() && minecraft.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(pos) ? hit.getDirection() : null;
        String key = side == null || end.sides() == SideTag.bit(side) ? "drop" : !end.chosen() ? "side_only" : (end.sides() & SideTag.bit(side)) != 0 ? "side_less" : "side_more";
        return new Next(key, at, key.equals("drop") ? null : side, block);
    }

    /** What the next right-click does, for the line over the hotbar. */
    static Component line() {
        Minecraft minecraft = Minecraft.getInstance();
        Next next = minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK ? next(hit.getBlockPos()) : null;
        return next != null ? next.line() : Component.translatable(first ? "hud.wrights.route_aim_from" : "hud.wrights.route_aim_to");
    }

    /** What a left-click does: it is how the player says they are done. */
    static Component done() {
        int many = draft == null ? 0 : draft.ends(first).size();
        return Component.translatable("hud.wrights.route_aim_done", many);
    }

    /** The blocks chosen so far, to light their sides. */
    static List<HaulRoute.End> chosen() {
        return draft == null ? List.of() : draft.ends(first);
    }

    static void start(RouteDraft of, boolean from) {
        WrightsClientState.Mode mode = active() ? before : WrightsClientState.mode;
        if (WrightsClientState.aimAtChest(() -> {
            draft = of;
            first = from;
            before = mode;
        }, null)) {
            Minecraft.getInstance().setScreen(null);
        }
    }

    static void stop() {
        draft = null;
    }

    /** A block that holds items was clicked. Only one with a tag will do. */
    static void click(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        Next next = next(pos);
        WrightsInput.swallowUse = true;
        if (next == null) {
            say(minecraft, Component.translatable("message.wrights.route_not_tagged"));
            return;
        }
        HaulRoute.End end = draft.end(first, next.at());
        switch (next.key()) {
            case "add" -> draft.add(first, next.at());
            case "drop" -> draft.drop(first, next.at());
            case "side_only", "side_more", "side_less" -> draft.sides(first, next.at(), SideClicks.pick(end.sides(), next.side()));
            default -> {
                say(minecraft, next.line());
                return;
            }
        }
        UiSounds.play(ModSounds.UI_SELECT);
        HaulRoute.End now = draft.end(first, next.at());
        say(minecraft, now == null ? Component.translatable("message.wrights.route_dropped", LogisticsPage.name(next.at())) : Component.translatable("message.wrights.route_chosen", LogisticsPage.name(now)));
    }

    private static void say(Minecraft minecraft, Component text) {
        if (minecraft.player != null) {
            Players.tell(minecraft.player, text, true);
        }
    }

    /** Ends the aim and shows the page again, as it is. */
    static void back() {
        RouteDraft of = draft;
        WrightsClientState.clearPortChestAim();
        if (of != null) {
            if (before == WrightsClientState.Mode.CAPTURE || before == WrightsClientState.Mode.SAVING) {
                WrightsClientState.enterNewMode();
            } else if (before != null && before != WrightsClientState.mode) {
                WrightsClientState.mode = before;
                WrightsClientState.updateFlags();
            } else {
                WrightsClientState.applyLastBuildTool();
            }
            WrightsInput.swallowUse = true;
            MenuFrame menu = (MenuFrame) MainMenu.at("logistics");
            menu.open(new RoutePage(RoutineWorld.live(), of));
            Minecraft.getInstance().setScreen(menu);
        }
    }
}
