package com.wrights.client;

import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.hangar.HangarLayout;
import com.wrights.item.PortItems;
import com.wrights.item.PortModuleItem;
import com.wrights.item.PortUpgrades;
import com.wrights.menu.WrightportMenu;
import com.wrights.network.BlueprintPayloads;

/**
 * The Wright Hangar of a placed wrightport: the assembly screen with the energy cell and the seven part
 * sockets, the modules and fuel, the upgrades, the storage bays, the port tools (AREA, BIND, FIND) and the actions.
 */
public class WrightportScreen extends PixelContainerScreen<WrightportMenu> implements ManageHost, JeiPreview {
    private static final HangarSpec SPEC = HangarSpec.BLOCK;
    /** Energy cell glass, LCD and the hover box round the whole cell. */
    private static final int GLASS_X = 22;
    private static final int GLASS_Y = 49;
    private static final int GLASS_W = 14;
    private static final int GLASS_H = 77;
    private static final int LCD_X = 15;
    private static final int LCD_Y = 133;
    private static final int LCD_W = 28;
    /** Module wells (18px, top-left) and their label insets. */
    private static final int MODULE_X = 316;
    private static final int MODULE_Y = 50;
    private static final int MODULE_STEP = 22;
    private static final int LABEL_X = 337;
    private static final int FUEL_Y = 127;
    private static final int TOOL_X = 21;
    private static final int TOOL_Y = 199;
    private static final int TOOL_STEP = 24;
    private static final int TOOL_AREA = 0;
    private static final int TOOL_BIND = 1;
    private static final int TOOL_FIND = 2;
    /** The button under the port tools that opens the Storage page of this port. */
    private static final int STORAGE_X = 21;
    private static final int STORAGE_Y = 225;
    private static final int STORAGE_W = 70;
    private static final int STORAGE_H = 13;

    private final WrightManagePanel manage = new WrightManagePanel();
    private boolean energyKnown;
    private int energyStored;
    private int energyCapacity;

    public WrightportScreen(WrightportMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = SPEC.width;
        this.imageHeight = SPEC.screenHeight();
    }

    @Override
    protected void init() {
        this.imageWidth = SPEC.width;
        this.imageHeight = SPEC.screenHeight();
        super.init();
        // Leave a JEI lane on the right; sit a bit higher so hangar + inventory clear the hotbar.
        this.leftPos = JeiPreview.left(this.width, this.imageWidth);
        this.topPos = Math.max(4, (this.height - this.imageHeight) / 3);
        manage.setActive(true);
    }

    // ------------------------------------------------------------------ port

    private WrightportBlockEntity port() {
        return getMinecraft().level != null && getMinecraft().level.getBlockEntity(menu.pos()) instanceof WrightportBlockEntity port
                ? port : null;
    }

    private boolean mine() {
        WrightportBlockEntity port = port();
        return port != null && getMinecraft().player != null
                && (port.owner() == null || port.owner().equals(getMinecraft().player.getUUID()));
    }

    private BlockPos boundChest() {
        WrightportBlockEntity port = port();
        return port == null ? null : port.supplyChest();
    }

    private boolean controllerHeld() {
        return getMinecraft().player != null && com.wrights.item.ControllerItem.isHeld(getMinecraft().player);
    }

    public void acceptEnergy(BlockPos pos, int stored, int capacity) {
        if (pos != null && pos.equals(menu.pos())) {
            energyKnown = true;
            energyStored = Math.max(0, stored);
            energyCapacity = Math.max(0, capacity);
        }
    }

    private int stored() {
        WrightportBlockEntity port = port();
        return energyKnown || port == null ? energyStored : port.energyStored();
    }

    private int capacity() {
        WrightportBlockEntity port = port();
        return energyKnown || port == null ? energyCapacity : port.energyCapacity();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        // Screen coords (not local): JEI lays out beside the hangar in unscaled GUI space.
        HangarScreenEvents.postRender(this, graphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        SPEC.blit(graphics, leftPos, topPos);
        double t = EnergyCell.seconds();
        float level = EnergyCell.level(stored(), capacity());
        EnergyCell.column(graphics, leftPos + GLASS_X, topPos + GLASS_Y, GLASS_W, GLASS_H, level, t);
        EnergyCell.readout(graphics, font, leftPos + LCD_X, topPos + LCD_Y, LCD_W, level);
        drawStatus(graphics);
        drawLamps(graphics, level);
        drawModules(graphics);
        drawUpgrades(graphics);
        drawTools(graphics, mouseX, mouseY);
        manage.render(this, graphics, mouseX, mouseY);
    }

    /** Chassis tier, parts fitted and whether the selected wright can fly. */
    private void drawStatus(GuiGraphics graphics) {
        Loadout parts = manage.selectedParts(this);
        int x = leftPos + 47;
        int y = topPos + 104;
        if (parts == null) {
            graphics.drawString(font, Component.translatable("screen.wrights.hangar_none"), x, y + 10, PixelUi.TEXT_D, false);
            return;
        }
        int tier = parts.chassis();
        graphics.drawString(font, Component.translatable(WrightTier.nameKey(tier)), x, y, WrightTier.textColor(tier), false);
        int fitted = WrightManagePanel.fitted(parts);
        boolean ready = parts.complete();
        graphics.drawString(font, Component.translatable("screen.wrights.hangar_parts", fitted, HangarSpec.SOCKETS), x, y + 10,
                ready ? PixelUi.GREEN : PixelUi.AMBER, false);
        Component state = manage.selectedAway(this) ? Component.translatable("screen.wrights.hangar_away")
                : Component.translatable(ready ? "screen.wrights.hangar_ready" : "screen.wrights.hangar_not_ready");
        graphics.drawString(font, state, x, y + 19, ready ? PixelUi.TEXT : PixelUi.TEXT_D, false);
    }

    /** Left lights: the selected wright. Right lights: the port's charge. */
    private void drawLamps(GuiGraphics graphics, float level) {
        Loadout parts = manage.selectedParts(this);
        int left = parts == null ? -1 : manage.selectedAway(this) ? 0 : parts.complete() ? 2 : 1;
        int right = level < 0.15F ? 0 : level < 0.35F ? 1 : 2;
        int[] colors = {PixelUi.RED, PixelUi.AMBER, PixelUi.GREEN};
        for (int k = 0; k < 3; k++) {
            PixelUi.lamp(graphics, leftPos + 107, topPos + 180 + k * 11, colors[k], k == left);
            PixelUi.lamp(graphics, leftPos + 293, topPos + 180 + k * 11, colors[k], k == right);
        }
    }

    private void drawModules(GuiGraphics graphics) {
        boolean burner = false;
        for (int k = 0; k < PortItems.MODULE_SLOTS; k++) {
            ItemStack stack = menu.getSlot(WrightportMenu.MODULE_START + k).getItem();
            int lx = leftPos + LABEL_X;
            int ly = topPos + MODULE_Y + 2 + k * MODULE_STEP;
            if (stack.getItem() instanceof PortModuleItem module) {
                burner |= module.kind() == PortModuleItem.Kind.FUEL;
                int color = kindColor(module.kind());
                PixelUi.litIcon(graphics, kindIcon(module.kind()), lx + 7, ly + 7, color);
                PixelUi.text(graphics, lx + 13, ly + 5, kindName(module.kind()), color);
            } else {
                PixelUi.text(graphics, lx + 5, ly + 5, "EMPTY", PixelUi.dim(PixelUi.TEXT_D, 70));
            }
        }
        HangarSpec.flame(graphics, leftPos + 340, topPos + 132, burner ? menu.burnPercent() : 0);
        String time = !burner ? "OFF" : menu.burnPercent() > 0 ? WrightsHud.clock(menu.burnSeconds()) : "--";
        PixelUi.text(graphics, leftPos + 355, topPos + 139, time, burner && menu.burnPercent() > 0 ? PixelUi.ORANGE : PixelUi.TEXT_D);
    }

    /** The upgrade wells beside the energy cell, with what this player may fit under each. */
    private void drawUpgrades(GuiGraphics graphics) {
        for (PortUpgrades.Kind kind : PortUpgrades.Kind.values()) {
            int[] at = HangarLayout.moduleSlot(kind.slot());
            UpgradeWells.draw(graphics, leftPos + at[0] - 1, topPos + at[1] - 1, 18, 21, kind, upgradeStack(kind));
        }
        PixelUi.text(graphics, leftPos + 48, topPos + 42, "UPGRADES", PixelUi.TEXT_D);
    }

    private ItemStack upgradeStack(PortUpgrades.Kind kind) {
        return menu.getSlot(WrightportMenu.MODULE_START + kind.slot()).getItem();
    }

    /** The upgrade well under the mouse, or null. */
    private PortUpgrades.Kind upgradeAt(double mouseX, double mouseY) {
        for (PortUpgrades.Kind kind : PortUpgrades.Kind.values()) {
            int[] at = HangarLayout.moduleSlot(kind.slot());
            if (PixelUi.in(mouseX, mouseY, leftPos + at[0] - 1, topPos + at[1] - 1, 18, 27)) {
                return kind;
            }
        }
        return null;
    }

    static String kindIcon(PortModuleItem.Kind kind) {
        return switch (kind) {
            case SOLAR -> "sun";
            case FUEL -> "flame";
            case KINETIC -> "kinetic";
            case FUSION -> "fusion";
        };
    }

    static int kindColor(PortModuleItem.Kind kind) {
        return switch (kind) {
            case SOLAR -> PixelUi.YELLOW;
            case FUEL -> PixelUi.ORANGE;
            case KINETIC -> PixelUi.GREEN;
            case FUSION -> PixelUi.CYAN;
        };
    }

    static String kindName(PortModuleItem.Kind kind) {
        return switch (kind) {
            case SOLAR -> "SOLAR";
            case FUEL -> "FUEL";
            case KINETIC -> "KINETIC";
            case FUSION -> "FUSION";
        };
    }

    private void drawTools(GuiGraphics graphics, int mouseX, int mouseY) {
        boolean mine = mine();
        boolean bound = boundChest() != null;
        boolean[] enabled = {true, mine && controllerHeld(), mine && bound};
        boolean[] active = {
                WrightportBounds.showing(menu.pos()),
                bound,
                WrightsClientState.portChestHighlighting() && bound && boundChest().equals(WrightsClientState.portChestHighlightPos)};
        int hover = toolAt(mouseX, mouseY);
        for (int k = 0; k < 3; k++) {
            HangarSpec.tool(graphics, leftPos + TOOL_X + k * TOOL_STEP, topPos + TOOL_Y, k, enabled[k], active[k], hover == k);
        }
        if (StorageTool.allowed()) {
            PixelUi.button(graphics, leftPos + STORAGE_X, topPos + STORAGE_Y, STORAGE_W, STORAGE_H, "STORAGE", PixelUi.CYAN, overStorage(mouseX, mouseY),
                    StorageTool.lockedKey() == null);
        }
    }

    private int toolAt(double mouseX, double mouseY) {
        for (int k = 0; k < 3; k++) {
            if (PixelUi.in(mouseX, mouseY, leftPos + TOOL_X + k * TOOL_STEP, topPos + TOOL_Y, 22, 22)) {
                return k;
            }
        }
        return -1;
    }

    private boolean overStorage(double mouseX, double mouseY) {
        return StorageTool.allowed() && PixelUi.in(mouseX, mouseY, leftPos + STORAGE_X, topPos + STORAGE_Y, STORAGE_W, STORAGE_H);
    }

    private boolean overEnergy(double mouseX, double mouseY) {
        return PixelUi.in(mouseX, mouseY, leftPos + 15, topPos + 42, 28, 103);
    }

    @Override
    protected void renderOver(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        manage.renderOverlay(this, graphics, mouseX, mouseY);
    }

    @Override
    protected void renderTips(GuiGraphics graphics, int mouseX, int mouseY) {
        if (manage.dialogOpen() || !menu.getCarried().isEmpty()) {
            return;
        }
        if (overEnergy(mouseX, mouseY)) {
            graphics.renderComponentTooltip(font, EnergyCell.tooltip(stored(), capacity()), mouseX, mouseY);
            return;
        }
        PortUpgrades.Kind upgrade = upgradeAt(mouseX, mouseY);
        if (upgrade != null) {
            graphics.renderComponentTooltip(font, UpgradeWells.tooltip(upgrade, upgradeStack(upgrade)), mouseX, mouseY);
            return;
        }
        super.renderTips(graphics, mouseX, mouseY);
    }

    @Override
    public Component helpAt(int mouseX, int mouseY) {
        int tool = toolAt(mouseX, mouseY);
        if (tool == TOOL_AREA) {
            return Component.translatable("screen.wrights.help_area");
        }
        if (tool == TOOL_BIND) {
            return !controllerHeld() && mine()
                    ? Component.translatable("screen.wrights.port_chest_need_controller")
                    : Component.translatable("screen.wrights.help_bind");
        }
        if (tool == TOOL_FIND) {
            return Component.translatable("screen.wrights.help_find");
        }
        if (overStorage(mouseX, mouseY)) {
            return Component.translatable("screen.wrights.help_storage");
        }
        if (overEnergy(mouseX, mouseY)) {
            return Component.translatable("screen.wrights.help_energy");
        }
        for (int k = 0; k < PortItems.MODULE_SLOTS; k++) {
            if (PixelUi.in(mouseX, mouseY, leftPos + MODULE_X, topPos + MODULE_Y + k * MODULE_STEP, 70, 18)) {
                return Component.translatable("screen.wrights.help_module");
            }
        }
        if (PixelUi.in(mouseX, mouseY, leftPos + MODULE_X, topPos + FUEL_Y, 70, 18)) {
            return Component.translatable("screen.wrights.help_fuel");
        }
        if (upgradeAt(mouseX, mouseY) != null) {
            return Component.translatable("screen.wrights.help_upgrades");
        }
        return null;
    }

    // ------------------------------------------------------------------ input

    @Override
    protected boolean clicked(double mouseX, double mouseY, int button) {
        if (manage.dialogOpen()) {
            return manage.mouseClicked(this, mouseX, mouseY, button) || true;
        }
        if (button == 0 && clickTool(mouseX, mouseY)) {
            return true;
        }
        return manage.mouseClicked(this, mouseX, mouseY, button);
    }

    private boolean clickTool(double mouseX, double mouseY) {
        if (overStorage(mouseX, mouseY)) {
            StorageTool.openPage(menu.pos());
            return true;
        }
        int hit = toolAt(mouseX, mouseY);
        if (hit < 0) {
            return false;
        }
        boolean mine = mine();
        if (hit == TOOL_AREA) {
            if (getMinecraft().level != null) {
                WrightportBounds.toggle(getMinecraft().level.dimension(), menu.pos());
                click();
            }
            return true;
        }
        if (hit == TOOL_BIND) {
            if (!mine) {
                return true;
            }
            if (getMinecraft().player != null && hasShiftDown()) {
                if (!controllerHeld()) {
                    getMinecraft().player.displayClientMessage(Component.translatable("message.wrights.need_controller"), true);
                    return true;
                }
                PacketDistributor.sendToServer(new BlueprintPayloads.BindPortChest(menu.pos(), BlockPos.ZERO, true));
                click();
                return true;
            }
            if (WrightsClientState.beginPortChest(menu.pos())) {
                getMinecraft().setScreen(null);
            }
            return true;
        }
        BlockPos chest = boundChest();
        if (mine && chest != null) {
            WrightsClientState.highlightPortChest(chest);
            getMinecraft().setScreen(null);
        }
        return true;
    }

    @Override
    protected void slotClicked(Slot slot, int slotId, int mouseButton, ClickType type) {
        if (manage.dialogOpen()) {
            return;
        }
        super.slotClicked(slot, slotId, mouseButton, type);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 256 && manage.closeTop()) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // ------------------------------------------------------------------ ManageHost

    @Override
    public HangarSpec spec() {
        return SPEC;
    }

    @Override
    public void edit(int action, int index) {
        PacketDistributor.sendToServer(new BlueprintPayloads.HangarEdit(menu.pos(), action, index));
    }

    @Override
    public void batch(int action, int value, int[] units) {
        PacketDistributor.sendToServer(new BlueprintPayloads.HangarBatch(menu.pos(), action, value, units));
    }

    @Override
    public Font font() {
        return this.font;
    }

    @Override
    public int screenWidth() {
        return this.width;
    }

    @Override
    public int screenHeight() {
        return this.height;
    }

    @Override
    public Minecraft minecraft() {
        return getMinecraft();
    }

    @Override
    public Swarm swarm() {
        return Swarm.from(menu.getSlot(0).getItem())
                .withBays(PortUpgrades.bays(UpgradeWells.count(upgradeStack(PortUpgrades.Kind.BAYS), PortUpgrades.Kind.BAYS)));
    }

    @Override
    public boolean away(UUID id) {
        return WrightsClientState.wrightAway(id);
    }

    @Override
    public int areaX() {
        return leftPos;
    }

    @Override
    public int areaY() {
        return topPos;
    }

    @Override
    public boolean toolHeld() {
        return true;
    }

    @Override
    public boolean requireTool() {
        return true;
    }

    @Override
    public int jeiLeft() {
        return leftPos;
    }

    @Override
    public int jeiTop() {
        return topPos;
    }

    @Override
    public int jeiWidth() {
        return imageWidth;
    }

    @Override
    public int jeiHeight() {
        return imageHeight;
    }

    @Override
    public int jeiScreenWidth() {
        return width;
    }

    @Override
    public int jeiScreenHeight() {
        return height;
    }
}
