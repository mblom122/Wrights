package com.wrights.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.AssemblyTransfers;
import com.wrights.drone.HangarOps;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.item.WrightPartItem;
import com.wrights.network.BlueprintPayloads;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/**
 * The hangar part of a wrightport screen: the seven part sockets laid out like the drone (four rotors,
 * core, chassis, fabricator), the storage bays, the BUILD / TAKE / MARK buttons, Upgrade and the help line.
 * The sockets only show: parts are changed in an assembler.
 * Positions come from the host's {@link HangarSpec}; the art is the host's texture. Wrights out of the
 * hangar keep their bay but are locked until they dock.
 */
final class WrightManagePanel {
    /** Add dialog: 1–10 count grid (5×2). */
    private static final int ADD_GRID_COLS = 5;
    private static final int ADD_GRID_ROWS = 2;
    private static final int ADD_BTN_H = 18;
    private static final int ADD_BTN_GAP = 4;

    private boolean open;
    /** Hangar bay index always selected (0 = slot 1). Never -1 while the panel is open. */
    private int expanded = 0;
    /** The Add dialog is up. */
    private boolean adding;
    /** When set, wrights that are not ready are ordered in the Advanced Assembler. */
    private boolean orderRest;
    private final Set<UUID> checked = new HashSet<>();
    private int panelX;
    private int panelY;

    boolean isOpen() {
        return open;
    }

    /** True while the Add dialog covers the hangar. */
    boolean dialogOpen() {
        return open && adding;
    }

    boolean closeTop() {
        if (!adding) {
            return false;
        }
        adding = false;
        return true;
    }

    void setActive(boolean active) {
        if (active) {
            if (!open) {
                open = true;
                UpgradeNeeds.reset();
                expanded = 0;
                adding = false;
                checked.clear();
            }
            return;
        }
        open = false;
        adding = false;
    }

    void resetView() {
        expanded = 0;
        adding = false;
        checked.clear();
    }

    /** Keep a valid bay slot selected; defaults to slot 1 (index 0). */
    private void ensureSelected() {
        if (expanded < 0 || expanded >= HangarBay.SLOTS) {
            expanded = 0;
        }
    }

    /** The parts of the selected wright, or null when the selected bay is empty. */
    Loadout selectedParts(ManageHost screen) {
        Swarm swarm = screen.swarm();
        return expanded >= 0 && expanded < swarm.units().size() ? swarm.units().get(expanded).parts() : null;
    }

    /** True when the selected wright is out of the hangar. */
    boolean selectedAway(ManageHost screen) {
        return away(screen, screen.swarm(), expanded);
    }

    /** Parts fitted out of the seven sockets. */
    static int fitted(Loadout parts) {
        if (parts == null) {
            return 0;
        }
        int count = 0;
        for (PartSlot slot : PartSlot.values()) {
            count += parts.count(slot);
        }
        return count;
    }

    private void place(ManageHost screen) {
        panelX = screen.areaX();
        panelY = screen.areaY();
    }

    void render(ManageHost screen, GuiGraphics graphics, int mouseX, int mouseY) {
        place(screen);
        HangarSpec spec = screen.spec();
        Swarm swarm = screen.swarm();
        ensureSelected();
        boolean live = !adding;
        int hoverBay = live ? spec.bayAt(panelX, panelY, mouseX, mouseY) : -1;
        for (int i = 0; i < HangarBay.SLOTS; i++) {
            int sx = panelX + spec.bays[i][0];
            int sy = panelY + spec.bays[i][1];
            int size = spec.baySize;
            boolean hovered = hoverBay == i;
            if (i < swarm.units().size()) {
                Swarm.Unit unit = swarm.units().get(i);
                boolean locked = away(screen, swarm, i);
                if (locked) {
                    checked.remove(unit.id());
                }
                HangarBay.drawSlot(graphics, screen.font(), sx, sy, size, WrightItem.stack(unit),
                        checked.contains(unit.id()), i == expanded, locked, hovered, false);
                if (!unit.parts().complete()) {
                    // Missing parts: an amber corner tab, the wright stays docked until every slot is filled.
                    int cx = sx + size - 7;
                    graphics.pose().pushPose();
                    graphics.pose().translate(0.0F, 0.0F, 250.0F);
                    graphics.fill(cx, sy + 2, cx + 5, sy + 7, 0xFF1A0E04);
                    graphics.fill(cx + 1, sy + 3, cx + 4, sy + 6, PixelUi.AMBER);
                    graphics.pose().popPose();
                }
            } else if (i >= swarm.slots()) {
                // A bay this port does not have yet: it takes more Wright Bay Upgrades.
                HangarSpec.bayCover(graphics, sx, sy);
            } else {
                HangarBay.drawSlot(graphics, screen.font(), sx, sy, size, ItemStack.EMPTY,
                        false, i == expanded, false, hovered, false);
            }
        }
        drawSockets(graphics, screen, swarm, live ? mouseX : -1, live ? mouseY : -1);
        drawActions(graphics, screen, swarm, live ? mouseX : -1, live ? mouseY : -1);
        drawCount(graphics, spec, swarm);
        drawHelp(graphics, screen, mouseX, mouseY);
    }

    private void drawCount(GuiGraphics graphics, HangarSpec spec, Swarm swarm) {
        String text = swarm.units().size() + "/" + swarm.slots();
        if (spec.countLabel) {
            text = Component.translatable("screen.wrights.port_bays").getString() + " " + text;
        }
        int color = swarm.room() <= 0 ? PixelUi.AMBER : spec.countLabel ? PixelUi.TEXT : PixelUi.TEXT_D;
        if (spec.countCentered) {
            PixelUi.centered(graphics, panelX + spec.countX, panelY + spec.countY, text, color, 0);
        } else {
            PixelUi.text(graphics, panelX + spec.countX, panelY + spec.countY, text, color);
        }
    }

    /** The fitted part in socket {@code socket}, or empty. A rotor socket holds a rotor while it is one of the fitted ones. */
    private static ItemStack socketStack(Loadout parts, int socket) {
        if (parts == null) {
            return ItemStack.EMPTY;
        }
        PartSlot slot = HangarSpec.SOCKET_PART[socket];
        int tier = parts.tier(slot);
        if (tier < WrightTier.SCOUT || (slot == PartSlot.ROTOR && socket >= parts.rotors())) {
            return ItemStack.EMPTY;
        }
        Item item = slot.item(tier);
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }

    private void drawSockets(GuiGraphics graphics, ManageHost screen, Swarm swarm, int mouseX, int mouseY) {
        HangarSpec spec = screen.spec();
        Loadout parts = selectedParts(screen);
        boolean locked = parts != null && away(screen, swarm, expanded);
        int size = spec.socketSize;
        int hover = spec.socketAt(panelX, panelY, mouseX, mouseY);
        for (int i = 0; i < HangarSpec.SOCKETS; i++) {
            int x = panelX + spec.sockets[i][0];
            int y = panelY + spec.sockets[i][1];
            ItemStack stack = socketStack(parts, i);
            if (!stack.isEmpty()) {
                HangarSpec.filledSocket(graphics, x, y, size);
                int pad = (size - 16) / 2;
                graphics.renderItem(stack, x + pad, y + pad);
                if (locked) {
                    graphics.pose().pushPose();
                    graphics.pose().translate(0.0F, 0.0F, 250.0F);
                    graphics.fill(x + 1, y + 1, x + size - 1, y + size - 1, 0x88060C14);
                    graphics.pose().popPose();
                }
            } else if (parts != null) {
                // The selected wright still needs this part.
                PixelUi.box(graphics, x - 1, y - 1, size + 2, size + 2, PixelUi.AMBER);
            }
            if (hover == i && parts != null && !locked) {
                graphics.pose().pushPose();
                graphics.pose().translate(0.0F, 0.0F, 250.0F);
                HangarBay.hangarHoverTint(graphics, x, y, size);
                graphics.pose().popPose();
            }
        }
    }

    /** Whether action {@code k} can do anything right now. */
    private boolean actionEnabled(ManageHost screen, Swarm swarm, int k) {
        boolean selected = expanded >= 0 && expanded < swarm.units().size() && !away(screen, swarm, expanded);
        int marked = markedCount(screen, swarm);
        return switch (k) {
            case HangarSpec.ACTION_BUILD -> swarm.room() > 0;
            case HangarSpec.ACTION_TAKE -> marked > 0 || selected;
            case HangarSpec.ACTION_MARK -> swarm.units().size() - awayCount(screen, swarm) > 0;
            case HangarSpec.ACTION_SEND -> selected && refusal(screen, swarm) == null;
            default -> false;
        };
    }

    /** Why the selected wright cannot go to the Advanced Assembler, or null. */
    private AssemblyTransfers.Send refusal(ManageHost screen, Swarm swarm) {
        return AssemblyTransfers.refusal(swarm.units().get(expanded).parts(), away(screen, swarm, expanded),
                node -> Research.has(screen.minecraft().player, node));
    }

    /** The selected wright when it can be sent, or null. */
    private Swarm.Unit sendable(ManageHost screen, Swarm swarm) {
        return actionEnabled(screen, swarm, HangarSpec.ACTION_SEND) ? swarm.units().get(expanded) : null;
    }

    private Component sendHelp(ManageHost screen, Swarm swarm) {
        if (expanded < 0 || expanded >= swarm.units().size()) {
            return Component.translatable("screen.wrights.help_upgrade_none");
        }
        AssemblyTransfers.Send refusal = refusal(screen, swarm);
        Loadout parts = swarm.units().get(expanded).parts();
        if (refusal == AssemblyTransfers.Send.NOT_RESEARCHED) {
            return Research.needs(AssemblyTransfers.missingResearch(parts, node -> Research.has(screen.minecraft().player, node)));
        }
        if (refusal == null && !AssemblyPlan.whole(parts)) {
            return Component.translatable("item.wrights.wright.make_whole");
        }
        return refusal != null ? Component.translatable(refusal.key())
                : Component.translatable("screen.wrights.help_upgrade", Component.translatable(WrightTier.nameKey(AssemblyTransfers.target(parts))));
    }

    private void drawActions(GuiGraphics graphics, ManageHost screen, Swarm swarm, int mouseX, int mouseY) {
        HangarSpec spec = screen.spec();
        int hover = spec.actionAt(panelX, panelY, mouseX, mouseY);
        int home = swarm.units().size() - awayCount(screen, swarm);
        boolean allMarked = home > 0 && markedCount(screen, swarm) == home;
        spec.coverOldButton(graphics, panelX, panelY);
        for (int k : HangarSpec.ACTIONS) {
            int[] a = spec.actions[k];
            int x = panelX + a[0];
            int y = panelY + a[1];
            boolean enabled = actionEnabled(screen, swarm, k);
            if (k == HangarSpec.ACTION_SEND) {
                graphics.fill(x, y, x + a[2], y + a[3], 0xFF1D242B);
                Swarm.Unit unit = sendable(screen, swarm);
                boolean lacks = unit != null && UpgradeNeeds.lacks(UpgradeNeeds.of(unit));
                PixelUi.box(graphics, x, y, a[2], a[3], lacks ? PixelUi.AMBER : enabled ? PixelUi.GREEN : 0xFF3A444D);
                PixelUi.centered(graphics, x + a[2] / 2, y + (a[3] - 8) / 2, Component.translatable("screen.wrights.upgrade_send").getString(),
                        PixelUi.TEXT, 0);
            }
            if (!enabled) {
                graphics.fill(x, y, x + a[2], y + a[3], 0x99101418);
            } else if (hover == k) {
                graphics.fill(x + 1, y + 2, x + a[2] - 1, y + a[3] - 1, 0x30FFFFFF);
            }
            if (k == HangarSpec.ACTION_MARK && allMarked) {
                // MARK is switched on: every wright here is marked.
                PixelUi.box(graphics, x, y, a[2], a[3], PixelUi.GREEN);
            }
        }
    }

    /** The help line: a notice, or what is under the mouse, or the screen's hint. */
    private void drawHelp(GuiGraphics graphics, ManageHost screen, int mouseX, int mouseY) {
        HangarSpec spec = screen.spec();
        Component notice = noticeTip();
        int color = PixelUi.TEXT;
        Component text;
        if (!notice.getString().isEmpty()) {
            text = notice;
            color = WrightsClientState.noticeColor != 0 ? WrightsClientState.noticeColor : PixelUi.TEXT;
        } else {
            text = !adding ? helpAt(screen, mouseX, mouseY) : null;
            if (text == null) {
                text = Component.translatable("screen.wrights.hangar_hint");
            }
        }
        PixelUi.text(graphics, panelX + spec.helpX, panelY + spec.helpY, PixelUi.clip(text.getString(), spec.helpW), color);
    }

    private Component helpAt(ManageHost screen, int mouseX, int mouseY) {
        HangarSpec spec = screen.spec();
        int action = spec.actionAt(panelX, panelY, mouseX, mouseY);
        if (action == HangarSpec.ACTION_SEND) {
            return sendHelp(screen, screen.swarm());
        }
        if (action >= 0) {
            return Component.translatable(switch (action) {
                case HangarSpec.ACTION_BUILD -> "screen.wrights.help_build";
                case HangarSpec.ACTION_TAKE -> "screen.wrights.help_take";
                default -> "screen.wrights.help_mark";
            });
        }
        int socket = spec.socketAt(panelX, panelY, mouseX, mouseY);
        if (socket >= 0) {
            return Component.translatable(socketStack(selectedParts(screen), socket).isEmpty()
                    ? "screen.wrights.help_socket_empty" : "message.wrights.parts_in_assembler");
        }
        int bay = spec.bayAt(panelX, panelY, mouseX, mouseY);
        if (bay >= 0) {
            Swarm swarm = screen.swarm();
            if (bay >= swarm.slots()) {
                return Component.translatable("screen.wrights.help_bay_locked");
            }
            return Component.translatable(bay < swarm.units().size() ? "screen.wrights.help_bay" : "screen.wrights.help_bay_empty");
        }
        return screen.helpAt(mouseX, mouseY);
    }

    /** Dialog over everything, or the part / wright tooltip under the mouse. */
    void renderOverlay(ManageHost screen, GuiGraphics graphics, int mouseX, int mouseY) {
        if (!open) {
            return;
        }
        place(screen);
        Swarm swarm = screen.swarm();
        if (adding) {
            graphics.pose().pushPose();
            graphics.pose().translate(0.0F, 0.0F, 400.0F);
            renderDialog(screen, graphics, mouseX, mouseY);
            graphics.pose().popPose();
            return;
        }
        if (!carriedStack(screen).isEmpty()) {
            return;
        }
        if (drawPartTooltip(graphics, screen, swarm, mouseX, mouseY)) {
            return;
        }
        Swarm.Unit unit = screen.spec().actionAt(panelX, panelY, mouseX, mouseY) == HangarSpec.ACTION_SEND ? sendable(screen, swarm) : null;
        if (unit != null) {
            List<Component> lines = UpgradeNeeds.tooltip(AssemblyTransfers.target(unit.parts()), UpgradeNeeds.of(unit));
            if (!AssemblyPlan.whole(unit.parts())) {
                lines.set(0, Component.translatable("item.wrights.wright.make_whole"));
            }
            graphics.renderComponentTooltip(screen.font(), lines, mouseX, mouseY);
            return;
        }
        int bay = screen.spec().bayAt(panelX, panelY, mouseX, mouseY);
        if (bay >= 0 && bay < swarm.units().size()) {
            graphics.renderTooltip(screen.font(), WrightItem.stack(swarm.units().get(bay)), mouseX, mouseY);
        }
    }

    /** Red tip for 1.4s when trying to edit a wright that is not in the hangar. */
    private void warnAway() {
        WrightsClientState.showNotice(Component.translatable("message.wrights.wright_away"), 0xFFFF5555);
    }

    private static ItemStack carriedStack(ManageHost screen) {
        if (screen.minecraft().player == null || screen.minecraft().player.containerMenu == null) {
            return ItemStack.EMPTY;
        }
        return screen.minecraft().player.containerMenu.getCarried();
    }

    private Component noticeTip() {
        long now = System.currentTimeMillis();
        if (WrightsClientState.notice != null && now < WrightsClientState.noticeUntil
                && !WrightsClientState.notice.getString().isEmpty()) {
            return WrightsClientState.notice;
        }
        return Component.empty();
    }

    /** Mouse tooltip for a part socket: name and stats. */
    private boolean drawPartTooltip(GuiGraphics graphics, ManageHost screen, Swarm swarm, int mouseX, int mouseY) {
        if (expanded < 0 || expanded >= swarm.units().size()) {
            return false;
        }
        int hit = screen.spec().socketAt(panelX, panelY, mouseX, mouseY);
        if (hit < 0) {
            return false;
        }
        PartSlot slot = HangarSpec.SOCKET_PART[hit];
        Loadout parts = swarm.units().get(expanded).parts();
        int tier = parts.tier(slot);
        List<Component> lines = new ArrayList<>();
        if (socketStack(parts, hit).isEmpty()) {
            lines.add(Component.translatable("screen.wrights.part_empty", Component.translatable(slot.nameKey())).withColor(0xFFAAAAAA));
        } else {
            lines.add(Component.translatable(slot.onWrightKey(tier)).withColor(WrightTier.textColor(tier) & 0xFFFFFF));
            lines.addAll(WrightPartItem.stats(slot, tier));
            if (slot == PartSlot.ROTOR) {
                lines.add(Component.translatable("item.wrights.wright.rotors", parts.rotors(), Loadout.ROTORS)
                        .withStyle(net.minecraft.ChatFormatting.GRAY));
            }
        }
        lines.add(Component.translatable(AssemblyPlan.whole(parts) ? "message.wrights.parts_in_assembler" : "item.wrights.wright.make_whole")
                .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        graphics.renderComponentTooltip(screen.font(), lines, mouseX, mouseY);
        return true;
    }

    boolean mouseClicked(ManageHost screen, double mouseX, double mouseY, int button) {
        if (!open || (button != 0 && button != 1)) {
            return false;
        }
        place(screen);
        if (adding) {
            return button == 0 && dialogClick(screen, mouseX, mouseY);
        }
        HangarSpec spec = screen.spec();
        Swarm swarm = screen.swarm();
        int bayHit = spec.bayAt(panelX, panelY, mouseX, mouseY);
        if (button == 1) {
            if (bayHit >= 0 && bayHit < swarm.units().size()) {
                return takeWright(screen, swarm, bayHit);
            }
            return false;
        }
        int action = spec.actionAt(panelX, panelY, mouseX, mouseY);
        if (action >= 0) {
            if (actionEnabled(screen, swarm, action)) {
                runAction(screen, swarm, action);
                click(screen);
            }
            return true;
        }
        if (spec.socketAt(panelX, panelY, mouseX, mouseY) >= 0) {
            WrightsClientState.showNotice(Component.translatable("message.wrights.parts_in_assembler"), 0xFFFF5555);
            return true;
        }
        if (bayHit >= 0) {
            return hangarClick(screen, swarm, bayHit, mouseX, mouseY);
        }
        return false;
    }

    private static void click(ManageHost screen) {
        UiSounds.play(com.wrights.sound.ModSounds.UI_CLICK);
    }

    private void runAction(ManageHost screen, Swarm swarm, int action) {
        switch (action) {
            case HangarSpec.ACTION_BUILD -> {
                if (!depositCarriedWright(screen, swarm)) {
                    tryOpenAdd(screen);
                }
            }
            case HangarSpec.ACTION_TAKE -> removeSelected(screen);
            case HangarSpec.ACTION_MARK -> toggleAll(screen, swarm);
            case HangarSpec.ACTION_SEND -> {
                if (screen.requireTool()) {
                    screen.edit(HangarOps.SEND, expanded);
                }
            }
            default -> {
            }
        }
    }


    private boolean takeWright(ManageHost screen, Swarm swarm, int slot) {
        if (slot < 0 || slot >= swarm.units().size() || !screen.requireTool()) {
            return true;
        }
        if (away(screen, swarm, slot)) {
            warnAway();
            return true;
        }
        UUID id = swarm.units().get(slot).id();
        screen.edit(HangarOps.TAKE, slot);
        // Units above the removed index shift down; keep the same bay cell when it was selected.
        if (expanded > slot) {
            expanded--;
        }
        ensureSelected();
        checked.remove(id);
        return true;
    }

    private boolean hangarClick(ManageHost screen, Swarm swarm, int slot, double mouseX, double mouseY) {
        if (slot < swarm.units().size()) {
            Swarm.Unit unit = swarm.units().get(slot);
            boolean locked = away(screen, swarm, slot);
            int sx = panelX + screen.spec().bays[slot][0];
            int sy = panelY + screen.spec().bays[slot][1];
            if (!locked && hit(mouseX, mouseY, sx + 2, sy + 2, 8, 8)) {
                toggle(unit.id());
                return true;
            }
            if (Screen.hasShiftDown()) {
                return takeWright(screen, swarm, slot);
            }
            expanded = slot;
            return true;
        }
        if (slot >= swarm.slots()) {
            return true;
        }
        // Drop a wright from the cursor into an empty bay (same as shift-click from the bag).
        if (depositCarriedWright(screen, swarm)) {
            return true;
        }
        tryOpenAdd(screen);
        return true;
    }

    /** Places one wright from the menu cursor into the hangar when there is room. */
    private boolean depositCarriedWright(ManageHost screen, Swarm swarm) {
        ItemStack carried = carriedStack(screen);
        if (!(carried.getItem() instanceof WrightItem) || carried.isEmpty()) {
            return false;
        }
        if (!screen.requireTool() || roomLeft(swarm) <= 0) {
            return true;
        }
        int next = swarm.units().size();
        screen.batch(HangarOps.ADD_STOCK, 1, new int[0]);
        expanded = Math.min(next, HangarBay.SLOTS - 1);
        return true;
    }

    boolean mouseScrolled(ManageHost screen, double mouseX, double mouseY, double delta) {
        if (!open) {
            return false;
        }
        if (adding) {
            return true;
        }
        return false;
    }

    private void tryOpenAdd(ManageHost screen) {
        if (!screen.requireTool() || roomLeft(screen.swarm()) <= 0) {
            return;
        }
        PacketDistributor.sendToServer(new BlueprintPayloads.DigitalInfoRequest());
        boolean stock = canAddFromStock(screen);
        if (!stock && !canOrder(screen) && !creative(screen)) {
            WrightsClientState.showNotice(Component.translatable("screen.wrights.manage_no_wrights"), 0xFFFF5555);
            WrightsClientState.noticeUntil = System.currentTimeMillis() + 2800L;
            return;
        }
        adding = true;
        orderRest = false;
    }

    private static boolean creative(ManageHost screen) {
        return screen.minecraft().player != null && screen.minecraft().player.getAbilities().instabuild;
    }

    private static boolean canAddFromStock(ManageHost screen) {
        return creative(screen) || readyWrights(screen) > 0;
    }

    /** Whether the player can have an Advanced Assembler. If they have one, and it runs, only the server knows. */
    private static boolean canOrder(ManageHost screen) {
        return Research.has(screen.minecraft().player, ResearchNode.ADVANCED_ASSEMBLER);
    }

    private static int inventoryWrights(ManageHost screen) {
        return held(screen);
    }

    private static int networkWrights(ManageHost screen) {
        long stock = digitalStock(ModItems.WRIGHT.get());
        return stock > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) stock;
    }

    /** True when count fits hangar room and stock (plus what may be ordered). */
    private boolean canAddCount(ManageHost screen, int count) {
        if (count <= 0 || count > roomLeft(screen.swarm()) || !screen.toolHeld()) {
            return false;
        }
        if (creative(screen)) {
            return true;
        }
        if (count <= readyWrights(screen)) {
            return true;
        }
        return orderRest && canOrder(screen);
    }

    private static int addDialogH() {
        // Title + label + 5×2 grid + craft check + close row.
        return 12 + 12 + 16 + 8 + ADD_GRID_ROWS * ADD_BTN_H + (ADD_GRID_ROWS - 1) * ADD_BTN_GAP + 12 + 14 + 10 + 22;
    }

    private static int addGridX(int dx) {
        return dx + 12;
    }

    private static int addGridY(int dy) {
        return dy + 12 + 12 + 16 + 8;
    }

    private static int addBtnW(int dw) {
        int inner = dw - 24;
        return Math.max(24, (inner - (ADD_GRID_COLS - 1) * ADD_BTN_GAP) / ADD_GRID_COLS);
    }

    /** 1–10 under the cursor in the add grid, or 0. */
    private static int addCountAt(double mouseX, double mouseY, int dx, int dy, int dw) {
        int gridX = addGridX(dx);
        int gridY = addGridY(dy);
        int btnW = addBtnW(dw);
        int gridW = ADD_GRID_COLS * btnW + (ADD_GRID_COLS - 1) * ADD_BTN_GAP;
        int gridH = ADD_GRID_ROWS * ADD_BTN_H + (ADD_GRID_ROWS - 1) * ADD_BTN_GAP;
        if (mouseX < gridX || mouseY < gridY || mouseX >= gridX + gridW || mouseY >= gridY + gridH) {
            return 0;
        }
        int col = (int) (mouseX - gridX) / (btnW + ADD_BTN_GAP);
        int row = (int) (mouseY - gridY) / (ADD_BTN_H + ADD_BTN_GAP);
        if (col < 0 || col >= ADD_GRID_COLS || row < 0 || row >= ADD_GRID_ROWS) {
            return 0;
        }
        int cellX = gridX + col * (btnW + ADD_BTN_GAP);
        int cellY = gridY + row * (ADD_BTN_H + ADD_BTN_GAP);
        if (mouseX >= cellX + btnW || mouseY >= cellY + ADD_BTN_H) {
            return 0;
        }
        return row * ADD_GRID_COLS + col + 1;
    }

    private void removeSelected(ManageHost screen) {
        if (!screen.requireTool()) {
            return;
        }
        Swarm swarm = screen.swarm();
        int[] units = marked(screen, swarm);
        if (units.length > 0) {
            screen.batch(HangarOps.TAKE_MARKED, 0, units);
            checked.clear();
            expanded = 0;
            return;
        }
        if (expanded < 0 || expanded >= swarm.units().size()) {
            return;
        }
        if (away(screen, swarm, expanded)) {
            warnAway();
            return;
        }
        screen.edit(HangarOps.TAKE, expanded);
        expanded = Math.max(0, expanded - 1);
        ensureSelected();
    }

    private boolean dialogClick(ManageHost screen, double mouseX, double mouseY) {
        int dw = Math.min(312, Math.max(220, screen.screenWidth() - 24));
        int dh = addDialogH();
        int dx = (screen.screenWidth() - dw) / 2;
        int dy = (screen.screenHeight() - dh) / 2;
        if (mouseX < dx || mouseY < dy || mouseX >= dx + dw || mouseY >= dy + dh) {
            closeTop();
            return true;
        }
        if (hit(mouseX, mouseY, dx + dw - 78, dy + dh - 26, 66, 16)) {
            closeTop();
            return true;
        }
        if (!screen.requireTool()) {
            closeTop();
            return true;
        }
        if (!canOrder(screen)) {
            orderRest = false;
        }
        int checkY = addGridY(dy) + ADD_GRID_ROWS * ADD_BTN_H + (ADD_GRID_ROWS - 1) * ADD_BTN_GAP + 12;
        if (canOrder(screen) && hit(mouseX, mouseY, dx + 12, checkY, dw - 24, 14)) {
            orderRest = !orderRest;
            return true;
        }
        int count = addCountAt(mouseX, mouseY, dx, dy, dw);
        if (count > 0 && canAddCount(screen, count)) {
            screen.batch(orderRest ? HangarOps.ADD_COUNT : HangarOps.ADD_STOCK, count, new int[0]);
            closeTop();
        }
        return true;
    }

    private void renderDialog(ManageHost screen, GuiGraphics graphics, int mouseX, int mouseY) {
        int dw = Math.min(312, Math.max(220, screen.screenWidth() - 24));
        int dh = addDialogH();
        int dx = (screen.screenWidth() - dw) / 2;
        int dy = (screen.screenHeight() - dh) / 2;
        // Fully cover hangar icons, player inventory, and tip chrome under the modal.
        graphics.fill(0, 0, screen.screenWidth(), screen.screenHeight(), 0xFF060C14);
        WrightsUi.panel(graphics, dx, dy, dw, dh);
        graphics.drawString(screen.font(), Component.translatable("screen.wrights.manage_add_title"),
                dx + 12, dy + 12, WrightsUi.COPPER, false);
        int inv = inventoryWrights(screen);
        int network = networkWrights(screen);
        Component label = Component.translatable("screen.wrights.manage_add_sources", inv, network);
        String clipped = screen.font().plainSubstrByWidth(label.getString(), Math.max(8, dw - 24));
        graphics.drawString(screen.font(), clipped, dx + 12, dy + 28, WrightsUi.TEXT, false);
        int gridX = addGridX(dx);
        int gridY = addGridY(dy);
        int btnW = addBtnW(dw);
        for (int n = 1; n <= HangarBay.SLOTS; n++) {
            int col = (n - 1) % ADD_GRID_COLS;
            int row = (n - 1) / ADD_GRID_COLS;
            int bx = gridX + col * (btnW + ADD_BTN_GAP);
            int by = gridY + row * (ADD_BTN_H + ADD_BTN_GAP);
            boolean enabled = canAddCount(screen, n);
            drawAddCount(graphics, screen, bx, by, btnW, n, enabled, mouseX, mouseY);
        }
        boolean canOrder = canOrder(screen);
        if (!canOrder) {
            orderRest = false;
        }
        int checkY = gridY + ADD_GRID_ROWS * ADD_BTN_H + (ADD_GRID_ROWS - 1) * ADD_BTN_GAP + 12;
        drawCheck(graphics, dx + 12, checkY + 2, orderRest, canOrder, mouseX, mouseY);
        graphics.drawString(screen.font(), Component.translatable("screen.wrights.manage_add_order"),
                dx + 26, checkY + 3, canOrder ? WrightsUi.TEXT : 0xFF6E7A86, false);
        drawMini(graphics, screen, dx + dw - 78, dy + dh - 26, 66, Component.translatable("screen.wrights.manage_cancel"), mouseX, mouseY);
    }

    boolean keyPressed(ManageHost screen, int keyCode, int scanCode, int modifiers) {
        return false;
    }

    private int awayCount(ManageHost screen, Swarm swarm) {
        int count = 0;
        for (int i = 0; i < swarm.units().size(); i++) {
            if (away(screen, swarm, i)) {
                count++;
            }
        }
        return count;
    }

    private static boolean away(ManageHost screen, Swarm swarm, int index) {
        return index >= 0 && index < swarm.units().size() && screen.away(swarm.units().get(index).id());
    }

    private int markedCount(ManageHost screen, Swarm swarm) {
        int count = 0;
        for (Swarm.Unit unit : swarm.units()) {
            if (checked.contains(unit.id()) && !screen.away(unit.id())) {
                count++;
            }
        }
        return count;
    }

    private int[] marked(ManageHost screen, Swarm swarm) {
        int[] units = new int[markedCount(screen, swarm)];
        int cursor = 0;
        for (int i = 0; i < swarm.units().size(); i++) {
            Swarm.Unit unit = swarm.units().get(i);
            if (checked.contains(unit.id()) && !screen.away(unit.id())) {
                units[cursor++] = i;
            }
        }
        return units;
    }

    private void toggleAll(ManageHost screen, Swarm swarm) {
        int home = swarm.units().size() - awayCount(screen, swarm);
        if (home > 0 && markedCount(screen, swarm) == home) {
            checked.clear();
            return;
        }
        for (Swarm.Unit unit : swarm.units()) {
            if (!screen.away(unit.id())) {
                checked.add(unit.id());
            }
        }
    }

    private void toggle(UUID id) {
        if (!checked.add(id)) {
            checked.remove(id);
        }
    }

    private static int roomLeft(Swarm swarm) {
        return swarm.room();
    }

    private static int readyWrights(ManageHost screen) {
        long ready = held(screen) + digitalStock(ModItems.WRIGHT.get());
        return ready > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) ready;
    }

    private static int held(ManageHost screen) {
        if (screen.minecraft().player == null) {
            return 0;
        }
        int count = 0;
        ItemStack carried = carriedStack(screen);
        if (carried.getItem() instanceof WrightItem) {
            count += carried.getCount();
        }
        Inventory inventory = screen.minecraft().player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.getItem() instanceof WrightItem) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private static BlueprintPayloads.DigitalInfoLine digitalLine(Item item) {
        if (item == null || !WrightsClientState.digitalOnline) {
            return null;
        }
        int id = Item.getId(item);
        for (BlueprintPayloads.DigitalInfoLine line : WrightsClientState.digitalLines) {
            if (line.itemId() == id) {
                return line;
            }
        }
        return null;
    }

    private static long digitalStock(Item item) {
        BlueprintPayloads.DigitalInfoLine line = digitalLine(item);
        return line == null ? 0L : Math.max(0L, line.stock());
    }

    private static boolean hit(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    private static void drawCheck(GuiGraphics graphics, int x, int y, boolean checked, boolean enabled, int mouseX, int mouseY) {
        boolean hover = enabled && mouseX >= x && mouseX < x + 10 && mouseY >= y && mouseY < y + 10;
        graphics.fill(x, y, x + 10, y + 10, !enabled ? 0xFF141A22 : (hover ? 0xFF2C3E52 : 0xFF1A2633));
        WrightsUi.border(graphics, x, y, 10, 10, !enabled ? WrightsUi.LINE : (checked ? WrightsUi.COPPER : (hover ? WrightsUi.COPPER : WrightsUi.STEEL)));
        if (checked && enabled) {
            graphics.fill(x + 2, y + 2, x + 8, y + 8, WrightsUi.COPPER);
        }
    }

    private static void drawAddCount(GuiGraphics graphics, ManageHost screen, int x, int y, int width, int count,
            boolean enabled, int mouseX, int mouseY) {
        boolean hover = enabled && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + ADD_BTN_H;
        int fill = !enabled ? 0xFF141A22 : (hover ? 0xFF2C3E52 : 0xFF1A2633);
        graphics.fill(x, y, x + width, y + ADD_BTN_H, fill);
        WrightsUi.border(graphics, x, y, width, ADD_BTN_H, enabled ? (hover ? WrightsUi.COPPER : WrightsUi.STEEL) : WrightsUi.LINE);
        String text = Integer.toString(count);
        int color = enabled ? WrightsUi.TEXT : 0xFF6E7A86;
        graphics.drawString(screen.font(), text, x + (width - screen.font().width(text)) / 2, y + 5, color, false);
    }

    private static void drawMini(GuiGraphics graphics, ManageHost screen, int x, int y, int width, Component label, int mouseX, int mouseY) {
        boolean hover = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + 14;
        graphics.fill(x, y, x + width, y + 14, hover ? 0xFF2C3E52 : 0xFF1A2633);
        WrightsUi.border(graphics, x, y, width, 14, hover ? WrightsUi.COPPER : WrightsUi.STEEL);
        String text = screen.font().plainSubstrByWidth(label.getString(), Math.max(0, width - 6));
        graphics.drawString(screen.font(), text, x + (width - screen.font().width(text)) / 2, y + 3, WrightsUi.TEXT, false);
    }
}
