package com.wrights.client;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import org.lwjgl.glfw.GLFW;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.drone.HangarOps;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightActions;
import com.wrights.drone.WrightModules;
import com.wrights.item.WrightItem;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.UpgradePayloads;
import com.wrights.research.ResearchNode;

/** What the screens of the two ports do alike: the wrights by their id, their names, and the way to the research map. */
abstract class PortScreen<T extends AbstractContainerMenu> extends HoloContainerScreen<T> implements HangarView.Does {
    @Nullable
    private EditBox name;
    @Nullable
    private UUID named;
    private int ticks;

    protected PortScreen(T menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        UpgradeNeeds.reset();
    }

    /** What the server said last about the port's chest, or null before it has. */
    @Nullable
    private com.wrights.logistics.BoundChest chest;

    public void hear(com.wrights.network.PortChestSync said) {
        if (said.menu() == menu.containerId) {
            chest = said.chest();
        }
    }

    com.wrights.logistics.BoundChest chest() {
        return chest == null ? com.wrights.logistics.BoundChest.NONE : chest;
    }

    protected abstract Hangar home();

    protected abstract Swarm swarm();

    protected abstract PortPicks picks();

    /** Where a new name is typed. */
    protected abstract Area nameArea();

    /** A click that means more than what lies there. True when it was used. */
    protected abstract boolean own(double x, double y, int button);

    @Nullable
    static Component notice() {
        Component said = WrightsClientState.notice;
        return said != null && System.currentTimeMillis() < WrightsClientState.noticeUntil && !said.getString().isEmpty() ? said : null;
    }

    @Override
    public void take(List<UUID> wrights) {
        PacketDistributor.sendToServer(wrights.size() == 1 ? new UpgradePayloads.WrightAct(home(), wrights.getFirst(), HangarOps.TAKE)
                : new UpgradePayloads.WrightsTake(home(), wrights));
    }

    @Override
    public void send(UUID wright) {
        PacketDistributor.sendToServer(new UpgradePayloads.WrightAct(home(), wright, HangarOps.SEND));
        AwayWrights.ask(home());
    }

    @Override
    public void recall(UUID wright) {
        PacketDistributor.sendToServer(new UpgradePayloads.RecallAsk(home(), wright));
    }

    @Override
    public void stay(UUID wright, boolean stays) {
        CrewState.stay(wright, stays);
        PacketDistributor.sendToServer(new com.wrights.network.CrewPayloads.Stay(wright, stays));
    }

    @Override
    public void work(UUID wright, java.util.Set<com.wrights.crew.JobType> kinds) {
        CrewState.work(wright, kinds);
        PacketDistributor.sendToServer(new com.wrights.network.CrewPayloads.Work(wright, kinds));
    }

    /** The wright with that id that is at home in this port, or null. */
    @Nullable
    private Swarm.Unit unit(UUID wright) {
        return swarm().units().stream().filter(one -> one.id().equals(wright)).findFirst().orElse(null);
    }

    @Override
    public boolean holds(ModuleSlot slot) {
        return slot.accepts(menu.getCarried());
    }

    @Override
    public void module(UUID wright, ModuleSlot slot, @Nullable ModulePick.Have one) {
        Swarm.Unit unit = unit(wright);
        if (unit == null) {
            return;
        }
        if (one != null) {
            PacketDistributor.sendToServer(new UpgradePayloads.WrightModuleFetch(home(), wright, slot, one.one()));
            return;
        }
        if (slot.accepts(menu.getCarried())) {
            PacketDistributor.sendToServer(new UpgradePayloads.WrightModulePut(home(), wright, slot, WrightActions.CURSOR));
        } else if (WrightModules.of(unit).has(slot)) {
            PacketDistributor.sendToServer(new UpgradePayloads.WrightModuleTake(home(), wright, slot));
        } else {
            Inventory inventory = minecraft.player.getInventory();
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                if (slot.accepts(inventory.getItem(i))) {
                    PacketDistributor.sendToServer(new UpgradePayloads.WrightModulePut(home(), wright, slot, i));
                    return;
                }
            }
            WrightsClientState.showNotice(Component.translatable("screen.wrights.module_none"), 0xFFFF5555);
        }
    }

    /** Shift+click on a module in the bag puts it in the picked wright. */
    @Override
    protected void slotClicked(Slot place, int id, int button, ClickType type) {
        if (type == ClickType.QUICK_MOVE && place != null && place.container == minecraft.player.getInventory() && picks().shown() != null) {
            Swarm.Unit unit = unit(picks().shown());
            ItemStack stack = place.getItem();
            if (unit != null && !WrightStatus.of(unit.id(), unit.parts().complete()).out()) {
                WrightModules modules = WrightModules.of(unit);
                for (ModuleSlot slot : ModuleSlot.shown(minecraft.player, modules)) {
                    if (slot.accepts(stack) && !ItemStack.isSameItemSameComponents(modules.in(slot), stack)) {
                        PacketDistributor.sendToServer(new UpgradePayloads.WrightModulePut(home(), unit.id(), slot, place.getContainerSlot()));
                        return;
                    }
                }
            }
        }
        super.slotClicked(place, id, button, type);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (ticks++ % 20 == 0) {
            AwayWrights.ask(home());
            ModuleHave.ask(home());
            if (picks().choosing()) {
                WrightHave.ask(home());
            }
        }
    }

    @Override
    public boolean putHeld() {
        if (menu.getCarried().getItem() instanceof WrightItem) {
            add(1, false);
            return true;
        }
        PacketDistributor.sendToServer(new BlueprintPayloads.DigitalInfoRequest());
        WrightHave.ask(home());
        return false;
    }

    @Override
    @Nullable
    public WrightPick.Stock wrights() {
        return WrightHave.of(home());
    }

    @Override
    public void put(WrightPick.Have one) {
        PacketDistributor.sendToServer(new UpgradePayloads.WrightPut(home(), one.one()));
    }

    @Override
    public void research(ResearchNode node) {
        minecraft.player.closeContainer();
        minecraft.setScreen(MainMenu.research(node));
    }

    @Override
    public void away() {
        WrightsClientState.showNotice(Component.translatable("message.wrights.wright_away"), 0xFFFF5555);
    }

    // ------------------------------------------------------------------ typing a name

    protected void startNaming() {
        named = picks().shown();
        Swarm.Unit unit = swarm().units().stream().filter(one -> one.id().equals(named)).findFirst().orElse(null);
        if (unit == null) {
            return;
        }
        Area at = nameArea();
        name = new EditBox(font, leftPos + at.x(), topPos + at.y(), at.w(), at.h(), Component.translatable("screen.wrights.port_name_tip"));
        name.setMaxLength(24);
        name.setValue(unit.name());
        addRenderableWidget(name);
        setFocused(name);
        picks().naming(true);
    }

    protected void stopNaming() {
        if (name != null) {
            removeWidget(name);
            name = null;
            setFocused(null);
        }
        named = null;
        picks().naming(false);
    }

    /** Ends the typing when another wright shows. */
    protected void checkNaming() {
        if (name != null && !picks().shown(named)) {
            stopNaming();
        }
    }

    protected void putName() {
        if (name != null && named != null) {
            PacketDistributor.sendToServer(new UpgradePayloads.WrightName(home(), named, name.getValue().trim()));
        }
        stopNaming();
    }

    @Override
    protected void init() {
        super.init();
        // The widgets are gone after a resize.
        name = null;
        stopNaming();
    }

    @Override
    protected boolean pressed(double x, double y, int button) {
        if (name != null) {
            if (nameArea().has(x, y)) {
                return false;
            }
            putName();
        }
        if (own(x, y, button)) {
            UiSounds.play(com.wrights.sound.ModSounds.UI_CLICK);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (name != null) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                putName();
            } else if (key == GLFW.GLFW_KEY_ESCAPE) {
                stopNaming();
            } else {
                name.keyPressed(key, scan, modifiers);
            }
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && picks().back()) {
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
}
