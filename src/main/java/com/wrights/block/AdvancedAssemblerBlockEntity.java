package com.wrights.block;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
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
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.item.WrightItem;
import com.wrights.item.WrightPartItem;
import com.wrights.menu.AdvancedAssemblerMenu;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.storage.DigitalAccess;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;
import com.wrights.storage.ItemSource;

/**
 * An Advanced Assembler. It keeps a stock of parts, and works through a queue of wrights to build or upgrade, one at a
 * time. The parts and the energy for a wright are taken when it is begun; until it is done they and the old wright belong
 * to the job, so that at any moment each thing is in one place only.
 */
public class AdvancedAssemblerBlockEntity extends BlockEntity implements MenuProvider {
    /** Ticks a wright takes to come down out of the teleport, and to leave through it. */
    public static final int MOVE_TICKS = 30;
    public static final int TIERS = WrightTier.APEX;
    /** One slot of the stock for each part type and tier. */
    public static final int STOCK = PartSlot.values().length * TIERS;
    /** First of the slots for finished wrights in {@link #wrights}; slot 0 takes the ones to upgrade. */
    public static final int OUT = 1;
    public static final int WRIGHT_SLOTS = OUT + 5;
    private static final int CARE_TICKS = 10;
    private static final int SUPPLY_TICKS = 20;
    /** An item is ordered once, until it has come or this long has passed. */
    private static final int ORDER_TICKS = 20 * 60 * 10;
    /** After this it is ordered again if the network is not making it: it said no, or somebody cancelled it. */
    private static final int RETRY_TICKS = 20 * 30;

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
    public static class Stock extends ItemStackHandler {
        public Stock() {
            super(STOCK);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return stack.getItem() instanceof WrightPartItem part && slot(part.slot(), part.tier()) == slot;
        }
    }

    /** The wrights to upgrade by hand, and the finished ones, which can only be taken out. */
    public static class Wrights extends ItemStackHandler {
        public Wrights() {
            super(WRIGHT_SLOTS);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return slot < OUT && stack.getItem() instanceof WrightItem;
        }
    }

    private final Stock stock = new Stock() {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    private final Wrights wrights = new Wrights() {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };

    /** The charge. Its size follows the server's config. */
    private final class Energy extends EnergyStorage {
        private Energy() {
            super(1, Integer.MAX_VALUE, 0, 0);
        }

        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            capacity = Math.max(energy, WrightsConfig.assemblerEnergyStore());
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
    /** What the network has been asked for, and when. */
    private final Map<Item, Long> ordered = new HashMap<>();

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

    public AdvancedAssemblerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ADVANCED_ASSEMBLER.get(), pos, state);
    }

    public ItemStackHandler stock() {
        return stock;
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

    public boolean hyper() {
        return hyper;
    }

    public int ticks() {
        return Math.max(1, ticks);
    }

    /** How far this mode has come, 0 to 1. */
    public float progress(float partialTick) {
        int of = mode == Mode.WORKING ? ticks() : MOVE_TICKS;
        return mode == Mode.IDLE ? 0F : Math.min(1F, (elapsed + partialTick) / of);
    }

    /** Wrights it has in hand, to spread them over several assemblers. */
    public int load() {
        return queue.size() + homeward.size() + (job == null ? 0 : 1);
    }

    /** Everything that is finished and not yet taken or home. */
    public List<ItemStack> done() {
        List<ItemStack> out = new ArrayList<>(spill);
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

    /** How many wrights of that tier can be begun from the wright slot; a new Scout needs none. */
    public static int bodies(IItemHandler wrights, int tier) {
        ItemStack put = wrights.getStackInSlot(0);
        return targetOf(put) == tier ? put.getCount() : tier == WrightTier.SCOUT ? AssemblyQueue.MAX : 0;
    }

    /** Parts of that tier a wright from the slot would take, or one a tier below when the slot holds none. */
    public static int[] needs(IItemHandler wrights, int tier) {
        ItemStack put = wrights.getStackInSlot(0);
        return AssemblyPlan.needs(targetOf(put) == tier ? WrightItem.parts(put) : null, tier);
    }

    /** Part items the stock lacks for that order. */
    public static Map<Item, Integer> missing(IItemHandler stock, Order order) {
        Map<Item, Integer> out = new LinkedHashMap<>();
        int[] needs = AssemblyPlan.needs(parts(order), order.target());
        for (PartSlot part : PartSlot.UPGRADE_ORDER) {
            int short_ = needs[part.ordinal()] - stock.getStackInSlot(slot(part, order.target())).getCount();
            if (short_ > 0) {
                out.put(part.item(order.target()), short_);
            }
        }
        return out;
    }

    public Map<Item, Integer> missing(Order order) {
        return missing(stock, order);
    }

    /** Why that order is not begun, or null when it can be. */
    @Nullable
    public Wait waits(Order order) {
        if (!missing(order).isEmpty()) {
            return Wait.PARTS;
        }
        if (energy.getEnergyStored() < WrightsConfig.assemblerEnergy(order.target())) {
            return Wait.ENERGY;
        }
        return fits(order) ? null : Wait.ROOM;
    }

    /** Whether there is room for what comes out of that order. */
    private boolean fits(Order order) {
        if (!spill.isEmpty()) {
            return false;
        }
        List<ItemStack> out = new ArrayList<>();
        if (order.home() == null) {
            out.add(built(order));
        }
        for (ItemStack old : old(order)) {
            ItemStack left = ItemHandlerHelper.insertItem(stock, old, true);
            if (!left.isEmpty()) {
                out.add(left);
            }
        }
        ItemStackHandler room = new ItemStackHandler(WRIGHT_SLOTS - OUT);
        for (int i = 0; i < room.getSlots(); i++) {
            room.setStackInSlot(i, wrights.getStackInSlot(OUT + i).copy());
        }
        return out.stream().allMatch(stack -> ItemHandlerHelper.insertItemStacked(room, stack, false).isEmpty());
    }

    /** The finished wright: the one that was sent or put in, with its name and all else it carries, or a new one. */
    private static ItemStack built(Order order) {
        ItemStack out = order.wright() == null ? WrightItem.tierStack(order.target()) : order.wright().copyWithCount(1);
        WrightItem.writeParts(out, AssemblyPlan.result(order.target()));
        return out;
    }

    /** The parts that come off its wright. */
    private static List<ItemStack> old(Order order) {
        Loadout before = parts(order);
        int[] returns = AssemblyPlan.returns(before, order.target());
        List<ItemStack> out = new ArrayList<>();
        for (PartSlot part : PartSlot.values()) {
            if (returns[part.ordinal()] > 0) {
                out.add(new ItemStack(part.item(before.tier(part)), returns[part.ordinal()]));
            }
        }
        return out;
    }

    /** The project missing before the owner can have that tier made, or null. */
    @Nullable
    public ResearchNode missingResearch(int tier) {
        return AssemblyPlan.missingResearch(tier, needs(wrights, tier), this::researched);
    }

    // ------------------------------------------------------------------ orders

    /** Whether it takes no more orders now. */
    public boolean full() {
        return queue.size() + homeward.size() >= AssemblyQueue.MAX;
    }

    /** Puts a wright in line. False when there is no room for it; then nothing has changed. */
    public boolean add(Order order) {
        if (order.target() < WrightTier.SCOUT || full() || !queue.add(order)) {
            return false;
        }
        changed();
        return true;
    }

    /** Orders that many of a tier: new Scouts, or upgrades of the wrights in the slot. Returns how many it took. */
    public int order(int tier, int count) {
        if (tier < WrightTier.SCOUT || tier > TIERS || missingResearch(tier) != null) {
            return 0;
        }
        int taken = 0;
        while (taken < count && taken < AssemblyQueue.MAX && bodies(wrights, tier) > 0) {
            boolean upgrade = targetOf(wrights.getStackInSlot(0)) == tier;
            ItemStack wright = upgrade ? wrights.getStackInSlot(0).copyWithCount(1) : null;
            if (!add(new Order(UUID.randomUUID(), wright, null, tier))) {
                break;
            }
            if (upgrade) {
                wrights.extractItem(0, 1, false);
            }
            taken++;
        }
        return taken;
    }

    /** Takes back an order, begun or not. Its wright goes home, or to the finished ones, and nothing has been used. */
    public boolean cancel(UUID id) {
        Order order = queue.cancel(id);
        if (order == null && job != null && job.id().equals(id) && product.isEmpty()) {
            order = job;
            taken(order).forEach(this::store);
            energy.set(energy.getEnergyStored() + paid);
            rest();
        }
        if (order == null) {
            return false;
        }
        if (order.wright() != null) {
            finished(order, order.wright());
        }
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

    /** The new parts a begun order holds. */
    private static List<ItemStack> taken(Order order) {
        int[] needs = AssemblyPlan.needs(parts(order), order.target());
        List<ItemStack> out = new ArrayList<>();
        for (PartSlot part : PartSlot.values()) {
            if (needs[part.ordinal()] > 0) {
                out.add(new ItemStack(part.item(order.target()), needs[part.ordinal()]));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ the work

    public static void serverTick(Level level, BlockPos pos, BlockState state, AdvancedAssemblerBlockEntity assembler) {
        assembler.age++;
        if (assembler.age % CARE_TICKS == 0) {
            assembler.clear();
        }
        if (assembler.age % SUPPLY_TICKS == 0) {
            assembler.supply();
        }
        assembler.work();
    }

    private void work() {
        if (mode == Mode.IDLE) {
            Order next = queue.size() == 0 ? null : queue.next(order -> waits(order) == null);
            if (next != null) {
                begin(next);
            }
            return;
        }
        elapsed++;
        setChanged();
        if (elapsed < (mode == Mode.WORKING ? ticks() : MOVE_TICKS)) {
            return;
        }
        switch (mode) {
            case ARRIVING -> enter(Mode.WORKING);
            case WORKING -> {
                product = built(job);
                old(job).forEach(this::store);
                sound(SoundEvents.SMITHING_TABLE_USE, 1.2F);
                enter(Mode.LEAVING);
            }
            default -> {
                Order order = job;
                ItemStack wright = product;
                rest();
                finished(order, wright);
                changed();
            }
        }
    }

    private void begin(Order order) {
        queue.cancel(order.id());
        for (ItemStack part : taken(order)) {
            WrightPartItem item = (WrightPartItem) part.getItem();
            stock.extractItem(slot(item.slot(), item.tier()), part.getCount(), false);
        }
        paid = WrightsConfig.assemblerEnergy(order.target());
        energy.set(energy.getEnergyStored() - paid);
        hyper = researched(ResearchNode.ASSEMBLER_HYPER);
        ticks = AssemblyPlan.advancedTicks(hyper);
        job = order;
        enter(Mode.ARRIVING);
        sound(SoundEvents.BEACON_ACTIVATE, 1.8F);
    }

    private void enter(Mode next) {
        mode = next;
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
    }

    private void sound(net.minecraft.sounds.SoundEvent sound, float pitch) {
        if (level != null) {
            level.playSound(null, worldPosition, sound, SoundSource.BLOCKS, 0.4F, pitch);
        }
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

    /** Parts go into the stock, everything else and what is over to the finished ones. */
    private void store(ItemStack stack) {
        ItemStack left = ItemHandlerHelper.insertItem(stock, stack, false);
        for (int pass = 0; pass < 2; pass++) {
            for (int slot = OUT; slot < WRIGHT_SLOTS && !left.isEmpty(); slot++) {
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
        if (!left.isEmpty()) {
            spill.add(left);
        }
    }

    /** Tries again with what had no room. */
    private void clear() {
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
        if (player != null && homeward.removeIf(each -> AssemblyTransfers.home(player, each.home(), each.wright()))) {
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
     * Fetches what the stock lacks for the orders in line, and has the network make what it does not hold. Of each part no more
     * than one order takes, so one that waits for a slow part does not hold up the others, and nothing is hoarded.
     */
    private void supply() {
        ServerPlayer player = queue.size() == 0 ? null : ownerOnline();
        DigitalLink link = network(player);
        if (link != null) {
            Map<Item, Integer> lacks = new LinkedHashMap<>();
            queue.orders().forEach(order -> missing(order).forEach((item, count) -> lacks.merge(item, count, Math::max)));
            supply(player, link, lacks);
        }
    }

    private void supply(ServerPlayer player, DigitalLink link, Map<Item, Integer> missing) {
        ServerLevel at = DigitalNetworks.levelOf(player, link.pos());
        long now = player.getServer().overworld().getGameTime();
        for (Map.Entry<Item, Integer> each : missing.entrySet()) {
            Item item = each.getKey();
            int count = each.getValue();
            int got = (int) DigitalNetworks.extract(player, at, link, item, count);
            if (got > 0) {
                store(new ItemStack(item, got));
            }
            if (got >= count) {
                ordered.remove(item);
                continue;
            }
            boolean makes = DigitalNetworks.craftable(at, link, item);
            Long asked = ordered.get(item);
            boolean open = asked != null && now < asked + ORDER_TICKS
                    && (now < asked + RETRY_TICKS || DigitalNetworks.crafting(at, link, item));
            if (makes && !open) {
                ordered.put(item, now);
                DigitalNetworks.requestCraft(player, at, link, item, count - got);
            }
        }
    }

    /** What the owner's network says to the screen: its kind, and of every slot of the stock how many it holds and whether it can make more. {@code trouble}: what the player has to put right before it works. */
    public record Network(DigitalLink.Kind kind, boolean online, DigitalAccess.Trouble trouble, int[] held, boolean[] craftable) {
        public static final Network NONE = new Network(DigitalLink.Kind.NONE, false, DigitalAccess.Trouble.NONE, new int[STOCK], new boolean[STOCK]);
    }

    public Network look() {
        ServerPlayer player = ownerOnline();
        DigitalLink linked = player == null ? null : ItemSource.linkOf(player);
        if (linked == null || !linked.bound()) {
            return Network.NONE;
        }
        int[] held = new int[STOCK];
        boolean[] craftable = new boolean[STOCK];
        DigitalLink link = network(player);
        if (link != null) {
            ServerLevel at = DigitalNetworks.levelOf(player, link.pos());
            List<Item> items = new ArrayList<>();
            for (PartSlot part : PartSlot.values()) {
                for (int tier = 1; tier <= TIERS; tier++) {
                    items.add(part.item(tier));
                }
            }
            Map<Item, Long> counts = DigitalNetworks.counts(at, link, items);
            for (int i = 0; i < STOCK; i++) {
                held[i] = (int) Math.min(9999L, counts.get(items.get(i)));
                craftable[i] = DigitalNetworks.craftable(at, link, items.get(i));
            }
        }
        return new Network(linked.kind(), link != null, DigitalNetworks.trouble(DigitalNetworks.levelOf(player, linked.pos()), linked), held, craftable);
    }

    // ------------------------------------------------------------------ pipes

    /** What a pipe or hopper on that side reaches: the stock takes parts from every side, and what is finished comes out below. */
    public IItemHandler pipes(@Nullable Direction side) {
        return new IItemHandler() {
            @Override
            public int getSlots() {
                return STOCK + WRIGHT_SLOTS - OUT;
            }

            @Override
            public ItemStack getStackInSlot(int slot) {
                return slot < STOCK ? stock.getStackInSlot(slot) : wrights.getStackInSlot(slot - STOCK + OUT);
            }

            @Override
            public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return slot < STOCK ? stock.insertItem(slot, stack, simulate) : stack;
            }

            @Override
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return slot < STOCK || side != Direction.DOWN ? ItemStack.EMPTY : wrights.extractItem(slot - STOCK + OUT, amount, simulate);
            }

            @Override
            public int getSlotLimit(int slot) {
                return 64;
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return slot < STOCK && stock.isItemValid(slot, stack);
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
        for (ItemStackHandler items : List.of(stock, wrights)) {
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
        }
        spill.clear();
        homeward.clear();
        queue.clear();
        rest();
        AssemblerPlaces.get(server.getServer()).forget(GlobalPos.of(server.dimension(), worldPosition));
        for (ItemStack stack : out) {
            Containers.dropItemStack(server, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), stack);
        }
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, AdvancedAssemblerBlockEntity assembler) {
        int of = assembler.mode == Mode.WORKING ? assembler.ticks() : MOVE_TICKS;
        if (assembler.mode != Mode.IDLE && assembler.elapsed < of - 1) {
            assembler.elapsed++;
        }
    }

    /** Saves, and sends clients the queue and the job. */
    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide) {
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
        tag.put("Wrights", wrights.serializeNBT(registries));
        tag.putInt("Energy", energy.getEnergyStored());
        tag.putInt("Paid", paid);
        if (owner != null) {
            tag.putUUID("Owner", owner);
        }
        ListTag spilled = new ListTag();
        for (ItemStack stack : spill) {
            spilled.add(stack.save(registries));
        }
        tag.put("Spill", spilled);
        ListTag asked = new ListTag();
        ordered.forEach((item, until) -> {
            CompoundTag entry = new CompoundTag();
            entry.put("Item", new ItemStack(item).save(registries));
            entry.putLong("Asked", until);
            asked.add(entry);
        });
        tag.put("Ordered", asked);
    }

    /** The part that clients are sent too. */
    private void saveWork(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putByte("Mode", (byte) mode.ordinal());
        tag.putInt("Elapsed", elapsed);
        tag.putInt("Ticks", ticks);
        tag.putBoolean("Hyper", hyper);
        if (job != null) {
            tag.put("Job", save(job.id(), job.wright(), job.home(), job.target(), registries));
        }
        if (!product.isEmpty()) {
            tag.put("Product", product.save(registries));
        }
        ListTag orders = new ListTag();
        queue.orders().forEach(order -> orders.add(save(order.id(), order.wright(), order.home(), order.target(), registries)));
        tag.put("Queue", orders);
        ListTag home = new ListTag();
        homeward.forEach(each -> home.add(save(each.id(), each.wright(), each.home(), 0, registries)));
        tag.put("Homeward", home);
    }

    private static CompoundTag save(UUID id, @Nullable ItemStack wright, @Nullable Hangar home, int target, HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Id", id);
        tag.putInt("Target", target);
        if (wright != null) {
            tag.put("Wright", wright.save(registries));
        }
        if (home != null) {
            tag.putUUID("Home", home.owner());
            tag.putInt("Kind", home.kind());
            tag.putInt("Index", home.index());
            if (home.placed()) {
                tag.putString("Dim", home.dimension().location().toString());
                tag.put("Pos", NbtUtils.writeBlockPos(home.pos()));
            }
        }
        return tag;
    }

    private static Order load(CompoundTag tag, HolderLookup.Provider registries) {
        ItemStack wright = tag.contains("Wright") ? ItemStack.parseOptional(registries, tag.getCompound("Wright")) : ItemStack.EMPTY;
        Hangar home = null;
        if (tag.hasUUID("Home")) {
            ResourceLocation dimension = tag.contains("Dim") ? ResourceLocation.tryParse(tag.getString("Dim")) : null;
            BlockPos pos = NbtUtils.readBlockPos(tag, "Pos").orElse(null);
            home = dimension != null && pos != null ? Hangar.placed(tag.getUUID("Home"), ResourceKey.create(Registries.DIMENSION, dimension), pos)
                    : Hangar.personal(tag.getUUID("Home"), tag.getInt("Kind"), tag.getInt("Index"));
        }
        return new Order(tag.getUUID("Id"), wright.isEmpty() ? null : wright, home, tag.getInt("Target"));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        mode = Mode.values()[Math.clamp(tag.getByte("Mode"), 0, Mode.values().length - 1)];
        elapsed = tag.getInt("Elapsed");
        ticks = tag.getInt("Ticks");
        hyper = tag.getBoolean("Hyper");
        job = tag.contains("Job") ? load(tag.getCompound("Job"), registries) : null;
        product = tag.contains("Product") ? ItemStack.parseOptional(registries, tag.getCompound("Product")) : ItemStack.EMPTY;
        if (job == null) {
            mode = Mode.IDLE;
        }
        queue.clear();
        for (Tag each : tag.getList("Queue", Tag.TAG_COMPOUND)) {
            queue.add(load((CompoundTag) each, registries));
        }
        homeward.clear();
        for (Tag each : tag.getList("Homeward", Tag.TAG_COMPOUND)) {
            Order order = load((CompoundTag) each, registries);
            if (order.wright() != null && order.home() != null) {
                homeward.add(new Homeward(order.id(), order.wright(), order.home()));
            }
        }
        if (!tag.contains("Stock")) {
            // What clients are sent ends here.
            return;
        }
        stock.deserializeNBT(registries, tag.getCompound("Stock"));
        wrights.deserializeNBT(registries, tag.getCompound("Wrights"));
        energy.set(tag.getInt("Energy"));
        paid = tag.getInt("Paid");
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        spill.clear();
        for (Tag each : tag.getList("Spill", Tag.TAG_COMPOUND)) {
            ItemStack stack = ItemStack.parseOptional(registries, (CompoundTag) each);
            if (!stack.isEmpty()) {
                spill.add(stack);
            }
        }
        ordered.clear();
        for (Tag each : tag.getList("Ordered", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) each;
            ordered.put(ItemStack.parseOptional(registries, entry.getCompound("Item")).getItem(), entry.getLong("Asked"));
        }
    }

    // ------------------------------------------------------------------ the menu

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.wrights.advanced_assembler");
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new AdvancedAssemblerMenu(id, inventory, this);
    }
}
