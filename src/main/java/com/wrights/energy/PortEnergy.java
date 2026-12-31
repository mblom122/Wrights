package com.wrights.energy;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.energy.ComponentEnergyStorage;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.item.ModDataComponents;
import com.wrights.item.ModItems;
import com.wrights.job.BuildJob;
import com.wrights.platform.Nbt;
import com.wrights.platform.Sockets;
import com.wrights.platform.Rollback;

import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

/** Forge Energy for the wrightport that launched a wright. The flying wright does not store any. */
public final class PortEnergy {
    private PortEnergy() {
    }

    /** How much one port stack holds, personal or placed-port: what its Energy Upgrades give. */
    public static int itemCapacity(ItemStack stack) {
        return com.wrights.item.PortUpgrades.energy(com.wrights.item.PortUpgrades.count(stack, com.wrights.item.PortUpgrades.Kind.ENERGY));
    }

    /** ITEM capability for wrightport / personal wrightport stacks. Capacity follows server config. */
    public static IEnergyStorage itemStorage(ItemStack stack) {
        int cap = itemCapacity(stack);
        int rate = WrightsConfig.portEnergyTransfer();
        return new ComponentEnergyStorage(stack, ModDataComponents.PORT_ENERGY.get(), cap, rate, rate) {
            @Override
            public int receiveEnergy(int amount, boolean simulate) {
                int received = super.receiveEnergy(amount, simulate);
                if (!simulate && received > 0) {
                    FusionCore.ignite(stack);
                }
                return received;
            }
        };
    }

    public static int itemStored(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        Integer stored = stack.get(ModDataComponents.PORT_ENERGY.get());
        return stored == null ? 0 : Mth.clamp(stored, 0, itemCapacity(stack));
    }

    public static void writeItem(ItemStack stack, int energy) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        stack.set(ModDataComponents.PORT_ENERGY.get(), Mth.clamp(energy, 0, itemCapacity(stack)));
        FusionCore.ignite(stack);
    }

    /** Always {@code stored / capacity}, including {@code 0 / max} for new and JEI stacks. */
    public static void appendItemTooltip(ItemStack stack, List<Component> tooltip) {
        if (tooltip == null) {
            return;
        }
        int stored = itemStored(stack);
        int capacity = itemCapacity(stack);
        tooltip.add(fePair(stored, capacity));
        FusionCore.State core = FusionCore.state(stack);
        if (core != FusionCore.State.NONE) {
            tooltip.add(FusionCore.line(core, capacity));
        }
    }

    /** Amount + {@code FE} in white for tooltips. */
    public static Component fe(int amount) {
        return Component.literal(format(amount) + " FE").withStyle(ChatFormatting.WHITE);
    }

    /** {@code stored / capacity FE} in white for tooltips. */
    public static Component fePair(int stored, int capacity) {
        return Component.literal(format(stored) + " / " + format(capacity) + " FE").withStyle(ChatFormatting.WHITE);
    }

    /** Lit bars on a wrightport item's charge gauge. */
    public static int itemBars(ItemStack stack) {
        return FusionCore.running(stack) ? EnergyBars.BARS : EnergyBars.lit(itemStored(stack), itemCapacity(stack));
    }

    public static boolean itemBarVisible(ItemStack stack) {
        return itemCapacity(stack) > 0;
    }

    public static int itemBarWidth(ItemStack stack) {
        int capacity = itemCapacity(stack);
        return EnergyBars.itemWidth(FusionCore.running(stack) ? capacity : itemStored(stack), capacity);
    }

    public static int itemBarColor(ItemStack stack) {
        if (FusionCore.running(stack)) {
            return 0xFFFFFFFF;
        }
        int capacity = itemCapacity(stack);
        int stored = itemStored(stack);
        if (capacity <= 0 || stored <= 0) {
            return 0xFF8C1A;
        }
        if (stored * 4L < capacity) {
            return 0xFFC45A2A;
        }
        if (stored * 2L < capacity) {
            return 0xFFE0B060;
        }
        return 0xFF3CFE9A;
    }

    /**
     * Move Forge Energy from other carried batteries into every personal wrightport the player
     * holds or wears. Used while standing on a wireless item charger so the port is not starved
     * when another inventory item keeps winning the charger's single slot each tick.
     */
    public static void fillPersonalPortsFromCarried(Player player) {
        if (player == null) {
            return;
        }
        int rate = WrightsConfig.portEnergyTransfer();
        if (rate <= 0) {
            return;
        }
        fillPersonalPorts(player.getInventory(), player, rate);
        fillPersonalPortsCurios(player, rate);
    }

    private static void fillPersonalPorts(Inventory inventory, Player player, int rate) {
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(ModItems.PERSONAL_WRIGHTPORT.get())) {
                moveIntoPort(player, stack, rate);
            }
        }
    }

    private static void fillPersonalPortsCurios(Player player, int rate) {
        ICuriosItemHandler handler = CuriosApi.getCuriosInventory(player).orElse(null);
        if (handler == null) {
            return;
        }
        for (var stacks : handler.getCurios().values()) {
            IDynamicStackHandler inv = stacks.getStacks();
            for (int slot = 0; slot < inv.getSlots(); slot++) {
                ItemStack stack = inv.getStackInSlot(slot);
                if (stack.is(ModItems.PERSONAL_WRIGHTPORT.get())) {
                    moveIntoPort(player, stack, rate);
                }
            }
        }
    }

    private static void moveIntoPort(Player player, ItemStack destination, int rate) {
        IEnergyStorage dest = Sockets.energy(destination);
        if (dest == null || !dest.canReceive()) {
            return;
        }
        int room = dest.receiveEnergy(rate, true);
        if (room <= 0) {
            return;
        }
        int taken = takeFromOthers(player, destination, room);
        if (taken > 0) {
            dest.receiveEnergy(taken, false);
        }
    }

    private static int takeFromOthers(Player player, ItemStack skip, int need) {
        int left = need;
        left = takeInventoryExcept(player.getInventory(), skip, left);
        if (left > 0) {
            left = takeCuriosExcept(player, skip, left);
        }
        return need - left;
    }

    private static int takeInventoryExcept(Inventory inventory, ItemStack skip, int need) {
        int left = need;
        for (int slot = 0; slot < inventory.getContainerSize() && left > 0; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack == skip || stack.is(ModItems.PERSONAL_WRIGHTPORT.get())) {
                continue;
            }
            left -= pull(stack, left, false);
        }
        return left;
    }

    private static int takeCuriosExcept(Player player, ItemStack skip, int need) {
        ICuriosItemHandler handler = CuriosApi.getCuriosInventory(player).orElse(null);
        if (handler == null) {
            return need;
        }
        int left = need;
        for (var stacks : handler.getCurios().values()) {
            IDynamicStackHandler inv = stacks.getStacks();
            for (int slot = 0; slot < inv.getSlots() && left > 0; slot++) {
                ItemStack stack = inv.getStackInSlot(slot);
                if (stack == skip || stack.is(ModItems.PERSONAL_WRIGHTPORT.get())) {
                    continue;
                }
                left -= pull(stack, left, false);
            }
        }
        return left;
    }

    static String format(int value) {
        return java.text.NumberFormat.getIntegerInstance().format(Math.max(0, value));
    }

    /** Placed-port buffer. A new port starts empty and has to be charged. */
    public static final class Buffer extends EnergyStorage {
        /** Energy Upgrades fitted in the port: they set its size. */
        private int upgrades;
        private final Runnable changed;
        /** Told when wrights are paid from it or give back, instead of {@link #changed}. */
        private final Runnable paid;
        private final Rollback<Integer> rollback = new Rollback<>(() -> energy, before -> energy = before);

        /** Sets the Energy Upgrades the port has; charge over the new size is lost. */
        public void setUpgrades(int upgrades) {
            this.upgrades = Math.max(0, upgrades);
            refresh();
        }

        public Buffer(Runnable changed) {
            this(changed, () -> { });
        }

        public Buffer(Runnable changed, Runnable paid) {
            super(1_000_000, 10_000, 10_000, 0);
            this.changed = changed;
            this.paid = paid;
            refresh();
        }

        // External cables bypass the block entity's consume/refund methods. Mark the chunk
        // dirty even when the transfer does not change the lamp or the six-bar gauge.
        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            refresh();
            if (!simulate) {
                rollback.before();
            }
            int received = super.receiveEnergy(Math.max(0, amount), simulate);
            if (!simulate && received > 0) {
                changed.run();
            }
            return received;
        }

        @Override
        public int extractEnergy(int amount, boolean simulate) {
            refresh();
            if (!simulate) {
                rollback.before();
            }
            int extracted = super.extractEnergy(Math.max(0, amount), simulate);
            if (!simulate && extracted > 0) {
                changed.run();
            }
            return extracted;
        }

        public void load(CompoundTag tag) {
            refresh();
            if (tag != null && tag.contains("Energy")) {
                this.energy = Mth.clamp(Nbt.getInt(tag, "Energy"), 0, this.capacity);
            } else {
                this.energy = 0;
            }
        }

        public void loadAmount(int amount) {
            refresh();
            this.energy = Mth.clamp(amount, 0, this.capacity);
        }

        public void save(CompoundTag tag) {
            refresh();
            tag.putInt("Energy", this.energy);
        }

        public boolean canPay(int cost) {
            refresh();
            return cost <= 0 || this.energy >= cost;
        }

        public boolean consume(int cost) {
            refresh();
            if (cost <= 0) {
                return true;
            }
            if (this.energy < cost) {
                return false;
            }
            this.energy -= cost;
            paid.run();
            return true;
        }

        public void refund(int amount) {
            refresh();
            if (amount <= 0) {
                return;
            }
            this.energy += Math.min(amount, this.capacity - this.energy);
            paid.run();
        }

        public int stored() {
            refresh();
            return this.energy;
        }

        public int limit() {
            refresh();
            return this.capacity;
        }

        private void refresh() {
            int cap = com.wrights.item.PortUpgrades.energy(this.upgrades);
            int rate = WrightsConfig.portEnergyTransfer();
            this.capacity = cap;
            this.maxReceive = rate;
            this.maxExtract = rate;
            if (this.energy > cap) {
                this.energy = cap;
            }
        }
    }

    /**
     * The configured {@code base} cost of one block for this wright's rotor and Power Core; Basic without a hand.
     * Nothing when a Fusion Core pays: every price of a job goes through here, so what costs nothing is
     * never held to {@code personalEnergyRate} or refunded either.
     */
    public static int costFor(ServerPlayer player, BuildJob job, BuildJob.Hand hand, int base) {
        if (base <= 0 || FusionCore.pays(player, job, hand)) {
            return 0;
        }
        return hand == null ? base : hand.energyCost(base);
    }

    public static boolean tryPay(ServerLevel level, ServerPlayer player, BuildJob.Hand hand, int cost) {
        if (cost <= 0) {
            return true;
        }
        if (hand != null && hand.homePort != null) {
            if (level == null || !level.isLoaded(hand.homePort)) {
                return false;
            }
            BlockEntity entity = level.getBlockEntity(hand.homePort);
            if (entity instanceof WrightportBlockEntity port) {
                return port.consumeEnergy(cost);
            }
            return false;
        }
        return player != null && takeFromPlayer(player, cost);
    }

    public static void refund(ServerLevel level, ServerPlayer player, BuildJob.Hand hand, int cost) {
        if (cost <= 0) {
            return;
        }
        if (hand != null && hand.homePort != null && level != null && level.isLoaded(hand.homePort)) {
            BlockEntity entity = level.getBlockEntity(hand.homePort);
            if (entity instanceof WrightportBlockEntity port) {
                port.refundEnergy(cost);
                return;
            }
        }
        if (player != null) {
            giveToPlayer(player, cost);
        }
    }

    /** Whether what pays for this wright holds enough for so many blocks. One that cannot hold that much is enough when full. */
    public static boolean canPay(ServerLevel level, ServerPlayer player, BuildJob.Hand hand, int cost, int blocks) {
        if (cost <= 0) {
            return true;
        }
        long stored;
        long room;
        if (hand.homePort != null) {
            if (level == null || !level.isLoaded(hand.homePort) || !(level.getBlockEntity(hand.homePort) instanceof WrightportBlockEntity port)) {
                return false;
            }
            stored = port.energyStored();
            room = port.energyCapacity();
        } else {
            if (player == null || available(player) < cost) {
                return false;
            }
            CarriedEnergy.Amount carried = CarriedEnergy.of(player);
            stored = carried.stored();
            room = carried.capacity();
        }
        return stored >= Math.max(cost, Math.min(room, (long) cost * blocks));
    }

    /** True when some wright on the job can pay for one more block of the given base cost. */
    public static boolean canFund(ServerLevel level, ServerPlayer player, BuildJob job, int base) {
        if (base <= 0) {
            return true;
        }
        if (job == null || job.hands().isEmpty()) {
            return player != null && (FusionCore.pays(player, job, null) || available(player) >= base);
        }
        for (BuildJob.Hand hand : job.hands()) {
            int cost = costFor(player, job, hand, job.digMode() == null ? base : WrightsConfig.energyCost(job, hand, false, false));
            if (hand.homePort != null) {
                // tryPay never falls back to carried batteries for a docked hand.
                if (level == null || !level.isLoaded(hand.homePort)) {
                    continue;
                }
                BlockEntity entity = level.getBlockEntity(hand.homePort);
                if (entity instanceof WrightportBlockEntity port && port.energyStored() >= cost) {
                    return true;
                }
                continue;
            }
            if (cost <= 0 || player != null && available(player) >= cost) {
                return true;
            }
        }
        return false;
    }

    /**
     * One lump sum from everything the player carries, such as a scan pulse. All of it or none of it.
     * Not held to the per-block rate: a battery that only gives a little per pull is asked again until it is paid.
     */
    public static boolean spend(ServerPlayer player, int cost) {
        if (cost <= 0) {
            return true;
        }
        if (player == null || CarriedEnergy.of(player).stored() < cost) {
            return false;
        }
        int left = cost;
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize() && left > 0; slot++) {
            left -= drain(inventory.getItem(slot), left);
        }
        ICuriosItemHandler handler = left > 0 ? CuriosApi.getCuriosInventory(player).orElse(null) : null;
        if (handler != null) {
            for (var stacks : handler.getCurios().values()) {
                IDynamicStackHandler inv = stacks.getStacks();
                for (int slot = 0; slot < inv.getSlots() && left > 0; slot++) {
                    left -= drain(inv.getStackInSlot(slot), left);
                }
            }
        }
        if (left > 0) {
            // Something reported energy it would not hand over. Put back what was taken.
            giveToPlayer(player, cost - left);
            return false;
        }
        return true;
    }

    private static int drain(ItemStack stack, int need) {
        if (stack == null || stack.isEmpty() || need <= 0) {
            return 0;
        }
        IEnergyStorage energy = Sockets.energy(stack);
        if (energy == null || !energy.canExtract()) {
            return 0;
        }
        int taken = 0;
        while (taken < need) {
            int got = energy.extractEnergy(need - taken, false);
            if (got <= 0) {
                break;
            }
            taken += got;
        }
        return taken;
    }

    private static boolean takeFromPlayer(ServerPlayer player, int cost) {
        int rate = WrightsConfig.personalEnergyRate();
        if (cost > rate || available(player) < cost) {
            return false;
        }
        int left = cost;
        left = pullInventory(player.getInventory(), left, false);
        if (left > 0) {
            left = pullCurios(player, left, false);
        }
        if (left > 0) {
            giveToPlayer(player, cost - left);
            return false;
        }
        return true;
    }

    private static void giveToPlayer(ServerPlayer player, int amount) {
        int left = pushInventory(player.getInventory(), amount);
        if (left > 0) {
            pushCurios(player, left);
        }
    }

    static int available(Player player) {
        int rate = WrightsConfig.personalEnergyRate();
        int remaining = pullInventory(player.getInventory(), rate, true);
        remaining = pullCurios(player, remaining, true);
        return rate - remaining;
    }

    private static int pullInventory(Inventory inventory, int need, boolean simulate) {
        int left = need;
        for (int slot = 0; slot < inventory.getContainerSize() && left > 0; slot++) {
            left -= pull(inventory.getItem(slot), left, simulate);
        }
        return left;
    }

    private static int pushInventory(Inventory inventory, int amount) {
        int left = amount;
        for (int slot = 0; slot < inventory.getContainerSize() && left > 0; slot++) {
            left -= push(inventory.getItem(slot), left);
        }
        return left;
    }

    private static int pullCurios(Player player, int need, boolean simulate) {
        ICuriosItemHandler handler = CuriosApi.getCuriosInventory(player).orElse(null);
        if (handler == null) {
            return need;
        }
        int left = need;
        for (var stacks : handler.getCurios().values()) {
            IDynamicStackHandler inv = stacks.getStacks();
            for (int slot = 0; slot < inv.getSlots() && left > 0; slot++) {
                left -= pull(inv.getStackInSlot(slot), left, simulate);
            }
        }
        return left;
    }

    private static int pushCurios(ServerPlayer player, int amount) {
        ICuriosItemHandler handler = CuriosApi.getCuriosInventory(player).orElse(null);
        if (handler == null) {
            return amount;
        }
        int left = amount;
        for (var stacks : handler.getCurios().values()) {
            IDynamicStackHandler inv = stacks.getStacks();
            for (int slot = 0; slot < inv.getSlots() && left > 0; slot++) {
                left -= push(inv.getStackInSlot(slot), left);
            }
        }
        return left;
    }

    private static int pull(ItemStack stack, int need, boolean simulate) {
        if (stack == null || stack.isEmpty() || need <= 0) {
            return 0;
        }
        IEnergyStorage energy = Sockets.energy(stack);
        if (energy == null) {
            return 0;
        }
        return energy.extractEnergy(need, simulate);
    }

    private static int push(ItemStack stack, int amount) {
        if (stack == null || stack.isEmpty() || amount <= 0) {
            return 0;
        }
        IEnergyStorage energy = Sockets.energy(stack);
        if (energy == null) {
            return 0;
        }
        return energy.receiveEnergy(amount, false);
    }
}
