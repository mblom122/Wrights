package com.wrights.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import com.wrights.WrightsConfig;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.AdvancedAssemblerBlockEntity.Kept;
import com.wrights.block.AdvancedAssemblerBlockEntity.Mode;
import com.wrights.block.AdvancedAssemblerBlockEntity.Start;
import com.wrights.block.AdvancedAssemblerBlockEntity.Why;
import com.wrights.client.AdvancedAssemblerLayout.Area;
import com.wrights.drone.AssemblyQueue;
import com.wrights.drone.AssemblyQueue.Order;
import com.wrights.drone.ComponentPlan;
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.item.WrightItem;
import com.wrights.item.WrightPartItem;
import com.wrights.menu.AdvancedAssemblerMenu;
import com.wrights.recipe.AssemblerRecipe;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.storage.DigitalLink;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;

/** The Advanced Assembler's screen: the tiers, the wright to build with its parts, the stock, and the queue. */
public class AdvancedAssemblerScreen extends PixelContainerScreen<AdvancedAssemblerMenu> implements JeiPreview {
    private static final int PANEL = 0xFF070A12;
    private static final int OUTLINE = 0xFF6B6B85;
    private static final int CYAN = 0xFF22E0F0;
    private static final int TEAL = 0xFF0C3440;
    private static final int READY = 0xFF7CE8A0;
    private static final int LACK = 0xFFF06A70;
    private static final int LACK_FILL = 0xFF2A0E14;
    private static final int WARNING = 0xFFFFC477;
    private static final int DARK = 0xFF10131E;
    private static final int SEGMENTS = 14;
    private static final PartSlot[] TILES = {PartSlot.ROTOR, PartSlot.CHASSIS, PartSlot.CORE, PartSlot.FABRICATOR};
    private static final int LAB_TICKS = 20;

    /** The tabs, from the left. */
    private enum Page {
        BUILD, PARTS, COMPONENTS
    }

    private AdvancedAssemblerLayout at;
    private int tier = WrightTier.SCOUT;
    private int count = 1;
    private Page page = Page.BUILD;
    /** Which of {@link #recipes}. */
    private int component;
    private RecipeShelf shelf;
    private int shelfScroll;
    private int scroll;
    private boolean lab;
    private int looked;
    /** Found once a tick. */
    @Nullable
    private Way way;

    public AdvancedAssemblerScreen(AdvancedAssemblerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = AdvancedAssemblerMenu.WIDTH;
        this.imageHeight = AdvancedAssemblerMenu.HEIGHT;
        menu.show(AdvancedAssemblerMenu.Shown.WRIGHTS);
        component = RecipeShelf.of(menu.recipes(), imageWidth, 0).first();
        // Begins at what the wright in the slot can become.
        int target = AdvancedAssemblerBlockEntity.targetOf(menu.wrights().getStackInSlot(0));
        if (target > 0) {
            tier = target;
        }
    }

    @Override
    protected void init() {
        super.init();
        at = AdvancedAssemblerLayout.of(this.width, this.height);
        leftPos = at.middle();
        topPos = at.panel().y();
        shelf = RecipeShelf.of(menu.recipes(), at.tiers().w(), 0);
        lab = AdvancedAssemblerMenu.lab(minecraft.player) != null;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        way = null;
        if (++looked % LAB_TICKS == 0) {
            lab = AdvancedAssemblerMenu.lab(minecraft.player) != null;
        }
        count = Math.clamp(count, 1, Math.max(1, most()));
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("screen.wrights.advanced_" + key, values);
    }

    /** The short name of a part: what is a chassis for a Scout is an upgrade kit for the tiers above. */
    private static String key(PartSlot part, int tier) {
        return part == PartSlot.CHASSIS && tier > WrightTier.SCOUT ? "kit" : part.getSerializedName();
    }

    private static Component name(int tier) {
        return Component.translatable(WrightTier.nameKey(tier));
    }

    @Nullable
    private AdvancedAssemblerBlockEntity assembler() {
        return minecraft.level != null && minecraft.level.getBlockEntity(menu.pos()) instanceof AdvancedAssemblerBlockEntity it ? it : null;
    }

    // ------------------------------------------------------------------ what can be built

    private List<Order> orders() {
        AdvancedAssemblerBlockEntity assembler = assembler();
        return assembler == null ? List.of() : assembler.orders();
    }

    /** How many more go in line. */
    private int room() {
        AdvancedAssemblerBlockEntity assembler = assembler();
        return Math.max(0, AssemblyQueue.MAX - (assembler == null ? 0 : assembler.places()));
    }

    /**
     * One tier on the way to the chosen one.
     *
     * @param needs its parts
     * @param lacks those there are too few of, and how many
     * @param gone those of them that nothing can make either
     */
    private record WayStep(int tier, Map<Item, Integer> needs, Map<Item, Integer> lacks, Map<Item, Integer> gone) {
    }

    /**
     * How the chosen number of wrights gets to the chosen tier.
     *
     * @param starts what each of them starts from
     * @param steps all their steps, one wright after the other
     * @param made whether the assembler makes some of the parts itself
     */
    private record Way(int tier, int count, List<Start> starts, List<WayStep> steps, boolean made) {
        /** The first step that lacks something, or that lacks what nothing can make. */
        @Nullable
        WayStep lacking(boolean gone) {
            return steps.stream().filter(step -> !(gone ? step.gone : step.lacks).isEmpty()).findFirst().orElse(null);
        }

        /** The same of the last step of each wright, for the tiles. */
        int sum(java.util.function.Function<WayStep, Map<Item, Integer>> of, Item item) {
            return steps.stream().filter(step -> step.tier == tier).mapToInt(step -> of.apply(step).getOrDefault(item, 0)).sum();
        }
    }

    private Way way() {
        int wanted = Math.max(1, count);
        if (way == null || way.tier != tier || way.count != wanted) {
            way = way(wanted);
        }
        return way;
    }

    /** What the assembler will do with the order, found in the same way: each wright is chosen anew, and old parts are used in later steps. */
    private Way way(int wanted) {
        ItemStackHandler wrights = new ItemStackHandler(AdvancedAssemblerBlockEntity.WRIGHT_SLOTS);
        for (int slot = 0; slot < AdvancedAssemblerBlockEntity.WRIGHT_SLOTS; slot++) {
            wrights.setStackInSlot(slot, menu.wrights().getStackInSlot(slot).copy());
        }
        List<ItemStack> bag = new ArrayList<>();
        for (int slot = 0; slot < AdvancedAssemblerBlockEntity.BAG; slot++) {
            bag.add(minecraft.player.getInventory().getItem(slot).copy());
        }
        ComponentPlan plan = new ComponentPlan(open(null), menu::have, this::craftable, item -> false);
        List<Start> starts = new ArrayList<>();
        List<WayStep> steps = new ArrayList<>();
        Map<Item, Integer> used = new HashMap<>();
        boolean made = false;
        for (int i = 0; i < wanted; i++) {
            Start start = AdvancedAssemblerBlockEntity.start(wrights, bag::get, tier);
            starts.add(start);
            switch (start.place()) {
                case SLOT, FINISHED -> wrights.extractItem(start.slot(), 1, false);
                case INVENTORY -> bag.get(start.slot()).shrink(1);
                case NEW -> {
                }
            }
            for (Order step : start.order(tier).steps()) {
                Map<Item, Integer> lacks = new LinkedHashMap<>();
                Map<Item, Integer> gone = new LinkedHashMap<>();
                for (Map.Entry<Item, Integer> each : step.wants().entrySet()) {
                    Item item = each.getKey();
                    int here = Math.max(0, menu.have(item) - used.merge(item, each.getValue(), Integer::sum) + each.getValue());
                    if (here < each.getValue()) {
                        lacks.put(item, each.getValue() - here);
                    }
                    ComponentPlan.Source source = plan.want(item, each.getValue());
                    made |= source.made() > 0;
                    if (source.lacking() > 0) {
                        gone.put(item, source.lacking());
                    }
                }
                steps.add(new WayStep(step.target(), step.wants(), lacks, gone));
                plan.comesOff(step.returns());
            }
            plan.nextWright();
        }
        return new Way(tier, wanted, starts, steps, made);
    }

    private List<AssemblerRecipe> recipes() {
        return menu.recipes();
    }

    /** Those the assembler makes by itself for another: the researched ones, and the chosen one. */
    private List<AssemblerRecipe> open(@Nullable AssemblerRecipe making) {
        List<AssemblerRecipe> out = new ArrayList<>();
        for (int i = 0; i < recipes().size(); i++) {
            if (recipes().get(i) == making || menu.missingComponent(i) == null) {
                out.add(recipes().get(i));
            }
        }
        return out;
    }

    /** The chosen component, or null while the screen is about wrights. */
    @Nullable
    private AssemblerRecipe making() {
        List<AssemblerRecipe> all = page == Page.COMPONENTS ? recipes() : List.of();
        return component < all.size() ? all.get(component) : null;
    }

    private ComponentPlan plan(AssemblerRecipe making, int count) {
        AdvancedAssemblerBlockEntity assembler = assembler();
        return ComponentPlan.of(making, count, open(making),
                item -> ComponentPlan.free(item, menu.have(item), assembler == null ? null : assembler.job(), orders()), this::craftable);
    }

    private boolean craftable(Item item) {
        return menu.networkOnline() && menu.craftable(item);
    }

    /** The most that can be ordered now. */
    private int most() {
        AssemblerRecipe making = making();
        if (making != null) {
            int room = room();
            int most = 0;
            while (most < room && plan(making, most + 1).orders().size() <= room) {
                most++;
            }
            return most;
        }
        return room();
    }

    private boolean ready() {
        AssemblerRecipe making = making();
        if (making != null) {
            return menu.mine() && menu.missingComponent(component) == null && most() > 0 && plan(making, count).lacks().isEmpty();
        }
        return menu.mine() && menu.missingResearch(tier) == null && most() > 0 && way().lacking(true) == null;
    }

    private String network() {
        return menu.network().name();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        HoloDraw draw = new HoloDraw(graphics);
        Area p = at.panel();
        draw.glow(p.x(), p.y(), p.w(), p.h(), 8, CYAN);
        draw.framed(p.x(), p.y(), p.w(), p.h(), 8, CYAN, CYAN, OUTLINE);
        draw.box(p.x() + 2, p.y() + 2, p.w() - 4, p.h() - 4, 7, PANEL, PANEL);
        header(draw);
        if (page == Page.COMPONENTS) {
            shelf(draw, mouseX, mouseY);
        } else {
            for (int i = WrightTier.SCOUT; i <= WrightTier.APEX; i++) {
                tier(draw, i, at.tier(i).has(mouseX, mouseY));
            }
        }
        for (Page each : Page.values()) {
            tab(draw, each.ordinal(), each.name().toLowerCase(java.util.Locale.ROOT), each == page, mouseX, mouseY);
        }
        if (page == Page.PARTS) {
            stock(draw);
        } else if (page == Page.COMPONENTS) {
            component(draw, mouseX, mouseY);
        } else {
            build(draw, mouseX, mouseY);
        }
        queue(draw, mouseX, mouseY, partialTick);
        buttons(draw, mouseX, mouseY);
        graphics.flush();
    }

    /** Why the linked network gives nothing. */
    private String offline() {
        return menu.networkTrouble() == com.wrights.storage.DigitalAccess.Trouble.NONE ? "offline" : menu.networkTrouble().key();
    }

    private void header(HoloDraw draw) {
        Area p = at.panel();
        int y = p.y() + 24;
        Component link = menu.network() == DigitalLink.Kind.NONE ? text("no_storage") : text(menu.networkOnline() ? "linked" : offline(), network());
        Component status = Component.empty().append(text("energy", menu.energyPercent())).append("  ").append(link);
        float wide = Math.min(p.w() * 0.55F, font.width(status));
        draw.text(status, p.right() - 15 - wide, p.y() + 6, wide, 1F, HoloStyle.LIGHT_CYAN);
        float room = p.w() - wide - 36;
        float end = p.x() + 14 + Math.min(room, font.width(title));
        draw.text(title, p.x() + 14, p.y() + 12, room, 1F, HoloStyle.TEXT);
        draw.line(p.x() + 14, y, end, y, 1F, CYAN);
        draw.line(end, y, end + 8, y - 7, 1F, CYAN);
        draw.line(end + 8, y - 7, p.right() - 12, y - 7, 1F, CYAN);
        draw.rect(p.right() - 13, y - 8.5F, 3, 3, CYAN);
        draw.text(text(page == Page.COMPONENTS ? "component" : "tier"), at.tiers().x() + 1, at.tiers().y() - 11, at.tiers().w(), 1F, HoloStyle.MUTED);
        draw.graphics.flush();
    }

    private void tier(HoloDraw draw, int i, boolean hover) {
        Area a = at.tier(i);
        boolean chosen = i == tier;
        boolean locked = menu.missingResearch(i) != null;
        float size = Math.min(26, a.w() * 0.34F);
        frame(draw, a, chosen, hover);
        AgePage.wright(draw.graphics, i, a.x() + 4 + size / 2, a.y() + a.h() / 2F, size, locked ? 0x500050 : LightTexture.FULL_BRIGHT, 215F);
        label(draw, a, size, name(i), i, chosen, locked);
    }

    private void shelf(HoloDraw draw, int mouseX, int mouseY) {
        Area a = at.tiers();
        shelfScroll = Math.clamp(shelfScroll, 0, Math.max(0, shelf.height() - a.h()));
        boolean rolls = shelf.height() > a.h();
        if (rolls) {
            draw.graphics.flush();
            clip(draw.graphics, a.x(), a.y(), a.w(), a.h());
        }
        int top = a.y() - shelfScroll;
        for (RecipeShelf.Row row : shelf.rows()) {
            draw.text(row.name(), a.x() + 1, top + row.y() + 1, a.w() - 2, 0.85F, HoloStyle.MUTED);
        }
        RecipeShelf.Cell over = listedAt(mouseX, mouseY);
        for (RecipeShelf.Cell cell : shelf.cells()) {
            Kept kept = menu.kept(cell.recipe());
            recipeTile(draw, recipes().get(cell.recipe()).makes(), a.x() + cell.x(), top + cell.y(), cell.recipe() == component, cell.equals(over),
                    menu.missingComponent(cell.recipe()) != null, kept.number(), kept.why() == Why.FULL ? READY : WARNING);
        }
        if (rolls) {
            draw.graphics.flush();
            draw.graphics.disableScissor();
            float bar = a.h() * (float) a.h() / shelf.height();
            draw.rect(a.right() + 1, a.y() + (a.h() - bar) * shelfScroll / (shelf.height() - a.h()), 1.5F, bar, CYAN);
        }
    }

    /** The tile of the list there, or null. */
    @Nullable
    private RecipeShelf.Cell listedAt(double mouseX, double mouseY) {
        Area a = at.tiers();
        return page == Page.COMPONENTS && a.has(mouseX, mouseY) ? shelf.at(mouseX - a.x(), mouseY - a.y() + shelfScroll) : null;
    }

    private static void frame(HoloDraw draw, Area a, boolean chosen, boolean hover) {
        draw.framed(a.x(), a.y(), a.w(), a.h(), 3, chosen ? TEAL : DARK, chosen ? TEAL : PANEL, chosen ? CYAN : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE);
        if (chosen) {
            draw.framed(a.x() + 2, a.y() + 2, a.w() - 4, a.h() - 4, 2, TEAL, TEAL, CYAN);
        }
        draw.graphics.flush();
    }

    private static void label(HoloDraw draw, Area a, float size, Component name, int tier, boolean chosen, boolean locked) {
        float x = a.x() + size + 9;
        float room = a.right() - 4 - x;
        float y = a.y() + a.h() / 2F - 10;
        draw.text(name, x, y, room, 1F, locked ? HoloStyle.MUTED : HoloStyle.TEXT);
        if (locked) {
            draw.lock(x, y + 11);
            draw.text(text("locked"), x + 10, y + 11, room - 10, 1F, HoloStyle.MUTED);
        } else {
            draw.text(text("tier_n", tier), x, y + 11, room, 1F, chosen ? CYAN : HoloStyle.MUTED);
        }
    }

    private void tab(HoloDraw draw, int index, String key, boolean on, int mouseX, int mouseY) {
        Area a = at.tab(index);
        draw.framed(a.x(), a.y(), a.w(), a.h(), 3, on ? TEAL : DARK, on ? TEAL : PANEL, on ? CYAN : a.has(mouseX, mouseY) ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
        draw.centered(text(key), a.x() + a.w() / 2F, a.y() + 5, a.w() - 8, 1F, on ? HoloStyle.TEXT : HoloStyle.MUTED);
    }

    private void component(HoloDraw draw, int mouseX, int mouseY) {
        AssemblerRecipe making = making();
        if (making == null) {
            return;
        }
        Area v = at.product(making.takes().size());
        float x = v.x() + v.w() / 2F;
        float y = v.y() + (v.h() + 10) / 2F;
        float size = Math.min(64, (v.h() - 10) * 0.85F);
        draw.centered(making.makes().getHoverName().plainCopy(), x, v.y() + 1, v.w() - 8, 1F, HoloStyle.TEXT);
        halo(draw, x, y, v.h());
        draw.item(making.makes(), x, y, size);
        if (making.makes().getCount() > 1) {
            draw.text(Component.literal("x" + making.makes().getCount()), x + size / 2 + 4, y + 8, 30, 1F, HoloStyle.LIGHT_CYAN);
        }
        Map<Item, Integer> lacks = plan(making, count).lacks();
        for (int i = 0; i < making.takes().size(); i++) {
            ItemStack each = making.takes().get(i);
            int need = each.getCount() * count;
            int have = menu.have(each.getItem());
            // Blue when there is too little, but the assembler or the network makes the rest.
            tile(draw, at.ingredient(i, making.takes().size()), each, each.getHoverName().plainCopy(), have, need, have < need && !lacks.containsKey(each.getItem()));
        }
        keep(draw, making, mouseX, mouseY);
        status(draw, mouseX, mouseY);
    }

    /** How many of the chosen component are kept in stock, and how it goes. */
    private void keep(HoloDraw draw, AssemblerRecipe making, int mouseX, int mouseY) {
        int tiles = making.takes().size();
        Kept kept = menu.kept(component);
        Area a = at.keep(tiles);
        Area fewer = at.keepFewer(tiles);
        Area more = at.keepMore(tiles);
        draw.framed(a.x(), a.y(), a.w(), a.h(), 3, DARK, PANEL, HoloStyle.INNER_EDGE);
        draw.text(text("keep"), a.x() + 8, a.y() + 5, fewer.x() - a.x() - 12, 1F, HoloStyle.TEXT);
        draw.button(fewer.x(), fewer.y(), fewer.w(), fewer.h(), false, keepsFewer() && fewer.has(mouseX, mouseY));
        draw.button(more.x(), more.y(), more.w(), more.h(), false, keepsMore() && more.has(mouseX, mouseY));
        draw.centered(Component.literal("-"), fewer.x() + fewer.w() / 2F, fewer.y() + 3, 10, 1F, keepsFewer() ? HoloStyle.TEXT : HoloStyle.BAR_OFF);
        draw.centered(Component.literal("+"), more.x() + more.w() / 2F + 0.5F, more.y() + 3, 10, 1F, keepsMore() ? HoloStyle.TEXT : HoloStyle.BAR_OFF);
        int color = kept.why() == Why.OFF ? HoloStyle.MUTED : kept.why() == Why.FULL ? READY : WARNING;
        draw.centered(Component.literal(String.valueOf(kept.number())), (fewer.right() + more.x()) / 2F, fewer.y() + 3, more.x() - fewer.right() - 2, 1F, kept.number() > 0 ? color : HoloStyle.MUTED);
        draw.text(keeps(making, kept), a.x() + 8, a.y() + 17, a.w() - 16, 0.85F, color);
        if (at.keepsHint(tiles)) {
            draw.text(text("keep_orders"), a.x() + 8, a.bottom() + 1, a.w() - 16, 0.75F, HoloStyle.MUTED);
        }
    }

    /** For {@link DevShots}. */
    Area keepArea() {
        return at.keep(making() == null ? 1 : making().takes().size());
    }

    private Component keeps(AssemblerRecipe making, Kept kept) {
        int here = kept.here();
        return switch (kept.why()) {
            case OFF -> text("keep_off");
            case FULL -> text("keep_full", here);
            case MAKING -> text("keep_making", here, making.makes().getCount());
            case TURN -> text("keep_turn", here);
            case ORDERS -> text("keep_first", here);
            case ENERGY -> text("keep_energy", here);
            case ROOM -> text("keep_room", here);
            case RESEARCH -> text("keep_research", here);
            case LACKS -> kept.lacks() == null ? text("keep_lacks", here) : text("keep_waits", here, new ItemStack(kept.lacks()).getHoverName());
        };
    }

    private boolean keepsFewer() {
        return menu.mine() && menu.kept(component).number() > 0;
    }

    private boolean keepsMore() {
        AssemblerRecipe making = making();
        return making != null && menu.mine() && menu.missingComponent(component) == null && menu.kept(component).number() < AdvancedAssemblerBlockEntity.mostKept(making);
    }

    private void halo(HoloDraw draw, float x, float y, int h) {
        for (int i = 6; i > 0; i--) {
            draw.band(x, y + 6, 11F * i, h * 0.075F * i, 0F, 0F, HoloDraw.alpha(CYAN, 0.035F));
        }
        draw.graphics.flush();
    }

    private void build(HoloDraw draw, int mouseX, int mouseY) {
        Area row = at.wrights();
        draw.text(text("to_upgrade"), row.x(), row.y() + 6, AdvancedAssemblerMenu.WRIGHT_X - 5, 1F, HoloStyle.MUTED);
        draw.text(text("out"), leftPos + AdvancedAssemblerMenu.WRIGHT_X + 21, row.y() + 6, AdvancedAssemblerMenu.DONE_X - AdvancedAssemblerMenu.WRIGHT_X - 25, 1F, CYAN);
        slots(draw);
        Way way = way();
        Start start = way.starts.getFirst();
        Area v = at.wright();
        float x = v.x() + v.w() / 2F + (tier > WrightTier.SCOUT ? 14 : 0);
        float y = v.y() + v.h() / 2F;
        halo(draw, x, y, v.h());
        AgePage.wright(draw.graphics, tier, x, y, Math.min(118, v.h() * 1.35F), LightTexture.FULL_BRIGHT, null);
        if (tier > WrightTier.SCOUT) {
            start(draw, at.below(), start, way);
        }
        Area line = at.starts();
        draw.text(starts(way), line.x() + 1, line.y() + 1, line.w() - 2, 1F, HoloStyle.LIGHT_CYAN);
        for (int i = 0; i < TILES.length; i++) {
            PartSlot part = TILES[i];
            Item item = part.item(tier);
            int need = way.sum(WayStep::needs, item);
            tile(draw, at.tile(i), new ItemStack(item), text(key(part, tier)), menu.have(part, tier), need, way.sum(WayStep::lacks, item) > 0 && way.sum(WayStep::gone, item) == 0);
        }
        status(draw, mouseX, mouseY);
    }

    /** The wright that the first one starts from, and how many tiers it goes through. */
    private void start(HoloDraw draw, Area a, Start start, Way way) {
        boolean gone = way.lacking(true) != null;
        boolean lacks = way.lacking(false) != null;
        int fill = gone ? LACK_FILL : lacks ? DARK : TEAL;
        draw.framed(a.x(), a.y(), a.w(), a.h(), 3, fill, fill, gone ? LACK : lacks ? HoloStyle.LIGHT_CYAN : CYAN);
        boolean fresh = start.wright().isEmpty();
        float middle = a.x() + a.w() / 2F;
        draw.item(fresh ? new ItemStack(PartSlot.CHASSIS.item(WrightTier.SCOUT)) : start.wright(), middle, a.y() + 10, 17);
        draw.centered(fresh ? text("new") : name(start.parts().chassis()), middle, a.bottom() - 20, a.w() - 4, 1F, HoloStyle.TEXT);
        int steps = start.order(tier).steps().size();
        draw.centered(steps == 1 ? text("step") : text("steps", steps), middle, a.bottom() - 10, a.w() - 4, 1F, gone ? LACK : lacks ? HoloStyle.LIGHT_CYAN : READY);
    }

    /** Where the wright comes from that is taken up. */
    private Component starts(Way way) {
        Start start = way.starts.getFirst();
        Component from = switch (start.place()) {
            case SLOT -> text("starts_slot", name(start.parts().chassis()));
            case FINISHED -> text("starts_finished", name(start.parts().chassis()));
            case INVENTORY -> text("starts_inventory", name(start.parts().chassis()));
            case NEW -> text("starts_new");
        };
        return way.count == 1 ? text("starts", from) : text("starts_first", from);
    }

    /** Every tier on the way, and what is missing for it. */
    private List<Component> steps(Way way) {
        List<Component> out = new ArrayList<>(List.of(starts(way)));
        int first = way.starts.getFirst().order(tier).steps().size();
        for (WayStep step : way.steps.subList(0, first)) {
            if (step.lacks.isEmpty()) {
                out.add(text("step_ready", name(step.tier)).copy().withStyle(net.minecraft.ChatFormatting.GREEN));
                continue;
            }
            boolean gone = !step.gone.isEmpty();
            net.minecraft.network.chat.MutableComponent names = Component.empty();
            (gone ? step.gone : step.lacks).forEach((item, count) -> names.append(names.getSiblings().isEmpty() ? "" : ", ").append(count + " ").append(partName(item, step.tier)));
            out.add(text(gone ? "step_lacks" : "step_comes", name(step.tier), names).copy().withStyle(gone ? net.minecraft.ChatFormatting.RED : net.minecraft.ChatFormatting.AQUA));
        }
        return out;
    }

    private static Component partName(Item item, int tier) {
        return item instanceof WrightPartItem part ? text(key(part.slot(), tier)) : item.getDescription();
    }

    /** @param comes too little now, but the rest comes by itself */
    private void tile(HoloDraw draw, Area a, ItemStack icon, Component name, int have, int need, boolean comes) {
        boolean enough = have >= need;
        int fill = comes ? DARK : enough ? TEAL : LACK_FILL;
        draw.framed(a.x(), a.y(), a.w(), a.h(), 3, fill, fill, comes ? HoloStyle.LIGHT_CYAN : enough ? CYAN : LACK);
        float middle = a.x() + a.w() / 2F;
        if (a.h() < AdvancedAssemblerLayout.TILE_H) {
            // Two rows of them: the name is in the tooltip.
            draw.item(icon, middle, a.y() + 10, 16);
            draw.centered(Component.literal(short_(have) + "/" + need), middle, a.bottom() - 10, a.w() - 4, 1F, comes ? HoloStyle.LIGHT_CYAN : enough ? READY : LACK);
            return;
        }
        int icons = a.h() - 23;
        draw.item(icon, middle, a.y() + 2 + icons / 2F, Math.min(24, icons));
        draw.centered(name, middle, a.bottom() - 20, a.w() - 4, 1F, HoloStyle.TEXT);
        draw.centered(Component.literal(short_(have) + "/" + need), middle, a.bottom() - 10, a.w() - 4, 1F, comes ? HoloStyle.LIGHT_CYAN : enough ? READY : LACK);
    }

    private static String short_(int count) {
        return count < 1000 ? String.valueOf(count) : count / 1000 + "k";
    }

    /** What the box under the tiles says: a colour for the first line, and up to three lines. */
    private record Status(int color, boolean wrong, Component first, Component second, Component third, boolean link) {
    }

    private Status now() {
        if (!menu.mine()) {
            return new Status(WARNING, false, text("not_yours"), text("not_yours_hint"), Component.empty(), false);
        }
        AssemblerRecipe making = making();
        if (making != null) {
            return now(making);
        }
        Way way = way();
        boolean hard = way.lacking(true) != null;
        WayStep lacks = way.lacking(hard);
        Component missing = null;
        if (lacks != null) {
            Map.Entry<Item, Integer> first = (hard ? lacks.gone : lacks.lacks).entrySet().iterator().next();
            missing = text("missing", first.getValue(), name(lacks.tier), partName(first.getKey(), lacks.tier));
        }
        if (menu.missingResearch(tier) != null) {
            return new Status(WARNING, false, text("locked_title"), missing == null ? text("ready") : missing, text(lab ? "open_research" : "no_lab"), lab);
        }
        if (lacks != null && hard) {
            // A new one lacks the parts of a tier that a finished wright has behind it.
            boolean lower = tier > WrightTier.SCOUT && lacks.tier < tier;
            return new Status(LACK, true, missing, text(lower ? "put_in_wright" : "put_in"), lower ? text("or_send") : elsewhere(), false);
        }
        if (room() == 0) {
            return new Status(WARNING, false, text("full"), Component.empty(), Component.empty(), false);
        }
        if (full()) {
            return new Status(WARNING, false, text("room"), Component.empty(), Component.empty(), false);
        }
        int energy = WrightsConfig.assemblerEnergy(way.steps.getFirst().tier);
        if (menu.energy() < energy) {
            return noEnergy(energy);
        }
        if (lacks != null) {
            return new Status(HoloStyle.LIGHT_CYAN, false, missing, way.made ? text("makes_rest") : text("ordering", network()), Component.empty(), false);
        }
        return menu.networkOnline() ? new Status(READY, false, text("ready"), text(fromStock() ? "from_stock" : "from_network", network()), text("orders"), false)
                : new Status(READY, false, text("ready"), text("from_stock"), Component.empty(), false);
    }

    private static Status noEnergy(int energy) {
        return new Status(WARNING, false, text("no_energy", String.format(java.util.Locale.ROOT, "%,d", energy)), text("no_energy_hint"), Component.empty(), false);
    }

    private Component elsewhere() {
        return menu.networkOnline() ? text("or_add", network()) : menu.network() == DigitalLink.Kind.NONE ? text("or_link") : text("or_" + offline(), network());
    }

    private Status now(AssemblerRecipe making) {
        ComponentPlan plan = plan(making, count);
        Component missing = null;
        boolean own = true;
        if (!plan.lacks().isEmpty()) {
            Map.Entry<Item, Integer> first = plan.lacks().entrySet().iterator().next();
            missing = text("missing_item", first.getValue(), first.getKey().getDescription());
            own = making.needs().containsKey(first.getKey());
        }
        if (menu.missingComponent(component) != null) {
            return new Status(WARNING, false, text("locked_title"), missing == null ? text("ready") : missing, text(lab ? "open_research" : "no_lab"), lab);
        }
        if (most() == 0) {
            return new Status(WARNING, false, text(room() == 0 ? "full" : "full_first"), Component.empty(), Component.empty(), false);
        }
        List<ItemStack> before = plan.first(making);
        if (missing != null) {
            Item lacking = plan.lacks().keySet().iterator().next();
            Component where = own ? text("put_in") : before.stream().filter(each -> AssemblerRecipe.making(recipes(), each.getItem()).needs().containsKey(lacking))
                    .findFirst().map(each -> text("for_first", each.getHoverName().plainCopy())).orElse(text("put_in"));
            return new Status(LACK, true, missing, where, elsewhere(), false);
        }
        if (before.isEmpty() && !AdvancedAssemblerBlockEntity.fits(menu.stock(), menu.wrights(), making.makes())) {
            return new Status(WARNING, false, text("room"), Component.empty(), Component.empty(), false);
        }
        int energy = AdvancedAssemblerBlockEntity.energy(making);
        if (menu.energy() < energy) {
            return noEnergy(energy);
        }
        boolean made = !plan.asked().isEmpty();
        boolean here = making.takes().stream().allMatch(each -> menu.inStock(each.getItem()) >= each.getCount() * count);
        Component from = made ? text("ordering", network()) : !menu.networkOnline() || here ? text("from_stock") : text("from_network", network());
        if (before.isEmpty()) {
            return new Status(made ? HoloStyle.LIGHT_CYAN : READY, false, made ? from : text("ready"), made ? Component.empty() : from, Component.empty(), false);
        }
        net.minecraft.network.chat.MutableComponent names = before.getFirst().getHoverName().plainCopy();
        before.stream().skip(1).forEach(each -> names.append(", ").append(each.getHoverName().plainCopy()));
        return new Status(HoloStyle.LIGHT_CYAN, false, before.size() == 1 ? text("made_first", names) : text("made_first_all"), before.size() == 1 ? from : names,
                before.size() == 1 ? Component.empty() : from, false);
    }

    /** Whether the stock has all of it. That is used before anything is fetched. */
    private boolean fromStock() {
        Map<Item, Integer> all = new HashMap<>();
        way().steps.forEach(step -> step.needs.forEach((item, count) -> all.merge(item, count, Integer::sum)));
        return all.entrySet().stream().allMatch(each -> menu.inStock(each.getKey()) >= each.getValue());
    }

    /** Where the parts of a tile are: in the stock, in the network, or still to be made. */
    private List<Component> where(Item item) {
        int stock = menu.inStock(item);
        List<Component> out = new ArrayList<>();
        out.add(new ItemStack(item).getHoverName());
        out.add(text("tip_stock", stock).copy().withStyle(net.minecraft.ChatFormatting.GRAY));
        if (menu.networkOnline()) {
            out.add(text("tip_network", network(), menu.have(item) - stock).copy().withStyle(net.minecraft.ChatFormatting.GRAY));
            out.add(text(menu.craftable(item) ? "tip_makes" : "tip_no_pattern").copy().withStyle(net.minecraft.ChatFormatting.GRAY));
        }
        return out;
    }

    /** Whether there is no room for one more finished wright. */
    private boolean full() {
        for (int slot = AdvancedAssemblerBlockEntity.OUT; slot < AdvancedAssemblerBlockEntity.GOODS; slot++) {
            if (menu.wrights().getStackInSlot(slot).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private void status(HoloDraw draw, int mouseX, int mouseY) {
        Status now = now();
        Area a = at.status();
        draw.framed(a.x(), a.y(), a.w(), a.h(), 3, now.wrong ? LACK_FILL : DARK, now.wrong ? LACK_FILL : PANEL, now.wrong ? LACK : HoloStyle.INNER_EDGE);
        draw.text(now.first, a.x() + 8, a.y() + 6, a.w() - 16, 1F, now.color);
        draw.text(now.second, a.x() + 8, a.y() + 18, a.w() - 16, 1F, HoloStyle.MUTED);
        draw.text(now.third, a.x() + 8, a.y() + 30, a.w() - 16, 1F, !now.link ? HoloStyle.MUTED : link().has(mouseX, mouseY) ? HoloStyle.LIGHT_CYAN : CYAN);
    }

    Area link() {
        Area a = at.status();
        return new Area(a.x(), a.y() + 28, a.w(), a.h() - 28);
    }

    private void stock(HoloDraw draw) {
        draw.text(text("materials"), leftPos + AdvancedAssemblerMenu.SUPPLY_X, topPos + AdvancedAssemblerMenu.SUPPLY_Y - 10, 56, 1F, HoloStyle.MUTED);
        float done = Math.min(60, font.width(text("out")));
        draw.text(text("out"), leftPos + AdvancedAssemblerMenu.OUT_X - 4 - done, topPos + AdvancedAssemblerMenu.OUT_Y + 4, done, 1F, CYAN);
        draw.text(text("pipes"), leftPos + AdvancedAssemblerMenu.INV_X + 62, topPos + AdvancedAssemblerMenu.SUPPLY_Y - 9, 100, 0.75F, HoloStyle.MUTED);
        for (int i = 0; menu.supplyPages() > 1 && i < 2; i++) {
            Area a = turn(i);
            boolean more = i == 0 ? menu.supplyPage() > 0 : menu.supplyPage() < menu.supplyPages() - 1;
            draw.centered(Component.literal(i == 0 ? "<" : ">"), a.x() + a.w() / 2F, a.y() + 14, a.w(), 1F, more ? CYAN : HoloStyle.BAR_OFF);
        }
        slots(draw);
    }

    /** The frames of the slots on this page, and what the empty ones are for. */
    private void slots(HoloDraw draw) {
        for (Slot slot : menu.slots) {
            if (!slot.isActive()) {
                continue;
            }
            boolean ours = slot.index < AdvancedAssemblerBlockEntity.FETCHED + AdvancedAssemblerBlockEntity.WRIGHT_SLOTS;
            draw.framed(leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18, 1, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID,
                    slot.index > AdvancedAssemblerBlockEntity.FETCHED && ours ? CYAN : ours ? HoloStyle.EDGE : HoloStyle.INNER_EDGE);
        }
        draw.graphics.flush();
        for (Slot slot : menu.slots) {
            ItemStack wanted = slot.hasItem() || !slot.isActive() ? ItemStack.EMPTY : wanted(slot);
            if (!wanted.isEmpty()) {
                draw.graphics.renderFakeItem(wanted, leftPos + slot.x, topPos + slot.y);
                draw.graphics.pose().pushPose();
                draw.graphics.pose().translate(0F, 0F, 200F);
                draw.graphics.fill(leftPos + slot.x, topPos + slot.y, leftPos + slot.x + 16, topPos + slot.y + 16, 0xB00A0C14);
                draw.graphics.pose().popPose();
            }
        }
    }

    /** Turns to the materials before or after those on screen, beside their two rows. */
    private Area turn(int side) {
        return new Area(leftPos + (side == 0 ? 2 : AdvancedAssemblerMenu.WIDTH - 15), topPos + AdvancedAssemblerMenu.SUPPLY_Y, 13, 34);
    }

    /** What an empty slot is for. */
    private ItemStack wanted(Slot slot) {
        if (slot.index < AdvancedAssemblerBlockEntity.STOCK) {
            PartSlot part = PartSlot.values()[slot.index / AdvancedAssemblerBlockEntity.TIERS];
            Item item = part.item(slot.index % AdvancedAssemblerBlockEntity.TIERS + 1);
            return item == null ? ItemStack.EMPTY : new ItemStack(item);
        }
        if (slot.index < AdvancedAssemblerBlockEntity.FETCHED) {
            Item item = menu.supplies().belongs(slot.index - AdvancedAssemblerBlockEntity.STOCK);
            return item == null ? ItemStack.EMPTY : new ItemStack(item);
        }
        return slot.index == AdvancedAssemblerBlockEntity.FETCHED ? WrightItem.tierStack(Math.max(1, tier - 1)) : ItemStack.EMPTY;
    }

    // ------------------------------------------------------------------ the queue

    /** One card: a wright or component being worked on, one that waits, or a finished wright that cannot get home. */
    private record Card(int button, @Nullable ItemStack from, ItemStack to, Component source, Component state, float progress, boolean forStock) {
        /** The button of what the assembler makes by itself, which has none. */
        static final int NONE = -1;

        int height() {
            return progress >= 0 ? AdvancedAssemblerLayout.RUNNING_H + (forStock ? AdvancedAssemblerLayout.FOR_STOCK_H : 0) : AdvancedAssemblerLayout.WAITING_H;
        }
    }

    private static ItemStack makes(Order order) {
        return order.component() != null ? order.component().makes() : WrightItem.tierStack(order.goal());
    }

    private static Component source(Order order) {
        return order.component() != null ? order.component().makes().getHoverName().plainCopy() : source(order.wright(), order.home());
    }

    private static Component source(@Nullable ItemStack wright, @Nullable Hangar home) {
        return text(wright == null ? "new" : home == null ? "by_hand" : home.placed() ? "from_port" : "from_personal");
    }

    private List<Card> cards(float partialTick) {
        AdvancedAssemblerBlockEntity assembler = assembler();
        List<Card> out = new ArrayList<>();
        if (assembler == null) {
            return out;
        }
        Order job = assembler.job();
        if (job != null) {
            Mode mode = assembler.mode();
            float progress = mode == Mode.WORKING ? assembler.progress(partialTick) : mode == Mode.LEAVING ? 1F : 0F;
            out.add(new Card(job.own() ? Card.NONE : AdvancedAssemblerMenu.cancelJob(), job.wright(), makes(job), job.last() ? source(job) : text("now", name(job.target())), Component.empty(), progress, job.forStock()));
        }
        boolean first = true;
        List<Order> orders = assembler.orders();
        for (int i = 0; i < orders.size(); i++) {
            Order order = orders.get(i);
            Component state = waits(order);
            if (state == null) {
                Component name = order.component() != null ? text("makes", order.component().makes().getCount()) : name(order.goal());
                state = first ? text("next", name) : name;
                first = false;
            }
            out.add(new Card(AdvancedAssemblerMenu.cancel(i), order.wright(), makes(order), source(order), state, -1F, false));
        }
        for (int i = 0; i < assembler.homeward().size(); i++) {
            var each = assembler.homeward().get(i);
            out.add(new Card(AdvancedAssemblerMenu.take(i), each.wright(), each.wright(), source(each.wright(), each.home()), text("waits_port"), -1F, false));
        }
        return out;
    }

    /** What an order waits for, or null. */
    @Nullable
    private Component waits(Order order) {
        Map<Item, Integer> missing = AdvancedAssemblerBlockEntity.missing(menu.stock(), menu.supplies(), order);
        if (!missing.isEmpty() && order.component() != null) {
            return text("waits", missing.keySet().iterator().next().getDescription());
        }
        if (!missing.isEmpty() && !order.last() && missing.keySet().iterator().next() instanceof WrightPartItem part) {
            return text("waits_step", name(order.target()), text(key(part.slot(), order.target())));
        }
        if (!missing.isEmpty() && missing.keySet().iterator().next() instanceof WrightPartItem part) {
            return text("waits", text(key(part.slot(), order.target())));
        }
        boolean full = order.component() == null ? order.home() == null && order.last() && full() : !AdvancedAssemblerBlockEntity.fits(order.network() ? null : menu.stock(), menu.wrights(), order.component().makes());
        return full ? text("waits_room") : menu.energy() < AdvancedAssemblerBlockEntity.energy(order) ? text("waits_energy") : null;
    }

    private void queue(HoloDraw draw, int mouseX, int mouseY, float partialTick) {
        Area q = at.queue();
        draw.framed(q.x(), q.y(), q.w(), q.h(), 4, PANEL, PANEL, 0xFF1C6F7C);
        draw.text(text("queue"), q.x() + 7, q.y() + 4, q.w() - 14, 1F, HoloStyle.LIGHT_CYAN);
        List<Card> cards = cards(partialTick);
        Area a = at.cards();
        if (cards.isEmpty()) {
            draw.centered(text("empty"), q.x() + q.w() / 2F, q.y() + q.h() / 2F, q.w() - 12, 1F, HoloStyle.MUTED);
            return;
        }
        int all = tall(cards);
        scroll = Math.clamp(scroll, 0, Math.max(0, all - a.h()));
        draw.graphics.flush();
        clip(draw.graphics, a.x(), a.y(), a.w(), a.h());
        int y = a.y() - scroll;
        for (Card card : cards) {
            if (y + card.height() > a.y() && y < a.bottom()) {
                card(draw, card, new Area(a.x(), y, a.w(), card.height()), a, mouseX, mouseY);
            }
            y += card.height() + AdvancedAssemblerLayout.CARD_GAP;
        }
        draw.graphics.flush();
        draw.graphics.disableScissor();
        if (all > a.h()) {
            float bar = a.h() * (float) a.h() / all;
            draw.rect(a.right() + 2, a.y(), 1.5F, a.h(), HoloStyle.BAR_OFF);
            draw.rect(a.right() + 2, a.y() + (a.h() - bar) * scroll / (all - a.h()), 1.5F, bar, CYAN);
        }
    }

    private static int tall(List<Card> cards) {
        return cards.stream().mapToInt(card -> card.height() + AdvancedAssemblerLayout.CARD_GAP).sum() - AdvancedAssemblerLayout.CARD_GAP;
    }

    private static Area cross(Area card) {
        return new Area(card.right() - 11, card.y() + 2, 9, 9);
    }

    private void card(HoloDraw draw, Card card, Area a, Area shown, int mouseX, int mouseY) {
        boolean runs = card.progress >= 0;
        boolean hover = a.has(mouseX, mouseY) && shown.has(mouseX, mouseY);
        draw.framed(a.x(), a.y(), a.w(), a.h(), 3, runs ? TEAL : DARK, runs ? TEAL : PANEL, runs ? CYAN : HoloStyle.EDGE);
        float room = a.w() - 10;
        if (runs) {
            float middle = a.x() + a.w() / 2F;
            if (card.from != null) {
                draw.item(card.from, middle - 22, a.y() + 13, 18);
                draw.centered(Component.literal(">"), middle, a.y() + 9, 10, 1F, HoloStyle.LIGHT_CYAN);
                draw.item(card.to, middle + 22, a.y() + 13, 18);
            } else {
                draw.item(card.to, middle, a.y() + 13, 18);
            }
            draw.centered(card.source, middle, a.y() + 25, room, 1F, HoloStyle.TEXT);
            if (card.forStock) {
                draw.centered(text("for_stock"), middle, a.y() + 35, room, 0.85F, HoloStyle.LIGHT_CYAN);
            }
            draw.bar(a.x() + 5, a.bottom() - 10, room, 5, SEGMENTS, card.progress, CYAN);
        } else {
            draw.item(card.from != null ? card.from : card.to, a.x() + 13, a.y() + a.h() / 2F, 18);
            float x = a.x() + 25;
            draw.text(card.source, x, a.y() + 8, a.right() - 4 - x - (hover ? 9 : 0), 1F, HoloStyle.TEXT);
            draw.text(card.state, x, a.y() + 21, a.right() - 4 - x, 1F, HoloStyle.MUTED);
        }
        if (hover && card.button != Card.NONE) {
            Area c = cross(a);
            int color = c.has(mouseX, mouseY) ? LACK : HoloStyle.LIGHT_CYAN;
            draw.line(c.x() + 2, c.y() + 2, c.right() - 2, c.bottom() - 2, 1.3F, color);
            draw.line(c.right() - 2, c.y() + 2, c.x() + 2, c.bottom() - 2, 1.3F, color);
        }
        draw.graphics.flush();
    }

    private void buttons(HoloDraw draw, int mouseX, int mouseY) {
        Area fewer = at.fewer();
        Area more = at.more();
        draw.button(fewer.x(), fewer.y(), fewer.w(), fewer.h(), false, fewer.has(mouseX, mouseY));
        draw.button(more.x(), more.y(), more.w(), more.h(), false, more.has(mouseX, mouseY));
        draw.centered(Component.literal("-"), fewer.x() + fewer.w() / 2F, fewer.y() + 7, 10, 1F, count > 1 ? HoloStyle.TEXT : HoloStyle.MUTED);
        draw.centered(Component.literal("+"), more.x() + more.w() / 2F + 0.5F, more.y() + 7, 10, 1F, count < most() ? HoloStyle.TEXT : HoloStyle.MUTED);
        AssemblerRecipe making = making();
        draw.centered(making != null ? text("makes", count * making.makes().getCount()) : count == 1 ? text("wright") : text("wrights", count), at.queue().x() + at.queue().w() / 2F, fewer.y() + 7,
                more.x() - fewer.right() - 4, 1F, HoloStyle.TEXT);
        Area b = at.build();
        boolean ready = ready();
        if (ready) {
            draw.bright(b.x(), b.y(), b.w(), b.h(), b.has(mouseX, mouseY));
        } else {
            draw.button(b.x(), b.y(), b.w(), b.h(), false, false);
        }
        draw.centered(making != null ? text("do_make", making.makes().getHoverName().plainCopy()) : text(way().starts.getFirst().wright().isEmpty() ? "do_build" : "do_upgrade", name(tier)), b.x() + b.w() / 2F, b.y() + 9, b.w() - 8, 1F,
                ready ? HoloStyle.DARK_TEXT : HoloStyle.MUTED);
    }

    @Override
    protected void renderTips(GuiGraphics graphics, int mouseX, int mouseY) {
        super.renderTips(graphics, mouseX, mouseY);
        AssemblerRecipe making = making();
        int tiles = page == Page.PARTS ? 0 : page == Page.BUILD ? TILES.length : making == null ? 0 : making.takes().size();
        for (int i = 0; i < tiles; i++) {
            if ((making == null ? at.tile(i, tiles) : at.ingredient(i, tiles)).has(mouseX, mouseY)) {
                graphics.renderComponentTooltip(font, where(making == null ? TILES[i].item(tier) : making.takes().get(i).getItem()), mouseX, mouseY);
            }
        }
        if (making != null && at.keep(tiles).has(mouseX, mouseY)) {
            int batch = making.makes().getCount();
            graphics.renderComponentTooltip(font, List.of(text("keep"), text("keep_tip").copy().withStyle(net.minecraft.ChatFormatting.GRAY),
                    text("keep_orders").copy().withStyle(net.minecraft.ChatFormatting.GRAY),
                    text("keep_shift", batch, batch * AdvancedAssemblerMenu.KEEP_MANY).copy().withStyle(net.minecraft.ChatFormatting.GRAY)), mouseX, at.keepTip(tiles));
        }
        if (page == Page.BUILD && menu.getCarried().isEmpty() && (tier > WrightTier.SCOUT && at.below().has(mouseX, mouseY) || at.starts().has(mouseX, mouseY))) {
            graphics.renderComponentTooltip(font, steps(way()), mouseX, mouseY);
        }
        RecipeShelf.Cell listed = listedAt(mouseX, mouseY);
        if (listed != null) {
            graphics.renderComponentTooltip(font, BasicAssemblerScreen.tip(recipes().get(listed.recipe()), menu.missingComponent(listed.recipe())), mouseX, mouseY);
        }
        if (hoveredSlot != null && !hoveredSlot.hasItem() && menu.getCarried().isEmpty()) {
            ItemStack wanted = wanted(hoveredSlot);
            if (!wanted.isEmpty()) {
                graphics.renderTooltip(font, wanted.getHoverName(), mouseX, mouseY);
            }
        }
    }

    private boolean finishedWright(@Nullable Slot slot) {
        return page == Page.BUILD && slot != null && slot.hasItem() && slot.index >= AdvancedAssemblerMenu.wrightSlot(0) && slot.index < AdvancedAssemblerMenu.wrightSlot(AdvancedAssemblerBlockEntity.GOODS);
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        List<Component> out = super.getTooltipFromContainerItem(stack);
        if (finishedWright(hoveredSlot)) {
            out.add(text("take_wright").copy().withStyle(net.minecraft.ChatFormatting.AQUA));
        }
        return out;
    }

    // ------------------------------------------------------------------ clicks

    /** The player's own slots are on another page, so a click there takes the wright all the way. */
    @Override
    protected void slotClicked(Slot slot, int index, int button, ClickType type) {
        super.slotClicked(slot, index, button, type == ClickType.PICKUP && menu.getCarried().isEmpty() && finishedWright(slot) ? ClickType.QUICK_MOVE : type);
    }

    @Override
    protected boolean clicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return false;
        }
        RecipeShelf.Cell listed = listedAt(mouseX, mouseY);
        if (listed != null) {
            component = listed.recipe();
            count = 1;
            click();
            return true;
        }
        for (int i = 0; page == Page.PARTS && menu.supplyPages() > 1 && i < 2; i++) {
            if (turn(i).has(mouseX, mouseY)) {
                menu.showSupplies(menu.supplyPage() + (i == 0 ? -1 : 1));
                click();
                return true;
            }
        }
        for (int i = WrightTier.SCOUT; i <= WrightTier.APEX && page != Page.COMPONENTS; i++) {
            if (at.tier(i).has(mouseX, mouseY)) {
                tier = i;
                count = 1;
                click();
                return true;
            }
        }
        for (Page each : Page.values()) {
            if (at.tab(each.ordinal()).has(mouseX, mouseY)) {
                show(each);
                click();
                return true;
            }
        }
        AssemblerRecipe making = making();
        if (making != null && at.keep(making.takes().size()).has(mouseX, mouseY)) {
            boolean more = at.keepMore(making.takes().size()).has(mouseX, mouseY);
            if (more ? keepsMore() : keepsFewer() && at.keepFewer(making.takes().size()).has(mouseX, mouseY)) {
                button(AdvancedAssemblerMenu.keep(component, more, hasShiftDown()));
            }
            return true;
        }
        if (at.fewer().has(mouseX, mouseY) || at.more().has(mouseX, mouseY)) {
            count = Math.clamp(count + (at.more().has(mouseX, mouseY) ? 1 : -1), 1, Math.max(1, most()));
            click();
            return true;
        }
        if (at.build().has(mouseX, mouseY)) {
            if (ready()) {
                int taken = Math.min(count, most());
                button(page == Page.COMPONENTS ? AdvancedAssemblerMenu.component(component, taken) : AdvancedAssemblerMenu.order(tier, taken));
            }
            return true;
        }
        if (page != Page.PARTS && link().has(mouseX, mouseY) && now().link) {
            ResearchLabScreen.openAt(page == Page.COMPONENTS ? menu.missingComponent(component) : menu.missingResearch(tier));
            button(AdvancedAssemblerMenu.openResearch());
            return true;
        }
        Area shown = at.cards();
        if (shown.has(mouseX, mouseY)) {
            int y = shown.y() - scroll;
            for (Card card : cards(0F)) {
                if (card.button != Card.NONE && cross(new Area(shown.x(), y, shown.w(), card.height())).has(mouseX, mouseY)) {
                    button(card.button);
                    return true;
                }
                y += card.height() + AdvancedAssemblerLayout.CARD_GAP;
            }
        }
        return false;
    }

    private void show(Page next) {
        // Not with something in the hand that no slot there is for.
        ItemStack held = menu.getCarried();
        if (next == Page.PARTS || held.isEmpty() || next == Page.BUILD && held.getItem() instanceof WrightItem) {
            if ((next == Page.COMPONENTS) != (page == Page.COMPONENTS)) {
                count = 1;
            }
            page = next;
            menu.show(next == Page.PARTS ? AdvancedAssemblerMenu.Shown.PARTS : next == Page.BUILD ? AdvancedAssemblerMenu.Shown.WRIGHTS : AdvancedAssemblerMenu.Shown.NONE);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (at.queue().has(WrightsGuiScale.localX(mouseX, this.width), WrightsGuiScale.localY(mouseY, this.height))) {
            scroll -= (int) Math.round(scrollY * 16);
            return true;
        }
        if (page == Page.COMPONENTS && at.tiers().has(WrightsGuiScale.localX(mouseX, this.width), WrightsGuiScale.localY(mouseY, this.height))) {
            shelfScroll -= (int) Math.round(scrollY * RecipeShelf.STEP);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) {
        return !at.panel().has(mouseX, mouseY);
    }

    // JEI keeps to what the panel leaves free.

    @Override
    public int jeiLeft() {
        return at == null ? 0 : at.panel().x();
    }

    @Override
    public int jeiTop() {
        return at == null ? 0 : at.panel().y();
    }

    @Override
    public int jeiWidth() {
        return at == null ? 0 : at.panel().w();
    }

    @Override
    public int jeiHeight() {
        return at == null ? 0 : at.panel().h();
    }

    @Override
    public int jeiScreenWidth() {
        return this.width;
    }

    @Override
    public int jeiScreenHeight() {
        return this.height;
    }

    Area starts() {
        return at.starts();
    }

    Area tile(int index) {
        return at.tile(index);
    }

    /** Opens the screen the way a picture of it needs (see {@link DevShotSteps}). */
    void pose(int tier, boolean parts) {
        this.tier = tier;
        show(parts ? Page.PARTS : Page.BUILD);
    }

    void poseComponent(Item item, int count) {
        show(Page.COMPONENTS);
        this.component = recipes().indexOf(AssemblerRecipe.making(recipes(), item));
        this.count = count;
    }
}
