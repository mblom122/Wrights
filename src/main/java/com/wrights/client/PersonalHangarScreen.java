package com.wrights.client;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.Util;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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

    private final TidyView tidy = new TidyView(new Tidy());
    private final PersonalView view = new PersonalView(this, tidy, this::tidyLook);
    private final ItemSearch items = new ItemSearch();
    private List<ResourceLocation> found = List.of();
    private List<TidyView.Offer> offers = List.of();
    /** Where the player types which item to look for on the Tidy page. The page draws it. */
    @Nullable
    private EditBox search;
    private int tidyTicks;
    /** Until then a port that opens shows the Tidy page first, in milliseconds. */
    private static long tidyUntil;

    /** The port that is about to open shows the Tidy page first. */
    static void tidyNext() {
        tidyUntil = Util.getMillis() + 3000L;
    }

    public PersonalHangarScreen(PersonalHangarMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        menu.showSlots(false);
    }

    @Override
    protected void init() {
        super.init();
        hold(true);
        if (search == null) {
            search = new EditBox(font, 0, 0, 100, 10, Component.translatable("menu.wrights.search"));
            search.setBordered(false);
            search.setHint(Component.translatable("menu.wrights.search").withColor(HoloStyle.MUTED & 0xFFFFFF));
            search.setMaxLength(32);
            search.setResponder(typed -> tidy.searched());
            if (Util.getMillis() < tidyUntil) {
                view.tidy();
            }
            tidyUntil = 0L;
        }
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
        if (typing() && !(view.tidying() && tidy.choosing())) {
            setFocused(null);
        }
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
        public void field(HoloDraw draw, Area at, boolean hover) {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM, typing() ? HoloStyle.CYAN : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
            search.setX(at.x() + 4);
            search.setY(at.y() + 3);
            search.setWidth(at.w() - 8);
            search.render(draw.graphics, 0, 0, 0F);
        }

        @Override
        public void type() {
            setFocused(search);
        }

        @Override
        public void clear() {
            search.setValue("");
            // The list to pick from opens: what the player has the most of comes first in it.
            items.opened(PacketDistributor::sendToServer);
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
        return new TidyView.Look(TidyState.rules(), inventory::getItem, inventory.selected, TidyState.done(), TidyState.storage(), TidyState.last(), TidyState.uses(), TidyState.going(), minecraft.player.level().dimension(),
                this::offers, net.neoforged.fml.ModList.get().isLoaded("jei"));
    }

    /** All items that fit what is typed. */
    private List<TidyView.Offer> offers() {
        List<ResourceLocation> now = items.kinds(search.getValue());
        if (now != found) {
            found = now;
            offers = now.stream().map(item -> {
                ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(item));
                return new TidyView.Offer(stack, stack.getHoverName(), items.owned(item));
            }).toList();
        }
        return offers;
    }

    private boolean typing() {
        return search != null && getFocused() == search;
    }

    /** Where JEI can drop an item in the window. */
    public List<GhostSpot> ghostSpots() {
        return GhostSpot.of(this, layout, view.ghosts());
    }

    @Override
    protected boolean besideJei() {
        return view.tidying();
    }

    @Override
    protected boolean pressed(double x, double y, int button) {
        if (typing()) {
            setFocused(null);
        }
        return super.pressed(x, y, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (!typing()) {
            return super.keyPressed(key, scan, modifiers);
        }
        if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            setFocused(null);
        } else {
            search.keyPressed(key, scan, modifiers);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return view.wheel(layout.toCanvasX(mouseX), layout.toCanvasY(mouseY), scrollY) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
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
