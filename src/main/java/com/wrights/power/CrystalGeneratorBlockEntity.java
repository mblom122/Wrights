package com.wrights.power;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import com.wrights.WrightsConfig;
import com.wrights.block.ModBlockEntities;
import com.wrights.block.ModParticles;
import com.wrights.menu.CrystalGeneratorMenu;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/**
 * A Crystal Generator: one slot of amethyst, the piece that burns now, what it holds, and the player whose Resonance Overdrive
 * research it burns with. It lives in the lower of its two blocks.
 */
public class CrystalGeneratorBlockEntity extends BlockEntity implements MenuProvider, PowerSource {
    /** What it does, for its window. */
    public enum State {
        BURNING, NO_FUEL, FULL, OFF
    }

    public static final int DATA_ENERGY_LOW = 0;
    public static final int DATA_ENERGY_HIGH = 1;
    /** How much of the burning amethyst is left, in thousandths. */
    public static final int DATA_BURN = 2;
    public static final int DATA_OVERDRIVE = 3;
    public static final int DATA_STATE = 4;
    public static final int DATA_COUNT = 5;
    /** Ticks it stays lit after it last made power, so a full buffer that is emptied in sips does not make it flicker. */
    static final int GLOWS = 10;
    /** Ticks between two looks at its owner's research. */
    private static final int LOOK_EVERY = 20;
    /** The middle of the ring, where the crystal floats, in blocks above the foot. */
    public static final float CRYSTAL_HEIGHT = 17.0F / 16.0F;
    /** Degrees the crystal turns in a tick, and how fast it gets there. */
    private static final float SPIN = 2.5F;
    private static final float SPIN_OVERDRIVE = 7.0F;
    private static final float EASE = 0.04F;
    /** Ticks between two hums, and between two sparks. */
    private static final int HUM_EVERY = 70;
    private static final int SPARK_EVERY = 5;
    private static final float HUM_VOLUME = 0.16F;
    /** The second colour of the sparks under Resonance Overdrive: a small violet mote. */
    private static final net.minecraft.core.particles.DustParticleOptions OVERDRIVE_SPARK =
            new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0.78F, 0.61F, 1.0F), 0.6F);
    /** How likely a splinter comes loose from the crystal in a tick. */
    private static final float SPLINTERS = 0.25F;
    private static final float SPLINTERS_OVERDRIVE = 0.45F;
    /** The crystal in model pixels: where it stands, how tall it is, how far its sides are from the middle, and where it narrows. */
    private static final float CRYSTAL_FOOT = 11.6F;
    private static final float CRYSTAL_TALL = 10.9F;
    private static final float CRYSTAL_HALF = 2.3F;
    private static final float CRYSTAL_NARROWS = 0.62F;
    private static final String OWNER = "Owner";
    private static final String ENERGY = "Energy";
    private static final String FUEL = "Fuel";
    private static final String BURN_LEFT = "BurnLeft";
    private static final String BURN_TOTAL = "BurnTotal";

    @Nullable
    private UUID owner;
    private final PowerBuffer buffer = new PowerBuffer(this, () -> WrightsConfig.crystalGeneratorCapacity(overdrive()));
    private final ItemStackHandler fuel = new ItemStackHandler(1) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return CrystalFuel.is(stack);
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    private final IItemHandler pipes = new Pipes();
    /** Forge Energy the amethyst that burns now still holds, and what it held when it was lit. */
    private int burnLeft;
    private int burnTotal;
    /** The owner's research, looked up now and then. Null until the first look. */
    @Nullable
    private Boolean overdrive;
    private int sinceLook;
    private long glowsUntil = Long.MIN_VALUE;
    private State state = State.NO_FUEL;
    // What only the client keeps: how the crystal and the ring turn, and how the crystal glows.
    private float spin;
    private float spinBefore;
    private float speed;
    private float glow;
    private float glowBefore;
    private float ring;
    private float ringBefore;
    private float ringSpeed;

    public CrystalGeneratorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CRYSTAL_GENERATOR.get(), pos, state);
    }

    @Nullable
    public UUID owner() {
        return owner;
    }

    /** One placed by a machine or a command works for the first player to use it. */
    public void claim(Player player) {
        if (owner == null) {
            owner = player.getUUID();
            overdrive = null;
            setChanged();
        }
    }

    @Override
    public PowerBuffer buffer() {
        return buffer;
    }

    /** The fuel slot as the window sees it. */
    public ItemStackHandler fuel() {
        return fuel;
    }

    /** What hoppers and pipes see, from every side of both its blocks: amethyst goes in, nothing comes out. */
    public IItemHandler pipes() {
        return pipes;
    }

    /** Whether its owner has the Resonance Overdrive research, as last looked up. */
    public boolean overdrive() {
        return overdrive != null && overdrive;
    }

    public State state() {
        return state;
    }

    /** Forge Energy the burning amethyst still holds. */
    public int burnLeft() {
        return burnLeft;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, CrystalGeneratorBlockEntity generator) {
        generator.tick(level, pos, state);
    }

    private void tick(Level world, BlockPos pos, BlockState blockState) {
        long now = world.getGameTime();
        if (overdrive == null || ++sinceLook >= LOOK_EVERY) {
            sinceLook = 0;
            overdrive = Research.has(world.getServer(), owner, ResearchNode.RESONANCE_OVERDRIVE);
        }
        boolean over = overdrive;
        int perTick = WrightsConfig.crystalGeneratorPerTick(over);
        ItemStack stack = fuel.getStackInSlot(0);
        int shards = CrystalFuel.shards(stack);
        int fuelEnergy = CrystalFuel.energy(shards, WrightsConfig.crystalGeneratorPerShard(over));
        CoalBurn.Step step = CoalBurn.tick(burnLeft, shards > 0 ? stack.getCount() : 0, fuelEnergy, perTick, buffer.room());
        if (step.lit()) {
            ItemStack next = stack.copy();
            next.shrink(1);
            fuel.setStackInSlot(0, next);
            burnTotal = fuelEnergy;
            world.updateNeighbourForOutputSignal(pos, blockState.getBlock());
        }
        if (step.left() != burnLeft || step.lit()) {
            burnLeft = step.left();
            setChanged();
        }
        buffer.add(step.made());
        if (step.made() > 0) {
            glowsUntil = now + GLOWS;
        }
        state = perTick <= 0 ? State.OFF : step.made() > 0 ? State.BURNING : burnLeft > 0 || shards > 0 ? State.FULL : State.NO_FUEL;
        // It hands power on from both its blocks.
        PowerShare.tick(world, buffer, pos, pos.above());
        buffer.saveSoon();
        boolean lit = now < glowsUntil;
        if (blockState.getValue(CrystalGeneratorBlock.LIT) != lit || blockState.getValue(CrystalGeneratorBlock.OVERDRIVE) != over) {
            world.setBlock(pos, blockState.setValue(CrystalGeneratorBlock.LIT, lit).setValue(CrystalGeneratorBlock.OVERDRIVE, over), Block.UPDATE_CLIENTS);
            BlockState upper = world.getBlockState(pos.above());
            if (upper.is(blockState.getBlock()) && CrystalGeneratorBlock.isUpper(upper)) {
                world.setBlock(pos.above(), upper.setValue(CrystalGeneratorBlock.LIT, lit).setValue(CrystalGeneratorBlock.OVERDRIVE, over), Block.UPDATE_CLIENTS);
            }
        }
    }

    // ------------------------------------------------------------------ what the client shows

    public static void clientTick(Level level, BlockPos pos, BlockState state, CrystalGeneratorBlockEntity generator) {
        generator.show(level, pos, state);
    }

    private void show(Level world, BlockPos pos, BlockState blockState) {
        boolean lit = blockState.getValue(CrystalGeneratorBlock.LIT);
        boolean over = lit && blockState.getValue(CrystalGeneratorBlock.OVERDRIVE);
        float wanted = !lit ? 0.0F : over ? SPIN_OVERDRIVE : SPIN;
        speed += (wanted - speed) * EASE;
        spinBefore = spin;
        spin += speed;
        if (spin >= 360.0F) {
            spin -= 360.0F;
            spinBefore -= 360.0F;
        }
        glowBefore = glow;
        glow += ((lit ? 1.0F : 0.0F) - glow) * EASE * 2.0F;
        ringSpeed = RingTurn.speed(ring, ringSpeed, lit, over, world.getGameTime());
        ringBefore = ring;
        ring += ringSpeed;
        if (ring >= 360.0F) {
            ring -= 360.0F;
            ringBefore -= 360.0F;
        }
        if (!lit) {
            return;
        }
        splinter(world, pos, over);
        long now = world.getGameTime() + (pos.asLong() & 63);
        if (now % HUM_EVERY == 0) {
            world.playLocalSound(pos.getX() + 0.5, pos.getY() + CRYSTAL_HEIGHT, pos.getZ() + 0.5, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS,
                    over ? HUM_VOLUME * 1.5F : HUM_VOLUME, over ? 1.05F : 0.75F, false);
        }
        if (now % (over ? SPARK_EVERY / 2 : SPARK_EVERY) == 0) {
            var random = world.random;
            double x = pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.5;
            double y = pos.getY() + CRYSTAL_HEIGHT + (random.nextDouble() - 0.5) * 0.5;
            double z = pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.3;
            world.addParticle(over && random.nextBoolean() ? OVERDRIVE_SPARK : ParticleTypes.ELECTRIC_SPARK, x, y, z, 0.0, 0.01, 0.0);
        }
    }

    /** Now and then a splinter comes loose from the side of the burning crystal and drifts out and up. More under Resonance Overdrive. */
    private void splinter(Level world, BlockPos pos, boolean over) {
        var random = world.random;
        if (random.nextFloat() >= (over ? SPLINTERS_OVERDRIVE : SPLINTERS)) {
            return;
        }
        double angle = random.nextDouble() * Math.PI * 2.0;
        double up = random.nextDouble();
        double wide = (up < CRYSTAL_NARROWS ? CRYSTAL_HALF : CRYSTAL_HALF * (1.0 - 0.8 * (up - CRYSTAL_NARROWS) / (1.0 - CRYSTAL_NARROWS))) / 16.0;
        double out = over ? 0.016 : 0.011;
        world.addParticle(ModParticles.CRYSTAL_SPLINTER.get(), pos.getX() + 0.5 + Math.cos(angle) * wide, pos.getY() + (CRYSTAL_FOOT + 0.4 + up * (CRYSTAL_TALL - 0.6)) / 16.0,
                pos.getZ() + 0.5 + Math.sin(angle) * wide, Math.cos(angle) * out, 0.008 + random.nextDouble() * 0.01, Math.sin(angle) * out);
    }

    /** Degrees the ring has turned round the crystal, the other way than the crystal turns. */
    public float ring(float partialTick) {
        return ringBefore + (ring - ringBefore) * partialTick;
    }

    /** Degrees the crystal has turned. */
    public float spin(float partialTick) {
        return spinBefore + (spin - spinBefore) * partialTick;
    }

    /** 0 while it is still, to 1 when it burns. */
    public float glow(float partialTick) {
        return glowBefore + (glow - glowBefore) * partialTick;
    }

    /** What its window is told. */
    public ContainerData data() {
        return new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case DATA_ENERGY_LOW -> buffer.getEnergyStored() & 0x7FFF;
                    case DATA_ENERGY_HIGH -> buffer.getEnergyStored() >> 15;
                    case DATA_BURN -> burnTotal <= 0 ? 0 : (int) Math.clamp((long) burnLeft * 1000 / burnTotal, 0, 1000);
                    case DATA_OVERDRIVE -> overdrive() ? 1 : 0;
                    case DATA_STATE -> state.ordinal();
                    default -> 0;
                };
            }

            @Override
            public void set(int index, int value) {
            }

            @Override
            public int getCount() {
                return DATA_COUNT;
            }
        };
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) {
            tag.putUUID(OWNER, owner);
        }
        tag.putInt(ENERGY, buffer.getEnergyStored());
        tag.put(FUEL, fuel.serializeNBT(registries));
        tag.putInt(BURN_LEFT, burnLeft);
        tag.putInt(BURN_TOTAL, burnTotal);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID(OWNER) ? tag.getUUID(OWNER) : null;
        if (tag.contains(FUEL)) {
            fuel.deserializeNBT(registries, tag.getCompound(FUEL));
        }
        burnLeft = Math.max(0, tag.getInt(BURN_LEFT));
        burnTotal = Math.max(burnLeft, tag.getInt(BURN_TOTAL));
        buffer.set(tag.getInt(ENERGY));
        overdrive = null;
    }

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new CrystalGeneratorMenu(id, inventory, this);
    }

    /** The fuel slot for hoppers and pipes. */
    private final class Pipes implements IItemHandler {
        @Override
        public int getSlots() {
            return 1;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return fuel.getStackInSlot(slot);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return fuel.insertItem(slot, stack, simulate);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int slot) {
            return fuel.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return fuel.isItemValid(slot, stack);
        }
    }
}
