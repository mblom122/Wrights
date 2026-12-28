package com.wrights.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.network.BlueprintPayloads;
import com.wrights.util.BlockFilters;

public class BlockPickerScreen extends WrightsScaledScreen implements JeiPreview {
    private enum Tab {
        RECENT,
        INVENTORY,
        ALL
    }

    private static final int COLS = 8;
    private static final int CELL = 18;
    private static final int TRAY_MIN_ROWS = 2;
    private static final int TRAY_MAX_ROWS = 4;
    private static List<Item> allBlocks;
    private static List<Block> sourceFluids;

    private final Screen parent;
    private final UUID id;
    private final int cellX;
    private final int cellY;
    private final int cellZ;
    private final Consumer<BlockState> pick;
    private final Consumer<List<BlockState>> pickMany;
    private final boolean multi;
    private final boolean blocksOnly;
    private final List<Choice> shown = new ArrayList<>();
    private final List<Choice> selected = new ArrayList<>();
    private EditBox search;
    private WrightsButton recentButton;
    private WrightsButton inventoryButton;
    private WrightsButton allButton;
    private WrightsButton addButton;
    private WrightsButton clearButton;
    private Tab tab = Tab.RECENT;
    /** The tab that was open before typing moved the search to All; it comes back when the search is cleared. */
    private Tab tabBeforeSearch;
    /** The block under the crosshair, offered as a one-click pick. Null when there is none or it cannot be picked. */
    private Choice lookChoice;
    private int lookX;
    private int lookY;
    private String builtQuery = "\0";
    private Tab builtTab;
    private int builtNews;
    private boolean asked;
    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int listX;
    private int listY;
    private int listH;
    private int trayX;
    private int trayY;
    private int scroll;
    private int dragIndex = -1;
    private int dragHover = -1;

    public BlockPickerScreen(Screen parent, UUID id, int cellX, int cellY, int cellZ) {
        this(parent, id, cellX, cellY, cellZ, null, null, false);
    }

    private BlockPickerScreen(Screen parent, UUID id, int cellX, int cellY, int cellZ, Consumer<BlockState> pick, Consumer<List<BlockState>> pickMany, boolean blocksOnly) {
        super(Component.translatable(blocksOnly ? "screen.wrights.picker_blocks" : "screen.wrights.picker"));
        this.parent = parent;
        this.id = id;
        this.cellX = cellX;
        this.cellY = cellY;
        this.cellZ = cellZ;
        this.pick = pick;
        this.pickMany = pickMany;
        this.multi = pickMany != null;
        this.blocksOnly = blocksOnly;
    }

    public static void open(Screen parent, UUID id, int x, int y, int z) {
        if (id == null) {
            return;
        }
        net.minecraft.client.Minecraft.getInstance().setScreen(new BlockPickerScreen(parent, id, x, y, z));
    }

    /** Shape materials picker, prefilled with the blocks already chosen so reopening does not start over. */
    public static void openBlocks(Screen parent, List<BlockState> initial, Consumer<List<BlockState>> onDone) {
        if (onDone == null) {
            return;
        }
        BlockPickerScreen screen = new BlockPickerScreen(parent, null, 0, 0, 0, null, onDone, true);
        screen.seedSelected(initial);
        net.minecraft.client.Minecraft.getInstance().setScreen(screen);
    }

    private void seedSelected(List<BlockState> initial) {
        selected.clear();
        if (initial == null) {
            return;
        }
        for (BlockState state : initial) {
            if (!allowsPick(state)) {
                continue;
            }
            Item item = state.getBlock().asItem();
            if (!(item instanceof BlockItem blockItem)) {
                continue;
            }
            Choice choice = Choice.ofBlock(blockItem);
            if (indexInSelected(choice) >= 0) {
                continue;
            }
            if (selected.size() >= TRAY_MAX_ROWS * COLS) {
                break;
            }
            selected.add(choice);
        }
    }

    /** Shape materials need full cubes; blueprint cell picks use the looser store filter. */
    private boolean allowsPick(BlockState state) {
        return blocksOnly ? BlockFilters.canShapeMaterial(state) : BlockFilters.canStore(state);
    }

    /** Screen that opened this picker — library edit does not need the controller held. */
    public Screen parent() {
        return parent;
    }

    @Override
    protected void init() {
        // Wide enough for "Inventory (36)" on a tab.
        fit(290, multi ? 300 : 248, 0F);
        panelW = 290;
        panelH = multi ? 300 : 248;
        panelX = besideJei(panelW);
        panelY = WrightsUi.centerY(panelH, this.height);
        lookChoice = lookedAt();
        if (!asked) {
            // What the player has the most of comes first, also here.
            asked = true;
            PickOrder.ask(PacketDistributor::sendToServer);
        }
        int searchW = panelW - 24 - (lookChoice != null ? CELL + 4 : 0);
        lookX = panelX + 12 + searchW + 4;
        lookY = panelY + 30;
        search = new HoloBox(this.font, panelX + 12, panelY + 31, searchW, 16, Component.translatable("menu.wrights.search"));
        search.setHint(Component.translatable("menu.wrights.search"));
        search.setMaxLength(48);
        search.setResponder(value -> {
            followSearch(value);
            rebuild(true);
        });
        addRenderableWidget(search);
        int tabY = panelY + 50;
        int tabW = (panelW - 32) / 3;
        recentButton = new WrightsButton(panelX + 12, tabY, tabW, 16, Component.translatable("screen.wrights.picker_recent"), button -> setTab(Tab.RECENT));
        inventoryButton = new WrightsButton(panelX + 16 + tabW, tabY, tabW, 16, Component.translatable("screen.wrights.picker_inventory"), button -> setTab(Tab.INVENTORY));
        allButton = new WrightsButton(panelX + 20 + tabW * 2, tabY, tabW, 16, Component.translatable("screen.wrights.picker_all"), button -> setTab(Tab.ALL));
        addRenderableWidget(recentButton);
        addRenderableWidget(inventoryButton);
        addRenderableWidget(allButton);
        listX = panelX + (panelW - COLS * CELL) / 2;
        trayX = listX;
        listY = tabY + 24;
        layoutLists();
        if (multi) {
            int gap = 4;
            int third = (panelW - 24 - gap * 2) / 3;
            int bx = panelX + 12;
            addRenderableWidget(new WrightsButton(bx, panelY + panelH - 28, third, 16, Component.translatable("menu.wrights.close"), button -> onClose()));
            bx += third + gap;
            clearButton = new WrightsButton(bx, panelY + panelH - 28, third, 16, Component.translatable("screen.wrights.picker_clear"), button -> clearSelected(), true);
            addRenderableWidget(clearButton);
            bx += third + gap;
            addButton = new WrightsButton(bx, panelY + panelH - 28, panelX + panelW - 12 - bx, 16, Component.translatable("screen.wrights.picker_confirm"), button -> confirmSelected()).setPrimary(true);
            addRenderableWidget(addButton);
            markAdd();
        } else {
            addRenderableWidget(new WrightsButton(panelX + 12, panelY + panelH - 28, panelW - 24, 16, Component.translatable("menu.wrights.close"), button -> onClose()));
        }
        markTabs();
        // New tab buttons need their counts, even when the search and tab did not change (window resize).
        builtQuery = "\0";
        tabBeforeSearch = null;
        rebuild(true);
    }

    private void layoutLists() {
        int footer = 36;
        if (multi) {
            int trayRows = trayRows();
            int trayBlock = 16 + trayRows * CELL + 6;
            trayY = panelY + panelH - footer - trayBlock;
            listH = Math.max(CELL + 4, trayY - listY - 8);
        } else {
            trayY = panelY + panelH - footer;
            listH = panelH - 112;
        }
    }

    private int trayRows() {
        int need = Math.max(TRAY_MIN_ROWS, (selected.size() + COLS) / COLS);
        return Math.min(TRAY_MAX_ROWS, need);
    }

    private int traySlots() {
        return trayRows() * COLS;
    }

    private void markAdd() {
        if (addButton != null) {
            addButton.active = !selected.isEmpty();
        }
        if (clearButton != null) {
            clearButton.active = !selected.isEmpty();
        }
    }

    private void clearSelected() {
        selected.clear();
        dragIndex = -1;
        dragHover = -1;
        markAdd();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        WrightsUi.scrim(graphics, this.width, this.height);
        WrightsUi.panel(graphics, panelX, panelY, panelW, panelH);
    }

    @Override
    protected void renderScaled(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        layoutLists();
        super.renderScaled(graphics, mouseX, mouseY, partialTick);
        WrightsUi.titlePlate(graphics, panelX, panelY, panelW, this.title);
        rebuild(false);
        int rows = Math.max(1, (listH - 4) / CELL);
        int maxScroll = Math.max(0, (shown.size() + COLS - 1) / COLS - rows);
        scroll = Mth.clamp(scroll, 0, maxScroll);
        Choice hovered = null;
        WrightsUi.inset(graphics, listX - 4, listY - 4, COLS * CELL + 8, rows * CELL + 8);
        WrightsUi.scrollBar(graphics, listX + COLS * CELL + 7, listY - 4, rows * CELL + 8, scroll, rows + maxScroll, rows);
        if (shown.isEmpty()) {
            graphics.drawCenteredString(this.font, Component.translatable("screen.wrights.picker_empty"), panelX + panelW / 2, listY + 8, HoloStyle.MUTED);
            if (tab == Tab.RECENT || tab == Tab.INVENTORY) {
                graphics.drawCenteredString(this.font, Component.translatable("screen.wrights.picker_empty_try_all"), panelX + panelW / 2, listY + 22, HoloStyle.MUTED);
            }
        } else {
            int start = scroll * COLS;
            for (int i = 0; i < rows * COLS && start + i < shown.size(); i++) {
                int column = i % COLS;
                int row = i / COLS;
                int x = listX + column * CELL;
                int y = listY + row * CELL;
                Choice choice = shown.get(start + i);
                boolean inTray = indexInSelected(choice) >= 0;
                boolean over = mouseX >= x && mouseX < x + CELL && mouseY >= y && mouseY < y + CELL;
                // Light enough that black blocks are seen.
                graphics.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, inTray ? HoloStyle.ITEM_ON_BOTTOM : HoloStyle.ITEM_BOTTOM);
                if (over) {
                    WrightsUi.border(graphics, x, y, CELL, CELL, HoloStyle.CYAN);
                    hovered = choice;
                }
                drawChoice(graphics, choice, x, y);
            }
        }
        if (multi) {
            hovered = renderTray(graphics, mouseX, mouseY, hovered);
        }
        if (lookChoice != null) {
            boolean overLook = overLook(mouseX, mouseY);
            WrightsUi.slot(graphics, lookX, lookY, overLook ? HoloStyle.CYAN : HoloStyle.EDGE);
            drawChoice(graphics, lookChoice, lookX, lookY);
            if (overLook && dragIndex < 0) {
                tip(Component.translatable("screen.wrights.picker_look", lookChoice.name()));
                hovered = null;
            }
        }
        if (hovered != null && dragIndex < 0) {
            if (hovered.fluid() != null) {
                tip(hovered.name());
            } else if (!hovered.icon().isEmpty()) {
                tip(hovered.icon());
            }
        }
        if (dragIndex >= 0 && dragIndex < selected.size()) {
            Choice dragging = selected.get(dragIndex);
            drawChoice(graphics, dragging, (int) mouseX - CELL / 2, (int) mouseY - CELL / 2);
        }
    }

    private Choice renderTray(GuiGraphics graphics, int mouseX, int mouseY, Choice hovered) {
        graphics.drawString(this.font, Component.translatable("screen.wrights.picker_selected"), trayX, trayY, HoloStyle.MUTED, false);
        Component hint = Component.translatable("screen.wrights.picker_selected_hint");
        int hintRoom = COLS * CELL - this.font.width(Component.translatable("screen.wrights.picker_selected")) - 8;
        WrightsUi.textRight(graphics, this.font, hint, trayX + COLS * CELL, trayY, hintRoom, HoloStyle.MUTED);
        int gridY = trayY + 12;
        int slots = traySlots();
        for (int i = 0; i < slots; i++) {
            int column = i % COLS;
            int row = i / COLS;
            int x = trayX + column * CELL;
            int y = gridY + row * CELL;
            boolean drop = dragIndex >= 0 && dragHover == i;
            boolean over = mouseX >= x && mouseX < x + CELL && mouseY >= y && mouseY < y + CELL;
            WrightsUi.slot(graphics, x, y, drop ? HoloStyle.CYAN : over ? HoloStyle.EDGE : HoloStyle.INNER_EDGE);
            if (i < selected.size() && i != dragIndex) {
                Choice choice = selected.get(i);
                drawChoice(graphics, choice, x, y);
                if (over && dragIndex < 0) {
                    hovered = choice;
                }
            }
        }
        return hovered;
    }

    private static void drawChoice(GuiGraphics graphics, Choice choice, int x, int y) {
        if (choice.fluid() != null) {
            FluidIcons.draw(graphics, choice.fluid(), x + 1, y + 1, 16);
        } else if (!choice.icon().isEmpty()) {
            graphics.renderItem(choice.icon(), x + 1, y + 1);
        }
    }

    @Override
    protected boolean mouseClickedScaled(double mouseX, double mouseY, int button) {
        if (multi && button == 1) {
            int trayIndex = trayIndexAt(mouseX, mouseY);
            if (trayIndex >= 0 && trayIndex < selected.size()) {
                selected.remove(trayIndex);
                markAdd();
                return true;
            }
        }
        if (button == 0 && lookChoice != null && overLook(mouseX, mouseY)) {
            choose(lookChoice);
            return true;
        }
        if (button == 0) {
            if (multi) {
                int trayIndex = trayIndexAt(mouseX, mouseY);
                if (trayIndex >= 0 && trayIndex < selected.size()) {
                    dragIndex = trayIndex;
                    dragHover = trayIndex;
                    return true;
                }
            }
            // Floor, not a cast: a cast rounds a click just above the list (on a tab) into row 0 and picks a block.
            if (!shown.isEmpty() && mouseX >= listX && mouseY >= listY) {
                int column = (int) Math.floor((mouseX - listX) / CELL);
                int row = (int) Math.floor((mouseY - listY) / CELL);
                int rows = Math.max(1, (listH - 4) / CELL);
                if (column >= 0 && column < COLS && row >= 0 && row < rows) {
                    int index = (scroll + row) * COLS + column;
                    if (index >= 0 && index < shown.size()) {
                        choose(shown.get(index));
                        return true;
                    }
                }
            }
        }
        return super.mouseClickedScaled(mouseX, mouseY, button);
    }

    @Override
    protected boolean mouseDraggedScaled(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (multi && button == 0 && dragIndex >= 0) {
            int hover = trayIndexAt(mouseX, mouseY);
            dragHover = hover >= 0 ? Math.min(hover, Math.max(0, selected.size() - 1)) : -1;
            return true;
        }
        return super.mouseDraggedScaled(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    protected boolean mouseReleasedScaled(double mouseX, double mouseY, int button) {
        if (multi && button == 0 && dragIndex >= 0) {
            int from = dragIndex;
            int to = dragHover;
            dragIndex = -1;
            dragHover = -1;
            if (to >= 0 && to < selected.size() && to != from) {
                Choice moved = selected.remove(from);
                selected.add(to, moved);
            }
            return true;
        }
        return super.mouseReleasedScaled(mouseX, mouseY, button);
    }

    private int trayIndexAt(double mouseX, double mouseY) {
        int gridY = trayY + 12;
        if (mouseX < trayX || mouseY < gridY) {
            return -1;
        }
        int column = (int) Math.floor((mouseX - trayX) / CELL);
        int row = (int) Math.floor((mouseY - gridY) / CELL);
        int rows = trayRows();
        if (column < 0 || column >= COLS || row < 0 || row >= rows) {
            return -1;
        }
        return row * COLS + column;
    }

    @Override
    protected boolean mouseScrolledScaled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int rows = Math.max(1, (listH - 4) / CELL);
        int maxScroll = Math.max(0, (shown.size() + COLS - 1) / COLS - rows);
        scroll = Mth.clamp(scroll + (scrollY > 0 ? -1 : 1), 0, maxScroll);
        return true;
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void setTab(Tab next) {
        tab = next;
        // Picking a tab by hand keeps it, even after the search is cleared.
        tabBeforeSearch = null;
        markTabs();
        rebuild(true);
    }

    /**
     * Typing searches every block: Recent or Inventory may not hold the one you want, and an empty list
     * looks like the search is broken. Clearing the search goes back to the tab you were on.
     */
    private void followSearch(String value) {
        boolean typing = !value.trim().isEmpty();
        if (typing && tab != Tab.ALL && tabBeforeSearch == null) {
            tabBeforeSearch = tab;
            tab = Tab.ALL;
            markTabs();
        } else if (!typing && tabBeforeSearch != null) {
            tab = tabBeforeSearch;
            tabBeforeSearch = null;
            markTabs();
        }
    }

    private boolean overLook(double mouseX, double mouseY) {
        return mouseX >= lookX && mouseX < lookX + CELL && mouseY >= lookY && mouseY < lookY + CELL;
    }

    /** The block under the crosshair, at build range, if this picker can take it. */
    private Choice lookedAt() {
        if (this.minecraft == null || this.minecraft.level == null) {
            return null;
        }
        net.minecraft.world.phys.BlockHitResult hit = WrightsClientState.lookHit();
        if (hit == null) {
            return null;
        }
        BlockState state = this.minecraft.level.getBlockState(hit.getBlockPos());
        if (!(state.getBlock().asItem() instanceof BlockItem blockItem) || !allowsPick(blockItem.getBlock().defaultBlockState())) {
            return null;
        }
        return Choice.ofBlock(blockItem);
    }

    private void markTabs() {
        recentButton.setPicked(tab == Tab.RECENT);
        inventoryButton.setPicked(tab == Tab.INVENTORY);
        allButton.setPicked(tab == Tab.ALL);
    }

    private void rebuild(boolean resetScroll) {
        String query = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        if (query.equals(builtQuery) && tab == builtTab && builtNews == PickOrder.news()) {
            return;
        }
        builtQuery = query;
        builtTab = tab;
        builtNews = PickOrder.news();
        if (resetScroll) {
            scroll = 0;
        }
        shown.clear();
        shown.addAll(ordered(tab, query));
        // Each tab says how many blocks it holds for the current search.
        tabLabel(recentButton, "screen.wrights.picker_recent", tab == Tab.RECENT ? shown.size() : filtered(Tab.RECENT, query).size());
        tabLabel(inventoryButton, "screen.wrights.picker_inventory", tab == Tab.INVENTORY ? shown.size() : filtered(Tab.INVENTORY, query).size());
        tabLabel(allButton, "screen.wrights.picker_all", tab == Tab.ALL ? shown.size() : filtered(Tab.ALL, query).size());
    }

    /** What the tab shows. Recent is the player's own order and stays; the others are in the order of {@link PickOrder}. */
    private List<Choice> ordered(Tab from, String query) {
        List<Choice> choices = filtered(from, query);
        if (from == Tab.RECENT) {
            return choices;
        }
        var owned = PickOrder.owned();
        return PickOrder.sorted(choices, query, choice -> choice.name().getString(), choice -> owned.getOrDefault(BuiltInRegistries.ITEM.getKey(choice.item()), 0L));
    }

    private static void tabLabel(WrightsButton button, String key, int count) {
        if (button != null) {
            button.setMessage(Component.translatable("screen.wrights.picker_tab_count", Component.translatable(key), count));
        }
    }

    private List<Choice> filtered(Tab from, String query) {
        List<Choice> out = new ArrayList<>();
        for (Choice choice : source(from)) {
            if (blocksOnly && choice.fluid() != null) {
                continue;
            }
            if (blocksOnly && !BlockFilters.canShapeMaterial(Block.stateById(choice.stateId()))) {
                continue;
            }
            if (!query.isEmpty() && !choice.name().getString().toLowerCase(Locale.ROOT).contains(query)) {
                continue;
            }
            out.add(choice);
        }
        return out;
    }

    private List<Choice> source(Tab from) {
        List<Choice> choices = new ArrayList<>();
        if (from == Tab.RECENT) {
            for (RecentBlocks.Pick recent : RecentBlocks.picks()) {
                if (!blocksOnly && recent.fluid() != null) {
                    addFluid(choices, recent.fluid());
                } else if (recent.item() instanceof BlockItem blockItem && allowsPick(blockItem.getBlock().defaultBlockState())) {
                    choices.add(Choice.ofBlock(blockItem));
                }
            }
            return choices;
        }
        if (from == Tab.INVENTORY) {
            Set<Item> seen = new HashSet<>();
            Set<Block> seenFluids = new HashSet<>();
            if (this.minecraft != null && this.minecraft.player != null) {
                var inventory = this.minecraft.player.getInventory();
                for (int i = 0; i < inventory.getContainerSize(); i++) {
                    ItemStack stack = inventory.getItem(i);
                    Block fluid = blocksOnly ? null : fluidForBucket(stack.getItem());
                    if (fluid != null && seenFluids.add(fluid)) {
                        addFluid(choices, fluid);
                    } else if (stack.getItem() instanceof BlockItem blockItem
                            && allowsPick(blockItem.getBlock().defaultBlockState())
                            && seen.add(stack.getItem())) {
                        choices.add(Choice.ofBlock(blockItem));
                    }
                }
            }
            return choices;
        }
        if (!blocksOnly) {
            for (Block block : sourceFluids()) {
                addFluid(choices, block);
            }
        }
        for (Item item : allBlocks()) {
            if (item instanceof BlockItem blockItem && allowsPick(blockItem.getBlock().defaultBlockState())) {
                choices.add(Choice.ofBlock(blockItem));
            }
        }
        return choices;
    }

    private static void addFluid(List<Choice> choices, Block block) {
        BlockState state = block.defaultBlockState();
        if (BlockFilters.isSourceFluid(state)) {
            choices.add(Choice.ofFluid(state));
        }
    }

    private static Block fluidForBucket(Item item) {
        for (Block block : sourceFluids()) {
            if (block.defaultBlockState().getFluidState().getType().getBucket() == item) {
                return block;
            }
        }
        return null;
    }

    private static List<Item> allBlocks() {
        if (allBlocks != null) {
            return allBlocks;
        }
        allBlocks = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item instanceof BlockItem blockItem && BlockFilters.canStore(blockItem.getBlock().defaultBlockState())) {
                allBlocks.add(item);
            }
        }
        return allBlocks;
    }

    private static List<Block> sourceFluids() {
        if (sourceFluids != null) {
            return sourceFluids;
        }
        sourceFluids = new ArrayList<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            if (BlockFilters.isSourceFluid(block.defaultBlockState())) {
                sourceFluids.add(block);
            }
        }
        return sourceFluids;
    }

    private void choose(Choice choice) {
        BlockState state = Block.stateById(choice.stateId());
        if (blocksOnly && !BlockFilters.canShapeMaterial(state)) {
            return;
        }
        if (multi) {
            int existing = indexInSelected(choice);
            if (existing >= 0) {
                selected.remove(existing);
            } else if (selected.size() < TRAY_MAX_ROWS * COLS) {
                selected.add(choice);
                remember(choice);
            }
            markAdd();
            return;
        }
        remember(choice);
        if (pick != null) {
            pick.accept(state);
            this.minecraft.setScreen(parent);
            return;
        }
        if (id == null) {
            this.minecraft.setScreen(parent);
            return;
        }
        PacketDistributor.sendToServer(new BlueprintPayloads.EditCell(id, cellX, cellY, cellZ, choice.stateId(), false));
        this.minecraft.setScreen(parent);
    }

    private void remember(Choice choice) {
        BlockState state = Block.stateById(choice.stateId());
        if (BlockFilters.isSourceFluid(state)) {
            if (!blocksOnly) {
                RecentBlocks.rememberFluid(state.getBlock());
            }
        } else if (state.getBlock().asItem() instanceof BlockItem blockItem) {
            RecentBlocks.remember(blockItem);
        }
    }

    private int indexInSelected(Choice choice) {
        for (int i = 0; i < selected.size(); i++) {
            if (selected.get(i).stateId() == choice.stateId()) {
                return i;
            }
        }
        return -1;
    }

    private void confirmSelected() {
        if (pickMany == null || selected.isEmpty()) {
            return;
        }
        List<BlockState> states = new ArrayList<>(selected.size());
        for (Choice choice : selected) {
            BlockState state = Block.stateById(choice.stateId());
            if (!BlockFilters.canShapeMaterial(state)) {
                continue;
            }
            remember(choice);
            states.add(state);
        }
        if (states.isEmpty()) {
            return;
        }
        pickMany.accept(states);
        this.minecraft.setScreen(parent);
    }

    /** JEI / external drop into the shape materials tray — full cube blocks only. */
    public boolean acceptMaterial(BlockState state) {
        if (!multi || !blocksOnly || !BlockFilters.canShapeMaterial(state)) {
            return false;
        }
        Item item = state.getBlock().asItem();
        if (!(item instanceof BlockItem blockItem)) {
            return false;
        }
        Choice choice = Choice.ofBlock(blockItem);
        int existing = indexInSelected(choice);
        if (existing >= 0) {
            return true;
        }
        if (selected.size() >= TRAY_MAX_ROWS * COLS) {
            return false;
        }
        selected.add(choice);
        remember(choice);
        markAdd();
        return true;
    }

    /** True while this screen is the shape materials multi-picker. */
    public boolean acceptsMaterials() {
        return multi && blocksOnly;
    }

    @Override
    public int jeiLeft() {
        return panelX;
    }

    @Override
    public int jeiTop() {
        return panelY;
    }

    @Override
    public int jeiWidth() {
        return panelW;
    }

    @Override
    public int jeiHeight() {
        return panelH;
    }

    @Override
    public int jeiScreenWidth() {
        return windowWidth();
    }

    @Override
    public int jeiScreenHeight() {
        return windowHeight();
    }

    private record Choice(ItemStack icon, BlockState fluid, int stateId) {
        private static Choice ofBlock(BlockItem item) {
            return new Choice(item.getDefaultInstance(), null, Block.getId(item.getBlock().defaultBlockState()));
        }

        private static Choice ofFluid(BlockState state) {
            return new Choice(ItemStack.EMPTY, state, Block.getId(state));
        }

        /** What the player has of it: the block, or the bucket of a fluid. */
        private Item item() {
            return fluid != null ? fluid.getFluidState().getType().getBucket() : icon.getItem();
        }

        private Component name() {
            return fluid != null ? fluid.getBlock().getName() : icon.getHoverName();
        }
    }
}
