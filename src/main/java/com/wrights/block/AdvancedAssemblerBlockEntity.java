package com.wrights.block;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;

import com.wrights.WrightsConfig;
import com.wrights.drone.AssemblerPlaces;
import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.AssemblyQueue;
import com.wrights.drone.AssemblyQueue.Order;
import com.wrights.drone.AssemblyTransfers;
import com.wrights.drone.ComponentPlan;
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.item.WrightItem;
import com.wrights.item.WrightPartItem;
import com.wrights.menu.AdvancedAssemblerMenu;
import com.wrights.platform.Ids;
import com.wrights.platform.Nbt;
import com.wrights.platform.Recipes;
import com.wrights.platform.Stacks;
import com.wrights.recipe.AssemblerRecipe;
import com.wrights.recipe.ModRecipes;
import com.wrights.research.Research;
import com.wrights.research.ResearchCrafting;
import com.wrights.research.ResearchNode;
import com.wrights.storage.DigitalAccess;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;
import com.wrights.storage.ItemSource;
import com.wrights.platform.SavedBlockEntity;
import com.wrights.platform.KeptItems;
import com.wrights.platform.Rollback;

/**
 * An Advanced Assembler. It keeps a stock of parts, and works through a queue of wrights to build or upgrade, one at a
 * time. The parts and the energy for a wright are taken when it is begun; until it is done they and the old wright belong
 * to the job, so that at any moment each thing is in one place only.
 */
public class AdvancedAssemblerBlockEntity extends SavedBlockEntity implements MenuProvider {
    /** Ticks a wright takes to come down out of the teleport, and to leave through it. */
    public static final int MOVE_TICKS = 30;
    /** All of a job is this many times as fast when it makes a material. */
    private static final int MATERIAL_SPEED = 2;
    public static final int TIERS = WrightTier.APEX;
    /** One slot of the stock for each part type and tier. */
    public static final int STOCK = PartSlot.values().length * TIERS;
    /** One slot for each material that components are made of, with room for many more recipes. Those without a material are not shown. */
    public static final int SUPPLIES = 54;
    /** What is fetched from a storage network: the parts first, then the materials. */
    public static final int FETCHED = STOCK + SUPPLIES;
    /** Making a component takes this share of the energy of a wright. */
    private static final int COMPONENT_ENERGY = 4;
    /** First of the slots for finished wrights in {@link #wrights}; slot 0 takes the ones to upgrade. */
    public static final int OUT = 1;
    /** First of the slots for finished things that are no wrights. */
    public static final int GOODS = OUT + 5;
    public static final int WRIGHT_SLOTS = GOODS + 5;
    /** The player's own slots a wright may be taken from: those that the inventory shows, but not the armor and the other hand. */
    public static final int BAG = Inventory.INVENTORY_SIZE;
    private static final int CARE_TICKS = 10;
    private static final int SUPPLY_TICKS = 20;
    /** An item is ordered once, until it has come or this long has passed. */
    private static final int ORDER_TICKS = 20 * 60 * 10;
    /** After this it is ordered again if the network is not making it: it said no, or somebody cancelled it. */
    private static final int RETRY_TICKS = 20 * 30;

    /** Through the teleport ring from elsewhere, up out of the bench, or from where it rests on the deck. */
    public enum Comes {
        RING, HATCH, DECK
    }

    public enum Mode {
        IDLE, ARRIVING, WORKING, LEAVING
    }

    /** What keeps an order from being begun. */
    public enum Wait {
        PARTS, ENERGY, ROOM
    }

    /** A finished wright that waits for room in the port it came from. */
    public record Homeward(UUID id, ItemStack wright, Hangar home) {
    }

    public static int slot(PartSlot part, int tier) {
        return part.ordinal() * TIERS + tier - 1;
    }

    /** Only the part that belongs in it goes into a slot of the stock. */
    public static class Stock extends KeptItems {
        public Stock() {
            super(STOCK);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return stack.getItem() instanceof WrightPartItem part && slot(part.slot(), part.tier()) == slot;
        }
    }

    /** The materials for components, each in a slot of its own, so that no pipe can fill them all with one thing. */
    public static class Supplies extends KeptItems {
        private final Supplier<Level> level;
        /** The recipes that {@link #items} was read from. Pipes ask for it all the time. */
        private List<RecipeHolder<AssemblerRecipe>> read = List.of();
        private List<Item> items = List.of();

        /** How many slots have a material. */
        public int used() {
            belongs(0);
            return Math.min(SUPPLIES, items.size());
        }

        /** Keeps its size when it was saved with fewer slots. */
        @Override
        public void deserializeNBT(net.minecraft.core.HolderLookup.Provider registries, CompoundTag tag) {
            CompoundTag sized = tag.copy();
            sized.putInt("Size", Math.max(SUPPLIES, Nbt.getInt(tag, "Size")));
            super.deserializeNBT(registries, sized);
        }

        public Supplies(Supplier<Level> level) {
            super(SUPPLIES);
            this.level = level;
        }

        /** What belongs in that slot, or null. */
        @Nullable
        public Item belongs(int slot) {
            Level at = level.get();
            if (at != null) {
                List<RecipeHolder<AssemblerRecipe>> now = Recipes.of(at, ModRecipes.ASSEMBLER.get());
                boolean same = now.size() == read.size();
                for (int i = 0; same && i < now.size(); i++) {
                    same = now.get(i) == read.get(i);
                }
                if (!same) {
                    read = now;
                    items = AssemblerRecipe.materials(at);
                }
            }
            return slot < items.size() ? items.get(slot) : null;
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            Item item = belongs(slot);
            return item != null && ItemStack.isSameItemSameComponents(stack, new ItemStack(item));
        }
    }

    /** The wrights to upgrade by hand, the finished ones, and other finished things. Those can only be taken out. */
    public static class Wrights extends KeptItems {
        public Wrights() {
            super(WRIGHT_SLOTS);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return slot < OUT && stack.getItem() instanceof WrightItem;
        }

        /** Before, there was one row for all that was finished. */
        @Override
        public void deserializeNBT(net.minecraft.core.HolderLookup.Provider registries, CompoundTag tag) {
            CompoundTag sized = tag.copy();
            sized.putInt("Size", Math.max(WRIGHT_SLOTS, Nbt.getInt(tag, "Size")));
            super.deserializeNBT(registries, sized);
            for (int slot = OUT; slot < GOODS; slot++) {
                for (int to = GOODS; to < WRIGHT_SLOTS && !stacks.get(slot).isEmpty() && !(stacks.get(slot).getItem() instanceof WrightItem); to++) {
                    if (stacks.get(to).isEmpty()) {
                        stacks.set(to, stacks.get(slot));
                        stacks.set(slot, ItemStack.EMPTY);
                    }
                }
            }
        }
    }

    private final Stock stock = new Stock() {
        @Override
        protected void onContentsChanged(int slot) {
            claimed = null;
            recount();
            setChanged();
        }
    };
    private final Supplies supplies = new Supplies(() -> level) {
        @Override
        protected void onContentsChanged(int slot) {
            claimed = null;
            recount();
            setChanged();
        }
    };
    private final Wrights wrights = new Wrights() {
        @Override
        protected void onContentsChanged(int slot) {
            claimed = null;
            setChanged();
        }
    };

    /** The charge. Its size follows the server's config. */
    private final class Energy extends EnergyStorage {
        private final Rollback<Integer> rollback = new Rollback<>(() -> energy, before -> energy = before);

        private Energy() {
            super(1, Integer.MAX_VALUE, 0, 0);
        }

        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            capacity = Math.max(energy, WrightsConfig.assemblerEnergyStore());
            if (!simulate) {
                rollback.before();
            }
            int got = super.receiveEnergy(Math.max(0, amount), simulate);
            if (got > 0 && !simulate) {
                setChanged();
            }
            return got;
        }

        @Override
        public int getMaxEnergyStored() {
            return WrightsConfig.assemblerEnergyStore();
        }

        private void set(int amount) {
            energy = Math.max(0, amount);
        }
    }

    private final Energy energy = new Energy();
    private final AssemblyQueue queue = new AssemblyQueue();
    /** Finished wrights and old parts that fit nowhere yet. Nothing new is begun while there are any. */
    private final List<ItemStack> spill = new ArrayList<>();
    private final List<Homeward> homeward = new ArrayList<>();
    /** Like {@link #spill}, but for a storage network: only to go out, not into the stock. */
    private final List<ItemStack> outward = new ArrayList<>();
    /** What of the finished things was made for a storage network. It waits for it, so nothing else is made from that. */
    private final Map<Item, Integer> owed = new HashMap<>();
    /** What the network has been asked for, and when. */
    private final Map<Item, Long> ordered = new HashMap<>();
    /** What it is to make by itself for the wrights in line, first things first. Found anew whenever something has changed. */
    private List<ComponentPlan.Making> own = List.of();
    private boolean stale = true;
    /** What orders in line are to use, so it is not for what it makes by itself. Found together with {@link #own}. */
    private Map<Item, Integer> kept = Map.of();
    /** How many it is to keep in stock of what it makes. The one it has not made anything for the longest comes first. */
    private final Map<Item, Integer> numbers = new LinkedHashMap<>();
    /** Which of {@link #numbers} it makes a batch for now, with all that is made first. It stays with one until that is done or cannot be. */
    @Nullable
    private Item aim;
    /** What has been made first for {@link #aim}, so nothing else takes it. */
    private final Map<Item, Integer> aside = new HashMap<>();
    /** What everything in line is to use, or null when it has to be counted again. */
    @Nullable
    private Map<Item, Integer> claimed;
    private boolean restock = true;
    /** How many of the parts and materials that lie here came from a storage network, and how many of those in the job. Only for how it looks. */
    private final Map<Item, Integer> fromNetwork = new HashMap<>();
    private final Map<Item, Integer> brought = new HashMap<>();

    @Nullable
    private UUID owner;
    private Mode mode = Mode.IDLE;
    /** Ticks into the mode. */
    private int elapsed;
    /** Ticks the work on this wright takes. */
    private int ticks;
    private boolean hyper;
    @Nullable
    private Order job;
    private int paid;
    /** The finished wright while it leaves. By then the parts are used and the old ones are in the stock. */
    private ItemStack product = ItemStack.EMPTY;
    private int age;

    /**
     * A wright that lies on the bench until it is taken out or worked on again.
     *
     * @param order what it waits as between two steps, or null when it is finished
     * @param down whether it was put down into the bench. Of the others there is never more than one
     */
    private record Laid(@Nullable UUID order, ItemStack wright, boolean down) {
    }

    /** Only shown: the wrights themselves are among the finished ones or in line. */
    private final List<Laid> laid = new ArrayList<>();
    /** The last component that was made, while it still lies here. */
    private ItemStack laidItem = ItemStack.EMPTY;
    /** While a wright comes: where from, and what is put down into the bench first to make room. */
    private Comes comes = Comes.HATCH;
    private ItemStack clears = ItemStack.EMPTY;
    private ItemStack clearsItem = ItemStack.EMPTY;

    public AdvancedAssemblerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ADVANCED_ASSEMBLER.get(), pos, state);
    }

    public ItemStackHandler stock() {
        return stock;
    }

    public Supplies supplies() {
        return supplies;
    }

    public ItemStackHandler wrights() {
        return wrights;
    }

    public EnergyStorage energy() {
        return energy;
    }

    public List<Order> orders() {
        return queue.orders();
    }

    public List<Homeward> homeward() {
        return homeward;
    }

    public Mode mode() {
        return mode;
    }

    /** The order being worked on, or null at rest. */
    @Nullable
    public Order job() {
        return job;
    }

    /** The finished wright or component on its way out, or empty. */
    public ItemStack product() {
        return product;
    }

    public boolean hyper() {
        return hyper;
    }

    public int ticks() {
        return Math.max(1, ticks);
    }

    /** Ticks this job takes to come, and to leave. */
    public int moveTicks() {
        // The one that rests on the deck is put down first.
        return speed(job, MOVE_TICKS) * (mode == Mode.ARRIVING && !clears.isEmpty() ? 2 : 1);
    }

    private static int speed(@Nullable Order job, int ticks) {
        return job != null && job.component() != null && job.component().material() ? Math.max(1, ticks / MATERIAL_SPEED) : ticks;
    }

    /** Ticks until this step of the job is done, or 0 when none is being worked on. */
    public int ticksLeft() {
        return switch (mode) {
            case ARRIVING -> moveTicks() - elapsed + ticks();
            case WORKING -> Math.max(0, ticks() - elapsed);
            default -> 0;
        };
    }

    /** How far this mode has come, 0 to 1. */
    public float progress(float partialTick) {
        int of = mode == Mode.WORKING ? ticks() : moveTicks();
        return mode == Mode.IDLE ? 0F : Math.min(1F, (elapsed + partialTick) / of);
    }

    /** Wrights it has in hand, to spread them over several assemblers. */
    public int load() {
        return queue.size() + homeward.size() + (job == null ? 0 : 1);
    }

    /** Everything that is finished and not yet taken or home. */
    public List<ItemStack> done() {
        List<ItemStack> out = new ArrayList<>(spill);
        out.addAll(outward);
        for (int slot = OUT; slot < WRIGHT_SLOTS; slot++) {
            if (!wrights.getStackInSlot(slot).isEmpty()) {
                out.add(wrights.getStackInSlot(slot));
            }
        }
        homeward.forEach(each -> out.add(each.wright()));
        return out;
    }

    // ------------------------------------------------------------------ who it belongs to

    @Nullable
    public UUID owner() {
        return owner;
    }

    /** Whether that player may give it orders. What it lacks comes from the owner's storage. */
    public boolean mayUse(Player player) {
        return owner == null || owner.equals(player.getUUID());
    }

    public void own(UUID owner) {
        this.owner = owner;
        remember();
        setChanged();
    }

    private void remember() {
        if (owner != null && level instanceof ServerLevel server) {
            AssemblerPlaces.get(server.getServer()).remember(owner, GlobalPos.of(server.dimension(), worldPosition));
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        remember();
    }

    @Nullable
    private ServerPlayer ownerOnline() {
        return owner == null || !(level instanceof ServerLevel server) ? null : server.getServer().getPlayerList().getPlayer(owner);
    }

    /** Whether the owner may have it done, also while they are away. */
    private boolean researched(ResearchNode node) {
        ServerPlayer player = ownerOnline();
        return player != null ? Research.has(player, node) : level instanceof ServerLevel server && Research.has(server.getServer(), owner, node);
    }

    // ------------------------------------------------------------------ the rules, for the block and its screen

    @Nullable
    public static Loadout parts(Order order) {
        return order.wright() == null ? null : WrightItem.parts(order.wright());
    }

    /** What the wrights in the slot can be made into, or 0. */
    public static int targetOf(ItemStack wright) {
        return wright.isEmpty() ? 0 : AssemblyPlan.target(WrightItem.parts(wright), 0);
    }

    /** How many of an item there are in those slots. */
    public static int count(IItemHandler items, Item item) {
        int count = 0;
        for (int slot = 0; slot < items.getSlots(); slot++) {
            count += items.getStackInSlot(slot).is(item) ? items.getStackInSlot(slot).getCount() : 0;
        }
        return count;
    }

    /** Items the stock and the materials lack for that order. */
    public static Map<Item, Integer> missing(IItemHandler stock, IItemHandler supplies, Order order) {
        Map<Item, Integer> out = new LinkedHashMap<>();
        order.wants().forEach((item, need) -> {
            int short_ = need - count(item instanceof WrightPartItem ? stock : supplies, item);
            if (short_ > 0) {
                out.put(item, short_);
            }
        });
        return out;
    }

    public Map<Item, Integer> missing(Order order) {
        return missing(stock, supplies, order);
    }

    public static int energy(Order order) {
        return order.component() != null ? energy(order.component()) : WrightsConfig.assemblerEnergy(order.target());
    }

    public static int energy(AssemblerRecipe component) {
        return WrightsConfig.assemblerEnergy(component.tier()) / COMPONENT_ENERGY;
    }

    /** Whether that finished component finds room: a part in the stock, unless that is null, and the rest with the other finished things. */
    public static boolean fits(@Nullable IItemHandler stock, IItemHandler wrights, ItemStack made) {
        int left = stock == null ? made.getCount() : ItemHandlerHelper.insertItem(stock, made.copy(), true).getCount();
        for (int slot = GOODS; slot < WRIGHT_SLOTS; slot++) {
            ItemStack there = wrights.getStackInSlot(slot);
            left -= there.isEmpty() ? left : ItemStack.isSameItemSameComponents(there, made) ? there.getMaxStackSize() - there.getCount() : 0;
        }
        return left <= 0;
    }

    /** Why that order is not begun, or null when it can be. */
    @Nullable
    public Wait waits(Order order) {
        if (!missing(order).isEmpty()) {
            return Wait.PARTS;
        }
        if (energy.getEnergyStored() < energy(order)) {
            return Wait.ENERGY;
        }
        return fits(order) ? null : Wait.ROOM;
    }

    /** Whether there is room for what comes out of that order. */
    private boolean fits(Order order) {
        if (!spill.isEmpty() || !outward.isEmpty()) {
            return false;
        }
        if (order.component() != null) {
            ItemStack made = order.component().makes();
            if (order.own()) {
                made = ItemHandlerHelper.insertItem(supplies, ItemHandlerHelper.insertItem(stock, made.copy(), true), true);
            }
            return made.isEmpty() || fits(order.network() ? null : stock, wrights, made);
        }
        // Between two steps the wright stays on the bench.
        if (order.home() == null && order.last() && !room(OUT, GOODS, List.of(built(order)))) {
            return false;
        }
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack old : stacks(order.returns())) {
            ItemStack left = ItemHandlerHelper.insertItem(stock, old, true);
            if (!left.isEmpty()) {
                out.add(left);
            }
        }
        return room(GOODS, WRIGHT_SLOTS, out);
    }

    /** Whether all that goes into those slots of the finished things. */
    private boolean room(int from, int to, List<ItemStack> out) {
        KeptItems room = new KeptItems(to - from);
        for (int i = 0; i < room.getSlots(); i++) {
            room.setStackInSlot(i, wrights.getStackInSlot(from + i).copy());
        }
        return out.stream().allMatch(stack -> ItemHandlerHelper.insertItemStacked(room, stack, false).isEmpty());
    }

    /** The finished wright: the one that was sent or put in, with its name and all else it carries, or a new one. Or the component. */
    private static ItemStack built(Order order) {
        if (order.component() != null) {
            return order.component().makes().copy();
        }
        ItemStack out = order.wright() == null ? WrightItem.tierStack(order.target()) : order.wright().copyWithCount(1);
        WrightItem.writeParts(out, AssemblyPlan.result(order.target()));
        return out;
    }

    /** The project missing before the owner can have the next one of that tier made, with every step up to it, or null. */
    @Nullable
    public ResearchNode missingResearch(int tier, @Nullable Player player) {
        return missingResearch(start(wrights, player == null ? null : player.getInventory(), tier), tier);
    }

    @Nullable
    private ResearchNode missingResearch(Start start, int tier) {
        Loadout parts = start.parts();
        for (int step : AssemblyPlan.steps(parts, tier)) {
            ResearchNode missing = AssemblyPlan.missingResearch(step, AssemblyPlan.needs(parts, step), this::researched);
            if (missing != null) {
                return missing;
            }
            parts = AssemblyPlan.result(step);
        }
        return null;
    }

    /** The project missing before the owner can have that component made, or null. */
    @Nullable
    public ResearchNode missingResearch(AssemblerRecipe component) {
        return ResearchCrafting.missing(component.makes().getItem(), this::researched);
    }

    // ------------------------------------------------------------------ orders

    /** Whether it takes no more orders now. */
    public boolean full() {
        return places() >= AssemblyQueue.MAX;
    }

    /** The places in line that are taken. A wright with more steps to come keeps its own, for when it has to wait between two. */
    public int places() {
        return queue.size() + homeward.size() + (job == null || job.last() ? 0 : 1);
    }

    /** Puts a wright in line. False when there is no room for it; then nothing has changed. */
    public boolean add(Order order) {
        if (order.component() == null && order.target() < WrightTier.SCOUT || full() || !queue.add(order)) {
            return false;
        }
        changed();
        return true;
    }

    /** Where the wright comes from that an order starts from. */
    public enum Place {
        SLOT, FINISHED, INVENTORY, NEW
    }

    /** @param wright one of them, or empty for a new one */
    public record Start(Place place, int slot, ItemStack wright) {
        @Nullable
        public Loadout parts() {
            return wright.isEmpty() ? null : WrightItem.parts(wright);
        }

        /** What is put in line for it. */
        public Order order(int goal) {
            return new Order(UUID.randomUUID(), wright.isEmpty() ? null : wright, null, wright.isEmpty() ? WrightTier.SCOUT : targetOf(wright), null, AssemblyQueue.From.PLAYER, goal);
        }
    }

    /**
     * What the next order for that tier starts from: the wright that was put in for it, also one that is not finished. Else the
     * highest whole one below that tier among the finished ones, or among the player's own. Else a new one.
     */
    public static Start start(IItemHandler wrights, @Nullable Inventory inventory, int tier) {
        return start(wrights, inventory == null ? slot -> ItemStack.EMPTY : inventory::getItem, tier);
    }

    /** @param bag the player's own slots, the first {@link #BAG} of them */
    public static Start start(IItemHandler wrights, IntFunction<ItemStack> bag, int tier) {
        ItemStack put = wrights.getStackInSlot(0);
        int target = targetOf(put);
        if (target > 0 && target <= tier) {
            return new Start(Place.SLOT, 0, put.copyWithCount(1));
        }
        int finished = highest(OUT, GOODS, wrights::getStackInSlot, tier);
        if (finished >= 0) {
            return new Start(Place.FINISHED, finished, wrights.getStackInSlot(finished).copyWithCount(1));
        }
        int own = highest(0, BAG, bag, tier);
        return own >= 0 ? new Start(Place.INVENTORY, own, bag.apply(own).copyWithCount(1)) : new Start(Place.NEW, 0, ItemStack.EMPTY);
    }

    /** Which of the player's slots has the best wright to put in for that tier: a whole one, or else one that is made whole first. Or -1. */
    public static int toUpgrade(IntFunction<ItemStack> bag, int tier) {
        int best = highest(0, BAG, bag, tier);
        for (int slot = 0; slot < BAG && best < 0; slot++) {
            int target = bag.apply(slot).getItem() instanceof WrightItem ? targetOf(bag.apply(slot)) : 0;
            best = target > 0 && target <= tier ? slot : -1;
        }
        return best;
    }

    /** The slot with the highest whole wright below that tier, or -1. */
    private static int highest(int from, int to, IntFunction<ItemStack> slots, int below) {
        int best = -1;
        int most = 0;
        for (int slot = from; slot < to; slot++) {
            ItemStack stack = slots.apply(slot);
            Loadout parts = stack.getItem() instanceof WrightItem ? WrightItem.parts(stack) : null;
            if (parts != null && AssemblyPlan.whole(parts) && parts.chassis() < below && parts.chassis() > most) {
                best = slot;
                most = parts.chassis();
            }
        }
        return best;
    }

    /** {@link #order(int, int, Player)} without anybody's own wrights. */
    public int order(int tier, int count) {
        return order(tier, count, null);
    }

    /**
     * Orders that many of a tier. For each it chooses anew what to start from, and it goes through every tier up to that one.
     * Returns how many it took.
     */
    public int order(int tier, int count, @Nullable Player player) {
        if (tier < WrightTier.SCOUT || tier > TIERS || player != null && player.isSpectator()) {
            return 0;
        }
        Inventory inventory = player == null ? null : player.getInventory();
        int taken = 0;
        while (taken < count && !full()) {
            Start start = start(wrights, inventory, tier);
            Order order = start.order(tier);
            if (missingResearch(start, tier) != null || !add(order)) {
                break;
            }
            if (start.place() == Place.FINISHED) {
                // The one that rests on the deck is fetched from there.
                laid.replaceAll(each -> each.order() == null && ItemStack.isSameItemSameComponents(each.wright(), start.wright()) ? new Laid(order.id(), each.wright(), false) : each);
            }
            switch (start.place()) {
                case SLOT, FINISHED -> wrights.extractItem(start.slot(), 1, false);
                case INVENTORY -> inventory.removeItem(start.slot(), 1);
                case NEW -> {
                }
            }
            taken++;
        }
        return taken;
    }

    // ------------------------------------------------------------------ what lies on the bench

    /** The wright that rests on the bench: the last finished one until it is taken out, or one between two steps. Empty when there is none. */
    public ItemStack laid() {
        return laid.stream().filter(each -> !each.down()).findFirst().map(Laid::wright).orElse(ItemStack.EMPTY);
    }

    /** The component that was made last, while it still lies here. */
    public ItemStack laidItem() {
        return laidItem;
    }

    /** Where the wright comes from that is on its way to be worked on. */
    public Comes comes() {
        return comes;
    }

    /** The wright that is put down into the bench now, before another one comes. */
    public ItemStack clears() {
        return clears;
    }

    /** The same for a component. */
    public ItemStack clearsItem() {
        return clearsItem;
    }

    private void lay(@Nullable UUID order, ItemStack wright) {
        putDown();
        laid.add(new Laid(order, wright.copyWithCount(1), false));
    }

    /** Forgets what has been taken out, sent on or begun again. False when that is nothing. */
    private boolean tidy() {
        boolean gone = laid.removeIf(each -> each.order() == null ? !lies(each.wright()) : queue.orders().stream().noneMatch(order -> order.id().equals(each.order())));
        if (!laidItem.isEmpty() && count(stock, laidItem.getItem()) + count(supplies, laidItem.getItem()) + finished(wrights, laidItem.getItem()) == 0) {
            laidItem = ItemStack.EMPTY;
            return true;
        }
        return gone;
    }

    private boolean lies(ItemStack wright) {
        for (int slot = OUT; slot < GOODS; slot++) {
            if (ItemStack.isSameItemSameComponents(wrights.getStackInSlot(slot), wright)) {
                return true;
            }
        }
        return spill.stream().anyMatch(each -> ItemStack.isSameItemSameComponents(each, wright));
    }

    /** How many of the job's items came from a storage network. The others an arm fetches from the bench. */
    public int brought(Item item) {
        return brought.getOrDefault(item, 0);
    }

    /** The same for what lies among the parts and the materials. */
    public int fromNetwork(Item item) {
        return fromNetwork.getOrDefault(item, 0);
    }

    /** No more came from the network than what lies there. */
    private void recount() {
        // The stock is made before the counts are.
        if (fromNetwork != null && !fromNetwork.isEmpty()) {
            fromNetwork.replaceAll((item, count) -> Math.min(count, count(stock, item) + count(supplies, item)));
            fromNetwork.values().removeIf(count -> count <= 0);
        }
    }

    private void addFromNetwork(Item item, int count) {
        fromNetwork.merge(item, count, Integer::sum);
        recount();
    }

    /** Whether something comes or goes through the teleport ring now: a wright from or to its port, or the bare chassis of a new one that a storage network brought. */
    public boolean ring() {
        if (job == null || job.component() != null) {
            return false;
        }
        // One that goes on later stays here.
        return mode == Mode.ARRIVING && comes == Comes.RING || mode == Mode.LEAVING && job.home() != null && job.last();
    }

    /**
     * Orders that many batches of a component, and before them the components they are made of that are missing. Takes only
     * batches that fit in the queue with all that belongs to them, and returns how many.
     */
    public int order(AssemblerRecipe component, int count) {
        // Simple things that are not researched can still come from elsewhere: they are missing, and do not stop the order.
        List<AssemblerRecipe> all = AssemblerRecipe.all(level).stream()
                .filter(each -> each == component || each.maker() == AssemblerRecipe.Maker.ADVANCED || missingResearch(each) == null).toList();
        Network network = look();
        List<Item> fetched = fetched(level);
        for (int batches = Math.min(count, AssemblyQueue.MAX); batches > 0; batches--) {
            List<AssemblerRecipe> plan = ComponentPlan.of(component, batches, all, item -> {
                int i = fetched.indexOf(item);
                int have = count(stock, item) + count(supplies, item) + spare(item) + (i < 0 ? 0 : network.held()[i]);
                return ComponentPlan.free(item, have, job, queue.orders());
            }, item -> fetched.contains(item) && network.craftable()[fetched.indexOf(item)]).orders();
            if (plan.stream().anyMatch(each -> missingResearch(each) != null)) {
                return 0;
            }
            if (places() + plan.size() <= AssemblyQueue.MAX) {
                plan.forEach(each -> queue.add(new Order(UUID.randomUUID(), null, null, 0, each)));
                gather();
                changed();
                return batches;
            }
        }
        return 0;
    }

    /**
     * Where the parts come from for the wrights in line, oldest first, in all their steps. More can be added to it, to see what another would need.
     * What components in line are made of is not free for them.
     */
    public ComponentPlan plan() {
        List<AssemblerRecipe> all = AssemblerRecipe.all(level).stream().filter(each -> missingResearch(each) == null).toList();
        List<Order> components = queue.orders().stream().filter(order -> order.component() != null).toList();
        Network network = look();
        List<Item> fetched = fetched(level);
        ComponentPlan plan = new ComponentPlan(all, item -> {
            int i = fetched.indexOf(item);
            int done = item instanceof WrightPartItem ? 0 : spare(item);
            return ComponentPlan.free(item, count(stock, item) + count(supplies, item) + done + (i < 0 ? 0 : network.held()[i]), job, components);
        }, item -> fetched.contains(item) && network.craftable()[fetched.indexOf(item)], this::coming);
        wrights(plan);
        return plan;
    }

    /** Whether the job has steps after this one. */
    private boolean goesOn() {
        return job != null && !job.last();
    }

    /** Adds what every wright still needs: first the one being worked on, then those in line. */
    private void wrights(ComponentPlan plan) {
        if (goesOn()) {
            // When it is off the bench the old parts are in the stock already.
            plan.wants(product.isEmpty() ? job.returns() : Map.of(), job.steps().subList(1, job.steps().size()));
        }
        queue.orders().stream().filter(order -> order.component() == null).forEach(order -> plan.wants(order.steps()));
    }

    /** The steps that are still to be begun of all wrights, and the components in line. */
    private List<Order> steps() {
        List<Order> out = new ArrayList<>();
        if (goesOn()) {
            out.addAll(job.steps().subList(1, job.steps().size()));
        }
        queue.orders().forEach(order -> out.addAll(order.steps()));
        return out;
    }

    private void findOwn() {
        stale = false;
        boolean lacking = steps().stream().anyMatch(order -> order.component() == null && !missing(order).isEmpty());
        own = lacking ? distinct(plan().makings()) : List.of();
        kept = own.isEmpty() ? Map.of() : kept();
    }

    /** Of batches that are made in the same way the first, which has the fewest wrights before it. */
    private static List<ComponentPlan.Making> distinct(List<ComponentPlan.Making> all) {
        List<ComponentPlan.Making> out = new ArrayList<>();
        for (ComponentPlan.Making each : all) {
            if (out.stream().noneMatch(there -> there.recipe() == each.recipe() && there.later() == each.later())) {
                out.add(each);
            }
        }
        return out;
    }

    /**
     * What the components in line are to use. One that lacks something keeps the rest only while that is on its way: from the
     * job, from one before it that can be made, or from the storage network. If it lacks what only the player can bring it keeps
     * nothing, so it and a wright in line never wait for each other.
     */
    private Map<Item, Integer> kept() {
        Map<Item, Integer> out = new HashMap<>();
        Map<Item, Integer> made = new HashMap<>();
        makes(job, made);
        for (Order order : queue.orders()) {
            if (order.component() != null && missing(order).entrySet().stream()
                    .allMatch(each -> made.getOrDefault(each.getKey(), 0) >= each.getValue() || fetching(each.getKey(), each.getValue() - made.getOrDefault(each.getKey(), 0)))) {
                order.wants().forEach((item, count) -> out.merge(item, count, Integer::sum));
                makes(order, made);
            }
        }
        return out;
    }

    private static void makes(@Nullable Order order, Map<Item, Integer> made) {
        if (order != null && order.component() != null && !order.network()) {
            made.merge(order.component().makes().getItem(), order.component().makes().getCount(), Integer::sum);
        }
    }

    /** Whether the owner's network holds that many, which are fetched within a second, or is making them. */
    private boolean fetching(Item item, int count) {
        ServerPlayer player = ownerOnline();
        DigitalLink link = network(player);
        if (link == null) {
            return false;
        }
        ServerLevel at = DigitalNetworks.levelOf(player, link.pos());
        return DigitalNetworks.counts(at, link, List.of(item)).getOrDefault(item, 0L) >= count || DigitalNetworks.crafting(at, link, item);
    }

    /** Whether there is enough for that beside what orders in line are to use. */
    private boolean spares(Order own) {
        return own.wants().entrySet().stream().allMatch(each -> !kept.containsKey(each.getKey())
                || count(each.getKey() instanceof WrightPartItem ? stock : supplies, each.getKey()) - kept.get(each.getKey()) >= each.getValue());
    }

    /** Whether that takes no part that a wright before it is to get. */
    private boolean spares(ComponentPlan.Making own) {
        return own.recipe().needs().entrySet().stream().allMatch(each -> !(each.getKey() instanceof WrightPartItem)
                || count(stock, each.getKey()) - own.before().getOrDefault(each.getKey(), 0) >= each.getValue());
    }

    private static Order ownOrder(ComponentPlan.Making own) {
        return new Order(UUID.randomUUID(), null, null, 0, own.recipe(), AssemblyQueue.From.ASSEMBLER);
    }

    /** The first thing it can make by itself now, or null. */
    @Nullable
    private Order nextOwn() {
        return own.stream().filter(this::spares).map(AdvancedAssemblerBlockEntity::ownOrder).filter(order -> waits(order) == null && spares(order)).findFirst().orElse(null);
    }

    /** How many of an item lie finished and wait for no network. When some have been taken out, those that are left are the network's. */
    private int spare(Item item) {
        return Math.max(0, finished(wrights, item) - owed.getOrDefault(item, 0));
    }

    /**
     * A storage network brings the ingredients for one batch of a component. It becomes an order that holds them, so they are
     * never among the materials of others. False when nothing is made of just those, it is not researched or there is no
     * room in line; then nothing has been taken.
     *
     * @param expected whether what the recipe makes is what the network waits for
     */
    public boolean bring(Map<Item, Integer> brought, Predicate<ItemStack> expected, boolean simulate) {
        AssemblerRecipe recipe = AssemblerRecipe.all(level).stream().filter(each -> each.needs().equals(brought) && expected.test(each.makes())).findFirst().orElse(null);
        if (recipe == null || missingResearch(recipe) != null || full() || queue.orders().stream().filter(Order::network).count() >= AssemblyQueue.NETWORK_MAX) {
            return false;
        }
        return simulate || add(new Order(UUID.randomUUID(), null, null, 0, recipe, AssemblyQueue.From.NETWORK));
    }

    /** How many of an item lie finished. */
    public static int finished(IItemHandler wrights, Item item) {
        return count(wrights, item) - (wrights.getStackInSlot(0).is(item) ? wrights.getStackInSlot(0).getCount() : 0);
    }

    /**
     * Takes back an order, begun or not, but not what it makes by itself: that ends with the wright it is for. Its wright goes home,
     * or to the finished ones, as it was after the last step that was done, and nothing has been used for the one it is in.
     */
    public boolean cancel(UUID id) {
        Order order = queue.cancel(id);
        boolean worked = order == null;
        if (order == null && job != null && job.id().equals(id) && product.isEmpty() && !job.own()) {
            order = job;
            if (!order.network()) {
                taken(order).forEach(this::store);
                brought.forEach(this::addFromNetwork);
            }
            energy.set(energy.getEnergyStored() + paid);
            rest();
        } else if (order == null && goesOn() && job.id().equals(id)) {
            // It is being put aside between two steps.
            order = job.next(product);
            rest();
        }
        if (order == null) {
            return false;
        }
        if (order.wright() != null) {
            UUID its = order.id();
            boolean rested = laid.removeIf(each -> its.equals(each.order()) && !each.down());
            finished(order, order.wright());
            // One that was in the bench stays there.
            if (order.home() == null && (rested || worked && laid().isEmpty())) {
                lay(null, order.wright());
            }
        }
        stacks(order.holds()).forEach(this::sendOut);
        changed();
        return true;
    }

    /** Hands a wright that waits for its port to a player instead. */
    public boolean take(Player player, UUID id) {
        for (Homeward each : homeward) {
            if (each.id().equals(id)) {
                homeward.remove(each);
                changed();
                ItemHandlerHelper.giveItemToPlayer(player, each.wright());
                return true;
            }
        }
        return false;
    }

    /** The parts or materials a begun order holds. */
    private static List<ItemStack> taken(Order order) {
        return stacks(order.network() ? order.holds() : order.wants());
    }

    private static List<ItemStack> stacks(Map<Item, Integer> items) {
        return items.entrySet().stream().map(each -> new ItemStack(each.getKey(), each.getValue())).toList();
    }

    // ------------------------------------------------------------------ the work

    public static void serverTick(Level level, BlockPos pos, BlockState state, AdvancedAssemblerBlockEntity assembler) {
        assembler.age++;
        if (assembler.age % CARE_TICKS == 0) {
            assembler.clear();
            if (assembler.tidy()) {
                assembler.changed();
            }
        }
        if (assembler.age % SUPPLY_TICKS == 0) {
            assembler.claimed = null;
            assembler.restock = true;
            assembler.findOwn();
            assembler.gather();
            assembler.supply();
        }
        assembler.work();
    }

    private void work() {
        if (mode == Mode.IDLE) {
            Order next = queue.size() == 0 ? null : queue.next(order -> waits(order) == null);
            if (next == null && stale) {
                findOwn();
                gather();
            }
            if (next == null && nextOwn() != null) {
                // Parts may have been put in since it was planned.
                findOwn();
                next = nextOwn();
            }
            if (next == null && restock) {
                restock = false;
                next = nextForStock();
            }
            if (next != null) {
                begin(next, Mode.ARRIVING);
            }
            return;
        }
        elapsed++;
        setChanged();
        if (elapsed < (mode == Mode.WORKING ? ticks() : moveTicks())) {
            return;
        }
        switch (mode) {
            case ARRIVING -> enter(Mode.WORKING);
            case WORKING -> {
                ItemStack made = built(job);
                stacks(job.returns()).forEach(this::store);
                Order next = goesOn() ? job.next(made) : null;
                if (next != null && waits(next) == null) {
                    // It stays where it is.
                    begin(next, Mode.WORKING);
                } else {
                    product = made;
                    enter(Mode.LEAVING);
                }
            }
            default -> {
                Order order = job;
                ItemStack wright = product;
                rest();
                if (!order.last()) {
                    queue.addFirst(order.next(wright));
                    lay(order.id(), wright);
                } else if (order.network()) {
                    sendOut(wright);
                } else if (order.component() != null) {
                    store(wright, order.own());
                    laidItem = wright.copy();
                    if (order.forStock()) {
                        madeForStock(wright);
                    }
                    gather();
                } else {
                    finished(order, wright);
                    if (order.home() == null) {
                        lay(null, wright);
                    }
                }
                changed();
            }
        }
    }

    private void begin(Order order, Mode first) {
        queue.cancel(order.id());
        brought.clear();
        brought.putAll(order.holds());
        order.wants().forEach((item, count) -> {
            // What came from the network goes first.
            int came = Math.min(count, fromNetwork(item));
            if (came > 0) {
                brought.put(item, came);
                fromNetwork.merge(item, -came, Integer::sum);
            }
        });
        for (ItemStack part : stacks(order.wants())) {
            take(part.getItem() instanceof WrightPartItem ? stock : supplies, 0, part.getItem(), part.getCount());
        }
        paid = energy(order);
        energy.set(energy.getEnergyStored() - paid);
        hyper = researched(ResearchNode.ASSEMBLER_HYPER);
        ticks = speed(order, AssemblyPlan.advancedTicks(hyper));
        job = order;
        if (first == Mode.ARRIVING) {
            comes(order);
        }
        enter(first);
    }

    /** Settles where it comes from, and what makes room for it on the deck. */
    private void comes(Order order) {
        if (order.component() != null) {
            clearsItem = laidItem;
            laidItem = ItemStack.EMPTY;
            return;
        }
        Laid its = laid.stream().filter(each -> order.id().equals(each.order())).findFirst().orElse(null);
        if (its != null) {
            laid.remove(its);
            comes = its.down() ? Comes.HATCH : Comes.DECK;
        } else {
            comes = comesNew(order);
        }
        if (order.home() == null || !order.last()) {
            clears = putDown();
        }
    }

    private Comes comesNew(Order order) {
        boolean outside = order.wright() == null ? brought(PartSlot.CHASSIS.item(order.target())) > 0 : order.home() != null;
        return outside ? Comes.RING : Comes.HATCH;
    }

    /** Takes what rests on the deck down into the bench. A finished one is then only in its slot. */
    private ItemStack putDown() {
        for (int i = 0; i < laid.size(); i++) {
            Laid each = laid.get(i);
            if (!each.down()) {
                if (each.order() == null) {
                    laid.remove(i);
                } else {
                    laid.set(i, new Laid(each.order(), each.wright(), true));
                }
                return each.wright();
            }
        }
        return ItemStack.EMPTY;
    }

    /** Takes up to that many of an item out of the slots from {@code first} on, and returns how many it got. */
    private static int take(ItemStackHandler items, int first, Item item, int count) {
        int got = 0;
        for (int slot = first; slot < items.getSlots() && got < count; slot++) {
            if (items.getStackInSlot(slot).is(item)) {
                got += items.extractItem(slot, count - got, false).getCount();
            }
        }
        return got;
    }

    /** Keeps back finished components that orders in line, and what it makes for them, are made of, before a pipe takes them. */
    private void gather() {
        // The recipes may have changed since it was saved, and with them which slot is for what.
        List<ItemStack> misplaced = new ArrayList<>();
        for (int slot = 0; slot < SUPPLIES; slot++) {
            if (!supplies.getStackInSlot(slot).isEmpty() && !supplies.isItemValid(slot, supplies.getStackInSlot(slot))) {
                misplaced.add(supplies.getStackInSlot(slot));
                supplies.setStackInSlot(slot, ItemStack.EMPTY);
            }
        }
        misplaced.forEach(this::store);
        Map<Item, Integer> wanted = new LinkedHashMap<>();
        for (Order order : queue.orders()) {
            if (order.component() != null) {
                order.wants().forEach((item, count) -> wanted.merge(item, count, Integer::sum));
            }
        }
        own.forEach(each -> each.recipe().needs().forEach((item, count) -> wanted.merge(item, count, Integer::sum)));
        bringIn(wanted);
    }

    /** Moves finished things that nobody waits for to the materials, until there are that many. */
    private void bringIn(Map<Item, Integer> wanted) {
        wanted.forEach((item, count) -> {
            int short_ = Math.min(count, item.getDefaultMaxStackSize()) - count(supplies, item);
            if (!(item instanceof WrightPartItem) && short_ > 0) {
                int got = take(wrights, OUT, item, Math.min(short_, spare(item)));
                if (got > 0) {
                    store(new ItemStack(item, got));
                }
            }
        });
    }

    private void enter(Mode next) {
        mode = next;
        if (next != Mode.ARRIVING) {
            clears = ItemStack.EMPTY;
            clearsItem = ItemStack.EMPTY;
        }
        elapsed = 0;
        changed();
    }

    /** Forgets the job; whoever calls has taken what belongs to it. */
    private void rest() {
        mode = Mode.IDLE;
        elapsed = 0;
        job = null;
        paid = 0;
        product = ItemStack.EMPTY;
        clears = ItemStack.EMPTY;
        clearsItem = ItemStack.EMPTY;
        brought.clear();
    }

    /** Sends a wright home, or puts it with the finished ones. */
    private void finished(Order order, ItemStack wright) {
        if (order.home() == null) {
            store(wright);
            return;
        }
        homeward.add(new Homeward(order.id(), wright, order.home()));
        sendHome();
    }

    /** Parts go into the stock and materials to the others, everything else and what is over to the finished ones. */
    private void store(ItemStack stack) {
        store(stack, true);
    }

    private void store(ItemStack stack, boolean material) {
        ItemStack left = ItemHandlerHelper.insertItem(stock, stack, false);
        if (material) {
            left = ItemHandlerHelper.insertItem(supplies, left, false);
        }
        left = putOut(left);
        if (!left.isEmpty()) {
            spill.add(left);
        }
    }

    /** Lays out what a storage network brought that nothing is made of. */
    public void handBack(Map<Item, Integer> brought) {
        stacks(brought).forEach(this::sendOut);
        setChanged();
    }

    /** Puts something out for a storage network. */
    private void sendOut(ItemStack stack) {
        owed.merge(stack.getItem(), stack.getCount(), Integer::sum);
        ItemStack left = putOut(stack);
        if (!left.isEmpty()) {
            outward.add(left);
        }
    }

    /** Puts it with the finished ones, wrights and other things apart, and returns what had no room. */
    private ItemStack putOut(ItemStack left) {
        boolean wright = left.getItem() instanceof WrightItem;
        for (int pass = 0; pass < 2; pass++) {
            for (int slot = wright ? OUT : GOODS; slot < (wright ? GOODS : WRIGHT_SLOTS) && !left.isEmpty(); slot++) {
                ItemStack there = wrights.getStackInSlot(slot);
                if (pass == 1 && there.isEmpty()) {
                    wrights.setStackInSlot(slot, left);
                    left = ItemStack.EMPTY;
                } else if (pass == 0 && ItemStack.isSameItemSameComponents(there, left)) {
                    int move = Math.min(left.getCount(), there.getMaxStackSize() - there.getCount());
                    if (move > 0) {
                        wrights.setStackInSlot(slot, there.copyWithCount(there.getCount() + move));
                        left = left.copyWithCount(left.getCount() - move);
                    }
                }
            }
        }
        return left;
    }

    /** Tries again with what had no room. */
    private void clear() {
        if (!outward.isEmpty()) {
            outward.replaceAll(this::putOut);
            outward.removeIf(ItemStack::isEmpty);
            setChanged();
        }
        // What has been taken out has been paid.
        owed.replaceAll((item, count) -> Math.min(count, finished(wrights, item) + outward.stream().filter(each -> each.is(item)).mapToInt(ItemStack::getCount).sum()));
        owed.values().removeIf(count -> count == 0);
        if (!spill.isEmpty()) {
            List<ItemStack> waiting = List.copyOf(spill);
            spill.clear();
            waiting.forEach(this::store);
            setChanged();
        }
        sendHome();
    }

    private void sendHome() {
        ServerPlayer player = homeward.isEmpty() ? null : ownerOnline();
        if (player != null && homeward.removeIf(each -> AssemblyTransfers.home(player, each.home(), each.wright(), each.id()))) {
            changed();
        }
    }

    // ------------------------------------------------------------------ digital storage

    /** That player's storage network, or null while they are away, have linked none or it is down. */
    @Nullable
    public static DigitalLink network(@Nullable ServerPlayer player) {
        DigitalLink link = player == null ? null : ItemSource.linkOf(player);
        return link != null && link.bound() && DigitalNetworks.online(DigitalNetworks.levelOf(player, link.pos()), link) ? link : null;
    }

    /**
     * Fetches what the stock lacks for the orders in line, for all their steps at once, and has the network make what it does not hold. Of each part no more
     * than one order takes, so one that waits for a slow part does not hold up the others, and nothing is hoarded. What the
     * assembler makes itself the network is not asked to make, only for what that takes.
     */
    private void supply() {
        List<Order> steps = steps();
        ServerPlayer player = steps.isEmpty() ? null : ownerOnline();
        DigitalLink link = network(player);
        if (link != null) {
            Map<Item, Integer> lacks = new LinkedHashMap<>();
            steps.forEach(order -> missing(order).forEach((item, count) -> lacks.merge(item, count, Math::max)));
            // What is made of parts that are still on a wright has time until they come off.
            own.stream().filter(each -> !each.later()).forEach(each -> missing(ownOrder(each)).forEach((item, count) -> lacks.merge(item, count, Math::max)));
            supply(player, link, lacks);
        }
    }

    private void supply(ServerPlayer player, DigitalLink link, Map<Item, Integer> missing) {
        ServerLevel at = DigitalNetworks.levelOf(player, link.pos());
        long now = player.level().getServer().overworld().getGameTime();
        for (Map.Entry<Item, Integer> each : missing.entrySet()) {
            Item item = each.getKey();
            int count = each.getValue();
            int got = (int) DigitalNetworks.extract(player, at, link, item, count);
            if (got > 0) {
                store(new ItemStack(item, got));
                addFromNetwork(item, got);
            }
            if (got >= count) {
                ordered.remove(item);
                continue;
            }
            if (!makes(item) && DigitalNetworks.craftable(at, link, item) && !coming(player, link, item)) {
                ordered.put(item, now);
                DigitalNetworks.requestCraft(player, at, link, item, count - got);
            }
        }
    }

    /** Whether the assembler is to make that itself, or is at it. */
    private boolean makes(Item item) {
        return own.stream().anyMatch(each -> each.recipe().makes().is(item)) || job != null && job.component() != null && !job.network() && job.component().makes().is(item)
                || queue.orders().stream().anyMatch(order -> order.component() != null && !order.network() && order.component().makes().is(item));
    }

    /** Whether the network has been asked for that and may still bring it. */
    private boolean coming(ServerPlayer player, DigitalLink link, Item item) {
        Long asked = ordered.get(item);
        long now = player.level().getServer().overworld().getGameTime();
        return asked != null && now < asked + ORDER_TICKS
                && (now < asked + RETRY_TICKS || DigitalNetworks.crafting(DigitalNetworks.levelOf(player, link.pos()), link, item));
    }

    private boolean coming(Item item) {
        ServerPlayer player = ordered.containsKey(item) ? ownerOnline() : null;
        DigitalLink link = network(player);
        return link != null && coming(player, link, item);
    }

    /** What the owner's network says to the screen: its kind, and of every slot of the stock and the materials how many it holds and whether it can make more. {@code trouble}: what the player has to put right before it works. */
    public record Network(DigitalLink.Kind kind, boolean online, DigitalAccess.Trouble trouble, int[] held, boolean[] craftable) {
        public static final Network NONE = new Network(DigitalLink.Kind.NONE, false, DigitalAccess.Trouble.NONE, new int[FETCHED], new boolean[FETCHED]);
    }

    /** The items of {@link Network}, by their place in it. */
    public static List<Item> fetched(@Nullable Level level) {
        List<Item> items = new ArrayList<>();
        for (PartSlot part : PartSlot.values()) {
            for (int tier = 1; tier <= TIERS; tier++) {
                items.add(part.item(tier));
            }
        }
        AssemblerRecipe.materials(level).stream().limit(SUPPLIES).forEach(items::add);
        return items;
    }

    public Network look() {
        ServerPlayer player = ownerOnline();
        DigitalLink linked = player == null ? null : ItemSource.linkOf(player);
        if (linked == null || !linked.bound()) {
            return Network.NONE;
        }
        int[] held = new int[FETCHED];
        boolean[] craftable = new boolean[FETCHED];
        DigitalLink link = network(player);
        if (link != null) {
            ServerLevel at = DigitalNetworks.levelOf(player, link.pos());
            List<Item> items = fetched(level);
            Map<Item, Long> counts = DigitalNetworks.counts(at, link, items);
            for (int i = 0; i < items.size(); i++) {
                held[i] = (int) Math.min(9999L, counts.get(items.get(i)));
                craftable[i] = DigitalNetworks.craftable(at, link, items.get(i));
            }
        }
        return new Network(linked.kind(), link != null, DigitalNetworks.trouble(DigitalNetworks.levelOf(player, linked.pos()), linked), held, craftable);
    }

    // ------------------------------------------------------------------ what it keeps in stock

    /** Why there is not more of something it keeps in stock. */
    public enum Why {
        /** No number is set. */
        OFF,
        FULL,
        MAKING,
        /** Something else is being made for the stock first. */
        TURN,
        /** An order or a wright in line goes first. */
        ORDERS,
        ENERGY,
        ROOM,
        RESEARCH,
        LACKS
    }

    /**
     * What it keeps of one item.
     *
     * @param number how many it is to keep, or 0
     * @param here how many lie here that no order in line is to use
     * @param lacks what is missing, or null
     */
    public record Kept(int number, int here, Why why, @Nullable Item lacks) {
        public static final Kept NONE = new Kept(0, 0, Why.OFF, null);
    }

    public Kept kept(AssemblerRecipe recipe) {
        return kept(List.of(recipe)).getFirst();
    }

    /** The same for many at once. */
    public List<Kept> kept(List<AssemblerRecipe> recipes) {
        boolean first = !numbers.isEmpty() && (job != null && !job.forStock() || ordersFirst());
        return recipes.stream().map(recipe -> {
            Item item = recipe.makes().getItem();
            int number = numbers.getOrDefault(item, 0);
            int here = here(item);
            if (number == 0 || here >= number) {
                return new Kept(number, here, number == 0 ? Why.OFF : Why.FULL, null);
            }
            if (job != null && job.forStock() && item == aim) {
                return new Kept(number, here, Why.MAKING, null);
            }
            Step step = step(recipe);
            return new Kept(number, here, step.makes() == null ? step.why() : first ? Why.ORDERS : Why.TURN, step.lacks());
        }).toList();
    }

    /** The highest number that can be kept of what that makes: whole batches in one full stack. */
    public static int mostKept(AssemblerRecipe recipe) {
        int batch = recipe.makes().getCount();
        return Math.max(1, recipe.makes().getMaxStackSize() / batch) * batch;
    }

    /** Changes how many it keeps by that many batches. False when that changes nothing. */
    public boolean keep(AssemblerRecipe recipe, int batches) {
        Item item = recipe.makes().getItem();
        int before = numbers.getOrDefault(item, 0);
        int now = Math.clamp(before + (long) batches * recipe.makes().getCount(), 0, mostKept(recipe));
        if (now == before || now > before && missingResearch(recipe) != null) {
            return false;
        }
        if (now == 0) {
            numbers.remove(item);
        } else {
            numbers.put(item, now);
        }
        restock = true;
        setChanged();
        return true;
    }

    /** How many lie here in all, but for what waits for a storage network. */
    private int lies(Item item) {
        return count(stock, item) + count(supplies, item) + spare(item);
    }

    /** How many of those no order in line is to use. */
    private int here(Item item) {
        return Math.max(0, lies(item) - claimed().getOrDefault(item, 0));
    }

    /**
     * What everything in line is to use: all that a component takes and a wright takes, with what the assembler has to make first
     * for the wright. Unlike {@link #kept()} it also counts orders that wait for something the player has to bring: nothing in
     * line ever waits for the stock, so that cannot lock.
     */
    private Map<Item, Integer> claimed() {
        if (claimed == null) {
            Map<Item, Integer> out = new HashMap<>();
            queue.orders().stream().filter(order -> order.component() != null).forEach(order -> order.wants().forEach((item, count) -> out.merge(item, count, Integer::sum)));
            if (goesOn() || queue.orders().stream().anyMatch(order -> order.component() == null)) {
                Map<Item, Integer> components = Map.copyOf(out);
                ComponentPlan plan = new ComponentPlan(researched(), item -> inReach(item) - components.getOrDefault(item, 0), item -> false, item -> false);
                wrights(plan);
                plan.demand().forEach((item, count) -> out.merge(item, count, Integer::sum));
            }
            claimed = out;
        }
        return claimed;
    }

    private List<AssemblerRecipe> researched() {
        return AssemblerRecipe.all(level).stream().filter(each -> missingResearch(each) == null).toList();
    }

    /** How many of an item can be used to make something: a part has to be in its slot. */
    private int inReach(Item item) {
        return item instanceof WrightPartItem ? count(stock, item) : count(supplies, item) + spare(item);
    }

    /** How many of an item can be used for the stock. Of what is kept itself that is only what is over its number, or was made for this. */
    private int forStock(Item item) {
        int free = inReach(item) - claimed().getOrDefault(item, 0);
        int number = numbers.getOrDefault(item, 0);
        return Math.max(0, number == 0 ? free : Math.min(free, Math.max(here(item) - number, aside.getOrDefault(item, 0))));
    }

    /**
     * What to make now for one batch for the stock.
     *
     * @param makes the batch itself or something it takes, or null when it has to wait
     * @param why it has to wait, or null
     * @param lacks what it waits for, or null
     */
    private record Step(@Nullable AssemblerRecipe makes, @Nullable Why why, @Nullable Item lacks) {
    }

    /**
     * Begins only what can be finished with what lies here, so nothing is used up for half a thing. A batch may take more of a
     * material in all than its slot has room for; then a full slot is enough to begin.
     */
    private Step step(AssemblerRecipe recipe) {
        if (missingResearch(recipe) != null) {
            return new Step(null, Why.RESEARCH, null);
        }
        ComponentPlan plan = ComponentPlan.of(recipe, 1, researched(), this::forStock, item -> false);
        for (Item item : plan.lacks().keySet()) {
            if (count(supplies, item) < item.getDefaultMaxStackSize()) {
                return new Step(null, Why.LACKS, item);
            }
        }
        Why why = null;
        for (AssemblerRecipe each : plan.orders().stream().distinct().toList()) {
            if (each.needs().entrySet().stream().allMatch(need -> forStock(need.getKey()) >= need.getValue())) {
                if (energy.getEnergyStored() < energy(each)) {
                    why = Why.ENERGY;
                } else if (!fitsStock(each.makes())) {
                    why = Why.ROOM;
                } else {
                    return new Step(each, null, null);
                }
            }
        }
        return why != null ? new Step(null, why, null) : new Step(null, Why.LACKS, plan.lacks().keySet().stream().findFirst().orElse(null));
    }

    /** Whether there is room for something for the stock, with one place left among the finished things for what is ordered. */
    private boolean fitsStock(ItemStack made) {
        if (!spill.isEmpty() || !outward.isEmpty()) {
            return false;
        }
        int left = ItemHandlerHelper.insertItem(supplies, ItemHandlerHelper.insertItem(stock, made.copy(), true), true).getCount();
        int empty = 0;
        for (int slot = GOODS; slot < WRIGHT_SLOTS; slot++) {
            ItemStack there = wrights.getStackInSlot(slot);
            empty += there.isEmpty() ? 1 : 0;
            left -= ItemStack.isSameItemSameComponents(there, made) ? there.getMaxStackSize() - there.getCount() : 0;
        }
        return left <= 0 || empty > 1;
    }

    /** Whether something in line needs only energy, room or what the storage network is about to bring. Then nothing is made for the stock. */
    private boolean ordersFirst() {
        List<Order> own = this.own.stream().filter(each -> !each.later() && spares(each)).map(AdvancedAssemblerBlockEntity::ownOrder).toList();
        for (Order order : queue.orders()) {
            Wait wait = waits(order);
            if (wait == Wait.ENERGY || wait == Wait.ROOM || wait == Wait.PARTS && held(missing(order))) {
                return true;
            }
        }
        for (Order order : own) {
            Wait wait = waits(order);
            if ((wait == Wait.ENERGY || wait == Wait.ROOM) && spares(order) || wait == Wait.PARTS && held(missing(order))) {
                return true;
            }
        }
        return false;
    }

    /** Whether the owner's network holds all that. It is fetched within a second. */
    private boolean held(Map<Item, Integer> items) {
        ServerPlayer player = ownerOnline();
        DigitalLink link = network(player);
        if (link == null) {
            return false;
        }
        Map<Item, Long> counts = DigitalNetworks.counts(DigitalNetworks.levelOf(player, link.pos()), link, List.copyOf(items.keySet()));
        return items.entrySet().stream().allMatch(each -> counts.getOrDefault(each.getKey(), 0L) >= each.getValue());
    }

    /** The next thing to make for the stock when nothing in line can be begun, or null. Everything that is kept has its turn, a batch at a time. */
    @Nullable
    private Order nextForStock() {
        if (numbers.isEmpty() || ordersFirst()) {
            return null;
        }
        List<AssemblerRecipe> all = AssemblerRecipe.all(level);
        List<Item> turns = new ArrayList<>(numbers.keySet());
        if (aim != null && turns.remove(aim)) {
            turns.addFirst(aim);
        }
        for (Item item : turns) {
            AssemblerRecipe recipe = AssemblerRecipe.making(all, item);
            boolean wanted = recipe != null && here(item) < numbers.get(item);
            Step step = wanted ? step(recipe) : null;
            if (item == aim && (!wanted || step.why() == Why.LACKS || step.why() == Why.RESEARCH)) {
                aim = null;
                aside.clear();
            }
            if (step == null || step.makes() == null) {
                continue;
            }
            bringIn(step.makes().needs());
            Order order = new Order(UUID.randomUUID(), null, null, 0, step.makes(), AssemblyQueue.From.STOCK);
            if (waits(order) != null) {
                continue;
            }
            if (item != aim) {
                aim = item;
                aside.clear();
            }
            if (step.makes() == recipe) {
                aside.clear();
                numbers.put(item, numbers.remove(item));
            } else {
                order.wants().forEach((used, count) -> aside.computeIfPresent(used, (same, there) -> there > count ? there - count : null));
            }
            return order;
        }
        return null;
    }

    private void madeForStock(ItemStack made) {
        if (made.is(aim == null ? net.minecraft.world.item.Items.AIR : aim)) {
            aim = null;
            aside.clear();
        } else if (aim != null) {
            aside.merge(made.getItem(), made.getCount(), Integer::sum);
        }
    }

    /** How many of what lies in that slot a pipe below may take: of what is kept in stock, all that nothing in line is to use. */
    private int forPipes(ItemStack there) {
        return !numbers.containsKey(there.getItem()) ? 0 : Math.max(0, here(there.getItem()) - aside.getOrDefault(there.getItem(), 0));
    }

    // ------------------------------------------------------------------ pipes

    /** What a pipe or hopper on that side reaches: the stock takes parts and materials from every side, and what is finished or kept in stock comes out below. */
    public IItemHandler pipes(@Nullable Direction side) {
        return new IItemHandler() {
            @Override
            public int getSlots() {
                return FETCHED + WRIGHT_SLOTS - OUT;
            }

            @Override
            public ItemStack getStackInSlot(int slot) {
                return slot < STOCK ? stock.getStackInSlot(slot) : slot < FETCHED ? supplies.getStackInSlot(slot - STOCK) : wrights.getStackInSlot(slot - FETCHED + OUT);
            }

            @Override
            public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return slot < STOCK ? stock.insertItem(slot, stack, simulate) : slot < FETCHED ? supplies.insertItem(slot - STOCK, stack, simulate) : stack;
            }

            @Override
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                if (side != Direction.DOWN) {
                    return ItemStack.EMPTY;
                }
                if (slot >= FETCHED) {
                    return wrights.extractItem(slot - FETCHED + OUT, amount, simulate);
                }
                int most = Math.min(amount, forPipes(getStackInSlot(slot)));
                return slot < STOCK ? stock.extractItem(slot, most, simulate) : supplies.extractItem(slot - STOCK, most, simulate);
            }

            @Override
            public int getSlotLimit(int slot) {
                return 64;
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return slot < STOCK ? stock.isItemValid(slot, stack) : slot < FETCHED && supplies.isItemValid(slot - STOCK, stack);
            }
        };
    }

    // ------------------------------------------------------------------ breaking, saving and what clients see

    /** Drops all it holds, for when the block is gone. The parts of a wright it was on come out with that wright as it was. */
    public void empty() {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        List<ItemStack> out = new ArrayList<>(spill);
        out.addAll(outward);
        for (ItemStackHandler items : List.of(stock, supplies, wrights)) {
            for (int slot = 0; slot < items.getSlots(); slot++) {
                out.add(items.getStackInSlot(slot));
                items.setStackInSlot(slot, ItemStack.EMPTY);
            }
        }
        homeward.forEach(each -> out.add(each.wright()));
        if (job != null) {
            if (product.isEmpty()) {
                out.addAll(taken(job));
            }
            out.add(!product.isEmpty() ? product : job.wright() == null ? ItemStack.EMPTY : job.wright());
        }
        for (Order order : queue.orders()) {
            out.add(order.wright() == null ? ItemStack.EMPTY : order.wright());
            out.addAll(stacks(order.holds()));
        }
        spill.clear();
        outward.clear();
        owed.clear();
        homeward.clear();
        queue.clear();
        laid.clear();
        laidItem = ItemStack.EMPTY;
        rest();
        AssemblerPlaces.get(server.getServer()).forget(GlobalPos.of(server.dimension(), worldPosition));
        for (ItemStack stack : out) {
            Containers.dropItemStack(server, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), stack);
        }
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, AdvancedAssemblerBlockEntity assembler) {
        int of = assembler.mode == Mode.WORKING ? assembler.ticks() : assembler.moveTicks();
        if (assembler.mode != Mode.IDLE && assembler.elapsed < of - 1) {
            assembler.elapsed++;
        }
    }

    /** Saves, and sends clients the queue and the job. */
    private void changed() {
        stale = true;
        restock = true;
        claimed = null;
        tidy();
        setChanged();
        if (level != null && !level.isClientSide()) {
            BlockState state = getBlockState();
            boolean working = mode != Mode.IDLE;
            if (state.hasProperty(AdvancedAssemblerBlock.WORKING) && state.getValue(AdvancedAssemblerBlock.WORKING) != working) {
                level.setBlock(worldPosition, state.setValue(AdvancedAssemblerBlock.WORKING, working), Block.UPDATE_CLIENTS);
            }
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveWork(tag, registries);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveWork(tag, registries);
        tag.put("Stock", stock.serializeNBT(registries));
        tag.put("Supplies", supplies.serializeNBT(registries));
        tag.put("Wrights", wrights.serializeNBT(registries));
        tag.putInt("Energy", energy.getEnergyStored());
        tag.putInt("Paid", paid);
        if (owner != null) {
            Nbt.putUUID(tag, "Owner", owner);
        }
        ListTag spilled = new ListTag();
        for (ItemStack stack : spill) {
            spilled.add(Stacks.save(stack, registries));
        }
        tag.put("Spill", spilled);
        ListTag out = new ListTag();
        outward.forEach(stack -> out.add(Stacks.save(stack, registries)));
        tag.put("Outward", out);
        ListTag debts = new ListTag();
        owed.forEach((item, count) -> {
            CompoundTag entry = new CompoundTag();
            entry.put("Item", Stacks.save(new ItemStack(item), registries));
            entry.putInt("Count", count);
            debts.add(entry);
        });
        tag.put("Owed", debts);
        ListTag asked = new ListTag();
        ordered.forEach((item, until) -> {
            CompoundTag entry = new CompoundTag();
            entry.put("Item", Stacks.save(new ItemStack(item), registries));
            entry.putLong("Asked", until);
            asked.add(entry);
        });
        tag.put("Ordered", asked);
        tag.put("FromNetwork", save(fromNetwork));
        tag.put("Goals", save(numbers));
        tag.put("Aside", save(aside));
        if (aim != null) {
            tag.putString("Aim", BuiltInRegistries.ITEM.getKey(aim).toString());
        }
    }

    private static ListTag save(Map<Item, Integer> counts) {
        ListTag out = new ListTag();
        counts.forEach((item, count) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("Item", BuiltInRegistries.ITEM.getKey(item).toString());
            entry.putInt("Count", count);
            out.add(entry);
        });
        return out;
    }

    private static void load(CompoundTag tag, String key, Map<Item, Integer> counts) {
        counts.clear();
        for (Tag each : Nbt.getList(tag, key, Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) each;
            Item item = item(Nbt.getString(entry, "Item"));
            if (item != null && Nbt.getInt(entry, "Count") > 0) {
                counts.put(item, Nbt.getInt(entry, "Count"));
            }
        }
    }

    /** That item, or null when the game no longer has it. */
    @Nullable
    private static Item item(String id) {
        ResourceLocation name = ResourceLocation.tryParse(id);
        return name == null ? null : BuiltInRegistries.ITEM.getOptional(name).orElse(null);
    }

    /** The part that clients are sent too. */
    private void saveWork(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putByte("Mode", (byte) mode.ordinal());
        tag.putInt("Elapsed", elapsed);
        tag.putInt("Ticks", ticks);
        tag.putBoolean("Hyper", hyper);
        if (job != null) {
            tag.put("Job", save(job, registries));
            tag.put("Brought", save(brought));
        }
        if (!product.isEmpty()) {
            tag.put("Product", Stacks.save(product, registries));
        }
        ListTag orders = new ListTag();
        queue.orders().forEach(order -> orders.add(save(order, registries)));
        tag.put("Queue", orders);
        ListTag home = new ListTag();
        homeward.forEach(each -> home.add(save(new Order(each.id(), each.wright(), each.home(), 0), registries)));
        tag.put("Homeward", home);
        if (!laid.isEmpty()) {
            ListTag lie = new ListTag();
            for (Laid each : laid) {
                CompoundTag entry = new CompoundTag();
                if (each.order() != null) {
                    Nbt.putUUID(entry, "Order", each.order());
                }
                entry.put("Wright", Stacks.save(each.wright(), registries));
                entry.putBoolean("Down", each.down());
                lie.add(entry);
            }
            tag.put("Laid", lie);
        }
        if (!laidItem.isEmpty()) {
            tag.put("LaidItem", Stacks.save(laidItem, registries));
        }
        tag.putString("Comes", comes.name());
        if (!clears.isEmpty()) {
            tag.put("Clears", Stacks.save(clears, registries));
        }
        if (!clearsItem.isEmpty()) {
            tag.put("ClearsItem", Stacks.save(clearsItem, registries));
        }
    }

    private static CompoundTag save(Order order, HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        Hangar home = order.home();
        Nbt.putUUID(tag, "Id", order.id());
        tag.putInt("Target", order.target());
        tag.putInt("Goal", order.goal());
        tag.putByte("From", (byte) order.from().ordinal());
        if (order.wright() != null) {
            tag.put("Wright", Stacks.save(order.wright(), registries));
        }
        if (order.component() != null) {
            // With its recipe, so it can still be finished or given back when that is changed.
            tag.put("Component", AssemblerRecipe.CODEC.codec().encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), order.component()).getOrThrow());
        }
        if (home != null) {
            Nbt.putUUID(tag, "Home", home.owner());
            tag.putInt("Kind", home.kind());
            tag.putInt("Index", home.index());
            if (home.placed()) {
                tag.putString("Dim", Ids.of(home.dimension()).toString());
                tag.put("Pos", Nbt.writeBlockPos(home.pos()));
            }
        }
        return tag;
    }

    private static Order load(CompoundTag tag, HolderLookup.Provider registries) {
        ItemStack wright = tag.contains("Wright") ? Stacks.parseOptional(registries, Nbt.getCompound(tag, "Wright")) : ItemStack.EMPTY;
        Hangar home = null;
        if (Nbt.hasUUID(tag, "Home")) {
            ResourceLocation dimension = tag.contains("Dim") ? ResourceLocation.tryParse(Nbt.getString(tag, "Dim")) : null;
            BlockPos pos = Nbt.readBlockPos(tag, "Pos").orElse(null);
            home = dimension != null && pos != null ? Hangar.placed(Nbt.getUUID(tag, "Home"), ResourceKey.create(Registries.DIMENSION, dimension), pos)
                    : Hangar.personal(Nbt.getUUID(tag, "Home"), Nbt.getInt(tag, "Kind"), Nbt.getInt(tag, "Index"));
        }
        AssemblerRecipe component = tag.contains("Component")
                ? AssemblerRecipe.CODEC.codec().parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.get("Component")).result().orElse(null) : null;
        // One whose recipe can no longer be read is nobody's but the player's, or it would hold what is not known.
        var from = component == null ? AssemblyQueue.From.PLAYER : AssemblyQueue.From.values()[Math.clamp(Nbt.getByte(tag, "From"), 0, AssemblyQueue.From.values().length - 1)];
        return new Order(Nbt.getUUID(tag, "Id"), wright.isEmpty() ? null : wright, home, Nbt.getInt(tag, "Target"), component, from, Nbt.getInt(tag, "Goal"));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        mode = Mode.values()[Math.clamp(Nbt.getByte(tag, "Mode"), 0, Mode.values().length - 1)];
        elapsed = Nbt.getInt(tag, "Elapsed");
        ticks = Nbt.getInt(tag, "Ticks");
        hyper = Nbt.getBoolean(tag, "Hyper");
        job = tag.contains("Job") ? load(Nbt.getCompound(tag, "Job"), registries) : null;
        load(tag, "Brought", brought);
        product = tag.contains("Product") ? Stacks.parseOptional(registries, Nbt.getCompound(tag, "Product")) : ItemStack.EMPTY;
        if (job == null) {
            mode = Mode.IDLE;
        }
        stale = true;
        queue.clear();
        for (Tag each : Nbt.getList(tag, "Queue", Tag.TAG_COMPOUND)) {
            queue.add(load((CompoundTag) each, registries));
        }
        homeward.clear();
        for (Tag each : Nbt.getList(tag, "Homeward", Tag.TAG_COMPOUND)) {
            Order order = load((CompoundTag) each, registries);
            if (order.wright() != null && order.home() != null) {
                homeward.add(new Homeward(order.id(), order.wright(), order.home()));
            }
        }
        laid.clear();
        for (Tag each : Nbt.getList(tag, "Laid", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) each;
            ItemStack wright = Stacks.parseOptional(registries, Nbt.getCompound(entry, "Wright"));
            if (!wright.isEmpty()) {
                laid.add(new Laid(Nbt.hasUUID(entry, "Order") ? Nbt.getUUID(entry, "Order") : null, wright, Nbt.getBoolean(entry, "Down")));
            }
        }
        laidItem = tag.contains("LaidItem") ? Stacks.parseOptional(registries, Nbt.getCompound(tag, "LaidItem")) : ItemStack.EMPTY;
        clears = tag.contains("Clears") ? Stacks.parseOptional(registries, Nbt.getCompound(tag, "Clears")) : ItemStack.EMPTY;
        clearsItem = tag.contains("ClearsItem") ? Stacks.parseOptional(registries, Nbt.getCompound(tag, "ClearsItem")) : ItemStack.EMPTY;
        comes = Arrays.stream(Comes.values()).filter(each -> each.name().equals(Nbt.getString(tag, "Comes"))).findFirst()
                .orElseGet(() -> job == null || job.component() != null ? Comes.HATCH : comesNew(job));
        if (!tag.contains("Stock")) {
            // What clients are sent ends here.
            return;
        }
        stock.deserializeNBT(registries, Nbt.getCompound(tag, "Stock"));
        if (tag.contains("Supplies")) {
            supplies.deserializeNBT(registries, Nbt.getCompound(tag, "Supplies"));
        }
        wrights.deserializeNBT(registries, Nbt.getCompound(tag, "Wrights"));
        energy.set(Nbt.getInt(tag, "Energy"));
        paid = Nbt.getInt(tag, "Paid");
        owner = Nbt.hasUUID(tag, "Owner") ? Nbt.getUUID(tag, "Owner") : null;
        spill.clear();
        for (Tag each : Nbt.getList(tag, "Spill", Tag.TAG_COMPOUND)) {
            ItemStack stack = Stacks.parseOptional(registries, (CompoundTag) each);
            if (!stack.isEmpty()) {
                spill.add(stack);
            }
        }
        outward.clear();
        for (Tag each : Nbt.getList(tag, "Outward", Tag.TAG_COMPOUND)) {
            ItemStack stack = Stacks.parseOptional(registries, (CompoundTag) each);
            if (!stack.isEmpty()) {
                outward.add(stack);
            }
        }
        owed.clear();
        for (Tag each : Nbt.getList(tag, "Owed", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) each;
            owed.put(Stacks.parseOptional(registries, Nbt.getCompound(entry, "Item")).getItem(), Nbt.getInt(entry, "Count"));
        }
        ordered.clear();
        for (Tag each : Nbt.getList(tag, "Ordered", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) each;
            ordered.put(Stacks.parseOptional(registries, Nbt.getCompound(entry, "Item")).getItem(), Nbt.getLong(entry, "Asked"));
        }
        // A world from before has none of these.
        load(tag, "FromNetwork", fromNetwork);
        recount();
        load(tag, "Goals", numbers);
        load(tag, "Aside", aside);
        aim = tag.contains("Aim") ? item(Nbt.getString(tag, "Aim")) : null;
        claimed = null;
    }

    // ------------------------------------------------------------------ the menu

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.wrights.advanced_assembler");
    }

    /** Here and not where the block is clicked: for a Spectator the game opens the menu itself. */
    @Override
    public void writeClientSideData(AbstractContainerMenu menu, net.minecraft.network.RegistryFriendlyByteBuf buffer) {
        buffer.writeBlockPos(worldPosition);
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new AdvancedAssemblerMenu(id, inventory, this);
    }
}
