package com.wrights.block;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.wrights.drone.Swarm;
import com.wrights.energy.PortEnergy;
import com.wrights.entity.DroneEntity;
import com.wrights.item.ModItems;
import com.wrights.item.PortItems;
import com.wrights.item.PortUpgrades;
import com.wrights.menu.WrightportMenu;
import com.wrights.platform.Nbt;
import com.wrights.platform.Players;
import com.wrights.schematic.SchematicLibrary;

public class WrightportBlockEntity extends BlockEntity implements MenuProvider {
    /** Written on every save since ports took upgrades. A save without it is from when ports had tiers. */
    private static final int UPGRADE_LAYOUT = 2;
    private final SimpleContainer items = new SimpleContainer(1);
    /** Generator modules, fuel and upgrades, laid out like a personal wrightport's ({@link PortItems}). */
    private final SimpleContainer modules = new SimpleContainer(PortItems.SIZE);
    /** Energy and Wright Bay Upgrades in {@link #modules}, as last counted. */
    private boolean loading;
    private int energyUpgrades;
    private int bayUpgrades;
    private int burnLeft;
    private int burnTotal;
    /** Client-only lid. 0 closed, 1 open. Not saved. */
    private float hatch;
    private float hatchPrev;
    private int hatchHold;
    /** Last result of the wright scan above the port. Client-only. */
    private boolean traffic;
    /** Corner lamps. Red until the server has looked at the crew. */
    private int lamp = WrightportLamp.RED;
    private final PortEnergy.Buffer energy = new PortEnergy.Buffer(this::setChanged, this::jobChanged);
    /** Gauge the client last heard about. Server-only, not saved. */
    private int syncedBars = -1;
    private int toldEnergy;
    /** Player who placed this port. Their stored wrights share one limit. */
    private UUID owner;
    private String ownerName = "";
    /** Short name chosen for this port. Blank keeps the plain Wrightport label. */
    private String label = "";
    /** Container this port's wrights may pull from. It has to stay inside the port boundary. */
    private BlockPos supplyChest;
    /** Which storage the player picked for this port, or null when they picked nothing. */
    @org.jetbrains.annotations.Nullable
    private com.wrights.logistics.PortStorage.Choice storage;
    /** Whether it works with the owner's other ports whose areas meet its own. */
    private boolean joins = true;

    public WrightportBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WRIGHTPORT.get(), pos, state);
        items.addListener(ignored -> {
            if (!loading) {
                jobChanged();
            }
        });
        modules.addListener(ignored -> {
            if (!loading) {
                setChanged();
                countUpgrades();
            }
        });
        energy.setUpgrades(0);
    }

    /** Wrights came, went or were paid for: this has to be saved together with the jobs. */
    private void jobChanged() {
        setChanged();
        com.wrights.job.JobSaves.changed(this);
    }

    public Swarm swarm() {
        return Swarm.from(items.getItem(0)).withBays(PortUpgrades.bays(bayUpgrades));
    }

    /** Upgrades of a kind fitted in this port. */
    public int upgrades(PortUpgrades.Kind kind) {
        return kind == PortUpgrades.Kind.ENERGY ? energyUpgrades : bayUpgrades;
    }

    /** Recounts the upgrades after the slots changed: the energy store and the bays follow them. */
    private void countUpgrades() {
        net.minecraft.core.NonNullList<ItemStack> list = moduleList();
        int energyNow = PortUpgrades.count(list, PortUpgrades.Kind.ENERGY);
        int baysNow = PortUpgrades.count(list, PortUpgrades.Kind.BAYS);
        if (energyNow == energyUpgrades && baysNow == bayUpgrades) {
            return;
        }
        energyUpgrades = energyNow;
        bayUpgrades = baysNow;
        energy.setUpgrades(energyNow);
        setChanged();
        remember();
        sync();
    }

    /** Module slots 0..2, the fuel slot and the upgrade slots, see {@link PortItems}. */
    public SimpleContainer modules() {
        return modules;
    }

    public int moduleSlots() {
        return PortItems.MODULE_SLOTS;
    }

    public int burnLeft() {
        return burnLeft;
    }

    public int burnTotal() {
        return burnTotal;
    }

    public void setBurn(int left, int total) {
        if (left != burnLeft || total != burnTotal) {
            burnLeft = Math.max(0, left);
            burnTotal = Math.max(0, total);
            setChanged();
        }
    }

    /** The modules and fuel as a list, as a port item keeps them. */
    public net.minecraft.core.NonNullList<ItemStack> moduleList() {
        net.minecraft.core.NonNullList<ItemStack> list = net.minecraft.core.NonNullList.withSize(modules.getContainerSize(), ItemStack.EMPTY);
        for (int i = 0; i < list.size(); i++) {
            list.set(i, modules.getItem(i).copy());
        }
        return list;
    }

    /** Copies the modules, fuel and upgrades onto a port item (dropped, picked). */
    public void saveExtrasToItem(ItemStack stack) {
        PortItems.write(stack, moduleList());
    }

    /** Takes the modules, fuel and upgrades from a placed port item. An item from when ports had tiers brings the upgrades its tier stood for. */
    public void loadExtrasFromItem(ItemStack stack) {
        ItemStack copy = stack.copy();
        PortUpgrades.migrate(copy);
        net.minecraft.core.NonNullList<ItemStack> list = PortItems.read(copy);
        for (int i = 0; i < Math.min(list.size(), modules.getContainerSize()); i++) {
            modules.setItem(i, list.get(i).copy());
        }
    }

    public void setSwarm(Swarm swarm) {
        if (level instanceof ServerLevel server) {
            com.wrights.drone.MoveLog.changing(server, worldPosition, swarm(), swarm);
        }
        ItemStack stack = items.getItem(0);
        if (stack.isEmpty()) {
            stack = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
            items.setItem(0, stack);
        }
        Swarm.write(stack, swarm);
        items.setChanged();
        refreshLamp();
        remember();
        sync();
    }

    public UUID owner() {
        return owner;
    }

    public String ownerName() {
        return ownerName == null ? "" : ownerName;
    }

    public void assignOwner(UUID owner) {
        assignOwner(owner, null);
    }

    public void assignOwner(UUID owner, String name) {
        if (owner == null) {
            return;
        }
        this.owner = owner;
        if (name != null && !name.isBlank()) {
            this.ownerName = name;
        }
        setChanged();
        remember();
        sync();
    }

    public String label() {
        return label == null ? "" : label;
    }

    public BlockPos supplyChest() {
        return supplyChest;
    }

    public void setSupplyChest(BlockPos pos) {
        this.supplyChest = pos == null ? null : pos.immutable();
        setChanged();
        sync();
    }

    /** Which storage this port uses: what the player picked, else its chest alone when it is bound to one, else everything. */
    public com.wrights.logistics.PortStorage.Choice storage() {
        return com.wrights.logistics.PortStorage.Choice.of(storage, supplyChest != null);
    }

    /** What the player ticked, which stays when a chest is bound. Null when they have not touched the ticks. */
    @org.jetbrains.annotations.Nullable
    public com.wrights.logistics.PortStorage.Choice pickedStorage() {
        return storage;
    }

    public void setStorage(@org.jetbrains.annotations.Nullable com.wrights.logistics.PortStorage.Choice picked) {
        storage = picked;
        setChanged();
        sync();
    }

    public boolean joins() {
        return joins;
    }

    public void setJoins(boolean joins) {
        if (this.joins != joins) {
            this.joins = joins;
            setChanged();
            remember();
            sync();
        }
    }

    public void setLabel(String name) {
        String next = cleanLabel(name);
        if (next.equals(label())) {
            return;
        }
        this.label = next;
        setChanged();
        remember();
        sync();
    }

    public Component title() {
        return titled(label());
    }

    public static Component titled(String name) {
        if (name == null || name.isBlank()) {
            return Component.translatable("block.wrights.wrightport");
        }
        return Component.translatable("block.wrights.wrightport.named", name);
    }

    public static String cleanLabel(String raw) {
        return com.wrights.drone.Swarm.cleanName(raw);
    }

    public Component ownerLabel() {
        if (owner == null) {
            return Component.translatable("block.wrights.wrightport.no_owner");
        }
        String name = ownerName();
        if (name.isBlank()) {
            name = owner.toString().substring(0, 8);
        }
        return Component.translatable("block.wrights.wrightport.owner", name);
    }

    private void remember() {
        if (level instanceof ServerLevel server) {
            Swarm swarm = swarm();
            com.wrights.drone.WrightLedger.get(server.getServer()).remember(owner, server.dimension(), worldPosition, swarm.units().size(), label(), swarm.slots(), joins);
        }
    }

    public int lampColor() {
        return lamp;
    }

    public SimpleContainer items() {
        return items;
    }

    /**
     * Opens when a wright is about one second from the roof door — not the whole tall spawn column.
     * Hold covers the few ticks between scans.
     */
    private static final double HATCH_OPEN_RANGE = 3.0D;

    /** Client only: a wright goes through right now, so the roof opens fast. */
    public void openHatch() {
        this.hatchHold = 16;
        this.hatchFast = true;
    }

    public void animateHatch() {
        this.hatchPrev = this.hatch;
        Level level = this.level;
        // The scan is the costly part, so look every few ticks. The hold below covers the gap.
        if (level == null) {
            this.traffic = false;
        } else if (((level.getGameTime() + this.worldPosition.asLong()) & 3L) == 0L) {
            BlockPos pos = this.worldPosition;
            Vec3 door = com.wrights.drone.WrightHomes.doorApproach(pos);
            double range = HATCH_OPEN_RANGE;
            double rangeSqr = range * range;
            AABB box = new AABB(
                    door.x - range, door.y - range, door.z - range,
                    door.x + range, door.y + range, door.z + range);
            this.traffic = !level.getEntitiesOfClass(DroneEntity.class, box,
                    drone -> drone.isAlive() && drone.position().distanceToSqr(door) <= rangeSqr).isEmpty();
        }
        boolean traffic = this.traffic;
        if (traffic) {
            this.hatchHold = 16;
        } else if (this.hatchHold > 0) {
            this.hatchHold--;
        }
        float target = traffic || this.hatchHold > 0 ? 1.0F : 0.0F;
        // Slow enough that the staggered blades read as a spiral.
        if (this.hatch < target) {
            this.hatch = Math.min(target, this.hatch + (this.hatchFast ? 0.25F : 0.09F));
        } else if (this.hatch > target) {
            this.hatch = Math.max(target, this.hatch - 0.06F);
            this.hatchFast = false;
        }
    }

    private boolean hatchFast;

    public float hatchOpen(float partialTick) {
        return Mth.lerp(partialTick, this.hatchPrev, this.hatch);
    }

    /** Keeps the antenna lamp in step with the crew and any job they are on. */
    public void tickLamp() {
        Level level = this.level;
        if (level == null || ((level.getGameTime() + this.worldPosition.hashCode()) & 7L) != 0L) {
            return;
        }
        restoreTop(level);
        if (level instanceof ServerLevel server) {
            // This runs every eighth tick: solar and fuel modules make eight ticks' worth.
            com.wrights.energy.BlockPortGenerators.run(server, this, 8);
        }
        int previous = this.lamp;
        refreshLamp();
        // Cables charge the buffer without telling the port, so the gauge is checked here.
        int bars = energyBars();
        // A port that runs down stops with a little left, too little for a block. That is told too, long before the next bar,
        // but only when a wright of it can work and could not before, or the other way round.
        int stored = energy.stored();
        boolean low = stored != toldEnergy && com.wrights.energy.WrightPower.differs(swarm(), stored, toldEnergy);
        if (previous != this.lamp || bars != this.syncedBars || low) {
            this.syncedBars = bars;
            sync();
        }
    }

    /** The energy the players' screens know of. On the same side of the price of a block for each wright, so they know which of them can work. */
    public int toldEnergy() {
        return toldEnergy;
    }

    /** Lit bars on the tower's charge gauge. */
    public int energyBars() {
        return com.wrights.energy.EnergyBars.lit(energy.stored(), energy.limit());
    }

    /** Ports placed before the tower was two blocks tall have no top half. Add it once the space is free. */
    private void restoreTop(Level level) {
        BlockState state = getBlockState();
        if (level.isClientSide() || !state.hasProperty(WrightportBlock.HALF) || WrightportBlock.isUpper(state)) {
            return;
        }
        BlockPos above = this.worldPosition.above();
        if (level.isInWorldBounds(above) && level.getBlockState(above).isAir()) {
            level.setBlock(above, state.setValue(WrightportBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
        }
    }

    private void refreshLamp() {
        Level level = this.level;
        if (level == null || level.isClientSide() || level.getServer() == null) {
            return;
        }
        Swarm swarm = swarm();
        boolean starved = energy.getEnergyStored() <= 0 && !swarm.units().isEmpty();
        var server = level.getServer();
        int next = WrightportLamp.color(swarm,
                id -> SchematicLibrary.get(server).busyForLamp(server.getTickCount(), id), starved);
        if (next != this.lamp) {
            this.lamp = next;
            setChanged();
        }
    }

    private void sync() {
        if (level instanceof ServerLevel server) {
            this.toldEnergy = energy.stored();
            server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public Component getDisplayName() {
        return title();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        if (items.getItem(0).isEmpty()) {
            setSwarm(Swarm.EMPTY);
        }
        return new WrightportMenu(id, inventory, this.getBlockPos());
    }

    /** Here and not where the block is clicked: a spectator's click opens the screen without the block. */
    @Override
    public void writeClientSideData(AbstractContainerMenu menu, net.minecraft.network.RegistryFriendlyByteBuf buffer) {
        buffer.writeBlockPos(getBlockPos());
    }

    public PortEnergy.Buffer energyStorage() {
        return energy;
    }

    public int energyStored() {
        return energy.stored();
    }

    public int energyCapacity() {
        return energy.limit();
    }

    public boolean consumeEnergy(int cost) {
        boolean wasEmpty = energy.getEnergyStored() <= 0;
        if (!energy.consume(cost)) {
            return false;
        }
        setChanged();
        if (!wasEmpty && energy.getEnergyStored() <= 0) {
            refreshLamp();
            sync();
        }
        return true;
    }

    public void refundEnergy(int amount) {
        boolean wasEmpty = energy.getEnergyStored() <= 0;
        energy.refund(amount);
        setChanged();
        if (wasEmpty && energy.getEnergyStored() > 0) {
            refreshLamp();
            sync();
        }
    }

    /** Copy the buffer into a dropped / picked wrightport item. */
    public void saveEnergyToItem(ItemStack stack) {
        PortEnergy.writeItem(stack, energy.stored());
    }

    /** Restore the buffer from a placed wrightport item (empty craft / JEI = 0). */
    public void loadEnergyFromItem(ItemStack stack) {
        energy.loadAmount(PortEnergy.itemStored(stack));
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("Wrights", items.createTag(registries));
        tag.putInt("Lamp", lamp);
        if (owner != null) {
            Nbt.putUUID(tag, "Owner", owner);
            if (!ownerName().isBlank()) {
                tag.putString("OwnerName", ownerName);
            }
        }
        if (!label().isBlank()) {
            tag.putString("Label", label());
        }
        if (supplyChest != null) {
            tag.put("SupplyChest", Nbt.writeBlockPos(supplyChest));
        }
        if (storage != null) {
            tag.putString("Storage", storage.id());
        }
        if (!joins) {
            tag.putBoolean("Alone", true);
        }
        energy.save(tag);
        tag.putInt("PortLayout", UPGRADE_LAYOUT);
        CompoundTag held = new CompoundTag();
        net.minecraft.world.ContainerHelper.saveAllItems(held, moduleList(), registries);
        tag.put("Modules", held);
        if (burnLeft > 0) {
            tag.putInt("BurnLeft", burnLeft);
            tag.putInt("BurnTotal", burnTotal);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        // Both disk loads and full client updates replace the entire contents.
        // A listener during the loop would publish a half-restored port.
        loading = true;
        try {
            readContents(tag, registries);
        } finally {
            loading = false;
        }
    }

    private void readContents(CompoundTag tag, HolderLookup.Provider registries) {
        items.fromTag(Nbt.getList(tag, "Wrights", Tag.TAG_COMPOUND), registries);
        lamp = tag.contains("Lamp") ? Nbt.getInt(tag, "Lamp") : WrightportLamp.RED;
        owner = Nbt.hasUUID(tag, "Owner") ? Nbt.getUUID(tag, "Owner") : null;
        ownerName = owner == null ? "" : Nbt.getString(tag, "OwnerName");
        label = tag.contains("Label") ? cleanLabel(Nbt.getString(tag, "Label")) : "";
        supplyChest = tag.contains("SupplyChest") ? Nbt.readBlockPos(tag, "SupplyChest").orElse(null) : null;
        storage = com.wrights.logistics.PortStorage.Choice.byId(Nbt.getString(tag, "Storage"));
        joins = !Nbt.getBoolean(tag, "Alone");
        net.minecraft.core.NonNullList<ItemStack> held = net.minecraft.core.NonNullList.withSize(modules.getContainerSize(), ItemStack.EMPTY);
        if (Nbt.contains(tag, "Modules", Tag.TAG_COMPOUND)) {
            net.minecraft.world.ContainerHelper.loadAllItems(Nbt.getCompound(tag, "Modules"), held, registries);
        }
        if (Nbt.getInt(tag, "PortLayout") < UPGRADE_LAYOUT) {
            // Saved when ports had tiers (none written: from before tiers, so the top one). The tier becomes upgrades.
            int tier = tag.contains("Tier") ? Nbt.getInt(tag, "Tier") : 3;
            for (PortUpgrades.Kind kind : PortUpgrades.Kind.values()) {
                int add = PortUpgrades.fromTier(tier, kind, false);
                if (add > 0) {
                    held.set(kind.slot(), new ItemStack(com.wrights.item.PortUpgradeItem.item(kind),
                            Math.min(PortUpgrades.MAX, PortUpgrades.count(held, kind) + add)));
                }
            }
        }
        for (int i = 0; i < held.size(); i++) {
            modules.setItem(i, held.get(i));
        }
        energyUpgrades = PortUpgrades.count(held, PortUpgrades.Kind.ENERGY);
        bayUpgrades = PortUpgrades.count(held, PortUpgrades.Kind.BAYS);
        energy.setUpgrades(energyUpgrades);
        burnLeft = Math.max(0, Nbt.getInt(tag, "BurnLeft"));
        burnTotal = Math.max(burnLeft, Nbt.getInt(tag, "BurnTotal"));
        energy.load(tag);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        remember();
        resolveOwnerName();
        if (level instanceof ServerLevel server) {
            com.wrights.logistics.StorageNets.portLoaded(server, worldPosition);
        }
    }

    private void resolveOwnerName() {
        if (owner == null || !ownerName().isBlank() || !(level instanceof ServerLevel server) || server.getServer() == null) {
            return;
        }
        var online = server.getServer().getPlayerList().getPlayer(owner);
        if (online != null) {
            assignOwner(owner, Players.name(online.getGameProfile()));
            return;
        }
        server.getServer().getProfileCache().get(owner).ifPresent(profile -> {
            if (Players.name(profile) != null && !Players.name(profile).isBlank()) {
                assignOwner(owner, Players.name(profile));
            }
        });
    }

    /** Lamp updates reuse this packet. It has to carry the crew, or the client forgets who is in the port. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registries);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket packet, HolderLookup.Provider registries) {
        CompoundTag tag = packet.getTag();
        if (tag != null) {
            handleUpdateTag(tag, registries);
        }
        if (this.level != null) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }
}
