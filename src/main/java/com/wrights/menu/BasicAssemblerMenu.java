package com.wrights.menu;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

import com.wrights.block.BasicAssemblerBlockEntity;
import com.wrights.block.BenchMaking;
import com.wrights.block.ModBlocks;
import com.wrights.recipe.AssemblerRecipe;
import com.wrights.platform.KeptItems;

/**
 * The Basic Assembler screen, of two pages: a wright, its new parts, the finished wright and the old parts; and the parts and
 * materials it can make, with a box for each ingredient of the chosen one.
 */
public class BasicAssemblerMenu extends AbstractContainerMenu {
    public static final int WIDTH = 196;
    public static final int HEIGHT = 226;
    public static final int WRIGHT_X = 14;
    public static final int PARTS_X = 52;
    public static final int PART_STEP = 25;
    public static final int RESULT_X = 166;
    public static final int TOP_Y = 34;
    public static final int RETURNED_Y = 68;
    public static final int INV_X = 18;
    public static final int INV_Y = 144;
    public static final int HOTBAR_Y = 202;

    public static final int START = 0;
    public static final int STOP = 1;
    /** Which page is up; a Shift-click goes to its slots. */
    public static final int BUILD_PAGE = 2;
    public static final int MAKE_PAGE = 3;
    public static final int MAKE = 4;
    public static final int TAKE = 5;
    /** With the number of a recipe added. */
    private static final int CHOOSE = 16;

    /** The boxes for ingredients: rows of up to {@link #BOX_ROW}, on a line with their middle here. */
    public static final int BOX_MIDDLE = 148;
    public static final int BOX_Y = 61;
    public static final int BOX_STEP = 19;
    public static final int BOX_ROW_H = 26;
    public static final int BOX_ROW = 4;

    private static final int DATA_CHOSEN = 0;
    private static final int DATA_MAKING = 1;
    private static final int DATA_FINISHED = 2;

    private static final int INV_START = BasicAssemblerBlockEntity.SLOTS;
    private static final int HOTBAR_START = INV_START + 27;
    private static final int END = HOTBAR_START + 9;
    /** From here on the boxes, see {@link Box}. */
    private static final int BOXES = END;

    private final ItemStackHandler items;
    private final IItemHandlerModifiable boxes;
    private final ContainerData data;
    private final ContainerData makes;
    private final ContainerLevelAccess access;
    private final Level level;
    /** The recipes when the screen was opened: the numbers that are sent count from these. */
    private final List<AssemblerRecipe> recipes;
    private boolean makePage;
    @Nullable
    private final BasicAssemblerBlockEntity bench;

    /** Client side: the bench is known only by what the server sends. */
    public BasicAssemblerMenu(int id, Inventory inventory) {
        this(id, inventory, new BasicAssemblerBlockEntity.Items(), new SimpleContainerData(BasicAssemblerBlockEntity.DATA_COUNT),
                ContainerLevelAccess.NULL, null);
    }

    /** Server side. */
    public BasicAssemblerMenu(int id, Inventory inventory, BasicAssemblerBlockEntity bench) {
        this(id, inventory, bench.items(), bench.data(), ContainerLevelAccess.create(bench.getLevel(), bench.getBlockPos()), bench);
    }

    private BasicAssemblerMenu(int id, Inventory inventory, ItemStackHandler items, ContainerData data, ContainerLevelAccess access,
            @Nullable BasicAssemblerBlockEntity bench) {
        super(ModMenus.BASIC_ASSEMBLER.get(), id);
        this.items = items;
        this.data = data;
        this.access = access;
        this.bench = bench;
        this.level = inventory.player.level();
        this.recipes = AssemblerRecipe.basic(level);
        this.makes = bench == null ? new SimpleContainerData(DATA_FINISHED + recipes.size()) : makes(bench.make());
        this.boxes = bench != null ? bench.make().boxes() : new KeptItems(AssemblerRecipe.MOST) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return BenchMaking.belongs(chosen(), slot, stack);
            }
        };
        addSlot(new Building(items, BasicAssemblerBlockEntity.WRIGHT, WRIGHT_X, TOP_Y));
        for (int i = BasicAssemblerBlockEntity.PARTS; i < BasicAssemblerBlockEntity.RESULT; i++) {
            addSlot(new Building(items, i, PARTS_X + (i - BasicAssemblerBlockEntity.PARTS) * PART_STEP, TOP_Y));
        }
        addSlot(new Building(items, BasicAssemblerBlockEntity.RESULT, RESULT_X, TOP_Y));
        for (int i = BasicAssemblerBlockEntity.RETURNED; i < BasicAssemblerBlockEntity.SLOTS; i++) {
            addSlot(new Building(items, i, PARTS_X + (i - BasicAssemblerBlockEntity.RETURNED) * PART_STEP, RETURNED_Y));
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + (row + 1) * 9, INV_X + col * 18, INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, INV_X + col * 18, HOTBAR_Y));
        }
        for (int count = 1; count <= AssemblerRecipe.MOST; count++) {
            for (int i = 0; i < count; i++) {
                addSlot(new Box(count, i));
            }
        }
        addDataSlots(data);
        addDataSlots(makes);
    }

    /** A slot of the first page. */
    private final class Building extends SlotItemHandler {
        private Building(IItemHandler items, int index, int x, int y) {
            super(items, index, x, y);
        }

        @Override
        public boolean isActive() {
            return !makePage;
        }
    }

    /**
     * The box of one ingredient. Slots cannot move, so there is a set of them for each number of ingredients, all of the same
     * boxes, and the set that fits the chosen recipe is on screen.
     */
    public final class Box extends SlotItemHandler {
        private final int count;

        private Box(int count, int box) {
            super(boxes, box, boxX(count, box), boxY(box));
            this.count = count;
        }

        @Override
        public boolean isActive() {
            AssemblerRecipe recipe = chosen();
            return makePage && recipe != null && recipe.takes().size() == count;
        }

        // A click on a box that is not there does nothing.

        @Override
        public boolean mayPlace(ItemStack stack) {
            return isActive() && super.mayPlace(stack);
        }

        @Override
        public boolean mayPickup(Player player) {
            return isActive() && super.mayPickup(player);
        }
    }

    public static int boxX(int count, int box) {
        int row = Math.min(BOX_ROW, count - box / BOX_ROW * BOX_ROW);
        return BOX_MIDDLE - (row * BOX_STEP - (BOX_STEP - 16)) / 2 + box % BOX_ROW * BOX_STEP;
    }

    public static int boxY(int box) {
        return BOX_Y + box / BOX_ROW * BOX_ROW_H;
    }

    private ContainerData makes(BenchMaking make) {
        return new ContainerData() {
            @Override
            public int get(int index) {
                if (index == DATA_CHOSEN) {
                    return recipes.indexOf(make.chosen());
                }
                return index == DATA_MAKING ? make.making() == null ? 0 : 1 : make.finished(recipes.get(index - DATA_FINISHED).makes().getItem());
            }

            @Override
            public void set(int index, int value) {
            }

            @Override
            public int getCount() {
                return DATA_FINISHED + recipes.size();
            }
        };
    }

    /** What it can make, in the order the screen's numbers count. */
    public List<AssemblerRecipe> recipes() {
        return recipes;
    }

    @Nullable
    public AssemblerRecipe chosen() {
        int index = makes.get(DATA_CHOSEN);
        return index >= 0 && index < recipes.size() ? recipes.get(index) : null;
    }

    /** Whether it works on a part or material. */
    public boolean making() {
        return makes.get(DATA_MAKING) != 0;
    }

    /** How many finished things of that recipe wait to be taken. */
    public int finished(int recipe) {
        return makes.get(DATA_FINISHED + recipe);
    }

    /** How many of an ingredient of the chosen recipe lie in its box. */
    public int inBox(int box) {
        return boxes.getStackInSlot(box).getCount();
    }

    /** The finished things of the chosen recipe have no room. */
    public boolean makeWaits() {
        return data.get(BasicAssemblerBlockEntity.DATA_WAITING) == BasicAssemblerBlockEntity.ROOM_MADE;
    }

    public boolean makePage() {
        return makePage;
    }

    public void showMake(boolean shown) {
        makePage = shown;
    }

    public static int choose(int recipe) {
        return CHOOSE + recipe;
    }

    /** The recipes may just have changed on one side only. */
    @Override
    public void setData(int id, int value) {
        if (id < BasicAssemblerBlockEntity.DATA_COUNT + makes.getCount()) {
            super.setData(id, value);
        }
    }

    public ItemStackHandler items() {
        return items;
    }

    /** The tier being built, 0 at rest. */
    public int working() {
        return data.get(BasicAssemblerBlockEntity.DATA_TARGET);
    }

    public float progress() {
        return Math.clamp(data.get(BasicAssemblerBlockEntity.DATA_PROGRESS) / 1000F, 0F, 1F);
    }

    /** Wrights the run has finished. */
    public int made() {
        return data.get(BasicAssemblerBlockEntity.DATA_MADE);
    }

    /** The line for what a waiting run needs emptied, or null. */
    @Nullable
    public String waiting() {
        return BasicAssemblerBlockEntity.roomKey(data.get(BasicAssemblerBlockEntity.DATA_WAITING));
    }

    public int secondsLeft() {
        return data.get(BasicAssemblerBlockEntity.DATA_SECONDS);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (bench == null) {
            return false;
        }
        if (id == BUILD_PAGE || id == MAKE_PAGE) {
            showMake(id == MAKE_PAGE);
            return true;
        }
        if (player.isSpectator()) {
            return false;
        }
        if (id >= CHOOSE) {
            return id - CHOOSE < recipes.size() && bench.make().choose(recipes.get(id - CHOOSE));
        }
        if (id == START) {
            return bench.start(player);
        }
        if (id == MAKE) {
            return bench.make(player);
        }
        if (id == TAKE) {
            return bench.make().take(player);
        }
        if (id == STOP && bench.running()) {
            bench.stop();
            return true;
        }
        return false;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, ModBlocks.BASIC_ASSEMBLER.get()) && (bench == null || AssemblerRecipe.same(recipes, AssemblerRecipe.basic(level)));
    }

    /** A Spectator looks, but moves nothing. */
    @Override
    public void clicked(int slot, int button, ClickType click, Player player) {
        if (!player.isSpectator()) {
            super.clicked(slot, button, click, player);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (player.isSpectator() || index < 0 || index >= slots.size() || !slots.get(index).hasItem()) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(index);
        ItemStack before = slot.getItem().copy();
        // Moved as a copy, so the bench's slots are always changed through their handler.
        ItemStack left = before.copy();
        if (index < INV_START || index >= BOXES) {
            moveItemStackTo(left, INV_START, END, true);
        } else {
            for (int i = 0; i < (makePage ? boxes.getSlots() : BasicAssemblerBlockEntity.RESULT) && !left.isEmpty(); i++) {
                left = (makePage ? boxes : items).insertItem(i, left, false);
            }
            if (left.getCount() == before.getCount()) {
                boolean hotbar = index >= HOTBAR_START;
                moveItemStackTo(left, hotbar ? INV_START : HOTBAR_START, hotbar ? HOTBAR_START : END, false);
            }
        }
        if (left.getCount() == before.getCount()) {
            return ItemStack.EMPTY;
        }
        slot.setByPlayer(left);
        slot.onTake(player, left);
        // The rest stays: nothing more to do for this click.
        return ItemStack.EMPTY;
    }
}
