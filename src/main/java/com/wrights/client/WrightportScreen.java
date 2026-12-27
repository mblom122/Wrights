package com.wrights.client;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.drone.HangarOps;
import com.wrights.drone.Swarm;
import com.wrights.hangar.HangarLayout;
import com.wrights.item.PortUpgrades;
import com.wrights.menu.WrightportMenu;
import com.wrights.logistics.PortStorage.Place;
import com.wrights.logistics.PortStorage.Look;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.PortStorePayloads;
import com.wrights.research.Research;
/** The Wright Hangar of a placed wrightport. What is on it is listed by {@link HangarView}; this tells it what there is, and does what is clicked. */
public class WrightportScreen extends PortScreen<WrightportMenu> {
    private final HangarView view = new HangarView(this);
    private Look store = Look.UNKNOWN;
    private boolean energyKnown;
    private int energyStored;
    private int energyCapacity;

    public WrightportScreen(WrightportMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        menu.showSlots(false);
    }

    @Override
    protected PortPicks picks() {
        return view;
    }

    @Override
    protected Area nameArea() {
        return HangarView.NAME;
    }

    @Override
    protected boolean own(double x, double y, int button) {
        return (button == 1 || button == 0 && hasShiftDown()) && view.second(x, y);
    }

    // ------------------------------------------------------------------ what there is

    @Override
    protected Hangar home() {
        return Hangar.placed(minecraft.player.getUUID(), minecraft.level.dimension(), menu.pos());
    }

    void hear(PortStorePayloads.Sync said) {
        if (said.menu() == menu.containerId) {
            store = said.look();
        }
    }

    void hear(com.wrights.network.PortHintSync said) {
        if (said.menu() == menu.containerId) {
            view.hint(said.hint().orElse(null));
        }
    }

    private boolean mine() {
        WrightportBlockEntity port = menu.port();
        return port != null && (port.owner() == null || port.owner().equals(minecraft.player.getUUID()));
    }

    public void acceptEnergy(BlockPos pos, int stored, int capacity) {
        if (menu.pos().equals(pos)) {
            energyKnown = true;
            energyStored = Math.max(0, stored);
            energyCapacity = Math.max(0, capacity);
        }
    }

    private int stored() {
        WrightportBlockEntity port = menu.port();
        return energyKnown || port == null ? energyStored : port.energyStored();
    }

    private int capacity() {
        WrightportBlockEntity port = menu.port();
        return energyKnown || port == null ? energyCapacity : port.energyCapacity();
    }

    private ItemStack held(int place) {
        return menu.getSlot(WrightportMenu.MODULE_START + place).getItem();
    }

    @Override
    protected Swarm swarm() {
        return Swarm.from(menu.getSlot(0).getItem()).withBays(PortUpgrades.bays(UpgradeWells.count(held(PortUpgrades.Kind.BAYS.slot()), PortUpgrades.Kind.BAYS)));
    }

    @Override
    protected void list() {
        Swarm swarm = swarm();
        List<HangarView.Wright> wrights = PortStock.wrights(swarm, home());
        parts.add("window", MenuLayout.WINDOW, (draw, at, hover) -> MenuFrame.window(draw, Component.translatable("screen.wrights.port_hangar")));
        view.parts(parts, new HangarView.Port(wrights, swarm.slots(), capacity() <= 0 ? 0F : Math.clamp(stored() / (float) capacity(), 0F, 1F), mine(), PortChestLine.of(chest(), menu.pos()), store,
                WrightportBounds.showing(menu.pos()), com.wrights.item.ControllerItem.isReady(minecraft.player), StorageTool.allowed(),
                StorageTool.lockedWhy(), true, message(),
                node -> Research.has(minecraft.player, node), PortStock::upgrade, PortStock.now()));
        menu.showSlots(view.slotsShown());
        checkNaming();
    }

    /** What the server just said, or else that the wrights cannot leave. */
    private Component message() {
        Component said = notice();
        return said != null || com.wrights.drone.WrightHomes.canLaunch(minecraft.level, menu.pos()) ? said : Component.translatable("screen.wrights.port_blocked");
    }

    @Override
    public void bag(MenuParts parts) {
        PortBag.parts(parts, new PortBag.Look(this::held, HangarLayout::moduleSlot, new int[] {HangarLayout.invSlotLeft(), HangarLayout.invSlotTop()},
                stored(), capacity(), menu.burnPercent(), menu.burnSeconds(), 132, null));
    }

    // ------------------------------------------------------------------ what is done

    @Override
    public void store(Place place, boolean on) {
        PacketDistributor.sendToServer(new PortStorePayloads.Pick(menu.pos(), place, on));
    }

    @Override
    public void who(com.wrights.crew.JobType kind) {
        minecraft.player.closeContainer();
        minecraft.setScreen(MainMenu.who(kind));
    }

    @Override
    public void add(int count, boolean order) {
        PacketDistributor.sendToServer(new BlueprintPayloads.HangarBatch(menu.pos(), order ? HangarOps.ADD_COUNT : HangarOps.ADD_STOCK, count, new int[0]));
    }

    @Override
    public void run(HangarView.Tool tool) {
        switch (tool) {
            case AREA -> WrightportBounds.toggle(minecraft.level.dimension(), menu.pos());
            case LINK -> {
                if (hasShiftDown()) {
                    PacketDistributor.sendToServer(new BlueprintPayloads.BindPortChest(menu.pos(), BlockPos.ZERO, true));
                } else if (WrightsClientState.beginPortChest(menu.pos())) {
                    onClose();
                }
            }
            case FIND -> {
                WrightsClientState.highlightPortChest(chest().pos());
                onClose();
            }
            case STORAGE -> {
                minecraft.player.closeContainer();
                StorageTool.openPage(menu.pos());
            }
            case ORES -> {
                var port = net.minecraft.core.GlobalPos.of(minecraft.level.dimension(), menu.pos());
                minecraft.player.closeContainer();
                minecraft.setScreen(MainMenu.ores(port));
            }
            case NAME -> startNaming();
            case BAG -> stopNaming();
        }
    }
}
