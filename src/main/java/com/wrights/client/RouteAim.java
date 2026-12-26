package com.wrights.client;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;

import com.wrights.network.StoragePayloads;

/** Picking an end of a route in the world: the menu closes, a right-click on a tagged chest picks it, and the page comes back with what was written on it. */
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

    /** What the player is to do now, for the line over the hotbar. */
    static Component line() {
        return Component.translatable(first ? "hud.wrights.route_aim_from" : "hud.wrights.route_aim_to");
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

    /** A block that holds items was clicked. Only a tagged chest will do: with any other the player goes on aiming. */
    static void click(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        StoragePayloads.TagView tag = StorageTool.tagAt(pos);
        if (tag == null) {
            if (minecraft.player != null) {
                minecraft.player.displayClientMessage(Component.translatable("message.wrights.route_not_tagged"), true);
            }
            return;
        }
        RouteDraft of = draft;
        if (of != null && minecraft.level != null) {
            of.end(first, GlobalPos.of(minecraft.level.dimension(), tag.pos()));
        }
        back();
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
