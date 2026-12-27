package com.wrights.client;

import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.Container;

import com.wrights.WrightsConfig;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.network.BlueprintPayloads;
import com.wrights.storage.DigitalAccess;
import com.wrights.storage.DigitalLink;

/** Where the wrights get blocks from besides the player: a chest and a storage network. */
final class LinkPage implements MenuPage {
    private static final int LEFT = 24;
    private static final int RIGHT = 244;
    private static final int W = 212;

    private final Consumer<CustomPacketPayload> send;
    private final Supplier<Component> lock;
    @Nullable
    private MenuFrame frame;
    private int wait;

    LinkPage(Consumer<CustomPacketPayload> send, Supplier<Component> lock) {
        this.send = send;
        this.lock = lock;
    }

    @Override
    public String place() {
        return "link";
    }

    @Override
    public Component title() {
        return WrightsTabs.title();
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
    }

    @Override
    public void tick() {
        if (--wait <= 0) {
            wait = StockPage.ASK_TICKS;
            send.accept(new BlueprintPayloads.DigitalInfoRequest());
        }
    }

    @Override
    public Action action() {
        return new Action(Component.translatable("menu.wrights.link_now"), lock.get(), Component.translatable("menu.wrights.link_tip"), LinkPage::link);
    }

    /** The menu closes; what is clicked next is linked. */
    static void link() {
        if (!ControllerHand.take()) {
            return;
        }
        if (WrightsConfig.allowLink()) {
            WrightsClientState.enterLink();
            WrightsClientState.mainPicker = true;
        } else {
            // A server without Link still has the tool that binds a chest.
            WrightsClientState.selectBindTool();
        }
        WrightsClientState.styleHudTicks = WrightsClientState.STYLE_HUD_TICKS;
        WrightsClientState.styleAnnounce = true;
        Minecraft.getInstance().setScreen(null);
    }

    @Override
    public void parts(MenuParts parts) {
        WrightsTabs.add(parts, WrightsTabs.LINK, frame);
        chest(parts);
        network(parts);
    }

    private static void card(MenuParts parts, int x, String title, String state, int color) {
        parts.panel(new Area(x, 38, W, 180), HoloStyle.EDGE);
        parts.text(new Area(x + 10, 46, W - 106, 10), Component.translatable(title), 1.1F, HoloStyle.TEXT);
        parts.add("state", new Area(x + W - 92, 46, 84, 10), (draw, at, hover) -> draw.centered(Component.translatable(state), at.x() + at.w() / 2F, at.y(), at.w(), 0.9F, color));
    }

    private void chest(MenuParts parts) {
        BlockPos chest = WrightsClientState.supplyBound ? WrightsClientState.supplyPos : null;
        card(parts, LEFT, "menu.wrights.info_supply", chest == null ? "menu.wrights.link_none" : "menu.wrights.link_on", chest == null ? HoloStyle.MUTED : MenuParts.GOOD);
        if (chest == null) {
            parts.wrapped(new Area(LEFT + 10, 72, W - 20, 80), Component.translatable("menu.wrights.link_chest_how"), 0.95F, HoloStyle.LIGHT_CYAN);
            return;
        }
        parts.add("chest", new Area(LEFT + 10, 70, W - 20, 12), (draw, at, hover) ->
                draw.text(Component.translatable("menu.wrights.jobs_place", JobCrew.at(chest)), at.x(), at.y() + 2, at.w(), 1F, hover ? HoloStyle.LIGHT_CYAN : HoloStyle.TEXT))
                .click(WrightsClientState::highlightSupply).tip(Component.translatable("menu.wrights.link_show_tip"));
        int inside = inside(chest);
        parts.wrapped(new Area(LEFT + 10, 88, W - 20, 30), inside < 0 ? Component.translatable("menu.wrights.link_far") : Component.translatable("menu.wrights.info_chest_count", WrightsUi.count(inside)),
                0.95F, inside < 0 ? JobText.WAITS : HoloStyle.LIGHT_CYAN);
    }

    /** How many items lie in the chest, or -1 when it is too far away to know. */
    private static int inside(BlockPos chest) {
        Minecraft game = Minecraft.getInstance();
        if (game != null && game.level != null && game.level.getBlockEntity(chest) instanceof com.wrights.block.RoleChestBlockEntity own) {
            int held = 0;
            for (int slot = 0; slot < own.inside().getContainerSize(); slot++) {
                held += own.inside().getItem(slot).getCount();
            }
            return held;
        }
        if (game == null || game.level == null || !(game.level.getBlockEntity(chest) instanceof Container container)) {
            return -1;
        }
        int count = 0;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            count += container.getItem(slot).getCount();
        }
        return count;
    }

    /** How the network is, in a word or two. */
    static String state(boolean bound, boolean online, DigitalAccess.Trouble trouble) {
        return !bound ? "menu.wrights.link_none" : online ? "menu.wrights.info_online" : switch (trouble) {
            case NONE -> "menu.wrights.info_offline";
            case UNWIRED, UNPOWERED -> "menu.wrights.info_" + trouble.key();
        };
    }

    /** What to do about a bound network that is not online. */
    static String advice(DigitalAccess.Trouble trouble) {
        return trouble == DigitalAccess.Trouble.NONE ? "menu.wrights.info_offline_note" : "message.wrights.digital_" + trouble.key();
    }

    private void network(MenuParts parts) {
        boolean bound = WrightsClientState.digitalBound;
        boolean online = bound && WrightsClientState.digitalOnline;
        card(parts, RIGHT, "menu.wrights.info_network", state(bound, online, WrightsClientState.digitalTrouble),
                online ? MenuParts.GOOD : bound ? JobText.WAITS : HoloStyle.MUTED);
        if (!bound) {
            parts.wrapped(new Area(RIGHT + 10, 72, W - 20, 50), Component.translatable("menu.wrights.link_rs_how"), 0.95F, HoloStyle.LIGHT_CYAN);
            parts.wrapped(new Area(RIGHT + 10, 126, W - 20, 50), Component.translatable("menu.wrights.link_ae2_how"), 0.95F, HoloStyle.LIGHT_CYAN);
            return;
        }
        boolean ae2 = WrightsClientState.digitalKind == DigitalLink.Kind.AE2.ordinal();
        parts.text(new Area(RIGHT + 10, 72, W - 20, 10), Component.translatable(ae2 ? "menu.wrights.digital_ae2" : "menu.wrights.digital_rs"), 1F, HoloStyle.TEXT);
        if (WrightsClientState.digitalPos != null) {
            parts.text(new Area(RIGHT + 10, 88, W - 20, 9), Component.translatable("menu.wrights.jobs_place", JobCrew.at(WrightsClientState.digitalPos)), 0.95F, HoloStyle.LIGHT_CYAN);
            String world = WrightsClientState.digitalDim;
            parts.text(new Area(RIGHT + 10, 102, W - 20, 9), Component.literal(world.substring(world.indexOf(':') + 1).replace('_', ' ')), 0.9F, HoloStyle.MUTED);
        }
        if (!online) {
            parts.wrapped(new Area(RIGHT + 10, 120, W - 20, 60), Component.translatable(advice(WrightsClientState.digitalTrouble)), 0.95F, JobText.WAITS);
        }
        if (WrightsConfig.allowLink()) {
            parts.button("unlink", new Area(RIGHT + 10, 192, 110, 18), Component.translatable("menu.wrights.link_undo"), false, () -> send.accept(new BlueprintPayloads.BindDigital(BlockPos.ZERO, true)));
        }
    }
}
