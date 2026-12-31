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
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import com.wrights.WrightsConfig;
import com.wrights.block.ModBlockEntities;
import com.wrights.block.ModParticles;
import com.wrights.item.ModItems;
import com.wrights.menu.CrystalGeneratorMenu;
import com.wrights.platform.Nbt;
import com.wrights.platform.Stacks;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.platform.SavedBlockEntity;
import com.wrights.platform.KeptItems;

/**
 * A Crystal Generator: one slot of amethyst or Resonance Crystals, the piece that burns now, what it holds, a slot for
 * the Overdrive Core that may be fitted to it, a slot to charge an item in, and the player whose Resonance Overdrive research it burns with ({@link CrystalLevels}). It lives in
 * the lower of its two blocks.
 */
public class CrystalGeneratorBlockEntity extends SavedBlockEntity implements MenuProvider, PowerSource {
    /** What it does, for its window. */
    public enum State {
        BURNING, NO_FUEL, FULL, OFF
    }

    public static final int DATA_ENERGY_LOW = 0;
    public static final int DATA_ENERGY_HIGH = 1;
    /** How much of the burning fuel is left, in thousandths. */
    public static final int DATA_BURN = 2;
    /** Its level of Resonance Overdrive, 0 to 3. */
    public static final int DATA_LEVEL = 3;
    public static final int DATA_STATE = 4;
    /** The fuel that burns, as {@link CrystalFuel.Kind#number}. */
    public static final int DATA_FUEL = 5;
    /** Whole seconds the burning fuel has left at full speed. */
    public static final int DATA_SECONDS = 6;
    /** {@link #FLAG_CORE} and {@link #FLAG_THIRD}. */
    public static final int DATA_FLAGS = 7;
    public static final int DATA_COUNT = 8;
    /** An Overdrive Core is fitted. */
    public static final int FLAG_CORE = 1;
    /** Its owner has Resonance Overdrive III, which does nothing without the core. */
    public static final int FLAG_THIRD = 2;
    /** Ticks it stays lit after it last made power, so a full buffer that is emptied in sips does not make it flicker. */
    static final int GLOWS = 10;
    /** Ticks between two looks at its owner's research. */
    private static final int LOOK_EVERY = 20;
    /** The middle of the ring, where the crystal floats, in blocks above the foot. */
    public static final float CRYSTAL_HEIGHT = 17.0F / 16.0F;
    /** How fast its glow comes and goes. */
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
    /** The halo an Overdrive Core brings: degrees it turns in a tick at rest, while it burns, and under Resonance Overdrive; how high it hangs and how wide it is, in blocks. */
    private static final float HALO_REST = 0.7F;
    private static final float HALO_LIT = 4.5F;
    private static final float HALO_OVERDRIVE = 8.0F;
    public static final float HALO_HEIGHT = 21.95F / 16.0F;
    public static final float HALO_RADIUS = 5.75F / 16.0F;
    private static final float SPLINTERS_OVERDRIVE = 0.45F;
    /** Where a splinter that comes loose stops narrowing with the fuel it comes from. */
    private static final float NARROWS = 0.62F;
    private static final String OWNER = "Owner";
    private static final String ENERGY = "Energy";
    private static final String FUEL = "Fuel";
    private static final String BURN_LEFT = "BurnLeft";
    private static final String BURN_TOTAL = "BurnTotal";
    private static final String BURNING = "Burning";
    private static final String CORE = "OverdriveCore";
    /** The core itself, beside the older mark that there is one. */
    private static final String CORE_ITEM = "CoreItem";
    private static final String SHOWN = "Shown";

    @Nullable
    private UUID owner;
    private final PowerBuffer buffer = new PowerBuffer(this, () -> CrystalLevels.capacity(level()));
    private final KeptItems fuel = new KeptItems(1) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return CrystalFuel.is(stack);
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    private final ChargeSlot charging = new ChargeSlot(this::setChanged);
    /** Holds the Overdrive Core. Everything the core does follows this slot. */
    private final MachineSlot coreSlot = new MachineSlot(CrystalGeneratorBlockEntity::isCore, this::coreChanged);
    private final IItemHandler pipes = new Pipes();
    /** Forge Energy the fuel that burns now still holds, and what it held when it was lit. */
    private long burnLeft;
    private long burnTotal;
    /** The fuel that burns now. Null when none does. */
    @Nullable
    private CrystalFuel.Kind burning;
    /** Whether the core slot held a core when it was last looked at. */
    private boolean fitted;
    /** Its level from the owner's research and the core, looked up now and then. Below 0 until the first look. */
    private int overdriveLevel = -1;
    private boolean first;
    private boolean second;
    private boolean third;
    private int sinceLook;
    /** What stands on its pedestal: the fuel that burns, or else the next in the slot. The clients are told when it changes. */
    @Nullable
    private CrystalFuel.Kind shown;
    private long glowsUntil = Long.MIN_VALUE;
    private State state = State.NO_FUEL;
    // What only the client keeps: how the ring turns, and how the fuel glows. The fuel itself stands still.
    private float glow;
    private float glowBefore;
    private float ring;
    private float ringBefore;
    private float ringSpeed;
    private float halo;
    private float haloBefore;
    private float haloSpeed = HALO_REST;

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
            overdriveLevel = -1;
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

    /** The slot an item is charged in. Hoppers and pipes do not see it. */
    public ChargeSlot charging() {
        return charging;
    }

    /** The slot of the Overdrive Core. Hoppers and pipes do not see it. */
    public MachineSlot coreSlot() {
        return coreSlot;
    }

    public static boolean isCore(ItemStack stack) {
        return stack.is(ModItems.OVERDRIVE_CORE.get());
    }

    /** What hoppers and pipes see, from every side of both its blocks: fuel goes in, nothing comes out. */
    public IItemHandler pipes() {
        return pipes;
    }

    /** Its level of Resonance Overdrive, 0 to 3, as last looked up. */
    public int level() {
        return Math.max(0, overdriveLevel);
    }

    /** Whether it burns with any level of Resonance Overdrive. */
    public boolean overdrive() {
        return level() > 0;
    }

    /** Whether an Overdrive Core is fitted. */
    public boolean core() {
        return !coreSlot.item().isEmpty();
    }

    /** Fits an Overdrive Core. False when it has one already. */
    public boolean fitCore() {
        return fitCore(new ItemStack(ModItems.OVERDRIVE_CORE.get()));
    }

    /** The same with that very core, one of the stack. The stack itself is left as it is. */
    public boolean fitCore(ItemStack stack) {
        return coreSlot.insertItem(0, stack.copyWithCount(1), false).isEmpty();
    }

    /** A core went in or came out, by hand or in the window: its level, its look and what burns follow at once. */
    private void coreChanged() {
        setChanged();
        boolean now = core();
        if (now == fitted) {
            return;
        }
        fitted = now;
        overdriveLevel = -1;
        if (level == null || level.isClientSide()) {
            return;
        }
        // At once, so its window and its next tick agree.
        lookUp(level);
        if (burning != null) {
            // The piece that burns has as long left as before, at the new rate. So a core lent for a moment does
            // not make a piece worth more.
            int before = CrystalLevels.rate(burning, CrystalLevels.level(first, second, third, !now));
            int after = CrystalLevels.rate(burning, overdriveLevel);
            burnLeft = CrystalLevels.atRate(burnLeft, before, after);
            burnTotal = Math.max(burnLeft, CrystalLevels.atRate(burnTotal, before, after));
        }
        show();
    }

    /** The fuel that burns now. Null when none does. */
    @Nullable
    public CrystalFuel.Kind burning() {
        return burning;
    }

    /** What stands on its pedestal: the fuel that burns, or else the next in the slot. Null when it is empty. */
    @Nullable
    public CrystalFuel.Kind shown() {
        return shown;
    }

    public State state() {
        return state;
    }

    /** Forge Energy the burning fuel still holds. */
    public long burnLeft() {
        return burnLeft;
    }

    /** Its owner's research and its core, looked up now. */
    private void lookUp(Level world) {
        sinceLook = 0;
        var server = world.getServer();
        first = Research.has(server, owner, ResearchNode.RESONANCE_OVERDRIVE_1);
        int stronger = Research.level(server, owner, ResearchNode.STRONGER_OVERDRIVE);
        second = stronger >= 1;
        third = stronger >= 2;
        overdriveLevel = CrystalLevels.level(first, second, third, core());
    }

    /** Tells the clients what stands on its pedestal now. */
    private void show() {
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, CrystalGeneratorBlockEntity generator) {
        generator.tick(level, pos, state);
    }

    private void tick(Level world, BlockPos pos, BlockState blockState) {
        long now = world.getGameTime();
        if (overdriveLevel < 0 || ++sinceLook >= LOOK_EVERY) {
            lookUp(world);
        }
        int level = overdriveLevel;
        boolean over = level > 0;
        ItemStack stack = fuel.getStackInSlot(0);
        CrystalFuel.Kind next = CrystalFuel.kind(stack);
        CrystalLevels.Step step = CrystalLevels.tick(burnLeft, burning, next, level, buffer.room());
        if (step.lit()) {
            ItemStack rest = stack.copy();
            rest.shrink(1);
            fuel.setStackInSlot(0, rest);
            burnTotal = CrystalLevels.energy(next, level);
            if (rest.isEmpty()) {
                next = null;
            }
            world.updateNeighbourForOutputSignal(pos, blockState.getBlock());
        }
        if (step.left() != burnLeft || step.burning() != burning || step.lit()) {
            burnLeft = step.left();
            burning = step.burning();
            setChanged();
        }
        buffer.add(step.made());
        if (step.made() > 0) {
            glowsUntil = now + GLOWS;
        }
        CrystalFuel.Kind onPedestal = burning != null ? burning : next;
        if (onPedestal != shown) {
            shown = onPedestal;
            show();
        }
        boolean off = !WrightsConfig.energyOn() || onPedestal != null && CrystalLevels.rate(onPedestal, level) <= 0;
        state = off ? State.OFF : step.made() > 0 ? State.BURNING : onPedestal != null ? State.FULL : State.NO_FUEL;
        charging.charge(buffer);
        // It hands power on from both its blocks.
        PowerShare.tick(world, buffer, pos, pos.above());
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
        glowBefore = glow;
        glow += ((lit ? 1.0F : 0.0F) - glow) * EASE * 2.0F;
        ringSpeed = RingTurn.speed(ring, ringSpeed, lit, over, world.getGameTime());
        ringBefore = ring;
        ring += ringSpeed;
        if (ring >= 360.0F) {
            ring -= 360.0F;
            ringBefore -= 360.0F;
        }
        if (core()) {
            turnHalo(world, pos, lit, over);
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
            var random = world.getRandom();
            double x = pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.5;
            double y = pos.getY() + CRYSTAL_HEIGHT + (random.nextDouble() - 0.5) * 0.5;
            double z = pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.3;
            world.addParticle(over && random.nextBoolean() ? OVERDRIVE_SPARK : ParticleTypes.ELECTRIC_SPARK, x, y, z, 0.0, 0.01, 0.0);
        }
    }

    /** The halo of an Overdrive Core never rests. While it burns it turns fast, and throws off sparks. */
    private void turnHalo(Level world, BlockPos pos, boolean lit, boolean over) {
        haloSpeed += ((!lit ? HALO_REST : over ? HALO_OVERDRIVE : HALO_LIT) - haloSpeed) * EASE;
        haloBefore = halo;
        halo += haloSpeed;
        if (halo >= 360.0F) {
            halo -= 360.0F;
            haloBefore -= 360.0F;
        }
        var random = world.getRandom();
        if (lit && random.nextInt(4) == 0) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            world.addParticle(random.nextBoolean() ? OVERDRIVE_SPARK : ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5 + Math.cos(angle) * HALO_RADIUS, pos.getY() + HALO_HEIGHT,
                    pos.getZ() + 0.5 + Math.sin(angle) * HALO_RADIUS, Math.cos(angle) * 0.03, 0.01, Math.sin(angle) * 0.03);
        }
    }

    /**
     * Now and then a splinter comes loose from the side of the burning fuel and drifts out and up, in the colour of that fuel.
     * More under Resonance Overdrive.
     */
    private void splinter(Level world, BlockPos pos, boolean over) {
        var random = world.getRandom();
        if (shown == null || random.nextFloat() >= (over ? SPLINTERS_OVERDRIVE : SPLINTERS)) {
            return;
        }
        CrystalLook look = CrystalLook.of(shown);
        double angle = random.nextDouble() * Math.PI * 2.0;
        double up = random.nextDouble();
        double wide = (up < NARROWS || !look.pointed() ? look.half() : look.half() * (1.0 - 0.8 * (up - NARROWS) / (1.0 - NARROWS))) / 16.0;
        double out = over ? 0.016 : 0.011;
        world.addParticle(shown.amethyst() ? ModParticles.AMETHYST_SPLINTER.get() : ModParticles.CRYSTAL_SPLINTER.get(), pos.getX() + 0.5 + Math.cos(angle) * wide, pos.getY() + (look.foot() + 0.4 + up * (look.tall() - 0.6)) / 16.0,
                pos.getZ() + 0.5 + Math.sin(angle) * wide, Math.cos(angle) * out, 0.008 + random.nextDouble() * 0.01, Math.sin(angle) * out);
    }

    /** Degrees the ring has turned round the crystal, the other way than the crystal turns. */
    public float ring(float partialTick) {
        return ringBefore + (ring - ringBefore) * partialTick;
    }

    /** Degrees the halo of its Overdrive Core has turned, the other way than the ring. */
    public float halo(float partialTick) {
        return haloBefore + (halo - haloBefore) * partialTick;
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
                    case DATA_BURN -> burnTotal <= 0 ? 0 : (int) Math.clamp(burnLeft * 1000 / burnTotal, 0, 1000);
                    case DATA_LEVEL -> level();
                    case DATA_STATE -> state.ordinal();
                    case DATA_FUEL -> CrystalFuel.Kind.number(burning);
                    case DATA_SECONDS -> burning == null ? 0 : Math.min(Short.MAX_VALUE, CrystalLevels.secondsLeft(burnLeft, CrystalLevels.rate(burning, level())));
                    case DATA_FLAGS -> (core() ? FLAG_CORE : 0) | (third ? FLAG_THIRD : 0);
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
            Nbt.putUUID(tag, OWNER, owner);
        }
        tag.putInt(ENERGY, buffer.getEnergyStored());
        tag.put(FUEL, fuel.serializeNBT(registries));
        tag.putLong(BURN_LEFT, burnLeft);
        tag.putLong(BURN_TOTAL, burnTotal);
        if (burning != null) {
            tag.putString(BURNING, burning.id());
        }
        if (core()) {
            tag.putBoolean(CORE, true);
            coreSlot.save(tag, CORE_ITEM, registries);
        }
        charging.save(tag, ChargeSlot.KEY, registries);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = Nbt.hasUUID(tag, OWNER) ? Nbt.getUUID(tag, OWNER) : null;
        if (tag.contains(FUEL)) {
            fuel.deserializeNBT(registries, Nbt.getCompound(tag, FUEL));
        }
        if (tag.contains(SHOWN)) {
            // What a client is told: only what it draws.
            shown = CrystalFuel.Kind.byNumber(Nbt.getInt(tag, SHOWN));
            loadCore(tag, registries);
            return;
        }
        // Written as ints before there were Resonance Crystals to burn; a number of either size is read here.
        burnLeft = Math.max(0L, Nbt.getLong(tag, BURN_LEFT));
        burnTotal = Math.max(burnLeft, Nbt.getLong(tag, BURN_TOTAL));
        // A piece that burnt before the fuels had names was amethyst.
        burning = burnLeft <= 0 ? null : tag.contains(BURNING) ? CrystalFuel.Kind.byId(Nbt.getString(tag, BURNING)) : CrystalFuel.Kind.SHARD;
        if (burnLeft > 0 && burning == null) {
            burning = CrystalFuel.Kind.SHARD;
        }
        loadCore(tag, registries);
        charging.load(tag, ChargeSlot.KEY, registries);
        buffer.set(Nbt.getInt(tag, ENERGY));
        overdriveLevel = -1;
    }

    /** A generator saved before the core had a slot says only that it has one: then a new core lies in the slot. */
    private void loadCore(CompoundTag tag, HolderLookup.Provider registries) {
        fitted = Nbt.getBoolean(tag, CORE);
        ItemStack saved = fitted ? Stacks.parseOptional(registries, Nbt.getCompound(tag, CORE_ITEM)) : ItemStack.EMPTY;
        coreSlot.put(fitted && !isCore(saved) ? new ItemStack(ModItems.OVERDRIVE_CORE.get()) : saved);
    }

    /** What the clients are told: what stands on the pedestal, and whether the core is fitted. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        CrystalFuel.Kind there = level != null && !level.isClientSide() && shown == null ? (burning != null ? burning : CrystalFuel.kind(fuel.getStackInSlot(0))) : shown;
        tag.putInt(SHOWN, CrystalFuel.Kind.number(there));
        tag.putBoolean(CORE, core());
        return tag;
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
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
