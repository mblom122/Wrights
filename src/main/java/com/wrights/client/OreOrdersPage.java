package com.wrights.client;

import java.util.List;
import java.util.function.LongSupplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.network.RoutinePayloads;
import com.wrights.network.RoutinePayloads.OrderLine;
import com.wrights.network.RoutinePayloads.OrdersControl;
import com.wrights.platform.Ids;

/** The ore orders of all the player's ports, a row for each. The server is asked while the page is open. */
public final class OreOrdersPage implements MenuPage {
    @Nullable
    private static RoutinePayloads.OrdersView heard;

    private final RoutineWorld world;
    private final RoutineList list;
    @Nullable
    private MenuFrame frame;
    private int wait;

    OreOrdersPage(RoutineWorld world, LongSupplier clock) {
        this.world = world;
        list = new RoutineList(HarvestListPage.VIEW, clock, world::lock);
    }

    static OreOrdersPage live() {
        return new OreOrdersPage(RoutineWorld.live(), net.minecraft.Util::getMillis);
    }

    public static void hear(RoutinePayloads.OrdersView view) {
        heard = view;
    }

    static void reset() {
        heard = null;
    }

    @Override
    public boolean gone() {
        return OreOrderPage.locked() != null;
    }

    @Override
    public String place() {
        return "ore_orders";
    }

    @Override
    public Component title() {
        return RoutineTabs.title();
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        wait = 0;
    }

    @Override
    public void tick() {
        if (--wait <= 0) {
            wait = StoragePage.ASK_TICKS;
            world.send(new RoutinePayloads.OrdersAsk());
        }
    }

    private static String dimension(GlobalPos port) {
        return Ids.of(port.dimension()).toString();
    }

    private static Component name(OrderLine order) {
        return order.name().isBlank() ? Component.translatable("block.wrights.wrightport") : Component.literal(order.name());
    }

    private static RoutineWorld.Shown shown(OrderLine order) {
        BlockPos at = order.port().pos();
        return new RoutineWorld.Shown(order.port(), dimension(order.port()), List.of(new AABB(at)), name(order));
    }

    private void open(GlobalPos port) {
        if (frame != null) {
            frame.open(new OreOrderPage(new OreMapPage.Live(), port));
        }
    }

    private void edit(GlobalPos port) {
        if (frame != null) {
            frame.open(new OreOrderPage(new OreMapPage.Live(), port, true));
        }
    }

    private RoutineList.Row row(OrderLine order) {
        GlobalPos port = order.port();
        Component state = order.there() || order.paused() ? order.order().text() : Component.translatable("menu.wrights.orders_port_gone");
        Component tip = name(order).copy().append("\n").append(state);
        return new RoutineList.Row(port, name(order).getString(), world.place(port.pos(), dimension(port)), state,
                order.paused() || order.order().waits() || !order.there() ? JobText.WAITS : MenuParts.GOOD, order.paused(),
                order.there() ? tip.copy().append("\n").append(Component.translatable("menu.wrights.list_open_tip")) : tip, world.far(dimension(port)),
                order.there() ? null : Component.translatable("menu.wrights.orders_port_gone"), () -> {
                    if (order.there()) {
                        edit(port);
                    }
                },
                () -> world.show(List.of(shown(order))), () -> control(List.of(port), order.paused() ? OrdersControl.RESUME : OrdersControl.PAUSE), () -> control(List.of(port), OrdersControl.END));
    }

    private void control(List<GlobalPos> ports, int action) {
        world.send(new OrdersControl(ports, action));
    }

    @Override
    public void parts(MenuParts parts) {
        RoutineTabs.add(parts, RoutineTabs.ORE_ORDERS, frame);
        parts.text(new Area(24, 41, 432, 9), Component.translatable("menu.wrights.orders_about"), 0.9F, HoloStyle.LIGHT_CYAN);
        List<OrderLine> orders = heard == null ? List.of() : heard.orders();
        List<GlobalPos> ports = orders.stream().map(OrderLine::port).toList();
        List<OrderLine> near = orders.stream().filter(order -> world.here(dimension(order.port()))).toList();
        list.parts(parts, orders.stream().map(this::row).toList(), new RoutineList.All(near.isEmpty() ? Component.translatable("menu.wrights.list_other_world") : null,
                () -> world.show(near.stream().map(OreOrdersPage::shown).toList()), pause -> control(ports, pause ? OrdersControl.PAUSE : OrdersControl.RESUME), () -> control(ports, OrdersControl.END)),
                Component.translatable(heard == null ? "menu.wrights.storage_asking" : heard.ports() == 0 ? "menu.wrights.ore_map_no_port" : "menu.wrights.orders_empty"));
    }

    @Override
    @Nullable
    public Action action() {
        GlobalPos free = heard == null ? null : heard.free().orElse(null);
        Component lock = free != null ? null : Component.translatable(heard == null ? "menu.wrights.storage_asking" : heard.ports() == 0 ? "menu.wrights.ore_map_no_port" : "menu.wrights.orders_all");
        return new Action(Component.translatable("menu.wrights.orders_new"), lock, Component.translatable("menu.wrights.orders_new_tip"), () -> open(free));
    }
}
