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
import com.wrights.platform.client.Draw;
import com.wrights.recipe.AssemblerRecipe;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.storage.DigitalLink;
import com.wrights.platform.KeptItems;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * The Advanced Assembler's screen. On the Build tab one grid has all that it builds, with what is chosen beside it. The Storage tab
 * has the parts, the materials and the player's own slots. The queue and what is finished stand to the right of both.
 */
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
    private static final int LAB_TICKS = 20;

    /** The tabs, from the left. */
    private enum Page {
        BUILD, STORAGE
    }

    private AdvancedAssemblerLayout at;
    private Page page = Page.BUILD;
    private int tier = WrightTier.SCOUT;
    /** Which of {@link #recipes} is chosen, or less than 0 while it is the wright of {@link #tier}. */
    private int component = -1;
    private int count = 1;
    private BuildGrid grid;
    private int gridScroll;
    private int scroll;
    private boolean lab;
    private int looked;
    /** Found once a tick. */
    @Nullable
    private Way way;

    public AdvancedAssemblerScreen(AdvancedAssemblerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        grid = BuildGrid.of(menu.recipes());
        menu.show(AdvancedAssemblerMenu.Shown.WRIGHT);
        // Begins at what the wright in the slot can become.
        int target = AdvancedAssemblerBlockEntity.targetOf(menu.wrights().getStackInSlot(0));
        if (target > 0) {
            tier = target;
        }
    }

    @Override
    protected void init() {
        at = AdvancedAssemblerLayout.of(this.width, this.height);
        imageWidth = at.panel().w();
        imageHeight = at.panel().h();
        super.init();
        leftPos = at.panel().x();
        topPos = at.panel().y();
        menu.place(slot -> place(slot).x() - leftPos, slot -> place(slot).y() - topPos, at.columns() * AdvancedAssemblerLayout.SUPPLY_ROWS);
        lab = AdvancedAssemblerMenu.lab(minecraft.player) != null;
    }

    /** Where that slot of the menu is. */
    private Area place(int slot) {
        int wright = AdvancedAssemblerMenu.wrightSlot(0);
        int own = AdvancedAssemblerMenu.playerSlots();
        return slot >= own ? at.playerSlot(slot - own) : slot >= wright ? at.wrightSlot(slot - wright)
                : slot >= AdvancedAssemblerBlockEntity.STOCK ? at.supplySlot(slot - AdvancedAssemblerBlockEntity.STOCK) : at.stockSlot(slot);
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
        ItemStackHandler wrights = new KeptItems(AdvancedAssemblerBlockEntity.WRIGHT_SLOTS);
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

    /** The chosen part or material, or null while it is a wright. */
    @Nullable
    private AssemblerRecipe making() {
        return component >= 0 && component < recipes().size() ? recipes().get(component) : null;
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

    // ------------------------------------------------------------------ drawing

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        HoloDraw draw = new HoloDraw(graphics);
        Area p = at.panel();
        draw.glow(p.x(), p.y(), p.w(), p.h(), 8, CYAN);
        draw.framed(p.x(), p.y(), p.w(), p.h(), 8, CYAN, CYAN, OUTLINE);
        draw.box(p.x() + 2, p.y() + 2, p.w() - 4, p.h() - 4, 7, PANEL, PANEL);
        header(draw);
        for (Page each : Page.values()) {
            tab(draw, each.ordinal(), each.name().toLowerCase(java.util.Locale.ROOT), each == page, mouseX, mouseY);
        }
        if (page == Page.STORAGE) {
            storage(draw);
        } else {
            grid(draw, mouseX, mouseY);
            if (making() != null) {
                component(draw, mouseX, mouseY);
            } else {
                build(draw, mouseX, mouseY);
            }
        }
        done(draw);
        slots(draw);
        queue(draw, mouseX, mouseY, partialTick);
        buttons(draw, mouseX, mouseY);
        Draw.flush(graphics);
    }

    /** Why the linked network gives nothing. */
    private String offline() {
        return menu.networkTrouble() == com.wrights.storage.DigitalAccess.Trouble.NONE ? "offline" : menu.networkTrouble().key();
    }

    private Component linked() {
        return text(menu.network() == DigitalLink.Kind.NONE ? "no_storage" : menu.networkOnline() ? "digital_online" : "digital_offline");
    }

    /** What the header says about digital storage, with room for its dot. */
    Area digital() {
        Area p = at.panel();
        int energy = font.width(text("energy", menu.energyPercent()));
        int w = Math.min(font.width(linked()), p.w() - 40 - energy - Math.min(110, font.width(title))) + 8;
        return new Area(p.right() - 15 - energy - 8 - w, p.y() + 5, w, 10);
    }

    private void header(HoloDraw draw) {
        Area p = at.panel();
        int y = p.y() + 22;
        Component energy = text("energy", menu.energyPercent());
        draw.text(energy, p.right() - 15 - font.width(energy), p.y() + 6, 80, 1F, HoloStyle.LIGHT_CYAN);
        Area link = digital();
        boolean none = menu.network() == DigitalLink.Kind.NONE;
        if (!none) {
            draw.rect(link.x(), link.y() + 3, 4, 4, menu.networkOnline() ? READY : WARNING);
        }
        draw.text(linked(), link.x() + 8, link.y() + 1, link.w() - 8, 1F, none ? HoloStyle.MUTED : HoloStyle.LIGHT_CYAN);
        float room = link.x() - p.x() - 22;
        float end = p.x() + 14 + Math.min(room, font.width(title));
        draw.text(title, p.x() + 14, p.y() + 10, room, 1F, HoloStyle.TEXT);
        draw.line(p.x() + 14, y, end, y, 1F, CYAN);
        draw.line(end, y, end + 5, y - 5, 1F, CYAN);
        draw.line(end + 5, y - 5, p.right() - 12, y - 5, 1F, CYAN);
        draw.rect(p.right() - 13, y - 6.5F, 3, 3, CYAN);
        Draw.flush(draw.graphics);
    }

    /** All that can be built. */
    private void grid(HoloDraw draw, int mouseX, int mouseY) {
        Area a = at.grid();
        List<Component> heads = new ArrayList<>(List.of(text("one_wright")));
        BuildGrid.PARTS.forEach(part -> heads.add(text(key(part, WrightTier.RANGER))));
        float headSize = common(heads, at.stepX() - 1, 0.7F);
        for (int column = 0; column < BuildGrid.COLUMNS; column++) {
            Area cell = at.cell(column, 0, 0);
            draw.centered(heads.get(column), cell.x() + cell.w() / 2F, at.heads().y() + (0.7F - headSize) * 4F, at.stepX(), headSize, HoloStyle.MUTED);
        }
        float nameSize = common(grid.rows().stream().filter(row -> row > 0).map(BuildGrid::name).toList(), at.nameWidth(), 1F);
        int most = Math.max(0, grid.rows().size() * at.stepY() - 1 - a.h());
        gridScroll = Math.clamp(gridScroll, 0, most);
        if (most > 0) {
            Draw.flush(draw.graphics);
            clip(draw.graphics, a.x(), a.y(), a.w(), a.h());
        }
        for (int row = 0; row < grid.rows().size(); row++) {
            if (grid.rows().get(row) > 0) {
                draw.text(BuildGrid.name(grid.rows().get(row)), a.x(), at.cell(0, row, gridScroll).y() + at.stepY() / 2F - 1 - nameSize * 4F, at.nameWidth() + 1, nameSize, HoloStyle.MUTED);
            }
        }
        if (!grid.hasParts(WrightTier.SCOUT)) {
            Area first = at.cell(1, 0, gridScroll);
            wrapped(draw, List.of(new Line(text("scout_parts"), HoloStyle.MUTED)), first.x() + 2, first.y() + 2, at.stepX() * 4 - 4, first.h() - 3, 0.75F);
        }
        BuildGrid.Cell over = tileAt(mouseX, mouseY);
        for (BuildGrid.Cell cell : grid.cells()) {
            Area each = at.cell(cell.column(), cell.row(), gridScroll);
            if (each.bottom() > a.y() && each.y() < a.bottom()) {
                cell(draw, cell, each, cell.wright() ? component < 0 && cell.group() == tier : cell.recipe() == component, cell.equals(over));
            }
        }
        if (most > 0) {
            Draw.flush(draw.graphics);
            draw.graphics.disableScissor();
            float bar = a.h() * (float) a.h() / (a.h() + most);
            draw.rect(a.right(), a.y() + (a.h() - bar) * gridScroll / most, 1.5F, bar, CYAN);
        }
    }

    /** The size at which all of them fit, so that names beside each other look alike. */
    private float common(List<Component> names, float room, float most) {
        return Math.min(most, room / Math.max(1, names.stream().mapToInt(font::width).max().orElse(1)));
    }

    /** What keeps the player from building what is on that tile, or null. */
    @Nullable
    private ResearchNode missing(BuildGrid.Cell cell) {
        return cell.wright() ? menu.missingResearch(cell.group()) : menu.missingComponent(cell.recipe());
    }

    private void cell(HoloDraw draw, BuildGrid.Cell cell, Area a, boolean chosen, boolean hover) {
        boolean locked = missing(cell) != null;
        draw.framed(a.x(), a.y(), a.w(), a.h(), 2, chosen ? TEAL : DARK, chosen ? TEAL : PANEL, chosen ? CYAN : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE);
        float x = a.x() + a.w() / 2F;
        // On a narrow tile the number stands under the picture.
        boolean under = a.h() >= a.w() + 4 && !cell.wright();
        float y = under ? a.y() + a.w() / 2F : a.y() + a.h() / 2F;
        float size = Math.min(a.w(), a.h()) - (under ? 3 : 4);
        if (cell.wright()) {
            AgePage.wright(draw.graphics, cell.group(), x, y, size, LightTexture.FULL_BRIGHT, 215F);
        } else {
            draw.item(recipes().get(cell.recipe()).makes().copyWithCount(1), x, y, Math.min(18, size));
        }
        Draw.flush(draw.graphics);
        Draw.push(draw.graphics);
        Draw.move(draw.graphics, 0F, 0F, 200F);
        if (locked) {
            draw.rect(a.x() + 1, a.y() + 1, a.w() - 2, a.h() - 2, 0xC80A0C14);
            draw.lock(x - 3.5F, a.y() + a.h() / 2F - 3);
        } else if (!cell.wright()) {
            Item item = recipes().get(cell.recipe()).makes().getItem();
            Kept kept = menu.kept(cell.recipe());
            int here = menu.inStock(item);
            if (here > 0) {
                Component number = Component.literal(short_(here));
                float scale = Math.min(under ? 0.65F : 0.75F, (a.w() - 4F) / font.width(number));
                float left = a.right() - 2 - font.width(number) * scale;
                float top = a.bottom() - 1.5F - 8 * scale;
                // Dark round it, since some platings are as light as the number.
                for (int i = 0; i < 9; i++) {
                    if (i != 4) {
                        draw.text(number, left + (i % 3 - 1) * scale, top + (i / 3 - 1) * scale, a.w(), scale, 0xFF10131E);
                    }
                }
                Draw.flush(draw.graphics);
                Draw.move(draw.graphics, 0F, 0F, 1F);
                draw.text(number, left, top, a.w(), scale, READY);
            }
            if (kept.number() > 0) {
                int color = kept.here() < kept.number() ? WARNING : READY;
                draw.rect(a.x() + 2, a.y() + 2, 5, 2, color);
                draw.rect(a.x() + 2, a.y() + 2, 2, 5, color);
            }
        }
        Draw.flush(draw.graphics);
        Draw.pop(draw.graphics);
    }

    /** The tile there, or null. */
    @Nullable
    private BuildGrid.Cell tileAt(double mouseX, double mouseY) {
        if (page != Page.BUILD || !at.grid().has(mouseX, mouseY)) {
            return null;
        }
        return grid.cells().stream().filter(cell -> at.cell(cell.column(), cell.row(), gridScroll).has(mouseX, mouseY)).findFirst().orElse(null);
    }

    private record Line(Component text, int color) {
    }

    /** Lines broken between words, made smaller until they fit in the height. Returns where they end. */
    private float wrapped(HoloDraw draw, List<Line> lines, float x, float y, float w, float h, float scale) {
        float size = scale;
        while (size > 0.5F && tall(lines, w, size) > h) {
            size -= 0.05F;
        }
        float down = y;
        for (Line line : lines) {
            for (var each : font.split(line.text, (int) (w / size))) {
                draw.line(each, x, down, size, line.color);
                down += 9.5F * size;
            }
        }
        return down;
    }

    private float tall(List<Line> lines, float w, float scale) {
        return lines.stream().mapToInt(line -> font.split(line.text, (int) (w / scale)).size()).sum() * 9.5F * scale;
    }

    private void tab(HoloDraw draw, int index, String key, boolean on, int mouseX, int mouseY) {
        Area a = at.tab(index);
        draw.framed(a.x(), a.y(), a.w(), a.h(), 3, on ? TEAL : DARK, on ? TEAL : PANEL, on ? CYAN : a.has(mouseX, mouseY) ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
        draw.centered(text(key), a.x() + a.w() / 2F, a.y() + (a.h() - 7) / 2F, a.w() - 8, 1F, on ? HoloStyle.TEXT : HoloStyle.MUTED);
    }

    private void component(HoloDraw draw, int mouseX, int mouseY) {
        AssemblerRecipe making = making();
        if (making == null) {
            return;
        }
        int tiles = making.takes().size();
        Area v = at.product(tiles);
        float x = v.x() + v.w() / 2F;
        float y = v.y() + v.h() / 2F;
        float size = Math.min(48, v.h() * 0.8F);
        int batch = making.makes().getCount();
        Component name = making.makes().getHoverName().plainCopy();
        name(draw, batch > 1 ? text("name_amount", name, batch) : name);
        halo(draw, x, y, v);
        draw.item(making.makes().copyWithCount(1), x, y, size);
        Map<Item, Integer> lacks = plan(making, count).lacks();
        for (int i = 0; i < making.takes().size(); i++) {
            ItemStack each = making.takes().get(i);
            int need = each.getCount() * count;
            int have = menu.have(each.getItem());
            // Blue when there is too little, but the assembler or the network makes the rest.
            Component called = each.getItem() instanceof WrightPartItem part ? text("tier_part", name(part.tier()), partName(part, part.tier(), each.getCount())) : each.getHoverName().plainCopy();
            tile(draw, at.ingredient(i, tiles), each, called, have, need, have < need && !lacks.containsKey(each.getItem()));
        }
        status(draw, mouseX, mouseY);
        keep(draw, making, mouseX, mouseY);
    }

    private void name(HoloDraw draw, Component name) {
        Area a = at.name();
        draw.centered(name, a.x() + a.w() / 2F, a.y(), a.w(), 1F, HoloStyle.TEXT);
    }

    /** How many of the chosen component are kept in stock, and how it goes. */
    private void keep(HoloDraw draw, AssemblerRecipe making, int mouseX, int mouseY) {
        Kept kept = menu.kept(component);
        Area a = at.keep();
        Area fewer = at.keepFewer();
        Area more = at.keepMore();
        draw.framed(a.x(), a.y(), a.w(), a.h(), 3, DARK, PANEL, HoloStyle.INNER_EDGE);
        draw.text(text("keep"), a.x() + 5, a.y() + 5, fewer.x() - a.x() - 8, 1F, HoloStyle.TEXT);
        draw.button(fewer.x(), fewer.y(), fewer.w(), fewer.h(), false, keepsFewer() && fewer.has(mouseX, mouseY));
        draw.button(more.x(), more.y(), more.w(), more.h(), false, keepsMore() && more.has(mouseX, mouseY));
        draw.centered(Component.literal("-"), fewer.x() + fewer.w() / 2F, fewer.y() + 2, 10, 1F, keepsFewer() ? HoloStyle.TEXT : HoloStyle.BAR_OFF);
        draw.centered(Component.literal("+"), more.x() + more.w() / 2F + 0.5F, more.y() + 2, 10, 1F, keepsMore() ? HoloStyle.TEXT : HoloStyle.BAR_OFF);
        int color = kept.why() == Why.OFF ? HoloStyle.MUTED : kept.why() == Why.FULL ? READY : WARNING;
        draw.centered(Component.literal(String.valueOf(kept.number())), (fewer.right() + more.x()) / 2F, fewer.y() + 3, more.x() - fewer.right() - 2, 1F, kept.number() > 0 ? color : HoloStyle.MUTED);
        draw.text(keeps(making, kept), a.x() + 5, a.y() + 18, a.w() - 10, 0.8F, color);
    }

    /** For {@link DevShots}. */
    Area keepArea() {
        return at.keep();
    }

    private Component keeps(AssemblerRecipe making, Kept kept) {
        int here = kept.here();
        return switch (kept.why()) {
            case OFF -> text("keep_off");
            case FULL -> text("keep_full", here);
            case MAKING -> text("keep_building", here, making.makes().getCount());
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

    private void halo(HoloDraw draw, float x, float y, Area room) {
        for (int i = 6; i > 0; i--) {
            draw.band(x, y + 6, room.w() / 12F * i, room.h() * 0.075F * i, 0F, 0F, HoloDraw.alpha(CYAN, 0.035F));
        }
        Draw.flush(draw.graphics);
    }

    private void build(HoloDraw draw, int mouseX, int mouseY) {
        Way way = way();
        Area v = at.wright();
        float x = v.x() + v.w() / 2F;
        float y = v.y() + v.h() / 2F;
        name(draw, name(tier));
        halo(draw, x, y, v);
        AgePage.wright(draw.graphics, tier, x, y, Math.min(v.w(), v.h() * 1.35F), LightTexture.FULL_BRIGHT, null);
        start(draw, at.starts(), way);
        for (int i = 0; i < BuildGrid.PARTS.size(); i++) {
            PartSlot part = BuildGrid.PARTS.get(i);
            Item item = part.item(tier);
            int need = way.sum(WayStep::needs, item);
            tile(draw, at.tile(i), new ItemStack(item), text(key(part, tier)), menu.have(part, tier), need, way.sum(WayStep::lacks, item) > 0 && way.sum(WayStep::gone, item) == 0);
        }
        status(draw, mouseX, mouseY);
    }

    /** The wright that the first one starts from, how many steps it goes through, and the slot to put one in. */
    private void start(HoloDraw draw, Area a, Way way) {
        Start start = way.starts.getFirst();
        boolean gone = way.lacking(true) != null;
        boolean lacks = way.lacking(false) != null;
        draw.framed(a.x(), a.y(), a.w(), a.h(), 3, DARK, PANEL, gone ? LACK : lacks ? HoloStyle.LIGHT_CYAN : CYAN);
        float room = at.wrightSlot(0).x() - 5 - a.x() - 4;
        boolean fresh = start.wright().isEmpty();
        draw.text(text(way.count > 1 ? "first_from" : fresh ? "starts_from" : start.place() == AdvancedAssemblerBlockEntity.Place.FINISHED ? "starts_from_done" : "starts_from_your"),
                a.x() + 4, a.y() + 3, room, 0.75F, HoloStyle.MUTED);
        draw.text(fresh ? text("new_scout_parts") : wrightName(start), a.x() + 4, a.y() + 10, room, 0.85F, HoloStyle.TEXT);
        int steps = start.order(tier).steps().size();
        draw.text(steps == 1 ? text("step") : text("steps", steps), a.x() + 4, a.y() + 19, room, 0.75F, gone ? LACK : lacks ? HoloStyle.LIGHT_CYAN : READY);
    }

    private static Component wrightName(Start start) {
        return WrightTier.numbered(text("tier_wright", name(start.parts().chassis())), start.parts().chassis());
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
            (gone ? step.gone : step.lacks).forEach((item, count) -> names.append(names.getSiblings().isEmpty() ? "" : ", ").append(count + " ").append(partName(item, step.tier, count)));
            out.add(text(gone ? "step_lacks" : "step_comes", name(step.tier), names).copy().withStyle(gone ? net.minecraft.ChatFormatting.RED : net.minecraft.ChatFormatting.AQUA));
        }
        return out;
    }

    /** The short name of so many of a part. */
    private static Component partName(Item item, int tier, int count) {
        return item instanceof WrightPartItem part ? text((count == 1 ? "one_" : "many_") + key(part.slot(), tier)) : item.getDescription();
    }

    /** @param comes too little now, but the rest comes by itself */
    private void tile(HoloDraw draw, Area a, ItemStack icon, Component name, int have, int need, boolean comes) {
        boolean enough = have >= need;
        int fill = comes ? DARK : enough ? TEAL : LACK_FILL;
        draw.framed(a.x(), a.y(), a.w(), a.h(), 3, fill, fill, comes ? HoloStyle.LIGHT_CYAN : enough ? CYAN : LACK);
        float middle = a.x() + a.w() / 2F;
        int color = comes ? HoloStyle.LIGHT_CYAN : enough ? READY : LACK;
        Component number = Component.literal(short_(have) + "/" + need);
        if (a.h() <= AdvancedAssemblerLayout.LOW_TILE_H) {
            // Two rows of them: the name is in the tooltip.
            draw.item(icon.copyWithCount(1), middle, a.y() + 8, 12);
            draw.centered(number, middle, a.bottom() - 8, a.w() - 3, 0.75F, color);
            return;
        }
        draw.item(icon.copyWithCount(1), middle, a.y() + 9, 15);
        if (a.h() < AdvancedAssemblerLayout.NAMED_TILE_H) {
            draw.centered(name, middle, a.bottom() - 16, a.w() - 3, 0.75F, HoloStyle.TEXT);
        } else {
            named(draw, name.getString(), middle, a.y() + 18, a.w() - 3);
        }
        draw.centered(number, middle, a.bottom() - 9, a.w() - 3, 0.85F, color);
    }

    /** A name on one line, or on two when it is long. */
    private void named(HoloDraw draw, String name, float middle, float y, float room) {
        int middleSpace = -1;
        for (int i = name.indexOf(' '); i >= 0; i = name.indexOf(' ', i + 1)) {
            if (middleSpace < 0 || Math.max(i, name.length() - i) < Math.max(middleSpace, name.length() - middleSpace)) {
                middleSpace = i;
            }
        }
        if (middleSpace < 0 || font.width(name) * 0.65F <= room) {
            draw.centered(Component.literal(name), middle, y + 3, room, 0.75F, HoloStyle.TEXT);
            return;
        }
        Component first = Component.literal(name.substring(0, middleSpace));
        Component second = Component.literal(name.substring(middleSpace + 1));
        float scale = Math.min(0.7F, room / Math.max(font.width(first), font.width(second)));
        draw.centered(first, middle, y, room, scale, HoloStyle.TEXT);
        draw.centered(second, middle, y + 6.5F, room, scale, HoloStyle.TEXT);
    }

    private static String short_(int count) {
        return count < 1000 ? String.valueOf(count) : count / 1000 + "k";
    }

    private enum Link {
        NONE, RESEARCH, STORAGE
    }

    /** What the box under the tiles says: a colour for the first line, what follows it, and what a click on the last line opens. */
    private record Status(int color, boolean wrong, Component first, List<Component> more, Link link) {
        private static Status of(int color, Component first, Component... more) {
            return new Status(color, false, first, List.of(more), Link.NONE);
        }
    }

    private Status now() {
        if (!menu.mine()) {
            return Status.of(WARNING, text("not_yours"), text("not_yours_hint"));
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
            missing = text("missing", first.getValue(), name(lacks.tier), partName(first.getKey(), lacks.tier, first.getValue()));
        }
        if (menu.missingResearch(tier) != null) {
            return locked(missing);
        }
        if (lacks != null && hard) {
            // A new one lacks the parts of a tier that a finished wright has behind it.
            boolean lower = tier > WrightTier.SCOUT && lacks.tier < tier;
            return new Status(LACK, true, missing, List.of(lower ? text("or_wright") : elsewhere()), Link.STORAGE);
        }
        if (room() == 0) {
            return Status.of(WARNING, text("full"));
        }
        if (full()) {
            return Status.of(WARNING, text("room"));
        }
        int energy = WrightsConfig.assemblerEnergy(way.steps.getFirst().tier);
        if (menu.energy() < energy) {
            return noEnergy(energy);
        }
        if (lacks != null) {
            return Status.of(HoloStyle.LIGHT_CYAN, missing, text(way.made ? "builds_rest" : "ordering"), text("ends_done"));
        }
        return Status.of(READY, text("ready"), text(!menu.networkOnline() || fromStock() ? "from_stock" : "from_network"), text("ends_done"));
    }

    private Status locked(@Nullable Component missing) {
        List<Component> more = new ArrayList<>();
        if (missing != null) {
            more.add(missing);
        }
        if (!lab) {
            more.add(text("no_lab"));
        }
        return new Status(WARNING, false, text("locked_title"), more, lab ? Link.RESEARCH : Link.NONE);
    }

    private static Status noEnergy(int energy) {
        return Status.of(WARNING, text("no_energy", String.format(java.util.Locale.ROOT, "%,d", energy)), text("no_energy_hint"));
    }

    private Component elsewhere() {
        return text(menu.networkOnline() ? "or_add" : menu.network() == DigitalLink.Kind.NONE ? "or_link" : "or_" + offline());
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
            return locked(missing);
        }
        if (most() == 0) {
            return Status.of(WARNING, text(room() == 0 ? "full" : "full_first"));
        }
        List<ItemStack> before = plan.first(making);
        if (missing != null) {
            Item lacking = plan.lacks().keySet().iterator().next();
            List<Component> more = new ArrayList<>();
            if (!own) {
                before.stream().filter(each -> AssemblerRecipe.making(recipes(), each.getItem()).needs().containsKey(lacking))
                        .findFirst().ifPresent(each -> more.add(text("for_first", each.getHoverName().plainCopy())));
            }
            more.add(elsewhere());
            return new Status(LACK, true, missing, more, Link.STORAGE);
        }
        if (before.isEmpty() && !AdvancedAssemblerBlockEntity.fits(menu.stock(), menu.wrights(), making.makes())) {
            return Status.of(WARNING, text("room"));
        }
        int energy = AdvancedAssemblerBlockEntity.energy(making);
        if (menu.energy() < energy) {
            return noEnergy(energy);
        }
        boolean asked = !plan.asked().isEmpty();
        boolean here = making.takes().stream().allMatch(each -> menu.inStock(each.getItem()) >= each.getCount() * count);
        Component from = text(asked ? "ordering" : !menu.networkOnline() || here ? "from_stock" : "from_network");
        // Parts of wrights go to the parts in Storage, and everything else to Done.
        Component ends = text(making.makes().getItem() instanceof WrightPartItem ? "ends_storage" : "ends_done");
        if (before.isEmpty()) {
            return asked ? Status.of(HoloStyle.LIGHT_CYAN, from, ends) : Status.of(READY, text("ready"), from, ends);
        }
        net.minecraft.network.chat.MutableComponent names = before.getFirst().getHoverName().plainCopy();
        before.stream().skip(1).forEach(each -> names.append(", ").append(each.getHoverName().plainCopy()));
        return before.size() == 1 ? Status.of(HoloStyle.LIGHT_CYAN, text("built_first", names), from, ends) : Status.of(HoloStyle.LIGHT_CYAN, text("built_first_all"), names, from);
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
            out.add(text("tip_network", menu.have(item) - stock).copy().withStyle(net.minecraft.ChatFormatting.GRAY));
            out.add(text(menu.craftable(item) ? "tip_craftable" : "tip_no_pattern").copy().withStyle(net.minecraft.ChatFormatting.GRAY));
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
        Area a = at.status(making() != null);
        draw.framed(a.x(), a.y(), a.w(), a.h(), 3, now.wrong ? LACK_FILL : DARK, now.wrong ? LACK_FILL : PANEL, now.wrong ? LACK : HoloStyle.INNER_EDGE);
        List<Line> lines = new ArrayList<>(List.of(new Line(now.first, now.color)));
        now.more.forEach(each -> lines.add(new Line(each, HoloStyle.MUTED)));
        wrapped(draw, lines, a.x() + 5, a.y() + 4, a.w() - 10, a.h() - (now.link == Link.NONE ? 6 : 16), 0.85F);
        if (now.link != Link.NONE) {
            Area link = link();
            draw.text(text(now.link == Link.STORAGE ? "open_storage" : "open_research"), link.x() + 5, link.y() + 1, link.w() - 10, 0.9F, link.has(mouseX, mouseY) ? HoloStyle.LIGHT_CYAN : CYAN);
        }
    }

    /** The last line of that box, when it opens something. */
    Area link() {
        Area a = at.status(making() != null);
        return new Area(a.x(), a.bottom() - 12, a.w(), 11);
    }

    private void box(HoloDraw draw, Area a, Component title, int color) {
        draw.framed(a.x(), a.y(), a.w(), a.h(), 3, PANEL, PANEL, HoloStyle.INNER_EDGE);
        draw.text(title, a.x() + 4, a.y() + 3, a.w() - 8, 0.85F, color);
    }

    /** The parts, the materials and the player's own. */
    private void storage(HoloDraw draw) {
        Area parts = at.parts();
        Area first = at.stockSlot(AdvancedAssemblerBlockEntity.slot(BuildGrid.PARTS.getFirst(), 1));
        float names = first.x() - 4 - parts.x();
        draw.framed(parts.x(), parts.y(), parts.w(), parts.h(), 3, PANEL, PANEL, HoloStyle.INNER_EDGE);
        draw.text(text("parts"), parts.x() + 3, parts.y() + 3, names - 4, 0.85F, HoloStyle.LIGHT_CYAN);
        for (int i = 0; i < BuildGrid.PARTS.size(); i++) {
            draw.centered(text(key(BuildGrid.PARTS.get(i), WrightTier.RANGER)), first.x() + 8 + i * 18, parts.y() + 4, 17, 0.55F, HoloStyle.MUTED);
        }
        float nameSize = common(java.util.stream.IntStream.rangeClosed(WrightTier.SCOUT, WrightTier.APEX).mapToObj(AdvancedAssemblerScreen::name).toList(), names - 2, 0.9F);
        for (int i = WrightTier.SCOUT; i <= WrightTier.APEX; i++) {
            draw.text(name(i), parts.x() + 3, first.y() + 8 - nameSize * 4F + (i - 1) * 18, names - 1, nameSize, HoloStyle.MUTED);
        }
        Area materials = at.materials();
        box(draw, materials, text("materials"), HoloStyle.LIGHT_CYAN);
        float after = font.width(text("materials")) * 0.85F + 10;
        boolean pages = menu.supplyPages() > 1;
        float hint = materials.w() - after - (pages ? 40 : 4);
        if (hint >= font.width(text("used_in_parts")) * 0.6F) {
            draw.text(text("used_in_parts"), materials.x() + after, materials.y() + 3, hint, 0.75F, HoloStyle.MUTED);
        }
        for (int i = 0; pages && i < 2; i++) {
            Area a = at.turn(i);
            boolean more = i == 0 ? menu.supplyPage() > 0 : menu.supplyPage() < menu.supplyPages() - 1;
            draw.centered(Component.literal(i == 0 ? "<" : ">"), a.x() + a.w() / 2F, a.y() + 2, a.w(), 1F, more ? CYAN : HoloStyle.BAR_OFF);
        }
        if (pages) {
            draw.centered(Component.literal(menu.supplyPage() + 1 + "/" + menu.supplyPages()), (at.turn(0).right() + at.turn(1).x()) / 2F, materials.y() + 3, 14, 0.75F, HoloStyle.MUTED);
        }
        Area own = at.inventoryTitle();
        draw.text(text("your_inventory"), own.x(), own.y() + 1, own.w(), 0.85F, HoloStyle.LIGHT_CYAN);
        Area help = at.help();
        if (help != null) {
            draw.framed(help.x(), help.y(), help.w(), help.h(), 3, DARK, PANEL, HoloStyle.INNER_EDGE);
            wrapped(draw, List.of(new Line(text("where"), HoloStyle.TEXT), new Line(text("where_shift"), HoloStyle.MUTED), new Line(text("pipes"), HoloStyle.MUTED)),
                    help.x() + 6, help.y() + 6, help.w() - 12, help.h() - 10, 0.9F);
        }
    }

    /** What is finished, on both pages. */
    private void done(HoloDraw draw) {
        Area a = at.done();
        draw.framed(a.x(), a.y(), a.w(), a.h(), 4, PANEL, PANEL, 0xFF2F6B45);
        float w = draw.text(text("out"), a.x() + 6, a.y() + 3, a.w() / 2F, 1F, READY);
        float room = a.w() - w - 16;
        float hint = Math.min(room, font.width(text("take_hint")) * 0.75F);
        draw.text(text("take_hint"), a.right() - 5 - hint, a.y() + 4, room, 0.75F, HoloStyle.MUTED);
    }

    /** The frames of the slots on this page, and what the empty ones are for. */
    private void slots(HoloDraw draw) {
        for (Slot slot : menu.slots) {
            if (!slot.isActive()) {
                continue;
            }
            boolean ours = slot.index < AdvancedAssemblerMenu.playerSlots();
            draw.framed(leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18, 1, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID,
                    AdvancedAssemblerMenu.done(slot.index) ? 0xFF3F8F5C : slot.index == AdvancedAssemblerMenu.wrightSlot(0) ? CYAN : ours ? HoloStyle.EDGE : HoloStyle.INNER_EDGE);
        }
        Draw.flush(draw.graphics);
        for (Slot slot : menu.slots) {
            ItemStack wanted = slot.hasItem() || !slot.isActive() ? ItemStack.EMPTY : wanted(slot);
            if (!wanted.isEmpty()) {
                draw.graphics.renderFakeItem(wanted, leftPos + slot.x, topPos + slot.y);
                Draw.push(draw.graphics);
                Draw.move(draw.graphics, 0F, 0F, 200F);
                draw.graphics.fill(leftPos + slot.x, topPos + slot.y, leftPos + slot.x + 16, topPos + slot.y + 16, 0xB00A0C14);
                Draw.pop(draw.graphics);
            }
        }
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
        return slot.index == AdvancedAssemblerMenu.wrightSlot(0) && tier > WrightTier.SCOUT ? WrightItem.tierStack(tier - 1) : ItemStack.EMPTY;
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
                Component name = order.component() != null ? pieces(order.component().makes().getCount()) : name(order.goal());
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
        Draw.flush(draw.graphics);
        clip(draw.graphics, a.x(), a.y(), a.w(), a.h());
        int y = a.y() - scroll;
        for (Card card : cards) {
            if (y + card.height() > a.y() && y < a.bottom()) {
                card(draw, card, new Area(a.x(), y, a.w(), card.height()), a, mouseX, mouseY);
            }
            y += card.height() + AdvancedAssemblerLayout.CARD_GAP;
        }
        Draw.flush(draw.graphics);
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
        Draw.flush(draw.graphics);
    }

    private static Component pieces(int count) {
        return count == 1 ? text("piece") : text("pieces", count);
    }

    /** What the big button says. */
    private Component order() {
        AssemblerRecipe making = making();
        if (making == null) {
            return text(way().starts.getFirst().wright().isEmpty() ? "do_build" : "do_upgrade", name(tier));
        }
        int all = count * making.makes().getCount();
        Item item = making.makes().getItem();
        Component name = item instanceof WrightPartItem part ? partName(item, part.tier(), all) : making.makes().getHoverName().plainCopy();
        return all == 1 ? text("do_build", name) : item instanceof WrightPartItem ? text("do_build_many", all, name) : text("do_build_of", all, name);
    }

    private void buttons(HoloDraw draw, int mouseX, int mouseY) {
        Area fewer = at.fewer();
        Area more = at.more();
        Area b = at.build();
        boolean storage = page == Page.STORAGE;
        float middle = b.x() + b.w() / 2F;
        if (storage) {
            draw.centered(text("put_all_from"), middle, fewer.y() + 8, b.w() - 4, 0.85F, HoloStyle.MUTED);
        } else {
            draw.button(fewer.x(), fewer.y(), fewer.w(), fewer.h(), false, fewer.has(mouseX, mouseY));
            draw.button(more.x(), more.y(), more.w(), more.h(), false, more.has(mouseX, mouseY));
            draw.centered(Component.literal("-"), fewer.x() + fewer.w() / 2F, fewer.y() + 6, 10, 1F, count > 1 ? HoloStyle.TEXT : HoloStyle.MUTED);
            draw.centered(Component.literal("+"), more.x() + more.w() / 2F + 0.5F, more.y() + 6, 10, 1F, count < most() ? HoloStyle.TEXT : HoloStyle.MUTED);
            AssemblerRecipe making = making();
            draw.centered(making != null ? pieces(count * making.makes().getCount()) : count == 1 ? text("wright") : text("wrights", count), middle, fewer.y() + 6, more.x() - fewer.right() - 4, 1F, HoloStyle.TEXT);
        }
        boolean ready = storage ? menu.mine() && menu.canPutAllIn() : ready();
        if (ready) {
            draw.bright(b.x(), b.y(), b.w(), b.h(), b.has(mouseX, mouseY));
        } else {
            draw.button(b.x(), b.y(), b.w(), b.h(), false, false);
        }
        draw.centered(storage ? text("put_all") : order(), middle, b.y() + 9, b.w() - 8, 1F, ready ? HoloStyle.DARK_TEXT : HoloStyle.MUTED);
    }

    @Override
    protected void renderTips(GuiGraphics graphics, int mouseX, int mouseY) {
        super.renderTips(graphics, mouseX, mouseY);
        if (!menu.getCarried().isEmpty()) {
            return;
        }
        if (menu.network() != DigitalLink.Kind.NONE && digital().has(mouseX, mouseY)) {
            graphics.renderComponentTooltip(font, List.of(linked(), text(menu.networkOnline() ? "digital_tip" : offline()).copy().withStyle(net.minecraft.ChatFormatting.GRAY)), mouseX, mouseY);
        }
        if (page == Page.BUILD) {
            buildTips(graphics, mouseX, mouseY);
        } else if (at.build().has(mouseX, mouseY)) {
            graphics.renderComponentTooltip(font, List.of(text("put_all"), text("put_all_tip").copy().withStyle(net.minecraft.ChatFormatting.GRAY),
                    text("put_all_leaves").copy().withStyle(net.minecraft.ChatFormatting.GRAY)), mouseX, mouseY);
        } else if (at.help() == null && at.inventoryTitle().has(mouseX, mouseY)) {
            graphics.renderTooltip(font, font.split(Component.empty().append(text("where_shift")).append(" ").append(text("pipes")), 200), mouseX, mouseY);
        }
        if (hoveredSlot != null && !hoveredSlot.hasItem()) {
            ItemStack wanted = wanted(hoveredSlot);
            if (hoveredSlot.index == AdvancedAssemblerMenu.wrightSlot(0)) {
                graphics.renderTooltip(font, text(toUpgrade() ? "put_wright" : "put_wright_none"), mouseX, mouseY);
            } else if (!wanted.isEmpty()) {
                graphics.renderTooltip(font, wanted.getHoverName(), mouseX, mouseY);
            }
        }
    }

    private void buildTips(GuiGraphics graphics, int mouseX, int mouseY) {
        AssemblerRecipe making = making();
        int tiles = making == null ? BuildGrid.PARTS.size() : making.takes().size();
        for (int i = 0; i < tiles; i++) {
            if ((making == null ? at.tile(i) : at.ingredient(i, tiles)).has(mouseX, mouseY)) {
                graphics.renderComponentTooltip(font, where(making == null ? BuildGrid.PARTS.get(i).item(tier) : making.takes().get(i).getItem()), mouseX, mouseY);
            }
        }
        if (making != null && at.keep().has(mouseX, mouseY)) {
            int batch = making.makes().getCount();
            List<Component> tip = List.of(text("keep"), text("keep_tip").copy().withStyle(net.minecraft.ChatFormatting.GRAY), text("keep_orders").copy().withStyle(net.minecraft.ChatFormatting.GRAY),
                    text("keep_shift", batch, batch * AdvancedAssemblerMenu.KEEP_MANY).copy().withStyle(net.minecraft.ChatFormatting.GRAY));
            // Over the box, so that the number is seen while it is changed.
            graphics.renderComponentTooltip(font, tip, mouseX, at.keep().y() + 6 - tip.size() * 10);
        }
        if (making == null && at.starts().has(mouseX, mouseY) && hoveredSlot == null) {
            graphics.renderComponentTooltip(font, steps(way()), mouseX, mouseY);
        }
        BuildGrid.Cell cell = tileAt(mouseX, mouseY);
        if (cell != null) {
            graphics.renderComponentTooltip(font, tip(cell), mouseX, mouseY);
        }
    }

    private List<Component> tip(BuildGrid.Cell cell) {
        List<Component> out = new ArrayList<>();
        out.add(cell.wright() ? WrightItem.tierStack(cell.group()).getHoverName() : recipes().get(cell.recipe()).makes().getHoverName());
        ResearchNode missing = missing(cell);
        if (missing != null) {
            out.add(Component.translatable("screen.wrights.assembler_research", Research.name(missing)).withStyle(net.minecraft.ChatFormatting.GOLD));
        }
        if (!cell.wright()) {
            Kept kept = menu.kept(cell.recipe());
            out.add(text("tip_stock", menu.inStock(recipes().get(cell.recipe()).makes().getItem())).copy().withStyle(net.minecraft.ChatFormatting.GREEN));
            if (kept.number() > 0) {
                out.add(text("tip_keep", kept.number()).copy().withStyle(kept.here() < kept.number() ? net.minecraft.ChatFormatting.GOLD : net.minecraft.ChatFormatting.GREEN));
            }
        }
        return out;
    }

    /** Whether the player has a wright that the slot takes for the chosen tier. */
    private boolean toUpgrade() {
        return menu.mine() && AdvancedAssemblerBlockEntity.toUpgrade(minecraft.player.getInventory()::getItem, tier) >= 0;
    }

    /** Whether a click takes what is in that slot all the way: what is finished, and the wright to upgrade. */
    private static boolean taken(@Nullable Slot slot) {
        return slot != null && slot.hasItem() && (AdvancedAssemblerMenu.done(slot.index) || slot.index == AdvancedAssemblerMenu.wrightSlot(0));
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        List<Component> out = super.getTooltipFromContainerItem(stack);
        if (taken(hoveredSlot)) {
            out.add(text("take_wright").copy().withStyle(net.minecraft.ChatFormatting.AQUA));
        }
        return out;
    }

    // ------------------------------------------------------------------ clicks

    /** What is finished goes straight to the player. On the Build page their slots are not seen, so the slot there takes a wright from them by itself. */
    @Override
    protected void slotClicked(Slot slot, int index, int button, ClickType type) {
        boolean plain = type == ClickType.PICKUP && menu.getCarried().isEmpty();
        if (plain && slot != null && !slot.hasItem() && slot.index == AdvancedAssemblerMenu.wrightSlot(0)) {
            if (toUpgrade()) {
                button(AdvancedAssemblerMenu.putWright(tier));
            }
            return;
        }
        super.slotClicked(slot, index, button, plain && taken(slot) ? ClickType.QUICK_MOVE : type);
    }

    @Override
    protected boolean clicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return false;
        }
        for (Page each : Page.values()) {
            if (at.tab(each.ordinal()).has(mouseX, mouseY)) {
                show(each);
                click();
                return true;
            }
        }
        if (page == Page.STORAGE ? storageClicked(mouseX, mouseY) : buildClicked(mouseX, mouseY)) {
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

    private boolean storageClicked(double mouseX, double mouseY) {
        for (int i = 0; menu.supplyPages() > 1 && i < 2; i++) {
            if (at.turn(i).has(mouseX, mouseY)) {
                menu.showSupplies(menu.supplyPage() + (i == 0 ? -1 : 1));
                click();
                return true;
            }
        }
        if (at.build().has(mouseX, mouseY)) {
            if (menu.mine() && menu.canPutAllIn()) {
                button(AdvancedAssemblerMenu.putAllIn());
            }
            return true;
        }
        return false;
    }

    private boolean buildClicked(double mouseX, double mouseY) {
        BuildGrid.Cell cell = tileAt(mouseX, mouseY);
        if (cell != null) {
            // A wright in the hand has its slot only where wrights are built.
            if (cell.wright() || menu.getCarried().isEmpty()) {
                choose(cell);
                click();
            }
            return true;
        }
        if (making() != null && at.keep().has(mouseX, mouseY)) {
            boolean more = at.keepMore().has(mouseX, mouseY);
            if (more ? keepsMore() : keepsFewer() && at.keepFewer().has(mouseX, mouseY)) {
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
                button(making() != null ? AdvancedAssemblerMenu.component(component, taken) : AdvancedAssemblerMenu.order(tier, taken));
            }
            return true;
        }
        Link link = link().has(mouseX, mouseY) ? now().link : Link.NONE;
        if (link == Link.STORAGE) {
            show(Page.STORAGE);
            click();
        } else if (link == Link.RESEARCH) {
            ResearchLabScreen.openAt(making() != null ? menu.missingComponent(component) : menu.missingResearch(tier));
            button(AdvancedAssemblerMenu.openResearch());
        }
        return link != Link.NONE;
    }

    private void choose(BuildGrid.Cell cell) {
        component = cell.recipe();
        if (cell.wright()) {
            tier = cell.group();
        }
        count = 1;
        shown();
    }

    /** Tells the menu which slots there are now. */
    private void shown() {
        menu.show(page == Page.STORAGE ? AdvancedAssemblerMenu.Shown.STORAGE : making() != null ? AdvancedAssemblerMenu.Shown.PART : AdvancedAssemblerMenu.Shown.WRIGHT);
    }

    private void show(Page next) {
        // Not with something in the hand that no slot there is for.
        ItemStack held = menu.getCarried();
        boolean wright = held.getItem() instanceof WrightItem;
        if (next == Page.BUILD && !held.isEmpty() && !wright) {
            return;
        }
        if (next == Page.BUILD && page != next && wright) {
            // To the slot for it, and to what it can become.
            component = -1;
            tier = Math.max(tier, AdvancedAssemblerBlockEntity.targetOf(held));
        }
        page = next;
        shown();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (at.queue().has(WrightsGuiScale.localX(mouseX, this.width), WrightsGuiScale.localY(mouseY, this.height))) {
            scroll -= (int) Math.round(scrollY * 16);
            return true;
        }
        double x = WrightsGuiScale.localX(mouseX, this.width);
        double y = WrightsGuiScale.localY(mouseY, this.height);
        if (page == Page.BUILD && at.grid().has(x, y)) {
            gridScroll -= (int) Math.round(scrollY * at.stepY());
            return true;
        }
        if (page == Page.STORAGE && at.materials().has(x, y) && menu.supplyPages() > 1) {
            menu.showSupplies(menu.supplyPage() - (int) Math.signum(scrollY));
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

    /** The tile of what makes that, for {@link DevShots}. */
    Area tileOf(Item item) {
        int recipe = recipes().indexOf(AssemblerRecipe.making(recipes(), item));
        BuildGrid.Cell cell = grid.cells().stream().filter(each -> !each.wright() && each.recipe() == recipe).findFirst().orElseThrow();
        return at.cell(cell.column(), cell.row(), gridScroll);
    }

    Area starts() {
        return at.starts();
    }

    Area tile(int index) {
        return at.tile(index);
    }

    /** Opens the screen the way a picture of it needs (see {@link DevShotSteps}). */
    void pose(int tier, boolean storage) {
        this.tier = tier;
        component = -1;
        page = storage ? Page.STORAGE : Page.BUILD;
        shown();
    }

    void poseComponent(Item item, int count) {
        page = Page.BUILD;
        component = recipes().indexOf(AssemblerRecipe.making(recipes(), item));
        shown();
        this.count = count;
    }
}
