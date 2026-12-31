package com.wrights.client;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.drone.Swarm;
import com.wrights.drone.Wrightports;
import com.wrights.energy.FusionCore;
import com.wrights.energy.PortEnergy;
import com.wrights.item.ControllerItem;
import com.wrights.item.PersonalWrightportItem;
import com.wrights.network.BlueprintPayloads.JobLine;
import com.wrights.platform.client.Draw;

/**
 * The Personal Wrightport while playing: a tiny panel in a corner about the one that is worn, and what the clicks do
 * while one is held. All of it is read from the worn item and the list of jobs, which the server sends when they change.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
final class PortHud {
    static final int TOP_LEFT = 0;
    static final int TOP_RIGHT = 1;
    static final int BOTTOM_LEFT = 2;
    static final int BOTTOM_RIGHT = 3;

    static final int WIDTH = 104;
    private static final int ROW = 8;
    /** Room under the lowest line of the chat, which ends 40 over the bottom. The whole panel fits there. */
    private static final int CHAT = 40;
    private static final float TEXT = 0.75F;

    /** What the job line says beside the name. */
    enum Doing {
        WORKING, PAUSED, WAITING, UNDOING
    }

    /**
     * @param power whether wrights need power on this server
     * @param out   how many of the wrights are out of the port now
     * @param job   the name of the job they are on, or null
     */
    record Look(boolean power, int stored, int capacity, FusionCore.State core, int wrights, int bays, int out, @Nullable String job, int percent, Doing doing) {
        int height() {
            return 7 + (power ? 11 : 0) + ROW * (1 + (core == FusionCore.State.NONE ? 0 : 1) + (job == null ? 0 : 1)) - 3;
        }
    }

    @Nullable
    private static Look look;
    private static int lookedAt = -1;

    private PortHud() {
    }

    // ------------------------------------------------------------------ what it says

    /** Once a tick is enough, whatever the number of pictures. */
    @Nullable
    private static Look now(LocalPlayer player) {
        if (lookedAt != player.tickCount) {
            lookedAt = player.tickCount;
            look = of(Wrightports.worn(player), WrightsClientState.jobs);
        }
        return look;
    }

    @Nullable
    static Look of(ItemStack port, List<JobLine> jobs) {
        if (port.isEmpty()) {
            return null;
        }
        Swarm swarm = Swarm.from(port);
        int out = (int) swarm.units().stream().filter(unit -> WrightsClientState.wrightAway(unit.id())).count();
        JobLine job = job(swarm, jobs);
        return new Look(WrightsConfig.energyOn(), PortEnergy.itemStored(port), PortEnergy.itemCapacity(port), FusionCore.state(port), swarm.units().size(), swarm.slots(), out,
                job == null ? null : job.name() == null || job.name().isBlank() ? Component.translatable("menu.wrights.job").getString() : job.name(),
                job == null ? 0 : WrightsClientState.percent(job), job == null ? Doing.WORKING : doing(job));
    }

    /** The job wrights of this port are on. One that goes on comes before one that is paused or waits. */
    @Nullable
    static JobLine job(Swarm swarm, List<JobLine> jobs) {
        JobLine found = null;
        for (JobLine job : jobs) {
            if (job.finished() || job.saving() || JobList.idle(job) || job.crew().stream().noneMatch(swarm::contains)) {
                continue;
            }
            if (doing(job) == Doing.WORKING) {
                return job;
            }
            found = found == null ? job : found;
        }
        return found;
    }

    private static Doing doing(JobLine job) {
        return job.paused() ? Doing.PAUSED : job.undoing() ? Doing.UNDOING : JobList.waits(job) ? Doing.WAITING : Doing.WORKING;
    }

    // ------------------------------------------------------------------ where it goes

    /**
     * The panel's left and top. From its corner it moves up or down past everything that is there already.
     *
     * @param taken boxes with left, top, right and bottom
     * @return null when there is no room
     */
    @Nullable
    static int[] place(int corner, int height, int screenW, int screenH, List<int[]> taken) {
        boolean top = corner == TOP_LEFT || corner == TOP_RIGHT;
        int x = corner == TOP_LEFT || corner == BOTTOM_LEFT ? 4 : screenW - 4 - WIDTH;
        int y = top ? 4 : screenH - 1 - height;
        for (int tries = 0; tries <= taken.size(); tries++) {
            int[] hit = null;
            for (int[] box : taken) {
                if (x < box[2] && x + WIDTH > box[0] && y < box[3] && y + height > box[1]) {
                    hit = box;
                    break;
                }
            }
            if (y < 1 || y + height > screenH) {
                return null;
            }
            if (hit == null) {
                return new int[] {x, y};
            }
            y = top ? hit[3] + 2 : hit[1] - 2 - height;
        }
        return null;
    }

    /** What the game itself has on the screen. The bars are those over the hotbar, with armour and air. */
    static List<int[]> game(int screenW, int screenH, int bars) {
        int middle = screenW / 2;
        List<int[]> taken = new java.util.ArrayList<>();
        // The hotbar with the off hand and the attack meter beside it, the bars over it, and the short message over those.
        taken.add(new int[] {HudAnchor.hotbarLeft(screenW) - 30, screenH - 24, HudAnchor.hotbarRight(screenW) + 30, screenH});
        taken.add(new int[] {HudAnchor.hotbarLeft(screenW), screenH - bars - 10, HudAnchor.hotbarRight(screenW), screenH});
        taken.add(new int[] {middle - 160, screenH - Math.max(bars + 9, 68) - 5, middle + 160, screenH - Math.max(bars + 9, 68) + 6});
        return taken;
    }

    private static List<int[]> taken(Minecraft minecraft, int screenW, int screenH) {
        List<int[]> taken = game(screenW, screenH, Math.max(minecraft.gui.leftHeight, minecraft.gui.rightHeight));
        taken.addAll(WrightsHud.taken());
        int chat = ChatComponent.getHeight((minecraft.gui.getChat().isChatFocused() ? minecraft.options.chatHeightFocused() : minecraft.options.chatHeightUnfocused()).get());
        taken.add(new int[] {0, screenH - CHAT - chat, ChatComponent.getWidth(minecraft.options.chatWidth().get()) + 12, screenH - CHAT});
        if (LessonCard.shown(minecraft)) {
            taken.add(new int[] {0, 0, LessonCard.W + 8, LessonCard.H + 6});
        }
        int good = 0;
        int bad = 0;
        for (MobEffectInstance effect : minecraft.player.getActiveEffects()) {
            if (effect.showIcon()) {
                if (effect.getEffect().value().isBeneficial()) {
                    good++;
                } else {
                    bad++;
                }
            }
        }
        if (good + bad > 0) {
            taken.add(new int[] {screenW - 25 * Math.max(good, bad) - 1, 0, screenW, bad > 0 ? 53 : 27});
        }
        if (minecraft.options.showSubtitles().get()) {
            taken.add(new int[] {screenW - 160, screenH - 90, screenW, screenH - 28});
        }
        return taken;
    }

    // ------------------------------------------------------------------ drawing

    /** After the mod's other boxes, so that it knows where they are. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHud(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || !WrightsClientConfig.PORT_PANEL.get() || minecraft.options.hideGui || minecraft.screen != null || player.isSpectator()
                || minecraft.getDebugOverlay().showDebugScreen() || ControllerItem.isHeld(player) && WrightsInput.HOLD_MENU.isOpen()) {
            return;
        }
        Look now = now(player);
        if (now == null) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        int[] at = place(WrightsClientConfig.PORT_PANEL_CORNER.get(), now.height(), graphics.guiWidth(), graphics.guiHeight(), taken(minecraft, graphics.guiWidth(), graphics.guiHeight()));
        if (at != null) {
            draw(graphics, now, at[0], at[1]);
        }
    }

    static void draw(GuiGraphics graphics, Look now, int x, int y) {
        WrightsUi.hudPanel(graphics, x, y, WIDTH, now.height());
        HoloDraw draw = new HoloDraw(graphics);
        int row = y + 4;
        if (now.power) {
            boolean free = now.core == FusionCore.State.RUNNING;
            float part = now.capacity <= 0 ? 0F : Math.clamp(now.stored / (float) now.capacity, 0F, 1F);
            int color = free ? HoloStyle.TEXT : part < 0.25F ? MenuParts.BAD : part < 0.5F ? HoloStyle.NOTE : MenuParts.GOOD;
            row(draw, x, row, Component.translatable("hud.wrights.port_power", ModulePick.brief(now.stored), ModulePick.brief(now.capacity)), HoloStyle.TEXT,
                    Component.literal(free ? "\u221E" : (int) (part * 100) + "%"), color);
            draw.bar(x + 6, row + 7, WIDTH - 12, 2, 10, free ? 1F : part, color);
            Draw.flush(graphics);
            row += 11;
        }
        row(draw, x, row, Component.translatable("hud.wrights.port_wrights", now.wrights, now.bays), HoloStyle.TEXT,
                now.wrights == 0 ? Component.empty() : now.out == 0 ? Component.translatable("hud.wrights.port_home") : Component.translatable("hud.wrights.port_out", now.out),
                now.out == 0 ? HoloStyle.MUTED : HoloStyle.CYAN);
        row += ROW;
        if (now.core != FusionCore.State.NONE) {
            row(draw, x, row, Component.translatable("item.wrights.fusion_core_module"), HoloStyle.TEXT, switch (now.core) {
                case RUNNING -> Component.translatable("hud.wrights.port_core_on");
                case OFF -> Component.translatable("hud.wrights.port_core_off");
                default -> Component.translatable("hud.wrights.port_core_charging", ModulePick.brief(now.stored), ModulePick.brief(FusionCore.startsAt(now.capacity)));
            }, now.core == FusionCore.State.RUNNING ? MenuParts.GOOD : now.core == FusionCore.State.OFF ? MenuParts.BAD : HoloStyle.NOTE);
            row += ROW;
        }
        if (now.job != null) {
            Component state = now.doing == Doing.PAUSED ? Component.translatable("menu.wrights.paused") : now.doing == Doing.WAITING ? Component.translatable("hud.wrights.port_job_waits")
                    : Component.literal(now.percent + "%");
            row(draw, x, row, Component.literal(now.job), HoloStyle.LIGHT_CYAN, state, now.doing == Doing.WORKING ? HoloStyle.CYAN : HoloStyle.NOTE);
        }
    }

    /** A name on the left, cut when it is too long, and what it is now on the right. */
    private static void row(HoloDraw draw, int x, int y, Component name, int color, Component value, int valueColor) {
        float wide = Math.min(WIDTH / 2F, draw.font.width(value) * TEXT);
        draw.text(value, x + WIDTH - 6 - wide, y, wide, TEXT, valueColor);
        float room = WIDTH - 12 - wide - (wide > 0 ? 4 : 0);
        // Cut at this size and not made smaller still.
        draw.text(draw.cut(name.getString(), room, TEXT / 0.75F), x + 6, y, room, TEXT, color);
    }

    // ------------------------------------------------------------------ held in the hand

    /** The port a right-click would use now, or null. */
    @Nullable
    private static ItemStack held(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.screen != null || player.isSpectator() || ControllerItem.isHeld(player)) {
            return null;
        }
        ItemStack stack = player.getMainHandItem().isEmpty() ? player.getOffhandItem() : player.getMainHandItem();
        return stack.getItem() instanceof PersonalWrightportItem ? stack : null;
    }

    /** The name of the port stands on the panel, so the game does not write it there as well. */
    @SubscribeEvent
    public static void onItemName(RenderGuiLayerEvent.Pre event) {
        if (event.getName().equals(VanillaGuiLayers.SELECTED_ITEM_NAME) && held(Minecraft.getInstance()) != null) {
            event.setCanceled(true);
        }
    }

    /** What the clicks do while a port is held, where the help of the controller stands. False when none is held. */
    static boolean drawHeld(GuiGraphics graphics, Minecraft minecraft) {
        ItemStack port = held(minecraft);
        if (port == null) {
            return false;
        }
        Component name = port.getHoverName();
        Component[] lines = {Component.translatable(Wrightports.worn(minecraft.player).isEmpty() ? "hud.wrights.port_wear" : "hud.wrights.port_swap"),
                Component.translatable("hud.wrights.port_open")};
        int most = HudAnchor.lineWidth(graphics.guiWidth());
        int nameWidth = Math.min(most, minecraft.font.width(name) + 16);
        int width = Math.min(most, Math.max(minecraft.font.width(lines[0]), minecraft.font.width(lines[1])) + 16);
        int stackWidth = Math.max(nameWidth, width);
        int height = 6 + lines.length * 12;
        int stackHeight = height + 4 + 14;
        int x = HudAnchor.hintX(graphics.guiWidth(), stackWidth);
        int y = HudAnchor.overBars(x, HudAnchor.hintY(graphics.guiHeight(), stackHeight), stackWidth, stackHeight, graphics.guiWidth(), graphics.guiHeight());
        int center = x + stackWidth / 2;
        WrightsHud.panel(x, y, x + stackWidth, y + stackHeight);
        WrightsUi.hudPanel(graphics, center - width / 2, y, width, height, HoloStyle.EDGE, 1F);
        for (int i = 0; i < lines.length; i++) {
            WrightsUi.text(graphics, lines[i], center - width / 2 + 8, y + 4 + i * 12, width - 16, i == 0 ? HoloStyle.TEXT : HoloStyle.MUTED);
        }
        WrightsUi.hudPanel(graphics, center - nameWidth / 2, y + height + 4, nameWidth, 14);
        WrightsUi.text(graphics, name, center - nameWidth / 2 + 8, y + height + 7, nameWidth - 16, HoloStyle.CYAN);
        return true;
    }
}
