package com.wrights.menu;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.AdvancedAssemblerBlockEntity.Kept;
import com.wrights.block.AdvancedAssemblerBlockEntity.Network;
import com.wrights.block.AdvancedAssemblerBlockEntity.Supplies;
import com.wrights.block.AdvancedAssemblerBlockEntity.Why;
import com.wrights.block.ModBlocks;
import com.wrights.drone.AssemblyQueue;
import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.recipe.AssemblerRecipe;
import com.wrights.research.ResearchNode;
import com.wrights.storage.DigitalAccess;
import com.wrights.storage.DigitalLink;

/**
 * The Advanced Assembler's screen: its stock of parts, the wrights to upgrade and the finished ones. The queue and the
 * job the client reads from the block itself. Slots are placed from the corner of the screen's middle column.
 */
public class AdvancedAssemblerMenu extends AbstractContainerMenu {
    /** The middle column. */
    public static final int WIDTH = 196;
    public static final int HEIGHT = 250;
    public static final int STOCK_X = 5;
    public static final int STOCK_Y = 45;
    public static final int STOCK_ROW = 19;
    /** Between the two part types in a row. */
    public static final int STOCK_GAP = 6;
    /** The materials for components, in two rows. When there are more, they are on several pages. */
    public static final int SUPPLY_X = 17;
    public static final int SUPPLY_Y = 94;
    public static final int SUPPLY_PAGE = 18;
    /** The wright to upgrade and the finished ones, on the first page. */
    public static final int WRIGHT_X = 56;
    public static final int WRIGHT_Y = 46;
    public static final int DONE_X = 105;
    /** What else is finished, with the parts and materials. */
    public static final int OUT_X = 98;
    public static final int OUT_Y = 131;
    public static final int INV_X = 17;
    public static final int INV_Y = 152;
    public static final int HOTBAR_Y = 210;
    /** The part types of the stock in reading order: rotors and kits, cores and heads. */
    private static final PartSlot[] ORDER = {PartSlot.ROTOR, PartSlot.CHASSIS, PartSlot.CORE, PartSlot.FABRICATOR};

    /** Button ids. First {@link #order} for each tier and count, then the job, the queue and the wrights that wait for their port. */
    private static final int CANCEL_JOB = WrightTier.APEX * AssemblyQueue.MAX;
    private static final int CANCEL = CANCEL_JOB + 1;
    private static final int RESEARCH = CANCEL + AssemblyQueue.MAX;
    private static final int TAKE = RESEARCH + 1;
    private static final int COMPONENT = TAKE + AssemblyQueue.MAX;

    /** Far above the others, which grow with the number of recipes. */
    private static final int KEEP = 1 << 20;
    /** Batches that a click with Shift is for. */
    public static final int KEEP_MANY = 5;

    /** Numbers are sent as 16 bits with a sign. */
    private static final int BITS = 15;
    private static final int DATA_LOCKED = 0;
    private static final int DATA_ENERGY = DATA_LOCKED + WrightTier.APEX;
    private static final int DATA_PERCENT = DATA_ENERGY + 3;
    private static final int DATA_NETWORK = DATA_PERCENT + 1;
    private static final int DATA_ONLINE = DATA_NETWORK + 1;
    private static final int DATA_HELD = DATA_ONLINE + 1;
    private static final int DATA_CRAFTABLE = DATA_HELD + AdvancedAssemblerBlockEntity.FETCHED;
    private static final int DATA_MINE = DATA_CRAFTABLE + (AdvancedAssemblerBlockEntity.FETCHED + BITS - 1) / BITS;
    private static final int DATA_COMPONENT = DATA_MINE + 1;
    /** Of each recipe, after what research they need: the number, how many are here, why there are not more and what is missing. */
    private static final int KEPT_DATA = 4;
    private static final int LOOK_TICKS = 20;
    private static final int KEPT_TICKS = 5;
    private static final int LAB_REACH = 9;

    private static final int WRIGHTS = AdvancedAssemblerBlockEntity.FETCHED;
    private static final int INV_START = WRIGHTS + AdvancedAssemblerBlockEntity.WRIGHT_SLOTS;
    private static final int HOTBAR_START = INV_START + 27;
    private static final int END = HOTBAR_START + 9;

    private final ItemStackHandler stock;
    private final Supplies supplies;
    private final ItemStackHandler wrights;
    private final Level level;
    private final ContainerData data;
    private final ContainerLevelAccess access;
    private final BlockPos pos;
    @Nullable
    private final AdvancedAssemblerBlockEntity assembler;
    private Network network = Network.NONE;
    private int looked;
    /** The recipes when the screen was opened: the numbers that are sent count from these. */
    private final List<AssemblerRecipe> recipes;
    /** Of each recipe what is kept in stock, on the server. */
    private List<Kept> kept = List.of();
    /** Which slots are on screen: the parts and materials with the player's own, only the wrights, or none. */
    public enum Shown {
        PARTS, WRIGHTS, NONE
    }

    /** Client side: which slots are on screen, and which page of the materials. */
    private Shown shown = Shown.PARTS;
    private int supplyPage;

    /** Client side. */
    public AdvancedAssemblerMenu(int id, Inventory inventory, BlockPos pos) {
        this(id, inventory, new AdvancedAssemblerBlockEntity.Stock(), new Supplies(() -> inventory.player.level()), new AdvancedAssemblerBlockEntity.Wrights(), pos, ContainerLevelAccess.NULL, null);
    }

    /** Server side. */
    public AdvancedAssemblerMenu(int id, Inventory inventory, AdvancedAssemblerBlockEntity assembler) {
        this(id, inventory, assembler.stock(), assembler.supplies(), assembler.wrights(), assembler.getBlockPos(),
                ContainerLevelAccess.create(assembler.getLevel(), assembler.getBlockPos()), assembler);
    }

    private AdvancedAssemblerMenu(int id, Inventory inventory, ItemStackHandler stock, Supplies supplies, ItemStackHandler wrights, BlockPos pos, ContainerLevelAccess access,
            @Nullable AdvancedAssemblerBlockEntity assembler) {
        super(ModMenus.ADVANCED_ASSEMBLER.get(), id);
        this.stock = stock;
        this.supplies = supplies;
        this.wrights = wrights;
        this.level = inventory.player.level();
        this.pos = pos;
        this.access = access;
        this.assembler = assembler;
        this.recipes = AssemblerRecipe.all(level);
        this.data = assembler == null ? new SimpleContainerData(DATA_COMPONENT + recipes.size() * (1 + KEPT_DATA)) : serverData(inventory.player);
        if (assembler != null) {
            network = assembler.look();
            kept = assembler.kept(recipes);
        }
        for (int i = 0; i < AdvancedAssemblerBlockEntity.STOCK; i++) {
            addSlot(new Paged(stock, i, stockX(i), stockY(i)));
        }
        for (int i = 0; i < AdvancedAssemblerBlockEntity.SUPPLIES; i++) {
            int slot = i;
            addSlot(new Paged(supplies, i, SUPPLY_X + i % 9 * 18, SUPPLY_Y + i % SUPPLY_PAGE / 9 * 18) {
                @Override
                public boolean isActive() {
                    return super.isActive() && slot / SUPPLY_PAGE == supplyPage && (hasItem() || supplies.belongs(slot) != null);
                }
            });
        }
        for (int i = 0; i < AdvancedAssemblerBlockEntity.WRIGHT_SLOTS; i++) {
            boolean wright = i < AdvancedAssemblerBlockEntity.GOODS;
            addSlot(new Paged(wrights, i, i == 0 ? WRIGHT_X : wright ? DONE_X + (i - AdvancedAssemblerBlockEntity.OUT) * 18 : OUT_X + (i - AdvancedAssemblerBlockEntity.GOODS) * 18,
                    wright ? WRIGHT_Y : OUT_Y) {
                @Override
                public boolean isActive() {
                    return shown == (wright ? Shown.WRIGHTS : Shown.PARTS);
                }
            });
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new PagedPlayer(inventory, col + (row + 1) * 9, INV_X + col * 18, INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new PagedPlayer(inventory, col, INV_X + col * 18, HOTBAR_Y));
        }
        addDataSlots(data);
    }

    private static int place(int slot) {
        PartSlot part = PartSlot.values()[slot / AdvancedAssemblerBlockEntity.TIERS];
        return List.of(ORDER).indexOf(part);
    }

    public static int stockX(int slot) {
        return STOCK_X + place(slot) % 2 * (AdvancedAssemblerBlockEntity.TIERS * 18 + STOCK_GAP) + slot % AdvancedAssemblerBlockEntity.TIERS * 18;
    }

    public static int stockY(int slot) {
        return STOCK_Y + place(slot) / 2 * STOCK_ROW;
    }

    private class Paged extends SlotItemHandler {
        private Paged(ItemStackHandler items, int index, int x, int y) {
            super(items, index, x, y);
        }

        @Override
        public boolean isActive() {
            return shown == Shown.PARTS;
        }
    }

    private final class PagedPlayer extends Slot {
        private PagedPlayer(Inventory inventory, int index, int x, int y) {
            super(inventory, index, x, y);
        }

        @Override
        public boolean isActive() {
            return shown == Shown.PARTS;
        }
    }

    public void show(Shown shown) {
        this.shown = shown;
    }

    public int supplyPages() {
        return Math.max(1, Math.ceilDiv(supplies.used(), SUPPLY_PAGE));
    }

    public int supplyPage() {
        return supplyPage;
    }

    public void showSupplies(int page) {
        supplyPage = Math.clamp(page, 0, supplyPages() - 1);
    }

    /** What it can make, in the order the screen's numbers count. */
    public List<AssemblerRecipe> recipes() {
        return recipes;
    }

    /** The recipes may just have changed on one side only. */
    @Override
    public void setData(int id, int value) {
        if (id < data.getCount()) {
            super.setData(id, value);
        }
    }

    private ContainerData serverData(Player viewer) {
        return new ContainerData() {
            @Override
            public int get(int index) {
                if (index < DATA_ENERGY) {
                    ResearchNode node = assembler.missingResearch(index - DATA_LOCKED + 1, viewer);
                    return node == null ? 0 : node.ordinal() + 1;
                }
                if (index < DATA_PERCENT) {
                    return assembler.energy().getEnergyStored() >> (index - DATA_ENERGY) * BITS & (1 << BITS) - 1;
                }
                if (index == DATA_PERCENT) {
                    return (int) (assembler.energy().getEnergyStored() * 100L / Math.max(1, assembler.energy().getMaxEnergyStored()));
                }
                if (index == DATA_NETWORK) {
                    return network.kind().ordinal();
                }
                if (index == DATA_ONLINE) {
                    return network.online() ? -1 : network.trouble().ordinal();
                }
                if (index < DATA_CRAFTABLE) {
                    return network.held()[index - DATA_HELD];
                }
                if (index == DATA_MINE) {
                    return assembler.mayUse(viewer) ? 1 : 0;
                }
                if (index >= DATA_COMPONENT + recipes.size()) {
                    int at = index - DATA_COMPONENT - recipes.size();
                    Kept each = kept.get(at / KEPT_DATA);
                    return switch (at % KEPT_DATA) {
                        case 0 -> each.number();
                        case 1 -> each.here();
                        case 2 -> each.why().ordinal();
                        default -> each.lacks() == null ? 0 : fetched(each.lacks()) + 1;
                    };
                }
                if (index >= DATA_COMPONENT) {
                    ResearchNode node = assembler.missingResearch(recipes.get(index - DATA_COMPONENT));
                    return node == null ? 0 : node.ordinal() + 1;
                }
                int bits = 0;
                int first = (index - DATA_CRAFTABLE) * BITS;
                for (int i = 0; i < BITS && first + i < network.craftable().length; i++) {
                    bits |= network.craftable()[first + i] ? 1 << i : 0;
                }
                return bits;
            }

            @Override
            public void set(int index, int value) {
            }

            @Override
            public int getCount() {
                return DATA_COMPONENT + recipes.size() * (1 + KEPT_DATA);
            }
        };
    }

    @Override
    public void broadcastChanges() {
        if (assembler != null && ++looked % LOOK_TICKS == 0) {
            network = assembler.look();
        }
        if (assembler != null && looked % KEPT_TICKS == 0) {
            kept = assembler.kept(recipes);
        }
        super.broadcastChanges();
    }

    // ------------------------------------------------------------------ what the screen reads

    public BlockPos pos() {
        return pos;
    }

    public ItemStackHandler stock() {
        return stock;
    }

    public ItemStackHandler wrights() {
        return wrights;
    }

    public Supplies supplies() {
        return supplies;
    }

    /** The project missing before that component can be made, or null. */
    @Nullable
    public ResearchNode missingComponent(int index) {
        return ResearchNode.at(data.get(DATA_COMPONENT + index) - 1);
    }

    /** What is kept in stock of what that recipe makes. */
    public Kept kept(int index) {
        int at = DATA_COMPONENT + recipes.size() + index * KEPT_DATA;
        Why[] all = Why.values();
        List<Item> items = AdvancedAssemblerBlockEntity.fetched(level);
        int lacks = data.get(at + 3) - 1;
        return new Kept(data.get(at), data.get(at + 1), all[Math.clamp(data.get(at + 2), 0, all.length - 1)], lacks < 0 || lacks >= items.size() ? null : items.get(lacks));
    }

    /** The project missing before that tier can be made from the wright it would start from, or null. */
    @Nullable
    public ResearchNode missingResearch(int tier) {
        return ResearchNode.at(data.get(DATA_LOCKED + tier - 1) - 1);
    }

    public int energy() {
        return data.get(DATA_ENERGY) | data.get(DATA_ENERGY + 1) << BITS | data.get(DATA_ENERGY + 2) << 2 * BITS;
    }

    public int energyPercent() {
        return data.get(DATA_PERCENT);
    }

    /** Whether the player may give it orders. Only its owner may: what it lacks comes from their storage. */
    public boolean mine() {
        return data.get(DATA_MINE) != 0;
    }

    public DigitalLink.Kind network() {
        return DigitalLink.Kind.values()[Math.clamp(data.get(DATA_NETWORK), 0, DigitalLink.Kind.values().length - 1)];
    }

    public boolean networkOnline() {
        return data.get(DATA_ONLINE) < 0;
    }

    /** What the player has to put right before the linked network works. */
    public DigitalAccess.Trouble networkTrouble() {
        DigitalAccess.Trouble[] all = DigitalAccess.Trouble.values();
        return all[Math.clamp(data.get(DATA_ONLINE), 0, all.length - 1)];
    }

    /** Parts like that in the stock alone: put in by hand or by pipe, or fetched already. */
    public int inStock(PartSlot part, int tier) {
        return stock.getStackInSlot(AdvancedAssemblerBlockEntity.slot(part, tier)).getCount();
    }

    /** Parts like that in the stock and the network together. */
    public int have(PartSlot part, int tier) {
        int slot = AdvancedAssemblerBlockEntity.slot(part, tier);
        return stock.getStackInSlot(slot).getCount() + data.get(DATA_HELD + slot);
    }

    /** Whether the network can make that part. */
    public boolean craftable(PartSlot part, int tier) {
        return craftable(AdvancedAssemblerBlockEntity.slot(part, tier));
    }

    private boolean craftable(int fetched) {
        return fetched >= 0 && (data.get(DATA_CRAFTABLE + fetched / BITS) >> fetched % BITS & 1) != 0;
    }

    private int fetched(Item item) {
        return AdvancedAssemblerBlockEntity.fetched(level).indexOf(item);
    }

    /** How many of a part or material the assembler itself holds. */
    public int inStock(Item item) {
        return AdvancedAssemblerBlockEntity.count(stock, item) + AdvancedAssemblerBlockEntity.count(supplies, item) + AdvancedAssemblerBlockEntity.finished(wrights, item);
    }

    /** With what the network holds. */
    public int have(Item item) {
        int at = fetched(item);
        return inStock(item) + (at < 0 ? 0 : data.get(DATA_HELD + at));
    }

    public boolean craftable(Item item) {
        return craftable(fetched(item));
    }

    // ------------------------------------------------------------------ buttons and clicks

    public static int order(int tier, int count) {
        return (tier - 1) * AssemblyQueue.MAX + count - 1;
    }

    public static int component(int index, int count) {
        return COMPONENT + index * AssemblyQueue.MAX + count - 1;
    }

    /** Keeps more or fewer of a component in stock, one batch at a time or {@link #KEEP_MANY}. */
    public static int keep(int index, boolean more, boolean many) {
        return KEEP + index * 4 + (more ? 1 : 0) + (many ? 2 : 0);
    }

    /** The slot of the menu for one of {@link #wrights}. */
    public static int wrightSlot(int slot) {
        return WRIGHTS + slot;
    }

    public static int cancelJob() {
        return CANCEL_JOB;
    }

    public static int cancel(int index) {
        return CANCEL + index;
    }

    public static int openResearch() {
        return RESEARCH;
    }

    /** A Research Lab the player can reach from where they stand, or null. */
    @Nullable
    public static BlockPos lab(Player player) {
        for (BlockPos at : BlockPos.withinManhattan(player.blockPosition(), LAB_REACH, LAB_REACH, LAB_REACH)) {
            if (player.level().getBlockState(at).getBlock() instanceof com.wrights.block.ResearchLabBlock && player.canInteractWithBlock(at, 4.0)) {
                return at.immutable();
            }
        }
        return null;
    }

    private static boolean openLab(Player player) {
        BlockPos at = lab(player);
        return at != null && player.level().getBlockState(at).useWithoutItem(player.level(), player,
                new net.minecraft.world.phys.BlockHitResult(at.getCenter(), net.minecraft.core.Direction.UP, at, false)).consumesAction();
    }

    public static int take(int index) {
        return TAKE + index;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (assembler == null || id < 0) {
            return false;
        }
        if (id == RESEARCH) {
            return openLab(player);
        }
        if (player.isSpectator() || !assembler.mayUse(player)) {
            return false;
        }
        if (id >= KEEP) {
            int index = (id - KEEP) / 4;
            int batches = ((id - KEEP & 2) != 0 ? KEEP_MANY : 1) * ((id - KEEP & 1) != 0 ? 1 : -1);
            boolean set = index < recipes.size() && assembler.keep(recipes.get(index), batches);
            kept = assembler.kept(recipes);
            return set;
        }
        if (id < CANCEL_JOB) {
            return assembler.order(id / AssemblyQueue.MAX + 1, id % AssemblyQueue.MAX + 1, player) > 0;
        }
        if (id == CANCEL_JOB) {
            return assembler.job() != null && assembler.cancel(assembler.job().id());
        }
        if (id < TAKE) {
            return id - CANCEL < assembler.orders().size() && assembler.cancel(assembler.orders().get(id - CANCEL).id());
        }
        if (id >= COMPONENT) {
            int index = (id - COMPONENT) / AssemblyQueue.MAX;
            return index < recipes.size() && assembler.order(recipes.get(index), (id - COMPONENT) % AssemblyQueue.MAX + 1) > 0;
        }
        return id - TAKE < assembler.homeward().size() && assembler.take(player, assembler.homeward().get(id - TAKE).id());
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, ModBlocks.ADVANCED_ASSEMBLER.get()) && (assembler == null || AssemblerRecipe.same(recipes, AssemblerRecipe.all(level)));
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
        // Moved as a copy, so the assembler's slots are always changed through their handlers.
        ItemStack left = before.copy();
        if (index < INV_START) {
            moveItemStackTo(left, INV_START, END, true);
        } else {
            for (int i = 0; i < AdvancedAssemblerBlockEntity.STOCK && !left.isEmpty(); i++) {
                left = stock.insertItem(i, left, false);
            }
            left = ItemHandlerHelper.insertItem(supplies, left, false);
            left = wrights.insertItem(0, left, false);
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
        return ItemStack.EMPTY;
    }
}
