package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import com.wrights.WrightsConfig;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.AdvancedAssemblerBlockEntity.Mode;
import com.wrights.client.AdvancedAssemblerLayout.Area;
import com.wrights.drone.AssemblyQueue;
import com.wrights.drone.AssemblyQueue.Order;
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.item.WrightItem;
import com.wrights.item.WrightPartItem;
import com.wrights.menu.AdvancedAssemblerMenu;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.storage.DigitalLink;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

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
    private static final String[] HEADINGS = {"rotor", "kits", "cores", "heads"};
    private static final int LAB_TICKS = 20;

    private AdvancedAssemblerLayout at;
    private int tier = WrightTier.SCOUT;
    private int count = 1;
    private boolean parts;
    private int scroll;
    private boolean lab;
    private int looked;

    public AdvancedAssemblerScreen(AdvancedAssemblerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = AdvancedAssemblerMenu.WIDTH;
        this.imageHeight = AdvancedAssemblerMenu.HEIGHT;
        menu.showSlots(false);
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
        lab = AdvancedAssemblerMenu.lab(minecraft.player) != null;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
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

    private int bodies() {
        return AdvancedAssemblerBlockEntity.bodies(menu.wrights(), tier);
    }

    /** The most that can be ordered now. */
    private int most() {
        return Math.min(bodies(), AssemblyQueue.MAX - orders().size());
    }

    private int[] needs() {
        return AdvancedAssemblerBlockEntity.needs(menu.wrights(), tier);
    }

    /** The first part type there is too little of, or null. */
    @Nullable
    private PartSlot lacks(boolean notCraftable) {
        int[] needs = needs();
        for (PartSlot part : TILES) {
            if (menu.have(part, tier) < needs[part.ordinal()] && !(notCraftable && menu.networkOnline() && menu.craftable(part, tier))) {
                return part;
            }
        }
        return null;
    }

    private boolean ready() {
        return menu.mine() && menu.missingResearch(tier) == null && most() > 0 && lacks(true) == null;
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
        for (int i = WrightTier.SCOUT; i <= WrightTier.APEX; i++) {
            tier(draw, i, at.tier(i).has(mouseX, mouseY));
        }
        tab(draw, 0, "build", !parts, mouseX, mouseY);
        tab(draw, 1, "parts", parts, mouseX, mouseY);
        if (parts) {
            stock(draw);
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
        draw.text(text("tier"), at.tiers().x() + 1, at.tiers().y() - 11, at.tiers().w(), 1F, HoloStyle.MUTED);
        draw.graphics.flush();
    }

    private void tier(HoloDraw draw, int i, boolean hover) {
        Area a = at.tier(i);
        boolean chosen = i == tier;
        boolean locked = menu.missingResearch(i) != null;
        draw.framed(a.x(), a.y(), a.w(), a.h(), 3, chosen ? TEAL : DARK, chosen ? TEAL : PANEL, chosen ? CYAN : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE);
        if (chosen) {
            draw.framed(a.x() + 2, a.y() + 2, a.w() - 4, a.h() - 4, 2, TEAL, TEAL, CYAN);
        }
        draw.graphics.flush();
        float size = Math.min(26, a.w() * 0.34F);
        AgePage.wright(draw.graphics, i, a.x() + 4 + size / 2, a.y() + a.h() / 2F, size, locked ? 0x500050 : LightTexture.FULL_BRIGHT, 215F);
        float x = a.x() + size + 9;
        float room = a.right() - 4 - x;
        float y = a.y() + a.h() / 2F - 10;
        draw.text(name(i), x, y, room, 1F, locked ? HoloStyle.MUTED : HoloStyle.TEXT);
        if (locked) {
            draw.lock(x, y + 11);
            draw.text(text("locked"), x + 10, y + 11, room - 10, 1F, HoloStyle.MUTED);
        } else {
            draw.text(text("tier_n", i), x, y + 11, room, 1F, chosen ? CYAN : HoloStyle.MUTED);
        }
    }

    private void tab(HoloDraw draw, int index, String key, boolean on, int mouseX, int mouseY) {
        Area a = at.tab(index);
        draw.framed(a.x(), a.y(), a.w(), a.h(), 3, on ? TEAL : DARK, on ? TEAL : PANEL, on ? CYAN : a.has(mouseX, mouseY) ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
        draw.centered(text(key), a.x() + a.w() / 2F, a.y() + 5, a.w() - 8, 1F, on ? HoloStyle.TEXT : HoloStyle.MUTED);
    }

    private void build(HoloDraw draw, int mouseX, int mouseY) {
        Area v = at.view();
        float x = v.x() + v.w() / 2F + (tier > WrightTier.SCOUT ? 14 : 0);
        float y = v.y() + v.h() / 2F;
        for (int i = 6; i > 0; i--) {
            draw.band(x, y + 6, 11F * i, v.h() * 0.075F * i, 0F, 0F, HoloDraw.alpha(CYAN, 0.035F));
        }
        draw.graphics.flush();
        AgePage.wright(draw.graphics, tier, x, y, Math.min(118, v.h() * 1.35F), LightTexture.FULL_BRIGHT, null);
        int[] needs = needs();
        if (tier > WrightTier.SCOUT) {
            tile(draw, at.below(), WrightItem.tierStack(tier - 1), name(tier - 1), bodies(), 1);
        }
        for (int i = 0; i < TILES.length; i++) {
            PartSlot part = TILES[i];
            tile(draw, at.tile(i), new ItemStack(part.item(tier)), text(key(part, tier)), menu.have(part, tier), needs[part.ordinal()]);
        }
        status(draw, mouseX, mouseY);
    }

    private void tile(HoloDraw draw, Area a, ItemStack icon, Component name, int have, int need) {
        boolean enough = have >= need;
        draw.framed(a.x(), a.y(), a.w(), a.h(), 3, enough ? TEAL : LACK_FILL, enough ? TEAL : LACK_FILL, enough ? CYAN : LACK);
        float middle = a.x() + a.w() / 2F;
        int icons = a.h() - 23;
        draw.item(icon, middle, a.y() + 2 + icons / 2F, Math.min(24, icons));
        draw.centered(name, middle, a.bottom() - 20, a.w() - 4, 1F, HoloStyle.TEXT);
        draw.centered(Component.literal(short_(have) + "/" + need), middle, a.bottom() - 10, a.w() - 4, 1F, enough ? READY : LACK);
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
        PartSlot lacks = lacks(false);
        boolean hard = lacks(true) != null;
        Component missing = null;
        if (lacks != null) {
            int short_ = needs()[lacks.ordinal()] - menu.have(lacks, tier);
            missing = text("missing", short_, name(tier), text(key(lacks, tier)));
        }
        if (menu.missingResearch(tier) != null) {
            return new Status(WARNING, false, text("locked_title"), missing == null ? text("ready") : missing, text(lab ? "open_research" : "no_lab"), lab);
        }
        if (bodies() == 0) {
            return new Status(LACK, true, Component.translatable(com.wrights.drone.AssemblyText.NEED_WRIGHT, name(tier - 1)), text("put_wright"), text("or_send"), false);
        }
        if (lacks != null && hard) {
            return new Status(LACK, true, missing, text("put_in"), menu.networkOnline() ? text("or_add", network())
                    : menu.network() == DigitalLink.Kind.NONE ? text("or_link") : text("or_" + offline(), network()), false);
        }
        if (orders().size() >= AssemblyQueue.MAX) {
            return new Status(WARNING, false, text("full"), Component.empty(), Component.empty(), false);
        }
        if (full()) {
            return new Status(WARNING, false, text("room"), Component.empty(), Component.empty(), false);
        }
        int energy = WrightsConfig.assemblerEnergy(tier);
        if (menu.energy() < energy) {
            return new Status(WARNING, false, text("no_energy", String.format(java.util.Locale.ROOT, "%,d", energy)), text("no_energy_hint"), Component.empty(), false);
        }
        if (lacks != null) {
            return new Status(HoloStyle.LIGHT_CYAN, false, missing, text("ordering", network()), Component.empty(), false);
        }
        return menu.networkOnline() ? new Status(READY, false, text("ready"), text(fromStock() ? "from_stock" : "from_network", network()), text("orders"), false)
                : new Status(READY, false, text("ready"), text("from_stock"), Component.empty(), false);
    }

    /** Whether the stock has all of it. That is used before anything is fetched. */
    private boolean fromStock() {
        int[] needs = needs();
        for (PartSlot part : TILES) {
            if (menu.inStock(part, tier) < needs[part.ordinal()]) {
                return false;
            }
        }
        return true;
    }

    /** Where the parts of a tile are: in the stock, in the network, or still to be made. */
    private List<Component> where(PartSlot part) {
        int stock = menu.inStock(part, tier);
        List<Component> out = new ArrayList<>();
        out.add(new ItemStack(part.item(tier)).getHoverName());
        out.add(text("tip_stock", stock).copy().withStyle(net.minecraft.ChatFormatting.GRAY));
        if (menu.networkOnline()) {
            out.add(text("tip_network", network(), menu.have(part, tier) - stock).copy().withStyle(net.minecraft.ChatFormatting.GRAY));
            out.add(text(menu.craftable(part, tier) ? "tip_makes" : "tip_no_pattern").copy().withStyle(net.minecraft.ChatFormatting.GRAY));
        }
        return out;
    }

    private boolean full() {
        for (int slot = AdvancedAssemblerBlockEntity.OUT; slot < AdvancedAssemblerBlockEntity.WRIGHT_SLOTS; slot++) {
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
        for (int i = 0; i < TILES.length; i++) {
            int slot = AdvancedAssemblerBlockEntity.slot(TILES[i], 1);
            draw.text(text(HEADINGS[i]), leftPos + AdvancedAssemblerMenu.stockX(slot), topPos + AdvancedAssemblerMenu.stockY(slot) - 11, 90, 1F, HoloStyle.MUTED);
        }
        draw.text(text("finished"), leftPos + AdvancedAssemblerMenu.WRIGHT_X + 20, topPos + AdvancedAssemblerMenu.WRIGHT_Y + 4, 66, 1F, HoloStyle.MUTED);
        draw.text(text("out"), leftPos + AdvancedAssemblerMenu.OUT_X, topPos + AdvancedAssemblerMenu.WRIGHT_Y - 10, 88, 1F, HoloStyle.MUTED);
        draw.text(text("inventory"), leftPos + AdvancedAssemblerMenu.INV_X, topPos + AdvancedAssemblerMenu.INV_Y - 11, 60, 1F, HoloStyle.MUTED);
        draw.text(text("pipes"), leftPos + AdvancedAssemblerMenu.INV_X + 62, topPos + AdvancedAssemblerMenu.INV_Y - 11, 112, 0.75F, HoloStyle.MUTED);
        for (Slot slot : menu.slots) {
            boolean ours = slot.index < AdvancedAssemblerBlockEntity.STOCK + AdvancedAssemblerBlockEntity.WRIGHT_SLOTS;
            draw.framed(leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18, 1, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID,
                    slot.index > AdvancedAssemblerBlockEntity.STOCK && ours ? CYAN : ours ? HoloStyle.EDGE : HoloStyle.INNER_EDGE);
        }
        draw.graphics.flush();
        for (Slot slot : menu.slots) {
            ItemStack wanted = slot.hasItem() ? ItemStack.EMPTY : wanted(slot);
            if (!wanted.isEmpty()) {
                draw.graphics.renderFakeItem(wanted, leftPos + slot.x, topPos + slot.y);
                draw.graphics.pose().pushPose();
                draw.graphics.pose().translate(0F, 0F, 200F);
                draw.graphics.fill(leftPos + slot.x, topPos + slot.y, leftPos + slot.x + 16, topPos + slot.y + 16, 0xB00A0C14);
                draw.graphics.pose().popPose();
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
        return slot.index == AdvancedAssemblerBlockEntity.STOCK ? WrightItem.tierStack(Math.max(1, tier - 1)) : ItemStack.EMPTY;
    }

    // ------------------------------------------------------------------ the queue

    /** One card: a wright being worked on, one that waits, or a finished one that cannot get home. */
    private record Card(int button, @Nullable ItemStack from, int target, Component source, Component state, float progress) {
        int height() {
            return progress >= 0 ? AdvancedAssemblerLayout.RUNNING_H : AdvancedAssemblerLayout.WAITING_H;
        }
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
            out.add(new Card(AdvancedAssemblerMenu.cancelJob(), job.wright(), job.target(), source(job.wright(), job.home()), Component.empty(), progress));
        }
        boolean first = true;
        List<Order> orders = assembler.orders();
        for (int i = 0; i < orders.size(); i++) {
            Order order = orders.get(i);
            Component state = waits(order);
            if (state == null) {
                state = first ? text("next", name(order.target())) : name(order.target());
                first = false;
            }
            out.add(new Card(AdvancedAssemblerMenu.cancel(i), order.wright(), order.target(), source(order.wright(), order.home()), state, -1F));
        }
        for (int i = 0; i < assembler.homeward().size(); i++) {
            var each = assembler.homeward().get(i);
            out.add(new Card(AdvancedAssemblerMenu.take(i), each.wright(), 0, source(each.wright(), each.home()), text("waits_port"), -1F));
        }
        return out;
    }

    /** What an order waits for, or null. */
    @Nullable
    private Component waits(Order order) {
        Map<Item, Integer> missing = AdvancedAssemblerBlockEntity.missing(menu.stock(), order);
        if (!missing.isEmpty() && missing.keySet().iterator().next() instanceof WrightPartItem part) {
            return text("waits", text(key(part.slot(), order.target())));
        }
        return full() ? text("waits_room") : menu.energy() < WrightsConfig.assemblerEnergy(order.target()) ? text("waits_energy") : null;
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
        clip(draw.graphics, a);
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

    /** The game clips in window coordinates, without the screen's own shrinking. */
    private void clip(GuiGraphics graphics, Area a) {
        float factor = WrightsGuiScale.factor();
        float midX = this.width / 2F;
        float midY = this.height / 2F;
        graphics.enableScissor(Math.round((a.x() - midX) * factor + midX), Math.round((a.y() - midY) * factor + midY),
                Math.round((a.right() - midX) * factor + midX), Math.round((a.bottom() - midY) * factor + midY));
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
                draw.item(WrightItem.tierStack(card.target), middle + 22, a.y() + 13, 18);
            } else {
                draw.item(WrightItem.tierStack(card.target), middle, a.y() + 13, 18);
            }
            draw.centered(card.source, middle, a.y() + 25, room, 1F, HoloStyle.TEXT);
            draw.bar(a.x() + 5, a.y() + 37, room, 5, SEGMENTS, card.progress, CYAN);
        } else {
            draw.item(card.from != null ? card.from : WrightItem.tierStack(card.target), a.x() + 13, a.y() + a.h() / 2F, 18);
            float x = a.x() + 25;
            draw.text(card.source, x, a.y() + 8, a.right() - 4 - x - (hover ? 9 : 0), 1F, HoloStyle.TEXT);
            draw.text(card.state, x, a.y() + 21, a.right() - 4 - x, 1F, HoloStyle.MUTED);
        }
        if (hover) {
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
        draw.centered(count == 1 ? text("wright") : text("wrights", count), at.queue().x() + at.queue().w() / 2F, fewer.y() + 7,
                more.x() - fewer.right() - 4, 1F, HoloStyle.TEXT);
        Area b = at.build();
        boolean ready = ready();
        if (ready) {
            draw.bright(b.x(), b.y(), b.w(), b.h(), b.has(mouseX, mouseY));
        } else {
            draw.button(b.x(), b.y(), b.w(), b.h(), false, false);
        }
        draw.centered(text(tier > WrightTier.SCOUT ? "do_upgrade" : "do_build", name(tier)), b.x() + b.w() / 2F, b.y() + 9, b.w() - 8, 1F,
                ready ? HoloStyle.DARK_TEXT : HoloStyle.MUTED);
    }

    @Override
    protected void renderTips(GuiGraphics graphics, int mouseX, int mouseY) {
        super.renderTips(graphics, mouseX, mouseY);
        for (int i = 0; !parts && i < TILES.length; i++) {
            if (at.tile(i).has(mouseX, mouseY)) {
                graphics.renderComponentTooltip(font, where(TILES[i]), mouseX, mouseY);
            }
        }
        if (hoveredSlot != null && !hoveredSlot.hasItem() && menu.getCarried().isEmpty()) {
            ItemStack wanted = wanted(hoveredSlot);
            if (!wanted.isEmpty()) {
                graphics.renderTooltip(font, wanted.getHoverName(), mouseX, mouseY);
            }
        }
    }

    // ------------------------------------------------------------------ clicks

    @Override
    protected boolean clicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return false;
        }
        for (int i = WrightTier.SCOUT; i <= WrightTier.APEX; i++) {
            if (at.tier(i).has(mouseX, mouseY)) {
                tier = i;
                count = 1;
                click();
                return true;
            }
        }
        for (int i = 0; i < 2; i++) {
            if (at.tab(i).has(mouseX, mouseY)) {
                show(i == 1);
                click();
                return true;
            }
        }
        if (at.fewer().has(mouseX, mouseY) || at.more().has(mouseX, mouseY)) {
            count = Math.clamp(count + (at.more().has(mouseX, mouseY) ? 1 : -1), 1, Math.max(1, most()));
            click();
            return true;
        }
        if (at.build().has(mouseX, mouseY)) {
            if (ready()) {
                button(AdvancedAssemblerMenu.order(tier, Math.min(count, most())));
            }
            return true;
        }
        if (!parts && link().has(mouseX, mouseY) && now().link) {
            ResearchLabScreen.openAt(menu.missingResearch(tier));
            button(AdvancedAssemblerMenu.openResearch());
            return true;
        }
        Area shown = at.cards();
        if (shown.has(mouseX, mouseY)) {
            int y = shown.y() - scroll;
            for (Card card : cards(0F)) {
                if (cross(new Area(shown.x(), y, shown.w(), card.height())).has(mouseX, mouseY)) {
                    button(card.button);
                    return true;
                }
                y += card.height() + AdvancedAssemblerLayout.CARD_GAP;
            }
        }
        return false;
    }

    private void show(boolean parts) {
        // Not with something in the hand: there would be no slot left to put it in.
        if (parts || menu.getCarried().isEmpty()) {
            this.parts = parts;
            menu.showSlots(parts);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (at.queue().has(WrightsGuiScale.localX(mouseX, this.width), WrightsGuiScale.localY(mouseY, this.height))) {
            scroll -= (int) Math.round(scrollY * 16);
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

    Area tile(int index) {
        return at.tile(index);
    }

    /** Opens the screen the way a picture of it needs (see {@link DevShotSteps}). */
    void pose(int tier, boolean parts) {
        this.tier = tier;
        show(parts);
    }
}
