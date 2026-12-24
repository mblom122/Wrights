package com.wrights.block;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;

import com.wrights.menu.CrystalGrowerMenu;

/** A Crystal Grower: one {@link CrystalGrowth}, and the player whose research it works with. */
public class CrystalGrowerBlockEntity extends BlockEntity implements MenuProvider {
    /** The top of the pad the crystal stands on, in model pixels. */
    public static final float PAD = 5.3F;
    private static final String OWNER = "Owner";
    private static final String ENERGY = "Energy";
    private static final String PORT = "Port";

    @Nullable
    private UUID owner;
    private final GrowerPower power = new GrowerPower(this);
    private final CrystalGrowth crystal = new CrystalGrowth(this, () -> owner, power);
    private final IItemHandler pipes = crystal.pipes();
    private final PortPower ports = new PortPower();
    /** Client side: what the ports beside it do. */
    private PortPower.Ports shownPorts = PortPower.Ports.NONE;

    public CrystalGrowerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CRYSTAL_GROWER.get(), pos, state);
    }

    @Nullable
    public UUID owner() {
        return owner;
    }

    /** One placed by a machine or a command works for the first player to use it. */
    public void claim(Player player) {
        if (owner == null) {
            owner = player.getUUID();
            setChanged();
        }
    }

    public CrystalGrowth crystal() {
        return crystal;
    }

    /** What cables see, from every side. */
    public GrowerPower power() {
        return power;
    }

    /** What the Wrightports beside it do, on either side. */
    public PortPower.Ports ports() {
        return level != null && level.isClientSide ? shownPorts : ports.ports();
    }

    /** What hoppers and pipes see, from every side. */
    public IItemHandler pipes() {
        return pipes;
    }

    /** Whether a crystal stands on it, finished or not, on either side. */
    boolean holdsCrystal() {
        return level != null && (level.isClientSide ? crystal.shownStage(level.getGameTime()) : crystal.stage()) >= 0;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, CrystalGrowerBlockEntity grower) {
        int before = grower.crystal.stage();
        boolean changed = grower.ports.tick(level, pos, grower.owner, grower.power);
        changed |= grower.crystal.tick();
        grower.power.saveSoon();
        int glow = grower.crystal.finished() ? CrystalGrowerBlock.DONE : switch (grower.crystal.state()) {
            case GROWING -> CrystalGrowerBlock.WORKS;
            case NO_POWER -> CrystalGrowerBlock.DARK;
            default -> 0;
        };
        if (state.getValue(CrystalGrowerBlock.GLOW) != glow) {
            level.setBlock(pos, state.setValue(CrystalGrowerBlock.GLOW, glow), Block.UPDATE_CLIENTS);
        }
        if (changed) {
            level.sendBlockUpdated(pos, state, grower.getBlockState(), Block.UPDATE_CLIENTS);
        }
        if (changed || before != grower.crystal.stage()) {
            level.updateNeighbourForOutputSignal(pos, state.getBlock());
        }
    }

    static void clientTick(Level level, BlockPos pos, BlockState state, CrystalGrowerBlockEntity grower) {
        grower.crystal.clientTick(level, Vec3.atLowerCornerOf(pos).add(0.5, PAD / 16.0, 0.5));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) {
            tag.putUUID(OWNER, owner);
        }
        tag.putInt(ENERGY, power.getEnergyStored());
        crystal.save(tag, registries);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID(OWNER) ? tag.getUUID(OWNER) : null;
        power.set(tag.getInt(ENERGY));
        crystal.load(tag, registries);
    }

    /** Only what is seen on it. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        crystal.saveShown(tag);
        tag.putInt(PORT, ports.ports().ordinal());
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        crystal.show(tag, level == null ? 0L : level.getGameTime());
        shownPorts = PortPower.Ports.values()[Math.clamp(tag.getInt(PORT), 0, PortPower.Ports.values().length - 1)];
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket packet, HolderLookup.Provider registries) {
        if (packet.getTag() != null) {
            handleUpdateTag(packet.getTag(), registries);
        }
    }

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new CrystalGrowerMenu(id, inventory, this);
    }
}
