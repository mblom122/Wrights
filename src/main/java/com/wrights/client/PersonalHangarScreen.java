package com.wrights.client;


import net.minecraft.Util;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import org.lwjgl.glfw.GLFW;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.drone.HangarOps;
import com.wrights.drone.Swarm;
import com.wrights.energy.FusionCore;
import com.wrights.energy.PortEnergy;
import com.wrights.hangar.HangarLayout;
import com.wrights.item.ModDataComponents;
import com.wrights.item.PortBurn;
import com.wrights.item.PortItems;
import com.wrights.item.PortUpgrades;
import com.wrights.menu.PersonalHangarMenu;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.TidyPayloads;
import com.wrights.tidy.TidyRules;

/** The screen of the Personal Wrightport. What is on it is listed by {@link PersonalView}; this tells it what there is, and does what is clicked. */
public class PersonalHangarScreen extends PortScreen<PersonalHangarMenu> {
    private static final int PLACES = PortUpgrades.Kind.BAYS.slot() + 1;

    private final PersonalView view = new PersonalView(this, new TidyView(new Tidy()), this::tidyLook);
    private int tidyTicks;

    public PersonalHangarScreen(PersonalHangarMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        menu.showSlots(false);
    }

    @Override
    protected void init() {
        super.init();
        hold(true);
    }

    @Override
    public void onClose() {
        hold(false);
        super.onClose();
    }

    /** The port is in the player's hands as long as they look at it. */
    private void hold(boolean now) {
        PacketDistributor.sendToServer(new BlueprintPayloads.PortHold(menu.kind(), menu.index(), now));
    }

    // ------------------------------------------------------------------ what there is

    private ItemStack port() {
        return menu.getSlot(0).getItem();
    }

    @Override
    protected Hangar home() {
        return Hangar.personal(minecraft.player.getUUID(), menu.kind(), menu.index());
    }

    @Override
    protected Swarm swarm() {
        return Swarm.from(port());
    }

    @Override
    protected PortPicks picks() {
        return view;
    }

    @Override
    protected Area nameArea() {
        return PersonalView.NAME;
    }

    /** There is no window, so everything on the canvas counts as inside. */
    @Override
    protected Area window() {
        return new Area(0, 0, HoldMenuLayout.WIDTH, HoldMenuLayout.HEIGHT);
    }

    @Override
    protected void list() {
        ItemStack port = port();
        Swarm swarm = swarm();
        boolean down = GLFW.glfwGetMouseButton(minecraft.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        view.parts(parts, new HangarView.Port(PortStock.wrights(swarm, home()), swarm.slots(), PortEnergy.itemCapacity(port) <= 0 ? 0F : Math.clamp(PortEnergy.itemStored(port) / (float) PortEnergy.itemCapacity(port), 0F, 1F),
                true, PortChestLine.of(chest(), minecraft.player.blockPosition()), null, WrightportBounds.personalShowing(), com.wrights.item.ControllerItem.isReady(minecraft.player), false, null, false, notice(), PortStock.RESEARCH, PortStock::upgrade, PortStock.now()),
                FusionCore.running(port), Util.getMillis(), down);
        menu.showSlots(view.slotsShown());
        checkNaming();
    }

    // ------------------------------------------------------------------ the Tidy page

    /** What is clicked on the Tidy page shows at once, and the server is told. */
    private final class Tidy implements TidyView.Does {
        @Override
        public void opened() {
            TidyState.forget();
            PacketDistributor.sendToServer(new TidyPayloads.Ask(true));
        }

        @Override
        public void place(int slot, TidyRules.Place place) {
            if (TidyState.rules() != null) {
                TidyState.rules(TidyState.rules().with(slot, place));
                PacketDistributor.sendToServer(new TidyPayloads.Set(slot, place));
            }
        }

        @Override
        public void turn(TidyRules.Switch which, boolean on) {
            if (TidyState.rules() != null) {
                TidyState.rules(TidyState.rules().with(which, on));
                PacketDistributor.sendToServer(new TidyPayloads.Turn(which, on));
            }
        }

        @Override
        public void now() {
            PacketDistributor.sendToServer(new TidyPayloads.Now());
        }

        @Override
        public void show(net.minecraft.core.BlockPos block) {
            WrightsClientState.highlightPortChest(block);
            onClose();
        }
    }

    private TidyView.Look tidyLook() {
        Inventory inventory = minecraft.player.getInventory();
        return new TidyView.Look(TidyState.rules(), inventory::getItem, inventory.selected, TidyState.done(), TidyState.storage(), TidyState.last(), TidyState.uses(), minecraft.player.level().dimension());
    }

    /** The page tells when the storage goes away or comes back while it is open. */
    @Override
    protected void containerTick() {
        super.containerTick();
        if (view.tidying() && ++tidyTicks % 40 == 0) {
            PacketDistributor.sendToServer(new TidyPayloads.Ask(false));
        }
    }

    // ------------------------------------------------------------------ the bag

    @Override
    public void bag(MenuParts parts) {
        ItemStack port = port();
        NonNullList<ItemStack> items = PortItems.read(port);
        PortBurn burn = port.getOrDefault(ModDataComponents.PORT_BURN.get(), PortBurn.NONE);
        int percent = burn.burning() && burn.total() > 0 ? Math.max(1, (int) ((long) burn.left() * 100 / burn.total())) : 0;
        FusionCore.State fusion = FusionCore.state(port);
        PortBag.parts(parts, new PortBag.Look(items::get, HangarLayout::personalModuleSlot, new int[] {HangarLayout.personalInvSlotLeft(), HangarLayout.personalInvSlotTop()},
                PortEnergy.itemStored(port), PortEnergy.itemCapacity(port), percent, (burn.left() + 19) / 20, 132,
                fusion == FusionCore.State.NONE ? null : FusionCore.line(fusion, PortEnergy.itemCapacity(port))));
        for (int i = 0; i < PLACES; i++) {
            ItemStack stack = items.get(i);
            int[] at = HangarLayout.personalModuleSlot(i);
            if (!stack.isEmpty()) {
                parts.add("item", new Area(at[0], at[1], 16, 16), (draw, box, hover) -> {
                    draw.graphics.renderItem(stack, box.x(), box.y());
                    draw.graphics.renderItemDecorations(draw.font, stack, box.x(), box.y());
                });
            }
        }
    }

    /** The place of the port under the mouse, or -1. They are on the port itself and not places of the menu. */
    private int place(double x, double y) {
        for (int i = 0; view.slotsShown() && i < PLACES; i++) {
            int[] at = HangarLayout.personalModuleSlot(i);
            if (new Area(at[0] - 1, at[1] - 1, 18, 18).has(x, y)) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected ItemStack itemAt(double x, double y) {
        int place = place(x, y);
        return place < 0 || PortItems.upgradeAt(place) != null ? ItemStack.EMPTY : PortItems.read(port()).get(place);
    }

    // ------------------------------------------------------------------ what is done

    @Override
    protected boolean own(double x, double y, int button) {
        int place = place(x, y);
        if (place >= 0 && button <= 1) {
            PacketDistributor.sendToServer(new BlueprintPayloads.PortItemClick(menu.kind(), menu.index(), place, button, hasShiftDown()));
            return true;
        }
        return view.clicked(x, y, button, hasControlDown(), hasShiftDown(), Util.getMillis());
    }

    @Override
    public void add(int count, boolean order) {
        PacketDistributor.sendToServer(new BlueprintPayloads.PortBatch(menu.kind(), menu.index(), order ? HangarOps.ADD_COUNT : HangarOps.ADD_STOCK, count, new int[0]));
    }

    @Override
    public void run(HangarView.Tool tool) {
        switch (tool) {
            case AREA -> WrightportBounds.togglePersonal();
            case NAME -> startNaming();
            case BAG -> stopNaming();
            case LINK -> {
                if (!ControllerHand.take()) {
                    return;
                }
                onClose();
                WrightsClientState.selectBindTool();
            }
            case FIND -> {
                WrightsClientState.highlightPortChest(chest().pos());
                onClose();
            }
            // That page belongs to a placed port.
            case STORAGE -> {
            }
        }
    }
}
