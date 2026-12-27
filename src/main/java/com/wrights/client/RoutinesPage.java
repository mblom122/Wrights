package com.wrights.client;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsClientConfig;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.crew.JobType;
import com.wrights.logistics.StorageEdits;
import com.wrights.network.OrePayloads;
import com.wrights.network.StoragePayloads;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/** The work that goes on by itself: a card for each kind with what it does now. */
final class RoutinesPage implements MenuPage {
    private static final int CARD_Y = 36;
    private static final int CARD_H = 45;
    private static final int CARD_STEP = 47;

    private final Supplier<List<HoldMenu.Entry>> tree;
    private final Consumer<CustomPacketPayload> send;
    private final Consumer<String> open;
    @Nullable
    private MenuFrame frame;
    private int wait;

    /**
     * @param tree what each card is for
     * @param open opens another page of the menu by its name
     */
    RoutinesPage(Supplier<List<HoldMenu.Entry>> tree, Consumer<CustomPacketPayload> send, Consumer<String> open) {
        this.tree = tree;
        this.send = send;
        this.open = open;
    }

    static RoutinesPage live() {
        return new RoutinesPage(RoutinesPage::tree, PacketDistributor::sendToServer, MainMenu::open);
    }

    /** Logistics, what Routines holds in the Shift menu, and Ore orders. Only the middle ones are tools to aim with. */
    private static List<HoldMenu.Entry> tree() {
        List<HoldMenu.Entry> cards = new java.util.ArrayList<>();
        if (StorageTool.allowed()) {
            cards.add(card("logistics", "menu.wrights.logistics", "swap", StorageTool.lockedKey()));
        }
        HoldMenuTree.build().stream().filter(entry -> entry.id().equals("routines")).forEach(entry -> cards.addAll(entry.children()));
        if (com.wrights.WrightsConfig.allowScan()) {
            cards.add(card("ore_orders", "menu.wrights.ore_orders", "ore", BuildModes.lockedKey(ResearchNode.STANDING_ORDER)));
        }
        return cards;
    }

    private static HoldMenu.Entry card(String id, String label, String icon, @Nullable String lock) {
        return new HoldMenu.Entry(id, label, icon, lock, false, () -> {
        }, List.of());
    }

    /** What has to be researched before crystals can be harvested, or null. */
    @Nullable
    static Component harvestLock() {
        return Minecraft.getInstance() == null || BuildModes.lockedKey(ResearchNode.HARVEST) == null ? null : Research.needs(ResearchNode.HARVEST);
    }

    @Override
    public String place() {
        return "routines";
    }

    @Override
    public Component title() {
        return RoutineTabs.title();
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        StoragePage.forget();
        OreMapPage.forget();
        wait = 0;
    }

    @Override
    public void tick() {
        if (--wait > 0) {
            return;
        }
        wait = StoragePage.ASK_TICKS;
        if (open("logistics")) {
            send.accept(new StoragePayloads.PageAsk(Optional.empty(), true, 0));
        }
        if (open("ore_orders")) {
            OreMapPage.asking();
            send.accept(new OrePayloads.MapAsk(Optional.empty(), WrightsClientConfig.digMode().ordinal()));
        }
    }

    private boolean open(String id) {
        return routines().stream().anyMatch(entry -> entry.id().equals(id) && !entry.locked());
    }

    private List<HoldMenu.Entry> routines() {
        return tree.get();
    }

    // ------------------------------------------------------------------ what each one does now

    private static Component many(String key, int count) {
        return count == 1 ? Component.translatable("menu.wrights." + key) : Component.translatable("menu.wrights." + key + "s", count);
    }

    /** What the routine does now, or what it needs first. */
    Component state(String id) {
        boolean locked = routines().stream().anyMatch(entry -> entry.id().equals(id) && entry.locked());
        if (locked) {
            return Research.needs(switch (id) {
                case "logistics" -> StorageEdits.TAGS;
                case "ore_orders" -> ResearchNode.STANDING_ORDER;
                default -> ResearchNode.HARVEST;
            });
        }
        return switch (id) {
            case "logistics" -> storage();
            case "ore_orders" -> orders();
            default -> harvest();
        };
    }

    private static Component orders() {
        OrePayloads.MapView view = OreMapPage.heard();
        return view == null ? Component.translatable("menu.wrights.storage_asking")
                : view.port().isEmpty() ? Component.translatable("menu.wrights.ore_map_no_port")
                : view.order().isEmpty() ? Component.translatable("menu.wrights.routine_no_order") : view.order().get().text();
    }

    /** Whether the routine does something now. */
    private static boolean works(String id) {
        return switch (id) {
            case "logistics" -> StoragePage.heard() != null && StoragePage.heard().carrying() > 0;
            case "ore_orders" -> OreMapPage.heard() != null && OreMapPage.heard().order().filter(order -> !order.waits()).isPresent();
            default -> !HarvestList.on().isEmpty();
        };
    }

    private static Component storage() {
        StoragePayloads.PageView view = StoragePage.heard();
        if (view == null) {
            return Component.translatable("menu.wrights.storage_asking");
        }
        if (view.rows().isEmpty()) {
            return Component.translatable("menu.wrights.routine_no_chests");
        }
        Component wrights = view.wrights() == 0 ? Component.translatable("menu.wrights.routine_nobody")
                : view.carrying() == 0 ? Component.translatable("menu.wrights.routine_carrying_none")
                : view.carrying() == 1 ? Component.translatable("menu.wrights.routine_carrying_one") : Component.translatable("menu.wrights.routine_carrying", view.carrying());
        return Component.translatable("menu.wrights.routine_two", many("routine_chest", view.rows().size()), wrights);
    }

    private static Component harvest() {
        List<HarvestList.On> on = HarvestList.on();
        return on.isEmpty() ? Component.translatable("menu.wrights.routine_no_harvest")
                : Component.translatable("menu.wrights.routine_two", many("routine_place", on.size()),
                        Component.translatable("menu.wrights.routine_ready", on.stream().mapToInt(HarvestList.On::ready).sum()));
    }

    // ------------------------------------------------------------------ the page

    @Override
    public void parts(MenuParts parts) {
        RoutineTabs.add(parts, RoutineTabs.ALL, frame);
        List<HoldMenu.Entry> routines = routines();
        for (int i = 0; i < routines.size(); i++) {
            card(parts, routines.get(i), CARD_Y + i * CARD_STEP);
        }
    }

    private void card(MenuParts parts, HoldMenu.Entry entry, int y) {
        String id = entry.id();
        boolean storage = id.equals("logistics");
        Component state = state(id);
        parts.panel(new Area(24, y, 432, CARD_H), HoloStyle.INNER_EDGE);
        parts.add("picture/" + id, new Area(34, y + 5, 42, 35), (draw, at, hover) -> {
            draw.icon(entry.icon() + (entry.locked() ? "_g" : "_c"), at.x(), at.y(), at.w(), at.h(), 1F);
            if (entry.locked()) {
                draw.lock(at.x() + at.w() - 9, at.y() + at.h() - 10);
            }
        });
        parts.text(new Area(86, y + 4, 260, 11), Component.translatable(entry.labelKey()), 1.2F, entry.locked() ? HoloStyle.MUTED : HoloStyle.TEXT);
        parts.wrapped(new Area(86, y + 16, 262, 17), Component.translatable("menu.wrights.routine_" + id + "_about"), 0.85F, HoloStyle.LIGHT_CYAN);
        StoragePayloads.PageView view = storage && !entry.locked() ? StoragePage.heard() : null;
        parts.text(new Area(86, y + 34, 262, 9), state, 0.9F, entry.locked() || !works(id) ? HoloStyle.MUTED : MenuParts.GOOD)
                .tip(view != null && view.nets().size() + (view.personal() ? 1 : 0) > 1 ? state.copy().append("\n").append(Component.translatable("menu.wrights.routine_nets")) : state);
        parts.button("open/" + id, new Area(356, y + 4, 92, 17), Component.translatable("menu.wrights.routine_open"), false, () -> open.accept(id)).lock(entry.locked() ? state : null);
        parts.button("who/" + id, new Area(356, y + 24, 92, 17), Component.translatable("menu.wrights.routine_who"), false, () -> {
            if (frame != null) {
                frame.open(CrewPage.live(CrewPage.View.JOBS).on(CrewPage.View.JOBS, storage ? JobType.HAUL : id.equals("ore_orders") ? JobType.ORES : JobType.HARVEST));
            }
        }).lock(entry.locked() ? state : null);
    }
}
